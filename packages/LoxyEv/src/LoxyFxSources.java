/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

/**
 * AGSL sources of the lock screen effects, copied from SystemUI (loxy/fx/LoxyFxShaders.kt and
 * LoxyUnlockFx.kt) by D:/Loxy-HQ/tools/settings/gen_loxy_fx_sources.py, so Settings' previews
 * draw the same shaders as the lock screen. Generated: edit the SystemUI sources and re-run.
 */
public final class LoxyFxSources {
    private LoxyFxSources() {}

    public static final String PRELUDE =
            "\n"
            + "        uniform float2 uRes;\n"
            + "        uniform float2 uOrigin;\n"
            + "        uniform float uP;\n"
            + "        uniform float uFade;\n"
            + "        uniform float uAux;\n"
            + "        uniform float uScan;\n"
            + "        uniform float uSize;\n"
            + "        uniform float uDp;\n"
            + "        uniform float2 uDir;\n"
            + "        uniform float4 uC1;\n"
            + "        uniform float4 uC2;\n"
            + "\n"
            + "        const float PI = 3.14159265;\n"
            + "        const float TAU = 6.2831853;\n"
            + "\n"
            + "        float hash1(float2 q) { return fract(sin(dot(q, float2(127.1, 311.7))) * 43758.5453); }\n"
            + "        float vnoise(float2 q) {\n"
            + "          float2 i = floor(q);\n"
            + "          float2 f = fract(q);\n"
            + "          float2 u = f * f * (3.0 - 2.0 * f);\n"
            + "          float a = hash1(i);\n"
            + "          float b = hash1(i + float2(1.0, 0.0));\n"
            + "          float c = hash1(i + float2(0.0, 1.0));\n"
            + "          float d = hash1(i + float2(1.0, 1.0));\n"
            + "          return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);\n"
            + "        }\n"
            + "        float band(float d, float r, float w) {\n"
            + "          float x = (d - r) / max(w, 0.001);\n"
            + "          return exp(-x * x);\n"
            + "        }\n"
            + "        float sdSeg(float2 p, float2 a, float2 b) {\n"
            + "          float2 pa = p - a;\n"
            + "          float2 ba = b - a;\n"
            + "          float h = clamp(dot(pa, ba) / max(dot(ba, ba), 0.0001), 0.0, 1.0);\n"
            + "          return length(pa - ba * h);\n"
            + "        }\n"
            + "        float sdBox(float2 q, float2 hs, float r) {\n"
            + "          r = min(r, min(hs.x, hs.y));\n"
            + "          float2 k = abs(q) - hs + r;\n"
            + "          return length(max(k, 0.0)) + min(max(k.x, k.y), 0.0) - r;\n"
            + "        }\n"
            + "        // Clockwise angle from 12 o'clock, 0..1 (screen y grows downwards).\n"
            + "        float clock01(float2 d) {\n"
            + "          float a = atan(d.x, -d.y);\n"
            + "          return a < 0.0 ? a / TAU + 1.0 : a / TAU;\n"
            + "        }\n"
            + "        float checkMark(float2 q, float s, float w) {\n"
            + "          float2 k = q / s;\n"
            + "          float d = min(sdSeg(k, float2(-0.55, 0.02), float2(-0.16, 0.42)),\n"
            + "                        sdSeg(k, float2(-0.16, 0.42), float2(0.58, -0.38))) * s;\n"
            + "          return smoothstep(w, w * 0.45, d);\n"
            + "        }\n"
            + "        half4 glow(float3 e) {\n"
            + "          e = clamp(e, 0.0, 1.0);\n"
            + "          float a = max(e.r, max(e.g, e.b));\n"
            + "          return half4(half3(e), half(a));\n"
            + "        }\n"
            + "        half4 paint(float3 c, float a) {\n"
            + "          a = clamp(a, 0.0, 1.0);\n"
            + "          return half4(half3(clamp(c, 0.0, 1.0) * a), half(a));\n"
            + "        }\n"
            + "        ";

    public static final String FP_PRESSURE =
            PRELUDE
            + "\n"
            + "            half4 main(float2 p) {\n"
            + "              float r = length(p - uOrigin);\n"
            + "              float k = clamp(uP, 0.0, 1.0);\n"
            + "              float rr = uSize * mix(0.72, 1.9, uP);\n"
            + "              float ring = band(r, rr, (1.8 + 3.5 * k) * uDp) * (1.0 - 0.65 * k);\n"
            + "              float inner = exp(-r * r / (uSize * uSize * 0.8)) * (1.0 - k) * 0.35;\n"
            + "              float3 e = mix(float3(1.0), uC1.rgb, 0.45) * ring * 0.85 + uC1.rgb * inner;\n"
            + "              return glow(e * uFade);\n"
            + "            }\n"
            + "            ";

    public static final String FP_PRISM =
            PRELUDE
            + "\n"
            + "            half4 main(float2 p) {\n"
            + "              float2 d = p - uOrigin;\n"
            + "              float r = length(d);\n"
            + "              float far = length(max(uOrigin, uRes - uOrigin));\n"
            + "              float k = clamp(uP, 0.0, 1.0);\n"
            + "              float rad = mix(uSize * 0.9, far * 0.8, uP);\n"
            + "              float w = (6.0 + 22.0 * k) * uDp;\n"
            + "              float sp = (3.0 + 9.0 * k) * uDp;\n"
            + "              float3 e = float3(band(r, rad + sp, w), band(r, rad, w), band(r, rad - sp, w));\n"
            + "              e *= float3(1.0, 0.78, 1.0) * (0.95 - 0.55 * k);\n"
            + "              // thin white leading edge, like light on the rim of a lens\n"
            + "              e += float3(band(r, rad + sp * 1.8, 1.4 * uDp) * 0.45 * (1.0 - k));\n"
            + "              float core = exp(-r * r / (uSize * uSize * 2.5)) * (1.0 - k);\n"
            + "              e += mix(float3(1.0), uC1.rgb, 0.4) * core * 0.8;\n"
            + "              return glow(e * uFade);\n"
            + "            }\n"
            + "            ";

    public static final String FP_CYBER =
            PRELUDE
            + "\n"
            + "            half4 main(float2 p) {\n"
            + "              float2 d = p - uOrigin;\n"
            + "              float r = length(d);\n"
            + "              float a = atan(d.y, d.x);\n"
            + "              float n = 18.0;\n"
            + "              float sct = floor((a / TAU + 0.5) * n);\n"
            + "              float rnd = hash1(float2(sct, 3.0));\n"
            + "              float ang = (sct + 0.5) / n * TAU - PI;\n"
            + "              float lineDist = abs(sin(a - ang)) * r;\n"
            + "              float len = mix(uSize, uSize * (2.6 + 4.5 * rnd), clamp(uP, 0.0, 1.2));\n"
            + "              float ray = smoothstep(1.4 * uDp, 0.2 * uDp, lineDist)\n"
            + "                  * smoothstep(uSize * 0.85, uSize * 1.05, r) * step(r, len);\n"
            + "              float2 tip = uOrigin + float2(cos(ang), sin(ang)) * len;\n"
            + "              float node = smoothstep(4.0 * uDp, 1.6 * uDp, length(p - tip));\n"
            + "              float pk = band(r, mix(uSize, len, fract(uAux * 1.6 + rnd)), 5.0 * uDp) * ray;\n"
            + "              float hx = abs(cos(3.0 * a)) * 0.08 + 1.0;\n"
            + "              float hex = band(r, uSize * (1.0 + 0.22 * uP) * hx, 1.3 * uDp);\n"
            + "              float3 e = uC2.rgb * (ray * 0.5 + node * 0.95 + hex * 0.75)\n"
            + "                  + float3(0.85, 1.0, 1.0) * pk;\n"
            + "              return glow(e * uFade);\n"
            + "            }\n"
            + "            ";

    public static final String FP_QUANTUM =
            PRELUDE
            + "\n"
            + "            half4 main(float2 p) {\n"
            + "              float2 d = p - uOrigin;\n"
            + "              float a = atan(d.y, d.x);\n"
            + "              float far = length(max(uOrigin, uRes - uOrigin));\n"
            + "              float3 e = float3(0.0);\n"
            + "              for (int i = 0; i < 3; i++) {\n"
            + "                float fi = float(i);\n"
            + "                float n = 22.0 + fi * 12.0;\n"
            + "                float sct = floor((a / TAU + 0.5) * n);\n"
            + "                float h = hash1(float2(sct, fi * 7.0 + 1.0));\n"
            + "                float ang = (sct + 0.5 + (h - 0.5) * 0.5) / n * TAU - PI;\n"
            + "                float pr = uSize * (1.0 + fi * 0.3) + far * 0.42 * uP * (0.35 + 0.65 * h);\n"
            + "                float2 pp = uOrigin + float2(cos(ang), sin(ang)) * pr;\n"
            + "                float sz = (1.2 + 1.8 * h) * uDp * (1.3 - 0.6 * clamp(uP, 0.0, 1.0));\n"
            + "                float dd = length(p - pp);\n"
            + "                float pd = smoothstep(sz, sz * 0.2, dd) + 0.35 * exp(-dd * dd / (sz * sz * 9.0));\n"
            + "                float tw = 0.6 + 0.4 * sin(h * 40.0 + uAux * TAU * 2.0);\n"
            + "                e += mix(uC1.rgb, uC2.rgb, h) * pd * tw;\n"
            + "              }\n"
            + "              return glow(e * uFade);\n"
            + "            }\n"
            + "            ";

    public static final String FP_RING =
            PRELUDE
            + "\n"
            + "            half4 main(float2 p) {\n"
            + "              float2 d = p - uOrigin;\n"
            + "              float r = length(d);\n"
            + "              float t = clock01(d);\n"
            + "              float sweep = clamp(uP, 0.0, 1.0);\n"
            + "              float fly = clamp(uAux, 0.0, 1.2);\n"
            + "              float rr = uSize * (1.25 + 0.9 * fly);\n"
            + "              float th = (2.6 + 1.6 * (1.0 - clamp(fly, 0.0, 1.0))) * uDp;\n"
            + "              float ringD = abs(r - rr);\n"
            + "              float arc = step(t, sweep) * smoothstep(th, th - 1.4 * uDp, ringD);\n"
            + "              float2 head = uOrigin + rr * float2(sin(sweep * TAU), -cos(sweep * TAU));\n"
            + "              arc = max(arc, smoothstep(th, th - 1.4 * uDp, length(p - head)) * step(0.01, sweep));\n"
            + "              float track = smoothstep(th, th - 1.4 * uDp, ringD) * 0.16 * (1.0 - fly);\n"
            + "              float chk = checkMark(d, uSize * 0.5, 2.4 * uDp) * smoothstep(0.6, 0.95, uP)\n"
            + "                  * (1.0 - clamp(fly, 0.0, 1.0));\n"
            + "              float halo = band(r, rr, 9.0 * uDp) * 0.3 * (arc + fly * 0.5);\n"
            + "              float3 e = uC2.rgb * (arc + track + halo) + float3(1.0) * chk;\n"
            + "              return glow(e * uFade);\n"
            + "            }\n"
            + "            ";

    public static final String FP_DOTSCAN =
            PRELUDE
            + "\n"
            + "            half4 main(float2 p) {\n"
            + "              float2 d = p - uOrigin;\n"
            + "              float drift = clamp(uAux, 0.0, 1.2);\n"
            + "              float st = 9.0 * uDp * (1.0 + 1.4 * drift);\n"
            + "              float2 g = floor(d / st + 0.5);\n"
            + "              float2 c = g * st;\n"
            + "              float rad = uSize * 2.2 * (1.0 + 1.1 * drift);\n"
            + "              float inside = smoothstep(rad, rad - st, length(c));\n"
            + "              float scanY = mix(-rad, rad, clamp(uP, 0.0, 1.0));\n"
            + "              float dy = (c.y - scanY) / (st * 1.5);\n"
            + "              float near = exp(-dy * dy) * (1.0 - clamp(drift, 0.0, 1.0));\n"
            + "              float dotR = (1.1 + 1.3 * near) * uDp;\n"
            + "              float pd = smoothstep(dotR, dotR * 0.3, length(d - c));\n"
            + "              float lvl = (0.22 + 0.78 * near) * inside;\n"
            + "              float ly = (d.y - scanY) / (1.4 * uDp);\n"
            + "              float line = exp(-ly * ly) * smoothstep(rad, rad * 0.5, abs(d.x))\n"
            + "                  * (1.0 - step(0.999, uP)) * (1.0 - clamp(drift, 0.0, 1.0));\n"
            + "              float3 e = mix(float3(0.92), uC1.rgb, near) * pd * lvl + uC1.rgb * line * 0.6;\n"
            + "              return glow(e * uFade);\n"
            + "            }\n"
            + "            ";

    public static final String FP_AURORA =
            PRELUDE
            + "\n"
            + "            half4 main(float2 p) {\n"
            + "              float2 d = p - uOrigin;\n"
            + "              float up = -d.y;\n"
            + "              float k = clamp(uP, 0.0, 1.0);\n"
            + "              float spread = mix(uSize * 1.5, uRes.x * 0.62, uP);\n"
            + "              float xn = d.x / spread;\n"
            + "              float reach = mix(uSize * 1.5, uRes.y * 0.55, uP);\n"
            + "              float yn = up / reach;\n"
            + "              float n = vnoise(float2(d.x / (38.0 * uDp), uAux * 2.5 + up / (150.0 * uDp)));\n"
            + "              float curtain = exp(-xn * xn * 2.4) * smoothstep(-0.18, 0.08, yn)\n"
            + "                  * (1.0 - smoothstep(0.35, 1.0 + 0.3 * n, yn));\n"
            + "              float streak = 0.55 + 0.45 * sin(d.x / (13.0 * uDp) + n * 6.0);\n"
            + "              float3 col = mix(uC1.rgb, uC2.rgb, clamp(yn * 1.4, 0.0, 1.0));\n"
            + "              col = mix(col, float3(0.62, 0.42, 1.0), clamp(yn - 0.45, 0.0, 1.0));\n"
            + "              float base = exp(-dot(d, d) / (uSize * uSize * 3.0)) * (1.0 - 0.5 * k);\n"
            + "              float3 e = col * curtain * streak * 0.72 + uC1.rgb * base * 0.6;\n"
            + "              return glow(e * uFade);\n"
            + "            }\n"
            + "            ";

    public static final String FP_GLASS =
            PRELUDE
            + "\n"
            + "            half4 main(float2 p) {\n"
            + "              float2 d = p - uOrigin;\n"
            + "              float r = length(d);\n"
            + "              float pop = clamp(uAux, 0.0, 1.0);\n"
            + "              float R = uSize * (0.7 + 1.5 * clamp(uP, 0.0, 1.2));\n"
            + "              float inside = smoothstep(R + uDp, R - uDp, r) * (1.0 - pop);\n"
            + "              float z = sqrt(max(0.0, 1.0 - (r * r) / (R * R)));\n"
            + "              float f = 1.0 - z;\n"
            + "              float fres = f * f * f * inside;\n"
            + "              float2 hl = uOrigin + float2(-0.38, -0.42) * R;\n"
            + "              float2 dh = p - hl;\n"
            + "              float spec = exp(-dot(dh, dh) / (R * R * 0.022)) * inside;\n"
            + "              float cr = (r - R * 0.72) / (R * 0.12);\n"
            + "              float caustic = exp(-cr * cr) * smoothstep(0.0, R, d.y) * inside;\n"
            + "              float ringPop = band(r, R * (1.0 + pop * 1.4), (2.0 + 6.0 * pop) * uDp) * pop * (1.0 - pop) * 4.0;\n"
            + "              float3 e = float3(1.0) * (fres * 0.85 + spec * 0.9)\n"
            + "                  + uC1.rgb * (inside * 0.08 + caustic * 0.45)\n"
            + "                  + mix(uC1.rgb, float3(1.0), 0.5) * ringPop;\n"
            + "              return glow(e * uFade);\n"
            + "            }\n"
            + "            ";

    public static final String FP_BLOOM =
            PRELUDE
            + "\n"
            + "            half4 main(float2 p) {\n"
            + "              float2 d = p - uOrigin;\n"
            + "              float r = length(d);\n"
            + "              float a = atan(d.y, d.x) + uAux * 0.8;\n"
            + "              float open = clamp(uP, 0.0, 1.3);\n"
            + "              float R = uSize * (0.8 + 2.4 * open);\n"
            + "              float petal = pow(abs(cos(3.0 * a)), 0.6);\n"
            + "              float edge = R * (0.35 + 0.65 * petal);\n"
            + "              float m = smoothstep(edge, edge - 2.0 * uDp, r);\n"
            + "              float vein = 0.75 + 0.25 * cos(6.0 * a);\n"
            + "              float t = clamp(r / max(edge, 1.0), 0.0, 1.0);\n"
            + "              float3 col = mix(float3(1.0), mix(uC1.rgb, uC2.rgb, t), 0.6 + 0.4 * t);\n"
            + "              float rim = band(r, edge, 1.5 * uDp) * 0.6;\n"
            + "              float3 e = col * m * (0.3 + 0.4 * t) * vein + col * rim;\n"
            + "              return glow(e * uFade);\n"
            + "            }\n"
            + "            ";

    public static final String FP_REAR =
            PRELUDE
            + "\n"
            + "            half4 main(float2 p) {\n"
            + "              float r = length(p - uOrigin);\n"
            + "              float k = clamp(uP, 0.0, 1.0);\n"
            + "              float span = length(uRes);\n"
            + "              float bloomR = mix(uSize * 1.5, span * 0.9, k);\n"
            + "              float bloom = exp(-r * r / (bloomR * bloomR)) * (1.0 - k) * 0.55;\n"
            + "              float ridges = 0.5 + 0.5 * sin(r / (3.2 * uDp) - uAux * 6.0);\n"
            + "              float print = exp(-r * r / (uSize * uSize * 4.0)) * ridges * (1.0 - k) * 0.6;\n"
            + "              float ring = band(r, mix(uSize, span * 0.75, k), (6.0 + 30.0 * k) * uDp) * (1.0 - k);\n"
            + "              float3 e = uC1.rgb * (bloom + ring * 0.7) + mix(float3(1.0), uC1.rgb, 0.5) * print;\n"
            + "              return glow(e * uFade);\n"
            + "            }\n"
            + "            ";

    public static final String FP_PULSE =
            PRELUDE
            + "\n"
            + "            half4 main(float2 p) {\n"
            + "              float r = length(p - uOrigin);\n"
            + "              float k1 = clamp(uP, 0.0, 1.0);\n"
            + "              float k2 = clamp(uAux, 0.0, 1.0);\n"
            + "              float r1 = mix(uSize, uSize * 6.0, uP);\n"
            + "              float r2 = mix(uSize, uSize * 6.0, uAux);\n"
            + "              float e1 = band(r, r1, (3.0 + 10.0 * k1) * uDp) * (1.0 - k1);\n"
            + "              float e2 = band(r, r2, (3.0 + 10.0 * k2) * uDp) * (1.0 - k2) * step(0.002, uAux);\n"
            + "              float core = exp(-r * r / (uSize * uSize)) * ((1.0 - k1) * 0.6 + (1.0 - k2) * 0.3);\n"
            + "              float3 e = uC1.rgb * (e1 + e2 * 0.8) + mix(float3(1.0), uC1.rgb, 0.3) * core * 0.55;\n"
            + "              return glow(e * uFade);\n"
            + "            }\n"
            + "            ";

    public static final String FACE_SCAN_LINE =
            PRELUDE
            + "\n"
            + "            half4 main(float2 p) {\n"
            + "              float k = clamp(uP, 0.0, 1.2);\n"
            + "              float2 c = uOrigin + float2(0.0, 104.0 * uDp);\n"
            + "              float sc = 1.0 - 0.14 * k;\n"
            + "              float2 hs = float2(58.0, 70.0) * uDp * sc;\n"
            + "              float2 q = p - c;\n"
            + "              float sd = sdBox(q, hs, 24.0 * uDp * sc);\n"
            + "              float outline = smoothstep(2.4 * uDp, 0.9 * uDp, abs(sd));\n"
            + "              float corner = smoothstep(hs.x * 0.35, hs.x * 0.5, abs(q.x))\n"
            + "                  * smoothstep(hs.y * 0.4, hs.y * 0.55, abs(q.y));\n"
            + "              float br = outline * max(corner, 0.10 * (1.0 - k));\n"
            + "              float lineY = hs.y * sin(uAux * TAU) * 0.82;\n"
            + "              float dy = (q.y - lineY) / (1.6 * uDp);\n"
            + "              float inside = smoothstep(0.0, -6.0 * uDp, sd);\n"
            + "              float line = exp(-dy * dy) * inside * uScan * (1.0 - clamp(k, 0.0, 1.0));\n"
            + "              float wash = exp(-abs(q.y - lineY) / (18.0 * uDp)) * inside * uScan * 0.12;\n"
            + "              float chk = checkMark(q, 26.0 * uDp, 3.0 * uDp) * smoothstep(0.45, 0.9, k);\n"
            + "              float3 col = mix(uC1.rgb, uC2.rgb, clamp(k * 1.6, 0.0, 1.0));\n"
            + "              float3 e = col * (br * (0.75 + 0.25 * uScan) + wash) + float3(1.0) * (line * 0.8 + chk);\n"
            + "              return glow(e * uFade);\n"
            + "            }\n"
            + "            ";

    public static final String FACE_RING_SWEEP =
            PRELUDE
            + "\n"
            + "            half4 main(float2 p) {\n"
            + "              float2 d = p - uOrigin;\n"
            + "              float r = length(d);\n"
            + "              float k = clamp(uP, 0.0, 1.0);\n"
            + "              float R = uSize + 11.0 * uDp + 46.0 * uDp * uP;\n"
            + "              float t = clock01(d);\n"
            + "              float lag = fract(fract(uAux) - t);\n"
            + "              float comet = exp(-lag * 5.5) * uScan * (1.0 - k);\n"
            + "              float ringM = smoothstep(2.4 * uDp, 0.9 * uDp, abs(r - R));\n"
            + "              float full = smoothstep(0.0, 0.35, k) * (1.0 - smoothstep(0.55, 1.0, k));\n"
            + "              float3 col = mix(uC1.rgb, uC2.rgb, clamp(k * 2.0, 0.0, 1.0));\n"
            + "              float halo = band(r, R, 9.0 * uDp) * 0.35 * (comet + full);\n"
            + "              float3 e = col * (ringM * (comet + 0.12 * uScan + full) + halo);\n"
            + "              return glow(e * uFade);\n"
            + "            }\n"
            + "            ";

    public static final String FACE_GLOW_PULSE =
            PRELUDE
            + "\n"
            + "            half4 main(float2 p) {\n"
            + "              float2 d = p - uOrigin;\n"
            + "              float r = length(d);\n"
            + "              float k = clamp(uP, 0.0, 1.0);\n"
            + "              float breath = 0.5 + 0.5 * sin(uAux * TAU);\n"
            + "              float hr = uSize + (16.0 + 8.0 * breath) * uDp;\n"
            + "              float halo = exp(-r * r / (hr * hr)) * uScan * (0.35 + 0.45 * breath);\n"
            + "              float ring = band(r, hr * 0.9, 1.6 * uDp) * uScan * 0.5;\n"
            + "              float spreadY = 24.0 * uDp + 300.0 * uDp * k;\n"
            + "              float spreadX = 60.0 * uDp + uRes.x * k;\n"
            + "              float wash = exp(-(p.y * p.y) / (spreadY * spreadY)) * exp(-(d.x * d.x) / (spreadX * spreadX))\n"
            + "                  * smoothstep(0.0, 0.2, k) * (1.0 - k * 0.6);\n"
            + "              float3 e = uC1.rgb * (halo + ring) + mix(uC1.rgb, float3(1.0), 0.35) * wash * 0.7;\n"
            + "              return glow(e * uFade);\n"
            + "            }\n"
            + "            ";

    public static final String FACE_PARTICLES =
            PRELUDE
            + "\n"
            + "            half4 main(float2 p) {\n"
            + "              float2 d = p - uOrigin;\n"
            + "              float a = atan(d.y, d.x);\n"
            + "              float k = clamp(uP, 0.0, 1.2);\n"
            + "              float3 e = float3(0.0);\n"
            + "              for (int i = 0; i < 2; i++) {\n"
            + "                float fi = float(i);\n"
            + "                float n = 20.0 + fi * 10.0;\n"
            + "                float sct = floor((a / TAU + 0.5) * n);\n"
            + "                float h = hash1(float2(sct, fi * 5.0 + 2.0));\n"
            + "                float ang = (sct + 0.5 + (h - 0.5) * 0.6) / n * TAU - PI;\n"
            + "                float inR = uSize + 70.0 * uDp * (1.0 - fract(uAux * (0.8 + 0.4 * h) + h));\n"
            + "                float outR = uSize + (40.0 + 260.0 * h) * uDp * k;\n"
            + "                float pr = mix(inR, outR, smoothstep(0.0, 0.25, k));\n"
            + "                float2 pp = uOrigin + float2(cos(ang), sin(ang)) * pr;\n"
            + "                float sz = (1.0 + 1.6 * h) * uDp;\n"
            + "                float dd = length(p - pp);\n"
            + "                float vis = mix(uScan, 1.0 - clamp(k, 0.0, 1.0), smoothstep(0.0, 0.25, k));\n"
            + "                float pd = (smoothstep(sz, sz * 0.2, dd) + 0.3 * exp(-dd * dd / (sz * sz * 8.0))) * vis;\n"
            + "                e += mix(uC1.rgb, uC2.rgb, h) * pd;\n"
            + "              }\n"
            + "              float core = exp(-dot(d, d) / ((uSize + 6.0 * uDp) * (uSize + 6.0 * uDp))) * uScan * 0.4;\n"
            + "              e += uC1.rgb * core;\n"
            + "              return glow(e * uFade);\n"
            + "            }\n"
            + "            ";

    public static final String FACE_LOCK_MORPH =
            PRELUDE
            + "\n"
            + "            half4 main(float2 p) {\n"
            + "              float k = clamp(uP, 0.0, 1.2);\n"
            + "              float2 c = uOrigin + float2(0.0, 62.0 * uDp);\n"
            + "              float2 q = p - c;\n"
            + "              float body = sdBox(q - float2(0.0, 6.0 * uDp), float2(12.0, 9.5) * uDp, 3.5 * uDp);\n"
            + "              // shackle: a U outline, lifted and turned open around its left leg\n"
            + "              float lift = 5.0 * uDp * k;\n"
            + "              float2 pivot = float2(-6.5 * uDp, -2.0 * uDp);\n"
            + "              float ang = -0.55 * smoothstep(0.25, 1.0, k);\n"
            + "              float2 s = q - pivot - float2(0.0, -lift);\n"
            + "              float cs = cos(ang);\n"
            + "              float sn = sin(ang);\n"
            + "              s = float2(cs * s.x + sn * s.y, -sn * s.x + cs * s.y) + pivot;\n"
            + "              float u = abs(sdBox(s - float2(0.0, -6.0 * uDp), float2(6.5, 8.0) * uDp, 6.5 * uDp)) - 1.3 * uDp;\n"
            + "              u = max(u, s.y - 1.0 * uDp);\n"
            + "              float bodyM = smoothstep(uDp, 0.0, body);\n"
            + "              float shM = smoothstep(uDp, 0.0, u);\n"
            + "              float hole = smoothstep(1.6 * uDp, 0.6 * uDp, length(q - float2(0.0, 5.0 * uDp)));\n"
            + "              float breath = 0.5 + 0.5 * sin(uAux * TAU);\n"
            + "              float halo = exp(-dot(q, q) / (900.0 * uDp * uDp)) * (0.15 + 0.2 * breath) * uScan;\n"
            + "              float3 col = mix(float3(1.0), uC2.rgb, clamp(k * 1.5, 0.0, 1.0));\n"
            + "              float lockA = max(bodyM * (1.0 - hole * 0.9), shM);\n"
            + "              float3 e = col * lockA + uC1.rgb * halo + uC2.rgb * band(length(q), 26.0 * uDp * (1.0 + k), 3.0 * uDp) * 0.4 * k;\n"
            + "              return glow(e * uFade);\n"
            + "            }\n"
            + "            ";

    public static final String FACE_IRIS =
            PRELUDE
            + "\n"
            + "            half4 main(float2 p) {\n"
            + "              float2 d = p - uOrigin;\n"
            + "              float r = length(d);\n"
            + "              float a = atan(d.y, d.x);\n"
            + "              float k = clamp(uP, 0.0, 1.0);\n"
            + "              float breath = 0.5 + 0.5 * sin(uAux * TAU);\n"
            + "              float R2 = uSize + 30.0 * uDp + 16.0 * uDp * k;\n"
            + "              float R1 = mix(uSize + 4.0 * uDp + 3.0 * uDp * breath, R2 - 2.0 * uDp, k * k);\n"
            + "              float m = smoothstep(R1 - uDp, R1 + uDp, r) * smoothstep(R2 + uDp, R2 - uDp, r);\n"
            + "              float fib = 0.5 + 0.5 * cos(a * 56.0 + vnoise(float2(a * 9.0, r / (3.0 * uDp))) * 5.0);\n"
            + "              float t = (r - R1) / max(R2 - R1, 1.0);\n"
            + "              float3 col = mix(uC2.rgb, uC1.rgb, clamp(t, 0.0, 1.0));\n"
            + "              float lvl = max(uScan, 1.0 - k) * (0.35 + 0.65 * fib) * m;\n"
            + "              float limbal = band(r, R2, 1.6 * uDp) * max(uScan, k) * 0.8;\n"
            + "              float flash = band(r, R2 + 40.0 * uDp * k, 6.0 * uDp) * k * (1.0 - k) * 2.0;\n"
            + "              float3 e = col * lvl * 0.75 + float3(1.0) * (limbal * 0.5 + flash * 0.6);\n"
            + "              return glow(e * uFade);\n"
            + "            }\n"
            + "            ";

    public static final String FACE_ISLAND_CHECK =
            PRELUDE
            + "\n"
            + "            half4 main(float2 p) {\n"
            + "              float k = clamp(uP, 0.0, 1.2);\n"
            + "              float hw = uSize + 26.0 * uDp * uScan + 44.0 * uDp * k;\n"
            + "              float hh = max(uSize, 15.0 * uDp + 3.0 * uDp * k);\n"
            + "              float2 q = p - uOrigin;\n"
            + "              float sd = sdBox(q, float2(hw, hh), hh);\n"
            + "              float fill = smoothstep(uDp, -uDp, sd);\n"
            + "              float rim = band(sd, -1.0 * uDp, 1.2 * uDp) * 0.18;\n"
            + "              float2 cq = q - float2(hw - hh, 0.0);\n"
            + "              float chk = checkMark(cq, 9.0 * uDp, 2.2 * uDp) * smoothstep(0.5, 0.9, k);\n"
            + "              float breath = 0.5 + 0.5 * sin(uAux * TAU);\n"
            + "              float dots = 0.0;\n"
            + "              for (int i = 0; i < 3; i++) {\n"
            + "                float fi = float(i);\n"
            + "                float2 dc = q - float2(-hw + hh + fi * 9.0 * uDp, 0.0);\n"
            + "                float on = 0.35 + 0.65 * (0.5 + 0.5 * sin(uAux * TAU - fi * 1.2));\n"
            + "                dots += smoothstep(2.4 * uDp, 1.2 * uDp, length(dc)) * on;\n"
            + "              }\n"
            + "              dots *= uScan * (1.0 - clamp(k * 2.0, 0.0, 1.0)) * step(uSize * 2.2, hw);\n"
            + "              float3 col = uC2.rgb * chk + uC1.rgb * dots + float3(rim);\n"
            + "              return paint(col, max(fill, rim) * uFade);\n"
            + "            }\n"
            + "            ";

    /** Unlock effects (uniforms uContent, uRes, uOrigin, uP, uDp, uAccent). */

    public static final String HEAD =
            "\n"
            + "            uniform shader uContent;\n"
            + "            uniform float2 uRes;\n"
            + "            uniform float2 uOrigin;\n"
            + "            uniform float uP;\n"
            + "            uniform float uDp;\n"
            + "            uniform float3 uAccent;\n"
            + "            float hash1(float2 q) { return fract(sin(dot(q, float2(127.1, 311.7))) * 43758.5453); }\n"
            + "            float vnoise(float2 q) {\n"
            + "              float2 i = floor(q);\n"
            + "              float2 f = fract(q);\n"
            + "              float2 u = f * f * (3.0 - 2.0 * f);\n"
            + "              return mix(mix(hash1(i), hash1(i + float2(1.0, 0.0)), u.x),\n"
            + "                         mix(hash1(i + float2(0.0, 1.0)), hash1(i + float2(1.0, 1.0)), u.x), u.y);\n"
            + "            }\n"
            + "            ";

    public static final String SRC_AKIS =
            HEAD
            + "\n"
            + "                half4 main(float2 p) {\n"
            + "                  float2 o = float2(uRes.x * 0.5, uRes.y * 0.32);\n"
            + "                  float s = 1.0 - 0.14 * uP;\n"
            + "                  float2 q = o + (p - o + float2(0.0, uRes.y * 0.10 * uP)) / s;\n"
            + "                  return uContent.eval(q) * half(1.0 - smoothstep(0.30, 0.95, uP));\n"
            + "                }\n"
            + "                ";

    public static final String SRC_FADE =
            HEAD
            + "\n"
            + "                half4 main(float2 p) {\n"
            + "                  float s = 1.0 + 0.07 * uP;\n"
            + "                  float2 q = uRes * 0.5 + (p - uRes * 0.5) * s;\n"
            + "                  return uContent.eval(q) * half(1.0 - smoothstep(0.0, 0.85, uP));\n"
            + "                }\n"
            + "                ";

    public static final String SRC_SWIRL =
            HEAD
            + "\n"
            + "                half4 main(float2 p) {\n"
            + "                  float2 d = p - uOrigin;\n"
            + "                  float r = length(d);\n"
            + "                  float R = length(uRes) * 0.62;\n"
            + "                  float t = clamp(1.0 - r / R, 0.0, 1.0);\n"
            + "                  float ang = uP * 4.2 * t * t;\n"
            + "                  float c = cos(ang);\n"
            + "                  float s = sin(ang);\n"
            + "                  float2 q = float2(c * d.x - s * d.y, s * d.x + c * d.y) * (1.0 + 0.7 * uP * t);\n"
            + "                  half4 col = uContent.eval(uOrigin + q);\n"
            + "                  return col * half(1.0 - smoothstep(0.55, 1.0, uP));\n"
            + "                }\n"
            + "                ";

    public static final String SRC_CURTAIN =
            HEAD
            + "\n"
            + "                half4 main(float2 p) {\n"
            + "                  float mid = uRes.x * 0.5;\n"
            + "                  float off = uP * mid * 1.08;\n"
            + "                  float side = p.x < mid ? -1.0 : 1.0;\n"
            + "                  float qx = p.x - side * off;\n"
            + "                  float inside = side < 0.0 ? step(qx, mid) : step(mid, qx);\n"
            + "                  float k = abs(qx - mid) / mid;\n"
            + "                  float pleat = 0.9 + 0.1 * sin(qx / (22.0 * uDp) * 3.14159 + uP * 2.0);\n"
            + "                  float shade = mix(1.0, pleat * (1.0 - 0.25 * (1.0 - k)), uP);\n"
            + "                  half4 c = uContent.eval(float2(qx, p.y));\n"
            + "                  return half4(c.rgb * half(shade), c.a) * half(inside);\n"
            + "                }\n"
            + "                ";

    public static final String SRC_RIPPLE =
            HEAD
            + "\n"
            + "                half4 main(float2 p) {\n"
            + "                  float2 d = p - uOrigin;\n"
            + "                  float r = length(d);\n"
            + "                  float R = uP * length(uRes) * 1.05;\n"
            + "                  float x = (r - R) / (58.0 * uDp);\n"
            + "                  float wave = exp(-x * x) * sin(x * 3.0);\n"
            + "                  float2 dir = r > 0.001 ? d / r : float2(0.0, 0.0);\n"
            + "                  half4 c = uContent.eval(p + dir * wave * 24.0 * uDp * (1.0 - uP));\n"
            + "                  float vis = smoothstep(R - 24.0 * uDp, R + 48.0 * uDp, r);\n"
            + "                  float crest = exp(-x * x) * 0.08 * (1.0 - uP);\n"
            + "                  return half4(c.rgb + half3(crest) * c.a, c.a) * half(vis);\n"
            + "                }\n"
            + "                ";

    public static final String SRC_MOSAIC =
            HEAD
            + "\n"
            + "                half4 main(float2 p) {\n"
            + "                  float bs = max(1.0, 56.0 * uDp * uP * uP);\n"
            + "                  float2 cell = floor(p / bs);\n"
            + "                  float2 q = bs < 1.5 ? p : (cell + 0.5) * bs;\n"
            + "                  half4 c = uContent.eval(q);\n"
            + "                  float h = hash1(cell);\n"
            + "                  float vis = 1.0 - smoothstep(h * 0.55, h * 0.55 + 0.45, uP);\n"
            + "                  return c * half(vis);\n"
            + "                }\n"
            + "                ";

    public static final String SRC_WAVE =
            HEAD
            + "\n"
            + "                half4 main(float2 p) {\n"
            + "                  float amp = 28.0 * uDp * uP;\n"
            + "                  float2 q = p + float2(sin(p.y / (36.0 * uDp) + uP * 7.0) * amp,\n"
            + "                                        uP * uP * uRes.y * 0.18 + sin(p.x / (60.0 * uDp)) * amp * 0.3);\n"
            + "                  return uContent.eval(q) * half(1.0 - smoothstep(0.45, 1.0, uP));\n"
            + "                }\n"
            + "                ";

    public static final String SRC_IRIS =
            HEAD
            + "\n"
            + "                half4 main(float2 p) {\n"
            + "                  float r = length(p - uOrigin);\n"
            + "                  float R = uP * length(uRes) * 0.56;\n"
            + "                  float m = smoothstep(R, R + 22.0 * uDp, r);\n"
            + "                  float x = (r - R - 11.0 * uDp) / (5.0 * uDp);\n"
            + "                  float rim = exp(-x * x) * (1.0 - uP) * step(0.001, uP);\n"
            + "                  half4 c = uContent.eval(p);\n"
            + "                  return half4(c.rgb * half(m) + half3(uAccent) * half(rim * 0.7), max(c.a * half(m), half(rim * 0.7)));\n"
            + "                }\n"
            + "                ";

    public static final String SRC_DISSOLVE =
            HEAD
            + "\n"
            + "                half4 main(float2 p) {\n"
            + "                  float n = vnoise(p / (30.0 * uDp)) * 0.65 + vnoise(p / (9.0 * uDp)) * 0.35;\n"
            + "                  float t = uP * 1.12;\n"
            + "                  float m = smoothstep(t - 0.03, t + 0.03, n);\n"
            + "                  float edge = (1.0 - m) * smoothstep(t - 0.1, t - 0.02, n) * step(0.001, uP);\n"
            + "                  half4 c = uContent.eval(p);\n"
            + "                  half3 rgb = c.rgb * half(m) + half3(uAccent) * half(edge);\n"
            + "                  return half4(rgb, max(c.a * half(m), half(edge)));\n"
            + "                }\n"
            + "                ";

    public static final String SRC_ZOOM_BLUR =
            HEAD
            + "\n"
            + "                half4 main(float2 p) {\n"
            + "                  float2 d = (p - uOrigin) / (1.0 + 0.35 * uP);\n"
            + "                  half4 acc = half4(0.0);\n"
            + "                  for (int i = 0; i < 8; i++) {\n"
            + "                    float f = 1.0 - uP * 0.22 * float(i) / 7.0;\n"
            + "                    acc += uContent.eval(uOrigin + d * f);\n"
            + "                  }\n"
            + "                  return acc * half(0.125) * half(1.0 - smoothstep(0.5, 1.0, uP));\n"
            + "                }\n"
            + "                ";

    /** Unlock effect id (loxy_unlock_effect) -> source; null for "none". */
    public static String unlockSource(String id) {
        if (id == null) return null;
        switch (id) {
            case "akis": return SRC_AKIS;
            case "fade": return SRC_FADE;
            case "swirl": return SRC_SWIRL;
            case "curtain": return SRC_CURTAIN;
            case "ripple": return SRC_RIPPLE;
            case "mosaic": return SRC_MOSAIC;
            case "wave": return SRC_WAVE;
            case "iris": return SRC_IRIS;
            case "dissolve": return SRC_DISSOLVE;
            case "zoom_blur": return SRC_ZOOM_BLUR;
            default: return null;
        }
    }
}
