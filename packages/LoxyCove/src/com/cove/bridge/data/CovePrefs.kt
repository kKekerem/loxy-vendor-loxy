package com.cove.bridge.data

import android.content.Context
import android.os.Build
import java.util.UUID

class CovePrefs(context: Context) {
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

    var authToken: String
        get() = prefs.getString("auth_token", "") ?: ""
        set(value) = prefs.edit().putString("auth_token", value).apply()

    var mirrorNotifications: Boolean
        get() = prefs.getBoolean("mirror_notifications", true)
        set(value) = prefs.edit().putBoolean("mirror_notifications", value).apply()

    fun clearPairing() {
        prefs.edit().remove("auth_token").apply()
    }
}
