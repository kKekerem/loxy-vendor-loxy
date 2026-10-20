/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.app.Notification;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.SystemClock;
import android.os.UserHandle;
import android.provider.Settings;
import android.telecom.Call;
import android.telecom.TelecomManager;
import android.telecom.VideoProfile;
import android.telephony.PhoneNumberUtils;
import android.telephony.TelephonyManager;
import android.text.TextUtils;
import android.util.Log;
import android.view.ContextThemeWrapper;
import android.view.DisplayCutout;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;

import com.loxy.common.LoxyDesign;
import com.loxy.common.LoxyKeys;
import com.loxy.common.LoxyMaterial;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySprings;
import com.loxy.common.LoxySquircle;

import java.util.List;
import java.util.Locale;

/**
 * Loxy live capsule. Shape (Settings > Loxy UI > Live capsule):
 *  auto   - by hardware: a camera cutout that touches the top edge (notch) -> "wings" on both
 *           sides of it; a separate punch hole -> island around it; no cutout -> software pill
 *  island / notch / pill - forced shape at the top, nowbar - bottom centre
 *  off    - hidden
 *
 * Three stages, never skipped:
 *  IDLE - the plain capsule around the camera. With something active it carries a small
 *         leading / trailing indicator (call time, timer, recording dot, artwork...).
 *  HALF - first tap (or a swipe down): about a third wider, a summary of what is active with its
 *         simplest controls; with nothing active, the phone's basic toggles.
 *  FULL - second tap or a swipe down on the half capsule: the full controls of that activity;
 *         with nothing active, the toggles plus brightness and media volume sliders.
 * A tap outside, a swipe up or back collapses one stage at a time. Every size, shape and
 * content change is spring driven (LoxySpringValue) and interruptible.
 *
 * Everything shown is real: calls from Telecom (IslandCallService) or a call notification,
 * media from the active MediaSession, timers / recording / navigation from ongoing
 * notifications (LiveActivityListener), volume / brightness levels from SystemUI's bridge.
 * Controls are Material 3 components (IslandPanel) on the One UI extra dark theme.
 */
final class IslandController implements LiveActivityListener.Callback,
        IslandCallService.Listener, IslandControls.Listener, IslandPanel.Host {
    private static final String TAG = "LoxyIsland";

    // Contract with SystemUI's LoxyIslandBridge (keep in sync).
    static final String ACTION_LEVEL = "com.loxy.services.action.ISLAND_LEVEL";
    static final String EXTRA_KIND = "kind";
    static final String EXTRA_LEVEL = "level";
    static final String EXTRA_STREAM = "stream";
    static final String EXTRA_MUTED = "muted";
    /** Only SystemUI holds it, so nothing else can drive the level bar. */
    private static final String LEVEL_SENDER_PERMISSION = "android.permission.STATUS_BAR_SERVICE";
    /** The level bar gives the capsule back to the previous content after this idle time. */
    private static final long LEVEL_IDLE_MS = 1500;
    private static final long CHARGE_SHOW_MS = 2600;

    /** Capsule contents; a higher value wins. */
    static final int KIND_NONE = 0;
    static final int KIND_CHARGE = 1;
    static final int KIND_MEDIA = 2;
    static final int KIND_NAV = 3;
    static final int KIND_TIMER = 4;
    static final int KIND_REC = 5;
    static final int KIND_LEVEL = 6;
    static final int KIND_CALL = 7;
    /** Panel only: the basic controls shown when nothing is active. */
    static final int KIND_CONTROLS = 8;

    static final int STAGE_IDLE = 0;
    static final int STAGE_HALF = 1;
    static final int STAGE_FULL = 2;

    // Geometry (dp).
    /** Each side of the camera in the plain idle capsule; pill width without a camera. */
    private static final float BARE_SIDE = 36f;
    private static final float BARE_PILL = 96f;
    /** Each side of the camera with an indicator; pill width without a camera. */
    private static final float COMPACT_SIDE = 70f;
    private static final float COMPACT_PILL = 172f;
    private static final float LEVEL_SIDE = 96f;
    private static final float LEVEL_PILL = 220f;
    /** The half stage is this much wider than the compact capsule (+32 %). */
    private static final float HALF_SCALE = 1.32f;
    private static final float HALF_HEIGHT = 48f;
    private static final float FULL_MARGIN = 10f;
    private static final float FULL_MAX_WIDTH = 480f;
    private static final float FULL_MIN_HEIGHT = 96f;
    private static final float FULL_RADIUS = LoxyDesign.RADIUS_XL;
    private static final float EDGE = 6f;
    private static final float GAP_PAD = 6f;
    private static final float SWIPE = 22f;
    private static final float NOWBAR_BOTTOM = 18f;

    /** {stiffness, damping ratio}: content fade / scale in. */
    private static final float[] REVEAL_SPRING = {320f, 0.9f};

    /** What the capsule shows; built by {@link #buildContent(int)} from system state only. */
    static final class Content {
        int kind = KIND_NONE;
        // call
        Call call;
        CharSequence callName;
        CharSequence callDetail;
        Uri callPhoto;
        int callState;
        long callConnectMs;
        boolean callIncoming;
        boolean callMuted;
        boolean callCanMute;
        boolean callSpeaker;
        boolean callCanSpeaker;
        boolean callOnHold;
        boolean callCanHold;
        PendingIntent callHangUp;
        PendingIntent callAnswer;
        PendingIntent callDecline;
        // media
        CharSequence title;
        CharSequence artist;
        CharSequence mediaApp;
        Drawable mediaAppIcon;
        Bitmap art;
        boolean playing;
        boolean canSeek;
        boolean canPrev;
        boolean canNext;
        long duration;
        long position;
        long positionTime;
        float speed = 1f;
        // charging
        int chargePct;
        // level
        boolean brightness;
        float level;
        boolean muted;
        // recording / timer / navigation / call notification
        LiveActivity live;
    }

    private final Context mContext;
    private final Handler mHandler;
    private final ContentResolver mResolver;
    private final WindowManager mWm;
    private final TelecomManager mTelecom;
    private Context mUi;
    private IslandView mView;
    private WindowManager.LayoutParams mLp;
    private MediaController mMedia;
    private String mMediaIconPkg;
    private Drawable mMediaIcon;
    private IslandControls mControls;
    private String mMode = "auto";
    private int mChargePct = -1;
    private boolean mLevelActive;
    private boolean mLevelBrightness;
    private float mLevel;
    private boolean mLevelMuted;
    private int mPublishedVisible = -1;
    private int mPublishedUser = UserHandle.USER_NULL;

    private final Runnable mClearLevel = () -> {
        mLevelActive = false;
        update();
    };
    private final Runnable mClearCharge = () -> {
        mChargePct = -1;
        update();
    };

    private final MediaController.Callback mMediaCallback = new MediaController.Callback() {
        @Override
        public void onPlaybackStateChanged(PlaybackState state) {
            update();
        }

        @Override
        public void onMetadataChanged(MediaMetadata metadata) {
            update();
        }

        @Override
        public void onSessionDestroyed() {
            pickController(null);
        }
    };

    IslandController(Context context, Handler mainHandler) {
        mContext = context;
        mHandler = mainHandler;
        mResolver = context.getContentResolver();
        mWm = context.getSystemService(WindowManager.class);
        mTelecom = context.getSystemService(TelecomManager.class);
    }

    void start() {
        // A previous process may have died with the capsule on screen.
        publishVisible(false);
        mControls = new IslandControls(mContext, mHandler, this);
        try {
            mControls.start();
        } catch (RuntimeException e) {
            Log.w(TAG, "Basic controls unavailable", e);
        }
        mResolver.registerContentObserver(LoxyKeys.uri(LoxyKeys.ISLAND_MODE), false,
                new ContentObserver(mHandler) {
                    @Override
                    public void onChange(boolean selfChange) {
                        rebuild();
                    }
                }, UserHandle.USER_ALL);
        startMediaSessions();
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                Intent b = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                mChargePct = b == null ? 0 : b.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100
                        / Math.max(1, b.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
                mHandler.removeCallbacks(mClearCharge);
                mHandler.postDelayed(mClearCharge, CHARGE_SHOW_MS);
                update();
            }
        }, new IntentFilter(Intent.ACTION_POWER_CONNECTED), null, mHandler,
                Context.RECEIVER_EXPORTED);
        // Volume / brightness levels, sent by SystemUI only while loxy_island_visible == 1.
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                onLevel(i);
            }
        }, new IntentFilter(ACTION_LEVEL), LEVEL_SENDER_PERMISSION, mHandler,
                Context.RECEIVER_EXPORTED);
        // The expanded capsule closes with the screen, Home / Recents and system dialogs.
        IntentFilter close = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        close.addAction(Intent.ACTION_CLOSE_SYSTEM_DIALOGS);
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                IslandView v = mView;
                if (v != null) v.setStage(STAGE_IDLE);
            }
        }, close, null, mHandler, Context.RECEIVER_EXPORTED);
        // Theme (Monet / dark mode / density) changes: re-resolve the island theme.
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                mUi = null;
                IslandView v = mView;
                if (v != null) v.onThemeChanged();
            }
        }, new IntentFilter(Intent.ACTION_CONFIGURATION_CHANGED), null, mHandler,
                Context.RECEIVER_EXPORTED);
        // loxy_island_visible is read by SystemUI for the current user.
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                IslandView v = mView;
                publishVisible(v != null && v.isWindowShown());
            }
        }, new IntentFilter(Intent.ACTION_USER_SWITCHED), null, mHandler,
                Context.RECEIVER_EXPORTED);
        LiveActivityListener.setCallback(this);
        IslandCallService.setListener(this);
        rebuild();
    }

    private void startMediaSessions() {
        MediaSessionManager msm = mContext.getSystemService(MediaSessionManager.class);
        if (msm == null) return;
        ComponentName listener = new ComponentName(mContext, LiveActivityListener.class);
        try {
            msm.addOnActiveSessionsChangedListener(this::pickController, listener, mHandler);
            pickController(msm.getActiveSessions(listener));
            return;
        } catch (SecurityException e) {
            // Listener not enabled for this user yet: MEDIA_CONTENT_CONTROL covers it.
        }
        try {
            msm.addOnActiveSessionsChangedListener(this::pickController, null, mHandler);
            pickController(msm.getActiveSessions(null));
        } catch (SecurityException e) {
            Log.w(TAG, "No access to media sessions", e);
        }
    }

    private Context ui() {
        if (mUi == null) {
            // The capsule is always dark: resolve the theme (and LoxyDesign tokens) in night mode.
            Configuration cfg = new Configuration(mContext.getResources().getConfiguration());
            cfg.uiMode = (cfg.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
                    | Configuration.UI_MODE_NIGHT_YES;
            mUi = new ContextThemeWrapper(mContext.createConfigurationContext(cfg),
                    R.style.Theme_LoxyIsland);
        }
        return mUi;
    }

    @Override
    public void onLiveActivitiesChanged() {
        update();
    }

    @Override
    public void onCallsChanged() {
        update();
    }

    @Override
    public void onControlsChanged() {
        IslandView v = mView;
        if (v != null) v.refreshControls();
    }

    private void pickController(List<MediaController> controllers) {
        if (mMedia != null) mMedia.unregisterCallback(mMediaCallback);
        mMedia = null;
        if (controllers != null) {
            for (MediaController c : controllers) {
                PlaybackState s = c.getPlaybackState();
                if (mMedia == null || (s != null && s.getState() == PlaybackState.STATE_PLAYING)) {
                    mMedia = c;
                }
            }
        }
        if (mMedia != null) mMedia.registerCallback(mMediaCallback, mHandler);
        update();
    }

    private void onLevel(Intent i) {
        String kind = i.getStringExtra(EXTRA_KIND);
        boolean brightness = "brightness".equals(kind);
        if (!brightness && !"volume".equals(kind)) return;
        IslandView v = mView;
        // While the capsule is open its own sliders show the level.
        if (v != null && v.getStage() != STAGE_IDLE) return;
        float level = i.getFloatExtra(EXTRA_LEVEL, 0f);
        if (Float.isNaN(level)) level = 0f;
        mLevel = Math.max(0f, Math.min(1f, level));
        // EXTRA_STREAM is part of the contract; every stream uses the speaker glyph.
        mLevelMuted = !brightness && i.getBooleanExtra(EXTRA_MUTED, false);
        mLevelBrightness = brightness;
        mLevelActive = true;
        mHandler.removeCallbacks(mClearLevel);
        mHandler.postDelayed(mClearLevel, LEVEL_IDLE_MS);
        update();
    }

    private void rebuild() {
        mMode = LoxyKeys.getString(mResolver, LoxyKeys.ISLAND_MODE, "auto");
        IslandView old = mView;
        mView = null;
        if (old != null) {
            old.release();
            try {
                mWm.removeView(old);
            } catch (RuntimeException ignored) {
                // not attached
            }
        }
        if ("off".equals(mMode)) {
            publishVisible(false);
            return;
        }
        IslandView v = new IslandView(mContext);
        // Shape decision up front from the current window metrics; refined by the insets the
        // window receives (rotation, cutout overlays).
        v.setCutout(currentCutout());
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_STATUS_BAR_ADDITIONAL,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
                PixelFormat.TRANSLUCENT);
        lp.gravity = "nowbar".equals(mMode) ? Gravity.BOTTOM : Gravity.TOP;
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        lp.setFitInsetsTypes(0);
        lp.setTitle("LoxyIsland");
        try {
            mWm.addView(v, lp);
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to add the capsule window", e);
            publishVisible(false);
            return;
        }
        mLp = lp;
        mView = v;
        update();
    }

    private DisplayCutout currentCutout() {
        try {
            WindowInsets wi = mWm.getCurrentWindowMetrics().getWindowInsets();
            return wi == null ? null : wi.getDisplayCutout();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** loxy_island_visible: 1 while the capsule window is shown, 0 otherwise. */
    private void publishVisible(boolean visible) {
        int value = visible ? 1 : 0;
        int user;
        try {
            user = ActivityManager.getCurrentUser();
        } catch (RuntimeException e) {
            user = UserHandle.myUserId();
        }
        if (value == mPublishedVisible && user == mPublishedUser) return;
        try {
            if (mPublishedVisible == 1 && mPublishedUser != user
                    && mPublishedUser != UserHandle.USER_NULL) {
                Settings.Secure.putIntForUser(mResolver, LoxyKeys.ISLAND_VISIBLE, 0, mPublishedUser);
            }
            Settings.Secure.putIntForUser(mResolver, LoxyKeys.ISLAND_VISIBLE, value, user);
            mPublishedVisible = value;
            mPublishedUser = user;
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to publish the capsule visibility", e);
        }
    }

    // -------------------------------------------------------------- content

    private void update() {
        IslandView v = mView;
        if (v == null) return;
        v.setContent(buildContent(v.getStage()));
    }

    /** What is active right now, highest priority first. */
    private Content buildContent(int stage) {
        Content c = new Content();
        if (mLevelActive && stage == STAGE_IDLE) {
            c.kind = KIND_LEVEL;
            c.brightness = mLevelBrightness;
            c.level = mLevel;
            c.muted = mLevelMuted;
            return c;
        }
        if (fillCall(c)) return c;
        LiveActivity live = LiveActivityListener.top();
        if (live != null) {
            c.kind = live.kind;
            c.live = live;
            return c;
        }
        if (fillMedia(c)) {
            c.kind = KIND_MEDIA;
            return c;
        }
        if (mChargePct >= 0) {
            c.kind = KIND_CHARGE;
            c.chargePct = mChargePct;
        }
        return c;
    }

    private boolean fillCall(Content c) {
        Call call = IslandCallService.primaryCall();
        if (call != null) {
            Call.Details d = call.getDetails();
            int state = d.getState();
            c.kind = KIND_CALL;
            c.call = call;
            c.callState = state;
            c.callIncoming = state == Call.STATE_RINGING || state == Call.STATE_SIMULATED_RINGING;
            boolean named = hasName(d);
            c.callName = callName(d);
            c.callDetail = named ? formattedNumber(d) : null;
            c.callPhoto = d.getContactPhotoUri();
            c.callConnectMs = (state == Call.STATE_ACTIVE || state == Call.STATE_HOLDING)
                    ? d.getConnectTimeMillis() : 0;
            c.callOnHold = state == Call.STATE_HOLDING;
            c.callCanHold = d.can(Call.Details.CAPABILITY_HOLD)
                    || d.can(Call.Details.CAPABILITY_SUPPORT_HOLD) || c.callOnHold;
            c.callCanMute = d.can(Call.Details.CAPABILITY_MUTE);
            c.callMuted = IslandCallService.isMuted();
            c.callSpeaker = IslandCallService.isSpeakerOn();
            c.callCanSpeaker = IslandCallService.canUseSpeaker();
            return true;
        }
        // Apps that do not use Telecom: their Notification.CallStyle notification.
        LiveActivity live = LiveActivityListener.topCall();
        if (live != null) {
            c.kind = KIND_CALL;
            c.live = live;
            c.callName = live.text;
            c.callDetail = live.label;
            c.callIncoming = live.callType == Notification.CallStyle.CALL_TYPE_INCOMING;
            c.callState = c.callIncoming ? Call.STATE_RINGING : Call.STATE_ACTIVE;
            c.callConnectMs = live.hasTime() ? System.currentTimeMillis() - live.displayMs() : 0;
            c.callHangUp = live.hangupIntent;
            c.callAnswer = live.answerIntent;
            c.callDecline = live.declineIntent;
            return true;
        }
        return false;
    }

    private static boolean hasName(Call.Details d) {
        return !TextUtils.isEmpty(d.getContactDisplayName())
                || (d.getCallerDisplayNamePresentation() == TelecomManager.PRESENTATION_ALLOWED
                        && !TextUtils.isEmpty(d.getCallerDisplayName()));
    }

    private CharSequence callName(Call.Details d) {
        if (d.hasProperty(Call.Details.PROPERTY_CONFERENCE)) {
            return mContext.getString(R.string.island_call_conference);
        }
        String contact = d.getContactDisplayName();
        if (!TextUtils.isEmpty(contact)) return contact;
        if (d.getCallerDisplayNamePresentation() == TelecomManager.PRESENTATION_ALLOWED
                && !TextUtils.isEmpty(d.getCallerDisplayName())) {
            return d.getCallerDisplayName();
        }
        switch (d.getHandlePresentation()) {
            case TelecomManager.PRESENTATION_RESTRICTED:
                return mContext.getString(R.string.island_call_private);
            case TelecomManager.PRESENTATION_PAYPHONE:
                return mContext.getString(R.string.island_call_payphone);
            case TelecomManager.PRESENTATION_UNKNOWN:
                return mContext.getString(R.string.island_call_unknown);
            default:
                break;
        }
        String number = formattedNumber(d);
        return number != null ? number : mContext.getString(R.string.island_call_unknown);
    }

    private String formattedNumber(Call.Details d) {
        Uri h = d.getHandle();
        if (h == null || d.getHandlePresentation() != TelecomManager.PRESENTATION_ALLOWED) {
            return null;
        }
        String n = h.getSchemeSpecificPart();
        if (TextUtils.isEmpty(n)) return null;
        String formatted = PhoneNumberUtils.formatNumber(n, countryIso());
        return TextUtils.isEmpty(formatted) ? n : formatted;
    }

    private String countryIso() {
        String iso = null;
        try {
            TelephonyManager tm = mContext.getSystemService(TelephonyManager.class);
            if (tm != null) {
                iso = tm.getNetworkCountryIso();
                if (TextUtils.isEmpty(iso)) iso = tm.getSimCountryIso();
            }
        } catch (RuntimeException ignored) {
            // fall back to the locale
        }
        if (TextUtils.isEmpty(iso)) iso = Locale.getDefault().getCountry();
        return iso == null ? "" : iso.toUpperCase(Locale.ROOT);
    }

    private boolean fillMedia(Content c) {
        MediaController mc = mMedia;
        if (mc == null) return false;
        MediaMetadata md = mc.getMetadata();
        PlaybackState st = mc.getPlaybackState();
        int state = st == null ? PlaybackState.STATE_NONE : st.getState();
        if (md == null || (state != PlaybackState.STATE_PLAYING
                && state != PlaybackState.STATE_PAUSED
                && state != PlaybackState.STATE_BUFFERING)) {
            return false;
        }
        CharSequence title = md.getText(MediaMetadata.METADATA_KEY_TITLE);
        if (TextUtils.isEmpty(title)) title = md.getText(MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
        if (TextUtils.isEmpty(title)) return false;
        c.title = title;
        CharSequence artist = md.getText(MediaMetadata.METADATA_KEY_ARTIST);
        if (TextUtils.isEmpty(artist)) artist = md.getText(MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
        if (TextUtils.isEmpty(artist)) {
            artist = md.getText(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
        }
        c.artist = artist;
        Bitmap art = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (art == null) art = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (art == null) art = md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        c.art = art;
        c.playing = state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING;
        long actions = st.getActions();
        c.canPrev = (actions & PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0;
        c.canNext = (actions & PlaybackState.ACTION_SKIP_TO_NEXT) != 0;
        c.canSeek = (actions & PlaybackState.ACTION_SEEK_TO) != 0;
        c.duration = Math.max(0L, md.getLong(MediaMetadata.METADATA_KEY_DURATION));
        c.position = Math.max(0L, st.getPosition());
        c.positionTime = st.getLastPositionUpdateTime();
        c.speed = st.getPlaybackSpeed() > 0f ? st.getPlaybackSpeed() : 1f;
        String pkg = mc.getPackageName();
        c.mediaApp = LiveActivity.appLabel(mContext, pkg);
        if (pkg != null && !pkg.equals(mMediaIconPkg)) {
            mMediaIconPkg = pkg;
            try {
                mMediaIcon = mContext.getPackageManager().getApplicationIcon(pkg);
            } catch (Exception e) {
                mMediaIcon = null;
            }
        }
        c.mediaAppIcon = mMediaIcon;
        return true;
    }

    // ------------------------------------------------------------- actions

    @Override
    public void callToggleMute() {
        IslandCallService.setMutedState(!IslandCallService.isMuted());
    }

    @Override
    public void callToggleSpeaker() {
        IslandCallService.setSpeaker(!IslandCallService.isSpeakerOn());
    }

    @Override
    public void callToggleHold() {
        Call call = IslandCallService.primaryCall();
        if (call == null) return;
        if (call.getDetails().getState() == Call.STATE_HOLDING) {
            call.unhold();
        } else {
            call.hold();
        }
    }

    @Override
    public void callKeypad() {
        try {
            if (mTelecom != null) mTelecom.showInCallScreen(true /* showDialpad */);
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to open the in-call screen", e);
        }
        collapseAll();
    }

    private void openCallScreen() {
        try {
            if (IslandCallService.primaryCall() != null && mTelecom != null) {
                mTelecom.showInCallScreen(false);
            } else {
                LiveActivity live = LiveActivityListener.topCall();
                if (live != null) send(live.contentIntent);
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to open the in-call screen", e);
        }
        collapseAll();
    }

    @Override
    public void callEnd() {
        Call call = IslandCallService.primaryCall();
        if (call != null) {
            int state = call.getDetails().getState();
            if (state == Call.STATE_RINGING || state == Call.STATE_SIMULATED_RINGING) {
                call.reject(false, null);
            } else {
                call.disconnect();
            }
            return;
        }
        LiveActivity live = LiveActivityListener.topCall();
        if (live == null) return;
        send(live.hangupIntent != null ? live.hangupIntent : live.declineIntent);
    }

    @Override
    public void callAnswer() {
        Call call = IslandCallService.primaryCall();
        if (call != null) {
            call.answer(VideoProfile.STATE_AUDIO_ONLY);
            return;
        }
        LiveActivity live = LiveActivityListener.topCall();
        if (live != null) send(live.answerIntent);
    }

    @Override
    public void mediaPrevious() {
        MediaController mc = mMedia;
        if (mc != null) mc.getTransportControls().skipToPrevious();
    }

    @Override
    public void mediaPlayPause() {
        MediaController mc = mMedia;
        if (mc == null) return;
        PlaybackState s = mc.getPlaybackState();
        if (s != null && s.getState() == PlaybackState.STATE_PLAYING) {
            mc.getTransportControls().pause();
        } else {
            mc.getTransportControls().play();
        }
    }

    @Override
    public void mediaNext() {
        MediaController mc = mMedia;
        if (mc != null) mc.getTransportControls().skipToNext();
    }

    @Override
    public void mediaSeek(long positionMs) {
        MediaController mc = mMedia;
        if (mc != null) mc.getTransportControls().seekTo(positionMs);
    }

    @Override
    public void openMedia() {
        MediaController mc = mMedia;
        if (mc == null) return;
        PendingIntent pi = mc.getSessionActivity();
        if (pi != null) {
            send(pi);
        } else {
            Intent launch = mContext.getPackageManager().getLaunchIntentForPackage(
                    mc.getPackageName());
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    mContext.startActivityAsUser(launch, UserHandle.CURRENT);
                } catch (RuntimeException e) {
                    Log.w(TAG, "Unable to open " + mc.getPackageName(), e);
                }
            }
        }
        collapseAll();
    }

    @Override
    public void openLive() {
        IslandView v = mView;
        LiveActivity a = v == null ? null : v.mC.live;
        if (a != null) send(a.contentIntent);
        collapseAll();
    }

    @Override
    public void sendLiveAction(PendingIntent intent) {
        send(intent);
    }

    @Override
    public IslandControls controls() {
        return mControls;
    }

    private void collapseAll() {
        IslandView v = mView;
        if (v != null) v.setStage(STAGE_IDLE);
    }

    private void send(PendingIntent pi) {
        if (pi == null) return;
        try {
            ActivityOptions o = ActivityOptions.makeBasic();
            o.setPendingIntentBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS);
            pi.send(mContext, 0, null, null, null, null, o.toBundle());
        } catch (PendingIntent.CanceledException | RuntimeException e) {
            Log.w(TAG, "Unable to send " + pi, e);
        }
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    /** {@code color} with its alpha multiplied by {@code a} (0..255). */
    private static int scaleAlpha(int color, int a) {
        int ca = Color.alpha(color) * Math.max(0, Math.min(255, a)) / 255;
        return (ca << 24) | (color & 0x00FFFFFF);
    }

    /**
     * The capsule window: draws the capsule silhouette (geometry from the display cutout,
     * spring morphing) and hosts the Material panel of the current stage, clipped to it.
     */
    private final class IslandView extends FrameLayout {
        private final float d = getResources().getDisplayMetrics().density;
        private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path mPath = new Path();
        private final Path mClipPath = new Path();
        private final RectF mRect = new RectF();
        private final RectF mTarget = new RectF();
        private final RectF mTmp = new RectF();
        /** Real top camera cutout in window coordinates; empty when there is none. */
        private final RectF mCut = new RectF();
        private boolean mCutTouchesTop;
        private final LoxySpringValue mWidth;
        private final LoxySpringValue mHeight;
        private final LoxySpringValue mCenterX;
        private final LoxySpringValue mReveal;
        private final LoxySpringValue mScrim;
        private final int mTouchSlop;
        private boolean mPlaced;
        Content mC = new Content();
        private int mStage = STAGE_IDLE;
        private IslandPanel mPanel;
        private int mPanelKind = -1;
        private int mPanelStage = -1;
        private LoxyMaterial.Spec mSpec;
        private float mDownX;
        private float mDownY;
        private boolean mDownInside;
        private boolean mGestureDone;

        IslandView(Context c) {
            super(c);
            setWillNotDraw(false);
            setClipChildren(false);
            setFocusableInTouchMode(true);
            float[] spring = LoxySprings.tuned(mResolver, LoxySprings.ISLAND);
            mWidth = new LoxySpringValue(0f, spring, (v, vel, settled) -> onGeometryFrame(settled));
            mHeight = new LoxySpringValue(0f, spring, (v, vel, settled) -> onGeometryFrame(settled));
            mCenterX = new LoxySpringValue(0f, spring, (v, vel, settled) -> onGeometryFrame(settled));
            mReveal = new LoxySpringValue(0f, REVEAL_SPRING, (v, vel, settled) -> updatePanelAlpha());
            mScrim = new LoxySpringValue(0f, LoxySprings.BASELINE, (v, vel, settled) -> {
                invalidate();
                if (settled) requestLayout();
            });
            mStroke.setStyle(Paint.Style.STROKE);
            mTouchSlop = ViewConfiguration.get(c).getScaledTouchSlop();
        }

        int getStage() {
            return mStage;
        }

        // Only the capsule is touchable while idle: the status bar, the shade pull-down and
        // apps receive touches normally. Open stages take the whole window (tap outside closes).
        private final ViewTreeObserver.OnComputeInternalInsetsListener mInsets = info -> {
            info.setTouchableInsets(ViewTreeObserver.InternalInsetsInfo.TOUCHABLE_INSETS_REGION);
            if (mStage > STAGE_IDLE) {
                info.touchableRegion.set(0, 0, getWidth(), getHeight());
            } else if (mRect.width() > 2) {
                info.touchableRegion.set(Math.round(mRect.left), Math.round(mRect.top),
                        Math.round(mRect.right), Math.round(mRect.bottom));
            } else {
                info.touchableRegion.setEmpty();
            }
        };

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            getViewTreeObserver().addOnComputeInternalInsetsListener(mInsets);
        }

        @Override
        protected void onDetachedFromWindow() {
            getViewTreeObserver().removeOnComputeInternalInsetsListener(mInsets);
            release();
            if (mView == this) publishVisible(false);
            super.onDetachedFromWindow();
        }

        void release() {
            mWidth.stop();
            mHeight.stop();
            mCenterX.stop();
            mReveal.stop();
            mScrim.stop();
            if (mPanel != null) mPanel.detach();
        }

        @Override
        protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            if (mView != this) return; // a replaced capsule must not overwrite the flag
            publishVisible(visibility == View.VISIBLE && isAttachedToWindow());
        }

        boolean isWindowShown() {
            return isAttachedToWindow() && getWindowVisibility() == View.VISIBLE;
        }

        // ------------------------------------------------------------ content

        void setContent(Content c) {
            int oldPanel = panelKind(mC, mStage);
            mC = c;
            mSpec = LoxyMaterial.resolve(mResolver, LoxyMaterial.ISLAND, d);
            if (mStage != STAGE_IDLE && panelKind(c, mStage) != oldPanel) {
                // What the user opened has ended (call over, playback stopped...).
                applyStage(STAGE_IDLE);
                return;
            }
            syncPanel();
            retarget();
            invalidate();
        }

        void refreshControls() {
            if (mPanel != null) mPanel.refreshControls();
        }

        void onThemeChanged() {
            mPanelKind = -1;
            syncPanel();
            retarget();
        }

        /** Panel shown for {@code c} at {@code stage}; KIND_NONE: the plain capsule. */
        private int panelKind(Content c, int stage) {
            if (stage == STAGE_IDLE) return c.kind;
            switch (c.kind) {
                case KIND_CALL:
                case KIND_MEDIA:
                case KIND_TIMER:
                case KIND_REC:
                case KIND_NAV:
                    return c.kind;
                default:
                    return KIND_CONTROLS;
            }
        }

        private void syncPanel() {
            int kind = panelKind(mC, mStage);
            if (mPanel != null && kind == mPanelKind && mStage == mPanelStage) {
                mPanel.bind(mC);
                return;
            }
            if (mPanel != null) {
                mPanel.detach();
                removeView(mPanel.root);
                mPanel = null;
            }
            mPanelKind = kind;
            mPanelStage = mStage;
            if (kind == KIND_NONE) return;
            try {
                mPanel = IslandPanel.create(ui(), kind, mStage, IslandController.this);
            } catch (RuntimeException e) {
                Log.e(TAG, "Unable to build the capsule panel", e);
                mPanel = null;
                return;
            }
            addView(mPanel.root, new FrameLayout.LayoutParams(0, 0));
            mPanel.bind(mC);
            mReveal.snapTo(0f);
            mReveal.animateTo(1f);
            updatePanelAlpha();
        }

        // ------------------------------------------------------------- stages

        void setStage(int stage) {
            if (stage == mStage) return;
            applyStage(stage);
        }

        private void applyStage(int stage) {
            mStage = stage;
            if (stage != STAGE_IDLE) {
                // Opening is a user action: the transient level bar gives way.
                mLevelActive = false;
                mHandler.removeCallbacks(mClearLevel);
            }
            mC = buildContent(stage);
            mSpec = LoxyMaterial.resolve(mResolver, LoxyMaterial.ISLAND, d);
            mScrim.animateTo(stage == STAGE_FULL ? 1f : 0f);
            syncPanel();
            retarget();
            updateWindowFocus();
            invalidate();
        }

        private void expandOneStage() {
            if (mStage == STAGE_IDLE) {
                setStage(STAGE_HALF);
            } else if (mStage == STAGE_HALF) {
                setStage(STAGE_FULL);
            }
            performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
        }

        private void collapseOneStage() {
            if (mStage == STAGE_FULL) {
                setStage(STAGE_HALF);
            } else if (mStage == STAGE_HALF) {
                setStage(STAGE_IDLE);
            }
        }

        /** Open stages take focus so Back reaches the capsule; idle never does. */
        private void updateWindowFocus() {
            WindowManager.LayoutParams lp = mLp;
            if (lp == null || !isAttachedToWindow() || mView != this) return;
            int flags = lp.flags;
            if (mStage != STAGE_IDLE) {
                // Focusable for Back, but never an input method target.
                flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
                flags |= WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM;
            } else {
                flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
                flags &= ~WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM;
            }
            if (flags != lp.flags) {
                lp.flags = flags;
                try {
                    mWm.updateViewLayout(this, lp);
                } catch (RuntimeException e) {
                    Log.w(TAG, "Unable to update the capsule window", e);
                }
            }
            if (mStage != STAGE_IDLE) requestFocus();
        }

        // ----------------------------------------------------------- geometry

        void setCutout(DisplayCutout dc) {
            mCut.setEmpty();
            mCutTouchesTop = false;
            Rect top = dc == null ? null : dc.getBoundingRectTop();
            if (top != null && !top.isEmpty()) {
                mCut.set(top);
                // The bounding rect can be a rect approximation that reaches the top edge even
                // for a punch hole; the real cutout path tells a notch from a hole.
                try {
                    Path real = dc.getCutoutPath();
                    if (real != null) {
                        mTmp.set(top);
                        mTmp.inset(-2f, -2f);
                        mClipPath.reset();
                        mClipPath.addRect(mTmp, Path.Direction.CW);
                        if (mClipPath.op(real, Path.Op.INTERSECT)) {
                            mClipPath.computeBounds(mTmp, true);
                            if (!mTmp.isEmpty()) mCut.set(mTmp);
                        }
                    }
                } catch (RuntimeException ignored) {
                    // keep the bounding rect
                }
                mCutTouchesTop = mCut.top <= d;
            }
            retarget();
        }

        @Override
        public WindowInsets onApplyWindowInsets(WindowInsets insets) {
            setCutout(insets.getDisplayCutout());
            return insets;
        }

        /** auto resolves to notch (cutout on the top edge), island (separate hole) or pill. */
        private String shape() {
            switch (mMode) {
                case "nowbar":
                case "island":
                case "notch":
                case "pill":
                    return mMode;
                default:
                    if (mCut.isEmpty()) return "pill";
                    return mCutTouchesTop ? "notch" : "island";
            }
        }

        /** Width kept free over the camera, or 0 when the capsule does not hold the camera. */
        private float gapWidth() {
            if (mCut.isEmpty()) return 0f;
            String s = shape();
            if (!"island".equals(s) && !"notch".equals(s)) return 0f;
            return mCut.width() + 2 * GAP_PAD * d;
        }

        private float screenW() {
            int w = getWidth();
            return w > 0 ? w : getResources().getDisplayMetrics().widthPixels;
        }

        private int screenH() {
            try {
                return mWm.getCurrentWindowMetrics().getBounds().height();
            } catch (RuntimeException e) {
                return getResources().getDisplayMetrics().heightPixels;
            }
        }

        private float idleHeight() {
            String s = shape();
            if (!mCut.isEmpty() && "notch".equals(s)) return Math.max(mCut.bottom, 28 * d);
            if (!mCut.isEmpty() && "island".equals(s)) {
                return Math.max(30 * d, mCut.height() + 10 * d);
            }
            return 30 * d;
        }

        private float compactWidth(float gap) {
            return gap > 0 ? gap + 2 * COMPACT_SIDE * d : COMPACT_PILL * d;
        }

        /** Top of a capsule of height {@code h}: notch flush at y=0, island centred on the hole. */
        private float topFor(float h) {
            String s = shape();
            if ("nowbar".equals(s)) {
                int vh = getHeight();
                return (vh > 0 ? vh : h + NOWBAR_BOTTOM * d) - NOWBAR_BOTTOM * d - h;
            }
            if ("notch".equals(s)) return 0f;
            if ("island".equals(s) && !mCut.isEmpty()) {
                return Math.max(2 * d, mCut.top - (idleHeight() - mCut.height()) / 2f);
            }
            return 6 * d;
        }

        private void retarget() {
            float sw = screenW();
            int kind = panelKind(mC, mStage);
            float gap = gapWidth();
            float w;
            float h = 0f;
            if (mStage == STAGE_IDLE) {
                h = idleHeight();
                if (kind == KIND_NONE) {
                    w = gap > 0 ? gap + 2 * BARE_SIDE * d : BARE_PILL * d;
                } else if (kind == KIND_LEVEL) {
                    w = gap > 0 ? gap + 2 * LEVEL_SIDE * d : LEVEL_PILL * d;
                } else {
                    w = compactWidth(gap);
                }
            } else if (mStage == STAGE_HALF) {
                w = compactWidth(gap) * HALF_SCALE;
                h = Math.max(idleHeight(), HALF_HEIGHT * d);
            } else {
                w = Math.min(sw - 2 * FULL_MARGIN * d, FULL_MAX_WIDTH * d);
            }
            w = Math.min(w, sw - 2 * EDGE * d);
            float cx = (mStage == STAGE_FULL || gap <= 0) ? sw / 2f : mCut.centerX();
            float left = Math.max(EDGE * d, Math.min(cx - w / 2f, sw - EDGE * d - w));
            if (mPanel != null) {
                placeWings(left, w);
                if (mStage == STAGE_FULL) {
                    mPanel.root.measure(
                            MeasureSpec.makeMeasureSpec(Math.round(w), MeasureSpec.EXACTLY),
                            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                    h = Math.max(FULL_MIN_HEIGHT * d, mPanel.root.getMeasuredHeight());
                }
            }
            if (h <= 0f) h = FULL_MIN_HEIGHT * d;
            float top = topFor(h);
            mTarget.set(left, top, left + w, top + h);
            if (!mPlaced && getWidth() > 0) {
                mPlaced = true;
                mWidth.snapTo(w);
                mHeight.snapTo(h);
                mCenterX.snapTo(left + w / 2f);
            } else {
                mWidth.animateTo(w);
                mHeight.animateTo(h);
                mCenterX.animateTo(left + w / 2f);
            }
            requestLayout();
            invalidate();
        }

        /** Sizes the panel's header so its middle gap sits exactly over the camera. */
        private void placeWings(float left, float w) {
            IslandPanel p = mPanel;
            View r = p.root;
            float gap = gapWidth();
            float top = topFor(0f);
            if (!p.hasWings()) {
                if (mStage == STAGE_FULL && gap > 0) {
                    // No header around the camera: start the content below it.
                    int clear = Math.round(Math.max(16 * d, mCut.bottom - top + 12 * d));
                    r.setPadding(r.getPaddingLeft(), clear, r.getPaddingRight(),
                            r.getPaddingBottom());
                }
                return;
            }
            if (gap <= 0) {
                p.setWings(0, 0, 0);
                return;
            }
            float contentL = left + r.getPaddingLeft();
            float contentR = left + w - r.getPaddingRight();
            float gapL = mCut.left - GAP_PAD * d;
            float gapR = mCut.right + GAP_PAD * d;
            if (gapL <= contentL || gapR >= contentR) {
                p.setWings(0, 0, 0);
                return;
            }
            p.setWings(Math.round(gapL - contentL), Math.round(gapR - gapL),
                    Math.round(contentR - gapR));
        }

        private void onGeometryFrame(boolean settled) {
            relayoutRect();
            updatePanelAlpha();
            invalidate();
            if (settled) requestLayout();
        }

        private void relayoutRect() {
            float w = Math.max(0f, mWidth.value());
            float h = Math.max(0f, mHeight.value());
            float left = mCenterX.value() - w / 2f;
            float top = topFor(h);
            mRect.set(left, top, left + w, top + h);
        }

        /** Content shows once the capsule has mostly reached its new size. */
        private void updatePanelAlpha() {
            IslandPanel p = mPanel;
            if (p == null) {
                invalidate();
                return;
            }
            float r = clamp01(mReveal.value());
            float gw = mTarget.width() > 0 ? clamp01((mRect.width() / mTarget.width() - 0.6f)
                    / 0.35f) : 1f;
            float gh = mTarget.height() > 0 ? clamp01((mRect.height() / mTarget.height() - 0.5f)
                    / 0.4f) : 1f;
            p.root.setAlpha(r * Math.min(gw, gh));
            float s = 0.94f + 0.06f * r;
            p.root.setPivotX(p.root.getWidth() / 2f);
            p.root.setPivotY(0f);
            p.root.setScaleX(s);
            p.root.setScaleY(s);
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w != oldw) retarget();
            relayoutRect();
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int width = MeasureSpec.getSize(wSpec);
            int height;
            if (mStage != STAGE_IDLE || mScrim.value() > 0.01f) {
                height = screenH();
            } else {
                // Headroom for the spring overshoot so the capsule is never clipped mid-motion.
                float h = Math.max(mHeight.value(), mTarget.height() * 1.12f + 2 * d);
                float top = "nowbar".equals(shape()) ? 0f : topFor(h);
                height = (int) Math.ceil(top + h + ("nowbar".equals(shape())
                        ? NOWBAR_BOTTOM * d + 46 * d : 0f));
            }
            setMeasuredDimension(width, Math.max(1, height));
            if (mPanel != null) {
                mPanel.root.measure(
                        MeasureSpec.makeMeasureSpec(Math.round(mTarget.width()),
                                MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(Math.round(mTarget.height()),
                                MeasureSpec.EXACTLY));
            }
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            float top = topFor(mTarget.height());
            mTarget.offsetTo(mTarget.left, top);
            relayoutRect();
            if (mPanel != null) {
                int left = Math.round(mTarget.left);
                int tp = Math.round(top);
                mPanel.root.layout(left, tp, left + mPanel.root.getMeasuredWidth(),
                        tp + mPanel.root.getMeasuredHeight());
                updatePanelAlpha();
            }
        }

        // -------------------------------------------------------------- drawing

        @Override
        protected void onDraw(Canvas c) {
            relayoutRect();
            float scrim = clamp01(mScrim.value());
            if (scrim > 0.004f) c.drawColor(scaleAlpha(Color.BLACK, Math.round(scrim * 110)));
            float w = mRect.width();
            float h = mRect.height();
            mPath.reset();
            if (w < 2 || h < 2) return;
            LoxyMaterial.Spec spec = mSpec;
            boolean bare = mC.kind == KIND_NONE && mStage == STAGE_IDLE;
            mFill.setColor(bare || spec == null || spec.material == LoxyMaterial.OPAQUE
                    ? Color.BLACK
                    : Color.argb(Math.max(225, spec.fillAlpha), 0, 0, 0));
            mTmp.set(mRect);
            if (mStage == STAGE_IDLE && "notch".equals(shape())) {
                // Top-bezel notch with concave shoulder fillets at y=0.
                float sh = Math.min(10 * d, w * 0.1f);
                float br = Math.min(16 * d, h * 0.55f);
                float l = mTmp.left;
                float r = mTmp.right;
                float b = mTmp.bottom;
                mPath.moveTo(l - sh, 0f);
                mPath.quadTo(l, 0f, l, sh);
                mPath.lineTo(l, b - br);
                mPath.quadTo(l, b, l + br, b);
                mPath.lineTo(r - br, b);
                mPath.quadTo(r, b, r, b - br);
                mPath.lineTo(r, sh);
                mPath.quadTo(r, 0f, r + sh, 0f);
                mPath.close();
            } else {
                float radius = Math.min(h / 2f, FULL_RADIUS * d);
                LoxySquircle.addRect(mPath, mTmp, radius,
                        h > 64 * d ? LoxySquircle.N_CARD : LoxySquircle.N_ICON);
            }
            c.drawPath(mPath, mFill);
            if (!bare) {
                mStroke.setStrokeWidth(Math.max(1f, 0.7f * d));
                mStroke.setColor(0x1FFFFFFF);
                c.drawPath(mPath, mStroke);
            }
        }

        @Override
        protected void dispatchDraw(Canvas c) {
            if (mPanel == null || mPath.isEmpty()) return;
            c.save();
            c.clipPath(mPath);
            super.dispatchDraw(c);
            c.restore();
        }

        // ---------------------------------------------------------------- input

        @Override
        public boolean dispatchKeyEvent(KeyEvent e) {
            if (e.getKeyCode() == KeyEvent.KEYCODE_BACK && mStage != STAGE_IDLE) {
                if (e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled()) collapseOneStage();
                return true;
            }
            return super.dispatchKeyEvent(e);
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    mDownX = e.getX();
                    mDownY = e.getY();
                    mDownInside = mRect.contains(mDownX, mDownY);
                    mGestureDone = false;
                    return false;
                case MotionEvent.ACTION_MOVE:
                    // Vertical swipes open / close stages; controls keep taps and drags.
                    float dy = e.getY() - mDownY;
                    float dx = e.getX() - mDownX;
                    return Math.abs(dy) > SWIPE * d && Math.abs(dy) > 1.3f * Math.abs(dx);
                default:
                    return false;
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            float x = e.getX();
            float y = e.getY();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_OUTSIDE:
                    if (mStage != STAGE_IDLE) collapseOneStage();
                    return true;
                case MotionEvent.ACTION_DOWN:
                    mDownX = x;
                    mDownY = y;
                    mDownInside = mRect.contains(x, y);
                    mGestureDone = false;
                    return mStage != STAGE_IDLE || mDownInside;
                case MotionEvent.ACTION_MOVE: {
                    if (mGestureDone) return true;
                    float dy = y - mDownY;
                    float dx = x - mDownX;
                    if (Math.abs(dy) > SWIPE * d && Math.abs(dy) > 1.3f * Math.abs(dx)) {
                        mGestureDone = true;
                        if (dy > 0) {
                            if (mDownInside) expandOneStage();
                        } else {
                            collapseOneStage();
                        }
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP: {
                    if (mGestureDone) return true;
                    if (Math.hypot(x - mDownX, y - mDownY) > mTouchSlop * 2) return true;
                    if (mRect.contains(x, y)) {
                        onCapsuleTap();
                    } else if (mStage != STAGE_IDLE) {
                        collapseOneStage();
                    }
                    return true;
                }
                default:
                    return true;
            }
        }

        private void onCapsuleTap() {
            if (mStage != STAGE_FULL) {
                expandOneStage();
                return;
            }
            // A tap on the open capsule (not on a control) opens what it shows.
            switch (mC.kind) {
                case KIND_CALL:
                    openCallScreen();
                    break;
                case KIND_MEDIA:
                    openMedia();
                    break;
                case KIND_TIMER:
                case KIND_REC:
                case KIND_NAV:
                    openLive();
                    break;
                default:
                    break;
            }
        }
    }
}
