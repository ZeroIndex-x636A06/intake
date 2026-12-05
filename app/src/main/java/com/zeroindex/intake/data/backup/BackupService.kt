package com.zeroindex.intake.data.backup

import androidx.room.withTransaction
import com.zeroindex.intake.data.db.IntakeDatabase
import com.zeroindex.intake.data.db.dao.ExerciseDao
import com.zeroindex.intake.data.db.dao.ExportDao
import com.zeroindex.intake.data.db.entity.Audited
import com.zeroindex.intake.data.settings.FoodDataPrefs
import com.zeroindex.intake.data.settings.HydrationPrefs
import com.zeroindex.intake.data.settings.SettingsRepository
import com.zeroindex.intake.domain.backup.BackupCrypto
import com.zeroindex.intake.domain.backup.ImportMessages
import com.zeroindex.intake.domain.backup.MergePlan
import com.zeroindex.intake.domain.backup.PortableSettings
import com.zeroindex.intake.domain.backup.RowVersion
import com.zeroindex.intake.domain.backup.TablePlan
import com.zeroindex.intake.domain.time.Clock
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.time.Instant
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/** [message] is always plain language, safe to show as is. */
open class ImportException(message: String) : Exception(message)

/** The passphrase did not open the file; the UI asks again rather than giving up. */
class WrongPassphraseException(message: String) : ImportException(message)

/** What an import would do, shown before anything is written (SPEC §13). */
class ImportPreview internal constructor(
    val schemaVersion: Int,
    val exportedAt: Long?,
    val plans: List<TablePlan>,
    val unknownTables: List<String>,
    internal val rows: Map<String, List<Audited>>,
    /**
     * Portable preferences in the file that DIFFER from this phone's current values. Only these are ever written,
     * and only when the person confirms them: no difference listed, no setting changes.
     */
    internal val settingsValues: Map<String, PortableSettings.Value> = emptyMap(),
    /** How many portable preferences the file carried in all, same or different. */
    val settingsInFile: Int = settingsValues.size,
) {
    val totalChanges: Int get() = plans.sumOf { it.changes }

    /** How many preferences would change if the person agrees to restore settings. */
    val settingsCount: Int get() = settingsValues.size

    /** "Settings: units, targets, profile ..." naming the groups that differ; null when nothing differs. */
    val settingsLine: String? get() = settingsValues.keys.takeIf { it.isNotEmpty() }?.let(PortableSettings::describe)
}

/**
 * SPEC §13 export and import, and the payload for amendment §2's headless
 * backups and §3's sync.
 *
 * The export is every row of every table, soft-deleted ones included, so it
 * round-trips losslessly. Import decodes every table with its own typed
 * serializer - a field of the wrong type or a missing required field fails
 * the whole import with the table named - then merges with [MergePlan] and
 * writes in one transaction, parents before children.
 */
@Singleton
class BackupService @Inject constructor(
    private val db: IntakeDatabase,
    private val exportDao: ExportDao,
    private val exerciseDao: ExerciseDao,
    private val settings: SettingsRepository,
    private val hydrationPrefs: HydrationPrefs,
    private val foodDataPrefs: FoodDataPrefs,
    private val json: Json,
    private val clock: Clock,
) {
    companion object {
        const val FORMAT = "intake-export"
        const val FORMAT_VERSION = 1

        /** Names kept in the Hydration v2 store; everything else portable belongs to the main settings store. */
        private val HYDRATION_STORE_NAMES = setOf(
            "weather_enabled", "weather_location_mode", "weather_place", "drink_overrides",
            "sweat_pre_kg", "sweat_post_kg", "sweat_fluid_ml", "sweat_minutes", "sweat_use_measured",
        )
        private val FOOD_STORE_NAMES = setOf("off_search_enabled", "off_contribute_enabled", "off_other_languages")
    }

    private val tables by lazy { backupTables(exportDao) }

    @Suppress("UNCHECKED_CAST") // each table's rows are encoded with that table's own serializer
    private fun <T : Audited> BackupTable<out Audited>.typed() = this as BackupTable<T>

    /**
     * Streams the whole export to [out], sealed with [passphrase] when one is given, without holding the file or a whole
     * table in memory. [onTable] gets (tables done, tables in all) as each table starts. Returns the bytes written to [out].
     * [out] is flushed, never closed: the caller owns it.
     */
    suspend fun exportTo(
        out: OutputStream,
        passphrase: CharArray? = null,
        onTable: (Int, Int) -> Unit = { _, _ -> },
        onEncrypting: () -> Unit = {},
    ): Long {
        val counted = CountingOutputStream(out)
        val sealed = passphrase != null && passphrase.isNotEmpty()
        // Key derivation is slow on purpose; keep it off the main thread.
        val target: OutputStream = if (sealed) {
            onEncrypting()
            withContext(Dispatchers.Default) { BackupCrypto.encryptingStream(counted, passphrase!!) }
        } else {
            counted
        }
        BackupJsonWriter.write(
            out = target,
            json = json,
            format = FORMAT,
            formatVersion = FORMAT_VERSION,
            schemaVersion = IntakeDatabase.VERSION,
            exportedAt = clock.nowMillis(),
            tables = tables.map { it.source() },
            // docs/SYNC-EXPORT.md "Settings": versioned, user-facing preferences only. Secrets never get here.
            settings = PortableSettings.encode(settings.rawSnapshot() + hydrationPrefs.rawSnapshot() + foodDataPrefs.rawSnapshot()),
            onTable = onTable,
        )
        if (sealed) target.close() else target.flush()
        settings.setLastExportAt(clock.nowMillis())
        return counted.count
    }

    /** The whole export in memory: for small payloads and tests. The app's export uses [exportTo]. */
    suspend fun exportBytes(passphrase: CharArray?, onTable: (Int, Int) -> Unit = { _, _ -> }, onEncrypting: () -> Unit = {}): ByteArray {
        val buffer = ByteArrayOutputStream()
        exportTo(buffer, passphrase, onTable, onEncrypting)
        return buffer.toByteArray()
    }

    suspend fun exportJson(onTable: (Int, Int) -> Unit = { _, _ -> }): ByteArray = exportBytes(null, onTable)

    fun needsPassphrase(bytes: ByteArray): Boolean = BackupCrypto.isEncrypted(bytes)

    /**
     * Decrypts (slow key derivation) and parses off the main thread. Throws [WrongPassphraseException] or an
     * [ImportException] whose message is plain language; never a raw parser message.
     */
    suspend fun preview(
        bytes: ByteArray,
        passphrase: CharArray? = null,
        onUnlocking: () -> Unit = {},
        onTable: (Int, Int) -> Unit = { _, _ -> },
    ): ImportPreview = withContext(Dispatchers.Default) { previewBlocking(bytes, passphrase, onUnlocking, onTable) }

    private suspend fun previewBlocking(bytes: ByteArray, passphrase: CharArray?, onUnlocking: () -> Unit, onTable: (Int, Int) -> Unit): ImportPreview {
        val plain = if (BackupCrypto.isEncrypted(bytes)) {
            if (passphrase == null) throw ImportException("This backup is encrypted. Enter its passphrase.")
            onUnlocking()
            try {
                BackupCrypto.decrypt(bytes, passphrase)
            } catch (e: BackupCrypto.WrongPassphrase) {
                throw WrongPassphraseException(ImportMessages.WRONG_PASSPHRASE)
            } catch (e: BackupCrypto.Truncated) {
                throw ImportException(ImportMessages.DAMAGED)
            }
        } else {
            bytes
        }
        val text = plain.decodeToString()
        val root = runCatching { json.parseToJsonElement(text).jsonObject }
            .getOrElse { throw ImportException(ImportMessages.notJson(text)) }
        val format = try {
            root["format"]?.jsonPrimitive?.contentOrNull
        } catch (e: IllegalArgumentException) {
            null
        }
        if (format != FORMAT) throw ImportException(ImportMessages.NOT_BACKUP)
        val schema = try {
            root["schemaVersion"]?.jsonPrimitive?.intOrNull
        } catch (e: IllegalArgumentException) {
            null
        } ?: throw ImportException(ImportMessages.NO_SCHEMA)
        if (schema > IntakeDatabase.VERSION) throw ImportException(ImportMessages.newerVersion())
        val incoming = try {
            root["tables"]?.jsonObject
        } catch (e: IllegalArgumentException) {
            null
        } ?: throw ImportException(ImportMessages.NO_TABLES)

        val rows = LinkedHashMap<String, List<Audited>>()
        val plans = tables.mapIndexedNotNull { index, table ->
            onTable(index, tables.size)
            val t = table.typed<Audited>()
            val element = incoming[t.name] ?: return@mapIndexedNotNull null
            val decoded = try {
                element.jsonArray.map { json.decodeFromJsonElement(t.serializer, LegacyRows.upgrade(t.name, it)) }
            } catch (e: SerializationException) {
                throw ImportException(ImportMessages.badTable(t.name, e.message))
            } catch (e: IllegalArgumentException) {
                throw ImportException(ImportMessages.badTable(t.name, e.message))
            }
            rows[t.name] = decoded
            MergePlan.plan(
                table = t.name,
                local = localVersions(t),
                incoming = decoded.map { RowVersion(it.id, it.updatedAt, t.naturalKey?.invoke(it)) },
            )
        }
        val inFile = PortableSettings.decode(root["settings"]).values
        val current = settings.rawSnapshot() + hydrationPrefs.rawSnapshot() + foodDataPrefs.rawSnapshot()
        return ImportPreview(
            schemaVersion = schema,
            exportedAt = root["exportedAt"]?.jsonPrimitive?.longOrNull,
            plans = plans,
            unknownTables = incoming.keys.filter { name -> tables.none { it.name == name } },
            rows = rows,
            settingsValues = PortableSettings.changes(current, inFile),
            settingsInFile = inFile.size,
        )
    }

    /** The local rows' versions, read a page at a time so a big table is never held whole. */
    private suspend fun localVersions(t: BackupTable<Audited>): List<RowVersion> {
        val out = ArrayList<RowVersion>()
        var after = ""
        val size = BackupJsonWriter.PAGE_SIZE * 4
        while (true) {
            val rows = t.page(after, size)
            rows.mapTo(out) { RowVersion(it.id, it.updatedAt, t.naturalKey?.invoke(it)) }
            if (rows.size < size) return out
            after = rows.last().id
        }
    }

    /**
     * Writes exactly what [preview] showed, in one transaction. Settings are written only when [restoreSettings] is
     * true (the person confirmed the listed differences), and then only the listed ones.
     */
    suspend fun apply(preview: ImportPreview, restoreSettings: Boolean = false, onTable: (Int, Int) -> Unit = { _, _ -> }) {
        db.withTransaction {
            tables.forEachIndexed { index, table ->
                onTable(index, tables.size)
                val t = table.typed<Audited>()
                val plan = preview.plans.firstOrNull { it.table == t.name } ?: return@forEachIndexed
                if (plan.writes.isEmpty()) return@forEachIndexed
                val toWrite = preview.rows[t.name].orEmpty().mapNotNull { row ->
                    val target = plan.writes[row.id] ?: return@mapNotNull null
                    if (target != row.id) t.withId?.invoke(row, target) ?: row else row
                }
                t.write(toWrite)
            }
        }
        // Preferences go in last, after the rows, so a failed import changes no settings.
        if (restoreSettings) restoreSettings(preview.settingsValues)
        // Plan weeks from a schema-2 backup have no plan yet.
        com.zeroindex.intake.data.plan.LegacyPlanRepair.run(db, clock.nowMillis(), clock.today().toEpochDay())
    }

    /** Each value goes back to the store that owns that name; the stores skip anything not portable. */
    private suspend fun restoreSettings(values: Map<String, PortableSettings.Value>) {
        if (values.isEmpty()) return
        val foodNames = FOOD_STORE_NAMES
        hydrationPrefs.restorePortable(values.filterKeys { it in HYDRATION_STORE_NAMES })
        foodDataPrefs.restorePortable(values.filterKeys { it in foodNames })
        settings.restorePortable(values.filterKeys { it !in HYDRATION_STORE_NAMES && it !in foodNames })
    }

    // ----- CSV, per domain (SPEC §13) --------------------------------------

    suspend fun foodLogCsv(): ByteArray {
        val zone = clock.zone()
        val rows = exportDao.foodLog().filter { it.deletedAt == null }.sortedBy { it.loggedAt }
        return csv(
            listOf("date", "time", "meal", "food", "grams", "kcal", "protein_g", "carbs_g", "fat_g", "fiber_g", "sugar_g", "sodium_mg"),
            rows.map {
                val t = Instant.ofEpochMilli(it.loggedAt).atZone(zone)
                listOf(
                    t.toLocalDate().toString(), t.toLocalTime().withNano(0).toString(), it.mealSlot.name.lowercase(),
                    it.foodNameAtLog, it.quantityGrams?.let(::num), num(it.kcal), num(it.protein), num(it.carbs),
                    num(it.fat), num(it.fiber), num(it.sugar), num(it.sodium),
                )
            },
        )
    }

    suspend fun workoutCsv(): ByteArray {
        val zone = clock.zone()
        val unit = settings.settings.first().weightUnit
        val names = exerciseDao.all().associate { it.id to it.name }
        val sessions = exportDao.workoutSession().filter { it.deletedAt == null }.associateBy { it.id }
        val sets = exportDao.setLog().filter { it.deletedAt == null && it.sessionId in sessions }
            .sortedWith(compareBy({ sessions.getValue(it.sessionId).startedAt }, { it.completedAt }))
        return csv(
            listOf("date", "session_id", "exercise", "set", "weight_${unit.label}", "reps", "rpe", "warmup", "to_failure"),
            sets.map {
                listOf(
                    Instant.ofEpochMilli(sessions.getValue(it.sessionId).startedAt).atZone(zone).toLocalDate().toString(),
                    it.sessionId, names[it.exerciseId] ?: it.exerciseId, (it.setIndex + 1).toString(),
                    num(unit.fromKg(it.weightKg)), it.reps.toString(), it.rpe?.let(::num), it.isWarmup.toString(), it.isFailure.toString(),
                )
            },
        )
    }

    suspend fun bodyMetricCsv(): ByteArray {
        val zone = clock.zone()
        val s = settings.settings.first()
        val w = s.weightUnit
        val l = s.lengthUnit
        val rows = exportDao.bodyMetric().filter { it.deletedAt == null }.sortedBy { it.measuredAt }
        return csv(
            listOf(
                "date", "weight_${w.label}", "body_fat_pct", "lean_mass_${w.label}", "skeletal_muscle_${w.label}",
                "waist_${l.label}", "chest_${l.label}", "arm_${l.label}", "thigh_${l.label}", "hip_${l.label}", "source",
            ),
            rows.map {
                listOf(
                    Instant.ofEpochMilli(it.measuredAt).atZone(zone).toLocalDate().toString(), num(w.fromKg(it.weightKg)),
                    it.bodyFatPercent?.let(::num), it.leanBodyMassKg?.let { v -> num(w.fromKg(v)) },
                    it.skeletalMuscleKg?.let { v -> num(w.fromKg(v)) }, it.waistCm?.let { v -> num(l.fromCm(v)) },
                    it.chestCm?.let { v -> num(l.fromCm(v)) }, it.armCm?.let { v -> num(l.fromCm(v)) },
                    it.thighCm?.let { v -> num(l.fromCm(v)) }, it.hipCm?.let { v -> num(l.fromCm(v)) }, it.source.lowercase(),
                )
            },
        )
    }

    fun fileStamp(): String = DateTimeFormatter.ISO_LOCAL_DATE.format(Instant.ofEpochMilli(clock.nowMillis()).atZone(clock.zone()))

    private fun num(v: Double): String = if (v % 1.0 == 0.0) v.toLong().toString() else "%.2f".format(java.util.Locale.ROOT, v)

    private fun csv(header: List<String>, rows: List<List<String?>>): ByteArray =
        (listOf(header) + rows).joinToString("\r\n", postfix = "\r\n") { row ->
            row.joinToString(",") { cell -> CsvCell.escape(cell.orEmpty()) }
        }.toByteArray()
}

/** RFC 4180 quoting: only when needed, doubling inner quotes. */
object CsvCell {
    fun escape(value: String): String =
        if (value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"${value.replace("\"", "\"\"")}\"" else value
}

/** Counts the bytes that pass through. Closing it only flushes: the stream it wraps belongs to the caller. */
internal class CountingOutputStream(private val inner: OutputStream) : OutputStream() {
    var count = 0L
        private set

    override fun write(b: Int) {
        inner.write(b)
        count++
    }

    override fun write(b: ByteArray, off: Int, len: Int) {
        inner.write(b, off, len)
        count += len
    }

    override fun flush() = inner.flush()
    override fun close() = inner.flush()
}
