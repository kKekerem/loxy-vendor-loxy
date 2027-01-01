/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The lock screen and AOD layout document (LOXY_KILIT_AOD_DUZENLEYICI.md §2, §9.1): two
 * canvases of a 6 x 12 grid, each a list of elements (clock, date, LED matrix, notification
 * area, ...) with a cell position, a size and their own settings. The editor writes it, the
 * lock screen and the AOD draw it; both use this class, so what the editor shows is what the
 * phone shows. Parsing never throws: a broken document becomes the default layout.
 */
public final class LoxyCanvasLayout {
    public static final int VERSION = 1;
    public static final int COLS = 6;
    public static final int ROWS = 12;
    /**
     * The rows elements can have. The last one is Android's on both canvases: its two buttons and the hint between them
     * on the lock screen, the charging line and the fingerprint hint on the AOD.
     */
    public static final int USABLE_ROWS = ROWS - 1;

    public static final String LOCK = "lock";
    public static final String AOD = "aod";

    public static final String CLOCK = "clock";
    public static final String DATE = "date";
    public static final String LED = "led";
    public static final String NOTIFICATIONS = "notifications";
    public static final String WIDGET = "widget";
    public static final String SHORTCUT = "shortcut";
    public static final String BATTERY = "battery";
    public static final String MEDIA = "media";
    public static final String WEATHER = "weather";
    public static final String TEXT = "text";
    /** Item 399: one of the system's own small pieces (battery, weather, steps, the next event ...). */
    public static final String PIECE = "piece";
    /** props of a piece: which one it is (com.loxy.drawing.lock.LockPiece). */
    public static final String WHAT = "what";
    /** props of a matrix: {@link #CAPSULE}, {@link #ROUND} (they show the time and what happens) or {@link #OWN}. */
    public static final String FACE = "face";
    public static final String CAPSULE = "capsule";
    public static final String ROUND = "round";
    /** The user's own drawing, frame after frame. */
    public static final String OWN = "own";

    public static final String SHOW_BOTH = "both";

    /** What a type allows (§3): how many, the smallest size, on which canvas. */
    public static final class Type {
        public final String name;
        public final int maxCount;
        public final int minW;
        public final int minH;
        public final boolean onLock;
        public final boolean onAod;
        /** The lock screen and the AOD draw it; the others are kept in the document but not offered. */
        public final boolean available;

        Type(String name, int maxCount, int minW, int minH, boolean onLock, boolean onAod,
                boolean available) {
            this.name = name;
            this.maxCount = maxCount;
            this.minW = minW;
            this.minH = minH;
            this.onLock = onLock;
            this.onAod = onAod;
            this.available = available;
        }

        public boolean allowedOn(String canvas) {
            return AOD.equals(canvas) ? onAod : onLock;
        }
    }

    public static final Map<String, Type> TYPES;
    static {
        Map<String, Type> t = new LinkedHashMap<>();
        t.put(CLOCK, new Type(CLOCK, 1, 2, 1, true, true, true));
        t.put(DATE, new Type(DATE, 3, 2, 1, true, true, true));
        t.put(LED, new Type(LED, 3, 1, 1, true, true, true));
        t.put(NOTIFICATIONS, new Type(NOTIFICATIONS, 1, 6, 3, true, true, true));
        t.put(SHORTCUT, new Type(SHORTCUT, 4, 1, 1, true, false, true));
        t.put(WIDGET, new Type(WIDGET, 4, 2, 2, true, false, true));
        t.put(BATTERY, new Type(BATTERY, 1, 2, 1, true, true, true));
        t.put(MEDIA, new Type(MEDIA, 1, 6, 2, true, true, false));
        t.put(WEATHER, new Type(WEATHER, 2, 2, 1, true, true, false));
        t.put(TEXT, new Type(TEXT, 3, 2, 1, true, true, true));
        t.put(PIECE, new Type(PIECE, 12, 1, 1, true, true, true));
        TYPES = Collections.unmodifiableMap(t);
    }

    /** One element of a canvas. Mutable: the editor changes it, then validates the canvas. */
    public static final class Element {
        public String id;
        public String type;
        public int col;
        public int row;
        public int w;
        public int h;
        public int z;
        /** Fine offset inside the cell, -0.5..0.5 of a cell (§2). */
        public float nudgeX;
        public float nudgeY;
        /** start | center | end */
        public String align = "center";
        public float alpha = 1f;
        /** LED / widget crop {left, top, right, bottom} in the content's units; null = none. */
        public int[] crop;
        /** The type's own settings (§7), kept as given. */
        public JSONObject props = new JSONObject();

        public Element copy() {
            Element e = new Element();
            e.id = id;
            e.type = type;
            e.col = col;
            e.row = row;
            e.w = w;
            e.h = h;
            e.z = z;
            e.nudgeX = nudgeX;
            e.nudgeY = nudgeY;
            e.align = align;
            e.alpha = alpha;
            e.crop = crop != null ? crop.clone() : null;
            try {
                e.props = new JSONObject(props.toString());
            } catch (JSONException ex) {
                e.props = new JSONObject();
            }
            return e;
        }

        public boolean overlaps(Element o) {
            return col < o.col + o.w && o.col < col + w && row < o.row + o.h && o.row < row + h;
        }

        JSONObject toJson() throws JSONException {
            JSONObject o = new JSONObject();
            o.put("id", id);
            o.put("type", type);
            o.put("col", col);
            o.put("row", row);
            o.put("w", w);
            o.put("h", h);
            o.put("z", z);
            if (nudgeX != 0f || nudgeY != 0f) {
                o.put("nudge", new JSONArray().put(nudgeX).put(nudgeY));
            }
            o.put("align", align);
            o.put("alpha", alpha);
            if (crop != null) {
                o.put("crop", new JSONArray().put(crop[0]).put(crop[1]).put(crop[2])
                        .put(crop[3]));
            }
            o.put("props", props);
            return o;
        }

            static Element fromJson(JSONObject o) {
            Element e = new Element();
            e.id = o.optString("id", "");
            e.type = o.optString("type", "");
            if (e.id.isEmpty() || !TYPES.containsKey(e.type)) return null;
            e.col = o.optInt("col", 0);
            e.row = o.optInt("row", 0);
            e.w = o.optInt("w", 1);
            e.h = o.optInt("h", 1);
            e.z = o.optInt("z", 0);
            JSONArray n = o.optJSONArray("nudge");
            if (n != null && n.length() == 2) {
                e.nudgeX = (float) n.optDouble(0, 0);
                e.nudgeY = (float) n.optDouble(1, 0);
            }
            e.align = o.optString("align", "center");
            e.alpha = (float) o.optDouble("alpha", 1);
            JSONArray c = o.optJSONArray("crop");
            if (c != null && c.length() == 4) {
                e.crop = new int[] {c.optInt(0), c.optInt(1), c.optInt(2), c.optInt(3)};
            }
            JSONObject p = o.optJSONObject("props");
            e.props = p != null ? p : new JSONObject();
            return e;
        }
    }

    private final List<Element> mLock = new ArrayList<>();
    private final List<Element> mAod = new ArrayList<>();
    private int mNextId = 1;

    private LoxyCanvasLayout() {}

    /** The elements of {@code canvas} (LOCK or AOD), drawing order (z, then list order). */
    public List<Element> canvas(String canvas) {
        return AOD.equals(canvas) ? mAod : mLock;
    }

    public Element find(String canvas, String id) {
        for (Element e : canvas(canvas)) {
            if (e.id.equals(id)) return e;
        }
        return null;
    }

    public int count(String canvas, String type) {
        int n = 0;
        for (Element e : canvas(canvas)) {
            if (e.type.equals(type)) n++;
        }
        return n;
    }

    // ------------------------------------------------------------------ document

    /** The document as JSON (§9.1). */
    public String toJson() {
        try {
            JSONObject o = new JSONObject();
            o.put("version", VERSION);
            o.put("grid", new JSONObject().put("cols", COLS).put("rows", ROWS));
            o.put(LOCK, new JSONObject().put("elements", array(mLock)));
            o.put(AOD, new JSONObject().put("elements", array(mAod)));
            return o.toString();
        } catch (JSONException e) {
            return "{}";
        }
    }

    private static JSONArray array(List<Element> list) throws JSONException {
        JSONArray a = new JSONArray();
        for (Element e : list) a.put(e.toJson());
        return a;
    }

    /** Parses a document; null, empty or broken gives {@link #defaults()} (never throws). */
    public static LoxyCanvasLayout parse(String json) {
        if (json == null || json.trim().isEmpty()) return defaults();
        try {
            JSONObject o = new JSONObject(json);
            LoxyCanvasLayout l = new LoxyCanvasLayout();
            l.read(o.optJSONObject(LOCK), l.mLock);
            l.read(o.optJSONObject(AOD), l.mAod);
            l.validate(LOCK);
            l.validate(AOD);
            return l;
        } catch (JSONException e) {
            return defaults();
        }
    }

    private void read(JSONObject canvas, List<Element> into) {
        if (canvas == null) return;
        JSONArray a = canvas.optJSONArray("elements");
        if (a == null) return;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            Element e = o != null ? Element.fromJson(o) : null;
            if (e == null) continue;
            into.add(e);
            mNextId = Math.max(mNextId, numericId(e.id) + 1);
        }
    }

    private static int numericId(String id) {
        try {
            return Integer.parseInt(id.startsWith("e") ? id.substring(1) : id);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * No templates (user, 11 Nov): only Android's own arrangement, a clock and the
     * notifications on the lock screen and a clock on the AOD (§10).
     */
    public static LoxyCanvasLayout defaults() {
        LoxyCanvasLayout l = new LoxyCanvasLayout();
        Element clock = l.newElement(CLOCK, 0, 1, COLS, 3);
        l.mLock.add(clock);
        l.mLock.add(l.newElement(NOTIFICATIONS, 0, 5, COLS, 6));
        Element aodClock = clock.copy();
        aodClock.id = "e" + l.mNextId++;
        aodClock.row = 3;
        l.mAod.add(aodClock);
        return l;
    }

    private Element newElement(String type, int col, int row, int w, int h) {
        Element e = new Element();
        e.id = "e" + mNextId++;
        e.type = type;
        e.col = col;
        e.row = row;
        e.w = w;
        e.h = h;
        return e;
    }

    /** Whether {@code e} is a matrix that shows the time and what happens, not a drawing of the user's. */
    public static boolean live(Element e) {
        if (!LED.equals(e.type)) return false;
        final String face = e.props.optString(FACE, "");
        if (!face.isEmpty()) return !OWN.equals(face);
        // from before item 399: what was drawn stays what was drawn
        final JSONArray frames = e.props.optJSONArray("frames");
        return frames == null || frames.length() == 0;
    }

    // ------------------------------------------------------------------ editing

    /**
     * Adds an element of {@code type} at the first free place of its smallest size (top left
     * first); null when the type is not allowed there, its limit is reached or nothing fits.
     */
    public Element add(String canvas, String type) {
        Type t = TYPES.get(type);
        if (t == null || !t.allowedOn(canvas) || count(canvas, type) >= t.maxCount) return null;
        int w = t.minW;
        int h = t.minH;
        if (CLOCK.equals(type)) {
            w = COLS;
            h = 2;
        } else if (TEXT.equals(type) || DATE.equals(type)) {
            w = 4;
        } else if (LED.equals(type)) {
            // a new matrix is the wide panel; a full canvas gets a small one
            Element wide = firstFree(canvas, type, COLS, 3);
            if (wide == null) wide = firstFree(canvas, type, 3, 3);
            if (wide != null) return wide;
        }
        return firstFree(canvas, type, w, h);
    }

    /** The same for an element that needs {@code w} x {@code h} cells to say what it says. */
    public Element add(String canvas, String type, int w, int h) {
        final Type t = TYPES.get(type);
        if (t == null || !t.allowedOn(canvas) || count(canvas, type) >= t.maxCount) return null;
        return firstFree(canvas, type, clamp(w, t.minW, COLS), Math.max(h, t.minH));
    }

    /** Puts a new element of {@code w} x {@code h} in the first free place; null = there is none. */
    private Element firstFree(String canvas, String type, int w, int h) {
        final int rows = USABLE_ROWS;
        for (int r = 0; r + h <= rows; r++) {
            for (int c = 0; c + w <= COLS; c++) {
                Element e = newElement(type, c, r, w, h);
                if (free(canvas, e, null)) {
                    e.z = topZ(canvas) + 1;
                    canvas(canvas).add(e);
                    return e;
                }
            }
        }
        return null;
    }

    /** A copy of {@code id} next to it (§5 "Çoğalt"); null if the limit or space says no. */
    public Element duplicate(String canvas, String id) {
        Element src = find(canvas, id);
        if (src == null) return null;
        Type t = TYPES.get(src.type);
        if (t == null || count(canvas, src.type) >= t.maxCount) return null;
        Element e = src.copy();
        e.id = "e" + mNextId++;
        e.z = topZ(canvas) + 1;
        int[] spot = nearestFree(canvas, e, e.col, e.row, null);
        if (spot == null) return null;
        e.col = spot[0];
        e.row = spot[1];
        canvas(canvas).add(e);
        return e;
    }

    /** Removes {@code id}; the notification area cannot be removed (§3). */
    public boolean remove(String canvas, String id) {
        Element e = find(canvas, id);
        if (e == null || (NOTIFICATIONS.equals(e.type) && LOCK.equals(canvas))) return false;
        return canvas(canvas).remove(e);
    }

    /**
     * Moves and / or resizes {@code id} to the given cells. Elements in the way move to the
     * nearest free place (like the home screen); if one cannot, nothing changes and false is
     * returned (the editor springs the element back).
     */
    public boolean place(String canvas, String id, int col, int row, int w, int h) {
        Element e = find(canvas, id);
        Type t = e != null ? TYPES.get(e.type) : null;
        if (e == null || t == null) return false;
        final int rows = USABLE_ROWS;
        w = clamp(w, t.minW, COLS);
        h = clamp(h, t.minH, rows);
        col = clamp(col, 0, COLS - w);
        row = clamp(row, 0, rows - h);
        Element want = e.copy();
        want.col = col;
        want.row = row;
        want.w = w;
        want.h = h;
        List<Element> moved = new ArrayList<>();
        List<int[]> spots = new ArrayList<>();
        for (Element o : canvas(canvas)) {
            if (o == e || !o.overlaps(want)) continue;
            int[] spot = nearestFree(canvas, o, o.col, o.row, want);
            if (spot == null) return false;
            moved.add(o);
            spots.add(spot);
        }
        e.col = col;
        e.row = row;
        e.w = w;
        e.h = h;
        for (int i = 0; i < moved.size(); i++) {
            moved.get(i).col = spots.get(i)[0];
            moved.get(i).row = spots.get(i)[1];
        }
        return true;
    }

    /** Brings {@code id} to the front or sends it to the back. */
    public void order(String canvas, String id, boolean front) {
        Element e = find(canvas, id);
        if (e == null) return;
        e.z = front ? topZ(canvas) + 1 : bottomZ(canvas) - 1;
    }

    /**
     * Copies the AOD-safe elements of the lock screen onto the AOD (§5); returns how many
     * were copied.
     */
    public int copyLockToAod() {
        mAod.clear();
        int n = 0;
        for (Element e : mLock) {
            Type t = TYPES.get(e.type);
            if (t == null || !t.onAod) continue;
            Element c = e.copy();
            c.id = "e" + mNextId++;
            mAod.add(c);
            n++;
        }
        validate(AOD);
        return n;
    }

    /**
     * Makes a canvas valid: known and allowed types, counts, sizes inside the grid, no
     * overlap (later elements move to free places, or go), a notification area on the lock
     * screen.
     */
    public void validate(String canvas) {
        List<Element> list = canvas(canvas);
        final int rows = USABLE_ROWS;
        Map<String, Integer> counts = new LinkedHashMap<>();
        List<Element> kept = new ArrayList<>();
        for (Element e : list) {
            Type t = TYPES.get(e.type);
            if (t == null || !t.allowedOn(canvas)) continue;
            int n = counts.getOrDefault(e.type, 0);
            if (n >= t.maxCount) continue;
            e.w = clamp(e.w, t.minW, COLS);
            e.h = clamp(e.h, t.minH, rows);
            e.col = clamp(e.col, 0, COLS - e.w);
            e.row = clamp(e.row, 0, rows - e.h);
            e.nudgeX = Math.max(-0.5f, Math.min(0.5f, e.nudgeX));
            e.nudgeY = Math.max(-0.5f, Math.min(0.5f, e.nudgeY));
            e.alpha = Math.max(0.1f, Math.min(1f, e.alpha));
            boolean clash = false;
            for (Element k : kept) {
                if (k.overlaps(e)) {
                    clash = true;
                    break;
                }
            }
            if (clash) {
                int[] spot = nearestFreeIn(kept, e, e.col, e.row, rows);
                if (spot == null) continue;
                e.col = spot[0];
                e.row = spot[1];
            }
            kept.add(e);
            counts.put(e.type, n + 1);
        }
        list.clear();
        list.addAll(kept);
        if (LOCK.equals(canvas) && count(LOCK, NOTIFICATIONS) == 0) {
            Element n = newElement(NOTIFICATIONS, 0, rows - 4, COLS, 3);
            int[] spot = nearestFreeIn(list, n, n.col, n.row, rows);
            if (spot != null) {
                n.col = spot[0];
                n.row = spot[1];
            }
            list.add(n);
        }
        Collections.sort(list, (a, b) -> Integer.compare(a.z, b.z));
    }

    // ------------------------------------------------------------------ helpers

    private boolean free(String canvas, Element e, Element ignore) {
        for (Element o : canvas(canvas)) {
            if (o.id.equals(e.id) || o == ignore) continue;
            if (o.overlaps(e)) return false;
        }
        return true;
    }

    /**
     * The free cell nearest to {@code (col, row)} where {@code e} fits, avoiding the other
     * elements and {@code reserved}; null if none.
     */
    private int[] nearestFree(String canvas, Element e, int col, int row,
            Element reserved) {
        List<Element> others = new ArrayList<>();
        for (Element o : canvas(canvas)) {
            if (!o.id.equals(e.id) && (reserved == null || !o.id.equals(reserved.id))) {
                others.add(o);
            }
        }
        if (reserved != null) others.add(reserved);
        return nearestFreeIn(others, e, col, row, USABLE_ROWS);
    }

    private static int[] nearestFreeIn(List<Element> others, Element e, int col, int row,
            int rows) {
        int[] best = null;
        int bestD = Integer.MAX_VALUE;
        Element probe = e.copy();
        for (int r = 0; r + e.h <= rows; r++) {
            for (int c = 0; c + e.w <= COLS; c++) {
                probe.col = c;
                probe.row = r;
                boolean ok = true;
                for (Element o : others) {
                    if (o != e && o.overlaps(probe)) {
                        ok = false;
                        break;
                    }
                }
                if (!ok) continue;
                int d = Math.abs(c - col) + Math.abs(r - row) * 2;
                if (d < bestD) {
                    bestD = d;
                    best = new int[] {c, r};
                }
            }
        }
        return best;
    }

    private int topZ(String canvas) {
        int z = 0;
        for (Element e : canvas(canvas)) z = Math.max(z, e.z);
        return z;
    }

    private int bottomZ(String canvas) {
        int z = 0;
        for (Element e : canvas(canvas)) z = Math.min(z, e.z);
        return z;
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
