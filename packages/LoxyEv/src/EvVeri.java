/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.anaekran;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The real data behind Loxy's own widgets (10 Dec, Stüdyo notes 74/81 and the user's rule "SAHTE İSTEMİYORUM"):
 * weather, calendar, batteries, photos, the playing media, steps, notes, notifications and people — each read from
 * the phone itself. Nothing
 * here is made up: a source that cannot read (no permission, no network, nothing playing) says so, and the widget
 * shows that real state.
 *
 * <p>One hub per process. The sources run only while something shows them ({@link #ekle} / {@link #cikar}); slow
 * work (network, the media store, decoding) goes to one background thread; changes are gathered and announced on
 * the main thread at most every 80 ms.
 */
public final class EvVeri {

    /** Told on the main thread whenever any source has new data. */
    public interface Dinleyici {
        void evVerisiDegisti();
    }

    private static EvVeri sTek;

    /** The process's hub. */
    public static synchronized EvVeri al(Context c) {
        if (sTek == null) sTek = new EvVeri(c.getApplicationContext());
        return sTek;
    }

    final Context c;
    final Handler ana = new Handler(Looper.getMainLooper());
    private final ExecutorService mIs = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "loxy-ev-veri");
        t.setPriority(Thread.MIN_PRIORITY + 1);
        t.setDaemon(true);
        return t;
    });
    private final CopyOnWriteArrayList<Dinleyici> mDinleyici = new CopyOnWriteArrayList<>();
    private boolean mCalisiyor;
    private boolean mBildirimBekliyor;

    public final EvHava hava;
    public final EvTakvim takvim;
    public final EvPil pil;
    public final EvFoto foto;
    public final EvMuzik muzik;
    public final EvAdim adim;
    public final EvNotlar notlar;
    public final EvBildirim bildirim;
    public final EvKisiler kisiler;
    public final EvSistem sistem;
    private final EvKaynak[] mKaynaklar;

    /** Minute ticks and date / zone changes: the clocks and "today" move on. */
    private final BroadcastReceiver mZaman = new BroadcastReceiver() {
        @Override
        public void onReceive(Context cc, Intent i) {
            String a = i.getAction();
            if (Intent.ACTION_DATE_CHANGED.equals(a) || Intent.ACTION_TIMEZONE_CHANGED.equals(a)
                    || Intent.ACTION_TIME_CHANGED.equals(a)) {
                for (EvKaynak k : mKaynaklar) k.gunDegisti();
            }
            degisti();
        }
    };

    private EvVeri(Context c) {
        this.c = c;
        hava = new EvHava(this);
        takvim = new EvTakvim(this);
        pil = new EvPil(this);
        foto = new EvFoto(this);
        muzik = new EvMuzik(this);
        adim = new EvAdim(this);
        notlar = new EvNotlar(this);
        bildirim = new EvBildirim(this);
        kisiler = new EvKisiler(this);
        sistem = new EvSistem(this);
        mKaynaklar = new EvKaynak[] {hava, takvim, pil, foto, muzik, adim, notlar, bildirim, kisiler, sistem};
    }

    /** [d] shows the data: the sources run while at least one listener is there. */
    public void ekle(Dinleyici d) {
        if (d == null || mDinleyici.contains(d)) return;
        mDinleyici.add(d);
        if (!mCalisiyor) basla();
    }

    public void cikar(Dinleyici d) {
        mDinleyici.remove(d);
        if (mDinleyici.isEmpty() && mCalisiyor) dur();
    }

    private void basla() {
        mCalisiyor = true;
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_DATE_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        try {
            c.registerReceiver(mZaman, f, Context.RECEIVER_NOT_EXPORTED);
        } catch (RuntimeException e) {
            // a host without receivers (an offscreen render) still draws the data read once
        }
        for (EvKaynak k : mKaynaklar) {
            try {
                k.basla();
            } catch (RuntimeException e) {
                k.hata = "Okunamadı";
            }
        }
    }

    private void dur() {
        mCalisiyor = false;
        try {
            c.unregisterReceiver(mZaman);
        } catch (IllegalArgumentException e) {
            // not registered
        }
        for (EvKaynak k : mKaynaklar) {
            try {
                k.dur();
            } catch (RuntimeException e) {
                // a source that failed to stop is dropped with the hub's listeners anyway
            }
        }
    }

    /** Whether the sources are running (someone shows them). */
    public boolean calisiyor() {
        return mCalisiyor;
    }

    /** Permissions changed (the user answered a request): every source starts over with what it may read now. */
    public void izinDegisti() {
        if (!mCalisiyor) return;
        for (EvKaynak k : mKaynaklar) {
            try {
                k.dur();
                k.basla();
            } catch (RuntimeException e) {
                k.hata = "Okunamadı";
            }
        }
        degisti();
    }

    /** Asks every source to read again now (pull to refresh, the widget's own refresh). */
    public void yenile() {
        for (EvKaynak k : mKaynaklar) k.yenile();
    }

    /** A source has new data: listeners hear it once, shortly, on the main thread. */
    void degisti() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            ana.post(this::degisti);
            return;
        }
        if (mBildirimBekliyor) return;
        mBildirimBekliyor = true;
        ana.postDelayed(() -> {
            mBildirimBekliyor = false;
            for (Dinleyici d : mDinleyici) d.evVerisiDegisti();
        }, 80);
    }

    /** Runs [r] on the hub's background thread. */
    void arkada(Runnable r) {
        mIs.execute(r);
    }

    /** The next alarm the user set ("Bugün 07:30", "Yarın 06:45", "Cuma 08:00"); null = none. */
    public static String sonrakiAlarm(Context c) {
        android.app.AlarmManager am = c.getSystemService(android.app.AlarmManager.class);
        android.app.AlarmManager.AlarmClockInfo i = am == null ? null : am.getNextAlarmClock();
        if (i == null) return null;
        java.util.Calendar t = java.util.Calendar.getInstance();
        t.setTimeInMillis(i.getTriggerTime());
        java.util.Calendar bugun = java.util.Calendar.getInstance();
        int fark = t.get(java.util.Calendar.DAY_OF_YEAR) - bugun.get(java.util.Calendar.DAY_OF_YEAR)
                + (t.get(java.util.Calendar.YEAR) - bugun.get(java.util.Calendar.YEAR)) * 365;
        String gun = fark == 0 ? "Bugün" : fark == 1 ? "Yarın" : EvTakvim.gunAdi(t, false);
        return String.format(java.util.Locale.ROOT, "%s %02d:%02d", gun, t.get(java.util.Calendar.HOUR_OF_DAY),
                t.get(java.util.Calendar.MINUTE));
    }

    /** This phone's next alarm time ("07:30"); null = none. */
    public String alarmSaati() {
        return sonrakiAlarmSaati(c);
    }

    /** This phone's next alarm in words ("Yarın 07:30"); null = none. */
    public String alarm() {
        return sonrakiAlarm(c);
    }

    /** The next alarm's time only ("07:30"); null = none. */
    public static String sonrakiAlarmSaati(Context c) {
        android.app.AlarmManager am = c.getSystemService(android.app.AlarmManager.class);
        android.app.AlarmManager.AlarmClockInfo i = am == null ? null : am.getNextAlarmClock();
        return i == null ? null : EvTakvim.saat(i.getTriggerTime());
    }

    /** Whether the app holds [izin]. */
    boolean izin(String izin) {
        return c.checkSelfPermission(izin) == PackageManager.PERMISSION_GRANTED;
    }

    /** One source of real data. */
    abstract static class EvKaynak {
        final EvVeri v;
        final Context c;
        /** Why the source has nothing to show (null = fine), in the words the widget prints. */
        volatile String hata;

        EvKaynak(EvVeri v) {
            this.v = v;
            this.c = v.c;
        }

        abstract void basla();

        abstract void dur();

        /** Read again now. */
        void yenile() {
        }

        /** A new day (or a new zone): day-bound data starts over. */
        void gunDegisti() {
        }

        /** The text the widget shows when there is nothing (null = there is data). */
        public String hata() {
            return hata;
        }

        void degisti() {
            v.degisti();
        }
    }
}
