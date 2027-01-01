/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.annotation.TargetApi;
import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;

import java.util.Locale;

/**
 * Loxy glass renderer shared by the launcher icons and the Settings previews
 * (LOXY_SIMGE_VE_ANIMASYON_SARTNAMESI.md §1). It follows the Icon Composer layer model:
 * a background layer, a foreground layer (or a monochrome glyph) and a glass coat on the icon shape
 * that bends the layers at the edge (refraction, RGB dispersion). The edge itself is the hairline
 * every part of the system has ({@link LoxyEdge}): no rim light, no shadow between the layers
 * (item 419). Everything is computed in "content space": the square [0, size] x [0, size] that the
 * icon shape fills.
 *
 * <p>Three parts:
 * <ul>
 *   <li>{@link Params}: the loxy_icon_* values with their ranges and defaults. What the coat is made of
 *       stands in the glass file ({@link LoxyCam}, [parca.simge_kaplama]).</li>
 *   <li>{@link Program}: the AGSL {@link RuntimeShader} (API 33+) with a rounded shape SDF
 *       (analytic squircle |x|^n + |y|^n, circle, rounded square, or a distance field texture
 *       of any other shape, see {@link #sdfTexture}).</li>
 *   <li>The CPU dual-pass Kawase blur ({@link #kawaseBlur}) used for shared wallpaper textures (the
 *       constitution forbids Gaussian blurs).</li>
 * </ul>
 * Motion is not part of this class: the callers animate the uniforms with springs.
 */
public final class LoxyGlassShader {

    private LoxyGlassShader() { }

    // ------------------------------------------------------------------ values of the keys

    public static final String MODE_DEFAULT = "default";
    public static final String MODE_DARK = "dark";
    public static final String MODE_CLEAR_LIGHT = "clear_light";
    public static final String MODE_CLEAR_DARK = "clear_dark";
    public static final String MODE_TINTED = "tinted";
    public static final String MODE_DUO = "duo";
    public static final String MODE_TRIO = "trio";
    /** White glyph on a flat accent plate, like Pixel's themed icons (no glass coat). */
    public static final String MODE_PIXEL = "pixel";
    /** Item 366: the app's own icon in the shades of one colour ({@link LoxyIconTones}). */
    public static final String MODE_TONES = "tones";
    /**
     * Item 140 (16 Dec): like iOS "Automatic": {@link #MODE_DEFAULT} in the light theme, {@link #MODE_DARK} in the
     * dark theme. The renderers resolve it with the current theme (the theme is part of the icon cache key).
     */
    public static final String MODE_AUTO = "auto";
    /**
     * Item 404.5: like iOS "Clear": the glyph on the system's glass. Drawn as {@link #MODE_CLEAR_LIGHT} or
     * {@link #MODE_CLEAR_DARK}, whichever {@link LoxyKeys#ICON_LIGHT} and the theme say ({@link #settled}); those two are
     * also what older settings hold.
     */
    public static final String MODE_CLEAR = "clear";
    public static final String[] MODES = {
            MODE_DEFAULT, MODE_DARK, MODE_CLEAR, MODE_CLEAR_LIGHT, MODE_CLEAR_DARK, MODE_TINTED, MODE_DUO,
            MODE_TRIO, MODE_PIXEL, MODE_AUTO, MODE_TONES,
    };

    /** Values of {@link LoxyKeys#ICON_LIGHT}: whether clear and one-colour icons are light or dark ones. */
    public static final String LIGHT_AUTO = "auto";
    public static final String LIGHT_LIGHT = "light";
    public static final String LIGHT_DARK = "dark";

    /** Whether icons that can be either are the dark ones: chosen, or as the theme ({@code night}) is. */
    public static boolean dark(String light, boolean night) {
        return LIGHT_DARK.equals(light) || !LIGHT_LIGHT.equals(light) && night;
    }

    /** The mode as it is drawn now: "auto" and "clear" stand for one of two others. */
    public static String settled(String mode, String light, boolean night) {
        if (MODE_AUTO.equals(mode)) return night ? MODE_DARK : MODE_DEFAULT;
        if (MODE_CLEAR.equals(mode)) return dark(light, night) ? MODE_CLEAR_DARK : MODE_CLEAR_LIGHT;
        return mode;
    }

    /** Whether the plates of [mode] are the system's glass. */
    public static boolean isClear(String mode) {
        return MODE_CLEAR.equals(mode) || MODE_CLEAR_LIGHT.equals(mode) || MODE_CLEAR_DARK.equals(mode);
    }

    /** How much of its tone (0..1) the glass of a clear icon has; {@code dark}: of the dark ones. */
    public static float clearTone(LoxyCam cam, boolean dark) {
        final String at = dark ? "parca.simge.koyu_" : "parca.simge.acik_";
        final float most = cam.share(at + "en_cok");
        return clamp01(most - (most - cam.share(at + "en_az")) * cam.share("parca.simge.saydamlik"));
    }

    /**
     * How much of it the plain plate of a clear icon has where there is no glass to lie on (the drawer, an open folder):
     * {@code white}: a light one under a white sign.
     */
    public static float clearVeil(LoxyCam cam, boolean dark, boolean white) {
        return clamp01(cam.share(dark ? "parca.simge.duz_koyu" : white ? "parca.simge.duz_acik" : "parca.simge.duz_koyu_isaret"));
    }

    /** Shape kinds of {@link Program#setShape}. */
    public static final int SHAPE_SQUIRCLE = 0;
    public static final int SHAPE_CIRCLE = 1;
    public static final int SHAPE_ROUNDED_SQUARE = 2;
    public static final int SHAPE_TEXTURE = 3;

    /** Superellipse exponent of the Loxy G2 icon squircle. */
    public static final float SQUIRCLE_N = LoxySquircle.N_ICON;

    /** The coat's own section in the glass file. */
    private static final String COAT = "simge_kaplama";

    /** A transparent shader for the unused inputs. */
    private static final Shader EMPTY = new LinearGradient(0f, 0f, 1f, 1f,
            Color.TRANSPARENT, Color.TRANSPARENT, Shader.TileMode.CLAMP);

    /** True when the AGSL program can be used on this device (API 33+). */
    public static boolean isSupported() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU;
    }

    // ------------------------------------------------------------------ parameters

    /** What the user chose for the icons. Fractions are 0..1. */
    public static final class Params {
        public String mode = MODE_DUO;
        /** Clear and one-colour icons: light, dark or as the theme is. */
        public String light = LIGHT_AUTO;
        /** Tones: 0 deep .. 0.5 the colour itself .. 1 pale. */
        public float shade = 0.50f;
        /** Tones: 1 only the colour, less lets the icon's own colours through. */
        public float strength = 1f;
        public boolean glass = false;
        public float depth = 0.40f;
        public float tilt = 0f;
        /** Loxy quality tier 0 (ultra) .. 3 (performance). */
        public int tier = 0;

        /** Reads every loxy_icon_* key; malformed values keep their default. */
        public static Params read(ContentResolver cr) {
            Params p = new Params();
            p.mode = oneOf(str(cr, LoxyKeys.ICON_MODE, null), null, MODES);
            if (p.mode == null) {
                // Legacy loxy_icon_recolor (off|mono|duotone|glass) when no mode was chosen.
                String legacy = str(cr, LoxyKeys.ICON_RECOLOR, "off");
                switch (legacy) {
                    case "mono": p.mode = MODE_TINTED; break;
                    case "duotone": p.mode = MODE_DUO; break;
                    case "glass": p.mode = MODE_CLEAR_DARK; break;
                    // Flat two-colour squircles by default (user decision 10 Nov).
                    default: p.mode = MODE_DUO; break;
                }
            }
            p.light = oneOf(str(cr, LoxyKeys.ICON_LIGHT, LIGHT_AUTO), LIGHT_AUTO, LIGHT_AUTO, LIGHT_LIGHT, LIGHT_DARK);
            p.shade = intOf(cr, LoxyKeys.ICON_SHADE, 50, 0, 100) / 100f;
            p.strength = intOf(cr, LoxyKeys.ICON_STRENGTH, 100, 0, 100) / 100f;
            p.glass = intOf(cr, LoxyKeys.ICON_GLASS, 0, 0, 1) != 0;
            p.depth = intOf(cr, LoxyKeys.ICON_DEPTH, 40, 0, 100) / 100f;
            p.tilt = intOf(cr, LoxyKeys.ICON_TILT, 0, 0, 100) / 100f;
            p.tier = intOf(cr, LoxyKeys.QUALITY_TIER, 0, 0, 3);
            return p;
        }

        public boolean isClearMode() {
            return isClear(mode);
        }

        public boolean usesGlyph() {
            return MODE_TINTED.equals(mode) || MODE_DUO.equals(mode) || MODE_TRIO.equals(mode)
                    || MODE_PIXEL.equals(mode) || isClearMode();
        }

        /**
         * The colour modes (tinted, duo, trio, pixel) are flat plates with a glyph: no coat ("efekt
         * yok", user decision 10 Nov).
         */
        public boolean flat() {
            return MODE_PIXEL.equals(mode) || MODE_TINTED.equals(mode) || MODE_DUO.equals(mode)
                    || MODE_TRIO.equals(mode) || MODE_TONES.equals(mode);
        }

        /** True when the glass coat is drawn (always in the clear modes). */
        public boolean coatOn() {
            return isClearMode() || (glass && !flat());
        }

        /** Weak GPU: no refraction, dispersion or tilt; clear modes become opaque acrylic. */
        public boolean lowTier() {
            return tier >= 2;
        }

        /**
         * How far the icon answers the phone being tilted. A flat plate has no light that could
         * move: counted as tilting, its icons were drawn live and every one of them, name and
         * all, was drawn again in each frame of an opening app (item 356.8).
         */
        public float tiltEffective() {
            return lowTier() || flat() ? 0f : tilt;
        }

        /** Stable text of every value; part of the launcher icon cache key. */
        public String hash() {
            // the filter knows no glass: only its own two values and the line make another icon
            if (MODE_TONES.equals(mode)) {
                return String.format(Locale.ROOT, "%s|%.2f|%.2f|%.2f|%s", mode, shade, strength, tilt,
                        LoxyCam.now().state("cizgi."));
            }
            return String.format(Locale.ROOT, "%s|g%d|%.2f|%.2f|%d|%s", mode, glass ? 1 : 0, depth, tilt, tier,
                    LoxyCam.now().state("cizgi.", "malzeme.", "cam.", "kucuk.", "parca.simge"));
        }

        public Params copy() {
            Params p = new Params();
            p.mode = mode;
            p.light = light;
            p.shade = shade;
            p.strength = strength;
            p.glass = glass;
            p.depth = depth;
            p.tilt = tilt;
            p.tier = tier;
            return p;
        }

        private static String str(ContentResolver cr, String key, String def) {
            try {
                return LoxyKeys.getString(cr, key, def);
            } catch (RuntimeException e) {
                return def;
            }
        }

        private static int intOf(ContentResolver cr, String key, int def, int min, int max) {
            String v = str(cr, key, null);
            if (v == null) {
                return def;
            }
            try {
                int i = Math.round(Float.parseFloat(v.trim()));
                return Math.max(min, Math.min(max, i));
            } catch (NumberFormatException e) {
                return def;
            }
        }

        private static String oneOf(String value, String def, String... allowed) {
            if (value == null) {
                return def;
            }
            String v = value.trim().toLowerCase(Locale.ROOT);
            for (String a : allowed) {
                if (a.equals(v)) {
                    return a;
                }
            }
            return def;
        }
    }

    // ------------------------------------------------------------------ geometry helpers

    /** Scale of the foreground layer over the background (layer separation, loxy_icon_depth). */
    public static float foregroundScale(Params p) {
        return 1f + 0.045f * p.depth;
    }

    // ------------------------------------------------------------------ AGSL program

    /**
     * AGSL source. Coordinates are content space (the icon shape fills [0, uSize]). Children:
     * uBg background layer, uFg foreground layer / coloured glyph, uBackdrop blurred wallpaper
     * (clear modes), uSdf distance field texture (generic shapes). All colours are premultiplied.
     */
    public static final String AGSL = LoxyGlassCode.COMMON
            + "uniform float2 uSize;\n"
            + "uniform float uPx;\n"
            // x kind, y squircle n / corner ratio, z sdf texture scale, w sdf range
            + "uniform float4 uShape;\n"
            // x use backdrop, y tint amount, z foreground alpha, w unused
            + "uniform float4 uPlate;\n"
            + "uniform float4 uTint;\n"
            // the edge's hairline (LoxyLine.CODE): width in output pixels, where it is lit, where it is not, its fall
            + "uniform float4 uLine;\n"
            // the coat's lens, as the glass has it: its rim and how far it bends (output pixels, 0 = no coat), its angle
            + "uniform float4 uLens;\n"
            + "uniform float uSplit;\n"
            // xy foreground offset px, z foreground scale, w unused
            + "uniform float4 uFgXform;\n"
            + "uniform shader uSdf;\n"
            + "uniform shader uBg;\n"
            + "uniform shader uFg;\n"
            + "uniform shader uBackdrop;\n"
            + "\n"
            + "float sdRoundBox(float2 q, float a, float r) {\n"
            + "    float2 k = abs(q) - float2(a - r);\n"
            + "    return length(max(k, float2(0.0))) + min(max(k.x, k.y), 0.0) - r;\n"
            + "}\n"
            + "\n"
            // First order distance to |x|^n + |y|^n = a^n (exact on the axes).
            + "float sdSquircle(float2 q, float a, float n) {\n"
            + "    float2 u = max(abs(q) / a, float2(0.0001));\n"
            + "    float s = pow(u.x, n) + pow(u.y, n);\n"
            + "    float g = pow(s, 1.0 / n);\n"
            + "    float2 gr = float2(pow(u.x, n - 1.0), pow(u.y, n - 1.0)) / pow(g, n - 1.0);\n"
            + "    return (g - 1.0) * a / max(length(gr), 0.0001);\n"
            + "}\n"
            + "\n"
            + "float analyticSdf(float2 q) {\n"
            + "    float a = uSize.x * 0.5;\n"
            + "    if (uShape.x > 1.5) {\n"
            + "        return sdRoundBox(q, a, clamp(uShape.y, 0.0, 1.0) * a);\n"
            + "    } else if (uShape.x > 0.5) {\n"
            + "        return length(q) - a;\n"
            + "    }\n"
            + "    return sdSquircle(q, a, uShape.y);\n"
            + "}\n"
            + "\n"
            // x: signed distance (content px, negative inside), yz: outward unit normal.
            + "float3 shapeSdf(float2 p) {\n"
            + "    float2 q = p - uSize * 0.5;\n"
            + "    if (uShape.x > 2.5) {\n"
            + "        float4 t = float4(uSdf.eval(p * uShape.z));\n"
            + "        float v = t.r * 2.0 - 1.0;\n"
            + "        float d = sign(v) * v * v * uShape.w;\n"
            + "        float2 nt = t.gb * 2.0 - 1.0;\n"
            + "        float lt = length(nt);\n"
            + "        float2 n1 = lt > 0.001 ? nt / lt : normalize(q + float2(0.0001));\n"
            + "        return float3(d, n1);\n"
            + "    }\n"
            + "    float d0 = analyticSdf(q);\n"
            + "    float2 g = float2(analyticSdf(q + float2(0.5, 0.0))\n"
            + "            - analyticSdf(q - float2(0.5, 0.0)),\n"
            + "            analyticSdf(q + float2(0.0, 0.5)) - analyticSdf(q - float2(0.0, 0.5)));\n"
            + "    float gl = length(g);\n"
            + "    float2 n2 = gl > 0.00001 ? g / gl : normalize(q + float2(0.0001));\n"
            + "    return float3(d0, n2);\n"
            + "}\n"
            + "\n"
            + "float4 layer(float2 q) {\n"
            + "    float4 base = float4(0.0);\n"
            + "    if (uPlate.x > 0.5) {\n"
            + "        float4 b = float4(uBackdrop.eval(q));\n"
            + "        base = float4(mix(b.rgb, uTint.rgb, uPlate.y), 1.0);\n"
            + "    } else {\n"
            + "        base = float4(uBg.eval(q));\n"
            + "    }\n"
            + "    float2 c = uSize * 0.5;\n"
            + "    float2 fq = (q - c - uFgXform.xy) / uFgXform.z + c;\n"
            + "    float4 f = float4(uFg.eval(fq)) * uPlate.z;\n"
            + "    return f + base * (1.0 - f.a);\n"
            + "}\n"
            + "\n"
            + "half4 main(float2 p) {\n"
            + "    float3 s = shapeSdf(p);\n"
            + "    float d = s.x;\n"
            + "    float2 n = s.yz;\n"
            + "    float cov = clamp(0.5 - d / uPx, 0.0, 1.0);\n"
            + "    if (cov <= 0.0) {\n"
            + "        return half4(0.0);\n"
            + "    }\n"
            + "    float move = uLens.x > 0.0\n"
            + "            ? bending(clamp(1.0 + d / (uLens.x * uPx), 0.0, 1.0), uLens.zw) * uLens.y * uPx : 0.0;\n"
            + "    float2 off = -n * move;\n"
            + "    float4 col = layer(p + off);\n"
            + "    float2 sp = n * move * 0.2 * uSplit;\n"
            + "    if (move * uSplit > 0.2 * uPx) {\n"
            + "        col.r = layer(p + off - sp).r;\n"
            + "        col.b = layer(p + off + sp).b;\n"
            + "    }\n"
            + "    float band = clamp(uLine.x + d / uPx + 0.5, 0.0, 1.0);\n"
            + "    float4 h = float4(hairline(n, uLine.y, uLine.z, uLine.w)) * band;\n"
            + "    return half4((h + col * (1.0 - h.a)) * cov);\n"
            + "}\n";

    /**
     * The AGSL program with typed setters. Not thread safe; one instance per drawing site.
     * Every input shader defaults to transparent, so a caller sets only what it uses.
     */
    @TargetApi(Build.VERSION_CODES.TIRAMISU)
    public static final class Program {
        private final RuntimeShader mShader;
        private float mPx = 1f;

        public Program() {
            mShader = new RuntimeShader(AGSL);
            mShader.setInputShader("uSdf", EMPTY);
            mShader.setInputShader("uBg", EMPTY);
            mShader.setInputShader("uFg", EMPTY);
            mShader.setInputShader("uBackdrop", EMPTY);
            mShader.setFloatUniform("uTint", 0f, 0f, 0f, 1f);
            mShader.setFloatUniform("uFgXform", 0f, 0f, 1f, 0f);
            mShader.setFloatUniform("uPlate", 0f, 0f, 1f, 0f);
            mShader.setFloatUniform("uLens", 0f, 0f, 0f, 1f);
            mShader.setFloatUniform("uSplit", 0f);
            mShader.setFloatUniform("uLine", 0f, 0f, 0f, 1f);
            mShader.setFloatUniform("uShape", SHAPE_SQUIRCLE, SQUIRCLE_N, 1f, 1f);
            mShader.setFloatUniform("uSize", 1f, 1f);
            mShader.setFloatUniform("uPx", 1f);
        }

        public RuntimeShader shader() {
            return mShader;
        }

        /**
         * @param size content size (the shape fills [0, size])
         * @param pxSize one output pixel in content units (anti aliasing width)
         */
        public void setSize(float size, float pxSize) {
            mPx = Math.max(0.05f, pxSize);
            mShader.setFloatUniform("uSize", size, size);
            mShader.setFloatUniform("uPx", mPx);
        }

        /** Analytic shape: {@link #SHAPE_SQUIRCLE} (param = n), circle, rounded square (ratio). */
        public void setShape(int kind, float param) {
            mShader.setFloatUniform("uShape", kind, param, 1f, 1f);
            mShader.setInputShader("uSdf", EMPTY);
        }

        /**
         * Generic shape from {@link #sdfTexture}: {@code texScale} texture px per content px,
         * {@code range} the content distance encoded by the texture ({@link #SDF_RANGE} x size).
         */
        public void setShapeTexture(Shader sdf, float texScale, float range) {
            mShader.setFloatUniform("uShape", SHAPE_TEXTURE, 0f, texScale, range);
            mShader.setInputShader("uSdf", sdf);
        }

        public void setLayers(Shader bg, Shader fg) {
            mShader.setInputShader("uBg", bg != null ? bg : EMPTY);
            mShader.setInputShader("uFg", fg != null ? fg : EMPTY);
        }

        /** Clear modes: the plate is the backdrop mixed with {@code tint} by {@code amount}. */
        public void setPlate(Shader backdrop, int tint, float amount, float fgAlpha) {
            if (backdrop != null) {
                mShader.setInputShader("uBackdrop", backdrop);
                mShader.setFloatUniform("uPlate", 1f, clamp01(amount), clamp01(fgAlpha), 0f);
            } else {
                mShader.setInputShader("uBackdrop", EMPTY);
                mShader.setFloatUniform("uPlate", 0f, 0f, clamp01(fgAlpha), 0f);
            }
            mShader.setFloatUniform("uTint", Color.red(tint) / 255f, Color.green(tint) / 255f,
                    Color.blue(tint) / 255f, 1f);
        }

        /**
         * Glass coat and edge, after {@link #setSize}.
         *
         * @param size content size
         * @param ground the colour of the plate at its edge ({@link LoxyIconPlate#rim})
         * @param unit output pixels of one dp
         * @param fgDx foreground parallax offset x (content px)
         * @param fgDy foreground parallax offset y (content px)
         */
        public void setGlass(Params p, float size, int ground, float unit, float fgDx, float fgDy) {
            float[] line = LoxyEdge.numbers(ground, unit);
            mShader.setFloatUniform("uLine", line[0], line[1], line[2], line[3]);
            if (p.coatOn() && !p.lowTier()) {
                LoxyCam.Look l = LoxyCam.now().glass(COAT, LoxyCam.CLEAR).box(size / 2f / mPx, unit, false,
                        LoxyCam.GROUND_NONE, 0, LoxyGlassHue.NEUTRAL);
                mShader.setFloatUniform("uLens", l.rim, l.bend, l.sin, l.cot);
                mShader.setFloatUniform("uSplit", l.split);
            } else {
                mShader.setFloatUniform("uLens", 0f, 0f, 0f, 1f);
                mShader.setFloatUniform("uSplit", 0f);
            }
            mShader.setFloatUniform("uFgXform", fgDx, fgDy, foregroundScale(p), 0f);
        }
    }

    // ------------------------------------------------------------------ shape distance field

    /** Distance range encoded by {@link #sdfTexture}, as a share of the content size. */
    public static final float SDF_RANGE = 0.5f;

    /**
     * Distance field texture of {@code shape} (a path in [0, size] content space) at
     * {@code texSize}: R = signed distance (sqrt encoded, 0.5 = edge, negative inside),
     * G / B = outward normal. Opaque ARGB_8888, sample it with linear filtering and decode as
     * in the shader: {@code v = r * 2 - 1; d = sign(v) * v * v * range}.
     */
    public static Bitmap sdfTexture(Path shape, float size, int texSize) {
        int n = Math.max(8, texSize);
        Bitmap mask = Bitmap.createBitmap(n, n, Bitmap.Config.ALPHA_8);
        Canvas c = new Canvas(mask);
        c.scale(n / size, n / size);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        c.drawPath(shape, paint);
        c.setBitmap(null);
        int count = n * n;
        byte[] alpha = new byte[count];
        java.nio.ByteBuffer buf = java.nio.ByteBuffer.wrap(alpha);
        mask.copyPixelsToBuffer(buf);
        mask.recycle();

        // Exact squared Euclidean distance transforms of the outside and inside pixels.
        float[] toInside = new float[count];
        float[] toOutside = new float[count];
        final float inf = 1e20f;
        for (int i = 0; i < count; i++) {
            boolean in = (alpha[i] & 0xFF) >= 128;
            toInside[i] = in ? 0f : inf;
            toOutside[i] = in ? inf : 0f;
        }
        edt2d(toInside, n);
        edt2d(toOutside, n);

        float texPerContent = n / size;
        float range = SDF_RANGE * size;
        float[] dist = new float[count];
        for (int i = 0; i < count; i++) {
            // Distance in texture px, then refined at the edge with the coverage.
            float a = (alpha[i] & 0xFF) / 255f;
            float d;
            if (a > 0f && a < 1f) {
                d = 0.5f - a;
            } else if (a >= 1f) {
                d = 0.5f - (float) Math.sqrt(toOutside[i]);
            } else {
                d = (float) Math.sqrt(toInside[i]) - 0.5f;
            }
            dist[i] = d / texPerContent;
        }
        int[] px = new int[count];
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                int i = y * n + x;
                float gx = dist[y * n + Math.min(n - 1, x + 1)] - dist[y * n + Math.max(0, x - 1)];
                float gy = dist[Math.min(n - 1, y + 1) * n + x] - dist[Math.max(0, y - 1) * n + x];
                float gl = (float) Math.sqrt(gx * gx + gy * gy);
                if (gl > 1e-6f) {
                    gx /= gl;
                    gy /= gl;
                }
                float v = Math.max(-1f, Math.min(1f, dist[i] / range));
                float e = 0.5f + 0.5f * Math.signum(v) * (float) Math.sqrt(Math.abs(v));
                px[i] = Color.argb(255, to8(e), to8(gx * 0.5f + 0.5f), to8(gy * 0.5f + 0.5f));
            }
        }
        Bitmap out = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
        out.setPixels(px, 0, n, 0, 0, n, n);
        return out;
    }

    private static int to8(float v) {
        return Math.max(0, Math.min(255, Math.round(v * 255f)));
    }

    /** Felzenszwalb-Huttenlocher squared distance transform, rows then columns. */
    static void edt2d(float[] grid, int n) {
        float[] f = new float[n];
        float[] d = new float[n];
        int[] v = new int[n];
        float[] z = new float[n + 1];
        for (int x = 0; x < n; x++) {
            for (int y = 0; y < n; y++) {
                f[y] = grid[y * n + x];
            }
            edt1d(f, d, v, z, n);
            for (int y = 0; y < n; y++) {
                grid[y * n + x] = d[y];
            }
        }
        for (int y = 0; y < n; y++) {
            System.arraycopy(grid, y * n, f, 0, n);
            edt1d(f, d, v, z, n);
            System.arraycopy(d, 0, grid, y * n, n);
        }
    }

    private static void edt1d(float[] f, float[] d, int[] v, float[] z, int n) {
        int k = 0;
        v[0] = 0;
        z[0] = -Float.MAX_VALUE;
        z[1] = Float.MAX_VALUE;
        for (int q = 1; q < n; q++) {
            float s = ((f[q] + q * q) - (f[v[k]] + v[k] * v[k])) / (2f * q - 2f * v[k]);
            while (s <= z[k]) {
                k--;
                s = ((f[q] + q * q) - (f[v[k]] + v[k] * v[k])) / (2f * q - 2f * v[k]);
            }
            k++;
            v[k] = q;
            z[k] = s;
            z[k + 1] = Float.MAX_VALUE;
        }
        k = 0;
        for (int q = 0; q < n; q++) {
            while (z[k + 1] < q) {
                k++;
            }
            float dq = q - v[k];
            d[q] = dq * dq + f[v[k]];
        }
    }

    // ------------------------------------------------------------------ Kawase blur (CPU)

    /**
     * Dual-pass Kawase blur (dual filtering: down-sampling passes with a 5 tap kernel, then
     * up-sampling passes with an 8 tap kernel) of a software bitmap. Returns a new ARGB_8888
     * bitmap of the source size. Meant for small textures (a quarter of the screen or less).
     *
     * @param iterations number of down / up pass pairs (1..6)
     * @param offset kernel offset in pixels of each pass (1 = classic)
     */
    public static Bitmap kawaseBlur(Bitmap src, int iterations, float offset) {
        int w = src.getWidth();
        int h = src.getHeight();
        Bitmap soft = src.getConfig() == Bitmap.Config.ARGB_8888 ? src
                : src.copy(Bitmap.Config.ARGB_8888, false);
        int[] px = new int[w * h];
        soft.getPixels(px, 0, w, 0, 0, w, h);
        float[] img = new float[w * h * 4];
        for (int i = 0; i < w * h; i++) {
            int c = px[i];
            img[i * 4] = (c >>> 16) & 0xFF;
            img[i * 4 + 1] = (c >>> 8) & 0xFF;
            img[i * 4 + 2] = c & 0xFF;
            img[i * 4 + 3] = (c >>> 24) & 0xFF;
        }
        int it = Math.max(1, Math.min(6, iterations));
        int[] ws = new int[it + 1];
        int[] hs = new int[it + 1];
        float[][] levels = new float[it + 1][];
        ws[0] = w;
        hs[0] = h;
        levels[0] = img;
        for (int i = 1; i <= it; i++) {
            ws[i] = Math.max(1, ws[i - 1] / 2);
            hs[i] = Math.max(1, hs[i - 1] / 2);
            levels[i] = kawaseDown(levels[i - 1], ws[i - 1], hs[i - 1], ws[i], hs[i], offset);
        }
        float[] cur = levels[it];
        for (int i = it - 1; i >= 0; i--) {
            cur = kawaseUp(cur, ws[i + 1], hs[i + 1], ws[i], hs[i], offset);
        }
        for (int i = 0; i < w * h; i++) {
            int r = Math.max(0, Math.min(255, Math.round(cur[i * 4])));
            int g = Math.max(0, Math.min(255, Math.round(cur[i * 4 + 1])));
            int b = Math.max(0, Math.min(255, Math.round(cur[i * 4 + 2])));
            int a = Math.max(0, Math.min(255, Math.round(cur[i * 4 + 3])));
            px[i] = (a << 24) | (r << 16) | (g << 8) | b;
        }
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        out.setPixels(px, 0, w, 0, 0, w, h);
        if (soft != src) {
            soft.recycle();
        }
        return out;
    }

    /** Bilinear sample (clamped) of channel {@code ch} at pixel coordinates (x, y). */
    private static float sample(float[] img, int w, int h, float x, float y, int ch) {
        x = Math.max(0f, Math.min(w - 1f, x - 0.5f));
        y = Math.max(0f, Math.min(h - 1f, y - 0.5f));
        int x0 = (int) x;
        int y0 = (int) y;
        int x1 = Math.min(w - 1, x0 + 1);
        int y1 = Math.min(h - 1, y0 + 1);
        float fx = x - x0;
        float fy = y - y0;
        float a = img[(y0 * w + x0) * 4 + ch];
        float b = img[(y0 * w + x1) * 4 + ch];
        float c = img[(y1 * w + x0) * 4 + ch];
        float d = img[(y1 * w + x1) * 4 + ch];
        return (a + (b - a) * fx) * (1f - fy) + (c + (d - c) * fx) * fy;
    }

    private static float[] kawaseDown(float[] src, int sw, int sh, int dw, int dh, float off) {
        float[] dst = new float[dw * dh * 4];
        float sx = sw / (float) dw;
        float sy = sh / (float) dh;
        for (int y = 0; y < dh; y++) {
            for (int x = 0; x < dw; x++) {
                float cx = (x + 0.5f) * sx;
                float cy = (y + 0.5f) * sy;
                for (int ch = 0; ch < 4; ch++) {
                    float sum = sample(src, sw, sh, cx, cy, ch) * 4f
                            + sample(src, sw, sh, cx - off, cy - off, ch)
                            + sample(src, sw, sh, cx + off, cy - off, ch)
                            + sample(src, sw, sh, cx - off, cy + off, ch)
                            + sample(src, sw, sh, cx + off, cy + off, ch);
                    dst[(y * dw + x) * 4 + ch] = sum / 8f;
                }
            }
        }
        return dst;
    }

    private static float[] kawaseUp(float[] src, int sw, int sh, int dw, int dh, float off) {
        float[] dst = new float[dw * dh * 4];
        float sx = sw / (float) dw;
        float sy = sh / (float) dh;
        float o = off;
        for (int y = 0; y < dh; y++) {
            for (int x = 0; x < dw; x++) {
                float cx = (x + 0.5f) * sx;
                float cy = (y + 0.5f) * sy;
                for (int ch = 0; ch < 4; ch++) {
                    float sum = sample(src, sw, sh, cx - 2f * o, cy, ch)
                            + sample(src, sw, sh, cx + 2f * o, cy, ch)
                            + sample(src, sw, sh, cx, cy - 2f * o, ch)
                            + sample(src, sw, sh, cx, cy + 2f * o, ch)
                            + 2f * sample(src, sw, sh, cx - o, cy - o, ch)
                            + 2f * sample(src, sw, sh, cx + o, cy - o, ch)
                            + 2f * sample(src, sw, sh, cx - o, cy + o, ch)
                            + 2f * sample(src, sw, sh, cx + o, cy + o, ch);
                    dst[(y * dw + x) * 4 + ch] = sum / 12f;
                }
            }
        }
        return dst;
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }
}
