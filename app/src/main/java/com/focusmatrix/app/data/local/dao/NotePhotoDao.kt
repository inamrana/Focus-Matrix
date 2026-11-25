package com.focusmatrix.app.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.focusmatrix.app.data.local.entity.NotePhotoEntity
import com.focusmatrix.app.data.local.entity.UploadStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface NotePhotoDao {

    @Insert
    suspend fun insert(photo: NotePhotoEntity): Long

    @Update
    suspend fun update(photo: NotePhotoEntity)

    @Delete
    suspend fun delete(photo: NotePhotoEntity)

    @Query("SELECT * FROM note_photos WHERE sessionId = :sessionId ORDER BY createdAt")
    fun observeForSession(sessionId: Long): Flow<List<NotePhotoEntity>>

    @Query("SELECT * FROM note_photos WHERE uploadStatus IN (:statuses)")
    suspend fun getByStatus(
        statuses: List<UploadStatus> = listOf(UploadStatus.LOCAL_ONLY, UploadStatus.FAILED)
    ): List<NotePhotoEntity>
}
