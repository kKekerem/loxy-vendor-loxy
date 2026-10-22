/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.app.ActivityManager;
import android.app.ActivityTaskManager;
import android.app.AlarmManager;
import android.app.TaskStackListener;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.TransportInfo;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.SystemClock;
import android.util.ArrayMap;
import android.util.ArraySet;
import android.util.Log;

import com.loxy.shortcuts.contract.ShortcutsContract;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * The Kestirmeler automation engine: trigger + conditions -> shortcut, running in the
 * persistent LoxyServices process so it works with the app closed. Automations are read from
 * the Kestirmeler data provider and re-read whenever it announces a change.
 *
 * <p>Triggers: time of day on chosen days (one exact alarm for the next one), charger
 * connected / disconnected, headphones connected (wired, USB, Bluetooth audio), a Bluetooth
 * device connected (a chosen one or any), a Wi-Fi network joined (SSID), an app opened (comes to
 * the front) and screen on. Conditions: days, a time window, charging state and battery below a
 * level. Only the listeners some enabled automation needs are registered; state-change triggers
 * fire on the change, never for the state found at registration.
 *
 * <p>All work is on the shortcut runner thread.
 */
final class AutomationEngine {
    private static final String TAG = "LoxyAutomations";
    private static final long DEBOUNCE_MS = 5000;
    /** Wi-Fi state reported right after registering the callback is the current state. */
    private static final long WIFI_PRIME_MS = 3000;
    private static final String ALARM_TAG = "loxy:automation";

    private final Context mContext;
    private final Handler mHandler;
    private final List<JSONObject> mAutomations = new ArrayList<>();
    private final ArrayMap<String, Long> mLastFired = new ArrayMap<>();

    private boolean mObserving;
    private boolean mNeedHeadphones;
    private boolean mNeedWifi;
    private boolean mNeedApp;
    private boolean mNeedTime;

    // Headphones
    private AudioManager mAudio;
    private AudioDeviceCallback mAudioCallback;
    private final ArraySet<Integer> mOutputs = new ArraySet<>();
    private boolean mAudioPrimed;

    // Wi-Fi
    private ConnectivityManager mConnectivity;
    private ConnectivityManager.NetworkCallback mWifiCallback;
    private long mWifiRegisteredAt;
    private final ArrayMap<Network, String> mSsids = new ArrayMap<>();

    // Apps
    private TaskStackListener mTaskListener;
    private String mTopPackage;

    // Time
    private AlarmManager mAlarms;
    private final AlarmManager.OnAlarmListener mAlarm = this::onAlarm;
    private long mAlarmAt;

    private final ContentObserver mObserver;

    AutomationEngine(Context context) {
        mContext = context;
        mHandler = ShortcutRunner.get(context).handler();
        mObserver = new ContentObserver(mHandler) {
            @Override
            public void onChange(boolean selfChange) {
                reload();
            }
        };
    }

    void start() {
        mHandler.post(() -> {
            IntentFilter f = new IntentFilter();
            f.addAction(Intent.ACTION_POWER_CONNECTED);
            f.addAction(Intent.ACTION_POWER_DISCONNECTED);
            f.addAction(Intent.ACTION_SCREEN_ON);
            f.addAction(BluetoothDevice.ACTION_ACL_CONNECTED);
            f.addAction(Intent.ACTION_TIME_CHANGED);
            f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
            f.addAction(Intent.ACTION_USER_UNLOCKED);
            mContext.registerReceiver(new BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent i) {
                    onBroadcast(i);
                }
            }, f, null, mHandler, Context.RECEIVER_EXPORTED);
            // Kestirmeler installed or updated: its provider (and observer target) changed.
            IntentFilter p = new IntentFilter(Intent.ACTION_PACKAGE_ADDED);
            p.addAction(Intent.ACTION_PACKAGE_REPLACED);
            p.addDataScheme("package");
            p.addDataSchemeSpecificPart(ShortcutsContract.PACKAGE,
                    android.os.PatternMatcher.PATTERN_LITERAL);
            mContext.registerReceiver(new BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent i) {
                    reload();
                }
            }, p, null, mHandler, Context.RECEIVER_EXPORTED);
            reload();
        });
    }

    // ------------------------------------------------------------------ model

    private void reload() {
        if (!mObserving) {
            try {
                mContext.getContentResolver().registerContentObserver(ShortcutsContract.BASE_URI,
                        true, mObserver);
                mObserving = true;
            } catch (RuntimeException e) {
                Log.i(TAG, "Kestirmeler data not reachable yet: " + e.getMessage());
            }
        }
        mAutomations.clear();
        boolean time = false;
        boolean headphones = false;
        boolean wifi = false;
        boolean app = false;
        for (JSONObject a : ShortcutSource.automations(mContext)) {
            if (!a.optBoolean(ShortcutsContract.K_ENABLED, true)) continue;
            if (a.optString(ShortcutsContract.K_SHORTCUT).isEmpty()) continue;
            JSONObject t = a.optJSONObject(ShortcutsContract.K_TRIGGER);
            if (t == null) continue;
            mAutomations.add(a);
            switch (t.optString(ShortcutsContract.K_TYPE)) {
                case ShortcutsContract.TRIGGER_TIME:
                    time = true;
                    break;
                case ShortcutsContract.TRIGGER_HEADPHONES:
                    headphones = true;
                    break;
                case ShortcutsContract.TRIGGER_WIFI:
                    wifi = true;
                    break;
                case ShortcutsContract.TRIGGER_APP:
                    app = true;
                    break;
                default:
                    break;
            }
        }
        Log.i(TAG, mAutomations.size() + " automations enabled");
        setHeadphones(headphones);
        setWifi(wifi);
        setApps(app);
        mNeedTime = time;
        scheduleTime();
    }

    private void onBroadcast(Intent i) {
        String action = i.getAction();
        if (action == null) return;
        switch (action) {
            case Intent.ACTION_POWER_CONNECTED:
                fire(ShortcutsContract.TRIGGER_CHARGER, ShortcutsContract.STATE_CONNECTED);
                break;
            case Intent.ACTION_POWER_DISCONNECTED:
                fire(ShortcutsContract.TRIGGER_CHARGER, ShortcutsContract.STATE_DISCONNECTED);
                break;
            case Intent.ACTION_SCREEN_ON:
                fire(ShortcutsContract.TRIGGER_SCREEN_ON, null);
                break;
            case BluetoothDevice.ACTION_ACL_CONNECTED: {
                BluetoothDevice d = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE,
                        BluetoothDevice.class);
                fire(ShortcutsContract.TRIGGER_BT_DEVICE, d == null ? "" : d.getAddress());
                break;
            }
            case Intent.ACTION_TIME_CHANGED:
            case Intent.ACTION_TIMEZONE_CHANGED:
                mAlarmAt = 0;
                scheduleTime();
                break;
            case Intent.ACTION_USER_UNLOCKED:
                reload();
                break;
            default:
                break;
        }
    }

    /** Runs every enabled automation whose trigger matches and whose conditions hold. */
    private void fire(String type, String value) {
        for (JSONObject a : mAutomations) {
            JSONObject t = a.optJSONObject(ShortcutsContract.K_TRIGGER);
            if (t == null || !type.equals(t.optString(ShortcutsContract.K_TYPE))) continue;
            if (!matches(t, type, value)) continue;
            run(a);
        }
    }

    private static boolean matches(JSONObject t, String type, String value) {
        switch (type) {
            case ShortcutsContract.TRIGGER_CHARGER:
                return t.optString(ShortcutsContract.K_STATE, ShortcutsContract.STATE_CONNECTED)
                        .equals(value);
            case ShortcutsContract.TRIGGER_BT_DEVICE: {
                String want = t.optString(ShortcutsContract.K_ADDRESS, "");
                return want.isEmpty() || want.equalsIgnoreCase(value);
            }
            case ShortcutsContract.TRIGGER_WIFI:
                return t.optString(ShortcutsContract.K_SSID, "").equals(value);
            case ShortcutsContract.TRIGGER_APP:
                return t.optString(ShortcutsContract.K_PACKAGE, "").equals(value);
            default:
                return true; // screen_on, headphones; time is matched in onAlarm
        }
    }

    private void run(JSONObject a) {
        String id = a.optString(ShortcutsContract.K_ID);
        long now = SystemClock.elapsedRealtime();
        Long last = mLastFired.get(id);
        if (last != null && now - last < DEBOUNCE_MS) return;
        if (!conditionsHold(a.optJSONObject(ShortcutsContract.K_CONDITIONS))) return;
        mLastFired.put(id, now);
        Log.i(TAG, "Automation '" + a.optString(ShortcutsContract.K_NAME) + "' fired");
        ShortcutRunner.get(mContext).run(a.optString(ShortcutsContract.K_SHORTCUT),
                "automation:" + id);
    }

    private boolean conditionsHold(JSONObject c) {
        if (c == null) return true;
        Calendar cal = Calendar.getInstance();
        int days = c.optInt(ShortcutsContract.K_DAYS, ShortcutsContract.DAYS_ALL);
        if ((days & ShortcutsContract.dayBit(cal.get(Calendar.DAY_OF_WEEK))) == 0) return false;
        int minute = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
        if (!ShortcutsContract.inWindow(minute, c.optInt(ShortcutsContract.K_FROM, -1),
                c.optInt(ShortcutsContract.K_TO, -1))) {
            return false;
        }
        BatteryManager bm = mContext.getSystemService(BatteryManager.class);
        String charging = c.optString(ShortcutsContract.K_CHARGING, ShortcutsContract.CHARGING_ANY);
        if (bm != null && !ShortcutsContract.CHARGING_ANY.equals(charging)) {
            boolean want = ShortcutsContract.CHARGING_YES.equals(charging);
            if (bm.isCharging() != want) return false;
        }
        int below = c.optInt(ShortcutsContract.K_BATTERY_BELOW, 0);
        if (bm != null && below > 0) {
            int level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
            if (level >= below) return false;
        }
        return true;
    }

    // ------------------------------------------------------------------ time of day

    private void scheduleTime() {
        if (mAlarms == null) mAlarms = mContext.getSystemService(AlarmManager.class);
        if (mAlarms == null) return;
        long next = mNeedTime ? nextTime(System.currentTimeMillis()) : 0;
        if (next == mAlarmAt) return;
        mAlarms.cancel(mAlarm);
        mAlarmAt = next;
        if (next == 0) return;
        try {
            mAlarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, ALARM_TAG,
                    mHandler::post, null, mAlarm);
        } catch (RuntimeException e) {
            Log.w(TAG, "Exact alarm refused, using a normal one", e);
            mAlarms.setExact(AlarmManager.RTC_WAKEUP, next, ALARM_TAG, mAlarm, mHandler);
        }
    }

    /** The earliest coming trigger time after {@code now}, 0 for none. */
    private long nextTime(long now) {
        long best = 0;
        for (JSONObject a : mAutomations) {
            JSONObject t = a.optJSONObject(ShortcutsContract.K_TRIGGER);
            if (t == null || !ShortcutsContract.TRIGGER_TIME.equals(
                    t.optString(ShortcutsContract.K_TYPE))) {
                continue;
            }
            long at = nextOccurrence(t, now);
            if (at > 0 && (best == 0 || at < best)) best = at;
        }
        return best;
    }

    private static long nextOccurrence(JSONObject t, long now) {
        int hour = t.optInt(ShortcutsContract.K_HOUR, -1);
        int minute = t.optInt(ShortcutsContract.K_MINUTE, -1);
        int days = t.optInt(ShortcutsContract.K_DAYS, ShortcutsContract.DAYS_ALL);
        if (hour < 0 || hour > 23 || minute < 0 || minute > 59 || days == 0) return 0;
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        c.set(Calendar.HOUR_OF_DAY, hour);
        c.set(Calendar.MINUTE, minute);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        for (int d = 0; d < 8; d++) {
            if (c.getTimeInMillis() > now
                    && (days & ShortcutsContract.dayBit(c.get(Calendar.DAY_OF_WEEK))) != 0) {
                return c.getTimeInMillis();
            }
            c.add(Calendar.DAY_OF_MONTH, 1);
            c.set(Calendar.HOUR_OF_DAY, hour);
            c.set(Calendar.MINUTE, minute);
        }
        return 0;
    }

    private void onAlarm() {
        long firedFor = mAlarmAt;
        mAlarmAt = 0;
        Calendar now = Calendar.getInstance();
        int h = now.get(Calendar.HOUR_OF_DAY);
        int m = now.get(Calendar.MINUTE);
        int bit = ShortcutsContract.dayBit(now.get(Calendar.DAY_OF_WEEK));
        // An alarm can be a little late (idle maintenance): match the minute it was set for.
        if (firedFor > 0) {
            Calendar at = Calendar.getInstance();
            at.setTimeInMillis(firedFor);
            if (System.currentTimeMillis() - firedFor < 10 * 60_000L) {
                h = at.get(Calendar.HOUR_OF_DAY);
                m = at.get(Calendar.MINUTE);
                bit = ShortcutsContract.dayBit(at.get(Calendar.DAY_OF_WEEK));
            }
        }
        for (JSONObject a : mAutomations) {
            JSONObject t = a.optJSONObject(ShortcutsContract.K_TRIGGER);
            if (t == null || !ShortcutsContract.TRIGGER_TIME.equals(
                    t.optString(ShortcutsContract.K_TYPE))) {
                continue;
            }
            int days = t.optInt(ShortcutsContract.K_DAYS, ShortcutsContract.DAYS_ALL);
            if (t.optInt(ShortcutsContract.K_HOUR) == h && t.optInt(ShortcutsContract.K_MINUTE) == m
                    && (days & bit) != 0) {
                run(a);
            }
        }
        scheduleTime();
    }

    // ------------------------------------------------------------------ headphones

    private static boolean isHeadphones(AudioDeviceInfo d) {
        if (!d.isSink()) return false;
        switch (d.getType()) {
            case AudioDeviceInfo.TYPE_WIRED_HEADSET:
            case AudioDeviceInfo.TYPE_WIRED_HEADPHONES:
            case AudioDeviceInfo.TYPE_USB_HEADSET:
            case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:
            case AudioDeviceInfo.TYPE_BLE_HEADSET:
                return true;
            default:
                return false;
        }
    }

    private void setHeadphones(boolean need) {
        if (need == mNeedHeadphones) return;
        mNeedHeadphones = need;
        if (mAudio == null) mAudio = mContext.getSystemService(AudioManager.class);
        if (mAudio == null) return;
        if (need) {
            mAudioPrimed = false;
            mOutputs.clear();
            mAudioCallback = new AudioDeviceCallback() {
                @Override
                public void onAudioDevicesAdded(AudioDeviceInfo[] added) {
                    boolean fresh = false;
                    for (AudioDeviceInfo d : added) {
                        if (!isHeadphones(d)) continue;
                        if (mOutputs.add(d.getId()) && mAudioPrimed) fresh = true;
                    }
                    // The first call lists what is connected already: not a trigger.
                    mAudioPrimed = true;
                    if (fresh) fire(ShortcutsContract.TRIGGER_HEADPHONES, null);
                }

                @Override
                public void onAudioDevicesRemoved(AudioDeviceInfo[] removed) {
                    for (AudioDeviceInfo d : removed) mOutputs.remove(d.getId());
                }
            };
            mAudio.registerAudioDeviceCallback(mAudioCallback, mHandler);
        } else if (mAudioCallback != null) {
            mAudio.unregisterAudioDeviceCallback(mAudioCallback);
            mAudioCallback = null;
        }
    }

    // ------------------------------------------------------------------ Wi-Fi

    private void setWifi(boolean need) {
        if (need == mNeedWifi) return;
        mNeedWifi = need;
        if (mConnectivity == null) {
            mConnectivity = mContext.getSystemService(ConnectivityManager.class);
        }
        if (mConnectivity == null) return;
        if (!need) {
            if (mWifiCallback != null) mConnectivity.unregisterNetworkCallback(mWifiCallback);
            mWifiCallback = null;
            mSsids.clear();
            return;
        }
        NetworkRequest request = new NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .build();
        mWifiCallback = new ConnectivityManager.NetworkCallback(
                ConnectivityManager.NetworkCallback.FLAG_INCLUDE_LOCATION_INFO) {
            @Override
            public void onCapabilitiesChanged(Network network, NetworkCapabilities caps) {
                String ssid = ssidOf(caps);
                if (ssid == null) return;
                String old = mSsids.put(network, ssid);
                if (ssid.equals(old)) return;
                if (SystemClock.elapsedRealtime() - mWifiRegisteredAt < WIFI_PRIME_MS) return;
                fire(ShortcutsContract.TRIGGER_WIFI, ssid);
            }

            @Override
            public void onLost(Network network) {
                mSsids.remove(network);
            }
        };
        mWifiRegisteredAt = SystemClock.elapsedRealtime();
        mConnectivity.registerNetworkCallback(request, mWifiCallback, mHandler);
    }

    @SuppressWarnings("deprecation") // getConnectionInfo: the system uid gets the real SSID
    private String ssidOf(NetworkCapabilities caps) {
        TransportInfo ti = caps.getTransportInfo();
        String ssid = ti instanceof WifiInfo
                ? ShortcutBridgeProvider.unquote(((WifiInfo) ti).getSSID()) : null;
        if (ssid == null || ssid.isEmpty()) {
            WifiManager wifi = mContext.getSystemService(WifiManager.class);
            WifiInfo info = wifi == null ? null : wifi.getConnectionInfo();
            ssid = info == null ? null : ShortcutBridgeProvider.unquote(info.getSSID());
        }
        return ssid == null || ssid.isEmpty() ? null : ssid;
    }

    // ------------------------------------------------------------------ apps

    private void setApps(boolean need) {
        if (need == mNeedApp) return;
        mNeedApp = need;
        try {
            if (need) {
                mTopPackage = topPackage();
                mTaskListener = new TaskStackListener() {
                    @Override
                    public void onTaskStackChanged() {
                        mHandler.post(AutomationEngine.this::checkTopApp);
                    }

                    @Override
                    public void onTaskMovedToFront(ActivityManager.RunningTaskInfo info) {
                        mHandler.post(AutomationEngine.this::checkTopApp);
                    }
                };
                ActivityTaskManager.getInstance().registerTaskStackListener(mTaskListener);
            } else if (mTaskListener != null) {
                ActivityTaskManager.getInstance().unregisterTaskStackListener(mTaskListener);
                mTaskListener = null;
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Task listener unavailable", e);
        }
    }

    private void checkTopApp() {
        if (!mNeedApp) return;
        String pkg = topPackage();
        if (pkg == null || pkg.equals(mTopPackage)) return;
        mTopPackage = pkg;
        fire(ShortcutsContract.TRIGGER_APP, pkg);
    }

    private static String topPackage() {
        try {
            List<ActivityManager.RunningTaskInfo> tasks =
                    ActivityTaskManager.getInstance().getTasks(1);
            if (tasks == null || tasks.isEmpty()) return null;
            ComponentName top = tasks.get(0).topActivity;
            if (top == null) top = tasks.get(0).baseActivity;
            return top == null ? null : top.getPackageName();
        } catch (RuntimeException e) {
            return null;
        }
    }
}
