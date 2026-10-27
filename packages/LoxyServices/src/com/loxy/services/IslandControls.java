/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.app.NotificationManager;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.hardware.display.BrightnessInfo;
import android.hardware.display.DisplayManager;
import android.media.AudioManager;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.UserHandle;
import android.os.Vibrator;
import android.provider.Settings;
import android.util.Log;
import android.view.Display;

import com.android.settingslib.display.BrightnessUtils;

/**
 * The phone's basic controls for the live capsule when nothing is active: flashlight, Wi-Fi,
 * Bluetooth, Do Not Disturb, ringer mode, brightness and media volume. Every value is read from
 * and written to the real system service; nothing is cached as a guess. LoxyServices runs as the
 * system uid, which the services accept for these calls. Main thread only.
 */
final class IslandControls {
    private static final String TAG = "LoxyIslandControls";

    interface Listener {
        void onControlsChanged();
    }

    private final Context mContext;
    private final Handler mHandler;
    private final Listener mListener;
    private final ContentResolver mResolver;
    private final AudioManager mAudio;
    private final WifiManager mWifi;
    private final BluetoothAdapter mBluetooth;
    private final NotificationManager mNotifications;
    private final DisplayManager mDisplays;
    private final CameraManager mCamera;
    private final Vibrator mVibrator;

    private String mTorchCamera;
    private boolean mTorchOn;
    private boolean mTorchAvailable;
    /** True while the user drags a slider, so echoes of our own writes do not fight the thumb. */
    private boolean mTrackingBrightness;
    private boolean mTrackingVolume;

    IslandControls(Context context, Handler mainHandler, Listener listener) {
        mContext = context;
        mHandler = mainHandler;
        mListener = listener;
        mResolver = context.getContentResolver();
        mAudio = context.getSystemService(AudioManager.class);
        mWifi = context.getSystemService(WifiManager.class);
        BluetoothManager bm = context.getSystemService(BluetoothManager.class);
        mBluetooth = bm == null ? null : bm.getAdapter();
        mNotifications = context.getSystemService(NotificationManager.class);
        mDisplays = context.getSystemService(DisplayManager.class);
        mCamera = context.getSystemService(CameraManager.class);
        mVibrator = context.getSystemService(Vibrator.class);
    }

    void start() {
        IntentFilter f = new IntentFilter(WifiManager.WIFI_STATE_CHANGED_ACTION);
        f.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        f.addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED);
        f.addAction(AudioManager.RINGER_MODE_CHANGED_ACTION);
        f.addAction(AudioManager.INTERNAL_RINGER_MODE_CHANGED_ACTION);
        f.addAction(AudioManager.VOLUME_CHANGED_ACTION);
        f.addAction(AudioManager.STREAM_MUTE_CHANGED_ACTION);
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                if (AudioManager.VOLUME_CHANGED_ACTION.equals(i.getAction()) && mTrackingVolume) {
                    return;
                }
                changed();
            }
        }, f, null, mHandler, Context.RECEIVER_EXPORTED);

        // AOSP 17 has no screen_brightness_float setting: brightness changes (slider, auto
        // brightness, other apps) arrive as display brightness events.
        if (mDisplays != null) {
            try {
                mDisplays.registerDisplayListener(new DisplayManager.DisplayListener() {
                    @Override
                    public void onDisplayAdded(int displayId) {
                    }

                    @Override
                    public void onDisplayRemoved(int displayId) {
                    }

                    @Override
                    public void onDisplayChanged(int displayId) {
                        if (displayId == Display.DEFAULT_DISPLAY && !mTrackingBrightness) {
                            changed();
                        }
                    }
                }, mHandler, DisplayManager.EVENT_TYPE_DISPLAY_BRIGHTNESS);
            } catch (RuntimeException e) {
                Log.w(TAG, "Brightness events unavailable", e);
            }
        }
        mResolver.registerContentObserver(Settings.System.getUriFor(
                Settings.System.SCREEN_BRIGHTNESS), false, new ContentObserver(mHandler) {
                    @Override
                    public void onChange(boolean selfChange) {
                        if (!mTrackingBrightness) changed();
                    }
                }, UserHandle.USER_ALL);
        mResolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ZEN_MODE),
                false, new ContentObserver(mHandler) {
                    @Override
                    public void onChange(boolean selfChange) {
                        changed();
                    }
                });

        findTorch();
        if (mCamera != null && mTorchCamera != null) {
            try {
                mCamera.registerTorchCallback(new CameraManager.TorchCallback() {
                    @Override
                    public void onTorchModeChanged(String cameraId, boolean enabled) {
                        if (!cameraId.equals(mTorchCamera)) return;
                        mTorchAvailable = true;
                        mTorchOn = enabled;
                        changed();
                    }

                    @Override
                    public void onTorchModeUnavailable(String cameraId) {
                        if (!cameraId.equals(mTorchCamera)) return;
                        mTorchAvailable = false;
                        changed();
                    }
                }, mHandler);
            } catch (RuntimeException e) {
                Log.w(TAG, "Torch callback unavailable", e);
            }
        }
    }

    private void findTorch() {
        mTorchCamera = null;
        mTorchAvailable = false;
        if (mCamera == null) return;
        try {
            for (String id : mCamera.getCameraIdList()) {
                CameraCharacteristics cc = mCamera.getCameraCharacteristics(id);
                Boolean flash = cc.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer facing = cc.get(CameraCharacteristics.LENS_FACING);
                if (Boolean.TRUE.equals(flash) && facing != null
                        && facing == CameraCharacteristics.LENS_FACING_BACK) {
                    mTorchCamera = id;
                    mTorchAvailable = true;
                    return;
                }
            }
        } catch (CameraAccessException | RuntimeException e) {
            Log.w(TAG, "No camera information", e);
        }
    }

    private void changed() {
        mListener.onControlsChanged();
    }

    // ------------------------------------------------- user chosen tiles (IslandShortcuts)

    /** State of a tile of loxy_island_controls. */
    boolean tileOn(String id) {
        switch (id) {
            case "wifi": return wifiOn();
            case "bluetooth": return bluetoothOn();
            case "flashlight": return torchOn();
            case "ringer": return ringerMode() != AudioManager.RINGER_MODE_SILENT;
            case "dnd": return dndOn();
            case "rotation":
                return Settings.System.getInt(mResolver, Settings.System.ACCELEROMETER_ROTATION, 0)
                        != 0;
            case "location": {
                android.location.LocationManager lm =
                        mContext.getSystemService(android.location.LocationManager.class);
                return lm != null && lm.isLocationEnabled();
            }
            case "dark":
                return (mContext.getResources().getConfiguration().uiMode
                        & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                        == android.content.res.Configuration.UI_MODE_NIGHT_YES;
            case "saver": {
                android.os.PowerManager pm = mContext.getSystemService(android.os.PowerManager.class);
                return pm != null && pm.isPowerSaveMode();
            }
            case "airplane":
                return Settings.Global.getInt(mResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0;
            default: return false;
        }
    }

    boolean tileAvailable(String id) {
        switch (id) {
            case "wifi": return wifiAvailable();
            case "bluetooth": return bluetoothAvailable();
            case "flashlight": return torchAvailable();
            default: return true;
        }
    }

    void toggleTile(String id) {
        try {
            switch (id) {
                case "wifi": toggleWifi(); return;
                case "bluetooth": toggleBluetooth(); return;
                case "flashlight": toggleTorch(); return;
                case "ringer": cycleRinger(); return;
                case "dnd": toggleDnd(); return;
                case "rotation":
                    Settings.System.putInt(mResolver, Settings.System.ACCELEROMETER_ROTATION,
                            tileOn(id) ? 0 : 1);
                    break;
                case "location": {
                    android.location.LocationManager lm =
                            mContext.getSystemService(android.location.LocationManager.class);
                    if (lm != null) {
                        lm.setLocationEnabledForUser(!lm.isLocationEnabled(),
                                UserHandle.of(android.app.ActivityManager.getCurrentUser()));
                    }
                    break;
                }
                case "dark":
                    // Loxy's theme mode drives night mode (ThemeController); an explicit choice.
                    Settings.Secure.putString(mResolver, com.loxy.common.LoxyKeys.THEME_MODE,
                            tileOn(id) ? "light" : "dark");
                    break;
                case "saver": {
                    android.os.PowerManager pm =
                            mContext.getSystemService(android.os.PowerManager.class);
                    if (pm != null) pm.setPowerSaveModeEnabled(!pm.isPowerSaveMode());
                    break;
                }
                case "airplane": {
                    android.net.ConnectivityManager cm =
                            mContext.getSystemService(android.net.ConnectivityManager.class);
                    if (cm != null) cm.setAirplaneMode(!tileOn(id));
                    break;
                }
                default:
                    return;
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to switch " + id, e);
        }
        // Not every one of these has a listener: show the new state right away.
        mHandler.postDelayed(this::changed, 250);
    }

    // ------------------------------------------------------------------ toggles

    boolean torchAvailable() {
        return mTorchCamera != null && mTorchAvailable;
    }

    boolean torchOn() {
        return torchAvailable() && mTorchOn;
    }

    void toggleTorch() {
        if (!torchAvailable()) return;
        try {
            mCamera.setTorchMode(mTorchCamera, !mTorchOn);
        } catch (CameraAccessException | RuntimeException e) {
            Log.w(TAG, "Unable to switch the flashlight", e);
        }
    }

    boolean wifiAvailable() {
        return mWifi != null;
    }

    boolean wifiOn() {
        if (mWifi == null) return false;
        int s = mWifi.getWifiState();
        return s == WifiManager.WIFI_STATE_ENABLED || s == WifiManager.WIFI_STATE_ENABLING;
    }

    @SuppressWarnings("deprecation") // allowed for the system uid
    void toggleWifi() {
        if (mWifi == null) return;
        try {
            mWifi.setWifiEnabled(!wifiOn());
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to switch Wi-Fi", e);
        }
    }

    boolean bluetoothAvailable() {
        return mBluetooth != null;
    }

    boolean bluetoothOn() {
        if (mBluetooth == null) return false;
        int s = mBluetooth.getState();
        return s == BluetoothAdapter.STATE_ON || s == BluetoothAdapter.STATE_TURNING_ON;
    }

    @SuppressWarnings("deprecation") // allowed for the system uid
    void toggleBluetooth() {
        if (mBluetooth == null) return;
        try {
            if (bluetoothOn()) {
                mBluetooth.disable();
            } else {
                mBluetooth.enable();
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to switch Bluetooth", e);
        }
    }

    boolean dndOn() {
        try {
            return mNotifications != null
                    && mNotifications.getZenMode() != Settings.Global.ZEN_MODE_OFF;
        } catch (RuntimeException e) {
            return false;
        }
    }

    void toggleDnd() {
        if (mNotifications == null) return;
        try {
            mNotifications.setZenMode(dndOn() ? Settings.Global.ZEN_MODE_OFF
                    : Settings.Global.ZEN_MODE_IMPORTANT_INTERRUPTIONS, null, TAG,
                    true /* fromUser */);
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to switch Do Not Disturb", e);
        }
    }

    int ringerMode() {
        if (mAudio == null) return AudioManager.RINGER_MODE_NORMAL;
        try {
            return mAudio.getRingerModeInternal();
        } catch (RuntimeException e) {
            return mAudio.getRingerMode();
        }
    }

    /** Sound, vibrate (when the device can vibrate), silent, sound... */
    void cycleRinger() {
        if (mAudio == null) return;
        boolean canVibrate = mVibrator != null && mVibrator.hasVibrator();
        int next;
        switch (ringerMode()) {
            case AudioManager.RINGER_MODE_NORMAL:
                next = canVibrate ? AudioManager.RINGER_MODE_VIBRATE
                        : AudioManager.RINGER_MODE_SILENT;
                break;
            case AudioManager.RINGER_MODE_VIBRATE:
                next = AudioManager.RINGER_MODE_SILENT;
                break;
            default:
                next = AudioManager.RINGER_MODE_NORMAL;
                break;
        }
        try {
            mAudio.setRingerModeInternal(next);
        } catch (RuntimeException e) {
            try {
                mAudio.setRingerMode(next);
            } catch (RuntimeException e2) {
                Log.w(TAG, "Unable to change the ringer mode", e2);
            }
        }
    }

    // ------------------------------------------------------------------ sliders

    private BrightnessInfo brightnessInfo() {
        try {
            Display d = mDisplays == null ? null : mDisplays.getDisplay(Display.DEFAULT_DISPLAY);
            return d == null ? null : d.getBrightnessInfo();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * Brightness as a slider position 0..1, on the same perceptual (gamma) curve the system
     * brightness slider uses (SettingsLib BrightnessUtils).
     */
    float brightnessPosition() {
        BrightnessInfo info = brightnessInfo();
        if (info == null || mDisplays == null) return 0f;
        float linear;
        try {
            linear = mDisplays.getBrightness(Display.DEFAULT_DISPLAY);
        } catch (RuntimeException e) {
            linear = info.brightness;
        }
        int gamma = BrightnessUtils.convertLinearToGammaFloat(linear, info.brightnessMinimum,
                info.brightnessMaximum);
        return clamp01(gamma / (float) BrightnessUtils.GAMMA_SPACE_MAX);
    }

    /** {@code commit} false while dragging (temporary brightness), true on release. */
    void setBrightnessPosition(float position, boolean commit) {
        BrightnessInfo info = brightnessInfo();
        if (info == null || mDisplays == null) return;
        float linear = BrightnessUtils.convertGammaToLinearFloat(
                Math.round(clamp01(position) * BrightnessUtils.GAMMA_SPACE_MAX),
                info.brightnessMinimum, info.brightnessMaximum);
        try {
            if (commit) {
                mDisplays.setBrightness(Display.DEFAULT_DISPLAY, linear);
            } else {
                mDisplays.setTemporaryBrightness(Display.DEFAULT_DISPLAY, linear);
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to set the brightness", e);
        }
    }

    void setTrackingBrightness(boolean tracking) {
        mTrackingBrightness = tracking;
    }

    int volumeMin() {
        try {
            return mAudio == null ? 0 : mAudio.getStreamMinVolume(AudioManager.STREAM_MUSIC);
        } catch (RuntimeException e) {
            return 0;
        }
    }

    int volumeMax() {
        return mAudio == null ? 1 : Math.max(1, mAudio.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
    }

    int volume() {
        return mAudio == null ? 0 : mAudio.getStreamVolume(AudioManager.STREAM_MUSIC);
    }

    boolean volumeMuted() {
        return mAudio != null && mAudio.isStreamMute(AudioManager.STREAM_MUSIC);
    }

    void setVolume(int index) {
        if (mAudio == null) return;
        try {
            mAudio.setStreamVolume(AudioManager.STREAM_MUSIC, index, 0);
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to set the media volume", e);
        }
    }

    void setTrackingVolume(boolean tracking) {
        mTrackingVolume = tracking;
        if (!tracking) changed();
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }
}
