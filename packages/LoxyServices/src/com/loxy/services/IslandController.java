/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.app.KeyguardManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.media.AudioManager;
import android.net.wifi.WifiManager;
import android.net.wifi.WifiInfo;
import android.telecom.TelecomManager;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.PowerManager;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.Log;
import android.view.DisplayCutout;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.view.WindowManager;

import com.loxy.common.LoxyDesign;
import com.loxy.common.LoxyKeys;
import com.loxy.common.LoxyMaterial;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySprings;
import com.loxy.common.LoxySquircle;

import java.util.List;

/**
 * Loxy live capsule. Modes (Settings > Loxy UI > Live capsule):
 *  auto   - by hardware: a camera cutout that touches the top edge (notch) -> "wings" on both
 *           sides of it; a separate punch hole -> island around it; no cutout -> software pill
 *  island / notch / pill - forced shape at the top, nowbar - bottom centre
 *  off    - hidden
 * Contents, highest priority first: volume / brightness level (from SystemUI, transient),
 * screen recording, timer / stopwatch, navigation, playing media (tap: expand with controls),
 * charging. Motion is spring-driven and interruptible.
 */
final class IslandController implements LiveActivityListener.Callback {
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

    /** 3 Expansion Stages */
    static final int STAGE_IDLE = 0; // Stage 0: Compact pill / notch at top
    static final int STAGE_HALF = 1; // Stage 1: Half-expanded / mini (25-35% wider)
    static final int STAGE_FULL = 2; // Stage 2: Fully expanded interactive card container

    /** {stiffness, damping ratio}: content fade / scale in. */
    private static final float[] REVEAL_SPRING = {320f, 0.9f};
    /** Recording dot: lightly damped so each one-per-second kick reads as a pulse. */
    private static final float[] PULSE_SPRING = {170f, 0.32f};
    /** Status colours on the always-dark capsule. */
    private static final int COLOR_POSITIVE = 0xFF30D158;
    private static final int COLOR_RECORD = 0xFFFF453A;

    /** What the capsule shows; built by {@link #update()}. */
    static final class Content {
        int kind = KIND_NONE;
        // media
        String title;
        String artist;
        Bitmap art;
        boolean playing;
        // charging
        int chargePct;
        // call
        String callerName;
        String callState;
        long callStartMs;
        PendingIntent hangupIntent;
        // level
        boolean brightness;
        float level;
        boolean muted;
        // recording / timer / navigation / call
        LiveActivity live;
    }

    private final Context mContext;
    private final Handler mHandler;
    private final ContentResolver mResolver;
    private final WindowManager mWm;
    private final PowerManager mPower;
    private final KeyguardManager mKeyguard;
    private IslandView mView;
    private MediaController mMedia;
    private String mMode = "auto";
    private int mChargePct = -1;
    private boolean mLevelActive;
    private boolean mLevelBrightness;
    private float mLevel;
    private boolean mLevelMuted;
    private int mPublishedVisible = -1;
    private int mPublishedUser = UserHandle.USER_NULL;
    private boolean mCallActive;
    private String mCallerName = "Ahmet Yılmaz";
    private long mCallStartMs;
    private boolean mMicMuted;
    private boolean mMockMediaActive;
    private boolean mMockMediaPlaying;
    private String mMockMediaTitle;
    private String mMockMediaArtist;

    private final Runnable mAutoCollapseHalf = () -> {
        IslandView v = mView;
        if (v != null && v.getStage() == STAGE_HALF) {
            v.collapse();
        }
    };

    private final Runnable mClearLevel = () -> {
        mLevelActive = false;
        update();
    };
    private final Runnable mClearCharge = () -> {
        mChargePct = -1;
        update();
    };
    private final Runnable mTick = this::tick;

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
        mPower = context.getSystemService(PowerManager.class);
        mKeyguard = context.getSystemService(KeyguardManager.class);
    }

    void start() {
        // A previous process may have died with the capsule on screen.
        publishVisible(false);
        mResolver.registerContentObserver(LoxyKeys.uri(LoxyKeys.ISLAND_MODE), false,
                new ContentObserver(mHandler) {
                    @Override
                    public void onChange(boolean selfChange) {
                        rebuild();
                    }
                }, UserHandle.USER_ALL);
        MediaSessionManager msm = mContext.getSystemService(MediaSessionManager.class);
        try {
            msm.addOnActiveSessionsChangedListener(this::pickController,
                    null, mHandler);
            pickController(msm.getActiveSessions(null));
        } catch (SecurityException e) {
            // MEDIA_CONTENT_CONTROL missing: the capsule still shows everything else.
        }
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
        // Ticking content (timers, recording) only updates while the capsule can be seen:
        // screen on and no keyguard above the overlay.
        IntentFilter screen = new IntentFilter(Intent.ACTION_SCREEN_ON);
        screen.addAction(Intent.ACTION_SCREEN_OFF);
        screen.addAction(Intent.ACTION_USER_PRESENT);
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                scheduleTick();
            }
        }, screen, null, mHandler, Context.RECEIVER_EXPORTED);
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
        IntentFilter islandFilter = new IntentFilter("com.loxy.services.action.ISLAND_SET_STAGE");
        islandFilter.addAction("com.loxy.services.action.ISLAND_CALL");
        islandFilter.addAction("com.loxy.services.action.ISLAND_MEDIA");
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                String action = i.getAction();
                if ("com.loxy.services.action.ISLAND_SET_STAGE".equals(action)) {
                    int stage = i.getIntExtra("stage", 0);
                    if (mView != null) {
                        if (stage == STAGE_IDLE) mView.collapse();
                        else if (stage == STAGE_HALF) mView.expandToHalf();
                        else if (stage == STAGE_FULL) mView.expandToFull();
                    }
                } else if ("com.loxy.services.action.ISLAND_CALL".equals(action)) {
                    mCallActive = i.getBooleanExtra("active", true);
                    String name = i.getStringExtra("caller");
                    if (name != null) mCallerName = name;
                    long dur = i.getLongExtra("duration", 0L);
                    mCallStartMs = System.currentTimeMillis() - dur;
                    update();
                } else if ("com.loxy.services.action.ISLAND_MEDIA".equals(action)) {
                    mMockMediaActive = i.hasExtra("title");
                    mMockMediaPlaying = i.getBooleanExtra("playing", true);
                    mMockMediaTitle = i.getStringExtra("title");
                    mMockMediaArtist = i.getStringExtra("artist");
                    update();
                }
            }
        }, islandFilter, null, mHandler, Context.RECEIVER_EXPORTED);
        rebuild();
    }

    @Override
    public void onLiveActivitiesChanged() {
        update();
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
        mHandler.removeCallbacks(mTick);
        if (old != null) {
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

    private void update() {
        IslandView v = mView;
        if (v == null) return;
        Content c = new Content();
        LiveActivity live = LiveActivityListener.top();
        if (mLevelActive) {
            c.kind = KIND_LEVEL;
            c.brightness = mLevelBrightness;
            c.level = mLevel;
            c.muted = mLevelMuted;
        } else if (fillCall(c, live)) {
            // active call
        } else if (live != null) {
            c.kind = live.kind;
            c.live = live;
        } else if (fillMedia(c)) {
            c.kind = KIND_MEDIA;
        } else if (mChargePct >= 0) {
            c.kind = KIND_CHARGE;
            c.chargePct = mChargePct;
        }
        v.setContent(c);
        scheduleTick();
    }

    private boolean fillCall(Content c, LiveActivity live) {
        if (mCallActive) {
            c.kind = KIND_CALL;
            c.callerName = mCallerName != null ? mCallerName : "Ahmet Yılmaz";
            c.callState = "Görüşülüyor";
            c.callStartMs = mCallStartMs > 0 ? mCallStartMs : System.currentTimeMillis();
            return true;
        }
        if (live != null && live.kind == KIND_CALL) {
            c.kind = KIND_CALL;
            c.live = live;
            c.callerName = live.text != null ? live.text.toString() : "Arama";
            c.callState = "Görüşülüyor";
            c.callStartMs = live.postTime;
            c.hangupIntent = live.hangupIntent;
            return true;
        }
        return false;
    }

    private void endCall() {
        Log.d(TAG, "endCall()");
        mCallActive = false;
        IslandView v = mView;
        if (v != null && v.mC != null && v.mC.hangupIntent != null) {
            try {
                ActivityOptions o = ActivityOptions.makeBasic();
                o.setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS);
                v.mC.hangupIntent.send(o.toBundle());
            } catch (Exception e) {
                Log.w(TAG, "Unable to send hangup intent", e);
            }
        }
        try {
            TelecomManager tm = (TelecomManager) mContext.getSystemService(Context.TELECOM_SERVICE);
            if (tm != null) tm.endCall();
        } catch (Exception ignored) {}
        update();
    }

    private void toggleMicMute() {
        try {
            AudioManager am = (AudioManager) mContext.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                boolean next = !am.isMicrophoneMute();
                am.setMicrophoneMute(next);
                mMicMuted = next;
                if (mView != null) mView.invalidate();
            }
        } catch (Exception ignored) {}
    }

    private boolean fillMedia(Content c) {
        if (mMockMediaActive) {
            c.title = mMockMediaTitle != null ? mMockMediaTitle : "Blinding Lights";
            c.artist = mMockMediaArtist != null ? mMockMediaArtist : "The Weeknd";
            c.playing = mMockMediaPlaying;
            return true;
        }
        if (mMedia == null) return false;
        MediaMetadata md = mMedia.getMetadata();
        PlaybackState st = mMedia.getPlaybackState();
        int state = st == null ? PlaybackState.STATE_NONE : st.getState();
        if (md == null || (state != PlaybackState.STATE_PLAYING
                && state != PlaybackState.STATE_PAUSED)) {
            return false;
        }
        String title = md.getString(MediaMetadata.METADATA_KEY_TITLE);
        if (title == null) return false;
        c.title = title;
        c.artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST);
        Bitmap art = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        c.art = art != null ? art : md.getBitmap(MediaMetadata.METADATA_KEY_ART);
        c.playing = state == PlaybackState.STATE_PLAYING;
        return true;
    }

    /** Once per second while a timer / recording is on screen and the display is on. */
    private void scheduleTick() {
        mHandler.removeCallbacks(mTick);
        IslandView v = mView;
        if (v == null || !v.isWindowShown() || mPower == null || !mPower.isInteractive()) return;
        long delay = v.nextTickDelay();
        if (delay <= 0) return;
        // The keyguard window sits above application overlays; ACTION_USER_PRESENT restarts.
        if (mKeyguard != null && mKeyguard.isKeyguardLocked()) return;
        mHandler.postDelayed(mTick, delay);
    }

    private void tick() {
        IslandView v = mView;
        if (v == null) return;
        v.onTick();
        scheduleTick();
    }

    private void transport(int action) {
        if (mMockMediaActive) {
            if (action == 1) {
                mMockMediaPlaying = !mMockMediaPlaying;
                update();
            }
            return;
        }
        if (mMedia == null) return;
        MediaController.TransportControls t = mMedia.getTransportControls();
        switch (action) {
            case 0: t.skipToPrevious(); break;
            case 1:
                PlaybackState s = mMedia.getPlaybackState();
                if (s != null && s.getState() == PlaybackState.STATE_PLAYING) t.pause(); else t.play();
                break;
            default: t.skipToNext(); break;
        }
    }

    /** Tap on a live activity: same as tapping its notification. */
    private void openLive(LiveActivity a) {
        if (a == null || a.contentIntent == null) return;
        try {
            ActivityOptions o = ActivityOptions.makeBasic();
            o.setPendingIntentBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS);
            a.contentIntent.send(o.toBundle());
        } catch (PendingIntent.CanceledException | RuntimeException e) {
            Log.w(TAG, "Unable to open " + a.key, e);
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

    /** The capsule itself: geometry from the display cutout, spring morphing. */
    private final class IslandView extends View {
        private final float d = getResources().getDisplayMetrics().density;
        private final int mTextColor = LoxyDesign.TEXT_PRIMARY[LoxyDesign.THEME_EXTRA_DARK];
        private final int mTextSecondary = LoxyDesign.withAlpha(mTextColor,
                LoxyDesign.TEXT_SECONDARY_ALPHA[LoxyDesign.THEME_EXTRA_DARK]);
        private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mText = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mGlyph = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mArtPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint.FontMetrics mFm = new Paint.FontMetrics();
        private final Path mPath = new Path();
        private final Path mGlyphPath = new Path();
        private final Path mClipPath = new Path();
        private final RectF mRect = new RectF();
        private final RectF mTmp = new RectF();
        private final RectF mArtRect = new RectF();
        /** Real top camera cutout in window coordinates; empty when there is none. */
        private final RectF mCut = new RectF();
        private boolean mCutTouchesTop;
        private final LoxySpringValue mWidth;
        private final LoxySpringValue mHeight;
        private final LoxySpringValue mReveal;
        private final LoxySpringValue mLevelFill;
        private final LoxySpringValue mMute;
        private final LoxySpringValue mGlyphMix;
        private final LoxySpringValue mPulse;
        private float mTargetW;
        private float mTargetH;
        private Content mC = new Content();
        /** Last non-empty content, kept while the capsule collapses so it can fade out. */
        private Content mShown = mC;
        private int mStage = STAGE_IDLE;
        int getStage() { return mStage; }
        boolean isExpanded() { return mStage > STAGE_IDLE; }
        private LoxyMaterial.Spec mSpec;
        private int mAccent = LoxyDesign.ACCENT_FALLBACK;
        // Slots computed by slots(): leading item x, content span.
        private float mLeadX;
        private float mSpanL;
        private float mSpanR;

        IslandView(Context c) {
            super(c);
            mWidth = new LoxySpringValue(0f, LoxySprings.ISLAND,
                    (value, velocity, settled) -> onGeometryFrame(settled));
            mHeight = new LoxySpringValue(0f, LoxySprings.ISLAND,
                    (value, velocity, settled) -> onGeometryFrame(settled));
            mReveal = new LoxySpringValue(0f, REVEAL_SPRING,
                    (value, velocity, settled) -> invalidate());
            mLevelFill = new LoxySpringValue(0f, LoxySprings.CHARGE_PILL,
                    (value, velocity, settled) -> invalidate());
            mMute = new LoxySpringValue(0f, LoxySprings.BASELINE,
                    (value, velocity, settled) -> invalidate());
            mGlyphMix = new LoxySpringValue(0f, LoxySprings.BASELINE,
                    (value, velocity, settled) -> invalidate());
            mPulse = new LoxySpringValue(1f, PULSE_SPRING,
                    (value, velocity, settled) -> invalidate());
            mText.setTypeface(Typeface.create(Typeface.DEFAULT, 600, false));
            mGlyph.setStyle(Paint.Style.FILL);
            mStroke.setStyle(Paint.Style.STROKE);
            mStroke.setStrokeCap(Paint.Cap.ROUND);
        }

        // Only the capsule itself is touchable; everything else (status bar,
        // shade pull-down, apps) receives touches normally.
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
            mWidth.stop();
            mHeight.stop();
            mReveal.stop();
            mLevelFill.stop();
            mMute.stop();
            mGlyphMix.stop();
            mPulse.stop();
            if (mView == this) publishVisible(false);
            super.onDetachedFromWindow();
        }

        @Override
        protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            if (mView != this) return; // a replaced capsule must not overwrite the flag
            publishVisible(visibility == View.VISIBLE && isAttachedToWindow());
            scheduleTick();
        }

        boolean isWindowShown() {
            return isAttachedToWindow() && getWindowVisibility() == View.VISIBLE;
        }

        // ------------------------------------------------------------ content

        void setContent(Content c) {
            int oldKind = mC.kind;
            mC = c;
            mSpec = LoxyMaterial.resolve(getContext().getContentResolver(), LoxyMaterial.ISLAND, d);
            // Retain expanded status across updates
            if (c.kind == KIND_LEVEL) {
                float fill = c.muted ? 0f : c.level;
                float mute = !c.brightness && (c.muted || c.level <= 0.001f) ? 1f : 0f;
                float glyph = c.brightness ? 1f : 0f;
                if (oldKind != KIND_LEVEL) {
                    mAccent = LoxyDesign.accent(getContext());
                    mLevelFill.snapTo(0f);
                    mMute.snapTo(mute);
                    mGlyphMix.snapTo(glyph);
                }
                mLevelFill.animateTo(fill);
                mMute.animateTo(mute);
                mGlyphMix.animateTo(glyph);
            }
            if (c.kind == KIND_REC && oldKind != KIND_REC) mPulse.snapTo(1f);
            if (c.kind == KIND_NONE) {
                mReveal.animateTo(0f);
            } else {
                mShown = c;
                if (c.kind != oldKind) {
                    mReveal.snapTo(0f);
                    mReveal.animateTo(1f);
                }
            }
            if (oldKind == KIND_NONE && c.kind != KIND_NONE && mStage == STAGE_IDLE) {
                expandToHalf();
                mHandler.removeCallbacks(mAutoCollapseHalf);
            }
            retarget();
            invalidate();
        }

        long nextTickDelay() {
            if (mCallActive || mC.kind == KIND_CALL) return 1000L;
            if (mC.kind != KIND_TIMER && mC.kind != KIND_REC) return -1;
            return mC.live == null ? -1 : mC.live.nextTickDelay();
        }

        void onTick() {
            if (mC.kind == KIND_REC) mPulse.kick(-4f);
            invalidate();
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

        /** True when content must leave room for the camera in the middle of the capsule. */
        private boolean hasGap() {
            if (mCut.isEmpty()) return false;
            String s = shape();
            return "island".equals(s) || "notch".equals(s);
        }

        private float screenW() {
            int w = getWidth();
            return w > 0 ? w : getResources().getDisplayMetrics().widthPixels;
        }

        private float compactHeight() {
            String s = shape();
            if (!mCut.isEmpty() && "notch".equals(s)) return Math.max(mCut.bottom, 30 * d);
            if (!mCut.isEmpty() && "island".equals(s)) {
                return Math.max(34 * d, mCut.height() + 10 * d);
            }
            return 34 * d;
        }

        /** Top of a capsule of height {@code h}: notch sits flush at y=0, island floats at 5dp. */
        private float capsuleTop(float h) {
            String s = shape();
            if ("nowbar".equals(s) || "notch".equals(s)) return 0f;
            return 5 * d;
        }

        private float expandedContentTop(float top) {
            float t = top + 14 * d;
            if (hasGap() && mCut.bottom > top) t = Math.max(t, mCut.bottom + 6 * d);
            return t;
        }

        /** Compact pill width (dp) without a camera gap. */
        private float pillWidth(int kind) {
            switch (kind) {
                case KIND_CALL: return 220;
                case KIND_REC: return 124;
                case KIND_TIMER: return 156;
                case KIND_NAV: return 232;
                case KIND_MEDIA: return 220;
                case KIND_CHARGE: return 128;
                case KIND_LEVEL: return 200;
                default: return 160;
            }
        }

        /** Width (dp) of each side next to the camera for island / notch wings. */
        private float sideWidth(int kind) {
            switch (kind) {
                case KIND_CALL: return 68;
                case KIND_REC: return 72;
                case KIND_TIMER: return 84;
                case KIND_NAV: return 108;
                case KIND_MEDIA: return 64;
                case KIND_CHARGE: return 64;
                case KIND_LEVEL: return 96;
                default: return 72;
            }
        }

        private void retarget() {
            float w, h;
            float sw = screenW();
            int kind = mC.kind;
            if (mStage == STAGE_FULL) {
                w = sw - 24 * d;
                h = (kind == KIND_MEDIA || kind == KIND_CALL) ? 172 * d : 160 * d;
            } else {
                float w0, h0;
                if (kind == KIND_NONE) {
                    if ("notch".equals(shape())) {
                        w0 = 158 * d;
                        h0 = Math.max(28 * d, mCut.bottom);
                    } else {
                        float cutW = mCut.isEmpty() ? 0 : mCut.width();
                        float cutH = mCut.isEmpty() ? 0 : mCut.height();
                        w0 = Math.max(114 * d, cutW + 32 * d);
                        h0 = Math.max(26 * d, cutH + 8 * d);
                    }
                } else {
                    h0 = compactHeight();
                    w0 = hasGap() ? mCut.width() + 12 * d + 2 * sideWidth(kind) * d
                            : pillWidth(kind) * d;
                    w0 = Math.min(w0, sw - 16 * d);
                }

                if (mStage == STAGE_HALF) {
                    // Stage 1: expands by 25-35% in width with Apple-style fluid spring physics
                    w = Math.round(w0 * 1.30f);
                    if (kind == KIND_NONE) {
                        w = Math.max(w, 154 * d);
                    }
                    w = Math.min(w, sw - 16 * d);
                    h = Math.max(h0, 38 * d);
                } else {
                    w = w0;
                    h = h0;
                }
            }
            boolean grows = h > mTargetH;
            mTargetW = w;
            mTargetH = h;
            mWidth.animateTo(w);
            mHeight.animateTo(h);
            if (grows) requestLayout();
        }

        private void onGeometryFrame(boolean settled) {
            relayoutRect();
            invalidate();
            if (settled) requestLayout();
        }

        private void relayoutRect() {
            float w = Math.max(0f, mWidth.value());
            float h = Math.max(0f, mHeight.value());
            float sw = screenW();
            float cx = hasGap() ? mCut.centerX() : sw / 2f;
            float margin = 4 * d;
            float left = cx - w / 2f;
            if (w <= sw - 2 * margin) {
                left = Math.max(margin, Math.min(left, sw - margin - w));
            } else {
                left = (sw - w) / 2f;
            }
            float top = capsuleTop(h);
            mRect.set(left, top, left + w, top + h);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w != oldw) retarget();
            relayoutRect();
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            // Headroom for the spring overshoot so the capsule is never clipped mid-motion.
            float h = Math.max(mHeight.value(), mTargetH * 1.12f + 2 * d);
            float bottom = capsuleTop(h) + h;
            int extra = "nowbar".equals(mMode) ? Math.round(64 * d) : 0;
            int measuredH = Math.max(1, (int) Math.ceil(bottom) + extra);
            if (mStage > STAGE_IDLE) {
                int screenH = getResources().getDisplayMetrics().heightPixels;
                measuredH = Math.max(measuredH, screenH);
            }
            setMeasuredDimension(MeasureSpec.getSize(wSpec), measuredH);
        }

        /**
         * Leading item (size {@code lead}) and the content span: left / right of the camera
         * for island and wings, one run for the pill.
         */
        private void slots(float lead) {
            float pad = 12 * d;
            float l = mRect.left + pad;
            float r = mRect.right - pad;
            if (hasGap() && mCut.right > mRect.left && mCut.left < mRect.right) {
                float gapL = mCut.left - 6 * d;
                float gapR = mCut.right + 6 * d;
                if (gapL - l >= lead) {
                    mLeadX = l;
                    mSpanL = gapR;
                } else {
                    // Camera close to the capsule's left end: everything goes right of it.
                    mLeadX = Math.max(l, gapR);
                    mSpanL = mLeadX + lead + 8 * d;
                }
            } else {
                mLeadX = l;
                mSpanL = l + lead + 8 * d;
            }
            mSpanR = r;
        }

        // -------------------------------------------------------------- drawing

        @Override
        protected void onDraw(Canvas c) {
            relayoutRect();
            float w = mRect.width();
            float h = mRect.height();
            if (w < 2 || h < 2) return;
            LoxyMaterial.Spec spec = mSpec;
            boolean idleSilhouette = (mC.kind == KIND_NONE && mStage == STAGE_IDLE);
            mFill.setColor(idleSilhouette || spec == null || spec.material == LoxyMaterial.OPAQUE
                    ? Color.BLACK
                    : Color.argb(Math.max(225, spec.fillAlpha), 8, 9, 12));
            float radius = mStage == STAGE_FULL ? 28 * d
                    : (mStage == STAGE_HALF ? Math.min(h / 2f, 22 * d)
                    : Math.min(h / 2f, LoxyDesign.RADIUS_XL * d));
            mTmp.set(mRect);
            mPath.reset();
            if (mStage == STAGE_IDLE && "notch".equals(shape())) {
                // True top-bezel Notch with smooth concave shoulder fillets at y=0
                float sh = Math.min(10 * d, w * 0.1f);
                float br = Math.min(16 * d, h * 0.55f);
                float l = mTmp.left, r = mTmp.right, b = mTmp.bottom;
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
                // True floating pill (Dynamic Island / Now Bar / Fluid Squircle Expanded Pill Card)
                LoxySquircle.addRect(mPath, mTmp, radius, mStage == STAGE_FULL ? LoxySquircle.N_CARD : LoxySquircle.N_ICON);
            }
            c.drawPath(mPath, mFill);
            mStroke.setStrokeWidth(Math.max(1f, 0.8f * d));
            mStroke.setColor(idleSilhouette ? 0x30FFFFFF : 0x28FFFFFF);
            c.drawPath(mPath, mStroke);
            if (!mCut.isEmpty() && !"nowbar".equals(shape()) && mStage != STAGE_FULL) {
                float cx = mCut.centerX();
                float cy = mCut.centerY();
                float cr = Math.min(mCut.width(), mCut.height()) * 0.34f;
                mFill.setColor(0xFF0A0D14);
                c.drawCircle(cx, cy, cr, mFill);
                mStroke.setColor(0x2838BDF8);
                c.drawCircle(cx, cy, cr, mStroke);
                mFill.setColor(0x5538BDF8);
                c.drawCircle(cx - cr * 0.28f, cy - cr * 0.28f, Math.max(1f, cr * 0.22f), mFill);
            }

            if (mStage == STAGE_FULL) {
                int a = 255;
                c.save();
                c.clipPath(mPath);
                if (mC.kind == KIND_CALL) {
                    drawCallExpanded(c, mC, a);
                } else if (mC.kind == KIND_MEDIA && mC.title != null) {
                    drawMediaExpanded(c, mC, a);
                } else if (mC.live != null && (mC.kind == KIND_TIMER || mC.kind == KIND_REC || mC.kind == KIND_NAV)) {
                    drawLiveExpanded(c, mC, a);
                } else {
                    drawQuickStatusExpanded(c, a);
                }
                c.restore();
                return;
            }

            if (mStage == STAGE_HALF) {
                int a = 255;
                c.save();
                c.clipPath(mPath);
                if (mC.kind == KIND_CALL) {
                    drawCallStage1(c, mC, a);
                } else if (mC.kind == KIND_MEDIA && mC.title != null) {
                    drawMediaStage1(c, mC, a);
                } else if (mC.live != null && (mC.kind == KIND_TIMER || mC.kind == KIND_REC || mC.kind == KIND_NAV)) {
                    drawLiveStage1(c, mC, a);
                } else {
                    drawIdleStage1(c, a);
                }
                c.restore();
                return;
            }

            Content s = mShown;
            if (s == null || s.kind == KIND_NONE) return;
            float alpha = clamp01(mReveal.value());
            if (mC.kind != KIND_NONE && mTargetW > 0) {
                // Content appears once the capsule is wide enough to hold it.
                alpha *= clamp01((w / mTargetW - 0.55f) / 0.35f);
            }
            int a = Math.round(alpha * 255);
            if (a <= 2) return;
            c.save();
            c.clipPath(mPath);
            float scale = 0.94f + 0.06f * alpha;
            c.scale(scale, scale, mRect.centerX(), mRect.centerY());
            switch (s.kind) {
                case KIND_CALL:
                    drawCallCompact(c, s, a);
                    break;
                case KIND_LEVEL:
                    drawLevel(c, s, a);
                    break;
                case KIND_REC:
                    drawRecording(c, s.live, a);
                    break;
                case KIND_TIMER:
                    drawTimer(c, s.live, a);
                    break;
                case KIND_NAV:
                    drawNav(c, s.live, a);
                    break;
                case KIND_MEDIA:
                    drawMediaCompact(c, s, a);
                    break;
                case KIND_CHARGE:
                    drawCharge(c, s, a);
                    break;
                default:
                    break;
            }
            c.restore();
        }

        private float baseline(float cy) {
            mText.getFontMetrics(mFm);
            return cy - (mFm.ascent + mFm.descent) / 2f;
        }

        private void drawLevel(Canvas c, Content s, int a) {
            float gs = 18 * d;
            slots(gs);
            float cy = mRect.centerY();
            float gx = mLeadX + gs / 2f;
            float mix = clamp01(mGlyphMix.value());
            float fill = clamp01(mLevelFill.value());
            if (mix < 0.99f) {
                drawSpeaker(c, gx, cy, gs * (1f - 0.3f * mix), Math.round(a * (1f - mix)),
                        clamp01(mMute.value()), fill);
            }
            if (mix > 0.01f) {
                drawSun(c, gx, cy, gs * (0.7f + 0.3f * mix), Math.round(a * mix), fill);
            }
            float l = mSpanL;
            float r = mSpanR;
            if (r - l < 12 * d) return;
            float th = LoxyDesign.SLIDER_TRACK * d;
            mGlyph.setStyle(Paint.Style.FILL);
            mGlyph.setColor(scaleAlpha(LoxyDesign.withAlpha(mTextColor, 0.22f), a));
            mTmp.set(l, cy - th / 2f, r, cy + th / 2f);
            c.drawRoundRect(mTmp, th / 2f, th / 2f, mGlyph); // full pill track
            if (fill > 0.001f) {
                mTmp.right = l + Math.max(th, (r - l) * fill);
                mGlyph.setColor(scaleAlpha(mAccent, a));
                c.drawRoundRect(mTmp, th / 2f, th / 2f, mGlyph);
            }
        }

        /** Speaker on an 18-unit grid; {@code mute} 0..1 fades the waves and draws the slash. */
        private void drawSpeaker(Canvas c, float cx, float cy, float s, int a, float mute,
                float level) {
            if (a <= 2) return;
            float u = s / 18f;
            float x0 = cx - 8 * u;
            mGlyph.setStyle(Paint.Style.FILL);
            mGlyph.setColor(scaleAlpha(mTextColor, a));
            Path p = mGlyphPath;
            p.reset();
            p.moveTo(x0, cy - 3 * u);
            p.lineTo(x0 + 3.5f * u, cy - 3 * u);
            p.lineTo(x0 + 8 * u, cy - 7 * u);
            p.lineTo(x0 + 8 * u, cy + 7 * u);
            p.lineTo(x0 + 3.5f * u, cy + 3 * u);
            p.lineTo(x0, cy + 3 * u);
            p.close();
            c.drawPath(p, mGlyph);
            float waves = 1f - mute;
            mStroke.setStrokeWidth(1.6f * u);
            if (waves > 0.01f) {
                float ox = x0 + 8.5f * u;
                mStroke.setColor(scaleAlpha(mTextColor, Math.round(a * waves)));
                mTmp.set(ox - 3.5f * u, cy - 3.5f * u, ox + 3.5f * u, cy + 3.5f * u);
                c.drawArc(mTmp, -55f, 110f, false, mStroke);
                float second = waves * clamp01((level - 0.4f) / 0.2f);
                if (second > 0.01f) {
                    mStroke.setColor(scaleAlpha(mTextColor, Math.round(a * second)));
                    mTmp.set(ox - 7f * u, cy - 7f * u, ox + 7f * u, cy + 7f * u);
                    c.drawArc(mTmp, -55f, 110f, false, mStroke);
                }
            }
            if (mute > 0.01f) {
                mStroke.setStrokeWidth(1.8f * u);
                mStroke.setColor(scaleAlpha(mTextColor, a));
                float sx = cx - 8 * u;
                float sy = cy - 8 * u;
                c.drawLine(sx, sy, sx + 16 * u * mute, sy + 16 * u * mute, mStroke);
            }
        }

        /** Sun on an 18-unit grid; the rays grow with the brightness level. */
        private void drawSun(Canvas c, float cx, float cy, float s, int a, float level) {
            if (a <= 2) return;
            float u = s / 18f;
            mGlyph.setStyle(Paint.Style.FILL);
            mGlyph.setColor(scaleAlpha(mTextColor, a));
            c.drawCircle(cx, cy, 3.6f * u, mGlyph);
            mStroke.setStrokeWidth(1.6f * u);
            mStroke.setColor(scaleAlpha(mTextColor, a));
            float r1 = 6f * u;
            float r2 = r1 + (1.4f + 2.2f * level) * u;
            for (int i = 0; i < 8; i++) {
                double t = i * Math.PI / 4;
                float dx = (float) Math.cos(t);
                float dy = (float) Math.sin(t);
                c.drawLine(cx + dx * r1, cy + dy * r1, cx + dx * r2, cy + dy * r2, mStroke);
            }
        }

        private void drawBolt(Canvas c, float cx, float cy, float s, int a) {
            float u = s / 18f;
            mGlyph.setStyle(Paint.Style.FILL);
            mGlyph.setColor(scaleAlpha(COLOR_POSITIVE, a));
            Path p = mGlyphPath;
            p.reset();
            p.moveTo(cx + 1.5f * u, cy - 8 * u);
            p.lineTo(cx - 5 * u, cy + 1 * u);
            p.lineTo(cx - 0.5f * u, cy + 1 * u);
            p.lineTo(cx - 1.5f * u, cy + 8 * u);
            p.lineTo(cx + 5 * u, cy - 1 * u);
            p.lineTo(cx + 0.5f * u, cy - 1 * u);
            p.close();
            c.drawPath(p, mGlyph);
        }

        private void drawCharge(Canvas c, Content s, int a) {
            float gs = 18 * d;
            slots(gs);
            float cy = mRect.centerY();
            drawBolt(c, mLeadX + gs / 2f, cy, gs, a);
            mText.setTextSize(14 * d);
            mText.setColor(scaleAlpha(COLOR_POSITIVE, a));
            mText.setTextAlign(Paint.Align.RIGHT);
            c.drawText("%" + s.chargePct, mSpanR, baseline(cy), mText);
            mText.setTextAlign(Paint.Align.LEFT);
        }

        private void drawRecording(Canvas c, LiveActivity live, int a) {
            float ds = 12 * d;
            slots(ds);
            float cy = mRect.centerY();
            float pulse = Math.max(0.35f, Math.min(1.4f, mPulse.value()));
            mGlyph.setStyle(Paint.Style.FILL);
            mGlyph.setColor(scaleAlpha(COLOR_RECORD,
                    Math.round(a * Math.min(1f, 0.55f + 0.45f * pulse))));
            c.drawCircle(mLeadX + ds / 2f, cy, 5 * d * pulse, mGlyph);
            if (live != null) drawTime(c, live, cy, a);
        }

        private void drawTimer(Canvas c, LiveActivity live, int a) {
            float is = 22 * d;
            slots(is);
            if (live == null) return;
            float cy = mRect.centerY();
            drawIcon(c, live, mLeadX, cy - is / 2f, is, a);
            drawTime(c, live, cy, a);
        }

        private void drawNav(Canvas c, LiveActivity live, int a) {
            float is = 22 * d;
            slots(is);
            if (live == null) return;
            float cy = mRect.centerY();
            drawIcon(c, live, mLeadX, cy - is / 2f, is, a);
            if (live.text == null) return;
            mText.setTextSize(13 * d);
            mText.setColor(scaleAlpha(mTextColor, a));
            c.drawText(ellipsize(live.text.toString(), mSpanR - mSpanL), mSpanL, baseline(cy),
                    mText);
        }

        /** Ticking time, right-aligned at the end of the span, tabular figures. */
        private void drawTime(Canvas c, LiveActivity live, float cy, int a) {
            String t = live.timeText();
            float size = 15 * d;
            mText.setTextSize(size);
            mText.setFontFeatureSettings("tnum");
            float tw = mText.measureText(t);
            float span = mSpanR - mSpanL;
            if (tw > span && span > 0) mText.setTextSize(Math.max(11 * d, size * span / tw));
            mText.setTextAlign(Paint.Align.RIGHT);
            mText.setColor(scaleAlpha(mTextColor, live.isRunning() ? a : Math.round(a * 0.6f)));
            c.drawText(t, mSpanR, baseline(cy), mText);
            mText.setTextAlign(Paint.Align.LEFT);
            mText.setFontFeatureSettings(null);
        }

        private void drawIcon(Canvas c, LiveActivity live, float x, float y, float size, int a) {
            Drawable icon = live.icon;
            if (icon == null) return;
            mTmp.set(x, y, x + size, y + size);
            c.save();
            if (!live.iconTinted) {
                mClipPath.reset();
                LoxySquircle.addRect(mClipPath, mTmp, Math.min(LoxyDesign.RADIUS_XS * d, size / 2f),
                        LoxySquircle.N_ICON);
                c.clipPath(mClipPath);
            }
            icon.setBounds(Math.round(mTmp.left), Math.round(mTmp.top), Math.round(mTmp.right),
                    Math.round(mTmp.bottom));
            icon.setAlpha(a);
            icon.draw(c);
            c.restore();
        }

        private void drawArt(Canvas c, Bitmap art, RectF r, float radius, int a) {
            mClipPath.reset();
            LoxySquircle.addRect(mClipPath, r, radius, LoxySquircle.N_ICON);
            if (art == null) {
                mGlyph.setStyle(Paint.Style.FILL);
                mGlyph.setColor(scaleAlpha(LoxyDesign.withAlpha(mTextColor, 0.14f), a));
                c.drawPath(mClipPath, mGlyph);
                return;
            }
            c.save();
            c.clipPath(mClipPath);
            mArtPaint.setAlpha(a);
            c.drawBitmap(art, null, r, mArtPaint);
            c.restore();
        }

        private void drawEqualizer(Canvas c, float x, float cy, boolean playing, int a) {
            mGlyph.setStyle(Paint.Style.FILL);
            mGlyph.setColor(scaleAlpha(COLOR_POSITIVE, a));
            for (int i = 0; i < 3; i++) {
                float bh = (playing ? (6 + (i * 5) % 9) : 3) * d;
                float bx = x + i * 5 * d;
                c.drawRect(bx, cy - bh / 2f, bx + 3 * d, cy + bh / 2f, mGlyph);
            }
        }

        private void drawMediaCompact(Canvas c, Content s, int a) {
            float as = Math.min(mRect.height() - 8 * d, 24 * d);
            slots(as);
            float cy = mRect.centerY();
            mArtRect.set(mLeadX, cy - as / 2f, mLeadX + as, cy + as / 2f);
            drawArt(c, s.art, mArtRect, Math.min(LoxyDesign.RADIUS_XS * d, as / 2f), a);
            float eqW = 13 * d;
            drawEqualizer(c, mSpanR - eqW, cy, s.playing, a);
            if (!hasGap() && s.title != null) {
                mText.setTextSize(13 * d);
                mText.setColor(scaleAlpha(mTextColor, a));
                float maxW = mSpanR - eqW - 8 * d - mSpanL;
                if (maxW > 8 * d) {
                    c.drawText(ellipsize(s.title, maxW), mSpanL, baseline(cy), mText);
                }
            }
        }

        private void drawMediaExpanded(Canvas c, Content s, int a) {
            float pad = 14 * d;
            float top = expandedContentTop(mRect.top);
            float as = 64 * d;
            mArtRect.set(mRect.left + pad, top, mRect.left + pad + as, top + as);
            drawArt(c, s.art, mArtRect, LoxyDesign.RADIUS_S * d, a);
            float tx = mArtRect.right + 12 * d;
            float maxW = mRect.right - tx - pad;
            mText.setTextSize(16 * d);
            mText.setColor(scaleAlpha(mTextColor, a));
            c.drawText(ellipsize(s.title, maxW), tx, top + 24 * d, mText);
            if (s.artist != null) {
                mText.setTextSize(13 * d);
                mText.setColor(scaleAlpha(mTextSecondary, a));
                c.drawText(ellipsize(s.artist, maxW), tx, top + 44 * d, mText);
            }
            float cy = mRect.bottom - 28 * d;
            float gs = 26 * d;
            drawTransport(c, 0, mRect.left + mRect.width() * 0.3f, cy, gs, a);
            drawTransport(c, s.playing ? 2 : 1, mRect.left + mRect.width() * 0.5f, cy, gs, a);
            drawTransport(c, 3, mRect.left + mRect.width() * 0.7f, cy, gs, a);
        }

        /** 0 previous, 1 play, 2 pause, 3 next; drawn on a 24-unit grid. */
        private void drawTransport(Canvas c, int which, float cx, float cy, float s, int a) {
            float u = s / 24f;
            mGlyph.setStyle(Paint.Style.FILL);
            mGlyph.setColor(scaleAlpha(mTextColor, a));
            Path p = mGlyphPath;
            p.reset();
            switch (which) {
                case 0:
                    c.drawRect(cx - 8 * u, cy - 7 * u, cx - 5.5f * u, cy + 7 * u, mGlyph);
                    p.moveTo(cx + 7 * u, cy - 7 * u);
                    p.lineTo(cx - 4 * u, cy);
                    p.lineTo(cx + 7 * u, cy + 7 * u);
                    p.close();
                    break;
                case 1:
                    p.moveTo(cx - 6 * u, cy - 8 * u);
                    p.lineTo(cx + 8 * u, cy);
                    p.lineTo(cx - 6 * u, cy + 8 * u);
                    p.close();
                    break;
                case 2:
                    c.drawRect(cx - 6 * u, cy - 8 * u, cx - 2 * u, cy + 8 * u, mGlyph);
                    c.drawRect(cx + 2 * u, cy - 8 * u, cx + 6 * u, cy + 8 * u, mGlyph);
                    return;
                default:
                    c.drawRect(cx + 5.5f * u, cy - 7 * u, cx + 8 * u, cy + 7 * u, mGlyph);
                    p.moveTo(cx - 7 * u, cy - 7 * u);
                    p.lineTo(cx + 4 * u, cy);
                    p.lineTo(cx - 7 * u, cy + 7 * u);
                    p.close();
                    break;
            }
            c.drawPath(p, mGlyph);
        }

        private String ellipsize(String s, float maxW) {
            if (s == null || maxW <= 0) return "";
            if (mText.measureText(s) <= maxW) return s;
            int n = mText.breakText(s, true, Math.max(0, maxW - mText.measureText("…")), null);
            return s.substring(0, Math.max(0, n)) + "…";
        }

        private void drawLiveExpanded(Canvas c, Content s, int a) {
            LiveActivity live = s.live;
            if (live == null) return;
            float pad = 16 * d;
            float top = expandedContentTop(mRect.top);
            float is = 44 * d;

            drawIcon(c, live, mRect.left + pad, top, is, a);

            float tx = mRect.left + pad + is + 12 * d;
            float maxW = mRect.right - tx - pad;
            mText.setTextSize(16 * d);
            mText.setColor(scaleAlpha(mTextColor, a));
            String title = (live.pkg != null) ? live.pkg : "Canlı Etkinlik";
            if (live.text != null && live.text.length() > 0) title = live.text.toString();
            c.drawText(ellipsize(title, maxW), tx, top + 18 * d, mText);

            mText.setTextSize(13 * d);
            mText.setColor(scaleAlpha(mTextSecondary, a));
            c.drawText(live.isRunning() ? "Devam ediyor" : "Duraklatıldı", tx, top + 36 * d, mText);

            String timeStr = live.timeText();
            mText.setTextSize(26 * d);
            mText.setFontFeatureSettings("tnum");
            mText.setColor(scaleAlpha(mAccent, a));
            mText.setTextAlign(Paint.Align.RIGHT);
            c.drawText(timeStr, mRect.right - pad, top + 32 * d, mText);
            mText.setTextAlign(Paint.Align.LEFT);
            mText.setFontFeatureSettings(null);

            float btnH = 38 * d;
            float btnY = mRect.bottom - pad - btnH;
            mTmp.set(mRect.left + pad, btnY, mRect.right - pad, btnY + btnH);
            mGlyph.setColor(scaleAlpha(mAccent, Math.round(a * 0.24f)));
            c.drawRoundRect(mTmp, 19 * d, 19 * d, mGlyph);

            mText.setTextSize(15 * d);
            mText.setColor(scaleAlpha(mAccent, a));
            mText.setTextAlign(Paint.Align.CENTER);
            c.drawText("Uygulamayı Aç", mTmp.centerX(), baseline(mTmp.centerY()), mText);
            mText.setTextAlign(Paint.Align.LEFT);
        }

        private void drawQuickStatusExpanded(Canvas c, int a) {
            float pad = 16 * d;
            float top = expandedContentTop(mRect.top);

            String time = android.text.format.DateFormat.getTimeFormat(getContext()).format(new java.util.Date());
            mText.setTextSize(26 * d);
            mText.setColor(scaleAlpha(mTextColor, a));
            c.drawText(time, mRect.left + pad, top + 24 * d, mText);

            String date = new java.text.SimpleDateFormat("EEE, d MMM", java.util.Locale.getDefault())
                    .format(new java.util.Date());
            mText.setTextSize(13 * d);
            mText.setColor(scaleAlpha(mTextSecondary, a));
            c.drawText(date, mRect.left + pad, top + 44 * d, mText);

            int pct = mChargePct;
            if (pct < 0) {
                Intent b = getContext().registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                int level = b != null ? b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) : -1;
                int scale = b != null ? b.getIntExtra(BatteryManager.EXTRA_SCALE, 100) : 100;
                pct = level >= 0 ? Math.round(level * 100f / scale) : 100;
            }
            float cyBatt = top + 26 * d;
            float battR = mRect.right - pad;
            mText.setTextSize(16 * d);
            mText.setColor(scaleAlpha(COLOR_POSITIVE, a));
            mText.setTextAlign(Paint.Align.RIGHT);
            c.drawText("%" + pct, battR, baseline(cyBatt), mText);
            mText.setTextAlign(Paint.Align.LEFT);

            drawBolt(c, battR - mText.measureText("%" + pct) - 14 * d, cyBatt, 16 * d, a);

            float sepY = top + 56 * d;
            mStroke.setColor(scaleAlpha(0x18FFFFFF, a));
            mStroke.setStrokeWidth(1 * d);
            c.drawLine(mRect.left + pad, sepY, mRect.right - pad, sepY, mStroke);

            float cardGap = 10 * d;
            float cardW = (mRect.width() - 2 * pad - cardGap) / 2f;
            float cardH = 44 * d;
            float cardY = sepY + 10 * d;

            RectF soundCard = new RectF(mRect.left + pad, cardY, mRect.left + pad + cardW, cardY + cardH);
            mGlyph.setColor(scaleAlpha(0x1EFFFFFF, a));
            c.drawRoundRect(soundCard, 14 * d, 14 * d, mGlyph);

            AudioManager am = (AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
            int ringer = (am != null) ? am.getRingerMode() : AudioManager.RINGER_MODE_NORMAL;
            String soundStr = (ringer == AudioManager.RINGER_MODE_SILENT) ? "Sessiz"
                    : (ringer == AudioManager.RINGER_MODE_VIBRATE) ? "Titreşim" : "Sesli";
            drawSpeaker(c, soundCard.left + 22 * d, soundCard.centerY(), 18 * d, a,
                    ringer == AudioManager.RINGER_MODE_SILENT ? 1f : 0f, 0.7f);
            mText.setTextSize(14 * d);
            mText.setColor(scaleAlpha(mTextColor, a));
            c.drawText(soundStr, soundCard.left + 40 * d, baseline(soundCard.centerY()), mText);

            RectF wifiCard = new RectF(soundCard.right + cardGap, cardY, soundCard.right + cardGap + cardW, cardY + cardH);
            c.drawRoundRect(wifiCard, 14 * d, 14 * d, mGlyph);

            WifiManager wm = (WifiManager) getContext().getSystemService(Context.WIFI_SERVICE);
            boolean wifiOn = (wm != null && wm.isWifiEnabled());
            String wifiStr = "Wi-Fi";
            if (wifiOn && wm.getConnectionInfo() != null) {
                String ssid = wm.getConnectionInfo().getSSID();
                if (ssid != null && !ssid.equals("<unknown ssid>")) {
                    wifiStr = ssid.replace("\"", "");
                } else {
                    wifiStr = "Bağlı";
                }
            } else if (!wifiOn) {
                wifiStr = "Kapalı";
            }
            drawSun(c, wifiCard.left + 22 * d, wifiCard.centerY(), 16 * d, a, wifiOn ? 0.8f : 0.2f);
            mText.setTextSize(14 * d);
            mText.setColor(scaleAlpha(wifiOn ? mAccent : mTextSecondary, a));
            c.drawText(ellipsize(wifiStr, cardW - 44 * d), wifiCard.left + 40 * d, baseline(wifiCard.centerY()), mText);
        }

        private void handleExpandedTap(float x, float y) {
            if (mC.kind == KIND_CALL) {
                float top = expandedContentTop(mRect.top);
                float btnY = mRect.bottom - 42 * d;
                if (y >= btnY - 26 * d && y <= btnY + 26 * d) {
                    float w = mRect.width();
                    float step = w / 4f;
                    int col = (int) ((x - mRect.left) / step);
                    switch (col) {
                        case 0:
                            toggleMicMute();
                            break;
                        case 1:
                            openDialer();
                            break;
                        case 2:
                            toggleSpeakerphone();
                            break;
                        case 3:
                        default:
                            endCall();
                            collapse();
                            break;
                    }
                } else {
                    collapse();
                }
            } else if (mC.kind == KIND_MEDIA && mC.title != null) {
                if (y > mRect.bottom - 56 * d) {
                    float rel = (x - mRect.left) / mRect.width();
                    transport(rel < 0.4f ? 0 : rel < 0.6f ? 1 : 3);
                } else {
                    collapse();
                }
            } else if (mC.live != null && (mC.kind == KIND_TIMER || mC.kind == KIND_REC || mC.kind == KIND_NAV)) {
                if (y > mRect.bottom - 56 * d) {
                    IslandController.this.openLive(mC.live);
                    collapse();
                } else {
                    collapse();
                }
            } else {
                float top = expandedContentTop(mRect.top);
                float sepY = top + 56 * d;
                float cardY = sepY + 10 * d;
                if (y >= cardY && y <= cardY + 48 * d) {
                    if (x < mRect.centerX()) {
                        toggleSoundProfile();
                    } else {
                        openWifiSettings();
                    }
                } else {
                    collapse();
                }
            }
        }

        private void toggleSoundProfile() {
            try {
                AudioManager am = (AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
                if (am == null) return;
                int mode = am.getRingerMode();
                int next = (mode == AudioManager.RINGER_MODE_NORMAL) ? AudioManager.RINGER_MODE_VIBRATE
                        : (mode == AudioManager.RINGER_MODE_VIBRATE) ? AudioManager.RINGER_MODE_SILENT
                        : AudioManager.RINGER_MODE_NORMAL;
                am.setRingerMode(next);
                invalidate();
            } catch (Exception ignored) {}
        }

        private void openWifiSettings() {
            try {
                Intent i = new Intent(Settings.ACTION_WIFI_SETTINGS);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                getContext().startActivity(i);
                collapse();
            } catch (Exception ignored) {}
        }

        // --------------------------------------------------------- stage drawing

        private String getCallDurationText(Content s) {
            if (s.live != null) return s.live.timeText();
            long ms = Math.max(0L, System.currentTimeMillis() - s.callStartMs);
            return android.text.format.DateUtils.formatElapsedTime(ms / 1000L);
        }

        private void drawCallCompact(Canvas c, Content s, int a) {
            float is = 22 * d;
            slots(is);
            float cy = mRect.centerY();
            mGlyph.setStyle(Paint.Style.FILL);
            mGlyph.setColor(scaleAlpha(COLOR_POSITIVE, a));
            c.drawCircle(mLeadX + is / 2f, cy, is / 2f, mGlyph);
            drawPhone(c, mLeadX + is / 2f, cy, 14 * d, a, false);

            String text = s.callerName != null ? s.callerName : "Arama";
            mText.setTextSize(13 * d);
            mText.setColor(scaleAlpha(mTextColor, a));
            c.drawText(ellipsize(text, mSpanR - mSpanL), mSpanL, baseline(cy), mText);
        }

        private void drawCallStage1(Canvas c, Content s, int a) {
            float cy = mRect.centerY();
            float is = 22 * d;
            float leadX = mRect.left + 10 * d;
            mGlyph.setStyle(Paint.Style.FILL);
            mGlyph.setColor(scaleAlpha(COLOR_POSITIVE, a));
            c.drawCircle(leadX + is / 2f, cy, is / 2f, mGlyph);
            drawPhone(c, leadX + is / 2f, cy, 13 * d, a, false);

            float hangX = mRect.right - 16 * d;
            mGlyph.setColor(scaleAlpha(0xFFE53935, a));
            c.drawCircle(hangX, cy, 12 * d, mGlyph);
            drawPhone(c, hangX, cy, 13 * d, a, true);

            float muteX = mRect.right - 44 * d;
            mGlyph.setColor(scaleAlpha(mMicMuted ? 0x66FF453A : 0x24FFFFFF, a));
            c.drawCircle(muteX, cy, 11 * d, mGlyph);
            drawMic(c, muteX, cy, 13 * d, a, mMicMuted);

            String caller = s.callerName != null ? s.callerName : "Arama";
            String duration = getCallDurationText(s);

            boolean hasCutoutGap = hasGap() && mCut.right > mRect.left && mCut.left < mRect.right;
            if (hasCutoutGap) {
                float textL = leadX + is + 6 * d;
                float textR = mCut.left - 4 * d;
                float textW = Math.max(0f, textR - textL);
                mText.setTextSize(12 * d);
                mText.setColor(scaleAlpha(mTextColor, a));
                c.drawText(ellipsize(caller, textW), textL, baseline(cy), mText);

                float durL = mCut.right + 4 * d;
                mText.setTextSize(11 * d);
                mText.setColor(scaleAlpha(COLOR_POSITIVE, a));
                mText.setFontFeatureSettings("tnum");
                c.drawText(duration, durL, baseline(cy), mText);
                mText.setFontFeatureSettings(null);
            } else {
                float textL = leadX + is + 8 * d;
                float textR = muteX - 16 * d;
                float textW = Math.max(0f, textR - textL);
                mText.setTextSize(12 * d);
                mText.setColor(scaleAlpha(mTextColor, a));
                float nameW = mText.measureText(caller);
                if (nameW + 46 * d < textW) {
                    c.drawText(caller, textL, baseline(cy), mText);
                    mText.setColor(scaleAlpha(COLOR_POSITIVE, a));
                    mText.setFontFeatureSettings("tnum");
                    c.drawText(duration, textL + nameW + 8 * d, baseline(cy), mText);
                    mText.setFontFeatureSettings(null);
                } else {
                    c.drawText(ellipsize(caller, textW), textL, baseline(cy), mText);
                }
            }
        }

        private void drawCallExpanded(Canvas c, Content s, int a) {
            float pad = 16 * d;
            float top = expandedContentTop(mRect.top);
            float avatarS = 46 * d;
            float avatarX = mRect.left + pad;
            float avatarY = top;

            mTmp.set(avatarX, avatarY, avatarX + avatarS, avatarY + avatarS);
            mClipPath.reset();
            LoxySquircle.addRect(mClipPath, mTmp, 14 * d, LoxySquircle.N_ICON);
            mGlyph.setStyle(Paint.Style.FILL);
            mGlyph.setColor(scaleAlpha(0x2830D158, a));
            c.drawPath(mClipPath, mGlyph);
            drawPhone(c, mTmp.centerX(), mTmp.centerY(), 22 * d, a, false);

            float tx = mTmp.right + 12 * d;
            float maxW = mRect.right - tx - pad;
            String caller = s.callerName != null ? s.callerName : "Ahmet Yılmaz";
            mText.setTextSize(18 * d);
            mText.setColor(scaleAlpha(mTextColor, a));
            c.drawText(ellipsize(caller, maxW), tx, top + 20 * d, mText);

            String dur = getCallDurationText(s);
            mText.setTextSize(13 * d);
            mText.setColor(scaleAlpha(COLOR_POSITIVE, a));
            mText.setFontFeatureSettings("tnum");
            c.drawText("Aktif Görüşme • " + dur, tx, top + 40 * d, mText);
            mText.setFontFeatureSettings(null);

            float sepY = top + 56 * d;
            mStroke.setColor(scaleAlpha(0x18FFFFFF, a));
            mStroke.setStrokeWidth(1 * d);
            c.drawLine(mRect.left + pad, sepY, mRect.right - pad, sepY, mStroke);

            float btnY = mRect.bottom - 42 * d;
            float w = mRect.width();
            float step = w / 4f;

            float c1 = mRect.left + step * 0.5f;
            drawRoundButton(c, c1, btnY, 18 * d, mMicMuted ? 0x66FF453A : 0x22FFFFFF, a);
            drawMic(c, c1, btnY, 18 * d, a, mMicMuted);
            drawButtonLabel(c, "Sessiz", c1, btnY + 26 * d, a);

            float c2 = mRect.left + step * 1.5f;
            drawRoundButton(c, c2, btnY, 18 * d, 0x22FFFFFF, a);
            drawKeypadIcon(c, c2, btnY, 16 * d, a);
            drawButtonLabel(c, "Tuşlar", c2, btnY + 26 * d, a);

            float c3 = mRect.left + step * 2.5f;
            drawRoundButton(c, c3, btnY, 18 * d, 0x22FFFFFF, a);
            drawSpeaker(c, c3, btnY, 18 * d, a, 0f, 0.8f);
            drawButtonLabel(c, "Hoparlör", c3, btnY + 26 * d, a);

            float c4 = mRect.left + step * 3.5f;
            drawRoundButton(c, c4, btnY, 19 * d, 0xFFE53935, a);
            drawPhone(c, c4, btnY, 18 * d, a, true);
            drawButtonLabel(c, "Sonlandır", c4, btnY + 26 * d, a);
        }

        private void drawMediaStage1(Canvas c, Content s, int a) {
            float cy = mRect.centerY();
            float as = 24 * d;
            float leadX = mRect.left + 14 * d;
            mArtRect.set(leadX, cy - as / 2f, leadX + as, cy + as / 2f);
            drawArt(c, s.art, mArtRect, 6 * d, a);

            float playX = mRect.right - 18 * d;
            mGlyph.setStyle(Paint.Style.FILL);
            mGlyph.setColor(scaleAlpha(0x28FFFFFF, a));
            c.drawCircle(playX, cy, 13 * d, mGlyph);
            drawTransport(c, s.playing ? 2 : 1, playX, cy, 14 * d, a);

            float eqX = playX - 20 * d;
            drawEqualizer(c, eqX, cy, s.playing, a);

            String title = s.title != null ? s.title : "Medya";
            boolean hasCutoutGap = hasGap() && mCut.right > mRect.left && mCut.left < mRect.right;
            if (hasCutoutGap) {
                float textL = leadX + as + 6 * d;
                float textR = mCut.left - 4 * d;
                float textW = Math.max(0f, textR - textL);
                mText.setTextSize(12 * d);
                mText.setColor(scaleAlpha(mTextColor, a));
                c.drawText(ellipsize(title, textW), textL, baseline(cy), mText);
            } else {
                float textL = leadX + as + 8 * d;
                float textR = eqX - 12 * d;
                float textW = Math.max(0f, textR - textL);
                mText.setTextSize(12 * d);
                mText.setColor(scaleAlpha(mTextColor, a));
                c.drawText(ellipsize(title, textW), textL, baseline(cy), mText);
            }
        }

        private void drawLiveStage1(Canvas c, Content s, int a) {
            LiveActivity live = s.live;
            if (live == null) return;
            float cy = mRect.centerY();
            float is = 22 * d;
            float leadX = mRect.left + 14 * d;
            if (s.kind == KIND_REC) {
                float pulse = Math.max(0.35f, Math.min(1.4f, mPulse.value()));
                mGlyph.setStyle(Paint.Style.FILL);
                mGlyph.setColor(scaleAlpha(COLOR_RECORD, Math.round(a * Math.min(1f, 0.55f + 0.45f * pulse))));
                c.drawCircle(leadX + is / 2f, cy, 6 * d * pulse, mGlyph);
            } else {
                drawIcon(c, live, leadX, cy - is / 2f, is, a);
            }

            String timeStr = live.timeText();
            mText.setTextSize(14 * d);
            mText.setFontFeatureSettings("tnum");
            mText.setColor(scaleAlpha(mAccent, a));
            mText.setTextAlign(Paint.Align.RIGHT);
            float timeR = mRect.right - 14 * d;
            c.drawText(timeStr, timeR, baseline(cy), mText);
            mText.setTextAlign(Paint.Align.LEFT);
            mText.setFontFeatureSettings(null);

            float textL = leadX + is + 8 * d;
            float maxW = timeR - mText.measureText(timeStr) - 10 * d - textL;
            if (maxW > 10 * d) {
                String title = live.text != null ? live.text.toString() : (live.pkg != null ? live.pkg : "Canlı");
                mText.setTextSize(13 * d);
                mText.setColor(scaleAlpha(mTextColor, a));
                c.drawText(ellipsize(title, maxW), textL, baseline(cy), mText);
            }
        }

        private void drawIdleStage1(Canvas c, int a) {
            float cy = mRect.centerY();
            float pad = 6 * d;
            float chipH = 24 * d;
            float chipY = cy - chipH / 2f;
            mGlyph.setStyle(Paint.Style.FILL);

            boolean hasCutoutGap = hasGap() && mCut.right > mRect.left && mCut.left < mRect.right;
            float c1Left, c1W, c2Left, c2W, c3Left, c3W;

            if (hasCutoutGap) {
                float gapL = mCut.left - 4 * d;
                float gapR = mCut.right + 4 * d;
                c1Left = mRect.left + pad;
                c1W = Math.max(20 * d, gapL - c1Left);

                float rightAvail = (mRect.right - pad) - gapR;
                float gap = 4 * d;
                c2Left = gapR;
                c2W = Math.max(20 * d, (rightAvail - gap) * 0.48f);
                c3Left = c2Left + c2W + gap;
                c3W = Math.max(20 * d, (mRect.right - pad) - c3Left);
            } else {
                float availW = mRect.width() - 2 * pad;
                float gap = 4 * d;
                float chipW = (availW - 2 * gap) / 3f;
                c1Left = mRect.left + pad;
                c1W = chipW;
                c2Left = c1Left + chipW + gap;
                c2W = chipW;
                c3Left = c2Left + chipW + gap;
                c3W = chipW;
            }

            // Chip 1: Wi-Fi
            mTmp.set(c1Left, chipY, c1Left + c1W, chipY + chipH);
            mGlyph.setColor(scaleAlpha(0x22FFFFFF, a));
            c.drawRoundRect(mTmp, 12 * d, 12 * d, mGlyph);

            WifiManager wm = (WifiManager) getContext().getSystemService(Context.WIFI_SERVICE);
            boolean wifiOn = (wm != null && wm.isWifiEnabled());
            drawWifi(c, c1Left + 10 * d, cy, 13 * d, a);
            mText.setTextSize(10.5f * d);
            mText.setColor(scaleAlpha(wifiOn ? mAccent : mTextSecondary, a));
            c.drawText(wifiOn ? "Wi-Fi" : "Kapalı", c1Left + 19 * d, baseline(cy), mText);

            // Chip 2: Sound Profile
            mTmp.set(c2Left, chipY, c2Left + c2W, chipY + chipH);
            mGlyph.setColor(scaleAlpha(0x22FFFFFF, a));
            c.drawRoundRect(mTmp, 12 * d, 12 * d, mGlyph);

            AudioManager am = (AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
            int ringer = (am != null) ? am.getRingerMode() : AudioManager.RINGER_MODE_NORMAL;
            String soundStr = (ringer == AudioManager.RINGER_MODE_SILENT) ? "Sessiz"
                    : (ringer == AudioManager.RINGER_MODE_VIBRATE) ? "Titret" : "Sesli";
            drawSpeaker(c, c2Left + 10 * d, cy, 13 * d, a,
                    ringer == AudioManager.RINGER_MODE_SILENT ? 1f : 0f, 0.7f);
            mText.setTextSize(10.5f * d);
            mText.setColor(scaleAlpha(mTextColor, a));
            if (c2W > 34 * d) {
                c.drawText(soundStr, c2Left + 18 * d, baseline(cy), mText);
            }

            // Chip 3: Battery
            mTmp.set(c3Left, chipY, c3Left + c3W, chipY + chipH);
            mGlyph.setColor(scaleAlpha(0x22FFFFFF, a));
            c.drawRoundRect(mTmp, 12 * d, 12 * d, mGlyph);

            int pct = mChargePct;
            if (pct < 0) {
                Intent b = getContext().registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                int level = b != null ? b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) : -1;
                int scale = b != null ? b.getIntExtra(BatteryManager.EXTRA_SCALE, 100) : 100;
                pct = level >= 0 ? Math.round(level * 100f / scale) : 100;
            }
            drawBolt(c, c3Left + 8 * d, cy, 12 * d, a);
            mText.setTextSize(10.5f * d);
            mText.setColor(scaleAlpha(COLOR_POSITIVE, a));
            c.drawText("%" + pct, c3Left + 16 * d, baseline(cy), mText);
        }

        private void drawRoundButton(Canvas c, float cx, float cy, float r, int color, int a) {
            mGlyph.setStyle(Paint.Style.FILL);
            mGlyph.setColor(scaleAlpha(color, a));
            c.drawCircle(cx, cy, r, mGlyph);
        }

        private void drawButtonLabel(Canvas c, String text, float cx, float y, int a) {
            mText.setTextSize(11 * d);
            mText.setColor(scaleAlpha(mTextSecondary, a));
            mText.setTextAlign(Paint.Align.CENTER);
            c.drawText(text, cx, y, mText);
            mText.setTextAlign(Paint.Align.LEFT);
        }

        private void drawKeypadIcon(Canvas c, float cx, float cy, float s, int a) {
            if (a <= 2) return;
            float u = s / 16f;
            mGlyph.setStyle(Paint.Style.FILL);
            mGlyph.setColor(scaleAlpha(mTextColor, a));
            for (int row = -1; row <= 1; row++) {
                for (int col = -1; col <= 1; col++) {
                    c.drawCircle(cx + col * 4.5f * u, cy + row * 4.5f * u, 1.2f * u, mGlyph);
                }
            }
        }

        private void drawPhone(Canvas c, float cx, float cy, float s, int a, boolean hangup) {
            if (a <= 2) return;
            float u = s / 16f;
            mStroke.setStyle(Paint.Style.STROKE);
            mStroke.setStrokeCap(Paint.Cap.ROUND);
            mStroke.setStrokeWidth(3.4f * u);
            mStroke.setColor(scaleAlpha(Color.WHITE, a));
            Path p = mGlyphPath;
            p.reset();
            if (hangup) {
                p.moveTo(cx - 5.5f * u, cy + 2.5f * u);
                p.quadTo(cx, cy - 3.5f * u, cx + 5.5f * u, cy + 2.5f * u);
            } else {
                p.moveTo(cx - 4.5f * u, cy - 4.5f * u);
                p.quadTo(cx - 0.5f * u, cy, cx + 4.5f * u, cy + 4.5f * u);
            }
            c.drawPath(p, mStroke);
        }

        private void drawMic(Canvas c, float cx, float cy, float s, int a, boolean muted) {
            if (a <= 2) return;
            float u = s / 16f;
            mGlyph.setStyle(Paint.Style.FILL);
            mGlyph.setColor(scaleAlpha(Color.WHITE, a));
            mTmp.set(cx - 2.5f * u, cy - 5.5f * u, cx + 2.5f * u, cy + 1.5f * u);
            c.drawRoundRect(mTmp, 2.5f * u, 2.5f * u, mGlyph);
            mStroke.setStyle(Paint.Style.STROKE);
            mStroke.setStrokeCap(Paint.Cap.ROUND);
            mStroke.setStrokeWidth(1.5f * u);
            mStroke.setColor(scaleAlpha(Color.WHITE, a));
            mTmp.set(cx - 4.5f * u, cy - 3f * u, cx + 4.5f * u, cy + 3.5f * u);
            c.drawArc(mTmp, 0f, 180f, false, mStroke);
            c.drawLine(cx, cy + 3.5f * u, cx, cy + 6.5f * u, mStroke);
            c.drawLine(cx - 3.5f * u, cy + 6.5f * u, cx + 3.5f * u, cy + 6.5f * u, mStroke);
            if (muted) {
                mStroke.setStrokeWidth(1.8f * u);
                mStroke.setColor(scaleAlpha(COLOR_RECORD, a));
                c.drawLine(cx - 5f * u, cy - 6f * u, cx + 5f * u, cy + 6f * u, mStroke);
            }
        }

        private void drawWifi(Canvas c, float cx, float cy, float s, int a) {
            if (a <= 2) return;
            float u = s / 16f;
            mStroke.setStyle(Paint.Style.STROKE);
            mStroke.setStrokeCap(Paint.Cap.ROUND);
            mStroke.setStrokeWidth(1.5f * u);
            mStroke.setColor(scaleAlpha(mTextColor, a));
            mGlyph.setStyle(Paint.Style.FILL);
            mGlyph.setColor(scaleAlpha(mTextColor, a));
            c.drawCircle(cx, cy + 4f * u, 1.4f * u, mGlyph);
            mTmp.set(cx - 4.5f * u, cy - 1f * u, cx + 4.5f * u, cy + 8f * u);
            c.drawArc(mTmp, 225f, 90f, false, mStroke);
            mTmp.set(cx - 7.5f * u, cy - 4f * u, cx + 7.5f * u, cy + 11f * u);
            c.drawArc(mTmp, 225f, 90f, false, mStroke);
        }

        private void openDialer() {
            try {
                Intent i = new Intent(Intent.ACTION_DIAL);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                getContext().startActivity(i);
                collapse();
            } catch (Exception ignored) {}
        }

        private void toggleSpeakerphone() {
            try {
                AudioManager am = (AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
                if (am != null) {
                    boolean on = !am.isSpeakerphoneOn();
                    am.setSpeakerphoneOn(on);
                    invalidate();
                }
            } catch (Exception ignored) {}
        }

        private void openBatterySettings() {
            try {
                Intent i = new Intent(Intent.ACTION_POWER_USAGE_SUMMARY);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                getContext().startActivity(i);
                collapse();
            } catch (Exception ignored) {}
        }

        void expandToHalf() {
            if (mStage == STAGE_HALF) return;
            Log.d(TAG, "expandToHalf() capsule");
            mStage = STAGE_HALF;
            mHandler.removeCallbacks(mAutoCollapseHalf);
            retarget();
            requestLayout();
        }

        void expandToFull() {
            if (mStage == STAGE_FULL) return;
            Log.d(TAG, "expandToFull() capsule");
            mStage = STAGE_FULL;
            mHandler.removeCallbacks(mAutoCollapseHalf);
            retarget();
            requestLayout();
        }

        void collapse() {
            if (mStage == STAGE_IDLE) return;
            Log.d(TAG, "collapse() capsule");
            mStage = STAGE_IDLE;
            mHandler.removeCallbacks(mAutoCollapseHalf);
            retarget();
            requestLayout();
        }

        // ---------------------------------------------------------------- touch

        private float mTouchDownX;
        private float mTouchDownY;
        private boolean mSwiped;

        private boolean handleStage1Tap(float x, float y) {
            float cy = mRect.centerY();
            if (mC.kind == KIND_CALL) {
                float hangX = mRect.right - 16 * d;
                if (Math.hypot(x - hangX, y - cy) <= 18 * d) {
                    endCall();
                    collapse();
                    return true;
                }
                float muteX = mRect.right - 44 * d;
                if (Math.hypot(x - muteX, y - cy) <= 16 * d) {
                    toggleMicMute();
                    return true;
                }
                return false;
            } else if (mC.kind == KIND_MEDIA && mC.title != null) {
                float playX = mRect.right - 16 * d;
                if (Math.hypot(x - playX, y - cy) <= 18 * d) {
                    transport(1);
                    return true;
                }
                return false;
            }
            return false;
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            int action = e.getActionMasked();
            float x = e.getX();
            float y = e.getY();
            Log.d(TAG, "onTouch: act=" + action + " (" + (int)x + "," + (int)y + ") stage=" + mStage + " rect=" + mRect);

            if (action == MotionEvent.ACTION_OUTSIDE) {
                if (mStage > STAGE_IDLE) collapse();
                return true;
            }

            if (!mRect.contains(x, y) && mStage == STAGE_IDLE) {
                return false;
            }

            switch (action) {
                case MotionEvent.ACTION_DOWN:
                    mTouchDownX = x;
                    mTouchDownY = y;
                    mSwiped = false;
                    return true;

                case MotionEvent.ACTION_MOVE:
                    float dy = y - mTouchDownY;
                    if (mStage > STAGE_IDLE && dy < -16 * d) {
                        mSwiped = true;
                        collapse();
                        return true;
                    }
                    if (dy > 18 * d && mStage < STAGE_FULL) {
                        mSwiped = true;
                        expandToFull();
                        return true;
                    }
                    return true;

                case MotionEvent.ACTION_UP:
                    if (mSwiped) {
                        mSwiped = false;
                        return true;
                    }
                    if (mStage > STAGE_IDLE && (y - mTouchDownY < -14 * d)) {
                        collapse();
                        return true;
                    }
                    if (!mRect.contains(x, y)) {
                        if (mStage > STAGE_IDLE) {
                            collapse();
                            return true;
                        }
                        return false;
                    }
                    if (mStage == STAGE_IDLE) {
                        expandToHalf();
                        return true;
                    } else if (mStage == STAGE_HALF) {
                        boolean handled = handleStage1Tap(x, y);
                        if (!handled) {
                            expandToFull();
                        }
                        return true;
                    } else { // STAGE_FULL
                        handleExpandedTap(x, y);
                        return true;
                    }
            }
            return true;
        }
    }
}
