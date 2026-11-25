package com.focusmatrix.app.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** A photo of handwritten notes attached to a session (saved locally, then uploaded). */
@Entity(
    tableName = "note_photos",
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
data class NotePhotoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val localPath: String? = null,
    val remoteUrl: String? = null,
    val uploadStatus: UploadStatus = UploadStatus.LOCAL_ONLY,
    val createdAt: Long = System.currentTimeMillis()
)
