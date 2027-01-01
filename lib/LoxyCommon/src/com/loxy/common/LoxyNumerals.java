/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;

import java.util.HashMap;
import java.util.Locale;
import java.util.function.Function;

/**
 * Item 311 (22 Dec): the clock's ten designs. A design is a set of shapes: every numeral is an outline, so the same
 * numeral can be matt or, when "Cam" is on (item 312), the system glass, and it can roll (item 308). Nothing here has
 * a colour.
 */
public final class LoxyNumerals implements LoxyRollingText.Glyphs {

    /** One design: its name for the user and the numbers it starts with. */
    public static final class Design {
        public final String id;
        public final String name;
        /** Stroke 100..1000 and width 25..151 (100 = the font's own) this design was drawn for. */
        public final int weight;
        public final int width;
        /** Hours over minutes. */
        public final boolean rows;
        /** Whether the width can be changed. */
        public final boolean widens;

        Design(String id, String name, int weight, int width, boolean rows, boolean widens) {
            this.id = id;
            this.name = name;
            this.weight = weight;
            this.width = width;
            this.rows = rows;
            this.widens = widens;
        }
    }

    public static final String SOFT = "yumusak";
    public static final String TALL = "uzun";
    public static final String ROWS = "iki_satir";
    public static final String THIN = "ince";
    public static final String FULL = "dolgun";
    public static final String PAIR = "ikili";
    public static final String STEP = "capraz";
    public static final String RING = "kontur";
    public static final String SERIF = "serif";
    public static final String DOTS = "nokta";

    public static final Design[] DESIGNS = {
            new Design(SOFT, "Yumuşak", 600, 100, false, true),
            new Design(TALL, "Uzun", 640, 50, false, true),
            new Design(ROWS, "İki satır", 740, 104, true, true),
            new Design(THIN, "İnce", 260, 108, false, true),
            new Design(FULL, "Dolgun", 1000, 78, false, true),
            new Design(PAIR, "İkili", 860, 92, false, true),
            new Design(STEP, "Çapraz", 800, 100, true, true),
            new Design(RING, "Kontur", 420, 100, false, true),
            new Design(SERIF, "Serif", 480, 100, false, false),
            new Design(DOTS, "Nokta", 720, 100, false, true),
    };

    public static Design design(String id) {
        for (Design d : DESIGNS) {
            if (d.id.equals(id)) return d;
        }
        return DESIGNS[0];
    }

    /** Where a font family comes from; an app that carries the files itself can set its own. */
    private static volatile Function<String, Typeface> sFonts = f -> Typeface.create(f, Typeface.NORMAL);

    public static void setFonts(Function<String, Typeface> fonts) {
        sFonts = fonts;
    }

    /** Round dots, 5 x 7, the corners left out so that every numeral stays round. */
    private static final String[] DOT = {
            "01110100011000110001100011000101110", "00100011000010000100001000010001110",
            "01110100010000100110010001000011111", "01110100010000100110000011000101110",
            "00010001100101010010111110001000010", "11111100001111000001000011000101110",
            "01110100001000011110100011000101110", "11111000010001000100010000100001000",
            "01110100011000101110100011000101110", "01110100011000101111000010000101110",
    };

    /** Whether the 5 x 7 numeral {@code c} has a dot at column {@code x}, row {@code y}. */
    static boolean dot(char c, int x, int y) {
        final int digit = Character.digit(c, 10);
        return digit >= 0 && DOT[digit].charAt(y * 5 + x) == '1';
    }

    private Design mDesign = DESIGNS[0];
    private int mWeight;
    private int mWidth;
    private float mSize = 100f;
    private String mKey = "";

    private final Paint mMain = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    /** PAIR: the minutes. */
    private final Paint mLight = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint mPen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect mBounds = new Rect();
    private final char[] mOne = new char[1];
    private final HashMap<Character, Path> mWhole = new HashMap<>();
    private String mWholeKey = "";
    private final RectF mTmp = new RectF();
    private final Matrix mM = new Matrix();

    public LoxyNumerals() {
        mPen.setStyle(Paint.Style.STROKE);
        mPen.setStrokeJoin(Paint.Join.ROUND);
        mPen.setStrokeCap(Paint.Cap.ROUND);
    }

    /**
     * The design to draw. {@code weight} 100..1000, {@code width} 25..151; {@code tall} 560..788: how tall the
     * figures stand for their width (700 = as designed; they fill their box, so narrower ones stand taller).
     */
    public void set(Design d, int weight, int width, int tall) {
        final int w = Math.max(100, Math.min(1000, weight));
        final int wide = Math.max(25, Math.min(151, Math.round(width * 700f / Math.max(400, tall))));
        final String key = d.id + "/" + w + "/" + wide;
        if (key.equals(mKey)) return;
        mKey = key;
        mDesign = d;
        mWeight = w;
        mWidth = wide;
        switch (d.id) {
            case SERIF:
                mMain.setTypeface(sFonts.apply(LoxyDesign.CLOCK_SERIF_FAMILY));
                mMain.setFontVariationSettings("'wght' " + Math.min(900, w) + ", 'SOFT' 100, 'WONK' 0, 'opsz' 144");
                mMain.setFontFeatureSettings("lnum");
                break;
            case DOTS:
                break;
            case RING:
                round(mMain, 560, wide);
                break;
            case PAIR:
                round(mMain, w, wide);
                round(mLight, Math.max(120, w - 640), wide);
                break;
            default:
                round(mMain, w, wide);
                break;
        }
        setSize(mSize);
    }

    private static void round(Paint p, int wght, int wdth) {
        p.setTypeface(sFonts.apply(LoxyDesign.CLOCK_FONT_FAMILY));
        p.setFontFeatureSettings(null);
        p.setFontVariationSettings(String.format(Locale.ROOT,
                "'wght' %d, 'wdth' %d, 'ROND' 100, 'opsz' 144", wght, wdth));
    }

    /** Changes exactly when a numeral's shape does (its size apart). */
    public String key() {
        return mKey;
    }

    /** The text size (px) every length below is for. */
    public void setSize(float px) {
        mSize = px;
        mMain.setTextSize(px);
        mLight.setTextSize(px);
        if (!DOTS.equals(mDesign.id)) mMain.getTextBounds("0", 0, 1, mBounds);
    }

    public float size() {
        return mSize;
    }

    // ------------------------------------------------------------------ dots: 7 rows make the figure

    private float dotFigure() {
        return mSize * 0.72f;
    }

    /** Radius of a dot in shares of the pitch. */
    private float dotRadius() {
        return 0.26f + 0.24f * (mWeight / 1000f);
    }

    private float dotPitch() {
        return dotFigure() / (6f + 2f * dotRadius());
    }

    private float dotPitchX() {
        return dotPitch() * Math.max(0.85f, Math.min(1.3f, mWidth / 100f));
    }

    // ------------------------------------------------------------------ LoxyRollingText.Glyphs

    @Override
    public float figure() {
        return DOTS.equals(mDesign.id) ? dotFigure() : mBounds.height();
    }

    @Override
    public float centre() {
        return DOTS.equals(mDesign.id) ? -dotFigure() / 2f : mBounds.exactCenterY();
    }

    private Paint paint(int slot) {
        return PAIR.equals(mDesign.id) && slot <= 1 ? mLight : mMain;
    }

    @Override
    public float width(char c, int slot) {
        if (DOTS.equals(mDesign.id)) return dotPitchX() * (c == ':' ? 2.1f : 5.8f);
        mOne[0] = c;
        return paint(slot).measureText(mOne, 0, 1) - tight();
    }

    @Override
    public void widths(String text, float[] out) {
        final int n = text.length();
        if (DOTS.equals(mDesign.id) || PAIR.equals(mDesign.id)) {
            for (int i = 0; i < n; i++) out[i] = width(text.charAt(i), n - 1 - i);
            return;
        }
        mMain.getTextWidths(text, 0, n, out);
        for (int i = 0; i < n; i++) out[i] -= tight();
    }

    /** The heaviest design stands closer together. */
    private float tight() {
        return FULL.equals(mDesign.id) ? mSize * 0.006f : 0f;
    }

    /** The outline of {@code c} with its left end at {@code x}. {@code slot}: its place counted from the end. */
    @Override
    public void outline(char c, int slot, float x, float baseline, Path out) {
        out.rewind();
        if (DOTS.equals(mDesign.id)) {
            dots(c, x, baseline, out);
            return;
        }
        mOne[0] = c;
        if (RING.equals(mDesign.id)) {
            mPen.setStrokeWidth(mSize * (0.014f + 0.062f * mWeight / 1000f));
            mPen.getFillPath(whole(c), out);
            out.offset(x, baseline);
            return;
        }
        paint(slot).getTextPath(mOne, 0, 1, x, baseline, out);
        if (c == ':') centreColon(baseline, out);
    }

    /**
     * The numeral as one shape, its left end at 0 on the baseline. The strokes of a variable font are shapes that lie
     * over each other; a pen that follows each of them draws the parts inside the numeral too.
     */
    private Path whole(char c) {
        final String key = mKey + mSize;
        if (!key.equals(mWholeKey)) {
            mWholeKey = key;
            mWhole.clear();
        }
        Path p = mWhole.get(c);
        if (p == null) {
            p = new Path();
            mOne[0] = c;
            mMain.getTextPath(mOne, 0, 1, 0f, 0f, p);
            p.op(new Path(), Path.Op.UNION);
            mWhole.put(c, p);
        }
        return p;
    }

    /** The colon stands in the middle of the figures, not on their baseline. */
    private void centreColon(float baseline, Path colon) {
        colon.computeBounds(mTmp, true);
        if (mTmp.isEmpty()) return;
        mM.setTranslate(0f, baseline + centre() - mTmp.centerY());
        colon.transform(mM);
    }

    private void dots(char c, float x, float baseline, Path out) {
        final float py = dotPitch();
        final float px = dotPitchX();
        final float r = dotRadius() * py;
        final float top = baseline - dotFigure() + r;
        if (c == ':') {
            final float cx = x + px * 1.05f;
            out.addCircle(cx, top + 2f * py, r, Path.Direction.CW);
            out.addCircle(cx, top + 4f * py, r, Path.Direction.CW);
            return;
        }
        final int digit = Character.digit(c, 10);
        if (digit < 0) return;
        final float left = x + px * 0.9f;
        for (int i = 0; i < 35; i++) {
            if (DOT[digit].charAt(i) == '1') {
                out.addCircle(left + (i % 5) * px, top + (i / 5) * py, r, Path.Direction.CW);
            }
        }
    }
}
