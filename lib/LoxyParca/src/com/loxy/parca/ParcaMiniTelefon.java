/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.format.DateFormat;
import android.view.View;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySquircle;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * This phone, small: its own wallpaper, the time and its own apps in the system's icon look, in the shape of its own
 * screen. Shown whole, or cut below when there is less room (a board tile). It draws only what it is given: without a
 * wallpaper the screen stays the theme's ground, without icons there are none.
 */
public class ParcaMiniTelefon extends View {
    private static final int SUTUN = 4;

    private final float d;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final TextPaint mSaat;
    private final RectF mGovde = new RectF();
    private final RectF mEkran = new RectF();
    private final Matrix mM = new Matrix();
    private final List<ParcaUygulamaSimgesi> mSimgeler = new ArrayList<>();
    private Bitmap mDuvar;
    private BitmapShader mDuvarBoya;
    private boolean mKoyu;
    private float mEn = 92f;
    private Boolean mSaat24;
    private boolean mSaatli = true;

    public ParcaMiniTelefon(Context c) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        mSaat = ParcaYazi.boya(ParcaYazi.Stil.BASLIK2, d);
        mSaat.setTextAlign(Paint.Align.CENTER);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** The wallpaper as it lies on the screen (centre-cropped to it). */
    public ParcaMiniTelefon duvar(Bitmap b) {
        mDuvar = b;
        mDuvarBoya = b == null ? null : new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        invalidate();
        return this;
    }

    /** Apps shown in rows of four, each in the system's icon look. */
    public ParcaMiniTelefon uygulamalar(List<Drawable> l) {
        mSimgeler.clear();
        for (Drawable i : l) mSimgeler.add(new ParcaUygulamaSimgesi(i).setKoyu(mKoyu));
        invalidate();
        return this;
    }

    public ParcaMiniTelefon koyu(boolean k) {
        mKoyu = k;
        for (ParcaUygulamaSimgesi s : mSimgeler) s.setKoyu(k);
        invalidate();
        return this;
    }

    /** False: the home screen, which has no big clock; its apps start higher. */
    /** The clock's form; without this the phone's own setting. */
    public ParcaMiniTelefon saat24(Boolean s) {
        mSaat24 = s;
        invalidate();
        return this;
    }

    public ParcaMiniTelefon saat(boolean s) {
        mSaatli = s;
        invalidate();
        return this;
    }

    /** The phone's width, dp. */
    public ParcaMiniTelefon en(float dp) {
        mEn = dp;
        requestLayout();
        return this;
    }

    /** Where the screen lies in this view, once it has a size; for what stands on it. */
    public void ekran(RectF r) {
        float w = Math.min(getWidth(), mEn * d);
        float pay = Math.max(1f, w * 0.026f);
        r.set((getWidth() - w) / 2f, 0, (getWidth() + w) / 2f, w * oran());
        r.inset(pay, pay);
    }

    private float oran() {
        android.util.DisplayMetrics m = getResources().getDisplayMetrics();
        int a = Math.min(m.widthPixels, m.heightPixels);
        int b = Math.max(m.widthPixels, m.heightPixels);
        return Math.max(1.6f, Math.min(2.4f, b / (float) Math.max(1, a)));
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = resolveSize(Math.round(mEn * d), wSpec);
        setMeasuredDimension(w, resolveSize(Math.round(mEn * d * oran()), hSpec));
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = Math.min(getWidth(), mEn * d);
        float x = (getWidth() - w) / 2f;
        float h = w * oran();
        float r = w * 0.155f;
        float pay = Math.max(1f, w * 0.026f);
        mGovde.set(x, 0, x + w, h);
        mBoya.setShader(null);
        mBoya.setAlpha(255);
        mBoya.setColor(0xFF0A0A0C);
        LoxySquircle.draw(c, mGovde, r, mBoya);
        ParcaKenar.cizgi(c, mGovde, r, 0xFF0A0A0C, mKoyu, d);
        mEkran.set(mGovde);
        mEkran.inset(pay, pay);
        if (mDuvarBoya != null) {
            float s = Math.max(mEkran.width() / mDuvar.getWidth(), mEkran.height() / mDuvar.getHeight());
            mM.setScale(s, s);
            mM.postTranslate(mEkran.centerX() - mDuvar.getWidth() * s / 2f,
                    mEkran.centerY() - mDuvar.getHeight() * s / 2f);
            mDuvarBoya.setLocalMatrix(mM);
            mBoya.setColor(0xFFFFFFFF);
            mBoya.setShader(mDuvarBoya);
        } else {
            mBoya.setColor(mKoyu ? LoxyColors.CELL_DARK : 0xFFE9E9EE);
        }
        LoxySquircle.draw(c, mEkran, r - pay, mBoya);
        if (mDuvarBoya != null && mSaatli) {
            // the soft shade the lock screen puts under its clock, so white digits read on a light picture
            mBoya.setShader(new LinearGradient(0, mEkran.top, 0, mEkran.top + h * 0.34f, 0x4D000000, 0,
                    Shader.TileMode.CLAMP));
            LoxySquircle.draw(c, mEkran, r - pay, mBoya);
        }
        mBoya.setShader(null);
        mSaat.setTextSize(w * 0.25f);
        mSaat.setColor(mDuvarBoya != null || mKoyu ? 0xFFFFFFFF : 0xFF000000);
        if (mSaatli) c.drawText(DateFormat.format((mSaat24 != null ? mSaat24 : DateFormat.is24HourFormat(getContext())) ? "HH:mm" : "h:mm", new Date())
                .toString(), mEkran.centerX(), mEkran.top + h * 0.155f, mSaat);
        if (mSimgeler.isEmpty()) return;
        float yan = w * 0.085f;
        float boy = (mEkran.width() - 2 * yan) / (SUTUN + (SUTUN - 1) * 0.34f);
        float y = mEkran.top + h * (mSaatli ? 0.225f : 0.1f);
        for (int i = 0; i < mSimgeler.size(); i++) {
            float sx = mEkran.left + yan + (i % SUTUN) * boy * 1.34f;
            float sy = y + (i / SUTUN) * boy * 1.42f;
            if (sy + boy > mEkran.bottom) break;
            ParcaUygulamaSimgesi s = mSimgeler.get(i);
            s.setBounds(Math.round(sx), Math.round(sy), Math.round(sx + boy), Math.round(sy + boy));
            s.draw(c);
        }
    }
}
