/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.TextPaint;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Avatar (item 159.8, "Avatar: fotoğraf, baş harfler (monogram, gradyan), avatar yığını, durum noktası").
 *
 * <ul>
 *   <li>One person: their photo cropped to a circle, or — with no photo — their initials on a soft two-tone gradient
 *       picked from the name (the same name always gets the same colours, like the system's contacts).</li>
 *   <li>A stack ({@link #yigin}): up to [enFazla] faces overlapping from the start, each cut out of the next by a
 *       ring of the surface colour, and a "+3" circle for the rest.</li>
 *   <li>A status dot at the bottom end (green online, orange away, red busy, or any system colour), ringed.</li>
 * </ul>
 *
 * <p>Pressing shrinks it on a spring; a new photo or name cross-fades on a spring. Everything shown is what the
 * caller passes (a contact's real photo and name).
 */
public class ParcaAvatar extends View {

    /** One face. */
    public static final class Kisi {
        public final String ad;
        public final Bitmap foto;

        public Kisi(String ad, Bitmap foto) {
            this.ad = ad;
            this.foto = foto;
        }
    }

    public enum Durum {
        YOK(null), CEVRIMICI(LoxyColors.GREEN), UZAKTA(LoxyColors.ORANGE), MESGUL(LoxyColors.RED);

        final int[] renk;

        Durum(int[] renk) {
            this.renk = renk;
        }
    }

    /** Gradient pairs for monograms (top, bottom), as on the system's contact cards. */
    private static final int[][][] GRADYAN = {
            {LoxyColors.BLUE, LoxyColors.INDIGO}, {LoxyColors.TEAL, LoxyColors.BLUE},
            {LoxyColors.GREEN, LoxyColors.MINT}, {LoxyColors.ORANGE, LoxyColors.RED},
            {LoxyColors.PINK, LoxyColors.PURPLE}, {LoxyColors.PURPLE, LoxyColors.INDIGO},
            {LoxyColors.YELLOW, LoxyColors.ORANGE}, {LoxyColors.BROWN, LoxyColors.ORANGE}};

    private final float d;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mYazi;
    private final RectF mR = new RectF();
    private final Matrix mM = new Matrix();
    private final List<Kisi> mKisiler = new ArrayList<>();
    private final LoxySpringValue mBasma;
    private final LoxySpringValue mGecis;
    private float mBoyDp = 40f;
    private int mEnFazla = 4;
    private boolean mGri;
    private Durum mDurum = Durum.YOK;
    private int[] mDurumRenk;
    private Integer mZemin;
    private Boolean mKoyu;

    public ParcaAvatar(Context c) {
        this(c, null);
    }

    public ParcaAvatar(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        mYazi = ParcaYazi.boya(ParcaYazi.Stil.GOVDE_KALIN, d);
        mYazi.setTextAlign(Paint.Align.CENTER);
        mBasma = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.BASMA), (v, h, s) -> {
            float k = 1f - 0.08f * v;
            setScaleX(k);
            setScaleY(k);
        });
        mGecis = new LoxySpringValue(1f, ParcaYay.uygun(c, ParcaYay.APPLE_SMOOTH), (v, h, s) -> invalidate());
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    // ------------------------------------------------------------------ API (chainable)

    /** One person (photo may be null: initials). */
    public ParcaAvatar kisi(String ad, Bitmap foto) {
        mKisiler.clear();
        mKisiler.add(new Kisi(ad, foto));
        degisti();
        return this;
    }

    /** Several people, overlapping; more than [enFazla] end in a "+n" circle. */
    public ParcaAvatar yigin(List<Kisi> k, int enFazla) {
        mKisiler.clear();
        if (k != null) mKisiler.addAll(k);
        mEnFazla = Math.max(1, enFazla);
        degisti();
        return this;
    }

    /** Diameter in dp (default 40). */
    public ParcaAvatar boy(float dp) {
        mBoyDp = dp;
        mYazi.setTextSize(dp * 0.4f * d);
        requestLayout();
        invalidate();
        return this;
    }

    public ParcaAvatar durum(Durum s) {
        mDurum = s == null ? Durum.YOK : s;
        mDurumRenk = null;
        erisim();
        invalidate();
        return this;
    }

    /** A status dot in any system colour pair (null removes it). */
    public ParcaAvatar durumRengi(int[] renk) {
        mDurumRenk = renk;
        invalidate();
        return this;
    }

    /** Monogram on plain grey instead of a gradient (the system's "no colour" contact). */
    public ParcaAvatar gri(boolean g) {
        mGri = g;
        invalidate();
        return this;
    }

    /** The colour of what it sits on (for the rings that cut the stack and the dot out); default the background. */
    public ParcaAvatar zemin(int renk) {
        mZemin = renk;
        invalidate();
        return this;
    }

    public ParcaAvatar koyu(Boolean koyu) {
        mKoyu = koyu;
        invalidate();
        return this;
    }

    private void degisti() {
        mGecis.snapTo(0f);
        mGecis.animateTo(1f);
        erisim();
        requestLayout();
        invalidate();
    }

    private void erisim() {
        StringBuilder b = new StringBuilder();
        int n = Math.min(mKisiler.size(), mEnFazla);
        for (int i = 0; i < n; i++) {
            if (b.length() > 0) b.append(", ");
            b.append(mKisiler.get(i).ad);
        }
        if (mKisiler.size() > n) b.append(" ve ").append(mKisiler.size() - n).append(" kişi daha");
        if (mDurum != Durum.YOK) {
            b.append(mDurum == Durum.CEVRIMICI ? ", çevrimiçi" : mDurum == Durum.UZAKTA ? ", uzakta" : ", meşgul");
        }
        setContentDescription(b.toString());
    }

    private boolean koyu() {
        if (mKoyu != null) return mKoyu;
        int m = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return m == Configuration.UI_MODE_NIGHT_YES;
    }

    /** "Ayşe Yılmaz" → "AY", one word → its first letter, nothing → nothing (a person glyph is drawn). */
    public static String basHarfler(String ad) {
        if (ad == null || ad.trim().isEmpty()) return "";
        String[] p = ad.trim().split("\\s+");
        StringBuilder b = new StringBuilder();
        b.appendCodePoint(p[0].codePointAt(0));
        if (p.length > 1) b.appendCodePoint(p[p.length - 1].codePointAt(0));
        return b.toString().toUpperCase(Locale.forLanguageTag("tr"));
    }

    /** The gradient pair a name always gets. */
    static int[][] gradyan(String ad) {
        int h = ad == null ? 0 : Math.abs(ad.trim().toLowerCase(Locale.ROOT).hashCode());
        return GRADYAN[h % GRADYAN.length];
    }

    // ------------------------------------------------------------------ touch

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isClickable()) return super.onTouchEvent(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mBasma.animateTo(1f);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                mBasma.animateTo(0f);
                break;
            default:
                break;
        }
        return super.onTouchEvent(e);
    }

    // ------------------------------------------------------------------ size and drawing

    private int gorunen() {
        int n = mKisiler.size();
        if (n <= mEnFazla) return n;
        return mEnFazla;
    }

    private float bindirme() {
        return mBoyDp * d * 0.32f;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        float boy = mBoyDp * d;
        int n = Math.max(1, gorunen() + (mKisiler.size() > mEnFazla ? 1 : 0));
        float w = boy + (n - 1) * (boy - bindirme());
        setMeasuredDimension(resolveSize(Math.round(w) + getPaddingLeft() + getPaddingRight(), wSpec),
                resolveSize(Math.round(boy) + getPaddingTop() + getPaddingBottom(), hSpec));
    }

    @Override
    protected void onDraw(Canvas c) {
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        int zemin = mZemin != null ? mZemin : ramp.background;
        float boy = mBoyDp * d;
        float r = boy / 2f;
        float halka = Math.max(1.5f * d, boy * 0.05f);
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        int n = gorunen();
        boolean fazla = mKisiler.size() > mEnFazla;
        int toplam = Math.max(1, n + (fazla ? 1 : 0));
        float g = Math.max(0f, Math.min(1f, mGecis.value()));
        float cy = getPaddingTop() + r;
        // drawn last-first so each face sits over the next one (the first is on top)
        for (int i = toplam - 1; i >= 0; i--) {
            float off = i * (boy - bindirme());
            float cx = rtl ? getWidth() - getPaddingRight() - r - off : getPaddingLeft() + r + off;
            if (toplam > 1) {
                mBoya.setShader(null);
                mBoya.setColor(zemin);
                c.drawCircle(cx, cy, r + halka, mBoya);
            }
            float s = 0.85f + 0.15f * g;
            c.save();
            c.scale(s, s, cx, cy);
            if (i < n) yuz(c, mKisiler.get(i), cx, cy, r, koyu, ramp, g);
            else fazlaCiz(c, mKisiler.size() - n, cx, cy, r, koyu, ramp);
            c.restore();
        }
        if (n == 0) yuz(c, new Kisi(null, null), getPaddingLeft() + r, cy, r, koyu, ramp, g);
        // status dot at the bottom end of the first face
        int[] dr = mDurumRenk != null ? mDurumRenk : mDurum.renk;
        if (dr != null) {
            float nr = Math.max(4 * d, boy * 0.14f);
            float a = (float) Math.toRadians(rtl ? 135 : 45);
            float fx = (rtl ? getWidth() - getPaddingRight() - r : getPaddingLeft() + r) + (float) Math.cos(a) * r * 0.86f;
            float fy = cy + (float) Math.sin(a) * r * 0.86f;
            mBoya.setShader(null);
            mBoya.setColor(zemin);
            c.drawCircle(fx, fy, nr + halka, mBoya);
            mBoya.setColor(LoxyColors.pick(dr, koyu));
            c.drawCircle(fx, fy, nr, mBoya);
        }
    }

    /** One face: the photo in a circle, else the initials on the name's gradient (a person glyph with no name). */
    private void yuz(Canvas c, Kisi k, float cx, float cy, float r, boolean koyu, LoxyColors.Ramp ramp, float g) {
        if (k.foto != null) {
            BitmapShader sh = new BitmapShader(k.foto, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            float olcek = Math.max(2 * r / k.foto.getWidth(), 2 * r / k.foto.getHeight());
            mM.setScale(olcek, olcek);
            mM.postTranslate(cx - k.foto.getWidth() * olcek / 2f, cy - k.foto.getHeight() * olcek / 2f);
            sh.setLocalMatrix(mM);
            mBoya.setShader(sh);
            mBoya.setAlpha(Math.round(255 * Math.min(1f, g * 1.3f)));
            c.drawCircle(cx, cy, r, mBoya);
            mBoya.setShader(null);
            mBoya.setAlpha(255);
            return;
        }
        String h = basHarfler(k.ad);
        if (mGri || h.isEmpty()) {
            int ust = koyu ? 0xFF8E8E93 : 0xFFA5A5AB;
            int alt = koyu ? 0xFF636366 : 0xFF86868B;
            mBoya.setShader(new LinearGradient(cx, cy - r, cx, cy + r, ust, alt, Shader.TileMode.CLAMP));
        } else {
            int[][] gp = gradyan(k.ad);
            int ust = LoxyColors.mix(LoxyColors.pick(gp[0], koyu), 0xFFFFFFFF, 0.12f);
            int alt = LoxyColors.pick(gp[1], koyu);
            mBoya.setShader(new LinearGradient(cx, cy - r, cx, cy + r, ust, alt, Shader.TileMode.CLAMP));
        }
        c.drawCircle(cx, cy, r, mBoya);
        mBoya.setShader(null);
        if (h.isEmpty()) {
            // a person: head and shoulders in white, clipped to the circle
            mBoya.setColor(0xFFFFFFFF);
            c.save();
            android.graphics.Path kes = new android.graphics.Path();
            kes.addCircle(cx, cy, r, android.graphics.Path.Direction.CW);
            c.clipPath(kes);
            c.drawCircle(cx, cy - r * 0.18f, r * 0.36f, mBoya);
            mR.set(cx - r * 0.72f, cy + r * 0.3f, cx + r * 0.72f, cy + r * 1.5f);
            c.drawOval(mR, mBoya);
            c.restore();
            return;
        }
        mYazi.setTextSize(r * 0.8f * (h.length() > 1 ? 0.92f : 1.05f));
        mYazi.setColor(0xFFFFFFFF);
        mYazi.setAlpha(Math.round(255 * Math.min(1f, g * 1.3f)));
        c.drawText(h, cx, ParcaYazi.ortaTaban(mYazi, cy), mYazi);
        mYazi.setAlpha(255);
    }

    private void fazlaCiz(Canvas c, int kalan, float cx, float cy, float r, boolean koyu, LoxyColors.Ramp ramp) {
        mBoya.setShader(null);
        mBoya.setColor(koyu ? 0xFF3A3A3C : 0xFFE5E5EA);
        c.drawCircle(cx, cy, r, mBoya);
        mYazi.setTextSize(r * 0.72f);
        mYazi.setColor(ramp.labelSecondary);
        c.drawText("+" + kalan, cx, ParcaYazi.ortaTaban(mYazi, cy), mYazi);
    }
}
