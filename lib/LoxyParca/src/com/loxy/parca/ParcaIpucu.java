/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityEvent;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

/**
 * Tip balloon (item 159.5, "İpucu balonu (oklu, kapatılabilir)"): a short tip pointing at the control it is about —
 * a symbol in the accent colour, a title, a line or two, and a close button — the way the system teaches a feature
 * once and then never again.
 *
 * <p>It grows out of its arrow's tip on a spring and goes back into it when closed (the × or a tap outside). Closing
 * it with × remembers the tip's key, so {@link #goster} does not show the same tip a second time
 * ({@link #sifirla} forgets them). With {@link SatirIci} the same tip sits inline in a list as a card.
 */
public class ParcaIpucu extends View {

    private static final String TERCIH = "loxy_ipuclari";

    private final float d;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mBaslik;
    private final TextPaint mMetin;
    private final Path mYol = new Path();
    private final Path mOk = new Path();
    private final RectF mKaynak = new RectF();
    private final RectF mKart = new RectF();
    private final RectF mX = new RectF();
    private final LoxySpringValue mAcilma;
    private final LoxySpringValue mXBasma;
    private View mKaynakView;
    private String mAnahtar;
    private String mBaslikYazi;
    private String mMetinYazi;
    private ParcaSembol mSembol;
    private int[] mRenk = ParcaVurgu.cift(getContext());
    private StaticLayout mMetinDuzen;
    private boolean mUstte;
    private boolean mKapaniyor;
    private boolean mHatirla;

    private ParcaIpucu(Context c) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        mBaslik = ParcaYazi.boya(ParcaYazi.Stil.GOVDE_KALIN, d);
        mMetin = ParcaYazi.boya(ParcaYazi.Stil.ALT_BASLIK, d);
        mAcilma = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_BOUNCY), (v, h, s) -> {
            invalidate();
            if (s && mKapaniyor && v < 0.05f) kaldir();
        });
        mXBasma = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.BASMA), (v, h, s) -> invalidate());
        setFocusableInTouchMode(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    // ------------------------------------------------------------------ showing

    /**
     * Shows the tip [anahtar] at [kaynak] inside [kok] (a full-size container), unless it was closed before.
     * Returns null when it is not shown.
     */
    public static ParcaIpucu goster(View kaynak, ViewGroup kok, String anahtar, int sembol, String baslik,
            String metin) {
        Context c = kok.getContext();
        if (anahtar != null && kapatildi(c, anahtar)) return null;
        ParcaIpucu t = new ParcaIpucu(c);
        t.mKaynakView = kaynak;
        t.mAnahtar = anahtar;
        t.mBaslikYazi = baslik;
        t.mMetinYazi = metin;
        if (sembol >= 0) {
            t.mSembol = ParcaSembol.of(sembol, ParcaSembol.Agirlik.YARI_KALIN);
            t.mSembol.setCallback(t);
        }
        t.setContentDescription(baslik + ". " + metin + ". Kapatmak için iki kez dokun.");
        kok.addView(t, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        t.post(t::ac);
        return t;
    }

    /** Whether the tip [anahtar] was closed with × before. */
    public static boolean kapatildi(Context c, String anahtar) {
        return tercih(c).getBoolean(anahtar, false);
    }

    /** Forgets every closed tip (they show again). */
    public static void sifirla(Context c) {
        tercih(c).edit().clear().apply();
    }

    private static SharedPreferences tercih(Context c) {
        return c.getApplicationContext().getSharedPreferences(TERCIH, Context.MODE_PRIVATE);
    }

    public ParcaIpucu renk(int[] cift) {
        mRenk = cift;
        invalidate();
        return this;
    }

    /** Closes it ([hatirla]: never show this key again). */
    public void kapat(boolean hatirla) {
        if (mKapaniyor) return;
        mKapaniyor = true;
        mHatirla = hatirla;
        mAcilma.animateTo(0f);
        if (hatirla && mAnahtar != null) tercih(getContext()).edit().putBoolean(mAnahtar, true).apply();
    }

    private void ac() {
        int[] a = new int[2];
        int[] b = new int[2];
        mKaynakView.getLocationOnScreen(a);
        getLocationOnScreen(b);
        float l = a[0] - b[0];
        float t = a[1] - b[1];
        mKaynak.set(l, t, l + mKaynakView.getWidth(), t + mKaynakView.getHeight());
        yerlestir();
        mAcilma.snapTo(0f);
        mAcilma.animateTo(1f);
        requestFocus();
        sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
    }

    private void kaldir() {
        if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
    }

    private boolean koyu() {
        int m = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return m == Configuration.UI_MODE_NIGHT_YES;
    }

    // ------------------------------------------------------------------ layout

    /** Under the source when it fits, else over it; as wide as the screen allows up to 340 dp. */
    private void yerlestir() {
        float W = getWidth();
        float H = getHeight();
        float kenar = 16 * d;
        float w = Math.min(340 * d, W - 2 * kenar);
        float pad = 16 * d;
        float sembolEni = mSembol != null ? 30 * d + 12 * d : 0f;
        float xEni = 28 * d;
        int metinEni = Math.max(10, Math.round(w - 2 * pad - sembolEni - xEni));
        mMetinDuzen = StaticLayout.Builder.obtain(mMetinYazi == null ? "" : mMetinYazi, 0,
                mMetinYazi == null ? 0 : mMetinYazi.length(), mMetin, metinEni)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(1.5f * d, 1f).build();
        float h = pad + 22 * d + 4 * d + mMetinDuzen.getHeight() + pad;
        float ok = 10 * d;
        float altta = mKaynak.bottom + ok + 2 * d;
        mUstte = altta + h > H - kenar;
        float top = mUstte ? mKaynak.top - ok - 2 * d - h : altta;
        float left = Math.max(kenar, Math.min(W - kenar - w, mKaynak.centerX() - w / 2f));
        mKart.set(left, top, left + w, top + h);
        mX.set(mKart.right - pad - 22 * d, mKart.top + pad - 2 * d, mKart.right - pad + 2 * d,
                mKart.top + pad + 22 * d);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (mKaynakView != null && mAcilma.value() > 0f) yerlestir();
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void onDraw(Canvas c) {
        if (mKart.isEmpty()) return;
        float a = Math.max(0f, mAcilma.value());
        if (a <= 0.01f) return;
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        // the arrow tip is where it grows from
        float okX = Math.max(mKart.left + 24 * d, Math.min(mKart.right - 24 * d, mKaynak.centerX()));
        float okY = mUstte ? mKart.bottom + 10 * d : mKart.top - 10 * d;
        c.save();
        float s = 0.2f + 0.8f * Math.min(1.06f, a);
        c.scale(s, s, okX, okY);
        mYol.rewind();
        LoxySquircle.addRect(mYol, mKart, 22 * d, LoxySquircle.N_CARD);
        mOk.rewind();
        float g = 11 * d;
        float kenar = mUstte ? mKart.bottom : mKart.top;
        float yon = mUstte ? 1f : -1f;
        mOk.moveTo(okX - g, kenar - yon);
        mOk.quadTo(okX - g * 0.38f, kenar, okX - 1.8f * d, kenar + yon * 8.6f * d);
        mOk.quadTo(okX, kenar + yon * 10 * d, okX + 1.8f * d, kenar + yon * 8.6f * d);
        mOk.quadTo(okX + g * 0.38f, kenar, okX + g, kenar - yon);
        mOk.close();
        mYol.op(mOk, Path.Op.UNION);
        mBoya.setColor(koyu ? LoxyColors.RAISED_DARK : 0xFFFFFFFF);
        mBoya.setShadowLayer(22 * d, 0, 8 * d, koyu ? 0x80000000 : 0x2E000000);
        mBoya.setAlpha(Math.round(255 * Math.min(1f, a * 1.5f)));
        c.drawPath(mYol, mBoya);
        mBoya.clearShadowLayer();
        float icerik = Math.max(0f, Math.min(1f, (a - 0.35f) / 0.5f));
        int alfa = Math.round(255 * icerik);
        float pad = 16 * d;
        float x = mKart.left + pad;
        if (mSembol != null) {
            float ss = 30 * d;
            mSembol.setTint(LoxyColors.pick(mRenk, koyu));
            mSembol.setAlpha(alfa);
            mSembol.setBounds(Math.round(x), Math.round(mKart.top + pad), Math.round(x + ss),
                    Math.round(mKart.top + pad + ss));
            mSembol.draw(c);
            mSembol.setAlpha(255);
            x += ss + 12 * d;
        }
        mBaslik.setColor(ramp.labelPrimary);
        mBaslik.setAlpha(alfa);
        c.drawText(mBaslikYazi == null ? "" : mBaslikYazi, x, ParcaYazi.ortaTaban(mBaslik, mKart.top + pad + 10 * d),
                mBaslik);
        mMetin.setColor(ramp.labelSecondary);
        mMetin.setAlpha(alfa);
        c.save();
        c.translate(x, mKart.top + pad + 26 * d);
        mMetinDuzen.draw(c);
        c.restore();
        // ×: a small grey circle
        float xs = 1f - 0.12f * mXBasma.value();
        float xr = 11 * d * xs;
        mBoya.setColor(koyu ? 0xFF3A3A3C : 0xFFE9E9EB);
        mBoya.setAlpha(alfa);
        ParcaKenar.daireGovde(c, mX.centerX(), mX.centerY(), xr, mBoya, koyu, d);
        mBoya.setColor(ramp.labelSecondary);
        mBoya.setAlpha(alfa);
        mBoya.setStrokeWidth(1.8f * d);
        mBoya.setStrokeCap(Paint.Cap.ROUND);
        float k = xr * 0.4f;
        c.drawLine(mX.centerX() - k, mX.centerY() - k, mX.centerX() + k, mX.centerY() + k, mBoya);
        c.drawLine(mX.centerX() + k, mX.centerY() - k, mX.centerX() - k, mX.centerY() + k, mBoya);
        c.restore();
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (mKapaniyor) return false;
        float x = e.getX();
        float y = e.getY();
        RectF xGenis = new RectF(mX);
        xGenis.inset(-10 * d, -10 * d);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (xGenis.contains(x, y)) {
                    mXBasma.animateTo(1f);
                    return true;
                }
                if (!mKart.contains(x, y)) {
                    // a tap outside closes it for now (it may come back next time); the touch goes on
                    kapat(false);
                    return false;
                }
                return true;
            case MotionEvent.ACTION_UP:
                mXBasma.animateTo(0f);
                if (xGenis.contains(x, y)) {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    kapat(true);
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                mXBasma.animateTo(0f);
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean performClick() {
        super.performClick();
        kapat(true);
        return true;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (e.getAction() == KeyEvent.ACTION_UP) kapat(false);
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    @Override
    protected boolean verifyDrawable(android.graphics.drawable.Drawable who) {
        return who == mSembol || super.verifyDrawable(who);
    }

    // ------------------------------------------------------------------ inline

    /** The same tip as a card in a list (no arrow); × folds it away on a spring and remembers it. */
    public static class SatirIci extends View {
        private final float d;
        private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint mBaslik;
        private final TextPaint mMetin;
        private final RectF mR = new RectF();
        private final RectF mX = new RectF();
        private final LoxySpringValue mKatlanma;
        private final String mAnahtar;
        private final String mBaslikYazi;
        private final String mMetinYazi;
        private final ParcaSembol mSembol;
        private StaticLayout mDuzen;
        private int mTamYukseklik;
        private int[] mRenk = ParcaVurgu.cift(getContext());
        private Boolean mKoyu;

        public SatirIci(Context c, String anahtar, int sembol, String baslik, String metin) {
            super(c);
            d = getResources().getDisplayMetrics().density;
            mAnahtar = anahtar;
            mBaslikYazi = baslik;
            mMetinYazi = metin;
            mBaslik = ParcaYazi.boya(ParcaYazi.Stil.GOVDE_KALIN, d);
            mMetin = ParcaYazi.boya(ParcaYazi.Stil.ALT_BASLIK, d);
            mSembol = sembol >= 0 ? ParcaSembol.of(sembol, ParcaSembol.Agirlik.YARI_KALIN) : null;
            if (mSembol != null) mSembol.setCallback(this);
            boolean kapali = anahtar != null && kapatildi(c, anahtar);
            mKatlanma = new LoxySpringValue(kapali ? 1f : 0f, ParcaYay.uygun(c, ParcaYay.APPLE_SMOOTH),
                    (v, h, s) -> {
                        requestLayout();
                        invalidate();
                        if (s && v > 0.98f) setVisibility(GONE);
                    });
            if (kapali) setVisibility(GONE);
            setContentDescription(baslik + ". " + metin);
            setClickable(true);
        }

        public SatirIci renk(int[] cift) {
            mRenk = cift;
            invalidate();
            return this;
        }

        public SatirIci koyu(Boolean k) {
            mKoyu = k;
            invalidate();
            return this;
        }

        private boolean koyu() {
            if (mKoyu != null) return mKoyu;
            int m = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            return m == Configuration.UI_MODE_NIGHT_YES;
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int w = MeasureSpec.getSize(wSpec);
            float pad = 16 * d;
            float sol = mSembol != null ? 30 * d + 12 * d : 0f;
            int metinEni = Math.max(10, Math.round(w - 2 * pad - sol - 28 * d));
            mDuzen = StaticLayout.Builder.obtain(mMetinYazi, 0, mMetinYazi.length(), mMetin, metinEni)
                    .setLineSpacing(1.5f * d, 1f).build();
            mTamYukseklik = Math.round(pad + 22 * d + 4 * d + mDuzen.getHeight() + pad);
            float k = Math.max(0f, Math.min(1f, mKatlanma.value()));
            setMeasuredDimension(w, Math.round(mTamYukseklik * (1f - k)));
        }

        @Override
        protected void onDraw(Canvas c) {
            float k = Math.max(0f, Math.min(1f, mKatlanma.value()));
            if (k >= 0.99f) return;
            boolean koyu = koyu();
            LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
            c.save();
            c.clipRect(0, 0, getWidth(), getHeight());
            float s = 1f - 0.1f * k;
            c.scale(s, s, getWidth() / 2f, 0f);
            int alfa = Math.round(255 * (1f - k));
            mR.set(0, 0, getWidth(), mTamYukseklik);
            mBoya.setColor(koyu ? LoxyColors.CELL_DARK : 0xFFFFFFFF);
            mBoya.setAlpha(alfa);
            ParcaKenar.govde(c, mR, 22 * d, mBoya, koyu, d);
            float pad = 16 * d;
            float x = pad;
            if (mSembol != null) {
                float ss = 30 * d;
                mSembol.setTint(LoxyColors.pick(mRenk, koyu));
                mSembol.setAlpha(alfa);
                mSembol.setBounds(Math.round(x), Math.round(pad), Math.round(x + ss), Math.round(pad + ss));
                mSembol.draw(c);
                x += ss + 12 * d;
            }
            mBaslik.setColor(ramp.labelPrimary);
            mBaslik.setAlpha(alfa);
            c.drawText(mBaslikYazi, x, ParcaYazi.ortaTaban(mBaslik, pad + 10 * d), mBaslik);
            mMetin.setColor(ramp.labelSecondary);
            mMetin.setAlpha(alfa);
            c.save();
            c.translate(x, pad + 26 * d);
            mDuzen.draw(c);
            c.restore();
            mX.set(getWidth() - pad - 22 * d, pad - 2 * d, getWidth() - pad + 2 * d, pad + 22 * d);
            mBoya.setColor(koyu ? 0xFF3A3A3C : 0xFFE9E9EB);
            mBoya.setAlpha(alfa);
            ParcaKenar.daireGovde(c, mX.centerX(), mX.centerY(), 11 * d, mBoya, koyu, d);
            mBoya.setColor(ramp.labelSecondary);
            mBoya.setAlpha(alfa);
            mBoya.setStrokeWidth(1.8f * d);
            mBoya.setStrokeCap(Paint.Cap.ROUND);
            float kk = 4.4f * d;
            c.drawLine(mX.centerX() - kk, mX.centerY() - kk, mX.centerX() + kk, mX.centerY() + kk, mBoya);
            c.drawLine(mX.centerX() + kk, mX.centerY() - kk, mX.centerX() - kk, mX.centerY() + kk, mBoya);
            c.restore();
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                RectF g = new RectF(mX);
                g.inset(-10 * d, -10 * d);
                if (g.contains(e.getX(), e.getY())) {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    kapat();
                    return true;
                }
            }
            return super.onTouchEvent(e);
        }

        /** Folds away and remembers. */
        public void kapat() {
            if (mAnahtar != null) tercih(getContext()).edit().putBoolean(mAnahtar, true).apply();
            mKatlanma.animateTo(1f);
        }

        /** Shows again (forgets its key). */
        public void geriGetir() {
            if (mAnahtar != null) tercih(getContext()).edit().remove(mAnahtar).apply();
            setVisibility(VISIBLE);
            mKatlanma.animateTo(0f);
        }

        @Override
        protected boolean verifyDrawable(android.graphics.drawable.Drawable who) {
            return who == mSembol || super.verifyDrawable(who);
        }
    }
}
