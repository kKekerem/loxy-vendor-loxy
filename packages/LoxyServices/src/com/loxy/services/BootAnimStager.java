/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Handler;
import android.os.UserHandle;
import android.provider.Settings;
import android.system.Os;
import android.util.Log;

import com.loxy.common.LoxyKeys;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Stages the boot animation BootAnimation plays from
 * /data/misc/bootanim/loxy/bootanimation.zip (see the Loxy hook in
 * BootAnimation.cpp). Handles:
 *  - the "powered by android" duration from Motion Studio (rewrites the pause
 *    of part2 in desc.txt, frames are untouched),
 *  - importing a user .zip (validated) or a video (converted to frames),
 *  - resetting to the built-in Loxy crystal animation.
 * BootAnimation ignores anything invalid, so a bad file can never boot loop.
 */
final class BootAnimStager {
    static final String BUILTIN = "/product/media/bootanimation.zip";
    static final File DIR = new File("/data/misc/bootanim/loxy");
    static final File OUT = new File(DIR, "bootanimation.zip");
    static final File SOURCE = new File(DIR, "source.zip");
    private static final int DEFAULT_PBA_MS = 500;
    private static final int VIDEO_FPS = 30;
    private static final int VIDEO_MAX_FRAMES = 240; // 8 s
    private static final int CANVAS = 720;

    private final Context mContext;
    private final Handler mHandler;
    private final ContentResolver mResolver;

    BootAnimStager(Context context, Handler handler) {
        mContext = context;
        mHandler = handler;
        mResolver = context.getContentResolver();
    }

    void start() {
        mResolver.registerContentObserver(LoxyKeys.uri(LoxyKeys.PBA_MS), false,
                new ContentObserver(mHandler) {
                    @Override
                    public void onChange(boolean selfChange) {
                        regenerate();
                    }
                }, UserHandle.USER_ALL);
        regenerate();
    }

    synchronized void regenerate() {
        try {
            boolean custom = "custom".equals(
                    LoxyKeys.getString(mResolver, LoxyKeys.BOOTANIM_CHOICE, "builtin"));
            int pba = LoxyKeys.getInt(mResolver, LoxyKeys.PBA_MS, DEFAULT_PBA_MS);
            if (custom && SOURCE.exists()) {
                writeWithPba(SOURCE, pba);
            } else if (pba != DEFAULT_PBA_MS) {
                writeWithPba(new File(BUILTIN), pba);
            } else {
                // Default: BootAnimation plays /product/media directly.
                OUT.delete();
            }
        } catch (Throwable t) {
            Log.e(LoxyApp.TAG, "Boot animation staging failed, falling back to built-in", t);
            OUT.delete();
        }
    }

    void resetToBuiltin() {
        Settings.Secure.putString(mResolver, LoxyKeys.BOOTANIM_CHOICE, "builtin");
        SOURCE.delete();
        regenerate();
    }

    void importFrom(Uri uri) throws IOException {
        ensureDir();
        String type = mContext.getContentResolver().getType(uri);
        File tmp = new File(DIR, "import.tmp");
        if (type != null && type.startsWith("video/")) {
            convertVideo(uri, tmp);
        } else {
            try (InputStream in = mContext.getContentResolver().openInputStream(uri);
                 OutputStream out = new FileOutputStream(tmp)) {
                copy(in, out);
            }
            try (ZipFile z = new ZipFile(tmp)) {
                if (z.getEntry("desc.txt") == null) {
                    tmp.delete();
                    throw new IOException("Not a boot animation: desc.txt missing");
                }
            }
        }
        if (!tmp.renameTo(SOURCE)) throw new IOException("rename failed");
        chmod(SOURCE, 0644);
        Settings.Secure.putString(mResolver, LoxyKeys.BOOTANIM_CHOICE, "custom");
        regenerate();
    }

    // ------------------------------------------------------------------ zip rewrite

    private void writeWithPba(File source, int pbaMs) throws IOException {
        ensureDir();
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipInputStream zin = new ZipInputStream(new java.io.FileInputStream(source))) {
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                if (e.isDirectory()) continue;
                entries.put(e.getName(), readAll(zin));
            }
        }
        byte[] desc = entries.get("desc.txt");
        if (desc == null) throw new IOException("desc.txt missing");
        entries.put("desc.txt", rewriteDesc(new String(desc), entries, pbaMs).getBytes());
        File tmp = new File(DIR, "out.tmp");
        try (ZipOutputStream zout = new ZipOutputStream(new FileOutputStream(tmp))) {
            zout.setMethod(ZipOutputStream.STORED);
            for (Map.Entry<String, byte[]> en : entries.entrySet()) {
                store(zout, en.getKey(), en.getValue());
            }
        }
        if (!tmp.renameTo(OUT)) throw new IOException("rename failed");
        chmod(OUT, 0644);
        Log.i(LoxyApp.TAG, "Staged boot animation (pba " + pbaMs + " ms) from " + source);
    }

    /** Sets the pause of the "part2" (powered by android hold) line. */
    static String rewriteDesc(String desc, Map<String, byte[]> entries, int pbaMs) {
        String[] lines = desc.split("\n");
        if (lines.length == 0) return desc;
        String[] header = lines[0].trim().split("\\s+");
        int fps = header.length >= 3 ? Integer.parseInt(header[2]) : 60;
        StringBuilder sb = new StringBuilder(lines[0].trim()).append('\n');
        for (int i = 1; i < lines.length; i++) {
            String l = lines[i].trim();
            if (l.isEmpty()) continue;
            String[] p = l.split("\\s+");
            if (p.length >= 4 && p[3].equals("part2")) {
                int frames = 0;
                for (String name : entries.keySet()) if (name.startsWith("part2/")) frames++;
                int hold = Math.max(1, Math.round(pbaMs / 1000f * fps));
                p[2] = String.valueOf(Math.max(0, hold - frames));
                l = String.join(" ", p);
            }
            sb.append(l).append('\n');
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ video

    private void convertVideo(Uri uri, File outZip) throws IOException {
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        List<byte[]> frames = new ArrayList<>();
        try {
            mmr.setDataSource(mContext, uri);
            String d = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            long durMs = d == null ? 3000 : Long.parseLong(d);
            int count = (int) Math.min(VIDEO_MAX_FRAMES, Math.max(1, durMs * VIDEO_FPS / 1000));
            Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
            for (int i = 0; i < count; i++) {
                long us = i * 1000000L / VIDEO_FPS;
                Bitmap src = mmr.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST);
                if (src == null) continue;
                Bitmap dst = Bitmap.createBitmap(CANVAS, CANVAS, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(dst);
                c.drawColor(Color.BLACK);
                float s = Math.min(CANVAS / (float) src.getWidth(), CANVAS / (float) src.getHeight());
                int w = Math.round(src.getWidth() * s), h = Math.round(src.getHeight() * s);
                Rect r = new Rect((CANVAS - w) / 2, (CANVAS - h) / 2, (CANVAS + w) / 2, (CANVAS + h) / 2);
                c.drawBitmap(src, null, r, p);
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                dst.compress(Bitmap.CompressFormat.JPEG, 85, bos);
                frames.add(bos.toByteArray());
                src.recycle();
                dst.recycle();
            }
        } finally {
            mmr.release();
        }
        if (frames.isEmpty()) throw new IOException("No frames decoded from video");
        // Append the Loxy "powered by android" parts from the built-in animation,
        // resampled from 60 to 30 fps.
        Map<String, byte[]> builtin = new LinkedHashMap<>();
        try (ZipInputStream zin = new ZipInputStream(new java.io.FileInputStream(BUILTIN))) {
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                if (!e.isDirectory()) builtin.put(e.getName(), readAll(zin));
            }
        }
        try (ZipOutputStream zout = new ZipOutputStream(new FileOutputStream(outZip))) {
            zout.setMethod(ZipOutputStream.STORED);
            StringBuilder desc = new StringBuilder();
            desc.append(CANVAS).append(' ').append(CANVAS).append(' ').append(VIDEO_FPS).append('\n');
            desc.append("c 0 0 part0\n");
            for (int i = 0; i < frames.size(); i++) {
                store(zout, String.format("part0/%05d.jpg", i), frames.get(i));
            }
            // Same part names as the built-in animation (part2 = PBA hold,
            // part3 = PBA fade) so rewriteDesc() can apply the PBA duration.
            for (String part : new String[] {"part2", "part3"}) {
                List<String> names = new ArrayList<>();
                for (String n : builtin.keySet()) if (n.startsWith(part + "/")) names.add(n);
                java.util.Collections.sort(names);
                int k = 0;
                for (int i = 0; i < names.size(); i += 2) {
                    store(zout, String.format("%s/%05d.jpg", part, k++), builtin.get(names.get(i)));
                }
                desc.append("c 1 0 ").append(part).append('\n');
            }
            store(zout, "desc.txt", desc.toString().getBytes());
        }
    }

    // ------------------------------------------------------------------ utils

    private static void store(ZipOutputStream z, String name, byte[] data) throws IOException {
        ZipEntry e = new ZipEntry(name);
        e.setMethod(ZipEntry.STORED);
        e.setSize(data.length);
        e.setCompressedSize(data.length);
        CRC32 crc = new CRC32();
        crc.update(data);
        e.setCrc(crc.getValue());
        z.putNextEntry(e);
        z.write(data);
        z.closeEntry();
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        copy(in, bos);
        return bos.toByteArray();
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[64 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
    }

    private static void ensureDir() throws IOException {
        if (!DIR.exists() && !DIR.mkdirs()) throw new IOException("Cannot create " + DIR);
        chmod(DIR, 0755);
    }

    private static void chmod(File f, int mode) {
        try {
            Os.chmod(f.getAbsolutePath(), mode);
        } catch (Exception e) {
            Log.w(LoxyApp.TAG, "chmod failed for " + f, e);
        }
    }
}
