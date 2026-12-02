package com.focusmatrix.app.notify

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.TaskStackBuilder
import androidx.core.content.ContextCompat
import com.focusmatrix.app.HomeActivity
import com.focusmatrix.app.NewSessionActivity
import com.focusmatrix.app.ProfileActivity
import com.focusmatrix.app.R
import com.focusmatrix.app.SessionCompleteActivity
import com.focusmatrix.app.SessionExtras
import com.focusmatrix.app.StatsActivity
import com.focusmatrix.app.data.local.entity.PlannedBlockEntity
import com.focusmatrix.app.util.TimeFormat

/**
 * Notification channels and the app's notifications (besides the running-timer one,
 * which [com.focusmatrix.app.session.FocusSessionService] owns).
 *
 * Each kind has its own channel, so the user can mute one kind in Android settings
 * without losing the others.
 */
object Notifications {

    const val CHANNEL_REMINDERS = "block_reminders"
    const val CHANNEL_STREAKS = "streaks"
    const val CHANNEL_SYNC = "sync_alerts"
    const val CHANNEL_RESULTS = "session_results"

    private const val ID_STREAK = 2001
    private const val ID_SYNC = 2002
    private const val ID_RESULT = 2003
    private const val ID_TARGET = 2004
    private const val ID_STREAK_UP = 2005
    private const val ID_SYNC_DONE = 2006
    private const val ID_BLOCK_BASE = 3000

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_REMINDERS, "Planned block reminders", NotificationManager.IMPORTANCE_HIGH)
                    .apply { description = "A heads-up 10 minutes before a planned study block starts." },
                NotificationChannel(CHANNEL_STREAKS, "Streaks & targets", NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = "Daily target reached, streak kept, and an evening nudge when your streak is at risk." },
                NotificationChannel(CHANNEL_SYNC, "Sync alerts", NotificationManager.IMPORTANCE_LOW)
                    .apply { description = "Tells you when sessions or photos couldn't be backed up to the cloud." },
                NotificationChannel(CHANNEL_RESULTS, "Session results", NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = "Tells you when a focus session reaches its target while the phone is face-down." }
            )
        )
    }

    /** True when Android will actually show our notifications (runtime permission on 13+, app not blocked). */
    fun canPost(context: Context): Boolean {
        val permission = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return permission && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    /** "DSA revision starts in 10 min" with a Start action that opens the session setup screen. */
    fun showBlockReminder(context: Context, block: PlannedBlockEntity, now: Long = System.currentTimeMillis()) {
        val start = startSessionIntent(context, block, requestCode = block.id.toInt())
        val title = "${block.title} ${startsIn(block.startTime, now)}"
        val notification = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_bell)
            .setContentTitle(title)
            .setContentText("Flip your phone face-down when you're ready.")
            .setSubText("${block.subject} · ${block.durationMinutes} min")
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setWhen(block.startTime)
            .setShowWhen(true)
            .setAutoCancel(true)
            .setContentIntent(start)
            .addAction(R.drawable.ic_play, "Start now", start)
            .build()
        post(context, ID_BLOCK_BASE + block.id.toInt(), notification)
    }

    fun cancelBlockReminder(context: Context, blockId: Long) {
        NotificationManagerCompat.from(context).cancel(ID_BLOCK_BASE + blockId.toInt())
    }

    fun showStreakAtRisk(context: Context, streakDays: Int) {
        val dayText = if (streakDays == 1) "1-day streak" else "$streakDays-day streak"
        val notification = NotificationCompat.Builder(context, CHANNEL_STREAKS)
            .setSmallIcon(R.drawable.ic_fire)
            .setContentTitle("Keep your $dayText going")
            .setContentText("You haven't focused yet today. Even 25 minutes keeps the streak alive.")
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(stackIntent(context, Intent(context, NewSessionActivity::class.java), requestCode = ID_STREAK))
            .build()
        post(context, ID_STREAK, notification)
    }

    /** Today's focused time just crossed the daily target set on Home. */
    fun showTargetReached(context: Context, targetMinutes: Int, focusedSeconds: Long) {
        val notification = NotificationCompat.Builder(context, CHANNEL_STREAKS)
            .setSmallIcon(R.drawable.ic_check)
            .setContentTitle("Daily target reached")
            .setContentText(
                "${TimeFormat.duration(focusedSeconds)} of deep work today · your ${TimeFormat.duration(targetMinutes * 60L)} target is done."
            )
            .setAutoCancel(true)
            .setContentIntent(stackIntent(context, Intent(context, StatsActivity::class.java), requestCode = ID_TARGET))
            .build()
        post(context, ID_TARGET, notification)
    }

    /** First session of the day kept a streak going. */
    fun showStreakKept(context: Context, streakDays: Int) {
        val notification = NotificationCompat.Builder(context, CHANNEL_STREAKS)
            .setSmallIcon(R.drawable.ic_fire)
            .setContentTitle("$streakDays-day focus streak")
            .setContentText("Today counts. Come back tomorrow to make it ${streakDays + 1}.")
            .setAutoCancel(true)
            .setContentIntent(stackIntent(context, Intent(context, StatsActivity::class.java), requestCode = ID_STREAK_UP))
            .build()
        post(context, ID_STREAK_UP, notification)
    }

    /** A sync the user is waiting for (reconnect, retry or "Sync now") finished uploading. */
    fun showSyncDone(context: Context, uploaded: Int, photos: Int) {
        val what = buildList {
            add(if (uploaded == 1) "1 change" else "$uploaded changes")
            if (photos > 0) add(if (photos == 1) "1 photo" else "$photos photos")
        }.joinToString(" and ")
        val notification = NotificationCompat.Builder(context, CHANNEL_SYNC)
            .setSmallIcon(R.drawable.ic_check)
            .setContentTitle("Backed up to the cloud")
            .setContentText("$what uploaded. Everything on this phone is synced.")
            .setAutoCancel(true)
            .setContentIntent(stackIntent(context, Intent(context, ProfileActivity::class.java), requestCode = ID_SYNC_DONE))
            .build()
        post(context, ID_SYNC_DONE, notification)
    }

    fun showSyncFailed(context: Context, reason: String?) {
        val notification = NotificationCompat.Builder(context, CHANNEL_SYNC)
            .setSmallIcon(R.drawable.ic_sync)
            .setContentTitle("Backup paused")
            .setContentText("Some changes are only on this phone. Open Profile and tap Sync now.")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "Some sessions or photos are only on this phone. Open Profile and tap Sync now to try again." +
                        (reason?.let { "\n\nReason: ${it.take(120)}" } ?: "")
                )
            )
            .setAutoCancel(true)
            .setContentIntent(stackIntent(context, Intent(context, ProfileActivity::class.java), requestCode = ID_SYNC))
            .build()
        post(context, ID_SYNC, notification)
    }

    fun cancelSyncFailed(context: Context) = NotificationManagerCompat.from(context).cancel(ID_SYNC)

    /** The session reached its target while the phone was face-down: tap to see the score. */
    fun showSessionComplete(context: Context, sessionId: Long, subject: String, targetMinutes: Int) {
        val notification = NotificationCompat.Builder(context, CHANNEL_RESULTS)
            .setSmallIcon(R.drawable.ic_check)
            .setContentTitle("Session complete")
            .setContentText("$subject · $targetMinutes min done. Tap to see your focus score.")
            .setAutoCancel(true)
            .setContentIntent(
                stackIntent(context, SessionCompleteActivity.intent(context, sessionId), requestCode = ID_RESULT)
            )
            .build()
        post(context, ID_RESULT, notification)
    }

    fun cancelSessionComplete(context: Context) = NotificationManagerCompat.from(context).cancel(ID_RESULT)

    /** "starts in 10 min", "starts in 1 min", "is starting now". */
    fun startsIn(startTime: Long, now: Long): String {
        val minutes = Math.round((startTime - now) / 60_000.0)
        return when {
            minutes <= 0 -> "is starting now"
            minutes == 1L -> "starts in 1 min"
            minutes < 60 -> "starts in $minutes min"
            else -> "starts at ${TimeFormat.time(startTime)}"
        }
    }

    private fun startSessionIntent(context: Context, block: PlannedBlockEntity, requestCode: Int): PendingIntent {
        val intent = Intent(context, NewSessionActivity::class.java)
            .putExtra(SessionExtras.SUBJECT, block.subject)
            .putExtra(SessionExtras.TARGET_MINUTES, block.durationMinutes)
        return stackIntent(context, intent, requestCode)
    }

    /** Opens [target] with Home underneath, so Back goes to the app instead of closing it. */
    private fun stackIntent(context: Context, target: Intent, requestCode: Int): PendingIntent =
        TaskStackBuilder.create(context)
            .addNextIntent(Intent(context, HomeActivity::class.java))
            .addNextIntent(target)
            .getPendingIntent(requestCode, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)!!

    @SuppressLint("MissingPermission") // checked by canPost()
    private fun post(context: Context, id: Int, notification: android.app.Notification) {
        if (!canPost(context)) return
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (e: SecurityException) {
            // Permission was revoked between the check and the call; nothing to show.
        }
    }
}
