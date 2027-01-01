/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

/**
 * What every shader that draws glass does in the same way: the glass of a view, the one SurfaceFlinger lays under a window,
 * the one of a free shape and the one in the pictures. Their numbers come from {@link LoxyCam.Look}.
 *
 * <p>Twice in the system: written here, copied into com.android.internal.loxy by Loxy-HQ/tools/cizim/cam_sekil_uret.py.
 */
public final class LoxyGlassCode {
    private LoxyGlassCode() { }

    public static final String COMMON = ""
            // 318.10: words stand on the heavy kind. m > 0: nothing behind it gets lighter than m (white words), m < 0:
            // nothing gets darker than 1 + m (dark words); what is already so stays nearly as it is
            + "half3 legible(half3 c, float m) {\n"
            + "  if (m == 0.0) return c;\n"
            + "  float l = dot(c, half3(0.2126, 0.7152, 0.0722));\n"
            + "  if (m > 0.0) return c * half(m * (1.0 - exp(-l / m)) / max(l, 0.002));\n"
            + "  float dark = 1.0 - l;\n"
            + "  return 1.0 - (1.0 - c) * half(m * (exp(dark / m) - 1.0) / max(dark, 0.002));\n"
            + "}\n"
            // 414: the colour inside. A tone (0 <= a <= 1) lies over what is behind. A colour of its own is the glass's own
            // light: mixing it with a black or a white page is what made every coloured button dull or pale, so it always has
            // its full strength and what lies behind only makes it a little lighter (k.x) or deeper (k.y). Strength 1 + s
            // over dark pages, -s over light ones. 420: a tone alone is white laid over a colour, and that is grey. k.x: how much
            // of the light it adds goes into the colour that is there already (black has none, there it stays white, and the
            // glass is seen). k.y: over a page that is nearly white the glass is white, or it would not be seen either
            + "half3 dye(half3 c, half3 t, float a, float2 k) {\n"
            + "  if (a >= 0.0 && a <= 1.0) {\n"
            + "    float b = dot(c, half3(0.2126, 0.7152, 0.0722));\n"
            + "    a += (1.0 - a) * k.y * smoothstep(0.8, 1.0, b);\n"
            + "    half3 m = mix(c, t, half(a));\n"
            + "    if (k.x <= 0.0) return m;\n"
            + "    float to = dot(m, half3(0.2126, 0.7152, 0.0722));\n"
            + "    half3 own = c * half(min(to / max(b, 0.002), 2.2));\n"
            + "    own += half(to - dot(own, half3(0.2126, 0.7152, 0.0722)));\n"
            + "    return mix(m, own, half(k.x));\n"
            + "  }\n"
            + "  float l = clamp(dot(c, half3(0.2126, 0.7152, 0.0722)), 0.0, 1.0);\n"
            + "  if (a > 1.0) return mix(c, t + (1.0 - t) * half(l * k.x), half(a - 1.0));\n"
            + "  return mix(c, t * half(1.0 - k.y * (1.0 - l)), half(-a));\n"
            + "}\n"
            + "half3 sat(half3 c, float s) {\n"
            + "  half l = dot(c, half3(0.2126, 0.7152, 0.0722));\n"
            + "  return mix(half3(l), c, half(s));\n"
            + "}\n"
            // how far the picture behind is moved at t (0 where the surface starts to turn down, 1 at the edge), as a share of
            // the most: the surface is a part of a circle that ends at the angle a.x is the sine and a.y the cotangent of
            + "float bending(float t, float2 a) {\n"
            + "  float u = t * a.x;\n"
            + "  return u / sqrt(1.0 - u * u) * a.y;\n"
            + "}\n"
            + LoxyLine.CODE;
}
