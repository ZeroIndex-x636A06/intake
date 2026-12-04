package com.zeroindex.intake.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.zeroindex.intake.data.db.entity.CardioSessionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CardioDao {
    @Upsert suspend fun upsert(row: CardioSessionEntity)
    @Upsert suspend fun upsertAll(rows: List<CardioSessionEntity>)

    @Query("SELECT * FROM cardio_session WHERE id = :id AND deletedAt IS NULL")
    suspend fun find(id: String): CardioSessionEntity?

    @Query("SELECT * FROM cardio_session WHERE id = :id AND deletedAt IS NULL")
    fun observe(id: String): Flow<CardioSessionEntity?>

    /** Finished, visible sessions, newest first (the log, the calendar, the Train tab). */
    @Query("SELECT * FROM cardio_session WHERE deletedAt IS NULL AND endedAt IS NOT NULL ORDER BY startedAt DESC")
    fun observeFinished(): Flow<List<CardioSessionEntity>>

    /** The live timer, if one is running. */
    @Query("SELECT * FROM cardio_session WHERE deletedAt IS NULL AND endedAt IS NULL ORDER BY startedAt DESC LIMIT 1")
    fun observeInProgress(): Flow<CardioSessionEntity?>

    @Query("SELECT * FROM cardio_session WHERE deletedAt IS NULL AND endedAt IS NULL ORDER BY startedAt DESC LIMIT 1")
    suspend fun inProgress(): CardioSessionEntity?

    /** Every row in a time window, deleted ones included: the matching rule must see a hidden record to avoid re-creating it. */
    @Query("SELECT * FROM cardio_session WHERE startedAt < :to AND COALESCE(endedAt, startedAt + durationSec * 1000) > :from")
    suspend fun inWindowIncludingDeleted(from: Long, to: Long): List<CardioSessionEntity>

    @Query("SELECT * FROM cardio_session WHERE healthConnectId = :hcId LIMIT 1")
    suspend fun byHealthConnectId(hcId: String): CardioSessionEntity?

    @Query("UPDATE cardio_session SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)

    @Query("UPDATE cardio_session SET deletedAt = NULL, updatedAt = :now WHERE id = :id")
    suspend fun restore(id: String, now: Long)

    @Query("SELECT MAX(updatedAt) FROM cardio_session")
    fun observeLastChange(): Flow<Long?>
}
