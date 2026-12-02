package com.focusmatrix.app.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.focusmatrix.app.data.local.entity.SessionEntity
import com.focusmatrix.app.data.local.entity.SessionSummary
import com.focusmatrix.app.data.local.entity.SessionWithDetails
import kotlinx.coroutines.flow.Flow

@Dao
interface SessionDao {

    @Insert
    suspend fun insert(session: SessionEntity): Long

    @Update
    suspend fun update(session: SessionEntity)

    @Delete
    suspend fun delete(session: SessionEntity)

    @Query("SELECT * FROM sessions WHERE id = :id")
    suspend fun getById(id: Long): SessionEntity?

    @Transaction
    @Query("SELECT * FROM sessions WHERE id = :id")
    suspend fun getWithDetails(id: Long): SessionWithDetails?

    @Transaction
    @Query("SELECT * FROM sessions WHERE id = :id")
    fun observeWithDetails(id: Long): Flow<SessionWithDetails?>

    @Query(
        """
        SELECT s.*,
            (SELECT COUNT(*) FROM distractions d WHERE d.sessionId = s.id) AS pickupCount,
            (SELECT COUNT(*) FROM note_photos p WHERE p.sessionId = s.id) AS photoCount,
            (SELECT p.localPath FROM note_photos p WHERE p.sessionId = s.id ORDER BY p.createdAt LIMIT 1) AS firstPhotoPath,
            (SELECT p.remoteUrl FROM note_photos p WHERE p.sessionId = s.id ORDER BY p.createdAt LIMIT 1) AS firstPhotoUrl
        FROM sessions s
        WHERE s.endTime > s.startTime
        ORDER BY s.startTime DESC
        """
    )
    fun observeSummaries(): Flow<List<SessionSummary>>

    @Query(
        """
        SELECT s.*,
            (SELECT COUNT(*) FROM distractions d WHERE d.sessionId = s.id) AS pickupCount,
            (SELECT COUNT(*) FROM note_photos p WHERE p.sessionId = s.id) AS photoCount,
            (SELECT p.localPath FROM note_photos p WHERE p.sessionId = s.id ORDER BY p.createdAt LIMIT 1) AS firstPhotoPath,
            (SELECT p.remoteUrl FROM note_photos p WHERE p.sessionId = s.id ORDER BY p.createdAt LIMIT 1) AS firstPhotoUrl
        FROM sessions s
        WHERE s.endTime > s.startTime AND s.startTime >= :from AND s.startTime < :to
        ORDER BY s.startTime DESC
        """
    )
    fun observeSummariesBetween(from: Long, to: Long): Flow<List<SessionSummary>>

    /**
     * Free-text search across subject, quick notes and the distraction log (reason and type,
     * e.g. "picked up", "flipped").
     * [query] must already be wrapped in % wildcards.
     */
    @Query(
        """
        SELECT s.*,
            (SELECT COUNT(*) FROM distractions d WHERE d.sessionId = s.id) AS pickupCount,
            (SELECT COUNT(*) FROM note_photos p WHERE p.sessionId = s.id) AS photoCount,
            (SELECT p.localPath FROM note_photos p WHERE p.sessionId = s.id ORDER BY p.createdAt LIMIT 1) AS firstPhotoPath,
            (SELECT p.remoteUrl FROM note_photos p WHERE p.sessionId = s.id ORDER BY p.createdAt LIMIT 1) AS firstPhotoUrl
        FROM sessions s
        WHERE s.endTime > s.startTime
          AND (s.subject LIKE :query
           OR s.quickNote LIKE :query
           OR EXISTS (SELECT 1 FROM distractions d
                      WHERE d.sessionId = s.id
                        AND (d.reason LIKE :query
                             OR (CASE d.type WHEN 'PICKUP' THEN 'picked up · pickup'
                                             ELSE 'flipped face-up · flip' END) LIKE :query)))
        ORDER BY s.startTime DESC
        """
    )
    fun searchSummaries(query: String): Flow<List<SessionSummary>>

    @Query("SELECT DISTINCT subject FROM sessions ORDER BY subject")
    fun observeSubjects(): Flow<List<String>>

    @Query("SELECT COUNT(*) FROM sessions")
    suspend fun count(): Int

    /**
     * Removes rows of sessions that were started but never finished (endTime == startTime) and
     * can no longer be resumed, e.g. the app was killed before the session could be checkpointed.
     */
    @Query("DELETE FROM sessions WHERE endTime <= startTime AND id != :keepId")
    suspend fun deleteUnfinished(keepId: Long): Int

    /** Finished sessions waiting to be uploaded (a running session has endTime == startTime). */
    @Query("SELECT COUNT(*) FROM sessions WHERE syncStatus = 'PENDING' AND endTime > startTime")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT * FROM sessions WHERE syncStatus = 'PENDING' AND endTime > startTime")
    suspend fun getPendingFinished(): List<SessionEntity>

    @Query("SELECT * FROM sessions WHERE remoteId = :remoteId LIMIT 1")
    suspend fun getByRemoteId(remoteId: String): SessionEntity?

    /** Marks a row synced only if it hasn't been edited since the upload started. */
    @Query("UPDATE sessions SET syncStatus = 'SYNCED', remoteId = :remoteId WHERE id = :id AND updatedAt = :updatedAt")
    suspend fun markSynced(id: Long, remoteId: String, updatedAt: Long): Int

    @Query("UPDATE sessions SET remoteId = :remoteId WHERE id = :id")
    suspend fun setRemoteId(id: Long, remoteId: String)

    @Query("UPDATE sessions SET syncStatus = 'PENDING', updatedAt = :now WHERE id = (SELECT sessionId FROM distractions WHERE id = :distractionId)")
    suspend fun markPendingForDistraction(distractionId: Long, now: Long = System.currentTimeMillis())

    @Query("UPDATE sessions SET syncStatus = 'PENDING', updatedAt = :now WHERE id = :id")
    suspend fun markPending(id: Long, now: Long = System.currentTimeMillis())
}
