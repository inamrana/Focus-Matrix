package com.focusmatrix.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.focusmatrix.app.data.local.entity.DistractionEntity
import com.focusmatrix.app.data.local.entity.SyncStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface DistractionDao {

    @Insert
    suspend fun insert(distraction: DistractionEntity): Long

    @Insert
    suspend fun insertAll(distractions: List<DistractionEntity>)

    @Update
    suspend fun update(distraction: DistractionEntity)

    @Query("UPDATE distractions SET secondsAway = :seconds, syncStatus = 'PENDING' WHERE id = :id")
    suspend fun setSecondsAway(id: Long, seconds: Int)

    @Query("UPDATE distractions SET reason = :reason, syncStatus = 'PENDING' WHERE id = :id")
    suspend fun setReason(id: Long, reason: String?)

    @Query("SELECT * FROM distractions WHERE id = :id")
    suspend fun getById(id: Long): DistractionEntity?

    @Query("SELECT * FROM distractions WHERE sessionId = :sessionId ORDER BY offsetSeconds")
    suspend fun getForSession(sessionId: Long): List<DistractionEntity>

    @Query("UPDATE distractions SET syncStatus = 'SYNCED' WHERE sessionId = :sessionId")
    suspend fun markSyncedForSession(sessionId: Long)

    @Query("SELECT * FROM distractions WHERE sessionId = :sessionId ORDER BY offsetSeconds")
    fun observeForSession(sessionId: Long): Flow<List<DistractionEntity>>

    @Query("SELECT * FROM distractions WHERE occurredAt >= :from AND occurredAt < :to")
    fun observeBetween(from: Long, to: Long): Flow<List<DistractionEntity>>

    @Query("SELECT * FROM distractions WHERE syncStatus = :status")
    suspend fun getByStatus(status: SyncStatus = SyncStatus.PENDING): List<DistractionEntity>
}
