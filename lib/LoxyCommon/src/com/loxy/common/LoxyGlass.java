/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.content.ContentResolver;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewOutlineProvider;


/**
 * The body of Loxy's shared parts (items 149, 151, 318, 352).
 *
 * <p>A part whose place is glass in Loxy UI is the system's own glass ({@link #systemGlass}); nothing is painted here.
 * Otherwise it is a solid object in its {@link Style}'s opaque colour with the razor-thin line and the light on its edge
 * ({@link GlassDrawable}, {@link LoxyEdge}). There is no hand-made glass.
 *
 * <p>A {@link Style} also gives the text and symbol colours that go on the body.
 *
 * <p>This class only paints; motion (press, appearance) is driven by springs in the callers.
 */
public final class LoxyGlass {

    private LoxyGlass() { }

    // ------------------------------------------------------------------ materials

    public static final int ULTRA_THIN = 0;
    public static final int THIN = 1;
    public static final int REGULAR = 2;
    public static final int THICK = 3;
    /** Bars (status/tab/tool bars): frosted, slightly grey, crisp hairline. */
    public static final int CHROME = 4;
    /** Liquid glass, clear: almost no frost, edges only. */
    public static final int CLEAR = 5;
    /** Liquid glass, regular: light frost so text on it reads over busy content. */
    public static final int LIQUID = 6;

    /**
     * A body in one appearance: its own colour where it is no glass, and the colours of what stands on it. How glass looks
     * stands in the glass file ({@link LoxyCam}) alone. Immutable.
     */
    public static final class Style {
        public final int material;
        public final boolean dark;
        /** Nothing behind it is seen (reduce transparency, a slow GPU, or no glass chosen for it). */
        public final boolean opaque;

        Style(int material, boolean dark, boolean opaque) {
            this.material = material;
            this.dark = dark;
            this.opaque = opaque;
        }

        public boolean isLiquid() {
            return material == CLEAR || material == LIQUID;
        }

        /** Item 424: the user's theme, for a body that is no glass; null = the colours below. */
        private LoxyColors.Ramp themed() {
            return opaque ? LoxyColors.themed(dark) : null;
        }

        /** Primary text / glyph colour on this material (vibrant: never pure black or white). */
        public int labelPrimary() {
            final LoxyColors.Ramp r = themed();
            return r != null ? r.labelPrimary : dark ? 0xF2FFFFFF : 0xE6000000;
        }

        public int labelSecondary() {
            final LoxyColors.Ramp r = themed();
            return r != null ? r.labelSecondary : dark ? 0x99FFFFFF : 0x8C000000;
        }

        public int labelTertiary() {
            final LoxyColors.Ramp r = themed();
            return r != null ? r.labelTertiary : dark ? 0x5CFFFFFF : 0x4D000000;
        }

        /** Fill of an inactive control sitting on this material (a slightly deeper well). */
        public int controlWell() {
            final LoxyColors.Ramp r = themed();
            if (r != null) return r.fill;
            if (opaque) return dark ? 0xFF303034 : 0xFFE5E5EA;
            return dark ? 0x33FFFFFF : 0x1F000000;
        }

        /** Separator line colour on this material. */
        public int separator() {
            final LoxyColors.Ramp r = themed();
            return r != null ? r.separator : dark ? 0x26FFFFFF : 0x1A000000;
        }
    }

    /** The colours of the bodies that are no glass: [material][appearance 0 = light, 1 = dark]. */
    private static final int[][] OPAQUE = {
            {0xFFF2F2F7, LoxyColors.RAISED_DARK}, {0xFFF2F2F7, LoxyColors.RAISED_DARK},
            {0xFFF9F9FB, LoxyColors.RAISED_DARK},
            {0xFFF2F2F7, LoxyColors.CELL_DARK}, {0xFFF9F9F9, LoxyColors.CELL_DARK},
            {0xFFF4F4F6, LoxyColors.RAISED_DARK},
            {0xFFF4F4F6, LoxyColors.RAISED_DARK}};

    /** A material in an appearance. */
    public static Style style(int material, boolean dark, boolean opaque) {
        return new Style(Math.max(ULTRA_THIN, Math.min(LIQUID, material)), dark, opaque);
    }

    /** A material as the system settings and the context's night mode want it. */
    public static Style style(Context context, int material) {
        ContentResolver cr = context.getContentResolver();
        return style(material, isDark(context), LoxyKeys.getInt(cr, LoxyKeys.REDUCE_TRANSPARENCY, 0) != 0
                || LoxyKeys.getInt(cr, LoxyKeys.QUALITY_TIER, 0) >= 2);
    }

    /** Material for a {@link LoxyMaterial} surface id (the per-surface choice in Loxy UI). */
    public static Style forSurface(Context context, String surface) {
        int choice = LoxyMaterial.get(context.getContentResolver(), surface);
        int material;
        switch (choice) {
            case LoxyMaterial.OPAQUE:
                return style(materialForSurface(surface), isDark(context), true);
            case LoxyMaterial.TRANSLUCENT:
                material = THICK;
                break;
            case LoxyMaterial.TRANSPARENT:
                material = CLEAR;
                break;
            default:
                material = materialForSurface(surface);
                // what the glass file says about the part: clear stays clear, the heavy kind is the thick material
                String place = LoxyMaterial.placeOf(surface);
                if (place != null && !place.isEmpty()) {
                    int kind = LoxyCam.now().kind(place);
                    if (kind == LoxyCam.CLEAR) {
                        material = CLEAR;
                    } else if (kind == LoxyCam.HEAVY) {
                        material = THICK;
                    }
                }
                break;
        }
        return style(context, material);
    }

    /** The material each surface uses when the user picked "glass" for it. */
    public static int materialForSurface(String surface) {
        switch (surface) {
            case LoxyMaterial.SHADE:
                return THIN;
            case LoxyMaterial.NOTIF_CARD:
            case LoxyMaterial.WIDGET:
            case LoxyMaterial.LOCK_WIDGET:
                return REGULAR;
            case LoxyMaterial.DOCK:
            case LoxyMaterial.FOLDER:
            case LoxyMaterial.VOLUME:
            case LoxyMaterial.BUTTON:
            case LoxyMaterial.SLIDER:
            case LoxyMaterial.SEARCH:
            case LoxyMaterial.ISLAND:
                return LIQUID;
            case LoxyMaterial.NAVBAR:
            case LoxyMaterial.KEYBOARD:
                return CHROME;
            case LoxyMaterial.DRAWER:
                return ULTRA_THIN;
            case LoxyMaterial.POWER:
            case LoxyMaterial.DIALOG:
            case LoxyMaterial.SHEET:
                return THICK;
            case LoxyMaterial.CARD:
            default:
                return REGULAR;
        }
    }

    public static boolean isDark(Context context) {
        LoxyColorTheme.watch(context, null); // whoever asks for the theme draws with its colours from here on
        return(context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    // ------------------------------------------------------------------ the drawable

    /** Corner styles of {@link GlassDrawable}. */
    public static final int SHAPE_ROUNDED = 0;
    public static final int SHAPE_CAPSULE = 1;
    public static final int SHAPE_CIRCLE = 2;

    private static java.lang.reflect.Method sSetPlace;
    private static boolean sPlaceLooked;

    private static synchronized java.lang.reflect.Method placeMethod() {
        if (!sPlaceLooked) {
            sPlaceLooked = true;
            try {
                sSetPlace = View.class.getMethod("setLoxyGlassPlace", String.class);
            } catch (ReflectiveOperationException | RuntimeException e) {
                sSetPlace = null;
            }
        }
        return sSetPlace;
    }

    /**
     * 215e-6l (16 Dec): THE system glass for a Loxy component (android.view.View#setLoxyGlassPlace — hidden, and
     * LoxyCommon builds against the SDK, hence reflection). When [place] is glass in Loxy UI and the system has the
     * flag, [host] gets the place and an outline of [glass]'s shape, and [glass] paints nothing (binding rule
     * 15 Dec: the real backdrop every frame, never a copy). Otherwise, or with [place] null, [glass] is a solid object
     * with the razor-thin lit line (352: there is no hand-made glass). Returns whether the system glass is on.
     */
    public static boolean systemGlass(View host, GlassDrawable glass, String place) {
        boolean on = false;
        java.lang.reflect.Method m = placeMethod();
        if (m != null) {
            try {
                on = place != null && LoxyCam.now().kind(place) != LoxyCam.NONE;
                m.invoke(host, on ? place : null);
            } catch (ReflectiveOperationException | RuntimeException e) {
                on = false;
            }
        }
        glass.setSystem(on);
        if (on && !(host.getOutlineProvider() instanceof GlassOutline)) {
            host.setOutlineProvider(new GlassOutline(glass));
        }
        host.invalidateOutline();
        host.invalidate();
        return on;
    }

    /** Outline of a [GlassDrawable]'s shape over its host's size. */
    private static final class GlassOutline extends ViewOutlineProvider {
        private final GlassDrawable mGlass;

        GlassOutline(GlassDrawable glass) {
            mGlass = glass;
        }

        @Override
        public void getOutline(View v, Outline o) {
            if (v.getWidth() <= 0 || v.getHeight() <= 0) {
                o.setEmpty(); // not laid out yet: nothing to shape
                return;
            }
            mGlass.setBounds(0, 0, v.getWidth(), v.getHeight());
            mGlass.getOutline(o);
        }
    }

    /**
     * The body of a part that can be glass. With the system's glass on it ({@link #systemGlass}) it paints nothing;
     * otherwise it is a solid object in the material's own opaque colour with the razor-thin line and its light
     * ({@link LoxyEdge}; 352: one line on every part). Nothing here imitates glass: no wide rim, sheen, grain or shadow.
     */
    public static final class GlassDrawable extends Drawable {
        private boolean mSystem;
        private Style mStyle;
        private final float mDensity;
        private int mShape = SHAPE_ROUNDED;
        private float mRadius;
        private float mN = LoxySquircle.N_CARD;
        private int mCorners = LoxySquircle.CORNER_ALL;
        private float mPressed;
        private float mHighlight;
        private int mHighlightColor = Color.WHITE;
        private int mAlpha = 255;

        private final RectF mRect = new RectF();
        private final RectF mInner = new RectF();
        private final Path mPath = new Path();
        private final Path mLine = new Path();
        private final Paint mBody = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean mDirty = true;

        public GlassDrawable(Style style, float density) {
            mStyle = style;
            mDensity = density;
            mRadius = 22f * density;
        }

        public void setStyle(Style style) {
            mStyle = style;
            mDirty = true;
            invalidateSelf();
        }

        public Style getStyle() {
            return mStyle;
        }

        /** Rounded superellipse with [radius] px and exponent [n] on the corners in [cornersMask]. */
        public void setRounded(float radius, float n, int cornersMask) {
            mShape = SHAPE_ROUNDED;
            mRadius = radius;
            mN = n;
            mCorners = cornersMask;
            mDirty = true;
            invalidateSelf();
        }

        public void setCapsule() {
            mShape = SHAPE_CAPSULE;
            mDirty = true;
            invalidateSelf();
        }

        public void setCircle() {
            mShape = SHAPE_CIRCLE;
            mDirty = true;
            invalidateSelf();
        }

        /** Press amount 0..1 (from the owner's spring): the body's tone moves a little towards the light. */
        public void setPressed(float amount) {
            if (amount == mPressed) return;
            mPressed = amount;
            invalidateSelf();
        }

        /** The body's colour goes towards [color] (active controls), [amount] 0..1. */
        public void setHighlight(int color, float amount) {
            mHighlightColor = color;
            mHighlight = amount;
            invalidateSelf();
        }

        public float getCornerRadius() {
            switch (mShape) {
                case SHAPE_CAPSULE:
                case SHAPE_CIRCLE:
                    return Math.min(mRect.width(), mRect.height()) / 2f;
                default:
                    return mRadius;
            }
        }

        /** The solid body's colour now (what a line drawn over it lies on). */
        public int bodyColor() {
            int c = OPAQUE[mStyle.material][mStyle.dark ? 1 : 0];
            final LoxyColors.Ramp themed = LoxyColors.themed(mStyle.dark);
            if (themed != null) c = c == LoxyColors.RAISED_DARK ? themed.raised : themed.cell;
            if (mHighlight > 0.001f) c = mix(c, mHighlightColor | 0xFF000000, Math.min(1f, mHighlight));
            return shade(c, (mStyle.dark ? 0.10f : -0.05f) * Math.max(0f, Math.min(1f, mPressed)));
        }

        @Override
        protected void onBoundsChange(Rect bounds) {
            mDirty = true;
        }

        private void rebuild() {
            Rect b = getBounds();
            mPath.rewind();
            mLine.rewind();
            if (b.width() <= 0 || b.height() <= 0) {
                // not laid out yet (an outline can be asked for before the first layout): stay dirty until it is
                mRect.set(b.left, b.top, b.left, b.top);
                return;
            }
            mRect.set(b);
            shape(mPath, mRect, getCornerRadius());
            float in = LoxyEdge.inset(mDensity);
            mInner.set(mRect);
            mInner.inset(in, in);
            shape(mLine, mInner, Math.max(0f, getCornerRadius() - in));
            mDirty = false;
        }

        private void shape(Path p, RectF r, float radius) {
            if (mShape == SHAPE_CIRCLE) {
                p.addCircle(r.centerX(), r.centerY(), radius, Path.Direction.CW);
            } else if (mShape == SHAPE_CAPSULE) {
                LoxySquircle.addRect(p, r, radius, 2f, LoxySquircle.CORNER_ALL);
            } else {
                LoxySquircle.addRect(p, r, radius, mN, mCorners);
            }
        }

        /** The system glass is this shape now: paint nothing (see systemGlass). */
        public void setSystem(boolean on) {
            if (mSystem == on) return;
            mSystem = on;
            invalidateSelf();
        }

        public boolean isSystem() {
            return mSystem;
        }

        @Override
        public void draw(Canvas canvas) {
            if (mSystem || getBounds().isEmpty()) return;
            if (mDirty) rebuild();
            int color = bodyColor();
            mBody.setColor(color);
            mBody.setAlpha(mAlpha);
            canvas.drawPath(mPath, mBody);
            line(canvas, color);
        }

        /** The line alone, over what the owner painted on the body in [ground]; nothing on the system's glass. */
        public void line(Canvas canvas, int ground) {
            if (mSystem || getBounds().isEmpty()) return;
            if (mDirty) rebuild();
            LoxyEdge.draw(canvas, mLine, mRect, getCornerRadius(), ground, mAlpha / 255f, mDensity);
        }

        @Override
        public void getOutline(Outline outline) {
            if (getBounds().isEmpty()) {
                outline.setEmpty();
                return;
            }
            if (mDirty) rebuild();
            if (mShape == SHAPE_CIRCLE) {
                outline.setOval(Math.round(mRect.left), Math.round(mRect.top), Math.round(mRect.right),
                        Math.round(mRect.bottom));
            } else {
                LoxySquircle.setOutline(outline, mRect, getCornerRadius(),
                        mShape == SHAPE_CAPSULE ? LoxySquircle.CORNER_ALL : mCorners);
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
            mBody.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    // ------------------------------------------------------------------ helpers

    private static int mix(int a, int b, float t) {
        return Color.argb(255, Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    /** A colour with [k] of its alpha. */
    public static int withAlphaScale(int color, float k) {
        int a = Math.round(Color.alpha(color) * Math.max(0f, Math.min(1f, k)));
        return (color & 0x00FFFFFF) | (a << 24);
    }

    /** Lightens (k > 0) or darkens (k < 0) a colour, alpha kept. */
    public static int shade(int color, float k) {
        int r = Color.red(color);
        int g = Color.green(color);
        int b = Color.blue(color);
        if (k >= 0) {
            r += Math.round((255 - r) * k);
            g += Math.round((255 - g) * k);
            b += Math.round((255 - b) * k);
        } else {
            r = Math.round(r * (1f + k));
            g = Math.round(g * (1f + k));
            b = Math.round(b * (1f + k));
        }
        return Color.argb(Color.alpha(color), r, g, b);
    }
}
