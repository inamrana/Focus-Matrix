package com.focusmatrix.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One Flip-to-Focus study session.
 * Times are epoch millis; [focusedSeconds] excludes time spent picked up / paused.
 */
@Entity(
    tableName = "sessions",
    indices = [Index("startTime"), Index("subject")]
)
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val remoteId: String? = null,
    val subject: String,
    val startTime: Long,
    val endTime: Long,
    val targetMinutes: Int,
    val focusedSeconds: Long,
    val focusScore: Int,
    val quickNote: String = "",
    val syncStatus: SyncStatus = SyncStatus.PENDING,
    val updatedAt: Long = System.currentTimeMillis()
)
