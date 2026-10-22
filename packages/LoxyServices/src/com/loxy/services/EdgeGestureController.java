/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.annotation.SuppressLint;
import android.app.StatusBarManager;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.graphics.PixelFormat;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.hardware.input.InputManager;
import android.os.Handler;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.UserHandle;
import android.util.ArrayMap;
import android.util.Log;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.InputDevice;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;

import com.android.internal.util.ScreenshotHelper;
import com.loxy.common.LoxyKeys;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * One Hand Operation+ equivalent: swipe up or down along the left / right screen edge to run
 * an action. loxy_edge_gestures = JSON {"left_up", "left_down", "right_up", "right_down"} with
 * none | back | home | recents | notifications | quick_settings | screenshot | flashlight | lock.
 *
 * While at least one action is set, a thin invisible strip is added on that side, only over
 * the middle 40 % of the screen height. The strips react to vertical swipes only: SystemUI's
 * back gesture reads the same touches through its input monitor and takes over (pilfers) any
 * horizontal swipe, so Back keeps working everywhere, including inside the strips. With every
 * action off the strips are removed. Runs as the system uid: key injection (INJECT_EVENTS),
 * the shade (EXPAND_STATUS_BAR), SystemUI's screenshot service and goToSleep (DEVICE_POWER).
 */
final class EdgeGestureController {
    private static final String TAG = "LoxyEdgeGestures";

    static final String LEFT_UP = "left_up";
    static final String LEFT_DOWN = "left_down";
    static final String RIGHT_UP = "right_up";
    static final String RIGHT_DOWN = "right_down";

    static final String NONE = "none";
    static final String BACK = "back";
    static final String HOME = "home";
    static final String RECENTS = "recents";
    static final String NOTIFICATIONS = "notifications";
    static final String QUICK_SETTINGS = "quick_settings";
    static final String SCREENSHOT = "screenshot";
    static final String FLASHLIGHT = "flashlight";
    static final String LOCK = "lock";

    /** Strip width: narrow, inside the system back gesture inset. */
    private static final float STRIP_DP = 14f;
    /** The strips cover the middle 40 % of the screen height. */
    private static final float BAND = 0.40f;
    /** Vertical travel that arms the action (released past it, the action runs). */
    private static final float TRIGGER_DP = 36f;
    /** The screenshot waits for the finger to leave and the haptic to finish. */
    private static final long SCREENSHOT_DELAY_MS = 250;

    private final Context mContext;
    private final Handler mHandler;
    private final ContentResolver mResolver;
    private final WindowManager mWm;
    private final ArrayMap<String, String> mActions = new ArrayMap<>();
    private Strip mLeft;
    private Strip mRight;

    private CameraManager mCamera;
    private String mTorchId;
    private boolean mTorchOn;
    private boolean mTorchCallback;

    EdgeGestureController(Context context, Handler mainHandler) {
        mContext = context;
        mHandler = mainHandler;
        mResolver = context.getContentResolver();
        mWm = context.getSystemService(WindowManager.class);
    }

    void start() {
        mResolver.registerContentObserver(LoxyKeys.uri(LoxyKeys.EDGE_GESTURES), false,
                new ContentObserver(mHandler) {
                    @Override
                    public void onChange(boolean selfChange) {
                        reload();
                    }
                }, UserHandle.USER_ALL);
        // Rotation / size changes: the middle band follows the new height.
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                if (mLeft != null) mLeft.relayout();
                if (mRight != null) mRight.relayout();
            }
        }, new IntentFilter(Intent.ACTION_CONFIGURATION_CHANGED), null, mHandler,
                Context.RECEIVER_EXPORTED);
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                reload();
            }
        }, new IntentFilter(Intent.ACTION_USER_SWITCHED), null, mHandler,
                Context.RECEIVER_EXPORTED);
        reload();
    }

    private void reload() {
        mActions.clear();
        String json = LoxyKeys.getString(mResolver, LoxyKeys.EDGE_GESTURES, "");
        if (!json.isEmpty()) {
            try {
                JSONObject o = new JSONObject(json);
                for (String slot : new String[] {LEFT_UP, LEFT_DOWN, RIGHT_UP, RIGHT_DOWN}) {
                    String a = o.optString(slot, NONE);
                    if (isAction(a)) mActions.put(slot, a);
                }
            } catch (JSONException e) {
                Log.w(TAG, "Invalid " + LoxyKeys.EDGE_GESTURES, e);
            }
        }
        boolean left = mActions.containsKey(LEFT_UP) || mActions.containsKey(LEFT_DOWN);
        boolean right = mActions.containsKey(RIGHT_UP) || mActions.containsKey(RIGHT_DOWN);
        mLeft = setStrip(mLeft, true, left);
        mRight = setStrip(mRight, false, right);
        if (mActions.containsValue(FLASHLIGHT)) ensureTorch();
    }

    private static boolean isAction(String a) {
        switch (a) {
            case BACK:
            case HOME:
            case RECENTS:
            case NOTIFICATIONS:
            case QUICK_SETTINGS:
            case SCREENSHOT:
            case FLASHLIGHT:
            case LOCK:
                return true;
            default:
                return false;
        }
    }

    private Strip setStrip(Strip strip, boolean left, boolean wanted) {
        if (wanted && strip == null) {
            Strip s = new Strip(mContext, left);
            try {
                mWm.addView(s, s.layoutParams());
                return s;
            } catch (RuntimeException e) {
                Log.w(TAG, "Unable to add the edge strip", e);
                return null;
            }
        }
        if (!wanted && strip != null) {
            try {
                mWm.removeView(strip);
            } catch (RuntimeException ignored) {
                // already gone
            }
            return null;
        }
        return strip;
    }

    // ------------------------------------------------------------------ actions

    private void perform(String slot) {
        String action = mActions.get(slot);
        if (action == null) return;
        try {
            switch (action) {
                case BACK:
                    injectKey(KeyEvent.KEYCODE_BACK);
                    break;
                case HOME:
                    injectKey(KeyEvent.KEYCODE_HOME);
                    break;
                case RECENTS:
                    injectKey(KeyEvent.KEYCODE_APP_SWITCH);
                    break;
                case NOTIFICATIONS: {
                    StatusBarManager sbm = mContext.getSystemService(StatusBarManager.class);
                    if (sbm != null) sbm.expandNotificationsPanel();
                    break;
                }
                case QUICK_SETTINGS: {
                    StatusBarManager sbm = mContext.getSystemService(StatusBarManager.class);
                    if (sbm != null) sbm.expandSettingsPanel();
                    break;
                }
                case SCREENSHOT:
                    mHandler.postDelayed(this::takeScreenshot, SCREENSHOT_DELAY_MS);
                    break;
                case FLASHLIGHT:
                    toggleTorch();
                    break;
                case LOCK: {
                    PowerManager pm = mContext.getSystemService(PowerManager.class);
                    if (pm != null) pm.goToSleep(SystemClock.uptimeMillis());
                    break;
                }
                default:
                    break;
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Edge action " + action + " failed", e);
        }
    }

    /** A virtual key press, as a navigation bar button would send it. */
    private void injectKey(int code) {
        InputManager im = mContext.getSystemService(InputManager.class);
        if (im == null) return;
        long now = SystemClock.uptimeMillis();
        int flags = KeyEvent.FLAG_FROM_SYSTEM | KeyEvent.FLAG_VIRTUAL_HARD_KEY;
        KeyEvent down = new KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0, 0,
                KeyCharacterMap.VIRTUAL_KEYBOARD, 0, flags, InputDevice.SOURCE_KEYBOARD);
        KeyEvent up = KeyEvent.changeAction(down, KeyEvent.ACTION_UP);
        im.injectInputEvent(down, InputManager.INJECT_INPUT_EVENT_MODE_ASYNC);
        im.injectInputEvent(up, InputManager.INJECT_INPUT_EVENT_MODE_ASYNC);
    }

    /** SystemUI's screenshot service, the same path the power + volume chord uses. */
    private void takeScreenshot() {
        try {
            new ScreenshotHelper(mContext).takeScreenshot(
                    WindowManager.ScreenshotSource.SCREENSHOT_OTHER, mHandler, null);
        } catch (RuntimeException e) {
            Log.w(TAG, "Screenshot failed", e);
        }
    }

    private void ensureTorch() {
        if (mTorchCallback) return;
        mCamera = mContext.getSystemService(CameraManager.class);
        if (mCamera == null) return;
        try {
            for (String id : mCamera.getCameraIdList()) {
                CameraCharacteristics cc = mCamera.getCameraCharacteristics(id);
                Boolean flash = cc.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer facing = cc.get(CameraCharacteristics.LENS_FACING);
                if (Boolean.TRUE.equals(flash) && facing != null
                        && facing == CameraCharacteristics.LENS_FACING_BACK) {
                    mTorchId = id;
                    break;
                }
            }
            if (mTorchId == null) return;
            mCamera.registerTorchCallback(new CameraManager.TorchCallback() {
                @Override
                public void onTorchModeChanged(String cameraId, boolean enabled) {
                    if (cameraId.equals(mTorchId)) mTorchOn = enabled;
                }
            }, mHandler);
            mTorchCallback = true;
        } catch (CameraAccessException | RuntimeException e) {
            Log.w(TAG, "No flashlight", e);
        }
    }

    private void toggleTorch() {
        ensureTorch();
        if (mCamera == null || mTorchId == null) return;
        try {
            mCamera.setTorchMode(mTorchId, !mTorchOn);
        } catch (CameraAccessException | RuntimeException e) {
            Log.w(TAG, "Unable to switch the flashlight", e);
        }
    }

    // -------------------------------------------------------------------- strip

    /** An invisible touch strip on one edge; vertical swipes only. */
    @SuppressLint("ViewConstructor")
    private final class Strip extends View {
        private final boolean mLeftEdge;
        private final float mTrigger;
        private final int mSlop;
        private float mDownX;
        private float mDownY;
        private boolean mTracking;
        /** 0 = not armed, -1 = up armed, 1 = down armed. */
        private int mArmed;

        Strip(Context c, boolean left) {
            super(c);
            mLeftEdge = left;
            mTrigger = TRIGGER_DP * c.getResources().getDisplayMetrics().density;
            mSlop = ViewConfiguration.get(c).getScaledTouchSlop();
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        WindowManager.LayoutParams layoutParams() {
            float density = getResources().getDisplayMetrics().density;
            int height;
            try {
                height = mWm.getCurrentWindowMetrics().getBounds().height();
            } catch (RuntimeException e) {
                height = getResources().getDisplayMetrics().heightPixels;
            }
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    Math.round(STRIP_DP * density), Math.round(height * BAND),
                    WindowManager.LayoutParams.TYPE_NAVIGATION_BAR_PANEL,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = (mLeftEdge ? Gravity.LEFT : Gravity.RIGHT) | Gravity.CENTER_VERTICAL;
            lp.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            lp.setFitInsetsTypes(0);
            // Invisible system UI: apps under it must not treat their touches as obscured.
            lp.setTrustedOverlay();
            lp.setTitle(mLeftEdge ? "LoxyEdgeGestureLeft" : "LoxyEdgeGestureRight");
            return lp;
        }

        void relayout() {
            if (!isAttachedToWindow()) return;
            try {
                mWm.updateViewLayout(this, layoutParams());
            } catch (RuntimeException e) {
                Log.w(TAG, "Unable to update the edge strip", e);
            }
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    mDownX = e.getRawX();
                    mDownY = e.getRawY();
                    mTracking = true;
                    mArmed = 0;
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    if (!mTracking) return true;
                    float dx = e.getRawX() - mDownX;
                    float dy = e.getRawY() - mDownY;
                    if (Math.abs(dx) > mSlop && Math.abs(dx) > Math.abs(dy)) {
                        // Horizontal: that is the system back gesture, not ours.
                        mTracking = false;
                        mArmed = 0;
                        return true;
                    }
                    int dir = 0;
                    if (Math.abs(dy) > mTrigger && Math.abs(dy) > 1.5f * Math.abs(dx)) {
                        dir = dy < 0 ? -1 : 1;
                    }
                    if (dir != mArmed) {
                        if (dir != 0 && action(dir) != null) {
                            performHapticFeedback(HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE);
                            mArmed = dir;
                        } else if (mArmed != 0) {
                            performHapticFeedback(
                                    HapticFeedbackConstants.GESTURE_THRESHOLD_DEACTIVATE);
                            mArmed = 0;
                        }
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    if (mTracking && mArmed != 0) {
                        String slot = slot(mArmed);
                        mHandler.post(() -> perform(slot));
                    }
                    mTracking = false;
                    mArmed = 0;
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    // SystemUI pilfered the pointer for Back.
                    mTracking = false;
                    mArmed = 0;
                    return true;
                default:
                    return true;
            }
        }

        private String slot(int dir) {
            if (mLeftEdge) return dir < 0 ? LEFT_UP : LEFT_DOWN;
            return dir < 0 ? RIGHT_UP : RIGHT_DOWN;
        }

        private String action(int dir) {
            return mActions.get(slot(dir));
        }
    }
}
