/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.content.ContentResolver;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;

/**
 * Item 399: what the small pieces of the lock screen and the AOD say. LoxyServices reads it from the phone (only what a
 * piece on one of the two screens asks for) and gives it to callers that hold {@link LoxyCanvasStore#PERMISSION}; a
 * thing it does not know is not in the bundle. Observe {@link #URI} for changes.
 */
public final class LoxyFacts {
    private LoxyFacts() {}

    public static final String AUTHORITY = "com.loxy.services.facts";
    public static final Uri URI = Uri.parse("content://" + AUTHORITY + "/now");
    public static final String METHOD_GET = "get";

    /** long: when the next alarm rings. */
    public static final String ALARM = "alarm";
    public static final String EVENT_TITLE = "event_title";
    public static final String EVENT_BEGIN = "event_begin";
    public static final String EVENT_END = "event_end";
    public static final String EVENT_ALL_DAY = "event_all_day";
    /** int: steps since midnight; {@link #STEPS_SENSOR} says whether the phone can count at all. */
    public static final String STEPS = "steps";
    /** The day's name in the phone's holiday calendar, and the midnight it is about. */
    public static final String HOLIDAY = "holiday";
    public static final String HOLIDAY_DAY = "holiday_day";
    public static final String STEPS_SENSOR = "steps_sensor";
    /** int: WMO weather code; whole degrees Celsius. */
    public static final String WEATHER_CODE = "weather_code";
    public static final String WEATHER_DAY = "weather_day";
    public static final String WEATHER_NOW = "weather_now";
    public static final String WEATHER_LOW = "weather_low";
    public static final String WEATHER_HIGH = "weather_high";
    /** long: today's. */
    public static final String SUNRISE = "sunrise";
    public static final String SUNSET = "sunset";
    public static final String MUSIC_TITLE = "music_title";
    public static final String MUSIC_ARTIST = "music_artist";
    public static final String MUSIC_PLAYING = "music_playing";
    /** long: where the player was at {@link #MUSIC_AT} (elapsed realtime), and how long the piece is; ms. */
    public static final String MUSIC_POSITION = "music_position";
    public static final String MUSIC_AT = "music_at";
    public static final String MUSIC_LENGTH = "music_length";
    /** String[], int[] ({@link #KIND_HEADSET} ...), int[] 0..100: what is connected and says its battery. */
    public static final String DEVICE_NAMES = "device_names";
    public static final String DEVICE_KINDS = "device_kinds";
    public static final String DEVICE_LEVELS = "device_levels";
    public static final int KIND_OTHER = 0;
    public static final int KIND_HEADSET = 1;
    public static final int KIND_WATCH = 2;
    public static final int KIND_SPEAKER = 3;
    public static final int KIND_KEYBOARD = 4;
    public static final int KIND_MOUSE = 5;
    public static final int KIND_GAMEPAD = 6;

    /** What is known now; empty when LoxyServices is not there (never throws). */
    public static Bundle read(ContentResolver cr) {
        try {
            final Bundle b = cr.call(URI, METHOD_GET, null, null);
            return b != null ? b : new Bundle();
        } catch (RuntimeException e) {
            Log.w("LoxyFacts", "Nothing known", e);
            return new Bundle();
        }
    }
}
