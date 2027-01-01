/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.content.ContentResolver;
import android.database.Cursor;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * A saved theme (loxy_saved_themes = [{"name": "...", "keys": {"loxy_x": "value", ...}}]): the settings that make the
 * phone's look and the system's own theme overlays (font, icon shape, colours). Settings saves and applies them, the
 * shortcuts apply them.
 *
 * <p>What belongs to a look is listed here by name. Applying a theme clears the look settings it was saved without, and
 * until 23 Dec everything that was not on a list of exceptions counted as look: the saved lock screens, the notes of the
 * home screen's widget, the face that was taught and the update settings were cleared with it. The lock screen's layout
 * is not part of a theme, the lock screen gallery keeps it (with its wallpaper).
 *
 * <p>The glass is no setting but a file (421, {@link LoxyCam}): what the user has changed in it is saved among the keys as
 * "loxy_cam.section.name" and written back into the file.
 */
public final class LoxyThemes {
    private static final String TAG = "LoxyThemes";
    /** The overlays are stored among the theme's keys, under the name of their own setting. */
    /** Settings.Secure.THEME_CUSTOMIZATION_OVERLAY_PACKAGES, which this library's SDK does not show. */
    public static final String OVERLAY = "theme_customization_overlay_packages";

    private static final String[] GROUPS = {
        "loxy_edge_", "loxy_headsup_", "loxy_icon_", "loxy_island_", "loxy_kb_",
        "loxy_material_", "loxy_motion_", "loxy_notif_", "loxy_parallax_", "loxy_qs_", "loxy_sb_", "loxy_volume_",
    };
    private static final Set<String> SINGLE = Set.of(
            "loxy_accent_color", "loxy_alert_style", "loxy_aod_direct", "loxy_aod_style", "loxy_app_styles", "loxy_back_anim",
            "loxy_badge_style", "loxy_button_anim", "loxy_charge_anim", "loxy_charge_height", "loxy_check_style",
            "loxy_dock_style", "loxy_drawer_button", "loxy_drawer_layout", "loxy_face_anim", "loxy_folder_style",
            "loxy_fp_anim", "loxy_haptic_audio", "loxy_haptic_profile", "loxy_home_grid", "loxy_home_search",
            "loxy_led_flicker", "loxy_menu_style", "loxy_nav_pill", "loxy_power_style", "loxy_recents_style",
            "loxy_reduce_transparency", "loxy_screen_off_anim", "loxy_screen_on_anim", "loxy_settings_icon_tint",
            "loxy_shade_anim", "loxy_slider_style", "loxy_sound_theme", "loxy_switch_color", "loxy_switch_style",
            "loxy_theme_mode", "loxy_theme_style", "loxy_unlock_anim", "loxy_unlock_clock",
            "loxy_unlock_effect", "loxy_wall_dim", "loxy_wall_effect", "loxy_wall_flow", "loxy_wall_pair",
            "loxy_wall_parallax", "loxy_wall_tilt", "loxy_widget_shape");
    /** Behaviour, data and state whose names begin like a group's. */
    private static final Set<String> OTHER = Set.of(
            "loxy_edge_gestures", "loxy_island_apps", "loxy_island_visible", "loxy_kb_keymap", "loxy_notif_filters",
            "loxy_notif_grouping");

    private LoxyThemes() {}

    /** Whether the setting [key] is part of the phone's look. */
    public static boolean isLook(String key) {
        if (key == null || OTHER.contains(key)) return false;
        if (SINGLE.contains(key)) return true;
        for (String group : GROUPS) {
            if (key.startsWith(group)) return true;
        }
        return false;
    }

    /** The look of the phone as it is now, the "keys" of a theme. */
    public static JSONObject current(ContentResolver cr) {
        JSONObject out = new JSONObject();
        try (Cursor c = cr.query(Settings.Secure.CONTENT_URI,
                new String[] {Settings.NameValueTable.NAME, Settings.NameValueTable.VALUE}, null, null, null)) {
            while (c != null && c.moveToNext()) {
                String value = c.getString(1);
                if (value != null && isLook(c.getString(0))) out.put(c.getString(0), value);
            }
            for (Map.Entry<String, String> e : LoxyCam.own().entrySet()) out.put(LoxyCam.KEY + e.getKey(), e.getValue());
            for (Map.Entry<String, String> e : LoxyColorTheme.now().values().entrySet()) out.put(LoxyColorTheme.KEY + e.getKey(), e.getValue());
            String overlay = Settings.Secure.getString(cr, OVERLAY);
            if (!TextUtils.isEmpty(overlay)) out.put(OVERLAY, overlay);
        } catch (JSONException | RuntimeException e) {
            Log.w(TAG, "Look not read", e);
        }
        return out;
    }

    /** Gives the phone the look [keys]; what the theme was saved without goes back to its default. */
    public static void apply(ContentResolver cr, JSONObject keys) {
        try {
            // a theme from before the glass had its file
            LoxyCamOld.adopt(keys);
        } catch (JSONException e) {
            Log.w(TAG, "Glass of an older theme not read", e);
        }
        Map<String, String> glass = new HashMap<>();
        for (String k : LoxyCam.own().keySet()) glass.put(k, null);
        for (Iterator<String> it = keys.keys(); it.hasNext(); ) {
            String k = it.next();
            if (LoxyCam.isKey(k)) glass.put(k.substring(LoxyCam.KEY.length()), keys.optString(k));
        }
        if (!glass.isEmpty() && !LoxyCam.put(cr, glass)) Log.w(TAG, "Glass of the theme not written");
        for (Iterator<String> it = current(cr).keys(); it.hasNext(); ) {
            String k = it.next();
            if (!keys.has(k) && isLook(k)) Settings.Secure.putString(cr, k, null);
        }
        for (Iterator<String> it = keys.keys(); it.hasNext(); ) {
            String k = it.next();
            if (isLook(k)) Settings.Secure.putString(cr, k, keys.optString(k));
        }
        // item 424: the colours the user gave the phone; a look saved without any has the phone's own
        Map<String, String> colors = new LinkedHashMap<>();
        for (Iterator<String> it = keys.keys(); it.hasNext(); ) {
            String k = it.next();
            if (k.startsWith(LoxyColorTheme.KEY)) colors.put(k.substring(LoxyColorTheme.KEY.length()), keys.optString(k));
        }
        if (!colors.equals(LoxyColorTheme.now().values()) && !LoxyColorTheme.of(colors).save(cr)) {
            Log.w(TAG, "Colours of the theme not written");
        }
        // Roboto Flex is no longer one of the fonts (item 288)
        String overlay = keys.optString(OVERLAY, "").replace("com.loxy.overlay.font.flex", "com.loxy.overlay.font.round");
        try {
            JSONObject o = TextUtils.isEmpty(overlay) ? new JSONObject() : new JSONObject(overlay);
            // a new time makes SystemUI apply the font, the shape and the colours again
            o.put("_applied_timestamp", System.currentTimeMillis());
            Settings.Secure.putString(cr, OVERLAY, o.toString());
        } catch (JSONException e) {
            Log.w(TAG, "Overlays of the theme not applied", e);
        }
    }

    /** Applies the saved theme called [name]; false when there is none. */
    public static boolean applyByName(ContentResolver cr, String name) {
        String raw = Settings.Secure.getString(cr, LoxyKeys.SAVED_THEMES);
        if (TextUtils.isEmpty(name) || TextUtils.isEmpty(raw)) return false;
        try {
            JSONArray all = new JSONArray(raw);
            for (int i = 0; i < all.length(); i++) {
                JSONObject t = all.optJSONObject(i);
                if (t == null || !name.equals(t.optString("name")) || t.optJSONObject("keys") == null) continue;
                apply(cr, t.optJSONObject("keys"));
                return true;
            }
        } catch (JSONException e) {
            Log.w(TAG, "Saved themes unreadable", e);
        }
        return false;
    }
}
