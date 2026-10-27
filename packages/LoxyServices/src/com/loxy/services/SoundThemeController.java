/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.database.ContentObserver;
import android.database.Cursor;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Handler;
import android.os.UserHandle;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.Log;

import com.loxy.common.LoxyKeys;

import java.io.File;

/**
 * Loxy sound themes (kristal | klasik | minimal | retro, default kristal).
 *
 * <p>The files ship in /product/media/audio (vendor/loxy prebuilt_media):
 * ringtones/, notifications/ and alarms/ hold Loxy-&lt;Theme&gt;.wav, and
 * ui/loxy/&lt;theme&gt;/ holds lock, unlock, charging and low_battery sounds.
 * First boot gets Kristal from ro.config.* (common.mk); this controller
 * switches everything when the user picks another theme in Settings.
 *
 * <p>Ringtone, notification and alarm are only rewritten when the theme
 * changes, so a tone the user picked by hand survives reboots.
 */
final class SoundThemeController {
    private static final String MEDIA = "/product/media/audio/";
    /** Theme whose ringtone / notification / alarm were last written. */
    private static final String KEY_APPLIED = "loxy_sound_theme_applied";
    private static final long RETRY_MS = 30_000;
    private static final int MAX_RETRIES = 20;

    // Settings.Global keys read by keyguard and the power UI (file paths).
    private static final String[][] UI_SOUNDS = {
        {"lock_sound", "lock.wav"},
        {"unlock_sound", "unlock.wav"},
        {"trusted_sound", "unlock.wav"},
        {"charging_started_sound", "charging.wav"},
        {"wireless_charging_started_sound", "charging.wav"},
        {"low_battery_sound", "low_battery.wav"},
    };

    private final Context mContext;
    private final Handler mHandler;
    private int mRetries;
    private final Runnable mRetry = this::apply;

    SoundThemeController(Context context, Handler handler) {
        mContext = context;
        mHandler = handler;
    }

    void start() {
        ContentObserver o = new ContentObserver(mHandler) {
            @Override
            public void onChange(boolean selfChange) {
                mRetries = 0;
                mHandler.removeCallbacks(mRetry);
                apply();
            }
        };
        mContext.getContentResolver().registerContentObserver(
                LoxyKeys.uri(LoxyKeys.SOUND_THEME), false, o, UserHandle.USER_ALL);
        apply();
    }

    private static String theme(String value) {
        switch (value == null ? "" : value) {
            case "klasik":
            case "minimal":
            case "retro":
            case "kristal":
                return value;
            default:
                return "none";
        }
    }

    private static String label(String theme) {
        return Character.toUpperCase(theme.charAt(0)) + theme.substring(1);
    }

    void apply() {
        final ContentResolver cr = mContext.getContentResolver();
        final String theme = theme(LoxyKeys.getString(cr, LoxyKeys.SOUND_THEME, "none"));
        if ("none".equals(theme)) {
            return;
        }

        // UI sounds are plain file paths: always point them at the current theme.
        String ui = MEDIA + "ui/loxy/" + theme + "/";
        for (String[] s : UI_SOUNDS) {
            File f = new File(ui + s[1]);
            if (f.canRead() && !f.getPath().equals(Settings.Global.getString(cr, s[0]))) {
                Settings.Global.putString(cr, s[0], f.getPath());
            }
        }

        if (theme.equals(Settings.Secure.getString(cr, KEY_APPLIED))) return;
        String file = "Loxy-" + label(theme) + ".wav";
        boolean ok = setDefault(RingtoneManager.TYPE_RINGTONE, MEDIA + "ringtones/" + file)
                & setDefault(RingtoneManager.TYPE_NOTIFICATION, MEDIA + "notifications/" + file)
                & setDefault(RingtoneManager.TYPE_ALARM, MEDIA + "alarms/" + file);
        if (ok) {
            Settings.Secure.putString(cr, KEY_APPLIED, theme);
            Log.i(LoxyApp.TAG, "Sound theme " + theme + " applied");
        } else if (mRetries++ < MAX_RETRIES) {
            // MediaProvider indexes the internal volume after boot; try again shortly.
            mHandler.postDelayed(mRetry, RETRY_MS);
        } else {
            Log.w(LoxyApp.TAG, "Sound theme " + theme + ": media not indexed, giving up");
        }
    }

    /** Points a default tone at the MediaStore row of {@code path}; false if not indexed. */
    private boolean setDefault(int type, String path) {
        Uri uri = mediaUri(path);
        if (uri == null) return false;
        try {
            RingtoneManager.setActualDefaultRingtoneUri(mContext, type, uri);
            return true;
        } catch (RuntimeException e) {
            Log.w(LoxyApp.TAG, "Unable to set default tone " + path, e);
            return false;
        }
    }

    private Uri mediaUri(String path) {
        if (!new File(path).canRead()) return null;
        Uri base = MediaStore.Audio.Media.INTERNAL_CONTENT_URI;
        try (Cursor c = mContext.getContentResolver().query(base,
                new String[] {MediaStore.Audio.Media._ID},
                MediaStore.Audio.Media.DATA + "=?", new String[] {path}, null)) {
            if (c != null && c.moveToFirst()) return ContentUris.withAppendedId(base, c.getLong(0));
        } catch (RuntimeException e) {
            Log.w(LoxyApp.TAG, "MediaStore query failed for " + path, e);
        }
        return null;
    }
}
