/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.anaekran;

import android.content.Context;
import android.content.SharedPreferences;

import com.loxy.common.LoxyMotion;
import com.loxy.parca.ParcaUygulamaSimgesi;

/**
 * Everything of the Loxy home screen the user can change (item 184: "animasyonlar özelleştirilebilir olsun, her
 * şey"). One place, one value each; the launcher and the Settings page read the same store.
 */
public final class EvAyarlari {

    /** How the pages move past each other. */
    public enum SayfaGecisi {
        KAYDIR("Kaydır"), DERINLIK("Derinlik"), KUP("Küp"), YIGIN("Yığın");

        public final String ad;

        SayfaGecisi(String ad) {
            this.ad = ad;
        }
    }

    /** How an app opens from its icon (and closes back into it). */
    public enum Acilis {
        IOS("iOS: simgeden büyür"), YAYLI("Yaylı: hafif zıplar"), CAM("Cam: camdan açılır"),
        DERINLIK("Derinlik: ana ekran geri çekilir");

        public final String ad;

        Acilis(String ad) {
            this.ad = ad;
        }
    }

    public int sutun = 4;
    public int satir = 6;
    public boolean buyukSimge;
    public boolean etiketler = true;
    public ParcaUygulamaSimgesi.Stil simgeStili = ParcaUygulamaSimgesi.Stil.VARSAYILAN;
    public boolean camDok = true;
    public boolean araKapsulu = true;
    public M3Sekil.Tur widgetSekli = M3Sekil.Tur.KARE;
    public boolean m3Widget;
    public SayfaGecisi sayfaGecisi = SayfaGecisi.KAYDIR;
    public Acilis acilis = Acilis.IOS;
    /** Spring of the motions the user can tune: response (s) and damping ratio. */
    public float yayTepki = 0.42f;
    public float yaySonum = 0.82f;
    public float titreme = 1f;
    public float basmaOlcek = 0.88f;
    public boolean bugunSayfasi = true;
    public boolean kitaplik = true;

    public float[] yay() {
        return LoxyMotion.spring(yayTepki, yaySonum);
    }

    public float[] yay(float tepkiCarpan) {
        return LoxyMotion.spring(yayTepki * tepkiCarpan, yaySonum);
    }

    public static EvAyarlari oku(Context c) {
        EvAyarlari a = new EvAyarlari();
        SharedPreferences p = c.getSharedPreferences("loxy_ev", Context.MODE_PRIVATE);
        a.sutun = p.getInt("sutun", a.sutun);
        a.satir = p.getInt("satir", a.satir);
        a.buyukSimge = p.getBoolean("buyuk", a.buyukSimge);
        a.etiketler = p.getBoolean("etiket", a.etiketler);
        a.camDok = p.getBoolean("cam_dok", a.camDok);
        a.m3Widget = p.getBoolean("m3", a.m3Widget);
        a.yayTepki = p.getFloat("yay_tepki", a.yayTepki);
        a.yaySonum = p.getFloat("yay_sonum", a.yaySonum);
        a.titreme = p.getFloat("titreme", a.titreme);
        a.basmaOlcek = p.getFloat("basma", a.basmaOlcek);
        try {
            a.simgeStili = ParcaUygulamaSimgesi.Stil.valueOf(p.getString("stil", a.simgeStili.name()));
            a.widgetSekli = M3Sekil.Tur.valueOf(p.getString("sekil", a.widgetSekli.name()));
            a.sayfaGecisi = SayfaGecisi.valueOf(p.getString("gecis", a.sayfaGecisi.name()));
            a.acilis = Acilis.valueOf(p.getString("acilis", a.acilis.name()));
        } catch (IllegalArgumentException ignored) {
            // an older value: keep the default
        }
        return a;
    }

    public void yaz(Context c) {
        c.getSharedPreferences("loxy_ev", Context.MODE_PRIVATE).edit()
                .putInt("sutun", sutun).putInt("satir", satir).putBoolean("buyuk", buyukSimge)
                .putBoolean("etiket", etiketler).putBoolean("cam_dok", camDok).putBoolean("m3", m3Widget)
                .putFloat("yay_tepki", yayTepki).putFloat("yay_sonum", yaySonum).putFloat("titreme", titreme)
                .putFloat("basma", basmaOlcek).putString("stil", simgeStili.name())
                .putString("sekil", widgetSekli.name()).putString("gecis", sayfaGecisi.name())
                .putString("acilis", acilis.name()).apply();
    }
}
