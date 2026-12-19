/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.content.ContentResolver;
import android.content.Context;
import android.provider.Settings;

/**
 * Design variants of the Loxy components (item 162.3): every component is drawn in four designs, A, B, C and D, shown
 * side by side in the gallery so the user can pick one. The pick is stored per component in
 * {@code Settings.Secure "loxy_ui_variant_<component>"} (0..3) and every instance of that component in the system
 * follows it; a view can still force one with its own {@code setVariant}.
 *
 * <p>The names below are what the gallery and the settings page show; they describe the look, not a brand.
 */
public final class LoxyVariant {

    private LoxyVariant() { }

    public static final int A = 0;
    public static final int B = 1;
    public static final int C = 2;
    public static final int D = 3;
    public static final int COUNT = 4;
    public static final String[] LETTERS = {"A", "B", "C", "D"};

    // ------------------------------------------------------------------ component ids
    public static final String BUTTON = "button";
    public static final String SWITCH = "switch";
    public static final String SLIDER = "slider";
    public static final String SEGMENTED = "segmented";
    public static final String CHECK = "check";
    public static final String LIST = "list";
    public static final String MENU = "menu";
    public static final String SHEET = "sheet";
    public static final String ALERT = "alert";
    public static final String TAB_BAR = "tab_bar";
    public static final String NAV_BAR = "nav_bar";
    public static final String CONTROL = "control";
    public static final String ICON_TINT = "icon_tint";
    public static final String NOTIFICATION = "notification";
    public static final String PICKER = "picker";
    public static final String PROGRESS = "progress";
    public static final String SEARCH = "search";
    public static final String PAGE_DOTS = "page_dots";
    public static final String STEPPER = "stepper";
    public static final String BANNER = "banner";

    /** Every component that has variants, in the order the gallery shows them. */
    public static final String[] COMPONENTS = {
            BUTTON, SWITCH, SLIDER, SEGMENTED, CHECK, LIST, MENU, SHEET, ALERT, TAB_BAR, NAV_BAR, CONTROL,
            ICON_TINT, NOTIFICATION, PICKER, PROGRESS, SEARCH, PAGE_DOTS, STEPPER, BANNER};

    /** Settings key holding the chosen variant of [component]. */
    public static String key(String component) {
        return "loxy_ui_variant_" + component;
    }

    /** The system-wide variant of [component] (A when nothing was chosen or the value cannot be read). */
    public static int of(Context context, String component) {
        try {
            ContentResolver cr = context.getContentResolver();
            int v = Settings.Secure.getInt(cr, key(component), A);
            return v < A || v > D ? A : v;
        } catch (RuntimeException e) {
            return A;
        }
    }

    /** Stores the chosen variant (needs WRITE_SECURE_SETTINGS; Settings / LoxyServices use it). */
    public static boolean set(Context context, String component, int variant) {
        try {
            return Settings.Secure.putInt(context.getContentResolver(), key(component),
                    Math.max(A, Math.min(D, variant)));
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Turkish display name of a component. */
    public static String componentName(String component) {
        switch (component) {
            case BUTTON: return "Düğme";
            case SWITCH: return "Anahtar";
            case SLIDER: return "Kaydırıcı";
            case SEGMENTED: return "Segment";
            case CHECK: return "Onay ve radyo";
            case LIST: return "Liste";
            case MENU: return "Menü";
            case SHEET: return "Sayfa";
            case ALERT: return "Uyarı";
            case TAB_BAR: return "Sekme çubuğu";
            case NAV_BAR: return "Gezinme çubuğu";
            case CONTROL: return "Denetim kontrolü";
            case ICON_TINT: return "Tonlu simge";
            case NOTIFICATION: return "Bildirim";
            case PICKER: return "Seçici";
            case PROGRESS: return "İlerleme";
            case SEARCH: return "Arama";
            case PAGE_DOTS: return "Sayfa noktaları";
            case STEPPER: return "Adımlayıcı";
            case BANNER: return "Bildirim kapsülü";
            default: return component;
        }
    }

    /** Short Turkish description of variant [v] of [component]. */
    public static String variantName(String component, int v) {
        String[] n;
        switch (component) {
            case BUTTON:
                n = new String[] {"Sıvı cam", "Düz renk", "Kabartma cam", "Çizgi"};
                break;
            case SWITCH:
                n = new String[] {"Klasik kapsül", "Cam ray, sıvı dolgu", "Simgeli topuz", "İnce ray, büyük topuz"};
                break;
            case SLIDER:
                n = new String[] {"İnce ray, oval topuz", "Kalın dolgu (topuzsuz)", "İşaretli, değer balonu",
                        "Cam tüp, sıvı"};
                break;
            case SEGMENTED:
                n = new String[] {"Beyaz hap", "Cam mercek hap", "Alt çizgi", "Ayrık kapsüller"};
                break;
            case CHECK:
                n = new String[] {"Dolu (iOS 26)", "Halka + onay", "Cam kare", "Yalın işaret"};
                break;
            case LIST:
                n = new String[] {"İç içe gruplu", "Cam gruplu", "Düz, çizgili", "Ayrık kartlar"};
                break;
            case MENU:
                n = new String[] {"Cam, simge önde", "Sıkı", "Üst simge satırlı", "Koyu dolu"};
                break;
            case ALERT:
                n = new String[] {"Kapsül düğmeler (iOS 26)", "Klasik çizgili", "Simgeli cam kart", "Alttan sayfa"};
                break;
            case TAB_BAR:
                n = new String[] {"Yüzen cam kapsül", "Tam genişlik", "Yalnız simge", "Ayrık arama"};
                break;
            case CONTROL:
                n = new String[] {"Cam → beyaz", "Renkli dolgu", "Süperelips", "Halka"};
                break;
            case ICON_TINT:
                n = new String[] {"Koyu plaka, tonlu glif", "Açık tonlu plaka", "Cam plaka", "Ton gradyanı"};
                break;
            default:
                n = new String[] {"A", "B", "C", "D"};
                break;
        }
        return v >= 0 && v < n.length ? n[v] : LETTERS[Math.max(0, Math.min(3, v))];
    }
}
