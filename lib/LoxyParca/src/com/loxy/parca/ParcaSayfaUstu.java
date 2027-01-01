/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.loxy.common.LoxyColors;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * What a settings page starts with (item 395): one to four live tiles ({@link ParcaKutu}) that show and change the thing
 * the page is about, in the same measures as the board of the first page ({@link ParcaPano}); the lists follow below.
 *
 * <p>Every page is put together from the builders here, so a slider, a switch or a number looks the same on all of them.
 * The tiles know nothing about the phone: whoever builds the page gives real values and does the switching.
 */
public class ParcaSayfaUstu extends ViewGroup {

    private static final float YAN = 16f;
    /** From there to the one line every word of a page starts from: the title, a number, a heading, the rows. */
    private static final float YAZI = 22f;
    private static final float ARA = ParcaPano.ARA;
    /** The large number of {@link #buyukSayi}, for a page on which it moves on. */
    public static final int SAYI = android.R.id.text1;
    /** The words that tell how something is now: under a button of {@link #dugmeler}, at the end of {@link #basliyla}. */
    public static final int DEGER = android.R.id.text2;

    private final float d;
    private final boolean mKoyu;
    private final List<View[]> mSatirlar = new ArrayList<>();
    private final List<Float> mBoylar = new ArrayList<>();
    private float mAra = ARA;

    public ParcaSayfaUstu(Context c, boolean koyu) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        mKoyu = koyu;
        setClipChildren(false);
    }

    /** The space between the lines, dp: large things straight on the page need more of it than tiles. */
    public ParcaSayfaUstu ara(float dp) {
        mAra = dp;
        requestLayout();
        return this;
    }

    /** One line of tiles of the same width, each as high as what is in it (all of them as the highest). */
    public ParcaSayfaUstu satir(View... kutular) {
        return satir(0f, kutular);
    }

    /** One line of tiles of the same width, [boy] dp high; 0 = as high as the highest of them needs. */
    public ParcaSayfaUstu satir(float boy, View... kutular) {
        mSatirlar.add(kutular);
        mBoylar.add(boy);
        for (View v : kutular) addView(v);
        requestLayout();
        return this;
    }

    // ------------------------------------------------------------------ the tiles

    /** A switch with its name and how it is now: a round control that fills with [renk] while it is on. */
    public ParcaKutu dugme(int sembol, int[] renk, String ad, String ayrinti, boolean acik,
            ParcaDenetimKontrolu.Dinleyici l, Runnable ac) {
        ParcaDenetimKontrolu k = new ParcaDenetimKontrolu(getContext()).kartta(true).koyu(mKoyu).baglanti(true)
                .sembol(sembol).ad(ad).ayrinti(ayrinti).renk(LoxyColors.pick(renk, mKoyu)).acik(acik)
                .bicim(ParcaDenetimKontrolu.Bicim.ORTA).govdesiz(true);
        if (l != null) k.dinleyici(l);
        if (ac != null) k.uzunBasinca(ac);
        LinearLayout ic = new LinearLayout(getContext());
        ic.setClipChildren(false);
        ic.setGravity(Gravity.CENTER_VERTICAL);
        ic.addView(k, new LinearLayout.LayoutParams(-1, Math.round(48 * d)));
        // the disc in the corner as far from the side as from above (76 dp high, disc 38), and over the rows' symbols
        ic.setPadding(Math.round(9 * d), 0, Math.round(8 * d), 0);
        return new ParcaKutu(getContext()).koyu(mKoyu).ad(ad).icerik(ic, false).tam(true);
    }

    /** One value on a slider under its name. */
    public ParcaKutu kaydirici(int sembol, int[] renk, String ad, String durum, float deger, ParcaKaydirici.Dinleyici l) {
        return new ParcaKutu(getContext()).koyu(mKoyu).baslik(sembol, renk, ad).durum(durum)
                .icerik(kaydirici(renk, deger, l), false).genis(true);
    }

    private ParcaKaydirici kaydirici(int[] renk, float deger, ParcaKaydirici.Dinleyici l) {
        ParcaKaydirici s = new ParcaKaydirici(getContext());
        s.setKoyu(mKoyu);
        s.setAralik(0f, 1f);
        s.setVurgu(LoxyColors.pick(renk, mKoyu));
        s.setDeger(deger, false);
        if (l != null) s.setDinleyici(l);
        return s;
    }

    /** The thing itself with its switch; under them, when given, what can be done with it (buttons side by side). */
    public ParcaKutu durum(int sembol, int[] renk, String ad, String durum, View sag, View... altta) {
        ParcaKutu k = new ParcaKutu(getContext()).koyu(mKoyu).baslik(sembol, renk, ad).durum(durum).sag(sag);
        if (altta.length == 0) return k;
        LinearLayout ic = new LinearLayout(getContext());
        ic.setClipChildren(false);
        ic.setPadding(0, Math.round(8 * d), 0, 0);
        for (View v : altta) ic.addView(v, new LinearLayout.LayoutParams(0, -2, 1f));
        return k.icerik(ic, false).genis(true);
    }

    /** A switch for the end of a header. */
    public ParcaAnahtar anahtar(boolean acik) {
        ParcaAnahtar a = new ParcaAnahtar(getContext());
        a.setKoyu(mKoyu);
        a.setChecked(acik, false);
        return a;
    }

    /** One value on a slider under its name, and whether the phone may set it by itself. */
    public ParcaKutu kaydirici(int sembol, int[] renk, String ad, String durum, float deger, ParcaKaydirici.Dinleyici l,
            View sag) {
        return kaydirici(sembol, renk, ad, durum, deger, l).sag(sag);
    }

    /** A line of {@link #kaydiricilar}. */
    public static final class Ayar {
        final int sembol;
        final int[] renk;
        final String ad;
        final float deger;
        final ParcaKaydirici.Dinleyici dinleyici;

        public Ayar(int sembol, int[] renk, String ad, float deger, ParcaKaydirici.Dinleyici dinleyici) {
            this.sembol = sembol;
            this.renk = renk;
            this.ad = ad;
            this.deger = deger;
            this.dinleyici = dinleyici;
        }
    }

    /** Several sliders in one tile, each with its symbol before it and its name above; 60 dp a line, 12 dp around. */
    public ParcaKutu kaydiricilar(Ayar... ayarlar) {
        LoxyColors.Ramp ramp = LoxyColors.ramp(mKoyu);
        LinearLayout ic = new LinearLayout(getContext());
        ic.setOrientation(LinearLayout.VERTICAL);
        ic.setClipChildren(false);
        ic.setPadding(Math.round(16 * d), Math.round(14 * d), Math.round(4 * d), Math.round(14 * d));
        for (Ayar a : ayarlar) {
            LinearLayout satir = new LinearLayout(getContext());
            satir.setClipChildren(false);
            satir.setGravity(Gravity.CENTER_VERTICAL);
            View s = new View(getContext());
            s.setBackground(new ParcaIkonKutusu(a.sembol, a.renk).setStil(ParcaIkonKutusu.Stil.YALIN).setKoyu(mKoyu));
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(Math.round(26 * d), Math.round(26 * d));
            sp.leftMargin = Math.round(2 * d);
            satir.addView(s, sp);
            LinearLayout sag = new LinearLayout(getContext());
            sag.setOrientation(LinearLayout.VERTICAL);
            sag.setClipChildren(false);
            TextView ad = ParcaYazi.uygula(new TextView(getContext()), ParcaYazi.Stil.ALT_BASLIK);
            ad.setText(a.ad);
            ad.setTextColor(ramp.labelPrimary);
            LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-2, -2);
            ap.leftMargin = Math.round(16 * d);
            sag.addView(ad, ap);
            ParcaKaydirici k = kaydirici(a.renk, a.deger, a.dinleyici);
            k.setContentDescription(a.ad);
            LinearLayout.LayoutParams kp = new LinearLayout.LayoutParams(-1, Math.round(44 * d));
            // its touch reaches under the name: the track stands 26 dp below it, not 44
            kp.topMargin = Math.round(-6 * d);
            kp.bottomMargin = Math.round(-8 * d);
            sag.addView(k, kp);
            satir.addView(sag, new LinearLayout.LayoutParams(0, -2, 1f));
            ic.addView(satir, new LinearLayout.LayoutParams(-1, Math.round(60 * d)));
        }
        return new ParcaKutu(getContext()).koyu(mKoyu).icerik(ic, false).tam(true);
    }

    /**
     * One number the page is about, large, with a line under it; [on] stands before it ("%59"), [birim] after it
     * ("45 GB"); [sag]: a ring or a picture beside it, [en] dp wide.
     */
    public ParcaKutu sayi(String on, String sayi, String birim, String alt, View sag, float en) {
        LoxyColors.Ramp ramp = LoxyColors.ramp(mKoyu);
        LinearLayout ic = new LinearLayout(getContext());
        ic.setGravity(Gravity.CENTER_VERTICAL);
        ic.setClipChildren(false);
        ic.setPadding(Math.round(20 * d), Math.round(18 * d), Math.round(18 * d), Math.round(18 * d));
        LinearLayout sol = new LinearLayout(getContext());
        sol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout ust = new LinearLayout(getContext());
        ust.setBaselineAligned(true);
        TextView s = ParcaYazi.uygula(new TextView(getContext()), ParcaYazi.Stil.BUYUK_BASLIK);
        s.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 52f);
        s.setTypeface(ParcaYazi.yuz(600));
        s.setLetterSpacing(-0.03f);
        s.setFontFeatureSettings("tnum");
        s.setText(sayi);
        s.setTextColor(ramp.labelPrimary);
        if (on != null) {
            LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(-2, -2);
            op.rightMargin = Math.round(2 * d);
            ust.addView(birim(on, ramp), op);
        }
        ust.addView(s);
        if (birim != null) {
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, -2);
            bp.leftMargin = Math.round(5 * d);
            ust.addView(birim(birim, ramp), bp);
        }
        sol.addView(ust);
        TextView a = ParcaYazi.uygula(new TextView(getContext()), ParcaYazi.Stil.ALT_BASLIK);
        a.setText(alt);
        a.setTextColor(ramp.labelSecondary);
        a.setLineSpacing(3 * d, 1f);
        sol.addView(a);
        ic.addView(sol, new LinearLayout.LayoutParams(0, -2, 1f));
        if (sag != null) ic.addView(sag, new LinearLayout.LayoutParams(Math.round(en * d), Math.round(en * d)));
        return new ParcaKutu(getContext()).koyu(mKoyu)
                .ad((on == null ? "" : on) + sayi + (birim == null ? "" : " " + birim) + ", " + alt).icerik(ic, false).tam(true);
    }

    private TextView birim(String yazi, LoxyColors.Ramp ramp) {
        TextView b = ParcaYazi.uygula(new TextView(getContext()), ParcaYazi.Stil.BASLIK1);
        b.setTypeface(ParcaYazi.yuz(500));
        b.setText(yazi);
        b.setTextColor(ramp.labelSecondary);
        return b;
    }

    /** How words look with what is being set on this page; [olcek] 1 = the normal size. */
    public ParcaKutu ornek(String baslik, String metin, float olcek) {
        LoxyColors.Ramp ramp = LoxyColors.ramp(mKoyu);
        LinearLayout ic = new LinearLayout(getContext());
        ic.setOrientation(LinearLayout.VERTICAL);
        ic.setPadding(Math.round(20 * d), Math.round(20 * d), Math.round(20 * d), Math.round(20 * d));
        TextView b = ParcaYazi.uygula(new TextView(getContext()), ParcaYazi.Stil.BASLIK1);
        b.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, ParcaYazi.Stil.BASLIK1.sp * olcek);
        b.setText(baslik);
        b.setTextColor(ramp.labelPrimary);
        ic.addView(b);
        TextView m = ParcaYazi.uygula(new TextView(getContext()), ParcaYazi.Stil.GOVDE);
        m.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, ParcaYazi.Stil.GOVDE.sp * olcek);
        m.setText(metin);
        m.setTextColor(ramp.labelSecondary);
        m.setLineSpacing(3 * d, 1f);
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(-1, -2);
        mp.topMargin = Math.round(8 * d);
        ic.addView(m, mp);
        return new ParcaKutu(getContext()).koyu(mKoyu).icerik(ic, false).tam(true);
    }

    /** A header with a chart under it. */
    public ParcaKutu grafik(int sembol, int[] renk, String ad, String durum, ParcaGrafik g) {
        ParcaKutu k = new ParcaKutu(getContext()).koyu(mKoyu).baslik(sembol, renk, ad).durum(durum)
                .icerik(g.koyu(mKoyu).kutuda(true), false);
        k.setClipChildren(false);
        return k;
    }

    /** One of a few, as symbols with their names: the pill travels to the chosen one. */
    public ParcaKutu secim(int[] semboller, String[] adlar, int secili, IntConsumer l) {
        LoxyColors.Ramp ramp = LoxyColors.ramp(mKoyu);
        LinearLayout ic = new LinearLayout(getContext());
        ic.setOrientation(LinearLayout.VERTICAL);
        ic.setGravity(Gravity.CENTER);
        ic.setClipChildren(false);
        ic.setPadding(Math.round(6 * d), Math.round(12 * d), Math.round(6 * d), Math.round(14 * d));
        ParcaSegment s = new ParcaSegment(getContext());
        s.setKoyu(mKoyu);
        s.setSembolOgeler(semboller, adlar);
        s.setSecili(secili);
        ic.addView(s, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout alt = new LinearLayout(getContext());
        final TextView[] t = new TextView[adlar.length];
        for (int i = 0; i < adlar.length; i++) {
            t[i] = ParcaYazi.uygula(new TextView(getContext()), ParcaYazi.Stil.DIPNOT);
            t[i].setText(adlar[i]);
            t[i].setGravity(Gravity.CENTER);
            t[i].setTextColor(i == secili ? ramp.labelPrimary : ramp.labelSecondary);
            t[i].setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            alt.addView(t[i], new LinearLayout.LayoutParams(0, -2, 1f));
        }
        // the segment keeps 15 dp at its sides for the travelling pill: the names stand under the pill's places
        alt.setPadding(Math.round(15 * d), 0, Math.round(15 * d), 0);
        ic.addView(alt, new LinearLayout.LayoutParams(-1, -2));
        s.setDinleyici((g, i, k) -> {
            for (int j = 0; j < t.length; j++) t[j].setTextColor(j == i ? ramp.labelPrimary : ramp.labelSecondary);
            if (k && l != null) l.accept(i);
        });
        return new ParcaKutu(getContext()).koyu(mKoyu).icerik(ic, false).tam(true);
    }

    /** Light or dark: this phone in both, the chosen one marked. */
    public ParcaKutu gorunum(Bitmap acikDuvar, Bitmap koyuDuvar, List<Drawable> uygulamalar, String acik, String koyu,
            boolean koyuSecili, IntConsumer l) {
        LoxyColors.Ramp ramp = LoxyColors.ramp(mKoyu);
        LinearLayout ic = new LinearLayout(getContext());
        ic.setGravity(Gravity.CENTER);
        ic.setClipChildren(false);
        ic.setPadding(Math.round(28 * d), Math.round(20 * d), Math.round(28 * d), Math.round(8 * d));
        final ParcaOnay[] o = new ParcaOnay[2];
        for (int i = 0; i < 2; i++) {
            final int ne = i;
            LinearLayout k = new LinearLayout(getContext());
            k.setOrientation(LinearLayout.VERTICAL);
            k.setGravity(Gravity.CENTER_HORIZONTAL);
            k.setClipChildren(false);
            k.addView(new ParcaMiniTelefon(getContext()).duvar(i == 0 ? acikDuvar : koyuDuvar).koyu(i == 1).en(92f)
                    .uygulamalar(uygulamalar));
            TextView t = ParcaYazi.uygula(new TextView(getContext()), ParcaYazi.Stil.ALT_BASLIK);
            t.setText(i == 0 ? acik : koyu);
            t.setTextColor(ramp.labelPrimary);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2);
            tp.topMargin = Math.round(12 * d);
            k.addView(t, tp);
            o[i] = new ParcaOnay(getContext());
            o[i].setBicim(ParcaOnay.Bicim.DAIRE_ONAY);
            o[i].setKoyu(mKoyu);
            o[i].setChecked((i == 1) == koyuSecili);
            o[i].setClickable(false);
            k.addView(o[i]);
            k.setOnClickListener(v -> {
                o[0].setChecked(ne == 0);
                o[1].setChecked(ne == 1);
                if (l != null) l.accept(ne);
            });
            ic.addView(k, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        return new ParcaKutu(getContext()).koyu(mKoyu).icerik(ic, false).tam(true);
    }

    // ------------------------------------------------------------------ large, straight on the page (24 Dec: no boxes)

    private TextView yazi(ParcaYazi.Stil stil, String metin, int renk) {
        TextView t = ParcaYazi.uygula(new TextView(getContext()), stil);
        t.setText(metin);
        t.setTextColor(renk);
        return t;
    }

    /** One of a few as large round buttons with their names; the chosen one is filled with the page's colour. */
    public View kipler(int[] semboller, String[] adlar, int secili, int[] renk, IntConsumer l) {
        LoxyColors.Ramp ramp = LoxyColors.ramp(mKoyu);
        LinearLayout ic = new LinearLayout(getContext());
        ic.setClipChildren(false);
        final ParcaDenetimKontrolu[] k = new ParcaDenetimKontrolu[adlar.length];
        final TextView[] t = new TextView[adlar.length];
        for (int i = 0; i < adlar.length; i++) {
            final int ne = i;
            LinearLayout s = new LinearLayout(getContext());
            s.setOrientation(LinearLayout.VERTICAL);
            s.setGravity(Gravity.CENTER_HORIZONTAL);
            s.setClipChildren(false);
            k[i] = new ParcaDenetimKontrolu(getContext()).kartta(true).koyu(mKoyu).sembol(semboller[i]).ad(adlar[i])
                    .renk(LoxyColors.pick(renk, mKoyu)).acik(i == secili).pay(0f);
            k[i].dinleyici((b, istenen) -> {
                for (int j = 0; j < k.length; j++) {
                    k[j].acik(j == ne);
                    t[j].setTextColor(j == ne ? ramp.labelPrimary : ramp.labelSecondary);
                }
                if (l != null) l.accept(ne);
            });
            s.addView(k[i], new LinearLayout.LayoutParams(Math.round(80 * d), Math.round(80 * d)));
            t[i] = yazi(ParcaYazi.Stil.CAGRI, adlar[i], i == secili ? ramp.labelPrimary : ramp.labelSecondary);
            t[i].setTypeface(ParcaYazi.yuz(500));
            t[i].setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2);
            tp.topMargin = Math.round(12 * d);
            s.addView(t[i], tp);
            ic.addView(s, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        return ic;
    }

    /** A large round button on the page: a switch of its own, or something to do ([acik] stays false). */
    public static final class Dugme {
        final int sembol;
        final int[] renk;
        final String ad;
        final String durum;
        final boolean acik;
        final ParcaDenetimKontrolu.Dinleyici dinleyici;
        final Runnable ac;

        /** [durum] is the small second line (null = none); [ac] opens the page behind it (held). */
        public Dugme(int sembol, int[] renk, String ad, String durum, boolean acik,
                ParcaDenetimKontrolu.Dinleyici dinleyici, Runnable ac) {
            this.sembol = sembol;
            this.renk = renk;
            this.ad = ad;
            this.durum = durum;
            this.acik = acik;
            this.dinleyici = dinleyici;
            this.ac = ac;
        }
    }

    /** Large round buttons side by side, each for itself, with its name and state under it. */
    public View dugmeler(Dugme... hepsi) {
        LoxyColors.Ramp ramp = LoxyColors.ramp(mKoyu);
        LinearLayout ic = new LinearLayout(getContext());
        ic.setClipChildren(false);
        ic.setBaselineAligned(false);
        for (Dugme b : hepsi) {
            LinearLayout s = new LinearLayout(getContext());
            s.setOrientation(LinearLayout.VERTICAL);
            s.setGravity(Gravity.CENTER_HORIZONTAL);
            s.setClipChildren(false);
            ParcaDenetimKontrolu k = new ParcaDenetimKontrolu(getContext()).kartta(true).koyu(mKoyu).sembol(b.sembol)
                    .ad(b.ad).ayrinti(b.durum).renk(LoxyColors.pick(b.renk, mKoyu)).acik(b.acik).pay(0f);
            if (b.dinleyici != null) k.dinleyici(b.dinleyici);
            if (b.ac != null) k.uzunBasinca(b.ac);
            int boy = Math.round((hepsi.length > 3 ? 72 : 80) * d);
            s.addView(k, new LinearLayout.LayoutParams(boy, boy));
            TextView t = yazi(ParcaYazi.Stil.ALT_BASLIK, b.ad, ramp.labelPrimary);
            t.setTypeface(ParcaYazi.yuz(500));
            t.setGravity(Gravity.CENTER_HORIZONTAL);
            t.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2);
            tp.topMargin = Math.round(12 * d);
            s.addView(t, tp);
            if (b.durum != null) {
                TextView a = yazi(ParcaYazi.Stil.DIPNOT, b.durum, ramp.labelSecondary);
                a.setId(DEGER);
                a.setSingleLine(true);
                a.setEllipsize(android.text.TextUtils.TruncateAt.END);
                a.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-2, -2);
                ap.topMargin = Math.round(2 * d);
                s.addView(a, ap);
            }
            ic.addView(s, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        return ic;
    }

    /** The days of a week as seven round buttons; [secili] is one bit per day, Monday first, and so is what [l] gets. */
    public View gunler(int secili, int[] renk, IntConsumer l) {
        java.util.Locale dil = getResources().getConfiguration().getLocales().get(0);
        LinearLayout ic = new LinearLayout(getContext());
        ic.setClipChildren(false);
        final ParcaCip[] g = new ParcaCip[7];
        for (int i = 0; i < 7; i++) {
            java.time.DayOfWeek gun = java.time.DayOfWeek.of(i + 1);
            FrameLayout yer = new FrameLayout(getContext());
            yer.setClipChildren(false);
            g[i] = new ParcaCip(getContext()).metin(gun.getDisplayName(java.time.format.TextStyle.NARROW, dil)).dolu(true)
                    .boy(44f).daire(true).koyu(mKoyu).vurgu(LoxyColors.pick(renk, mKoyu)).secilebilir(true)
                    .secili((secili >> i & 1) != 0, false);
            g[i].setContentDescription(gun.getDisplayName(java.time.format.TextStyle.FULL, dil));
            if (l != null) {
                g[i].dinleyici(new ParcaCip.Dinleyici() {
                    @Override
                    public void secimDegisti(ParcaCip c, boolean s) {
                        int hepsi = 0;
                        for (int j = 0; j < 7; j++) if (g[j].secili()) hepsi |= 1 << j;
                        l.accept(hepsi);
                    }
                });
            }
            yer.addView(g[i], new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
            ic.addView(yer, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        return ic;
    }

    /** An app's icon in the shape every icon of the system has. */
    private Drawable simge(Drawable ham) {
        return ham instanceof ParcaUygulamaSimgesi ? ham : new ParcaUygulamaSimgesi(ham).setKoyu(mKoyu);
    }

    /** What the page is about, by the picture it really has: an app, a person. What has none gets {@link #hal}. */
    public View kimlik(Drawable resim, String ad, String alt) {
        LoxyColors.Ramp ramp = LoxyColors.ramp(mKoyu);
        LinearLayout ic = new LinearLayout(getContext());
        ic.setGravity(Gravity.CENTER_VERTICAL);
        ic.setClipChildren(false);
        ic.setPadding(Math.round(YAZI * d), 0, Math.round(YAZI * d), 0);
        int boy = Math.round(80 * d);
        android.widget.ImageView v = new android.widget.ImageView(getContext());
        v.setImageDrawable(simge(resim));
        ic.addView(v, new LinearLayout.LayoutParams(boy, boy));
        LinearLayout y = new LinearLayout(getContext());
        y.setOrientation(LinearLayout.VERTICAL);
        TextView t = yazi(ParcaYazi.Stil.BASLIK1, ad, ramp.labelPrimary);
        t.setMaxLines(2);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        y.addView(t);
        if (alt != null) {
            LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-2, -2);
            ap.topMargin = Math.round(4 * d);
            y.addView(yazi(ParcaYazi.Stil.ALT_BASLIK, alt, ramp.labelSecondary), ap);
        }
        LinearLayout.LayoutParams yp = new LinearLayout.LayoutParams(0, -2, 1f);
        yp.leftMargin = Math.round(18 * d);
        ic.addView(y, yp);
        return ic;
    }

    /** This phone, as it looks now ([telefon]), with its name and how it is; [altta]: one thing to do about it. */
    public View cihaz(View telefon, String ad, String alt, View altta) {
        LoxyColors.Ramp ramp = LoxyColors.ramp(mKoyu);
        LinearLayout ic = new LinearLayout(getContext());
        ic.setGravity(Gravity.CENTER_VERTICAL);
        ic.setClipChildren(false);
        ic.setPadding(Math.round(YAZI * d), 0, Math.round(YAZI * d), 0);
        ic.addView(telefon);
        LinearLayout y = new LinearLayout(getContext());
        y.setOrientation(LinearLayout.VERTICAL);
        y.setClipChildren(false);
        TextView t = yazi(ParcaYazi.Stil.BASLIK2, ad, ramp.labelPrimary);
        t.setTypeface(ParcaYazi.yuz(500));
        y.addView(t);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-2, -2);
        ap.topMargin = Math.round(8 * d);
        TextView a = yazi(ParcaYazi.Stil.CAGRI, alt, ramp.labelSecondary);
        a.setLineSpacing(3 * d, 1f);
        y.addView(a, ap);
        if (altta != null) {
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, -2);
            bp.topMargin = Math.round(12 * d);
            // the button keeps 8 dp around its body for the touch
            bp.leftMargin = Math.round(-8 * d);
            y.addView(altta, bp);
        }
        LinearLayout.LayoutParams yp = new LinearLayout.LayoutParams(0, -2, 1f);
        yp.leftMargin = Math.round(26 * d);
        ic.addView(y, yp);
        return ic;
    }

    /** What this page does, in one or two sentences under its title. Item 420: words need no picture beside them. */
    public View sozler(String metin) {
        TextView t = yazi(ParcaYazi.Stil.CAGRI, metin, LoxyColors.ramp(mKoyu).labelSecondary);
        t.setLineSpacing(4 * d, 1f);
        t.setPadding(Math.round(YAZI * d), 0, Math.round(YAZI * d), 0);
        return t;
    }

    /** How what the page is about is now ("Telefonun güncel"), large, and under it what that means (null = nothing). */
    public View hal(String ad, String alt) {
        return hal(ad, alt, Gravity.START, 0f);
    }

    /** There is nothing on this page yet: says so in its middle, and what would put something there. */
    public View bos(String ad, String alt) {
        return hal(ad, alt, Gravity.CENTER_HORIZONTAL, 120f);
    }

    private View hal(String ad, String alt, int yer, float ust) {
        LoxyColors.Ramp ramp = LoxyColors.ramp(mKoyu);
        LinearLayout ic = new LinearLayout(getContext());
        ic.setOrientation(LinearLayout.VERTICAL);
        ic.setPadding(Math.round(YAZI * d), Math.round(ust * d), Math.round(YAZI * d), 0);
        // one size below the page's title: two headings of nearly the same size compete
        TextView t = yazi(ParcaYazi.Stil.BASLIK2, ad, ramp.labelPrimary);
        t.setTypeface(ParcaYazi.yuz(500));
        t.setGravity(yer);
        ic.addView(t, new LinearLayout.LayoutParams(-1, -2));
        if (alt == null) return ic;
        TextView a = yazi(ParcaYazi.Stil.CAGRI, alt, ramp.labelSecondary);
        a.setLineSpacing(4 * d, 1f);
        a.setGravity(yer);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-1, -2);
        ap.topMargin = Math.round(6 * d);
        ic.addView(a, ap);
        return ic;
    }

    /** A page about one thing: its picture ([v], [en] x [boy] dp) in the middle of the page, its name and how it is under it. */
    public View ortada(View v, float en, float boy, String ad, String alt) {
        LoxyColors.Ramp ramp = LoxyColors.ramp(mKoyu);
        LinearLayout ic = new LinearLayout(getContext());
        ic.setOrientation(LinearLayout.VERTICAL);
        ic.setGravity(Gravity.CENTER_HORIZONTAL);
        ic.setClipChildren(false);
        ic.setPadding(Math.round(YAZI * d), 0, Math.round(YAZI * d), 0);
        ic.addView(v, new LinearLayout.LayoutParams(Math.round(en * d), Math.round(boy * d)));
        TextView t = yazi(ParcaYazi.Stil.BASLIK1, ad, ramp.labelPrimary);
        t.setTypeface(ParcaYazi.yuz(500));
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, -2);
        tp.topMargin = Math.round(24 * d);
        ic.addView(t, tp);
        if (alt != null) {
            TextView a = yazi(ParcaYazi.Stil.CAGRI, alt, ramp.labelSecondary);
            a.setGravity(Gravity.CENTER_HORIZONTAL);
            a.setLineSpacing(3 * d, 1f);
            LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-1, -2);
            ap.topMargin = Math.round(6 * d);
            ic.addView(a, ap);
        }
        return ic;
    }

    /** What there is to know at a glance: up to four values side by side, each with what it is under it. */
    public View yanyana(String[] degerler, String[] adlar) {
        LoxyColors.Ramp ramp = LoxyColors.ramp(mKoyu);
        LinearLayout ic = new LinearLayout(getContext());
        ic.setPadding(Math.round(YAZI * d), 0, Math.round(YAZI * d), 0);
        ic.setBaselineAligned(false);
        for (int i = 0; i < degerler.length; i++) {
            LinearLayout y = new LinearLayout(getContext());
            y.setOrientation(LinearLayout.VERTICAL);
            TextView t = yazi(ParcaYazi.Stil.BASLIK3, degerler[i], ramp.labelPrimary);
            t.setTypeface(ParcaYazi.yuz(500));
            t.setSingleLine(true);
            y.addView(t);
            LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-2, -2);
            ap.topMargin = Math.round(3 * d);
            y.addView(yazi(ParcaYazi.Stil.ALT_BASLIK, adlar[i], ramp.labelSecondary), ap);
            LinearLayout.LayoutParams yp = new LinearLayout.LayoutParams(0, -2, 1f);
            if (i > 0) yp.leftMargin = Math.round(12 * d);
            ic.addView(y, yp);
        }
        return ic;
    }

    /** Apps as on the home screen, four side by side, with their names. */
    public View uygulamalar(List<Drawable> simgeler, List<String> adlar, IntConsumer l) {
        LoxyColors.Ramp ramp = LoxyColors.ramp(mKoyu);
        LinearLayout ic = new LinearLayout(getContext());
        ic.setOrientation(LinearLayout.VERTICAL);
        LinearLayout sira = null;
        for (int i = 0; i < simgeler.size(); i++) {
            final int ne = i;
            if (i % 4 == 0) {
                sira = new LinearLayout(getContext());
                sira.setBaselineAligned(false);
                LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
                if (i > 0) sp.topMargin = Math.round(24 * d);
                ic.addView(sira, sp);
            }
            LinearLayout s = new LinearLayout(getContext());
            s.setOrientation(LinearLayout.VERTICAL);
            s.setGravity(Gravity.CENTER_HORIZONTAL);
            android.widget.ImageView v = new android.widget.ImageView(getContext());
            v.setImageDrawable(simge(simgeler.get(i)));
            s.addView(v, new LinearLayout.LayoutParams(Math.round(62 * d), Math.round(62 * d)));
            TextView t = yazi(ParcaYazi.Stil.DIPNOT, adlar.get(i), ramp.labelPrimary);
            t.setSingleLine(true);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2);
            tp.topMargin = Math.round(8 * d);
            s.addView(t, tp);
            if (l != null) s.setOnClickListener(x -> l.accept(ne));
            sira.addView(s, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        return ic;
    }

    /** Something that is held in front of another phone's camera: always dark on white. */
    public View karekod(Bitmap kod, String alt) {
        LoxyColors.Ramp ramp = LoxyColors.ramp(mKoyu);
        LinearLayout ic = new LinearLayout(getContext());
        ic.setOrientation(LinearLayout.VERTICAL);
        ic.setGravity(Gravity.CENTER_HORIZONTAL);
        ic.addView(new Kod(getContext(), kod, mKoyu), new LinearLayout.LayoutParams(Math.round(236 * d), Math.round(236 * d)));
        TextView t = yazi(ParcaYazi.Stil.ALT_BASLIK, alt, ramp.labelSecondary);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(Math.round(280 * d), -2);
        tp.topMargin = Math.round(18 * d);
        ic.addView(t, tp);
        return ic;
    }

    private static final class Kod extends View {
        private final android.graphics.Paint mP = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF mR = new android.graphics.RectF();
        private final Bitmap mKod;
        private final boolean mKoyu;

        Kod(Context c, Bitmap kod, boolean koyu) {
            super(c);
            mKod = kod;
            mKoyu = koyu;
        }

        @Override
        protected void onDraw(android.graphics.Canvas c) {
            float d = getResources().getDisplayMetrics().density;
            mR.set(0, 0, getWidth(), getHeight());
            mP.setColor(0xFFFFFFFF);
            ParcaKenar.govde(c, mR, 44 * d, mP, mKoyu, d);
            if (mKod == null) return;
            float pay = 28 * d;
            mR.inset(pay, pay);
            // modules stay sharp: no smoothing between them
            mP.setFilterBitmap(false);
            c.drawBitmap(mKod, null, mR, mP);
        }
    }

    /** Things that run on a battery of their own: a ring for how full it is, the thing in it, its name under it. */
    public View cihazlar(int[] renk, int[] semboller, String[] adlar, float[] doluluk, String[] durumlar) {
        LoxyColors.Ramp ramp = LoxyColors.ramp(mKoyu);
        LinearLayout ic = new LinearLayout(getContext());
        ic.setBaselineAligned(false);
        for (int i = 0; i < semboller.length; i++) {
            LinearLayout s = new LinearLayout(getContext());
            s.setOrientation(LinearLayout.VERTICAL);
            s.setGravity(Gravity.CENTER_HORIZONTAL);
            android.widget.FrameLayout f = new android.widget.FrameLayout(getContext());
            ParcaHalkalar h = new ParcaHalkalar(getContext()).halka(adlar[i], renk).kalinlik(8f).oklar(false).koyu(mKoyu);
            h.deger(0, doluluk[i], durumlar[i]);
            f.addView(h, new android.widget.FrameLayout.LayoutParams(-1, -1));
            android.widget.ImageView v = new android.widget.ImageView(getContext());
            ParcaSembol sem = ParcaSembol.of(semboller[i], ParcaSembol.Agirlik.ORTA).optik();
            sem.setTint(ramp.labelPrimary);
            v.setImageDrawable(sem);
            int g = Math.round(38 * d);
            f.addView(v, new android.widget.FrameLayout.LayoutParams(g, g, Gravity.CENTER));
            s.addView(f, new LinearLayout.LayoutParams(Math.round(112 * d), Math.round(112 * d)));
            TextView t = yazi(ParcaYazi.Stil.GOVDE, adlar[i], ramp.labelPrimary);
            t.setTypeface(ParcaYazi.yuz(500));
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2);
            tp.topMargin = Math.round(12 * d);
            s.addView(t, tp);
            s.addView(yazi(ParcaYazi.Stil.ALT_BASLIK, durumlar[i], ramp.labelSecondary), new LinearLayout.LayoutParams(-2, -2));
            ic.addView(s, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        return ic;
    }

    /** Words as they will be read, straight on the page. */
    public View okuma(String baslik, String metin, float olcek) {
        LoxyColors.Ramp ramp = LoxyColors.ramp(mKoyu);
        LinearLayout ic = new LinearLayout(getContext());
        ic.setOrientation(LinearLayout.VERTICAL);
        ic.setPadding(Math.round(YAZI * d), 0, Math.round(YAZI * d), 0);
        ic.addView(buyukYazi(baslik, 24f * olcek, 600, ramp.labelPrimary));
        TextView t = buyukYazi(metin, 17f * olcek, 400, ramp.labelPrimary);
        t.setLineSpacing(4 * d, 1f);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, -2);
        tp.topMargin = Math.round(8 * d);
        ic.addView(t, tp);
        return ic;
    }

    /** One thing to do, across the page, in the colour of the page. */
    public View eylem(String ad, int[] renk, Runnable r) {
        return eylem(ParcaDugme.Tur.BIRINCIL, ad, renk, null, true, r);
    }

    /** The same for what is done less often ([tur] IKINCIL) or cannot be taken back (YIKICI); [alt]: what it does, under it. */
    public View eylem(ParcaDugme.Tur tur, String ad, int[] renk, String alt, boolean etkin, Runnable r) {
        ParcaDugme b = new ParcaDugme(getContext()).tur(tur).boy(ParcaDugme.Boy.COK_BUYUK).yazi(ad)
                .tamGenislik(true).koyu(mKoyu);
        if (tur == ParcaDugme.Tur.BIRINCIL) b.renk(LoxyColors.pick(renk, mKoyu));
        b.setEnabled(etkin);
        if (r != null) b.setOnClickListener(v -> r.run());
        if (alt != null) {
            b.setContentDescription(ad + ". " + alt);
            LinearLayout y = new LinearLayout(getContext());
            y.setOrientation(LinearLayout.VERTICAL);
            y.setClipChildren(false);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
            bp.leftMargin = bp.rightMargin = Math.round(-8 * d);
            y.addView(b, bp);
            TextView a = yazi(ParcaYazi.Stil.DIPNOT, alt, LoxyColors.ramp(mKoyu).labelSecondary);
            a.setGravity(Gravity.CENTER_HORIZONTAL);
            a.setPadding(Math.round(YAZI * d), Math.round(4 * d), Math.round(YAZI * d), 0);
            a.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            y.addView(a, new LinearLayout.LayoutParams(-1, -2));
            return y;
        }
        // the part keeps 8 dp around its body for the press: the body itself is as wide as the cards
        android.widget.FrameLayout ic = new android.widget.FrameLayout(getContext());
        ic.setClipChildren(false);
        android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(-1, -2);
        lp.leftMargin = lp.rightMargin = Math.round(-8 * d);
        ic.addView(b, lp);
        return ic;
    }

    /** Levels side by side as the panel's upright sliders, each with its name under it, [boy] dp high. */
    public View sutunlar(int[] renk, float boy, ParcaSutunKaydirici.Dinleyici[] dinleyiciler, Ayar... ayarlar) {
        LoxyColors.Ramp ramp = LoxyColors.ramp(mKoyu);
        LinearLayout ic = new LinearLayout(getContext());
        ic.setClipChildren(false);
        for (int i = 0; i < ayarlar.length; i++) {
            LinearLayout s = new LinearLayout(getContext());
            s.setOrientation(LinearLayout.VERTICAL);
            s.setGravity(Gravity.CENTER_HORIZONTAL);
            s.setClipChildren(false);
            ParcaSutunKaydirici k = new ParcaSutunKaydirici(getContext()).semboller(ayarlar[i].sembol).ad(ayarlar[i].ad)
                    .seviye(ayarlar[i].deger).dolu(LoxyColors.pick(renk, mKoyu)).sayfada(mKoyu);
            if (dinleyiciler != null) k.dinleyici(dinleyiciler[i]);
            s.addView(k, new LinearLayout.LayoutParams(Math.round(ParcaTahta.HUCRE * d), Math.round(boy * d)));
            TextView t = yazi(ParcaYazi.Stil.ALT_BASLIK, ayarlar[i].ad, ramp.labelPrimary);
            t.setTypeface(ParcaYazi.yuz(500));
            t.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2);
            tp.topMargin = Math.round(12 * d);
            s.addView(t, tp);
            ic.addView(s, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        return ic;
    }

    /** One level across the page, as thick as in the panel. */
    public View duzey(int sembol, int[] renk, String ad, float deger, ParcaSutunKaydirici.Dinleyici l) {
        ParcaSutunKaydirici k = new ParcaSutunKaydirici(getContext()).semboller(sembol).ad(ad).seviye(deger)
                .dolu(LoxyColors.pick(renk, mKoyu)).sayfada(mKoyu);
        if (l != null) k.dinleyici(l);
        return k;
    }

    /** A control under its name, with its value at the other end of that line. */
    public View basliyla(String ad, String deger, View v, float boy) {
        LoxyColors.Ramp ramp = LoxyColors.ramp(mKoyu);
        LinearLayout ic = new LinearLayout(getContext());
        ic.setOrientation(LinearLayout.VERTICAL);
        ic.setClipChildren(false);
        LinearLayout ust = new LinearLayout(getContext());
        ust.setBaselineAligned(true);
        ust.setPadding(Math.round(YAZI * d), 0, Math.round(YAZI * d), 0);
        ust.addView(yazi(ParcaYazi.Stil.BASLIK3, ad, ramp.labelPrimary), new LinearLayout.LayoutParams(0, -2, 1f));
        if (deger != null) {
            TextView t = yazi(ParcaYazi.Stil.GOVDE, deger, ramp.labelSecondary);
            t.setId(DEGER);
            t.setFontFeatureSettings("tnum");
            ust.addView(t);
        }
        ic.addView(ust);
        LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(-1, Math.round(boy * d));
        vp.topMargin = Math.round(14 * d);
        ic.addView(v, vp);
        return ic;
    }

    /** The number the page is about, as large as the page allows, and what it means under it ({@link #SAYI}: the number itself). */
    public View buyukSayi(String on, String sayi, String birim, String alt) {
        LoxyColors.Ramp ramp = LoxyColors.ramp(mKoyu);
        LinearLayout ic = new LinearLayout(getContext());
        ic.setOrientation(LinearLayout.VERTICAL);
        ic.setPadding(Math.round(YAZI * d), 0, Math.round(YAZI * d), 0);
        LinearLayout ust = new LinearLayout(getContext());
        ust.setBaselineAligned(true);
        if (on != null) ust.addView(buyukYazi(on, 44f, 400, ramp.labelSecondary));
        TextView s = buyukYazi(sayi, 88f, 500, ramp.labelPrimary);
        s.setLetterSpacing(-0.035f);
        s.setFontFeatureSettings("tnum");
        s.setId(SAYI);
        ust.addView(s);
        if (birim != null) {
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, -2);
            bp.leftMargin = Math.round(8 * d);
            ust.addView(buyukYazi(birim, 28f, 400, ramp.labelSecondary), bp);
        }
        ic.addView(ust);
        if (alt == null) return ic;
        TextView a = yazi(ParcaYazi.Stil.GOVDE, alt, ramp.labelSecondary);
        a.setLineSpacing(3 * d, 1f);
        ic.addView(a);
        return ic;
    }

    private TextView buyukYazi(String metin, float sp, int agirlik, int renk) {
        TextView t = yazi(ParcaYazi.Stil.BUYUK_BASLIK, metin, renk);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTypeface(ParcaYazi.yuz(agirlik));
        t.setLetterSpacing(0f);
        return t;
    }

    /** A heading and one sentence, and the chart straight on the page. */
    public View grafikSayfada(String ad, String durum, ParcaGrafik g, float boy) {
        LoxyColors.Ramp ramp = LoxyColors.ramp(mKoyu);
        LinearLayout ic = new LinearLayout(getContext());
        ic.setOrientation(LinearLayout.VERTICAL);
        ic.setClipChildren(false);
        TextView t = yazi(ParcaYazi.Stil.BASLIK3, ad, ramp.labelPrimary);
        TextView a = yazi(ParcaYazi.Stil.ALT_BASLIK, durum, ramp.labelSecondary);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, -2);
        tp.leftMargin = tp.rightMargin = Math.round(YAZI * d);
        ic.addView(t, tp);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-1, -2);
        ap.topMargin = Math.round(4 * d);
        ap.leftMargin = ap.rightMargin = Math.round(YAZI * d);
        ic.addView(a, ap);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-1, Math.round(boy * d));
        gp.topMargin = Math.round((g.basliBasina() ? 20 : 12) * d);
        gp.leftMargin = gp.rightMargin = Math.round(YAZI * d);
        ic.addView(g.koyu(mKoyu).kutuda(true), gp);
        return ic;
    }

    /** Light or dark, large: this phone in both, the chosen one marked under it. */
    public View ekranlar(Bitmap acikDuvar, Bitmap koyuDuvar, List<Drawable> uygulamalar, String acik, String koyu,
            boolean koyuSecili, float en, int[] renk, IntConsumer l) {
        LoxyColors.Ramp ramp = LoxyColors.ramp(mKoyu);
        LinearLayout ic = new LinearLayout(getContext());
        ic.setClipChildren(false);
        final ParcaOnay[] o = new ParcaOnay[2];
        for (int i = 0; i < 2; i++) {
            final int ne = i;
            LinearLayout k = new LinearLayout(getContext());
            k.setOrientation(LinearLayout.VERTICAL);
            k.setGravity(Gravity.CENTER_HORIZONTAL);
            k.setClipChildren(false);
            k.addView(new ParcaMiniTelefon(getContext()).duvar(i == 0 ? acikDuvar : koyuDuvar).koyu(i == 1).en(en)
                    .uygulamalar(uygulamalar));
            TextView t = yazi(ParcaYazi.Stil.GOVDE, i == 0 ? acik : koyu, ramp.labelPrimary);
            t.setTypeface(ParcaYazi.yuz(500));
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2);
            tp.topMargin = Math.round(16 * d);
            k.addView(t, tp);
            o[i] = new ParcaOnay(getContext());
            o[i].setBicim(ParcaOnay.Bicim.DAIRE_ONAY);
            o[i].setKoyu(mKoyu);
            o[i].setVurgu(LoxyColors.pick(renk, mKoyu));
            o[i].setChecked((i == 1) == koyuSecili);
            o[i].setClickable(false);
            k.addView(o[i]);
            k.setOnClickListener(v -> {
                o[0].setChecked(ne == 0);
                o[1].setChecked(ne == 1);
                if (l != null) l.accept(ne);
            });
            ic.addView(k, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        return ic;
    }

    // ------------------------------------------------------------------ layout

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        float h = 0f;
        for (int i = 0; i < mSatirlar.size(); i++) {
            View[] s = mSatirlar.get(i);
            float en = (w - 2 * YAN * d - (s.length - 1) * ARA * d) / s.length;
            int enSpec = MeasureSpec.makeMeasureSpec(Math.round(en), MeasureSpec.EXACTLY);
            int boy = Math.round(mBoylar.get(i) * d);
            if (boy == 0) {
                for (View v : s) {
                    v.measure(enSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                    boy = Math.max(boy, v.getMeasuredHeight());
                }
            }
            for (View v : s) v.measure(enSpec, MeasureSpec.makeMeasureSpec(boy, MeasureSpec.EXACTLY));
            h += boy + (i > 0 ? mAra * d : 0f);
        }
        setMeasuredDimension(w, Math.round(h));
    }

    @Override
    protected void onLayout(boolean degisti, int l, int t, int r, int b) {
        boolean r2l = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        float y = 0f;
        for (int i = 0; i < mSatirlar.size(); i++) {
            float x = YAN * d;
            for (View v : mSatirlar.get(i)) {
                int sol = Math.round(r2l ? (r - l) - x - v.getMeasuredWidth() : x);
                v.layout(sol, Math.round(y), sol + v.getMeasuredWidth(), Math.round(y) + v.getMeasuredHeight());
                x += v.getMeasuredWidth() + ARA * d;
            }
            y += mSatirlar.get(i)[0].getMeasuredHeight() + mAra * d;
        }
    }

    @Override
    public boolean shouldDelayChildPressedState() {
        return false;
    }
}
