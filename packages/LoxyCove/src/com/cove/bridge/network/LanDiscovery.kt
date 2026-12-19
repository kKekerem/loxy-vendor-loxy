package com.cove.bridge.network

import android.content.Context
import com.cove.bridge.data.DiscoveredPc
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.TimeUnit

object LanDiscovery {
    private const val DISCOVERY_PORT = 47832
    private const val SERVER_PORT = 47831

    private val probeClient = OkHttpClient.Builder()
        .connectTimeout(1200, TimeUnit.MILLISECONDS)
        .readTimeout(1500, TimeUnit.MILLISECONDS)
        .build()

    /**
     * Multi-channel AirDrop/Quick Share discovery:
     * 1. Bluetooth LE scan (finds PC's Wi-Fi / Personal Hotspot IPv4 directly over Bluetooth)
     * 2. Wi-Fi UDP broadcast scan
     * 3. Local USB adb-reverse fallback
     */
    suspend fun discoverPcs(context: Context? = null, timeoutMs: Long = 2200): List<DiscoveredPc> = coroutineScope {
        val bleDeferred = async(Dispatchers.IO) {
            if (context == null) emptyList()
            else BleDiscovery.scanForPcs(context, timeoutMs).mapNotNull { ep ->
                probeHost(ep.host, ep.port, isUsb = false, viaBluetooth = true)
            }
        }
        val lanDeferred = async(Dispatchers.IO) { scanUdpLan(timeoutMs) }
        val usbDeferred = async(Dispatchers.IO) { probeHost("127.0.0.1", SERVER_PORT, isUsb = true) }

        val results = linkedMapOf<String, DiscoveredPc>()
        bleDeferred.await().forEach { results["${it.host}:${it.port}"] = it }
        lanDeferred.await().forEach { results.putIfAbsent("${it.host}:${it.port}", it) }
        usbDeferred.await()?.let { results.putIfAbsent("${it.host}:${it.port}", it) }
        results.values.toList()
    }

    suspend fun probeHost(
        host: String,
        port: Int = SERVER_PORT,
        isUsb: Boolean = host == "127.0.0.1",
        viaBluetooth: Boolean = false
    ): DiscoveredPc? = withContext(Dispatchers.IO) {
        if (host.isBlank()) return@withContext null
        try {
            val req = Request.Builder().url("http://$host:$port/api/info").get().build()
            probeClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val body = resp.body?.string() ?: return@withContext null
                val json = JSONObject(body)
                if (json.optString("service") != "cove-bridge") return@withContext null
                DiscoveredPc(
                    pcDeviceId = json.optString("pcDeviceId", host),
                    pcName = json.optString("pcName", "PC"),
                    host = host,
                    port = json.optInt("port", port),
                    isUsb = isUsb,
                    viaBluetooth = viaBluetooth
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun scanUdpLan(timeoutMs: Long): List<DiscoveredPc> {
        val found = linkedMapOf<String, DiscoveredPc>()
        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket(null).apply {
                reuseAddress = true
                broadcast = true
                bind(InetSocketAddress(0))
                soTimeout = 450
            }

            val probeBytes = "cove-discover".toByteArray(Charsets.UTF_8)
            val bcastAddr = InetAddress.getByName("255.255.255.255")
            socket.send(DatagramPacket(probeBytes, probeBytes.size, bcastAddr, DISCOVERY_PORT))

            val deadline = System.currentTimeMillis() + timeoutMs
            val buf = ByteArray(2048)
            while (System.currentTimeMillis() < deadline) {
                try {
                    val pkt = DatagramPacket(buf, buf.size)
                    socket.receive(pkt)
                    val text = String(pkt.data, 0, pkt.length, Charsets.UTF_8)
                    val json = JSONObject(text)
                    if (json.optString("service") != "cove-bridge") continue
                    val ip = json.optString("ip").ifBlank { pkt.address.hostAddress.orEmpty() }
                    val port = json.optInt("port", SERVER_PORT)
                    if (ip.isNotBlank() && !ip.startsWith("169.254.")) {
                        found["$ip:$port"] = DiscoveredPc(
                            pcDeviceId = json.optString("pcDeviceId", ip),
                            pcName = json.optString("pcName", "PC"),
                            host = ip,
                            port = port,
                            isUsb = false
                        )
                    }
                } catch (_: Exception) {
                }
            }
        } catch (_: Exception) {
        } finally {
            socket?.close()
        }
        return found.values.toList()
    }
}
