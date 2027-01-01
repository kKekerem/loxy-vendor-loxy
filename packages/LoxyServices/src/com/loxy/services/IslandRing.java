/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxyDesign;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySprings;

/** The progress of a live activity as a ring; one that is not known goes round. Public: the layouts inflate it. */
public final class IslandRing extends View {
    /** Turns in a second while the progress is not known, and how much of the ring is drawn then. */
    private static final float SPEED = 0.9f;
    private static final float ARC = 0.28f;
    /** Out in a tenth of a second, gone again in half of one, without a second time. */
    private static final float[] GLOW_SPRING = {120f, 1f};
    private static final float GLOW_KICK = 30f;

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final LoxySpringValue mPart;
    private int mColor = 0xFFFFFFFF;
    private int mTrack;
    private boolean mUnknown;
    /** The light a ring that has just closed gives once. */
    private final LoxySpringValue mGlow;
    private boolean mCloses;

    public IslandRing(Context context) {
        this(context, null);
    }

    public IslandRing(Context context, AttributeSet attrs) {
        super(context, attrs);
        mTrack = context.getColor(R.color.island_control);
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setStrokeCap(Paint.Cap.ROUND);
        mGlow = new LoxySpringValue(0f, GLOW_SPRING, (v, vel, settled) -> invalidate());
        mPart = new LoxySpringValue(0f, LoxySprings.BASELINE, (v, vel, settled) -> {
            if (mCloses && v >= 0.995f) {
                mCloses = false;
                mGlow.kick(GLOW_KICK);
            }
            invalidate();
        });
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** {@code part} 0..1, below 0: not known. */
    void show(float part, int color, int track) {
        mColor = color;
        mTrack = track;
        final boolean unknown = part < 0f;
        if (!unknown) {
            if (!mUnknown && isLaidOut() && isShown()) mPart.animateTo(Math.min(1f, part));
            else mPart.snapTo(Math.min(1f, part));
        }
        mUnknown = unknown;
        setVisibility(VISIBLE);
        invalidate();
    }

    /** Closes the ring from {@code from} on and lets it light up once. The same ring again does not start anew. */
    void fill(float from, int color, int track) {
        mColor = color;
        mTrack = track;
        setVisibility(VISIBLE);
        if (!mUnknown && (mCloses || mPart.value() >= 0.995f)) return;
        mUnknown = false;
        mPart.snapTo(from);
        mCloses = true;
        mPart.animateTo(1f);
    }

    @Override
    protected void onDraw(Canvas c) {
        final float size = Math.min(getWidth(), getHeight());
        final float stroke = size * (size > 36f * getResources().getDisplayMetrics().density ? 0.10f : 0.13f);
        final float glow = Math.max(0f, Math.min(1f, mGlow.value()));
        // the light needs room around the ring
        final float r = (size - stroke) / 2f;
        final float x = getWidth() / 2f;
        final float y = getHeight() / 2f;
        mPaint.setStrokeWidth(stroke);
        mPaint.setColor(mTrack);
        c.drawCircle(x, y, r, mPaint);
        mPaint.setColor(mColor);
        if (mUnknown) {
            final float turn = (SystemClock.uptimeMillis() % 100_000L) / 1000f * SPEED;
            c.drawArc(x - r, y - r, x + r, y + r, 360f * (turn - (float) Math.floor(turn)) - 90f, 360f * ARC, false, mPaint);
            if (isShown()) postInvalidateOnAnimation();
            return;
        }
        final float part = Math.max(0f, Math.min(1f, mPart.value()));
        if (glow > 0.01f) {
            for (int i = 3; i > 0; i--) {
                mPaint.setStrokeWidth(stroke * (1f + 0.9f * i * glow));
                mPaint.setColor(LoxyDesign.withAlpha(mColor, 0.22f * glow));
                c.drawCircle(x, y, r, mPaint);
            }
            mPaint.setStrokeWidth(stroke * (1f + 0.35f * glow));
            mPaint.setColor(LoxyColors.mix(mColor, 0xFFFFFFFF, 0.6f * glow));
        }
        if (part > 0.001f) c.drawArc(x - r, y - r, x + r, y + r, -90f, 360f * part, false, mPaint);
    }

    @Override
    protected void onDetachedFromWindow() {
        mPart.stop();
        mGlow.stop();
        mCloses = false;
        super.onDetachedFromWindow();
    }
}
