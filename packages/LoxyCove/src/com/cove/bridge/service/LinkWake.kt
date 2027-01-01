package com.cove.bridge.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.os.PowerManager
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull

/**
 * When it is worth looking for the computer. Cove runs for as long as the phone does, so it does not search in circles: the
 * screen coming on, a network, a cable or an open page wake the search, and with nobody there the pauses grow.
 */
internal class LinkWake(private val context: Context, private val onScreen: (Boolean) -> Unit) {
    private val power = context.getSystemService(PowerManager::class.java)
    private val net = context.getSystemService(ConnectivityManager::class.java)
    private val bell = Channel<Unit>(Channel.CONFLATED)
    @Volatile
    private var misses = 0
    /** Cove's page is on the screen. */
    @Volatile
    var page = false
        set(v) {
            field = v
            if (v) ring()
        }

    val screenOn: Boolean get() = power.isInteractive

    private val events = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_SCREEN_OFF -> return onScreen(false)
                Intent.ACTION_SCREEN_ON -> onScreen(true)
            }
            ring()
        }
    }
    private val networks = object : ConnectivityManager.NetworkCallback() {
        private var last: String? = null
        override fun onLinkPropertiesChanged(network: Network, link: LinkProperties) {
            // told of every router message; only a new address is news
            val now = "$network ${link.linkAddresses.map { it.address.hostAddress }.sortedBy { it }}"
            if (now != last) ring()
            last = now
        }
    }

    fun start() {
        context.registerReceiver(events, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_POWER_CONNECTED)
        }, Context.RECEIVER_EXPORTED)
        runCatching { net.registerDefaultNetworkCallback(networks) }
    }

    fun stop() {
        runCatching { context.unregisterReceiver(events) }
        runCatching { net.unregisterNetworkCallback(networks) }
    }

    /** Search now, and often again for a while. */
    fun ring() {
        misses = 0
        bell.trySend(Unit)
    }

    /** After a search that found nobody. */
    suspend fun rest() {
        val s = when {
            page -> 4
            // in the pocket only an event wakes it
            !screenOn -> 0
            else -> PAUSES.getOrElse(misses) { PAUSES.last() }
        }
        misses++
        if (s == 0) bell.receive() else withTimeoutOrNull(s * 1000L) { bell.receive() }
    }

    suspend fun sleep() = bell.receive()

    private companion object {
        val PAUSES = intArrayOf(4, 4, 8, 15, 30, 60, 120, 300)
    }
}
