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
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;

import java.util.ArrayList;
import java.util.List;
import com.loxy.common.LoxySquircle;

/**
 * A toolbar item group (item 161.14, reference toolbars): two or three actions sharing one capsule — "Undo Redo",
 * "Filter ⋯", "Edit Share". The reference's rules, kept here: symbols and text never mix inside one group; each
 * symbol has a spoken label; groups are separated by a fixed gap; the capsule is 44 dp tall, symbols 20 dp, 44 dp
 * per item.
 *
 * <p>Under the finger a highlight slides to the touched item on the {@link ParcaYay#SECIM} spring and the whole
 * group swells a little and settles. With {@link #setLiquidGlass} the capsule is our glass
 * ({@link ParcaCamTarifi.Dugme#GRUP}) and the highlight a small clear lens ({@link ParcaCamTarifi.Dugme#GRUP_VURGU}).
 */
public class ParcaDugmeGrubu extends View implements CamliParca {

    public interface Dinleyici {
        void tiklandi(ParcaDugmeGrubu g, int indeks);
    }

    private static final class Oge {
        ParcaSembol sembol;
        String yazi;
        String aciklama;
        final RectF kutu = new RectF();
    }

    private final float mDensity;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mText;
    private final List<Oge> mOgeler = new ArrayList<>();
    private final RectF mKapsul = new RectF();
    private final RectF mTmp = new RectF();
    private final LoxySpringValue mVurguX;
    private final LoxySpringValue mVurgu;
    private final LoxySpringValue mSisme;
    private Boolean mKoyuZorla;
    private Dinleyici mDinleyici;
    private int mBasilan = -1;
    private boolean mYazili;

    public ParcaDugmeGrubu(Context context) {
        this(context, null);
    }

    public ParcaDugmeGrubu(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDensity = getResources().getDisplayMetrics().density;
        mText = ParcaYazi.boya(ParcaYazi.Stil.GOVDE, mDensity);
        mText.setTextAlign(Paint.Align.CENTER);
        mVurguX = new LoxySpringValue(0f, ParcaYay.uygun(context, ParcaYay.SECIM), (v, vel, s) -> invalidate());
        mVurgu = new LoxySpringValue(0f, ParcaYay.uygun(context, ParcaYay.SATIR), (v, vel, s) -> invalidate());
        mSisme = new LoxySpringValue(0f, ParcaYay.uygun(context, ParcaYay.BASMA), (v, vel, s) -> invalidate());
        camSekli();
        setClickable(true);
        setFocusable(true);
        // Apple's functional layer is glass by default (Anayasa Madde 71, LOXY_SIVI_CAM_YERLERI D1)
        ParcaCam.varsayilan(this, () -> true);
    }

    public void setKoyu(Boolean k) {
        mKoyuZorla = k;
        invalidate();
    }

    public void setDinleyici(Dinleyici d) {
        mDinleyici = d;
    }

    /** Symbol items; [aciklamalar] are spoken. Replaces any items. */
    public void setSemboller(int[] semboller, String[] aciklamalar) {
        mOgeler.clear();
        mYazili = false;
        for (int i = 0; i < semboller.length; i++) {
            Oge o = new Oge();
            o.sembol = ParcaSembol.of(semboller[i], ParcaSembol.Agirlik.ORTA);
            o.aciklama = aciklamalar != null && i < aciklamalar.length ? aciklamalar[i] : null;
            mOgeler.add(o);
        }
        requestLayout();
        invalidate();
    }

    /** Text items (never mixed with symbols, reference rule). */
    public void setYazilar(String... yazilar) {
        mOgeler.clear();
        mYazili = true;
        for (String y : yazilar) {
            Oge o = new Oge();
            o.yazi = y;
            o.aciklama = y;
            mOgeler.add(o);
        }
        requestLayout();
        invalidate();
    }

    private boolean koyu() {
        if (mKoyuZorla != null) return mKoyuZorla;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    private float ogeGenisligi(Oge o) {
        if (!mYazili) return 44f * mDensity;
        return mText.measureText(o.yazi) + 24f * mDensity;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        float w = 8f * mDensity;
        for (Oge o : mOgeler) w += ogeGenisligi(o);
        w += 8f * mDensity;
        int pad = Math.round(8 * mDensity);
        setMeasuredDimension(resolveSize(Math.round(w) + 2 * pad, wSpec),
                resolveSize(Math.round(44 * mDensity) + 2 * pad, hSpec));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        float pad = 8 * mDensity;
        mKapsul.set(pad, (h - 44 * mDensity) / 2f, w - pad, (h + 44 * mDensity) / 2f);
        invalidateOutline();
        boolean r2l = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        float x = r2l ? mKapsul.right - 8 * mDensity : mKapsul.left + 8 * mDensity;
        for (Oge o : mOgeler) {
            float ow2 = ogeGenisligi(o);
            if (r2l) {
                o.kutu.set(x - ow2, mKapsul.top, x, mKapsul.bottom);
                x -= ow2;
            } else {
                o.kutu.set(x, mKapsul.top, x + ow2, mKapsul.bottom);
                x += ow2;
            }
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        float s = Math.max(0f, Math.min(1.2f, mSisme.value())) * ParcaYay.sismeCarpani(getContext());
        float k = 1f + 0.04f * s;
        mTmp.set(mKapsul.centerX() - mKapsul.width() * k / 2f, mKapsul.centerY() - mKapsul.height() * k / 2f,
                mKapsul.centerX() + mKapsul.width() * k / 2f, mKapsul.centerY() + mKapsul.height() * k / 2f);
        boolean cam = ParcaCam.camli(this);
        int ink;
        if (cam) {
            // THE glass is the capsule (ParcaCamKatmani)
            ink = koyu ? 0xFFFFFFFF : 0xE6000000;
        } else {
            mPaint.setColor(ramp.fill);
            LoxySquircle.draw(c, mTmp, mTmp.height() / 2f, mPaint);
            ink = ramp.labelPrimary;
        }
        float v = Math.max(0f, Math.min(1f, mVurgu.value()));
        if (v > 0.01f && !mOgeler.isEmpty()) {
            float hx = mVurguX.value();
            float hw = mYazili ? 0f : 40f * mDensity;
            if (mYazili && mBasilan >= 0) hw = mOgeler.get(mBasilan).kutu.width() - 4 * mDensity;
            RectF hr = new RectF(hx - hw / 2f, mKapsul.top + 2 * mDensity, hx + hw / 2f, mKapsul.bottom - 2 * mDensity);
            if (cam) {
                mPaint.setColor((Math.round(255 * 0.20f * v) << 24) | 0x00FFFFFF);
                LoxySquircle.draw(c, hr, hr.height() / 2f, mPaint);
            } else {
                mPaint.setColor(ramp.pressed);
                mPaint.setAlpha(Math.round(mPaint.getAlpha() * v));
                LoxySquircle.draw(c, hr, hr.height() / 2f, mPaint);
                mPaint.setAlpha(255);
            }
        }
        for (Oge o : mOgeler) {
            float cx = o.kutu.centerX();
            float cy = o.kutu.centerY();
            if (o.sembol != null) {
                int g = Math.round(20 * mDensity * k);
                o.sembol.setBounds(Math.round(cx - g / 2f), Math.round(cy - g / 2f), Math.round(cx + g / 2f),
                        Math.round(cy + g / 2f));
                o.sembol.setTint(ink);
                o.sembol.draw(c);
            } else {
                mText.setColor(ink);
                c.drawText(o.yazi, cx, ParcaYazi.ortaTaban(mText, cy), mText);
            }
        }
    }

    /** The glass shape: the capsule. */
    private void camSekli() {
        setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                o.setRoundRect(Math.round(mKapsul.left), Math.round(mKapsul.top), Math.round(mKapsul.right),
                        Math.round(mKapsul.bottom), mKapsul.height() / 2f);
            }
        });
    }

    private int indeks(float x) {
        for (int i = 0; i < mOgeler.size(); i++) if (x >= mOgeler.get(i).kutu.left && x <= mOgeler.get(i).kutu.right) {
            return i;
        }
        return -1;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                int i = indeks(e.getX());
                if (i < 0) return false;
                mBasilan = i;
                mVurguX.snapTo(mOgeler.get(i).kutu.centerX());
                mVurgu.animateTo(1f);
                mSisme.animateTo(1f);
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                int i = indeks(e.getX());
                if (i >= 0 && i != mBasilan) {
                    mBasilan = i;
                    mVurguX.animateTo(mOgeler.get(i).kutu.centerX());
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
                mVurgu.animateTo(0f);
                mSisme.animateTo(0f);
                if (mBasilan >= 0 && e.getY() > -16 * mDensity && e.getY() < getHeight() + 16 * mDensity) {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    ParcaSembol ps = mOgeler.get(mBasilan).sembol;
                    if (ps != null) ps.setKoyu(koyu()).oynat(this);
                    if (mDinleyici != null) mDinleyici.tiklandi(this, mBasilan);
                }
                mBasilan = -1;
                return true;
            case MotionEvent.ACTION_CANCEL:
                mVurgu.animateTo(0f);
                mSisme.animateTo(0f);
                mBasilan = -1;
                return true;
            default:
                return true;
        }
    }

    // one accessibility node per item
    @Override
    public AccessibilityNodeProvider getAccessibilityNodeProvider() {
        return new AccessibilityNodeProvider() {
            @Override
            public AccessibilityNodeInfo createAccessibilityNodeInfo(int id) {
                if (id == View.NO_ID) {
                    AccessibilityNodeInfo info = AccessibilityNodeInfo.obtain(ParcaDugmeGrubu.this);
                    onInitializeAccessibilityNodeInfo(info);
                    for (int i = 0; i < mOgeler.size(); i++) info.addChild(ParcaDugmeGrubu.this, i);
                    return info;
                }
                if (id < 0 || id >= mOgeler.size()) return null;
                Oge o = mOgeler.get(id);
                AccessibilityNodeInfo info = AccessibilityNodeInfo.obtain(ParcaDugmeGrubu.this, id);
                info.setPackageName(getContext().getPackageName());
                info.setClassName(android.widget.Button.class.getName());
                info.setParent(ParcaDugmeGrubu.this);
                info.setContentDescription(o.aciklama);
                info.setEnabled(isEnabled());
                info.setVisibleToUser(true);
                Rect r = new Rect(Math.round(o.kutu.left), Math.round(o.kutu.top), Math.round(o.kutu.right),
                        Math.round(o.kutu.bottom));
                info.setBoundsInParent(r);
                int[] loc = new int[2];
                getLocationOnScreen(loc);
                r.offset(loc[0], loc[1]);
                info.setBoundsInScreen(r);
                info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);
                return info;
            }

            @Override
            public boolean performAction(int id, int action, Bundle args) {
                if (id == View.NO_ID) return ParcaDugmeGrubu.this.performAccessibilityAction(action, args);
                if (action == AccessibilityNodeInfo.ACTION_CLICK && id >= 0 && id < mOgeler.size()) {
                    if (mDinleyici != null) mDinleyici.tiklandi(ParcaDugmeGrubu.this, id);
                    return true;
                }
                return false;
            }
        };
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
    }

    @Override
    protected void onDetachedFromWindow() {
        mVurgu.stop();
        mVurguX.stop();
        mSisme.stop();
        mVurgu.snapTo(0f);
        mSisme.snapTo(0f);
        super.onDetachedFromWindow();
    }

    /** The real glass: a glass part is drawn in its stage's glass layer, not with the content. */
    @Override
    public void draw(android.graphics.Canvas c) {
        if (ParcaCamSahnesi.atla(this, c)) return;
        super.draw(c);
    }
}
