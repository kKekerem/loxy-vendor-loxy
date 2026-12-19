/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.util.AttributeSet;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.ScrollView;

import com.loxy.common.LoxySpringValue;

/**
 * The bottom toolbar (item 161.14), from the reference: floating over the page, a glass capsule group of symbols
 * at the start (three or so: filter, share, folder…) and one round primary action at the end (new, compose), in
 * the accent; text and symbols never share a group.
 *
 * <p>It sits above the navigation bar's inset. Bound to a scrolling page ({@link #bagla}) it steps down out of the
 * way while the page scrolls down and comes back as soon as it scrolls up (the reference's iOS 26 behaviour), on a
 * spring; at the very end of the page it always shows.
 */
public class ParcaAracCubugu extends ViewGroup {

    private final float d;
    private final LoxySpringValue mGizli;
    private ParcaDugmeGrubu mGrup;
    private ParcaDugme mAna;
    private Boolean mKoyuZorla;
    private int mAltInset;
    private boolean mSabit;
    private int mSonY;

    public ParcaAracCubugu(Context c) {
        this(c, null);
    }

    public ParcaAracCubugu(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        setClipChildren(false);
        mGizli = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SMOOTH), (v, h, s) -> {
            setTranslationY(v * (getHeight() + 8 * d));
            setAlpha(1f - 0.4f * Math.max(0f, Math.min(1f, v)));
        });
    }

    /** The capsule group (symbols with spoken names). */
    public ParcaAracCubugu grup(int[] semboller, String[] adlar, ParcaDugmeGrubu.Dinleyici l) {
        if (mGrup != null) removeView(mGrup);
        mGrup = new ParcaDugmeGrubu(getContext());
        mGrup.setSemboller(semboller, adlar);
        mGrup.setKoyu(mKoyuZorla);
        mGrup.setDinleyici(l);
        mGrup.setLiquidGlass(true);
        addView(mGrup);
        return this;
    }

    /** The round primary action at the end, in the accent. */
    public ParcaAracCubugu anaEylem(int sembol, String ad, Runnable r) {
        if (mAna != null) removeView(mAna);
        mAna = new ParcaDugme(getContext()).tur(ParcaDugme.Tur.DAIRE_BIRINCIL).boy(ParcaDugme.Boy.BUYUK)
                .sembol(sembol).aciklama(ad).koyu(mKoyuZorla);
        mAna.setLiquidGlass(true);
        mAna.setOnClickListener(v -> {
            if (r != null) r.run();
        });
        addView(mAna);
        return this;
    }

    public ParcaAracCubugu koyu(Boolean k) {
        mKoyuZorla = k;
        if (mGrup != null) mGrup.setKoyu(k);
        if (mAna != null) mAna.koyu(k);
        return this;
    }

    /** Steps away while [s] scrolls down, comes back when it scrolls up or reaches its end. */
    public ParcaAracCubugu bagla(ScrollView s) {
        s.setOnScrollChangeListener((v, x, y, ox, oy) -> {
            int fark = y - mSonY;
            mSonY = y;
            boolean son = !s.canScrollVertically(1);
            if (son || fark < -4 * d) mGizli.animateTo(0f);
            else if (fark > 6 * d && y > 40 * d) mGizli.animateTo(1f);
        });
        return this;
    }

    /** A fixed bottom inset (inside a framed preview): window insets are ignored. */
    public ParcaAracCubugu sabitAlt(int px) {
        mSabit = true;
        mAltInset = px;
        requestLayout();
        return this;
    }

    public void goster() {
        mGizli.animateTo(0f);
    }

    public void gizle() {
        mGizli.animateTo(1f);
    }

    @Override
    public WindowInsets onApplyWindowInsets(WindowInsets i) {
        int alt = i.getInsets(WindowInsets.Type.navigationBars()).bottom;
        if (!mSabit && alt != mAltInset) {
            mAltInset = alt;
            requestLayout();
        }
        return super.onApplyWindowInsets(i);
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        int h = Math.round(70 * d) + mAltInset;
        for (int i = 0; i < getChildCount(); i++) {
            getChildAt(i).measure(MeasureSpec.makeMeasureSpec(Math.round(w * 0.7f), MeasureSpec.AT_MOST),
                    MeasureSpec.makeMeasureSpec(Math.round(66 * d), MeasureSpec.AT_MOST));
        }
        setMeasuredDimension(w, resolveSize(h, hSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = r - l;
        int h = b - t;
        float cy = h - mAltInset - 35 * d;
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        if (mGrup != null) {
            int gw = mGrup.getMeasuredWidth();
            int gh = mGrup.getMeasuredHeight();
            int x = rtl ? w - Math.round(16 * d) - gw : Math.round(16 * d);
            mGrup.layout(x, Math.round(cy - gh / 2f), x + gw, Math.round(cy + gh / 2f));
        }
        if (mAna != null) {
            int aw = mAna.getMeasuredWidth();
            int ah = mAna.getMeasuredHeight();
            int x = rtl ? Math.round(10 * d) : w - Math.round(10 * d) - aw;
            mAna.layout(x, Math.round(cy - ah / 2f), x + aw, Math.round(cy + ah / 2f));
        }
    }

    @Override
    public CharSequence getAccessibilityClassName() {
        return android.widget.Toolbar.class.getName();
    }

    @Override
    protected void onDetachedFromWindow() {
        mGizli.stop();
        super.onDetachedFromWindow();
    }
}
