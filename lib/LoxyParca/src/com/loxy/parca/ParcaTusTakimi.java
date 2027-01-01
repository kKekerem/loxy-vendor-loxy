/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/**
 * A keypad (403): {@link ParcaTus} keys in equal columns. The keys are circles as long as the height allows, capsules
 * when it does not (a phone on its side). Several fingers can type at once; the keys next to a pressed one lean away
 * from it a little and come back with it.
 */
public class ParcaTusTakimi extends ViewGroup {
    /** How far a direct neighbour of a fully pressed key gives way. */
    private static final float ITME = 2.4f;

    private final float mDensity;
    private final int mSutun;
    private final float mAralik;

    public ParcaTusTakimi(Context context, int sutun, float aralikDp) {
        super(context);
        mDensity = getResources().getDisplayMetrics().density;
        mSutun = sutun;
        mAralik = aralikDp * mDensity;
        setClipChildren(false);
        setClipToPadding(false);
        setMotionEventSplittingEnabled(true);
        // the digits stand the same way in every language
        setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
    }

    public ParcaTusTakimi ekle(ParcaTus... tuslar) {
        for (ParcaTus t : tuslar) addView(t);
        return this;
    }

    private int satir() {
        return (getChildCount() + mSutun - 1) / mSutun;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        int n = Math.max(1, satir());
        float en = (w - getPaddingLeft() - getPaddingRight() - (mSutun - 1) * mAralik) / mSutun;
        float boy = en;
        int dolgu = getPaddingTop() + getPaddingBottom();
        if (MeasureSpec.getMode(hSpec) != MeasureSpec.UNSPECIFIED) {
            boy = Math.min(boy, (MeasureSpec.getSize(hSpec) - dolgu - (n - 1) * mAralik) / n);
        }
        int e = MeasureSpec.makeMeasureSpec(Math.round(en), MeasureSpec.EXACTLY);
        int b = MeasureSpec.makeMeasureSpec(Math.round(boy), MeasureSpec.EXACTLY);
        for (int i = 0; i < getChildCount(); i++) getChildAt(i).measure(e, b);
        setMeasuredDimension(w, resolveSize(Math.round(n * boy + (n - 1) * mAralik) + dolgu, hSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            int x = Math.round(getPaddingLeft() + (i % mSutun) * (v.getMeasuredWidth() + mAralik));
            int y = Math.round(getPaddingTop() + (i / mSutun) * (v.getMeasuredHeight() + mAralik));
            v.layout(x, y, x + v.getMeasuredWidth(), y + v.getMeasuredHeight());
        }
    }

    /** A key moved under a finger: everyone around it takes its new place. */
    void kipirdadi() {
        final float itme = ITME * mDensity * ParcaYay.sismeCarpani(getContext());
        final int n = getChildCount();
        for (int i = 0; i < n; i++) {
            float dx = 0f;
            float dy = 0f;
            for (int j = 0; j < n; j++) {
                if (i == j) continue;
                float b = ((ParcaTus) getChildAt(j)).basili();
                if (b == 0f) continue;
                int sx = i % mSutun - j % mSutun;
                int sy = i / mSutun - j / mSutun;
                float d2 = sx * sx + sy * sy;
                if (d2 > 5f) continue;
                float g = b * itme / (d2 * (float) Math.sqrt(d2));
                dx += sx * g;
                dy += sy * g;
            }
            View v = getChildAt(i);
            v.setTranslationX(dx);
            v.setTranslationY(dy);
        }
    }

    @Override
    public boolean shouldDelayChildPressedState() {
        return false;
    }
}
