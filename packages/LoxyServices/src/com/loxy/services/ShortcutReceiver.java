/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.UserHandle;
import android.util.Log;

import com.loxy.shortcuts.contract.ShortcutsContract;

import org.json.JSONArray;
import org.json.JSONException;

/**
 * Runs a Kestirmeler shortcut on request (the app's play button, a pinned launcher shortcut, the
 * Quick Settings tile). Exported but guarded by the signature permission
 * com.loxy.permission.SHORTCUTS, so only platform-signed apps can ask.
 * Extras: "id" (a saved shortcut) or "steps" (JSON array) + "name" for an unsaved draft.
 */
public class ShortcutReceiver extends BroadcastReceiver {
    private static final String TAG = "LoxyShortcutReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!ShortcutsContract.ACTION_RUN.equals(intent.getAction())) return;
        if (UserHandle.myUserId() != UserHandle.USER_SYSTEM) return;
        String source = intent.getStringExtra(ShortcutsContract.EXTRA_SOURCE);
        if (source == null) source = "app";
        String id = intent.getStringExtra(ShortcutsContract.EXTRA_ID);
        ShortcutRunner runner = ShortcutRunner.get(context);
        if (id != null && !id.isEmpty()) {
            runner.run(id, source);
            return;
        }
        String steps = intent.getStringExtra(ShortcutsContract.EXTRA_STEPS);
        if (steps == null) return;
        try {
            String name = intent.getStringExtra(ShortcutsContract.EXTRA_NAME);
            runner.runSteps(name == null ? "" : name, new JSONArray(steps), source);
        } catch (JSONException e) {
            Log.w(TAG, "Invalid steps", e);
        }
    }
}
