package com.focusmatrix.app

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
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

        findViewById<View>(R.id.cardFlipToFocus).setOnClickListener {
            startActivity(Intent(this, NewSessionActivity::class.java))
        }
        findViewById<View>(R.id.cardUpcomingSchedule).setOnClickListener {
            startActivity(Intent(this, PlannerActivity::class.java))
        }
        val openProfile = View.OnClickListener { startActivity(Intent(this, ProfileActivity::class.java)) }
        findViewById<TextView>(R.id.btnHomeProfileAvatar).setOnClickListener(openProfile)
        findViewById<ImageView>(R.id.ivHomeAvatar).setOnClickListener(openProfile)

        val online = (application as FocusMatrixApp).networkMonitor.online
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(viewModel.state, online) { s, o -> s to o }.collect { (s, o) -> render(s, o) }
            }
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
        findViewById<TextView>(R.id.tvTargetProgress).text =
            "${state.targetPercent}% of your ${TimeFormat.duration(state.profile.dailyTargetMinutes * 60L)} daily target"

        findViewById<TextView>(R.id.tvStreakDays).text =
            if (state.streakDays == 1) "1 day" else "${state.streakDays} days"
        findViewById<TextView>(R.id.tvAvgRating).text =
            if (state.avgRating == 0) "—" else state.avgRating.toString()

        findViewById<TextView>(R.id.tvNextBlock).text = state.nextBlock?.let {
            "${it.title} · ${TimeFormat.time(it.startTime)} · ${it.durationMinutes} min"
        } ?: "Nothing planned · tap to add a block"
    }
}
