/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services.guncelleme;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.text.format.Formatter;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.loxy.common.LoxyButtonView;
import com.loxy.common.LoxyDesign;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySprings;
import com.loxy.common.LoxySwitchView;
import com.loxy.common.OneUICollapsingHeaderHelper;
import com.loxy.services.R;

import java.util.List;

/**
 * Settings → Sistem → Sistem güncellemesi (android.settings.SYSTEM_UPDATE_SETTINGS): the one place for every Loxy
 * update — system, features, apps. The top third is the viewing area (title + state, nothing to touch); below it
 * the updates on offer, the two actions and the three update settings. No version strings, nothing invented: only
 * what the signed list on the server offers.
 */
public class GuncellemeEkrani extends Activity implements GuncellemeYoneticisi.Dinleyici {

    private GuncellemeYoneticisi mY;
    private TextView mDurumYazisi;
    private LinearLayout mListe;
    private TextView mListeBasligi;
    private LoxyButtonView mHepsi;
    private TextView mSonDenetim;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        mY = GuncellemeYoneticisi.al(this);
        Context c = this;
        FrameLayout kok = new FrameLayout(c);
        kok.setBackgroundColor(LoxyDesign.bg(c));
        ScrollView kaydir = new ScrollView(c);
        kaydir.setFillViewport(true);
        kaydir.setClipToPadding(false);
        LinearLayout sutun = new LinearLayout(c);
        sutun.setOrientation(LinearLayout.VERTICAL);
        int y16 = dp(16);
        sutun.setPadding(y16, 0, y16, dp(32));
        kaydir.addView(sutun, new ViewGroup.LayoutParams(-1, -2));
        kok.addView(kaydir, new FrameLayout.LayoutParams(-1, -1));

        // viewing area: the top third holds only the title and the state
        FrameLayout alan = new FrameLayout(c);
        LinearLayout baslik = new LinearLayout(c);
        baslik.setOrientation(LinearLayout.VERTICAL);
        TextView buyuk = yazi(c, LoxyDesign.TYPE_VIEWING_TITLE, LoxyDesign.WEIGHT_LARGE_TITLE, true);
        mDurumYazisi = yazi(c, LoxyDesign.TYPE_VIEWING_SUBTITLE, LoxyDesign.WEIGHT_BODY, false);
        baslik.addView(buyuk);
        baslik.addView(mDurumYazisi);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        blp.bottomMargin = dp(24);
        blp.leftMargin = dp(8);
        alan.addView(baslik, blp);
        sutun.addView(alan, new LinearLayout.LayoutParams(-1, OneUICollapsingHeaderHelper.getViewingAreaHeight(c)));
        OneUICollapsingHeaderHelper.setupViewingArea(alan, buyuk, mDurumYazisi,
                getString(R.string.guncelleme_baslik), "");
        OneUICollapsingHeaderHelper.attachScrollListener(kaydir, buyuk, mDurumYazisi, null);

        // what is on offer
        mListeBasligi = grupBasligi(c, getString(R.string.guncelleme_hazir_baslik));
        sutun.addView(mListeBasligi);
        mListe = new LinearLayout(c);
        mListe.setOrientation(LinearLayout.VERTICAL);
        sutun.addView(mListe, new LinearLayout.LayoutParams(-1, -2));

        // actions
        LinearLayout dugmeler = new LinearLayout(c);
        dugmeler.setOrientation(LinearLayout.HORIZONTAL);
        dugmeler.setGravity(Gravity.CENTER_HORIZONTAL);
        LoxyButtonView denetle = new LoxyButtonView(c);
        denetle.setKind(LoxyButtonView.TINTED);
        denetle.setLabel(getString(R.string.guncelleme_denetle));
        denetle.setOnClickListener(v -> mY.denetle());
        mHepsi = new LoxyButtonView(c);
        mHepsi.setKind(LoxyButtonView.FILLED);
        mHepsi.setLabel(getString(R.string.guncelleme_hepsini));
        mHepsi.setOnClickListener(v -> mY.hepsiniKur());
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(0, dp(48), 1f);
        dlp.setMargins(dp(4), dp(16), dp(4), dp(8));
        dugmeler.addView(denetle, dlp);
        dugmeler.addView(mHepsi, new LinearLayout.LayoutParams(dlp));
        sutun.addView(dugmeler, new LinearLayout.LayoutParams(-1, -2));

        // the three update settings
        sutun.addView(grupBasligi(c, getString(R.string.guncelleme_ayarlar)));
        sutun.addView(anahtarSatiri(c, 0, 3, R.string.guncelleme_otomatik_denetle,
                R.string.guncelleme_otomatik_denetle_ozet, GuncellemeYoneticisi.AYAR_DENETLE));
        sutun.addView(anahtarSatiri(c, 1, 3, R.string.guncelleme_otomatik_uygulama,
                R.string.guncelleme_otomatik_uygulama_ozet, GuncellemeYoneticisi.AYAR_OTOMATIK));
        sutun.addView(anahtarSatiri(c, 2, 3, R.string.guncelleme_yalniz_wifi, 0, GuncellemeYoneticisi.AYAR_WIFI));

        mSonDenetim = yazi(c, LoxyDesign.TYPE_ROW_SUMMARY, LoxyDesign.WEIGHT_BODY, false);
        mSonDenetim.setTextColor(LoxyDesign.textTertiary(c));
        mSonDenetim.setGravity(Gravity.CENTER_HORIZONTAL);
        mSonDenetim.setPadding(0, dp(20), 0, 0);
        sutun.addView(mSonDenetim, new LinearLayout.LayoutParams(-1, -2));

        kok.setOnApplyWindowInsetsListener((v, ins) -> {
            android.graphics.Insets s = ins.getInsets(WindowInsets.Type.systemBars());
            kaydir.setPadding(s.left, s.top, s.right, s.bottom);
            return WindowInsets.CONSUMED;
        });
        setContentView(kok);
        // light theme: dark status / navigation icons over the white page
        if (LoxyDesign.theme(c) == LoxyDesign.THEME_LIGHT && getWindow().getInsetsController() != null) {
            int acik = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            getWindow().getInsetsController().setSystemBarsAppearance(acik, acik);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        mY.dinle(this);
        degisti();
        // opening the page is asking: look at the server unless it was just done
        if (System.currentTimeMillis() - mY.sonDenetim() > 60_000 && !mY.denetleniyor()) mY.denetle();
    }

    @Override
    protected void onStop() {
        mY.birak(this);
        super.onStop();
    }

    // ------------------------------------------------------------------ state → views

    @Override
    public void degisti() {
        List<GuncellemeBildirimi.Oge> l = mY.sunulan();
        int bekleyen = 0;
        mListe.removeAllViews();
        for (int i = 0; i < l.size(); i++) {
            GuncellemeBildirimi.Oge g = l.get(i);
            GuncellemeYoneticisi.Durum d = mY.durum(g);
            if (d.asama != GuncellemeYoneticisi.KURULDU && d.asama != GuncellemeYoneticisi.YENIDEN_BASLAT) bekleyen++;
            mListe.addView(ogeSatiri(this, i, l.size(), g, d));
        }
        String durum;
        if (mY.denetleniyor()) durum = getString(R.string.guncelleme_denetleniyor);
        else if (mY.denetimHatasi() != null) durum = mY.denetimHatasi();
        else if (bekleyen > 0) durum = getString(R.string.guncelleme_hazir, bekleyen);
        else if (mY.sonDenetim() > 0) durum = getString(R.string.guncelleme_guncel);
        else durum = "";
        mDurumYazisi.setText(durum);
        mDurumYazisi.setVisibility(durum.isEmpty() ? View.GONE : View.VISIBLE);
        mListeBasligi.setVisibility(l.isEmpty() ? View.GONE : View.VISIBLE);
        mHepsi.setVisibility(bekleyen > 1 ? View.VISIBLE : View.GONE);
        long son = mY.sonDenetim();
        mSonDenetim.setText(getString(R.string.guncelleme_son_denetim, son > 0
                ? DateUtils.getRelativeTimeSpanString(son, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
                : getString(R.string.guncelleme_hic)));
    }

    private View ogeSatiri(Context c, int sira, int toplam, GuncellemeBildirimi.Oge g,
            GuncellemeYoneticisi.Durum d) {
        LinearLayout kart = new LinearLayout(c);
        kart.setOrientation(LinearLayout.VERTICAL);
        kart.setBackground(OneUICollapsingHeaderHelper.createGroupedCardDrawable(c, sira, toplam));
        kart.setPadding(dp(20), dp(14), dp(16), dp(14));

        LinearLayout ust = new LinearLayout(c);
        ust.setOrientation(LinearLayout.HORIZONTAL);
        ust.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout sol = new LinearLayout(c);
        sol.setOrientation(LinearLayout.VERTICAL);
        TextView ad = yazi(c, LoxyDesign.TYPE_ROW, LoxyDesign.WEIGHT_ROW, true);
        ad.setText(g.baslik);
        TextView ozet = yazi(c, LoxyDesign.TYPE_ROW_SUMMARY, LoxyDesign.WEIGHT_BODY, false);
        String tur = getString(g.tur == GuncellemeBildirimi.TUR_SISTEM ? R.string.guncelleme_tur_sistem
                : g.tur == GuncellemeBildirimi.TUR_OZELLIK ? R.string.guncelleme_tur_ozellik
                : R.string.guncelleme_tur_uygulama);
        String alt = tur + " · " + Formatter.formatShortFileSize(c, g.boyut);
        if (d.asama == GuncellemeYoneticisi.HATA && d.hata != null) alt = d.hata;
        else if (!TextUtils.isEmpty(g.notlar)) alt += "\n" + g.notlar;
        ozet.setText(alt);
        if (d.asama == GuncellemeYoneticisi.HATA) ozet.setTextColor(LoxyButtonView.DESTRUCTIVE_RED);
        sol.addView(ad);
        sol.addView(ozet);
        ust.addView(sol, new LinearLayout.LayoutParams(0, -2, 1f));

        int asama = d.asama;
        if (asama == GuncellemeYoneticisi.HAZIR || asama == GuncellemeYoneticisi.HATA) {
            LoxyButtonView kur = new LoxyButtonView(c);
            kur.setKind(LoxyButtonView.TINTED);
            kur.setLabel(getString(R.string.guncelleme_kur));
            kur.setOnClickListener(v -> mY.kur(g));
            ust.addView(kur, new LinearLayout.LayoutParams(-2, dp(36)));
        } else {
            TextView s = yazi(c, LoxyDesign.TYPE_ROW_SUMMARY, LoxyDesign.WEIGHT_TITLE, false);
            s.setText(asamaAdi(asama));
            s.setTextColor(asama == GuncellemeYoneticisi.KURULDU ? LoxyDesign.textSecondary(c) : LoxyDesign.accent(c));
            ust.addView(s, new LinearLayout.LayoutParams(-2, -2));
        }
        kart.addView(ust, new LinearLayout.LayoutParams(-1, -2));

        if (asama == GuncellemeYoneticisi.INIYOR || asama == GuncellemeYoneticisi.DOGRULANIYOR
                || asama == GuncellemeYoneticisi.KURULUYOR) {
            Cubuk cubuk = cubuk(g.anahtar());
            if (cubuk.getParent() != null) ((ViewGroup) cubuk.getParent()).removeView(cubuk);
            cubuk.hedef(d.ilerleme);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, dp(6));
            clp.topMargin = dp(10);
            kart.addView(cubuk, clp);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = sira == 0 ? 0 : dp(2);
        kart.setLayoutParams(lp);
        return kart;
    }

    private String asamaAdi(int a) {
        switch (a) {
            case GuncellemeYoneticisi.INIYOR:
                return getString(R.string.guncelleme_iniyor);
            case GuncellemeYoneticisi.DOGRULANIYOR:
                return getString(R.string.guncelleme_dogrulaniyor);
            case GuncellemeYoneticisi.KURULUYOR:
                return getString(R.string.guncelleme_kuruluyor);
            case GuncellemeYoneticisi.KURULDU:
                return getString(R.string.guncelleme_kuruldu);
            case GuncellemeYoneticisi.YENIDEN_BASLAT:
                return getString(R.string.guncelleme_yeniden_baslat);
            default:
                return "";
        }
    }

    // the bars outlive the rebuilt rows, so their springs keep running smoothly between updates
    private final java.util.HashMap<String, Cubuk> mCubuklar = new java.util.HashMap<>();

    private Cubuk cubuk(String anahtar) {
        Cubuk c = mCubuklar.get(anahtar);
        if (c == null) {
            c = new Cubuk(this);
            mCubuklar.put(anahtar, c);
        }
        return c;
    }

    /** A capsule progress bar whose fill follows the download on a spring. */
    private static final class Cubuk extends View {
        private final Paint mP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mR = new RectF();
        private final LoxySpringValue mDeger;

        Cubuk(Context c) {
            super(c);
            mDeger = new LoxySpringValue(0f, LoxySprings.BASELINE, (v, hz, s) -> invalidate());
        }

        void hedef(float f) {
            mDeger.animateTo(Math.max(0f, Math.min(1f, f)));
        }

        @Override
        protected void onDraw(Canvas c) {
            float h = getHeight();
            float r = h / 2f;
            mP.setColor(LoxyDesign.withAlpha(LoxyDesign.textPrimary(getContext()), 0.12f));
            mR.set(0, 0, getWidth(), h);
            c.drawRoundRect(mR, r, r, mP);
            float w = Math.max(h, getWidth() * mDeger.value());
            mP.setColor(LoxyDesign.accent(getContext()));
            mR.set(0, 0, w, h);
            c.drawRoundRect(mR, r, r, mP);
        }
    }

    // ------------------------------------------------------------------ pieces

    private View anahtarSatiri(Context c, int sira, int toplam, int baslik, int ozet, String ayar) {
        LinearLayout satir = new LinearLayout(c);
        satir.setOrientation(LinearLayout.HORIZONTAL);
        satir.setGravity(Gravity.CENTER_VERTICAL);
        satir.setBackground(OneUICollapsingHeaderHelper.createGroupedCardDrawable(c, sira, toplam));
        satir.setPadding(dp(20), dp(14), dp(16), dp(14));
        LinearLayout sol = new LinearLayout(c);
        sol.setOrientation(LinearLayout.VERTICAL);
        TextView ad = yazi(c, LoxyDesign.TYPE_ROW, LoxyDesign.WEIGHT_ROW, true);
        ad.setText(baslik);
        sol.addView(ad);
        if (ozet != 0) {
            TextView o = yazi(c, LoxyDesign.TYPE_ROW_SUMMARY, LoxyDesign.WEIGHT_BODY, false);
            o.setText(ozet);
            sol.addView(o);
        }
        satir.addView(sol, new LinearLayout.LayoutParams(0, -2, 1f));
        LoxySwitchView anahtar = new LoxySwitchView(c);
        anahtar.setChecked(mY.ayar(ayar, true), false, false);
        anahtar.setOnCheckedChangeListener((v, acik, kullanici) -> {
            if (kullanici) mY.ayarla(ayar, acik);
        });
        satir.setOnClickListener(v -> anahtar.toggle());
        satir.addView(anahtar, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = sira == 0 ? 0 : dp(2);
        satir.setLayoutParams(lp);
        return satir;
    }

    private TextView grupBasligi(Context c, String s) {
        TextView t = yazi(c, LoxyDesign.TYPE_GROUP_HEADER, LoxyDesign.WEIGHT_TITLE, false);
        t.setText(s);
        t.setPadding(dp(20), dp(24), dp(20), dp(8));
        return t;
    }

    private TextView yazi(Context c, float sp, int agirlik, boolean birincil) {
        TextView t = new TextView(c);
        t.setTextSize(sp);
        t.setTypeface(Typeface.create(Typeface.create(LoxyDesign.FONT_FAMILY, Typeface.NORMAL), agirlik, false));
        t.setTextColor(birincil ? LoxyDesign.textPrimary(c) : LoxyDesign.textSecondary(c));
        return t;
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
