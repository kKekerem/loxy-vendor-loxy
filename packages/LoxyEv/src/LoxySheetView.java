/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;

/**
 * Bottom sheet drawn by hand (items 151 / 153; e.g. the Home Screen "Özelleştir" sheet, the Control Center
 * detail panels, the lock screen gallery editor).
 *
 * <ul>
 *   <li>Detents as fractions of the container height (default: medium 0.5 and large 0.92), or fit-to-content.</li>
 *   <li>Interactive drag from anywhere on the sheet; scrollable content hands the gesture over when it is scrolled
 *       to its top (nested scrolling parent), the same way the reference system does it.</li>
 *   <li>Release picks the detent nearest to the projected end of the fling and settles on {@link LoxyMotion#SHEET}
 *       with the gesture's velocity; above the top detent the sheet rubber-bands.</li>
 *   <li>Pull below the lowest detent far or fast enough and it dismisses (unless {@link #setDismissible} false, then
 *       it rubber-bands back and gives a firm tick).</li>
 *   <li>Thick material with 38 dp superellipse top corners, a grabber, a dimming scrim that follows the position,
 *       a soft shadow above the edge; follows the keyboard (IME insets) and the navigation bar inset.</li>
 *   <li>Accessibility: pane title, a "dismiss" action, focus moves into the sheet when it opens.</li>
 * </ul>
 */
public class LoxySheetView extends FrameLayout {

    public interface Listener {
        default void onDetentChanged(LoxySheetView sheet, int index) { }

        /** 0 = hidden .. 1 = at the top detent; for hosts that recede their own content behind the sheet. */
        default void onProgress(LoxySheetView sheet, float progress) { }

        default void onDismissed(LoxySheetView sheet) { }
    }

    private static final float DISMISS_DISTANCE_FRACTION = 0.25f;
    private static final float DISMISS_VELOCITY_DP = 1100f;

    private final float mDensity;
    private final int mTouchSlop;
    private final float mMaxVelocity;
    private final Paint mScrim = new Paint();
    private final Paint mGrabber = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private final FrameLayout mSheet;
    private final LoxyGlass.GlassDrawable mGlass;
    private final LoxyMotion.Tracker mTracker = new LoxyMotion.Tracker();
    private final LoxySpringValue mPos; // top of the sheet, px from the container top
    private LoxyGlass.Style mStyle;
    private Listener mListener;
    private float[] mDetents = {0.5f, 0.92f};
    private boolean mFitContent;
    private boolean mDismissible = true;
    private boolean mShowGrabber = true;
    private int mDetent;
    private boolean mDragging;
    private boolean mNestedDragging;
    private float mDownY;
    private float mDownPos;
    private boolean mDismissing;
    private int mImeBottom;
    private int mNavBottom;
    private float mScrimMax = 0.32f;
    private CharSequence mTitle;

    public LoxySheetView(Context context) {
        super(context);
        mDensity = getResources().getDisplayMetrics().density;
        ViewConfiguration vc = ViewConfiguration.get(context);
        mTouchSlop = vc.getScaledTouchSlop();
        mMaxVelocity = vc.getScaledMaximumFlingVelocity();
        mStyle = LoxyGlass.forSurface(context, LoxyMaterial.SHEET);
        mGlass = new LoxyGlass.GlassDrawable(mStyle, mDensity);
        mGlass.setRounded(38f * mDensity, LoxySquircle.N_CARD, LoxySquircle.CORNER_TOP);
        mSheet = new FrameLayout(context) {
            @Override
            protected void dispatchDraw(Canvas canvas) {
                super.dispatchDraw(canvas);
                if (mShowGrabber) drawGrabber(canvas, getWidth());
            }
        };
        mSheet.setBackground(mGlass);
        mSheet.setClipToOutline(true);
        mSheet.setPadding(0, Math.round(20 * mDensity), 0, 0);
        mSheet.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        addView(mSheet, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.TOP));
        mPos = new LoxySpringValue(Float.MAX_VALUE, LoxyMotion.SHEET, (v, vel, settled) -> {
            applyPosition();
            if (settled && mDismissing) finishDismiss();
        });
        setWillNotDraw(false);
        setClickable(true);
        setOnApplyWindowInsetsListener((v, insets) -> {
            Insets ime = insets.getInsets(WindowInsets.Type.ime());
            Insets nav = insets.getInsets(WindowInsets.Type.navigationBars());
            mImeBottom = ime.bottom;
            mNavBottom = nav.bottom;
            mSheet.setPadding(0, mSheet.getPaddingTop(), 0, Math.max(mNavBottom, mImeBottom));
            if (isLaidOut() && !mDragging) mPos.animateTo(detentTop(mDetent));
            return insets;
        });
    }

    // ------------------------------------------------------------------ API

    /** Puts [content] in the sheet. */
    public void setContent(View content) {
        mSheet.removeAllViews();
        mSheet.addView(content, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    public void setListener(Listener l) {
        mListener = l;
    }

    /** Detents as fractions of the container height, ascending (e.g. 0.5f, 0.92f). */
    public void setDetents(float... fractions) {
        mDetents = fractions.clone();
        java.util.Arrays.sort(mDetents);
        mFitContent = false;
        mDetent = Math.min(mDetent, mDetents.length - 1);
    }

    /** One detent that fits the content's measured height (capped at 92 %). */
    public void setFitToContent() {
        mFitContent = true;
        mDetents = new float[] {1f};
        mDetent = 0;
    }

    public void setDismissible(boolean dismissible) {
        mDismissible = dismissible;
    }

    public void setGrabberVisible(boolean visible) {
        mShowGrabber = visible;
        mSheet.invalidate();
    }

    public void setScrimAlpha(float maxAlpha) {
        mScrimMax = maxAlpha;
        invalidate();
    }

    public void setMaterial(LoxyGlass.Style style) {
        mStyle = style;
        mGlass.setStyle(style);
        mSheet.invalidate();
    }

    public void setTitle(CharSequence title) {
        mTitle = title;
        mSheet.setAccessibilityPaneTitle(title);
    }

    /** Adds the sheet to [root] (match parent) and springs it up to detent [index]. */
    public void show(ViewGroup root, int index) {
        if (getParent() == null) {
            root.addView(this, new ViewGroup.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        }
        mDismissing = false;
        mDetent = Math.max(0, Math.min(mDetents.length - 1, index));
        post(() -> {
            mPos.snapTo(getHeight());
            mPos.setSpring(LoxyMotion.SHEET);
            mPos.animateTo(detentTop(mDetent));
            mSheet.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED);
        });
    }

    public void dismiss() {
        if (mDismissing) return;
        mDismissing = true;
        mPos.setSpring(LoxyMotion.SMOOTH);
        mPos.animateTo(getHeight() + 24f * mDensity);
    }

    public void moveToDetent(int index) {
        int i = Math.max(0, Math.min(mDetents.length - 1, index));
        if (i != mDetent) {
            mDetent = i;
            if (mListener != null) mListener.onDetentChanged(this, i);
        }
        mPos.setSpring(LoxyMotion.SHEET);
        mPos.animateTo(detentTop(i));
    }

    public int getDetent() {
        return mDetent;
    }

    public View getSheet() {
        return mSheet;
    }

    // ------------------------------------------------------------------ geometry

    private float maxSheetHeight() {
        return getHeight() * 0.92f;
    }

    private float detentTop(int index) {
        float h = getHeight();
        float sheetH;
        if (mFitContent) {
            sheetH = Math.min(maxSheetHeight(), mSheet.getMeasuredHeight());
        } else {
            sheetH = h * mDetents[index];
        }
        return Math.max(h - maxSheetHeight(), h - sheetH - mImeBottom * 0f);
    }

    private float topLimit() {
        return detentTop(mDetents.length - 1);
    }

    private float bottomDetentTop() {
        return detentTop(0);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        int h = MeasureSpec.getSize(heightMeasureSpec);
        int w = MeasureSpec.getSize(widthMeasureSpec);
        int sheetH = mFitContent ? Math.round(Math.min(h * 0.92f, mSheet.getMeasuredHeight()))
                : Math.round(h * 0.92f);
        mSheet.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                mFitContent ? MeasureSpec.makeMeasureSpec(Math.round(h * 0.92f), MeasureSpec.AT_MOST)
                        : MeasureSpec.makeMeasureSpec(sheetH, MeasureSpec.EXACTLY));
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (mPos.value() == Float.MAX_VALUE) mPos.snapTo(bottom - top);
        applyPosition();
    }

    private void applyPosition() {
        float y = mPos.value();
        if (y == Float.MAX_VALUE) return;
        mSheet.setTranslationY(y);
        float p = progress();
        if (mListener != null) mListener.onProgress(this, p);
        invalidate();
    }

    /** 0 when hidden below the screen, 1 at the top detent. */
    private float progress() {
        float h = getHeight();
        float top = topLimit();
        return LoxyMotion.progress(h - mPos.value(), 0f, Math.max(1f, h - top));
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void onDraw(Canvas canvas) {
        float p = Math.min(1f, progress() / Math.max(0.01f, scrimFullAt()));
        int a = Math.round(255f * mScrimMax * Math.max(0f, Math.min(1f, p)));
        if (a > 0) {
            mScrim.setColor(Color.argb(a, 0, 0, 0));
            canvas.drawRect(0f, 0f, getWidth(), getHeight(), mScrim);
        }
    }

    /** The scrim reaches full strength at the lowest detent. */
    private float scrimFullAt() {
        float h = getHeight();
        return LoxyMotion.progress(h - bottomDetentTop(), 0f, Math.max(1f, h - topLimit()));
    }

    private void drawGrabber(Canvas c, int width) {
        float w = 36f * mDensity;
        float h = 5f * mDensity;
        float top = 6f * mDensity;
        mRect.set(width / 2f - w / 2f, top, width / 2f + w / 2f, top + h);
        mGrabber.setColor(mStyle.dark ? 0x59FFFFFF : 0x33000000);
        LoxySquircle.draw(c, mRect, h / 2f, mGrabber);
    }

    // ------------------------------------------------------------------ touch

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mTracker.down(e);
                mDownY = e.getRawY();
                mDownPos = mPos.value();
                mDragging = false;
                return false;
            case MotionEvent.ACTION_MOVE:
                mTracker.move(e);
                float dy = e.getRawY() - mDownY;
                if (Math.abs(dy) > mTouchSlop && insideSheet(e) && !childCanScroll(dy)) {
                    startDrag();
                    return true;
                }
                return false;
            default:
                return false;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mTracker.down(e);
                mDownY = e.getRawY();
                mDownPos = mPos.value();
                if (!insideSheet(e)) {
                    // tap on the scrim: dismiss on release
                    return true;
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                mTracker.move(e);
                if (!mDragging && Math.abs(e.getRawY() - mDownY) > mTouchSlop) startDrag();
                if (mDragging) dragTo(mDownPos + (e.getRawY() - mDownY));
                return true;
            case MotionEvent.ACTION_UP:
                mTracker.move(e);
                if (mDragging) {
                    release(mTracker.velocity(mMaxVelocity)[1]);
                } else if (!insideSheet(e)) {
                    if (mDismissible) dismiss();
                    else LoxyHaptics.reject(this);
                }
                mTracker.recycle();
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (mDragging) release(0f);
                mTracker.recycle();
                return true;
            default:
                return true;
        }
    }

    private boolean insideSheet(MotionEvent e) {
        return e.getY() >= mPos.value();
    }

    private boolean childCanScroll(float dy) {
        View child = mSheet.getChildCount() > 0 ? mSheet.getChildAt(0) : null;
        if (child == null) return false;
        // Pulling down while the content is not at its top scrolls the content; pushing up while the sheet is not at
        // its top moves the sheet first.
        if (dy > 0) return canScrollUp(child);
        return mPos.value() <= topLimit() + 0.5f && canScrollDown(child);
    }

    private static boolean canScrollUp(View v) {
        if (v.canScrollVertically(-1)) return true;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                if (canScrollUp(g.getChildAt(i))) return true;
            }
        }
        return false;
    }

    private static boolean canScrollDown(View v) {
        if (v.canScrollVertically(1)) return true;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                if (canScrollDown(g.getChildAt(i))) return true;
            }
        }
        return false;
    }

    private void startDrag() {
        mDragging = true;
        mPos.stop();
        getParent().requestDisallowInterceptTouchEvent(true);
    }

    private void dragTo(float y) {
        float top = topLimit();
        float bottomLimit = mDismissible ? getHeight() : bottomDetentTop();
        float shown = LoxyMotion.rubberClamp(y, top, bottomLimit, getHeight() - top);
        mPos.snapTo(shown);
        applyPosition();
    }

    private void release(float velocityY) {
        mDragging = false;
        float y = mPos.value();
        float low = bottomDetentTop();
        float pulled = y - low;
        boolean fastDown = velocityY > DISMISS_VELOCITY_DP * mDensity;
        if (pulled > 0f && (pulled > (getHeight() - low) * DISMISS_DISTANCE_FRACTION || fastDown)) {
            if (mDismissible) {
                mPos.kick(velocityY);
                dismiss();
                return;
            }
            LoxyHaptics.edge(this);
        }
        float[] tops = new float[mDetents.length];
        for (int i = 0; i < tops.length; i++) tops[i] = detentTop(i);
        // detent tops descend with the index; nearestDetent wants ascending positions
        float[] asc = new float[tops.length];
        for (int i = 0; i < tops.length; i++) asc[i] = tops[tops.length - 1 - i];
        int ascIndex = LoxyMotion.nearestDetent(y, velocityY, asc);
        int index = tops.length - 1 - ascIndex;
        if (index != mDetent) {
            mDetent = index;
            LoxyHaptics.tick(this);
            if (mListener != null) mListener.onDetentChanged(this, index);
        }
        mPos.setSpring(LoxyMotion.SHEET);
        mPos.kick(velocityY);
        mPos.animateTo(tops[index]);
    }

    private void finishDismiss() {
        mDismissing = false;
        ViewGroup parent = (ViewGroup) getParent();
        if (parent != null) parent.removeView(this);
        if (mListener != null) mListener.onDismissed(this);
    }

    // ------------------------------------------------------------------ nested scrolling

    @Override
    public boolean onStartNestedScroll(View child, View target, int axes) {
        return (axes & SCROLL_AXIS_VERTICAL) != 0;
    }

    @Override
    public void onNestedScrollAccepted(View child, View target, int axes) {
        super.onNestedScrollAccepted(child, target, axes);
        mNestedDragging = false;
        mPos.stop();
    }

    @Override
    public void onNestedPreScroll(View target, int dx, int dy, int[] consumed) {
        // Scrolling up (dy > 0) while the sheet is below its top: the sheet takes it first.
        if (dy > 0 && mPos.value() > topLimit() + 0.5f) {
            float next = Math.max(topLimit(), mPos.value() - dy);
            consumed[1] = Math.round(mPos.value() - next);
            mPos.snapTo(next);
            mNestedDragging = true;
            applyPosition();
        }
    }

    @Override
    public void onNestedScroll(View target, int dxConsumed, int dyConsumed, int dxUnconsumed, int dyUnconsumed) {
        // The content reached its top and the finger keeps pulling down: move the sheet.
        if (dyUnconsumed < 0) {
            dragTo(mPos.value() - dyUnconsumed);
            mNestedDragging = true;
        }
    }

    @Override
    public boolean onNestedPreFling(View target, float velocityX, float velocityY) {
        if (mNestedDragging) {
            release(-velocityY);
            mNestedDragging = false;
            return true;
        }
        return false;
    }

    @Override
    public void onStopNestedScroll(View child) {
        super.onStopNestedScroll(child);
        if (mNestedDragging) {
            release(0f);
            mNestedDragging = false;
        }
    }

    // ------------------------------------------------------------------ accessibility

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (mDismissible) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_DISMISS);
        if (mTitle != null) info.setPaneTitle(mTitle);
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle arguments) {
        if (action == AccessibilityNodeInfo.ACTION_DISMISS && mDismissible) {
            dismiss();
            return true;
        }
        return super.performAccessibilityAction(action, arguments);
    }

    @Override
    protected void onDetachedFromWindow() {
        mPos.stop();
        mTracker.recycle();
        super.onDetachedFromWindow();
    }
}
