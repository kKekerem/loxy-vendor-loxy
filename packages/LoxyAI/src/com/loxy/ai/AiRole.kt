/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.ai

import android.app.role.RoleManager
import android.content.Context
import android.os.Process
import android.provider.Settings

/**
 * Loxy AI's place in the system: Android's assistant, and what the power key does when it is held. Both are Android's own
 * settings, nothing is kept twice. Only the switches in Settings > Loxy AI change them, and switching off gives back what
 * was there before.
 */
class AiRole(private val context: Context) {
    private val prefs = AiPrefs(context)
    private val roles = context.getSystemService(RoleManager::class.java)

    val assistant: Boolean
        get() = roles.getRoleHolders(RoleManager.ROLE_ASSISTANT).contains(context.packageName)

    /** [done] is told whether it worked. */
    fun setAssistant(on: Boolean, done: (Boolean) -> Unit) {
        val now = roles.getRoleHolders(RoleManager.ROLE_ASSISTANT).firstOrNull()
        val me = Process.myUserHandle()
        if (on) {
            if (now != context.packageName) prefs.before = now
            roles.addRoleHolderAsUser(RoleManager.ROLE_ASSISTANT, context.packageName, 0, me, context.mainExecutor) { done(it) }
            return
        }
        if (powerKey) powerKey = false
        val old = prefs.before
        if (old != null) roles.addRoleHolderAsUser(RoleManager.ROLE_ASSISTANT, old, 0, me, context.mainExecutor) { done(it) }
        else roles.removeRoleHolderAsUser(RoleManager.ROLE_ASSISTANT, context.packageName, 0, me, context.mainExecutor) { done(it) }
    }

    /**
     * Holding the power key opens the assistant. The power menu then answers to power and volume up together, the pair
     * Android's own page for this key sets as well.
     */
    var powerKey: Boolean
        get() = Settings.Global.getInt(context.contentResolver, Settings.Global.POWER_BUTTON_LONG_PRESS, -1) == ASSISTANT
        set(on) {
            val cr = context.contentResolver
            if (on) {
                prefs.powerBefore = Settings.Global.getInt(cr, Settings.Global.POWER_BUTTON_LONG_PRESS, -1)
                Settings.Global.putInt(cr, Settings.Global.POWER_BUTTON_LONG_PRESS, ASSISTANT)
                Settings.Global.putInt(cr, Settings.Global.KEY_CHORD_POWER_VOLUME_UP, POWER_MENU)
            } else {
                val old = prefs.powerBefore
                Settings.Global.putString(cr, Settings.Global.POWER_BUTTON_LONG_PRESS, if (old < 0 || old == ASSISTANT) null else old.toString())
                Settings.Global.putString(cr, Settings.Global.KEY_CHORD_POWER_VOLUME_UP, null)
            }
        }

    private companion object {
        /** PhoneWindowManager.LONG_PRESS_POWER_ASSISTANT */
        const val ASSISTANT = 5

        /** PhoneWindowManager.POWER_VOLUME_UP_BEHAVIOR_GLOBAL_ACTIONS */
        const val POWER_MENU = 2
    }
}
