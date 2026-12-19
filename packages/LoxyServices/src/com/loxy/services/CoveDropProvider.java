/*
 * Copyright (C) 2026 Loxy OS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.loxy.services;

import android.content.ContentProvider;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Binder;
import android.os.ParcelFileDescriptor;
import android.os.Process;
import android.os.SystemClock;
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.util.Log;
import android.view.DragAndDropPermissions;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Item 220 (16 Dec): what is dropped on the island goes to Cove (the user's PC bridge, com.cove.bridge).
 *
 * <p>LoxyServices runs as the system uid, and the system may not hand a URI grant on to another app
 * (UriGrantsManager refuses it), so a dropped content URI cannot simply be passed to Cove. The island keeps
 * the drag's permission and registers the URI here; Cove reads it through
 * {@code content://com.loxy.services.covedrop/<token>/<name>}. Nothing is copied: openFile hands out the
 * original's descriptor (or a pipe for a stream-only source). Only the platform-signed Cove may read, the
 * token is random, and an entry (with the drag's permission) lives {@link #LIFETIME_MS}.
 */
public final class CoveDropProvider extends ContentProvider {
    private static final String TAG = "LoxyCoveDrop";
    static final String AUTHORITY = "com.loxy.services.covedrop";
    static final String COVE = "com.cove.bridge";
    private static final long LIFETIME_MS = 30 * 60 * 1000L;

    private static final class Entry {
        Uri source;
        String name;
        long size = -1;
        String type;
        long time;
    }

    private static final class Grant {
        DragAndDropPermissions perms;
        long time;
    }

    private static final HashMap<String, Entry> sEntries = new HashMap<>();
    private static final ArrayList<Grant> sGrants = new ArrayList<>();

    /** Keeps the drag's URI permission until its entries expire. */
    static void hold(DragAndDropPermissions perms) {
        if (perms == null) return;
        Grant g = new Grant();
        g.perms = perms;
        g.time = SystemClock.elapsedRealtime();
        synchronized (sEntries) {
            prune();
            sGrants.add(g);
        }
    }

    /** Registers dropped {@code source}; the URI Cove reads it through, or null when it cannot be read. */
    static Uri register(Context ctx, Uri source) {
        if (source == null || !ContentResolver.SCHEME_CONTENT.equals(source.getScheme())) return null;
        Entry e = new Entry();
        e.source = source;
        e.time = SystemClock.elapsedRealtime();
        ContentResolver cr = ctx.getContentResolver();
        try {
            e.type = cr.getType(source);
        } catch (RuntimeException ex) {
            e.type = null;
        }
        try (Cursor c = cr.query(source,
                new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int s = c.getColumnIndex(OpenableColumns.SIZE);
                if (n >= 0 && !c.isNull(n)) e.name = c.getString(n);
                if (s >= 0 && !c.isNull(s)) e.size = c.getLong(s);
            }
        } catch (RuntimeException ex) {
            Log.w(TAG, "No name for " + source, ex);
        }
        if (TextUtils.isEmpty(e.name)) {
            String last = source.getLastPathSegment();
            e.name = TextUtils.isEmpty(last) ? "dosya" : last;
        }
        // a name is only a label: never a path
        e.name = e.name.replace('/', '_').replace('\\', '_');
        String token = UUID.randomUUID().toString().replace("-", "");
        synchronized (sEntries) {
            prune();
            sEntries.put(token, e);
        }
        return new Uri.Builder().scheme(ContentResolver.SCHEME_CONTENT).authority(AUTHORITY)
                .appendPath(token).appendPath(e.name).build();
    }

    /** Drops old entries and releases the drag permissions nothing needs any more. Holds sEntries. */
    private static void prune() {
        long now = SystemClock.elapsedRealtime();
        for (Iterator<Map.Entry<String, Entry>> it = sEntries.entrySet().iterator(); it.hasNext(); ) {
            if (now - it.next().getValue().time > LIFETIME_MS) it.remove();
        }
        for (Iterator<Grant> it = sGrants.iterator(); it.hasNext(); ) {
            Grant g = it.next();
            if (now - g.time > LIFETIME_MS) {
                try {
                    g.perms.release();
                } catch (RuntimeException ex) {
                    // already gone
                }
                it.remove();
            }
        }
    }

    private Entry entry(Uri uri) throws FileNotFoundException {
        enforceCove();
        String token = uri.getPathSegments().isEmpty() ? null : uri.getPathSegments().get(0);
        Entry e;
        synchronized (sEntries) {
            prune();
            e = token == null ? null : sEntries.get(token);
        }
        if (e == null) throw new FileNotFoundException("expired");
        return e;
    }

    /** Only the platform-signed Cove (and this process) reads drops. */
    private void enforceCove() {
        int uid = Binder.getCallingUid();
        if (uid == Process.myUid()) return;
        PackageManager pm = getContext().getPackageManager();
        String[] pkgs = pm.getPackagesForUid(uid);
        boolean cove = false;
        if (pkgs != null) {
            for (String p : pkgs) cove |= COVE.equals(p);
        }
        if (!cove || pm.checkSignatures(uid, Process.myUid()) != PackageManager.SIGNATURE_MATCH) {
            throw new SecurityException("Cove only");
        }
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public String getType(Uri uri) {
        try {
            Entry e = entry(uri);
            return e.type != null ? e.type : "application/octet-stream";
        } catch (FileNotFoundException ex) {
            return null;
        }
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs,
            String sortOrder) {
        Entry e;
        try {
            e = entry(uri);
        } catch (FileNotFoundException ex) {
            return null;
        }
        String[] cols = projection != null ? projection
                : new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor c = new MatrixCursor(cols, 1);
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) row[i] = e.name;
            else if (OpenableColumns.SIZE.equals(cols[i])) row[i] = e.size >= 0 ? e.size : null;
        }
        c.addRow(row);
        return c;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("read only");
        Entry e = entry(uri);
        ContentResolver cr = getContext().getContentResolver();
        long id = Binder.clearCallingIdentity();
        try {
            try {
                ParcelFileDescriptor pfd = cr.openFileDescriptor(e.source, "r");
                if (pfd != null) return pfd;
            } catch (FileNotFoundException | RuntimeException ex) {
                // a stream-only source: pipe it below
            }
            InputStream in = cr.openInputStream(e.source);
            if (in == null) throw new FileNotFoundException("unreadable");
            ParcelFileDescriptor[] pipe;
            try {
                pipe = ParcelFileDescriptor.createReliablePipe();
            } catch (IOException ex) {
                closeQuietly(in);
                throw new FileNotFoundException(ex.getMessage());
            }
            ParcelFileDescriptor write = pipe[1];
            new Thread(() -> {
                try (InputStream src = in;
                        OutputStream out = new ParcelFileDescriptor.AutoCloseOutputStream(write)) {
                    byte[] buf = new byte[64 * 1024];
                    int n;
                    while ((n = src.read(buf)) > 0) out.write(buf, 0, n);
                } catch (IOException ex) {
                    Log.w(TAG, "Drop pipe broke", ex);
                }
            }, "LoxyCoveDropPipe").start();
            return pipe[0];
        } finally {
            Binder.restoreCallingIdentity(id);
        }
    }

    private static void closeQuietly(InputStream in) {
        try {
            in.close();
        } catch (IOException ex) {
            // ignore
        }
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }
}
