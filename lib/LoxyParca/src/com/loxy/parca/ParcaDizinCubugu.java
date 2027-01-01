/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.text.TextPaint;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ScrollView;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

import java.text.Collator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Index bar (item 159.3, "Dizin çubuğu (A–Z, kaydırırken büyüteç harf)"): the column of letters on the edge of a long
 * list (contacts, apps) that jumps to a letter on touch and follows the finger while it slides.
 *
 * <p>The Turkish alphabet by default (A B C Ç D E F G Ğ H I İ … Z #). When the column is too short for every letter,
 * it shows every other one with a dot between them, as the system does. While the finger is on it, a magnifier — a
 * round bubble with the big letter — floats beside the finger on a spring, the column gets a light capsule behind it,
 * and every new letter is a haptic tick. Letters with nothing under them are dimmed and skipped.
 */
public class ParcaDizinCubugu extends View {

    public interface Dinleyici {
        /** The finger is on [harf] (index [i] in the letters). */
        void secildi(ParcaDizinCubugu c, String harf, int i);
    }

    public static final String[] TURKCE = {"A", "B", "C", "Ç", "D", "E", "F", "G", "Ğ", "H", "I", "İ", "J", "K", "L",
            "M", "N", "O", "Ö", "P", "R", "S", "Ş", "T", "U", "Ü", "V", "Y", "Z", "#"};

    private final float d;
    private final TextPaint mHarf;
    private final TextPaint mBuyuk;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mR = new RectF();
    private final LoxySpringValue mBalonY;
    private final LoxySpringValue mBalonGorun;
    private final LoxySpringValue mZemin;
    private String[] mHarfler = TURKCE;
    private boolean[] mDolu;
    private int mSecili = -1;
    private Boolean mKoyu;
    private int[] mRenk = ParcaVurgu.cift(getContext());
    private Dinleyici mDinleyici;
    private boolean mBalon = true;

    public ParcaDizinCubugu(Context c) {
        this(c, null);
    }

    public ParcaDizinCubugu(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        mHarf = ParcaYazi.boya(ParcaYazi.Stil.ACIKLAMA2, d);
        mHarf.setTypeface(ParcaYazi.yuz(600));
        mHarf.setTextAlign(Paint.Align.CENTER);
        mBuyuk = ParcaYazi.boya(ParcaYazi.Stil.BASLIK1, d);
        mBuyuk.setTextAlign(Paint.Align.CENTER);
        mBalonY = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_INTERACTIVE), (v, h, s) -> invalidate());
        mBalonGorun = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.SISME), (v, h, s) -> invalidate());
        mZemin = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SNAPPY), (v, h, s) -> invalidate());
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setContentDescription("Dizin");
        // the magnifier is drawn to the left of the column, outside its own bounds
        setClipToOutline(false);
    }

    // ------------------------------------------------------------------ API (chainable)

    public ParcaDizinCubugu harfler(String... h) {
        mHarfler = h == null || h.length == 0 ? TURKCE : h;
        mDolu = null;
        mSecili = -1;
        requestLayout();
        invalidate();
        return this;
    }

    /** Which letters have entries (others are dimmed and skipped); computed from [adlar] with Turkish collation. */
    public ParcaDizinCubugu adlardan(List<String> adlar) {
        boolean[] dolu = new boolean[mHarfler.length];
        Locale tr = Locale.forLanguageTag("tr");
        for (String a : adlar) {
            int i = harfSirasi(a, tr);
            if (i >= 0) dolu[i] = true;
        }
        mDolu = dolu;
        invalidate();
        return this;
    }

    /** The letter index [ad] files under (non-letters under "#"). */
    public int harfSirasi(String ad, Locale tr) {
        if (ad == null || ad.isEmpty()) return mHarfler.length - 1;
        String ilk = ad.substring(0, 1).toUpperCase(tr);
        for (int i = 0; i < mHarfler.length; i++) if (mHarfler[i].equals(ilk)) return i;
        // accented letters outside the alphabet go under their base letter (Â → A)
        Collator col = Collator.getInstance(tr);
        col.setStrength(Collator.PRIMARY);
        for (int i = 0; i < mHarfler.length; i++) if (col.compare(mHarfler[i], ilk) == 0) return i;
        return mHarfler.length - 1;
    }

    public ParcaDizinCubugu dinleyici(Dinleyici l) {
        mDinleyici = l;
        return this;
    }

    /** The magnifier bubble while sliding (on by default). */
    public ParcaDizinCubugu buyutec(boolean b) {
        mBalon = b;
        return this;
    }

    public ParcaDizinCubugu renk(int[] cift) {
        mRenk = cift;
        invalidate();
        return this;
    }

    public ParcaDizinCubugu koyu(Boolean koyu) {
        mKoyu = koyu;
        invalidate();
        return this;
    }

    /**
     * Wires it to a list in a [kaydirma]: [konumlar] gives the y (inside the scroll content) where each letter's
     * first entry starts, -1 for none. Letters without entries jump to the next one that has.
     */
    public ParcaDizinCubugu kaydirmayaBagla(ScrollView kaydirma, int[] konumlar) {
        boolean[] dolu = new boolean[mHarfler.length];
        for (int i = 0; i < Math.min(dolu.length, konumlar.length); i++) dolu[i] = konumlar[i] >= 0;
        mDolu = dolu;
        dinleyici((cb, harf, i) -> {
            for (int j = i; j < konumlar.length; j++) {
                if (konumlar[j] >= 0) {
                    kaydirma.scrollTo(0, konumlar[j]);
                    return;
                }
            }
        });
        invalidate();
        return this;
    }

    private boolean koyu() {
        if (mKoyu != null) return mKoyu;
        int m = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return m == Configuration.UI_MODE_NIGHT_YES;
    }

    // ------------------------------------------------------------------ geometry

    private float satir() {
        return 15 * d;
    }

    /** Whether every letter fits; if not, every other one is drawn and dots stand between. */
    private boolean sikistir() {
        float ic = getHeight() - getPaddingTop() - getPaddingBottom();
        return mHarfler.length * satir() > ic;
    }

    private float ustBosluk() {
        float ic = getHeight() - getPaddingTop() - getPaddingBottom();
        int n = sikistir() ? (mHarfler.length + 1) / 2 * 2 - 1 : mHarfler.length;
        float h = Math.min(ic, n * satir());
        return getPaddingTop() + (ic - h) / 2f;
    }

    private int harfY(float y) {
        float ust = ustBosluk();
        int n = sikistir() ? (mHarfler.length + 1) / 2 * 2 - 1 : mHarfler.length;
        float h = n * satir();
        float k = (y - ust) / h;
        int i = (int) Math.floor(k * mHarfler.length);
        return Math.max(0, Math.min(mHarfler.length - 1, i));
    }

    private float harfMerkezi(int i) {
        float ust = ustBosluk();
        int n = sikistir() ? (mHarfler.length + 1) / 2 * 2 - 1 : mHarfler.length;
        float h = n * satir();
        return ust + (i + 0.5f) * h / mHarfler.length;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = Math.round(22 * d) + getPaddingLeft() + getPaddingRight();
        int h = MeasureSpec.getSize(hSpec);
        if (MeasureSpec.getMode(hSpec) == MeasureSpec.UNSPECIFIED) {
            h = Math.round(mHarfler.length * satir()) + getPaddingTop() + getPaddingBottom();
        }
        setMeasuredDimension(resolveSize(w, wSpec), h);
    }

    // ------------------------------------------------------------------ touch

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                mZemin.animateTo(1f);
                mBalonGorun.animateTo(1f);
                mBalonY.snapTo(e.getY());
                sec(harfY(e.getY()));
                return true;
            case MotionEvent.ACTION_MOVE:
                mBalonY.animateTo(Math.max(ustBosluk(), Math.min(getHeight() - getPaddingBottom(), e.getY())));
                sec(harfY(e.getY()));
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                mZemin.animateTo(0f);
                mBalonGorun.animateTo(0f);
                mSecili = -1;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    private void sec(int i) {
        // skip letters with nothing under them: the nearest filled one after, else before
        if (mDolu != null && !mDolu[i]) {
            int ileri = -1;
            for (int j = i; j < mDolu.length; j++) {
                if (mDolu[j]) {
                    ileri = j;
                    break;
                }
            }
            if (ileri < 0) {
                for (int j = i; j >= 0; j--) {
                    if (mDolu[j]) {
                        ileri = j;
                        break;
                    }
                }
            }
            if (ileri < 0) return;
            i = ileri;
        }
        if (i == mSecili) return;
        mSecili = i;
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        announceForAccessibility(mHarfler[i]);
        if (mDinleyici != null) mDinleyici.secildi(this, mHarfler[i], i);
        invalidate();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        info.setStateDescription(mSecili >= 0 ? mHarfler[mSecili] : null);
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle args) {
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) {
            sec(Math.min(mHarfler.length - 1, Math.max(0, mSecili) + 1));
            return true;
        }
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
            sec(Math.max(0, (mSecili < 0 ? 1 : mSecili) - 1));
            return true;
        }
        return super.performAccessibilityAction(action, args);
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void onDraw(Canvas c) {
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        int vurgu = LoxyColors.pick(mRenk, koyu);
        float cx = getPaddingLeft() + (getWidth() - getPaddingLeft() - getPaddingRight()) / 2f;
        float z = mZemin.value();
        if (z > 0.01f) {
            mBoya.setColor(koyu ? 0xFFFFFFFF : 0xFF000000);
            mBoya.setAlpha(Math.round(255 * 0.08f * Math.min(1f, z)));
            float ust = ustBosluk() - 6 * d;
            float alt = harfMerkezi(mHarfler.length - 1) + satir() / 2f + 6 * d;
            mR.set(getPaddingLeft() + 2 * d, ust, getWidth() - getPaddingRight() - 2 * d, alt);
            LoxySquircle.draw(c, mR, mR.width() / 2f, mBoya);
        }
        boolean sik = sikistir();
        for (int i = 0; i < mHarfler.length; i++) {
            float y = harfMerkezi(i);
            boolean dolu = mDolu == null || mDolu[i];
            if (sik && i % 2 == 1 && i != mSecili) {
                mBoya.setColor(dolu ? vurgu : ramp.labelTertiary);
                mBoya.setAlpha(255);
                c.drawCircle(cx, y, 1.6f * d, mBoya);
                continue;
            }
            mHarf.setColor(i == mSecili ? vurgu : dolu ? vurgu : ramp.labelTertiary);
            if (i == mSecili) {
                mHarf.setTypeface(ParcaYazi.yuz(800));
                c.drawText(mHarfler[i], cx, ParcaYazi.ortaTaban(mHarf, y), mHarf);
                mHarf.setTypeface(ParcaYazi.yuz(600));
            } else {
                c.drawText(mHarfler[i], cx, ParcaYazi.ortaTaban(mHarf, y), mHarf);
            }
        }
    }

    @Override
    public void draw(Canvas c) {
        super.draw(c);
        // the magnifier: a round bubble to the left of the column, following the finger
        float g = mBalonGorun.value();
        if (!mBalon || g <= 0.02f || mSecili < 0) return;
        boolean koyu = koyu();
        float r = 30 * d * Math.min(1.1f, g);
        float bx = -r - 16 * d;
        float by = mBalonY.value();
        mBoya.setColor(koyu ? 0xFF3A3A3C : 0xFFFFFFFF);
        mBoya.setAlpha(255);
        mBoya.setShadowLayer(12 * d, 0, 3 * d, koyu ? 0x66000000 : 0x2E000000);
        c.drawCircle(bx, by, r, mBoya);
        mBoya.clearShadowLayer();
        mBuyuk.setColor(LoxyColors.pick(mRenk, koyu));
        mBuyuk.setTextSize(28 * d * Math.min(1.1f, g));
        c.drawText(mHarfler[mSecili], bx, ParcaYazi.ortaTaban(mBuyuk, by), mBuyuk);
    }

    /** The letters as a list (for callers that build sections). */
    public List<String> harfListesi() {
        List<String> l = new ArrayList<>();
        for (String h : mHarfler) l.add(h);
        return l;
    }
}
