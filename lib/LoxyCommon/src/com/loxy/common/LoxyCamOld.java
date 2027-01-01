/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.content.ContentResolver;
import android.database.Cursor;
import android.provider.Settings;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Item 421: brings what was set before the glass file existed (loxy_cam_*, loxy_ground_* and the rows before those, each a
 * setting of its own) into it: on a phone once, and in a theme that was saved then. Which part is which kind, and the grounds
 * of the panel and the drawer, mean the same as before. The numbers of the old lens do not, the glass has other ones now:
 * they are dropped.
 */
public final class LoxyCamOld {
    private static final String TAG = "LoxyCamOld";
    private static final String GLASS = "loxy_cam_";
    private static final String PLACE = "loxy_cam_yer_";
    private static final String GROUND = "loxy_ground_";
    private static final String BLUR = "loxy_glass_blur";
    private static final String TINT = "loxy_glass_tint";
    private static final String DENSITY = "loxy_glass_liquid";
    private static final String TRANSLUCENT = "loxy_translucent";
    private static final String[] SURFACES = {LoxyMaterial.SHADE, LoxyMaterial.DRAWER};

    private LoxyCamOld() { }

    private static boolean isOld(String key) {
        if (key == null || LoxyCam.CHANGED.equals(key)) return false;
        for (String surface : SURFACES) if (key.equals(LoxyKeys.MATERIAL_PREFIX + surface)) return true;
        return key.startsWith(GLASS) || key.startsWith(GROUND) || key.equals(BLUR) || key.equals(TINT)
                || key.equals(DENSITY) || key.equals(TRANSLUCENT);
    }

    /** The phone's own settings. Costs one query when there is nothing to do. */
    public static void adopt(ContentResolver cr) {
        final Map<String, String> old = new HashMap<>();
        try (Cursor c = cr.query(Settings.Secure.CONTENT_URI,
                new String[] {Settings.NameValueTable.NAME, Settings.NameValueTable.VALUE}, null, null, null)) {
            while (c != null && c.moveToNext()) if (isOld(c.getString(0))) old.put(c.getString(0), c.getString(1));
        } catch (RuntimeException e) {
            Log.w(TAG, "older glass settings", e);
            return;
        }
        if (old.isEmpty()) return;
        final Map<String, String> fresh = translate(old);
        // what stands in the file already was chosen later
        fresh.keySet().removeAll(LoxyCam.own().keySet());
        if (!fresh.isEmpty() && !LoxyCam.put(cr, fresh)) return;
        for (String key : old.keySet()) Settings.Secure.putString(cr, key, null);
    }

    /** A saved theme. */
    static void adopt(JSONObject keys) throws JSONException {
        final Map<String, String> old = new HashMap<>();
        final List<String> names = new ArrayList<>();
        for (Iterator<String> it = keys.keys(); it.hasNext(); ) {
            final String k = it.next();
            if (isOld(k)) names.add(k);
        }
        for (String k : names) {
            old.put(k, keys.optString(k));
            keys.remove(k);
        }
        for (Map.Entry<String, String> e : translate(old).entrySet()) keys.put(LoxyCam.KEY + e.getKey(), e.getValue());
    }

    /** Names and values as they are in the file. */
    private static Map<String, String> translate(Map<String, String> old) {
        final Map<String, String> out = new LinkedHashMap<>();
        for (String place : LoxyCam.parts("tur")) {
            final int kind = number(old, PLACE + place, -1, LoxyCam.HEAVY);
            if (kind >= 0) out.put("parca." + place + ".tur", LoxyCam.kindName(kind));
        }
        for (String surface : SURFACES) {
            final String at = LoxyGround.key(surface, "").substring(LoxyCam.KEY.length());
            final String key = GROUND + surface;
            final int kind = number(old, key, -1, LoxyCam.HEAVY);
            if (kind >= 0) out.put(at + LoxyGround.KIND, LoxyCam.kindName(kind));
            percent(out, at + LoxyGround.THROUGH, number(old, key + "_through", -1, 100));
            percent(out, at + LoxyGround.THROUGH_SOLID, number(old, key + "_through_solid", -1, 100));
            final String color = old.get(key + "_color");
            if (color != null && !color.trim().isEmpty()) out.put(at + LoxyGround.COLOR, color.trim());
            if (kind < 0) before(old, surface, at, out);
        }
        return out;
    }

    /** The look the rows before those gave (material, density, blur, tint). */
    private static void before(Map<String, String> old, String surface, String at, Map<String, String> out) {
        final int material = number(old, LoxyKeys.MATERIAL_PREFIX + surface, -1, LoxyMaterial.GLASS);
        switch (material) {
            case LoxyMaterial.OPAQUE:
                out.put(at + LoxyGround.KIND, LoxyCam.kindName(LoxyCam.NONE));
                break;
            case LoxyMaterial.TRANSLUCENT:
                out.put(at + LoxyGround.KIND, LoxyCam.kindName(LoxyCam.NONE));
                percent(out, at + LoxyGround.THROUGH_SOLID, 100 - number(old, TRANSLUCENT, 72, 100));
                break;
            case LoxyMaterial.TRANSPARENT:
                out.put(at + LoxyGround.KIND, LoxyCam.kindName(LoxyCam.CLEAR));
                percent(out, at + LoxyGround.THROUGH, 100);
                break;
            default:
                // glass: as every phone has it now
                break;
        }
    }

    private static void percent(Map<String, String> out, String name, int value) {
        if (value >= 0) out.put(name, String.valueOf(value));
    }

    private static int number(Map<String, String> v, String key, int def, int max) {
        final String s = v.get(key);
        if (s == null || s.trim().isEmpty()) return def;
        try {
            return Math.max(0, Math.min(max, Math.round(Float.parseFloat(s.trim()))));
        } catch (NumberFormatException e) {
            return def;
        }
    }
}
