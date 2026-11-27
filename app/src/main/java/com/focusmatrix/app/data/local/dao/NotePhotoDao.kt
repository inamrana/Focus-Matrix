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

    /** Photos still to upload; UPLOADING is included so an upload interrupted by a crash is retried. */
    @Query("SELECT * FROM note_photos WHERE uploadStatus != 'UPLOADED' AND localPath IS NOT NULL ORDER BY createdAt")
    suspend fun getPendingUploads(): List<NotePhotoEntity>

    @Query("SELECT COUNT(*) FROM note_photos WHERE uploadStatus != 'UPLOADED'")
    fun observePendingUploadCount(): Flow<Int>

    @Query("SELECT * FROM note_photos WHERE sessionId = :sessionId ORDER BY createdAt")
    suspend fun getForSession(sessionId: Long): List<NotePhotoEntity>

    @Query("SELECT * FROM note_photos WHERE id = :id")
    suspend fun getById(id: Long): NotePhotoEntity?

    @Query("UPDATE note_photos SET uploadStatus = :status WHERE id = :id")
    suspend fun setStatus(id: Long, status: UploadStatus)

    @Query("UPDATE note_photos SET uploadStatus = 'UPLOADED', remoteUrl = :url WHERE id = :id")
    suspend fun markUploaded(id: Long, url: String)
}
