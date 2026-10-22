/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.shortcuts.contract;

import android.net.Uri;

/**
 * The contract between Kestirmeler (com.loxy.shortcuts, owner of the data and the UI) and
 * LoxyServices (com.loxy.services, the system uid process that runs shortcuts and hosts the
 * automation engine). This one file is compiled into both APKs (filegroup
 * "LoxyShortcutsContract"), so the names below can never drift apart.
 *
 * <h3>Data (owned by Kestirmeler)</h3>
 * content://com.loxy.shortcuts.data/shortcuts[/&lt;id&gt;] and .../automations[/&lt;id&gt;]: cursor
 * columns {@link #COL_ID}, {@link #COL_NAME}, {@link #COL_ENABLED} and {@link #COL_JSON} (the
 * whole object). Read only, guarded by {@link #PERMISSION}; every change is announced with
 * notifyChange on {@link #BASE_URI} (descendants included).
 *
 * <pre>
 * shortcut   {"id":"s…","name":"…","color":ARGB,"icon":"bolt","steps":[step…]}
 * step       {"type":"wifi|bluetooth|flashlight|dnd|mobile_data","mode":"on|off|toggle"}
 *            {"type":"ringer","mode":"normal|vibrate|silent"}
 *            {"type":"brightness","value":0..100 | -1 (automatic)}
 *            {"type":"volume","value":0..100}               media volume
 *            {"type":"app","package":"pkg"}
 *            {"type":"url","url":"https://…"}
 *            {"type":"theme","name":"saved theme name"}      loxy_saved_themes entry
 *            {"type":"wallpaper","pair":"pair00_pearl_wave"}
 *            {"type":"screenshot"} {"type":"lock"}
 *            {"type":"media","key":"play_pause|play|pause|next|previous"}
 *            {"type":"wait","seconds":1..600}
 *            {"type":"system","action":"back|home|recents|notifications|quick_settings"}
 * automation {"id":"a…","name":"…","enabled":true,"shortcut":"s…",
 *             "trigger":{"type":"time","hour":7,"minute":30,"days":127}
 *                     | {"type":"charger","state":"connected|disconnected"}
 *                     | {"type":"headphones"}
 *                     | {"type":"bt_device","address":"AA:BB:…" (empty = any),"name":"…"}
 *                     | {"type":"wifi","ssid":"…"}
 *                     | {"type":"app","package":"pkg"}
 *                     | {"type":"screen_on"},
 *             "conditions":{"days":127,"from":-1|minute of day,"to":-1|minute of day,
 *                           "charging":"any|yes|no","battery_below":0|1..100}}
 * </pre>
 * Days are a bit mask, bit 0 = Monday … bit 6 = Sunday ({@link #dayBit(int)}).
 *
 * <h3>Running (owned by LoxyServices)</h3>
 * An explicit broadcast {@link #ACTION_RUN} to {@link #SERVICES_PACKAGE}/{@link #RECEIVER_CLASS}
 * with {@link #EXTRA_ID} (a saved shortcut) or {@link #EXTRA_STEPS} (+ {@link #EXTRA_NAME}, an
 * unsaved draft being tried in the editor). The receiver requires {@link #PERMISSION}.
 * Gestures (edge gestures, back tap) run a shortcut with the action "shortcut:&lt;id&gt;".
 *
 * <p>System facts Kestirmeler cannot read itself come from LoxyServices'
 * content://com.loxy.services.bridge call() methods (same permission).
 */
public final class ShortcutsContract {
    private ShortcutsContract() {}

    /** Signature permission, declared by LoxyServices; held by Kestirmeler and Settings. */
    public static final String PERMISSION = "com.loxy.permission.SHORTCUTS";

    // ------------------------------------------------------------------ data provider
    public static final String PACKAGE = "com.loxy.shortcuts";
    public static final String AUTHORITY = "com.loxy.shortcuts.data";
    public static final Uri BASE_URI = Uri.parse("content://" + AUTHORITY);
    public static final String PATH_SHORTCUTS = "shortcuts";
    public static final String PATH_AUTOMATIONS = "automations";
    public static final Uri SHORTCUTS_URI = Uri.withAppendedPath(BASE_URI, PATH_SHORTCUTS);
    public static final Uri AUTOMATIONS_URI = Uri.withAppendedPath(BASE_URI, PATH_AUTOMATIONS);
    public static final String COL_ID = "id";
    public static final String COL_NAME = "name";
    /** 1/0; shortcuts are always 1. */
    public static final String COL_ENABLED = "enabled";
    public static final String COL_JSON = "json";

    // ------------------------------------------------------------------ LoxyServices
    public static final String SERVICES_PACKAGE = "com.loxy.services";
    public static final String RECEIVER_CLASS = "com.loxy.services.ShortcutReceiver";
    public static final String ACTION_RUN = "com.loxy.services.action.RUN_SHORTCUT";
    public static final String EXTRA_ID = "id";
    public static final String EXTRA_STEPS = "steps";
    public static final String EXTRA_NAME = "name";
    public static final String EXTRA_SOURCE = "source";

    public static final String BRIDGE_AUTHORITY = "com.loxy.services.bridge";
    public static final Uri BRIDGE_URI = Uri.parse("content://" + BRIDGE_AUTHORITY);
    /** Saved Wi-Fi networks: {@link #KEY_NAMES} (SSIDs) and {@link #KEY_CURRENT}. */
    public static final String METHOD_WIFI_NETWORKS = "wifi_networks";
    /** Paired Bluetooth devices: {@link #KEY_NAMES} and {@link #KEY_ADDRESSES}. */
    public static final String METHOD_BT_DEVICES = "bt_devices";
    /** What this device has: boolean {@link #KEY_TORCH}, {@link #KEY_MOBILE_DATA} … */
    public static final String METHOD_CAPABILITIES = "capabilities";
    public static final String KEY_NAMES = "names";
    public static final String KEY_ADDRESSES = "addresses";
    public static final String KEY_CURRENT = "current";
    public static final String KEY_TORCH = "torch";
    public static final String KEY_MOBILE_DATA = "mobile_data";
    public static final String KEY_WIFI = "wifi";
    public static final String KEY_BLUETOOTH = "bluetooth";

    // ------------------------------------------------------------------ JSON keys
    public static final String K_ID = "id";
    public static final String K_NAME = "name";
    public static final String K_COLOR = "color";
    public static final String K_ICON = "icon";
    public static final String K_STEPS = "steps";
    public static final String K_TYPE = "type";
    public static final String K_MODE = "mode";
    public static final String K_VALUE = "value";
    public static final String K_PACKAGE = "package";
    public static final String K_URL = "url";
    public static final String K_SECONDS = "seconds";
    public static final String K_KEY = "key";
    public static final String K_PAIR = "pair";
    public static final String K_ACTION = "action";
    public static final String K_ENABLED = "enabled";
    public static final String K_SHORTCUT = "shortcut";
    public static final String K_TRIGGER = "trigger";
    public static final String K_CONDITIONS = "conditions";
    public static final String K_HOUR = "hour";
    public static final String K_MINUTE = "minute";
    public static final String K_DAYS = "days";
    public static final String K_STATE = "state";
    public static final String K_ADDRESS = "address";
    public static final String K_SSID = "ssid";
    public static final String K_FROM = "from";
    public static final String K_TO = "to";
    public static final String K_CHARGING = "charging";
    public static final String K_BATTERY_BELOW = "battery_below";

    // ------------------------------------------------------------------ steps
    public static final String STEP_WIFI = "wifi";
    public static final String STEP_BLUETOOTH = "bluetooth";
    public static final String STEP_FLASHLIGHT = "flashlight";
    public static final String STEP_DND = "dnd";
    public static final String STEP_MOBILE_DATA = "mobile_data";
    public static final String STEP_RINGER = "ringer";
    public static final String STEP_BRIGHTNESS = "brightness";
    public static final String STEP_VOLUME = "volume";
    public static final String STEP_APP = "app";
    public static final String STEP_URL = "url";
    public static final String STEP_THEME = "theme";
    public static final String STEP_WALLPAPER = "wallpaper";
    public static final String STEP_SCREENSHOT = "screenshot";
    public static final String STEP_LOCK = "lock";
    public static final String STEP_MEDIA = "media";
    public static final String STEP_WAIT = "wait";
    public static final String STEP_SYSTEM = "system";

    public static final String MODE_ON = "on";
    public static final String MODE_OFF = "off";
    public static final String MODE_TOGGLE = "toggle";

    public static final String RINGER_NORMAL = "normal";
    public static final String RINGER_VIBRATE = "vibrate";
    public static final String RINGER_SILENT = "silent";

    public static final String MEDIA_PLAY_PAUSE = "play_pause";
    public static final String MEDIA_PLAY = "play";
    public static final String MEDIA_PAUSE = "pause";
    public static final String MEDIA_NEXT = "next";
    public static final String MEDIA_PREVIOUS = "previous";

    /** Brightness value meaning "automatic brightness on". */
    public static final int BRIGHTNESS_AUTO = -1;

    public static final String SYSTEM_BACK = "back";
    public static final String SYSTEM_HOME = "home";
    public static final String SYSTEM_RECENTS = "recents";
    public static final String SYSTEM_NOTIFICATIONS = "notifications";
    public static final String SYSTEM_QUICK_SETTINGS = "quick_settings";

    public static final int MAX_STEPS = 40;
    public static final int MAX_WAIT_SECONDS = 600;

    /** URL schemes a URL step may open. */
    public static boolean isAllowedUrl(String url) {
        if (url == null) return false;
        Uri u = Uri.parse(url.trim());
        String s = u.getScheme();
        if (s == null) return false;
        switch (s.toLowerCase(java.util.Locale.ROOT)) {
            case "http":
            case "https":
                return u.getHost() != null && !u.getHost().isEmpty();
            case "mailto":
            case "tel":
            case "sms":
            case "smsto":
            case "geo":
                return true;
            default:
                return false;
        }
    }

    // ------------------------------------------------------------------ automations
    public static final String TRIGGER_TIME = "time";
    public static final String TRIGGER_CHARGER = "charger";
    public static final String TRIGGER_HEADPHONES = "headphones";
    public static final String TRIGGER_BT_DEVICE = "bt_device";
    public static final String TRIGGER_WIFI = "wifi";
    public static final String TRIGGER_APP = "app";
    public static final String TRIGGER_SCREEN_ON = "screen_on";

    public static final String STATE_CONNECTED = "connected";
    public static final String STATE_DISCONNECTED = "disconnected";

    public static final String CHARGING_ANY = "any";
    public static final String CHARGING_YES = "yes";
    public static final String CHARGING_NO = "no";

    /** Every day of the week. */
    public static final int DAYS_ALL = 0x7F;
    /** Monday to Friday. */
    public static final int DAYS_WEEKDAYS = 0x1F;
    /** Saturday and Sunday. */
    public static final int DAYS_WEEKEND = 0x60;

    /** The {@link #K_DAYS} bit of a {@link java.util.Calendar#DAY_OF_WEEK} value. */
    public static int dayBit(int calendarDayOfWeek) {
        // Calendar: SUNDAY = 1, MONDAY = 2 … SATURDAY = 7; bit 0 = Monday … bit 6 = Sunday.
        return 1 << ((calendarDayOfWeek + 5) % 7);
    }

    /** True when minute of day {@code now} is inside [from, to), which may wrap midnight. */
    public static boolean inWindow(int now, int from, int to) {
        if (from < 0 || to < 0 || from == to) return true;
        return from < to ? (now >= from && now < to) : (now >= from || now < to);
    }
}
