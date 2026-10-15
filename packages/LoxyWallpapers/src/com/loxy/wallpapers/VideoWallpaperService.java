/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.wallpapers;

import android.media.MediaPlayer;
import android.net.Uri;
import android.service.wallpaper.WallpaperService;
import android.view.SurfaceHolder;

/** Looping, muted video wallpaper (home and/or lock screen). */
public class VideoWallpaperService extends WallpaperService {
    @Override
    public Engine onCreateEngine() {
        return new VideoEngine();
    }

    private class VideoEngine extends Engine {
        private MediaPlayer mPlayer;

        @Override
        public void onSurfaceCreated(SurfaceHolder holder) {
            super.onSurfaceCreated(holder);
            String uri = GalleryActivity.Prefs.get(VideoWallpaperService.this)
                    .getString(GalleryActivity.Prefs.VIDEO, null);
            if (uri == null) return;
            try {
                mPlayer = new MediaPlayer();
                mPlayer.setDataSource(VideoWallpaperService.this, Uri.parse(uri));
                mPlayer.setSurface(holder.getSurface());
                mPlayer.setLooping(true);
                mPlayer.setVolume(0f, 0f);
                mPlayer.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING);
                mPlayer.setOnPreparedListener(mp -> {
                    if (isVisible()) mp.start();
                });
                mPlayer.prepareAsync();
            } catch (Exception e) {
                release();
            }
        }

        @Override
        public void onVisibilityChanged(boolean visible) {
            if (mPlayer == null) return;
            try {
                if (visible) mPlayer.start(); else mPlayer.pause();
            } catch (IllegalStateException ignored) {
                // not prepared yet
            }
        }

        @Override
        public void onSurfaceDestroyed(SurfaceHolder holder) {
            release();
            super.onSurfaceDestroyed(holder);
        }

        private void release() {
            if (mPlayer != null) {
                mPlayer.release();
                mPlayer = null;
            }
        }
    }
}
