/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services.guncelleme;

import android.content.Intent;
import android.os.Bundle;

import com.loxy.common.LoxyColors;
import com.loxy.parca.ParcaBolum;
import com.loxy.parca.ParcaSatir;
import com.loxy.services.R;

/**
 * Settings → Yazılım güncellemesi (android.settings.SYSTEM_UPDATE_SETTINGS), item 416: a few airy rows, each with how it
 * stands under its name, and a page of its own behind it. Looking, downloading and installing is {@link GuncellemeAkisi}.
 */
public class GuncellemeEkrani extends GuncellemeSayfasi implements GuncellemeYoneticisi.Dinleyici {

    private static final int[] ANA = LoxyColors.BLUE;

    private GuncellemeYoneticisi mY;
    private ParcaSatir mIndir;
    private ParcaSatir mSon;
    private ParcaSatir mZaman;
    private ParcaSatir mUygulamalar;
    private ParcaSatir mSunucu;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        mY = GuncellemeYoneticisi.al(this);
        sayfa(getString(R.string.guncelleme_baslik));
        ParcaBolum al = bolum(mSutun, null);
        mIndir = al.satir(getString(R.string.guncelleme_indir_kur));
        mIndir.setOnClickListener(v -> startActivity(new Intent(this, GuncellemeAkisi.class)));
        ParcaSatir kendi = al.satir(getString(R.string.guncelleme_kendi_indir)).alt(getString(R.string.guncelleme_kendi_indir_alt))
                .aksesuar(ParcaSatir.Aksesuar.ANAHTAR);
        kendi.anahtar().setChecked(mY.ayar(GuncellemeYoneticisi.AYAR_INDIR, true), false);
        kendi.anahtar().setDinleyici((a, acik) -> mY.ayarla(GuncellemeYoneticisi.AYAR_INDIR, acik));
        ParcaBolum bilgi = bolum(mSutun, null);
        mSon = satir(bilgi, R.string.guncelleme_son, GuncellemeAltEkrani.SURUM);
        mZaman = satir(bilgi, R.string.guncelleme_zaman, GuncellemeAltEkrani.ZAMAN);
        ParcaBolum kalan = bolum(mSutun, null);
        mUygulamalar = kalan.satir(getString(R.string.guncelleme_uygulamalar));
        mUygulamalar.setOnClickListener(v -> startActivity(new Intent(this, GuncellemeUygulamalari.class)));
        mSunucu = satir(kalan, R.string.guncelleme_sunucu, GuncellemeAltEkrani.SUNUCU);
        bolum(mSutun, null).satir(getString(R.string.merakli_baslik)).alt(getString(R.string.merakli_alt))
                .setOnClickListener(v -> startActivity(new Intent(this, GuncellemeMerakliEkrani.class)));
    }

    private ParcaSatir satir(ParcaBolum b, int ad, String ne) {
        ParcaSatir r = b.satir(getString(ad));
        r.setOnClickListener(v -> startActivity(new Intent(this, GuncellemeAltEkrani.class).putExtra(GuncellemeAltEkrani.NE, ne)));
        return r;
    }

    @Override
    protected void onStart() {
        super.onStart();
        mY.dinle(this);
        degisti();
    }

    @Override
    protected void onStop() {
        mY.birak(this);
        super.onStop();
    }

    @Override
    public void degisti() {
        if (isDestroyed()) return;
        indir();
        GuncellemeYoneticisi.Gecmis son = mY.sonKurulan();
        deger(mSon, son != null ? tarihSaat(son.zaman) : tarih(mY.yapiZamani()), ANA);
        deger(mZaman, getString(mY.geceKurar() ? R.string.guncelleme_zaman_gece : R.string.guncelleme_zaman_sor), ANA);
        int bekleyen = 0;
        for (GuncellemeBildirimi.Oge g : mY.sunulan()) {
            if (g.tur != GuncellemeBildirimi.TUR_SISTEM && mY.durum(g).asama != GuncellemeYoneticisi.KURULDU) bekleyen++;
        }
        deger(mUygulamalar, bekleyen == 0 ? getString(R.string.guncelleme_uygulamalar_guncel)
                : getResources().getQuantityString(R.plurals.guncelleme_uygulama_bekler, bekleyen, bekleyen), bekleyen == 0 ? null : ANA);
        deger(mSunucu, mY.sunucu().equals(GuncellemeSunucusu.VARSAYILAN_ADRES) ? getString(R.string.guncelleme_sunucu_loxy)
                : mY.sunucu().substring(mY.sunucu().indexOf("://") + 3), ANA);
    }

    /** The one row that matters most: what waits behind it, in a few words. */
    private void indir() {
        GuncellemeBildirimi.Oge g = mY.sistem();
        GuncellemeYoneticisi.Sonuc son = mY.sonuc();
        int[] renk = ANA;
        String ne;
        boolean bekler = g != null;
        if (g != null) {
            GuncellemeYoneticisi.Durum s = mY.durum(g);
            switch (s.asama) {
                case GuncellemeYoneticisi.INIYOR:
                    ne = getString(R.string.guncelleme_satir_iniyor, Math.round(s.ilerleme * 100));
                    break;
                case GuncellemeYoneticisi.DOGRULANIYOR:
                    ne = getString(R.string.guncelleme_denetleniyor);
                    break;
                case GuncellemeYoneticisi.KURULUYOR:
                case GuncellemeYoneticisi.YENIDEN_BASLAT:
                    ne = getString(R.string.guncelleme_hazirlaniyor);
                    break;
                case GuncellemeYoneticisi.INDI:
                    ne = mY.plan() == GuncellemeYoneticisi.PLAN_YOK ? getString(R.string.guncelleme_hazir) : planli(mY);
                    break;
                case GuncellemeYoneticisi.HATA:
                    ne = getString(R.string.guncelleme_olmadi);
                    renk = LoxyColors.RED;
                    break;
                default:
                    ne = getString(R.string.guncelleme_satir_var, g.baslik);
                    break;
            }
        } else if (son != null && !son.oldu) {
            ne = getString(R.string.guncelleme_olmadi);
            renk = LoxyColors.RED;
        } else {
            ne = getString(R.string.guncelleme_indir_kur_alt);
            renk = null;
        }
        deger(mIndir, ne, renk);
        mIndir.aksesuar(bekler ? ParcaSatir.Aksesuar.ROZET : ParcaSatir.Aksesuar.YOK).rozet(bekler ? 1 : 0);
    }

    private void deger(ParcaSatir r, String ne, int[] renk) {
        r.alt(ne).altRengi(renk == null ? null : LoxyColors.words(renk, mKoyu));
    }
}
