package com.focusmatrix.app.session

import android.os.SystemClock
import com.focusmatrix.app.data.local.entity.DistractionEntity
import com.focusmatrix.app.data.local.entity.DistractionType
import com.focusmatrix.app.data.local.entity.SessionEntity
import com.focusmatrix.app.data.local.entity.SyncStatus
import com.focusmatrix.app.data.repository.FocusRepository
import com.focusmatrix.app.sensor.DetectorEvent
import com.focusmatrix.app.sensor.FlipDetector
import com.focusmatrix.app.sensor.SensorReading
import com.focusmatrix.app.util.FocusScore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class SessionPhase { IDLE, FOCUSING, DISTRACTED, PAUSED, FINISHED }

/** Snapshot of the running session that every session screen renders from. */
data class ActiveSessionState(
    val phase: SessionPhase = SessionPhase.IDLE,
    val sessionId: Long = 0,
    val subject: String = "",
    val targetMinutes: Int = 0,
    /** Wall-clock start, for storing in the database. */
    val startedAtWall: Long = 0,
    /** Focused time already banked before the current focus stretch (ms). */
    val focusedBankedMs: Long = 0,
    /** elapsedRealtime when the current focus stretch began; null while not focusing. */
    val focusResumedAt: Long? = null,
    val pickups: Int = 0,
    val secondsAwayTotal: Int = 0,
    /** elapsedRealtime when the phone was picked up; null unless DISTRACTED. */
    val awaySince: Long? = null,
    val lastDistraction: DistractionEntity? = null,
    val reading: SensorReading? = null,
    val faceDown: Boolean = false,
    val sensitivity: Float = 1.5f,
    val hasProximity: Boolean = true
) {
    val isActive: Boolean
        get() = phase == SessionPhase.FOCUSING || phase == SessionPhase.DISTRACTED || phase == SessionPhase.PAUSED

    fun focusedMs(now: Long = SystemClock.elapsedRealtime()): Long =
        focusedBankedMs + (focusResumedAt?.let { now - it } ?: 0L)

    fun targetMs(): Long = targetMinutes * 60_000L

    fun awaySeconds(now: Long = SystemClock.elapsedRealtime()): Int =
        awaySince?.let { ((now - it) / 1000).toInt() } ?: 0
}

/**
 * Owns the lifecycle of one Flip-to-Focus session: the timer, the [FlipDetector] state machine
 * and every database write (session row on start/finish, a distraction row per pickup).
 * Sensor readings arrive from [FocusSessionService]; screens observe [state].
 */
class FocusSessionManager(
    private val repository: FocusRepository,
    private val scope: CoroutineScope,
    private val checkpoints: CheckpointStore? = null
) {
    private val _state = MutableStateFlow(ActiveSessionState())
    val state: StateFlow<ActiveSessionState> = _state.asStateFlow()

    private val detector = FlipDetector()
    private val finishLock = Mutex()

    /** Distraction row id being inserted / last inserted, so reason & away time can be patched. */
    private var currentDistractionId: Deferred<Long>? = null

    /** Called with the session id once a session has been scored and saved (achievement notifications). */
    var onFinished: ((Long) -> Unit)? = null

    /** elapsedRealtime of the last checkpoint written from [tick]. */
    private var lastCheckpointAt = 0L

    /**
     * Creates the session row and starts the timer.
     * @param faceDownReading the reading that triggered an automatic start, or null for a manual start.
     */
    suspend fun start(subject: String, targetMinutes: Int, faceDownReading: SensorReading?): Long {
        val profile = repository.getProfile()
        val wallNow = System.currentTimeMillis()
        val id = repository.createSession(
            SessionEntity(
                subject = subject,
                startTime = wallNow,
                endTime = wallNow,
                targetMinutes = targetMinutes,
                focusedSeconds = 0,
                focusScore = 0
            )
        )
        detector.config = detector.config.copy(motionThreshold = profile.pickupSensitivity)
        detector.reset()
        if (faceDownReading != null) detector.markFaceDown(faceDownReading)
        currentDistractionId = null

        _state.value = ActiveSessionState(
            phase = SessionPhase.FOCUSING,
            sessionId = id,
            subject = subject,
            targetMinutes = targetMinutes,
            startedAtWall = wallNow,
            focusResumedAt = SystemClock.elapsedRealtime(),
            reading = faceDownReading,
            faceDown = faceDownReading != null,
            sensitivity = profile.pickupSensitivity
        )
        checkpoint()
        return id
    }

    /**
     * After process death: brings back a session that was still running, as PAUSED (we can't
     * know what happened while the app was gone, so the user decides whether to resume or end).
     * Returns true when a session was restored.
     */
    suspend fun restoreInterrupted(): Boolean {
        val store = checkpoints ?: return false
        if (_state.value.phase != SessionPhase.IDLE) return false
        val c = store.load()
        val row = c?.let { repository.getSession(it.sessionId) }
        if (c == null || row == null || c.targetMinutes <= 0 || row.endTime > row.startTime) {
            store.clear()
            // Nothing can be resumed, so any half-written session row is an orphan: drop it.
            repository.discardUnfinishedSessions()
            return false
        }
        repository.discardUnfinishedSessions(keepId = c.sessionId)
        val profile = repository.getProfile()
        detector.config = detector.config.copy(motionThreshold = profile.pickupSensitivity)
        detector.reset()
        currentDistractionId = null
        _state.value = ActiveSessionState(
            phase = SessionPhase.PAUSED,
            sessionId = c.sessionId,
            subject = c.subject,
            targetMinutes = c.targetMinutes,
            startedAtWall = c.startedAtWall,
            focusedBankedMs = c.focusedMs.coerceIn(0L, c.targetMinutes * 60_000L),
            pickups = c.pickups,
            secondsAwayTotal = c.secondsAwayTotal,
            sensitivity = profile.pickupSensitivity
        )
        return true
    }

    private fun checkpoint(now: Long = SystemClock.elapsedRealtime()) {
        val store = checkpoints ?: return
        val s = _state.value
        if (!s.isActive) return
        lastCheckpointAt = now
        store.save(
            SessionCheckpoint(
                sessionId = s.sessionId,
                subject = s.subject,
                targetMinutes = s.targetMinutes,
                startedAtWall = s.startedAtWall,
                focusedMs = s.focusedMs(now),
                pickups = s.pickups,
                secondsAwayTotal = s.secondsAwayTotal + s.awaySeconds(now),
                savedAtWall = System.currentTimeMillis()
            )
        )
    }

    fun setHasProximity(has: Boolean) = _state.update { it.copy(hasProximity = has) }

    /** Called for every sensor sample while a session is running (main thread). */
    fun onReading(raw: SensorReading) {
        val s = _state.value
        if (!s.isActive) return
        // Proximity is an on-change sensor: until it reports again, keep the last known value.
        val reading = if (raw.near == null && s.reading?.near != null) {
            raw.copy(near = s.reading.near, proximityCm = s.reading.proximityCm)
        } else raw
        val event = detector.onReading(reading)
        _state.update { it.copy(reading = reading, faceDown = detector.isFaceDown) }
        when (event) {
            is DetectorEvent.Distracted -> if (s.phase == SessionPhase.FOCUSING) logDistraction(event)
            is DetectorEvent.FaceDownStable -> if (s.phase == SessionPhase.DISTRACTED) resume()
            null -> Unit
        }
    }

    /** Periodic check (1 Hz) that ends the session once the target is reached. */
    fun tick() {
        val s = _state.value
        if (s.phase == SessionPhase.FOCUSING && s.focusedMs() >= s.targetMs()) {
            scope.launch { finish() }
        } else {
            val now = SystemClock.elapsedRealtime()
            if (now - lastCheckpointAt >= CHECKPOINT_EVERY_MS) checkpoint(now)
        }
    }

    /** Debug helper so the distraction flow can be demoed on an emulator without moving a phone. */
    fun simulatePickup() {
        val z = _state.value.reading?.z ?: -9.79f
        logDistraction(
            DetectorEvent.Distracted(
                type = DistractionType.FLIP_FACE_UP,
                zBefore = z,
                zAfter = 4.12f,
                motionPeak = 2.8f,
                nearBefore = true,
                nearAfter = false,
                motionExceeded = true
            )
        )
        detector.reset()
    }

    private fun logDistraction(e: DetectorEvent.Distracted) {
        val now = SystemClock.elapsedRealtime()
        val s = _state.value
        if (s.phase != SessionPhase.FOCUSING) return
        val offsetSeconds = s.focusedMs(now) / 1000
        val entity = DistractionEntity(
            sessionId = s.sessionId,
            offsetSeconds = offsetSeconds,
            occurredAt = System.currentTimeMillis(),
            type = e.type,
            zBefore = e.zBefore,
            zAfter = e.zAfter,
            motionPeak = e.motionPeak,
            proximityNearBefore = e.nearBefore,
            proximityNearAfter = e.nearAfter
        )
        _state.update {
            it.copy(
                phase = SessionPhase.DISTRACTED,
                focusedBankedMs = it.focusedMs(now),
                focusResumedAt = null,
                awaySince = now,
                pickups = it.pickups + 1,
                lastDistraction = entity,
                faceDown = false
            )
        }
        currentDistractionId = scope.async { repository.logDistraction(entity) }
        checkpoint(now)
    }

    /** Back to focusing after a pickup (phone flipped face-down again, or the Resume button). */
    fun resume() {
        val now = SystemClock.elapsedRealtime()
        val s = _state.value
        when (s.phase) {
            SessionPhase.DISTRACTED -> {
                val away = s.awaySeconds(now)
                val pending = currentDistractionId
                scope.launch { pending?.await()?.let { repository.setDistractionAway(it, away) } }
                _state.update {
                    it.copy(
                        phase = SessionPhase.FOCUSING,
                        focusResumedAt = now,
                        awaySince = null,
                        secondsAwayTotal = it.secondsAwayTotal + away,
                        lastDistraction = it.lastDistraction?.copy(secondsAway = away)
                    )
                }
            }
            SessionPhase.PAUSED -> _state.update { it.copy(phase = SessionPhase.FOCUSING, focusResumedAt = now) }
            else -> Unit
        }
        checkpoint(now)
    }

    /** Manual pause: the timer stops but nothing is logged as a distraction. */
    fun pause() {
        val now = SystemClock.elapsedRealtime()
        if (_state.value.phase != SessionPhase.FOCUSING) return
        detector.reset()
        _state.update {
            it.copy(phase = SessionPhase.PAUSED, focusedBankedMs = it.focusedMs(now), focusResumedAt = null, faceDown = false)
        }
        checkpoint(now)
    }

    fun setReason(reason: String?) {
        _state.update { it.copy(lastDistraction = it.lastDistraction?.copy(reason = reason)) }
        val pending = currentDistractionId ?: return
        scope.launch { repository.setDistractionReason(pending.await(), reason) }
    }

    /** Stops the timer, scores the session and writes the final row. Returns the session id. */
    suspend fun finish(): Long = finishLock.withLock {
        val s = _state.value
        if (!s.isActive) return@withLock s.sessionId
        if (s.phase == SessionPhase.DISTRACTED) resume()
        val now = SystemClock.elapsedRealtime()
        val st = _state.value
        val focusedSeconds = (st.focusedMs(now) / 1000).coerceAtMost(st.targetMs() / 1000)
        val score = FocusScore.compute(st.targetMinutes, focusedSeconds, st.pickups, st.secondsAwayTotal)

        _state.update {
            it.copy(
                phase = SessionPhase.FINISHED,
                focusedBankedMs = focusedSeconds * 1000,
                focusResumedAt = null,
                faceDown = false
            )
        }
        currentDistractionId?.await()
        repository.getSession(st.sessionId)?.let { row ->
            repository.updateSession(
                row.copy(
                    endTime = System.currentTimeMillis(),
                    focusedSeconds = focusedSeconds,
                    focusScore = score,
                    syncStatus = SyncStatus.PENDING
                )
            )
        }
        checkpoints?.clear()
        onFinished?.invoke(st.sessionId)
        st.sessionId
    }

    /** Clears the finished session once the Complete screen has taken over. */
    fun reset() {
        if (_state.value.phase == SessionPhase.FINISHED) {
            _state.value = ActiveSessionState()
            detector.reset()
        }
    }

    private companion object {
        const val CHECKPOINT_EVERY_MS = 5_000L
    }
}
