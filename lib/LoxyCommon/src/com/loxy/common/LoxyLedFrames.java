/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.util.Base64;

/**
 * LED matrix frames with six states per LED: off and five glow levels (user, 11 Nov: "her
 * LED'e 5 farklı yanma durumu"). A frame is {@code cols x rows} values 0..5, packed two per
 * byte (high nibble first) and stored as base64 in the layout document
 * (LOXY_KILIT_AOD_DUZENLEYICI.md §6). The editor and SystemUI share this class.
 */
public final class LoxyLedFrames {
    private LoxyLedFrames() {}

    public static final int OFF = 0;
    public static final int LEVELS = 5;
    public static final int MIN_SIZE = 5;
    public static final int MAX_SIZE = 32;
    /** Frames a matrix may hold (64 KB document limit at 32 x 32). */
    public static final int MAX_FRAMES = 60;

    /**
     * Brightness of each level (index 1..5), gamma corrected so the steps look even:
     * 15, 35, 55, 78 and 100 %.
     */
    private static final float[] LEVEL_ALPHA = {0f, 0.15f, 0.35f, 0.55f, 0.78f, 1f};

    /** Opacity 0..1 of {@code level} (0 = off). */
    public static float alpha(int level) {
        return LEVEL_ALPHA[Math.max(0, Math.min(LEVELS, level))];
    }

    /** An empty frame (every LED off). */
    public static byte[] empty(int cols, int rows) {
        return new byte[cols * rows];
    }

    /** Packs {@code levels} (one byte per LED, 0..5) into base64. */
    public static String encode(byte[] levels) {
        byte[] packed = new byte[(levels.length + 1) / 2];
        for (int i = 0; i < levels.length; i++) {
            int v = Math.max(0, Math.min(LEVELS, levels[i])) & 0x0F;
            if ((i & 1) == 0) {
                packed[i / 2] = (byte) (v << 4);
            } else {
                packed[i / 2] |= (byte) v;
            }
        }
        return Base64.encodeToString(packed, Base64.NO_WRAP);
    }

    /**
     * Unpacks a frame of {@code count} LEDs; a missing, short or malformed frame gives off LEDs
     * (never throws: a bad document must not break the lock screen).
     */
    public static byte[] decode(String data, int count) {
        byte[] out = new byte[Math.max(0, count)];
        if (data == null || data.isEmpty()) return out;
        byte[] packed;
        try {
            packed = Base64.decode(data, Base64.NO_WRAP);
        } catch (IllegalArgumentException e) {
            return out;
        }
        for (int i = 0; i < out.length && i / 2 < packed.length; i++) {
            int b = packed[i / 2] & 0xFF;
            int v = (i & 1) == 0 ? b >>> 4 : b & 0x0F;
            out[i] = (byte) Math.min(LEVELS, v);
        }
        return out;
    }

    /**
     * The old two state frames (loxy_led_frames before 11 Nov: "1"/"0" strings or 0/1 arrays)
     * as a frame: a lit LED becomes level 5.
     */
    public static byte[] fromOnOff(String bits, int cols, int rows) {
        byte[] out = empty(cols, rows);
        if (bits == null) return out;
        int n = 0;
        for (int i = 0; i < bits.length() && n < out.length; i++) {
            char c = bits.charAt(i);
            if (c == '1') {
                out[n++] = (byte) LEVELS;
            } else if (c == '0') {
                out[n++] = OFF;
            }
        }
        return out;
    }

    /** Share 0..1 of lit LEDs weighted by brightness (AOD load, §8). */
    public static float load(byte[] frame) {
        if (frame == null || frame.length == 0) return 0f;
        float sum = 0f;
        for (byte b : frame) sum += alpha(b);
        return sum / frame.length;
    }

    /**
     * Crops a frame to {@code [left, top, right, bottom)} of a {@code cols}-wide matrix
     * (the editor's crop handles, §5). Out of range gives off LEDs.
     */
    public static byte[] crop(byte[] frame, int cols, int rows, int left, int top, int right,
            int bottom) {
        int w = Math.max(0, right - left);
        int h = Math.max(0, bottom - top);
        byte[] out = new byte[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int sx = left + x;
                int sy = top + y;
                if (sx >= 0 && sy >= 0 && sx < cols && sy < rows) {
                    out[y * w + x] = frame[sy * cols + sx];
                }
            }
        }
        return out;
    }
}
