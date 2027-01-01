/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.ai

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.provider.AlarmClock
import android.provider.Settings
import java.text.Collator
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/**
 * What Loxy AI can do on the phone. Only things that can be seen and undone at once: nothing here sends, buys, deletes or
 * reads messages, because the words that lead to a tool may come from a page on the screen.
 *
 * [go] starts an activity from the assistant's window.
 */
class AiTools(private val context: Context, private val go: (Intent) -> Unit) {
    val all: List<AiTool> = listOf(
        AiTool(
            "open_app", "Opens an app that is installed on the phone, by the name the person uses for it.",
            input(listOf("name"), "name" to text("The app's name, for example Camera"))
        ) { runCatching { openApp(it.getString("name")) } },
        AiTool(
            "open_settings", "Opens a page of the phone's settings. Use it when the person wants to change something that has no tool of its own.",
            input(listOf("page"), "page" to JSONObject().put("type", "string").put("enum", JSONArray(PAGES.keys.toList())))
        ) { runCatching { openSettings(it.getString("page")) } },
        AiTool(
            "set_timer", "Starts a countdown in the clock app.",
            input(listOf("seconds"), "seconds" to number("Length in seconds, 1 to 86400"), "label" to text("What it is for"))
        ) { runCatching { timer(it.getInt("seconds"), it.optString("label")) } },
        AiTool(
            "set_alarm", "Sets an alarm in the clock app for the next time it is this hour.",
            input(listOf("hour", "minute"), "hour" to number("0 to 23"), "minute" to number("0 to 59"), "label" to text("What it is for"))
        ) { runCatching { alarm(it.getInt("hour"), it.getInt("minute"), it.optString("label")) } },
        AiTool("set_torch", "Switches the phone's torch on or off.", input(listOf("on"), "on" to JSONObject().put("type", "boolean"))) {
            runCatching { torch(it.getBoolean("on")) }
        },
        AiTool("set_media_volume", "Sets how loud music and videos are.", input(listOf("percent"), "percent" to number("0 to 100"))) {
            runCatching { volume(it.getInt("percent")) }
        },
        AiTool("read_phone_state", "Reads the battery level, whether it is charging, the kind of network and the media volume.", input(emptyList())) {
            runCatching { state() }
        },
    )

    private fun openApp(name: String): String {
        val pm = context.packageManager
        val all = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.loadLabel(pm).toString() to it.activityInfo }
        val same = Collator.getInstance().apply { strength = Collator.PRIMARY }
        val low = name.trim().lowercase(Locale.getDefault())
        val hit = all.firstOrNull { same.equals(it.first, name.trim()) }
            ?: all.filter { it.first.lowercase(Locale.getDefault()).startsWith(low) }.minByOrNull { it.first.length }
            ?: all.filter { it.first.lowercase(Locale.getDefault()).contains(low) }.minByOrNull { it.first.length }
            ?: throw IllegalArgumentException("No app called \"$name\". Installed: " + all.map { it.first }.distinct().sorted().joinToString())
        go(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(hit.second.packageName, hit.second.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        )
        return "Opened " + hit.first
    }

    private fun openSettings(page: String): String {
        val action = PAGES[page] ?: throw IllegalArgumentException("Pages: " + PAGES.keys.joinToString())
        go(Intent(action).setPackage(SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return "Opened settings: $page"
    }

    private fun timer(seconds: Int, label: String): String {
        require(seconds in 1..86_400) { "seconds has to be 1 to 86400" }
        val i = Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, seconds)
        clock(i, label)
        return "Timer started: $seconds seconds"
    }

    private fun alarm(hour: Int, minute: Int, label: String): String {
        require(hour in 0..23 && minute in 0..59) { "No such time" }
        val i = Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, hour).putExtra(AlarmClock.EXTRA_MINUTES, minute)
        clock(i, label)
        return String.format(Locale.ROOT, "Alarm set: %02d:%02d", hour, minute)
    }

    private fun clock(i: Intent, label: String) {
        i.putExtra(AlarmClock.EXTRA_SKIP_UI, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (label.isNotBlank()) i.putExtra(AlarmClock.EXTRA_MESSAGE, label)
        check(i.resolveActivity(context.packageManager) != null) { "There is no clock app that can do this" }
        go(i)
    }

    private fun torch(on: Boolean): String {
        val cm = context.getSystemService(CameraManager::class.java)
        val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
            ?: throw IllegalStateException("This phone has no torch")
        cm.setTorchMode(id, on)
        return if (on) "The torch is on" else "The torch is off"
    }

    private fun volume(percent: Int): String {
        require(percent in 0..100) { "percent has to be 0 to 100" }
        val am = context.getSystemService(AudioManager::class.java)
        val most = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(most * percent / 100f), AudioManager.FLAG_SHOW_UI)
        return "Media volume: " + am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / most + " %"
    }

    private fun state(): String {
        val b = context.getSystemService(BatteryManager::class.java)
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val am = context.getSystemService(AudioManager::class.java)
        val net = cm.getNetworkCapabilities(cm.activeNetwork)
        val kind = when {
            net == null -> "none"
            net.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            net.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "mobile data"
            else -> "other"
        }
        return "Battery: ${b.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)} %, " + (if (b.isCharging) "charging" else "not charging") +
            ". Network: $kind. Media volume: " +
            am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) + " %"
    }

    private companion object {
        const val SETTINGS = "com.android.settings"

        val PAGES = linkedMapOf(
            "main" to Settings.ACTION_SETTINGS,
            "wifi" to Settings.ACTION_WIFI_SETTINGS,
            "bluetooth" to Settings.ACTION_BLUETOOTH_SETTINGS,
            "mobile_network" to Settings.ACTION_NETWORK_OPERATOR_SETTINGS,
            "display" to Settings.ACTION_DISPLAY_SETTINGS,
            "sound" to Settings.ACTION_SOUND_SETTINGS,
            "notifications" to Settings.ACTION_NOTIFICATION_SETTINGS,
            "battery" to Intent.ACTION_POWER_USAGE_SUMMARY,
            "storage" to Settings.ACTION_INTERNAL_STORAGE_SETTINGS,
            "apps" to Settings.ACTION_APPLICATION_SETTINGS,
            "security" to Settings.ACTION_SECURITY_SETTINGS,
            "accessibility" to Settings.ACTION_ACCESSIBILITY_SETTINGS,
            "language" to Settings.ACTION_LOCALE_SETTINGS,
            "date" to Settings.ACTION_DATE_SETTINGS,
            "about_phone" to Settings.ACTION_DEVICE_INFO_SETTINGS,
        )

        fun input(need: List<String>, vararg fields: Pair<String, JSONObject>): JSONObject {
            val all = JSONObject()
            for ((k, v) in fields) all.put(k, v)
            return JSONObject().put("type", "object").put("properties", all).put("required", JSONArray(need)).put("additionalProperties", false)
        }

        fun text(about: String): JSONObject = JSONObject().put("type", "string").put("description", about)
        fun number(about: String): JSONObject = JSONObject().put("type", "integer").put("description", about)
    }
}
