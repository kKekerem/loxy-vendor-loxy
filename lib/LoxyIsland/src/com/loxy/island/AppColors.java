/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.island;

import android.app.Notification;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.util.ArrayMap;

import com.google.android.material.color.utilities.Hct;
import com.google.android.material.color.utilities.QuantizerCelebi;
import com.google.android.material.color.utilities.Score;

import java.util.List;
import java.util.Map;

/**
 * The colour an app brings into the live capsule: its notification colour, or else the dominant
 * colour of its launcher icon, picked with Material's own colour science (QuantizerCelebi +
 * Score, the algorithm Monet uses for wallpapers). Colours are moved to a tone that reads on the
 * always-dark capsule (HCT tone 65..85). Grey colours return 0: the capsule then uses the accent.
 * Asked for by the thread that reads notifications and by the main thread (media).
 */
final class AppColors {
    private static final int ICON_PX = 48;
    private static final int MAX_CACHED = 96;
    /** Package -> dominant icon colour (raw, 0 = none). */
    private static final ArrayMap<String, Integer> sIconColors = new ArrayMap<>();

    private AppColors() {}

    /** Capsule colour of {@code pkg}; {@code icon} may be null (then the app icon is loaded). */
    static int resolve(Context ctx, String pkg, int notificationColor, Drawable icon) {
        int raw = 0;
        if (notificationColor != Notification.COLOR_DEFAULT
                && Color.alpha(notificationColor) > 0) {
            raw = notificationColor | 0xFF000000;
        }
        int c = raw == 0 ? 0 : forDarkSurface(raw);
        if (c == 0) c = forDarkSurface(iconColor(ctx, pkg, icon));
        return c;
    }

    /** Dominant colour of the app icon, or 0. Cached per package. */
    static synchronized int iconColor(Context ctx, String pkg, Drawable icon) {
        if (pkg == null) return 0;
        Integer cached = sIconColors.get(pkg);
        if (cached != null) return cached;
        int color = 0;
        try {
            Drawable d = icon;
            if (d == null) d = ctx.getPackageManager().getApplicationIcon(pkg);
            color = dominant(d);
        } catch (PackageManager.NameNotFoundException | RuntimeException | OutOfMemoryError e) {
            color = 0;
        }
        if (sIconColors.size() >= MAX_CACHED) sIconColors.clear();
        sIconColors.put(pkg, color);
        return color;
    }

    /** Forgets a package's icon colour (its icon changed or it was removed). */
    static synchronized void forget(String pkg) {
        if (pkg != null) sIconColors.remove(pkg);
    }

    private static int dominant(Drawable icon) {
        if (icon == null) return 0;
        // Draw a copy: the original drawable may be shown by an ImageView with its own bounds.
        Drawable.ConstantState cs = icon.getConstantState();
        Drawable d = cs != null ? cs.newDrawable().mutate() : icon;
        Bitmap b = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888);
        try {
            Canvas c = new Canvas(b);
            d.setBounds(0, 0, ICON_PX, ICON_PX);
            d.draw(c);
            int[] px = new int[ICON_PX * ICON_PX];
            b.getPixels(px, 0, ICON_PX, 0, 0, ICON_PX, ICON_PX);
            int n = 0;
            for (int p : px) {
                if (Color.alpha(p) >= 250) px[n++] = p;
            }
            if (n < 16) return 0;
            int[] opaque = new int[n];
            System.arraycopy(px, 0, opaque, 0, n);
            Map<Integer, Integer> q = QuantizerCelebi.quantize(opaque, 16);
            List<Integer> ranked = Score.score(q, 1, 0, true);
            return ranked.isEmpty() ? 0 : ranked.get(0);
        } finally {
            b.recycle();
        }
    }

    /** {@code argb} at a tone readable on black, or 0 for greys (no real hue). */
    static int forDarkSurface(int argb) {
        if (argb == 0) return 0;
        Hct h = Hct.fromInt(argb | 0xFF000000);
        if (h.getChroma() < 12.0) return 0;
        double tone = Math.max(65.0, Math.min(85.0, h.getTone()));
        return Hct.from(h.getHue(), Math.max(h.getChroma(), 32.0), tone).toInt();
    }
}
