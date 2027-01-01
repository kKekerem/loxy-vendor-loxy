/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.content.ContentResolver;
import android.content.Context;
import android.provider.Settings;
import android.util.Log;

import com.loxy.common.LoxyDefaults;
import com.loxy.common.LoxyKeys;

/** One-time factory defaults that cannot be expressed as resource overlays. */
final class FirstBoot {
    private static final int BOOT_VERSION = 4;
    /** One-time migrations of existing installs (see applyIfNeeded()). */
    private static final String MIGRATION_KEY = "loxy_migration";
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
        // 22 Dec: the gesture handle is thick and wide like the iPhone home indicator. "thin" was
        // written by the first boot itself (there is no screen that sets it), so it moves along.
        if (LoxyKeys.getInt(cr, MIGRATION_KEY, 0) < 5) {
            String pill = Settings.Secure.getString(cr, LoxyKeys.NAV_PILL);
            if (pill == null || "thin".equals(pill)) {
                Settings.Secure.putString(cr, LoxyKeys.NAV_PILL, "wide");
            }
            Settings.Secure.putInt(cr, MIGRATION_KEY, 5);
        }
        // 23 Dec: the fingerprint effects were drawn again (item 317.13b). Those that are gone, and the one the first
        // boot itself wrote, make way for the one that suits where the phone's sensor is.
        if (LoxyKeys.getInt(cr, MIGRATION_KEY, 0) < 6) {
            String finger = Settings.Secure.getString(cr, LoxyKeys.FP_ANIM);
            if ("minimal".equals(finger)) {
                Settings.Secure.putString(cr, LoxyKeys.FP_ANIM, "aosp");
            } else if (finger != null && java.util.Set.of("pressure_ripple", "cyber", "quantum", "aurora", "bloom",
                    "pulse").contains(finger)) {
                Settings.Secure.putString(cr, LoxyKeys.FP_ANIM, null);
            }
            Settings.Secure.putInt(cr, MIGRATION_KEY, 6);
        }
        // 23 Dec: Google Sans Flex is the system font (item 288). Roboto Flex, which the first boot itself wrote, is gone.
        if (LoxyKeys.getInt(cr, MIGRATION_KEY, 0) < 7) {
            final String key = Settings.Secure.THEME_CUSTOMIZATION_OVERLAY_PACKAGES;
            String raw = Settings.Secure.getString(cr, key);
            if (raw != null && raw.contains("\"com.loxy.overlay.font.flex\"")) {
                Settings.Secure.putString(cr, key, raw.replace("\"com.loxy.overlay.font.flex\"", '"' + LoxyDefaults.FONT + '"'));
            }
            Settings.Secure.putInt(cr, MIGRATION_KEY, 7);
        }
        // 24 Dec (item 382): the panel's ground is light glass, its tiles and cards are the heavy one. Build 34 wrote the
        // heavy ground itself while it brought the older rows over; without a colour of the user's it was no choice.
        // (The rows are in the glass file since; GlassFileKeeper moves what is left of them after this.)
        if (LoxyKeys.getInt(cr, MIGRATION_KEY, 0) < 8) {
            String ground = "loxy_ground_shade";
            if ("3".equals(Settings.Secure.getString(cr, ground))
                    && android.text.TextUtils.isEmpty(Settings.Secure.getString(cr, ground + "_color"))) {
                Settings.Secure.putString(cr, ground, null);
                Settings.Secure.putString(cr, ground + "_through", null);
            }
            Settings.Secure.putInt(cr, MIGRATION_KEY, 8);
        }
        // 24 Dec (item 340.8): Rubik is the system font. A phone without a choice, or with the default before it, gets it.
        if (LoxyKeys.getInt(cr, MIGRATION_KEY, 0) < 9) {
            final String key = Settings.Secure.THEME_CUSTOMIZATION_OVERLAY_PACKAGES;
            final String font = "android.theme.customization.font";
            try {
                String raw = Settings.Secure.getString(cr, key);
                org.json.JSONObject json = raw == null || raw.isEmpty() ? new org.json.JSONObject() : new org.json.JSONObject(raw);
                if (!json.has(font) || "com.loxy.overlay.font.round".equals(json.optString(font))) {
                    json.put(font, LoxyDefaults.FONT);
                    Settings.Secure.putString(cr, key, json.toString());
                }
            } catch (org.json.JSONException e) {
                Log.w(LoxyApp.TAG, "Could not set the system font", e);
            }
            Settings.Secure.putInt(cr, MIGRATION_KEY, 9);
        }
        // 1 Jan (item 419): no ground runs from one colour into another any more; the keyboard keeps the colour it began with.
        if (LoxyKeys.getInt(cr, MIGRATION_KEY, 0) < 10) {
            if ("gradient".equals(Settings.Secure.getString(cr, LoxyKeys.KB_BG))) Settings.Secure.putString(cr, LoxyKeys.KB_BG, "solid");
            Settings.Secure.putInt(cr, MIGRATION_KEY, 10);
        }
        int done = LoxyKeys.getInt(cr, LoxyKeys.FIRST_BOOT_DONE, 0);
        if (done >= BOOT_VERSION) return;
        Log.i(LoxyApp.TAG, "Applying Loxy first boot defaults (v" + BOOT_VERSION + ")");
        LoxyDefaults.write(cr);
        // Disable intrusive lockscreen audio on startup
        Settings.System.putInt(cr, Settings.System.LOCKSCREEN_SOUNDS_ENABLED, 0);
        // Always-on display by default: the power key goes to AOD, the proximity sensor (pocket)
        // turns the screen fully off (SystemUI DozeTriggers pauses AOD while covered).
        putIfMissing(cr, Settings.Secure.DOZE_ALWAYS_ON, "1");
        // AOD shows the dimmed wallpaper behind the clock (iOS-like AOD <-> lock screen).
        putIfMissing(cr, Settings.Secure.DOZE_ALWAYS_ON_WALLPAPER_ENABLED, "1");
        // The Loxy glass clock (real glass numerals with the depth effect) on the lock screen.
        if (Settings.Secure.getString(cr, LoxyKeys.CLOCK_STYLE) == null) {
            Settings.Secure.putString(cr, LoxyKeys.CLOCK_STYLE, LoxyDefaults.CLOCK);
            Settings.Secure.putString(cr, "lock_screen_custom_clock_face",
                    "{\"clockId\":\"LOXY_GLASS\",\"_applied_timestamp\":"
                            + System.currentTimeMillis() + "}");
        }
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
                json.put(shape, LoxyDefaults.SHAPE);
                changed = true;
            }
            final String font = "android.theme.customization.font";
            if (!json.has(font)) {
                json.put(font, LoxyDefaults.FONT);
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
