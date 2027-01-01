package com.cove.bridge.data

import android.content.Context
import android.os.Build
import android.provider.Settings
import android.util.Base64
import com.cove.bridge.pc.PcPeer
import java.util.UUID

class CovePrefs(private val context: Context) {
    private val prefs = context.getSharedPreferences("cove_bridge_prefs", Context.MODE_PRIVATE)

    val deviceId: String
        get() = prefs.getString("device_id", null) ?: UUID.randomUUID().toString().take(12).also {
            prefs.edit().putString("device_id", it).apply()
        }

    val deviceName: String
        get() {
            val model = Build.MODEL.orEmpty().trim()
            val brand = Build.BRAND.orEmpty().trim()
            return when {
                model.isBlank() -> "Android"
                model.startsWith(brand, ignoreCase = true) -> model
                brand.isNotBlank() -> "${brand.replaceFirstChar { it.uppercase() }} $model"
                else -> model
            }
        }

    var pcHost: String
        get() = prefs.getString("pc_host", "") ?: ""
        set(value) = prefs.edit().putString("pc_host", value.trim()).apply()

    var pcPort: Int
        get() = prefs.getInt("pc_port", 47831)
        set(value) = prefs.edit().putInt("pc_port", value).apply()

    var pcName: String
        get() = prefs.getString("pc_name", "PC") ?: "PC"
        set(value) = prefs.edit().putString("pc_name", value).apply()

    /** The key by which this phone knows its computer; null = none is paired. */
    val pcKey: ByteArray?
        get() = prefs.getString("pc_key", null)?.let { runCatching { Base64.decode(it, Base64.NO_WRAP) }.getOrNull() }

    /** What the computer calls itself on the network, to pick it out when several answer. Proves nothing. */
    val pcId: String get() = prefs.getString("pc_id", "") ?: ""

    val paired: Boolean get() = prefs.contains("pc_key")

    internal fun pair(pc: PcPeer, host: String, port: Int) {
        prefs.edit().putString("pc_key", Base64.encodeToString(pc.key, Base64.NO_WRAP)).putString("pc_id", pc.id)
            .putString("pc_name", pc.name).putString("pc_host", host).putInt("pc_port", port).remove("auth_token").apply()
    }

    /** Settings > Cove. Until it is touched there, what Cove's own page once said. */
    val mirrorNotifications: Boolean
        get() = Settings.Secure.getInt(context.contentResolver, "loxy_cove_yansit", if (prefs.getBoolean("mirror_notifications", true)) 1 else 0) != 0

    fun clearPairing() {
        prefs.edit().remove("pc_key").remove("pc_id").remove("auth_token").apply()
    }
}
