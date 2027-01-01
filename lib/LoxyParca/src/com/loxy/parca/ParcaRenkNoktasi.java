/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;

import com.loxy.common.LoxyColors;

/**
 * A colour as a round dot, wherever one is shown: beside a row's name and in {@link ParcaRenkPaneli}. "A" stands for the
 * colour the phone picks itself; behind one that is not opaque there is a checkerboard.
 */
public final class ParcaRenkNoktasi extends Drawable {
    private final float d;
    private final int mCap;
    private final boolean mKoyu;
    private final Fircalar mFircalar;
    private final int mRenk;
    private final boolean mOtomatik;

    /** [renk] in a dot of [cap] dp; [otomatik] = the phone picks it. */
    public ParcaRenkNoktasi(Context c, float cap, int renk, boolean otomatik) {
        d = c.getResources().getDisplayMetrics().density;
        mCap = Math.round(cap * d);
        mKoyu = (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        mRenk = renk;
        mOtomatik = otomatik;
        mFircalar = new Fircalar(d);
    }

    /** What the dot is drawn with; one set for every view that draws dots. */
    static final class Fircalar {
        final Paint boya = new Paint(Paint.ANTI_ALIAS_FLAG);
        final TextPaint yazi;
        final Path kes = new Path();
        final RectF kutu = new RectF();

        Fircalar(float d) {
            yazi = ParcaYazi.boya(ParcaYazi.Stil.GOVDE_KALIN, d);
            yazi.setTextAlign(Paint.Align.CENTER);
        }
    }

    static void ciz(Canvas c, Fircalar f, float x, float y, float r, int renk, boolean otomatik, boolean koyu, float d) {
        if (r <= 0f) return;
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        if (!otomatik && Color.alpha(renk) < 255) {
            f.kutu.set(x - r, y - r, x + r, y + r);
            f.kes.rewind();
            f.kes.addCircle(x, y, r, Path.Direction.CW);
            c.save();
            c.clipPath(f.kes);
            damali(c, f.kutu, f.boya, r / 3f);
            c.restore();
        }
        f.boya.setColor(otomatik ? ramp.raised : renk);
        c.drawCircle(x, y, r, f.boya);
        ParcaKenar.daire(c, x, y, r, f.boya.getColor() | 0xFF000000, koyu, d);
        if (!otomatik) return;
        f.yazi.setTextSize(r * 0.95f);
        f.yazi.setColor(ramp.labelPrimary);
        c.drawText("A", x, ParcaYazi.ortaTaban(f.yazi, y), f.yazi);
    }

    /** The checkerboard that shows through a colour that is not opaque. */
    private static void damali(Canvas c, RectF r, Paint p, float adim) {
        p.setColor(0xFFFFFFFF);
        c.drawRect(r, p);
        p.setColor(0xFFC4C4C8);
        for (int s = 0; r.top + s * adim < r.bottom; s++) {
            float y = r.top + s * adim;
            for (float x = r.left + (s % 2) * adim; x < r.right; x += 2 * adim) c.drawRect(x, y, x + adim, y + adim, p);
        }
    }

    @Override
    public void draw(Canvas c) {
        RectF k = new RectF(getBounds());
        ciz(c, mFircalar, k.centerX(), k.centerY(), Math.min(k.width(), k.height()) / 2f, mRenk, mOtomatik, mKoyu, d);
    }

    @Override
    public int getIntrinsicWidth() {
        return mCap;
    }

    @Override
    public int getIntrinsicHeight() {
        return mCap;
    }

    @Override
    public void setAlpha(int alpha) {
        // a dot is a colour: it never fades by itself
    }

    @Override
    public void setColorFilter(ColorFilter f) {
        // nor is it tinted
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
