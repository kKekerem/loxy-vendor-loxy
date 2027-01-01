package com.cove.bridge.near

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import android.util.Log
import java.io.Closeable
import java.io.IOException

/** Bluetooth: being seen, seeing, and the channel on which two phones talk before the files flow over Wi-Fi. */
@SuppressLint("MissingPermission")
internal class NearAir(context: Context) {
    private val adapter: BluetoothAdapter? = context.getSystemService(BluetoothManager::class.java)?.adapter

    val on: Boolean get() = adapter?.isEnabled == true

    /** This phone in the air. [name] is null while it shows itself only to devices that it remembers. */
    inner class Door(private val sight: ByteArray, private val name: String?) : Closeable {
        private val server: BluetoothServerSocket = adapter!!.listenUsingInsecureL2capChannel()
        private val advertiser = adapter!!.bluetoothLeAdvertiser ?: throw IOException("no advertiser")
        private var callback: AdvertiseCallback? = null

        init {
            renew()
        }

        /** Says itself anew, with a print that has nothing in common with the one before. */
        fun renew() {
            callback?.let { runCatching { advertiser.stopAdvertising(it) } }
            val cb = object : AdvertiseCallback() {
                override fun onStartFailure(errorCode: Int) {
                    Log.w(TAG, "advertising failed: $errorCode")
                }
            }
            val said = AdvertiseData.Builder().addManufacturerData(COMPANY, NearSight.write(server.psm, sight)).build()
            val settings = AdvertiseSettings.Builder()
                .setAdvertiseMode(if (name != null) AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY else AdvertiseSettings.ADVERTISE_MODE_BALANCED)
                .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
                .setConnectable(true)
                .build()
            if (name == null) {
                advertiser.startAdvertising(settings, said, cb)
            } else {
                advertiser.startAdvertising(settings, said, AdvertiseData.Builder().addServiceData(NAME, NearSight.shortName(name)).build(), cb)
            }
            callback = cb
        }

        /** Waits for a phone that wants to talk. */
        fun accept(): NearPipe = pipe(server.accept())

        override fun close() {
            callback?.let { runCatching { advertiser.stopAdvertising(it) } }
            callback = null
            runCatching { server.close() }
        }
    }

    class Seen(val device: BluetoothDevice, val channel: Int, val tag: ByteArray, val name: String?, val strength: Int)

    /** Looks around until closed. */
    fun look(onSeen: (Seen) -> Unit): Closeable? {
        val scanner = adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner ?: return null
        val cb = object : ScanCallback() {
            override fun onScanResult(type: Int, result: ScanResult) {
                val record = result.scanRecord ?: return
                val seen = NearSight.read(record.getManufacturerSpecificData(COMPANY) ?: return) ?: return
                val name = record.getServiceData(NAME)?.let { NearName.safe(String(it)) }
                onSeen(Seen(result.device, seen.channel, seen.tag, name, result.rssi))
            }

            override fun onBatchScanResults(results: MutableList<ScanResult>) = results.forEach { onScanResult(0, it) }

            override fun onScanFailed(errorCode: Int) {
                Log.w(TAG, "scan failed: $errorCode")
            }
        }
        val filter = ScanFilter.Builder().setManufacturerData(COMPANY, byteArrayOf('C'.code.toByte(), 'V'.code.toByte())).build()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanner.startScan(listOf(filter), settings, cb)
        return Closeable { runCatching { scanner.stopScan(cb) } }
    }

    fun connect(device: BluetoothDevice, channel: Int): NearPipe {
        val socket = device.createInsecureL2capChannel(channel)
        try {
            socket.connect()
        } catch (e: IOException) {
            runCatching { socket.close() }
            throw NearException(NearException.LOST, "bluetooth", e)
        }
        return pipe(socket)
    }

    private fun pipe(s: BluetoothSocket) = NearPipe(s.inputStream, s.outputStream) { s.close() }

    companion object {
        private const val TAG = "CoveNearAir"
        private const val COMPANY = 0xC0FE
        /** The name travels in the answer to a scan, under Cove's own 16 bit number. */
        private val NAME = ParcelUuid.fromString("0000c0fe-0000-1000-8000-00805f9b34fb")
    }
}
