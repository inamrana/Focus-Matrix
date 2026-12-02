package com.focusmatrix.app

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import androidx.appcompat.app.AlertDialog
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.focusmatrix.app.session.ActiveSessionState
import com.focusmatrix.app.session.SessionPhase
import com.focusmatrix.app.ui.AppViewModelFactory
import com.focusmatrix.app.ui.HomeUiState
import com.focusmatrix.app.ui.HomeViewModel
import com.focusmatrix.app.ui.PhotoViews
import com.focusmatrix.app.util.TimeFormat
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class HomeActivity : AppCompatActivity() {

    private val viewModel: HomeViewModel by viewModels { AppViewModelFactory.home() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_home)

        NavigationHelper.setupBottomNav(this, NavigationHelper.Tab.HOME)

        val app = application as FocusMatrixApp
        findViewById<View>(R.id.cardFlipToFocus).setOnClickListener {
            val s = app.sessionManager.state.value
            // A session that reached its target while another screen was open: show its result.
            if (s.phase == SessionPhase.FINISHED) startActivity(SessionCompleteActivity.intent(this, s.sessionId))
            else startActivity(Intent(this, NewSessionActivity::class.java))
        }
        findViewById<View>(R.id.cardUpcomingSchedule).setOnClickListener {
            startActivity(Intent(this, PlannerActivity::class.java))
        }
        val changeTarget = View.OnClickListener { pickDailyTarget(app) }
        findViewById<TextView>(R.id.tvTargetProgress).setOnClickListener(changeTarget)
        findViewById<ProgressBar>(R.id.progressDailyTarget).setOnClickListener(changeTarget)

        val openProfile = View.OnClickListener { startActivity(Intent(this, ProfileActivity::class.java)) }
        findViewById<TextView>(R.id.btnHomeProfileAvatar).setOnClickListener(openProfile)
        findViewById<ImageView>(R.id.ivHomeAvatar).setOnClickListener(openProfile)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    combine(viewModel.state, app.networkMonitor.online) { s, o -> s to o }.collect { (s, o) -> render(s, o) }
                }
                launch { app.sessionManager.state.collect { renderHero(it) } }
            }
        }
    }

    /** Daily focus target used for the progress bar and the "Daily target reached" notification. */
    private fun pickDailyTarget(app: FocusMatrixApp) {
        lifecycleScope.launch {
            val current = app.repository.getProfile().dailyTargetMinutes
            val labels = TARGET_OPTIONS.map { TimeFormat.duration(it * 60L) }.toTypedArray()
            AlertDialog.Builder(this@HomeActivity)
                .setTitle(R.string.home_target_title)
                .setSingleChoiceItems(labels, TARGET_OPTIONS.indexOf(current)) { dialog, which ->
                    val minutes = TARGET_OPTIONS[which]
                    lifecycleScope.launch {
                        app.repository.saveProfile(app.repository.getProfile().copy(dailyTargetMinutes = minutes))
                        Toast.makeText(
                            this@HomeActivity, getString(R.string.home_target_saved, labels[which]), Toast.LENGTH_SHORT
                        ).show()
                    }
                    dialog.dismiss()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }

    private companion object {
        val TARGET_OPTIONS = listOf(30, 60, 90, 120, 180, 240, 300, 360, 480)
    }

    /** The hero tile becomes a way back into a running (or restored, paused) session. */
    private fun renderHero(s: ActiveSessionState) {
        val title = findViewById<TextView>(R.id.tvHeroTitle)
        val subtitle = findViewById<TextView>(R.id.tvHeroSubtitle)
        if (s.phase == SessionPhase.FINISHED) {
            title.setText(R.string.home_hero_finished)
            subtitle.text = getString(R.string.home_hero_finished_sub, s.subject)
        } else if (s.isActive) {
            title.setText(if (s.phase == SessionPhase.PAUSED) R.string.home_hero_paused else R.string.home_hero_running)
            subtitle.text = getString(R.string.home_hero_return, s.subject, TimeFormat.clock(s.focusedMs() / 1000))
        } else {
            title.setText(R.string.home_hero_title)
            subtitle.setText(R.string.home_hero_subtitle)
        }
    }

    private fun render(state: HomeUiState, online: Boolean) {
        val now = System.currentTimeMillis()
        findViewById<TextView>(R.id.tvHomeDate).text = TimeFormat.fullDay(now)
        findViewById<TextView>(R.id.tvHomeGreeting).text = TimeFormat.greeting(now)
        // Avatar: Glide loads the uploaded photo (cloud URL after a sign-in on a new phone).
        PhotoViews.bindAvatar(findViewById(R.id.ivHomeAvatar), findViewById(R.id.btnHomeProfileAvatar), state.profile)

        // Sync pill: green "Synced", amber "N pending", or amber "Offline"
        val syncText = findViewById<TextView>(R.id.tvHomeSyncStatus)
        val syncIcon = findViewById<ImageView>(R.id.ivHomeSyncIcon)
        val synced = state.pendingSync == 0
        val color = ContextCompat.getColor(this, if (synced) R.color.accent_green else R.color.accent_amber)
        syncText.text = when {
            !online && !synced -> "Offline · ${state.pendingSync}"
            !online -> "Offline"
            synced -> "Synced"
            else -> "${state.pendingSync} pending"
        }
        syncText.setTextColor(color)
        syncIcon.setImageResource(if (synced) R.drawable.ic_check else R.drawable.ic_sync)
        syncIcon.imageTintList = ColorStateList.valueOf(color)

        findViewById<TextView>(R.id.tvTodayDeepWork).text = TimeFormat.duration(state.todayFocusedSeconds)
        findViewById<TextView>(R.id.tvTodaySessions).text = state.todaySessions.toString()
        findViewById<TextView>(R.id.tvTodayPickups).text = state.todayPickups.toString()

        findViewById<ProgressBar>(R.id.progressDailyTarget).progress = state.targetPercent
        val progressText = getString(
            R.string.home_target_progress, state.targetPercent, TimeFormat.duration(state.profile.dailyTargetMinutes * 60L)
        )
        val change = getString(R.string.home_target_change)
        findViewById<TextView>(R.id.tvTargetProgress).text = SpannableString("$progressText · $change").apply {
            setSpan(
                ForegroundColorSpan(ContextCompat.getColor(this@HomeActivity, R.color.accent_lavender)),
                length - change.length, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }

        findViewById<TextView>(R.id.tvStreakDays).text =
            if (state.streakDays == 1) "1 day" else "${state.streakDays} days"
        findViewById<TextView>(R.id.tvAvgRating).text =
            if (state.avgRating == 0) "—" else state.avgRating.toString()

        findViewById<TextView>(R.id.tvNextBlock).text = state.nextBlock?.let {
            "${it.title} · ${TimeFormat.time(it.startTime)} · ${it.durationMinutes} min"
        } ?: "Nothing planned · tap to add a block"
    }
}
