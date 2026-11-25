package com.focusmatrix.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Single-row table holding the signed-in user's profile and preferences. */
@Entity(tableName = "user_profile")
data class UserProfileEntity(
    @PrimaryKey val id: Int = PROFILE_ID,
    val uid: String? = null,
    val name: String = "Student",
    val email: String = "",
    val avatarLocalPath: String? = null,
    val avatarUrl: String? = null,
    /** Motion threshold in m/s² above which a pickup is logged. */
    val pickupSensitivity: Float = DEFAULT_SENSITIVITY,
    val dailyTargetMinutes: Int = 180,
    val notifyBlockReminders: Boolean = true,
    val notifyStreaks: Boolean = true,
    val notifySyncAlerts: Boolean = true,
    val autoSync: Boolean = true,
    val lastSyncedAt: Long? = null,
    val syncStatus: SyncStatus = SyncStatus.PENDING
) {
    val initials: String
        get() = name.trim().split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .let { parts ->
                when {
                    parts.isEmpty() -> "?"
                    parts.size == 1 -> parts[0].take(2)
                    else -> "${parts.first()[0]}${parts.last()[0]}"
                }
            }.uppercase()

    companion object {
        const val PROFILE_ID = 1
        const val DEFAULT_SENSITIVITY = 1.5f
    }
}
