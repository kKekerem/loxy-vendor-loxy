/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.annotation.TargetApi;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.RecordingCanvas;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.util.Log;
import android.view.View;

import com.loxy.common.LoxyCam;
import com.loxy.common.LoxyEdge;
import com.loxy.common.LoxyGlassHue;
import com.loxy.common.LoxyGlassShape;

import java.lang.ref.WeakReference;

/**
 * THE glass as a piece a part moves over its own drawing: the held knob of a switch or a slider, the travelling piece of
 * a segmented control (the reference: "the knob transforms into Liquid Glass during interaction"). The same shader as the
 * framework's own controls have (LoxyMaterial.Lens, {@link LoxyGlassShape#GLASS_HELD}) with the numbers of the glass file
 * (item 421, {@link LoxyCam}, place "tutamak"); nothing about glass is decided here.
 *
 * <pre>
 *   if (!mMercek.gezdir(canvas, knobRect, radius, "parca.tutamak.buyut_anahtar", this::drawTrack, held)) drawTrack(canvas);
 * </pre>
 */
public final class ParcaMercek {
    private static final String TAG = "ParcaMercek";
    /** The place of everything a finger holds. */
    public static final String YER = "tutamak";

    /** Draws the part's own content under the glass, in the part's coordinates. */
    public interface Icerik {
        void ciz(Canvas c);
    }

    private final WeakReference<View> mGorunum;
    private final RenderNode mDugum = new RenderNode("loxy tutamak");
    private final Path mYol = new Path();
    private RuntimeShader mGolge;
    private boolean mYok;

    public ParcaMercek(View v) {
        mGorunum = new WeakReference<>(v);
        LoxyCam.watch(v.getContext(), null);
    }

    /**
     * What [icerik] draws with the glass lying on it at [r]: outside it as it is, inside it only what the glass lets
     * through; [buyut]: the line of the glass file that says how much larger it looks there. False, and nothing drawn: no
     * glass here; the caller draws the content itself.
     */
    public boolean gezdir(Canvas c, RectF r, float yaricap, String buyut, Icerik icerik, float t) {
        final int n = c.save();
        final boolean oldu = ciz(c, r, yaricap, LoxyCam.now().share(buyut), icerik, t);
        if (oldu) {
            mYol.rewind();
            mYol.addRoundRect(r, yaricap, yaricap, Path.Direction.CW); // parca: camın kendisi
            c.clipOutPath(mYol);
            icerik.ciz(c);
        }
        c.restoreToCount(n);
        return oldu;
    }

    /**
     * The glass on [r] (corner [yaricap]) over what [icerik] draws; [buyut]: how much larger things look through it, [t]:
     * 0 as if it were not there, 1 the whole glass. The caller draws what is outside it. False: no glass here (a picture
     * taken in software, a place the user wants without glass), and the knob stays what it is.
     */
    public boolean ciz(Canvas c, RectF r, float yaricap, float buyut, Icerik icerik, float t) {
        final View v = mGorunum.get();
        if (v == null || r.isEmpty()) return false;
        final float k = Math.max(0f, Math.min(1f, t));
        final ParcaResim.Cam resim = ParcaResim.ic(v);
        if (resim != null) return resim.mercek(c, r, yaricap, k, icerik);
        final LoxyCam cam = LoxyCam.now();
        final int tur = cam.kind(YER);
        if (tur == LoxyCam.NONE || mYok || !c.isHardwareAccelerated() || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return false;
        }
        final float d = v.getResources().getDisplayMetrics().density;
        final boolean koyu = (v.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        mYol.rewind();
        mYol.addRoundRect(r, yaricap, yaricap, Path.Direction.CW); // parca: camın kendisi
        final int n = c.save();
        c.clipPath(mYol);
        final boolean oldu = buk(c, r, yaricap, buyut, icerik, k, cam.glass(YER, tur), d, koyu);
        c.restoreToCount(n);
        if (oldu) LoxyEdge.along(c, mYol, r, koyu ? 0xFF000000 : 0xFFFFFFFF, k, d, 1f);
        return oldu;
    }

    @TargetApi(Build.VERSION_CODES.TIRAMISU)
    private boolean buk(Canvas c, RectF r, float yaricap, float buyut, Icerik icerik, float t, LoxyCam.Glass cam, float d,
            boolean koyu) {
        // a pixel of air on each side: the picture under the glass ends outside its edge
        final int x = (int) Math.floor(r.left) - 2;
        final int y = (int) Math.floor(r.top) - 2;
        final int w = (int) Math.ceil(r.right) + 2 - x;
        final int h = (int) Math.ceil(r.bottom) + 2 - y;
        try {
            if (mGolge == null) mGolge = new RuntimeShader(LoxyGlassShape.GLASS_HELD);
            final LoxyCam.Look l = cam.box(Math.min(r.width(), r.height()) / 2f, d, koyu, LoxyCam.GROUND_NONE, 0,
                    LoxyGlassHue.NEUTRAL);
            LoxyGlassShape.held(mGolge, l, r.left - x, r.top - y, r.width(), r.height(), yaricap, buyut, t);
            RenderEffect e = RenderEffect.createRuntimeShaderEffect(mGolge, "backdrop");
            final float bulanik = l.blur * t;
            if (bulanik >= 0.5f) {
                e = RenderEffect.createChainEffect(e,
                        RenderEffect.createBlurEffect(bulanik, bulanik, Shader.TileMode.DECAL));
            }
            mDugum.setPosition(x, y, x + w, y + h);
            mDugum.setRenderEffect(e);
        } catch (RuntimeException ex) {
            Log.w(TAG, "no glass under the finger: " + ex.getMessage());
            mYok = true;
            return false;
        }
        final RecordingCanvas rc = mDugum.beginRecording(w, h);
        try {
            rc.translate(-x, -y);
            icerik.ciz(rc);
        } finally {
            mDugum.endRecording();
        }
        c.drawRenderNode(mDugum);
        return true;
    }
}
