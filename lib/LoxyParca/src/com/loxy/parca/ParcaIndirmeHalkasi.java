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
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.os.Bundle;
import android.util.AttributeSet;
import android.view.Choreographer;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

/**
 * Download ring (item 159.6, "İndirme halkası (durdur kareli)"): the control an app store or a file list uses for one
 * download.
 *
 * <p>States: {@link Durum#HAZIR} (a cloud with a down arrow — tap to start), {@link Durum#BEKLIYOR} (a thin ring with
 * a gap that turns, before the size is known), {@link Durum#INIYOR} (the ring fills with the progress, a stop mark in
 * the middle — a rounded squircle, never a hard square — tap to stop), {@link Durum#BITTI} (the ring closes, a tick is
 * drawn and the whole thing turns into an "Aç" capsule), {@link Durum#HATA} (a red ring and "!" — tap to try again).
 * Every change morphs on springs; pressing shrinks it a little.
 */
public class ParcaIndirmeHalkasi extends View {

    public enum Durum {
        HAZIR, BEKLIYOR, INIYOR, BITTI, HATA
    }

    public interface Dinleyici {
        /** The user tapped: [durum] is the state it was in (HAZIR/HATA → start, INIYOR/BEKLIYOR → stop, BITTI → open). */
        void dokunuldu(ParcaIndirmeHalkasi h, Durum durum);
    }

    private final float d;
    private final Paint mIz = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mDolu = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mSekil = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mR = new RectF();
    private final Path mYol = new Path();
    private final Path mParca = new Path();
    private final PathMeasure mOlcu = new PathMeasure();
    private final LoxySpringValue mIlerleme;
    private final LoxySpringValue mGecis;
    private final LoxySpringValue mBasma;
    private final LoxySpringValue mAc;
    private final LoxySpringValue mTik;
    private Durum mDurum = Durum.HAZIR;
    private Durum mOnceki = Durum.HAZIR;
    private float mDonme;
    private long mSonKare;
    private int[] mRenk = ParcaVurgu.cift(getContext());
    private Boolean mKoyu;
    private Dinleyici mDinleyici;
    private ParcaSembol mBulut;

    private final Choreographer.FrameCallback mDondur = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long t) {
            if (mSonKare != 0) mDonme = (mDonme + (t - mSonKare) / 1e9f * 300f) % 360f;
            mSonKare = t;
            invalidate();
            if (mDurum == Durum.BEKLIYOR && isAttachedToWindow()) {
                Choreographer.getInstance().postFrameCallback(this);
            } else {
                mSonKare = 0;
            }
        }
    };

    public ParcaIndirmeHalkasi(Context c) {
        this(c, null);
    }

    public ParcaIndirmeHalkasi(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        mIz.setStyle(Paint.Style.STROKE);
        mIz.setStrokeCap(Paint.Cap.ROUND);
        mDolu.setStyle(Paint.Style.STROKE);
        mDolu.setStrokeCap(Paint.Cap.ROUND);
        mSekil.setStrokeCap(Paint.Cap.ROUND);
        mSekil.setStrokeJoin(Paint.Join.ROUND);
        mIlerleme = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SMOOTH), (v, h, s) -> invalidate());
        mGecis = new LoxySpringValue(1f, ParcaYay.uygun(c, ParcaYay.APPLE_SNAPPY), (v, h, s) -> invalidate());
        mBasma = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.BASMA), (v, h, s) -> {
            float k = 1f - 0.1f * v;
            setScaleX(k);
            setScaleY(k);
        });
        mAc = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_BOUNCY), (v, h, s) -> {
            requestLayout();
            invalidate();
        });
        mTik = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.ONAY), (v, h, s) -> invalidate());
        mBulut = ParcaSembol.of(ParcaSembol.BULUT_INDIR, ParcaSembol.Agirlik.YARI_KALIN);
        mBulut.setCallback(this);
        setClickable(true);
        setFocusable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        erisim();
    }

    // ------------------------------------------------------------------ API (chainable)

    public ParcaIndirmeHalkasi durum(Durum yeni) {
        if (yeni == mDurum) return this;
        mOnceki = mDurum;
        mDurum = yeni;
        mGecis.snapTo(0f);
        mGecis.animateTo(1f);
        if (yeni == Durum.BEKLIYOR) {
            mSonKare = 0;
            Choreographer.getInstance().postFrameCallback(mDondur);
        }
        if (yeni == Durum.BITTI) {
            mIlerleme.animateTo(1f);
            mTik.snapTo(0f);
            mTik.animateTo(1f);
            mAc.animateTo(1f);
            performHapticFeedback(HapticFeedbackConstants.CONFIRM);
            ParcaSes.cal(getContext(), ParcaSes.Tur.BASARI);
        } else {
            mAc.animateTo(0f);
        }
        if (yeni == Durum.HAZIR) mIlerleme.animateTo(0f);
        if (yeni == Durum.HATA) performHapticFeedback(HapticFeedbackConstants.REJECT);
        erisim();
        invalidate();
        return this;
    }

    public Durum durum() {
        return mDurum;
    }

    /** Progress 0..1 (moves to INIYOR when it was waiting). */
    public ParcaIndirmeHalkasi ilerleme(float k) {
        if (mDurum == Durum.BEKLIYOR || mDurum == Durum.HAZIR) durum(Durum.INIYOR);
        mIlerleme.animateTo(Math.max(0f, Math.min(1f, k)));
        erisim();
        return this;
    }

    public ParcaIndirmeHalkasi renk(int[] cift) {
        mRenk = cift;
        invalidate();
        return this;
    }

    public ParcaIndirmeHalkasi koyu(Boolean koyu) {
        mKoyu = koyu;
        invalidate();
        return this;
    }

    public ParcaIndirmeHalkasi dinleyici(Dinleyici l) {
        mDinleyici = l;
        return this;
    }

    private void erisim() {
        switch (mDurum) {
            case HAZIR:
                setContentDescription("İndir");
                setStateDescription(null);
                break;
            case BEKLIYOR:
                setContentDescription("İndirmeyi durdur");
                setStateDescription("Bekliyor");
                break;
            case INIYOR:
                setContentDescription("İndirmeyi durdur");
                setStateDescription("%" + Math.round(mIlerleme.value() * 100) + " indirildi");
                break;
            case BITTI:
                setContentDescription("Aç");
                setStateDescription("İndirildi");
                break;
            default:
                setContentDescription("Yeniden dene");
                setStateDescription("İndirilemedi");
                break;
        }
    }

    private boolean koyu() {
        if (mKoyu != null) return mKoyu;
        int m = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return m == Configuration.UI_MODE_NIGHT_YES;
    }

    // ------------------------------------------------------------------ touch

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mBasma.animateTo(1f);
                return true;
            case MotionEvent.ACTION_UP:
                mBasma.animateTo(0f);
                if (e.getX() >= 0 && e.getY() >= 0 && e.getX() <= getWidth() && e.getY() <= getHeight()) {
                    performClick();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                mBasma.animateTo(0f);
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean performClick() {
        super.performClick();
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        if (mDinleyici != null) mDinleyici.dokunuldu(this, mDurum);
        return true;
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName(android.widget.Button.class.getName());
        if (mDurum == Durum.INIYOR) {
            info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_PERCENT,
                    0f, 100f, mIlerleme.value() * 100f));
        }
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle args) {
        return super.performAccessibilityAction(action, args);
    }

    // ------------------------------------------------------------------ size and drawing

    private float halkaBoyu() {
        return 30 * d;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        float ac = Math.max(0f, mAc.value());
        float w = halkaBoyu() + (72 * d - halkaBoyu()) * Math.min(1.1f, ac);
        setMeasuredDimension(Math.round(w) + getPaddingLeft() + getPaddingRight(),
                Math.round(halkaBoyu()) + getPaddingTop() + getPaddingBottom());
    }

    @Override
    protected boolean verifyDrawable(android.graphics.drawable.Drawable who) {
        return who == mBulut || super.verifyDrawable(who);
    }

    @Override
    protected void onDraw(Canvas c) {
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        int renk = LoxyColors.pick(mDurum == Durum.HATA ? LoxyColors.RED : mRenk, koyu);
        float h = getHeight() - getPaddingTop() - getPaddingBottom();
        float w = getWidth() - getPaddingLeft() - getPaddingRight();
        float cx = getPaddingLeft() + w / 2f;
        float cy = getPaddingTop() + h / 2f;
        float g = Math.max(0f, Math.min(1f, mGecis.value()));
        float ac = Math.max(0f, mAc.value());

        // BITTI: the ring opens into an "Aç" capsule
        if (ac > 0.02f) {
            int dolgu = koyu ? LoxyColors.RAISED_DARK : 0xFFEEEEF0;
            mSekil.setStyle(Paint.Style.FILL);
            mSekil.setColor(LoxyColors.mix(renk, dolgu, Math.min(1f, ac)));
            mR.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
            ParcaKenar.govde(c, mR, h / 2f, mSekil, koyu, d);
            float yaziK = Math.max(0f, Math.min(1f, (ac - 0.55f) / 0.45f));
            float tikK = 1f - yaziK;
            if (tikK > 0.01f) tikCiz(c, cx, cy, h * 0.42f, LoxyColors.onColor(renk), mTik.value(), tikK);
            if (yaziK > 0.01f) {
                android.text.TextPaint tp = ParcaYazi.boya(ParcaYazi.Stil.ALT_BASLIK_KALIN, d);
                tp.setTextAlign(Paint.Align.CENTER);
                tp.setColor(renk);
                tp.setAlpha(Math.round(255 * yaziK));
                c.drawText("Aç", cx, ParcaYazi.ortaTaban(tp, cy), tp);
            }
            return;
        }

        float r = h / 2f - 1.5f * d;
        float kal = 2.6f * d;
        mR.set(cx - r, cy - r, cx + r, cy + r);
        switch (mDurum) {
            case HAZIR: {
                float s = h * 0.95f * (0.7f + 0.3f * g);
                mBulut.setTint(renk);
                mBulut.setAlpha(Math.round(255 * g));
                mBulut.setBounds(Math.round(cx - s / 2f), Math.round(cy - s / 2f), Math.round(cx + s / 2f),
                        Math.round(cy + s / 2f));
                mBulut.draw(c);
                mBulut.setAlpha(255);
                break;
            }
            case BEKLIYOR: {
                mIz.setStrokeWidth(kal * 0.8f);
                mIz.setColor(ramp.labelTertiary);
                c.save();
                c.rotate(mDonme, cx, cy);
                c.drawArc(mR, 0f, 300f * g + 20f, false, mIz);
                c.restore();
                durdurCiz(c, cx, cy, h, renk, g);
                break;
            }
            case INIYOR:
            case HATA: {
                mIz.setStrokeWidth(kal);
                mIz.setColor(com.loxy.common.LoxyTint.deep(renk, koyu));
                c.drawOval(mR, mIz);
                float k = Math.max(0f, Math.min(1f, mIlerleme.value()));
                if (k > 0.001f) {
                    mDolu.setStrokeWidth(kal);
                    mDolu.setColor(renk);
                    c.drawArc(mR, -90f, 360f * k, false, mDolu);
                }
                if (mDurum == Durum.INIYOR) {
                    durdurCiz(c, cx, cy, h, renk, g);
                } else {
                    // "!" growing in
                    mSekil.setStyle(Paint.Style.STROKE);
                    mSekil.setStrokeWidth(2.6f * d);
                    mSekil.setColor(renk);
                    float boy = h * 0.2f * g;
                    c.drawLine(cx, cy - boy, cx, cy + boy * 0.3f, mSekil);
                    mSekil.setStyle(Paint.Style.FILL);
                    c.drawCircle(cx, cy + h * 0.2f, 1.6f * d * g, mSekil);
                }
                break;
            }
            default:
                break;
        }
    }

    /** The stop mark: a small squircle, grown in by [g]. */
    private void durdurCiz(Canvas c, float cx, float cy, float h, int renk, float g) {
        float s = h * 0.27f * (0.5f + 0.5f * g);
        mSekil.setStyle(Paint.Style.FILL);
        mSekil.setColor(renk);
        mR.set(cx - s / 2f, cy - s / 2f, cx + s / 2f, cy + s / 2f);
        LoxySquircle.draw(c, mR, s * 0.3f, mSekil);
    }

    /** A tick written along its length by [yaz], faded by [alfa]. */
    private void tikCiz(Canvas c, float cx, float cy, float r, int renk, float yaz, float alfa) {
        mYol.reset();
        mYol.moveTo(cx - r * 0.5f, cy + r * 0.02f);
        mYol.lineTo(cx - r * 0.12f, cy + r * 0.38f);
        mYol.lineTo(cx + r * 0.52f, cy - r * 0.34f);
        mOlcu.setPath(mYol, false);
        mParca.reset();
        mOlcu.getSegment(0f, mOlcu.getLength() * Math.max(0f, Math.min(1f, yaz)), mParca, true);
        mSekil.setStyle(Paint.Style.STROKE);
        mSekil.setStrokeWidth(2.8f * d);
        mSekil.setColor(renk);
        mSekil.setAlpha(Math.round(255 * alfa));
        c.drawPath(mParca, mSekil);
        mSekil.setAlpha(255);
    }

    @Override
    protected void onDetachedFromWindow() {
        Choreographer.getInstance().removeFrameCallback(mDondur);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (mDurum == Durum.BEKLIYOR) Choreographer.getInstance().postFrameCallback(mDondur);
    }
}
