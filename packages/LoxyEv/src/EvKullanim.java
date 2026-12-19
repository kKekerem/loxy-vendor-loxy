/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.anaekran;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Which apps the user opens from the home screen, and when: the real basis of the search's "Önerilen" row (like
 * Siri Suggestions, on the phone only). Each launch adds to the app's score with a two-week half-life, and to its
 * hour-of-day profile, so the morning's apps rise in the morning. Kept in a small file; nothing leaves the phone.
 */
public final class EvKullanim {

    private static final String DOSYA = "loxy_ev_kullanim";
    private static final double YARI_OMUR_GUN = 14.0;
    private static final int EN_FAZLA = 120;

    private static EvKullanim sTek;

    public static synchronized EvKullanim al(Context c) {
        if (sTek == null) sTek = new EvKullanim(c.getApplicationContext());
        return sTek;
    }

    private static final class Kayit {
        double puan;
        long son;
        final float[] saat = new float[24];
        int toplam;
    }

    private final Context c;
    private final Map<String, Kayit> mKayit = new HashMap<>();

    private EvKullanim(Context c) {
        this.c = c;
        oku();
    }

    /** The user opened [bilesen] (a flattened component) now. */
    public synchronized void acildi(String bilesen) {
        if (bilesen == null) return;
        long simdi = System.currentTimeMillis();
        Kayit k = mKayit.get(bilesen);
        if (k == null) {
            k = new Kayit();
            mKayit.put(bilesen, k);
        }
        k.puan = solmus(k, simdi) + 1.0;
        k.son = simdi;
        k.toplam++;
        int sa = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        // the hour and, a little, its neighbours (habits are not to the minute)
        k.saat[sa] += 1f;
        k.saat[(sa + 1) % 24] += 0.35f;
        k.saat[(sa + 23) % 24] += 0.35f;
        if (mKayit.size() > EN_FAZLA) budaa(simdi);
        yaz();
    }

    /** The app was removed: its history goes too. */
    public synchronized void unut(String bilesen) {
        if (mKayit.remove(bilesen) != null) yaz();
    }

    /**
     * Up to [n] apps for now, best first: the decayed score, weighted by how much this hour belongs to the app's
     * day, with a small bonus for the very last ones. Only apps in [var] count (installed ones).
     */
    public synchronized List<String> oneriler(int n, java.util.Set<String> var) {
        long simdi = System.currentTimeMillis();
        int sa = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        List<String> l = new ArrayList<>();
        final Map<String, Double> puan = new HashMap<>();
        for (Map.Entry<String, Kayit> e : mKayit.entrySet()) {
            if (var != null && !var.contains(e.getKey())) continue;
            Kayit k = e.getValue();
            double p = solmus(k, simdi);
            float toplamSaat = 0f;
            for (float f : k.saat) toplamSaat += f;
            double saatPayi = toplamSaat <= 0 ? 0 : k.saat[sa] / toplamSaat;
            double yeni = Math.max(0, 1.0 - (simdi - k.son) / (2.0 * 3600_000.0));
            puan.put(e.getKey(), p * (0.6 + 2.4 * saatPayi) + yeni * 0.8);
            l.add(e.getKey());
        }
        Collections.sort(l, (a, b) -> Double.compare(puan.get(b), puan.get(a)));
        return l.size() > n ? new ArrayList<>(l.subList(0, n)) : l;
    }

    /** Whether there is any history yet. */
    public synchronized boolean bos() {
        return mKayit.isEmpty();
    }

    /** How often [bilesen] was opened (search ranks frequent apps first among equals). */
    public synchronized double puan(String bilesen) {
        Kayit k = mKayit.get(bilesen);
        return k == null ? 0 : solmus(k, System.currentTimeMillis());
    }

    private static double solmus(Kayit k, long simdi) {
        double gun = Math.max(0, (simdi - k.son) / 86_400_000.0);
        return k.puan * Math.pow(0.5, gun / YARI_OMUR_GUN);
    }

    private void budaa(long simdi) {
        List<Map.Entry<String, Kayit>> l = new ArrayList<>(mKayit.entrySet());
        Collections.sort(l, (a, b) -> Double.compare(solmus(a.getValue(), simdi), solmus(b.getValue(), simdi)));
        for (int i = 0; i < l.size() - EN_FAZLA; i++) mKayit.remove(l.get(i).getKey());
    }

    private void oku() {
        SharedPreferences p = c.getSharedPreferences(DOSYA, Context.MODE_PRIVATE);
        String s = p.getString("v", null);
        if (s == null) return;
        try {
            JSONObject o = new JSONObject(s);
            JSONArray ad = o.names();
            if (ad == null) return;
            for (int i = 0; i < ad.length(); i++) {
                String b = ad.getString(i);
                JSONObject j = o.getJSONObject(b);
                Kayit k = new Kayit();
                k.puan = j.optDouble("p");
                k.son = j.optLong("s");
                k.toplam = j.optInt("t");
                JSONArray sa = j.optJSONArray("h");
                if (sa != null) for (int h = 0; h < 24 && h < sa.length(); h++) k.saat[h] = (float) sa.optDouble(h);
                mKayit.put(b, k);
            }
        } catch (JSONException e) {
            mKayit.clear();
        }
    }

    private void yaz() {
        JSONObject o = new JSONObject();
        try {
            for (Map.Entry<String, Kayit> e : mKayit.entrySet()) {
                Kayit k = e.getValue();
                JSONObject j = new JSONObject();
                j.put("p", k.puan);
                j.put("s", k.son);
                j.put("t", k.toplam);
                JSONArray sa = new JSONArray();
                for (float f : k.saat) sa.put(Math.round(f * 100) / 100.0);
                j.put("h", sa);
                o.put(e.getKey(), j);
            }
        } catch (JSONException e) {
            return;
        }
        c.getSharedPreferences(DOSYA, Context.MODE_PRIVATE).edit().putString("v", o.toString()).apply();
    }
}
