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
import android.os.Bundle;
import android.text.TextPaint;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

import java.text.NumberFormat;
import java.util.Locale;

/**
 * The knob (item 161.5, "Düğme (knob)"): a dial for a value that is turned rather than slid — a timer, an
 * equaliser band, the colour temperature of night light.
 *
 * <p>A disc with the value as an arc around it (270°, from the lower left to the lower right, the accent filling
 * it), a pointer dot on the rim, the value in the middle. Turning: drag around the disc (the angle follows the
 * finger) or straight up / down (100 dp for the whole range) — whichever the finger does first. Stepped knobs click
 * with a tick at every step, both ends tick too. A double tap goes back to the starting value. The disc swells a
 * little while held; it may be glass ({@link #setLiquidGlass}).
 */
public class ParcaCevirmeDugmesi extends View implements CamliParca {

    public interface Dinleyici {
        void degisti(ParcaCevirmeDugmesi k, float deger, boolean kullanici);
    }

    private static final float BAS_ACI = 135f;
    private static final float SUPURME = 270f;

    private final float d;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mYay = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mDegerYazi;
    private final TextPaint mEtiketYazi;
    private final RectF mR = new RectF();
    private final LoxySpringValue mKonum;
    private final LoxySpringValue mBasili;
    private float mMin;
    private float mMax = 1f;
    private float mBaslangic;
    private float mDeger;
    private int mAdim;
    private int mSonAdim = -1;
    private String mEtiket;
    private String mBirim = "";
    private Boolean mKoyuZorla;
    private Integer mVurgu;
    private Dinleyici mDinleyici;
    private final NumberFormat mSayi = NumberFormat.getInstance(new Locale("tr", "TR"));
    // touch
    private float mIlkX;
    private float mIlkY;
    private float mIlkK;
    private double mSonAci;
    private int mMod; // 0 undecided, 1 around, 2 vertical
    private long mSonDokunma;

    public ParcaCevirmeDugmesi(Context c) {
        this(c, null);
    }

    public ParcaCevirmeDugmesi(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        mDegerYazi = ParcaYazi.boya(ParcaYazi.Stil.BASLIK2, d);
        mDegerYazi.setTextAlign(Paint.Align.CENTER);
        mDegerYazi.setFontFeatureSettings("tnum");
        mEtiketYazi = ParcaYazi.boya(ParcaYazi.Stil.ACIKLAMA2, d);
        mEtiketYazi.setTextAlign(Paint.Align.CENTER);
        mYay.setStyle(Paint.Style.STROKE);
        mYay.setStrokeCap(Paint.Cap.ROUND);
        mSayi.setMaximumFractionDigits(1);
        mKonum = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.KAYDIRICI), (v, h, s) -> invalidate());
        mBasili = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.BASMA), (v, h, s) -> {
            invalidate();
            invalidateOutline();
        });
        setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                disk(mR);
                o.setOval(Math.round(mR.left), Math.round(mR.top), Math.round(mR.right), Math.round(mR.bottom));
            }
        });
        setFocusable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        // Apple's functional layer is glass by default (Anayasa Madde 71, LOXY_SIVI_CAM_YERLERI D1)
        ParcaCam.varsayilan(this, () -> true);
    }

    // ------------------------------------------------------------------ API (chainable)

    public ParcaCevirmeDugmesi aralik(float min, float max) {
        mMin = min;
        mMax = Math.max(min + 1e-6f, max);
        return deger(mDeger, false);
    }

    public ParcaCevirmeDugmesi adim(int n) {
        mAdim = Math.max(0, n);
        invalidate();
        return this;
    }

    public ParcaCevirmeDugmesi deger(float v, boolean animasyon) {
        float k = kesir(v);
        mDeger = mMin + (mMax - mMin) * k;
        if (animasyon) mKonum.animateTo(k);
        else mKonum.snapTo(k);
        setStateDescription(yaz(mDeger));
        if (mDinleyici != null) mDinleyici.degisti(this, mDeger, false);
        invalidate();
        return this;
    }

    /** The value a double tap goes back to. */
    public ParcaCevirmeDugmesi baslangic(float v) {
        mBaslangic = v;
        return this;
    }

    public float deger() {
        return mDeger;
    }

    public ParcaCevirmeDugmesi etiket(String e) {
        mEtiket = e;
        setContentDescription(e);
        invalidate();
        return this;
    }

    public ParcaCevirmeDugmesi birim(String b) {
        mBirim = b == null ? "" : b;
        invalidate();
        return this;
    }

    public ParcaCevirmeDugmesi dinleyici(Dinleyici l) {
        mDinleyici = l;
        return this;
    }

    public ParcaCevirmeDugmesi koyu(Boolean k) {
        mKoyuZorla = k;
        invalidate();
        return this;
    }

    public ParcaCevirmeDugmesi vurgu(int r) {
        mVurgu = r;
        invalidate();
        return this;
    }

    // ------------------------------------------------------------------ geometry

    private float kesir(float v) {
        float k = (v - mMin) / (mMax - mMin);
        k = Math.max(0f, Math.min(1f, k));
        if (mAdim > 0) k = Math.round(k * mAdim) / (float) mAdim;
        return k;
    }

    private String yaz(float v) {
        String s = mSayi.format(v);
        return mBirim.isEmpty() ? s : s + mBirim;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int s = Math.round(120 * d);
        setMeasuredDimension(resolveSize(s, wSpec), resolveSize(s + Math.round(18 * d), hSpec));
    }

    private float yaricap() {
        return Math.min(getWidth(), getHeight() - 18 * d) / 2f - 12 * d;
    }

    private float merkezY() {
        return (getHeight() - 18 * d) / 2f;
    }

    private void disk(RectF out) {
        float r = yaricap() * 0.74f * (1f + 0.05f * Math.max(0f, Math.min(1.2f, mBasili.value())));
        float cx = getWidth() / 2f;
        float cy = merkezY();
        out.set(cx - r, cy - r, cx + r, cy + r);
    }

    // ------------------------------------------------------------------ drawing

    private boolean koyu() {
        if (mKoyuZorla != null) return mKoyuZorla;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    @Override
    protected void onDraw(Canvas c) {
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        boolean cam = ParcaCam.camli(this);
        int vurgu = mVurgu != null ? mVurgu : LoxyColors.pick(LoxyColors.ORANGE, koyu);
        float cx = getWidth() / 2f;
        float cy = merkezY();
        float r = yaricap();
        float k = Math.max(0f, Math.min(1f, mKonum.value()));
        // the track of the arc and the value on it
        mYay.setStrokeWidth(5 * d);
        mYay.setColor(ramp.fill | 0xFF000000 & ramp.fill);
        mR.set(cx - r, cy - r, cx + r, cy + r);
        c.drawArc(mR, BAS_ACI, SUPURME, false, mYay);
        mYay.setColor(vurgu);
        if (k > 0.001f) c.drawArc(mR, BAS_ACI, SUPURME * k, false, mYay);
        // step marks just outside the arc
        if (mAdim > 0 && mAdim <= 24) {
            mBoya.setColor(ramp.labelTertiary);
            for (int i = 0; i <= mAdim; i++) {
                double a = Math.toRadians(BAS_ACI + SUPURME * i / mAdim);
                float px = cx + (float) Math.cos(a) * (r + 9 * d);
                float py = cy + (float) Math.sin(a) * (r + 9 * d);
                c.drawCircle(px, py, 1.4f * d, mBoya);
            }
        }
        // the disc
        disk(mR);
        if (!cam) {
            mBoya.setColor(koyu ? 0xFF2C2C2E : 0xFFFFFFFF);
            mBoya.setShadowLayer(10 * d, 0, 3 * d, koyu ? 0x66000000 : 0x2E000000);
            LoxySquircle.draw(c, mR, mR.width() / 2f, mBoya);
            mBoya.clearShadowLayer();
        } else {
            invalidateOutline();
        }
        // the pointer on the disc's rim
        double a = Math.toRadians(BAS_ACI + SUPURME * k);
        float pr = mR.width() / 2f - 9 * d;
        float px = cx + (float) Math.cos(a) * pr;
        float py = cy + (float) Math.sin(a) * pr;
        mBoya.setColor(vurgu);
        mR.set(px - 3.5f * d, py - 3.5f * d, px + 3.5f * d, py + 3.5f * d);
        LoxySquircle.draw(c, mR, 3.5f * d, mBoya);
        // the value in the middle, the label under the dial
        mDegerYazi.setColor(cam ? (koyu ? 0xFFFFFFFF : 0xE6000000) : ramp.labelPrimary);
        mDegerYazi.setTextSize(Math.min(ParcaYazi.Stil.BASLIK2.sp * d, r * 0.42f));
        c.drawText(yaz(mMin + (mMax - mMin) * kesir(mMin + (mMax - mMin) * k)), cx,
                ParcaYazi.ortaTaban(mDegerYazi, cy), mDegerYazi);
        if (mEtiket != null) {
            mEtiketYazi.setColor(ramp.labelSecondary);
            c.drawText(mEtiket, cx, getHeight() - 4 * d, mEtiketYazi);
        }
    }

    // ------------------------------------------------------------------ touch

    private void ayarla(float k, boolean yayla) {
        k = Math.max(0f, Math.min(1f, k));
        if (mAdim > 0) k = Math.round(k * mAdim) / (float) mAdim;
        if (yayla) mKonum.animateTo(k);
        else mKonum.snapTo(k);
        int adim = mAdim > 0 ? Math.round(k * mAdim) : (k <= 0f ? 0 : k >= 1f ? 2 : 1);
        if (adim != mSonAdim && (mAdim > 0 || adim != 1)) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        mSonAdim = adim;
        float v = mMin + (mMax - mMin) * k;
        if (v != mDeger) {
            mDeger = v;
            setStateDescription(yaz(v));
            if (mDinleyici != null) mDinleyici.degisti(this, v, true);
        }
        invalidate();
    }

    private double aci(float x, float y) {
        return Math.toDegrees(Math.atan2(y - merkezY(), x - getWidth() / 2f));
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        float x = e.getX();
        float y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                long simdi = e.getEventTime();
                if (simdi - mSonDokunma < 300) {
                    // double tap: back to the starting value
                    ayarla(kesir(mBaslangic), true);
                    mSonDokunma = 0;
                    return true;
                }
                mSonDokunma = simdi;
                mIlkX = x;
                mIlkY = y;
                mIlkK = mKonum.value();
                mSonAci = aci(x, y);
                mMod = 0;
                mBasili.animateTo(1f);
                getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                float dx = x - mIlkX;
                float dy = y - mIlkY;
                if (mMod == 0 && Math.hypot(dx, dy) > 6 * d) {
                    // a mostly vertical start on the disc's middle turns by dragging up / down; else around
                    float uzak = (float) Math.hypot(mIlkX - getWidth() / 2f, mIlkY - merkezY());
                    mMod = uzak < yaricap() * 0.45f && Math.abs(dy) > Math.abs(dx) ? 2 : 1;
                }
                if (mMod == 2) {
                    ayarla(mIlkK - dy / (100 * d), false);
                } else if (mMod == 1) {
                    double a = aci(x, y);
                    double fark = a - mSonAci;
                    if (fark > 180) fark -= 360;
                    if (fark < -180) fark += 360;
                    mSonAci = a;
                    float hedef = (float) (mKonum.value() + fark / SUPURME);
                    ayarla(hedef, false);
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                mBasili.animateTo(0f);
                return true;
            default:
                return true;
        }
    }

    // ------------------------------------------------------------------ accessibility

    @Override
    public CharSequence getAccessibilityClassName() {
        return android.widget.SeekBar.class.getName();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setStateDescription(yaz(mDeger));
        info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_FLOAT,
                mMin, mMax, mDeger));
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS);
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle args) {
        float adim = mAdim > 0 ? 1f / mAdim : 0.05f;
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) {
            ayarla(mKonum.value() + adim, true);
            return true;
        }
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
            ayarla(mKonum.value() - adim, true);
            return true;
        }
        if (action == android.R.id.accessibilityActionSetProgress && args != null) {
            float v = args.getFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, mDeger);
            ayarla((v - mMin) / (mMax - mMin), true);
            return true;
        }
        return super.performAccessibilityAction(action, args);
    }

    @Override
    protected void onDetachedFromWindow() {
        mKonum.stop();
        super.onDetachedFromWindow();
    }

    /** The real glass: a glass part is drawn in its stage's glass layer, not with the content. */
    @Override
    public void draw(android.graphics.Canvas c) {
        if (ParcaCamSahnesi.atla(this, c)) return;
        super.draw(c);
    }
}
