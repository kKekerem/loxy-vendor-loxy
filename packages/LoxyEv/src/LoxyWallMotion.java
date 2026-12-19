/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.graphics.Matrix;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;

/**
 * Where the still lock screen wallpaper is drawn right now (item 117, user 13 Nov: the glass clock
 * must be real glass, its inside moves with what is behind it). SystemUI's ImageWallpaper slides
 * and zooms the picture with the phone's tilt; the glass clock runs in the same process and
 * samples the wallpaper through the very same transform, so the refraction follows the picture.
 *
 * <p>The transform is applied after the picture has been mapped onto the screen: zoom about a
 * pivot, then a shift (exactly the canvas order of ImageWallpaper's tilt frame). Listeners run on
 * the main thread, only when the transform really changed.
 */
public final class LoxyWallMotion {

    private LoxyWallMotion() { }

    private static final Object LOCK = new Object();
    private static float sDx;
    private static float sDy;
    private static float sZoom = 1f;
    private static float sPivotX;
    private static float sPivotY;
    /** Tilt of the slide, -1..1 on each axis (0 = picture centred). */
    private static float sTiltX;
    private static float sTiltY;
    private static final ArrayList<Runnable> sListeners = new ArrayList<>();
    private static Handler sMain;
    private static boolean sPosted;

    private static final Runnable NOTIFY = () -> {
        ArrayList<Runnable> copy;
        synchronized (LOCK) {
            sPosted = false;
            copy = new ArrayList<>(sListeners);
        }
        for (Runnable r : copy) r.run();
    };

    /**
     * The wallpaper is drawn shifted by ({@code dx}, {@code dy}) px after a zoom of {@code zoom}
     * about ({@code pivotX}, {@code pivotY}); {@code tiltX} / {@code tiltY} are the slide's
     * position in -1..1. Any thread.
     */
    public static void publish(float dx, float dy, float zoom, float pivotX, float pivotY,
            float tiltX, float tiltY) {
        synchronized (LOCK) {
            if (dx == sDx && dy == sDy && zoom == sZoom && pivotX == sPivotX
                    && pivotY == sPivotY && tiltX == sTiltX && tiltY == sTiltY) {
                return;
            }
            sDx = dx;
            sDy = dy;
            sZoom = zoom;
            sPivotX = pivotX;
            sPivotY = pivotY;
            sTiltX = tiltX;
            sTiltY = tiltY;
            if (sListeners.isEmpty() || sPosted) return;
            sPosted = true;
            if (sMain == null) sMain = new Handler(Looper.getMainLooper());
        }
        sMain.post(NOTIFY);
    }

    /** The picture back at rest (no tilt, no zoom). */
    public static void reset() {
        publish(0f, 0f, 1f, 0f, 0f, 0f, 0f);
    }

    /** Adds the current slide to a picture -> screen matrix. */
    public static void apply(Matrix pictureToScreen) {
        synchronized (LOCK) {
            if (sZoom != 1f) pictureToScreen.postScale(sZoom, sZoom, sPivotX, sPivotY);
            if (sDx != 0f || sDy != 0f) pictureToScreen.postTranslate(sDx, sDy);
        }
    }

    public static float tiltX() {
        synchronized (LOCK) {
            return sTiltX;
        }
    }

    public static float tiltY() {
        synchronized (LOCK) {
            return sTiltY;
        }
    }

    /** {@code r} runs on the main thread after the transform changed. */
    public static void addListener(Runnable r) {
        synchronized (LOCK) {
            if (!sListeners.contains(r)) sListeners.add(r);
        }
    }

    public static void removeListener(Runnable r) {
        synchronized (LOCK) {
            sListeners.remove(r);
        }
    }
}
