/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.content.ContentResolver;
import android.content.Context;
import android.provider.Settings;
import android.util.Log;

import com.loxy.common.LoxyKeys;

/** One-time factory defaults that cannot be expressed as resource overlays. */
final class FirstBoot {
    private FirstBoot() {}

    static void applyIfNeeded(Context context) {
        ContentResolver cr = context.getContentResolver();
        if (LoxyKeys.getInt(cr, LoxyKeys.FIRST_BOOT_DONE, 0) != 0) return;
        Log.i(LoxyApp.TAG, "Applying Loxy first boot defaults");
        putIfMissing(cr, LoxyKeys.THEME_MODE, LoxyKeys.THEME_MODE_DEFAULT);
        putIfMissing(cr, LoxyKeys.UI_SCALE, String.valueOf(LoxyKeys.UI_SCALE_DEFAULT));
        putIfMissing(cr, LoxyKeys.ROOT_ENABLED, "0");
        putIfMissing(cr, LoxyKeys.ROOT_AUTOGRANT, "0");
        putIfMissing(cr, LoxyKeys.ROOT_HIDE, "1");
        putIfMissing(cr, LoxyKeys.FP_ANIM, "pressure_ripple");
        putIfMissing(cr, LoxyKeys.CHARGE_ANIM, "energy");
        putIfMissing(cr, LoxyKeys.PBA_MS, "500");
        putIfMissing(cr, LoxyKeys.BOOT_FLOW, "stable");
        putIfMissing(cr, LoxyKeys.QUALITY_MODE, "auto");
        // Default wallpaper pair: Fluid Void (dark/light follow the theme).
        putIfMissing(cr, ThemeController.WALL_PAIR, ThemeController.DEFAULT_PAIR);
        defaultIconShape(cr);
        Settings.Secure.putInt(cr, LoxyKeys.FIRST_BOOT_DONE, 1);
    }

    /** Loxy squircle icons by default (applied by SystemUI's ThemeOverlayController). */
    private static void defaultIconShape(ContentResolver cr) {
        final String key = Settings.Secure.THEME_CUSTOMIZATION_OVERLAY_PACKAGES;
        try {
            String raw = Settings.Secure.getString(cr, key);
            org.json.JSONObject json = (raw == null || raw.isEmpty())
                    ? new org.json.JSONObject() : new org.json.JSONObject(raw);
            final String shape = "android.theme.customization.adaptive_icon_shape";
            if (!json.has(shape)) {
                json.put(shape, "com.loxy.overlay.shape.squircle");
                Settings.Secure.putString(cr, key, json.toString());
            }
        } catch (org.json.JSONException e) {
            Log.w(LoxyApp.TAG, "Could not set default icon shape", e);
        }
    }

    private static void putIfMissing(ContentResolver cr, String key, String value) {
        if (Settings.Secure.getString(cr, key) == null) {
            Settings.Secure.putString(cr, key, value);
        }
    }
}
