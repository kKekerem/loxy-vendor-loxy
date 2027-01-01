/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.anaekran;

import android.Manifest;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.ContentUris;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.net.Uri;
import android.provider.AlarmClock;
import android.provider.CalendarContract;
import android.text.TextPaint;
import android.text.TextUtils;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySquircle;
import com.loxy.parca.ParcaIkonKutusu;
import com.loxy.parca.ParcaSembol;
import com.loxy.parca.ParcaUygulamaSimgesi;
import com.loxy.parca.ParcaYazi;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * Draws Loxy's own home screen widgets from REAL data ({@link EvVeri}): the phone's time and world clocks, the
 * weather where the phone is, the calendar's events, the batteries of the phone and its Bluetooth devices, the
 * gallery's photos, the media that plays, the steps counted today and the user's own notes. Nothing is invented: a
 * source without data shows its real state ("Takvim izni yok · İzin ver", "Çalan bir şey yok").
 *
 * <p>Each widget has three sizes laid out on their own (small 2×2, medium 4×2, large 4×4), the iOS look (content
 * on THE glass the host draws, white ink) and the Material 3 look (a tonal surface cut in an M3 Expressive shape).
 * While drawing, every widget records its touch regions; {@link #dokun} answers what a tap at a point does.
 * Lengths are in phone dp × [u]. Nothing drawn here has square corners: inner surfaces are continuous-corner
 * squircles or capsules.
 *
 * <p>Looks (10 Dec, card 161.21): {@link Gorunum#CAM} white ink on THE glass, {@link Gorunum#TAM_RENK} the M3
 * tonal surface, {@link Gorunum#TONLU} — the reference's tinted mode: the whole widget (photo included) in one
 * tint, the same hue as the tinted app icons ({@link ParcaIkonKutusu#tonHue}) — and {@link Gorunum#GECE}, StandBy's
 * night look: red ink on black so it does not light the room. Tinted and night are one colour filter over the
 * glass look, so every widget follows them without its own code.
 */
public final class EvWidgetCizici {

    /** What a tap on a widget does; the host carries it out. */
    public static final class Eylem {
        public enum Tur {
            /** Start [niyet]. */
            AC,
            /** Send [bekleyen] (a media session's own activity). */
            BEKLEYEN,
            /** Ask for [izinler]. */
            IZIN,
            MUZIK_OYNAT, MUZIK_ILERI, MUZIK_GERI,
            /** Seek to [oran] of the track. */
            MUZIK_GIT,
            FOTO_SONRAKI,
            HAVA_YENILE,
            /** Tick / untick note [kimlik]. */
            NOT_ISARETLE,
            /** Open the notes sheet. */
            NOT_SAYFASI,
            /** Open notification [anahtar] (what it points to, as a tap on it in the shade). */
            BILDIRIM_AC,
            /** Ask for notification access (the user allows it in Settings). */
            BILDIRIM_IZNI,
            /** Switch [kimlik] (an {@link EvSistem.Anahtar} ordinal): directly where allowed, else its panel. */
            SISTEM_DEGISTIR,
            /** Set the brightness to [oran]. */
            PARLAKLIK,
            /** Set the media volume to [oran]. */
            SES,
            HIC
        }

        public final Tur tur;
        public Intent niyet;
        public PendingIntent bekleyen;
        public String[] izinler;
        public long kimlik;
        public boolean deger;
        public float oran;
        public String anahtar;

        Eylem(Tur t) {
            tur = t;
        }

        static Eylem ac(Intent i) {
            Eylem e = new Eylem(Tur.AC);
            e.niyet = i;
            return e;
        }

        static Eylem izin(String... izin) {
            Eylem e = new Eylem(Tur.IZIN);
            e.izinler = izin;
            return e;
        }
    }

    private static final class Bolge {
        final RectF r = new RectF();
        final Eylem e;

        Bolge(RectF r, Eylem e) {
            this.r.set(r);
            this.e = e;
        }
    }

    /** The widget looks. */
    public enum Gorunum {
        CAM, TAM_RENK, TONLU, GECE
    }

    /** What a glass-look widget turns into (TONLU when the icons are tinted; GECE for StandBy at night). */
    private Gorunum mCamGorunumu = Gorunum.CAM;
    private final Paint mFiltre = new Paint();
    private float mFiltreHue = -1f;
    private float mFiltreDoy = -1f;
    private Gorunum mFiltreTur;

    /** Widget size classes. */
    private enum Boy {
        KUCUK, ORTA, BUYUK
    }

    /** The inks of one look. */
    private static final class Murekkep {
        int ana;
        int ikinci;
        int ucuncu;
        int yuzey;
        int vurgu;
        int kirmizi;
        boolean m3;
    }

    /** Tonal pairs (container, on-container, accent) per widget, M3 style. */
    private static final int[][] TON = {
            {0xFFE9DDFF, 0xFF22005D, 0xFF6750A4}, // parca: tam renkli görünümün tonu, saat
            {0xFFD3E4FF, 0xFF001C38, 0xFF0061A4}, // parca: tam renkli görünümün tonu, hava
            {0xFFFFDAD6, 0xFF410002, 0xFFBA1A1A}, // parca: tam renkli görünümün tonu, takvim
            {0xFFC4EED0, 0xFF00210F, 0xFF146C2E}, // parca: tam renkli görünümün tonu, pil
            {0xFF000000, 0xFFFFFFFF, 0xFFFFFFFF}, // parca: tam renkli görünümün tonu, foto
            {0xFFFFD9E2, 0xFF3E001D, 0xFFB90063}, // parca: tam renkli görünümün tonu, müzik
            {0xFFB8F1E6, 0xFF00201C, 0xFF006A60}, // parca: tam renkli görünümün tonu, adım
            {0xFFFFF2B0, 0xFF231B00, 0xFF725C00}, // parca: tam renkli görünümün tonu, not
            {0xFFFFDBCF, 0xFF380D00, 0xFFA23F16}, // parca: tam renkli görünümün tonu, bildirim
            {0xFFD8E2FF, 0xFF001A41, 0xFF3D5BA9}, // parca: tam renkli görünümün tonu, kişiler
            {0xFFE0E3E8, 0xFF181C20, 0xFF3F6380}, // parca: tam renkli görünümün tonu, denetim
    };

    private static final String[] DUNYA = {"Europe/London", "America/New_York", "Asia/Tokyo", "Asia/Dubai",
            "Europe/Berlin", "America/Los_Angeles"};
    private static final Locale TR = new Locale("tr", "TR");

    private final Paint mP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mCizgi = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mYazi = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mR = new RectF();
    private final RectF mR2 = new RectF();
    private final Matrix mM = new Matrix();
    private final Bitmap mDuvar;
    private final Map<Integer, ParcaSembol> mSembol = new HashMap<>();
    private final Map<EvModeli.Oge, List<Bolge>> mBolgeler = new HashMap<>();
    private final Murekkep mInk = new Murekkep();
    private EvVeri mV;
    /** Content → widget coordinates for the touch regions (the content may be scaled down). */
    private final Matrix mIcM = new Matrix();
    private List<Bolge> mSimdiki;

    public EvWidgetCizici(Bitmap duvar) {
        mDuvar = duvar;
        mCizgi.setStyle(Paint.Style.STROKE);
        mCizgi.setStrokeCap(Paint.Cap.ROUND);
        mYazi.setSubpixelText(true);
    }

    /** What the glass look becomes: {@link Gorunum#CAM} (as is), {@link Gorunum#TONLU} or {@link Gorunum#GECE}. */
    public void camGorunumu(Gorunum g) {
        mCamGorunumu = g == null || g == Gorunum.TAM_RENK ? Gorunum.CAM : g;
    }

    public Gorunum camGorunumu() {
        return mCamGorunumu;
    }

    /**
     * The monochrome filter: the luminance of what is drawn, carried by one colour (the icon tint, or StandBy red),
     * alpha kept.
     */
    private Paint filtre(Gorunum g) {
        float h = ParcaIkonKutusu.tonHue();
        float dy = ParcaIkonKutusu.tonDoygunluk();
        if (g == mFiltreTur && (g == Gorunum.GECE || (h == mFiltreHue && dy == mFiltreDoy))) return mFiltre;
        mFiltreTur = g;
        mFiltreHue = h;
        mFiltreDoy = dy;
        int renk = g == Gorunum.GECE ? LoxyColors.RED[1]
                : android.graphics.Color.HSVToColor(new float[] {h, dy * 0.82f, 1f});
        float rr = ((renk >> 16) & 0xFF) / 255f;
        float gg = ((renk >> 8) & 0xFF) / 255f;
        float bb = (renk & 0xFF) / 255f;
        float[] l = {0.2126f, 0.7152f, 0.0722f};
        android.graphics.ColorMatrix m = new android.graphics.ColorMatrix(new float[] {
                rr * l[0], rr * l[1], rr * l[2], 0, 0,
                gg * l[0], gg * l[1], gg * l[2], 0, 0,
                bb * l[0], bb * l[1], bb * l[2], 0, 0,
                0, 0, 0, g == Gorunum.GECE ? 0.85f : 1f, 0});
        mFiltre.setColorFilter(new android.graphics.ColorMatrixColorFilter(m));
        return mFiltre;
    }

    /** The real data to draw; without it the widgets say they are waiting for it. */
    public void setVeri(EvVeri v) {
        mV = v;
    }

    public EvVeri veri() {
        return mV;
    }

    private ParcaSembol s(int id) {
        ParcaSembol p = mSembol.get(id);
        if (p == null) {
            p = ParcaSembol.of(id, ParcaSembol.Agirlik.YARI_KALIN);
            mSembol.put(id, p);
        }
        return p;
    }

    /** The widget's outline (for the glass host's clip, or for the M3 fill). */
    public Path sekil(EvModeli.Oge o, RectF r, boolean m3) {
        if (m3 && o.sekil != null) return M3Sekil.yol(o.sekil, r);
        return M3Sekil.yol(M3Sekil.Tur.KARE, r);
    }

    /**
     * How long until [o] must be drawn again for the time alone (a ticking second hand, a playing track's
     * position); {@link Long#MAX_VALUE} when only new data changes it.
     */
    public long yenilemeMs(EvModeli.Oge o) {
        if (o.widget == null) return Long.MAX_VALUE;
        switch (o.widget) {
            case SAAT:
                return 1000 - System.currentTimeMillis() % 1000;
            case MUZIK: {
                EvMuzik.Calan k = mV == null ? null : mV.muzik.calan();
                return k != null && k.caliyor ? 1000 - System.currentTimeMillis() % 1000 : Long.MAX_VALUE;
            }
            case BILDIRIM:
                // "şimdi" → "1 dk" → …: the times move on each minute
                return 60_000L - System.currentTimeMillis() % 60_000L;
            default:
                return Long.MAX_VALUE;
        }
    }

    /** What a tap at ([x], [y]) on [o] does (null = nothing). */
    public Eylem dokun(EvModeli.Oge o, float x, float y) {
        List<Bolge> l = mBolgeler.get(o);
        if (l == null) return null;
        for (int i = l.size() - 1; i >= 0; i--) {
            if (l.get(i).r.contains(x, y)) return l.get(i).e;
        }
        return null;
    }

    /** Forgets [o]'s regions (the widget was removed). */
    public void unut(EvModeli.Oge o) {
        mBolgeler.remove(o);
    }

    private void bolge(float l, float t, float r, float b, Eylem e) {
        if (mSimdiki == null || e == null) return;
        mR2.set(l, t, r, b);
        mIcM.mapRect(mR2);
        mSimdiki.add(new Bolge(mR2, e));
    }

    private void bolge(RectF r, Eylem e) {
        bolge(r.left, r.top, r.right, r.bottom, e);
    }

    // ------------------------------------------------------------------ the frame

    /**
     * @param m3 Material 3 look: draw the tonal surface in the widget's shape; false: content only (the host draws
     *           THE glass behind)
     */
    public void ciz(Canvas c, EvModeli.Oge o, RectF r, boolean m3, float u, float alfa) {
        ciz(c, o, r, m3 ? Gorunum.TAM_RENK : mCamGorunumu, u, alfa);
    }

    /** Draws [o] in look [g] (see {@link Gorunum}). */
    public void ciz(Canvas c, EvModeli.Oge o, RectF r, Gorunum g, float u, float alfa) {
        if (g == Gorunum.TONLU || g == Gorunum.GECE) {
            if (g == Gorunum.GECE) {
                // StandBy at night: black under the red ink (no glass light)
                mP.setColor(0xFF000000);
                mP.setAlpha(Math.round(255 * alfa));
                c.drawPath(sekil(o, r, false), mP);
            }
            int kat = c.saveLayer(r, filtre(g));
            cizAsil(c, o, r, false, u, alfa);
            c.restoreToCount(kat);
            return;
        }
        cizAsil(c, o, r, g == Gorunum.TAM_RENK, u, alfa);
    }

    private void cizAsil(Canvas c, EvModeli.Oge o, RectF r, boolean m3, float u, float alfa) {
        int[] ton = TON[o.widget.ordinal()];
        mInk.m3 = m3;
        if (m3) {
            mInk.ana = ton[1];
            mInk.ikinci = (ton[1] & 0x00FFFFFF) | 0xB8000000;
            mInk.ucuncu = (ton[1] & 0x00FFFFFF) | 0x73000000;
            mInk.yuzey = (ton[1] & 0x00FFFFFF) | 0x1F000000;
            mInk.vurgu = ton[2];
            mInk.kirmizi = LoxyColors.RED_HC[0];
        } else {
            mInk.ana = 0xFFFFFFFF;
            mInk.ikinci = 0xB8FFFFFF;
            mInk.ucuncu = 0x73FFFFFF;
            mInk.yuzey = 0x29FFFFFF;
            mInk.vurgu = 0xFFFFFFFF;
            mInk.kirmizi = LoxyColors.RED[1];
        }
        List<Bolge> bolgeler = new ArrayList<>();
        mSimdiki = bolgeler;
        mIcM.reset();
        RectF k = new RectF(r);
        boolean foto = o.widget == EvModeli.WidgetTur.FOTO;
        if (m3) {
            Path p = sekil(o, r, true);
            if (!foto) {
                mP.setColor(ton[0]);
                mP.setAlpha(Math.round(255 * alfa));
                c.drawPath(p, mP);
            }
            // round shapes keep their content in the inscribed square
            if (o.sekil != null && o.sekil != M3Sekil.Tur.KARE && o.sekil != M3Sekil.Tur.KAPSUL
                    && o.sekil != M3Sekil.Tur.KEMER) {
                float s = Math.min(r.width(), r.height()) * 0.72f;
                k.set(r.centerX() - s / 2f, r.centerY() - s / 2f, r.centerX() + s / 2f, r.centerY() + s / 2f);
            }
        }
        if (foto) {
            // the photo fills the whole shape; its text sits on it
            fotoCiz(c, o, r, m3, u, alfa);
            mBolgeler.put(o, bolgeler);
            mSimdiki = null;
            return;
        }
        // content keeps off the edge like iOS: 16 of 158 on a small widget
        if (k.width() == r.width()) {
            float ic = Math.min(16 * u, Math.min(r.width(), r.height()) * 0.1f);
            k.inset(ic, ic);
        }
        Boy boy = boy(o);
        // small surfaces (a cell in a sheet, an inscribed square) scale their content down
        float tasarimW = boy == Boy.KUCUK ? 126 : 300;
        float tasarimH = boy == Boy.BUYUK ? 300 : 126;
        float olc = Math.min(1f, Math.min(k.width() / (tasarimW * u), k.height() / (tasarimH * u)));
        if (olc < 0.999f) {
            c.save();
            c.scale(olc, olc, k.left, k.top);
            mIcM.setScale(olc, olc, k.left, k.top);
            k.set(k.left, k.top, k.left + k.width() / olc, k.top + k.height() / olc);
            icerik(c, o, k, boy, u, alfa);
            c.restore();
        } else {
            icerik(c, o, k, boy, u, alfa);
        }
        mBolgeler.put(o, bolgeler);
        mSimdiki = null;
    }

    private static Boy boy(EvModeli.Oge o) {
        if (o.boy >= 3) return Boy.BUYUK;
        if (o.en >= 3) return Boy.ORTA;
        return Boy.KUCUK;
    }

    /** The widget being drawn (its own settings: the clock's cities). */
    private EvModeli.Oge mOge;

    private void icerik(Canvas c, EvModeli.Oge o, RectF k, Boy b, float u, float a) {
        mOge = o;
        switch (o.widget) {
            case SAAT:
                saat(c, k, b, u, a);
                break;
            case HAVA:
                hava(c, k, b, u, a);
                break;
            case TAKVIM:
                takvim(c, k, b, u, a);
                break;
            case PIL:
                pil(c, k, b, u, a);
                break;
            case MUZIK:
                muzik(c, k, b, u, a);
                break;
            case ADIM:
                adim(c, k, b, u, a);
                break;
            case NOT:
                not(c, k, b, u, a);
                break;
            case BILDIRIM:
                bildirim(c, k, b, u, a);
                break;
            case KISILER:
                kisiler(c, k, b, u, a);
                break;
            case DENETIM:
                denetim(c, k, b, u, a);
                break;
            default:
                break;
        }
    }

    /** The common "nothing to show" face: symbol, title, the source's own reason, what a tap does. */
    private void bos(Canvas c, RectF k, float u, float a, int sembol, String baslik, String neden, String eylem) {
        float x = k.left;
        sembol(c, s(sembol), x + 11 * u, k.top + 11 * u, 22 * u, mInk.ikinci, a);
        yazi(c, baslik, x, k.top + 44 * u, 15 * u, 650, mInk.ana, a, Paint.Align.LEFT, k.width());
        float y = k.top + 62 * u;
        if (neden != null) {
            y = satirlar(c, neden, x, y, 12.5f * u, 500, mInk.ikinci, a, k.width(), 3, 16 * u);
        }
        if (eylem != null) {
            float w = olc(eylem, 12.5f * u, 650) + 22 * u;
            float ust = Math.min(k.bottom - 26 * u, y + 4 * u);
            kapsul(c, x, ust, x + w, ust + 26 * u, mInk.yuzey, a);
            yazi(c, eylem, x + 11 * u, ust + 17.5f * u, 12.5f * u, 650, mInk.ana, a, Paint.Align.LEFT, w);
        }
    }

    // ------------------------------------------------------------------ clock

    private void saat(Canvas c, RectF k, Boy b, float u, float a) {
        bolge(k, Eylem.ac(new Intent(AlarmClock.ACTION_SHOW_ALARMS)));
        TimeZone yerel = TimeZone.getDefault();
        if (b == Boy.KUCUK) {
            float rad = Math.min(k.width(), k.height()) / 2f;
            String sehir = EvSehirler.saatDilimiSehri();
            kadran(c, k.centerX(), k.centerY(), rad, yerel, kisaSehir(sehir), true, u, a);
            return;
        }
        if (b == Boy.ORTA) {
            List<String> bolgeler = bolgeler(4);
            float w = k.width() / 4f;
            float rad = Math.min(w * 0.42f, (k.height() - 40 * u) / 2f);
            for (int i = 0; i < 4; i++) {
                TimeZone z = TimeZone.getTimeZone(bolgeler.get(i));
                float cx = k.left + w * i + w / 2f;
                float cy = k.top + rad + 2 * u;
                kadran(c, cx, cy, rad, z, null, false, u, a);
                String ad = EvSehirler.bolgeSehri(bolgeler.get(i));
                yazi(c, ad, cx, cy + rad + 17 * u, 12.5f * u, 650, mInk.ana, a, Paint.Align.CENTER, w - 4 * u);
                yazi(c, fark(z), cx, cy + rad + 32 * u, 11 * u, 500, mInk.ikinci, a, Paint.Align.CENTER, w);
            }
            return;
        }
        // large: the time in digits, the date, the next alarm, then four world clocks
        Calendar t = Calendar.getInstance();
        String hm = String.format(Locale.ROOT, "%02d:%02d", t.get(Calendar.HOUR_OF_DAY), t.get(Calendar.MINUTE));
        mYazi.setFontFeatureSettings("tnum");
        yazi(c, hm, k.left - 2 * u, k.top + 62 * u, 68 * u, 250, mInk.ana, a, Paint.Align.LEFT, k.width());
        mYazi.setFontFeatureSettings(null);
        String tarih = EvTakvim.gunAdi(t, false) + ", " + t.get(Calendar.DAY_OF_MONTH) + " "
                + EvTakvim.ayAdi(t.get(Calendar.MONTH));
        yazi(c, tarih, k.left, k.top + 88 * u, 15 * u, 600, mInk.ikinci, a, Paint.Align.LEFT, k.width());
        String alarm = sonrakiAlarm();
        float ay = k.top + 116 * u;
        kapsul(c, k.left, ay - 17 * u, k.left + Math.min(k.width(), olc(alarm, 13 * u, 600) + 42 * u), ay + 9 * u,
                mInk.yuzey, a);
        sembol(c, s(ParcaSembol.ZIL), k.left + 16 * u, ay - 4 * u, 14 * u, mInk.ana, a);
        yazi(c, alarm, k.left + 30 * u, ay + 0.5f * u, 13 * u, 600, mInk.ana, a, Paint.Align.LEFT, k.width());
        List<String> bolgeler = bolgeler(4);
        float w = k.width() / 4f;
        float rad = Math.max(12 * u, Math.min(w * 0.4f, (k.bottom - ay - 70 * u) / 2f));
        for (int i = 0; i < 4; i++) {
            TimeZone z = TimeZone.getTimeZone(bolgeler.get(i));
            float cx = k.left + w * i + w / 2f;
            float cy = k.bottom - 40 * u - rad;
            kadran(c, cx, cy, rad, z, null, false, u, a);
            yazi(c, EvSehirler.bolgeSehri(bolgeler.get(i)), cx, cy + rad + 17 * u, 12.5f * u, 650, mInk.ana, a,
                    Paint.Align.CENTER, w - 4 * u);
            yazi(c, fark(z), cx, cy + rad + 32 * u, 11 * u, 500, mInk.ikinci, a, Paint.Align.CENTER, w);
        }
    }

    /** The world cities the user chose for this clock (the phone's zone first), else the automatic ones. */
    private List<String> bolgeler(int n) {
        List<String> secilen = mOge == null ? null : mOge.saatDilimleri;
        if (secilen == null || secilen.isEmpty()) return dunyaBolgeleri(n);
        List<String> l = new ArrayList<>();
        l.add(TimeZone.getDefault().getID());
        for (String z : secilen) {
            if (l.size() >= n) break;
            if (!l.contains(z)) l.add(z);
        }
        for (String z : dunyaBolgeleri(n + secilen.size())) {
            if (l.size() >= n) break;
            if (!l.contains(z)) l.add(z);
        }
        return l;
    }

    /** World cities offered for the clock widget (zone ids; their Turkish names come from {@link EvSehirler}). */
    public static final String[] SECILEBILIR_DILIMLER = {"Europe/London", "Europe/Paris", "Europe/Berlin",
            "Europe/Moscow", "Asia/Baku", "Asia/Dubai", "Asia/Tehran", "Asia/Kolkata", "Asia/Shanghai", "Asia/Tokyo",
            "Asia/Seoul", "Australia/Sydney", "Africa/Cairo", "America/New_York", "America/Chicago",
            "America/Los_Angeles", "America/Sao_Paulo"};

    /** The phone's zone first, then world cities not in the same offset. */
    public static List<String> dunyaBolgeleri(int n) {
        List<String> l = new ArrayList<>();
        l.add(TimeZone.getDefault().getID());
        long simdi = System.currentTimeMillis();
        for (String z : DUNYA) {
            if (l.size() >= n) break;
            TimeZone t = TimeZone.getTimeZone(z);
            boolean ayni = false;
            for (String v : l) {
                if (TimeZone.getTimeZone(v).getOffset(simdi) == t.getOffset(simdi)) ayni = true;
            }
            if (!ayni) l.add(z);
        }
        while (l.size() < n) l.add(DUNYA[l.size() % DUNYA.length]);
        return l;
    }

    /** "Bugün, +0 sa" style offset from the phone's zone. */
    public static String fark(TimeZone z) {
        long simdi = System.currentTimeMillis();
        int dk = (z.getOffset(simdi) - TimeZone.getDefault().getOffset(simdi)) / 60000;
        Calendar a = Calendar.getInstance();
        Calendar b = Calendar.getInstance(z);
        int gun = b.get(Calendar.DAY_OF_YEAR) - a.get(Calendar.DAY_OF_YEAR);
        if (Math.abs(gun) > 1) gun = -Integer.signum(gun);
        String g = gun == 0 ? "Bugün" : gun > 0 ? "Yarın" : "Dün";
        int m = Math.abs(dk);
        String sa = (dk >= 0 ? "+" : "−") + m / 60 + (m % 60 != 0 ? ":" + m % 60 : "");
        return g + ", " + sa + " sa";
    }

    private static String kisaSehir(String s) {
        if (s == null || s.isEmpty()) return "";
        String t = s.replace(" ", "");
        return (t.length() > 3 ? t.substring(0, 3) : t).toUpperCase(TR);
    }

    /**
     * One analog face in [z]: numerals on a large face, ticks on small ones; the face is light by day and dark by
     * night there (like a world clock); hour, minute and a second hand on the large face.
     */
    private void kadran(Canvas c, float cx, float cy, float rad, TimeZone z, String etiket, boolean saniye,
            float u, float a) {
        Calendar t = Calendar.getInstance(z);
        int sa24 = t.get(Calendar.HOUR_OF_DAY);
        boolean gunduz = sa24 >= 6 && sa24 < 18;
        int yuz = gunduz ? 0xFFFFFFFF : LoxyColors.CELL_DARK;
        int ink = gunduz ? LoxyColors.INK : 0xFFFFFFFF;
        int ink2 = gunduz ? 0x991C1C1E : 0x99FFFFFF;
        mP.setColor(yuz);
        mP.setAlpha(Math.round(255 * a));
        c.drawCircle(cx, cy, rad, mP);
        boolean buyuk = rad > 40 * u;
        if (buyuk) {
            mYazi.setTypeface(ParcaYazi.yuz(500));
            mYazi.setTextSize(rad * 0.2f);
            for (int i = 1; i <= 12; i++) {
                double ang = i * Math.PI / 6;
                float x = cx + (float) Math.sin(ang) * rad * 0.76f;
                float y = cy - (float) Math.cos(ang) * rad * 0.76f;
                yazi(c, String.valueOf(i), x, ParcaYazi.ortaTaban(mYazi, y), rad * 0.2f, 500, ink, a,
                        Paint.Align.CENTER, rad);
            }
            if (etiket != null) {
                yazi(c, etiket, cx, cy - rad * 0.3f, rad * 0.15f, 650, ink2, a, Paint.Align.CENTER, rad);
            }
        } else {
            for (int i = 0; i < 12; i++) {
                double ang = i * Math.PI / 6;
                float l = i % 3 == 0 ? 0.16f : 0.09f;
                int renk = i % 3 == 0 ? ink : ink2;
                mCizgi.setColor(renk);
                mCizgi.setAlpha(Math.round(Color.alpha(renk) * a));
                mCizgi.setStrokeWidth(Math.max(1f, rad * (i % 3 == 0 ? 0.05f : 0.035f)));
                c.drawLine(cx + (float) Math.sin(ang) * rad * (0.9f - l), cy - (float) Math.cos(ang) * rad
                        * (0.9f - l), cx + (float) Math.sin(ang) * rad * 0.9f, cy - (float) Math.cos(ang) * rad * 0.9f,
                        mCizgi);
            }
        }
        float sn = t.get(Calendar.SECOND);
        float dk = t.get(Calendar.MINUTE) + sn / 60f;
        float saat = t.get(Calendar.HOUR) + dk / 60f;
        mCizgi.setColor(ink);
        mCizgi.setAlpha(Math.round(255 * a));
        mCizgi.setStrokeWidth(rad * 0.075f);
        el(c, cx, cy, saat / 12f, rad * 0.5f, rad * 0.06f);
        mCizgi.setStrokeWidth(rad * 0.055f);
        el(c, cx, cy, dk / 60f, rad * 0.78f, rad * 0.06f);
        mP.setColor(ink);
        mP.setAlpha(Math.round(255 * a));
        c.drawCircle(cx, cy, rad * 0.06f, mP);
        if (saniye) {
            mCizgi.setColor(LoxyColors.ORANGE[1]);
            mCizgi.setAlpha(Math.round(255 * a));
            mCizgi.setStrokeWidth(Math.max(1f, rad * 0.022f));
            double as = sn / 60f * 2 * Math.PI;
            c.drawLine(cx - (float) Math.sin(as) * rad * 0.16f, cy + (float) Math.cos(as) * rad * 0.16f,
                    cx + (float) Math.sin(as) * rad * 0.84f, cy - (float) Math.cos(as) * rad * 0.84f, mCizgi);
            mP.setColor(LoxyColors.ORANGE[1]);
            mP.setAlpha(Math.round(255 * a));
            c.drawCircle(cx, cy, rad * 0.045f, mP);
            mP.setColor(yuz);
            mP.setAlpha(Math.round(255 * a));
            c.drawCircle(cx, cy, rad * 0.018f, mP);
        }
    }

    private void el(Canvas c, float cx, float cy, float tur, float boy, float bas) {
        double ang = tur * 2 * Math.PI;
        float sx = (float) Math.sin(ang);
        float sy = -(float) Math.cos(ang);
        c.drawLine(cx + sx * bas, cy + sy * bas, cx + sx * boy, cy + sy * boy, mCizgi);
    }

    private String sonrakiAlarm() {
        if (mV == null) return "Alarm yok";
        AlarmManager am = mV.c.getSystemService(AlarmManager.class);
        AlarmManager.AlarmClockInfo i = am == null ? null : am.getNextAlarmClock();
        if (i == null) return "Alarm yok";
        Calendar t = Calendar.getInstance();
        t.setTimeInMillis(i.getTriggerTime());
        Calendar bugun = Calendar.getInstance();
        int fark = t.get(Calendar.DAY_OF_YEAR) - bugun.get(Calendar.DAY_OF_YEAR)
                + (t.get(Calendar.YEAR) - bugun.get(Calendar.YEAR)) * 365;
        String gun = fark == 0 ? "Bugün" : fark == 1 ? "Yarın" : EvTakvim.gunAdi(t, false);
        return String.format(Locale.ROOT, "%s %02d:%02d", gun, t.get(Calendar.HOUR_OF_DAY), t.get(Calendar.MINUTE));
    }

    // ------------------------------------------------------------------ weather

    private void hava(Canvas c, RectF k, Boy b, float u, float a) {
        EvHava kaynak = mV == null ? null : mV.hava;
        EvHava.Durum d = kaynak == null ? null : kaynak.durum();
        bolge(k, new Eylem(Eylem.Tur.HAVA_YENILE));
        if (d == null) {
            String neden = kaynak == null ? "Veri bekleniyor" : kaynak.yukleniyor() ? "Yükleniyor…"
                    : kaynak.hata() != null ? kaynak.hata() : "Yükleniyor…";
            bos(c, k, u, a, ParcaSembol.BULUT, "Hava durumu", neden,
                    kaynak != null && !kaynak.yukleniyor() ? "Yenile" : null);
            return;
        }
        float x = k.left;
        String sehir = d.sehir == null || d.sehir.isEmpty() ? "Konum" : d.sehir;
        long yas = d.yasDakika();
        String sicak = d.sicaklik + "°";
        String durum = EvHava.metin(d.kod, d.gunduz);
        String yd = "Y:" + d.enYuksek + "° D:" + d.enDusuk + "°";
        int sem = EvHava.sembol(d.kod, d.gunduz);
        int semR = mInk.m3 ? mInk.vurgu : EvHava.sembolRengi(d.kod, d.gunduz);
        if (b == Boy.KUCUK) {
            sehirSatiri(c, sehir, yas, x, k.top + 14 * u, 15 * u, k.width(), u, a);
            yazi(c, sicak, x - 2 * u, k.top + 62 * u, 46 * u, 300, mInk.ana, a, Paint.Align.LEFT, k.width());
            sembol(c, s(sem), x + 11 * u, k.bottom - 37 * u, 21 * u, semR, a);
            yazi(c, durum, x, k.bottom - 18 * u, 13 * u, 650, mInk.ana, a, Paint.Align.LEFT, k.width());
            yazi(c, yd, x, k.bottom - 2 * u, 13 * u, 600, mInk.ana, a, Paint.Align.LEFT, k.width());
            return;
        }
        // the top row of medium and large: place and temperature left; condition and range right
        sehirSatiri(c, sehir, yas, x, k.top + 14 * u, 15 * u, k.width() * 0.6f, u, a);
        yazi(c, sicak, x - 2 * u, k.top + 56 * u, 40 * u, 300, mInk.ana, a, Paint.Align.LEFT, k.width() / 2f);
        sembol(c, s(sem), k.right - 11 * u, k.top + 10 * u, 21 * u, semR, a);
        yazi(c, durum, k.right, k.top + 40 * u, 13 * u, 650, mInk.ana, a, Paint.Align.RIGHT, k.width() / 2f);
        yazi(c, yd, k.right, k.top + 56 * u, 13 * u, 600, mInk.ana, a, Paint.Align.RIGHT, k.width() / 2f);
        // hourly
        float sy = k.top + 72 * u;
        int n = Math.min(6, d.saat.length);
        float sw = k.width() / Math.max(1, n);
        for (int i = 0; i < n; i++) {
            float cx = k.left + sw * i + sw / 2f;
            String saat = i == 0 ? "Şimdi" : String.format(Locale.ROOT, "%02d", d.saat[i]);
            yazi(c, saat, cx, sy + 14 * u, 12 * u, 600, mInk.ikinci, a, Paint.Align.CENTER, sw);
            int sk = EvHava.sembol(d.saatKod[i], d.saatGunduz[i]);
            sembol(c, s(sk), cx, sy + 32 * u, 19 * u,
                    mInk.m3 ? mInk.vurgu : EvHava.sembolRengi(d.saatKod[i], d.saatGunduz[i]), a);
            yazi(c, (i == 0 ? d.sicaklik : d.saatSicaklik[i]) + "°", cx, sy + 58 * u, 14 * u, 600, mInk.ana, a,
                    Paint.Align.CENTER, sw);
        }
        if (b != Boy.BUYUK) return;
        // daily, with the week's range bars
        float gy = sy + 76 * u;
        cizgi(c, k.left, gy, k.right, u, a);
        int gunler = Math.min(6, d.gun.length);
        if (gunler == 0) return;
        int min = Integer.MAX_VALUE;
        int max = Integer.MIN_VALUE;
        for (int i = 0; i < gunler; i++) {
            min = Math.min(min, d.gunDusuk[i]);
            max = Math.max(max, d.gunYuksek[i]);
        }
        float satir = Math.min(30 * u, (k.bottom - gy - 6 * u) / gunler);
        float cubukX = k.left + k.width() * 0.42f;
        float cubukW = k.width() * 0.4f;
        for (int i = 0; i < gunler; i++) {
            float y = gy + 6 * u + satir * i + satir / 2f;
            String ad = i == 0 ? "Bugün" : EvHava.kisaGun(d.gun[i]);
            yazi(c, ad, k.left, y + 5 * u, 14 * u, 600, mInk.ana, a, Paint.Align.LEFT, k.width() * 0.25f);
            sembol(c, s(EvHava.sembol(d.gunKod[i], true)), k.left + k.width() * 0.3f, y, 18 * u,
                    mInk.m3 ? mInk.vurgu : EvHava.sembolRengi(d.gunKod[i], true), a);
            yazi(c, d.gunDusuk[i] + "°", cubukX - 8 * u, y + 5 * u, 14 * u, 600, mInk.ikinci, a, Paint.Align.RIGHT,
                    40 * u);
            yazi(c, d.gunYuksek[i] + "°", k.right, y + 5 * u, 14 * u, 600, mInk.ana, a, Paint.Align.RIGHT, 40 * u);
            float bx = cubukX + 4 * u;
            float bw = cubukW - 4 * u;
            kapsul(c, bx, y - 2.5f * u, bx + bw, y + 2.5f * u, mInk.yuzey, a);
            float aralik = Math.max(1, max - min);
            float l = bx + bw * (d.gunDusuk[i] - min) / aralik;
            float r = bx + bw * (d.gunYuksek[i] - min) / aralik;
            if (r - l < 5 * u) r = l + 5 * u;
            mP.setShader(new LinearGradient(bx, 0, bx + bw, 0, renkSicaklik(min), renkSicaklik(max),
                    Shader.TileMode.CLAMP));
            mP.setAlpha(Math.round(255 * a));
            mR.set(l, y - 2.5f * u, r, y + 2.5f * u);
            LoxySquircle.draw(c, mR, 2.5f * u, mP);
            mP.setShader(null);
            if (i == 0) {
                float nx = bx + bw * (d.sicaklik - min) / aralik;
                nx = Math.max(l, Math.min(r, nx));
                mP.setColor(mInk.m3 ? mInk.ana : 0xFFFFFFFF);
                mP.setAlpha(Math.round(255 * a));
                c.drawCircle(nx, y, 3.6f * u, mP);
            }
        }
    }

    private void sehirSatiri(Canvas c, String sehir, long yas, float x, float y, float boy, float en, float u,
            float a) {
        float w = yazi(c, sehir, x, y, boy, 650, mInk.ana, a, Paint.Align.LEFT, en);
        if (yas >= 90) {
            String s = yas < 24 * 60 ? (yas / 60) + " sa önce" : (yas / (24 * 60)) + " gün önce";
            yazi(c, s, x + w + 6 * u, y, boy * 0.78f, 500, mInk.ucuncu, a, Paint.Align.LEFT, en - w);
        }
    }

    /** A colour for a temperature on the range bar: blue cold → teal → yellow → orange → red hot. */
    private static int renkSicaklik(int t) {
        int[][] durak = {{-10, LoxyColors.BLUE[1]}, {5, LoxyColors.TEAL[1]}, {15, LoxyColors.GREEN[1]}, {22, LoxyColors.YELLOW[1]}, {30, LoxyColors.ORANGE[1]},
                {38, LoxyColors.RED[1]}};
        if (t <= durak[0][0]) return durak[0][1];
        for (int i = 1; i < durak.length; i++) {
            if (t <= durak[i][0]) {
                float f = (t - durak[i - 1][0]) / (float) (durak[i][0] - durak[i - 1][0]);
                return karistir(durak[i - 1][1], durak[i][1], f);
            }
        }
        return durak[durak.length - 1][1];
    }

    // ------------------------------------------------------------------ calendar

    private void takvim(Canvas c, RectF k, Boy b, float u, float a) {
        EvTakvim kaynak = mV == null ? null : mV.takvim;
        Calendar t = Calendar.getInstance();
        Intent ac = new Intent(Intent.ACTION_VIEW, Uri.parse("content://com.android.calendar/time/"
                + System.currentTimeMillis()));
        bolge(k, Eylem.ac(ac));
        boolean izin = kaynak != null && kaynak.hata() == null;
        Eylem izinIste = Eylem.izin(Manifest.permission.READ_CALENDAR);
        List<EvTakvim.Etkinlik> bugun = izin ? kaynak.gun(0) : new ArrayList<>();
        List<EvTakvim.Etkinlik> yarin = izin ? kaynak.gun(1) : new ArrayList<>();
        int kirmizi = mInk.m3 ? mInk.vurgu : mInk.kirmizi;
        String neden = kaynak == null ? "Veri bekleniyor" : kaynak.hata();
        if (b == Boy.KUCUK) {
            float x = k.left;
            yazi(c, EvTakvim.gunAdi(t, true), x, k.top + 12 * u, 12 * u, 700, kirmizi, a, Paint.Align.LEFT,
                    k.width());
            yazi(c, String.valueOf(t.get(Calendar.DAY_OF_MONTH)), x - 1 * u, k.top + 50 * u, 38 * u, 400, mInk.ana,
                    a, Paint.Align.LEFT, k.width());
            float y = k.top + 66 * u;
            if (!izin) {
                satirlar(c, neden, x, y + 10 * u, 12 * u, 500, mInk.ikinci, a, k.width(), 2, 15 * u);
                if (kaynak != null) bolge(k, izinIste);
                return;
            }
            List<EvTakvim.Etkinlik> l = gelecek(bugun);
            if (l.isEmpty()) {
                if (!yarin.isEmpty()) {
                    yazi(c, "YARIN", x, y + 10 * u, 10.5f * u, 700, mInk.ikinci, a, Paint.Align.LEFT, k.width());
                    etkinlikSatiri(c, yarin.get(0), x, y + 16 * u, k.width(), u, a);
                } else {
                    yazi(c, "Bugün başka", x, y + 14 * u, 12.5f * u, 600, mInk.ikinci, a, Paint.Align.LEFT, k.width());
                    yazi(c, "etkinlik yok", x, y + 30 * u, 12.5f * u, 600, mInk.ikinci, a, Paint.Align.LEFT,
                            k.width());
                }
                return;
            }
            for (int i = 0; i < Math.min(2, l.size()); i++) {
                if (y + 30 * u > k.bottom + 4 * u) break;
                etkinlikSatiri(c, l.get(i), x, y, k.width(), u, a);
                y += 32 * u;
            }
            return;
        }
        if (b == Boy.ORTA) {
            float sol = k.width() * 0.34f;
            yazi(c, EvTakvim.gunAdi(t, true), k.left, k.top + 12 * u, 12 * u, 700, kirmizi, a, Paint.Align.LEFT, sol);
            yazi(c, String.valueOf(t.get(Calendar.DAY_OF_MONTH)), k.left - 1 * u, k.top + 52 * u, 40 * u, 400,
                    mInk.ana, a, Paint.Align.LEFT, sol);
            yazi(c, EvTakvim.ayAdi(t.get(Calendar.MONTH)), k.left, k.top + 72 * u, 13 * u, 600, mInk.ikinci, a,
                    Paint.Align.LEFT, sol);
            float x = k.left + sol;
            float w = k.width() - sol;
            if (!izin) {
                satirlar(c, neden, x, k.top + 20 * u, 13 * u, 600, mInk.ikinci, a, w, 2, 17 * u);
                if (kaynak != null) {
                    kapsul(c, x, k.top + 48 * u, x + 82 * u, k.top + 74 * u, mInk.yuzey, a);
                    yazi(c, "İzin ver", x + 41 * u, k.top + 65.5f * u, 12.5f * u, 650, mInk.ana, a,
                            Paint.Align.CENTER, 82 * u);
                    bolge(k, izinIste);
                }
                return;
            }
            float y = k.top;
            List<EvTakvim.Etkinlik> l = gelecek(bugun);
            if (l.isEmpty()) {
                yazi(c, "Bugün başka etkinlik yok", x, y + 12 * u, 12.5f * u, 600, mInk.ikinci, a, Paint.Align.LEFT, w);
                y += 22 * u;
            } else {
                for (int i = 0; i < Math.min(3, l.size()) && y + 30 * u <= k.bottom + 2 * u; i++) {
                    etkinlikSatiri(c, l.get(i), x, y, w, u, a);
                    y += 34 * u;
                }
            }
            if (y + 44 * u <= k.bottom + 2 * u && !yarin.isEmpty()) {
                yazi(c, "YARIN", x, y + 12 * u, 10.5f * u, 700, mInk.ikinci, a, Paint.Align.LEFT, w);
                etkinlikSatiri(c, yarin.get(0), x, y + 18 * u, w, u, a);
            }
            return;
        }
        // large: the month, then what comes next
        yazi(c, EvTakvim.ayAdi(t.get(Calendar.MONTH)).toUpperCase(TR), k.left, k.top + 12 * u, 13 * u, 700, kirmizi,
                a, Paint.Align.LEFT, k.width());
        float ayH = Math.min(k.height() * 0.52f, 170 * u);
        ay(c, k.left, k.top + 22 * u, k.width(), ayH, t, kaynak, izin, u, a);
        float y = k.top + 22 * u + ayH + 8 * u;
        cizgi(c, k.left, y, k.right, u, a);
        y += 8 * u;
        if (!izin) {
            satirlar(c, neden, k.left, y + 14 * u, 13 * u, 600, mInk.ikinci, a, k.width(), 2, 17 * u);
            if (kaynak != null) bolge(k.left, y, k.right, k.bottom, izinIste);
            return;
        }
        List<EvTakvim.Etkinlik> l = new ArrayList<>(gelecek(bugun));
        boolean yarinBaslik = false;
        int bugunSayi = l.size();
        l.addAll(yarin);
        if (l.isEmpty()) {
            yazi(c, "Önümüzdeki iki gün boş", k.left, y + 14 * u, 13 * u, 600, mInk.ikinci, a, Paint.Align.LEFT,
                    k.width());
            return;
        }
        for (int i = 0; i < l.size() && y + 30 * u <= k.bottom + 2 * u; i++) {
            if (i == bugunSayi && !yarinBaslik) {
                yarinBaslik = true;
                if (y + 48 * u > k.bottom + 2 * u) break;
                yazi(c, "YARIN", k.left, y + 11 * u, 10.5f * u, 700, mInk.ikinci, a, Paint.Align.LEFT, k.width());
                y += 16 * u;
            }
            etkinlikSatiri(c, l.get(i), k.left, y, k.width(), u, a);
            y += 34 * u;
        }
    }

    /** Today's events not over yet (all-day ones count). */
    private static List<EvTakvim.Etkinlik> gelecek(List<EvTakvim.Etkinlik> l) {
        List<EvTakvim.Etkinlik> g = new ArrayList<>();
        long n = System.currentTimeMillis();
        for (EvTakvim.Etkinlik e : l) if (e.tumGun || e.bit > n) g.add(e);
        return g;
    }

    /** One event: its calendar's colour as a capsule bar, title, time (and "now" when it runs). */
    private void etkinlikSatiri(Canvas c, EvTakvim.Etkinlik e, float x, float y, float w, float u, float a) {
        int renk = mInk.m3 ? mInk.vurgu : e.renk;
        boolean suAn = e.suAn();
        if (suAn) {
            mP.setColor(renk);
            mP.setAlpha(Math.round(56 * a));
            c.drawPath(LoxySquircle.rect(new RectF(x - 4 * u, y - 1 * u, x + w, y + 29 * u), 8 * u,
                    LoxySquircle.N_CARD), mP);
        }
        kapsul(c, x, y + 1 * u, x + 3.5f * u, y + 27 * u, renk | 0xFF000000, a);
        yazi(c, e.baslik, x + 9 * u, y + 12 * u, 13 * u, 650, mInk.ana, a, Paint.Align.LEFT, w - 12 * u);
        String alt = suAn ? "Şimdi · " + e.saatAraligi() : e.saatAraligi();
        if (e.yer != null && !e.yer.trim().isEmpty()) alt = alt + " · " + e.yer.trim();
        yazi(c, alt, x + 9 * u, y + 26 * u, 11.5f * u, 500, mInk.ikinci, a, Paint.Align.LEFT, w - 12 * u);
        Intent ac = new Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI,
                e.kimlik));
        ac.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.bas);
        ac.putExtra(CalendarContract.EXTRA_EVENT_END_TIME, e.bit);
        bolge(x - 4 * u, y - 1 * u, x + w, y + 30 * u, Eylem.ac(ac));
    }

    /** The month grid: weekday initials, days, today in a red disc, a dot under days with events. */
    private void ay(Canvas c, float x, float y, float w, float h, Calendar bugun, EvTakvim kaynak, boolean izin,
            float u, float a) {
        String[] bas = {"P", "S", "Ç", "P", "C", "C", "P"};
        float hw = w / 7f;
        for (int i = 0; i < 7; i++) {
            yazi(c, bas[i], x + hw * i + hw / 2f, y + 10 * u, 11 * u, 700, i >= 5 ? mInk.ucuncu : mInk.ikinci, a,
                    Paint.Align.CENTER, hw);
        }
        Calendar k = (Calendar) bugun.clone();
        k.set(Calendar.DAY_OF_MONTH, 1);
        int ilk = (k.get(Calendar.DAY_OF_WEEK) + 5) % 7; // Monday = 0
        int gunler = k.getActualMaximum(Calendar.DAY_OF_MONTH);
        int satir = (ilk + gunler + 6) / 7;
        float sh = (h - 16 * u) / satir;
        boolean[] dolu = new boolean[32];
        if (izin && kaynak != null) {
            for (int g = 0; g < 8; g++) {
                if (!kaynak.gun(g).isEmpty()) {
                    Calendar d = Calendar.getInstance();
                    d.add(Calendar.DAY_OF_YEAR, g);
                    if (d.get(Calendar.MONTH) == bugun.get(Calendar.MONTH)) dolu[d.get(Calendar.DAY_OF_MONTH)] = true;
                }
            }
        }
        int buGun = bugun.get(Calendar.DAY_OF_MONTH);
        int kirmizi = mInk.m3 ? mInk.vurgu : mInk.kirmizi;
        for (int g = 1; g <= gunler; g++) {
            int i = ilk + g - 1;
            float cx = x + hw * (i % 7) + hw / 2f;
            float cy = y + 16 * u + sh * (i / 7) + sh / 2f;
            boolean hafta = i % 7 >= 5;
            int ink = g < buGun ? mInk.ucuncu : hafta ? mInk.ikinci : mInk.ana;
            if (g == buGun) {
                mP.setColor(kirmizi);
                mP.setAlpha(Math.round(255 * a));
                c.drawCircle(cx, cy, Math.min(hw, sh) * 0.42f, mP);
                ink = 0xFFFFFFFF;
            }
            mYazi.setTypeface(ParcaYazi.yuz(g == buGun ? 700 : 500));
            mYazi.setTextSize(ParcaYazi.Stil.ACIKLAMA1.sp * u);
            yazi(c, String.valueOf(g), cx, ParcaYazi.ortaTaban(mYazi, cy), ParcaYazi.Stil.ACIKLAMA1.sp * u, g == buGun ? 700 : 500, ink, a,
                    Paint.Align.CENTER, hw);
            if (dolu[g] && g != buGun) {
                mP.setColor(mInk.ikinci);
                mP.setAlpha(Math.round(Color.alpha(mInk.ikinci) * a));
                c.drawCircle(cx, cy + 9 * u, 1.6f * u, mP);
            }
        }
    }

    // ------------------------------------------------------------------ batteries

    private void pil(Canvas c, RectF k, Boy b, float u, float a) {
        EvPil kaynak = mV == null ? null : mV.pil;
        List<EvPil.Pil> l = kaynak == null ? new ArrayList<>() : kaynak.hepsi();
        bolge(k, Eylem.ac(new Intent(Intent.ACTION_POWER_USAGE_SUMMARY)));
        if (l.isEmpty()) {
            bos(c, k, u, a, ParcaSembol.PIL, "Piller", "Veri bekleniyor", null);
            return;
        }
        boolean btIzin = kaynak.hata() == null;
        if (b == Boy.KUCUK) {
            if (l.size() == 1) {
                EvPil.Pil p = l.get(0);
                float rad = Math.min(k.width(), k.height() - 30 * u) / 2f * 0.86f;
                halka(c, p, k.centerX(), k.top + rad + 4 * u, rad, 7 * u, true, u, a);
                yuzde(c, p, k.centerX(), k.bottom - 2 * u, 22 * u, u, a);
                return;
            }
            float hw = k.width() / 2f;
            float hh = k.height() / 2f;
            for (int i = 0; i < Math.min(4, l.size()); i++) {
                float cx = k.left + hw * (i % 2) + hw / 2f;
                float cy = k.top + hh * (i / 2) + hh / 2f;
                halka(c, l.get(i), cx, cy, Math.min(hw, hh) * 0.4f, 5 * u, true, u, a);
            }
            return;
        }
        if (b == Boy.ORTA) {
            float w = k.width() / 4f;
            float rad = Math.min(w * 0.38f, (k.height() - 34 * u) / 2f);
            for (int i = 0; i < 4; i++) {
                float cx = k.left + w * i + w / 2f;
                float cy = k.top + rad + 6 * u;
                if (i < l.size()) {
                    halka(c, l.get(i), cx, cy, rad, 6 * u, true, u, a);
                    yuzde(c, l.get(i), cx, k.bottom - 2 * u, 15 * u, u, a);
                } else {
                    mCizgi.setStrokeWidth(6 * u);
                    mCizgi.setColor(mInk.yuzey);
                    mCizgi.setAlpha(Math.round(Color.alpha(mInk.yuzey) * a));
                    c.drawCircle(cx, cy, rad, mCizgi);
                }
            }
            return;
        }
        // large: one row per device with a bar
        float y = k.top;
        float satir = Math.min(52 * u, k.height() / Math.max(4, Math.min(6, l.size() + (btIzin ? 0 : 1))));
        for (int i = 0; i < Math.min(6, l.size()); i++) {
            EvPil.Pil p = l.get(i);
            float cy = y + satir / 2f;
            halka(c, p, k.left + 17 * u, cy, 15 * u, 3.5f * u, false, u, a);
            sembol(c, s(p.sembol), k.left + 17 * u, cy, 15 * u, mInk.ana, a);
            float x = k.left + 44 * u;
            String yz = p.seviye < 0 ? "—" : "%" + p.seviye;
            float yzW = olc(yz, 15 * u, 650);
            yazi(c, yz, k.right, cy - 2 * u, 15 * u, 650, mInk.ana, a, Paint.Align.RIGHT, 70 * u);
            if (p.sarj) sembol(c, s(ParcaSembol.SIMSEK), k.right - yzW - 10 * u, cy - 7 * u, 13 * u, LoxyColors.GREEN[1], a);
            String alt = p.ad;
            if (p.sarj && p.kaynak != null) alt = alt + " · " + p.kaynak + " şarj";
            yazi(c, alt, x, cy - 2 * u, 14 * u, 600, mInk.ana, a, Paint.Align.LEFT, k.width() - 44 * u - yzW - 24 * u);
            kapsul(c, x, cy + 7 * u, k.right, cy + 12 * u, mInk.yuzey, a);
            if (p.seviye > 0) {
                kapsul(c, x, cy + 7 * u, x + Math.max(5 * u, (k.right - x) * p.seviye / 100f), cy + 12 * u,
                        mInk.m3 ? mInk.vurgu : EvPil.renk(p), a);
            }
            y += satir;
        }
        if (!btIzin && y + 30 * u <= k.bottom + 4 * u) {
            satirlar(c, "Bluetooth cihazlarının pilleri için izin ver", k.left, y + 18 * u, 12.5f * u, 600,
                    mInk.ikinci, a, k.width(), 2, 16 * u);
            bolge(k.left, y, k.right, k.bottom, Eylem.izin(Manifest.permission.BLUETOOTH_CONNECT));
        }
    }

    /** A battery ring: the track, the level arc, the device symbol inside, a bolt when charging. */
    private void halka(Canvas c, EvPil.Pil p, float cx, float cy, float rad, float kalin, boolean ic, float u,
            float a) {
        mCizgi.setStrokeWidth(kalin);
        mCizgi.setColor(mInk.yuzey);
        mCizgi.setAlpha(Math.round(Color.alpha(mInk.yuzey) * a));
        c.drawCircle(cx, cy, rad, mCizgi);
        if (p.seviye > 0) {
            mCizgi.setColor(mInk.m3 ? mInk.vurgu : EvPil.renk(p));
            mCizgi.setAlpha(Math.round(255 * a));
            mR.set(cx - rad, cy - rad, cx + rad, cy + rad);
            c.drawArc(mR, -90, 360 * Math.min(100, p.seviye) / 100f, false, mCizgi);
        }
        if (ic) sembol(c, s(p.sembol), cx, cy, rad * 0.9f, mInk.ana, a);
        if (p.sarj) {
            float bx = cx + rad * 0.72f;
            float by = cy - rad * 0.72f;
            float br = Math.max(7 * u, rad * 0.3f);
            mP.setColor(mInk.m3 ? 0xFFFFFFFF : LoxyColors.INK);
            mP.setAlpha(Math.round(255 * a));
            c.drawCircle(bx, by, br, mP);
            sembol(c, s(ParcaSembol.SIMSEK), bx, by, br * 1.4f, LoxyColors.GREEN[1], a);
        }
    }

    private void yuzde(Canvas c, EvPil.Pil p, float cx, float taban, float boy, float u, float a) {
        String s = p.seviye < 0 ? "—" : "%" + p.seviye;
        yazi(c, s, cx, taban, boy, 650, mInk.ana, a, Paint.Align.CENTER, 120 * u);
    }

    // ------------------------------------------------------------------ photos

    private void fotoCiz(Canvas c, EvModeli.Oge o, RectF r, boolean m3, float u, float a) {
        EvFoto kaynak = mV == null ? null : mV.foto;
        EvFoto.Ani ani = kaynak == null ? null : kaynak.ani();
        Path p = sekil(o, r, m3);
        float ic = Math.min(16 * u, Math.min(r.width(), r.height()) * 0.1f);
        RectF k = new RectF(r);
        k.inset(ic, ic);
        if (ani == null || ani.resim == null || ani.resim.isRecycled()) {
            if (m3) {
                mP.setColor(LoxyColors.RAISED_DARK);
                mP.setAlpha(Math.round(255 * a));
                c.drawPath(p, mP);
                mInk.ana = 0xFFFFFFFF;
                mInk.ikinci = 0xB8FFFFFF;
                mInk.yuzey = 0x29FFFFFF;
            }
            String neden = kaynak == null ? "Veri bekleniyor" : kaynak.hata() != null ? kaynak.hata() : "Yükleniyor…";
            boolean izinYok = kaynak != null && "Fotoğraf izni yok".equals(kaynak.hata());
            bos(c, k, u, a, ParcaSembol.FOTO, "Fotoğraflar", neden, izinYok ? "İzin ver" : null);
            if (izinYok) bolge(r, Eylem.izin(Manifest.permission.READ_MEDIA_IMAGES));
            return;
        }
        Bitmap b = ani.resim;
        float sc = Math.max(r.width() / b.getWidth(), r.height() / b.getHeight());
        mM.setScale(sc, sc);
        mM.postTranslate(r.left + (r.width() - b.getWidth() * sc) / 2f, r.top + (r.height() - b.getHeight() * sc)
                / 2f);
        BitmapShader sh = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        sh.setLocalMatrix(mM);
        mP.setShader(sh);
        mP.setAlpha(Math.round(255 * a));
        c.drawPath(p, mP);
        mP.setShader(new LinearGradient(0, r.top + r.height() * 0.45f, 0, r.bottom, 0x00000000, 0x99000000,
                Shader.TileMode.CLAMP));
        c.drawPath(p, mP);
        mP.setShader(null);
        boolean kucuk = o.en <= 2;
        yazi(c, ani.baslik, k.left, k.bottom - (kucuk ? 17 : 20) * u, (kucuk ? 15 : 17) * u, 700, 0xFFFFFFFF, a,
                Paint.Align.LEFT, k.width());
        yazi(c, ani.tarih, k.left, k.bottom - 1 * u, (kucuk ? 12 : 13) * u, 500, 0xD9FFFFFF, a, Paint.Align.LEFT,
                k.width());
        Intent ac = new Intent(Intent.ACTION_VIEW);
        ac.setDataAndType(ani.uri, "image/*");
        ac.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        bolge(r, Eylem.ac(ac));
        // the top-right corner shows the next photo
        bolge(r.right - r.width() * 0.3f, r.top, r.right, r.top + r.height() * 0.3f,
                new Eylem(Eylem.Tur.FOTO_SONRAKI));
    }

    // ------------------------------------------------------------------ music

    private void muzik(Canvas c, RectF k, Boy b, float u, float a) {
        EvMuzik kaynak = mV == null ? null : mV.muzik;
        EvMuzik.Calan m = kaynak == null ? null : kaynak.calan();
        if (m == null) {
            bos(c, k, u, a, ParcaSembol.MUZIK, "Müzik", kaynak == null ? "Veri bekleniyor"
                    : kaynak.hata() != null ? kaynak.hata() : "Çalan bir şey yok", null);
            return;
        }
        Eylem ac;
        if (kaynak.oturumEtkinligi() != null) {
            ac = new Eylem(Eylem.Tur.BEKLEYEN);
            ac.bekleyen = kaynak.oturumEtkinligi();
        } else {
            Intent i = kaynak.uygulamaAc();
            ac = i == null ? new Eylem(Eylem.Tur.HIC) : Eylem.ac(i);
        }
        bolge(k, ac);
        String baslik = m.baslik == null ? "" : m.baslik;
        String alt = m.sanatci != null && !m.sanatci.isEmpty() ? m.sanatci : m.uygulama;
        if (b == Boy.KUCUK) {
            float s = Math.min(k.width() * 0.56f, k.height() - 48 * u);
            kapak(c, m, k.left, k.top, s, u, a);
            float bx = k.right - 16 * u;
            float by = k.top + 16 * u;
            mP.setColor(mInk.yuzey);
            mP.setAlpha(Math.round(Color.alpha(mInk.yuzey) * a));
            c.drawCircle(bx, by, 16 * u, mP);
            sembol(c, s(m.caliyor ? ParcaSembol.DURAKLAT : ParcaSembol.OYNAT), bx, by, 15 * u, mInk.ana, a);
            bolge(bx - 22 * u, by - 22 * u, bx + 22 * u, by + 22 * u, new Eylem(Eylem.Tur.MUZIK_OYNAT));
            yazi(c, baslik, k.left, k.bottom - 18 * u, 14 * u, 700, mInk.ana, a, Paint.Align.LEFT, k.width());
            yazi(c, alt, k.left, k.bottom - 1 * u, 12.5f * u, 500, mInk.ikinci, a, Paint.Align.LEFT, k.width());
            return;
        }
        if (b == Boy.ORTA) {
            float s = k.height();
            kapak(c, m, k.left, k.top, s, u, a);
            float x = k.left + s + 14 * u;
            float w = k.right - x;
            yazi(c, m.uygulama == null ? "" : m.uygulama.toUpperCase(TR), x, k.top + 11 * u, 10.5f * u, 700,
                    mInk.ucuncu, a, Paint.Align.LEFT, w);
            yazi(c, baslik, x, k.top + 32 * u, 15.5f * u, 700, mInk.ana, a, Paint.Align.LEFT, w);
            yazi(c, alt, x, k.top + 50 * u, 13 * u, 500, mInk.ikinci, a, Paint.Align.LEFT, w);
            ilerleme(c, m, x, k.top + 64 * u, w, u, a);
            kontroller(c, m, x + w / 2f, k.bottom - 13 * u, Math.min(w / 3f, 54 * u), 19 * u, u, a);
            return;
        }
        float s = Math.min(k.width(), k.height() - 128 * u);
        kapak(c, m, k.left + (k.width() - s) / 2f, k.top, s, u, a);
        float y = k.top + s + 26 * u;
        yazi(c, baslik, k.left, y, 18 * u, 700, mInk.ana, a, Paint.Align.LEFT, k.width());
        yazi(c, alt, k.left, y + 20 * u, 14 * u, 500, mInk.ikinci, a, Paint.Align.LEFT, k.width());
        ilerleme(c, m, k.left, y + 34 * u, k.width(), u, a);
        kontroller(c, m, k.centerX(), k.bottom - 20 * u, Math.min(k.width() / 3f, 76 * u), 26 * u, u, a);
    }

    private void kapak(Canvas c, EvMuzik.Calan m, float x, float y, float s, float u, float a) {
        RectF r = new RectF(x, y, x + s, y + s);
        Path p = LoxySquircle.rect(r, Math.max(8 * u, s * 0.14f), LoxySquircle.N_CARD);
        if (m.kapak != null && !m.kapak.isRecycled()) {
            Bitmap b = m.kapak;
            float sc = Math.max(s / b.getWidth(), s / b.getHeight());
            mM.setScale(sc, sc);
            mM.postTranslate(x + (s - b.getWidth() * sc) / 2f, y + (s - b.getHeight() * sc) / 2f);
            BitmapShader sh = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            sh.setLocalMatrix(mM);
            mP.setShader(sh);
            mP.setAlpha(Math.round(255 * a));
            c.drawPath(p, mP);
            mP.setShader(null);
        } else {
            mP.setColor(mInk.yuzey);
            mP.setAlpha(Math.round(Color.alpha(mInk.yuzey) * a));
            c.drawPath(p, mP);
            sembol(c, s(ParcaSembol.MUZIK), r.centerX(), r.centerY(), s * 0.4f, mInk.ikinci, a);
        }
    }

    /** The position bar with elapsed and remaining time; a tap on it seeks. */
    private void ilerleme(Canvas c, EvMuzik.Calan m, float x, float y, float w, float u, float a) {
        float o = m.ilerleme();
        kapsul(c, x, y, x + w, y + 4 * u, mInk.yuzey, a);
        if (o > 0) kapsul(c, x, y, x + Math.max(4 * u, w * o), y + 4 * u, mInk.ana, a);
        mYazi.setFontFeatureSettings("tnum");
        yazi(c, EvMuzik.sure(m.konum()), x, y + 17 * u, 11 * u, 600, mInk.ikinci, a, Paint.Align.LEFT, w / 2f);
        String kalan = m.sure > 0 ? "−" + EvMuzik.sure(m.sure - m.konum()) : "";
        yazi(c, kalan, x + w, y + 17 * u, 11 * u, 600, mInk.ikinci, a, Paint.Align.RIGHT, w / 2f);
        mYazi.setFontFeatureSettings(null);
        if (m.sure > 0) {
            for (int i = 0; i < 8; i++) {
                Eylem e = new Eylem(Eylem.Tur.MUZIK_GIT);
                e.oran = (i + 0.5f) / 8f;
                bolge(x + w * i / 8f, y - 8 * u, x + w * (i + 1) / 8f, y + 10 * u, e);
            }
        }
    }

    private void kontroller(Canvas c, EvMuzik.Calan m, float cx, float cy, float ara, float boy, float u,
            float a) {
        sembol(c, s(ParcaSembol.GERI_SAR), cx - ara, cy, boy, mInk.ana, a);
        sembol(c, s(m.caliyor ? ParcaSembol.DURAKLAT : ParcaSembol.OYNAT), cx, cy, boy * 1.15f, mInk.ana, a);
        sembol(c, s(ParcaSembol.ILERI), cx + ara, cy, boy, mInk.ana, a);
        float h = Math.max(22 * u, boy);
        bolge(cx - ara - h, cy - h, cx - ara + h, cy + h, new Eylem(Eylem.Tur.MUZIK_GERI));
        bolge(cx - h, cy - h, cx + h, cy + h, new Eylem(Eylem.Tur.MUZIK_OYNAT));
        bolge(cx + ara - h, cy - h, cx + ara + h, cy + h, new Eylem(Eylem.Tur.MUZIK_ILERI));
    }

    // ------------------------------------------------------------------ steps

    private void adim(Canvas c, RectF k, Boy b, float u, float a) {
        EvAdim kaynak = mV == null ? null : mV.adim;
        if (kaynak == null || kaynak.hata() != null) {
            String neden = kaynak == null ? "Veri bekleniyor" : kaynak.hata();
            boolean izinYok = kaynak != null && "Hareket izni yok".equals(kaynak.hata());
            bos(c, k, u, a, ParcaSembol.ADIM, "Adımlar", neden, izinYok ? "İzin ver" : null);
            if (izinYok) bolge(k, Eylem.izin(Manifest.permission.ACTIVITY_RECOGNITION));
            return;
        }
        int adim = kaynak.bugun();
        String sayi = adim < 0 ? "—" : String.format(TR, "%,d", adim);
        int renk = mInk.m3 ? mInk.vurgu : LoxyColors.GREEN[1];
        if (b == Boy.KUCUK) {
            float rad = Math.min(k.width(), k.height()) / 2f * 0.9f;
            adimHalkasi(c, k.centerX(), k.centerY(), rad, 11 * u, kaynak.oran(), renk, a);
            sembol(c, s(ParcaSembol.ADIM), k.centerX(), k.centerY() - rad * 0.38f, 16 * u, renk, a);
            yazi(c, sayi, k.centerX(), k.centerY() + 10 * u, 24 * u, 700, mInk.ana, a, Paint.Align.CENTER, rad * 1.6f);
            yazi(c, "adım", k.centerX(), k.centerY() + 26 * u, 12 * u, 500, mInk.ikinci, a, Paint.Align.CENTER, rad);
            return;
        }
        float rad = Math.min(k.height() / 2f, k.width() * 0.22f) * (b == Boy.BUYUK ? 0.82f : 0.94f);
        if (b == Boy.BUYUK) rad = Math.min(rad, 58 * u);
        float cy = b == Boy.BUYUK ? k.top + rad + 2 * u : k.centerY();
        adimHalkasi(c, k.left + rad, cy, rad, 11 * u, kaynak.oran(), renk, a);
        sembol(c, s(ParcaSembol.ADIM), k.left + rad, cy, rad * 0.62f, renk, a);
        float x = k.left + rad * 2 + 18 * u;
        float w = k.right - x;
        float ust = cy - Math.max(rad, 44 * u);
        yazi(c, "ADIMLAR", x, ust + 12 * u, 11 * u, 700, renk, a, Paint.Align.LEFT, w);
        yazi(c, sayi, x - 1 * u, ust + 44 * u, 30 * u, 700, mInk.ana, a, Paint.Align.LEFT, w);
        yazi(c, "Hedef " + String.format(TR, "%,d", EvAdim.HEDEF) + " · %" + Math.round(kaynak.oran() * 100), x,
                ust + 62 * u, 12.5f * u, 600, mInk.ikinci, a, Paint.Align.LEFT, w);
        String ek = String.format(TR, "≈ %.1f km · ≈ %d kcal", kaynak.km(), kaynak.kcal());
        yazi(c, ek, x, ust + 80 * u, 12.5f * u, 600, mInk.ikinci, a, Paint.Align.LEFT, w);
        if (b != Boy.BUYUK) return;
        // the week
        int[] h = kaynak.hafta();
        float gy = Math.max(cy + rad, ust + 88 * u) + 24 * u;
        float gh = k.bottom - gy - 18 * u;
        if (gh < 30 * u) return;
        int en = EvAdim.HEDEF;
        for (int v : h) en = Math.max(en, v);
        float bw = k.width() / 7f;
        float hedefY = gy + gh - gh * EvAdim.HEDEF / (float) en;
        mCizgi.setStrokeWidth(Math.max(1f, 1 * u));
        mCizgi.setColor(mInk.ucuncu);
        mCizgi.setAlpha(Math.round(Color.alpha(mInk.ucuncu) * a));
        mCizgi.setPathEffect(new DashPathEffect(new float[] {3 * u, 4 * u}, 0));
        c.drawLine(k.left, hedefY, k.right, hedefY, mCizgi);
        mCizgi.setPathEffect(null);
        Calendar t = Calendar.getInstance();
        for (int i = 0; i < 7; i++) {
            float cx = k.left + bw * i + bw / 2f;
            float hh = h[i] <= 0 ? 0 : gh * h[i] / (float) en;
            kapsul(c, cx - bw * 0.22f, gy, cx + bw * 0.22f, gy + gh, mInk.yuzey, a);
            if (hh > 0) {
                kapsul(c, cx - bw * 0.22f, gy + gh - Math.max(hh, bw * 0.44f), cx + bw * 0.22f, gy + gh,
                        h[i] >= EvAdim.HEDEF ? renk : (renk & 0x00FFFFFF) | 0x99000000, a);
            }
            Calendar g = (Calendar) t.clone();
            g.add(Calendar.DAY_OF_YEAR, i - 6);
            yazi(c, EvHava.kisaGun(g.get(Calendar.DAY_OF_WEEK)), cx, k.bottom, 11 * u, i == 6 ? 700 : 500,
                    i == 6 ? mInk.ana : mInk.ikinci, a, Paint.Align.CENTER, bw);
        }
    }

    private void adimHalkasi(Canvas c, float cx, float cy, float rad, float kalin, float oran, int renk, float a) {
        mCizgi.setStrokeWidth(kalin);
        mCizgi.setColor(renk);
        mCizgi.setAlpha(Math.round(56 * a));
        c.drawCircle(cx, cy, rad - kalin / 2f, mCizgi);
        if (oran > 0) {
            mCizgi.setAlpha(Math.round(255 * a));
            mR.set(cx - rad + kalin / 2f, cy - rad + kalin / 2f, cx + rad - kalin / 2f, cy + rad - kalin / 2f);
            c.drawArc(mR, -90, 360 * Math.min(1f, oran), false, mCizgi);
            if (oran > 1f) {
                // past the goal: a second lap, a shade lighter
                mCizgi.setColor(karistir(renk, 0xFFFFFFFF, 0.35f));
                mCizgi.setAlpha(Math.round(255 * a));
                c.drawArc(mR, -90, 360 * Math.min(1f, oran - 1f), false, mCizgi);
            }
        }
    }

    // ------------------------------------------------------------------ notes

    private void not(Canvas c, RectF k, Boy b, float u, float a) {
        EvNotlar kaynak = mV == null ? null : mV.notlar;
        bolge(k, new Eylem(Eylem.Tur.NOT_SAYFASI));
        int sari = mInk.m3 ? mInk.vurgu : LoxyColors.YELLOW[1];
        List<EvNotlar.Not> l = kaynak == null ? new ArrayList<>() : kaynak.liste();
        int acik = kaynak == null ? 0 : kaynak.acik();
        yazi(c, "Notlar", k.left, k.top + 14 * u, 15 * u, 700, sari, a, Paint.Align.LEFT, k.width() * 0.6f);
        if (acik > 0) {
            yazi(c, String.valueOf(acik), k.right, k.top + 14 * u, 15 * u, 700, mInk.ana, a, Paint.Align.RIGHT,
                    40 * u);
        }
        if (l.isEmpty()) {
            float y = k.top + 34 * u;
            mP.setColor(sari);
            mP.setAlpha(Math.round(255 * a));
            c.drawCircle(k.left + 13 * u, y + 13 * u, 13 * u, mP);
            sembol(c, s(ParcaSembol.ARTI), k.left + 13 * u, y + 13 * u, 15 * u, mInk.m3 ? 0xFFFFFFFF : LoxyColors.INK, a);
            yazi(c, "Not ekle", k.left + 34 * u, y + 18 * u, 14 * u, 600, mInk.ana, a, Paint.Align.LEFT, k.width());
            return;
        }
        int sutun = b == Boy.ORTA ? 2 : 1;
        float satir = 27 * u;
        float y0 = k.top + 28 * u;
        int sigan = Math.max(1, (int) ((k.bottom - y0 + 4 * u) / satir));
        float sw = (k.width() - (sutun - 1) * 12 * u) / sutun;
        int n = Math.min(l.size(), sigan * sutun);
        for (int i = 0; i < n; i++) {
            EvNotlar.Not x = l.get(i);
            float sx = k.left + (i / sigan) * (sw + 12 * u);
            float sy = y0 + (i % sigan) * satir;
            float cx = sx + 9 * u;
            float cy = sy + satir / 2f;
            if (x.tamam) {
                mP.setColor(sari);
                mP.setAlpha(Math.round(255 * a));
                c.drawCircle(cx, cy, 8.5f * u, mP);
                sembol(c, s(ParcaSembol.ONAY), cx, cy, 11 * u, mInk.m3 ? 0xFFFFFFFF : LoxyColors.INK, a);
            } else {
                mCizgi.setStrokeWidth(1.6f * u);
                mCizgi.setColor(mInk.ikinci);
                mCizgi.setAlpha(Math.round(Color.alpha(mInk.ikinci) * a));
                c.drawCircle(cx, cy, 8 * u, mCizgi);
            }
            yazi(c, x.metin, sx + 24 * u, cy + 5 * u, 13.5f * u, x.tamam ? 500 : 600, x.tamam ? mInk.ucuncu : mInk.ana,
                    a, Paint.Align.LEFT, sw - 26 * u);
            Eylem e = new Eylem(Eylem.Tur.NOT_ISARETLE);
            e.kimlik = x.kimlik;
            e.deger = !x.tamam;
            bolge(sx - 4 * u, sy, sx + 22 * u, sy + satir, e);
        }
        if (l.size() > n) {
            yazi(c, "+" + (l.size() - n) + " not daha", k.right, k.bottom, 11.5f * u, 600, mInk.ucuncu, a,
                    Paint.Align.RIGHT, k.width());
        }
    }

    // ------------------------------------------------------------------ notifications (10 Dec, note 81)

    private final Map<String, ParcaUygulamaSimgesi> mBildirimSimge = new HashMap<>();

    /** The app's own icon in the Loxy squircle (cached per app). */
    private void uygulamaSimgesi(Canvas c, String paket, android.graphics.drawable.Drawable ikon, float l, float t,
            float boy, float a) {
        if (ikon == null) {
            mR.set(l, t, l + boy, t + boy);
            kapsul(c, l, t, l + boy, t + boy, mInk.yuzey, a);
            return;
        }
        ParcaUygulamaSimgesi s = mBildirimSimge.get(paket);
        if (s == null) {
            android.graphics.drawable.Drawable d = ikon.getConstantState() != null
                    ? ikon.getConstantState().newDrawable().mutate() : ikon;
            s = new ParcaUygulamaSimgesi(d);
            mBildirimSimge.put(paket, s);
        }
        s.setBounds(Math.round(l), Math.round(t), Math.round(l + boy), Math.round(t + boy));
        s.setAlpha(Math.round(255 * a));
        s.draw(c);
        s.setAlpha(255);
    }

    /**
     * The phone's real notifications on the home itself (the newest first, conversations before the silent ones):
     * the app's icon, who / what, the text and when. A tap opens what it points to. Without notification access it
     * says so and a tap asks the user; none: a quiet "Bildirim yok".
     */
    private void bildirim(Canvas c, RectF k, Boy b, float u, float a) {
        EvBildirim kaynak = mV == null ? null : mV.bildirim;
        int turuncu = mInk.m3 ? mInk.vurgu : LoxyColors.ORANGE[1];
        if (kaynak == null || !kaynak.bagli()) {
            Eylem e = new Eylem(Eylem.Tur.BILDIRIM_IZNI);
            bolge(k, e);
            bos(c, k, u, a, ParcaSembol.ZIL, "Bildirimler", "Ana ekranda görmek için bildirim erişimi gerekir.",
                    "İzin ver");
            return;
        }
        List<EvBildirim.Bildirim> l = new ArrayList<>();
        for (EvBildirim.Bildirim x : kaynak.liste()) {
            if (!x.surekli) l.add(x);
        }
        int toplam = l.size();
        if (b == Boy.KUCUK) {
            sembol(c, s(ParcaSembol.ZIL), k.left + 10 * u, k.top + 10 * u, 20 * u, turuncu, a);
            if (toplam > 0) {
                yazi(c, String.valueOf(toplam), k.right, k.top + 16 * u, 20 * u, 700, mInk.ana, a, Paint.Align.RIGHT,
                        50 * u);
            }
            if (l.isEmpty()) {
                yazi(c, "Bildirim yok", k.left, k.bottom - 8 * u, 14 * u, 650, mInk.ikinci, a, Paint.Align.LEFT,
                        k.width());
                return;
            }
            EvBildirim.Bildirim x = l.get(0);
            Eylem e = new Eylem(Eylem.Tur.BILDIRIM_AC);
            e.anahtar = x.anahtar;
            bolge(k, e);
            uygulamaSimgesi(c, x.paket, x.ikon, k.left, k.top + 36 * u, 30 * u, a);
            yazi(c, x.zamanMetni(), k.right, k.top + 56 * u, 11.5f * u, 600, mInk.ucuncu, a, Paint.Align.RIGHT,
                    50 * u);
            String bas = x.gonderen != null ? x.gonderen : x.baslik != null ? x.baslik : x.uygulama;
            yazi(c, bas, k.left, k.top + 88 * u, 14 * u, 700, mInk.ana, a, Paint.Align.LEFT, k.width());
            satirlar(c, x.metin, k.left, k.top + 106 * u, 12.5f * u, 500, mInk.ikinci, a, k.width(), 1, 15 * u);
            return;
        }
        // medium / large: a header, then one row per notification
        yazi(c, "Bildirimler", k.left, k.top + 14 * u, 15 * u, 700, turuncu, a, Paint.Align.LEFT, k.width() * 0.6f);
        if (toplam > 0) {
            yazi(c, String.valueOf(toplam), k.right, k.top + 14 * u, 15 * u, 700, mInk.ana, a, Paint.Align.RIGHT,
                    40 * u);
        }
        if (l.isEmpty()) {
            float cy = k.centerY() + 8 * u;
            sembol(c, s(ParcaSembol.ONAY), k.centerX(), cy - 14 * u, 24 * u, mInk.ucuncu, a);
            yazi(c, "Bildirim yok", k.centerX(), cy + 18 * u, 13.5f * u, 600, mInk.ikinci, a, Paint.Align.CENTER,
                    k.width());
            return;
        }
        float satir = 46 * u;
        float y = k.top + 26 * u;
        int sigan = Math.max(1, (int) ((k.bottom - y + 2 * u) / satir));
        int n = Math.min(l.size(), sigan);
        if (l.size() > n && n > 1) n--;
        for (int i = 0; i < n; i++) {
            EvBildirim.Bildirim x = l.get(i);
            float ust = y + i * satir;
            uygulamaSimgesi(c, x.paket, x.ikon, k.left, ust + 6 * u, 32 * u, a);
            float tx = k.left + 42 * u;
            String zaman = x.zamanMetni();
            float zw = olc(zaman, 11.5f * u, 600);
            String bas = x.gonderen != null ? x.gonderen : x.baslik != null ? x.baslik : x.uygulama;
            yazi(c, bas, tx, ust + 19 * u, 13.5f * u, 700, mInk.ana, a, Paint.Align.LEFT, k.right - tx - zw - 8 * u);
            yazi(c, zaman, k.right, ust + 19 * u, 11.5f * u, 600, mInk.ucuncu, a, Paint.Align.RIGHT, zw + 2);
            String metin = x.metin != null ? x.metin : x.uygulama;
            if (x.adet > 1) metin = metin + " · " + x.adet + " ileti";
            yazi(c, metin, tx, ust + 36 * u, 12.5f * u, 500, mInk.ikinci, a, Paint.Align.LEFT, k.right - tx);
            Eylem e = new Eylem(Eylem.Tur.BILDIRIM_AC);
            e.anahtar = x.anahtar;
            bolge(k.left, ust, k.right, ust + satir, e);
            if (i < n - 1) cizgi(c, tx, ust + satir - 1 * u, k.right, u, a);
        }
        if (l.size() > n) {
            yazi(c, "+" + (l.size() - n) + " bildirim daha", k.right, k.bottom, 11.5f * u, 600, mInk.ucuncu, a,
                    Paint.Align.RIGHT, k.width());
        }
    }

    // ------------------------------------------------------------------ people

    /** A person's round picture (the contact's photo, else their initials on their colour). */
    private void avatar(Canvas c, EvKisiler.Kisi p, float cx, float cy, float r, float a) {
        if (p.foto != null && !p.foto.isRecycled()) {
            c.save();
            Path yol = new Path();
            yol.addCircle(cx, cy, r, Path.Direction.CW);
            c.clipPath(yol);
            mP.setAlpha(Math.round(255 * a));
            mR.set(cx - r, cy - r, cx + r, cy + r);
            c.drawBitmap(p.foto, null, mR, mP);
            mP.setAlpha(255);
            c.restore();
            return;
        }
        mP.setColor(p.renk);
        mP.setAlpha(Math.round(255 * a));
        c.drawCircle(cx, cy, r, mP);
        mP.setAlpha(255);
        yazi(c, p.harfler, cx, cy + r * 0.3f, r * 0.82f, 600, 0xFFFFFFFF, a, Paint.Align.CENTER, r * 2f);
    }

    /**
     * The user's own people (favourites first, with their photos): a tap opens the person's card; the large size
     * adds a call and a message button under each (the dialer / messages open — Loxy never calls by itself).
     */
    private void kisiler(Canvas c, RectF k, Boy b, float u, float a) {
        EvKisiler kaynak = mV == null ? null : mV.kisiler;
        if (kaynak == null || kaynak.hata() != null) {
            Eylem e = Eylem.izin(android.Manifest.permission.READ_CONTACTS);
            bolge(k, e);
            bos(c, k, u, a, ParcaSembol.KISI_DAIRE, "Kişiler", kaynak == null ? "Okunuyor" : kaynak.hata(),
                    "İzin ver");
            return;
        }
        List<EvKisiler.Kisi> l = kaynak.ilk(b == Boy.BUYUK ? 8 : 4);
        if (l.isEmpty()) {
            bolge(k, Eylem.ac(new Intent(Intent.ACTION_INSERT, android.provider.ContactsContract.Contacts.CONTENT_URI)));
            bos(c, k, u, a, ParcaSembol.KISI_DAIRE, "Kişiler", "Rehberde kimse yok.", "Kişi ekle");
            return;
        }
        if (b == Boy.KUCUK) {
            // four faces in a 2 × 2 grid
            float hw = k.width() / 2f;
            float hh = k.height() / 2f;
            float r = Math.min(hw, hh) * 0.4f;
            for (int i = 0; i < Math.min(4, l.size()); i++) {
                float cx = k.left + hw * (i % 2) + hw / 2f;
                float cy = k.top + hh * (i / 2) + hh / 2f - 6 * u;
                avatar(c, l.get(i), cx, cy, r, a);
                yazi(c, ilkAd(l.get(i).ad), cx, cy + r + 13 * u, 11 * u, 600, mInk.ana, a, Paint.Align.CENTER, hw - 4 * u);
                bolge(cx - hw / 2f, cy - hh / 2f, cx + hw / 2f, cy + hh / 2f, Eylem.ac(l.get(i).kart()));
            }
            return;
        }
        int sutun = 4;
        int satirSay = b == Boy.BUYUK ? 2 : 1;
        float hw = k.width() / sutun;
        float hh = k.height() / satirSay;
        float r = Math.min(hw * 0.36f, (b == Boy.BUYUK ? hh * 0.26f : hh * 0.32f));
        for (int i = 0; i < Math.min(sutun * satirSay, l.size()); i++) {
            EvKisiler.Kisi p = l.get(i);
            float cx = k.left + hw * (i % sutun) + hw / 2f;
            float ust = k.top + hh * (i / sutun);
            float cy = ust + r + (b == Boy.BUYUK ? 8 : 10) * u;
            avatar(c, p, cx, cy, r, a);
            yazi(c, ilkAd(p.ad), cx, cy + r + 15 * u, 12 * u, 600, mInk.ana, a, Paint.Align.CENTER, hw - 4 * u);
            bolge(cx - hw / 2f, ust, cx + hw / 2f, cy + r + 20 * u, Eylem.ac(p.kart()));
            if (b == Boy.BUYUK && p.telefon != null) {
                // call and message: two small glass circles under the name
                float by = cy + r + 36 * u;
                float br = 12 * u;
                for (int j = 0; j < 2; j++) {
                    float bx = cx + (j == 0 ? -15 : 15) * u;
                    mP.setColor(mInk.m3 ? mInk.vurgu : (j == 0 ? LoxyColors.GREEN[1] : LoxyColors.BLUE[1]));
                    mP.setAlpha(Math.round(255 * a));
                    c.drawCircle(bx, by, br, mP);
                    sembol(c, s(j == 0 ? ParcaSembol.TELEFON : ParcaSembol.MESAJ), bx, by, 13 * u, 0xFFFFFFFF, a);
                    bolge(bx - br - 2 * u, by - br - 2 * u, bx + br + 2 * u, by + br + 2 * u,
                            Eylem.ac(j == 0 ? p.ara() : p.mesaj()));
                }
            }
        }
    }

    /** "Ayşe Yılmaz" → "Ayşe" (the widgets show first names, as a phone does). */
    private static String ilkAd(String ad) {
        if (ad == null) return "";
        int b = ad.indexOf(' ');
        return b > 0 ? ad.substring(0, b) : ad;
    }

    // ------------------------------------------------------------------ the phone's switches

    private static final EvSistem.Anahtar[] DENETIM = {EvSistem.Anahtar.WIFI, EvSistem.Anahtar.BLUETOOTH,
            EvSistem.Anahtar.FENER, EvSistem.Anahtar.RAHATSIZ_ETME, EvSistem.Anahtar.MOBIL, EvSistem.Anahtar.UCAK,
            EvSistem.Anahtar.KONUM, EvSistem.Anahtar.DONDURME_KILIDI};

    private static int denetimSembolu(EvSistem.Anahtar a) {
        switch (a) {
            case WIFI:
                return ParcaSembol.WIFI;
            case BLUETOOTH:
                return ParcaSembol.BLUETOOTH;
            case FENER:
                return ParcaSembol.FENER;
            case RAHATSIZ_ETME:
                return ParcaSembol.AY;
            case MOBIL:
                return ParcaSembol.ANTEN;
            case UCAK:
                return ParcaSembol.UCAK;
            case KONUM:
                return ParcaSembol.KONUM;
            case DONDURME_KILIDI:
                return ParcaSembol.DONME_KILIDI;
            case SESSIZ:
                return ParcaSembol.ZIL_KAPALI;
            case ERISIM_NOKTASI:
                return ParcaSembol.ERISIM_NOKTASI;
            default:
                return ParcaSembol.AYARLAR;
        }
    }

    private static int denetimRengi(EvSistem.Anahtar a) {
        switch (a) {
            case MOBIL:
                return LoxyColors.GREEN[1];
            case UCAK:
                return LoxyColors.ORANGE[1];
            case FENER:
                return LoxyColors.YELLOW[1];
            case RAHATSIZ_ETME:
                return LoxyColors.INDIGO[1];
            case DONDURME_KILIDI:
                return LoxyColors.PINK[1];
            default:
                return LoxyColors.BLUE[1];
        }
    }

    private static String denetimAdi(EvSistem.Anahtar a) {
        switch (a) {
            case WIFI:
                return "Wi-Fi";
            case BLUETOOTH:
                return "Bluetooth";
            case FENER:
                return "Fener";
            case RAHATSIZ_ETME:
                return "Rahatsız Etme";
            case MOBIL:
                return "Mobil";
            case UCAK:
                return "Uçak";
            case KONUM:
                return "Konum";
            case DONDURME_KILIDI:
                return "Döndürme";
            default:
                return a.name();
        }
    }

    /** One switch as a circle: lit in its colour when on (its real state), a quiet glass disc when off. */
    private void anahtarCiz(Canvas c, EvSistem.Anahtar s0, float cx, float cy, float r, float a) {
        boolean acik = mV != null && mV.sistem.acik(s0);
        if (acik) {
            mP.setColor(mInk.m3 ? mInk.vurgu : denetimRengi(s0));
        } else {
            mP.setColor(mInk.yuzey);
        }
        mP.setAlpha(Math.round(Color.alpha(mP.getColor()) * a));
        c.drawCircle(cx, cy, r, mP);
        int ink = acik ? (mInk.m3 ? 0xFFFFFFFF : s0 == EvSistem.Anahtar.FENER ? LoxyColors.INK : 0xFFFFFFFF) : mInk.ana;
        sembol(c, s(denetimSembolu(s0)), cx, cy, r * 0.95f, ink, a);
        Eylem e = new Eylem(Eylem.Tur.SISTEM_DEGISTIR);
        e.kimlik = s0.ordinal();
        bolge(cx - r - 4 * u0, cy - r - 4 * u0, cx + r + 4 * u0, cy + r + 4 * u0, e);
    }

    private float u0 = 1f;

    /** A level as a capsule (real brightness / media volume); a tap anywhere along it sets it there. */
    private void seviyeCubugu(Canvas c, float l, float t, float r, float b, float deger, int sembol,
            Eylem.Tur tur, float u, float a) {
        kapsul(c, l, t, r, b, mInk.yuzey, a);
        float w = r - l;
        float dolu = Math.max(b - t, w * Math.max(0f, Math.min(1f, deger)));
        kapsul(c, l, t, l + dolu, b, mInk.m3 ? mInk.vurgu : 0xF2FFFFFF, a);
        float h = b - t;
        boolean koyuSembol = dolu > h * 1.2f;
        sembol(c, s(sembol), l + h / 2f + 2 * u, (t + b) / 2f, h * 0.55f,
                koyuSembol ? (mInk.m3 ? 0xFFFFFFFF : LoxyColors.INK) : mInk.ana, a);
        for (int i = 0; i < 10; i++) {
            Eylem e = new Eylem(tur);
            e.oran = (i + 1) / 10f;
            bolge(l + w * i / 10f, t - 6 * u, l + w * (i + 1) / 10f, b + 6 * u, e);
        }
    }

    /**
     * The phone's switches on the home (their real states, followed live): a tap switches what an app may switch
     * (the torch, Do Not Disturb with its access) and opens the system's own panel for the rest. The medium and
     * large sizes add the real brightness (and media volume), set by a tap along the bar.
     */
    private void denetim(Canvas c, RectF k, Boy b, float u, float a) {
        u0 = u;
        if (mV == null) {
            bos(c, k, u, a, ParcaSembol.AYARLAR_KAYDIRICI, "Denetimler", "Okunuyor", null);
            return;
        }
        if (b == Boy.KUCUK) {
            float hw = k.width() / 2f;
            float hh = k.height() / 2f;
            float r = Math.min(hw, hh) * 0.36f;
            for (int i = 0; i < 4; i++) {
                anahtarCiz(c, DENETIM[i], k.left + hw * (i % 2) + hw / 2f, k.top + hh * (i / 2) + hh / 2f, r, a);
            }
            return;
        }
        int satirSay = b == Boy.BUYUK ? 2 : 1;
        float hw = k.width() / 4f;
        float r = 21 * u;
        for (int i = 0; i < 4 * satirSay; i++) {
            EvSistem.Anahtar s0 = DENETIM[i];
            float cx = k.left + hw * (i % 4) + hw / 2f;
            float cy = k.top + r + 2 * u + (i / 4) * (r * 2 + 40 * u);
            anahtarCiz(c, s0, cx, cy, r, a);
            yazi(c, denetimAdi(s0), cx, cy + r + 14 * u, 11 * u, 600, mInk.ana, a, Paint.Align.CENTER, hw - 2 * u);
            if (b == Boy.BUYUK) {
                String alt = mV.sistem.alt(s0);
                yazi(c, alt, cx, cy + r + 27 * u, 10 * u, 500, mInk.ucuncu, a, Paint.Align.CENTER, hw - 2 * u);
            }
        }
        float barH = 30 * u;
        if (b == Boy.ORTA) {
            seviyeCubugu(c, k.left, k.bottom - barH, k.right, k.bottom, mV.sistem.parlaklik(), ParcaSembol.GUNES,
                    Eylem.Tur.PARLAKLIK, u, a);
        } else {
            seviyeCubugu(c, k.left, k.bottom - 2 * barH - 10 * u, k.right, k.bottom - barH - 10 * u,
                    mV.sistem.parlaklik(), ParcaSembol.GUNES, Eylem.Tur.PARLAKLIK, u, a);
            seviyeCubugu(c, k.left, k.bottom - barH, k.right, k.bottom, mV.sistem.ses(), ParcaSembol.HOPARLOR_2,
                    Eylem.Tur.SES, u, a);
        }
    }

    // ------------------------------------------------------------------ helpers

    private final android.graphics.Path mKapsulYol = new android.graphics.Path();

    private void kapsul(Canvas c, float l, float t, float r, float b, int renk, float a) {
        mP.setColor(renk);
        mP.setAlpha(Math.round(Color.alpha(renk) * a));
        float rad = Math.min(r - l, b - t) / 2f;
        mR.set(l, t, r, b);
        mKapsulYol.reset();
        com.loxy.common.LoxySquircle.addRect(mKapsulYol, mR, rad, com.loxy.common.LoxySquircle.N_CARD);
        c.drawPath(mKapsulYol, mP);
    }

    /** No dividers (decision 27 Oct; item 217): rows are separated by their spacing only. */
    private void cizgi(Canvas c, float l, float y, float r, float u, float a) {
        if (true) return;
        mP.setColor(mInk.yuzey);
        mP.setAlpha(Math.round(Color.alpha(mInk.yuzey) * a));
        c.drawRect(l, y, r, y + Math.max(1f, 0.5f * u), mP);
    }

    private void sembol(Canvas c, ParcaSembol s, float cx, float cy, float boy, int renk, float a) {
        s.setBounds(Math.round(cx - boy / 2f), Math.round(cy - boy / 2f), Math.round(cx + boy / 2f),
                Math.round(cy + boy / 2f));
        s.setTint(renk);
        s.setAlpha(Math.round(Color.alpha(renk) * a));
        s.draw(c);
        s.setAlpha(255);
    }

    private float olc(String s, float boy, int agirlik) {
        mYazi.setTypeface(ParcaYazi.yuz(agirlik));
        mYazi.setTextSize(boy);
        return mYazi.measureText(s == null ? "" : s);
    }

    /** One line, cut with "…" to [en]; returns the drawn width. */
    private float yazi(Canvas c, String s, float x, float y, float boy, int agirlik, int renk, float a,
            Paint.Align h, float en) {
        if (s == null) return 0f;
        mYazi.setTypeface(ParcaYazi.yuz(agirlik));
        mYazi.setTextSize(boy);
        mYazi.setTextAlign(h);
        mYazi.setColor(renk);
        mYazi.setAlpha(Math.round(Color.alpha(renk) * a));
        CharSequence t = en > 0 ? TextUtils.ellipsize(s, mYazi, en, TextUtils.TruncateAt.END) : s;
        c.drawText(t, 0, t.length(), x, y, mYazi);
        return mYazi.measureText(t, 0, t.length());
    }

    /** Wraps [s] over at most [enCok] lines; returns the y under the last line. */
    private float satirlar(Canvas c, String s, float x, float y, float boy, int agirlik, int renk, float a, float en,
            int enCok, float aralik) {
        if (s == null) return y;
        mYazi.setTypeface(ParcaYazi.yuz(agirlik));
        mYazi.setTextSize(boy);
        String[] kelime = s.split(" ");
        StringBuilder satir = new StringBuilder();
        int n = 0;
        for (int i = 0; i < kelime.length; i++) {
            String dene = satir.length() == 0 ? kelime[i] : satir + " " + kelime[i];
            if (mYazi.measureText(dene) > en && satir.length() > 0) {
                n++;
                if (n == enCok) {
                    StringBuilder kalan = new StringBuilder(satir);
                    for (int j = i; j < kelime.length; j++) kalan.append(' ').append(kelime[j]);
                    yazi(c, kalan.toString(), x, y, boy, agirlik, renk, a, Paint.Align.LEFT, en);
                    return y + aralik;
                }
                yazi(c, satir.toString(), x, y, boy, agirlik, renk, a, Paint.Align.LEFT, en);
                y += aralik;
                satir.setLength(0);
                satir.append(kelime[i]);
            } else {
                satir.setLength(0);
                satir.append(dene);
            }
        }
        if (satir.length() > 0) {
            yazi(c, satir.toString(), x, y, boy, agirlik, renk, a, Paint.Align.LEFT, en);
            y += aralik;
        }
        return y;
    }

    private static int karistir(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int ar = (a >> 16) & 0xFF;
        int ag = (a >> 8) & 0xFF;
        int ab = a & 0xFF;
        int br = (b >> 16) & 0xFF;
        int bg = (b >> 8) & 0xFF;
        int bb = b & 0xFF;
        return 0xFF000000 | Math.round(ar + (br - ar) * t) << 16 | Math.round(ag + (bg - ag) * t) << 8
                | Math.round(ab + (bb - ab) * t);
    }

    /** Alpha of a colour. */
    private static final class Color {
        static int alpha(int c) {
            return c >>> 24;
        }
    }
}
