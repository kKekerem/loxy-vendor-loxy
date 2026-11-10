/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services.face;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.util.Log;

import java.util.List;

/**
 * One face unlock attempt: front camera on, every frame detected and compared with the enrolled
 * face until two frames in a row match, the frame budget is used up or {@link #stop()} is called.
 * The camera and the models run on their own thread; the result comes back on the main thread.
 */
final class FaceMatcher {
    private static final String TAG = "LoxyFaceMatcher";
    /** Frames looked at before giving up (~4 s at the rate the models keep up with). */
    private static final int MAX_FRAMES = 36;
    /** Consecutive matching frames needed. */
    private static final int NEEDED = 2;
    /** Smallest face (eye distance, px in the ~240 px wide frame) worth comparing. */
    private static final float MIN_EYES = 14f;

    interface Callback {
        void onMatch();

        /** No match (budget used, no camera, no models); the lock screen stays as it is. */
        void onGiveUp();
    }

    private static HandlerThread sThread;
    private static FaceEngine sEngine;

    private final Context mContext;
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private final Handler mWorker;
    private final FaceCamera mCamera;
    private final float[] mEmbedding = new float[FaceEngine.EMBEDDING];
    private List<float[]> mTemplates;
    private float mThreshold;
    private Callback mCallback;
    private int mFrames;
    private int mHits;
    private volatile boolean mRunning;
    /** Worker side: this attempt has its result, later frames are ignored. */
    private volatile boolean mDone;

    FaceMatcher(Context context) {
        mContext = context.getApplicationContext();
        mWorker = new Handler(thread().getLooper());
        mCamera = new FaceCamera(mContext, mWorker);
    }

    private static synchronized HandlerThread thread() {
        if (sThread == null) {
            sThread = new HandlerThread("LoxyFace");
            sThread.start();
        }
        return sThread;
    }

    /** Models are loaded once per process, on the worker thread. */
    private static FaceEngine engine() {
        if (sEngine == null && FaceEngine.available()) {
            try {
                sEngine = new FaceEngine();
            } catch (RuntimeException e) {
                Log.w(TAG, "Face models could not be loaded", e);
            }
        }
        return sEngine;
    }

    boolean isRunning() {
        return mRunning;
    }

    void start(Callback cb) {
        if (mRunning) return;
        mRunning = true;
        mCallback = cb;
        mFrames = 0;
        mHits = 0;
        mDone = false;
        mThreshold = FaceStore.threshold(mContext.getContentResolver());
        mWorker.post(() -> {
            mTemplates = FaceStore.load(mContext);
            if (mTemplates.isEmpty() || engine() == null) {
                finish(false);
                return;
            }
            mCamera.open(null, new FaceCamera.Listener() {
                @Override
                public void onFrame(Bitmap frame) {
                    handleFrame(frame);
                }

                @Override
                public void onCameraError() {
                    finish(false);
                }
            });
        });
    }

    void stop() {
        if (!mRunning) return;
        mRunning = false;
        mCallback = null;
        mCamera.close();
    }

    private void handleFrame(Bitmap frame) {
        if (!mRunning || mDone) return;
        FaceEngine engine = engine();
        if (engine == null) {
            finish(false);
            return;
        }
        mFrames++;
        FaceEngine.Face f = engine.detect(frame);
        if (f != null && f.eyeDistance() >= MIN_EYES) {
            engine.embed(frame, f, mEmbedding);
            float best = -1f;
            for (float[] t : mTemplates) best = Math.max(best, FaceEngine.similarity(mEmbedding, t));
            mHits = best >= mThreshold ? mHits + 1 : 0;
            if (mHits >= NEEDED) {
                finish(true);
                return;
            }
        } else {
            mHits = 0;
        }
        if (mFrames >= MAX_FRAMES) finish(false);
    }

    private void finish(boolean match) {
        mDone = true;
        mCamera.close();
        mMain.post(() -> {
            Callback cb = mCallback;
            if (!mRunning) return;
            mRunning = false;
            mCallback = null;
            if (cb == null) return;
            if (match) cb.onMatch();
            else cb.onGiveUp();
        });
    }
}
