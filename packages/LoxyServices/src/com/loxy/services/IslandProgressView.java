/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import com.google.android.material.imageview.ShapeableImageView;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.shape.ShapeAppearanceModel;

import com.loxy.common.LoxyDesign;

import java.util.ArrayList;
import java.util.List;

/**
 * Notification progress in the capsule, composed of Material 3 components: one
 * LinearProgressIndicator for plain progress, or one per Notification.ProgressStyle segment
 * (weighted by its length, in its own colour, filled up to the overall progress), with the
 * style's points as small round ShapeableImageViews on top. Value changes run on the
 * indicator's own spring (setProgressCompat). Nothing is drawn by hand. Public: the capsule
 * layouts inflate it by class name.
 */
public final class IslandProgressView extends FrameLayout {
    private static final int SCALE = 1000;
    private final float mDensity;
    private final LinearLayout mBar;
    private final FrameLayout mPoints;
    private final List<LinearProgressIndicator> mSegments = new ArrayList<>();
    private final List<ShapeableImageView> mDots = new ArrayList<>();
    private float[] mDotFractions = new float[0];
    private int mThickness;

    public IslandProgressView(Context context) {
        this(context, null);
    }

    public IslandProgressView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDensity = context.getResources().getDisplayMetrics().density;
        mThickness = Math.round(6 * mDensity);
        mBar = new LinearLayout(context);
        mBar.setOrientation(LinearLayout.HORIZONTAL);
        addView(mBar, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT,
                android.view.Gravity.CENTER_VERTICAL));
        mPoints = new FrameLayout(context);
        addView(mPoints, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        setMinimumHeight(Math.round(12 * mDensity));
    }

    /** Track thickness in px (thin in the half capsule, thicker in the full one). */
    void setThickness(int px) {
        if (px == mThickness) return;
        mThickness = px;
        for (LinearProgressIndicator s : mSegments) s.setTrackThickness(px);
        for (LinearProgressIndicator s : mSegments) s.setTrackCornerRadius(px / 2);
    }

    /**
     * Shows {@code a}'s progress. {@code accent} colours segments / points without their own
     * colour; {@code track} is the unfilled part.
     */
    void bind(LiveActivity a, int accent, int track) {
        if (a == null || !a.hasProgress) {
            setVisibility(GONE);
            return;
        }
        setVisibility(VISIBLE);
        int max = Math.max(1, a.progressMax);
        int[] lengths = a.segLengths;
        int count = lengths.length > 0 ? lengths.length : 1;
        ensureSegments(count);
        int start = 0;
        for (int i = 0; i < count; i++) {
            LinearProgressIndicator s = mSegments.get(i);
            int length = lengths.length > 0 ? Math.max(1, lengths[i]) : max;
            int color = lengths.length > 0 && a.segColors[i] != 0 ? a.segColors[i] : accent;
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) s.getLayoutParams();
            if (lp.weight != length) {
                lp.weight = length;
                s.setLayoutParams(lp);
            }
            s.setIndicatorColor(color);
            // Each segment keeps a hint of its own colour on the unfilled part (like
            // SystemUI's notification progress); plain progress uses the neutral track.
            s.setTrackColor(lengths.length > 0 ? LoxyDesign.withAlpha(color, 0.32f) : track);
            boolean indeterminate = a.indeterminate && lengths.length == 0;
            if (s.isIndeterminate() != indeterminate) {
                // Material only switches an indicator that is not shown; hide / show around it.
                s.setVisibility(INVISIBLE);
                s.setIndeterminate(indeterminate);
                s.setVisibility(VISIBLE);
            }
            if (!indeterminate) {
                int filled = Math.max(0, Math.min(length, a.progress - start));
                s.setProgressCompat(Math.round(filled * SCALE / (float) length), true);
            }
            start += length;
        }
        bindPoints(a, accent, max);
    }

    private void ensureSegments(int count) {
        while (mSegments.size() > count) {
            LinearProgressIndicator s = mSegments.remove(mSegments.size() - 1);
            mBar.removeView(s);
        }
        int gap = Math.round(4 * mDensity);
        while (mSegments.size() < count) {
            LinearProgressIndicator s = new LinearProgressIndicator(getContext());
            s.setMax(SCALE);
            s.setTrackThickness(mThickness);
            s.setTrackCornerRadius(mThickness / 2);
            s.setIndicatorTrackGapSize(0);
            s.setTrackStopIndicatorSize(0);
            s.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (!mSegments.isEmpty()) lp.setMarginStart(gap);
            mBar.addView(s, lp);
            mSegments.add(s);
        }
    }

    private void bindPoints(LiveActivity a, int accent, int max) {
        int n = a.pointPositions.length;
        while (mDots.size() > n) mPoints.removeView(mDots.remove(mDots.size() - 1));
        int size = Math.round(Math.max(8 * mDensity, mThickness + 4 * mDensity));
        while (mDots.size() < n) {
            ShapeableImageView dot = new ShapeableImageView(getContext());
            dot.setShapeAppearanceModel(ShapeAppearanceModel.builder()
                    .setAllCornerSizes(ShapeAppearanceModel.PILL).build());
            dot.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            mPoints.addView(dot, new LayoutParams(size, size, android.view.Gravity.CENTER_VERTICAL));
            mDots.add(dot);
        }
        mDotFractions = new float[n];
        for (int i = 0; i < n; i++) {
            int pos = a.pointPositions[i];
            int color = a.pointColors[i] != 0 ? a.pointColors[i] : accent;
            ShapeableImageView dot = mDots.get(i);
            // ShapeableImageView masks its image with the pill shape: a solid colour dot.
            dot.setScaleType(android.widget.ImageView.ScaleType.FIT_XY);
            dot.setImageDrawable(new android.graphics.drawable.ColorDrawable(color));
            // Points not reached yet are dimmed, like SystemUI's ProgressStyle template.
            dot.setAlpha(pos <= a.progress ? 1f : 0.45f);
            mDotFractions[i] = Math.max(0f, Math.min(1f, pos / (float) max));
        }
        requestLayout();
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        int w = mPoints.getWidth();
        for (int i = 0; i < mDots.size() && i < mDotFractions.length; i++) {
            View dot = mDots.get(i);
            float x = mDotFractions[i] * w - dot.getWidth() / 2f;
            x = Math.max(0f, Math.min(w - dot.getWidth(), x));
            // The dot starts at the start edge; in RTL that is the right side.
            dot.setTranslationX(isLayoutRtl() ? -x : x);
        }
    }
}
