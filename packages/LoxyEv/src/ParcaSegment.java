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
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Parcelable;
import android.text.TextPaint;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxyLiquidGlass;
import com.loxy.common.LoxySpringValue;

import java.util.ArrayList;
import java.util.List;
import com.loxy.common.LoxySquircle;

/**
 * Loxy segmented control, saved from Stüdyo round "segment" v7 (user, 4 Dec: v6 "Çok iyi"; v4 "çevresini saran cam
 * bizim tam cam olmalı seçtiğimiz"; v5 "biraz daha şeffaf, biraz daha geniş"; v7 the same glass piece added to the
 * underline and chip styles).
 *
 * <p>Over content (with a {@link ParcaZemin}) the well is our glass and the selection is a pill of exactly our glass
 * (only the rim fitted to its height). When the selection changes, the pill lifts and swells 13 x 7 dp, flies to the
 * new segment on the {@link ParcaYay#SECIM} spring stretching along its speed like a drop of liquid, and settles
 * back; the labels under it magnify 14 % while the glass passes. Holding the selected segment and dragging moves the
 * pill with the finger. Without a zemin (inside a list or a form) it is drawn flat like the reference: a fill-colour
 * well and a raised white pill.
 *
 * <p>Real control: segments are separate accessibility nodes (selected state, click action), arrow keys move the
 * selection, right-to-left order, disabled segments, saved selection, haptics on change.
 */
public class ParcaSegment extends View implements ParcaZemin.Dinleyici, CamliParca {

    public enum Bicim {
        /** Glass well, our glass pill (default). */
        STANDART(36f, 14f),
        /** A white pill at rest that turns into glass while it moves. */
        BEYAZ_HAP(36f, 14f),
        /** The pill carries the accent colour as a tint on the glass. */
        VURGU(36f, 14f),
        /** A short white line under the selected label; the glass piece appears while switching. */
        ALT_CIZGI(44f, 15f),
        /** Page-title size (two wide segments). */
        BUYUK(44f, 15f),
        /** Compact (calendar ranges). */
        KUCUK(30f, 12f),
        /** Separate glass chips; a glass capsule travels between them while switching. */
        JETON(36f, 15f);

        final float yukseklik;
        final float yazi;

        Bicim(float yukseklik, float yazi) {
            this.yukseklik = yukseklik;
            this.yazi = yazi;
        }
    }

    public interface Dinleyici {
        void secildi(ParcaSegment s, int indeks, boolean kullanici);
    }

    private static final class Oge {
        String yazi;
        ParcaSembol sembol;
        boolean etkin = true;
        final RectF kutu = new RectF();
    }

    /** THE glass for the travelling selection piece (the same material, ParcaMercek). */
    private final ParcaMercek mMercek = new ParcaMercek(this);

    /** Room kept around the well for the swell of the travelling pill. */
    private static final float PAY_YATAY_DP = 15f;
    private static final float PAY_DIKEY_DP = 9f;

    private final float mDensity;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mText = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mKuyu = new RectF();
    private final RectF mTmp = new RectF();
    private final List<Oge> mOgeler = new ArrayList<>();
    private final LoxySpringValue mKonum;
    private final LoxySpringValue mSisme;
    private Bicim mBicim = Bicim.STANDART;
    private ParcaZemin mZemin;
    private Boolean mKoyuZorla;
    private int mVurgu;
    private int mSecili;
    private float mHiz;
    private boolean mSurukleniyor;
    private float mParlaklik = 0.3f;
    private Dinleyici mDinleyici;
    private int mOdakSanal = -1;
    /** Label scale of chips that had to shrink to fit. */
    private float mJetonOlcek = 1f;

    public ParcaSegment(Context context) {
        this(context, null);
    }

    public ParcaSegment(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDensity = getResources().getDisplayMetrics().density;
        camSekli();
        mSisme = new LoxySpringValue(0f, ParcaYay.uygun(context, ParcaYay.SISME), (v, vel, s) -> invalidate());
        mKonum = new LoxySpringValue(0f, ParcaYay.uygun(context, ParcaYay.SECIM), (v, vel, s) -> {
            mHiz = vel;
            if (s && !mSurukleniyor) mSisme.animateTo(0f);
            invalidate();
        });
        mVurgu = LoxyColors.pick(LoxyColors.BLUE, koyu());
        mText.setTextAlign(Paint.Align.CENTER);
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

    /** Text segments. */
    public void setOgeler(String... yazilar) {
        mOgeler.clear();
        for (String y : yazilar) {
            Oge o = new Oge();
            o.yazi = y;
            mOgeler.add(o);
        }
        mSecili = Math.min(mSecili, Math.max(0, mOgeler.size() - 1));
        mKonum.snapTo(mSecili);
        requestLayout();
        invalidate();
    }

    /** Symbol segments; [aciklamalar] are read by accessibility. */
    public void setSembolOgeler(int[] semboller, String[] aciklamalar) {
        mOgeler.clear();
        for (int i = 0; i < semboller.length; i++) {
            Oge o = new Oge();
            o.sembol = ParcaSembol.of(semboller[i], ParcaSembol.Agirlik.ORTA);
            o.yazi = aciklamalar != null && i < aciklamalar.length ? aciklamalar[i] : "";
            mOgeler.add(o);
        }
        mSecili = Math.min(mSecili, Math.max(0, mOgeler.size() - 1));
        mKonum.snapTo(mSecili);
        requestLayout();
        invalidate();
    }

    public void setEtkin(int indeks, boolean etkin) {
        if (indeks >= 0 && indeks < mOgeler.size()) mOgeler.get(indeks).etkin = etkin;
        invalidate();
    }

    @Override
    public void zeminDegisti(ParcaZemin z) {
        invalidate();
    }

    public void setKoyu(Boolean koyu) {
        mKoyuZorla = koyu;
        mVurgu = LoxyColors.pick(LoxyColors.BLUE, koyu());
        invalidate();
    }

    public void setDinleyici(Dinleyici d) {
        mDinleyici = d;
    }

    public int getSecili() {
        return mSecili;
    }

    public void setSecili(int indeks) {
        sec(indeks, false, isAttachedToWindow() && isLaidOut());
    }

    private void sec(int indeks, boolean kullanici, boolean animasyon) {
        if (indeks < 0 || indeks >= mOgeler.size() || !mOgeler.get(indeks).etkin) return;
        boolean degisti = indeks != mSecili;
        mSecili = indeks;
        if (animasyon) {
            if (degisti) mSisme.animateTo(1f);
            mKonum.animateTo(indeks);
        } else {
            mKonum.snapTo(indeks);
            mSisme.snapTo(0f);
        }
        if (degisti) {
            if (kullanici) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            ParcaSembol ps = mOgeler.get(indeks).sembol;
            if (ps != null && kullanici) ps.setKoyu(koyu()).oynat(this);
            if (mDinleyici != null) mDinleyici.secildi(this, indeks, kullanici);
            sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_SELECTED);
        }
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

    /** Whether THE glass is behind this segment (ParcaCamKatmani); the segment then draws no well of its own. */
    private boolean cam() {
        return ParcaCam.camli(this);
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        mText.setTextSize(mBicim.yazi * mDensity);
        mText.setTypeface(Typeface.create(Typeface.DEFAULT, 600, false));
        float enGenis = 0f;
        for (Oge o : mOgeler) enGenis = Math.max(enGenis, o.sembol != null ? 24 * mDensity : mText.measureText(o.yazi));
        float istenen;
        if (mBicim == Bicim.JETON) {
            istenen = 0f;
            for (Oge o : mOgeler) istenen += mText.measureText(o.yazi) + 38 * mDensity;
        } else {
            istenen = mOgeler.size() * (enGenis + 28 * mDensity);
        }
        // room for the travelling pill's swell (13 x 7 dp) on every side
        int w = resolveSize(Math.round(istenen + 2 * PAY_YATAY_DP * mDensity) + getPaddingLeft() + getPaddingRight(),
                wSpec);
        int h = resolveSize(Math.round(Math.max(44f, mBicim.yukseklik + 2 * PAY_DIKEY_DP) * mDensity)
                + getPaddingTop() + getPaddingBottom(), hSpec);
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        float wh = mBicim.yukseklik * mDensity;
        float cy = getPaddingTop() + (h - getPaddingTop() - getPaddingBottom()) / 2f;
        float pay = PAY_YATAY_DP * mDensity;
        mKuyu.set(getPaddingLeft() + pay, cy - wh / 2f, w - getPaddingRight() - pay, cy + wh / 2f);
        if (mBicim == Bicim.JETON) {
            // chips that do not fit get a smaller label (never cut at the view edge)
            mJetonOlcek = 1f;
            mText.setTextSize(mBicim.yazi * mDensity);
            float toplam = 0f;
            for (Oge o : mOgeler) toplam += mText.measureText(o.yazi) + 30 * mDensity + 8 * mDensity;
            toplam -= 8 * mDensity;
            if (toplam > mKuyu.width() && toplam > 0) mJetonOlcek = Math.max(0.7f, mKuyu.width() / toplam);
            mText.setTextSize(mBicim.yazi * mDensity * mJetonOlcek);
            float x = mKuyu.left;
            for (Oge o : mOgeler) {
                float tw = mText.measureText(o.yazi) + 30 * mDensity * mJetonOlcek;
                o.kutu.set(x, mKuyu.top, x + tw, mKuyu.bottom);
                x += tw + 8 * mDensity * mJetonOlcek;
            }
            if (rtl()) {
                for (Oge o : mOgeler) {
                    float l = w - o.kutu.right;
                    o.kutu.offsetTo(l, o.kutu.top);
                }
            }
        }
        zeminiEsle();
        invalidateOutline();
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        zeminiEsle();
    }

    private void zeminiEsle() {
        // nothing to map: THE glass does it by itself
    }

    /** The glass shape: the well (for chips, the capsule around all of them). */
    private void camSekli() {
        setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                RectF r = new RectF(mKuyu);
                if (mBicim == Bicim.JETON && !mOgeler.isEmpty()) {
                    r.set(mOgeler.get(0).kutu);
                    for (Oge g : mOgeler) r.union(g.kutu);
                    r.inset(-4f * mDensity, -4f * mDensity);
                }
                o.setRoundRect(Math.round(r.left), Math.round(r.top), Math.round(r.right), Math.round(r.bottom),
                        r.height() / 2f);
            }
        });
    }

    private float seg() {
        return mKuyu.width() / Math.max(1, mOgeler.size());
    }

    /** Segment index [i] to its left edge, honouring right-to-left order. */
    private float segSol(float i) {
        float s = seg();
        return rtl() ? mKuyu.right - s * (i + 1f) : mKuyu.left + s * i;
    }

    private RectF hap() {
        float s = seg();
        float ic = 3f * mDensity;
        float x = segSol(mKonum.value());
        RectF r = new RectF(x + ic, mKuyu.top + ic, x + s - ic, mKuyu.bottom - ic);
        float gerilme = ParcaYay.gerilme(mHiz) * ParcaYay.sismeCarpani(getContext());
        r.inset(-s * gerilme / 2f, r.height() * gerilme * 0.12f);
        return r;
    }



    /** Label colour on glass: decided by the glass core (same for every part). */
    private int camYazi() {
        return koyu() ? 0xFFFFFFFF : 0xE6000000;
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void onDraw(Canvas c) {
        if (mOgeler.isEmpty()) return;
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        if (!isEnabled()) c.saveLayerAlpha(null, 110);
        // the swell always settles back once the pill has arrived and no finger is down (it could stay swollen
        // after a tap on another item)
        if (!mSurukleniyor && !isPressed() && Math.abs(mKonum.value() - mSecili) < 0.002f && mSisme.value() > 0.002f) {
            mSisme.animateTo(0f);
        }
        float sisme = Math.max(0f, Math.min(1.15f, mSisme.value())) * ParcaYay.sismeCarpani(getContext());
        float s1 = Math.min(1f, sisme);
        if (mBicim == Bicim.JETON) {
            jetonlar(c, koyu, ramp, s1);
        } else if (!cam()) {
            duz(c, koyu, ramp, s1);
        } else {
            // THE glass is the well; the segment draws its selection on it
            if (mBicim == Bicim.ALT_CIZGI) {
                float s = seg();
                float x = segSol(mKonum.value());
                mPaint.setColor(camYazi());
                LoxySquircle.draw(c, x + s * 0.25f, mKuyu.bottom - 7f * mDensity, x + s * 0.75f, mKuyu.bottom - 4.5f * mDensity, 1.25f * mDensity, mPaint);
                if (s1 > 0.01f) {
                    RectF h = hap();
                    h.inset(-ParcaYay.Sisme.SECIM_YATAY_DP * mDensity * s1, -ParcaYay.Sisme.SECIM_DIKEY_DP * mDensity * s1);
                    mMercek.cizCam(c, h, h.height() / 2f, s1);
                }
            } else {
                RectF h = hap();
                h.inset(-ParcaYay.Sisme.SECIM_YATAY_DP * mDensity * s1, -ParcaYay.Sisme.SECIM_DIKEY_DP * mDensity * s1);
                // the selection is THE glass (a piece of the same material): at rest it carries the kind's colour,
                // while it travels it lifts, swells and bends what is behind, then settles
                mMercek.cizCam(c, h, h.height() / 2f, s1);
                int dolgu;
                if (mBicim == Bicim.VURGU) dolgu = (mVurgu & 0x00FFFFFF) | (Math.round(255 * (0.92f - 0.55f * s1)) << 24);
                else if (mBicim == Bicim.BEYAZ_HAP) dolgu = (Math.round(255 * (0.95f - 0.85f * s1)) << 24) | 0x00FFFFFF;
                else dolgu = (Math.round(255 * (koyu ? 0.16f : 0.5f) * (1f - s1)) << 24) | 0x00FFFFFF;
                if ((dolgu >>> 24) > 2) {
                    mPaint.setColor(dolgu);
                    LoxySquircle.draw(c, h, h.height() / 2f, mPaint);
                }
            }
            yazilar(c, camYazi(), s1, koyu);
        }
        if (isFocused() && !isInTouchMode()) {
            mPaint.setStyle(Paint.Style.STROKE);
            mPaint.setStrokeWidth(2f * mDensity);
            mPaint.setColor(mVurgu);
            mTmp.set(mKuyu);
            mTmp.inset(-3f * mDensity, -3f * mDensity);
            LoxySquircle.draw(c, mTmp, mTmp.height() / 2f, mPaint);
            mPaint.setStyle(Paint.Style.FILL);
        }
        if (!isEnabled()) c.restore();
    }

    /** The flat look for content areas: fill-colour well, raised pill. */
    private void duz(Canvas c, boolean koyu, LoxyColors.Ramp ramp, float s1) {
        float r = mKuyu.height() / 2f;
        mPaint.setColor(ramp.fill);
        LoxySquircle.draw(c, mKuyu, r, mPaint);
        RectF h = hap();
        float g = 1f + ParcaYay.Sisme.DUGME * s1;
        float cx = h.centerX();
        float cy = h.centerY();
        h.set(cx - h.width() * g / 2f, cy - h.height() * g / 2f, cx + h.width() * g / 2f, cy + h.height() * g / 2f);
        mPaint.setColor(koyu ? 0xFF636366 : 0xFFFFFFFF);
        mPaint.setShadowLayer(3f * mDensity, 0f, 1f * mDensity, koyu ? 0x00000000 : 0x1F000000);
        LoxySquircle.draw(c, h, h.height() / 2f, mPaint);
        mPaint.clearShadowLayer();
        yazilar(c, ramp.labelPrimary, 0f, koyu);
    }

    private void yazilar(Canvas c, int renk, float camNe, boolean koyu) {
        float s = seg();
        float boy = mBicim.yazi * mDensity;
        for (int i = 0; i < mOgeler.size(); i++) {
            Oge o = mOgeler.get(i);
            float yakin = Math.max(0f, 1f - Math.abs(mKonum.value() - i));
            float cx = segSol(i) + s / 2f;
            float buyut = 1f + 0.14f * camNe * yakin;
            int col = renk;
            if (mBicim == Bicim.BEYAZ_HAP && cam()) col = LoxyColors.mix(renk, 0xFF000000, yakin * (1f - camNe));
            if (mBicim == Bicim.ALT_CIZGI) col = LoxyColors.mix((renk & 0x00FFFFFF) | 0xB3000000, renk, yakin);
            if (!o.etkin) col = (col & 0x00FFFFFF) | 0x59000000;
            if (o.sembol != null) {
                int g = Math.round(19 * mDensity * buyut);
                o.sembol.setBounds(Math.round(cx - g / 2f), Math.round(mKuyu.centerY() - g / 2f), Math.round(cx + g / 2f),
                        Math.round(mKuyu.centerY() + g / 2f));
                o.sembol.setTint(col);
                o.sembol.draw(c);
            } else {
                mText.setTextSize(boy * buyut);
                mText.setColor(col);
                mText.setTypeface(Typeface.create(Typeface.DEFAULT, yakin > 0.5f ? 600 : 500, false));
                Paint.FontMetrics fm = mText.getFontMetrics();
                c.drawText(o.yazi, cx, mKuyu.centerY() - (fm.ascent + fm.descent) / 2f, mText);
            }
        }
    }

    private void jetonlar(Canvas c, boolean koyu, LoxyColors.Ramp ramp, float s1) {
        mText.setTextSize(mBicim.yazi * mDensity * mJetonOlcek);
        boolean camli = cam();
        for (int i = 0; i < mOgeler.size(); i++) {
            Oge o = mOgeler.get(i);
            float yakin = Math.max(0f, 1f - Math.abs(mKonum.value() - i));
            float r = o.kutu.height() / 2f;
            int yazi;
            if (camli) {
                // chips on THE glass: the selected one white, the others a faint white
                mPaint.setColor(LoxyColors.mix(0x1FFFFFFF, 0xEBFFFFFF, yakin));
                LoxySquircle.draw(c, o.kutu, r, mPaint);
                yazi = LoxyColors.mix(camYazi(), 0xFF000000, yakin);
            } else {
                mPaint.setColor(LoxyColors.mix(ramp.fill, ramp.labelPrimary, yakin));
                LoxySquircle.draw(c, o.kutu, r, mPaint);
                yazi = LoxyColors.mix(ramp.labelPrimary, koyu ? 0xFF000000 : 0xFFFFFFFF, yakin);
            }
            if (!o.etkin) yazi = (yazi & 0x00FFFFFF) | 0x59000000;
            mText.setColor(yazi);
            mText.setTypeface(Typeface.create(Typeface.DEFAULT, 500, false));
            Paint.FontMetrics fm = mText.getFontMetrics();
            c.drawText(o.yazi, o.kutu.centerX(), o.kutu.centerY() - (fm.ascent + fm.descent) / 2f, mText);
        }
        if (camli && s1 > 0.01f && mOgeler.size() > 1) {
            float p = Math.max(0f, Math.min(mOgeler.size() - 1, mKonum.value()));
            int i0 = (int) Math.floor(p);
            int i1 = Math.min(mOgeler.size() - 1, i0 + 1);
            float t = p - i0;
            RectF a = mOgeler.get(i0).kutu;
            RectF b = mOgeler.get(i1).kutu;
            RectF g = new RectF(a.left + (b.left - a.left) * t, a.top, a.right + (b.right - a.right) * t, a.bottom);
            g.inset(-10f * mDensity * s1, -6f * mDensity * s1);
            mMercek.cizCam(c, g, g.height() / 2f, s1);
        }
    }

    // ------------------------------------------------------------------ input

    private int indeksAt(float x) {
        if (mBicim == Bicim.JETON) {
            for (int i = 0; i < mOgeler.size(); i++) if (x >= mOgeler.get(i).kutu.left && x <= mOgeler.get(i).kutu.right) {
                return i;
            }
            return -1;
        }
        float f = (x - mKuyu.left) / seg();
        int i = (int) Math.floor(f);
        if (rtl()) i = mOgeler.size() - 1 - i;
        return Math.max(0, Math.min(mOgeler.size() - 1, i));
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled() || mOgeler.isEmpty()) return false;
        float x = e.getX();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                int i = indeksAt(x);
                mSurukleniyor = i == mSecili && mBicim != Bicim.JETON;
                if (mSurukleniyor) mSisme.animateTo(1f);
                setPressed(true);
                return true;
            }
            case MotionEvent.ACTION_MOVE:
                if (mSurukleniyor) {
                    float f = (x - mKuyu.left) / seg() - 0.5f;
                    if (rtl()) f = mOgeler.size() - 1 - f;
                    mKonum.snapTo(Math.max(0f, Math.min(mOgeler.size() - 1, f)));
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP: {
                setPressed(false);
                int i = mSurukleniyor ? Math.round(Math.max(0f, Math.min(mOgeler.size() - 1, mKonum.value())))
                        : indeksAt(x);
                boolean surukle = mSurukleniyor;
                mSurukleniyor = false;
                if (i >= 0 && mOgeler.get(i).etkin) {
                    if (i == mSecili) {
                        mKonum.animateTo(i);
                        if (!surukle) mSisme.animateTo(0f);
                    } else {
                        sec(i, true, true);
                    }
                } else {
                    mKonum.animateTo(mSecili);
                    mSisme.animateTo(0f);
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                setPressed(false);
                mSurukleniyor = false;
                mSisme.animateTo(0f);
                mKonum.animateTo(mSecili);
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (isEnabled()) {
            int yon = 0;
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) yon = rtl() ? -1 : 1;
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) yon = rtl() ? 1 : -1;
            if (yon != 0) {
                int i = mSecili + yon;
                while (i >= 0 && i < mOgeler.size() && !mOgeler.get(i).etkin) i += yon;
                if (i >= 0 && i < mOgeler.size()) {
                    sec(i, true, true);
                    return true;
                }
            }
        }
        return super.onKeyDown(keyCode, event);
    }

    // ------------------------------------------------------------------ accessibility (one node per segment)

    private Rect segmentKutusu(int i) {
        RectF r;
        if (mBicim == Bicim.JETON) {
            r = mOgeler.get(i).kutu;
        } else {
            float l = segSol(i);
            r = new RectF(l, mKuyu.top, l + seg(), mKuyu.bottom);
        }
        return new Rect(Math.round(r.left), Math.round(r.top), Math.round(r.right), Math.round(r.bottom));
    }

    @Override
    public AccessibilityNodeProvider getAccessibilityNodeProvider() {
        return new AccessibilityNodeProvider() {
            @Override
            public AccessibilityNodeInfo createAccessibilityNodeInfo(int id) {
                if (id == View.NO_ID) {
                    AccessibilityNodeInfo info = AccessibilityNodeInfo.obtain(ParcaSegment.this);
                    onInitializeAccessibilityNodeInfo(info);
                    for (int i = 0; i < mOgeler.size(); i++) info.addChild(ParcaSegment.this, i);
                    info.setClassName(android.widget.RadioGroup.class.getName());
                    return info;
                }
                if (id < 0 || id >= mOgeler.size()) return null;
                Oge o = mOgeler.get(id);
                AccessibilityNodeInfo info = AccessibilityNodeInfo.obtain(ParcaSegment.this, id);
                info.setPackageName(getContext().getPackageName());
                info.setClassName(android.widget.RadioButton.class.getName());
                info.setParent(ParcaSegment.this);
                info.setText(o.yazi);
                info.setCheckable(true);
                info.setChecked(id == mSecili);
                info.setSelected(id == mSecili);
                info.setEnabled(o.etkin && isEnabled());
                info.setFocusable(true);
                info.setVisibleToUser(true);
                Rect r = segmentKutusu(id);
                info.setBoundsInParent(r);
                int[] loc = new int[2];
                getLocationOnScreen(loc);
                r.offset(loc[0], loc[1]);
                info.setBoundsInScreen(r);
                info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);
                info.addAction(mOdakSanal == id ? AccessibilityNodeInfo.AccessibilityAction.ACTION_CLEAR_ACCESSIBILITY_FOCUS
                        : AccessibilityNodeInfo.AccessibilityAction.ACTION_ACCESSIBILITY_FOCUS);
                info.setAccessibilityFocused(mOdakSanal == id);
                return info;
            }

            @Override
            public boolean performAction(int id, int action, Bundle args) {
                if (id == View.NO_ID) return ParcaSegment.this.performAccessibilityAction(action, args);
                if (id < 0 || id >= mOgeler.size()) return false;
                switch (action) {
                    case AccessibilityNodeInfo.ACTION_CLICK:
                        sec(id, true, true);
                        return true;
                    case AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS:
                        mOdakSanal = id;
                        invalidate();
                        return true;
                    case AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS:
                        if (mOdakSanal == id) mOdakSanal = -1;
                        invalidate();
                        return true;
                    default:
                        return false;
                }
            }
        };
    }

    // ------------------------------------------------------------------ state

    @Override
    protected Parcelable onSaveInstanceState() {
        Bundle b = new Bundle();
        b.putParcelable("ust", super.onSaveInstanceState());
        b.putInt("secili", mSecili);
        return b;
    }

    @Override
    protected void onRestoreInstanceState(Parcelable state) {
        if (state instanceof Bundle) {
            Bundle b = (Bundle) state;
            super.onRestoreInstanceState(b.getParcelable("ust"));
            mSecili = Math.max(0, Math.min(Math.max(0, mOgeler.size() - 1), b.getInt("secili")));
            mKonum.snapTo(mSecili);
        } else {
            super.onRestoreInstanceState(state);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
    }

    @Override
    protected void onDetachedFromWindow() {
        mKonum.stop();
        mSisme.stop();
        mKonum.snapTo(mSecili);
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
