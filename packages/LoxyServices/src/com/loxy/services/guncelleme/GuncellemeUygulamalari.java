/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services.guncelleme;

import android.os.Bundle;
import android.text.format.Formatter;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import com.loxy.common.LoxyColors;
import com.loxy.parca.ParcaBolum;
import com.loxy.parca.ParcaDugme;
import com.loxy.parca.ParcaIndirmeHalkasi;
import com.loxy.parca.ParcaSatir;
import com.loxy.parca.ParcaSayfaUstu;
import com.loxy.services.R;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Yazılım güncellemesi → Uygulamalar ve özellikler: what of Loxy's own has something new, and whether it asks first. */
public class GuncellemeUygulamalari extends GuncellemeSayfasi implements GuncellemeYoneticisi.Dinleyici {

    private static final int[] ANA = LoxyColors.BLUE;

    private GuncellemeYoneticisi mY;
    private LinearLayout mListe;
    private String mGorunen;
    /** The rings on show, by update: their springs run on between two reports. */
    private final Map<String, ParcaIndirmeHalkasi> mHalkalar = new HashMap<>();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        mY = GuncellemeYoneticisi.al(this);
        sayfa(getString(R.string.guncelleme_uygulamalar));
        mListe = yer(0f);
        ParcaSatir r = bolum(mSutun, null).satir(getString(R.string.guncelleme_once_sor)).alt(getString(R.string.guncelleme_once_sor_alt))
                .aksesuar(ParcaSatir.Aksesuar.ANAHTAR);
        r.anahtar().setChecked(mY.ayar(GuncellemeYoneticisi.AYAR_SOR, true), false);
        r.anahtar().setDinleyici((a, acik) -> mY.ayarla(GuncellemeYoneticisi.AYAR_SOR, acik));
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
        List<GuncellemeBildirimi.Oge> l = new ArrayList<>();
        StringBuilder ne = new StringBuilder();
        for (GuncellemeBildirimi.Oge g : mY.sunulan()) {
            if (g.tur == GuncellemeBildirimi.TUR_SISTEM) continue;
            l.add(g);
            GuncellemeYoneticisi.Durum s = mY.durum(g);
            ne.append(g.anahtar()).append('|').append(s.asama).append('|').append(s.hata).append('\n');
        }
        if (ne.toString().equals(mGorunen)) {
            // a download moves many times a second: only its ring follows, the rows (and a pressed button) stay
            for (GuncellemeBildirimi.Oge g : l) {
                ParcaIndirmeHalkasi h = mHalkalar.get(g.anahtar());
                if (h != null && h.durum() == ParcaIndirmeHalkasi.Durum.INIYOR) h.ilerleme(mY.durum(g).ilerleme);
            }
            return;
        }
        mGorunen = ne.toString();
        mListe.removeAllViews();
        if (l.isEmpty()) {
            ParcaSayfaUstu u = ust(mListe);
            u.satir(u.hal(getString(R.string.guncelleme_uygulamalar_guncel), getString(R.string.guncelleme_uygulamalar_bos)));
            return;
        }
        ParcaBolum b = bolum(mListe, null);
        int bekleyen = 0;
        for (GuncellemeBildirimi.Oge g : l) {
            GuncellemeYoneticisi.Durum s = mY.durum(g);
            satir(b.satir(g.baslik), g, s);
            if (s.asama == GuncellemeYoneticisi.HAZIR || s.asama == GuncellemeYoneticisi.HATA) bekleyen++;
        }
        if (bekleyen > 1) {
            ParcaSayfaUstu u = ust(mListe);
            u.satir(56f, u.eylem(getString(R.string.guncelleme_hepsini), ANA, mY::uygulamalariKur));
        }
    }

    private void satir(ParcaSatir r, GuncellemeBildirimi.Oge g, GuncellemeYoneticisi.Durum s) {
        String boy = Formatter.formatShortFileSize(this, g.boyut);
        switch (s.asama) {
            case GuncellemeYoneticisi.HAZIR:
                r.alt(boy);
                mHalkalar.remove(g.anahtar());
                ParcaDugme kur = new ParcaDugme(this).tur(ParcaDugme.Tur.IKINCIL).boy(ParcaDugme.Boy.KUCUK)
                        .yazi(getString(R.string.guncelleme_guncelle)).koyu(mKoyu);
                kur.setOnClickListener(v -> mY.kur(g));
                r.ozel(kur);
                return;
            case GuncellemeYoneticisi.KURULDU:
                r.alt(getString(R.string.guncelleme_kuruldu)).altRengi(LoxyColors.words(LoxyColors.GREEN, mKoyu));
                mHalkalar.remove(g.anahtar());
                return;
            case GuncellemeYoneticisi.HATA:
                r.alt(s.hata).altRengi(LoxyColors.words(LoxyColors.RED, mKoyu));
                break;
            case GuncellemeYoneticisi.INIYOR:
                r.alt(getString(R.string.guncelleme_iniyor) + ", " + boy);
                break;
            default:
                r.alt(getString(R.string.guncelleme_kuruluyor));
                break;
        }
        r.ozel(halka(g, s));
    }

    /** The ring of an update: how far it is, a tap stops it; after a failure a tap tries again. */
    private ParcaIndirmeHalkasi halka(GuncellemeBildirimi.Oge g, GuncellemeYoneticisi.Durum s) {
        ParcaIndirmeHalkasi h = mHalkalar.get(g.anahtar());
        if (h == null) {
            h = new ParcaIndirmeHalkasi(this).koyu(mKoyu).dinleyici((v, durum) -> {
                if (durum == ParcaIndirmeHalkasi.Durum.INIYOR) mY.durdur();
                else if (durum == ParcaIndirmeHalkasi.Durum.HATA) mY.kur(g);
            });
            mHalkalar.put(g.anahtar(), h);
        }
        if (h.getParent() != null) ((ViewGroup) h.getParent()).removeView(h);
        if (s.asama == GuncellemeYoneticisi.HATA) h.durum(ParcaIndirmeHalkasi.Durum.HATA);
        else if (s.asama == GuncellemeYoneticisi.INIYOR) h.durum(ParcaIndirmeHalkasi.Durum.INIYOR).ilerleme(s.ilerleme);
        else h.durum(ParcaIndirmeHalkasi.Durum.BEKLIYOR); // checking and installing: how long that takes is not known
        return h;
    }
}
