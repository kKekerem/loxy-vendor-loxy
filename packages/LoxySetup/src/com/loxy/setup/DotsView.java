package com.loxy.setup;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import androidx.dynamicanimation.animation.FloatPropertyCompat;

/** Page dots; the active one stretches into a pill and the stretch follows a spring. */
final class DotsView extends View {
    static final FloatPropertyCompat<DotsView> POSITION =
            new FloatPropertyCompat<DotsView>("position") {
                @Override public float getValue(DotsView v) { return v.mPosition; }
                @Override public void setValue(DotsView v, float value) {
                    v.mPosition = value;
                    v.invalidate();
                }
            };

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mPath = new Path();
    private final int mCount;
    private final float mDot, mStretch, mGap;
    private float mPosition;

    DotsView(Context context, int count) {
        super(context);
        mCount = count;
        float d = getResources().getDisplayMetrics().density;
        mDot = 6 * d;
        mStretch = 16 * d;
        mGap = 8 * d;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = (int) Math.ceil(mCount * mDot + (mCount - 1) * mGap + mStretch);
        setMeasuredDimension(w, (int) Math.ceil(mDot));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        float x = 0;
        for (int k = 0; k < mCount; k++) {
            int i = rtl ? mCount - 1 - k : k;
            float near = Math.max(0f, 1f - Math.abs(mPosition - i));
            float w = mDot + mStretch * near;
            mPaint.setColor(blend(0x4DFFFFFF, 0xFFFFFFFF, near));
            Squircle.build(mPath, x, 0, x + w, mDot, mDot / 2f);
            canvas.drawPath(mPath, mPaint);
            x += w + mGap;
        }
    }

    private static int blend(int a, int b, float t) {
        int aa = a >>> 24, ba = b >>> 24;
        int alpha = (int) (aa + (ba - aa) * t);
        return (alpha << 24) | (b & 0xFFFFFF);
    }
}
