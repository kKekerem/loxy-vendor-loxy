/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.drawing.weather

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Weather over a wallpaper (loxy_wall_effect, item 317.21): [RAIN], rain on the [WINDOW], [SNOW], [FOG].
 *
 * Everything is a function of the time alone: nothing is stepped, so a late frame shows the weather where it belongs and
 * a picture of any moment can be drawn. Rain and snow land on the objects of the picture ([setPicture] finds, for every
 * column, where the first dark edge in the lower half is). All drops of a frame are one call: one mesh, one small texture.
 */
class WeatherPainter {
    private val mesh = SpriteMesh(MAX)
    private val shade = Paint()
    private val picturePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val ground = FloatArray(COLUMNS) { 1f }
    private var picture: Bitmap? = null
    private var sharp: BitmapShader? = null
    private var veil: BitmapShader? = null
    private var veilWidth = 1
    private var veilHeight = 1
    /** How bright the picture is, 0..1: white rain on a white picture needs a darker day. */
    private var bright = 0f
    private val dst = RectF()
    private val move = Matrix()
    private val window by lazy { RuntimeShader(WINDOW_SHADER) }
    private val fog by lazy { RuntimeShader(FOG_SHADER) }
    private val cloud by lazy {
        BitmapShader(clouds(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply { filterMode = BitmapShader.FILTER_MODE_LINEAR }
    }

    /** How the phone is held, -1..1: what falls near the eye moves more than what falls far away. */
    var lean = 0f

    /** The picture the weather is over. It must stay valid while this draws; only small copies of it are made here. */
    fun setPicture(b: Bitmap?) {
        if (b === picture) return
        picture = b
        ground.fill(1f)
        sharp = null
        veil = null
        bright = 0f
        if (b == null || b.isRecycled) return
        val soft = if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) ?: return else b
        sharp = BitmapShader(b, Shader.TileMode.MIRROR, Shader.TileMode.MIRROR).apply { filterMode = BitmapShader.FILTER_MODE_LINEAR }
        land(soft)
        val h = max(8, (VEIL * b.height / b.width.toFloat()).roundToInt()).coerceAtMost(4 * VEIL)
        // halfway first: one large step would skip most of the picture's pixels
        val half = Bitmap.createScaledBitmap(soft, 4 * VEIL, 4 * h, true)
        val small = Bitmap.createScaledBitmap(half, VEIL, h, true)
        val px = IntArray(VEIL * h)
        small.getPixels(px, 0, VEIL, 0, 0, VEIL, h)
        bright = px.fold(0f) { sum, c -> sum + light(c) } / px.size
        repeat(3) { blur(px, VEIL, h) }
        veilWidth = VEIL
        veilHeight = h
        veil = BitmapShader(Bitmap.createBitmap(px, VEIL, h, Bitmap.Config.ARGB_8888), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            .apply { filterMode = BitmapShader.FILTER_MODE_LINEAR }
        if (half !== soft) half.recycle()
        if (small !== half) small.recycle()
        if (soft !== b) soft.recycle()
    }

    /**
     * Draws [effect] on [s] at [t] seconds, over the picture that lies on [at] (whole). [unit] = pixels in a dp.
     * The picture itself has been drawn already, [dimmed]: through the colour of [day].
     */
    @JvmOverloads
    fun draw(c: Canvas, s: RectF, at: RectF, effect: String?, t: Float, unit: Float, dimmed: Boolean = false) {
        if (s.isEmpty) return
        dst.set(at)
        mesh.clear()
        daylight = !dimmed
        when (effect) {
            RAIN -> rain(c, s, t, unit)
            SNOW -> snow(c, s, t, unit)
            FOG -> fog(c, s, t, unit)
            WINDOW -> window(c, s, t, unit)
        }
    }

    /** [effect] draws the picture itself (its glass bends it), there is no need to draw it under it. */
    fun covers(effect: String?): Boolean = effect == WINDOW && sharp != null && veil != null

    /** Where the whole of a picture lies when it fills [s] from its centre. */
    fun fill(s: RectF, b: Bitmap, out: RectF) {
        val k = max(s.width() / b.width, s.height() / b.height)
        val w = b.width * k / 2f
        val h = b.height * k / 2f
        out.set(s.centerX() - w, s.centerY() - h, s.centerX() + w, s.centerY() + h)
    }

    // ------------------------------------------------------------------ rain

    private fun rain(c: Canvas, s: RectF, t: Float, u: Float) {
        overcast(c, s, RAIN)
        val see = 1f + 0.75f * bright
        val slope = sqrt(1f + WIND * WIND)
        var id = 0
        for (layer in 0..2) {
            val long = RAIN_LENGTH[layer] * u
            val w = RAIN_WIDTH[layer] * u
            for (n in 0 until RAIN_COUNT[layer]) {
                val i = id++
                val v = RAIN_SPEED[layer] * u * (0.85f + 0.3f * hash(i, 1))
                val way = s.height() + long + SPLASH * v
                val turns = t * v / way + hash(i, 2) + 1f
                val round = floor(turns).toInt()
                val fell = (turns - round) * way
                val x0 = s.left + hash(i, round + 7) * s.width() * (1f + WIND) * 1.04f + lean * NEAR[layer] * u
                // the ground under the point it will come down on
                val low = land(x0 - WIND * 0.75f * s.height(), s)
                val g = land(x0 - WIND * (low - s.top), s)
                val y = s.top + fell
                if (y < g) {
                    val x = x0 - WIND * fell
                    val l = long * (0.8f + 0.4f * hash(i, 3))
                    mesh.streak(x, y, x + WIND * l / slope, y - l / slope, w, (RAIN_ALPHA[layer] * see).toInt(), RAIN_TINT)
                } else if (layer > 0) {
                    splash(x0 - WIND * (g - s.top), g, (y - g) / v, layer, i, u)
                }
            }
        }
        mesh.flush(c)
    }

    /**
     * The colour the day of [effect] lays over the picture, 0 = none. Who draws the picture on every frame puts it into
     * that drawing (a SRC_ATOP colour filter): it then costs nothing instead of one more full screen of blending.
     */
    fun day(effect: String?): Int = when (effect) {
        RAIN -> overcast(26, 88)
        SNOW -> overcast(12, 76)
        else -> 0
    }

    /** An overcast day: a little darker and cooler, more so over a bright picture. */
    private fun overcast(dark: Int, bright: Int): Int = SpriteMesh.tint(0x101C2C, (dark + (bright - dark) * this.bright).toInt())

    private var daylight = true

    private fun overcast(c: Canvas, s: RectF, effect: String) {
        if (!daylight) return
        shade.shader = null
        shade.color = day(effect)
        c.drawRect(s, shade)
    }

    /** A drop that has just hit something: a flat ring that opens, and two beads thrown up. */
    private fun splash(x: Float, y: Float, since: Float, layer: Int, i: Int, u: Float) {
        val p = since / SPLASH
        if (p >= 1f || p < 0f) return
        val gone = (1f - p) * (1f - p)
        val r = (1.2f + 6f * sqrt(p)) * layer * 0.62f * u
        mesh.quad(x - r, y - r * 0.36f, x + r, y + r * 0.36f, SpriteMesh.RING, SpriteMesh.tint(RAIN_TINT, (110 * gone).toInt()))
        for (k in 0..1) {
            val vx = (if (k == 0) -1 else 1) * (16f + 22f * hash(i, 11 + k)) * u
            val vy = (52f + 38f * hash(i, 13 + k)) * u
            val bx = x + vx * since
            val by = y - vy * since + 210f * u * since * since
            if (by > y) continue
            val b = 0.55f * layer * u
            mesh.quad(bx - b, by - b, bx + b, by + b, SpriteMesh.DOT, SpriteMesh.tint(RAIN_TINT, (190 * gone).toInt()))
        }
    }

    // ------------------------------------------------------------------ snow

    private fun snow(c: Canvas, s: RectF, t: Float, u: Float) {
        overcast(c, s, SNOW)
        // the air moves all of it, now this way, now that way
        val air = 15f * sin(t * 0.23f) + 9f * sin(t * 0.41f + 1.3f) + 6f * sin(t * 0.83f)
        var id = 0
        for (layer in SNOW_COUNT.indices) {
            val size = SNOW_SIZE[layer]
            for (n in 0 until SNOW_COUNT[layer]) {
                val i = 500 + id++
                val r = size * (0.7f + 0.6f * hash(i, 1)) * u
                val v = SNOW_SPEED[layer] * u * (0.8f + 0.4f * hash(i, 2))
                val way = s.height() + 2f * r + (if (layer in 1..2) MELT * v else 0f)
                val turns = t * v / way + hash(i, 3) + 1f
                val round = floor(turns).toInt()
                val fell = (turns - round) * way
                val phase = hash(i, 4) * TAU
                val swing = (4f + 7f * hash(i, 5)) * SNOW_SWAY[layer] * u
                val rate = 0.7f + 0.8f * hash(i, 6)
                fun x(at: Float) = s.left + s.width() * (1.24f * hash(i, round + 17) - 0.12f) + SNOW_SWAY[layer] * air * u +
                    swing * (sin(at * rate + phase) + 0.35f * sin(at * rate * 2.3f + phase * 1.7f)) + lean * SNOW_NEAR[layer] * u
                val y = s.top - r + fell
                val here = x(t)
                val g = if (layer in 1..2) land(here, s) else s.bottom + 2f * r
                val sprite = if (layer == 3) SpriteMesh.SOFT else SpriteMesh.DOT
                if (y < g) {
                    mesh.quad(here - r, y - r, here + r, y + r, sprite, SpriteMesh.tint(Color.WHITE, SNOW_ALPHA[layer]))
                } else {
                    // it lies where it fell, sinks a little and melts
                    val since = (y - g) / v
                    val gone = 1f - since / MELT
                    if (gone <= 0f) continue
                    val lay = x(t - since)
                    val q = r * (0.7f + 0.3f * gone)
                    mesh.quad(lay - q * 1.15f, g - q * 0.8f, lay + q * 1.15f, g + q * 0.6f, SpriteMesh.DOT, SpriteMesh.tint(Color.WHITE, (SNOW_ALPHA[layer] * gone).toInt()))
                }
            }
        }
        mesh.flush(c)
    }

    // ------------------------------------------------------------------ fog, rain on the window

    private fun fog(c: Canvas, s: RectF, t: Float, u: Float) {
        val soft = veil ?: return
        if (!c.isHardwareAccelerated) return
        lay(soft, veilWidth, veilHeight)
        val f = fog
        f.setInputShader("veil", soft)
        f.setInputShader("cloud", cloud)
        f.setFloatUniform("from", s.left, s.top)
        f.setFloatUniform("size", s.width(), s.height())
        f.setFloatUniform("u", u)
        f.setFloatUniform("t", t)
        f.setFloatUniform("bright", bright)
        shade.color = Color.BLACK
        shade.shader = f
        c.drawRect(s, shade)
        shade.shader = null
    }

    private fun window(c: Canvas, s: RectF, t: Float, u: Float) {
        val clear = sharp ?: return
        val soft = veil ?: return
        if (!c.isHardwareAccelerated) return
        val b = picture ?: return
        lay(clear, b.width, b.height)
        lay(soft, veilWidth, veilHeight)
        val f = window
        f.setInputShader("sharp", clear)
        f.setInputShader("veil", soft)
        f.setFloatUniform("from", s.left, s.top)
        f.setFloatUniform("size", s.width(), s.height())
        f.setFloatUniform("u", u)
        f.setFloatUniform("t", t)
        shade.color = Color.BLACK
        shade.shader = f
        c.drawRect(s, shade)
        shade.shader = null
    }

    private fun lay(b: BitmapShader, w: Int, h: Int) {
        move.setScale(dst.width() / w, dst.height() / h)
        move.postTranslate(dst.left, dst.top)
        b.setLocalMatrix(move)
    }

    // ------------------------------------------------------------------ the picture

    /** Height at which something falling at [x] meets the picture's objects. */
    private fun land(x: Float, s: RectF): Float {
        if (dst.width() <= 0f) return s.bottom
        val at = ((x - dst.left) / dst.width() * COLUMNS).toInt().coerceIn(0, COLUMNS - 1)
        return min(s.bottom, dst.top + ground[at] * dst.height())
    }

    /**
     * For every column the first edge in the lower half below which the picture is clearly darker and not sky blue: drops
     * land on roofs, heads and hills, not on clouds.
     */
    private fun land(b: Bitmap) {
        val h = 160
        val small = Bitmap.createScaledBitmap(b, COLUMNS, h, true)
        val px = IntArray(COLUMNS * h)
        small.getPixels(px, 0, COLUMNS, 0, 0, COLUMNS, h)
        if (small !== b) small.recycle()
        val raw = FloatArray(COLUMNS) { x ->
            for (y in h / 2 until h - BAND - 1) {
                val under = band(px, x, y + 1, y + 1 + BAND)
                if (light(band(px, x, y - BAND, y)) - light(under) > 0.15f && !sky(under)) return@FloatArray y / h.toFloat()
            }
            1f
        }
        // one column alone is noise: each takes the middle of itself and its neighbours
        val near = FloatArray(5)
        for (x in 0 until COLUMNS) {
            for (k in -2..2) near[k + 2] = raw[(x + k).coerceIn(0, COLUMNS - 1)]
            near.sort()
            ground[x] = near[2]
        }
    }

    private fun band(px: IntArray, x: Int, from: Int, to: Int): Int {
        var r = 0
        var g = 0
        var b = 0
        val n = max(1, to - from)
        for (y in from until to) {
            val c = px[y * COLUMNS + x]
            r += Color.red(c)
            g += Color.green(c)
            b += Color.blue(c)
        }
        return Color.rgb(r / n, g / n, b / n)
    }

    private fun light(c: Int) = (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f

    private fun sky(c: Int) = Color.blue(c) > Color.red(c) + 31 && Color.blue(c) > Color.green(c) + 5

    private fun blur(px: IntArray, w: Int, h: Int) {
        val line = IntArray(max(w, h))
        fun pass(count: Int, step: Int, start: Int) {
            for (i in 0 until count) {
                var r = 0
                var g = 0
                var b = 0
                for (k in -REACH..REACH) {
                    val c = px[start + i.let { (it + k).coerceIn(0, count - 1) } * step]
                    r += Color.red(c)
                    g += Color.green(c)
                    b += Color.blue(c)
                }
                val n = 2 * REACH + 1
                line[i] = Color.rgb(r / n, g / n, b / n)
            }
            for (i in 0 until count) px[start + i * step] = line[i]
        }
        for (y in 0 until h) pass(w, 1, y * w)
        for (x in 0 until w) pass(h, w, x)
    }

    companion object {
        const val NONE = "none"
        const val RAIN = "rain"
        const val WINDOW = "window"
        const val SNOW = "snow"
        const val FOG = "fog"

        @JvmStatic
        fun isActive(effect: String?) = effect == RAIN || effect == WINDOW || effect == SNOW || effect == FOG

        private const val TAU = (2 * PI).toFloat()
        private const val COLUMNS = 96
        private const val BAND = 4
        private const val VEIL = 72
        private const val REACH = 2
        private const val MAX = 420

        /** Light wind: to the left, per way down. */
        private const val WIND = 0.10f
        private const val SPLASH = 0.30f
        private const val MELT = 2.2f
        private val RAIN_TINT = Color.rgb(228, 236, 250)

        // far, middle, near: what is near is larger, faster, and there is less of it
        private val RAIN_COUNT = intArrayOf(130, 64, 22)
        private val RAIN_WIDTH = floatArrayOf(1.1f, 1.7f, 2.6f)
        private val RAIN_LENGTH = floatArrayOf(14f, 24f, 38f)
        private val RAIN_SPEED = floatArrayOf(400f, 640f, 960f)
        private val RAIN_ALPHA = intArrayOf(64, 104, 138)
        private val NEAR = floatArrayOf(4f, 12f, 26f)

        private val SNOW_COUNT = intArrayOf(96, 60, 26, 8)
        private val SNOW_SIZE = floatArrayOf(1.0f, 1.7f, 2.7f, 11f)
        private val SNOW_SPEED = floatArrayOf(24f, 40f, 62f, 104f)
        private val SNOW_ALPHA = intArrayOf(120, 190, 235, 62)
        private val SNOW_SWAY = floatArrayOf(0.5f, 1f, 1.5f, 2.4f)
        private val SNOW_NEAR = floatArrayOf(4f, 10f, 20f, 44f)

        private fun hash(i: Int, k: Int): Float {
            var h = i * 374761393 + k * 668265263
            h = (h xor (h ushr 13)) * 1274126177
            return ((h xor (h ushr 16)) and 0xFFFFFF) / 16777216f
        }

        private fun smooth(a: Float, b: Float, x: Float): Float {
            val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }

        /** Rolling cloud that repeats without a seam: two different ones in red and green. */
        private fun clouds(): Bitmap {
            val n = 256
            fun layer(seed: Int, cells: Int, x: Int, y: Int): Float {
                val fx = x * cells / n.toFloat()
                val fy = y * cells / n.toFloat()
                val ix = fx.toInt()
                val iy = fy.toInt()
                val sx = smooth(0f, 1f, fx - ix)
                val sy = smooth(0f, 1f, fy - iy)
                fun at(a: Int, b: Int) = hash((a % cells) + (b % cells) * 131 + cells * 7919, seed)
                val top = at(ix, iy) + (at(ix + 1, iy) - at(ix, iy)) * sx
                val low = at(ix, iy + 1) + (at(ix + 1, iy + 1) - at(ix, iy + 1)) * sx
                return top + (low - top) * sy
            }
            val px = IntArray(n * n)
            for (y in 0 until n) for (x in 0 until n) {
                var a = 0f
                var b = 0f
                var w = 0.5f
                var cells = 4
                repeat(5) {
                    a += w * layer(31, cells, x, y)
                    b += w * layer(67, cells, x, y)
                    w *= 0.5f
                    cells *= 2
                }
                px[y * n + x] = Color.rgb((255 * a).toInt().coerceIn(0, 255), (255 * b).toInt().coerceIn(0, 255), 0)
            }
            return Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888)
        }

        /** Two banks of cloud that push each other along, denser towards the ground, lit by the picture they lie on. */
        private const val FOG_SHADER = """
uniform shader veil;
uniform shader cloud;
uniform float2 from;
uniform float2 size;
uniform float u;
uniform float t;
uniform float bright;

half4 main(float2 xy) {
  float2 p = (xy - from) / u;
  float h = (xy.y - from.y) / size.y;
  float b = cloud.eval(p * float2(0.30, 0.52) + float2(-t * 3.1, t * 0.9)).g;
  float2 q = p * float2(0.46, 0.86) + float2(t * 5.2, -t * 0.7) + (b - 0.5) * 52.0;
  float a = cloud.eval(q).r;
  float roll = a * 0.62 + b * 0.38;
  float bank = smoothstep(0.18, 0.92, h);
  float d = smoothstep(0.36, 0.74, roll + 0.20 * bank - 0.04) * mix(0.34, mix(0.86, 0.66, bright), bank);
  half3 v = veil.eval(xy).rgb;
  half l = dot(v, half3(0.2126, 0.7152, 0.0722));
  half3 c = v * 0.55 + half3(0.80, 0.84, 0.90) * (0.24 + 0.42 * l);
  c = c * half(1.0 - 0.16 * bright) + half3(mix(0.05, 0.20, bright)) * half(a - 0.5);
  return half4(c * half(d), half(d));
}
"""

        /**
         * A window in the rain: the pane is misted over, still drops grow on it, large ones run down in stops and starts
         * and wipe a clear trail. Every drop is a little lens that shows the picture upside down.
         */
        private const val WINDOW_SHADER = """
uniform shader sharp;
uniform shader veil;
uniform float2 from;
uniform float2 size;
uniform float u;
uniform float t;

float rnd(float2 p) {
  float3 q = fract(float3(p.xyx) * float3(0.1031, 0.1030, 0.0973));
  q += dot(q, q.yzx + 33.33);
  return fract((q.x + q.y) * q.z);
}

float path(float y, float seed) {
  return (sin(y / 46.0 + seed * 40.0) * 4.5 + sin(y / 19.0 + seed * 90.0) * 1.8);
}

half4 main(float2 xy) {
  float2 p = (xy - from) / u;
  float2 all = size / u;
  float3 best = float3(0.0);
  float mask = 0.0;
  float wiped = 0.0;

  float2 g = float2(9.5);
  float2 id = floor(p / g);
  float r1 = rnd(id);
  float r2 = rnd(id + 71.0);
  float life = fract(t * (0.02 + 0.03 * r2) + r1);
  float r = mix(0.7, 2.3, r1 * r1) * smoothstep(0.0, 0.2, life);
  float2 d = p - (id + 0.5 + (float2(r1, r2) - 0.5) * 0.5) * g;
  float m = (1.0 - smoothstep(0.78, 1.0, length(d) / max(r, 0.05))) * (1.0 - smoothstep(0.9, 1.0, life));
  best = float3(d, r);
  mask = m;

  g = float2(29.0, 33.0);
  id = floor(p / g + float2(0.37, 0.19));
  r1 = rnd(id + 13.0);
  r2 = rnd(id + 47.0);
  life = fract(t * (0.025 + 0.03 * r1) + r2);
  r = mix(2.4, 6.4, r1) * smoothstep(0.0, 0.25, life) * step(0.35, r2);
  d = p - (id + 0.5 - float2(0.37, 0.19) + (float2(r2, r1) - 0.5) * 0.5) * g;
  d.x *= 1.0 + 0.10 * sin(d.y + r1 * 9.0);
  m = (1.0 - smoothstep(0.84, 1.0, length(d) / max(r, 0.05))) * (1.0 - smoothstep(0.94, 1.0, life));
  if (m > mask) { best = float3(d, r); mask = m; }

  float wide = 58.0;
  float col = floor(p.x / wide);
  float s1 = rnd(float2(col, 5.0));
  float turns = t * mix(0.045, 0.085, s1) + rnd(float2(col, 9.0)) * 3.0;
  float round = floor(turns);
  float w = turns - round;
  float s2 = rnd(float2(col, round + 21.0));
  float stops = 5.0;
  float go = w - 0.92 * sin(6.28318 * stops * w) / (6.28318 * stops);
  float y = go * (all.y + 130.0) - 30.0;
  float mid = (col + 0.5) * wide + (s2 - 0.5) * 24.0;
  float big = mix(4.6, 7.2, s2);
  float above = y - p.y;
  if (above > 0.0) {
    float far = above / (150.0 + 130.0 * s1);
    float line = abs(p.x - mid - path(p.y, s2));
    float half_w = big * 0.62 * (1.0 - 0.55 * min(far, 1.0));
    wiped = (1.0 - smoothstep(half_w * 0.72, half_w, line)) * (1.0 - smoothstep(0.35, 1.0, far));
    float step_y = 15.0;
    float k = floor(p.y / step_y);
    float r3 = rnd(float2(k, col * 3.0 + round));
    float br = mix(0.6, 2.1, r3) * (1.0 - smoothstep(0.5, 1.0, far));
    float by = (k + 0.3 + 0.4 * r3) * step_y;
    d = p - float2(mid + path(by, s2) + (r3 - 0.5) * 2.4, by);
    m = (1.0 - smoothstep(0.80, 1.0, length(d) / max(br, 0.05))) * step(big, y - by);
    if (m > mask) { best = float3(d, br); mask = m; }
  }
  d = p - float2(mid + path(y, s2), y);
  d.y *= d.y < 0.0 ? 0.62 : 1.0;
  d.x *= 1.0 + 0.12 * smoothstep(0.0, big, -d.y);
  m = 1.0 - smoothstep(0.86, 1.0, length(d) / big);
  if (m > 0.0 && m >= mask) { best = float3(d, big); mask = m; }

  half3 mist = veil.eval(xy).rgb;
  half3 clear = sharp.eval(xy).rgb;
  half3 pane = mix(clear, mist, 0.78) * 0.90 + 0.035;
  pane = mix(pane, clear, half(wiped * 0.88));
  if (mask <= 0.001) return half4(pane, 1.0);

  float2 n = best.xy / best.z;
  float l = min(length(n), 1.0);
  float2 look = xy - best.xy * u * (2.0 + 5.0 * (1.0 - l * 0.4)) - n * l * l * 10.0 * u;
  half3 in_drop = sharp.eval(look).rgb;
  in_drop *= half(mix(0.70, 1.22, smoothstep(-0.9, 0.9, n.y)));
  in_drop *= half(1.0 - 0.38 * smoothstep(0.62, 1.0, l) * (0.55 - 0.45 * n.y));
  float2 q = n - float2(-0.36, -0.42);
  in_drop += half(0.55 * (1.0 - smoothstep(0.0, 0.24, length(q))) * smoothstep(1.2, 3.0, best.z));
  in_drop += half(0.10 * smoothstep(0.55, 0.95, n.y) * smoothstep(1.0, 0.82, l));
  return half4(mix(pane, clamp(in_drop, 0.0, 1.0), half(mask)), 1.0);
}
"""
    }
}
