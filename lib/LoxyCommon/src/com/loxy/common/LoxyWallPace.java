/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;

/**
 * Item 356.10: how fast the weather over the wallpaper may run. Every frame of it makes the whole screen be put together
 * again, and with it each glass that lies on the wallpaper; while a window, the panel or a page of the home screen moves,
 * that time belongs to them.
 *
 * <p>Lives in the wallpaper's process. The home screen says it with the wallpaper command {@link #COMMAND} (x = the
 * pace), SystemUI over its own line. The slowest wish wins.
 */
public final class LoxyWallPace {
    public static final String COMMAND = "com.loxy.wallpaper.PACE";

    public static final int FULL = 0;
    /** Every other frame. */
    public static final int HALF = 1;
    /** The picture keeps its last frame. */
    public static final int STILL = 2;

    public static final int HOME = 0;
    public static final int PANEL = 1;

    /** A home screen that went away in the middle of something must not leave the rain standing. */
    private static final long HOME_FORGETS_MS = 3000;

    private static final int[] WISH = new int[2];
    private static final ArrayList<Runnable> WATCHING = new ArrayList<>();
    private static volatile int sPace;
    private static Handler sMain;
    private static final Runnable FORGET = () -> set(HOME, FULL);

    private LoxyWallPace() { }

    public static int now() {
        return sPace;
    }

    /** Any thread. */
    public static void set(int who, int pace) {
        final ArrayList<Runnable> tell;
        synchronized (WATCHING) {
            if (who == HOME) {
                if (sMain == null) sMain = new Handler(Looper.getMainLooper());
                sMain.removeCallbacks(FORGET);
                if (pace != FULL) sMain.postDelayed(FORGET, HOME_FORGETS_MS);
            }
            WISH[who] = pace;
            final int next = Math.max(WISH[HOME], WISH[PANEL]);
            if (next == sPace) return;
            sPace = next;
            tell = new ArrayList<>(WATCHING);
        }
        for (Runnable r : tell) r.run();
    }

    /** {@code r} runs, on the thread that changed it, whenever the pace is another. */
    public static void watch(Runnable r, boolean on) {
        synchronized (WATCHING) {
            WATCHING.remove(r);
            if (on) WATCHING.add(r);
        }
    }
}
