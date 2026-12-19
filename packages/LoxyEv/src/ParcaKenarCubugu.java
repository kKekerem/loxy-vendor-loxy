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
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

import java.util.ArrayList;
import java.util.List;

/**
 * Sidebar (item 159.4, "Kenar çubuğu (geniş ekran ve yatay mod)"): the leading column of a wide layout — sections
 * with a header that folds, rows with a symbol, a title and a count; the selected row in an accent capsule.
 *
 * <p>The selection capsule slides between rows on the selection spring and swells a little on the way, like the tab
 * bar's; a section's header folds its rows away (the chevron turns, the rows below slide up on a spring). With
 * {@link #setLiquidGlass} the column is THE glass; without it, the grouped background. Each row is its own
 * accessibility node.
 */
public class ParcaKenarCubugu extends View implements CamliParca {

    public interface Dinleyici {
        void secildi(ParcaKenarCubugu k, Satir s);
    }

    /** One row. */
    public static final class Satir {
        public final String ad;
        public final int sembol;
        public final int[] renk;
        public int sayi;
        final RectF kutu = new RectF();
        ParcaSembol cizim;
        Bolum bolum;

        public Satir(String ad, int sembol, int[] renk) {
            this.ad = ad;
            this.sembol = sembol;
            this.renk = renk;
        }
    }

    /** A section: a header and its rows. */
    public static final class Bolum {
        public final String baslik;
        final List<Satir> satirlar = new ArrayList<>();
        final RectF kutu = new RectF();
        LoxySpringValue acik;

        public Bolum(String baslik) {
            this.baslik = baslik;
        }

        public Bolum satir(Satir s) {
            s.bolum = this;
            satirlar.add(s);
            return this;
        }
    }

    private static final float SATIR_DP = 44f;
    private static final float BASLIK_DP = 38f;

    private final float d;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mAd;
    private final TextPaint mSayi;
    private final TextPaint mBaslik;
    private final RectF mR = new RectF();
    private final List<Bolum> mBolumler = new ArrayList<>();
    private final LoxySpringValue mSecY;
    private final LoxySpringValue mSisme;
    private final ParcaSembol mOk = ParcaSembol.of(ParcaSembol.SAG, ParcaSembol.Agirlik.YARI_KALIN);
    private Satir mSecili;
    private Satir mBasilan;
    private Bolum mBasilanBolum;
    private Boolean mKoyu;
    private Dinleyici mDinleyici;
    /** The capsule is travelling to a new row (else it sits on the selected row wherever that row moves). */
    private boolean mSecimYolda;

    public ParcaKenarCubugu(Context c) {
        this(c, null);
    }

    public ParcaKenarCubugu(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        mAd = ParcaYazi.boya(ParcaYazi.Stil.GOVDE, d);
        mSayi = ParcaYazi.boya(ParcaYazi.Stil.GOVDE, d);
        mSayi.setTextAlign(Paint.Align.RIGHT);
        mBaslik = ParcaYazi.boya(ParcaYazi.Stil.BASLIK3, d);
        mSisme = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.SISME), (v, h, s) -> invalidate());
        mSecY = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.SECIM), (v, h, s) -> {
            if (s) {
                mSisme.animateTo(0f);
                mSecimYolda = false;
            }
            invalidate();
        });
        mOk.setCallback(this);
        setClickable(true);
        setFocusable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        // Apple's functional layer is glass by default (Anayasa Madde 71, LOXY_SIVI_CAM_YERLERI D1)
        ParcaCam.varsayilan(this, () -> true);
    }

    // ------------------------------------------------------------------ API

    public ParcaKenarCubugu bolum(Bolum b) {
        b.acik = new LoxySpringValue(1f, ParcaYay.uygun(getContext(), ParcaYay.APPLE_SMOOTH), (v, h, s) -> {
            duzenle();
            invalidate();
        });
        for (Satir s : b.satirlar) {
            s.cizim = ParcaSembol.of(s.sembol, ParcaSembol.Agirlik.ORTA);
            s.cizim.setCallback(this);
        }
        mBolumler.add(b);
        if (mSecili == null && !b.satirlar.isEmpty()) mSecili = b.satirlar.get(0);
        requestLayout();
        duzenle();
        return this;
    }

    public ParcaKenarCubugu sec(Satir s, boolean kullanici) {
        if (s == null || s == mSecili) return this;
        mSecili = s;
        if (isLaidOut()) {
            mSecimYolda = true;
            mSecY.animateTo(s.kutu.centerY());
            if (kullanici) mSisme.animateTo(1f);
        } else {
            mSecY.snapTo(s.kutu.centerY());
        }
        if (kullanici) {
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            s.cizim.oynat(this);
        }
        if (mDinleyici != null) mDinleyici.secildi(this, s);
        sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_SELECTED);
        invalidate();
        return this;
    }

    public Satir secili() {
        return mSecili;
    }

    /** Updates a row's count (0 hides it). */
    public void sayi(Satir s, int n) {
        s.sayi = n;
        invalidate();
    }

    public ParcaKenarCubugu dinleyici(Dinleyici l) {
        mDinleyici = l;
        return this;
    }

    public ParcaKenarCubugu koyu(Boolean k) {
        mKoyu = k;
        invalidate();
        return this;
    }

    private boolean koyu() {
        if (mKoyu != null) return mKoyu;
        int m = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return m == Configuration.UI_MODE_NIGHT_YES;
    }

    // ------------------------------------------------------------------ layout

    private void duzenle() {
        float x0 = getPaddingLeft() + 10 * d;
        float x1 = getWidth() - getPaddingRight() - 10 * d;
        float y = getPaddingTop() + 8 * d;
        for (Bolum b : mBolumler) {
            b.kutu.set(x0, y, x1, y + BASLIK_DP * d);
            y += BASLIK_DP * d;
            float a = b.acik == null ? 1f : Math.max(0f, Math.min(1f, b.acik.value()));
            for (Satir s : b.satirlar) {
                s.kutu.set(x0, y, x1, y + SATIR_DP * d);
                y += SATIR_DP * d * a;
            }
            y += 8 * d;
        }
        if (mSecili != null && !mSecimYolda) mSecY.snapTo(mSecili.kutu.centerY());
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        float h = getPaddingTop() + getPaddingBottom() + 16 * d;
        for (Bolum b : mBolumler) h += BASLIK_DP * d + b.satirlar.size() * SATIR_DP * d + 8 * d;
        int w = resolveSize(Math.round(300 * d), wSpec);
        setMeasuredDimension(w, resolveSize(Math.round(h), hSpec));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        duzenle();
    }

    @Override
    protected boolean verifyDrawable(android.graphics.drawable.Drawable who) {
        if (who == mOk) return true;
        for (Bolum b : mBolumler) for (Satir s : b.satirlar) if (s.cizim == who) return true;
        return super.verifyDrawable(who);
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void onDraw(Canvas c) {
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        boolean cam = ParcaCam.camli(this);
        if (!cam) {
            mBoya.setColor(ramp.groupedBackground);
            mR.set(0, 0, getWidth(), getHeight());
            LoxySquircle.draw(c, mR, 28 * d, mBoya);
        }
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        // the selection capsule (under the rows, clipped to its section's open height)
        if (mSecili != null && mSecili.bolum.acik.value() > 0.2f) {
            float cy = mSecY.value();
            float sis = mSisme.value() * 3 * d;
            mR.set(mSecili.kutu.left - sis, cy - SATIR_DP * d / 2f + 2 * d - sis * 0.4f, mSecili.kutu.right + sis,
                    cy + SATIR_DP * d / 2f - 2 * d + sis * 0.4f);
            mBoya.setColor(LoxyColors.pick(LoxyColors.BLUE, koyu));
            mBoya.setAlpha(Math.round(255 * Math.min(1f, mSecili.bolum.acik.value())));
            LoxySquircle.draw(c, mR, mR.height() / 2f, mBoya);
        }
        for (Bolum b : mBolumler) {
            // header + chevron
            float a = Math.max(0f, Math.min(1f, b.acik.value()));
            mBaslik.setColor(ramp.labelPrimary);
            mBaslik.setTextAlign(rtl ? Paint.Align.RIGHT : Paint.Align.LEFT);
            float hx = rtl ? b.kutu.right - 8 * d : b.kutu.left + 8 * d;
            c.drawText(b.baslik, hx, ParcaYazi.ortaTaban(mBaslik, b.kutu.centerY()), mBaslik);
            int s = Math.round(13 * d);
            float ox = rtl ? b.kutu.left + 10 * d : b.kutu.right - 10 * d - s;
            mOk.setTint(LoxyColors.pick(LoxyColors.BLUE, koyu));
            mOk.setDonme((rtl ? 180f : 0f) + (rtl ? -90f : 90f) * a);
            mOk.setBounds(Math.round(ox), Math.round(b.kutu.centerY() - s / 2f), Math.round(ox) + s,
                    Math.round(b.kutu.centerY() + s / 2f));
            mOk.draw(c);
            if (a <= 0.01f) continue;
            c.save();
            float ust = b.kutu.bottom;
            float alt = ust + b.satirlar.size() * SATIR_DP * d * a;
            c.clipRect(0, ust, getWidth(), alt);
            for (Satir r : b.satirlar) satirCiz(c, r, koyu, ramp, rtl, a);
            c.restore();
        }
    }

    private void satirCiz(Canvas c, Satir r, boolean koyu, LoxyColors.Ramp ramp, boolean rtl, float a) {
        boolean secili = r == mSecili;
        int alfa = Math.round(255 * a);
        if (r == mBasilan && !secili) {
            mBoya.setColor(ramp.pressed);
            mR.set(r.kutu.left, r.kutu.top + 2 * d, r.kutu.right, r.kutu.bottom - 2 * d);
            LoxySquircle.draw(c, mR, mR.height() / 2f, mBoya);
        }
        int s = Math.round(21 * d);
        float x = rtl ? r.kutu.right - 12 * d - s : r.kutu.left + 12 * d;
        r.cizim.setTint(secili ? 0xFFFFFFFF : LoxyColors.pick(r.renk, koyu));
        r.cizim.setAlpha(alfa);
        r.cizim.setBounds(Math.round(x), Math.round(r.kutu.centerY() - s / 2f), Math.round(x) + s,
                Math.round(r.kutu.centerY() + s / 2f));
        r.cizim.draw(c);
        float tx = rtl ? x - 12 * d : x + s + 12 * d;
        float sagSinir = rtl ? r.kutu.left + 44 * d : r.kutu.right - 44 * d;
        mAd.setColor(secili ? 0xFFFFFFFF : ramp.labelPrimary);
        mAd.setAlpha(alfa);
        mAd.setTextAlign(rtl ? Paint.Align.RIGHT : Paint.Align.LEFT);
        String ad = TextUtils.ellipsize(r.ad, mAd, Math.abs(sagSinir - tx), TextUtils.TruncateAt.END).toString();
        c.drawText(ad, tx, ParcaYazi.ortaTaban(mAd, r.kutu.centerY()), mAd);
        if (r.sayi > 0) {
            mSayi.setColor(secili ? 0xCCFFFFFF : ramp.labelSecondary);
            mSayi.setAlpha(Math.round(alfa * (secili ? 0.8f : 1f)));
            mSayi.setTextAlign(rtl ? Paint.Align.LEFT : Paint.Align.RIGHT);
            float sx = rtl ? r.kutu.left + 14 * d : r.kutu.right - 14 * d;
            c.drawText(r.sayi > 999 ? "999+" : Integer.toString(r.sayi), sx, ParcaYazi.ortaTaban(mSayi,
                    r.kutu.centerY()), mSayi);
        }
    }

    // ------------------------------------------------------------------ touch

    private Satir satirBul(float x, float y) {
        for (Bolum b : mBolumler) {
            if (b.acik.value() < 0.5f) continue;
            for (Satir s : b.satirlar) if (s.kutu.contains(x, y)) return s;
        }
        return null;
    }

    private Bolum baslikBul(float x, float y) {
        for (Bolum b : mBolumler) if (b.kutu.contains(x, y)) return b;
        return null;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX();
        float y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mBasilan = satirBul(x, y);
                mBasilanBolum = mBasilan == null ? baslikBul(x, y) : null;
                invalidate();
                return mBasilan != null || mBasilanBolum != null;
            case MotionEvent.ACTION_UP: {
                Satir s = satirBul(x, y);
                Bolum b = baslikBul(x, y);
                if (s != null && s == mBasilan) sec(s, true);
                else if (b != null && b == mBasilanBolum) katla(b);
                mBasilan = null;
                mBasilanBolum = null;
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                mBasilan = null;
                mBasilanBolum = null;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    /** Folds or unfolds a section. */
    public void katla(Bolum b) {
        boolean ac = b.acik.value() < 0.5f;
        b.acik.animateTo(ac ? 1f : 0f);
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        announceForAccessibility(b.baslik + (ac ? " açıldı" : " kapandı"));
    }

    // ------------------------------------------------------------------ accessibility: a node per row and header

    private final List<Object> mDugumler = new ArrayList<>();

    @Override
    public AccessibilityNodeProvider getAccessibilityNodeProvider() {
        return new AccessibilityNodeProvider() {
            @Override
            public AccessibilityNodeInfo createAccessibilityNodeInfo(int id) {
                if (id == View.NO_ID) {
                    AccessibilityNodeInfo kok = AccessibilityNodeInfo.obtain(ParcaKenarCubugu.this);
                    onInitializeAccessibilityNodeInfo(kok);
                    mDugumler.clear();
                    for (Bolum b : mBolumler) {
                        mDugumler.add(b);
                        if (b.acik.value() > 0.5f) mDugumler.addAll(b.satirlar);
                    }
                    for (int i = 0; i < mDugumler.size(); i++) kok.addChild(ParcaKenarCubugu.this, i);
                    return kok;
                }
                if (id < 0 || id >= mDugumler.size()) return null;
                Object o = mDugumler.get(id);
                AccessibilityNodeInfo n = AccessibilityNodeInfo.obtain(ParcaKenarCubugu.this, id);
                n.setParent(ParcaKenarCubugu.this);
                n.setPackageName(getContext().getPackageName());
                n.setClassName(android.widget.Button.class.getName());
                RectF k = o instanceof Bolum ? ((Bolum) o).kutu : ((Satir) o).kutu;
                android.graphics.Rect r = new android.graphics.Rect(Math.round(k.left), Math.round(k.top),
                        Math.round(k.right), Math.round(k.bottom));
                n.setBoundsInParent(r);
                int[] konum = new int[2];
                getLocationOnScreen(konum);
                r.offset(konum[0], konum[1]);
                n.setBoundsInScreen(r);
                n.setVisibleToUser(true);
                n.setEnabled(true);
                n.setClickable(true);
                n.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);
                if (o instanceof Bolum) {
                    Bolum b = (Bolum) o;
                    n.setHeading(true);
                    n.setText(b.baslik);
                    n.setStateDescription(b.acik.value() > 0.5f ? "açık" : "kapalı");
                } else {
                    Satir s = (Satir) o;
                    n.setText(s.sayi > 0 ? s.ad + ", " + s.sayi : s.ad);
                    n.setSelected(s == mSecili);
                }
                return n;
            }

            @Override
            public boolean performAction(int id, int action, Bundle args) {
                if (id < 0 || id >= mDugumler.size() || action != AccessibilityNodeInfo.ACTION_CLICK) return false;
                Object o = mDugumler.get(id);
                if (o instanceof Bolum) katla((Bolum) o);
                else sec((Satir) o, true);
                return true;
            }
        };
    }

    /** The real glass: a glass part is drawn in its stage's glass layer, not with the content. */
    @Override
    public void draw(android.graphics.Canvas c) {
        if (ParcaCamSahnesi.atla(this, c)) return;
        super.draw(c);
    }
}
