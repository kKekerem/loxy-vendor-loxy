/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.app.StatusBarManager;
import android.content.Context;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.hardware.input.InputManager;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;
import android.view.InputDevice;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.WindowManager;

import com.android.internal.util.ScreenshotHelper;

/**
 * The action runner shared by every Loxy gesture: edge gestures (loxy_edge_gestures), back tap
 * (loxy_back_tap) and the Kestirmeler (Shortcuts) steps that are plain system actions.
 *
 * <p>Gesture action values: none | back | home | recents | notifications | quick_settings |
 * screenshot | flashlight | lock, or "shortcut:&lt;id&gt;" to run a Kestirmeler shortcut through
 * {@link ShortcutRunner}.
 *
 * <p>Runs as the system uid: key injection (INJECT_EVENTS), the shade (EXPAND_STATUS_BAR),
 * SystemUI's screenshot service, the torch and goToSleep (DEVICE_POWER). Callable from any
 * thread; window and shade work is posted to the main thread.
 */
final class LoxyActions {
    private static final String TAG = "LoxyActions";

    static final String NONE = "none";
    static final String BACK = "back";
    static final String HOME = "home";
    static final String RECENTS = "recents";
    static final String NOTIFICATIONS = "notifications";
    static final String QUICK_SETTINGS = "quick_settings";
    static final String SCREENSHOT = "screenshot";
    static final String FLASHLIGHT = "flashlight";
    static final String LOCK = "lock";
    /** Item 53: the camera (the secure camera over the lock screen) and the iPhone-like ring / vibrate switch. */
    static final String CAMERA = "camera";
    static final String SILENT = "silent";
    /** "shortcut:&lt;id&gt;" runs a Kestirmeler shortcut. */
    static final String SHORTCUT_PREFIX = "shortcut:";

    /** Torch modes for {@link #setTorch(int)}. */
    static final int TORCH_OFF = 0;
    static final int TORCH_ON = 1;
    static final int TORCH_TOGGLE = 2;

    /** The screenshot waits for the finger to leave and the haptic to finish. */
    private static final long SCREENSHOT_DELAY_MS = 250;

    private static LoxyActions sInstance;

    private final Context mContext;
    private final Handler mMain;

    private CameraManager mCamera;
    private String mTorchId;
    private volatile boolean mTorchOn;
    private boolean mTorchCallback;
    private boolean mTorchScanned;

    static synchronized LoxyActions get(Context context) {
        if (sInstance == null) sInstance = new LoxyActions(context.getApplicationContext());
        return sInstance;
    }

    private LoxyActions(Context context) {
        mContext = context;
        mMain = new Handler(Looper.getMainLooper());
    }

    /** True when {@code a} is an action that does something (not none, not unknown). */
    static boolean isAction(String a) {
        if (a == null) return false;
        switch (a) {
            case BACK:
            case HOME:
            case RECENTS:
            case NOTIFICATIONS:
            case QUICK_SETTINGS:
            case SCREENSHOT:
            case FLASHLIGHT:
            case LOCK:
            case CAMERA:
            case SILENT:
                return true;
            default:
                return shortcutId(a) != null;
        }
    }

    /** The shortcut id of a "shortcut:&lt;id&gt;" action, else null. */
    static String shortcutId(String a) {
        if (a == null || !a.startsWith(SHORTCUT_PREFIX)) return null;
        String id = a.substring(SHORTCUT_PREFIX.length()).trim();
        return id.isEmpty() ? null : id;
    }

    /** Readies what an action needs ahead of time (the flashlight camera). */
    void prepare(String action) {
        if (FLASHLIGHT.equals(action)) mMain.post(this::ensureTorch);
    }

    /**
     * Runs a gesture action. {@code source} only names the caller in the log (and for
     * shortcuts, in the runner), for example "edge:left_up" or "backtap:double".
     */
    void perform(String action, String source) {
        if (!isAction(action)) return;
        String id = shortcutId(action);
        if (id != null) {
            ShortcutRunner.get(mContext).run(id, source);
            return;
        }
        mMain.post(() -> performNow(action, source));
    }

    private void performNow(String action, String source) {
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
                case NOTIFICATIONS:
                    expandNotifications();
                    break;
                case QUICK_SETTINGS:
                    expandQuickSettings();
                    break;
                case SCREENSHOT:
                    screenshot();
                    break;
                case FLASHLIGHT:
                    setTorch(TORCH_TOGGLE);
                    break;
                case LOCK:
                    lockScreen();
                    break;
                case CAMERA:
                    openCamera();
                    break;
                case SILENT:
                    toggleSilent();
                    break;
                default:
                    break;
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Action " + action + " from " + source + " failed", e);
        }
    }

    // ------------------------------------------------------------------ primitives

    /** The camera app; over the lock screen its secure mode (no access to the gallery without unlocking). */
    void openCamera() {
        android.app.KeyguardManager km = mContext.getSystemService(android.app.KeyguardManager.class);
        boolean locked = km != null && km.isKeyguardLocked();
        android.content.Intent i = new android.content.Intent(locked
                ? android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE
                : android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA);
        i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            mContext.startActivityAsUser(i, android.os.UserHandle.CURRENT);
        } catch (android.content.ActivityNotFoundException e) {
            Log.w(TAG, "No camera app", e);
        }
    }

    /**
     * Ring <-> vibrate, like the iPhone's ring / silent switch. Never total silence or Do Not Disturb (a phone left
     * in DND missed calls for days, 17 Nov).
     */
    void toggleSilent() {
        android.media.AudioManager am = mContext.getSystemService(android.media.AudioManager.class);
        if (am == null) return;
        am.setRingerMode(am.getRingerMode() == android.media.AudioManager.RINGER_MODE_NORMAL
                ? android.media.AudioManager.RINGER_MODE_VIBRATE
                : android.media.AudioManager.RINGER_MODE_NORMAL);
    }

    /** A virtual key press, as a navigation bar button would send it. */
    void injectKey(int code) {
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

    void expandNotifications() {
        mMain.post(() -> {
            StatusBarManager sbm = mContext.getSystemService(StatusBarManager.class);
            if (sbm != null) sbm.expandNotificationsPanel();
        });
    }

    void expandQuickSettings() {
        mMain.post(() -> {
            StatusBarManager sbm = mContext.getSystemService(StatusBarManager.class);
            if (sbm != null) sbm.expandSettingsPanel();
        });
    }

    /** SystemUI's screenshot service, the same path the power + volume chord uses. */
    void screenshot() {
        mMain.postDelayed(() -> {
            try {
                new ScreenshotHelper(mContext).takeScreenshot(
                        WindowManager.ScreenshotSource.SCREENSHOT_OTHER, mMain, null);
            } catch (RuntimeException e) {
                Log.w(TAG, "Screenshot failed", e);
            }
        }, SCREENSHOT_DELAY_MS);
    }

    void lockScreen() {
        PowerManager pm = mContext.getSystemService(PowerManager.class);
        if (pm != null) pm.goToSleep(SystemClock.uptimeMillis());
    }

    /** True when the device has a back flash that works as a torch. */
    boolean hasTorch() {
        ensureTorch();
        return mTorchId != null;
    }

    void setTorch(int mode) {
        ensureTorch();
        if (mCamera == null || mTorchId == null) return;
        boolean on = mode == TORCH_TOGGLE ? !mTorchOn : mode == TORCH_ON;
        try {
            mCamera.setTorchMode(mTorchId, on);
            mTorchOn = on;
        } catch (CameraAccessException | RuntimeException e) {
            Log.w(TAG, "Unable to switch the flashlight", e);
        }
    }

    private synchronized void ensureTorch() {
        if (mTorchCallback || mTorchScanned) return;
        mCamera = mContext.getSystemService(CameraManager.class);
        if (mCamera == null) return;
        try {
            String[] ids = mCamera.getCameraIdList();
            // Scanned once the camera service answered; a device without a flash stays without.
            mTorchScanned = true;
            for (String id : ids) {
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
            }, mMain);
            mTorchCallback = true;
        } catch (CameraAccessException | RuntimeException e) {
            Log.w(TAG, "No flashlight", e);
        }
    }
}
