/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Draws the elements of a lock screen / AOD canvas (LOXY_KILIT_AOD_DUZENLEYICI.md §9.2). The
 * editor and SystemUI call the same code, so the preview is the phone. The clock is drawn by
 * the Loxy clock view (glass numerals need the wallpaper and the depth mask): this class only
 * gives its cell rectangle ({@link #cellRect}); the notification area and widgets are hosted
 * views too. Everything else is drawn here.
 */
public final class LoxyCanvasRenderer {
    /** LED props.scale: the LED count is fixed, LEDs grow with the cells (default). */
    public static final String SCALE_LED_GROWS = "led_grows";
    /**
     * LED props.scale: the LED size is fixed ({@code props.perCell} LEDs per cell), the
     * count follows the element's cells (the editor keeps cols / rows in step).
     */
    public static final String SCALE_COUNT_GROWS = "count_grows";
    public static final int LEDS_PER_CELL = 5;
    public static final int MAX_LEDS_PER_CELL = 8;
    /** A shortcut's button in the smaller side of its cells. */
    public static final float SHORTCUT_SHARE = 0.72f;
    /** LED props.loop: "loop" (default) starts over, "once" stops on the last frame. */
    public static final String LOOP_ONCE = "once";

    /** The battery element's drawing. */
    public interface BatteryArt {
        float width(float h, int level, boolean charging);

        /** {@code h} high around {@code cy}, from {@code x} on. */
        void draw(Canvas c, float x, float cy, float h, int level, boolean charging, int color);
    }

    /** Item 399: draws elements that are the same thing on the lock screen and on the AOD, all the way between the two. */
    public interface Parts {
        boolean draws(LoxyCanvasLayout.Element e);

        /**
         * Draws {@code e} into {@code cells}. {@code color}: its ink, its transparency included. {@code night}: 0 the lock
         * screen .. 1 the AOD.
         */
        void draw(Canvas c, LoxyCanvasLayout.Element e, RectF cells, State s, int color, float night);
    }

    /** What the caller knows about the moment being drawn. */
    public static final class State {
        public long now = System.currentTimeMillis();
        /** 0 awake .. 1 fully dozing (AOD). */
        public float doze;
        public boolean plugged;
        public int batteryPct = -1;
        /** Charging power in watts, -1 unknown. */
        public float watts = -1f;
        /** LED animation time in ms (advances while the matrix animates). */
        public long ledTimeMs;
        /** The editor shows outlines and names of elements drawn by hosted views. */
        public boolean editor;
        /** What the day is called ({@link LoxyDays}), null = nothing. It stands beside the date. */
        public String day;
        /** The ink of that line where the user has put no date: what is read on the wallpaper. */
        public int dayInk = Color.WHITE;
        public float density = 1f;
        /** Draws the battery the user chose (LoxyDrawing); null = only its number is written. */
        public BatteryArt batteryArt;
        /** Draws the small pieces and the live matrix (LoxyDrawing); null = they are not there. */
        public Parts parts;
        /** Shortcut icons by element id (the caller resolves apps / actions); null = the shortcuts are not drawn. */
        public java.util.Map<String, Drawable> shortcutIcons;
        /** The density those icons were made for. */
        public float shortcutDensity = 1f;
    }

    private final Paint mText = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private final RectF mOther = new RectF();
    private final RectF mDot = new RectF();
    private final Paint mGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mPath = new Path();
    private final LoxyCanvasLayout.Element mDay = new LoxyCanvasLayout.Element();

    public LoxyCanvasRenderer() {
        mStroke.setStyle(Paint.Style.STROKE);
        mGlow.setBlendMode(BlendMode.PLUS);
    }

    /**
     * The rectangle of {@code e} inside {@code area} (the canvas area of the screen): its cells
     * plus the nudge.
     */
    public static void cellRect(LoxyCanvasLayout.Element e, Rect area, String canvas,
            RectF out) {
        float cw = area.width() / (float) LoxyCanvasLayout.COLS;
        float ch = area.height() / (float) LoxyCanvasLayout.ROWS;
        float left = area.left + (e.col + e.nudgeX) * cw;
        float top = area.top + (e.row + e.nudgeY) * ch;
        // Item 120: a nudge never lifts an element above the canvas (into the notch strip).
        top = Math.max(top, area.top);
        out.set(left, top, left + e.w * cw, top + e.h * ch);
    }

    /** Item 120: free space kept under the notch (display cutout), dp. */
    public static final float NOTCH_GAP_DP = 8f;

    /**
     * Item 120: top of the lock / AOD canvas on the screen, px: below the status bar and below
     * the display cutout plus {@link #NOTCH_GAP_DP}. Nothing of the canvas is drawn above it;
     * the notch strip belongs to the status bar and the Loxy island.
     */
    public static int canvasTop(int barsTop, int cutoutTop, float density) {
        int gap = cutoutTop > 0 ? Math.round(NOTCH_GAP_DP * density) : 0;
        return Math.max(barsTop, cutoutTop + gap);
    }

    /** {@link #canvasTop(int, int, float)} for a view on the lock screen / AOD. */
    public static int canvasTop(android.view.View v) {
        android.view.WindowInsets wi = v.getRootWindowInsets();
        int bars = wi != null
                ? wi.getInsetsIgnoringVisibility(android.view.WindowInsets.Type.systemBars()).top
                : 0;
        int cut = 0;
        android.view.Display d = v.getDisplay();
        android.view.DisplayCutout dc = d != null ? d.getCutout() : null;
        if (dc != null) {
            cut = dc.getSafeInsetTop();
        } else if (wi != null) {
            cut = wi.getInsetsIgnoringVisibility(
                    android.view.WindowInsets.Type.displayCutout()).top;
        }
        return canvasTop(bars, cut, v.getResources().getDisplayMetrics().density);
    }

    /** Draws every element of {@code canvas} that this class draws, in z order. */
    public void draw(Canvas c, LoxyCanvasLayout layout, String canvas, Rect area, State s) {
        final boolean aod = LoxyCanvasLayout.AOD.equals(canvas);
        for (LoxyCanvasLayout.Element e : layout.canvas(canvas)) {
            cellRect(e, area, canvas, mRect);
            element(c, e, s, aod, 1f, aod ? 1f : 0f);
        }
        if (!aod) day(c, layout, area, s, 1f);
    }

    /**
     * Item 403.9: on a day that has a name, a lock screen without a date says it for that day, in the free row above its
     * clock (or under it). Where the user has put something it stays as it is.
     */
    private void day(Canvas c, LoxyCanvasLayout layout, Rect area, State s, float alpha) {
        if (s.day == null || s.day.isEmpty() || s.editor || alpha <= 0.004f) return;
        final java.util.List<LoxyCanvasLayout.Element> all = layout.canvas(LoxyCanvasLayout.LOCK);
        LoxyCanvasLayout.Element clock = null;
        for (LoxyCanvasLayout.Element e : all) {
            if (LoxyCanvasLayout.DATE.equals(e.type)) return;
            if (clock == null && LoxyCanvasLayout.CLOCK.equals(e.type)) clock = e;
        }
        if (clock == null) return;
        int row = clock.row - 1;
        if (!free(all, clock, row)) {
            row = clock.row + clock.h;
            if (!free(all, clock, row)) return;
        }
        final float ch = area.height() / (float) LoxyCanvasLayout.ROWS;
        cellRect(clock, area, LoxyCanvasLayout.LOCK, mRect);
        // on the clock, wherever that was moved to
        if (row < clock.row) mRect.set(area.left, Math.max(area.top, mRect.top - ch), area.right, mRect.top);
        else mRect.set(area.left, mRect.bottom, area.right, mRect.bottom + ch);
        if (mRect.height() < ch * 0.6f) return;
        mDay.type = LoxyCanvasLayout.DATE;
        try {
            mDay.props.put("color", String.format(Locale.ROOT, "#%08X", s.dayInk));
        } catch (org.json.JSONException ex) {
            return;
        }
        element(c, mDay, s, false, alpha, 0f);
    }

    private static boolean free(java.util.List<LoxyCanvasLayout.Element> all, LoxyCanvasLayout.Element clock, int row) {
        if (row < 0 || row >= LoxyCanvasLayout.ROWS) return false;
        for (LoxyCanvasLayout.Element e : all) {
            if (e != clock && row >= e.row && row < e.row + e.h) return false;
        }
        return true;
    }

    /**
     * Item 317.13: the lock canvas on its way to the AOD's ({@code turn} 0..1). What both have goes from its one place
     * and size to the other; what only one has fades before or after the half.
     */
    public void draw(Canvas c, LoxyCanvasLayout layout, Rect area, State s, float turn) {
        if (turn <= 0.001f || turn >= 0.999f) {
            draw(c, layout, turn < 0.5f ? LoxyCanvasLayout.LOCK : LoxyCanvasLayout.AOD, area, s);
            return;
        }
        final java.util.List<LoxyCanvasLayout.Element> to = layout.canvas(LoxyCanvasLayout.AOD);
        final boolean[] met = new boolean[to.size()];
        for (LoxyCanvasLayout.Element e : layout.canvas(LoxyCanvasLayout.LOCK)) {
            final int i = twin(e, to, met);
            cellRect(e, area, LoxyCanvasLayout.LOCK, mRect);
            if (i < 0) {
                element(c, e, s, false, 1f - 2f * turn, turn);
                continue;
            }
            met[i] = true;
            final LoxyCanvasLayout.Element o = to.get(i);
            cellRect(o, area, LoxyCanvasLayout.AOD, mOther);
            mRect.set(mRect.left + (mOther.left - mRect.left) * turn, mRect.top + (mOther.top - mRect.top) * turn,
                    mRect.right + (mOther.right - mRect.right) * turn,
                    mRect.bottom + (mOther.bottom - mRect.bottom) * turn);
            if (part(o, s)) {
                // one thing on its way, not two that fade into each other
                s.parts.draw(c, turn < 0.5f ? e : o, mRect, s, mix(ink(e, false), ink(o, true), turn), turn);
                continue;
            }
            mOther.set(mRect);
            element(c, e, s, false, 1f - turn, turn);
            mRect.set(mOther);
            element(c, o, s, true, turn, turn);
        }
        day(c, layout, area, s, 1f - 2f * turn);
        for (int i = 0; i < met.length; i++) {
            if (met[i]) continue;
            cellRect(to.get(i), area, LoxyCanvasLayout.AOD, mRect);
            element(c, to.get(i), s, true, 2f * turn - 1f, turn);
        }
    }

    /** Item 399: told where an element of the lock screen is while it goes to the AOD. */
    public interface Place {
        void at(LoxyCanvasLayout.Element e, RectF cells, float alpha);
    }

    /**
     * Where the elements of the lock screen are at {@code turn} (0 lock screen .. 1 AOD), as {@link #draw} draws them;
     * {@code alpha}: how much of what only the lock screen has (its glass) is left there. For what a host lays under them.
     */
    public static void places(LoxyCanvasLayout layout, Rect area, float turn, Place out) {
        final java.util.List<LoxyCanvasLayout.Element> to = layout.canvas(LoxyCanvasLayout.AOD);
        final boolean[] met = new boolean[to.size()];
        final RectF from = new RectF();
        final RectF on = new RectF();
        for (LoxyCanvasLayout.Element e : layout.canvas(LoxyCanvasLayout.LOCK)) {
            cellRect(e, area, LoxyCanvasLayout.LOCK, from);
            final int i = turn <= 0.001f ? -1 : twin(e, to, met);
            if (i < 0) {
                out.at(e, from, Math.max(0f, 1f - 2f * turn) * e.alpha);
                continue;
            }
            met[i] = true;
            cellRect(to.get(i), area, LoxyCanvasLayout.AOD, on);
            from.set(from.left + (on.left - from.left) * turn, from.top + (on.top - from.top) * turn,
                    from.right + (on.right - from.right) * turn, from.bottom + (on.bottom - from.bottom) * turn);
            out.at(e, from, Math.max(0f, 1f - turn) * e.alpha);
        }
    }

    /** The element of {@code to} that is {@code e} on the other canvas; -1 = none. */
    private static int twin(LoxyCanvasLayout.Element e, java.util.List<LoxyCanvasLayout.Element> to, boolean[] met) {
        for (int i = 0; i < to.size(); i++) {
            final LoxyCanvasLayout.Element o = to.get(i);
            if (met[i] || !o.type.equals(e.type)) continue;
            if (LoxyCanvasLayout.TEXT.equals(e.type)
                    && !e.props.optString("text", "").equals(o.props.optString("text", ""))) {
                continue;
            }
            if (LoxyCanvasLayout.PIECE.equals(e.type) && !e.props.optString(LoxyCanvasLayout.WHAT, "")
                    .equals(o.props.optString(LoxyCanvasLayout.WHAT, ""))) {
                continue;
            }
            if (LoxyCanvasLayout.live(e) != LoxyCanvasLayout.live(o)) continue;
            return i;
        }
        return -1;
    }

    private static boolean part(LoxyCanvasLayout.Element e, State s) {
        return s.parts != null && s.parts.draws(e);
    }

    /** The colour of {@code e} with its own transparency in it. */
    private static int ink(LoxyCanvasLayout.Element e, boolean aod) {
        return fade(color(e, aod), e.alpha);
    }

    private static int fade(int color, float by) {
        return (color & 0x00FFFFFF) | Math.round(Color.alpha(color) * Math.max(0f, Math.min(1f, by))) << 24;
    }

    private static int mix(int a, int b, float q) {
        return Color.argb(Math.round(Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * q),
                Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * q),
                Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * q),
                Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * q));
    }

    /** {@code e} in {@link #mRect}. {@code night}: 0 the lock screen .. 1 the AOD. */
    private void element(Canvas c, LoxyCanvasLayout.Element e, State s, boolean aod, float alpha, float night) {
        if (alpha <= 0.004f) return;
        if (part(e, s)) {
            s.parts.draw(c, e, mRect, s, fade(ink(e, aod), alpha), night);
            return;
        }
        switch (e.type) {
            case LoxyCanvasLayout.DATE:
            case LoxyCanvasLayout.LED:
            case LoxyCanvasLayout.TEXT:
            case LoxyCanvasLayout.BATTERY:
                break;
            case LoxyCanvasLayout.SHORTCUT:
                // the lock screen has a real button there; it is drawn only in a picture of the lock screen
                if (s.shortcutIcons == null) return;
                break;
            default:
                // clock, notifications, widget, media, weather: hosted views; the editor marks their place
                if (!s.editor) return;
                break;
        }
        final float past = LoxyCanvasLayout.LED.equals(e.type) && glows(e) ? glowReach(e) + 1 : 1;
        final int save = c.saveLayerAlpha(mRect.left - past, mRect.top - past, mRect.right + past,
                mRect.bottom + past, Math.round(255 * e.alpha * (aod ? 0.85f : 1f) * alpha));
        switch (e.type) {
            case LoxyCanvasLayout.DATE:
                drawDate(c, e, s, aod);
                break;
            case LoxyCanvasLayout.LED:
                drawLed(c, e, s, aod);
                break;
            case LoxyCanvasLayout.TEXT:
                drawText(c, e, s, aod);
                break;
            case LoxyCanvasLayout.SHORTCUT:
                drawShortcut(c, e, s);
                break;
            case LoxyCanvasLayout.BATTERY:
                drawBattery(c, e, s, aod);
                break;
            default:
                drawPlaceholder(c, e, s);
                break;
        }
        c.restoreToCount(save);
    }

    // ------------------------------------------------------------------ elements

    private void drawDate(Canvas c, LoxyCanvasLayout.Element e, State s, boolean aod) {
        String fmt = e.props.optString("format", "d MMMM EEEE");
        String text = new SimpleDateFormat(fmt, Locale.getDefault()).format(new Date(s.now));
        final int weight = e.props.optInt("weight", 500);
        if (s.day != null && !s.day.isEmpty()) {
            // beside the date while both fit at the date's size, under it when they do not
            font(weight);
            mText.setTextSize(mRect.height() * 0.42f);
            final String beside = text + " · " + s.day;
            text = mText.measureText(beside) <= mRect.width() * 0.96f ? beside : text + "\n" + s.day;
        }
        textIn(c, e, text, color(e, aod), weight, 0.42f);
    }

    private void drawText(Canvas c, LoxyCanvasLayout.Element e, State s, boolean aod) {
        String text = e.props.optString("text", "");
        if (text.isEmpty() && s.editor) text = "Metnin";
        textIn(c, e, text, color(e, aod), e.props.optInt("weight", 500), 0.5f);
    }

    /** The user's battery with the measured power behind it while it charges. */
    private void drawBattery(Canvas c, LoxyCanvasLayout.Element e, State s, boolean aod) {
        final int level = s.batteryPct;
        if (level < 0) return;
        final int color = color(e, aod);
        final String watts = s.plugged && s.watts > 0 && e.props.optBoolean("watts", true)
                ? String.format(Locale.getDefault(), "%.1f W", s.watts) : "";
        if (s.batteryArt == null) {
            textIn(c, e, watts.isEmpty() ? "%" + level : "%" + level + "  " + watts, color,
                    e.props.optInt("weight", 500), 0.42f);
            return;
        }
        float h = Math.min(mRect.height() * 0.38f, mRect.width() * 0.22f);
        font(e.props.optInt("weight", 500));
        mText.setTextSize(h * 0.92f);
        final float gap = watts.isEmpty() ? 0 : h * 0.5f;
        final float said = watts.isEmpty() ? 0 : mText.measureText(watts);
        final float cy = mRect.centerY();
        final float body = s.batteryArt.width(h, level, s.plugged);
        final float all = body + gap + said;
        final float x = "start".equals(e.align) ? mRect.left
                : "end".equals(e.align) ? mRect.right - all : mRect.centerX() - all / 2f;
        s.batteryArt.draw(c, x, cy, h, level, s.plugged, color);
        if (watts.isEmpty()) return;
        mText.setColor(color);
        mText.setTextAlign(Paint.Align.LEFT);
        final Paint.FontMetrics fm = mText.getFontMetrics();
        c.drawText(watts, x + body + gap, cy - (fm.ascent + fm.descent) / 2f, mText);
    }

    /** Six-state LED matrix (§6): off + five glow levels, animated frames, crop, shape. */
    private void drawLed(Canvas c, LoxyCanvasLayout.Element e, State s, boolean aod) {
        JSONObject p = e.props;
        int cols = clamp(p.optInt("cols", 10), LoxyLedFrames.MIN_SIZE, LoxyLedFrames.MAX_SIZE);
        int rows = clamp(p.optInt("rows", 10), LoxyLedFrames.MIN_SIZE, LoxyLedFrames.MAX_SIZE);
        JSONArray frames = p.optJSONArray("frames");
        byte[] frame = LoxyLedFrames.empty(cols, rows);
        if (frames != null && frames.length() > 0) {
            int fps = clamp(p.optInt("fps", 4), 1, aod ? 4 : 12);
            long step = s.ledTimeMs * fps / 1000L;
            int index = LOOP_ONCE.equals(p.optString("loop", ""))
                    ? (int) Math.min(step, frames.length() - 1)
                    : (int) (step % frames.length());
            frame = LoxyLedFrames.decode(frames.optString(index), cols * rows);
        }
        int[] crop = e.crop != null ? e.crop : new int[] {0, 0, cols, rows};
        int cl = clamp(crop[0], 0, cols - 1);
        int ct = clamp(crop[1], 0, rows - 1);
        int cr = clamp(crop[2], cl + 1, cols);
        int cb = clamp(crop[3], ct + 1, rows);
        int vw = cr - cl;
        int vh = cb - ct;
        float pitch = Math.min(mRect.width() / vw, mRect.height() / vh);
        if (SCALE_COUNT_GROWS.equals(p.optString("scale", ""))) {
            // Fixed LED size: perCell LEDs per cell, centred; what does not fit is cut by
            // the element's layer.
            float cell = Math.min(mRect.width() / Math.max(1, e.w),
                    mRect.height() / Math.max(1, e.h));
            pitch = cell / clamp(p.optInt("perCell", LEDS_PER_CELL), 1, MAX_LEDS_PER_CELL);
        }
        float ox = mRect.centerX() - pitch * vw / 2f;
        float oy = mRect.centerY() - pitch * vh / 2f;
        float r = pitch * 0.4f;
        int rgb = parseColor(p.optString("color", "#FFFFFF"), Color.WHITE) & 0x00FFFFFF;
        float ghost = (float) p.optDouble("ghost", 0.04);
        final boolean round = "round".equals(p.optString("shape", "round"));
        // The old LED that comes and goes: only while somebody looks, never on the AOD.
        final int[] weak = {-1, -1};
        final float dim = !aod && flickers(e) ? flicker(e, s.ledTimeMs, frame, weak) : 1f;
        if (glows(e)) {
            // light adds up: where two halos meet it is brighter, as behind the diffuser of a real matrix
            final float reach = pitch * GLOW_REACH;
            mGlow.setShader(new RadialGradient(0, 0, reach,
                    new int[] {rgb | 0x52000000, rgb | 0x2E000000, rgb | 0x0F000000, rgb},
                    new float[] {0f, 0.35f, 0.68f, 1f}, Shader.TileMode.CLAMP));
            for (int y = 0; y < vh; y++) {
                for (int x = 0; x < vw; x++) {
                    final int at = (ct + y) * cols + (cl + x);
                    if (frame[at] == LoxyLedFrames.OFF) continue;
                    float a = LoxyLedFrames.alpha(frame[at]) * (aod ? 0.8f : 1f);
                    if (at == weak[0] || at == weak[1]) a *= dim;
                    mGlow.setAlpha(Math.round(255 * a));
                    final int save = c.save();
                    c.translate(ox + (x + 0.5f) * pitch, oy + (y + 0.5f) * pitch);
                    c.drawCircle(0, 0, reach, mGlow);
                    c.restoreToCount(save);
                }
            }
        }
        for (int y = 0; y < vh; y++) {
            for (int x = 0; x < vw; x++) {
                final int at = (ct + y) * cols + (cl + x);
                int level = frame[at];
                float a = level == LoxyLedFrames.OFF ? ghost : LoxyLedFrames.alpha(level);
                if (level != LoxyLedFrames.OFF && dim < 1f && (at == weak[0] || at == weak[1])) {
                    a = Math.max(ghost, a * dim);
                }
                if (a <= 0f) continue;
                if (aod) a *= 0.8f;
                mFill.setColor(rgb | (Math.round(255 * a) << 24));
                float cx = ox + (x + 0.5f) * pitch;
                float cy = oy + (y + 0.5f) * pitch;
                if (round) {
                    c.drawCircle(cx, cy, r, mFill);
                } else {
                    mPath.reset();
                    mDot.set(cx - r, cy - r, cx + r, cy + r);
                    LoxySquircle.addRect(mPath, mDot, r * 0.9f, LoxySquircle.N_ICON);
                    c.drawPath(mPath, mFill);
                }
            }
        }
    }

    /** props.bloom "soft": a lit LED lights the air around it. */
    private static boolean glows(LoxyCanvasLayout.Element e) {
        return "soft".equals(e.props.optString("bloom", "off"));
    }

    /** How far the light of an LED reaches, in LEDs. */
    private static final float GLOW_REACH = 1.9f;

    private float glowReach(LoxyCanvasLayout.Element e) {
        final int cols = clamp(e.props.optInt("cols", 10), LoxyLedFrames.MIN_SIZE, LoxyLedFrames.MAX_SIZE);
        return GLOW_REACH * mRect.width() / (e.crop != null ? Math.max(1, e.crop[2] - e.crop[0]) : cols);
    }

    /** props.flicker (on by default): now and then a lit LED fails for a moment. */
    public static boolean flickers(LoxyCanvasLayout.Element e) {
        return LoxyCanvasLayout.LED.equals(e.type) && !LoxyCanvasLayout.live(e) && e.props.optBoolean("flicker", true);
    }

    /** One failure in each of these. */
    private static final int FLICKER_EVERY_MS = 4600;
    /** What is left of the light from each moment of a failure on; whole again after the last. */
    private static final int[] FLICKER_AT = {0, 60, 130, 220, 270, 380};
    private static final float[] FLICKER_LEFT = {0.35f, 0.85f, 0.12f, 0.7f, 0.25f, 1f};

    /** When the failure of [slot] begins, in ms of the LED time: anywhere in its slot, always the same for the same one. */
    private static long flickerStart(LoxyCanvasLayout.Element e, long slot) {
        return slot * FLICKER_EVERY_MS
                + (mix(e.id.hashCode() * 31L + slot) & 0x7FFFFFFF) % (FLICKER_EVERY_MS - 400);
    }

    private static int mix(long v) {
        v = (v ^ (v >>> 30)) * 0xBF58476D1CE4E5B9L;
        v = (v ^ (v >>> 27)) * 0x94D049BB133111EBL;
        return (int) (v ^ (v >>> 31));
    }

    /** What is left of the light of the failing LEDs ({@code out}: one or two neighbours; -1 = none). */
    private static float flicker(LoxyCanvasLayout.Element e, long time, byte[] frame, int[] out) {
        out[0] = out[1] = -1;
        final long slot = time / FLICKER_EVERY_MS;
        final long t = time - flickerStart(e, slot);
        if (t < 0 || t >= FLICKER_AT[FLICKER_AT.length - 1]) return 1f;
        int lit = 0;
        for (byte b : frame) if (b != LoxyLedFrames.OFF) lit++;
        if (lit == 0) return 1f;
        final int h = mix(slot * 7919L + e.id.hashCode());
        int nth = (h & 0x7FFFFFFF) % lit;
        for (int i = 0; i < frame.length; i++) {
            if (frame[i] == LoxyLedFrames.OFF || nth-- > 0) continue;
            out[0] = i;
            if ((h & 0x3000) == 0 && i + 1 < frame.length) out[1] = i + 1;
            break;
        }
        int k = 0;
        while (k + 1 < FLICKER_AT.length && t >= FLICKER_AT[k + 1]) k++;
        return FLICKER_LEFT[k];
    }

    /** The LED time at which {@link #flicker} next looks different, after {@code time}. */
    public static long nextFlicker(LoxyCanvasLayout.Element e, long time) {
        for (long slot = time / FLICKER_EVERY_MS; ; slot++) {
            final long start = flickerStart(e, slot);
            for (int at : FLICKER_AT) if (start + at > time) return start + at;
        }
    }

    private void drawShortcut(Canvas c, LoxyCanvasLayout.Element e, State s) {
        button(c, mRect.centerX(), mRect.centerY(), Math.min(mRect.width(), mRect.height()) * SHORTCUT_SHARE,
                s.shortcutIcons != null ? s.shortcutIcons.get(e.id) : null, s.shortcutDensity);
    }

    /** A picture of a lock screen button; its icon was made for {@code density}. */
    public void button(Canvas c, float cx, float cy, float size, Drawable icon, float density) {
        mFill.setColor(0x33FFFFFF);
        c.drawCircle(cx, cy, size / 2f, mFill);
        if (icon == null) return;
        // as on the button itself: what the icon asks for of its 48 dp (24 of them for Android's glyphs)
        final float asks = icon.getIntrinsicWidth() / (LoxyShortcutIcon.BUTTON_DP * density);
        final int half = Math.round(size * Math.max(0.3f, Math.min(1f, asks > 0 ? asks : 0.5f)) / 2f);
        icon.setBounds(Math.round(cx) - half, Math.round(cy) - half, Math.round(cx) + half, Math.round(cy) + half);
        icon.draw(c);
    }

    private void drawPlaceholder(Canvas c, LoxyCanvasLayout.Element e, State s) {
        float d = s.density;
        float rad = 22f * d;
        mStroke.setStrokeWidth(1.5f * d);
        mStroke.setColor(0x99FFFFFF);
        mStroke.setPathEffect(new android.graphics.DashPathEffect(
                new float[] {6f * d, 5f * d}, 0f));
        mPath.reset();
        LoxySquircle.addRect(mPath, new RectF(mRect.left + 2 * d, mRect.top + 2 * d,
                mRect.right - 2 * d, mRect.bottom - 2 * d), rad, LoxySquircle.N_ICON);
        c.drawPath(mPath, mStroke);
        mStroke.setPathEffect(null);
        String name;
        switch (e.type) {
            case LoxyCanvasLayout.NOTIFICATIONS:
                drawNotifications(c, e.props.optString("mode", "list"), d);
                return;
            case LoxyCanvasLayout.WIDGET: name = "Widget"; break;
            case LoxyCanvasLayout.MEDIA: name = "Medya"; break;
            case LoxyCanvasLayout.WEATHER: name = "Hava durumu"; break;
            default: return; // the clock draws itself over its cell
        }
        mText.setTypeface(Typeface.create(Typeface.DEFAULT, 500, false));
        mText.setTextAlign(Paint.Align.CENTER);
        mText.setTextSize(14f * d);
        mText.setColor(0xCCFFFFFF);
        c.drawText(name, mRect.centerX(), mRect.centerY() + 5f * d, mText);
    }

    /**
     * The notification area with its look (item 285) as the lock screen has it, from the top of the area down: cards
     * without words, since what will come is not known.
     */
    private void drawNotifications(Canvas c, String mode, float d) {
        final float side = 10f * d;
        final float left = mRect.left + side;
        final float right = mRect.right - side;
        final float top = mRect.top + side;
        final float bottom = mRect.bottom - side;
        final float card = 64f * d;
        final float gap = 6f * d;
        final float pill = 48f * d;
        final float r = 24f * d;
        final RectF b = new RectF();
        switch (mode) {
            case "stack": {
                final float end = Math.min(top + card, bottom - 14f * d);
                c.save();
                for (int i = 0; i < 3; i++) {
                    b.set(left + 13f * d * i, top + 7f * d * i, right - 13f * d * i, end + 7f * d * i);
                    notificationCard(c, b, r, i == 0, d);
                    mPath.reset();
                    mPath.addRoundRect(b, r, r, Path.Direction.CW);
                    c.clipOutPath(mPath);
                }
                c.restore();
                break;
            }
            case "count": {
                mText.setTypeface(Typeface.create(Typeface.DEFAULT, 500, false));
                mText.setTextAlign(Paint.Align.CENTER);
                mText.setTextSize(15f * d);
                mText.setColor(0xE6FFFFFF);
                final float half = mText.measureText("Bildirimler") / 2f + 20f * d;
                b.set(mRect.centerX() - half, top, mRect.centerX() + half, top + pill);
                notificationCard(c, b, pill / 2f, false, d);
                c.drawText("Bildirimler", b.centerX(),
                        b.centerY() - (mText.ascent() + mText.descent()) / 2f, mText);
                break;
            }
            case "icons": {
                final float half = 13f * d + 1.5f * 22f * d;
                b.set(mRect.centerX() - half, top, mRect.centerX() + half, top + pill);
                notificationCard(c, b, pill / 2f, false, d);
                mFill.setColor(0xCCFFFFFF);
                for (int i = -1; i <= 1; i++) {
                    c.drawCircle(b.centerX() + 22f * d * i, b.centerY(), 7f * d, mFill);
                }
                break;
            }
            default: {
                float y = top;
                // at least one, then as many as fit
                do {
                    b.set(left, y, right, Math.min(y + card, Math.max(bottom, top + pill)));
                    notificationCard(c, b, Math.min(r, b.height() / 2f), true, d);
                    y += card + gap;
                } while (y + card <= bottom);
                break;
            }
        }
    }

    private void notificationCard(Canvas c, RectF b, float r, boolean content, float d) {
        mFill.setColor(0x2EFFFFFF);
        c.drawRoundRect(b, r, r, mFill);
        mStroke.setStrokeWidth(Math.max(1f, 0.5f * d));
        mStroke.setColor(0x59FFFFFF);
        c.drawRoundRect(b, r, r, mStroke);
        if (!content || b.height() < 44f * d) return;
        // the app's icon, the title, the text
        final float icon = 16f * d;
        final float x = b.left + 14f * d + icon;
        mFill.setColor(0x66FFFFFF);
        c.drawCircle(x, b.centerY(), icon, mFill);
        final float from = x + icon + 12f * d;
        final float bar = 7f * d;
        mFill.setColor(0x80FFFFFF);
        c.drawRoundRect(from, b.centerY() - bar - 3f * d, from + (b.right - from) * 0.42f, b.centerY() - 3f * d,
                bar / 2f, bar / 2f, mFill);
        mFill.setColor(0x4DFFFFFF);
        c.drawRoundRect(from, b.centerY() + 4f * d, from + (b.right - from) * 0.74f, b.centerY() + 4f * d + bar,
                bar / 2f, bar / 2f, mFill);
    }

    // ------------------------------------------------------------------ helpers

    private void font(int weight) {
        mText.setTypeface(Typeface.create(Typeface.create(LoxyDesign.FONT_FAMILY,
                Typeface.NORMAL), clamp(weight, 100, 900), false));
    }

    /** {@code text} as large as its cells let it be; its own line breaks are kept. */
    private void textIn(Canvas c, LoxyCanvasLayout.Element e, String text, int color,
            int weight, float heightShare) {
        if (text.isEmpty()) return;
        final String[] lines = text.split("\n");
        font(weight);
        mText.setColor(color);
        float size = Math.min(mRect.height() * heightShare, mRect.height() * 0.92f / (lines.length * LINE));
        mText.setTextSize(size);
        float w = 0;
        for (String l : lines) w = Math.max(w, mText.measureText(l));
        if (w > mRect.width() * 0.96f) {
            size *= mRect.width() * 0.96f / w;
            mText.setTextSize(size);
        }
        float x;
        switch (e.align) {
            case "start":
                mText.setTextAlign(Paint.Align.LEFT);
                x = mRect.left;
                break;
            case "end":
                mText.setTextAlign(Paint.Align.RIGHT);
                x = mRect.right;
                break;
            default:
                mText.setTextAlign(Paint.Align.CENTER);
                x = mRect.centerX();
                break;
        }
        Paint.FontMetrics fm = mText.getFontMetrics();
        float y = mRect.centerY() - (fm.ascent + fm.descent) / 2f - (lines.length - 1) * size * LINE / 2f;
        for (String l : lines) {
            c.drawText(l, x, y, mText);
            y += size * LINE;
        }
    }

    /** From one line of a text to the next, in text sizes. */
    private static final float LINE = 1.18f;

    /** The element colour: "#RRGGBB" or white; never the accent by default (madde 34). */
    private static int color(LoxyCanvasLayout.Element e, boolean aod) {
        int col = parseColor(e.props.optString("color", ""), Color.WHITE);
        return aod ? (col & 0x00FFFFFF) | 0xD9000000 : col;
    }

    private static int parseColor(String v, int def) {
        if (v == null || v.isEmpty()) return def;
        try {
            return Color.parseColor(v);
        } catch (IllegalArgumentException e) {
            return def;
        }
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
