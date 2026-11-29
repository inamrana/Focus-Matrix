package com.focusmatrix.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.text.InputFilter
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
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
import kotlinx.coroutines.flow.first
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

        // Rotation / process death keep the current choice; otherwise take the Planner's block, if any.
        selectedSubject = savedInstanceState?.getString(KEY_SUBJECT)
            ?: intent.getStringExtra(SessionExtras.SUBJECT)?.takeIf { it.isNotBlank() }
            ?: SessionExtras.DEFAULT_SUBJECT
        selectedDuration = savedInstanceState?.getInt(KEY_DURATION)?.takeIf { it > 0 }
            ?: intent.getIntExtra(SessionExtras.TARGET_MINUTES, 0).takeIf { it in 1..SessionExtras.MAX_TARGET }
            ?: SessionExtras.DEFAULT_TARGET
        setupChips()

        monitor = FocusSensorMonitor(this) { onReading(it) }
        if (!monitor.hasAccelerometer) {
            findViewById<TextView>(R.id.tvFlipTitle).text = "No accelerometer found"
            findViewById<TextView>(R.id.tvFlipHint).text = "This phone can't detect a flip. Start the timer manually below."
        }
        // Until the first samples arrive (proximity only reports on change), show a neutral state.
        findViewById<TextView>(R.id.tvSensorZValue).setText(R.string.sensor_waiting)
        findViewById<TextView>(R.id.tvSensorZStatus).setPill(getString(R.string.sensor_pill_waiting), PillKind.NEUTRAL)
        findViewById<TextView>(R.id.tvSensorMotionValue).setText(R.string.sensor_waiting)
        findViewById<TextView>(R.id.tvSensorMotionStatus).setPill(getString(R.string.sensor_pill_waiting), PillKind.NEUTRAL)
        findViewById<TextView>(R.id.tvSensorProxValue).setText(R.string.sensor_prox_waiting)
        findViewById<TextView>(R.id.tvSensorProxStatus).setPill(getString(R.string.sensor_pill_waiting), PillKind.NEUTRAL)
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

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_SUBJECT, selectedSubject)
        outState.putInt(KEY_DURATION, selectedDuration)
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
            // Right after a restart the interrupted session may still be loading: never start a
            // second one on top of it; go back to the restored session instead.
            app.sessionRestore.await()
            if (!app.sessionManager.state.value.isActive) {
                app.sessionManager.start(selectedSubject, selectedDuration, trigger)
            }
            FocusSessionService.start(this@NewSessionActivity)
            startActivity(Intent(this@NewSessionActivity, ActiveSessionActivity::class.java))
            finish()
        }
    }

    private fun setupChips() {
        val subjectRow = findViewById<LinearLayout>(R.id.llSubjectChips)
        val addChip = findViewById<TextView>(R.id.chipSubjectAdd)
        val subjectChips = mutableListOf(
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

        fun bindSubject(chip: TextView) = chip.setOnClickListener {
            selectedSubject = chip.text.toString()
            style(subjectChips, chip)
        }
        subjectChips.forEach { bindSubject(it) }

        /** A subject that isn't one of the presets (typed in, or from a planned block) gets its own chip. */
        fun addSubjectChip(subject: String): TextView {
            subjectChips.firstOrNull { it.text.toString().equals(subject, ignoreCase = true) }?.let { return it }
            val density = resources.displayMetrics.density
            val chip = TextView(this).apply {
                text = subject
                gravity = Gravity.CENTER
                textSize = 13f
                val pad = (16 * density).toInt()
                setPadding(pad, 0, pad, 0)
            }
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, (38 * density).toInt())
                .apply { marginStart = (8 * density).toInt() }
            subjectRow.addView(chip, subjectRow.indexOfChild(addChip), lp)
            subjectChips += chip
            bindSubject(chip)
            return chip
        }

        addChip.setOnClickListener {
            val input = EditText(this).apply {
                hint = getString(R.string.new_session_subject_hint)
                isSingleLine = true
                filters = arrayOf(InputFilter.LengthFilter(MAX_SUBJECT_LENGTH))
            }
            val box = FrameLayout(this).apply {
                val pad = (20 * resources.displayMetrics.density).toInt()
                setPadding(pad, pad / 2, pad, 0)
                addView(input)
            }
            AlertDialog.Builder(this)
                .setTitle(R.string.new_session_add_subject)
                .setView(box)
                .setPositiveButton(R.string.new_session_add_subject_ok) { _, _ ->
                    val subject = input.text.toString().trim()
                    if (subject.isEmpty()) {
                        Toast.makeText(this, R.string.new_session_subject_empty, Toast.LENGTH_SHORT).show()
                    } else {
                        val chip = addSubjectChip(subject)
                        selectedSubject = chip.text.toString()
                        style(subjectChips, chip)
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
        addSubjectChip(selectedSubject)
        durationChips.forEach { chip ->
            chip.setOnClickListener {
                selectedDuration = chip.text.toString().filter { it.isDigit() }.toIntOrNull() ?: SessionExtras.DEFAULT_TARGET
                style(durationChips, chip)
            }
        }

        subjectChips.firstOrNull { it.text.toString().equals(selectedSubject, ignoreCase = true) }?.let { style(subjectChips, it) }

        // Subjects used in earlier sessions (typed in with "+ Add" or from the Planner) come back as chips.
        lifecycleScope.launch {
            app.repository.observeSubjects().first().filter { it.isNotBlank() }.forEach { addSubjectChip(it) }
            subjectChips.firstOrNull { it.text.toString().equals(selectedSubject, ignoreCase = true) }?.let { style(subjectChips, it) }
        }
        durationChips.firstOrNull { it.text.toString().startsWith("$selectedDuration ") }?.let { style(durationChips, it) }
    }

    private companion object {
        const val KEY_SUBJECT = "subject"
        const val KEY_DURATION = "duration"
        const val MAX_SUBJECT_LENGTH = 40
    }
}
