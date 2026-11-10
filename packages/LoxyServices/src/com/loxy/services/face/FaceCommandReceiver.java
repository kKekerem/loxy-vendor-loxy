/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services.face;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Settings > Loxy UI > Güvenlik: "Yüzü sil" removes the stored face (and turns the 2D face unlock
 * off). Only senders holding WRITE_SECURE_SETTINGS (Settings) may send it (manifest).
 */
public class FaceCommandReceiver extends BroadcastReceiver {
    public static final String ACTION_DELETE = "com.loxy.services.face.action.DELETE";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (ACTION_DELETE.equals(intent.getAction())) {
            PendingResult r = goAsync();
            new Thread(() -> {
                try {
                    FaceStore.delete(context);
                } finally {
                    r.finish();
                }
            }, "LoxyFaceDelete").start();
        }
    }
}
