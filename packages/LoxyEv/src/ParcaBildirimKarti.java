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
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

import java.util.ArrayList;
import java.util.List;

/**
 * One notification (item 161.20, "kart ölçüleri ve eylem kapsülleri"), the reference's card: the app's own icon
 * at the start (its shape filled, never a square logo), the title in semibold with the time at the end ("şimdi",
 * "5 dk"), up to two lines of text (eight when opened), an optional picture at the end, an optional progress
 * capsule, and — when opened by a long press — the app's actions as full capsules under the text.
 *
 * <p>It carries a stack: with {@link #yigin} &gt; 1 one or two cards peek out under it, a little narrower each, so
 * a group reads as a pile (a tap on a pile is the host's "open the group").
 *
 * <p>Gestures, all on springs: a tap opens ({@link Dinleyici#acildi}); a long press opens the card in place with a
 * tick; dragging sideways reveals "Seçenekler" and "Temizle" capsules at the end; throwing it away (or dragging past
 * the middle) sends the card off the edge, folds its height to nothing and reports {@link Dinleyici#kaldirildi}.
 * The card is THE glass with {@link #setLiquidGlass}; without glass it is the system's raised card.
 *
 * <p>The part holds no notification itself: the host fills a {@link Veri} from wherever notifications come from
 * (Loxy's listener on the phone, SystemUI later).
 */
public class ParcaBildirimKarti extends View implements CamliParca {

    /** What the card shows. */
    public static final class Veri {
        public Drawable ikon;
        public String uygulama;
        public String baslik;
        public String metin;
        public String zaman;
        public Bitmap resim;
        /** 0..1, or -1 for none; [belirsiz] for a progress without a known end. */
        public float ilerleme = -1f;
        public boolean belirsiz;
        public boolean kapatilabilir = true;
        public final List<String> eylemler = new ArrayList<>();
    }

    public interface Dinleyici {
        void acildi(ParcaBildirimKarti k);

        default void kaldirildi(ParcaBildirimKarti k) {
        }

        default void eylem(ParcaBildirimKarti k, int indeks) {
        }

        default void secenekler(ParcaBildirimKarti k) {
        }
    }

    private final float d;
    private final int mSlop;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mBaslik;
    private final TextPaint mMetin;
    private final TextPaint mZaman;
    private final TextPaint mEylemYazi;
    private final RectF mKart = new RectF();
    private final RectF mR = new RectF();
    private final Matrix mM = new Matrix();
    private final LoxySpringValue mKay;
    private final LoxySpringValue mBasili;
    private final LoxySpringValue mAcik;
    private final LoxySpringValue mCokme;
    private Veri mVeri = new Veri();
    private ParcaUygulamaSimgesi mIkon;
    private BitmapShader mResimShader;
    private StaticLayout mMetinKisa;
    private StaticLayout mMetinUzun;
    private float mMetinEn = -1;
    private int mYigin = 1;
    private Boolean mKoyuZorla;
    private Dinleyici mDinleyici;
    private VelocityTracker mHiz;
    private float mIlkX;
    private float mIlkY;
    private float mIlkKay;
    private boolean mKarar;
    private boolean mYatay;
    private boolean mUzunOldu;
    private int mBasilanEylem = -1;
    private final Runnable mUzunBasis = this::uzunBasildi;

    public ParcaBildirimKarti(Context c) {
        this(c, null);
    }

    public ParcaBildirimKarti(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        mSlop = ViewConfiguration.get(c).getScaledTouchSlop();
        mBaslik = ParcaYazi.boya(ParcaYazi.Stil.ALT_BASLIK_KALIN, d);
        mMetin = ParcaYazi.boya(ParcaYazi.Stil.ALT_BASLIK, d);
        mZaman = ParcaYazi.boya(ParcaYazi.Stil.DIPNOT, d);
        mEylemYazi = ParcaYazi.boya(ParcaYazi.Stil.ALT_BASLIK_KALIN, d);
        mEylemYazi.setTextAlign(Paint.Align.CENTER);
        mCokme = new LoxySpringValue(1f, ParcaYay.uygun(c, ParcaYay.APPLE_SMOOTH), (v, h, s) -> {
            requestLayout();
            if (s && v <= 0.001f) {
                setVisibility(GONE);
                if (mDinleyici != null) mDinleyici.kaldirildi(this);
            }
        });
        mKay = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SNAPPY), (v, h, s) -> {
            invalidate();
            // thrown off the edge: fold the height away, then tell the host
            if (s && Math.abs(v) >= getWidth() - 1 && getWidth() > 0 && mCokme.value() > 0.99f) {
                mCokme.animateTo(0f);
            }
        });
        mBasili = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.BASMA), (v, h, s) -> {
            invalidate();
            invalidateOutline();
        });
        mAcik = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SMOOTH), (v, h, s) -> {
            requestLayout();
            invalidate();
            invalidateOutline();
        });
        setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                kartSekli(mR);
                o.setRoundRect(Math.round(mR.left), Math.round(mR.top), Math.round(mR.right), Math.round(mR.bottom),
                        24 * d);
            }
        });
        setClickable(true);
        setFocusable(true);
        // Apple's functional layer is glass by default (Anayasa Madde 71, LOXY_SIVI_CAM_YERLERI D1)
        ParcaCam.varsayilan(this, () -> true);
    }

    // ------------------------------------------------------------------ API

    public ParcaBildirimKarti veri(Veri v) {
        mVeri = v == null ? new Veri() : v;
        if (mIkon != null) mIkon.setCallback(null);
        mIkon = mVeri.ikon == null ? null : new ParcaUygulamaSimgesi(mVeri.ikon.getConstantState() != null
                ? mVeri.ikon.getConstantState().newDrawable().mutate() : mVeri.ikon);
        if (mIkon != null) mIkon.setCallback(this);
        mResimShader = mVeri.resim == null ? null
                : new BitmapShader(mVeri.resim, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        mMetinEn = -1;
        setContentDescription(aciklama());
        requestLayout();
        invalidate();
        return this;
    }

    public Veri veri() {
        return mVeri;
    }

    /** How many notifications this card stands for (2+ shows the pile under it). */
    public ParcaBildirimKarti yigin(int n) {
        mYigin = Math.max(1, n);
        setContentDescription(aciklama());
        requestLayout();
        invalidate();
        return this;
    }

    public ParcaBildirimKarti koyu(Boolean k) {
        mKoyuZorla = k;
        invalidate();
        return this;
    }

    public ParcaBildirimKarti dinleyici(Dinleyici l) {
        mDinleyici = l;
        return this;
    }

    /** Opens (long press) or closes the card in place. */
    public void ac(boolean a) {
        mAcik.animateTo(a ? 1f : 0f);
    }

    public boolean acikMi() {
        return mAcik.value() > 0.5f;
    }

    /** Sends the card off the edge, folds it, then reports {@link Dinleyici#kaldirildi}. */
    public void kaldir(boolean sola) {
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        mKay.animateTo(sola ? -getWidth() : getWidth());
        if (getWidth() == 0) mCokme.animateTo(0f);
    }

    private String aciklama() {
        StringBuilder b = new StringBuilder();
        if (mVeri.uygulama != null) b.append(mVeri.uygulama).append(", ");
        if (mVeri.baslik != null) b.append(mVeri.baslik).append(", ");
        if (mVeri.metin != null) b.append(mVeri.metin).append(", ");
        if (mVeri.zaman != null) b.append(mVeri.zaman);
        if (mYigin > 1) b.append(", ").append(mYigin).append(" bildirim");
        return b.toString();
    }

    // ------------------------------------------------------------------ geometry

    private float pad() {
        return 14 * d;
    }

    private float ikonBoyu() {
        return 38 * d;
    }

    private float yiginPayi() {
        return mYigin >= 3 ? 16 * d : mYigin == 2 ? 8 * d : 0f;
    }

    private void metinleriKur(float en) {
        if (en == mMetinEn) return;
        mMetinEn = en;
        String m = mVeri.metin == null ? "" : mVeri.metin;
        int w = Math.max(1, Math.round(en));
        mMetinKisa = StaticLayout.Builder.obtain(m, 0, m.length(), mMetin, w).setMaxLines(2)
                .setEllipsize(TextUtils.TruncateAt.END).setAlignment(Layout.Alignment.ALIGN_NORMAL).build();
        mMetinUzun = StaticLayout.Builder.obtain(m, 0, m.length(), mMetin, w).setMaxLines(8)
                .setEllipsize(TextUtils.TruncateAt.END).setAlignment(Layout.Alignment.ALIGN_NORMAL).build();
    }

    private float metinEni(float kartEn) {
        float en = kartEn - 2 * pad() - ikonBoyu() - 12 * d;
        if (mResimShader != null) en -= 38 * d + 10 * d;
        return Math.max(1f, en);
    }

    private float govdeYuksekligi(float kartEn) {
        metinleriKur(metinEni(kartEn));
        float a = Math.max(0f, Math.min(1f, mAcik.value()));
        float baslik = 20 * d;
        float kisa = mVeri.metin == null || mVeri.metin.isEmpty() ? 0f : mMetinKisa.getHeight();
        float uzun = mVeri.metin == null || mVeri.metin.isEmpty() ? 0f : mMetinUzun.getHeight();
        float metin = kisa + (uzun - kisa) * a;
        float ilerleme = mVeri.ilerleme >= 0f || mVeri.belirsiz ? 14 * d : 0f;
        float icerik = Math.max(ikonBoyu(), baslik + 2 * d + metin + ilerleme);
        float eylem = mVeri.eylemler.isEmpty() ? 0f : (44 * d + 10 * d) * a;
        return 2 * pad() + icerik + eylem;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getMode(wSpec) == MeasureSpec.UNSPECIFIED ? Math.round(360 * d)
                : MeasureSpec.getSize(wSpec);
        float kartEn = w - 2 * 6 * d;
        float h = govdeYuksekligi(kartEn) + yiginPayi() + 2 * 6 * d;
        float k = Math.max(0f, Math.min(1f, mCokme.value()));
        setMeasuredDimension(w, Math.round(h * k));
    }

    private void kartSekli(RectF out) {
        float kartEn = getWidth() - 12 * d;
        float h = govdeYuksekligi(kartEn);
        out.set(6 * d, 6 * d, 6 * d + kartEn, 6 * d + h);
        float b = Math.max(0f, Math.min(1.2f, mBasili.value()));
        float k = 1f - 0.03f * b;
        float cx = out.centerX();
        float cy = out.centerY();
        out.set(cx - out.width() * k / 2f, cy - out.height() * k / 2f, cx + out.width() * k / 2f,
                cy + out.height() * k / 2f);
        out.offset(mKay.value(), 0);
    }

    private RectF eylemKutusu(int i, RectF out) {
        int n = mVeri.eylemler.size();
        float a = Math.max(0f, Math.min(1f, mAcik.value()));
        float ustu = mKart.bottom - pad() - 44 * d * a;
        float bos = 8 * d;
        float en = (mKart.width() - 2 * pad() - (n - 1) * bos) / n;
        float x = mKart.left + pad() + i * (en + bos);
        out.set(x, ustu, x + en, ustu + 44 * d);
        return out;
    }

    // ------------------------------------------------------------------ drawing

    private boolean koyu() {
        if (mKoyuZorla != null) return mKoyuZorla;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    @Override
    public void draw(Canvas c) {
        // the real glass: drawn in its stage's glass layer, not with the content (ParcaCamSahnesi)
        if (ParcaCamSahnesi.atla(this, c)) return;
        float k = Math.max(0f, Math.min(1f, mCokme.value()));
        if (k < 0.999f) {
            c.save();
            c.clipRect(0, 0, getWidth(), getHeight());
            super.draw(c);
            c.restore();
            return;
        }
        super.draw(c);
    }

    @Override
    protected void onDraw(Canvas c) {
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        boolean cam = ParcaCam.camli(this);
        kartSekli(mKart);
        float kay = mKay.value();
        // revealed capsules at the end while sliding left
        if (kay < -1f) seceneklerCiz(c, -kay, koyu);
        int govde = koyu ? 0xF21C1C1E : 0xF2FFFFFF;
        // the pile under it: one or two narrower cards peeking out
        if (mYigin > 1 && mAcik.value() < 0.5f) {
            for (int i = Math.min(2, mYigin - 1); i >= 1; i--) {
                float ic = 12 * d * i;
                mR.set(mKart.left + ic, mKart.bottom - 30 * d + 8 * d * i, mKart.right - ic,
                        mKart.bottom + 8 * d * i);
                mBoya.setColor(cam ? (koyu ? 0x59FFFFFF & 0x40FFFFFF : 0x80FFFFFF) : LoxyColors.mix(govde,
                        koyu ? 0xFF000000 : 0xFFD1D1D6, 0.25f * i));
                LoxySquircle.draw(c, mR, 20 * d, mBoya);
            }
        }
        if (!cam) {
            mBoya.setColor(govde);
            mBoya.setShadowLayer(14 * d, 0, 4 * d, koyu ? 0x55000000 : 0x1F000000);
            LoxySquircle.draw(c, mKart, 24 * d, mBoya);
            mBoya.clearShadowLayer();
        } else {
            invalidateOutline();
        }
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        float ust = mKart.top + pad();
        // icon
        float ix = rtl ? mKart.right - pad() - ikonBoyu() : mKart.left + pad();
        if (mIkon != null) {
            mIkon.setBounds(Math.round(ix), Math.round(ust), Math.round(ix + ikonBoyu()), Math.round(ust + ikonBoyu()));
            mIkon.draw(c);
        } else {
            mR.set(ix, ust, ix + ikonBoyu(), ust + ikonBoyu());
            mBoya.setColor(ramp.fill | 0xFF000000 & ramp.fill);
            LoxySquircle.draw(c, mR, ikonBoyu() * 0.225f, mBoya);
        }
        float tx = rtl ? ix - 12 * d : ix + ikonBoyu() + 12 * d;
        float sag = rtl ? mKart.left + pad() : mKart.right - pad();
        int birincil = cam ? (koyu ? 0xFFFFFFFF : 0xF2000000) : ramp.labelPrimary;
        int ikincil = cam ? (koyu ? 0xB3FFFFFF : 0x99000000) : ramp.labelSecondary;
        // time at the end of the title row
        float zEn = 0f;
        if (mVeri.zaman != null) {
            mZaman.setColor(ikincil);
            mZaman.setTextAlign(rtl ? Paint.Align.LEFT : Paint.Align.RIGHT);
            zEn = mZaman.measureText(mVeri.zaman) + 8 * d;
            c.drawText(mVeri.zaman, sag, ParcaYazi.ortaTaban(mZaman, ust + 10 * d), mZaman);
        }
        // picture at the end, under the time
        float resimPayi = 0f;
        if (mResimShader != null && mVeri.resim != null) {
            float rs = 38 * d;
            float rx = rtl ? sag : sag - rs;
            mR.set(rx, ust + 22 * d, rx + rs, ust + 22 * d + rs);
            float sc = Math.max(rs / mVeri.resim.getWidth(), rs / mVeri.resim.getHeight());
            mM.setScale(sc, sc);
            mM.postTranslate(mR.centerX() - mVeri.resim.getWidth() * sc / 2f,
                    mR.centerY() - mVeri.resim.getHeight() * sc / 2f);
            mResimShader.setLocalMatrix(mM);
            mBoya.setShader(mResimShader);
            LoxySquircle.draw(c, mR, 9 * d, mBoya);
            mBoya.setShader(null);
            resimPayi = rs + 10 * d;
        }
        // title (or the app's name when there is no title)
        String baslik = mVeri.baslik != null && !mVeri.baslik.isEmpty() ? mVeri.baslik
                : (mVeri.uygulama != null ? mVeri.uygulama : "");
        float bEn = Math.abs(sag - tx) - zEn;
        mBaslik.setColor(birincil);
        mBaslik.setTextAlign(rtl ? Paint.Align.RIGHT : Paint.Align.LEFT);
        c.drawText(TextUtils.ellipsize(baslik, mBaslik, Math.max(0f, bEn), TextUtils.TruncateAt.END).toString(), tx,
                ParcaYazi.ortaTaban(mBaslik, ust + 10 * d), mBaslik);
        // text: two lines growing to eight as the card opens
        float y = ust + 22 * d;
        if (mVeri.metin != null && !mVeri.metin.isEmpty()) {
            metinleriKur(metinEni(mKart.width()));
            float a = Math.max(0f, Math.min(1f, mAcik.value()));
            StaticLayout l = a > 0.5f ? mMetinUzun : mMetinKisa;
            float h = mMetinKisa.getHeight() + (mMetinUzun.getHeight() - mMetinKisa.getHeight()) * a;
            mMetin.setColor(birincil);
            c.save();
            float mx = rtl ? tx - l.getWidth() : tx;
            c.clipRect(mx, y, mx + l.getWidth(), y + h);
            c.translate(mx, y);
            l.draw(c);
            c.restore();
            y += h;
        }
        // progress capsule
        if (mVeri.ilerleme >= 0f || mVeri.belirsiz) {
            float pw = Math.abs(sag - tx) - resimPayi;
            float px = rtl ? tx - pw : tx;
            mR.set(px, y + 6 * d, px + pw, y + 10 * d);
            mBoya.setColor(koyu ? 0x33FFFFFF : 0x1F000000);
            LoxySquircle.draw(c, mR, 2 * d, mBoya);
            float f = mVeri.belirsiz ? 0.35f : Math.max(0f, Math.min(1f, mVeri.ilerleme));
            if (f > 0f) {
                mR.right = mR.left + Math.max(mR.height(), mR.width() * f);
                mBoya.setColor(LoxyColors.pick(LoxyColors.BLUE, koyu));
                LoxySquircle.draw(c, mR, 2 * d, mBoya);
            }
        }
        // actions, as full capsules, when opened
        float a = Math.max(0f, Math.min(1f, mAcik.value()));
        if (a > 0.02f && !mVeri.eylemler.isEmpty()) {
            for (int i = 0; i < mVeri.eylemler.size(); i++) {
                eylemKutusu(i, mR);
                int dolgu = koyu ? 0x33FFFFFF : 0x14000000;
                if (i == mBasilanEylem) dolgu = koyu ? 0x55FFFFFF : 0x29000000;
                mBoya.setColor((dolgu & 0x00FFFFFF) | (Math.round(((dolgu >>> 24) & 0xFF) * a) << 24));
                LoxySquircle.draw(c, mR, mR.height() / 2f, mBoya);
                mEylemYazi.setColor((birincil & 0x00FFFFFF) | (Math.round(255 * a) << 24));
                c.drawText(TextUtils.ellipsize(mVeri.eylemler.get(i), mEylemYazi, mR.width() - 16 * d,
                        TextUtils.TruncateAt.END).toString(), mR.centerX(), ParcaYazi.ortaTaban(mEylemYazi,
                        mR.centerY()), mEylemYazi);
            }
        }
    }

    /** "Seçenekler" and "Temizle" capsules in the gap the card leaves when it slides left. */
    private void seceneklerCiz(Canvas c, float bosluk, boolean koyu) {
        float h = Math.min(mKart.height(), 64 * d);
        float cy = mKart.centerY();
        float bos = 8 * d;
        boolean tek = bosluk > getWidth() * 0.55f;
        String[] adlar = tek ? new String[] {"Temizle"} : new String[] {"Seçenekler", "Temizle"};
        int n = adlar.length;
        float sag = getWidth() - 6 * d;
        float en = Math.max(0f, (bosluk - 6 * d - bos * n) / n);
        for (int i = 0; i < n; i++) {
            float x1 = sag - (n - i) * en - (n - i - 1) * bos;
            mR.set(x1, cy - h / 2f, x1 + en, cy + h / 2f);
            if (mR.width() < 4 * d) continue;
            mBoya.setColor(adlar[i].equals("Temizle") ? (koyu ? 0xD93A3A3C : 0xD9E5E5EA)
                    : (koyu ? 0xD92C2C2E : 0xD9F2F2F7));
            LoxySquircle.draw(c, mR, Math.min(mR.height(), mR.width()) / 2f, mBoya);
            float gor = Math.max(0f, Math.min(1f, (mR.width() - 30 * d) / (30 * d)));
            if (gor > 0.01f) {
                mEylemYazi.setColor(koyu ? 0xFFFFFFFF : 0xFF000000);
                mEylemYazi.setAlpha(Math.round(255 * gor));
                c.drawText(TextUtils.ellipsize(adlar[i], mEylemYazi, mR.width() - 10 * d, TextUtils.TruncateAt.END)
                        .toString(), mR.centerX(), ParcaYazi.ortaTaban(mEylemYazi, cy), mEylemYazi);
                mEylemYazi.setAlpha(255);
            }
        }
    }

    @Override
    protected boolean verifyDrawable(Drawable who) {
        return who == mIkon || super.verifyDrawable(who);
    }

    // ------------------------------------------------------------------ touch

    private float secenekEni() {
        return 2 * 96 * d + 3 * 8 * d;
    }

    private void uzunBasildi() {
        if (mKarar) return;
        mUzunOldu = true;
        mBasili.animateTo(0f);
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        ac(!acikMi());
    }

    private int eylemAt(float x, float y) {
        if (mAcik.value() < 0.9f) return -1;
        for (int i = 0; i < mVeri.eylemler.size(); i++) {
            if (eylemKutusu(i, mR).contains(x, y)) return i;
        }
        return -1;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        float x = e.getX();
        float y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mIlkX = x;
                mIlkY = y;
                mIlkKay = mKay.value();
                mKarar = false;
                mYatay = false;
                mUzunOldu = false;
                if (mHiz != null) mHiz.recycle();
                mHiz = VelocityTracker.obtain();
                mHiz.addMovement(e);
                kartSekli(mKart);
                mBasilanEylem = eylemAt(x, y);
                if (mBasilanEylem < 0 && Math.abs(mIlkKay) < 1f) {
                    mBasili.animateTo(1f);
                    postDelayed(mUzunBasis, ViewConfiguration.getLongPressTimeout());
                }
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE: {
                mHiz.addMovement(e);
                float dx = x - mIlkX;
                float dy = y - mIlkY;
                if (!mKarar && Math.hypot(dx, dy) > mSlop) {
                    mKarar = true;
                    removeCallbacks(mUzunBasis);
                    mBasili.animateTo(0f);
                    mYatay = Math.abs(dx) > Math.abs(dy) && mVeri.kapatilabilir && mBasilanEylem < 0;
                    if (mYatay) getParent().requestDisallowInterceptTouchEvent(true);
                    mBasilanEylem = -1;
                    invalidate();
                }
                if (mYatay) {
                    float k = mIlkKay + dx;
                    // to the right the card resists (it can still be thrown away to that side)
                    if (k > 0) k = k * 0.6f;
                    mKay.snapTo(k);
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                removeCallbacks(mUzunBasis);
                mBasili.animateTo(0f);
                if (mYatay) {
                    mHiz.computeCurrentVelocity(1000);
                    float v = mHiz.getXVelocity();
                    float k = mKay.value();
                    if (Math.abs(v) > 1400 * d && Math.signum(v) == Math.signum(k) || Math.abs(k) > getWidth() * 0.55f) {
                        mKay.kick(v);
                        kaldir(k < 0);
                    } else if (k < -secenekEni() / 2f) {
                        mKay.kick(v);
                        mKay.animateTo(-secenekEni());
                    } else {
                        mKay.kick(v);
                        mKay.animateTo(0f);
                    }
                    return true;
                }
                if (!mKarar && !mUzunOldu) {
                    float kay = mKay.value();
                    if (kay < -1f) {
                        // a tap on an open card: on a capsule runs it, elsewhere closes
                        float bosluk = -kay;
                        float sinir = getWidth() - 6 * d - bosluk;
                        if (x > sinir) {
                            float orta = sinir + bosluk / 2f;
                            if (x > orta || bosluk > getWidth() * 0.55f) {
                                kaldir(true);
                            } else {
                                mKay.animateTo(0f);
                                if (mDinleyici != null) mDinleyici.secenekler(this);
                            }
                        } else {
                            mKay.animateTo(0f);
                        }
                        return true;
                    }
                    int ey = eylemAt(x, y);
                    if (ey >= 0 && ey == mBasilanEylem) {
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        if (mDinleyici != null) mDinleyici.eylem(this, ey);
                    } else if (mBasilanEylem < 0) {
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        performClick();
                        if (mDinleyici != null) mDinleyici.acildi(this);
                    }
                }
                mBasilanEylem = -1;
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(mUzunBasis);
                mBasili.animateTo(0f);
                if (mYatay) mKay.animateTo(mKay.value() < -secenekEni() / 2f ? -secenekEni() : 0f);
                mBasilanEylem = -1;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    // ------------------------------------------------------------------ accessibility

    private static final int KAPAT_KIMLIGI = View.generateViewId();
    private static final int SECENEK_KIMLIGI = View.generateViewId();
    private static final int AC_KIMLIGI = View.generateViewId();
    private static final int[] EYLEM_KIMLIK = {View.generateViewId(), View.generateViewId(), View.generateViewId()};

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (mVeri.kapatilabilir) info.addAction(new AccessibilityNodeInfo.AccessibilityAction(KAPAT_KIMLIGI, "Temizle"));
        info.addAction(new AccessibilityNodeInfo.AccessibilityAction(SECENEK_KIMLIGI, "Seçenekler"));
        if (!mVeri.eylemler.isEmpty()) {
            info.addAction(new AccessibilityNodeInfo.AccessibilityAction(AC_KIMLIGI, acikMi() ? "Daralt" : "Genişlet"));
        }
        for (int i = 0; i < Math.min(EYLEM_KIMLIK.length, mVeri.eylemler.size()); i++) {
            info.addAction(new AccessibilityNodeInfo.AccessibilityAction(EYLEM_KIMLIK[i], mVeri.eylemler.get(i)));
        }
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle args) {
        if (action == KAPAT_KIMLIGI && mVeri.kapatilabilir) {
            kaldir(true);
            return true;
        }
        if (action == SECENEK_KIMLIGI) {
            if (mDinleyici != null) mDinleyici.secenekler(this);
            return true;
        }
        if (action == AC_KIMLIGI) {
            ac(!acikMi());
            return true;
        }
        for (int i = 0; i < EYLEM_KIMLIK.length; i++) {
            if (action == EYLEM_KIMLIK[i] && i < mVeri.eylemler.size()) {
                if (mDinleyici != null) mDinleyici.eylem(this, i);
                return true;
            }
        }
        if (action == AccessibilityNodeInfo.ACTION_CLICK) {
            if (mDinleyici != null) mDinleyici.acildi(this);
            return true;
        }
        return super.performAccessibilityAction(action, args);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(mUzunBasis);
        mKay.stop();
        if (mHiz != null) {
            mHiz.recycle();
            mHiz = null;
        }
        super.onDetachedFromWindow();
    }
}
