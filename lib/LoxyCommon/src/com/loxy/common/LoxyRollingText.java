/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;

/**
 * Item 308 (22 Dec, "macOS lock screen: the numbers go up"): a short text whose changed characters roll. The old
 * character leaves upwards, the new one comes from below into its place; characters that stay the same never move.
 * When several change at once (09:59 to 10:00) the wave runs from the last one to the first, as a counter carries.
 *
 * <p>Every character follows one spring, solved exactly from the time it started, so a late frame lands where it
 * belongs. No blur: position, size and opacity only. At rest the text is drawn as one run, exactly as before.
 *
 * <p>The host calls {@link #setText} when the text changes, {@link #draw} (or {@link #pieces}) on every frame and
 * asks for another frame while {@link #isRolling}.
 */
public final class LoxyRollingText {

    /** One character of the current frame. */
    public interface Sink {
        /**
         * {@code c} belongs at ({@code x}, baseline); it is drawn scaled by {@code scale} around
         * ({@code cx}, {@code cy}) and moved by ({@code dx}, {@code dy}). {@code id}: {@link #STILL} for a
         * character that does not roll, else one number for each character rolling out or in. {@code slot}: its
         * place counted from the end of the text.
         */
        void piece(char c, int slot, int id, float x, float cx, float cy, float dx, float dy, float scale, float alpha);
    }

    /** Where the characters' measures come from; places ({@code slot}) are counted from the end of the text. */
    public interface Glyphs {
        /** Height of a figure (px). */
        float figure();

        /** Middle of a figure against the baseline (px, negative = above it). */
        float centre();

        float width(char c, int slot);

        /** The advances of {@code text}'s characters, kerning included. */
        void widths(String text, float[] out);

        void outline(char c, int slot, float x, float baseline, android.graphics.Path out);
    }

    /** Characters drawn with a plain text paint. */
    public static final class TextGlyphs implements Glyphs {
        private Paint mP;
        private final Rect mBounds = new Rect();
        private final char[] mOne = new char[1];

        public TextGlyphs of(Paint p) {
            mP = p;
            p.getTextBounds("0", 0, 1, mBounds);
            return this;
        }

        @Override
        public float figure() {
            return mBounds.height();
        }

        @Override
        public float centre() {
            return mBounds.exactCenterY();
        }

        @Override
        public float width(char c, int slot) {
            mOne[0] = c;
            return mP.measureText(mOne, 0, 1);
        }

        @Override
        public void widths(String text, float[] out) {
            mP.getTextWidths(text, 0, text.length(), out);
        }

        @Override
        public void outline(char c, int slot, float x, float baseline, android.graphics.Path out) {
            mOne[0] = c;
            mP.getTextPath(mOne, 0, 1, x, baseline, out);
        }
    }

    /** {@link Sink}: this character does not roll. */
    public static final int STILL = -1;
    /** Every {@link Sink} id is below this. */
    public static final int IDS = 24;

    /** Response (s) and damping ratio of the roll: quick, with a small settling overshoot. */
    private static final float RESPONSE = 0.52f;
    private static final float DAMPING = 0.78f;
    /** Delay from one changed character to the next one on its left. */
    private static final long STAGGER_NS = 45_000_000L;
    /** The way a character travels, as a share of the figure height. */
    private static final float TRAVEL = 0.80f;
    /** Its size at the far end of the way. */
    private static final float FAR_SCALE = 0.50f;
    /** After this long the spring is within a thousandth of its rest. */
    private static final float END_S = 0.75f;

    private static final int MAX = 12;

    private String mText = "";
    // Per place, counted from the END of the text: the hours may gain or lose a digit on the left.
    private final char[] mFrom = new char[MAX];
    private final long[] mStart = new long[MAX];
    private final boolean[] mRolling = new boolean[MAX];
    private int mOldLength;
    /** The right end of the old text against the new one's (px): the whole line glides that way. */
    private float mShift;
    private long mShiftStart;
    private boolean mAny;
    private int mStillTail;
    private float mSpeed = 1f;

    private final TextGlyphs mTextGlyphs = new TextGlyphs();
    private final float[] mWidths = new float[MAX];

    /** 1 = as designed; 2 = twice as fast. */
    public void setSpeed(float speed) {
        mSpeed = Math.max(0.25f, Math.min(4f, speed));
    }

    /** The last {@code chars} characters change without rolling (running seconds). */
    public void setStillTail(int chars) {
        mStillTail = Math.max(0, chars);
    }

    public String text() {
        return mText;
    }

    public boolean isRolling() {
        return mAny;
    }

    /** Ends every roll at once (the screen is dozing, the view went away). */
    public void finish() {
        for (int i = 0; i < MAX; i++) mRolling[i] = false;
        mShift = 0f;
        mAny = false;
    }

    /** Starts the roll in progress again from its beginning (what draws it was not ready yet). */
    public void holdAtStart(long nowNanos) {
        if (!mAny) return;
        int order = 0;
        for (int s = 0; s < MAX; s++) {
            if (mRolling[s]) mStart[s] = nowNanos + STAGGER_NS * order++;
        }
        mShiftStart = nowNanos;
    }

    /**
     * Right after {@link #setText} returned true: the old text's right end was {@code dx} px to the right of the
     * new one's (another width, centred). Characters that stay glide to their new places instead of jumping.
     */
    public void shiftFrom(float dx, long nowNanos) {
        if (!mAny || Math.abs(dx) < 0.25f) return;
        mShift = dx;
        mShiftStart = nowNanos;
    }

    /** Returns true when the text is new. {@code animate} false: it simply changes. */
    public boolean setText(String text, boolean animate, long nowNanos) {
        if (text.equals(mText)) return false;
        final String old = mText;
        mText = text;
        if (!animate || old.isEmpty() || text.length() > MAX || old.length() > MAX) {
            finish();
            return true;
        }
        mShift = 0f;
        mOldLength = old.length();
        int order = 0;
        final int n = Math.max(old.length(), text.length());
        for (int s = 0; s < n; s++) {
            final char a = fromEnd(old, s);
            final char b = fromEnd(text, s);
            if (a == b) continue; // stays, or goes on rolling towards the same character
            if (s < mStillTail) {
                mRolling[s] = false;
                continue;
            }
            mFrom[s] = a;
            mStart[s] = nowNanos + STAGGER_NS * order++;
            mRolling[s] = true;
            mAny = true;
        }
        for (int s = n; s < MAX; s++) mRolling[s] = false;
        return true;
    }

    private static char fromEnd(String t, int s) {
        final int i = t.length() - 1 - s;
        return i >= 0 ? t.charAt(i) : 0;
    }

    /** 0 at the start, 1 at rest; passes 1 a little before it settles. */
    private float progress(long start, long now) {
        final float t = (now - start) / 1e9f * mSpeed;
        if (t <= 0f) return 0f;
        if (t >= END_S) return 1f;
        final double w = 2.0 * Math.PI / RESPONSE;
        final double wd = w * Math.sqrt(1.0 - DAMPING * DAMPING);
        final double e = Math.exp(-DAMPING * w * t);
        return (float) (1.0 - e * (Math.cos(wd * t) + DAMPING * w / wd * Math.sin(wd * t)));
    }

    private boolean over(long start, long now) {
        return now - start > (long) (END_S * 1e9f / mSpeed);
    }

    /** Gives every character of this frame to {@code sink}. {@code x}: the left end of the text at rest. */
    public void pieces(Glyphs p, float x, float baseline, long now, Sink sink) {
        run(p, x, baseline, now, sink, false);
    }

    /** Every character that takes part in the roll, at its place at rest (to prepare their shapes). */
    public void cast(Glyphs p, float x, float baseline, Sink sink) {
        run(p, x, baseline, 0L, sink, true);
    }

    private void run(Glyphs p, float x, float baseline, long now, Sink sink, boolean cast) {
        final String text = mText;
        final int len = text.length();
        final float figure = p.figure();
        final float cy = baseline + p.centre();
        float right = x;
        if (len <= MAX) {
            p.widths(text, mWidths);
            for (int i = 0; i < len; i++) right += mWidths[i];
        }
        float dx = 0f;
        boolean any = false;
        if (mShift != 0f && !cast) {
            if (over(mShiftStart, now)) {
                mShift = 0f;
            } else {
                dx = mShift * (1f - progress(mShiftStart, now));
                any = true;
            }
        }
        final float way = figure * TRAVEL;
        final int n = Math.min(MAX, Math.max(len, mOldLength));
        for (int s = 0; s < n; s++) {
            final int i = len - 1 - s;
            final char to = i >= 0 ? text.charAt(i) : 0;
            final boolean rolling = mRolling[s];
            if (to == 0 && !rolling) break;
            final float w = to != 0 ? mWidths[i] : p.width(mFrom[s], s);
            final float left = right - w;
            final float cx = left + w / 2f;
            right = left;
            if (!rolling) {
                if (to != 0) sink.piece(to, s, STILL, left, cx, cy, dx, 0f, 1f, 1f);
                continue;
            }
            // one that has arrived keeps its id until the whole line is at rest
            final boolean there = !cast && over(mStart[s], now);
            if (!there) any = true;
            final float q = cast ? 0f : there ? 1f : progress(mStart[s], now);
            final char from = mFrom[s];
            if (from != 0) {
                // gone in the first two thirds of the way, before it would stand over the date
                final float a = cast ? 1f : clamp(1f - q * 1.5f);
                if (a > 0.004f) {
                    final float fw = p.width(from, s);
                    sink.piece(from, s, 2 * s, cx - fw / 2f, cx, cy, dx, -way * q,
                            1f - (1f - FAR_SCALE) * Math.min(1f, q), a);
                }
            }
            if (to != 0) {
                final float a = cast ? 1f : clamp((q - 0.12f) * 1.6f);
                if (a > 0.004f) {
                    sink.piece(to, s, 2 * s + 1, left, cx, cy, dx, cast ? 0f : way * (1f - q),
                            cast ? 1f : FAR_SCALE + (1f - FAR_SCALE) * q, a);
                }
            }
        }
        if (!cast && !any) finish();
    }

    private Canvas mCanvas;
    private Paint mPaint;
    private float mBaseline;
    private int mAlpha;
    private final char[] mOne = new char[1];
    private final Sink mDrawSink = (c, slot, id, x, cx, cy, dx, dy, scale, alpha) -> {
        final Canvas canvas = mCanvas;
        final Paint paint = mPaint;
        mOne[0] = c;
        if (id == STILL) {
            canvas.drawText(mOne, 0, 1, x + dx, mBaseline, paint);
            return;
        }
        paint.setAlpha(Math.round(mAlpha * alpha));
        canvas.save();
        canvas.translate(dx, dy);
        canvas.scale(scale, scale, cx, cy);
        canvas.drawText(mOne, 0, 1, x, mBaseline, paint);
        canvas.restore();
        paint.setAlpha(mAlpha);
    };

    /** Draws the text in {@code p} (its alpha included) with its left end, at rest, at {@code x}. */
    public void draw(Canvas canvas, Paint p, float x, float baseline, long now) {
        if (!mAny) {
            canvas.drawText(mText, x, baseline, p);
            return;
        }
        mCanvas = canvas;
        mPaint = p;
        mBaseline = baseline;
        mAlpha = p.getAlpha();
        pieces(mTextGlyphs.of(p), x, baseline, now, mDrawSink);
        mCanvas = null;
        mPaint = null;
    }

    private static float clamp(float v) {
        return v < 0f ? 0f : Math.min(1f, v);
    }
}
