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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Single source of truth for the UI. Everything is read from Room first
 * (offline-first); cloud sync writes into the same tables later.
 */
class FocusRepository(private val db: FocusDatabase) {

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
    }

    suspend fun updateSession(session: SessionEntity) =
        sessionDao.update(session.copy(syncStatus = SyncStatus.PENDING, updatedAt = System.currentTimeMillis()))

    suspend fun deleteSession(session: SessionEntity) = sessionDao.delete(session)

    suspend fun sessionCount(): Int = sessionDao.count()

    fun observePendingSyncCount(): Flow<Int> = sessionDao.observeCountByStatus(SyncStatus.PENDING)

    // ---------- Distractions ----------

    suspend fun logDistraction(distraction: DistractionEntity): Long = distractionDao.insert(distraction)

    suspend fun updateDistraction(distraction: DistractionEntity) = distractionDao.update(distraction)

    suspend fun setDistractionAway(id: Long, seconds: Int) = distractionDao.setSecondsAway(id, seconds)

    suspend fun setDistractionReason(id: Long, reason: String?) = distractionDao.setReason(id, reason)

    suspend fun getDistraction(id: Long): DistractionEntity? = distractionDao.getById(id)

    fun observeDistractions(from: Long, to: Long): Flow<List<DistractionEntity>> =
        distractionDao.observeBetween(from, to)

    // ---------- Note photos ----------

    suspend fun addNotePhoto(photo: NotePhotoEntity): Long = photoDao.insert(photo)

    suspend fun updateNotePhoto(photo: NotePhotoEntity) = photoDao.update(photo)

    // ---------- Planned blocks ----------

    fun observeNextBlock(now: Long = System.currentTimeMillis()): Flow<PlannedBlockEntity?> =
        blockDao.observeNext(now)

    fun observeBlocks(from: Long, to: Long): Flow<List<PlannedBlockEntity>> =
        blockDao.observeBetween(from, to)

    suspend fun addBlock(block: PlannedBlockEntity): Long = blockDao.insert(block)

    suspend fun updateBlock(block: PlannedBlockEntity) =
        blockDao.update(block.copy(syncStatus = SyncStatus.PENDING))

    suspend fun deleteBlock(block: PlannedBlockEntity) = blockDao.delete(block)

    // ---------- Profile ----------

    fun observeProfile(): Flow<UserProfileEntity> =
        profileDao.observe().map { it ?: UserProfileEntity() }

    suspend fun getProfile(): UserProfileEntity = profileDao.get() ?: UserProfileEntity()

    suspend fun ensureProfile() = profileDao.insertIfMissing(UserProfileEntity())

    suspend fun saveProfile(profile: UserProfileEntity) =
        profileDao.upsert(profile.copy(syncStatus = SyncStatus.PENDING))

    // ---------- Bulk (seeding / cloud restore) ----------

    suspend fun insertBlocks(blocks: List<PlannedBlockEntity>) = blockDao.insertAll(blocks)
}
