/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.SystemProperties;
import android.provider.Settings;
import android.util.Log;

import com.loxy.common.LoxyDesign;
import com.loxy.common.LoxyKeys;

/**
 * The system controls' looks (item 273): Loxy UI keeps the choices in Settings.Secure, but every app process draws
 * the controls ({@code com.android.internal.loxy.Loxy{Switch,SeekBar,Mark,Alert,Menu}}) and apps may not read Loxy's
 * Secure keys, so each choice is mirrored into a {@code persist.loxy.*} property read when a control is created:
 * switch style / colour → {@code anahtar} / {@code anahtar_renk}; slider style "m3" (Android's) → {@code kaydirici=aosp},
 * "thick" and "thin" as they are;
 * check box / radio, alert and menu style "aosp" → {@code onay} / {@code uyari} / {@code menu} = aosp.
 *
 * <p>The older values of the same setting ("m3", "pill": Material's switch in Settings) become "standart": one
 * setting, one place (item 165) — the setting now picks the system switch's look.
 */
final class SwitchStyleMirror {
    private static final String TAG = "LoxySwitchStyle";
    static final String PROP_STYLE = "persist.loxy.anahtar";
    static final String PROP_COLOR = "persist.loxy.anahtar_renk";
    static final String PROP_SLIDER = "persist.loxy.kaydirici";
    static final String PROP_CHECK = "persist.loxy.onay";
    static final String PROP_ALERT = "persist.loxy.uyari";
    static final String PROP_MENU = "persist.loxy.menu";

    private final ContentResolver mResolver;
    private final Handler mWorker;

    SwitchStyleMirror(Context context, Handler worker) {
        mResolver = context.getContentResolver();
        mWorker = worker;
    }

    void start() {
        ContentObserver o = new ContentObserver(mWorker) {
            @Override
            public void onChange(boolean selfChange) {
                apply();
            }
        };
        mResolver.registerContentObserver(Settings.Secure.getUriFor(LoxyKeys.SWITCH_STYLE), false, o);
        mResolver.registerContentObserver(Settings.Secure.getUriFor(LoxyKeys.SWITCH_COLOR), false, o);
        mResolver.registerContentObserver(Settings.Secure.getUriFor(LoxyKeys.SLIDER_STYLE), false, o);
        mResolver.registerContentObserver(Settings.Secure.getUriFor(LoxyKeys.CHECK_STYLE), false, o);
        mResolver.registerContentObserver(Settings.Secure.getUriFor(LoxyKeys.ALERT_STYLE), false, o);
        mResolver.registerContentObserver(Settings.Secure.getUriFor(LoxyKeys.MENU_STYLE), false, o);
        mWorker.post(this::apply);
    }

    private void apply() {
        try {
            String style = Settings.Secure.getString(mResolver, LoxyKeys.SWITCH_STYLE);
            if ("m3".equals(style) || "pill".equals(style)) {
                style = "standart";
                Settings.Secure.putString(mResolver, LoxyKeys.SWITCH_STYLE, style);
            }
            String prop = style == null || "standart".equals(style) ? "" : style;
            if (!prop.isEmpty() && !"etiketli".equals(prop) && !"cerceveli".equals(prop) && !"aosp".equals(prop)) {
                prop = "";
            }
            String color = "vurgu".equals(Settings.Secure.getString(mResolver, LoxyKeys.SWITCH_COLOR)) ? "vurgu" : "";
            if (!prop.equals(SystemProperties.get(PROP_STYLE, ""))) SystemProperties.set(PROP_STYLE, prop);
            if (!color.equals(SystemProperties.get(PROP_COLOR, ""))) SystemProperties.set(PROP_COLOR, color);
            String slider = Settings.Secure.getString(mResolver, LoxyKeys.SLIDER_STYLE);
            set(PROP_SLIDER, LoxyDesign.SLIDER_STYLE_M3.equals(slider) ? "aosp"
                    : LoxyDesign.SLIDER_STYLE_THICK.equals(slider) || LoxyDesign.SLIDER_STYLE_THIN.equals(slider) ? slider
                    : "");
            set(PROP_CHECK, "aosp".equals(Settings.Secure.getString(mResolver, LoxyKeys.CHECK_STYLE)));
            set(PROP_ALERT, "aosp".equals(Settings.Secure.getString(mResolver, LoxyKeys.ALERT_STYLE)));
            set(PROP_MENU, "aosp".equals(Settings.Secure.getString(mResolver, LoxyKeys.MENU_STYLE)));
        } catch (RuntimeException e) {
            Log.w(TAG, "control styles not mirrored", e);
        }
    }

    /** "" = Loxy's control (the default), "aosp" = Android's own. */
    private static void set(String prop, boolean aosp) {
        set(prop, aosp ? "aosp" : "");
    }

    private static void set(String prop, String v) {
        if (!v.equals(SystemProperties.get(prop, ""))) SystemProperties.set(prop, v);
    }
}
