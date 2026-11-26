package com.focusmatrix.app

import android.graphics.Typeface
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.focusmatrix.app.data.local.entity.DistractionType
import com.focusmatrix.app.session.ActiveSessionState
import com.focusmatrix.app.session.SessionPhase
import com.focusmatrix.app.ui.PillKind
import com.focusmatrix.app.ui.setPill
import com.focusmatrix.app.util.TimeFormat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Screen 05: shown when the sensors detect a pickup / flip. Displays the readings that triggered
 * it, lets the user tag a reason, and closes itself as soon as the phone is face-down again.
 */
class DistractionActivity : AppCompatActivity() {

    private val manager get() = (application as FocusMatrixApp).sessionManager

    private val reasonChips by lazy {
        listOf(
            findViewById<TextView>(R.id.chipReasonNotification),
            findViewById<TextView>(R.id.chipReasonCall),
            findViewById<TextView>(R.id.chipReasonLookup),
            findViewById<TextView>(R.id.chipReasonOther)
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_distraction)

        reasonChips.forEach { chip ->
            chip.setOnClickListener {
                val reason = chip.text.toString()
                val current = manager.state.value.lastDistraction?.reason
                manager.setReason(if (current == reason) null else reason)
            }
        }

        findViewById<Button>(R.id.btnResumeSession).setOnClickListener {
            manager.resume()
            finish()
        }
        findViewById<Button>(R.id.btnEndDistractionSession).setOnClickListener {
            lifecycleScope.launch {
                manager.finish()
                finish() // Active screen underneath navigates to Session Complete.
            }
        }

        // Back = keep the session paused and return to the timer screen.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = finish()
        })

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    manager.state.collect { s ->
                        if (s.phase != SessionPhase.DISTRACTED) finish() else render(s)
                    }
                }
                launch {
                    while (true) {
                        val s = manager.state.value
                        findViewById<TextView>(R.id.tvAwayTimer).text = TimeFormat.clock(s.awaySeconds().toLong())
                        delay(1_000)
                    }
                }
            }
        }
    }

    private fun render(s: ActiveSessionState) {
        val d = s.lastDistraction ?: return
        val flipped = d.type == DistractionType.FLIP_FACE_UP

        findViewById<TextView>(R.id.tvDistractionTitle).text = if (flipped) "Phone flipped face-up" else "Phone picked up"
        findViewById<TextView>(R.id.tvDistractionSubtitle).text =
            "At ${TimeFormat.clock(d.offsetSeconds)} into your ${s.subject} session.\nLogged as distraction #${s.pickups}."

        findViewById<TextView>(R.id.tvDzValue).text =
            String.format(Locale.US, "%+.2f → %+.2f m/s²", d.zBefore, d.zAfter)
        findViewById<TextView>(R.id.tvDzStatus).setPill(
            if (flipped) "Flipped" else if (d.zAfter > -6f) "Lifted" else "Stable",
            if (d.zAfter > -6f) PillKind.WARN else PillKind.NEUTRAL
        )

        val exceeded = d.motionPeak > s.sensitivity
        findViewById<TextView>(R.id.tvDmotionValue).text =
            String.format(Locale.US, "%.1f m/s² · threshold %.1f", d.motionPeak, s.sensitivity)
        findViewById<TextView>(R.id.tvDmotionStatus)
            .setPill(if (exceeded) "Exceeded" else "Below", if (exceeded) PillKind.WARN else PillKind.NEUTRAL)

        if (!s.hasProximity) {
            findViewById<TextView>(R.id.tvDproxValue).text = "Not available"
            findViewById<TextView>(R.id.tvDproxStatus).setPill("No sensor", PillKind.NEUTRAL)
        } else {
            val uncovered = d.proximityNearBefore && !d.proximityNearAfter
            findViewById<TextView>(R.id.tvDproxValue).text =
                "${if (d.proximityNearBefore) "Near" else "Far"} → ${if (d.proximityNearAfter) "Near" else "Far"}"
            findViewById<TextView>(R.id.tvDproxStatus)
                .setPill(if (uncovered) "Uncovered" else "Covered", if (uncovered) PillKind.WARN else PillKind.NEUTRAL)
        }

        reasonChips.forEach { chip ->
            val on = chip.text.toString() == d.reason
            chip.background = ContextCompat.getDrawable(this, if (on) R.drawable.bg_chip_selected else R.drawable.bg_chip_unselected)
            chip.setTextColor(ContextCompat.getColor(this, if (on) R.color.text_on_accent else R.color.text_white))
            chip.setTypeface(null, if (on) Typeface.BOLD else Typeface.NORMAL)
        }
    }
}
