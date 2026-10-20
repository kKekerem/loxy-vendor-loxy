/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.widget.RemoteViews;

import java.lang.reflect.Field;
import java.time.Instant;
import java.util.List;

/**
 * One ongoing notification shown as a "live activity" in the capsule: screen recording,
 * a timer / stopwatch (or any other ongoing chronometer, e.g. a call) and navigation.
 * Immutable; a new instance is parsed for every post of the notification.
 */
final class LiveActivity {
    /** SystemUI's screen recorder (RecordingService / ScreenRecordingServiceNotificationInteractor). */
    static final String SYSUI_PACKAGE = "com.android.systemui";
    static final String SCREEN_RECORD_CHANNEL = "screen_record";

    final String key;
    final String pkg;
    /** {@link IslandController#KIND_REC}, {@link IslandController#KIND_TIMER} or KIND_NAV. */
    final int kind;
    final long postTime;
    final PendingIntent contentIntent;
    /** Short text line (navigation only). */
    final CharSequence text;
    final Drawable icon;
    /** True for a monochrome notification icon tinted white (drawn without a squircle clip). */
    final boolean iconTinted;
    private final String mIconKey;

    // Chronometer: the shown value is (now - base), or (base - now) when counting down.
    private final long mBase;
    private final boolean mWallClock;
    private final boolean mCountDown;
    private final boolean mRunning;
    private final long mFrozenMs;

    final PendingIntent hangupIntent;

    private LiveActivity(StatusBarNotification sbn, int kind, long base, boolean wallClock,
            boolean countDown, boolean running, long frozenMs, CharSequence text,
            Drawable icon, boolean iconTinted, String iconKey) {
        this(sbn, kind, base, wallClock, countDown, running, frozenMs, text, icon, iconTinted, iconKey, null);
    }

    private LiveActivity(StatusBarNotification sbn, int kind, long base, boolean wallClock,
            boolean countDown, boolean running, long frozenMs, CharSequence text,
            Drawable icon, boolean iconTinted, String iconKey, PendingIntent hangupIntent) {
        this.key = sbn.getKey();
        this.pkg = sbn.getPackageName();
        this.kind = kind;
        this.postTime = sbn.getPostTime();
        this.contentIntent = sbn.getNotification().contentIntent;
        this.text = text;
        this.icon = icon;
        this.iconTinted = iconTinted;
        mIconKey = iconKey;
        this.hangupIntent = hangupIntent;
        mBase = base;
        mWallClock = wallClock;
        mCountDown = countDown;
        mRunning = running;
        mFrozenMs = frozenMs;
    }

    /**
     * Parses {@code sbn}; returns null when it is not a live activity. {@code previous} is the
     * last parsed version of the same notification (its icon is reused when unchanged).
     */
    static LiveActivity from(Context ctx, StatusBarNotification sbn, LiveActivity previous) {
        Notification n = sbn.getNotification();
        if (n == null) return null;
        String pkg = sbn.getPackageName();
        if (ctx.getPackageName().equals(pkg)) return null;
        if ((n.flags & (Notification.FLAG_ONGOING_EVENT | Notification.FLAG_FOREGROUND_SERVICE))
                == 0) {
            return null;
        }
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return null;
        Bundle ex = n.extras != null ? n.extras : Bundle.EMPTY;
        // Media sessions have their own capsule content (artwork + controls).
        if (ex.containsKey(Notification.EXTRA_MEDIA_SESSION)) return null;

        // getWhen() maps the legacy "0" to the creation time, like SystemUI's chronometer does.
        long when = n.getWhen();
        boolean chrono = ex.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false) && when > 0;
        if (SYSUI_PACKAGE.equals(pkg) && SCREEN_RECORD_CHANNEL.equals(n.getChannelId())) {
            // Only the running recording carries a chronometer; "processing" and error
            // notifications on the same channel are not live activities.
            if (!chrono) return null;
            return new LiveActivity(sbn, IslandController.KIND_REC, when, true, false, true, 0,
                    null, null, false, null);
        }
        if (Notification.CATEGORY_CALL.equals(n.category)
                || "call".equals(n.category)
                || n.isStyle(Notification.CallStyle.class)) {
            return call(ctx, sbn, ex, when, chrono, previous);
        }
        if (chrono) {
            // Standard chronometer (clock apps using setUsesChronometer, calls, workouts...):
            // the base is the notification's when field (wall clock).
            boolean down = ex.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN, false);
            return timer(ctx, sbn, when, true, down, true, previous);
        }
        if (Notification.CATEGORY_NAVIGATION.equals(n.category)) {
            return navigation(ctx, sbn, ex, previous);
        }
        // AOSP DeskClock (timers: category "alarm", stopwatch: no category) does not use the
        // chronometer extras; it puts a Chronometer into a custom content view instead.
        Chrono c = chronometerIn(n.contentView);
        if (c == null) c = chronometerIn(n.bigContentView);
        if (c == null) c = chronometerIn(n.headsUpContentView);
        if (c != null) {
            return timer(ctx, sbn, c.base, c.wallClock, c.countDown, c.started, previous);
        }
        return null;
    }

    private static LiveActivity timer(Context ctx, StatusBarNotification sbn, long base,
            boolean wallClock, boolean countDown, boolean running, LiveActivity previous) {
        long frozen = 0;
        if (!running) {
            // A stopped Chronometer keeps the value it had when the notification was shown.
            long nowAtPost = wallClock ? sbn.getPostTime()
                    : SystemClock.elapsedRealtime()
                            - Math.max(0L, System.currentTimeMillis() - sbn.getPostTime());
            frozen = countDown ? base - nowAtPost : nowAtPost - base;
        }
        String iconKey = "app:" + sbn.getPackageName();
        Drawable icon;
        boolean tinted;
        if (previous != null && iconKey.equals(previous.mIconKey)) {
            icon = previous.icon;
            tinted = previous.iconTinted;
        } else {
            icon = appIcon(ctx, sbn.getPackageName());
            tinted = false;
            if (icon == null) {
                icon = smallIcon(ctx, sbn.getNotification());
                tinted = true;
            }
        }
        return new LiveActivity(sbn, IslandController.KIND_TIMER, base, wallClock, countDown,
                running, frozen, null, icon, tinted, iconKey);
    }

    private static LiveActivity navigation(Context ctx, StatusBarNotification sbn, Bundle ex,
            LiveActivity previous) {
        Notification n = sbn.getNotification();
        CharSequence text = ex.getCharSequence(Notification.EXTRA_TITLE);
        if (TextUtils.isEmpty(text)) text = ex.getCharSequence(Notification.EXTRA_TEXT);
        if (TextUtils.isEmpty(text)) text = appLabel(ctx, sbn.getPackageName());
        Drawable icon = null;
        boolean tinted = false;
        String iconKey = null;
        // The large icon usually is the next manoeuvre; it changes while driving.
        Icon large = n.getLargeIcon();
        if (large != null) {
            try {
                icon = large.loadDrawable(ctx);
            } catch (RuntimeException ignored) {
                icon = null;
            }
            if (icon != null) icon = icon.mutate();
        }
        if (icon == null) {
            Icon small = n.getSmallIcon();
            iconKey = small == null ? null : "small:" + sbn.getPackageName() + ":" + small.toString();
            if (iconKey != null && previous != null && iconKey.equals(previous.mIconKey)) {
                icon = previous.icon;
            } else {
                icon = smallIcon(ctx, n);
            }
            tinted = true;
        }
        return new LiveActivity(sbn, IslandController.KIND_NAV, 0, true, false, false, 0,
                text == null ? null : text.toString(), icon, tinted, iconKey);
    }

    private static LiveActivity call(Context ctx, StatusBarNotification sbn, Bundle ex,
            long when, boolean chrono, LiveActivity previous) {
        Notification n = sbn.getNotification();
        CharSequence name = ex.getCharSequence(Notification.EXTRA_TITLE);
        if (TextUtils.isEmpty(name)) name = ex.getCharSequence(Notification.EXTRA_CALL_PERSON);
        if (TextUtils.isEmpty(name)) name = ex.getCharSequence(Notification.EXTRA_TEXT);
        if (TextUtils.isEmpty(name)) name = appLabel(ctx, sbn.getPackageName());
        if (TextUtils.isEmpty(name)) name = "Arama";

        long base = (chrono && when > 0) ? when : (when > 0 ? when : sbn.getPostTime());

        Drawable icon = null;
        boolean tinted = false;
        String iconKey = null;
        Icon large = n.getLargeIcon();
        if (large != null) {
            try {
                icon = large.loadDrawable(ctx);
            } catch (RuntimeException ignored) {}
            if (icon != null) icon = icon.mutate();
        }
        if (icon == null) {
            Icon small = n.getSmallIcon();
            iconKey = small == null ? null : "small:" + sbn.getPackageName() + ":" + small.toString();
            if (iconKey != null && previous != null && iconKey.equals(previous.mIconKey)) {
                icon = previous.icon;
            } else {
                icon = smallIcon(ctx, n);
            }
            tinted = true;
        }

        PendingIntent hangup = null;
        if (n.actions != null) {
            for (Notification.Action a : n.actions) {
                if (a == null || a.actionIntent == null) continue;
                CharSequence title = a.title;
                String t = title != null ? title.toString().toLowerCase() : "";
                if (t.contains("kapat") || t.contains("end") || t.contains("hang")
                        || t.contains("reddet") || t.contains("decline") || t.contains("bitir")) {
                    hangup = a.actionIntent;
                    break;
                }
            }
        }

        return new LiveActivity(sbn, IslandController.KIND_CALL, base, true, false, true, 0,
                name, icon, tinted, iconKey, hangup);
    }

    boolean isRunning() {
        return mRunning;
    }

    /** The value a Chronometer would show right now, in ms. */
    long displayMs() {
        if (!mRunning) return mFrozenMs;
        long now = mWallClock ? System.currentTimeMillis() : SystemClock.elapsedRealtime();
        return mCountDown ? mBase - now : now - mBase;
    }

    /** Same format as android.widget.Chronometer (M:SS / H:MM:SS, minus sign when negative). */
    String timeText() {
        long seconds = displayMs() / 1000L; // truncates towards zero, like Chronometer
        boolean negative = seconds < 0;
        String s = DateUtils.formatElapsedTime(Math.abs(seconds));
        return negative ? "−" + s : s;
    }

    /** Delay until the shown second changes, or -1 when nothing ticks. */
    long nextTickDelay() {
        if (!mRunning || (kind != IslandController.KIND_TIMER
                && kind != IslandController.KIND_REC
                && kind != IslandController.KIND_CALL)) {
            return -1;
        }
        long now = mWallClock ? System.currentTimeMillis() : SystemClock.elapsedRealtime();
        // Count-up and count-down both change their shown second when (now - base) crosses a
        // whole second.
        long rem = Math.floorMod(now - mBase, 1000L);
        return 1000L - rem + 5L;
    }

    // ------------------------------------------------------------------ helpers

    private static Drawable appIcon(Context ctx, String pkg) {
        try {
            Drawable d = ctx.getPackageManager().getApplicationIcon(pkg);
            return d == null ? null : d.mutate();
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return null;
        }
    }

    private static Drawable smallIcon(Context ctx, Notification n) {
        Icon i = n.getSmallIcon();
        if (i == null) return null;
        try {
            Drawable d = i.loadDrawable(ctx);
            if (d == null) return null;
            d = d.mutate();
            d.setTint(0xFFFFFFFF);
            return d;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static CharSequence appLabel(Context ctx, String pkg) {
        try {
            PackageManager pm = ctx.getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            return pm.getApplicationLabel(ai);
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return null;
        }
    }

    /** Chronometer state recorded in a RemoteViews (setChronometer / setChronometerCountDown). */
    private static final class Chrono {
        long base;
        boolean wallClock;
        boolean hasBase;
        boolean started = true;
        boolean countDown;
    }

    /**
     * Reads the Chronometer calls out of a custom RemoteViews. RemoteViews has no public
     * accessor for its actions; LoxyServices is a platform-signed system app, so the hidden
     * fields are reachable. Any failure just means "no chronometer".
     */
    private static Chrono chronometerIn(RemoteViews rv) {
        if (rv == null) return null;
        try {
            Object list = field(rv, "mActions");
            if (!(list instanceof List)) return null;
            Chrono c = null;
            for (Object action : (List<?>) list) {
                if (action == null) continue;
                Object method = field(action, "mMethodName");
                if (!(method instanceof String)) continue;
                Object value = field(action, "mValue");
                switch ((String) method) {
                    case "setBase":
                        if (value instanceof Long) {
                            if (c == null) c = new Chrono();
                            c.base = (Long) value;
                            c.wallClock = false; // SystemClock.elapsedRealtime() base
                            c.hasBase = true;
                        } else if (value instanceof Instant) {
                            if (c == null) c = new Chrono();
                            c.base = ((Instant) value).toEpochMilli();
                            c.wallClock = true;
                            c.hasBase = true;
                        }
                        break;
                    case "setStarted":
                        if (value instanceof Boolean) {
                            if (c == null) c = new Chrono();
                            c.started = (Boolean) value;
                        }
                        break;
                    case "setCountDown":
                        if (value instanceof Boolean) {
                            if (c == null) c = new Chrono();
                            c.countDown = (Boolean) value;
                        }
                        break;
                    default:
                        break;
                }
            }
            return c != null && c.hasBase ? c : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static Object field(Object o, String name) {
        for (Class<?> k = o.getClass(); k != null && k != Object.class; k = k.getSuperclass()) {
            try {
                Field f = k.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(o);
            } catch (NoSuchFieldException e) {
                // try the superclass
            } catch (IllegalAccessException e) {
                return null;
            }
        }
        return null;
    }
}
