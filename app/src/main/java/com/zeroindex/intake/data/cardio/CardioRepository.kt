package com.zeroindex.intake.data.cardio

import com.zeroindex.intake.data.db.dao.CardioDao
import com.zeroindex.intake.data.db.dao.WorkoutDao
import com.zeroindex.intake.data.db.entity.CardioSessionEntity
import com.zeroindex.intake.data.db.entity.newId
import com.zeroindex.intake.domain.cardio.CardioFigures
import com.zeroindex.intake.domain.cardio.CardioImportOp
import com.zeroindex.intake.domain.cardio.CardioImportPlanner
import com.zeroindex.intake.domain.cardio.CardioMerge
import com.zeroindex.intake.domain.cardio.CardioSource
import com.zeroindex.intake.domain.cardio.CardioType
import com.zeroindex.intake.domain.time.Clock
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

/** The editable figures of a stored record. */
fun CardioSessionEntity.figures() = CardioFigures(
    type = CardioType.fromStored(type),
    startedAt = startedAt,
    durationSec = durationSec,
    distanceM = distanceM,
    avgHeartRate = avgHeartRate,
    maxHeartRate = maxHeartRate,
    activeKcal = activeKcal,
    elevationGainM = elevationGainM,
)

fun CardioSessionEntity.withFigures(f: CardioFigures, synced: Set<String>, now: Long) = copy(
    type = f.type.name,
    startedAt = f.startedAt,
    durationSec = f.durationSec,
    endedAt = if (endedAt == null) null else f.startedAt + f.durationSec * 1000,
    distanceM = f.distanceM,
    avgHeartRate = f.avgHeartRate,
    maxHeartRate = f.maxHeartRate,
    activeKcal = f.activeKcal,
    elevationGainM = f.elevationGainM,
    syncedFields = CardioMerge.encode(synced).ifEmpty { null },
    updatedAt = now,
)

/** What the editor hands over to save. [id] null makes a new record. */
data class CardioDraft(
    val id: String?,
    val figures: CardioFigures,
    val notes: String?,
)

data class ImportCounts(val created: Int, val merged: Int, val linked: Int) {
    val any: Boolean get() = created + merged + linked > 0
}

/** Cardio sessions: manual logging, the live timer, edits and soft deletes, and applying a Health Connect import plan. */
@Singleton
class CardioRepository @Inject constructor(
    private val dao: CardioDao,
    private val workoutDao: WorkoutDao,
    private val clock: Clock,
) {
    fun observeFinished(): Flow<List<CardioSessionEntity>> = dao.observeFinished()
    fun observeInProgress(): Flow<CardioSessionEntity?> = dao.observeInProgress()
    fun observe(id: String): Flow<CardioSessionEntity?> = dao.observe(id)
    suspend fun find(id: String): CardioSessionEntity? = dao.find(id)

    /** Starts the live timer. One at a time: a running one is returned instead of starting another. */
    suspend fun startTimer(type: CardioType): CardioSessionEntity {
        dao.inProgress()?.let { return it }
        val now = clock.nowMillis()
        val row = CardioSessionEntity(type = type.name, startedAt = now, endedAt = null, durationSec = 0, createdAt = now, updatedAt = now)
        dao.upsert(row)
        return row
    }

    /** Stops the timer: the length is the time run, and the record shows in the log. */
    suspend fun stopTimer(id: String): CardioSessionEntity? {
        val row = dao.find(id) ?: return null
        val now = clock.nowMillis()
        val secs = ((now - row.startedAt) / 1000).coerceAtLeast(0)
        val done = row.copy(endedAt = row.startedAt + secs * 1000, durationSec = secs, updatedAt = now)
        dao.upsert(done)
        return done
    }

    /** Creates or edits a finished record. A figure the person changes stops being refreshed from Health Connect. */
    suspend fun save(draft: CardioDraft): String {
        val now = clock.nowMillis()
        val old = draft.id?.let { dao.find(it) }
        val notes = draft.notes?.trim()?.takeIf { it.isNotEmpty() }
        val f = draft.figures
        if (old == null) {
            val row = CardioSessionEntity(
                id = draft.id ?: newId(),
                type = f.type.name, startedAt = f.startedAt, endedAt = f.startedAt + f.durationSec * 1000, durationSec = f.durationSec,
                distanceM = f.distanceM, avgHeartRate = f.avgHeartRate, maxHeartRate = f.maxHeartRate, activeKcal = f.activeKcal,
                elevationGainM = f.elevationGainM, notes = notes, source = CardioSource.MANUAL.name, createdAt = now, updatedAt = now,
            )
            dao.upsert(row)
            return row.id
        }
        val synced = CardioMerge.afterEdit(CardioMerge.decode(old.syncedFields), old.figures(), f)
        // A running timer is finished by saving it: it gets its end from the figures.
        val finished = old.copy(endedAt = old.endedAt ?: (f.startedAt + f.durationSec * 1000))
        dao.upsert(finished.withFigures(f, synced, now).copy(notes = notes))
        return old.id
    }

    suspend fun delete(id: String) = dao.softDelete(id, clock.nowMillis())
    suspend fun restore(id: String) = dao.restore(id, clock.nowMillis())

    /** Writes a plan from [CardioImportPlanner]. Returns how many records were created, merged or refreshed. */
    suspend fun apply(ops: List<CardioImportOp>): ImportCounts {
        var created = 0
        var merged = 0
        var linked = 0
        val now = clock.nowMillis()
        for (op in ops) when (op) {
            is CardioImportOp.Create -> {
                val r = CardioMerge.fromHealthConnect(op.details)
                val f = r.figures
                dao.upsert(
                    CardioSessionEntity(
                        id = CardioImportPlanner.createdId(op.hcId),
                        type = f.type.name, startedAt = f.startedAt, endedAt = f.startedAt + f.durationSec * 1000, durationSec = f.durationSec,
                        distanceM = f.distanceM, avgHeartRate = f.avgHeartRate, maxHeartRate = f.maxHeartRate, activeKcal = f.activeKcal,
                        elevationGainM = f.elevationGainM, source = CardioSource.HEALTH_CONNECT.name,
                        healthConnectId = op.hcId, dataOrigin = op.details.dataOrigin, syncedFields = CardioMerge.encode(r.syncedFields),
                        createdAt = now, updatedAt = now,
                    ),
                )
                created++
            }
            is CardioImportOp.Merge -> {
                val row = dao.find(op.cardioId) ?: continue
                val r = CardioMerge.merge(row.figures(), CardioMerge.decode(row.syncedFields), op.details)
                dao.upsert(row.withFigures(r.figures, r.syncedFields, now).copy(healthConnectId = op.hcId, dataOrigin = op.details.dataOrigin))
                merged++
            }
            is CardioImportOp.Update -> {
                val row = dao.find(op.cardioId) ?: continue
                val r = CardioMerge.merge(row.figures(), CardioMerge.decode(row.syncedFields), op.details)
                val next = row.withFigures(r.figures, r.syncedFields, now).copy(dataOrigin = op.details.dataOrigin ?: row.dataOrigin)
                // Nothing new from Health Connect: leave the row (and its sync timestamp) alone.
                if (next.copy(updatedAt = row.updatedAt) != row) {
                    dao.upsert(next)
                    linked++
                }
            }
            is CardioImportOp.LinkStrength -> {
                val s = workoutDao.findSession(op.sessionId) ?: continue
                if (s.healthConnectId == null) {
                    workoutDao.upsertSession(s.copy(healthConnectId = op.hcId, updatedAt = now))
                    linked++
                }
            }
        }
        return ImportCounts(created, merged, linked)
    }
}
