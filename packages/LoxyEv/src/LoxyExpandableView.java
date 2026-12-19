/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.content.Context;
import android.graphics.Canvas;
import android.util.AttributeSet;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;

/**
 * Expanding list group (item 157 "liste genişleme efekti"): a header row with a disclosure chevron and a body that
 * opens below it.
 *
 * <ul>
 *   <li>The chevron turns from right to down on the same spring that opens the body.</li>
 *   <li>The body's height follows {@link LoxyMotion#SNAPPY} from 0 to its measured height (clipped, never squashed);
 *       its content fades in during the last 60 % and slides 6 dp down into place, so rows appear to drop out from
 *       under the header instead of popping.</li>
 *   <li>Rows below the group move down with the height, so the whole list reflows smoothly.</li>
 *   <li>Interruptible: tapping again mid-way reverses from the current height with the current velocity.</li>
 *   <li>Accessibility: expand / collapse actions and the expanded state.</li>
 * </ul>
 * Header: any {@link LoxyListCell} (its accessory is replaced by the rotating chevron). Body: any view, typically a
 * vertical stack of cells.
 */
public class LoxyExpandableView extends LinearLayout {

    public interface OnToggleListener {
        void onToggle(LoxyExpandableView view, boolean expanded);
    }

    private final float mDensity;
    private final Body mBody;
    private final LoxySpringValue mOpen;
    private LoxyListCell mHeader;
    private boolean mExpanded;
    private boolean mShowBottom;
    private LoxyGlass.Style mStyle;
    private OnToggleListener mListener;

    public LoxyExpandableView(Context context) {
        this(context, null);
    }

    public LoxyExpandableView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDensity = getResources().getDisplayMetrics().density;
        setOrientation(VERTICAL);
        mBody = new Body(context);
        mOpen = new LoxySpringValue(0f, LoxyMotion.SNAPPY, (v, vel, settled) -> {
            mBody.requestLayout();
            if (mHeader != null) mHeader.setChevronRotation(90f * Math.max(0f, Math.min(1.08f, v)));
        });
    }

    /** Sets the header row and the body content. */
    public void setup(LoxyListCell header, View content) {
        removeAllViews();
        mHeader = header;
        header.accessory(LoxyListCell.ACCESSORY_CHEVRON);
        header.setChevronRotation(mExpanded ? 90f : 0f);
        addView(header, new LayoutParams(-1, -2));
        mBody.removeAllViews();
        mBody.addView(content, new LayoutParams(-1, -2));
        addView(mBody, new LayoutParams(-1, -2));
        header.onRow(cell -> toggle());
        if (mStyle != null) setMaterial(mStyle);
        refreshSeparators();
    }

    public void setOnToggleListener(OnToggleListener l) {
        mListener = l;
    }

    public boolean isExpanded() {
        return mExpanded;
    }

    public void setExpanded(boolean expanded, boolean animate) {
        mExpanded = expanded;
        if (animate) mOpen.animateTo(expanded ? 1f : 0f);
        else {
            mOpen.snapTo(expanded ? 1f : 0f);
            mBody.requestLayout();
            if (mHeader != null) mHeader.setChevronRotation(expanded ? 90f : 0f);
        }
        refreshSeparators();
    }

    /** Whether a separator is drawn under the group (false when it is the last row of its section). */
    public void setShowSeparator(boolean show) {
        mShowBottom = show;
        refreshSeparators();
    }

    /** Applies a material to the header and to every list row inside the body. */
    public void setMaterial(LoxyGlass.Style style) {
        mStyle = style;
        if (mHeader != null) mHeader.setMaterial(style);
        applyToCells(mBody, style);
    }

    private static void applyToCells(android.view.ViewGroup g, LoxyGlass.Style style) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View v = g.getChildAt(i);
            if (v instanceof LoxyListCell) ((LoxyListCell) v).setMaterial(style);
            else if (v instanceof android.view.ViewGroup) applyToCells((android.view.ViewGroup) v, style);
        }
    }

    /** Header separator while open (or when more rows follow); inner rows keep theirs, the last one follows the group. */
    private void refreshSeparators() {
        if (mHeader != null) mHeader.setShowSeparator(mExpanded || mShowBottom);
        if (mBody.getChildCount() == 0) return;
        View content = mBody.getChildAt(0);
        if (content instanceof LoxyListCell) {
            ((LoxyListCell) content).setShowSeparator(mShowBottom);
        } else if (content instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) content;
            for (int i = 0; i < g.getChildCount(); i++) {
                View v = g.getChildAt(i);
                if (v instanceof LoxyListCell) {
                    ((LoxyListCell) v).setShowSeparator(i < g.getChildCount() - 1 || mShowBottom);
                }
            }
        }
    }

    public void toggle() {
        setExpanded(!mExpanded, true);
        LoxyHaptics.tick(this);
        if (mListener != null) mListener.onToggle(this, mExpanded);
        sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.addAction(mExpanded ? AccessibilityNodeInfo.AccessibilityAction.ACTION_COLLAPSE
                : AccessibilityNodeInfo.AccessibilityAction.ACTION_EXPAND);
        info.setStateDescription(mExpanded ? "Açık" : "Kapalı");
    }

    @Override
    public boolean performAccessibilityAction(int action, android.os.Bundle args) {
        if (action == AccessibilityNodeInfo.ACTION_EXPAND && !mExpanded
                || action == AccessibilityNodeInfo.ACTION_COLLAPSE && mExpanded) {
            toggle();
            return true;
        }
        return super.performAccessibilityAction(action, args);
    }

    @Override
    protected void onDetachedFromWindow() {
        mOpen.stop();
        super.onDetachedFromWindow();
    }

    /** The body: measures its content fully, shows only the opened fraction of it. */
    private final class Body extends LinearLayout {
        Body(Context context) {
            super(context);
            setOrientation(VERTICAL);
            setClipChildren(true);
            setClipToPadding(true);
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            super.onMeasure(wSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            float open = Math.max(0f, Math.min(1.08f, mOpen.value()));
            int full = getMeasuredHeight();
            setMeasuredDimension(getMeasuredWidth(), Math.max(0, Math.round(full * open)));
            setAlpha(1f);
            float fade = LoxyMotion.progress(open, 0.4f, 1f);
            for (int i = 0; i < getChildCount(); i++) {
                View c = getChildAt(i);
                c.setAlpha(fade);
                c.setTranslationY(-6f * mDensity * (1f - fade));
            }
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            canvas.save();
            canvas.clipRect(0, 0, getWidth(), getHeight());
            super.dispatchDraw(canvas);
            canvas.restore();
        }
    }

}
