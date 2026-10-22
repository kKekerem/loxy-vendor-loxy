/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.content.Context;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;
import android.util.Log;

import com.loxy.shortcuts.contract.ShortcutsContract;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Runs Kestirmeler shortcuts: named sequences of steps (see {@link ShortcutsContract}). The
 * steps are read from the Kestirmeler data provider by id at run time, so an edited shortcut
 * always runs as last saved. Steps run one after another on the "loxy-shortcuts" thread; a wait
 * step re-posts the rest of the run instead of blocking the thread, so several shortcuts can
 * run side by side (at most {@link #MAX_PARALLEL}).
 *
 * <p>Callers: gestures ("shortcut:&lt;id&gt;" through {@link LoxyActions}), the automation
 * engine, and Kestirmeler itself (ShortcutReceiver: app, launcher shortcut, Quick Settings tile).
 */
final class ShortcutRunner {
    private static final String TAG = "LoxyShortcutRunner";
    private static final int MAX_PARALLEL = 4;

    private static ShortcutRunner sInstance;

    private final Context mContext;
    private final Handler mHandler;
    private final ShortcutSteps mSteps;
    /** Runs in progress; touched on the runner thread only. */
    private int mRunning;

    static synchronized ShortcutRunner get(Context context) {
        if (sInstance == null) sInstance = new ShortcutRunner(context.getApplicationContext());
        return sInstance;
    }

    private ShortcutRunner(Context context) {
        mContext = context;
        HandlerThread t = new HandlerThread("loxy-shortcuts", Process.THREAD_PRIORITY_FOREGROUND);
        t.start();
        mHandler = new Handler(t.getLooper());
        mSteps = new ShortcutSteps(context);
    }

    Handler handler() {
        return mHandler;
    }

    /** Runs the saved shortcut {@code id}; unknown ids are logged and ignored. */
    void run(String id, String source) {
        if (id == null || id.isEmpty()) return;
        mHandler.post(() -> {
            JSONObject s = ShortcutSource.shortcut(mContext, id);
            if (s == null) {
                Log.w(TAG, "Shortcut " + id + " from " + source + " not found");
                return;
            }
            start(s.optString(ShortcutsContract.K_NAME, id),
                    s.optJSONArray(ShortcutsContract.K_STEPS), source);
        });
    }

    /** Runs unsaved steps (the editor's "Dene" button). */
    void runSteps(String name, JSONArray steps, String source) {
        mHandler.post(() -> start(name, steps, source));
    }

    private void start(String name, JSONArray steps, String source) {
        if (steps == null || steps.length() == 0) return;
        if (mRunning >= MAX_PARALLEL) {
            Log.w(TAG, "Too many shortcuts running, skipped " + name);
            return;
        }
        mRunning++;
        Log.i(TAG, "Run '" + name + "' (" + steps.length() + " steps) from " + source);
        new Run(name, steps).next();
    }

    /** One run in progress: the index of the next step. */
    private final class Run implements Runnable {
        private final String mName;
        private final JSONArray mList;
        private int mIndex;

        Run(String name, JSONArray steps) {
            mName = name;
            mList = steps;
        }

        @Override
        public void run() {
            next();
        }

        void next() {
            int count = Math.min(mList.length(), ShortcutsContract.MAX_STEPS);
            while (mIndex < count) {
                JSONObject step = mList.optJSONObject(mIndex++);
                if (step == null) continue;
                long delay;
                try {
                    delay = mSteps.execute(step);
                } catch (RuntimeException e) {
                    // One failing step (no flash, no SIM, ...) never stops the rest.
                    Log.w(TAG, "Step " + step.optString(ShortcutsContract.K_TYPE)
                            + " of '" + mName + "' failed", e);
                    delay = 0;
                }
                if (delay > 0 && mIndex < count) {
                    mHandler.postDelayed(this, delay);
                    return;
                }
            }
            mRunning--;
            Log.i(TAG, "Done '" + mName + "'");
        }
    }
}
