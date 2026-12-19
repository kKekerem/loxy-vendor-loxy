/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Bundle;
import android.text.TextPaint;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

import java.text.NumberFormat;
import java.util.Locale;

/**
 * The range slider (item 161.5, "Aralık kaydırıcısı"): two thumbs on one track, the accent between them — a price
 * range, quiet hours, a time window.
 *
 * <p>Same look as {@link ParcaKaydirici}: 6 dp capsule track, white 38 × 24 dp oval thumbs with a soft shadow. The
 * finger takes the nearer thumb (on a tap between them, the nearer one springs there); the held thumb grows and
 * shows its value in a bubble above it; the thumbs never cross (they keep at least one step, or a small gap, apart).
 * Stepped ranges snap with a tick at every step.
 *
 * <p>Accessibility: two separate controls ("Alt sınır", "Üst sınır"), each a seek bar with its own range and
 * scroll / set-progress actions, so a screen reader can move each end alone.
 */
public class ParcaAralikKaydirici extends View implements CamliParca {

    public interface Dinleyici {
        void degisti(ParcaAralikKaydirici k, float alt, float ust, boolean kullanici);
    }

    public interface Bicimleyici {
        String yaz(float deger);
    }

    private final float d;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mYazi;
    private final RectF mRay = new RectF();
    private final RectF mR = new RectF();
    private final LoxySpringValue[] mKonum = new LoxySpringValue[2];
    private final LoxySpringValue[] mBasili = new LoxySpringValue[2];
    private float mMin = 0f;
    private float mMax = 1f;
    private final float[] mDeger = {0.25f, 0.75f};
    private int mAdim;
    private final int[] mSonAdim = {-1, -1};
    private int mTutulan = -1;
    private Boolean mKoyuZorla;
    private Integer mVurgu;
    private Dinleyici mDinleyici;
    private Bicimleyici mBicim;
    private final NumberFormat mSayi = NumberFormat.getInstance(new Locale("tr", "TR"));

    public ParcaAralikKaydirici(Context c) {
        this(c, null);
    }

    public ParcaAralikKaydirici(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        mYazi = ParcaYazi.boya(ParcaYazi.Stil.ALT_BASLIK_KALIN, d);
        mYazi.setTextAlign(Paint.Align.CENTER);
        mYazi.setFontFeatureSettings("tnum");
        mSayi.setMaximumFractionDigits(1);
        for (int i = 0; i < 2; i++) {
            mKonum[i] = new LoxySpringValue(i == 0 ? 0.25f : 0.75f, ParcaYay.uygun(c, ParcaYay.KAYDIRICI),
                    (v, h, s) -> invalidate());
            mBasili[i] = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.BASMA), (v, h, s) -> invalidate());
        }
        setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                o.setRoundRect(Math.round(mRay.left - d), Math.round(mRay.top - d), Math.round(mRay.right + d),
                        Math.round(mRay.bottom + d), mRay.height() / 2f + d);
            }
        });
        setFocusable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    // ------------------------------------------------------------------ API (chainable)

    public ParcaAralikKaydirici aralik(float min, float max) {
        mMin = min;
        mMax = Math.max(min + 1e-6f, max);
        return degerler(mDeger[0], mDeger[1], false);
    }

    /** Steps between min and max (0 = continuous). */
    public ParcaAralikKaydirici adim(int n) {
        mAdim = Math.max(0, n);
        requestLayout();
        invalidate();
        return this;
    }

    public ParcaAralikKaydirici degerler(float alt, float ust, boolean animasyon) {
        float a = kesir(Math.min(alt, ust));
        float b = kesir(Math.max(alt, ust));
        mDeger[0] = mMin + (mMax - mMin) * a;
        mDeger[1] = mMin + (mMax - mMin) * b;
        for (int i = 0; i < 2; i++) {
            float k = i == 0 ? a : b;
            if (animasyon) mKonum[i].animateTo(k);
            else mKonum[i].snapTo(k);
        }
        if (mDinleyici != null) mDinleyici.degisti(this, mDeger[0], mDeger[1], false);
        invalidate();
        return this;
    }

    public float alt() {
        return mDeger[0];
    }

    public float ust() {
        return mDeger[1];
    }

    public ParcaAralikKaydirici dinleyici(Dinleyici l) {
        mDinleyici = l;
        return this;
    }

    /** How a value is written in the bubble and spoken ("1.250 ₺", "22:00"). */
    public ParcaAralikKaydirici bicim(Bicimleyici b) {
        mBicim = b;
        return this;
    }

    public ParcaAralikKaydirici koyu(Boolean k) {
        mKoyuZorla = k;
        invalidate();
        return this;
    }

    public ParcaAralikKaydirici vurgu(int r) {
        mVurgu = r;
        invalidate();
        return this;
    }

    // ------------------------------------------------------------------ geometry

    private float kesir(float deger) {
        float v = (deger - mMin) / (mMax - mMin);
        v = Math.max(0f, Math.min(1f, v));
        if (mAdim > 0) v = Math.round(v * mAdim) / (float) mAdim;
        return v;
    }

    private String yaz(float v) {
        return mBicim != null ? mBicim.yaz(v) : mSayi.format(v);
    }

    private boolean rtl() {
        return getLayoutDirection() == LAYOUT_DIRECTION_RTL;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = resolveSize(Math.round(220 * d), wSpec);
        int h = resolveSize(Math.round((44 + 40 + (mAdim > 0 ? 18 : 0)) * d), hSpec);
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        float cy = 40 * d + 22 * d;
        mRay.set(24 * d, cy - 3 * d, w - 24 * d, cy + 3 * d);
        invalidateOutline();
    }

    private float x(float k) {
        if (rtl()) k = 1f - k;
        return mRay.left + mRay.width() * Math.max(0f, Math.min(1f, k));
    }

    private float k(float x) {
        float v = (x - mRay.left) / Math.max(1f, mRay.width());
        if (rtl()) v = 1f - v;
        return Math.max(0f, Math.min(1f, v));
    }

    /** The smallest distance the thumbs keep (one step, else 4 % of the track). */
    private float aralikEnAz() {
        return mAdim > 0 ? 1f / mAdim : 0.04f;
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
        int vurgu = mVurgu != null ? mVurgu : LoxyColors.pick(LoxyColors.BLUE, koyu);
        float r = mRay.height() / 2f;
        if (!cam) {
            mBoya.setColor(ramp.fill | 0xFF000000 & ramp.fill);
            LoxySquircle.draw(c, mRay, r, mBoya);
        } else {
            invalidateOutline();
        }
        float xa = x(mKonum[0].value());
        float xb = x(mKonum[1].value());
        mR.set(Math.min(xa, xb), mRay.top, Math.max(xa, xb), mRay.bottom);
        mBoya.setColor(vurgu);
        if (mR.width() > 0.5f) LoxySquircle.draw(c, mR, r, mBoya);
        if (mAdim > 0 && mAdim <= 40) {
            mBoya.setColor(ramp.labelTertiary);
            float dy = mRay.bottom + 14 * d;
            for (int i = 0; i <= mAdim; i++) {
                c.drawCircle(mRay.left + mRay.width() * i / mAdim, dy, 1.6f * d, mBoya);
            }
        }
        // the held thumb last (over the other)
        int ilk = mTutulan == 0 ? 1 : 0;
        topuz(c, ilk, koyu, ramp);
        topuz(c, 1 - ilk, koyu, ramp);
    }

    private void topuz(Canvas c, int i, boolean koyu, LoxyColors.Ramp ramp) {
        float b = Math.max(0f, Math.min(1.2f, mBasili[i].value()));
        float w = (38 + 12 * b) * d;
        float h = (24 + 6 * b) * d;
        float cx = x(mKonum[i].value());
        float cy = mRay.centerY();
        mR.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
        mBoya.setColor(0xFFFFFFFF);
        mBoya.setShadowLayer(6 * d, 0, 2 * d, koyu ? 0x66000000 : 0x33000000);
        LoxySquircle.draw(c, mR, h / 2f, mBoya);
        mBoya.clearShadowLayer();
        if (b > 0.02f) {
            // the value bubble above the held thumb
            String y = yaz(mMin + (mMax - mMin) * kesir(mMin + (mMax - mMin) * mKonum[i].value()));
            float bw = mYazi.measureText(y) + 20 * d;
            float bh = 28 * d;
            float bx = Math.max(2 * d, Math.min(getWidth() - 2 * d - bw, cx - bw / 2f));
            mR.set(bx, cy - h / 2f - 10 * d - bh, bx + bw, cy - h / 2f - 10 * d);
            float a = Math.min(1f, b);
            mBoya.setColor(koyu ? 0xFF3A3A3C : 0xFF1C1C1E);
            mBoya.setAlpha(Math.round(255 * a));
            LoxySquircle.draw(c, mR, bh / 2f, mBoya);
            mYazi.setColor(0xFFFFFFFF);
            mYazi.setAlpha(Math.round(255 * a));
            c.drawText(y, mR.centerX(), ParcaYazi.ortaTaban(mYazi, mR.centerY()), mYazi);
        }
    }

    // ------------------------------------------------------------------ touch

    private void tasi(int i, float hedefK, boolean yayla) {
        float diger = mKonum[1 - i].value();
        float en = aralikEnAz();
        hedefK = i == 0 ? Math.min(hedefK, diger - en) : Math.max(hedefK, diger + en);
        hedefK = Math.max(0f, Math.min(1f, hedefK));
        if (mAdim > 0) hedefK = Math.round(hedefK * mAdim) / (float) mAdim;
        if (yayla) mKonum[i].animateTo(hedefK);
        else mKonum[i].snapTo(hedefK);
        float v = mMin + (mMax - mMin) * hedefK;
        int adim = mAdim > 0 ? Math.round(hedefK * mAdim) : (hedefK <= 0f ? 0 : hedefK >= 1f ? 2 : 1);
        if (adim != mSonAdim[i] && (mAdim > 0 || adim != 1)) {
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
        mSonAdim[i] = adim;
        if (v != mDeger[i]) {
            mDeger[i] = v;
            if (mDinleyici != null) mDinleyici.degisti(this, mDeger[0], mDeger[1], true);
            sendAccessibilityEventForVirtualView(i, AccessibilityEvent.TYPE_VIEW_SELECTED);
        }
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                float xa = x(mKonum[0].value());
                float xb = x(mKonum[1].value());
                float ex = e.getX();
                // the nearer thumb; on a tie the one that can move toward the finger
                if (Math.abs(ex - xa) == Math.abs(ex - xb)) mTutulan = ex < xa ? 0 : 1;
                else mTutulan = Math.abs(ex - xa) < Math.abs(ex - xb) ? 0 : 1;
                if (rtl() && Math.abs(ex - xa) == Math.abs(ex - xb)) mTutulan = 1 - mTutulan;
                mBasili[mTutulan].animateTo(1f);
                getParent().requestDisallowInterceptTouchEvent(true);
                tasi(mTutulan, k(ex), true);
                return true;
            }
            case MotionEvent.ACTION_MOVE:
                if (mTutulan >= 0) tasi(mTutulan, k(e.getX()), false);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (mTutulan >= 0) {
                    mBasili[mTutulan].animateTo(0f);
                    mTutulan = -1;
                }
                invalidate();
                return true;
            default:
                return true;
        }
    }

    // ------------------------------------------------------------------ accessibility: two virtual thumbs

    private void sendAccessibilityEventForVirtualView(int id, int tur) {
        if (!isAttachedToWindow() || getParent() == null) return;
        AccessibilityEvent ev = AccessibilityEvent.obtain(tur);
        ev.setPackageName(getContext().getPackageName());
        ev.setSource(this, id);
        ev.setClassName(android.widget.SeekBar.class.getName());
        ev.getText().add(adi(id) + ", " + yaz(mDeger[id]));
        getParent().requestSendAccessibilityEvent(this, ev);
    }

    private String adi(int i) {
        return i == 0 ? "Alt sınır" : "Üst sınır";
    }

    @Override
    public AccessibilityNodeProvider getAccessibilityNodeProvider() {
        return new AccessibilityNodeProvider() {
            @Override
            public AccessibilityNodeInfo createAccessibilityNodeInfo(int id) {
                if (id == View.NO_ID) {
                    AccessibilityNodeInfo info = AccessibilityNodeInfo.obtain(ParcaAralikKaydirici.this);
                    onInitializeAccessibilityNodeInfo(info);
                    info.addChild(ParcaAralikKaydirici.this, 0);
                    info.addChild(ParcaAralikKaydirici.this, 1);
                    return info;
                }
                AccessibilityNodeInfo info = AccessibilityNodeInfo.obtain(ParcaAralikKaydirici.this, id);
                info.setPackageName(getContext().getPackageName());
                info.setClassName(android.widget.SeekBar.class.getName());
                info.setParent(ParcaAralikKaydirici.this);
                info.setContentDescription(adi(id));
                info.setStateDescription(yaz(mDeger[id]));
                info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(
                        AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_FLOAT, mMin, mMax, mDeger[id]));
                float cx = x(mKonum[id].value());
                int[] konum = new int[2];
                getLocationOnScreen(konum);
                Rect r = new Rect(Math.round(cx - 22 * d), Math.round(mRay.centerY() - 22 * d),
                        Math.round(cx + 22 * d), Math.round(mRay.centerY() + 22 * d));
                info.setBoundsInParent(r);
                r.offset(konum[0], konum[1]);
                info.setBoundsInScreen(r);
                info.setVisibleToUser(true);
                info.setEnabled(isEnabled());
                info.setFocusable(true);
                info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
                info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
                info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS);
                info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_ACCESSIBILITY_FOCUS);
                return info;
            }

            @Override
            public boolean performAction(int id, int action, Bundle args) {
                if (id == View.NO_ID) return performAccessibilityAction(action, args);
                float adim = mAdim > 0 ? 1f / mAdim : 0.05f;
                float k = mKonum[id].value();
                switch (action) {
                    case AccessibilityNodeInfo.ACTION_SCROLL_FORWARD:
                        tasi(id, k + adim, true);
                        return true;
                    case AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD:
                        tasi(id, k - adim, true);
                        return true;
                    case android.R.id.accessibilityActionSetProgress:
                        if (args == null) return false;
                        float v = args.getFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, mDeger[id]);
                        tasi(id, (v - mMin) / (mMax - mMin), true);
                        return true;
                    case AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS:
                        sendAccessibilityEventForVirtualView(id,
                                AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED);
                        return true;
                    default:
                        return false;
                }
            }
        };
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (getContentDescription() == null) info.setContentDescription("Aralık");
        info.setStateDescription(yaz(mDeger[0]) + " – " + yaz(mDeger[1]));
    }

    @Override
    protected void onDetachedFromWindow() {
        for (LoxySpringValue s : mKonum) s.stop();
        super.onDetachedFromWindow();
    }

    /** The real glass: a glass part is drawn in its stage's glass layer, not with the content. */
    @Override
    public void draw(android.graphics.Canvas c) {
        if (ParcaCamSahnesi.atla(this, c)) return;
        super.draw(c);
    }
}
