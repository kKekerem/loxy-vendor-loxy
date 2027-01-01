/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputFilter;
import android.text.InputType;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxyHaptics;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * The colour picker of the whole system (item 341, user: "iphone gibi renk seçici yap o kullnasılsın genelde"), laid out
 * as the iPhone's:
 *
 * <ul>
 *   <li>on request a row of the colours the phone already has ({@link Rol}: automatic, the wallpaper's, the accent);</li>
 *   <li>three views of one height on a segment: <b>Izgara</b> (greys and twelve colours, dark to light, as round dots a
 *       finger can also slide over), <b>Tayf</b> (every hue, light above and dark below) and <b>Kaydırıcılar</b> (red,
 *       green and blue with their numbers, and the colour's code);</li>
 *   <li>on request how opaque it is;</li>
 *   <li>the colour itself, large, and beside it the colours the user keeps: "+" adds it, holding one deletes it.</li>
 * </ul>
 */
public class ParcaRenkPaneli extends LinearLayout {

    public interface Dinleyici {
        /**
         * [deger] is what to store: "#RRGGBB" ("#AARRGGBB" when it is not opaque) or the value of a {@link Rol};
         * [renk] the ARGB it paints; [son] true once the finger has let go.
         */
        void degisti(ParcaRenkPaneli p, String deger, int renk, boolean son);
    }

    /** A colour the phone knows by name, which may change with it. */
    public static final class Rol {
        final String deger;
        final String ad;
        final String tamAd;
        final int renk;

        /** [ad] stands below the dot, [tamAd] is what is read out. */
        public Rol(String deger, String ad, String tamAd, int renk) {
            this.deger = deger;
            this.ad = ad;
            this.tamAd = tamAd;
            this.renk = renk;
        }
    }

    /** The colours the user keeps are the same in every app that may write the phone's settings. */
    private static final String KAYITLI = "loxy_saved_colors";
    private static final int EN_COK = 11;
    private static final int SIRADA = 6;

    static final int SUTUN = 12;
    static final int SIRA = 8;
    /** How far a row of the grid is mixed with black (below 0) or white (above 0). The first row is the greys. */
    private static final float[] KARISIM = {0f, -0.62f, -0.42f, -0.21f, 0f, 0.26f, 0.5f, 0.74f};
    private static final String[] SUTUN_ADI = {"Camgöbeği", "Mavi", "Çivit", "Mor", "Pembe", "Kırmızı", "Turuncu",
            "Kehribar", "Sarı", "Limon", "Yeşil", "Deniz yeşili"};
    private static final String[] SIRA_ADI = {"", ", çok koyu", ", koyu", ", az koyu", "", ", az açık", ", açık",
            ", çok açık"};

    private final float d;
    private final ParcaRenkNoktasi.Fircalar mFircalar;
    private final LinearLayout mRoller;
    private final List<ParcaRenkDugmesi> mRolNoktalari = new ArrayList<>();
    private final ParcaSegment mSegment;
    private final Sahne mSahne;
    private final Izgara mIzgara;
    private final Tayf mTayf;
    private final LinearLayout mKaydiricilar;
    private final ParcaKaydirici[] mRgb = new ParcaKaydirici[3];
    private final TextView[] mRgbDeger = new TextView[3];
    private final ParcaMetinAlani mKod;
    private final LinearLayout mOpaklikSatiri;
    private final ParcaKaydirici mOpaklik;
    private final TextView mOpaklikDeger;
    private final ParcaRenkDugmesi mBuyuk;
    private final Kayitlar mKayitlar;
    private final List<TextView> mEtiketler = new ArrayList<>();
    private final List<TextView> mDegerler = new ArrayList<>();

    /** Hue and strength stay what they were when the colour turns grey or black, so that the way back is the same. */
    private final float[] mHsv = {210f, 1f, 1f};
    private int mRenk = 0xFF0091FF;
    private String mDeger = "#0091FF";
    private boolean mSaydamOlabilir;
    private boolean mYaziyor;
    private Boolean mKoyu;
    private Dinleyici mDinleyici;

    public ParcaRenkPaneli(Context c) {
        this(c, null);
    }

    public ParcaRenkPaneli(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        mFircalar = new ParcaRenkNoktasi.Fircalar(d);
        setOrientation(VERTICAL);
        setClipChildren(false);
        setClipToPadding(false);

        mRoller = new LinearLayout(c);
        mRoller.setClipChildren(false);
        mRoller.setVisibility(GONE);
        LayoutParams rl = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        rl.bottomMargin = px(16);
        addView(mRoller, rl);

        mSegment = new ParcaSegment(c);
        mSegment.setOgeler("Izgara", "Tayf", "Kaydırıcılar");
        addView(mSegment, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        mIzgara = new Izgara(c);
        mTayf = new Tayf(c);
        mKaydiricilar = new LinearLayout(c);
        mKaydiricilar.setOrientation(VERTICAL);
        mKaydiricilar.setClipChildren(false);
        String[] adlar = {"Kırmızı", "Yeşil", "Mavi"};
        for (int i = 0; i < 3; i++) {
            final int kanal = 16 - 8 * i;
            mRgb[i] = ray(c, 255f, (deger, son) -> sec((mRenk & ~(0xFF << kanal)) | Math.round(deger) << kanal, son));
            mRgbDeger[i] = new TextView(c);
            mKaydiricilar.addView(satir(c, adlar[i], mRgbDeger[i], mRgb[i]));
        }
        mKod = new ParcaMetinAlani(c).etiket("Renk kodu");
        mKod.alan().setSingleLine(true);
        mKod.alan().setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        mKod.dinleyici(new ParcaMetinAlani.Dinleyici() {
            @Override
            public void degisti(ParcaMetinAlani a, String metin) {
                if (mYaziyor) return;
                Integer r = hexOku(metin);
                if (r != null) sec(mSaydamOlabilir ? r : r | 0xFF000000, false);
            }

            @Override
            public void bitti(ParcaMetinAlani a, String metin) {
                if (hexOku(metin) == null) LoxyHaptics.reject(a);
                else bildir(true);
                koduYaz();
            }
        });
        mKaydiricilar.addView(mKod, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        mSahne = new Sahne(c, mIzgara, mTayf, mKaydiricilar);
        LayoutParams sl = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        sl.topMargin = px(16);
        addView(mSahne, sl);

        mOpaklik = ray(c, 100f, (deger, son) -> sec((mRenk & 0xFFFFFF) | Math.round(deger * 2.55f) << 24, son));
        mOpaklikDeger = new TextView(c);
        mOpaklikSatiri = satir(c, "Opaklık", mOpaklikDeger, mOpaklik);
        mOpaklikSatiri.setVisibility(GONE);
        LayoutParams ol = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        ol.topMargin = px(12);
        addView(mOpaklikSatiri, ol);

        LinearLayout alt = new LinearLayout(c);
        alt.setGravity(Gravity.CENTER_VERTICAL);
        alt.setClipChildren(false);
        mBuyuk = yeniNokta(72f);
        mBuyuk.setClickable(false);
        mBuyuk.setFocusable(true);
        alt.addView(mBuyuk, new LayoutParams(px(72), px(72)));
        mKayitlar = new Kayitlar(c);
        LayoutParams kl = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        kl.setMarginStart(px(12));
        alt.addView(mKayitlar, kl);
        LayoutParams al = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        al.topMargin = px(16);
        addView(alt, al);

        mSegment.setDinleyici((s, i, kullanici) -> mSahne.goster(i));
        yaz(null, false);
        renkleriUygula();
    }

    private int px(float dp) {
        return Math.round(dp * d);
    }

    private ParcaRenkDugmesi yeniNokta(float cap) {
        return new ParcaRenkDugmesi(getContext(), cap, mFircalar, this::koyu);
    }

    private interface Kayma {
        void kaydi(float deger, boolean son);
    }

    private ParcaKaydirici ray(Context c, float enCok, Kayma k) {
        ParcaKaydirici r = new ParcaKaydirici(c);
        r.setBicim(ParcaKaydirici.Bicim.RENK);
        r.setAralik(0f, enCok);
        r.setDinleyici(new ParcaKaydirici.Dinleyici() {
            @Override
            public void degisti(ParcaKaydirici kk, float deger, boolean kullanici) {
                if (kullanici) k.kaydi(deger, false);
            }

            @Override
            public void bitti(ParcaKaydirici kk) {
                bildir(true);
            }
        });
        return r;
    }

    /** The name of a rail, its number at the other end, and the rail below both. */
    private LinearLayout satir(Context c, String ad, TextView deger, ParcaKaydirici ray) {
        LinearLayout ust = new LinearLayout(c);
        TextView t = new TextView(c);
        ParcaYazi.uygula(t, ParcaYazi.Stil.DIPNOT);
        t.setText(ad);
        mEtiketler.add(t);
        ParcaYazi.uygula(deger, ParcaYazi.Stil.DIPNOT_KALIN);
        deger.setFontFeatureSettings("tnum");
        mDegerler.add(deger);
        ust.addView(t, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        ust.addView(deger);
        ust.setPadding(px(4), 0, px(4), 0);
        ray.setContentDescription(ad);
        // the rail says name and number together
        ust.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(VERTICAL);
        l.setClipChildren(false);
        l.addView(ust);
        l.addView(ray, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        return l;
    }

    // ------------------------------------------------------------------ API

    public ParcaRenkPaneli dinleyici(Dinleyici l) {
        mDinleyici = l;
        return this;
    }

    /** The phone's own colours in front of all others; none = no such row. */
    public ParcaRenkPaneli roller(List<Rol> roller) {
        mRoller.removeAllViews();
        mRolNoktalari.clear();
        for (Rol r : roller) {
            ParcaRenkDugmesi n = yeniNokta(44f);
            n.rol(r);
            n.setOnClickListener(v -> {
                LoxyHaptics.tick(v);
                al(r.deger, r.renk);
                yaz(null, true);
                bildir(true);
            });
            TextView ad = new TextView(getContext());
            ParcaYazi.uygula(ad, ParcaYazi.Stil.ACIKLAMA1);
            ad.setText(r.ad);
            ad.setGravity(Gravity.CENTER);
            ad.setMaxLines(1);
            ad.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            ad.setTextColor(LoxyColors.ramp(koyu()).labelSecondary);
            LinearLayout l = new LinearLayout(getContext());
            l.setOrientation(VERTICAL);
            l.setGravity(Gravity.CENTER_HORIZONTAL);
            l.setClipChildren(false);
            l.addView(n, new LayoutParams(px(44), px(44)));
            LayoutParams adl = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            adl.topMargin = px(6);
            l.addView(ad, adl);
            mRoller.addView(l, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
            mRolNoktalari.add(n);
        }
        mRoller.setVisibility(roller.isEmpty() ? GONE : VISIBLE);
        yaz(null, false);
        return this;
    }

    /** The view in front: 0 the grid, 1 the spectrum, 2 the rails. */
    public ParcaRenkPaneli sayfa(int i) {
        mSegment.setSecili(i);
        mSahne.goster(i);
        return this;
    }

    /** Whether the colour may be see-through. */
    public ParcaRenkPaneli opaklik(boolean olabilir) {
        mSaydamOlabilir = olabilir;
        mOpaklikSatiri.setVisibility(olabilir ? VISIBLE : GONE);
        mKod.alan().setFilters(new InputFilter[] {new InputFilter.LengthFilter(olabilir ? 9 : 7)});
        return this;
    }

    /** Shows [deger], a stored value, which paints [renk]. The listener is not told. */
    public ParcaRenkPaneli deger(String deger, int renk) {
        if (deger.equalsIgnoreCase(mDeger) && renk == mRenk) return this;
        al(deger, renk);
        yaz(null, isLaidOut());
        return this;
    }

    public ParcaRenkPaneli renk(int argb) {
        return deger(hex(argb), argb);
    }

    public String deger() {
        return mDeger;
    }

    public int renk() {
        return mRenk;
    }

    public ParcaRenkPaneli koyu(Boolean k) {
        mKoyu = k;
        mSegment.setKoyu(k);
        for (ParcaKaydirici r : mRgb) r.setKoyu(k);
        mOpaklik.setKoyu(k);
        mKod.koyu(k);
        renkleriUygula();
        return this;
    }

    /** "#RRGGBB", or "#AARRGGBB" for a colour that is not opaque. */
    public static String hex(int argb) {
        return Color.alpha(argb) == 255 ? String.format(Locale.ROOT, "#%06X", argb & 0xFFFFFF)
                : String.format(Locale.ROOT, "#%08X", argb);
    }

    // ------------------------------------------------------------------ the colour

    private boolean koyu() {
        if (mKoyu != null) return mKoyu;
        int m = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return m == Configuration.UI_MODE_NIGHT_YES;
    }

    private void renkleriUygula() {
        LoxyColors.Ramp r = LoxyColors.ramp(koyu());
        for (TextView t : mEtiketler) t.setTextColor(r.labelSecondary);
        for (TextView t : mDegerler) t.setTextColor(r.labelPrimary);
        for (int i = 0; i < mRoller.getChildCount(); i++) {
            ((TextView) ((ViewGroup) mRoller.getChildAt(i)).getChildAt(1)).setTextColor(r.labelSecondary);
        }
        for (ParcaRenkDugmesi n : mRolNoktalari) n.invalidate();
        mIzgara.yenile();
        mTayf.invalidate();
        mBuyuk.invalidate();
        mKayitlar.yenile();
    }

    private void al(String deger, int renk) {
        mDeger = deger;
        mRenk = renk;
        float[] h = new float[3];
        Color.colorToHSV(renk, h);
        if (h[1] > 0.004f && h[2] > 0.004f) mHsv[0] = h[0];
        if (h[2] > 0.004f) mHsv[1] = h[1];
        mHsv[2] = h[2];
    }

    /** The user picked [argb]. */
    private void sec(int argb, boolean son) {
        al(hex(argb), argb);
        yaz(null, true);
        bildir(son);
    }

    private void bildir(boolean son) {
        if (mDinleyici != null) mDinleyici.degisti(this, mDeger, mRenk, son);
    }

    /** Brings every view to the colour; [kaynak], the one the finger is in, places its own mark. */
    private void yaz(View kaynak, boolean yayla) {
        int opak = mRenk | 0xFF000000;
        for (int i = 0; i < 3; i++) {
            int kanal = 16 - 8 * i;
            int v = opak >>> kanal & 0xFF;
            mRgb[i].setRenkRayi(new int[] {opak & ~(0xFF << kanal), opak | 0xFF << kanal});
            if (!mRgb[i].surukleniyor()) mRgb[i].setDeger(v, yayla);
            mRgbDeger[i].setText(String.valueOf(v));
        }
        mOpaklik.setRenkRayi(new int[] {opak & 0x00FFFFFF, opak});
        if (!mOpaklik.surukleniyor()) mOpaklik.setDeger(Color.alpha(mRenk) / 2.55f, yayla);
        mOpaklikDeger.setText("%" + Math.round(Color.alpha(mRenk) / 2.55f));
        boolean rol = false;
        for (ParcaRenkDugmesi n : mRolNoktalari) {
            boolean bu = n.deger().equalsIgnoreCase(mDeger);
            rol |= bu;
            n.secili(bu, yayla);
        }
        mIzgara.konumla(rol ? -1 : hucre(mRenk), yayla);
        if (kaynak != mTayf) mTayf.konumla(yayla);
        mBuyuk.renk(mRenk);
        mBuyuk.setContentDescription("Seçilen renk " + hex(mRenk));
        mKayitlar.isaretle(rol ? null : mRenk, yayla);
        koduYaz();
    }

    private void koduYaz() {
        String h = hex(mSaydamOlabilir ? mRenk : mRenk | 0xFF000000);
        Integer yazilan = hexOku(mKod.metin());
        // while it is being typed the code belongs to the user
        if (mKod.alan().hasFocus() && yazilan != null && hex(mSaydamOlabilir ? yazilan : yazilan | 0xFF000000).equals(h)) return;
        if (h.equals(mKod.metin())) return;
        mYaziyor = true;
        mKod.metin(h);
        mYaziyor = false;
    }

    /** "#RRGGBB", "#AARRGGBB", "#RGB"; anything else null. */
    static Integer hexOku(String s) {
        String h = s.trim();
        if (h.startsWith("#")) h = h.substring(1);
        for (int i = 0; i < h.length(); i++) if (Character.digit(h.charAt(i), 16) < 0) return null;
        if (h.length() == 3) {
            StringBuilder uzun = new StringBuilder();
            for (int i = 0; i < 3; i++) uzun.append(h.charAt(i)).append(h.charAt(i));
            h = uzun.toString();
        }
        if (h.length() == 6) return 0xFF000000 | Integer.parseInt(h, 16);
        return h.length() == 8 ? (Integer) (int) Long.parseLong(h, 16) : null;
    }

    // ------------------------------------------------------------------ the grid

    /** The colour of the grid at column [s], row [k]. */
    static int izgaraRengi(int s, int k) {
        if (k == 0) return LoxyColors.mix(0xFFFFFFFF, 0xFF000000, s / (float) (SUTUN - 1));
        // the system's own colours stand in the middle row
        int renk;
        switch (s) {
            case 0: renk = LoxyColors.CYAN[1]; break;
            case 1: renk = LoxyColors.BLUE[1]; break;
            case 2: renk = LoxyColors.INDIGO[1]; break;
            case 3: renk = LoxyColors.PURPLE[1]; break;
            case 4: renk = LoxyColors.PINK[1]; break;
            case 5: renk = LoxyColors.RED[1]; break;
            case 6: renk = LoxyColors.ORANGE[1]; break;
            case 7: renk = LoxyColors.mix(LoxyColors.ORANGE[1], LoxyColors.YELLOW[1], 0.55f); break;
            case 8: renk = LoxyColors.YELLOW[1]; break;
            case 9: renk = LoxyColors.mix(LoxyColors.YELLOW[1], LoxyColors.GREEN[1], 0.5f); break;
            case 10: renk = LoxyColors.GREEN[1]; break;
            default: renk = LoxyColors.TEAL[1]; break;
        }
        float m = KARISIM[k];
        return LoxyColors.mix(renk | 0xFF000000, m < 0 ? 0xFF000000 : 0xFFFFFFFF, Math.abs(m));
    }

    /** The cell whose colour is [argb], or -1. */
    private static int hucre(int argb) {
        for (int i = 0; i < SUTUN * SIRA; i++) if (izgaraRengi(i % SUTUN, i / SUTUN) == argb) return i;
        return -1;
    }

    private static String hucreAdi(int i) {
        int s = i % SUTUN;
        int k = i / SUTUN;
        if (k > 0) return SUTUN_ADI[s] + SIRA_ADI[k];
        return s == 0 ? "Beyaz" : s == SUTUN - 1 ? "Siyah" : "Gri, yüzde " + Math.round(100f * s / (SUTUN - 1)) + " koyu";
    }

    /** The dots stand still under the mark that moves over them, so only the mark is drawn again. */
    private final class Izgara extends FrameLayout {
        private final Noktalar mNoktalar;
        private final Isaret mIsaret;

        Izgara(Context c) {
            super(c);
            setClipChildren(false);
            mNoktalar = new Noktalar(c);
            mNoktalar.setLayerType(LAYER_TYPE_HARDWARE, null);
            mIsaret = new Isaret(c);
            addView(mNoktalar);
            addView(mIsaret);
        }

        void yenile() {
            mNoktalar.invalidate();
            mIsaret.invalidate();
        }

        void konumla(int hucre, boolean yayla) {
            mIsaret.git(hucre, yayla);
        }
    }

    private final class Noktalar extends View {
        private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);

        Noktalar(Context c) {
            super(c);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override
        protected void onDraw(Canvas c) {
            float en = getWidth() / (float) SUTUN;
            float boy = getHeight() / (float) SIRA;
            float r = Math.min(en, boy) / 2f - 2f * d;
            boolean koyu = koyu();
            for (int i = 0; i < SUTUN * SIRA; i++) {
                float x = (i % SUTUN + 0.5f) * en;
                float y = (i / SUTUN + 0.5f) * boy;
                mBoya.setColor(izgaraRengi(i % SUTUN, i / SUTUN));
                c.drawCircle(x, y, r, mBoya);
                ParcaKenar.daire(c, x, y, r, mBoya.getColor(), koyu, d);
            }
        }
    }

    /** The chosen dot, larger and in a white ring; it follows the finger from dot to dot. */
    private final class Isaret extends View {
        private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final LoxySpringValue mX;
        private final LoxySpringValue mY;
        private final LoxySpringValue mVar;
        private final LoxySpringValue mBasma;
        private int mHucre = -1;
        private int mOdak = -1;

        Isaret(Context c) {
            super(c);
            mX = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.SECIM), (v, h, s) -> invalidate());
            mY = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.SECIM), (v, h, s) -> invalidate());
            mVar = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.ONAY), (v, h, s) -> invalidate());
            mBasma = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.BASMA), (v, h, s) -> invalidate());
            setFocusable(true);
            setContentDescription("Renk ızgarası");
        }

        void git(int i, boolean yayla) {
            if (i == mHucre) return;
            boolean yoktu = mHucre < 0;
            mHucre = i;
            if (i >= 0) {
                if (yayla && !yoktu) {
                    mX.animateTo(i % SUTUN);
                    mY.animateTo(i / SUTUN);
                } else {
                    mX.snapTo(i % SUTUN);
                    mY.snapTo(i / SUTUN);
                }
            }
            if (yayla) mVar.animateTo(i >= 0 ? 1f : 0f);
            else mVar.snapTo(i >= 0 ? 1f : 0f);
        }

        @Override
        protected void onDraw(Canvas c) {
            float var = Math.max(0f, mVar.value());
            if (var < 0.01f) return;
            float en = getWidth() / (float) SUTUN;
            float boy = getHeight() / (float) SIRA;
            float x = (mX.value() + 0.5f) * en;
            float y = (mY.value() + 0.5f) * boy;
            float r = (Math.min(en, boy) / 2f - 2f * d) * (1f + 0.22f * var + 0.18f * mBasma.value());
            topuz(c, mBoya, x, y, r, mRenk | 0xFF000000, Math.min(1f, var), d);
        }

        private int hucreAt(float x, float y) {
            int s = Math.max(0, Math.min(SUTUN - 1, (int) (x / getWidth() * SUTUN)));
            int k = Math.max(0, Math.min(SIRA - 1, (int) (y / getHeight() * SIRA)));
            return k * SUTUN + s;
        }

        private void dokun(MotionEvent e, boolean son) {
            int i = hucreAt(e.getX(), e.getY());
            if (i != mHucre) {
                LoxyHaptics.tick(this);
                ParcaRenkPaneli.this.sec(saydamligiKoru(izgaraRengi(i % SUTUN, i / SUTUN)), false);
            }
            if (son) bildir(true);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    getParent().requestDisallowInterceptTouchEvent(true);
                    mBasma.animateTo(1f);
                    dokun(e, false);
                    break;
                case MotionEvent.ACTION_MOVE:
                    dokun(e, false);
                    break;
                case MotionEvent.ACTION_UP:
                    dokun(e, true);
                    mBasma.animateTo(0f);
                    break;
                case MotionEvent.ACTION_CANCEL:
                    mBasma.animateTo(0f);
                    bildir(true);
                    break;
                default:
                    break;
            }
            return true;
        }

        @Override
        public AccessibilityNodeProvider getAccessibilityNodeProvider() {
            return new AccessibilityNodeProvider() {
                @Override
                public AccessibilityNodeInfo createAccessibilityNodeInfo(int id) {
                    if (id == View.NO_ID) {
                        AccessibilityNodeInfo info = AccessibilityNodeInfo.obtain(Isaret.this);
                        onInitializeAccessibilityNodeInfo(info);
                        for (int i = 0; i < SUTUN * SIRA; i++) info.addChild(Isaret.this, i);
                        return info;
                    }
                    if (id < 0 || id >= SUTUN * SIRA) return null;
                    AccessibilityNodeInfo info = AccessibilityNodeInfo.obtain(Isaret.this, id);
                    info.setPackageName(getContext().getPackageName());
                    info.setClassName(android.widget.RadioButton.class.getName());
                    info.setParent(Isaret.this);
                    info.setContentDescription(hucreAdi(id));
                    info.setCheckable(true);
                    info.setChecked(id == mHucre);
                    info.setEnabled(isEnabled());
                    info.setFocusable(true);
                    info.setVisibleToUser(true);
                    float en = getWidth() / (float) SUTUN;
                    float boy = getHeight() / (float) SIRA;
                    Rect r = new Rect(Math.round(id % SUTUN * en), Math.round(id / SUTUN * boy),
                            Math.round((id % SUTUN + 1) * en), Math.round((id / SUTUN + 1) * boy));
                    info.setBoundsInParent(r);
                    int[] yer = new int[2];
                    getLocationOnScreen(yer);
                    r.offset(yer[0], yer[1]);
                    info.setBoundsInScreen(r);
                    info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);
                    info.addAction(mOdak == id ? AccessibilityNodeInfo.AccessibilityAction.ACTION_CLEAR_ACCESSIBILITY_FOCUS
                            : AccessibilityNodeInfo.AccessibilityAction.ACTION_ACCESSIBILITY_FOCUS);
                    info.setAccessibilityFocused(mOdak == id);
                    return info;
                }

                @Override
                public boolean performAction(int id, int action, Bundle args) {
                    if (id == View.NO_ID) return Isaret.this.performAccessibilityAction(action, args);
                    if (id < 0 || id >= SUTUN * SIRA) return false;
                    switch (action) {
                        case AccessibilityNodeInfo.ACTION_CLICK:
                            ParcaRenkPaneli.this.sec(saydamligiKoru(izgaraRengi(id % SUTUN, id / SUTUN)), true);
                            return true;
                        case AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS:
                            mOdak = id;
                            invalidate();
                            return true;
                        case AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS:
                            if (mOdak == id) mOdak = -1;
                            invalidate();
                            return true;
                        default:
                            return false;
                    }
                }
            };
        }
    }

    /** [renk] as see-through as the colour was; a colour of the phone's own gives way to an opaque one. */
    private int saydamligiKoru(int renk) {
        if (!mSaydamOlabilir || Color.alpha(mRenk) == 0) return renk | 0xFF000000;
        return (renk & 0xFFFFFF) | (mRenk & 0xFF000000);
    }

    /** What marks a place on the grid and in the spectrum: the colour in a white ring that lies above the page. */
    private static void topuz(Canvas c, Paint p, float x, float y, float r, int renk, float alfa, float d) {
        p.setShader(null);
        p.setColor(0xFFFFFFFF);
        p.setAlpha(Math.round(255 * alfa));
        p.setShadowLayer(5f * d, 0f, 1f * d, Color.argb(Math.round(90 * alfa), 0, 0, 0));
        c.drawCircle(x, y, r + 2.5f * d, p);
        p.clearShadowLayer();
        p.setColor(renk);
        p.setAlpha(Math.round(255 * alfa));
        c.drawCircle(x, y, r, p);
    }

    // ------------------------------------------------------------------ the spectrum

    private final class Tayf extends View {
        private static final float KOSE = 28f;
        private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        private final Paint mUst = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mKutu = new RectF();
        private final LoxySpringValue mX;
        private final LoxySpringValue mY;
        private final LoxySpringValue mVar;
        private final LoxySpringValue mBasma;

        Tayf(Context c) {
            super(c);
            mX = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_INTERACTIVE), (v, h, s) -> invalidate());
            mY = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_INTERACTIVE), (v, h, s) -> invalidate());
            mVar = new LoxySpringValue(1f, ParcaYay.uygun(c, ParcaYay.ONAY), (v, h, s) -> invalidate());
            mBasma = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.BASMA), (v, h, s) -> invalidate());
            setContentDescription("Renk tayfı");
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            mKutu.set(0, 0, w, h);
            int[] tonlar = new int[13];
            for (int i = 0; i < tonlar.length; i++) tonlar[i] = Color.HSVToColor(new float[] {i * 30f % 360f, 1f, 1f});
            LinearGradient ton = new LinearGradient(0, 0, w, 0, tonlar, null, Shader.TileMode.CLAMP);
            LinearGradient isik = new LinearGradient(0, 0, 0, h,
                    new int[] {0xFFFFFFFF, 0x00FFFFFF, 0x00000000, 0xFF000000}, new float[] {0f, 0.5f, 0.5f, 1f},
                    Shader.TileMode.CLAMP);
            mBoya.setShader(new ComposeShader(ton, isik, PorterDuff.Mode.SRC_OVER));
            konumla(false);
        }

        /** The field holds full colours only, mixed with white or with black: any other has no place on it. */
        void konumla(boolean yayla) {
            if (getWidth() == 0) return;
            boolean ustte = mHsv[2] > 0.985f;
            boolean altta = mHsv[1] > 0.985f;
            float x = mHsv[0] / 360f;
            float y = ustte ? mHsv[1] / 2f : 1f - mHsv[2] / 2f;
            boolean var = ustte || altta;
            if (yayla && mVar.value() > 0.05f) {
                if (var) {
                    mX.animateTo(x);
                    mY.animateTo(y);
                }
            } else if (var) {
                mX.snapTo(x);
                mY.snapTo(y);
            }
            if (yayla) mVar.animateTo(var ? 1f : 0f);
            else mVar.snapTo(var ? 1f : 0f);
        }

        private void dokun(MotionEvent e, boolean son) {
            float x = Math.max(0f, Math.min(1f, e.getX() / getWidth()));
            float y = Math.max(0f, Math.min(1f, e.getY() / getHeight()));
            float[] h = {Math.min(359.9f, x * 360f), y < 0.5f ? y * 2f : 1f, y < 0.5f ? 1f : 2f - 2f * y};
            int renk = saydamligiKoru(Color.HSVToColor(h));
            al(hex(renk), renk);
            // a white or a black alone would forget where the finger is
            System.arraycopy(h, 0, mHsv, 0, 3);
            if (mVar.value() < 0.05f) {
                mX.snapTo(x);
                mY.snapTo(y);
            } else {
                mX.animateTo(x);
                mY.animateTo(y);
            }
            mVar.animateTo(1f);
            yaz(this, true);
            bildir(son);
        }

        @Override
        protected void onDraw(Canvas c) {
            LoxySquircle.draw(c, mKutu, KOSE * d, mBoya);
            ParcaKenar.cizgi(c, mKutu, KOSE * d, 0xFF808084, koyu(), d);
            float var = Math.max(0f, mVar.value());
            if (var < 0.01f) return;
            float r = (11f + 6f * mBasma.value()) * d * Math.min(1f, 0.6f + 0.4f * var);
            // the mark stays inside the field's round corners
            float pay = r + 4f * d;
            float x = Math.max(pay, Math.min(getWidth() - pay, mX.value() * getWidth()));
            float y = Math.max(pay, Math.min(getHeight() - pay, mY.value() * getHeight()));
            topuz(c, mUst, x, y, r, mRenk | 0xFF000000, Math.min(1f, var), d);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    getParent().requestDisallowInterceptTouchEvent(true);
                    mBasma.animateTo(1f);
                    dokun(e, false);
                    break;
                case MotionEvent.ACTION_MOVE:
                    dokun(e, false);
                    break;
                case MotionEvent.ACTION_UP:
                    mBasma.animateTo(0f);
                    dokun(e, true);
                    break;
                case MotionEvent.ACTION_CANCEL:
                    mBasma.animateTo(0f);
                    bildir(true);
                    break;
                default:
                    break;
            }
            return true;
        }
    }

    // ------------------------------------------------------------------ the three views in one place

    /** All three are as high as the grid, so that nothing below them moves; they pass into each other on springs. */
    private final class Sahne extends FrameLayout {
        private final View[] mSayfalar;
        private final LoxySpringValue[] mGor;
        private int mSecili;

        Sahne(Context c, View... sayfalar) {
            super(c);
            setClipChildren(false);
            mSayfalar = sayfalar;
            mGor = new LoxySpringValue[sayfalar.length];
            for (int i = 0; i < sayfalar.length; i++) {
                final int bu = i;
                mGor[i] = new LoxySpringValue(i == 0 ? 1f : 0f, ParcaYay.uygun(c, ParcaYay.SATIR), (v, h, s) -> uygula(bu));
                addView(sayfalar[i]);
                uygula(i);
            }
        }

        void goster(int i) {
            mSecili = i;
            for (int k = 0; k < mGor.length; k++) {
                if (isLaidOut()) mGor[k].animateTo(k == i ? 1f : 0f);
                else mGor[k].snapTo(k == i ? 1f : 0f);
                uygula(k);
            }
        }

        private void uygula(int i) {
            float v = Math.max(0f, Math.min(1f, mGor[i].value()));
            mSayfalar[i].setAlpha(v);
            // each stands on its side of the others, as its name does on the segment
            mSayfalar[i].setTranslationX((1f - v) * 24f * d * Integer.compare(i, mSecili == i ? mSecili - 1 : mSecili));
            mSayfalar[i].setVisibility(i == mSecili || v > 0.01f ? VISIBLE : INVISIBLE);
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int w = MeasureSpec.getSize(wSpec);
            mKaydiricilar.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.UNSPECIFIED);
            int h = Math.max(Math.round(w * (float) SIRA / SUTUN), mKaydiricilar.getMeasuredHeight());
            for (View v : mSayfalar) {
                v.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
            }
            setMeasuredDimension(w, h);
        }
    }

    // ------------------------------------------------------------------ one round colour

    // ------------------------------------------------------------------ the colours the user keeps

    private final class Kayitlar extends ViewGroup {
        private static final float NOKTA = 36f;
        private static final float SATIR = 44f;
        private final List<Integer> mRenkler = new ArrayList<>();
        private final ParcaDugme mEkle;

        Kayitlar(Context c) {
            super(c);
            setClipChildren(false);
            mEkle = new ParcaDugme(c).tur(ParcaDugme.Tur.DAIRE).boy(ParcaDugme.Boy.KUCUK).sembol(ParcaSembol.ARTI);
            mEkle.setOnClickListener(v -> ekle());
            oku();
            diz(-1);
        }

        private SharedPreferences tercih() {
            return getContext().getSharedPreferences("loxy_renkler", Context.MODE_PRIVATE);
        }

        private boolean telefonun() {
            return getContext().checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS)
                    == PackageManager.PERMISSION_GRANTED;
        }

        void oku() {
            String s = telefonun() ? Settings.Secure.getString(getContext().getContentResolver(), KAYITLI)
                    : tercih().getString(KAYITLI, "");
            List<Integer> yeni = new ArrayList<>();
            for (String p : s == null ? new String[0] : s.split(",")) {
                Integer r = hexOku(p);
                if (r != null && !yeni.contains(r) && yeni.size() < EN_COK) yeni.add(r);
            }
            if (yeni.equals(mRenkler)) return;
            mRenkler.clear();
            mRenkler.addAll(yeni);
            diz(-1);
        }

        private void yazKayit() {
            StringBuilder b = new StringBuilder();
            for (int r : mRenkler) b.append(b.length() > 0 ? "," : "").append(hex(r));
            if (telefonun()) Settings.Secure.putString(getContext().getContentResolver(), KAYITLI, b.toString());
            else tercih().edit().putString(KAYITLI, b.toString()).apply();
        }

        private void ekle() {
            if (mRenkler.contains(mRenk)) {
                LoxyHaptics.reject(this);
                return;
            }
            LoxyHaptics.tick(this);
            mRenkler.add(mRenk);
            yazKayit();
            diz(mRenkler.size() - 1);
        }

        private void sil(int renk) {
            mRenkler.remove(Integer.valueOf(renk));
            yazKayit();
            diz(-1);
        }

        /** The dots anew; the one at [yeni] has just been added. */
        private void diz(int yeni) {
            removeAllViews();
            for (int i = 0; i < mRenkler.size(); i++) {
                final int renk = mRenkler.get(i);
                ParcaRenkDugmesi n = yeniNokta(NOKTA);
                n.renk(renk);
                n.setContentDescription("Kayıtlı renk " + hex(renk));
                n.setOnClickListener(v -> {
                    LoxyHaptics.tick(v);
                    sec(mSaydamOlabilir ? renk : renk | 0xFF000000, true);
                });
                n.setOnLongClickListener(v -> {
                    ViewGroup kok = ParcaPopover.kokBul(v);
                    if (kok == null) return false;
                    LoxyHaptics.longPress(v);
                    ParcaMenu.goster(v, kok, Collections.singletonList(new ParcaMenu.Oge("Sil").sembol(ParcaSembol.COP)
                            .yikici(true).eylem(() -> sil(renk))), null, true);
                    return true;
                });
                if (i == yeni) n.gir();
                addView(n);
            }
            boolean yer = mRenkler.size() < EN_COK;
            mEkle.setEnabled(yer);
            mEkle.aciklama(yer ? "Rengi sakla" : "Rengi sakla. Yer yok, önce bir rengi basılı tutup sil");
            addView(mEkle);
            isaretle(rolSecili() ? null : mRenk, false);
        }

        private boolean rolSecili() {
            for (ParcaRenkDugmesi n : mRolNoktalari) if (n.isSelected()) return true;
            return false;
        }

        void isaretle(Integer renk, boolean yayla) {
            for (int i = 0; i < mRenkler.size() && i < getChildCount() - 1; i++) {
                ((ParcaRenkDugmesi) getChildAt(i)).secili(renk != null && mRenkler.get(i).equals(renk), yayla);
            }
        }

        void yenile() {
            mEkle.koyu(mKoyu);
            for (int i = 0; i < getChildCount(); i++) getChildAt(i).invalidate();
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            oku();
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int w = MeasureSpec.getSize(wSpec);
            int nokta = MeasureSpec.makeMeasureSpec(px(NOKTA), MeasureSpec.EXACTLY);
            for (int i = 0; i < getChildCount() - 1; i++) getChildAt(i).measure(nokta, nokta);
            mEkle.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED);
            setMeasuredDimension(w, px(SATIR) * ((getChildCount() + SIRADA - 1) / SIRADA));
        }

        @Override
        protected void onLayout(boolean degisti, int l, int t, int r, int b) {
            float en = getWidth() / (float) SIRADA;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                int sutun = getLayoutDirection() == LAYOUT_DIRECTION_RTL ? SIRADA - 1 - i % SIRADA : i % SIRADA;
                int x = Math.round((sutun + 0.5f) * en - v.getMeasuredWidth() / 2f);
                int y = Math.round((i / SIRADA + 0.5f) * px(SATIR) - v.getMeasuredHeight() / 2f);
                v.layout(x, y, x + v.getMeasuredWidth(), y + v.getMeasuredHeight());
            }
        }
    }
}
