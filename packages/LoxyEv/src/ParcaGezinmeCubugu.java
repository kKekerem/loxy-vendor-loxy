/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.accessibility.AccessibilityEvent;
import android.widget.ScrollView;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;

/**
 * The navigation bar (item 161.14), Loxy's own: what sits over the top of a scrolling page.
 *
 * <p>From the reference: a back circle at the start (glass), a glass capsule group of symbols at the end (share,
 * more…), the large title (34 sp bold) and an optional line under it ("Az önce güncellendi"). As the page scrolls
 * the large title goes up with it and, as it passes under the buttons, the small centred title (17 sp semibold)
 * fades in; pulling the page down past its top grows the large title a little. When content is under the bar, a
 * soft fade from the page's own colour keeps the buttons and titles readable (the reference's scroll edge effect —
 * Loxy uses no blur at all, so it is a gradient of the background, nothing else).
 *
 * <p>The bar lays itself over the page: put both in a FrameLayout, give the page's content {@link #ustBosluk} of
 * top padding, and {@link #bagla} the scrolling view. It follows the scroll exactly (no spring on the scroll — the
 * page is under the finger); the small title's fade and the edge effect come on springs.
 */
public class ParcaGezinmeCubugu extends ViewGroup {

    private final float d;
    private final TextPaint mBuyuk;
    private final TextPaint mKucuk;
    private final TextPaint mAlt;
    private final Paint mKenar = new Paint();
    private final LoxySpringValue mKucukGor;
    private final LoxySpringValue mKenarGor;
    private ParcaDugme mGeri;
    private ParcaDugmeGrubu mSag;
    private String mBaslik = "";
    private String mAltBaslik;
    private Boolean mKoyuZorla;
    private int mUstInset;
    private boolean mSabit;
    private float mKaydirma;
    private int mSonKenarRengi;

    public ParcaGezinmeCubugu(Context c) {
        this(c, null);
    }

    public ParcaGezinmeCubugu(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        setClipChildren(false);
        mBuyuk = ParcaYazi.boya(ParcaYazi.Stil.BUYUK_BASLIK, d);
        mKucuk = ParcaYazi.boya(ParcaYazi.Stil.GOVDE_KALIN, d);
        mKucuk.setTextAlign(Paint.Align.CENTER);
        mAlt = ParcaYazi.boya(ParcaYazi.Stil.ALT_BASLIK, d);
        mKucukGor = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SNAPPY), (v, h, s) -> invalidate());
        mKenarGor = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SMOOTH), (v, h, s) -> invalidate());
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    // ------------------------------------------------------------------ API (chainable)

    public ParcaGezinmeCubugu baslik(String b) {
        mBaslik = b == null ? "" : b;
        setContentDescription(mBaslik);
        invalidate();
        return this;
    }

    public ParcaGezinmeCubugu altBaslik(String a) {
        mAltBaslik = a;
        requestLayout();
        invalidate();
        return this;
    }

    /** The back circle at the start; null takes it away. */
    public ParcaGezinmeCubugu geri(Runnable r) {
        if (mGeri != null) removeView(mGeri);
        mGeri = null;
        if (r != null) {
            mGeri = new ParcaDugme(getContext()).tur(ParcaDugme.Tur.DAIRE).boy(ParcaDugme.Boy.ORTA)
                    .sembol(ParcaSembol.GERI).aciklama("Geri").koyu(mKoyuZorla);
            mGeri.setLiquidGlass(true);
            mGeri.setOnClickListener(v -> r.run());
            addView(mGeri);
        }
        return this;
    }

    /** The glass capsule group at the end (symbols with spoken names); null takes it away. */
    public ParcaGezinmeCubugu sagEylemler(int[] semboller, String[] adlar, ParcaDugmeGrubu.Dinleyici l) {
        if (mSag != null) removeView(mSag);
        mSag = null;
        if (semboller != null && semboller.length > 0) {
            mSag = new ParcaDugmeGrubu(getContext());
            mSag.setSemboller(semboller, adlar);
            mSag.setKoyu(mKoyuZorla);
            mSag.setDinleyici(l);
            mSag.setLiquidGlass(true);
            addView(mSag);
        }
        return this;
    }

    public ParcaGezinmeCubugu koyu(Boolean k) {
        mKoyuZorla = k;
        if (mGeri != null) mGeri.koyu(k);
        if (mSag != null) mSag.setKoyu(k);
        invalidate();
        return this;
    }

    /** Follows [s]'s scroll: titles move with it, the edge effect comes on when content is under the bar. */
    public ParcaGezinmeCubugu bagla(ScrollView s) {
        s.setOnScrollChangeListener((v, x, y, ox, oy) -> kaydirildi(y));
        kaydirildi(s.getScrollY());
        return this;
    }

    /** The scroll (pixels from the top; negative while pulled past it). */
    public void kaydirildi(float y) {
        mKaydirma = y;
        boolean kucuk = y > buyukBaslikAlti() - satirAlti() - 6 * d;
        if (kucuk != (mKucukGor.value() > 0.5f)) {
            if (kucuk) sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);
        }
        mKucukGor.animateTo(kucuk ? 1f : 0f);
        mKenarGor.animateTo(y > 2 * d ? 1f : 0f);
        invalidate();
    }

    /** A fixed top inset (a bar inside a framed preview, not at the top of a window): window insets are ignored. */
    public ParcaGezinmeCubugu sabitUst(int px) {
        mSabit = true;
        mUstInset = px;
        requestLayout();
        return this;
    }

    /** The top padding the page's content needs so it starts under the expanded bar. */
    public int ustBosluk() {
        return Math.round(buyukBaslikAlti() + 8 * d);
    }

    // ------------------------------------------------------------------ geometry

    private float satirAlti() {
        return mUstInset + 52 * d;
    }

    private float buyukBaslikAlti() {
        return satirAlti() + 48 * d + (mAltBaslik != null ? 22 * d : 0f);
    }

    @Override
    public WindowInsets onApplyWindowInsets(WindowInsets i) {
        int ust = i.getInsets(WindowInsets.Type.statusBars() | WindowInsets.Type.displayCutout()).top;
        if (!mSabit && ust != mUstInset) {
            mUstInset = ust;
            requestLayout();
        }
        return super.onApplyWindowInsets(i);
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        for (int i = 0; i < getChildCount(); i++) {
            getChildAt(i).measure(MeasureSpec.makeMeasureSpec(w / 2, MeasureSpec.AT_MOST),
                    MeasureSpec.makeMeasureSpec(Math.round(52 * d), MeasureSpec.AT_MOST));
        }
        // the bar's own height: the expanded title area (the page scrolls under it)
        setMeasuredDimension(w, resolveSize(Math.round(buyukBaslikAlti() + 10 * d), hSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = r - l;
        float cy = mUstInset + 26 * d;
        if (mGeri != null) {
            int gw = mGeri.getMeasuredWidth();
            int gh = mGeri.getMeasuredHeight();
            int x = Math.round(8 * d);
            mGeri.layout(x, Math.round(cy - gh / 2f), x + gw, Math.round(cy + gh / 2f));
        }
        if (mSag != null) {
            int sw = mSag.getMeasuredWidth();
            int sh = mSag.getMeasuredHeight();
            int x = w - Math.round(12 * d) - sw;
            mSag.layout(x, Math.round(cy - sh / 2f), x + sw, Math.round(cy + sh / 2f));
        }
    }

    // ------------------------------------------------------------------ drawing

    private boolean koyu() {
        if (mKoyuZorla != null) return mKoyuZorla;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    @Override
    protected void onDraw(Canvas c) {
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        float w = getWidth();
        // scroll edge effect: the page's own colour fading down, only while content is under the bar
        float kenar = Math.max(0f, Math.min(1f, mKenarGor.value()));
        float k = Math.max(0f, Math.min(1f, mKucukGor.value()));
        if (kenar > 0.01f) {
            float alt = satirAlti() + 18 * d;
            int renk = ramp.background | 0xFF000000;
            if (renk != mSonKenarRengi || mKenar.getShader() == null) {
                mSonKenarRengi = renk;
                mKenar.setShader(new LinearGradient(0, 0, 0, alt, new int[] {renk, (renk & 0x00FFFFFF) | 0xE6000000,
                        renk & 0x00FFFFFF}, new float[] {0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            }
            mKenar.setAlpha(Math.round(255 * kenar));
            c.drawRect(0, 0, w, alt, mKenar);
        }
        // the large title moves up with the page (and grows a little when pulled past the top)
        float y = mKaydirma;
        float buyume = y < 0 ? Math.min(0.12f, -y / (600 * d)) : 0f;
        float taban = buyukBaslikAlti() - (mAltBaslik != null ? 22 * d : 0f) - 10 * d - Math.max(0f, y);
        float gorunur = Math.max(0f, Math.min(1f, (taban - satirAlti() + 8 * d) / (20 * d)));
        if (gorunur > 0.01f) {
            c.save();
            c.clipRect(0, satirAlti() - 4 * d, w, getHeight());
            float x = 16 * d;
            c.scale(1f + buyume, 1f + buyume, x, taban);
            mBuyuk.setColor(ramp.labelPrimary);
            mBuyuk.setAlpha(Math.round(255 * gorunur));
            c.drawText(TextUtils.ellipsize(mBaslik, mBuyuk, w - 32 * d, TextUtils.TruncateAt.END).toString(), x,
                    taban, mBuyuk);
            if (mAltBaslik != null) {
                mAlt.setColor(ramp.labelSecondary);
                mAlt.setAlpha(Math.round(255 * gorunur));
                c.drawText(TextUtils.ellipsize(mAltBaslik, mAlt, w - 32 * d, TextUtils.TruncateAt.END).toString(),
                        x, taban + 22 * d, mAlt);
            }
            c.restore();
        }
        // the small title, centred between the buttons
        if (k > 0.01f) {
            float sol = mGeri != null ? mGeri.getRight() + 8 * d : 16 * d;
            float sag = mSag != null ? mSag.getLeft() - 8 * d : w - 16 * d;
            float en = Math.max(0f, Math.min(w - 2 * Math.max(sol, w - sag), sag - sol));
            mKucuk.setColor(ramp.labelPrimary);
            mKucuk.setAlpha(Math.round(255 * k));
            float cy = mUstInset + 26 * d + 6 * d * (1f - k);
            c.drawText(TextUtils.ellipsize(mBaslik, mKucuk, en, TextUtils.TruncateAt.END).toString(), w / 2f,
                    ParcaYazi.ortaTaban(mKucuk, cy), mKucuk);
        }
    }

    @Override
    public boolean onTouchEvent(android.view.MotionEvent e) {
        // the title area lets touches through to the page under it; only the buttons take them
        return false;
    }

    @Override
    public CharSequence getAccessibilityClassName() {
        return android.widget.Toolbar.class.getName();
    }

    @Override
    protected void onDetachedFromWindow() {
        mKucukGor.stop();
        mKenarGor.stop();
        super.onDetachedFromWindow();
    }

    /** For hosts that lay the bar over a page themselves: the bar is as tall as its expanded title area. */
    public static ViewGroup.LayoutParams duzen() {
        return new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }
}
