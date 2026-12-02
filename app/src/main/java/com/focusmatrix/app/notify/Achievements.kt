package com.focusmatrix.app.notify

import com.focusmatrix.app.FocusMatrixApp
import com.focusmatrix.app.util.StatsCalculator
import com.focusmatrix.app.util.TimeFormat
import kotlinx.coroutines.flow.first

/**
 * Runs after every finished session: "Daily target reached" when today's focused time crosses
 * the target, and "N-day streak" when the first session of the day keeps a streak going.
 * Both follow the Profile "Streaks & targets" switch.
 */
object Achievements {

    /** What a finished session earned; pure so it can be unit-tested. */
    data class Earned(val targetReached: Boolean, val streakKept: Int?)

    fun evaluate(
        sessionStartsToday: List<Long>,
        todayFocusedSeconds: Long,
        thisSessionSeconds: Long,
        targetMinutes: Int,
        streakDays: Int
    ): Earned {
        val target = targetMinutes * 60L
        val before = todayFocusedSeconds - thisSessionSeconds
        val reached = target > 0 && before < target && todayFocusedSeconds >= target
        val firstToday = sessionStartsToday.size == 1
        return Earned(reached, if (firstToday && streakDays >= 2) streakDays else null)
    }

    suspend fun onSessionFinished(app: FocusMatrixApp, sessionId: Long, now: Long = System.currentTimeMillis()) {
        val profile = app.repository.getProfile()
        if (!app.auth.isSignedIn || !profile.notifyStreaks) return
        val session = app.repository.getSession(sessionId) ?: return

        val all = app.repository.observeSessionSummaries().first()
        val dayStart = TimeFormat.startOfDay(now)
        val today = all.filter { it.session.startTime >= dayStart }
        val todaySeconds = today.sumOf { it.session.focusedSeconds }
        val earned = evaluate(
            sessionStartsToday = today.map { it.session.startTime },
            todayFocusedSeconds = todaySeconds,
            thisSessionSeconds = if (session.startTime >= dayStart) session.focusedSeconds else 0,
            targetMinutes = profile.dailyTargetMinutes,
            streakDays = StatsCalculator.streakDays(all.map { it.session.startTime }, now)
        )
        if (earned.targetReached) Notifications.showTargetReached(app, profile.dailyTargetMinutes, todaySeconds)
        earned.streakKept?.let { Notifications.showStreakKept(app, it) }
    }
}
