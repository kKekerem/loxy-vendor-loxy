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
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.HapticFeedbackConstants;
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
 * Loxy menu, from Stüdyo round "menü" v2 (user, 4 Dec 07:42: "Çok iyi"; v1: "Üç noktaya tıklayınca genişleyen
 * kart") and card 161.8 of the reference.
 *
 * <p>The menu grows OUT OF its button: on the {@link ParcaYay#MENU} spring the button's capsule stretches into the
 * card (its rectangle and corner interpolate, the card overshoots a little and settles) while the rows fade in once
 * the card is half open; closing runs it back into the button. Rows: leading symbol, title (17 sp), optional
 * subtitle (13 sp), a leading check for the selected one, destructive rows in red, a chevron for a submenu; groups
 * separated by a thick band; an optional row of up to four symbol actions on top. Dragging over the rows highlights
 * them (a small tick of haptics per row) and lifting the finger runs the row under it, like the reference.
 *
 * <p>{@link #setLiquidGlass}: the card is our glass, the highlight a faint white capsule; off: the raised flat card with
 * a soft shadow.
 */
public class ParcaMenu extends View implements CamliParca {

    /** One row. */
    public static final class Oge {
        public final String baslik;
        public String alt;
        public int sembol = -1;
        public boolean secili;
        public boolean yikici;
        public boolean altMenu;
        /** The rows of this row's submenu (it opens in place of the menu; a header row goes back). */
        public List<Oge> altOgeler;
        /** The submenu's header row ("‹ Sırala"): tapping it goes back a level. */
        boolean geri;
        /** Starts a new group (a thick band above it). */
        public boolean grupBasi;
        public Runnable eylem;

        public Oge(String baslik) {
            this.baslik = baslik;
        }

        public Oge sembol(int s) {
            sembol = s;
            return this;
        }

        public Oge alt(String a) {
            alt = a;
            return this;
        }

        public Oge secili(boolean s) {
            secili = s;
            return this;
        }

        public Oge yikici(boolean y) {
            yikici = y;
            return this;
        }

        public Oge altMenu(boolean a) {
            altMenu = a;
            return this;
        }

        /** A submenu: tapping this row turns the menu into these rows (iOS 26: in place, the card resizing). */
        public Oge altOgeler(Oge... a) {
            altOgeler = new ArrayList<>(java.util.Arrays.asList(a));
            altMenu = true;
            return this;
        }

        public Oge grupBasi(boolean g) {
            grupBasi = g;
            return this;
        }

        public Oge eylem(Runnable r) {
            eylem = r;
            return this;
        }
    }

    /** One action of the top symbol row. */
    public static final class UstEylem {
        final int sembol;
        final String yazi;
        final Runnable eylem;

        public UstEylem(int sembol, String yazi, Runnable eylem) {
            this.sembol = sembol;
            this.yazi = yazi;
            this.eylem = eylem;
        }
    }

    private static final float GENISLIK_DP = 250f;
    private static final float SATIR_DP = 44f;
    private static final float ALTLI_SATIR_DP = 58f;
    private static final float GRUP_BOSLUK_DP = 8f;
    private static final float UST_SATIR_DP = 72f;
    private static final float KOSE_DP = 26f;

    private final float mDensity;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mBaslik;
    private final TextPaint mAlt;
    private final TextPaint mUstYazi;
    private final Path mYol = new Path();
    private final RectF mKaynak = new RectF();
    private final RectF mKart = new RectF();
    private final RectF mSimdiki = new RectF();
    private final List<Oge> mOgeler = new ArrayList<>();
    private final List<UstEylem> mUst = new ArrayList<>();
    private final List<RectF> mSatirlar = new ArrayList<>();
    private final List<RectF> mUstKutular = new ArrayList<>();
    private final List<ParcaSembol> mSemboller = new ArrayList<>();
    private final List<ParcaSembol> mUstSemboller = new ArrayList<>();
    private final LoxySpringValue mAcilma;
    private final LoxySpringValue mVurguY;
    private final LoxySpringValue mVurgu;
    private final ParcaSembol mOnay = ParcaSembol.of(ParcaSembol.ONAY, ParcaSembol.Agirlik.YARI_KALIN);
    private final ParcaSembol mOk = ParcaSembol.of(ParcaSembol.SAG, ParcaSembol.Agirlik.YARI_KALIN);
    private Boolean mKoyuZorla;
    private View mKaynakView;
    private ViewGroup mKok;
    private int mBasilan = -1;
    private boolean mKapaniyor;
    private float mKaynakYaricap;
    /** A preview (Stüdyo): closing plays the motion and opens again instead of removing the view. */
    private boolean mOnizleme;
    /** Told when closing starts (a context menu lowers its lifted item with it) and when the menu is gone. */
    private Runnable mKapanirken;
    private Runnable mKapaninca;
    /** Submenu levels: the lists above the current one. */
    private final List<List<Oge>> mYigin = new ArrayList<>();
    /** The level being left (drawn fading out while the new one comes in). */
    private final List<Oge> mEskiOgeler = new ArrayList<>();
    private final List<RectF> mEskiSatirlar = new ArrayList<>();
    private final List<ParcaSembol> mEskiSemboller = new ArrayList<>();
    private final RectF mEskiKart = new RectF();
    private final RectF mHedef = new RectF();
    private boolean mEskiUstVar;
    private float mGecisYon = 1f;
    private final LoxySpringValue mGecis;

    public ParcaMenu(Context context) {
        super(context);
        mDensity = getResources().getDisplayMetrics().density;
        mBaslik = ParcaYazi.boya(ParcaYazi.Stil.GOVDE, mDensity);
        mAlt = ParcaYazi.boya(ParcaYazi.Stil.DIPNOT, mDensity);
        mUstYazi = ParcaYazi.boya(ParcaYazi.Stil.ACIKLAMA2, mDensity);
        mUstYazi.setTextAlign(Paint.Align.CENTER);
        mAcilma = new LoxySpringValue(0f, ParcaYay.uygun(context, ParcaYay.MENU), (v, vel, s) -> {
            invalidate();
            if (s && mKapaniyor) kaldir();
        });
        mVurguY = new LoxySpringValue(0f, ParcaYay.uygun(context, ParcaYay.SECIM), (v, vel, s) -> invalidate());
        mVurgu = new LoxySpringValue(0f, ParcaYay.uygun(context, ParcaYay.SATIR), (v, vel, s) -> invalidate());
        mGecis = new LoxySpringValue(1f, ParcaYay.uygun(context, ParcaYay.MENU), (v, vel, s) -> {
            invalidate();
            invalidateOutline();
            // snapTo(0) at a level change also reports "settled": clear the old level only at the end
            if (s && v > 0.99f) {
                mEskiOgeler.clear();
                mEskiSatirlar.clear();
                mEskiSemboller.clear();
                mEskiKart.setEmpty();
            }
        });
        camSekli();
        setClickable(true);
        setFocusable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        // Apple's functional layer is glass by default (Anayasa Madde 71, LOXY_SIVI_CAM_YERLERI D1)
        ParcaCam.varsayilan(this, () -> true);
    }

    // ------------------------------------------------------------------ API

    /**
     * Shows a menu growing out of [kaynak] inside [kok] (a full-screen container: the activity's content frame or
     * the overlay of a system window). Returns the menu; it removes itself when closed.
     */
    public static ParcaMenu goster(View kaynak, ViewGroup kok, List<Oge> ogeler, List<UstEylem> ust, boolean cam) {
        ParcaMenu m = new ParcaMenu(kok.getContext());
        m.mOgeler.addAll(ogeler);
        if (ust != null) m.mUst.addAll(ust);
        m.setLiquidGlass(cam);
        m.mKaynakView = kaynak;
        m.mKok = kok;
        kok.addView(m, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        m.post(m::ac);
        return m;
    }

    public void setKoyu(Boolean k) {
        mKoyuZorla = k;
        invalidate();
    }

    /** For previews: lays the menu out at [kaynak] (in this view's coordinates) and shows it fully open. */
    public void onizleme(RectF kaynak, List<Oge> ogeler, List<UstEylem> ust) {
        mOgeler.clear();
        mOgeler.addAll(ogeler);
        mYigin.clear();
        mEskiKart.setEmpty();
        mUst.clear();
        if (ust != null) mUst.addAll(ust);
        mKaynak.set(kaynak);
        mKaynakYaricap = kaynak.height() / 2f;
        mOnizleme = true;
        yerlestir();
        if (!mKapaniyor) mAcilma.snapTo(1f);
    }

    /**
     * In a picture ({@link ParcaResim}), after {@link #onizleme}: the menu opened by [acilma] (0 = the button, 1 = the
     * card, beyond it while the spring swings). The card's place goes to [kart], its corner comes back: the picture
     * paints the glass there first.
     */
    public float resimde(float acilma, RectF kart) {
        mAcilma.snapTo(acilma);
        return simdikiKart(kart);
    }

    private void mOnizlemeAc() {
        mAcilma.animateTo(1f);
    }

    /** [kapanirken] runs as the menu starts closing, [kapaninca] once it has been removed (either may be null). */
    public ParcaMenu kapanis(Runnable kapanirken, Runnable kapaninca) {
        mKapanirken = kapanirken;
        mKapaninca = kapaninca;
        return this;
    }

    public void kapat() {
        if (mKapaniyor) return;
        mKapaniyor = true;
        if (mKapanirken != null && !mOnizleme) mKapanirken.run();
        mVurgu.animateTo(0f);
        mAcilma.animateTo(0f);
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
            float l = a[0] - b[0];
            float t = a[1] - b[1];
            mKaynak.set(l, t, l + mKaynakView.getWidth(), t + mKaynakView.getHeight());
            mKaynakYaricap = Math.min(mKaynak.width(), mKaynak.height()) / 2f;
        }
        yerlestir();
        mAcilma.snapTo(0f);
        mAcilma.animateTo(1f);
        setFocusableInTouchMode(true);
        requestFocus();
        performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
        sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
    }

    private boolean ustVar() {
        return !mUst.isEmpty() && mYigin.isEmpty();
    }

    /** Whether a group band sits above row [i] of [l]. */
    private static boolean bantli(List<Oge> l, int i, boolean ustVar) {
        Oge o = l.get(i);
        return (o.grupBasi && i > 0) || (i == 0 && ustVar) || (i > 0 && l.get(i - 1).geri);
    }

    private void yerlestir() {
        yerlestir(null);
    }

    /**
     * Places the card next to its source: below if it fits, else above; aligned to the source's nearer edge. With
     * [sabit] (a submenu opening) the card keeps that top-left corner, moved only to stay on screen.
     */
    private void yerlestir(RectF sabit) {
        float d = mDensity;
        float w = GENISLIK_DP * d;
        float h = 0f;
        boolean ustVar = ustVar();
        if (ustVar) h += UST_SATIR_DP * d;
        for (int i = 0; i < mOgeler.size(); i++) {
            Oge o = mOgeler.get(i);
            if (bantli(mOgeler, i, ustVar)) h += GRUP_BOSLUK_DP * d;
            h += (o.alt != null ? ALTLI_SATIR_DP : SATIR_DP) * d;
        }
        float W = getWidth() > 0 ? getWidth() : 1080f;
        float H = getHeight() > 0 ? getHeight() : 2000f;
        float kenar = 16 * d;
        boolean sagda = mKaynak.centerX() > W / 2f;
        float left = sagda ? mKaynak.right - w : mKaynak.left;
        left = Math.max(kenar, Math.min(W - kenar - w, left));
        float top = mKaynak.bottom + 8 * d;
        if (top + h > H - kenar) top = Math.max(kenar, mKaynak.top - 8 * d - h);
        if (sabit != null) {
            left = Math.max(kenar, Math.min(W - kenar - w, sabit.left));
            top = Math.max(kenar, Math.min(H - kenar - h, sabit.top));
        }
        mKart.set(left, top, left + w, top + h);
        // rows
        mSatirlar.clear();
        mSemboller.clear();
        mUstKutular.clear();
        mUstSemboller.clear();
        float y = top;
        if (ustVar) {
            float iw = w / mUst.size();
            for (int i = 0; i < mUst.size(); i++) {
                mUstKutular.add(new RectF(left + iw * i, y, left + iw * (i + 1), y + UST_SATIR_DP * d));
                mUstSemboller.add(ParcaSembol.of(mUst.get(i).sembol, ParcaSembol.Agirlik.ORTA));
            }
            y += UST_SATIR_DP * d;
        }
        for (int i = 0; i < mOgeler.size(); i++) {
            Oge o = mOgeler.get(i);
            if (bantli(mOgeler, i, ustVar)) y += GRUP_BOSLUK_DP * d;
            float rh = (o.alt != null ? ALTLI_SATIR_DP : SATIR_DP) * d;
            mSatirlar.add(new RectF(left, y, left + w, y + rh));
            mSemboller.add(o.sembol >= 0 ? ParcaSembol.of(o.sembol, ParcaSembol.Agirlik.ORTA) : null);
            y += rh;
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        if (!mOgeler.isEmpty()) yerlestir();
    }

    // ------------------------------------------------------------------ drawing

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    /** The card where the opening spring has it now (the button's capsule stretching into the card); its corner. */
    private float simdikiKart(RectF out) {
        float a = Math.max(0f, mAcilma.value());
        float t = Math.min(1.04f, a);
        RectF hedef = mKart;
        if (!mEskiKart.isEmpty()) {
            float g = Math.max(0f, Math.min(1.05f, mGecis.value()));
            mHedef.set(lerp(mEskiKart.left, mKart.left, g), lerp(mEskiKart.top, mKart.top, g),
                    lerp(mEskiKart.right, mKart.right, g), lerp(mEskiKart.bottom, mKart.bottom, g));
            hedef = mHedef;
        }
        out.set(lerp(mKaynak.left, hedef.left, t), lerp(mKaynak.top, hedef.top, t),
                lerp(mKaynak.right, hedef.right, t), lerp(mKaynak.bottom, hedef.bottom, t));
        float r = lerp(mKaynakYaricap, KOSE_DP * mDensity, Math.min(1f, t));
        return Math.min(r, Math.min(out.width(), out.height()) / 2f);
    }

    /** The glass shape: the card as it is now. */
    private void camSekli() {
        setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                RectF r = new RectF();
                float k = simdikiKart(r);
                if (r.width() < 1f || r.height() < 1f) {
                    o.setEmpty();
                    return;
                }
                o.setRoundRect(Math.round(r.left), Math.round(r.top), Math.round(r.right), Math.round(r.bottom), k);
            }
        });
    }

    @Override
    protected void onDraw(Canvas c) {
        if (mKart.isEmpty()) return;
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        float a = Math.max(0f, mAcilma.value());
        float r = simdikiKart(mSimdiki);
        boolean cam = ParcaCam.camli(this);
        if (cam) {
            // the system's glass is the card and follows it through the outline
            invalidateOutline();
        } else {
            mPaint.setColor(koyu ? LoxyColors.RAISED_DARK : 0xFFFFFFFF);
            mPaint.setShadowLayer(24 * mDensity, 0, 8 * mDensity, 0x33000000);
            mYol.reset();
            LoxySquircle.addRect(mYol, mSimdiki, r, LoxySquircle.N_CARD);
            c.drawPath(mYol, mPaint);
            mPaint.clearShadowLayer();
        }
        float icerik = Math.max(0f, Math.min(1f, (a - 0.45f) / 0.45f));
        if (icerik <= 0.01f) return;
        c.save();
        mYol.reset();
        LoxySquircle.addRect(mYol, mSimdiki, r, LoxySquircle.N_CARD);
        c.clipPath(mYol);
        float g = mEskiOgeler.isEmpty() ? 1f : Math.max(0f, Math.min(1f, mGecis.value()));
        float kay = 46 * mDensity;
        if (g < 1f) {
            // the level being left slides away (left going in, right coming back) and fades
            icerikCiz(c, mEskiOgeler, mEskiSatirlar, mEskiSemboller, mEskiUstVar, icerik * (1f - g),
                    -mGecisYon * kay * g, false, cam, koyu, ramp);
        }
        icerikCiz(c, mOgeler, mSatirlar, mSemboller, ustVar(), icerik * g, mGecisYon * kay * (1f - g), true, cam,
                koyu, ramp);
        c.restore();
    }

    /** One level's content: group bands, the highlight, the top symbol row (root), the rows; [dx] shifts it. */
    private void icerikCiz(Canvas c, List<Oge> ogeler, List<RectF> satirlar, List<ParcaSembol> semboller,
            boolean ustVar, float icerik, float dx, boolean vurguCiz, boolean cam, boolean koyu,
            LoxyColors.Ramp ramp) {
        if (icerik <= 0.01f || satirlar.isEmpty()) return;
        c.save();
        c.translate(dx, 0f);
        int birincil = ramp.labelPrimary;
        int ikincil = ramp.labelSecondary;
        int kirmizi = LoxyColors.pick(LoxyColors.RED, koyu);
        int bant = cam ? (koyu ? 0x29000000 : 0x14000000) : (koyu ? LoxyColors.CELL_DARK : 0xFFF2F2F7);
        int ayirici = ramp.separator;
        int alpha = Math.round(255 * icerik);
        float kartSol = satirlar.get(0).left;
        float kartSag = satirlar.get(0).right;
        // group bands
        for (int i = 0; i < satirlar.size(); i++) {
            if (bantli(ogeler, i, ustVar)) {
                RectF rr = satirlar.get(i);
                mPaint.setColor(bant);
                mPaint.setAlpha(Math.round(((bant >>> 24) & 0xFF) * icerik));
                c.drawRect(kartSol - Math.abs(dx), rr.top - GRUP_BOSLUK_DP * mDensity, kartSag + Math.abs(dx), rr.top,
                        mPaint);
            }
        }
        // highlight
        float v = Math.max(0f, Math.min(1f, mVurgu.value()));
        if (vurguCiz && v > 0.01f && mBasilan >= 0 && mBasilan < satirlar.size()) {
            RectF hr = new RectF(satirlar.get(mBasilan));
            float cy = mVurguY.value();
            float hh = hr.height();
            hr.set(kartSol + 6 * mDensity, cy - hh / 2f + 2 * mDensity, kartSag - 6 * mDensity,
                    cy + hh / 2f - 2 * mDensity);
            if (cam) {
                mPaint.setColor((Math.round(255 * 0.16f * v) << 24) | 0x00FFFFFF);
                LoxySquircle.draw(c, hr, hr.height() / 2f, mPaint);
            } else {
                mPaint.setColor(ramp.pressed);
                mPaint.setAlpha(Math.round(mPaint.getAlpha() * v));
                LoxySquircle.draw(c, hr, hr.height() / 2f, mPaint);
            }
        }
        // top symbol row (only at the root level)
        if (ustVar) {
            for (int i = 0; i < mUstKutular.size(); i++) {
                RectF k = mUstKutular.get(i);
                ParcaSembol s = mUstSemboller.get(i);
                int gg = Math.round(22 * mDensity);
                s.setBounds(Math.round(k.centerX() - gg / 2f), Math.round(k.top + 14 * mDensity),
                        Math.round(k.centerX() + gg / 2f), Math.round(k.top + 14 * mDensity) + gg);
                s.setTint(birincil);
                s.setAlpha(alpha);
                s.draw(c);
                mUstYazi.setColor(birincil);
                mUstYazi.setAlpha(alpha);
                c.drawText(mUst.get(i).yazi, k.centerX(), k.top + 56 * mDensity, mUstYazi);
                if (i > 0) {
                    mPaint.setColor(ayirici);
                    mPaint.setAlpha(Math.round(((ayirici >>> 24) & 0xFF) * icerik));
                    c.drawRect(k.left - 0.5f * mDensity, k.top + 14 * mDensity, k.left + 0.5f * mDensity,
                            k.bottom - 14 * mDensity, mPaint);
                }
            }
        }
        // rows
        boolean r2l = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        for (int i = 0; i < satirlar.size(); i++) {
            RectF rr = satirlar.get(i);
            Oge o = ogeler.get(i);
            int renk = o.yikici ? kirmizi : birincil;
            float x = 16 * mDensity;
            float cy = rr.centerY();
            float lead = 26 * mDensity;
            if (o.geri) {
                // the submenu's header: a back chevron and the parent's title in semibold
                int gg = Math.round(14 * mDensity);
                float gx = r2l ? rr.right - x - gg : rr.left + x + 2 * mDensity;
                mOk.setBounds(Math.round(gx), Math.round(cy - gg / 2f), Math.round(gx) + gg, Math.round(cy + gg / 2f));
                mOk.setTint(ParcaVurgu.renk(getContext()));
                mOk.setAlpha(alpha);
                mOk.setDonme(r2l ? 0f : 180f);
                mOk.draw(c);
                mBaslik.setTypeface(ParcaYazi.yuz(600));
                mBaslik.setColor(birincil);
                mBaslik.setAlpha(alpha);
                mBaslik.setTextAlign(r2l ? Paint.Align.RIGHT : Paint.Align.LEFT);
                float tx = x + lead + 8 * mDensity;
                String b = TextUtils.ellipsize(o.baslik, mBaslik, rr.width() - tx - 16 * mDensity,
                        TextUtils.TruncateAt.END).toString();
                c.drawText(b, r2l ? rr.right - tx : rr.left + tx, ParcaYazi.ortaTaban(mBaslik, cy), mBaslik);
                mBaslik.setTypeface(ParcaYazi.yuz(ParcaYazi.Stil.GOVDE.agirlik));
                continue;
            }
            // leading: check for the selected row, else its symbol
            if (o.secili) {
                int gg = Math.round(15 * mDensity);
                float gx = r2l ? rr.right - x - gg : rr.left + x;
                mOnay.setBounds(Math.round(gx), Math.round(cy - gg / 2f), Math.round(gx) + gg,
                        Math.round(cy + gg / 2f));
                mOnay.setTint(renk);
                mOnay.setAlpha(alpha);
                mOnay.draw(c);
            } else if (semboller.get(i) != null) {
                ParcaSembol s = semboller.get(i);
                int gg = Math.round(20 * mDensity);
                float gx = r2l ? rr.right - x - gg : rr.left + x;
                s.setBounds(Math.round(gx), Math.round(cy - gg / 2f), Math.round(gx) + gg, Math.round(cy + gg / 2f));
                s.setTint(renk);
                s.setAlpha(alpha);
                s.draw(c);
            }
            float tx = x + lead + 8 * mDensity;
            float sag = 16 * mDensity + (o.altMenu ? 20 * mDensity : 0f);
            float avail = rr.width() - tx - sag;
            mBaslik.setColor(renk);
            mBaslik.setAlpha(alpha);
            mBaslik.setTextAlign(r2l ? Paint.Align.RIGHT : Paint.Align.LEFT);
            String b = TextUtils.ellipsize(o.baslik, mBaslik, avail, TextUtils.TruncateAt.END).toString();
            float bx = r2l ? rr.right - tx : rr.left + tx;
            if (o.alt != null) {
                c.drawText(b, bx, cy - 3 * mDensity, mBaslik);
                mAlt.setColor(ikincil);
                mAlt.setAlpha(alpha);
                mAlt.setTextAlign(r2l ? Paint.Align.RIGHT : Paint.Align.LEFT);
                c.drawText(TextUtils.ellipsize(o.alt, mAlt, avail, TextUtils.TruncateAt.END).toString(), bx,
                        cy + 15 * mDensity, mAlt);
            } else {
                c.drawText(b, bx, ParcaYazi.ortaTaban(mBaslik, cy), mBaslik);
            }
            if (o.altMenu) {
                int gg = Math.round(13 * mDensity);
                float gx = r2l ? rr.left + 16 * mDensity : rr.right - 16 * mDensity - gg;
                mOk.setBounds(Math.round(gx), Math.round(cy - gg / 2f), Math.round(gx) + gg, Math.round(cy + gg / 2f));
                mOk.setTint(ramp.labelTertiary);
                mOk.setAlpha(alpha);
                mOk.setDonme(r2l ? 180f : 0f);
                mOk.draw(c);
            }
            // hairlines between rows of one group
            if (i + 1 < satirlar.size() && !bantli(ogeler, i + 1, ustVar)) {
                mPaint.setColor(ayirici);
                mPaint.setAlpha(Math.round(((ayirici >>> 24) & 0xFF) * icerik));
                float hl = Math.max(1f, 0.5f * mDensity);
                c.drawRect(r2l ? rr.left : rr.left + tx, rr.bottom - hl, r2l ? rr.right - tx : rr.right, rr.bottom,
                        mPaint);
            }
        }
        c.restore();
    }

    // ------------------------------------------------------------------ submenu levels

    /** Opens [o]'s submenu in place: a header row (back) and its rows; the card resizes on the menu spring. */
    private void altMenuAc(Oge o) {
        List<Oge> l = new ArrayList<>();
        Oge bas = new Oge(o.baslik);
        bas.geri = true;
        l.add(bas);
        l.addAll(o.altOgeler);
        mYigin.add(new ArrayList<>(mOgeler));
        seviyeDegis(l, 1f);
        announceForAccessibility(o.baslik);
    }

    /** Back to the level above (false at the root). */
    public boolean geriGit() {
        if (mYigin.isEmpty()) return false;
        List<Oge> onceki = mYigin.remove(mYigin.size() - 1);
        seviyeDegis(onceki, -1f);
        return true;
    }

    private void seviyeDegis(List<Oge> yeni, float yon) {
        mEskiUstVar = ustVar();
        mEskiOgeler.clear();
        mEskiOgeler.addAll(mOgeler);
        mEskiSatirlar.clear();
        for (RectF rr : mSatirlar) mEskiSatirlar.add(new RectF(rr));
        mEskiSemboller.clear();
        mEskiSemboller.addAll(mSemboller);
        RectF simdi = new RectF();
        simdikiKart(simdi);
        mOgeler.clear();
        mOgeler.addAll(yeni);
        // the old card as it is now, so the new level starts from what is on screen
        mEskiKart.set(simdi);
        yerlestir(simdi);
        mGecisYon = yon;
        mGecis.snapTo(0f);
        mGecis.animateTo(1f);
        mBasilan = -1;
        mVurgu.snapTo(0f);
        invalidate();
        invalidateOutline();
    }

    // ------------------------------------------------------------------ input

    private int satir(float x, float y) {
        if (!mKart.contains(x, y)) return -1;
        for (int i = 0; i < mSatirlar.size(); i++) if (mSatirlar.get(i).contains(x, y)) return i;
        return -1;
    }

    private int ust(float x, float y) {
        for (int i = 0; i < mUstKutular.size(); i++) if (mUstKutular.get(i).contains(x, y)) return i;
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
                    kapat();
                    return true;
                }
                vurgula(satir(x, y), false);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (mKart.contains(x, y)) vurgula(satir(x, y), true);
                else vurgula(-1, false);
                return true;
            case MotionEvent.ACTION_UP: {
                int u = ust(x, y);
                int i = satir(x, y);
                if (u >= 0) {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    if (mUst.get(u).eylem != null) mUst.get(u).eylem.run();
                    kapat();
                } else if (i >= 0) {
                    Oge o = mOgeler.get(i);
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    if (o.geri) {
                        geriGit();
                    } else if (o.altOgeler != null && !o.altOgeler.isEmpty()) {
                        altMenuAc(o);
                    } else {
                        if (o.eylem != null) o.eylem.run();
                        if (!o.altMenu) kapat();
                    }
                }
                vurgula(-1, false);
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                vurgula(-1, false);
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        if (e.getKeyCode() == android.view.KeyEvent.KEYCODE_BACK) {
            if (e.getAction() == android.view.KeyEvent.ACTION_UP && !mKapaniyor) {
                if (!geriGit()) kapat();
            }
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    private void vurgula(int i, boolean surukle) {
        if (i == mBasilan) return;
        if (i >= 0) {
            float cy = mSatirlar.get(i).centerY();
            if (mBasilan < 0) mVurguY.snapTo(cy);
            else mVurguY.animateTo(cy);
            mVurgu.animateTo(1f);
            if (surukle) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        } else {
            mVurgu.animateTo(0f);
        }
        mBasilan = i;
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
        if (mKapaninca != null) mKapaninca.run();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
    }

    @Override
    protected void onDetachedFromWindow() {
        mAcilma.stop();
        mGecis.stop();
        mVurgu.stop();
        mVurguY.stop();
        super.onDetachedFromWindow();
    }
}
