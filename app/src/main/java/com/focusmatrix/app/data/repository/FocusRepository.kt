package com.focusmatrix.app.data.repository

import androidx.room.withTransaction
import com.focusmatrix.app.data.local.FocusDatabase
import com.focusmatrix.app.data.local.entity.DistractionEntity
import com.focusmatrix.app.data.local.entity.NotePhotoEntity
import com.focusmatrix.app.data.local.entity.PlannedBlockEntity
import com.focusmatrix.app.data.local.entity.SessionEntity
import com.focusmatrix.app.data.local.entity.SessionSummary
import com.focusmatrix.app.data.local.entity.SessionWithDetails
import com.focusmatrix.app.data.local.entity.SyncStatus
import com.focusmatrix.app.data.local.entity.UserProfileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * Single source of truth for the UI. Everything is read from Room first
 * (offline-first); cloud sync writes into the same tables later.
 */
class FocusRepository(private val db: FocusDatabase) {

    /** Called after every local write that needs uploading, so a background sync can be scheduled. */
    var onLocalChange: (() -> Unit)? = null

    private fun changed() {
        onLocalChange?.invoke()
    }

    private val sessionDao = db.sessionDao()
    private val distractionDao = db.distractionDao()
    private val photoDao = db.notePhotoDao()
    private val blockDao = db.plannedBlockDao()
    private val profileDao = db.userProfileDao()

    // ---------- Sessions ----------

    fun observeSessionSummaries(): Flow<List<SessionSummary>> = sessionDao.observeSummaries()

    fun observeSessionSummaries(from: Long, to: Long): Flow<List<SessionSummary>> =
        sessionDao.observeSummariesBetween(from, to)

    fun searchSessions(text: String): Flow<List<SessionSummary>> {
        val q = text.trim()
        return if (q.isEmpty()) sessionDao.observeSummaries()
        else sessionDao.searchSummaries("%$q%")
    }

    fun observeSubjects(): Flow<List<String>> = sessionDao.observeSubjects()

    fun observeSession(id: Long): Flow<SessionWithDetails?> = sessionDao.observeWithDetails(id)

    suspend fun getSession(id: Long): SessionEntity? = sessionDao.getById(id)

    suspend fun getSessionWithDetails(id: Long): SessionWithDetails? = sessionDao.getWithDetails(id)

    suspend fun createSession(session: SessionEntity): Long = sessionDao.insert(session)

    suspend fun saveSession(
        session: SessionEntity,
        distractions: List<DistractionEntity> = emptyList()
    ): Long = db.withTransaction {
        val id = sessionDao.insert(session)
        if (distractions.isNotEmpty()) {
            distractionDao.insertAll(distractions.map { it.copy(sessionId = id) })
        }
        id
    }.also { changed() }

    suspend fun updateSession(session: SessionEntity) {
        sessionDao.update(session.copy(syncStatus = SyncStatus.PENDING, updatedAt = System.currentTimeMillis()))
        changed()
    }

    suspend fun deleteSession(session: SessionEntity) = sessionDao.delete(session)

    suspend fun sessionCount(): Int = sessionDao.count()

    /** Deletes abandoned, never-finished session rows (all of them except [keepId]). */
    suspend fun discardUnfinishedSessions(keepId: Long = -1) = sessionDao.deleteUnfinished(keepId)

    fun observePendingSyncCount(): Flow<Int> = sessionDao.observePendingCount()

    // ---------- Distractions ----------

    suspend fun logDistraction(distraction: DistractionEntity): Long = distractionDao.insert(distraction)

    suspend fun updateDistraction(distraction: DistractionEntity) = distractionDao.update(distraction)

    suspend fun setDistractionAway(id: Long, seconds: Int) {
        distractionDao.setSecondsAway(id, seconds)
        sessionDao.markPendingForDistraction(id)
    }

    suspend fun setDistractionReason(id: Long, reason: String?) {
        distractionDao.setReason(id, reason)
        sessionDao.markPendingForDistraction(id)
        changed()
    }

    suspend fun getDistraction(id: Long): DistractionEntity? = distractionDao.getById(id)

    fun observeDistractions(from: Long, to: Long): Flow<List<DistractionEntity>> =
        distractionDao.observeBetween(from, to)

    // ---------- Note photos ----------

    fun observeNotePhotos(sessionId: Long): Flow<List<NotePhotoEntity>> = photoDao.observeForSession(sessionId)

    fun observePendingPhotoUploads(): Flow<Int> = photoDao.observePendingUploadCount()

    /** Saves a photo taken on this phone; the sync worker uploads it to Cloudinary. */
    suspend fun addNotePhoto(sessionId: Long, localPath: String): Long = db.withTransaction {
        val id = photoDao.insert(NotePhotoEntity(sessionId = sessionId, localPath = localPath))
        sessionDao.markPending(sessionId) // the session document will need the new URL
        id
    }.also { changed() }

    /** Removes a photo from the session (the Cloudinary copy stays; unsigned uploads can't delete). */
    suspend fun deleteNotePhoto(photo: NotePhotoEntity) {
        db.withTransaction {
            photoDao.delete(photo)
            sessionDao.markPending(photo.sessionId)
        }
        changed()
    }

    // ---------- Avatar ----------

    /** New avatar picked on this phone: shown at once from the file, uploaded by the sync worker. */
    suspend fun setAvatar(localPath: String?) {
        val p = getProfile()
        saveProfile(p.copy(avatarLocalPath = localPath, avatarUrl = null))
    }

    // ---------- Planned blocks ----------

    fun observeNextBlock(now: Long = System.currentTimeMillis()): Flow<PlannedBlockEntity?> =
        blockDao.observeNext(now)

    fun observeBlocks(from: Long, to: Long): Flow<List<PlannedBlockEntity>> =
        blockDao.observeBetween(from, to)

    suspend fun addBlock(block: PlannedBlockEntity): Long =
        blockDao.insert(block.copy(syncStatus = SyncStatus.PENDING)).also { changed() }

    suspend fun updateBlock(block: PlannedBlockEntity) {
        blockDao.update(block.copy(syncStatus = SyncStatus.PENDING))
        changed()
    }

    suspend fun getBlock(id: Long): PlannedBlockEntity? = blockDao.getById(id)

    fun observeBlocksWithReminders(): Flow<List<PlannedBlockEntity>> = blockDao.observeWithReminders()

    /** A block that never reached the cloud is removed at once; otherwise the sync deletes it there first. */
    suspend fun deleteBlock(block: PlannedBlockEntity) {
        if (block.remoteId == null) {
            blockDao.hardDelete(block.id)
        } else {
            blockDao.markDeleted(block.id)
            changed()
        }
    }

    // ---------- Profile ----------

    fun observeProfile(): Flow<UserProfileEntity> =
        profileDao.observe().map { it ?: UserProfileEntity() }

    suspend fun getProfile(): UserProfileEntity = profileDao.get() ?: UserProfileEntity()

    suspend fun ensureProfile() = profileDao.insertIfMissing(UserProfileEntity())

    suspend fun saveProfile(profile: UserProfileEntity) {
        profileDao.upsert(profile.copy(syncStatus = SyncStatus.PENDING))
        changed()
    }

    /** Local-only profile write (sign-in bookkeeping) that shouldn't trigger an upload by itself. */
    suspend fun saveProfileLocal(profile: UserProfileEntity) = profileDao.upsert(profile)

    // ---------- Bulk (seeding / cloud restore / sign-out) ----------

    suspend fun insertBlocks(blocks: List<PlannedBlockEntity>) {
        blockDao.insertAll(blocks)
        changed()
    }

    /** Removes every local row (used when a different account signs in, or on sign-out). */
    suspend fun clearAllLocalData() {
        // clearAllTables() is blocking and runs its own transaction, so keep it off the main thread.
        withContext(Dispatchers.IO) { db.clearAllTables() }
        profileDao.insertIfMissing(UserProfileEntity())
    }
}
