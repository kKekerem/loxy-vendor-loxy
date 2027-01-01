/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.anaekran;

import android.Manifest;
import android.content.ContentUris;
import android.database.ContentObserver;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract;

import com.loxy.common.LoxyColors;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * The phone's real calendar for the home widgets: the events of today and the next days from every visible
 * calendar, in the calendars' own colours. Follows changes (a synced event, an edited one) through the calendar
 * provider; says "Takvim izni yok" when the app may not read it.
 */
public final class EvTakvim extends EvVeri.EvKaynak {

    /** One occurrence of an event. */
    public static final class Etkinlik {
        public String baslik;
        public String yer;
        public long bas;
        public long bit;
        public boolean tumGun;
        public int renk;
        public long kimlik;

        /** "10:30–11:00", or "Tüm gün". */
        public String saatAraligi() {
            if (tumGun) return "Tüm gün";
            return saat(bas) + "–" + saat(bit);
        }

        /** Whether it is happening now. */
        public boolean suAn() {
            long n = System.currentTimeMillis();
            return !tumGun && n >= bas && n < bit;
        }
    }

    private static final int GUN = 8;
    private volatile List<Etkinlik> mListe = Collections.emptyList();
    private boolean mIzliyor;
    private final ContentObserver mGozcu = new ContentObserver(null) {
        @Override
        public void onChange(boolean kendi, Uri u) {
            yenile();
        }
    };

    EvTakvim(EvVeri v) {
        super(v);
    }

    @Override
    void basla() {
        if (!v.izin(Manifest.permission.READ_CALENDAR)) {
            hata = "Takvim izni yok";
            mListe = Collections.emptyList();
            degisti();
            return;
        }
        if (!mIzliyor) {
            try {
                c.getContentResolver().registerContentObserver(CalendarContract.CONTENT_URI, true, mGozcu);
                mIzliyor = true;
            } catch (SecurityException e) {
                // reading still works once
            }
        }
        yenile();
    }

    @Override
    void dur() {
        if (mIzliyor) {
            c.getContentResolver().unregisterContentObserver(mGozcu);
            mIzliyor = false;
        }
    }

    @Override
    void gunDegisti() {
        yenile();
    }

    @Override
    void yenile() {
        if (!v.izin(Manifest.permission.READ_CALENDAR)) {
            hata = "Takvim izni yok";
            return;
        }
        v.arkada(() -> {
            mListe = sorgula();
            degisti();
        });
    }

    /** Every occurrence from the start of today for {@link #GUN} days, in order (all-day first on each day). */
    public List<Etkinlik> liste() {
        return mListe;
    }

    /** The events of the day [gunFark] days from today (0 = today). */
    public List<Etkinlik> gun(int gunFark) {
        long[] a = gunAraligi(gunFark);
        List<Etkinlik> l = new ArrayList<>();
        for (Etkinlik e : mListe) {
            if (e.tumGun) {
                // all-day events are stored in UTC midnights
                long b = utcGunBasi(e.bas);
                long s = utcGunBasi(e.bit);
                long g = utcGunBasi(a[0] + TimeZone.getDefault().getOffset(a[0]));
                if (g >= b && g < Math.max(s, b + 1)) l.add(e);
            } else if (e.bas < a[1] && e.bit > a[0]) {
                l.add(e);
            }
        }
        return l;
    }

    /** What comes next today: the first event not over yet (null if the day is free). */
    public Etkinlik siradaki() {
        long n = System.currentTimeMillis();
        for (Etkinlik e : gun(0)) {
            if (!e.tumGun && e.bit > n) return e;
        }
        return null;
    }

    private List<Etkinlik> sorgula() {
        long[] a = gunAraligi(0);
        long bitis = a[0] + GUN * 24L * 3600L * 1000L;
        Uri.Builder b = CalendarContract.Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(b, a[0] - 24L * 3600L * 1000L);
        ContentUris.appendId(b, bitis);
        String[] alan = {
                CalendarContract.Instances.TITLE,
                CalendarContract.Instances.EVENT_LOCATION,
                CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.END,
                CalendarContract.Instances.ALL_DAY,
                CalendarContract.Instances.DISPLAY_COLOR,
                CalendarContract.Instances.EVENT_ID,
                CalendarContract.Instances.STATUS,
        };
        List<Etkinlik> l = new ArrayList<>();
        try (Cursor cu = c.getContentResolver().query(b.build(), alan,
                CalendarContract.Instances.VISIBLE + "=1", null, CalendarContract.Instances.BEGIN + " ASC")) {
            if (cu == null) {
                hata = "Takvim okunamadı";
                return l;
            }
            while (cu.moveToNext()) {
                if (cu.getInt(7) == CalendarContract.Instances.STATUS_CANCELED) continue;
                Etkinlik e = new Etkinlik();
                e.baslik = cu.isNull(0) || cu.getString(0).trim().isEmpty() ? "(Başlıksız)" : cu.getString(0).trim();
                e.yer = cu.isNull(1) ? null : cu.getString(1);
                e.bas = cu.getLong(2);
                e.bit = cu.getLong(3);
                e.tumGun = cu.getInt(4) == 1;
                e.renk = cu.isNull(5) ? LoxyColors.BLUE[1] : (cu.getInt(5) | 0xFF000000);
                e.kimlik = cu.getLong(6);
                if (!e.tumGun && e.bit <= a[0]) continue;
                l.add(e);
            }
            hata = null;
        } catch (SecurityException e) {
            hata = "Takvim izni yok";
        } catch (RuntimeException e) {
            hata = "Takvim okunamadı";
        }
        Collections.sort(l, (x, y) -> {
            if (x.tumGun != y.tumGun && utcGunBasi(x.bas) == utcGunBasi(y.bas)) return x.tumGun ? -1 : 1;
            return Long.compare(x.bas, y.bas);
        });
        return l;
    }

    /** [start, end) of the local day [gunFark] days from today. */
    static long[] gunAraligi(int gunFark) {
        Calendar k = Calendar.getInstance();
        k.set(Calendar.HOUR_OF_DAY, 0);
        k.set(Calendar.MINUTE, 0);
        k.set(Calendar.SECOND, 0);
        k.set(Calendar.MILLISECOND, 0);
        k.add(Calendar.DAY_OF_YEAR, gunFark);
        long b = k.getTimeInMillis();
        k.add(Calendar.DAY_OF_YEAR, 1);
        return new long[] {b, k.getTimeInMillis()};
    }

    private static long utcGunBasi(long t) {
        return t - Math.floorMod(t, 24L * 3600L * 1000L);
    }

    /** "09:05". */
    public static String saat(long t) {
        Calendar k = Calendar.getInstance();
        k.setTimeInMillis(t);
        return String.format(Locale.ROOT, "%02d:%02d", k.get(Calendar.HOUR_OF_DAY), k.get(Calendar.MINUTE));
    }

    /** "PAZARTESİ" ... for today. */
    public static String gunAdi(Calendar k, boolean buyuk) {
        String[] ad = {"Pazar", "Pazartesi", "Salı", "Çarşamba", "Perşembe", "Cuma", "Cumartesi"};
        String s = ad[k.get(Calendar.DAY_OF_WEEK) - 1];
        return buyuk ? s.toUpperCase(new Locale("tr", "TR")) : s;
    }

    /** "Aralık" ... */
    public static String ayAdi(int ay) {
        String[] ad = {"Ocak", "Şubat", "Mart", "Nisan", "Mayıs", "Haziran", "Temmuz", "Ağustos", "Eylül", "Ekim",
                "Kasım", "Aralık"};
        return ad[Math.max(0, Math.min(11, ay))];
    }

    /** How long until [t], in words: "12 dk sonra", "2 sa sonra", "şimdi". */
    public static String kalan(long t) {
        long dk = (t - System.currentTimeMillis()) / 60000L;
        if (dk <= 0) return "şimdi";
        if (dk < 60) return dk + " dk sonra";
        long sa = dk / 60;
        return sa < 24 ? sa + " sa sonra" : (sa / 24) + " gün sonra";
    }
}
