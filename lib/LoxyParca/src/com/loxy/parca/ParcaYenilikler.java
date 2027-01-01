/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;

import java.util.ArrayList;
import java.util.List;

/**
 * "What's new" page (item 159.5, "\"Yenilikler\" ve izin isteği sayfaları"): the page an app shows once after an
 * update — a large title, a few features each with a coloured symbol, a title and a line, and one button at the
 * bottom.
 *
 * <p>The title comes first, then the feature rows rise into place one after another on springs (each symbol
 * swelling in and playing its own animation), then the button. {@link #gosterilmeli} / {@link #gosterildi} keep
 * track of which version's page the user has already seen, so it really shows only once.
 */
public class ParcaYenilikler extends LinearLayout {

    private static final String TERCIH = "loxy_yenilikler";

    private final float d;
    private final TextView mBaslik;
    private final TextView mAlt;
    private final LinearLayout mListe;
    private final ParcaDugme mDugme;
    private final List<View> mSatirlar = new ArrayList<>();
    private final List<LoxySpringValue> mGirisler = new ArrayList<>();
    private final LoxySpringValue mBaslikGiris;
    private Boolean mKoyu;

    public ParcaYenilikler(Context c) {
        this(c, null);
    }

    public ParcaYenilikler(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        setOrientation(VERTICAL);
        int yatay = Math.round(28 * d);
        setPadding(yatay, Math.round(44 * d), yatay, Math.round(24 * d));
        mBaslik = new TextView(c);
        ParcaYazi.uygula(mBaslik, ParcaYazi.Stil.BUYUK_BASLIK);
        mBaslik.setGravity(Gravity.CENTER);
        addView(mBaslik, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        mAlt = new TextView(c);
        ParcaYazi.uygula(mAlt, ParcaYazi.Stil.ALT_BASLIK);
        mAlt.setGravity(Gravity.CENTER);
        mAlt.setVisibility(GONE);
        LayoutParams al = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        al.topMargin = Math.round(6 * d);
        addView(mAlt, al);
        mListe = new LinearLayout(c);
        mListe.setOrientation(VERTICAL);
        LayoutParams ll = new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f);
        ll.topMargin = Math.round(36 * d);
        addView(mListe, ll);
        mDugme = new ParcaDugme(c).tur(ParcaDugme.Tur.BIRINCIL).boy(ParcaDugme.Boy.BUYUK).yazi("Devam")
                .tamGenislik(true);
        LayoutParams dl = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        dl.topMargin = Math.round(20 * d);
        addView(mDugme, dl);
        mBaslikGiris = new LoxySpringValue(1f, ParcaYay.uygun(c, ParcaYay.APPLE_SMOOTH), (v, h, s) -> {
            float k = Math.max(0f, Math.min(1f, v));
            mBaslik.setAlpha(k);
            mBaslik.setTranslationY((1f - k) * 18 * d);
            mAlt.setAlpha(k);
            mAlt.setTranslationY((1f - k) * 18 * d);
            float b = Math.max(0f, Math.min(1f, (v - 0.5f) / 0.5f));
            mDugme.setAlpha(b);
        });
        renkleriUygula();
    }

    // ------------------------------------------------------------------ API (chainable)

    public ParcaYenilikler baslik(CharSequence b) {
        mBaslik.setText(b);
        return this;
    }

    public ParcaYenilikler altBaslik(CharSequence a) {
        mAlt.setText(a);
        mAlt.setVisibility(a == null ? GONE : VISIBLE);
        return this;
    }

    /** One feature: a symbol in [renk], a title and a line. */
    public ParcaYenilikler ozellik(int sembol, int[] renk, String baslik, String aciklama) {
        Satir s = new Satir(getContext(), sembol, renk, baslik, aciklama);
        LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Math.round(24 * d);
        mListe.addView(s, lp);
        mSatirlar.add(s);
        final Satir ss = s;
        LoxySpringValue g = new LoxySpringValue(1f, ParcaYay.uygun(getContext(), ParcaYay.APPLE_SMOOTH),
                (v, h, st) -> {
                    float k = Math.max(0f, Math.min(1f, v));
                    ss.setAlpha(k);
                    ss.setTranslationY((1f - k) * 26 * d);
                });
        mGirisler.add(g);
        return this;
    }

    /** The button's label and action (default "Devam", no action). */
    public ParcaYenilikler dugme(String yazi, Runnable eylem) {
        mDugme.yazi(yazi);
        mDugme.setOnClickListener(v -> {
            if (eylem != null) eylem.run();
        });
        return this;
    }

    public ParcaYenilikler koyu(Boolean k) {
        mKoyu = k;
        mDugme.koyu(k);
        renkleriUygula();
        for (View v : mSatirlar) ((Satir) v).koyu(k);
        return this;
    }

    /** Plays the entrance: title, then each row a beat after the last, then the button. */
    public void oynat() {
        mBaslikGiris.snapTo(0f);
        mBaslikGiris.animateTo(1f);
        for (int i = 0; i < mGirisler.size(); i++) {
            LoxySpringValue g = mGirisler.get(i);
            g.snapTo(0f);
            Satir s = (Satir) mSatirlar.get(i);
            postOnAnimationDelayed(() -> {
                g.animateTo(1f);
                s.sembolOynat();
            }, 140L + 90L * i);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!ParcaYay.hareketAzalt(getContext())) oynat();
    }

    // ------------------------------------------------------------------ once per version

    /** Whether the page for [surum] has not been seen yet. */
    public static boolean gosterilmeli(Context c, String surum) {
        return !tercih(c).getBoolean(surum, false);
    }

    /** Marks the page for [surum] as seen. */
    public static void gosterildi(Context c, String surum) {
        tercih(c).edit().putBoolean(surum, true).apply();
    }

    private static SharedPreferences tercih(Context c) {
        return c.getApplicationContext().getSharedPreferences(TERCIH, Context.MODE_PRIVATE);
    }

    private boolean koyu() {
        if (mKoyu != null) return mKoyu;
        int m = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return m == Configuration.UI_MODE_NIGHT_YES;
    }

    private void renkleriUygula() {
        LoxyColors.Ramp r = LoxyColors.ramp(koyu());
        mBaslik.setTextColor(r.labelPrimary);
        mAlt.setTextColor(r.labelSecondary);
    }

    // ------------------------------------------------------------------ one row

    private static final class Satir extends LinearLayout {
        private final SembolKutusu mSembol;
        private final TextView mB;
        private final TextView mA;

        Satir(Context c, int sembol, int[] renk, String baslik, String aciklama) {
            super(c);
            float d = getResources().getDisplayMetrics().density;
            setOrientation(HORIZONTAL);
            setGravity(Gravity.TOP);
            mSembol = new SembolKutusu(c, sembol, renk);
            LayoutParams sl = new LayoutParams(Math.round(44 * d), Math.round(44 * d));
            sl.rightMargin = Math.round(16 * d);
            sl.setMarginEnd(Math.round(16 * d));
            addView(mSembol, sl);
            LinearLayout yazi = new LinearLayout(c);
            yazi.setOrientation(VERTICAL);
            mB = new TextView(c);
            ParcaYazi.uygula(mB, ParcaYazi.Stil.GOVDE_KALIN);
            mB.setText(baslik);
            mA = new TextView(c);
            ParcaYazi.uygula(mA, ParcaYazi.Stil.ALT_BASLIK);
            mA.setLineSpacing(2 * d, 1f);
            mA.setText(aciklama);
            LayoutParams al = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            al.topMargin = Math.round(3 * d);
            yazi.addView(mB);
            yazi.addView(mA, al);
            addView(yazi, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
            koyu(null);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
            setContentDescription(baslik + ". " + aciklama);
        }

        void koyu(Boolean k) {
            boolean ko = k != null ? k : (getResources().getConfiguration().uiMode
                    & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
            LoxyColors.Ramp r = LoxyColors.ramp(ko);
            mB.setTextColor(r.labelPrimary);
            mA.setTextColor(r.labelSecondary);
            mSembol.mKoyu = ko;
            mSembol.invalidate();
        }

        void sembolOynat() {
            mSembol.mCizim.oynat(mSembol);
        }
    }

    private static final class SembolKutusu extends View {
        final ParcaSembol mCizim;
        final int[] mRenk;
        boolean mKoyu;

        SembolKutusu(Context c, int sembol, int[] renk) {
            super(c);
            mCizim = ParcaSembol.of(sembol, ParcaSembol.Agirlik.YARI_KALIN);
            mCizim.setCallback(this);
            mRenk = renk;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override
        protected boolean verifyDrawable(android.graphics.drawable.Drawable who) {
            return who == mCizim || super.verifyDrawable(who);
        }

        @Override
        protected void onDraw(Canvas c) {
            mCizim.setTint(LoxyColors.pick(mRenk, mKoyu));
            mCizim.setBounds(0, 0, getWidth(), getHeight());
            mCizim.draw(c);
        }
    }
}
