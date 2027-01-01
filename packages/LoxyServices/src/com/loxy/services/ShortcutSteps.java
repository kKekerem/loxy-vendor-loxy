/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.app.NotificationManager;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.hardware.display.BrightnessInfo;
import android.hardware.display.DisplayManager;
import android.media.AudioManager;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.SystemClock;
import android.os.UserHandle;
import android.os.Vibrator;
import android.provider.Settings;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;
import android.util.Log;
import android.view.Display;
import android.view.KeyEvent;

import com.android.settingslib.display.BrightnessUtils;
import com.loxy.shortcuts.contract.ShortcutsContract;

import org.json.JSONObject;

import com.loxy.common.LoxyThemes;

/**
 * Executes one shortcut step against the real system services (the system uid holds every
 * permission these calls need). {@link #execute} returns how long the run waits before the next
 * step: the "wait" step, and a short pause after steps whose effect a following step must not
 * catch (a screenshot). Called on the shortcut runner thread.
 */
final class ShortcutSteps {
    private static final String TAG = "LoxyShortcutSteps";
    /** The screenshot is taken 250 ms after the request (LoxyActions); keep later steps out. */
    private static final long AFTER_SCREENSHOT_MS = 900;

    private final Context mContext;
    private final ContentResolver mResolver;
    private final LoxyActions mActions;

    ShortcutSteps(Context context) {
        mContext = context;
        mResolver = context.getContentResolver();
        mActions = LoxyActions.get(context);
    }

    long execute(JSONObject step) {
        String type = step.optString(ShortcutsContract.K_TYPE);
        String mode = step.optString(ShortcutsContract.K_MODE, ShortcutsContract.MODE_TOGGLE);
        switch (type) {
            case ShortcutsContract.STEP_WIFI:
                wifi(mode);
                return 0;
            case ShortcutsContract.STEP_BLUETOOTH:
                bluetooth(mode);
                return 0;
            case ShortcutsContract.STEP_FLASHLIGHT:
                mActions.setTorch(ShortcutsContract.MODE_ON.equals(mode) ? LoxyActions.TORCH_ON
                        : ShortcutsContract.MODE_OFF.equals(mode) ? LoxyActions.TORCH_OFF
                        : LoxyActions.TORCH_TOGGLE);
                return 0;
            case ShortcutsContract.STEP_DND:
                dnd(mode);
                return 0;
            case ShortcutsContract.STEP_MOBILE_DATA:
                mobileData(mode);
                return 0;
            case ShortcutsContract.STEP_RINGER:
                ringer(step.optString(ShortcutsContract.K_MODE));
                return 0;
            case ShortcutsContract.STEP_BRIGHTNESS:
                brightness(step.optInt(ShortcutsContract.K_VALUE, 50));
                return 0;
            case ShortcutsContract.STEP_VOLUME:
                mediaVolume(step.optInt(ShortcutsContract.K_VALUE, 50));
                return 0;
            case ShortcutsContract.STEP_APP:
                openApp(step.optString(ShortcutsContract.K_PACKAGE));
                return 0;
            case ShortcutsContract.STEP_URL:
                openUrl(step.optString(ShortcutsContract.K_URL));
                return 0;
            case ShortcutsContract.STEP_THEME:
                if (!LoxyThemes.applyByName(mResolver, step.optString(ShortcutsContract.K_NAME))) {
                    Log.w(TAG, "Saved theme not found: " + step.optString(ShortcutsContract.K_NAME));
                }
                return 0;
            case ShortcutsContract.STEP_WALLPAPER:
                wallpaperPair(step.optString(ShortcutsContract.K_PAIR));
                return 0;
            case ShortcutsContract.STEP_SCREENSHOT:
                mActions.screenshot();
                return AFTER_SCREENSHOT_MS;
            case ShortcutsContract.STEP_LOCK:
                mActions.lockScreen();
                return 0;
            case ShortcutsContract.STEP_MEDIA:
                mediaKey(step.optString(ShortcutsContract.K_KEY));
                return 0;
            case ShortcutsContract.STEP_WAIT: {
                int s = step.optInt(ShortcutsContract.K_SECONDS, 1);
                s = Math.max(1, Math.min(ShortcutsContract.MAX_WAIT_SECONDS, s));
                return s * 1000L;
            }
            case ShortcutsContract.STEP_SYSTEM:
                system(step.optString(ShortcutsContract.K_ACTION));
                return 0;
            default:
                Log.w(TAG, "Unknown step type " + type);
                return 0;
        }
    }

    private static boolean target(String mode, boolean current) {
        if (ShortcutsContract.MODE_ON.equals(mode)) return true;
        if (ShortcutsContract.MODE_OFF.equals(mode)) return false;
        return !current;
    }

    // ------------------------------------------------------------------ toggles

    @SuppressWarnings("deprecation") // allowed for the system uid
    private void wifi(String mode) {
        WifiManager wifi = mContext.getSystemService(WifiManager.class);
        if (wifi == null) return;
        int s = wifi.getWifiState();
        boolean on = s == WifiManager.WIFI_STATE_ENABLED || s == WifiManager.WIFI_STATE_ENABLING;
        boolean want = target(mode, on);
        if (want != on) wifi.setWifiEnabled(want);
    }

    @SuppressWarnings("deprecation") // allowed for the system uid
    private void bluetooth(String mode) {
        BluetoothManager bm = mContext.getSystemService(BluetoothManager.class);
        BluetoothAdapter bt = bm == null ? null : bm.getAdapter();
        if (bt == null) return;
        int s = bt.getState();
        boolean on = s == BluetoothAdapter.STATE_ON || s == BluetoothAdapter.STATE_TURNING_ON;
        boolean want = target(mode, on);
        if (want == on) return;
        if (want) {
            bt.enable();
        } else {
            bt.disable();
        }
    }

    private void dnd(String mode) {
        NotificationManager nm = mContext.getSystemService(NotificationManager.class);
        if (nm == null) return;
        boolean on = nm.getZenMode() != Settings.Global.ZEN_MODE_OFF;
        boolean want = target(mode, on);
        if (want == on) return;
        nm.setZenMode(want ? Settings.Global.ZEN_MODE_IMPORTANT_INTERRUPTIONS
                : Settings.Global.ZEN_MODE_OFF, null, TAG, true /* fromUser */);
    }

    private void mobileData(String mode) {
        TelephonyManager tm = mContext.getSystemService(TelephonyManager.class);
        if (tm == null) return;
        int sub = SubscriptionManager.getDefaultDataSubscriptionId();
        if (!SubscriptionManager.isValidSubscriptionId(sub)) {
            Log.w(TAG, "No data SIM: mobile data step skipped");
            return;
        }
        TelephonyManager t = tm.createForSubscriptionId(sub);
        boolean on = t.isDataEnabledForReason(TelephonyManager.DATA_ENABLED_REASON_USER);
        boolean want = target(mode, on);
        if (want != on) t.setDataEnabledForReason(TelephonyManager.DATA_ENABLED_REASON_USER, want);
    }

    private void ringer(String mode) {
        AudioManager audio = mContext.getSystemService(AudioManager.class);
        if (audio == null) return;
        int m;
        if (ShortcutsContract.RINGER_SILENT.equals(mode)) {
            m = AudioManager.RINGER_MODE_SILENT;
        } else if (ShortcutsContract.RINGER_VIBRATE.equals(mode)) {
            Vibrator v = mContext.getSystemService(Vibrator.class);
            m = v != null && v.hasVibrator() ? AudioManager.RINGER_MODE_VIBRATE
                    : AudioManager.RINGER_MODE_SILENT;
        } else {
            m = AudioManager.RINGER_MODE_NORMAL;
        }
        try {
            audio.setRingerModeInternal(m);
        } catch (RuntimeException e) {
            audio.setRingerMode(m);
        }
    }

    // ------------------------------------------------------------------ levels

    /**
     * 0..100 on the perceptual curve of the system brightness slider (SettingsLib
     * BrightnessUtils), which turns automatic brightness off; -1 turns it on instead.
     */
    private void brightness(int value) {
        if (value == ShortcutsContract.BRIGHTNESS_AUTO) {
            Settings.System.putIntForUser(mResolver, Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC, UserHandle.USER_CURRENT);
            return;
        }
        DisplayManager dm = mContext.getSystemService(DisplayManager.class);
        Display d = dm == null ? null : dm.getDisplay(Display.DEFAULT_DISPLAY);
        BrightnessInfo info = d == null ? null : d.getBrightnessInfo();
        if (info == null) return;
        Settings.System.putIntForUser(mResolver, Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL, UserHandle.USER_CURRENT);
        int v = Math.max(0, Math.min(100, value));
        float linear = BrightnessUtils.convertGammaToLinearFloat(
                Math.round(v / 100f * BrightnessUtils.GAMMA_SPACE_MAX),
                info.brightnessMinimum, info.brightnessMaximum);
        dm.setBrightness(Display.DEFAULT_DISPLAY, linear);
    }

    private void mediaVolume(int value) {
        AudioManager audio = mContext.getSystemService(AudioManager.class);
        if (audio == null) return;
        int min = audio.getStreamMinVolume(AudioManager.STREAM_MUSIC);
        int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        int v = Math.max(0, Math.min(100, value));
        int index = min + Math.round((max - min) * v / 100f);
        // No volume panel: automations change it in the background.
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, index, 0);
    }

    // ------------------------------------------------------------------ launch

    private void openApp(String pkg) {
        if (pkg == null || pkg.isEmpty()) return;
        Intent i = mContext.getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) {
            Log.w(TAG, "No launcher activity for " + pkg);
            return;
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        start(i);
    }

    private void openUrl(String url) {
        if (!ShortcutsContract.isAllowedUrl(url)) {
            Log.w(TAG, "URL step refused: " + url);
            return;
        }
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url.trim()))
                .addCategory(Intent.CATEGORY_BROWSABLE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        start(i);
    }

    private void start(Intent i) {
        try {
            // The system uid may start activities from the background.
            mContext.startActivityAsUser(i, UserHandle.CURRENT);
        } catch (ActivityNotFoundException | SecurityException e) {
            Log.w(TAG, "Unable to start " + i, e);
        }
    }

    /** ThemeController follows loxy_wall_pair and sets the dark / light picture of the pair. */
    private void wallpaperPair(String pair) {
        if (pair == null || !pair.matches("pair\\d\\d_[a-z0-9_]+")) {
            Log.w(TAG, "Wallpaper step refused: " + pair);
            return;
        }
        Settings.Secure.putString(mResolver, ThemeController.WALL_PAIR, pair);
    }

    // ------------------------------------------------------------------ device

    private void mediaKey(String key) {
        int code;
        switch (key) {
            case ShortcutsContract.MEDIA_NEXT:
                code = KeyEvent.KEYCODE_MEDIA_NEXT;
                break;
            case ShortcutsContract.MEDIA_PREVIOUS:
                code = KeyEvent.KEYCODE_MEDIA_PREVIOUS;
                break;
            case ShortcutsContract.MEDIA_PLAY:
                code = KeyEvent.KEYCODE_MEDIA_PLAY;
                break;
            case ShortcutsContract.MEDIA_PAUSE:
                code = KeyEvent.KEYCODE_MEDIA_PAUSE;
                break;
            default:
                code = KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
                break;
        }
        AudioManager audio = mContext.getSystemService(AudioManager.class);
        if (audio == null) return;
        long now = SystemClock.uptimeMillis();
        KeyEvent down = new KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0);
        audio.dispatchMediaKeyEvent(down);
        audio.dispatchMediaKeyEvent(KeyEvent.changeAction(down, KeyEvent.ACTION_UP));
    }

    private void system(String action) {
        switch (action) {
            case ShortcutsContract.SYSTEM_BACK:
            case ShortcutsContract.SYSTEM_HOME:
            case ShortcutsContract.SYSTEM_RECENTS:
            case ShortcutsContract.SYSTEM_NOTIFICATIONS:
            case ShortcutsContract.SYSTEM_QUICK_SETTINGS:
                // The same names as the gesture actions; never "shortcut:" (no recursion).
                mActions.perform(action, "shortcut-step");
                break;
            default:
                Log.w(TAG, "Unknown system action " + action);
                break;
        }
    }
}
