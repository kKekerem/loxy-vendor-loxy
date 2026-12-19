/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.util.AttributeSet;
import android.view.Choreographer;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;

/**
 * Pull to refresh (item 161.24, "çekip yenileme kontrolü"): wraps one scrolling view. Pulled down at its top, the
 * content follows the finger with growing resistance and the reference's eight-petal indicator draws itself petal
 * by petal over the gap; past the point (a tick of haptics there) it is complete, and on release it spins while
 * the host refreshes ({@link Dinleyici#yenile}); when the host says it is done the content springs back up and the
 * indicator goes.
 *
 * <p>Nothing here runs on a timer: the pull and the return are springs, the spin is per frame while refreshing.
 * Screen readers get a "Yenile" action on the container.
 */
public class ParcaYenilemeKabi extends FrameLayout {

    public interface Dinleyici {
        /** Refresh; call [bitti] (on the main thread) when finished. */
        void yenile(Runnable bitti);
    }

    private final float d;
    private final int mSlop;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final LoxySpringValue mCekme;
    private Dinleyici mDinleyici;
    private Boolean mKoyuZorla;
    private float mIlkY;
    private float mIlkX;
    private boolean mCekiyor;
    private boolean mYenileniyor;
    private boolean mEsikGecildi;
    private float mDonme;
    private long mSonKare;
    private final Choreographer.FrameCallback mDondur = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long t) {
            if (!mYenileniyor && mCekme.value() < 1f) return;
            if (mSonKare != 0) mDonme = (mDonme + (t - mSonKare) / 1e9f * 1.25f) % 1f;
            mSonKare = t;
            invalidate();
            Choreographer.getInstance().postFrameCallback(this);
        }
    };

    public ParcaYenilemeKabi(Context c) {
        this(c, null);
    }

    public ParcaYenilemeKabi(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        mSlop = ViewConfiguration.get(c).getScaledTouchSlop();
        setWillNotDraw(false);
        mCekme = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SMOOTH), (v, h, s) -> {
            View ic = icerik();
            if (ic != null) ic.setTranslationY(v);
            invalidate();
        });
    }

    public ParcaYenilemeKabi dinleyici(Dinleyici l) {
        mDinleyici = l;
        return this;
    }

    public ParcaYenilemeKabi koyu(Boolean k) {
        mKoyuZorla = k;
        invalidate();
        return this;
    }

    public boolean yenileniyor() {
        return mYenileniyor;
    }

    /** Starts a refresh as if pulled (the content moves down, the indicator spins). */
    public void yenile() {
        if (mYenileniyor) return;
        mYenileniyor = true;
        mCekme.animateTo(tutma());
        mSonKare = 0;
        Choreographer.getInstance().postFrameCallback(mDondur);
        announceForAccessibility("Yenileniyor");
        if (mDinleyici != null) {
            mDinleyici.yenile(this::bitti);
        } else {
            bitti();
        }
    }

    private void bitti() {
        if (!mYenileniyor) return;
        mYenileniyor = false;
        mCekme.animateTo(0f);
        Choreographer.getInstance().removeFrameCallback(mDondur);
        invalidate();
    }

    private View icerik() {
        return getChildCount() > 0 ? getChildAt(0) : null;
    }

    private float esik() {
        return 80 * d;
    }

    private float tutma() {
        return 56 * d;
    }

    /** The finger's distance turned into the content's offset (more resistance the further it goes). */
    private static float direnc(float dy, float sinir) {
        if (dy <= 0) return 0f;
        return sinir * (1f - 1f / (dy / sinir * 0.55f + 1f));
    }

    // ------------------------------------------------------------------ touch

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        View ic = icerik();
        if (ic == null || mYenileniyor) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mIlkY = e.getY();
                mIlkX = e.getX();
                mCekiyor = false;
                return false;
            case MotionEvent.ACTION_MOVE: {
                float dy = e.getY() - mIlkY;
                float dx = Math.abs(e.getX() - mIlkX);
                if (dy > mSlop && dy > dx && !ic.canScrollVertically(-1)) {
                    mCekiyor = true;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    mIlkY = e.getY();
                    mEsikGecildi = false;
                    return true;
                }
                return false;
            }
            default:
                return false;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!mCekiyor) return super.onTouchEvent(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_MOVE: {
                float y = direnc(e.getY() - mIlkY, 220 * d);
                mCekme.snapTo(y);
                boolean gecti = y >= esik();
                if (gecti != mEsikGecildi) {
                    mEsikGecildi = gecti;
                    performHapticFeedback(gecti ? HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE
                            : HapticFeedbackConstants.GESTURE_THRESHOLD_DEACTIVATE);
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                mCekiyor = false;
                if (mEsikGecildi && e.getActionMasked() == MotionEvent.ACTION_UP) {
                    yenile();
                } else {
                    mCekme.animateTo(0f);
                }
                return true;
            default:
                return true;
        }
    }

    // ------------------------------------------------------------------ drawing

    private boolean koyu() {
        if (mKoyuZorla != null) return mKoyuZorla;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    @Override
    protected void dispatchDraw(Canvas c) {
        super.dispatchDraw(c);
        float y = mCekme.value();
        if (y < 1f) return;
        int renk = LoxyColors.ramp(koyu()).labelSecondary;
        float cx = getWidth() / 2f;
        float cy = y / 2f + 4 * d;
        float r = 13 * d;
        // while pulling: petals appear one by one; refreshing: they turn
        float tam = Math.min(1f, y / esik());
        int gorunen = mYenileniyor ? 8 : (int) Math.floor(tam * 8f + 0.001f);
        float olcek = mYenileniyor ? 1f : 0.7f + 0.3f * tam;
        mBoya.setStrokeCap(Paint.Cap.ROUND);
        mBoya.setStrokeWidth(r * 0.22f * olcek);
        mBoya.setStyle(Paint.Style.STROKE);
        int bas = (int) Math.floor(mDonme * 8f);
        for (int i = 0; i < gorunen; i++) {
            float a;
            if (mYenileniyor) {
                int yas = (i - bas + 8) % 8;
                a = 1f - yas / 8f * 0.75f;
            } else {
                a = 0.35f + 0.65f * tam;
            }
            mBoya.setColor((renk & 0x00FFFFFF) | (Math.round(((renk >>> 24) & 0xFF) * a) << 24));
            double ang = Math.PI * 2 * i / 8 - Math.PI / 2;
            float ir = r * 0.45f * olcek;
            float or = r * 0.95f * olcek;
            c.drawLine(cx + (float) Math.cos(ang) * ir, cy + (float) Math.sin(ang) * ir,
                    cx + (float) Math.cos(ang) * or, cy + (float) Math.sin(ang) * or, mBoya);
        }
        mBoya.setStyle(Paint.Style.FILL);
    }

    // ------------------------------------------------------------------ accessibility

    private static final int YENILE_KIMLIGI = View.generateViewId();

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (!mYenileniyor) info.addAction(new AccessibilityNodeInfo.AccessibilityAction(YENILE_KIMLIGI, "Yenile"));
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle args) {
        if (action == YENILE_KIMLIGI) {
            yenile();
            return true;
        }
        return super.performAccessibilityAction(action, args);
    }

    @Override
    protected void onDetachedFromWindow() {
        Choreographer.getInstance().removeFrameCallback(mDondur);
        mCekme.stop();
        super.onDetachedFromWindow();
    }
}
