/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;

/**
 * The first page of Settings around its rows: the big title and the board of live tiles above them ({@link #ust}), the
 * glass search field with the arrange button and the "add a tile" sheet over them ({@link #alt}). The host puts both on
 * its page, scrolls the first with its own rows and keeps the second over everything.
 */
public final class ParcaPanoEkrani {

    /** What the host does. */
    public interface Ev {
        /** The rows must be able to scroll this far above the bottom edge, px. */
        void altBosluk(int px);

        /** The text of the search field changed ("" = not searching); only when the page searches itself. */
        default void ara(String metin) {
        }

        /** Arranging began or ended. */
        default void duzenleme(boolean acik) {
        }
    }

    private static final float YAN = 16f;
    private static final float CUBUK = 88f;

    private final Context mContext;
    private final float d;
    private final ParcaAyarKutulari mKaynak;
    private final Ev mEv;
    private final LinearLayout mUst;
    private final Alt mAlt;
    private final TextView mBaslik;
    private final ParcaPano mPano;
    private final LinearLayout mCubuk;
    private final AramaYeri mAramaYeri;
    private final ParcaAramaAlani mArama;
    private final ParcaAltSayfa mSayfa;
    private final LoxySpringValue mCubukYeri;
    private int mAltPay;
    private boolean mDuzen;

    /**
     * [ust] is the space above the title in dp: the top of the page is for looking, not for touching (a third of the
     * screen with the title and the status bar).
     */
    public ParcaPanoEkrani(Context c, ParcaAyarKutulari kaynak, boolean koyu, float ust, String duzen, Ev ev) {
        mContext = c;
        mKaynak = kaynak;
        mEv = ev;
        d = c.getResources().getDisplayMetrics().density;
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);

        mPano = new ParcaPano(c, kaynak);
        mPano.koyu(koyu);
        mPano.duzen(duzen);
        kaynak.ekran(this);
        mBaslik = ParcaYazi.uygula(new TextView(c), ParcaYazi.Stil.BUYUK_BASLIK);
        mBaslik.setText("Ayarlar");
        mBaslik.setTextColor(ramp.labelPrimary);
        mBaslik.setAccessibilityHeading(true);
        mUst = new LinearLayout(c);
        mUst.setOrientation(LinearLayout.VERTICAL);
        mUst.setClipChildren(false);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
        bp.setMargins(px(26f), px(ust), px(26f), px(18f));
        mUst.addView(mBaslik, bp);
        mUst.addView(mPano, new LinearLayout.LayoutParams(-1, -2));

        mAlt = new Alt(c, ramp.groupedBackground);
        mCubuk = new LinearLayout(c);
        mCubuk.setGravity(Gravity.CENTER_VERTICAL);
        mCubuk.setClipChildren(false);
        mCubuk.setClipToPadding(false);
        cubukPayi(0);
        mArama = new ParcaAramaAlani(c).boy(56f).koyu(koyu).yerTutucu("Ayarlarda ara").klavyeyleKay(true);
        mArama.dinleyici(new ParcaAramaAlani.Dinleyici() {
            @Override
            public void metinDegisti(String metin, java.util.List<String> jetonlar) {
                mEv.ara(metin);
            }

            @Override
            public void vazgecildi() {
                mEv.ara("");
            }
        });
        mAramaYeri = new AramaYeri(c);
        mAramaYeri.addView(mArama, new FrameLayout.LayoutParams(-1, -2));
        FrameLayout yuva = new FrameLayout(c);
        yuva.setClipChildren(false);
        yuva.addView(mAramaYeri, new FrameLayout.LayoutParams(-1, -2));
        mCubuk.addView(yuva, new LinearLayout.LayoutParams(0, -2, 1f));
        ParcaDugme duzenle = new ParcaDugme(c).tur(ParcaDugme.Tur.DAIRE).boy(ParcaDugme.Boy.COK_BUYUK)
                .sembol(ParcaSembol.AYARLAR_KAYDIRICI).aciklama("Kutuları düzenle").koyu(koyu);
        duzenle.setOnClickListener(v -> mPano.duzenle(true));
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(-2, -2);
        mCubuk.addView(duzenle, dp);
        mAlt.addView(mCubuk, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        mSayfa = new ParcaAltSayfa(c);
        mSayfa.duraklar(0.40f, 0.62f).yuzen(true).koyu(koyu).ekranKosesi(px(38f));
        mSayfa.addView(mPano.eklemeSayfasi(() -> mPano.duzenle(false)), new FrameLayout.LayoutParams(-1, -1));
        mSayfa.setDinleyici(new ParcaAltSayfa.Dinleyici() {
            @Override
            public void konum(ParcaAltSayfa s, float yukseklik, float oran) {
                bosluk(yukseklik);
            }

            @Override
            public void kapandi(ParcaAltSayfa s) {
                mPano.duzenle(false);
            }
        });
        mAlt.addView(mSayfa, new FrameLayout.LayoutParams(-1, -1));

        // the bar goes down while arranging
        mCubukYeri = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SNAPPY), (v, vel, s) -> {
            mCubuk.setTranslationY(v * (mCubuk.getHeight() + mAltPay));
            mAlt.golge(1f - v);
        });
    }

    /** The bar's ends stand on the cards' edges: the field keeps 4 dp around itself and the button 8. */
    private void cubukPayi(int alt) {
        mCubuk.setPaddingRelative(px(YAN - 4f), 0, px(YAN - 8f), alt + px(6f));
    }

    private int px(float v) {
        return Math.round(v * d);
    }

    /** Title and board: scrolls with the host's rows, above them. */
    public View ust() {
        return mUst;
    }

    /** Search bar and sheet: over the whole page. */
    public FrameLayout alt() {
        return mAlt;
    }

    public ParcaPano pano() {
        return mPano;
    }

    public ParcaAramaAlani arama() {
        return mArama;
    }

    /**
     * The host has a search page of its own: the field is then only the way to it, a tap anywhere on it calls the
     * click listener of the returned view.
     */
    public View aramaDugmesi() {
        mAramaYeri.mYalnizDugme = true;
        mArama.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        mAramaYeri.setContentDescription("Ayarlarda ara");
        return mAramaYeri;
    }

    /** The gesture bar's height, px. */
    public void altPay(int pay) {
        if (pay == mAltPay && mCubuk.getPaddingBottom() == pay + px(6f)) return;
        mAltPay = pay;
        cubukPayi(pay);
        mAlt.pay(pay);
        bosluk(0f);
    }

    /** The status bar's height, px: rows scrolled under it fade into the page. */
    public void ustPay(int pay) {
        mAlt.tepe(pay);
    }

    private void bosluk(float sayfa) {
        mEv.altBosluk(Math.round(Math.max(mAltPay + CUBUK * d, sayfa + 20f * d)));
    }

    /** The page is on screen: the tiles follow the phone. */
    public void basla() {
        mKaynak.basla(mPano);
    }

    public void dur() {
        mKaynak.dur();
    }

    public boolean duzenleniyor() {
        return mDuzen;
    }

    /** Back: ends arranging (true) or leaves it to the host. */
    public boolean geri() {
        if (!mDuzen) return false;
        mPano.duzenle(false);
        return true;
    }

    /** From the board. */
    void duzenleme(boolean acik) {
        if (acik == mDuzen) return;
        mDuzen = acik;
        mBaslik.setText(acik ? "Kutular" : "Ayarlar");
        mCubukYeri.animateTo(acik ? 1f : 0f);
        if (acik) {
            mSayfa.ac(0);
        } else {
            mSayfa.kapat();
        }
        mEv.duzenleme(acik);
    }

    /** The rows fade into the page under the bar and under the status bar, so that both stay readable on them. */
    private static final class Alt extends FrameLayout {
        private final Paint mP = new Paint();
        private final Paint mTepeP = new Paint();
        private int mTepe;
        private final int mRenk;
        private float mGolge = 1f;
        private int mPay;
        private int mBoy;

        Alt(Context c, int renk) {
            super(c);
            mRenk = renk & 0x00FFFFFF;
            setClipChildren(false);
            setWillNotDraw(false);
        }

        void golge(float k) {
            mGolge = Math.max(0f, Math.min(1f, k));
            invalidate();
        }

        void pay(int p) {
            mPay = p;
            mBoy = 0;
            invalidate();
        }

        void tepe(int p) {
            if (p == mTepe) return;
            mTepe = p;
            float boy = p + 16f * getResources().getDisplayMetrics().density;
            mTepeP.setShader(p <= 0 ? null : new LinearGradient(0, 0, 0, boy, new int[] {0xF2000000 | mRenk,
                    0xE0000000 | mRenk, mRenk}, new float[] {0f, p / boy, 1f}, Shader.TileMode.CLAMP));
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            if (mTepe > 0) {
                c.drawRect(0, 0, getWidth(), mTepe + 16f * getResources().getDisplayMetrics().density, mTepeP);
            }
            int h = getHeight();
            if (h == 0 || mGolge <= 0f) return;
            float boy = mPay + 116f * getResources().getDisplayMetrics().density;
            if (mBoy != h) {
                mBoy = h;
                mP.setShader(new LinearGradient(0, h - boy, 0, h, new int[] {mRenk, 0xDC000000 | mRenk,
                        0xF7000000 | mRenk}, new float[] {0f, 0.42f, 1f}, Shader.TileMode.CLAMP));
            }
            mP.setAlpha(Math.round(255 * mGolge));
            c.drawRect(0, h - boy, getWidth(), h, mP);
        }
    }

    /** Holds the search field; as a button it takes every touch itself and gives in under the finger. */
    private static final class AramaYeri extends FrameLayout {
        private boolean mYalnizDugme;
        private final LoxySpringValue mBasili;

        AramaYeri(Context c) {
            super(c);
            setClipChildren(false);
            mBasili = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.BASMA), (v, vel, s) -> {
                setScaleX(1f - 0.03f * v);
                setScaleY(1f - 0.03f * v);
            });
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent e) {
            return mYalnizDugme;
        }

        @Override
        public void setPressed(boolean p) {
            super.setPressed(p);
            if (mYalnizDugme && mBasili != null) mBasili.animateTo(p ? 1f : 0f);
        }

        /** The press is the field's own movement, not a state of its children. */
        @Override
        protected void dispatchSetPressed(boolean p) {
        }
    }
}
