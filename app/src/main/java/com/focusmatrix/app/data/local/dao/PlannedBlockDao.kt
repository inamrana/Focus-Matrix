package com.focusmatrix.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.focusmatrix.app.data.local.entity.PlannedBlockEntity
import com.focusmatrix.app.data.local.entity.SyncStatus
import kotlinx.coroutines.flow.Flow

/** Every read for the UI skips rows marked [PlannedBlockEntity.deleted] (waiting for cloud delete). */
@Dao
interface PlannedBlockDao {

    @Insert
    suspend fun insert(block: PlannedBlockEntity): Long

    @Insert
    suspend fun insertAll(blocks: List<PlannedBlockEntity>)

    @Update
    suspend fun update(block: PlannedBlockEntity)

    @Query("DELETE FROM planned_blocks WHERE id = :id")
    suspend fun hardDelete(id: Long)

    /** Hides the block now; the sync worker deletes the cloud copy and then the row. */
    @Query("UPDATE planned_blocks SET deleted = 1, syncStatus = 'PENDING' WHERE id = :id")
    suspend fun markDeleted(id: Long)

    @Query("SELECT * FROM planned_blocks WHERE id = :id AND deleted = 0")
    suspend fun getById(id: Long): PlannedBlockEntity?

    @Query("SELECT * FROM planned_blocks WHERE deleted = 0 AND startTime >= :from AND startTime < :to ORDER BY startTime")
    fun observeBetween(from: Long, to: Long): Flow<List<PlannedBlockEntity>>

    @Query("SELECT * FROM planned_blocks WHERE deleted = 0 AND startTime >= :now ORDER BY startTime LIMIT 1")
    fun observeNext(now: Long): Flow<PlannedBlockEntity?>

    /** All live blocks with a reminder switched on (the scheduler drops the ones already started). */
    @Query("SELECT * FROM planned_blocks WHERE deleted = 0 AND reminderEnabled = 1 ORDER BY startTime")
    fun observeWithReminders(): Flow<List<PlannedBlockEntity>>

    @Query("SELECT * FROM planned_blocks WHERE deleted = 0 AND reminderEnabled = 1 AND startTime >= :now ORDER BY startTime")
    suspend fun getUpcomingWithReminders(now: Long): List<PlannedBlockEntity>

    /** Includes deleted rows, so a pull doesn't bring back a block that is waiting to be deleted. */
    @Query("SELECT * FROM planned_blocks WHERE remoteId = :remoteId LIMIT 1")
    suspend fun getByRemoteId(remoteId: String): PlannedBlockEntity?

    @Query("UPDATE planned_blocks SET syncStatus = 'SYNCED', remoteId = :remoteId WHERE id = :id")
    suspend fun markSynced(id: Long, remoteId: String)

    @Query("SELECT * FROM planned_blocks WHERE syncStatus = :status")
    suspend fun getByStatus(status: SyncStatus = SyncStatus.PENDING): List<PlannedBlockEntity>
}
