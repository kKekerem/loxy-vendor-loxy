/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/**
 * A solid object as a view's background: a superellipse with the thin lit line of {@link LoxyEdge} along its edge.
 * With only some corners it is one row of a card: the line follows the card, not the row.
 */
public class LoxySquircleDrawable extends Drawable {
    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float mUnit = android.content.res.Resources.getSystem().getDisplayMetrics().density;
    private final Path mPath = new Path();
    private final RectF mRect = new RectF();
    private float mRadius;
    private float mN = LoxySquircle.N_CARD;
    private int mCorners = LoxySquircle.CORNER_ALL;
    private boolean mLine = true;

    public LoxySquircleDrawable(int color, float radiusPx) {
        this(color, radiusPx, LoxySquircle.CORNER_ALL);
    }

    public LoxySquircleDrawable(int color, float radiusPx, int cornersMask) {
        mFill.setColor(color);
        mRadius = radiusPx;
        mCorners = cornersMask;
    }

    public LoxySquircleDrawable setExponent(float n) {
        mN = n;
        rebuild(getBounds());
        return this;
    }

    public LoxySquircleDrawable setCorners(int cornersMask) {
        mCorners = cornersMask;
        rebuild(getBounds());
        return this;
    }

    public int getCorners() {
        return mCorners;
    }

    /** Whether the object shows its edge; on unless something else draws it (glass). */
    public LoxySquircleDrawable setSpecularEdge(boolean on) {
        mLine = on;
        invalidateSelf();
        return this;
    }

    public void setColor(int color) {
        mFill.setColor(color);
        invalidateSelf();
    }

    public void setRadius(float radiusPx) {
        mRadius = radiusPx;
        rebuild(getBounds());
        invalidateSelf();
    }

    @Override
    protected void onBoundsChange(Rect bounds) {
        rebuild(bounds);
    }

    private void rebuild(Rect b) {
        mPath.reset();
        mRect.set(b);
        if (!mRect.isEmpty()) LoxySquircle.addRect(mPath, mRect, mRadius, mN, mCorners);
    }

    @Override
    public void draw(Canvas canvas) {
        canvas.drawPath(mPath, mFill);
        if (!mLine || mRect.isEmpty()) return;
        LoxyEdge.row(canvas, mRect, mRadius, (mCorners & LoxySquircle.CORNER_TOP) != 0,
                (mCorners & LoxySquircle.CORNER_BOTTOM) != 0, mFill.getColor() | 0xFF000000, mFill.getAlpha() / 255f,
                mUnit);
    }

    @Override
    public void getOutline(Outline outline) {
        // A rounded rect, not the superellipse: see LoxySquircle.addClipRect.
        LoxySquircle.setOutline(outline, mRect, mRadius, mCorners);
    }

    @Override
    public void setAlpha(int alpha) {
        mFill.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        mFill.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
