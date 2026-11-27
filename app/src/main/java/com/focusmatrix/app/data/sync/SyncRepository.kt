package com.focusmatrix.app.data.sync

import androidx.room.withTransaction
import com.focusmatrix.app.data.local.FocusDatabase
import com.focusmatrix.app.data.local.entity.SyncStatus
import com.focusmatrix.app.data.local.entity.UserProfileEntity
import com.focusmatrix.app.data.remote.FirestoreMappers
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.tasks.await

/**
 * Moves data between Room (source of truth on the phone) and Firestore.
 *
 * push(): uploads every row marked PENDING, then marks it SYNCED.
 * pull(): downloads the user's cloud data after a fresh sign-in (restore on a new phone).
 */
class SyncRepository(
    private val db: FocusDatabase,
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    data class Result(val uploaded: Int, val downloaded: Int)

    private fun userDoc(uid: String): DocumentReference = firestore.collection("users").document(uid)
    private fun sessions(uid: String): CollectionReference = userDoc(uid).collection("sessions")
    private fun blocks(uid: String): CollectionReference = userDoc(uid).collection("blocks")

    /** Full sync: push local changes first (so they aren't overwritten), then pull anything new. */
    suspend fun sync(uid: String): Result {
        val up = push(uid)
        val down = pull(uid)
        db.userProfileDao().setLastSynced(System.currentTimeMillis())
        return Result(up, down)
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
            doc.set(FirestoreMappers.sessionToMap(session, distractions)).await()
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

        val remoteSessions = sessions(uid).get().await()
        for (doc in remoteSessions.documents) {
            val data = doc.data ?: continue
            val remote = FirestoreMappers.sessionFromMap(doc.id, data)
            val local = sessionDao.getByRemoteId(doc.id)
            when {
                local == null -> db.withTransaction {
                    val id = sessionDao.insert(remote)
                    distractionDao.insertAll(FirestoreMappers.distractionsFromMap(id, data))
                    count++
                }
                local.syncStatus == SyncStatus.SYNCED && remote.updatedAt > local.updatedAt -> {
                    sessionDao.update(remote.copy(id = local.id))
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
