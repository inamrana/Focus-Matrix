package com.focusmatrix.app.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.focusmatrix.app.data.local.entity.PlannedBlockEntity
import com.focusmatrix.app.data.local.entity.SyncStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface PlannedBlockDao {

    @Insert
    suspend fun insert(block: PlannedBlockEntity): Long

    @Insert
    suspend fun insertAll(blocks: List<PlannedBlockEntity>)

    @Update
    suspend fun update(block: PlannedBlockEntity)

    @Delete
    suspend fun delete(block: PlannedBlockEntity)

    @Query("SELECT * FROM planned_blocks WHERE id = :id")
    suspend fun getById(id: Long): PlannedBlockEntity?

    @Query("SELECT * FROM planned_blocks WHERE startTime >= :from AND startTime < :to ORDER BY startTime")
    fun observeBetween(from: Long, to: Long): Flow<List<PlannedBlockEntity>>

    @Query("SELECT * FROM planned_blocks WHERE startTime >= :now ORDER BY startTime LIMIT 1")
    fun observeNext(now: Long): Flow<PlannedBlockEntity?>

    @Query("SELECT * FROM planned_blocks WHERE startTime >= :now AND reminderEnabled = 1")
    suspend fun getUpcomingWithReminders(now: Long): List<PlannedBlockEntity>

    @Query("SELECT * FROM planned_blocks WHERE remoteId = :remoteId LIMIT 1")
    suspend fun getByRemoteId(remoteId: String): PlannedBlockEntity?

    @Query("UPDATE planned_blocks SET syncStatus = 'SYNCED', remoteId = :remoteId WHERE id = :id")
    suspend fun markSynced(id: Long, remoteId: String)

    @Query("SELECT * FROM planned_blocks WHERE syncStatus = :status")
    suspend fun getByStatus(status: SyncStatus = SyncStatus.PENDING): List<PlannedBlockEntity>
}
