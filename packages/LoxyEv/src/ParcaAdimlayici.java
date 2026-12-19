/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.accessibility.AccessibilityNodeInfo;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxyHaptics;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

/**
 * Stepper (user, 9 Dec: "seçim elemanları"): a capsule with − and +. The pressed half lights up from the finger,
 * the symbol pops on a spring, holding repeats (faster the longer it is held), an end dims its half. No divider
 * line between the halves (decision 27 Oct: no dividers) — the halves are told apart by the light under the
 * finger. With {@code setLiquidGlass(true)} the capsule is our glass.
 */
public class ParcaAdimlayici extends View implements CamliParca {

    public interface Dinleyici {
        void degisti(ParcaAdimlayici a, int deger);
    }

    private final float mDensity;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ParcaSembol mEksi = ParcaSembol.of(ParcaSembol.EKSI, ParcaSembol.Agirlik.YARI_KALIN);
    private final ParcaSembol mArti = ParcaSembol.of(ParcaSembol.ARTI, ParcaSembol.Agirlik.YARI_KALIN);
    private final LoxySpringValue mSolBas;
    private final LoxySpringValue mSagBas;
    private final LoxySpringValue mSolPop;
    private final LoxySpringValue mSagPop;
    private int mDeger;
    private int mMin = 0;
    private int mMax = 10;
    private int mBasilan;
    private int mTekrar;
    private Boolean mKoyuZorla;
    private Dinleyici mDinleyici;
    private final Runnable mTekrarla = new Runnable() {
        @Override
        public void run() {
            if (mBasilan == 0) return;
            adim(mBasilan);
            mTekrar++;
            postDelayed(this, mTekrar < 4 ? 260 : (mTekrar < 12 ? 120 : 60));
        }
    };

    public ParcaAdimlayici(Context context) {
        super(context);
        mDensity = getResources().getDisplayMetrics().density;
        mSolBas = new LoxySpringValue(0f, ParcaYay.BASMA, (v, h, d) -> invalidate());
        mSagBas = new LoxySpringValue(0f, ParcaYay.BASMA, (v, h, d) -> invalidate());
        mSolPop = new LoxySpringValue(1f, ParcaYay.uygun(context, ParcaYay.APPLE_BOUNCY), (v, h, d) -> invalidate());
        mSagPop = new LoxySpringValue(1f, ParcaYay.uygun(context, ParcaYay.APPLE_BOUNCY), (v, h, d) -> invalidate());
        setClickable(true);
        setFocusable(true);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), v.getHeight() / 2f);
            }
        });
    }

    public ParcaAdimlayici aralik(int min, int max) {
        mMin = min;
        mMax = max;
        mDeger = Math.max(min, Math.min(max, mDeger));
        invalidate();
        return this;
    }

    public ParcaAdimlayici deger(int d) {
        mDeger = Math.max(mMin, Math.min(mMax, d));
        invalidate();
        return this;
    }

    public int deger() {
        return mDeger;
    }

    public ParcaAdimlayici koyu(Boolean k) {
        mKoyuZorla = k;
        invalidate();
        return this;
    }

    public ParcaAdimlayici dinleyici(Dinleyici d) {
        mDinleyici = d;
        return this;
    }

    private boolean koyu() {
        if (mKoyuZorla != null) return mKoyuZorla;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    private void adim(int yon) {
        int yeni = Math.max(mMin, Math.min(mMax, mDeger + yon));
        if (yeni == mDeger) {
            LoxyHaptics.reject(this);
            mBasilan = 0;
            return;
        }
        mDeger = yeni;
        LoxyHaptics.tick(this);
        LoxySpringValue pop = yon < 0 ? mSolPop : mSagPop;
        pop.snapTo(0.78f);
        pop.animateTo(1f);
        if (mDinleyici != null) mDinleyici.degisti(this, mDeger);
        invalidate();
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        setMeasuredDimension(resolveSize(Math.round(100 * mDensity), wSpec), resolveSize(Math.round(34 * mDensity), hSpec));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        invalidateOutline();
    }

    @Override
    protected void onDraw(Canvas c) {
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        float w = getWidth();
        float h = getHeight();
        float r = h / 2f;
        if (!ParcaCam.camli(this)) {
            mBoya.setColor(koyu ? 0x3D767680 : 0x1F767680);
            LoxySquircle.draw(c, 0, 0, w, h, r, mBoya);
        }
        yarim(c, 0, w / 2f, h, r, mSolBas.value(), true);
        yarim(c, w / 2f, w, h, r, mSagBas.value(), false);
        int s = Math.round(15 * mDensity);
        ciz(c, mEksi, w / 4f, h / 2f, s, mSolPop.value(), mDeger > mMin, ramp);
        ciz(c, mArti, w * 3f / 4f, h / 2f, s, mSagPop.value(), mDeger < mMax, ramp);
    }

    private void yarim(Canvas c, float l, float rr, float h, float r, float b, boolean sol) {
        b = Math.max(0f, Math.min(1f, b));
        if (b < 0.01f) return;
        mBoya.setColor(koyu() ? 0x33FFFFFF : 0x1A000000);
        mBoya.setAlpha(Math.round(mBoya.getAlpha() * b));
        c.save();
        c.clipRect(l, 0, rr, h);
        LoxySquircle.draw(c, 0, 0, getWidth(), h, r, mBoya);
        c.restore();
    }

    private void ciz(Canvas c, ParcaSembol s, float cx, float cy, int boy, float olcek, boolean etkin,
            LoxyColors.Ramp ramp) {
        s.setBounds(Math.round(cx - boy / 2f), Math.round(cy - boy / 2f), Math.round(cx + boy / 2f),
                Math.round(cy + boy / 2f));
        s.setOlcek(olcek);
        s.setTint(etkin ? ramp.labelPrimary : ramp.labelTertiary);
        s.draw(c);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                getParent().requestDisallowInterceptTouchEvent(true);
                mBasilan = e.getX() < getWidth() / 2f ? -1 : 1;
                (mBasilan < 0 ? mSolBas : mSagBas).animateTo(1f);
                adim(mBasilan);
                mTekrar = 0;
                postDelayed(mTekrarla, 480);
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(mTekrarla);
                mBasilan = 0;
                mSolBas.animateTo(0f);
                mSagBas.animateTo(0f);
                if (e.getActionMasked() == MotionEvent.ACTION_UP) performClick();
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.NumberPicker");
        info.setText(String.valueOf(mDeger));
    }

    /** The real glass: a glass part is drawn in its stage's glass layer, not with the content. */
    @Override
    public void draw(android.graphics.Canvas c) {
        if (ParcaCamSahnesi.atla(this, c)) return;
        super.draw(c);
    }
}
