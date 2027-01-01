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

import java.util.ArrayList;
import java.util.List;
import com.loxy.common.LoxySquircle;

/**
 * Loxy tab bar (card 161.13), rebuilt on the one glass from Stüdyo round "sekme" (v1–v4) and the user's notes:
 * <ul>
 *   <li>21: "tüm parçaların arkası bizim tasarladığımız sıvı cam olsun" — the bar is THE glass
 *       ({@code setLiquidGlass(true)}; it gives only its capsule as outline);</li>
 *   <li>25: "tüm parçalarda yay efekti kullan, biraz daha fazla genişlesin sonra geri sönsün" — the selection
 *       travels on {@link ParcaYay#SECIM}, stretching with its speed and swelling 14 x 7 dp, then settles;</li>
 *   <li>36: "güzel de seçiliyken çıkan sıvı cam olsun" — the piece that travels to the chosen tab is the same glass
 *       ({@link ParcaMercek}) and bends the tabs under it.</li>
 * </ul>
 *
 * <p>Reference metrics: a floating capsule 62 dp tall, symbols 24 dp over 10 sp labels, the selected tab in the
 * accent colour, a separate round search button at the trailing end, red badges, an
 * accessory (mini player) slot, and a minimised state (the bar shrinks to the current tab's circle while content
 * scrolls, {@link #setKucultme}). Without glass it is the flat translucent bar.
 */
public class ParcaSekmeCubugu extends View implements CamliParca {

    public interface Dinleyici {
        void secildi(ParcaSekmeCubugu c, int indeks, boolean kullanici);

        default void aramaTiklandi(ParcaSekmeCubugu c) {
        }
    }

    private static final class Sekme {
        String ad;
        ParcaSembol sembol;
        int rozet;
        final RectF kutu = new RectF();
    }

    private static final float YUKSEKLIK_DP = 62f;
    private static final float PAY_DP = 14f;
    /** How much larger the tabs look through the travelling glass (the glass file). */
    private static final String BUYUTME = "parca.tutamak.buyut_sekme";

    private final float mDensity;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mText;
    private final TextPaint mRozetYazi;
    private final List<Sekme> mSekmeler = new ArrayList<>();
    private final RectF mCubuk = new RectF();
    private final RectF mArama = new RectF();
    private final RectF mTmp = new RectF();
    private final LoxySpringValue mKonum;
    private final LoxySpringValue mSisme;
    private final LoxySpringValue mKucuk;
    private final ParcaMercek mMercek = new ParcaMercek(this);
    private ParcaSembol mAramaSembol;
    private Boolean mKoyuZorla;
    private Dinleyici mDinleyici;
    private int mSecili;
    private float mHiz;
    private boolean mAyriArama;
    private boolean mYalnizSimge;
    private boolean mVurguHap;
    private int mBasilan = -1;
    private int mOdakSanal = -1;
    private Runnable mKucultmeDinleyici;

    public ParcaSekmeCubugu(Context context) {
        this(context, null);
    }

    public ParcaSekmeCubugu(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDensity = getResources().getDisplayMetrics().density;
        mText = ParcaYazi.boya(ParcaYazi.Stil.SEKME, mDensity);
        mText.setTextAlign(Paint.Align.CENTER);
        mRozetYazi = ParcaYazi.boya(ParcaYazi.Stil.ACIKLAMA1, mDensity);
        mRozetYazi.setTextAlign(Paint.Align.CENTER);
        mRozetYazi.setTypeface(ParcaYazi.yuz(600));
        mSisme = new LoxySpringValue(0f, ParcaYay.uygun(context, ParcaYay.SISME), (v, vel, s) -> invalidate());
        mKonum = new LoxySpringValue(0f, ParcaYay.uygun(context, ParcaYay.SECIM), (v, vel, s) -> {
            mHiz = vel;
            if (s) mSisme.animateTo(0f);
            invalidate();
        });
        mKucuk = new LoxySpringValue(0f, ParcaYay.uygun(context, ParcaYay.SAYFA), (v, vel, s) -> {
            invalidateOutline();
            invalidate();
            if (mKucultmeDinleyici != null) mKucultmeDinleyici.run();
        });
        setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                RectF r = cubukSimdi();
                o.setRoundRect(Math.round(r.left), Math.round(r.top), Math.round(r.right), Math.round(r.bottom),
                        r.height() / 2f);
            }
        });
        setClickable(true);
        setFocusable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        // Apple's functional layer is glass by default (Anayasa Madde 71, LOXY_SIVI_CAM_YERLERI D1)
        ParcaCam.varsayilan(this, () -> true);
    }

    // ------------------------------------------------------------------ API

    public void setSekmeler(String[] adlar, int[] semboller) {
        mSekmeler.clear();
        for (int i = 0; i < adlar.length; i++) {
            Sekme s = new Sekme();
            s.ad = adlar[i];
            s.sembol = ParcaSembol.of(semboller[i], ParcaSembol.Agirlik.ORTA);
            mSekmeler.add(s);
        }
        mSecili = Math.min(mSecili, Math.max(0, mSekmeler.size() - 1));
        mKonum.snapTo(mSecili);
        requestLayout();
        invalidate();
    }

    /** A separate round search button at the trailing end (reference: the search tab sits apart). */
    public void setAyriArama(boolean a) {
        mAyriArama = a;
        if (a && mAramaSembol == null) mAramaSembol = ParcaSembol.of(ParcaSembol.ARA, ParcaSembol.Agirlik.YARI_KALIN);
        requestLayout();
        invalidate();
    }

    public void setYalnizSimge(boolean y) {
        mYalnizSimge = y;
        invalidate();
    }

    /** The selection carries the accent colour inside the glass. */
    public void setVurguHap(boolean v) {
        mVurguHap = v;
        invalidate();
    }

    public void setRozet(int indeks, int sayi) {
        if (indeks >= 0 && indeks < mSekmeler.size()) mSekmeler.get(indeks).rozet = sayi;
        invalidate();
    }

    /** 0 = full bar, 1 = minimised to the current tab's circle (drive it from the content's scroll). */
    public void setKucultme(float k, boolean animasyon) {
        float h = Math.max(0f, Math.min(1f, k));
        if (animasyon) mKucuk.animateTo(h);
        else mKucuk.snapTo(h);
    }

    /**
     * Minimises while [s] scrolls down and comes back when it scrolls up (or reaches the top) — the reference's
     * behaviour, on the bar's spring.
     */
    public void kaydirmayaBagla(android.widget.ScrollView s) {
        final int[] son = {s.getScrollY()};
        s.setOnScrollChangeListener((v, x, y, ox, oy) -> {
            int fark = y - son[0];
            son[0] = y;
            if (y <= 0 || fark < -6 * mDensity) setKucultme(0f, true);
            else if (fark > 8 * mDensity && y > 60 * mDensity) setKucultme(1f, true);
        });
    }

    public void setKoyu(Boolean k) {
        mKoyuZorla = k;
        invalidate();
    }

    /** How minimised the bar is now (0 full .. 1 the current tab's circle), as its spring has it. */
    public float kucultme() {
        return Math.max(0f, Math.min(1f, mKucuk.value()));
    }

    /** Called on every frame of the minimise spring (a host moving an accessory with it). */
    public void setKucultmeDinleyici(Runnable r) {
        mKucultmeDinleyici = r;
    }

    /** The bar's capsule at full size, in this view's coordinates. */
    public RectF cubukAlani(RectF out) {
        out.set(mCubuk);
        return out;
    }

    /**
     * Where an accessory (the mini player) sits when the bar is minimised: in the bar's row, between the current
     * tab's circle and the search circle, [yukseklik] tall and centred on the bar.
     */
    public RectF kucukAksesuarAlani(RectF out, float yukseklik) {
        float ara = 10 * mDensity;
        float sol = mCubuk.left + mCubuk.height() + ara;
        float sag = mAyriArama ? mArama.left - ara : mCubuk.right;
        float cy = mCubuk.centerY();
        out.set(sol, cy - yukseklik / 2f, sag, cy + yukseklik / 2f);
        return out;
    }

    public void setDinleyici(Dinleyici d) {
        mDinleyici = d;
    }

    public int getSecili() {
        return mSecili;
    }

    public void setSecili(int i) {
        sec(i, false, isAttachedToWindow() && isLaidOut());
    }

    private void sec(int i, boolean kullanici, boolean animasyon) {
        if (i < 0 || i >= mSekmeler.size()) return;
        boolean degisti = i != mSecili;
        mSecili = i;
        if (animasyon) {
            if (degisti) mSisme.animateTo(1f);
            mKonum.animateTo(i);
        } else {
            mKonum.snapTo(i);
        }
        if (degisti) {
            if (kullanici) {
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                mSekmeler.get(i).sembol.setKoyu(koyu()).oynat(this);
            }
            if (mDinleyici != null) mDinleyici.secildi(this, i, kullanici);
            sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_SELECTED);
        }
        invalidate();
    }

    // ------------------------------------------------------------------ layout

    private boolean koyu() {
        if (mKoyuZorla != null) return mKoyuZorla;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int h = Math.round((YUKSEKLIK_DP + 2 * PAY_DP) * mDensity) + getPaddingTop() + getPaddingBottom();
        setMeasuredDimension(MeasureSpec.getSize(wSpec), resolveSize(h, hSpec));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        float pay = PAY_DP * mDensity;
        float bh = YUKSEKLIK_DP * mDensity;
        float top = getPaddingTop() + pay;
        float sag = w - getPaddingRight() - pay;
        if (mAyriArama) {
            mArama.set(sag - bh, top, sag, top + bh);
            sag -= bh + 10 * mDensity;
        } else {
            mArama.setEmpty();
        }
        mCubuk.set(getPaddingLeft() + pay, top, sag, top + bh);
        float slot = mCubuk.width() / Math.max(1, mSekmeler.size());
        for (int i = 0; i < mSekmeler.size(); i++) {
            mSekmeler.get(i).kutu.set(mCubuk.left + slot * i, mCubuk.top, mCubuk.left + slot * (i + 1), mCubuk.bottom);
        }
        invalidateOutline();
    }

    /** The bar as the minimise spring has it now (it shrinks to the current tab's circle). */
    private RectF cubukSimdi() {
        float k = Math.max(0f, Math.min(1f, mKucuk.value()));
        RectF r = new RectF(mCubuk);
        float daire = mCubuk.height();
        r.right = mCubuk.left + daire + (mCubuk.width() - daire) * (1f - k);
        return r;
    }

    private RectF hap() {
        float slot = mCubuk.width() / Math.max(1, mSekmeler.size());
        float x = mCubuk.left + slot * mKonum.value();
        float ic = 4f * mDensity;
        float gerilme = ParcaYay.gerilme(mHiz) * ParcaYay.sismeCarpani(getContext());
        RectF r = new RectF(x + ic - slot * gerilme / 2f, mCubuk.top + ic, x + slot - ic + slot * gerilme / 2f,
                mCubuk.bottom - ic);
        float k = Math.max(0f, Math.min(1f, mKucuk.value()));
        if (k > 0f) {
            RectF d = new RectF(mCubuk.left + ic, mCubuk.top + ic, mCubuk.left + mCubuk.height() - ic,
                    mCubuk.bottom - ic);
            r.set(r.left + (d.left - r.left) * k, r.top, r.right + (d.right - r.right) * k, r.bottom);
        }
        return r;
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void onDraw(Canvas c) {
        if (mSekmeler.isEmpty()) return;
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        boolean cam = ParcaCam.camli(this);
        int vurgu = ParcaVurgu.renk(getContext());
        int murekkep = cam ? (koyu ? 0xFFFFFFFF : 0xE6000000) : ramp.labelPrimary;
        RectF bar = cubukSimdi();
        if (!cam) {
            mPaint.setColor(koyu ? 0xF0121214 : 0xF2F9F9F9);
            LoxySquircle.draw(c, bar, bar.height() / 2f, mPaint);
        }
        float s1 = Math.min(1f, Math.max(0f, mSisme.value())) * ParcaYay.sismeCarpani(getContext());
        RectF h = hap();
        h.inset(-ParcaYay.Sisme.SEKME_YATAY_DP * mDensity * s1, -ParcaYay.Sisme.SEKME_DIKEY_DP * mDensity * s1);
        // at rest the chosen tab lies on a flat capsule; on its way the capsule is a piece of the same glass (note 36)
        int dolgu = mVurguHap ? vurgu | 0xFF000000 : !cam ? ramp.fill
                : (Math.round(255 * (koyu ? 0.16f : 0.5f) * (1f - s1)) << 24) | 0x00FFFFFF;
        if ((dolgu >>> 24) > 2) {
            mPaint.setColor(dolgu);
            ParcaKenar.govde(c, h, h.height() / 2f, mPaint, koyu, mDensity);
        }
        ParcaMercek.Icerik ustu = cv -> sekmeler(cv, koyu, murekkep, vurgu);
        if (!cam || s1 <= 0.01f || !mMercek.gezdir(c, h, h.height() / 2f, BUYUTME, ustu, s1)) ustu.ciz(c);
        aramaCiz(c, koyu, murekkep);
    }

    /** The tabs as they lie on the bar. */
    private void sekmeler(Canvas c, boolean koyu, int murekkep, int vurgu) {
        float kucuk = Math.max(0f, Math.min(1f, mKucuk.value()));
        for (int i = 0; i < mSekmeler.size(); i++) {
            Sekme s = mSekmeler.get(i);
            float yakin = Math.max(0f, 1f - Math.abs(mKonum.value() - i));
            int renk = LoxyColors.mix(murekkep, mVurguHap ? LoxyColors.onColor(vurgu) : vurgu, yakin);
            float gorunur = i == mSecili ? 1f : 1f - kucuk;
            if (gorunur <= 0.01f) continue;
            float cx = s.kutu.centerX();
            if (i == mSecili && kucuk > 0f) cx = cx + (mCubuk.left + mCubuk.height() / 2f - cx) * kucuk;
            int g = Math.round(24 * mDensity);
            float gy = mYalnizSimge || kucuk > 0.5f ? s.kutu.centerY() - g / 2f : s.kutu.top + 9 * mDensity;
            s.sembol.setBounds(Math.round(cx - g / 2f), Math.round(gy), Math.round(cx + g / 2f), Math.round(gy) + g);
            s.sembol.setTint(renk);
            s.sembol.setAlpha(Math.round(255 * gorunur));
            s.sembol.draw(c);
            if (!mYalnizSimge && kucuk < 0.5f) {
                mText.setColor(renk);
                mText.setAlpha(Math.round(255 * gorunur * (1f - kucuk * 2f)));
                c.drawText(s.ad, cx, s.kutu.bottom - 10 * mDensity, mText);
            }
            if (s.rozet > 0) {
                String r = s.rozet > 99 ? "99+" : String.valueOf(s.rozet);
                float rw = Math.max(18 * mDensity, mRozetYazi.measureText(r) + 10 * mDensity);
                float rh = 18 * mDensity;
                float rx = cx + 6 * mDensity;
                float ry = gy - 5 * mDensity;
                mPaint.setColor(LoxyColors.pick(LoxyColors.RED, koyu));
                mPaint.setAlpha(Math.round(255 * gorunur));
                ParcaKenar.govde(c, new RectF(rx, ry, rx + rw, ry + rh), rh / 2f, mPaint, koyu, mDensity);
                mPaint.setAlpha(255);
                mRozetYazi.setColor(0xFFFFFFFF);
                c.drawText(r, rx + rw / 2f, ParcaYazi.ortaTaban(mRozetYazi, ry + rh / 2f), mRozetYazi);
            }
        }
    }

    /** The search circle beside the bar: a solid part of its own, the bar alone is glass. */
    private void aramaCiz(Canvas c, boolean koyu, int murekkep) {
        if (!mArama.isEmpty()) {
            mPaint.setColor(koyu ? LoxyColors.RAISED_DARK : 0xFFFFFFFF);
            if (mBasilan == -2) mPaint.setColor(LoxyColors.mix(mPaint.getColor(), 0xFF000000, 0.1f));
            ParcaKenar.daireGovde(c, mArama.centerX(), mArama.centerY(), mArama.height() / 2f, mPaint, koyu, mDensity);
            int g = Math.round(24 * mDensity);
            mAramaSembol.setBounds(Math.round(mArama.centerX() - g / 2f), Math.round(mArama.centerY() - g / 2f),
                    Math.round(mArama.centerX() + g / 2f), Math.round(mArama.centerY() + g / 2f));
            mAramaSembol.setTint(murekkep);
            mAramaSembol.draw(c);
        }
    }

    // ------------------------------------------------------------------ input

    private int indeks(float x, float y) {
        if (!mArama.isEmpty() && mArama.contains(x, y)) return -2;
        RectF bar = cubukSimdi();
        if (!bar.contains(x, y)) return -1;
        if (mKucuk.value() > 0.5f) return mSecili;
        for (int i = 0; i < mSekmeler.size(); i++) if (x >= mSekmeler.get(i).kutu.left && x < mSekmeler.get(i).kutu.right) {
            return i;
        }
        return -1;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mBasilan = indeks(e.getX(), e.getY());
                if (mBasilan == -1) return false;
                setPressed(true);
                invalidate();
                return true;
            case MotionEvent.ACTION_UP: {
                setPressed(false);
                int i = indeks(e.getX(), e.getY());
                if (i == -2 && mBasilan == -2) {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    mAramaSembol.setKoyu(koyu()).oynat(this);
                    if (mDinleyici != null) mDinleyici.aramaTiklandi(this);
                } else if (i >= 0) {
                    if (mKucuk.value() > 0.5f) setKucultme(0f, true);
                    else sec(i, true, true);
                }
                mBasilan = -1;
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                setPressed(false);
                mBasilan = -1;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    // ------------------------------------------------------------------ accessibility: one node per tab

    @Override
    public AccessibilityNodeProvider getAccessibilityNodeProvider() {
        return new AccessibilityNodeProvider() {
            @Override
            public AccessibilityNodeInfo createAccessibilityNodeInfo(int id) {
                if (id == View.NO_ID) {
                    AccessibilityNodeInfo info = AccessibilityNodeInfo.obtain(ParcaSekmeCubugu.this);
                    onInitializeAccessibilityNodeInfo(info);
                    for (int i = 0; i < mSekmeler.size(); i++) info.addChild(ParcaSekmeCubugu.this, i);
                    info.setClassName(android.widget.TabWidget.class.getName());
                    return info;
                }
                if (id < 0 || id >= mSekmeler.size()) return null;
                Sekme s = mSekmeler.get(id);
                AccessibilityNodeInfo info = AccessibilityNodeInfo.obtain(ParcaSekmeCubugu.this, id);
                info.setPackageName(getContext().getPackageName());
                info.setClassName(android.widget.Button.class.getName());
                info.setParent(ParcaSekmeCubugu.this);
                info.setText(s.rozet > 0 ? s.ad + ", " + s.rozet : s.ad);
                info.setSelected(id == mSecili);
                info.setEnabled(isEnabled());
                info.setVisibleToUser(true);
                Rect r = new Rect(Math.round(s.kutu.left), Math.round(s.kutu.top), Math.round(s.kutu.right),
                        Math.round(s.kutu.bottom));
                info.setBoundsInParent(r);
                int[] loc = new int[2];
                getLocationOnScreen(loc);
                r.offset(loc[0], loc[1]);
                info.setBoundsInScreen(r);
                info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);
                info.setAccessibilityFocused(mOdakSanal == id);
                info.addAction(mOdakSanal == id ? AccessibilityNodeInfo.AccessibilityAction.ACTION_CLEAR_ACCESSIBILITY_FOCUS
                        : AccessibilityNodeInfo.AccessibilityAction.ACTION_ACCESSIBILITY_FOCUS);
                return info;
            }

            @Override
            public boolean performAction(int id, int action, Bundle args) {
                if (id == View.NO_ID) return ParcaSekmeCubugu.this.performAccessibilityAction(action, args);
                if (id < 0 || id >= mSekmeler.size()) return false;
                if (action == AccessibilityNodeInfo.ACTION_CLICK) {
                    sec(id, true, true);
                    return true;
                }
                if (action == AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS) {
                    mOdakSanal = id;
                    return true;
                }
                if (action == AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS) {
                    if (mOdakSanal == id) mOdakSanal = -1;
                    return true;
                }
                return false;
            }
        };
    }

    @Override
    protected void onDetachedFromWindow() {
        mKonum.stop();
        mSisme.stop();
        mKucuk.stop();
        mKonum.snapTo(mSecili);
        mSisme.snapTo(0f);
        super.onDetachedFromWindow();
    }
}
