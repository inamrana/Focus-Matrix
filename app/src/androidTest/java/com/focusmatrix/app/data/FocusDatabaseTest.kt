package com.focusmatrix.app.data

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.focusmatrix.app.data.local.FocusDatabase
import com.focusmatrix.app.data.local.entity.DistractionEntity
import com.focusmatrix.app.data.local.entity.DistractionType
import com.focusmatrix.app.data.local.entity.PlannedBlockEntity
import com.focusmatrix.app.data.local.entity.SessionEntity
import com.focusmatrix.app.data.local.entity.SyncStatus
import com.focusmatrix.app.data.repository.FocusRepository
import com.focusmatrix.app.session.CheckpointStore
import com.focusmatrix.app.session.FocusSessionManager
import com.focusmatrix.app.session.SessionCheckpoint
import com.focusmatrix.app.session.SessionPhase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Runs on a device/emulator against a real (in-memory) Room database:
 * DAO queries, repository rules, the v1 → v2 migration and session recovery after process death.
 */
@RunWith(AndroidJUnit4::class)
class FocusDatabaseTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var db: FocusDatabase
    private lateinit var repo: FocusRepository
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @get:Rule
    val migrations = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), FocusDatabase::class.java)

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, FocusDatabase::class.java).allowMainThreadQueries().build()
        repo = FocusRepository(db)
    }

    @After
    fun tearDown() {
        scope.cancel()
        db.close()
    }

    private val hour = 3_600_000L

    private fun session(subject: String, start: Long, note: String = "", minutes: Int = 50) = SessionEntity(
        subject = subject, startTime = start, endTime = start + minutes * 60_000L,
        targetMinutes = minutes, focusedSeconds = minutes * 60L, focusScore = 90, quickNote = note
    )

    private fun pickup(sessionId: Long, at: Long, reason: String?) = DistractionEntity(
        sessionId = sessionId, offsetSeconds = 60, occurredAt = at, type = DistractionType.PICKUP,
        zBefore = -9.8f, zAfter = -2f, motionPeak = 2.4f, proximityNearBefore = true, proximityNearAfter = false,
        reason = reason
    )

    @Test
    fun summaries_countPickups_andSearchLooksInSubjectNotesAndReasons() = runBlocking {
        val now = System.currentTimeMillis()
        val dsa = repo.createSession(session("DSA", now - 3 * hour, note = "Dijkstra with a heap"))
        val calc = repo.createSession(session("Calculus", now - 2 * hour))
        repo.logDistraction(pickup(dsa, now - 3 * hour + 60_000, "Call"))
        repo.logDistraction(pickup(dsa, now - 3 * hour + 120_000, null))
        repo.logDistraction(pickup(calc, now - 2 * hour + 60_000, "Notification"))

        val all = repo.observeSessionSummaries().first()
        assertEquals(listOf("Calculus", "DSA"), all.map { it.session.subject }) // newest first
        assertEquals(2, all.first { it.session.id == dsa }.pickupCount)

        assertEquals(listOf(dsa), repo.searchSessions("dijkstra").first().map { it.session.id })
        assertEquals(listOf(calc), repo.searchSessions("notif").first().map { it.session.id })
        assertEquals(listOf(calc), repo.searchSessions("calc").first().map { it.session.id })
        assertTrue(repo.searchSessions("nothing like this").first().isEmpty())
        // The distraction type is searchable too ("picked up" / "flipped").
        assertEquals(setOf(dsa, calc), repo.searchSessions("picked up").first().map { it.session.id }.toSet())
        assertTrue(repo.searchSessions("flipped").first().isEmpty())
    }

    @Test
    fun pendingCount_ignoresTheSessionStillRunning() = runBlocking {
        val now = System.currentTimeMillis()
        repo.createSession(session("DSA", now - hour))
        // A running session has endTime == startTime until it finishes.
        repo.createSession(session("Calculus", now).copy(endTime = now))
        repo.createSession(session("Physics", now - 2 * hour).copy(syncStatus = SyncStatus.SYNCED))
        assertEquals(1, repo.observePendingSyncCount().first())
    }

    @Test
    fun deleteBlock_localOnlyIsRemoved_syncedIsHiddenUntilTheCloudCopyIsDeleted() = runBlocking {
        val start = System.currentTimeMillis() + 24 * hour
        val local = repo.addBlock(PlannedBlockEntity(subject = "DSA", title = "Graphs", startTime = start, durationMinutes = 50))
        val synced = repo.addBlock(
            PlannedBlockEntity(remoteId = "abc", subject = "Calculus", title = "Limits", startTime = start + hour, durationMinutes = 25)
        )

        repo.deleteBlock(repo.getBlock(local)!!)
        repo.deleteBlock(repo.getBlock(synced)!!)

        // Both disappear from the planner straight away...
        assertTrue(repo.observeBlocks(start - hour, start + 2 * hour).first().isEmpty())
        assertNull(repo.getBlock(synced))
        // ...but the synced one stays as a tombstone so the sync worker can delete it in Firestore.
        val tombstone = db.plannedBlockDao().getByRemoteId("abc")
        assertNotNull(tombstone)
        assertTrue(tombstone!!.deleted)
        assertEquals(SyncStatus.PENDING, tombstone.syncStatus)
    }

    @Test
    fun migration1to2_keepsPlannedBlocks_andMarksThemNotDeleted() {
        migrations.createDatabase(TEST_DB, 1).apply {
            execSQL(
                "INSERT INTO planned_blocks (id, remoteId, subject, title, startTime, durationMinutes, reminderEnabled, syncStatus) " +
                    "VALUES (1, NULL, 'DSA', 'Graphs', 1700000000000, 50, 1, 'PENDING')"
            )
            close()
        }
        val v2 = migrations.runMigrationsAndValidate(TEST_DB, 2, true, FocusDatabase.MIGRATION_1_2)
        v2.query("SELECT title, deleted FROM planned_blocks WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Graphs", c.getString(0))
            assertEquals(0, c.getInt(1))
        }
    }

    @Test
    fun interruptedSession_isRestoredAsPaused_andFinishClearsTheCheckpoint() = runBlocking {
        val store = MemoryCheckpointStore()
        val before = FocusSessionManager(repo, scope, store)
        val id = before.start("DSA", 50, faceDownReading = null)
        before.pause()
        assertNotNull(store.saved)

        // Process death: a brand-new manager only has the checkpoint and the database.
        val after = FocusSessionManager(repo, scope, store)
        assertTrue(after.restoreInterrupted())
        val s = after.state.value
        assertEquals(SessionPhase.PAUSED, s.phase)
        assertEquals(id, s.sessionId)
        assertEquals("DSA", s.subject)
        assertEquals(50, s.targetMinutes)

        after.finish()
        assertNull(store.saved)
        assertFalse(FocusSessionManager(repo, scope, store).restoreInterrupted())
        val row = repo.getSession(id)!!
        assertTrue(row.endTime >= row.startTime)
        assertEquals(SyncStatus.PENDING, row.syncStatus)
    }

    @Test
    fun checkpointForMissingSession_isDiscarded() = runBlocking {
        val store = MemoryCheckpointStore().apply {
            save(SessionCheckpoint(999, "Ghost", 50, 0, 0, 0, 0, 0))
        }
        assertFalse(FocusSessionManager(repo, scope, store).restoreInterrupted())
        assertNull(store.saved)
    }

    @Test
    fun unfinishedSession_isHiddenFromHistory_andDroppedWhenItCannotBeResumed() = runBlocking {
        val now = System.currentTimeMillis()
        val done = repo.createSession(session("DSA", now - hour))
        // A session row left behind by a crash before its first checkpoint (endTime == startTime).
        val orphan = repo.createSession(session("Calculus", now).copy(endTime = now))

        assertEquals(listOf(done), repo.observeSessionSummaries().first().map { it.session.id })
        assertTrue(repo.searchSessions("calc").first().isEmpty())

        // App start with nothing to restore: the orphan is deleted, finished sessions are kept.
        assertFalse(FocusSessionManager(repo, scope, MemoryCheckpointStore()).restoreInterrupted())
        assertNull(repo.getSession(orphan))
        assertNotNull(repo.getSession(done))
    }

    private class MemoryCheckpointStore : CheckpointStore {
        var saved: SessionCheckpoint? = null
        override fun save(checkpoint: SessionCheckpoint) {
            saved = checkpoint
        }
        override fun load() = saved
        override fun clear() {
            saved = null
        }
    }

    private companion object {
        const val TEST_DB = "migration-test"
    }
}
