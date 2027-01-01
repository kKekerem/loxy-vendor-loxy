/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.content.Context;
import android.graphics.Outline;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;

/** A picture with round corners inside the island: 40 % of its short side, a circle when its tag is "circle". */
public final class IslandArt extends ImageView {
    private final boolean mCircle;

    public IslandArt(Context context) {
        this(context, null);
    }

    public IslandArt(Context context, AttributeSet attrs) {
        super(context, attrs);
        mCircle = "circle".equals(getTag());
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                final float side = Math.min(v.getWidth(), v.getHeight());
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), side * (mCircle ? 0.5f : 0.4f));
            }
        });
        setClipToOutline(true);
    }
}
