package com.zeroindex.intake.data.health

import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ElevationGainedRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import com.zeroindex.intake.data.cardio.CardioRepository
import com.zeroindex.intake.data.cardio.ImportCounts
import com.zeroindex.intake.data.db.dao.CardioDao
import com.zeroindex.intake.data.db.dao.WorkoutDao
import com.zeroindex.intake.domain.cardio.CardioImportPlanner
import com.zeroindex.intake.domain.cardio.ExistingCardio
import com.zeroindex.intake.domain.cardio.ExistingStrength
import com.zeroindex.intake.domain.cardio.HcDetails
import com.zeroindex.intake.domain.cardio.HcDetailsMath
import com.zeroindex.intake.domain.cardio.HcImportItem
import com.zeroindex.intake.domain.cardio.HcKind
import com.zeroindex.intake.domain.cardio.HcSessionRef
import com.zeroindex.intake.domain.cardio.HeartSample
import com.zeroindex.intake.domain.cardio.SpanValue
import com.zeroindex.intake.domain.cardio.CardioType
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException

/**
 * Brings Health Connect exercise sessions in as cardio records, inside the normal Health Connect sync (see
 * [HealthConnectManager.sync]). It reads the sessions in the sync window, the distance, heart rate, active calories and elevation
 * inside each one, and hands them to [CardioImportPlanner], which decides per session whether to refresh a record already linked
 * to it, merge it into a manual record that lines up, link it to a strength workout, or create a new record. Re-running over the
 * same window changes nothing.
 *
 * Sessions written by Intake itself are skipped (those are its own strength workouts going out). A missing permission for a
 * detail type just leaves that detail empty; without the exercise permission the import does nothing.
 */
@Singleton
class CardioImporter @Inject constructor(
    private val source: HealthDataSource,
    private val cardioDao: CardioDao,
    private val workoutDao: WorkoutDao,
    private val repository: CardioRepository,
) {
    suspend fun import(run: HealthReader.Run, from: Instant, to: Instant): ImportCounts? {
        val sessions = run.tally("Cardio workouts", ExerciseSessionRecord::class)
        if (HealthPermission.getReadPermission(ExerciseSessionRecord::class) !in run.granted) return null
        val distanceT = run.tally("Distance", DistanceRecord::class)
        val elevationT = run.tally("Elevation gained", ElevationGainedRecord::class)

        val records = try {
            source.readAll(ExerciseSessionRecord::class, from, to)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            sessions.error = HealthErrors.plain(e)
            return null
        }.filter { it.metadata.dataOrigin.packageName != source.ownPackage }

        val items = mutableListOf<HcImportItem>()
        for (r in records) {
            val (kind, type) = CardioMapping.classify(r.exerciseType) ?: continue
            val start = r.startTime.toEpochMilli()
            val end = r.endTime.toEpochMilli()
            if (end <= start) continue
            val ref = HcSessionRef(r.metadata.id, kind, type, start, end)
            val details = if (kind == HcKind.CARDIO) details(run, r, type, distanceT, elevationT) else null
            items += HcImportItem(ref, details)
        }
        sessions.records = items.count { it.ref.kind == HcKind.CARDIO }
        if (items.isEmpty()) return ImportCounts(0, 0, 0)

        val lo = items.minOf { it.ref.startMs }
        val hi = items.maxOf { it.ref.endMs }
        val cardio = cardioDao.inWindowIncludingDeleted(lo, hi).map {
            ExistingCardio(it.id, CardioType.fromStored(it.type), it.startedAt, it.endedAt ?: (it.startedAt + it.durationSec * 1000), it.healthConnectId, it.deletedAt != null)
        }
        // Rows already linked to one of these ids may sit outside the window of the others, so fetch them by id too.
        val linked = items.mapNotNull { cardioDao.byHealthConnectId(it.ref.hcId) }
            .map { ExistingCardio(it.id, CardioType.fromStored(it.type), it.startedAt, it.endedAt ?: (it.startedAt + it.durationSec * 1000), it.healthConnectId, it.deletedAt != null) }
        val strength = (workoutDao.finishedInWindowIncludingDeleted(lo, hi) + items.mapNotNull { workoutDao.byHealthConnectId(it.ref.hcId) })
            .distinctBy { it.id }
            .map { ExistingStrength(it.id, it.startedAt, it.finishedAt ?: it.startedAt, it.healthConnectId, it.deletedAt != null) }

        val ops = CardioImportPlanner.plan(items, (cardio + linked).distinctBy { it.id }, strength)
        return repository.apply(ops)
    }

    private suspend fun details(
        run: HealthReader.Run,
        r: ExerciseSessionRecord,
        type: CardioType,
        distanceT: Tally,
        elevationT: Tally,
    ): HcDetails {
        val start = r.startTime
        val end = r.endTime
        val origin = r.metadata.dataOrigin.packageName
        val s = start.toEpochMilli()
        val e = end.toEpochMilli()

        suspend fun <T : androidx.health.connect.client.records.Record> readOrEmpty(
            cls: kotlin.reflect.KClass<T>,
            tally: Tally?,
        ): List<T> {
            if (HealthPermission.getReadPermission(cls) !in run.granted) return emptyList()
            return try {
                source.readAll(cls, start, end)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                if (tally != null && tally.error == null) tally.error = HealthErrors.plain(ex)
                emptyList()
            }
        }

        val distance = readOrEmpty(DistanceRecord::class, distanceT)
            .map { SpanValue(it.startTime.toEpochMilli(), it.endTime.toEpochMilli(), it.distance.inMeters, it.metadata.dataOrigin.packageName) }
        val elevation = readOrEmpty(ElevationGainedRecord::class, elevationT)
            .map { SpanValue(it.startTime.toEpochMilli(), it.endTime.toEpochMilli(), it.elevation.inMeters, it.metadata.dataOrigin.packageName) }
        val kcal = readOrEmpty(ActiveCaloriesBurnedRecord::class, null)
            .map { SpanValue(it.startTime.toEpochMilli(), it.endTime.toEpochMilli(), it.energy.inKilocalories, it.metadata.dataOrigin.packageName) }
        val heart = readOrEmpty(HeartRateRecord::class, null).flatMap { rec ->
            rec.samples.map { HeartSample(it.time.toEpochMilli(), it.beatsPerMinute.toInt(), rec.metadata.dataOrigin.packageName) }
        }
        val hr = HcDetailsMath.heartRate(heart, s, e, origin)
        if (distance.isNotEmpty()) distanceT.records++
        if (elevation.isNotEmpty()) elevationT.records++
        return HcDetails(
            type = type,
            startMs = s,
            endMs = e,
            distanceM = HcDetailsMath.total(distance, s, e, origin),
            avgHeartRate = hr?.first,
            maxHeartRate = hr?.second,
            activeKcal = HcDetailsMath.total(kcal, s, e, origin),
            elevationGainM = HcDetailsMath.total(elevation, s, e, origin),
            dataOrigin = origin,
        )
    }
}
