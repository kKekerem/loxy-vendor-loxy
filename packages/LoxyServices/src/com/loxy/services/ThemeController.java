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
 *
 * Solar mode (default): the darkness level follows the real sun (0 at solar
 * noon, 100 after civil twilight). The wallpaper dim follows it continuously,
 * so the screen darkens gradually through the afternoon. The app-wide theme
 * (light -> dark -> extra dark) only switches while the screen is off, so no
 * app ever restarts or flickers in front of the user.
 */
final class ThemeController {
    private static final long TICK_MS = 5 * 60 * 1000L;
    static final int EFFECTIVE_LIGHT = 0;
    static final int EFFECTIVE_DARK = 1;
    static final int EFFECTIVE_EXTRA_DARK = 2;
    static final String WALL_PAIR = "loxy_wall_pair";
    static final String WALL_APPLIED = "loxy_wall_applied";
    /** Wallpaper id of the last Loxy pair image; a different id = picked elsewhere. */
    static final String WALL_ID = "loxy_wall_id";
    static final String DEFAULT_PAIR = "pair02_fluid_void";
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

    /**
     * @param applyNow apply a theme switch immediately (user changed the mode
     *                 or boot). Otherwise solar switches wait for screen-off.
     */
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
                dim = 0.12f;
                break;
            case "extra_dark":
                effective = EFFECTIVE_EXTRA_DARK;
                dim = 0.28f;
                break;
            default: { // solar
                int level = solarLevel();
                Settings.Secure.putInt(mResolver, LoxyKeys.SOLAR_LEVEL, level);
                effective = level >= 85 ? EFFECTIVE_EXTRA_DARK
                        : level >= 58 ? EFFECTIVE_DARK : EFFECTIVE_LIGHT;
                // Continuous darkening of the wallpaper: 0 at noon -> 0.32 at night.
                dim = 0.32f * (level / 100f);
                break;
            }
        }
        setWallpaperDim(dim);
        if (applyNow || "solar".equals(mode) && !mPower.isInteractive()) {
            applyEffective(effective);
        } else if (effective != mAppliedEffective) {
            mPendingEffective = effective; // applied on the next screen-off
        }
    }

    private void applyPendingNow() {
        if (mPendingEffective >= 0 && mPendingEffective != mAppliedEffective) {
            applyEffective(mPendingEffective);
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
            // SystemUI's ThemeOverlayController regenerates the dynamic palette
            // with near-black surfaces when this flag is set.
            Settings.Secure.putInt(mResolver, LoxyKeys.EXTRA_DARK_ACTIVE,
                    effective == EFFECTIVE_EXTRA_DARK ? 1 : 0);
            mAppliedEffective = effective;
            applyWallpaperVariant(effective != EFFECTIVE_LIGHT);
            Log.i(LoxyApp.TAG, "Theme effective=" + effective);
        } catch (Throwable t) {
            Log.w(LoxyApp.TAG, "Unable to apply theme", t);
        }
    }

    /** Swap the Loxy wallpaper pair to its dark / light version (home + lock). */
    private void applyWallpaperVariant(boolean dark) {
        String pair = LoxyKeys.getString(mResolver, WALL_PAIR, "");
        if (pair.isEmpty()) return; // user picked something else
        String variant = pair + (dark ? "_dark" : "_light");
        if (variant.equals(Settings.Secure.getString(mResolver, WALL_APPLIED))) return;
        java.io.File f = new java.io.File(WALL_DIR + variant + ".jpg");
        if (!f.canRead()) return;
        WallpaperManager wm = WallpaperManager.getInstance(mContext);
        int known = Settings.Secure.getInt(mResolver, WALL_ID, -1);
        if (known != -1 && wm.getWallpaperId(WallpaperManager.FLAG_SYSTEM) != known) {
            // Changed through another picker: stop following the theme.
            Settings.Secure.putString(mResolver, WALL_PAIR, "");
            return;
        }
        try (java.io.InputStream in = new java.io.FileInputStream(f)) {
            int id = wm.setStream(in, null, true,
                    WallpaperManager.FLAG_SYSTEM | WallpaperManager.FLAG_LOCK);
            Settings.Secure.putInt(mResolver, WALL_ID, id);
            Settings.Secure.putString(mResolver, WALL_APPLIED, variant);
        } catch (Exception e) {
            Log.w(LoxyApp.TAG, "Unable to apply wallpaper " + variant, e);
        }
    }

    private float mLastDim = -1f;

    private void setWallpaperDim(float dim) {
        if (Math.abs(dim - mLastDim) < 0.01f) return;
        try {
            WallpaperManager wm = WallpaperManager.getInstance(mContext);
            wm.setWallpaperDimAmount(Math.max(0f, Math.min(0.6f, dim)));
            mLastDim = dim;
        } catch (Throwable t) {
            Log.w(LoxyApp.TAG, "Unable to set wallpaper dim", t);
        }
    }
}
