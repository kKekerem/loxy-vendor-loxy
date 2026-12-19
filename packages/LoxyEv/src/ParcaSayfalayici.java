/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.os.Bundle;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;

import com.loxy.common.LoxySpringValue;

/**
 * Pager (item 159.4, "Sayfa (pager) görünümü, adım göstergesi (kurulum)"): full-width pages side by side, swiped
 * one at a time — set-up steps, onboarding, a weather city per page.
 *
 * <p>The pages follow the finger; past the first and the last page they give way less and less (a rubber band). Let
 * go and the pager springs to the page the flick points at (a fast flick moves one page even when the finger moved
 * little), with the finger's speed carried into the spring. While moving, the position goes out every frame —
 * {@link #noktalarBagla} wires the page dots, {@link #adimlarBagla} a segmented step bar. A page may scale and
 * fade a little as it leaves ({@link #derinlik}). Right-to-left layouts run the other way.
 */
public class ParcaSayfalayici extends ViewGroup {

    public interface Dinleyici {
        /** Every frame: [konum] 2.4 = between pages 2 and 3. */
        default void konum(ParcaSayfalayici p, float konum) {
        }

        /** Settled on page [i]. */
        default void secildi(ParcaSayfalayici p, int i) {
        }
    }

    private final float d;
    private final int mSlop;
    private final LoxySpringValue mKonum;
    private VelocityTracker mHiz;
    private float mDownX;
    private float mDownY;
    private float mKonum0;
    private boolean mSurukle;
    private int mSecili;
    private int mBildirilen = -1;
    private boolean mDerinlik;
    private float mBosluk;
    private Dinleyici mDinleyici;
    private ParcaSayfaNoktalari mNoktalar;
    private ParcaSegmentliIlerleme mAdimlar;

    public ParcaSayfalayici(Context c) {
        this(c, null);
    }

    public ParcaSayfalayici(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        mSlop = ViewConfiguration.get(c).getScaledPagingTouchSlop();
        mKonum = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.SAYFA), (v, h, s) -> {
            yerlestir();
            if (s && !mSurukle) yerlesti();
        });
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setClipChildren(true);
    }

    // ------------------------------------------------------------------ API (chainable)

    /** Adds a page. */
    public ParcaSayfalayici sayfa(View v) {
        addView(v, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        if (mNoktalar != null) mNoktalar.sayfaSayisi(getChildCount());
        if (mAdimlar != null) mAdimlar.sayi(getChildCount());
        return this;
    }

    /** Goes to page [i] ([yayla]: on the spring). */
    public ParcaSayfalayici git(int i, boolean yayla) {
        int n = Math.max(1, getChildCount());
        mSecili = Math.max(0, Math.min(n - 1, i));
        if (yayla) mKonum.animateTo(mSecili);
        else mKonum.snapTo(mSecili);
        return this;
    }

    public int secili() {
        return mSecili;
    }

    public ParcaSayfalayici ileri() {
        return git(mSecili + 1, true);
    }

    public ParcaSayfalayici geri() {
        return git(mSecili - 1, true);
    }

    /** Leaving pages shrink to 92 % and fade a little (onboarding style). */
    public ParcaSayfalayici derinlik(boolean d2) {
        mDerinlik = d2;
        yerlestir();
        return this;
    }

    /** A gap between pages in dp while they slide. */
    public ParcaSayfalayici bosluk(float dp) {
        mBosluk = dp * d;
        yerlestir();
        return this;
    }

    public ParcaSayfalayici dinleyici(Dinleyici l) {
        mDinleyici = l;
        return this;
    }

    /** The dots follow every frame and choosing a dot turns the page. */
    public ParcaSayfalayici noktalarBagla(ParcaSayfaNoktalari n) {
        mNoktalar = n;
        n.sayfaSayisi(getChildCount());
        n.dinleyici(i -> git(i, true));
        n.konum(mKonum.value());
        return this;
    }

    /** A segmented bar shows the step (set-up). */
    public ParcaSayfalayici adimlarBagla(ParcaSegmentliIlerleme a) {
        mAdimlar = a;
        a.sayi(getChildCount());
        a.adim(mSecili, 0f);
        return this;
    }

    // ------------------------------------------------------------------ layout

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        int h = MeasureSpec.getSize(hSpec);
        int enYuksek = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View c = getChildAt(i);
            c.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                    MeasureSpec.getMode(hSpec) == MeasureSpec.EXACTLY
                            ? MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)
                            : MeasureSpec.makeMeasureSpec(h, MeasureSpec.getMode(hSpec)));
            enYuksek = Math.max(enYuksek, c.getMeasuredHeight());
        }
        setMeasuredDimension(w, MeasureSpec.getMode(hSpec) == MeasureSpec.EXACTLY ? h : enYuksek);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = r - l;
        int h = b - t;
        for (int i = 0; i < getChildCount(); i++) getChildAt(i).layout(0, 0, w, h);
        yerlestir();
    }

    private boolean rtl() {
        return getLayoutDirection() == LAYOUT_DIRECTION_RTL;
    }

    /** Places every page by the position; those far away are not drawn. */
    private void yerlestir() {
        float k = mKonum.value();
        float w = getWidth() + mBosluk;
        float yon = rtl() ? -1f : 1f;
        for (int i = 0; i < getChildCount(); i++) {
            View c = getChildAt(i);
            float fark = i - k;
            c.setTranslationX(yon * fark * w);
            c.setVisibility(Math.abs(fark) < 1.02f ? VISIBLE : INVISIBLE);
            if (mDerinlik) {
                float u = Math.min(1f, Math.abs(fark));
                float s = 1f - 0.08f * u;
                c.setScaleX(s);
                c.setScaleY(s);
                c.setAlpha(1f - 0.45f * u);
            }
        }
        if (mNoktalar != null) mNoktalar.konum(Math.max(0f, Math.min(getChildCount() - 1, k)));
        if (mAdimlar != null) {
            int i = Math.round(Math.max(0f, Math.min(getChildCount() - 1, k)));
            if (i != mAdimlar.adim()) mAdimlar.adim(i, 0f);
        }
        if (mDinleyici != null) mDinleyici.konum(this, k);
    }

    private void yerlesti() {
        if (mSecili != mBildirilen) {
            mBildirilen = mSecili;
            if (mDinleyici != null) mDinleyici.secildi(this, mSecili);
            View c = getChildAt(mSecili);
            if (c != null) c.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED);
            setStateDescription("Sayfa " + (mSecili + 1) + " / " + getChildCount());
        }
    }

    // ------------------------------------------------------------------ touch

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDownX = e.getX();
                mDownY = e.getY();
                mKonum0 = mKonum.value();
                mSurukle = false;
                if (mHiz != null) mHiz.recycle();
                mHiz = VelocityTracker.obtain();
                mHiz.addMovement(e);
                // catching a moving page stops it under the finger
                if (Math.abs(mKonum.value() - Math.round(mKonum.value())) > 0.02f) {
                    mKonum.stop();
                    mSurukle = true;
                    return true;
                }
                return false;
            case MotionEvent.ACTION_MOVE: {
                if (mHiz != null) mHiz.addMovement(e);
                float dx = Math.abs(e.getX() - mDownX);
                float dy = Math.abs(e.getY() - mDownY);
                if (dx > mSlop && dx > dy * 1.2f) {
                    mSurukle = true;
                    mDownX = e.getX();
                    mKonum0 = mKonum.value();
                    mKonum.stop();
                    getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                }
                return false;
            }
            default:
                return mSurukle;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (mHiz != null) mHiz.addMovement(e);
        int n = getChildCount();
        float w = Math.max(1f, getWidth() + mBosluk);
        float yon = rtl() ? -1f : 1f;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (mHiz == null) mHiz = VelocityTracker.obtain();
                mDownX = e.getX();
                mDownY = e.getY();
                mKonum0 = mKonum.value();
                return true;
            case MotionEvent.ACTION_MOVE: {
                if (!mSurukle) {
                    float dx = Math.abs(e.getX() - mDownX);
                    if (dx < mSlop) return true;
                    mSurukle = true;
                    mDownX = e.getX();
                    mKonum0 = mKonum.value();
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                float k = mKonum0 - yon * (e.getX() - mDownX) / w;
                // rubber band past the ends
                if (k < 0f) k = -lastik(-k);
                else if (k > n - 1) k = n - 1 + lastik(k - (n - 1));
                mKonum.snapTo(k);
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                float hiz = 0f;
                if (mHiz != null) {
                    mHiz.computeCurrentVelocity(1000);
                    hiz = -yon * mHiz.getXVelocity() / w;
                    mHiz.recycle();
                    mHiz = null;
                }
                mSurukle = false;
                float k = mKonum.value();
                int hedef;
                if (Math.abs(hiz) > 0.35f) hedef = hiz > 0 ? (int) Math.floor(k) + 1 : (int) Math.ceil(k) - 1;
                else hedef = Math.round(k);
                // never more than one page from where the drag began
                int bas = Math.round(mKonum0);
                hedef = Math.max(bas - 1, Math.min(bas + 1, hedef));
                hedef = Math.max(0, Math.min(n - 1, hedef));
                if (hedef != mSecili) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                mSecili = hedef;
                mKonum.kick(hiz);
                mKonum.animateTo(hedef);
                return true;
            }
            default:
                return true;
        }
    }

    /** How far a page goes past an end for [asim] pages of pull (less and less). */
    private static float lastik(float asim) {
        return 0.35f * (1f - 1f / (asim * 1.8f + 1f));
    }

    // ------------------------------------------------------------------ accessibility

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (mSecili < getChildCount() - 1) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        if (mSecili > 0) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        info.setScrollable(getChildCount() > 1);
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle args) {
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD && mSecili < getChildCount() - 1) {
            ileri();
            return true;
        }
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD && mSecili > 0) {
            geri();
            return true;
        }
        return super.performAccessibilityAction(action, args);
    }
}
