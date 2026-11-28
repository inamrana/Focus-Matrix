package com.focusmatrix.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.focusmatrix.app.sensor.DetectorEvent
import com.focusmatrix.app.sensor.FlipDetector
import com.focusmatrix.app.sensor.FocusSensorMonitor
import com.focusmatrix.app.sensor.SensorReading
import com.focusmatrix.app.session.FocusSessionService
import com.focusmatrix.app.ui.PillKind
import com.focusmatrix.app.ui.setPill
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Screen 03: pick subject + length, then flip the phone face-down. The live sensor check
 * shows the accelerometer Z-axis, proximity and motion values; once the phone has been
 * face-down, covered and still for 1.5 s the session starts automatically.
 */
class NewSessionActivity : AppCompatActivity() {

    private var selectedSubject = SessionExtras.DEFAULT_SUBJECT
    private var selectedDuration = SessionExtras.DEFAULT_TARGET

    private val app get() = application as FocusMatrixApp
    private val detector = FlipDetector()
    private lateinit var monitor: FocusSensorMonitor
    private var starting = false

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* timer works either way */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // A session is already running: go straight back to it.
        if (app.sessionManager.state.value.isActive) {
            startActivity(Intent(this, ActiveSessionActivity::class.java))
            finish()
            return
        }

        setContentView(R.layout.activity_new_session)
        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }

        intent.getStringExtra(SessionExtras.SUBJECT)?.let { selectedSubject = it }
        intent.getIntExtra(SessionExtras.TARGET_MINUTES, 0).takeIf { it > 0 }?.let { selectedDuration = it }
        setupChips()

        monitor = FocusSensorMonitor(this) { onReading(it) }
        if (!monitor.hasAccelerometer) {
            findViewById<TextView>(R.id.tvFlipTitle).text = "No accelerometer found"
            findViewById<TextView>(R.id.tvFlipHint).text = "This phone can't detect a flip. Start the timer manually below."
        }
        if (!monitor.hasProximity) {
            findViewById<TextView>(R.id.tvSensorProxValue).text = "Not available · Z-axis only"
            findViewById<TextView>(R.id.tvSensorProxStatus).setPill("No sensor", PillKind.NEUTRAL)
        }

        lifecycleScope.launch {
            val sensitivity = app.repository.getProfile().pickupSensitivity
            detector.config = detector.config.copy(motionThreshold = sensitivity)
        }

        findViewById<Button>(R.id.btnStartManually).setOnClickListener { startSession(null) }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // Sensor lifecycle: register in onResume, unregister in onPause.
    override fun onResume() {
        super.onResume()
        if (::monitor.isInitialized) {
            detector.reset()
            monitor.start()
        }
    }

    override fun onPause() {
        if (::monitor.isInitialized) monitor.stop()
        super.onPause()
    }

    private fun onReading(r: SensorReading) {
        renderSensorCheck(r)
        if (detector.onReading(r) is DetectorEvent.FaceDownStable) startSession(r)
    }

    private fun renderSensorCheck(r: SensorReading) {
        val faceDown = r.z < detector.config.faceDownZ
        findViewById<TextView>(R.id.tvSensorZValue).text =
            String.format(Locale.US, "%+.2f m/s² · needs ≈ −9.8", r.z)
        findViewById<TextView>(R.id.tvSensorZStatus).setPill(
            when {
                faceDown -> "Face-down"
                r.z > detector.config.faceUpZ -> "Face-up"
                else -> "Tilted"
            },
            if (faceDown) PillKind.GOOD else PillKind.WARN
        )

        if (r.near != null) {
            findViewById<TextView>(R.id.tvSensorProxValue).text =
                r.proximityCm?.let { String.format(Locale.US, "%.1f cm · needs near", it) } ?: "Waiting for reading…"
            findViewById<TextView>(R.id.tvSensorProxStatus)
                .setPill(if (r.near) "Near" else "Far", if (r.near) PillKind.GOOD else PillKind.WARN)
        }

        val still = detector.isStill(r)
        findViewById<TextView>(R.id.tvSensorMotionValue).text =
            String.format(Locale.US, "%.2f m/s² · threshold %.1f", r.motion, detector.config.motionThreshold)
        findViewById<TextView>(R.id.tvSensorMotionStatus)
            .setPill(if (still) "Still" else "Moving", if (still) PillKind.GOOD else PillKind.WARN)

        val ready = detector.isFaceDownPosture(r) && still
        findViewById<TextView>(R.id.tvFlipTitle).text = if (ready) "Hold still…" else "Ready to focus?"
    }

    private fun startSession(trigger: SensorReading?) {
        if (starting) return
        starting = true
        if (::monitor.isInitialized) monitor.stop()
        lifecycleScope.launch {
            app.sessionManager.start(selectedSubject, selectedDuration, trigger)
            FocusSessionService.start(this@NewSessionActivity)
            startActivity(Intent(this@NewSessionActivity, ActiveSessionActivity::class.java))
            finish()
        }
    }

    private fun setupChips() {
        val subjectChips = listOf(
            findViewById<TextView>(R.id.chipSubjectCS),
            findViewById<TextView>(R.id.chipSubjectDSA),
            findViewById<TextView>(R.id.chipSubjectCalc)
        )
        val durationChips = listOf(
            findViewById<TextView>(R.id.chipDuration25),
            findViewById<TextView>(R.id.chipDuration50),
            findViewById<TextView>(R.id.chipDuration90)
        )

        fun style(chips: List<TextView>, selected: TextView) = chips.forEach { c ->
            val on = c == selected
            c.background = ContextCompat.getDrawable(this, if (on) R.drawable.bg_chip_selected else R.drawable.bg_chip_unselected)
            c.setTextColor(ContextCompat.getColor(this, if (on) R.color.text_on_accent else R.color.text_white))
        }

        subjectChips.forEach { chip ->
            chip.setOnClickListener {
                selectedSubject = chip.text.toString()
                style(subjectChips, chip)
            }
        }
        durationChips.forEach { chip ->
            chip.setOnClickListener {
                selectedDuration = chip.text.toString().filter { it.isDigit() }.toIntOrNull() ?: SessionExtras.DEFAULT_TARGET
                style(durationChips, chip)
            }
        }

        subjectChips.firstOrNull { it.text.toString() == selectedSubject }?.let { style(subjectChips, it) }
        durationChips.firstOrNull { it.text.toString().startsWith("$selectedDuration ") }?.let { style(durationChips, it) }
    }
}
