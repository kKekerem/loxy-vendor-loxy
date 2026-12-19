/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;

/**
 * Universal Bare Tinted Icon Styler for Loxy OS (One UI 7 specification).
 * Strips all solid background squares, circles, and tiles behind preference and category icons,
 * rendering clean, bare tinted vector glyphs across all system applications.
 */
public final class LoxyIconStyler {
    private static final int[] PALETTE = {
        0xFF387AFF, // One UI Cobalt Blue
        0xFF10B981, // Emerald
        0xFF8B5CF6, // Amethyst
        0xFFF59E0B, // Amber
        0xFFEC4899, // Rose
        0xFF06B6D4, // Cyan
        0xFF6366F1, // Indigo
    };

    private LoxyIconStyler() {}

    /**
     * Converts any icon into a bare tinted vector glyph without solid background box.
     */
    public static Drawable styleBareIcon(Context context, Drawable icon) {
        if (icon == null || context == null) return icon;
        try {
            Drawable glyph = extractForegroundGlyph(icon);
            if (glyph == null) glyph = icon;

            Drawable.ConstantState cs = glyph.getConstantState();
            Drawable clean = (cs != null ? cs.newDrawable(context.getResources()) : glyph).mutate();

            int hash = Math.abs((cs != null ? cs.hashCode() : glyph.hashCode()));
            int tint = PALETTE[hash % PALETTE.length];

            clean.setTintList(ColorStateList.valueOf(tint));
            return clean;
        } catch (RuntimeException e) {
            return icon;
        }
    }

    /**
     * Tints a bare icon with a specific explicit color.
     */
    public static Drawable styleBareIconWithColor(Context context, Drawable icon, int color) {
        if (icon == null || context == null) return icon;
        try {
            Drawable glyph = extractForegroundGlyph(icon);
            if (glyph == null) glyph = icon;

            Drawable.ConstantState cs = glyph.getConstantState();
            Drawable clean = (cs != null ? cs.newDrawable(context.getResources()) : glyph).mutate();

            clean.setTintList(ColorStateList.valueOf(color));
            return clean;
        } catch (RuntimeException e) {
            return icon;
        }
    }

    public static Drawable extractForegroundGlyph(Drawable d) {
        int guard = 0;
        Drawable cur = d;
        while (cur != null && guard++ < 8) {
            if (cur instanceof AdaptiveIconDrawable) {
                Drawable fg = ((AdaptiveIconDrawable) cur).getForeground();
                if (fg != null) {
                    cur = fg;
                    continue;
                }
                break;
            }
            if (cur instanceof LayerDrawable) {
                LayerDrawable ld = (LayerDrawable) cur;
                int n = ld.getNumberOfLayers();
                if (n == 1 && ld.getDrawable(0) != null) {
                    cur = ld.getDrawable(0);
                    continue;
                }
                if (n >= 2) {
                    Drawable last = ld.getDrawable(n - 1);
                    if (last != null) {
                        cur = last;
                        continue;
                    }
                }
                break;
            }
            if (cur instanceof InsetDrawable) {
                Drawable inner = ((InsetDrawable) cur).getDrawable();
                if (inner != null) {
                    cur = inner;
                    continue;
                }
                break;
            }
            if (cur instanceof DrawableWrapper) {
                Drawable inner = ((DrawableWrapper) cur).getDrawable();
                if (inner != null) {
                    cur = inner;
                    continue;
                }
                break;
            }
            break;
        }
        return cur;
    }
}
