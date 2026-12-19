/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewOutlineProvider;

import com.loxy.common.LoxyLiquidGlass;
import com.loxy.common.LoxySpringValue;

import java.lang.ref.WeakReference;

/**
 * THE glass. One object, written once, put behind any view with one line (user, 8 Dec: "sıvı cam materyalini
 * tasarlayacaksın, kaydedeceksin, sonra kodlarda direkt bir satır eklediğinde otomatik gelecek. ASLA HER MATERYALİN
 * KODUNA CAM YAZMA, TEK CAM OLACAK").
 *
 * <pre>
 *   ParcaCam.uygula(view);            // any view
 *   parca.setLiquidGlass(true);       // any Loxy part (CamliParca) — the same line inside
 * </pre>
 *
 * <p>It becomes the view's background, so it is drawn behind whatever the view draws. Its shape is the view's
 * outline ({@link View#getOutlineProvider()}): a part says what its shape is (a capsule, a circle, a card), never
 * how glass looks. Everything about the glass happens here and in {@link ParcaCamMotoru}:
 * <ul>
 *   <li>the material — the selected preset of {@link ParcaCam.Hazir} (default B, iOS clear glass; every variation
 *       selectable in Loxy UI), the same on every view;</li>
 *   <li>what is behind: the view's own zemin, else the nearest {@link ParcaZemin.Saglayici} ancestor, else the
 *       system default — mapped to where the view is on screen at every frame;</li>
 *   <li>press (the view's pressed state bends the lens a little more, on a spring) and the touch light at the
 *       finger (the view's touch hotspot);</li>
 *   <li>the shadow fitted to the room around the shape; the shape never cut by the view's edge; super-ellipse
 *       corners for cards; smooth (filtered) sampling;</li>
 *   <li>an opaque stand-in when glass cannot be drawn (no backdrop, reduce transparency, no runtime shaders).</li>
 * </ul>
 */
public final class ParcaCamKatmani extends Drawable implements ParcaZemin.Dinleyici {

    private static volatile boolean sSeffaflikAzalt;

    private final WeakReference<View> mGorunum;
    private final float mDensity;
    private final ParcaCamMotoru mMotor;
    private final LoxySpringValue mBasili;
    private final Outline mOutline = new Outline();
    private final Rect mOrect = new Rect();
    private final RectF mSekil = new RectF();
    private final int[] mKonum = new int[2];
    private final int[] mKokKonum = new int[2];
    private final float[] mKokF = new float[2];
    /** This view's coordinates → its stage's (for the real glass). */
    private final android.graphics.Matrix mSahneM = new android.graphics.Matrix();
    /** A preset of THE glass for this one part (null = the system's); only the glass lab shows several at once. */
    private ParcaCam.Hazir mHazir;
    private ParcaZemin mZemin;
    private ParcaZemin mBagli;
    private float mDokunX;
    private float mDokunY;
    private int mAlfa = 255;
    /**
     * A state colour carried INSIDE the glass (10 Dec, note 79: the prominent buttons were painted 88 % opaque
     * over the glass and read as flat blue). 0 = none; otherwise ARGB, alpha = how much of the colour covers the
     * backdrop. The engine mixes it in linear light, so the rim, the bend and the backdrop still show through.
     */
    private int mTon;
    private boolean mBasiliDurum;

    ParcaCamKatmani(View v) {
        mGorunum = new WeakReference<>(v);
        mDensity = v.getResources().getDisplayMetrics().density;
        mMotor = new ParcaCamMotoru(mDensity);
        mBasili = new LoxySpringValue(0f, ParcaYay.uygun(v.getContext(), ParcaYay.SISME), (val, vel, s) -> {
            invalidateSelf();
            View g = mGorunum.get();
            if (g != null) g.invalidate();
        });
    }

    /** "Reduce transparency" (Loxy UI): every glass draws its opaque stand-in. */
    public static void setSeffaflikAzalt(boolean azalt) {
        sSeffaflikAzalt = azalt;
    }

    /** What is behind this glass; null = the nearest provider's or the system default. */
    public void setZemin(ParcaZemin z) {
        mZemin = z;
        invalidateSelf();
    }

    private ParcaZemin zemin() {
        View v = mGorunum.get();
        return mZemin != null ? mZemin : (v == null ? null : ParcaZemin.bul(v));
    }

    private boolean koyu(View v) {
        return (v.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    @Override
    public void zeminDegisti(ParcaZemin z) {
        View v = mGorunum.get();
        if (v != null) v.invalidate();
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void draw(Canvas c) {
        View v = mGorunum.get();
        if (v == null || getBounds().isEmpty()) return;
        ParcaCamMaske maske = v instanceof ParcaCamMaske.Sahibi ? ((ParcaCamMaske.Sahibi) v).camMaskesi() : null;
        if (maske != null) {
            mSekil.set(maske.sinir);
            mOutline.setRoundRect(Math.round(maske.sinir.left), Math.round(maske.sinir.top),
                    Math.round(maske.sinir.right), Math.round(maske.sinir.bottom), 0f);
        } else if (!sekil(v)) {
            return;
        }
        ParcaZemin z = zemin();
        if (z != mBagli) {
            if (mBagli != null) mBagli.cikar(this);
            mBagli = z;
            if (z != null) z.ekle(this);
        }
        boolean koyu = koyu(v);
        LoxyLiquidGlass.Params p = mHazir != null ? ParcaCam.hazir(mHazir, koyu) : ParcaCam.varsayilan(koyu);
        ParcaCam.sigdir(p, Math.min(mSekil.width(), mSekil.height()) / 2f / mDensity);
        if (mTon != 0) {
            p.tint = mTon;
            p.saturation = Math.max(p.saturation, 1.3f);
        }
        if (!v.isEnabled()) {
            p.saturation = Math.min(p.saturation, 0.6f);
            p.rimLight *= 0.4f;
        }
        float bas = Math.max(0f, Math.min(1f, mBasili.value()));
        float yaricap = mOutline.getRadius();
        boolean kart = yaricap + 0.5f < Math.min(mSekil.width(), mSekil.height()) / 2f;
        int sekil = kart ? ParcaCamMotoru.SEKIL_KART : ParcaCamMotoru.SEKIL_KAPSUL;
        int kat = mAlfa < 255 ? c.saveLayerAlpha(null, mAlfa) : -1;
        mMotor.setMaske(maske);
        if (maske != null) {
            // a free shape: THE glass, fitted by the one common rule to the stroke's thickness (no special glass)
            ParcaCam.sigdir(p, Math.max(1f, maske.yaricap / mDensity));
            sekil = ParcaCamMotoru.SEKIL_KART;
            yaricap = 0f;
        }
        ParcaCamSahnesi sahne = ParcaCamSahnesi.canliIcin(v);
        if (!sSeffaflikAzalt && sahne != null && c.isHardwareAccelerated() && sahne.matris(v, mSahneM)) {
            // the real glass: what is behind it on the stage, this frame (Anayasa Madde 72)
            mMotor.setDokunus(mDokunX, mDokunY, bas);
            mMotor.cizCanli(c, sahne.kaynak(), mSahneM, mSekil, yaricap, sekil, p, bas);
        } else if (sSeffaflikAzalt || !ParcaCamMotoru.destekli() || z == null || !z.hazir()) {
            p.tint = mTon != 0 ? (mTon | 0xF2000000) : (koyu ? 0xF22C2C2E : 0xF2F2F2F7);
            mMotor.ciz(c, mSekil, yaricap, sekil, p, bas);
        } else {
            esle(v, z);
            mMotor.setDokunus(mDokunX, mDokunY, bas);
            mMotor.ciz(c, mSekil, yaricap, sekil, p, bas);
        }
        mMotor.setMaske(null);
        if (kat >= 0) c.restoreToCount(kat);
    }

    /** The glass shape from the view's outline; the whole bounds as a capsule if the view has none. */
    private boolean sekil(View v) {
        Rect b = getBounds();
        ViewOutlineProvider op = v.getOutlineProvider();
        mOutline.setEmpty();
        boolean tamam = false;
        if (op != null && op != ViewOutlineProvider.BACKGROUND) {
            op.getOutline(v, mOutline);
            if (mOutline.getRect(mOrect)) {
                mSekil.set(mOrect);
                tamam = !mSekil.isEmpty();
            }
        }
        if (!tamam) {
            mSekil.set(b);
            mOutline.setRoundRect(b, Math.min(b.width(), b.height()) / 2f);
            tamam = !mSekil.isEmpty();
        }
        return tamam;
    }

    private void esle(View v, ParcaZemin z) {
        mMotor.setArka(z.keskin(), z.buzlu());
        View kok = z.kok();
        ParcaZemin.kokKonumu(v, kok, mKokF);
        int fw;
        int fh;
        if (kok != null) {
            fw = kok.getWidth();
            fh = kok.getHeight();
        } else {
            fw = v.getResources().getDisplayMetrics().widthPixels;
            fh = v.getResources().getDisplayMetrics().heightPixels;
        }
        if (fw <= 0 || fh <= 0) {
            fw = Math.max(1, v.getWidth());
            fh = Math.max(1, v.getHeight());
        }
        mMotor.setCerceve(fw, fh, mKokF[0], mKokF[1]);
    }

    /**
     * Shows this one part in another preset of THE glass (the glass lab compares A–D side by side). It is still the
     * same engine and the same recipe; null returns to the system's preset.
     */
    /** Sets the colour carried inside the glass (see {@link #mTon}); 0 removes it. */
    public void setTon(int ton) {
        if (mTon == ton) return;
        mTon = ton;
        invalidateSelf();
    }

    public void setHazir(ParcaCam.Hazir h) {
        mHazir = h;
        invalidateSelf();
    }

    // ------------------------------------------------------------------ press and touch light, from the view

    @Override
    public boolean isStateful() {
        return true;
    }

    @Override
    protected boolean onStateChange(int[] state) {
        boolean basili = false;
        for (int s : state) if (s == android.R.attr.state_pressed) basili = true;
        if (basili != mBasiliDurum) {
            mBasiliDurum = basili;
            mBasili.animateTo(basili ? 1f : 0f);
            return true;
        }
        return false;
    }

    @Override
    public void setHotspot(float x, float y) {
        mDokunX = x;
        mDokunY = y;
        if (mBasiliDurum) invalidateSelf();
    }

    // ------------------------------------------------------------------ drawable plumbing

    @Override
    public void setAlpha(int alpha) {
        mAlfa = alpha;
        invalidateSelf();
    }

    @Override
    public int getAlpha() {
        return mAlfa;
    }

    @Override
    public void setColorFilter(ColorFilter cf) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    @Override
    public void getOutline(Outline outline) {
        View v = mGorunum.get();
        if (v != null && sekil(v)) outline.set(mOutline);
    }

    /** Called when the glass is taken off its view. */
    void birak() {
        if (mBagli != null) mBagli.cikar(this);
        mBagli = null;
        mBasili.stop();
    }
}
