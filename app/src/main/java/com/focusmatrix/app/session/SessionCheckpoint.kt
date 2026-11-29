package com.focusmatrix.app.session

import android.content.Context

/**
 * What a running session needs to survive process death. The foreground service normally keeps
 * the process alive, but Android may still kill it (low memory, "force stop", a crash); the
 * session row in Room would then be left half-written. On the next launch the session is
 * restored as PAUSED from this snapshot so the user can resume or end it.
 */
data class SessionCheckpoint(
    val sessionId: Long,
    val subject: String,
    val targetMinutes: Int,
    val startedAtWall: Long,
    val focusedMs: Long,
    val pickups: Int,
    val secondsAwayTotal: Int,
    val savedAtWall: Long
)

interface CheckpointStore {
    fun save(checkpoint: SessionCheckpoint)
    fun load(): SessionCheckpoint?
    fun clear()
}

/** Stores the checkpoint in SharedPreferences (small, synchronous to read, survives process death). */
class PrefsCheckpointStore(context: Context) : CheckpointStore {

    private val prefs = context.applicationContext.getSharedPreferences("active_session", Context.MODE_PRIVATE)

    override fun save(checkpoint: SessionCheckpoint) {
        prefs.edit()
            .putLong(ID, checkpoint.sessionId)
            .putString(SUBJECT, checkpoint.subject)
            .putInt(TARGET, checkpoint.targetMinutes)
            .putLong(STARTED, checkpoint.startedAtWall)
            .putLong(FOCUSED, checkpoint.focusedMs)
            .putInt(PICKUPS, checkpoint.pickups)
            .putInt(AWAY, checkpoint.secondsAwayTotal)
            .putLong(SAVED, checkpoint.savedAtWall)
            .apply()
    }

    override fun load(): SessionCheckpoint? {
        val id = prefs.getLong(ID, 0L)
        if (id <= 0L) return null
        return SessionCheckpoint(
            sessionId = id,
            subject = prefs.getString(SUBJECT, "").orEmpty(),
            targetMinutes = prefs.getInt(TARGET, 0),
            startedAtWall = prefs.getLong(STARTED, 0L),
            focusedMs = prefs.getLong(FOCUSED, 0L),
            pickups = prefs.getInt(PICKUPS, 0),
            secondsAwayTotal = prefs.getInt(AWAY, 0),
            savedAtWall = prefs.getLong(SAVED, 0L)
        )
    }

    override fun clear() {
        prefs.edit().clear().apply()
    }

    private companion object {
        const val ID = "session_id"
        const val SUBJECT = "subject"
        const val TARGET = "target_minutes"
        const val STARTED = "started_at"
        const val FOCUSED = "focused_ms"
        const val PICKUPS = "pickups"
        const val AWAY = "seconds_away"
        const val SAVED = "saved_at"
    }
}
