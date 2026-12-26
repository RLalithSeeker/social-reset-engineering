package com.socialreset.app.ui.keeper

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import com.socialreset.app.core.logging.Log
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/** Whether the phone has a network. Needs ACCESS_NETWORK_STATE; without it the answer is always yes. */
internal fun online(context: Context): Flow<Boolean> = callbackFlow {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { trySend(true) }
        override fun onLost(network: Network) { trySend(false) }
    }
    val registered = try {
        // The callback says nothing when there is no network to begin with.
        trySend(manager.activeNetwork != null)
        manager.registerDefaultNetworkCallback(callback)
        true
    } catch (e: SecurityException) {
        Log.w("Network state is not available", e)
        trySend(true)
        false
    }
    awaitClose { if (registered) manager.unregisterNetworkCallback(callback) }
}.distinctUntilChanged()
