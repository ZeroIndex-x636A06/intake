package com.zeroindex.intake.data.backup

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.data.db.dao.ExportDao
import com.zeroindex.intake.data.db.entity.CardioSessionEntity
import com.zeroindex.intake.data.db.entity.WorkoutSessionEntity
import com.zeroindex.intake.domain.cardio.CardioSource
import com.zeroindex.intake.domain.training.log.LogCardio
import com.zeroindex.intake.domain.training.log.TrainingLog
import java.lang.reflect.Proxy
import kotlinx.serialization.json.Json
import org.junit.Test

/** Cardio sessions travel in exports, backups and sync as an ordinary table, and strength history is unaffected. */
class CardioBackupTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }

    private val imported = CardioSessionEntity(
        id = "hc-cardio-abc", type = "RUN", startedAt = 1_800_000_000_000, endedAt = 1_800_001_800_000, durationSec = 1_800,
        distanceM = 5_200.0, avgHeartRate = 150, maxHeartRate = 178, activeKcal = 330.0, elevationGainM = 42.0, notes = "Easy, \"windy\" day",
        source = CardioSource.HEALTH_CONNECT.name, healthConnectId = "abc", dataOrigin = "com.watch", syncedFields = "avgHr,distance,time",
        createdAt = 1, updatedAt = 2,
    )
    private val manualDeleted = CardioSessionEntity(
        id = "m1", type = "CYCLE", startedAt = 5, endedAt = null, durationSec = 0, createdAt = 1, updatedAt = 9, deletedAt = 9,
    )

    @Test fun aCardioRowRoundTripsThroughTheExportFormat() {
        for (row in listOf(imported, manualDeleted)) {
            val text = json.encodeToString(CardioSessionEntity.serializer(), row)
            assertThat(json.decodeFromString(CardioSessionEntity.serializer(), text)).isEqualTo(row)
        }
    }

    @Test fun anOlderCardioRowWithOnlyTheRequiredFieldsStillDecodes() {
        val row = json.decodeFromString(
            CardioSessionEntity.serializer(),
            """{"id":"x","type":"WALK","startedAt":1,"createdAt":1,"updatedAt":1}""",
        )
        assertThat(row.source).isEqualTo("MANUAL")
        assertThat(row.distanceM).isNull()
        assertThat(row.deletedAt).isNull()
    }

    @Test fun anOldWorkoutFileWithoutTheHealthConnectIdStillDecodes() {
        val old = """{"id":"s1","startedAt":1,"createdAt":1,"updatedAt":1}"""
        assertThat(json.decodeFromString(WorkoutSessionEntity.serializer(), old).healthConnectId).isNull()
        val linked = WorkoutSessionEntity(id = "s2", startedAt = 1, healthConnectId = "hc-9", createdAt = 1, updatedAt = 1)
        val text = json.encodeToString(WorkoutSessionEntity.serializer(), linked)
        assertThat(json.decodeFromString(WorkoutSessionEntity.serializer(), text)).isEqualTo(linked)
    }

    @Test fun theCardioTableIsInTheBackupAndSyncTableList() {
        val dao = Proxy.newProxyInstance(ExportDao::class.java.classLoader, arrayOf(ExportDao::class.java)) { _, _, _ -> null } as ExportDao
        val tables = backupTables(dao).map { it.name }
        assertThat(tables).contains("cardio_session")
        assertThat(tables).contains("workout_session")
        assertThat(tables.toSet().size).isEqualTo(tables.size)
    }

    @Test fun cardioRowsAddNoVolumeSetsOrRecordsToTheTrainingLog() {
        val rows = TrainingLog.cardioRows(
            listOf(LogCardio("c1", com.zeroindex.intake.domain.cardio.CardioType.RUN, 1_800_000_000_000, 1_800, 5_000.0, 300.0, true)),
        )
        val row = rows.single()
        assertThat(row.title).isEqualTo("Run")
        assertThat(row.volumeKg).isEqualTo(0.0)
        assertThat(row.workingSets).isEqualTo(0)
        assertThat(row.prCount).isEqualTo(0)
        assertThat(row.cardio!!.distanceM).isEqualTo(5_000.0)
        val weeks = TrainingLog.weeks(rows, 1_800_000_000_000, java.time.ZoneOffset.UTC)
        assertThat(weeks.single().sessions).hasSize(1)
        assertThat(weeks.single().volumeKg).isEqualTo(0.0)
    }
}
