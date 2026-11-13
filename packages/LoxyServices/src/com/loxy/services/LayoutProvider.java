/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.util.AtomicFile;
import android.util.Log;

import com.loxy.common.LoxyCanvasLayout;
import com.loxy.common.LoxyCanvasStore;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Keeper of the lock screen / AOD layout document (LOXY_KILIT_AOD_DUZENLEYICI.md §9.1).
 * Device protected storage (the app default), so the lock screen reads it before the first
 * unlock. Writes are validated, atomic and leave the previous document as a backup; a broken
 * file falls back to the backup, then to a migration of the old settings (§10).
 * Access: com.loxy.permission.LAYOUT (signature), checked in {@link #call}.
 */
public class LayoutProvider extends ContentProvider {
    private static final String TAG = "LoxyLayout";
    private static final String FILE = "canvas_layout.json";
    // Not "canvas_layout.json.bak": that is AtomicFile's own legacy backup of FILE, which it
    // treats as the sign of an interrupted write and renames back over FILE on the next read.
    // Every edit then came back as the previous document (editor changes lost, lock screen
    // unchanged; 12 Nov).
    private static final String BACKUP = "canvas_layout.prev.json";

    private final Object mLock = new Object();

    @Override
    public boolean onCreate() {
        // The old provider kept its backup as FILE + ".bak", which AtomicFile treats as an
        // interrupted write and renames over FILE on the next read. Drop a leftover so the
        // newest document survives the update.
        File legacy = new File(getContext().getFilesDir(), FILE + ".bak");
        if (legacy.exists() && !legacy.delete()) {
            Log.w(TAG, "Cannot remove the legacy " + legacy);
        }
        // The keys SystemUI reads follow the document (item 105): a face picked while the
        // 12 Nov save bug dropped the document stayed on the phone, the editor showed another.
        new Thread(() -> {
            String json;
            synchronized (mLock) {
                json = current();
            }
            LoxyCanvasStore.mirrorLegacy(getContext().getContentResolver(),
                    LoxyCanvasLayout.parse(json));
        }, "LoxyLayoutMirror").start();
        return true;
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        getContext().enforceCallingOrSelfPermission(LoxyCanvasStore.PERMISSION, TAG);
        Bundle out = new Bundle();
        synchronized (mLock) {
            if (LoxyCanvasStore.METHOD_GET.equals(method)) {
                out.putString(LoxyCanvasStore.EXTRA_JSON, current());
            } else if (LoxyCanvasStore.METHOD_PUT.equals(method)) {
                String json = LoxyCanvasLayout.parse(arg).toJson();
                if (!write(json)) throw new IllegalStateException("layout not written");
                out.putString(LoxyCanvasStore.EXTRA_JSON, json);
                // Before the change notice, so observers find the clock face already set.
                long token = Binder.clearCallingIdentity();
                try {
                    LoxyCanvasStore.mirrorLegacy(getContext().getContentResolver(),
                            LoxyCanvasLayout.parse(json));
                } finally {
                    Binder.restoreCallingIdentity(token);
                }
                getContext().getContentResolver().notifyChange(LoxyCanvasStore.URI, null);
            } else {
                throw new IllegalArgumentException("unknown method " + method);
            }
        }
        return out;
    }

    /** The stored document, the backup, or a first document from the old settings. */
    private String current() {
        String json = read(FILE);
        if (json == null) json = read(BACKUP);
        if (json == null) {
            json = LoxyCanvasStore.migrate(getContext().getContentResolver()).toJson();
            write(json);
            Log.i(TAG, "First layout document from the old lock screen settings");
        }
        return json;
    }

    private String read(String name) {
        File f = new File(getContext().getFilesDir(), name);
        if (!f.exists()) return null;
        try {
            String s = new String(new AtomicFile(f).readFully(), StandardCharsets.UTF_8);
            return s.trim().isEmpty() ? null : s;
        } catch (IOException e) {
            Log.w(TAG, "Unreadable " + name, e);
            return null;
        }
    }

    private boolean write(String json) {
        File dir = getContext().getFilesDir();
        File file = new File(dir, FILE);
        String old = read(FILE);
        AtomicFile af = new AtomicFile(file);
        FileOutputStream out = null;
        try {
            out = af.startWrite();
            out.write(json.getBytes(StandardCharsets.UTF_8));
            af.finishWrite(out);
        } catch (IOException e) {
            if (out != null) af.failWrite(out);
            Log.w(TAG, "Layout write failed", e);
            return false;
        }
        if (old != null) {
            AtomicFile bak = new AtomicFile(new File(dir, BACKUP));
            FileOutputStream b = null;
            try {
                b = bak.startWrite();
                b.write(old.getBytes(StandardCharsets.UTF_8));
                bak.finishWrite(b);
            } catch (IOException e) {
                if (b != null) bak.failWrite(b);
            }
        }
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs,
            String sortOrder) {
        getContext().enforceCallingOrSelfPermission(LoxyCanvasStore.PERMISSION, TAG);
        MatrixCursor c = new MatrixCursor(new String[] {LoxyCanvasStore.EXTRA_JSON});
        synchronized (mLock) {
            c.addRow(new Object[] {current()});
        }
        return c;
    }

    @Override
    public String getType(Uri uri) {
        return "application/json";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("use call(put)");
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("use call(put)");
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("use call(put)");
    }
}
