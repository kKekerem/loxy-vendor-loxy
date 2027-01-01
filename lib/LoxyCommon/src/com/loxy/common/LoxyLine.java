/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Shader;

/**
 * Item 419: how the line on an edge is drawn. One hairline, exactly as wide as whole pixels are; light falls on it from
 * straight above, so it is bright where the edge faces up and half transparent where no light comes. {@link #CODE} says so
 * for shaders that know the edge's direction, {@link #light} for everything that strokes a rounded outline. How wide and how
 * bright it is stands in the glass file ({@link LoxyCam.Line}).
 *
 * <p>Twice in the system: written here, copied into com.android.internal.loxy by Loxy-HQ/tools/cizim/cam_sekil_uret.py.
 */
public final class LoxyLine {
    private LoxyLine() { }

    /** How many pixels wide the line is: whole ones, so that it is never soft. */
    public static float width(float px) {
        return px <= 0f ? 0f : Math.max(1f, Math.round(px));
    }

    /**
     * The line's colour (premultiplied) where the edge looks towards {@code n} (outwards): {@code lit} at the top,
     * {@code rest} ({@link LoxyCam.Line#rest}) where no light comes; {@code fall}: how soon the light ends to the sides.
     */
    public static final String CODE = ""
            + "half4 hairline(float2 n, float lit, float rest, float fall) {\n"
            + "  float w = clamp(lit * pow(max(-n.y, 0.0), fall), 0.0, 1.0);\n"
            + "  float a = abs(rest);\n"
            + "  return half4(half3(half(rest > 0.0 ? w + a * (1.0 - w) : w)), half(1.0 - (1.0 - a) * (1.0 - w)));\n"
            + "}\n";

    private static final float[] DOWN = {0f, 0.06f, 0.14f, 0.26f, 0.42f, 0.64f, 1f};

    /**
     * The same line for a stroke along a rounded outline whose top lies at 0 and whose corners are 1 high: at a height in a
     * corner the edge looks up by just as much as is left of the corner. Place it with a local matrix.
     */
    public static Shader light(LoxyCam.Line line, boolean onDark) {
        final int[] c = new int[DOWN.length];
        for (int i = 0; i < c.length; i++) c[i] = at(line, onDark, DOWN[i]);
        return new LinearGradient(0f, 0f, 0f, 1f, c, DOWN, Shader.TileMode.CLAMP);
    }

    /** The line's colour {@code down} (0..1) from the top of a corner. */
    public static int at(LoxyCam.Line line, boolean onDark, float down) {
        final float rest = line.rest(onDark);
        final float w = Math.max(0f, Math.min(1f, line.lit * (float) Math.pow(1f - down, line.fall)));
        final float a = 1f - (1f - Math.abs(rest)) * (1f - w);
        final int tone = rest > 0f || a <= 0f ? 255 : Math.round(255f * w / a);
        return Color.argb(Math.round(255f * a), tone, tone, tone);
    }

    /** {@code ground} with the line on it, {@code down} from the top: for a line that is drawn as part of a thick stroke. */
    public static int over(LoxyCam.Line line, boolean onDark, float down, int ground) {
        final int l = at(line, onDark, down);
        final float a = Color.alpha(l) / 255f;
        return Color.rgb(Math.round(Color.red(ground) * (1f - a) + Color.red(l) * a),
                Math.round(Color.green(ground) * (1f - a) + Color.green(l) * a),
                Math.round(Color.blue(ground) * (1f - a) + Color.blue(l) * a));
    }

    /** The light's way down a thick stroke as tall as a corner ({@link #over}). */
    public static Shader light(LoxyCam.Line line, boolean onDark, int ground, float top, float height) {
        final int[] c = new int[DOWN.length];
        for (int i = 0; i < c.length; i++) c[i] = over(line, onDark, DOWN[i], ground);
        return new LinearGradient(0f, top, 0f, top + Math.max(1f, height), c, DOWN, Shader.TileMode.CLAMP);
    }
}
