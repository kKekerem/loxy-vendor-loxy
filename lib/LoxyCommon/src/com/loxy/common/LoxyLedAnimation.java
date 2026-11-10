/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.content.ContentResolver;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.provider.Settings;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * LED matrix animation shared by the Settings editor (Loxy UI > AOD > Çiz ve canlandır) and the
 * AOD player in LoxyClocks, so the editor's preview is drawn by the very same code as the AOD.
 *
 * <p>An animation is a square matrix ({@link #size} 5 or 10) and a list of frames; each frame is
 * shown for {@code hold} animation steps (1..{@link #MAX_HOLD}), a step lasting 1 / fps seconds
 * ({@link LoxyKeys#LED_MATRIX_FPS}). The current animation lives in Settings.Secure:
 * {@link LoxyKeys#LED_MATRIX_SIZE}, {@link LoxyKeys#LED_MATRIX_FRAMES} (JSON array of "0"/"1"
 * strings, row by row) and {@link #KEY_HOLDS} (JSON array of ints, missing = 1 each).
 */
public final class LoxyLedAnimation {
    /** Per-frame hold in steps, JSON array of ints (same order as the frames). */
    public static final String KEY_HOLDS = "loxy_led_holds";
    public static final int MAX_HOLD = 8;
    public static final int MAX_FRAMES = 48;

    /** LED colour (white, as the AOD clock) and the on / off / flicker alphas. */
    public static final int LED_RGB = 0x00F0F0F5;
    public static final int ALPHA_ON = 235;
    public static final int ALPHA_OFF = 22;
    public static final int ALPHA_FLICKER = 70;
    /** LED radius as a fraction of a cell. */
    public static final float RADIUS = 0.4f;

    public final int size;
    public final List<boolean[]> frames = new ArrayList<>();
    public final List<Integer> holds = new ArrayList<>();

    public LoxyLedAnimation(int size) {
        this.size = size == 5 ? 5 : 10;
    }

    public static int sizeOf(ContentResolver cr) {
        return LoxyKeys.getInt(cr, LoxyKeys.LED_MATRIX_SIZE, 10) == 5 ? 5 : 10;
    }

    // ------------------------------------------------------------------ storage
    /** The current animation (frames of another size are dropped, as the AOD did before). */
    public static LoxyLedAnimation read(ContentResolver cr) {
        LoxyLedAnimation a = new LoxyLedAnimation(sizeOf(cr));
        a.parse(Settings.Secure.getString(cr, LoxyKeys.LED_MATRIX_FRAMES),
                Settings.Secure.getString(cr, KEY_HOLDS));
        return a;
    }

    /** Writes this animation as the current one (size, frames, holds). Needs WRITE_SECURE_SETTINGS. */
    public void write(ContentResolver cr) {
        Settings.Secure.putInt(cr, LoxyKeys.LED_MATRIX_SIZE, size);
        Settings.Secure.putString(cr, KEY_HOLDS, holdsJson().toString());
        // Frames last: the AOD reloads on this key and then finds the holds already there.
        Settings.Secure.putString(cr, LoxyKeys.LED_MATRIX_FRAMES, framesJson().toString());
    }

    private void parse(String framesRaw, String holdsRaw) {
        frames.clear();
        holds.clear();
        try {
            JSONArray arr = new JSONArray(framesRaw == null ? "[]" : framesRaw);
            JSONArray h = null;
            try {
                h = holdsRaw == null ? null : new JSONArray(holdsRaw);
            } catch (JSONException ignored) {
                // no holds: one step each
            }
            for (int i = 0; i < arr.length() && frames.size() < MAX_FRAMES; i++) {
                boolean[] f = decode(arr.optString(i));
                if (f == null) continue;
                frames.add(f);
                holds.add(clampHold(h != null ? h.optInt(i, 1) : 1));
            }
        } catch (JSONException ignored) {
            // nothing drawn yet
        }
    }

    private boolean[] decode(String bits) {
        if (bits == null || bits.length() != size * size) return null;
        boolean[] f = new boolean[bits.length()];
        for (int k = 0; k < bits.length(); k++) f[k] = bits.charAt(k) == '1';
        return f;
    }

    private static String encode(boolean[] f) {
        StringBuilder sb = new StringBuilder(f.length);
        for (boolean b : f) sb.append(b ? '1' : '0');
        return sb.toString();
    }

    public JSONArray framesJson() {
        JSONArray arr = new JSONArray();
        for (boolean[] f : frames) arr.put(encode(f));
        return arr;
    }

    public JSONArray holdsJson() {
        JSONArray arr = new JSONArray();
        for (int h : holds) arr.put(h);
        return arr;
    }

    /** Library entry: {"name", "size", "frames", "holds"}. */
    public JSONObject toJson(String name) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("name", name);
        o.put("size", size);
        o.put("frames", framesJson());
        o.put("holds", holdsJson());
        return o;
    }

    public static LoxyLedAnimation fromJson(JSONObject o) {
        LoxyLedAnimation a = new LoxyLedAnimation(o.optInt("size", 10));
        JSONArray f = o.optJSONArray("frames");
        JSONArray h = o.optJSONArray("holds");
        a.parse(f != null ? f.toString() : null, h != null ? h.toString() : null);
        return a;
    }

    public static int clampHold(int h) {
        return Math.max(1, Math.min(MAX_HOLD, h));
    }

    public LoxyLedAnimation copy() {
        LoxyLedAnimation a = new LoxyLedAnimation(size);
        for (boolean[] f : frames) a.frames.add(f.clone());
        a.holds.addAll(holds);
        return a;
    }

    /** Same drawing on a matrix of {@code newSize} (nearest LED). */
    public LoxyLedAnimation resized(int newSize) {
        LoxyLedAnimation a = new LoxyLedAnimation(newSize);
        int n = a.size;
        for (boolean[] f : frames) {
            boolean[] g = new boolean[n * n];
            for (int y = 0; y < n; y++) {
                for (int x = 0; x < n; x++) {
                    int sx = Math.min(size - 1, (int) ((x + 0.5f) * size / n));
                    int sy = Math.min(size - 1, (int) ((y + 0.5f) * size / n));
                    g[y * n + x] = f[sy * size + sx];
                }
            }
            a.frames.add(g);
        }
        a.holds.addAll(holds);
        return a;
    }

    // ------------------------------------------------------------------ playback
    /** Steps one loop takes (sum of the holds), at least 1. */
    public int totalSteps() {
        int t = 0;
        for (int h : holds) t += h;
        return Math.max(1, t);
    }

    /** Frame index shown at animation step {@code step} (looping); -1 when there is no frame. */
    public int frameAt(long step) {
        if (frames.isEmpty()) return -1;
        long s = step % totalSteps();
        for (int i = 0; i < holds.size(); i++) {
            s -= holds.get(i);
            if (s < 0) return i;
        }
        return frames.size() - 1;
    }

    /** True when the picture changes over time (more than one frame). */
    public boolean isAnimated() {
        return frames.size() > 1;
    }

    /**
     * Draws the matrix at {@code step} centred in a {@code width} x {@code height} box at
     * ({@code left}, {@code top}), as the AOD shows it: lit LEDs, faint unlit LEDs and, with
     * {@code flicker}, the occasional "power glitch" of single LEDs. No allocation.
     */
    public void draw(Canvas canvas, Paint paint, float left, float top, float width, float height,
            long step, boolean flicker) {
        int idx = frameAt(step);
        boolean[] frame = idx >= 0 ? frames.get(idx) : null;
        drawFrame(canvas, paint, size, frame, left, top, width, height, step, flicker);
    }

    /** Draws one frame (null = every LED off); see {@link #draw}. */
    public static void drawFrame(Canvas canvas, Paint paint, int size, boolean[] frame, float left,
            float top, float width, float height, long step, boolean flicker) {
        float side = Math.min(width, height);
        float cell = side / size;
        float x0 = left + (width - side) / 2f;
        float y0 = top + (height - side) / 2f;
        float radius = cell * RADIUS;
        for (int i = 0; i < size * size; i++) {
            boolean on = frame != null && frame[i];
            int a = on ? ALPHA_ON : ALPHA_OFF;
            if (on && flicker) {
                long h = ((step * 31L + i * 17L) ^ (i * 7919L)) % 97L;
                if (h == 3L || h == 41L) a = ALPHA_FLICKER;
            }
            paint.setColor(Color.argb(a, Color.red(LED_RGB), Color.green(LED_RGB),
                    Color.blue(LED_RGB)));
            canvas.drawCircle(x0 + (i % size) * cell + cell / 2f,
                    y0 + (i / size) * cell + cell / 2f, radius, paint);
        }
    }
}
