/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.UserHandle;
import android.provider.Settings;

import com.loxy.common.LoxyRoot;

import java.util.Iterator;
import java.util.Map;

/** Takes root back from an app that is removed: Android gives its uid to another app later. */
final class RootGrants extends BroadcastReceiver {
    private static final String[] OLD_KEYS = {"loxy_root_enabled", "loxy_root_autogrant"};

    private final Context mContext;
    private final Handler mWorker;

    RootGrants(Context context, Handler worker) {
        mContext = context;
        mWorker = worker;
    }

    void start() {
        // older versions had a setting with this name, and any app can read a setting
        for (String key : OLD_KEYS) {
            mContext.getContentResolver().delete(Settings.Secure.getUriFor(key), null, null);
        }
        if (!LoxyRoot.available()) return;
        prune();
        IntentFilter f = new IntentFilter(Intent.ACTION_UID_REMOVED);
        mContext.registerReceiverForAllUsers(this, f, null, mWorker);
        IntentFilter p = new IntentFilter(Intent.ACTION_PACKAGE_FULLY_REMOVED);
        p.addDataScheme("package");
        mContext.registerReceiverForAllUsers(this, p, null, mWorker);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        prune();
    }

    private void prune() {
        LoxyRoot root = LoxyRoot.read();
        PackageManager pm = mContext.getPackageManager();
        boolean changed = false;
        for (Iterator<Map.Entry<Integer, String>> i = root.apps.entrySet().iterator(); i.hasNext(); ) {
            Map.Entry<Integer, String> e = i.next();
            int now;
            try {
                now = pm.getPackageUidAsUser(e.getValue(), UserHandle.getUserId(e.getKey()));
            } catch (PackageManager.NameNotFoundException gone) {
                now = -1;
            }
            if (now == e.getKey()) continue;
            i.remove();
            changed = true;
        }
        if (changed) root.write();
    }
}
