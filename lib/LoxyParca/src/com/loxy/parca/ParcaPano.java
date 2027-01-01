/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The board ("Pano"): live tiles ({@link ParcaKutu}) on a grid of four columns, each tile one to four columns wide and
 * one or two rows high. The user arranges it: hold a tile (or {@link #duzenle}) and every tile gets a minus badge and
 * a handle at its lower right corner; a held tile follows the finger and the others make room, the handle resizes it
 * between the sizes that tile has, the badge takes it off the board, and {@link #eklemeSayfasi} offers the tiles that
 * are not on it. Everything moves on springs.
 *
 * <p>Which tiles there are, what they show and what they do comes from the {@link Kaynak}; the arrangement is one line
 * of text ({@link #duzen()}: {@code "baglanti:4x1 loxyui:2x2 pil:2x1"}) the host keeps.
 *
 * <pre>
 *   ParcaPano p = new ParcaPano(c, kaynak);
 *   p.duzen(saved);           // null = the source's own arrangement
 * </pre>
 */
public class ParcaPano extends ViewGroup {

    /** One kind of tile: its name on the "add" page and the sizes it can have ({columns, rows}, first = usual). */
    public static final class Tur {
        final String kimlik;
        final String ad;
        final String aciklama;
        final int sembol;
        final int[] renk;
        final int[][] boylar;

        public Tur(String kimlik, String ad, String aciklama, int sembol, int[] renk, int[]... boylar) {
            this.kimlik = kimlik;
            this.ad = ad;
            this.aciklama = aciklama;
            this.sembol = sembol;
            this.renk = renk;
            this.boylar = boylar;
        }
    }

    public interface Kaynak {
        /** Every tile there is, in the order the "add" page lists them. */
        List<Tur> turler();

        /** The arrangement before the user changes anything. */
        String ilkDuzen();

        /** Builds the tile [kimlik] at this size, with the phone's real values. */
        ParcaKutu kur(Context c, String kimlik, int en, int boy, boolean koyu);

        /** The user changed the arrangement: keep it. */
        default void duzenDegisti(ParcaPano p, String duzen) {
        }

        /** Arranging began or ended. */
        default void duzenlemeDegisti(ParcaPano p, boolean acik) {
        }
    }

    static final int SUTUN = 4;
    private static final float SATIR_BOYU = 100f;
    static final float ARA = 10f;
    private static final float YAN = 16f;

    /** A tile and where it is now (springs) and is heading ([hedef]). */
    private final class Yer {
        final Tur tur;
        int en;
        int boy;
        ParcaKutu kutu;
        final RectF hedef = new RectF();
        final LoxySpringValue x = yay(ParcaYay.APPLE_SNAPPY);
        final LoxySpringValue y = yay(ParcaYay.APPLE_SNAPPY);
        final LoxySpringValue w = yay(ParcaYay.APPLE_SNAPPY);
        final LoxySpringValue h = yay(ParcaYay.APPLE_SNAPPY);
        /** 0 gone .. 1 there. */
        final LoxySpringValue varlik;
        /** 0 lying .. 1 held. */
        final LoxySpringValue kalkis = yay(ParcaYay.APPLE_BOUNCY);
        boolean gidiyor;

        Yer(Tur t, int en, int boy) {
            tur = t;
            this.en = en;
            this.boy = boy;
            varlik = new LoxySpringValue(1f, ParcaYay.uygun(getContext(), ParcaYay.APPLE_SNAPPY), (v, hz, s) -> {
                uygula(this);
                if (s && gidiyor) kaldir(this);
            });
        }

        private LoxySpringValue yay(float[] k) {
            return new LoxySpringValue(0f, ParcaYay.uygun(getContext(), k), (v, hz, s) -> uygula(this));
        }

        void otur(boolean hemen) {
            if (hemen) {
                x.snapTo(hedef.left);
                y.snapTo(hedef.top);
                w.snapTo(hedef.width());
                h.snapTo(hedef.height());
            } else {
                x.animateTo(hedef.left);
                y.animateTo(hedef.top);
                w.animateTo(hedef.width());
                h.animateTo(hedef.height());
            }
        }
    }

    private final float d;
    private final int mSlop;
    private final Kaynak mKaynak;
    private final List<Yer> mYerler = new ArrayList<>();
    /** Tiles on their way out (drawn until they are gone, no longer part of the arrangement). */
    private final List<Yer> mGidenler = new ArrayList<>();
    private final LoxySpringValue mDuzenK;
    private final LoxySpringValue mYukseklik;
    private final DuzenIsareti mIsaret;
    private final Rect mGorunen = new Rect();
    private Boolean mKoyu;
    private boolean mDuzenle;
    private int mSatir = 1;
    private int mSonEn = -1;
    /** Inside a measure or layout pass: the height is being set there, not asked for again. */
    private boolean mYerlesiyor;

    // the finger while arranging
    private Yer mDokunulan;
    private int mIs;
    private float mBasX;
    private float mBasY;
    private float mSonHamY;
    private float mTutX;
    private float mTutY;
    private float mTutW;
    private float mTutH;
    private final Runnable mTutma = this::tut;
    private LinearLayout mEkle;
    private Runnable mBitince;

    private static final int IS_YOK = 0;
    private static final int IS_BEKLE = 1;
    private static final int IS_TASI = 2;
    private static final int IS_BOY = 3;
    private static final int IS_SIL = 4;

    public ParcaPano(Context c, Kaynak kaynak) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        mIsaret = new DuzenIsareti(d);
        mSlop = ViewConfiguration.get(c).getScaledTouchSlop();
        mKaynak = kaynak;
        mDuzenK = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_BOUNCY), (v, h, s) -> {
            for (Yer y : mYerler) uygula(y);
            invalidate();
        });
        mYukseklik = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SNAPPY), (v, h, s) -> {
            if (!mYerlesiyor) requestLayout();
        });
        setClipChildren(false);
        setClipToPadding(false);
        setChildrenDrawingOrderEnabled(true);
        setMotionEventSplittingEnabled(false);
        kur(null);
    }

    // ------------------------------------------------------------------ API

    /** Puts up a kept arrangement; null or nothing readable = the source's own. */
    public ParcaPano duzen(String metin) {
        kur(metin);
        return this;
    }

    /** The arrangement as text. */
    public String duzen() {
        StringBuilder b = new StringBuilder();
        for (Yer y : mYerler) {
            if (b.length() > 0) b.append(' ');
            b.append(y.tur.kimlik).append(':').append(y.en).append('x').append(y.boy);
        }
        return b.toString();
    }

    public ParcaPano koyu(Boolean k) {
        mKoyu = k;
        yenidenKur();
        return this;
    }

    /** Builds every tile again (theme, language, or a value no tile can follow by itself). */
    public void yenidenKur() {
        for (Yer y : mYerler) kutuKur(y);
        ekleYenile();
    }

    /** The tile [kimlik] on the board, or null. */
    public ParcaKutu kutu(String kimlik) {
        for (Yer y : mYerler) if (y.tur.kimlik.equals(kimlik)) return y.kutu;
        return null;
    }

    public boolean duzenleniyor() {
        return mDuzenle;
    }

    /** Begins or ends arranging. */
    public void duzenle(boolean acik) {
        if (acik == mDuzenle) return;
        birak();
        mDuzenle = acik;
        mDuzenK.animateTo(acik ? 1f : 0f);
        if (acik) performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        mKaynak.duzenlemeDegisti(this, acik);
    }

    /** Puts the source's own arrangement back. */
    public void ilkHali() {
        kur(mKaynak.ilkDuzen());
        degisti();
    }

    /**
     * The page that offers the tiles not on the board, to put in a {@link ParcaAltSayfa}: a title with "Bitti"
     * ([bitince]) and the tiles, two in a row. It keeps itself up to date.
     */
    public View eklemeSayfasi(Runnable bitince) {
        mBitince = bitince;
        mEkle = new LinearLayout(getContext());
        mEkle.setOrientation(LinearLayout.VERTICAL);
        mEkle.setClipChildren(false);
        ekleYenile();
        return mEkle;
    }

    // ------------------------------------------------------------------ building

    private Tur tur(String kimlik) {
        for (Tur t : mKaynak.turler()) if (t.kimlik.equals(kimlik)) return t;
        return null;
    }

    private void kur(String metin) {
        for (Yer y : mYerler) removeView(y.kutu);
        for (Yer y : mGidenler) removeView(y.kutu);
        mYerler.clear();
        mGidenler.clear();
        coz(metin == null || metin.trim().isEmpty() ? mKaynak.ilkDuzen() : metin);
        if (mYerler.isEmpty()) coz(mKaynak.ilkDuzen());
        mSonEn = -1;
        requestLayout();
        ekleYenile();
    }

    private void coz(String metin) {
        for (String p : metin.trim().split("\\s+")) {
            int a = p.indexOf(':');
            if (a <= 0 || p.length() != a + 4) continue;
            Tur t = tur(p.substring(0, a));
            if (t == null || kutu(t.kimlik) != null) continue;
            int en = p.charAt(a + 1) - '0';
            int boy = p.charAt(a + 3) - '0';
            boolean olur = false;
            for (int[] b : t.boylar) olur |= b[0] == en && b[1] == boy;
            Yer y = new Yer(t, olur ? en : t.boylar[0][0], olur ? boy : t.boylar[0][1]);
            mYerler.add(y);
            kutuKur(y);
        }
    }

    private void kutuKur(Yer y) {
        ParcaKutu eski = y.kutu;
        y.kutu = mKaynak.kur(getContext(), y.tur.kimlik, y.en, y.boy, koyu());
        y.kutu.setOnLongClickListener(v -> {
            duzenle(true);
            return true;
        });
        y.kutu.setAccessibilityDelegate(new Erisim(y));
        if (eski != null) removeView(eski);
        addView(y.kutu);
        uygula(y);
    }

    private void ekleYenile() {
        if (mEkle == null) return;
        Context c = getContext();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu());
        mEkle.removeAllViews();
        LinearLayout ust = new LinearLayout(c);
        ust.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView ad = ParcaYazi.uygula(new TextView(c), ParcaYazi.Stil.BASLIK2);
        ad.setText("Kutu ekle");
        ad.setTextColor(ramp.labelPrimary);
        ust.addView(ad, new LinearLayout.LayoutParams(0, -2, 1f));
        ParcaDugme bitti = new ParcaDugme(c).tur(ParcaDugme.Tur.BIRINCIL).boy(ParcaDugme.Boy.KUCUK).yazi("Bitti")
                .koyu(koyu());
        bitti.setOnClickListener(v -> {
            if (mBitince != null) mBitince.run();
        });
        ust.addView(bitti, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams up = new LinearLayout.LayoutParams(-1, -2);
        up.setMargins(dp(22), dp(26), dp(16), dp(14));
        mEkle.addView(ust, up);

        GridLayout g = new GridLayout(c);
        g.setColumnCount(2);
        g.setClipChildren(false);
        int n = 0;
        for (Tur t : mKaynak.turler()) {
            if (kutu(t.kimlik) != null) continue;
            ParcaKutu k = new ParcaKutu(c).koyu(mKoyu).baslik(t.sembol, t.renk, t.ad).durum(t.aciklama)
                    .govde(ramp.fill);
            k.setOnClickListener(v -> ekle(t.kimlik));
            GridLayout.LayoutParams p = new GridLayout.LayoutParams(GridLayout.spec(n / 2),
                    GridLayout.spec(n % 2, 1f));
            p.width = 0;
            p.height = dp(62);
            p.setMargins(dp(5), dp(5), dp(5), dp(5));
            g.addView(k, p);
            n++;
        }
        // one left over keeps half the width
        if (n % 2 == 1) {
            GridLayout.LayoutParams p = new GridLayout.LayoutParams(GridLayout.spec(n / 2), GridLayout.spec(1, 1f));
            p.width = 0;
            p.height = 0;
            g.addView(new View(c), p);
        }
        if (n == 0) {
            TextView hepsi = ParcaYazi.uygula(new TextView(c), ParcaYazi.Stil.ALT_BASLIK);
            hepsi.setText("Bütün kutular panoda.");
            hepsi.setTextColor(ramp.labelSecondary);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
            p.setMargins(dp(22), dp(4), dp(22), dp(22));
            mEkle.addView(hepsi, p);
            return;
        }
        ScrollView s = new ScrollView(c);
        s.setVerticalScrollBarEnabled(false);
        s.setClipToPadding(false);
        s.setPadding(dp(11), 0, dp(11), dp(22));
        s.addView(g, new ScrollView.LayoutParams(-1, -2));
        mEkle.addView(s, new LinearLayout.LayoutParams(-1, 0, 1f));
    }

    private int dp(float v) {
        return Math.round(v * d);
    }

    private boolean koyu() {
        if (mKoyu != null) return mKoyu;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    // ------------------------------------------------------------------ changing the arrangement

    /** Puts the tile [kimlik] at the end of the board. */
    public void ekle(String kimlik) {
        Tur t = tur(kimlik);
        if (t == null || kutu(kimlik) != null) return;
        Yer y = new Yer(t, t.boylar[0][0], t.boylar[0][1]);
        y.varlik.snapTo(0f);
        mYerler.add(y);
        kutuKur(y);
        diz(false);
        y.otur(true);
        y.varlik.animateTo(1f);
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        degisti();
        ekleYenile();
    }

    private void cikar(Yer y) {
        // the last tile stays: a board with nothing on it could not be arranged any more
        if (mYerler.size() < 2 || !mYerler.remove(y)) return;
        mGidenler.add(y);
        y.gidiyor = true;
        y.varlik.animateTo(0f);
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        diz(false);
        degisti();
        ekleYenile();
    }

    private void kaldir(Yer y) {
        mGidenler.remove(y);
        // not from inside the frame that is laying the board out
        post(() -> removeView(y.kutu));
    }

    private void boyutla(Yer y, int en, int boy) {
        if (y.en == en && y.boy == boy) return;
        y.en = en;
        y.boy = boy;
        kutuKur(y);
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        diz(false);
    }

    private void degisti() {
        mKaynak.duzenDegisti(this, duzen());
    }

    // ------------------------------------------------------------------ the grid

    private float hucre() {
        return (getWidth() > 0 ? getWidth() - 2 * YAN * d - (SUTUN - 1) * ARA * d : 0f) / SUTUN;
    }

    /** Where each tile goes: in order, each one into the first gap it fits. Returns the number of rows. */
    private int yerlestir(List<Yer> l, float hucre, List<RectF> cikis) {
        List<boolean[]> dolu = new ArrayList<>();
        int son = 0;
        for (Yer y : l) {
            boolean oldu = false;
            for (int s = 0; !oldu; s++) {
                for (int k = 0; k + y.en <= SUTUN && !oldu; k++) {
                    boolean bos = true;
                    for (int i = 0; i < y.boy && bos; i++) {
                        while (dolu.size() <= s + i) dolu.add(new boolean[SUTUN]);
                        for (int j = 0; j < y.en && bos; j++) bos = !dolu.get(s + i)[k + j];
                    }
                    if (!bos) continue;
                    for (int i = 0; i < y.boy; i++) Arrays.fill(dolu.get(s + i), k, k + y.en, true);
                    float x = YAN * d + k * (hucre + ARA * d);
                    float t = s * (SATIR_BOYU + ARA) * d;
                    cikis.add(new RectF(x, t, x + y.en * hucre + (y.en - 1) * ARA * d,
                            t + (y.boy * SATIR_BOYU + (y.boy - 1) * ARA) * d));
                    son = Math.max(son, s + y.boy);
                    oldu = true;
                }
            }
        }
        return son;
    }

    private void diz(boolean hemen) {
        float hc = hucre();
        if (hc <= 0) return;
        List<RectF> r = new ArrayList<>();
        mSatir = yerlestir(mYerler, hc, r);
        boolean r2l = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        for (int i = 0; i < mYerler.size(); i++) {
            Yer y = mYerler.get(i);
            RectF h = r.get(i);
            if (r2l) h.offsetTo(getWidth() - h.right, h.top);
            y.hedef.set(h);
            if (y == mDokunulan && (mIs == IS_TASI || mIs == IS_BOY)) {
                // the finger has it; only what the finger does not decide moves
                if (mIs == IS_BOY) {
                    y.x.animateTo(h.left);
                    y.y.animateTo(h.top);
                } else {
                    y.w.animateTo(h.width());
                    y.h.animateTo(h.height());
                }
                continue;
            }
            y.otur(hemen);
        }
        float boy = (mSatir * SATIR_BOYU + Math.max(0, mSatir - 1) * ARA) * d;
        if (hemen) mYukseklik.snapTo(boy);
        else mYukseklik.animateTo(boy);
    }

    /** The tile where its springs are now. */
    private void uygula(Yer y) {
        ParcaKutu k = y.kutu;
        if (k == null) return;
        int w = Math.max(1, Math.round(y.w.value()));
        int h = Math.max(1, Math.round(y.h.value()));
        if (k.getWidth() != w || k.getHeight() != h || k.isLayoutRequested()) {
            k.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
            k.layout(0, 0, w, h);
        }
        k.setTranslationX(y.x.value());
        k.setTranslationY(y.y.value());
        float v = Math.max(0f, y.varlik.value());
        // while arranging every tile draws in by the same 4 dp a side, whatever its width: the edges stay in line
        float ic = 8f * d / Math.max(1f, y.w.value()) * mDuzenK.value();
        k.disOlcek((0.6f + 0.4f * v) * (1f - Math.max(0f, Math.min(0.1f, ic))) * (1f + 0.05f * y.kalkis.value()));
        k.setAlpha(Math.min(1f, v * 1.4f));
        invalidate();
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        if (w != mSonEn) {
            // rows do not depend on the width, so the height is known before the first layout
            mSatir = yerlestir(mYerler, 1f, new ArrayList<>());
            mYerlesiyor = true;
            mYukseklik.snapTo((mSatir * SATIR_BOYU + Math.max(0, mSatir - 1) * ARA) * d);
            mYerlesiyor = false;
        }
        setMeasuredDimension(w, Math.round(mYukseklik.value()));
    }

    @Override
    protected void onLayout(boolean degisti, int l, int t, int r, int b) {
        if (r - l != mSonEn) {
            mSonEn = r - l;
            mYerlesiyor = true;
            diz(true);
            mYerlesiyor = false;
        }
        for (Yer y : mYerler) uygula(y);
        for (Yer y : mGidenler) uygula(y);
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected int getChildDrawingOrder(int n, int i) {
        // the tile under the finger is drawn last, over the others
        int t = mDokunulan == null ? -1 : indexOfChild(mDokunulan.kutu);
        if (t < 0) return i;
        if (i == n - 1) return t;
        return i >= t ? i + 1 : i;
    }

    @Override
    protected boolean drawChild(Canvas c, View v, long zaman) {
        boolean r = super.drawChild(c, v, zaman);
        float k = Math.max(0f, mDuzenK.value());
        if (k < 0.01f) return r;
        for (Yer y : mYerler) if (y.kutu == v) isaretler(c, y, k * Math.min(1f, Math.max(0f, y.varlik.value())));
        return r;
    }

    /** The minus badge on the upper left corner and the handle around the lower right one. */
    private void isaretler(Canvas c, Yer y, float k) {
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        float s = y.kutu.getScaleX();
        float w = y.w.value() * s;
        float h = y.h.value() * s;
        float x = y.x.value() + (y.w.value() - w) / 2f;
        float t = y.y.value() + (y.h.value() - h) / 2f;
        mIsaret.rozet(c, x + DuzenIsareti.ROZET_ICTE * d, t + DuzenIsareti.ROZET_ICTE * d, koyu, k);
        if (y.tur.boylar.length < 2) return;
        mIsaret.tutamak(c, x + w, t + h, ParcaKutu.KOSE * d * s,
                LoxyColors.mix(ramp.cell, ramp.labelPrimary, 0.55f), k);
    }

    // ------------------------------------------------------------------ the finger while arranging

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        return mDuzenle;
    }

    private Yer altinda(float x, float y) {
        for (int i = mYerler.size() - 1; i >= 0; i--) {
            Yer k = mYerler.get(i);
            if (x > k.x.value() - 10 * d && x < k.x.value() + k.w.value() + 6 * d && y > k.y.value() - 10 * d
                    && y < k.y.value() + k.h.value() + 6 * d) return k;
        }
        return null;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!mDuzenle) return false;
        float x = e.getX();
        float y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                Yer k = altinda(x, y);
                if (k == null) return false;
                mDokunulan = k;
                mBasX = x;
                mBasY = y;
                mSonHamY = e.getRawY();
                mTutX = k.x.value();
                mTutY = k.y.value();
                mTutW = k.w.value();
                mTutH = k.h.value();
                if (x < mTutX + 26 * d && y < mTutY + 26 * d) {
                    mIs = IS_SIL;
                } else if (k.tur.boylar.length > 1 && x > mTutX + mTutW - 34 * d && y > mTutY + mTutH - 34 * d) {
                    mIs = IS_BOY;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                } else {
                    // held for a moment it is lifted; a swipe before that scrolls the page
                    mIs = IS_BEKLE;
                    postDelayed(mTutma, 140);
                }
                return true;
            }
            case MotionEvent.ACTION_MOVE:
                mSonHamY = e.getRawY();
                if (mIs == IS_BEKLE && Math.hypot(x - mBasX, y - mBasY) > mSlop) {
                    removeCallbacks(mTutma);
                    if (Math.abs(x - mBasX) > Math.abs(y - mBasY)) tut();
                } else if (mIs == IS_TASI) {
                    tasi(x, y);
                } else if (mIs == IS_BOY) {
                    boyuCek(x, y);
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (mIs == IS_SIL && x < mTutX + 34 * d && y < mTutY + 34 * d) {
                    Yer k = mDokunulan;
                    birak();
                    cikar(k);
                } else {
                    birak();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                birak();
                return true;
            default:
                return true;
        }
    }

    private void tut() {
        if (mDokunulan == null || mIs != IS_BEKLE) return;
        mIs = IS_TASI;
        getParent().requestDisallowInterceptTouchEvent(true);
        mDokunulan.kalkis.animateTo(1f);
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        postOnAnimation(mKaydir);
    }

    private void tasi(float x, float y) {
        Yer k = mDokunulan;
        k.x.snapTo(mTutX + x - mBasX);
        k.y.snapTo(mTutY + y - mBasY);
        uygula(k);
        // the place whose target is nearest to where the tile is now, with a little stickiness for the present one
        float cx = k.x.value() + k.w.value() / 2f;
        float cy = k.y.value() + k.h.value() / 2f;
        int simdi = mYerler.indexOf(k);
        List<Yer> l = new ArrayList<>(mYerler);
        l.remove(k);
        int iyi = simdi;
        float enYakin = Float.MAX_VALUE;
        List<RectF> r = new ArrayList<>();
        for (int i = 0; i <= l.size(); i++) {
            List<Yer> dene = new ArrayList<>(l);
            dene.add(i, k);
            r.clear();
            yerlestir(dene, hucre(), r);
            RectF h = r.get(i);
            float hx = getLayoutDirection() == LAYOUT_DIRECTION_RTL ? getWidth() - h.centerX() : h.centerX();
            float uzak = (float) Math.hypot(hx - cx, h.centerY() - cy);
            if (i == simdi) uzak -= 18 * d;
            if (uzak < enYakin - 0.5f) {
                enYakin = uzak;
                iyi = i;
            }
        }
        if (iyi == simdi) return;
        mYerler.remove(k);
        mYerler.add(iyi, k);
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        diz(false);
    }

    private void boyuCek(float x, float y) {
        Yer k = mDokunulan;
        float hc = hucre();
        float enAz = Float.MAX_VALUE;
        float enCok = 0f;
        float boyAz = Float.MAX_VALUE;
        float boyCok = 0f;
        int[] iyi = null;
        float enYakin = Float.MAX_VALUE;
        float w = mTutW + (x - mBasX);
        float h = mTutH + (y - mBasY);
        for (int[] b : k.tur.boylar) {
            float bw = b[0] * hc + (b[0] - 1) * ARA * d;
            float bh = (b[1] * SATIR_BOYU + (b[1] - 1) * ARA) * d;
            enAz = Math.min(enAz, bw);
            enCok = Math.max(enCok, bw);
            boyAz = Math.min(boyAz, bh);
            boyCok = Math.max(boyCok, bh);
            float uzak = (float) Math.hypot(w - bw, h - bh);
            if (uzak < enYakin) {
                enYakin = uzak;
                iyi = b;
            }
        }
        // past the smallest and the largest size the corner still gives a little
        k.w.snapTo(esnek(w, enAz, enCok));
        k.h.snapTo(esnek(h, boyAz, boyCok));
        uygula(k);
        if (iyi != null) boyutla(k, iyi[0], iyi[1]);
    }

    private float esnek(float v, float az, float cok) {
        if (v < az) return az - (az - v) / (1f + (az - v) / (24 * d));
        if (v > cok) return cok + (v - cok) / (1f + (v - cok) / (24 * d));
        return v;
    }

    private void birak() {
        removeCallbacks(mTutma);
        removeCallbacks(mKaydir);
        Yer k = mDokunulan;
        int is = mIs;
        mIs = IS_YOK;
        if (k == null) return;
        k.kalkis.animateTo(0f);
        if (is == IS_TASI || is == IS_BOY) {
            k.otur(false);
            degisti();
        }
        mDokunulan = null;
        invalidate();
    }

    /** While a tile is held near the edge of what is visible, the page scrolls under it. */
    private final Runnable mKaydir = new Runnable() {
        @Override
        public void run() {
            if (mIs != IS_TASI) return;
            ScrollView s = null;
            for (ViewParent p = getParent(); p instanceof View && s == null; p = p.getParent()) {
                if (p instanceof ScrollView) s = (ScrollView) p;
            }
            if (s != null && s.getGlobalVisibleRect(mGorunen)) {
                float pay = 90 * d;
                float ust = mGorunen.top + pay - mSonHamY;
                float alt = mSonHamY - (mGorunen.bottom - pay);
                float hiz = ust > 0 ? -Math.min(1f, ust / pay) : alt > 0 ? Math.min(1f, alt / pay) : 0f;
                int once = s.getScrollY();
                if (hiz != 0f) s.scrollBy(0, Math.round(hiz * 9 * d));
                int kaydi = s.getScrollY() - once;
                // the finger stands still on the glass, so in the board it moved by as much
                if (kaydi != 0) {
                    tasi(mDokunulan.x.value() - mTutX + mBasX, mDokunulan.y.value() - mTutY + mBasY + kaydi);
                }
            }
            postOnAnimation(this);
        }
    };

    // ------------------------------------------------------------------ without a finger on the glass (TalkBack)

    private static final int E_DUZENLE = View.generateViewId();
    private static final int E_ONCE = View.generateViewId();
    private static final int E_SONRA = View.generateViewId();
    private static final int E_BOY = View.generateViewId();
    private static final int E_SIL = View.generateViewId();

    private final class Erisim extends View.AccessibilityDelegate {
        private final Yer mYer;

        Erisim(Yer y) {
            mYer = y;
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(View v, AccessibilityNodeInfo i) {
            super.onInitializeAccessibilityNodeInfo(v, i);
            if (!mDuzenle) {
                i.addAction(new AccessibilityNodeInfo.AccessibilityAction(E_DUZENLE, "Kutuları düzenle"));
                return;
            }
            int n = mYerler.indexOf(mYer);
            if (n > 0) i.addAction(new AccessibilityNodeInfo.AccessibilityAction(E_ONCE, "Öne al"));
            if (n >= 0 && n < mYerler.size() - 1) {
                i.addAction(new AccessibilityNodeInfo.AccessibilityAction(E_SONRA, "Geriye al"));
            }
            if (mYer.tur.boylar.length > 1) {
                i.addAction(new AccessibilityNodeInfo.AccessibilityAction(E_BOY, "Boyunu değiştir"));
            }
            i.addAction(new AccessibilityNodeInfo.AccessibilityAction(E_SIL, "Panodan kaldır"));
        }

        @Override
        public boolean performAccessibilityAction(View v, int eylem, Bundle b) {
            int n = mYerler.indexOf(mYer);
            if (eylem == E_DUZENLE) {
                duzenle(true);
                return true;
            }
            if (n < 0 || !mDuzenle) return super.performAccessibilityAction(v, eylem, b);
            if (eylem == E_ONCE || eylem == E_SONRA) {
                int y = n + (eylem == E_ONCE ? -1 : 1);
                if (y < 0 || y >= mYerler.size()) return false;
                mYerler.remove(mYer);
                mYerler.add(y, mYer);
                diz(false);
                degisti();
                return true;
            }
            if (eylem == E_BOY) {
                int[][] l = mYer.tur.boylar;
                for (int i = 0; i < l.length; i++) {
                    if (l[i][0] != mYer.en || l[i][1] != mYer.boy) continue;
                    int[] s = l[(i + 1) % l.length];
                    boyutla(mYer, s[0], s[1]);
                    degisti();
                    return true;
                }
                return false;
            }
            if (eylem == E_SIL) {
                cikar(mYer);
                return true;
            }
            return super.performAccessibilityAction(v, eylem, b);
        }
    }

    @Override
    public boolean shouldDelayChildPressedState() {
        return true;
    }

    /** Only for tests: the text of the tiles, in order. */
    @Override
    public String toString() {
        List<String> l = new ArrayList<>();
        for (Yer y : mYerler) l.add(TextUtils.isEmpty(y.kutu.getContentDescription()) ? y.tur.kimlik
                : y.kutu.getContentDescription().toString());
        return TextUtils.join(" | ", l);
    }
}
