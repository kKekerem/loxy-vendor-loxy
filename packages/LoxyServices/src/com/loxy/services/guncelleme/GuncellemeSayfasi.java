/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services.guncelleme;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxyDesign;
import com.loxy.parca.ParcaBolum;
import com.loxy.parca.ParcaDugme;
import com.loxy.parca.ParcaSayfaUstu;
import com.loxy.parca.ParcaTekerlek;
import com.loxy.parca.ParcaYazi;
import com.loxy.services.R;

import java.util.Calendar;
import java.util.Date;

/**
 * A page of Settings as the update pages need it, in the measures of all the others: the name large at the top third's
 * foot, back as a glass disc over what scrolls, and the name small beside it once the large one has gone up.
 */
abstract class GuncellemeSayfasi extends Activity {

    /** Where the large name stands and where the content begins, dp from the top of the screen. */
    private static final float AD_TABANI = 154f;
    private static final float ICERIK = 204f;
    private static final float YAZI = 38f;

    float d;
    boolean mKoyu;
    /** The page's content, one under the other, each as wide as the screen. */
    LinearLayout mSutun;
    FrameLayout mKok;
    private TextView mBuyuk;
    private TextView mKucuk;

    /** Another name for the page: it goes through several steps. */
    final void ad(CharSequence ad) {
        mBuyuk.setText(ad);
        mKucuk.setText(ad);
    }

    final void sayfa(CharSequence ad) {
        d = getResources().getDisplayMetrics().density;
        mKoyu = LoxyDesign.theme(this) != LoxyDesign.THEME_LIGHT;
        LoxyColors.Ramp ramp = LoxyColors.ramp(mKoyu);
        int zemin = ramp.groupedBackground;
        mKok = new FrameLayout(this);
        mKok.setBackgroundColor(zemin);
        ScrollView kaydir = new ScrollView(this);
        kaydir.setClipToPadding(false);
        kaydir.setClipChildren(false);
        kaydir.setVerticalScrollBarEnabled(false);
        mSutun = new LinearLayout(this);
        mSutun.setOrientation(LinearLayout.VERTICAL);
        mSutun.setClipChildren(false);
        mSutun.setClipToPadding(false);
        kaydir.addView(mSutun, new FrameLayout.LayoutParams(-1, -2));
        mKok.addView(kaydir, new FrameLayout.LayoutParams(-1, -1));

        TextView buyuk = mBuyuk = new TextView(this);
        buyuk.setText(ad);
        buyuk.setTextSize(TypedValue.COMPLEX_UNIT_SP, 36f);
        buyuk.setTypeface(ParcaYazi.yuz(500));
        buyuk.setTextColor(ramp.labelPrimary);
        buyuk.setIncludeFontPadding(false);
        buyuk.setSingleLine(true);
        buyuk.setAutoSizeTextTypeUniformWithConfiguration(22, 36, 1, TypedValue.COMPLEX_UNIT_SP);
        buyuk.setGravity(Gravity.BOTTOM);
        buyuk.setAccessibilityHeading(true);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, dp(46f));
        bp.leftMargin = bp.rightMargin = dp(YAZI);
        // the box ends where the letters' feet do, plus what hangs under the line
        bp.topMargin = dp(AD_TABANI) + Math.round(buyuk.getPaint().getFontMetrics().descent) - bp.height;
        bp.bottomMargin = dp(ICERIK) - bp.topMargin - bp.height;
        mSutun.addView(buyuk, bp);

        // what scrolls under the back button and the status bar goes into the ground
        View perde = new View(this);
        perde.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {zemin, LoxyDesign.withAlpha(zemin, 0.92f), LoxyDesign.withAlpha(zemin, 0f)}));
        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(-1, dp(120f));
        mKok.addView(perde, pp);
        perde.setAlpha(0f);
        TextView kucuk = mKucuk = ParcaYazi.uygula(new TextView(this), ParcaYazi.Stil.GOVDE_KALIN);
        kucuk.setText(ad);
        kucuk.setTextColor(ramp.labelPrimary);
        kucuk.setSingleLine(true);
        kucuk.setEllipsize(TextUtils.TruncateAt.END);
        kucuk.setGravity(Gravity.CENTER_VERTICAL);
        kucuk.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        kucuk.setAlpha(0f);
        FrameLayout.LayoutParams kp = new FrameLayout.LayoutParams(-1, dp(60f));
        kp.leftMargin = dp(80f);
        kp.rightMargin = dp(24f);
        mKok.addView(kucuk, kp);
        ParcaDugme geri = ParcaDugme.geri(this).koyu(mKoyu);
        geri.setOnClickListener(v -> finishAfterTransition());
        FrameLayout.LayoutParams gp = new FrameLayout.LayoutParams(dp(60f), dp(60f));
        gp.leftMargin = dp(8f);
        mKok.addView(geri, gp);

        kaydir.setOnScrollChangeListener((v, x, y, ex, ey) -> {
            // follows the finger: the large name is gone as soon as it is level with the button
            float k = Math.max(0f, Math.min(1f, (y - dp(48f)) / (float) dp(36f)));
            buyuk.setAlpha(1f - k);
            kucuk.setAlpha(k);
            perde.setAlpha(Math.max(0f, Math.min(1f, y / (float) dp(48f))));
        });
        mKok.setOnApplyWindowInsetsListener((v, ins) -> {
            android.graphics.Insets s = ins.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            mSutun.setPadding(s.left, 0, s.right, s.bottom + dp(32f));
            pp.height = s.top + dp(84f);
            gp.topMargin = kp.topMargin = s.top + dp(6f);
            gp.leftMargin = s.left + dp(8f);
            perde.setLayoutParams(pp);
            geri.setLayoutParams(gp);
            kucuk.setLayoutParams(kp);
            return WindowInsets.CONSUMED;
        });
        setContentView(mKok);
        WindowInsetsController ic = getWindow().getInsetsController();
        if (!mKoyu && ic != null) {
            int acik = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            ic.setSystemBarsAppearance(acik, acik);
        }
    }

    /** A card of airy rows, [ustten] dp under what stands above it. */
    final ParcaBolum bolum(LinearLayout nereye, String baslik) {
        ParcaBolum b = new ParcaBolum(this).ferah(true).ayirici(false).koyu(mKoyu);
        if (baslik != null) b.baslik(baslik);
        nereye.addView(b, new LinearLayout.LayoutParams(-1, -2));
        return b;
    }

    /** A place whose content changes while the page is open. */
    final LinearLayout yer(float altBosluk) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setClipChildren(false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(altBosluk);
        mSutun.addView(l, lp);
        return l;
    }

    /** Room at the head of [nereye] for what a page is about: its picture, its number, its button. */
    final ParcaSayfaUstu ust(LinearLayout nereye) {
        ParcaSayfaUstu u = new ParcaSayfaUstu(this, mKoyu).ara(38f);
        nereye.addView(u, new LinearLayout.LayoutParams(-1, -2));
        return u;
    }

    /** What an update brings, one airy row for each line of its notes; [enCok] of them, then a way to the rest. */
    final void yenilikler(LinearLayout nereye, String baslik, String notlar, int enCok, Runnable hepsi) {
        java.util.List<String> l = satirlar(notlar);
        if (l.isEmpty()) return;
        ParcaBolum b = bolum(nereye, baslik);
        int n = l.size() <= enCok ? l.size() : enCok - 1;
        for (int i = 0; i < n; i++) b.satir(l.get(i));
        if (n < l.size()) b.satir(getString(R.string.guncelleme_hepsini_oku)).setOnClickListener(v -> hepsi.run());
    }

    static java.util.List<String> satirlar(String notlar) {
        java.util.List<String> l = new java.util.ArrayList<>();
        if (notlar != null) for (String s : notlar.split("\n")) if (!s.trim().isEmpty()) l.add(s.trim());
        return l;
    }

    /** "35" of "Loxy 35": what an update is called in one large number; null when its name does not end in one. */
    static String numara(String baslik) {
        if (baslik == null) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?:^|\\D)(\\d{1,4})$").matcher(baslik.trim());
        return m.find() ? m.group(1) : null;
    }

    /** An update by its name: its number as large as the page allows, or the name itself. */
    final void kimlik(ParcaSayfaUstu u, String baslik, String alt) {
        String no = numara(baslik);
        u.satir(no != null ? u.buyukSayi(null, no, null, alt) : u.hal(baslik, alt));
    }

    final String saat(long t) {
        return DateFormat.getTimeFormat(this).format(new Date(t));
    }

    /** "02.00": minutes of the day as this phone writes the time. */
    final String saat(int dakika) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, dakika / 60);
        c.set(Calendar.MINUTE, dakika % 60);
        return saat(c.getTimeInMillis());
    }

    final String tarih(long t) {
        return DateUtils.formatDateTime(this, t, DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_YEAR);
    }

    final String tarihSaat(long t) {
        return getString(R.string.guncelleme_tarih_saat, tarih(t), saat(t));
    }

    /** "bugün 23.40", "yarın 03.10", otherwise the date. */
    final String yakin(long t) {
        if (DateUtils.isToday(t)) return getString(R.string.guncelleme_bugun, saat(t));
        if (DateUtils.isToday(t - DateUtils.DAY_IN_MILLIS)) return getString(R.string.guncelleme_yarin, saat(t));
        if (DateUtils.isToday(t + DateUtils.DAY_IN_MILLIS)) return getString(R.string.guncelleme_dun, saat(t));
        return tarihSaat(t);
    }

    /** "02.00 ile 05.00 arası, şarja takılıysa" */
    final String gece(GuncellemeYoneticisi y) {
        return getString(R.string.guncelleme_gece_arasi, saat(y.geceBasi()), saat(y.geceSonu()));
    }

    /** When the downloaded update is going to be installed, in a few words. */
    final String planli(GuncellemeYoneticisi y) {
        return y.plan() == GuncellemeYoneticisi.PLAN_GECE ? getString(R.string.guncelleme_planli_gece)
                : getString(R.string.guncelleme_planli_saat, yakin(y.planZamani()));
    }

    /** Asks for a time of the day on the wheel, [dakika] of the day to begin with. */
    final void saatSor(int baslik, int dakika, java.util.function.IntConsumer secilince) {
        ParcaTekerlek t = ParcaTekerlek.saat(this, dakika / 60, dakika % 60);
        t.setKoyu(mKoyu);
        new AlertDialog.Builder(this).setTitle(baslik).setView(t).setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.guncelleme_tamam, (x, w) -> secilince.accept(t.getSecili(0) * 60 + t.getSecili(1))).show();
    }

    /** The quieter button under the page's own: a way to stop, to look again. */
    final View ikincil(int ad, Runnable r) {
        ParcaDugme b = new ParcaDugme(this).tur(ParcaDugme.Tur.IKINCIL).boy(ParcaDugme.Boy.COK_BUYUK).yazi(getString(ad))
                .tamGenislik(true).koyu(mKoyu);
        b.setOnClickListener(v -> r.run());
        // the part keeps 8 dp around its body for the press: the body itself is as wide as the cards
        FrameLayout f = new FrameLayout(this);
        f.setClipChildren(false);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -2);
        lp.leftMargin = lp.rightMargin = dp(-8f);
        f.addView(b, lp);
        return f;
    }

    final int dp(float v) {
        return Math.round(v * d);
    }
}
