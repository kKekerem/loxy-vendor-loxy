/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;

import com.loxy.common.LoxyLiquidGlass;

/**
 * The engine of Loxy's liquid glass — ONE place that draws every glass surface of every part (user, 8 Dec: "sadece
 * o parçayı düzeltmek yerine cam parçasında olan hatayı düzelteceksin, otomatik tüm camlar düzelecek").
 *
 * <p>The material (8 Dec rework, "liquid glass'ı adam akıllı yap, iOS gibi olsun"): the reference's model —
 * a convex lens that enlarges the middle a little and bends the rim, what is behind softened as much as the variant
 * asks, colours seen through it more vivid, a hairline edge light (~1 dp, 9 Dec) brightest on the top-left corner
 * facing the light with a faint echo on the opposite one, a darker rim on the far side for depth. The presets are in {@link ParcaCam.Hazir}.
 * The previous material, kept as the preset ILK_ONAY: the approved glass (Stüdyo round "cam" v3 #9, 3 Dec 23:22 —
 * "EVETT BÖYLE ADAMIM", "en sonraki 9 varsayılan"; restored 8 Dec: "her cam aynı cam değil, senin bana ilk
 * verdiğin cam olacak"): a lens whose quarter-circle rim bends the backdrop with a slope profile, the red and blue
 * split at the rim, a soft crescent of light where the rim faces the light (from the top right) and a fainter one
 * opposite, a little light from above inside. Every part draws this one material; nothing per part changes it.
 * On top of that, everything a real system glass needs, solved here once:
 *
 * <ol>
 *   <li><b>Shadow in the same pass.</b> The contact shadow is computed from the shape's own distance field inside
 *       the shader (no blur filter, no second draw). Before drawing, the engine measures how much room the canvas
 *       clip leaves around the shape and shrinks the shadow to fit, so a shadow can never be cut by a view edge
 *       ("kesiliyor durduk yere kenarda").</li>
 *   <li><b>Never cut.</b> A swelling shape that would cross the canvas clip is fitted back inside it (the side
 *       that touches the edge stops; the shape stays a capsule), so an overshoot can never show a straight cut.</li>
 *   <li><b>G2 corners.</b> Cards use the constitution's super-ellipse corner (n = 4), capsules and circles stay
 *       round, so glass and flat parts share one geometry.</li>
 *   <li><b>Touch light.</b> While a finger is down the glass lights up softly around it (the reference's
 *       interactive glass "illuminates from within" where it is touched), following the finger.</li>
 *   <li><b>Own-content lenses.</b> A lens over the part's own content (a knob over its track, a tube over colours)
 *       gets a backdrop that already contains what is behind the part, so nothing empty shows through as black
 *       (see {@link ParcaCamCizer#icerikliCiz}).</li>
 *   <li><b>Vibrant colour.</b> A colour inside the glass is applied in the shader with its saturation and
 *       lightness kept (mix in linear light, then a vibrancy lift), so lit controls are as vivid as the reference's.</li>
 *   <li><b>Fallbacks.</b> GPUs without runtime shaders and "reduce transparency" get an opaque shape of the
 *       recipe's colour with the same corners and a drawn shadow.</li>
 * </ol>
 */
public final class ParcaCamMotoru {

    /** Shape kinds: a capsule / circle (round ends) or a card (super-ellipse corners). */
    public static final int SEKIL_KAPSUL = 0;
    public static final int SEKIL_KART = 1;

    private static final String SHADER = ""
            + "uniform shader sharp;\n"
            + "uniform shader frosted;\n"
            + "uniform float4 uRect;\n"
            + "uniform float uRadius;\n"
            + "uniform float uN;\n"
            + "uniform float uBezel;\n"
            + "uniform float uRefract;\n"
            + "uniform float uDisperse;\n"
            + "uniform float uFrost;\n"
            + "uniform half4 uTint;\n"
            + "uniform float uVivid;\n"
            + "uniform float2 uLight;\n"
            + "uniform float uSpec;\n"
            + "uniform float uLift;\n"
            + "uniform float uSat;\n"
            + "uniform float uEdge;\n"
            + "uniform float uPress;\n"
            + "uniform float uDp;\n"
            + "uniform half4 uShadow;\n"
            + "uniform float uShadowR;\n"
            + "uniform float uShadowY;\n"
            + "uniform float3 uTouch;\n"
            + "uniform float uTopGlow;\n"
            + "uniform float uMag;\n"
            + "uniform float uRim;\n"
            // a free shape (ParcaCamMaske): its softened mask gives the distance to the edge
            + "uniform shader uMask;\n"
            + "uniform float uMaskOn;\n"
            + "uniform float uMaskR;\n"
            // rounded box with super-ellipse corners when uN > 2 (n = 2 is the circular corner)
            + "float sdShape(float2 p, float2 b, float r) {\n"
            + "  float2 q = abs(p) - b + r;\n"
            + "  if (uN > 2.01 && q.x > 0.0 && q.y > 0.0) {\n"
            + "    float2 m = q / max(r, 1e-3);\n"
            + "    float l = pow(pow(m.x, uN) + pow(m.y, uN), 1.0 / uN);\n"
            + "    return (l - 1.0) * r + min(max(q.x, q.y), 0.0);\n"
            + "  }\n"
            + "  return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;\n"
            + "}\n"
            + "float sdAll(float2 p, float2 hb, float r) {\n"
            + "  if (uMaskOn > 0.5) {\n"
            + "    float2 cc = (uRect.xy + uRect.zw) * 0.5;\n"
            + "    float a = uMask.eval(p + cc).a;\n"
            + "    return (0.5 - a) * 2.0 * uMaskR;\n"
            + "  }\n"
            + "  return sdShape(p, hb, r);\n"
            + "}\n"
            + "half3 sat(half3 c, float s) {\n"
            + "  half l = dot(c, half3(0.2126, 0.7152, 0.0722));\n"
            + "  return mix(half3(l), c, half(s));\n"
            + "}\n"
            + "half3 look(float2 q) {\n"
            + "  return mix(sharp.eval(q).rgb, frosted.eval(q).rgb, half(uFrost));\n"
            + "}\n"
            + "half3 toLin(half3 c) { return c * c; }\n"
            + "half3 toGam(half3 c) { return sqrt(max(c, half3(0.0))); }\n"
            + "half4 main(float2 xy) {\n"
            + "  float2 c = (uRect.xy + uRect.zw) * 0.5;\n"
            + "  float2 hb = (uRect.zw - uRect.xy) * 0.5;\n"
            + "  float2 p = xy - c;\n"
            + "  float r = min(uRadius, min(hb.x, hb.y));\n"
            + "  float d = sdAll(p, hb, r);\n"
            // ---- outside: the contact shadow from the same distance field
            + "  if (d > 0.5) {\n"
            + "    if (uShadow.a <= 0.0 || uShadowR <= 0.5) return half4(0.0);\n"
            + "    float ds = sdAll(p - float2(0.0, uShadowY), hb, r);\n"
            + "    float k = 1.0 - smoothstep(-uShadowR * 0.35, uShadowR, ds);\n"
            + "    float a = uShadow.a * k * k;\n"
            + "    return half4(uShadow.rgb * a, a);\n"
            + "  }\n"
            + "  float e = uMaskOn > 0.5 ? 1.5 : 0.75;\n"
            + "  float2 g = float2(sdAll(p + float2(e, 0.0), hb, r) - sdAll(p - float2(e, 0.0), hb, r),\n"
            + "                    sdAll(p + float2(0.0, e), hb, r) - sdAll(p - float2(0.0, e), hb, r));\n"
            + "  float2 n = g / max(length(g), 1e-4);\n"
            + "  float bez = max(uBezel, 1.0);\n"
            + "  float t = clamp(1.0 + d / bez, 0.0, 1.0);\n"
            // ---- the lens: a convex glass. The middle shows the backdrop slightly enlarged (uMag); the curved rim
            // bends it inwards along the slope of a quarter-circle bezel (gentle where the bezel starts, strong at
            // the edge), so the edge is drawn by the bent picture itself
            + "  float u = min(t, 0.985);\n"
            + "  float slope = u / sqrt(1.0 - u * u);\n"
            + "  float prof = clamp(slope / 3.2, 0.0, 1.0);\n"
            + "  float k = uRefract * (1.0 + 0.25 * uPress);\n"
            + "  float2 off = -n * prof * k - p * uMag * (1.0 - 0.4 * t);\n"
            // ---- what is seen through it: blurred as much as the variant asks (regular glass softens what is
            // behind, clear glass barely), red and blue split a little only in the rim
            + "  half3 col;\n"
            + "  if (uDisperse > 0.001) {\n"
            + "    float2 sp = n * prof * k * 0.20 * uDisperse;\n"
            + "    col = half3(look(xy + off - sp).r, look(xy + off).g, look(xy + off + sp).b);\n"
            + "  } else {\n"
            + "    col = look(xy + off);\n"
            + "  }\n"
            // vibrancy: colours seen through glass get more saturated, a touch brighter
            + "  col = sat(col, uSat);\n"
            + "  col = clamp(col + half(uLift), 0.0, 1.0);\n"
            // a colour carried by the glass: mixed in linear light, then lifted
            + "  half3 tl = toGam(mix(toLin(col), toLin(uTint.rgb), uTint.a));\n"
            + "  col = clamp(sat(tl, 1.0 + uVivid * uTint.a), 0.0, 1.0);\n"
            + "  float2 L = normalize(uLight);\n"
            + "  float facing = max(0.0, dot(n, -L));\n"
            + "  float away = max(0.0, dot(n, L));\n"
            // ---- volume (9 Dec, "LIQUID GLASS DEĞİL Kİ BU DÜZ BLUR"; Apple's references studied up close): the
            // glass reads as a slab with a narrow rounded edge, not as a flat window. Inside the edge band the
            // side facing the light (top left) is lifted a little, the far side gathers the light that went
            // through (a soft caustic just inside the edge, as on the lock screen buttons) and the very far edge
            // is a touch deeper. No white anywhere: every term lifts or lowers the backdrop's own colour
            + "  float bev = pow(t, 2.4);\n"
            + "  col = col + (1.0 - col) * half(uEdge * 0.035 * pow(t, 5.0) * pow(facing, 2.0));\n"
            + "  float kost = smoothstep(0.25, 0.75, t) * (1.0 - smoothstep(0.80, 1.0, t));\n"
            + "  col = col + (1.0 - col) * half(uEdge * 0.045 * kost * pow(away, 1.6));\n"
            + "  col *= half(1.0 - uEdge * 0.06 * pow(t, 6.0) * away);\n"
            // ---- the first approved glass's soft crescent (only that variant uses it)
            + "  float band = smoothstep(0.45, 1.0, t);\n"
            + "  float lit = pow(facing, 3.0) * band * band;\n"
            + "  float back = pow(away, 3.0) * smoothstep(0.7, 1.0, t) * 0.35;\n"
            + "  col += half(uSpec * 0.55 * (lit + back));\n"
            // ---- the edge line (9 Dec, "çok ince bir çerçeve, beyaz fazla olmayacak, ışık sol üstten,
            // minnacık"): a hairline (~1 dp) all round, the backdrop's colour brightened, strongest on the top-left
            // corner, an echo on the opposite one, faint along the sides. A screen blend, never painted white
            + "  float dd = -d;\n"
            + "  float w = max(1.0, 0.6 * uDp);\n"
            + "  float hat = 1.0 - smoothstep(0.0, w, dd);\n"
            // 9 Dec 23:21 ("parçalarda aşırı bir beyaz çizgi var"): about half as bright, the sides almost gone
            // 10 Dec 00:11 ("çok ama çok ince bir çizgi … sol üstten ışık … kalınlığı artmayacak"): only the
            // hairline, the same width on every size, lit from the top left, fading round to almost nothing
            // 10 Dec 07:42 (note 78, "ince şerit, minnacık, sol üstten ışık, kalınlık değişmeyecek"): the strip is
            // visible all round so its width never seems to change; only its brightness follows the light
            + "  float isik = 0.30 + 0.70 * pow(facing, 1.8);\n"
            + "  half lum = half(uRim * 0.26 * isik * hat);\n"
            + "  col = col + (1.0 - col) * lum;\n"
            + "  col += half(uPress * 0.05 * (1.0 - t));\n"
            + "  float gy = clamp(1.0 - (p.y + hb.y) / max(2.0 * hb.y, 1.0), 0.0, 1.0);\n"
            + "  col += half(uTopGlow * pow(gy, 2.2) * (0.55 + 0.45 * t));\n"
            // touch light: a soft glow inside the glass around the finger
            + "  if (uTouch.z > 0.001) {\n"
            + "    float2 tp = xy - uTouch.xy;\n"
            + "    float rr = 46.0 * uDp;\n"
            + "    half gl = half(uTouch.z * 0.14 * exp(-dot(tp, tp) / (rr * rr)));\n"
            + "    col = col + (1.0 - col) * gl;\n"
            + "  }\n"
            + "  float a = clamp(0.5 - d, 0.0, 1.0);\n"
            + "  return half4(col * a, a);\n"
            + "}\n";

    private final float mDensity;
    private final RuntimeShader mShader;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    /** A free shape for the next draws (null = the rounded box from the rect). */
    private ParcaCamMaske mMaske;
    private static android.graphics.BitmapShader sBosMaske;

    /** Gives the next draws a free shape ({@link ParcaCamMaske}); null returns to the rounded box. */
    public void setMaske(ParcaCamMaske m) {
        mMaske = m;
    }

    private static android.graphics.Shader bosMaske() {
        if (sBosMaske == null) {
            sBosMaske = new android.graphics.BitmapShader(
                    android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888),
                    android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP);
        }
        return sBosMaske;
    }
    private final Paint mYedek = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix mMatrix = new Matrix();
    private final Matrix mFrostMatrix = new Matrix();
    private final Rect mClip = new Rect();
    private final RectF mSekil = new RectF();
    private final android.graphics.Path mYol = new android.graphics.Path();
    private BitmapShader mSharp;
    private BitmapShader mFrosted;
    private Bitmap mSonKeskin;
    private int mBitmapW;
    private int mBitmapH;
    private int mFrostW;
    private int mFrostH;
    private float mDokunX;
    private float mDokunY;
    private float mDokunGuc;
    private float mCanlilik = 0.35f;

    public static boolean destekli() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU;
    }

    public ParcaCamMotoru(float density) {
        mDensity = density;
        mShader = destekli() ? new RuntimeShader(SHADER) : null;
        mCanliShader = destekli() ? new RuntimeShader(SHADER) : null;
    }

    // ------------------------------------------------------------------ the real glass (10 Dec, Anayasa Madde 72)

    /** Blur radius (dp) at frost 1; the default glass sits at 0.15 of it (1.5 dp: a light softening). */
    public static final float BULANIK_DP = 10f;

    /** The live glass: its own shader (the "sharp" input is the node's content) and its node. */
    private final RuntimeShader mCanliShader;
    private android.graphics.RenderNode mCanliNode;
    private final Matrix mTers = new Matrix();
    private final Matrix mMaskeM = new Matrix();

    /**
     * Draws the glass over what is REALLY behind it: [kaynak] is what the stage sees (its content, live, in stage
     * coordinates) and [gorunumdenSahneye] maps this canvas's coordinates to the stage's. A node the size of the
     * shape plus its margin (the bend reaches a little outside the shape; the shadow lies around it) draws that
     * content under the shape, and the shader bends it as a RenderEffect: the text, cards and pictures behind the
     * glass are seen through it in the same frame, as they move. No picture, no blur.
     */
    public void cizCanli(Canvas c, android.graphics.RenderNode kaynak, Matrix gorunumdenSahneye, RectF r,
            float yaricap, int sekil, LoxyLiquidGlass.Params p, float basili) {
        if (r.isEmpty() || mCanliShader == null || !c.isHardwareAccelerated()) {
            ciz(c, r, yaricap, sekil, p, basili);
            return;
        }
        sigdir(c, r);
        RectF s = mSekil;
        float rad = Math.min(yaricap, Math.min(s.width(), s.height()) / 2f);
        int golge = p.shadow;
        float golgeR = 12f * mDensity * (1f + 0.3f * basili);
        float golgeY = 3f * mDensity * (1f + 0.6f * basili);
        if ((golge >>> 24) != 0) {
            float oda = Math.min(Math.min(s.left - mClip.left, mClip.right - s.right),
                    Math.min(s.top - mClip.top, mClip.bottom - s.bottom - golgeY));
            if (oda < golgeR) {
                float k = Math.max(0f, oda) / golgeR;
                golgeR = Math.max(0f, oda);
                golge = (Math.round(((golge >>> 24) & 0xFF) * k) << 24) | (golge & 0x00FFFFFF);
            }
        } else {
            golgeR = 0f;
        }
        // the node: the shape, its shadow and the reach of the bend
        float pay = 2f + (golgeR > 0f ? golgeR + Math.abs(golgeY) : 0f);
        float kirilma = p.refractDp * mDensity * 1.3f + 2f;
        float m = Math.max(pay, 0f) + kirilma;
        int L = (int) Math.floor(Math.max(mClip.left, s.left - m));
        int T = (int) Math.floor(Math.max(mClip.top, s.top - m));
        int R = (int) Math.ceil(Math.min(mClip.right, s.right + m));
        int B = (int) Math.ceil(Math.min(mClip.bottom, s.bottom + m));
        if (R - L < 2 || B - T < 2) return;
        if (mCanliNode == null) mCanliNode = new android.graphics.RenderNode("LoxyCam");
        android.graphics.RenderNode n = mCanliNode;

        // 10 Dec 19:10 ("kasıyo"): nothing is rebuilt that did not change. The node's recording (where it is and
        // which part of the stage it shows) only when the place moved; the effect (the shader's numbers are copied
        // into it) only when a number changed. What is behind changing (a list scrolling under a still bar) needs
        // neither: the GPU redraws the node because the content it shows changed.
        gorunumdenSahneye.getValues(mMatrisDeger);
        boolean yerDegisti = L != mSonL || T != mSonT || R != mSonR || B != mSonB || mSonKaynak != kaynak
                || !java.util.Arrays.equals(mMatrisDeger, mSonMatris);
        if (yerDegisti || !n.hasDisplayList()) {
            n.setPosition(L, T, R, B);
            android.graphics.RecordingCanvas rc = n.beginRecording();
            try {
                // node coordinates → this canvas (+L,T) → the stage: draw the stage's content through the inverse
                if (!gorunumdenSahneye.invert(mTers)) mTers.reset();
                rc.translate(-L, -T);
                rc.concat(mTers);
                rc.drawRenderNode(kaynak);
            } finally {
                n.endRecording();
            }
            mSonL = L;
            mSonT = T;
            mSonR = R;
            mSonB = B;
            mSonKaynak = kaynak;
            System.arraycopy(mMatrisDeger, 0, mSonMatris, 0, 9);
        }

        float yari = Math.min(s.width(), s.height()) / 2f;
        float kapsam = rad;
        float us = 2f;
        if (sekil == SEKIL_KART) {
            kapsam = Math.min(com.loxy.common.LoxySquircle.extent(rad, com.loxy.common.LoxySquircle.N_CARD), yari);
            us = com.loxy.common.LoxySquircle.exponent(rad, kapsam, com.loxy.common.LoxySquircle.N_CARD);
        }
        float bulanik = Math.max(0f, p.frost) * BULANIK_DP * mDensity;
        float pr = Math.max(0f, Math.min(1f, basili));
        float[] k = mAnahtar;
        int x = 0;
        k[x++] = s.left - L; k[x++] = s.top - T; k[x++] = s.right - L; k[x++] = s.bottom - T;
        k[x++] = kapsam; k[x++] = us; k[x++] = p.bezelDp; k[x++] = p.refractDp; k[x++] = p.dispersion;
        k[x++] = p.tint; k[x++] = mCanlilik; k[x++] = p.lightX; k[x++] = p.lightY; k[x++] = p.specular;
        k[x++] = p.lift; k[x++] = p.saturation; k[x++] = p.edgeShade; k[x++] = pr; k[x++] = golge;
        k[x++] = golgeR; k[x++] = golgeY; k[x++] = mDokunX - L; k[x++] = mDokunY - T; k[x++] = mDokunGuc;
        k[x++] = p.topGlow; k[x++] = p.magnify; k[x++] = p.rimLight; k[x++] = bulanik;
        k[x++] = mMaske != null ? System.identityHashCode(mMaske) : 0f;
        if (mEtki != null && n.hasDisplayList() && java.util.Arrays.equals(k, mSonAnahtar) && !yerDegisti) {
            c.drawRenderNode(n);
            return;
        }
        // the numbers are in the node's own coordinates: moving the glass (a page swipe) changes none of them
        if (mEtki == null || !java.util.Arrays.equals(k, mSonAnahtar)) {
            RuntimeShader sh = mCanliShader;
            // a stand-in for the frosted input: the blur is a separate, cheaper step below
            sh.setInputShader("frosted", bosMaske());
            sh.setFloatUniform("uRect", k[0], k[1], k[2], k[3]);
            sh.setFloatUniform("uRadius", kapsam);
            sh.setFloatUniform("uN", us);
            sh.setFloatUniform("uBezel", p.bezelDp * mDensity);
            sh.setFloatUniform("uRefract", p.refractDp * mDensity);
            sh.setFloatUniform("uDisperse", p.dispersion);
            sh.setFloatUniform("uFrost", 0f);
            float ta = ((p.tint >>> 24) & 0xFF) / 255f;
            sh.setFloatUniform("uTint", ((p.tint >> 16) & 0xFF) / 255f, ((p.tint >> 8) & 0xFF) / 255f,
                    (p.tint & 0xFF) / 255f, ta);
            sh.setFloatUniform("uVivid", mCanlilik);
            sh.setFloatUniform("uLight", p.lightX, p.lightY);
            sh.setFloatUniform("uSpec", p.specular);
            sh.setFloatUniform("uLift", p.lift);
            sh.setFloatUniform("uSat", p.saturation);
            sh.setFloatUniform("uEdge", p.edgeShade);
            sh.setFloatUniform("uPress", pr);
            sh.setFloatUniform("uDp", mDensity);
            float ga = ((golge >>> 24) & 0xFF) / 255f;
            sh.setFloatUniform("uShadow", ((golge >> 16) & 0xFF) / 255f, ((golge >> 8) & 0xFF) / 255f,
                    (golge & 0xFF) / 255f, ga);
            sh.setFloatUniform("uShadowR", golgeR);
            sh.setFloatUniform("uShadowY", golgeY);
            sh.setFloatUniform("uTouch", mDokunX - L, mDokunY - T, mDokunGuc);
            sh.setFloatUniform("uTopGlow", p.topGlow * (1f + 0.4f * pr));
            sh.setFloatUniform("uMag", p.magnify);
            sh.setFloatUniform("uRim", p.rimLight);
            if (mMaske != null) {
                // the free shape's mask lives in canvas coordinates: shift it into the node's
                mMaske.shader.getLocalMatrix(mMaskeM);
                Matrix kayik = new Matrix(mMaskeM);
                kayik.postTranslate(-L, -T);
                mMaske.shader.setLocalMatrix(kayik);
                sh.setInputShader("uMask", mMaske.shader);
            } else {
                sh.setInputShader("uMask", bosMaske());
            }
            sh.setFloatUniform("uMaskOn", mMaske != null ? 1f : 0f);
            sh.setFloatUniform("uMaskR", mMaske != null ? mMaske.yaricap : 1f);
            // 10 Dec 17:50 ("sıvı cam aynen appleninki … arkayı az bulanıklaştırıyosa o da olacak"), 19:10 ("bu kadar
            // blur fazla. ayarlanabilsin"): a light softening before the bend, its amount from Loxy UI → Cam
            android.graphics.RenderEffect e = android.graphics.RenderEffect.createRuntimeShaderEffect(sh, "sharp");
            if (bulanik >= 0.5f) {
                e = android.graphics.RenderEffect.createChainEffect(e,
                        android.graphics.RenderEffect.createBlurEffect(bulanik, bulanik, Shader.TileMode.CLAMP));
            }
            if (mMaske != null) mMaske.shader.setLocalMatrix(mMaskeM);
            mEtki = e;
            n.setRenderEffect(e);
            System.arraycopy(k, 0, mSonAnahtar, 0, k.length);
        }
        c.drawRenderNode(n);
    }

    private final float[] mMatrisDeger = new float[9];
    private final float[] mSonMatris = new float[9];
    private final float[] mAnahtar = new float[29];
    private final float[] mSonAnahtar = new float[29];
    private int mSonL = Integer.MIN_VALUE;
    private int mSonT;
    private int mSonR;
    private int mSonB;
    private android.graphics.RenderNode mSonKaynak;
    private android.graphics.RenderEffect mEtki;

    /**
     * Sets the backdrop. [buzlu] may be null (a blurred copy is made once). The same bitmap is not re-wrapped, so
     * setting it every frame is cheap.
     */
    public void setArka(Bitmap keskin, Bitmap buzlu) {
        if (keskin == null) return;
        if (keskin == mSonKeskin && mSharp != null) return;
        if (buzlu == null) buzlu = LoxyLiquidGlass.makeFrosted(keskin, 18f);
        mSonKeskin = keskin;
        mBitmapW = keskin.getWidth();
        mBitmapH = keskin.getHeight();
        mFrostW = buzlu.getWidth();
        mFrostH = buzlu.getHeight();
        mSharp = new BitmapShader(keskin, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        mFrosted = new BitmapShader(buzlu, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        if (Build.VERSION.SDK_INT >= 33) {
            mSharp.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
            mFrosted.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
        }
    }

    /** A backdrop that changes content every frame (own-content lens): always re-wrapped. */
    public void setArkaHer(Bitmap keskin) {
        mSonKeskin = null;
        setArka(keskin, keskin);
        mSonKeskin = null;
    }

    /** Maps the backdrop to cover a frame of [fw] x [fh] px whose top-left is at ([sol], [ust]) on the canvas. */
    public void setCerceve(int fw, int fh, float sol, float ust) {
        if (mSharp == null) return;
        float s = Math.max(fw / (float) mBitmapW, fh / (float) mBitmapH);
        mMatrix.setScale(s, s);
        mMatrix.postTranslate(sol - (mBitmapW * s - fw) / 2f, ust - (mBitmapH * s - fh) / 2f);
        mSharp.setLocalMatrix(mMatrix);
        float fs = Math.max(fw / (float) mFrostW, fh / (float) mFrostH);
        mFrostMatrix.setScale(fs, fs);
        mFrostMatrix.postTranslate(sol - (mFrostW * fs - fw) / 2f, ust - (mFrostH * fs - fh) / 2f);
        mFrosted.setLocalMatrix(mFrostMatrix);
    }

    /** Touch light at ([x], [y]) on the canvas, strength 0..1 (0 = off). */
    public void setDokunus(float x, float y, float guc) {
        mDokunX = x;
        mDokunY = y;
        mDokunGuc = Math.max(0f, Math.min(1f, guc));
    }

    /** How much colour inside the glass is lifted in saturation (0 = as mixed, default 0.35). */
    public void setCanlilik(float c) {
        mCanlilik = Math.max(0f, c);
    }

    public boolean hazir() {
        return mShader != null && mSharp != null;
    }

    /**
     * Draws a glass shape. [r] is in canvas coordinates; [yaricap] the corner radius (half the height for a
     * capsule); [sekil] {@link #SEKIL_KAPSUL} or {@link #SEKIL_KART}; [basili] 0..1 bends a little more.
     * The shape is fitted inside the canvas clip and the shadow shrunk to the room left, so nothing is ever cut.
     */
    public void ciz(Canvas c, RectF r, float yaricap, int sekil, LoxyLiquidGlass.Params p, float basili) {
        if (r.isEmpty()) return;
        sigdir(c, r);
        RectF s = mSekil;
        float rad = Math.min(yaricap, Math.min(s.width(), s.height()) / 2f);
        // shadow: as asked by the recipe, but never wider than the room the clip leaves (no cut halo)
        int golge = p.shadow;
        float golgeR = 12f * mDensity * (1f + 0.3f * basili);
        float golgeY = 3f * mDensity * (1f + 0.6f * basili);
        if ((golge >>> 24) != 0) {
            float oda = Math.min(Math.min(s.left - mClip.left, mClip.right - s.right),
                    Math.min(s.top - mClip.top, mClip.bottom - s.bottom - golgeY));
            if (oda < golgeR) {
                float k = Math.max(0f, oda) / golgeR;
                golgeR = Math.max(0f, oda);
                golge = (Math.round(((golge >>> 24) & 0xFF) * k) << 24) | (golge & 0x00FFFFFF);
            }
        } else {
            golgeR = 0f;
        }
        if (mShader == null || mSharp == null) {
            yedek(c, s, rad, sekil, p, golge, golgeR, golgeY);
            return;
        }
        mShader.setInputShader("sharp", mSharp);
        mShader.setInputShader("frosted", mFrosted);
        mShader.setFloatUniform("uRect", s.left, s.top, s.right, s.bottom);
        // 10 Dec (notes 74/76/79, "hiçbir yerde kare"): Apple-like continuous corners, the same as LoxySquircle:
        // the curve spans ~1.7 x the radius, so the corner reads as round as asked; a capsule keeps true half circles
        float yari = Math.min(s.width(), s.height()) / 2f;
        float kapsam = rad;
        float us = 2f;
        if (sekil == SEKIL_KART) {
            kapsam = Math.min(com.loxy.common.LoxySquircle.extent(rad, com.loxy.common.LoxySquircle.N_CARD), yari);
            us = com.loxy.common.LoxySquircle.exponent(rad, kapsam, com.loxy.common.LoxySquircle.N_CARD);
        }
        mShader.setFloatUniform("uRadius", kapsam);
        mShader.setFloatUniform("uN", us);
        mShader.setFloatUniform("uBezel", p.bezelDp * mDensity);
        mShader.setFloatUniform("uRefract", p.refractDp * mDensity);
        mShader.setFloatUniform("uDisperse", p.dispersion);
        mShader.setFloatUniform("uFrost", p.frost);
        float ta = ((p.tint >>> 24) & 0xFF) / 255f;
        mShader.setFloatUniform("uTint", ((p.tint >> 16) & 0xFF) / 255f, ((p.tint >> 8) & 0xFF) / 255f,
                (p.tint & 0xFF) / 255f, ta);
        mShader.setFloatUniform("uVivid", mCanlilik);
        mShader.setFloatUniform("uLight", p.lightX, p.lightY);
        mShader.setFloatUniform("uSpec", p.specular);
        mShader.setFloatUniform("uLift", p.lift);
        mShader.setFloatUniform("uSat", p.saturation);
        mShader.setFloatUniform("uEdge", p.edgeShade);
        mShader.setFloatUniform("uPress", Math.max(0f, Math.min(1f, basili)));
        mShader.setFloatUniform("uDp", mDensity);
        float ga = ((golge >>> 24) & 0xFF) / 255f;
        mShader.setFloatUniform("uShadow", ((golge >> 16) & 0xFF) / 255f, ((golge >> 8) & 0xFF) / 255f,
                (golge & 0xFF) / 255f, ga);
        mShader.setFloatUniform("uShadowR", golgeR);
        mShader.setFloatUniform("uShadowY", golgeY);
        mShader.setFloatUniform("uTouch", mDokunX, mDokunY, mDokunGuc);
        mShader.setFloatUniform("uTopGlow", p.topGlow * (1f + 0.4f * Math.max(0f, Math.min(1f, basili))));
        mShader.setFloatUniform("uMag", p.magnify);
        mShader.setFloatUniform("uRim", p.rimLight);
        mShader.setInputShader("uMask", mMaske != null ? mMaske.shader : bosMaske());
        mShader.setFloatUniform("uMaskOn", mMaske != null ? 1f : 0f);
        mShader.setFloatUniform("uMaskR", mMaske != null ? mMaske.yaricap : 1f);
        mPaint.setShader(mShader);
        float pad = 2f + (golgeR > 0f ? golgeR + Math.abs(golgeY) : 0f);
        c.drawRect(Math.max(mClip.left, s.left - pad), Math.max(mClip.top, s.top - pad),
                Math.min(mClip.right, s.right + pad), Math.min(mClip.bottom, s.bottom + pad), mPaint);
    }

    /**
     * Fits [r] inside the canvas clip (1 px in): a side that would cross the clip stops at it. Result in
     * {@link #mSekil}; the clip in {@link #mClip}.
     */
    private void sigdir(Canvas c, RectF r) {
        if (!c.getClipBounds(mClip)) mClip.set(-100000, -100000, 100000, 100000);
        mSekil.set(Math.max(r.left, mClip.left + 1f), Math.max(r.top, mClip.top + 1f),
                Math.min(r.right, mClip.right - 1f), Math.min(r.bottom, mClip.bottom - 1f));
        if (mSekil.width() < 2f || mSekil.height() < 2f) mSekil.set(r);
    }

    /** The opaque stand-in: same shape and corners, the recipe's colour, a drawn shadow. */
    private void yedek(Canvas c, RectF s, float rad, int sekil, LoxyLiquidGlass.Params p, int golge, float golgeR,
            float golgeY) {
        int ta = (p.tint >>> 24) & 0xFF;
        int renk = 0xFF000000 | (p.tint & 0x00FFFFFF);
        if (ta < 0x80) renk = (p.tint & 0x00FFFFFF) == 0 ? 0xFF2C2C2E : 0xFFE5E5EA;
        mYedek.setColor(renk);
        if ((golge >>> 24) != 0 && golgeR > 0f) mYedek.setShadowLayer(golgeR * 0.6f, 0f, golgeY, golge);
        mYol.reset();
        if (mMaske != null) mYol.set(mMaske.yol);
        else if (sekil == SEKIL_KART) com.loxy.common.LoxySquircle.addRect(mYol, s, rad, com.loxy.common.LoxySquircle.N_CARD);
        else mYol.addRoundRect(s, rad, rad, android.graphics.Path.Direction.CW);
        c.drawPath(mYol, mYedek);
        mYedek.clearShadowLayer();
    }
}
