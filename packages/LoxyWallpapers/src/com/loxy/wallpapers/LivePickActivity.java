/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.wallpapers;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

/**
 * Item 369: no page of its own. Settings > Duvar kağıtları names a moving wallpaper ("tur"), this opens its live preview;
 * for a video it asks for the video first (the service here must be the one that may read it).
 */
public class LivePickActivity extends Activity {
    private static final int VIDEO = 1;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (saved != null) return;
        String kind = getIntent().getStringExtra("tur");
        if ("video".equals(kind)) {
            startActivityForResult(Wallpapers.document("video/*"), VIDEO);
            return;
        }
        if ("aurora".equals(kind)) {
            Wallpapers.preview(this, AuroraWallpaperService.class);
        } else {
            Wallpapers.prefs(this).edit().remove(Wallpapers.SHADER).apply();
            Wallpapers.preview(this, ShaderWallpaperService.class);
        }
        finish();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        Uri uri = Wallpapers.picked(this, result, data);
        if (request == VIDEO && uri != null) {
            Wallpapers.prefs(this).edit().putString(Wallpapers.VIDEO, uri.toString()).apply();
            Wallpapers.preview(this, VideoWallpaperService.class);
        }
        finish();
    }
}
