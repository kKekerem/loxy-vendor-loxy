/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import com.loxy.common.LoxyLiquidGlass;

import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Every setting of THE glass, for the user (10 Dec 17:50: "kullanıcı her şeyi loxy ui den özelleştirebilecek. sıvı
 * camın kalınlığını kenarındaki şeriti bluru her ama her şeyi"; Anayasa Madde 72.5).
 *
 * <p>Each {@link Ozellik} is one knob with its range and Apple's default. A knob the user never touched follows the
 * selected preset ({@link ParcaCam.Hazir}); a touched one overrides it everywhere. The values live in one place for
 * the whole phone: Loxy Stüdyo holds them (its preferences, served by {@code com.loxy.studio.cam}); every other
 * Loxy process (Loxy Ev, later SystemUI and Settings) reads them from there and follows changes at once. When Loxy
 * UI moves into the system the store moves to LoxyServices; the knobs stay the same.
 */
public final class ParcaCamAyar {

    /** One knob: preference key, Turkish label, unit shown, range, and how it lands in the glass parameters. */
    public enum Ozellik {
        CESIT("cesit", "Çeşit (0 normal, 1 şeffaf)", "", 0f, 1f, 1f, 1),
        KALINLIK("kalinlik", "Kalınlık (kenarın eni)", "dp", 4f, 32f, 1f, 1),
        KIRILMA("kirilma", "Kırılma", "dp", 0f, 40f, 1f, 1),
        BULANIKLIK("bulaniklik", "Bulanıklık", "", 0f, 1f, 0.01f, 100),
        SERIT("serit", "Kenar şeridi (ışık)", "", 0f, 2f, 0.01f, 100),
        AYRISMA("ayrisma", "Renk ayrışması", "", 0f, 1.5f, 0.01f, 100),
        PARLAMA("parlama", "Parlak vurgu", "", 0f, 1f, 0.01f, 100),
        DOYGUNLUK("doygunluk", "Arkadaki renklerin canlılığı", "", 0.6f, 1.8f, 0.01f, 100),
        BUYUTME("buyutme", "Ortadaki büyütme", "", 0f, 0.12f, 0.005f, 1000),
        DERINLIK("derinlik", "Derinlik (kenar gölgesi)", "", 0f, 2f, 0.01f, 100),
        AYDINLIK("aydinlik", "Aydınlatma", "", -0.1f, 0.15f, 0.005f, 1000),
        TON("ton", "Ton (camın kendi rengi)", "%", 0f, 40f, 1f, 1),
        GOLGE("golge", "Gölge", "%", 0f, 50f, 1f, 1),
        ISIK_ACI("isik", "Işığın geldiği yön", "°", 0f, 360f, 5f, 1),
        CANLILIK("canlilik", "Renkli camda canlılık", "", 0f, 1f, 0.01f, 100);

        public final String anahtar;
        public final String ad;
        public final String birim;
        public final float enAz;
        public final float enCok;
        public final float adim;
        /** The system setting holds an integer: the value times this. */
        public final int olcek;

        /** The system setting (Settings.Secure, written by Loxy UI in the system Settings app). */
        public String sistemAnahtari() {
            return SISTEM_ON_EK + anahtar;
        }

        Ozellik(String anahtar, String ad, String birim, float enAz, float enCok, float adim, int olcek) {
            this.olcek = olcek;
            this.anahtar = anahtar;
            this.ad = ad;
            this.birim = birim;
            this.enAz = enAz;
            this.enCok = enCok;
            this.adim = adim;
        }
    }

    public interface Dinleyici {
        void camAyariDegisti();
    }

    public static final String SAGLAYICI = "com.loxy.studio.cam";
    public static final Uri URI = Uri.parse("content://" + SAGLAYICI + "/ayar");
    static final String TERCIH = "loxy_cam_ayar";
    /** Prefix of the system settings (Settings.Secure) Loxy UI writes: loxy_cam_kalinlik, loxy_cam_hazir... */
    public static final String SISTEM_ON_EK = "loxy_cam_";
    /** The system's values (NaN = not set there); they win over the local ones. */
    private static final float[] sSistemDeger = new float[Ozellik.values().length];
    private static volatile String sSistemHazir;

    /** NaN = not set by the user (the preset decides). */
    private static final float[] sDeger = new float[Ozellik.values().length];
    private static final CopyOnWriteArrayList<Dinleyici> sDinleyiciler = new CopyOnWriteArrayList<>();
    private static volatile boolean sBagli;
    private static volatile String sHazir;

    static {
        java.util.Arrays.fill(sDeger, Float.NaN);
        java.util.Arrays.fill(sSistemDeger, Float.NaN);
    }

    private ParcaCamAyar() {
    }

    // ------------------------------------------------------------------ reading and following

    /**
     * Loads the settings into this process and follows their changes (call once from an Application/Activity;
     * cheap to repeat). In Stüdyo the preferences are its own; elsewhere they come from Stüdyo's provider.
     */
    public static void bagla(Context c) {
        if (sBagli) return;
        sBagli = true;
        Context app = c.getApplicationContext();
        // the system's Loxy UI (Settings → Loxy UI → Malzemeler → Sıvı cam): read by every process, followed live
        sistemOku(app);
        try {
            ContentObserver o = new ContentObserver(new Handler(Looper.getMainLooper())) {
                @Override
                public void onChange(boolean kendi) {
                    sistemOku(app);
                    yay();
                }
            };
            for (Ozellik oz : Ozellik.values()) {
                app.getContentResolver().registerContentObserver(
                        android.provider.Settings.Secure.getUriFor(oz.sistemAnahtari()), false, o);
            }
            app.getContentResolver().registerContentObserver(
                    android.provider.Settings.Secure.getUriFor(SISTEM_ON_EK + "hazir"), false, o);
        } catch (RuntimeException e) {
            // not readable here: the local values alone
        }
        if (app.getPackageName().equals("com.loxy.studio")) {
            SharedPreferences sp = app.getSharedPreferences(TERCIH, Context.MODE_PRIVATE);
            oku(sp);
            sp.registerOnSharedPreferenceChangeListener((p, k) -> {
                oku(p);
                yay();
            });
            return;
        }
        uzaktanOku(app);
        try {
            app.getContentResolver().registerContentObserver(URI, true,
                    new ContentObserver(new Handler(Looper.getMainLooper())) {
                        @Override
                        public void onChange(boolean kendi) {
                            uzaktanOku(app);
                            yay();
                        }
                    });
        } catch (SecurityException | IllegalArgumentException e) {
            // Stüdyo not installed: the presets alone
        }
    }

    private static void sistemOku(Context c) {
        android.content.ContentResolver cr = c.getContentResolver();
        for (Ozellik o : Ozellik.values()) {
            float v = Float.NaN;
            try {
                String s = android.provider.Settings.Secure.getString(cr, o.sistemAnahtari());
                if (s != null && !s.isEmpty()) v = Integer.parseInt(s.trim()) / (float) o.olcek;
            } catch (RuntimeException e) {
                // unreadable or not a number: not set
            }
            sSistemDeger[o.ordinal()] = Float.isNaN(v) ? v : Math.max(o.enAz, Math.min(o.enCok, v));
        }
        try {
            sSistemHazir = android.provider.Settings.Secure.getString(cr, SISTEM_ON_EK + "hazir");
        } catch (RuntimeException e) {
            sSistemHazir = null;
        }
        hazirUygula();
        float cv = sSistemDeger[Ozellik.CANLILIK.ordinal()];
        if (!Float.isNaN(cv)) ParcaCam.setCanlilik(cv);
    }

    /** Whether the system's Loxy UI set [o] (then Stüdyo's own slider for it only previews). */
    public static boolean sistemde(Ozellik o) {
        return !Float.isNaN(sSistemDeger[o.ordinal()]);
    }

    private static void oku(SharedPreferences sp) {
        for (Ozellik o : Ozellik.values()) {
            sDeger[o.ordinal()] = sp.contains(o.anahtar) ? sp.getFloat(o.anahtar, Float.NaN) : Float.NaN;
        }
        sHazir = sp.getString("hazir", null);
        hazirUygula();
    }

    private static void uzaktanOku(Context c) {
        try {
            Bundle b = c.getContentResolver().call(URI, "oku", null, null);
            if (b == null) return;
            for (Ozellik o : Ozellik.values()) sDeger[o.ordinal()] = b.getFloat(o.anahtar, Float.NaN);
            sHazir = b.getString("hazir");
            hazirUygula();
        } catch (RuntimeException e) {
            // no provider yet
        }
    }

    private static void hazirUygula() {
        String h = sSistemHazir != null && !sSistemHazir.isEmpty() ? sSistemHazir : sHazir;
        if (h == null) return;
        try {
            ParcaCam.sec(ParcaCam.Hazir.valueOf(h));
        } catch (IllegalArgumentException ignored) {
            // an old name: keep the current preset
        }
    }

    private static void yay() {
        for (Dinleyici d : sDinleyiciler) d.camAyariDegisti();
        ParcaCamSahnesi.hepsiniYenile();
    }

    public static void ekle(Dinleyici d) {
        if (d != null) sDinleyiciler.addIfAbsent(d);
    }

    public static void cikar(Dinleyici d) {
        sDinleyiciler.remove(d);
    }

    /** The user's value of [o], or NaN when the preset decides. */
    public static float deger(Ozellik o) {
        float s = sSistemDeger[o.ordinal()];
        return Float.isNaN(s) ? sDeger[o.ordinal()] : s;
    }

    /** What [o] is now on the glass (the user's value, else the selected preset's). */
    public static float etkin(Ozellik o, boolean koyu) {
        float v = deger(o);
        if (!Float.isNaN(v)) return v;
        return presettenAl(o, ParcaCam.hazir(ParcaCam.secili(), koyu));
    }

    static float presettenAl(Ozellik o, LoxyLiquidGlass.Params p) {
        switch (o) {
            case CESIT: return ParcaCam.secili() == ParcaCam.Hazir.IOS_SEFFAF ? 1f : 0f;
            case KALINLIK: return p.bezelDp;
            case KIRILMA: return p.refractDp;
            case BULANIKLIK: return p.frost;
            case SERIT: return p.rimLight;
            case AYRISMA: return p.dispersion;
            case PARLAMA: return p.specular;
            case DOYGUNLUK: return p.saturation;
            case BUYUTME: return p.magnify;
            case DERINLIK: return p.edgeShade;
            case AYDINLIK: return p.lift;
            case TON: return ((p.tint >>> 24) & 0xFF) / 255f * 100f;
            case GOLGE: return ((p.shadow >>> 24) & 0xFF) / 255f * 100f;
            case ISIK_ACI: return (float) ((Math.toDegrees(Math.atan2(p.lightY, p.lightX)) + 360.0) % 360.0);
            case CANLILIK: return ParcaCam.canlilik();
            default: return 0f;
        }
    }

    /** Lays the user's values over a preset's parameters [p] (in place). */
    static void uygula(LoxyLiquidGlass.Params p) {
        for (Ozellik o : Ozellik.values()) {
            float v = deger(o);
            if (Float.isNaN(v)) continue;
            switch (o) {
                case CESIT:
                    // clear: almost no blur and a little dimming is up to the host (Apple: over media only)
                    if (v >= 0.5f && Float.isNaN(deger(Ozellik.BULANIKLIK))) p.frost = 0.06f;
                    break;
                case KALINLIK: p.bezelDp = v; break;
                case KIRILMA: p.refractDp = v; break;
                case BULANIKLIK: p.frost = v; break;
                case SERIT: p.rimLight = v; break;
                case AYRISMA: p.dispersion = v; break;
                case PARLAMA: p.specular = v; break;
                case DOYGUNLUK: p.saturation = v; break;
                case BUYUTME: p.magnify = v; break;
                case DERINLIK: p.edgeShade = v; break;
                case AYDINLIK: p.lift = v; break;
                case TON: p.tint = (Math.round(Math.max(0f, Math.min(100f, v)) / 100f * 255f) << 24)
                        | (p.tint & 0x00FFFFFF); break;
                case GOLGE: p.shadow = (Math.round(Math.max(0f, Math.min(100f, v)) / 100f * 255f) << 24)
                        | (p.shadow & 0x00FFFFFF); break;
                case ISIK_ACI: {
                    double a = Math.toRadians(v);
                    p.lightX = (float) Math.cos(a);
                    p.lightY = (float) Math.sin(a);
                    break;
                }
                case CANLILIK: break;
                default: break;
            }
        }
    }

    // ------------------------------------------------------------------ writing (Stüdyo / Loxy UI)

    /** Sets [o] to [v] (NaN = back to the preset). Only the process that holds the store writes. */
    public static void yaz(Context c, Ozellik o, float v) {
        SharedPreferences.Editor e = c.getApplicationContext().getSharedPreferences(TERCIH, Context.MODE_PRIVATE)
                .edit();
        if (Float.isNaN(v)) e.remove(o.anahtar);
        else e.putFloat(o.anahtar, Math.max(o.enAz, Math.min(o.enCok, v)));
        e.apply();
        sDeger[o.ordinal()] = Float.isNaN(v) ? Float.NaN : Math.max(o.enAz, Math.min(o.enCok, v));
        if (o == Ozellik.CANLILIK && !Float.isNaN(v)) ParcaCam.setCanlilik(v);
        bildir(c);
        yay();
    }

    /** Selects the preset everything starts from. */
    public static void hazirSec(Context c, ParcaCam.Hazir h) {
        c.getApplicationContext().getSharedPreferences(TERCIH, Context.MODE_PRIVATE).edit()
                .putString("hazir", h.name()).apply();
        sHazir = h.name();
        ParcaCam.sec(h);
        bildir(c);
        yay();
    }

    /** Every knob back to the preset. */
    public static void sifirla(Context c) {
        SharedPreferences.Editor e = c.getApplicationContext().getSharedPreferences(TERCIH, Context.MODE_PRIVATE)
                .edit();
        for (Ozellik o : Ozellik.values()) e.remove(o.anahtar);
        e.apply();
        java.util.Arrays.fill(sDeger, Float.NaN);
        bildir(c);
        yay();
    }

    private static void bildir(Context c) {
        try {
            c.getContentResolver().notifyChange(URI, null);
        } catch (RuntimeException ignored) {
            // nothing listening
        }
    }

    /** All values as a bundle (the provider's answer). */
    public static Bundle paket(Context c) {
        SharedPreferences sp = c.getApplicationContext().getSharedPreferences(TERCIH, Context.MODE_PRIVATE);
        Bundle b = new Bundle();
        for (Ozellik o : Ozellik.values()) {
            if (sp.contains(o.anahtar)) b.putFloat(o.anahtar, sp.getFloat(o.anahtar, Float.NaN));
        }
        b.putString("hazir", sp.getString("hazir", null));
        return b;
    }
}
