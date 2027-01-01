/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Emoji picker (item 159.2, "Emoji seçici"): the system's emoji, in categories, with the recently used ones first,
 * a search, and skin tones.
 *
 * <ul>
 *   <li>Only what this phone can draw: every candidate is checked against the font ({@link Paint#hasGlyph}), so no
 *       empty boxes ever show.</li>
 *   <li>Categories as a symbol row at the top; tapping one scrolls the grid to it on a spring, and scrolling the
 *       grid moves the highlight along.</li>
 *   <li>Search by the emoji's own Unicode name (the platform's {@link Character#getName}) and by common Turkish
 *       words ("kalp", "gülen", "kedi"…).</li>
 *   <li>A tap pops the emoji on a spring and hands it to the listener; it goes to "Sık kullanılanlar" (kept on the
 *       phone). A long press on a person or a hand opens the five skin tones, also only those the font has.</li>
 * </ul>
 */
public class ParcaEmojiSecici extends LinearLayout {

    public interface Dinleyici {
        void secildi(ParcaEmojiSecici s, String emoji);
    }

    /** A category: its name, its symbol, and the code point ranges it gathers. */
    private static final class Kategori {
        final String ad;
        final int sembol;
        final int[][] araliklar;
        final List<String> emojiler = new ArrayList<>();

        Kategori(String ad, int sembol, int[]... araliklar) {
            this.ad = ad;
            this.sembol = sembol;
            this.araliklar = araliklar;
        }
    }

    private static final String TERCIH = "loxy_emoji";
    private static final int SON_EN_FAZLA = 24;

    /** Common Turkish words → words in Unicode names. */
    private static final Map<String, String[]> TURKCE = new HashMap<>();

    static {
        TURKCE.put("gül", new String[] {"SMIL", "GRIN", "LAUGH", "JOY"});
        TURKCE.put("kalp", new String[] {"HEART"});
        TURKCE.put("sevgi", new String[] {"HEART", "KISS", "LOVE"});
        TURKCE.put("üzgün", new String[] {"SAD", "CRY", "FROWN", "TEAR"});
        TURKCE.put("ağla", new String[] {"CRY", "TEAR", "SOB"});
        TURKCE.put("kız", new String[] {"ANGRY", "POUT", "RAGE"});
        TURKCE.put("el", new String[] {"HAND", "FIST", "PALM", "FINGER", "THUMB", "CLAP", "WAVING"});
        TURKCE.put("alkış", new String[] {"CLAP"});
        TURKCE.put("tamam", new String[] {"OK HAND", "THUMBS UP", "CHECK"});
        TURKCE.put("kedi", new String[] {"CAT"});
        TURKCE.put("köpek", new String[] {"DOG", "POODLE"});
        TURKCE.put("kuş", new String[] {"BIRD", "CHICK", "PENGUIN", "EAGLE", "DUCK", "OWL"});
        TURKCE.put("balık", new String[] {"FISH"});
        TURKCE.put("çiçek", new String[] {"FLOWER", "BLOSSOM", "ROSE", "TULIP", "SUNFLOWER", "HIBISCUS"});
        TURKCE.put("ağaç", new String[] {"TREE", "PALM"});
        TURKCE.put("ateş", new String[] {"FIRE"});
        TURKCE.put("yıldız", new String[] {"STAR"});
        TURKCE.put("güneş", new String[] {"SUN"});
        TURKCE.put("ay", new String[] {"MOON"});
        TURKCE.put("yağmur", new String[] {"RAIN", "UMBRELLA"});
        TURKCE.put("kar", new String[] {"SNOW"});
        TURKCE.put("bulut", new String[] {"CLOUD"});
        TURKCE.put("araba", new String[] {"CAR", "AUTOMOBILE", "TAXI"});
        TURKCE.put("uçak", new String[] {"AIRPLANE"});
        TURKCE.put("tren", new String[] {"TRAIN", "RAILWAY", "METRO"});
        TURKCE.put("ev", new String[] {"HOUSE", "HOME"});
        TURKCE.put("yemek", new String[] {"FOOD", "PLATE", "BOWL", "POT", "MEAT", "RICE", "BREAD"});
        TURKCE.put("kahve", new String[] {"HOT BEVERAGE", "COFFEE"});
        TURKCE.put("çay", new String[] {"TEA", "HOT BEVERAGE"});
        TURKCE.put("pasta", new String[] {"CAKE", "PIE", "SHORTCAKE"});
        TURKCE.put("meyve", new String[] {"APPLE", "PEAR", "BANANA", "GRAPES", "MELON", "CHERR", "STRAWBERRY",
                "PEACH", "LEMON", "ORANGE"});
        TURKCE.put("top", new String[] {"BALL"});
        TURKCE.put("müzik", new String[] {"MUSIC", "NOTE", "GUITAR", "PIANO", "MICROPHONE", "HEADPHONE"});
        TURKCE.put("kitap", new String[] {"BOOK"});
        TURKCE.put("telefon", new String[] {"PHONE", "TELEPHONE"});
        TURKCE.put("para", new String[] {"MONEY", "DOLLAR", "EURO", "COIN", "BANKNOTE"});
        TURKCE.put("saat", new String[] {"CLOCK", "WATCH", "HOURGLASS"});
        TURKCE.put("onay", new String[] {"CHECK"});
        TURKCE.put("hediye", new String[] {"GIFT"});
        TURKCE.put("parti", new String[] {"PARTY", "CONFETTI", "BALLOON"});
        TURKCE.put("bayrak", new String[] {"FLAG"});
        TURKCE.put("kupa", new String[] {"TROPHY"});
        TURKCE.put("bebek", new String[] {"BABY"});
    }

    private final float d;
    private final TextPaint mOlcer = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final List<Kategori> mKategoriler = new ArrayList<>();
    private final Kategori mSon;
    private final SekmeSatiri mSekmeler;
    private final ScrollView mKaydirma;
    private final Izgara mIzgara;
    private final ParcaAramaAlani mArama;
    private final LoxySpringValue mKaydirYay;
    private Dinleyici mDinleyici;
    private Boolean mKoyu;
    private String mSorgu = "";

    public ParcaEmojiSecici(Context c) {
        this(c, null);
    }

    public ParcaEmojiSecici(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        setOrientation(VERTICAL);
        mOlcer.setTextSize(30 * d);
        mSon = new Kategori("Sık kullanılanlar", ParcaSembol.GECMIS);
        kategorileriKur();
        mArama = new ParcaAramaAlani(c).yerTutucu("Emoji ara");
        mArama.dinleyici(new ParcaAramaAlani.Dinleyici() {
            @Override
            public void metinDegisti(String metin, List<String> jetonlar) {
                mSorgu = metin == null ? "" : metin.trim();
                mIzgara.yenidenKur();
            }
        });
        addView(mArama, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        mSekmeler = new SekmeSatiri(c);
        LayoutParams sl = new LayoutParams(LayoutParams.MATCH_PARENT, Math.round(40 * d));
        sl.topMargin = Math.round(6 * d);
        addView(mSekmeler, sl);
        mKaydirma = new ScrollView(c);
        mKaydirma.setNestedScrollingEnabled(true);
        mKaydirma.setVerticalScrollBarEnabled(false);
        mIzgara = new Izgara(c);
        mKaydirma.addView(mIzgara);
        addView(mKaydirma, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
        mKaydirYay = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SMOOTH),
                (v, h, s) -> mKaydirma.scrollTo(0, Math.round(v)));
        mKaydirma.setOnScrollChangeListener((v, x, y, ox, oy) -> mSekmeler.kaydirmaDegisti(y));
        sonlariOku();
    }

    // ------------------------------------------------------------------ API

    public ParcaEmojiSecici dinleyici(Dinleyici l) {
        mDinleyici = l;
        return this;
    }

    public ParcaEmojiSecici koyu(Boolean k) {
        mKoyu = k;
        mArama.koyu(k);
        mSekmeler.invalidate();
        mIzgara.invalidate();
        return this;
    }

    /** How many emoji this phone can draw (all categories). */
    public int sayi() {
        int n = 0;
        for (Kategori k : mKategoriler) n += k.emojiler.size();
        return n;
    }

    private boolean koyu() {
        if (mKoyu != null) return mKoyu;
        int m = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return m == Configuration.UI_MODE_NIGHT_YES;
    }

    // ------------------------------------------------------------------ data

    private void kategorileriKur() {
        mKategoriler.add(mSon);
        mKategoriler.add(new Kategori("Yüzler ve insanlar", ParcaSembol.YUZ_TANIMA,
                new int[] {0x1F600, 0x1F64F}, new int[] {0x1F910, 0x1F92F}, new int[] {0x1F970, 0x1F97A},
                new int[] {0x1F9D0, 0x1F9DF}, new int[] {0x1FAE0, 0x1FAE8}, new int[] {0x1F466, 0x1F487},
                new int[] {0x1F44A, 0x1F450}, new int[] {0x1F918, 0x1F91F}, new int[] {0x1F930, 0x1F939},
                new int[] {0x1FAF0, 0x1FAF8}, new int[] {0x1F440, 0x1F445}, new int[] {0x1F4AA, 0x1F4AA}));
        mKategoriler.add(new Kategori("Hayvanlar ve doğa", ParcaSembol.YAPRAK,
                new int[] {0x1F400, 0x1F43F}, new int[] {0x1F980, 0x1F9AE}, new int[] {0x1F330, 0x1F344},
                new int[] {0x1F490, 0x1F490}, new int[] {0x1FAB0, 0x1FABD}, new int[] {0x1F300, 0x1F320}));
        mKategoriler.add(new Kategori("Yiyecek ve içecek", ParcaSembol.FINCAN,
                new int[] {0x1F345, 0x1F37F}, new int[] {0x1F950, 0x1F96F}, new int[] {0x1F9C0, 0x1F9CB},
                new int[] {0x1FAD0, 0x1FADB}));
        mKategoriler.add(new Kategori("Etkinlik", ParcaSembol.KUPA,
                new int[] {0x1F380, 0x1F393}, new int[] {0x1F3A0, 0x1F3CA}, new int[] {0x1F3CF, 0x1F3D3},
                new int[] {0x1F3F8, 0x1F3FF}, new int[] {0x1F93A, 0x1F94F}, new int[] {0x26BD, 0x26BE},
                new int[] {0x1FA80, 0x1FA8A}));
        mKategoriler.add(new Kategori("Seyahat ve yerler", ParcaSembol.ARABA,
                new int[] {0x1F680, 0x1F6C5}, new int[] {0x1F6E0, 0x1F6FC}, new int[] {0x1F3D4, 0x1F3F0},
                new int[] {0x1F5FA, 0x1F5FF}, new int[] {0x26F0, 0x26FD}));
        mKategoriler.add(new Kategori("Nesneler", ParcaSembol.AKILLI_TELEFON,
                new int[] {0x1F4A1, 0x1F4FD}, new int[] {0x1F50A, 0x1F53D}, new int[] {0x1F56F, 0x1F5A5},
                new int[] {0x1FA70, 0x1FA7C}, new int[] {0x1FA90, 0x1FAAF}, new int[] {0x231A, 0x231B},
                new int[] {0x23F0, 0x23F3}));
        mKategoriler.add(new Kategori("Semboller", ParcaSembol.KALP,
                new int[] {0x1F493, 0x1F49F}, new int[] {0x2764, 0x2764}, new int[] {0x1F9E1, 0x1F9E1},
                new int[] {0x1F90D, 0x1F90F}, new int[] {0x1F5A4, 0x1F5A4}, new int[] {0x2705, 0x2705},
                new int[] {0x274C, 0x274E}, new int[] {0x2753, 0x2757}, new int[] {0x1F534, 0x1F53D},
                new int[] {0x1F7E0, 0x1F7EB}, new int[] {0x2B50, 0x2B55}, new int[] {0x267B, 0x267F}));
        Kategori bayrak = new Kategori("Bayraklar", ParcaSembol.BAYRAK);
        // a handful of country flags (regional indicator pairs), only those the font draws as one flag
        String[] ulkeler = {"TR", "AZ", "DE", "GB", "US", "FR", "IT", "ES", "NL", "JP", "KR", "CN", "BR", "CA", "GR",
                "RU", "UA", "SE", "NO", "FI", "DK", "PL", "PT", "CH", "AT", "BE", "IE", "MX", "AR", "IN", "SA", "AE",
                "EG", "IR", "IQ", "KZ", "UZ", "GE", "CY", "AU"};
        for (String u : ulkeler) {
            String f = new String(Character.toChars(0x1F1E6 + (u.charAt(0) - 'A')))
                    + new String(Character.toChars(0x1F1E6 + (u.charAt(1) - 'A')));
            if (mOlcer.hasGlyph(f)) bayrak.emojiler.add(f);
        }
        for (Kategori k : mKategoriler) {
            if (k.araliklar == null) continue;
            for (int[] a : k.araliklar) {
                for (int cp = a[0]; cp <= a[1]; cp++) {
                    if (!Character.isValidCodePoint(cp) || Character.getType(cp) == Character.UNASSIGNED) continue;
                    String e = new String(Character.toChars(cp));
                    // text-default symbols need the emoji presentation selector
                    String goster = cp < 0x1F000 ? e + "️" : e;
                    if (mOlcer.hasGlyph(goster)) k.emojiler.add(goster);
                }
            }
        }
        mKategoriler.add(bayrak);
    }

    private SharedPreferences tercih() {
        return getContext().getApplicationContext().getSharedPreferences(TERCIH, Context.MODE_PRIVATE);
    }

    private void sonlariOku() {
        mSon.emojiler.clear();
        String s = tercih().getString("son", "");
        if (!s.isEmpty()) {
            for (String e : s.split("\u0001")) if (!e.isEmpty() && mOlcer.hasGlyph(e)) mSon.emojiler.add(e);
        }
        mIzgara.yenidenKur();
    }

    private void sonaEkle(String e) {
        mSon.emojiler.remove(e);
        mSon.emojiler.add(0, e);
        while (mSon.emojiler.size() > SON_EN_FAZLA) mSon.emojiler.remove(mSon.emojiler.size() - 1);
        tercih().edit().putString("son", String.join("\u0001", mSon.emojiler)).apply();
    }

    /** The five skin tones of [e] the font has (empty if it takes none). */
    private List<String> tenler(String e) {
        List<String> l = new ArrayList<>();
        int cp = e.codePointAt(0);
        boolean aday = (cp >= 0x1F466 && cp <= 0x1F487) || (cp >= 0x1F44A && cp <= 0x1F450)
                || (cp >= 0x1F918 && cp <= 0x1F91F) || (cp >= 0x1F930 && cp <= 0x1F939)
                || (cp >= 0x1FAF0 && cp <= 0x1FAF8) || cp == 0x1F4AA || (cp >= 0x1F645 && cp <= 0x1F64F);
        if (!aday) return l;
        String taban = new String(Character.toChars(cp));
        for (int t = 0x1F3FB; t <= 0x1F3FF; t++) {
            String v = taban + new String(Character.toChars(t));
            if (mOlcer.hasGlyph(v)) l.add(v);
        }
        return l;
    }

    private boolean eslesir(String e) {
        if (mSorgu.isEmpty()) return true;
        Locale tr = Locale.forLanguageTag("tr");
        String q = mSorgu.toLowerCase(tr);
        String ad = Character.getName(e.codePointAt(0));
        if (ad == null) return false;
        if (ad.contains(mSorgu.toUpperCase(Locale.ROOT))) return true;
        for (Map.Entry<String, String[]> t : TURKCE.entrySet()) {
            if (!t.getKey().startsWith(q) && !q.startsWith(t.getKey())) continue;
            for (String w : t.getValue()) if (ad.contains(w)) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ the category row

    private final class SekmeSatiri extends View {
        private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mR = new RectF();
        private final List<ParcaSembol> mSemboller = new ArrayList<>();
        private final LoxySpringValue mSecX;
        private int mSecili = 1;

        SekmeSatiri(Context c) {
            super(c);
            mSecX = new LoxySpringValue(1f, ParcaYay.uygun(c, ParcaYay.SECIM), (v, h, s) -> invalidate());
            for (Kategori k : mKategoriler) {
                ParcaSembol s = ParcaSembol.of(k.sembol, ParcaSembol.Agirlik.ORTA);
                s.setCallback(this);
                mSemboller.add(s);
            }
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        private float hucre() {
            return getWidth() / (float) Math.max(1, mKategoriler.size());
        }

        void sec(int i, boolean kaydir) {
            if (i == mSecili && !kaydir) return;
            mSecili = i;
            mSecX.animateTo(i);
            if (kaydir) {
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                mSemboller.get(i).oynat(this);
                Float y = mIzgara.bolumY(i);
                if (y != null) {
                    mKaydirYay.snapTo(mKaydirma.getScrollY());
                    mKaydirYay.animateTo(Math.min(y, Math.max(0, mIzgara.getHeight() - mKaydirma.getHeight())));
                }
            }
        }

        void kaydirmaDegisti(int y) {
            int i = mIzgara.bolumAt(y + 4 * d);
            if (i >= 0 && i != mSecili) {
                mSecili = i;
                mSecX.animateTo(i);
            }
        }

        @Override
        protected boolean verifyDrawable(android.graphics.drawable.Drawable who) {
            return mSemboller.contains(who) || super.verifyDrawable(who);
        }

        @Override
        protected void onDraw(Canvas c) {
            boolean koyu = koyu();
            LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
            float h = hucre();
            float x = mSecX.value() * h;
            mR.set(x + h * 0.12f, getHeight() * 0.1f, x + h * 0.88f, getHeight() * 0.9f);
            mBoya.setColor(koyu ? 0x29FFFFFF : 0x14000000);
            ParcaKenar.govde(c, mR, mR.height() / 2f, mBoya, koyu, d);
            int s = Math.round(Math.min(h * 0.6f, 22 * d));
            for (int i = 0; i < mSemboller.size(); i++) {
                float cx = i * h + h / 2f;
                ParcaSembol p = mSemboller.get(i);
                p.setTint(i == mSecili ? ramp.labelPrimary : ramp.labelSecondary);
                p.setBounds(Math.round(cx - s / 2f), Math.round(getHeight() / 2f - s / 2f), Math.round(cx + s / 2f),
                        Math.round(getHeight() / 2f + s / 2f));
                p.draw(c);
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                int i = (int) (e.getX() / hucre());
                if (i >= 0 && i < mKategoriler.size()) sec(i, true);
            }
            return true;
        }
    }

    // ------------------------------------------------------------------ the grid

    private final class Izgara extends View {
        private final TextPaint mEmoji = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint mBaslik;
        private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mR = new RectF();
        /** Rows to draw: a header (String in [baslik]) or a list of emoji. */
        private final List<Object> mSatirlar = new ArrayList<>();
        private final List<Float> mSatirY = new ArrayList<>();
        private final Map<Integer, Float> mBolumY = new LinkedHashMap<>();
        private final LoxySpringValue mPop;
        private final int mSlop;
        private String mPopEmoji;
        private String mBasili;
        private float mBasiliX;
        private float mBasiliY;
        private float mDownX;
        private float mDownY;
        private boolean mUzun;
        private List<String> mTenler;
        private final RectF mTenKutusu = new RectF();
        private int mTenSecili = -1;
        private final Runnable mUzunBasis = this::uzunBasildi;

        Izgara(Context c) {
            super(c);
            mEmoji.setTextSize(30 * d);
            mEmoji.setTextAlign(Paint.Align.CENTER);
            mBaslik = ParcaYazi.boya(ParcaYazi.Stil.DIPNOT_KALIN, d);
            mPop = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.SISME), (v, h, s) -> invalidate());
            mSlop = ViewConfiguration.get(c).getScaledTouchSlop();
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        }

        private int sutun() {
            return Math.max(6, (int) (getWidth() / (46 * d)));
        }

        private float hucre() {
            return getWidth() / (float) sutun();
        }

        void yenidenKur() {
            requestLayout();
            invalidate();
        }

        Float bolumY(int kategori) {
            return mBolumY.get(kategori);
        }

        int bolumAt(float y) {
            int son = -1;
            for (Map.Entry<Integer, Float> e : mBolumY.entrySet()) if (e.getValue() <= y) son = e.getKey();
            return son;
        }

        private void satirlariKur(int w) {
            mSatirlar.clear();
            mSatirY.clear();
            mBolumY.clear();
            int sutun = Math.max(6, (int) (w / (46 * d)));
            float hucre = w / (float) sutun;
            float y = 4 * d;
            int bulunan = 0;
            for (int k = 0; k < mKategoriler.size(); k++) {
                Kategori kat = mKategoriler.get(k);
                List<String> l = new ArrayList<>();
                for (String e : kat.emojiler) if (eslesir(e)) l.add(e);
                if (l.isEmpty()) continue;
                if (!mSorgu.isEmpty() && k == 0) continue;
                bulunan += l.size();
                mBolumY.put(k, y);
                mSatirlar.add(kat.ad);
                mSatirY.add(y);
                y += 30 * d;
                for (int i = 0; i < l.size(); i += sutun) {
                    mSatirlar.add(new ArrayList<>(l.subList(i, Math.min(l.size(), i + sutun))));
                    mSatirY.add(y);
                    y += hucre;
                }
                y += 6 * d;
            }
            if (bulunan == 0) {
                mSatirlar.add(mSorgu.isEmpty() ? "Bu telefonun yazı tipinde emoji yok" : "\"" + mSorgu
                        + "\" için emoji bulunamadı");
                mSatirY.add(y);
                y += 40 * d;
            }
            mToplam = y + 8 * d;
            setContentDescription(bulunan + " emoji");
        }

        private float mToplam;

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int w = MeasureSpec.getSize(wSpec);
            satirlariKur(w);
            setMeasuredDimension(w, Math.round(mToplam));
        }

        @Override
        protected void onDraw(Canvas c) {
            boolean koyu = koyu();
            LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
            float h = hucre();
            int ustG = ((View) getParent()).getScrollY();
            int altG = ustG + ((View) getParent()).getHeight();
            for (int i = 0; i < mSatirlar.size(); i++) {
                float y = mSatirY.get(i);
                Object o = mSatirlar.get(i);
                if (o instanceof String) {
                    if (y > altG || y + 30 * d < ustG) continue;
                    mBaslik.setColor(ramp.labelSecondary);
                    c.drawText(((String) o).toUpperCase(Locale.forLanguageTag("tr")), 10 * d, y + 20 * d, mBaslik);
                    continue;
                }
                if (y > altG || y + h < ustG) continue;
                @SuppressWarnings("unchecked")
                List<String> l = (List<String>) o;
                for (int j = 0; j < l.size(); j++) {
                    String e = l.get(j);
                    float cx = j * h + h / 2f;
                    float cy = y + h / 2f;
                    if (e.equals(mBasili) && mTenler == null) {
                        mBoya.setColor(koyu ? 0x29FFFFFF : 0x14000000);
                        mR.set(cx - h * 0.46f, cy - h * 0.46f, cx + h * 0.46f, cy + h * 0.46f);
                        LoxySquircle.draw(c, mR, h * 0.3f, mBoya);
                    }
                    float s = 1f;
                    if (e.equals(mPopEmoji)) s = 1f + 0.35f * mPop.value();
                    c.save();
                    c.scale(s, s, cx, cy);
                    c.drawText(e, cx, ParcaYazi.ortaTaban(mEmoji, cy), mEmoji);
                    c.restore();
                }
            }
            // skin tones over the held emoji
            if (mTenler != null && !mTenler.isEmpty()) {
                mBoya.setColor(koyu ? 0xFF3A3A3C : 0xFFFFFFFF);
                mBoya.setShadowLayer(16 * d, 0, 6 * d, koyu ? 0x80000000 : 0x33000000);
                ParcaKenar.govde(c, mTenKutusu, mTenKutusu.height() / 2f, mBoya, koyu, d);
                mBoya.clearShadowLayer();
                float tw = mTenKutusu.width() / mTenler.size();
                for (int i = 0; i < mTenler.size(); i++) {
                    float cx = mTenKutusu.left + tw * i + tw / 2f;
                    if (i == mTenSecili) {
                        mBoya.setColor(ParcaVurgu.renk(getContext()));
                        mBoya.setAlpha(70);
                        mR.set(cx - tw * 0.45f, mTenKutusu.top + 4 * d, cx + tw * 0.45f, mTenKutusu.bottom - 4 * d);
                        LoxySquircle.draw(c, mR, mR.height() / 2f, mBoya);
                        mBoya.setAlpha(255);
                    }
                    c.drawText(mTenler.get(i), cx, ParcaYazi.ortaTaban(mEmoji, mTenKutusu.centerY()), mEmoji);
                }
            }
        }

        private String emojiAt(float x, float y) {
            float h = hucre();
            for (int i = 0; i < mSatirlar.size(); i++) {
                Object o = mSatirlar.get(i);
                if (!(o instanceof List)) continue;
                float sy = mSatirY.get(i);
                if (y < sy || y >= sy + h) continue;
                @SuppressWarnings("unchecked")
                List<String> l = (List<String>) o;
                int j = (int) (x / h);
                if (j >= 0 && j < l.size()) {
                    mBasiliX = j * h + h / 2f;
                    mBasiliY = sy + h / 2f;
                    return l.get(j);
                }
            }
            return null;
        }

        private void uzunBasildi() {
            if (mBasili == null) return;
            List<String> t = tenler(mBasili);
            if (t.isEmpty()) return;
            mUzun = true;
            mTenler = t;
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            float h = hucre();
            float w = h * t.size();
            float left = Math.max(4 * d, Math.min(getWidth() - 4 * d - w, mBasiliX - w / 2f));
            float top = mBasiliY - h / 2f - h - 6 * d;
            if (top < ((View) getParent()).getScrollY()) top = mBasiliY + h / 2f + 6 * d;
            mTenKutusu.set(left, top, left + w, top + h);
            mTenSecili = -1;
            getParent().requestDisallowInterceptTouchEvent(true);
            invalidate();
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    mDownX = e.getX();
                    mDownY = e.getY();
                    mUzun = false;
                    mTenler = null;
                    mBasili = emojiAt(e.getX(), e.getY());
                    if (mBasili != null) postDelayed(mUzunBasis, ViewConfiguration.getLongPressTimeout());
                    invalidate();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (mTenler != null) {
                        int i = mTenKutusu.contains(mTenKutusu.centerX(), mTenKutusu.centerY())
                                ? (int) ((e.getX() - mTenKutusu.left) / (mTenKutusu.width() / mTenler.size())) : -1;
                        boolean icinde = e.getY() > mTenKutusu.top - 30 * d && e.getY() < mTenKutusu.bottom + 30 * d;
                        int yeni = icinde && i >= 0 && i < mTenler.size() ? i : -1;
                        if (yeni != mTenSecili) {
                            mTenSecili = yeni;
                            if (yeni >= 0) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                            invalidate();
                        }
                    } else if (Math.abs(e.getX() - mDownX) > mSlop || Math.abs(e.getY() - mDownY) > mSlop) {
                        removeCallbacks(mUzunBasis);
                        mBasili = null;
                        invalidate();
                        return false;
                    }
                    return true;
                case MotionEvent.ACTION_UP: {
                    removeCallbacks(mUzunBasis);
                    String secilen = null;
                    if (mTenler != null) {
                        if (mTenSecili >= 0) secilen = mTenler.get(mTenSecili);
                    } else if (mBasili != null && !mUzun) {
                        secilen = mBasili;
                    }
                    mTenler = null;
                    if (secilen != null) sec(secilen, mBasili);
                    mBasili = null;
                    invalidate();
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    removeCallbacks(mUzunBasis);
                    mBasili = null;
                    mTenler = null;
                    invalidate();
                    return true;
                default:
                    return true;
            }
        }

        private void sec(String emoji, String hucre) {
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            mPopEmoji = hucre != null ? hucre : emoji;
            mPop.snapTo(0f);
            mPop.kick(14f);
            mPop.animateTo(0f);
            sonaEkle(emoji);
            announceForAccessibility(Character.getName(emoji.codePointAt(0)));
            if (mDinleyici != null) mDinleyici.secildi(ParcaEmojiSecici.this, emoji);
            // the recents row changes after the pop has been seen
            postDelayed(this::yenidenKur, 380);
        }
    }
}
