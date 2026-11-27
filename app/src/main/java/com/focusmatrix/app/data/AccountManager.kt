package com.focusmatrix.app.data

import android.util.Log
import com.focusmatrix.app.FocusMatrixApp
import com.focusmatrix.app.data.local.entity.SyncStatus
import com.focusmatrix.app.data.sync.SyncWorker
import com.focusmatrix.app.util.ImageFiles
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** What happens around sign-in / sign-out: binding local data to the account and syncing it. */
class AccountManager(private val app: FocusMatrixApp) {

    private val repo get() = app.repository

    data class SignInResult(val restored: Int, val offline: Boolean, val accountIsEmpty: Boolean)

    /**
     * Called right after Firebase sign-in / sign-up succeeds.
     * - A different account than last time: local data belongs to someone else, so it's cleared.
     * - Then the cloud copy is downloaded (restore), and pending local work is queued for upload.
     */
    suspend fun onSignedIn(user: FirebaseUser, isNewAccount: Boolean): SignInResult {
        val previous = repo.getProfile()
        if (previous.uid != null && previous.uid != user.uid) wipeLocal()

        val local = repo.getProfile()
        repo.saveProfileLocal(
            local.copy(
                uid = user.uid,
                email = user.email ?: local.email,
                name = user.displayName?.takeIf { it.isNotBlank() } ?: local.name,
                // A brand-new account has no cloud profile yet, so upload the local one.
                syncStatus = if (isNewAccount) SyncStatus.PENDING else local.syncStatus
            )
        )

        var restored = 0
        var offline = false
        if (!isNewAccount) {
            try {
                restored = withTimeoutOrNull(RESTORE_TIMEOUT_MS) { app.syncRepository.pull(user.uid) } ?: 0
            } catch (e: Exception) {
                Log.w(TAG, "Restore skipped (offline?)", e)
                offline = true
            }
        }
        app.requestSync(delaySeconds = 0, replace = true)
        return SignInResult(restored, offline, repo.sessionCount() == 0)
    }

    /** Number of finished sessions that haven't reached the cloud yet. */
    suspend fun pendingCount(): Int = repo.observePendingSyncCount().first()

    /**
     * Tries a last upload (when online), then signs out and wipes this phone's copy so the next
     * person to sign in doesn't see it. Returns false if a focus session is still running.
     */
    suspend fun signOut(): Boolean {
        if (app.sessionManager.state.value.isActive) return false
        app.auth.currentUser?.uid?.let { uid ->
            if (app.networkMonitor.online.value) {
                runCatching {
                    withTimeoutOrNull(FINAL_PUSH_TIMEOUT_MS) {
                        app.syncRepository.uploadImages(uid)
                        app.syncRepository.push(uid)
                    }
                }
            }
        }
        SyncWorker.cancel(app)
        app.auth.signOut()
        wipeLocal()
        return true
    }

    /** Database rows plus the private photo copies (avatar, note photos) of the previous account. */
    private suspend fun wipeLocal() {
        repo.clearAllLocalData()
        ImageFiles.deleteAll(app)
    }

    private companion object {
        const val TAG = "AccountManager"
        const val RESTORE_TIMEOUT_MS = 15_000L
        const val FINAL_PUSH_TIMEOUT_MS = 20_000L
    }
}
