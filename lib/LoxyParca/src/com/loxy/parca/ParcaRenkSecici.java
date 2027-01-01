/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxyHaptics;
import com.loxy.common.LoxySpringValue;

/**
 * Colour choice (accent colour, folder colour...; user, 9 Dec: "seçim elemanları"): a row of system colours. The
 * chosen one gets a ring of its own colour that springs out from the dot while the dot shrinks a little into it;
 * the one that was chosen gives its ring back. The pressed dot sinks under the finger.
 */
public class ParcaRenkSecici extends View {

    public interface Dinleyici {
        void secildi(ParcaRenkSecici r, int indeks);
    }

    /** The accent colours the system offers, in Apple's order. */
    public static final int[][] VURGULAR = {LoxyColors.BLUE, LoxyColors.PURPLE, LoxyColors.PINK, LoxyColors.RED,
            LoxyColors.ORANGE, LoxyColors.YELLOW, LoxyColors.GREEN, LoxyColors.GRAY};

    private final float mDensity;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int[][] mRenkler = VURGULAR;
    private LoxySpringValue[] mHalka;
    private LoxySpringValue[] mBas;
    private int mSecili;
    private int mBasilan = -1;
    private Boolean mKoyuZorla;
    private Dinleyici mDinleyici;

    public ParcaRenkSecici(Context context) {
        super(context);
        mDensity = getResources().getDisplayMetrics().density;
        mBoya.setStrokeCap(Paint.Cap.ROUND);
        kur();
        setClickable(true);
        setFocusable(true);
    }

    private void kur() {
        mHalka = new LoxySpringValue[mRenkler.length];
        mBas = new LoxySpringValue[mRenkler.length];
        for (int i = 0; i < mRenkler.length; i++) {
            mHalka[i] = new LoxySpringValue(i == mSecili ? 1f : 0f, ParcaYay.uygun(getContext(), ParcaYay.ONAY),
                    (v, h, d) -> invalidate());
            mBas[i] = new LoxySpringValue(0f, ParcaYay.BASMA, (v, h, d) -> invalidate());
        }
    }

    public ParcaRenkSecici renkler(int[][] r) {
        mRenkler = r;
        mSecili = Math.min(mSecili, r.length - 1);
        kur();
        invalidate();
        return this;
    }

    public ParcaRenkSecici secili(int i) {
        mSecili = i;
        for (int k = 0; k < mHalka.length; k++) mHalka[k].snapTo(k == i ? 1f : 0f);
        return this;
    }

    public int secili() {
        return mSecili;
    }

    public ParcaRenkSecici koyu(Boolean k) {
        mKoyuZorla = k;
        invalidate();
        return this;
    }

    public ParcaRenkSecici dinleyici(Dinleyici d) {
        mDinleyici = d;
        return this;
    }

    private boolean koyu() {
        if (mKoyuZorla != null) return mKoyuZorla;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        setMeasuredDimension(MeasureSpec.getSize(wSpec), resolveSize(Math.round(58 * mDensity), hSpec));
    }

    private float adim() {
        return (getWidth() - 32 * mDensity) / mRenkler.length;
    }

    @Override
    protected void onDraw(Canvas c) {
        boolean koyu = koyu();
        float cy = getHeight() / 2f;
        float r = 13f * mDensity;
        float a = adim();
        for (int i = 0; i < mRenkler.length; i++) {
            float cx = 16 * mDensity + a * (i + 0.5f);
            int renk = LoxyColors.pick(mRenkler[i], koyu);
            float h = Math.max(0f, mHalka[i].value());
            float b = Math.max(0f, Math.min(1f, mBas[i].value()));
            float ic = r * (1f - 0.24f * Math.min(1f, h)) * (1f - 0.08f * b);
            mBoya.setStyle(Paint.Style.FILL);
            mBoya.setColor(renk);
            c.drawCircle(cx, cy, ic, mBoya);
            if (h > 0.01f) {
                mBoya.setStyle(Paint.Style.STROKE);
                mBoya.setStrokeWidth(2.4f * mDensity * Math.min(1f, h));
                mBoya.setAlpha(Math.round(255 * Math.min(1f, h)));
                c.drawCircle(cx, cy, r + 2f * mDensity * h, mBoya);
            }
        }
        mBoya.setStyle(Paint.Style.FILL);
        mBoya.setAlpha(255);
    }

    private int indeksAt(float x) {
        int i = (int) Math.floor((x - 16 * mDensity) / adim());
        return Math.max(0, Math.min(mRenkler.length - 1, i));
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mBasilan = indeksAt(e.getX());
                mBas[mBasilan].animateTo(1f);
                return true;
            case MotionEvent.ACTION_UP: {
                int i = indeksAt(e.getX());
                if (mBasilan >= 0) mBas[mBasilan].animateTo(0f);
                if (i == mBasilan && i != mSecili) {
                    mHalka[mSecili].animateTo(0f);
                    mSecili = i;
                    mHalka[i].animateTo(1f);
                    LoxyHaptics.tick(this);
                    if (mDinleyici != null) mDinleyici.secildi(this, i);
                    sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_SELECTED);
                }
                mBasilan = -1;
                performClick();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                if (mBasilan >= 0) mBas[mBasilan].animateTo(0f);
                mBasilan = -1;
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.RadioGroup");
    }
}
