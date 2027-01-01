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
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

import java.util.ArrayList;
import java.util.List;

/**
 * Chip / filter pill (item 161.2, "Çip / filtre hapı"): a small capsule that is selected or not, with an optional
 * symbol in front and an optional remove "×" at the end.
 *
 * <p>Off: the theme's fill colour, primary label. On: the accent itself (item 414) with the label that reads on it and
 * a tick that is written in where the symbol was (or in front, if none). With glass
 * ({@link #setLiquidGlass}) the chip is our glass and "on" carries the accent inside it. Press: swells on
 * {@link ParcaYay#BASMA}. The "×" is its own touch target (32 dp); removing folds the chip to nothing on a spring
 * before it tells the listener, so a row of chips closes the gap smoothly.
 *
 * <p>{@link Grup} lays chips out in lines (wrapping) and can make them single-choice; it is what a filter bar or a
 * tag field uses.
 */
public class ParcaCip extends View implements CamliParca {

    public interface Dinleyici {
        default void secimDegisti(ParcaCip c, boolean secili) {
        }

        default void kaldirildi(ParcaCip c) {
        }
    }

    private final float d;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mYazi;
    private final RectF mGovde = new RectF();
    private final RectF mR = new RectF();
    private final LoxySpringValue mBasili;
    private final LoxySpringValue mSecim;
    private final LoxySpringValue mKatlanma;
    private String mMetin = "";
    private ParcaSembol mSembol;
    private Drawable mSimge;
    private final ParcaSembol mTik = ParcaSembol.of(ParcaSembol.ONAY, ParcaSembol.Agirlik.KALIN);
    private final ParcaSembol mCarpi = ParcaSembol.of(ParcaSembol.KAPAT, ParcaSembol.Agirlik.YARI_KALIN);
    private boolean mSecili;
    private boolean mSecilebilir = true;
    private boolean mKaldirilabilir;
    private boolean mCarpiBasili;
    private Integer mVurgu;
    private Boolean mKoyuZorla;
    private boolean mDolu;
    private boolean mDaire;
    private float mBoy = 34f;
    private Dinleyici mDinleyici;

    public ParcaCip(Context c) {
        this(c, null);
    }

    public ParcaCip(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        mYazi = ParcaYazi.boya(ParcaYazi.Stil.ALT_BASLIK_KALIN, d);
        mYazi.setTextAlign(Paint.Align.LEFT);
        mBasili = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.BASMA), (v, h, s) -> invalidate());
        mSecim = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.SECIM), (v, h, s) -> {
            mTik.setCizim(Math.max(0f, Math.min(1f, v)));
            if (!mDolu) requestLayout();
            invalidate();
        });
        mKatlanma = new LoxySpringValue(1f, ParcaYay.uygun(c, ParcaYay.APPLE_SMOOTH), (v, h, s) -> {
            setAlpha(Math.max(0f, Math.min(1f, v)));
            requestLayout();
            if (s && v <= 0.001f) {
                setVisibility(GONE);
                if (mDinleyici != null) mDinleyici.kaldirildi(this);
            }
        });
        setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                o.setRoundRect(Math.round(mGovde.left), Math.round(mGovde.top), Math.round(mGovde.right),
                        Math.round(mGovde.bottom), mGovde.height() / 2f);
            }
        });
        setClickable(true);
        setFocusable(true);
    }

    // ------------------------------------------------------------------ API (chainable)

    public ParcaCip metin(String m) {
        mMetin = m == null ? "" : m;
        requestLayout();
        invalidate();
        return this;
    }

    public String metin() {
        return mMetin;
    }

    public ParcaCip sembol(int s) {
        mSembol = s < 0 ? null : ParcaSembol.of(s, ParcaSembol.Agirlik.YARI_KALIN);
        requestLayout();
        invalidate();
        return this;
    }

    /** A picture in its own colours in front of the text, an app's icon; it stays when the chip is on. */
    public ParcaCip simge(Drawable s) {
        if (s == mSimge) return this;
        mSimge = s;
        requestLayout();
        invalidate();
        return this;
    }

    /** False: a plain tag that only shows (and maybe removes), never turns on. */
    public ParcaCip secilebilir(boolean s) {
        mSecilebilir = s;
        return this;
    }

    public ParcaCip kaldirilabilir(boolean k) {
        mKaldirilabilir = k;
        requestLayout();
        invalidate();
        return this;
    }

    public ParcaCip secili(boolean s, boolean animasyon) {
        mSecili = s;
        if (animasyon) mSecim.animateTo(s ? 1f : 0f);
        else mSecim.snapTo(s ? 1f : 0f);
        mTik.setCizim(s ? 1f : 0f);
        refreshDrawableState();
        requestLayout();
        invalidate();
        return this;
    }

    public boolean secili() {
        return mSecili;
    }

    public ParcaCip vurgu(int r) {
        mVurgu = r;
        invalidate();
        return this;
    }

    public ParcaCip koyu(Boolean k) {
        mKoyuZorla = k;
        invalidate();
        return this;
    }

    /**
     * One of the options of a choice: the chosen one is filled with the accent and has no tick, so that no chip changes
     * its width and none jumps to another line.
     */
    public ParcaCip dolu(boolean dolu) {
        mDolu = dolu;
        requestLayout();
        invalidate();
        return this;
    }

    /** Height in dp; 34 is the filter bar's. */
    public ParcaCip boy(float dp) {
        mBoy = dp;
        requestLayout();
        return this;
    }

    /** As wide as it is high, with its one or two letters in the middle: a day of the week. */
    public ParcaCip daire(boolean daire) {
        mDaire = daire;
        requestLayout();
        invalidate();
        return this;
    }

    /** Letters of its own (a chip that stands for a typeface); null = the system's. */
    public ParcaCip yuz(android.graphics.Typeface yuz) {
        mYazi.setTypeface(yuz != null ? yuz : ParcaYazi.boya(ParcaYazi.Stil.ALT_BASLIK_KALIN, d).getTypeface());
        requestLayout();
        invalidate();
        return this;
    }

    public ParcaCip dinleyici(Dinleyici l) {
        mDinleyici = l;
        return this;
    }

    /** Folds the chip away on a spring, then tells the listener (the chip is GONE by then). */
    public void kaldir() {
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        mKatlanma.animateTo(0f);
        announceForAccessibility(mMetin + " kaldırıldı");
    }

    // ------------------------------------------------------------------ measuring

    private float onEn() {
        // the leading slot: the symbol, or the tick growing in while selected (when there is no symbol)
        float s = Math.max(0f, Math.min(1f, mSecim.value()));
        if (mSimge != null) return 22 * d + 2 * d;
        if (mSembol != null) return 18 * d + 6 * d;
        return mDolu ? 0f : (18 * d + 6 * d) * s;
    }

    private float sonEn() {
        return mKaldirilabilir ? 18 * d + 4 * d : 0f;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        float k = Math.max(0f, Math.min(1f, mKatlanma.value()));
        float w = mDaire ? mBoy * d - 1f
                : 14 * d + onEn() + mYazi.measureText(mMetin) + sonEn() + (mKaldirilabilir ? 8 * d : 14 * d);
        int pad = Math.round(4 * d);
        // never narrower than the text, not by a part of a pixel either: the name would end in dots
        int ww = (int) Math.ceil((w + 8 * d) * k) + 1;
        int hh = Math.round(mBoy * d + 2 * pad);
        setMeasuredDimension(resolveSize(ww, wSpec), resolveSize(hh, hSpec));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        float pad = 4 * d;
        mGovde.set(pad, pad, w - pad, h - pad);
        invalidateOutline();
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
        int vurgu = mVurgu != null ? mVurgu : ParcaVurgu.renk(getContext());
        float s = Math.max(0f, Math.min(1f, mSecim.value()));
        float b = Math.max(0f, Math.min(1.2f, mBasili.value()));
        float k = 1f + 0.06f * b;
        mR.set(mGovde);
        float cx = mR.centerX();
        float cy = mR.centerY();
        float gw = Math.min(mR.width() * k, getWidth() - 1f);
        float gh = Math.min(mR.height() * k, getHeight() - 1f);
        mR.set(cx - gw / 2f, cy - gh / 2f, cx + gw / 2f, cy + gh / 2f);
        float r = mR.height() / 2f;
        int kapali = ramp.fill | 0xFF000000 & ramp.fill;
        // a chosen chip is the colour itself, never a dim shade of it (item 414)
        if (SistemCam.camMi(this)) {
            SistemCam.ton(this, s > 0.01f ? (vurgu & 0x00FFFFFF) | (Math.round(255 * s) << 24) : 0);
        } else if (cam) {
            // in a picture whose glass is painted for it
            if (s > 0.01f) {
                mBoya.setColor((vurgu & 0x00FFFFFF) | (Math.round(255 * s) << 24));
                ParcaKenar.govde(c, mR, r, mBoya, koyu, d);
            }
        } else {
            mBoya.setColor(LoxyColors.mix(LoxyColors.mix(kapali, vurgu, s), 0xFF000000, 0.08f * Math.min(1f, b)));
            ParcaKenar.govde(c, mR, r, mBoya, koyu, d);
        }
        int yazi = LoxyColors.mix(ramp.labelPrimary, LoxyColors.onColor(vurgu), s);
        if (cam && s < 0.5f) yazi = koyu ? 0xFFFFFFFF : 0xE6000000;
        float x = mR.left + 14 * d;
        float g = 18 * d;
        if (mSimge != null) {
            float gs = 22 * d;
            mSimge.setBounds(Math.round(x - 4 * d), Math.round(cy - gs / 2f), Math.round(x - 4 * d + gs), Math.round(cy + gs / 2f));
            mSimge.draw(c);
            x += gs + 6 * d - 4 * d;
        } else if (mSembol != null) {
            if (s > 0.01f && !mDolu) {
                // the symbol turns into the tick
                float a = 1f - s;
                int gs = Math.round(g * Math.max(0.01f, a));
                mSembol.setBounds(Math.round(x + (g - gs) / 2f), Math.round(cy - gs / 2f),
                        Math.round(x + (g + gs) / 2f), Math.round(cy + gs / 2f));
                mSembol.setTint(yazi);
                mSembol.setAlpha(Math.round(255 * a));
                mSembol.draw(c);
                mSembol.setAlpha(255);
                mTik.setBounds(Math.round(x), Math.round(cy - g / 2f), Math.round(x + g), Math.round(cy + g / 2f));
                mTik.setTint(yazi);
                mTik.draw(c);
            } else {
                mSembol.setBounds(Math.round(x), Math.round(cy - g / 2f), Math.round(x + g), Math.round(cy + g / 2f));
                mSembol.setTint(yazi);
                mSembol.draw(c);
            }
            x += g + 6 * d;
        } else if (s > 0.01f && !mDolu) {
            mTik.setBounds(Math.round(x), Math.round(cy - g / 2f), Math.round(x + g), Math.round(cy + g / 2f));
            mTik.setTint(yazi);
            mTik.setAlpha(Math.round(255 * s));
            mTik.draw(c);
            mTik.setAlpha(255);
            x += (g + 6 * d) * s;
        }
        mYazi.setColor(yazi);
        if (mDaire) {
            c.drawText(mMetin, cx - mYazi.measureText(mMetin) / 2f, ParcaYazi.ortaTaban(mYazi, cy), mYazi);
            return;
        }
        float bos =mR.right - x - sonEn() - (mKaldirilabilir ? 8 * d : 14 * d);
        String m = TextUtils.ellipsize(mMetin, mYazi, Math.max(0f, bos), TextUtils.TruncateAt.END).toString();
        c.drawText(m, x, ParcaYazi.ortaTaban(mYazi, cy), mYazi);
        if (mKaldirilabilir) {
            float xr = mR.right - 8 * d - 18 * d;
            if (mCarpiBasili) {
                mBoya.setColor((yazi & 0x00FFFFFF) | 0x22000000);
                c.drawCircle(xr + 9 * d, cy, 13 * d, mBoya);
            }
            int cg = Math.round(13 * d);
            mCarpi.setBounds(Math.round(xr + 9 * d - cg / 2f), Math.round(cy - cg / 2f), Math.round(xr + 9 * d + cg / 2f),
                    Math.round(cy + cg / 2f));
            mCarpi.setTint((yazi & 0x00FFFFFF) | 0xB3000000);
            mCarpi.draw(c);
        }
        if (isFocused() && !isInTouchMode()) {
            mBoya.setStyle(Paint.Style.STROKE);
            mBoya.setStrokeWidth(2 * d);
            mBoya.setColor(vurgu);
            mR.inset(-3 * d, -3 * d);
            LoxySquircle.draw(c, mR, mR.height() / 2f, mBoya);
            mBoya.setStyle(Paint.Style.FILL);
        }
    }

    // ------------------------------------------------------------------ touch

    private boolean carpiUstunde(float x) {
        return mKaldirilabilir && x > mGovde.right - 32 * d;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mCarpiBasili = carpiUstunde(e.getX());
                if (!mCarpiBasili) mBasili.animateTo(1f);
                setPressed(true);
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE: {
                boolean icinde = e.getX() > -12 * d && e.getY() > -12 * d && e.getX() < getWidth() + 12 * d
                        && e.getY() < getHeight() + 12 * d;
                if (icinde != isPressed()) {
                    setPressed(icinde);
                    if (!mCarpiBasili) mBasili.animateTo(icinde ? 1f : 0f);
                    invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
                mBasili.animateTo(0f);
                if (isPressed()) {
                    setPressed(false);
                    if (mCarpiBasili) {
                        mCarpiBasili = false;
                        kaldir();
                    } else {
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        performClick();
                    }
                }
                mCarpiBasili = false;
                invalidate();
                return true;
            case MotionEvent.ACTION_CANCEL:
                mBasili.animateTo(0f);
                setPressed(false);
                mCarpiBasili = false;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean performClick() {
        boolean r = super.performClick();
        if (mSecilebilir) {
            if (getParent() instanceof Grup && ((Grup) getParent()).tekSecim && mSecili) return r;
            secili(!mSecili, true);
            if (getParent() instanceof Grup) ((Grup) getParent()).secildi(this);
            if (mDinleyici != null) mDinleyici.secimDegisti(this, mSecili);
        }
        return r;
    }

    // ------------------------------------------------------------------ accessibility

    private static final int KALDIR_KIMLIGI = View.generateViewId();

    @Override
    public CharSequence getAccessibilityClassName() {
        return mSecilebilir ? android.widget.CompoundButton.class.getName() : android.widget.Button.class.getName();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setText(mMetin);
        if (mSecilebilir) {
            info.setCheckable(true);
            info.setChecked(mSecili);
        }
        if (mKaldirilabilir) {
            info.addAction(new AccessibilityNodeInfo.AccessibilityAction(KALDIR_KIMLIGI, "Kaldır"));
        }
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle args) {
        if (action == KALDIR_KIMLIGI && mKaldirilabilir) {
            kaldir();
            return true;
        }
        return super.performAccessibilityAction(action, args);
    }

    @Override
    protected void onDetachedFromWindow() {
        mBasili.stop();
        mSecim.stop();
        super.onDetachedFromWindow();
    }

    // ------------------------------------------------------------------ the group: wrapping lines of chips

    /** Lays chips out in wrapping lines (8 dp apart); optionally single-choice. */
    public static class Grup extends ViewGroup {
        final float d;
        boolean tekSecim;
        private Runnable mDegisti;

        public Grup(Context c) {
            super(c);
            d = getResources().getDisplayMetrics().density;
            setClipChildren(false);
            setClipToPadding(false);
        }

        public Grup tekSecim(boolean t) {
            tekSecim = t;
            return this;
        }

        /** Runs when any chip's selection changes or a chip is removed. */
        public Grup degisince(Runnable r) {
            mDegisti = r;
            return this;
        }

        public ParcaCip ekle(String metin, int sembol) {
            ParcaCip c = new ParcaCip(getContext()).metin(metin).sembol(sembol);
            addView(c);
            return c;
        }

        void secildi(ParcaCip c) {
            if (tekSecim && c.secili()) {
                for (int i = 0; i < getChildCount(); i++) {
                    View v = getChildAt(i);
                    if (v != c && v instanceof ParcaCip && ((ParcaCip) v).secili()) ((ParcaCip) v).secili(false, true);
                }
            }
            if (mDegisti != null) mDegisti.run();
        }

        @Override
        public void onViewRemoved(View v) {
            super.onViewRemoved(v);
            if (mDegisti != null) mDegisti.run();
        }

        public List<ParcaCip> secililer() {
            List<ParcaCip> l = new ArrayList<>();
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                if (v instanceof ParcaCip && v.getVisibility() != GONE && ((ParcaCip) v).secili()) l.add((ParcaCip) v);
            }
            return l;
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int max = MeasureSpec.getSize(wSpec) - getPaddingLeft() - getPaddingRight();
            if (MeasureSpec.getMode(wSpec) == MeasureSpec.UNSPECIFIED) max = Integer.MAX_VALUE;
            int x = 0;
            int y = 0;
            int satirH = 0;
            int enGenis = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                if (v.getVisibility() == GONE) continue;
                v.measure(MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST), MeasureSpec.UNSPECIFIED);
                int w = v.getMeasuredWidth();
                if (x > 0 && x + w > max) {
                    x = 0;
                    y += satirH;
                    satirH = 0;
                }
                x += w;
                enGenis = Math.max(enGenis, x);
                satirH = Math.max(satirH, v.getMeasuredHeight());
            }
            int h = y + satirH + getPaddingTop() + getPaddingBottom();
            int w = MeasureSpec.getMode(wSpec) == MeasureSpec.EXACTLY ? MeasureSpec.getSize(wSpec)
                    : enGenis + getPaddingLeft() + getPaddingRight();
            setMeasuredDimension(w, resolveSize(h, hSpec));
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int max = r - l - getPaddingLeft() - getPaddingRight();
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            int x = 0;
            int y = getPaddingTop();
            int satirH = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                if (v.getVisibility() == GONE) continue;
                int w = v.getMeasuredWidth();
                int h = v.getMeasuredHeight();
                if (x > 0 && x + w > max) {
                    x = 0;
                    y += satirH;
                    satirH = 0;
                }
                int left = rtl ? r - l - getPaddingRight() - x - w : getPaddingLeft() + x;
                v.layout(left, y, left + w, y + h);
                x += w;
                satirH = Math.max(satirH, h);
            }
        }
    }
}
