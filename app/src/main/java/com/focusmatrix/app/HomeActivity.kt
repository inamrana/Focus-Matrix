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
import com.focusmatrix.app.util.TimeFormat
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
        findViewById<TextView>(R.id.btnHomeProfileAvatar).setOnClickListener {
            startActivity(Intent(this, ProfileActivity::class.java))
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { render(it) }
            }
        }
    }

    private fun render(state: HomeUiState) {
        val now = System.currentTimeMillis()
        findViewById<TextView>(R.id.tvHomeDate).text = TimeFormat.fullDay(now)
        findViewById<TextView>(R.id.tvHomeGreeting).text = TimeFormat.greeting(now)
        findViewById<TextView>(R.id.btnHomeProfileAvatar).text = state.profile.initials

        // Sync pill: green "Synced" or amber "N pending"
        val syncText = findViewById<TextView>(R.id.tvHomeSyncStatus)
        val syncIcon = findViewById<ImageView>(R.id.ivHomeSyncIcon)
        val colorRes = if (state.pendingSync == 0) R.color.accent_green else R.color.accent_amber
        val color = ContextCompat.getColor(this, colorRes)
        syncText.text = if (state.pendingSync == 0) "Synced" else "${state.pendingSync} pending"
        syncText.setTextColor(color)
        syncIcon.setImageResource(if (state.pendingSync == 0) R.drawable.ic_check else R.drawable.ic_sync)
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
