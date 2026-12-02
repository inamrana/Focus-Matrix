package com.focusmatrix.app

import android.app.Application
import com.focusmatrix.app.data.AccountManager
import com.focusmatrix.app.data.local.FocusDatabase
import com.focusmatrix.app.data.remote.AuthRepository
import com.focusmatrix.app.data.repository.FocusRepository
import com.focusmatrix.app.data.sync.NetworkMonitor
import com.focusmatrix.app.data.sync.SyncRepository
import com.focusmatrix.app.data.sync.SyncWorker
import com.focusmatrix.app.notify.Achievements
import com.focusmatrix.app.notify.Notifications
import com.focusmatrix.app.notify.ReminderScheduler
import com.focusmatrix.app.session.FocusSessionManager
import com.focusmatrix.app.session.PrefsCheckpointStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

class FocusMatrixApp : Application() {

    /** App-wide scope for work that must outlive a single screen. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: FocusDatabase by lazy { FocusDatabase.get(this) }
    val repository: FocusRepository by lazy { FocusRepository(database) }
    val sessionManager: FocusSessionManager by lazy {
        FocusSessionManager(repository, appScope, PrefsCheckpointStore(this))
    }

    /**
     * Brings back a session interrupted by process death (as PAUSED). Session screens await this
     * before deciding that nothing is running.
     */
    lateinit var sessionRestore: Deferred<Boolean>
        private set

    val auth: AuthRepository by lazy { AuthRepository() }
    val syncRepository: SyncRepository by lazy { SyncRepository(database) }
    val accountManager: AccountManager by lazy { AccountManager(this) }
    lateinit var networkMonitor: NetworkMonitor
        private set

    /** Mirrors the profile's "Auto-sync on reconnect" switch so callbacks can read it without a query. */
    @Volatile
    private var autoSync = true

    override fun onCreate() {
        super.onCreate()

        sessionRestore = appScope.async {
            runCatching { sessionManager.restoreInterrupted() }.getOrDefault(false)
        }

        // Daily target / streak notifications after each finished session.
        sessionManager.onFinished = { id -> appScope.launch { runCatching { Achievements.onSessionFinished(this@FocusMatrixApp, id) } } }

        // Every local write that needs uploading schedules a (debounced) background sync.
        repository.onLocalChange = { if (autoSync) requestSync() }

        // Offline -> online: upload whatever was recorded while offline.
        networkMonitor = NetworkMonitor(this) { if (autoSync) requestSync(delaySeconds = 0, announce = true) }
        networkMonitor.start()

        Notifications.createChannels(this)

        appScope.launch {
            repository.ensureProfile()
            launch { repository.observeProfile().collect { autoSync = it.autoSync } }
            launch { keepRemindersScheduled() }
            if (auth.isSignedIn && autoSync) requestSync()
        }
    }

    /**
     * Any change to planned blocks (added, edited, deleted, synced down from the cloud, wiped on
     * sign-out) or to the notification switches re-runs the alarm scheduler.
     */
    private suspend fun keepRemindersScheduled() {
        combine(repository.observeBlocksWithReminders(), repository.observeProfile()) { blocks, profile ->
            Triple(blocks, profile.notifyBlockReminders, profile.notifyStreaks)
        }.distinctUntilChanged().collect { (blocks, remindBlocks, remindStreaks) ->
            val signedIn = auth.isSignedIn
            ReminderScheduler.reconcile(this, blocks, signedIn && remindBlocks)
            ReminderScheduler.scheduleStreakCheck(this, signedIn && remindStreaks)
        }
    }

    /** Queues a background sync if someone is signed in (WorkManager waits for a network). */
    fun requestSync(delaySeconds: Long = 5, replace: Boolean = false, announce: Boolean = false) {
        if (auth.isSignedIn) SyncWorker.enqueue(this, delaySeconds, replace, announce)
    }
}
