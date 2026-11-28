package com.focusmatrix.app.notify

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.focusmatrix.app.FocusMatrixApp
import com.focusmatrix.app.util.StatsCalculator
import com.focusmatrix.app.util.TimeFormat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Receives the AlarmManager alarms (block reminder, evening streak check) and, after a reboot or
 * a change to exact-alarm access, reschedules everything. Settings are re-checked when the alarm
 * fires, so turning a switch off in Profile takes effect even for alarms already set.
 */
class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as FocusMatrixApp
        val pending = goAsync()
        app.appScope.launch {
            try {
                when (intent.action) {
                    ACTION_BLOCK_REMINDER -> showBlockReminder(app, intent.getLongExtra(EXTRA_BLOCK_ID, -1))
                    ACTION_STREAK_CHECK -> checkStreak(app)
                    Intent.ACTION_BOOT_COMPLETED,
                    Intent.ACTION_MY_PACKAGE_REPLACED,
                    Intent.ACTION_TIMEZONE_CHANGED,
                    AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> ReminderScheduler.refresh(app)
                }
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun showBlockReminder(app: FocusMatrixApp, blockId: Long) {
        if (!app.auth.isSignedIn || !app.repository.getProfile().notifyBlockReminders) return
        val block = app.repository.getBlock(blockId) ?: return // deleted since the alarm was set
        if (!block.reminderEnabled || block.endTime <= System.currentTimeMillis()) return
        Notifications.showBlockReminder(app, block)
    }

    private suspend fun checkStreak(app: FocusMatrixApp) {
        val profile = app.repository.getProfile()
        val enabled = app.auth.isSignedIn && profile.notifyStreaks
        ReminderScheduler.scheduleStreakCheck(app, enabled) // tomorrow's check
        if (!enabled) return

        val now = System.currentTimeMillis()
        val starts = app.repository.observeSessionSummaries().first().map { it.session.startTime }
        val studiedToday = starts.any { it >= TimeFormat.startOfDay(now) }
        val streak = StatsCalculator.streakDays(starts, now)
        if (!studiedToday && streak > 0) Notifications.showStreakAtRisk(app, streak)
    }

    companion object {
        const val ACTION_BLOCK_REMINDER = "com.focusmatrix.app.action.BLOCK_REMINDER"
        const val ACTION_STREAK_CHECK = "com.focusmatrix.app.action.STREAK_CHECK"
        const val EXTRA_BLOCK_ID = "block_id"
    }
}
