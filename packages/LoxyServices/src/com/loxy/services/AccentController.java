/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.Log;

import com.loxy.common.LoxyKeys;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The Loxy accent colour (loxy_accent_color, blue by default, user decision 23 Oct) as the
 * system's dynamic colour seed.
 *
 * <p>Android 17 builds the dynamic colours in system_server (ThemeManagerService) from
 * THEME_CUSTOMIZATION_OVERLAY_PACKAGES. With an accent set, it is written there as a preset
 * colour (color_source "preset", so a new wallpaper does not replace it), with the theme style
 * (loxy_theme_style, VIBRANT by default: a vivid accent). With no accent (0 / "auto") the
 * colours follow the home wallpaper again.
 */
final class AccentController {
    private static final String TAG = "LoxyAccent";
    static final String KEY_STYLE = "loxy_theme_style";
    static final String DEFAULT_STYLE = "VIBRANT";
    private static final String P = "android.theme.customization.";

    private final ContentResolver mResolver;
    private final Handler mWorker;

    AccentController(Context context, Handler worker) {
        mResolver = context.getContentResolver();
        mWorker = worker;
    }

    void start() {
        ContentObserver o = new ContentObserver(mWorker) {
            @Override
            public void onChange(boolean selfChange) {
                apply();
            }
        };
        mResolver.registerContentObserver(Settings.Secure.getUriFor(LoxyKeys.ACCENT_COLOR),
                false, o, UserHandle.USER_ALL);
        mResolver.registerContentObserver(Settings.Secure.getUriFor(KEY_STYLE),
                false, o, UserHandle.USER_ALL);
        apply();
    }

    private int accent() {
        String v = Settings.Secure.getString(mResolver, LoxyKeys.ACCENT_COLOR);
        if (v == null || v.isEmpty() || "auto".equals(v)) return 0;
        try {
            return v.startsWith("#") ? android.graphics.Color.parseColor(v) : Integer.parseInt(v);
        } catch (RuntimeException e) {
            try {
                return (int) Long.parseLong(v, 16);
            } catch (RuntimeException ignored) {
                return 0;
            }
        }
    }

    private void apply() {
        final String key = Settings.Secure.THEME_CUSTOMIZATION_OVERLAY_PACKAGES;
        try {
            String raw = Settings.Secure.getString(mResolver, key);
            JSONObject json = (raw == null || raw.isEmpty()) ? new JSONObject() : new JSONObject(raw);
            String before = withoutTimestamp(json);
            int accent = accent();
            if (accent != 0) {
                String hex = String.format("%08X", accent | 0xFF000000);
                String style = Settings.Secure.getString(mResolver, KEY_STYLE);
                if (style == null || style.isEmpty()) style = DEFAULT_STYLE;
                json.put(P + "system_palette", hex);
                json.put(P + "accent_color", hex);
                json.put(P + "seed_color_list", new JSONArray().put(hex));
                json.put(P + "color_source", "preset");
                json.put(P + "theme_style", style);
            } else if ("preset".equals(json.optString(P + "color_source"))) {
                json.remove(P + "system_palette");
                json.remove(P + "accent_color");
                json.remove(P + "seed_color_list");
                json.put(P + "color_source", "home_wallpaper");
            }
            if (before.equals(withoutTimestamp(json))) return;
            json.put("_applied_timestamp", System.currentTimeMillis());
            Settings.Secure.putString(mResolver, key, json.toString());
            Log.i(TAG, "Dynamic colours: " + json);
        } catch (JSONException e) {
            Log.w(TAG, "Bad theme customization JSON", e);
        }
    }

    private static String withoutTimestamp(JSONObject json) throws JSONException {
        JSONObject copy = new JSONObject(json.toString());
        copy.remove("_applied_timestamp");
        return copy.toString();
    }
}
