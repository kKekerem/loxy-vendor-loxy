/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services.face;

import android.content.ContentResolver;
import android.content.Context;
import android.provider.Settings;
import android.util.Log;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Enrolled face of the Loxy 2D face unlock: a few 192-d embeddings (never the picture) in
 * credential-encrypted storage, so they exist only after the user's first unlock with the PIN /
 * pattern / password. Settings.Secure carries only the state the Settings page shows.
 */
final class FaceStore {
    private static final String TAG = "LoxyFaceStore";
    /** 1 = the user turned the 2D face unlock on (Settings > Loxy UI > Güvenlik). */
    static final String KEY_ENABLED = "loxy_face2d_enabled";
    /** Number of stored embeddings (0 = no face), written by the enrollment. */
    static final String KEY_ENROLLED = "loxy_face2d_enrolled";
    /** 1 = a match goes straight to the home screen; 0 = the lock screen opens with a swipe. */
    static final String KEY_BYPASS = "loxy_face2d_bypass";
    /** Similarity a frame needs (percent, cosine); the Settings page offers strict / normal. */
    static final String KEY_THRESHOLD = "loxy_face2d_threshold";
    static final int DEFAULT_THRESHOLD = 68;
    private static final String FILE = "face/templates.bin";
    private static final int MAGIC = 0x4C584631; // "LXF1"

    private FaceStore() {}

    private static File file(Context c) {
        return new File(c.createCredentialProtectedStorageContext().getFilesDir(), FILE);
    }

    static List<float[]> load(Context c) {
        List<float[]> out = new ArrayList<>();
        File f = file(c);
        if (!f.canRead()) return out;
        try (DataInputStream in = new DataInputStream(new FileInputStream(f))) {
            if (in.readInt() != MAGIC) return out;
            int n = in.readInt();
            int dim = in.readInt();
            if (dim != FaceEngine.EMBEDDING || n < 0 || n > 32) return out;
            for (int i = 0; i < n; i++) {
                float[] e = new float[dim];
                for (int k = 0; k < dim; k++) e[k] = in.readFloat();
                out.add(e);
            }
        } catch (Exception e) {
            Log.w(TAG, "Unreadable face templates", e);
            out.clear();
        }
        return out;
    }

    static boolean save(Context c, List<float[]> templates) {
        File f = file(c);
        File dir = f.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) return false;
        File tmp = new File(f.getPath() + ".tmp");
        try (DataOutputStream out = new DataOutputStream(new FileOutputStream(tmp))) {
            out.writeInt(MAGIC);
            out.writeInt(templates.size());
            out.writeInt(FaceEngine.EMBEDDING);
            for (float[] e : templates) {
                for (float v : e) out.writeFloat(v);
            }
        } catch (Exception e) {
            Log.w(TAG, "Could not store the face", e);
            return false;
        }
        if (!tmp.renameTo(f)) return false;
        Settings.Secure.putInt(c.getContentResolver(), KEY_ENROLLED, templates.size());
        return true;
    }

    static void delete(Context c) {
        File f = file(c);
        if (f.exists() && !f.delete()) Log.w(TAG, "Could not delete " + f);
        ContentResolver cr = c.getContentResolver();
        Settings.Secure.putInt(cr, KEY_ENROLLED, 0);
        Settings.Secure.putInt(cr, KEY_ENABLED, 0);
    }

    static boolean enabled(ContentResolver cr) {
        return Settings.Secure.getInt(cr, KEY_ENABLED, 0) == 1
                && Settings.Secure.getInt(cr, KEY_ENROLLED, 0) > 0;
    }

    static float threshold(ContentResolver cr) {
        int t = Settings.Secure.getInt(cr, KEY_THRESHOLD, DEFAULT_THRESHOLD);
        return Math.max(50, Math.min(90, t)) / 100f;
    }
}
