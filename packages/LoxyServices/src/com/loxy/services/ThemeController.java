/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.app.UiModeManager;
import android.app.WallpaperManager;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.PowerManager;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.Log;

import com.loxy.common.LoxyKeys;
import com.loxy.common.SolarCalculator;

/**
 * Light / Dark / Extra Dark / Solar adaptive theme engine.
 */
final class ThemeController {
    private static final long TICK_MS = 5 * 60 * 1000L;
    static final int EFFECTIVE_LIGHT = 0;
    static final int EFFECTIVE_DARK = 1;
    static final int EFFECTIVE_EXTRA_DARK = 2;
    static final String WALL_PAIR = "loxy_wall_pair";
    static final String WALL_APPLIED = "loxy_wall_applied";
    static final String WALL_ID = "loxy_wall_id";
    static final String DEFAULT_PAIR = "pair00_pearl_wave";
    private static final String WALL_DIR = "/product/media/wallpaper/loxy/";

    private final Context mContext;
    private final Handler mHandler;
    private final ContentResolver mResolver;
    private final PowerManager mPower;
    private final LocationHelper mLocation;
    private int mAppliedEffective = -1;
    private int mPendingEffective = -1;

    private final Runnable mTick = new Runnable() {
        @Override
        public void run() {
            refresh(false);
            if (mPower.isInteractive()) mHandler.postDelayed(this, TICK_MS);
        }
    };

    ThemeController(Context context, Handler handler) {
        mContext = context;
        mHandler = handler;
        mResolver = context.getContentResolver();
        mPower = context.getSystemService(PowerManager.class);
        mLocation = new LocationHelper(context);
    }

    void start() {
        ContentObserver observer = new ContentObserver(mHandler) {
            @Override
            public void onChange(boolean selfChange) {
                refresh(true);
            }
        };
        mResolver.registerContentObserver(LoxyKeys.uri(LoxyKeys.THEME_MODE), false, observer,
                UserHandle.USER_ALL);
        mResolver.registerContentObserver(LoxyKeys.uri(LoxyKeys.SOLAR_MANUAL_LOCATION), false,
                observer, UserHandle.USER_ALL);
        mResolver.registerContentObserver(LoxyKeys.uri(WALL_PAIR), false, observer,
                UserHandle.USER_ALL);

        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                String a = i.getAction();
                if (Intent.ACTION_SCREEN_OFF.equals(a)) {
                    mHandler.removeCallbacks(mTick);
                    refresh(false);
                    applyPendingNow();
                } else if (Intent.ACTION_SCREEN_ON.equals(a)) {
                    mHandler.removeCallbacks(mTick);
                    mHandler.post(mTick);
                } else {
                    refresh(true);
                }
            }
        }, f, null, mHandler, Context.RECEIVER_NOT_EXPORTED);
        refresh(true);
        mHandler.postDelayed(mTick, TICK_MS);
    }

    void refresh(boolean applyNow) {
        String mode = LoxyKeys.getString(mResolver, LoxyKeys.THEME_MODE, LoxyKeys.THEME_MODE_DEFAULT);
        int effective;
        float dim;
        switch (mode) {
            case "light":
                effective = EFFECTIVE_LIGHT;
                dim = 0f;
                break;
            case "dark":
                effective = EFFECTIVE_DARK;
                dim = 0.08f;
                break;
            case "extra_dark":
                effective = EFFECTIVE_EXTRA_DARK;
                dim = 0.22f;
                break;
            default: { // solar
                int level = solarLevel();
                Settings.Secure.putInt(mResolver, LoxyKeys.SOLAR_LEVEL, level);
                effective = level >= 85 ? EFFECTIVE_EXTRA_DARK
                        : level >= 58 ? EFFECTIVE_DARK : EFFECTIVE_LIGHT;
                dim = 0.26f * (level / 100f);
                break;
            }
        }
        setWallpaperDim(dim);
        if (applyNow || "solar".equals(mode) && !mPower.isInteractive()) {
            applyEffective(effective);
            applyWallpaperVariant(effective != EFFECTIVE_LIGHT);
        } else if (effective != mAppliedEffective) {
            mPendingEffective = effective;
        }
    }

    private void applyPendingNow() {
        if (mPendingEffective >= 0 && mPendingEffective != mAppliedEffective) {
            applyEffective(mPendingEffective);
            applyWallpaperVariant(mPendingEffective != EFFECTIVE_LIGHT);
        }
        mPendingEffective = -1;
    }

    private int solarLevel() {
        double[] latLon = mLocation.approximateLocation();
        long now = System.currentTimeMillis();
        double elev = SolarCalculator.elevation(now, latLon[0], latLon[1]);
        double noon = SolarCalculator.noonElevation(now, latLon[0], latLon[1]);
        return SolarCalculator.darkness(elev, noon);
    }

    private void applyEffective(int effective) {
        if (effective == mAppliedEffective) return;
        try {
            UiModeManager ui = mContext.getSystemService(UiModeManager.class);
            ui.setNightMode(effective == EFFECTIVE_LIGHT
                    ? UiModeManager.MODE_NIGHT_NO : UiModeManager.MODE_NIGHT_YES);
            // User decision 27 Oct: "Ekstra koyu" is black, white and the accent only (the
            // framework colour overlay reads this flag); "Koyu" keeps the Material dark tones.
            Settings.Secure.putInt(mResolver, LoxyKeys.EXTRA_DARK_ACTIVE,
                    effective == EFFECTIVE_EXTRA_DARK ? 1 : 0);
            mAppliedEffective = effective;
            Log.i(LoxyApp.TAG, "Theme effective=" + effective);
        } catch (Throwable t) {
            Log.w(LoxyApp.TAG, "Unable to apply theme", t);
        }
    }

    /**
     * Turns the Loxy wallpaper pairs to their dark / light picture. Each screen has its own: only one that still shows the
     * picture set for it is turned, so a photo or a live wallpaper chosen later stays (item 369). A pair that was not set
     * yet (first start, a shortcut, a theme) goes to both screens.
     */
    private void applyWallpaperVariant(boolean dark) {
        WallpaperManager wm = WallpaperManager.getInstance(mContext);
        String half = dark ? "_dark" : "_light";
        String pair = LoxyKeys.getString(mResolver, WALL_PAIR, DEFAULT_PAIR);
        String applied = Settings.Secure.getString(mResolver, WALL_APPLIED);
        boolean asked = !pair.isEmpty() && (applied == null || !applied.startsWith(pair + "_"));
        boolean lockOwn = !asked && lockIsItsOwn(wm);
        if (asked || (!pair.isEmpty() && !applied.equals(pair + half)
                && wm.getWallpaperId(WallpaperManager.FLAG_SYSTEM) == Settings.Secure.getInt(mResolver, WALL_ID, -1))) {
            int which = WallpaperManager.FLAG_SYSTEM | (lockOwn ? 0 : WallpaperManager.FLAG_LOCK);
            int id = setWallpaper(wm, pair + half, which);
            if (id > 0) {
                Settings.Secure.putInt(mResolver, WALL_ID, id);
                Settings.Secure.putString(mResolver, WALL_APPLIED, pair + half);
                if (!lockOwn) rememberLock(id, pair + half);
            }
        }
        if (!lockOwn) return;
        String lock = Settings.Secure.getString(mResolver, DepthMaskController.LOCK_WALL_NAME);
        String other = dark ? "_light" : "_dark";
        if (lock != null && lock.startsWith("pair") && lock.endsWith(other) && wm.getWallpaperId(WallpaperManager.FLAG_LOCK)
                == Settings.Secure.getInt(mResolver, DepthMaskController.LOCK_WALL_ID, -1)) {
            String turned = lock.substring(0, lock.length() - other.length()) + half;
            int id = setWallpaper(wm, turned, WallpaperManager.FLAG_LOCK);
            if (id > 0) rememberLock(id, turned);
        }
    }

    /** False when the lock screen shows the home screen's picture. */
    private boolean lockIsItsOwn(WallpaperManager wm) {
        if (wm.getWallpaperInfo(WallpaperManager.FLAG_LOCK) != null) return true;
        try (android.os.ParcelFileDescriptor f = wm.getWallpaperFile(WallpaperManager.FLAG_LOCK)) {
            return f != null;
        } catch (java.io.IOException e) {
            return true;
        }
    }

    private void rememberLock(int id, String variant) {
        Settings.Secure.putInt(mResolver, DepthMaskController.LOCK_WALL_ID, id);
        Settings.Secure.putString(mResolver, DepthMaskController.LOCK_WALL_NAME, variant);
    }

    /** The new wallpaper's id, 0 when it could not be set. */
    private int setWallpaper(WallpaperManager wm, String variant, int which) {
        java.io.File f = resolveWallpaperFile(variant);
        if (f == null || !f.canRead()) return 0;
        try (java.io.InputStream in = new java.io.FileInputStream(f)) {
            int id = wm.setStream(in, null, true, which);
            Log.i(LoxyApp.TAG, "Wallpaper " + variant + " on screens " + which + ", id " + id);
            return id;
        } catch (Throwable e) {
            Log.w(LoxyApp.TAG, "Unable to set the wallpaper " + variant, e);
            return 0;
        }
    }

    private static java.io.File resolveWallpaperFile(String name) {
        if (name == null || name.isEmpty()) return null;
        String cleanName = name;
        if (cleanName.startsWith("loxy_wall_")) cleanName = cleanName.substring("loxy_wall_".length());
        if (cleanName.endsWith(".jpg")) cleanName = cleanName.substring(0, cleanName.length() - 4);
        String[] candidates = {
            WALL_DIR + "loxy_wall_" + cleanName,
            WALL_DIR + "loxy_wall_" + cleanName + ".jpg",
            WALL_DIR + cleanName,
            WALL_DIR + cleanName + ".jpg",
            "/product/media/wallpaper/" + cleanName,
            "/product/media/wallpaper/" + cleanName + ".jpg",
            WALL_DIR + name,
            WALL_DIR + name + ".jpg"
        };
        for (String c : candidates) {
            java.io.File f = new java.io.File(c);
            if (f.canRead() && f.isFile()) return f;
        }
        return new java.io.File(WALL_DIR + "loxy_wall_" + cleanName);
    }

    private float mLastDim = -1f;

    private void setWallpaperDim(float dim) {
        if (Math.abs(dim - mLastDim) < 0.01f) return;
        try {
            WallpaperManager wm = WallpaperManager.getInstance(mContext);
            float applied = Math.max(0f, Math.min(0.6f, dim));
            wm.setWallpaperDimAmount(applied);
            // The glass clock redraws parts of the wallpaper (depth): it needs the same dim.
            Settings.Secure.putFloat(mResolver, "loxy_wall_dim", applied);
            mLastDim = dim;
        } catch (Throwable t) {
            Log.w(LoxyApp.TAG, "Unable to set wallpaper dim", t);
        }
    }
}
