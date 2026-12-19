/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.os.Bundle;
import android.os.Parcelable;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Checkable;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxyLiquidGlass;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

import java.util.ArrayList;
import java.util.List;

/**
 * Loxy selection marks — check boxes and radios — saved from Stüdyo round "onay_radyo" v3 (user, 4 Dec 07:43: "Çok
 * iyi bunlar olmuş"; earlier: "tik animasyonlu çok mükemmel", "içeriden gelmesin, tikle beraber çıksın yukarı").
 *
 * <p>The approved motion: a filled mark never floods out of its centre. The disc (or rounded square) fades in at
 * full size together with the tick, rising 4 dp into place and growing from 86 % with a small overshoot, while the
 * tick is written along its path — all on the {@link ParcaYay#ONAY} spring. The radio's dot grows with a small
 * overshoot after the fill. The accent is the system blue at full vibrancy ("renk canlılığı"). No added light
 * (4 Dec 19:50).
 *
 * <p>Styles: filled radio (default radio), ring radio, filled circle check (default check), ring check, rounded
 * square box (with a mixed state), trailing tick only (menus, single-choice lists), glass bead radio. Radios placed
 * in a {@link Grup} are mutually exclusive.
 *
 * <p>Real control: {@link Checkable}, keyboard, accessibility (check box / radio button with state), mixed state for
 * boxes, saved state, haptics, disabled state, 44 dp touch target.
 */
public class ParcaOnay extends View implements Checkable, CamliParca {

    public enum Bicim {
        /** Light grey disc; on: accent disc with a white dot. */
        RADYO(true),
        /** Grey ring; on: accent ring with an accent dot. */
        RADYO_HALKA(true),
        /** Light grey disc; on: accent disc rising with the written tick (v3, approved). */
        DAIRE_ONAY(false),
        /** Thin grey ring; on: as {@link #DAIRE_ONAY}. */
        HALKA_ONAY(false),
        /** Rounded square (super-ellipse); on: accent square rising with the tick; mixed: a white dash. */
        KUTU(false),
        /** Nothing when off; on: an accent tick written in (menus, single-choice lists). */
        TIK(true),
        /** Accent disc with a glass bead in the middle that bends the blue (Loxy option). */
        CAM_RADYO(true);

        final boolean radyo;

        Bicim(boolean radyo) {
            this.radyo = radyo;
        }
    }

    public interface Dinleyici {
        void degisti(ParcaOnay o, boolean secili);
    }

    /** Makes radios mutually exclusive. */
    public static final class Grup {
        private final List<ParcaOnay> mUyeler = new ArrayList<>();
        private Dinleyici mDinleyici;

        public void ekle(ParcaOnay o) {
            if (!mUyeler.contains(o)) mUyeler.add(o);
            o.mGrup = this;
        }

        public void setDinleyici(Dinleyici d) {
            mDinleyici = d;
        }

        public ParcaOnay secili() {
            for (ParcaOnay o : mUyeler) if (o.isChecked()) return o;
            return null;
        }

        void secildi(ParcaOnay kim) {
            for (ParcaOnay o : mUyeler) if (o != kim && o.isChecked()) o.setCheckedIc(false, true);
            if (mDinleyici != null) mDinleyici.degisti(kim, true);
        }
    }

    private final float mDensity;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mCizgi = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mPath = new Path();
    private final Path mTik = new Path();
    private final Path mParca = new Path();
    private final LoxySpringValue mAnim;
    private Bicim mBicim = Bicim.DAIRE_ONAY;
    private Boolean mKoyuZorla;
    private int mVurgu;
    private boolean mVurguOzel;
    private boolean mSecili;
    private boolean mKarisik;
    private Dinleyici mDinleyici;
    private Grup mGrup;
    private ParcaMercek mMercek;
    private Bitmap mResim;
    private Canvas mResimTuval;
    private float mBoyDp = 22f;
    private final RectF mCamR = new RectF();

    public ParcaOnay(Context context) {
        this(context, null);
    }

    public ParcaOnay(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDensity = getResources().getDisplayMetrics().density;
        mAnim = new LoxySpringValue(0f, ParcaYay.uygun(context, ParcaYay.ONAY), (v, vel, s) -> invalidate());
        camSekli();
        mCizgi.setStyle(Paint.Style.STROKE);
        mCizgi.setStrokeCap(Paint.Cap.ROUND);
        mCizgi.setStrokeJoin(Paint.Join.ROUND);
        mVurgu = canliVurgu(koyu());
        setClickable(true);
        setFocusable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    /** The system blue at full vibrancy (v2 "renk canlılığı"). */
    public static int canliVurgu(boolean koyu) {
        return LoxyColors.pick(LoxyColors.BLUE, koyu);
    }

    // ------------------------------------------------------------------ API

    public void setBicim(Bicim b) {
        mBicim = b == null ? Bicim.DAIRE_ONAY : b;
        invalidate();
    }

    public Bicim getBicim() {
        return mBicim;
    }

    /** Mark size in dp (22 by default; menus use 17). */
    public void setBoy(float dp) {
        mBoyDp = Math.max(12f, dp);
        requestLayout();
        invalidate();
    }

    public void setVurgu(int renk) {
        mVurgu = renk;
        mVurguOzel = true;
        invalidate();
    }

    public void setKoyu(Boolean koyu) {
        mKoyuZorla = koyu;
        if (!mVurguOzel) mVurgu = canliVurgu(koyu());
        invalidate();
    }

    public void setDinleyici(Dinleyici d) {
        mDinleyici = d;
    }

    /** Mixed ("some of the children") state for a box; cleared by any check change. */
    public void setKarisik(boolean karisik) {
        mKarisik = karisik && mBicim == Bicim.KUTU;
        float hedef = mKarisik || mSecili ? 1f : 0f;
        if (isAttachedToWindow() && isLaidOut()) mAnim.animateTo(hedef);
        else mAnim.snapTo(hedef);
        invalidate();
    }

    public boolean isKarisik() {
        return mKarisik;
    }

    /** Whether the mark is still moving (hosts that draw the mark themselves redraw only while this is true). */
    public boolean hareketli() {
        float hedef = mSecili || mKarisik ? 1f : 0f;
        return Math.abs(mAnim.value() - hedef) > 0.001f;
    }

    @Override
    public boolean isChecked() {
        return mSecili;
    }

    @Override
    public void setChecked(boolean secili) {
        setCheckedIc(secili, isAttachedToWindow() && isLaidOut());
        if (secili && mGrup != null) mGrup.secildi(this);
    }

    void setCheckedIc(boolean secili, boolean animasyon) {
        mKarisik = false;
        if (mSecili == secili) return;
        mSecili = secili;
        if (animasyon) mAnim.animateTo(secili ? 1f : 0f);
        else mAnim.snapTo(secili ? 1f : 0f);
        if (mDinleyici != null) mDinleyici.degisti(this, secili);
        sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_CLICKED);
        invalidate();
    }

    @Override
    public void toggle() {
        // a radio in a group cannot be switched off by tapping it again
        if (mBicim.radyo && mSecili) return;
        setChecked(!mSecili);
    }

    @Override
    public boolean performClick() {
        toggle();
        super.performClick();
        return true;
    }

    // ------------------------------------------------------------------ measuring

    private boolean koyu() {
        if (mKoyuZorla != null) return mKoyuZorla;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int s = Math.max(Math.round(44f * mDensity), Math.round(mBoyDp * mDensity));
        setMeasuredDimension(resolveSize(s + getPaddingLeft() + getPaddingRight(), wSpec),
                resolveSize(s + getPaddingTop() + getPaddingBottom(), hSpec));
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void onDraw(Canvas c) {
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        // glass: THE glass is behind (shape = the mark); the mark draws only its colour and its tick
        boolean cam = ParcaCam.camli(this);
        if (!isEnabled() && !cam) c.saveLayerAlpha(null, 110);
        float cx = getPaddingLeft() + (getWidth() - getPaddingLeft() - getPaddingRight()) / 2f;
        float cy = getPaddingTop() + (getHeight() - getPaddingTop() - getPaddingBottom()) / 2f;
        if (cam) {
            camIsaret(c, cx, cy, koyu);
        } else {
            isaretCiz(c, cx, cy, koyu, ramp);
        }
        if (isFocused() && !isInTouchMode()) {
            mCizgi.setStrokeWidth(2f * mDensity);
            mCizgi.setColor(mVurgu);
            c.drawCircle(cx, cy, mBoyDp * mDensity / 2f + 4f * mDensity, mCizgi);
        }
        if (!isEnabled() && !cam) c.restore();
    }

    /** The glass shape: the mark (a circle, or the rounded square of a box). */
    private void camSekli() {
        setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                float r = mBoyDp * mDensity / 2f;
                int cx = Math.round(getPaddingLeft() + (v.getWidth() - getPaddingLeft() - getPaddingRight()) / 2f);
                int cy = Math.round(getPaddingTop() + (v.getHeight() - getPaddingTop() - getPaddingBottom()) / 2f);
                int ri = Math.round(r);
                o.setRoundRect(cx - ri, cy - ri, cx + ri, cy + ri, mBicim == Bicim.KUTU ? r * 0.56f : r);
            }
        });
    }

    /** Glass mode mark: colour and tick on top of THE glass. */
    private void camIsaret(Canvas c, float cx, float cy, boolean koyu) {
        float a = Math.max(0f, mAnim.value());
        float on = Math.min(1f, a);
        float r = mBoyDp * mDensity / 2f * (1f + Math.max(-0.12f, Math.min(0f, mAnim.value())) * 1.2f);
        if (mBicim == Bicim.TIK) {
            if (a > 0.01f) {
                float k = Math.min(1f, a);
                mCizgi.setColor(mVurgu);
                mCizgi.setStrokeWidth(2.4f * mDensity * mBoyDp / 22f);
                tik(c, cx, cy, r * 0.62f, on);
            }
            return;
        }
        // a small swell when it turns on (the approved overshoot), then it settles
        float k = 0.94f + 0.06f * Math.max(on, Math.min(1.06f, a));
        mCamR.set(cx - r * k, cy - r * k, cx + r * k, cy + r * k);
        float rad = mBicim == Bicim.KUTU ? r * k * 0.56f : r * k * 2f;
        if (on > 0.001f) {
            // the mark's colour on top of the glass (the glass itself is ParcaCamKatmani)
            mPaint.setColor((mVurgu & 0x00FFFFFF) | (Math.round(255 * 0.92f * on) << 24));
            if (mBicim == Bicim.KUTU) LoxySquircle.draw(c, mCamR, rad, mPaint);
            else c.drawCircle(cx, cy, r * k, mPaint);
        }
        switch (mBicim) {
            case RADYO:
            case CAM_RADYO:
            case RADYO_HALKA: {
                float nokta = Math.max(0f, Math.min(1f, (a - 0.35f) / 0.65f));
                if (nokta > 0f) {
                    mPaint.setColor(0xFFFFFFFF);
                    c.drawCircle(cx, cy, r * 0.36f * nokta * Math.max(1f, a), mPaint);
                }
                break;
            }
            default:
                if (a > 0.01f) {
                    c.save();
                    c.translate(0f, (1f - on) * 4f * mDensity);
                    mCizgi.setColor(0xFFFFFFFF);
                    mCizgi.setStrokeWidth(2.2f * mDensity * mBoyDp / 22f);
                    if (mKarisik) {
                        float dw = r * 0.52f * on;
                        c.drawLine(cx - dw, cy, cx + dw, cy, mCizgi);
                    } else {
                        tik(c, cx, cy, mBicim == Bicim.KUTU ? r * 0.60f : r * 0.62f, on);
                    }
                    c.restore();
                }
                break;
        }
    }

    /** Draws the mark centred at ([cx], [cy]); public so lists and menus can draw marks in their own rows. */
    public void isaretCiz(Canvas c, float cx, float cy, boolean koyu, LoxyColors.Ramp ramp) {
        float a = Math.max(0f, mAnim.value());
        float on = Math.min(1f, a);
        // turning off overshoots too: the empty mark dips a little and springs back
        float r = mBoyDp * mDensity / 2f * (1f + Math.max(-0.12f, Math.min(0f, mAnim.value())) * 1.2f);
        int beyaz = LoxyColors.onColor(mVurgu);
        switch (mBicim) {
            case RADYO:
                mPaint.setColor(ramp.fill);
                c.drawCircle(cx, cy, r, mPaint);
                if (a > 0.01f) {
                    mPaint.setColor(mVurgu);
                    c.drawCircle(cx, cy, r * Math.min(1f, a * 1.25f), mPaint);
                    float nokta = Math.max(0f, Math.min(1f, (a - 0.35f) / 0.65f));
                    mPaint.setColor(beyaz);
                    c.drawCircle(cx, cy, r * 0.38f * nokta * Math.max(1f, a), mPaint);
                }
                break;
            case RADYO_HALKA:
                mCizgi.setStrokeWidth((1.6f + 0.6f * on) * mDensity);
                mCizgi.setColor(LoxyColors.mix(ramp.labelTertiary, mVurgu, on));
                c.drawCircle(cx, cy, r - mCizgi.getStrokeWidth() / 2f, mCizgi);
                if (a > 0.01f) {
                    mPaint.setColor(mVurgu);
                    c.drawCircle(cx, cy, r * 0.5f * a, mPaint);
                }
                break;
            case CAM_RADYO:
                mPaint.setColor(ramp.fill);
                c.drawCircle(cx, cy, r, mPaint);
                if (a > 0.01f) {
                    mPaint.setColor(mVurgu);
                    c.drawCircle(cx, cy, r * Math.min(1f, a * 1.25f), mPaint);
                    camBoncuk(c, cx, cy, r, a, koyu, ramp);
                }
                break;
            case TIK:
                if (a > 0.01f) {
                    mCizgi.setColor(mVurgu);
                    mCizgi.setStrokeWidth(2.4f * mDensity * mBoyDp / 22f);
                    tik(c, cx, cy, r * 0.95f, on);
                }
                break;
            case HALKA_ONAY:
                mCizgi.setStrokeWidth(1.5f * mDensity);
                mCizgi.setColor(ramp.labelTertiary);
                if (on < 0.99f) c.drawCircle(cx, cy, r, mCizgi);
                if (a > 0.01f) yukselenDaire(c, cx, cy, r, a, beyaz);
                break;
            case KUTU: {
                float s = 2f * r;
                RectF kutu = new RectF(cx - s / 2f, cy - s / 2f, cx + s / 2f, cy + s / 2f);
                mPath.reset();
                LoxySquircle.addRect(mPath, kutu, s * 0.28f, LoxySquircle.N_CARD);
                mPaint.setColor(ramp.fill);
                c.drawPath(mPath, mPaint);
                if (a > 0.01f) {
                    c.save();
                    c.translate(0f, (1f - on) * 4f * mDensity);
                    float k = 0.86f + 0.14f * Math.max(on, Math.min(1.06f, a));
                    c.scale(k, k, cx, cy);
                    mPaint.setColor(mVurgu);
                    mPaint.setAlpha(Math.round(255 * on));
                    c.drawPath(mPath, mPaint);
                    mPaint.setAlpha(255);
                    mCizgi.setColor(beyaz);
                    mCizgi.setStrokeWidth(2.2f * mDensity * mBoyDp / 22f);
                    if (mKarisik) {
                        float dw = s * 0.26f * on;
                        c.drawLine(cx - dw, cy, cx + dw, cy, mCizgi);
                    } else {
                        tik(c, cx, cy, s * 0.30f, on);
                    }
                    c.restore();
                }
                break;
            }
            default: // DAIRE_ONAY
                mPaint.setColor(ramp.fill);
                c.drawCircle(cx, cy, r, mPaint);
                if (a > 0.01f) yukselenDaire(c, cx, cy, r, a, beyaz);
                break;
        }
    }

    /** v3: the accent disc fades in at full size with the tick, rising 4 dp, growing from 86 % with overshoot. */
    private void yukselenDaire(Canvas c, float cx, float cy, float r, float a, int beyaz) {
        float on = Math.min(1f, a);
        c.save();
        c.translate(0f, (1f - on) * 4f * mDensity);
        float k = 0.86f + 0.14f * Math.max(on, Math.min(1.06f, a));
        c.scale(k, k, cx, cy);
        mPaint.setColor(mVurgu);
        mPaint.setAlpha(Math.round(255 * on));
        c.drawCircle(cx, cy, r, mPaint);
        mPaint.setAlpha(255);
        mCizgi.setColor(beyaz);
        mCizgi.setStrokeWidth(2.2f * mDensity * mBoyDp / 22f);
        tik(c, cx, cy, r * 0.62f, on);
        c.restore();
    }

    /** The tick written along its path up to [ilerleme]. */
    private void tik(Canvas c, float cx, float cy, float r, float ilerleme) {
        mTik.reset();
        mTik.moveTo(cx - r * 0.72f, cy + r * 0.04f);
        mTik.lineTo(cx - r * 0.22f, cy + r * 0.52f);
        mTik.lineTo(cx + r * 0.78f, cy - r * 0.52f);
        PathMeasure pm = new PathMeasure(mTik, false);
        mParca.reset();
        pm.getSegment(0f, pm.getLength() * Math.max(0f, Math.min(1f, ilerleme)), mParca, true);
        c.drawPath(mParca, mCizgi);
    }

    /** A glass bead in the middle of the radio that bends the accent under it. */
    private void camBoncuk(Canvas c, float cx, float cy, float r, float a, boolean koyu, LoxyColors.Ramp ramp) {
        // the bead is THE glass as a lens over the radio's own colours (ParcaMercek)
        if (mMercek == null) mMercek = new ParcaMercek(this);
        float br = r * 0.62f * Math.max(0f, Math.min(1.1f, (a - 0.2f) / 0.8f));
        if (br <= 0.5f) return;
        final float rr = r;
        final float aa = a;
        mMercek.ciz(c, new RectF(cx - br, cy - br, cx + br, cy + br), br, new RectF(cx - r, cy - r, cx + r, cy + r),
                cv -> {
                    mPaint.setColor(ramp.fill);
                    cv.drawCircle(cx, cy, rr, mPaint);
                    mPaint.setColor(mVurgu);
                    cv.drawCircle(cx, cy, rr * Math.min(1f, aa * 1.25f), mPaint);
                }, 0f);
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                setPressed(true);
                return true;
            case MotionEvent.ACTION_UP:
                setPressed(false);
                if (e.getX() >= 0 && e.getY() >= 0 && e.getX() <= getWidth() && e.getY() <= getHeight()) {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    performClick();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                setPressed(false);
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (isEnabled() && (keyCode == KeyEvent.KEYCODE_SPACE || keyCode == KeyEvent.KEYCODE_ENTER
                || keyCode == KeyEvent.KEYCODE_DPAD_CENTER)) {
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            performClick();
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }

    // ------------------------------------------------------------------ accessibility

    @Override
    public CharSequence getAccessibilityClassName() {
        return mBicim.radyo ? android.widget.RadioButton.class.getName() : android.widget.CheckBox.class.getName();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setCheckable(true);
        info.setChecked(mSecili);
        info.setStateDescription(mKarisik ? "Kısmen seçili" : (mSecili ? "Seçili" : "Seçili değil"));
    }

    @Override
    public void onInitializeAccessibilityEvent(AccessibilityEvent event) {
        super.onInitializeAccessibilityEvent(event);
        event.setChecked(mSecili);
    }

    // ------------------------------------------------------------------ state

    @Override
    protected Parcelable onSaveInstanceState() {
        Bundle b = new Bundle();
        b.putParcelable("ust", super.onSaveInstanceState());
        b.putBoolean("secili", mSecili);
        b.putBoolean("karisik", mKarisik);
        return b;
    }

    @Override
    protected void onRestoreInstanceState(Parcelable state) {
        if (state instanceof Bundle) {
            Bundle b = (Bundle) state;
            super.onRestoreInstanceState(b.getParcelable("ust"));
            mSecili = b.getBoolean("secili");
            mKarisik = b.getBoolean("karisik");
            mAnim.snapTo(mSecili || mKarisik ? 1f : 0f);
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
        mAnim.stop();
        mAnim.snapTo(mSecili || mKarisik ? 1f : 0f);
        super.onDetachedFromWindow();
    }

    /** The real glass: a glass part is drawn in its stage's glass layer, not with the content. */
    @Override
    public void draw(android.graphics.Canvas c) {
        if (ParcaCamSahnesi.atla(this, c)) return;
        super.draw(c);
    }
}
