/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Colour panel (item 159.2, "Renk seçici … spektrum, RGB/HSB kaydırıcıları, son kullanılanlar, opaklık"): the full
 * colour choice the system offers past the accent circles —
 *
 * <ul>
 *   <li>three views on a segment: <b>Izgara</b> (the system colours as circles, {@link ParcaRenkSecici}),
 *       <b>Spektrum</b> (a rounded field of every hue and brightness; the finger's ring follows on a spring) and
 *       <b>Kaydırıcılar</b> (hue, saturation, brightness rails that recolour each other live);</li>
 *   <li>an opacity rail with the checkerboard under it;</li>
 *   <li>the hex code, editable ("#0091FF");</li>
 *   <li>the colour as a large preview swatch, and a row of the last colours chosen (kept on the phone).</li>
 * </ul>
 */
public class ParcaRenkPaneli extends LinearLayout {

    public interface Dinleyici {
        /** [renk] ARGB; [son] true when the user let go (a good moment to save it). */
        void degisti(ParcaRenkPaneli p, int renk, boolean son);
    }

    private static final String TERCIH = "loxy_renkler";

    private final float d;
    private final ParcaSegment mSegment;
    private final ParcaRenkSecici mIzgara;
    private final Spektrum mSpektrum;
    private final LinearLayout mKaydiricilar;
    private final ParcaKaydirici mTon;
    private final ParcaKaydirici mDoyma;
    private final ParcaKaydirici mParlak;
    private final ParcaKaydirici mOpaklik;
    private final Onizleme mOnizleme;
    private final EditText mHex;
    private final SonRenkler mSon;
    private final float[] mHsv = {210f, 1f, 1f};
    private int mAlfa = 255;
    private boolean mYaziyor;
    private Boolean mKoyu;
    private Dinleyici mDinleyici;

    public ParcaRenkPaneli(Context c) {
        this(c, null);
    }

    public ParcaRenkPaneli(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        setOrientation(VERTICAL);
        mSegment = new ParcaSegment(c);
        mSegment.setOgeler(new String[] {"Izgara", "Spektrum", "Kaydırıcılar"});
        addView(mSegment, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        mIzgara = new ParcaRenkSecici(c);
        mIzgara.dinleyici((r, i) -> {
            int renk = LoxyColors.pick(ParcaRenkSecici.VURGULAR[i], koyu());
            renkAyarla(renk | 0xFF000000, true, false);
        });
        LayoutParams il = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        il.topMargin = Math.round(14 * d);
        addView(mIzgara, il);

        mSpektrum = new Spektrum(c);
        LayoutParams sl = new LayoutParams(LayoutParams.MATCH_PARENT, Math.round(190 * d));
        sl.topMargin = Math.round(14 * d);
        addView(mSpektrum, sl);

        mKaydiricilar = new LinearLayout(c);
        mKaydiricilar.setOrientation(VERTICAL);
        mTon = rayli(c, "Ton");
        mDoyma = rayli(c, "Doygunluk");
        mParlak = rayli(c, "Parlaklık");
        LayoutParams kl = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        kl.topMargin = Math.round(8 * d);
        addView(mKaydiricilar, kl);

        mOpaklik = new ParcaKaydirici(c);
        mOpaklik.setBicim(ParcaKaydirici.Bicim.RENK);
        mOpaklik.setAralik(0f, 100f);
        mOpaklik.setDinleyici(new ParcaKaydirici.Dinleyici() {
            @Override
            public void degisti(ParcaKaydirici k, float deger, boolean kullanici) {
                if (!kullanici) return;
                mAlfa = Math.round(deger / 100f * 255f);
                guncelle(false, true);
            }

            @Override
            public void bitti(ParcaKaydirici k) {
                bildir(true);
            }
        });
        addView(etiketli(c, "Opaklık", mOpaklik));

        LinearLayout alt = new LinearLayout(c);
        alt.setGravity(Gravity.CENTER_VERTICAL);
        mOnizleme = new Onizleme(c);
        alt.addView(mOnizleme, new LayoutParams(Math.round(64 * d), Math.round(64 * d)));
        LinearLayout sag = new LinearLayout(c);
        sag.setOrientation(VERTICAL);
        sag.setPadding(Math.round(14 * d), 0, 0, 0);
        mHex = new EditText(c);
        ParcaYazi.uygula(mHex, ParcaYazi.Stil.GOVDE_KALIN);
        mHex.setSingleLine(true);
        mHex.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        mHex.setFilters(new InputFilter[] {new InputFilter.LengthFilter(9)});
        mHex.setBackground(null);
        mHex.setPadding(0, Math.round(4 * d), 0, Math.round(4 * d));
        mHex.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c2) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c2) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (mYaziyor) return;
                Integer r = hexOku(s.toString());
                if (r != null) renkAyarla(r, false, true);
            }
        });
        mHex.setContentDescription("Onaltılık renk kodu");
        sag.addView(mHex);
        mSon = new SonRenkler(c);
        sag.addView(mSon, new LayoutParams(LayoutParams.MATCH_PARENT, Math.round(34 * d)));
        alt.addView(sag, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        LayoutParams al = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        al.topMargin = Math.round(12 * d);
        addView(alt, al);

        mSegment.setDinleyici((s, i, kullanici) -> gorunumSec(i));
        gorunumSec(0);
        sonlariOku();
        guncelle(true, false);
        renkleriUygula();
    }

    private ParcaKaydirici rayli(Context c, String ad) {
        ParcaKaydirici k = new ParcaKaydirici(c);
        k.setBicim(ParcaKaydirici.Bicim.RENK);
        k.setAralik(0f, ad.equals("Ton") ? 360f : 100f);
        k.setDinleyici(new ParcaKaydirici.Dinleyici() {
            @Override
            public void degisti(ParcaKaydirici kk, float deger, boolean kullanici) {
                if (!kullanici) return;
                if (kk == mTon) mHsv[0] = deger;
                else if (kk == mDoyma) mHsv[1] = deger / 100f;
                else mHsv[2] = deger / 100f;
                guncelle(false, true);
            }

            @Override
            public void bitti(ParcaKaydirici kk) {
                bildir(true);
            }
        });
        mKaydiricilar.addView(etiketli(c, ad, k));
        return k;
    }

    private View etiketli(Context c, String ad, View v) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(VERTICAL);
        l.setPadding(0, Math.round(6 * d), 0, 0);
        TextView t = new TextView(c);
        ParcaYazi.uygula(t, ParcaYazi.Stil.DIPNOT);
        t.setText(ad);
        t.setTag("etiket");
        l.addView(t);
        l.addView(v, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        v.setContentDescription(ad);
        return l;
    }

    // ------------------------------------------------------------------ API

    public ParcaRenkPaneli dinleyici(Dinleyici l) {
        mDinleyici = l;
        return this;
    }

    public int renk() {
        return (mAlfa << 24) | (Color.HSVToColor(mHsv) & 0x00FFFFFF);
    }

    public ParcaRenkPaneli renk(int argb) {
        renkAyarla(argb, true, false);
        return this;
    }

    public ParcaRenkPaneli koyu(Boolean k) {
        mKoyu = k;
        mSegment.setKoyu(k);
        mIzgara.koyu(k);
        for (ParcaKaydirici x : new ParcaKaydirici[] {mTon, mDoyma, mParlak, mOpaklik}) x.setKoyu(k);
        renkleriUygula();
        return this;
    }

    // ------------------------------------------------------------------ inside

    private boolean koyu() {
        if (mKoyu != null) return mKoyu;
        int m = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return m == Configuration.UI_MODE_NIGHT_YES;
    }

    private void renkleriUygula() {
        LoxyColors.Ramp r = LoxyColors.ramp(koyu());
        mHex.setTextColor(r.labelPrimary);
        renkle(this, r.labelSecondary);
        mSpektrum.invalidate();
        mSon.invalidate();
        mOnizleme.invalidate();
    }

    private static void renkle(View v, int renk) {
        if (v instanceof TextView && "etiket".equals(v.getTag())) ((TextView) v).setTextColor(renk);
        if (v instanceof LinearLayout) {
            LinearLayout l = (LinearLayout) v;
            for (int i = 0; i < l.getChildCount(); i++) renkle(l.getChildAt(i), renk);
        }
    }

    private void gorunumSec(int i) {
        mIzgara.setVisibility(i == 0 ? VISIBLE : GONE);
        mSpektrum.setVisibility(i == 1 ? VISIBLE : GONE);
        mKaydiricilar.setVisibility(i == 2 ? VISIBLE : GONE);
    }

    private void renkAyarla(int argb, boolean hexYaz, boolean son) {
        Color.colorToHSV(argb, mHsv);
        mAlfa = Color.alpha(argb);
        guncelle(hexYaz, false);
        bildir(son);
    }

    /** Pushes the current colour into every view ([hexYaz]: rewrite the code; [kullanici]: a live drag). */
    private void guncelle(boolean hexYaz, boolean kullanici) {
        int opak = Color.HSVToColor(mHsv);
        mTon.setDeger(mHsv[0]);
        mDoyma.setRenkRayi(new int[] {Color.HSVToColor(new float[] {mHsv[0], 0f, mHsv[2]}),
                Color.HSVToColor(new float[] {mHsv[0], 1f, mHsv[2]})});
        mDoyma.setDeger(mHsv[1] * 100f);
        mParlak.setRenkRayi(new int[] {0xFF000000, Color.HSVToColor(new float[] {mHsv[0], mHsv[1], 1f})});
        mParlak.setDeger(mHsv[2] * 100f);
        mOpaklik.setRenkRayi(new int[] {opak & 0x00FFFFFF, opak});
        mOpaklik.setDeger(mAlfa / 255f * 100f);
        mSpektrum.konumla(kullanici);
        mOnizleme.invalidate();
        if (hexYaz || kullanici) {
            mYaziyor = true;
            String h = String.format(Locale.ROOT, "#%06X", opak & 0xFFFFFF);
            if (mAlfa < 255) h = String.format(Locale.ROOT, "#%02X%06X", mAlfa, opak & 0xFFFFFF);
            if (!h.contentEquals(mHex.getText())) mHex.setText(h);
            mYaziyor = false;
        }
        if (kullanici) bildir(false);
    }

    private void bildir(boolean son) {
        int r = renk();
        if (son) sonaEkle(r);
        if (mDinleyici != null) mDinleyici.degisti(this, r, son);
        setContentDescription(String.format(Locale.ROOT, "Renk #%06X", r & 0xFFFFFF));
    }

    /** "#RRGGBB", "#AARRGGBB", "RGB" (#0AF) — anything else null. */
    static Integer hexOku(String s) {
        String h = s.trim().replace("#", "");
        try {
            if (h.length() == 3) {
                int r = Integer.parseInt(h.substring(0, 1), 16);
                int g = Integer.parseInt(h.substring(1, 2), 16);
                int b = Integer.parseInt(h.substring(2, 3), 16);
                return 0xFF000000 | (r * 17 << 16) | (g * 17 << 8) | (b * 17);
            }
            if (h.length() == 6) return 0xFF000000 | Integer.parseInt(h, 16);
            if (h.length() == 8) return (int) Long.parseLong(h, 16);
        } catch (NumberFormatException e) {
            return null;
        }
        return null;
    }

    private SharedPreferences tercih() {
        return getContext().getApplicationContext().getSharedPreferences(TERCIH, Context.MODE_PRIVATE);
    }

    private void sonlariOku() {
        mSon.mRenkler.clear();
        String s = tercih().getString("son", "");
        for (String p : s.split(",")) {
            if (p.isEmpty()) continue;
            try {
                mSon.mRenkler.add((int) Long.parseLong(p, 16));
            } catch (NumberFormatException ignored) {
                // a broken entry is skipped
            }
        }
        mSon.invalidate();
    }

    private void sonaEkle(int renk) {
        mSon.mRenkler.remove(Integer.valueOf(renk));
        mSon.mRenkler.add(0, renk);
        while (mSon.mRenkler.size() > 8) mSon.mRenkler.remove(mSon.mRenkler.size() - 1);
        StringBuilder b = new StringBuilder();
        for (int r : mSon.mRenkler) {
            if (b.length() > 0) b.append(',');
            b.append(String.format(Locale.ROOT, "%08X", r));
        }
        tercih().edit().putString("son", b.toString()).apply();
        mSon.yeni();
    }

    // ------------------------------------------------------------------ the spectrum field

    private final class Spektrum extends View {
        private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mHalka = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mR = new RectF();
        private final Path mKes = new Path();
        private final LoxySpringValue mX;
        private final LoxySpringValue mY;
        private final LoxySpringValue mBasma;
        private Shader mShader;

        Spektrum(Context c) {
            super(c);
            mX = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_INTERACTIVE), (v, h, s) -> invalidate());
            mY = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_INTERACTIVE), (v, h, s) -> invalidate());
            mBasma = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.SISME), (v, h, s) -> invalidate());
            mHalka.setStyle(Paint.Style.STROKE);
            setContentDescription("Renk spektrumu");
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            mR.set(0, 0, w, h);
            // hue across, and down: the top half fades to white, the bottom half to black
            int[] tonlar = new int[13];
            for (int i = 0; i < tonlar.length; i++) tonlar[i] = Color.HSVToColor(new float[] {i * 30f % 360f, 1f, 1f});
            LinearGradient ton = new LinearGradient(0, 0, w, 0, tonlar, null, Shader.TileMode.CLAMP);
            LinearGradient isik = new LinearGradient(0, 0, 0, h, new int[] {0xFFFFFFFF, 0x00FFFFFF, 0x00000000,
                    0xFF000000}, new float[] {0f, 0.5f, 0.5f, 1f}, Shader.TileMode.CLAMP);
            mShader = new ComposeShader(ton, isik, PorterDuff.Mode.SRC_OVER);
            mKes.rewind();
            LoxySquircle.addRect(mKes, mR, 22 * d, LoxySquircle.N_CARD);
            konumla(false);
        }

        /** Where the current colour sits (top half: lighter tints, bottom half: darker shades). */
        void konumla(boolean yayla) {
            if (getWidth() == 0) return;
            float x = mHsv[0] / 360f * getWidth();
            float y;
            if (mHsv[1] < 0.999f && mHsv[2] >= 0.999f) y = mHsv[1] * getHeight() / 2f;
            else y = getHeight() / 2f + (1f - mHsv[2]) * getHeight() / 2f;
            if (yayla) {
                mX.animateTo(x);
                mY.animateTo(y);
            } else {
                mX.snapTo(x);
                mY.snapTo(y);
            }
        }

        private void sec(float x, float y, boolean son) {
            float w = getWidth();
            float h = getHeight();
            x = Math.max(0f, Math.min(w, x));
            y = Math.max(0f, Math.min(h, y));
            mHsv[0] = Math.min(359.9f, x / w * 360f);
            if (y < h / 2f) {
                mHsv[1] = y / (h / 2f);
                mHsv[2] = 1f;
            } else {
                mHsv[1] = 1f;
                mHsv[2] = 1f - (y - h / 2f) / (h / 2f);
            }
            mX.animateTo(x);
            mY.animateTo(y);
            mYaziyor = false;
            int opak = Color.HSVToColor(mHsv);
            mYaziyor = true;
            mHex.setText(String.format(Locale.ROOT, "#%06X", opak & 0xFFFFFF));
            mYaziyor = false;
            mTon.setDeger(mHsv[0]);
            mDoyma.setDeger(mHsv[1] * 100f);
            mParlak.setDeger(mHsv[2] * 100f);
            mOpaklik.setRenkRayi(new int[] {opak & 0x00FFFFFF, opak});
            mOnizleme.invalidate();
            bildir(son);
        }

        @Override
        protected void onDraw(Canvas c) {
            if (mShader == null) return;
            c.save();
            c.clipPath(mKes);
            mBoya.setShader(mShader);
            c.drawRect(mR, mBoya);
            c.restore();
            float r = (11 + 5 * mBasma.value()) * d;
            mHalka.setStrokeWidth(3 * d);
            mHalka.setColor(0xFFFFFFFF);
            mHalka.setShadowLayer(4 * d, 0, 1 * d, 0x66000000);
            c.drawCircle(mX.value(), mY.value(), r, mHalka);
            mHalka.clearShadowLayer();
            mBoya.setShader(null);
            mBoya.setColor(Color.HSVToColor(mHsv));
            c.drawCircle(mX.value(), mY.value(), r - 2 * d, mBoya);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    getParent().requestDisallowInterceptTouchEvent(true);
                    mBasma.animateTo(1f);
                    sec(e.getX(), e.getY(), false);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    sec(e.getX(), e.getY(), false);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    mBasma.animateTo(0f);
                    sec(e.getX(), e.getY(), true);
                    return true;
                default:
                    return true;
            }
        }
    }

    // ------------------------------------------------------------------ preview and recents

    /** The colour as a large squircle over a checkerboard (so opacity shows). */
    private final class Onizleme extends View {
        private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mR = new RectF();
        private final Path mKes = new Path();

        Onizleme(Context c) {
            super(c);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override
        protected void onDraw(Canvas c) {
            mR.set(0, 0, getWidth(), getHeight());
            mKes.rewind();
            LoxySquircle.addRect(mKes, mR, 18 * d, LoxySquircle.N_ICON);
            c.save();
            c.clipPath(mKes);
            damali(c, mR, mBoya, 8 * d);
            mBoya.setColor(renk());
            c.drawRect(mR, mBoya);
            c.restore();
        }
    }

    static void damali(Canvas c, RectF r, Paint p, float kare) {
        p.setShader(null);
        p.setColor(0xFFFFFFFF);
        c.drawRect(r, p);
        p.setColor(0xFFCCCCCC);
        for (float y = r.top; y < r.bottom; y += kare) {
            for (float x = r.left + (((int) ((y - r.top) / kare)) % 2 == 0 ? 0 : kare); x < r.right; x += 2 * kare) {
                c.drawRect(x, y, Math.min(r.right, x + kare), Math.min(r.bottom, y + kare), p);
            }
        }
    }

    /** The last chosen colours as small circles; a new one pops in at the start. */
    private final class SonRenkler extends View {
        final List<Integer> mRenkler = new ArrayList<>();
        private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mR = new RectF();
        private final LoxySpringValue mGiris;

        SonRenkler(Context c) {
            super(c);
            mGiris = new LoxySpringValue(1f, ParcaYay.uygun(c, ParcaYay.SISME), (v, h, s) -> invalidate());
            setContentDescription("Son kullanılan renkler");
        }

        void yeni() {
            mGiris.snapTo(0f);
            mGiris.animateTo(1f);
        }

        private float cap() {
            return getHeight() - 6 * d;
        }

        @Override
        protected void onDraw(Canvas c) {
            float r = cap() / 2f;
            float aralik = cap() + 6 * d;
            for (int i = 0; i < mRenkler.size(); i++) {
                float cx = r + 3 * d + i * aralik;
                if (cx + r > getWidth()) break;
                float s = i == 0 ? Math.max(0f, mGiris.value()) : 1f;
                float cy = getHeight() / 2f;
                mR.set(cx - r * s, cy - r * s, cx + r * s, cy + r * s);
                c.save();
                Path p = new Path();
                p.addCircle(cx, cy, r * s, Path.Direction.CW);
                c.clipPath(p);
                damali(c, mR, mBoya, 4 * d);
                mBoya.setColor(mRenkler.get(i));
                c.drawCircle(cx, cy, r * s, mBoya);
                c.restore();
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                float aralik = cap() + 6 * d;
                int i = (int) (e.getX() / aralik);
                if (i >= 0 && i < mRenkler.size()) {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    renkAyarla(mRenkler.get(i), true, false);
                }
            }
            return true;
        }
    }
}
