/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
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
    /** LED props.loop: "loop" (default) starts over, "once" stops on the last frame. */
    public static final String LOOP_ONCE = "once";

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
        public float density = 1f;
        /** Shortcut icons by element id (the caller resolves apps / actions). */
        public java.util.Map<String, Drawable> shortcutIcons;
    }

    private final Paint mText = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private final Path mPath = new Path();

    public LoxyCanvasRenderer() {
        mStroke.setStyle(Paint.Style.STROKE);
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
        boolean aod = LoxyCanvasLayout.AOD.equals(canvas);
        for (LoxyCanvasLayout.Element e : layout.canvas(canvas)) {
            cellRect(e, area, canvas, mRect);
            int save = c.saveLayerAlpha(mRect.left - 1, mRect.top - 1, mRect.right + 1,
                    mRect.bottom + 1, Math.round(255 * e.alpha * (aod ? 0.85f : 1f)));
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
                    // clock, notifications, widget, media, weather: hosted views; the editor
                    // marks their place.
                    if (s.editor) drawPlaceholder(c, e, s);
                    break;
            }
            c.restoreToCount(save);
        }
    }

    // ------------------------------------------------------------------ elements

    private void drawDate(Canvas c, LoxyCanvasLayout.Element e, State s, boolean aod) {
        String fmt = e.props.optString("format", "d MMMM EEEE");
        String text = new SimpleDateFormat(fmt, Locale.getDefault()).format(new Date(s.now));
        textIn(c, e, text, color(e, aod), e.props.optInt("weight", 500), 0.42f);
    }

    private void drawText(Canvas c, LoxyCanvasLayout.Element e, State s, boolean aod) {
        String text = e.props.optString("text", "");
        if (text.isEmpty() && s.editor) text = "Metin";
        textIn(c, e, text, color(e, aod), e.props.optInt("weight", 500), 0.5f);
    }

    private void drawBattery(Canvas c, LoxyCanvasLayout.Element e, State s, boolean aod) {
        StringBuilder b = new StringBuilder();
        if (s.batteryPct >= 0) b.append('%').append(s.batteryPct);
        if (s.plugged && s.watts > 0 && e.props.optBoolean("watts", true)) {
            b.append("  ").append(String.format(Locale.getDefault(), "%.1f W", s.watts));
        }
        if (b.length() == 0 && s.editor) b.append("%100  18 W");
        textIn(c, e, b.toString(), color(e, aod), e.props.optInt("weight", 500), 0.42f);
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
        String shape = p.optString("shape", "round");
        for (int y = 0; y < vh; y++) {
            for (int x = 0; x < vw; x++) {
                int level = frame[(ct + y) * cols + (cl + x)];
                float a = level == LoxyLedFrames.OFF ? ghost : LoxyLedFrames.alpha(level);
                if (a <= 0f) continue;
                if (aod) a *= 0.8f;
                mFill.setColor(rgb | (Math.round(255 * a) << 24));
                float cx = ox + (x + 0.5f) * pitch;
                float cy = oy + (y + 0.5f) * pitch;
                if ("square".equals(shape)) {
                    c.drawRect(cx - r, cy - r, cx + r, cy + r, mFill);
                } else if ("squircle".equals(shape)) {
                    mPath.reset();
                    LoxySquircle.addRect(mPath, new RectF(cx - r, cy - r, cx + r, cy + r),
                            r * 0.9f, LoxySquircle.N_ICON);
                    c.drawPath(mPath, mFill);
                } else {
                    c.drawCircle(cx, cy, r, mFill);
                }
            }
        }
    }

    private void drawShortcut(Canvas c, LoxyCanvasLayout.Element e, State s) {
        float size = Math.min(mRect.width(), mRect.height()) * 0.72f;
        float cx = mRect.centerX();
        float cy = mRect.centerY();
        mFill.setColor(0x33FFFFFF);
        c.drawCircle(cx, cy, size / 2f, mFill);
        Drawable icon = s.shortcutIcons != null ? s.shortcutIcons.get(e.id) : null;
        if (icon != null) {
            int half = Math.round(size * 0.28f);
            icon.setBounds(Math.round(cx) - half, Math.round(cy) - half, Math.round(cx) + half,
                    Math.round(cy) + half);
            icon.draw(c);
        }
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
            case LoxyCanvasLayout.NOTIFICATIONS: name = "Bildirimler"; break;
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

    // ------------------------------------------------------------------ helpers

    private void textIn(Canvas c, LoxyCanvasLayout.Element e, String text, int color,
            int weight, float heightShare) {
        if (text.isEmpty()) return;
        mText.setTypeface(Typeface.create(Typeface.create(LoxyDesign.FONT_FAMILY,
                Typeface.NORMAL), clamp(weight, 100, 900), false));
        mText.setColor(color);
        float size = mRect.height() * heightShare;
        mText.setTextSize(size);
        float w = mText.measureText(text);
        if (w > mRect.width() * 0.96f) {
            size *= mRect.width() * 0.96f / w;
            mText.setTextSize(size);
            w = mText.measureText(text);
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
        float y = mRect.centerY() - (fm.ascent + fm.descent) / 2f;
        c.drawText(text, x, y, mText);
    }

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
