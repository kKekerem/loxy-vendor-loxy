/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxyHaptics;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

/**
 * One key of a keypad (403): the button family's body, round, with the lit edge line. It grows under the finger on the
 * press spring, lets go when the finger slides off and takes hold again when it comes back.
 *
 * <p>Always inside a {@link ParcaTusTakimi}, which also makes the keys around the finger give way a little.
 */
public class ParcaTus extends View {

    public enum Rol {
        /** A digit: the plain tone. */
        RAKAM,
        /** Clear, brackets, a function: one step lighter. */
        ISLEV,
        /** An operation: filled with the accent; turned over (a white or an ink body) while it waits for its number. */
        ISLEM,
        /** The one key that finishes: filled with the accent. */
        SONUC
    }

    private final float mDensity;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mText = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mCizim = new RectF();
    private final LoxySpringValue mBasili;
    private final LoxySpringValue mEtkin;
    private final int mSlop;
    private Rol mRol = Rol.RAKAM;
    private Boolean mKoyuZorla;
    private String mYazi = "";
    private char mIsaret;
    private ParcaSembol mSembol;
    private boolean mUstunde;
    private boolean mUzunOldu;
    private Runnable mUzun;
    private final Runnable mUzunBekle = () -> {
        if (mUzun == null || !mUstunde) return;
        mUzunOldu = true;
        LoxyHaptics.longPress(this);
        mUzun.run();
    };

    public ParcaTus(Context context, Rol rol) {
        super(context);
        mDensity = getResources().getDisplayMetrics().density;
        mSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        mRol = rol;
        mText.setTextAlign(Paint.Align.CENTER);
        mBasili = new LoxySpringValue(0f, ParcaYay.uygun(context, ParcaYay.BASMA), (v, vel, s) -> {
            invalidate();
            if (getParent() instanceof ParcaTusTakimi) ((ParcaTusTakimi) getParent()).kipirdadi();
        });
        mEtkin = new LoxySpringValue(0f, ParcaYay.uygun(context, ParcaYay.DENETIM), (v, vel, s) -> invalidate());
        setClickable(true);
        setFocusable(true);
    }

    /** The label ("7", "sin"); a superscript part follows "^" ("x^2", "10^x"). */
    public ParcaTus yazi(String y) {
        mYazi = y;
        if (getContentDescription() == null) setContentDescription(y.replace("^", " "));
        return this;
    }

    /** A drawn arithmetic sign: + − × ÷ = . Drawn, not written, so all five have one weight and one centre. */
    public ParcaTus isaret(char c) {
        mIsaret = c;
        return this;
    }

    public ParcaTus sembol(int id) {
        mSembol = ParcaSembol.of(id).optik();
        return this;
    }

    /** What the screen reader says. */
    public ParcaTus okunus(String s) {
        setContentDescription(s);
        return this;
    }

    public ParcaTus koyu(Boolean k) {
        mKoyuZorla = k;
        invalidate();
        return this;
    }

    public ParcaTus basinca(Runnable r) {
        setOnClickListener(v -> r.run());
        return this;
    }

    /** Held down: runs once, and the release then does nothing. */
    public ParcaTus basiliTutunca(Runnable r) {
        mUzun = r;
        return this;
    }

    /** The operation that waits for its number is lit until the number begins. */
    public void setEtkin(boolean e) {
        if (isSelected() == e) return;
        setSelected(e);
        mEtkin.animateTo(e ? 1f : 0f);
    }

    /** For still pictures: how far the key is pressed. */
    public void resimde(float basili, boolean etkin) {
        mBasili.snapTo(basili);
        mEtkin.snapTo(etkin ? 1f : 0f);
    }

    float basili() {
        return mBasili.value();
    }

    // ------------------------------------------------------------------ drawing

    private boolean koyu() {
        if (mKoyuZorla != null) return mKoyuZorla;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    private int govdeRengi(boolean koyu, int vurgu) {
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        switch (mRol) {
            case SONUC:
                return vurgu;
            case ISLEM:
                return LoxyColors.mix(vurgu, bekleyen(koyu), sinirla(mEtkin.value()));
            case ISLEV:
                return koyu ? LoxyColors.mix(ramp.raised, 0xFFFFFFFF, 0.13f)
                        : LoxyColors.mix(ramp.groupedBackground, 0xFF000000, 0.075f);
            default:
                return koyu ? LoxyColors.mix(ramp.raised, 0xFF000000, 0.12f) : 0xFFFFFFFF;
        }
    }

    /** The body of an operation that waits for its number: the opposite of the page, so it is seen among the coloured ones. */
    private static int bekleyen(boolean koyu) {
        return koyu ? 0xFFFFFFFF : 0xFF1C1C1E;
    }

    private int yaziRengi(boolean koyu, int vurgu) {
        switch (mRol) {
            case SONUC:
                return LoxyColors.onColor(vurgu);
            case ISLEM:
                return LoxyColors.mix(LoxyColors.onColor(vurgu), koyu ? vurgu : 0xFFFFFFFF, sinirla(mEtkin.value()));
            default:
                return LoxyColors.ramp(koyu).labelPrimary;
        }
    }

    private static float sinirla(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    @Override
    protected void onDraw(Canvas c) {
        final boolean koyu = koyu();
        final int vurgu = ParcaVurgu.renk(getContext());
        final float b = Math.max(0f, Math.min(1.2f, mBasili.value()));
        final float k = 1f + ParcaYay.Sisme.DUGME * b * ParcaYay.sismeCarpani(getContext());
        final float cx = getWidth() / 2f;
        final float cy = getHeight() / 2f;
        final float w = getWidth() * k / 2f;
        final float h = getHeight() * k / 2f;
        mCizim.set(cx - w, cy - h, cx + w, cy + h);
        final float r = Math.min(w, h);
        // A dark key gets lighter under the finger, every other one a little deeper: both are seen at once.
        boolean karanlik = koyu && mRol != Rol.SONUC && mRol != Rol.ISLEM;
        mPaint.setColor(LoxyColors.mix(govdeRengi(koyu, vurgu), karanlik ? 0xFFFFFFFF : 0xFF000000,
                (karanlik ? 0.17f : 0.12f) * Math.min(1f, b)));
        ParcaKenar.govde(c, mCizim, r, mPaint, koyu, mDensity);
        icerik(c, cx, cy, Math.min(getWidth(), getHeight()) * k, yaziRengi(koyu, vurgu));
        if (isFocused() && !isInTouchMode()) {
            mPaint.setStyle(Paint.Style.STROKE);
            mPaint.setStrokeWidth(2f * mDensity);
            mPaint.setColor(vurgu);
            mCizim.inset(3f * mDensity, 3f * mDensity);
            LoxySquircle.draw(c, mCizim, Math.min(mCizim.width(), mCizim.height()) / 2f, mPaint);
            mPaint.setStyle(Paint.Style.FILL);
        }
    }

    private void icerik(Canvas c, float cx, float cy, float boy, int renk) {
        if (mSembol != null) {
            int g = Math.round(boy * 0.39f / 2f);
            mSembol.setTint(renk);
            mSembol.setBounds(Math.round(cx) - g, Math.round(cy) - g, Math.round(cx) + g, Math.round(cy) + g);
            mSembol.draw(c);
            return;
        }
        if (mIsaret != 0) {
            isaretCiz(c, cx, cy, boy, renk);
            return;
        }
        int us = mYazi.indexOf('^');
        String ana = us < 0 ? mYazi : mYazi.substring(0, us);
        boolean harfli = ana.length() > 1 && Character.isLetter(ana.charAt(0));
        float yazi = boy * (mRol == Rol.RAKAM ? 0.40f : harfli ? 0.335f : 0.36f);
        mText.setTypeface(ParcaYazi.yuz(mRol == Rol.RAKAM ? 400 : 500));
        mText.setTextSize(yazi);
        mText.setColor(renk);
        float taban = cy + 0.35f * yazi; // centred by the digits' own height, not by the line's
        if (us < 0) {
            c.drawText(ana, cx, taban, mText);
            return;
        }
        String ust = mYazi.substring(us + 1);
        float wa = mText.measureText(ana);
        mText.setTextSize(yazi * 0.62f);
        float wu = mText.measureText(ust);
        c.drawText(ust, cx - (wa + wu) / 2f + wa + wu / 2f, taban - yazi * 0.36f, mText);
        mText.setTextSize(yazi);
        c.drawText(ana, cx - (wa + wu) / 2f + wa / 2f, taban, mText);
    }

    private void isaretCiz(Canvas c, float cx, float cy, float boy, int renk) {
        final float u = boy * 0.128f; // half a stroke's length
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setStrokeCap(Paint.Cap.ROUND);
        mPaint.setStrokeWidth(boy * 0.034f);
        mPaint.setColor(renk);
        switch (mIsaret) {
            case '+':
                c.drawLine(cx - u, cy, cx + u, cy, mPaint);
                c.drawLine(cx, cy - u, cx, cy + u, mPaint);
                break;
            case '×': {
                float d = u * 0.76f;
                c.drawLine(cx - d, cy - d, cx + d, cy + d, mPaint);
                c.drawLine(cx - d, cy + d, cx + d, cy - d, mPaint);
                break;
            }
            case '=':
                c.drawLine(cx - u, cy - u * 0.42f, cx + u, cy - u * 0.42f, mPaint);
                c.drawLine(cx - u, cy + u * 0.42f, cx + u, cy + u * 0.42f, mPaint);
                break;
            case '÷':
                c.drawLine(cx - u, cy, cx + u, cy, mPaint);
                mPaint.setStyle(Paint.Style.FILL);
                c.drawCircle(cx, cy - u * 0.78f, boy * 0.026f, mPaint);
                c.drawCircle(cx, cy + u * 0.78f, boy * 0.026f, mPaint);
                break;
            default:
                c.drawLine(cx - u, cy, cx + u, cy, mPaint);
        }
        mPaint.setStyle(Paint.Style.FILL);
    }

    // ------------------------------------------------------------------ touch

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mUstunde = true;
                mUzunOldu = false;
                tut();
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                if (mUzun != null) postDelayed(mUzunBekle, ViewConfiguration.getLongPressTimeout());
                return true;
            case MotionEvent.ACTION_MOVE: {
                boolean ustunde = e.getX() > -mSlop && e.getY() > -mSlop && e.getX() < getWidth() + mSlop
                        && e.getY() < getHeight() + mSlop;
                if (ustunde == mUstunde) return true;
                mUstunde = ustunde;
                if (ustunde) {
                    tut();
                } else {
                    birak();
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
                birak();
                if (mUstunde && !mUzunOldu) performClick();
                mUstunde = false;
                return true;
            case MotionEvent.ACTION_CANCEL:
                birak();
                mUstunde = false;
                return true;
            default:
                return true;
        }
    }

    private void tut() {
        // even the shortest tap is seen: the spring starts with a push
        mBasili.kick(9f);
        mBasili.animateTo(1f);
    }

    private void birak() {
        removeCallbacks(mUzunBekle);
        mBasili.animateTo(0f);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(mUzunBekle);
        mBasili.stop();
        mEtkin.stop();
    }

    @Override
    public CharSequence getAccessibilityClassName() {
        return "android.widget.Button";
    }
}
