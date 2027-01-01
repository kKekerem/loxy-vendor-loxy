/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;

/**
 * The mark that says "a moment" (372): eight petals standing in a circle, the bright one stepping round twelve times a
 * second, the others fading behind it. The same drawing in the buttons that are busy ({@link ParcaDugme#yukleniyor}),
 * in the card that covers a waiting screen ({@link ParcaYuklemeKatmani}), in the Compose screens
 * (com.loxy.kit.material) and, as com.android.internal.loxy.LoxyWait, in every ProgressBar of the system.
 *
 * <p>It steps, it does not turn: twelve redraws a second instead of sixty, and nothing at all while it is not seen.
 */
public final class ParcaBekleme extends Drawable implements Animatable, Runnable {

    /** How long one petal stays the bright one. */
    public static final long ADIM_MS = 83;
    public static final int YAPRAK = 8;

    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int mRenk;
    private int mAlfa = 255;
    private int mAdim;
    private boolean mDonuyor;

    public ParcaBekleme(int renk) {
        mRenk = renk;
    }

    /** The mark itself, [r] to the tips of its petals, [adim] steps after the top. */
    public static void ciz(Canvas c, Paint p, float cx, float cy, float r, int renk, float alfa, int adim) {
        ciz(c, p, cx, cy, r, renk, alfa, adim, YAPRAK);
    }

    /** How large the mark is in a place [boy] wide: as wide as a small place; a large one gets a mark, not a wheel. */
    public static float yaricap(float boy, float d) {
        return Math.min(0.46f * boy, Math.max(0.25f * boy, 11 * d));
    }

    /** Only the first [kac] petals, all alike when [adim] is negative: how a pull at the top of a list grows into it. */
    static void ciz(Canvas c, Paint p, float cx, float cy, float r, int renk, float alfa, int adim, int kac) {
        Paint.Style once = p.getStyle();
        Paint.Cap uc = p.getStrokeCap();
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(r * 0.24f);
        float kendi = (renk >>> 24) * Math.max(0f, Math.min(1f, alfa));
        for (int i = 0; i < kac; i++) {
            int yas = adim < 0 ? 0 : Math.floorMod(adim - i, YAPRAK);
            p.setColor((renk & 0x00FFFFFF) | (Math.round(kendi * (1f - yas / (float) YAPRAK * 0.8f)) << 24));
            double aci = Math.PI * 2 * i / YAPRAK - Math.PI / 2;
            float x = (float) Math.cos(aci);
            float y = (float) Math.sin(aci);
            c.drawLine(cx + x * r * 0.46f, cy + y * r * 0.46f, cx + x * r * 0.88f, cy + y * r * 0.88f, p);
        }
        p.setStyle(once);
        p.setStrokeCap(uc);
    }

    @Override
    public void draw(Canvas c) {
        android.graphics.Rect b = getBounds();
        ciz(c, mBoya, b.exactCenterX(), b.exactCenterY(), Math.min(b.width(), b.height()) / 2f, mRenk, mAlfa / 255f, mAdim, YAPRAK);
    }

    // ------------------------------------------------------------------ its steps

    @Override
    public void start() {
        if (mDonuyor) return;
        mDonuyor = true;
        sonraki();
    }

    @Override
    public void stop() {
        mDonuyor = false;
        unscheduleSelf(this);
    }

    @Override
    public boolean isRunning() {
        return mDonuyor;
    }

    @Override
    public void run() {
        if (!mDonuyor || !isVisible()) return;
        mAdim = (mAdim + 1) % YAPRAK;
        invalidateSelf();
        sonraki();
    }

    private void sonraki() {
        unscheduleSelf(this);
        scheduleSelf(this, SystemClock.uptimeMillis() + ADIM_MS);
    }

    @Override
    public boolean setVisible(boolean gorunur, boolean bastan) {
        boolean degisti = super.setVisible(gorunur, bastan);
        if (!gorunur) unscheduleSelf(this);
        else if (mDonuyor && degisti) sonraki();
        return degisti;
    }

    // ------------------------------------------------------------------ as a drawable

    @Override
    public void setTint(int renk) {
        mRenk = renk;
        invalidateSelf();
    }

    @Override
    public void setAlpha(int a) {
        mAlfa = a;
        invalidateSelf();
    }

    @Override
    public int getAlpha() {
        return mAlfa;
    }

    @Override
    public void setColorFilter(ColorFilter f) {
        mBoya.setColorFilter(f);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
