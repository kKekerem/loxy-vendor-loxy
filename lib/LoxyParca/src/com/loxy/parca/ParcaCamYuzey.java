/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.graphics.Outline;
import android.graphics.RectF;
import android.view.View;
import android.view.ViewOutlineProvider;

/**
 * A free glass surface whose shape moves (a home screen dock, a window growing out of an icon, a sheet): a plain
 * view with no body of its own; its shape is its outline, and it is made glass with the one flag like every other part.
 * Nothing here draws glass.
 *
 * <p>The host gives the shape in its own coordinates every frame ({@link #setSekil}) without a layout pass. The view sits
 * exactly on it: the system takes a picture of what is behind the whole view for every glass, so one as large as the
 * screen would cost the whole screen each frame.
 */
public class ParcaCamYuzey extends View implements CamliParca {
    /** The shape as given, in the parent's coordinates. */
    private final RectF mSekil = new RectF();
    private float mKose;

    public ParcaCamYuzey(Context context) {
        super(context);
        setWillNotDraw(false);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                if (mSekil.isEmpty()) o.setEmpty();
                else o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), mKose);
            }
        });
        setLiquidGlass(true);
    }

    /** The glass's shape: [r] in the parent's coordinates, corner [kose] px (half the short side = a capsule). */
    public void setSekil(RectF r, float kose) {
        if (r.equals(mSekil) && kose == mKose) return;
        mSekil.set(r);
        mKose = kose;
        yerles();
        invalidateOutline();
        invalidate();
    }

    private void yerles() {
        super.layout(Math.round(mSekil.left), Math.round(mSekil.top), Math.round(mSekil.right), Math.round(mSekil.bottom));
    }

    @Override
    public void layout(int l, int t, int r, int b) {
        // the parent lays every surface out over itself; this one keeps to its shape
        if (mSekil.isEmpty()) super.layout(l, t, r, b);
        else yerles();
    }

    /** The shape in the parent's coordinates. */
    public RectF sekil() {
        return mSekil;
    }
}
