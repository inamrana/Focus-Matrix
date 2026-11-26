package com.focusmatrix.app

import android.content.Intent
import android.os.Bundle
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

class ProfileActivity : AppCompatActivity() {

    private val repo get() = (application as FocusMatrixApp).repository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_profile)

        NavigationHelper.setupBottomNav(this, NavigationHelper.Tab.PROFILE)

        findViewById<TextView>(R.id.btnSyncNow).setOnClickListener {
            Toast.makeText(this, "Syncing sessions with cloud...", Toast.LENGTH_SHORT).show()
        }

        findViewById<TextView>(R.id.btnSignOut).setOnClickListener {
            val intent = Intent(this, SignInActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            startActivity(intent)
            finish()
        }

        setupSensitivity()
    }

    /** Pickup sensitivity: the motion threshold (m/s²) the flip detector uses, 0.5–3.0 in 0.1 steps. */
    private fun setupSensitivity() {
        val seek = findViewById<SeekBar>(R.id.seekSensitivity)
        val label = findViewById<TextView>(R.id.tvSensitivityValue)
        fun toValue(progress: Int) = MIN_SENSITIVITY + progress * STEP
        fun show(v: Float) {
            label.text = String.format(Locale.US, "%.1f m/s²", v)
        }

        lifecycleScope.launch {
            val v = repo.getProfile().pickupSensitivity
            seek.progress = ((v - MIN_SENSITIVITY) / STEP).roundToInt()
            show(v)
        }

        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) = show(toValue(progress))
            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) {
                val v = toValue(bar.progress)
                lifecycleScope.launch { repo.saveProfile(repo.getProfile().copy(pickupSensitivity = v)) }
            }
        })
    }

    private companion object {
        const val MIN_SENSITIVITY = 0.5f
        const val STEP = 0.1f
    }
}
