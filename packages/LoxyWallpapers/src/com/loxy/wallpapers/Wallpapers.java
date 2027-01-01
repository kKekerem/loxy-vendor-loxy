/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.wallpapers;

import android.app.Activity;
import android.app.WallpaperManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;

import java.io.File;

/** What the moving wallpapers share: the Loxy pictures, what was picked for them and Android's live preview. */
final class Wallpapers {
    static final String DIR = "/product/media/wallpaper/loxy/";
    /** Pictures with a dark and a light version. */
    static final String[] PAIRS = {
        "pair01_loxy_genesis", "pair02_fluid_void", "pair03_prismatic_caustics",
        "pair04_geometric_obsidian", "pair05_spectral_aurora", "pair06_matrix"
    };
    static final String[] PAIR_NAMES = {"Genesis", "Sıvı boşluk", "Prizma ışığı", "Obsidyen", "Kutup ışığı", "Matris"};
    static final String[] SINGLES = {
        "extra_spatial_ribbon_dark", "extra_fluid_crystal_dark", "extra_prism_crystal_light"
    };
    static final String[] SINGLE_NAMES = {"Kurdele", "Sıvı kristal", "Prizma"};
    static final String VIDEO = "video_uri";
    static final String SHADER = "shader";

    private Wallpapers() {}

    static SharedPreferences prefs(Context c) {
        return c.createDeviceProtectedStorageContext().getSharedPreferences("loxy_wallpapers", Context.MODE_PRIVATE);
    }

    static File file(String name) {
        File f = new File(DIR + name + ".jpg");
        return f.canRead() ? f : new File(DIR + "loxy_wall_" + name + ".jpg");
    }

    /** Opens the live preview of {@code service}; its button there sets it. */
    static void preview(Activity a, Class<?> service) {
        Intent i = new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(
                WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, new ComponentName(a, service));
        try {
            a.startActivity(i);
        } catch (ActivityNotFoundException e) {
            a.startActivity(new Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER));
        }
    }

    static Intent document(String type) {
        return new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(type);
    }

    /** The picked document, kept readable after a restart; null when nothing was picked. */
    static Uri picked(Activity a, int result, Intent data) {
        if (result != Activity.RESULT_OK || data == null || data.getData() == null) return null;
        try {
            a.getContentResolver().takePersistableUriPermission(data.getData(), Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException e) {
            // a provider that gives no lasting access: readable until the phone restarts
        }
        return data.getData();
    }
}
