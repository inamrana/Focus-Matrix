package com.focusmatrix.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.focusmatrix.app.data.local.entity.DistractionEntity
import com.focusmatrix.app.data.local.entity.DistractionType
import com.focusmatrix.app.data.local.entity.SessionWithDetails
import com.focusmatrix.app.data.local.entity.SyncStatus
import com.focusmatrix.app.data.local.entity.UploadStatus
import com.focusmatrix.app.ui.AppViewModelFactory
import com.focusmatrix.app.ui.DetailState
import com.focusmatrix.app.ui.PhotoPicker
import com.focusmatrix.app.ui.PhotoViews
import com.focusmatrix.app.ui.SessionDetailViewModel
import com.focusmatrix.app.util.TimeFormat
import kotlinx.coroutines.launch
import java.util.Locale

class SessionDetailActivity : AppCompatActivity() {

    private val sessionId: Long by lazy { intent.getLongExtra(EXTRA_SESSION_ID, -1L) }

    private val app get() = application as FocusMatrixApp
    private val photoPicker = PhotoPicker(this) { uri -> addNotePhoto(this, app, sessionId, uri) }

    private val viewModel: SessionDetailViewModel by viewModels {
        AppViewModelFactory.sessionDetail(sessionId)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_session_detail)

        findViewById<ImageButton>(R.id.btnBackDetail).setOnClickListener { finish() }

        if (sessionId <= 0) {
            Toast.makeText(this, R.string.detail_not_found, Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { state ->
                    when (state) {
                        DetailState.Loading -> Unit
                        DetailState.Missing -> {
                            Toast.makeText(this@SessionDetailActivity, R.string.detail_not_found, Toast.LENGTH_SHORT).show()
                            finish()
                        }
                        is DetailState.Found -> render(state.details)
                    }
                }
            }
        }
    }

    private fun render(details: SessionWithDetails) {
        val s = details.session
        findViewById<TextView>(R.id.tvDetailSubject).text = s.subject
        findViewById<TextView>(R.id.tvDetailWhen).text =
            "${TimeFormat.dayHeader(s.startTime)} · ${TimeFormat.timeRange(s.startTime, s.endTime)}"
        findViewById<TextView>(R.id.tvDetailScore).text = s.focusScore.toString()
        findViewById<TextView>(R.id.tvDetailFocused).text = TimeFormat.duration(s.focusedSeconds)
        findViewById<TextView>(R.id.tvDetailPickups).text = details.distractions.size.toString()

        // Notes card
        findViewById<TextView>(R.id.tvDetailNoteBody).text =
            s.quickNote.ifBlank { getString(R.string.detail_no_note) }
        val photos = details.photos
        val uploaded = photos.count { it.uploadStatus == UploadStatus.UPLOADED }
        val where = when {
            photos.isEmpty() -> if (s.syncStatus == SyncStatus.SYNCED) "Synced" else "On this phone"
            uploaded == photos.size -> "Cloud"
            else -> "On this phone"
        }
        findViewById<TextView>(R.id.tvDetailNoteMeta).text = when (photos.size) {
            0 -> where
            1 -> "1 photo · $where"
            else -> "${photos.size} photos · $where"
        }
        PhotoViews.renderStrip(
            findViewById(R.id.llDetailPhotos), photos,
            onAdd = { photoPicker.show("Add a photo of your notes") },
            onLongPress = { confirmDeletePhoto(this, app, it) }
        )

        renderDistractions(details.distractions)
    }

    private fun renderDistractions(items: List<DistractionEntity>) {
        val container = findViewById<LinearLayout>(R.id.llDistractionLog)
        val empty = findViewById<TextView>(R.id.tvDistractionEmpty)
        container.removeAllViews()
        container.visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
        empty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE

        val inflater = LayoutInflater.from(this)
        items.forEachIndexed { index, d ->
            val row = inflater.inflate(R.layout.item_distraction_log, container, false)
            row.findViewById<View>(R.id.dividerDistraction).visibility = if (index == 0) View.GONE else View.VISIBLE

            val what = if (d.type == DistractionType.FLIP_FACE_UP) "Flipped face-up" else "Picked up"
            row.findViewById<TextView>(R.id.tvDistractionTitle).text = "${TimeFormat.clock(d.offsetSeconds)} · $what"

            val trigger = if (d.type == DistractionType.FLIP_FACE_UP) {
                String.format(Locale.US, "Z %.2f → %+.2f m/s²", d.zBefore, d.zAfter)
            } else {
                String.format(Locale.US, "Motion %.1f m/s²", d.motionPeak)
            }
            val proximity = if (d.proximityNearBefore && !d.proximityNearAfter) " · uncovered" else ""
            val reason = d.reason?.let { " · $it" } ?: ""
            row.findViewById<TextView>(R.id.tvDistractionDetail).text = "$trigger$proximity$reason"
            row.findViewById<TextView>(R.id.tvDistractionAway).text = "${d.secondsAway}s away"
            container.addView(row)
        }
    }

    companion object {
        const val EXTRA_SESSION_ID = "EXTRA_SESSION_ID"

        fun intent(context: Context, sessionId: Long): Intent =
            Intent(context, SessionDetailActivity::class.java).putExtra(EXTRA_SESSION_ID, sessionId)
    }
}
