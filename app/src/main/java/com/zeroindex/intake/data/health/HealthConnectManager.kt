package com.zeroindex.intake.data.health

import android.util.Log
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.BasalMetabolicRateRecord
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ElevationGainedRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HydrationRecord
import androidx.health.connect.client.records.LeanBodyMassRecord
import androidx.health.connect.client.records.MealType
import androidx.health.connect.client.records.NutritionRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Mass
import androidx.health.connect.client.units.Volume
import com.zeroindex.intake.data.db.entity.newId
import com.zeroindex.intake.data.db.dao.BodyMetricDao
import com.zeroindex.intake.data.db.dao.FoodLogDao
import com.zeroindex.intake.data.db.dao.HealthSummaryDao
import com.zeroindex.intake.data.db.dao.HydrationDao
import com.zeroindex.intake.data.db.dao.WorkoutDao
import com.zeroindex.intake.data.settings.SettingsRepository
import com.zeroindex.intake.domain.health.ActivityNetting
import com.zeroindex.intake.domain.health.BmrBasis
import com.zeroindex.intake.domain.health.KnownWeighIn
import com.zeroindex.intake.domain.model.MealSlot
import com.zeroindex.intake.domain.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlin.reflect.KClass
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class HealthAvailability { AVAILABLE, NOT_INSTALLED, UPDATE_REQUIRED, UNSUPPORTED }

/** The Health Connect app's package, also its Play Store listing id. */
const val HEALTH_CONNECT_PROVIDER = "com.google.android.apps.healthdata"

/** Corrects the SDK's status with what is really on the phone. */
object HealthAvailabilityRules {
    /**
     * The SDK can answer "provider update required" on a phone that has no Health Connect app at all. An update can
     * only be needed when the app is there, so without it the honest answer is "not installed" (QA Q4-16).
     */
    fun resolve(sdkAnswer: HealthAvailability, providerInstalled: Boolean): HealthAvailability =
        if (sdkAnswer == HealthAvailability.UPDATE_REQUIRED && !providerInstalled) HealthAvailability.NOT_INSTALLED else sdkAnswer
}

/** One Health Connect data type the app reads or writes, for the permissions screen. */
/** One Health Connect permission, with the plain reason Intake asks for it. */
data class HealthDataType(val label: String, val permission: String, val why: String, val write: Boolean = false)

data class HealthSyncState(
    val availability: HealthAvailability = HealthAvailability.UNSUPPORTED,
    val granted: Set<String> = emptySet(),
    val syncing: Boolean = false,
    val lastError: String? = null,
    val bmrBasis: BmrBasis? = null,
    val bmrKcalPerDay: Double? = null,
    /** Whether this phone's Health Connect has the "older history" permission. Hidden where it does not. */
    val historySupported: Boolean = false,
    /** What the last sync read, per type. Null until a sync has run in this process. */
    val report: SyncReport? = null,
)

/**
 * SPEC §12 Health Connect, refined by amendments §2 and §3.
 *
 * Every call is guarded: Health Connect may be absent, out of date, or have
 * any subset of permissions granted, and the app must work in every case.
 * Nothing here runs on a timer (SPEC §12) - [HealthSync] calls it on resume
 * and, debounced, after local writes.
 */
@Singleton
class HealthConnectManager @Inject constructor(
    private val source: HealthDataSource,
    private val foodLogDao: FoodLogDao,
    private val bodyDao: BodyMetricDao,
    private val hydrationDao: HydrationDao,
    private val workoutDao: WorkoutDao,
    private val summaryDao: HealthSummaryDao,
    private val cardioImporter: CardioImporter,
    private val settings: SettingsRepository,
    private val clock: Clock,
) {
    companion object {
        private const val TAG = "HealthConnect"
        private const val WEIGH_IN_MATCH_WINDOW_MS = 10 * 60 * 1000L

        val TYPES: List<HealthDataType> = listOf(
            read("Exercise sessions", ExerciseSessionRecord::class, "Read so only tracked workouts count, and to bring in runs and other cardio"),
            read("Total calories burned", TotalCaloriesBurnedRecord::class, "Read for daily energy balance"),
            read("Active calories", ActiveCaloriesBurnedRecord::class, "Read for daily energy balance"),
            read("Basal metabolic rate", BasalMetabolicRateRecord::class, "Read so resting burn is not counted twice"),
            read("Steps", StepsRecord::class, "Read daily total"),
            read("Sleep", SleepSessionRecord::class, "Read duration and stages"),
            read("Heart rate", HeartRateRecord::class, "Read workout samples"),
            read("Distance", DistanceRecord::class, "Read the distance of runs, walks and rides you did"),
            read("Elevation gained", ElevationGainedRecord::class, "Read the climb of runs, rides and hikes"),
            read("Resting heart rate", RestingHeartRateRecord::class, "Read daily value"),
            read("Weight", WeightRecord::class, "Read weigh-ins from your scale"),
            read("Body fat", BodyFatRecord::class, "Read measurements"),
            read("Lean body mass", LeanBodyMassRecord::class, "Read measurements · stands in for skeletal muscle"),
            HealthDataType(
                "Older history", HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY,
                "Read weigh-ins and other data from before you connected Intake",
            ),
            write("Nutrition", NutritionRecord::class, "Write your food log"),
            write("Weight", WeightRecord::class, "Write weigh-ins you log here"),
            write("Hydration", HydrationRecord::class, "Write water you log"),
            write("Workouts", ExerciseSessionRecord::class, "Write finished training sessions"),
        )

        private fun read(label: String, type: KClass<out Record>, why: String) =
            HealthDataType(label, HealthPermission.getReadPermission(type), why)

        private fun write(label: String, type: KClass<out Record>, why: String) =
            HealthDataType(label, HealthPermission.getWritePermission(type), why, write = true)

        val ALL_PERMISSIONS: Set<String> = TYPES.map { it.permission }.toSet()

        /** The "older history" permission, which only some versions of Health Connect have. */
        val HISTORY_PERMISSION: String = HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY
    }

    private val mutex = Mutex()
    private val reader = HealthReader(source, clock)
    private val _state = MutableStateFlow(HealthSyncState())
    val state: StateFlow<HealthSyncState> = _state.asStateFlow()

    fun availability(): HealthAvailability = source.availability()

    /**
     * Every permission the app declares that this phone's Health Connect can grant, for the Allow all button: all the
     * reads and writes in one system sheet. The history permission is left out where it is not supported, because a
     * permission the provider does not know can make the whole sheet fail.
     */
    suspend fun allPermissionsToRequest(): Set<String> {
        val historyOk = runCatching { source.historyPermissionSupported() }.getOrDefault(false)
        return if (historyOk) ALL_PERMISSIONS else ALL_PERMISSIONS - HISTORY_PERMISSION
    }

    suspend fun refreshPermissions(): Set<String> {
        val available = availability()
        val granted = if (available == HealthAvailability.AVAILABLE) {
            try {
                source.grantedPermissions()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not read granted permissions", e)
                _state.update { it.copy(lastError = "Could not check which permissions you gave: ${HealthErrors.plain(e)}.") }
                emptySet()
            }
        } else {
            emptySet()
        }
        val history = available == HealthAvailability.AVAILABLE && runCatching { source.historyPermissionSupported() }.getOrDefault(false)
        _state.update { it.copy(availability = available, granted = granted, historySupported = history) }
        return granted
    }

    /**
     * Reads, then writes. Each type is skipped if its permission is missing, and the result says so
     * ([HealthSyncState.report]). The first sync reads 30 days; later ones re-read at least 14.
     */
    suspend fun sync() = mutex.withLock {
        if (availability() != HealthAvailability.AVAILABLE) {
            _state.update { it.copy(availability = availability()) }
            return@withLock
        }
        _state.update { it.copy(syncing = true, lastError = null) }
        try {
            val granted = refreshPermissions()
            val now = clock.nowMillis()
            val prefs = settings.settings.first()
            // A last report that said "no permission" means some types have no history yet: read the full window again.
            val days = HealthReader.historyDays(prefs.healthLastSyncAt, now, forceFull = prefs.healthLastReport?.contains("no permission") == true)
            val run = HealthReader.Run(granted)

            // Weigh-ins: a year back, every sync. Rows already here (by id, deleted or not, or by time) are skipped.
            val known = bodyDao.everyRow().map { KnownWeighIn(it.id, it.measuredAt, it.deletedAt != null) }
            val weighIns = reader.readWeighIns(run, known)
            weighIns.forEach { bodyDao.upsert(it.toEntity(clock.nowMillis())) }

            val latest = bodyDao.latest()
            val bmr = ActivityNetting.bmrPerDay(reader.readMeasuredBmr(run), latest?.weightKg, latest?.bodyFatPercent)
            _state.update { it.copy(bmrBasis = bmr?.second, bmrKcalPerDay = bmr?.first) }
            val drafts = reader.readDays(run, days, bmr)
            drafts.forEach { d ->
                val existing = summaryDao.forDay(d.dayStartMillis)
                summaryDao.upsert(d.toEntity(existing, ::newId, clock.nowMillis()))
            }

            // Runs, walks, rides and other cardio from Health Connect: matched with records logged here, or added. A failure
            // here must not stop the rest of the sync.
            try {
                cardioImporter.import(run, Instant.ofEpochMilli(now - days * 86_400_000L), Instant.ofEpochMilli(now))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Cardio import failed", e)
            }

            val report = run.report(now, days)
            val watermark = writeChanges(granted)
            // A sync with no read permission at all has seen nothing, so it must not shorten the next one's window.
            val anyRead = granted.any { it.startsWith("android.permission.health.READ_") }
            if (anyRead) settings.setHealthSynced(watermark, now, report.summary())
            _state.update { it.copy(report = report, lastError = failureText(report)) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Health Connect sync failed", e)
            _state.update { it.copy(lastError = "Sync stopped: ${HealthErrors.plain(e)}.") }
        } finally {
            _state.update { it.copy(syncing = false) }
        }
    }

    private fun failureText(report: SyncReport): String? =
        report.failures.takeIf { it.isNotEmpty() }?.joinToString(" ") { "${it.label}: ${it.error}." }

    // ----- Writes -----------------------------------------------------------

    private fun canWrite(granted: Set<String>, type: KClass<out Record>) = HealthPermission.getWritePermission(type) in granted

    /**
     * Writes everything changed since the last run. Each record's client id is
     * the row's own UUID and its version the row's updatedAt, so a re-write
     * replaces the old record instead of duplicating it, and a soft-deleted
     * row deletes its record. Returns the new watermark.
     */
    private suspend fun writeChanges(granted: Set<String>): Long {
        val since = settings.settings.first().healthLastWriteAt
        var watermark = since

        if (canWrite(granted, NutritionRecord::class)) {
            val changed = foodLogDao.changedSince(since)
            changed.filter { it.deletedAt != null }.map { it.id }.takeIf { it.isNotEmpty() }?.let {
                runCatching { source.delete(NutritionRecord::class, it) }
            }
            changed.filter { it.deletedAt == null }.chunked(100).forEach { batch ->
                source.insert(
                    batch.map { log ->
                        val start = Instant.ofEpochMilli(log.loggedAt)
                        NutritionRecord(
                            startTime = start,
                            startZoneOffset = offset(start),
                            endTime = start.plusSeconds(60),
                            endZoneOffset = offset(start),
                            metadata = Metadata.manualEntry(log.id, log.updatedAt),
                            energy = Energy.kilocalories(log.kcal),
                            protein = Mass.grams(log.protein),
                            totalCarbohydrate = Mass.grams(log.carbs),
                            totalFat = Mass.grams(log.fat),
                            dietaryFiber = Mass.grams(log.fiber),
                            sugar = Mass.grams(log.sugar),
                            sodium = Mass.grams(log.sodium / 1000.0),
                            saturatedFat = Mass.grams(log.saturatedFat),
                            name = log.foodNameAtLog,
                            mealType = log.mealSlot.toMealType(),
                        )
                    },
                )
            }
            watermark = maxOf(watermark, changed.maxOfOrNull { it.updatedAt } ?: watermark)
        }

        if (canWrite(granted, WeightRecord::class)) {
            // Only weigh-ins made here; ones imported from Health Connect are already there.
            val changed = bodyDao.changedSince(since).filter { it.source != "HEALTH_CONNECT" }
            changed.filter { it.deletedAt != null }.map { it.id }.takeIf { it.isNotEmpty() }?.let {
                runCatching { source.delete(WeightRecord::class, it) }
            }
            changed.filter { it.deletedAt == null }.takeIf { it.isNotEmpty() }?.let { rows ->
                source.insert(
                    rows.map { m ->
                        val at = Instant.ofEpochMilli(m.measuredAt)
                        WeightRecord(
                            time = at,
                            zoneOffset = offset(at),
                            weight = Mass.kilograms(m.weightKg),
                            metadata = Metadata.manualEntry(m.id, m.updatedAt),
                        )
                    },
                )
            }
            watermark = maxOf(watermark, changed.maxOfOrNull { it.updatedAt } ?: watermark)
        }

        if (canWrite(granted, HydrationRecord::class)) {
            val changed = hydrationDao.changedSince(since)
            changed.filter { it.deletedAt != null }.map { it.id }.takeIf { it.isNotEmpty() }?.let {
                runCatching { source.delete(HydrationRecord::class, it) }
            }
            // Alcohol is not written as hydration: Health Connect would count it as water.
            changed.filter { it.deletedAt == null && it.alcoholMl == 0.0 }.takeIf { it.isNotEmpty() }?.let { rows ->
                source.insert(
                    rows.map { h ->
                        val at = Instant.ofEpochMilli(h.loggedAt)
                        HydrationRecord(
                            startTime = at,
                            startZoneOffset = offset(at),
                            endTime = at.plusSeconds(60),
                            endZoneOffset = offset(at),
                            volume = Volume.milliliters(h.volumeMl),
                            metadata = Metadata.manualEntry(h.id, h.updatedAt),
                        )
                    },
                )
            }
            watermark = maxOf(watermark, changed.maxOfOrNull { it.updatedAt } ?: watermark)
        }

        if (canWrite(granted, ExerciseSessionRecord::class)) {
            val changed = workoutDao.changedSince(since)
            changed.filter { it.deletedAt != null }.map { it.id }.takeIf { it.isNotEmpty() }?.let {
                runCatching { source.delete(ExerciseSessionRecord::class, it) }
            }
            // Only finished sessions: an open one has no end time to write.
            changed.filter { it.deletedAt == null && it.finishedAt != null }.takeIf { it.isNotEmpty() }?.let { rows ->
                source.insert(
                    rows.map { w ->
                        val start = Instant.ofEpochMilli(w.startedAt)
                        val end = Instant.ofEpochMilli(w.finishedAt!!)
                        ExerciseSessionRecord(
                            startTime = start,
                            startZoneOffset = offset(start),
                            endTime = end,
                            endZoneOffset = offset(end),
                            metadata = Metadata.manualEntry(w.id, w.updatedAt),
                            exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING,
                            title = "Strength training",
                            notes = w.notes,
                        )
                    },
                )
            }
            watermark = maxOf(watermark, changed.maxOfOrNull { it.updatedAt } ?: watermark)
        }
        return watermark
    }

    private fun offset(at: Instant): ZoneOffset = clock.zone().rules.getOffset(at)

    private fun MealSlot.toMealType(): Int = when (this) {
        MealSlot.BREAKFAST -> MealType.MEAL_TYPE_BREAKFAST
        MealSlot.LUNCH -> MealType.MEAL_TYPE_LUNCH
        MealSlot.DINNER -> MealType.MEAL_TYPE_DINNER
        MealSlot.SNACK, MealSlot.DRINKS -> MealType.MEAL_TYPE_SNACK
    }
}
