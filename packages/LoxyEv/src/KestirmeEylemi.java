/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.kestirme;

import com.loxy.parca.ParcaSembol;

/**
 * What a back tap (or a shortcut tile) can do. Every one of them really happens on the phone
 * ({@link KestirmeMotoru}); the toggles report the state they leave behind, so the interface can show that state
 * where it lives (the island, the status bar, the control tile) instead of a notification-like card.
 */
public enum KestirmeEylemi {
    FENER("Fener", "Fener açılır ya da kapanır", ParcaSembol.FENER, 0xFFFFB340, true, "Fener açık", "Fener kapalı"),
    SESSIZ("Sessiz", "Zil titreşime geçer ya da geri açılır", ParcaSembol.ZIL_KAPALI, 0xFFFF453A, true,
            "Sessiz", "Zil açık"),
    RAHATSIZ_ETME("Rahatsız Etmeyin", "Bildirimler susar ya da geri gelir", ParcaSembol.AY, 0xFF5E5CE6, true,
            "Rahatsız Etmeyin açık", "Rahatsız Etmeyin kapalı"),
    MEDYA("Oynat / Duraklat", "Çalan medya durur ya da sürer", ParcaSembol.OYNAT, 0xFFFF2D55, true, "Çalıyor",
            "Duraklatıldı"),
    SONRAKI_PARCA("Sonraki parça", "Çalan listede bir sonrakine geçer", ParcaSembol.ILERI, 0xFFFF2D55, false,
            "Sonraki parça", null),
    KAMERA("Kamera", "Kamera açılır", ParcaSembol.KAMERA, 0xFF8E8E93, false, "Kamera açılıyor", null),
    EKRAN_GORUNTUSU("Ekran görüntüsü", "Ekranın görüntüsü galeriye kaydedilir", ParcaSembol.TARA, 0xFF64D2FF,
            false, "Kaydedildi", null),
    KONTROL_MERKEZI("Denetim Merkezi", "Denetim Merkezi açılır", ParcaSembol.AYARLAR_KAYDIRICI, 0xFF0A84FF, false,
            "Denetim Merkezi", null),
    ASISTAN("Asistan", "Sesli asistan dinlemeye başlar", ParcaSembol.MIKROFON, 0xFFBF5AF2, false, "Dinliyor",
            null),
    HESAP_MAKINESI("Hesap Makinesi", "Hesap makinesi açılır", ParcaSembol.SAYI, 0xFFFF9F0A, false,
            "Hesap Makinesi", null),
    UYGULAMA("Uygulama aç", "Seçtiğin uygulama açılır", ParcaSembol.IZGARA, 0xFF30D158, false, null, null),
    HIC("Hiçbiri", "Arka dokunma bir şey yapmaz", ParcaSembol.KAPAT_DAIRE, 0xFF8E8E93, false, null, null);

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
