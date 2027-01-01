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
import android.graphics.drawable.Drawable;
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
public class ParcaDenetimKontrolu extends View implements CamliParca, TahtaParcasi {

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
    private final Govde mTahta;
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
    private boolean mParmakla;
    private Boolean mKoyuZorla;
    private boolean mKartta;
    private boolean mIcte;
    private boolean mGovdesiz;
    private Boolean mZeminKoyu;
    private Drawable mSimge;
    private Runnable mAyrintiAc;
    private float mPay = 6f;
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
        mTahta = new Govde(this);
        mBasili = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.DENETIM), (v, h, s) -> {
            if (mTahta.tahtada()) {
                mTahta.hareket(1f + 0.08f * Math.max(0f, Math.min(1.2f, v)), 0f, 0f);
                return;
            }
            invalidate();
            invalidateOutline();
        });
        mDolum = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SMOOTH), (v, h, s) -> invalidate());
        setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                sekil(mR);
                o.setRoundRect(Math.round(mR.left), Math.round(mR.top), Math.round(mR.right), Math.round(mR.bottom),
                        yaricap());
            }
        });
        setClickable(true);
        setFocusable(true);
        // Apple's functional layer is glass by default (Anayasa Madde 71, LOXY_SIVI_CAM_YERLERI D1)
        ParcaCam.varsayilan(this, () -> !mKartta && !mIcte && !mTahta.tahtada());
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
        mSembol = ParcaSembol.of(s, ParcaSembol.Agirlik.YARI_KALIN).optik();
        invalidate();
        return this;
    }

    /** Wi-Fi: the connection is being made, its waves light up in turn; once it is there the symbol moves once. */
    public ParcaDenetimKontrolu arar(boolean evet, boolean baglandi) {
        if (mSembol != null) {
            mSembol.arar(evet, this);
            if (!evet && baglandi) mSembol.oynat(this);
        }
        return this;
    }

    /** A symbol that is not of the Loxy family (the icon an app gives its own control). */
    public ParcaDenetimKontrolu simge(Drawable s) {
        mSembol = null;
        mSimge = s == null ? null : s.mutate();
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
        // one that has not been seen yet starts as it is
        if (isLaidOut()) mDolum.animateTo(a ? 1f : 0f);
        else mDolum.snapTo(a ? 1f : 0f);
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

    /**
     * On a solid card (a settings board, not the Control Center's glass): never glass, the off body is the card's own
     * control fill and the symbol takes the text colour, so it reads in both themes.
     */
    public ParcaDenetimKontrolu kartta(boolean k) {
        mKartta = k;
        ParcaCam.varsayilaniYenile(this);
        // its body on a card draws its own edge
        SistemCam.serit(this, !k);
        invalidate();
        return this;
    }

    /**
     * The wide shape without a body of its own: the disc, the name and the state stand straight on the tile, on the
     * lines of a tile's own header ({@link ParcaKutu}).
     */
    public ParcaDenetimKontrolu govdesiz(boolean g) {
        mGovdesiz = g;
        invalidate();
        return this;
    }

    /** Inside a glass card that holds several controls: never glass itself, a veil of the card's ink instead. */
    public ParcaDenetimKontrolu icte(boolean i) {
        if (i == mIcte) return this;
        mIcte = i;
        ParcaCam.varsayilaniYenile(this);
        SistemCam.serit(this, !i);
        invalidate();
        return this;
    }

    /** Whether what lies behind the glass is dark (null: always white symbols, over a darkened wallpaper). */
    public ParcaDenetimKontrolu zemin(Boolean koyu) {
        if (java.util.Objects.equals(koyu, mZeminKoyu)) return this;
        mZeminKoyu = koyu;
        invalidate();
        return this;
    }

    /** Medium shape: what a tap beside the symbol does (the list of networks); a tap on the symbol still switches. */
    public ParcaDenetimKontrolu ayrintiAcinca(Runnable r) {
        mAyrintiAc = r;
        return this;
    }

    /** Room around the body for the press swell, dp (6 when nothing is said). */
    public ParcaDenetimKontrolu pay(float dp) {
        mPay = dp;
        requestLayout();
        return this;
    }

    /** False: the phone cannot switch it now; it stays readable but pale and only a long press still works. */
    public ParcaDenetimKontrolu kullanilir(boolean k) {
        if (k == isEnabled()) return this;
        setEnabled(k);
        invalidate();
        return this;
    }

    public ParcaDenetimKontrolu dinleyici(Dinleyici l) {
        mDinleyici = l;
        return this;
    }

    @Override
    public Govde tahtaGovdesi() {
        return mTahta;
    }

    // ------------------------------------------------------------------ geometry

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int h = Math.round(64 * d);
        int w = mBicim == Bicim.DAIRE ? h : Math.round(148 * d);
        int pad = Math.round(mPay * d);
        setMeasuredDimension(resolveSize(w + 2 * pad, wSpec), resolveSize(h + 2 * pad, hSpec));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        float pad = mPay * d;
        mGovde.set(pad, pad, w - pad, h - pad);
        mDolumX = mGovde.centerX();
        mDolumY = mGovde.centerY();
        invalidateOutline();
    }

    /** The body with the press swell. */
    private void sekil(RectF out) {
        // on a board the whole part grows, together with the board's glass under it
        if (mTahta.tahtada()) {
            out.set(0, 0, getWidth(), getHeight());
            return;
        }
        float b = Math.max(0f, Math.min(1.2f, mBasili.value()));
        float k = 1f + ParcaYay.Sisme.DENETIM * b;
        float cx = mGovde.centerX();
        float cy = mGovde.centerY();
        float w = Math.min(mGovde.width() * k, getWidth() - 1f);
        float h = Math.min(mGovde.height() * k, getHeight() - 1f);
        out.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
    }

    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }

    private float yaricap() {
        return mTahta.kose(mR.width(), mR.height(), mR.height() / 2f);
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
        float r = yaricap();
        if (mGovdesiz) {
            // the whole control gives in a little under the finger
            float b = Math.max(0f, Math.min(1.2f, mBasili.value()));
            c.save();
            c.scale(1f - 0.03f * b, 1f - 0.03f * b, getWidth() / 2f, getHeight() / 2f);
            mR.set(0, 0, getWidth(), getHeight());
            genisIcerik(c, f);
            c.restore();
            return;
        }
        // off: the glass (or a dark translucent body without glass)
        if (!cam) {
            if (mTahta.tahtada()) {
                mTahta.ciz(c, mR, r, mBoya);
            } else if (mKartta || mIcte) {
                mBoya.setColor(mKartta ? LoxyColors.ramp(koyu()).fill : perde());
                ParcaKenar.govde(c, mR, r, mBoya, zeminKoyu(), d);
            } else {
                // the system draws the edge
                mBoya.setColor(koyu() ? 0x66787880 : 0x5C3C3C43);
                LoxySquircle.draw(c, mR, r, mBoya);
            }
        }
        int dolgu = (mBaglanti || mKartta || mIcte) && mBicim == Bicim.DAIRE ? mRenk : 0xFFFFFFFF;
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
            // a filled body covers the edge of what lies under it: it has the same razor-thin lit line itself
            if (f > 0.98f && (mKartta || mIcte || mTahta.tahtada())) ParcaKenar.cizgi(c, mR, r, dolgu, zeminKoyu(), d);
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

    /** Text and symbols of the off state. */
    private int murekkep() {
        return mKartta ? LoxyColors.ramp(koyu()).labelPrimary : zeminKoyu() ? 0xFFFFFFFF : 0xFF1C1C1E;
    }

    private boolean zeminKoyu() {
        if (mTahta.tahtada()) return mTahta.koyu();
        return mKartta ? koyu() : mZeminKoyu == null || mZeminKoyu;
    }

    /** The body of something round that lies in the glass. */
    private int perde() {
        return zeminKoyu() ? 0x2EFFFFFF : 0x1F000000;
    }

    /** Draws the symbol of this control in the square of side [g] around a point. */
    private void sembolCiz(Canvas c, float cx, float cy, int g, int renk) {
        Drawable s = mSembol != null ? mSembol : mSimge;
        if (s == null) return;
        s.setBounds(Math.round(cx - g / 2f), Math.round(cy - g / 2f), Math.round(cx + g / 2f),
                Math.round(cy + g / 2f));
        s.setTint(isEnabled() ? renk : (renk & 0xFFFFFF) | Math.round((renk >>> 24) * 0.38f) << 24);
        s.draw(c);
    }

    private int sembolRengi(float f) {
        if (mKartta && mBicim == Bicim.DAIRE) {
            return LoxyColors.mix(LoxyColors.ramp(koyu()).labelPrimary, 0xFFFFFFFF, f);
        }
        if ((mBaglanti || mIcte) && mBicim == Bicim.DAIRE) return LoxyColors.mix(murekkep(), 0xFFFFFFFF, f);
        return LoxyColors.mix(murekkep(), mRenk, f);
    }

    private void daireIcerik(Canvas c, float f) {
        // a big round control keeps the symbol of a 60 dp one: it grows slower than its body
        float g = Math.min(mR.height() * ParcaOlcu.DAIREDE, 24 * d + mR.height() * 0.12f);
        sembolCiz(c, mR.centerX(), mR.centerY(), Math.round(g), sembolRengi(f));
    }

    private void genisIcerik(Canvas c, float f) {
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu());
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        float cy = mR.centerY();
        // the symbol disc at the start: white glass off, the colour on
        float dr = discYari();
        float kenar = Math.min(mR.height() / 2f - dr, 14 * d);
        float dcx = rtl ? mR.right - kenar - dr : mR.left + kenar + dr;
        if (mGovdesiz) {
            float sutun = (ParcaKutu.PAY + ParcaOlcu.SUTUN / 2f) * d;
            dcx = rtl ? mR.right - sutun : mR.left + sutun;
        }
        mBoya.setColor(LoxyColors.mix(mKartta ? ramp.fill : perde(), mRenk, f));
        ParcaKenar.daireGovde(c, dcx, cy, dr, mBoya, zeminKoyu(), d);
        sembolCiz(c, dcx, cy, Math.round(2 * dr * ParcaOlcu.DAIREDE), LoxyColors.mix(murekkep(), 0xFFFFFFFF, f));
        // without a body the text stays on the tile, with one it stands on the white of the on state
        float ustunde = mGovdesiz ? 0f : f;
        int yazi = LoxyColors.mix(murekkep(), 0xFF000000, ustunde);
        int ikincil = LoxyColors.mix(mKartta ? ramp.labelSecondary : zeminKoyu() ? 0xB3FFFFFF : 0x99000000, 0x99000000,
                ustunde);
        if (!isEnabled()) {
            yazi = (yazi & 0xFFFFFF) | 0x61000000;
            ikincil = (ikincil & 0xFFFFFF) | 0x4D000000;
        }
        float x = rtl ? dcx - dr - 10 * d : dcx + dr + 10 * d;
        if (mGovdesiz) {
            float metin = (ParcaKutu.PAY + ParcaOlcu.SUTUN + ParcaOlcu.ARA) * d;
            x = rtl ? mR.right - metin : mR.left + metin;
        }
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
        int bol = TextUtils.isEmpty(alt) ? bol(en) : -1;
        if (bol > 0) {
            // a long name without a detail takes the detail's line as well
            String iki = TextUtils.ellipsize(mAd.substring(bol + 1), mBaslik, en, TextUtils.TruncateAt.END).toString();
            c.drawText(mAd.substring(0, bol), x, ParcaYazi.ortaTaban(mBaslik, cy - 8.5f * d), mBaslik);
            c.drawText(iki, x, ParcaYazi.ortaTaban(mBaslik, cy + 8.5f * d), mBaslik);
        } else if (!TextUtils.isEmpty(alt)) {
            c.drawText(b, x, ParcaYazi.ortaTaban(mBaslik, cy - 8 * d), mBaslik);
            c.drawText(TextUtils.ellipsize(alt, mAyrinti, en, TextUtils.TruncateAt.END).toString(), x,
                    ParcaYazi.ortaTaban(mAyrinti, cy + 9 * d), mAyrinti);
        } else {
            c.drawText(b, x, ParcaYazi.ortaTaban(mBaslik, cy), mBaslik);
        }
    }

    /** Half of the symbol's disc in the wide shapes. */
    private float discYari() {
        return mGovdesiz ? Math.min(mR.height() / 2f - 2 * d, 19 * d) : Math.min(mR.height() * 0.36f, 22 * d);
    }

    /** Where a name too long for one line breaks (the last space whose first part still fits), or -1. */
    private int bol(float en) {
        if (mBaslik.measureText(mAd) <= en) return -1;
        int son = -1;
        for (int i = mAd.indexOf(' '); i > 0; i = mAd.indexOf(' ', i + 1)) {
            if (mBaslik.measureText(mAd, 0, i) > en) break;
            son = i;
        }
        return son;
    }

    // ------------------------------------------------------------------ touch

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled() && mUzun == null) return false;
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
                if (isPressed() && !mUzunOldu && isEnabled()) {
                    setPressed(false);
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    mParmakla = true;
                    performClick();
                    mParmakla = false;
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
        } else if (mBicim == Bicim.ORTA && mAyrintiAc != null && yazidaMi()) {
            mAyrintiAc.run();
        } else if (mDinleyici != null) {
            mDinleyici.degistir(this, !mAcik);
        }
        return r;
    }

    /** Whether the finger went down beside the symbol's disc (never for a click without a finger). */
    private boolean yazidaMi() {
        if (!mParmakla) return false;
        sekil(mR);
        float disc = mR.height() / 2f + discYari();
        return getLayoutDirection() == LAYOUT_DIRECTION_RTL ? mDolumX < mR.right - disc : mDolumX > mR.left + disc;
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
}
