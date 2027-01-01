/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services.guncelleme;

import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemProperties;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.format.Formatter;
import android.text.style.ForegroundColorSpan;
import android.util.Log;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.loxy.common.LoxyColors;
import com.loxy.parca.ParcaBolum;
import com.loxy.parca.ParcaDugme;
import com.loxy.parca.ParcaIlerleme;
import com.loxy.parca.ParcaSatir;
import com.loxy.parca.ParcaSayfaUstu;
import com.loxy.parca.ParcaSegment;
import com.loxy.parca.ParcaYazi;
import com.loxy.services.R;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Yazılım güncellemesi → "Meraklılar için" (item 406.9): how apps are compiled after an update and at other times, how the
 * update screen looks, what the last installation did step by step and what is in a package. Every figure is read from the
 * phone; what it does not know yet is said to be unknown.
 */
public class GuncellemeMerakliEkrani extends GuncellemeSayfasi {

    private static final String TAG = "LoxyGuncelleme";
    private static final int[] ANA = LoxyColors.BLUE;

    private static final String NE = "ne";
    private static final String PROFIL = "profil";
    private static final String SECIM = "secim";
    private static final String DERLE = "derle";
    private static final String YUKLE = "yukle";
    private static final String EKRAN = "ekran";
    private static final String KURULUM = "kurulum";
    private static final String GUNLUK = "gunluk";
    private static final String PAKET = "paket";

    /** config/init.loxy.rc hands these on to ART. */
    private static final String GECE = "persist.loxy.derleme.gece";
    private static final String YUKLEME = "persist.loxy.derleme.yukle";
    private static final String[] YUKLEME_SUZGEC = {"verify", "speed-profile", "speed"};

    /** The installer's own record (native/kur): seconds, how much it matters, words; "s" lines are figures. */
    private static final File KAYIT = new File("/cache/recovery/loxy_kurulum");

    private GuncellemeYoneticisi mY;
    private String mNe;
    private LinearLayout mYer;
    private DexOlcusu mOlcu;
    private final Handler mAna = new Handler(Looper.getMainLooper());
    private final Map<String, ParcaSatir> mSatirlar = new HashMap<>();
    private boolean mHepsiGorunsun;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        mY = GuncellemeYoneticisi.al(this);
        mNe = getIntent().getStringExtra(NE);
        if (mNe == null) mNe = "";
        sayfa(getString(switch (mNe) {
            case PROFIL -> R.string.merakli_profil;
            case SECIM -> R.string.merakli_secim;
            case DERLE -> R.string.merakli_derle;
            case YUKLE -> R.string.merakli_yukle;
            case EKRAN -> R.string.merakli_ekran;
            case KURULUM -> R.string.merakli_kurulum;
            case GUNLUK -> R.string.merakli_gunluk;
            case PAKET -> R.string.merakli_paket;
            default -> R.string.merakli_baslik;
        }));
        mYer = yer(0f);
        switch (mNe) {
            case PROFIL:
            case SECIM:
                bakiliyor();
                new Thread(() -> {
                    DexOlcusu o = DexOlcusu.olc(getApplicationContext());
                    mAna.post(() -> {
                        mOlcu = o;
                        if (!isDestroyed()) kur();
                    });
                }, "loxy-dex-olcusu").start();
                break;
            case EKRAN:
                ekran();
                break;
            case GUNLUK:
                gunluk();
                break;
            case PAKET:
                paket();
                break;
            case YUKLE:
                yukle();
                break;
            default:
                break;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // these show what may have changed behind another page
        if (mNe.isEmpty() || mNe.equals(KURULUM) || (mNe.equals(PROFIL) && mOlcu != null)) kur();
        if (mNe.equals(DERLE)) mAna.post(mDerlemeyeBak);
    }

    @Override
    protected void onPause() {
        mAna.removeCallbacks(mDerlemeyeBak);
        super.onPause();
    }

    private void kur() {
        mYer.removeAllViews();
        switch (mNe) {
            case PROFIL:
                profil();
                break;
            case SECIM:
                secim();
                break;
            case KURULUM:
                kurulum();
                break;
            default:
                ana();
                break;
        }
    }

    private void git(String ne) {
        startActivity(new Intent(this, GuncellemeMerakliEkrani.class).putExtra(NE, ne));
    }

    private ParcaSatir satir(ParcaBolum b, int ad, String deger, String ne) {
        ParcaSatir r = b.satir(getString(ad)).alt(deger).altRengi(LoxyColors.words(ANA, mKoyu));
        if (ne != null) r.setOnClickListener(v -> git(ne));
        return r;
    }

    private void anahtar(ParcaBolum b, int ad, int alt, boolean acik, java.util.function.Consumer<Boolean> l) {
        ParcaSatir r = b.satir(getString(ad)).alt(getString(alt)).aksesuar(ParcaSatir.Aksesuar.ANAHTAR);
        r.anahtar().setChecked(acik, false);
        r.anahtar().setDinleyici((a, x) -> l.accept(x));
    }

    private String boy(long b) {
        return b < 0 ? getString(R.string.merakli_bilinmiyor) : Formatter.formatShortFileSize(this, b);
    }

    private String sure(double sn) {
        long s = Math.round(sn);
        return s < 60 ? getString(R.string.merakli_sn, s) : getString(R.string.merakli_dk_sn, s / 60, s % 60);
    }

    // ------------------------------------------------------------------ the page itself

    private void ana() {
        ParcaBolum sonra = bolum(mYer, getString(R.string.merakli_sonra));
        satir(sonra, R.string.merakli_profil, profilAdi(DexOlcusu.profil()), PROFIL);
        anahtar(sonra, R.string.merakli_sor, R.string.merakli_sor_alt, DexOlcusu.sorar(), DexOlcusu::sorsun);
        satir(sonra, R.string.merakli_ekran, getString(mY.ekran().equals("damla") ? R.string.merakli_damla : R.string.merakli_nokta), EKRAN);

        ParcaBolum kurulum = bolum(mYer, getString(R.string.merakli_guncelleme));
        Map<String, Double> o = olculer(kayit());
        satir(kurulum, R.string.merakli_kurulum, o.containsKey("yaz")
                ? getString(R.string.guncelleme_tarih_saat, tarih(KAYIT.lastModified()), sure(o.get("dene") + o.get("yaz") + o.get("oku")))
                : getString(R.string.merakli_kurulum_yok), KURULUM);
        GuncellemeBildirimi.Oge g = mY.paket();
        satir(kurulum, R.string.merakli_paket, g == null ? getString(R.string.merakli_telefondaki)
                : getString(R.string.guncelleme_tarih_saat, g.baslik, boy(g.boyut)), PAKET);

        ParcaBolum p = bolum(mYer, getString(R.string.merakli_performans));
        p.satir(getString(R.string.merakli_derle)).alt(getString(R.string.merakli_derle_alt)).setOnClickListener(v -> git(DERLE));
        anahtar(p, R.string.merakli_gece, R.string.merakli_gece_alt, SystemProperties.getBoolean(GECE, true),
                acik -> SystemProperties.set(GECE, acik ? "1" : "0"));
        satir(p, R.string.merakli_yukle, getResources().getStringArray(R.array.merakli_yukle_adlar)[yukleme()], YUKLE);
    }

    private String profilAdi(String p) {
        return getResources().getStringArray(R.array.merakli_profil_adlar)[Arrays.asList(DexOlcusu.PROFILLER).indexOf(p)];
    }

    private void bakiliyor() {
        ParcaSayfaUstu u = ust(mYer);
        u.satir(u.hal(getString(R.string.merakli_bakiliyor), getString(R.string.guncelleme_bakiliyor_alt)));
    }

    // ------------------------------------------------------------------ how apps are compiled

    /** What a profile comes to on this phone stands on top; the four of them under it, by their names. */
    private void profil() {
        String p = DexOlcusu.profil();
        int no = Arrays.asList(DexOlcusu.PROFILLER).indexOf(p);
        ParcaSayfaUstu u = ust(mYer).ara(28f);
        Set<String> secili = DexOlcusu.secim();
        u.satir(toplam(p, secili));
        ParcaSegment s = new ParcaSegment(this);
        s.setKoyu(mKoyu);
        s.setOgeler(getResources().getStringArray(R.array.merakli_profil_adlar));
        s.setSecili(no);
        s.setDinleyici((x, i, kullanici) -> {
            if (!kullanici || i == Arrays.asList(DexOlcusu.PROFILLER).indexOf(DexOlcusu.profil())) return;
            DexOlcusu.profil(DexOlcusu.PROFILLER[i]);
            // the pill settles before the page under it changes
            x.postDelayed(this::kur, 260);
        });
        u.satir(44f, s);
        u.satir(u.sozler(getResources().getStringArray(R.array.merakli_profil_sozler)[no]));
        if (p.equals(DexOlcusu.OZEL)) {
            satir(bolum(mYer, null), R.string.merakli_secim, secili.isEmpty() ? getString(R.string.merakli_secim_bos)
                    : getResources().getQuantityString(R.plurals.merakli_uygulama, secili.size(), secili.size()), SECIM);
        }
        Map<String, String> son = DexOlcusu.sonuc();
        if (!son.containsKey("sonra")) return;
        ParcaBolum b = bolum(mYer, getString(R.string.merakli_son_derleme));
        int kac = Integer.parseInt(son.get("uygulama"));
        satir(b, R.string.merakli_derlenen, getResources().getQuantityString(R.plurals.merakli_uygulama, kac, kac), null);
        satir(b, R.string.merakli_ne_zaman, tarihSaat(Long.parseLong(son.get("zaman"))), null);
        satir(b, R.string.merakli_tahmin_gercek, getString(R.string.merakli_tahmin_gercek_alt, boy(Long.parseLong(son.get("tahmin"))),
                boy(Long.parseLong(son.get("sonra")))), null);
    }

    private View toplam(String profil, Set<String> secili) {
        long dex = 0;
        long sonra = 0;
        boolean belli = true;
        for (DexOlcusu.Uygulama a : mOlcu.uygulamalar) {
            if (profil.equals(DexOlcusu.OZEL) && !secili.contains(a.paket)) continue;
            dex += a.dex;
            long s = mOlcu.sonra(a, profil);
            belli &= s >= 0;
            sonra += Math.max(0, s);
        }
        return new ParcaSayfaUstu(this, mKoyu).yanyana(new String[] {boy(dex), boy(belli ? sonra : -1)},
                new String[] {getString(R.string.merakli_dex), getString(R.string.merakli_dex_sonra)});
    }

    /** The apps of the profile "own": touching one chooses it, and it is kept at once. */
    private void secim() {
        Set<String> secili = DexOlcusu.secim();
        ParcaSayfaUstu u = ust(mYer);
        LinearLayout sayilar = new LinearLayout(this);
        sayilar.addView(toplam(DexOlcusu.OZEL, secili), new LinearLayout.LayoutParams(-1, -2));
        u.satir(sayilar);
        mSatirlar.clear();
        ParcaBolum b = bolum(mYer, null);
        ParcaBolum kalan = null;
        boolean var = false;
        for (DexOlcusu.Uygulama a : mOlcu.uygulamalar) {
            if (!a.acilir && !mHepsiGorunsun && !secili.contains(a.paket)) {
                var = true;
                continue;
            }
            if (!a.acilir && kalan == null) kalan = bolum(mYer, getString(R.string.merakli_sistem_parcalari));
            ParcaSatir r = (a.acilir ? b : kalan).satir(a.ad)
                    .alt(getString(R.string.merakli_dex_satir, boy(a.dex), boy(mOlcu.sonra(a, DexOlcusu.OZEL))))
                    .aksesuar(ParcaSatir.Aksesuar.ONAY).secili(secili.contains(a.paket));
            r.setOnClickListener(v -> {
                boolean evet = !secili.contains(a.paket);
                if (evet) secili.add(a.paket);
                else secili.remove(a.paket);
                r.secili(evet);
                DexOlcusu.secim(secili);
                sayilar.removeAllViews();
                sayilar.addView(toplam(DexOlcusu.OZEL, secili), new LinearLayout.LayoutParams(-1, -2));
            });
        }
        if (!var) return;
        bolum(mYer, null).satir(getString(R.string.merakli_hepsini_goster)).setOnClickListener(v -> {
            mHepsiGorunsun = true;
            kur();
        });
    }

    private int yukleme() {
        int i = Arrays.asList(YUKLEME_SUZGEC).indexOf(SystemProperties.get(YUKLEME, YUKLEME_SUZGEC[1]));
        return i < 0 ? 1 : i;
    }

    private void yukle() {
        ParcaSayfaUstu u = ust(mYer);
        u.satir(u.sozler(getString(R.string.merakli_yukle_soru)));
        ParcaBolum b = bolum(mYer, null);
        String[] ad = getResources().getStringArray(R.array.merakli_yukle_adlar);
        String[] alt = getResources().getStringArray(R.array.merakli_yukle_sozler);
        for (int i = 0; i < ad.length; i++) b.satir(ad[i]).alt(alt[i]);
        b.tekSecim(yukleme(), (bolum, i) -> SystemProperties.set(YUKLEME, YUKLEME_SUZGEC[i]));
    }

    // ------------------------------------------------------------------ compiling right now

    private String mDerlemeHali;
    private ParcaIlerleme mIlerleme;
    private TextView mYuzde;
    private final Runnable mDerlemeyeBak = this::derlemeyeBak;

    /** LoxyDexPlan (system_server) does it and says how far it is: "3/96 WhatsApp", or nothing while it rests. */
    private void derlemeyeBak() {
        String hal = mY.derlemeHali();
        int kesik = hal.indexOf('/');
        int bosluk = hal.indexOf(' ');
        boolean surer = kesik > 0 && bosluk > kesik;
        String ne = surer ? "surer" : "durur" + DexOlcusu.sonuc().get("zaman");
        if (!ne.equals(mDerlemeHali)) {
            mDerlemeHali = ne;
            mYer.removeAllViews();
            ParcaSayfaUstu u = ust(mYer);
            if (surer) {
                View sayi = u.buyukSayi("%", "0", null, null);
                mYuzde = sayi.findViewById(ParcaSayfaUstu.SAYI);
                mIlerleme = new ParcaIlerleme(this, mKoyu).renk(ANA);
                u.satir(sayi);
                u.satir(mIlerleme);
                bolum(mYer, null).satir(getString(R.string.guncelleme_cikabilirsin)).alt(getString(R.string.merakli_derle_surer));
                u = ust(mYer);
                u.satir(56f, u.eylem(ParcaDugme.Tur.IKINCIL, getString(R.string.merakli_durdur), ANA, null, true, () -> mY.derlemeyiDurdur()));
            } else {
                u.satir(u.sozler(getString(R.string.merakli_derle_soz, profilAdi(DexOlcusu.profil()))));
                ParcaBolum b = bolum(mYer, null);
                satir(b, R.string.merakli_profil, profilAdi(DexOlcusu.profil()), PROFIL);
                u = ust(mYer);
                boolean bos = DexOlcusu.profil().equals(DexOlcusu.OZEL) && DexOlcusu.secim().isEmpty();
                u.satir(56f, u.eylem(ParcaDugme.Tur.BIRINCIL, getString(R.string.merakli_basla), ANA,
                        bos ? getString(R.string.merakli_secim_bos) : null, !bos, () -> mY.derle(DexOlcusu.profil())));
            }
        }
        if (surer) {
            try {
                int n = Integer.parseInt(hal.substring(0, kesik));
                int hepsi = Math.max(1, Integer.parseInt(hal.substring(kesik + 1, bosluk)));
                mYuzde.setText(String.valueOf(100 * n / hepsi));
                mIlerleme.oran(n / (float) hepsi, false).alt(getString(R.string.merakli_derleniyor, hal.substring(bosluk + 1), n, hepsi));
            } catch (NumberFormatException e) {
                Log.w(TAG, "derleme: " + hal);
            }
        }
        mAna.postDelayed(mDerlemeyeBak, 500);
    }

    // ------------------------------------------------------------------ the update screen

    /** One living preview, the two looks by their names under it. */
    private void ekran() {
        mYer.removeAllViews();
        boolean damla = mY.ekran().equals("damla");
        SahneGorunumu g = SahneGorunumu.ornek(this, mY.ekran(), getString(R.string.merakli_ornek));
        g.setClipToOutline(true);
        g.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), 30f * d);
            }
        });
        ParcaSayfaUstu u = ust(mYer).ara(28f);
        u.satir(u.ortada(g, 204f, 442f, getString(damla ? R.string.merakli_damla : R.string.merakli_nokta),
                getString(damla ? R.string.merakli_damla_alt : R.string.merakli_nokta_alt)));
        ParcaSegment s = new ParcaSegment(this);
        s.setKoyu(mKoyu);
        s.setOgeler(getString(R.string.merakli_nokta), getString(R.string.merakli_damla));
        s.setSecili(damla ? 1 : 0);
        s.setDinleyici((x, i, kullanici) -> {
            if (!kullanici || (i == 1) == mY.ekran().equals("damla")) return;
            mY.ekran(i == 1 ? "damla" : "nokta");
            x.postDelayed(this::ekran, 260);
        });
        u.satir(44f, s);
        ParcaSayfaUstu alt = ust(mYer);
        alt.satir(56f, alt.eylem(getString(R.string.merakli_dene), ANA,
                () -> startActivity(new Intent(this, GuncellemeDenemesi.class))));
    }

    // ------------------------------------------------------------------ what the last installation did

    static List<String> kayit() {
        try {
            return KAYIT.exists() ? Files.readAllLines(KAYIT.toPath()) : new ArrayList<>();
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "kurulum kaydı okunamadı", e);
            return new ArrayList<>();
        }
    }

    /** The figures among the lines; of several attempts the last one counts. */
    private static Map<String, Double> olculer(List<String> kayit) {
        Map<String, Double> m = new HashMap<>();
        for (String s : kayit) {
            String[] p = s.split("\t", 3);
            int i = p.length == 3 && p[1].equals("s") ? p[2].indexOf('=') : -1;
            if (i <= 0) continue;
            try {
                m.put(p[2].substring(0, i), Double.parseDouble(p[2].substring(i + 1)));
            } catch (NumberFormatException e) {
                Log.w(TAG, "ölçü: " + s);
            }
        }
        return m;
    }

    private void kurulum() {
        List<String> l = kayit();
        Map<String, Double> o = olculer(l);
        ParcaSayfaUstu u = ust(mYer);
        if (l.isEmpty()) {
            u.satir(u.bos(getString(R.string.merakli_kurulum_yok), getString(R.string.merakli_kurulum_yok_alt)));
            return;
        }
        if (o.containsKey("yaz")) {
            double yaz = o.get("yaz");
            double yazilan = o.getOrDefault("yazilan", 0.);
            double parcaBoyu = o.getOrDefault("parca_boyu", 0.);
            u.satir(u.hal(sure(o.get("dene") + yaz + o.get("oku")), getString(o.getOrDefault("kuruldu", 0.) > 0
                    ? R.string.merakli_kurulum_oldu : R.string.merakli_kurulum_yarim, tarihSaat(KAYIT.lastModified()))));
            u.satir(u.yanyana(new String[] {sure(o.get("dene")), sure(yaz), sure(o.get("oku"))},
                    getResources().getStringArray(R.array.merakli_kurulum_adimlar)));
            ParcaBolum b = bolum(mYer, getString(R.string.merakli_parcalar));
            satir(b, R.string.merakli_yazilan, getString(R.string.merakli_parca_boy, (int) yazilan, boy((long) (yazilan * parcaBoyu))), null);
            satir(b, R.string.merakli_duran, parca(o, "duran"), null);
            satir(b, R.string.merakli_yeniden, parca(o, "yeniden"), null);
            if (yazilan > 0 && yaz > 0) {
                satir(b, R.string.merakli_hiz, getString(R.string.merakli_saniyede, boy((long) (yazilan * parcaBoyu / yaz))), null);
            }
        } else {
            // it ended before it wrote anything; the log says why
            u.satir(u.hal(getString(R.string.merakli_kurulum_durdu), tarihSaat(KAYIT.lastModified())));
        }
        satir(bolum(mYer, null), R.string.merakli_gunluk, getResources().getQuantityString(R.plurals.merakli_satir, l.size(), l.size()), GUNLUK);
    }

    private String parca(Map<String, Double> o, String ne) {
        int n = o.getOrDefault(ne, 0.).intValue();
        return getResources().getQuantityString(R.plurals.merakli_parca, n, n);
    }

    private void gunluk() {
        LoxyColors.Ramp ramp = LoxyColors.ramp(mKoyu);
        SpannableStringBuilder s = new SpannableStringBuilder();
        for (String l : kayit()) {
            String[] p = l.split("\t", 3);
            if (p.length < 3 || p[1].equals("s")) continue;
            int bas = s.length();
            s.append(p[0]).append("  ");
            s.setSpan(new ForegroundColorSpan(ramp.labelTertiary), bas, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            bas = s.length();
            s.append(p[2]).append('\n');
            int renk = p[1].equals("h") ? LoxyColors.words(LoxyColors.RED, mKoyu) : p[1].equals("u") ? LoxyColors.words(LoxyColors.ORANGE, mKoyu)
                    : p[1].equals("a") ? ramp.labelSecondary : ramp.labelPrimary;
            s.setSpan(new ForegroundColorSpan(renk), bas, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        TextView t = ParcaYazi.uygula(new TextView(this), ParcaYazi.Stil.DIPNOT);
        t.setText(s);
        t.setLineSpacing(4f * d, 1f);
        t.setTextIsSelectable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.leftMargin = lp.rightMargin = dp(38f);
        mYer.addView(t, lp);
    }

    // ------------------------------------------------------------------ what is in a package

    private void paket() {
        GuncellemeBildirimi.Oge g = mY.paket();
        if (g != null) {
            ParcaSayfaUstu u = ust(mYer);
            kimlik(u, g.baslik, getString(mY.sistem() == g ? R.string.merakli_paket_bekler : R.string.merakli_paket_kurulu));
            ParcaBolum b = bolum(mYer, null);
            satir(b, R.string.guncelleme_boyut, getString(R.string.merakli_bayt, boy(g.boyut), g.boyut), null);
            satir(b, R.string.merakli_yapi, getString(R.string.merakli_yapi_alt, g.surum, tarihSaat(g.surum * 1000)), null);
            satir(b, R.string.merakli_tur, getString(g.taban == 0 ? R.string.merakli_tur_tam : R.string.merakli_tur_ek), null);
            satir(b, R.string.merakli_bolum, String.join(", ", g.dokunur), null);
            satir(b, R.string.merakli_imza, getString(mY.sistem() == g ? R.string.merakli_imza_bekler : R.string.merakli_imza_dogru), null);
            satir(b, R.string.merakli_ozet, g.sha256.replaceAll("(.{8})(?=.)", "$1 "), null);
        }
        ParcaBolum t = bolum(mYer, getString(R.string.merakli_telefondaki));
        satir(t, R.string.merakli_yapi, getString(R.string.merakli_yapi_alt, mY.yapiZamani() / 1000, tarihSaat(mY.yapiZamani())), null);
        satir(t, R.string.merakli_android_yapisi, Build.ID, null);
        satir(t, R.string.guncelleme_yama, Build.VERSION.SECURITY_PATCH, null);
        satir(t, R.string.merakli_cekirdek, System.getProperty("os.version"), null);
    }
}
