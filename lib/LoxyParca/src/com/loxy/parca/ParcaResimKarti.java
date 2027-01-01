/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

/**
 * A picture to choose: upright like the screen, the system's round corners and its thin lit edge, the name under it and,
 * when it is the one in use, a ring around it. Without a picture it is an empty card until {@link #resim} brings one.
 */
public class ParcaResimKarti extends View {
    private static final float KOSE = 26f;
    private static final float HALKA = 3f;
    private static final float ARA = 3f;

    private final float d;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final TextPaint mYazi;
    private final RectF mKart = new RectF();
    private final RectF mR = new RectF();
    private final Path mYol = new Path();
    private final Matrix mM = new Matrix();
    private final LoxySpringValue mBasili;
    private final LoxySpringValue mSecim;
    private Bitmap mResim;
    private BitmapShader mResimBoya;
    private String mAd = "";
    private float mOran = 1.9f;
    private boolean mSecili;
    private int mVurgu;
    private Boolean mKoyu;

    public ParcaResimKarti(Context c) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        mYazi = ParcaYazi.boya(ParcaYazi.Stil.DIPNOT, d);
        mYazi.setTextAlign(Paint.Align.CENTER);
        mBasili = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.BASMA), (v, h, s) -> {
            setScaleX(1f - 0.04f * v);
            setScaleY(1f - 0.04f * v);
        });
        mSecim = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.SECIM), (v, h, s) -> {
            yerles();
            invalidate();
        });
        setClickable(true);
        setFocusable(true);
    }

    // ------------------------------------------------------------------ API (chainable)

    public ParcaResimKarti resim(Bitmap b) {
        mResim = b;
        mResimBoya = b == null ? null : new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        yerles();
        invalidate();
        return this;
    }

    /** The name under the picture; empty = no line for it. */
    public ParcaResimKarti ad(String ad) {
        mAd = ad == null ? "" : ad;
        setContentDescription(mAd);
        requestLayout();
        return this;
    }

    /** How many times as high as wide the picture is. */
    public ParcaResimKarti oran(float o) {
        mOran = o;
        requestLayout();
        return this;
    }

    public ParcaResimKarti secili(boolean s, int vurgu) {
        mVurgu = vurgu;
        if (s == mSecili) return this;
        mSecili = s;
        if (isLaidOut()) mSecim.animateTo(s ? 1f : 0f);
        else mSecim.snapTo(s ? 1f : 0f);
        return this;
    }

    public ParcaResimKarti koyu(Boolean k) {
        mKoyu = k;
        invalidate();
        return this;
    }

    // ------------------------------------------------------------------

    private boolean koyu() {
        if (mKoyu != null) return mKoyu;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getMode(wSpec) == MeasureSpec.UNSPECIFIED ? Math.round(110 * d) : MeasureSpec.getSize(wSpec);
        setMeasuredDimension(w, resolveSize(Math.round(w * mOran + (mAd.isEmpty() ? 0 : 26 * d)), hSpec));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        setPivotX(w / 2f);
        setPivotY(w * mOran / 2f);
        yerles();
    }

    /** The picture makes room for the ring as it is chosen. */
    private void yerles() {
        float w = getWidth();
        if (w <= 0) return;
        float pay = (HALKA + ARA) * d * mSecim.value();
        mKart.set(pay, pay, w - pay, w * mOran - pay);
        mYol.rewind();
        LoxySquircle.addRect(mYol, mKart, KOSE * d - pay, LoxySquircle.N_CARD);
        if (mResim == null) return;
        float s = Math.max(mKart.width() / mResim.getWidth(), mKart.height() / mResim.getHeight());
        mM.setScale(s, s);
        mM.postTranslate(mKart.centerX() - mResim.getWidth() * s / 2f, mKart.centerY() - mResim.getHeight() * s / 2f);
        mResimBoya.setLocalMatrix(mM);
    }

    @Override
    protected void onDraw(Canvas c) {
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        float s = Math.max(0f, Math.min(1f, mSecim.value()));
        mBoya.setStyle(Paint.Style.FILL);
        mBoya.setColor(ramp.raised);
        mBoya.setShader(mResimBoya);
        c.drawPath(mYol, mBoya);
        mBoya.setShader(null);
        ParcaKenar.cizgi(c, mKart, KOSE * d - (HALKA + ARA) * d * mSecim.value(), koyu ? 0xFF000000 : ramp.raised, koyu, d);
        if (s > 0.01f) {
            float yari = HALKA * d / 2f;
            mR.set(yari, yari, getWidth() - yari, getWidth() * mOran - yari);
            mBoya.setStyle(Paint.Style.STROKE);
            mBoya.setStrokeWidth(HALKA * d);
            mBoya.setColor(mVurgu);
            mBoya.setAlpha(Math.round(255 * s));
            LoxySquircle.draw(c, mR, KOSE * d, mBoya);
        }
        if (mAd.isEmpty()) return;
        mYazi.setColor(LoxyColors.mix(ramp.labelSecondary, ramp.labelPrimary, s));
        c.drawText(TextUtils.ellipsize(mAd, mYazi, getWidth(), TextUtils.TruncateAt.END).toString(), getWidth() / 2f,
                ParcaYazi.ortaTaban(mYazi, getWidth() * mOran + 15 * d), mYazi);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mBasili.animateTo(1f);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                mBasili.animateTo(0f);
                break;
        }
        return super.onTouchEvent(e);
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.RadioButton");
        info.setCheckable(true);
        info.setChecked(mSecili);
    }

    @Override
    protected void onDetachedFromWindow() {
        mBasili.stop();
        mSecim.stop();
        super.onDetachedFromWindow();
    }
}
