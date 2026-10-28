package com.loxy.setup;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Camera;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

/**
 * The Loxy crystal: turns slowly around its vertical axis, floats a little and catches a
 * light sweep as it turns. The spin is integrated per frame from an angular velocity that
 * relaxes towards a base speed, so a tap (or the drop at start) can fling it.
 */
final class CrystalView extends View {
    private static final float BASE_SPEED = 36f;      // degrees per second
    private static final float SPEED_RELAX = 1.3f;    // 1/s, how fast a fling settles
    private static final float WIDTH_FRACTION = 0.34f;
    private static final float CENTER_Y_FRACTION = 0.19f;

    private final Bitmap mBitmap;
    private final Rect mSrc;
    private final RectF mDst = new RectF();
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint mGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mSheen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix mSheenMatrix = new Matrix();
    private final Camera mCamera = new Camera();
    private final Matrix mMatrix = new Matrix();
    private final float mDensity;

    private float mCx, mCy, mW, mH;
    private float mAngle;
    private float mSpeed = BASE_SPEED;
    private float mPulse;
    private float mTime;
    private long mLastFrame;

    CrystalView(Context context) {
        super(context);
        mDensity = getResources().getDisplayMetrics().density;
        mBitmap = BitmapFactory.decodeResource(getResources(), R.drawable.loxy_setup_crystal);
        mSrc = new Rect(0, 0, mBitmap.getWidth(), mBitmap.getHeight());
        mSheen.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP));
        mCamera.setLocation(0, 0, -14);
    }

    float crystalCenterY() {
        return mCy;
    }

    float crystalHeight() {
        return mH;
    }

    /** Adds angular velocity (degrees per second) and lights the halo. */
    void fling(float degreesPerSecond) {
        mSpeed += degreesPerSecond;
        mPulse = 1f;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        mW = w * WIDTH_FRACTION;
        mH = mW * mBitmap.getHeight() / mBitmap.getWidth();
        mCx = w / 2f;
        mCy = h * CENTER_Y_FRACTION + mH * 0.12f;
        mDst.set(mCx - mW / 2f, mCy - mH / 2f, mCx + mW / 2f, mCy + mH / 2f);
        setPivotX(mCx);
        setPivotY(mCy);
        mGlow.setShader(new RadialGradient(mCx, mCy, mW, new int[] {
                0x803D7BFF, 0x307A4DFF, 0x00000000}, new float[] {0f, 0.55f, 1f},
                Shader.TileMode.CLAMP));
        mSheen.setShader(new LinearGradient(mDst.left, 0, mDst.right, 0, new int[] {
                0x00FFFFFF, 0x00FFFFFF, 0x99FFFFFF, 0x55B8E6FF, 0x00FFFFFF, 0x00FFFFFF},
                new float[] {0f, 0.32f, 0.47f, 0.55f, 0.7f, 1f}, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        mLastFrame = 0;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        long now = System.nanoTime();
        float dt = mLastFrame == 0 ? 0f : Math.min((now - mLastFrame) / 1e9f, 0.05f);
        mLastFrame = now;
        mTime += dt;
        mSpeed += (BASE_SPEED - mSpeed) * (1f - (float) Math.exp(-dt * SPEED_RELAX));
        mAngle = (mAngle + mSpeed * dt) % 360f;
        mPulse *= (float) Math.exp(-dt * 2f);

        float bob = (float) Math.sin(mTime * 1.15f) * 5f * mDensity;
        double rad = Math.toRadians(mAngle);
        float facing = Math.abs((float) Math.cos(rad));

        // Halo behind the crystal, brighter when it faces the viewer or after a fling.
        float glowScale = 0.9f + 0.1f * facing + 0.35f * mPulse;
        mGlow.setAlpha(Math.min(255, (int) (255 * (0.55f + 0.3f * facing + 0.4f * mPulse))));
        canvas.save();
        canvas.translate(0, bob);
        canvas.scale(glowScale, glowScale, mCx, mCy);
        canvas.drawCircle(mCx, mCy, mW, mGlow);
        canvas.restore();

        mCamera.save();
        mCamera.rotateY(mAngle);
        mCamera.getMatrix(mMatrix);
        mCamera.restore();
        mMatrix.preTranslate(-mCx, -mCy);
        mMatrix.postTranslate(mCx, mCy + bob);

        canvas.save();
        canvas.concat(mMatrix);
        int layer = canvas.saveLayer(mDst, null);
        canvas.drawBitmap(mBitmap, mSrc, mDst, mPaint);
        // Light sweep across the glass, travelling with the turn.
        mSheenMatrix.setRotate(18f, mCx, mCy);
        mSheenMatrix.postTranslate((float) Math.sin(rad) * mW * 0.9f, 0);
        mSheen.getShader().setLocalMatrix(mSheenMatrix);
        canvas.drawRect(mDst, mSheen);
        canvas.restoreToCount(layer);
        canvas.restore();

        if (isAttachedToWindow()) postInvalidateOnAnimation();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float y = e.getY() - getTranslationY();
        boolean inside = e.getX() > mDst.left && e.getX() < mDst.right
                && y > mDst.top && y < mDst.bottom;
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) return inside;
        if (e.getActionMasked() == MotionEvent.ACTION_UP && inside) {
            fling(720f);
            performClick();
        }
        return true;
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }
}
