/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.view.View;

import com.loxy.common.LoxyLiquidGlass;

import java.util.concurrent.CopyOnWriteArrayList;

/**
 * What a part's glass sees behind it (item 165): a picture that covers a reference frame (the window, the screen or
 * a container view), plus its blurred copy. A part maps the picture into its own coordinates with {@link #esle}, so
 * the bent backdrop lines up with what is really behind the part.
 *
 * <p>Sources:
 * <ul>
 *   <li>a picture the host already has (the wallpaper — SystemUI, Launcher — or a photo behind a media control):
 *       {@link #resim};</li>
 *   <li>a snapshot of the content view under a floating part (a bar over a list, a sheet over a page):
 *       {@link #goruntu}, refreshed with {@link #yenile} when the content scrolls.</li>
 * </ul>
 * One zemin can serve many parts; parts listen for changes and redraw.
 */
public final class ParcaZemin {

    /** Notified when the picture changes (new wallpaper, refreshed snapshot). */
    public interface Dinleyici {
        void zeminDegisti(ParcaZemin z);
    }

    /**
     * A container that provides the zemin for every glass part inside it (a screen, a bar's host, a panel): a part
     * with {@code setLiquidGlass(true)} and no zemin of its own finds the nearest ancestor implementing this.
     */
    public interface Saglayici {
        ParcaZemin parcaZemini();
    }

    /** The zemin for [v]: the nearest {@link Saglayici} ancestor's, else the system default (may be null). */
    public static ParcaZemin bul(View v) {
        // the view itself first: a surface that both provides the backdrop and draws glass on it (a home screen's
        // dock, a preview frame) must see its own picture, not fall through to the grey fallback
        if (v instanceof Saglayici) {
            ParcaZemin kendi = ((Saglayici) v).parcaZemini();
            if (kendi != null) return kendi;
        }
        android.view.ViewParent p = v == null ? null : v.getParent();
        while (p != null) {
            if (p instanceof Saglayici) {
                ParcaZemin z = ((Saglayici) p).parcaZemini();
                if (z != null) return z;
            }
            p = p.getParent();
        }
        return sVarsayilan;
    }

    private static volatile ParcaZemin sVarsayilan;

    private Bitmap mKeskin;
    private Bitmap mBuzlu;
    private View mKaynak;
    private View mKok;
    private float mOlcek = 0.5f;
    private final CopyOnWriteArrayList<Dinleyici> mDinleyiciler = new CopyOnWriteArrayList<>();

    private ParcaZemin() {
    }

    /** A zemin from a picture that covers [kok] (or the whole screen if [kok] is null). */
    public static ParcaZemin resim(Bitmap resim, View kok) {
        ParcaZemin z = new ParcaZemin();
        z.mKok = kok;
        z.setResim(resim);
        return z;
    }

    /**
     * A zemin that is a snapshot of [kaynak] (the content under the parts), drawn at [olcek] of its size (0.5 is
     * plenty for the lens: the rim magnifies a little and the middle is undisplaced anyway).
     */
    public static ParcaZemin goruntu(View kaynak, float olcek) {
        ParcaZemin z = new ParcaZemin();
        z.mKaynak = kaynak;
        z.mKok = kaynak;
        z.mOlcek = Math.max(0.2f, Math.min(1f, olcek));
        z.yenile();
        return z;
    }

    /** The system-wide zemin (set once by the host, e.g. the wallpaper in SystemUI). */
    public static ParcaZemin varsayilan() {
        return sVarsayilan;
    }

    public static void setVarsayilan(ParcaZemin z) {
        sVarsayilan = z;
    }

    /** A picture with its frosted copy made beforehand (a backdrop redrawn every frame must not re-blur). */
    public void setResim(Bitmap resim, Bitmap buzlu) {
        if (resim == null) return;
        mKeskin = resim;
        mBuzlu = buzlu != null ? buzlu : LoxyLiquidGlass.makeFrosted(resim, 22f);
        for (Dinleyici d : mDinleyiciler) d.zeminDegisti(this);
    }

    public void setResim(Bitmap resim) {
        if (resim == null) return;
        mKeskin = resim;
        mBuzlu = LoxyLiquidGlass.makeFrosted(resim, 22f);
        for (Dinleyici d : mDinleyiciler) d.zeminDegisti(this);
    }

    /** Re-takes the snapshot of the source view (call after it scrolled or changed). */
    public void yenile() {
        View v = mKaynak;
        if (v == null || v.getWidth() <= 0 || v.getHeight() <= 0) return;
        int w = Math.max(1, Math.round(v.getWidth() * mOlcek));
        int h = Math.max(1, Math.round(v.getHeight() * mOlcek));
        Bitmap b = mKeskin != null && mKeskin.getWidth() == w && mKeskin.getHeight() == h && mKeskin.isMutable()
                ? mKeskin : Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        b.eraseColor(0);
        Canvas c = new Canvas(b);
        c.scale(mOlcek, mOlcek);
        v.draw(c);
        setResim(b);
    }

    /**
     * Where [kok]'s top-left sits in [parca]'s coordinates, in px ([kok] null = the screen). On a window it is the
     * real on-screen position (parents' scale included); off a window (GPU self-test renders, a view being built)
     * Android reports every view at 0,0, so the offset is summed up the parent chain instead (positions,
     * translations, scrolls) — otherwise every glass would show the picture from the top-left corner.
     */
    public static void kokKonumu(View parca, View kok, float[] out) {
        if (parca.isAttachedToWindow() && (kok == null || kok.isAttachedToWindow())) {
            int[] a = new int[2];
            int[] b = new int[2];
            parca.getLocationOnScreen(a);
            if (kok != null) kok.getLocationOnScreen(b);
            out[0] = b[0] - a[0];
            out[1] = b[1] - a[1];
            return;
        }
        float x = 0f;
        float y = 0f;
        View v = parca;
        while (v != null && v != kok) {
            x += v.getLeft() + v.getTranslationX();
            y += v.getTop() + v.getTranslationY();
            android.view.ViewParent p = v.getParent();
            if (!(p instanceof View)) break;
            View pv = (View) p;
            x -= pv.getScrollX();
            y -= pv.getScrollY();
            v = pv;
        }
        out[0] = -x;
        out[1] = -y;
    }

    public Bitmap keskin() {
        return mKeskin;
    }

    /** The reference frame the picture covers (null = the screen). */
    public View kok() {
        return mKok;
    }

    public Bitmap buzlu() {
        return mBuzlu;
    }

    public boolean hazir() {
        return mKeskin != null;
    }

    public void ekle(Dinleyici d) {
        if (d != null && !mDinleyiciler.contains(d)) mDinleyiciler.add(d);
    }

    public void cikar(Dinleyici d) {
        mDinleyiciler.remove(d);
    }

    private final int[] mA = new int[2];
    private final int[] mB = new int[2];
    private final float[] mF = new float[2];

    /**
     * Gives [glass] this backdrop mapped into the coordinates of [parca] (the view that will draw the glass): the
     * picture covers the reference frame ([kok] if set, else the screen), translated by where [parca] sits in it.
     */
    public void esle(LoxyLiquidGlass glass, View parca) {
        if (mKeskin == null || glass == null || parca == null) return;
        glass.setBackdrop(mKeskin, mBuzlu);
        int fw;
        int fh;
        kokKonumu(parca, mKok, mF);
        if (mKok != null) {
            fw = mKok.getWidth();
            fh = mKok.getHeight();
        } else {
            fw = parca.getResources().getDisplayMetrics().widthPixels;
            fh = parca.getResources().getDisplayMetrics().heightPixels;
        }
        if (fw <= 0 || fh <= 0) {
            fw = Math.max(1, parca.getWidth());
            fh = Math.max(1, parca.getHeight());
        }
        glass.setFrame(fw, fh, Math.round(mF[0]), Math.round(mF[1]));
    }

    /** Mean luminance of the backdrop under [r] (in [parca]'s coordinates), for adaptive tints. */
    public float parlaklik(View parca, RectF r) {
        if (mKeskin == null || parca == null) return 0.5f;
        kokKonumu(parca, mKok, mF);
        int fw;
        int fh;
        if (mKok != null) {
            fw = mKok.getWidth();
            fh = mKok.getHeight();
        } else {
            fw = parca.getResources().getDisplayMetrics().widthPixels;
            fh = parca.getResources().getDisplayMetrics().heightPixels;
        }
        return ParcaCam.parlaklik(mKeskin, fw, fh, Math.round(mF[0]), Math.round(mF[1]), r);
    }
}
