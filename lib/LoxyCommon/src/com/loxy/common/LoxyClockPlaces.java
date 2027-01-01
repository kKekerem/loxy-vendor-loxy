/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.graphics.Path;
import android.graphics.RectF;

import java.util.ArrayList;
import java.util.List;

/**
 * Item 404.6: where the lock screen's clock and what carries it to the next screen's clock meet. The clock on the screen
 * registers here; whoever moves it asks for its {@link Look} (every numeral's outline, where it stands on the screen) and
 * tells it to leave its place while its copy is on the way. Also the words the launcher leaves about the clock on the
 * home screen ({@link LoxyKeys#HOME_CLOCK_AT}). Main thread only.
 */
public final class LoxyClockPlaces {

    /** A clock as it stands on the screen this moment. */
    public static final class Look {
        /** Digits and colons in reading order; seconds, when shown, are the digits after the fourth. */
        public final StringBuilder text = new StringBuilder();
        /** The outline of each of {@link #text}'s characters, in screen pixels. */
        public final List<Path> shapes = new ArrayList<>();
        /** Middle of the figures' line each character stands on (screen pixels). */
        public final List<Float> lines = new ArrayList<>();
        /** Height of a figure (px). */
        public float figure;
        /** The colour of its matt numerals, its strength included. */
        public int ink;
        /** The numerals are glass now: of which kind, over which ground, with which tint. */
        public boolean glass;
        public int kind;
        public int ground;
        public int tint;
        /** How strong the glass is, 0..1. */
        public float alpha = 1f;
        /** False: what stands there is made of dots or lamps, not of these outlines. */
        public boolean plain = true;

        public void clear() {
            text.setLength(0);
            shapes.clear();
            lines.clear();
            figure = 0f;
            glass = false;
            tint = 0;
            alpha = 1f;
            plain = true;
        }

        public void add(char c, Path shape, float line) {
            text.append(c);
            shapes.add(shape);
            lines.add(line);
        }

        /** Whether [other] is the same clock in the same place. */
        public boolean same(Look other) {
            if (!text.toString().contentEquals(other.text) || glass != other.glass || kind != other.kind) return false;
            if (Math.abs(figure - other.figure) > 0.5f || shapes.isEmpty() || other.shapes.isEmpty()) return false;
            final RectF a = new RectF();
            final RectF b = new RectF();
            shapes.get(0).computeBounds(a, true);
            other.shapes.get(0).computeBounds(b, true);
            return Math.abs(a.left - b.left) < 1f && Math.abs(a.top - b.top) < 1f;
        }
    }

    /** A clock on the lock screen. */
    public interface Source {
        /** Fills [out]; false when this clock is not seen now. */
        boolean look(Look out);

        /** Its copy is on the way: it draws nothing until it is told that it is back. */
        void setAway(boolean away);
    }

    private static final List<Source> sSources = new ArrayList<>();

    private LoxyClockPlaces() {}

    public static void add(Source s) {
        if (!sSources.contains(s)) sSources.add(s);
    }

    public static void remove(Source s) {
        sSources.remove(s);
    }

    /** The clock the user sees, its look in [out]; null when there is none. */
    public static Source find(Look out) {
        for (int i = sSources.size() - 1; i >= 0; i--) {
            out.clear();
            if (sSources.get(i).look(out) && out.text.length() > 0 && out.figure > 0f) return sSources.get(i);
        }
        return null;
    }

    // ------------------------------------------------------------------ the clock on the home screen

    /** What the launcher says about the clock on the page the home screen will show. */
    public static final class HomeClock {
        /** One box per row of numerals, in screen pixels; of a clock without numerals the box of its face. */
        public final List<RectF> rows = new ArrayList<>();
        /** It shows the time without numerals this class could meet (hands, dots, rings). */
        public boolean picture;

        /** "picture|l,t,r,b;l,t,r,b" */
        public String write() {
            final StringBuilder s = new StringBuilder(picture ? "1" : "0").append('|');
            for (int i = 0; i < rows.size(); i++) {
                final RectF r = rows.get(i);
                if (i > 0) s.append(';');
                s.append(Math.round(r.left)).append(',').append(Math.round(r.top)).append(',')
                        .append(Math.round(r.right)).append(',').append(Math.round(r.bottom));
            }
            return s.toString();
        }

        /** Null when there is no clock (or no word about it). */
        public static HomeClock read(String s) {
            if (s == null || s.length() < 3 || s.charAt(1) != '|') return null;
            final HomeClock h = new HomeClock();
            h.picture = s.charAt(0) == '1';
            try {
                for (String row : s.substring(2).split(";")) {
                    final String[] n = row.split(",");
                    if (n.length != 4) return null;
                    final RectF r = new RectF(Integer.parseInt(n[0]), Integer.parseInt(n[1]), Integer.parseInt(n[2]),
                            Integer.parseInt(n[3]));
                    if (r.width() < 4f || r.height() < 4f) return null;
                    h.rows.add(r);
                }
            } catch (NumberFormatException e) {
                return null;
            }
            return h.rows.isEmpty() ? null : h;
        }
    }
}
