package com.cove.bridge.network

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap

data class BleDiscoveredEndpoint(
    val host: String,
    val port: Int,
    val idHint: String,
    val rssi: Int
)

/**
 * AirDrop/Quick Share-style Bluetooth LE discovery:
 * Scans for PC's BLE Manufacturer Data (0xC0FE) containing PC's Wi-Fi / Hotspot IPv4 & Port,
 * and advertises Android presence over BLE while actual file transfer runs at full Wi-Fi speed.
 */
object BleDiscovery {
    const val COVE_COMPANY_ID = 0xC0FE
    private var advertising = false
    private var advertiseCallback: AdvertiseCallback? = null

    fun hasBlePermissions(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun scanForPcs(context: Context, durationMs: Long = 2200): List<BleDiscoveredEndpoint> {
        if (!hasBlePermissions(context)) return emptyList()
        val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager ?: return emptyList()
        val adapter = bm.adapter ?: return emptyList()
        if (!adapter.isEnabled) return emptyList()
        val scanner = adapter.bluetoothLeScanner ?: return emptyList()

        val found = ConcurrentHashMap<String, BleDiscoveredEndpoint>()
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult?) {
                val data = result?.scanRecord?.getManufacturerSpecificData(COVE_COMPANY_ID) ?: return
                // Format: "CV"(2) + ver(1) + role=1(PC) + ipv4(4) + port(2) + idHint(5)
                if (data.size < 10) return
                if (data[0] != 'C'.code.toByte() || data[1] != 'V'.code.toByte() || data[3] != 1.toByte()) return
                val ipBytes = data.copyOfRange(4, 8)
                val ip = runCatching { InetAddress.getByAddress(ipBytes).hostAddress }.getOrNull() ?: return
                val port = ((data[8].toInt() and 0xFF) shl 8) or (data[9].toInt() and 0xFF)
                val hint = if (data.size >= 15) String(data, 10, 5, Charsets.US_ASCII).trim() else ""
                if (ip != "0.0.0.0" && port in 1..65535) {
                    found["$ip:$port"] = BleDiscoveredEndpoint(ip, port, hint, result.rssi)
                }
            }
        }

        return try {
            val filter = ScanFilter.Builder()
                .setManufacturerData(COVE_COMPANY_ID, byteArrayOf('C'.code.toByte(), 'V'.code.toByte()))
                .build()
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build()
            scanner.startScan(listOf(filter), settings, cb)
            delay(durationMs)
            runCatching { scanner.stopScan(cb) }
            found.values.sortedByDescending { it.rssi }
        } catch (_: Exception) {
            runCatching { scanner.stopScan(cb) }
            emptyList()
        }
    }

    @SuppressLint("MissingPermission")
    fun startAdvertisingPhone(context: Context, deviceId: String) {
        if (advertising) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_ADVERTISE) != PackageManager.PERMISSION_GRANTED
        ) return

        val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager ?: return
        val adapter = bm.adapter ?: return
        if (!adapter.isEnabled) return
        val advertiser = adapter.bluetoothLeAdvertiser ?: return

        val hint = deviceId.padEnd(5, '0').take(5).toByteArray(Charsets.US_ASCII)
        val payload = byteArrayOf('C'.code.toByte(), 'V'.code.toByte(), 1, 2) + hint // role=2 (Phone)

        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_POWER)
            .setConnectable(false)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
            .build()
        val data = AdvertiseData.Builder()
            .addManufacturerData(COVE_COMPANY_ID, payload)
            .setIncludeDeviceName(false)
            .build()

        val cb = object : AdvertiseCallback() {
            override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) { advertising = true }
            override fun onStartFailure(errorCode: Int) { advertising = false }
        }
        advertiseCallback = cb
        runCatching { advertiser.startAdvertising(settings, data, cb) }
    }

    @SuppressLint("MissingPermission")
    fun stopAdvertising(context: Context) {
        if (!advertising) return
        val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager ?: return
        advertiseCallback?.let { runCatching { bm.adapter?.bluetoothLeAdvertiser?.stopAdvertising(it) } }
        advertising = false
    }
}
