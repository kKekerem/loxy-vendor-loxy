package com.cove.bridge.near

import android.content.Context
import android.provider.Settings

/** Who can find this phone (Settings > Cove, and the Cove tile). "Everybody" falls back to "known" after ten minutes. */
enum class NearVisibility(val key: String) {
    OFF("off"),
    KNOWN("known"),
    EVERYBODY("everybody");

    companion object {
        const val SETTING = "loxy_cove_near"
        const val UNTIL = "loxy_cove_near_until"
        const val OPEN_MS = 10 * 60_000L

        fun of(context: Context): NearVisibility {
            val r = context.contentResolver
            val v = entries.firstOrNull { it.key == Settings.Secure.getString(r, SETTING) } ?: KNOWN
            return if (v == EVERYBODY && leftMs(context) <= 0) KNOWN else v
        }

        /** How long "everybody" still lasts. */
        fun leftMs(context: Context): Long {
            val left = Settings.Secure.getLong(context.contentResolver, UNTIL, 0) - System.currentTimeMillis()
            // a clock that was set back must not leave the phone open for a year
            return if (left > OPEN_MS) 0 else left.coerceAtLeast(0)
        }

        fun set(context: Context, v: NearVisibility) {
            val r = context.contentResolver
            Settings.Secure.putLong(r, UNTIL, if (v == EVERYBODY) System.currentTimeMillis() + OPEN_MS else 0)
            Settings.Secure.putString(r, SETTING, v.key)
        }
    }
}
