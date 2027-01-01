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
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

import java.util.ArrayList;
import java.util.List;

/**
 * Breadcrumb (item 159.4, "Ekmek kırıntısı (dosyalar)"): where you are in a tree — "Dahili › Download › Fotoğraflar"
 * — each level a tappable piece, the current one in bold, chevrons between.
 *
 * <p>Going deeper, the new piece slides in from the trailing side and the row scrolls on a spring so the current
 * one is always in view; going up, the pieces after the chosen one fold away. The row scrolls sideways with a finger
 * (rubber band at the ends, fling on a spring). The first piece may carry a symbol (a drive, a cloud).
 */
public class ParcaEkmekKirintisi extends View {

    public interface Dinleyici {
        /** The user chose level [i] (0 = the root). */
        void secildi(ParcaEkmekKirintisi k, int i);
    }

    private static final class Parca {
        final String ad;
        final RectF kutu = new RectF();
        final LoxySpringValue giris;

        Parca(String ad, LoxySpringValue giris) {
            this.ad = ad;
            this.giris = giris;
        }
    }

    private final float d;
    private final int mSlop;
    private final TextPaint mYazi;
    private final TextPaint mKalin;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<Parca> mParcalar = new ArrayList<>();
    private final LoxySpringValue mKaydirma;
    private final LoxySpringValue mBasma;
    private final ParcaSembol mOk = ParcaSembol.of(ParcaSembol.SAG, ParcaSembol.Agirlik.YARI_KALIN);
    private ParcaSembol mKokSembol;
    private float mIcerikEni;
    private int mBasilan = -1;
    private float mDownX;
    private float mKay0;
    private boolean mSurukle;
    private VelocityTracker mHiz;
    private int[] mRenk = ParcaVurgu.cift(getContext());
    private Boolean mKoyu;
    private Dinleyici mDinleyici;

    public ParcaEkmekKirintisi(Context c) {
        this(c, null);
    }

    public ParcaEkmekKirintisi(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        mSlop = ViewConfiguration.get(c).getScaledTouchSlop();
        mYazi = ParcaYazi.boya(ParcaYazi.Stil.ALT_BASLIK, d);
        mKalin = ParcaYazi.boya(ParcaYazi.Stil.ALT_BASLIK_KALIN, d);
        mKaydirma = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SMOOTH), (v, h, s) -> invalidate());
        mBasma = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.BASMA), (v, h, s) -> invalidate());
        mOk.setCallback(this);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    // ------------------------------------------------------------------ API (chainable)

    /** Sets the whole path (no motion). */
    public ParcaEkmekKirintisi yol(List<String> adlar) {
        mParcalar.clear();
        for (String a : adlar) mParcalar.add(yeniParca(a, true));
        duzenle();
        mKaydirma.snapTo(enFazlaKaydirma());
        return this;
    }

    /** One level deeper: [ad] slides in and the row scrolls to it. */
    public ParcaEkmekKirintisi in(String ad) {
        Parca p = yeniParca(ad, false);
        mParcalar.add(p);
        duzenle();
        p.giris.animateTo(1f);
        mKaydirma.animateTo(enFazlaKaydirma());
        return this;
    }

    /** Back up to level [i] (the pieces after it go). */
    public ParcaEkmekKirintisi cik(int i) {
        while (mParcalar.size() > i + 1) mParcalar.remove(mParcalar.size() - 1);
        duzenle();
        mKaydirma.animateTo(Math.min(mKaydirma.value(), enFazlaKaydirma()));
        return this;
    }

    public int derinlik() {
        return mParcalar.size();
    }

    /** A symbol before the root's name (a {@link ParcaSembol} id; -1 none). */
    public ParcaEkmekKirintisi kokSembol(int id) {
        mKokSembol = id >= 0 ? ParcaSembol.of(id, ParcaSembol.Agirlik.ORTA) : null;
        if (mKokSembol != null) mKokSembol.setCallback(this);
        duzenle();
        return this;
    }

    public ParcaEkmekKirintisi dinleyici(Dinleyici l) {
        mDinleyici = l;
        return this;
    }

    public ParcaEkmekKirintisi renk(int[] cift) {
        mRenk = cift;
        invalidate();
        return this;
    }

    public ParcaEkmekKirintisi koyu(Boolean k) {
        mKoyu = k;
        invalidate();
        return this;
    }

    private Parca yeniParca(String ad, boolean hazir) {
        LoxySpringValue g = new LoxySpringValue(hazir ? 1f : 0f, ParcaYay.uygun(getContext(), ParcaYay.APPLE_SNAPPY),
                (v, h, s) -> invalidate());
        return new Parca(ad, g);
    }

    private boolean koyu() {
        if (mKoyu != null) return mKoyu;
        int m = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return m == Configuration.UI_MODE_NIGHT_YES;
    }

    // ------------------------------------------------------------------ layout

    private float okEni() {
        return 18 * d;
    }

    /** Lays the pieces out from the start (scrolling shifts them at draw). */
    private void duzenle() {
        float x = getPaddingLeft();
        float h = 34 * d;
        float y = getPaddingTop();
        float maks = 180 * d;
        for (int i = 0; i < mParcalar.size(); i++) {
            Parca p = mParcalar.get(i);
            TextPaint tp = i == mParcalar.size() - 1 ? mKalin : mYazi;
            float w = Math.min(maks, tp.measureText(p.ad)) + 20 * d;
            if (i == 0 && mKokSembol != null) w += 22 * d;
            p.kutu.set(x, y, x + w, y + h);
            x += w + (i < mParcalar.size() - 1 ? okEni() : 0f);
        }
        mIcerikEni = x + getPaddingRight();
        StringBuilder b = new StringBuilder();
        for (Parca p : mParcalar) {
            if (b.length() > 0) b.append(", ");
            b.append(p.ad);
        }
        setContentDescription("Konum: " + b);
        invalidate();
    }

    private float enFazlaKaydirma() {
        return Math.max(0f, mIcerikEni - getWidth());
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int h = Math.round(34 * d) + getPaddingTop() + getPaddingBottom();
        setMeasuredDimension(MeasureSpec.getSize(wSpec), resolveSize(h, hSpec));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        duzenle();
        mKaydirma.snapTo(enFazlaKaydirma());
    }

    @Override
    protected boolean verifyDrawable(android.graphics.drawable.Drawable who) {
        return who == mOk || who == mKokSembol || super.verifyDrawable(who);
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void onDraw(Canvas c) {
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        int vurgu = LoxyColors.pick(mRenk, koyu);
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        c.save();
        if (rtl) {
            c.scale(-1f, 1f, getWidth() / 2f, 0f);
        }
        c.translate(-mKaydirma.value(), 0f);
        int n = mParcalar.size();
        for (int i = 0; i < n; i++) {
            Parca p = mParcalar.get(i);
            float g = Math.max(0f, Math.min(1f, p.giris.value()));
            if (g <= 0.01f) continue;
            boolean son = i == n - 1;
            c.save();
            // arriving: from 24 dp further along, fading in
            c.translate((1f - g) * 24 * d, 0f);
            if (i == mBasilan) {
                mBoya.setColor(koyu ? 0x1FFFFFFF : 0x14000000);
                mBoya.setAlpha(Math.round(((koyu ? 0x1F : 0x14)) * mBasma.value()));
                LoxySquircle.draw(c, p.kutu, p.kutu.height() / 2f, mBoya);
            }
            float x = p.kutu.left + 10 * d;
            float cy = p.kutu.centerY();
            int renk = son ? ramp.labelPrimary : vurgu;
            int alfa = Math.round(255 * g);
            if (i == 0 && mKokSembol != null) {
                int s = Math.round(18 * d);
                mKokSembol.setTint(renk);
                mKokSembol.setAlpha(alfa);
                if (rtl) {
                    c.save();
                    c.scale(-1f, 1f, x + s / 2f, cy);
                }
                mKokSembol.setBounds(Math.round(x), Math.round(cy - s / 2f), Math.round(x) + s, Math.round(cy + s / 2f));
                mKokSembol.draw(c);
                if (rtl) c.restore();
                x += s + 4 * d;
            }
            TextPaint tp = son ? mKalin : mYazi;
            tp.setColor(renk);
            tp.setAlpha(alfa);
            String yazi = TextUtils.ellipsize(p.ad, tp, 180 * d, TextUtils.TruncateAt.MIDDLE).toString();
            if (rtl) {
                c.save();
                float tw = tp.measureText(yazi);
                c.scale(-1f, 1f, x + tw / 2f, cy);
            }
            c.drawText(yazi, x, ParcaYazi.ortaTaban(tp, cy), tp);
            if (rtl) c.restore();
            tp.setAlpha(255);
            if (!son) {
                int s = Math.round(11 * d);
                float ox = p.kutu.right + (okEni() - s) / 2f;
                mOk.setTint(ramp.labelTertiary);
                mOk.setAlpha(alfa);
                mOk.setBounds(Math.round(ox), Math.round(cy - s / 2f), Math.round(ox) + s, Math.round(cy + s / 2f));
                mOk.draw(c);
            }
            c.restore();
        }
        c.restore();
    }

    // ------------------------------------------------------------------ touch

    private int parcaBul(float x, float y) {
        if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) x = getWidth() - x;
        float ix = x + mKaydirma.value();
        for (int i = 0; i < mParcalar.size(); i++) {
            RectF k = mParcalar.get(i).kutu;
            if (ix >= k.left - 4 * d && ix <= k.right + 4 * d) return i;
        }
        return -1;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (mHiz == null) mHiz = VelocityTracker.obtain();
        mHiz.addMovement(e);
        float yon = getLayoutDirection() == LAYOUT_DIRECTION_RTL ? -1f : 1f;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDownX = e.getX();
                mKay0 = mKaydirma.value();
                mKaydirma.stop();
                mSurukle = false;
                mBasilan = parcaBul(e.getX(), e.getY());
                if (mBasilan >= 0 && mBasilan < mParcalar.size() - 1) mBasma.animateTo(1f);
                else mBasilan = -1;
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dx = e.getX() - mDownX;
                if (!mSurukle && Math.abs(dx) > mSlop) {
                    mSurukle = true;
                    mBasma.animateTo(0f);
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (mSurukle) {
                    float k = mKay0 - yon * dx;
                    float maks = enFazlaKaydirma();
                    if (k < 0) k = -40 * d * (1f - 1f / (-k / (120 * d) + 1f));
                    else if (k > maks) k = maks + 40 * d * (1f - 1f / ((k - maks) / (120 * d) + 1f));
                    mKaydirma.snapTo(k);
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                mBasma.animateTo(0f);
                if (!mSurukle) {
                    int i = parcaBul(e.getX(), e.getY());
                    if (i >= 0 && i == mBasilan) {
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        cik(i);
                        if (mDinleyici != null) mDinleyici.secildi(this, i);
                    }
                } else {
                    mHiz.computeCurrentVelocity(1000);
                    float v = -yon * mHiz.getXVelocity();
                    float hedef = mKaydirma.value() + v * 0.25f;
                    mKaydirma.kick(v);
                    mKaydirma.animateTo(Math.max(0f, Math.min(enFazlaKaydirma(), hedef)));
                }
                mHiz.recycle();
                mHiz = null;
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                mBasma.animateTo(0f);
                mKaydirma.animateTo(Math.max(0f, Math.min(enFazlaKaydirma(), mKaydirma.value())));
                if (mHiz != null) {
                    mHiz.recycle();
                    mHiz = null;
                }
                return true;
            default:
                return true;
        }
    }
}
