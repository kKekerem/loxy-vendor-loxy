/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RecordingCanvas;
import android.graphics.Rect;
import android.graphics.RenderNode;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;

import java.util.ArrayList;
import java.util.List;

/**
 * The stage of real glass (user, 10 Dec: "senin yaptığın sıvı cam sıvı cam da değil. arkaplanı gösteriyor. halbuki
 * cam olması lazım arkasında hangi malzeme varsa göstermesi lazım"; Anayasa Madde 72).
 *
 * <p>A container for a window's whole content. Every frame it does what a real glass needs:
 * <ol>
 *   <li><b>The content, recorded.</b> Its children are drawn into a {@link RenderNode} (by reference: each child's
 *       own display list, so this costs almost nothing) and that node is what the screen shows. Glass parts leave
 *       themselves out of this pass ({@link #atla}).</li>
 *   <li><b>What the glass sees.</b> A second node holds what is behind the window when there is something
 *       (the wallpaper on a home screen — {@link #arkaResim}), the stage's ground colour, then the recorded
 *       content. Because it refers to the children's live display lists, a list scrolling under a bar, a video
 *       playing under its controls or a card changing under a popover are seen through the glass in the same
 *       frame.</li>
 *   <li><b>The glass layer.</b> After the content, every top-level glass part (one that is not inside another
 *       glass part) is drawn at its place, with its transforms, alpha and the clip of the containers it sits in.
 *       Its glass ({@link ParcaCamKatmani}) asks {@link #aktif()} for this stage and draws the second node bent
 *       by the glass shader as a {@code RenderEffect}: the real thing behind it, every frame, no picture, no
 *       blur.</li>
 * </ol>
 * Nothing above the content is part of what the glass sees, so the glass never sees itself (no feedback, no cycle).
 * Glass parts outside a stage, software canvases and GPUs without runtime shaders keep the older drawing.
 */
public class ParcaCamSahnesi extends FrameLayout {

    /** The stage whose glass layer is being drawn now (UI thread only); null outside that pass. */
    private static ParcaCamSahnesi sAktif;
    /** The top-level glass part being drawn in that layer now. */
    private static View sCizilen;
    /** Views drawn above the glass (the home's icons over its dock): lifted into the glass layer, in order. */
    private static final java.util.Set<View> sUstler =
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    /** Stages attached to a window (UI thread), so a glass setting change redraws them all. */
    private static final java.util.Set<ParcaCamSahnesi> sSahneler =
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    private final RenderNode mIcerik = new RenderNode("LoxyCamIcerik");
    private final RenderNode mKaynak = new RenderNode("LoxyCamKaynak");
    private final List<View> mCamlar = new ArrayList<>();
    private final Matrix mM = new Matrix();
    private final Rect mGorunur = new Rect();
    private final int[] mKonum = new int[2];
    private final Paint mBoya = new Paint(Paint.FILTER_BITMAP_FLAG);
    private ParcaZemin mArka;
    private Integer mZeminRengi;
    private boolean mKapali;

    public ParcaCamSahnesi(Context c) {
        this(c, null);
    }

    public ParcaCamSahnesi(Context c, AttributeSet a) {
        super(c, a);
        setWillNotDraw(false);
    }

    // ------------------------------------------------------------------ API

    /**
     * Puts [activity]'s content on a stage: the content view moves inside a new stage that becomes the content.
     * Call after setContentView. Returns the stage (the existing one if there is already one).
     */
    public static ParcaCamSahnesi kur(Activity activity) {
        ViewGroup icerik = activity.findViewById(android.R.id.content);
        if (icerik == null) return null;
        if (icerik.getChildCount() == 1 && icerik.getChildAt(0) instanceof ParcaCamSahnesi) {
            return (ParcaCamSahnesi) icerik.getChildAt(0);
        }
        ParcaCamSahnesi s = new ParcaCamSahnesi(activity);
        List<View> cocuklar = new ArrayList<>();
        List<ViewGroup.LayoutParams> lp = new ArrayList<>();
        for (int i = 0; i < icerik.getChildCount(); i++) {
            cocuklar.add(icerik.getChildAt(i));
            lp.add(icerik.getChildAt(i).getLayoutParams());
        }
        icerik.removeAllViews();
        for (int i = 0; i < cocuklar.size(); i++) {
            ViewGroup.LayoutParams p = lp.get(i);
            s.addView(cocuklar.get(i), p instanceof LayoutParams ? p : new LayoutParams(LayoutParams.MATCH_PARENT,
                    LayoutParams.MATCH_PARENT));
        }
        icerik.addView(s, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        Drawable d = activity.getWindow().getDecorView().getBackground();
        if (d instanceof ColorDrawable) s.zeminRengi(((ColorDrawable) d).getColor());
        return s;
    }

    /** The nearest stage holding [v], or null. */
    public static ParcaCamSahnesi bul(View v) {
        for (ViewParent p = v == null ? null : v.getParent(); p != null; p = p.getParent()) {
            if (p instanceof ParcaCamSahnesi) return (ParcaCamSahnesi) p;
        }
        return v instanceof ParcaCamSahnesi ? (ParcaCamSahnesi) v : null;
    }

    /** The stage drawing its glass layer right now (for {@link ParcaCamKatmani}); null otherwise. */
    public static ParcaCamSahnesi aktif() {
        return sAktif;
    }

    /**
     * The stage whose glass layer is drawing [v] itself right now, else null. Only these draws may bend the live
     * content: their drawing never ends up inside the recorded content, so the glass can never see itself (a
     * glass part nested in another glass part keeps the older drawing — glass on glass is avoided anyway).
     */
    public static ParcaCamSahnesi canliIcin(View v) {
        return sAktif != null && sCizilen == v ? sAktif : null;
    }

    /**
     * What is behind the window itself (a home screen's wallpaper, drawn by the system, not by this window): the
     * glass sees it under the content. null = nothing (the ground colour).
     */
    public ParcaCamSahnesi arkaResim(ParcaZemin z) {
        mArka = z;
        invalidate();
        return this;
    }

    /** The colour under the content where the content draws nothing (the window's ground). */
    public ParcaCamSahnesi zeminRengi(int renk) {
        mZeminRengi = renk;
        invalidate();
        return this;
    }

    /** Turns the stage off (everything draws as it did before: glass from pictures). */
    public ParcaCamSahnesi kapali(boolean k) {
        mKapali = k;
        invalidate();
        return this;
    }

    boolean canli() {
        // the canvas decides (a window's GPU canvas, or an offscreen RenderNode recording); software canvases
        // never reach the live path (dispatchDraw and atla check the canvas)
        // a system with its own glass (android.view.View "is glass") needs no stage at all
        return !mKapali && ParcaCamMotoru.destekli() && !SistemCam.var();
    }

    /** What the glass sees (in this stage's coordinates). */
    RenderNode kaynak() {
        return mGuncelKaynak != null ? mGuncelKaynak : mKaynak;
    }

    /** What the glass being drawn now sees: the content plus the lifted layers drawn before it. */
    private RenderNode mGuncelKaynak;
    /** One source per lifted layer this frame (reused frame to frame, so the glass need not re-record). */
    private final List<RenderNode> mKaynakHavuzu = new ArrayList<>();
    /** Direct children drawn after a glass part this frame (lifted whole, above it). */
    private final java.util.Set<View> mGruplar = new java.util.HashSet<>();
    /** The lifted layers' own recordings, kept until the layer changes. */
    private final java.util.WeakHashMap<View, RenderNode> mUstNode = new java.util.WeakHashMap<>();
    private final java.util.Set<View> mKirli =
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    private final android.graphics.RectF mKirpF = new android.graphics.RectF();
    private final Matrix mAtaM = new Matrix();

    /**
     * Should [v] leave itself out of this draw? True for a top-level glass part of a live stage while the content
     * is being recorded — it is drawn later, in the glass layer. Glass parts call this first thing in draw().
     */
    public static boolean atla(View v, Canvas c) {
        // in the glass layer only the item being drawn draws (a lifted group's glass comes after the group)
        if (sAktif != null && sCizilen == v) return false;
        if (c == null || !c.isHardwareAccelerated() || !ParcaCam.uygulamaCami(v)) return false;
        for (ViewParent p = v.getParent(); p != null; p = p.getParent()) {
            if (p instanceof ParcaCamSahnesi) return ((ParcaCamSahnesi) p).canli();
            // inside another glass part: drawn as part of it
            if (p instanceof CamliParca && p instanceof View && ParcaCam.uygulamaCami((View) p)) return false;
        }
        return false;
    }

    /** Re-records [v] and everything under it (a part became glass or stopped being glass). */
    static void agaciYenile(View v) {
        v.invalidate();
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) agaciYenile(g.getChildAt(i));
        }
    }

    /**
     * Marks [v] as drawn ABOVE the glass parts before it (e.g. a layer of icons and labels over a dock): it leaves
     * the content pass too and is drawn in the glass layer in its place in the drawing order, so the glass under
     * it is not drawn over it, and the glass does not see it (Apple's dock bends the wallpaper, not its icons).
     * The view calls {@link #atlaUst} first thing in its draw().
     */
    public static void ustKatman(View v) {
        sUstler.add(v);
        v.invalidate();
    }

    /** For a view marked with {@link #ustKatman}: leave this draw out (true while the content is recorded). */
    public static boolean atlaUst(View v, Canvas c) {
        if (sAktif != null && sCizilen == v) return false;
        if (c == null || !c.isHardwareAccelerated() || !sUstler.contains(v)) return false;
        for (ViewParent p = v.getParent(); p != null; p = p.getParent()) {
            if (p instanceof ParcaCamSahnesi) return ((ParcaCamSahnesi) p).canli();
        }
        return false;
    }

    /** [v]'s coordinates → this stage's, through every transform and scroll on the way (into [out]). */
    boolean matris(View v, Matrix out) {
        out.reset();
        View x = v;
        while (x != this) {
            Matrix m = x.getMatrix();
            if (!m.isIdentity()) out.postConcat(m);
            out.postTranslate(x.getLeft(), x.getTop());
            ViewParent p = x.getParent();
            if (!(p instanceof View)) return false;
            View pv = (View) p;
            out.postTranslate(-pv.getScrollX(), -pv.getScrollY());
            x = pv;
        }
        return true;
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void dispatchDraw(Canvas canvas) {
        if (!canvas.isHardwareAccelerated() || !canli() || getWidth() <= 0 || getHeight() <= 0) {
            super.dispatchDraw(canvas);
            return;
        }
        int w = getWidth();
        int h = getHeight();
        // 0. what goes into the glass layer, in drawing order: top-level glass parts, lifted layers, and every
        //    direct child drawn after a glass part (a dimming scrim, a sheet, a cover: they must stay above it)
        mCamlar.clear();
        mGruplar.clear();
        boolean camGoruldu = false;
        for (int i = 0; i < getChildCount(); i++) {
            View c = getChildAt(i);
            if (c.getVisibility() != VISIBLE) continue;
            int once = mCamlar.size();
            boolean tekCam = (c instanceof CamliParca && ParcaCam.uygulamaCami(c)) || sUstler.contains(c);
            if (camGoruldu && !tekCam) {
                mCamlar.add(c);
                mGruplar.add(c);
                if (c instanceof ViewGroup) topla((ViewGroup) c);
            } else if (tekCam) {
                mCamlar.add(c);
            } else if (c instanceof ViewGroup) {
                topla((ViewGroup) c);
            }
            if (mCamlar.size() > once) camGoruldu = true;
        }
        mCamVar = !mCamlar.isEmpty();
        // 1. the content, glass parts and the lifted children left out
        mIcerik.setPosition(0, 0, w, h);
        RecordingCanvas rc = mIcerik.beginRecording();
        try {
            super.dispatchDraw(rc);
        } finally {
            mIcerik.endRecording();
        }
        // 2. what the glass sees
        mKaynak.setPosition(0, 0, w, h);
        RecordingCanvas kc = mKaynak.beginRecording();
        try {
            if (mZeminRengi != null) kc.drawColor(mZeminRengi);
            arkaCiz(kc, w, h);
            kc.drawRenderNode(mIcerik);
        } finally {
            mKaynak.endRecording();
        }
        canvas.drawRenderNode(mIcerik);
        // 3. the glass layer
        if (mCamlar.isEmpty()) return;
        sAktif = this;
        mGuncelKaynak = mKaynak;
        int sira = 0;
        try {
            for (View v : mCamlar) {
                if (sUstler.contains(v) || mGruplar.contains(v)) sira = ustCiz(canvas, v, sira, w, h);
                else katmanCiz(canvas, v);
            }
        } finally {
            sAktif = null;
            mGuncelKaynak = null;
        }
    }

    @Override
    protected boolean drawChild(Canvas canvas, View child, long drawingTime) {
        // a lifted direct child is drawn in the glass layer, above the glass before it
        if (sAktif == null && canvas.isHardwareAccelerated() && mGruplar.contains(child)) return false;
        return super.drawChild(canvas, child, drawingTime);
    }

    /** The wallpaper behind the window, placed as the system places it (covering the display). */
    private void arkaCiz(Canvas c, int w, int h) {
        if (mArka == null || !mArka.hazir()) return;
        Bitmap b = mArka.keskin();
        if (b == null || b.isRecycled()) return;
        getLocationOnScreen(mKonum);
        int ew = getResources().getDisplayMetrics().widthPixels;
        int eh = getResources().getDisplayMetrics().heightPixels;
        View kok = mArka.kok();
        float ox = -mKonum[0];
        float oy = -mKonum[1];
        if (kok != null && kok.isAttachedToWindow()) {
            int[] k = new int[2];
            kok.getLocationOnScreen(k);
            ew = kok.getWidth();
            eh = kok.getHeight();
            ox = k[0] - mKonum[0];
            oy = k[1] - mKonum[1];
        }
        float s = Math.max(ew / (float) b.getWidth(), eh / (float) b.getHeight());
        c.save();
        c.translate(ox - (b.getWidth() * s - ew) / 2f, oy - (b.getHeight() * s - eh) / 2f);
        c.scale(s, s);
        c.drawBitmap(b, 0, 0, mBoya);
        c.restore();
    }

    /** Top-level glass parts under [g], in drawing order (a glass part's own children are drawn with it). */
    private void topla(ViewGroup g) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View c = g.getChildAt(i);
            if (c.getVisibility() != VISIBLE) continue;
            if ((c instanceof CamliParca && ParcaCam.uygulamaCami(c)) || sUstler.contains(c)) {
                mCamlar.add(c);
            } else if (c instanceof ViewGroup && !(c instanceof ParcaCamSahnesi)) {
                topla((ViewGroup) c);
            }
        }
    }

    /**
     * Where [v] is drawn: its matrix into this stage (mM), the clip of the containers it sits in (mKirpF, stage
     * coordinates) and its alpha with its ancestors'. False when nothing of it shows.
     */
    private float yerHesapla(View v) {
        if (v.getWidth() <= 0 || v.getHeight() <= 0) return 0f;
        // visible up to this stage (View.isShown also needs a window, which an offscreen drawing has not)
        for (View x = v; x != null && x != this; x = x.getParent() instanceof View ? (View) x.getParent() : null) {
            if (x.getVisibility() != VISIBLE) return 0f;
        }
        if (!matris(v, mM)) return 0f;
        // the clip of every container that clips its children (a scroll view's viewport, a card...)
        mKirpF.set(0, 0, getWidth(), getHeight());
        for (ViewParent p = v.getParent(); p instanceof View && p != this; p = p.getParent()) {
            View a = (View) p;
            if (a instanceof ViewGroup && !((ViewGroup) a).getClipChildren()) continue;
            if (!matris(a, mAtaM)) break;
            android.graphics.RectF ar = new android.graphics.RectF(0, 0, a.getWidth(), a.getHeight());
            mAtaM.mapRect(ar);
            if (!mKirpF.intersect(ar)) return 0f;
        }
        float alfa = 1f;
        for (View x = v; x != null && x != this; x = x.getParent() instanceof View ? (View) x.getParent() : null) {
            alfa *= x.getAlpha() * x.getTransitionAlpha();
        }
        return alfa <= 0.002f ? 0f : alfa;
    }

    private void katmanCiz(Canvas canvas, View v) {
        float alfa = yerHesapla(v);
        if (alfa <= 0f) return;
        int kayit = canvas.save();
        canvas.clipRect(mKirpF);
        canvas.concat(mM);
        if (alfa < 0.998f) canvas.saveLayerAlpha(null, Math.round(255 * alfa));
        // View.draw expects its own scroll applied by the caller (as ViewGroup.drawChild does)
        canvas.translate(-v.getScrollX(), -v.getScrollY());
        sCizilen = v;
        try {
            v.draw(canvas);
        } finally {
            sCizilen = null;
        }
        canvas.restoreToCount(kayit);
    }

    /**
     * A lifted layer ({@link #ustKatman}): drawn here, over the glass before it, and added to what the glass after
     * it sees. Its own recording is kept until it changes. Returns the next source index.
     */
    private int ustCiz(Canvas canvas, View v, int sira, int w, int h) {
        float alfa = yerHesapla(v);
        if (alfa <= 0f) return sira;
        RenderNode kn = mUstNode.get(v);
        if (kn == null) {
            kn = new RenderNode("LoxyCamUst");
            mUstNode.put(v, kn);
        }
        if (mKirli.remove(v) || !kn.hasDisplayList() || kn.getWidth() != v.getWidth()
                || kn.getHeight() != v.getHeight()) {
            kn.setPosition(0, 0, v.getWidth(), v.getHeight());
            RecordingCanvas rc = kn.beginRecording();
            rc.translate(-v.getScrollX(), -v.getScrollY());
            sCizilen = v;
            try {
                v.draw(rc);
            } finally {
                sCizilen = null;
                kn.endRecording();
            }
        }
        // on screen
        int kayit = canvas.save();
        canvas.clipRect(mKirpF);
        canvas.concat(mM);
        if (alfa < 0.998f) canvas.saveLayerAlpha(null, Math.round(255 * alfa));
        canvas.drawRenderNode(kn);
        canvas.restoreToCount(kayit);
        // what the glass after it sees: the source so far with this layer on it
        while (mKaynakHavuzu.size() <= sira) mKaynakHavuzu.add(new RenderNode("LoxyCamKaynak" + mKaynakHavuzu.size()));
        RenderNode yeni = mKaynakHavuzu.get(sira);
        yeni.setPosition(0, 0, w, h);
        RecordingCanvas kc = yeni.beginRecording();
        try {
            kc.drawRenderNode(mGuncelKaynak);
            int k2 = kc.save();
            kc.clipRect(mKirpF);
            kc.concat(mM);
            if (alfa < 0.998f) kc.saveLayerAlpha(null, Math.round(255 * alfa));
            kc.drawRenderNode(kn);
            kc.restoreToCount(k2);
        } finally {
            yeni.endRecording();
        }
        mGuncelKaynak = yeni;
        return sira + 1;
    }

    // ------------------------------------------------------------------ keeping the glass layer current

    /**
     * Anything changing inside the stage (a part animating, a list scrolling, a glass part moving) re-records the
     * stage: the content is re-referenced (cheap) and the glass layer redrawn at the parts' new places.
     */
    @Override
    public void onDescendantInvalidated(View child, View target) {
        super.onDescendantInvalidated(child, target);
        if (target != null && sUstler.contains(target)) mKirli.add(target);
        if (child != null && mGruplar.contains(child)) mKirli.add(child);
        if (canli() && mCamVar) invalidate();
    }

    /** Whether the last frame had glass (else a change inside needs no re-recording of the stage). */
    private boolean mCamVar = true;

    /** Redraws every stage and its glass (a glass setting changed in Loxy UI). */
    public static void hepsiniYenile() {
        Runnable r = () -> {
            for (ParcaCamSahnesi s : new ArrayList<>(sSahneler)) agaciYenile(s);
        };
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) r.run();
        else new android.os.Handler(android.os.Looper.getMainLooper()).post(r);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        sSahneler.add(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        sSahneler.remove(this);
        for (RenderNode n : mKaynakHavuzu) n.discardDisplayList();
        for (RenderNode n : mUstNode.values()) n.discardDisplayList();
        mIcerik.discardDisplayList();
        mKaynak.discardDisplayList();
        super.onDetachedFromWindow();
    }
}
