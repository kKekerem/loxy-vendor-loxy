/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;

import com.loxy.common.LoxyColors;

/**
 * The sheet header template (item 161.9, "Başlık şablonu"): the reference's top row of a sheet — a glass circle at
 * the start (close ×, or back ‹ inside a flow), the title centred (17 sp semibold, an optional smaller line under
 * it), and at the end the Done circle (accent, ✓), grey and disabled until there is something to save — plus an
 * optional segmented control under the row (a sheet with "Etkinlik | Anımsatıcı").
 *
 * <p>The title is centred on the whole width, not between the buttons, and shortens with an ellipsis before it
 * would touch them. The buttons are real {@link ParcaDugme}s (presets), so they swell, bend as glass and speak.
 */
public class ParcaSayfaBasligi extends ViewGroup {

    private final float d;
    private final TextPaint mBaslik;
    private final TextPaint mAlt;
    private ParcaDugme mSol;
    private ParcaDugme mSag;
    private View mAltGorunum;
    private String mBaslikMetni = "";
    private String mAltMetin;
    private Boolean mKoyuZorla;

    public ParcaSayfaBasligi(Context c) {
        this(c, null);
    }

    public ParcaSayfaBasligi(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        setClipChildren(false);
        mBaslik = ParcaYazi.boya(ParcaYazi.Stil.GOVDE_KALIN, d);
        mBaslik.setTextAlign(android.graphics.Paint.Align.CENTER);
        mAlt = ParcaYazi.boya(ParcaYazi.Stil.DIPNOT, d);
        mAlt.setTextAlign(android.graphics.Paint.Align.CENTER);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    // ------------------------------------------------------------------ API (chainable)

    public ParcaSayfaBasligi baslik(String b) {
        mBaslikMetni = b == null ? "" : b;
        setContentDescription(mBaslikMetni);
        invalidate();
        return this;
    }

    public ParcaSayfaBasligi altBaslik(String a) {
        mAltMetin = a;
        requestLayout();
        invalidate();
        return this;
    }

    /** The close × at the start. */
    public ParcaSayfaBasligi kapat(Runnable r) {
        return sol(ParcaDugme.kapat(getContext()), r);
    }

    /** Back ‹ at the start (inside a flow of pages in one sheet). */
    public ParcaSayfaBasligi geri(Runnable r) {
        return sol(ParcaDugme.geri(getContext()), r);
    }

    /** Any button at the start. */
    public ParcaSayfaBasligi sol(ParcaDugme b, Runnable r) {
        if (mSol != null) removeView(mSol);
        mSol = b;
        if (b != null) {
            b.koyu(mKoyuZorla);
            b.setOnClickListener(v -> {
                if (r != null) r.run();
            });
            addView(b);
        }
        return this;
    }

    /** Done ✓ at the end; disabled until {@link #bittiEtkin}. */
    public ParcaSayfaBasligi bitti(Runnable r) {
        return sag(ParcaDugme.bitti(getContext(), false), r);
    }

    public ParcaSayfaBasligi sag(ParcaDugme b, Runnable r) {
        if (mSag != null) removeView(mSag);
        mSag = b;
        if (b != null) {
            b.koyu(mKoyuZorla);
            b.setOnClickListener(v -> {
                if (r != null) r.run();
            });
            addView(b);
        }
        return this;
    }

    public ParcaSayfaBasligi bittiEtkin(boolean e) {
        if (mSag != null) mSag.setEnabled(e);
        return this;
    }

    public ParcaDugme sagDugme() {
        return mSag;
    }

    /** A view under the row (a segmented control), full width less 16 dp each side. */
    public ParcaSayfaBasligi altinda(View v) {
        if (mAltGorunum != null) removeView(mAltGorunum);
        mAltGorunum = v;
        if (v != null) addView(v);
        requestLayout();
        return this;
    }

    public ParcaSayfaBasligi koyu(Boolean k) {
        mKoyuZorla = k;
        if (mSol != null) mSol.koyu(k);
        if (mSag != null) mSag.koyu(k);
        invalidate();
        return this;
    }

    // ------------------------------------------------------------------ layout

    private float satir() {
        return 60 * d;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        int h = Math.round(satir());
        for (View v : new View[] {mSol, mSag}) {
            if (v != null) v.measure(MeasureSpec.makeMeasureSpec(w / 3, MeasureSpec.AT_MOST),
                    MeasureSpec.makeMeasureSpec(h, MeasureSpec.AT_MOST));
        }
        if (mAltGorunum != null) {
            mAltGorunum.measure(MeasureSpec.makeMeasureSpec(Math.max(0, w - Math.round(32 * d)), MeasureSpec.EXACTLY),
                    MeasureSpec.UNSPECIFIED);
            h += mAltGorunum.getMeasuredHeight() + Math.round(8 * d);
        }
        setMeasuredDimension(w, resolveSize(h, hSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = r - l;
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        float cy = satir() / 2f;
        ParcaDugme bas = rtl ? mSag : mSol;
        ParcaDugme son = rtl ? mSol : mSag;
        if (bas != null) {
            int bw = bas.getMeasuredWidth();
            int bh = bas.getMeasuredHeight();
            int x = Math.round(4 * d);
            bas.layout(x, Math.round(cy - bh / 2f), x + bw, Math.round(cy + bh / 2f));
        }
        if (son != null) {
            int sw = son.getMeasuredWidth();
            int sh = son.getMeasuredHeight();
            int x = w - Math.round(4 * d) - sw;
            son.layout(x, Math.round(cy - sh / 2f), x + sw, Math.round(cy + sh / 2f));
        }
        if (mAltGorunum != null) {
            int x = Math.round(16 * d);
            int y = Math.round(satir());
            mAltGorunum.layout(x, y, x + mAltGorunum.getMeasuredWidth(), y + mAltGorunum.getMeasuredHeight());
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
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu());
        float w = getWidth();
        float cy = satir() / 2f;
        // centred on the whole width, as wide as the space between the buttons allows on both sides
        float yan = 16 * d;
        if (mSol != null) yan = Math.max(yan, mSol.getRight() + 6 * d);
        if (mSag != null) yan = Math.max(yan, w - mSag.getLeft() + 6 * d);
        float en = Math.max(0f, w - 2 * yan);
        mBaslik.setColor(ramp.labelPrimary);
        String b = TextUtils.ellipsize(mBaslikMetni, mBaslik, en, TextUtils.TruncateAt.END).toString();
        if (mAltMetin != null) {
            c.drawText(b, w / 2f, ParcaYazi.ortaTaban(mBaslik, cy - 8 * d), mBaslik);
            mAlt.setColor(ramp.labelSecondary);
            c.drawText(TextUtils.ellipsize(mAltMetin, mAlt, en, TextUtils.TruncateAt.END).toString(), w / 2f,
                    ParcaYazi.ortaTaban(mAlt, cy + 10 * d), mAlt);
        } else {
            c.drawText(b, w / 2f, ParcaYazi.ortaTaban(mBaslik, cy), mBaslik);
        }
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setHeading(true);
        info.setText(mAltMetin != null ? mBaslikMetni + ", " + mAltMetin : mBaslikMetni);
    }
}
