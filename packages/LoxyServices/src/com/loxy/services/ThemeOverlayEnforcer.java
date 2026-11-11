/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.content.ContentResolver;
import android.content.Context;
import android.content.om.IOverlayManager;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.ServiceManager;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Enables the icon shape and font overlays named in THEME_CUSTOMIZATION_OVERLAY_PACKAGES.
 *
 * <p>SystemUI's ThemeOverlayController skips the whole overlay transaction when the colours are
 * already applied, so on begonia (11 Nov) the Loxy squircle and font overlays stayed disabled
 * and the launcher masked every icon with the default circle. The colours stay SystemUI's job;
 * this only switches on the chosen overlay of these two categories, at start and on change.
 */
final class ThemeOverlayEnforcer {
    private static final String KEY = Settings.Secure.THEME_CUSTOMIZATION_OVERLAY_PACKAGES;
    private static final String[] CATEGORIES = {
        "android.theme.customization.adaptive_icon_shape",
        "android.theme.customization.font",
    };

    private final Context mContext;
    private final Handler mWorker;
    private final ContentResolver mResolver;

    ThemeOverlayEnforcer(Context context, Handler worker) {
        mContext = context;
        mWorker = worker;
        mResolver = context.getContentResolver();
    }

    void start() {
        mResolver.registerContentObserver(Settings.Secure.getUriFor(KEY), false,
                new ContentObserver(mWorker) {
                    @Override
                    public void onChange(boolean selfChange) {
                        apply();
                    }
                });
        apply();
    }

    private void apply() {
        String raw = Settings.Secure.getString(mResolver, KEY);
        if (raw == null || raw.isEmpty()) return;
        IOverlayManager om = IOverlayManager.Stub.asInterface(
                ServiceManager.getService(Context.OVERLAY_SERVICE));
        if (om == null) return;
        try {
            JSONObject json = new JSONObject(raw);
            int user = UserHandle.myUserId();
            for (String category : CATEGORIES) {
                String pkg = json.optString(category, "");
                if (pkg.isEmpty()) continue;
                android.content.om.OverlayInfo info = om.getOverlayInfo(pkg, user);
                if (info == null || info.isEnabled()) continue;
                om.setEnabledExclusiveInCategory(pkg, user);
                Log.i(LoxyApp.TAG, "Theme overlay enabled: " + pkg);
            }
        } catch (JSONException | RuntimeException | android.os.RemoteException e) {
            Log.w(LoxyApp.TAG, "Could not enable the theme overlays", e);
        }
    }
}
