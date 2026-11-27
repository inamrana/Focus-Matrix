package com.focusmatrix.app.data.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Listens for connectivity changes with [ConnectivityManager.NetworkCallback].
 * [onReconnect] fires when the device goes from offline to online, which is when
 * offline sessions get uploaded automatically.
 */
class NetworkMonitor(
    context: Context,
    private val onReconnect: () -> Unit
) {
    private val cm = context.getSystemService(ConnectivityManager::class.java)

    private val _online = MutableStateFlow(currentlyOnline())
    val online: StateFlow<Boolean> = _online.asStateFlow()

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            update(caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))
        }

        override fun onLost(network: Network) = update(currentlyOnline())
    }

    fun start() {
        cm.registerDefaultNetworkCallback(callback)
    }

    private fun update(nowOnline: Boolean) {
        val wasOnline = _online.value
        _online.value = nowOnline
        if (nowOnline && !wasOnline) onReconnect()
    }

    private fun currentlyOnline(): Boolean {
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
