/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** The process is persistent; this only makes sure state is re-applied after boot. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        LoxyApp app = LoxyApp.get();
        if (app == null || app.worker() == null) return;
        app.worker().post(() -> {
            if (app.theme() != null) app.theme().refresh(true);
        });
    }
}
