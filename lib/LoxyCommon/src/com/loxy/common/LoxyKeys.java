/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.content.ContentResolver;
import android.provider.Settings;

/**
 * The single contract between the Loxy UI settings pages (writers) and the
 * system components that render them (SystemUI, Launcher3, LoxyServices...).
 * Every value lives in {@link Settings.Secure} so changes are observable with a
 * ContentObserver and survive reboots. Keep keys and defaults here only.
 */
public final class LoxyKeys {
    private LoxyKeys() {}

    // ---------------------------------------------------------------- appearance
    /** "solar" | "light" | "dark" | "extra_dark" */
    public static final String THEME_MODE = "loxy_theme_mode";
    public static final String THEME_MODE_DEFAULT = "solar";
    /** Current solar darkness 0..100 written by LoxyServices (0 = noon, 100 = night). */
    public static final String SOLAR_LEVEL = "loxy_solar_level";
    /** 1 when the effective theme is Extra Dark (written by LoxyServices, read by SystemUI). */
    public static final String EXTRA_DARK_ACTIVE = "loxy_extra_dark_active";
    /** Manual latitude/longitude fallback "lat,lon" when no location is available. */
    public static final String SOLAR_MANUAL_LOCATION = "loxy_solar_manual_location";
    /** ARGB accent colour, 0 = follow wallpaper. */
    public static final String ACCENT_COLOR = "loxy_accent_color";
    /** UI scale in percent of the native density (75..125). */
    public static final String UI_SCALE = "loxy_ui_scale";
    public static final int UI_SCALE_DEFAULT = 90; // user decision 10 Nov (was 85)
    /** Rendering resolution preset: native | qhd | fhd | hd (width 1440/1080/720). */
    public static final String RESOLUTION = "loxy_resolution";
    /** Set once by LoxyServices after first-boot defaults were applied. */
    public static final String FIRST_BOOT_DONE = "loxy_first_boot_done";

    // ---------------------------------------------------------------- materials
    /** Of a surface that is not one of the glass file's parts; everything about glass itself is in that file ({@link LoxyCam}). */
    public static final String MATERIAL_PREFIX = "loxy_material_";

    // ---------------------------------------------------------------- lock screen
    public static final String CLOCK_STYLE = "loxy_clock_style";          // template id
    public static final String CLOCK_GLASS = "loxy_clock_glass";          // 1 glass, 0 solid
    public static final String CLOCK_ALPHA = "loxy_clock_alpha";          // 0..100
    public static final String CLOCK_WEIGHT = "loxy_clock_weight";        // 100..900
    public static final String CLOCK_COLOR = "loxy_clock_color";          // ARGB, 0 = auto
    public static final String CLOCK_SIZE = "loxy_clock_size";            // 50..150 %
    public static final String CLOCK_HEIGHT = "loxy_clock_height";        // 100..200 % numeral height
    public static final String CLOCK_WIDTH = "loxy_clock_width";          // 62..100 glass 'wdth' axis
    public static final String CLOCK_POSITION = "loxy_clock_position";    // top|center|bottom|left
    public static final String CLOCK_DEPTH = "loxy_clock_depth";          // 0/1
    public static final String LOCK_NOTIF_MODE = "loxy_lock_notif_mode";  // list|stack|count|compact (= icons)

    // ---------------------------------------------------------------- AOD
    /** Home screen version (item 272): "loxy" = the system image Launcher3, "yedek" = the 16 Dec backup. */
    public static final String HOME_VERSION = "loxy_home_version";
    public static final String AOD_STYLE = "loxy_aod_style"; // lock|dim_wallpaper|tam_ekran|black|orta|dots|led
    /** Item 404.7: the screen goes straight into the AOD, nothing gets dark in between; 1 by default. */
    public static final String AOD_DIRECT = "loxy_aod_direct";
    /** Akıllı AOD: no AOD in hours the user never looks at it (LoxyServices SmartAodController). */
    public static final String SMART_AOD = "loxy_smart_aod";               // 0/1 (1)
    /** Screen on, phone put in a pocket: the screen goes off. */
    public static final String POCKET_SCREEN_OFF = "loxy_pocket_off";      // 0/1 (1)
    public static final String LED_MATRIX_SIZE = "loxy_led_size";         // 5 | 10
    public static final String LED_MATRIX_FRAMES = "loxy_led_frames";     // JSON frames
    public static final String LED_MATRIX_FPS = "loxy_led_fps";
    public static final String LED_MATRIX_FLICKER = "loxy_led_flicker";   // 0/1

    // ---------------------------------------------------------------- charging & biometrics
    /** Item 149: 1 = every material becomes opaque acrylic (accessibility). */
    public static final String REDUCE_TRANSPARENCY = "loxy_reduce_transparency";
    public static final String CHARGE_ANIM = "loxy_charge_anim"; // energy (default)|notch (island only)|capsule|crystal|liquid|wave|rings|bolt|off
    public static final String CHARGE_ENERGY_HEIGHT = "loxy_charge_height"; // 0..100 % of screen
    public static final String FP_ANIM = "loxy_fp_anim";
    public static final String UNLOCK_ANIM = "loxy_unlock_anim";          // zoom|slide
    /** Item 404.6: while unlocking, the clock moves to the clock of the home screen or of the status bar; 1 by default. */
    public static final String UNLOCK_CLOCK = "loxy_unlock_clock";
    /** Written by the launcher: the clock on the home screen's open page ({@link LoxyClockPlaces.HomeClock}), "" without one. */
    public static final String HOME_CLOCK_AT = "loxy_home_clock_at";
    /** The wallpaper moves from the AOD over the lock screen to the home screen (item 281); 1 by default. */
    public static final String WALL_FLOW = "loxy_wall_flow";
    public static final String SCREEN_OFF_ANIM = "loxy_screen_off_anim";  // crt|crystal|fade|dots|off
    public static final String SCREEN_ON_ANIM = "loxy_screen_on_anim";

    // ---------------------------------------------------------------- live capsule
    /** Written by the island: "half,bottom,left,right", how far it reaches from the camera's middle and down, in pixels. */
    public static final String ISLAND_ROOM = "loxy_island_room";
    public static final String ISLAND_MODE = "loxy_island_mode"; // auto|island|notch|pill|nowbar|off

    // ---------------------------------------------------------------- volume & power
    public static final String VOLUME_POSITION = "loxy_volume_position";  // notch|right|left
    /** Time (ms) the island asked SystemUI to open the full volume panel (notch mode tap). */
    public static final String VOLUME_EXPAND = "loxy_volume_expand";
    public static final String VOLUME_MIXER = "loxy_volume_mixer";        // 0/1
    public static final String POWER_MENU_STYLE = "loxy_power_style";     // pills|slide|side
    public static final String POWER_ADVANCED = "loxy_power_advanced";    // 0/1

    // ---------------------------------------------------------------- notifications
    public static final String NOTIF_CARD_STYLE = "loxy_notif_card";      // ios|oneui|pixel|minimal
    public static final String HEADSUP_STYLE = "loxy_headsup_style";      // pill|card
    public static final String EDGE_LIGHT = "loxy_edge_light";            // 0/1
    public static final String EDGE_LIGHT_STYLE = "loxy_edge_style";      // line|wave|shimmer|pulse|prism
    public static final String EDGE_LIGHT_WIDTH = "loxy_edge_width";      // dp
    public static final String EDGE_LIGHT_DURATION = "loxy_edge_duration";// ms
    /** JSON object: { "pkg": { "color": int, "anim": str, "edge": int } } */
    public static final String APP_STYLES = "loxy_app_styles";
    /** Heads-up arrival animation: aosp|notch_detach (default notch_detach). */
    public static final String NOTIF_ANIM = "loxy_notif_anim";

    // ---------------------------------------------------------------- keyboard
    public static final String KB_THEME = "loxy_kb_theme";      // auto|dark|light|amoled|accent|aosp (default auto); glass = place "klavye"
    public static final String KB_ANIM = "loxy_kb_anim";        // the effect besides the rising letter: none|ripple|particles
    public static final String KB_TRAIL = "loxy_kb_trail";      // 0/1 gesture glow trail
    public static final String KB_EMOJI_ANIM = "loxy_kb_emoji_anim"; // 0/1 animated emoji
    /** Keyboard height in percent of the stock height. */
    public static final String KB_HEIGHT = "loxy_kb_height";    // 60..140 (100)
    /** Keyboard background: the theme's or a colour of the user's. */
    public static final String KB_BG = "loxy_kb_bg";            // theme|solid (theme)
    /** Custom colours ("#RRGGBB", "" = the theme's). */
    public static final String KB_BG_COLOR = "loxy_kb_bg_color";
    public static final String KB_KEY_COLOR = "loxy_kb_key_color";
    public static final String KB_TEXT_COLOR = "loxy_kb_text_color";
    /**
     * Key editor (Settings > Klavye > Tuş düzenleyici), JSON: {"keys": {"<letter>": {"out":
     * "<text>", "w": <width factor>}}, "order": {"<row>": ["<letter>", ...]}}; letters are the
     * lowercase labels of the alphabet layout, rows count the letter rows from the top.
     */
    public static final String KB_KEYMAP = "loxy_kb_keymap";

    // ---------------------------------------------------------------- navigation bar
    public static final String NAV_PILL = "loxy_nav_pill";      // wide|aosp|thin|long|hidden (default wide)
    public static final String NAV_BUTTONS = "loxy_nav_buttons";// aosp|loxy|dots|lines

    // ---------------------------------------------------------------- user decisions 15 Oct (LOXY_TASARIM_DILI.md §8b)
    public static final String DOCK_STYLE = "loxy_dock_style";          // float|edge|none (default float)
    public static final String DRAWER_BUTTON = "loxy_drawer_button";    // 0/1 (default 1)
    public static final String RECENTS_STYLE = "loxy_recents_style";    // stack|carousel (default stack)
    public static final String QS_SLIDER_STYLE = "loxy_qs_slider_style";// vertical|horizontal (default vertical)
    public static final String VOLUME_X = "loxy_volume_x";              // 0..1 fraction of the screen width
    public static final String VOLUME_Y = "loxy_volume_y";              // 0..1 fraction of the screen height
    public static final String NOTIF_GROUPING = "loxy_notif_grouping";  // stack|list (default stack)
    public static final String APPLY_MODE = "loxy_apply_mode";          // instant|button (default instant)
    public static final String SETTINGS_ICON_TINT = "loxy_settings_icon_tint"; // category|gray|accent
    // Component variants (20 Oct): styles of the stock Material components, see LoxyDesign.
    public static final String SWITCH_STYLE = "loxy_switch_style";       // standart|etiketli|cerceveli|aosp
    public static final String SWITCH_COLOR = "loxy_switch_color";       // yesil|vurgu (default yesil)
    public static final String SLIDER_STYLE = "loxy_slider_style";       // loxy|m3|thick|thin (default loxy; m3 = Android's slider everywhere)
    public static final String CHECK_STYLE = "loxy_check_style";         // loxy|aosp: check boxes / radios (default loxy)
    public static final String ALERT_STYLE = "loxy_alert_style";         // loxy|aosp: alert windows (default loxy)
    public static final String MENU_STYLE = "loxy_menu_style";           // loxy|aosp: pop-up menus (default loxy)
    // SystemUI (LoxySysuiKeys mirrors these)
    public static final String QS_CONNECTIVITY = "loxy_qs_connectivity"; // 0/1 big 2x2 module (default 1)
    public static final String QS_MEDIA_SIZE = "loxy_qs_media_size";     // large|medium|small (default large)
    public static final String LOCK_APP_1 = "loxy_lock_app_1";           // "pkg/.Activity" or pkg; unset = hidden
    public static final String LOCK_APP_2 = "loxy_lock_app_2";
    public static final String ISLAND_VISIBLE = "loxy_island_visible";   // 0/1 written by LoxyServices

    // ---------------------------------------------------------------- status bar & QS
    public static final String SB_BATTERY_STYLE = "loxy_sb_battery";      // icon|pill|circle|bar|dots|text
    public static final String SB_BATTERY_PERCENT = "loxy_sb_battery_pct";// 0/1
    public static final String SB_BATTERY_SIZE = "loxy_sb_battery_size";  // % of the status bar icon height, 80..140
    public static final String SB_CLOCK_POSITION = "loxy_sb_clock_pos";   // left|center|right
    public static final String SB_NET_SPEED = "loxy_sb_net_speed";        // 0/1
    public static final String SB_TO_TOP = "loxy_sb_to_top";              // 0/1 a tap on the bar brings the page back to its top (default 1)
    public static final String MOMENTS = "loxy_moments";                 // 0/1 New Year's fireworks, the light at 11:11, the names of days
    /** The year whose fireworks were already seen; "show" from the settings plays them now. */
    public static final String MOMENTS_YEAR = "loxy_moments_year";
    public static final String SB_HEIGHT = "loxy_sb_height";              // compact|normal|tall
    public static final String QS_LAYOUT = "loxy_qs_layout";              // dual|unified
    public static final String QS_COLUMNS = "loxy_qs_columns";
    public static final String QS_TILE_SHAPE = "loxy_qs_tile_shape";      // ios|pill|rounded
    public static final String QS_SLIDER_POSITION = "loxy_qs_slider_pos"; // top|bottom

    // ---------------------------------------------------------------- launcher
    public static final String HOME_GRID = "loxy_home_grid";              // "4x5".."7x8"
    public static final String ICON_SIZE = "loxy_icon_size";              // ICON_LEAST..ICON_MOST %
    /** Item 390: from small ones to as large as the grid has room for (the launcher never lets two touch). */
    public static final int ICON_LEAST = 70;
    public static final int ICON_MOST = 200;
    public static final int ICON_USUAL = 112;
    public static final String WIDGET_SHAPE = "loxy_widget_shape";        // item 391: loxy|round|pill|arch|four_sided_cookie
    public static final String ICON_LABELS = "loxy_icon_labels";          // show|hide|single
    public static final String ICON_BIG = "loxy_icon_big";                // item 347: 0 small with names, 1 large without
    public static final String FOLDER_STYLE = "loxy_folder_style";        // normal|large2|large3
    public static final String HIDDEN_APPS = "loxy_hidden_apps";          // comma separated pkgs
    public static final String HOME_SEARCH = "loxy_home_search";          // 0/1
    public static final String DRAWER_LAYOUT = "loxy_drawer_layout";      // vertical|paged|alpha
    public static final String ICON_RECOLOR = "loxy_icon_recolor";        // off|mono|duotone|glass
    public static final String ICON_PACK = "loxy_icon_pack";              // package name or ""
    public static final String ICON_ANIM = "loxy_icon_anim";              // 0/1
    public static final String HOME_LOCK = "loxy_home_lock";              // 0/1 lock the home layout

    // ------------------------------------------------ icon glass renderer (LOXY_SIMGE_VE_ANIMASYON_SARTNAMESI.md §1)
    public static final String ICON_MODE = "loxy_icon_mode";  // default|dark|clear|tinted|tones|auto|duo|trio|pixel (older: clear_light|clear_dark)
    public static final String ICON_LIGHT = "loxy_icon_light";              // auto|light|dark: clear and one-colour icons
    public static final String ICON_SHADE = "loxy_icon_shade";              // 0..100 (50) tones: deep .. pale
    public static final String ICON_STRENGTH = "loxy_icon_strength";        // 0..100 (100) tones: own colours .. only this one
    public static final String ICON_COLOR_BG = "loxy_icon_color_bg";        // "accent1_600" style role or "#RRGGBB"
    public static final String ICON_COLOR_GLYPH = "loxy_icon_color_glyph";
    public static final String ICON_COLOR_DETAIL = "loxy_icon_color_detail";
    // Per-app colours of the flat modes (Loxy İkon Stüdyosu): {"pkg": {"bg": role, "glyph": role}}
    public static final String ICON_APP_COLORS = "loxy_icon_app_colors";
    public static final String ICON_GLASS = "loxy_icon_glass";              // 0/1 glass coat in default mode (1)
    // what the coat, the clear icons and the line on an icon's edge are like stands in the glass file (LoxyCam)
    public static final String ICON_DEPTH = "loxy_icon_depth";              // 0..100 (40) layer separation
    public static final String ICON_TILT = "loxy_icon_tilt";                // 0..100 (0) gyro parallax

    // ---------------------------------------------------------------- motion
    public static final String MOTION_APP_OPEN = "loxy_motion_open";      // variant id
    public static final String MOTION_APP_CLOSE = "loxy_motion_close";
    public static final String MOTION_SPEED = "loxy_motion_speed";        // 50..200 %
    public static final String MOTION_BOUNCE = "loxy_motion_bounce";      // 0..100
    // Home Up style tuning (floats stored as strings)
    public static final String MOTION_MOVE_DAMPING = "loxy_motion_move_damping";     // 0.50..1.00 (1.00)
    public static final String MOTION_MOVE_STIFFNESS = "loxy_motion_move_stiffness"; // 100..1500 (300)
    public static final String MOTION_SCALE_DAMPING = "loxy_motion_scale_damping";   // 0.50..1.00 (0.95)
    public static final String MOTION_SCALE_STIFFNESS = "loxy_motion_scale_stiffness"; // 100..1500 (340)
    public static final String MOTION_WALL_SCALE = "loxy_motion_wall_scale";         // 1.00..1.40 (1.12)
    public static final String MOTION_HOME_SCALE = "loxy_motion_home_scale";         // 0.80..1.00 (0.92)
    public static final String MOTION_CORNER = "loxy_motion_corner";                 // 0..100 (100)
    public static final String MOTION_ICON_BLUR = "loxy_motion_icon_blur";           // 0/1 (0)
    public static final String MOTION_WALL_BLUR = "loxy_motion_wall_blur";           // 0/1 (0)
    public static final String MOTION_BLUR_LEVEL = "loxy_motion_blur_level";         // 0..100 (40)

    // ---------------------------------------------------------------- live capsule, every app
    public static final String ISLAND_APPS = "loxy_island_apps";      // JSON {pkg: show|compact|hide}, default show
    public static final String ISLAND_SPLIT = "loxy_island_split";    // 0/1 two activities side by side (1)

    // ---------------------------------------------------------------- Good Lock equivalents
    public static final String NOTIF_FILTERS = "loxy_notif_filters";  // JSON [{kw, action: hide|silent|highlight}]
    public static final String ACTIVITY_LOG = "loxy_activity_log";    // 0/1 notification/vibration/settings log
    public static final String EDGE_GESTURES = "loxy_edge_gestures";  // JSON {left_up: action, ...}, empty = off
    public static final String SETTINGS_LAYOUT = "loxy_settings_layout"; // JSON {hidden: [keys], order: [keys]}
    public static final String SETTINGS_BOARD = "loxy_settings_board"; // live tiles: "pil:2x1 ses:2x1 ..."; unset = first
    public static final String SAVED_THEMES = "loxy_saved_themes";    // JSON [{name, keys: {k: v}}]
    public static final String UNLOCK_EFFECT = "loxy_unlock_effect";  // none|swirl|curtain|ripple|mosaic|wave

    // ---------------------------------------------------------------- 22 Oct: animations, wake, back tap, shortcuts
    public static final String FACE_ANIM = "loxy_face_anim";          // face unlock animation variant id (>= 5 variants)
    public static final String BUTTON_ANIM = "loxy_button_anim";      // hardware button press effect variant id, "off"
    /**
     * Item 52: where a hardware key sits on the right edge, as a fraction (0..1) of the display height in the natural
     * orientation, for the key press effect; set in Loxy UI > Hareket > Tuş konumları. Key ids: power, vol_up,
     * vol_down. Empty = the device default ({@link #KEY_POS_PROP}).
     */
    public static final String BUTTON_POS_PREFIX = "loxy_button_pos_";
    /** Read-only device property with the key places, e.g. "vol_up:0.26,vol_down:0.355,power:0.475". */
    public static final String KEY_POS_PROP = "ro.loxy.key_pos";

    /**
     * The key place of item 52: the user's calibrated value, else the device default from {@link #KEY_POS_PROP}
     * (passed in, the property is read by the caller), else [fallback].
     */
    public static float keyPos(ContentResolver cr, String keyId, String deviceDefaults, float fallback) {
        float user = parseFraction(getString(cr, BUTTON_POS_PREFIX + keyId, ""));
        if (user >= 0f) return user;
        if (deviceDefaults != null) {
            for (String part : deviceDefaults.split(",")) {
                int c = part.indexOf(':');
                if (c > 0 && part.substring(0, c).trim().equals(keyId)) {
                    float d = parseFraction(part.substring(c + 1));
                    if (d >= 0f) return d;
                }
            }
        }
        return fallback;
    }

    private static float parseFraction(String s) {
        if (s == null || s.trim().isEmpty()) return -1f;
        try {
            float v = Float.parseFloat(s.trim());
            return v > 0f && v < 1f ? v : -1f;
        } catch (NumberFormatException e) {
            return -1f;
        }
    }
    public static final String LIFT_SENSITIVITY = "loxy_lift_sensitivity"; // 0..100 (50)
    public static final String BACK_TAP = "loxy_back_tap";            // JSON {"double": action, "triple": action}
    public static final String BACK_TAP_SENSITIVITY = "loxy_back_tap_sensitivity"; // 0..100 (50)
    public static final String BADGE_STYLE = "loxy_badge_style";      // number|dot|off (number, like One UI)
    // Gesture/back-tap actions may also be "shortcut:<id>" to run a Kestirmeler (Shortcuts app) shortcut.

    // ---------------------------------------------------------------- boot
    public static final String POWER_ANIM = "loxy_power_anim";            // crystal|crt|iris|notch|fade|off
    public static final String BOOTANIM_CHOICE = "loxy_bootanim";         // builtin|custom
    public static final String PBA_MS = "loxy_pba_ms";                    // 300..1500, default 500

    // ---------------------------------------------------------------- wallpaper, sound, perf, root
    public static final String WALL_EFFECT = "loxy_wall_effect";          // none|rain|snow|fog
    public static final String WALL_PARALLAX = "loxy_wall_parallax";      // 0/1
    public static final String SOUND_THEME = "loxy_sound_theme";          // kristal|klasik|minimal|retro (default kristal)
    public static final String HAPTIC_PROFILE = "loxy_haptic_profile";    // mechanical|soft|off
    public static final String HAPTIC_AUDIO = "loxy_haptic_audio";        // 0/1 audio-coupled
    public static final String QUALITY_MODE = "loxy_quality_mode";        // auto|ultra|high|balanced|performance
    public static final String QUALITY_TIER = "loxy_quality_tier";        // 0 ultra .. 3 performance

    // ---------------------------------------------------------------- Loxy Secure (item 290)
    public static final String SECURE_POWER = "loxy_secure_power";        // 0/1 power off asks for the lock
    public static final String SECURE_NETWORK = "loxy_secure_network";    // 0/1 network tiles ask for the lock
    public static final String SECURE_PIN = "loxy_secure_pin";            // 0/1 PIN digits in another order each time
    public static final String SECURE_RESTART = "loxy_secure_restart";    // hours locked before a restart, 0 = never

    // ---------------------------------------------------------------- helpers
    public static String getString(ContentResolver cr, String key, String def) {
        String v = Settings.Secure.getString(cr, key);
        return (v == null || v.isEmpty()) ? def : v;
    }

    public static int getInt(ContentResolver cr, String key, int def) {
        return Settings.Secure.getInt(cr, key, def);
    }

    public static boolean getBool(ContentResolver cr, String key, boolean def) {
        return Settings.Secure.getInt(cr, key, def ? 1 : 0) != 0;
    }

    public static android.net.Uri uri(String key) {
        return Settings.Secure.getUriFor(key);
    }
}
