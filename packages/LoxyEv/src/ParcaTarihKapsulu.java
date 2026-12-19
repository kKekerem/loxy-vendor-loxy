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
import android.text.TextPaint;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

import java.util.Calendar;
import java.util.Locale;

/**
 * The compact date / time picker (item 161.16): what sits at the end of a settings or form row — a grey capsule
 * with the date ("10 Ara 2026") or the time ("20:00") in the accent. A tap opens the picker in a popover growing
 * out of the capsule: {@link ParcaTakvim} for a date, the time wheel ({@link ParcaTekerlek#saat}) for a time. While
 * it is open the capsule's text stays in the accent and its fill deepens (the reference's "editing" look); the
 * value changes as the user picks, the listener hears every change.
 */
public class ParcaTarihKapsulu extends View implements CamliParca {

    public enum Tur {
        TARIH, SAAT
    }

    public interface Dinleyici {
        /** Date: {year, month (0-based), day}; time: {hour, minute}. */
        void degisti(int[] deger);
    }

    private final float d;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mYazi;
    private final RectF mR = new RectF();
    private final LoxySpringValue mBasili;
    private final LoxySpringValue mAcik;
    private Tur mTur = Tur.TARIH;
    private int mYil;
    private int mAy;
    private int mGun;
    private int mSaat;
    private int mDakika;
    private Boolean mKoyuZorla;
    private Integer mVurgu;
    private Dinleyici mDinleyici;
    private ParcaPopover mPopover;

    public ParcaTarihKapsulu(Context c) {
        this(c, null);
    }

    public ParcaTarihKapsulu(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        mYazi = ParcaYazi.boya(ParcaYazi.Stil.GOVDE, d);
        mYazi.setTextAlign(Paint.Align.CENTER);
        mYazi.setFontFeatureSettings("tnum");
        mBasili = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.BASMA), (v, h, s) -> invalidate());
        mAcik = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SNAPPY), (v, h, s) -> invalidate());
        Calendar b = Calendar.getInstance();
        mYil = b.get(Calendar.YEAR);
        mAy = b.get(Calendar.MONTH);
        mGun = b.get(Calendar.DAY_OF_MONTH);
        mSaat = b.get(Calendar.HOUR_OF_DAY);
        mDakika = b.get(Calendar.MINUTE);
        setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                kapsul(mR);
                o.setRoundRect(Math.round(mR.left), Math.round(mR.top), Math.round(mR.right), Math.round(mR.bottom),
                        mR.height() / 2f);
            }
        });
        setClickable(true);
        setFocusable(true);
        // Apple's functional layer is glass by default (Anayasa Madde 71, LOXY_SIVI_CAM_YERLERI D1)
        ParcaCam.varsayilan(this, () -> true);
    }

    // ------------------------------------------------------------------ API (chainable)

    public ParcaTarihKapsulu tur(Tur t) {
        mTur = t == null ? Tur.TARIH : t;
        requestLayout();
        invalidate();
        return this;
    }

    public ParcaTarihKapsulu tarih(int yil, int ay, int gun) {
        mYil = yil;
        mAy = ay;
        mGun = gun;
        requestLayout();
        invalidate();
        return this;
    }

    public ParcaTarihKapsulu saat(int saat, int dakika) {
        mSaat = saat;
        mDakika = dakika;
        requestLayout();
        invalidate();
        return this;
    }

    public ParcaTarihKapsulu dinleyici(Dinleyici l) {
        mDinleyici = l;
        return this;
    }

    public ParcaTarihKapsulu koyu(Boolean k) {
        mKoyuZorla = k;
        invalidate();
        return this;
    }

    public ParcaTarihKapsulu vurgu(int r) {
        mVurgu = r;
        invalidate();
        return this;
    }

    /** "10 Ara 2026" / "20:00". */
    public String metin() {
        if (mTur == Tur.SAAT) return String.format(Locale.ROOT, "%02d:%02d", mSaat, mDakika);
        return mGun + " " + ParcaTakvim.KISA_AYLAR[mAy] + " " + mYil;
    }

    // ------------------------------------------------------------------ layout & drawing

    private boolean koyu() {
        if (mKoyuZorla != null) return mKoyuZorla;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        // measured with the widest digits so the capsule does not change size as the value changes
        float w = mYazi.measureText(mTur == Tur.SAAT ? "00:00" : "28 Ağu 2026") + 2 * 12 * d;
        int pad = Math.round(6 * d);
        setMeasuredDimension(resolveSize(Math.round(w) + 2 * pad, wSpec),
                resolveSize(Math.round(34 * d) + 2 * pad, hSpec));
    }

    private void kapsul(RectF out) {
        float b = 1f + 0.06f * Math.max(0f, Math.min(1.2f, mBasili.value()));
        float w = (getWidth() - 12 * d) * b;
        float h = 34 * d * b;
        out.set(getWidth() / 2f - w / 2f, getHeight() / 2f - h / 2f, getWidth() / 2f + w / 2f,
                getHeight() / 2f + h / 2f);
    }

    @Override
    protected void onDraw(Canvas c) {
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        int vurgu = mVurgu != null ? mVurgu : LoxyColors.pick(LoxyColors.BLUE, koyu);
        float acik = Math.max(0f, Math.min(1f, mAcik.value()));
        kapsul(mR);
        if (!ParcaCam.camli(this)) {
            int dolgu = LoxyColors.mix(ramp.fill | 0xFF000000 & ramp.fill, (vurgu & 0x00FFFFFF) | 0x33000000, acik);
            mBoya.setColor(dolgu);
            LoxySquircle.draw(c, mR, mR.height() / 2f, mBoya);
        } else {
            invalidateOutline();
        }
        mYazi.setColor(ParcaCam.camli(this) && acik < 0.5f ? (koyu ? 0xFFFFFFFF : 0xE6000000) : vurgu);
        mYazi.setTextSize(ParcaYazi.Stil.GOVDE.sp * d * (1f + 0.06f * Math.max(0f, mBasili.value())));
        c.drawText(metin(), mR.centerX(), ParcaYazi.ortaTaban(mYazi, mR.centerY()), mYazi);
    }

    // ------------------------------------------------------------------ picking

    private void ac() {
        ViewGroup kok = ParcaPopover.kokBul(this);
        if (kok == null || (mPopover != null && mPopover.acik())) return;
        View icerik;
        if (mTur == Tur.SAAT) {
            ParcaTekerlek t = ParcaTekerlek.saat(getContext(), mSaat, mDakika);
            t.setKoyu(mKoyuZorla);
            t.setBirim(0, "sa");
            t.setBirim(1, "dk");
            t.setDinleyici((tk, sutun, i) -> {
                mSaat = tk.getSecili(0);
                mDakika = tk.getSecili(1);
                invalidate();
                if (mDinleyici != null) mDinleyici.degisti(new int[] {mSaat, mDakika});
            });
            t.setLayoutParams(new ViewGroup.LayoutParams(Math.round(260 * d), ViewGroup.LayoutParams.WRAP_CONTENT));
            icerik = t;
        } else {
            ParcaTakvim t = new ParcaTakvim(getContext()).tarih(mYil, mAy, mGun).koyu(mKoyuZorla);
            if (mVurgu != null) t.vurgu(mVurgu);
            t.dinleyici((y, a, g) -> {
                mYil = y;
                mAy = a;
                mGun = g;
                invalidate();
                if (mDinleyici != null) mDinleyici.degisti(new int[] {y, a, g});
            });
            icerik = t;
        }
        mPopover = ParcaPopover.goster(this, kok, icerik, true).koyu(mKoyuZorla);
        mPopover.kapaninca(() -> {
            mAcik.animateTo(0f);
            sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_SELECTED);
        });
        mAcik.animateTo(1f);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mBasili.animateTo(1f);
                setPressed(true);
                invalidateOutline();
                return true;
            case MotionEvent.ACTION_MOVE: {
                float slop = 12 * d;
                boolean icinde = e.getX() > -slop && e.getY() > -slop && e.getX() < getWidth() + slop
                        && e.getY() < getHeight() + slop;
                if (icinde != isPressed()) {
                    setPressed(icinde);
                    mBasili.animateTo(icinde ? 1f : 0f);
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
                mBasili.animateTo(0f);
                if (isPressed()) {
                    setPressed(false);
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    performClick();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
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
        ac();
        return r;
    }

    @Override
    public CharSequence getAccessibilityClassName() {
        return android.widget.Button.class.getName();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setText(mTur == Tur.SAAT ? metin() : ParcaTakvim.uzunAd(mYil, mAy, mGun));
        info.setHintText(mTur == Tur.SAAT ? "Saati değiştirmek için dokun" : "Tarihi değiştirmek için dokun");
    }

    @Override
    protected void onDetachedFromWindow() {
        if (mPopover != null) mPopover.kapat();
        mBasili.stop();
        mAcik.stop();
        super.onDetachedFromWindow();
    }

    /** The real glass: a glass part is drawn in its stage's glass layer, not with the content. */
    @Override
    public void draw(android.graphics.Canvas c) {
        if (ParcaCamSahnesi.atla(this, c)) return;
        super.draw(c);
    }
}
