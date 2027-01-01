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
import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.widget.TextView;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

/**
 * Inline link text (item 159.1, "Bağlantı düğmesi (satır içi vurgu metin)"): a sentence with words in the accent
 * colour that do something — "Konum Servisleri'ni Ayarlar'da açabilirsin." — the way the system writes footers.
 *
 * <p>Built up in pieces: {@link #yazi} plain text, {@link #baglanti} a link with its action. Pressing a link puts a
 * soft rounded highlight behind exactly its words (one rounded piece per line when it wraps) that comes and goes on
 * a spring; lifting on the same link runs it with a tick. Links are reachable by accessibility as well (each one is
 * announced and the view's click runs the first link).
 */
public class ParcaBaglanti extends TextView {

    /** The marker of one link and what it does. */
    private static final class Isaret {
        final Runnable eylem;
        final String yazi;

        Isaret(String yazi, Runnable eylem) {
            this.yazi = yazi;
            this.eylem = eylem;
        }
    }

    private final float d;
    private final SpannableStringBuilder mMetin = new SpannableStringBuilder();
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mR = new RectF();
    private final LoxySpringValue mVurgu;
    private Isaret mBasilan;
    private Isaret mSonBasilan;
    private int[] mRenk = ParcaVurgu.cift(getContext());
    private Boolean mKoyu;

    public ParcaBaglanti(Context c) {
        this(c, null);
    }

    public ParcaBaglanti(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        ParcaYazi.uygula(this, ParcaYazi.Stil.DIPNOT);
        setLineSpacing(2 * d, 1f);
        mVurgu = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.SATIR), (v, h, s) -> invalidate());
        renkleriUygula();
    }

    // ------------------------------------------------------------------ API (chainable)

    /** Appends plain text. */
    public ParcaBaglanti yazi(CharSequence t) {
        mMetin.append(t);
        setText(mMetin);
        return this;
    }

    /** Appends a link: [yazi] in the accent colour, [eylem] on tap. */
    public ParcaBaglanti baglanti(String yazi, Runnable eylem) {
        int bas = mMetin.length();
        mMetin.append(yazi);
        mMetin.setSpan(new Isaret(yazi, eylem), bas, mMetin.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        renkleriUygula();
        return this;
    }

    /** The text style (default the footnote). */
    public ParcaBaglanti stil(ParcaYazi.Stil s) {
        ParcaYazi.uygula(this, s);
        return this;
    }

    public ParcaBaglanti renk(int[] cift) {
        mRenk = cift;
        renkleriUygula();
        return this;
    }

    public ParcaBaglanti koyu(Boolean koyu) {
        mKoyu = koyu;
        renkleriUygula();
        return this;
    }

    private boolean koyu() {
        if (mKoyu != null) return mKoyu;
        int m = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return m == Configuration.UI_MODE_NIGHT_YES;
    }

    private void renkleriUygula() {
        boolean koyu = koyu();
        setTextColor(LoxyColors.ramp(koyu).labelSecondary);
        for (ForegroundColorSpan f : mMetin.getSpans(0, mMetin.length(), ForegroundColorSpan.class)) {
            mMetin.removeSpan(f);
        }
        int vurgu = LoxyColors.pick(mRenk, koyu);
        StringBuilder erisim = new StringBuilder(mMetin.toString());
        for (Isaret i : mMetin.getSpans(0, mMetin.length(), Isaret.class)) {
            mMetin.setSpan(new ForegroundColorSpan(vurgu), mMetin.getSpanStart(i), mMetin.getSpanEnd(i),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            erisim.append(". Bağlantı: ").append(i.yazi);
        }
        setText(mMetin);
        setContentDescription(erisim);
        setClickable(mMetin.getSpans(0, mMetin.length(), Isaret.class).length > 0);
    }

    // ------------------------------------------------------------------ touch

    private Isaret bul(float x, float y) {
        Layout l = getLayout();
        if (l == null) return null;
        float lx = x - getTotalPaddingLeft() + getScrollX();
        float ly = y - getTotalPaddingTop() + getScrollY();
        int satir = l.getLineForVertical(Math.round(ly));
        if (lx < l.getLineLeft(satir) - 8 * d || lx > l.getLineRight(satir) + 8 * d) return null;
        int ofs = l.getOffsetForHorizontal(satir, lx);
        Isaret[] s = mMetin.getSpans(Math.max(0, ofs - 1), Math.min(mMetin.length(), ofs + 1), Isaret.class);
        for (Isaret i : s) {
            int a = mMetin.getSpanStart(i);
            int b = mMetin.getSpanEnd(i);
            if (ofs >= a && ofs <= b) return i;
        }
        return null;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                Isaret i = bul(e.getX(), e.getY());
                if (i == null) return false;
                mBasilan = i;
                mSonBasilan = i;
                mVurgu.animateTo(1f);
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (mBasilan != null && bul(e.getX(), e.getY()) != mBasilan) mVurgu.animateTo(0f);
                else if (mBasilan != null) mVurgu.animateTo(1f);
                return true;
            }
            case MotionEvent.ACTION_UP: {
                Isaret i = bul(e.getX(), e.getY());
                mVurgu.animateTo(0f);
                if (i != null && i == mBasilan) {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    if (i.eylem != null) i.eylem.run();
                }
                mBasilan = null;
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                mVurgu.animateTo(0f);
                mBasilan = null;
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    @Override
    public boolean performClick() {
        super.performClick();
        // accessibility / keyboard: the first link
        Isaret[] s = mMetin.getSpans(0, mMetin.length(), Isaret.class);
        if (s.length > 0 && s[0].eylem != null) s[0].eylem.run();
        return true;
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void onDraw(Canvas c) {
        float v = Math.max(0f, Math.min(1f, mVurgu.value()));
        Layout l = getLayout();
        if (v > 0.01f && mSonBasilan != null && l != null) {
            int a = mMetin.getSpanStart(mSonBasilan);
            int b = mMetin.getSpanEnd(mSonBasilan);
            if (a >= 0 && b > a) {
                boolean koyu = koyu();
                int vurgu = LoxyColors.pick(mRenk, koyu);
                mBoya.setColor(vurgu);
                mBoya.setAlpha(Math.round(255 * (koyu ? 0.24f : 0.14f) * v));
                c.save();
                c.translate(getTotalPaddingLeft() - getScrollX(), getTotalPaddingTop() - getScrollY());
                int s1 = l.getLineForOffset(a);
                int s2 = l.getLineForOffset(b);
                for (int s = s1; s <= s2; s++) {
                    float x0 = s == s1 ? l.getPrimaryHorizontal(a) : l.getLineLeft(s);
                    float x1 = s == s2 ? l.getPrimaryHorizontal(b) : l.getLineRight(s);
                    if (x1 < x0) {
                        float t = x0;
                        x0 = x1;
                        x1 = t;
                    }
                    float ust = l.getLineTop(s);
                    float alt = l.getLineBottom(s) - (s < l.getLineCount() - 1 ? l.getSpacingAdd() : 0f);
                    mR.set(x0 - 4 * d, ust - 1 * d, x1 + 4 * d, alt + 1 * d);
                    ParcaKenar.govde(c, mR, Math.min(8 * d, mR.height() / 2f), mBoya, koyu, d);
                }
                c.restore();
            }
        }
        super.onDraw(c);
    }
}
