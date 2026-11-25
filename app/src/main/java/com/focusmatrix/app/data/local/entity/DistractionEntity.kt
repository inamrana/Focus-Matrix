package com.focusmatrix.app.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A physical-handling distraction detected during a session, with the raw
 * sensor readings that triggered it (accelerometer Z, motion spike, proximity).
 */
@Entity(
    tableName = "distractions",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sessionId")]
)
data class DistractionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    /** Seconds into the session when the distraction started. */
    val offsetSeconds: Long,
    val occurredAt: Long,
    val type: DistractionType,
    val zBefore: Float,
    val zAfter: Float,
    val motionPeak: Float,
    val proximityNearBefore: Boolean,
    val proximityNearAfter: Boolean,
    val reason: String? = null,
    /** How long the phone stayed off the desk before going face-down again. */
    val secondsAway: Int = 0,
    val syncStatus: SyncStatus = SyncStatus.PENDING
)
