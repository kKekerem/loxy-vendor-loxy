package com.loxy.setup;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

/** True-black background with three slow, soft colour glows drifting on Lissajous paths. */
final class AuroraView extends View {
    private static final int[] COLORS = {0x4A3D7BFF, 0x3A7A4DFF, 0x2E1FC8E0};
    private static final float[][] PATHS = {   // x speed, y speed, phase, centre y
            {0.071f, 0.053f, 0.0f, 0.62f}, {0.047f, 0.083f, 2.1f, 0.78f},
            {0.059f, 0.041f, 4.2f, 0.50f}};

    private final Paint[] mPaints = new Paint[COLORS.length];
    private final Matrix mMatrix = new Matrix();
    private float mRadius;
    private float mTime;
    private long mLastFrame;

    AuroraView(Context context) {
        super(context);
        for (int i = 0; i < mPaints.length; i++) mPaints[i] = new Paint(Paint.ANTI_ALIAS_FLAG);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        mRadius = w * 0.85f;
        for (int i = 0; i < mPaints.length; i++) {
            mPaints[i].setShader(new RadialGradient(0, 0, mRadius,
                    new int[] {COLORS[i], 0x00000000}, null, Shader.TileMode.CLAMP));
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        long now = System.nanoTime();
        mTime += mLastFrame == 0 ? 0f : Math.min((now - mLastFrame) / 1e9f, 0.05f);
        mLastFrame = now;
        canvas.drawColor(0xFF000000);
        int w = getWidth(), h = getHeight();
        for (int i = 0; i < mPaints.length; i++) {
            float[] p = PATHS[i];
            float x = w * (0.5f + 0.42f * (float) Math.sin(mTime * p[0] * 6.283f + p[2]));
            float y = h * (p[3] + 0.16f * (float) Math.cos(mTime * p[1] * 6.283f + p[2]));
            mMatrix.setTranslate(x, y);
            mPaints[i].getShader().setLocalMatrix(mMatrix);
            canvas.drawCircle(x, y, mRadius, mPaints[i]);
        }
        if (isAttachedToWindow()) postInvalidateOnAnimation();
    }
}
