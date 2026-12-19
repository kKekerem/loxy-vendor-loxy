/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Bundle;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

import java.util.ArrayList;
import java.util.List;

/**
 * One Control Center control (item 161.18), the reference's three shapes:
 * <ul>
 *   <li>{@link Bicim#DAIRE} — a glass circle with a white symbol; on: a white disc with the symbol in its colour
 *       (the torch yellow, silent red), or — for connections ({@link #baglanti}) — filled with its colour (Wi-Fi
 *       blue) and a white symbol;</li>
 *   <li>{@link Bicim#ORTA} — a capsule two cells wide: symbol disc, title and detail ("Wi-Fi" / "Ev ağı"); on: the
 *       whole capsule turns white with dark text and the symbol disc takes the colour;</li>
 *   <li>{@link Bicim#SECENEK} — an option control: symbol, title and the current choice with "⌃⌄"; a tap opens
 *       our menu of the choices.</li>
 * </ul>
 *
 * <p>Motion: a press swells the control (the glass bends more, {@link ParcaYay#DENETIM}); turning on spreads the
 * fill from the finger's point to the whole shape on a spring (and back to the point when turned off); a long press
 * runs {@link #uzunBasinca} (open the setting's page). The control does not know the phone — the host says what
 * it is ({@link #acik}) and does the switching in {@link Dinleyici#degistir}, then confirms with {@link #acik}.
 */
public class ParcaDenetimKontrolu extends View implements CamliParca {

    public enum Bicim {
        DAIRE, ORTA, SECENEK
    }

    public interface Dinleyici {
        /** The user asked to switch; do it and call {@link #acik} with the phone's real state. */
        void degistir(ParcaDenetimKontrolu k, boolean istenen);

        default void secildi(ParcaDenetimKontrolu k, int indeks) {
        }
    }

    private final float d;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mBaslik;
    private final TextPaint mAyrinti;
    private final RectF mGovde = new RectF();
    private final RectF mR = new RectF();
    private final Path mKirp = new Path();
    private final LoxySpringValue mBasili;
    private final LoxySpringValue mDolum;
    private final ParcaSembol mOkSembol = ParcaSembol.of(ParcaSembol.YUKARI_ASAGI, ParcaSembol.Agirlik.YARI_KALIN);
    private Bicim mBicim = Bicim.DAIRE;
    private ParcaSembol mSembol;
    private String mAd = "";
    private String mAyrintiMetni;
    private int mRenk = 0xFF0091FF;
    private boolean mBaglanti;
    private boolean mAcik;
    private float mDolumX;
    private float mDolumY;
    private String[] mSecenekler = new String[0];
    private int mSecili;
    private Runnable mUzun;
    private boolean mUzunOldu;
    private Boolean mKoyuZorla;
    private Dinleyici mDinleyici;
    private final Runnable mUzunBasis = this::uzunBasildi;

    public ParcaDenetimKontrolu(Context c) {
        this(c, null);
    }

    public ParcaDenetimKontrolu(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        mBaslik = ParcaYazi.boya(ParcaYazi.Stil.DIPNOT_KALIN, d);
        mAyrinti = ParcaYazi.boya(ParcaYazi.Stil.DIPNOT, d);
        mBasili = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.DENETIM), (v, h, s) -> {
            invalidate();
            invalidateOutline();
        });
        mDolum = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SMOOTH), (v, h, s) -> invalidate());
        setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                sekil(mR);
                o.setRoundRect(Math.round(mR.left), Math.round(mR.top), Math.round(mR.right), Math.round(mR.bottom),
                        mR.height() / 2f);
            }
        });
        setClickable(true);
        setFocusable(true);
        // Apple's functional layer is glass by default (Anayasa Madde 71, LOXY_SIVI_CAM_YERLERI D1)
        ParcaCam.varsayilan(this, () -> true);
    }

    private void uzunBasildi() {
        mUzunOldu = true;
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        mBasili.animateTo(0f);
        if (mUzun != null) mUzun.run();
    }

    // ------------------------------------------------------------------ API (chainable)

    public ParcaDenetimKontrolu bicim(Bicim b) {
        mBicim = b == null ? Bicim.DAIRE : b;
        requestLayout();
        invalidate();
        return this;
    }

    public ParcaDenetimKontrolu sembol(int s) {
        mSembol = ParcaSembol.of(s, ParcaSembol.Agirlik.YARI_KALIN);
        invalidate();
        return this;
    }

    public ParcaDenetimKontrolu ad(String a) {
        mAd = a == null ? "" : a;
        setContentDescription(mAd);
        invalidate();
        return this;
    }

    /** The detail under the title (medium / option shapes): "Ev ağı", "Kapalı". */
    public ParcaDenetimKontrolu ayrinti(String a) {
        mAyrintiMetni = a;
        invalidate();
        return this;
    }

    /** The control's own colour (the symbol on white, or the fill of a connection). */
    public ParcaDenetimKontrolu renk(int r) {
        mRenk = r;
        invalidate();
        return this;
    }

    /** A connection control (Wi-Fi, Bluetooth, mobile data, airplane): on fills with its colour, not white. */
    public ParcaDenetimKontrolu baglanti(boolean b) {
        mBaglanti = b;
        invalidate();
        return this;
    }

    /** The phone's real state (from the host); animates from the last touch point. */
    public ParcaDenetimKontrolu acik(boolean a) {
        if (a == mAcik) return this;
        mAcik = a;
        mDolum.animateTo(a ? 1f : 0f);
        setStateDescription(a ? "Açık" : "Kapalı");
        return this;
    }

    public boolean acik() {
        return mAcik;
    }

    /** Option shape: the choices and the current one. */
    public ParcaDenetimKontrolu secenekler(String[] s, int secili) {
        mSecenekler = s == null ? new String[0] : s;
        mSecili = Math.max(0, Math.min(mSecenekler.length - 1, secili));
        invalidate();
        return this;
    }

    public ParcaDenetimKontrolu uzunBasinca(Runnable r) {
        mUzun = r;
        return this;
    }

    public ParcaDenetimKontrolu koyu(Boolean k) {
        mKoyuZorla = k;
        invalidate();
        return this;
    }

    public ParcaDenetimKontrolu dinleyici(Dinleyici l) {
        mDinleyici = l;
        return this;
    }

    // ------------------------------------------------------------------ geometry

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int h = Math.round(64 * d);
        int w = mBicim == Bicim.DAIRE ? h : Math.round(148 * d);
        int pad = Math.round(6 * d);
        setMeasuredDimension(resolveSize(w + 2 * pad, wSpec), resolveSize(h + 2 * pad, hSpec));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        float pad = 6 * d;
        mGovde.set(pad, pad, w - pad, h - pad);
        mDolumX = mGovde.centerX();
        mDolumY = mGovde.centerY();
        invalidateOutline();
    }

    /** The body with the press swell. */
    private void sekil(RectF out) {
        float b = Math.max(0f, Math.min(1.2f, mBasili.value()));
        float k = 1f + ParcaYay.Sisme.DENETIM * b;
        float cx = mGovde.centerX();
        float cy = mGovde.centerY();
        float w = Math.min(mGovde.width() * k, getWidth() - 1f);
        float h = Math.min(mGovde.height() * k, getHeight() - 1f);
        out.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
    }

    // ------------------------------------------------------------------ drawing

    private boolean koyu() {
        if (mKoyuZorla != null) return mKoyuZorla;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    @Override
    protected void onDraw(Canvas c) {
        boolean cam = ParcaCam.camli(this);
        float f = Math.max(0f, Math.min(1f, mDolum.value()));
        sekil(mR);
        float r = mR.height() / 2f;
        // off: the glass (or a dark translucent body without glass)
        if (!cam) {
            mBoya.setColor(koyu() ? 0x66787880 : 0x5C3C3C43);
            LoxySquircle.draw(c, mR, r, mBoya);
        }
        int dolgu = mBaglanti && mBicim == Bicim.DAIRE ? mRenk : 0xFFFFFFFF;
        if (f > 0.001f) {
            // the fill spreads from the touch point to cover the shape
            float uzak = (float) Math.max(Math.max(Math.hypot(mDolumX - mR.left, mDolumY - mR.top),
                    Math.hypot(mDolumX - mR.right, mDolumY - mR.top)), Math.max(Math.hypot(mDolumX - mR.left,
                    mDolumY - mR.bottom), Math.hypot(mDolumX - mR.right, mDolumY - mR.bottom)));
            c.save();
            mKirp.rewind();
            LoxySquircle.addRect(mKirp, mR, r, LoxySquircle.N_CARD);
            c.clipPath(mKirp);
            mBoya.setColor(dolgu);
            c.drawCircle(mDolumX, mDolumY, uzak * f, mBoya);
            c.restore();
        }
        switch (mBicim) {
            case DAIRE:
                daireIcerik(c, f);
                break;
            default:
                genisIcerik(c, f);
        }
        if (isFocused() && !isInTouchMode()) {
            mBoya.setStyle(Paint.Style.STROKE);
            mBoya.setStrokeWidth(2 * d);
            mBoya.setColor(0xFFFFFFFF);
            mR.inset(-3 * d, -3 * d);
            LoxySquircle.draw(c, mR, mR.height() / 2f, mBoya);
            mBoya.setStyle(Paint.Style.FILL);
        }
    }

    private int sembolRengi(float f) {
        if (mBaglanti && mBicim == Bicim.DAIRE) return 0xFFFFFFFF;
        return LoxyColors.mix(0xFFFFFFFF, mRenk, f);
    }

    private void daireIcerik(Canvas c, float f) {
        if (mSembol == null) return;
        float cx = mR.centerX();
        float cy = mR.centerY();
        int g = Math.round(mR.height() * 0.42f);
        mSembol.setBounds(Math.round(cx - g / 2f), Math.round(cy - g / 2f), Math.round(cx + g / 2f),
                Math.round(cy + g / 2f));
        mSembol.setTint(sembolRengi(f));
        mSembol.draw(c);
    }

    private void genisIcerik(Canvas c, float f) {
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        float cy = mR.centerY();
        // the symbol disc at the start: white glass off, the colour on
        float dr = mR.height() * 0.36f;
        float dcx = rtl ? mR.right - 8 * d - dr : mR.left + 8 * d + dr;
        mBoya.setColor(LoxyColors.mix(0x33FFFFFF, mRenk, f));
        c.drawCircle(dcx, cy, dr, mBoya);
        if (mSembol != null) {
            int g = Math.round(dr * 1.1f);
            mSembol.setBounds(Math.round(dcx - g / 2f), Math.round(cy - g / 2f), Math.round(dcx + g / 2f),
                    Math.round(cy + g / 2f));
            mSembol.setTint(0xFFFFFFFF);
            mSembol.draw(c);
        }
        int yazi = LoxyColors.mix(0xFFFFFFFF, 0xFF000000, f);
        int ikincil = LoxyColors.mix(0xB3FFFFFF, 0x99000000, f);
        float x = rtl ? dcx - dr - 8 * d : dcx + dr + 8 * d;
        float son = rtl ? mR.left + 12 * d : mR.right - 12 * d;
        if (mBicim == Bicim.SECENEK) {
            int g = Math.round(14 * d);
            float ox = rtl ? son : son - g;
            mOkSembol.setBounds(Math.round(ox), Math.round(cy - g / 2f), Math.round(ox) + g, Math.round(cy + g / 2f));
            mOkSembol.setTint(ikincil);
            mOkSembol.draw(c);
            son += rtl ? g + 4 * d : -(g + 4 * d);
        }
        float en = Math.abs(son - x);
        String alt = mBicim == Bicim.SECENEK && mSecenekler.length > 0 ? mSecenekler[mSecili] : mAyrintiMetni;
        mBaslik.setTextAlign(rtl ? Paint.Align.RIGHT : Paint.Align.LEFT);
        mAyrinti.setTextAlign(rtl ? Paint.Align.RIGHT : Paint.Align.LEFT);
        mBaslik.setColor(yazi);
        mAyrinti.setColor(ikincil);
        String b = TextUtils.ellipsize(mAd, mBaslik, en, TextUtils.TruncateAt.END).toString();
        if (alt != null) {
            c.drawText(b, x, ParcaYazi.ortaTaban(mBaslik, cy - 8 * d), mBaslik);
            c.drawText(TextUtils.ellipsize(alt, mAyrinti, en, TextUtils.TruncateAt.END).toString(), x,
                    ParcaYazi.ortaTaban(mAyrinti, cy + 9 * d), mAyrinti);
        } else {
            c.drawText(b, x, ParcaYazi.ortaTaban(mBaslik, cy), mBaslik);
        }
    }

    // ------------------------------------------------------------------ touch

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mUzunOldu = false;
                mDolumX = e.getX();
                mDolumY = e.getY();
                mBasili.animateTo(1f);
                setPressed(true);
                if (mUzun != null) postDelayed(mUzunBasis, ViewConfiguration.getLongPressTimeout());
                return true;
            case MotionEvent.ACTION_MOVE: {
                boolean icinde = e.getX() > -16 * d && e.getY() > -16 * d && e.getX() < getWidth() + 16 * d
                        && e.getY() < getHeight() + 16 * d;
                if (!icinde && isPressed()) {
                    setPressed(false);
                    mBasili.animateTo(0f);
                    removeCallbacks(mUzunBasis);
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
                removeCallbacks(mUzunBasis);
                mBasili.animateTo(0f);
                if (isPressed() && !mUzunOldu) {
                    setPressed(false);
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    performClick();
                }
                setPressed(false);
                return true;
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(mUzunBasis);
                mBasili.animateTo(0f);
                setPressed(false);
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean performClick() {
        boolean r = super.performClick();
        if (mSembol != null) mSembol.oynat(this);
        if (mBicim == Bicim.SECENEK) {
            menuAc();
        } else if (mDinleyici != null) {
            mDinleyici.degistir(this, !mAcik);
        }
        return r;
    }

    private void menuAc() {
        ViewGroup kok = ParcaPopover.kokBul(this);
        if (kok == null || mSecenekler.length == 0) return;
        List<ParcaMenu.Oge> l = new ArrayList<>();
        for (int i = 0; i < mSecenekler.length; i++) {
            final int idx = i;
            l.add(new ParcaMenu.Oge(mSecenekler[i]).secili(i == mSecili).eylem(() -> {
                mSecili = idx;
                invalidate();
                if (mDinleyici != null) mDinleyici.secildi(this, idx);
            }));
        }
        ParcaMenu.goster(this, kok, l, null, true);
    }

    // ------------------------------------------------------------------ accessibility

    private static final int AYAR_KIMLIGI = View.generateViewId();

    @Override
    public CharSequence getAccessibilityClassName() {
        return mBicim == Bicim.SECENEK ? android.widget.Spinner.class.getName()
                : android.widget.ToggleButton.class.getName();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (mBicim != Bicim.SECENEK) {
            info.setCheckable(true);
            info.setChecked(mAcik);
            if (mAyrintiMetni != null) info.setStateDescription(mAyrintiMetni);
        } else if (mSecenekler.length > 0) {
            info.setStateDescription(mSecenekler[mSecili]);
        }
        if (mUzun != null) info.addAction(new AccessibilityNodeInfo.AccessibilityAction(AYAR_KIMLIGI, "Ayarları aç"));
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle args) {
        if (action == AYAR_KIMLIGI && mUzun != null) {
            mUzun.run();
            return true;
        }
        return super.performAccessibilityAction(action, args);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(mUzunBasis);
        mBasili.stop();
        super.onDetachedFromWindow();
    }

    /** The real glass: a glass part is drawn in its stage's glass layer, not with the content. */
    @Override
    public void draw(android.graphics.Canvas c) {
        if (ParcaCamSahnesi.atla(this, c)) return;
        super.draw(c);
    }
}
