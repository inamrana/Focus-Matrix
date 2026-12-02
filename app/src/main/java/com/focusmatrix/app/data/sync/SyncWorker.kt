package com.focusmatrix.app.data.sync

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.focusmatrix.app.FocusMatrixApp
import com.focusmatrix.app.notify.Notifications
import java.util.concurrent.TimeUnit

/**
 * Background upload of pending sessions / blocks / profile changes.
 * Runs only when there is a network connection (WorkManager constraint) and retries with backoff.
 */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as FocusMatrixApp
        val uid = app.auth.currentUser?.uid ?: return Result.success() // signed out: nothing to sync
        return try {
            val r = app.syncRepository.sync(uid)
            Notifications.cancelSyncFailed(app)
            // Tell the user when a sync they're waiting for (back online, a retry after a failure,
            // or "Sync now") actually uploaded something. Routine background syncs stay silent.
            val announce = inputData.getBoolean(KEY_ANNOUNCE, false) || runAttemptCount > 0
            if (announce && r.uploaded + r.imagesUploaded > 0 && app.repository.getProfile().notifySyncAlerts) {
                Notifications.showSyncDone(app, r.uploaded, r.imagesUploaded)
            }
            Result.success(workDataOf(KEY_UPLOADED to r.uploaded, KEY_DOWNLOADED to r.downloaded))
        } catch (e: Exception) {
            Log.w(TAG, "Sync failed (attempt ${runAttemptCount + 1})", e)
            if (runAttemptCount < MAX_RETRIES) {
                Result.retry()
            } else {
                // Out of retries: tell the user (if they want sync alerts) that data is only on this phone.
                if (app.repository.getProfile().notifySyncAlerts) Notifications.showSyncFailed(app, e.message)
                Result.failure(workDataOf(KEY_ERROR to (e.message ?: "Sync failed")))
            }
        }
    }

    companion object {
        private const val TAG = "SyncWorker"
        const val UNIQUE_NAME = "focusmatrix-sync"
        const val KEY_UPLOADED = "uploaded"
        const val KEY_DOWNLOADED = "downloaded"
        const val KEY_ERROR = "error"
        private const val KEY_ANNOUNCE = "announce"
        private const val MAX_RETRIES = 5

        /**
         * Queues a sync. [delaySeconds] lets bursts of local edits collapse into one upload;
         * a manual "Sync now" passes 0 and replaces any queued request.
         */
        fun enqueue(context: Context, delaySeconds: Long = 5, replace: Boolean = false, announce: Boolean = false) {
            val request = OneTimeWorkRequestBuilder<SyncWorker>()
                .setInputData(workDataOf(KEY_ANNOUNCE to announce))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_NAME,
                if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                request
            )
        }

        fun cancel(context: Context) = WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_NAME)
    }
}
