/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.anaekran;

import android.Manifest;
import android.content.ContentUris;
import android.database.ContentObserver;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.provider.MediaStore;
import android.util.Size;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * Real photos for the photo widget, the way a memories widget picks them: first the photos taken on this day in
 * earlier years ("1 yıl önce"), then favourites, then the latest ones. A new photo every hour; the bitmap is a
 * thumbnail from the media store (never the full image). Needs READ_MEDIA_IMAGES; without it the widget asks.
 */
public final class EvFoto extends EvVeri.EvKaynak {

    /** The photo on show. */
    public static final class Ani {
        public Bitmap resim;
        /** "1 yıl önce", "Favoriler", "Son çekilenler". */
        public String baslik;
        /** "10 Aralık 2025". */
        public String tarih;
        public Uri uri;
        public long zaman;
        /** The file's own name ("IMG_20251210_183012.jpg"); null when the store does not say. */
        public String ad;
    }

    private static final long SURE_MS = 60L * 60L * 1000L;
    private static final int EN_FAZLA = 24;

    private volatile Ani mAni;
    private final List<Long> mAday = new ArrayList<>();
    private String mAdayBaslik = "";
    private final List<Long> mAdayZaman = new ArrayList<>();
    private int mSira;
    private boolean mIzliyor;
    private final ContentObserver mGozcu = new ContentObserver(null) {
        @Override
        public void onChange(boolean kendi, Uri u) {
            v.ana.removeCallbacks(mGecikmeli);
            v.ana.postDelayed(mGecikmeli, 3000);
        }
    };
    private final Runnable mGecikmeli = this::yenile;
    private final Runnable mDongu = new Runnable() {
        @Override
        public void run() {
            sonraki();
            v.ana.postDelayed(this, SURE_MS);
        }
    };

    EvFoto(EvVeri v) {
        super(v);
    }

    /** The photo on show (null while there is none). */
    public Ani ani() {
        return mAni;
    }

    @Override
    void basla() {
        if (!izinVar()) {
            hata = "Fotoğraf izni yok";
            degisti();
            return;
        }
        if (!mIzliyor) {
            try {
                c.getContentResolver().registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true,
                        mGozcu);
                mIzliyor = true;
            } catch (SecurityException e) {
                // one read still works
            }
        }
        yenile();
        v.ana.removeCallbacks(mDongu);
        v.ana.postDelayed(mDongu, SURE_MS);
    }

    @Override
    void dur() {
        v.ana.removeCallbacks(mDongu);
        v.ana.removeCallbacks(mGecikmeli);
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
        if (!izinVar()) {
            hata = "Fotoğraf izni yok";
            return;
        }
        v.arkada(() -> {
            adaylariBul();
            mSira = 0;
            yukle();
        });
    }

    /** Shows the next photo of the set (a tap on the widget, or the hourly turn). */
    public void sonraki() {
        v.arkada(() -> {
            mSira++;
            yukle();
        });
    }

    private boolean izinVar() {
        return v.izin(Manifest.permission.READ_MEDIA_IMAGES) || v.izin(Manifest.permission.READ_EXTERNAL_STORAGE);
    }

    private void adaylariBul() {
        synchronized (mAday) {
            mAday.clear();
            mAdayZaman.clear();
            Calendar k = Calendar.getInstance();
            int bugunAy = k.get(Calendar.MONTH);
            int bugunGun = k.get(Calendar.DAY_OF_MONTH);
            int buYil = k.get(Calendar.YEAR);
            // 1) this day in earlier years (± one day)
            List<long[]> yildonumu = new ArrayList<>();
            List<long[]> favori = new ArrayList<>();
            List<long[]> son = new ArrayList<>();
            String[] alan = {MediaStore.Images.Media._ID, MediaStore.Images.Media.DATE_TAKEN,
                    MediaStore.Images.Media.DATE_ADDED, MediaStore.Images.Media.IS_FAVORITE,
                    MediaStore.Images.Media.WIDTH, MediaStore.Images.Media.HEIGHT};
            try (Cursor cu = c.getContentResolver().query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, alan,
                    MediaStore.Images.Media.MIME_TYPE + " LIKE 'image/%'", null,
                    MediaStore.Images.Media.DATE_TAKEN + " DESC")) {
                if (cu == null) {
                    hata = "Fotoğraflar okunamadı";
                    return;
                }
                Calendar t = Calendar.getInstance();
                int n = 0;
                while (cu.moveToNext() && n < 6000) {
                    n++;
                    long id = cu.getLong(0);
                    long zaman = cu.isNull(1) ? cu.getLong(2) * 1000L : cu.getLong(1);
                    int en = cu.getInt(4);
                    int boy = cu.getInt(5);
                    // screenshots and tiny images are not memories
                    if (en > 0 && boy > 0 && Math.min(en, boy) < 480) continue;
                    t.setTimeInMillis(zaman);
                    if (t.get(Calendar.YEAR) < buYil && t.get(Calendar.MONTH) == bugunAy
                            && Math.abs(t.get(Calendar.DAY_OF_MONTH) - bugunGun) <= 1) {
                        yildonumu.add(new long[] {id, zaman});
                    }
                    if (cu.getInt(3) == 1) favori.add(new long[] {id, zaman});
                    if (son.size() < EN_FAZLA) son.add(new long[] {id, zaman});
                }
            } catch (SecurityException e) {
                hata = "Fotoğraf izni yok";
                return;
            } catch (RuntimeException e) {
                hata = "Fotoğraflar okunamadı";
                return;
            }
            List<long[]> secilen;
            if (!yildonumu.isEmpty()) {
                secilen = yildonumu;
                mAdayBaslik = "";
            } else if (!favori.isEmpty()) {
                secilen = favori;
                mAdayBaslik = "Favoriler";
            } else {
                secilen = son;
                mAdayBaslik = "Son çekilenler";
            }
            for (int i = 0; i < secilen.size() && i < EN_FAZLA; i++) {
                mAday.add(secilen.get(i)[0]);
                mAdayZaman.add(secilen.get(i)[1]);
            }
            hata = mAday.isEmpty() ? "Fotoğraf yok" : null;
        }
    }

    private void yukle() {
        long id;
        long zaman;
        String baslik;
        synchronized (mAday) {
            if (mAday.isEmpty()) {
                mAni = null;
                degisti();
                return;
            }
            int i = Math.floorMod(mSira, mAday.size());
            id = mAday.get(i);
            zaman = mAdayZaman.get(i);
            baslik = mAdayBaslik;
        }
        Uri u = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id);
        Bitmap b;
        try {
            b = c.getContentResolver().loadThumbnail(u, new Size(720, 720), null);
        } catch (IOException | RuntimeException e) {
            return;
        }
        Ani a = new Ani();
        a.resim = b;
        a.uri = u;
        a.zaman = zaman;
        try (android.database.Cursor k0 = c.getContentResolver().query(u,
                new String[] {MediaStore.Images.Media.DISPLAY_NAME}, null, null, null)) {
            if (k0 != null && k0.moveToFirst()) a.ad = k0.getString(0);
        } catch (RuntimeException e) {
            a.ad = null;
        }
        Calendar k = Calendar.getInstance();
        k.setTimeInMillis(zaman);
        a.tarih = String.format(Locale.ROOT, "%d %s %d", k.get(Calendar.DAY_OF_MONTH),
                EvTakvim.ayAdi(k.get(Calendar.MONTH)), k.get(Calendar.YEAR));
        if (baslik.isEmpty()) {
            int yil = Calendar.getInstance().get(Calendar.YEAR) - k.get(Calendar.YEAR);
            a.baslik = yil + " yıl önce";
        } else {
            a.baslik = baslik;
        }
        // the old thumbnail is left to the collector: a frame being drawn may still hold it
        mAni = a;
        degisti();
    }
}
