/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.system.ErrnoException;
import android.system.Os;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The apps the user gave root to (item 291). Kept in a file only the system can read, not in a setting: no other app
 * can tell that root exists. Zygote puts "su" into the view of these apps, the loxy_secured daemon answers only them.
 * System processes only.
 */
public final class LoxyRoot {
    private static final String TAG = "LoxyRoot";
    private static final File DIR = new File("/data/misc/loxy_secure");
    private static final File GRANTS = new File(DIR, "roots");
    private static final File USES = new File(DIR, "uses");
    private static final String ON = "on";
    private static final String OFF = "off";

    /** The main switch. Off keeps the list, but nobody has root. */
    public boolean on;
    /** uid to package. */
    public final Map<Integer, String> apps = new LinkedHashMap<>();

    /** False where this build has no Loxy Secure daemon. */
    public static boolean available() {
        return DIR.isDirectory();
    }

    public static LoxyRoot read() {
        LoxyRoot r = new LoxyRoot();
        String[] lines = lines(GRANTS);
        r.on = lines.length > 0 && ON.equals(lines[0]);
        for (int i = 1; i < lines.length; i++) {
            String[] w = lines[i].split(" ");
            if (w.length == 2) r.apps.put(Integer.parseInt(w[0]), w[1]);
        }
        return r;
    }

    /** Replaces the file in one step; false when it could not be written. */
    public boolean write() {
        StringBuilder s = new StringBuilder(on ? ON : OFF).append('\n');
        for (Map.Entry<Integer, String> e : apps.entrySet()) {
            s.append(e.getKey()).append(' ').append(e.getValue()).append('\n');
        }
        File next = new File(DIR, "roots.new");
        try (FileOutputStream out = new FileOutputStream(next)) {
            Os.fchmod(out.getFD(), 0600);
            out.write(s.toString().getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
            Os.rename(next.getPath(), GRANTS.getPath());
            return true;
        } catch (IOException | ErrnoException e) {
            Log.e(TAG, "write", e);
            return false;
        }
    }

    /** uid to the last time it ran something as root, in milliseconds. */
    public static Map<Integer, Long> uses() {
        Map<Integer, Long> out = new HashMap<>();
        for (String line : lines(USES)) {
            String[] w = line.split(" ");
            if (w.length == 2) out.put(Integer.parseInt(w[0]), Long.parseLong(w[1]) * 1000L);
        }
        return out;
    }

    private static String[] lines(File f) {
        if (!f.exists()) return new String[0];
        try (BufferedReader in = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            return in.lines().toArray(String[]::new);
        } catch (IOException e) {
            Log.e(TAG, "read " + f, e);
            return new String[0];
        }
    }
}
