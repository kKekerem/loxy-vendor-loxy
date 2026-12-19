/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/**
 * Loxy's own glyph set for the system surfaces (items 151 / 154 "ikon, ince detaylar"), drawn as paths on a 24 x 24
 * grid with consistent optical weights: 1.9 unit strokes with round caps for outline glyphs, filled shapes where the
 * reference system uses filled symbols (Control Center states). Not copies of any vendor's symbols; drawn here from
 * geometric primitives. Tinted through {@link #setTint} like any drawable.
 */
public final class LoxyGlyphs extends Drawable {

    public static final int WIFI = 0;
    public static final int BLUETOOTH = 1;
    public static final int AIRPLANE = 2;
    public static final int CELLULAR = 3;
    public static final int MOON = 4;
    public static final int FLASHLIGHT = 5;
    public static final int TIMER = 6;
    public static final int CALCULATOR = 7;
    public static final int CAMERA = 8;
    public static final int RECORD = 9;
    public static final int ROTATION_LOCK = 10;
    public static final int SUN = 11;
    public static final int SUN_SMALL = 12;
    public static final int SPEAKER = 13;
    public static final int SPEAKER_LOUD = 14;
    public static final int PLAY = 15;
    public static final int NEXT = 16;
    public static final int PREVIOUS = 17;
    public static final int PLUS = 18;
    public static final int GEAR = 19;
    public static final int POWER = 20;
    public static final int HOTSPOT = 21;
    public static final int MIRROR = 22;
    public static final int LOCK = 23;
    public static final int BATTERY = 24;
    public static final int BELL = 25;
    public static final int CHECK = 26;
    public static final int CHEVRON = 27;
    public static final int SEARCH = 28;
    public static final int PALETTE = 29;
    public static final int WIDGETS = 30;
    public static final int PAGES = 31;
    public static final int EYEDROPPER = 32;
    public static final int AIRDROP = 33;
    // second set (item 161): interface symbols, drawn in LoxyGlyphsExtra
    public static final int CLOSE = 34;
    public static final int BACK = 35;
    public static final int CHEVRON_DOWN = 36;
    public static final int CHEVRON_UP = 37;
    public static final int UP_DOWN = 38;
    public static final int MORE = 39;
    public static final int SHARE = 40;
    public static final int INFO = 41;
    public static final int MINUS = 42;
    public static final int TRASH = 43;
    public static final int COMPOSE = 44;
    public static final int FILTER = 45;
    public static final int UNDO = 46;
    public static final int REDO = 47;
    public static final int STAR = 48;
    public static final int STAR_FILL = 49;
    public static final int HEART = 50;
    public static final int FOLDER = 51;
    public static final int CALENDAR = 52;
    public static final int CLOCK = 53;
    public static final int PERSON = 54;
    public static final int MIC = 55;
    public static final int ARROW_UP = 56;
    public static final int LIST = 57;
    public static final int PIN = 58;
    public static final int BOOKMARK = 59;
    public static final int COPY = 60;
    public static final int LINK = 61;
    public static final int LOCATION = 62;
    public static final int HOME = 63;
    public static final int PHOTO = 64;
    public static final int DOWNLOAD = 65;
    public static final int REFRESH = 66;
    public static final int FLAG = 67;
    public static final int ARCHIVE = 68;
    public static final int MAIL = 69;
    public static final int MESSAGE = 70;
    public static final int PHONE = 71;
    public static final int PAUSE = 72;
    public static final int BELL_SLASH = 73;
    public static final int EYE = 74;
    public static final int EYE_SLASH = 75;
    public static final int PENCIL = 76;
    public static final int SCAN = 77;
    public static final int GRID = 78;
    public static final int ELLIPSIS_CIRCLE = 79;
    public static final int FILTER_CIRCLE = 80;
    public static final int CHECK_CIRCLE = 81;
    public static final int XMARK_CIRCLE = 82;
    public static final int PLUS_CIRCLE = 83;
    public static final int MINUS_CIRCLE = 84;
    public static final int WARNING = 85;
    public static final int QUESTION = 86;
    public static final int LIGHTBULB = 87;
    public static final int MUSIC = 88;
    public static final int GLOBE = 89;
    public static final int KEYBOARD = 90;
    public static final int SLIDERS = 91;
    public static final int TAG = 92;
    public static final int TEXT_FORMAT = 93;
    public static final int SQUARE_DASHED = 94;
    public static final int SIDEBAR = 95;
    public static final int WAVEFORM = 96;
    /** Speaker without waves (quiet end of a volume slider). */
    public static final int SPEAKER_0 = 97;
    /** Number of glyph ids. */
    public static final int COUNT = 98;

    private final int mType;
    private final Paint mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mPath = new Path();
    private final RectF mOval = new RectF();
    private int mColor = 0xFF000000;
    private int mAlpha = 255;
    private float mWeight = 1.9f;

    /** Stroke weight on the 24-unit grid (1.9 regular; 2.4 semibold, as Control Center symbols). */
    public LoxyGlyphs setWeight(float weight) {
        mWeight = weight;
        invalidateSelf();
        return this;
    }

    public LoxyGlyphs(int type) {
        mType = type;
        mStroke.setStyle(Paint.Style.STROKE);
        mStroke.setStrokeCap(Paint.Cap.ROUND);
        mStroke.setStrokeJoin(Paint.Join.ROUND);
        mFill.setStyle(Paint.Style.FILL);
    }

    public static LoxyGlyphs of(int type) {
        return new LoxyGlyphs(type);
    }

    @Override
    public void setTint(int tintColor) {
        mColor = tintColor;
        invalidateSelf();
    }

    @Override
    public void draw(Canvas c) {
        if (getBounds().isEmpty()) return;
        float s = Math.min(getBounds().width(), getBounds().height()) / 24f;
        int save = c.save();
        c.translate(getBounds().exactCenterX() - 12f * s, getBounds().exactCenterY() - 12f * s);
        c.scale(s, s);
        int a = Math.round(((mColor >>> 24) / 255f) * mAlpha);
        int rgb = mColor & 0x00FFFFFF;
        mStroke.setColor(rgb | (a << 24));
        mFill.setColor(rgb | (a << 24));
        mStroke.setStrokeWidth(mWeight);
        drawGlyph(c);
        c.restoreToCount(save);
    }

    private void arc(Canvas c, float cx, float cy, float r, float start, float sweep) {
        mOval.set(cx - r, cy - r, cx + r, cy + r);
        c.drawArc(mOval, start, sweep, false, mStroke);
    }

    private void roundRect(Canvas c, float l, float t, float r, float b, float rad, Paint p) {
        mOval.set(l, t, r, b);
        LoxySquircle.draw(c, mOval, rad, p);
    }

    private void drawGlyph(Canvas c) {
        Path p = mPath;
        p.reset();
        switch (mType) {
            case WIFI:
                arc(c, 12f, 19f, 13f, -135f, 90f);
                arc(c, 12f, 19f, 8.5f, -135f, 90f);
                arc(c, 12f, 19f, 4f, -135f, 90f);
                c.drawCircle(12f, 19f, 1.6f, mFill);
                break;
            case BLUETOOTH:
                p.moveTo(7f, 7.5f);
                p.lineTo(16.5f, 15.5f);
                p.lineTo(12f, 19.5f);
                p.lineTo(12f, 4.5f);
                p.lineTo(16.5f, 8.5f);
                p.lineTo(7f, 16.5f);
                c.drawPath(p, mStroke);
                break;
            case AIRPLANE:
                p.moveTo(12f, 2.5f);
                p.cubicTo(13.1f, 2.5f, 13.4f, 4.2f, 13.4f, 5.5f);
                p.lineTo(13.4f, 9.6f);
                p.lineTo(21f, 14f);
                p.lineTo(21f, 16f);
                p.lineTo(13.4f, 13.6f);
                p.lineTo(13.4f, 18.2f);
                p.lineTo(16f, 20f);
                p.lineTo(16f, 21.5f);
                p.lineTo(12f, 20.4f);
                p.lineTo(8f, 21.5f);
                p.lineTo(8f, 20f);
                p.lineTo(10.6f, 18.2f);
                p.lineTo(10.6f, 13.6f);
                p.lineTo(3f, 16f);
                p.lineTo(3f, 14f);
                p.lineTo(10.6f, 9.6f);
                p.lineTo(10.6f, 5.5f);
                p.cubicTo(10.6f, 4.2f, 10.9f, 2.5f, 12f, 2.5f);
                p.close();
                c.drawPath(p, mFill);
                break;
            case CELLULAR:
                roundRect(c, 3.5f, 15f, 6.5f, 20f, 1f, mFill);
                roundRect(c, 8.5f, 12f, 11.5f, 20f, 1f, mFill);
                roundRect(c, 13.5f, 8.5f, 16.5f, 20f, 1f, mFill);
                roundRect(c, 18.5f, 4.5f, 21.5f, 20f, 1f, mFill);
                break;
            case MOON:
                p.addCircle(12f, 12f, 8.5f, Path.Direction.CW);
                Path cut = new Path();
                cut.addCircle(16.5f, 8f, 7.2f, Path.Direction.CW);
                p.op(cut, Path.Op.DIFFERENCE);
                c.drawPath(p, mFill);
                break;
            case FLASHLIGHT:
                p.moveTo(7.5f, 3f);
                p.lineTo(16.5f, 3f);
                p.lineTo(16.5f, 6.5f);
                p.lineTo(14.5f, 10f);
                p.lineTo(14.5f, 20f);
                p.cubicTo(14.5f, 20.8f, 13.8f, 21.5f, 13f, 21.5f);
                p.lineTo(11f, 21.5f);
                p.cubicTo(10.2f, 21.5f, 9.5f, 20.8f, 9.5f, 20f);
                p.lineTo(9.5f, 10f);
                p.lineTo(7.5f, 6.5f);
                p.close();
                c.drawPath(p, mStroke);
                c.drawCircle(12f, 13.5f, 1.3f, mFill);
                break;
            case TIMER:
                c.drawCircle(12f, 13f, 8f, mStroke);
                c.drawLine(12f, 13f, 12f, 8.5f, mStroke);
                c.drawLine(10f, 2.8f, 14f, 2.8f, mStroke);
                c.drawLine(18.3f, 6.2f, 19.6f, 4.9f, mStroke);
                break;
            case CALCULATOR:
                roundRect(c, 5f, 2.5f, 19f, 21.5f, 3f, mStroke);
                roundRect(c, 7.5f, 5f, 16.5f, 8.5f, 1f, mFill);
                for (int r = 0; r < 3; r++) {
                    for (int col = 0; col < 3; col++) {
                        c.drawCircle(8.5f + col * 3.5f, 11.5f + r * 3.3f, 1.05f, mFill);
                    }
                }
                break;
            case CAMERA:
                p.moveTo(3f, 8f);
                p.cubicTo(3f, 7f, 3.8f, 6.3f, 4.8f, 6.3f);
                p.lineTo(7.5f, 6.3f);
                p.lineTo(9.2f, 4f);
                p.lineTo(14.8f, 4f);
                p.lineTo(16.5f, 6.3f);
                p.lineTo(19.2f, 6.3f);
                p.cubicTo(20.2f, 6.3f, 21f, 7f, 21f, 8f);
                p.lineTo(21f, 18f);
                p.cubicTo(21f, 19f, 20.2f, 19.8f, 19.2f, 19.8f);
                p.lineTo(4.8f, 19.8f);
                p.cubicTo(3.8f, 19.8f, 3f, 19f, 3f, 18f);
                p.close();
                c.drawPath(p, mStroke);
                c.drawCircle(12f, 12.8f, 3.6f, mStroke);
                break;
            case RECORD:
                c.drawCircle(12f, 12f, 8.8f, mStroke);
                c.drawCircle(12f, 12f, 5f, mFill);
                break;
            case ROTATION_LOCK:
                arc(c, 12f, 12f, 8.5f, -60f, 300f);
                p.moveTo(16.8f, 2.6f);
                p.lineTo(16.6f, 5.2f);
                p.lineTo(19.2f, 5.4f);
                c.drawPath(p, mStroke);
                roundRect(c, 9f, 11f, 15f, 16f, 1.2f, mFill);
                arc(c, 12f, 11f, 2f, 180f, 180f);
                break;
            case SUN:
            case SUN_SMALL: {
                boolean small = mType == SUN_SMALL;
                float r = small ? 3.2f : 4.2f;
                c.drawCircle(12f, 12f, r, mFill);
                float in = small ? 5.4f : 6.6f;
                float out = small ? 7.2f : 9.4f;
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI / 4 * i;
                    float cx = (float) Math.cos(a);
                    float sy = (float) Math.sin(a);
                    c.drawLine(12f + cx * in, 12f + sy * in, 12f + cx * out, 12f + sy * out, mStroke);
                }
                break;
            }
            case SPEAKER:
            case SPEAKER_LOUD: {
                // speaker: a small rounded box and a cone with softened corners (filled and stroked with round
                // joins), then waves of growing radius with round caps, centred on the cone's mouth
                boolean loud = mType == SPEAKER_LOUD;
                float sx = loud ? -1.2f : 0.6f;
                p.moveTo(2.6f + sx, 9.6f);
                p.cubicTo(2.6f + sx, 9.0f, 3.0f + sx, 8.6f, 3.6f + sx, 8.6f);
                p.lineTo(6.4f + sx, 8.6f);
                p.lineTo(10.6f + sx, 5.0f);
                p.cubicTo(11.2f + sx, 4.5f, 12.1f + sx, 4.9f, 12.1f + sx, 5.7f);
                p.lineTo(12.1f + sx, 18.3f);
                p.cubicTo(12.1f + sx, 19.1f, 11.2f + sx, 19.5f, 10.6f + sx, 19.0f);
                p.lineTo(6.4f + sx, 15.4f);
                p.lineTo(3.6f + sx, 15.4f);
                p.cubicTo(3.0f + sx, 15.4f, 2.6f + sx, 15.0f, 2.6f + sx, 14.4f);
                p.close();
                c.drawPath(p, mFill);
                float mx = 12.6f + sx;
                arc(c, mx, 12f, 3.3f, -50f, 100f);
                arc(c, mx, 12f, 6.4f, -50f, 100f);
                if (loud) arc(c, mx, 12f, 9.5f, -50f, 100f);
                break;
            }
            case PLAY:
                p.moveTo(7f, 4.5f);
                p.lineTo(19f, 12f);
                p.lineTo(7f, 19.5f);
                p.close();
                c.drawPath(p, mFill);
                break;
            case NEXT:
            case PREVIOUS: {
                if (mType == PREVIOUS) {
                    c.scale(-1f, 1f, 12f, 12f);
                }
                p.moveTo(3f, 6f);
                p.lineTo(11.5f, 12f);
                p.lineTo(3f, 18f);
                p.close();
                p.moveTo(11.5f, 6f);
                p.lineTo(20f, 12f);
                p.lineTo(11.5f, 18f);
                p.close();
                c.drawPath(p, mFill);
                break;
            }
            case PLUS:
                c.drawLine(12f, 5f, 12f, 19f, mStroke);
                c.drawLine(5f, 12f, 19f, 12f, mStroke);
                break;
            case GEAR: {
                for (int i = 0; i < 8; i++) {
                    c.save();
                    c.rotate(45f * i, 12f, 12f);
                    roundRect(c, 10.6f, 2.6f, 13.4f, 6.5f, 0.8f, mFill);
                    c.restore();
                }
                c.drawCircle(12f, 12f, 6.6f, mStroke);
                c.drawCircle(12f, 12f, 2.4f, mStroke);
                break;
            }
            case POWER:
                arc(c, 12f, 13f, 7.8f, -55f, 290f);
                c.drawLine(12f, 3f, 12f, 11f, mStroke);
                break;
            case HOTSPOT:
                c.drawCircle(12f, 12f, 2f, mFill);
                arc(c, 12f, 12f, 5.5f, -40f, 80f);
                arc(c, 12f, 12f, 5.5f, 140f, 80f);
                arc(c, 12f, 12f, 9f, -40f, 80f);
                arc(c, 12f, 12f, 9f, 140f, 80f);
                break;
            case MIRROR:
                roundRect(c, 3f, 4.5f, 21f, 16f, 2f, mStroke);
                p.moveTo(8f, 20.5f);
                p.lineTo(12f, 16.5f);
                p.lineTo(16f, 20.5f);
                p.close();
                c.drawPath(p, mFill);
                break;
            case LOCK:
                roundRect(c, 5.5f, 10.5f, 18.5f, 20.5f, 2.2f, mFill);
                arc(c, 12f, 10.5f, 4f, 180f, 180f);
                c.drawLine(8f, 10.5f, 8f, 11f, mStroke);
                c.drawLine(16f, 10.5f, 16f, 11f, mStroke);
                break;
            case BATTERY:
                roundRect(c, 2.5f, 7.5f, 19.5f, 16.5f, 2.6f, mStroke);
                roundRect(c, 4.6f, 9.6f, 13.5f, 14.4f, 1.2f, mFill);
                roundRect(c, 20.5f, 10.2f, 22f, 13.8f, 0.7f, mFill);
                break;
            case BELL:
                p.moveTo(6f, 16.5f);
                p.lineTo(6f, 11f);
                p.cubicTo(6f, 7.4f, 8.6f, 4.8f, 12f, 4.8f);
                p.cubicTo(15.4f, 4.8f, 18f, 7.4f, 18f, 11f);
                p.lineTo(18f, 16.5f);
                p.lineTo(19.5f, 18f);
                p.lineTo(4.5f, 18f);
                p.close();
                c.drawPath(p, mFill);
                c.drawCircle(12f, 20.2f, 1.6f, mFill);
                break;
            case CHECK:
                p.moveTo(5f, 12.5f);
                p.lineTo(10f, 17.2f);
                p.lineTo(19f, 7f);
                c.drawPath(p, mStroke);
                break;
            case CHEVRON:
                p.moveTo(9f, 5.5f);
                p.lineTo(15.5f, 12f);
                p.lineTo(9f, 18.5f);
                c.drawPath(p, mStroke);
                break;
            case SEARCH:
                c.drawCircle(10.5f, 10.5f, 6.2f, mStroke);
                c.drawLine(15.2f, 15.2f, 20f, 20f, mStroke);
                break;
            case PALETTE: {
                p.moveTo(12f, 3f);
                p.cubicTo(6.5f, 3f, 3f, 7f, 3f, 12f);
                p.cubicTo(3f, 17f, 7f, 21f, 11.5f, 21f);
                p.cubicTo(13f, 21f, 13.5f, 20f, 13.2f, 18.8f);
                p.cubicTo(12.8f, 17.4f, 13.7f, 16f, 15.2f, 16f);
                p.lineTo(17f, 16f);
                p.cubicTo(19.3f, 16f, 21f, 14.3f, 21f, 12f);
                p.cubicTo(21f, 7f, 17f, 3f, 12f, 3f);
                p.close();
                c.drawPath(p, mStroke);
                c.drawCircle(8f, 11f, 1.3f, mFill);
                c.drawCircle(10.5f, 7.3f, 1.3f, mFill);
                c.drawCircle(15f, 7.6f, 1.3f, mFill);
                c.drawCircle(17.2f, 11.4f, 1.3f, mFill);
                break;
            }
            case WIDGETS:
                roundRect(c, 3.5f, 3.5f, 10.5f, 10.5f, 2.2f, mStroke);
                roundRect(c, 13.5f, 3.5f, 20.5f, 10.5f, 2.2f, mStroke);
                roundRect(c, 3.5f, 13.5f, 20.5f, 20.5f, 2.2f, mStroke);
                break;
            case PAGES:
                roundRect(c, 6f, 3f, 18f, 21f, 2.5f, mStroke);
                c.drawCircle(10f, 17.5f, 0.9f, mFill);
                c.drawCircle(12f, 17.5f, 0.9f, mFill);
                c.drawCircle(14f, 17.5f, 0.9f, mFill);
                break;
            case EYEDROPPER:
                p.moveTo(15.5f, 3.8f);
                p.cubicTo(16.6f, 2.7f, 18.4f, 2.7f, 19.5f, 3.8f);
                p.lineTo(20.2f, 4.5f);
                p.cubicTo(21.3f, 5.6f, 21.3f, 7.4f, 20.2f, 8.5f);
                p.lineTo(17.6f, 11.1f);
                p.lineTo(12.9f, 6.4f);
                p.close();
                c.drawPath(p, mFill);
                p.reset();
                p.moveTo(13.9f, 9.6f);
                p.lineTo(6.2f, 17.3f);
                p.lineTo(5f, 20.2f);
                p.lineTo(7.9f, 19f);
                p.lineTo(15.6f, 11.3f);
                c.drawPath(p, mStroke);
                break;
            case AIRDROP:
                c.drawCircle(12f, 16f, 1.7f, mFill);
                arc(c, 12f, 16f, 5f, 200f, 140f);
                arc(c, 12f, 16f, 9f, 205f, 130f);
                break;
            default:
                if (!LoxyGlyphsExtra.draw(mType, c, mStroke, mFill, p, mOval)) c.drawCircle(12f, 12f, 4f, mFill);
                break;
        }
    }

    @Override
    public void setAlpha(int alpha) {
        mAlpha = alpha;
        invalidateSelf();
    }

    @Override
    public int getAlpha() {
        return mAlpha;
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        mStroke.setColorFilter(colorFilter);
        mFill.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    @Override
    public int getIntrinsicWidth() {
        return -1;
    }

    @Override
    public int getIntrinsicHeight() {
        return -1;
    }
}
