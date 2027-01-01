/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.res.Configuration;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxyHaptics;
import com.loxy.common.LoxySpringValue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A colour in one row of a page (user, 23 Dec: "iphone gibi renk seçici yap o kullanılsın genelde"): the phone's own
 * choices, white and the system's colours as dots, and at the end the ring of all colours, which opens the whole
 * {@link ParcaRenkPaneli} in place below the row and closes it again.
 */
public final class ParcaRenkSatiri extends LinearLayout {
    public interface Dinleyici {
        /** [deger] paints [renk]; [son] = the finger has let go. */
        void degisti(String deger, int renk, boolean son);
    }

    private static final int[][] RENKLER = {LoxyColors.RED, LoxyColors.ORANGE, LoxyColors.YELLOW, LoxyColors.GREEN,
            LoxyColors.MINT, LoxyColors.CYAN, LoxyColors.BLUE, LoxyColors.INDIGO, LoxyColors.PURPLE, LoxyColors.PINK};
    private static final String[] ADLAR = {"Kırmızı", "Turuncu", "Sarı", "Yeşil", "Nane", "Camgöbeği", "Mavi", "Çivit",
            "Mor", "Pembe"};

    /** dp */
    private static final float CAP = 40f;
    private static final float HUCRE = 50f;

    private final float d;
    private final ParcaRenkNoktasi.Fircalar mFircalar;
    private final HorizontalScrollView mKaydir;
    private final LinearLayout mNoktalar;
    private final List<ParcaRenkDugmesi> mDugmeler = new ArrayList<>();
    private final List<String> mDegerler = new ArrayList<>();
    private final ParcaRenkDugmesi mHepsi;
    private final Acilir mAcilir;
    private final ParcaRenkPaneli mPanel;
    private List<ParcaRenkPaneli.Rol> mRoller = Collections.emptyList();
    private String mDeger = "";
    private int mRenk;
    private Boolean mKoyu;
    private Dinleyici mDinleyici;

    public ParcaRenkSatiri(Context c) {
        this(c, null);
    }

    public ParcaRenkSatiri(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        mFircalar = new ParcaRenkNoktasi.Fircalar(d);
        setOrientation(VERTICAL);
        setClipChildren(false);
        mKaydir = new HorizontalScrollView(c);
        mKaydir.setHorizontalScrollBarEnabled(false);
        mKaydir.setClipToPadding(false);
        mNoktalar = new LinearLayout(c);
        mKaydir.addView(mNoktalar);
        addView(mKaydir, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        mHepsi = new ParcaRenkDugmesi(c, CAP, mFircalar, this::koyu);
        mHepsi.tayf(0);
        mHepsi.setContentDescription("Bütün renkler");
        mHepsi.setOnClickListener(v -> {
            LoxyHaptics.tick(v);
            degistir();
        });
        mPanel = new ParcaRenkPaneli(c);
        mPanel.dinleyici((p, deger, renk, son) -> {
            al(deger, renk);
            isaretle(true);
            if (mDinleyici != null) mDinleyici.degisti(deger, renk, son);
        });
        mAcilir = new Acilir(c, mPanel);
        addView(mAcilir, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        diz();
    }

    // ------------------------------------------------------------------ API

    public ParcaRenkSatiri dinleyici(Dinleyici l) {
        mDinleyici = l;
        return this;
    }

    /** The phone's own choices, in front of the colours. */
    public ParcaRenkSatiri roller(List<ParcaRenkPaneli.Rol> roller) {
        mRoller = roller;
        diz();
        isaretle(false);
        return this;
    }

    /** px of room left and right of the dots and of the panel; the row itself scrolls to the edges. */
    public ParcaRenkSatiri pay(int px) {
        mKaydir.setPadding(px - Math.round((HUCRE - CAP) / 2f * d), 0, px - Math.round((HUCRE - CAP) / 2f * d), 0);
        mAcilir.setPadding(px, 0, px, 0);
        return this;
    }

    public ParcaRenkSatiri koyu(Boolean k) {
        if (k == null ? mKoyu == null : k.equals(mKoyu)) return this;
        mKoyu = k;
        mPanel.koyu(k);
        diz();
        isaretle(false);
        return this;
    }

    /** Shows [deger], a stored value, which paints [renk]. The listener is not told. */
    public ParcaRenkSatiri deger(String deger, int renk) {
        if (deger.equalsIgnoreCase(mDeger) && renk == mRenk) return this;
        al(deger, renk);
        mPanel.deger(deger, renk | (deger.length() == 9 ? 0 : 0xFF000000));
        isaretle(isLaidOut());
        return this;
    }

    /** Opens or closes the panel with every colour. */
    public void ac(boolean acik) {
        mAcilir.ac(acik);
        mHepsi.setStateDescription(acik ? "Açık" : "Kapalı");
    }

    // ------------------------------------------------------------------

    private void degistir() {
        ac(!mAcilir.acik);
    }

    private boolean koyu() {
        if (mKoyu != null) return mKoyu;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    private void al(String deger, int renk) {
        mDeger = deger;
        mRenk = renk;
    }

    private void diz() {
        mNoktalar.removeAllViews();
        mDugmeler.clear();
        mDegerler.clear();
        for (ParcaRenkPaneli.Rol r : mRoller) ekle(r);
        ekle(new ParcaRenkPaneli.Rol("#FFFFFF", "Beyaz", "Beyaz", 0xFFFFFFFF));
        for (int i = 0; i < RENKLER.length; i++) {
            int renk = LoxyColors.pick(RENKLER[i], koyu());
            ekle(new ParcaRenkPaneli.Rol(ParcaRenkPaneli.hex(renk), ADLAR[i], ADLAR[i], renk));
        }
        mNoktalar.addView(mHepsi, new LayoutParams(Math.round(HUCRE * d), Math.round(HUCRE * d)));
    }

    private void ekle(ParcaRenkPaneli.Rol r) {
        ParcaRenkDugmesi n = new ParcaRenkDugmesi(getContext(), CAP, mFircalar, this::koyu);
        n.rol(r);
        n.setOnClickListener(v -> {
            LoxyHaptics.tick(v);
            al(r.deger, r.renk);
            mPanel.deger(r.deger, r.renk | 0xFF000000);
            isaretle(true);
            if (mDinleyici != null) mDinleyici.degisti(r.deger, r.renk, true);
        });
        mNoktalar.addView(n, new LayoutParams(Math.round(HUCRE * d), Math.round(HUCRE * d)));
        mDugmeler.add(n);
        mDegerler.add(r.deger);
    }

    private void isaretle(boolean yayla) {
        boolean bulundu = false;
        for (int i = 0; i < mDugmeler.size(); i++) {
            boolean bu = mDegerler.get(i).equalsIgnoreCase(mDeger);
            bulundu |= bu;
            mDugmeler.get(i).secili(bu, yayla);
        }
        mHepsi.secili(!bulundu, yayla);
        mHepsi.tayf(bulundu ? 0 : mRenk | 0xFF000000);
    }

    /** Its child comes down out of the row above on a spring and goes back into it. */
    private static final class Acilir extends ViewGroup {
        private final View mIc;
        private final LoxySpringValue mAc;
        private final float mUst;
        boolean acik;

        Acilir(Context c, View ic) {
            super(c);
            mIc = ic;
            mUst = 14f * getResources().getDisplayMetrics().density;
            mAc = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.SATIR), (v, h, s) -> {
                mIc.setAlpha(Math.max(0f, Math.min(1f, v * 1.6f - 0.6f)));
                if (s && !acik) mIc.setVisibility(GONE);
                requestLayout();
            });
            ic.setAlpha(0f);
            ic.setVisibility(GONE);
            addView(ic);
        }

        void ac(boolean a) {
            if (a == acik) return;
            acik = a;
            mIc.setVisibility(VISIBLE);
            mAc.animateTo(a ? 1f : 0f);
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int w = MeasureSpec.getSize(wSpec);
            int h = 0;
            if (mIc.getVisibility() != GONE) {
                mIc.measure(MeasureSpec.makeMeasureSpec(w - getPaddingLeft() - getPaddingRight(), MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                h = Math.round((mIc.getMeasuredHeight() + mUst) * Math.max(0f, mAc.value()));
            }
            setMeasuredDimension(w, h);
        }

        @Override
        protected void onLayout(boolean degisti, int l, int t, int r, int b) {
            if (mIc.getVisibility() == GONE) return;
            int y = b - t - mIc.getMeasuredHeight();
            mIc.layout(getPaddingLeft(), y, getPaddingLeft() + mIc.getMeasuredWidth(), y + mIc.getMeasuredHeight());
        }
    }
}
