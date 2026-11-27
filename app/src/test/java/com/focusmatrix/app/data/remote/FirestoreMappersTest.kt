package com.focusmatrix.app.data.remote

import com.focusmatrix.app.data.local.entity.DistractionEntity
import com.focusmatrix.app.data.local.entity.DistractionType
import com.focusmatrix.app.data.local.entity.NotePhotoEntity
import com.focusmatrix.app.data.local.entity.PlannedBlockEntity
import com.focusmatrix.app.data.local.entity.SessionEntity
import com.focusmatrix.app.data.local.entity.SyncStatus
import com.focusmatrix.app.data.local.entity.UploadStatus
import com.focusmatrix.app.data.local.entity.UserProfileEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FirestoreMappersTest {

    private val session = SessionEntity(
        id = 7,
        subject = "DSA",
        startTime = 1_700_000_000_000,
        endTime = 1_700_003_000_000,
        targetMinutes = 50,
        focusedSeconds = 2_940,
        focusScore = 86,
        quickNote = "Dijkstra",
        updatedAt = 1_700_003_100_000
    )

    private val distraction = DistractionEntity(
        id = 3,
        sessionId = 7,
        offsetSeconds = 1_142,
        occurredAt = 1_700_001_142_000,
        type = DistractionType.FLIP_FACE_UP,
        zBefore = -9.79f,
        zAfter = 4.12f,
        motionPeak = 2.8f,
        proximityNearBefore = true,
        proximityNearAfter = false,
        reason = "Call",
        secondsAway = 48
    )

    /** Firestore hands numbers back as Long / Double, so simulate that before reading. */
    private fun firestoreRoundTrip(map: Map<String, Any?>): Map<String, Any?> = map.mapValues { (_, v) ->
        when (v) {
            is Int -> v.toLong()
            is Float -> v.toDouble()
            is List<*> -> v.map { item ->
                @Suppress("UNCHECKED_CAST")
                (item as? Map<String, Any?>)?.let { firestoreRoundTrip(it) } ?: item
            }
            else -> v
        }
    }

    @Test
    fun session_roundTripKeepsFieldsAndMarksSynced() {
        val map = firestoreRoundTrip(FirestoreMappers.sessionToMap(session, listOf(distraction)))
        val back = FirestoreMappers.sessionFromMap("abc123", map)

        assertEquals("abc123", back.remoteId)
        assertEquals(0L, back.id) // Room assigns a fresh local id
        assertEquals(session.subject, back.subject)
        assertEquals(session.startTime, back.startTime)
        assertEquals(session.endTime, back.endTime)
        assertEquals(session.targetMinutes, back.targetMinutes)
        assertEquals(session.focusedSeconds, back.focusedSeconds)
        assertEquals(session.focusScore, back.focusScore)
        assertEquals(session.quickNote, back.quickNote)
        assertEquals(session.updatedAt, back.updatedAt)
        assertEquals(SyncStatus.SYNCED, back.syncStatus)
    }

    @Test
    fun distractions_areEmbeddedAndRestoredWithSensorValues() {
        val map = firestoreRoundTrip(FirestoreMappers.sessionToMap(session, listOf(distraction)))
        val back = FirestoreMappers.distractionsFromMap(sessionId = 99, map = map).single()

        assertEquals(99L, back.sessionId)
        assertEquals(DistractionType.FLIP_FACE_UP, back.type)
        assertEquals(1_142L, back.offsetSeconds)
        assertEquals(-9.79f, back.zBefore, 0.001f)
        assertEquals(4.12f, back.zAfter, 0.001f)
        assertEquals(2.8f, back.motionPeak, 0.001f)
        assertEquals(true, back.proximityNearBefore)
        assertEquals(false, back.proximityNearAfter)
        assertEquals("Call", back.reason)
        assertEquals(48, back.secondsAway)
    }

    @Test
    fun missingFields_fallBackToSafeDefaults() {
        val back = FirestoreMappers.sessionFromMap("x", mapOf("subject" to null))
        assertEquals("Untitled", back.subject)
        assertEquals(0, back.focusScore)
        assertEquals(emptyList<DistractionEntity>(), FirestoreMappers.distractionsFromMap(1, emptyMap()))
    }

    @Test
    fun block_roundTrip() {
        val block = PlannedBlockEntity(subject = "DSA", title = "DSA revision", startTime = 123L, durationMinutes = 50, reminderEnabled = false)
        val back = FirestoreMappers.blockFromMap("b1", firestoreRoundTrip(FirestoreMappers.blockToMap(block)))
        assertEquals("b1", back.remoteId)
        assertEquals(block.title, back.title)
        assertEquals(block.durationMinutes, back.durationMinutes)
        assertEquals(false, back.reminderEnabled)
    }

    @Test
    fun profileMerge_takesCloudPreferencesButKeepsLocalOnlyFields() {
        val local = UserProfileEntity(uid = "u1", name = "Local", avatarLocalPath = "/data/avatar.jpg", lastSyncedAt = null)
        val cloud = firestoreRoundTrip(
            FirestoreMappers.profileToMap(UserProfileEntity(name = "Inam", email = "a@b.co", pickupSensitivity = 2.2f, autoSync = false))
        )
        val merged = FirestoreMappers.mergeProfile(local, cloud)
        assertEquals("Inam", merged.name)
        assertEquals(2.2f, merged.pickupSensitivity, 0.001f)
        assertEquals(false, merged.autoSync)
        assertEquals("u1", merged.uid)
        assertEquals("/data/avatar.jpg", merged.avatarLocalPath)
        assertNull(merged.avatarUrl)
        assertEquals(SyncStatus.SYNCED, merged.syncStatus)
    }

    @Test
    fun emailValidation() {
        assertNull(AuthRepository.validate("student@nu.edu.pk", "secret1"))
        assertEquals("Enter your email.", AuthRepository.validate(" ", "secret1"))
        assertEquals("That doesn't look like a valid email.", AuthRepository.validate("student@", "secret1"))
        assertEquals("Password must be at least 6 characters.", AuthRepository.validate("a@b.co", "123"))
        assertNull(AuthRepository.validate("a@b.co", null))
    }

    @Test
    fun photos_onlyUploadedUrlsAreStoredAndRestored() {
        val photos = listOf(
            NotePhotoEntity(id = 2, sessionId = 7, localPath = "/p/b.jpg", remoteUrl = "https://res.cloudinary.com/x/image/upload/b.jpg",
                uploadStatus = UploadStatus.UPLOADED, createdAt = 20),
            NotePhotoEntity(id = 1, sessionId = 7, localPath = "/p/a.jpg", remoteUrl = "https://res.cloudinary.com/x/image/upload/a.jpg",
                uploadStatus = UploadStatus.UPLOADED, createdAt = 10),
            NotePhotoEntity(id = 3, sessionId = 7, localPath = "/p/c.jpg", uploadStatus = UploadStatus.LOCAL_ONLY, createdAt = 30)
        )
        val map = firestoreRoundTrip(FirestoreMappers.sessionToMap(session, emptyList(), photos))
        val back = FirestoreMappers.photosFromMap(sessionId = 42, map = map)

        assertEquals(2, back.size) // the photo still on the phone isn't in the cloud document
        assertEquals("https://res.cloudinary.com/x/image/upload/a.jpg", back[0].remoteUrl) // oldest first
        assertEquals(10L, back[0].createdAt)
        assertEquals(42L, back[0].sessionId)
        assertNull(back[0].localPath)
        assertEquals(UploadStatus.UPLOADED, back[0].uploadStatus)
        assertEquals(emptyList<NotePhotoEntity>(), FirestoreMappers.photosFromMap(1, emptyMap()))
    }

    @Test
    fun profileMerge_newCloudAvatarReplacesStaleLocalFile() {
        val local = UserProfileEntity(avatarLocalPath = "/data/old.jpg", avatarUrl = "https://old")
        val sameAvatar = FirestoreMappers.mergeProfile(local, mapOf("avatarUrl" to "https://old"))
        assertEquals("/data/old.jpg", sameAvatar.avatarLocalPath)

        val newAvatar = FirestoreMappers.mergeProfile(local, mapOf("avatarUrl" to "https://new"))
        assertEquals("https://new", newAvatar.avatarUrl)
        assertNull(newAvatar.avatarLocalPath)
    }
}
