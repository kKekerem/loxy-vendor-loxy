package com.loxy.setup;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/** G2 super-ellipse rounded rectangle (n = 3.8, Madde 19) with an optional outline. */
final class Squircle extends Drawable {
    private static final double N = 3.8;
    private static final int STEPS = 14;

    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mPath = new Path();
    private final float mRadius;

    Squircle(int fill, float radius) {
        mFill.setColor(fill);
        mStroke.setStyle(Paint.Style.STROKE);
        mStroke.setColor(0);
        mRadius = radius;
    }

    Squircle stroke(int color, float width) {
        mStroke.setColor(color);
        mStroke.setStrokeWidth(width);
        invalidateSelf();
        return this;
    }

    void setFill(int color) {
        mFill.setColor(color);
        invalidateSelf();
    }

    void setStrokeColor(int color) {
        mStroke.setColor(color);
        invalidateSelf();
    }

    static void build(Path path, float l, float t, float r, float b, float radius) {
        path.reset();
        float rad = Math.min(radius, Math.min(r - l, b - t) / 2f);
        // Corner centres, walked clockwise from the top-right corner.
        float[][] corners = {{r - rad, t + rad, 1, -1}, {r - rad, b - rad, 1, 1},
                {l + rad, b - rad, -1, 1}, {l + rad, t + rad, -1, -1}};
        for (int c = 0; c < 4; c++) {
            float cx = corners[c][0], cy = corners[c][1];
            float sx = corners[c][2], sy = corners[c][3];
            boolean swap = c % 2 == 1;
            for (int i = 0; i <= STEPS; i++) {
                double a = Math.PI / 2 * i / STEPS;
                double u = Math.pow(Math.sin(a), 2 / N), v = Math.pow(Math.cos(a), 2 / N);
                double x = swap ? v : u, y = swap ? u : v;
                float px = cx + sx * (float) x * rad, py = cy + sy * (float) y * rad;
                if (c == 0 && i == 0) path.moveTo(px, py); else path.lineTo(px, py);
            }
        }
        path.close();
    }

    @Override
    protected void onBoundsChange(Rect b) {
        float inset = mStroke.getStrokeWidth() / 2f;
        build(mPath, b.left + inset, b.top + inset, b.right - inset, b.bottom - inset, mRadius);
    }

    @Override
    public void draw(Canvas canvas) {
        canvas.drawPath(mPath, mFill);
        if (mStroke.getColor() != 0 && mStroke.getStrokeWidth() > 0) canvas.drawPath(mPath, mStroke);
    }

    @Override
    public void getOutline(Outline outline) {
        outline.setPath(mPath);
    }

    @Override public void setAlpha(int alpha) { mFill.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter cf) { mFill.setColorFilter(cf); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
