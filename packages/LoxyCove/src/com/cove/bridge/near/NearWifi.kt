package com.cove.bridge.near

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WifiManager
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.os.Looper
import android.util.Log
import java.io.Closeable
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** Wi-Fi: the network both phones are in already, or one that the receiving phone opens for the two of them. */
@SuppressLint("MissingPermission")
internal class NearWifi(private val context: Context) : Closeable {
    private val wifi = context.getSystemService(WifiManager::class.java)
    private val p2p: WifiP2pManager? = context.getSystemService(WifiP2pManager::class.java)
    private var channel: WifiP2pManager.Channel? = null
    private var mine = false
    private var turnedOn = false

    /** The addresses at which another phone may find this one. */
    fun addresses(): List<String> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && !it.isPointToPoint && LOCAL.any(it.name::startsWith) }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .filter { it.isSiteLocalAddress }
            .mapNotNull { it.hostAddress }
    }.getOrDefault(emptyList())

    /** Only to addresses of local networks, as the other phone names them: it must not send this one around the internet. */
    fun socket(host: String, port: Int, timeoutMs: Int): NearPipe? {
        if (port !in 1024..65535 || !NUMBERS.matches(host)) return null
        val to = InetAddress.getByName(host)
        if (!to.isSiteLocalAddress) return null
        val s = Socket()
        return try {
            s.connect(InetSocketAddress(to, port), timeoutMs)
            pipe(s)
        } catch (e: IOException) {
            runCatching { s.close() }
            null
        }
    }

    /** Opens a network for one transfer, with a name and a password that are used once. */
    @Synchronized
    fun open(): NearDirect? {
        if (closed) return null
        val m = p2p ?: return null
        val c = ready() ?: return null
        val network = "DIRECT-" + word(2) + "-Cove-" + word(4)
        val password = word(16)
        val config = config(network, password)
        if (!done { m.createGroup(c, config, it) }) return null
        mine = true
        return if (formed(12_000)?.isGroupOwner == true) NearDirect(network, password) else null
    }

    /** Goes into the other phone's network; its address in there, or null. */
    @Synchronized
    fun join(direct: NearDirect): String? {
        if (closed) return null
        val m = p2p ?: return null
        val c = ready() ?: return null
        formed(0)?.let { if (mine) return it.groupOwnerAddress?.hostAddress }
        val config = runCatching { config(direct.network, direct.password) }.getOrNull() ?: return null
        if (!done { m.connect(c, config, it) }) return null
        mine = true
        return formed(20_000)?.takeIf { !it.isGroupOwner }?.groupOwnerAddress?.hostAddress
    }

    private var closed = false

    /** Waits for a network that is being opened, and takes it down. */
    @Synchronized
    override fun close() {
        closed = true
        val c = channel
        if (c != null) {
            if (mine) done { p2p?.removeGroup(c, it) ?: it.onFailure(0) }
            c.close()
            channel = null
            mine = false
        }
        if (turnedOn) {
            turnedOn = false
            @Suppress("DEPRECATION")
            runCatching { wifi.setWifiEnabled(false) }
        }
    }

    private fun config(network: String, password: String): WifiP2pConfig =
        WifiP2pConfig.Builder()
            .setNetworkName(network)
            .setPassphrase(password)
            .enablePersistentMode(false)
            .setGroupOperatingBand(WifiP2pConfig.GROUP_OWNER_BAND_AUTO)
            .build()

    /** Wi-Fi that is off is turned on for the transfer, and off again after it. */
    private fun ready(): WifiP2pManager.Channel? {
        channel?.let { return it }
        if (!wifi.isWifiEnabled) {
            @Suppress("DEPRECATION")
            if (runCatching { wifi.setWifiEnabled(true) }.getOrDefault(false) != true) return null
            turnedOn = true
            waitFor(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION, 8_000) {
                if (it.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, 0) == WifiP2pManager.WIFI_P2P_STATE_ENABLED) true else null
            } ?: return null
        }
        return p2p?.initialize(context, Looper.getMainLooper(), null).also { channel = it }
    }

    private fun formed(ms: Long): WifiP2pInfo? {
        val now = AtomicReference<WifiP2pInfo>()
        val asked = CountDownLatch(1)
        p2p?.requestConnectionInfo(channel ?: return null) {
            now.set(it)
            asked.countDown()
        }
        asked.await(1500, TimeUnit.MILLISECONDS)
        now.get()?.takeIf { it.groupFormed && it.groupOwnerAddress != null }?.let { return it }
        if (ms <= 0) return null
        return waitFor(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION, ms) { i ->
            i.getParcelableExtra(WifiP2pManager.EXTRA_WIFI_P2P_INFO, WifiP2pInfo::class.java)
                ?.takeIf { it.groupFormed && it.groupOwnerAddress != null }
        }
    }

    private fun <T : Any> waitFor(action: String, ms: Long, read: (Intent) -> T?): T? {
        val found = AtomicReference<T>()
        val latch = CountDownLatch(1)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                read(i)?.let {
                    found.set(it)
                    latch.countDown()
                }
            }
        }
        context.registerReceiver(receiver, IntentFilter(action), Context.RECEIVER_EXPORTED)
        try {
            latch.await(ms, TimeUnit.MILLISECONDS)
        } finally {
            context.unregisterReceiver(receiver)
        }
        return found.get()
    }

    private fun done(call: (WifiP2pManager.ActionListener) -> Unit): Boolean {
        val latch = CountDownLatch(1)
        var ok = false
        val listener = object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                ok = true
                latch.countDown()
            }

            override fun onFailure(reason: Int) {
                Log.w(TAG, "p2p: $reason")
                latch.countDown()
            }
        }
        return try {
            call(listener)
            latch.await(8, TimeUnit.SECONDS) && ok
        } catch (e: RuntimeException) {
            Log.w(TAG, "p2p", e)
            false
        }
    }

    companion object {
        private const val TAG = "CoveNearWifi"
        private val LOCAL = listOf("wlan", "ap", "swlan", "softap", "p2p", "eth")
        private val NUMBERS = Regex("[0-9]{1,3}(\\.[0-9]{1,3}){3}")
        private const val LETTERS = "abcdefghjkmnpqrstuvwxyzABCDEFGHJKMNPQRSTUVWXYZ23456789"

        private fun word(n: Int): String {
            val random = java.security.SecureRandom()
            return buildString { repeat(n) { append(LETTERS[random.nextInt(LETTERS.length)]) } }
        }

        fun pipe(s: Socket): NearPipe {
            s.tcpNoDelay = true
            s.soTimeout = 0
            return NearPipe(s.getInputStream(), s.getOutputStream()) { s.close() }
        }
    }
}
