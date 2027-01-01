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
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

/**
 * One live tile of a board ({@link ParcaPano}): the section card's body (same colour, same 26 dp corners, the
 * razor-thin lit edge) with a header — an icon plate, a title and a line that says how the thing is now — and under it
 * the part that shows or changes it: a gauge, a slider, a row of round controls, a picture.
 *
 * <p>The tile knows nothing about the phone; whoever builds it gives real values and does the switching. A tap on the
 * tile itself opens the setting's page; the part inside keeps its own touches.
 */
public class ParcaKutu extends ViewGroup {

    /** Corner radius, dp: the section card's ({@link ParcaBolum}). */
    static final float KOSE = 26f;
    /** The same inner margin as a row, so that symbols and texts of a page stand on one line. */
    static final float PAY = 16f;
    /** From the side to what is under the header: where the ink of the symbol above it starts, dp. */
    private static final float ICERIK_YAN = 18f;
    /** The side margin a slider keeps in itself, dp. */
    private static final float KAYDIRICI_YAN = 14f;
    /** Above and below a content without a header, dp. */
    private static final float DAR_PAY = 8f;
    /** Height of the header (two lines of text), dp. */
    private static final float PLAKA = 36f;
    /** From this height on a tile without content sets its symbol and its words apart, dp. */
    private static final float AYRI = 84f;

    private final float d;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mBaslik;
    private final TextPaint mAyrinti;
    private final RectF mR = new RectF();
    private final LoxySpringValue mBasili;
    private ParcaIkonKutusu mIkon;
    private String mAd;
    private String mDurum;
    private View mIcerik;
    private View mSag;
    private boolean mTasar;
    private boolean mGenis;
    private boolean mTam;
    private Integer mGovde;
    private Boolean mKoyu;
    private float mDis = 1f;

    public ParcaKutu(Context c) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        // the sizes of a row, so that a tile and the rows under the board read as one page
        mBaslik = ParcaYazi.boya(ParcaYazi.Stil.GOVDE, d);
        mBaslik.setTypeface(ParcaYazi.yuz(500));
        mAyrinti = ParcaYazi.boya(ParcaYazi.Stil.DIPNOT, d);
        mAyrinti.setTextSize(14f * d);
        mBasili = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.SATIR), (v, h, s) -> {
            olcekle();
            invalidate();
        });
        setWillNotDraw(false);
        setClipChildren(false);
        setFocusable(true);
    }

    // ------------------------------------------------------------------ API (chainable)

    /** The header: a plate with a symbol in one of the system's colour pairs, and the title. */
    public ParcaKutu baslik(int sembol, int[] renk, String ad) {
        // no plate behind it (list v3, user: "sadece o simge")
        mIkon = new ParcaIkonKutusu(sembol, renk).setStil(ParcaIkonKutusu.Stil.YALIN).setKoyu(koyu());
        mIkon.setCallback(this);
        mAd = ad;
        anlat();
        requestLayout();
        invalidate();
        return this;
    }

    /** How the thing is right now, in the phone's own words and numbers; null writes nothing. */
    public ParcaKutu durum(String yazi) {
        if (TextUtils.equals(yazi, mDurum)) return this;
        mDurum = yazi;
        anlat();
        invalidate();
        return this;
    }

    /** What the tile says aloud when it has no header of its own. */
    public ParcaKutu ad(String ad) {
        mAd = ad;
        anlat();
        return this;
    }

    /**
     * The part under the header (the whole tile when there is none). [tasar]: it goes down to the card's lower edge
     * and is cut there (a picture that continues below), else it keeps the tile's inner margin.
     */
    public ParcaKutu icerik(View v, boolean tasar) {
        if (mIcerik != null) removeView(mIcerik);
        mIcerik = v;
        mTasar = tasar;
        if (v != null) addView(v);
        return this;
    }

    public View icerik() {
        return mIcerik;
    }

    /** A control at the end of the header (a switch, a small button), as at the end of a row. */
    public ParcaKutu sag(View v) {
        if (mSag != null) removeView(mSag);
        mSag = v;
        if (v != null) addView(v);
        return this;
    }

    public View sag() {
        return mSag;
    }

    /**
     * The content keeps its own side margin (a slider: its held thumb needs it), so it gets the tile's full width and
     * its track lines up with the header.
     */
    public ParcaKutu genis(boolean g) {
        mGenis = g;
        requestLayout();
        return this;
    }

    /** The content is the whole tile, edge to edge, and keeps its own margins. */
    public ParcaKutu tam(boolean t) {
        mTam = t;
        requestLayout();
        return this;
    }

    private float ustPay() {
        if (mTam) return 0f;
        // round controls with their names fill a tile that has no header
        return mIkon == null ? DAR_PAY * d : (PAY + PLAKA + (mTasar ? 12f : 6f)) * d;
    }

    private float altPay() {
        return mTam ? 0f : mTasar ? 0f : (mIkon == null ? DAR_PAY : PAY) * d;
    }

    /** Another body colour (a tile on a glass sheet takes the control fill); null = the card's. */
    public ParcaKutu govde(Integer renk) {
        mGovde = renk;
        invalidate();
        return this;
    }

    public ParcaKutu koyu(Boolean k) {
        mKoyu = k;
        if (mIkon != null) mIkon.setKoyu(koyu());
        invalidate();
        return this;
    }

    /** The board's own scale (held, coming, going), on top of the press. */
    void disOlcek(float k) {
        mDis = k;
        olcekle();
    }

    private void olcekle() {
        float k = mDis * (1f - 0.025f * mBasili.value());
        setScaleX(k);
        setScaleY(k);
    }

    private void anlat() {
        setContentDescription(mAd == null ? null : mDurum == null ? mAd : mAd + ", " + mDurum);
    }

    boolean koyu() {
        if (mKoyu != null) return mKoyu;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    private int govdeRengi() {
        return mGovde != null ? mGovde : LoxyColors.ramp(koyu()).tile;
    }

    // ------------------------------------------------------------------ layout

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        boolean kendi = MeasureSpec.getMode(hSpec) == MeasureSpec.UNSPECIFIED;
        int h = kendi ? Math.round((2 * PAY + PLAKA) * d) : MeasureSpec.getSize(hSpec);
        int iw = mTam ? w : Math.max(0, Math.round(w - 2 * (mGenis ? ICERIK_YAN - KAYDIRICI_YAN : ICERIK_YAN) * d));
        if (mSag != null) {
            mSag.measure(MeasureSpec.makeMeasureSpec(w / 2, MeasureSpec.AT_MOST),
                    MeasureSpec.makeMeasureSpec(Math.round(44 * d), MeasureSpec.AT_MOST));
        }
        if (mIcerik != null && kendi) {
            mIcerik.measure(MeasureSpec.makeMeasureSpec(iw, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            h = Math.round(ustPay() + mIcerik.getMeasuredHeight() + altPay());
        } else if (mIcerik != null) {
            int ih = Math.max(0, Math.round(h - ustPay() - altPay()));
            mIcerik.measure(MeasureSpec.makeMeasureSpec(iw, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(mTasar ? 0 : Math.max(ih, Math.round(44 * d)),
                            mTasar ? MeasureSpec.UNSPECIFIED : MeasureSpec.AT_MOST));
        }
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onLayout(boolean degisti, int l, int t, int r, int b) {
        mR.set(0, 0, r - l, b - t);
        if (mSag != null) {
            int sw = mSag.getMeasuredWidth();
            int sh = mSag.getMeasuredHeight();
            int sx = Math.round(getLayoutDirection() == LAYOUT_DIRECTION_RTL ? sagKenar() : (r - l) - sagKenar() - sw);
            float sy = mIcerik == null ? ((b - t) - sh) / 2f : (PAY + PLAKA / 2f) * d - sh / 2f;
            mSag.layout(sx, Math.round(sy), sx + sw, Math.round(sy) + sh);
        }
        if (mIcerik == null) return;
        int iw = mIcerik.getMeasuredWidth();
        int ih = mIcerik.getMeasuredHeight();
        int x = Math.round(((r - l) - iw) / 2f);
        // in the middle of the room under the header; a slider's 44 dp of touch may reach a little past that room
        float y = mTasar ? ustPay() : (ustPay() + (b - t) - altPay() - ih) / 2f;
        mIcerik.layout(x, Math.round(y), x + iw, Math.round(y) + ih);
    }

    /** A switch keeps 6 dp around its track: that much closer to the side, so the track itself stands on the margin. */
    private float sagKenar() {
        return (mSag instanceof ParcaAnahtar ? PAY - 6f : PAY) * d;
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void onDraw(Canvas c) {
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu());
        mBoya.setColor(govdeRengi());
        LoxySquircle.draw(c, mR, KOSE * d, mBoya);
        float b = Math.max(0f, Math.min(1f, mBasili.value()));
        if (b > 0.004f) {
            int p = ramp.pressed;
            mBoya.setColor((p & 0x00FFFFFF) | (Math.round((p >>> 24) * b) << 24));
            LoxySquircle.draw(c, mR, KOSE * d, mBoya);
        }
        if (mIkon == null) return;
        boolean r2l = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        int s = Math.round(ParcaOlcu.SATIRDA * d);
        // in the middle of its column, as in a row
        float kay = (ParcaOlcu.SUTUN - ParcaOlcu.SATIRDA) / 2f * d;
        int ix = Math.round(r2l ? mR.right - PAY * d - kay - s : PAY * d + kay);
        // a full tile with nothing under its header: the symbol on top, the words at the bottom, so it is not half empty;
        // on a lower one (the "add" page) the header stands in the middle
        boolean ayri = mIcerik == null && mR.height() > AYRI * d;
        int iy = Math.round(mIcerik == null && !ayri ? (mR.height() - s) / 2f
                : (PAY + (ayri ? 0f : (PLAKA - ParcaOlcu.SATIRDA) / 2f)) * d);
        mIkon.setBounds(ix, iy, ix + s, iy + s);
        mIkon.draw(c);
        float x = r2l ? ix - kay - ParcaOlcu.ARA * d : ix + s + kay + ParcaOlcu.ARA * d;
        float en = r2l ? x - PAY * d : mR.right - PAY * d - x;
        if (mSag != null) en -= mSag.getMeasuredWidth() + sagKenar() - PAY * d + 8f * d;
        float cy = iy + s / 2f;
        if (ayri) {
            x = r2l ? mR.right - ICERIK_YAN * d : ICERIK_YAN * d;
            en = mR.width() - 2 * ICERIK_YAN * d;
            cy = mR.bottom - (PAY + (mDurum == null ? 9f : 18.5f)) * d;
        }
        Paint.Align yon = r2l ? Paint.Align.RIGHT : Paint.Align.LEFT;
        mBaslik.setTextAlign(yon);
        mAyrinti.setTextAlign(yon);
        mBaslik.setColor(ramp.labelPrimary);
        mAyrinti.setColor(ramp.labelSecondary);
        if (mAd != null) {
            c.drawText(TextUtils.ellipsize(mAd, mBaslik, en, TextUtils.TruncateAt.END).toString(), x,
                    ParcaYazi.ortaTaban(mBaslik, mDurum == null ? cy : cy - 9.5f * d), mBaslik);
        }
        if (mDurum != null) {
            c.drawText(TextUtils.ellipsize(mDurum, mAyrinti, en, TextUtils.TruncateAt.END).toString(), x,
                    ParcaYazi.ortaTaban(mAyrinti, cy + 10.5f * d), mAyrinti);
        }
    }

    @Override
    protected void dispatchDraw(Canvas c) {
        if (mTasar) {
            c.save();
            c.clipRect(mR);
            super.dispatchDraw(c);
            c.restore();
        } else {
            super.dispatchDraw(c);
        }
        ParcaKenar.cizgi(c, mR, KOSE * d, govdeRengi(), koyu(), d);
    }

    @Override
    protected boolean verifyDrawable(Drawable who) {
        return who == mIkon || super.verifyDrawable(who);
    }

    // ------------------------------------------------------------------ touch

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        boolean r = super.onTouchEvent(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (isClickable()) mBasili.animateTo(1f);
                break;
            case MotionEvent.ACTION_MOVE:
                if (!isPressed()) mBasili.animateTo(0f);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                mBasili.animateTo(0f);
                break;
            default:
                break;
        }
        return r;
    }

    @Override
    public boolean performClick() {
        if (mIkon != null) mIkon.oynat(this);
        return super.performClick();
    }

    @Override
    public CharSequence getAccessibilityClassName() {
        return isClickable() ? android.widget.Button.class.getName() : ViewGroup.class.getName();
    }
}
