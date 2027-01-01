/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.island;

import android.app.Notification;
import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import android.util.ArrayMap;
import android.util.Log;

import com.loxy.common.LoxyKeys;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * The user's rules for notifications, read from Loxy UI (Settings.Secure):
 *  - loxy_island_apps: JSON {"pkg": "show" | "compact" | "hide"}; missing apps are "show";
 *  - loxy_notif_filters (NotiStar): JSON [{"kw": "...", "action": "hide" | "highlight"}].
 * Keywords match the title and text of a notification, case-insensitively in the device
 * language. Values are re-read when the settings change. Main thread only.
 * Compiled into the island (SystemUI) and into LoxyServices, whose listener takes the notifications of a "hide" word away.
 */
public final class IslandRules {
    private static final String TAG = "LoxyIslandRules";

    static final String MODE_SHOW = "show";
    static final String MODE_COMPACT = "compact";
    static final String MODE_HIDE = "hide";

    static final String ACTION_HIDE = "hide";
    static final String ACTION_HIGHLIGHT = "highlight";

    /** One NotiStar keyword filter. */
    public static final class Filter {
        public final String keyword;
        final String action;
        private final String mNeedle;

        Filter(String keyword, String action, Locale locale) {
            this.keyword = keyword;
            this.action = action;
            mNeedle = keyword.toLowerCase(locale);
        }

        public boolean hides() {
            return ACTION_HIDE.equals(action);
        }

        boolean highlights() {
            return ACTION_HIGHLIGHT.equals(action);
        }
    }

    private static IslandRules sInstance;

    private final ContentResolver mResolver;
    private final ArrayMap<String, String> mModes = new ArrayMap<>();
    private List<Filter> mFilters = Collections.emptyList();
    private Locale mLocale = Locale.getDefault();
    private final List<Runnable> mListeners = new ArrayList<>();

    public static IslandRules get(Context context) {
        if (sInstance == null) sInstance = new IslandRules(context.getApplicationContext());
        return sInstance;
    }

    private IslandRules(Context context) {
        mResolver = context.getContentResolver();
        Handler main = new Handler(Looper.getMainLooper());
        ContentObserver modes = new ContentObserver(main) {
            @Override
            public void onChange(boolean selfChange) {
                loadModes();
                changed();
            }
        };
        ContentObserver filters = new ContentObserver(main) {
            @Override
            public void onChange(boolean selfChange) {
                loadFilters();
                changed();
            }
        };
        try {
            mResolver.registerContentObserver(LoxyKeys.uri(LoxyKeys.ISLAND_APPS), false, modes,
                    UserHandle.USER_ALL);
            mResolver.registerContentObserver(LoxyKeys.uri(LoxyKeys.NOTIF_FILTERS), false,
                    filters, UserHandle.USER_ALL);
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to observe the notification rules", e);
        }
        loadModes();
        loadFilters();
    }

    public void addListener(Runnable r) {
        if (!mListeners.contains(r)) mListeners.add(r);
    }

    public void removeListener(Runnable r) {
        mListeners.remove(r);
    }

    private void changed() {
        for (Runnable r : new ArrayList<>(mListeners)) r.run();
    }

    /** "show", "compact" or "hide" for {@code pkg}. */
    String mode(String pkg) {
        if (pkg == null) return MODE_SHOW;
        String m = mModes.get(pkg);
        return m == null ? MODE_SHOW : m;
    }

    /**
     * The filter that applies to {@code sbn}: a matching "hide" filter wins over "highlight";
     * null when none matches.
     */
    public Filter match(StatusBarNotification sbn) {
        if (mFilters.isEmpty() || sbn == null) return null;
        String haystack = searchableText(sbn.getNotification());
        if (haystack.isEmpty()) return null;
        Filter highlight = null;
        for (Filter f : mFilters) {
            if (!haystack.contains(f.mNeedle)) continue;
            if (f.hides()) return f;
            if (highlight == null && f.highlights()) highlight = f;
        }
        return highlight;
    }

    private String searchableText(Notification n) {
        if (n == null || n.extras == null) return "";
        Bundle ex = n.extras;
        StringBuilder sb = new StringBuilder();
        append(sb, ex.getCharSequence(Notification.EXTRA_TITLE));
        append(sb, ex.getCharSequence(Notification.EXTRA_TITLE_BIG));
        append(sb, ex.getCharSequence(Notification.EXTRA_TEXT));
        append(sb, ex.getCharSequence(Notification.EXTRA_BIG_TEXT));
        append(sb, ex.getCharSequence(Notification.EXTRA_SUB_TEXT));
        append(sb, ex.getCharSequence(Notification.EXTRA_SUMMARY_TEXT));
        append(sb, n.tickerText);
        return sb.toString().toLowerCase(mLocale);
    }

    private static void append(StringBuilder sb, CharSequence s) {
        if (TextUtils.isEmpty(s)) return;
        if (sb.length() > 0) sb.append('\n');
        sb.append(s);
    }

    private void loadModes() {
        mModes.clear();
        String json = LoxyKeys.getString(mResolver, LoxyKeys.ISLAND_APPS, "");
        if (json.isEmpty()) return;
        try {
            JSONObject o = new JSONObject(json);
            for (Iterator<String> it = o.keys(); it.hasNext(); ) {
                String pkg = it.next();
                String mode = o.optString(pkg, MODE_SHOW);
                if (MODE_COMPACT.equals(mode) || MODE_HIDE.equals(mode)) mModes.put(pkg, mode);
            }
        } catch (JSONException e) {
            Log.w(TAG, "Invalid " + LoxyKeys.ISLAND_APPS, e);
        }
    }

    private void loadFilters() {
        mLocale = Locale.getDefault();
        String json = LoxyKeys.getString(mResolver, LoxyKeys.NOTIF_FILTERS, "");
        if (json.isEmpty()) {
            mFilters = Collections.emptyList();
            return;
        }
        List<Filter> list = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                String kw = o.optString("kw", "").trim();
                String action = o.optString("action", "");
                if (kw.isEmpty()) continue;
                if (!ACTION_HIDE.equals(action) && !ACTION_HIGHLIGHT.equals(action)) continue;
                list.add(new Filter(kw, action, mLocale));
            }
        } catch (JSONException e) {
            Log.w(TAG, "Invalid " + LoxyKeys.NOTIF_FILTERS, e);
        }
        mFilters = list;
    }
}
