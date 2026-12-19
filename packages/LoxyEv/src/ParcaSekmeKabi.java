/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ScrollView;

/**
 * The tab bar with its accessory (item 159.4, "Sekme çubuğu … mini oynatıcı aksesuarı"): the bottom of an app the
 * way iOS 26 lays it out — the floating glass tab bar, and above it an accessory capsule (the mini player, a running
 * timer, a download) that belongs to the whole app, not to one tab.
 *
 * <p>When the content scrolls down the bar shrinks to the current tab's circle ({@link ParcaSekmeCubugu#setKucultme})
 * and the accessory comes down into the freed row, between that circle and the search circle; scrolling back up
 * (or tapping the circle) brings the bar back and lifts the accessory to its own line again. The accessory follows
 * the bar's own minimise spring frame by frame, so the two move as one.
 *
 * <p>Usage: {@code new ParcaSekmeKabi(c).cubuk(sekmeCubugu).aksesuar(new ParcaOynatici(c).bicim(MINI))} at the
 * bottom of the screen, and {@link #kaydirmayaBagla} with the content's scroll view.
 */
public class ParcaSekmeKabi extends FrameLayout {

    private static final float AKSESUAR_DP = 52f;
    private static final float ARA_DP = 6f;

    private final float d;
    private final RectF mTam = new RectF();
    private final RectF mKucuk = new RectF();
    private final RectF mTmp = new RectF();
    private ParcaSekmeCubugu mCubuk;
    private View mAksesuar;

    public ParcaSekmeKabi(Context c) {
        this(c, null);
    }

    public ParcaSekmeKabi(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        setClipChildren(false);
        setClipToPadding(false);
    }

    // ------------------------------------------------------------------ API (chainable)

    public ParcaSekmeKabi cubuk(ParcaSekmeCubugu c) {
        if (mCubuk != null) {
            mCubuk.setKucultmeDinleyici(null);
            removeView(mCubuk);
        }
        mCubuk = c;
        if (c != null) {
            addView(c, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            c.setKucultmeDinleyici(this::aksesuarYerlestir);
        }
        requestLayout();
        return this;
    }

    public ParcaSekmeCubugu cubuk() {
        return mCubuk;
    }

    /** The accessory capsule (null removes it). */
    public ParcaSekmeKabi aksesuar(View v) {
        if (mAksesuar != null) removeView(mAksesuar);
        mAksesuar = v;
        if (v != null) addView(v, new LayoutParams(LayoutParams.MATCH_PARENT, Math.round(AKSESUAR_DP * d)));
        requestLayout();
        return this;
    }

    public View aksesuar() {
        return mAksesuar;
    }

    /** Minimises the bar while [s] scrolls down, brings it back when it scrolls up. */
    public ParcaSekmeKabi kaydirmayaBagla(ScrollView s) {
        if (mCubuk != null) mCubuk.kaydirmayaBagla(s);
        return this;
    }

    // ------------------------------------------------------------------ layout

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        int barH = 0;
        if (mCubuk != null) {
            mCubuk.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            barH = mCubuk.getMeasuredHeight();
        }
        int ekH = 0;
        if (mAksesuar != null && mAksesuar.getVisibility() != GONE) {
            int ah = Math.round(AKSESUAR_DP * d);
            mAksesuar.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(ah, MeasureSpec.EXACTLY));
            ekH = ah + Math.round(ARA_DP * d);
        }
        setMeasuredDimension(w, resolveSize(barH + ekH + getPaddingTop() + getPaddingBottom(), hSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = r - l;
        int h = b - t;
        if (mCubuk != null) {
            int bh = mCubuk.getMeasuredHeight();
            mCubuk.layout(0, h - getPaddingBottom() - bh, w, h - getPaddingBottom());
        }
        aksesuarYerlestir();
    }

    /**
     * Puts the accessory where the bar's minimise spring says: its own line above the bar at 0, in the bar's row
     * beside the tab circle at 1, and the straight line between (with its width following).
     */
    private void aksesuarYerlestir() {
        if (mAksesuar == null || mCubuk == null || mAksesuar.getVisibility() == GONE) return;
        float ah = AKSESUAR_DP * d;
        mCubuk.cubukAlani(mTmp);
        float ox = mCubuk.getLeft();
        float oy = mCubuk.getTop();
        // full: over the bar's capsule, the same width
        mTam.set(ox + mTmp.left, oy + mTmp.top - ARA_DP * d - ah, ox + mTmp.right, oy + mTmp.top - ARA_DP * d);
        // minimised: inside the bar's row
        mCubuk.kucukAksesuarAlani(mKucuk, ah * 0.9f);
        mKucuk.offset(ox, oy);
        float k = mCubuk.kucultme();
        int sol = Math.round(mTam.left + (mKucuk.left - mTam.left) * k);
        int ust = Math.round(mTam.top + (mKucuk.top - mTam.top) * k);
        int sag = Math.round(mTam.right + (mKucuk.right - mTam.right) * k);
        int alt = Math.round(mTam.bottom + (mKucuk.bottom - mTam.bottom) * k);
        if (sag - sol != mAksesuar.getMeasuredWidth() || alt - ust != mAksesuar.getMeasuredHeight()) {
            mAksesuar.measure(MeasureSpec.makeMeasureSpec(Math.max(0, sag - sol), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(Math.max(0, alt - ust), MeasureSpec.EXACTLY));
        }
        mAksesuar.layout(sol, ust, sag, alt);
        mAksesuar.invalidateOutline();
    }
}
