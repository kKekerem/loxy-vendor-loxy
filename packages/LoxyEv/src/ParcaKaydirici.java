/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Parcelable;
import android.text.TextPaint;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxyLiquidGlass;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

/**
 * Loxy slider, saved from Stüdyo round "kaydırıcı" v3 (user, 4 Dec 07:45: "Çok iyi"; v1 "Ses biraz kötü" → the
 * speaker symbols were redrawn, v2 "Ses kötü" → no value text on the volume row, symbols optically centred).
 *
 * <p>Look: a 6 dp capsule track in the theme's fill colour, the part before the thumb in the accent colour; a white
 * horizontal oval thumb (38 x 24 dp) with a soft shadow. Options: tick dots under the track for stepped values,
 * small symbols at both ends (volume: a speaker without and with waves), a thick 34 dp "level" track without a
 * thumb (HUD), a value bubble above the thumb while dragging, a colour track.
 *
 * <p>Motion (Apple: the thumb "transforms into Liquid Glass during interaction"): when touched the thumb grows by
 * 14 x 8 dp and becomes our glass lens over the track (the track is rendered into a bitmap and bent), then turns
 * white again on release. The value follows the finger directly; a tap animates to the tapped point on the
 * {@link ParcaYay#KAYDIRICI} spring; stepped sliders snap to steps with a tick of haptics on every step and at both
 * ends.
 *
 * <p>Real control: accessibility as a seek bar (range info, scroll forward/backward, set progress), arrow keys,
 * right-to-left, disabled state, saved value, start/stop tracking callbacks.
 */
public class ParcaKaydirici extends View implements CamliParca {

    public enum Bicim {
        /** Default: thin track, oval thumb. */
        STANDART,
        /** Thick 34 dp level track without a thumb (volume / brightness HUD, Control Center column style). */
        SEVIYE,
        /** Colour track (hue picker). */
        RENK,
        /** Round 28 dp thumb, 4 dp track (compact). */
        YUVARLAK
    }

    public interface Dinleyici {
        /** [kullanici] is true while the user drags or taps, false for {@link #setDeger} calls. */
        void degisti(ParcaKaydirici k, float deger, boolean kullanici);

        default void basladi(ParcaKaydirici k) {
        }

        default void bitti(ParcaKaydirici k) {
        }
    }

    private static final int[] RENK_RAYI = {0xFFFF3B30, 0xFFFF9500, 0xFFFFCC00, 0xFF34C759, 0xFF007AFF, 0xFFAF52DE,
            0xFFFF2D55};

    private final float mDensity;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mText = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRay = new RectF();
    private final RectF mTmp = new RectF();
    private final RectF mTopuz = new RectF();
    /** THE glass as the held thumb's lens. */
    private final ParcaMercek mMercek;
    private final LoxySpringValue mKonum;
    private final LoxySpringValue mBasili;
    private Bicim mBicim = Bicim.STANDART;
    private Boolean mKoyuZorla;
    private int mVurgu;
    private boolean mVurguOzel;
    private float mMin = 0f;
    private float mMax = 1f;
    private float mDeger = 0.5f;
    private int mAdim;
    private int mSonAdim = -1;
    private boolean mUcSembol;
    private boolean mBalon;
    private ParcaSembol mSolSembol;
    private ParcaSembol mSagSembol;
    private Dinleyici mDinleyici;
    private Bitmap mResim;
    private Canvas mResimTuval;
    private Shader mRenkShader;
    private int[] mRenkRayi = RENK_RAYI;
    private boolean mSurukleniyor;
    private float mSonX;

    public ParcaKaydirici(Context context) {
        this(context, null);
    }

    public ParcaKaydirici(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDensity = getResources().getDisplayMetrics().density;
        mMercek = new ParcaMercek(this);
        camSekli();
        mKonum = new LoxySpringValue(0.5f, ParcaYay.uygun(context, ParcaYay.KAYDIRICI), (v, vel, s) -> invalidate());
        mBasili = new LoxySpringValue(0f, ParcaYay.uygun(context, ParcaYay.TOPUZ_CAM), (v, vel, s) -> invalidate());
        mVurgu = LoxyColors.pick(LoxyColors.BLUE, koyu());
        mText.setTextAlign(Paint.Align.CENTER);
        mText.setTypeface(Typeface.create(Typeface.DEFAULT, 600, false));
        mText.setTextSize(15f * mDensity);
        setFocusable(true);
        setClickable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    // ------------------------------------------------------------------ API

    public void setBicim(Bicim b) {
        mBicim = b == null ? Bicim.STANDART : b;
        requestLayout();
        invalidate();
    }

    public void setAralik(float min, float max) {
        mMin = Math.min(min, max);
        mMax = Math.max(min, max);
        setDeger(mDeger, false);
    }

    /** Number of steps (0 = continuous). Steps show tick dots and snap with haptics. */
    public void setAdim(int adim) {
        mAdim = Math.max(0, adim);
        setDeger(mDeger, false);
    }

    /** Symbols at both ends (e.g. {@link ParcaSembol#HOPARLOR_0} and {@link ParcaSembol#HOPARLOR_3}). */
    public void setUcSemboller(int sol, int sag) {
        mUcSembol = sol >= 0 && sag >= 0;
        mSolSembol = mUcSembol ? ParcaSembol.of(sol, ParcaSembol.Agirlik.ORTA) : null;
        mSagSembol = mUcSembol ? ParcaSembol.of(sag, ParcaSembol.Agirlik.ORTA) : null;
        requestLayout();
        invalidate();
    }

    /** Shows the value in a bubble above the thumb while dragging. */
    public void setDegerBalonu(boolean b) {
        mBalon = b;
        invalidate();
    }

    /**
     * The colours of a {@link Bicim#RENK} track, spread evenly from start to end (a hue spectrum, or the grey → colour
     * saturation ramp of Apple's tinted icons, which follows the chosen hue).
     */
    public void setRenkRayi(int[] renkler) {
        mRenkRayi = renkler == null || renkler.length < 2 ? RENK_RAYI : renkler.clone();
        if (!mRay.isEmpty()) {
            mRenkShader = new LinearGradient(mRay.left, 0, mRay.right, 0, mRenkRayi, null, Shader.TileMode.CLAMP);
        }
        invalidate();
    }

    public void setVurgu(int renk) {
        mVurgu = renk;
        mVurguOzel = true;
        invalidate();
    }

    public void setKoyu(Boolean koyu) {
        mKoyuZorla = koyu;
        if (!mVurguOzel) mVurgu = LoxyColors.pick(LoxyColors.BLUE, koyu());
        invalidate();
    }

    public void setDinleyici(Dinleyici d) {
        mDinleyici = d;
    }

    public float getDeger() {
        return mDeger;
    }

    public void setDeger(float deger) {
        setDeger(deger, isAttachedToWindow() && isLaidOut());
    }

    public void setDeger(float deger, boolean animasyon) {
        float v = kesir(deger);
        mDeger = mMin + (mMax - mMin) * v;
        if (animasyon) mKonum.animateTo(v);
        else mKonum.snapTo(v);
        if (mDinleyici != null) mDinleyici.degisti(this, mDeger, false);
        invalidate();
    }

    // ------------------------------------------------------------------ geometry

    private boolean koyu() {
        if (mKoyuZorla != null) return mKoyuZorla;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    private boolean rtl() {
        return getLayoutDirection() == LAYOUT_DIRECTION_RTL;
    }

    private float kesir(float deger) {
        float v = (deger - mMin) / Math.max(1e-6f, mMax - mMin);
        v = Math.max(0f, Math.min(1f, v));
        if (mAdim > 0) v = Math.round(v * mAdim) / (float) mAdim;
        return v;
    }

    private float rayY() {
        switch (mBicim) {
            case SEVIYE:
                return 34f;
            case RENK:
                return 14f;
            case YUVARLAK:
                return 4f;
            default:
                return 6f;
        }
    }

    private float topuzG() {
        return mBicim == Bicim.YUVARLAK ? 28f : 38f;
    }

    private float topuzY() {
        return mBicim == Bicim.YUVARLAK ? 28f : 24f;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int min = Math.round(200 * mDensity);
        int w = resolveSize(min + getPaddingLeft() + getPaddingRight(), wSpec);
        float icerik = Math.max(44f, rayY() + (mAdim > 0 ? 22f : 0f) + (mBalon ? 44f : 0f));
        int h = resolveSize(Math.round(icerik * mDensity) + getPaddingTop() + getPaddingBottom(), hSpec);
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        // 34 dp for the end symbols; else 14 dp: the held thumb grows to 52 dp and must not cross the view edge
        float yan = (mUcSembol && mBicim != Bicim.SEVIYE) ? 34 * mDensity
                : (mBicim == Bicim.SEVIYE ? 0f : 14 * mDensity);
        float th = rayY() * mDensity;
        float ust = getPaddingTop() + (mBalon ? 44 * mDensity : 0f);
        float alt = h - getPaddingBottom() - (mAdim > 0 ? 22 * mDensity : 0f);
        float cy = ust + (alt - ust) / 2f;
        float tw2 = mBicim == Bicim.SEVIYE ? 0f : topuzG() * mDensity / 2f - th / 2f;
        mRay.set(getPaddingLeft() + yan, cy - th / 2f, w - getPaddingRight() - yan, cy + th / 2f);
        mResim = Bitmap.createBitmap(Math.max(1, w), Math.max(1, Math.round(64 * mDensity)), Bitmap.Config.ARGB_8888);
        mResimTuval = new Canvas(mResim);
        mRenkShader = new LinearGradient(mRay.left, 0, mRay.right, 0, mRenkRayi, null, Shader.TileMode.CLAMP);
        invalidateOutline();
    }

    private float solSinir() {
        return mRay.left + (mBicim == Bicim.SEVIYE ? 0f : topuzG() * mDensity / 2f - mRay.height() / 2f);
    }

    private float sagSinir() {
        return mRay.right - (mBicim == Bicim.SEVIYE ? 0f : topuzG() * mDensity / 2f - mRay.height() / 2f);
    }

    private float topuzX() {
        float k = Math.max(0f, Math.min(1f, mKonum.value()));
        if (rtl()) k = 1f - k;
        return solSinir() + (sagSinir() - solSinir()) * k;
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void onDraw(Canvas c) {
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        // glass: THE glass is behind (ParcaCamKatmani, shape = the track); the slider draws no body of its own
        boolean cam = ParcaCam.camli(this);
        if (!isEnabled() && !cam) c.saveLayerAlpha(null, 110);
        if (mUcSembol && mBicim != Bicim.SEVIYE) {
            int g = Math.round(22 * mDensity);
            int gh = Math.round(26 * mDensity);
            float cy = mRay.centerY();
            float lcx = mRay.left - 17 * mDensity;
            float rcx = mRay.right + 17 * mDensity;
            ParcaSembol sol = rtl() ? mSagSembol : mSolSembol;
            ParcaSembol sag = rtl() ? mSolSembol : mSagSembol;
            sol.setBounds(Math.round(lcx - g / 2f), Math.round(cy - g / 2f), Math.round(lcx + g / 2f),
                    Math.round(cy + g / 2f));
            sol.setTint(ramp.labelSecondary);
            sol.draw(c);
            sag.setBounds(Math.round(rcx - gh / 2f), Math.round(cy - gh / 2f), Math.round(rcx + gh / 2f),
                    Math.round(cy + gh / 2f));
            sag.setTint(ramp.labelSecondary);
            sag.draw(c);
        }
        if (cam) {
            camRay(c, koyu, ramp);
            topuzCiz(c, koyu, ramp);
        } else {
            rayCiz(c, koyu, ramp);
            topuzCiz(c, koyu, ramp);
        }
        if (isFocused() && !isInTouchMode()) {
            mPaint.setStyle(Paint.Style.STROKE);
            mPaint.setStrokeWidth(2f * mDensity);
            mPaint.setColor(mVurgu);
            mTmp.set(mRay);
            mTmp.inset(-6f * mDensity, -12f * mDensity);
            LoxySquircle.draw(c, mTmp, mTmp.height() / 2f, mPaint);
            mPaint.setStyle(Paint.Style.FILL);
        }
        if (!isEnabled() && !cam) c.restore();
    }

    // ------------------------------------------------------------------ glass mode

    /** Glass mode: only the slider's own colour, steps and symbol on top of THE glass (no glass code here). */
    private void camRay(Canvas c, boolean koyu, LoxyColors.Ramp ramp) {
        float x = topuzX();
        float r = mRay.height() / 2f;
        if (mBicim == Bicim.RENK) {
            mPaint.setShader(mRenkShader);
            LoxySquircle.draw(c, mRay, r, mPaint);
            mPaint.setShader(null);
            return;
        }
        mPaint.setStyle(Paint.Style.FILL);
        if (mBicim == Bicim.SEVIYE) {
            c.save();
            android.graphics.Path clip = new android.graphics.Path();
            clip.addRoundRect(mRay, r, r, android.graphics.Path.Direction.CW);
            c.clipPath(clip);
            mPaint.setColor(0xE6FFFFFF);
            if (rtl()) c.drawRect(x, mRay.top, mRay.right, mRay.bottom, mPaint);
            else c.drawRect(mRay.left, mRay.top, x, mRay.bottom, mPaint);
            c.restore();
            if (mUcSembol) {
                int g = Math.round(20 * mDensity);
                float cy = mRay.centerY();
                float gx = rtl() ? mRay.right - 12 * mDensity - g : mRay.left + 12 * mDensity;
                mSolSembol.setBounds(Math.round(gx), Math.round(cy - g / 2f), Math.round(gx) + g, Math.round(cy + g / 2f));
                mSolSembol.setTint(0xFF1C1C1E);
                mSolSembol.draw(c);
            }
        } else {
            mPaint.setColor(mVurgu);
            mTmp.set(rtl() ? Math.min(mRay.right - mRay.height(), x) : mRay.left, mRay.top,
                    rtl() ? mRay.right : Math.max(mRay.left + mRay.height(), x), mRay.bottom);
            LoxySquircle.draw(c, mTmp, r, mPaint);
        }
        if (mAdim > 0) {
            mPaint.setColor(ramp.labelTertiary);
            float dy = mRay.bottom + 10 * mDensity;
            for (int i = 0; i <= mAdim; i++) {
                float dx = solSinir() + (sagSinir() - solSinir()) * i / mAdim;
                c.drawCircle(dx, dy, 1.6f * mDensity, mPaint);
            }
        }
    }

    /** The glass shape: the track capsule (a thin track gets 1 dp more each side so the glass has room). */
    private void camSekli() {
        setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                float pad = (mBicim == Bicim.STANDART || mBicim == Bicim.YUVARLAK) ? mDensity : 0f;
                o.setRoundRect(Math.round(mRay.left), Math.round(mRay.top - pad), Math.round(mRay.right),
                        Math.round(mRay.bottom + pad), mRay.height() / 2f + pad);
            }
        });
    }

    private void balonCiz(Canvas c, boolean koyu, float x, float b1) {
        String v = metin(mDeger);
        float bw = Math.max(44 * mDensity, mText.measureText(v) + 24 * mDensity);
        float bh = 30 * mDensity;
        float by = mTopuz.top - 10 * mDensity - bh;
        RectF b = new RectF(x - bw / 2f, by, x + bw / 2f, by + bh);
        mPaint.setColor(koyu ? 0xFF3A3A3C : 0xFF1C1C1E);
        mPaint.setAlpha(Math.round(255 * b1));
        LoxySquircle.draw(c, b, bh / 2f, mPaint);
        mPaint.setAlpha(255);
        mText.setColor(0xFFFFFFFF);
        mText.setAlpha(Math.round(255 * b1));
        Paint.FontMetrics fm = mText.getFontMetrics();
        c.drawText(v, x, b.centerY() - (fm.ascent + fm.descent) / 2f, mText);
        mText.setAlpha(255);
    }

    private void rayCiz(Canvas c, boolean koyu, LoxyColors.Ramp ramp) {
        float x = topuzX();
        float r = mRay.height() / 2f;
        if (mBicim == Bicim.RENK) {
            mPaint.setShader(mRenkShader);
            LoxySquircle.draw(c, mRay, r, mPaint);
            mPaint.setShader(null);
            return;
        }
        mPaint.setColor(ramp.fill);
        LoxySquircle.draw(c, mRay, r, mPaint);
        mPaint.setColor(mBicim == Bicim.SEVIYE ? (koyu ? 0xFFFFFFFF : 0xFF1C1C1E) : mVurgu);
        if (rtl()) {
            mTmp.set(Math.min(mRay.right - mRay.height(), x), mRay.top, mRay.right, mRay.bottom);
        } else {
            mTmp.set(mRay.left, mRay.top, Math.max(mRay.left + mRay.height(), x), mRay.bottom);
        }
        if (mBicim == Bicim.SEVIYE) {
            // the level fills inside the capsule (clipped), like the reference volume HUD
            c.save();
            android.graphics.Path clip = new android.graphics.Path();
            clip.addRoundRect(mRay, r, r, android.graphics.Path.Direction.CW);
            c.clipPath(clip);
            c.drawRect(mTmp, mPaint);
            c.restore();
            if (mUcSembol) {
                int g = Math.round(20 * mDensity);
                float cy = mRay.centerY();
                float gx = rtl() ? mRay.right - 12 * mDensity - g : mRay.left + 12 * mDensity;
                mSolSembol.setBounds(Math.round(gx), Math.round(cy - g / 2f), Math.round(gx) + g, Math.round(cy + g / 2f));
                mSolSembol.setTint(koyu ? 0xFF1C1C1E : 0xFFFFFFFF);
                mSolSembol.draw(c);
            }
        } else {
            LoxySquircle.draw(c, mTmp, r, mPaint);
        }
        if (mAdim > 0) {
            mPaint.setColor(ramp.labelTertiary);
            float dy = mRay.bottom + 10 * mDensity;
            for (int i = 0; i <= mAdim; i++) {
                float dx = solSinir() + (sagSinir() - solSinir()) * i / mAdim;
                c.drawCircle(dx, dy, 1.6f * mDensity, mPaint);
            }
        }
    }

    private void topuzCiz(Canvas c, boolean koyu, LoxyColors.Ramp ramp) {
        if (mBicim == Bicim.SEVIYE) return;
        float basili = Math.max(0f, Math.min(1.15f, mBasili.value())) * ParcaYay.sismeCarpani(getContext());
        float b1 = Math.min(1f, basili);
        float x = topuzX();
        float cy = mRay.centerY();
        float tw = topuzG() * mDensity + 14 * mDensity * b1;
        float th = topuzY() * mDensity + 8 * mDensity * b1;
        mTopuz.set(x - tw / 2f, cy - th / 2f, x + tw / 2f, cy + th / 2f);
        float kr = th / 2f;
        if (b1 > 0.01f) {
            mMercek.ciz(c, mTopuz, kr, mRay, cv -> rayCiz(cv, koyu, ramp), b1);
        }
        float dolu = 1f - b1;
        if (dolu > 0.01f) {
            mPaint.setColor(0xFFFFFFFF);
            mPaint.setAlpha(Math.round(255 * dolu));
            mPaint.setShadowLayer(4f * mDensity, 0f, 1.5f * mDensity, Math.round(0x40 * dolu) << 24);
            LoxySquircle.draw(c, mTopuz, kr, mPaint);
            mPaint.clearShadowLayer();
            mPaint.setAlpha(255);
        }
        if (mBalon && b1 > 0.01f) {
            String v = metin(mDeger);
            float bw = Math.max(44 * mDensity, mText.measureText(v) + 24 * mDensity);
            float bh = 30 * mDensity;
            float by = mTopuz.top - 10 * mDensity - bh;
            RectF b = new RectF(x - bw / 2f, by, x + bw / 2f, by + bh);
            mPaint.setColor(koyu ? 0xFF3A3A3C : 0xFF1C1C1E);
            mPaint.setAlpha(Math.round(255 * b1));
            LoxySquircle.draw(c, b, bh / 2f, mPaint);
            mPaint.setAlpha(255);
            mText.setColor(0xFFFFFFFF);
            mText.setAlpha(Math.round(255 * b1));
            Paint.FontMetrics fm = mText.getFontMetrics();
            c.drawText(v, x, b.centerY() - (fm.ascent + fm.descent) / 2f, mText);
            mText.setAlpha(255);
        }
    }

    /** The value as text (bubble, accessibility): steps as integers, else a percentage of the range. */
    protected String metin(float deger) {
        if (mAdim > 0) return String.valueOf(Math.round(kesir(deger) * mAdim));
        return Math.round(kesir(deger) * 100f) + " %";
    }

    // ------------------------------------------------------------------ input

    private void xIleAyarla(float x, boolean animasyon) {
        float v = (x - solSinir()) / Math.max(1f, sagSinir() - solSinir());
        if (rtl()) v = 1f - v;
        v = Math.max(0f, Math.min(1f, v));
        if (mAdim > 0) {
            int adim = Math.round(v * mAdim);
            v = adim / (float) mAdim;
            if (adim != mSonAdim) {
                if (mSonAdim >= 0) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                mSonAdim = adim;
            }
            mKonum.animateTo(v);
        } else {
            boolean ucta = v <= 0f || v >= 1f;
            float onceki = (mDeger - mMin) / Math.max(1e-6f, mMax - mMin);
            if (ucta && onceki > 0f && onceki < 1f) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            if (animasyon) mKonum.animateTo(v);
            else mKonum.snapTo(v);
        }
        mDeger = mMin + (mMax - mMin) * v;
        if (mDinleyici != null) mDinleyici.degisti(this, mDeger, true);
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                mBasili.animateTo(1f);
                mSurukleniyor = true;
                mSonAdim = mAdim > 0 ? Math.round(kesir(mDeger) * mAdim) : -1;
                mSonX = e.getX();
                if (mDinleyici != null) mDinleyici.basladi(this);
                xIleAyarla(e.getX(), true);
                setPressed(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                mSonX = e.getX();
                xIleAyarla(e.getX(), false);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                mBasili.animateTo(0f);
                mSurukleniyor = false;
                setPressed(false);
                if (mDinleyici != null) mDinleyici.bitti(this);
                return true;
            default:
                return true;
        }
    }

    /** One keyboard / accessibility step: a step, or 5 % of the range. */
    private float birAdim() {
        return mAdim > 0 ? (mMax - mMin) / mAdim : (mMax - mMin) * 0.05f;
    }

    private void kaydir(int yon) {
        float yeni = Math.max(mMin, Math.min(mMax, mDeger + yon * birAdim()));
        if (yeni == mDeger) return;
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        float v = kesir(yeni);
        mDeger = mMin + (mMax - mMin) * v;
        mKonum.animateTo(v);
        if (mDinleyici != null) mDinleyici.degisti(this, mDeger, true);
        invalidate();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (isEnabled()) {
            boolean r = rtl();
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                kaydir(r ? -1 : 1);
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                kaydir(r ? 1 : -1);
                return true;
            }
        }
        return super.onKeyDown(keyCode, event);
    }

    // ------------------------------------------------------------------ accessibility

    @Override
    public CharSequence getAccessibilityClassName() {
        return android.widget.SeekBar.class.getName();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_FLOAT,
                mMin, mMax, mDeger));
        info.setStateDescription(metin(mDeger));
        if (isEnabled()) {
            if (mDeger > mMin) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
            if (mDeger < mMax) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS);
        }
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle args) {
        if (super.performAccessibilityAction(action, args)) return true;
        if (!isEnabled()) return false;
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) {
            kaydir(1);
            return true;
        }
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
            kaydir(-1);
            return true;
        }
        if (action == android.R.id.accessibilityActionSetProgress && args != null) {
            float v = args.getFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, mDeger);
            setDeger(v, true);
            if (mDinleyici != null) mDinleyici.degisti(this, mDeger, true);
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ state

    @Override
    protected Parcelable onSaveInstanceState() {
        Bundle b = new Bundle();
        b.putParcelable("ust", super.onSaveInstanceState());
        b.putFloat("deger", mDeger);
        return b;
    }

    @Override
    protected void onRestoreInstanceState(Parcelable state) {
        if (state instanceof Bundle) {
            Bundle b = (Bundle) state;
            super.onRestoreInstanceState(b.getParcelable("ust"));
            mDeger = b.getFloat("deger", mDeger);
            mKonum.snapTo(kesir(mDeger));
        } else {
            super.onRestoreInstanceState(state);
        }
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        if (!enabled) mBasili.animateTo(0f);
        invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
    }

    @Override
    protected void onDetachedFromWindow() {
        mKonum.stop();
        mBasili.stop();
        mKonum.snapTo(kesir(mDeger));
        mBasili.snapTo(0f);
        super.onDetachedFromWindow();
    }

    /** Whether the user is dragging right now. */
    public boolean surukleniyor() {
        return mSurukleniyor;
    }

    /** The real glass: a glass part is drawn in its stage's glass layer, not with the content. */
    @Override
    public void draw(android.graphics.Canvas c) {
        if (ParcaCamSahnesi.atla(this, c)) return;
        super.draw(c);
    }
}
