/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.anaekran;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;

import com.loxy.common.LoxyColors;
import com.loxy.parca.ParcaSembol;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * Real batteries for the battery widget: the phone's own (level, charging, how it charges, temperature) and every
 * connected Bluetooth device that reports its level (earbuds, watch, headset). Bluetooth levels need
 * BLUETOOTH_CONNECT; without it the widget shows the phone only and says why.
 */
public final class EvPil extends EvVeri.EvKaynak {

    /** One battery. */
    public static final class Pil {
        public String ad;
        /** 0–100; -1 = unknown. */
        public int seviye;
        public boolean sarj;
        /** The symbol of the device kind (phone, headphones, watch...). */
        public int sembol;
        /** "Kablolu", "Kablosuz", "USB" for the phone; null otherwise. */
        public String kaynak;
        /** °C × 10 (phone only; Integer.MIN_VALUE = unknown). */
        public int sicaklik = Integer.MIN_VALUE;
        public String adres;
    }

    private static final String ACTION_BT_PIL = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED";
    private static final String EXTRA_BT_PIL = "android.bluetooth.device.extra.BATTERY_LEVEL";

    private volatile Pil mTelefon;
    private volatile List<Pil> mCihazlar = Collections.emptyList();
    private boolean mKayitli;

    private final BroadcastReceiver mAlici = new BroadcastReceiver() {
        @Override
        public void onReceive(Context cc, Intent i) {
            if (Intent.ACTION_BATTERY_CHANGED.equals(i.getAction())) {
                mTelefon = telefon(i);
            } else {
                cihazlariOku();
            }
            degisti();
        }
    };

    EvPil(EvVeri v) {
        super(v);
    }

    @Override
    void basla() {
        if (mKayitli) return;
        IntentFilter f = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        Intent sabit = c.registerReceiver(mAlici, f);
        IntentFilter bt = new IntentFilter();
        bt.addAction(ACTION_BT_PIL);
        bt.addAction(BluetoothDevice.ACTION_ACL_CONNECTED);
        bt.addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED);
        bt.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        c.registerReceiver(mAlici, bt, Context.RECEIVER_EXPORTED);
        mKayitli = true;
        if (sabit != null) mTelefon = telefon(sabit);
        cihazlariOku();
        degisti();
    }

    @Override
    void dur() {
        if (!mKayitli) return;
        try {
            c.unregisterReceiver(mAlici);
        } catch (IllegalArgumentException e) {
            // already gone
        }
        mKayitli = false;
    }

    @Override
    void yenile() {
        cihazlariOku();
        degisti();
    }

    /** The phone's battery (null before the first reading). */
    public Pil telefon() {
        return mTelefon;
    }

    /** Connected devices that report a level, the phone excluded. */
    public List<Pil> cihazlar() {
        return mCihazlar;
    }

    /** The phone first, then the devices: what the widget lays out. */
    public List<Pil> hepsi() {
        List<Pil> l = new ArrayList<>();
        if (mTelefon != null) l.add(mTelefon);
        l.addAll(mCihazlar);
        return l;
    }

    private Pil telefon(Intent i) {
        Pil p = new Pil();
        p.ad = "Bu telefon";
        p.sembol = ParcaSembol.TELEFON;
        int sev = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int ol = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        p.seviye = sev < 0 || ol <= 0 ? -1 : Math.round(sev * 100f / ol);
        int d = i.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN);
        p.sarj = d == BatteryManager.BATTERY_STATUS_CHARGING || d == BatteryManager.BATTERY_STATUS_FULL;
        switch (i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)) {
            case BatteryManager.BATTERY_PLUGGED_AC:
                p.kaynak = "Kablolu";
                break;
            case BatteryManager.BATTERY_PLUGGED_USB:
                p.kaynak = "USB";
                break;
            case BatteryManager.BATTERY_PLUGGED_WIRELESS:
                p.kaynak = "Kablosuz";
                break;
            default:
                p.kaynak = null;
        }
        int t = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
        p.sicaklik = t;
        return p;
    }

    /** Reads the levels of the bonded devices that are connected; the hidden getters are reached by reflection. */
    private void cihazlariOku() {
        if (!v.izin(Manifest.permission.BLUETOOTH_CONNECT)) {
            mCihazlar = Collections.emptyList();
            hata = "Bluetooth izni yok";
            return;
        }
        hata = null;
        BluetoothManager bm = c.getSystemService(BluetoothManager.class);
        BluetoothAdapter ad = bm == null ? null : bm.getAdapter();
        if (ad == null || !ad.isEnabled()) {
            mCihazlar = Collections.emptyList();
            return;
        }
        List<Pil> l = new ArrayList<>();
        try {
            Set<BluetoothDevice> eslesen = ad.getBondedDevices();
            if (eslesen != null) {
                for (BluetoothDevice b : eslesen) {
                    if (!bagli(b)) continue;
                    int sev = seviye(b);
                    if (sev < 0 || sev > 100) continue;
                    Pil p = new Pil();
                    String isim = b.getAlias();
                    if (isim == null || isim.isEmpty()) isim = b.getName();
                    p.ad = isim == null ? "Cihaz" : isim;
                    p.seviye = sev;
                    p.sembol = sembol(b);
                    p.adres = b.getAddress();
                    l.add(p);
                }
            }
        } catch (SecurityException e) {
            hata = "Bluetooth izni yok";
        }
        Collections.sort(l, (a, b) -> a.ad.compareToIgnoreCase(b.ad));
        mCihazlar = l;
    }

    public static boolean bagli(BluetoothDevice b) {
        try {
            Method m = BluetoothDevice.class.getMethod("isConnected");
            Object o = m.invoke(b);
            return o instanceof Boolean && (Boolean) o;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    public static int seviye(BluetoothDevice b) {
        try {
            Method m = BluetoothDevice.class.getMethod("getBatteryLevel");
            Object o = m.invoke(b);
            return o instanceof Integer ? (Integer) o : -1;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return -1;
        }
    }

    public static int sembol(BluetoothDevice b) {
        BluetoothClass k;
        try {
            k = b.getBluetoothClass();
        } catch (SecurityException e) {
            return ParcaSembol.BLUETOOTH;
        }
        if (k == null) return ParcaSembol.BLUETOOTH;
        switch (k.getMajorDeviceClass()) {
            case BluetoothClass.Device.Major.AUDIO_VIDEO:
                return ParcaSembol.KULAKLIK;
            case BluetoothClass.Device.Major.WEARABLE:
                return ParcaSembol.SAAT_KOL;
            case BluetoothClass.Device.Major.COMPUTER:
                return ParcaSembol.DIZUSTU;
            case BluetoothClass.Device.Major.PHONE:
                return ParcaSembol.TELEFON;
            case BluetoothClass.Device.Major.PERIPHERAL:
                return ParcaSembol.KLAVYE;
            default:
                return ParcaSembol.BLUETOOTH;
        }
    }

    /** The ring colour for a level: green, amber under 20, red under 10, green when charging. */
    public static int renk(Pil p) {
        if (p.sarj) return LoxyColors.GREEN[1];
        if (p.seviye >= 0 && p.seviye <= 10) return LoxyColors.RED[1];
        if (p.seviye >= 0 && p.seviye <= 20) return LoxyColors.YELLOW[1];
        return LoxyColors.GREEN[1];
    }
}
