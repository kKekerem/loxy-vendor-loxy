/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

/**
 * The actions of a notification in the island: buttons of one width next to each other, two by two when there are four
 * and three in a row when there are more. All of them are always there, none is hidden behind a menu. Public: the
 * capsule layouts inflate it.
 */
public final class IslandActions extends ViewGroup {
    private final int mGap;
    private final int mHeight;

    public IslandActions(Context context) {
        this(context, null);
    }

    public IslandActions(Context context, AttributeSet attrs) {
        super(context, attrs);
        final float d = getResources().getDisplayMetrics().density;
        mGap = Math.round(8 * d);
        mHeight = Math.round(40 * d);
        // a pressed button grows over its neighbours' space
        setClipChildren(false);
        setClipToPadding(false);
    }

    private int count() {
        int n = 0;
        for (int i = 0; i < getChildCount(); i++) if (getChildAt(i).getVisibility() != GONE) n++;
        return n;
    }

    private static int columns(int count) {
        return count <= 3 ? Math.max(1, count) : count == 4 ? 2 : 3;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        final int n = count();
        final int cols = columns(n);
        final int rows = (n + cols - 1) / cols;
        final int w = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED ? natural(cols) : MeasureSpec.getSize(widthSpec);
        final int cell = Math.max(0, (w - getPaddingLeft() - getPaddingRight() - mGap * (cols - 1)) / cols);
        for (int i = 0; i < getChildCount(); i++) {
            final View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            v.measure(MeasureSpec.makeMeasureSpec(cell, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(mHeight, MeasureSpec.EXACTLY));
        }
        final int h = n == 0 ? 0 : rows * mHeight + (rows - 1) * mGap;
        setMeasuredDimension(w, resolveSize(h + getPaddingTop() + getPaddingBottom(), heightSpec));
    }

    /** As wide as the widest word needs, in every column. */
    private int natural(int cols) {
        final int any = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        int widest = 0;
        for (int i = 0; i < getChildCount(); i++) {
            final View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            v.measure(any, any);
            widest = Math.max(widest, v.getMeasuredWidth());
        }
        return widest * cols + mGap * (cols - 1) + getPaddingLeft() + getPaddingRight();
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        final int cols = columns(count());
        final boolean rtl = isLayoutRtl();
        int i = 0;
        for (int k = 0; k < getChildCount(); k++) {
            final View v = getChildAt(k);
            if (v.getVisibility() == GONE) continue;
            final int across = (i % cols) * (v.getMeasuredWidth() + mGap);
            final int x = rtl ? r - l - getPaddingRight() - across - v.getMeasuredWidth() : getPaddingLeft() + across;
            final int y = getPaddingTop() + (i / cols) * (mHeight + mGap);
            v.layout(x, y, x + v.getMeasuredWidth(), y + v.getMeasuredHeight());
            i++;
        }
    }

    @Override
    protected LayoutParams generateDefaultLayoutParams() {
        return new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
    }
}
