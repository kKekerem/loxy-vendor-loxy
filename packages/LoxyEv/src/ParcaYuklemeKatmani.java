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
import android.graphics.RectF;
import android.text.TextPaint;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

/**
 * Loading overlay (item 159.5, "Yükleme katmanı"): while something runs that the screen must wait for, the screen
 * dims a little and a glass capsule in the middle shows the eight-leaf activity indicator and what is happening
 * ("Yedekleniyor…"), optionally with a progress bar.
 *
 * <p>It appears only if the work takes longer than a moment (300 ms by default), so quick work never flashes it;
 * it grows in from 90 % on a spring and shrinks away the same way. Touches under it are held. The indicator steps
 * its bright leaf round twelve times a second, as the system's does (a stepped frame clock, not a duration
 * animation).
 */
public class ParcaYuklemeKatmani extends View implements CamliParca {

    private static final int ETIKET = 0x7F0B0E03;

    private final float d;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mYazi;
    private final RectF mKapsul = new RectF();
    private final RectF mR = new RectF();
    private final LoxySpringValue mGorun;
    private final LoxySpringValue mIlerleme;
    private String mMetin = "";
    private float mHedefIlerleme = -1f;
    private int mAdim;
    private long mSonAdim;
    private boolean mGidiyor;
    private final Runnable mGoster;

    private final Choreographer.FrameCallback mSaat = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long t) {
            if (t - mSonAdim >= 83_000_000L) {
                mSonAdim = t;
                mAdim = (mAdim + 1) % 8;
                invalidate();
            }
            if (isAttachedToWindow() && !mGidiyor) Choreographer.getInstance().postFrameCallback(this);
        }
    };

    private ParcaYuklemeKatmani(Context c) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        mYazi = ParcaYazi.boya(ParcaYazi.Stil.ALT_BASLIK_KALIN, d);
        mGorun = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SNAPPY), (v, h, s) -> {
            invalidate();
            invalidateOutline();
            if (s && mGidiyor && v < 0.02f) kaldir();
        });
        mIlerleme = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.KAYDIRICI), (v, h, s) -> invalidate());
        mGoster = () -> {
            mGorun.animateTo(1f);
            announceForAccessibility(mMetin);
        };
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                float g = Math.max(0f, Math.min(1.05f, mGorun.value()));
                if (g < 0.02f || mKapsul.isEmpty()) {
                    o.setEmpty();
                    return;
                }
                float s = 0.9f + 0.1f * g;
                float w = mKapsul.width() * s;
                float h = mKapsul.height() * s;
                o.setRoundRect(Math.round(mKapsul.centerX() - w / 2f), Math.round(mKapsul.centerY() - h / 2f),
                        Math.round(mKapsul.centerX() + w / 2f), Math.round(mKapsul.centerY() + h / 2f), 26 * d * s);
            }
        });
        setClickable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    // ------------------------------------------------------------------ API

    /** Starts waiting over [kok] with [metin]; shows after [gecikmeMs] if still waiting. */
    public static ParcaYuklemeKatmani baslat(ViewGroup kok, String metin, long gecikmeMs) {
        Object o = kok.getTag(ETIKET);
        ParcaYuklemeKatmani k;
        if (o instanceof ParcaYuklemeKatmani && ((ParcaYuklemeKatmani) o).getParent() == kok) {
            k = (ParcaYuklemeKatmani) o;
            k.mGidiyor = false;
        } else {
            k = new ParcaYuklemeKatmani(kok.getContext());
            kok.setTag(ETIKET, k);
            kok.addView(k, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            k.setLiquidGlass(true);
        }
        k.metin(metin);
        k.removeCallbacks(k.mGoster);
        if (gecikmeMs <= 0) k.mGoster.run();
        else k.postDelayed(k.mGoster, gecikmeMs);
        Choreographer.getInstance().postFrameCallback(k.mSaat);
        return k;
    }

    public static ParcaYuklemeKatmani baslat(ViewGroup kok, String metin) {
        return baslat(kok, metin, 300L);
    }

    /** Changes the line ("Fotoğraflar kopyalanıyor…"). */
    public ParcaYuklemeKatmani metin(String m) {
        mMetin = m == null ? "" : m;
        setContentDescription(mMetin);
        konumla();
        invalidate();
        return this;
    }

    /** Progress 0..1 (a thin bar appears under the line); negative hides it. */
    public ParcaYuklemeKatmani ilerleme(float k) {
        boolean ilk = mHedefIlerleme < 0f;
        mHedefIlerleme = k;
        if (k >= 0f) {
            if (ilk) mIlerleme.snapTo(k);
            else mIlerleme.animateTo(k);
        }
        konumla();
        invalidate();
        return this;
    }

    /** The work is done: goes away (or never shows if it was quick). */
    public void bitir() {
        removeCallbacks(mGoster);
        mGidiyor = true;
        if (mGorun.value() < 0.02f) kaldir();
        else mGorun.animateTo(0f);
    }

    /** Ends the overlay over [kok], if any. */
    public static void bitir(ViewGroup kok) {
        Object o = kok.getTag(ETIKET);
        if (o instanceof ParcaYuklemeKatmani) ((ParcaYuklemeKatmani) o).bitir();
    }

    private void kaldir() {
        Choreographer.getInstance().removeFrameCallback(mSaat);
        ViewGroup p = (ViewGroup) getParent();
        if (p != null) {
            setLiquidGlass(false);
            p.removeView(this);
            if (p.getTag(ETIKET) == this) p.setTag(ETIKET, null);
        }
    }

    private boolean koyu() {
        int m = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return m == Configuration.UI_MODE_NIGHT_YES;
    }

    // ------------------------------------------------------------------ layout and drawing

    private void konumla() {
        float metinEni = Math.min(mYazi.measureText(mMetin), getWidth() * 0.6f);
        float w = Math.max(150 * d, 22 * d + 28 * d + 12 * d + metinEni + 24 * d);
        float h = mHedefIlerleme >= 0f ? 74 * d : 60 * d;
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        mKapsul.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
        invalidateOutline();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        konumla();
    }

    @Override
    protected void onDraw(Canvas c) {
        float g = Math.max(0f, Math.min(1.05f, mGorun.value()));
        if (g <= 0.01f) return;
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        mBoya.setColor(0xFF000000);
        mBoya.setAlpha(Math.round(255 * 0.18f * Math.min(1f, g)));
        c.drawRect(0, 0, getWidth(), getHeight(), mBoya);
        float s = 0.9f + 0.1f * g;
        c.save();
        c.scale(s, s, mKapsul.centerX(), mKapsul.centerY());
        if (!ParcaCam.camli(this)) {
            mBoya.setColor(koyu ? 0xFF2C2C2E : 0xFFFFFFFF);
            mBoya.setAlpha(Math.round(255 * Math.min(1f, g)));
            mBoya.setShadowLayer(18 * d, 0, 6 * d, koyu ? 0x66000000 : 0x26000000);
            LoxySquircle.draw(c, mKapsul, 26 * d, mBoya);
            mBoya.clearShadowLayer();
        }
        int alfa = Math.round(255 * Math.max(0f, Math.min(1f, (g - 0.3f) / 0.7f)));
        float ix = mKapsul.left + 22 * d + 14 * d;
        float iy = mHedefIlerleme >= 0f ? mKapsul.top + 30 * d : mKapsul.centerY();
        yapraklar(c, ix, iy, 12 * d, ramp.labelPrimary, alfa);
        float tx = ix + 14 * d + 12 * d;
        mYazi.setColor(ramp.labelPrimary);
        mYazi.setAlpha(alfa);
        String m = android.text.TextUtils.ellipsize(mMetin, mYazi, mKapsul.right - 20 * d - tx,
                android.text.TextUtils.TruncateAt.END).toString();
        c.drawText(m, tx, ParcaYazi.ortaTaban(mYazi, iy), mYazi);
        if (mHedefIlerleme >= 0f) {
            float bh = 4 * d;
            float sol = mKapsul.left + 22 * d;
            float sag = mKapsul.right - 22 * d;
            float y = mKapsul.bottom - 18 * d;
            mR.set(sol, y - bh / 2f, sag, y + bh / 2f);
            mBoya.setColor(koyu ? 0x3DFFFFFF : 0x24000000);
            mBoya.setAlpha(Math.round(((koyu ? 0x3D : 0x24)) * alfa / 255f));
            LoxySquircle.draw(c, mR, bh / 2f, mBoya);
            float k = Math.max(0f, Math.min(1f, mIlerleme.value()));
            if (k > 0.001f) {
                mR.right = sol + Math.max(bh, (sag - sol) * k);
                mBoya.setColor(LoxyColors.pick(LoxyColors.BLUE, koyu));
                mBoya.setAlpha(alfa);
                LoxySquircle.draw(c, mR, bh / 2f, mBoya);
            }
        }
        c.restore();
    }

    /** Eight rounded leaves, the bright one stepping round, the rest fading behind it. */
    private void yapraklar(Canvas c, float cx, float cy, float r, int renk, int alfa) {
        mBoya.setColor(renk);
        float uz = r * 0.5f;
        float en = Math.max(1.6f * d, r * 0.2f);
        for (int i = 0; i < 8; i++) {
            int fark = (mAdim - i + 8) % 8;
            float a = 1f - fark / 8f * 0.75f;
            mBoya.setAlpha(Math.round(alfa * a));
            c.save();
            c.rotate(i * 45f, cx, cy);
            mR.set(cx - en / 2f, cy - r, cx + en / 2f, cy - r + uz);
            LoxySquircle.draw(c, mR, en / 2f, mBoya);
            c.restore();
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        // the screen waits: touches under it are held while it is up
        return mGorun.value() > 0.05f || !mGidiyor;
    }

    @Override
    protected void onDetachedFromWindow() {
        Choreographer.getInstance().removeFrameCallback(mSaat);
        super.onDetachedFromWindow();
    }

    /** The real glass: a glass part is drawn in its stage's glass layer, not with the content. */
    @Override
    public void draw(android.graphics.Canvas c) {
        if (ParcaCamSahnesi.atla(this, c)) return;
        super.draw(c);
    }
}
