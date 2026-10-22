/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.util.Log;

import com.loxy.shortcuts.contract.ShortcutsContract;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads shortcuts and automations from the Kestirmeler data provider
 * (content://com.loxy.shortcuts.data). Kestirmeler owns the data; LoxyServices only reads it.
 * Every call may run before Kestirmeler is installed or while its provider is unavailable, so
 * failures return null / an empty list. Not on the main thread (binder call into another app).
 */
final class ShortcutSource {
    private static final String TAG = "LoxyShortcutSource";

    private ShortcutSource() {}

    /** The shortcut object, or null when there is none with that id. */
    static JSONObject shortcut(Context context, String id) {
        Uri uri = Uri.withAppendedPath(ShortcutsContract.SHORTCUTS_URI, Uri.encode(id));
        List<JSONObject> list = query(context, uri);
        return list.isEmpty() ? null : list.get(0);
    }

    /** Every automation (enabled or not). */
    static List<JSONObject> automations(Context context) {
        return query(context, ShortcutsContract.AUTOMATIONS_URI);
    }

    private static List<JSONObject> query(Context context, Uri uri) {
        List<JSONObject> out = new ArrayList<>();
        try (Cursor c = context.getContentResolver().query(uri,
                new String[] {ShortcutsContract.COL_JSON}, null, null, null)) {
            if (c == null) return out;
            while (c.moveToNext()) {
                String json = c.getString(0);
                if (json == null) continue;
                try {
                    out.add(new JSONObject(json));
                } catch (JSONException e) {
                    Log.w(TAG, "Invalid row in " + uri, e);
                }
            }
        } catch (RuntimeException e) {
            // Not installed yet, user locked, provider crashed...
            Log.w(TAG, "Unable to read " + uri + ": " + e);
        }
        return out;
    }
}
