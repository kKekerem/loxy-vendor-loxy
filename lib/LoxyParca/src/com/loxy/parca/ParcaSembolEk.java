/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.graphics.Matrix;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * Loxy's second symbol set (10 Dec, "Glif seti … hedef 300+"): ninety symbols for Settings, apps and controls —
 * security (shield, key, fingerprint, face), time (alarm, stopwatch, hourglass, history), places and travel, money
 * and shopping, devices, files and code, editing tools, connections, people.
 *
 * <p>Same rules as {@link ParcaSembol}: a 24-unit grid with the content inside 2–22, filled shapes where the
 * reference fills, strokes of the caller's weight [w] (so a symbol matches the text beside it), round caps and
 * joins, no square corners — every rectangle is rounded. The paths are built once per id and weight and cached by
 * {@link ParcaSembol}.
 */
final class ParcaSembolEk {

    private ParcaSembolEk() {
    }

    // ------------------------------------------------------------------ short names for the shared helpers

    private static Path c(float cx, float cy, float r) {
        return ParcaSembol.circle(cx, cy, r);
    }

    private static Path halka(float cx, float cy, float r, float w) {
        return ParcaSembol.ring(cx, cy, r, w);
    }

    private static Path rr(float l, float t, float r, float b, float rad) {
        return ParcaSembol.rr(l, t, r, b, rad);
    }

    private static Path cizgi(float x0, float y0, float x1, float y1, float w) {
        return ParcaSembol.line(x0, y0, x1, y1, w);
    }

    private static Path kirik(float w, float... xy) {
        return ParcaSembol.poly(w, false, xy);
    }

    private static Path cokgen(float r, float... xy) {
        return ParcaSembol.roundPoly(r, xy);
    }

    private static Path yay(float cx, float cy, float r, float bas, float sup, float w) {
        return ParcaSembol.arc(cx, cy, r, bas, sup, w);
    }

    private static Path bir(Path... p) {
        return ParcaSembol.union(p);
    }

    private static Path eksi(Path a, Path... kes) {
        return ParcaSembol.minus(a, kes);
    }

    private static Path cevir(Path p, float derece, float cx, float cy) {
        Path out = new Path();
        Matrix m = new Matrix();
        m.setRotate(derece, cx, cy);
        p.transform(m, out);
        return out;
    }

    private static Path tasi(Path p, float dx, float dy) {
        Path out = new Path();
        Matrix m = new Matrix();
        m.setTranslate(dx, dy);
        p.transform(m, out);
        return out;
    }

    /** [p] mirrored about the grid's vertical centre line. */
    private static Path aynala(Path p) {
        Path out = new Path();
        Matrix m = new Matrix();
        m.setScale(-1f, 1f, 12f, 12f);
        p.transform(m, out);
        return out;
    }

    private static Path cizgiYol(Path p, float w) {
        return ParcaSembol.stroke(p, w);
    }

    /** A rounded frame [k] thick (an outlined screen, a card). */
    private static Path cerceve(float l, float t, float r, float b, float rad, float k) {
        return eksi(rr(l, t, r, b, rad), rr(l + k, t + k, r - k, b - k, Math.max(0.2f, rad - k)));
    }

    /** The frame of a polygon, [k] thick, its corners round by [r] outside. */
    private static Path cokgenCerceve(float r, float k, float... xy) {
        return eksi(cokgen(r, xy), cokgen(Math.max(0.2f, r - k), xy));
    }

    /** Shoulders of a person: a dome from ([cx] ± [yari], [alt]) up to [ust]. */
    private static Path omuz(float cx, float ust, float yari, float alt) {
        Path p = new Path();
        float h = alt - ust;
        p.moveTo(cx - yari, alt);
        p.cubicTo(cx - yari, ust + h * 0.25f, cx - yari * 0.55f, ust, cx, ust);
        p.cubicTo(cx + yari * 0.55f, ust, cx + yari, ust + h * 0.25f, cx + yari, alt);
        p.close();
        return p;
    }

    /** A pie wedge. */
    private static Path dilim(float cx, float cy, float r, float bas, float sup) {
        Path p = new Path();
        p.moveTo(cx, cy);
        p.arcTo(new RectF(cx - r, cy - r, cx + r, cy + r), bas, sup);
        p.close();
        return p;
    }

    /** An arc with an arrow head at its end, pointing the way the arc runs. */
    private static Path donusOku(float cx, float cy, float r, float bas, float sup, float w) {
        Path govde = yay(cx, cy, r, bas, sup, w);
        double e = Math.toRadians(bas + sup);
        float px = cx + (float) Math.cos(e) * r;
        float py = cy + (float) Math.sin(e) * r;
        float yon = Math.signum(sup);
        float tx = (float) -Math.sin(e) * yon;
        float ty = (float) Math.cos(e) * yon;
        float nx = (float) Math.cos(e);
        float ny = (float) Math.sin(e);
        float boy = 2.2f + w * 0.6f;
        float gen = 2.0f + w * 0.5f;
        Path bas2 = cokgen(0.45f, px + tx * boy, py + ty * boy, px + nx * gen - tx * 0.4f, py + ny * gen - ty * 0.4f,
                px - nx * gen - tx * 0.4f, py - ny * gen - ty * 0.4f);
        return bir(govde, bas2);
    }

    /** A wide cut along the diagonal (for "off" variants: eye, speaker, mic) and the slash itself. */
    private static Path telefonGovdesi(float w) {
        float k = Math.max(1.3f, w * 0.75f);
        return bir(cerceve(6f, 2.4f, 18f, 21.6f, 3.4f, k), rr(10.2f, 4.6f, 13.8f, 5.9f, 0.65f));
    }

    private static Path kalkanYolu() {
        Path p = new Path();
        p.moveTo(12f, 2.4f);
        p.cubicTo(14.8f, 4.1f, 17.6f, 4.8f, 20.2f, 5.0f);
        p.lineTo(20.2f, 11.2f);
        p.cubicTo(20.2f, 16.3f, 16.7f, 19.9f, 12f, 21.7f);
        p.cubicTo(7.3f, 19.9f, 3.8f, 16.3f, 3.8f, 11.2f);
        p.lineTo(3.8f, 5.0f);
        p.cubicTo(6.4f, 4.8f, 9.2f, 4.1f, 12f, 2.4f);
        p.close();
        return p;
    }

    private static Path kucukKure(float w) {
        return bir(halka(12f, 12f, 9f, w), cizgi(3.4f, 12f, 20.6f, 12f, w * 0.8f),
                cizgiYol(ParcaSembol.oval(7.6f, 3f, 16.4f, 21f), w * 0.8f));
    }

    // ------------------------------------------------------------------ the symbols

    /** The path of symbol [id] (null: not one of this set). */
    private static final float SINYAL_X = 2.65f;
    private static final float SINYAL_EN = 3.4f;
    private static final float SINYAL_ARA = 1.7f;

    /** The middle of the gap after bar [i] of SINYAL. */
    static float sinyalSonu(int i) {
        return SINYAL_X + (i + 1) * SINYAL_EN + (i + 0.5f) * SINYAL_ARA;
    }

    static Path yol(int id, float w) {
        switch (id) {
            case ParcaSembol.SILGI: {
                // a rubber lying aslant, its worn end cut off by a gap, on the line it rubs out
                Path govde = rr(3.6f, 6.6f, 20.4f, 15.4f, 2.8f);
                Path ara = rr(8.6f, 4f, 10.2f, 18f, 0.3f);
                Path ic = rr(12.0f, 8.6f, 18.4f, 13.4f, 1.2f);
                return bir(cevir(eksi(govde, ara, ic), -42f, 12f, 11f), cizgi(10.6f, 21.0f, 20.6f, 21.0f, w));
            }
            case ParcaSembol.YAPISTIR: {
                Path tahta = eksi(rr(4.4f, 4.0f, 19.6f, 21.8f, 3.2f), rr(6.4f, 6.0f, 17.6f, 19.8f, 1.6f));
                Path tutucu = rr(8.0f, 2.0f, 16.0f, 6.8f, 1.8f);
                Path satirlar = bir(cizgi(9.2f, 11.2f, 14.8f, 11.2f, w * 0.9f), cizgi(9.2f, 15.2f, 13.0f, 15.2f, w * 0.9f));
                return bir(eksi(tahta, rr(7.0f, 1.0f, 17.0f, 7.8f, 2.6f)), tutucu, satirlar);
            }
            case ParcaSembol.CEVIR_YATAY:
            case ParcaSembol.CEVIR_DIKEY: {
                // the shape, its axis, and its mirror image as an outline
                Path dolu = cokgen(1.6f, 9.4f, 5.4f, 9.4f, 18.6f, 2.4f, 18.6f);
                Path dis = cokgen(1.6f, 14.6f, 5.4f, 14.6f, 18.6f, 21.6f, 18.6f);
                Path ic = cokgen(0.6f, 14.6f + w * 0.85f, 5.4f + w * 2.9f, 14.6f + w * 0.85f, 18.6f - w * 0.85f,
                        21.6f - w * 1.5f, 18.6f - w * 0.85f);
                Path eksen = bir(cizgi(12f, 3.2f, 12f, 5.4f, w), cizgi(12f, 10.9f, 12f, 13.1f, w), cizgi(12f, 18.6f, 12f, 20.8f, w));
                Path s = bir(dolu, eksi(dis, ic), eksen);
                return id == ParcaSembol.CEVIR_YATAY ? s : cevir(s, 90f, 12f, 12f);
            }
            case ParcaSembol.ONE_GETIR: {
                Path arka = eksi(rr(2.6f, 2.6f, 15.0f, 15.0f, 3.2f), rr(2.6f + w, 2.6f + w, 15.0f - w, 15.0f - w, 1.8f));
                return bir(eksi(arka, rr(7.4f, 7.4f, 24f, 24f, 4.4f)), rr(9.0f, 9.0f, 21.4f, 21.4f, 3.2f));
            }
            case ParcaSembol.MATRIS: {
                Path m = new Path();
                for (int y = 0; y < 4; y++) {
                    for (int x = 0; x < 4; x++) {
                        boolean yanar = y == 1 || y == 2 || x == 1 || x == 2;
                        m = bir(m, c(3.9f + 5.4f * x, 3.9f + 5.4f * y, yanar ? 2.05f : 1.15f));
                    }
                }
                return m;
            }
            case ParcaSembol.FARE:
                return bir(cerceve(5.6f, 2.4f, 18.4f, 21.6f, 6.4f, w), cizgi(12f, 6.6f, 12f, 9.8f, w));
            case ParcaSembol.DUR:
                return rr(4.8f, 4.8f, 19.2f, 19.2f, 4.4f);
            case ParcaSembol.GONDER:
                return bir(cizgi(12f, 4.6f, 12f, 20.2f, w * 1.2f), kirik(w * 1.2f, 5.2f, 11f, 12f, 4.2f, 18.8f, 11f));
            case ParcaSembol.DOSYA: {
                // the folded corner stands apart from the page by a gap
                Path sayfa = eksi(rr(4.8f, 2.4f, 19.2f, 21.6f, 3.2f), cokgen(0.2f, 12.6f, 1f, 21f, 1f, 21f, 9.8f, 12.6f, 9.8f));
                return bir(sayfa, cokgen(1f, 14.2f, 3f, 18.8f, 8.2f, 14.2f, 8.2f));
            }
            case ParcaSembol.BUYUK_HARF:
                return cokgenCerceve(2.4f, w, 12f, 5.8f, 18.4f, 12f, 14.8f, 12f, 14.8f, 18f, 9.2f, 18f, 9.2f, 12f, 5.6f, 12f);
            case ParcaSembol.HARF_SIL:
                return bir(cokgenCerceve(3.4f, w, 4.8f, 12f, 8.8f, 7.6f, 19.2f, 7.6f, 19.2f, 16.4f, 8.8f, 16.4f),
                        cizgi(11.8f, 9.4f, 17f, 14.6f, w), cizgi(17f, 9.4f, 11.8f, 14.6f, w));
            case ParcaSembol.SINYAL: {
                Path[] cubuk = new Path[4];
                for (int i = 0; i < 4; i++) {
                    float x = SINYAL_X + i * (SINYAL_EN + SINYAL_ARA);
                    cubuk[i] = rr(x, 15.6f - i * 4f, x + SINYAL_EN, 20.6f, 1.6f);
                }
                return bir(cubuk);
            }
            case ParcaSembol.KALKAN:
                return kalkanYolu();
            case ParcaSembol.ANAHTAR:
                return bir(halka(8f, 8.4f, 4.4f, w), cizgi(11.2f, 11.6f, 20f, 20.4f, w),
                        cizgi(16.5f, 16.9f, 14.6f, 18.8f, w), cizgi(19.1f, 19.5f, 17.5f, 21.1f, w));
            case ParcaSembol.PARMAK_IZI:
                return bir(yay(12f, 12.6f, 8.8f, 200f, 140f, w * 0.8f), yay(12f, 12.6f, 6.4f, 175f, 200f, w * 0.8f),
                        yay(12f, 12.6f, 4f, 150f, 260f, w * 0.8f), cizgi(12f, 12.6f, 12f, 16.8f, w * 0.8f),
                        yay(12f, 17.6f, 6.4f, 20f, 60f, w * 0.8f));
            case ParcaSembol.YUZ_TANIMA: {
                Path kose = new Path();
                kose.moveTo(3.6f, 8.6f);
                kose.lineTo(3.6f, 6.4f);
                kose.quadTo(3.6f, 3.6f, 6.4f, 3.6f);
                kose.lineTo(8.6f, 3.6f);
                Path k = cizgiYol(kose, w);
                Path dort = bir(k, cevir(k, 90f, 12f, 12f), cevir(k, 180f, 12f, 12f), cevir(k, 270f, 12f, 12f));
                return bir(dort, cizgi(9f, 9.4f, 9f, 10.8f, w), cizgi(15f, 9.4f, 15f, 10.8f, w),
                        kirik(w * 0.85f, 12.4f, 9.4f, 12.4f, 13.4f, 11.4f, 13.4f), yay(12f, 12.4f, 3.6f, 35f, 110f, w));
            }
            case ParcaSembol.EL: {
                Path avuc = rr(7f, 10.4f, 17.6f, 21.2f, 4.4f);
                Path parmak = bir(rr(7.1f, 5.6f, 9.4f, 13f, 1.15f), rr(9.8f, 3.4f, 12.1f, 12f, 1.15f),
                        rr(12.5f, 4.0f, 14.8f, 12f, 1.15f), rr(15.2f, 6.2f, 17.5f, 13f, 1.15f));
                Path basparmak = cevir(rr(4.6f, 10.6f, 6.9f, 17.6f, 1.15f), -32f, 6.4f, 17f);
                return bir(avuc, parmak, basparmak);
            }
            case ParcaSembol.CIP: {
                Path govde = eksi(rr(6.6f, 6.6f, 17.4f, 17.4f, 2.4f), rr(9.6f, 9.6f, 14.4f, 14.4f, 1.1f));
                Path ayak = new Path();
                for (float k : new float[] {9.4f, 12f, 14.6f}) {
                    ayak.op(cizgi(k, 3.2f, k, 6f, w * 0.75f), Path.Op.UNION);
                    ayak.op(cizgi(k, 18f, k, 20.8f, w * 0.75f), Path.Op.UNION);
                    ayak.op(cizgi(3.2f, k, 6f, k, w * 0.75f), Path.Op.UNION);
                    ayak.op(cizgi(18f, k, 20.8f, k, w * 0.75f), Path.Op.UNION);
                }
                return bir(govde, ayak);
            }
            case ParcaSembol.AKILLI_TELEFON:
                return telefonGovdesi(w);
            case ParcaSembol.TITRESIM: {
                float k = Math.max(1.3f, w * 0.85f);
                return bir(cerceve(7.9f, 3.4f, 16.1f, 20.6f, 2.8f, k), cizgi(4.7f, 8.8f, 4.7f, 15.2f, k),
                        cizgi(19.3f, 8.8f, 19.3f, 15.2f, k), cizgi(1.6f, 10.8f, 1.6f, 13.2f, k), cizgi(22.4f, 10.8f, 22.4f, 13.2f, k));
            }
            case ParcaSembol.ALARM:
                return bir(halka(12f, 13f, 7.2f, w), cizgi(12f, 13f, 12f, 9.4f, w), cizgi(12f, 13f, 14.6f, 14.6f, w),
                        yay(6.2f, 6.2f, 3.2f, 180f, 90f, w), yay(17.8f, 6.2f, 3.2f, 270f, 90f, w),
                        cizgi(7.4f, 18.6f, 5.8f, 20.6f, w), cizgi(16.6f, 18.6f, 18.2f, 20.6f, w));
            case ParcaSembol.KRONOMETRE:
                return bir(halka(12f, 13.4f, 7.6f, w), rr(10.4f, 2.4f, 13.6f, 4.4f, 0.9f),
                        cizgi(12f, 4.4f, 12f, 5.8f, w), cizgi(12f, 13.4f, 12f, 9.2f, w),
                        cizgi(17.8f, 6.8f, 19.1f, 5.5f, w));
            case ParcaSembol.KUM_SAATI: {
                Path sol = kirik(w, 7.6f, 3.6f, 7.6f, 6.6f, 12f, 12f, 7.6f, 17.4f, 7.6f, 20.4f);
                return bir(cizgi(5.8f, 3.2f, 18.2f, 3.2f, w), cizgi(5.8f, 20.8f, 18.2f, 20.8f, w), sol, aynala(sol),
                        cokgen(0.6f, 9.4f, 19.2f, 14.6f, 19.2f, 12f, 16f), cokgen(0.5f, 9.8f, 7.6f, 14.2f, 7.6f, 12f,
                                10.2f));
            }
            case ParcaSembol.HARITA: {
                Path p = cokgen(0.9f, 3.4f, 5.6f, 9f, 3.4f, 15f, 5.6f, 20.6f, 3.4f, 20.6f, 18.4f, 15f, 20.6f, 9f,
                        18.4f, 3.4f, 20.6f);
                return eksi(p, cizgi(9f, 3.4f, 9f, 18.4f, w * 0.6f), cizgi(15f, 5.6f, 15f, 20.6f, w * 0.6f));
            }
            case ParcaSembol.PUSULA:
                return bir(halka(12f, 12f, 9.2f, w), cokgen(0.5f, 16f, 8f, 13.3f, 13.3f, 8f, 16f, 10.7f, 10.7f));
            case ParcaSembol.ARABA: {
                Path govde = bir(rr(2.8f, 11f, 21.2f, 17.4f, 2.6f),
                        cokgen(1.1f, 6f, 11.6f, 7.8f, 6.6f, 16.2f, 6.6f, 18f, 11.6f));
                Path cam = cokgen(0.6f, 8.2f, 10.6f, 9.3f, 8.2f, 14.7f, 8.2f, 15.8f, 10.6f);
                Path tekerler = bir(rr(4.8f, 15.8f, 8.6f, 20.2f, 1.6f), rr(15.4f, 15.8f, 19.2f, 20.2f, 1.6f));
                return bir(eksi(govde, cam, c(6.4f, 14f, 1.15f), c(17.6f, 14f, 1.15f)), tekerler);
            }
            case ParcaSembol.CANTA:
                return bir(cokgen(1.1f, 4.4f, 8.2f, 19.6f, 8.2f, 18.7f, 20.8f, 5.3f, 20.8f),
                        yay(12f, 8.2f, 3.6f, 180f, 180f, w));
            case ParcaSembol.SEPET:
                return bir(kirik(w, 2.6f, 4f, 5f, 4f, 7.4f, 15.2f, 18.2f, 15.2f, 20.4f, 7.4f, 6f, 7.4f),
                        c(8.6f, 19.2f, 1.75f), c(17f, 19.2f, 1.75f));
            case ParcaSembol.KART:
                return eksi(rr(2.4f, 5f, 21.6f, 19f, 2.8f), rr(1f, 8.2f, 23f, 10.8f, 0.2f),
                        rr(5f, 14.3f, 10.4f, 15.9f, 0.8f));
            case ParcaSembol.CUZDAN:
                return bir(eksi(rr(3f, 7f, 21f, 20f, 3.2f), c(16.4f, 13.6f, 1.8f)), rr(5.4f, 4f, 16.6f, 8f, 1.8f));
            case ParcaSembol.HEDIYE: {
                Path kutu = bir(rr(4f, 10.2f, 20f, 20.6f, 2.2f), rr(3f, 7f, 21f, 10.6f, 1.7f));
                return bir(eksi(kutu, cizgi(12f, 6f, 12f, 21.6f, w * 0.75f), cizgi(2f, 10.4f, 22f, 10.4f, w * 0.5f)),
                        cizgiYol(ParcaSembol.oval(7.2f, 2.8f, 12f, 7.4f), w * 0.8f),
                        cizgiYol(ParcaSembol.oval(12f, 2.8f, 16.8f, 7.4f), w * 0.8f));
            }
            case ParcaSembol.KUPA: {
                Path kap = new Path();
                kap.moveTo(6.4f, 3.4f);
                kap.lineTo(17.6f, 3.4f);
                kap.lineTo(17.4f, 9.2f);
                kap.cubicTo(17.2f, 12.4f, 14.8f, 14.6f, 12f, 14.6f);
                kap.cubicTo(9.2f, 14.6f, 6.8f, 12.4f, 6.6f, 9.2f);
                kap.close();
                return bir(kap, yay(6.6f, 7.6f, 2.8f, 90f, 180f, w * 0.85f), yay(17.4f, 7.6f, 2.8f, 270f, 180f,
                        w * 0.85f), rr(11f, 14f, 13f, 18.2f, 0.7f), rr(7.4f, 18f, 16.6f, 20.8f, 1.4f));
            }
            case ParcaSembol.ATES: {
                Path p = new Path();
                p.moveTo(12f, 2.4f);
                p.cubicTo(13f, 6f, 18.6f, 8.6f, 18.6f, 14.4f);
                p.cubicTo(18.6f, 18.4f, 15.6f, 21.4f, 12f, 21.4f);
                p.cubicTo(8.4f, 21.4f, 5.4f, 18.4f, 5.4f, 14.6f);
                p.cubicTo(5.4f, 11.8f, 7f, 10f, 8.4f, 8.8f);
                p.cubicTo(8.6f, 11f, 9.6f, 12.2f, 10.8f, 12.6f);
                p.cubicTo(10.4f, 8.6f, 11f, 5.2f, 12f, 2.4f);
                p.close();
                return p;
            }
            case ParcaSembol.YAPRAK: {
                Path p = new Path();
                p.moveTo(4.6f, 19.4f);
                p.cubicTo(4.2f, 10.6f, 9.6f, 4.6f, 20f, 4f);
                p.cubicTo(19.6f, 14.2f, 13.6f, 19.8f, 4.6f, 19.4f);
                p.close();
                return bir(eksi(p, cizgi(6f, 18f, 15f, 9f, w * 0.6f)), cizgi(3.4f, 20.6f, 6.4f, 17.6f, w));
            }
            case ParcaSembol.NABIZ:
                return kirik(w, 2.6f, 12.4f, 7f, 12.4f, 9f, 8f, 12f, 17.4f, 14.6f, 6.2f, 16.8f, 12.4f, 21.4f, 12.4f);
            case ParcaSembol.YATAK:
                return bir(cizgi(3.2f, 6f, 3.2f, 19.6f, w), kirik(w, 3.2f, 16.4f, 20.8f, 16.4f, 20.8f, 19.6f),
                        rr(9.4f, 10.4f, 20.8f, 14.6f, 2.1f), rr(4.8f, 10.2f, 8.6f, 13.8f, 1.8f));
            case ParcaSembol.FINCAN: {
                Path kap = new Path();
                kap.moveTo(4.4f, 8.4f);
                kap.lineTo(16.6f, 8.4f);
                kap.lineTo(16.2f, 15.4f);
                kap.cubicTo(16f, 18.2f, 14f, 20f, 11.4f, 20f);
                kap.lineTo(9.6f, 20f);
                kap.cubicTo(7f, 20f, 5f, 18.2f, 4.8f, 15.4f);
                kap.close();
                return bir(kap, yay(16.8f, 12.2f, 2.8f, -90f, 180f, w), cizgi(8f, 3f, 8f, 5.6f, w * 0.8f),
                        cizgi(12f, 3f, 12f, 5.6f, w * 0.8f));
            }
            case ParcaSembol.CATAL_BICAK: {
                Path dis = new Path();
                dis.moveTo(5f, 3f);
                dis.lineTo(5f, 8f);
                dis.quadTo(5f, 11.2f, 7.4f, 11.2f);
                dis.quadTo(9.8f, 11.2f, 9.8f, 8f);
                dis.lineTo(9.8f, 3f);
                Path bicak = new Path();
                bicak.moveTo(16.8f, 2.8f);
                bicak.cubicTo(19.4f, 4.4f, 19.8f, 9f, 19.3f, 13.2f);
                bicak.lineTo(16.8f, 13.2f);
                bicak.close();
                return bir(cizgiYol(dis, w * 0.85f), cizgi(7.4f, 3f, 7.4f, 8.4f, w * 0.85f),
                        cizgi(7.4f, 11f, 7.4f, 21f, w), bicak, cizgi(16.8f, 12f, 16.8f, 21f, w));
            }
            case ParcaSembol.BINA: {
                Path govde = bir(rr(4.6f, 3f, 15.2f, 21f, 1.6f), rr(14f, 9f, 19.8f, 21f, 1.4f));
                Path pencere = new Path();
                for (float x : new float[] {6.9f, 10.5f}) {
                    for (float y : new float[] {5.4f, 8.8f, 12.2f, 15.6f}) {
                        pencere.op(rr(x, y, x + 2.4f, y + 2f, 0.5f), Path.Op.UNION);
                    }
                }
                pencere.op(rr(16f, 11.4f, 17.8f, 13.2f, 0.5f), Path.Op.UNION);
                pencere.op(rr(16f, 15f, 17.8f, 16.8f, 0.5f), Path.Op.UNION);
                return eksi(govde, pencere);
            }
            case ParcaSembol.MEZUN: {
                Path sapka = new Path();
                sapka.moveTo(6.4f, 11.6f);
                sapka.lineTo(6.4f, 15.6f);
                sapka.cubicTo(8f, 17.8f, 16f, 17.8f, 17.6f, 15.6f);
                sapka.lineTo(17.6f, 11.6f);
                sapka.lineTo(12f, 14.4f);
                sapka.close();
                return bir(cokgen(0.6f, 12f, 4f, 22f, 9f, 12f, 14f, 2f, 9f), sapka,
                        cizgi(20f, 9.6f, 20f, 15f, w * 0.75f));
            }
            case ParcaSembol.KITAP: {
                Path sol = new Path();
                sol.moveTo(11.6f, 6f);
                sol.cubicTo(9.4f, 4.4f, 6.4f, 4f, 3f, 4.4f);
                sol.lineTo(3f, 18.6f);
                sol.cubicTo(6.4f, 18.2f, 9.4f, 18.6f, 11.6f, 20.2f);
                sol.close();
                return bir(sol, aynala(sol));
            }
            case ParcaSembol.GAZETE: {
                Path govde = bir(rr(3.2f, 4f, 17.8f, 20.2f, 2.2f), rr(15.6f, 8.2f, 20.8f, 20.2f, 2f));
                return eksi(govde, rr(5.8f, 6.6f, 15.2f, 9.4f, 0.7f), cizgi(6.2f, 12.2f, 14.8f, 12.2f, w * 0.55f),
                        cizgi(6.2f, 15f, 14.8f, 15f, w * 0.55f), cizgi(6.2f, 17.8f, 11.6f, 17.8f, w * 0.55f),
                        cizgi(17.8f, 9.6f, 17.8f, 20.2f, w * 0.45f));
            }
            case ParcaSembol.VIDEO:
                return bir(rr(2.6f, 6.4f, 15.8f, 17.6f, 3f), cokgen(0.8f, 16.6f, 10.6f, 21.4f, 7.6f, 21.4f, 16.4f,
                        16.6f, 13.4f));
            case ParcaSembol.FILM: {
                Path kes = new Path();
                for (float y : new float[] {5.2f, 8.6f, 12f, 15.4f, 18.8f}) {
                    kes.op(rr(5.4f, y - 0.9f, 7.2f, y + 0.9f, 0.45f), Path.Op.UNION);
                    kes.op(rr(16.8f, y - 0.9f, 18.6f, y + 0.9f, 0.45f), Path.Op.UNION);
                }
                kes.op(rr(8.6f, 4.4f, 15.4f, 11.4f, 0.9f), Path.Op.UNION);
                kes.op(rr(8.6f, 12.6f, 15.4f, 19.6f, 0.9f), Path.Op.UNION);
                return eksi(rr(4f, 3f, 20f, 21f, 2.2f), kes);
            }
            case ParcaSembol.TELEVIZYON:
                return bir(cerceve(2.4f, 4.4f, 21.6f, 17.4f, 2.8f, Math.max(1.3f, w * 0.8f)),
                        cizgi(8f, 20.4f, 16f, 20.4f, w));
            case ParcaSembol.MONITOR:
                return bir(cerceve(2.4f, 3.4f, 21.6f, 16.4f, 2.6f, Math.max(1.3f, w * 0.8f)),
                        cizgi(12f, 16.4f, 12f, 19.8f, w), cizgi(8f, 20.4f, 16f, 20.4f, w));
            case ParcaSembol.TABLET:
                return bir(cerceve(4.2f, 2.4f, 19.8f, 21.6f, 3f, Math.max(1.3f, w * 0.75f)),
                        cizgi(10.6f, 19.2f, 13.4f, 19.2f, w * 0.6f));
            case ParcaSembol.YAZICI: {
                float k = Math.max(1.2f, w * 0.7f);
                Path ust = cerceve(7f, 2.8f, 17f, 9.4f, 1.4f, k);
                Path govde = eksi(rr(3f, 8f, 21f, 17.2f, 2.6f), rr(6f, 12.4f, 18f, 23f, 1.6f), c(17.8f, 10.6f, 0.9f));
                Path cikti = eksi(rr(7f, 13.6f, 17f, 21.2f, 1.4f), rr(7f + k, 13.6f + k, 17f - k, 21.2f - k, 0.4f));
                return bir(eksi(ust, rr(6f, 8f, 18f, 12f, 0f)), govde, cikti);
            }
            case ParcaSembol.HAFIZA_KARTI:
                return eksi(cokgen(1f, 7.2f, 2.8f, 17.6f, 2.8f, 18.6f, 3.8f, 18.6f, 21.2f, 5.4f, 21.2f, 5.4f, 6.6f),
                        rr(8.6f, 4.8f, 9.9f, 8.6f, 0.5f), rr(11.2f, 4.8f, 12.5f, 8.6f, 0.5f),
                        rr(13.8f, 4.8f, 15.1f, 8.6f, 0.5f));
            case ParcaSembol.SUNUCU: {
                Path govde = bir(rr(3.4f, 3f, 20.6f, 8.6f, 2.2f), rr(3.4f, 9.2f, 20.6f, 14.8f, 2.2f),
                        rr(3.4f, 15.4f, 20.6f, 21f, 2.2f));
                Path kes = new Path();
                for (float y : new float[] {5.8f, 12f, 18.2f}) {
                    kes.op(c(6.8f, y, 1f), Path.Op.UNION);
                    kes.op(cizgi(10.4f, y, 17.4f, y, w * 0.5f), Path.Op.UNION);
                }
                return eksi(govde, kes);
            }
            case ParcaSembol.VERITABANI: {
                Path govde = bir(ParcaSembol.oval(4.4f, 2.8f, 19.6f, 8.4f), rr(4.4f, 5.6f, 19.6f, 18.4f, 0.4f),
                        ParcaSembol.oval(4.4f, 15.6f, 19.6f, 21.2f));
                Path bant1 = new Path();
                bant1.moveTo(4.4f, 5.6f);
                bant1.cubicTo(4.4f, 9.2f, 19.6f, 9.2f, 19.6f, 5.6f);
                Path bant2 = new Path();
                bant2.moveTo(4.4f, 10.4f);
                bant2.cubicTo(4.4f, 14f, 19.6f, 14f, 19.6f, 10.4f);
                Path bant3 = new Path();
                bant3.moveTo(4.4f, 15.2f);
                bant3.cubicTo(4.4f, 18.8f, 19.6f, 18.8f, 19.6f, 15.2f);
                return eksi(govde, cizgiYol(bant1, w * 0.5f), cizgiYol(bant2, w * 0.5f), cizgiYol(bant3, w * 0.5f));
            }
            case ParcaSembol.KOD:
                return bir(kirik(w, 7.8f, 6.8f, 3f, 12f, 7.8f, 17.2f), kirik(w, 16.2f, 6.8f, 21f, 12f, 16.2f, 17.2f),
                        cizgi(13.6f, 4.6f, 10.4f, 19.4f, w));
            case ParcaSembol.TERMINAL:
                return eksi(rr(2.4f, 4f, 21.6f, 20f, 3.2f), kirik(w * 0.9f, 6.4f, 9f, 9.6f, 12f, 6.4f, 15f),
                        cizgi(11.6f, 15.6f, 16.8f, 15.6f, w * 0.9f));
            case ParcaSembol.BOCEK: {
                Path govde = bir(ParcaSembol.oval(7.4f, 8.4f, 16.6f, 20.8f), c(12f, 7.2f, 3.1f));
                Path bacak = bir(cizgi(7.6f, 12f, 4f, 10.6f, w * 0.8f), cizgi(7.3f, 15f, 3.6f, 15f, w * 0.8f),
                        cizgi(7.8f, 18f, 4.4f, 19.8f, w * 0.8f), cizgi(10.6f, 4.8f, 9f, 2.8f, w * 0.7f));
                return bir(eksi(govde, cizgi(12f, 10.6f, 12f, 20.4f, w * 0.5f), cizgi(7f, 10.6f, 17f, 10.6f, w * 0.5f)),
                        bacak, aynala(bacak));
            }
            case ParcaSembol.INGILIZ_ANAHTARI: {
                Path p = bir(rr(10.7f, 8.4f, 13.3f, 21.4f, 1.3f), eksi(c(12f, 6.8f, 4.8f), rr(10.5f, 0.4f, 13.5f,
                        6.8f, 0.7f)));
                return cevir(p, 45f, 12f, 12f);
            }
            case ParcaSembol.CEKIC: {
                Path p = bir(cokgen(0.8f, 4f, 4.4f, 13f, 4.4f, 15.2f, 6.2f, 15.2f, 8.6f, 4f, 8.6f),
                        rr(8.4f, 8f, 10.8f, 21.4f, 1.2f));
                return cevir(p, -35f, 12f, 12f);
            }
            case ParcaSembol.FIRCA: {
                Path sap = cevir(rr(10.9f, 1.6f, 13.3f, 12.4f, 1.2f), 45f, 12f, 12f);
                Path kil = new Path();
                kil.moveTo(9.4f, 12.4f);
                kil.cubicTo(11f, 13.4f, 11.8f, 14.6f, 11.6f, 16.4f);
                kil.cubicTo(11.2f, 19.6f, 7.6f, 21f, 3.4f, 20.6f);
                kil.cubicTo(5.2f, 19.2f, 4.4f, 16.6f, 5.6f, 14.4f);
                kil.cubicTo(6.4f, 12.8f, 8f, 12f, 9.4f, 12.4f);
                kil.close();
                return bir(sap, kil);
            }
            case ParcaSembol.PALET: {
                Path p = new Path();
                p.moveTo(12f, 3f);
                p.cubicTo(17f, 3f, 21f, 6.8f, 21f, 11.2f);
                p.cubicTo(21f, 14f, 19f, 15f, 17.2f, 15f);
                p.lineTo(15.4f, 15f);
                p.cubicTo(14.2f, 15f, 13.6f, 16.2f, 14.2f, 17.2f);
                p.cubicTo(14.8f, 18.4f, 14.4f, 21f, 12f, 21f);
                p.cubicTo(7f, 21f, 3f, 17f, 3f, 12f);
                p.cubicTo(3f, 7f, 7f, 3f, 12f, 3f);
                p.close();
                return eksi(p, c(7.6f, 11.4f, 1.55f), c(9.8f, 7.2f, 1.55f), c(14.4f, 6.8f, 1.55f),
                        c(17.6f, 10f, 1.55f));
            }
            case ParcaSembol.DAMLALIK:
                return bir(c(17.2f, 6.8f, 3.6f), cizgi(11.2f, 9.6f, 14.4f, 12.8f, w * 1.3f),
                        cizgi(5f, 19f, 12.6f, 11.4f, w), c(4.6f, 19.4f, 1.2f));
            case ParcaSembol.YAZI_TIPI:
                return bir(kirik(w, 2.8f, 19f, 7.6f, 5.8f, 12.4f, 19f), cizgi(4.6f, 14.6f, 10.6f, 14.6f, w),
                        halka(16.8f, 15.8f, 2.9f, w), cizgi(19.7f, 12.4f, 19.7f, 19f, w));
            case ParcaSembol.KIRP:
                return bir(kirik(w, 6.6f, 2.6f, 6.6f, 17.4f, 21.4f, 17.4f), kirik(w, 2.6f, 6.6f, 17.4f, 6.6f, 17.4f,
                        21.4f));
            case ParcaSembol.DONDUR:
                return bir(cerceve(3.6f, 10.4f, 13.6f, 20.4f, 2.2f, Math.max(1.3f, w * 0.75f)),
                        donusOku(13.6f, 10.4f, 6.2f, 180f, 120f, w));
            case ParcaSembol.YAKINLASTIR:
                return bir(halka(10.4f, 10.4f, 6.8f, w), cizgi(15.4f, 15.4f, 20.6f, 20.6f, w * 1.15f),
                        cizgi(7.4f, 10.4f, 13.4f, 10.4f, w), cizgi(10.4f, 7.4f, 10.4f, 13.4f, w));
            case ParcaSembol.UZAKLASTIR:
                return bir(halka(10.4f, 10.4f, 6.8f, w), cizgi(15.4f, 15.4f, 20.6f, 20.6f, w * 1.15f),
                        cizgi(7.4f, 10.4f, 13.4f, 10.4f, w));
            case ParcaSembol.KILIT_ACIK:
                return bir(rr(4.4f, 10.8f, 16.8f, 21f, 2.8f), yay(15.8f, 6.8f, 3.6f, 180f, 180f, w),
                        cizgi(19.4f, 6.8f, 19.4f, 9.4f, w), cizgi(12.2f, 6.8f, 12.2f, 11f, w));
            case ParcaSembol.BAGLANTI_KOPUK: {
                Path sol = bir(cizgi(6.2f, 9.2f, 9.6f, 9.2f, w), cizgi(6.2f, 14.8f, 9.6f, 14.8f, w),
                        yay(6.2f, 12f, 2.8f, 90f, 180f, w));
                return bir(sol, aynala(sol), cizgi(12f, 3.6f, 12f, 6f, w * 0.8f), cizgi(12f, 18f, 12f, 20.4f,
                        w * 0.8f));
            }
            case ParcaSembol.BULUT_YUKLE:
                return eksi(ParcaSembol.bulut(0f, 0f, 1f), bir(cizgi(12f, 18.6f, 12f, 12.6f, w),
                        kirik(w, 9.4f, 15f, 12f, 12.4f, 14.6f, 15f)));
            case ParcaSembol.BULUT_INDIR:
                return eksi(ParcaSembol.bulut(0f, 0f, 1f), bir(cizgi(12f, 11.6f, 12f, 17.6f, w),
                        kirik(w, 9.4f, 15.2f, 12f, 17.8f, 14.6f, 15.2f)));
            case ParcaSembol.YUKLE:
                return bir(kirik(w, 4f, 14f, 4f, 19.6f, 20f, 19.6f, 20f, 14f), cizgi(12f, 15.4f, 12f, 3.8f, w),
                        kirik(w, 7.4f, 8.2f, 12f, 3.6f, 16.6f, 8.2f));
            case ParcaSembol.SENKRON:
                return bir(donusOku(12f, 12f, 7.8f, 200f, 140f, w), donusOku(12f, 12f, 7.8f, 20f, 140f, w));
            case ParcaSembol.GECMIS:
                return bir(donusOku(12f, 12f, 8.4f, 150f, -300f, w), cizgi(12f, 12f, 12f, 7.6f, w),
                        cizgi(12f, 12f, 15f, 13.8f, w));
            case ParcaSembol.CUBUK_GRAFIK:
                return bir(rr(3.8f, 12f, 8.2f, 20.6f, 1.6f), rr(9.8f, 7f, 14.2f, 20.6f, 1.6f),
                        rr(15.8f, 3.4f, 20.2f, 20.6f, 1.6f));
            case ParcaSembol.PASTA_GRAFIK:
                return bir(eksi(c(11f, 13f, 8.2f), dilim(11f, 13f, 9.4f, -90f, 90f)),
                        tasi(dilim(11f, 13f, 8.2f, -90f, 90f), 1.8f, -1.8f));
            case ParcaSembol.HEDEF:
                return bir(halka(12f, 12f, 9f, w), halka(12f, 12f, 5.2f, w), c(12f, 12f, 1.9f));
            case ParcaSembol.FIS:
                return bir(rr(8.3f, 2.4f, 10.5f, 7.8f, 1.1f), rr(13.5f, 2.4f, 15.7f, 7.8f, 1.1f),
                        cokgen(1.1f, 6f, 7.4f, 18f, 7.4f, 18f, 11.6f, 14.6f, 15.8f, 9.4f, 15.8f, 6f, 11.6f),
                        cizgi(12f, 15.6f, 12f, 21.4f, w));
            case ParcaSembol.PIL_SARJ: {
                float k = Math.max(1.3f, w * 0.75f);
                return bir(cerceve(2.4f, 7f, 19.4f, 17f, 3.2f, k), rr(20.2f, 10.2f, 21.8f, 13.8f, 0.8f),
                        cokgen(0.35f, 12.4f, 8.8f, 8.2f, 12.8f, 10.8f, 12.8f, 9.6f, 15.4f, 14.2f, 11.2f, 11.6f, 11.2f));
            }
            case ParcaSembol.HOPARLOR_KAPALI:
                return bir(cokgen(0.8f, 3f, 9f, 7f, 9f, 12f, 4.6f, 12f, 19.4f, 7f, 15f, 3f, 15f),
                        cizgi(15.4f, 9.4f, 20.6f, 14.6f, w), cizgi(20.6f, 9.4f, 15.4f, 14.6f, w));
            case ParcaSembol.YON_OKU:
                return cokgen(0.7f, 20.4f, 3.6f, 12.6f, 20.6f, 11f, 13f, 3.6f, 11.4f);
            case ParcaSembol.KISI_EKLE:
                return bir(c(9.4f, 7.6f, 3.8f), omuz(9.4f, 13.2f, 6.8f, 20.6f), cizgi(19.4f, 8f, 19.4f, 14f, w),
                        cizgi(16.4f, 11f, 22f, 11f, w));
            case ParcaSembol.KISILER: {
                Path on = bir(c(9.2f, 8.6f, 3.6f), omuz(9.2f, 14.2f, 6.4f, 21f));
                Path arka = bir(c(15.8f, 6.8f, 3.2f), omuz(15.8f, 11.8f, 5.6f, 18.6f));
                Path genis = bir(c(9.2f, 8.6f, 5f), omuz(9.2f, 12.8f, 7.8f, 22f));
                return bir(eksi(arka, genis), on);
            }
            case ParcaSembol.CIFT_ONAY: {
                Path bir1 = kirik(w, 2.4f, 12.8f, 6.4f, 16.8f, 14f, 8.2f);
                return bir(bir1, kirik(w, 10.8f, 15.2f, 12.4f, 16.8f, 20.6f, 8.2f));
            }
            case ParcaSembol.SEKMELER: {
                float k = Math.max(1.3f, w * 0.75f);
                Path arka = eksi(cerceve(8f, 3f, 21f, 16f, 3.2f, k), rr(1.8f, 6.8f, 17.2f, 22.2f, 4f));
                return bir(arka, rr(3f, 8f, 16f, 21f, 3.2f));
            }
            case ParcaSembol.YUKSELIS:
                return bir(kirik(w, 3f, 17.4f, 9f, 11.4f, 13f, 15.4f, 20.6f, 7.8f),
                        kirik(w, 15f, 7.6f, 20.8f, 7.6f, 20.8f, 13.4f));
            case ParcaSembol.YUZDE:
                return bir(cizgi(18.6f, 5.4f, 5.4f, 18.6f, w), halka(7.2f, 7.2f, 2.6f, w), halka(16.8f, 16.8f, 2.6f, w));
            case ParcaSembol.HESAP_MAKINESI: {
                Path kes = rr(7f, 5f, 17f, 9f, 1.1f);
                for (float x : new float[] {8.6f, 12f, 15.4f}) {
                    for (float y : new float[] {12.4f, 15.4f, 18.4f}) kes.op(c(x, y, 1.15f), Path.Op.UNION);
                }
                return eksi(rr(4.6f, 2.6f, 19.4f, 21.4f, 3.2f), kes);
            }
            case ParcaSembol.OYUN_KOLU: {
                Path p = new Path();
                p.moveTo(7f, 6.6f);
                p.lineTo(17f, 6.6f);
                p.cubicTo(20.4f, 6.6f, 22f, 10f, 22f, 14.6f);
                p.cubicTo(22f, 18f, 20.6f, 19.4f, 19f, 19.4f);
                p.cubicTo(17.4f, 19.4f, 16.4f, 17.6f, 15.4f, 16f);
                p.lineTo(8.6f, 16f);
                p.cubicTo(7.6f, 17.6f, 6.6f, 19.4f, 5f, 19.4f);
                p.cubicTo(3.4f, 19.4f, 2f, 18f, 2f, 14.6f);
                p.cubicTo(2f, 10f, 3.6f, 6.6f, 7f, 6.6f);
                p.close();
                return eksi(p, cizgi(6.2f, 11.4f, 9.8f, 11.4f, w * 0.75f), cizgi(8f, 9.6f, 8f, 13.2f, w * 0.75f),
                        c(15.6f, 10.4f, 1.05f), c(17.8f, 12.6f, 1.05f));
            }
            case ParcaSembol.YAPBOZ:
                return eksi(bir(rr(4f, 7f, 17f, 20.4f, 2.2f), c(10.5f, 6.4f, 2.5f), c(17.6f, 13.6f, 2.5f)),
                        c(4f, 13.6f, 2.3f), c(10.5f, 20.4f, 2.3f));
            case ParcaSembol.SAAT_DILIMI:
                return bir(eksi(kucukKure(w), c(17.2f, 17.2f, 6f)), halka(17.2f, 17.2f, 4.2f, w * 0.8f),
                        cizgi(17.2f, 17.2f, 17.2f, 14.8f, w * 0.7f), cizgi(17.2f, 17.2f, 19f, 17.2f, w * 0.7f));
            case ParcaSembol.GUNCELLEME:
                return bir(donusOku(12f, 12f, 8.6f, 300f, 300f, w), cizgi(12f, 7.6f, 12f, 15.2f, w),
                        kirik(w, 9f, 12.6f, 12f, 15.6f, 15f, 12.6f));
            case ParcaSembol.ERISILEBILIRLIK:
                return bir(halka(12f, 12f, 9.8f, w * 0.75f), c(12f, 6.8f, 1.7f), cizgi(6.6f, 9.8f, 17.4f, 9.8f, w),
                        cizgi(12f, 9.8f, 12f, 14f, w), kirik(w, 9.2f, 18.8f, 12f, 13.8f, 14.8f, 18.8f));
            case ParcaSembol.DIL: {
                Path on = eksi(rr(2.6f, 2.8f, 14.6f, 13.2f, 2.8f), kirik(w * 0.7f, 5.8f, 10.8f, 8.6f, 4.8f, 11.4f,
                        10.8f), cizgi(6.8f, 8.8f, 10.4f, 8.8f, w * 0.6f));
                Path kuyruk = cokgen(0.4f, 4.6f, 12.4f, 4.6f, 15.6f, 8f, 12.4f);
                Path arka = eksi(cerceve(9.6f, 9.2f, 21.4f, 19.6f, 2.8f, Math.max(1.2f, w * 0.7f)),
                        rr(1.4f, 1.6f, 15.8f, 14.4f, 3.6f));
                return bir(on, kuyruk, arka, cokgen(0.4f, 18.6f, 19f, 18.6f, 21.8f, 15.6f, 19f));
            }
            case ParcaSembol.DEPOLAMA:
                return eksi(rr(2.8f, 6f, 21.2f, 18f, 2.8f), cizgi(2f, 10.6f, 22f, 10.6f, w * 0.5f),
                        rr(5.8f, 13.2f, 12f, 14.8f, 0.7f), c(17.2f, 14f, 1.15f));
            case ParcaSembol.GIZLILIK:
                return eksi(kalkanYolu(), c(12f, 10.4f, 2.1f), rr(11.1f, 11.2f, 12.9f, 15.8f, 0.7f));
            case ParcaSembol.BAGLI_CIHAZLAR: {
                Path laptop = bir(cerceve(3.8f, 5f, 16.8f, 14.6f, 1.8f, Math.max(1.2f, w * 0.7f)),
                        cizgi(2.4f, 17.4f, 14.6f, 17.4f, w));
                Path tel = rr(15.6f, 8.8f, 21.6f, 19.8f, 1.8f);
                return bir(eksi(laptop, rr(14.4f, 7.6f, 22.8f, 21f, 2.4f)), tel);
            }
            case ParcaSembol.NFC:
                return bir(yay(5.4f, 12f, 3.6f, -55f, 110f, w), yay(5.4f, 12f, 7.6f, -50f, 100f, w),
                        yay(5.4f, 12f, 11.6f, -45f, 90f, w));
            case ParcaSembol.YANSITMA:
                return bir(eksi(rr(2.6f, 3.6f, 21.4f, 17f, 2.8f), rr(4.3f, 5.3f, 19.7f, 15.3f, 1.4f),
                        cokgen(0.4f, 7f, 18.4f, 17f, 18.4f, 12f, 13.2f)),
                        cokgen(0.6f, 7.6f, 20.8f, 16.4f, 20.8f, 12f, 15.8f));
            case ParcaSembol.YEDEK:
                return eksi(ParcaSembol.bulut(0f, 0f, 1f), donusOku(12.4f, 15f, 3.2f, 200f, 270f, w * 0.8f));
            case ParcaSembol.SIFIRLA:
                return bir(donusOku(12f, 12.6f, 8f, 250f, -300f, w), c(12f, 12.6f, 1.9f));
            case ParcaSembol.HAKKINDA:
                return bir(telefonGovdesi(w), cizgi(12f, 11.4f, 12f, 16.6f, w), c(12f, 8.6f, 1.2f));
            case ParcaSembol.GELISTIRICI: {
                Path sol = new Path();
                sol.moveTo(9f, 3.6f);
                sol.cubicTo(6.6f, 3.6f, 7f, 5.6f, 7f, 8f);
                sol.cubicTo(7f, 10.4f, 6.4f, 12f, 4.4f, 12f);
                sol.cubicTo(6.4f, 12f, 7f, 13.6f, 7f, 16f);
                sol.cubicTo(7f, 18.4f, 6.6f, 20.4f, 9f, 20.4f);
                Path s = cizgiYol(sol, w);
                return bir(s, aynala(s), c(12f, 12f, 1.3f));
            }
            case ParcaSembol.AILE: {
                Path cocuk = bir(c(12f, 13.4f, 2.3f), omuz(12f, 17f, 3.8f, 21.4f));
                Path buyuk = bir(c(6.8f, 6.4f, 2.9f), omuz(6.8f, 10.6f, 4.8f, 18.4f), c(17.2f, 6.4f, 2.9f),
                        omuz(17.2f, 10.6f, 4.8f, 18.4f));
                Path genis = bir(c(12f, 13.4f, 3.6f), omuz(12f, 15.6f, 5.2f, 23f));
                return bir(eksi(buyuk, genis), cocuk);
            }
            default:
                return null;
        }
    }

    /** Turkish names of this set (for galleries and accessibility). */
    static String ad(int id) {
        switch (id) {
            case ParcaSembol.KALKAN: return "Kalkan";
            case ParcaSembol.ANAHTAR: return "Anahtar";
            case ParcaSembol.PARMAK_IZI: return "Parmak izi";
            case ParcaSembol.YUZ_TANIMA: return "Yüz tanıma";
            case ParcaSembol.EL: return "El";
            case ParcaSembol.CIP: return "Çip";
            case ParcaSembol.AKILLI_TELEFON: return "Telefon";
            case ParcaSembol.TITRESIM: return "Titreşim";
            case ParcaSembol.ALARM: return "Alarm";
            case ParcaSembol.KRONOMETRE: return "Kronometre";
            case ParcaSembol.KUM_SAATI: return "Kum saati";
            case ParcaSembol.HARITA: return "Harita";
            case ParcaSembol.PUSULA: return "Pusula";
            case ParcaSembol.ARABA: return "Araba";
            case ParcaSembol.CANTA: return "Alışveriş çantası";
            case ParcaSembol.SEPET: return "Sepet";
            case ParcaSembol.KART: return "Kart";
            case ParcaSembol.CUZDAN: return "Cüzdan";
            case ParcaSembol.HEDIYE: return "Hediye";
            case ParcaSembol.KUPA: return "Kupa";
            case ParcaSembol.ATES: return "Ateş";
            case ParcaSembol.YAPRAK: return "Yaprak";
            case ParcaSembol.NABIZ: return "Nabız";
            case ParcaSembol.YATAK: return "Uyku";
            case ParcaSembol.FINCAN: return "Fincan";
            case ParcaSembol.CATAL_BICAK: return "Yemek";
            case ParcaSembol.BINA: return "Bina";
            case ParcaSembol.MEZUN: return "Eğitim";
            case ParcaSembol.KITAP: return "Kitap";
            case ParcaSembol.GAZETE: return "Haberler";
            case ParcaSembol.VIDEO: return "Video";
            case ParcaSembol.FILM: return "Film";
            case ParcaSembol.TELEVIZYON: return "Televizyon";
            case ParcaSembol.MONITOR: return "Monitör";
            case ParcaSembol.TABLET: return "Tablet";
            case ParcaSembol.YAZICI: return "Yazıcı";
            case ParcaSembol.HAFIZA_KARTI: return "Hafıza kartı";
            case ParcaSembol.SUNUCU: return "Sunucu";
            case ParcaSembol.VERITABANI: return "Veritabanı";
            case ParcaSembol.KOD: return "Kod";
            case ParcaSembol.TERMINAL: return "Terminal";
            case ParcaSembol.BOCEK: return "Hata ayıklama";
            case ParcaSembol.INGILIZ_ANAHTARI: return "Araçlar";
            case ParcaSembol.CEKIC: return "Çekiç";
            case ParcaSembol.FIRCA: return "Fırça";
            case ParcaSembol.PALET: return "Palet";
            case ParcaSembol.DAMLALIK: return "Damlalık";
            case ParcaSembol.YAZI_TIPI: return "Yazı tipi";
            case ParcaSembol.KIRP: return "Kırp";
            case ParcaSembol.DONDUR: return "Döndür";
            case ParcaSembol.YAKINLASTIR: return "Yakınlaştır";
            case ParcaSembol.UZAKLASTIR: return "Uzaklaştır";
            case ParcaSembol.KILIT_ACIK: return "Kilit açık";
            case ParcaSembol.BAGLANTI_KOPUK: return "Bağlantıyı kaldır";
            case ParcaSembol.BULUT_YUKLE: return "Buluta yükle";
            case ParcaSembol.BULUT_INDIR: return "Buluttan indir";
            case ParcaSembol.YUKLE: return "Yükle";
            case ParcaSembol.SENKRON: return "Eşzamanla";
            case ParcaSembol.GECMIS: return "Geçmiş";
            case ParcaSembol.CUBUK_GRAFIK: return "Çubuk grafik";
            case ParcaSembol.PASTA_GRAFIK: return "Pasta grafik";
            case ParcaSembol.HEDEF: return "Hedef";
            case ParcaSembol.FIS: return "Fiş";
            case ParcaSembol.PIL_SARJ: return "Şarj oluyor";
            case ParcaSembol.GOZ_KAPALI: return "Gizle";
            case ParcaSembol.HOPARLOR_KAPALI: return "Ses kapalı";
            case ParcaSembol.MIKROFON_KAPALI: return "Mikrofon kapalı";
            case ParcaSembol.YON_OKU: return "Yol tarifi";
            case ParcaSembol.KISI_EKLE: return "Kişi ekle";
            case ParcaSembol.KISILER: return "Kişiler";
            case ParcaSembol.CIFT_ONAY: return "Okundu";
            case ParcaSembol.SEKMELER: return "Sekmeler";
            case ParcaSembol.YUKSELIS: return "Yükseliş";
            case ParcaSembol.YUZDE: return "Yüzde";
            case ParcaSembol.HESAP_MAKINESI: return "Hesap makinesi";
            case ParcaSembol.OYUN_KOLU: return "Oyun";
            case ParcaSembol.YAPBOZ: return "Eklentiler";
            case ParcaSembol.SAAT_DILIMI: return "Saat dilimi";
            case ParcaSembol.GUNCELLEME: return "Sistem güncellemesi";
            case ParcaSembol.ERISILEBILIRLIK: return "Erişilebilirlik";
            case ParcaSembol.DIL: return "Dil";
            case ParcaSembol.DEPOLAMA: return "Depolama";
            case ParcaSembol.GIZLILIK: return "Gizlilik";
            case ParcaSembol.BAGLI_CIHAZLAR: return "Bağlı cihazlar";
            case ParcaSembol.NFC: return "NFC";
            case ParcaSembol.YANSITMA: return "Ekran yansıtma";
            case ParcaSembol.YEDEK: return "Yedekleme";
            case ParcaSembol.SIFIRLA: return "Sıfırla";
            case ParcaSembol.HAKKINDA: return "Telefon hakkında";
            case ParcaSembol.GELISTIRICI: return "Geliştirici";
            case ParcaSembol.AILE: return "Aile";
            case ParcaSembol.SILGI: return "Silgi";
            case ParcaSembol.YAPISTIR: return "Yapıştır";
            case ParcaSembol.CEVIR_YATAY: return "Yatay çevir";
            case ParcaSembol.CEVIR_DIKEY: return "Dikey çevir";
            case ParcaSembol.ONE_GETIR: return "Öne getir";
            case ParcaSembol.MATRIS: return "Matris";
            case ParcaSembol.FARE: return "Fare";
            case ParcaSembol.DUR: return "Durdur";
            case ParcaSembol.GONDER: return "Gönder";
            case ParcaSembol.DOSYA: return "Dosya";
            case ParcaSembol.BUYUK_HARF: return "Büyük harf";
            case ParcaSembol.HARF_SIL: return "Sil";
            case ParcaSembol.SINYAL: return "Sinyal";
            default: return null;
        }
    }
}
