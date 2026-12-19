/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.anaekran;

import android.app.NotificationManager;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.location.LocationManager;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiManager;
import android.provider.AlarmClock;
import android.provider.MediaStore;
import android.provider.Settings;
import android.telephony.TelephonyManager;
import android.view.Window;
import android.view.WindowManager;

/**
 * The phone's switches and levels as they really are, for the Denetim Merkezi (10 Dec: its tiles were fixed
 * "Açık", "Ev", "Turkcell", "Kulaklık bağlı" and sliders at 60 %). Each state is read from its own service and
 * followed by its own broadcast / observer; a change is announced like every other source.
 *
 * <p>Switching: what an app may switch, it switches for real (the torch, the ringer, the media volume, Do Not
 * Disturb with the policy access, the brightness with the "modify system settings" access — without it, the
 * window's own brightness and a request). What only the system may switch (Wi-Fi, Bluetooth, mobile data, airplane
 * mode, location) opens the system's own panel or page for it, where the user switches it with one tap. When Loxy
 * runs as the system (SystemUI), the same calls switch directly.
 */
public final class EvSistem extends EvVeri.EvKaynak {

    /** The switches the centre shows. */
    public enum Anahtar {
        WIFI, BLUETOOTH, MOBIL, UCAK, RAHATSIZ_ETME, FENER, KONUM, DONDURME_KILIDI, SESSIZ, KARANLIK,
        ERISIM_NOKTASI, YANSITMA
    }

    private final WifiManager mWifi;
    private final ConnectivityManager mBag;
    private final BluetoothAdapter mBt;
    private final AudioManager mSes;
    private final NotificationManager mBildirim;
    private final LocationManager mKonum;
    private final CameraManager mKamera;
    private final TelephonyManager mTel;
    private String mFenerKamera;
    private volatile boolean mFener;
    private volatile boolean mWifiBagli;
    private volatile boolean mMobilBagli;
    private boolean mDinliyor;

    private final BroadcastReceiver mAlici = new BroadcastReceiver() {
        @Override
        public void onReceive(Context cc, Intent i) {
            degisti();
        }
    };

    private final ContentObserver mAyar = new ContentObserver(v.ana) {
        @Override
        public void onChange(boolean kendi) {
            degisti();
        }
    };

    private final ConnectivityManager.NetworkCallback mAg = new ConnectivityManager.NetworkCallback() {
        @Override
        public void onCapabilitiesChanged(Network n, NetworkCapabilities nc) {
            agOku();
        }

        @Override
        public void onLost(Network n) {
            agOku();
        }
    };

    private final CameraManager.TorchCallback mFenerGeri = new CameraManager.TorchCallback() {
        @Override
        public void onTorchModeChanged(String id, boolean acik) {
            if (id.equals(mFenerKamera)) {
                mFener = acik;
                degisti();
            }
        }
    };

    EvSistem(EvVeri v) {
        super(v);
        mWifi = c.getSystemService(WifiManager.class);
        mBag = c.getSystemService(ConnectivityManager.class);
        BluetoothManager bm = c.getSystemService(BluetoothManager.class);
        mBt = bm == null ? null : bm.getAdapter();
        mSes = c.getSystemService(AudioManager.class);
        mBildirim = c.getSystemService(NotificationManager.class);
        mKonum = c.getSystemService(LocationManager.class);
        mKamera = c.getSystemService(CameraManager.class);
        mTel = c.getSystemService(TelephonyManager.class);
    }

    @Override
    void basla() {
        IntentFilter f = new IntentFilter();
        f.addAction(WifiManager.WIFI_STATE_CHANGED_ACTION);
        f.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        f.addAction(BluetoothDevice.ACTION_ACL_CONNECTED);
        f.addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED);
        f.addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED);
        f.addAction(AudioManager.RINGER_MODE_CHANGED_ACTION);
        f.addAction("android.media.VOLUME_CHANGED_ACTION");
        f.addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED);
        f.addAction(LocationManager.MODE_CHANGED_ACTION);
        f.addAction(Intent.ACTION_CONFIGURATION_CHANGED);
        try {
            c.registerReceiver(mAlici, f, Context.RECEIVER_EXPORTED);
            c.getContentResolver().registerContentObserver(Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS),
                    false, mAyar);
            c.getContentResolver().registerContentObserver(
                    Settings.System.getUriFor(Settings.System.ACCELEROMETER_ROTATION), false, mAyar);
            c.getContentResolver().registerContentObserver(
                    Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS_MODE), false, mAyar);
            if (mBag != null) mBag.registerDefaultNetworkCallback(mAg, v.ana);
            mFenerKamera = fenerliKamera();
            if (mKamera != null && mFenerKamera != null) mKamera.registerTorchCallback(mFenerGeri, v.ana);
            mDinliyor = true;
        } catch (RuntimeException e) {
            // a host without receivers still reads the states once
        }
        agOku();
        degisti();
    }

    @Override
    void dur() {
        if (!mDinliyor) return;
        mDinliyor = false;
        try {
            c.unregisterReceiver(mAlici);
        } catch (IllegalArgumentException e) {
            // not registered
        }
        c.getContentResolver().unregisterContentObserver(mAyar);
        if (mBag != null) {
            try {
                mBag.unregisterNetworkCallback(mAg);
            } catch (IllegalArgumentException e) {
                // not registered
            }
        }
        if (mKamera != null) mKamera.unregisterTorchCallback(mFenerGeri);
    }

    private void agOku() {
        boolean w = false;
        boolean m = false;
        if (mBag != null) {
            try {
                for (Network n : mBag.getAllNetworks()) {
                    NetworkCapabilities nc = mBag.getNetworkCapabilities(n);
                    if (nc == null || !nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue;
                    if (nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) w = true;
                    if (nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) m = true;
                }
            } catch (SecurityException e) {
                // ACCESS_NETWORK_STATE is in every Loxy manifest; without it the states stay off
            }
        }
        mWifiBagli = w;
        mMobilBagli = m;
        degisti();
    }

    // ------------------------------------------------------------------ reading

    /** Whether [a] is on now. */
    public boolean acik(Anahtar a) {
        try {
            switch (a) {
                case WIFI:
                    return mWifi != null && mWifi.isWifiEnabled();
                case BLUETOOTH:
                    return mBt != null && mBt.isEnabled();
                case MOBIL:
                    return mMobilBagli || (mTel != null && mTel.getSimState() == TelephonyManager.SIM_STATE_READY
                            && Settings.Global.getInt(c.getContentResolver(), "mobile_data", 1) == 1);
                case UCAK:
                    return Settings.Global.getInt(c.getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) == 1;
                case RAHATSIZ_ETME:
                    return mBildirim != null
                            && mBildirim.getCurrentInterruptionFilter() > NotificationManager.INTERRUPTION_FILTER_ALL;
                case FENER:
                    return mFener;
                case KONUM:
                    return mKonum != null && mKonum.isLocationEnabled();
                case DONDURME_KILIDI:
                    return Settings.System.getInt(c.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 1)
                            == 0;
                case SESSIZ:
                    return mSes != null && mSes.getRingerMode() != AudioManager.RINGER_MODE_NORMAL;
                case KARANLIK:
                    return (c.getResources().getConfiguration().uiMode
                            & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                            == android.content.res.Configuration.UI_MODE_NIGHT_YES;
                default:
                    return false;
            }
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** The words under a switch: what it is connected to, or Açık / Kapalı. */
    public String alt(Anahtar a) {
        boolean on = acik(a);
        switch (a) {
            case WIFI:
                return !on ? "Kapalı" : mWifiBagli ? "Bağlı" : "Bağlı değil";
            case BLUETOOTH: {
                if (!on) return "Kapalı";
                String d = btCihazi();
                return d != null ? d : "Bağlı cihaz yok";
            }
            case MOBIL: {
                String op = operator();
                if (!on) return "Kapalı";
                return op != null ? op : "Açık";
            }
            case SESSIZ:
                return on ? (mSes.getRingerMode() == AudioManager.RINGER_MODE_VIBRATE ? "Titreşim" : "Sessiz") : "Zil açık";
            case RAHATSIZ_ETME:
                return on ? "Açık" : "Kapalı";
            default:
                return on ? "Açık" : "Kapalı";
        }
    }

    /** The carrier's name ("Turkcell"); null without a SIM. */
    public String operator() {
        if (mTel == null) return null;
        try {
            String s = mTel.getNetworkOperatorName();
            return s == null || s.isEmpty() ? null : s;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The first connected Bluetooth device that reports its battery (the batteries source knows them). */
    public String btCihazi() {
        for (EvPil.Pil p : v.pil.cihazlar()) {
            if (p.ad != null) return p.ad;
        }
        return null;
    }

    /** The screen brightness 0..1 (the system's own setting). */
    public float parlaklik() {
        try {
            int b = Settings.System.getInt(c.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128);
            return Math.max(0f, Math.min(1f, b / 255f));
        } catch (RuntimeException e) {
            return 0.5f;
        }
    }

    /** The media volume 0..1. */
    public float ses() {
        if (mSes == null) return 0f;
        int m = mSes.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        return m <= 0 ? 0f : mSes.getStreamVolume(AudioManager.STREAM_MUSIC) / (float) m;
    }

    // ------------------------------------------------------------------ switching

    /**
     * Sets the brightness to [d] (0..1): the system's setting when the app may write it; otherwise the window's
     * own brightness, so the finger still sees the screen follow (returns false: the system setting needs access).
     */
    public boolean parlaklikAyarla(float d, Window w) {
        d = Math.max(0f, Math.min(1f, d));
        if (Settings.System.canWrite(c)) {
            try {
                Settings.System.putInt(c.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE,
                        Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
                Settings.System.putInt(c.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS,
                        Math.max(1, Math.round(d * 255)));
                return true;
            } catch (RuntimeException e) {
                // fall back to the window
            }
        }
        if (w != null) {
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.screenBrightness = Math.max(0.01f, d);
            w.setAttributes(lp);
        }
        return false;
    }

    /** Opens the page where the app is allowed to change system settings (the brightness). */
    public void yazmaIzniIste() {
        ac(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,
                android.net.Uri.fromParts("package", c.getPackageName(), null)));
    }

    /** Sets the media volume to [d] (0..1), for real. */
    public void sesAyarla(float d) {
        if (mSes == null) return;
        int m = mSes.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        try {
            mSes.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(Math.max(0f, Math.min(1f, d)) * m), 0);
        } catch (SecurityException e) {
            // Do Not Disturb forbids it: the slider stays where the phone is
        }
    }

    /**
     * Switches [a]: directly where an app may (returns true), else opens the system's panel / page for it (returns
     * false: the user switches it there).
     */
    public boolean degistir(Anahtar a) {
        switch (a) {
            case FENER:
                if (mKamera == null || mFenerKamera == null) return false;
                try {
                    mKamera.setTorchMode(mFenerKamera, !mFener);
                    return true;
                } catch (CameraAccessException | RuntimeException e) {
                    return false;
                }
            case SESSIZ:
                if (mSes == null) return false;
                try {
                    mSes.setRingerMode(acik(a) ? AudioManager.RINGER_MODE_NORMAL : AudioManager.RINGER_MODE_VIBRATE);
                    return true;
                } catch (SecurityException e) {
                    ac(new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS));
                    return false;
                }
            case RAHATSIZ_ETME:
                if (mBildirim != null && mBildirim.isNotificationPolicyAccessGranted()) {
                    mBildirim.setInterruptionFilter(acik(a) ? NotificationManager.INTERRUPTION_FILTER_ALL
                            : NotificationManager.INTERRUPTION_FILTER_PRIORITY);
                    return true;
                }
                ac(new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS));
                return false;
            case DONDURME_KILIDI:
                if (Settings.System.canWrite(c)) {
                    Settings.System.putInt(c.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION,
                            acik(a) ? 1 : 0);
                    return true;
                }
                yazmaIzniIste();
                return false;
            case WIFI:
                ac(new Intent(Settings.Panel.ACTION_WIFI));
                return false;
            case MOBIL:
                ac(new Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY));
                return false;
            case BLUETOOTH:
                ac(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
                return false;
            case UCAK:
                ac(new Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS));
                return false;
            case KONUM:
                ac(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
                return false;
            case KARANLIK:
                ac(new Intent(Settings.ACTION_DISPLAY_SETTINGS));
                return false;
            case ERISIM_NOKTASI:
                ac(new Intent("android.settings.TETHER_SETTINGS"));
                return false;
            case YANSITMA:
                ac(new Intent(Settings.ACTION_CAST_SETTINGS));
                return false;
            default:
                return false;
        }
    }

    /** The apps a tile opens: the camera, the calculator, a timer, the clock. */
    public boolean kameraAc() {
        return ac(new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA));
    }

    public boolean hesapMakinesiAc() {
        return ac(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR));
    }

    public boolean zamanlayiciAc() {
        return ac(new Intent(AlarmClock.ACTION_SHOW_TIMERS));
    }

    public boolean sesPaneliAc() {
        return ac(new Intent(Settings.Panel.ACTION_VOLUME));
    }

    private boolean ac(Intent i) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(i);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }

    private String fenerliKamera() {
        if (mKamera == null) return null;
        try {
            for (String id : mKamera.getCameraIdList()) {
                CameraCharacteristics k = mKamera.getCameraCharacteristics(id);
                Boolean flas = k.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer yon = k.get(CameraCharacteristics.LENS_FACING);
                if (Boolean.TRUE.equals(flas) && yon != null && yon == CameraCharacteristics.LENS_FACING_BACK) {
                    return id;
                }
            }
        } catch (CameraAccessException | RuntimeException e) {
            return null;
        }
        return null;
    }

    /** Whether the phone has a torch at all. */
    public boolean fenerVar() {
        return mFenerKamera != null || (mFenerKamera = fenerliKamera()) != null;
    }
}
