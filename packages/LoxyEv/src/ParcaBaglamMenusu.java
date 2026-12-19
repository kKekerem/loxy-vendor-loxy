/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;

import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

import java.util.List;
import java.util.function.Supplier;

/**
 * Context menu (item 159.3, "Bağlam menüsü: uzun bas → önizleme kalkar, menü altında"): press and hold an item and
 * it gives a little under the finger, then lifts out of the page — a touch larger, a soft shadow under it — while
 * the rest of the screen dims, and the menu unfurls from its edge.
 *
 * <ul>
 *   <li>The press: the item sinks to 96 % on the press spring as soon as the finger is down; letting go early springs
 *       it back and the tap goes on as a normal tap.</li>
 *   <li>The lift: a picture of the item (taken at that moment, so the item itself is untouched) rises to 103 % on
 *       the bouncy spring; if the menu would not fit under it, the picture slides up to make room. No blur: the
 *       page behind is only dimmed.</li>
 *   <li>The menu is {@link ParcaMenu}, growing out of a line under the lifted item; when it closes the picture sinks
 *       back into place on the same springs and the item is shown again.</li>
 *   <li>Accessibility: it is the item's long-click action, so screen readers offer it as such.</li>
 * </ul>
 */
public final class ParcaBaglamMenusu extends ViewGroup {

    private final float d;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mGolge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mKaynak = new RectF();
    private final RectF mR = new RectF();
    private final Path mKes = new Path();
    private final Matrix mM = new Matrix();
    private final View mCapa;
    private final LoxySpringValue mKalk;
    private final LoxySpringValue mKarar;
    private final LoxySpringValue mKay;
    private View mHedef;
    private Bitmap mResim;
    private float mKose;
    private float mKayHedef;
    private boolean mInis;
    private boolean mMenuGitti;
    private boolean mKalktiMi;

    private ParcaBaglamMenusu(Context c) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        mGolge.setColor(0x00000000);
        mKalk = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_BOUNCY), (v, h, s) -> {
            invalidate();
            bitirmeyiDene(s);
        });
        mKarar = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SMOOTH), (v, h, s) -> invalidate());
        mKay = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SNAPPY), (v, h, s) -> {
            invalidate();
            capaYerlestir();
        });
        mCapa = new View(c);
        mCapa.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(mCapa);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    // ------------------------------------------------------------------ API

    /**
     * Gives [hedef] a context menu: the press sinks it, the long press lifts it and opens the rows [ogeler] gives
     * (asked each time, so they can reflect the item's state). [kok] is the full-screen container (the activity's
     * content frame); [kose] the item's corner radius in px.
     */
    public static void bagla(View hedef, ViewGroup kok, float kose, Supplier<List<ParcaMenu.Oge>> ogeler,
            Supplier<List<ParcaMenu.UstEylem>> ust, boolean cam) {
        LoxySpringValue bas = new LoxySpringValue(1f, ParcaYay.uygun(hedef.getContext(), ParcaYay.BASMA),
                (v, h, s) -> {
                    hedef.setScaleX(v);
                    hedef.setScaleY(v);
                });
        hedef.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    bas.animateTo(0.96f);
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    bas.animateTo(1f);
                    break;
                default:
                    break;
            }
            // the item keeps its own tap and long-press detection
            return false;
        });
        hedef.setLongClickable(true);
        hedef.setOnLongClickListener(v -> {
            bas.snapTo(1f);
            goster(hedef, kok, kose, ogeler.get(), ust == null ? null : ust.get(), cam);
            return true;
        });
    }

    /** Lifts [hedef] now and opens its menu. */
    public static ParcaBaglamMenusu goster(View hedef, ViewGroup kok, float kose, List<ParcaMenu.Oge> ogeler,
            List<ParcaMenu.UstEylem> ust, boolean cam) {
        ParcaBaglamMenusu b = new ParcaBaglamMenusu(kok.getContext());
        b.mHedef = hedef;
        b.mKose = kose;
        b.mResim = resim(hedef);
        int[] a = new int[2];
        int[] k = new int[2];
        hedef.getLocationOnScreen(a);
        kok.getLocationOnScreen(k);
        b.mKaynak.set(a[0] - k[0], a[1] - k[1], a[0] - k[0] + hedef.getWidth(), a[1] - k[1] + hedef.getHeight());
        kok.addView(b, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        b.post(() -> b.kalk(kok, ogeler, ust, cam));
        return b;
    }

    private static Bitmap resim(View v) {
        int w = Math.max(1, v.getWidth());
        int h = Math.max(1, v.getHeight());
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        float sx = v.getScaleX();
        float sy = v.getScaleY();
        v.setScaleX(1f);
        v.setScaleY(1f);
        v.draw(c);
        v.setScaleX(sx);
        v.setScaleY(sy);
        return b;
    }

    // ------------------------------------------------------------------ the lift

    private void kalk(ViewGroup kok, List<ParcaMenu.Oge> ogeler, List<ParcaMenu.UstEylem> ust, boolean cam) {
        mKalktiMi = true;
        mHedef.setAlpha(0f);
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        // room for the menu: its rows at their usual heights, plus the gap
        float menu = 12 * d;
        for (ParcaMenu.Oge o : ogeler) menu += (o.alt != null ? 58 : 44) * d + (o.grupBasi ? 8 * d : 0);
        if (ust != null && !ust.isEmpty()) menu += 66 * d;
        float alt = getHeight() - 16 * d - altBosluk();
        float ust2 = 16 * d + ustBosluk();
        float onizlemeAlt = mKaynak.bottom + mKaynak.height() * 0.015f;
        float ihtiyac = onizlemeAlt + 8 * d + menu - alt;
        mKayHedef = 0f;
        if (ihtiyac > 0) {
            // slide up, but not past the top; if even that is not enough the menu opens above
            mKayHedef = -Math.min(ihtiyac, Math.max(0f, mKaynak.top - ust2));
        }
        mKalk.snapTo(0f);
        mKalk.animateTo(1f);
        mKarar.animateTo(1f);
        mKay.animateTo(mKayHedef);
        capaYerlestir();
        ParcaMenu m = ParcaMenu.goster(mCapa, kok, ogeler, ust, cam);
        m.kapanis(this::in, () -> {
            mMenuGitti = true;
            bitirmeyiDene(true);
        });
    }

    private float ustBosluk() {
        WindowInsets i = getRootWindowInsets();
        return i == null ? 0f : i.getSystemWindowInsetTop();
    }

    private float altBosluk() {
        WindowInsets i = getRootWindowInsets();
        return i == null ? 0f : i.getSystemWindowInsetBottom();
    }

    /** The line the menu grows from: under the lifted picture, where it will settle. */
    private void capaYerlestir() {
        float s = 1.03f;
        float w = mKaynak.width() * s;
        float h = mKaynak.height() * s;
        float cx = mKaynak.centerX();
        float cy = mKaynak.centerY() + mKayHedef;
        int l = Math.round(cx - w / 2f);
        int t = Math.round(cy - h / 2f);
        mCapa.layout(l, t, l + Math.round(w), t + Math.round(h));
    }

    /** The menu started closing: the picture sinks back to its place. */
    private void in() {
        mInis = true;
        mKalk.animateTo(0f);
        mKarar.animateTo(0f);
        mKay.animateTo(0f);
    }

    private void bitirmeyiDene(boolean settled) {
        if (!mInis || !mMenuGitti) return;
        if (mKalk.value() > 0.02f || Math.abs(mKay.value()) > 0.5f) return;
        if (mHedef != null) mHedef.setAlpha(1f);
        if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
        if (mResim != null) {
            mResim.recycle();
            mResim = null;
        }
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        if (mKalktiMi) capaYerlestir();
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void onDraw(Canvas c) {
        float k = Math.max(0f, Math.min(1f, mKarar.value()));
        if (k > 0.001f) {
            mBoya.setShader(null);
            mBoya.setColor(0xFF000000);
            mBoya.setAlpha(Math.round(255 * 0.34f * k));
            c.drawRect(0, 0, getWidth(), getHeight(), mBoya);
        }
        if (mResim == null || mResim.isRecycled()) return;
        float kalk = mKalk.value();
        float s = 1f + 0.03f * kalk;
        float w = mKaynak.width() * s;
        float h = mKaynak.height() * s;
        float cx = mKaynak.centerX();
        float cy = mKaynak.centerY() + mKay.value();
        mR.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
        // the shadow grows with the lift
        float g = Math.max(0f, Math.min(1f, kalk));
        if (g > 0.01f) {
            mGolge.setColor(0xFF000000);
            mGolge.setAlpha(Math.round(70 * g));
            mGolge.setShadowLayer(22 * d * g, 0, 10 * d * g, Math.round(90 * g) << 24);
            LoxySquircle.draw(c, mR, mKose * s, mGolge);
            mGolge.clearShadowLayer();
        }
        mKes.rewind();
        LoxySquircle.addRect(mKes, mR, mKose * s, LoxySquircle.N_CARD);
        BitmapShader sh = new BitmapShader(mResim, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        mM.setScale(s, s);
        mM.postTranslate(mR.left, mR.top);
        sh.setLocalMatrix(mM);
        mBoya.setShader(sh);
        mBoya.setAlpha(255);
        c.drawPath(mKes, mBoya);
        mBoya.setShader(null);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        // the menu above takes the touches; this only keeps them from the page while it is up
        return true;
    }
}
