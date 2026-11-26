package com.focusmatrix.app

import android.app.Application
import com.focusmatrix.app.data.SampleDataSeeder
import com.focusmatrix.app.data.local.FocusDatabase
import com.focusmatrix.app.data.repository.FocusRepository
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

    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            repository.ensureProfile()
            if (BuildConfig.DEBUG) {
                SampleDataSeeder.seedIfEmpty(repository)
            }
        }
    }
}
