package com.loxy.common;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;

/**
 * Loxy OS (404.2): the colour an app is known by, measured on its icon. The colours of the icon are counted by their hue,
 * strong ones more than pale ones; black, white and grey do not count. An icon without a hue has no colour: the
 * answer is 0, never a stand-in.
 */
public final class LoxyIconHue {
    private static final int SIDE = 32;
    private static final int HUES = 24;
    /** So much of the icon must have the hue at the least. */
    private static final float LEAST = 0.04f;

    private LoxyIconHue() {}

    /** Draws a copy of {@code icon}: it may be on the screen somewhere else. Not for the main thread. */
    public static int of(Drawable icon) {
        if (icon == null) return 0;
        final Drawable.ConstantState state = icon.getConstantState();
        final Drawable d = state != null ? state.newDrawable().mutate() : icon;
        final Bitmap b = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888);
        try {
            d.setBounds(0, 0, SIDE, SIDE);
            d.draw(new Canvas(b));
            final int[] px = new int[SIDE * SIDE];
            b.getPixels(px, 0, SIDE, 0, 0, SIDE, SIDE);
            return of(px);
        } finally {
            b.recycle();
        }
    }

    /** The same for pixels. */
    public static int of(int[] px) {
        final float[] weight = new float[HUES];
        final float[] r = new float[HUES];
        final float[] g = new float[HUES];
        final float[] b = new float[HUES];
        final float[] hsv = new float[3];
        int seen = 0;
        for (int p : px) {
            if (Color.alpha(p) < 128) continue;
            seen++;
            Color.colorToHSV(p, hsv);
            if (hsv[1] < 0.18f || hsv[2] < 0.16f) continue;
            final int i = Math.min(HUES - 1, (int) (hsv[0] / 360f * HUES));
            final float w = hsv[1] * (0.4f + 0.6f * hsv[2]);
            weight[i] += w;
            r[i] += w * Color.red(p);
            g[i] += w * Color.green(p);
            b[i] += w * Color.blue(p);
        }
        int best = -1;
        float most = 0f;
        for (int i = 0; i < HUES; i++) {
            // a colour often lies on the border of two hues
            final float w = weight[i] + 0.5f * (weight[(i + 1) % HUES] + weight[(i + HUES - 1) % HUES]);
            if (weight[i] > 0f && w > most) {
                most = w;
                best = i;
            }
        }
        if (best < 0 || seen == 0 || most < LEAST * seen) return 0;
        return Color.rgb(Math.round(r[best] / weight[best]), Math.round(g[best] / weight[best]),
                Math.round(b[best] / weight[best]));
    }
}
