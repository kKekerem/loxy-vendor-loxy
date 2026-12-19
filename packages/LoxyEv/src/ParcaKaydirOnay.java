/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import com.loxy.common.LoxyHaptics;
import com.loxy.common.LoxyMotion;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

/**
 * "Kaydırarak onayla" — the slide-to-confirm control (power off, restart, emergency call, factory reset). A capsule
 * track with a round knob at the left carrying a symbol and a label that a soft light sweeps across. Drag the knob:
 * it follows the finger (rubber past the ends), the label fades as it goes; let go past 85 % and it completes, else
 * it springs back with a little bounce. While held, the knob turns into THE glass lens over the track (like the
 * switch). One line makes the track glass: {@code setLiquidGlass(true)}.
 *
 * <pre>
 *   ParcaKaydirOnay k = new ParcaKaydirOnay(c).yazi("kapatmak için kaydır").sembol(ParcaSembol.GUC, KIRMIZI);
 *   k.setLiquidGlass(true);
 *   k.setDinleyici(() -> kapat());
 * </pre>
 */
public class ParcaKaydirOnay extends View implements CamliParca {

    /** Called once when the slide completes. */
    public interface Dinleyici {
        void tamam(ParcaKaydirOnay k);
    }

    private final float mDensity;
    private final int mSlop;
    private final ParcaMercek mMercek;
    /** The knob's way, 0 (left) .. 1 (right). */
    private final LoxySpringValue mKonum;
    private final LoxySpringValue mBasili;
    /** The label's light, 0..1 across it (loops on a spring). */
    private final LoxySpringValue mIsik;
    private final RectF mRay = new RectF();
    private final RectF mTopuz = new RectF();
    private final Paint mP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mYazi = new Paint(Paint.ANTI_ALIAS_FLAG);
    private String mEtiket = "";
    private ParcaSembol mSembol;
    private int mSembolRenk = 0xFFFF453A;
    private int mTopuzRenk = 0xFFFFFFFF;
    private Boolean mKoyuZorla;
    private Dinleyici mDinleyici;
    private boolean mTamam;
    private boolean mSurukle;
    private float mX0;
    private float mKonum0;
    private final Runnable mIsikR = this::isikDongu;

    public ParcaKaydirOnay(Context c) {
        this(c, null);
    }

    public ParcaKaydirOnay(Context c, AttributeSet a) {
        super(c, a);
        mDensity = getResources().getDisplayMetrics().density;
        mSlop = ViewConfiguration.get(c).getScaledTouchSlop();
        mMercek = new ParcaMercek(this);
        mKonum = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_BOUNCY), (v, hz, s) -> {
            if (s && v > 0.99f && !mTamam) tamamlandi();
            invalidate();
        });
        mBasili = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.TOPUZ_CAM), (v, hz, s) -> invalidate());
        mIsik = new LoxySpringValue(0f, LoxyMotion.spring(1.6f, 1f), (v, hz, s) -> {
            invalidate();
            if (s && isAttachedToWindow()) postDelayed(mIsikR, 350);
        });
        setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                o.setRoundRect(Math.round(mRay.left), Math.round(mRay.top), Math.round(mRay.right),
                        Math.round(mRay.bottom), mRay.height() / 2f);
            }
        });
        setClickable(true);
        setFocusable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        // Apple's functional layer is glass by default (Anayasa Madde 71, LOXY_SIVI_CAM_YERLERI D1)
        ParcaCam.varsayilan(this, () -> true);
    }

    public ParcaKaydirOnay yazi(String s) {
        mEtiket = s == null ? "" : s;
        setContentDescription(mEtiket);
        invalidate();
        return this;
    }

    public ParcaKaydirOnay sembol(int sembol, int renk) {
        mSembol = ParcaSembol.of(sembol, ParcaSembol.Agirlik.KALIN);
        mSembolRenk = renk;
        invalidate();
        return this;
    }

    /** The knob's colour (white by default; a red knob for an emergency call). */
    public ParcaKaydirOnay topuz(int renk) {
        mTopuzRenk = renk;
        invalidate();
        return this;
    }

    public ParcaKaydirOnay koyu(boolean k) {
        mKoyuZorla = k;
        invalidate();
        return this;
    }

    public void setDinleyici(Dinleyici d) {
        mDinleyici = d;
    }

    /** Back to the start (springs back). */
    public void sifirla() {
        mTamam = false;
        mKonum.animateTo(0f);
    }

    /** For still frames: the knob at [t] (0..1), held or not. */
    public void gosterim(float t, boolean basili) {
        mKonum.snapTo(t);
        mBasili.snapTo(basili ? 1f : 0f);
    }

    public float konum() {
        return mKonum.value();
    }

    private boolean koyu() {
        if (mKoyuZorla != null) return mKoyuZorla;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        if (MeasureSpec.getMode(wSpec) == MeasureSpec.UNSPECIFIED) w = Math.round(300 * mDensity);
        int h = Math.round(68 * mDensity);
        if (MeasureSpec.getMode(hSpec) == MeasureSpec.EXACTLY) h = MeasureSpec.getSize(hSpec);
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        mRay.set(0, 0, w, h);
        invalidateOutline();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        postDelayed(mIsikR, 600);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(mIsikR);
        mIsik.stop();
        super.onDetachedFromWindow();
    }

    private void isikDongu() {
        if (!isAttachedToWindow()) return;
        mIsik.snapTo(-0.25f);
        mIsik.animateTo(1.25f);
    }

    private float topuzCap() {
        return mRay.height() - 2 * ic();
    }

    private float ic() {
        return Math.max(3f * mDensity, mRay.height() * 0.07f);
    }

    private void topuzYeri(float t) {
        float cap = topuzCap();
        float yol = mRay.width() - 2 * ic() - cap;
        float x = mRay.left + ic() + yol * t;
        mTopuz.set(x, mRay.top + ic(), x + cap, mRay.top + ic() + cap);
    }

    @Override
    protected void onDraw(Canvas c) {
        boolean koyu = koyu();
        float t = mKonum.value();
        // the track: THE glass when the flag is on (drawn behind by the glass layer), else a flat capsule
        if (!isLiquidGlass()) {
            mP.setColor(koyu ? 0x33FFFFFF : 0x1F000000);
            LoxySquircle.draw(c, mRay, mRay.height() / 2f, mP);
        }
        rayIci(c, t, koyu);
        topuzYeri(Math.max(-0.04f, Math.min(1.04f, t)));
        float b = mBasili.value();
        float kr = mTopuz.height() / 2f;
        if (b > 0.01f) {
            // held: the knob becomes the lens over the track (and its label)
            RectF lens = new RectF(mTopuz);
            float s = 1f + 0.12f * b;
            lens.inset(-(s - 1f) * lens.width() / 2f, -(s - 1f) * lens.height() / 2f);
            mMercek.ciz(c, lens, lens.height() / 2f, mRay, cv -> rayIci(cv, t, koyu), b);
        }
        // the white knob fades out while it is the lens, then comes back
        mP.setColor(mTopuzRenk);
        mP.setAlpha(Math.round(255 * (1f - 0.85f * b)));
        LoxySquircle.draw(c, mTopuz, kr, mP);
        mP.setAlpha(255);
        if (mSembol != null) {
            float sb = mTopuz.height() * 0.42f;
            mSembol.setBounds(Math.round(mTopuz.centerX() - sb / 2f), Math.round(mTopuz.centerY() - sb / 2f),
                    Math.round(mTopuz.centerX() + sb / 2f), Math.round(mTopuz.centerY() + sb / 2f));
            mSembol.setTint(b > 0.5f ? 0xFFFFFFFF : mSembolRenk);
            mSembol.draw(c);
        }
    }

    /** The track's own content: the label with its sweeping light, fading as the knob goes. */
    private void rayIci(Canvas c, float t, boolean koyu) {
        float a = Math.max(0f, 1f - t * 2.2f);
        if (a <= 0.01f || mEtiket.isEmpty()) return;
        float cap = topuzCap();
        float sol = mRay.left + ic() + cap;
        float cx = (sol + mRay.right) / 2f;
        mYazi.setTypeface(ParcaYazi.yuz(500));
        mYazi.setTextSize(Math.min(19f * mDensity, mRay.height() * 0.29f));
        mYazi.setTextAlign(Paint.Align.CENTER);
        float g = mYazi.measureText(mEtiket);
        float x0 = cx - g / 2f;
        float x1 = cx + g / 2f;
        int taban = koyu ? 0x8CFFFFFF : 0x8C000000;
        int parlak = koyu ? 0xFFFFFFFF : 0xFF000000;
        float isik = mIsik.value();
        float m = x0 + (x1 - x0) * isik;
        float yari = Math.max(40f * mDensity, g * 0.22f);
        mYazi.setShader(new LinearGradient(m - yari, 0, m + yari, 0, new int[] {taban, parlak, taban},
                new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        mYazi.setAlpha(Math.round(255 * a));
        Paint.FontMetrics fm = mYazi.getFontMetrics();
        c.drawText(mEtiket, cx, mRay.centerY() - (fm.ascent + fm.descent) / 2f, mYazi);
        mYazi.setShader(null);
        mYazi.setAlpha(255);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled() || mTamam) return false;
        float x = e.getX();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                topuzYeri(mKonum.value());
                if (!mTopuz.contains(x, e.getY()) && x > mTopuz.right + mSlop) return false;
                mX0 = x;
                mKonum0 = mKonum.value();
                mSurukle = false;
                mBasili.animateTo(1f);
                getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dx = x - mX0;
                if (!mSurukle && Math.abs(dx) > mSlop) mSurukle = true;
                if (!mSurukle) return true;
                float yol = mRay.width() - 2 * ic() - topuzCap();
                float v = mKonum0 + dx / Math.max(1f, yol);
                if (v < 0f) v *= 0.25f;
                if (v > 1f) v = 1f + (v - 1f) * 0.25f;
                mKonum.snapTo(v);
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                mBasili.animateTo(0f);
                if (mKonum.value() > 0.85f && e.getActionMasked() == MotionEvent.ACTION_UP) {
                    mKonum.setSpring(ParcaYay.uygun(getContext(), ParcaYay.APPLE_SNAPPY));
                    mKonum.animateTo(1f);
                } else {
                    mKonum.setSpring(ParcaYay.uygun(getContext(), ParcaYay.APPLE_BOUNCY));
                    mKonum.animateTo(0f);
                    if (mSurukle) LoxyHaptics.tick(this);
                }
                return true;
            default:
                return true;
        }
    }

    private void tamamlandi() {
        mTamam = true;
        LoxyHaptics.longPress(this);
        ParcaSes.cal(getContext(), ParcaSes.Tur.BASARI);
        if (mDinleyici != null) mDinleyici.tamam(this);
    }

    /** The real glass: a glass part is drawn in its stage's glass layer, not with the content. */
    @Override
    public void draw(android.graphics.Canvas c) {
        if (ParcaCamSahnesi.atla(this, c)) return;
        super.draw(c);
    }
}
