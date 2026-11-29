package com.focusmatrix.app.session

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.focusmatrix.app.ActiveSessionActivity
import com.focusmatrix.app.FocusMatrixApp
import com.focusmatrix.app.R
import com.focusmatrix.app.notify.Notifications
import com.focusmatrix.app.sensor.FocusSensorMonitor
import com.focusmatrix.app.util.TimeFormat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Keeps the sensors registered (and the CPU awake with a partial wake lock) while a session runs,
 * even when the screen is off because the phone is face-down. Feeds readings to
 * [FocusSessionManager] and shows an ongoing notification with the timer.
 */
class FocusSessionService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var manager: FocusSessionManager
    private var monitor: FocusSensorMonitor? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var tickJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        manager = (application as FocusMatrixApp).sessionManager
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification(),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else 0
        )

        if (!manager.state.value.isActive) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (monitor == null) {
            monitor = FocusSensorMonitor(this) { manager.onReading(it) }.also {
                manager.setHasProximity(it.hasProximity)
                it.start()
            }
        }
        acquireWakeLock()

        if (tickJob == null) {
            tickJob = scope.launch {
                while (isActive) {
                    manager.tick()
                    val s = manager.state.value
                    if (!s.isActive) {
                        // Target reached on its own (not ended by hand): the screen is probably off.
                        if (s.phase == SessionPhase.FINISHED && s.targetMinutes > 0 && s.focusedBankedMs >= s.targetMs()) {
                            Notifications.showSessionComplete(this@FocusSessionService, s.sessionId, s.subject, s.targetMinutes)
                        }
                        stopSelf()
                        break
                    }
                    getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification())
                    delay(1_000)
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        monitor?.stop()
        monitor = null
        wakeLock?.takeIf { it.isHeld }?.release()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(PowerManager::class.java)
        val timeout = manager.state.value.targetMs() + 30 * 60_000L
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FocusMatrix:session").apply {
            setReferenceCounted(false)
            acquire(timeout)
        }
    }

    private fun buildNotification(): Notification {
        val s = manager.state.value
        val text = when (s.phase) {
            SessionPhase.DISTRACTED -> "Picked up · flip face-down to resume"
            SessionPhase.PAUSED -> "Paused at ${TimeFormat.clock(s.focusedMs() / 1000)}"
            else -> "${TimeFormat.clock(s.focusedMs() / 1000)} of ${s.targetMinutes}:00 · ${s.pickups} pickups"
        }
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, ActiveSessionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_sync)
            .setContentTitle(s.subject.ifBlank { "Focus session" })
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(open)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .build()
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Active focus session", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shows the running timer while your phone is face-down"
                }
            )
        }
    }

    companion object {
        private const val CHANNEL_ID = "focus_session"
        private const val NOTIFICATION_ID = 4039

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, FocusSessionService::class.java))
        }
    }
}
