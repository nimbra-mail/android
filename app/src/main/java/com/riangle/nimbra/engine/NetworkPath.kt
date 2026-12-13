package com.riangle.nimbra.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf

/**
 * Whether the device has a usable network, from the system's own monitor (iOS:
 * `NetworkPath.swift`, `NWPathMonitor`): the app's is [live], over [ConnectivityManager]; tests
 * and previews have [Always].
 *
 * iOS also wakes the radio toward the account's server before trying again (`wake`): its
 * engine's plain sockets do not. Android's sockets bring the network up themselves, so there is
 * nothing to wake here.
 */
interface NetworkPath {
    /** Whether the device has a usable network, each time it changes (the first at once), until collecting ends. */
    fun updates(): Flow<Boolean>

    /** Returns once the device has a usable network: at once when it has one, else when it comes back. */
    suspend fun available() {
        updates().first { it }
    }

    /** Always a network: tests and previews, which never wait for one. */
    object Always : NetworkPath {
        override fun updates(): Flow<Boolean> = flowOf(true)
        override suspend fun available() = Unit
    }

    companion object {
        /** The system's, through the default network's callback. */
        fun live(context: Context): NetworkPath = SystemNetworkPath(context.applicationContext)
    }
}

/**
 * The default network as [ConnectivityManager] reports it: usable while it has the internet
 * capability (as iOS's path is `.satisfied`), whether or not the system has validated it yet.
 */
private class SystemNetworkPath(private val context: Context) : NetworkPath {
    override fun updates(): Flow<Boolean> = callbackFlow {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                trySend(capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))
            }

            override fun onLost(network: Network) {
                trySend(false)
            }

            override fun onUnavailable() {
                trySend(false)
            }
        }
        // The first at once: the callback only says when there is a network.
        val now = manager.activeNetwork?.let(manager::getNetworkCapabilities)
        trySend(now?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true)
        manager.registerDefaultNetworkCallback(callback)
        awaitClose { manager.unregisterNetworkCallback(callback) }
    }.distinctUntilChanged()
}
