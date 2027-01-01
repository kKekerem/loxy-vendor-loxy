/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.graphics.Rect;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;

/**
 * An app's icon on a lock screen button (48 dp): its own one-colour drawing where it has one, so that it sits on the
 * glass like the flashlight; else the icon as it is.
 */
public final class LoxyShortcutIcon {
    /** The button these sizes are for, dp. */
    public static final float BUTTON_DP = 48f;
    /** A drawing about as large as Android's own 24 dp glyphs. */
    private static final float GLYPH_DP = 34f;
    private static final float ICON_DP = 30f;

    private LoxyShortcutIcon() {}

    public static Drawable of(Drawable icon, float density) {
        final Drawable one = icon instanceof AdaptiveIconDrawable
                ? ((AdaptiveIconDrawable) icon).getMonochrome() : null;
        return one != null ? new Glyph(one.mutate(), Math.round(GLYPH_DP * density))
                : new OwnColours(icon, Math.round(ICON_DP * density));
    }

    /** An icon that keeps its own colours on the button; every other one takes the button's ink. */
    public static final class OwnColours extends DrawableWrapper {
        private final int mSize;

        OwnColours(Drawable icon, int size) {
            super(icon);
            mSize = size;
        }

        @Override
        public int getIntrinsicWidth() {
            return mSize;
        }

        @Override
        public int getIntrinsicHeight() {
            return mSize;
        }
    }

    /** The one-colour layer of an app icon: it reaches a quarter past the icon on every side, as in the icon itself. */
    private static final class Glyph extends DrawableWrapper {
        private final int mSize;
        private final Rect mWide = new Rect();

        Glyph(Drawable layer, int size) {
            super(layer);
            mSize = size;
        }

        @Override
        public int getIntrinsicWidth() {
            return mSize;
        }

        @Override
        public int getIntrinsicHeight() {
            return mSize;
        }

        @Override
        protected void onBoundsChange(Rect b) {
            final int x = b.width() / 4;
            final int y = b.height() / 4;
            mWide.set(b.left - x, b.top - y, b.right + x, b.bottom + y);
            super.onBoundsChange(mWide);
        }
    }
}
