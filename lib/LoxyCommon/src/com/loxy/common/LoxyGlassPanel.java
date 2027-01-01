/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;

/**
 * A container on the system's glass of one Loxy UI place ("widget" by default): what is really behind it, every frame,
 * never a copy of a picture. When that place is not glass it is a solid card with the razor-thin lit line
 * ({@link LoxyGlass.GlassDrawable}); its children lie on either the same way.
 */
public class LoxyGlassPanel extends FrameLayout {

    private final LoxyGlass.GlassDrawable mGlass;
    private LoxyGlass.Style mStyle;
    private String mGlassPlace = "widget";

    public LoxyGlassPanel(Context context) {
        this(context, null);
    }

    public LoxyGlassPanel(Context context, AttributeSet attrs) {
        super(context, attrs);
        float density = getResources().getDisplayMetrics().density;
        mStyle = LoxyGlass.style(context, LoxyGlass.REGULAR);
        mGlass = new LoxyGlass.GlassDrawable(mStyle, density);
        mGlass.setRounded(24f * density, LoxySquircle.N_CARD, LoxySquircle.CORNER_ALL);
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
    }

    public void setMaterial(LoxyGlass.Style style) {
        mStyle = style;
        mGlass.setStyle(style);
        invalidate();
    }

    public LoxyGlass.Style getMaterial() {
        return mStyle;
    }

    public LoxyGlass.GlassDrawable getGlass() {
        return mGlass;
    }

    /** The Loxy UI glass place this panel is the system glass of (null: always the solid card). */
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

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        mGlass.setBounds(0, 0, w, h);
        invalidateOutline();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        mGlass.draw(canvas);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        LoxyGlass.systemGlass(this, mGlass, mGlassPlace);
    }
}
