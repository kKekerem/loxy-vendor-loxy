/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.app.Notification;
import android.app.PendingIntent;
import android.bluetooth.BluetoothA2dp;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHeadset;
import android.bluetooth.BluetoothLeAudio;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.Picture;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Region;
import android.graphics.drawable.Drawable;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Handler;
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
import android.view.DragAndDropPermissions;
import android.view.DragEvent;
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
import android.widget.ImageView;

import com.loxy.common.LoxyDesign;
import com.loxy.common.LoxyHaptics;
import com.loxy.common.LoxyKeys;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySprings;
import com.loxy.common.LoxySquircle;
import com.loxy.drawing.island.IslandBody;
import com.loxy.parca.ParcaSembol;
import com.loxy.common.LoxyColors;

import java.util.ArrayList;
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
 *         leading / trailing indicator (call time, timer, recording dot, artwork, an app's
 *         progress ring...). With two activities and loxy_island_split on, the second one
 *         sits next to it as a small bubble; a sideways swipe swaps them, a tap on the bubble
 *         opens it.
 *  HALF - first tap (or a swipe down): about a third wider, a summary of what is active with its
 *         simplest controls; with nothing active, the phone's basic toggles.
 *  FULL - second tap or a swipe down on the half capsule: the full controls of that activity;
 *         with nothing active, the toggles plus brightness and media volume sliders.
 * A tap outside, a swipe up or back collapses one stage at a time. Every size, shape and
 * content change is spring driven (LoxySpringValue) and interruptible.
 *
 * Everything shown is real: calls from Telecom (IslandCallService) or a call notification,
 * media from the active MediaSession, every app's live activities from its notifications
 * (LiveActivityListener: Live Updates, ProgressStyle, ongoing / foreground service, timers,
 * navigation, recording, alarms), short alerts from system broadcasts (charging, low battery,
 * Bluetooth audio connected, ringer mode) and volume / brightness levels from SystemUI's
 * bridge. loxy_island_apps decides per app: show, compact only, or hide. Controls are
 * Material 3 components (IslandPanel) on the One UI extra dark theme; the app's own colour
 * (notification colour or icon colour) tints its progress and accents.
 */
final class IslandController implements LiveActivityListener.Callback,
        IslandCallService.Listener, IslandControls.Listener, IslandPanel.Host {
    private static final String TAG = "LoxyIsland";

    // Contract with SystemUI's LoxyIslandBridge (keep in sync).
    static final String ACTION_LEVEL = "com.loxy.services.action.ISLAND_LEVEL";
    static final String ACTION_YIELD = "com.loxy.services.action.ISLAND_YIELD";
    static final String ACTION_COPIED = "com.loxy.services.action.ISLAND_COPIED";
    static final String EXTRA_KIND = "kind";
    static final String EXTRA_LEVEL = "level";
    static final String EXTRA_STREAM = "stream";
    static final String EXTRA_MUTED = "muted";
    /** Only SystemUI holds it, so nothing else can drive the level bar. */
    private static final String LEVEL_SENDER_PERMISSION = "android.permission.STATUS_BAR_SERVICE";
    /** The level bar gives the capsule back to the previous content after this idle time. */
    private static final long LEVEL_IDLE_MS = 1500;
    private static final long CHARGE_SHOW_MS = 2600;
    private static final long BATTERY_LOW_SHOW_MS = 6000;
    private static final long CHARGED_SHOW_MS = 3600;
    /** The second time an emptying battery is said; the first is Android's own low battery level. */
    private static final int BATTERY_VERY_LOW = 10;
    private static final long BT_SHOW_MS = 3500;
    private static final long RINGER_SHOW_MS = 2000;
    private static final long STATE_SHOW_MS = 2000;

    /** Capsule contents (identifiers; the order of the activities is their priority). */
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
    /** Any app's live activity (generic template). */
    static final int KIND_GENERIC = 9;
    /** A ringing alarm (DeskClock or any app's full screen "alarm" notification). */
    static final int KIND_ALARM = 10;
    /** Short alerts (idle capsule only, they expire). */
    static final int KIND_BT = 11;
    static final int KIND_RINGER = 12;
    static final int KIND_BATTERY_LOW = 13;
    /** Cove connected to the PC (item 185): a short alert. */
    static final int KIND_COVE = 14;
    /** The phone's own states ({@link IslandStates}): two that last, and one that was just switched. */
    static final int KIND_TORCH = 15;
    static final int KIND_HOTSPOT = 16;
    static final int KIND_STATE = 17;
    /** Taken off the charger: how much went in. */
    static final int KIND_CHARGED = 18;

    static final int STAGE_IDLE = 0;
    static final int STAGE_HALF = 1;
    static final int STAGE_FULL = 2;

    /** Priority of the media session among the live activities (LiveActivity#priority). */
    private static final int MEDIA_PRIORITY = 30;
    private static final int CALL_PRIORITY = 100;

    // Geometry (dp).
    /** Each side of the camera in the plain idle capsule; pill width without a camera. */
    private static final float BARE_SIDE = 36f;
    private static final float BARE_PILL = 96f;
    /** Each side of the camera with an indicator; pill width without a camera. */
    private static final float COMPACT_SIDE = 70f;
    private static final float COMPACT_PILL = 172f;
    /** Levels and short alerts; the status bar's icons beside the capsule stay free. */
    private static final float LEVEL_SIDE = 80f;
    private static final float LEVEL_PILL = 220f;
    /** The half stage is this much wider than the compact capsule (+32 %). */
    /** Compact capsule with content: never shorter than this, so icons and text fit. */
    private static final float COMPACT_MIN_HEIGHT = 32f;
    /** Touch down on the capsule: it gives a little (Apple-like), then springs back. */
    private static final float PRESS_SCALE = 0.95f;
    private static final float[] PRESS_SPRING = {1500f, 0.6f};
    private static final float HALF_SCALE = 1.32f;
    /** How long the island shows a new notification ("Adadan" style). */
    private static final long NOTIFICATION_SHOW_MS = 4500;
    private static final float HALF_HEIGHT = 48f;
    private static final float FULL_MARGIN = 10f;
    private static final float FULL_MAX_WIDTH = 480f;
    private static final float FULL_MIN_HEIGHT = 96f;
    private static final float FULL_RADIUS = LoxyDesign.RADIUS_XL;
    private static final float EDGE = 6f;
    private static final float GAP_PAD = 6f;
    private static final float SWIPE = 22f;
    private static final float NOWBAR_BOTTOM = 30f;
    /** Split capsule: space between the capsule and the second activity's bubble. */
    private static final float BUBBLE_GAP = 6f;

    /** {stiffness, damping ratio}: content fade / scale in. */
    private static final float[] REVEAL_SPRING = {320f, 0.9f};
    /** The content before it leaves quicker than the new one comes. */
    private static final float[] LEAVE_SPRING = {900f, 1f};

    /** What the capsule shows; built by {@link #buildContent(int)} from system state only. */
    static final class Content {
        int kind = KIND_NONE;
        /** Identity of an activity: "call", "media" or the notification key; null otherwise. */
        String id;
        int priority;
        /** The app's colour for the dark capsule; 0 = use the accent. */
        int color;
        /** loxy_island_apps "compact": a tap opens the app instead of the half stage. */
        boolean compactOnly;
        /** Split capsule: the second activity (idle stage only). */
        Content second;
        // a state of the phone: its symbol (ParcaSembol), its name, what is said beside the camera and under the name
        int sign;
        CharSequence name;
        CharSequence word;
        CharSequence more;
        boolean on;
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
        // charging / low battery
        int chargePct;
        /** What the battery had when it was plugged in. */
        int chargeFrom;
        /** The battery has just become full. */
        boolean chargeFull;
        /** The battery saver is off, a tap switches it on. */
        boolean offerSaver;
        // level
        boolean brightness;
        float level;
        boolean muted;
        // Bluetooth audio device connected
        String btAddress;
        CharSequence btName;
        int btBattery = -1;
        // ringer mode
        int ringerMode;
        /** The mode before: the line across the bell is taken back only where there was one. */
        int ringerWas;
        // recording / timer / navigation / call notification / generic / alarm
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
    private int mMediaColor;
    private IslandControls mControls;
    private IslandStates mStates;
    private String mMode = "auto";
    private boolean mSplit = true;
    /** The activity the user put in the main capsule (sideways swipe / bubble tap). */
    private String mPinnedId;
    /** The activity an open stage shows; it stays there until it ends or the capsule closes. */
    private String mOpenId;
    private Content mAlert;
    private boolean mLevelActive;
    private boolean mLevelBrightness;
    private float mLevel;
    private boolean mLevelMuted;
    private int mPublishedVisible = -1;
    private String mPublishedRoom;
    private int mPublishedUser = UserHandle.USER_NULL;

    private final Runnable mClearLevel = () -> {
        mLevelActive = false;
        update();
    };
    private final Runnable mClearAlert = () -> {
        mAlert = null;
        update();
    };

    // ------------------------------------------------------------------ Cove drop (item 220)
    /** The capsule grows this much while something is held over it to drop on the PC. */
    private static final float DROP_SCALE = 1.1f;
    /** Longest the PC alert stays while a drag goes on (it ends with the drag). */
    private static final long DROP_ALERT_MS = 60_000L;
    /** The PC alert was shown for the drag in progress. */
    private boolean mDropAlert;

    /**
     * Item 220 (16 Dec): the island is a system-wide drop target for Cove. Anything an app drags globally
     * (a photo, a file, selected text) and drops on the capsule goes to the PC through Cove's own share
     * screen; the transfer then shows in the island (loxy.cove.aktarim_*). A target only while Cove is
     * really connected: otherwise the drag does not see the island at all.
     */
    private boolean onCoveDrag(IslandView v, DragEvent e) {
        switch (e.getAction()) {
            case DragEvent.ACTION_DRAG_STARTED: {
                if (!LiveActivityListener.coveConnected()) return false;
                // Settings > Bağlı cihazlar > Cove > "Adaya bırakınca gönder" (item 222)
                if (LoxyKeys.getInt(mResolver, "loxy_cove_ada", 1) == 0) return false;
                ClipDescription cd = e.getClipDescription();
                if (cd == null || cd.getMimeTypeCount() == 0) return false;
                Content a = new Content();
                a.kind = KIND_COVE;
                a.btName = LiveActivityListener.covePc();
                a.btBattery = -1;
                mDropAlert = true;
                showAlert(a, DROP_ALERT_MS);
                return true;
            }
            case DragEvent.ACTION_DRAG_ENTERED:
                v.dropHover(true);
                v.performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK);
                return true;
            case DragEvent.ACTION_DRAG_EXITED:
                v.dropHover(false);
                return true;
            case DragEvent.ACTION_DROP: {
                v.dropHover(false);
                boolean ok = sendToCove(e);
                v.performHapticFeedback(ok ? HapticFeedbackConstants.CONFIRM
                        : HapticFeedbackConstants.REJECT);
                return ok;
            }
            case DragEvent.ACTION_DRAG_ENDED:
                v.dropHover(false);
                if (mDropAlert) {
                    mDropAlert = false;
                    if (mAlert != null && mAlert.kind == KIND_COVE) {
                        mHandler.removeCallbacks(mClearAlert);
                        mClearAlert.run();
                    }
                }
                return true;
            default:
                return true;
        }
    }

    /** Hands the dropped items to Cove's share screen; false when there was nothing it can send. */
    private boolean sendToCove(DragEvent e) {
        ClipData clip = e.getClipData();
        if (clip == null || clip.getItemCount() == 0) return false;
        // the source app's read grant, taken for this process (kept by CoveDropProvider while Cove reads)
        DragAndDropPermissions perms = DragAndDropPermissions.obtain(e);
        if (perms != null && !perms.takeTransient()) perms = null;
        ArrayList<Uri> uris = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        String type = null;
        for (int i = 0; i < clip.getItemCount(); i++) {
            ClipData.Item it = clip.getItemAt(i);
            Uri u = it.getUri();
            if (u != null && ContentResolver.SCHEME_CONTENT.equals(u.getScheme())) {
                Uri via = CoveDropProvider.register(mContext, u);
                if (via != null) {
                    uris.add(via);
                    if (type == null) type = mContext.getContentResolver().getType(u);
                }
                continue;
            }
            CharSequence t = it.getText();
            if (TextUtils.isEmpty(t) && u != null) t = u.toString();
            if (!TextUtils.isEmpty(t)) {
                if (text.length() > 0) text.append('\n');
                text.append(t);
            }
        }
        if (uris.isEmpty()) {
            if (perms != null) perms.release();
            if (text.length() == 0) return false;
        } else {
            CoveDropProvider.hold(perms);
        }
        Intent send;
        if (uris.isEmpty()) {
            send = new Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, text.toString());
        } else if (uris.size() == 1) {
            send = new Intent(Intent.ACTION_SEND).setType(type != null ? type : "*/*")
                    .putExtra(Intent.EXTRA_STREAM, uris.get(0));
        } else {
            send = new Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*")
                    .putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        }
        send.setComponent(new ComponentName(CoveDropProvider.COVE,
                "com.cove.bridge.ui.ShareToPcActivity"));
        // a drop on the island means the computer; Cove believes that only when it sees who asks
        send.putExtra("com.cove.bridge.TO_PC", true);
        send.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            mContext.startActivityAsUser(send,
                    android.app.ActivityOptions.makeBasic().setShareIdentityEnabled(true).toBundle(), UserHandle.CURRENT);
            return true;
        } catch (RuntimeException ex) {
            Log.w(TAG, "Cove did not take the drop", ex);
            return false;
        }
    }

    /** A new notification shown by the open island ("Adadan" style), see [showNotification]. */
    private Content mTransient;
    private final Runnable mEndTransient = () -> {
        if (mTransient == null) return;
        mTransient = null;
        IslandView v = mView;
        if (v != null && v.getStage() == STAGE_HALF) {
            v.collapseFromTransient();
        } else {
            update();
        }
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
        mStates = new IslandStates(mContext, mHandler, mControls, new IslandStates.Listener() {
            @Override
            public void onStatesChanged() {
                update();
            }

            @Override
            public void onSwitched(Content what) {
                IslandView v = mView;
                // The open capsule's own buttons show it; charging and an empty battery switch the saver themselves.
                if (v != null && v.getStage() != STAGE_IDLE) return;
                if (mAlert != null && mAlert.kind != KIND_STATE) return;
                showAlert(what, STATE_SHOW_MS);
            }
        });
        try {
            mStates.start();
        } catch (RuntimeException e) {
            Log.w(TAG, "States of the phone unavailable", e);
        }
        mResolver.registerContentObserver(LoxyKeys.uri(LoxyKeys.ISLAND_MODE), false,
                new ContentObserver(mHandler) {
                    @Override
                    public void onChange(boolean selfChange) {
                        rebuild();
                    }
                }, UserHandle.USER_ALL);
        mSplit = LoxyKeys.getBool(mResolver, LoxyKeys.ISLAND_SPLIT, true);
        mResolver.registerContentObserver(LoxyKeys.uri(LoxyKeys.ISLAND_SPLIT), false,
                new ContentObserver(mHandler) {
                    @Override
                    public void onChange(boolean selfChange) {
                        mSplit = LoxyKeys.getBool(mResolver, LoxyKeys.ISLAND_SPLIT, true);
                        update();
                    }
                }, UserHandle.USER_ALL);
        // Per-app capsule modes also apply to the media session.
        IslandRules.get(mContext).addListener(this::update);
        // The user's own island controls: rebuild the capsule with them.
        mResolver.registerContentObserver(Settings.Secure.getUriFor(IslandShortcuts.KEY), false,
                new ContentObserver(mHandler) {
                    @Override
                    public void onChange(boolean selfChange) {
                        rebuild();
                    }
                }, UserHandle.USER_ALL);
        // Settings > Loxy UI > Notifications and panels > Island: what the island shows.
        ContentObserver showObserver = new ContentObserver(mHandler) {
            @Override
            public void onChange(boolean selfChange) {
                update();
            }
        };
        for (String type : ISLAND_SHOW_TYPES) {
            mResolver.registerContentObserver(Settings.Secure.getUriFor(ISLAND_SHOW_PREFIX + type),
                    false, showObserver, UserHandle.USER_ALL);
        }
        startMediaSessions();
        registerAlerts();
        // Volume / brightness levels, sent by SystemUI only while loxy_island_visible == 1.
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                onLevel(i);
            }
        }, new IntentFilter(ACTION_LEVEL), LEVEL_SENDER_PERMISSION, mHandler,
                Context.RECEIVER_EXPORTED);
        // A notification comes down from the top: what is open gives way, unless a finger is on it.
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                IslandView v = mView;
                if (v != null && !v.isHeld()) v.setStage(STAGE_IDLE);
            }
        }, new IntentFilter(ACTION_YIELD), LEVEL_SENDER_PERMISSION, mHandler,
                Context.RECEIVER_EXPORTED);
        // The code of a notification was copied and its card went back into the notch.
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                IslandView v = mView;
                if (v == null || v.getStage() != STAGE_IDLE) return;
                Content a = new Content();
                a.kind = KIND_STATE;
                a.sign = ParcaSembol.ONAY;
                a.color = LoxyColors.pick(LoxyColors.GREEN, true);
                a.on = true;
                a.name = mContext.getString(R.string.island_code);
                a.word = mContext.getString(R.string.island_copied);
                showAlert(a, STATE_SHOW_MS);
            }
        }, new IntentFilter(ACTION_COPIED), LEVEL_SENDER_PERMISSION, mHandler,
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

    /** Short alerts: charging, low battery, Bluetooth audio connected, ringer mode. */
    private void registerAlerts() {
        Intent now = mContext.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        mBatteryPct = percent(now);
        mPluggedPct = plugged(now) ? mBatteryPct : -1;
        IntentFilter power = new IntentFilter(Intent.ACTION_POWER_CONNECTED);
        power.addAction(Intent.ACTION_POWER_DISCONNECTED);
        power.addAction(Intent.ACTION_BATTERY_LOW);
        power.addAction(Intent.ACTION_BATTERY_CHANGED);
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                onPower(i);
            }
        }, power, null, mHandler, Context.RECEIVER_EXPORTED);

        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                Content a = new Content();
                a.kind = KIND_RINGER;
                a.ringerMode = i.getIntExtra(AudioManager.EXTRA_RINGER_MODE,
                        AudioManager.RINGER_MODE_NORMAL);
                a.ringerWas = mRinger;
                mRinger = a.ringerMode;
                // The current mode arrives once at registration: not a change.
                if (isInitialStickyBroadcast()) return;
                IslandView v = mView;
                // While the capsule is open its own ringer button shows the mode.
                if (v != null && v.getStage() != STAGE_IDLE) return;
                showAlert(a, RINGER_SHOW_MS);
            }

            private int mRinger = AudioManager.RINGER_MODE_NORMAL;
        }, new IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION), null, mHandler,
                Context.RECEIVER_EXPORTED);

        IntentFilter bt = new IntentFilter(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED);
        bt.addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED);
        bt.addAction(BluetoothLeAudio.ACTION_LE_AUDIO_CONNECTION_STATE_CHANGED);
        bt.addAction(BluetoothDevice.ACTION_BATTERY_LEVEL_CHANGED);
        try {
            mContext.registerReceiver(new BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent i) {
                    onBluetooth(i);
                }
            }, bt, null, mHandler, Context.RECEIVER_EXPORTED);
        } catch (RuntimeException e) {
            Log.w(TAG, "Bluetooth alerts unavailable", e);
        }
    }

    /** The battery's level as it was last heard, and as it was when the charger was plugged in (-1: it is not). */
    private int mBatteryPct;
    private int mPluggedPct = -1;

    private void onPower(Intent i) {
        final int before = mBatteryPct;
        final int now = Intent.ACTION_BATTERY_CHANGED.equals(i.getAction()) ? percent(i) : batteryPercent();
        mBatteryPct = now;
        switch (String.valueOf(i.getAction())) {
            case Intent.ACTION_POWER_CONNECTED:
                mPluggedPct = now;
                sayBattery(KIND_CHARGE, now, CHARGE_SHOW_MS);
                break;
            case Intent.ACTION_POWER_DISCONNECTED: {
                final int from = mPluggedPct;
                mPluggedPct = -1;
                if (from < 0 || now <= from) return;
                Content a = new Content();
                a.kind = KIND_CHARGED;
                a.chargeFrom = from;
                a.chargePct = now;
                showAlert(a, CHARGED_SHOW_MS);
                break;
            }
            case Intent.ACTION_BATTERY_LOW:
                sayBattery(KIND_BATTERY_LOW, now, BATTERY_LOW_SHOW_MS);
                break;
            default:
                if (plugged(i)) {
                    if (now >= 100 && before < 100) sayBattery(KIND_CHARGE, now, CHARGED_SHOW_MS);
                } else if (now <= BATTERY_VERY_LOW && before > BATTERY_VERY_LOW) {
                    sayBattery(KIND_BATTERY_LOW, now, BATTERY_LOW_SHOW_MS);
                }
                break;
        }
    }

    private void sayBattery(int kind, int pct, long ms) {
        Content a = new Content();
        a.kind = kind;
        a.chargePct = pct;
        a.chargeFull = kind == KIND_CHARGE && pct >= 100;
        a.offerSaver = kind == KIND_BATTERY_LOW && !mControls.tileOn("saver");
        showAlert(a, ms);
    }

    private static boolean plugged(Intent b) {
        return b != null && b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
    }

    private int batteryPercent() {
        return percent(mContext.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED)));
    }

    private static int percent(Intent b) {
        if (b == null) return 0;
        return b.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100
                / Math.max(1, b.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
    }

    private void onBluetooth(Intent i) {
        BluetoothDevice dev = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE,
                BluetoothDevice.class);
        if (dev == null) return;
        String address;
        try {
            address = dev.getAddress();
        } catch (RuntimeException e) {
            return;
        }
        if (BluetoothDevice.ACTION_BATTERY_LEVEL_CHANGED.equals(i.getAction())) {
            // Battery often arrives just after the connection: refresh a showing alert.
            Content a = mAlert;
            if (a != null && a.kind == KIND_BT && TextUtils.equals(a.btAddress, address)) {
                a.btBattery = i.getIntExtra(BluetoothDevice.EXTRA_BATTERY_LEVEL, -1);
                update();
            }
            return;
        }
        if (i.getIntExtra(BluetoothProfile.EXTRA_STATE, BluetoothProfile.STATE_DISCONNECTED)
                != BluetoothProfile.STATE_CONNECTED) {
            return;
        }
        Content old = mAlert;
        Content a = new Content();
        a.kind = KIND_BT;
        a.btAddress = address;
        try {
            String name = dev.getAlias();
            if (TextUtils.isEmpty(name)) name = dev.getName();
            a.btName = name;
            a.btBattery = dev.getBatteryLevel();
        } catch (RuntimeException e) {
            a.btBattery = -1;
        }
        if (a.btBattery < 0 && old != null && old.kind == KIND_BT
                && TextUtils.equals(old.btAddress, address)) {
            a.btBattery = old.btBattery; // A2DP and headset profiles both report the device
        }
        showAlert(a, BT_SHOW_MS);
    }

    /** loxy_island_show_<type> keys (1 = shown, the default). */
    static final String ISLAND_SHOW_PREFIX = "loxy_island_show_";
    static final String[] ISLAND_SHOW_TYPES = {"call", "media", "timer", "nav", "rec", "alarm",
            "apps", "battery", "bluetooth", "ringer", "level", "cove", "torch", "hotspot", "states"};

    /** Whether the user lets the island show content of {@code kind}. */
    private boolean shows(int kind) {
        final String type;
        switch (kind) {
            case KIND_CALL: type = "call"; break;
            case KIND_MEDIA: type = "media"; break;
            case KIND_TIMER: type = "timer"; break;
            case KIND_NAV: type = "nav"; break;
            case KIND_REC: type = "rec"; break;
            case KIND_ALARM: type = "alarm"; break;
            case KIND_GENERIC: type = "apps"; break;
            case KIND_CHARGE:
            case KIND_CHARGED:
            case KIND_BATTERY_LOW: type = "battery"; break;
            case KIND_BT: type = "bluetooth"; break;
            case KIND_COVE: type = "cove"; break;
            case KIND_RINGER: type = "ringer"; break;
            case KIND_LEVEL: type = "level"; break;
            case KIND_TORCH: type = "torch"; break;
            case KIND_HOTSPOT: type = "hotspot"; break;
            case KIND_STATE: type = "states"; break;
            default: return true;
        }
        return LoxyKeys.getInt(mResolver, ISLAND_SHOW_PREFIX + type, 1) != 0;
    }

    private void showAlert(Content a, long ms) {
        if (!shows(a.kind)) return;
        mAlert = a;
        mHandler.removeCallbacks(mClearAlert);
        mHandler.postDelayed(mClearAlert, ms);
        update();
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
    public void onCoveConnected(CharSequence pcName, int pcBattery) {
        Content a = new Content();
        a.kind = KIND_COVE;
        a.btName = pcName;
        a.btBattery = pcBattery;
        showAlert(a, BT_SHOW_MS);
    }

    @Override
    public void onIslandNotification(LiveActivity n) {
        IslandView v = mView;
        if (v == null || !v.isWindowShown() || !shows(KIND_GENERIC)) return;
        // Never over something the user opened, or over a ringing call.
        if (v.getStage() == STAGE_FULL) return;
        Content c = new Content();
        c.kind = n.kind;
        c.live = n;
        c.id = "notif:" + n.key;
        c.color = n.color;
        mTransient = c;
        mHandler.removeCallbacks(mEndTransient);
        mHandler.postDelayed(mEndTransient, NOTIFICATION_SHOW_MS);
        v.showTransient();
    }

    @Override
    public void onCallsChanged() {
        update();
    }

    @Override
    public void onControlsChanged() {
        IslandView v = mView;
        if (v != null) v.refreshControls();
        if (mStates != null) mStates.followTorch();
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

    /** Stream of the last volume level shown. */
    private int mLevelStream = AudioManager.STREAM_MUSIC;

    /**
     * Opens SystemUI's full volume panel (docked on the left in notch mode): tells SystemUI the
     * show request is wanted, then asks AudioService to show the volume UI once the setting has
     * reached SystemUI's cache.
     */
    void expandVolume() {
        Settings.Secure.putLong(mResolver, LoxyKeys.VOLUME_EXPAND, System.currentTimeMillis());
        mHandler.postDelayed(() -> {
            AudioManager am = mContext.getSystemService(AudioManager.class);
            if (am != null) {
                am.adjustStreamVolume(mLevelStream, AudioManager.ADJUST_SAME,
                        AudioManager.FLAG_SHOW_UI);
            }
        }, 180);
        mHandler.removeCallbacks(mClearLevel);
        mClearLevel.run();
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
        if (!brightness) mLevelStream = i.getIntExtra(EXTRA_STREAM, AudioManager.STREAM_MUSIC);
        mLevelBrightness = brightness;
        if (!shows(KIND_LEVEL)) return;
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
                // Above the notification shade (17) and the status bar: the island stays on top
                // when the shade or quick settings open (user, 11 Nov).
                WindowManager.LayoutParams.TYPE_NAVIGATION_BAR_PANEL,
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
        if (!visible) publishRoom(0, 0, 0);
        else if (mView != null) mView.publishRoom();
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

    /**
     * loxy_island_room: how far the island reaches from the middle of the camera and how low, once for each size it
     * heads for. The status bar and the panel's header leave that much free (items 108, 120). Each side on its own
     * (359): the bubble beside the island takes nothing from the other side.
     */
    private void publishRoom(int left, int right, int bottom) {
        int half = Math.max(left, right);
        String value = half <= 0 ? "" : half + "," + bottom + "," + Math.max(0, left) + "," + Math.max(0, right);
        if (value.equals(mPublishedRoom)) return;
        try {
            Settings.Secure.putStringForUser(mResolver, LoxyKeys.ISLAND_ROOM, value, ActivityManager.getCurrentUser());
            mPublishedRoom = value;
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to publish the capsule's room", e);
        }
    }

    // -------------------------------------------------------------- content

    private void update() {
        IslandView v = mView;
        if (v == null) return;
        v.setContent(buildContent(v.getStage()));
    }

    /** Every activity right now (call, live activities, media), highest priority first. */
    private List<Content> activities() {
        List<Content> list = new ArrayList<>();
        Content call = new Content();
        boolean inCall = fillCall(call);
        if (inCall && shows(KIND_CALL)) {
            call.id = "call";
            call.priority = CALL_PRIORITY;
            list.add(call);
        }
        // During a call the dialer's own ongoing call notification is the same call: never show
        // it a second time (as a split bubble) next to the call itself.
        String dialer = inCall ? defaultDialer() : null;
        for (LiveActivity a : LiveActivityListener.activities()) {
            if (a.kind == KIND_CALL) continue; // the top call notification is in fillCall
            if (dialer != null && dialer.equals(a.pkg)) continue;
            if (!shows(a.kind)) continue;
            Content c = new Content();
            c.kind = a.kind;
            c.live = a;
            c.id = a.key;
            c.priority = a.priority();
            c.color = a.color;
            c.compactOnly = a.compactOnly;
            list.add(c);
        }
        Content media = new Content();
        if (shows(KIND_MEDIA) && fillMedia(media)) {
            media.kind = KIND_MEDIA;
            media.id = "media";
            media.priority = MEDIA_PRIORITY;
            place(list, media);
        }
        if (mStates != null) {
            for (Content state : mStates.lasting()) {
                if (shows(state.kind)) place(list, state);
            }
        }
        return list;
    }

    private static void place(List<Content> list, Content c) {
        int at = 0;
        while (at < list.size() && list.get(at).priority >= c.priority) at++;
        list.add(at, c);
    }

    private String defaultDialer() {
        try {
            android.telecom.TelecomManager tm =
                    mContext.getSystemService(android.telecom.TelecomManager.class);
            return tm == null ? null : tm.getDefaultDialerPackage();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static Content find(List<Content> list, String id) {
        if (id == null) return null;
        for (Content c : list) {
            if (id.equals(c.id)) return c;
        }
        return null;
    }

    /** What the capsule shows at {@code stage}. */
    private Content buildContent(int stage) {
        if (stage == STAGE_HALF && mTransient != null) return mTransient;
        if (mLevelActive && stage == STAGE_IDLE) {
            Content c = new Content();
            c.kind = KIND_LEVEL;
            c.brightness = mLevelBrightness;
            c.level = mLevel;
            c.muted = mLevelMuted;
            return c;
        }
        List<Content> acts = activities();
        if (stage != STAGE_IDLE) {
            // An open stage keeps what the user opened; nothing opened -> the basic controls.
            Content open = find(acts, mOpenId);
            return open != null ? open : new Content();
        }
        Content first = acts.isEmpty() ? null : acts.get(0);
        Content alert = mAlert;
        if (alert != null && !(first != null && first.kind == KIND_CALL && first.callIncoming)) {
            return alert;
        }
        Content main = find(acts, mPinnedId);
        if (main == null) {
            mPinnedId = null;
            main = first;
        }
        if (main == null) return new Content();
        if (mSplit) {
            for (Content c : acts) {
                if (c != main) {
                    main.second = c;
                    break;
                }
            }
        }
        return main;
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
            c.color = live.color;
            c.compactOnly = live.compactOnly;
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
        String pkg = mc.getPackageName();
        String mode = IslandRules.get(mContext).mode(pkg);
        if (IslandRules.MODE_HIDE.equals(mode)) return false;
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
        c.mediaApp = LiveActivity.appLabel(mContext, pkg);
        if (pkg != null && !pkg.equals(mMediaIconPkg)) {
            mMediaIconPkg = pkg;
            try {
                mMediaIcon = mContext.getPackageManager().getApplicationIcon(pkg);
            } catch (Exception e) {
                mMediaIcon = null;
            }
            mMediaColor = AppColors.forDarkSurface(AppColors.iconColor(mContext, pkg, mMediaIcon));
        }
        c.mediaAppIcon = mMediaIcon;
        c.color = mMediaColor;
        c.compactOnly = IslandRules.MODE_COMPACT.equals(mode);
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

    /** Opens what {@code c} shows in its own app (compact-only activities, full stage taps). */
    private void open(Content c) {
        if (c == null) return;
        switch (c.kind) {
            case KIND_CALL:
                openCallScreen();
                break;
            case KIND_MEDIA:
                openMedia();
                break;
            case KIND_TORCH:
                break; // there is nothing behind the light
            case KIND_HOTSPOT:
                openSharing();
                break;
            default:
                if (c.live != null) send(c.live.contentIntent);
                collapseAll();
                break;
        }
    }

    private void openSharing() {
        try {
            mContext.startActivityAsUser(new Intent(Settings.ACTION_TETHER_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), UserHandle.CURRENT);
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to open the sharing page", e);
        }
        collapseAll();
    }

    @Override
    public void endState(String id) {
        if (mStates != null) mStates.end(id);
    }

    @Override
    public void sendLiveAction(PendingIntent intent) {
        send(intent);
    }

    @Override
    public IslandControls controls() {
        return mControls;
    }

    @Override
    public void launchItem(IslandShortcuts.Item item) {
        IslandShortcuts.launch(mContext, item);
        collapseAll();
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

    private static boolean isAlert(int kind) {
        return kind == KIND_LEVEL || kind == KIND_CHARGE || kind == KIND_BT || kind == KIND_COVE
                || kind == KIND_RINGER || kind == KIND_BATTERY_LOW || kind == KIND_CHARGED || kind == KIND_STATE;
    }

    /** What lasts on the phone itself: one stage with its end button, nothing more to unfold. */
    private static boolean isLasting(int kind) {
        return kind == KIND_TORCH || kind == KIND_HOTSPOT;
    }

    /**
     * The capsule window: draws the capsule silhouette (geometry from the display cutout,
     * spring morphing), the split bubble of a second activity, and hosts the panel of
     * the current stage, clipped to the capsule.
     */
    private final class IslandView extends FrameLayout {
        private final float d = getResources().getDisplayMetrics().density;
        /** Capsule, bubble and the notch's shoulders as one black skin (LoxyDrawing, item 317.17). */
        private final IslandBody mBody = new IslandBody();
        /** Reach of the skin between the capsule and the bubble. */
        private float mNeck;
        // Clips of the panel and the bubble: rounded rects, which the GPU clips analytically
        // (a superellipse clip is a software mask uploaded on every frame of a morph).
        private final Path mClip = new Path();
        private final Path mBubbleClip = new Path();
        private final RectF mRect = new RectF();
        private final RectF mBubbleRect = new RectF();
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
        /** What the capsule showed before, on its way out (1..0). */
        private final LoxySpringValue mLeave;
        private Picture mLeaving;
        private float mLeavingX;
        private float mLeavingY;
        private float mLeavingW;
        /**
         * The same activity in another size: its picture travels from its old place to the new one with the body
         * (0..1), it is not swapped for a second picture.
         */
        private final LoxySpringValue mFly;
        private final RectF mFlyFrom = new RectF();
        private final RectF mFlyTo = new RectF();
        private View mFlying;
        private int mPanelContent = -1;
        private final float[] mWiden = LoxySprings.tuned(mResolver, IslandBody.WIDEN);
        private final float[] mDeepen = LoxySprings.tuned(mResolver, IslandBody.DEEPEN);
        private final float[] mClose = LoxySprings.tuned(mResolver, IslandBody.CLOSE);
        private final float[] mSplit = LoxySprings.tuned(mResolver, IslandBody.SPLIT);
        /** 0..1: presence of the split bubble. */
        private final LoxySpringValue mBubble;
        private final LoxySpringValue mPress;
        private final int mTouchSlop;
        private boolean mPlaced;
        Content mC = new Content();
        private int mStage = STAGE_IDLE;
        private IslandPanel mPanel;
        private boolean mHeld;
        private int mPanelKind = -1;
        private int mPanelStage = -1;
        private ImageView mBubbleIcon;
        private IslandRing mBubbleRing;
        private Content mBubbleContent;
        private float mDownX;
        private float mDownY;
        private boolean mDownInside;
        private boolean mDownOnBubble;
        private boolean mGestureDone;

        IslandView(Context c) {
            super(c);
            setWillNotDraw(false);
            setClipChildren(false);
            setFocusableInTouchMode(true);
            mWidth = new LoxySpringValue(0f, mWiden, (v, vel, settled) -> onGeometryFrame(settled));
            mHeight = new LoxySpringValue(0f, mDeepen, (v, vel, settled) -> onGeometryFrame(settled));
            mCenterX = new LoxySpringValue(0f, mWiden, (v, vel, settled) -> onGeometryFrame(settled));
            mLeave = new LoxySpringValue(0f, LEAVE_SPRING, (v, vel, settled) -> {
                if (settled) mLeaving = null;
                invalidate();
            });
            mFly = new LoxySpringValue(1f, mWiden, (v, vel, settled) -> {
                if (settled) land();
                invalidate();
            });
            mReveal = new LoxySpringValue(0f, REVEAL_SPRING, (v, vel, settled) -> updatePanelAlpha());
            mScrim = new LoxySpringValue(0f, LoxySprings.BASELINE, (v, vel, settled) -> {
                invalidate();
                if (settled) requestLayout();
            });
            mBubble = new LoxySpringValue(0f, mSplit, (v, vel, settled) -> onGeometryFrame(settled));
            mPress = new LoxySpringValue(1f, PRESS_SPRING, (v, vel, settled) -> {
                relayoutRect();
                invalidate();
            });
            mTouchSlop = ViewConfiguration.get(c).getScaledTouchSlop();
            setOnDragListener((view, e) -> onCoveDrag(this, e));
        }

        /** Item 220: grows the capsule (press spring) while a drag is held over it. */
        void dropHover(boolean on) {
            mPress.animateTo(on ? DROP_SCALE : 1f);
        }

        int getStage() {
            return mStage;
        }

        // Only the capsule (and the split bubble) is touchable while idle or half open: the
        // status bar, the shade pull-down and apps (games) receive every other touch. Only the
        // full stage (opened on purpose, with the scrim) takes the whole window (item 130).
        private final ViewTreeObserver.OnComputeInternalInsetsListener mInsets = info -> {
            info.setTouchableInsets(ViewTreeObserver.InternalInsetsInfo.TOUCHABLE_INSETS_REGION);
            if (mStage == STAGE_FULL) {
                info.touchableRegion.set(0, 0, getWidth(), getHeight());
            } else if (mRect.width() > 2) {
                info.touchableRegion.set(Math.round(mRect.left), Math.round(mRect.top),
                        Math.round(mRect.right), Math.round(mRect.bottom));
                if (bubbleShown()) {
                    info.touchableRegion.op(Math.round(mBubbleRect.left),
                            Math.round(mBubbleRect.top), Math.round(mBubbleRect.right),
                            Math.round(mBubbleRect.bottom), Region.Op.UNION);
                }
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
            mFly.stop();
            land();
            mScrim.stop();
            mBubble.stop();
            mPress.stop();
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
            if (mStage != STAGE_IDLE && panelKind(c, mStage) != oldPanel) {
                // What the user opened has ended (call over, playback stopped...).
                applyStage(STAGE_IDLE);
                return;
            }
            syncPanel();
            syncBubble();
            retarget();
            invalidate();
        }

        void refreshControls() {
            if (mPanel != null) mPanel.refreshControls();
        }

        void onThemeChanged() {
            mPanelKind = -1;
            if (mBubbleIcon != null) {
                removeView(mBubbleIcon);
                removeView(mBubbleRing);
                mBubbleIcon = null;
                mBubbleRing = null;
                mBubbleContent = null;
            }
            syncPanel();
            syncBubble();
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
                case KIND_GENERIC:
                case KIND_ALARM:
                case KIND_TORCH:
                case KIND_HOTSPOT:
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
            boolean fly = false;
            if (mPanel != null) {
                // the same activity, only its size changes
                View lead = mPanelContent == mC.kind && mStage != mPanelStage ? mPanel.lead() : null;
                fly = lead != null && place(lead, mFlying == lead, mFlyFrom);
                land();
                if (fly) lead.setVisibility(INVISIBLE);
                keepLeaving(mPanel.root);
                mPanel.detach();
                removeView(mPanel.root);
                mPanel = null;
            }
            mPanelKind = kind;
            mPanelStage = mStage;
            mPanelContent = mC.kind;
            if (kind == KIND_NONE) return;
            try {
                mPanel = IslandPanel.create(ui(), kind, mStage, IslandController.this);
            } catch (RuntimeException e) {
                Log.e(TAG, "Unable to build the capsule panel", e);
                mPanel = null;
                return;
            }
            addView(mPanel.root, 0, new FrameLayout.LayoutParams(0, 0));
            mPanel.bind(mC);
            mReveal.snapTo(0f);
            mReveal.animateTo(1f);
            View lead = fly ? mPanel.lead() : null;
            if (lead != null) {
                mFlying = lead;
                lead.setAlpha(0f);
                mFly.setSpring(mStage == STAGE_IDLE ? mClose : mWiden);
                mFly.snapTo(0f);
                mFly.animateTo(1f);
            }
            updatePanelAlpha();
        }

        /** The travelling picture has arrived: it is an ordinary part of the content again. */
        private void land() {
            if (mFlying == null) return;
            mFlying.setAlpha(1f);
            mFlying = null;
        }

        /** Where the picture stands on the view now ([out]); on its way it is where it is drawn. */
        private boolean place(View lead, boolean flying, RectF out) {
            if (lead.getWidth() <= 0 || lead.getHeight() <= 0) return false;
            float x = 0f;
            float y = 0f;
            for (View v = lead; v != this; v = (View) v.getParent()) {
                x += v.getLeft();
                y += v.getTop();
                if (!(v.getParent() instanceof View)) return false;
            }
            RectF at = flying ? mTmpLead : out;
            at.set(x, y, x + lead.getWidth(), y + lead.getHeight());
            if (flying) {
                float f = mFly.value();
                out.set(lerp(mFlyFrom.left, at.left, f), lerp(mFlyFrom.top, at.top, f),
                        lerp(mFlyFrom.right, at.right, f), lerp(mFlyFrom.bottom, at.bottom, f));
            }
            return true;
        }

        private final RectF mTmpLead = new RectF();

        private float lerp(float a, float b, float f) {
            return a + (b - a) * f;
        }

        private void drawFlying(Canvas c) {
            View lead = mFlying;
            if (lead == null || !place(lead, true, mFlyTo) || mFlyTo.width() <= 0f) return;
            c.save();
            c.translate(mFlyTo.left, mFlyTo.top);
            c.scale(mFlyTo.width() / lead.getWidth(), mFlyTo.height() / lead.getHeight());
            lead.draw(c);
            c.restore();
        }

        /** Records what the capsule shows, so that it fades out while the new content comes. */
        private void keepLeaving(View old) {
            mLeaving = null;
            if (old.getWidth() <= 0 || old.getHeight() <= 0 || old.getAlpha() < 0.3f) return;
            Picture p = new Picture();
            try {
                old.draw(p.beginRecording(old.getWidth(), old.getHeight()));
                p.endRecording();
            } catch (RuntimeException e) {
                Log.w(TAG, "The old content leaves without a fade", e);
                return;
            }
            mLeaving = p;
            mLeavingX = old.getLeft();
            mLeavingY = old.getTop();
            mLeavingW = old.getWidth();
            mLeave.snapTo(1f);
            mLeave.animateTo(0f);
        }

        // -------------------------------------------------------------- bubble

        /** The second activity shown next to the idle capsule, or null. */
        private Content bubbleContent() {
            return mStage == STAGE_IDLE ? mC.second : null;
        }

        private boolean bubbleShown() {
            return mBubble.value() > 0.5f && mBubbleContent != null;
        }

        private void syncBubble() {
            Content s = bubbleContent();
            mBubble.setSpring(s != null ? mSplit : mClose);
            mBubble.animateTo(s != null ? 1f : 0f);
            if (s == null) return; // keep the last content while it shrinks away
            if (mBubbleIcon == null) {
                Context ui = ui();
                mBubbleIcon = new ImageView(ui);
                mBubbleIcon.setScaleType(ImageView.ScaleType.CENTER_CROP);
                mBubbleRing = new IslandRing(ui);
                mBubbleRing.setVisibility(GONE);
                addView(mBubbleIcon, new FrameLayout.LayoutParams(0, 0));
                addView(mBubbleRing, new FrameLayout.LayoutParams(0, 0));
            }
            mBubbleContent = s;
            bindBubble(s);
        }

        private void bindBubble(Content s) {
            ImageView v = mBubbleIcon;
            int pad = Math.round(6 * d);
            v.setImageTintList(null);
            v.setPadding(pad, pad, pad, pad);
            CharSequence label = null;
            switch (s.kind) {
                case KIND_CALL:
                    v.setImageDrawable(IslandSigns.of(mContext, R.drawable.ic_island_call));
                    v.setImageTintList(ColorStateList.valueOf(
                            mContext.getColor(R.color.island_positive)));
                    label = s.callName;
                    break;
                case KIND_MEDIA:
                    if (s.art != null) {
                        v.setPadding(0, 0, 0, 0);
                        v.setImageBitmap(s.art);
                    } else if (s.mediaAppIcon != null) {
                        v.setImageDrawable(s.mediaAppIcon);
                    } else {
                        v.setImageDrawable(IslandSigns.of(mContext, R.drawable.ic_island_music));
                        v.setImageTintList(ColorStateList.valueOf(Color.WHITE));
                    }
                    label = s.mediaApp;
                    break;
                case KIND_REC:
                    v.setImageResource(R.drawable.island_rec_dot);
                    v.setPadding(pad + Math.round(3 * d), pad + Math.round(3 * d),
                            pad + Math.round(3 * d), pad + Math.round(3 * d));
                    label = mContext.getString(R.string.island_recording);
                    break;
                case KIND_ALARM:
                    v.setImageDrawable(IslandSigns.of(mContext, R.drawable.ic_island_alarm));
                    v.setImageTintList(ColorStateList.valueOf(
                            s.color != 0 ? s.color : LoxyDesign.accent(ui())));
                    label = s.live != null ? s.live.label : null;
                    break;
                case KIND_TORCH:
                case KIND_HOTSPOT:
                    v.setImageDrawable(IslandSigns.sign(s.sign));
                    v.setImageTintList(ColorStateList.valueOf(s.color));
                    label = s.name;
                    break;
                default:
                    LiveActivity a = s.live;
                    if (a != null && a.icon != null) {
                        v.setImageDrawable(a.icon);
                        if (a.iconTinted) v.setImageTintList(ColorStateList.valueOf(Color.WHITE));
                    } else {
                        v.setImageDrawable(null);
                    }
                    label = a != null ? a.label : null;
                    break;
            }
            v.setContentDescription(label == null ? null
                    : mContext.getString(R.string.island_bubble, label));
            float f = s.live != null ? s.live.progressFraction() : -1f;
            if (f >= 0f) {
                mBubbleRing.show(f, s.color != 0 ? s.color : LoxyDesign.accent(ui()),
                        mContext.getColor(R.color.island_control));
            } else {
                mBubbleRing.setVisibility(GONE);
            }
        }

        /** Bubble diameter: the height of the idle capsule with something in it. */
        private float bubbleSize() {
            return Math.max(idleHeight(), COMPACT_MIN_HEIGHT * d);
        }

        /** Space the bubble takes beside the capsule (for centring a pill pair). */
        private float bubbleSpan() {
            return BUBBLE_GAP * d + bubbleSize();
        }

        private void relayoutBubble() {
            float size = bubbleSize();
            // no room on the right: it leaves to the left
            boolean left = mRect.right + BUBBLE_GAP * d + size > screenW() - EDGE * d;
            mNeck = IslandBody.split(mBubbleRect, mRect, mBubble.value(), size, BUBBLE_GAP * d, left);
            mBubbleClip.reset();
            if (mBubbleRect.isEmpty()) return;
            // the picture keeps a black edge, like the capsule's own
            float edge = 2.5f * d;
            mBubbleClip.addOval(mBubbleRect.left + edge, mBubbleRect.top + edge, mBubbleRect.right - edge,
                    mBubbleRect.bottom - edge, Path.Direction.CW);
            float p = clamp01((mBubble.value() - 0.4f) / 0.45f);
            if (mBubbleIcon != null) {
                int l = Math.round(mBubbleRect.left);
                int t = Math.round(mBubbleRect.top);
                int s = Math.round(mBubbleRect.width());
                mBubbleIcon.measure(MeasureSpec.makeMeasureSpec(s, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(s, MeasureSpec.EXACTLY));
                mBubbleIcon.layout(l, t, l + s, t + s);
                mBubbleIcon.setAlpha(p);
                if (mBubbleRing.getVisibility() == VISIBLE) {
                    int in = Math.round(d);
                    int side = Math.max(1, s - 2 * in);
                    mBubbleRing.measure(MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY),
                            MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY));
                    mBubbleRing.layout(l + in, t + in, l + in + side, t + in + side);
                    mBubbleRing.setAlpha(p);
                }
            }
        }

        /** Sideways swipe / bubble tap: the second activity becomes the main one. */
        private void swapActivities(boolean open) {
            Content s = mC.second;
            if (s == null || s.id == null) return;
            mPinnedId = s.id;
            performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK);
            update();
            if (open && !mC.compactOnly) setStage(STAGE_HALF);
        }

        // ------------------------------------------------------------- stages

        void setStage(int stage) {
            if (stage == mStage) return;
            applyStage(stage);
        }

        private void applyStage(int stage) {
            if (mStage == STAGE_IDLE && stage != STAGE_IDLE) {
                // What is opened stays in the open capsule (a short alert opens the activity
                // behind it, or the basic controls).
                String id = mC.id;
                if (id == null || isAlert(mC.kind)) {
                    Content behind = buildMainIgnoringAlerts();
                    id = behind == null ? null : behind.id;
                }
                mOpenId = id;
            } else if (stage == STAGE_IDLE) {
                mOpenId = null;
                mTransient = null;
                mHandler.removeCallbacks(mEndTransient);
            }
            mStage = stage;
            if (stage != STAGE_IDLE) {
                // Opening is a user action: the transient level bar and alerts give way.
                mLevelActive = false;
                mHandler.removeCallbacks(mClearLevel);
                mAlert = null;
                mHandler.removeCallbacks(mClearAlert);
            }
            mC = buildContent(stage);
            mScrim.animateTo(stage == STAGE_FULL ? 1f : 0f);
            syncPanel();
            syncBubble();
            retarget();
            updateWindowFocus();
            invalidate();
        }

        /** A new notification ("Adadan"): the island opens to show it, on its spring. */
        void showTransient() {
            if (mStage == STAGE_IDLE) {
                applyStage(STAGE_HALF);
            } else {
                setContent(buildContent(mStage));
            }
        }

        /** The notification's time is up: back to the compact island. */
        void collapseFromTransient() {
            applyStage(STAGE_IDLE);
        }

        private Content buildMainIgnoringAlerts() {
            List<Content> acts = activities();
            Content main = find(acts, mPinnedId);
            if (main == null && !acts.isEmpty()) main = acts.get(0);
            return main;
        }

        private void expandOneStage() {
            if (mStage != STAGE_IDLE && isLasting(mC.kind)) {
                open(mC);
                return;
            }
            if (mStage == STAGE_IDLE && mC.compactOnly && !isAlert(mC.kind)) {
                // "Compact only" apps never open the capsule: the tap opens the app.
                open(mC);
                return;
            }
            if (mStage == STAGE_IDLE && mC.kind == KIND_BATTERY_LOW && mC.offerSaver) {
                // The leaf beside the level: one tap and the saver is on, which the island then says.
                LoxyHaptics.toggle(this);
                mHandler.removeCallbacks(mClearAlert);
                mAlert = null;
                mControls.toggleTile("saver");
                return;
            }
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

        /**
         * The island NEVER takes focus, at no stage (item 261, 16 Dec: opened full it took focus for Back, so a game
         * in front lost its focus and froze; the island is part of the system, not an app over the app). It is closed
         * by a tap outside it, a swipe up or a tap on what it shows.
         */
        private void updateWindowFocus() {
            WindowManager.LayoutParams lp = mLp;
            if (lp == null || !isAttachedToWindow() || mView != this) return;
            int flags = lp.flags;
            flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
            flags &= ~WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM;
            if (flags != lp.flags) {
                lp.flags = flags;
                try {
                    mWm.updateViewLayout(this, lp);
                } catch (RuntimeException e) {
                    Log.w(TAG, "Unable to update the capsule window", e);
                }
            }
            if (mStage == STAGE_FULL) requestFocus();
        }

        /** Item 130: half open by the user (not a notification popup, which times out). */
        private boolean isUserOpenedHalf() {
            return mStage == STAGE_HALF && !(mTransient != null && mC == mTransient);
        }

        // ----------------------------------------------------------- geometry

        void setCutout(DisplayCutout dc) {
            mCutTouchesTop = IslandBody.camera(dc, mCut);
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
                if (kind != KIND_NONE) h = Math.max(h, COMPACT_MIN_HEIGHT * d);
                if (kind == KIND_NONE) {
                    w = gap > 0 ? gap + 2 * BARE_SIDE * d : BARE_PILL * d;
                } else if (isAlert(kind)) {
                    w = gap > 0 ? gap + 2 * LEVEL_SIDE * d : LEVEL_PILL * d;
                    // a name ("Galaxy Buds  %90") is shown whole; a bar takes the room there is
                    boolean bar = kind == KIND_LEVEL || kind == KIND_CHARGE && !mC.chargeFull;
                    if (!bar && gap > 0 && mPanel != null && mPanel.hasWings()) {
                        w = Math.max(w, gap + 2 * (mPanel.endNaturalWidth()
                                + mPanel.root.getPaddingRight() + GAP_PAD * d));
                    }
                } else {
                    w = compactWidth(gap);
                    // The end wing grows to fit its text ("Gelen arama") instead of clipping it.
                    if (gap > 0 && mPanel != null && mPanel.hasWings()) {
                        float need = mPanel.endNaturalWidth() + mPanel.root.getPaddingRight()
                                + GAP_PAD * d;
                        w = Math.max(w, gap + 2 * need);
                    }
                }
            } else if (mStage == STAGE_HALF) {
                w = compactWidth(gap) * HALF_SCALE;
                // Wide enough for the controls (a call: name, time, mute and end buttons).
                // Around a camera hole the content is split into two wings: each side of the
                // camera must hold the wider wing, so the island stays centred on the camera.
                if (mPanel != null) {
                    if (gap > 0 && mPanel.hasWings()) {
                        float wing = Math.max(mPanel.startNaturalWidth(), mPanel.endNaturalWidth());
                        float pads = mPanel.root.getPaddingLeft() + mPanel.root.getPaddingRight();
                        w = Math.max(w, gap + 2 * (wing + GAP_PAD * d) + pads);
                    } else {
                        w = Math.max(w, mPanel.naturalWidth());
                    }
                }
                w = Math.min(w, sw - 2 * FULL_MARGIN * d);
                h = Math.max(idleHeight(), HALF_HEIGHT * d);
            } else {
                w = Math.min(sw - 2 * FULL_MARGIN * d, FULL_MAX_WIDTH * d);
            }
            // A notch capsule carries its shoulder fillets outside its rect: they stay on screen,
            // so a wide panel still reads as growing out of the notch (user, 12 Nov: "kenarları
            // ekrana sığmıyor").
            float edge = "notch".equals(shape()) ? (EDGE + IslandBody.SHOULDERS) * d : EDGE * d;
            w = Math.min(w, sw - 2 * edge);
            float cx = (mStage == STAGE_FULL || gap <= 0) ? sw / 2f : mCut.centerX();
            // A pill (no camera) and its split bubble are centred as a pair.
            if (mStage == STAGE_IDLE && gap <= 0 && bubbleContent() != null) {
                cx -= bubbleSpan() / 2f;
            }
            float left = Math.max(edge, Math.min(cx - w / 2f, sw - edge - w));
            if (mPanel != null) {
                placeWings(left, w);
                if (mStage == STAGE_FULL || mPanel.wrapsHeight()) {
                    mPanel.root.measure(
                            MeasureSpec.makeMeasureSpec(Math.round(w), MeasureSpec.EXACTLY),
                            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                    float min = mStage == STAGE_FULL ? FULL_MIN_HEIGHT * d : h;
                    h = Math.max(min, mPanel.root.getMeasuredHeight());
                }
            }
            if (h <= 0f) h = FULL_MIN_HEIGHT * d;
            float top = topFor(h);
            // opening swings, closing does not; only a new target changes the spring
            if (Math.abs(w - mTarget.width()) > 0.5f) mWidth.setSpring(w > mWidth.value() ? mWiden : mClose);
            if (Math.abs(h - mTarget.height()) > 0.5f) mHeight.setSpring(h > mHeight.value() ? mDeepen : mClose);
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
            publishRoom();
            requestLayout();
            invalidate();
        }

        /** Tells the bars beside the island where it is going to be. */
        void publishRoom() {
            if (!isWindowShown()) return;
            if (mTarget.isEmpty() || "nowbar".equals(mMode)) {
                IslandController.this.publishRoom(0, 0, 0);
                return;
            }
            float out = "notch".equals(shape()) ? IslandBody.SHOULDERS * d : 0f;
            float l = mTarget.left - out;
            float r = mTarget.right + out;
            if (mStage == STAGE_IDLE && bubbleContent() != null) {
                if (mTarget.right + bubbleSpan() > screenW() - EDGE * d) l -= bubbleSpan();
                else r += bubbleSpan();
            }
            float mid = mCut.isEmpty() ? screenW() / 2f : mCut.centerX();
            IslandController.this.publishRoom(Math.round(mid - l), Math.round(r - mid), Math.round(mTarget.bottom));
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
            float full = Math.max(0f, mHeight.value());
            float p = mPress.value();
            float w = Math.max(0f, mWidth.value()) * p;
            float h = full * p;
            float left = mCenterX.value() - w / 2f;
            // A notch stays flush with the top edge; a floating capsule gives around its centre.
            float top = "notch".equals(shape()) ? topFor(h) : topFor(full) + (full - h) / 2f;
            mRect.set(left, top, left + w, top + h);
            relayoutBubble();
        }

        /** The content comes with the body: it grows as the body grows and is never a late guest in an empty one. */
        private void updatePanelAlpha() {
            IslandPanel p = mPanel;
            if (p == null) {
                invalidate();
                return;
            }
            float r = clamp01(mReveal.value());
            float wide = mTarget.width() > 0 ? mRect.width() / mTarget.width() : 1f;
            float gw = clamp01((wide - 0.35f) / 0.35f);
            float gh = mTarget.height() > 0 ? clamp01((mRect.height() / mTarget.height() - 0.28f)
                    / 0.42f) : 1f;
            // on the way back the capsule is still big: its small content waits
            float over = Math.max(wide,
                    mTarget.height() > 0 ? mRect.height() / mTarget.height() : 1f);
            float gb = clamp01((1.6f - over) / 0.4f);
            p.root.setAlpha(r * gb * Math.min(gw, gh));
            float s = Math.min(0.94f + 0.06f * r, Math.max(0.7f, wide));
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
            // Item 130: only the full stage (scrim) needs the whole screen; half open stays
            // as tall as the capsule so the window covers nothing else.
            if (mStage == STAGE_FULL || mScrim.value() > 0.01f) {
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
            // item 261: no darkening of the app behind (the open island is not a separate screen); the full stage only
            // catches the tap that closes it
            float h = mRect.height();
            mClip.reset();
            if (mRect.width() < 2 || h < 2) return;
            // A notch phone's island grows out of the notch in every stage, hanging from the top edge (user, 11 Nov).
            // Always opaque black: a translucent capsule took the colour of whatever was behind it and no longer merged
            // with the camera.
            boolean notch = "notch".equals(shape());
            boolean bare = mC.kind == KIND_NONE && mStage == STAGE_IDLE;
            float radius = IslandBody.corner(h, notch, FULL_RADIUS * d);
            float open = clamp01((h - idleHeight()) / (64 * d));
            mBody.draw(c, mRect, radius, notch ? IslandBody.SHOULDERS * d : 0f, mBubbleRect.isEmpty() ? null : mBubbleRect,
                    mNeck, bare ? 0f : 0.1f + 0.12f * open, d);
            mTmp.set(mRect);
            if (notch) {
                mTmp.top = 0f;
                LoxySquircle.addClipRect(mClip, mTmp, radius,
                        LoxySquircle.CORNER_BOTTOM_LEFT | LoxySquircle.CORNER_BOTTOM_RIGHT);
            } else {
                LoxySquircle.addClipRect(mClip, mTmp, radius, LoxySquircle.CORNER_ALL);
            }
        }

        @Override
        protected void dispatchDraw(Canvas c) {
            long time = getDrawingTime();
            if (!mClip.isEmpty() && (mPanel != null || mLeaving != null)) {
                c.save();
                c.clipPath(mClip);
                if (mLeaving != null) {
                    int n = c.saveLayerAlpha(mRect, Math.round(255 * clamp01(mLeave.value())));
                    float z = mLeavingW > 0f ? Math.max(0.7f, Math.min(1f, mRect.width() / mLeavingW)) : 1f;
                    c.scale(z, z, mRect.centerX(), mRect.top);
                    c.translate(mLeavingX, mLeavingY);
                    c.drawPicture(mLeaving);
                    c.restoreToCount(n);
                }
                if (mPanel != null) drawChild(c, mPanel.root, time);
                drawFlying(c);
                c.restore();
            }
            if (mBubbleIcon != null && !mBubbleRect.isEmpty()) {
                c.save();
                c.clipPath(mBubbleClip);
                drawChild(c, mBubbleIcon, time);
                c.restore();
                if (mBubbleRing.getVisibility() == VISIBLE) drawChild(c, mBubbleRing, time);
            }
        }

        // ---------------------------------------------------------------- input

        /** A finger is on the island: nothing takes it away from under it. */
        boolean isHeld() {
            return mHeld;
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) mHeld = true;
            else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) mHeld = false;
            return super.dispatchTouchEvent(e);
        }

        @Override
        public boolean dispatchKeyEvent(KeyEvent e) {
            if (e.getKeyCode() == KeyEvent.KEYCODE_BACK && mStage != STAGE_IDLE) {
                // Item 130: Back closes the island, not one stage (half open has no focus).
                if (e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled()) setStage(STAGE_IDLE);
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
                    mDownOnBubble = bubbleShown() && mBubbleRect.contains(mDownX, mDownY);
                    mGestureDone = false;
                    // The bubble is not a control: the capsule handles its taps.
                    return mDownOnBubble;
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
                    // Item 130: the touch itself goes to the app below. It closes what the user
                    // opened; a notification popup keeps its time.
                    if (mStage == STAGE_FULL || isUserOpenedHalf()) setStage(STAGE_IDLE);
                    return true;
                case MotionEvent.ACTION_DOWN:
                    mDownX = x;
                    mDownY = y;
                    mDownInside = mRect.contains(x, y);
                    mDownOnBubble = bubbleShown() && mBubbleRect.contains(x, y);
                    mGestureDone = false;
                    if (mDownInside && mStage != STAGE_FULL) mPress.animateTo(PRESS_SCALE);
                    return mStage != STAGE_IDLE || mDownInside || mDownOnBubble;
                case MotionEvent.ACTION_MOVE: {
                    if (mGestureDone) return true;
                    float dy = y - mDownY;
                    float dx = x - mDownX;
                    if (Math.abs(dy) > SWIPE * d && Math.abs(dy) > 1.3f * Math.abs(dx)) {
                        mGestureDone = true;
                        mPress.animateTo(1f);
                        if (dy > 0) {
                            if (mDownInside) expandOneStage();
                        } else {
                            collapseOneStage();
                        }
                    } else if (mStage == STAGE_IDLE && (mDownInside || mDownOnBubble)
                            && mC.second != null && Math.abs(dx) > SWIPE * d
                            && Math.abs(dx) > 1.3f * Math.abs(dy)) {
                        // Split capsule: a sideways swipe swaps the two activities.
                        mGestureDone = true;
                        swapActivities(false);
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP: {
                    mPress.animateTo(1f);
                    if (mGestureDone) return true;
                    if (Math.hypot(x - mDownX, y - mDownY) > mTouchSlop * 2) return true;
                    if (mDownOnBubble && bubbleShown() && mBubbleRect.contains(x, y)) {
                        swapActivities(true);
                    } else if (mRect.contains(x, y)) {
                        onCapsuleTap();
                    } else if (mStage != STAGE_IDLE) {
                        // Item 130: a tap on the scrim closes the island completely.
                        setStage(STAGE_IDLE);
                    }
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    mPress.animateTo(1f);
                    return true;
                default:
                    return true;
            }
        }

        private void onCapsuleTap() {
            if (mC != null && mC.kind == KIND_LEVEL && !mLevelBrightness) {
                // Notch volume: the level lives in the island, a tap brings the full panel.
                expandVolume();
                return;
            }
            if (mTransient != null && mC == mTransient) {
                // A tap on a notification the island shows opens it.
                open(mC);
                return;
            }
            if (mStage != STAGE_FULL) {
                expandOneStage();
                return;
            }
            // A tap on the open capsule (not on a control) opens what it shows.
            switch (mC.kind) {
                case KIND_CALL:
                case KIND_MEDIA:
                case KIND_TIMER:
                case KIND_REC:
                case KIND_NAV:
                case KIND_GENERIC:
                case KIND_ALARM:
                    open(mC);
                    break;
                default:
                    break;
            }
        }
    }
}
