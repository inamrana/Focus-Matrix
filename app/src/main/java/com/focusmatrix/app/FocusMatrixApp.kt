package com.focusmatrix.app

import android.app.Application
import com.focusmatrix.app.data.AccountManager
import com.focusmatrix.app.data.local.FocusDatabase
import com.focusmatrix.app.data.remote.AuthRepository
import com.focusmatrix.app.data.repository.FocusRepository
import com.focusmatrix.app.data.sync.NetworkMonitor
import com.focusmatrix.app.data.sync.SyncRepository
import com.focusmatrix.app.data.sync.SyncWorker
import com.focusmatrix.app.session.FocusSessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class FocusMatrixApp : Application() {

    /** App-wide scope for work that must outlive a single screen. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: FocusDatabase by lazy { FocusDatabase.get(this) }
    val repository: FocusRepository by lazy { FocusRepository(database) }
    val sessionManager: FocusSessionManager by lazy { FocusSessionManager(repository, appScope) }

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

        // Every local write that needs uploading schedules a (debounced) background sync.
        repository.onLocalChange = { if (autoSync) requestSync() }

        // Offline -> online: upload whatever was recorded while offline.
        networkMonitor = NetworkMonitor(this) { if (autoSync) requestSync(delaySeconds = 0) }
        networkMonitor.start()

        appScope.launch {
            repository.ensureProfile()
            launch { repository.observeProfile().collect { autoSync = it.autoSync } }
            if (auth.isSignedIn && autoSync) requestSync()
        }
    }

    /** Queues a background sync if someone is signed in (WorkManager waits for a network). */
    fun requestSync(delaySeconds: Long = 5, replace: Boolean = false) {
        if (auth.isSignedIn) SyncWorker.enqueue(this, delaySeconds, replace)
    }
}
