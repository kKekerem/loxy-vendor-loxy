/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;

/**
 * Item 403.9: one light that passes over a shape once, from left to right (the clock at 11:11). It runs along the
 * razor-thin edge, where glass has its light, and only breathes on what is inside.
 */
public final class LoxyShine {
    /** Slow to leave, slow to arrive, never past its end. */
    public static final float[] SPRING = {11f, 1f};

    private static final float LEAN = 24f;

    private final Paint mEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mBody = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix mPlace = new Matrix();
    private final Shader mEdgeLight = light(0xFFFFFFFF, 0xB0FFFFFF);
    private final Shader mBodyLight = light(0x4DFFFFFF, 0x26FFFFFF);

    public LoxyShine() {
        mEdge.setStyle(Paint.Style.STROKE);
        mEdge.setStrokeJoin(Paint.Join.ROUND);
        mEdge.setShader(mEdgeLight);
        mBody.setShader(mBodyLight);
    }

    private static Shader light(int middle, int near) {
        return new LinearGradient(-1f, 0f, 1f, 0f,
                new int[] {0x00FFFFFF, near & 0x3FFFFFFF, middle, near & 0x3FFFFFFF, 0x00FFFFFF},
                new float[] {0f, 0.34f, 0.5f, 0.66f, 1f}, Shader.TileMode.CLAMP);
    }

    /** Draws the light {@code p} of its way (0..1) over {@code shape}, which fills {@code box}. {@code unit} = pixels in a dp. */
    public void draw(Canvas c, Path shape, RectF box, float p, float unit) {
        if (p <= 0f || p >= 1f || box.isEmpty()) return;
        final float half = Math.max(48f * unit, box.width() * 0.24f);
        final float past = half + box.height() * 0.5f;
        mPlace.setScale(half, half);
        mPlace.postRotate(LEAN);
        mPlace.postTranslate(box.left - past + (box.width() + 2f * past) * p, box.centerY());
        mEdgeLight.setLocalMatrix(mPlace);
        mBodyLight.setLocalMatrix(mPlace);
        mEdge.setStrokeWidth(1.4f * unit);
        c.drawPath(shape, mBody);
        c.drawPath(shape, mEdge);
    }
}
