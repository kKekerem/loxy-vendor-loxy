/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.content.ContentResolver;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Reads and writes the lock screen / AOD layout document (LOXY_KILIT_AOD_DUZENLEYICI.md
 * §9.1). The document lives in LoxyServices (LayoutProvider, device protected storage so the
 * lock screen has it before the first unlock); callers need com.loxy.permission.LAYOUT
 * (signature). Observe {@link #URI} for changes.
 */
public final class LoxyCanvasStore {
    private LoxyCanvasStore() {}

    private static final String TAG = "LoxyCanvasStore";
    public static final String AUTHORITY = "com.loxy.services.layout";
    public static final Uri URI = Uri.parse("content://" + AUTHORITY + "/document");
    public static final String PERMISSION = "com.loxy.permission.LAYOUT";
    public static final String METHOD_GET = "get";
    public static final String METHOD_PUT = "put";
    public static final String EXTRA_JSON = "json";

    /** The current layout; the default one if the provider is not there (never throws). */
    public static LoxyCanvasLayout read(ContentResolver cr) {
        try {
            Bundle b = cr.call(URI, METHOD_GET, null, null);
            return LoxyCanvasLayout.parse(b != null ? b.getString(EXTRA_JSON) : null);
        } catch (RuntimeException e) {
            Log.w(TAG, "Layout unavailable, using the default", e);
            return LoxyCanvasLayout.defaults();
        }
    }

    /** Stores {@code layout} (validated by the provider); false if it could not. */
    public static boolean write(ContentResolver cr, LoxyCanvasLayout layout) {
        try {
            cr.call(URI, METHOD_PUT, layout.toJson(), null);
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "Layout not stored", e);
            return false;
        }
    }

    /**
     * Writes what SystemUI still reads from the old keys: the first lock screen clock's face
     * (loxy_clock_style + lock_screen_custom_clock_face, as ClockRegistry reads it) and depth,
     * and the notification look. Only keys that differ are written. The document is the one
     * place these are set (LOXY_YAPILACAKLAR_1111.md item 105).
     */
    public static void mirrorLegacy(ContentResolver cr, LoxyCanvasLayout l) {
        try {
            LoxyCanvasLayout.Element clock = first(l, LoxyCanvasLayout.LOCK,
                    LoxyCanvasLayout.CLOCK);
            LoxyCanvasLayout.Element notif = first(l, LoxyCanvasLayout.LOCK,
                    LoxyCanvasLayout.NOTIFICATIONS);
            // Item 116: the Loxy clock while the document has a clock (its look is the
            // document's); an old face id must not choose another clock past the editor.
            String face = clock != null ? "LOXY_GLASS" : "";
            if (!face.isEmpty() && !face.equals(Settings.Secure.getString(cr,
                    LoxyKeys.CLOCK_STYLE))) {
                Settings.Secure.putString(cr, LoxyKeys.CLOCK_STYLE, face);
                JSONObject json = new JSONObject();
                json.put("clockId", face);
                json.put("_applied_timestamp", System.currentTimeMillis());
                Settings.Secure.putString(cr, CLOCK_FACE_KEY, json.toString());
                Log.i(TAG, "Lock screen face from the document: " + face);
            }
            if (clock != null && clock.props.has("depth")) {
                int depth = clock.props.optBoolean("depth", true) ? 1 : 0;
                if (LoxyKeys.getInt(cr, LoxyKeys.CLOCK_DEPTH, -1) != depth) {
                    Settings.Secure.putInt(cr, LoxyKeys.CLOCK_DEPTH, depth);
                }
            }
            String mode = notif != null ? notif.props.optString("mode", "") : "";
            if (!mode.isEmpty()) {
                String legacy = "icons".equals(mode) ? "compact" : mode;
                if (!legacy.equals(Settings.Secure.getString(cr, LoxyKeys.LOCK_NOTIF_MODE))) {
                    Settings.Secure.putString(cr, LoxyKeys.LOCK_NOTIF_MODE, legacy);
                }
            }
        } catch (JSONException | RuntimeException e) {
            Log.w(TAG, "Old keys not written", e);
        }
    }

    private static final String CLOCK_FACE_KEY = "lock_screen_custom_clock_face";

    /**
     * The first document, built once from the settings the editor replaces (§10): the clock
     * keys, the LED animation, the two lock shortcuts and the notification look. No template.
     */
    public static LoxyCanvasLayout migrate(ContentResolver cr) {
        LoxyCanvasLayout l = LoxyCanvasLayout.defaults();
        try {
            LoxyCanvasLayout.Element clock = first(l, LoxyCanvasLayout.LOCK,
                    LoxyCanvasLayout.CLOCK);
            if (clock != null) {
                JSONObject p = clock.props;
                p.put("face", str(cr, LoxyKeys.CLOCK_STYLE, "LOXY_GLASS"));
                p.put("glass", LoxyKeys.getInt(cr, LoxyKeys.CLOCK_GLASS, 1) != 0);
                p.put("depth", LoxyKeys.getInt(cr, LoxyKeys.CLOCK_DEPTH, 1) != 0);
                p.put("weight", LoxyKeys.getInt(cr, LoxyKeys.CLOCK_WEIGHT, 650));
                p.put("color", LoxyKeys.getInt(cr, LoxyKeys.CLOCK_COLOR, 0));
                p.put("height", LoxyKeys.getInt(cr, LoxyKeys.CLOCK_HEIGHT, 100));
                p.put("width", LoxyKeys.getInt(cr, LoxyKeys.CLOCK_WIDTH, 75));
                p.put("frost", LoxyKeys.getInt(cr, LoxyKeys.CLOCK_FROST, 18));
                clock.alpha = LoxyKeys.getInt(cr, LoxyKeys.CLOCK_ALPHA, 92) / 100f;
                String pos = str(cr, LoxyKeys.CLOCK_POSITION, "top");
                if ("center".equals(pos)) clock.row = 4;
                if ("bottom".equals(pos)) clock.row = 7;
                for (LoxyCanvasLayout.Element e : l.canvas(LoxyCanvasLayout.AOD)) {
                    if (LoxyCanvasLayout.CLOCK.equals(e.type)) {
                        e.props = new JSONObject(p.toString());
                        e.props.put("glass", false);
                    }
                }
            }
            LoxyCanvasLayout.Element notif = first(l, LoxyCanvasLayout.LOCK,
                    LoxyCanvasLayout.NOTIFICATIONS);
            if (notif != null) {
                notif.props.put("mode", str(cr, LoxyKeys.LOCK_NOTIF_MODE, "list"));
            }
            LoxyLedAnimation anim = LoxyLedAnimation.read(cr);
            if (anim != null && !anim.frames.isEmpty()) {
                LoxyCanvasLayout.Element led = l.add(LoxyCanvasLayout.AOD, LoxyCanvasLayout.LED);
                if (led != null) {
                    int n = anim.size;
                    JSONArray frames = new JSONArray();
                    for (boolean[] f : anim.frames) {
                        byte[] lv = LoxyLedFrames.empty(n, n);
                        for (int i = 0; i < lv.length && i < f.length; i++) {
                            lv[i] = f[i] ? (byte) LoxyLedFrames.LEVELS : LoxyLedFrames.OFF;
                        }
                        frames.put(LoxyLedFrames.encode(lv));
                    }
                    led.props.put("cols", n).put("rows", n).put("frames", frames)
                            .put("fps", LoxyKeys.getInt(cr, LoxyKeys.LED_MATRIX_FPS, 4))
                            .put("flicker", LoxyKeys.getInt(cr, LoxyKeys.LED_MATRIX_FLICKER, 1)
                                    != 0)
                            .put("shape", "round").put("color", "#FFFFFF");
                    led.w = 2;
                    led.h = 2;
                    l.place(LoxyCanvasLayout.AOD, led.id, 2, 6, 2, 2);
                }
            }
            String[] apps = {str(cr, LoxyKeys.LOCK_APP_1, ""), str(cr, LoxyKeys.LOCK_APP_2, "")};
            for (int i = 0; i < apps.length; i++) {
                if (apps[i].isEmpty()) continue;
                LoxyCanvasLayout.Element s = l.add(LoxyCanvasLayout.LOCK,
                        LoxyCanvasLayout.SHORTCUT);
                if (s == null) continue;
                s.props.put("action", "app").put("target", apps[i]);
                l.place(LoxyCanvasLayout.LOCK, s.id, i == 0 ? 0 : LoxyCanvasLayout.COLS - 1,
                        LoxyCanvasLayout.ROWS - 1, 1, 1);
            }
        } catch (JSONException | RuntimeException e) {
            Log.w(TAG, "Migration partly failed, keeping what was built", e);
        }
        l.validate(LoxyCanvasLayout.LOCK);
        l.validate(LoxyCanvasLayout.AOD);
        return l;
    }

    private static LoxyCanvasLayout.Element first(LoxyCanvasLayout l, String canvas,
            String type) {
        for (LoxyCanvasLayout.Element e : l.canvas(canvas)) {
            if (e.type.equals(type)) return e;
        }
        return null;
    }

    private static String str(ContentResolver cr, String key, String def) {
        String v = Settings.Secure.getString(cr, key);
        return v == null || v.isEmpty() ? def : v;
    }
}
