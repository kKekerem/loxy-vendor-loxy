/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services.guncelleme;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * The channel's signed list (kanal/&lt;kanal&gt;/bildirim.json, signature in bildirim.json.imza): every system, feature
 * and app update on offer. Format 1:
 * <pre>
 * { "bicim": 1, "sira": 12,
 *   "sistem":   [ { "cihaz": "begonia", "yapi": 1765900000, "taban": 0, "dokunur": ["system"], "yama": "2026-12-05", ...ortak } ],
 *   "ozellik":  [ { "kimlik": "loxy-sesler", "surum": 3, "en_az_yapi": 1765800000, ...ortak } ],
 *   "uygulama": [ { "paket": "com.loxy.ev", "surum": 45, "imza_sha256": "ab12…", "en_az_yapi": 0, ...ortak } ] }
 * ortak = "baslik", "notlar", "dosya" (path under the server), "boyut" (bytes), "sha256" (hex)
 * </pre>
 * "sira" only ever grows (a device refuses an older list than one it has seen: no replay of old updates). "yapi" and
 * "taban" are build times (ro.build.date.utc): a system package is offered when it is newer than the running build and,
 * if it is incremental (taban ≠ 0), only on exactly that base build.
 */
final class GuncellemeBildirimi {

    static final int TUR_SISTEM = 0;
    static final int TUR_OZELLIK = 1;
    static final int TUR_UYGULAMA = 2;

    private static final Pattern SHA256 = Pattern.compile("[0-9a-f]{64}");
    private static final Pattern YOL = Pattern.compile("dosya/[A-Za-z0-9._/-]+");
    private static final Pattern KIMLIK = Pattern.compile("[A-Za-z0-9._-]{1,128}");

    /** One update on offer. */
    static final class Oge {
        int tur;
        /** Package name, feature id, or the device for a system package. */
        String kimlik;
        /** versionCode, feature version, or the system package's build time. */
        long surum;
        /** System: base build time of an incremental package (0 = full package). */
        long taban;
        /** Oldest build (time) that may take it (0 = any). */
        long enAzYapi;
        String baslik;
        String notlar;
        String dosya;
        long boyut;
        String sha256;
        /** App: SHA-256 of its signing certificate (hex), checked before installing. */
        String imzaSha256;
        /** System: the date of its security patch as Android writes it ("2026-12-05"); null when the list does not say. */
        String yama;
        /** System: the partitions the package writes. */
        String[] dokunur = new String[0];

        /** Stable key of this exact update (state, downloads). */
        String anahtar() {
            return tur + ":" + kimlik + ":" + surum;
        }
    }

    final int bicim;
    final long sira;
    final List<Oge> ogeler = new ArrayList<>();

    private GuncellemeBildirimi(int bicim, long sira) {
        this.bicim = bicim;
        this.sira = sira;
    }

    static GuncellemeBildirimi coz(byte[] veri) throws JSONException {
        JSONObject j = new JSONObject(new String(veri, StandardCharsets.UTF_8));
        int bicim = j.getInt("bicim");
        if (bicim != 1) throw new JSONException("bilinmeyen biçim " + bicim);
        GuncellemeBildirimi b = new GuncellemeBildirimi(bicim, j.getLong("sira"));
        oku(b, j.optJSONArray("sistem"), TUR_SISTEM);
        oku(b, j.optJSONArray("ozellik"), TUR_OZELLIK);
        oku(b, j.optJSONArray("uygulama"), TUR_UYGULAMA);
        return b;
    }

    private static void oku(GuncellemeBildirimi b, JSONArray a, int tur) throws JSONException {
        if (a == null) return;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            Oge g = new Oge();
            g.tur = tur;
            switch (tur) {
                case TUR_SISTEM:
                    g.kimlik = o.getString("cihaz");
                    g.surum = o.getLong("yapi");
                    g.taban = o.optLong("taban", 0);
                    g.yama = o.has("yama") ? o.getString("yama") : null;
                    JSONArray d = o.getJSONArray("dokunur");
                    g.dokunur = new String[d.length()];
                    for (int k = 0; k < d.length(); k++) g.dokunur[k] = d.getString(k);
                    break;
                case TUR_OZELLIK:
                    g.kimlik = o.getString("kimlik");
                    g.surum = o.getLong("surum");
                    break;
                default:
                    g.kimlik = o.getString("paket");
                    g.surum = o.getLong("surum");
                    g.imzaSha256 = o.getString("imza_sha256").toLowerCase();
                    if (!SHA256.matcher(g.imzaSha256).matches()) throw new JSONException("imza_sha256");
                    break;
            }
            g.enAzYapi = o.optLong("en_az_yapi", 0);
            g.baslik = o.getString("baslik");
            g.notlar = o.optString("notlar", "");
            g.dosya = o.getString("dosya");
            g.boyut = o.getLong("boyut");
            g.sha256 = o.getString("sha256").toLowerCase();
            // nothing in a list reaches outside the server's file area or into odd names
            if (!KIMLIK.matcher(g.kimlik).matches()) throw new JSONException("kimlik");
            if (!YOL.matcher(g.dosya).matches() || g.dosya.contains("..")) throw new JSONException("dosya");
            if (!SHA256.matcher(g.sha256).matches()) throw new JSONException("sha256");
            if (g.boyut <= 0) throw new JSONException("boyut");
            b.ogeler.add(g);
        }
    }
}
