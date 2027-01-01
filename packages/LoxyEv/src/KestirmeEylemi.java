/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.kestirme;

import com.loxy.common.LoxyColors;
import com.loxy.parca.ParcaSembol;

/**
 * What a back tap (or a shortcut tile) can do. Every one of them really happens on the phone
 * ({@link KestirmeMotoru}); the toggles report the state they leave behind, so the interface can show that state
 * where it lives (the island, the status bar, the control tile) instead of a notification-like card.
 */
public enum KestirmeEylemi {
    FENER("Fener", "Fener açılır ya da kapanır", ParcaSembol.FENER, LoxyColors.ORANGE[1], true, "Fener açık", "Fener kapalı"),
    SESSIZ("Sessiz", "Zil titreşime geçer ya da geri açılır", ParcaSembol.ZIL_KAPALI, LoxyColors.RED[1], true,
            "Sessiz", "Zil açık"),
    RAHATSIZ_ETME("Rahatsız Etmeyin", "Bildirimler susar ya da geri gelir", ParcaSembol.AY, LoxyColors.INDIGO[1], true,
            "Rahatsız Etmeyin açık", "Rahatsız Etmeyin kapalı"),
    MEDYA("Oynat / Duraklat", "Çalan medya durur ya da sürer", ParcaSembol.OYNAT, LoxyColors.PINK[1], true, "Çalıyor",
            "Duraklatıldı"),
    SONRAKI_PARCA("Sonraki parça", "Çalan listede bir sonrakine geçer", ParcaSembol.ILERI, LoxyColors.PINK[1], false,
            "Sonraki parça", null),
    KAMERA("Kamera", "Kamera açılır", ParcaSembol.KAMERA, LoxyColors.GRAY[1], false, "Kamera açılıyor", null),
    EKRAN_GORUNTUSU("Ekran görüntüsü", "Ekranın görüntüsü galeriye kaydedilir", ParcaSembol.TARA, LoxyColors.CYAN[1],
            false, "Kaydedildi", null),
    KONTROL_MERKEZI("Denetim Merkezi", "Denetim Merkezi açılır", ParcaSembol.AYARLAR_KAYDIRICI, LoxyColors.BLUE[1], false,
            "Denetim Merkezi", null),
    ASISTAN("Asistan", "Sesli asistan dinlemeye başlar", ParcaSembol.MIKROFON, LoxyColors.PURPLE[1], false, "Dinliyor",
            null),
    HESAP_MAKINESI("Hesap Makinesi", "Hesap makinesi açılır", ParcaSembol.SAYI, LoxyColors.ORANGE[1], false,
            "Hesap Makinesi", null),
    UYGULAMA("Uygulama aç", "Seçtiğin uygulama açılır", ParcaSembol.IZGARA, LoxyColors.GREEN[1], false, null, null),
    HIC("Hiçbiri", "Arka dokunma bir şey yapmaz", ParcaSembol.KAPAT_DAIRE, LoxyColors.GRAY[1], false, null, null);

    public final String ad;
    public final String aciklama;
    public final int sembol;
    public final int renk;
    /** Whether it switches a state on and off (the interface shows the state it leaves). */
    public final boolean degistirir;
    /** The state's words when on / when off (or the result's words). */
    public final String acikMetin;
    public final String kapaliMetin;

    KestirmeEylemi(String ad, String aciklama, int sembol, int renk, boolean degistirir, String acikMetin,
            String kapaliMetin) {
        this.ad = ad;
        this.aciklama = aciklama;
        this.sembol = sembol;
        this.renk = renk;
        this.degistirir = degistirir;
        this.acikMetin = acikMetin;
        this.kapaliMetin = kapaliMetin;
    }

    /** The symbol for a state: the bell rings again, the moon goes, the torch dims... */
    public int sembol(boolean acik) {
        switch (this) {
            case SESSIZ:
                return acik ? ParcaSembol.ZIL_KAPALI : ParcaSembol.ZIL;
            case MEDYA:
                return acik ? ParcaSembol.OYNAT : ParcaSembol.DURAKLAT;
            default:
                return sembol;
        }
    }
}
