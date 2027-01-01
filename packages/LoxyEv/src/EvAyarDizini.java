/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.anaekran;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.provider.Settings;

import com.loxy.common.LoxyColors;
import com.loxy.parca.ParcaSembol;

import java.util.ArrayList;
import java.util.List;

/**
 * The settings the search can open: the system's real settings pages (each one an intent the Settings app
 * answers), with Turkish titles, where they live, and the words people type for them ("internet" finds Wi-Fi,
 * "şarj" finds Pil). Only pages this phone really has are kept: each intent is resolved once.
 */
public final class EvAyarDizini {

    /** One settings page. */
    public static final class Sayfa {
        public final String baslik;
        public final String yol;
        public final int sembol;
        public final int renk;
        public final String eylem;
        final String[] kelimeler;
        final String katliBaslik;

        Sayfa(String baslik, String yol, int sembol, int renk, String eylem, String... kelimeler) {
            this.baslik = baslik;
            this.yol = yol;
            this.sembol = sembol;
            this.renk = renk;
            this.eylem = eylem;
            this.kelimeler = new String[kelimeler.length];
            for (int i = 0; i < kelimeler.length; i++) this.kelimeler[i] = EvSehirler.katla(kelimeler[i]);
            this.katliBaslik = EvSehirler.katla(baslik);
        }

        public Intent niyet() {
            Intent i = new Intent(eylem);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            return i;
        }
    }

    private static final Sayfa[] HEPSI = {
            new Sayfa("Wi-Fi", "Ağ ve internet", ParcaSembol.WIFI, LoxyColors.BLUE[1], Settings.ACTION_WIFI_SETTINGS,
                    "wifi", "kablosuz", "internet", "ağ", "modem", "şifre"),
            new Sayfa("Bluetooth", "Bağlı cihazlar", ParcaSembol.BLUETOOTH, LoxyColors.BLUE[1],
                    Settings.ACTION_BLUETOOTH_SETTINGS, "bluetooth", "kulaklık", "eşleştir", "hoparlör", "saat"),
            new Sayfa("Mobil veri", "Ağ ve internet", ParcaSembol.ANTEN, LoxyColors.GREEN[1], Settings.ACTION_DATA_USAGE_SETTINGS,
                    "veri", "mobil", "hücresel", "data", "kota", "4g", "5g"),
            new Sayfa("Uçak modu", "Ağ ve internet", ParcaSembol.UCAK, LoxyColors.ORANGE[1],
                    Settings.ACTION_AIRPLANE_MODE_SETTINGS, "uçak", "uçuş", "airplane"),
            new Sayfa("Kişisel erişim noktası", "Ağ ve internet", ParcaSembol.ERISIM_NOKTASI, LoxyColors.GREEN[1],
                    "android.settings.TETHER_SETTINGS", "hotspot", "erişim", "paylaş", "tethering", "modem"),
            new Sayfa("VPN", "Ağ ve internet", ParcaSembol.KILIT, LoxyColors.BLUE[1], Settings.ACTION_VPN_SETTINGS, "vpn",
                    "tünel"),
            new Sayfa("NFC", "Bağlı cihazlar", ParcaSembol.ANTEN, LoxyColors.GRAY[1], Settings.ACTION_NFC_SETTINGS, "nfc",
                    "temassız", "ödeme"),
            new Sayfa("Ekran ve parlaklık", "Ekran", ParcaSembol.GUNES, LoxyColors.BLUE[1], Settings.ACTION_DISPLAY_SETTINGS,
                    "ekran", "parlaklık", "karanlık", "koyu", "tema", "yazı boyutu", "zaman aşımı"),
            new Sayfa("Gece Işığı", "Ekran", ParcaSembol.AY, LoxyColors.ORANGE[1], Settings.ACTION_NIGHT_DISPLAY_SETTINGS,
                    "gece", "mavi ışık", "sarı", "göz"),
            new Sayfa("Ses ve titreşim", "Ses", ParcaSembol.HOPARLOR_3, LoxyColors.PINK[1], Settings.ACTION_SOUND_SETTINGS,
                    "ses", "zil", "titreşim", "melodi", "bildirim sesi", "sessiz"),
            new Sayfa("Rahatsız Etmeyin", "Bildirimler", ParcaSembol.AY, LoxyColors.INDIGO[1],
                    "android.settings.ZEN_MODE_SETTINGS", "rahatsız", "odak", "sessiz", "dnd", "uyku"),
            new Sayfa("Bildirimler", "Bildirimler", ParcaSembol.ZIL, LoxyColors.RED[1],
                    "android.settings.NOTIFICATION_SETTINGS", "bildirim", "uyarı", "rozet"),
            new Sayfa("Pil", "Pil", ParcaSembol.PIL, LoxyColors.GREEN[1], Intent.ACTION_POWER_USAGE_SUMMARY, "pil", "batarya",
                    "şarj", "güç", "tasarruf"),
            new Sayfa("Pil tasarrufu", "Pil", ParcaSembol.PIL, LoxyColors.YELLOW[1], Settings.ACTION_BATTERY_SAVER_SETTINGS,
                    "tasarruf", "düşük güç", "pil"),
            new Sayfa("Depolama", "Depolama", ParcaSembol.ARSIV, LoxyColors.GRAY[1],
                    Settings.ACTION_INTERNAL_STORAGE_SETTINGS, "depolama", "hafıza", "alan", "boş yer", "temizle"),
            new Sayfa("Uygulamalar", "Uygulamalar", ParcaSembol.IZGARA, LoxyColors.BLUE[1],
                    Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS, "uygulama", "kaldır", "izin", "önbellek"),
            new Sayfa("Varsayılan uygulamalar", "Uygulamalar", ParcaSembol.IZGARA, LoxyColors.GRAY[1],
                    Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, "varsayılan", "tarayıcı", "ana ekran", "sms"),
            new Sayfa("Konum", "Gizlilik", ParcaSembol.KONUM, LoxyColors.BLUE[1], Settings.ACTION_LOCATION_SOURCE_SETTINGS,
                    "konum", "gps", "harita", "yer"),
            new Sayfa("Gizlilik", "Gizlilik", ParcaSembol.KILIT, LoxyColors.BLUE[1], Settings.ACTION_PRIVACY_SETTINGS,
                    "gizlilik", "izin", "kamera", "mikrofon"),
            new Sayfa("Güvenlik", "Güvenlik", ParcaSembol.KILIT, LoxyColors.GREEN[1], Settings.ACTION_SECURITY_SETTINGS,
                    "güvenlik", "kilit", "şifre", "pin", "parmak izi", "yüz"),
            new Sayfa("Parmak izi ve yüz", "Güvenlik", ParcaSembol.KILIT, LoxyColors.RED[1],
                    Settings.ACTION_BIOMETRIC_ENROLL, "parmak", "yüz", "biyometrik", "kilit açma"),
            new Sayfa("Erişilebilirlik", "Erişilebilirlik", ParcaSembol.KISI_DAIRE, LoxyColors.BLUE[1],
                    Settings.ACTION_ACCESSIBILITY_SETTINGS, "erişilebilirlik", "talkback", "büyüt", "altyazı"),
            new Sayfa("Altyazılar", "Erişilebilirlik", ParcaSembol.MESAJ, LoxyColors.GRAY[1],
                    Settings.ACTION_CAPTIONING_SETTINGS, "altyazı", "caption"),
            new Sayfa("Tarih ve saat", "Sistem", ParcaSembol.SAAT, LoxyColors.GRAY[1], Settings.ACTION_DATE_SETTINGS,
                    "tarih", "saat", "saat dilimi", "24 saat"),
            new Sayfa("Dil ve bölge", "Sistem", ParcaSembol.DUNYA, LoxyColors.BLUE[1], Settings.ACTION_LOCALE_SETTINGS,
                    "dil", "türkçe", "bölge", "language"),
            new Sayfa("Klavye", "Sistem", ParcaSembol.KLAVYE, LoxyColors.GRAY[1], Settings.ACTION_INPUT_METHOD_SETTINGS,
                    "klavye", "giriş", "yazım", "otomatik düzelt"),
            new Sayfa("Kullanıcı sözlüğü", "Sistem", ParcaSembol.KUTUPHANE, LoxyColors.GRAY[1],
                    Settings.ACTION_USER_DICTIONARY_SETTINGS, "sözlük", "kelime"),
            new Sayfa("Hesaplar ve eşitleme", "Hesaplar", ParcaSembol.HESAP, LoxyColors.BLUE[1], Settings.ACTION_SYNC_SETTINGS,
                    "hesap", "eşitle", "senkron", "google"),
            new Sayfa("Ekran koruyucu", "Ekran", ParcaSembol.AY, LoxyColors.INDIGO[1], Settings.ACTION_DREAM_SETTINGS,
                    "ekran koruyucu", "rüya", "saat"),
            new Sayfa("Yansıtma", "Bağlı cihazlar", ParcaSembol.AIRDROP, LoxyColors.BLUE[1], Settings.ACTION_CAST_SETTINGS,
                    "yansıt", "cast", "tv", "ekran paylaş"),
            new Sayfa("Yazdırma", "Bağlı cihazlar", ParcaSembol.ARSIV, LoxyColors.GRAY[1], Settings.ACTION_PRINT_SETTINGS,
                    "yazıcı", "yazdır", "print"),
            new Sayfa("Telefon hakkında", "Sistem", ParcaSembol.BILGI, LoxyColors.GRAY[1],
                    Settings.ACTION_DEVICE_INFO_SETTINGS, "hakkında", "sürüm", "model", "imei", "telefon adı"),
            new Sayfa("Geliştirici seçenekleri", "Sistem", ParcaSembol.AYARLAR_KAYDIRICI, LoxyColors.GRAY[1],
                    Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, "geliştirici", "usb hata ayıklama", "adb"),
            new Sayfa("Duvar kâğıdı", "Ekran", ParcaSembol.FOTO, LoxyColors.CYAN[1], Intent.ACTION_SET_WALLPAPER,
                    "duvar", "arka plan", "wallpaper", "kilit ekranı"),
            new Sayfa("Ayarlar", "", ParcaSembol.AYARLAR, LoxyColors.GRAY[1], Settings.ACTION_SETTINGS, "ayarlar",
                    "settings"),
    };

    private static List<Sayfa> sVar;

    /** The pages this phone has (resolved once). */
    public static synchronized List<Sayfa> hepsi(Context c) {
        if (sVar != null) return sVar;
        List<Sayfa> l = new ArrayList<>();
        PackageManager pm = c.getPackageManager();
        for (Sayfa s : HEPSI) {
            try {
                if (pm.resolveActivity(new Intent(s.eylem), PackageManager.MATCH_DEFAULT_ONLY) != null) l.add(s);
            } catch (RuntimeException e) {
                // an action the platform does not know
            }
        }
        sVar = l;
        return l;
    }

    /** The pages matching [sorgu], best first (title prefix, title word, keyword). */
    public static List<Sayfa> ara(Context c, String sorgu, int n) {
        String q = EvSehirler.katla(sorgu.trim());
        List<Sayfa> l = new ArrayList<>();
        if (q.isEmpty()) return l;
        List<int[]> puan = new ArrayList<>();
        List<Sayfa> hepsi = hepsi(c);
        for (int i = 0; i < hepsi.size(); i++) {
            Sayfa s = hepsi.get(i);
            int p = 0;
            if (s.katliBaslik.startsWith(q)) p = 100;
            else if (s.katliBaslik.contains(" " + q)) p = 80;
            else if (s.katliBaslik.contains(q)) p = 60;
            for (String k : s.kelimeler) {
                if (k.startsWith(q)) p = Math.max(p, 70);
                else if (q.length() >= 3 && k.contains(q)) p = Math.max(p, 40);
                else if (q.startsWith(k) && k.length() >= 3) p = Math.max(p, 50);
            }
            if (p > 0) puan.add(new int[] {p, i});
        }
        puan.sort((a, b) -> b[0] != a[0] ? b[0] - a[0] : a[1] - b[1]);
        for (int i = 0; i < Math.min(n, puan.size()); i++) l.add(hepsi.get(puan.get(i)[1]));
        return l;
    }
}
