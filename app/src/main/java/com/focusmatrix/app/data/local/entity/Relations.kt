package com.focusmatrix.app.data.local.entity

import androidx.room.Embedded
import androidx.room.Relation

/** A session row plus aggregate counts, used by list screens. */
data class SessionSummary(
    @Embedded val session: SessionEntity,
    val pickupCount: Int,
    val photoCount: Int,
    /** First note photo: the file on this phone, or its cloud URL when the file isn't here. */
    val firstPhotoPath: String? = null,
    val firstPhotoUrl: String? = null
)

/** A session with all of its child rows, used by the detail screen. */
data class SessionWithDetails(
    @Embedded val session: SessionEntity,
    @Relation(parentColumn = "id", entityColumn = "sessionId")
    val distractions: List<DistractionEntity>,
    @Relation(parentColumn = "id", entityColumn = "sessionId")
    val photos: List<NotePhotoEntity>
)
