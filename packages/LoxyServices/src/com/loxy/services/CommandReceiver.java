/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.util.Log;

/**
 * Commands sent by Settings (Loxy UI). Protected by WRITE_SECURE_SETTINGS so
 * only system components can send them.
 */
public class CommandReceiver extends BroadcastReceiver {
    public static final String ACTION_IMPORT_BOOTANIM = "com.loxy.services.action.IMPORT_BOOTANIM";
    public static final String ACTION_RESET_BOOTANIM = "com.loxy.services.action.RESET_BOOTANIM";
    public static final String ACTION_APPLY_THEME = "com.loxy.services.action.APPLY_THEME";

    @Override
    public void onReceive(Context context, Intent intent) {
        LoxyApp app = LoxyApp.get();
        if (app == null || app.worker() == null) return;
        final String action = intent.getAction();
        final Uri data = intent.getData();
        final PendingResult pending = goAsync();
        app.worker().post(() -> {
            try {
                if (ACTION_IMPORT_BOOTANIM.equals(action) && data != null && app.bootAnim() != null) {
                    app.bootAnim().importFrom(data);
                } else if (ACTION_RESET_BOOTANIM.equals(action) && app.bootAnim() != null) {
                    app.bootAnim().resetToBuiltin();
                } else if (ACTION_APPLY_THEME.equals(action) && app.theme() != null) {
                    app.theme().refresh(true);
                }
            } catch (Throwable t) {
                Log.e(LoxyApp.TAG, "Command failed: " + action, t);
            } finally {
                pending.finish();
            }
        });
    }
}
