/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;

import com.loxy.common.LoxyEdge;
import com.loxy.common.LoxySquircle;
import com.loxy.common.LoxyTint;

/**
 * An installed app's own icon in the system's icon look (Stüdyo note 180, 9 Dec: "bunlar asla sistem ikonları
 * olmayacak; bu sistemde yüklü olan uygulamaları al, onlarda göster efekti"). The four looks follow Apple's Home
 * Screen customisation, made from the app's own icon layers — nothing is redrawn by hand:
 * <ul>
 *   <li>{@link Stil#VARSAYILAN}: the icon as the app ships it, in the Loxy squircle;</li>
 *   <li>{@link Stil#KOYU}: a dark tile; the app's glyph keeps its colours, a plain white glyph takes the app's own
 *       colour (taken from its background layer);</li>
 *   <li>{@link Stil#SEFFAF}: no tile at all — the host puts THE glass behind it — and the glyph turns into white
 *       light whose strength is the glyph's own brightness;</li>
 *   <li>{@link Stil#TONLU}: a dark tile and a glyph in the system tint (the two bars:
 *       {@link ParcaIkonKutusu#setTon}).</li>
 * </ul>
 * When the app ships a monochrome layer (Android's themed icon) the dark, clear and tinted looks use it; otherwise
 * the glyph is the foreground layer's brightness. The result is cached per size, look, theme and tint.
 */
public class ParcaUygulamaSimgesi extends Drawable {

    public enum Stil {
        VARSAYILAN("Varsayılan"), KOYU("Koyu"), SEFFAF("Şeffaf"), TONLU("Tonlu");

        public final String ad;

        Stil(String ad) {
            this.ad = ad;
        }
    }

    private static volatile Stil sSistem = Stil.VARSAYILAN;

    /** The system-wide app icon look (one setting; every app icon follows it). */
    public static void setSistemStili(Stil s) {
        sSistem = s == null ? Stil.VARSAYILAN : s;
    }

    public static Stil sistemStili() {
        return sSistem;
    }

    /** How round an icon is for what only knows a radius (its light, the window that grows out of it). */
    public static final float KOSE = 0.5f;

    private final Drawable mIkon;
    private final Drawable mOn;
    private final Drawable mArka;
    private final Drawable mTek;
    private Stil mStil;
    private Boolean mKoyu;
    private Bitmap mOnbellek;
    private int mAnahtar;
    private int mVurgu;
    private boolean mVurguHazir;
    private int mRenkliOn = -1;
    private float mOlcek = 1f;
    private int mAlpha = 255;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF mR = new RectF();

    /**
     * How a legacy (non-adaptive) icon is shaped, read once from its own pixels (10 Dec, note 82: "Logolar da kare
     * olmayacak"): a full-bleed square logo or a disc used to sit as a square / circle inside a white tile.
     */
    private enum EskiSekil {
        BILINMIYOR,
        /** Opaque to its corners: drawn edge to edge, the Loxy squircle cuts its corners. */
        KARE,
        /** A disc or a rounded square with its own background: it fills the tile, the tile takes its edge colour. */
        DOLU,
        /** A free-form mark on transparency: a tile behind it, the mark inset. */
        SERBEST
    }

    private EskiSekil mEskiSekil = EskiSekil.BILINMIYOR;
    /** The legacy logo's opaque box, as fractions of its own bounds. */
    private final RectF mEskiKutu = new RectF(0, 0, 1, 1);
    /** The colour just inside a DOLU logo's edge (the tile around it takes it, so no seam shows). */
    private int mEskiZemin = 0xFFFFFFFF;

    public ParcaUygulamaSimgesi(Drawable ikon) {
        mIkon = ikon.mutate();
        if (mIkon instanceof AdaptiveIconDrawable) {
            AdaptiveIconDrawable a = (AdaptiveIconDrawable) mIkon;
            mOn = a.getForeground();
            mArka = a.getBackground();
            mTek = android.os.Build.VERSION.SDK_INT >= 33 ? a.getMonochrome() : null;
        } else {
            mOn = null;
            mArka = null;
            mTek = null;
        }
    }

    /** null = the system look. */
    public ParcaUygulamaSimgesi setStil(Stil s) {
        if (s == mStil) return this;
        mStil = s;
        invalidateSelf();
        return this;
    }

    public ParcaUygulamaSimgesi setKoyu(Boolean k) {
        if (k == null ? mKoyu == null : k.equals(mKoyu)) return this;
        mKoyu = k;
        invalidateSelf();
        return this;
    }

    /** Press / bounce scale around the centre (1 = rest). */
    public void setOlcek(float o) {
        if (o == mOlcek) return;
        mOlcek = o;
        invalidateSelf();
    }

    public Stil etkinStil() {
        return mStil != null ? mStil : sSistem;
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void draw(Canvas c) {
        Rect b = getBounds();
        int s = Math.min(b.width(), b.height());
        if (s <= 0) return;
        Stil stil = etkinStil();
        boolean koyu = mKoyu != null && mKoyu;
        int anahtar = ((s * 31 + stil.ordinal()) * 31 + (koyu ? 1 : 0)) * 31;
        if (stil == Stil.TONLU) {
            anahtar = anahtar * 31 + Float.floatToIntBits(ParcaIkonKutusu.tonHue());
            anahtar = anahtar * 31 + Float.floatToIntBits(ParcaIkonKutusu.tonDoygunluk());
        }
        if (mOnbellek == null || anahtar != mAnahtar || mOnbellek.getWidth() != s) {
            mOnbellek = uret(s, stil, koyu);
            mAnahtar = anahtar;
        }
        c.save();
        c.scale(mOlcek, mOlcek, b.exactCenterX(), b.exactCenterY());
        mBoya.setAlpha(mAlpha);
        c.drawBitmap(mOnbellek, b.exactCenterX() - s / 2f, b.exactCenterY() - s / 2f, mBoya);
        c.restore();
    }

    private Bitmap uret(int s, Stil stil, boolean koyu) {
        Bitmap out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        switch (stil) {
            case KOYU:
                karo(cv, s, 0xFF1C1C1E);
                // Apple's dark look keeps a colourful mark as it is (Chrome, Photos, Gmail); only a plain light
                // glyph takes the app's own colour
                if (mOn != null && renkliOn()) {
                    katman(cv, s, mOn, null);
                } else if (mTek != null) {
                    katman(cv, s, mTek, new PorterDuffColorFilter(vurgu(true), PorterDuff.Mode.SRC_IN));
                } else if (mOn != null) {
                    katman(cv, s, mOn, isik(vurgu(true)));
                } else {
                    eski(cv, s, null);
                }
                break;
            case TONLU: {
                float h = ParcaIkonKutusu.tonHue();
                float d = ParcaIkonKutusu.tonDoygunluk();
                karo(cv, s, Color.HSVToColor(new float[] {h, d * 0.58f, 0.15f}));
                int ton = Color.HSVToColor(new float[] {h, d * 0.88f, 1f});
                if (mTek != null) {
                    katman(cv, s, mTek, new PorterDuffColorFilter(ton, PorterDuff.Mode.SRC_IN));
                } else if (mOn != null) {
                    katman(cv, s, mOn, isik(ton));
                } else {
                    eski(cv, s, isik(ton));
                }
                break;
            }
            case SEFFAF:
                // no body: THE glass is the tile (the host puts it behind); a faint lift so the shape reads
                cv.drawColor(koyu ? 0x0EFFFFFF : 0x1BFFFFFF);
                if (mTek != null) {
                    katman(cv, s, mTek, new PorterDuffColorFilter(0xF2FFFFFF, PorterDuff.Mode.SRC_IN));
                } else if (mOn != null) {
                    katman(cv, s, mOn, beyazIsik());
                } else {
                    eski(cv, s, beyazIsik());
                }
                break;
            case VARSAYILAN:
            default:
                if (mArka != null || mOn != null) {
                    if (mArka != null) katman(cv, s, mArka, null);
                    if (mOn != null) katman(cv, s, mOn, null);
                } else {
                    eskiIncele();
                    if (mEskiSekil == EskiSekil.DOLU) {
                        karo(cv, s, mEskiZemin);
                    } else if (mEskiSekil != EskiSekil.KARE) {
                        karo(cv, s, 0xFFFFFFFF);
                    }
                    eski(cv, s, null);
                }
                break;
        }
        // the shape icons have in the whole system, cut with soft edges
        Path p = new Path();
        mR.set(0, 0, s, s);
        LoxySquircle.addIcon(p, mR);
        p.setFillType(Path.FillType.INVERSE_WINDING);
        Paint kes = new Paint(Paint.ANTI_ALIAS_FLAG);
        kes.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        cv.drawPath(p, kes);
        if (stil != Stil.SEFFAF) {
            // the thin lit edge every part has (glass brings its own): a white icon stays a shape on a white card
            int kenar = out.getPixel(s / 2, Math.min(s - 1, Math.max(1, s / 24)));
            float d = android.content.res.Resources.getSystem().getDisplayMetrics().density;
            Path orta = new Path();
            mR.set(0, 0, s, s);
            mR.inset(LoxyEdge.inset(d), LoxyEdge.inset(d));
            LoxySquircle.addIcon(orta, mR);
            mR.set(0, 0, s, s);
            LoxyEdge.draw(cv, orta, mR, s * KOSE, kenar | 0xFF000000, 1f, d);
        }
        return out;
    }

    /** The plate of an icon that brings none, in the one change of tone an icon may have. */
    private static void karo(Canvas cv, int s, int renk) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(LoxyTint.soft(renk, 0, s));
        cv.drawRect(0, 0, s, s, p);
    }

    /** An adaptive layer: 108 units of which the middle 72 show, so it is drawn a quarter larger on each side. */
    private static void katman(Canvas cv, int s, Drawable d, ColorFilter f) {
        int pay = Math.round(s * 0.25f);
        d.setBounds(-pay, -pay, s + pay, s + pay);
        ColorFilter eski = d.getColorFilter();
        d.setColorFilter(f);
        d.draw(cv);
        d.setColorFilter(eski);
    }

    /**
     * A legacy (non-adaptive) icon. A square or filled logo is stretched so its opaque box fills the whole tile (the
     * squircle then gives it continuous corners: nothing square is left); a free-form mark is inset like Android's
     * own wrapping.
     */
    private void eski(Canvas cv, int s, ColorFilter f) {
        eskiIncele();
        if (mEskiSekil == EskiSekil.KARE || mEskiSekil == EskiSekil.DOLU) {
            float kw = Math.max(0.05f, mEskiKutu.width());
            float kh = Math.max(0.05f, mEskiKutu.height());
            // the logo's own box → the tile, a hair over so no fringe shows at the cut
            float sc = s / Math.min(kw, kh) * 1.02f;
            float sol = s / 2f - (mEskiKutu.centerX()) * sc;
            float ust = s / 2f - (mEskiKutu.centerY()) * sc;
            mIkon.setBounds(Math.round(sol), Math.round(ust), Math.round(sol + sc), Math.round(ust + sc));
        } else {
            int pay = Math.round(s * 0.12f);
            mIkon.setBounds(pay, pay, s - pay, s - pay);
        }
        mIkon.setColorFilter(f);
        mIkon.draw(cv);
        mIkon.setColorFilter(null);
    }

    /** Reads the legacy logo's shape once (a 64 px sample of its own pixels). */
    private void eskiIncele() {
        if (mEskiSekil != EskiSekil.BILINMIYOR) return;
        final int n = 64;
        int[] px = new int[n * n];
        try {
            Bitmap b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            Rect eskiSinir = new Rect(mIkon.getBounds());
            mIkon.setBounds(0, 0, n, n);
            mIkon.draw(c);
            mIkon.setBounds(eskiSinir);
            b.getPixels(px, 0, n, 0, 0, n, n);
            b.recycle();
        } catch (RuntimeException e) {
            mEskiSekil = EskiSekil.SERBEST;
            return;
        }
        // opaque to all four corners: a square logo
        if (a(px, n, 2, 2) > 200 && a(px, n, n - 3, 2) > 200 && a(px, n, 2, n - 3) > 200 && a(px, n, n - 3, n - 3) > 200) {
            mEskiKutu.set(0, 0, 1, 1);
            mEskiSekil = EskiSekil.KARE;
            return;
        }
        int x0 = n;
        int y0 = n;
        int x1 = -1;
        int y1 = -1;
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                if (Color.alpha(px[y * n + x]) > 128) {
                    if (x < x0) x0 = x;
                    if (x > x1) x1 = x;
                    if (y < y0) y0 = y;
                    if (y > y1) y1 = y;
                }
            }
        }
        if (x1 < 0) {
            mEskiSekil = EskiSekil.SERBEST;
            return;
        }
        int w = x1 - x0 + 1;
        int h = y1 - y0 + 1;
        int dolu = 0;
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) if (Color.alpha(px[y * n + x]) > 128) dolu++;
        }
        float oran = dolu / (float) (w * h);
        boolean kareye = Math.abs(w - h) <= n * 0.08f && Math.min(w, h) >= n * 0.45f;
        // a disc fills ~π/4 of its box, a rounded square more; both are one solid shape with its own background
        if (kareye && oran > 0.74f) {
            mEskiKutu.set(x0 / (float) n, y0 / (float) n, (x1 + 1) / (float) n, (y1 + 1) / (float) n);
            // the ring just inside the edge: its average colour becomes the tile's
            float cx = (x0 + x1) / 2f;
            float cy = (y0 + y1) / 2f;
            float rIc = Math.min(w, h) * 0.38f;
            float rDis = Math.min(w, h) * 0.47f;
            long rr = 0;
            long gg = 0;
            long bb = 0;
            int say = 0;
            for (int y = y0; y <= y1; y++) {
                for (int x = x0; x <= x1; x++) {
                    float d = (float) Math.hypot(x - cx, y - cy);
                    int p = px[y * n + x];
                    if (d >= rIc && d <= rDis && Color.alpha(p) > 220) {
                        rr += Color.red(p);
                        gg += Color.green(p);
                        bb += Color.blue(p);
                        say++;
                    }
                }
            }
            if (say > 8) {
                mEskiZemin = Color.rgb((int) (rr / say), (int) (gg / say), (int) (bb / say));
                mEskiSekil = EskiSekil.DOLU;
                return;
            }
        }
        mEskiSekil = EskiSekil.SERBEST;
    }

    private static int a(int[] px, int n, int x, int y) {
        return Color.alpha(px[y * n + x]);
    }

    /** The glyph's brightness times [renk] (a white glyph becomes [renk], darker parts darker), alpha kept. */
    private static ColorFilter isik(int renk) {
        float r = Color.red(renk) / 255f;
        float g = Color.green(renk) / 255f;
        float b = Color.blue(renk) / 255f;
        return new ColorMatrixColorFilter(new ColorMatrix(new float[] {
                0.2126f * r, 0.7152f * r, 0.0722f * r, 0, 0,
                0.2126f * g, 0.7152f * g, 0.0722f * g, 0, 0,
                0.2126f * b, 0.7152f * b, 0.0722f * b, 0, 0,
                0, 0, 0, 1, 0}));
    }

    /** Apple's clear look: white light whose strength is the glyph's own brightness. */
    private static ColorFilter beyazIsik() {
        return new ColorMatrixColorFilter(new ColorMatrix(new float[] {
                0, 0, 0, 0, 255,
                0, 0, 0, 0, 255,
                0, 0, 0, 0, 255,
                0.2126f * 0.95f, 0.7152f * 0.95f, 0.0722f * 0.95f, 0, 0}));
    }

    /** Whether the foreground carries real colours (a multi-colour mark) rather than a plain light glyph. */
    private boolean renkliOn() {
        if (mRenkliOn >= 0) return mRenkliOn == 1;
        Bitmap k = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888);
        katman(new Canvas(k), 24, mOn, null);
        float top = 0f;
        int n = 0;
        float[] hsv = new float[3];
        for (int y = 0; y < 24; y++) {
            for (int x = 0; x < 24; x++) {
                int px = k.getPixel(x, y);
                if (Color.alpha(px) < 128) continue;
                Color.colorToHSV(px, hsv);
                top += hsv[1];
                n++;
            }
        }
        mRenkliOn = n > 0 && top / n > 0.28f ? 1 : 0;
        return mRenkliOn == 1;
    }

    /** The app's own colour (its background layer's average, made vivid); [koyu] = readable on a dark tile. */
    private int vurgu(boolean koyu) {
        if (!mVurguHazir) {
            mVurguHazir = true;
            mVurgu = 0xFFFFFFFF;
            Drawable kaynak = mArka != null ? mArka : mIkon;
            Bitmap k = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888);
            if (kaynak == mArka) katman(new Canvas(k), 16, kaynak, null);
            else {
                kaynak.setBounds(0, 0, 16, 16);
                kaynak.draw(new Canvas(k));
            }
            long r = 0, g = 0, b = 0;
            int n = 0;
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 16; x++) {
                    int px = k.getPixel(x, y);
                    if (Color.alpha(px) < 128) continue;
                    r += Color.red(px);
                    g += Color.green(px);
                    b += Color.blue(px);
                    n++;
                }
            }
            if (n > 0) {
                float[] hsv = new float[3];
                Color.RGBToHSV((int) (r / n), (int) (g / n), (int) (b / n), hsv);
                if (hsv[1] > 0.15f) {
                    hsv[1] = Math.min(1f, hsv[1] * 1.15f + 0.1f);
                    hsv[2] = Math.max(hsv[2], 0.92f);
                    mVurgu = Color.HSVToColor(hsv);
                }
            }
        }
        return mVurgu;
    }

    // ------------------------------------------------------------------ drawable plumbing

    @Override
    public void setAlpha(int alpha) {
        if (alpha == mAlpha) return;
        mAlpha = alpha;
        invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter cf) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    @Override
    public int getIntrinsicWidth() {
        return -1;
    }

    @Override
    public int getIntrinsicHeight() {
        return -1;
    }
}
