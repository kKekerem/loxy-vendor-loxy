/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityEvent;
import android.widget.FrameLayout;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

/**
 * A popover (item 161.12): a floating card that grows out of the control that opened it and goes back into it,
 * holding any content (a calendar, a colour choice, a short form, an action sheet).
 *
 * <p>From the reference: the card floats free of its source (no arrow), on glass, its corner large; the screen
 * behind is not dimmed; a tap anywhere outside closes it, so does back. The motion is one spring
 * ({@link ParcaYay#MENU}): the source's own capsule stretches into the card, the content fades and grows in after
 * the first half, and the same spring takes it back into the source on close.
 *
 * <p>Placement: under the source when it fits, else above; aligned to the source's nearer edge, kept 16 dp inside
 * the screen. The content is measured at most the screen's width less the margins; it may be any view.
 *
 * <p>With {@link #setLiquidGlass} (on by default from {@link #goster}) THE glass is the card: the overlay's outline
 * is the card as it is at each frame. Without glass the card is the raised system surface with a soft shadow.
 */
public class ParcaPopover extends FrameLayout implements CamliParca {

    private static final float KOSE_DP = 30f;
    private static final float KENAR_DP = 16f;
    private static final float ARA_DP = 8f;

    private final float d;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mYol = new Path();
    private final RectF mKaynak = new RectF();
    private final RectF mKart = new RectF();
    private final RectF mSimdi = new RectF();
    private final LoxySpringValue mAcilma;
    private final FrameLayout mIcerikKutusu;
    private View mKaynakView;
    private float mKaynakYaricap;
    private boolean mKapaniyor;
    private boolean mOnizleme;
    private Boolean mKoyuZorla;
    private Runnable mKapaninca;
    private float mDolgu;
    private boolean mOklu;
    private final Path mOk = new Path();

    public ParcaPopover(Context c) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        mDolgu = 12 * d;
        setWillNotDraw(false);
        setClipChildren(false);
        mIcerikKutusu = new FrameLayout(c);
        addView(mIcerikKutusu, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        mAcilma = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.MENU), (v, h, s) -> {
            invalidate();
            invalidateOutline();
            icerigiGuncelle();
            if (s && mKapaniyor) kaldir();
        });
        setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                float k = simdikiKart(mSimdi);
                if (mSimdi.width() < 1f || mSimdi.height() < 1f) {
                    o.setEmpty();
                    return;
                }
                o.setRoundRect(Math.round(mSimdi.left), Math.round(mSimdi.top), Math.round(mSimdi.right),
                        Math.round(mSimdi.bottom), k);
            }
        });
        setFocusableInTouchMode(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        // Apple's functional layer is glass by default (Anayasa Madde 71, LOXY_SIVI_CAM_YERLERI D1)
        ParcaCam.varsayilan(this, () -> true);
    }

    // ------------------------------------------------------------------ API

    /**
     * Shows [icerik] in a popover growing out of [kaynak], inside [kok] (a full-screen container: the activity's
     * content frame, or a system window's overlay). It removes itself when closed.
     */
    public static ParcaPopover goster(View kaynak, ViewGroup kok, View icerik, boolean cam) {
        ParcaPopover p = new ParcaPopover(kok.getContext());
        ViewGroup.LayoutParams ilp = icerik.getLayoutParams();
        p.mIcerikKutusu.addView(icerik, ilp != null ? new LayoutParams(ilp)
                : new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        p.setLiquidGlass(cam);
        p.mKaynakView = kaynak;
        kok.addView(p, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        p.post(p::ac);
        return p;
    }

    /** The full-screen container a view can host a popover in (its window's content frame). */
    public static ViewGroup kokBul(View v) {
        // a glass stage holding the content is the container: what opens there is drawn as real glass
        ParcaCamSahnesi sahne = ParcaCamSahnesi.bul(v);
        if (sahne != null) return sahne;
        View k = v.getRootView().findViewById(android.R.id.content);
        if (k instanceof ViewGroup && ((ViewGroup) k).getChildCount() == 1
                && ((ViewGroup) k).getChildAt(0) instanceof ParcaCamSahnesi) {
            return (ViewGroup) ((ViewGroup) k).getChildAt(0);
        }
        if (k instanceof ViewGroup) return (ViewGroup) k;
        return v.getRootView() instanceof ViewGroup ? (ViewGroup) v.getRootView() : null;
    }

    /** Closes the popover that contains [icindeki] (a button inside it, say); false = it is not in one. */
    public static boolean kapat(View icindeki) {
        for (android.view.ViewParent p = icindeki.getParent(); p != null; p = p.getParent()) {
            if (p instanceof ParcaPopover) {
                ((ParcaPopover) p).kapat();
                return true;
            }
        }
        return false;
    }

    public ParcaPopover kapaninca(Runnable r) {
        mKapaninca = r;
        return this;
    }

    /** What runs when it has closed (so a caller can chain its own after it). */
    public Runnable kapanincaYedek() {
        return mKapaninca;
    }

    public ParcaPopover koyu(Boolean k) {
        mKoyuZorla = k;
        invalidate();
        return this;
    }

    /** The space between the card's edge and its content (12 dp by default; 0 for content with its own). */
    /**
     * An arrow from the card to its source (the attached popover of iPadOS and macOS). Only without glass: the
     * glass popover of the reference floats free with no arrow, and an arrow outside the glass would not be glass.
     */
    public ParcaPopover oklu(boolean o) {
        mOklu = o;
        invalidate();
        return this;
    }

    /** Adds the arrow to [p] (the card's path) on the side facing the source, grown in with the card. */
    private void okEkle(Path p, RectF kart, float a) {
        if (!mOklu || a < 0.6f || mKaynak.isEmpty()) return;
        float g = 10 * d;
        float y = 8 * d * Math.min(1f, (a - 0.6f) / 0.4f);
        float pay = KOSE_DP * d * 0.75f + g;
        float x = Math.max(kart.left + pay, Math.min(kart.right - pay, mKaynak.centerX()));
        boolean ustte = mKaynak.centerY() < kart.centerY();
        float kenar = ustte ? kart.top : kart.bottom;
        float yon = ustte ? -1f : 1f;
        mOk.rewind();
        mOk.moveTo(x - g, kenar - yon * 1f);
        mOk.quadTo(x - g * 0.38f, kenar, x - 1.6f * d, kenar + yon * (y - 1.3f * d));
        mOk.quadTo(x, kenar + yon * y, x + 1.6f * d, kenar + yon * (y - 1.3f * d));
        mOk.quadTo(x + g * 0.38f, kenar, x + g, kenar - yon * 1f);
        mOk.close();
        p.op(mOk, Path.Op.UNION);
    }

    public ParcaPopover dolgu(float dp) {
        mDolgu = dp * d;
        requestLayout();
        return this;
    }

    /** For previews: the card laid out at [kaynak] (this view's coordinates), fully open; closing reopens it. */
    public void onizleme(RectF kaynak, View icerik) {
        mIcerikKutusu.removeAllViews();
        mIcerikKutusu.addView(icerik, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        mKaynak.set(kaynak);
        mKaynakYaricap = Math.min(kaynak.width(), kaynak.height()) / 2f;
        mOnizleme = true;
        requestLayout();
        post(() -> {
            yerlestir();
            requestLayout();
            if (!mKapaniyor) mAcilma.snapTo(1f);
        });
    }

    public void kapat() {
        if (mKapaniyor) return;
        mKapaniyor = true;
        mAcilma.animateTo(0f);
    }

    public boolean acik() {
        return !mKapaniyor && mAcilma.value() > 0.5f;
    }

    // ------------------------------------------------------------------ layout

    private boolean koyu() {
        if (mKoyuZorla != null) return mKoyuZorla;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    private void ac() {
        if (mKaynakView != null) {
            int[] a = new int[2];
            int[] b = new int[2];
            mKaynakView.getLocationOnScreen(a);
            getLocationOnScreen(b);
            float l = a[0] - b[0];
            float t = a[1] - b[1];
            mKaynak.set(l, t, l + mKaynakView.getWidth(), t + mKaynakView.getHeight());
            mKaynakYaricap = Math.min(mKaynak.width(), mKaynak.height()) / 2f;
        }
        yerlestir();
        requestLayout();
        mAcilma.snapTo(0f);
        mAcilma.animateTo(1f);
        requestFocus();
        performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
        sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        int h = MeasureSpec.getSize(hSpec);
        setMeasuredDimension(w, h);
        int enFazlaW = Math.max(0, Math.round(w - 2 * KENAR_DP * d - 2 * mDolgu));
        int enFazlaH = Math.max(0, Math.round(h - 2 * KENAR_DP * d - 2 * mDolgu));
        mIcerikKutusu.measure(MeasureSpec.makeMeasureSpec(enFazlaW, MeasureSpec.AT_MOST),
                MeasureSpec.makeMeasureSpec(enFazlaH, MeasureSpec.AT_MOST));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        yerlestir();
        mIcerikKutusu.layout(Math.round(mKart.left + mDolgu), Math.round(mKart.top + mDolgu),
                Math.round(mKart.left + mDolgu) + mIcerikKutusu.getMeasuredWidth(),
                Math.round(mKart.top + mDolgu) + mIcerikKutusu.getMeasuredHeight());
        icerigiGuncelle();
    }

    /** The card next to its source: below if it fits, else above; aligned to the source's nearer edge. */
    private void yerlestir() {
        float W = getWidth() > 0 ? getWidth() : getResources().getDisplayMetrics().widthPixels;
        float H = getHeight() > 0 ? getHeight() : getResources().getDisplayMetrics().heightPixels;
        float w = mIcerikKutusu.getMeasuredWidth() + 2 * mDolgu;
        float h = mIcerikKutusu.getMeasuredHeight() + 2 * mDolgu;
        float kenar = KENAR_DP * d;
        boolean sagda = mKaynak.centerX() > W / 2f;
        float left = sagda ? mKaynak.right - w : mKaynak.left;
        left = Math.max(kenar, Math.min(W - kenar - w, left));
        float top = mKaynak.bottom + ARA_DP * d;
        if (top + h > H - kenar) top = mKaynak.top - ARA_DP * d - h;
        top = Math.max(kenar, Math.min(H - kenar - h, top));
        mKart.set(left, top, left + w, top + h);
    }

    private static float ara(float a, float b, float t) {
        return a + (b - a) * t;
    }

    /** The card where the spring has it now (the source's capsule stretching into it); returns its corner. */
    private float simdikiKart(RectF out) {
        float a = Math.max(0f, mAcilma.value());
        float t = Math.min(1.04f, a);
        out.set(ara(mKaynak.left, mKart.left, t), ara(mKaynak.top, mKart.top, t), ara(mKaynak.right, mKart.right, t),
                ara(mKaynak.bottom, mKart.bottom, t));
        float r = ara(mKaynakYaricap, KOSE_DP * d, Math.min(1f, t));
        return Math.max(0f, Math.min(r, Math.min(out.width(), out.height()) / 2f));
    }

    /** The content arrives after the card's first half: it fades in and grows from 92 % about the card's centre. */
    private void icerigiGuncelle() {
        float a = Math.max(0f, mAcilma.value());
        float g = Math.max(0f, Math.min(1f, (a - 0.42f) / 0.48f));
        mIcerikKutusu.setAlpha(g);
        float s = 0.92f + 0.08f * Math.min(1.02f, a);
        mIcerikKutusu.setPivotX(mKart.centerX() - mIcerikKutusu.getLeft());
        mIcerikKutusu.setPivotY(mKart.centerY() - mIcerikKutusu.getTop());
        mIcerikKutusu.setScaleX(s);
        mIcerikKutusu.setScaleY(s);
        mIcerikKutusu.setVisibility(g > 0.001f ? VISIBLE : INVISIBLE);
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void dispatchDraw(Canvas c) {
        if (mKart.isEmpty()) return;
        float r = simdikiKart(mSimdi);
        if (mSimdi.width() < 1f || mSimdi.height() < 1f) return;
        if (!ParcaCam.camli(this)) {
            boolean koyu = koyu();
            mBoya.setColor(koyu ? 0xFF2C2C2E : 0xFFFFFFFF);
            mBoya.setShadowLayer(26 * d, 0, 10 * d, koyu ? 0x66000000 : 0x2E000000);
            mYol.rewind();
            LoxySquircle.addRect(mYol, mSimdi, r, LoxySquircle.N_CARD);
            okEkle(mYol, mSimdi, Math.max(0f, mAcilma.value()));
            c.drawPath(mYol, mBoya);
            mBoya.clearShadowLayer();
        } else {
            invalidateOutline();
        }
        // the content never spills out of the card while it grows
        c.save();
        mYol.rewind();
        LoxySquircle.addClipRect(mYol, mSimdi, r, LoxySquircle.CORNER_ALL);
        c.clipPath(mYol);
        super.dispatchDraw(c);
        c.restore();
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (mKapaniyor) return true;
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN && !mKart.contains(e.getX(), e.getY())) {
            // a tap outside: close (the touch does not reach what is behind, as on the reference)
            kapat();
            return true;
        }
        return super.dispatchTouchEvent(e);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        // inside the card but not on its content: keep it
        return true;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK || e.getKeyCode() == KeyEvent.KEYCODE_ESCAPE) {
            if (e.getAction() == KeyEvent.ACTION_UP) kapat();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    private void kaldir() {
        if (mOnizleme) {
            mKapaniyor = false;
            postDelayed(() -> {
                if (!mKapaniyor) mAcilma.animateTo(1f);
            }, 450);
            return;
        }
        if (mKapaninca != null) mKapaninca.run();
        if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
        if (mKaynakView != null) mKaynakView.requestFocus();
    }

    @Override
    public CharSequence getAccessibilityClassName() {
        return android.app.Dialog.class.getName();
    }

    @Override
    protected void onDetachedFromWindow() {
        mAcilma.stop();
        super.onDetachedFromWindow();
    }

    /** The real glass: a glass part is drawn in its stage's glass layer, not with the content. */
    @Override
    public void draw(android.graphics.Canvas c) {
        if (ParcaCamSahnesi.atla(this, c)) return;
        super.draw(c);
    }
}
