/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.content.ContentResolver;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.FrameMetrics;
import android.view.Window;

/**
 * Feeds the adaptive quality governor. Attach to a system window (SystemUI
 * shade, Launcher); every 30 s the jank percentage of that window is written
 * to Settings.Secure "loxy_jank_<tag>" (requires WRITE_SECURE_SETTINGS, which
 * SystemUI and the platform-signed launcher hold). LoxyServices aggregates.
 */
public final class JankReporter implements Window.OnFrameMetricsAvailableListener {
    public static final String KEY_PREFIX = "loxy_jank_";
    private static final long WINDOW_MS = 30_000L;
    private static final int MIN_FRAMES = 120;

    private final ContentResolver mResolver;
    private final String mKey;
    private long mFrames;
    private long mJanky;
    private long mWindowStart = SystemClock.uptimeMillis();
    private long mBudgetNs = 16_666_667L;

    private JankReporter(ContentResolver cr, String tag) {
        mResolver = cr;
        mKey = KEY_PREFIX + tag;
    }

    /** Attach to {@code window}. Safe to call from any thread with a looper. */
    public static JankReporter attach(Window window, String tag) {
        JankReporter r = new JankReporter(window.getContext().getContentResolver(), tag);
        Looper l = Looper.myLooper() != null ? Looper.myLooper() : Looper.getMainLooper();
        window.addOnFrameMetricsAvailableListener(r, new Handler(l));
        return r;
    }

    @Override
    public void onFrameMetricsAvailable(Window window, FrameMetrics m, int dropCount) {
        long deadline = m.getMetric(FrameMetrics.DEADLINE);
        if (deadline > 0) mBudgetNs = deadline;
        long total = m.getMetric(FrameMetrics.TOTAL_DURATION);
        mFrames += 1 + dropCount;
        if (total > mBudgetNs * 3 / 2 || dropCount > 0) mJanky += 1 + dropCount;
        long now = SystemClock.uptimeMillis();
        if (now - mWindowStart >= WINDOW_MS) {
            if (mFrames >= MIN_FRAMES) {
                int pct = (int) (mJanky * 100 / mFrames);
                try {
                    Settings.Secure.putInt(mResolver, mKey, pct);
                } catch (SecurityException ignored) {
                    // caller lacks WRITE_SECURE_SETTINGS: reporting disabled
                }
            }
            mFrames = 0;
            mJanky = 0;
            mWindowStart = now;
        }
    }
}
