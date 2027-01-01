/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Bundle;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;

import java.text.NumberFormat;
import java.util.Locale;

/**
 * Rating (item 161.4, "Puanlama"): five stars, whole or half, by tapping or sliding along them.
 *
 * <p>The stars are drawn as rounded five-point paths (no square anywhere), empty ones as the theme's fill colour,
 * filled ones in the yellow of the system palette; a half star is filled to its middle. Each star has its own
 * spring: when the value rises the newly filled ones pop (grow past their size and settle) one after another; a
 * tick of haptics at every half (or whole) step while sliding. Read-only mode for showing an average ("4,5").
 */
public class ParcaPuan extends View {

    public interface Dinleyici {
        void degisti(ParcaPuan p, float puan, boolean kullanici);
    }

    private final float d;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mYildiz = new Path();
    private final LoxySpringValue[] mPop = new LoxySpringValue[5];
    private float mPuan;
    private boolean mYarim = true;
    private boolean mSaltOkunur;
    private float mBoy = 30f;
    private Boolean mKoyuZorla;
    private Integer mRenk;
    private Dinleyici mDinleyici;
    private final NumberFormat mSayi = NumberFormat.getInstance(new Locale("tr", "TR"));

    public ParcaPuan(Context c) {
        this(c, null);
    }

    public ParcaPuan(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        mSayi.setMaximumFractionDigits(1);
        for (int i = 0; i < 5; i++) {
            mPop[i] = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.SISME), (v, h, s) -> invalidate());
        }
        setFocusable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    // ------------------------------------------------------------------ API (chainable)

    public ParcaPuan puan(float p) {
        mPuan = adimla(p);
        setStateDescription(yaz());
        invalidate();
        return this;
    }

    public float puan() {
        return mPuan;
    }

    /** Half stars allowed (default true). */
    public ParcaPuan yarim(boolean y) {
        mYarim = y;
        return this;
    }

    public ParcaPuan saltOkunur(boolean s) {
        mSaltOkunur = s;
        setFocusable(!s);
        return this;
    }

    /** The star size in dp (default 30). */
    public ParcaPuan boy(float dp) {
        mBoy = dp;
        requestLayout();
        return this;
    }

    public ParcaPuan renk(int r) {
        mRenk = r;
        invalidate();
        return this;
    }

    public ParcaPuan koyu(Boolean k) {
        mKoyuZorla = k;
        invalidate();
        return this;
    }

    public ParcaPuan dinleyici(Dinleyici l) {
        mDinleyici = l;
        return this;
    }

    private float adimla(float p) {
        p = Math.max(0f, Math.min(5f, p));
        return mYarim ? Math.round(p * 2f) / 2f : Math.round(p);
    }

    private String yaz() {
        return mSayi.format(mPuan) + " / 5 yıldız";
    }

    // ------------------------------------------------------------------ geometry

    private float bosluk() {
        return mBoy * 0.22f * d;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        float s = mBoy * d;
        int w = Math.round(5 * s + 4 * bosluk() + 8 * d);
        int h = Math.round(s * 1.3f + 8 * d);
        setMeasuredDimension(resolveSize(w, wSpec), resolveSize(h, hSpec));
    }

    private float x0() {
        float s = mBoy * d;
        return (getWidth() - (5 * s + 4 * bosluk())) / 2f;
    }

    /** The value under x (0..5), rounded up to the half or whole star the finger is in. */
    private float degerAt(float x) {
        float s = mBoy * d;
        float adim = s + bosluk();
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        float rel = x - x0();
        if (rtl) rel = 5 * s + 4 * bosluk() - rel;
        int i = (int) Math.floor(rel / adim);
        if (i < 0) return 0f;
        if (i > 4) return 5f;
        float ic = (rel - i * adim) / s;
        if (mYarim && ic < 0.5f) return i + 0.5f;
        return i + 1f;
    }

    /** A rounded five-point star in a box of side [s] centred on (cx, cy). */
    private void yildiz(Path p, float cx, float cy, float s) {
        p.rewind();
        float ro = s * 0.5f;
        float ri = ro * 0.47f;
        float[] xs = new float[10];
        float[] ys = new float[10];
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + i * Math.PI / 5;
            float r = i % 2 == 0 ? ro : ri;
            xs[i] = cx + (float) Math.cos(a) * r;
            ys[i] = cy + 0.06f * s + (float) Math.sin(a) * r;
        }
        // soft corners: each point is cut by a quadratic through it
        float t = 0.16f;
        for (int i = 0; i < 10; i++) {
            int on = (i + 9) % 10;
            int son = (i + 1) % 10;
            float ax = xs[i] + (xs[on] - xs[i]) * t;
            float ay = ys[i] + (ys[on] - ys[i]) * t;
            float bx = xs[i] + (xs[son] - xs[i]) * t;
            float by = ys[i] + (ys[son] - ys[i]) * t;
            if (i == 0) p.moveTo(ax, ay);
            else p.lineTo(ax, ay);
            p.quadTo(xs[i], ys[i], bx, by);
        }
        p.close();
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
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        int sari = mRenk != null ? mRenk : LoxyColors.pick(LoxyColors.YELLOW, koyu);
        int bos = ramp.fill | 0xFF000000 & ramp.fill;
        float s = mBoy * d;
        float cy = getHeight() / 2f;
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        for (int i = 0; i < 5; i++) {
            int sira = rtl ? 4 - i : i;
            float cx = x0() + sira * (s + bosluk()) + s / 2f;
            float pop = Math.max(-0.2f, Math.min(1.2f, mPop[i].value()));
            float k = 1f + 0.3f * pop;
            float ks = s * Math.max(0.6f, k);
            yildiz(mYildiz, cx, cy, ks);
            float dolu = Math.max(0f, Math.min(1f, mPuan - i));
            mBoya.setColor(bos);
            c.drawPath(mYildiz, mBoya);
            if (dolu > 0f) {
                c.save();
                if (dolu < 1f) {
                    if (rtl) c.clipRect(cx, 0, cx + ks, getHeight());
                    else c.clipRect(cx - ks, 0, cx, getHeight());
                }
                mBoya.setColor(sari);
                c.drawPath(mYildiz, mBoya);
                c.restore();
            }
        }
    }

    // ------------------------------------------------------------------ touch

    private void ayarla(float yeni, boolean kullanici) {
        yeni = adimla(yeni);
        if (yeni == mPuan) return;
        float eski = mPuan;
        mPuan = yeni;
        // the stars that just filled pop, one after another
        for (int i = 0; i < 5; i++) {
            boolean simdi = mPuan > i;
            boolean once = eski > i;
            if (simdi && (!once || (mPuan - i < 1f) != (eski - i < 1f))) {
                mPop[i].snapTo(0f);
                mPop[i].kick(18f + 3f * (i - (int) Math.floor(eski)));
                mPop[i].animateTo(0f);
            }
        }
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        setStateDescription(yaz());
        if (mDinleyici != null) mDinleyici.degisti(this, mPuan, kullanici);
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (mSaltOkunur || !isEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                ayarla(degerAt(e.getX()), true);
                return true;
            case MotionEvent.ACTION_MOVE:
                ayarla(degerAt(e.getX()), true);
                return true;
            default:
                return true;
        }
    }

    // ------------------------------------------------------------------ accessibility

    @Override
    public CharSequence getAccessibilityClassName() {
        return android.widget.RatingBar.class.getName();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setStateDescription(yaz());
        info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_FLOAT,
                0f, 5f, mPuan));
        if (!mSaltOkunur) {
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS);
        }
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle args) {
        if (!mSaltOkunur) {
            float adim = mYarim ? 0.5f : 1f;
            if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) {
                ayarla(mPuan + adim, true);
                return true;
            }
            if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
                ayarla(mPuan - adim, true);
                return true;
            }
            if (action == android.R.id.accessibilityActionSetProgress && args != null) {
                ayarla(args.getFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, mPuan), true);
                return true;
            }
        }
        return super.performAccessibilityAction(action, args);
    }
}
