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
    private static final int BOOT_VERSION = 4;
    /** One-time migrations of existing installs (see applyIfNeeded()). */
    private static final String MIGRATION_KEY = "loxy_migration";
    /** Default accent (user decision 23 Oct): blue in light and dark mode, 0xFF387AFF. */
    static final int DEFAULT_ACCENT = 0xFF387AFF;
    /** Default icon pack (user decision 23 Oct): none, the apps' own icons on One UI squircles. */
    static final String DEFAULT_ICON_PACK = "";
    private FirstBoot() {}

    static void applyIfNeeded(Context context) {
        ContentResolver cr = context.getContentResolver();
        // Developer options enabled by default on Loxy OS
        try {
            Settings.Global.putInt(cr, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 1);
        } catch (Throwable t) {
            Log.w(LoxyApp.TAG, "Could not enable development settings", t);
        }
        // 10 Nov: glass no longer turns opaque on slow GPUs and the automatic quality governor
        // stops at "balanced". Undo a downgrade the old governor made (it hid every glass
        // surface while the first boot was still compiling apps), once.
        if (LoxyKeys.getInt(cr, MIGRATION_KEY, 0) < 1) {
            Settings.Secure.putInt(cr, LoxyKeys.QUALITY_TIER, 0);
            Settings.Secure.putInt(cr, MIGRATION_KEY, 1);
        }
        // 10 Nov: very fast animations at the display's highest refresh rate (a 120 Hz panel
        // runs them at 120 fps). AOSP's duration animations get a 0.7x scale; the Loxy springs
        // follow MOTION_SPEED. Only where the user has not chosen anything yet.
        if (LoxyKeys.getInt(cr, MIGRATION_KEY, 0) < 2) {
            putGlobalIfMissing(cr, Settings.Global.ANIMATOR_DURATION_SCALE, "0.7");
            putGlobalIfMissing(cr, Settings.Global.TRANSITION_ANIMATION_SCALE, "0.7");
            putGlobalIfMissing(cr, Settings.Global.WINDOW_ANIMATION_SCALE, "0.7");
            if (Settings.System.getString(cr, Settings.System.PEAK_REFRESH_RATE) == null) {
                Settings.System.putFloat(cr, Settings.System.PEAK_REFRESH_RATE,
                        Float.POSITIVE_INFINITY);
            }
            Settings.Secure.putInt(cr, MIGRATION_KEY, 2);
        }
        // 10 Nov: the default UI scale is 90 % (was 85 %); installs still on the old default
        // move with it.
        if (LoxyKeys.getInt(cr, MIGRATION_KEY, 0) < 3) {
            if ("85".equals(Settings.Secure.getString(cr, LoxyKeys.UI_SCALE))) {
                Settings.Secure.putString(cr, LoxyKeys.UI_SCALE,
                        String.valueOf(LoxyKeys.UI_SCALE_DEFAULT));
            }
            Settings.Secure.putInt(cr, MIGRATION_KEY, 3);
        }
        // 11 Nov: the volume panel opens in the notch (the island shows the level, a tap docks
        // the full panel on the left).
        if (LoxyKeys.getInt(cr, MIGRATION_KEY, 0) < 4) {
            Settings.Secure.putString(cr, LoxyKeys.VOLUME_POSITION, "notch");
            Settings.Secure.putInt(cr, MIGRATION_KEY, 4);
        }
        int done = LoxyKeys.getInt(cr, LoxyKeys.FIRST_BOOT_DONE, 0);
        if (done >= BOOT_VERSION) return;
        Log.i(LoxyApp.TAG, "Applying Loxy first boot defaults (v" + BOOT_VERSION + ")");
        putIfMissing(cr, LoxyKeys.THEME_MODE, LoxyKeys.THEME_MODE_DEFAULT);
        putIfMissing(cr, LoxyKeys.UI_SCALE, String.valueOf(LoxyKeys.UI_SCALE_DEFAULT));
        putIfMissing(cr, LoxyKeys.ROOT_ENABLED, "0");
        putIfMissing(cr, LoxyKeys.ROOT_AUTOGRANT, "0");
        putIfMissing(cr, LoxyKeys.FP_ANIM, "pressure_ripple");
        putIfMissing(cr, LoxyKeys.CHARGE_ANIM, "notch");   // item 144
        putIfMissing(cr, LoxyKeys.PBA_MS, "500");
        putIfMissing(cr, LoxyKeys.BOOT_FLOW, "stable");
        putIfMissing(cr, LoxyKeys.QUALITY_MODE, "auto");
        putIfMissing(cr, LoxyKeys.VOLUME_POSITION, "notch");
        // No synthetic Loxy sounds out of the box: the Android defaults (27 Oct).
        putIfMissing(cr, LoxyKeys.SOUND_THEME, "none");
        putIfMissing(cr, LoxyKeys.NAV_PILL, "thin");
        // Disable intrusive lockscreen audio on startup
        Settings.System.putInt(cr, Settings.System.LOCKSCREEN_SOUNDS_ENABLED, 0);
        // Clean homescreen defaults: no dock box, no drawer button in dock, no empty search gap, Loxy icons
        Settings.Secure.putString(cr, LoxyKeys.DOCK_STYLE, "none");
        Settings.Secure.putString(cr, LoxyKeys.DRAWER_BUTTON, "0");
        Settings.Secure.putString(cr, LoxyKeys.HOME_SEARCH, "0");
        Settings.Secure.putString(cr, LoxyKeys.ICON_PACK, DEFAULT_ICON_PACK);
        putIfMissing(cr, LoxyKeys.ACCENT_COLOR, String.valueOf(DEFAULT_ACCENT));
        // Always-on display by default: the power key goes to AOD, the proximity sensor (pocket)
        // turns the screen fully off (SystemUI DozeTriggers pauses AOD while covered).
        putIfMissing(cr, Settings.Secure.DOZE_ALWAYS_ON, "1");
        // AOD shows the dimmed wallpaper behind the clock (iOS-like AOD <-> lock screen).
        putIfMissing(cr, Settings.Secure.DOZE_ALWAYS_ON_WALLPAPER_ENABLED, "1");
        putIfMissing(cr, LoxyKeys.AOD_STYLE, "dim_wallpaper");
        // The Loxy glass clock (real glass numerals with the depth effect) on the lock screen.
        if (Settings.Secure.getString(cr, LoxyKeys.CLOCK_STYLE) == null) {
            Settings.Secure.putString(cr, LoxyKeys.CLOCK_STYLE, "LOXY_GLASS");
            Settings.Secure.putString(cr, "lock_screen_custom_clock_face",
                    "{\"clockId\":\"LOXY_GLASS\",\"_applied_timestamp\":"
                            + System.currentTimeMillis() + "}");
        }
        Settings.Secure.putString(cr, LoxyKeys.SB_BATTERY_STYLE, "pill");
        Settings.Secure.putString(cr, LoxyKeys.SB_BATTERY_PERCENT, "1");
        // Default wallpaper pair: Loxy Genesis (Black + Crystal / White + Crystal follow theme).
        Settings.Secure.putString(cr, ThemeController.WALL_PAIR, ThemeController.DEFAULT_PAIR);
        Settings.Secure.putString(cr, ThemeController.WALL_APPLIED, "");
        defaultThemeOverlays(cr);
        defaultGestureNavigation();
        Settings.Secure.putInt(cr, LoxyKeys.FIRST_BOOT_DONE, BOOT_VERSION);
    }

    private static void defaultThemeOverlays(ContentResolver cr) {
        final String key = Settings.Secure.THEME_CUSTOMIZATION_OVERLAY_PACKAGES;
        try {
            String raw = Settings.Secure.getString(cr, key);
            org.json.JSONObject json = (raw == null || raw.isEmpty())
                    ? new org.json.JSONObject() : new org.json.JSONObject(raw);
            boolean changed = false;
            final String shape = "android.theme.customization.adaptive_icon_shape";
            if (!json.has(shape)) {
                json.put(shape, "com.loxy.overlay.shape.squircle");
                changed = true;
            }
            final String font = "android.theme.customization.font";
            if (!json.has(font)) {
                json.put(font, "com.loxy.overlay.font.flex");
                changed = true;
            }
            // VIBRANT: the accent (blue by default) stays vivid; AccentController keeps it.
            final String style = "android.theme.customization.theme_style";
            if (!json.has(style)) {
                json.put(style, "VIBRANT");
                changed = true;
            }
            if (changed) Settings.Secure.putString(cr, key, json.toString());
        } catch (org.json.JSONException e) {
            Log.w(LoxyApp.TAG, "Could not set default theme overlays", e);
        }
    }

    private static void defaultGestureNavigation() {
        try {
            android.content.om.IOverlayManager om = android.content.om.IOverlayManager.Stub
                    .asInterface(android.os.ServiceManager.getService(Context.OVERLAY_SERVICE));
            if (om == null) return;
            om.setEnabledExclusiveInCategory(
                    android.view.WindowManagerPolicyConstants.NAV_BAR_MODE_GESTURAL_OVERLAY,
                    android.os.UserHandle.USER_SYSTEM);
        } catch (Exception e) {
            Log.w(LoxyApp.TAG, "Could not enable gesture navigation", e);
        }
    }

    private static void putGlobalIfMissing(ContentResolver cr, String key, String value) {
        if (Settings.Global.getString(cr, key) == null) {
            Settings.Global.putString(cr, key, value);
        }
    }

    private static void putIfMissing(ContentResolver cr, String key, String value) {
        if (Settings.Secure.getString(cr, key) == null) {
            Settings.Secure.putString(cr, key, value);
        }
    }
}
