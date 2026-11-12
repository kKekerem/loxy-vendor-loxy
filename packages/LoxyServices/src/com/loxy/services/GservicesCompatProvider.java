/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.content.ContentProvider;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.Process;
import android.provider.Settings;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Provides the standard 'com.google.android.gsf.gservices' and 'com.google.settings'
 * ContentProvider authorities expected by GmsCore (Google Play services) and
 * Phonesky (Google Play Store) when the prebuilt GSF APK has its internal
 * gsfOwnsProviders flag disabled.
 */
public class GservicesCompatProvider extends ContentProvider {
    private static final String AUTHORITY_GSERVICES = "com.google.android.gsf.gservices";
    private static final String AUTHORITY_SETTINGS = "com.google.settings";
    private static final String PREFS_NAME = "loxy_gservices_store";
    private static final String WRITE_PERMISSION =
            "com.google.android.providers.gsf.permission.WRITE_GSERVICES";

    private final ConcurrentHashMap<String, String> mMain = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> mOverride = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> mPartner = new ConcurrentHashMap<>();
    private SharedPreferences mPrefs;

    @Override
    public boolean onCreate() {
        Context ctx = getContext();
        if (ctx != null) {
            Context deCtx = ctx.createDeviceProtectedStorageContext();
            mPrefs = deCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            for (Map.Entry<String, ?> entry : mPrefs.getAll().entrySet()) {
                String k = entry.getKey();
                String v = String.valueOf(entry.getValue());
                if (k.startsWith("ovr:")) {
                    mOverride.put(k.substring(4), v);
                } else if (k.startsWith("prt:")) {
                    mPartner.put(k.substring(4), v);
                } else {
                    mMain.put(k, v);
                }
            }
        }
        // An earlier build seeded Play Protect "off"; drop that value so Google's default applies.
        if ("false".equals(mMain.get("finsky.play_protect_enabled"))) {
            mMain.remove("finsky.play_protect_enabled");
            if (mPrefs != null) mPrefs.edit().remove("finsky.play_protect_enabled").apply();
        }
        seedDefaults();
        return true;
    }

    private void seedDefaults() {
        if (!mMain.containsKey("android_id")) {
            long id = 3849201948573920184L;
            try {
                Context ctx = getContext();
                if (ctx != null) {
                    String aid = Settings.Secure.getString(ctx.getContentResolver(), Settings.Secure.ANDROID_ID);
                    if (aid != null && !aid.isEmpty()) {
                        id = Math.abs(Long.parseUnsignedLong(aid.substring(0, Math.min(15, aid.length())), 16));
                        if (id == 0) id = 3849201948573920184L;
                    }
                }
            } catch (Throwable ignored) {
            }
            mMain.put("android_id", Long.toString(id));
        }
        mMain.putIfAbsent("checkin_interval", "43200");
        mMain.putIfAbsent("market_force_checkin", "false");
        mMain.putIfAbsent("gms:chimera:enable_module_download", "false");
        // Play Protect stays as Google ships it: never switch a user protection off silently.
        mPartner.putIfAbsent("client_id", "android-google");
        mPartner.putIfAbsent("network_location_opt_in", "1");
        mPartner.putIfAbsent("use_location_for_services", "1");
        mPartner.putIfAbsent("data_store_version", "3");
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs,
            String sortOrder) {
        if (uri == null) return new MatrixCursor(new String[]{"key", "value"});
        String auth = uri.getAuthority();
        String path = uri.getLastPathSegment();
        if (AUTHORITY_SETTINGS.equals(auth) || "partner".equals(path)) {
            MatrixCursor c = new MatrixCursor(new String[]{"_id", "name", "value"});
            int id = 1;
            if (selectionArgs != null && selectionArgs.length > 0) {
                for (String key : selectionArgs) {
                    if (key == null) continue;
                    String val = mPartner.get(key);
                    if (val != null) {
                        c.addRow(new Object[]{id++, key, val});
                    }
                }
            } else {
                for (Map.Entry<String, String> e : mPartner.entrySet()) {
                    c.addRow(new Object[]{id++, e.getKey(), e.getValue()});
                }
            }
            return c;
        }

        MatrixCursor cursor = new MatrixCursor(new String[]{"key", "value"});
        if ("prefix".equals(path)) {
            if (selectionArgs != null) {
                for (Map.Entry<String, String> e : mMain.entrySet()) {
                    String k = e.getKey();
                    for (String prefix : selectionArgs) {
                        if (prefix != null && k.startsWith(prefix)) {
                            String v = mOverride.getOrDefault(k, e.getValue());
                            cursor.addRow(new Object[]{k, v});
                            break;
                        }
                    }
                }
                for (Map.Entry<String, String> e : mOverride.entrySet()) {
                    String k = e.getKey();
                    if (mMain.containsKey(k)) continue;
                    for (String prefix : selectionArgs) {
                        if (prefix != null && k.startsWith(prefix)) {
                            cursor.addRow(new Object[]{k, e.getValue()});
                            break;
                        }
                    }
                }
            }
            return cursor;
        }

        if ("override".equals(path)) {
            for (Map.Entry<String, String> e : mOverride.entrySet()) {
                cursor.addRow(new Object[]{e.getKey(), e.getValue()});
            }
            return cursor;
        }

        if (selectionArgs != null && selectionArgs.length > 0) {
            for (String key : selectionArgs) {
                if (key == null) continue;
                String val = mOverride.get(key);
                if (val == null) val = mMain.get(key);
                if (val != null) {
                    cursor.addRow(new Object[]{key, val});
                }
            }
        } else {
            for (Map.Entry<String, String> e : mMain.entrySet()) {
                String k = e.getKey();
                cursor.addRow(new Object[]{k, mOverride.getOrDefault(k, e.getValue())});
            }
        }
        return cursor;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    /**
     * Like the real GSF provider: anyone may read, but only the system, this process or a
     * holder of GSF's signature permission may write (otherwise any app could change the
     * values Google Play services and the Play Store act on).
     */
    private void enforceWrite() {
        int uid = Binder.getCallingUid();
        if (uid == Process.SYSTEM_UID || uid == Process.myUid()) return;
        Context ctx = getContext();
        if (ctx != null && ctx.checkCallingPermission(WRITE_PERMISSION)
                == PackageManager.PERMISSION_GRANTED) {
            return;
        }
        throw new SecurityException("Writing Gservices requires " + WRITE_PERMISSION);
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        enforceWrite();
        if (values != null && applyValues(uri, values)) {
            notifyChanged();
        }
        return uri;
    }

    @Override
    public int bulkInsert(Uri uri, ContentValues[] values) {
        enforceWrite();
        if (values == null) return 0;
        boolean changed = false;
        for (ContentValues cv : values) {
            if (cv != null && applyValues(uri, cv)) changed = true;
        }
        if (changed) notifyChanged();
        return values.length;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        enforceWrite();
        if (values != null && applyValues(uri, values)) {
            notifyChanged();
        }
        return 1;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        enforceWrite();
        String path = uri != null ? uri.getLastPathSegment() : null;
        if ("override".equals(path) && !mOverride.isEmpty()) {
            mOverride.clear();
            if (mPrefs != null) {
                SharedPreferences.Editor ed = mPrefs.edit();
                for (String k : mPrefs.getAll().keySet()) {
                    if (k.startsWith("ovr:")) ed.remove(k);
                }
                ed.apply();
            }
            notifyChanged();
        }
        return 1;
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        return new Bundle();
    }

    /** Stores {@code values}; returns whether any stored value actually changed. */
    private boolean applyValues(Uri uri, ContentValues values) {
        boolean changed = false;
        String auth = uri != null ? uri.getAuthority() : "";
        String path = uri != null ? uri.getLastPathSegment() : "";
        SharedPreferences.Editor ed = mPrefs != null ? mPrefs.edit() : null;
        if (AUTHORITY_SETTINGS.equals(auth) || "partner".equals(path)) {
            String name = values.getAsString("name");
            String val = values.getAsString("value");
            if (name != null && val != null && !val.equals(mPartner.put(name, val))) {
                changed = true;
                if (ed != null) ed.putString("prt:" + name, val);
            }
        } else if ("override".equals(path)) {
            for (String k : values.keySet()) {
                String v = values.getAsString(k);
                if (v != null) {
                    if (!v.equals(mOverride.put(k, v))) {
                        changed = true;
                        if (ed != null) ed.putString("ovr:" + k, v);
                    }
                } else if (mOverride.remove(k) != null) {
                    changed = true;
                    if (ed != null) ed.remove("ovr:" + k);
                }
            }
        } else {
            if (values.containsKey("name") && values.containsKey("value") && values.size() == 2) {
                String k = values.getAsString("name");
                String v = values.getAsString("value");
                if (k != null && v != null && !v.equals(mMain.put(k, v))) {
                    changed = true;
                    if (ed != null) ed.putString(k, v);
                }
            } else {
                for (String k : values.keySet()) {
                    String v = values.getAsString(k);
                    if (v != null && !v.equals(mMain.put(k, v))) {
                        changed = true;
                        if (ed != null) ed.putString(k, v);
                    }
                }
            }
        }
        if (ed != null && changed) ed.apply();
        return changed;
    }

    /**
     * Loxy (12 Nov): one notification for a burst of changes, at most once a second. The provider
     * used to broadcast GSERVICES_CHANGED on every write, even of an unchanged value; Partner
     * Setup re-wrote its values on every GSERVICES_CHANGED, so the two fed each other: ~20
     * broadcasts a second, 100k queued, Play services and system_server using about four cores
     * and the phone heating up (LOXY_YAPILACAKLAR_1111.md, item 86).
     */
    private final android.os.Handler mNotifyHandler =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable mNotify = this::notifyChangedNow;
    private long mLastNotify;

    private void notifyChanged() {
        mNotifyHandler.removeCallbacks(mNotify);
        long wait = Math.max(0L, mLastNotify + 1000L - android.os.SystemClock.uptimeMillis());
        mNotifyHandler.postDelayed(mNotify, Math.max(wait, 100L));
    }

    private void notifyChangedNow() {
        mLastNotify = android.os.SystemClock.uptimeMillis();
        try {
            Context ctx = getContext();
            if (ctx != null) {
                ContentResolver cr = ctx.getContentResolver();
                cr.notifyChange(Uri.parse("content://" + AUTHORITY_GSERVICES), null);
                ctx.sendBroadcast(new Intent("com.google.gservices.intent.action.GSERVICES_CHANGED"));
            }
        } catch (Throwable ignored) {
        }
    }
}
