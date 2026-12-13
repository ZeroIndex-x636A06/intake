package com.zeroindex.intake.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * One cardio session: a run, walk, ride, row, swim, hike, elliptical or other cardio, logged by hand or imported from Health
 * Connect. It is separate from `workout_session` on purpose: strength history, volume, records and progression read
 * `workout_session` and `set_log` and must never see a row without sets.
 *
 * Storage rules: times are UTC epoch millis, distance and elevation gain are metres, [durationSec] is the length that pace is
 * worked out from. [type] is a `CardioType` name. [endedAt] is null while a live timer runs. [source] is `MANUAL` or
 * `HEALTH_CONNECT`; [healthConnectId] and [dataOrigin] (the app that recorded it) are set once the record is linked to a Health
 * Connect session, which is also how a re-sync recognises it. [syncedFields] lists the figures that came from Health Connect
 * and may still be refreshed from it (comma separated; see `CardioMerge`). Nothing is hard-deleted: [deletedAt] hides it, and
 * a hidden record is not re-imported.
 */
@Serializable
@Entity(
    tableName = "cardio_session",
    indices = [Index("startedAt"), Index("healthConnectId"), Index("deletedAt")],
)
data class CardioSessionEntity(
    @PrimaryKey override val id: String = newId(),
    val type: String,
    val startedAt: Long,
    val endedAt: Long? = null,
    val durationSec: Long = 0,
    val distanceM: Double? = null,
    val avgHeartRate: Int? = null,
    val maxHeartRate: Int? = null,
    val activeKcal: Double? = null,
    val elevationGainM: Double? = null,
    val notes: String? = null,
    val source: String = "MANUAL",
    val healthConnectId: String? = null,
    val dataOrigin: String? = null,
    val syncedFields: String? = null,
    override val createdAt: Long,
    override val updatedAt: Long,
    override val deletedAt: Long? = null,
) : Audited
