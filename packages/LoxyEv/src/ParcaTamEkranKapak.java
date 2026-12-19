/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.accessibility.AccessibilityEvent;
import android.widget.FrameLayout;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;

/**
 * Full-screen cover (item 159.5, "Tam ekran kapak"): a page that rises over everything from the bottom edge and
 * fills the screen — a camera, a player, an editor — with no detents and nothing showing behind.
 *
 * <p>It rises on the sheet spring; its top corners stay rounded with the display's own radius the whole way (nothing
 * square in Loxy). It closes with {@link #kapat}, the back key, or a downward drag that starts in its top band (the content
 * keeps its own scrolling): the cover follows the finger and a flick or half the height sends it down with the
 * finger's speed.
 */
public class ParcaTamEkranKapak extends FrameLayout {

    public interface Dinleyici {
        default void kapandi(ParcaTamEkranKapak k) {
        }
    }

    private final float d;
    private final int mSlop;
    private final LoxySpringValue mY;
    private final Paint mZemin = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float mDownY;
    private float mY0;
    private boolean mSurukle;
    private VelocityTracker mHiz;
    private float mEkranKosesi;
    private boolean mKapaniyor;
    private Boolean mKoyu;
    private Dinleyici mDinleyici;

    public ParcaTamEkranKapak(Context c) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        mSlop = ViewConfiguration.get(c).getScaledTouchSlop();
        mEkranKosesi = 40 * d;
        mY = new LoxySpringValue(1f, ParcaYay.uygun(c, ParcaYay.SAYFA), (v, h, s) -> {
            setTranslationY(getHeight() * Math.max(0f, v));
            invalidateOutline();
            if (s && mKapaniyor && v >= 0.999f) kaldir();
        });
        setWillNotDraw(false);
        setClipToOutline(true);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight() + Math.round(mEkranKosesi), mEkranKosesi);
            }
        });
        setFocusableInTouchMode(true);
        setClickable(true);
    }

    /** Shows [icerik] as a full-screen cover inside [kok] (the activity's content frame). */
    public static ParcaTamEkranKapak goster(ViewGroup kok, View icerik) {
        ParcaTamEkranKapak k = new ParcaTamEkranKapak(kok.getContext());
        k.addView(icerik, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        kok.addView(k, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        k.setTranslationY(kok.getHeight() > 0 ? kok.getHeight() : 10000);
        k.post(() -> {
            k.mY.snapTo(1f);
            k.mY.animateTo(0f);
            k.requestFocus();
            k.sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
        });
        return k;
    }

    public ParcaTamEkranKapak dinleyici(Dinleyici l) {
        mDinleyici = l;
        return this;
    }

    /** The display's corner radius in px (the cover's corners are concentric with it). */
    public ParcaTamEkranKapak ekranKosesi(float px) {
        mEkranKosesi = px;
        invalidateOutline();
        return this;
    }

    public ParcaTamEkranKapak koyu(Boolean k) {
        mKoyu = k;
        invalidate();
        return this;
    }

    public void kapat() {
        if (mKapaniyor) return;
        mKapaniyor = true;
        mY.animateTo(1f);
    }

    private void kaldir() {
        if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
        if (mDinleyici != null) mDinleyici.kapandi(this);
    }

    private boolean koyu() {
        if (mKoyu != null) return mKoyu;
        int m = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return m == Configuration.UI_MODE_NIGHT_YES;
    }

    @Override
    protected void onDraw(Canvas c) {
        mZemin.setColor(LoxyColors.ramp(koyu()).background);
        c.drawRect(0, 0, getWidth(), getHeight(), mZemin);
        // the grabber says it can be pulled down
        mZemin.setColor(koyu() ? 0x66FFFFFF : 0x40000000);
        float w = 36 * d;
        com.loxy.common.LoxySquircle.draw(c, getWidth() / 2f - w / 2f, 6 * d, getWidth() / 2f + w / 2f, 11 * d,
                2.5f * d, mZemin);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (e.getAction() == KeyEvent.ACTION_UP) kapat();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    // ------------------------------------------------------------------ pulling it down

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDownY = e.getRawY();
                mY0 = mY.value();
                mSurukle = false;
                if (mHiz != null) mHiz.recycle();
                mHiz = VelocityTracker.obtain();
                mHiz.addMovement(e);
                return false;
            case MotionEvent.ACTION_MOVE:
                if (mHiz != null) mHiz.addMovement(e);
                // only from the top band, so the content's own scrolling is left alone
                if (e.getY() - (e.getRawY() - mDownY) < 72 * d && e.getRawY() - mDownY > mSlop) {
                    mSurukle = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                }
                return false;
            default:
                return false;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (mHiz == null) mHiz = VelocityTracker.obtain();
        mHiz.addMovement(e);
        float h = Math.max(1f, getHeight());
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDownY = e.getRawY();
                mY0 = mY.value();
                return e.getY() < 72 * d;
            case MotionEvent.ACTION_MOVE: {
                float dy = e.getRawY() - mDownY;
                if (!mSurukle && dy > mSlop) mSurukle = true;
                if (mSurukle) mY.snapTo(Math.max(0f, mY0 + dy / h));
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                mHiz.computeCurrentVelocity(1000);
                float v = mHiz.getYVelocity() / h;
                mHiz.recycle();
                mHiz = null;
                if (mSurukle && e.getActionMasked() == MotionEvent.ACTION_UP && (v > 1.2f || mY.value() > 0.5f)) {
                    mKapaniyor = true;
                    mY.kick(Math.max(0f, v));
                    mY.animateTo(1f);
                } else {
                    mY.kick(Math.min(0f, v));
                    mY.animateTo(0f);
                }
                mSurukle = false;
                return true;
            }
            default:
                return true;
        }
    }
}
