/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.content.Context;
import android.os.FileObserver;
import android.os.Handler;
import android.util.Log;

import com.loxy.common.LoxyCam;
import com.loxy.common.LoxyCamOld;

import java.io.File;

/**
 * The glass file (item 421, {@link LoxyCam}): brings older settings into it, writes it anew after an update of the system, and
 * tells every process when a hand has changed it. What Settings writes it tells itself.
 */
final class GlassFileKeeper {
    private static final int CHANGES = FileObserver.CLOSE_WRITE | FileObserver.MOVED_TO | FileObserver.DELETE;
    /** An editor writes in several steps: the file is read once they are done. */
    private static final long SETTLED_MS = 150;

    private final Context mContext;
    private final Handler mWorker;
    private final Runnable mTell = this::tell;
    /** Kept: an observer nobody holds stops. */
    private FileObserver mObserver;

    GlassFileKeeper(Context context, Handler worker) {
        mContext = context;
        mWorker = worker;
    }

    void start() {
        LoxyCamOld.adopt(mContext.getContentResolver());
        if (!LoxyCam.renew(mContext.getContentResolver())) Log.w(LoxyApp.TAG, "The glass file could not be written anew");
        // changed while this process was not there
        tell();
        final File folder = LoxyCam.folder();
        if (!folder.isDirectory()) {
            Log.w(LoxyApp.TAG, "No place for the glass file: " + folder);
            return;
        }
        mObserver = new FileObserver(folder, CHANGES) {
            @Override
            public void onEvent(int event, String path) {
                mWorker.removeCallbacks(mTell);
                mWorker.postDelayed(mTell, SETTLED_MS);
            }
        };
        mObserver.startWatching();
    }

    private void tell() {
        LoxyCam.tell(mContext.getContentResolver());
    }
}
