/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Person;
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
import java.util.ArrayList;
import java.util.List;

/**
 * One ongoing notification shown as a "live activity" in the capsule: screen recording,
 * a timer / stopwatch (or any other ongoing chronometer), navigation, and calls of apps that do
 * not go through Telecom (Notification.CallStyle). Everything comes from the notification itself.
 * Immutable; a new instance is parsed for every post of the notification.
 */
final class LiveActivity {
    /** SystemUI's screen recorder (RecordingService / ScreenRecordingServiceNotificationInteractor). */
    static final String SYSUI_PACKAGE = "com.android.systemui";
    static final String SCREEN_RECORD_CHANNEL = "screen_record";
    /** At most this many notification actions are offered in the expanded capsule. */
    private static final int MAX_ACTIONS = 3;

    final String key;
    final String pkg;
    /** {@link IslandController#KIND_REC}, KIND_TIMER, KIND_NAV or KIND_CALL. */
    final int kind;
    final long postTime;
    final PendingIntent contentIntent;
    /** Navigation: next manoeuvre text. Call: the caller. Timer: the notification title. */
    final CharSequence text;
    /** The posting app's label. */
    final CharSequence label;
    final Drawable icon;
    /** True for a monochrome notification icon tinted white (drawn without a squircle clip). */
    final boolean iconTinted;
    /** The notification's own actions with a title and an intent (at most {@link #MAX_ACTIONS}). */
    final List<Notification.Action> actions;
    private final String mIconKey;

    // Chronometer: the shown value is (now - base), or (base - now) when counting down.
    private final long mBase;
    private final boolean mWallClock;
    private final boolean mCountDown;
    private final boolean mRunning;
    private final long mFrozenMs;
    private final boolean mHasTime;

    // CallStyle
    final int callType;
    final PendingIntent hangupIntent;
    final PendingIntent answerIntent;
    final PendingIntent declineIntent;

    private LiveActivity(Builder b) {
        StatusBarNotification sbn = b.sbn;
        this.key = sbn.getKey();
        this.pkg = sbn.getPackageName();
        this.kind = b.kind;
        this.postTime = sbn.getPostTime();
        this.contentIntent = sbn.getNotification().contentIntent;
        this.text = b.text;
        this.label = b.label;
        this.icon = b.icon;
        this.iconTinted = b.iconTinted;
        this.actions = b.actions;
        mIconKey = b.iconKey;
        mBase = b.base;
        mWallClock = b.wallClock;
        mCountDown = b.countDown;
        mRunning = b.running;
        mFrozenMs = b.frozenMs;
        mHasTime = b.hasTime;
        this.callType = b.callType;
        this.hangupIntent = b.hangup;
        this.answerIntent = b.answer;
        this.declineIntent = b.decline;
    }

    private static final class Builder {
        StatusBarNotification sbn;
        int kind;
        CharSequence text;
        CharSequence label;
        Drawable icon;
        boolean iconTinted;
        String iconKey;
        List<Notification.Action> actions = new ArrayList<>();
        long base;
        boolean wallClock = true;
        boolean countDown;
        boolean running = true;
        long frozenMs;
        boolean hasTime;
        int callType = Notification.CallStyle.CALL_TYPE_UNKNOWN;
        PendingIntent hangup;
        PendingIntent answer;
        PendingIntent decline;

        Builder(Context ctx, StatusBarNotification sbn, int kind) {
            this.sbn = sbn;
            this.kind = kind;
            this.label = appLabel(ctx, sbn.getPackageName());
            Notification n = sbn.getNotification();
            if (n.actions != null) {
                for (Notification.Action a : n.actions) {
                    if (a == null || a.actionIntent == null || TextUtils.isEmpty(a.title)) continue;
                    // Remote input (inline reply) actions need a text field; skip them.
                    if (a.getRemoteInputs() != null && a.getRemoteInputs().length > 0) continue;
                    actions.add(a);
                    if (actions.size() >= MAX_ACTIONS) break;
                }
            }
        }

        Builder time(long base, boolean wallClock, boolean countDown, boolean running,
                long frozenMs) {
            this.base = base;
            this.wallClock = wallClock;
            this.countDown = countDown;
            this.running = running;
            this.frozenMs = frozenMs;
            this.hasTime = true;
            return this;
        }

        LiveActivity build() {
            return new LiveActivity(this);
        }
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
            return new Builder(ctx, sbn, IslandController.KIND_REC)
                    .time(when, true, false, true, 0).build();
        }
        if (Notification.CATEGORY_CALL.equals(n.category)
                || n.isStyle(Notification.CallStyle.class)) {
            return call(ctx, sbn, ex, when, chrono, previous);
        }
        if (chrono) {
            // Standard chronometer (clock apps using setUsesChronometer, workouts...):
            // the base is the notification's when field (wall clock).
            boolean down = ex.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN, false);
            return timer(ctx, sbn, ex, when, true, down, true, previous);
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
            return timer(ctx, sbn, ex, c.base, c.wallClock, c.countDown, c.started, previous);
        }
        return null;
    }

    private static LiveActivity timer(Context ctx, StatusBarNotification sbn, Bundle ex,
            long base, boolean wallClock, boolean countDown, boolean running,
            LiveActivity previous) {
        long frozen = 0;
        if (!running) {
            // A stopped Chronometer keeps the value it had when the notification was shown.
            long nowAtPost = wallClock ? sbn.getPostTime()
                    : SystemClock.elapsedRealtime()
                            - Math.max(0L, System.currentTimeMillis() - sbn.getPostTime());
            frozen = countDown ? base - nowAtPost : nowAtPost - base;
        }
        Builder b = new Builder(ctx, sbn, IslandController.KIND_TIMER)
                .time(base, wallClock, countDown, running, frozen);
        CharSequence title = ex.getCharSequence(Notification.EXTRA_TITLE);
        b.text = TextUtils.isEmpty(title) ? null : title;
        appIconInto(ctx, sbn, previous, b);
        return b.build();
    }

    private static LiveActivity navigation(Context ctx, StatusBarNotification sbn, Bundle ex,
            LiveActivity previous) {
        Notification n = sbn.getNotification();
        Builder b = new Builder(ctx, sbn, IslandController.KIND_NAV);
        CharSequence text = ex.getCharSequence(Notification.EXTRA_TITLE);
        if (TextUtils.isEmpty(text)) text = ex.getCharSequence(Notification.EXTRA_TEXT);
        if (TextUtils.isEmpty(text)) text = b.label;
        b.text = text;
        // The large icon usually is the next manoeuvre; it changes while driving.
        Icon large = n.getLargeIcon();
        if (large != null) {
            try {
                Drawable d = large.loadDrawable(ctx);
                if (d != null) b.icon = d.mutate();
            } catch (RuntimeException ignored) {
                // fall back to the small icon
            }
        }
        if (b.icon == null) smallIconInto(ctx, sbn, previous, b);
        return b.build();
    }

    private static LiveActivity call(Context ctx, StatusBarNotification sbn, Bundle ex,
            long when, boolean chrono, LiveActivity previous) {
        Notification n = sbn.getNotification();
        Builder b = new Builder(ctx, sbn, IslandController.KIND_CALL);
        CharSequence name = null;
        Person person = ex.getParcelable(Notification.EXTRA_CALL_PERSON, Person.class);
        if (person != null) name = person.getName();
        if (TextUtils.isEmpty(name)) name = ex.getCharSequence(Notification.EXTRA_TITLE);
        if (TextUtils.isEmpty(name)) name = ex.getCharSequence(Notification.EXTRA_TEXT);
        if (TextUtils.isEmpty(name)) name = b.label;
        b.text = name;
        b.callType = ex.getInt(Notification.EXTRA_CALL_TYPE,
                Notification.CallStyle.CALL_TYPE_UNKNOWN);
        b.hangup = ex.getParcelable(Notification.EXTRA_HANG_UP_INTENT, PendingIntent.class);
        b.answer = ex.getParcelable(Notification.EXTRA_ANSWER_INTENT, PendingIntent.class);
        b.decline = ex.getParcelable(Notification.EXTRA_DECLINE_INTENT, PendingIntent.class);
        if (b.callType == Notification.CallStyle.CALL_TYPE_UNKNOWN && b.answer != null) {
            b.callType = Notification.CallStyle.CALL_TYPE_INCOMING;
        }
        // Only a chronometer tells how long the call has been connected.
        if (chrono) b.time(when, true, false, true, 0);

        Icon large = n.getLargeIcon();
        if (large != null) {
            try {
                Drawable d = large.loadDrawable(ctx);
                if (d != null) b.icon = d.mutate();
            } catch (RuntimeException ignored) {
                // fall back to the app icon
            }
        }
        if (b.icon == null) appIconInto(ctx, sbn, previous, b);
        return b.build();
    }

    private static void appIconInto(Context ctx, StatusBarNotification sbn, LiveActivity previous,
            Builder b) {
        String iconKey = "app:" + sbn.getPackageName();
        b.iconKey = iconKey;
        if (previous != null && iconKey.equals(previous.mIconKey)) {
            b.icon = previous.icon;
            b.iconTinted = previous.iconTinted;
            return;
        }
        b.icon = appIcon(ctx, sbn.getPackageName());
        b.iconTinted = false;
        if (b.icon == null) {
            b.icon = smallIcon(ctx, sbn.getNotification());
            b.iconTinted = true;
        }
    }

    private static void smallIconInto(Context ctx, StatusBarNotification sbn,
            LiveActivity previous, Builder b) {
        Icon small = sbn.getNotification().getSmallIcon();
        String iconKey = small == null ? null : "small:" + sbn.getPackageName() + ":" + small;
        b.iconKey = iconKey;
        if (iconKey != null && previous != null && iconKey.equals(previous.mIconKey)) {
            b.icon = previous.icon;
        } else {
            b.icon = smallIcon(ctx, sbn.getNotification());
        }
        b.iconTinted = true;
    }

    boolean hasTime() {
        return mHasTime;
    }

    boolean isRunning() {
        return mRunning;
    }

    boolean isCountDown() {
        return mCountDown;
    }

    /** The value a Chronometer would show right now, in ms. */
    long displayMs() {
        if (!mRunning) return mFrozenMs;
        long now = mWallClock ? System.currentTimeMillis() : SystemClock.elapsedRealtime();
        return mCountDown ? mBase - now : now - mBase;
    }

    /**
     * Base for an {@link android.widget.Chronometer} (elapsedRealtime clock) that shows the same
     * value as this activity right now; for a stopped one the frozen value is kept.
     */
    long chronometerBase() {
        long elapsed = SystemClock.elapsedRealtime();
        long shown = displayMs();
        return mCountDown ? elapsed + shown : elapsed - shown;
    }

    /** Same format as android.widget.Chronometer (M:SS / H:MM:SS, minus sign when negative). */
    String timeText() {
        long seconds = displayMs() / 1000L; // truncates towards zero, like Chronometer
        boolean negative = seconds < 0;
        String s = DateUtils.formatElapsedTime(Math.abs(seconds));
        return negative ? "−" + s : s;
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

    static CharSequence appLabel(Context ctx, String pkg) {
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
