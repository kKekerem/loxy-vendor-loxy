/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.content.ContentResolver;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.Window;

import java.util.Random;

/**
 * Loxy materials, drawn by hand (LOXY_YAPILACAKLAR_1111.md items 149 and 151, 3 Dec 2026: "malzemeleri apple
 * kalitesinde çiz ... şeffaflığa öncelik ver").
 *
 * <p>Two families, like the system this design follows:
 * <ul>
 *   <li><b>Frosted materials</b> for large surfaces that must stay readable over anything: {@link #ULTRA_THIN},
 *       {@link #THIN}, {@link #REGULAR}, {@link #THICK} and {@link #CHROME} (bars). A blur behind the surface
 *       (window blur, or the caller's backdrop copy through {@link #backdropEffect}) plus a tint layer, a
 *       luminosity lift, film grain, a soft top sheen and a hairline edge.</li>
 *   <li><b>Liquid glass</b> for controls and floating pieces: {@link #CLEAR} and {@link #LIQUID}. Very little
 *       frost; the material is described by its edges: a lens rim that catches a light from the device tilt,
 *       an inner top highlight, a darker lower edge, a specular streak and a soft contact shadow.</li>
 * </ul>
 *
 * <p>The user's "Cam şeffaflığı" slider ({@link LoxyKeys#GLASS_TRANSPARENCY}, 0 = fully tinted .. 100 = ultra
 * clear, default 70: transparency first) moves every material between its tinted and its clear end, the way
 * iOS 27's Liquid Glass slider does. "Şeffaflığı azalt" ({@link LoxyKeys#REDUCE_TRANSPARENCY}) and slow GPUs
 * (quality tier 2) turn every material into an opaque acrylic of the same colour, never into a flat grey box.
 *
 * <p>This class only paints; motion (press, tilt, appearance) is driven by springs in the callers.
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

    /** Default of {@link LoxyKeys#GLASS_TRANSPARENCY}: transparency first (user, 3 Dec). */
    public static final int TRANSPARENCY_DEFAULT = 70;

    /** Resolved paint values of one material in one appearance. Immutable. */
    public static final class Style {
        public final int material;
        public final boolean dark;
        /** Tint at the top and at the bottom of the surface (ARGB, alpha = strength). */
        public final int fillTop;
        public final int fillBottom;
        /** Blur radius of whatever is behind the surface, in dp (0 = no blur). */
        public final float blurDp;
        /** Saturation of the blurred backdrop (1 = unchanged); frosted materials lift colour. */
        public final float saturation;
        /** Brightness offset of the blurred backdrop, -1..1 (light materials lift, dark ones sink). */
        public final float luminance;
        /** Inner rim: highlight at the top, shade at the bottom (ARGB). */
        public final int rimTop;
        public final int rimBottom;
        /** Outer hairline that separates the surface from the content behind it (ARGB, 0 = none). */
        public final int hairline;
        /** Top sheen / specular streak (ARGB, 0 = none). */
        public final int sheen;
        /** Film grain strength 0..1 (frosted materials only). */
        public final float grain;
        /** Contact shadow colour (ARGB, 0 = none) and its blur radius in dp. */
        public final int shadow;
        public final float shadowDp;
        /** True: draw the lens rim (liquid glass) when the GPU can. */
        public final boolean lens;
        /** True when the material became opaque acrylic (reduce transparency or a slow GPU). */
        public final boolean opaque;

        Style(int material, boolean dark, int fillTop, int fillBottom, float blurDp, float saturation,
                float luminance, int rimTop, int rimBottom, int hairline, int sheen, float grain, int shadow,
                float shadowDp, boolean lens, boolean opaque) {
            this.material = material;
            this.dark = dark;
            this.fillTop = fillTop;
            this.fillBottom = fillBottom;
            this.blurDp = blurDp;
            this.saturation = saturation;
            this.luminance = luminance;
            this.rimTop = rimTop;
            this.rimBottom = rimBottom;
            this.hairline = hairline;
            this.sheen = sheen;
            this.grain = grain;
            this.shadow = shadow;
            this.shadowDp = shadowDp;
            this.lens = lens;
            this.opaque = opaque;
        }

        public boolean isLiquid() {
            return material == CLEAR || material == LIQUID;
        }

        /** Primary text / glyph colour on this material (vibrant: never pure black or white). */
        public int labelPrimary() {
            return dark ? 0xF2FFFFFF : 0xE6000000;
        }

        public int labelSecondary() {
            return dark ? 0x99FFFFFF : 0x8C000000;
        }

        public int labelTertiary() {
            return dark ? 0x5CFFFFFF : 0x4D000000;
        }

        /** Fill of an inactive control sitting on this material (a slightly deeper well). */
        public int controlWell() {
            if (opaque) return dark ? 0xFF2C2C2E : 0xFFE5E5EA;
            return dark ? 0x33FFFFFF : 0x1F000000;
        }

        /** Separator line colour on this material. */
        public int separator() {
            return dark ? 0x26FFFFFF : 0x1A000000;
        }
    }

    // Base tables: [material][appearance 0 = light, 1 = dark]. Tint alpha is the tinted end; the clear end is
    // computed from it with the transparency slider (see style()).
    //                                    fillTop     fillBottom  blurDp sat   lum
    private static final float[][] BLUR = {
            {18f, 22f}, {24f, 28f}, {30f, 32f}, {34f, 36f}, {30f, 32f}, {6f, 7f}, {12f, 14f}};
    private static final float[][] SATURATION = {
            {1.70f, 1.60f}, {1.75f, 1.65f}, {1.80f, 1.70f}, {1.80f, 1.70f}, {1.60f, 1.50f}, {1.35f, 1.30f},
            {1.55f, 1.45f}};
    private static final float[][] LUMINANCE = {
            {0.06f, -0.08f}, {0.08f, -0.10f}, {0.10f, -0.12f}, {0.12f, -0.14f}, {0.08f, -0.12f}, {0.02f, -0.03f},
            {0.05f, -0.06f}};
    private static final int[][] TINT = {
            // light                 dark
            {0x40FFFFFF, 0x4A1C1C1E},   // ultra thin
            {0x66FFFFFF, 0x731C1C1E},   // thin
            {0x99F7F7F9, 0x9E1C1C1E},   // regular
            {0xBFF2F2F7, 0xC7161618},   // thick
            {0xB8F9F9F9, 0xBF1E1E20},   // chrome
            {0x1AFFFFFF, 0x2E000000},   // clear (liquid)
            {0x8CF5F5F7, 0x8A2A2A2D},   // liquid regular: frosted grey, more tinted (reference 27)
    };
    private static final int[][] OPAQUE = {
            {0xFFF2F2F7, 0xFF1C1C1E}, {0xFFF2F2F7, 0xFF1C1C1E}, {0xFFF9F9FB, 0xFF1C1C1E},
            {0xFFF2F2F7, 0xFF161618}, {0xFFF9F9F9, 0xFF1E1E20}, {0xFFF4F4F6, 0xFF202022},
            {0xFFF4F4F6, 0xFF1C1C1E}};

    /**
     * Resolves a material for an appearance.
     *
     * @param transparency 0 (fully tinted) .. 100 (ultra clear), the user's slider
     * @param reduce       "Şeffaflığı azalt" on
     * @param tier         adaptive quality tier (0 full, 1 lighter blur, 2+ no blur)
     */
    public static Style style(int material, boolean dark, int transparency, boolean reduce, int tier) {
        int m = Math.max(ULTRA_THIN, Math.min(LIQUID, material));
        int a = dark ? 1 : 0;
        boolean liquid = m == CLEAR || m == LIQUID;
        if (reduce || tier >= 2) {
            int base = OPAQUE[m][a];
            return new Style(m, dark, base, shade(base, dark ? 0.06f : -0.03f), 0f, 1f, 0f,
                    dark ? 0x1FFFFFFF : 0x99FFFFFF, dark ? 0x00000000 : 0x0A000000,
                    dark ? 0x26FFFFFF : 0x1F000000, 0, 0f, liquid ? (dark ? 0x59000000 : 0x26000000) : 0,
                    liquid ? 14f : 0f, false, true);
        }
        float t = Math.max(0, Math.min(100, transparency)) / 100f;
        // 0..1 how much of the tint survives: the clear end keeps 35 % for frosted materials (they must stay
        // readable) and 20 % for liquid glass.
        float keep = 1f - t * (liquid ? 0.80f : 0.65f);
        int tint = TINT[m][a];
        int fillTop = withAlphaScale(tint, keep);
        int fillBottom = withAlphaScale(shade(tint, dark ? -0.04f : -0.02f), keep * (liquid ? 0.85f : 1.08f));
        float blur = BLUR[m][a] * (tier == 1 ? 0.5f : 1f) * (0.75f + 0.25f * keep);
        float sat = 1f + (SATURATION[m][a] - 1f) * (0.6f + 0.4f * keep);
        float lum = LUMINANCE[m][a] * keep;
        int rimTop;
        int rimBottom;
        int hairline;
        int sheen;
        int shadow;
        float shadowDp;
        float grain;
        // Restraint (design review 3 Dec, reference images): the edge is a faint light line, there is almost no
        // sheen, no grain, and the lens refraction only appears on the clear glass that sits under a finger
        // (switch knob, slider thumb, pressed buttons). Glass is for the floating functional layer only.
        if (liquid) {
            rimTop = dark ? 0x33FFFFFF : 0xB3FFFFFF;
            rimBottom = dark ? 0x0FFFFFFF : 0x40FFFFFF;
            hairline = dark ? 0x26000000 : 0x0F000000;
            sheen = dark ? 0x0AFFFFFF : 0x1FFFFFFF;
            shadow = dark ? 0x40000000 : 0x1F000000;
            shadowDp = m == CLEAR ? 16f : 12f;
            grain = 0f;
        } else {
            rimTop = dark ? 0x14FFFFFF : 0x66FFFFFF;
            rimBottom = 0;
            hairline = dark ? 0x14FFFFFF : 0x0F000000;
            sheen = 0;
            shadow = m == CHROME ? 0 : (dark ? 0x40000000 : 0x14000000);
            shadowDp = m == CHROME ? 0f : 20f;
            grain = 0f;
        }
        return new Style(m, dark, fillTop, fillBottom, blur, sat, lum, rimTop, rimBottom, hairline, sheen,
                grain, shadow, shadowDp, m == CLEAR && tier == 0 && lensSupported(), false);
    }

    /** Resolves a material from the system settings and the context's night mode. */
    public static Style style(Context context, int material) {
        ContentResolver cr = context.getContentResolver();
        return style(material, isDark(context),
                LoxyKeys.getInt(cr, LoxyKeys.GLASS_TRANSPARENCY, TRANSPARENCY_DEFAULT),
                LoxyKeys.getInt(cr, LoxyKeys.REDUCE_TRANSPARENCY, 0) != 0,
                LoxyKeys.getInt(cr, LoxyKeys.QUALITY_TIER, 0));
    }

    /** Material for a {@link LoxyMaterial} surface id (the per-surface choice in Loxy UI). */
    public static Style forSurface(Context context, String surface) {
        int choice = LoxyMaterial.get(context.getContentResolver(), surface);
        int material;
        switch (choice) {
            case LoxyMaterial.OPAQUE:
                return style(materialForSurface(surface), isDark(context), 0, true, 0);
            case LoxyMaterial.TRANSLUCENT:
                material = THICK;
                break;
            case LoxyMaterial.TRANSPARENT:
                material = CLEAR;
                break;
            default:
                material = materialForSurface(surface);
                // the place's kind in the system material: clear stays clear, heavy blur is the thick material
                String place = LoxyMaterial.placeOf(surface);
                if (place != null && !place.isEmpty()) {
                    int kind = LoxyMaterial.camKind(context.getContentResolver(), place);
                    if (kind == 1) {
                        material = CLEAR;
                    } else if (kind == 3) {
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
        return (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    public static boolean lensSupported() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU;
    }

    // ------------------------------------------------------------------ backdrop helpers

    /**
     * Blur + saturation + luminance chain for a view that draws its own copy of the backdrop (a wallpaper
     * bitmap, a RenderNode of the content behind). Null when the material has no blur.
     */
    public static RenderEffect backdropEffect(Style s, float density) {
        if (s.blurDp <= 0f) return null;
        float r = s.blurDp * density;
        RenderEffect blur = RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP);
        return RenderEffect.createChainEffect(RenderEffect.createColorFilterEffect(colorFilter(s)), blur);
    }

    /** The saturation / luminance part of a material as a colour filter. */
    public static ColorFilter colorFilter(Style s) {
        ColorMatrix m = new ColorMatrix();
        m.setSaturation(s.saturation);
        float off = s.luminance * 255f;
        ColorMatrix lift = new ColorMatrix(new float[] {
                1, 0, 0, 0, off,
                0, 1, 0, 0, off,
                0, 0, 1, 0, off,
                0, 0, 0, 1, 0});
        m.postConcat(lift);
        return new ColorMatrixColorFilter(m);
    }

    /** Applies the material's blur to a whole floating window (dialogs, sheets, the power menu). */
    public static void applyWindowBlur(Window window, Style s, float density) {
        if (window == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return;
        int px = Math.round(s.blurDp * density);
        window.setBackgroundBlurRadius(s.opaque ? 0 : px);
    }

    // ------------------------------------------------------------------ the drawable

    /** Corner styles of {@link GlassDrawable}. */
    public static final int SHAPE_ROUNDED = 0;
    public static final int SHAPE_CAPSULE = 1;
    public static final int SHAPE_CIRCLE = 2;

    /**
     * A material surface. It paints, in order: contact shadow, tint (vertical gradient), film grain, top sheen,
     * lens rim (liquid glass, AGSL), inner rim light and the outer hairline. The blur of what lies behind is
     * not drawn here: windows get it from {@link #applyWindowBlur}, SystemUI panels from its blur utils, and
     * views drawing a backdrop copy from {@link #backdropEffect}.
     */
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
     * flag, [host] gets the place and an outline of [glass]'s shape, and [glass] stops painting its hand-drawn
     * material (binding rule 15 Dec: the real backdrop every frame, never a copy). Otherwise, or with [place] null,
     * the hand-drawn material as before. Returns whether the system glass is on.
     */
    public static boolean systemGlass(View host, GlassDrawable glass, String place) {
        boolean on = false;
        java.lang.reflect.Method m = placeMethod();
        if (m != null) {
            try {
                on = place != null && LoxyMaterial.camKind(host.getContext().getContentResolver(), place) > 0;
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
                o.setEmpty(); // not laid out yet: nothing to shape (a zero-size rebuild would throw)
                return;
            }
            mGlass.setBounds(0, 0, v.getWidth(), v.getHeight());
            mGlass.getOutline(o);
        }
    }

    public static final class GlassDrawable extends Drawable {
        private boolean mSystem;
        private Style mStyle;
        private final float mDensity;
        private int mShape = SHAPE_ROUNDED;
        private float mRadius;
        private float mN = LoxySquircle.N_CARD;
        private int mCorners = LoxySquircle.CORNER_ALL;
        private float mTiltX;
        private float mTiltY = -1f;
        private float mPressed;
        private float mHighlight;
        private int mHighlightColor = Color.WHITE;
        private int mAlpha = 255;
        private boolean mDrawShadow = true;

        private final RectF mRect = new RectF();
        private final RectF mInner = new RectF();
        private final Path mPath = new Path();
        private final Path mInnerPath = new Path();
        private final Paint mShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mGrainPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mSheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mHairPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mLensPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mPressPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private RuntimeShader mLens;
        private boolean mDirty = true;

        public GlassDrawable(Style style, float density) {
            mStyle = style;
            mDensity = density;
            mRadius = 22f * density;
            mRimPaint.setStyle(Paint.Style.STROKE);
            mHairPaint.setStyle(Paint.Style.STROKE);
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

        public void setShadowEnabled(boolean enabled) {
            mDrawShadow = enabled;
            invalidateSelf();
        }

        /** Light direction from the device tilt, each -1..1 (0, -1 = light from the top). */
        public void setTilt(float x, float y) {
            if (x == mTiltX && y == mTiltY) return;
            mTiltX = x;
            mTiltY = y;
            mDirty = true;
            invalidateSelf();
        }

        /** Press amount 0..1 (from the owner's spring): the glass brightens and its rim catches more light. */
        public void setPressed(float amount) {
            if (amount == mPressed) return;
            mPressed = amount;
            invalidateSelf();
        }

        /** A coloured glow inside the glass (active controls), [amount] 0..1. */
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

        @Override
        protected void onBoundsChange(Rect bounds) {
            mDirty = true;
        }

        private void rebuild() {
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) {
                // Not laid out yet (an outline can be asked for before the first layout): nothing to build, and
                // gradients with a zero radius would throw. Stay dirty so the first real size builds everything.
                mRect.set(b.left, b.top, b.left, b.top);
                mPath.reset();
                mInnerPath.reset();
                return;
            }
            float inset = mDrawShadow && mStyle.shadow != 0 ? 0f : 0f;
            mRect.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset);
            float r = getCornerRadius();
            float n = mShape == SHAPE_ROUNDED ? mN : 2f;
            mPath.reset();
            if (mShape == SHAPE_CIRCLE) {
                mPath.addCircle(mRect.centerX(), mRect.centerY(), r, Path.Direction.CW);
            } else {
                LoxySquircle.addRect(mPath, mRect, r, mShape == SHAPE_CAPSULE ? 2f : n,
                        mShape == SHAPE_CAPSULE ? LoxySquircle.CORNER_ALL : mCorners);
            }
            float rimInset = 0.75f * mDensity;
            mInner.set(mRect.left + rimInset, mRect.top + rimInset, mRect.right - rimInset,
                    mRect.bottom - rimInset);
            mInnerPath.reset();
            if (mShape == SHAPE_CIRCLE) {
                mInnerPath.addCircle(mInner.centerX(), mInner.centerY(), r - rimInset, Path.Direction.CW);
            } else {
                LoxySquircle.addRect(mInnerPath, mInner, Math.max(0f, r - rimInset),
                        mShape == SHAPE_CAPSULE ? 2f : n,
                        mShape == SHAPE_CAPSULE ? LoxySquircle.CORNER_ALL : mCorners);
            }

            Style s = mStyle;
            mFillPaint.setShader(new LinearGradient(0f, mRect.top, 0f, mRect.bottom,
                    s.fillTop, s.fillBottom, Shader.TileMode.CLAMP));

            if (s.grain > 0f) {
                mGrainPaint.setShader(new BitmapShader(grain(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
                mGrainPaint.setAlpha(Math.round(255f * s.grain));
                mGrainPaint.setBlendMode(s.dark ? BlendMode.SCREEN : BlendMode.MULTIPLY);
            } else {
                mGrainPaint.setShader(null);
            }

            // Top sheen: the light source follows the tilt; the streak is strongest on the lit side.
            if (s.sheen != 0) {
                float lx = mRect.centerX() + mTiltX * mRect.width() * 0.5f;
                float ly = mRect.top - mRect.height() * (0.15f + 0.35f * Math.max(0f, -mTiltY));
                float reach = Math.max(mRect.width(), mRect.height()) * (s.isLiquid() ? 0.75f : 1.1f);
                mSheenPaint.setShader(new RadialGradient(lx, ly, reach,
                        new int[] {s.sheen, withAlphaScale(s.sheen, 0.35f), 0x00FFFFFF},
                        new float[] {0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            } else {
                mSheenPaint.setShader(null);
            }

            // Inner rim: bright on the side facing the light, faint on the other.
            float stroke = (s.isLiquid() ? 1.2f : 0.9f) * mDensity;
            mRimPaint.setStrokeWidth(stroke);
            float gx = mTiltX * mRect.width() * 0.5f;
            mRimPaint.setShader(new LinearGradient(mRect.centerX() + gx, mRect.top,
                    mRect.centerX() - gx, mRect.bottom,
                    new int[] {s.rimTop, withAlphaScale(s.rimTop, 0.25f), s.rimBottom},
                    new float[] {0f, 0.5f, 1f}, Shader.TileMode.CLAMP));

            mHairPaint.setStrokeWidth(Math.max(1f, 0.5f * mDensity));
            mHairPaint.setColor(s.hairline);

            if (s.shadow != 0) {
                mShadowPaint.setColor(0x01000000);
                mShadowPaint.setShadowLayer(s.shadowDp * mDensity * 0.5f, 0f, s.shadowDp * mDensity * 0.18f,
                        s.shadow);
            }

            if (s.lens && lensSupported()) {
                if (mLens == null) mLens = new RuntimeShader(LENS_SHADER);
                mLens.setFloatUniform("uRect", mRect.left, mRect.top, mRect.right, mRect.bottom);
                mLens.setFloatUniform("uRadius", r);
                mLens.setFloatUniform("uLight", mTiltX, mTiltY);
                mLens.setFloatUniform("uDensity", mDensity);
                mLens.setFloatUniform("uDark", s.dark ? 1f : 0f);
                mLensPaint.setShader(mLens);
            } else {
                mLensPaint.setShader(null);
            }
            mDirty = false;
        }

        /** The system glass is this shape now: paint nothing of the hand-drawn material (see systemGlass). */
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
            Style s = mStyle;
            int save = mAlpha < 255 ? canvas.saveLayerAlpha(null, mAlpha) : canvas.save();
            if (mDrawShadow && s.shadow != 0) {
                canvas.drawPath(mPath, mShadowPaint);
            }
            canvas.drawPath(mPath, mFillPaint);
            canvas.save();
            canvas.clipPath(mPath);
            if (mGrainPaint.getShader() != null) canvas.drawRect(mRect, mGrainPaint);
            if (mHighlight > 0.001f) {
                mPressPaint.setShader(new RadialGradient(mRect.centerX(), mRect.centerY(),
                        Math.max(mRect.width(), mRect.height()) * 0.7f,
                        withAlphaScale(mHighlightColor, 0.55f * mHighlight), 0x00000000, Shader.TileMode.CLAMP));
                canvas.drawRect(mRect, mPressPaint);
            }
            if (mSheenPaint.getShader() != null) canvas.drawRect(mRect, mSheenPaint);
            if (mPressed > 0.001f) {
                mPressPaint.setShader(null);
                mPressPaint.setColor(s.dark ? 0xFFFFFFFF : 0xFFFFFFFF);
                mPressPaint.setAlpha(Math.round(255f * (s.dark ? 0.10f : 0.22f) * mPressed));
                canvas.drawRect(mRect, mPressPaint);
            }
            if (mLensPaint.getShader() != null) canvas.drawRect(mRect, mLensPaint);
            canvas.restore();
            canvas.drawPath(mInnerPath, mRimPaint);
            if (s.hairline != 0) canvas.drawPath(mPath, mHairPaint);
            canvas.restoreToCount(save);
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
            mFillPaint.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /**
     * Lens rim of liquid glass. The surface is a superellipse-ish rounded box (its SDF); near the edge the
     * glass bends light: the side facing the light (uLight, from the tilt) gets a bright refracted band, the
     * opposite side a thin darker band and a faint chromatic fringe, and the centre stays untouched so
     * content seen through the glass keeps its colour. Premultiplied output, drawn over the tint.
     */
    private static final String LENS_SHADER =
            "uniform float4 uRect;\n"
            + "uniform float uRadius;\n"
            + "uniform float2 uLight;\n"
            + "uniform float uDensity;\n"
            + "uniform float uDark;\n"
            + "float sdBox(float2 p, float2 b, float r) {\n"
            + "    float2 q = abs(p) - b + float2(r);\n"
            + "    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;\n"
            + "}\n"
            + "half4 main(float2 xy) {\n"
            + "    float2 c = float2((uRect.x + uRect.z) * 0.5, (uRect.y + uRect.w) * 0.5);\n"
            + "    float2 b = float2((uRect.z - uRect.x) * 0.5, (uRect.w - uRect.y) * 0.5);\n"
            + "    float r = min(uRadius, min(b.x, b.y));\n"
            + "    float2 p = xy - c;\n"
            + "    float d = -sdBox(p, b, r);\n"
            + "    if (d < 0.0) { return half4(0.0); }\n"
            + "    float band = 7.0 * uDensity;\n"
            + "    float edge = 1.0 - smoothstep(0.0, band, d);\n"
            + "    float2 e = float2(1.0, 0.0);\n"
            + "    float2 grad = float2(sdBox(p + e, b, r) - sdBox(p - e, b, r),\n"
            + "                         sdBox(p + e.yx, b, r) - sdBox(p - e.yx, b, r));\n"
            + "    float2 n = normalize(grad + float2(1e-5));\n"
            + "    float2 l = normalize(float2(uLight.x, uLight.y) + float2(1e-5));\n"
            + "    float facing = dot(n, l);\n"
            + "    float lit = smoothstep(-0.1, 0.9, facing);\n"
            + "    float shade = smoothstep(0.2, -0.9, facing);\n"
            + "    float glow = edge * edge * (0.55 * lit);\n"
            + "    float dark = edge * (0.18 + 0.12 * uDark) * shade;\n"
            + "    float fringe = edge * (1.0 - edge) * 0.35;\n"
            + "    float3 col = float3(1.0) * glow;\n"
            + "    col += float3(0.10, 0.25, 0.45) * fringe * lit;\n"
            + "    float a = clamp(glow + fringe * 0.5, 0.0, 1.0);\n"
            + "    float3 outc = col * (1.0 - dark);\n"
            + "    float outa = clamp(a + dark, 0.0, 1.0);\n"
            + "    return half4(outc, outa);\n"
            + "}\n";

    // ------------------------------------------------------------------ helpers

    private static Bitmap sGrain;

    /** 96 x 96 tile of film grain (fixed seed: the same grain everywhere, no shimmer between redraws). */
    static synchronized Bitmap grain() {
        if (sGrain == null) {
            int size = 96;
            int[] px = new int[size * size];
            Random rnd = new Random(0x10C51);
            for (int i = 0; i < px.length; i++) {
                int v = 96 + rnd.nextInt(64);
                int a = 40 + rnd.nextInt(80);
                px[i] = (a << 24) | (v << 16) | (v << 8) | v;
            }
            sGrain = Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888);
        }
        return sGrain;
    }

    /** Multiplies a colour's alpha by [k]. */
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

    /** Matrix for a backdrop bitmap drawn behind a view at [left, top] of a [screenW] wide wallpaper. */
    public static Matrix backdropMatrix(int bitmapW, int bitmapH, int screenW, int screenH, int left, int top) {
        Matrix m = new Matrix();
        float s = Math.max(screenW / (float) bitmapW, screenH / (float) bitmapH);
        m.setScale(s, s);
        m.postTranslate(-left - (bitmapW * s - screenW) / 2f, -top - (bitmapH * s - screenH) / 2f);
        return m;
    }
}
