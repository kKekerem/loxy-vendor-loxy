/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.calculator;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxyDesign;
import com.loxy.common.LoxyHaptics;
import com.loxy.common.LoxyHesap;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;
import com.loxy.parca.ParcaBosDurum;
import com.loxy.parca.ParcaYay;
import com.loxy.parca.ParcaYazi;

import java.util.Calendar;
import java.util.List;

/** What was calculated before, the newest at the bottom, next to the number it is pulled out of. */
final class HesapGecmisi extends FrameLayout {

    static final class Kayit {
        final String ifade;
        final String sonuc;
        final long an;

        Kayit(String ifade, String sonuc, long an) {
            this.ifade = ifade;
            this.sonuc = sonuc;
            this.an = an;
        }
    }

    interface Dinleyici {
        void secildi(Kayit k);
    }

    private final float mDensity;
    private final ScrollView mKaydir;
    private final LinearLayout mListe;
    private final ParcaBosDurum mBos;
    private Boolean mKoyuZorla;
    private Dinleyici mDinleyici;
    private boolean mSonda;

    HesapGecmisi(Context c) {
        super(c);
        mDensity = getResources().getDisplayMetrics().density;
        mListe = new LinearLayout(c);
        mListe.setOrientation(LinearLayout.VERTICAL);
        mListe.setGravity(Gravity.BOTTOM);
        mKaydir = new ScrollView(c) {
            /** The page itself lets the rows vanish under its heading. */
            @Override
            protected float getTopFadingEdgeStrength() {
                return 0f;
            }
        };
        mKaydir.setFillViewport(true);
        mKaydir.setVerticalScrollBarEnabled(false);
        mKaydir.setVerticalFadingEdgeEnabled(true);
        mKaydir.setFadingEdgeLength(Math.round(28 * mDensity));
        mKaydir.addView(mListe, new ScrollView.LayoutParams(-1, -2));
        addView(mKaydir, new LayoutParams(-1, -1));
        mBos = new ParcaBosDurum(c).baslik(c.getString(R.string.gecmis_bos)).aciklama(c.getString(R.string.gecmis_bos_aciklama));
        LayoutParams lp = new LayoutParams(-1, -2, Gravity.CENTER);
        addView(mBos, lp);
    }

    void setDinleyici(Dinleyici d) {
        mDinleyici = d;
    }

    HesapGecmisi koyu(Boolean k) {
        mKoyuZorla = k;
        mBos.koyu(k);
        return this;
    }

    private boolean koyu() {
        return mKoyuZorla != null ? mKoyuZorla : LoxyDesign.theme(getContext()) != 0;
    }

    void doldur(List<Kayit> kayitlar) {
        mListe.removeAllViews();
        mBos.setVisibility(kayitlar.isEmpty() ? VISIBLE : GONE);
        String gun = "";
        for (Kayit k : kayitlar) {
            String g = gunAdi(k.an);
            if (!g.equals(gun)) {
                gun = g;
                TextView t = new TextView(getContext());
                ParcaYazi.uygula(t, ParcaYazi.Stil.ALT_BASLIK_KALIN);
                t.setTextColor(LoxyColors.ramp(koyu()).labelSecondary);
                t.setText(g);
                t.setPadding(px(28), px(20), px(28), px(4));
                mListe.addView(t, new LinearLayout.LayoutParams(-1, -2));
            }
            mListe.addView(new Satir(getContext(), k), new LinearLayout.LayoutParams(-1, px(74)));
        }
        sonaGit();
    }

    /** The newest is what one looks for: shown once everything has its place. */
    void sonaGit() {
        mSonda = true;
        requestLayout();
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        if (!mSonda) return;
        mSonda = false;
        mKaydir.scrollTo(0, Math.max(0, mListe.getHeight() - mKaydir.getHeight()));
    }

    /** True when a pull upwards has nothing left to scroll and may close the list. */
    boolean sonda() {
        return !mKaydir.canScrollVertically(1);
    }

    private String gunAdi(long an) {
        Calendar b = Calendar.getInstance();
        Calendar g = Calendar.getInstance();
        g.setTimeInMillis(an);
        if (ayniGun(b, g)) return getContext().getString(R.string.bugun);
        b.add(Calendar.DAY_OF_YEAR, -1);
        if (ayniGun(b, g)) return getContext().getString(R.string.dun);
        boolean buYil = Calendar.getInstance().get(Calendar.YEAR) == g.get(Calendar.YEAR);
        return DateUtils.formatDateTime(getContext(), an, DateUtils.FORMAT_SHOW_DATE
                | (buYil ? DateUtils.FORMAT_NO_YEAR : DateUtils.FORMAT_SHOW_YEAR));
    }

    private static boolean ayniGun(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
                && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }

    private int px(float dp) {
        return Math.round(dp * mDensity);
    }

    /** One calculation: the question small, its answer large; a tap brings the answer back. */
    private final class Satir extends View {
        private final Kayit mKayit;
        private final TextPaint mBoya = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mAlan = new RectF();
        private final LoxySpringValue mBasili;

        Satir(Context c, Kayit k) {
            super(c);
            mKayit = k;
            mBasili = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.SATIR), (v, vel, b) -> invalidate());
            setContentDescription(LoxyHesap.grupla(k.ifade) + " = " + LoxyHesap.grupla(k.sonuc));
            setClickable(true);
            setFocusable(true);
            setOnClickListener(v -> {
                LoxyHaptics.tick(this);
                if (mDinleyici != null) mDinleyici.secildi(mKayit);
            });
        }

        @Override
        protected void onDraw(Canvas c) {
            final LoxyColors.Ramp ramp = LoxyColors.ramp(koyu());
            float b = Math.max(0f, Math.min(1f, mBasili.value()));
            if (b > 0.004f) {
                mAlan.set(px(12), 0, getWidth() - px(12), getHeight());
                mBoya.setColor(ramp.pressed);
                mBoya.setAlpha(Math.round((ramp.pressed >>> 24) * b));
                LoxySquircle.draw(c, mAlan, 26 * mDensity, mBoya);
            }
            float sag = getWidth() - 28 * mDensity;
            float en = getWidth() - 56 * mDensity;
            mBoya.setTextAlign(Paint.Align.RIGHT);
            ParcaYazi.uygula(mBoya, ParcaYazi.Stil.ALT_BASLIK, mDensity);
            mBoya.setColor(ramp.labelSecondary);
            c.drawText(TextUtils.ellipsize(LoxyHesap.okunur(mKayit.ifade), mBoya, en, TextUtils.TruncateAt.START)
                    .toString(), sag, 25 * mDensity, mBoya);
            ParcaYazi.uygula(mBoya, ParcaYazi.Stil.BASLIK1, mDensity);
            mBoya.setTypeface(ParcaYazi.yuz(400));
            mBoya.setColor(ramp.labelPrimary);
            String s = LoxyHesap.grupla(mKayit.sonuc);
            float w = mBoya.measureText(s);
            if (w > en) mBoya.setTextSize(mBoya.getTextSize() * en / w);
            c.drawText(s, sag, 58 * mDensity, mBoya);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    mBasili.animateTo(1f);
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    mBasili.animateTo(0f);
                    break;
                case MotionEvent.ACTION_MOVE: {
                    int s = ViewConfiguration.get(getContext()).getScaledTouchSlop();
                    boolean ust = e.getX() > -s && e.getY() > -s && e.getX() < getWidth() + s
                            && e.getY() < getHeight() + s;
                    mBasili.animateTo(ust ? 1f : 0f);
                    break;
                }
                default:
            }
            return super.onTouchEvent(e);
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            mBasili.stop();
        }

        @Override
        public CharSequence getAccessibilityClassName() {
            return "android.widget.Button";
        }
    }
}
