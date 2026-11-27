package com.focusmatrix.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.focusmatrix.app.data.local.entity.UserProfileEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface UserProfileDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfMissing(profile: UserProfileEntity)

    @Upsert
    suspend fun upsert(profile: UserProfileEntity)

    @Query("UPDATE user_profile SET syncStatus = 'SYNCED', lastSyncedAt = :at WHERE id = ${UserProfileEntity.PROFILE_ID}")
    suspend fun markSynced(at: Long)

    @Query("UPDATE user_profile SET lastSyncedAt = :at WHERE id = ${UserProfileEntity.PROFILE_ID}")
    suspend fun setLastSynced(at: Long)

    /** Stores the uploaded avatar URL (only if the same local file is still the chosen avatar). */
    @Query(
        "UPDATE user_profile SET avatarUrl = :url, syncStatus = 'PENDING' " +
            "WHERE id = ${UserProfileEntity.PROFILE_ID} AND avatarLocalPath = :localPath"
    )
    suspend fun setAvatarUrl(localPath: String, url: String): Int

    @Query("SELECT * FROM user_profile WHERE id = ${UserProfileEntity.PROFILE_ID}")
    suspend fun get(): UserProfileEntity?

    @Query("SELECT * FROM user_profile WHERE id = ${UserProfileEntity.PROFILE_ID}")
    fun observe(): Flow<UserProfileEntity?>
}
