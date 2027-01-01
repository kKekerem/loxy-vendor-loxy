/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * Items 349.3 and 419: the edge every solid object has. One hairline, as wide as whole pixels are, at the very outside;
 * light falls on it from above, so it is bright along the top and half transparent where no light comes. The same line as
 * on the system's glass ({@link LoxyLine}), so a card and a glass button beside it are cut from the same thing. Never wide,
 * no bevel, no glow, nothing that runs inwards. Its numbers stand in the glass file ({@link LoxyCam#solid}).
 *
 * <p>{@link #draw} for what draws itself, {@link Card} as the background of a view. Glass has this edge already.
 */
public final class LoxyEdge {
    /** A superellipse's corner reaches further along the side than a circle's of the same radius. */
    private static final float REACH = 1.2f;

    /** What one thread draws with: pictures are also made off the main thread. */
    private static final class Pen {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF box = new RectF();
        final RectF row = new RectF();
        final RectF whole = new RectF();
        final Path middle = new Path();
        final Matrix place = new Matrix();
        final float[] at = new float[9];
        /** The line's light on a dark object and on a light one, and the line they were made for. */
        final Shader[] light = new Shader[2];
        LoxyCam.Line of;

        Pen() {
            paint.setStyle(Paint.Style.STROKE);
        }
    }

    private static final ThreadLocal<Pen> PEN = ThreadLocal.withInitial(Pen::new);

    private LoxyEdge() { }

    /** The line follows the glass file for the life of this process. Asking again costs nothing. */
    public static void watch(Context context) {
        LoxyCam.watch(context, null);
    }

    /**
     * The line inside the edge of a rounded box.
     *
     * @param ground the object's colour as the eye sees it
     * @param unit pixels of one dp where the object is drawn
     */
    public static void draw(Canvas c, RectF box, float radius, int ground, float alpha, float unit) {
        final Pen pen = prepare(box, radius, ground, alpha, unit);
        if (pen == null) return;
        final float in = pen.paint.getStrokeWidth() / 2f;
        pen.box.set(box);
        pen.box.inset(in, in);
        final float r = Math.max(0f, Math.min(radius, Math.min(box.width(), box.height()) / 2f) - in);
        c.drawRoundRect(pen.box, r, r, pen.paint);
    }

    /** How far inside the object's outline the middle of the line runs. */
    public static float inset(float unit) {
        return Math.max(1f, LoxyCam.now().solid().px(unit)) / 2f;
    }

    /**
     * The same for an object with another outline: {@code middle} is that outline {@link #inset} smaller on each side;
     * {@code box} and {@code radius} are the object's own and tell where its light falls.
     */
    public static void draw(Canvas c, Path middle, RectF box, float radius, int ground, float alpha, float unit) {
        final Pen pen = prepare(box, radius * REACH, ground, alpha, unit);
        if (pen != null) c.drawPath(middle, pen.paint);
    }

    /**
     * The same for an outline of any form, as app icons have: the line lies inside {@code outline}, which fills {@code box}.
     *
     * @param pixel how long one pixel of the screen is in the canvas's own measure (1 on a canvas that is not scaled)
     */
    public static void along(Canvas c, Path outline, RectF box, int ground, float alpha, float unit, float pixel) {
        final Pen pen = prepare(box, Math.min(box.width(), box.height()) / 2f, ground, alpha, unit);
        if (pen == null) return;
        // twice as wide and cut by the outline: what is left is as wide as the line and lies right at the edge
        pen.paint.setStrokeWidth(pen.paint.getStrokeWidth() * pixel * 2f);
        final int save = c.save();
        c.clipPath(outline);
        c.drawPath(outline, pen.paint);
        c.restoreToCount(save);
    }

    /** What a shader needs to draw the same line (LoxyLine.CODE) on something with that ground: its width in pixels, light,
     * rest and fall. */
    public static float[] numbers(int ground, float unit) {
        final LoxyCam cam = LoxyCam.now();
        final LoxyCam.Line line = cam.solid();
        return new float[] {line.px(unit), line.lit, line.rest(cam.dark(ground)), line.fall};
    }

    /**
     * The line of one row of a card made of rows: the card's own edge only, nothing between its rows.
     *
     * @param first the row has the card's upper corners
     * @param last the row has the card's lower corners
     */
    public static void row(Canvas c, RectF row, float radius, boolean first, boolean last, int ground, float alpha,
            float unit) {
        final Pen pen = PEN.get();
        final float over = radius * 2f + unit;
        pen.row.set(row.left, first ? row.top : row.top - over, row.right, last ? row.bottom : row.bottom + over);
        final float in = inset(unit);
        pen.box.set(pen.row);
        pen.box.inset(in, in);
        pen.middle.rewind();
        LoxySquircle.addRect(pen.middle, pen.box, Math.max(0f, Math.min(radius, pen.box.height() / 2f) - in),
                LoxySquircle.N_CARD);
        final boolean cut = !first || !last;
        final int save = cut ? c.save() : 0;
        if (cut) c.clipRect(row);
        draw(c, pen.middle, pen.row, radius, ground, alpha, unit);
        if (cut) c.restoreToCount(save);
    }

    /** A filled object with its line: what {@link LoxySquircle#draw} draws, finished. Its body is one flat colour. */
    public static void body(Canvas c, RectF r, float radius, Paint fill, float unit) {
        final RectF whole = whole(c, r);
        LoxySquircle.draw(c, whole, radius, fill);
        row(c, whole, radius, true, true, fill.getColor() | 0xFF000000, fill.getAlpha() / 255f, unit);
    }

    /**
     * {@code r} on whole pixels, so that the line along a straight side fills one row of them and is not spread over two.
     * On a canvas that is scaled or turned there are no whole pixels to find.
     */
    private static RectF whole(Canvas c, RectF r) {
        final Pen pen = PEN.get();
        c.getMatrix(pen.place);
        pen.place.getValues(pen.at);
        if (pen.at[Matrix.MSCALE_X] != 1f || pen.at[Matrix.MSCALE_Y] != 1f || pen.at[Matrix.MSKEW_X] != 0f
                || pen.at[Matrix.MSKEW_Y] != 0f || r.width() < 8f || r.height() < 8f) return r;
        final float x = pen.at[Matrix.MTRANS_X];
        final float y = pen.at[Matrix.MTRANS_Y];
        pen.whole.set(Math.round(r.left + x) - x, Math.round(r.top + y) - y, 0f, 0f);
        pen.whole.right = pen.whole.left + Math.round(r.width());
        pen.whole.bottom = pen.whole.top + Math.round(r.height());
        return pen.whole;
    }

    /** The pen with the line's width and light for that object; null where there is no line. */
    private static Pen prepare(RectF box, float radius, int ground, float alpha, float unit) {
        // a see-through object has its whole edge; only one that is hardly there has hardly a line
        final float a = Math.min(1f, alpha * Math.min(1f, Color.alpha(ground) / 64f));
        final LoxyCam cam = LoxyCam.now();
        final LoxyCam.Line line = cam.solid();
        if (line.width <= 0f || a <= 0.004f || box.width() < 2f || box.height() < 2f) return null;
        final Pen pen = PEN.get();
        final float px = Math.max(1f, line.px(unit));
        final Paint p = pen.paint;
        p.setStrokeWidth(px);
        // a small drawing of an object gets a fainter line instead of a thinner one
        p.setAlpha(Math.round(255f * a * Math.min(1f, unit * 0.9f)));
        final Shader s = light(pen, line, cam.dark(ground));
        pen.place.setScale(1f, Math.max(px, Math.min(radius, Math.min(box.width(), box.height()) / 2f)));
        pen.place.postTranslate(0f, box.top);
        s.setLocalMatrix(pen.place);
        p.setShader(s);
        return pen;
    }

    private static Shader light(Pen pen, LoxyCam.Line line, boolean dark) {
        if (pen.of != line) {
            pen.of = line;
            pen.light[0] = pen.light[1] = null;
        }
        final int i = dark ? 0 : 1;
        if (pen.light[i] == null) pen.light[i] = LoxyLine.light(line, dark);
        return pen.light[i];
    }

    /**
     * The line of something that is drawn as a thick stroke and has its own colour laid over the middle: where the line
     * shows, {@code ground} with the line on it, for a shape whose top is the box's. The paint's alpha fades it.
     */
    public static Shader light(RectF box, int ground) {
        final LoxyCam cam = LoxyCam.now();
        return LoxyLine.light(cam.solid(), cam.dark(ground), ground, box.top, Math.min(box.width(), box.height()) / 2f);
    }

    /** A solid object as a view's background: its body, its line and its outline. */
    public static final class Card extends Drawable {
        private final Paint mBody = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mBox = new RectF();
        private final float mUnit;
        private float mRadius;
        private int mColor;
        private int mAlpha = 255;

        /** @param radiusDp the corner, negative = half the short side */
        public Card(Context context, int color, float radiusDp) {
            mUnit = context.getResources().getDisplayMetrics().density;
            mRadius = radiusDp;
            mColor = color;
            watch(context);
        }

        public void setColor(int color) {
            if (color == mColor) return;
            mColor = color;
            invalidateSelf();
        }

        public int getColor() {
            return mColor;
        }

        public void setRadius(float dp) {
            if (dp == mRadius) return;
            mRadius = dp;
            invalidateSelf();
        }

        private float radius() {
            float half = Math.min(getBounds().width(), getBounds().height()) / 2f;
            return mRadius < 0f ? half : Math.min(half, mRadius * mUnit);
        }

        @Override
        public void draw(Canvas c) {
            mBox.set(getBounds());
            if (mBox.isEmpty()) return;
            float r = radius();
            mBody.setColor(mColor);
            mBody.setAlpha(Color.alpha(mColor) * mAlpha / 255);
            body(c, mBox, r, mBody, mUnit);
        }

        @Override
        public void getOutline(Outline outline) {
            Rect b = getBounds();
            outline.setRoundRect(b, radius());
            outline.setAlpha(Color.alpha(mColor) == 255 ? mAlpha / 255f : 0f);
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
        public void setColorFilter(ColorFilter filter) {
            mBody.setColorFilter(filter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
