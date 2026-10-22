/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.content.ContentResolver;
import android.database.Cursor;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;

import com.loxy.common.LoxyKeys;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;

/**
 * Applies a Theme Park "Temalarım" entry (loxy_saved_themes) by name, for the Kestirmeler
 * "apply theme" step. The same rules as Settings' LoxySavedThemesFragment.apply(): write the
 * theme's look keys, clear look keys it did not have, and re-stamp the theme overlay JSON so
 * SystemUI's ThemeOverlayController re-applies font, shape and palette.
 *
 * <p>Keep {@link #NOT_LOOK} in step with LoxySavedThemesFragment.NOT_LOOK (Settings); the
 * 22 Oct behaviour keys (back tap, lift / double-tap to wake) are listed here as well.
 */
final class SavedThemes {
    private static final String TAG = "LoxySavedThemes";
    private static final String OVERLAY = Settings.Secure.THEME_CUSTOMIZATION_OVERLAY_PACKAGES;

    private static final Set<String> NOT_LOOK = new HashSet<>();
    static {
        String[] keys = {
            LoxyKeys.SAVED_THEMES, LoxyKeys.FIRST_BOOT_DONE, LoxyKeys.SOLAR_LEVEL,
            LoxyKeys.EXTRA_DARK_ACTIVE, LoxyKeys.SOLAR_MANUAL_LOCATION, LoxyKeys.QUALITY_TIER,
            LoxyKeys.ISLAND_VISIBLE, LoxyKeys.ROOT_ENABLED, LoxyKeys.ROOT_AUTOGRANT,
            LoxyKeys.APPLY_MODE, LoxyKeys.HIDDEN_APPS, LoxyKeys.HOME_LOCK, LoxyKeys.LOCK_APP_1,
            LoxyKeys.LOCK_APP_2, LoxyKeys.NOTIF_FILTERS, LoxyKeys.ACTIVITY_LOG,
            LoxyKeys.EDGE_GESTURES, LoxyKeys.SETTINGS_LAYOUT, LoxyKeys.ISLAND_APPS,
            LoxyKeys.BOOT_FLOW, LoxyKeys.BOOTANIM_CHOICE, LoxyKeys.RESOLUTION,
            LoxyKeys.UI_SCALE,
            // 22 Oct: gestures are behaviour, not a look.
            LoxyKeys.BACK_TAP, LoxyKeys.BACK_TAP_SENSITIVITY, LoxyKeys.LIFT_TO_WAKE,
            LoxyKeys.LIFT_SENSITIVITY, LoxyKeys.DOUBLE_TAP_WAKE,
            WakeGestureController.DOUBLE_TAP_SUPPORT,
            // LoxyServices runtime state.
            ThemeController.WALL_APPLIED, ThemeController.WALL_ID,
        };
        for (String k : keys) NOT_LOOK.add(k);
    }

    private SavedThemes() {}

    /** True when a saved theme called {@code name} exists and was applied. */
    static boolean applyByName(ContentResolver cr, String name) {
        if (TextUtils.isEmpty(name)) return false;
        JSONObject keys = null;
        String raw = Settings.Secure.getString(cr, LoxyKeys.SAVED_THEMES);
        if (TextUtils.isEmpty(raw)) return false;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject t = arr.optJSONObject(i);
                if (t != null && name.equals(t.optString("name"))) {
                    keys = t.optJSONObject("keys");
                    break;
                }
            }
        } catch (JSONException e) {
            Log.w(TAG, "Invalid " + LoxyKeys.SAVED_THEMES, e);
            return false;
        }
        if (keys == null) return false;
        for (String k : currentLookKeys(cr)) {
            if (!keys.has(k)) Settings.Secure.putString(cr, k, null);
        }
        Iterator<String> it = keys.keys();
        while (it.hasNext()) {
            String k = it.next();
            if (OVERLAY.equals(k)) continue;
            if (!k.startsWith("loxy_") || NOT_LOOK.contains(k)) continue;
            Settings.Secure.putString(cr, k, keys.optString(k));
        }
        String overlay = keys.optString(OVERLAY, "");
        try {
            JSONObject o = TextUtils.isEmpty(overlay) ? new JSONObject() : new JSONObject(overlay);
            o.put("_applied_timestamp", System.currentTimeMillis());
            Settings.Secure.putString(cr, OVERLAY, o.toString());
        } catch (JSONException e) {
            Log.w(TAG, "overlay json", e);
        }
        return true;
    }

    /** Every stored loxy_* look key. */
    private static Set<String> currentLookKeys(ContentResolver cr) {
        Set<String> out = new HashSet<>();
        try (Cursor c = cr.query(Settings.Secure.CONTENT_URI,
                new String[] {Settings.NameValueTable.NAME, Settings.NameValueTable.VALUE},
                null, null, null)) {
            if (c != null) {
                while (c.moveToNext()) {
                    String k = c.getString(0);
                    if (k == null || !k.startsWith("loxy_") || c.getString(1) == null) continue;
                    if (NOT_LOOK.contains(k)) continue;
                    out.add(k);
                }
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "read secure settings", e);
        }
        return out;
    }
}
