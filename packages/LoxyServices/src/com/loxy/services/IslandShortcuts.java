/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ShortcutInfo;
import android.graphics.drawable.Drawable;
import android.os.Process;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;

import com.loxy.common.LoxyIslandControls;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The user's own island controls (user decision 23 Oct: arranged like the home screen). The
 * Settings.Secure format is {@link LoxyIslandControls}, shared with Settings
 * (LoxyIslandControlsFragment).
 */
final class IslandShortcuts {
    private static final String TAG = "LoxyIslandShortcuts";
    static final String KEY = LoxyIslandControls.KEY;
    static final String HALF = LoxyIslandControls.HALF;
    static final String FULL = LoxyIslandControls.FULL;

    static final String TYPE_TILE = LoxyIslandControls.TYPE_TILE;
    static final String TYPE_APP = LoxyIslandControls.TYPE_APP;
    static final String TYPE_ACTION = LoxyIslandControls.TYPE_ACTION;

    static final class Item {
        final String type;
        final String id;        // tile id or shortcut id
        final String pkg;       // action package
        final ComponentName component; // app

        Item(String type, String id, String pkg, ComponentName component) {
            this.type = type;
            this.id = id;
            this.pkg = pkg;
            this.component = component;
        }
    }

    private IslandShortcuts() {}

    /** The stage's items, or null when the user has not customised the island. */
    static List<Item> load(ContentResolver cr, String stage) {
        String raw = Settings.Secure.getString(cr, KEY);
        if (TextUtils.isEmpty(raw)) return null;
        try {
            JSONArray arr = new JSONObject(raw).optJSONArray(stage);
            if (arr == null) return null;
            List<Item> out = new ArrayList<>();
            int max = HALF.equals(stage) ? LoxyIslandControls.MAX_HALF
                    : LoxyIslandControls.MAX_FULL;
            for (int i = 0; i < arr.length() && out.size() < max; i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String t = o.optString("t");
                if (TYPE_TILE.equals(t) && LoxyIslandControls.isTile(o.optString("id"))) {
                    out.add(new Item(TYPE_TILE, o.optString("id"), null, null));
                } else if (TYPE_APP.equals(t)) {
                    ComponentName cn = ComponentName.unflattenFromString(o.optString("c"));
                    if (cn != null) out.add(new Item(TYPE_APP, null, cn.getPackageName(), cn));
                } else if (TYPE_ACTION.equals(t) && !TextUtils.isEmpty(o.optString("p"))
                        && !TextUtils.isEmpty(o.optString("id"))) {
                    out.add(new Item(TYPE_ACTION, o.optString("id"), o.optString("p"), null));
                }
            }
            return Collections.unmodifiableList(out);
        } catch (JSONException e) {
            Log.w(TAG, "Bad " + KEY, e);
            return null;
        }
    }

    static int tileIcon(String id) {
        switch (id) {
            case "wifi": return R.drawable.ic_island_wifi;
            case "bluetooth": return R.drawable.ic_island_bluetooth;
            case "flashlight": return R.drawable.ic_island_flashlight;
            case "ringer": return R.drawable.ic_island_ringer;
            case "dnd": return R.drawable.ic_island_dnd;
            case "rotation": return R.drawable.ic_island_rotation;
            case "location": return R.drawable.ic_island_location;
            case "dark": return R.drawable.ic_island_dark;
            case "saver": return R.drawable.ic_island_saver;
            case "airplane": return R.drawable.ic_island_airplane;
            default: return R.drawable.ic_island_open;
        }
    }

    static String tileLabel(String id) {
        return LoxyIslandControls.tileLabel(id);
    }

    /** App icon / action icon, or null. */
    static Drawable icon(Context ctx, Item item) {
        try {
            if (TYPE_APP.equals(item.type)) {
                return ctx.getPackageManager().getActivityIcon(item.component);
            }
            if (TYPE_ACTION.equals(item.type)) {
                ShortcutInfo si = shortcut(ctx, item);
                if (si == null) return null;
                LauncherApps la = ctx.getSystemService(LauncherApps.class);
                return la.getShortcutIconDrawable(si,
                        ctx.getResources().getDisplayMetrics().densityDpi);
            }
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            Log.w(TAG, "No icon for " + item.type + " " + item.pkg, e);
        }
        return null;
    }

    static CharSequence label(Context ctx, Item item) {
        try {
            if (TYPE_TILE.equals(item.type)) return tileLabel(item.id);
            if (TYPE_APP.equals(item.type)) {
                PackageManager pm = ctx.getPackageManager();
                return pm.getActivityInfo(item.component, 0).loadLabel(pm);
            }
            ShortcutInfo si = shortcut(ctx, item);
            if (si != null && si.getShortLabel() != null) return si.getShortLabel();
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            // gone
        }
        return "";
    }

    private static ShortcutInfo shortcut(Context ctx, Item item) {
        LauncherApps la = ctx.getSystemService(LauncherApps.class);
        LauncherApps.ShortcutQuery q = new LauncherApps.ShortcutQuery()
                .setPackage(item.pkg)
                .setShortcutIds(Collections.singletonList(item.id))
                .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC
                        | LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST
                        | LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED);
        List<ShortcutInfo> list = la.getShortcuts(q, Process.myUserHandle());
        return list == null || list.isEmpty() ? null : list.get(0);
    }

    /** Opens the app or runs the app's action. */
    static void launch(Context ctx, Item item) {
        try {
            if (TYPE_APP.equals(item.type)) {
                Intent i = new Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER)
                        .setComponent(item.component)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                                | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                ctx.startActivity(i);
            } else if (TYPE_ACTION.equals(item.type)) {
                ctx.getSystemService(LauncherApps.class).startShortcut(item.pkg, item.id, null,
                        null, Process.myUserHandle());
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to start " + item.type + " " + item.pkg, e);
        }
    }
}
