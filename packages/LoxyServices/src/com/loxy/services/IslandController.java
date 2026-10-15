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
        // level
        boolean brightness;
        float level;
        boolean muted;
        // recording / timer / navigation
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
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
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

    private boolean fillMedia(Content c) {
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
        private boolean mExpanded;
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
            if (mC.kind != KIND_NONE && mRect.width() > 2) {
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
            if (c.kind != KIND_MEDIA) mExpanded = false;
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
            retarget();
            invalidate();
        }

        long nextTickDelay() {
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

        /** Top of a capsule of height {@code h}; the island stays centred on the camera. */
        private float capsuleTop(float h) {
            String s = shape();
            if ("nowbar".equals(s) || "notch".equals(s)) return 0f; // wings: flush with the edge
            if (hasGap()) {
                return Math.max(0f, mCut.centerY() - Math.min(h, compactHeight()) / 2f);
            }
            return 6 * d;
        }

        private float expandedContentTop(float top) {
            float t = top + 14 * d;
            if (hasGap() && mCut.bottom > top) t = Math.max(t, mCut.bottom + 6 * d);
            return t;
        }

        /** Compact pill width (dp) without a camera gap. */
        private float pillWidth(int kind) {
            switch (kind) {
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
            if (kind == KIND_NONE) {
                // Idle: the island hugs the camera; pill / wings / now bar disappear.
                if ("island".equals(shape()) && !mCut.isEmpty()) {
                    w = mCut.width() + 10 * d;
                    h = mCut.height() + 10 * d;
                } else {
                    w = 0;
                    h = 0;
                }
            } else if (kind == KIND_MEDIA && mExpanded) {
                float t0 = capsuleTop(compactHeight());
                w = sw - 24 * d;
                h = 150 * d + (expandedContentTop(t0) - (t0 + 14 * d));
            } else {
                h = compactHeight();
                w = hasGap() ? mCut.width() + 12 * d + 2 * sideWidth(kind) * d
                        : pillWidth(kind) * d;
                w = Math.min(w, sw - 16 * d);
            }
            boolean grows = h > mTargetH;
            mTargetW = w;
            mTargetH = h;
            mWidth.animateTo(w);
            mHeight.animateTo(h);
            // The window is sized for the larger of now / target (see onMeasure): grow it once
            // up front, shrink it once the springs settle.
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
            setMeasuredDimension(MeasureSpec.getSize(wSpec),
                    Math.max(1, (int) Math.ceil(bottom) + extra));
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
            mFill.setColor(spec == null || spec.material == LoxyMaterial.OPAQUE ? Color.BLACK
                    : Color.argb(Math.max(140, spec.fillAlpha), 12, 12, 14));
            float radius = Math.min(h / 2f, LoxyDesign.RADIUS_XL * d);
            mTmp.set(mRect);
            // Notch wings: the top corners sit above the screen edge so the capsule merges
            // with the notch; only the lower corners are rounded.
            if ("notch".equals(shape())) mTmp.top -= radius;
            mPath.reset();
            LoxySquircle.addRect(mPath, mTmp, radius, LoxySquircle.N_ICON);
            c.drawPath(mPath, mFill);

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
                    if (mExpanded && mC.kind == KIND_MEDIA) {
                        drawMediaExpanded(c, s, a);
                    } else {
                        drawMediaCompact(c, s, a);
                    }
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

        // ---------------------------------------------------------------- touch

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (mC.kind == KIND_NONE || !mRect.contains(e.getX(), e.getY())) return false;
            if (e.getActionMasked() != MotionEvent.ACTION_UP) return true;
            switch (mC.kind) {
                case KIND_MEDIA:
                    if (mExpanded && e.getY() > mRect.bottom - 56 * d) {
                        float rel = (e.getX() - mRect.left) / mRect.width();
                        transport(rel < 0.4f ? 0 : rel < 0.6f ? 1 : 2);
                    } else {
                        mExpanded = !mExpanded;
                        retarget();
                    }
                    break;
                case KIND_REC:
                case KIND_TIMER:
                case KIND_NAV:
                    openLive(mC.live);
                    break;
                default:
                    break;
            }
            return true;
        }
    }
}
