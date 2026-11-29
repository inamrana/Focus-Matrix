package com.focusmatrix.app.data.sync

import androidx.room.withTransaction
import com.focusmatrix.app.data.local.FocusDatabase
import com.focusmatrix.app.data.local.entity.SyncStatus
import com.focusmatrix.app.data.local.entity.UploadStatus
import com.focusmatrix.app.data.local.entity.UserProfileEntity
import com.focusmatrix.app.data.remote.FirestoreMappers
import com.focusmatrix.app.data.remote.ImageUploader
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.tasks.await
import java.io.File
import java.io.IOException

/**
 * Moves data between Room (source of truth on the phone) and Firestore.
 *
 * uploadImages(): POSTs new avatar / note photos to Cloudinary (Retrofit) and stores their URLs.
 * push(): uploads every row marked PENDING, then marks it SYNCED.
 * pull(): downloads the user's cloud data after a fresh sign-in (restore on a new phone).
 */
class SyncRepository(
    private val db: FocusDatabase,
    private val imageUploader: ImageUploader = ImageUploader(),
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    data class Result(val uploaded: Int, val downloaded: Int, val imagesUploaded: Int)

    private fun userDoc(uid: String): DocumentReference = firestore.collection("users").document(uid)
    private fun sessions(uid: String): CollectionReference = userDoc(uid).collection("sessions")
    private fun blocks(uid: String): CollectionReference = userDoc(uid).collection("blocks")

    /** Full sync: push local changes first (so they aren't overwritten), then pull anything new. */
    suspend fun sync(uid: String): Result {
        var images = uploadImages(uid)
        var up = push(uid)
        // Edits made while this sync was running (a note, a reason, a new photo) are still PENDING.
        // The work request stays queued until this run ends, so pick them up here instead of waiting
        // for the next trigger.
        var rounds = 1
        while (rounds < MAX_PUSH_ROUNDS && hasPendingChanges()) {
            val more = uploadImages(uid)
            images = ImageResult(images.uploaded + more.uploaded, more.retryLater)
            up += push(uid)
            rounds++
        }
        val down = pull(uid)
        db.userProfileDao().setLastSynced(System.currentTimeMillis())
        // Rows are safe in Firestore; ask WorkManager to retry the photos that hit a network error.
        if (images.retryLater > 0) throw IOException("${images.retryLater} photo(s) couldn't be uploaded yet")
        return Result(up, down, images.uploaded)
    }

    data class ImageResult(val uploaded: Int, val retryLater: Int)

    private suspend fun hasPendingChanges(): Boolean =
        db.sessionDao().getPendingFinished().isNotEmpty() ||
            db.plannedBlockDao().getByStatus(SyncStatus.PENDING).isNotEmpty() ||
            db.userProfileDao().get()?.syncStatus == SyncStatus.PENDING

    private companion object {
        const val MAX_PUSH_ROUNDS = 3
    }

    /**
     * Uploads the avatar and note photos that only exist on this phone. A session whose photo
     * was uploaded is marked PENDING so the push below writes the new URL into its document.
     */
    suspend fun uploadImages(uid: String): ImageResult {
        if (!imageUploader.isConfigured) return ImageResult(0, 0)
        var uploaded = 0
        var retry = 0

        val profileDao = db.userProfileDao()
        val profile = profileDao.get()
        val avatarPath = profile?.avatarLocalPath
        if (avatarPath != null && profile.avatarUrl == null) {
            try {
                val url = imageUploader.upload(File(avatarPath), "focusmatrix/$uid/avatar")
                if (profileDao.setAvatarUrl(avatarPath, url) > 0) uploaded++
            } catch (e: IOException) {
                retry++
            } catch (e: ImageUploader.UploadRejectedException) {
                // Not retryable (e.g. corrupt file); keep the local avatar and move on.
            }
        }

        val photoDao = db.notePhotoDao()
        for (photo in photoDao.getPendingUploads()) {
            val file = File(photo.localPath ?: continue)
            if (!file.exists()) {
                photoDao.delete(photo) // the file is gone and was never uploaded: nothing to keep
                continue
            }
            photoDao.setStatus(photo.id, UploadStatus.UPLOADING)
            try {
                val url = imageUploader.upload(file, "focusmatrix/$uid/notes")
                db.withTransaction {
                    photoDao.markUploaded(photo.id, url)
                    db.sessionDao().markPending(photo.sessionId)
                }
                uploaded++
            } catch (e: IOException) {
                photoDao.setStatus(photo.id, UploadStatus.FAILED)
                retry++
            } catch (e: ImageUploader.UploadRejectedException) {
                photoDao.setStatus(photo.id, UploadStatus.FAILED)
            }
        }
        return ImageResult(uploaded, retry)
    }

    suspend fun push(uid: String): Int {
        var count = 0
        val sessionDao = db.sessionDao()
        val distractionDao = db.distractionDao()

        for (session in sessionDao.getPendingFinished()) {
            val doc = session.remoteId?.let { sessions(uid).document(it) } ?: sessions(uid).document()
            // Save the id first so a retry after a crash updates the same document instead of duplicating it.
            if (session.remoteId == null) sessionDao.setRemoteId(session.id, doc.id)
            val distractions = distractionDao.getForSession(session.id)
            val photos = db.notePhotoDao().getForSession(session.id)
            doc.set(FirestoreMappers.sessionToMap(session, distractions, photos)).await()
            db.withTransaction {
                // Only mark synced if nobody edited the row while it was uploading.
                if (sessionDao.markSynced(session.id, doc.id, session.updatedAt) > 0) {
                    distractionDao.markSyncedForSession(session.id)
                }
            }
            count++
        }

        val blockDao = db.plannedBlockDao()
        for (block in blockDao.getByStatus(SyncStatus.PENDING)) {
            if (block.deleted) {
                block.remoteId?.let { blocks(uid).document(it).delete().await() }
                blockDao.hardDelete(block.id)
                count++
                continue
            }
            val doc = block.remoteId?.let { blocks(uid).document(it) } ?: blocks(uid).document()
            doc.set(FirestoreMappers.blockToMap(block)).await()
            blockDao.markSynced(block.id, doc.id)
            count++
        }

        val profileDao = db.userProfileDao()
        val profile = profileDao.get()
        if (profile != null && profile.syncStatus == SyncStatus.PENDING) {
            userDoc(uid).set(FirestoreMappers.profileToMap(profile), SetOptions.merge()).await()
            profileDao.markSynced(System.currentTimeMillis())
            count++
        }
        return count
    }

    /**
     * Downloads cloud rows that aren't on this phone yet, and refreshes rows that are synced locally
     * but newer in the cloud. Rows with unsent local edits are left alone.
     */
    suspend fun pull(uid: String): Int {
        var count = 0
        val sessionDao = db.sessionDao()
        val distractionDao = db.distractionDao()
        val photoDao = db.notePhotoDao()

        val remoteSessions = sessions(uid).get().await()
        for (doc in remoteSessions.documents) {
            val data = doc.data ?: continue
            val remote = FirestoreMappers.sessionFromMap(doc.id, data)
            val local = sessionDao.getByRemoteId(doc.id)
            when {
                local == null -> db.withTransaction {
                    val id = sessionDao.insert(remote)
                    distractionDao.insertAll(FirestoreMappers.distractionsFromMap(id, data))
                    FirestoreMappers.photosFromMap(id, data).forEach { photoDao.insert(it) }
                    count++
                }
                local.syncStatus == SyncStatus.SYNCED && remote.updatedAt > local.updatedAt -> db.withTransaction {
                    sessionDao.update(remote.copy(id = local.id))
                    // Photos added on another phone: add the URLs this phone doesn't know yet.
                    val known = photoDao.getForSession(local.id).mapNotNull { it.remoteUrl }.toSet()
                    FirestoreMappers.photosFromMap(local.id, data)
                        .filter { it.remoteUrl !in known }
                        .forEach { photoDao.insert(it) }
                    count++
                }
            }
        }

        val blockDao = db.plannedBlockDao()
        for (doc in blocks(uid).get().await().documents) {
            val data = doc.data ?: continue
            if (blockDao.getByRemoteId(doc.id) == null) {
                blockDao.insert(FirestoreMappers.blockFromMap(doc.id, data))
                count++
            }
        }

        val profileDao = db.userProfileDao()
        val local = profileDao.get() ?: UserProfileEntity()
        if (local.syncStatus == SyncStatus.SYNCED || local.lastSyncedAt == null) {
            userDoc(uid).get().await().data?.let { profileDao.upsert(FirestoreMappers.mergeProfile(local, it)) }
        }
        return count
    }
}
