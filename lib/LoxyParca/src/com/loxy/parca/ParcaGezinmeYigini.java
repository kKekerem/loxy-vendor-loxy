/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityEvent;
import android.widget.FrameLayout;

import com.loxy.common.LoxySpringValue;

import java.util.ArrayList;
import java.util.List;

/**
 * Navigation stack (item 159.4, "Geri hareketi: kenardan kaydırınca önceki sayfa altında kayar (parallaks + gölge)"):
 * pages pushed on top of each other the way Settings and every iOS app go deeper — and back, by the back key, by a
 * back button, or by sliding the page away with a finger.
 *
 * <ul>
 *   <li>Push: the new page comes in from the trailing edge on a spring; the page under it moves a third of the way
 *       the other way (parallax) and dims a little; a soft shadow runs down the new page's leading edge.</li>
 *   <li>Back by finger: a drag that starts anywhere on the page and goes toward the trailing edge (iOS 26: the
 *       whole page is the back gesture, not only the edge) takes the page with the finger, the one under it
 *       uncovering in parallax. Let go past a third of the width or with a fast flick and it finishes on the
 *       spring with the finger's speed carried over; otherwise it springs back.</li>
 *   <li>Pages that scroll sideways themselves can opt out ({@link #kenardanYalniz}: only an edge drag goes back).</li>
 * </ul>
 *
 * <p>Right-to-left layouts mirror every direction. Reduced motion keeps the spring but drops the parallax.
 */
public class ParcaGezinmeYigini extends FrameLayout {

    public interface Dinleyici {
        /** The top page changed ([derinlik] pages deep, 1 = the root). */
        void degisti(ParcaGezinmeYigini y, View ust, int derinlik);
    }

    private static final float PARALLAKS = 0.3f;
    private static final float KARARMA = 0.12f;

    private final float d;
    private final int mSlop;
    private final List<View> mSayfalar = new ArrayList<>();
    private final List<CharSequence> mBasliklar = new ArrayList<>();
    private final LoxySpringValue mKonum;
    private final Paint mGolge = new Paint();
    private final Paint mKarartma = new Paint();
    /** 0 = the top page in place, 1 = it is off to the trailing side (its parent shows). */
    private View mGiden;
    private boolean mCikariliyor;
    private boolean mSurukle;
    private boolean mSurukleBekle;
    private float mDownX;
    private float mDownY;
    private VelocityTracker mHiz;
    private boolean mKenardanYalniz;
    private Dinleyici mDinleyici;
    private boolean mKoyu = true;

    public ParcaGezinmeYigini(Context c) {
        this(c, null);
    }

    public ParcaGezinmeYigini(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        mSlop = ViewConfiguration.get(c).getScaledTouchSlop();
        mKonum = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.SAYFA), (v, h, s) -> {
            yerlestir();
            if (s) bitti(v);
        });
        setWillNotDraw(false);
        setClipChildren(true);
        mKoyu = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    // ------------------------------------------------------------------ API

    /** The root page (replaces everything). */
    public ParcaGezinmeYigini kok(View sayfa, CharSequence baslik) {
        removeAllViews();
        mSayfalar.clear();
        mBasliklar.clear();
        mSayfalar.add(sayfa);
        mBasliklar.add(baslik);
        addView(sayfa, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        mKonum.snapTo(0f);
        yerlestir();
        haberVer();
        return this;
    }

    /** Pushes [sayfa] titled [baslik] on top; it slides in. */
    public void it(View sayfa, CharSequence baslik) {
        if (mCikariliyor) {
            // a push during a pop: finish the pop at once
            mKonum.snapTo(1f);
            bitti(1f);
        }
        mSayfalar.add(sayfa);
        mBasliklar.add(baslik);
        addView(sayfa, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        mKonum.snapTo(1f);
        mKonum.animateTo(0f);
        yerlestir();
        haberVer();
    }

    /** Back one page (false at the root). */
    public boolean geri() {
        if (mSayfalar.size() < 2 || mCikariliyor) return false;
        mCikariliyor = true;
        mKonum.animateTo(1f);
        return true;
    }

    /** Back to the root. */
    public void kokeDon() {
        while (mSayfalar.size() > 2) {
            View v = mSayfalar.remove(mSayfalar.size() - 2);
            mBasliklar.remove(mBasliklar.size() - 2);
            removeView(v);
        }
        geri();
    }

    public int derinlik() {
        return mSayfalar.size();
    }

    public View ust() {
        return mSayfalar.isEmpty() ? null : mSayfalar.get(mSayfalar.size() - 1);
    }

    /** The title of the page under the top one (for a "‹ Ayarlar" back button), or null at the root. */
    public CharSequence oncekiBaslik() {
        return mBasliklar.size() < 2 ? null : mBasliklar.get(mBasliklar.size() - 2);
    }

    /** Only a drag from the leading edge goes back (pages with their own horizontal scrolling). */
    public ParcaGezinmeYigini kenardanYalniz(boolean k) {
        mKenardanYalniz = k;
        return this;
    }

    public ParcaGezinmeYigini dinleyici(Dinleyici l) {
        mDinleyici = l;
        return this;
    }

    public ParcaGezinmeYigini koyu(boolean k) {
        mKoyu = k;
        invalidate();
        return this;
    }

    private void haberVer() {
        View u = ust();
        if (u != null) {
            CharSequence b = mBasliklar.get(mBasliklar.size() - 1);
            if (b != null) announceForAccessibility(b);
            u.sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
        }
        if (mDinleyici != null) mDinleyici.degisti(this, u, mSayfalar.size());
    }

    private boolean rtl() {
        return getLayoutDirection() == LAYOUT_DIRECTION_RTL;
    }

    // ------------------------------------------------------------------ placing the two top pages

    private void yerlestir() {
        int n = mSayfalar.size();
        if (n == 0) return;
        float w = getWidth();
        float k = Math.max(-0.05f, Math.min(1.05f, mKonum.value()));
        float yon = rtl() ? -1f : 1f;
        boolean azalt = ParcaYay.hareketAzalt(getContext());
        View ust = mSayfalar.get(n - 1);
        ust.setTranslationX(yon * w * k);
        ust.setVisibility(VISIBLE);
        if (n >= 2) {
            View alt = mSayfalar.get(n - 2);
            alt.setVisibility(k > 0.001f ? VISIBLE : INVISIBLE);
            alt.setTranslationX(azalt ? 0f : -yon * w * PARALLAKS * (1f - k));
        }
        for (int i = 0; i < n - 2; i++) mSayfalar.get(i).setVisibility(INVISIBLE);
        invalidate();
    }

    /** The spring settled at [v]: a pop that reached the side removes the page. */
    private void bitti(float v) {
        if (mCikariliyor && v >= 0.999f && mSayfalar.size() >= 2) {
            View g = mSayfalar.remove(mSayfalar.size() - 1);
            mBasliklar.remove(mBasliklar.size() - 1);
            removeView(g);
            mCikariliyor = false;
            mKonum.snapTo(0f);
            yerlestir();
            haberVer();
        } else if (v <= 0.001f) {
            mCikariliyor = false;
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        mGolge.setShader(null);
        yerlestir();
    }

    @Override
    protected boolean drawChild(Canvas c, View child, long t) {
        int n = mSayfalar.size();
        boolean sonuncu = n >= 2 && child == mSayfalar.get(n - 1);
        if (sonuncu) {
            // the page under it dims as the top one covers it
            float k = Math.max(0f, Math.min(1f, mKonum.value()));
            float kar = KARARMA * (1f - k);
            if (kar > 0.002f) {
                mKarartma.setColor(((Math.round(255 * kar)) << 24));
                c.drawRect(0, 0, getWidth(), getHeight(), mKarartma);
            }
            // a soft shadow down the top page's leading edge
            float x = child.getTranslationX() + (rtl() ? getWidth() : 0f);
            float gen = 18 * d;
            int koyuluk = Math.round((mKoyu ? 0x55 : 0x26) * Math.min(1f, (1f - k) * 4f) * Math.min(1f, k * 6f + 0.0f));
            if (k > 0.001f && k < 0.999f && koyuluk > 0) {
                float x0 = rtl() ? x : x - gen;
                float x1 = rtl() ? x + gen : x;
                mGolge.setShader(new LinearGradient(rtl() ? x1 : x0, 0, rtl() ? x0 : x1, 0, 0x00000000,
                        koyuluk << 24, Shader.TileMode.CLAMP));
                c.drawRect(x0, 0, x1, getHeight(), mGolge);
            }
        }
        return super.drawChild(c, child, t);
    }

    // ------------------------------------------------------------------ the back gesture

    private boolean geriSuruklemeBaslar(MotionEvent e) {
        if (mSayfalar.size() < 2 || mCikariliyor) return false;
        float dx = (e.getX() - mDownX) * (rtl() ? -1f : 1f);
        float dy = Math.abs(e.getY() - mDownY);
        if (dx < mSlop || dx < dy * 1.4f) return false;
        if (mKenardanYalniz) {
            float kenar = rtl() ? getWidth() - mDownX : mDownX;
            if (kenar > 24 * d) return false;
        }
        return true;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDownX = e.getX();
                mDownY = e.getY();
                mSurukle = false;
                mSurukleBekle = mSayfalar.size() >= 2 && !mCikariliyor;
                if (mHiz != null) mHiz.recycle();
                mHiz = VelocityTracker.obtain();
                mHiz.addMovement(e);
                return false;
            case MotionEvent.ACTION_MOVE:
                if (mHiz != null) mHiz.addMovement(e);
                if (mSurukleBekle && geriSuruklemeBaslar(e)) {
                    mSurukle = true;
                    mKonum.stop();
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
        if (!mSurukle) {
            // a drag that started on empty space of the page can still become the back gesture
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                onInterceptTouchEvent(e);
                return mSayfalar.size() >= 2;
            }
            if (e.getActionMasked() == MotionEvent.ACTION_MOVE && mSurukleBekle && geriSuruklemeBaslar(e)) {
                mSurukle = true;
                mKonum.stop();
                getParent().requestDisallowInterceptTouchEvent(true);
            } else {
                return mSurukleBekle;
            }
        }
        if (mHiz != null) mHiz.addMovement(e);
        float w = Math.max(1f, getWidth());
        float dx = (e.getX() - mDownX) * (rtl() ? -1f : 1f);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                mKonum.snapTo(Math.max(0f, Math.min(1f, (dx - mSlop) / w)));
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                float hiz = 0f;
                if (mHiz != null) {
                    mHiz.computeCurrentVelocity(1000);
                    hiz = mHiz.getXVelocity() * (rtl() ? -1f : 1f) / w;
                    mHiz.recycle();
                    mHiz = null;
                }
                mSurukle = false;
                mSurukleBekle = false;
                float k = mKonum.value();
                boolean git = e.getActionMasked() == MotionEvent.ACTION_UP && (hiz > 0.9f || (k > 0.33f && hiz > -0.5f));
                if (git) {
                    mCikariliyor = true;
                    mKonum.kick(Math.max(0f, hiz));
                    mKonum.animateTo(1f);
                } else {
                    mKonum.kick(Math.min(0f, hiz));
                    mKonum.animateTo(0f);
                }
                return true;
            }
            default:
                return true;
        }
    }
}
