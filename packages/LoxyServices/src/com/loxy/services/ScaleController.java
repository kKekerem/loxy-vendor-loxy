/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.content.Context;
import android.database.ContentObserver;
import android.graphics.Point;
import android.os.Handler;
import android.os.RemoteException;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.Log;
import android.view.Display;
import android.view.IWindowManager;
import android.view.WindowManagerGlobal;

import com.loxy.common.LoxyKeys;

/**
 * Windows-style UI scale + resolution selection.
 * 100% scale = the panel's native density; Loxy ships at 90% (smaller than
 * stock AOSP). Resolution presets render at 1440/1080/720 px width (never
 * upscaling) and the density follows, so the chosen scale stays the same.
 * Uses the same forced size/density mechanism as AOSP's own settings.
 *
 * One setting, one place (15 Dec, item 243-20): the size itself is Android's own "Display size" slider
 * (Settings > Display > Display size and text). This class keeps the percentage that slider picked
 * ({@link LoxyKeys#UI_SCALE}, no longer shown anywhere) so a resolution change keeps the same size, and applies
 * Loxy's first-boot 90 %.
 */
final class ScaleController {
    private static final int MIN = 75;
    private static final int MAX = 125;

    private final Context mContext;
    private final Handler mHandler;
    /** The density this class forced last (-1 none): its own write must not be read back as the user's. */
    private int mWritten = -1;

    ScaleController(Context context, Handler handler) {
        mContext = context;
        mHandler = handler;
    }

    void start() {
        ContentObserver o = new ContentObserver(mHandler) {
            @Override
            public void onChange(boolean selfChange) {
                apply();
            }
        };
        mContext.getContentResolver().registerContentObserver(
                LoxyKeys.uri(LoxyKeys.UI_SCALE), false, o, UserHandle.USER_ALL);
        mContext.getContentResolver().registerContentObserver(
                LoxyKeys.uri(LoxyKeys.RESOLUTION), false, o, UserHandle.USER_ALL);
        // Android's Display size slider: remember the percentage it chose
        mContext.getContentResolver().registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.DISPLAY_DENSITY_FORCED), false,
                new ContentObserver(mHandler) {
                    @Override
                    public void onChange(boolean selfChange) {
                        follow();
                    }
                }, UserHandle.USER_ALL);
        apply();
    }

    /** Stores the percentage of the density the user set in Android's Display size slider. */
    void follow() {
        IWindowManager wm = WindowManagerGlobal.getWindowManagerService();
        if (wm == null) return;
        try {
            final int display = Display.DEFAULT_DISPLAY;
            int base = wm.getBaseDisplayDensity(display);
            if (base <= 0 || base == mWritten) return;
            float full = fullDensity(wm, display);
            if (full <= 0f) return;
            int pct = Math.max(MIN, Math.min(MAX, Math.round(base * 100f / full)));
            if (pct != LoxyKeys.getInt(mContext.getContentResolver(), LoxyKeys.UI_SCALE,
                    LoxyKeys.UI_SCALE_DEFAULT)) {
                // the observer of UI_SCALE re-applies: same density, so nothing moves
                mWritten = base;
                Settings.Secure.putString(mContext.getContentResolver(), LoxyKeys.UI_SCALE,
                        String.valueOf(pct));
            }
            Log.i(LoxyApp.TAG, "Display size " + base + " dpi = " + pct + "%");
        } catch (RemoteException e) {
            Log.w(LoxyApp.TAG, "Unable to read the display size", e);
        }
    }

    /** The density of 100 % at the chosen resolution (the same formula as {@link #apply}). */
    private float fullDensity(IWindowManager wm, int display) throws RemoteException {
        Point initial = new Point();
        wm.getInitialDisplaySize(display, initial);
        int initialDensity = wm.getInitialDisplayDensity(display);
        if (initialDensity <= 0 || initial.x <= 0) return -1f;
        int nativeShort = Math.min(initial.x, initial.y);
        String res = LoxyKeys.getString(mContext.getContentResolver(), LoxyKeys.RESOLUTION, "native");
        int targetShort = nativeShort;
        switch (res) {
            case "qhd": targetShort = Math.min(nativeShort, 1440); break;
            case "fhd": targetShort = Math.min(nativeShort, 1080); break;
            case "hd": targetShort = Math.min(nativeShort, 720); break;
            default: break;
        }
        int effective = initialDensity;
        if (nativeShort >= 1000 && nativeShort <= 1440 && initialDensity < 380) effective = 420;
        return effective * (targetShort / (float) nativeShort);
    }

    void apply() {
        int pct = LoxyKeys.getInt(mContext.getContentResolver(), LoxyKeys.UI_SCALE,
                LoxyKeys.UI_SCALE_DEFAULT);
        pct = Math.max(MIN, Math.min(MAX, pct));
        String res = LoxyKeys.getString(mContext.getContentResolver(), LoxyKeys.RESOLUTION, "native");
        IWindowManager wm = WindowManagerGlobal.getWindowManagerService();
        if (wm == null) return;
        try {
            final int display = Display.DEFAULT_DISPLAY;
            Point initial = new Point();
            wm.getInitialDisplaySize(display, initial);
            int initialDensity = wm.getInitialDisplayDensity(display);
            if (initialDensity <= 0 || initial.x <= 0) return;
            int nativeShort = Math.min(initial.x, initial.y);
            int targetShort = nativeShort;
            switch (res) {
                case "qhd": targetShort = Math.min(nativeShort, 1440); break;
                case "fhd": targetShort = Math.min(nativeShort, 1080); break;
                case "hd": targetShort = Math.min(nativeShort, 720); break;
                default: break;
            }
            float ratio = targetShort / (float) nativeShort;
            Point current = new Point();
            wm.getBaseDisplaySize(display, current);
            if (ratio >= 0.999f) {
                if (current.x != initial.x || current.y != initial.y) {
                    wm.clearForcedDisplaySize(display);
                }
            } else {
                int w = Math.round(initial.x * ratio), h = Math.round(initial.y * ratio);
                if (current.x != w || current.y != h) wm.setForcedDisplaySize(display, w, h);
            }

            int effectiveInitialDensity = initialDensity;
            // If running on a 1080p phone panel whose initial density was set low (e.g. 320),
            // normalize phone base density to 420 dpi so 90% scale is ~378 dpi (457dp width).
            if (nativeShort >= 1000 && nativeShort <= 1440 && initialDensity < 380) {
                effectiveInitialDensity = 420;
            }
            int target = Math.round(effectiveInitialDensity * ratio * pct / 100f);
            // Never let a phone cross sw600dp into tablet/desktop layout
            int minPhoneDensity = (int) Math.ceil(targetShort * 160f / 560f);
            if (target < minPhoneDensity) target = minPhoneDensity;
            target = target - (target % 2);
            int base = wm.getBaseDisplayDensity(display);
            if (pct == 100 && ratio >= 0.999f) {
                if (base != initialDensity) {
                    wm.clearForcedDisplayDensityForUser(display, UserHandle.USER_CURRENT);
                }
            } else if (base != target) {
                mWritten = target;
                wm.setForcedDisplayDensityForUser(display, target, UserHandle.USER_CURRENT);
            }
            Log.i(LoxyApp.TAG, "UI scale " + pct + "%, resolution " + res + " -> " + target
                    + " dpi (native " + initialDensity + ")");
        } catch (RemoteException e) {
            Log.w(LoxyApp.TAG, "Unable to apply UI scale", e);
        }
    }
}
