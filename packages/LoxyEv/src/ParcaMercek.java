/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import com.loxy.common.LoxyLiquidGlass;

import java.lang.ref.WeakReference;

/**
 * THE glass as a lens over a part's own content — part of the one glass, not another glass (user, 8 Dec: "tek cam
 * olacak"). A switch knob or a slider thumb turns into this lens while it is held (the reference: "the knob
 * transforms into Liquid Glass during interaction"): it bends the part's track under it.
 *
 * <p>What the lens bends is made here, in one place: first what is really behind the part (its zemin — the
 * wallpaper, the page — mapped to where the part is), then the part's own content on top. The old knob lenses
 * filled the background with a flat cell colour, which showed as a black disc on any picture ("siyah oluyor").
 * Without a zemin (a switch in a flat settings row) the theme's cell colour is the right background.
 *
 * <pre>
 *   mMercek.ciz(canvas, knobRect, radius, trackRect, c -> drawTrack(c), held);
 * </pre>
 */
public final class ParcaMercek {

    /** Draws the part's own content under the lens, in the part's coordinates. */
    public interface Icerik {
        void ciz(Canvas c);
    }

    private final WeakReference<View> mGorunum;
    private final float mDensity;
    private final ParcaCamMotoru mMotor;
    private final Matrix mMatris = new Matrix();
    private final Paint mResimBoya = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final int[] mKonum = new int[2];
    private final int[] mKokKonum = new int[2];
    private final float[] mKokF = new float[2];
    private Bitmap mResim;
    private Canvas mTuval;

    public ParcaMercek(View v) {
        mGorunum = new WeakReference<>(v);
        mDensity = v.getResources().getDisplayMetrics().density;
        mMotor = new ParcaCamMotoru(mDensity);
    }

    private boolean mYaziIcin;

    /** The lens sits over text (a picker band): uses {@link ParcaCam#yaziMercegi}. */
    public ParcaMercek yaziIcin(boolean y) {
        mYaziIcin = y;
        return this;
    }

    /**
     * The lens at [r] (corner [yaricap]) over the content [icerik] that covers [alan]; [basili] 0..1 bends a little
     * more and swells the light.
     */
    public void ciz(Canvas c, RectF r, float yaricap, RectF alan, Icerik icerik, float basili) {
        View v = mGorunum.get();
        if (v == null) return;
        boolean koyu = (v.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        float pay = 16f * mDensity;
        float ox = Math.min(r.left, alan.left) - pay;
        float oy = Math.min(r.top, alan.top) - pay;
        int bw = Math.max(1, Math.round(Math.max(r.right, alan.right) + pay - ox));
        int bh = Math.max(1, Math.round(Math.max(r.bottom, alan.bottom) + pay - oy));
        if (mResim == null || mResim.getWidth() != bw || mResim.getHeight() != bh) {
            mResim = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            mTuval = new Canvas(mResim);
        }
        arka(v, koyu, ox, oy);
        mTuval.save();
        mTuval.translate(-ox, -oy);
        icerik.ciz(mTuval);
        mTuval.restore();
        mMotor.setArkaHer(mResim);
        mMotor.setCerceve(bw, bh, ox, oy);
        float yari = Math.min(r.width(), r.height()) / 2f / mDensity;
        LoxyLiquidGlass.Params p = mYaziIcin ? ParcaCam.yaziMercegi(koyu, yari) : ParcaCam.mercek(koyu, yari);
        mMotor.ciz(c, r, yaricap, ParcaCamMotoru.SEKIL_KAPSUL, p, Math.max(0f, Math.min(1f, basili)));
    }

    /**
     * THE glass itself (the full material, not the knob lens) as a piece moving inside a part — the travelling
     * selection of a segment or a tab bar (notes 10/12/14/31/36: "çevresini saran cam bizim tam cam olmalı",
     * "seçiliyken çıkan sıvı cam olsun"). It bends what is really behind the part.
     */
    public void cizCam(Canvas c, RectF r, float yaricap, float basili) {
        View v = mGorunum.get();
        if (v == null || r.isEmpty()) return;
        boolean koyu = (v.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        float pay = 24f * mDensity;
        float ox = r.left - pay;
        float oy = r.top - pay;
        int bw = Math.max(1, Math.round(r.width() + 2 * pay));
        int bh = Math.max(1, Math.round(r.height() + 2 * pay));
        if (mResim == null || mResim.getWidth() != bw || mResim.getHeight() != bh) {
            mResim = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            mTuval = new Canvas(mResim);
        }
        arka(v, koyu, ox, oy);
        mMotor.setArkaHer(mResim);
        mMotor.setCerceve(bw, bh, ox, oy);
        LoxyLiquidGlass.Params p = ParcaCam.varsayilan(koyu);
        ParcaCam.sigdir(p, Math.min(r.width(), r.height()) / 2f / mDensity);
        p.shadow = 0;
        mMotor.ciz(c, r, yaricap, ParcaCamMotoru.SEKIL_KAPSUL, p, Math.max(0f, Math.min(1f, basili)));
    }

    /** What is really behind the part, into the lens's picture whose top-left is ([ox], [oy]) in part coords. */
    private void arka(View v, boolean koyu, float ox, float oy) {
        ParcaZemin z = ParcaCam.camli(v) || ParcaZemin.bul(v) != null ? ParcaZemin.bul(v) : null;
        mTuval.drawColor(koyu ? 0xFF1C1C1E : 0xFFFFFFFF);
        if (z == null || !z.hazir()) return;
        android.graphics.Bitmap b = z.keskin();
        View kok = z.kok();
        ParcaZemin.kokKonumu(v, kok, mKokF);
        int fw;
        int fh;
        float fl = mKokF[0];
        float ft = mKokF[1];
        if (kok != null) {
            fw = kok.getWidth();
            fh = kok.getHeight();
        } else {
            fw = v.getResources().getDisplayMetrics().widthPixels;
            fh = v.getResources().getDisplayMetrics().heightPixels;
        }
        if (fw <= 0 || fh <= 0) return;
        float s = Math.max(fw / (float) b.getWidth(), fh / (float) b.getHeight());
        mMatris.setScale(s, s);
        mMatris.postTranslate(fl - (b.getWidth() * s - fw) / 2f - ox, ft - (b.getHeight() * s - fh) / 2f - oy);
        mTuval.drawBitmap(b, mMatris, mResimBoya);
    }
}
