/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.app.Notification;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.ContentObserver;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteException;
import android.database.sqlite.SQLiteOpenHelper;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import android.util.ArrayMap;
import android.util.ArraySet;
import android.util.Log;

import com.loxy.common.LoxyKeys;

import java.util.Set;

/**
 * Nice Catch equivalent: a local log of posted / removed notifications and settings changes,
 * kept while loxy_activity_log == 1. Rows live in SQLite in device protected storage, at most
 * {@link #MAX_ROWS} rows and {@link #KEEP_MS} (7 days). Read by Settings through
 * {@link ActivityLogProvider} (content://com.loxy.services.log/events).
 *
 * Notifications are logged by {@link LiveActivityListener}; settings changes come from
 * ContentObservers on Settings.System / Secure / Global (with descendants) and record the key
 * and its new value, coalesced per key so a slider drag gives one row.
 */
final class ActivityLog {
    private static final String TAG = "LoxyActivityLog";

    static final String DB_NAME = "loxy_activity_log.db";
    static final String TABLE = "events";
    static final String COL_ID = "_id";
    static final String COL_TIME = "time";
    static final String COL_TYPE = "type";
    static final String COL_PKG = "pkg";
    static final String COL_TITLE = "title";
    static final String COL_DETAIL = "detail";

    static final String TYPE_POSTED = "notif_posted";
    static final String TYPE_REMOVED = "notif_removed";
    static final String TYPE_SETTING = "setting";

    static final long KEEP_MS = 7L * 24 * 60 * 60 * 1000;
    static final int MAX_ROWS = 5000;
    private static final int PRUNE_EVERY = 50;
    private static final long PRUNE_INTERVAL_MS = 6L * 60 * 60 * 1000;
    /** A setting must stay unchanged this long before its new value is logged. */
    private static final long SETTING_SETTLE_MS = 1200;
    private static final long NOTIFY_DELAY_MS = 400;
    private static final int MAX_TEXT = 160;
    private static final int MAX_VALUE = 256;

    /** Written by Loxy itself all the time; they would flood the log. */
    private static final Set<String> IGNORED_KEYS = new ArraySet<>(new String[] {
        LoxyKeys.ISLAND_VISIBLE,
        LoxyKeys.SOLAR_LEVEL,
        LoxyKeys.EXTRA_DARK_ACTIVE,
        "time_remaining_estimate_millis",
        "time_remaining_estimate_based_on_usage",
        "average_time_to_discharge",
        "battery_estimates_last_update_time",
    });

    private static ActivityLog sInstance;

    private final Context mContext;
    private final ContentResolver mResolver;
    private final Handler mHandler;
    private final Db mDb;
    private volatile boolean mEnabled;
    private boolean mObserving;
    private int mInsertsSincePrune;
    private final SettingsObserver[] mSettings;
    /** Log thread: pending coalesced settings rows, by "table/key". */
    private final ArrayMap<String, Runnable> mPending = new ArrayMap<>();
    /** Listener (main) thread: the title last logged for each live notification key. */
    private final ArrayMap<String, String> mPostedTitles = new ArrayMap<>();

    private final Runnable mNotify = this::notifyChanged;
    private final Runnable mPeriodicPrune = new Runnable() {
        @Override
        public void run() {
            prune();
            mHandler.postDelayed(this, PRUNE_INTERVAL_MS);
        }
    };

    static synchronized ActivityLog get(Context context) {
        if (sInstance == null) sInstance = new ActivityLog(context.getApplicationContext());
        return sInstance;
    }

    private ActivityLog(Context context) {
        // Device protected storage: the log is readable before the first unlock too.
        Context de = context.isDeviceProtectedStorage() ? context
                : context.createDeviceProtectedStorageContext();
        mContext = context;
        mResolver = context.getContentResolver();
        HandlerThread t = new HandlerThread("loxy-activity-log", Process.THREAD_PRIORITY_BACKGROUND);
        t.start();
        mHandler = new Handler(t.getLooper());
        mDb = new Db(de);
        mSettings = new SettingsObserver[] {
            new SettingsObserver("system", Settings.System.CONTENT_URI),
            new SettingsObserver("secure", Settings.Secure.CONTENT_URI),
            new SettingsObserver("global", Settings.Global.CONTENT_URI),
        };
    }

    /** Starts following loxy_activity_log (system user process only). */
    void start() {
        mHandler.post(() -> {
            try {
                mResolver.registerContentObserver(LoxyKeys.uri(LoxyKeys.ACTIVITY_LOG), false,
                        new ContentObserver(mHandler) {
                            @Override
                            public void onChange(boolean selfChange) {
                                refresh();
                            }
                        });
            } catch (RuntimeException e) {
                Log.w(TAG, "Unable to observe " + LoxyKeys.ACTIVITY_LOG, e);
            }
            refresh();
            mHandler.post(mPeriodicPrune);
        });
    }

    boolean enabled() {
        return mEnabled;
    }

    /** Settings' log page observes the provider Uri. */
    private void notifyChanged() {
        try {
            mResolver.notifyChange(ActivityLogProvider.EVENTS_URI, null);
        } catch (RuntimeException ignored) {
            // nobody listening
        }
    }

    /** Readable database for the provider (any thread). */
    SQLiteDatabase readableDatabase() {
        return mDb.getReadableDatabase();
    }

    /** Deletes rows (Settings > "clear the log"); returns the number of rows removed. */
    int delete(String selection, String[] args) {
        int n = mDb.getWritableDatabase().delete(TABLE, selection, args);
        mHandler.removeCallbacks(mNotify);
        mHandler.postDelayed(mNotify, NOTIFY_DELAY_MS);
        return n;
    }

    private void refresh() {
        boolean on = LoxyKeys.getBool(mResolver, LoxyKeys.ACTIVITY_LOG, false);
        mEnabled = on;
        if (on && !mObserving) {
            for (SettingsObserver o : mSettings) {
                try {
                    mResolver.registerContentObserver(o.uri, true, o);
                } catch (RuntimeException e) {
                    Log.w(TAG, "Unable to observe " + o.uri, e);
                }
            }
            mObserving = true;
        } else if (!on && mObserving) {
            for (SettingsObserver o : mSettings) mResolver.unregisterContentObserver(o);
            for (int i = 0; i < mPending.size(); i++) mHandler.removeCallbacks(mPending.valueAt(i));
            mPending.clear();
            mObserving = false;
        }
    }

    // ---------------------------------------------------------- notifications

    /** A notification was posted or updated; logged once per key and again when its title changes. */
    void posted(StatusBarNotification sbn) {
        if (!mEnabled) {
            if (!mPostedTitles.isEmpty()) mPostedTitles.clear();
            return;
        }
        if (sbn == null || mContext.getPackageName().equals(sbn.getPackageName())) return;
        Notification n = sbn.getNotification();
        if (n == null || (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
        String title = clip(title(n), MAX_TEXT);
        String key = sbn.getKey();
        if (mPostedTitles.containsKey(key) && TextUtils.equals(mPostedTitles.get(key), title)) {
            return;
        }
        mPostedTitles.put(key, title);
        insert(TYPE_POSTED, sbn.getPackageName(), title, clip(text(n), MAX_TEXT),
                sbn.getPostTime() > 0 ? sbn.getPostTime() : System.currentTimeMillis());
    }

    /** A notification left the shade; {@code reason} is NotificationListenerService.REASON_*. */
    void removed(StatusBarNotification sbn, int reason) {
        if (sbn == null) return;
        String key = sbn.getKey();
        String logged = mPostedTitles.remove(key);
        if (!mEnabled || mContext.getPackageName().equals(sbn.getPackageName())) return;
        Notification n = sbn.getNotification();
        if (n != null && (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
        String title = logged != null ? logged : clip(title(n), MAX_TEXT);
        insert(TYPE_REMOVED, sbn.getPackageName(), title, "reason:" + reasonName(reason),
                System.currentTimeMillis());
    }

    /** A NotiStar "hide" filter removed the notification. */
    void filtered(StatusBarNotification sbn, String keyword) {
        if (sbn == null) return;
        mPostedTitles.remove(sbn.getKey());
        if (!mEnabled) return;
        insert(TYPE_REMOVED, sbn.getPackageName(), clip(title(sbn.getNotification()), MAX_TEXT),
                "filter:" + clip(keyword, MAX_TEXT), System.currentTimeMillis());
    }

    private static String title(Notification n) {
        if (n == null || n.extras == null) return null;
        Bundle ex = n.extras;
        CharSequence t = ex.getCharSequence(Notification.EXTRA_TITLE);
        if (TextUtils.isEmpty(t)) t = ex.getCharSequence(Notification.EXTRA_TITLE_BIG);
        return t == null ? null : t.toString();
    }

    private static String text(Notification n) {
        if (n == null || n.extras == null) return null;
        CharSequence t = n.extras.getCharSequence(Notification.EXTRA_TEXT);
        return t == null ? null : t.toString();
    }

    private static String reasonName(int reason) {
        switch (reason) {
            case NotificationListenerService.REASON_CLICK:
                return "click";
            case NotificationListenerService.REASON_CANCEL:
            case NotificationListenerService.REASON_CANCEL_ALL:
                return "user";
            case NotificationListenerService.REASON_APP_CANCEL:
            case NotificationListenerService.REASON_APP_CANCEL_ALL:
                return "app";
            case NotificationListenerService.REASON_LISTENER_CANCEL:
            case NotificationListenerService.REASON_LISTENER_CANCEL_ALL:
                return "listener";
            case NotificationListenerService.REASON_SNOOZED:
                return "snoozed";
            case NotificationListenerService.REASON_TIMEOUT:
                return "timeout";
            case NotificationListenerService.REASON_CHANNEL_BANNED:
            case NotificationListenerService.REASON_PACKAGE_BANNED:
                return "blocked";
            case NotificationListenerService.REASON_GROUP_SUMMARY_CANCELED:
                return "group";
            default:
                return "other";
        }
    }

    // --------------------------------------------------------------- settings

    private final class SettingsObserver extends ContentObserver {
        final String table;
        final Uri uri;

        SettingsObserver(String table, Uri uri) {
            super(mHandler);
            this.table = table;
            this.uri = uri;
        }

        @Override
        public void onChange(boolean selfChange) {
            // Only the Uri variant carries the key.
        }

        @Override
        public void onChange(boolean selfChange, Uri changed) {
            if (!mEnabled || changed == null) return;
            String key = changed.getLastPathSegment();
            if (TextUtils.isEmpty(key) || IGNORED_KEYS.contains(key)) return;
            // The table root itself (bulk changes) has no key.
            if (key.equals(table)) return;
            final String id = table + "/" + key;
            Runnable old = mPending.remove(id);
            if (old != null) mHandler.removeCallbacks(old);
            Runnable r = () -> {
                mPending.remove(id);
                recordSetting(table, key);
            };
            mPending.put(id, r);
            mHandler.postDelayed(r, SETTING_SETTLE_MS);
        }
    }

    private void recordSetting(String table, String key) {
        if (!mEnabled) return;
        String value;
        try {
            switch (table) {
                case "system":
                    value = Settings.System.getString(mResolver, key);
                    break;
                case "global":
                    value = Settings.Global.getString(mResolver, key);
                    break;
                default:
                    value = Settings.Secure.getString(mResolver, key);
                    break;
            }
        } catch (RuntimeException e) {
            value = null;
        }
        insertNow(TYPE_SETTING, table, key, clip(value, MAX_VALUE), System.currentTimeMillis());
    }

    // ---------------------------------------------------------------- storage

    private void insert(String type, String pkg, String title, String detail, long time) {
        mHandler.post(() -> insertNow(type, pkg, title, detail, time));
    }

    /** Log thread only. */
    private void insertNow(String type, String pkg, String title, String detail, long time) {
        try {
            SQLiteDatabase db = mDb.getWritableDatabase();
            ContentValues v = new ContentValues();
            v.put(COL_TIME, time);
            v.put(COL_TYPE, type);
            v.put(COL_PKG, pkg);
            v.put(COL_TITLE, title);
            v.put(COL_DETAIL, detail);
            db.insert(TABLE, null, v);
            if (++mInsertsSincePrune >= PRUNE_EVERY) prune();
            mHandler.removeCallbacks(mNotify);
            mHandler.postDelayed(mNotify, NOTIFY_DELAY_MS);
        } catch (SQLiteException | IllegalStateException e) {
            Log.w(TAG, "Unable to log " + type, e);
        }
    }

    /** Drops rows older than 7 days and keeps the newest {@link #MAX_ROWS}. Log thread only. */
    private void prune() {
        mInsertsSincePrune = 0;
        try {
            SQLiteDatabase db = mDb.getWritableDatabase();
            db.delete(TABLE, COL_TIME + " < ?",
                    new String[] {Long.toString(System.currentTimeMillis() - KEEP_MS)});
            db.execSQL("DELETE FROM " + TABLE + " WHERE " + COL_ID + " NOT IN (SELECT " + COL_ID
                    + " FROM " + TABLE + " ORDER BY " + COL_TIME + " DESC, " + COL_ID
                    + " DESC LIMIT " + MAX_ROWS + ")");
        } catch (SQLiteException | IllegalStateException e) {
            Log.w(TAG, "Unable to prune the log", e);
        }
    }

    private static String clip(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }

    private static final class Db extends SQLiteOpenHelper {
        Db(Context context) {
            super(context, DB_NAME, null, 1);
        }

        @Override
        public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE " + TABLE + " ("
                    + COL_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + COL_TIME + " INTEGER NOT NULL, "
                    + COL_TYPE + " TEXT NOT NULL, "
                    + COL_PKG + " TEXT, "
                    + COL_TITLE + " TEXT, "
                    + COL_DETAIL + " TEXT)");
            db.execSQL("CREATE INDEX " + TABLE + "_time ON " + TABLE + " (" + COL_TIME + ")");
        }

        @Override
        public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
            db.execSQL("DROP TABLE IF EXISTS " + TABLE);
            onCreate(db);
        }
    }
}
