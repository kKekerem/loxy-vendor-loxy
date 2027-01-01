/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityEvent;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

import java.util.ArrayList;
import java.util.List;

/**
 * Loxy alert and action sheet, from Stüdyo round "uyarı" v2 (user, 4 Dec 07:37: "Mükemmel"; v1: "Çok opak, arkaya
 * renk verme, az şeffaf olsun, Apple'a karşılaştır") and card 161.10 / 161.11.
 *
 * <p>Alert (reference iOS 26): a ~300 dp card with a 34 dp super-ellipse corner, 20 dp padding; title 17 sp
 * semibold and message 15 sp, both LEFT aligned; capsule buttons 48 dp tall — two side by side when their labels
 * fit, three or more stacked full width — secondary grey, primary vivid accent, destructive red label, cancel
 * last. It appears from 112 % to 100 % with a fade on {@link ParcaYay#UYARI} while the screen behind dims 20 %;
 * it closes faster to 96 %. Optional one-line field (the host puts the real text input there).
 *
 * <p>Action sheet (reference: "originates from the element that initiates the action … people can interact with
 * other parts of the interface"): a panel anchored to its source that grows out of it, stacked capsule buttons,
 * no dimming.
 *
 * <p>{@link #setLiquidGlass}: the card or the panel is our glass; off: flat raised card and filled capsules.
 */
public class ParcaUyari extends View implements CamliParca {

    public enum DugmeTuru {
        IKINCIL, BIRINCIL, YIKICI, IPTAL
    }

    public static final class Dugme {
        final String yazi;
        final DugmeTuru tur;
        final Runnable eylem;
        final RectF kutu = new RectF();

        public Dugme(String yazi, DugmeTuru tur, Runnable eylem) {
            this.yazi = yazi;
            this.tur = tur;
            this.eylem = eylem;
        }
    }

    private final float mDensity;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mBaslik;
    private final TextPaint mMesaj;
    private final TextPaint mDugmeYazi;
    private final TextPaint mAlanYazi;
    private final Path mYol = new Path();
    private final RectF mKart = new RectF();
    private final RectF mAlan = new RectF();
    /** What the host puts into the card itself (rows, fields, a wheel), edge to edge. */
    private final RectF mGovde = new RectF();
    private float mGovdeBoy;
    private float mEnDp = 300f;
    private final RectF mKaynak = new RectF();
    private final RectF mTmp = new RectF();
    private final List<Dugme> mDugmeler = new ArrayList<>();
    private final LoxySpringValue mGorunme;
    private final LoxySpringValue mBasili;
    private Boolean mKoyuZorla;
    private String mBaslikMetni;
    private String mMesajMetni;
    private String mAlanIpucu;
    private StaticLayout mBaslikL;
    private StaticLayout mMesajL;
    private boolean mEylemSayfasi;
    private View mKaynakView;
    private boolean mKapaniyor;
    private int mBasilan = -1;
    /** A preview (Stüdyo): closing plays the motion and opens again instead of removing the view. */
    private boolean mOnizleme;

    public ParcaUyari(Context context) {
        super(context);
        mDensity = getResources().getDisplayMetrics().density;
        mBaslik = ParcaYazi.boya(ParcaYazi.Stil.GOVDE_KALIN, mDensity);
        mMesaj = ParcaYazi.boya(ParcaYazi.Stil.ALT_BASLIK, mDensity);
        mDugmeYazi = ParcaYazi.boya(ParcaYazi.Stil.GOVDE_KALIN, mDensity);
        mDugmeYazi.setTextAlign(Paint.Align.CENTER);
        mAlanYazi = ParcaYazi.boya(ParcaYazi.Stil.GOVDE, mDensity);
        mGorunme = new LoxySpringValue(0f, ParcaYay.uygun(context, ParcaYay.UYARI), (v, vel, s) -> {
            invalidate();
            if (s && mKapaniyor) kaldir();
        });
        mBasili = new LoxySpringValue(0f, ParcaYay.uygun(context, ParcaYay.BASMA), (v, vel, s) -> invalidate());
        camSekli();
        setClickable(true);
        setFocusable(true);
        setFocusableInTouchMode(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        // Apple's functional layer is glass by default (Anayasa Madde 71, LOXY_SIVI_CAM_YERLERI D1)
        ParcaCam.varsayilan(this, () -> true);
    }

    // ------------------------------------------------------------------ API

    /** Shows an alert over [kok] (a full-screen container). */
    public static ParcaUyari uyari(ViewGroup kok, String baslik, String mesaj, List<Dugme> dugmeler, boolean cam) {
        ParcaUyari u = new ParcaUyari(kok.getContext());
        u.mBaslikMetni = baslik;
        u.mMesajMetni = mesaj;
        u.mDugmeler.addAll(dugmeler);
        u.setLiquidGlass(cam);
        kok.addView(u, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        u.post(u::ac);
        return u;
    }

    /** Shows an action sheet growing out of [kaynak]. */
    public static ParcaUyari eylemSayfasi(View kaynak, ViewGroup kok, String baslik, List<Dugme> dugmeler,
            boolean cam) {
        ParcaUyari u = new ParcaUyari(kok.getContext());
        u.mEylemSayfasi = true;
        u.mKaynakView = kaynak;
        u.mBaslikMetni = baslik;
        u.mDugmeler.addAll(dugmeler);
        u.setLiquidGlass(cam);
        kok.addView(u, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        u.post(u::ac);
        return u;
    }

    /** For previews: everything laid out and fully shown. */
    public void onizleme(String baslik, String mesaj, List<Dugme> dugmeler, String alanIpucu, RectF kaynak) {
        mBaslikMetni = baslik;
        mMesajMetni = mesaj;
        mAlanIpucu = alanIpucu;
        mDugmeler.clear();
        mDugmeler.addAll(dugmeler);
        mEylemSayfasi = kaynak != null;
        if (kaynak != null) mKaynak.set(kaynak);
        mOnizleme = true;
        yerlestir();
        if (!mKapaniyor) mGorunme.snapTo(1f);
    }

    /**
     * In a picture ({@link ParcaResim}), after {@link #onizleme}: the alert at [gorunme] 0..1 (on its way out when
     * [gidiyor]), button [basilan] pressed by [basili]. The card's place goes to [kart], its corner comes back: the
     * picture paints the glass there first.
     */
    public float resimde(float gorunme, boolean gidiyor, int basilan, float basili, RectF kart) {
        // the spring's own end would take the view away; in a picture there is nothing to take it from
        mKapaniyor = false;
        mGorunme.snapTo(gorunme);
        mKapaniyor = gidiyor;
        mBasilan = basilan;
        mBasili.snapTo(basili);
        return animKart(kart);
    }

    private void mOnizlemeAc() {
        mGorunme.animateTo(1f);
    }

    /** One-line field under the message (input alerts); the host overlays its real text input on {@link #alan}. */
    public void setAlanIpucu(String ipucu) {
        mAlanIpucu = ipucu;
        yerlestir();
        invalidate();
    }

    public RectF alan() {
        return mAlan;
    }

    /**
     * Room for the host's own content between the words and the buttons, [boy] px tall: rows to choose from, fields, a
     * wheel. A card with something to choose from is a little wider ([enDp], 320). The content lies at {@link #govde}.
     */
    public void setGovde(float boy, float enDp) {
        mGovdeBoy = Math.max(0f, boy);
        mEnDp = enDp;
        yerlestir();
        invalidate();
    }

    public RectF govde() {
        return mGovde;
    }

    public void setKoyu(Boolean k) {
        mKoyuZorla = k;
        invalidate();
    }

    public void kapat() {
        if (mKapaniyor) return;
        mKapaniyor = true;
        mGorunme.animateTo(0f);
    }

    // ------------------------------------------------------------------ layout

    private boolean koyu() {
        if (mKoyuZorla != null) return mKoyuZorla;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    private void ac() {
        if (mKaynakView != null) {
            int[] a = new int[2];
            int[] b = new int[2];
            mKaynakView.getLocationOnScreen(a);
            getLocationOnScreen(b);
            mKaynak.set(a[0] - b[0], a[1] - b[1], a[0] - b[0] + mKaynakView.getWidth(),
                    a[1] - b[1] + mKaynakView.getHeight());
        }
        yerlestir();
        mGorunme.snapTo(0f);
        mGorunme.animateTo(1f);
        requestFocus();
        performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
        sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
        announceForAccessibility(mBaslikMetni == null ? "" : mBaslikMetni);
    }

    private StaticLayout yazi(String s, TextPaint p, int w) {
        if (s == null || s.isEmpty()) return null;
        return StaticLayout.Builder.obtain(s, 0, s.length(), p, Math.max(1, w))
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(2f * mDensity, 1f).build();
    }

    private void yerlestir() {
        float d = mDensity;
        float W = getWidth() > 0 ? getWidth() : 1080f;
        float H = getHeight() > 0 ? getHeight() : 2000f;
        float w = mEylemSayfasi ? Math.min(270 * d, W - 32 * d) : Math.min(mEnDp * d, W - 48 * d);
        float pad = 20 * d;
        int tw = Math.round(w - 2 * pad);
        mBaslikL = yazi(mBaslikMetni, mBaslik, tw);
        mMesajL = mEylemSayfasi ? null : yazi(mMesajMetni, mMesaj, tw);
        float h = pad;
        if (mBaslikL != null) h += mBaslikL.getHeight();
        if (mMesajL != null) h += 6 * d + mMesajL.getHeight();
        if (mAlanIpucu != null && !mEylemSayfasi) h += 14 * d + 44 * d;
        float bh = 48 * d;
        float gap = 8 * d;
        boolean yanYana = !mEylemSayfasi && mDugmeler.size() == 2 && sigar(w - 2 * pad, gap);
        int satir = yanYana ? 1 : mDugmeler.size();
        boolean govde = mGovdeBoy > 0f && !mEylemSayfasi;
        float govdeUst = mMesajL != null ? 10 * d : mBaslikL != null ? 6 * d : 0f;
        if (govde) h += govdeUst + mGovdeBoy;
        // a card without buttons ends where its content ends
        float dugmeUst = mDugmeler.isEmpty() ? 0f : govde ? 12 * d : mBaslikL != null || mMesajL != null ? 18 * d : 0f;
        h += dugmeUst + satir * bh + Math.max(0, satir - 1) * gap + (govde && mDugmeler.isEmpty() ? 8 * d : pad);
        float left;
        float top;
        if (mEylemSayfasi) {
            boolean sagda = mKaynak.centerX() > W / 2f;
            left = sagda ? mKaynak.right - w : mKaynak.left;
            left = Math.max(16 * d, Math.min(W - 16 * d - w, left));
            top = mKaynak.bottom + 8 * d;
            if (top + h > H - 16 * d) top = Math.max(16 * d, mKaynak.top - 8 * d - h);
        } else {
            left = (W - w) / 2f;
            top = (H - h) / 2f;
        }
        mKart.set(left, top, left + w, top + h);
        float y = top + pad;
        if (mBaslikL != null) y += mBaslikL.getHeight();
        if (mMesajL != null) y += 6 * d + mMesajL.getHeight();
        if (mAlanIpucu != null && !mEylemSayfasi) {
            y += 14 * d;
            mAlan.set(left + pad, y, left + w - pad, y + 44 * d);
            y += 44 * d;
        } else {
            mAlan.setEmpty();
        }
        if (govde) {
            y += govdeUst;
            mGovde.set(left, y, left + w, y + mGovdeBoy);
            y += mGovdeBoy;
        } else {
            mGovde.setEmpty();
        }
        y += dugmeUst;
        // whatever order the host names them in: side by side what cancels is left and what acts right, under each
        // other what acts is on top and what cancels last
        List<Dugme> sira = new ArrayList<>(mDugmeler);
        if (!mEylemSayfasi) sira.sort((a, b) -> yanYana ? yer(b) - yer(a) : yer(a) - yer(b));
        if (yanYana) {
            float bw = (w - 2 * pad - gap) / 2f;
            sira.get(0).kutu.set(left + pad, y, left + pad + bw, y + bh);
            sira.get(1).kutu.set(left + pad + bw + gap, y, left + w - pad, y + bh);
        } else {
            for (Dugme b : sira) {
                b.kutu.set(left + pad, y, left + w - pad, y + bh);
                y += bh + gap;
            }
        }
    }

    private static int yer(Dugme b) {
        return b.tur == DugmeTuru.IPTAL ? 2 : b.tur == DugmeTuru.IKINCIL ? 1 : 0;
    }

    /** The card as the appear / close spring has it now (scaled like onDraw draws it); its corner. */
    private float animKart(RectF out) {
        float g = Math.max(0f, Math.min(1.02f, mGorunme.value()));
        float g1 = Math.min(1f, g);
        float k;
        float sx;
        float sy;
        if (mEylemSayfasi) {
            k = 0.3f + 0.7f * g;
            sx = mKaynak.centerX();
            sy = mKaynak.centerY() < mKart.top ? mKart.top : mKart.bottom;
        } else {
            k = mKapaniyor ? 0.96f + 0.04f * g1 : 1.12f - 0.12f * g;
            sx = mKart.centerX();
            sy = mKart.centerY();
        }
        out.set(sx + (mKart.left - sx) * k, sy + (mKart.top - sy) * k, sx + (mKart.right - sx) * k,
                sy + (mKart.bottom - sy) * k);
        return (mEylemSayfasi ? 26f : 34f) * mDensity * k;
    }

    /** The glass shape: the card as it is now. */
    private void camSekli() {
        setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                RectF r = new RectF();
                float k = animKart(r);
                if (r.width() < 1f || r.height() < 1f) {
                    o.setEmpty();
                    return;
                }
                o.setRoundRect(Math.round(r.left), Math.round(r.top), Math.round(r.right), Math.round(r.bottom), k);
            }
        });
    }

    private boolean sigar(float w, float gap) {
        float bw = (w - gap) / 2f - 24 * mDensity;
        for (Dugme b : mDugmeler) if (mDugmeYazi.measureText(b.yazi) > bw) return false;
        return true;
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        yerlestir();
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void onDraw(Canvas c) {
        if (mKart.isEmpty()) return;
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        float g = Math.max(0f, Math.min(1.02f, mGorunme.value()));
        float g1 = Math.min(1f, g);
        if (!mEylemSayfasi) {
            c.save();
            if (ParcaCam.camli(this)) {
                RectF kk = new RectF();
                float rr = animKart(kk);
                mYol.reset();
                LoxySquircle.addRect(mYol, kk, rr, LoxySquircle.N_CARD);
                c.clipOutPath(mYol);
            }
            mPaint.setColor(Math.round(255 * 0.20f * g1) << 24);
            c.drawRect(0, 0, getWidth(), getHeight(), mPaint);
            c.restore();
        }
        c.save();
        float alpha = g1;
        if (mEylemSayfasi) {
            // grows out of its source
            float sx = mKaynak.centerX();
            float sy = mKaynak.centerY() < mKart.top ? mKart.top : mKart.bottom;
            float k = 0.3f + 0.7f * g;
            c.scale(k, k, sx, sy);
        } else {
            float k = mKapaniyor ? 0.96f + 0.04f * g1 : 1.12f - 0.12f * g;
            c.scale(k, k, mKart.centerX(), mKart.centerY());
        }
        int katman = c.saveLayerAlpha(null, Math.round(255 * alpha));
        boolean cam = ParcaCam.camli(this);
        float kose = (mEylemSayfasi ? 26f : 34f) * mDensity;
        if (cam) {
            // the system's glass is the card and follows its scale through the outline
            invalidateOutline();
        } else {
            mPaint.setColor(koyu ? LoxyColors.RAISED_DARK : 0xFFFFFFFF);
            mPaint.setShadowLayer(20 * mDensity, 0, 6 * mDensity, 0x40000000);
            mYol.reset();
            LoxySquircle.addRect(mYol, mKart, kose, LoxySquircle.N_CARD);
            c.drawPath(mYol, mPaint);
            mPaint.clearShadowLayer();
        }
        float pad = 20 * mDensity;
        float y = mKart.top + pad;
        boolean r2l = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        if (mBaslikL != null) {
            mBaslik.setColor(mEylemSayfasi ? ramp.labelSecondary : ramp.labelPrimary);
            if (mEylemSayfasi) ParcaYazi.uygula(mBaslik, ParcaYazi.Stil.DIPNOT_KALIN, mDensity);
            c.save();
            c.translate(mKart.left + pad, y);
            mBaslikL.draw(c);
            c.restore();
            y += mBaslikL.getHeight();
        }
        if (mMesajL != null) {
            y += 6 * mDensity;
            mMesaj.setColor(ramp.labelOnGlass);
            c.save();
            c.translate(mKart.left + pad, y);
            mMesajL.draw(c);
            c.restore();
        }
        if (!mAlan.isEmpty()) {
            if (cam) {
                mPaint.setColor(koyu ? 0x1FFFFFFF : 0x33FFFFFF);
                ParcaKenar.govde(c, mAlan, mAlan.height() / 2f, mPaint, koyu, mDensity);
            } else {
                mPaint.setColor(ramp.fill);
                ParcaKenar.govde(c, mAlan, mAlan.height() / 2f, mPaint, koyu, mDensity);
            }
            mAlanYazi.setColor(ramp.labelTertiary);
            mAlanYazi.setTextAlign(r2l ? Paint.Align.RIGHT : Paint.Align.LEFT);
            float ax = r2l ? mAlan.right - 16 * mDensity : mAlan.left + 16 * mDensity;
            c.drawText(TextUtils.ellipsize(mAlanIpucu, mAlanYazi, mAlan.width() - 32 * mDensity,
                    TextUtils.TruncateAt.END).toString(), ax, ParcaYazi.ortaTaban(mAlanYazi, mAlan.centerY()), mAlanYazi);
        }
        int vurgu = ParcaVurgu.renk(getContext());
        for (int i = 0; i < mDugmeler.size(); i++) {
            Dugme b = mDugmeler.get(i);
            float basili = i == mBasilan ? Math.max(0f, Math.min(1.2f, mBasili.value())) : 0f;
            float k = 1f + ParcaYay.Sisme.DUGME * basili * ParcaYay.sismeCarpani(getContext());
            mTmp.set(b.kutu.centerX() - b.kutu.width() * k / 2f, b.kutu.centerY() - b.kutu.height() * k / 2f,
                    b.kutu.centerX() + b.kutu.width() * k / 2f, b.kutu.centerY() + b.kutu.height() * k / 2f);
            float r = mTmp.height() / 2f;
            int yazi;
            boolean birincil = b.tur == DugmeTuru.BIRINCIL;
            if (cam) {
                mPaint.setColor(birincil ? vurgu | 0xFF000000 : (koyu ? 0x29FFFFFF : 0x40FFFFFF));
                if (basili > 0f) mPaint.setColor(LoxyColors.mix(mPaint.getColor(), 0xFF000000, 0.1f * basili));
                ParcaKenar.govde(c, mTmp, r, mPaint, koyu, mDensity);
            } else {
                mPaint.setColor(birincil ? vurgu : ramp.fill);
                if (basili > 0f) mPaint.setColor(LoxyColors.mix(mPaint.getColor(), 0xFF000000, 0.1f * basili));
                ParcaKenar.govde(c, mTmp, r, mPaint, koyu, mDensity);
            }
            if (birincil) yazi = LoxyColors.onColor(vurgu);
            else if (b.tur == DugmeTuru.YIKICI) yazi = LoxyColors.pick(LoxyColors.RED, koyu);
            else yazi = ramp.labelPrimary;
            mDugmeYazi.setColor(yazi);
            ParcaYazi.uygula(mDugmeYazi, b.tur == DugmeTuru.IPTAL ? ParcaYazi.Stil.GOVDE : ParcaYazi.Stil.GOVDE_KALIN,
                    mDensity);
            mDugmeYazi.setTextAlign(Paint.Align.CENTER);
            String s = TextUtils.ellipsize(b.yazi, mDugmeYazi, mTmp.width() - 24 * mDensity,
                    TextUtils.TruncateAt.END).toString();
            c.drawText(s, mTmp.centerX(), ParcaYazi.ortaTaban(mDugmeYazi, mTmp.centerY()), mDugmeYazi);
        }
        c.restoreToCount(katman);
        c.restore();
    }

    // ------------------------------------------------------------------ input

    private int dugme(float x, float y) {
        for (int i = 0; i < mDugmeler.size(); i++) {
            RectF r = mDugmeler.get(i).kutu;
            if (x >= r.left - 4 * mDensity && x <= r.right + 4 * mDensity && y >= r.top - 4 * mDensity
                    && y <= r.bottom + 4 * mDensity) {
                return i;
            }
        }
        return -1;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (mKapaniyor) return true;
        float x = e.getX();
        float y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (!mKart.contains(x, y)) {
                    // an action sheet closes on an outside tap and lets it through; an alert waits for a choice
                    if (mEylemSayfasi) {
                        kapat();
                        return false;
                    }
                    return true;
                }
                mBasilan = dugme(x, y);
                if (mBasilan >= 0) mBasili.animateTo(1f);
                return true;
            case MotionEvent.ACTION_MOVE: {
                int i = dugme(x, y);
                if (i != mBasilan) {
                    mBasilan = i;
                    if (i >= 0) {
                        mBasili.snapTo(0.4f);
                        mBasili.animateTo(1f);
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    }
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                int i = dugme(x, y);
                mBasili.animateTo(0f);
                if (i >= 0) {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    Runnable r = mDugmeler.get(i).eylem;
                    kapat();
                    if (r != null) r.run();
                }
                mBasilan = -1;
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                mBasili.animateTo(0f);
                mBasilan = -1;
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE) {
            for (Dugme b : mDugmeler) {
                if (b.tur == DugmeTuru.IPTAL) {
                    kapat();
                    if (b.eylem != null) b.eylem.run();
                    return true;
                }
            }
            if (mEylemSayfasi) {
                kapat();
                return true;
            }
        }
        return super.onKeyUp(keyCode, event);
    }

    private void kaldir() {
        if (mOnizleme) {
            mKapaniyor = false;
            postDelayed(() -> {
                if (!mKapaniyor) mOnizlemeAc();
            }, 450);
            return;
        }
        if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
    }

    @Override
    protected void onDetachedFromWindow() {
        mGorunme.stop();
        mBasili.stop();
        super.onDetachedFromWindow();
    }
}
