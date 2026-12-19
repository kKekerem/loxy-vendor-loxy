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
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A grouped list section, saved from Stüdyo round "liste" v4 (pick #8: grouped + section header and footer).
 *
 * <p>Look (iOS 26, item 161.7): a flat card in the theme's cell colour with a 26 dp super-ellipse corner, 16 dp from
 * the screen edges; hairline separators that start where the row text starts (not under the symbol); a header in
 * title case (13 sp, secondary, not all caps — Apple's iOS 26 change) above the card and an optional footer below
 * it (13 sp, secondary, wraps). Press highlights of the first and last rows are clipped to the card's corners.
 * Lists never use glass.
 *
 * <p>Single choice: {@link #tekSecim} makes the rows' check accessories mutually exclusive.
 *
 * <p>Edit mode (10 Dec, 161.7): {@link #duzenleme} puts every row in edit mode; with {@link #siralama} the rows'
 * handles reorder them — the held row lifts a little and follows the finger, the others step out of its way on
 * springs (a tick at each new place), and on release the rows really change order and the listener hears it.
 */
public class ParcaBolum extends ViewGroup implements CamliParca {

    public interface SecimDinleyici {
        void secildi(ParcaBolum b, int indeks);
    }

    /** A row was moved from [eski] to [yeni] (row indices, after the move). */
    public interface SiralamaDinleyici {
        void tasindi(ParcaBolum b, int eski, int yeni);
    }

    private final float mDensity;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mText = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Path mKart = new Path();
    private final RectF mKartR = new RectF();
    private Boolean mKoyuZorla;
    private String mBaslik;
    private String mDipnot;
    private StaticLayout mDipnotLayout;
    private boolean mKenarsiz;
    /** Hairlines between rows. Off by default: the user's rule (27 Oct) is no dividers at all in lists. */
    private boolean mAyirici;
    private float mKose = 26f;
    // reordering
    private SiralamaDinleyici mSiralama;
    private ParcaSatir mTasinan;
    /** The row that is lifted (stays set until the lift has settled back, after the drop). */
    private ParcaSatir mKalkan;
    private float mTasimaBasY;
    private int mTasimaIlk;
    private int mTasimaHedef;
    private final LoxySpringValue mKalkis;
    private final Map<View, LoxySpringValue> mKayma = new HashMap<>();

    public ParcaBolum(Context context) {
        this(context, null);
    }

    public ParcaBolum(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDensity = getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        mText.setTextSize(13f * mDensity);
        mText.setTypeface(Typeface.create(Typeface.DEFAULT, 400, false));
        mKalkis = new LoxySpringValue(0f, ParcaYay.uygun(context, ParcaYay.APPLE_BOUNCY), (v, h, st) -> {
            if (mKalkan != null) {
                float k = 1f + 0.03f * v;
                mKalkan.setScaleX(k);
                mKalkan.setScaleY(k);
                mKalkan.setElevation(8 * mDensity * Math.max(0f, v));
                if (st && v <= 0.001f) mKalkan = null;
            }
            invalidate();
        });
        setChildrenDrawingOrderEnabled(true);
        camSekli();
    }

    /** The glass shape: the section card (a card: super-ellipse corners). */
    private void camSekli() {
        setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                o.setRoundRect(Math.round(mKartR.left), Math.round(mKartR.top), Math.round(mKartR.right),
                        Math.round(mKartR.bottom), mKenarsiz ? 0f : mKose * mDensity);
            }
        });
    }

    public ParcaBolum baslik(String b) {
        mBaslik = b;
        requestLayout();
        return this;
    }

    public ParcaBolum dipnot(String d) {
        mDipnot = d;
        mDipnotLayout = null;
        requestLayout();
        return this;
    }

    /** Edge-to-edge plain list (no card, no side insets). */
    public ParcaBolum kenarsiz(boolean k) {
        mKenarsiz = k;
        requestLayout();
        return this;
    }

    /** Hairlines between the rows (off by default, see {@link #mAyirici}). */
    public ParcaBolum ayirici(boolean a) {
        mAyirici = a;
        invalidate();
        return this;
    }

    public ParcaBolum koyu(Boolean koyu) {
        mKoyuZorla = koyu;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v instanceof ParcaSatir) ((ParcaSatir) v).koyu(koyu);
        }
        invalidate();
        return this;
    }

    /** Adds a row and returns it for chaining. */
    public ParcaSatir satir(String baslik) {
        ParcaSatir s = new ParcaSatir(getContext());
        s.baslik(baslik).koyu(mKoyuZorla);
        addView(s);
        return s;
    }

    /** Makes the rows' check accessories mutually exclusive; [secili] starts selected. */
    public void tekSecim(int secili, SecimDinleyici d) {
        List<ParcaSatir> rows = satirlar();
        for (int i = 0; i < rows.size(); i++) {
            final int idx = i;
            ParcaSatir s = rows.get(i);
            s.aksesuar(ParcaSatir.Aksesuar.ONAY);
            s.secili(i == secili);
            s.setOnClickListener(v -> {
                for (int j = 0; j < rows.size(); j++) rows.get(j).secili(j == idx);
                if (d != null) d.secildi(this, idx);
            });
        }
    }

    /** Puts every row in (or out of) edit mode. */
    public ParcaBolum duzenleme(boolean acik) {
        for (ParcaSatir s : satirlar()) s.duzenleme(acik);
        return this;
    }

    /** Lets the rows' handles reorder them (in edit mode); null = no reordering. */
    public ParcaBolum siralama(SiralamaDinleyici d) {
        mSiralama = d;
        return this;
    }

    boolean siralanabilir() {
        return mSiralama != null;
    }

    // ------------------------------------------------------------------ reordering (driven by the held row)

    @Override
    protected int getChildDrawingOrder(int n, int i) {
        // the held row is drawn last, over the others
        if (mTasinan == null) return i;
        int t = indexOfChild(mTasinan);
        if (t < 0) return i;
        if (i == n - 1) return t;
        return i >= t ? i + 1 : i;
    }

    private LoxySpringValue kayma(View v) {
        LoxySpringValue s = mKayma.get(v);
        if (s == null) {
            s = new LoxySpringValue(v.getTranslationY(), ParcaYay.uygun(getContext(), ParcaYay.APPLE_SNAPPY),
                    (val, h, st) -> v.setTranslationY(val));
            mKayma.put(v, s);
        }
        return s;
    }

    private List<View> gorunenler() {
        List<View> l = new ArrayList<>();
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() != GONE) l.add(v);
        }
        return l;
    }

    void surukleBasla(ParcaSatir s, float hamY) {
        mTasinan = s;
        mKalkan = s;
        mTasimaBasY = hamY;
        List<View> l = gorunenler();
        mTasimaIlk = l.indexOf(s);
        mTasimaHedef = mTasimaIlk;
        getParent().requestDisallowInterceptTouchEvent(true);
        mKalkis.animateTo(1f);
        s.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        invalidate();
    }

    void surukle(float hamY) {
        if (mTasinan == null) return;
        List<View> l = gorunenler();
        float dy = hamY - mTasimaBasY;
        // never above the first row or below the last
        float ust = l.get(0).getTop() - mTasinan.getTop();
        float alt = l.get(l.size() - 1).getBottom() - mTasinan.getBottom();
        dy = Math.max(ust, Math.min(alt, dy));
        LoxySpringValue t = kayma(mTasinan);
        t.snapTo(dy);
        mTasinan.setTranslationY(dy);
        float merkez = mTasinan.getTop() + dy + mTasinan.getHeight() / 2f;
        int hedef = mTasimaIlk;
        for (int i = 0; i < l.size(); i++) {
            View v = l.get(i);
            if (v == mTasinan) continue;
            float vm = v.getTop() + v.getHeight() / 2f;
            if (i < mTasimaIlk && merkez < vm) hedef = Math.min(hedef, i);
            if (i > mTasimaIlk && merkez > vm) hedef = Math.max(hedef, i);
        }
        if (hedef != mTasimaHedef) {
            mTasimaHedef = hedef;
            mTasinan.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
        // the rows between the old and the new place step aside by the held row's height
        float h = mTasinan.getHeight();
        for (int i = 0; i < l.size(); i++) {
            View v = l.get(i);
            if (v == mTasinan) continue;
            float hedefY = 0f;
            if (mTasimaHedef > mTasimaIlk && i > mTasimaIlk && i <= mTasimaHedef) hedefY = -h;
            if (mTasimaHedef < mTasimaIlk && i < mTasimaIlk && i >= mTasimaHedef) hedefY = h;
            kayma(v).animateTo(hedefY);
        }
    }

    void birak() {
        if (mTasinan == null) return;
        ParcaSatir s = mTasinan;
        List<View> l = gorunenler();
        int eski = mTasimaIlk;
        int yeni = mTasimaHedef;
        mKalkis.animateTo(0f);
        if (yeni == eski) {
            kayma(s).animateTo(0f);
            mTasinan = null;
            return;
        }
        // where everything is on screen now
        Map<View, Float> ekranY = new HashMap<>();
        for (View v : l) ekranY.put(v, v.getTop() + v.getTranslationY());
        // the real move: the row goes to its new index among the children
        View hedefKomsu = l.get(yeni);
        int cocukIndeks = indexOfChild(hedefKomsu);
        removeViewInLayout(s);
        addViewInLayout(s, Math.min(getChildCount(), cocukIndeks), s.getLayoutParams(), true);
        // the new tops, laid out in the new order, and each view starts where it is now and springs home
        List<View> yeniSira = gorunenler();
        float y = l.get(0).getTop();
        for (View v : yeniSira) {
            float eskiEkran = ekranY.get(v);
            LoxySpringValue k = kayma(v);
            k.snapTo(eskiEkran - y);
            v.setTranslationY(eskiEkran - y);
            k.animateTo(0f);
            y += v.getHeight();
        }
        requestLayout();
        mTasinan = null;
        invalidate();
        if (mSiralama != null) mSiralama.tasindi(this, eski, yeni);
    }

    public List<ParcaSatir> satirlar() {
        List<ParcaSatir> out = new ArrayList<>();
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v instanceof ParcaSatir) out.add((ParcaSatir) v);
        }
        return out;
    }

    private boolean koyu() {
        if (mKoyuZorla != null) return mKoyuZorla;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    private float yan() {
        return mKenarsiz ? 0f : 16f * mDensity;
    }

    private float ustBosluk() {
        return mBaslik != null ? 38f * mDensity : 12f * mDensity;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        int inner = Math.max(0, Math.round(w - 2 * yan()));
        int h = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            v.measure(MeasureSpec.makeMeasureSpec(inner, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            h += v.getMeasuredHeight();
        }
        float total = ustBosluk() + h;
        if (mDipnot != null) {
            int lw = Math.max(1, Math.round(inner - 32 * mDensity));
            mDipnotLayout = StaticLayout.Builder.obtain(mDipnot, 0, mDipnot.length(), mText, lw)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(2f * mDensity, 1f).build();
            total += 8 * mDensity + mDipnotLayout.getHeight() + 12 * mDensity;
        } else {
            total += 12 * mDensity;
        }
        setMeasuredDimension(w, resolveSize(Math.round(total), hSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int x = Math.round(yan());
        int y = Math.round(ustBosluk());
        int top = y;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            v.layout(x, y, x + v.getMeasuredWidth(), y + v.getMeasuredHeight());
            y += v.getMeasuredHeight();
        }
        mKartR.set(x, top, (r - l) - x, y);
        mKart.reset();
        if (mKenarsiz) mKart.addRect(mKartR, Path.Direction.CW);
        else LoxySquircle.addRect(mKart, mKartR, mKose * mDensity, LoxySquircle.N_CARD);
        invalidateOutline();
    }

    @Override
    protected void onDraw(Canvas c) {
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu());
        boolean r2l = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        if (mBaslik != null) {
            mText.setColor(ramp.labelSecondary);
            mText.setTextAlign(r2l ? Paint.Align.RIGHT : Paint.Align.LEFT);
            float tx = r2l ? mKartR.right - 16 * mDensity : mKartR.left + 16 * mDensity;
            c.drawText(mBaslik, tx, mKartR.top - 9 * mDensity, mText);
        }
        if (!mKartR.isEmpty()) {
            if (ParcaCam.camli(this)) {
                // THE glass is the card (ParcaCamKatmani): nothing to draw here
            } else {
                mPaint.setColor(ramp.cell);
                c.drawPath(mKart, mPaint);
            }
        }
        if (mDipnotLayout != null) {
            mText.setColor(ramp.labelSecondary);
            c.save();
            c.translate(mKartR.left + 16 * mDensity, mKartR.bottom + 8 * mDensity);
            mDipnotLayout.draw(c);
            c.restore();
        }
    }

    @Override
    protected void dispatchDraw(Canvas c) {
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu());
        c.save();
        c.clipPath(mKart);
        super.dispatchDraw(c);
        if (!mAyirici) {
            c.restore();
            return;
        }
        // separators from where the text starts, between visible rows
        mPaint.setColor(ramp.separator);
        View onceki = null;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            if (onceki != null) {
                float y = v.getTop();
                float sx = onceki instanceof ParcaSatir ? ((ParcaSatir) onceki).yaziBasi() : 16 * mDensity;
                boolean r2l = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
                float hair = Math.max(1f, 0.5f * mDensity);
                if (r2l) c.drawRect(mKartR.left, y - hair, mKartR.left + sx, y, mPaint);
                else c.drawRect(mKartR.left + sx, y - hair, mKartR.right, y, mPaint);
            }
            onceki = v;
        }
        c.restore();
    }

    /** The real glass: a glass part is drawn in its stage's glass layer, not with the content. */
    @Override
    public void draw(android.graphics.Canvas c) {
        if (ParcaCamSahnesi.atla(this, c)) return;
        super.draw(c);
    }
}
