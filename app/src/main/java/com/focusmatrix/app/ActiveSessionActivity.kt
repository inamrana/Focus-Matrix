package com.focusmatrix.app

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.focusmatrix.app.session.ActiveSessionState
import com.focusmatrix.app.session.FocusSessionService
import com.focusmatrix.app.session.SessionPhase
import com.focusmatrix.app.ui.TimerRingView
import com.focusmatrix.app.util.TimeFormat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Screen 04: live timer for the running session. Everything shown here comes from
 * [com.focusmatrix.app.session.FocusSessionManager]; this screen only renders it and opens the
 * Distraction / Complete screens when the session state changes.
 */
class ActiveSessionActivity : AppCompatActivity() {

    private val manager get() = (application as FocusMatrixApp).sessionManager

    /** Pickup count we've already shown the Distraction screen for. */
    private var shownPickups = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_active_session)

        // Fresh screen: show the Distraction screen for any pickup that is still open.
        shownPickups = savedInstanceState?.getInt(KEY_SHOWN, 0) ?: 0

        val btnPause = findViewById<Button>(R.id.btnPauseSession)
        btnPause.setOnClickListener {
            when (manager.state.value.phase) {
                SessionPhase.FOCUSING -> manager.pause()
                SessionPhase.PAUSED, SessionPhase.DISTRACTED -> manager.resume()
                else -> Unit
            }
        }
        if (BuildConfig.DEBUG) {
            // Debug builds: long-press Pause to simulate a pickup (handy on an emulator).
            btnPause.setOnLongClickListener {
                manager.simulatePickup()
                true
            }
        }

        findViewById<Button>(R.id.btnEndSession).setOnClickListener { confirmEnd() }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = confirmEnd()
        })

        lifecycleScope.launch {
            // After process death the session comes back from its checkpoint; wait for that first.
            (application as FocusMatrixApp).sessionRestore.await()
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                // Sensors run in the foreground service; (re)start it if the process was restarted.
                if (manager.state.value.isActive) FocusSessionService.start(this@ActiveSessionActivity)
                launch { manager.state.collect { onState(it) } }
                // Re-render every second so the clock ticks between sensor samples.
                launch {
                    while (true) {
                        render(manager.state.value)
                        delay(1_000)
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_SHOWN, shownPickups)
    }

    private fun onState(s: ActiveSessionState) {
        when (s.phase) {
            SessionPhase.IDLE -> {
                // Nothing running (e.g. the process was restarted): go home.
                finish()
                return
            }
            SessionPhase.FINISHED -> {
                startActivity(SessionCompleteActivity.intent(this, s.sessionId))
                finish()
                return
            }
            SessionPhase.DISTRACTED -> if (s.pickups > shownPickups) {
                shownPickups = s.pickups
                startActivity(Intent(this, DistractionActivity::class.java))
            }
            else -> Unit
        }
        render(s)
    }

    private fun render(s: ActiveSessionState) {
        if (!s.isActive) return
        val focusedSec = s.focusedMs() / 1000

        findViewById<TextView>(R.id.tvActiveSubject).text = s.subject
        findViewById<TextView>(R.id.tvTimerCountdown).text = TimeFormat.clock(focusedSec)
        findViewById<TextView>(R.id.tvTimerTarget).text = "of ${TimeFormat.clock(s.targetMs() / 1000)}"

        val ring = findViewById<TimerRingView>(R.id.timerRing)
        ring.progress = if (s.targetMs() > 0) s.focusedMs().toFloat() / s.targetMs() else 0f
        ring.warning = s.phase != SessionPhase.FOCUSING

        val (status, subtitle, hint) = when (s.phase) {
            SessionPhase.DISTRACTED -> Triple(
                "Picked up · timer paused",
                "Distraction #${s.pickups} logged",
                "Flip the phone back face-down to resume."
            )
            SessionPhase.PAUSED -> Triple("Paused", "Timer stopped", "Tap Resume when you're ready.")
            else -> if (s.faceDown) Triple(
                "Face-down · locked in",
                "Deep work in progress",
                "Screen stays off while face-down. Picking up or flipping the phone logs a distraction."
            ) else Triple(
                "Timer running · not face-down",
                "Place your phone face-down",
                "Pickups are tracked once the phone is lying face-down."
            )
        }
        findViewById<TextView>(R.id.tvActiveStatus).text = status
        findViewById<TextView>(R.id.tvActiveSubtitle).text = subtitle
        findViewById<TextView>(R.id.tvActiveHint).text = hint
        findViewById<TextView>(R.id.tvActiveStatus).setTextColor(
            ContextCompat.getColor(this, if (s.phase == SessionPhase.FOCUSING) R.color.accent_lavender else R.color.accent_amber)
        )

        findViewById<TextView>(R.id.tvActivePickups).text = if (s.pickups == 1) "1 Pickup" else "${s.pickups} Pickups"
        findViewById<TextView>(R.id.tvActiveZ).text =
            s.reading?.let { String.format(Locale.US, "%+.2f Z m/s²", it.z) } ?: "— Z m/s²"
        findViewById<TextView>(R.id.tvActiveProximity).text = when {
            !s.hasProximity -> "No proximity"
            s.reading?.near == true -> "Near Proximity"
            s.reading?.near == false -> "Far Proximity"
            else -> "— Proximity"
        }

        findViewById<Button>(R.id.btnPauseSession).text =
            if (s.phase == SessionPhase.FOCUSING) "Pause" else "Resume"
    }

    private fun confirmEnd() {
        val s = manager.state.value
        if (!s.isActive) {
            finish()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("End session?")
            .setMessage("You've focused for ${TimeFormat.duration(s.focusedMs() / 1000)} of ${s.targetMinutes} min.")
            .setPositiveButton("End session") { _, _ -> endSession() }
            .setNegativeButton("Keep going", null)
            .show()
    }

    private fun endSession() {
        lifecycleScope.launch {
            val id = manager.finish()
            if (id <= 0) {
                Toast.makeText(this@ActiveSessionActivity, "Session could not be saved", Toast.LENGTH_SHORT).show()
                finish()
            }
            // Navigation to the Complete screen happens in onState(FINISHED).
        }
    }

    private companion object {
        const val KEY_SHOWN = "shown_pickups"
    }
}
