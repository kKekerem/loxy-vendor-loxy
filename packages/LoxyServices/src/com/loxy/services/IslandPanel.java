/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.telecom.Call;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Chronometer;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.dynamicanimation.animation.SpringForce;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonGroup;
import com.google.android.material.imageview.ShapeableImageView;
import com.google.android.material.progressindicator.CircularProgressIndicator;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.slider.Slider;
import com.loxy.common.LoxyDesign;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySprings;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The content of the live capsule for one (kind, stage) pair, built from Material 3 components
 * (MaterialButton icon buttons, MaterialButtonGroup, Slider, Linear / CircularProgressIndicator,
 * ShapeableImageView) and the AOSP Chronometer. Colours come from the island theme (One UI
 * extra dark tokens), the Loxy accent and the app's own colour; motion is spring based. The
 * panel only shows what {@link IslandController.Content} carries, which is always read from
 * the system.
 */
final class IslandPanel {
    /** What the panel's controls do; implemented by IslandController. */
    interface Host {
        void callToggleMute();

        void callToggleSpeaker();

        void callToggleHold();

        void callKeypad();

        void callEnd();

        void callAnswer();

        void mediaPrevious();

        void mediaPlayPause();

        void mediaNext();

        void mediaSeek(long positionMs);

        void openMedia();

        void openLive();

        void sendLiveAction(PendingIntent intent);

        IslandControls controls();

        /** Opens an app or runs an app action the user put on the island. */
        void launchItem(IslandShortcuts.Item item);
    }

    /** The half capsule offers this many notification actions; the full one all of them. */
    private static final int HALF_ACTIONS = 2;

    private static final ExecutorService sLoader = Executors.newSingleThreadExecutor();

    final View root;
    final int kind;
    final int stage;
    private final Context mCtx;
    private final Host mHost;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final float mDensity;
    private final int mAccent;
    private final int mOnAccent;
    private final int mControl;
    private final int mOnSurface;
    private final int mOnSurfaceVariant;
    private final int mPositive;
    private final int mNegative;

    // Header wings around the camera.
    private final View mStart;
    private final View mGap;
    private final View mEnd;
    private final ViewGroup.LayoutParams mStartLp;
    private final ViewGroup.LayoutParams mEndLp;

    private final TextView mTitle;
    private final TextView mState;
    private final TextView mText;
    private final TextView mApp;
    private final TextView mBody;
    private final TextView mElapsed;
    private final TextView mRemaining;
    private final TextView mRingerLabel;
    private final Chronometer mTime;
    private final ImageView mIcon;
    private final ImageView mEndIcon;
    private final ShapeableImageView mArt;
    private final ShapeableImageView mAvatar;
    private final LinearProgressIndicator mLevel;
    private final CircularProgressIndicator mRing;
    private final IslandProgressView mProgress;
    private final MaterialButton mMute;
    private final MaterialButton mSpeaker;
    private final MaterialButton mKeypad;
    private final MaterialButton mHold;
    private final MaterialButton mHangup;
    private final MaterialButton mAnswer;
    private final MaterialButton mPlay;
    private final MaterialButton mPrev;
    private final MaterialButton mNext;
    private final MaterialButton mOpen;
    private final MaterialButton mWifi;
    private final MaterialButton mBluetooth;
    private final MaterialButton mDnd;
    private final MaterialButton mFlashlight;
    private final MaterialButton mRinger;
    private final Slider mSeek;
    private final Slider mBrightness;
    private final Slider mVolume;
    private final View mControlsRow;
    private final View mTimesRow;
    private final ViewGroup mActions;
    /** Action buttons this panel added to {@link #mActions} (the group owns its overflow). */
    private final List<View> mActionButtons = new ArrayList<>();

    private final LoxySpringValue mPulse;
    private IslandController.Content mContent;
    private boolean mSeeking;
    private Uri mPhotoUri;
    private List<Notification.Action> mBoundActions;
    private int mBoundActionColor;
    private boolean mAttached = true;
    private final Runnable mPositionTick = this::tickPosition;

    static IslandPanel create(Context ui, int kind, int stage, Host host) {
        int layout;
        if (stage == IslandController.STAGE_IDLE) {
            layout = R.layout.island_compact;
        } else {
            boolean half = stage == IslandController.STAGE_HALF;
            switch (kind) {
                case IslandController.KIND_CALL:
                    layout = half ? R.layout.island_call_half : R.layout.island_call_full;
                    break;
                case IslandController.KIND_MEDIA:
                    layout = half ? R.layout.island_media_half : R.layout.island_media_full;
                    break;
                case IslandController.KIND_TIMER:
                case IslandController.KIND_REC:
                case IslandController.KIND_NAV:
                    layout = half ? R.layout.island_live_half : R.layout.island_live_full;
                    break;
                case IslandController.KIND_GENERIC:
                case IslandController.KIND_ALARM:
                    layout = half ? R.layout.island_generic_half : R.layout.island_generic_full;
                    break;
                default:
                    layout = half ? R.layout.island_controls_half
                            : R.layout.island_controls_full;
                    break;
            }
        }
        View root = LayoutInflater.from(ui).inflate(layout, null, false);
        return new IslandPanel(ui, root, kind, stage, host);
    }

    private IslandPanel(Context ctx, View root, int kind, int stage, Host host) {
        mCtx = ctx;
        this.root = root;
        this.kind = kind;
        this.stage = stage;
        mHost = host;
        mDensity = ctx.getResources().getDisplayMetrics().density;
        // Item 27 (11 Nov, done 16 Dec): no accent colour in the island. Its "on" / active colour is white (as in
        // the Dynamic Island and Control Center): checked buttons, slider tracks, the level bar, device icons.
        // Apps keep their own colour where they bring one (appColor).
        mAccent = ctx.getColor(R.color.island_on_surface);
        mOnAccent = onColor(mAccent);
        mControl = ctx.getColor(R.color.island_control);
        mOnSurface = ctx.getColor(R.color.island_on_surface);
        mOnSurfaceVariant = ctx.getColor(R.color.island_on_surface_variant);
        mPositive = ctx.getColor(R.color.island_positive);
        mNegative = ctx.getColor(R.color.island_negative);

        mStart = root.findViewById(R.id.island_start);
        mGap = root.findViewById(R.id.island_gap);
        mEnd = root.findViewById(R.id.island_end);
        mStartLp = mStart == null ? null : copy(mStart.getLayoutParams());
        mEndLp = mEnd == null ? null : copy(mEnd.getLayoutParams());

        mTitle = root.findViewById(R.id.island_title);
        mState = root.findViewById(R.id.island_state);
        mText = root.findViewById(R.id.island_text);
        mApp = root.findViewById(R.id.island_app);
        mBody = root.findViewById(R.id.island_body);
        mElapsed = root.findViewById(R.id.island_elapsed);
        mRemaining = root.findViewById(R.id.island_remaining);
        mRingerLabel = root.findViewById(R.id.island_ringer_label);
        mTime = root.findViewById(R.id.island_time);
        mIcon = root.findViewById(R.id.island_icon);
        mEndIcon = root.findViewById(R.id.island_end_icon);
        mArt = root.findViewById(R.id.island_art);
        mAvatar = root.findViewById(R.id.island_avatar);
        mLevel = root.findViewById(R.id.island_level);
        mRing = root.findViewById(R.id.island_ring);
        mProgress = root.findViewById(R.id.island_progress);
        mMute = root.findViewById(R.id.island_mute);
        mSpeaker = root.findViewById(R.id.island_speaker);
        mKeypad = root.findViewById(R.id.island_keypad);
        mHold = root.findViewById(R.id.island_hold);
        mHangup = root.findViewById(R.id.island_hangup);
        mAnswer = root.findViewById(R.id.island_answer);
        mPlay = root.findViewById(R.id.island_play);
        mPrev = root.findViewById(R.id.island_prev);
        mNext = root.findViewById(R.id.island_next);
        mOpen = root.findViewById(R.id.island_open);
        mWifi = root.findViewById(R.id.island_wifi);
        mBluetooth = root.findViewById(R.id.island_bluetooth);
        mDnd = root.findViewById(R.id.island_dnd);
        mFlashlight = root.findViewById(R.id.island_flashlight);
        mRinger = root.findViewById(R.id.island_ringer);
        mSeek = root.findViewById(R.id.island_seek);
        mBrightness = root.findViewById(R.id.island_brightness);
        mVolume = root.findViewById(R.id.island_volume);
        mControlsRow = root.findViewById(R.id.island_controls);
        mTimesRow = root.findViewById(R.id.island_times);
        mActions = root.findViewById(R.id.island_actions);

        mPulse = new LoxySpringValue(1f, new float[] {170f, 0.32f}, (v, vel, settled) -> {
            if (mIcon != null && this.kind == IslandController.KIND_REC) {
                float s = Math.max(0.6f, Math.min(1.35f, v));
                mIcon.setScaleX(s);
                mIcon.setScaleY(s);
            }
        });
        if (mTime != null) {
            mTime.setOnChronometerTickListener(c -> {
                if (this.kind == IslandController.KIND_REC) mPulse.kick(-3.5f);
            });
        }

        wireCall();
        wireMedia();
        wireLive();
        wireControls();
        populateShortcuts();
    }

    // ---------------------------------------------------------------- wiring

    private void wireCall() {
        toggle(mMute, v -> mHost.callToggleMute());
        toggle(mSpeaker, v -> mHost.callToggleSpeaker());
        toggle(mHold, v -> mHost.callToggleHold());
        button(mKeypad, v -> mHost.callKeypad());
        button(mHangup, v -> mHost.callEnd());
        button(mAnswer, v -> mHost.callAnswer());
    }

    private void wireMedia() {
        if (kind != IslandController.KIND_MEDIA) return;
        styleAccentButton(mPlay, stage == IslandController.STAGE_FULL);
        button(mPlay, v -> mHost.mediaPlayPause());
        button(mPrev, v -> mHost.mediaPrevious());
        button(mNext, v -> mHost.mediaNext());
        button(mOpen, v -> mHost.openMedia());
        if (mSeek != null) {
            styleSlider(mSeek, false);
            mSeek.addOnSliderTouchListener(new Slider.OnSliderTouchListener() {
                @Override
                public void onStartTrackingTouch(Slider slider) {
                    mSeeking = true;
                }

                @Override
                public void onStopTrackingTouch(Slider slider) {
                    mSeeking = false;
                    mHost.mediaSeek((long) slider.getValue());
                }
            });
            mSeek.addOnChangeListener(new Slider.OnChangeListener() {
                @Override
                public void onValueChange(Slider slider, float value, boolean fromUser) {
                    if (fromUser) setTimes((long) value, (long) slider.getValueTo());
                }
            });
        }
    }

    private boolean isLiveKind() {
        return kind == IslandController.KIND_TIMER || kind == IslandController.KIND_REC
                || kind == IslandController.KIND_NAV || kind == IslandController.KIND_GENERIC
                || kind == IslandController.KIND_ALARM;
    }

    private void wireLive() {
        if (isLiveKind()) button(mOpen, v -> mHost.openLive());
    }

    private void wireControls() {
        toggle(mWifi, v -> mHost.controls().toggleWifi());
        toggle(mBluetooth, v -> mHost.controls().toggleBluetooth());
        toggle(mDnd, v -> mHost.controls().toggleDnd());
        toggle(mFlashlight, v -> mHost.controls().toggleTorch());
        toggle(mRinger, v -> mHost.controls().cycleRinger());
        if (mBrightness != null) {
            styleSlider(mBrightness, true);
            mBrightness.addOnChangeListener(new Slider.OnChangeListener() {
                @Override
                public void onValueChange(Slider slider, float value, boolean fromUser) {
                    if (fromUser) mHost.controls().setBrightnessPosition(value, false);
                }
            });
            mBrightness.addOnSliderTouchListener(new Slider.OnSliderTouchListener() {
                @Override
                public void onStartTrackingTouch(Slider slider) {
                    mHost.controls().setTrackingBrightness(true);
                }

                @Override
                public void onStopTrackingTouch(Slider slider) {
                    mHost.controls().setBrightnessPosition(slider.getValue(), true);
                    mHost.controls().setTrackingBrightness(false);
                }
            });
        }
        if (mVolume != null) {
            styleSlider(mVolume, true);
            mVolume.addOnChangeListener(new Slider.OnChangeListener() {
                @Override
                public void onValueChange(Slider slider, float value, boolean fromUser) {
                    if (fromUser) mHost.controls().setVolume(Math.round(value));
                }
            });
            mVolume.addOnSliderTouchListener(new Slider.OnSliderTouchListener() {
                @Override
                public void onStartTrackingTouch(Slider slider) {
                    mHost.controls().setTrackingVolume(true);
                }

                @Override
                public void onStopTrackingTouch(Slider slider) {
                    mHost.controls().setTrackingVolume(false);
                }
            });
        }
    }

    private void button(MaterialButton b, View.OnClickListener l) {
        if (b == null) return;
        springCorners(b);
        b.setOnClickListener(l);
    }

    /** A toggle shows the real state only: clicking asks the system, the state comes back. */
    private void toggle(MaterialButton b, View.OnClickListener l) {
        if (b == null) return;
        springCorners(b);
        b.setToggleCheckedStateOnClick(false);
        int[][] states = {
            {-android.R.attr.state_enabled}, {android.R.attr.state_checked}, {}
        };
        b.setBackgroundTintList(new ColorStateList(states, new int[] {
            LoxyDesign.withAlpha(mControl, 0.5f), mAccent, mControl
        }));
        b.setIconTint(new ColorStateList(states, new int[] {
            LoxyDesign.withAlpha(mOnSurface, 0.38f), mOnAccent, mOnSurface
        }));
        b.setOnClickListener(l);
    }

    private void styleAccentButton(MaterialButton b, boolean filled) {
        if (b == null || !filled) return;
        b.setBackgroundTintList(ColorStateList.valueOf(mAccent));
        b.setIconTint(ColorStateList.valueOf(mOnAccent));
    }

    /** Press shape morph of the Material 3 Expressive button on Loxy's press spring. */
    private static void springCorners(MaterialButton b) {
        try {
            b.setCornerSpringForce(new SpringForce()
                    .setStiffness(LoxySprings.PRESS[0])
                    .setDampingRatio(LoxySprings.PRESS[1]));
        } catch (RuntimeException ignored) {
            // keep the component's own spring
        }
    }

    /**
     * Accent active track on the One UI control grey. {@code thick} sliders swell a little
     * while touched, driven by a spring on the track height.
     */
    private void styleSlider(Slider s, boolean thick) {
        s.setTrackActiveTintList(ColorStateList.valueOf(mAccent));
        s.setTrackInactiveTintList(ColorStateList.valueOf(mControl));
        s.setThumbTintList(ColorStateList.valueOf(mAccent));
        s.setTickActiveTintList(ColorStateList.valueOf(Color.TRANSPARENT));
        s.setTickInactiveTintList(ColorStateList.valueOf(Color.TRANSPARENT));
        s.setTrackIconActiveColor(ColorStateList.valueOf(mOnAccent));
        if (!thick) return;
        final int base = s.getTrackHeight();
        final int pressed = base + Math.round(6 * mDensity);
        final LoxySpringValue swell = new LoxySpringValue(base, LoxySprings.PRESS,
                (v, vel, settled) -> s.setTrackHeight(Math.round(v)));
        s.addOnSliderTouchListener(new Slider.OnSliderTouchListener() {
            @Override
            public void onStartTrackingTouch(Slider slider) {
                swell.animateTo(pressed);
            }

            @Override
            public void onStopTrackingTouch(Slider slider) {
                swell.animateTo(base);
            }
        });
    }

    // ------------------------------------------------------------- geometry

    /**
     * Places the header around the camera: the start wing ends {@code startW} px into the
     * content box, then a gap of {@code gapW} px over the camera, then the end wing.
     * {@code gapW <= 0} restores the plain row.
     */
    void setWings(int startW, int gapW, int endW) {
        if (mStart == null || mGap == null || mEnd == null) return;
        if (gapW <= 0) {
            mGap.setVisibility(View.GONE);
            mStart.setLayoutParams(copy(mStartLp));
            mEnd.setLayoutParams(copy(mEndLp));
            return;
        }
        ViewGroup.LayoutParams g = mGap.getLayoutParams();
        g.width = gapW;
        mGap.setLayoutParams(g);
        mGap.setVisibility(View.VISIBLE);
        LinearLayout.LayoutParams s = (LinearLayout.LayoutParams) copy(mStartLp);
        s.width = Math.max(0, startW);
        s.weight = 0;
        mStart.setLayoutParams(s);
        LinearLayout.LayoutParams e = (LinearLayout.LayoutParams) copy(mEndLp);
        e.width = Math.max(0, endW);
        e.weight = 0;
        e.setMarginStart(0);
        mEnd.setLayoutParams(e);
    }

    boolean hasWings() {
        return mStart != null && mGap != null && mEnd != null;
    }

    /** Natural (unclipped) width of the start wing, e.g. the caller and the call time. */
    int startNaturalWidth() {
        if (mStart == null || mStart.getVisibility() == View.GONE) return 0;
        int unspecified = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        mStart.measure(unspecified, unspecified);
        return mStart.getMeasuredWidth();
    }

    /** Natural (unclipped) width of the end wing, e.g. the "Gelen arama" label; 0 if none. */
    int endNaturalWidth() {
        if (mEnd == null || mEnd.getVisibility() == View.GONE) return 0;
        int unspecified = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        mEnd.measure(unspecified, unspecified);
        return mEnd.getMeasuredWidth();
    }

    /** Natural (unclipped) width of the whole panel, e.g. the half-stage call controls. */
    int naturalWidth() {
        int unspecified = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        root.measure(unspecified, unspecified);
        return root.getMeasuredWidth();
    }

    /**
     * True when the panel's height follows its content in the half stage too: every kind, so a
     * long title, a second line or large controls never get clipped (the stage's own height is
     * the minimum).
     */
    boolean wrapsHeight() {
        return stage == IslandController.STAGE_HALF;
    }

    private static ViewGroup.LayoutParams copy(ViewGroup.LayoutParams lp) {
        if (lp instanceof LinearLayout.LayoutParams) {
            return new LinearLayout.LayoutParams((LinearLayout.LayoutParams) lp);
        }
        return new ViewGroup.LayoutParams(lp);
    }

    // ---------------------------------------------------------------- binding

    void bind(IslandController.Content c) {
        mContent = c;
        if (stage == IslandController.STAGE_IDLE) {
            bindCompact(c);
            return;
        }
        switch (kind) {
            case IslandController.KIND_CALL:
                bindCall(c);
                break;
            case IslandController.KIND_MEDIA:
                bindMedia(c);
                break;
            case IslandController.KIND_TIMER:
            case IslandController.KIND_REC:
            case IslandController.KIND_NAV:
                bindLive(c);
                break;
            case IslandController.KIND_GENERIC:
            case IslandController.KIND_ALARM:
                bindGeneric(c);
                break;
            default:
                bindControls();
                break;
        }
    }

    /** The controls panel re-reads the system state. */
    void refreshControls() {
        if (stage != IslandController.STAGE_IDLE && kind == IslandController.KIND_CONTROLS) {
            bindControls();
        }
    }

    void detach() {
        mAttached = false;
        mHandler.removeCallbacksAndMessages(null);
        mPulse.stop();
        if (mTime != null) mTime.stop();
    }

    /** App colour of {@code c} for accents (progress, compact text), or the Loxy accent. */
    private int appColor(IslandController.Content c) {
        return c != null && c.color != 0 ? c.color : mAccent;
    }

    private void bindCompact(IslandController.Content c) {
        show(mArt, false);
        show(mTime, false);
        show(mText, false);
        show(mLevel, false);
        show(mRing, false);
        show(mEndIcon, false);
        show(mIcon, true);
        mIcon.setImageTintList(null);
        mIcon.setScaleX(1f);
        mIcon.setScaleY(1f);
        mIcon.setPadding(0, 0, 0, 0);
        switch (c.kind) {
            case IslandController.KIND_CALL:
                setIcon(mIcon, R.drawable.ic_island_call, mPositive);
                if (c.callConnectMs > 0 && !c.callIncoming) {
                    bindCallTime(mTime, c.callConnectMs);
                    mTime.setTextColor(mPositive);
                } else {
                    showText(mText, callStateText(c), mPositive);
                }
                break;
            case IslandController.KIND_MEDIA:
                show(mIcon, false);
                show(mArt, true);
                bindArt(mArt, c.art);
                show(mEndIcon, true);
                setIcon(mEndIcon, c.playing ? R.drawable.ic_island_music
                        : R.drawable.ic_island_pause, c.playing ? mAccent : mOnSurfaceVariant);
                break;
            case IslandController.KIND_TIMER:
                bindLiveIcon(mIcon, c.live);
                bindLiveTime(mTime, c.live, mOnSurface);
                break;
            case IslandController.KIND_REC: {
                mIcon.setImageResource(R.drawable.island_rec_dot);
                int p = Math.round(4 * mDensity);
                mIcon.setPadding(p, p, p, p);
                bindLiveTime(mTime, c.live, mOnSurface);
                break;
            }
            case IslandController.KIND_NAV:
                bindLiveIcon(mIcon, c.live);
                if (c.live != null) showText(mText, c.live.text, mOnSurface);
                break;
            case IslandController.KIND_GENERIC:
                bindLiveIcon(mIcon, c.live);
                bindCompactStatus(c);
                break;
            case IslandController.KIND_ALARM:
                setIcon(mIcon, R.drawable.ic_island_alarm, appColor(c));
                if (c.live != null) {
                    CharSequence t = !TextUtils.isEmpty(c.live.body) ? c.live.body : c.live.title;
                    showText(mText, t, appColor(c));
                }
                break;
            case IslandController.KIND_LEVEL:
                setIcon(mIcon, c.brightness ? R.drawable.ic_island_brightness
                        : (c.muted || c.level <= 0.001f ? R.drawable.ic_island_volume_off
                                : R.drawable.ic_island_speaker), mOnSurface);
                show(mLevel, true);
                mLevel.setIndicatorColor(mAccent);
                mLevel.setTrackColor(mControl);
                mLevel.setProgressCompat(Math.round((c.muted ? 0f : c.level) * 1000f), true);
                break;
            case IslandController.KIND_CHARGE:
                setIcon(mIcon, R.drawable.ic_island_charging, mPositive);
                showText(mText, percent(c.chargePct), mPositive);
                // item 145: a green level bar, like iOS charging in the Dynamic Island
                show(mLevel, true);
                mLevel.setIndicatorColor(mPositive);
                mLevel.setTrackColor(mControl);
                mLevel.setProgressCompat(Math.round(Math.max(0, c.chargePct) * 10f), true);
                break;
            case IslandController.KIND_BATTERY_LOW:
                setIcon(mIcon, R.drawable.ic_island_battery_alert, mNegative);
                showText(mText, percent(c.chargePct), mNegative);
                break;
            case IslandController.KIND_BT: {
                setIcon(mIcon, R.drawable.ic_island_headset, mAccent);
                CharSequence t = c.btName;
                if (c.btBattery >= 0) {
                    t = TextUtils.isEmpty(t) ? percent(c.btBattery)
                            : t + "  " + percent(c.btBattery);
                }
                if (TextUtils.isEmpty(t)) t = mCtx.getString(R.string.island_bt_connected);
                showText(mText, t, mOnSurface);
                break;
            }
            case IslandController.KIND_COVE: {
                setIcon(mIcon, R.drawable.ic_island_computer, mAccent);
                CharSequence t = c.btName;
                if (c.btBattery >= 0) {
                    t = TextUtils.isEmpty(t) ? percent(c.btBattery) : t + "  " + percent(c.btBattery);
                }
                if (TextUtils.isEmpty(t)) t = "PC";
                showText(mText, t, mOnSurface);
                break;
            }
            case IslandController.KIND_RINGER: {
                int icon;
                int label;
                if (c.ringerMode == AudioManager.RINGER_MODE_SILENT) {
                    icon = R.drawable.ic_island_ringer_mute;
                    label = R.string.island_ringer_silent;
                } else if (c.ringerMode == AudioManager.RINGER_MODE_VIBRATE) {
                    icon = R.drawable.ic_island_ringer_vibrate;
                    label = R.string.island_ringer_vibrate;
                } else {
                    icon = R.drawable.ic_island_ringer;
                    label = R.string.island_ringer_normal;
                }
                boolean silentish = c.ringerMode != AudioManager.RINGER_MODE_NORMAL;
                setIcon(mIcon, icon, silentish ? mNegative : mOnSurface);
                showText(mText, mCtx.getString(label), silentish ? mNegative : mOnSurface);
                break;
            }
            default:
                show(mIcon, false);
                break;
        }
    }

    /**
     * The trailing side of a generic activity in the compact capsule: its short critical text,
     * else a progress ring (with the percentage), else its chronometer, else the title.
     */
    private void bindCompactStatus(IslandController.Content c) {
        LiveActivity a = c.live;
        if (a == null) return;
        int color = appColor(c);
        if (!TextUtils.isEmpty(a.shortText)) {
            showText(mText, a.shortText, color);
            return;
        }
        if (a.hasProgress) {
            bindRing(mRing, a, color);
            float f = a.progressFraction();
            if (f >= 0f) showText(mText, percent(Math.round(f * 100f)), color);
            return;
        }
        if (a.hasTime()) {
            bindLiveTime(mTime, a, color);
            return;
        }
        showText(mText, a.title, color);
    }

    private void bindRing(CircularProgressIndicator ring, LiveActivity a, int color) {
        if (ring == null) return;
        if (a == null || !a.hasProgress) {
            show(ring, false);
            return;
        }
        ring.setIndicatorColor(color);
        ring.setTrackColor(mControl);
        boolean indeterminate = a.progressFraction() < 0f;
        if (ring.isIndeterminate() != indeterminate) {
            // Material switches the mode only while the indicator is not shown.
            ring.setVisibility(View.INVISIBLE);
            ring.setIndeterminate(indeterminate);
        }
        ring.setMax(1000);
        if (!indeterminate) {
            ring.setProgressCompat(Math.round(a.progressFraction() * 1000f), true);
        }
        show(ring, true);
    }

    // ------------------------------------------------------------------ call

    private void bindCall(IslandController.Content c) {
        boolean ringing = c.callIncoming;
        boolean connected = c.callConnectMs > 0 && !ringing;
        boolean telecom = c.call != null;
        setText(mTitle, c.callName);
        if (mTime != null) {
            if (connected) {
                bindCallTime(mTime, c.callConnectMs);
            } else {
                mTime.stop();
                show(mTime, false);
            }
        }
        if (stage == IslandController.STAGE_HALF) {
            if (mState != null) {
                if (connected) {
                    show(mState, false);
                } else {
                    showText(mState, callStateText(c), mOnSurfaceVariant);
                }
            }
        } else {
            CharSequence detail = connected ? c.callDetail
                    : joinDetail(callStateText(c), c.callDetail);
            if (TextUtils.isEmpty(detail)) {
                show(mState, false);
            } else {
                showText(mState, detail, mOnSurfaceVariant);
            }
            bindAvatar(c.callPhoto);
        }
        if (mMute != null) {
            show(mMute, telecom && !ringing);
            mMute.setChecked(c.callMuted);
            mMute.setIconResource(c.callMuted ? R.drawable.ic_island_mic_off
                    : R.drawable.ic_island_mic);
            mMute.setEnabled(c.callCanMute);
        }
        if (mSpeaker != null) {
            mSpeaker.setChecked(c.callSpeaker);
            mSpeaker.setEnabled(c.callCanSpeaker);
        }
        if (mKeypad != null) mKeypad.setEnabled(telecom && !ringing);
        if (mHold != null) {
            mHold.setChecked(c.callOnHold);
            mHold.setEnabled(c.callCanHold);
        }
        show(mControlsRow, telecom && !ringing);
        boolean canEnd = telecom || c.callHangUp != null || c.callDecline != null;
        if (mHangup != null) {
            show(mHangup, canEnd);
            mHangup.setContentDescription(mCtx.getString(ringing
                    ? R.string.island_call_decline : R.string.island_call_end));
        }
        show(mAnswer, ringing && (telecom || c.callAnswer != null));
    }

    private CharSequence callStateText(IslandController.Content c) {
        if (c.callIncoming) return mCtx.getString(R.string.island_call_incoming);
        switch (c.callState) {
            case Call.STATE_DIALING:
                return mCtx.getString(R.string.island_call_dialing);
            case Call.STATE_HOLDING:
                return mCtx.getString(R.string.island_call_on_hold);
            case Call.STATE_DISCONNECTING:
            case Call.STATE_DISCONNECTED:
                return mCtx.getString(R.string.island_call_ending);
            case Call.STATE_ACTIVE:
                return null;
            default:
                return mCtx.getString(R.string.island_call_connecting);
        }
    }

    private static CharSequence joinDetail(CharSequence a, CharSequence b) {
        if (TextUtils.isEmpty(a)) return b;
        if (TextUtils.isEmpty(b)) return a;
        return a + " · " + b;
    }

    private void bindAvatar(Uri photo) {
        if (mAvatar == null) return;
        if (photo != null && photo.equals(mPhotoUri)) return;
        mPhotoUri = photo;
        showAvatarIcon();
        if (photo == null) return;
        final Context app = mCtx.getApplicationContext();
        sLoader.execute(() -> {
            Bitmap bmp = null;
            try {
                ImageDecoder.Source src = ImageDecoder.createSource(app.getContentResolver(), photo);
                int px = Math.round(44 * mDensity);
                bmp = ImageDecoder.decodeBitmap(src, (decoder, info, s) -> {
                    decoder.setTargetSize(px, px);
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                });
            } catch (Exception | OutOfMemoryError e) {
                bmp = null;
            }
            final Bitmap result = bmp;
            mHandler.post(() -> {
                if (!mAttached || result == null || !photo.equals(mPhotoUri)) return;
                mAvatar.setImageTintList(null);
                mAvatar.setPadding(0, 0, 0, 0);
                mAvatar.setImageBitmap(result);
            });
        });
    }

    private void showAvatarIcon() {
        int p = Math.round(11 * mDensity);
        mAvatar.setPadding(p, p, p, p);
        mAvatar.setImageResource(R.drawable.ic_island_call);
        mAvatar.setImageTintList(ColorStateList.valueOf(mOnSurface));
    }

    private void bindCallTime(Chronometer t, long connectWallMs) {
        show(t, true);
        long base = SystemClock.elapsedRealtime() - (System.currentTimeMillis() - connectWallMs);
        t.setCountDown(false);
        t.setBase(base);
        t.start();
    }

    // ----------------------------------------------------------------- media

    private void bindMedia(IslandController.Content c) {
        setText(mTitle, c.title);
        if (mState != null) {
            CharSequence sub = !TextUtils.isEmpty(c.artist) ? c.artist : c.mediaApp;
            if (TextUtils.isEmpty(sub)) show(mState, false); else showText(mState, sub,
                    mOnSurfaceVariant);
        }
        bindArt(mArt, c.art);
        if (mPlay != null) {
            mPlay.setIconResource(c.playing ? R.drawable.ic_island_pause
                    : R.drawable.ic_island_play);
            mPlay.setContentDescription(mCtx.getString(c.playing ? R.string.island_media_pause
                    : R.string.island_media_play));
        }
        if (mPrev != null) mPrev.setEnabled(c.canPrev);
        if (mNext != null) mNext.setEnabled(c.canNext);
        if (mOpen != null) {
            if (c.mediaAppIcon != null) {
                mOpen.setIcon(c.mediaAppIcon);
                mOpen.setIconTint(null);
                mOpen.setIconSize(Math.round(28 * mDensity));
                show(mOpen, true);
            } else {
                show(mOpen, false);
            }
        }
        if (mSeek != null) {
            boolean seekable = c.duration > 0;
            show(mSeek, seekable);
            show(mTimesRow, seekable);
            mSeek.setEnabled(c.canSeek);
            mHandler.removeCallbacks(mPositionTick);
            if (seekable) {
                tickPosition();
            }
        }
    }

    private void tickPosition() {
        IslandController.Content c = mContent;
        if (!mAttached || mSeek == null || c == null || c.duration <= 0) return;
        long pos = c.position;
        if (c.playing && c.positionTime > 0) {
            pos += (long) ((SystemClock.elapsedRealtime() - c.positionTime) * c.speed);
        }
        pos = Math.max(0L, Math.min(c.duration, pos));
        if (!mSeeking) {
            if (mSeek.getValueTo() != (float) c.duration) {
                mSeek.setValueFrom(0f);
                mSeek.setValueTo((float) c.duration);
            }
            mSeek.setValue((float) pos);
            setTimes(pos, c.duration);
        }
        if (c.playing) mHandler.postDelayed(mPositionTick, 500);
    }

    private void setTimes(long pos, long duration) {
        if (mElapsed != null) mElapsed.setText(DateUtils.formatElapsedTime(pos / 1000L));
        if (mRemaining != null) {
            mRemaining.setText("−" + DateUtils.formatElapsedTime(
                    Math.max(0L, duration - pos) / 1000L));
        }
    }

    private void bindArt(ShapeableImageView v, Bitmap art) {
        if (v == null) return;
        if (art != null) {
            v.setPadding(0, 0, 0, 0);
            v.setImageTintList(null);
            v.setImageBitmap(art);
        } else {
            int p = Math.max(0, v.getLayoutParams().width / 5);
            v.setPadding(p, p, p, p);
            v.setImageResource(R.drawable.ic_island_music);
            v.setImageTintList(ColorStateList.valueOf(mOnSurface));
        }
    }

    // ------------------------------------------------------------ live activity

    private void bindLive(IslandController.Content c) {
        LiveActivity live = c.live;
        if (live == null) return;
        if (kind == IslandController.KIND_REC) {
            mIcon.setImageResource(R.drawable.island_rec_dot);
            mIcon.setImageTintList(null);
            int p = Math.round((stage == IslandController.STAGE_FULL ? 12 : 6) * mDensity);
            mIcon.setPadding(p, p, p, p);
        } else {
            bindLiveIcon(mIcon, live);
        }
        CharSequence title;
        if (kind == IslandController.KIND_REC) {
            title = mCtx.getString(R.string.island_recording);
        } else if (kind == IslandController.KIND_TIMER && !TextUtils.isEmpty(live.text)) {
            title = live.text;
        } else {
            title = live.label;
        }
        setText(mTitle, title);
        if (kind == IslandController.KIND_NAV) {
            if (mTime != null) {
                mTime.stop();
                show(mTime, false);
            }
            if (stage == IslandController.STAGE_HALF) {
                showText(mText, live.text, mOnSurface);
            } else {
                showText(mState, live.text, mOnSurfaceVariant);
            }
        } else {
            bindLiveTime(mTime, live, kind == IslandController.KIND_REC
                    ? mNegative : mOnSurface);
            if (mState != null) {
                showText(mState, mCtx.getString(live.isRunning() ? R.string.island_live_running
                        : R.string.island_live_paused), mOnSurfaceVariant);
            }
        }
        if (mActions != null) bindActions(live, Integer.MAX_VALUE, mAccent);
    }

    /** Generic template (any app) and the ringing alarm, half and full stages. */
    private void bindGeneric(IslandController.Content c) {
        LiveActivity a = c.live;
        if (a == null) return;
        int color = appColor(c);
        boolean full = stage == IslandController.STAGE_FULL;
        if (kind == IslandController.KIND_ALARM) {
            setIcon(mIcon, R.drawable.ic_island_alarm, color);
        } else {
            bindLiveIcon(mIcon, a);
        }
        CharSequence title = a.title;
        if (kind == IslandController.KIND_ALARM && TextUtils.isEmpty(title)) {
            title = mCtx.getString(R.string.island_alarm);
        }
        setText(mTitle, title);
        if (mApp != null) {
            CharSequence app = a.label;
            if (!TextUtils.isEmpty(a.subText)) app = joinDetail(app, a.subText);
            showText(mApp, app, mOnSurfaceVariant);
        }
        // Half: one line of text under the title. Full: the whole text below the header.
        if (full) {
            showText(mBody, a.body, mOnSurfaceVariant);
        } else {
            showText(mState, !TextUtils.isEmpty(a.body) ? a.body : a.subText, mOnSurfaceVariant);
        }

        // Status on the other side of the camera: short text > percent / ring > time.
        show(mRing, false);
        show(mText, false);
        if (mTime != null) {
            mTime.stop();
            show(mTime, false);
        }
        float f = a.progressFraction();
        if (!TextUtils.isEmpty(a.shortText)) {
            showText(mText, a.shortText, color);
        } else if (a.hasProgress && a.segLengths.length == 0 && !full) {
            bindRing(mRing, a, color);
            if (f >= 0f) showText(mText, percent(Math.round(f * 100f)), color);
        } else if (a.hasProgress && f >= 0f) {
            showText(mText, percent(Math.round(f * 100f)), color);
        } else if (a.hasTime()) {
            bindLiveTime(mTime, a, color);
        }

        // The bar: always in full; in half only for segmented ProgressStyle (the ring shows
        // plain progress there).
        if (mProgress != null) {
            boolean bar = a.hasProgress && (full || a.segLengths.length > 0);
            if (bar) {
                mProgress.setThickness(Math.round((full ? 8 : 5) * mDensity));
                mProgress.bind(a, color, mControl);
            } else {
                show(mProgress, false);
            }
        }
        if (mActions != null) bindActions(a, full ? Integer.MAX_VALUE : HALF_ACTIONS, color);
    }

    /**
     * Shows up to {@code max} of the notification's own actions (its title and PendingIntent)
     * as Material 3 tonal buttons; the "open" button stays last when the layout has one.
     */
    private void bindActions(LiveActivity live, int max, int color) {
        if (live.actions == mBoundActions && color == mBoundActionColor) {
            updateActionsVisibility(live);
            return;
        }
        mBoundActions = live.actions;
        mBoundActionColor = color;
        for (View v : mActionButtons) mActions.removeView(v);
        mActionButtons.clear();
        LayoutInflater inflater = LayoutInflater.from(mCtx);
        int index = 0;
        int count = 0;
        boolean group = mActions instanceof MaterialButtonGroup;
        for (Notification.Action a : live.actions) {
            if (count++ >= max) break;
            MaterialButton b = (MaterialButton) inflater.inflate(R.layout.island_action_button,
                    mActions, false);
            b.setText(a.title);
            if (group && b.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                // The button group spaces its children itself.
                ((ViewGroup.MarginLayoutParams) b.getLayoutParams()).setMarginEnd(0);
            }
            if (index == 0 && kind != IslandController.KIND_TIMER
                    && kind != IslandController.KIND_REC && kind != IslandController.KIND_NAV) {
                // The first action carries the app colour (One UI: one emphasised action).
                b.setBackgroundTintList(ColorStateList.valueOf(color));
                b.setTextColor(onColor(color));
            }
            final PendingIntent pi = a.actionIntent;
            button(b, v -> mHost.sendLiveAction(pi));
            mActions.addView(b, index++);
            mActionButtons.add(b);
        }
        updateActionsVisibility(live);
    }

    private void updateActionsVisibility(LiveActivity live) {
        boolean open = mOpen != null && live.contentIntent != null;
        show(mOpen, open);
        show(mActions, open || !mActionButtons.isEmpty());
    }

    private void bindLiveIcon(ImageView v, LiveActivity live) {
        if (v == null) return;
        if (live == null || live.icon == null) {
            v.setImageDrawable(null);
            return;
        }
        v.setImageDrawable(live.icon);
        v.setImageTintList(live.iconTinted ? ColorStateList.valueOf(mOnSurface) : null);
    }

    private void bindLiveTime(Chronometer t, LiveActivity live, int color) {
        if (t == null) return;
        if (live == null || !live.hasTime()) {
            t.stop();
            show(t, false);
            return;
        }
        show(t, true);
        t.setTextColor(color);
        t.setCountDown(live.isCountDown());
        t.setBase(live.chronometerBase());
        if (live.isRunning()) {
            t.start();
        } else {
            t.stop();
        }
    }

    // --------------------------------------------------------------- controls

    private void bindControls() {
        IslandControls ctl = mHost.controls();
        bindShortcuts(ctl);
        if (mWifi != null) {
            mWifi.setEnabled(ctl.wifiAvailable());
            mWifi.setChecked(ctl.wifiOn());
        }
        if (mBluetooth != null) {
            mBluetooth.setEnabled(ctl.bluetoothAvailable());
            mBluetooth.setChecked(ctl.bluetoothOn());
        }
        if (mDnd != null) mDnd.setChecked(ctl.dndOn());
        if (mFlashlight != null) {
            mFlashlight.setEnabled(ctl.torchAvailable());
            mFlashlight.setChecked(ctl.torchOn());
        }
        if (mRinger != null) {
            int mode = ctl.ringerMode();
            int icon;
            int label;
            if (mode == AudioManager.RINGER_MODE_SILENT) {
                icon = R.drawable.ic_island_ringer_mute;
                label = R.string.island_ringer_silent;
            } else if (mode == AudioManager.RINGER_MODE_VIBRATE) {
                icon = R.drawable.ic_island_ringer_vibrate;
                label = R.string.island_ringer_vibrate;
            } else {
                icon = R.drawable.ic_island_ringer;
                label = R.string.island_ringer_normal;
            }
            mRinger.setIconResource(icon);
            mRinger.setCheckable(true);
            mRinger.setChecked(mode != AudioManager.RINGER_MODE_SILENT);
            mRinger.setContentDescription(mCtx.getString(label));
            if (mRingerLabel != null) mRingerLabel.setText(label);
        }
        if (mBrightness != null && !mBrightness.isPressed()) {
            mBrightness.setValue(clamp(ctl.brightnessPosition(), 0f, 1f));
        }
        if (mVolume != null && !mVolume.isPressed()) {
            int min = ctl.volumeMin();
            int max = Math.max(min + 1, ctl.volumeMax());
            if (mVolume.getValueFrom() != min || mVolume.getValueTo() != max) {
                mVolume.setValueFrom(Math.min(min, mVolume.getValueFrom()));
                mVolume.setValueTo(max);
                mVolume.setValueFrom(min);
            }
            int v = ctl.volumeMuted() ? min : ctl.volume();
            mVolume.setValue(clamp(v, min, max));
            mVolume.setTrackIconActiveStart(v <= min ? R.drawable.ic_island_volume_off
                    : R.drawable.ic_island_music);
        }
    }

    // --------------------------------- user chosen controls (loxy_island_controls)

    private final java.util.List<android.util.Pair<IslandShortcuts.Item, MaterialButton>>
            mShortcuts = new java.util.ArrayList<>();

    /** Replaces the stock toggles with the user's controls, in the user's order. */
    private void populateShortcuts() {
        if (kind != IslandController.KIND_CONTROLS) return;
        boolean half = stage == IslandController.STAGE_HALF;
        java.util.List<IslandShortcuts.Item> items = IslandShortcuts.load(
                mCtx.getContentResolver(), half ? IslandShortcuts.HALF : IslandShortcuts.FULL);
        if (items == null) return; // not customised: the stock layout stays
        LayoutInflater inf = LayoutInflater.from(mCtx);
        if (half) {
            if (!(mStart instanceof ViewGroup) || !(mEnd instanceof ViewGroup)) return;
            ViewGroup start = (ViewGroup) mStart;
            ViewGroup end = (ViewGroup) mEnd;
            start.removeAllViews();
            end.removeAllViews();
            // Around the camera: the first half of the controls left of it, the rest right.
            int split = (items.size() + 1) / 2;
            for (int i = 0; i < items.size(); i++) {
                ViewGroup parent = i < split ? start : end;
                MaterialButton b = (MaterialButton) inf.inflate(
                        R.layout.island_shortcut_button, parent, false);
                setupShortcut(b, items.get(i));
                parent.addView(b);
            }
            bindShortcuts(mHost.controls());
            return;
        }
        View toggles = root.findViewById(R.id.island_toggles);
        if (toggles == null || !(toggles.getParent() instanceof ViewGroup)) return;
        ViewGroup parent = (ViewGroup) toggles.getParent();
        int index = parent.indexOfChild(toggles);
        parent.removeView(toggles);
        final int perRow = 5;
        for (int r = 0; r * perRow < items.size(); r++) {
            android.widget.LinearLayout row = new android.widget.LinearLayout(mCtx);
            row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
            for (int i = r * perRow; i < r * perRow + perRow; i++) {
                if (i >= items.size()) {
                    // Keep the cells of a short last row the same width as above.
                    row.addView(new View(mCtx), new android.widget.LinearLayout.LayoutParams(
                            0, 1, 1f));
                    continue;
                }
                View cell = inf.inflate(R.layout.island_shortcut_cell, row, false);
                MaterialButton b = cell.findViewById(R.id.island_shortcut_button);
                TextView label = cell.findViewById(R.id.island_shortcut_label);
                setupShortcut(b, items.get(i));
                label.setText(IslandShortcuts.label(mCtx, items.get(i)));
                row.addView(cell);
            }
            parent.addView(row, index + r, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        bindShortcuts(mHost.controls());
    }

    private void setupShortcut(MaterialButton b, IslandShortcuts.Item item) {
        if (IslandShortcuts.TYPE_TILE.equals(item.type)) {
            b.setIconResource(IslandShortcuts.tileIcon(item.id));
            b.setCheckable(true);
            b.setContentDescription(IslandShortcuts.tileLabel(item.id));
            toggle(b, v -> mHost.controls().toggleTile(item.id));
        } else {
            android.graphics.drawable.Drawable d = IslandShortcuts.icon(mCtx, item);
            if (d != null) {
                b.setIcon(d);
                b.setIconTint(null); // the app's own colours
                b.setIconSize(Math.round(28 * mDensity));
            } else {
                b.setIconResource(R.drawable.ic_island_open);
            }
            b.setContentDescription(IslandShortcuts.label(mCtx, item));
            button(b, v -> mHost.launchItem(item));
        }
        mShortcuts.add(new android.util.Pair<>(item, b));
    }

    private void bindShortcuts(IslandControls ctl) {
        for (android.util.Pair<IslandShortcuts.Item, MaterialButton> p : mShortcuts) {
            IslandShortcuts.Item item = p.first;
            if (!IslandShortcuts.TYPE_TILE.equals(item.type)) continue;
            MaterialButton b = p.second;
            b.setEnabled(ctl.tileAvailable(item.id));
            b.setChecked(ctl.tileOn(item.id));
            if ("ringer".equals(item.id)) {
                int mode = ctl.ringerMode();
                b.setIconResource(mode == AudioManager.RINGER_MODE_SILENT
                        ? R.drawable.ic_island_ringer_mute
                        : mode == AudioManager.RINGER_MODE_VIBRATE
                                ? R.drawable.ic_island_ringer_vibrate
                                : R.drawable.ic_island_ringer);
            }
        }
    }

    // ---------------------------------------------------------------- helpers

    private void setIcon(ImageView v, int res, int tint) {
        if (v == null) return;
        v.setImageResource(res);
        v.setImageTintList(ColorStateList.valueOf(tint));
    }

    private static void setText(TextView v, CharSequence text) {
        if (v != null) v.setText(text);
    }

    private static void showText(TextView v, CharSequence text, int color) {
        if (v == null) return;
        if (TextUtils.isEmpty(text)) {
            v.setVisibility(View.GONE);
            return;
        }
        v.setText(text);
        v.setTextColor(color);
        v.setVisibility(View.VISIBLE);
    }

    private static void show(View v, boolean visible) {
        if (v != null) v.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    private String percent(int pct) {
        // Turkish puts the percent sign first ("%45").
        return mCtx.getString(R.string.island_percent, pct);
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    /** Text / icon colour on top of {@code bg}. */
    static int onColor(int bg) {
        return Color.luminance(bg) > 0.45f ? 0xFF101114 : 0xFFFFFFFF;
    }
}
