/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.res.Configuration;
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
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

import java.util.List;
import java.util.Locale;

/**
 * The share sheet (item 161.23), the reference's layout as Loxy's content for a sheet or a popover:
 * <ol>
 *   <li>the thing being shared: a picture (or the app's icon) with its name and a line under it, and the close ×;</li>
 *   <li>people: round avatars (photo or initials on the grey gradient) with the app that will carry the message as a
 *       small badge at the lower right;</li>
 *   <li>apps: their own icons in the system's shape with their names, a row that scrolls;</li>
 *   <li>actions: grouped rows with a symbol at the end (Kopyala, Dosyalara kaydet, …).</li>
 * </ol>
 * Every cell presses on its own spring. The part only lays things out; the host gives it real targets (what the
 * phone can share to) and does the sharing in the cells' {@link Runnable}s.
 */
public class ParcaPaylasimSayfasi extends LinearLayout {

    /** A person to share with directly. */
    public static final class Kisi {
        public final String ad;
        public final Bitmap foto;
        public final Drawable rozet;
        public final Runnable is;

        public Kisi(String ad, Bitmap foto, Drawable rozet, Runnable is) {
            this.ad = ad;
            this.foto = foto;
            this.rozet = rozet;
            this.is = is;
        }
    }

    /** An app to share to. */
    public static final class Hedef {
        public final String ad;
        public final Drawable ikon;
        public final Runnable is;

        public Hedef(String ad, Drawable ikon, Runnable is) {
            this.ad = ad;
            this.ikon = ikon;
            this.is = is;
        }
    }

    private final float d;
    private Boolean mKoyuZorla;
    private final LinearLayout mUst;
    private final OnizlemeGorunumu mOnizleme;
    private final HorizontalScrollView mKisiKay;
    private final LinearLayout mKisiler;
    private final HorizontalScrollView mUygKay;
    private final LinearLayout mUygulamalar;
    private final ParcaBolum mEylemler;
    private ParcaDugme mKapat;

    public ParcaPaylasimSayfasi(Context c) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        setOrientation(VERTICAL);
        setPadding(Math.round(16 * d), Math.round(14 * d), Math.round(16 * d), Math.round(16 * d));
        mUst = new LinearLayout(c);
        mUst.setOrientation(HORIZONTAL);
        mUst.setGravity(Gravity.CENTER_VERTICAL);
        mOnizleme = new OnizlemeGorunumu(c);
        mUst.addView(mOnizleme, new LayoutParams(0, Math.round(64 * d), 1f));
        addView(mUst, new LayoutParams(-1, -2));
        mKisiKay = yatayKaydirma(c);
        mKisiler = new LinearLayout(c);
        mKisiler.setOrientation(HORIZONTAL);
        mKisiKay.addView(mKisiler);
        LayoutParams kp = new LayoutParams(-1, -2);
        kp.topMargin = Math.round(14 * d);
        addView(mKisiKay, kp);
        mUygKay = yatayKaydirma(c);
        mUygulamalar = new LinearLayout(c);
        mUygulamalar.setOrientation(HORIZONTAL);
        mUygKay.addView(mUygulamalar);
        LayoutParams up = new LayoutParams(-1, -2);
        up.topMargin = Math.round(10 * d);
        addView(mUygKay, up);
        mEylemler = new ParcaBolum(c);
        LayoutParams ep = new LayoutParams(-1, -2);
        ep.topMargin = Math.round(12 * d);
        addView(mEylemler, ep);
        mKisiKay.setVisibility(GONE);
        mUygKay.setVisibility(GONE);
        mEylemler.setVisibility(GONE);
    }

    private HorizontalScrollView yatayKaydirma(Context c) {
        HorizontalScrollView h = new HorizontalScrollView(c);
        h.setHorizontalScrollBarEnabled(false);
        h.setClipToPadding(false);
        h.setOverScrollMode(OVER_SCROLL_NEVER);
        return h;
    }

    // ------------------------------------------------------------------ API (chainable)

    /** What is shared: a picture (or null) and an icon (when there is no picture), its name and a line. */
    public ParcaPaylasimSayfasi onizleme(Bitmap resim, Drawable ikon, String baslik, String alt) {
        mOnizleme.kur(resim, ikon, baslik, alt);
        return this;
    }

    /** The close × at the end of the preview row. */
    public ParcaPaylasimSayfasi kapat(Runnable r) {
        if (mKapat != null) mUst.removeView(mKapat);
        mKapat = ParcaDugme.kapat(getContext()).koyu(mKoyuZorla);
        mKapat.setOnClickListener(v -> {
            if (r != null) r.run();
        });
        mUst.addView(mKapat);
        return this;
    }

    public ParcaPaylasimSayfasi kisiler(List<Kisi> l) {
        mKisiler.removeAllViews();
        if (l != null) {
            for (Kisi k : l) mKisiler.addView(new Hucre(getContext(), k.ad, null, k.foto, k.rozet, k.is, true));
        }
        mKisiKay.setVisibility(mKisiler.getChildCount() > 0 ? VISIBLE : GONE);
        return this;
    }

    public ParcaPaylasimSayfasi uygulamalar(List<Hedef> l) {
        mUygulamalar.removeAllViews();
        if (l != null) {
            for (Hedef h : l) mUygulamalar.addView(new Hucre(getContext(), h.ad, h.ikon, null, null, h.is, false));
        }
        mUygKay.setVisibility(mUygulamalar.getChildCount() > 0 ? VISIBLE : GONE);
        return this;
    }

    /** An action row (symbol at the end). */
    public ParcaPaylasimSayfasi eylem(String ad, int sembol, Runnable is) {
        ParcaSatir s = mEylemler.satir(ad);
        s.aksesuarSembol(sembol);
        s.setOnClickListener(v -> {
            if (is != null) is.run();
        });
        mEylemler.setVisibility(VISIBLE);
        return this;
    }

    public ParcaPaylasimSayfasi koyu(Boolean k) {
        mKoyuZorla = k;
        mEylemler.koyu(k);
        if (mKapat != null) mKapat.koyu(k);
        mOnizleme.invalidate();
        for (int i = 0; i < mKisiler.getChildCount(); i++) mKisiler.getChildAt(i).invalidate();
        for (int i = 0; i < mUygulamalar.getChildCount(); i++) mUygulamalar.getChildAt(i).invalidate();
        return this;
    }

    private boolean koyu() {
        if (mKoyuZorla != null) return mKoyuZorla;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    // ------------------------------------------------------------------ the preview row

    private final class OnizlemeGorunumu extends View {
        private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint mB;
        private final TextPaint mA;
        private final RectF mR = new RectF();
        private final Matrix mM = new Matrix();
        private Bitmap mResim;
        private BitmapShader mShader;
        private ParcaUygulamaSimgesi mIkon;
        private String mBaslik = "";
        private String mAlt;

        OnizlemeGorunumu(Context c) {
            super(c);
            mB = ParcaYazi.boya(ParcaYazi.Stil.GOVDE_KALIN, d);
            mA = ParcaYazi.boya(ParcaYazi.Stil.DIPNOT, d);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        }

        void kur(Bitmap resim, Drawable ikon, String baslik, String alt) {
            mResim = resim;
            mShader = resim == null ? null : new BitmapShader(resim, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            mIkon = ikon == null ? null : new ParcaUygulamaSimgesi(ikon.getConstantState() != null
                    ? ikon.getConstantState().newDrawable().mutate() : ikon);
            mBaslik = baslik == null ? "" : baslik;
            mAlt = alt;
            setContentDescription(alt == null ? mBaslik : mBaslik + ", " + alt);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            LoxyColors.Ramp ramp = LoxyColors.ramp(koyu());
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            float s = getHeight();
            float x = rtl ? getWidth() - s : 0f;
            mR.set(x, 0, x + s, s);
            if (mShader != null && mResim != null) {
                float sc = Math.max(s / mResim.getWidth(), s / mResim.getHeight());
                mM.setScale(sc, sc);
                mM.postTranslate(mR.centerX() - mResim.getWidth() * sc / 2f, mR.centerY() - mResim.getHeight() * sc / 2f);
                mShader.setLocalMatrix(mM);
                mBoya.setShader(mShader);
                LoxySquircle.draw(c, mR, 14 * d, mBoya);
                mBoya.setShader(null);
            } else if (mIkon != null) {
                mIkon.setBounds(Math.round(mR.left), Math.round(mR.top), Math.round(mR.right), Math.round(mR.bottom));
                mIkon.draw(c);
            } else {
                mBoya.setColor(ramp.fill | 0xFF000000 & ramp.fill);
                LoxySquircle.draw(c, mR, 14 * d, mBoya);
            }
            float tx = rtl ? mR.left - 12 * d : mR.right + 12 * d;
            float en = getWidth() - s - 12 * d;
            mB.setTextAlign(rtl ? Paint.Align.RIGHT : Paint.Align.LEFT);
            mA.setTextAlign(rtl ? Paint.Align.RIGHT : Paint.Align.LEFT);
            mB.setColor(ramp.labelPrimary);
            mA.setColor(ramp.labelSecondary);
            float cy = s / 2f;
            String b = TextUtils.ellipsize(mBaslik, mB, en, TextUtils.TruncateAt.MIDDLE).toString();
            if (mAlt != null) {
                c.drawText(b, tx, ParcaYazi.ortaTaban(mB, cy - 9 * d), mB);
                c.drawText(TextUtils.ellipsize(mAlt, mA, en, TextUtils.TruncateAt.END).toString(), tx,
                        ParcaYazi.ortaTaban(mA, cy + 10 * d), mA);
            } else {
                c.drawText(b, tx, ParcaYazi.ortaTaban(mB, cy), mB);
            }
        }
    }

    // ------------------------------------------------------------------ a person or an app

    private final class Hucre extends View {
        private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint mYazi;
        private final RectF mR = new RectF();
        private final Matrix mM = new Matrix();
        private final String mAd;
        private final ParcaUygulamaSimgesi mIkon;
        private final Bitmap mFoto;
        private final BitmapShader mShader;
        private final ParcaUygulamaSimgesi mRozet;
        private final Runnable mIs;
        private final boolean mKisi;
        private final LoxySpringValue mBas;

        Hucre(Context c, String ad, Drawable ikon, Bitmap foto, Drawable rozet, Runnable is, boolean kisi) {
            super(c);
            mAd = ad == null ? "" : ad;
            mIkon = ikon == null ? null : new ParcaUygulamaSimgesi(ikon.getConstantState() != null
                    ? ikon.getConstantState().newDrawable().mutate() : ikon);
            mFoto = foto;
            mShader = foto == null ? null : new BitmapShader(foto, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            mRozet = rozet == null ? null : new ParcaUygulamaSimgesi(rozet.getConstantState() != null
                    ? rozet.getConstantState().newDrawable().mutate() : rozet);
            mIs = is;
            mKisi = kisi;
            mYazi = ParcaYazi.boya(ParcaYazi.Stil.ACIKLAMA1, d);
            mYazi.setTextAlign(Paint.Align.CENTER);
            mBas = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.BASMA), (v, h, s) -> invalidate());
            setContentDescription(mAd);
            setClickable(true);
            setFocusable(true);
        }

        @Override
        protected void onMeasure(int w, int h) {
            setMeasuredDimension(Math.round(78 * d), Math.round((mKisi ? 64 + 34 : 60 + 34) * d));
        }

        @Override
        protected void onDraw(Canvas c) {
            LoxyColors.Ramp ramp = LoxyColors.ramp(koyu());
            float b = Math.max(0f, Math.min(1.2f, mBas.value()));
            float s = (mKisi ? 64 : 60) * d * (1f - 0.06f * b);
            float cx = getWidth() / 2f;
            float cy = (mKisi ? 64 : 60) * d / 2f + 2 * d;
            mR.set(cx - s / 2f, cy - s / 2f, cx + s / 2f, cy + s / 2f);
            if (mKisi) {
                if (mShader != null && mFoto != null) {
                    float sc = Math.max(s / mFoto.getWidth(), s / mFoto.getHeight());
                    mM.setScale(sc, sc);
                    mM.postTranslate(cx - mFoto.getWidth() * sc / 2f, cy - mFoto.getHeight() * sc / 2f);
                    mShader.setLocalMatrix(mM);
                    mBoya.setShader(mShader);
                } else {
                    mBoya.setShader(new LinearGradient(0, mR.top, 0, mR.bottom, koyu() ? 0xFF8E8E93 : 0xFFA5ABB8,
                            koyu() ? 0xFF636366 : 0xFF858994, Shader.TileMode.CLAMP));
                }
                LoxySquircle.draw(c, mR, s / 2f, mBoya);
                mBoya.setShader(null);
                if (mFoto == null) {
                    TextPaint t = ParcaYazi.boya(ParcaYazi.Stil.BASLIK3, d);
                    t.setTextAlign(Paint.Align.CENTER);
                    t.setColor(0xFFFFFFFF);
                    t.setTextSize(s * 0.36f);
                    c.drawText(ParcaSatir.basHarfler(mAd), cx, ParcaYazi.ortaTaban(t, cy), t);
                }
                if (mRozet != null) {
                    float rs = 24 * d;
                    float rx = mR.right - rs + 3 * d;
                    float ry = mR.bottom - rs + 3 * d;
                    // a ring of the sheet's colour around the badge so it reads over the photo
                    mBoya.setColor(koyu() ? 0xFF1C1C1E : 0xFFFFFFFF);
                    c.drawCircle(rx + rs / 2f, ry + rs / 2f, rs / 2f + 2 * d, mBoya);
                    mRozet.setBounds(Math.round(rx), Math.round(ry), Math.round(rx + rs), Math.round(ry + rs));
                    mRozet.draw(c);
                }
            } else if (mIkon != null) {
                mIkon.setBounds(Math.round(mR.left), Math.round(mR.top), Math.round(mR.right), Math.round(mR.bottom));
                mIkon.draw(c);
            }
            mYazi.setColor(ramp.labelPrimary);
            String ad = mAd;
            // up to two lines under the cell
            float en = getWidth() - 4 * d;
            float y = (mKisi ? 64 : 60) * d + 16 * d;
            if (mYazi.measureText(ad) <= en) {
                c.drawText(ad, cx, y, mYazi);
            } else {
                int kes = mYazi.breakText(ad, true, en, null);
                int bosluk = ad.lastIndexOf(' ', kes);
                if (bosluk > 0) kes = bosluk;
                c.drawText(ad.substring(0, kes).trim(), cx, y, mYazi);
                c.drawText(TextUtils.ellipsize(ad.substring(kes).trim(), mYazi, en, TextUtils.TruncateAt.END)
                        .toString(), cx, y + 14 * d, mYazi);
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    mBas.animateTo(1f);
                    setPressed(true);
                    return true;
                case MotionEvent.ACTION_UP:
                    mBas.animateTo(0f);
                    if (isPressed()) {
                        setPressed(false);
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        performClick();
                        if (mIs != null) mIs.run();
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    mBas.animateTo(0f);
                    setPressed(false);
                    return true;
                default:
                    return true;
            }
        }

        @Override
        public CharSequence getAccessibilityClassName() {
            return android.widget.Button.class.getName();
        }
    }

    /** "Ayşe Yılmaz" for a share line: the item count in Turkish ("3 öğe"). */
    public static String ogeSayisi(int n) {
        return String.format(new Locale("tr", "TR"), "%d öğe", n);
    }
}
