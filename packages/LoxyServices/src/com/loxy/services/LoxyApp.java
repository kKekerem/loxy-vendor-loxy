/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.app.Application;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;
import android.os.UserHandle;
import android.util.Log;

/**
 * Persistent Loxy system process (runs as the system uid, starts at boot).
 * Hosts the theme / solar engine, UI scale, boot animation staging, the
 * adaptive quality governor, the live capsule, edge gestures, back tap, wake
 * gestures, the Kestirmeler shortcut runner / automation engine and the activity
 * log. All settings UI lives in Settings; this process only applies what the
 * user chose there (Settings.Secure loxy_* keys).
 */
public class LoxyApp extends Application {
    static final String TAG = "LoxyServices";

    private static LoxyApp sInstance;
    private Handler mWorker;
    private ThemeController mTheme;
    private ScaleController mScale;
    private BootAnimStager mBootAnim;
    private QualityGovernor mQuality;

    public static LoxyApp get() {
        return sInstance;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        sInstance = this;
        if (UserHandle.myUserId() != UserHandle.USER_SYSTEM) {
            // Only the system user's process drives the device-wide state.
            return;
        }
        HandlerThread t = new HandlerThread("loxy-worker", Process.THREAD_PRIORITY_BACKGROUND);
        t.start();
        mWorker = new Handler(t.getLooper());
        // UI pieces live on the main thread (Choreographer-driven springs).
        Handler main = new Handler(Looper.getMainLooper());
        main.post(() -> {
            try {
                new IslandController(this, main).start();
            } catch (Throwable e) {
                Log.e(TAG, "Loxy UI services failed to start", e);
            }
            try {
                // One Hand Operation+ equivalent (loxy_edge_gestures).
                new EdgeGestureController(this, main).start();
            } catch (Throwable e) {
                Log.e(TAG, "Edge gestures failed to start", e);
            }
            try {
                // Back tap (loxy_back_tap): accelerometer while the screen is on.
                new BackTapController(this, main).start();
            } catch (Throwable e) {
                Log.e(TAG, "Back tap failed to start", e);
            }
            try {
                // Lift to wake and double tap to wake (the system's own switches).
                new WakeGestureController(this, main).start();
            } catch (Throwable e) {
                Log.e(TAG, "Wake gestures failed to start", e);
            }
        });
        try {
            // Loxy Güncelleme: twice-a-day look at the update server (madde 235).
            com.loxy.services.guncelleme.GuncellemeIsi.planla(this);
        } catch (Throwable e) {
            Log.e(TAG, "Update job failed to schedule", e);
        }
        try {
            // Kestirmeler automations (data in com.loxy.shortcuts, engine here).
            new AutomationEngine(this).start();
        } catch (Throwable e) {
            Log.e(TAG, "Automations failed to start", e);
        }
        try {
            // Nice Catch equivalent (loxy_activity_log): settings observers on its own thread.
            ActivityLog.get(this).start();
        } catch (Throwable e) {
            Log.e(TAG, "Activity log failed to start", e);
        }
        // Loxy Secure: root is taken back from an app that is removed (item 291).
        mWorker.post(() -> new RootGrants(this, mWorker).start());
        // ... and a phone that stays locked for long restarts (item 290).
        mWorker.post(() -> new LockRestart(this, mWorker).start());
        try {
            // What the small pieces of the lock screen and the AOD say (item 399).
            new LockFactsKeeper(this).start();
        } catch (Throwable e) {
            Log.e(TAG, "The lock screen's pieces stay empty", e);
        }
        mWorker.post(() -> {
            // Live capsule activities (timers, navigation, screen recording).
            LiveActivityListener.ensureGranted(this);
            try {
                FirstBoot.applyIfNeeded(this);
                mScale = new ScaleController(this, mWorker);
                mScale.start();
                mTheme = new ThemeController(this, mWorker);
                mTheme.start();
                // Subject layer of the lock wallpaper for the glass clock's depth effect.
                new DepthMaskController(this, mWorker).start();
                // The Loxy accent (blue by default) as the dynamic colour seed.
                new AccentController(this, mWorker).start();
                mBootAnim = new BootAnimStager(this, mWorker);
                mBootAnim.start();
                mQuality = new QualityGovernor(this, mWorker);
                mQuality.start();
                new SystemMappings(this, mWorker).start();
                new SoundThemeController(this, mWorker).start();
                // Akıllı AOD: pocket screen off, AOD only in the hours the user looks at it.
                new SmartAodController(this, mWorker).start();
                // The one file all glass is made from (item 421), with the older glass settings brought into it.
                new GlassFileKeeper(this, mWorker).start();
                // Icon shape and font overlays (SystemUI skips them when the colours match).
                new ThemeOverlayEnforcer(this, mWorker).start();
                // Home screen version: Loxy or the 16 Dec Launcher3 backup (item 272).
                new HomeVersionController(this, mWorker).start();
                // The system switch style (Loxy UI) into properties every process reads (item 273).
                new SwitchStyleMirror(this, mWorker).start();
            } catch (Throwable e) {
                // Never crash-loop a persistent process.
                Log.e(TAG, "Loxy services failed to start", e);
            }
        });
    }

    Handler worker() {
        return mWorker;
    }

    ThemeController theme() {
        return mTheme;
    }

    BootAnimStager bootAnim() {
        return mBootAnim;
    }
}
