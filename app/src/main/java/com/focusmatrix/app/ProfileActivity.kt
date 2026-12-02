package com.focusmatrix.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import android.net.Uri
import android.os.Bundle
import android.text.format.DateUtils
import android.view.View
import android.widget.CompoundButton
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.focusmatrix.app.data.local.entity.UserProfileEntity
import com.focusmatrix.app.data.sync.SyncWorker
import com.focusmatrix.app.ui.PhotoPicker
import com.focusmatrix.app.ui.PhotoViews
import com.focusmatrix.app.util.ImageFiles
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

/** Screen 11: account, cloud sync status and preferences. */
class ProfileActivity : AppCompatActivity() {

    private val app get() = application as FocusMatrixApp
    private val repo get() = app.repository

    /** Latest sync worker state, shown in the sync status line. */
    private var syncState: WorkInfo.State? = null
    private var lastProfile = UserProfileEntity()
    private var lastPending = 0
    private var lastOnline = true

    private val avatarPicker = PhotoPicker(this) { uri -> setAvatar(uri) }

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) toast("Notifications are blocked, so this setting won't show anything until you allow them.")
        }

    /** Turning a notification switch on asks for POST_NOTIFICATIONS (Android 13+) if it isn't granted yet. */
    private fun askForNotifications(turningOn: Boolean) {
        if (turningOn && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            runOnUiThread { notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_profile)

        NavigationHelper.setupBottomNav(this, NavigationHelper.Tab.PROFILE)

        findViewById<TextView>(R.id.btnSyncNow).setOnClickListener { syncNow() }
        findViewById<TextView>(R.id.btnSignOut).setOnClickListener { confirmSignOut() }
        val changeAvatar = View.OnClickListener { chooseAvatar() }
        findViewById<View>(R.id.tvProfileInitials).setOnClickListener(changeAvatar)
        findViewById<View>(R.id.ivProfileAvatar).setOnClickListener(changeAvatar)
        findViewById<View>(R.id.btnChangeAvatar).setOnClickListener(changeAvatar)

        bindSwitch(R.id.switchAutoSync) { p, on -> p.copy(autoSync = on) }
        bindSwitch(R.id.switchBlockReminders) { p, on -> askForNotifications(on); p.copy(notifyBlockReminders = on) }
        bindSwitch(R.id.switchStreaks) { p, on -> askForNotifications(on); p.copy(notifyStreaks = on) }
        bindSwitch(R.id.switchSyncAlerts) { p, on -> askForNotifications(on); p.copy(notifySyncAlerts = on) }
        setupSensitivity()

        WorkManager.getInstance(this)
            .getWorkInfosForUniqueWorkLiveData(SyncWorker.UNIQUE_NAME)
            .observe(this) { infos ->
                val info = infos.firstOrNull()
                val previous = syncState
                syncState = info?.state
                if (previous == WorkInfo.State.RUNNING && info?.state == WorkInfo.State.FAILED) {
                    toast("Sync failed: ${info.outputData.getString(SyncWorker.KEY_ERROR) ?: "unknown error"}")
                }
                renderSync()
            }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(repo.observeProfile(), repo.observePendingSyncCount(), app.networkMonitor.online) { p, n, o ->
                    Triple(p, n, o)
                }.collect { (profile, pending, online) ->
                    lastProfile = profile
                    lastPending = pending
                    lastOnline = online
                    renderProfile(profile)
                    renderSync()
                }
            }
        }
    }

    private fun renderProfile(p: UserProfileEntity) {
        PhotoViews.bindAvatar(findViewById(R.id.ivProfileAvatar), findViewById(R.id.tvProfileInitials), p)
        renderAvatarStatus(p)
        findViewById<TextView>(R.id.tvProfileName).text = p.name
        findViewById<TextView>(R.id.tvProfileEmail).text = p.email.ifBlank { app.auth.currentUser?.email.orEmpty() }

        setChecked(R.id.switchAutoSync, p.autoSync)
        setChecked(R.id.switchBlockReminders, p.notifyBlockReminders)
        setChecked(R.id.switchStreaks, p.notifyStreaks)
        setChecked(R.id.switchSyncAlerts, p.notifySyncAlerts)
    }

    /** "Photo uploading…" until Cloudinary has the avatar, then "Photo synced". */
    private fun renderAvatarStatus(p: UserProfileEntity) {
        val row = findViewById<View>(R.id.llPhotoStatus)
        val text = findViewById<TextView>(R.id.tvPhotoStatus)
        when {
            p.avatarUrl != null -> { row.visibility = View.VISIBLE; text.text = "Photo synced" }
            p.avatarLocalPath != null -> {
                row.visibility = View.VISIBLE
                text.text = if (lastOnline) "Photo uploading…" else "Photo uploads when online"
            }
            else -> row.visibility = View.GONE
        }
    }

    private fun chooseAvatar() {
        val hasAvatar = lastProfile.avatarLocalPath != null || lastProfile.avatarUrl != null
        avatarPicker.show(
            "Profile picture",
            extra = if (hasAvatar) "Remove photo" to { removeAvatar() } else null
        )
    }

    private fun setAvatar(uri: Uri) {
        lifecycleScope.launch {
            try {
                val old = repo.getProfile().avatarLocalPath
                val file = ImageFiles.importPhoto(this@ProfileActivity, uri, prefix = "avatar")
                repo.setAvatar(file.absolutePath)
                ImageFiles.delete(old)
                app.requestSync(delaySeconds = 0, replace = true)
            } catch (e: Exception) {
                android.util.Log.w("ProfileActivity", "Avatar import failed", e)
                toast("Couldn't use that photo: ${e.message}")
            }
        }
    }

    private fun removeAvatar() {
        lifecycleScope.launch {
            val old = repo.getProfile().avatarLocalPath
            repo.setAvatar(null)
            ImageFiles.delete(old)
        }
    }

    private fun renderSync() {
        val last = lastProfile.lastSyncedAt?.let {
            "Last synced " + DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
        } ?: "Not synced yet"
        val status = when {
            syncState == WorkInfo.State.RUNNING -> "Syncing…"
            !lastOnline && lastPending > 0 -> "Offline · $lastPending waiting to upload"
            !lastOnline -> "Offline · $last"
            lastPending > 0 -> "$last · $lastPending pending"
            else -> last
        }
        findViewById<TextView>(R.id.tvSyncStatus).text = status
        findViewById<TextView>(R.id.btnSyncNow).apply {
            isEnabled = syncState != WorkInfo.State.RUNNING
            alpha = if (isEnabled) 1f else 0.5f
        }
    }

    private fun syncNow() {
        if (!lastOnline) {
            toast("You're offline. Sessions stay on this phone and upload when you reconnect.")
        }
        app.requestSync(delaySeconds = 0, replace = true, announce = true)
    }

    private fun confirmSignOut() {
        lifecycleScope.launch {
            if (app.sessionManager.state.value.isActive) {
                toast("End your focus session before signing out.")
                return@launch
            }
            val pending = app.accountManager.pendingCount()
            val warning = when {
                pending == 0 -> "Your sessions are saved in the cloud and will come back when you sign in again."
                lastOnline -> "$pending session(s) will be uploaded first."
                else -> "You're offline: $pending session(s) haven't been uploaded and will be lost from this phone."
            }
            AlertDialog.Builder(this@ProfileActivity)
                .setTitle("Sign out?")
                .setMessage(warning)
                .setPositiveButton("Sign out") { _, _ -> signOut() }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    private fun signOut() {
        lifecycleScope.launch {
            if (!app.accountManager.signOut()) {
                toast("End your focus session before signing out.")
                return@launch
            }
            startActivity(Intent(this@ProfileActivity, SignInActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            })
            finish()
        }
    }

    /** Persists a switch to the profile (which marks it for upload). Ignores programmatic changes. */
    private fun bindSwitch(id: Int, update: (UserProfileEntity, Boolean) -> UserProfileEntity) {
        findViewById<SwitchCompat>(id).setOnCheckedChangeListener { button: CompoundButton, on: Boolean ->
            if (!button.isPressed) return@setOnCheckedChangeListener
            lifecycleScope.launch { repo.saveProfile(update(repo.getProfile(), on)) }
        }
    }

    private fun setChecked(id: Int, value: Boolean) {
        val s = findViewById<SwitchCompat>(id)
        if (s.isChecked != value) s.isChecked = value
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

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    private companion object {
        const val MIN_SENSITIVITY = 0.5f
        const val STEP = 0.1f
    }
}
