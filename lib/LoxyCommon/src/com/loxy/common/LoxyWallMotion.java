/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;

/**
 * Where the wallpaper's picture is on the screen right now (bulgu 331). The lock screen clock draws the subject of the
 * picture once more in front of its numerals, so it has to know this to the pixel. Four things move the picture:
 * where the window manager puts the wallpaper's window ({@link #place}), how far the shade pushes it back
 * ({@link #shade}), the movement between AOD, lock screen and home ({@link #push}, item 281) and the tilt of the phone,
 * which is drawn inside the surface ({@link #tilt}).
 *
 * <p>The wallpaper is drawn in a process of its own: there {@link #relay} carries the tilt and the size over to the
 * process the clock runs in (item 356.11). Listeners run on the main thread, only when
 * something really changed.
 */
public final class LoxyWallMotion {

    private LoxyWallMotion() { }

    private static final Object LOCK = new Object();
    /** The whole surface on the screen while nothing moves it, null = not known. */
    private static RectF sPlace;
    private static float sCentreX;
    private static float sCentreY;
    private static float sShade = 1f;
    private static float sPush = 1f;
    private static float sPushRest = 1f;
    private static float sPushX = 0.5f;
    private static float sPushY = 0.5f;
    private static float sTiltX;
    private static float sTiltY;
    private static float sTiltZoom = 1f;
    private static int sWidth;
    private static int sHeight;
    private static Runnable sOnSurface;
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

    /** Carries what the wallpaper says to the process the clock runs in; the wallpaper has a process of its own. */
    public interface Relay {
        void tilt(float x, float y, float zoom);

        void surface(int width, int height);
    }

    private static Relay sRelay;

    /** In the wallpaper's process: {@code r} hears everything from now on, first how things stand. Null = nobody. */
    public static void relay(Relay r) {
        synchronized (LOCK) {
            sRelay = r;
            if (r == null) return;
            r.surface(sWidth, sHeight);
            r.tilt(sTiltX, sTiltY, sTiltZoom);
        }
    }

    /** The picture is drawn {@code zoom} times as large as the surface and slid by these parts of its size. Any thread. */
    public static void tilt(float x, float y, float zoom) {
        synchronized (LOCK) {
            if (x == sTiltX && y == sTiltY && zoom == sTiltZoom) return;
            sTiltX = x;
            sTiltY = y;
            sTiltZoom = zoom;
            changed();
            if (sRelay != null) sRelay.tilt(x, y, zoom);
        }
    }

    /** The size of the lock screen wallpaper's surface in its own pixels. Any thread. */
    public static void surface(int width, int height) {
        synchronized (LOCK) {
            if (width == sWidth && height == sHeight) return;
            sWidth = width;
            sHeight = height;
            if (sOnSurface != null) main().post(sOnSurface);
            if (sRelay != null) sRelay.surface(width, height);
        }
    }

    /** Runs on the main thread when the surface got another size. */
    public static void onSurface(Runnable r) {
        synchronized (LOCK) {
            sOnSurface = r;
        }
    }

    /** 0 = no still picture is on the lock screen (a live wallpaper is as large as the screen). */
    public static int surfaceWidth() {
        synchronized (LOCK) {
            return sWidth;
        }
    }

    public static int surfaceHeight() {
        synchronized (LOCK) {
            return sHeight;
        }
    }

    /** The surface lies on {@code place} while the shade is closed, on a screen with this centre. */
    public static void place(RectF place, float centreX, float centreY) {
        synchronized (LOCK) {
            if (place.equals(sPlace) && centreX == sCentreX && centreY == sCentreY) return;
            sPlace = new RectF(place);
            sCentreX = centreX;
            sCentreY = centreY;
            changed();
        }
    }

    /** The window manager shows the wallpaper this much of its usual size (the shade is pulled down). */
    public static void shade(float scale) {
        synchronized (LOCK) {
            if (scale == sShade) return;
            sShade = scale;
            changed();
        }
    }

    /**
     * The surface is {@code scale} times as large about a point of it (parts of its size); {@code rest}: the scale it
     * has on the lock screen once it is still.
     */
    public static void push(float scale, float rest, float x, float y) {
        synchronized (LOCK) {
            if (scale == sPush && rest == sPushRest && x == sPushX && y == sPushY) return;
            sPush = scale;
            sPushRest = rest;
            sPushX = x;
            sPushY = y;
            changed();
        }
    }

    /**
     * The rectangle of the whole picture on the screen; false when it is not known. {@code still}: where it is once the
     * lock screen is at rest and the phone is held straight.
     */
    public static boolean picture(RectF out, boolean still) {
        synchronized (LOCK) {
            if (sPlace == null) return false;
            out.set(sPlace);
            if (!still) scale(out, sShade, sCentreX, sCentreY);
            scale(out, still ? sPushRest : sPush, out.left + out.width() * sPushX, out.top + out.height() * sPushY);
            final float dx = still ? 0f : sTiltX * out.width();
            final float dy = still ? 0f : sTiltY * out.height();
            scale(out, sTiltZoom, out.centerX(), out.centerY());
            out.offset(dx, dy);
            return true;
        }
    }

    private static void scale(RectF r, float s, float x, float y) {
        if (s == 1f) return;
        r.set(x + (r.left - x) * s, y + (r.top - y) * s, x + (r.right - x) * s, y + (r.bottom - y) * s);
    }

    private static Handler main() {
        if (sMain == null) sMain = new Handler(Looper.getMainLooper());
        return sMain;
    }

    private static void changed() {
        if (sListeners.isEmpty() || sPosted) return;
        sPosted = true;
        main().post(NOTIFY);
    }

    /** {@code r} runs on the main thread after the picture moved. */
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

    /** Somebody needs to know where the picture is. */
    public static boolean watched() {
        synchronized (LOCK) {
            return !sListeners.isEmpty();
        }
    }
}
