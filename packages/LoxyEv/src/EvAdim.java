/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.anaekran;

import android.Manifest;
import android.content.SharedPreferences;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;

import java.util.Calendar;

/**
 * Real steps for the activity widget, from the phone's own step counter (the hardware counts even while the app
 * sleeps; the sensor gives the total since boot). Today's count is that total minus the day's baseline, kept on
 * disk and carried across reboots; the last seven days are kept too. Distance and energy are derived from the steps
 * and shown as estimates. Needs ACTIVITY_RECOGNITION; a phone without the sensor says so.
 */
public final class EvAdim extends EvVeri.EvKaynak implements SensorEventListener {

    public static final int HEDEF = 8000;
    private static final String DOSYA = "loxy_ev_adim";

    private SensorManager mSm;
    private Sensor mSayac;
    private boolean mKayitli;
    private volatile int mBugun = -1;
    private final int[] mHafta = new int[7];

    EvAdim(EvVeri v) {
        super(v);
        SharedPreferences p = tercih();
        for (int i = 0; i < 7; i++) mHafta[i] = p.getInt("g" + i, -1);
    }

    /** Steps today (-1 = unknown). */
    public int bugun() {
        return mBugun;
    }

    /** Today's share of the goal, 0..∞. */
    public float oran() {
        return mBugun < 0 ? 0f : mBugun / (float) HEDEF;
    }

    /** Kilometres walked today, estimated from the steps (0.74 m a step). */
    public float km() {
        return mBugun < 0 ? 0f : mBugun * 0.74f / 1000f;
    }

    /** Kilocalories, estimated (0.04 kcal a step). */
    public int kcal() {
        return mBugun < 0 ? 0 : Math.round(mBugun * 0.04f);
    }

    /** Steps of the last seven days, oldest first, today last (-1 = no record). */
    public int[] hafta() {
        int[] h = mHafta.clone();
        h[6] = mBugun;
        return h;
    }

    @Override
    void basla() {
        mSm = c.getSystemService(SensorManager.class);
        mSayac = mSm == null ? null : mSm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER);
        if (mSayac == null) {
            hata = "Adım sayar yok";
            degisti();
            return;
        }
        if (!v.izin(Manifest.permission.ACTIVITY_RECOGNITION)) {
            hata = "Hareket izni yok";
            degisti();
            return;
        }
        if (!mKayitli) {
            // batched: the hardware wakes nobody, a reading arrives within a minute
            mKayitli = mSm.registerListener(this, mSayac, SensorManager.SENSOR_DELAY_NORMAL, 60_000_000);
        }
        hata = mKayitli ? null : "Adım sayar açılamadı";
        degisti();
    }

    @Override
    void dur() {
        if (mKayitli && mSm != null) mSm.unregisterListener(this);
        mKayitli = false;
    }

    @Override
    void gunDegisti() {
        if (mBugun >= 0) {
            gunuKaydir();
        }
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        long toplam = (long) e.values[0];
        SharedPreferences p = tercih();
        int gun = gunNo();
        int kayitliGun = p.getInt("gun", -1);
        long taban = p.getLong("taban", -1);
        long son = p.getLong("son", -1);
        SharedPreferences.Editor ed = p.edit();
        if (kayitliGun != gun) {
            // a new day: yesterday's count goes into the week, today starts at the current total
            if (kayitliGun >= 0 && son >= 0 && taban >= 0) {
                int dun = (int) Math.max(0, son - taban + p.getLong("ek", 0));
                kaydir(gun - kayitliGun, dun);
                for (int i = 0; i < 7; i++) ed.putInt("g" + i, mHafta[i]);
            }
            taban = toplam;
            ed.putInt("gun", gun).putLong("taban", taban).putLong("ek", 0);
        } else if (son >= 0 && toplam < son) {
            // the counter restarted (a reboot): what was counted before is kept as an extra
            ed.putLong("ek", p.getLong("ek", 0) + Math.max(0, son - taban));
            taban = 0;
            ed.putLong("taban", 0);
        }
        ed.putLong("son", toplam).apply();
        mBugun = (int) Math.max(0, toplam - taban + p.getLong("ek", 0));
        degisti();
    }

    @Override
    public void onAccuracyChanged(Sensor s, int d) {
    }

    private void gunuKaydir() {
        SharedPreferences p = tercih();
        int gun = gunNo();
        int kayitliGun = p.getInt("gun", -1);
        if (kayitliGun < 0 || kayitliGun == gun) return;
        kaydir(gun - kayitliGun, mBugun);
        SharedPreferences.Editor ed = p.edit();
        for (int i = 0; i < 7; i++) ed.putInt("g" + i, mHafta[i]);
        ed.putInt("gun", gun).putLong("taban", p.getLong("son", 0)).putLong("ek", 0).apply();
        mBugun = 0;
        degisti();
    }

    /** Moves the week [gunler] days on; [dun] is the count of the day that ended. */
    private void kaydir(int gunler, int dun) {
        mHafta[6] = dun;
        int k = Math.max(1, Math.min(7, gunler));
        for (int s = 0; s < k; s++) {
            System.arraycopy(mHafta, 1, mHafta, 0, 6);
            mHafta[6] = -1;
        }
        // days skipped (the phone was off) stay unknown; the ended day sits right before today
        if (k <= 6) mHafta[6 - k] = dun;
    }

    private SharedPreferences tercih() {
        return c.getSharedPreferences(DOSYA, android.content.Context.MODE_PRIVATE);
    }

    /** Days since the epoch in local time. */
    private static int gunNo() {
        Calendar k = Calendar.getInstance();
        long yerel = k.getTimeInMillis() + k.get(Calendar.ZONE_OFFSET) + k.get(Calendar.DST_OFFSET);
        return (int) (yerel / (24L * 3600L * 1000L));
    }
}
