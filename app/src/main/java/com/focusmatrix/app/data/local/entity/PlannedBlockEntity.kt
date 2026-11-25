package com.focusmatrix.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** A study block scheduled in the Planner. */
@Entity(tableName = "planned_blocks", indices = [Index("startTime")])
data class PlannedBlockEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val remoteId: String? = null,
    val subject: String,
    val title: String,
    val startTime: Long,
    val durationMinutes: Int,
    val reminderEnabled: Boolean = true,
    val syncStatus: SyncStatus = SyncStatus.PENDING
)
