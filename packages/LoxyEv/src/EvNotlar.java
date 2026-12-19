/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.anaekran;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The user's own notes for the notes widget: a short list kept on the phone, written and ticked from the home
 * screen (the widget's sheet). Nothing is pre-filled: an empty list shows "Not ekle".
 */
public final class EvNotlar extends EvVeri.EvKaynak {

    /** One note. */
    public static final class Not {
        public String metin;
        public boolean tamam;
        public long zaman;
        public long kimlik;
    }

    private static final String DOSYA = "loxy_ev_notlar";
    private static final int EN_FAZLA = 50;
    private final List<Not> mListe = new ArrayList<>();
    private boolean mOkundu;

    EvNotlar(EvVeri v) {
        super(v);
    }

    @Override
    void basla() {
        oku();
        degisti();
    }

    @Override
    void dur() {
    }

    /** The notes, open ones first (newest first), then the ticked ones. */
    public synchronized List<Not> liste() {
        oku();
        List<Not> l = new ArrayList<>(mListe);
        Collections.sort(l, (a, b) -> {
            if (a.tamam != b.tamam) return a.tamam ? 1 : -1;
            return Long.compare(b.zaman, a.zaman);
        });
        return l;
    }

    /** How many are still open. */
    public synchronized int acik() {
        oku();
        int n = 0;
        for (Not x : mListe) if (!x.tamam) n++;
        return n;
    }

    public synchronized Not ekle(String metin) {
        oku();
        String t = metin == null ? "" : metin.trim();
        if (t.isEmpty()) return null;
        Not n = new Not();
        n.metin = t.length() > 240 ? t.substring(0, 240) : t;
        n.zaman = System.currentTimeMillis();
        n.kimlik = n.zaman ^ (long) t.hashCode() << 20;
        mListe.add(n);
        while (mListe.size() > EN_FAZLA) mListe.remove(enEskiTamam());
        yaz();
        degisti();
        return n;
    }

    public synchronized void degistir(long kimlik, String metin) {
        oku();
        for (Not n : mListe) {
            if (n.kimlik == kimlik) {
                String t = metin == null ? "" : metin.trim();
                if (t.isEmpty()) {
                    mListe.remove(n);
                } else {
                    n.metin = t;
                }
                break;
            }
        }
        yaz();
        degisti();
    }

    public synchronized void isaretle(long kimlik, boolean tamam) {
        oku();
        for (Not n : mListe) {
            if (n.kimlik == kimlik) {
                n.tamam = tamam;
                break;
            }
        }
        yaz();
        degisti();
    }

    public synchronized void sil(long kimlik) {
        oku();
        for (int i = 0; i < mListe.size(); i++) {
            if (mListe.get(i).kimlik == kimlik) {
                mListe.remove(i);
                break;
            }
        }
        yaz();
        degisti();
    }

    /** Drops every ticked note. */
    public synchronized void tamamlananlariSil() {
        oku();
        for (int i = mListe.size() - 1; i >= 0; i--) if (mListe.get(i).tamam) mListe.remove(i);
        yaz();
        degisti();
    }

    private int enEskiTamam() {
        int en = 0;
        long z = Long.MAX_VALUE;
        for (int i = 0; i < mListe.size(); i++) {
            Not n = mListe.get(i);
            long k = n.tamam ? n.zaman - Long.MAX_VALUE / 2 : n.zaman;
            if (k < z) {
                z = k;
                en = i;
            }
        }
        return en;
    }

    private void oku() {
        if (mOkundu) return;
        mOkundu = true;
        mListe.clear();
        String s = tercih().getString("liste", null);
        if (s == null) return;
        try {
            JSONArray a = new JSONArray(s);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Not n = new Not();
                n.metin = o.getString("m");
                n.tamam = o.optBoolean("t");
                n.zaman = o.optLong("z");
                n.kimlik = o.optLong("k", n.zaman);
                mListe.add(n);
            }
        } catch (JSONException e) {
            // a broken store starts over empty rather than showing half of it
            mListe.clear();
        }
    }

    private void yaz() {
        JSONArray a = new JSONArray();
        try {
            for (Not n : mListe) {
                JSONObject o = new JSONObject();
                o.put("m", n.metin);
                o.put("t", n.tamam);
                o.put("z", n.zaman);
                o.put("k", n.kimlik);
                a.put(o);
            }
        } catch (JSONException e) {
            return;
        }
        tercih().edit().putString("liste", a.toString()).apply();
    }

    private SharedPreferences tercih() {
        return c.getSharedPreferences(DOSYA, android.content.Context.MODE_PRIVATE);
    }
}
