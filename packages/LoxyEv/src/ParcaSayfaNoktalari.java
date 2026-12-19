/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.util.AttributeSet;
import android.util.SparseArray;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

/**
 * Page dots (item 161.17), Loxy's own: the reference's dots in a glass capsule, with the parts the list asked for.
 *
 * <ul>
 *   <li><b>Glass capsule</b>: {@link #setLiquidGlass} puts THE glass behind the dots (the capsule is the outline);
 *       without glass a faint capsule appears only while the finger scrubs, as on the reference.</li>
 *   <li><b>Symbol dots</b>: any page can show a symbol instead of a dot ({@link #simge}), like the weather's
 *       location arrow on its first page.</li>
 *   <li><b>Shrinking at the edges</b>: with more pages than fit ({@link #MAKS}), a window of dots follows the current
 *       page on a spring; the two dots at each open edge are smaller (half and three quarters), so the row says
 *       "there is more this way".</li>
 *   <li><b>The current page</b> is a short capsule that stretches toward the next page while the pages slide and
 *       snaps back when they settle (the M3 / One UI "worm"), fed by {@link #konum} every frame of the pager.</li>
 *   <li><b>Touch</b>: a tap on either side of the current dot goes one page that way; a drag along the row scrubs
 *       through the pages with a tick at each one (the capsule swells while scrubbing).</li>
 *   <li><b>Accessibility</b>: "Sayfa 2 / 5", scroll forward / backward actions.</li>
 * </ul>
 */
public class ParcaSayfaNoktalari extends View implements CamliParca {

    /** Called when the user chooses a page (tap, scrub, accessibility action). */
    public interface Dinleyici {
        void sayfaSecildi(int sayfa);
    }

    /** At most this many dots are shown; more pages slide a window. */
    public static final int MAKS = 9;

    private final float d;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mR = new RectF();
    private final RectF mKapsul = new RectF();
    private final SparseArray<ParcaSembol> mSimgeler = new SparseArray<>();
    private final LoxySpringValue mPencere;
    private final LoxySpringValue mSecim;
    private final LoxySpringValue mTutma;
    private int mSayi = 1;
    private float mKonum;
    private int mSecili;
    private Boolean mKoyuZorla;
    private Dinleyici mDinleyici;
    private boolean mTarama;
    private float mIlkX;
    private boolean mSurukledi;

    public ParcaSayfaNoktalari(Context c) {
        this(c, null);
    }

    public ParcaSayfaNoktalari(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        mPencere = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SMOOTH), (v, h, s) -> invalidate());
        mSecim = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SNAPPY), (v, h, s) -> invalidate());
        mTutma = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.BASMA), (v, h, s) -> {
            invalidate();
            invalidateOutline();
        });
        setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                kapsul(mKapsul);
                o.setRoundRect(Math.round(mKapsul.left), Math.round(mKapsul.top), Math.round(mKapsul.right),
                        Math.round(mKapsul.bottom), mKapsul.height() / 2f);
            }
        });
        setFocusable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    // ------------------------------------------------------------------ API (chainable)

    public ParcaSayfaNoktalari sayfaSayisi(int n) {
        mSayi = Math.max(1, n);
        mSecili = Math.min(mSecili, mSayi - 1);
        mKonum = Math.min(mKonum, mSayi - 1);
        mPencere.snapTo(pencereBasi(mKonum));
        mSecim.snapTo(mKonum);
        requestLayout();
        invalidate();
        return this;
    }

    public int sayfaSayisi() {
        return mSayi;
    }

    /** The pager's position every frame (2.4 = between pages 2 and 3): the current capsule follows it exactly. */
    public ParcaSayfaNoktalari konum(float k) {
        mKonum = Math.max(0f, Math.min(mSayi - 1, k));
        mSecim.snapTo(mKonum);
        int en = Math.round(mKonum);
        if (en != mSecili) {
            mSecili = en;
            durumuDuyur();
        }
        mPencere.animateTo(pencereBasi(mKonum));
        invalidate();
        return this;
    }

    /** Jumps (or springs, [yayla]) to page [i] without a pager driving it. */
    public ParcaSayfaNoktalari secili(int i, boolean yayla) {
        mSecili = Math.max(0, Math.min(mSayi - 1, i));
        mKonum = mSecili;
        if (yayla) mSecim.animateTo(mSecili);
        else mSecim.snapTo(mSecili);
        if (yayla) mPencere.animateTo(pencereBasi(mSecili));
        else mPencere.snapTo(pencereBasi(mSecili));
        durumuDuyur();
        invalidate();
        return this;
    }

    public int secili() {
        return mSecili;
    }

    /** Page [sayfa] shows symbol [sembol] (a {@link ParcaSembol} id) instead of a dot; -1 = a dot again. */
    public ParcaSayfaNoktalari simge(int sayfa, int sembol) {
        if (sembol < 0) mSimgeler.remove(sayfa);
        else mSimgeler.put(sayfa, ParcaSembol.of(sembol, ParcaSembol.Agirlik.KALIN));
        invalidate();
        return this;
    }

    public ParcaSayfaNoktalari dinleyici(Dinleyici l) {
        mDinleyici = l;
        return this;
    }

    public ParcaSayfaNoktalari koyu(Boolean k) {
        mKoyuZorla = k;
        invalidate();
        return this;
    }

    // ------------------------------------------------------------------ geometry

    private float nokta() {
        return 7.5f * d;
    }

    private float aralik() {
        return 9f * d;
    }

    private int gorunur() {
        return Math.min(mSayi, MAKS);
    }

    /** The first page of the visible window for position [k] (fractional while it slides). */
    private float pencereBasi(float k) {
        int g = gorunur();
        if (mSayi <= g) return 0f;
        // keep the current page in the middle of the window, clamped at both ends
        return Math.max(0f, Math.min(mSayi - g, k - (g - 1) / 2f));
    }

    private float satirEni() {
        int g = gorunur();
        return g * nokta() + (g - 1) * aralik();
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = Math.round(satirEni() + 2 * 14 * d + 8 * d);
        int h = Math.round(30 * d + 8 * d);
        setMeasuredDimension(resolveSize(w, wSpec), resolveSize(h, hSpec));
    }

    /** The capsule around the dots (swollen while scrubbing). */
    private void kapsul(RectF out) {
        float t = 1f + 0.12f * Math.max(0f, Math.min(1.2f, mTutma.value()));
        float w = (satirEni() + 2 * 12 * d) * t;
        float h = 26 * d * t;
        out.set(getWidth() / 2f - w / 2f, getHeight() / 2f - h / 2f, getWidth() / 2f + w / 2f,
                getHeight() / 2f + h / 2f);
    }

    /** Centre x of page [i] in the row, given the window's start [bas]. */
    private float x(float i, float bas) {
        float sol = getWidth() / 2f - satirEni() / 2f + nokta() / 2f;
        return sol + (i - bas) * (nokta() + aralik());
    }

    /** How big page [i]'s dot is at the window's edges (1 inside; smaller at an open edge). */
    private float olcek(int i, float bas) {
        int g = gorunur();
        if (mSayi <= g) return 1f;
        float yer = i - bas; // 0 .. g-1 inside the window
        float sol = bas > 0.01f ? kenar(yer) : 1f;
        float sag = bas < mSayi - g - 0.01f ? kenar(g - 1 - yer) : 1f;
        return Math.max(0f, Math.min(sol, sag));
    }

    /** 0 → 0.5, 1 → 0.75, ≥2 → 1 (and below 0 it fades to nothing). */
    private static float kenar(float uzaklik) {
        if (uzaklik <= -1f) return 0f;
        if (uzaklik < 0f) return 0.5f * (1f + uzaklik);
        if (uzaklik < 1f) return 0.5f + 0.25f * uzaklik;
        if (uzaklik < 2f) return 0.75f + 0.25f * (uzaklik - 1f);
        return 1f;
    }

    // ------------------------------------------------------------------ drawing

    private boolean koyu() {
        if (mKoyuZorla != null) return mKoyuZorla;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    @Override
    protected void onDraw(Canvas c) {
        boolean koyu = koyu();
        boolean cam = ParcaCam.camli(this);
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        float tut = Math.max(0f, Math.min(1f, mTutma.value()));
        if (!cam && tut > 0.01f) {
            // without glass: a faint capsule appears under the scrubbing finger
            kapsul(mR);
            mBoya.setColor(koyu ? 0x33FFFFFF : 0x1F000000);
            mBoya.setAlpha(Math.round(mBoya.getAlpha() * tut));
            LoxySquircle.draw(c, mR, mR.height() / 2f, mBoya);
        }
        int acik = cam || koyu ? 0xFFFFFFFF : ramp.labelPrimary;
        int sonuk = cam || koyu ? 0x59FFFFFF : (ramp.labelPrimary & 0x00FFFFFF) | 0x47000000;
        float bas = mPencere.value();
        float cy = getHeight() / 2f;
        float n = nokta();
        float buyut = 1f + 0.12f * tut;
        int ilk = Math.max(0, (int) Math.floor(bas) - 1);
        int son = Math.min(mSayi - 1, (int) Math.ceil(bas) + gorunur());
        for (int i = ilk; i <= son; i++) {
            float o = olcek(i, bas);
            if (o <= 0.01f) continue;
            float cx = getWidth() / 2f + (x(i, bas) - getWidth() / 2f) * buyut;
            ParcaSembol s = mSimgeler.get(i);
            if (s != null) {
                int g = Math.round(n * 1.45f * o * buyut);
                s.setBounds(Math.round(cx - g / 2f), Math.round(cy - g / 2f), Math.round(cx + g / 2f),
                        Math.round(cy + g / 2f));
                s.setTint(Math.abs(i - mSecim.value()) < 0.5f ? acik : sonuk);
                s.draw(c);
                continue;
            }
            float r = n / 2f * o * buyut;
            mR.set(cx - r, cy - r, cx + r, cy + r);
            mBoya.setColor(sonuk);
            LoxySquircle.draw(c, mR, r, mBoya);
        }
        // the current page: a capsule stretching toward where the pages are going
        float k = mSecim.value();
        int a = (int) Math.floor(k);
        int b = Math.min(mSayi - 1, a + 1);
        float f = k - a;
        if (mSimgeler.get(Math.round(k)) == null) {
            float xa = getWidth() / 2f + (x(a, bas) - getWidth() / 2f) * buyut;
            float xb = getWidth() / 2f + (x(b, bas) - getWidth() / 2f) * buyut;
            // the leading edge runs ahead in the first half, the trailing edge catches up in the second
            float on = xa + (xb - xa) * Math.min(1f, f * 2f);
            float arka = xa + (xb - xa) * Math.max(0f, f * 2f - 1f);
            float o = Math.max(olcek(a, bas), olcek(b, bas) * f);
            float r = n / 2f * o * buyut;
            float uzun = n * 0.9f * buyut; // the resting capsule is a little longer than a dot
            mR.set(Math.min(arka, on) - r - uzun / 2f, cy - r, Math.max(arka, on) + r + uzun / 2f, cy + r);
            mBoya.setColor(acik);
            LoxySquircle.draw(c, mR, r, mBoya);
        }
    }

    // ------------------------------------------------------------------ touch

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled() || mSayi < 2) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mIlkX = e.getX();
                mSurukledi = false;
                mTarama = false;
                getParent().requestDisallowInterceptTouchEvent(true);
                postDelayed(mTaramaBasla, 300);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!mSurukledi && Math.abs(e.getX() - mIlkX) > 8 * d) {
                    mSurukledi = true;
                    taramaBasla();
                }
                if (mTarama) {
                    float bas = mPencere.value();
                    float adim = nokta() + aralik();
                    float sol = getWidth() / 2f - satirEni() / 2f + nokta() / 2f;
                    int i = Math.round(bas + (e.getX() - sol) / adim);
                    sec(Math.max(0, Math.min(mSayi - 1, i)));
                }
                return true;
            case MotionEvent.ACTION_UP:
                removeCallbacks(mTaramaBasla);
                if (!mTarama) {
                    // a tap: one page toward the side that was touched
                    float cx = x(mSecili, mPencere.value());
                    sec(e.getX() < cx ? mSecili - 1 : mSecili + 1);
                }
                taramaBitti();
                return true;
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(mTaramaBasla);
                taramaBitti();
                return true;
            default:
                return true;
        }
    }

    private final Runnable mTaramaBasla = this::taramaBasla;

    private void taramaBasla() {
        if (mTarama) return;
        mTarama = true;
        mTutma.animateTo(1f);
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
    }

    private void taramaBitti() {
        mTarama = false;
        mTutma.animateTo(0f);
    }

    private void sec(int i) {
        i = Math.max(0, Math.min(mSayi - 1, i));
        if (i == mSecili) return;
        secili(i, true);
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        if (mDinleyici != null) mDinleyici.sayfaSecildi(i);
    }

    // ------------------------------------------------------------------ accessibility

    private void durumuDuyur() {
        setStateDescription("Sayfa " + (mSecili + 1) + " / " + mSayi);
    }

    @Override
    public CharSequence getAccessibilityClassName() {
        return android.widget.SeekBar.class.getName();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (getContentDescription() == null) info.setContentDescription("Sayfa göstergesi");
        info.setStateDescription("Sayfa " + (mSecili + 1) + " / " + mSayi);
        info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT, 0,
                mSayi - 1, mSecili));
        if (mSecili > 0) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        if (mSecili < mSayi - 1) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle args) {
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD && mSecili < mSayi - 1) {
            sec(mSecili + 1);
            return true;
        }
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD && mSecili > 0) {
            sec(mSecili - 1);
            return true;
        }
        return super.performAccessibilityAction(action, args);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(mTaramaBasla);
        mTutma.stop();
        mTutma.snapTo(0f);
        super.onDetachedFromWindow();
    }

    /** The real glass: a glass part is drawn in its stage's glass layer, not with the content. */
    @Override
    public void draw(android.graphics.Canvas c) {
        if (ParcaCamSahnesi.atla(this, c)) return;
        super.draw(c);
    }
}
