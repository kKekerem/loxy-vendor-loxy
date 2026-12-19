/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.VersionedPackage;
import android.database.ContentObserver;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.Log;
import android.widget.Toast;

import com.loxy.common.LoxyKeys;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Home screen version (item 272, user 16 Dec: "olur da beğenmezsem diye şuanki launcher3'ün yedeğini al, ayarlardan
 * loxy ve base launcher3'ü seçebilelim").
 *
 * <ul>
 *   <li><b>loxy</b>: the Launcher3 of the system image (the one the Loxy design work keeps changing).</li>
 *   <li><b>yedek</b>: the Launcher3 the phone ran on 16 Dec (its 18 Nov build), kept in the image as
 *       /product/etc/loxy/ana_ekran/. It is installed as an update of the SAME package (com.android.launcher3), so
 *       the home layout, widgets and folders stay, it stays the recents/gesture provider, and nothing else in the
 *       system has to know about two launchers.</li>
 * </ul>
 *
 * <p>Going back to "loxy" removes that update. Both builds carry version code 37 and the same app id, so the package
 * manager keeps the app data on that removal (DeletePackageHelper.deleteInstalledSystemPackage). On the first boot
 * of a new system build, with "loxy" chosen, an update installed BEFORE that build is removed too: otherwise an old
 * update (the 18 Nov one on the phone now) would hide the new home screen. Updates installed after the build (adb
 * test installs) are left alone.
 *
 * <p>Failures are not hidden: the setting goes back to what is really installed and a toast says why.
 */
final class HomeVersionController {
    private static final String TAG = "LoxyHomeVersion";
    static final String LOXY = "loxy";
    static final String YEDEK = "yedek";
    static final String PKG = "com.android.launcher3";
    static final File APK = new File("/product/etc/loxy/ana_ekran/Launcher3_yedek_20261216.yedek");
    /** What is installed now (written only after a successful install / removal). */
    private static final String APPLIED = "loxy_home_version_applied";
    /** Build this device reconciled the choice for (Build.TIME, as a string). */
    private static final String BUILD = "loxy_home_version_build";
    private static final String ACTION = "com.loxy.services.HOME_VERSION_RESULT";

    private final Context mContext;
    private final ContentResolver mResolver;
    private final Handler mWorker;
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private boolean mApplying;

    HomeVersionController(Context context, Handler worker) {
        mContext = context;
        mResolver = context.getContentResolver();
        mWorker = worker;
    }

    void start() {
        mResolver.registerContentObserver(Settings.Secure.getUriFor(LoxyKeys.HOME_VERSION), false,
                new ContentObserver(mWorker) {
                    @Override
                    public void onChange(boolean selfChange) {
                        apply(true);
                    }
                }, UserHandle.USER_ALL);
        String build = Long.toString(Build.TIME);
        if (!build.equals(Settings.Secure.getString(mResolver, BUILD))) {
            apply(false);
            Settings.Secure.putString(mResolver, BUILD, build);
        }
    }

    private String wanted() {
        String v = Settings.Secure.getString(mResolver, LoxyKeys.HOME_VERSION);
        return YEDEK.equals(v) ? YEDEK : LOXY;
    }

    /** @param explicit the user changed the setting now (else: first boot of a new build). */
    private void apply(boolean explicit) {
        if (mApplying) return;
        String want = wanted();
        if (explicit && want.equals(Settings.Secure.getString(mResolver, APPLIED))) return;
        mApplying = true;
        try {
            PackageManager pm = mContext.getPackageManager();
            PackageInfo info = pm.getPackageInfo(PKG, 0);
            boolean updated = (info.applicationInfo.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;
            if (LOXY.equals(want)) {
                if (updated && (explicit || info.lastUpdateTime < Build.TIME)) {
                    removeUpdate();
                    toast(explicit ? "Ana ekran: Loxy (güncel). Simge düzenin korundu." : null);
                }
            } else if (explicit || !updated) {
                if (!APK.isFile()) throw new IOException("yedek ana ekran sistemde yok: " + APK);
                install();
                toast(explicit ? "Ana ekran: Launcher3 yedeği (16 Ara). Simge düzenin korundu." : null);
            }
            Settings.Secure.putString(mResolver, APPLIED, want);
        } catch (Exception e) {
            Log.e(TAG, "home version " + want + " failed", e);
            // The setting goes back to what is really installed. APPLIED is written first, so the observer that this
            // write wakes up sees nothing to do (it never "retries" by installing the other version).
            String back = Settings.Secure.getString(mResolver, APPLIED);
            if (back == null) back = isUpdated() ? YEDEK : LOXY;
            Settings.Secure.putString(mResolver, APPLIED, back);
            if (!back.equals(want)) Settings.Secure.putString(mResolver, LoxyKeys.HOME_VERSION, back);
            toast("Ana ekran değiştirilemedi: " + e.getMessage());
        } finally {
            mApplying = false;
        }
    }

    private boolean isUpdated() {
        try {
            ApplicationInfo ai = mContext.getPackageManager().getApplicationInfo(PKG, 0);
            return (ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private void install() throws Exception {
        PackageInstaller installer = mContext.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams p =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        p.setAppPackageName(PKG);
        p.setSize(APK.length());
        p.setInstallReason(PackageManager.INSTALL_REASON_USER);
        p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        int id = installer.createSession(p);
        run(id, () -> {
            try (PackageInstaller.Session s = installer.openSession(id)) {
                try (OutputStream o = s.openWrite("base.apk", 0, APK.length());
                        InputStream in = new FileInputStream(APK)) {
                    byte[] b = new byte[256 * 1024];
                    int n;
                    while ((n = in.read(b)) > 0) o.write(b, 0, n);
                    s.fsync(o);
                }
                s.commit(sender(id));
            }
        });
    }

    private void removeUpdate() throws Exception {
        PackageInstaller installer = mContext.getPackageManager().getPackageInstaller();
        int id = 0x4c58; // fixed request code: one removal at a time (mApplying)
        run(id, () -> installer.uninstall(
                new VersionedPackage(PKG, PackageManager.VERSION_CODE_HIGHEST),
                PackageManager.DELETE_ALL_USERS | PackageManager.DELETE_KEEP_DATA, sender(id)));
    }

    private android.content.IntentSender sender(int id) {
        return PendingIntent.getBroadcast(mContext, id,
                new Intent(ACTION + "." + id).setPackage(mContext.getPackageName()),
                PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT).getIntentSender();
    }

    private interface Step {
        void run() throws Exception;
    }

    /** Runs one install / removal and waits for the package manager's answer. */
    private void run(int id, Step step) throws Exception {
        final int[] status = {PackageInstaller.STATUS_FAILURE};
        final String[] message = {null};
        CountDownLatch done = new CountDownLatch(1);
        BroadcastReceiver r = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                int s = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
                if (s == PackageInstaller.STATUS_PENDING_USER_ACTION) return; // not for the system uid
                status[0] = s;
                message[0] = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                done.countDown();
            }
        };
        mContext.registerReceiver(r, new IntentFilter(ACTION + "." + id), Context.RECEIVER_NOT_EXPORTED);
        try {
            step.run();
            if (!done.await(3, TimeUnit.MINUTES)) throw new IOException("paket yöneticisi yanıt vermedi");
        } finally {
            mContext.unregisterReceiver(r);
        }
        if (status[0] != PackageInstaller.STATUS_SUCCESS) {
            throw new IOException(message[0] != null ? message[0] : "durum " + status[0]);
        }
    }

    private void toast(String text) {
        if (text == null) return;
        mMain.post(() -> Toast.makeText(mContext, text, Toast.LENGTH_LONG).show());
    }
}
