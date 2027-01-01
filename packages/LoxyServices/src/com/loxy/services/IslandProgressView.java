/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

import com.loxy.common.LoxyDesign;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySprings;

/**
 * A level or a progress as a line in the island: the volume and the charge in the capsule, the progress of a live
 * activity in the open island. A Notification.ProgressStyle is one capsule per segment, as long as the segment and in
 * its own colour, with the style's points on it. Values move on a spring. Public: the capsule layouts inflate it.
 */
public final class IslandProgressView extends View {
    private static final float GAP_DP = 4f;
    /** The piece that goes back and forth while the progress is not known, and how often in a second. */
    private static final float PIECE = 0.32f;
    private static final float SPEED = 0.55f;

    private static final int[] NONE = new int[0];

    private final float mDensity;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mClip = new Path();
    private final LoxySpringValue mPart;
    private int mThickness;
    private int mColor = 0xFFFFFFFF;
    private int mTrack;
    private int[] mLengths = NONE;
    private int[] mColors = NONE;
    private int[] mPoints = NONE;
    private int[] mPointColors = NONE;
    private int mMax = 1;
    private boolean mUnknown;

    public IslandProgressView(Context context) {
        this(context, null);
    }

    public IslandProgressView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDensity = getResources().getDisplayMetrics().density;
        mThickness = Math.round(6 * mDensity);
        mTrack = context.getColor(R.color.island_control);
        mPart = new LoxySpringValue(0f, LoxySprings.BASELINE, (v, vel, settled) -> invalidate());
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** In px: thin in the half capsule, thicker in the full one. */
    void setThickness(int px) {
        if (px == mThickness) return;
        mThickness = px;
        requestLayout();
        invalidate();
    }

    /** A plain level 0..1. */
    void show(float part, int color, int track) {
        mLengths = mColors = mPoints = mPointColors = NONE;
        mMax = 1;
        mUnknown = false;
        mColor = color;
        mTrack = track;
        go(part);
    }

    /**
     * Shows {@code a}'s progress. {@code accent} colours segments / points without their own
     * colour; {@code track} is the unfilled part.
     */
    void bind(LiveActivity a, int accent, int track) {
        if (a == null || !a.hasProgress) {
            setVisibility(GONE);
            return;
        }
        mColor = accent;
        mTrack = track;
        mLengths = a.segLengths;
        mColors = a.segColors;
        mPoints = a.pointPositions;
        mPointColors = a.pointColors;
        mMax = Math.max(1, a.progressMax);
        final boolean known = !a.indeterminate || mLengths.length > 0;
        final boolean was = mUnknown;
        mUnknown = !known;
        if (was && known) mPart.snapTo(0f);
        go(known ? a.progress / (float) mMax : 0f);
    }

    private void go(float part) {
        final float p = Math.max(0f, Math.min(1f, part));
        if (getVisibility() == VISIBLE && isLaidOut() && isShown()) mPart.animateTo(p);
        else mPart.snapTo(p);
        setVisibility(VISIBLE);
        invalidate();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        final int h = Math.max(Math.round(12 * mDensity), mThickness + Math.round(4 * mDensity));
        setMeasuredDimension(resolveSize(Math.round(80 * mDensity), widthSpec), resolveSize(h, heightSpec));
    }

    @Override
    protected void onDraw(Canvas c) {
        final int n = c.save();
        if (isLayoutRtl()) c.scale(-1f, 1f, getWidth() / 2f, 0f);
        final float w = getWidth();
        final float y = getHeight() / 2f;
        final float half = mThickness / 2f;
        final float part = Math.max(0f, Math.min(1f, mPart.value()));
        if (mLengths.length == 0) {
            line(c, 0f, w, y, half, mTrack);
            if (mUnknown) {
                // slow at both ends, as a pendulum
                final double t = (SystemClock.uptimeMillis() % 1_000_000L) / 1000.0 * SPEED * 2.0 * Math.PI;
                final float x = (float) (0.5 - 0.5 * Math.cos(t)) * w * (1f - PIECE);
                line(c, x, x + w * PIECE, y, half, mColor);
                if (isShown()) postInvalidateOnAnimation();
            } else {
                filled(c, 0f, w, y, half, part * w, mColor);
            }
        } else {
            long all = 0;
            for (int l : mLengths) all += Math.max(1, l);
            final float gap = GAP_DP * mDensity;
            final float room = Math.max(1f, w - gap * (mLengths.length - 1));
            // the progress is a part of the whole length; a segment is filled as far as it reaches into it
            final float reached = part * all;
            float x = 0f;
            float start = 0f;
            for (int i = 0; i < mLengths.length; i++) {
                final int length = Math.max(1, mLengths[i]);
                final float to = x + room * length / all;
                final int color = i < mColors.length && mColors[i] != 0 ? mColors[i] : mColor;
                // Each segment keeps a hint of its own colour on the unfilled part.
                line(c, x, to, y, half, LoxyDesign.withAlpha(color, 0.32f));
                final float f = Math.max(0f, Math.min(1f, (reached - start) / length));
                filled(c, x, to, y, half, (to - x) * f, color);
                x = to + gap;
                start += length;
            }
        }
        final float dot = Math.max(8f * mDensity, mThickness + 4f * mDensity) / 2f;
        for (int i = 0; i < mPoints.length; i++) {
            final float at = Math.max(0f, Math.min(1f, mPoints[i] / (float) mMax));
            final int color = i < mPointColors.length && mPointColors[i] != 0 ? mPointColors[i] : mColor;
            mPaint.setColor(color);
            // Points not reached yet are dimmed, like SystemUI's ProgressStyle template.
            if (at > part + 0.001f) mPaint.setAlpha(Math.round(mPaint.getAlpha() * 0.45f));
            c.drawCircle(Math.max(dot, Math.min(w - dot, at * w)), y, dot, mPaint);
        }
        c.restoreToCount(n);
    }

    private void line(Canvas c, float from, float to, float y, float half, int color) {
        mPaint.setColor(color);
        c.drawRoundRect(from, y - half, to, y + half, half, half, mPaint); // parca: birkaç dp'lik ilerleme çizgisi
    }

    /** {@code width} of the capsule from..to in {@code color}, inside the capsule's own ends. */
    private void filled(Canvas c, float from, float to, float y, float half, float width, int color) {
        if (width <= 0.5f) return;
        final int n = c.save();
        mClip.rewind();
        mClip.addRoundRect(from, y - half, to, y + half, half, half, Path.Direction.CW); // parca: aynı çizginin içi
        c.clipPath(mClip);
        // a round end that slides in from the left
        line(c, from + width - Math.max(width, 2f * half), from + width, y, half, color);
        c.restoreToCount(n);
    }

    @Override
    protected void onDetachedFromWindow() {
        mPart.stop();
        super.onDetachedFromWindow();
    }
}
