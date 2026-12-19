/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.kestirme;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * What the back taps do, as the user chose it: one action for two taps, one for three, the app for "Uygulama aç",
 * how sensitive the detection is, and whether it listens at all. One small file; Studio and (later) the system
 * read the same keys.
 */
public final class KestirmeAyari {

    private static final String DOSYA = "loxy_kestirme";

    public KestirmeEylemi ikiKez = KestirmeEylemi.FENER;
    public KestirmeEylemi ucKez = KestirmeEylemi.EKRAN_GORUNTUSU;
    public String ikiKezPaket;
    public String ucKezPaket;
    /** 0 = soft taps count, 1 = only firm ones. */
    public float duyarlilik = 0.5f;
    public boolean acik = true;

    public static KestirmeAyari oku(Context c) {
        SharedPreferences p = c.getSharedPreferences(DOSYA, Context.MODE_PRIVATE);
        KestirmeAyari a = new KestirmeAyari();
        a.ikiKez = eylem(p.getString("iki", null), a.ikiKez);
        a.ucKez = eylem(p.getString("uc", null), a.ucKez);
        a.ikiKezPaket = p.getString("iki_paket", null);
        a.ucKezPaket = p.getString("uc_paket", null);
        a.duyarlilik = p.getFloat("duyarlilik", a.duyarlilik);
        a.acik = p.getBoolean("acik", a.acik);
        return a;
    }

    public void yaz(Context c) {
        c.getSharedPreferences(DOSYA, Context.MODE_PRIVATE).edit().putString("iki", ikiKez.name())
                .putString("uc", ucKez.name()).putString("iki_paket", ikiKezPaket).putString("uc_paket", ucKezPaket)
                .putFloat("duyarlilik", duyarlilik).putBoolean("acik", acik).apply();
    }

    /** The action for [kez] taps. */
    public KestirmeEylemi eylem(int kez) {
        return kez >= 3 ? ucKez : ikiKez;
    }

    public String paket(int kez) {
        return kez >= 3 ? ucKezPaket : ikiKezPaket;
    }

    private static KestirmeEylemi eylem(String ad, KestirmeEylemi yedek) {
        if (ad == null) return yedek;
        try {
            return KestirmeEylemi.valueOf(ad);
        } catch (IllegalArgumentException e) {
            return yedek;
        }
    }
}
