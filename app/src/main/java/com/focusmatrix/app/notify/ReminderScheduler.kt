package com.focusmatrix.app.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import com.focusmatrix.app.FocusMatrixApp
import com.focusmatrix.app.data.local.entity.PlannedBlockEntity
import com.focusmatrix.app.util.TimeFormat
import java.util.Calendar

/**
 * Schedules planner reminders and the evening streak check with AlarmManager.
 *
 * [reconcile] is the single entry point for block reminders: give it the blocks that should
 * have a reminder and it sets an alarm for each and cancels alarms for blocks that were deleted,
 * moved into the past or had their reminder turned off. The app calls it whenever the Room
 * table or the profile switch changes, and again after a reboot (alarms don't survive one).
 */
object ReminderScheduler {

    private const val TAG = "ReminderScheduler"

    /** Minutes before a block starts that its reminder fires. */
    const val LEAD_MINUTES = 10

    /** Local hour of the evening streak check. */
    const val STREAK_CHECK_HOUR = 20

    private const val PREFS = "reminders"
    private const val KEY_SCHEDULED = "scheduled_block_ids"
    private const val STREAK_REQUEST_CODE = -4039

    /**
     * When the reminder for a block starting at [start] should fire: [LEAD_MINUTES] before it,
     * or right away if that moment has passed but the block hasn't started. Null once it has started.
     */
    fun triggerAt(start: Long, now: Long, leadMinutes: Int = LEAD_MINUTES): Long? {
        if (start <= now) return null
        return maxOf(start - leadMinutes * 60_000L, now + 1_000L)
    }

    /** The next [STREAK_CHECK_HOUR]:00 strictly after [now]. */
    fun nextStreakCheck(now: Long, hour: Int = STREAK_CHECK_HOUR): Long {
        val today = Calendar.getInstance().apply {
            timeInMillis = TimeFormat.startOfDay(now)
            set(Calendar.HOUR_OF_DAY, hour)
        }.timeInMillis
        if (today > now) return today
        return Calendar.getInstance().apply {
            timeInMillis = TimeFormat.startOfDay(TimeFormat.addDays(TimeFormat.startOfDay(now), 1))
            set(Calendar.HOUR_OF_DAY, hour)
        }.timeInMillis
    }

    /** Sets alarms for [blocks] (when [enabled]) and cancels any alarm that is no longer wanted. */
    @Synchronized
    fun reconcile(
        context: Context,
        blocks: List<PlannedBlockEntity>,
        enabled: Boolean,
        now: Long = System.currentTimeMillis()
    ) {
        val am = context.getSystemService(AlarmManager::class.java)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val previous = prefs.getStringSet(KEY_SCHEDULED, emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()

        val wanted: Map<Long, Long> = if (!enabled) emptyMap() else blocks
            .filter { it.reminderEnabled && !it.deleted }
            .mapNotNull { b -> triggerAt(b.startTime, now)?.let { b.id to it } }
            .toMap()

        (previous - wanted.keys).forEach { id ->
            am.cancel(blockIntent(context, id))
            Notifications.cancelBlockReminder(context, id)
        }
        wanted.forEach { (id, at) -> setAlarm(context, am, at, blockIntent(context, id)) }

        prefs.edit().putStringSet(KEY_SCHEDULED, wanted.keys.map { it.toString() }.toSet()).apply()
        Log.d(TAG, "Block reminders: ${wanted.size} scheduled, ${(previous - wanted.keys).size} cancelled, exact=${canUseExactAlarms(context)}")
    }

    /** Daily alarm that checks whether today's streak is at risk (see [ReminderReceiver]). */
    fun scheduleStreakCheck(context: Context, enabled: Boolean, now: Long = System.currentTimeMillis()) {
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = streakIntent(context)
        if (!enabled) {
            am.cancel(pi)
            return
        }
        // A few minutes' slack is fine for a nudge, so this doesn't need an exact alarm.
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextStreakCheck(now), pi)
    }

    /** Re-reads Room and the profile and reschedules everything (boot, permission changes, screen resume). */
    suspend fun refresh(app: FocusMatrixApp) {
        val profile = app.repository.getProfile()
        val signedIn = app.auth.isSignedIn
        val blocks = app.database.plannedBlockDao().getUpcomingWithReminders(System.currentTimeMillis())
        reconcile(app, blocks, signedIn && profile.notifyBlockReminders)
        scheduleStreakCheck(app, signedIn && profile.notifyStreaks)
    }

    /** Android 12+ may withhold exact alarms; reminders then arrive within a few minutes instead. */
    fun canUseExactAlarms(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    private fun setAlarm(context: Context, am: AlarmManager, at: Long, pi: PendingIntent) {
        try {
            if (canUseExactAlarms(context)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } catch (e: SecurityException) {
            // Exact-alarm access was revoked in between; fall back to an inexact alarm.
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    private fun blockIntent(context: Context, blockId: Long): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java)
            .setAction(ReminderReceiver.ACTION_BLOCK_REMINDER)
            // A distinct data URI per block keeps each PendingIntent separate.
            .setData(Uri.parse("focusmatrix://block/$blockId"))
            .putExtra(ReminderReceiver.EXTRA_BLOCK_ID, blockId)
        return PendingIntent.getBroadcast(
            context, blockId.toInt(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun streakIntent(context: Context): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.ACTION_STREAK_CHECK)
        return PendingIntent.getBroadcast(
            context, STREAK_REQUEST_CODE, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
