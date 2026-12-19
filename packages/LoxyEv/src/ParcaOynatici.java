/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

import java.util.Locale;

/**
 * Media controls (item 161.1, "Medya kontrolleri: oynat/duraklat morfu, zaman kaydırıcısı, mini oynatıcı").
 *
 * <p>Two forms of one part:
 * <ul>
 *   <li><b>Full</b> ({@link Bicim#TAM}): title and artist, the time bar with elapsed / remaining time, and the three
 *       controls — back, play / pause, forward.</li>
 *   <li><b>Mini</b> ({@link Bicim#MINI}): the reference's mini player capsule — artwork, title, play / pause and
 *       forward; a tap on the rest opens the full player (the host's {@link Dinleyici#ac}).</li>
 * </ul>
 *
 * <p>Motion and feel:
 * <ul>
 *   <li>Play ↔ pause is one shape morphing on a spring: the triangle splits into the two bars and back.</li>
 *   <li>The time bar is thin at rest and thickens under the finger; dragging sets the position, and moving the
 *       finger down slows the scrub (full, half, quarter, fine — the reference's scrubbing speeds, said under the
 *       bar).</li>
 *   <li>Every control swells a little when pressed and settles back; a tick on release.</li>
 * </ul>
 *
 * <p>Nothing is made up: the position moves only from what the host reports ({@link #konum} with the time it was
 * true and the speed — the way the system's playback state works), and stands still when nothing plays.
 */
public class ParcaOynatici extends View implements CamliParca {

    public enum Bicim {
        TAM, MINI
    }

    public interface Dinleyici {
        default void oynatDuraklat() {
        }

        default void ileri() {
        }

        default void geri() {
        }

        default void konumSecildi(long ms) {
        }

        /** Mini form: the capsule itself was tapped (open the full player). */
        default void ac() {
        }
    }

    private static final String[] HIZLAR = {"", "Yarım hızda kaydırma", "Çeyrek hızda kaydırma", "İnce kaydırma"};
    private static final float[] HIZ_CARPAN = {1f, 0.5f, 0.25f, 0.1f};

    private final float d;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mKapakBoya = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final TextPaint mBaslik;
    private final TextPaint mSanatci;
    private final TextPaint mZaman;
    private final RectF mR = new RectF();
    private final RectF mCubuk = new RectF();
    private final Path mYol = new Path();
    private final Matrix mM = new Matrix();
    private final ParcaSembol mGeri = ParcaSembol.of(ParcaSembol.GERI_SAR, ParcaSembol.Agirlik.KALIN);
    private final ParcaSembol mIleri = ParcaSembol.of(ParcaSembol.ILERI, ParcaSembol.Agirlik.KALIN);
    private final ParcaSembol mNota = ParcaSembol.of(ParcaSembol.MUZIK, ParcaSembol.Agirlik.ORTA);
    private final LoxySpringValue mOynuyor;
    private final LoxySpringValue mCubukKalin;
    private final LoxySpringValue[] mBas = new LoxySpringValue[4];
    private Bicim mBicim = Bicim.TAM;
    private String mBaslikMetni = "";
    private String mSanatciMetni = "";
    private Bitmap mKapak;
    private long mSure;
    private long mKonum;
    private long mKonumZamani;
    private float mHiz = 1f;
    private boolean mCaliyor;
    private Boolean mKoyuZorla;
    private Dinleyici mDinleyici;
    // scrubbing
    private boolean mKaydiriyor;
    private long mKaydirKonum;
    private float mKaydirX;
    private float mKaydirY;
    private int mKaydirHiz;
    private int mBasilan = -1;
    /** While playing: redraw when the bar has moved a pixel or the second has changed, not every frame. */
    private final Runnable mTik = this::tik;

    private void tik() {
        if (!mCaliyor || !isAttachedToWindow()) return;
        invalidate();
        float en = Math.max(1f, getWidth() - 40 * d);
        long piksel = mSure > 0 ? (long) (mSure / en / Math.max(0.1f, Math.abs(mHiz))) : 1000L;
        long saniyeye = 1000L - (simdikiKonum() % 1000L);
        postDelayed(mTik, Math.max(16L, Math.min(piksel, saniyeye)));
    }

    public ParcaOynatici(Context c) {
        this(c, null);
    }

    public ParcaOynatici(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        mBaslik = ParcaYazi.boya(ParcaYazi.Stil.GOVDE_KALIN, d);
        mSanatci = ParcaYazi.boya(ParcaYazi.Stil.GOVDE, d);
        mZaman = ParcaYazi.boya(ParcaYazi.Stil.ACIKLAMA1, d);
        mZaman.setFontFeatureSettings("tnum");
        mOynuyor = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_BOUNCY), (v, h, s) -> invalidate());
        mCubukKalin = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SNAPPY), (v, h, s) -> invalidate());
        for (int i = 0; i < mBas.length; i++) {
            mBas[i] = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.BASMA), (v, h, s) -> invalidate());
        }
        setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                if (mBicim != Bicim.MINI) {
                    o.setEmpty();
                    return;
                }
                miniKapsul(mR);
                o.setRoundRect(Math.round(mR.left), Math.round(mR.top), Math.round(mR.right), Math.round(mR.bottom),
                        mR.height() / 2f);
            }
        });
        setFocusable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        // Apple's functional layer is glass by default (Anayasa Madde 71, LOXY_SIVI_CAM_YERLERI D1)
        ParcaCam.varsayilan(this, () -> true);
    }

    // ------------------------------------------------------------------ API (chainable)

    public ParcaOynatici bicim(Bicim b) {
        mBicim = b == null ? Bicim.TAM : b;
        requestLayout();
        invalidateOutline();
        invalidate();
        return this;
    }

    public ParcaOynatici parca(String baslik, String sanatci) {
        mBaslikMetni = baslik == null ? "" : baslik;
        mSanatciMetni = sanatci == null ? "" : sanatci;
        invalidate();
        return this;
    }

    public ParcaOynatici kapak(Bitmap b) {
        mKapak = b;
        invalidate();
        return this;
    }

    /** Length of the track (0 = unknown: no time bar). */
    public ParcaOynatici sure(long ms) {
        mSure = Math.max(0, ms);
        invalidate();
        return this;
    }

    /**
     * Where the track was at [zaman] ({@link SystemClock#elapsedRealtime}), playing at [hiz] (1 = normal) — as a
     * PlaybackState reports it; the bar moves on from it by itself while playing.
     */
    public ParcaOynatici konum(long ms, long zaman, float hiz) {
        mKonum = Math.max(0, ms);
        mKonumZamani = zaman;
        mHiz = hiz;
        invalidate();
        return this;
    }

    public ParcaOynatici caliyor(boolean c) {
        if (c == mCaliyor) return this;
        mCaliyor = c;
        mOynuyor.animateTo(c ? 1f : 0f);
        removeCallbacks(mTik);
        if (c && isAttachedToWindow()) post(mTik);
        setStateDescription(c ? "Çalıyor" : "Duraklatıldı");
        return this;
    }

    public ParcaOynatici dinleyici(Dinleyici l) {
        mDinleyici = l;
        return this;
    }

    public ParcaOynatici koyu(Boolean k) {
        mKoyuZorla = k;
        invalidate();
        return this;
    }

    /** Where the track is now (from the last report and the time since). */
    public long simdikiKonum() {
        if (mKaydiriyor) return mKaydirKonum;
        long k = mKonum;
        if (mCaliyor && mKonumZamani > 0) k += (long) ((SystemClock.elapsedRealtime() - mKonumZamani) * mHiz);
        return mSure > 0 ? Math.max(0, Math.min(mSure, k)) : Math.max(0, k);
    }

    static String zaman(long ms) {
        long s = Math.max(0, ms) / 1000;
        if (s >= 3600) return String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60);
        return String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    // ------------------------------------------------------------------ layout

    private boolean koyu() {
        if (mKoyuZorla != null) return mKoyuZorla;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        if (MeasureSpec.getMode(wSpec) == MeasureSpec.UNSPECIFIED) w = Math.round(340 * d);
        int h = mBicim == Bicim.MINI ? Math.round(64 * d) : Math.round(218 * d);
        setMeasuredDimension(w, resolveSize(h, hSpec));
    }

    private void miniKapsul(RectF out) {
        out.set(6 * d, 6 * d, getWidth() - 6 * d, getHeight() - 6 * d);
    }

    /** Centres of the controls: 0 back, 1 play / pause, 2 forward (full); 1 and 2 at the end (mini). */
    private float dugmeX(int i) {
        if (mBicim == Bicim.MINI) {
            miniKapsul(mR);
            return i == 1 ? mR.right - 76 * d : mR.right - 32 * d;
        }
        float cx = getWidth() / 2f;
        return i == 0 ? cx - 92 * d : i == 1 ? cx : cx + 92 * d;
    }

    private float dugmeY() {
        if (mBicim == Bicim.MINI) {
            miniKapsul(mR);
            return mR.centerY();
        }
        return getHeight() - 52 * d;
    }

    private void cubukYeri(RectF out) {
        float kalin = (6f + 6f * Math.max(0f, Math.min(1f, mCubukKalin.value()))) * d;
        float y = 92 * d;
        out.set(20 * d, y - kalin / 2f, getWidth() - 20 * d, y + kalin / 2f);
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void onDraw(Canvas c) {
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        boolean cam = ParcaCam.camli(this);
        int yazi = cam || koyu ? 0xFFFFFFFF : ramp.labelPrimary;
        int ikinci = cam || koyu ? 0x99FFFFFF : ramp.labelSecondary;
        if (mBicim == Bicim.MINI) {
            mini(c, ramp, koyu, cam, yazi, ikinci);
            return;
        }
        // title and artist
        mBaslik.setColor(yazi);
        mBaslik.setTextAlign(Paint.Align.LEFT);
        String b = mBaslikMetni.isEmpty() ? "Çalan bir şey yok" : mBaslikMetni;
        c.drawText(TextUtils.ellipsize(b, mBaslik, getWidth() - 40 * d, TextUtils.TruncateAt.END).toString(), 20 * d,
                34 * d, mBaslik);
        mSanatci.setColor(ikinci);
        c.drawText(TextUtils.ellipsize(mSanatciMetni, mSanatci, getWidth() - 40 * d, TextUtils.TruncateAt.END)
                .toString(), 20 * d, 56 * d, mSanatci);
        // the time bar
        if (mSure > 0) {
            cubukYeri(mCubuk);
            float oran = simdikiKonum() / (float) mSure;
            mBoya.setColor(cam || koyu ? 0x33FFFFFF : 0x1F000000);
            LoxySquircle.draw(c, mCubuk, mCubuk.height() / 2f, mBoya);
            mR.set(mCubuk.left, mCubuk.top, mCubuk.left + mCubuk.width() * oran, mCubuk.bottom);
            mBoya.setColor(cam || koyu ? (mKaydiriyor ? 0xFFFFFFFF : 0xB3FFFFFF) : (mKaydiriyor ? 0xFF000000
                    : 0x99000000));
            if (mR.width() > 0.5f) LoxySquircle.draw(c, mR, mCubuk.height() / 2f, mBoya);
            mZaman.setColor(ikinci);
            mZaman.setTextAlign(Paint.Align.LEFT);
            float zy = mCubuk.bottom + 20 * d;
            c.drawText(zaman(simdikiKonum()), mCubuk.left, zy, mZaman);
            mZaman.setTextAlign(Paint.Align.RIGHT);
            c.drawText("-" + zaman(mSure - simdikiKonum()), mCubuk.right, zy, mZaman);
            if (mKaydiriyor && mKaydirHiz > 0) {
                mZaman.setTextAlign(Paint.Align.CENTER);
                mZaman.setColor(yazi);
                c.drawText(HIZLAR[mKaydirHiz], getWidth() / 2f, zy, mZaman);
            }
        }
        // controls
        dugme(c, 0, mGeri, 30 * d, yazi);
        oynatDuraklat(c, dugmeX(1), dugmeY(), 22 * d * (1f + 0.12f * bas(1)), yazi);
        dugme(c, 2, mIleri, 30 * d, yazi);
    }

    private float bas(int i) {
        return Math.max(0f, Math.min(1.2f, mBas[i].value()));
    }

    private void dugme(Canvas c, int i, ParcaSembol s, float boy, int renk) {
        float b = bas(i);
        float g = boy * (1f + 0.14f * b);
        float cx = dugmeX(i);
        float cy = dugmeY();
        if (b > 0.01f) {
            // a soft disc under the finger
            float r = 26 * d * (0.8f + 0.2f * Math.min(1f, b));
            mBoya.setColor((renk & 0x00FFFFFF) | (Math.round(0x22 * Math.min(1f, b)) << 24));
            mR.set(cx - r, cy - r, cx + r, cy + r);
            LoxySquircle.draw(c, mR, r, mBoya);
        }
        s.setBounds(Math.round(cx - g / 2f), Math.round(cy - g / 2f), Math.round(cx + g / 2f),
                Math.round(cy + g / 2f));
        s.setTint(renk);
        s.draw(c);
    }

    /**
     * Play ↔ pause as one shape: two quads. At 0 they are the two halves of the triangle ▶ (split down the
     * middle); at 1 they are the two bars ❚❚. In between their corners travel on the spring.
     */
    private void oynatDuraklat(Canvas c, float cx, float cy, float r, int renk) {
        float t = Math.max(-0.1f, Math.min(1.1f, mOynuyor.value()));
        float b = bas(1);
        if (b > 0.01f) {
            float rr = r * 1.6f * (0.8f + 0.2f * Math.min(1f, b));
            mBoya.setColor((renk & 0x00FFFFFF) | (Math.round(0x22 * Math.min(1f, b)) << 24));
            mR.set(cx - rr, cy - rr, cx + rr, cy + rr);
            LoxySquircle.draw(c, mR, rr, mBoya);
        }
        // triangle: left half (x -0.8r..0.05r), right half (0.05r..0.9r), apex at 0.9r
        float h = r;
        float[][] ucgenSol = {{-0.75f * r, -h}, {0.07f * r, -h * 0.53f}, {0.07f * r, h * 0.53f}, {-0.75f * r, h}};
        float[][] ucgenSag = {{0.07f * r, -h * 0.53f}, {0.95f * r, 0f}, {0.95f * r, 0f}, {0.07f * r, h * 0.53f}};
        float bw = 0.52f * r;
        float ara = 0.36f * r;
        float[][] cubukSol = {{-ara - bw, -h * 0.92f}, {-ara, -h * 0.92f}, {-ara, h * 0.92f}, {-ara - bw, h * 0.92f}};
        float[][] cubukSag = {{ara, -h * 0.92f}, {ara + bw, -h * 0.92f}, {ara + bw, h * 0.92f}, {ara, h * 0.92f}};
        mBoya.setColor(renk);
        mYol.rewind();
        dortgen(mYol, cx, cy, ucgenSol, cubukSol, t);
        dortgen(mYol, cx, cy, ucgenSag, cubukSag, t);
        // soften the corners a little (the reference's play glyph is not razor sharp)
        mBoya.setPathEffect(new android.graphics.CornerPathEffect(2.2f * d));
        c.drawPath(mYol, mBoya);
        mBoya.setPathEffect(null);
    }

    private static void dortgen(Path p, float cx, float cy, float[][] a, float[][] b, float t) {
        for (int i = 0; i < 4; i++) {
            float x = cx + a[i][0] + (b[i][0] - a[i][0]) * t;
            float y = cy + a[i][1] + (b[i][1] - a[i][1]) * t;
            if (i == 0) p.moveTo(x, y);
            else p.lineTo(x, y);
        }
        p.close();
    }

    private void mini(Canvas c, LoxyColors.Ramp ramp, boolean koyu, boolean cam, int yazi, int ikinci) {
        miniKapsul(mR);
        if (!cam) {
            mBoya.setColor(koyu ? 0xFF2C2C2E : 0xFFFFFFFF);
            mBoya.setShadowLayer(14 * d, 0, 4 * d, 0x29000000);
            LoxySquircle.draw(c, mR, mR.height() / 2f, mBoya);
            mBoya.clearShadowLayer();
        } else {
            invalidateOutline();
        }
        float s = 1f + 0.03f * bas(3);
        RectF kap = new RectF(mR.left + 8 * d, mR.top + 8 * d, mR.left + 8 * d + (mR.height() - 16 * d),
                mR.bottom - 8 * d);
        kapak(c, kap, 9 * d * s, koyu);
        float x = kap.right + 12 * d;
        float sag = dugmeX(1) - 26 * d;
        mBaslik.setColor(yazi);
        mBaslik.setTextAlign(Paint.Align.LEFT);
        String b = mBaslikMetni.isEmpty() ? "Çalan bir şey yok" : mBaslikMetni;
        c.drawText(TextUtils.ellipsize(b, mBaslik, sag - x, TextUtils.TruncateAt.END).toString(), x,
                mR.centerY() - 2 * d, mBaslik);
        mSanatci.setColor(ikinci);
        c.drawText(TextUtils.ellipsize(mSanatciMetni, mSanatci, sag - x, TextUtils.TruncateAt.END).toString(), x,
                mR.centerY() + 17 * d, mSanatci);
        oynatDuraklat(c, dugmeX(1), dugmeY(), 11 * d * (1f + 0.12f * bas(1)), yazi);
        dugme(c, 2, mIleri, 24 * d, yazi);
        // the thin progress line under the capsule's text (the reference's mini player shows none; ours does,
        // a hairline, only while something with a length plays)
        if (mSure > 0) {
            float oran = simdikiKonum() / (float) mSure;
            RectF cizgi = new RectF(x, mR.bottom - 9 * d, sag, mR.bottom - 7 * d);
            mBoya.setColor((yazi & 0x00FFFFFF) | 0x26000000);
            LoxySquircle.draw(c, cizgi, cizgi.height() / 2f, mBoya);
            cizgi.right = cizgi.left + cizgi.width() * oran;
            mBoya.setColor((yazi & 0x00FFFFFF) | 0x99000000);
            if (cizgi.width() > 0.5f) LoxySquircle.draw(c, cizgi, cizgi.height() / 2f, mBoya);
        }
    }

    /** The artwork in a continuous-corner square; a note symbol on a soft fill when there is none. */
    private void kapak(Canvas c, RectF r, float k, boolean koyu) {
        mYol.rewind();
        LoxySquircle.addRect(mYol, r, k, LoxySquircle.N_APP_ICON);
        if (mKapak != null) {
            BitmapShader sh = new BitmapShader(mKapak, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            float sc = Math.max(r.width() / mKapak.getWidth(), r.height() / mKapak.getHeight());
            mM.setScale(sc, sc);
            mM.postTranslate(r.centerX() - mKapak.getWidth() * sc / 2f, r.centerY() - mKapak.getHeight() * sc / 2f);
            sh.setLocalMatrix(mM);
            mKapakBoya.setShader(sh);
            c.drawPath(mYol, mKapakBoya);
            mKapakBoya.setShader(null);
            return;
        }
        mBoya.setColor(koyu ? 0xFF3A3A3C : 0xFFE5E5EA);
        c.drawPath(mYol, mBoya);
        int g = Math.round(r.width() * 0.46f);
        mNota.setBounds(Math.round(r.centerX() - g / 2f), Math.round(r.centerY() - g / 2f),
                Math.round(r.centerX() + g / 2f), Math.round(r.centerY() + g / 2f));
        mNota.setTint(koyu ? 0x99FFFFFF : 0x80000000);
        mNota.draw(c);
    }

    // ------------------------------------------------------------------ touch

    /** 0 back, 1 play / pause, 2 forward, 3 the mini capsule, 4 the time bar, -1 nothing. */
    private int bolge(float x, float y) {
        for (int i = mBicim == Bicim.MINI ? 1 : 0; i <= 2; i++) {
            if (Math.hypot(x - dugmeX(i), y - dugmeY()) < 30 * d) return i;
        }
        if (mBicim == Bicim.MINI) {
            miniKapsul(mR);
            return mR.contains(x, y) ? 3 : -1;
        }
        if (mSure > 0) {
            cubukYeri(mCubuk);
            if (y > mCubuk.top - 22 * d && y < mCubuk.bottom + 22 * d) return 4;
        }
        return -1;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        float x = e.getX();
        float y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                mBasilan = bolge(x, y);
                if (mBasilan < 0) return false;
                getParent().requestDisallowInterceptTouchEvent(true);
                if (mBasilan == 4) {
                    mKaydiriyor = true;
                    mKaydirKonum = simdikiKonum();
                    mKaydirX = x;
                    mKaydirY = y;
                    mKaydirHiz = 0;
                    mCubukKalin.animateTo(1f);
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                } else {
                    mBas[mBasilan].animateTo(1f);
                }
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE:
                if (mKaydiriyor) {
                    cubukYeri(mCubuk);
                    // farther below the bar = slower scrubbing
                    float asagi = y - mCubuk.bottom;
                    int hiz = asagi < 60 * d ? 0 : asagi < 120 * d ? 1 : asagi < 180 * d ? 2 : 3;
                    if (hiz != mKaydirHiz) {
                        mKaydirHiz = hiz;
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    }
                    float dx = (x - mKaydirX) * HIZ_CARPAN[mKaydirHiz];
                    mKaydirX = x;
                    mKaydirKonum = Math.max(0, Math.min(mSure, mKaydirKonum + (long) (dx / mCubuk.width() * mSure)));
                    invalidate();
                } else if (mBasilan >= 0 && mBasilan != bolge(x, y)) {
                    mBas[mBasilan].animateTo(0f);
                    mBasilan = -1;
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (mKaydiriyor) {
                    mKaydiriyor = false;
                    mCubukKalin.animateTo(0f);
                    mKonum = mKaydirKonum;
                    mKonumZamani = SystemClock.elapsedRealtime();
                    if (mDinleyici != null) mDinleyici.konumSecildi(mKaydirKonum);
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                } else if (mBasilan >= 0) {
                    mBas[mBasilan].animateTo(0f);
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    calistir(mBasilan);
                }
                mBasilan = -1;
                invalidate();
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (mKaydiriyor) {
                    mKaydiriyor = false;
                    mCubukKalin.animateTo(0f);
                }
                if (mBasilan >= 0) mBas[mBasilan].animateTo(0f);
                mBasilan = -1;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    private void calistir(int i) {
        if (mDinleyici == null) return;
        switch (i) {
            case 0:
                mDinleyici.geri();
                break;
            case 1:
                mDinleyici.oynatDuraklat();
                break;
            case 2:
                mDinleyici.ileri();
                break;
            case 3:
                mDinleyici.ac();
                break;
            default:
                break;
        }
    }

    // ------------------------------------------------------------------ accessibility

    private static final int A_OYNAT = View.generateViewId();
    private static final int A_ILERI = View.generateViewId();
    private static final int A_GERI = View.generateViewId();

    @Override
    public CharSequence getAccessibilityClassName() {
        return android.widget.SeekBar.class.getName();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        String b = mBaslikMetni.isEmpty() ? "Çalan bir şey yok" : mBaslikMetni
                + (mSanatciMetni.isEmpty() ? "" : ", " + mSanatciMetni);
        info.setContentDescription(b);
        info.setStateDescription((mCaliyor ? "Çalıyor" : "Duraklatıldı")
                + (mSure > 0 ? ", " + zaman(simdikiKonum()) + " / " + zaman(mSure) : ""));
        info.addAction(new AccessibilityNodeInfo.AccessibilityAction(A_OYNAT, mCaliyor ? "Duraklat" : "Oynat"));
        info.addAction(new AccessibilityNodeInfo.AccessibilityAction(A_ILERI, "Sonraki"));
        if (mBicim == Bicim.TAM) info.addAction(new AccessibilityNodeInfo.AccessibilityAction(A_GERI, "Önceki"));
        if (mSure > 0) {
            info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT,
                    0, mSure / 1000f, simdikiKonum() / 1000f));
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        }
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle args) {
        if (action == A_OYNAT) {
            calistir(1);
            return true;
        }
        if (action == A_ILERI) {
            calistir(2);
            return true;
        }
        if (action == A_GERI) {
            calistir(0);
            return true;
        }
        if (mSure > 0 && (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                || action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) {
            long k = simdikiKonum() + (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? 10_000 : -10_000);
            k = Math.max(0, Math.min(mSure, k));
            mKonum = k;
            mKonumZamani = SystemClock.elapsedRealtime();
            if (mDinleyici != null) mDinleyici.konumSecildi(k);
            invalidate();
            return true;
        }
        return super.performAccessibilityAction(action, args);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (mCaliyor) post(mTik);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(mTik);
        mOynuyor.stop();
        super.onDetachedFromWindow();
    }

    /** The real glass: a glass part is drawn in its stage's glass layer, not with the content. */
    @Override
    public void draw(android.graphics.Canvas c) {
        if (ParcaCamSahnesi.atla(this, c)) return;
        super.draw(c);
    }
}
