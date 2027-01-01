/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services.guncelleme;

import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.text.format.Formatter;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.parca.ParcaBekleme;
import com.loxy.parca.ParcaBolum;
import com.loxy.parca.ParcaIlerleme;
import com.loxy.parca.ParcaSatir;
import com.loxy.parca.ParcaSayfaUstu;
import com.loxy.parca.ParcaTekerlek;
import com.loxy.parca.ParcaUyari;
import com.loxy.parca.ParcaYay;
import com.loxy.services.R;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * Yazılım güncellemesi → İndir ve kur (item 416): one page that goes along with the update. It looks for one, says what it
 * brings, shows how far it has come, asks when it may go in, and after the restart what became of it. One thing at a time,
 * one button for it.
 */
public class GuncellemeAkisi extends GuncellemeSayfasi implements GuncellemeYoneticisi.Dinleyici {

    private static final int[] ANA = LoxyColors.BLUE;
    private static final int BU_GECE = 0;
    private static final int SIMDI = 1;
    private static final int KENDIM = 2;
    /** Notes shown on the page itself; the rest is one tap away. */
    private static final int NOT_SAYISI = 5;

    private GuncellemeYoneticisi mY;
    private LinearLayout mYer;
    /** What stands on the page now; it is built anew only when that changes, not at every step of a download. */
    private String mGorunen;
    private TextView mYuzde;
    private ParcaIlerleme mIlerleme;
    private ParcaSatir mBaglanti;
    private int mNeZaman = BU_GECE;
    /** The user's own time, minutes of the day; an hour from now until they turn the wheel. */
    private int mSaat = -1;
    private LoxySpringValue mGelis;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        mY = GuncellemeYoneticisi.al(this);
        if (b != null) {
            mNeZaman = b.getInt("ne_zaman", BU_GECE);
            mSaat = b.getInt("saat", -1);
        }
        sayfa(getString(R.string.guncelleme_indir_kur));
        mYer = yer(0f);
    }

    @Override
    protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putInt("ne_zaman", mNeZaman);
        b.putInt("saat", mSaat);
    }

    @Override
    protected void onStart() {
        super.onStart();
        mY.dinle(this);
        // opening the page is asking: look at the server unless it was just done
        if (System.currentTimeMillis() - mY.sonDenetim() > 60_000 && !mY.denetleniyor()) mY.denetle();
        degisti();
    }

    @Override
    protected void onStop() {
        mY.birak(this);
        super.onStop();
    }

    // ------------------------------------------------------------------ state → page

    @Override
    public void degisti() {
        if (isDestroyed()) return;
        GuncellemeBildirimi.Oge g = mY.sistem();
        GuncellemeYoneticisi.Durum s = g == null ? null : mY.durum(g);
        GuncellemeYoneticisi.Sonuc son = mY.sonuc();
        int asama = s == null ? -1 : s.asama;
        if (asama == GuncellemeYoneticisi.INIYOR) {
            iniyor(g, s);
        } else if (asama == GuncellemeYoneticisi.DOGRULANIYOR) {
            if (yeni("denetleniyor", R.string.guncelleme_yeni)) {
                bekliyor(R.string.guncelleme_denetleniyor, R.string.guncelleme_denetleniyor_alt);
            }
        } else if (asama == GuncellemeYoneticisi.KURULUYOR || asama == GuncellemeYoneticisi.YENIDEN_BASLAT) {
            hazirlaniyor(s);
        } else if (asama == GuncellemeYoneticisi.HATA) {
            olmadi(s.hata, () -> mY.kur(g));
        } else if (son != null && !son.oldu) {
            olmadi(son.neden, mY::sonucGoruldu);
        } else if (asama == GuncellemeYoneticisi.INDI) {
            if (mY.plan() == GuncellemeYoneticisi.PLAN_YOK) neZaman(g);
            else planlandi(g);
        } else if (s != null) {
            yeniSurum(g, s.ilerleme > 0f);
        } else if (son != null) {
            guncellendi();
        } else if (mY.denetleniyor()) {
            if (yeni("bakiliyor", R.string.guncelleme_indir_kur)) {
                bekliyor(R.string.guncelleme_bakiliyor, R.string.guncelleme_bakiliyor_alt);
            }
        } else if (mY.denetimHatasi() != null) {
            ulasilamadi(mY.denetimHatasi());
        } else {
            guncel();
        }
    }

    /** False while [ne] is already what the page shows; otherwise the page is empty and called [ad]. */
    private boolean yeni(String ne, int ad) {
        if (ne.equals(mGorunen)) return false;
        boolean ilk = mGorunen == null;
        mGorunen = ne;
        mYuzde = null;
        mIlerleme = null;
        mBaglanti = null;
        ad(getString(ad));
        mYer.removeAllViews();
        if (mGelis != null) mGelis.stop();
        mYer.setAlpha(1f);
        mYer.setTranslationY(0f);
        if (!ilk && !ParcaYay.hareketAzalt(this)) {
            // the next step rises into its place on one spring
            mGelis = new LoxySpringValue(0f, ParcaYay.SAYFA, (v, hiz, durdu) -> {
                mYer.setAlpha(Math.max(0f, Math.min(1f, v)));
                mYer.setTranslationY((1f - v) * 14f * d);
            });
            mYer.setAlpha(0f);
            mYer.setTranslationY(14f * d);
            mGelis.animateTo(1f);
        }
        return true;
    }

    private void guncel() {
        GuncellemeYoneticisi.Gecmis bu = mY.sonKurulan();
        if (!yeni("guncel" + mY.sonDenetim(), R.string.guncelleme_indir_kur)) return;
        ParcaSayfaUstu u = ust(mYer);
        u.satir(u.hal(getString(R.string.guncelleme_guncel), getString(R.string.guncelleme_son_bakis, yakin(mY.sonDenetim()))));
        ParcaBolum b = bolum(mYer, null);
        if (bu != null && bu.baslik != null) deger(b, R.string.guncelleme_surum, bu.baslik);
        deger(b, R.string.guncelleme_android, Build.VERSION.RELEASE);
        String yama = yama(Build.VERSION.SECURITY_PATCH);
        if (yama != null) deger(b, R.string.guncelleme_yama, yama);
        ust(mYer).satir(56f, ikincil(R.string.guncelleme_yeniden_bak, mY::denetle));
    }

    private void yeniSurum(GuncellemeBildirimi.Oge g, boolean yarim) {
        if (!yeni("var" + g.surum + yarim, R.string.guncelleme_yeni)) return;
        String boy = Formatter.formatShortFileSize(this, g.boyut);
        ParcaSayfaUstu u = ust(mYer);
        kimlik(u, g.baslik, getString(R.string.guncelleme_tarihli, tarih(g.surum * 1000)));
        String yama = yama(g.yama);
        u.satir(yama == null ? u.yanyana(new String[] {boy}, new String[] {getString(R.string.guncelleme_boyut)})
                : u.yanyana(new String[] {boy, yama}, new String[] {getString(R.string.guncelleme_boyut), getString(R.string.guncelleme_yama)}));
        yenilikler(mYer, getString(R.string.guncelleme_neler_yeni), g.notlar, NOT_SAYISI, () -> startActivity(
                new Intent(this, GuncellemeAltEkrani.class).putExtra(GuncellemeAltEkrani.NE, GuncellemeAltEkrani.NOTLAR)));
        dipnot(R.string.guncelleme_veriler);
        ParcaSayfaUstu alt = ust(mYer);
        alt.satir(56f, alt.eylem(getString(yarim ? R.string.guncelleme_surdur : R.string.guncelleme_indir), ANA, () -> indirilsinMi(g, boy)));
    }

    private void iniyor(GuncellemeBildirimi.Oge g, GuncellemeYoneticisi.Durum s) {
        if (yeni("iniyor", R.string.guncelleme_yeni)) {
            ParcaSayfaUstu u = ust(mYer);
            View sayi = u.buyukSayi("%", "0", null, null);
            mYuzde = sayi.findViewById(ParcaSayfaUstu.SAYI);
            mIlerleme = new ParcaIlerleme(this, mKoyu).renk(ANA).oran(s.ilerleme, true);
            u.satir(sayi);
            u.satir(mIlerleme);
            ParcaBolum b = bolum(mYer, null);
            deger(b, R.string.guncelleme_surum, g.baslik);
            mBaglanti = deger(b, R.string.guncelleme_baglanti, "");
            b.satir(getString(R.string.guncelleme_cikabilirsin)).alt(getString(R.string.guncelleme_cikabilirsin_alt));
            ust(mYer).satir(56f, ikincil(R.string.guncelleme_duraklat, mY::durdur));
        }
        mYuzde.setText(String.valueOf((int) (s.ilerleme * 100)));
        mBaglanti.alt(getString(mY.olculu() ? R.string.guncelleme_mobil : R.string.guncelleme_wifi));
        mIlerleme.oran(s.ilerleme, false)
                .alt(GuncellemeYoneticisi.inen(this, g, Math.round((double) s.ilerleme * g.boyut), s.kalan));
    }

    private void hazirlaniyor(GuncellemeYoneticisi.Durum s) {
        if (yeni("hazirlaniyor", R.string.guncelleme_kuruluyor)) {
            ParcaSayfaUstu u = ust(mYer);
            View sayi = u.buyukSayi("%", "0", null, null);
            mYuzde = sayi.findViewById(ParcaSayfaUstu.SAYI);
            mIlerleme = new ParcaIlerleme(this, mKoyu).renk(ANA).alt(getString(R.string.guncelleme_hazirlaniyor_alt));
            u.satir(sayi);
            u.satir(mIlerleme);
        }
        mYuzde.setText(String.valueOf((int) (s.ilerleme * 100)));
        mIlerleme.oran(s.ilerleme, false);
    }

    /** It is here: tonight while everybody sleeps, at once, or whenever the user says. */
    private void neZaman(GuncellemeBildirimi.Oge g) {
        if (!yeni("hazir" + g.surum + mNeZaman, R.string.guncelleme_hazir)) return;
        ParcaSayfaUstu u = ust(mYer);
        u.satir(u.sozler(getString(R.string.guncelleme_hazir_alt)));
        ParcaBolum b = bolum(mYer, getString(R.string.guncelleme_ne_zaman)).dipnot(getString(R.string.guncelleme_pil_az));
        b.satir(getString(R.string.guncelleme_bu_gece)).alt(gece(mY));
        b.satir(getString(R.string.guncelleme_simdi));
        ParcaSatir kendim = b.satir(getString(R.string.guncelleme_kendim));
        b.tekSecim(mNeZaman, (bolum, i) -> {
            mNeZaman = i;
            degisti();
        });
        if (mNeZaman == KENDIM) {
            if (mSaat < 0) {
                Calendar c = Calendar.getInstance();
                c.add(Calendar.HOUR_OF_DAY, 1);
                mSaat = c.get(Calendar.HOUR_OF_DAY) * 60;
            }
            ParcaTekerlek t = ParcaTekerlek.saat(this, mSaat / 60, mSaat % 60);
            t.setKoyu(mKoyu);
            Runnable goster = () -> kendim.alt(yakin(sonraki(mSaat))).altRengi(LoxyColors.words(ANA, mKoyu));
            t.setDinleyici((x, sutun, i) -> {
                mSaat = t.getSecili(0) * 60 + t.getSecili(1);
                goster.run();
            });
            goster.run();
            ust(mYer).satir(t);
        }
        ParcaSayfaUstu alt = ust(mYer);
        alt.satir(56f, alt.eylem(getString(mNeZaman == BU_GECE ? R.string.guncelleme_bu_gece_kur
                : mNeZaman == SIMDI ? R.string.guncelleme_simdi_kur : R.string.guncelleme_bu_saatte_kur), ANA, () -> {
            if (mNeZaman == BU_GECE) mY.planla(GuncellemeYoneticisi.PLAN_GECE, 0);
            else if (mNeZaman == KENDIM) mY.planla(GuncellemeYoneticisi.PLAN_SAAT, sonraki(mSaat));
            else kurulsunMu(g);
        }));
    }

    private void planlandi(GuncellemeBildirimi.Oge g) {
        boolean gece = mY.plan() == GuncellemeYoneticisi.PLAN_GECE;
        if (!yeni("plan" + mY.plan() + mY.planZamani() + mY.geceBasi() + "-" + mY.geceSonu(), R.string.guncelleme_hazir)) return;
        ParcaSayfaUstu u = ust(mYer);
        u.satir(u.hal(planli(mY), gece ? gece(mY) : getString(R.string.guncelleme_planli_alt)));
        ParcaBolum b = bolum(mYer, null).dipnot(getString(R.string.guncelleme_kilit_notu));
        deger(b, R.string.guncelleme_surum, g.baslik);
        ParcaSayfaUstu alt = ust(mYer).ara(12f);
        alt.satir(56f, alt.eylem(getString(R.string.guncelleme_simdi_kur), ANA, () -> kurulsunMu(g)));
        alt.satir(56f, ikincil(R.string.guncelleme_vazgec, () -> mY.planla(GuncellemeYoneticisi.PLAN_YOK, 0)));
    }

    private void guncellendi() {
        GuncellemeYoneticisi.Gecmis bu = mY.sonKurulan();
        if (!yeni("guncellendi", R.string.guncelleme_baslik)) return;
        ParcaSayfaUstu u = ust(mYer);
        String ad = bu == null || bu.baslik == null ? null : bu.baslik;
        // the sign of the update screen once more, from the same code
        u.satir(u.ortada(SahneGorunumu.isaret(this, mY.ekran()), 176f, 176f, getString(R.string.guncelleme_guncellendi), ad));
        if (bu != null) {
            yenilikler(mYer, getString(R.string.guncelleme_neler_yeni), bu.notlar, NOT_SAYISI, () -> startActivity(
                    new Intent(this, GuncellemeAltEkrani.class).putExtra(GuncellemeAltEkrani.NE, GuncellemeAltEkrani.SURUM)));
        }
        ParcaSayfaUstu alt = ust(mYer);
        alt.satir(56f, alt.eylem(getString(R.string.guncelleme_tamam), ANA, () -> {
            mY.sonucGoruldu();
            finishAfterTransition();
        }));
    }

    private void olmadi(String neden, Runnable yeniden) {
        if (!yeni("olmadi" + neden, R.string.guncelleme_indir_kur)) return;
        ParcaSayfaUstu u = ust(mYer);
        u.satir(u.hal(getString(R.string.guncelleme_olmadi), getString(R.string.guncelleme_olmadi_alt)));
        ParcaBolum b = bolum(mYer, getString(R.string.guncelleme_neden));
        for (String s : satirlar(neden)) b.satir(s);
        ParcaSayfaUstu alt = ust(mYer);
        alt.satir(56f, alt.eylem(getString(R.string.guncelleme_yeniden_dene), ANA, yeniden));
    }

    private void ulasilamadi(String hata) {
        if (!yeni("ulasilamadi" + hata, R.string.guncelleme_indir_kur)) return;
        boolean yol = hata.equals(getString(R.string.guncelleme_ulasilamadi));
        ParcaSayfaUstu u = ust(mYer);
        u.satir(u.hal(getString(yol ? R.string.guncelleme_ulasilamadi : R.string.guncelleme_guvenilmedi),
                yol ? getString(R.string.guncelleme_ulasilamadi_alt) : hata));
        ParcaSayfaUstu alt = ust(mYer);
        alt.satir(56f, alt.eylem(getString(R.string.guncelleme_yeniden_dene), ANA, mY::denetle));
    }

    // ------------------------------------------------------------------ pieces

    private void bekliyor(int ad, int alt) {
        ParcaBekleme isaret = new ParcaBekleme(LoxyColors.ramp(mKoyu).labelPrimary);
        ImageView v = new ImageView(this);
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        v.setImageDrawable(isaret);
        isaret.start();
        ParcaSayfaUstu u = ust(mYer);
        u.satir(u.ortada(v, 56f, 56f, getString(ad), getString(alt)));
    }

    private ParcaSatir deger(ParcaBolum b, int ad, String deger) {
        return b.satir(getString(ad)).alt(deger).altRengi(LoxyColors.words(ANA, mKoyu));
    }

    /** Small print above the page's button. */
    private void dipnot(int ne) {
        bolum(mYer, null).dipnot(getString(ne));
    }

    /** "2026-12-05" as this phone writes a date; null for what is no date. */
    private String yama(String s) {
        if (s == null || s.isEmpty()) return null;
        try {
            return tarih(LocalDate.parse(s).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli());
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /** The next time the clock shows [dakika]. */
    private static long sonraki(int dakika) {
        Calendar c = Calendar.getInstance();
        long simdi = c.getTimeInMillis();
        c.set(Calendar.HOUR_OF_DAY, dakika / 60);
        c.set(Calendar.MINUTE, dakika % 60);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        if (c.getTimeInMillis() <= simdi) c.add(Calendar.DAY_OF_MONTH, 1);
        return c.getTimeInMillis();
    }

    // ------------------------------------------------------------------ questions

    private void indirilsinMi(GuncellemeBildirimi.Oge g, String boy) {
        if (!mY.olculu()) {
            mY.kur(g);
            return;
        }
        sor(getString(R.string.guncelleme_mobil_baslik), getString(R.string.guncelleme_mobil_metin, boy),
                R.string.guncelleme_mobil_bekle, () -> GuncellemeIsi.indirmeyiPlanla(this), R.string.guncelleme_indir, () -> mY.kur(g));
    }

    private void kurulsunMu(GuncellemeBildirimi.Oge g) {
        if (!mY.pilYeter()) {
            List<ParcaUyari.Dugme> l = new ArrayList<>();
            l.add(new ParcaUyari.Dugme(getString(R.string.guncelleme_tamam), ParcaUyari.DugmeTuru.BIRINCIL, null));
            ParcaUyari.uyari(mKok, getString(R.string.guncelleme_pil_baslik), getString(R.string.guncelleme_pil_az), l, true);
            return;
        }
        sor(getString(R.string.guncelleme_sor_baslik), getString(R.string.guncelleme_sor_metin),
                R.string.guncelleme_sonra, null, R.string.guncelleme_simdi_kur, () -> mY.sistemiKur(g));
    }

    private void sor(String baslik, String metin, int hayir, Runnable hayirsa, int evet, Runnable evetse) {
        List<ParcaUyari.Dugme> l = new ArrayList<>();
        l.add(new ParcaUyari.Dugme(getString(hayir), ParcaUyari.DugmeTuru.IPTAL, hayirsa));
        l.add(new ParcaUyari.Dugme(getString(evet), ParcaUyari.DugmeTuru.BIRINCIL, evetse));
        ParcaUyari.uyari(mKok, baslik, metin, l, true);
    }
}
