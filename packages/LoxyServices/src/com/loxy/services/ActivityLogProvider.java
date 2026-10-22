/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.content.ContentProvider;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.UriMatcher;
import android.database.Cursor;
import android.database.sqlite.SQLiteException;
import android.database.sqlite.SQLiteQueryBuilder;
import android.net.Uri;
import android.text.TextUtils;
import android.util.ArrayMap;
import android.util.Log;

import java.util.Map;

/**
 * Read access to the activity log (Nice Catch) for Settings:
 *   content://com.loxy.services.log/events[/<id>][?limit=N]
 * Columns: _id (long), time (long, ms), type ("notif_posted" | "notif_removed" | "setting"),
 * pkg (text: the app, or "system" / "secure" / "global" for settings), title (text: the
 * notification title or the setting key), detail (text: notification text, "reason:..." /
 * "filter:..." for removals, or the new setting value). Default order: newest first.
 * Guarded by com.loxy.permission.READ_ACTIVITY_LOG (signature) for reads and for delete (clear).
 */
public final class ActivityLogProvider extends ContentProvider {
    private static final String TAG = "LoxyActivityLog";

    static final String AUTHORITY = "com.loxy.services.log";
    static final Uri EVENTS_URI = Uri.parse("content://" + AUTHORITY + "/events");

    private static final int EVENTS = 1;
    private static final int EVENT_ID = 2;
    private static final UriMatcher MATCHER = new UriMatcher(UriMatcher.NO_MATCH);
    private static final Map<String, String> PROJECTION = new ArrayMap<>();

    static {
        MATCHER.addURI(AUTHORITY, "events", EVENTS);
        MATCHER.addURI(AUTHORITY, "events/#", EVENT_ID);
        for (String c : new String[] {ActivityLog.COL_ID, ActivityLog.COL_TIME,
                ActivityLog.COL_TYPE, ActivityLog.COL_PKG, ActivityLog.COL_TITLE,
                ActivityLog.COL_DETAIL}) {
            PROJECTION.put(c, c);
        }
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs,
            String sortOrder) {
        int match = MATCHER.match(uri);
        if (match != EVENTS && match != EVENT_ID) return null;
        SQLiteQueryBuilder qb = new SQLiteQueryBuilder();
        qb.setTables(ActivityLog.TABLE);
        qb.setProjectionMap(PROJECTION);
        qb.setStrict(true);
        qb.setStrictColumns(true);
        qb.setStrictGrammar(true);
        if (match == EVENT_ID) {
            qb.appendWhere(ActivityLog.COL_ID + "=" + ContentUris.parseId(uri));
        }
        String limit = uri.getQueryParameter("limit");
        if (limit != null && !TextUtils.isDigitsOnly(limit)) limit = null;
        String order = TextUtils.isEmpty(sortOrder)
                ? ActivityLog.COL_TIME + " DESC, " + ActivityLog.COL_ID + " DESC" : sortOrder;
        try {
            Cursor c = qb.query(ActivityLog.get(getContext()).readableDatabase(), projection,
                    selection, selectionArgs, null, null, order, limit);
            if (c != null) c.setNotificationUri(getContext().getContentResolver(), EVENTS_URI);
            return c;
        } catch (SQLiteException e) {
            Log.w(TAG, "Query failed", e);
            return null;
        }
    }

    @Override
    public String getType(Uri uri) {
        switch (MATCHER.match(uri)) {
            case EVENTS:
                return "vnd.android.cursor.dir/vnd.com.loxy.event";
            case EVENT_ID:
                return "vnd.android.cursor.item/vnd.com.loxy.event";
            default:
                return null;
        }
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("The activity log is written by LoxyServices");
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        int match = MATCHER.match(uri);
        if (match == EVENT_ID) {
            return ActivityLog.get(getContext()).delete(ActivityLog.COL_ID + "=?",
                    new String[] {Long.toString(ContentUris.parseId(uri))});
        }
        if (match != EVENTS) return 0;
        return ActivityLog.get(getContext()).delete(selection, selectionArgs);
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("The activity log is read only");
    }
}
