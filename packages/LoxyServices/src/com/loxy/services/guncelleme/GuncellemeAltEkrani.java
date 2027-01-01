/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services.guncelleme;

import android.os.Bundle;
import android.widget.LinearLayout;

import com.loxy.common.LoxyColors;
import com.loxy.parca.ParcaBolum;
import com.loxy.parca.ParcaSatir;
import com.loxy.parca.ParcaSayfaUstu;
import com.loxy.parca.ParcaSoru;
import com.loxy.services.R;

import java.util.List;

/**
 * The pages behind "Yazılım güncellemesi": the systems this phone has run and what they brought, when a downloaded one is
 * installed, the server they come from, and all notes of the one on offer.
 */
public class GuncellemeAltEkrani extends GuncellemeSayfasi implements GuncellemeYoneticisi.Dinleyici {

    static final String NE = "ne";
    static final String SUNUCU = "sunucu";
    static final String SURUM = "surum";
    static final String ZAMAN = "zaman";
    static final String NOTLAR = "notlar";

    private static final int[] ANA = LoxyColors.BLUE;

    private GuncellemeYoneticisi mY;
    private String mNe;
    private LinearLayout mYer;
    /** What stands on the page now; it is built anew only when that changes. */
    private String mGorunen;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        mY = GuncellemeYoneticisi.al(this);
        mNe = getIntent().getStringExtra(NE);
        if (mNe == null) mNe = SURUM;
        sayfa(getString(mNe.equals(SUNUCU) ? R.string.guncelleme_sunucu : mNe.equals(ZAMAN) ? R.string.guncelleme_zaman
                : mNe.equals(NOTLAR) ? R.string.guncelleme_neler_yeni : R.string.guncelleme_son));
        mYer = yer(0f);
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
        switch (mNe) {
            case SUNUCU:
                sunucular();
                break;
            case ZAMAN:
                zaman();
                break;
            case NOTLAR:
                GuncellemeBildirimi.Oge g = mY.sistem();
                if (g != null && yeni(g.notlar)) yenilikler(mYer, null, g.notlar, Integer.MAX_VALUE, null);
                break;
            default:
                surumler();
                break;
        }
    }

    private boolean yeni(String ne) {
        if (ne.equals(mGorunen)) return false;
        mGorunen = ne;
        mYer.removeAllViews();
        return true;
    }

    // ------------------------------------------------------------------ what came before

    private void surumler() {
        List<GuncellemeYoneticisi.Gecmis> l = mY.gecmis();
        GuncellemeYoneticisi.Gecmis bu = mY.sonKurulan();
        if (!yeni("surum" + l.size() + (bu == null))) return;
        ParcaSayfaUstu u = ust(mYer);
        if (bu == null || bu.baslik == null) {
            u.satir(u.hal(getString(R.string.guncelleme_bilgisayardan), bu == null ? tarih(mY.yapiZamani()) : tarihSaat(bu.zaman)));
        } else {
            kimlik(u, bu.baslik, tarihSaat(bu.zaman));
            yenilikler(mYer, getString(R.string.guncelleme_neler_yeniydi), bu.notlar, Integer.MAX_VALUE, null);
        }
        ParcaBolum b = null;
        for (GuncellemeYoneticisi.Gecmis g : l) {
            if (bu != null && g.yapi == bu.yapi) continue;
            if (b == null) b = bolum(mYer, getString(R.string.guncelleme_oncekiler));
            b.satir(g.baslik == null ? getString(R.string.guncelleme_bilgisayardan) : g.baslik).alt(tarih(g.zaman))
                    .altRengi(LoxyColors.words(ANA, mKoyu));
        }
    }

    // ------------------------------------------------------------------ when it is installed

    private void zaman() {
        boolean gece = mY.geceKurar();
        if (!yeni("zaman" + gece + mY.geceBasi() + "-" + mY.geceSonu())) return;
        ParcaSayfaUstu u = ust(mYer);
        u.satir(u.sozler(getString(R.string.guncelleme_zaman_soru)));
        ParcaBolum b = bolum(mYer, null);
        b.satir(getString(R.string.guncelleme_zaman_sor));
        b.satir(getString(R.string.guncelleme_zaman_gece)).alt(gece(mY));
        b.tekSecim(gece ? 1 : 0, (bolum, i) -> mY.geceKur(i == 1));
        if (!gece) return;
        ParcaBolum s = bolum(mYer, null).dipnot(getString(R.string.guncelleme_kilit_notu));
        saat(s, R.string.guncelleme_baslangic, mY.geceBasi(), dk -> geceyiAyarla(dk, mY.geceSonu()));
        saat(s, R.string.guncelleme_bitis, mY.geceSonu(), dk -> geceyiAyarla(mY.geceBasi(), dk));
    }

    private void saat(ParcaBolum b, int ad, int dakika, java.util.function.IntConsumer secilince) {
        b.satir(getString(ad)).alt(saat(dakika)).altRengi(LoxyColors.words(ANA, mKoyu)).setOnClickListener(v -> saatSor(ad, dakika, secilince));
    }

    /** An installation needs an hour's room: a night that is shorter ends an hour after it begins. */
    private void geceyiAyarla(int bas, int son) {
        int uzun = Math.floorMod(son - bas, 24 * 60);
        mY.geceyiAyarla(bas, uzun < 60 ? (bas + 60) % (24 * 60) : son);
    }

    // ------------------------------------------------------------------ where updates come from

    /** The servers, one of them chosen: Loxy's own by its name, the user's by their addresses (held: change or remove). */
    private void sunucular() {
        List<String> l = mY.sunucular();
        if (!yeni(l + mY.sunucu())) return;
        ParcaSayfaUstu u = ust(mYer);
        u.satir(u.sozler(getString(R.string.guncelleme_sunucu_not)));
        ParcaBolum b = bolum(mYer, null);
        for (String s : l) {
            boolean bizim = s.equals(GuncellemeSunucusu.VARSAYILAN_ADRES);
            ParcaSatir r = b.satir(bizim ? getString(R.string.guncelleme_sunucu_loxy) : s.substring(s.indexOf("://") + 3));
            r.alt(getString(bizim ? R.string.guncelleme_sunucu_onerilen : R.string.guncelleme_sunucu_senin));
            if (bizim) continue;
            r.setOnLongClickListener(v -> {
                sor(s);
                return true;
            });
        }
        b.tekSecim(l.indexOf(mY.sunucu()), (bolum, i) -> mY.sunucuSec(l.get(i)));
        bolum(mYer, null).satir(getString(R.string.guncelleme_sunucu_ekle)).setOnClickListener(v -> sor(null));
    }

    /** Asks for a server's address; [eski] = the one being changed. */
    private void sor(String eski) {
        ParcaSoru s = new ParcaSoru(this, getString(eski == null ? R.string.guncelleme_sunucu_ekle : R.string.guncelleme_sunucu_degistir))
                .text(getString(R.string.guncelleme_sunucu_adres), eski, 200, getString(R.string.guncelleme_sunucu_bos))
                .address(a -> GuncellemeSunucusu.duzelt(a) == null ? getString(R.string.guncelleme_sunucu_yanlis) : null);
        if (eski != null) s.remove(getString(R.string.guncelleme_sunucu_sil), () -> mY.sunucuSil(eski));
        s.show(getString(R.string.guncelleme_sunucu_kullan), (adres, i) -> {
            String yeni = GuncellemeSunucusu.duzelt(adres);
            if (eski != null && !eski.equals(yeni)) mY.sunucuSil(eski);
            mY.sunucuSec(yeni);
        });
    }
}
