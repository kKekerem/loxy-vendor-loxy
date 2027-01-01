/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.island;

import android.app.Notification;
import android.app.NotificationManager;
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
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * One notification shown as a "live activity" in the capsule. Any app can bring one:
 *  - Live Updates: promoted ongoing notifications (FLAG_PROMOTED_ONGOING) and
 *    Notification.ProgressStyle with its segments and points;
 *  - ongoing / foreground service notifications, with or without progress or a chronometer;
 *  - notifications a NotiStar "highlight" filter matched.
 * Special templates: screen recording, timer / stopwatch (any ongoing chronometer, or an
 * Android 17 Notification.MetricStyle time metric), navigation, calls of apps that do not go
 * through Telecom (Notification.CallStyle) and a ringing alarm.
 * Everything else uses the generic template. All values come from the notification itself.
 * Immutable; a new instance is parsed for every post of the notification.
 */
final class LiveActivity {
    /** SystemUI's screen recorder (RecordingService / ScreenRecordingServiceNotificationInteractor). */
    static final String SYSUI_PACKAGE = "com.android.systemui";
    static final String SCREEN_RECORD_CHANNEL = "screen_record";
    /** Loxy's own service app: what it says is no activity of an app. */
    static final String SERVICES_PACKAGE = "com.loxy.services";
    /** Notification.Builder keeps at most 3 action buttons; CallStyle may add its own. */
    private static final int MAX_ACTIONS = 5;
    /** Importance unknown (no ranking available). */
    static final int IMPORTANCE_UNKNOWN = Integer.MIN_VALUE;

    final String key;
    final String pkg;
    /** {@link IslandController#KIND_REC}, KIND_TIMER, KIND_NAV, KIND_CALL, KIND_ALARM, KIND_GENERIC. */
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
    /** The notification's own actions with a title and an intent (no inline reply). */
    final List<Notification.Action> actions;
    private final String mIconKey;

    // Generic template (filled for every kind).
    /** EXTRA_TITLE, or the app label. */
    final CharSequence title;
    /** EXTRA_BIG_TEXT, else EXTRA_TEXT. */
    final CharSequence body;
    final CharSequence subText;
    /** Notification.Builder#setShortCriticalText: what a status chip shows. */
    final CharSequence shortText;
    final boolean hasProgress;
    final int progress;
    final int progressMax;
    final boolean indeterminate;
    /** ProgressStyle segments (lengths in progress units) and their colours (0 = app colour). */
    final int[] segLengths;
    final int[] segColors;
    /** ProgressStyle points (positions in progress units) and their colours (0 = app colour). */
    final int[] pointPositions;
    final int[] pointColors;
    /** App colour for the dark capsule (notification colour or icon colour), 0 = use accent. */
    final int color;
    /** FLAG_PROMOTED_ONGOING: the system made this a Live Update. */
    final boolean promoted;
    /** A NotiStar "highlight" keyword matched. */
    final boolean highlighted;
    /** loxy_island_apps says "compact": never opens beyond the compact capsule. */
    final boolean compactOnly;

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
        this.actions = Collections.unmodifiableList(b.actions);
        mIconKey = b.iconKey;
        this.title = b.title;
        this.body = b.body;
        this.subText = b.subText;
        this.shortText = b.shortText;
        this.hasProgress = b.hasProgress;
        this.progress = b.progress;
        this.progressMax = b.progressMax;
        this.indeterminate = b.indeterminate;
        this.segLengths = b.segLengths;
        this.segColors = b.segColors;
        this.pointPositions = b.pointPositions;
        this.pointColors = b.pointColors;
        this.color = b.color;
        this.promoted = b.promoted;
        this.highlighted = b.highlighted;
        this.compactOnly = b.compactOnly;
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
        final Context ctx;
        final StatusBarNotification sbn;
        int kind;
        CharSequence text;
        CharSequence label;
        Drawable icon;
        boolean iconTinted;
        String iconKey;
        final List<Notification.Action> actions = new ArrayList<>();
        CharSequence title;
        CharSequence body;
        CharSequence subText;
        CharSequence shortText;
        boolean hasProgress;
        int progress;
        int progressMax;
        boolean indeterminate;
        int[] segLengths = new int[0];
        int[] segColors = new int[0];
        int[] pointPositions = new int[0];
        int[] pointColors = new int[0];
        int color;
        boolean promoted;
        boolean highlighted;
        boolean compactOnly;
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

        Builder(Context ctx, StatusBarNotification sbn, int kind, boolean highlighted,
                boolean compactOnly) {
            this.ctx = ctx;
            this.sbn = sbn;
            this.kind = kind;
            this.highlighted = highlighted;
            this.compactOnly = compactOnly;
            this.label = appLabel(ctx, sbn.getPackageName());
            Notification n = sbn.getNotification();
            Bundle ex = n.extras != null ? n.extras : Bundle.EMPTY;
            promoted = (n.flags & Notification.FLAG_PROMOTED_ONGOING) != 0;
            CharSequence t = ex.getCharSequence(Notification.EXTRA_TITLE);
            if (TextUtils.isEmpty(t)) t = ex.getCharSequence(Notification.EXTRA_TITLE_BIG);
            title = TextUtils.isEmpty(t) ? label : t;
            CharSequence big = ex.getCharSequence(Notification.EXTRA_BIG_TEXT);
            body = !TextUtils.isEmpty(big) ? big : ex.getCharSequence(Notification.EXTRA_TEXT);
            subText = ex.getCharSequence(Notification.EXTRA_SUB_TEXT);
            String critical = ex.getString(Notification.EXTRA_SHORT_CRITICAL_TEXT);
            shortText = TextUtils.isEmpty(critical) ? null : critical;
            progress(n, ex);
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

        /** Progress from the standard extras; ProgressStyle adds segments and points. */
        private void progress(Notification n, Bundle ex) {
            int max = ex.getInt(Notification.EXTRA_PROGRESS_MAX, 0);
            int value = ex.getInt(Notification.EXTRA_PROGRESS, 0);
            indeterminate = ex.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false);
            boolean style = false;
            try {
                style = n.isStyle(Notification.ProgressStyle.class);
            } catch (RuntimeException ignored) {
                // not a ProgressStyle
            }
            if (style) {
                List<Notification.ProgressStyle.Segment> segs =
                        Notification.ProgressStyle.getProgressSegmentsFromBundleList(
                                ex.getParcelableArrayList(Notification.EXTRA_PROGRESS_SEGMENTS,
                                        Bundle.class));
                List<Notification.ProgressStyle.Point> pts =
                        Notification.ProgressStyle.getProgressPointsFromBundleList(
                                ex.getParcelableArrayList(Notification.EXTRA_PROGRESS_POINTS,
                                        Bundle.class));
                segLengths = new int[segs.size()];
                segColors = new int[segs.size()];
                int sum = 0;
                for (int i = 0; i < segs.size(); i++) {
                    segLengths[i] = segs.get(i).getLength();
                    segColors[i] = AppColors.forDarkSurface(segs.get(i).getColor());
                    sum += Math.max(0, segLengths[i]);
                }
                pointPositions = new int[pts.size()];
                pointColors = new int[pts.size()];
                for (int i = 0; i < pts.size(); i++) {
                    pointPositions[i] = pts.get(i).getPosition();
                    pointColors[i] = AppColors.forDarkSurface(pts.get(i).getColor());
                }
                if (max <= 0) max = sum > 0 ? sum : 100;
                hasProgress = true;
            } else {
                hasProgress = max > 0 || indeterminate;
            }
            progressMax = Math.max(0, max);
            progress = Math.max(0, Math.min(value, Math.max(0, max)));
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
            Notification n = sbn.getNotification();
            // Only the launcher icon speaks for the app (not a caller photo or a manoeuvre).
            boolean appIcon = !iconTinted && iconKey != null && iconKey.startsWith("app:");
            color = AppColors.resolve(ctx, sbn.getPackageName(), n.color,
                    appIcon ? icon : null);
            return new LiveActivity(this);
        }
    }

    /**
     * Parses {@code sbn}; returns null when it is not a live activity. {@code previous} is the
     * last parsed version of the same notification (its icon is reused when unchanged).
     * {@code importance} is the channel importance from the listener's ranking (or
     * {@link #IMPORTANCE_UNKNOWN}); {@code highlighted} makes any notification an activity.
     */
    static LiveActivity from(Context ctx, StatusBarNotification sbn, LiveActivity previous,
            int importance, boolean highlighted, boolean compactOnly) {
        Notification n = sbn.getNotification();
        if (n == null) return null;
        String pkg = sbn.getPackageName();
        if (SERVICES_PACKAGE.equals(pkg)) return null;
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return null;
        Bundle ex = n.extras != null ? n.extras : Bundle.EMPTY;
        // Cove (item 185): the PC bridge puts its live state into its connection notification.
        if (COVE.equals(ex.getString(COVE_TUR))) {
            return cove(ctx, sbn, ex, previous, highlighted, compactOnly);
        }
        // Media sessions have their own capsule content (artwork + controls).
        if (ex.containsKey(Notification.EXTRA_MEDIA_SESSION)) return null;
        boolean ongoing = (n.flags & Notification.FLAG_ONGOING_EVENT) != 0;
        boolean fgs = (n.flags & Notification.FLAG_FOREGROUND_SERVICE) != 0;
        boolean promoted = (n.flags & Notification.FLAG_PROMOTED_ONGOING) != 0;
        if (!ongoing && !fgs && !promoted && !highlighted) return null;

        // getWhen() maps the legacy "0" to the creation time, like SystemUI's chronometer does.
        long when = n.getWhen();
        boolean chrono = ex.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false) && when > 0;
        if (SYSUI_PACKAGE.equals(pkg) && SCREEN_RECORD_CHANNEL.equals(n.getChannelId())) {
            // Only the running recording carries a chronometer; "processing" and error
            // notifications on the same channel are not live activities.
            if (!chrono) return null;
            return new Builder(ctx, sbn, IslandController.KIND_REC, highlighted, compactOnly)
                    .time(when, true, false, true, 0).build();
        }
        if (Notification.CATEGORY_CALL.equals(n.category)
                || n.isStyle(Notification.CallStyle.class)) {
            return call(ctx, sbn, ex, when, chrono, previous, highlighted, compactOnly);
        }
        if (chrono) {
            // Standard chronometer (clock apps using setUsesChronometer, workouts...):
            // the base is the notification's when field (wall clock).
            boolean down = ex.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN, false);
            return timer(ctx, sbn, ex, when, true, down, true, previous, highlighted,
                    compactOnly);
        }
        if (Notification.CATEGORY_NAVIGATION.equals(n.category)) {
            return navigation(ctx, sbn, ex, previous, highlighted, compactOnly);
        }
        // AOSP DeskClock (timers: category "alarm", stopwatch: no category) does not use the
        // chronometer extras; it puts a Chronometer into a custom content view instead.
        Chrono c = chronometerIn(n.contentView);
        if (c == null) c = chronometerIn(n.bigContentView);
        if (c == null) c = chronometerIn(n.headsUpContentView);
        if (c != null) {
            return timer(ctx, sbn, ex, c.base, c.wallClock, c.countDown, c.started, previous,
                    highlighted, compactOnly);
        }
        // Android 17 Live Updates: Notification.MetricStyle. Google Clock's stopwatch and timer
        // have no title, text or chronometer; the running time is only in the critical metric
        // (LOXY_YAPILACAKLAR_1111.md, item 63: the capsule showed just "Saat").
        Notification.Metric metric = criticalMetric(ctx, n);
        if (metric != null && metric.getValue() instanceof Notification.Metric.TimeDifference) {
            LiveActivity a = metricTimer(ctx, sbn, metric, previous, highlighted, compactOnly);
            if (a != null) return a;
        }
        // A ringing alarm: DeskClock's alarm notification is an ongoing "alarm" with a full
        // screen intent (or insistent sound) and Snooze / Dismiss actions.
        if (Notification.CATEGORY_ALARM.equals(n.category)
                && (n.fullScreenIntent != null || (n.flags & Notification.FLAG_INSISTENT) != 0)) {
            Builder b = new Builder(ctx, sbn, IslandController.KIND_ALARM, highlighted,
                    compactOnly);
            b.text = b.title;
            appIconInto(ctx, sbn, previous, b);
            return b.build();
        }
        return generic(ctx, sbn, previous, importance, highlighted, compactOnly, metric);
    }

    // ------------------------------------------------------------------ Cove (item 185)

    /** Extras of Cove's connection notification (com.cove.bridge, service/LoxyAda.kt). */
    static final String COVE = "cove";
    static final String COVE_TUR = "loxy.ada.tur";
    static final String COVE_BAGLANTI = "loxy.cove.baglanti";
    static final String COVE_YOL = "loxy.cove.yol";
    static final String COVE_PC = "loxy.cove.pc";
    static final String COVE_PC_PILLI = "loxy.cove.pc_pilli";
    static final String COVE_PC_PIL = "loxy.cove.pc_pil";
    static final String COVE_MEDYA_BASLIK = "loxy.cove.medya_baslik";
    static final String COVE_MEDYA_SANATCI = "loxy.cove.medya_sanatci";
    static final String COVE_MEDYA_CALIYOR = "loxy.cove.medya_caliyor";
    static final String COVE_AKTARIM_DOSYA = "loxy.cove.aktarim_dosya";
    static final String COVE_AKTARIM_YON = "loxy.cove.aktarim_yon";
    static final String COVE_AKTARIM_ILERLEME = "loxy.cove.aktarim_ilerleme";

    /**
     * Cove's connection notification as an activity: a file on its way (to or from the PC, with its progress ring)
     * comes first, then the music playing on the PC. A plain "connected" is not an activity (the capsule would never
     * leave); the moment of connecting is a short alert instead ({@link LiveActivities}).
     */
    private static LiveActivity cove(Context ctx, StatusBarNotification sbn, Bundle ex, LiveActivity previous,
            boolean highlighted, boolean compactOnly) {
        String pc = ex.getString(COVE_PC, "PC");
        String dosya = ex.getString(COVE_AKTARIM_DOSYA);
        if (!TextUtils.isEmpty(dosya)) {
            Builder b = new Builder(ctx, sbn, IslandController.KIND_GENERIC, highlighted, compactOnly);
            String yon = ex.getString(COVE_AKTARIM_YON, "");
            boolean gelen = yon.toLowerCase(java.util.Locale.ROOT).contains("in")
                    || yon.toLowerCase(java.util.Locale.ROOT).contains("rec")
                    || yon.toLowerCase(java.util.Locale.ROOT).contains("gel");
            b.title = dosya;
            b.body = gelen ? pc + "'den alınıyor" : pc + "'ye gönderiliyor";
            float f = ex.getFloat(COVE_AKTARIM_ILERLEME, -1f);
            b.hasProgress = true;
            b.progressMax = 100;
            b.indeterminate = f < 0f;
            b.progress = Math.max(0, Math.min(100, Math.round(f * 100f)));
            b.shortText = null;
            b.text = b.title;
            appIconInto(ctx, sbn, previous, b);
            return b.build();
        }
        String baslik = ex.getString(COVE_MEDYA_BASLIK);
        if (!TextUtils.isEmpty(baslik) && ex.getBoolean(COVE_MEDYA_CALIYOR, false)) {
            Builder b = new Builder(ctx, sbn, IslandController.KIND_GENERIC, highlighted, compactOnly);
            String sanatci = ex.getString(COVE_MEDYA_SANATCI, "");
            b.title = baslik;
            b.body = TextUtils.isEmpty(sanatci) ? pc + "'de çalıyor" : sanatci + " · " + pc;
            b.hasProgress = false;
            b.shortText = null;
            b.text = b.title;
            appIconInto(ctx, sbn, previous, b);
            return b.build();
        }
        return null;
    }

    /**
     * Any other app: the generic template. A MetricStyle notification without its own title or
     * text shows its critical metric (label as the title, value as the text).
     */
    private static LiveActivity generic(Context ctx, StatusBarNotification sbn,
            LiveActivity previous, int importance, boolean highlighted, boolean compactOnly,
            Notification.Metric metric) {
        String pkg = sbn.getPackageName();
        if (!highlighted) {
            // Plain ongoing notifications of the platform itself are status, not activities
            // (USB debugging, charging over USB, SystemUI's own services).
            if ("android".equals(pkg) || SYSUI_PACKAGE.equals(pkg)) return null;
            // Minimised channels stay out of sight in the shade, so they do here too.
            if (importance != IMPORTANCE_UNKNOWN
                    && importance < NotificationManager.IMPORTANCE_LOW) {
                return null;
            }
        }
        Builder b = new Builder(ctx, sbn, IslandController.KIND_GENERIC, highlighted, compactOnly);
        if (metric != null) {
            Bundle ex = sbn.getNotification().extras;
            boolean ownTitle = ex != null
                    && !TextUtils.isEmpty(ex.getCharSequence(Notification.EXTRA_TITLE));
            if (!ownTitle && !TextUtils.isEmpty(metric.getLabel())) b.title = metric.getLabel();
            if (TextUtils.isEmpty(b.body)) b.body = metricText(ctx, metric);
        }
        if (TextUtils.isEmpty(b.title) && TextUtils.isEmpty(b.body)) return null;
        b.text = b.title;
        appIconInto(ctx, sbn, previous, b);
        return b.build();
    }

    private static LiveActivity timer(Context ctx, StatusBarNotification sbn, Bundle ex,
            long base, boolean wallClock, boolean countDown, boolean running,
            LiveActivity previous, boolean highlighted, boolean compactOnly) {
        long frozen = 0;
        if (!running) {
            // A stopped Chronometer keeps the value it had when the notification was shown.
            long nowAtPost = wallClock ? sbn.getPostTime()
                    : SystemClock.elapsedRealtime()
                            - Math.max(0L, System.currentTimeMillis() - sbn.getPostTime());
            frozen = countDown ? base - nowAtPost : nowAtPost - base;
        }
        Builder b = new Builder(ctx, sbn, IslandController.KIND_TIMER, highlighted, compactOnly)
                .time(base, wallClock, countDown, running, frozen);
        CharSequence title = ex.getCharSequence(Notification.EXTRA_TITLE);
        b.text = TextUtils.isEmpty(title) ? null : title;
        appIconInto(ctx, sbn, previous, b);
        return b.build();
    }

    /**
     * A MetricStyle time metric: running from zeroElapsedRealtime (elapsedRealtime clock) or
     * zeroTime (wall clock), or paused at pausedDuration. Counts down for a timer.
     */
    private static LiveActivity metricTimer(Context ctx, StatusBarNotification sbn,
            Notification.Metric metric, LiveActivity previous, boolean highlighted,
            boolean compactOnly) {
        Notification.Metric.TimeDifference td =
                (Notification.Metric.TimeDifference) metric.getValue();
        boolean down = td.isTimer();
        Builder b = new Builder(ctx, sbn, IslandController.KIND_TIMER, highlighted, compactOnly);
        Long zeroElapsed = td.getZeroElapsedRealtime();
        Instant zero = td.getZeroTime();
        Duration paused = td.getPausedDuration();
        if (zeroElapsed != null) {
            b.time(zeroElapsed, false, down, true, 0);
        } else if (zero != null) {
            b.time(zero.toEpochMilli(), true, down, true, 0);
        } else if (paused != null) {
            b.time(0, true, down, false, paused.toMillis());
        } else {
            return null;
        }
        CharSequence label = metric.getLabel();
        b.text = TextUtils.isEmpty(label) ? null : label;
        appIconInto(ctx, sbn, previous, b);
        return b.build();
    }

    /** The MetricStyle's critical metric (the one a status chip shows), else its first one. */
    private static Notification.Metric criticalMetric(Context ctx, Notification n) {
        try {
            if (!n.isStyle(Notification.MetricStyle.class)) return null;
            Notification.Style style = Notification.Builder.recoverBuilder(ctx, n).getStyle();
            if (!(style instanceof Notification.MetricStyle)) return null;
            Notification.MetricStyle ms = (Notification.MetricStyle) style;
            Notification.Metric m = ms.getCriticalMetric();
            if (m == null && !ms.getMetrics().isEmpty()) m = ms.getMetrics().get(0);
            return m;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** A metric's value as the system formats it (number, date, text...). */
    private static CharSequence metricText(Context ctx, Notification.Metric metric) {
        try {
            Notification.Metric.MetricValue.ValueString v = metric.getValue().toValueString(ctx);
            String text = v.textVariants().get(0);
            return TextUtils.isEmpty(v.subtext()) ? text : text + " " + v.subtext();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static LiveActivity navigation(Context ctx, StatusBarNotification sbn, Bundle ex,
            LiveActivity previous, boolean highlighted, boolean compactOnly) {
        Notification n = sbn.getNotification();
        Builder b = new Builder(ctx, sbn, IslandController.KIND_NAV, highlighted, compactOnly);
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
            long when, boolean chrono, LiveActivity previous, boolean highlighted,
            boolean compactOnly) {
        Notification n = sbn.getNotification();
        Builder b = new Builder(ctx, sbn, IslandController.KIND_CALL, highlighted, compactOnly);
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

    /**
     * Capsule priority: a higher value is shown first (calls, a ringing alarm, highlighted
     * notifications, recording, timers, navigation, Live Updates / progress, then plain
     * ongoing notifications). Media sits between the last two (IslandController).
     */
    int priority() {
        switch (kind) {
            case IslandController.KIND_CALL:
                return 100;
            case IslandController.KIND_ALARM:
                return 90;
            case IslandController.KIND_REC:
                return 70;
            case IslandController.KIND_TIMER:
                return highlighted ? 80 : 60;
            case IslandController.KIND_NAV:
                return highlighted ? 80 : 50;
            default:
                if (highlighted) return 80;
                return (promoted || hasProgress) ? 40 : 20;
        }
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

    /** Progress 0..1, or -1 when there is no determinate progress. */
    float progressFraction() {
        if (!hasProgress || indeterminate || progressMax <= 0) return -1f;
        return Math.max(0f, Math.min(1f, progress / (float) progressMax));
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
