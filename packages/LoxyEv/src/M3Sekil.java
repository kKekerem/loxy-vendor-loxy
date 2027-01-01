/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.anaekran;

import android.graphics.Path;
import android.graphics.RectF;

import com.loxy.common.LoxySquircle;

/**
 * Material 3 Expressive shapes for home screen widgets (item 184: "widget'lar Material 3 şekilleri alabilsin"):
 * scalloped cookies, clovers, sunny bursts, the arch, the gem, the pill... Each is built as a smooth closed curve
 * from a polar outline (no sharp joints), then fitted to the widget's box. Square-ish shapes use the Loxy squircle.
 */
public final class M3Sekil {

    public enum Tur {
        KARE("Yuvarlak köşe"), DAIRE("Daire"), KAPSUL("Kapsül"), KURABIYE_4("Kurabiye 4"), KURABIYE_6("Kurabiye 6"),
        KURABIYE_9("Kurabiye 9"), KURABIYE_12("Kurabiye 12"), YONCA_4("Yonca 4"), YONCA_8("Yonca 8"),
        GUNESLI("Güneşli"), PATLAMA("Yumuşak patlama"), CICEK("Çiçek"), KEMER("Kemer"), MUCEVHER("Mücevher"),
        BESGEN("Beşgen"), ELMAS("Elmas"), OVAL("Oval");

        public final String ad;

        Tur(String ad) {
            this.ad = ad;
        }
    }

    private M3Sekil() { }

    /** The shape [t] fitted into [r] (aspect kept for round shapes; the box is filled for the others). */
    public static Path yol(Tur t, RectF r) {
        Path p = new Path();
        yol(t, r, p);
        return p;
    }

    public static void yol(Tur t, RectF r, Path p) {
        p.reset();
        float w = r.width();
        float h = r.height();
        switch (t) {
            case KARE:
                LoxySquircle.addRect(p, r, Math.min(w, h) * 0.22f, LoxySquircle.N_CARD);
                return;
            case KAPSUL:
                p.addRoundRect(r, Math.min(w, h) / 2f, Math.min(w, h) / 2f, Path.Direction.CW); // parca: seçilen simge şekli
                return;
            case OVAL:
                p.addOval(r, Path.Direction.CW);
                return;
            case KEMER: {
                // an arch: rounded bottom corners, a full half-circle on top
                float k = Math.min(w, h) * 0.16f;
                float yar = w / 2f;
                p.moveTo(r.left, r.top + yar);
                p.arcTo(new RectF(r.left, r.top, r.right, r.top + w), 180, 180);
                p.lineTo(r.right, r.bottom - k);
                p.quadTo(r.right, r.bottom, r.right - k, r.bottom);
                p.lineTo(r.left + k, r.bottom);
                p.quadTo(r.left, r.bottom, r.left, r.bottom - k);
                p.close();
                return;
            }
            default:
                break;
        }
        // polar shapes, in a square centred in the box
        float s = Math.min(w, h);
        float cx = r.centerX();
        float cy = r.centerY();
        int n = 360;
        float[] x = new float[n];
        float[] y = new float[n];
        float enb = 0f;
        for (int i = 0; i < n; i++) {
            double a = i * 2 * Math.PI / n - Math.PI / 2;
            double rr = yaricap(t, a);
            x[i] = (float) (Math.cos(a) * rr);
            y[i] = (float) (Math.sin(a) * rr);
            enb = Math.max(enb, Math.max(Math.abs(x[i]), Math.abs(y[i])));
        }
        float olcek = s / 2f / enb;
        p.moveTo(cx + x[0] * olcek, cy + y[0] * olcek);
        for (int i = 1; i < n; i++) p.lineTo(cx + x[i] * olcek, cy + y[i] * olcek);
        p.close();
    }

    private static final java.util.Map<String, float[]> ONBELLEK = new java.util.HashMap<>();

    /**
     * The outline as radii at [n] angles (from the top, clockwise), scaled so the shape just fits a unit box. Any two
     * outlines with the same [n] can be blended point by point: that is the spring morph between shapes. The soft
     * square is a superellipse here; the capsule, the oval and the arch (not star-shaped) give the circle.
     */
    public static synchronized float[] yaricaplar(Tur t, int n) {
        String k = t.name() + n;
        float[] v = ONBELLEK.get(k);
        if (v != null) return v;
        v = new float[n];
        float mx = 0f;
        float my = 0f;
        for (int i = 0; i < n; i++) {
            double a = i * 2 * Math.PI / n - Math.PI / 2;
            double rr;
            if (t == Tur.KARE) {
                double e = 4.0;
                rr = 1.0 / Math.pow(Math.pow(Math.abs(Math.cos(a)), e) + Math.pow(Math.abs(Math.sin(a)), e), 1 / e);
            } else if (t == Tur.KAPSUL || t == Tur.OVAL || t == Tur.KEMER) {
                rr = 1;
            } else {
                rr = yaricap(t, a);
            }
            v[i] = (float) rr;
            mx = Math.max(mx, (float) Math.abs(rr * Math.cos(a)));
            my = Math.max(my, (float) Math.abs(rr * Math.sin(a)));
        }
        float k2 = 1f / Math.max(mx, my);
        for (int i = 0; i < n; i++) v[i] *= k2;
        ONBELLEK.put(k, v);
        return v;
    }

    /** The closed outline of radii [r] (as from {@link #yaricaplar}, blended or not) in box [b]. */
    public static void yol(float[] r, RectF b, Path p) {
        p.reset();
        int n = r.length;
        float cx = b.centerX();
        float cy = b.centerY();
        float ax = b.width() / 2f;
        float ay = b.height() / 2f;
        for (int i = 0; i < n; i++) {
            double a = i * 2 * Math.PI / n - Math.PI / 2;
            float x = cx + (float) (r[i] * Math.cos(a)) * ax;
            float y = cy + (float) (r[i] * Math.sin(a)) * ay;
            if (i == 0) p.moveTo(x, y);
            else p.lineTo(x, y);
        }
        p.close();
    }

    /** Radius at angle [a] for the polar shapes (1 = the base circle). */
    private static double yaricap(Tur t, double a) {
        switch (t) {
            case DAIRE:
                return 1;
            case KURABIYE_4:
                return dalga(a, 4, 0.10);
            case KURABIYE_6:
                return dalga(a, 6, 0.075);
            case KURABIYE_9:
                return dalga(a, 9, 0.055);
            case KURABIYE_12:
                return dalga(a, 12, 0.045);
            case YONCA_4:
                return 1 + 0.26 * Math.pow(Math.abs(Math.cos(2 * a)), 0.55) - 0.12;
            case YONCA_8:
                return 1 + 0.17 * Math.pow(Math.abs(Math.cos(4 * a)), 0.6) - 0.08;
            case GUNESLI:
                return 1 + 0.085 * tepeli(a, 8, 1.6);
            case PATLAMA:
                return 1 + 0.12 * tepeli(a, 10, 2.4);
            case CICEK:
                return 1 + 0.16 * Math.pow((Math.cos(8 * a) + 1) / 2, 1.8);
            case MUCEVHER:
                return yumusakCokgen(a, 6, 0.86);
            case BESGEN:
                return yumusakCokgen(a, 5, 0.82);
            case ELMAS:
                return yumusakCokgen(a + Math.PI / 4, 4, 0.72);
            default:
                return 1;
        }
    }

    /** Scallops: a smooth sine around the circle. */
    private static double dalga(double a, int n, double genlik) {
        return 1 + genlik * Math.cos(n * a);
    }

    /** Rays with rounded tips: a sharpened cosine. */
    private static double tepeli(double a, int n, double keskin) {
        double c = (Math.cos(n * a) + 1) / 2;
        return Math.pow(c, keskin) * 2 - 1;
    }

    /** A regular polygon with soft corners ([yuvar] < 1 rounds them). */
    private static double yumusakCokgen(double a, int n, double yuvar) {
        double tek = 2 * Math.PI / n;
        double k = ((a % tek) + tek) % tek - tek / 2;
        double kose = Math.cos(Math.PI / n) / Math.cos(k);
        return 1 + (kose - 1) * yuvar;
    }
}
