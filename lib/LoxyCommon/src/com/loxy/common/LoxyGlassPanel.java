/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RenderEffect;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;

/**
 * A container that is glass over a known backdrop (items 149 / 153): the Home Screen over its wallpaper, a gallery
 * over its background, the lock screen editor over the chosen photo. Inside one window there is no system blur of
 * "what is behind", so the panel draws its own copy of the backdrop under its children:
 *
 * <ol>
 *   <li>the slice of the backdrop bitmap that lies under the panel, tracked on every frame (scrolling, springs);</li>
 *   <li>blurred, saturated and lifted with {@link LoxyGlass#backdropEffect} (a RenderEffect on that layer);</li>
 *   <li>the material on top ({@link LoxyGlass.GlassDrawable}: tint, grain, sheen, rims, lens);</li>
 *   <li>the children.</li>
 * </ol>
 * The light of the lens and sheen follows {@link LoxyTilt} while attached.
 */
public class LoxyGlassPanel extends FrameLayout implements LoxyTilt.Listener {

    private final float mDensity;
    private Backdrop mBackdrop;
    private final LoxyGlass.GlassDrawable mGlass;
    private LoxyGlass.Style mStyle;
    private Bitmap mSource;
    private View mSourceFrame;
    private boolean mTilt = true;
    private final int[] mLoc = new int[2];
    private final int[] mFrameLoc = new int[2];
    private int mLastX = Integer.MIN_VALUE;
    private int mLastY = Integer.MIN_VALUE;
    private final ViewTreeObserver.OnPreDrawListener mTrack = () -> {
        getLocationInWindow(mLoc);
        if (mLoc[0] != mLastX || mLoc[1] != mLastY) {
            mLastX = mLoc[0];
            mLastY = mLoc[1];
            mBackdrop.invalidate();
        }
        return true;
    };

    public LoxyGlassPanel(Context context) {
        this(context, null);
    }

    public LoxyGlassPanel(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDensity = getResources().getDisplayMetrics().density;
        mStyle = LoxyGlass.style(context, LoxyGlass.REGULAR);
        mGlass = new LoxyGlass.GlassDrawable(mStyle, mDensity);
        mGlass.setRounded(24f * mDensity, LoxySquircle.N_CARD, LoxySquircle.CORNER_ALL);
        mBackdrop = new Backdrop(context);
        addView(mBackdrop, 0, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        setForeground(null);
        setBackground(null);
        setWillNotDraw(false);
        setClipToOutline(true);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                mGlass.setBounds(0, 0, view.getWidth(), view.getHeight());
                mGlass.getOutline(outline);
            }
        });
        applyEffect();
    }

    /**
     * The backdrop: [bitmap] scaled to cover [frame] (a view whose window position and size the bitmap represents,
     * usually the root of the screen).
     */
    public void setBackdrop(Bitmap bitmap, View frame) {
        mSource = bitmap;
        mSourceFrame = frame;
        mBackdrop.invalidate();
    }

    public void setMaterial(LoxyGlass.Style style) {
        mStyle = style;
        mGlass.setStyle(style);
        applyEffect();
        invalidate();
    }

    public LoxyGlass.Style getMaterial() {
        return mStyle;
    }

    public LoxyGlass.GlassDrawable getGlass() {
        return mGlass;
    }

    /** 215e-6l: the Loxy UI glass place this panel is the system glass of ("widget" by default; null = none). */
    private String mGlassPlace = "widget";

    public void setGlassPlace(String place) {
        mGlassPlace = place;
        if (isAttachedToWindow()) LoxyGlass.systemGlass(this, mGlass, place);
    }

    public void setCornerRadius(float px) {
        mGlass.setRounded(px, LoxySquircle.N_CARD, LoxySquircle.CORNER_ALL);
        invalidateOutline();
        invalidate();
    }

    public void setCapsule() {
        mGlass.setCapsule();
        invalidateOutline();
        invalidate();
    }

    public void setCircle() {
        mGlass.setCircle();
        invalidateOutline();
        invalidate();
    }

    /** Follow the device tilt with the light (default on). */
    public void setTiltEnabled(boolean enabled) {
        mTilt = enabled;
        if (isAttachedToWindow()) {
            if (enabled) LoxyTilt.get(getContext()).addListener(this);
            else LoxyTilt.get(getContext()).removeListener(this);
        }
    }

    private void applyEffect() {
        RenderEffect fx = LoxyGlass.backdropEffect(mStyle, mDensity);
        mBackdrop.setRenderEffect(fx);
        mBackdrop.setVisibility(mStyle.opaque ? GONE : VISIBLE);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        mGlass.setBounds(0, 0, w, h);
        invalidateOutline();
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        // backdrop child first, then the material, then the content children
        // 215e-6l: on the system glass there is no copied backdrop (the glass sees the real one)
        if (mBackdrop.getVisibility() == VISIBLE && !mGlass.isSystem()) {
            drawChild(canvas, mBackdrop, getDrawingTime());
        }
        mGlass.draw(canvas);
        for (int i = 0; i < getChildCount(); i++) {
            View c = getChildAt(i);
            if (c != mBackdrop && c.getVisibility() == VISIBLE) drawChild(canvas, c, getDrawingTime());
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        LoxyGlass.systemGlass(this, mGlass, mGlassPlace);
        getViewTreeObserver().addOnPreDrawListener(mTrack);
        if (mTilt) LoxyTilt.get(getContext()).addListener(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(mTrack);
        LoxyTilt.get(getContext()).removeListener(this);
        super.onDetachedFromWindow();
    }

    @Override
    public void onLight(float x, float y) {
        mGlass.setTilt(x, y);
    }

    /** The slice of the backdrop under the panel. */
    private final class Backdrop extends View {
        private final Paint mPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Matrix mMatrix = new Matrix();

        Backdrop(Context context) {
            super(context);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override
        protected void onDraw(Canvas c) {
            Bitmap src = mSource;
            View frame = mSourceFrame;
            if (src == null || frame == null || frame.getWidth() == 0) return;
            LoxyGlassPanel.this.getLocationInWindow(mLoc);
            frame.getLocationInWindow(mFrameLoc);
            mMatrix.set(LoxyGlass.backdropMatrix(src.getWidth(), src.getHeight(), frame.getWidth(), frame.getHeight(),
                    mLoc[0] - mFrameLoc[0], mLoc[1] - mFrameLoc[1]));
            c.drawBitmap(src, mMatrix, mPaint);
        }
    }
}
