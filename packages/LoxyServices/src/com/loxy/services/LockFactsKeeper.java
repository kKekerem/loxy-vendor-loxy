/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.app.AlarmManager;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.database.Cursor;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.UserManager;
import android.provider.CalendarContract;
import android.provider.Settings;
import android.util.ArraySet;
import android.util.Log;

import com.loxy.common.LoxyCanvasLayout;
import com.loxy.common.LoxyCanvasStore;
import com.loxy.common.LoxyFacts;
import com.loxy.common.LoxyKeys;
import com.loxy.common.SolarCalculator;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Item 399: reads from the phone what the small pieces of the lock screen and the AOD say ({@link LoxyFacts}). A source
 * is only opened while a piece on one of the two screens asks for it: without a weather piece nothing is ever asked of
 * the weather service, without a step piece the step counter stays off.
 *
 * <p>The ids are those of com.loxy.drawing.lock.LockPiece; a live matrix asks for the weather and the music too, unless
 * the user turned those faces off.
 */
final class LockFactsKeeper {
    private static final String TAG = "LoxyFacts";
    private static final String PREFS = "lock_facts";
    private static final String ALARM = "alarm";
    private static final String STEPS = "steps";
    private static final String WEATHER = "weather";
    private static final String SUN = "sun";
    private static final String EVENT = "event";
    private static final String MUSIC = "music";
    private static final String DEVICES = "devices";

    private static final long WEATHER_FRESH_MS = 30L * 60_000L;
    /** After this long a reading is no longer "now": the piece says that it knows nothing. */
    private static final long WEATHER_OLD_MS = 6L * 3_600_000L;
    private static final long DAY_MS = 86_400_000L;
    /** The sun's upper edge on the horizon, refraction included. */
    private static final double HORIZON = -0.833;

    private static final Object LOCK = new Object();
    private static Bundle sNow = new Bundle();

    private final Context mContext;
    private final ContentResolver mResolver;
    private final SharedPreferences mPrefs;
    private Handler mHandler;
    private Set<String> mWants = new ArraySet<>();
    private boolean mUnlocked;

    LockFactsKeeper(Context context) {
        mContext = context;
        mResolver = context.getContentResolver();
        mPrefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** A copy of what is known now. */
    static Bundle now() {
        synchronized (LOCK) {
            return new Bundle(sNow);
        }
    }

    void start() {
        // the weather service may take its time: nobody else waits on this thread
        final HandlerThread t = new HandlerThread("LoxyFacts", android.os.Process.THREAD_PRIORITY_BACKGROUND);
        t.start();
        mHandler = new Handler(t.getLooper());
        mUnlocked = mContext.getSystemService(UserManager.class).isUserUnlocked();
        mResolver.registerContentObserver(LoxyCanvasStore.URI, false, new ContentObserver(mHandler) {
            @Override
            public void onChange(boolean self) {
                look();
            }
        });
        final IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_USER_UNLOCKED);
        f.addAction(Intent.ACTION_DATE_CHANGED);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED);
        f.addAction(BluetoothDevice.ACTION_ACL_CONNECTED);
        f.addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED);
        f.addAction(BluetoothDevice.ACTION_BATTERY_LEVEL_CHANGED);
        mContext.registerReceiver(mReceiver, f, null, mHandler, Context.RECEIVER_EXPORTED);
        mHandler.post(this::look);
    }

    private final BroadcastReceiver mReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent i) {
            final String a = i.getAction();
            if (a == null) return;
            switch (a) {
                case Intent.ACTION_USER_UNLOCKED:
                    mUnlocked = true;
                    calendar();
                    alarm();
                    break;
                case Intent.ACTION_DATE_CHANGED:
                case Intent.ACTION_TIME_CHANGED:
                case Intent.ACTION_TIMEZONE_CHANGED:
                    alarm();
                    calendar();
                    sun();
                    midnight();
                    break;
                case Intent.ACTION_SCREEN_ON:
                    // an event that is over makes room for the next one; old weather is read again
                    calendar();
                    weather(false);
                    break;
                case AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED:
                    alarm();
                    break;
                default:
                    // the level is told a moment after the connection
                    mHandler.removeCallbacks(mDevices);
                    mHandler.postDelayed(mDevices, 1500L);
                    break;
            }
        }
    };

    // ------------------------------------------------------------------ who asks for what

    private void look() {
        final Set<String> wants = new ArraySet<>();
        final LoxyCanvasLayout l = LoxyCanvasStore.read(mResolver);
        for (String canvas : new String[] {LoxyCanvasLayout.LOCK, LoxyCanvasLayout.AOD}) {
            for (LoxyCanvasLayout.Element e : l.canvas(canvas)) {
                if (LoxyCanvasLayout.PIECE.equals(e.type)) {
                    wants.add(e.props.optString(LoxyCanvasLayout.WHAT, ""));
                } else if (LoxyCanvasLayout.live(e)) {
                    final String off = "," + e.props.optString("hidden", "") + ",";
                    if (!off.contains(",weather,")) wants.add(WEATHER);
                    if (!off.contains(",music,")) wants.add(MUSIC);
                }
            }
        }
        if (wants.equals(mWants)) return;
        mWants = wants;
        alarm();
        calendar();
        steps();
        sun();
        weather(false);
        music();
        mDevices.run();
        Log.i(TAG, "The lock screen asks for " + wants);
    }

    private boolean wants(String what) {
        return mWants.contains(what);
    }

    private interface Change {
        void to(Bundle b);
    }

    /** Writes into what is known and tells those who show it, if it is something new. */
    private void write(Change change) {
        synchronized (LOCK) {
            final Bundle b = new Bundle(sNow);
            change.to(b);
            if (same(b, sNow)) return;
            sNow = b;
        }
        mResolver.notifyChange(LoxyFacts.URI, null);
    }

    private static boolean same(Bundle a, Bundle b) {
        if (!a.keySet().equals(b.keySet())) return false;
        for (String k : a.keySet()) {
            if (!java.util.Objects.deepEquals(a.get(k), b.get(k))) return false;
        }
        return true;
    }

    // ------------------------------------------------------------------ alarm, calendar

    private void alarm() {
        final AlarmManager.AlarmClockInfo i = wants(ALARM)
                ? mContext.getSystemService(AlarmManager.class).getNextAlarmClock() : null;
        write(b -> {
            if (i == null) b.remove(LoxyFacts.ALARM);
            else b.putLong(LoxyFacts.ALARM, i.getTriggerTime());
        });
    }

    private boolean mCalendarWatched;
    private final Runnable mCalendar = this::calendar;

    private void calendar() {
        mHandler.removeCallbacks(mCalendar);
        final Bundle e = new Bundle();
        if (wants(EVENT) && mUnlocked) {
            if (!mCalendarWatched) {
                mCalendarWatched = true;
                mResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, new ContentObserver(mHandler) {
                    @Override
                    public void onChange(boolean self) {
                        // a sync says the same thing many times
                        mHandler.removeCallbacks(mCalendar);
                        mHandler.postDelayed(mCalendar, 1000L);
                    }
                });
            }
            nextEvent(e);
        }
        if (mUnlocked && LoxyKeys.getInt(mResolver, LoxyKeys.MOMENTS, 1) != 0) holiday(e);
        write(b -> {
            for (String k : new String[] {LoxyFacts.EVENT_TITLE, LoxyFacts.EVENT_BEGIN, LoxyFacts.EVENT_END,
                    LoxyFacts.EVENT_ALL_DAY, LoxyFacts.HOLIDAY, LoxyFacts.HOLIDAY_DAY}) {
                b.remove(k);
            }
            b.putAll(e);
        });
    }

    /** The accounts of the calendars that hold nothing but a country's holidays. */
    private static final String HOLIDAYS = "%#holiday@group.v.calendar.google.com";

    /** Item 403.9: what today is called in the phone's holiday calendar, if it has one (Ramazan Bayramı, Kurban Bayramı). */
    private void holiday(Bundle out) {
        final long day = midnight(System.currentTimeMillis());
        // a day-long event lies between two midnights of UTC
        final long noon = day + DAY_MS / 2;
        final Uri.Builder u = CalendarContract.Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(u, noon);
        ContentUris.appendId(u, noon);
        try (Cursor c = mResolver.query(u.build(), new String[] {CalendarContract.Instances.TITLE},
                CalendarContract.Instances.OWNER_ACCOUNT + " LIKE ? AND " + CalendarContract.Instances.ALL_DAY + "=1",
                new String[] {HOLIDAYS}, null)) {
            if (c == null || !c.moveToFirst() || c.getString(0) == null) return;
            // "(tahmini)" and the like is a note of the calendar's, not part of the name
            final String name = c.getString(0).replaceAll("\\s*\\([^)]*\\)", "").trim();
            if (name.isEmpty()) return;
            out.putString(LoxyFacts.HOLIDAY, name);
            out.putLong(LoxyFacts.HOLIDAY_DAY, day);
        } catch (RuntimeException e) {
            Log.w(TAG, "The holiday calendar cannot be read", e);
        }
    }

    /** The first event of today that is not over; one with a time comes before one that lasts all day. */
    private void nextEvent(Bundle out) {
        final long now = System.currentTimeMillis();
        final long end = midnight(now) + DAY_MS;
        final Uri.Builder u = CalendarContract.Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(u, now);
        ContentUris.appendId(u, end - 1L);
        final String[] what = {CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY,
                CalendarContract.Instances.SELF_ATTENDEE_STATUS};
        try (Cursor c = mResolver.query(u.build(), what, CalendarContract.Instances.VISIBLE + "=1", null,
                CalendarContract.Instances.ALL_DAY + " ASC, " + CalendarContract.Instances.BEGIN + " ASC")) {
            while (c != null && c.moveToNext()) {
                if (c.getInt(4) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED) continue;
                final boolean day = c.getInt(3) != 0;
                if (!day && c.getLong(2) <= now) continue;
                // what notifications may not say on the locked screen, this does not say either
                final boolean open = Settings.Secure.getInt(mResolver,
                        Settings.Secure.LOCK_SCREEN_ALLOW_PRIVATE_NOTIFICATIONS, 1) != 0;
                final String title = c.getString(0);
                out.putString(LoxyFacts.EVENT_TITLE, open && title != null && !title.isEmpty() ? title : "Etkinlik");
                out.putLong(LoxyFacts.EVENT_BEGIN, day ? midnight(now) : c.getLong(1));
                out.putLong(LoxyFacts.EVENT_END, day ? end : c.getLong(2));
                out.putBoolean(LoxyFacts.EVENT_ALL_DAY, day);
                if (!day) mHandler.postDelayed(mCalendar, Math.max(1000L, c.getLong(2) - now + 500L));
                return;
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "The calendar cannot be read", e);
        }
    }

    // ------------------------------------------------------------------ steps

    private Sensor mStepSensor;
    private final SensorEventListener mStepListener = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent e) {
            counted((long) e.values[0]);
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {}
    };

    private void steps() {
        final SensorManager sm = mContext.getSystemService(SensorManager.class);
        final Sensor s = sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER);
        write(b -> b.putBoolean(LoxyFacts.STEPS_SENSOR, s != null));
        final boolean on = wants(STEPS) && s != null;
        if (on == (mStepSensor != null)) return;
        if (on) {
            // the sensor collects by itself and tells once a minute: it wakes nobody
            if (sm.registerListener(mStepListener, s, SensorManager.SENSOR_DELAY_NORMAL, 60_000_000, mHandler)) mStepSensor = s;
        } else {
            sm.unregisterListener(mStepListener);
            mStepSensor = null;
            write(b -> b.remove(LoxyFacts.STEPS));
        }
    }

    /** {@code total}: every step since the phone started. Today's are those above what it was at midnight. */
    private void counted(long total) {
        final long today = midnight(System.currentTimeMillis());
        final long last = mPrefs.getLong("steps_last", -1L);
        long base = mPrefs.getLong("steps_base", -1L);
        long before = mPrefs.getLong("steps_before", 0L);
        if (mPrefs.getLong("steps_day", 0L) != today || base < 0L) {
            base = total;
            before = 0L;
        } else if (total < last) {
            // the phone was restarted: what it counted until then stays counted
            before += Math.max(0L, last - base);
            base = 0L;
        }
        mPrefs.edit().putLong("steps_day", today).putLong("steps_base", base).putLong("steps_before", before)
                .putLong("steps_last", total).apply();
        final int steps = (int) Math.max(0L, total - base + before);
        write(b -> b.putInt(LoxyFacts.STEPS, steps));
    }

    private void midnight() {
        final long last = mPrefs.getLong("steps_last", -1L);
        if (mStepSensor != null && last >= 0L) counted(last);
    }

    // ------------------------------------------------------------------ sun, weather

    private void sun() {
        final boolean on = wants(SUN);
        final long[] s = on ? sunOf(System.currentTimeMillis()) : new long[2];
        write(b -> {
            if (s[0] == 0L || s[1] == 0L) {
                b.remove(LoxyFacts.SUNRISE);
                b.remove(LoxyFacts.SUNSET);
            } else {
                b.putLong(LoxyFacts.SUNRISE, s[0]);
                b.putLong(LoxyFacts.SUNSET, s[1]);
            }
        });
    }

    /** Today's sunrise and sunset, computed on the phone; {0, 0} where the sun does not rise or set today. */
    private long[] sunOf(long now) {
        final double[] at = new LocationHelper(mContext).approximateLocation();
        final long day = midnight(now);
        final long[] out = new long[2];
        double was = SolarCalculator.elevation(day, at[0], at[1]);
        for (int m = 1; m <= 1440; m++) {
            final long t = day + m * 60_000L;
            final double is = SolarCalculator.elevation(t, at[0], at[1]);
            if (was < HORIZON && is >= HORIZON && out[0] == 0L) out[0] = t;
            if (was >= HORIZON && is < HORIZON) out[1] = t;
            was = is;
        }
        return out;
    }

    private final Runnable mWeather = () -> weather(false);
    private ConnectivityManager.NetworkCallback mNetwork;

    private void weather(boolean online) {
        mHandler.removeCallbacks(mWeather);
        if (!wants(WEATHER)) {
            mPrefs.edit().remove("weather").apply();
            showWeather();
            return;
        }
        final long age = System.currentTimeMillis() - mPrefs.getLong("weather_at", 0L);
        if (age < 0L || age >= WEATHER_FRESH_MS || !mPrefs.contains("weather")) {
            try {
                final String said = ask();
                readWeather(said);
                mPrefs.edit().putString("weather", said).putLong("weather_at", System.currentTimeMillis()).apply();
            } catch (IOException | JSONException | RuntimeException e) {
                Log.i(TAG, "No weather now: " + e.getMessage());
                if (!online) waitForNetwork();
            }
        }
        showWeather();
        mHandler.postDelayed(mWeather, WEATHER_FRESH_MS);
    }

    /** Asks again as soon as there is a network, once. */
    private void waitForNetwork() {
        if (mNetwork != null) return;
        final ConnectivityManager cm = mContext.getSystemService(ConnectivityManager.class);
        mNetwork = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(Network network) {
                if (mNetwork != this) return;
                mNetwork = null;
                cm.unregisterNetworkCallback(this);
                mHandler.postDelayed(() -> weather(true), 2000L);
            }
        };
        cm.registerDefaultNetworkCallback(mNetwork, mHandler);
    }

    private String ask() throws IOException {
        // rounded to about ten kilometres on the phone: the service never gets where the user is
        final double[] at = new LocationHelper(mContext).approximateLocation();
        final URL url = new URL(String.format(Locale.ROOT, "https://api.open-meteo.com/v1/forecast?latitude=%.1f"
                + "&longitude=%.1f&current=temperature_2m,weather_code,is_day&daily=temperature_2m_max,temperature_2m_min"
                + "&timezone=auto&forecast_days=1", at[0], at[1]));
        final HttpURLConnection h = (HttpURLConnection) url.openConnection();
        h.setConnectTimeout(8000);
        h.setReadTimeout(10_000);
        h.setRequestProperty("Accept", "application/json");
        h.setRequestProperty("User-Agent", "Loxy/1");
        try {
            if (h.getResponseCode() != 200) throw new IOException("http " + h.getResponseCode());
            try (InputStream in = h.getInputStream(); ByteArrayOutputStream o = new ByteArrayOutputStream()) {
                final byte[] part = new byte[4096];
                int n;
                while ((n = in.read(part)) > 0) {
                    o.write(part, 0, n);
                    if (o.size() > 64 * 1024) throw new IOException("too long");
                }
                return o.toString(StandardCharsets.UTF_8);
            }
        } finally {
            h.disconnect();
        }
    }

    private static Bundle readWeather(String said) throws JSONException {
        final JSONObject o = new JSONObject(said);
        final JSONObject now = o.getJSONObject("current");
        final JSONObject day = o.getJSONObject("daily");
        final Bundle b = new Bundle();
        b.putInt(LoxyFacts.WEATHER_CODE, now.getInt("weather_code"));
        b.putBoolean(LoxyFacts.WEATHER_DAY, now.optInt("is_day", 1) == 1);
        b.putInt(LoxyFacts.WEATHER_NOW, (int) Math.round(now.getDouble("temperature_2m")));
        b.putInt(LoxyFacts.WEATHER_HIGH, (int) Math.round(day.getJSONArray("temperature_2m_max").getDouble(0)));
        b.putInt(LoxyFacts.WEATHER_LOW, (int) Math.round(day.getJSONArray("temperature_2m_min").getDouble(0)));
        return b;
    }

    private void showWeather() {
        Bundle w = null;
        final String said = mPrefs.getString("weather", null);
        if (said != null && System.currentTimeMillis() - mPrefs.getLong("weather_at", 0L) < WEATHER_OLD_MS) {
            try {
                w = readWeather(said);
            } catch (JSONException e) {
                Log.w(TAG, "Broken weather", e);
            }
        }
        final Bundle known = w;
        write(b -> {
            for (String k : new String[] {LoxyFacts.WEATHER_CODE, LoxyFacts.WEATHER_DAY, LoxyFacts.WEATHER_NOW,
                    LoxyFacts.WEATHER_HIGH, LoxyFacts.WEATHER_LOW}) {
                b.remove(k);
            }
            if (known != null) b.putAll(known);
        });
    }

    // ------------------------------------------------------------------ music

    private boolean mSessionsWatched;
    private MediaController mPlayer;
    private final MediaSessionManager.OnActiveSessionsChangedListener mSessions = this::sessions;
    private final MediaController.Callback mPlayerSays = new MediaController.Callback() {
        @Override
        public void onPlaybackStateChanged(PlaybackState state) {
            playing();
        }

        @Override
        public void onMetadataChanged(MediaMetadata metadata) {
            playing();
        }

        @Override
        public void onSessionDestroyed() {
            music();
        }
    };

    private void music() {
        final MediaSessionManager m = mContext.getSystemService(MediaSessionManager.class);
        final boolean on = wants(MUSIC);
        try {
            if (on && !mSessionsWatched) m.addOnActiveSessionsChangedListener(mSessions, null, mHandler);
            if (!on && mSessionsWatched) m.removeOnActiveSessionsChangedListener(mSessions);
            mSessionsWatched = on;
            sessions(on ? m.getActiveSessions(null) : null);
        } catch (SecurityException e) {
            Log.w(TAG, "The players cannot be read", e);
        }
    }

    private void sessions(List<MediaController> all) {
        MediaController best = null;
        if (all != null) {
            for (MediaController c : all) {
                if (best == null || !plays(best) && plays(c)) best = c;
            }
        }
        if (mPlayer != null) mPlayer.unregisterCallback(mPlayerSays);
        mPlayer = best;
        if (best != null) best.registerCallback(mPlayerSays, mHandler);
        playing();
    }

    private static boolean plays(MediaController c) {
        final PlaybackState s = c.getPlaybackState();
        return s != null && s.isActive();
    }

    private void playing() {
        final MediaController c = mPlayer;
        final MediaMetadata d = c != null ? c.getMetadata() : null;
        final PlaybackState s = c != null ? c.getPlaybackState() : null;
        final CharSequence title = d != null && d.getDescription() != null ? d.getDescription().getTitle() : null;
        write(b -> {
            if (title == null || title.length() == 0 || s == null || s.getState() == PlaybackState.STATE_NONE
                    || s.getState() == PlaybackState.STATE_STOPPED) {
                for (String k : new String[] {LoxyFacts.MUSIC_TITLE, LoxyFacts.MUSIC_ARTIST, LoxyFacts.MUSIC_PLAYING,
                        LoxyFacts.MUSIC_POSITION, LoxyFacts.MUSIC_AT, LoxyFacts.MUSIC_LENGTH}) {
                    b.remove(k);
                }
                return;
            }
            final CharSequence by = d.getDescription().getSubtitle();
            b.putString(LoxyFacts.MUSIC_TITLE, title.toString());
            b.putString(LoxyFacts.MUSIC_ARTIST, by != null ? by.toString() : "");
            b.putBoolean(LoxyFacts.MUSIC_PLAYING, s.getState() == PlaybackState.STATE_PLAYING);
            b.putLong(LoxyFacts.MUSIC_POSITION, Math.max(0L, s.getPosition()));
            b.putLong(LoxyFacts.MUSIC_AT, s.getLastPositionUpdateTime());
            b.putLong(LoxyFacts.MUSIC_LENGTH, Math.max(0L, d.getLong(MediaMetadata.METADATA_KEY_DURATION)));
        });
    }

    // ------------------------------------------------------------------ connected devices

    private final Runnable mDevices = this::devices;

    private void devices() {
        final List<String> names = new ArrayList<>();
        final List<Integer> kinds = new ArrayList<>();
        final List<Integer> levels = new ArrayList<>();
        final BluetoothManager m = mContext.getSystemService(BluetoothManager.class);
        final BluetoothAdapter a = m != null ? m.getAdapter() : null;
        if (wants(DEVICES) && a != null && a.isEnabled()) {
            try {
                for (BluetoothDevice d : a.getBondedDevices()) {
                    if (!d.isConnected()) continue;
                    final int level = d.getBatteryLevel();
                    // a device that does not say its battery is not shown with a made-up one
                    if (level < 0 || level > 100) continue;
                    final String name = d.getAlias() != null ? d.getAlias() : d.getName();
                    names.add(name != null ? name : "");
                    kinds.add(kind(d.getBluetoothClass()));
                    levels.add(level);
                }
            } catch (SecurityException e) {
                Log.w(TAG, "Bluetooth cannot be read", e);
            }
        }
        write(b -> {
            b.putStringArray(LoxyFacts.DEVICE_NAMES, names.toArray(new String[0]));
            b.putIntArray(LoxyFacts.DEVICE_KINDS, kinds.stream().mapToInt(Integer::intValue).toArray());
            b.putIntArray(LoxyFacts.DEVICE_LEVELS, levels.stream().mapToInt(Integer::intValue).toArray());
        });
    }

    private static int kind(BluetoothClass c) {
        if (c == null) return LoxyFacts.KIND_OTHER;
        switch (c.getMajorDeviceClass()) {
            case BluetoothClass.Device.Major.WEARABLE:
                return LoxyFacts.KIND_WATCH;
            case BluetoothClass.Device.Major.AUDIO_VIDEO:
                switch (c.getDeviceClass()) {
                    case BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER:
                    case BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO:
                    case BluetoothClass.Device.AUDIO_VIDEO_HIFI_AUDIO:
                        return LoxyFacts.KIND_SPEAKER;
                    default:
                        return LoxyFacts.KIND_HEADSET;
                }
            case BluetoothClass.Device.Major.PERIPHERAL:
                // the lower bits say gamepad or joystick, bits 6 and 7 keyboard and pointer
                final int d = c.getDeviceClass();
                if ((d & 0x3C) == 0x04 || (d & 0x3C) == 0x08) return LoxyFacts.KIND_GAMEPAD;
                if ((d & 0x40) != 0) return LoxyFacts.KIND_KEYBOARD;
                return (d & 0x80) != 0 ? LoxyFacts.KIND_MOUSE : LoxyFacts.KIND_OTHER;
            default:
                return LoxyFacts.KIND_OTHER;
        }
    }

    private static long midnight(long at) {
        final Calendar c = Calendar.getInstance();
        c.setTimeInMillis(at);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }
}
