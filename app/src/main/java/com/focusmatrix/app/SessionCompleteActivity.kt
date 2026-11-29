package com.focusmatrix.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.focusmatrix.app.notify.Notifications
import com.focusmatrix.app.ui.PhotoPicker
import com.focusmatrix.app.ui.PhotoViews
import com.focusmatrix.app.data.local.entity.SessionWithDetails
import com.focusmatrix.app.util.FocusScore
import com.focusmatrix.app.util.TimeFormat
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Screen 06: the scored result of the session that just ended, with its pickup timeline. */
class SessionCompleteActivity : AppCompatActivity() {

    private val app get() = application as FocusMatrixApp
    private val sessionId by lazy { intent.getLongExtra(EXTRA_SESSION_ID, -1L) }
    private val photoPicker = PhotoPicker(this) { uri -> addNotePhoto(this, app, sessionId, uri) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_session_complete)

        // The running-session state is no longer needed; the database row is the source of truth now.
        app.sessionManager.reset()
        Notifications.cancelSessionComplete(this)

        // Note photos: saved on the phone at once, uploaded to Cloudinary by the sync worker.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                app.repository.observeNotePhotos(sessionId).collect { photos ->
                    findViewById<TextView>(R.id.tvCompletePhotoCount).text = PhotoViews.summary(photos)
                    PhotoViews.renderStrip(
                        findViewById(R.id.llCompletePhotos), photos,
                        onAdd = { photoPicker.show("Snap your notes") },
                        onLongPress = { confirmDeletePhoto(this@SessionCompleteActivity, app, it) }
                    )
                }
            }
        }

        val btnSave = findViewById<Button>(R.id.btnSaveSession)
        btnSave.isEnabled = false

        lifecycleScope.launch {
            val details = app.repository.getSessionWithDetails(sessionId)
            if (details == null) {
                Toast.makeText(this@SessionCompleteActivity, R.string.detail_not_found, Toast.LENGTH_SHORT).show()
                finish()
                return@launch
            }
            render(details)
            btnSave.isEnabled = true
            btnSave.setOnClickListener { save(details, btnSave) }
        }
    }

    private fun render(details: SessionWithDetails) {
        val s = details.session
        val pickups = details.distractions.size
        findViewById<TextView>(R.id.tvCompleteScore).text = s.focusScore.toString()
        findViewById<TextView>(R.id.tvCompleteLabel).text = FocusScore.label(s.focusScore)
        findViewById<TextView>(R.id.tvCompleteMeta).text =
            "${s.focusedSeconds / 60} min · ${if (pickups == 1) "1 pickup" else "$pickups pickups"} · ${s.subject}"

        findViewById<TextView>(R.id.tvTimelineStart).text = TimeFormat.time(s.startTime)
        findViewById<TextView>(R.id.tvTimelineEnd).text = TimeFormat.time(s.endTime)
        val offsets = details.distractions.map { TimeFormat.clock(it.offsetSeconds) }
        findViewById<TextView>(R.id.tvTimelinePickups).text = when (offsets.size) {
            0 -> "No pickups"
            1 -> "Pickup at ${offsets[0]}"
            else -> "Pickups at ${offsets.dropLast(1).joinToString(", ")} and ${offsets.last()}"
        }

        if (s.quickNote.isNotBlank()) findViewById<EditText>(R.id.etSessionNotes).setText(s.quickNote)

        // Pickup markers positioned along the bar by their offset into the focused time.
        val timeline = findViewById<FrameLayout>(R.id.flTimeline)
        timeline.post {
            val total = s.focusedSeconds.coerceAtLeast(1)
            val markerW = dp(6)
            details.distractions.forEach { d ->
                val fraction = (d.offsetSeconds.toFloat() / total).coerceIn(0f, 1f)
                val marker = View(this).apply {
                    background = ContextCompat.getDrawable(this@SessionCompleteActivity, R.drawable.bg_button_amber)
                    layoutParams = FrameLayout.LayoutParams(markerW, FrameLayout.LayoutParams.MATCH_PARENT).apply {
                        gravity = Gravity.START
                        marginStart = ((timeline.width - markerW) * fraction).roundToInt()
                    }
                }
                timeline.addView(marker)
            }
        }
    }

    private fun save(details: SessionWithDetails, button: Button) {
        button.isEnabled = false
        val note = findViewById<EditText>(R.id.etSessionNotes).text.toString().trim()
        lifecycleScope.launch {
            // Re-read the row: the sync worker may have uploaded it (and stored its cloud id) while
            // this screen was open. Writing the old copy back would drop that id and duplicate it in the cloud.
            val current = app.repository.getSession(details.session.id) ?: details.session
            if (current.quickNote != note) app.repository.updateSession(current.copy(quickNote = note))
            Toast.makeText(this@SessionCompleteActivity, "Session saved on this phone", Toast.LENGTH_SHORT).show()
            startActivity(SessionDetailActivity.intent(this@SessionCompleteActivity, details.session.id))
            finish()
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).roundToInt()

    companion object {
        private const val EXTRA_SESSION_ID = "EXTRA_SESSION_ID"

        fun intent(context: Context, sessionId: Long): Intent =
            Intent(context, SessionCompleteActivity::class.java).putExtra(EXTRA_SESSION_ID, sessionId)
    }
}
