package com.cove.bridge.service

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import androidx.core.content.ContextCompat
import org.json.JSONObject

class DeviceTelemetryMonitor(
    private val context: Context,
    private val onSend: (String, JSONObject) -> Unit
) {
    private var lastLevel = -1
    private var lastCharging: Boolean? = null
    private var lastRingerMode = -1
    private var lastLowAlertTier = 100
    private var registered = false

    private val receiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_BATTERY_CHANGED -> handleBatteryIntent(intent)
                Intent.ACTION_POWER_CONNECTED -> emitSimpleEvent("charging_started", "Şarj oluyor", "Güç kablosu takıldı", null, "success")
                Intent.ACTION_POWER_DISCONNECTED -> emitSimpleEvent("charging_stopped", "Şarjdan çıkarıldı", "Pil kullanımına geçildi", null, "info")
                AudioManager.RINGER_MODE_CHANGED_ACTION -> handleRingerChange()
                BluetoothDevice.ACTION_ACL_CONNECTED -> handleBluetoothAccessory(intent, connected = true)
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> handleBluetoothAccessory(intent, connected = false)
                Intent.ACTION_HEADSET_PLUG -> handleWiredHeadset(intent)
                Intent.ACTION_AIRPLANE_MODE_CHANGED -> {
                    val on = intent.getBooleanExtra("state", false)
                    emitSimpleEvent("device_state", if (on) "Uçak modu açıldı" else "Uçak modu kapatıldı", "Telefon durumu", null, if (on) "warning" else "info")
                }
            }
        }
    }

    fun start() {
        if (registered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(Intent.ACTION_HEADSET_PLUG)
            addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        registered = true
    }

    fun stop() {
        if (!registered) return
        runCatching { context.unregisterReceiver(receiver) }
        registered = false
    }

    fun buildCurrentTelemetryPayload(): JSONObject {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = readBatteryPercent(batteryIntent)
        val plugged = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = plugged > 0 || status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val tempC = (batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0

        return JSONObject().apply {
            put("batteryLevel", level)
            put("isCharging", isCharging)
            put("pluggedType", pluggedLabel(plugged))
            put("temperatureC", tempC)
            put("ringerMode", currentRingerLabel())
        }
    }

    private fun handleBatteryIntent(intent: Intent) {
        val level = readBatteryPercent(intent)
        if (level < 0) return
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val isCharging = plugged > 0 || status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val tempC = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10.0

        val changed = level != lastLevel || isCharging != lastCharging
        if (!changed) return

        val prevLevel = lastLevel
        val prevCharging = lastCharging
        lastLevel = level
        lastCharging = isCharging

        onSend("telemetry", JSONObject().apply {
            put("batteryLevel", level)
            put("isCharging", isCharging)
            put("pluggedType", pluggedLabel(plugged))
            put("temperatureC", tempC)
            put("ringerMode", currentRingerLabel())
        })

        // Dynamic Island battery threshold events
        if (isCharging) {
            lastLowAlertTier = 100
            if (prevCharging == false) {
                emitSimpleEvent("charging_started", "Telefon şarj oluyor", pluggedLabel(plugged), "%$level", "success", level)
            } else if (level == 100 && prevLevel in 1..99) {
                emitSimpleEvent("battery_full", "Pil tamamen doldu", "Şarjdan çıkarabilirsin", "%100", "success", 100)
            }
        } else {
            if (level <= 10 && lastLowAlertTier > 10) {
                lastLowAlertTier = 10
                emitSimpleEvent("battery_critical", "Telefon pili kritik", "Şarja takman gerekiyor", "%$level", "critical", level)
            } else if (level <= 15 && lastLowAlertTier > 15) {
                lastLowAlertTier = 15
                emitSimpleEvent("battery_low", "Telefon pili düşük", "Pil azalıyor", "%$level", "warning", level)
            } else if (level <= 20 && lastLowAlertTier > 20) {
                lastLowAlertTier = 20
                emitSimpleEvent("battery_low", "Telefon pili %20", "Düşük pil seviyesi", "%$level", "warning", level)
            }
        }
    }

    private fun handleRingerChange() {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val mode = am.ringerMode
        if (mode == lastRingerMode) return
        val firstRun = lastRingerMode == -1
        lastRingerMode = mode
        if (firstRun) return

        val label = when (mode) {
            AudioManager.RINGER_MODE_SILENT -> "Sessiz"
            AudioManager.RINGER_MODE_VIBRATE -> "Titreşim"
            else -> "Zil Açık"
        }
        emitSimpleEvent("ringer_changed", "Ses profili değişti", label, label, "info")
    }

    @SuppressLint("MissingPermission")
    private fun handleBluetoothAccessory(intent: Intent, connected: Boolean) {
        val dev = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }
        val name = runCatching { dev?.name }.getOrNull()?.trim().takeUnless { it.isNullOrBlank() } ?: "Bluetooth Cihazı"
        emitSimpleEvent(
            type = if (connected) "bt_connected" else "bt_disconnected",
            title = name,
            subtitle = if (connected) "Telefona Bluetooth ile bağlandı" else "Bluetooth bağlantısı kesildi",
            metric = if (connected) "Bağlı" else "Kesildi",
            severity = if (connected) "success" else "info"
        )
    }

    private fun handleWiredHeadset(intent: Intent) {
        val state = intent.getIntExtra("state", -1)
        if (state == 1) {
            emitSimpleEvent("headset", "Kulaklık takıldı", "Ses çıkışı kulaklığa geçti", null, "info")
        }
    }

    private fun emitSimpleEvent(
        type: String,
        title: String,
        subtitle: String,
        metric: String?,
        severity: String,
        batteryLevel: Int? = null
    ) {
        onSend("device_event", JSONObject().apply {
            put("eventType", type)
            put("title", title)
            put("subtitle", subtitle)
            if (metric != null) put("metric", metric)
            put("severity", severity)
            if (batteryLevel != null) put("batteryLevel", batteryLevel)
        })
    }

    private fun readBatteryPercent(intent: Intent?): Int {
        if (intent == null) return -1
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        return if (level >= 0 && scale > 0) (level * 100) / scale else -1
    }

    private fun pluggedLabel(plugged: Int): String = when (plugged) {
        BatteryManager.BATTERY_PLUGGED_AC -> "Adaptör"
        BatteryManager.BATTERY_PLUGGED_USB -> "USB"
        BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Kablosuz"
        else -> "Pil"
    }

    private fun currentRingerLabel(): String {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return "normal"
        return when (am.ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> "silent"
            AudioManager.RINGER_MODE_VIBRATE -> "vibrate"
            else -> "normal"
        }
    }
}
