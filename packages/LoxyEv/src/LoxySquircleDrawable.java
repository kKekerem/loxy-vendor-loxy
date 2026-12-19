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
 * Filled superellipse background with an optional 1px specular edge (used for
 * glass surfaces). Replaces GradientDrawable circular corners in Loxy UI.
 * Supports selective corners for One UI grouped cards.
 */
public class LoxySquircleDrawable extends Drawable {
    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mPath = new Path();
    private final RectF mRect = new RectF();
    private float mRadius;
    private float mN = LoxySquircle.N_CARD;
    private int mCorners = LoxySquircle.CORNER_ALL;
    private boolean mSpecular;

    public LoxySquircleDrawable(int color, float radiusPx) {
        this(color, radiusPx, LoxySquircle.CORNER_ALL);
    }

    public LoxySquircleDrawable(int color, float radiusPx, int cornersMask) {
        mFill.setColor(color);
        mRadius = radiusPx;
        mCorners = cornersMask;
        mEdge.setStyle(Paint.Style.STROKE);
        mEdge.setStrokeWidth(1.5f);
        mEdge.setColor(0x33FFFFFF);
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

    public LoxySquircleDrawable setSpecularEdge(boolean on) {
        mSpecular = on;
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
        if (mSpecular) canvas.drawPath(mPath, mEdge);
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
