/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;

import com.loxy.common.LoxyHaptics;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

/**
 * The bottom sheet ("alttan sayfa"). It rises from the bottom edge and rests at detents (e.g. half and almost
 * full); it follows the finger, a fling carries it to the detent it is heading for, and pulled down past the lowest
 * detent it closes. Floating (iOS 26): at the lower detents it floats with a margin on every side and all corners
 * round, concentric with the display; at the top detent it meets the edges. Its body is THE glass with one line,
 * {@code setLiquidGlass(true)}; a grabber sits at the top. Children are laid out inside the sheet's body.
 *
 * <pre>
 *   ParcaAltSayfa s = new ParcaAltSayfa(c).duraklar(0.5f, 0.93f).yuzen(true);
 *   s.setLiquidGlass(true);
 *   s.addView(content);               // laid out in the body
 *   parent.addView(s, MATCH, MATCH);  // full-size; the sheet places itself
 *   s.ac(0);
 * </pre>
 */
public class ParcaAltSayfa extends FrameLayout implements CamliParca {

    public interface Dinleyici {
        /** [yukseklik] px of the sheet above the bottom edge; [oran] 0 closed .. 1 at the top detent. */
        void konum(ParcaAltSayfa s, float yukseklik, float oran);

        default void kapandi(ParcaAltSayfa s) {
        }
    }

    private final float mDensity;
    private final int mSlop;
    private final LoxySpringValue mY;
    private float[] mDurak = {0.5f, 0.93f};
    private boolean mYuzen;
    private float mEkranKosesi;
    private Boolean mKoyuZorla;
    private Dinleyici mDinleyici;
    private VelocityTracker mHiz;
    private float mDownY;
    private float mY0;
    private boolean mSurukle;
    private final Paint mTutamak = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** The page behind (it shrinks into a card and dims as the sheet rises to its top detent). */
    private View mArka;
    private ViewOutlineProvider mArkaEskiOutline;
    private boolean mArkaEskiKirp;
    private android.graphics.drawable.Drawable mArkaEskiOn;
    private boolean mArkaDegisti;
    private float mArkaK;
    private final android.graphics.drawable.ColorDrawable mKarartma =
            new android.graphics.drawable.ColorDrawable(0xFF000000);
    private final ViewOutlineProvider mArkaOutline = new ViewOutlineProvider() {
        @Override
        public void getOutline(View v, Outline o) {
            o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), Math.max(1f, mEkranKosesi * 0.8f * mArkaK));
        }
    };

    public ParcaAltSayfa(Context c) {
        this(c, null);
    }

    public ParcaAltSayfa(Context c, AttributeSet a) {
        super(c, a);
        mDensity = getResources().getDisplayMetrics().density;
        mSlop = ViewConfiguration.get(c).getScaledTouchSlop();
        mEkranKosesi = 40 * mDensity;
        mY = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.SAYFA), (v, hz, s) -> {
            yerlestir();
            if (s && v < 1f && mDinleyici != null) mDinleyici.kapandi(this);
        });
        setWillNotDraw(false);
        setClipToOutline(true);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                float in = kenar();
                float alt = mY.value() - kenarAlt();
                o.setRoundRect(Math.round(in), 0, Math.round(getWidth() - in), Math.round(Math.max(1f, alt)),
                        kose());
            }
        });
        setVisibility(INVISIBLE);
        // Apple's functional layer is glass by default (Anayasa Madde 71, LOXY_SIVI_CAM_YERLERI D1)
        ParcaCam.varsayilan(this, () -> true);
    }

    /** The resting heights, as fractions of the parent's height, lowest first. */
    public ParcaAltSayfa duraklar(float... oranlar) {
        mDurak = oranlar.clone();
        return this;
    }

    /** Floating at the lower detents (iOS 26). */
    public ParcaAltSayfa yuzen(boolean y) {
        mYuzen = y;
        return this;
    }

    /** The display's corner radius (the floating sheet's corners are concentric with it). */
    public ParcaAltSayfa ekranKosesi(float px) {
        mEkranKosesi = px;
        return this;
    }

    public ParcaAltSayfa koyu(boolean k) {
        mKoyuZorla = k;
        return this;
    }

    public void setDinleyici(Dinleyici d) {
        mDinleyici = d;
    }

    /**
     * The page behind the sheet (iOS: at the large detent the presenting page steps back): it shrinks a little
     * toward the top, its corners round concentric with the display, it dims and moves down a few dp, all with the
     * sheet's own spring; at the lower detents it stays as it is. Its own outline and foreground come back when the
     * sheet leaves the top.
     */
    public ParcaAltSayfa arkaplan(View arka) {
        arkaGeriAl();
        mArka = arka;
        return this;
    }

    private void arkaUygula() {
        if (mArka == null) return;
        float k = mY.value() <= 0.5f ? 0f : mDurak.length < 2 ? oran() : yukselis();
        k = Math.max(0f, Math.min(1f, k));
        mArkaK = k;
        if (k <= 0.001f) {
            arkaGeriAl();
            return;
        }
        if (!mArkaDegisti) {
            mArkaEskiOutline = mArka.getOutlineProvider();
            mArkaEskiKirp = mArka.getClipToOutline();
            mArkaEskiOn = mArka.getForeground();
            mArka.setOutlineProvider(mArkaOutline);
            mArka.setClipToOutline(true);
            mArka.setForeground(mKarartma);
            mArkaDegisti = true;
        }
        float s = 1f - 0.07f * k;
        mArka.setPivotX(mArka.getWidth() / 2f);
        mArka.setPivotY(0f);
        mArka.setScaleX(s);
        mArka.setScaleY(s);
        mArka.setTranslationY(k * 14 * mDensity);
        mKarartma.setAlpha(Math.round(255 * 0.24f * k));
        mArka.invalidateOutline();
    }

    private void arkaGeriAl() {
        if (mArka == null || !mArkaDegisti) return;
        mArka.setScaleX(1f);
        mArka.setScaleY(1f);
        mArka.setTranslationY(0f);
        mArka.setOutlineProvider(mArkaEskiOutline);
        mArka.setClipToOutline(mArkaEskiKirp);
        mArka.setForeground(mArkaEskiOn);
        mArka.invalidateOutline();
        mArkaDegisti = false;
    }

    /** Opens (or moves) to detent [i]. */
    public void ac(int i) {
        setVisibility(VISIBLE);
        mY.animateTo(durakPx(i));
    }

    public void kapat() {
        mY.animateTo(0f);
    }

    /** For still frames: the sheet at detent [i] at once. */
    public void hemen(int i) {
        setVisibility(VISIBLE);
        mY.snapTo(durakPx(i));
    }

    public float yukseklik() {
        return mY.value();
    }

    /** 0 closed .. 1 at the top detent. */
    public float oran() {
        float ust = durakPx(mDurak.length - 1);
        return ust <= 0 ? 0f : mY.value() / ust;
    }

    private float durakPx(int i) {
        View p = (View) getParent();
        float h = p != null && p.getHeight() > 0 ? p.getHeight() : getHeight();
        return h * mDurak[Math.max(0, Math.min(mDurak.length - 1, i))];
    }

    /** How "up" the sheet is between the lowest and the top detent (floating → edge to edge). */
    private float yukselis() {
        if (mDurak.length < 2) return 1f;
        float a = durakPx(0);
        float b = durakPx(mDurak.length - 1);
        return Math.max(0f, Math.min(1f, (mY.value() - a) / Math.max(1f, b - a)));
    }

    private float kenar() {
        return mYuzen ? 8 * mDensity * (1f - yukselis()) : 0f;
    }

    private float kenarAlt() {
        return kenar();
    }

    private float kose() {
        if (!mYuzen) return 38 * mDensity;
        return mEkranKosesi - kenar() * 0.5f;
    }

    private void yerlestir() {
        View p = (View) getParent();
        if (p == null) return;
        setTranslationY(p.getHeight() - mY.value());
        invalidateOutline();
        // children follow the body's sides
        float in = kenar();
        for (int i = 0; i < getChildCount(); i++) {
            View c = getChildAt(i);
            c.setTranslationX(0);
            c.setPivotX(c.getWidth() / 2f);
            float s = getWidth() <= 0 ? 1f : (getWidth() - 2 * in) / getWidth();
            c.setScaleX(s);
            c.setPivotY(0);
            c.setScaleY(s);
        }
        invalidate();
        arkaUygula();
        if (mDinleyici != null) mDinleyici.konum(this, mY.value(), oran());
        setVisibility(mY.value() > 0.5f ? VISIBLE : INVISIBLE);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        yerlestir();
    }

    @Override
    protected void dispatchDraw(Canvas c) {
        super.dispatchDraw(c);
        boolean koyu = mKoyuZorla != null ? mKoyuZorla : true;
        mTutamak.setColor(koyu ? 0x66FFFFFF : 0x40000000);
        float w = 36 * mDensity;
        float t = 6 * mDensity;
        LoxySquircle.draw(c, getWidth() / 2f - w / 2f, t, getWidth() / 2f + w / 2f, t + 5 * mDensity, 2.5f * mDensity, mTutamak);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDownY = e.getRawY();
                mY0 = mY.value();
                mSurukle = false;
                hizBaslat(e);
                return false;
            case MotionEvent.ACTION_MOVE:
                if (Math.abs(e.getRawY() - mDownY) > mSlop) {
                    mSurukle = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                }
                return false;
            default:
                return false;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (mHiz != null) mHiz.addMovement(rawOlay(e));
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDownY = e.getRawY();
                mY0 = mY.value();
                hizBaslat(e);
                return true;
            case MotionEvent.ACTION_MOVE: {
                float v = mY0 - (e.getRawY() - mDownY);
                float ust = durakPx(mDurak.length - 1);
                // rubber past the top detent
                if (v > ust) v = ust + (v - ust) * 0.25f;
                mY.snapTo(Math.max(0f, v));
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                float hiz = 0f;
                if (mHiz != null) {
                    mHiz.computeCurrentVelocity(1000);
                    hiz = -mHiz.getYVelocity();
                    mHiz.recycle();
                    mHiz = null;
                }
                // where the throw is heading: project the release with the velocity, then the nearest detent
                float hedef = mY.value() + hiz * 0.18f;
                float enIyi = 0f;
                float fark = Float.MAX_VALUE;
                for (int i = 0; i < mDurak.length; i++) {
                    float d = Math.abs(durakPx(i) - hedef);
                    if (d < fark) {
                        fark = d;
                        enIyi = durakPx(i);
                    }
                }
                if (hedef < durakPx(0) * 0.55f) enIyi = 0f;
                mY.kick(hiz);
                mY.animateTo(enIyi);
                if (mSurukle) LoxyHaptics.tick(this);
                return true;
            }
            default:
                return true;
        }
    }

    private void hizBaslat(MotionEvent e) {
        if (mHiz != null) mHiz.recycle();
        mHiz = VelocityTracker.obtain();
        mHiz.addMovement(rawOlay(e));
    }

    /** The event in raw (screen) coordinates: the sheet itself moves under the finger. */
    private MotionEvent rawOlay(MotionEvent e) {
        MotionEvent m = MotionEvent.obtain(e);
        m.setLocation(e.getRawX(), e.getRawY());
        return m;
    }

    /** The real glass: a glass part is drawn in its stage's glass layer, not with the content. */
    @Override
    public void draw(android.graphics.Canvas c) {
        if (ParcaCamSahnesi.atla(this, c)) return;
        super.draw(c);
    }
}
