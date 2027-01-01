package com.cove.bridge.network

import android.content.Context
import com.cove.bridge.data.DiscoveredPc
import com.cove.bridge.near.NearName
import com.cove.bridge.pc.PcCall
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.DataInputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

object LanDiscovery {
    private const val DISCOVERY_PORT = 47832
    private const val SERVER_PORT = 47831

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
            Socket().use { s ->
                s.connect(InetSocketAddress(host, port), 1200)
                s.soTimeout = 1500
                s.getOutputStream().write(PcCall.ASK)
                val input = DataInputStream(s.getInputStream())
                val size = input.readInt()
                if (size !in 2..4096) return@withContext null
                read(JSONObject(String(ByteArray(size).also(input::readFully))), host, port, isUsb, viaBluetooth)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun read(json: JSONObject, host: String, port: Int, isUsb: Boolean, viaBluetooth: Boolean): DiscoveredPc? {
        if (json.optString("service") != "cove-bridge") return null
        return DiscoveredPc(
            pcDeviceId = json.optString("pcDeviceId", host),
            pcName = NearName.safe(json.optString("pcName", "PC")).take(40),
            host = host,
            port = json.optInt("port", port).takeIf { it in 1..65535 } ?: port,
            isUsb = isUsb,
            viaBluetooth = viaBluetooth,
            old = json.optInt("link", 1) < 2
        )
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
                        read(json, ip, port, isUsb = false, viaBluetooth = false)?.let { found["$ip:$port"] = it }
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
