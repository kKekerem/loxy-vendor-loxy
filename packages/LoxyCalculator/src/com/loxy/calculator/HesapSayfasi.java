/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.calculator;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Insets;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.TextView;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxyDesign;
import com.loxy.common.LoxyHaptics;
import com.loxy.common.LoxyHesap;
import com.loxy.common.LoxySpringValue;
import com.loxy.parca.ParcaDugme;
import com.loxy.parca.ParcaMenu;
import com.loxy.parca.ParcaSembol;
import com.loxy.parca.ParcaTus;
import com.loxy.parca.ParcaTusTakimi;
import com.loxy.parca.ParcaUyari;
import com.loxy.parca.ParcaYay;
import com.loxy.parca.ParcaYazi;

import org.json.JSONArray;
import org.json.JSONException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * The calculator's page: the number, the keys under it, and the history above it. Pulling the number down moves the
 * whole page down on one spring and the history comes out from above; on its side the phone shows the functions too.
 */
final class HesapSayfasi extends ViewGroup {
    private static final String DEPO = "hesap";
    private static final String GECMIS = "gecmis";
    private static final int EN_COK = 200;

    private final float mDensity;
    private final int mSlop;
    private final boolean mYatay;
    private final HesapEkrani mEkran;
    private final HesapGecmisi mGecmis;
    private final ParcaTusTakimi mTuslar;
    private final ParcaTusTakimi mIslevler;
    private final ParcaDugme mGecmisDugmesi;
    private final ParcaDugme mTemizle;
    private final TextView mBaslik;
    private final LoxySpringValue mCek;
    private final List<ParcaTus> mIslemTuslari = new ArrayList<>();
    private final List<HesapGecmisi.Kayit> mKayitlar = new ArrayList<>();
    private ParcaTus mAciTusu;
    private Insets mIc = Insets.NONE;
    private Boolean mKoyuZorla;
    private Paint mPerde;
    private int mZemin;

    private String mIfade = "";
    /** The expression the answer on the display belongs to; null while something is being written. */
    private String mSoru;
    private String mSonAdim = "";
    private boolean mTanimsiz;
    private boolean mDerece = true;

    private float mBasX;
    private float mBasY;
    private float mCek0;
    private boolean mCekiyor;
    private VelocityTracker mHiz;
    private Runnable mAcilinca;

    HesapSayfasi(Context c, boolean yatay) {
        super(c);
        mDensity = getResources().getDisplayMetrics().density;
        mSlop = ViewConfiguration.get(c).getScaledTouchSlop();
        mYatay = yatay;
        setClipChildren(false);
        setClipToPadding(false);
        mGecmis = new HesapGecmisi(c);
        mEkran = new HesapEkrani(c);
        mIslevler = yatay ? islevler(c) : null;
        mTuslar = tuslar(c);
        mBaslik = new TextView(c);
        mBaslik.setText(R.string.gecmis);
        ParcaYazi.uygula(mBaslik, ParcaYazi.Stil.BASLIK2);
        mGecmisDugmesi = new ParcaDugme(c).tur(ParcaDugme.Tur.DAIRE).boy(ParcaDugme.Boy.ORTA);
        mTemizle = new ParcaDugme(c).tur(ParcaDugme.Tur.YIKICI).boy(ParcaDugme.Boy.KUCUK)
                .yazi(c.getString(R.string.gecmisi_sil));
        addView(mGecmis);
        addView(mEkran);
        if (mIslevler != null) addView(mIslevler);
        addView(mTuslar);
        addView(mBaslik);
        addView(mTemizle);
        addView(mGecmisDugmesi);
        mCek = new LoxySpringValue(0f, ParcaYay.uygun(c, new float[] {420f, 0.86f}), (v, vel, bitti) -> yerinde());
        mGecmisDugmesi.setOnClickListener(v -> gecmis(!acik()));
        mTemizle.setOnClickListener(v -> silmeyiSor());
        mGecmis.setDinleyici(this::geriGetir);
        mEkran.setDinleyici(new HesapEkrani.Dinleyici() {
            @Override
            public void sil() {
                bas("⌫");
            }

            @Override
            public void basiliTutuldu() {
                menu();
            }
        });
        oku();
        dugmeler();
        boyat();
    }

    // ------------------------------------------------------------------ keys

    private ParcaTus tus(Context c, ParcaTus.Rol rol, String deger) {
        return new ParcaTus(c, rol).basinca(() -> bas(deger));
    }

    private ParcaTus rakam(Context c, String r) {
        return tus(c, ParcaTus.Rol.RAKAM, r).yazi(r);
    }

    private ParcaTus islem(Context c, char i, int ad) {
        ParcaTus t = tus(c, ParcaTus.Rol.ISLEM, String.valueOf(i)).isaret(i).okunus(c.getString(ad));
        t.setTag(String.valueOf(i));
        mIslemTuslari.add(t);
        return t;
    }

    private ParcaTus islev(Context c, String yazi, String deger, int ad) {
        return tus(c, ParcaTus.Rol.ISLEV, deger).yazi(yazi).okunus(c.getString(ad));
    }

    private ParcaTusTakimi tuslar(Context c) {
        ParcaTus sil = tus(c, ParcaTus.Rol.RAKAM, "⌫").sembol(ParcaSembol.HARF_SIL)
                .okunus(c.getString(R.string.sil)).basiliTutunca(() -> bas("C"));
        return new ParcaTusTakimi(c, 4, mYatay ? 8f : 12f).ekle(
                islev(c, "C", "C", R.string.temizle), islev(c, "( )", "( )", R.string.ayrac),
                islev(c, "%", "%", R.string.yuzde), islem(c, LoxyHesap.BOLU, R.string.bolu),
                rakam(c, "7"), rakam(c, "8"), rakam(c, "9"), islem(c, LoxyHesap.CARPI, R.string.carpi),
                rakam(c, "4"), rakam(c, "5"), rakam(c, "6"), islem(c, LoxyHesap.EKSI, R.string.eksi),
                rakam(c, "1"), rakam(c, "2"), rakam(c, "3"), islem(c, LoxyHesap.ARTI, R.string.arti),
                rakam(c, "0"), rakam(c, ",").okunus(c.getString(R.string.virgul)), sil,
                tus(c, ParcaTus.Rol.SONUC, "=").isaret('=').okunus(c.getString(R.string.esittir)));
    }

    private ParcaTusTakimi islevler(Context c) {
        mAciTusu = new ParcaTus(c, ParcaTus.Rol.ISLEV).basinca(() -> {
            mDerece = !mDerece;
            depo().edit().putBoolean("derece", mDerece).apply();
            aciYaz();
            tazele();
        });
        return new ParcaTusTakimi(c, 3, 8f).ekle(
                islev(c, "sin", "sin", R.string.sinus), islev(c, "cos", "cos", R.string.kosinus),
                islev(c, "tan", "tan", R.string.tanjant),
                islev(c, "ln", "ln", R.string.dogal_log), islev(c, "log", "log", R.string.log),
                islev(c, "√", "√", R.string.karekok),
                islev(c, "x^2", "x²", R.string.kare), islev(c, "x^y", "^", R.string.us),
                islev(c, "10^x", "10^", R.string.on_ussu),
                islev(c, "π", "π", R.string.pi), islev(c, "e", "e", R.string.e_sayisi),
                islev(c, "x!", "!", R.string.faktoriyel),
                mAciTusu, islev(c, "1/x", "1/x", R.string.tersi), islev(c, "e^x", "e^", R.string.e_ussu));
    }

    private void aciYaz() {
        if (mAciTusu == null) return;
        mAciTusu.yazi(getContext().getString(mDerece ? R.string.derece_kisa : R.string.radyan_kisa));
        mAciTusu.okunus(getContext().getString(mDerece ? R.string.derece : R.string.radyan));
        mAciTusu.invalidate();
    }

    // ------------------------------------------------------------------ calculating

    void bas(String tus) {
        if (acik()) gecmis(false);
        switch (tus) {
            case "=":
                esittir();
                break;
            case "C":
                mIfade = "";
                mSoru = null;
                mTanimsiz = false;
                goster();
                break;
            case "⌫":
                if (mSoru != null) {
                    // an answer is not cut into; its question comes back to be corrected
                    mIfade = mSoru;
                    mSoru = null;
                    mTanimsiz = false;
                } else {
                    if (mIfade.isEmpty()) return;
                    mIfade = LoxyHesap.sil(mIfade);
                }
                goster();
                break;
            default: {
                String bas = mIfade;
                if (mSoru != null) {
                    // an operation goes on with the answer, everything else begins anew
                    boolean devam = !mTanimsiz && (LoxyHesap.islem(tus.charAt(0)) || tus.equals("%")
                            || tus.equals("!") || tus.equals("x²") || tus.equals("1/x"));
                    if (!devam) bas = "";
                }
                String yeni = LoxyHesap.yaz(bas, tus);
                if (mSoru == null && yeni.equals(mIfade)) return;
                mIfade = yeni;
                mSoru = null;
                mTanimsiz = false;
                goster();
            }
        }
        dugmeler();
    }

    private void esittir() {
        if (mSoru != null) {
            // once more: the last step is done again
            if (mTanimsiz || mSonAdim.isEmpty()) return;
            mIfade = mIfade + mSonAdim;
        }
        if (mIfade.isEmpty()) return;
        final String soru = mIfade;
        BigDecimal v;
        try {
            v = LoxyHesap.hesapla(soru, mDerece);
        } catch (LoxyHesap.Tanimsiz t) {
            mSoru = soru;
            mTanimsiz = true;
            mEkran.sonuc(soru, getContext().getString(R.string.tanimsiz), true);
            return;
        }
        if (v == null) {
            LoxyHaptics.reject(this);
            return;
        }
        if (!LoxyHesap.islemVar(soru)) return;
        mSonAdim = LoxyHesap.sonAdim(soru);
        mSoru = soru;
        mTanimsiz = false;
        mIfade = LoxyHesap.sayi(v);
        mEkran.sonuc(soru, mIfade, false);
        kaydet(new HesapGecmisi.Kayit(soru, mIfade, System.currentTimeMillis()));
    }

    private void goster() {
        mEkran.yaz(mIfade.isEmpty() ? "0" : mIfade, onSonuc());
    }

    /** What the unfinished expression makes; a division by zero may still become 0,5 and is not judged yet. */
    private String onSonuc() {
        if (!LoxyHesap.islemVar(mIfade)) return "";
        try {
            BigDecimal v = LoxyHesap.hesapla(mIfade, mDerece);
            String s = v == null ? "" : LoxyHesap.sayi(v);
            return s.equals(mIfade) ? "" : s;
        } catch (LoxyHesap.Tanimsiz t) {
            return "";
        }
    }

    private void tazele() {
        if (mSoru == null) {
            goster();
        } else {
            mIfade = mSoru;
            mSoru = null;
            esittir();
        }
    }

    /** The operation that waits for its number stays lit. */
    private void dugmeler() {
        String son = mSoru == null && !mIfade.isEmpty() ? mIfade.substring(mIfade.length() - 1) : "";
        for (ParcaTus t : mIslemTuslari) t.setEtkin(son.equals(t.getTag()));
    }

    // ------------------------------------------------------------------ copying

    private void menu() {
        View kok = getRootView().findViewById(android.R.id.content);
        if (!(kok instanceof ViewGroup)) return;
        List<ParcaMenu.Oge> l = new ArrayList<>();
        if (!mIfade.isEmpty() && !mTanimsiz) {
            l.add(new ParcaMenu.Oge(getContext().getString(R.string.kopyala)).sembol(ParcaSembol.KOPYALA)
                    .eylem(this::kopyala));
        }
        ClipDescription d = pano().getPrimaryClipDescription();
        if (d != null && d.hasMimeType("text/*")) {
            l.add(new ParcaMenu.Oge(getContext().getString(R.string.yapistir)).sembol(ParcaSembol.YAPISTIR)
                    .eylem(this::yapistir));
        }
        if (!l.isEmpty()) ParcaMenu.goster(mEkran, (ViewGroup) kok, l, null, true);
    }

    private ClipboardManager pano() {
        return getContext().getSystemService(ClipboardManager.class);
    }

    void kopyala() {
        pano().setPrimaryClip(ClipData.newPlainText(getContext().getString(R.string.app_name),
                LoxyHesap.grupla(mIfade)));
        LoxyHaptics.toggle(this);
    }

    void yapistir() {
        ClipData d = pano().getPrimaryClip();
        String s = d == null || d.getItemCount() == 0 ? null : LoxyHesap.anla(d.getItemAt(0).coerceToText(getContext()));
        if (s == null) {
            LoxyHaptics.reject(this);
            return;
        }
        mIfade = mSoru == null && !mIfade.isEmpty() && LoxyHesap.islem(mIfade.charAt(mIfade.length() - 1))
                ? mIfade + s : s;
        mSoru = null;
        mTanimsiz = false;
        goster();
        dugmeler();
    }

    // ------------------------------------------------------------------ history

    private SharedPreferences depo() {
        return getContext().getSharedPreferences(DEPO, Context.MODE_PRIVATE);
    }

    private void oku() {
        mDerece = depo().getBoolean("derece", true);
        aciYaz();
        try {
            JSONArray a = new JSONArray(depo().getString(GECMIS, "[]"));
            for (int i = 0; i + 2 < a.length(); i += 3) {
                mKayitlar.add(new HesapGecmisi.Kayit(a.getString(i), a.getString(i + 1), a.getLong(i + 2)));
            }
        } catch (JSONException e) {
            mKayitlar.clear();
        }
        mGecmis.doldur(mKayitlar);
    }

    private void kaydet(HesapGecmisi.Kayit k) {
        mKayitlar.add(k);
        while (mKayitlar.size() > EN_COK) mKayitlar.remove(0);
        yazDepoya();
    }

    private void yazDepoya() {
        JSONArray a = new JSONArray();
        for (HesapGecmisi.Kayit k : mKayitlar) a.put(k.ifade).put(k.sonuc).put(k.an);
        depo().edit().putString(GECMIS, a.toString()).apply();
        mGecmis.doldur(mKayitlar);
        temizleGorunsun();
    }

    /** For pictures. */
    void resimdeKayitlar(List<HesapGecmisi.Kayit> l) {
        mKayitlar.clear();
        mKayitlar.addAll(l);
        mGecmis.doldur(mKayitlar);
        temizleGorunsun();
    }

    /** An old answer comes back: as the next number after an operation, else as the beginning of a new one. */
    private void geriGetir(HesapGecmisi.Kayit k) {
        boolean ekle = mSoru == null && !mIfade.isEmpty()
                && (LoxyHesap.islem(mIfade.charAt(mIfade.length() - 1)) || mIfade.endsWith("("));
        mIfade = ekle ? mIfade + k.sonuc : k.sonuc;
        mSoru = null;
        mTanimsiz = false;
        goster();
        dugmeler();
        gecmis(false);
    }

    private void silmeyiSor() {
        View kok = getRootView().findViewById(android.R.id.content);
        if (!(kok instanceof ViewGroup)) return;
        List<ParcaUyari.Dugme> d = new ArrayList<>();
        d.add(new ParcaUyari.Dugme(getContext().getString(R.string.vazgec), ParcaUyari.DugmeTuru.IPTAL, null));
        d.add(new ParcaUyari.Dugme(getContext().getString(R.string.gecmisi_sil), ParcaUyari.DugmeTuru.YIKICI, () -> {
            mKayitlar.clear();
            yazDepoya();
        }));
        ParcaUyari.uyari((ViewGroup) kok, getContext().getString(R.string.gecmisi_sil_soru), null, d, true);
    }

    boolean acik() {
        return mCek.value() > yol() * 0.5f;
    }

    void gecmis(boolean ac) {
        if (ac) mGecmis.sonaGit();
        mCek.animateTo(ac ? yol() : 0f);
    }

    /** For still pictures. */
    void resimde(float acilma) {
        mGecmis.sonaGit();
        mCek.snapTo(yol() * acilma);
    }

    // ------------------------------------------------------------------ state

    String[] durum() {
        return new String[] {mIfade, mSoru, mSonAdim, mTanimsiz ? "1" : ""};
    }

    void durum(String[] d) {
        mIfade = d == null || d[0] == null ? "" : d[0];
        mSoru = d == null ? null : d[1];
        mSonAdim = d == null || d[2] == null ? "" : d[2];
        mTanimsiz = d != null && "1".equals(d[3]);
        if (mSoru == null) {
            goster();
        } else {
            mEkran.sonuc(mSoru, mTanimsiz ? getContext().getString(R.string.tanimsiz) : mIfade, mTanimsiz);
        }
        dugmeler();
    }

    // ------------------------------------------------------------------ look

    HesapSayfasi koyu(Boolean k) {
        mKoyuZorla = k;
        mEkran.koyu(k);
        mGecmis.koyu(k);
        mGecmisDugmesi.koyu(k);
        mTemizle.koyu(k);
        for (ParcaTusTakimi t : new ParcaTusTakimi[] {mTuslar, mIslevler}) {
            for (int i = 0; t != null && i < t.getChildCount(); i++) ((ParcaTus) t.getChildAt(i)).koyu(k);
        }
        boyat();
        return this;
    }

    ParcaTus tus(int i) {
        return (ParcaTus) mTuslar.getChildAt(i);
    }

    HesapEkrani ekran() {
        return mEkran;
    }

    private void boyat() {
        boolean koyu = mKoyuZorla != null ? mKoyuZorla : LoxyDesign.theme(getContext()) != 0;
        LoxyColors.Ramp r = LoxyColors.ramp(koyu);
        mZemin = r.groupedBackground;
        setBackgroundColor(mZemin);
        mBaslik.setTextColor(r.labelPrimary);
    }

    void kenarlar(Insets i) {
        if (i.equals(mIc)) return;
        mIc = i;
        requestLayout();
    }

    // ------------------------------------------------------------------ places

    private int px(float dp) {
        return Math.round(dp * mDensity);
    }

    /** How far the page goes down: only the written number stays in view, at the bottom edge. */
    private float yol() {
        return Math.max(0f, getHeight() - mIc.bottom - px(20) - mEkran.getBottom());
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        final int w = MeasureSpec.getSize(wSpec);
        final int h = MeasureSpec.getSize(hSpec);
        final int ex = MeasureSpec.EXACTLY;
        final int ic = w - mIc.left - mIc.right;
        final int alt = mIc.bottom + px(mYatay ? 10 : 14);
        int ekranBoyu;
        if (mYatay) {
            ekranBoyu = Math.round((h - mIc.top - alt) * 0.30f);
            int tusBoyu = h - mIc.top - alt - ekranBoyu - px(8);
            int en = ic - 2 * px(16) - px(8);
            int sol = Math.round(en * 3 / 7f);
            mIslevler.measure(MeasureSpec.makeMeasureSpec(sol, ex), MeasureSpec.makeMeasureSpec(tusBoyu, ex));
            mTuslar.measure(MeasureSpec.makeMeasureSpec(en - sol, ex), MeasureSpec.makeMeasureSpec(tusBoyu, ex));
        } else {
            // the keys never take more than their circles, the number has the rest
            int enCok = Math.round((h - mIc.top - alt) * 0.64f);
            mTuslar.measure(MeasureSpec.makeMeasureSpec(ic - 2 * px(20), ex),
                    MeasureSpec.makeMeasureSpec(enCok, MeasureSpec.AT_MOST));
            ekranBoyu = h - mIc.top - alt - mTuslar.getMeasuredHeight() - px(22);
        }
        mEkran.measure(MeasureSpec.makeMeasureSpec(ic, ex), MeasureSpec.makeMeasureSpec(ekranBoyu, ex));
        int serbest = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        mGecmisDugmesi.measure(serbest, serbest);
        mTemizle.measure(serbest, serbest);
        mBaslik.measure(serbest, serbest);
        // the history ends where the number begins once the page is down
        int gorunen = Math.round(ekranBoyu - mEkran.yaziUstu());
        int gecmisBoyu = h - mIc.bottom - px(20) - gorunen - ustSerit();
        mGecmis.measure(MeasureSpec.makeMeasureSpec(ic, ex), MeasureSpec.makeMeasureSpec(Math.max(0, gecmisBoyu), ex));
        setMeasuredDimension(w, h);
    }

    private int ustSerit() {
        return mIc.top + px(mYatay ? 52 : 60);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        final int h = b - t;
        final int x = mIc.left;
        final int alt = mIc.bottom + px(mYatay ? 10 : 14);
        mEkran.layout(x, mIc.top, x + mEkran.getMeasuredWidth(), mIc.top + mEkran.getMeasuredHeight());
        int ty = h - alt - mTuslar.getMeasuredHeight();
        if (mIslevler != null) {
            int sx = x + px(16);
            mIslevler.layout(sx, ty, sx + mIslevler.getMeasuredWidth(), ty + mIslevler.getMeasuredHeight());
            sx += mIslevler.getMeasuredWidth() + px(8);
            mTuslar.layout(sx, ty, sx + mTuslar.getMeasuredWidth(), ty + mTuslar.getMeasuredHeight());
        } else {
            int sx = x + px(20);
            mTuslar.layout(sx, ty, sx + mTuslar.getMeasuredWidth(), ty + mTuslar.getMeasuredHeight());
        }
        mGecmis.layout(x, ustSerit(), x + mGecmis.getMeasuredWidth(), ustSerit() + mGecmis.getMeasuredHeight());
        int dy = mIc.top + (px(56) - mGecmisDugmesi.getMeasuredHeight()) / 2;
        int sag = r - l - mIc.right - px(12);
        // lying, the number stands as high as the button: that one goes to the other side
        int gx = mYatay ? x + px(12) : sag - mGecmisDugmesi.getMeasuredWidth();
        mGecmisDugmesi.layout(gx, dy, gx + mGecmisDugmesi.getMeasuredWidth(), dy + mGecmisDugmesi.getMeasuredHeight());
        int cy = mGecmisDugmesi.getTop() + mGecmisDugmesi.getMeasuredHeight() / 2;
        if (!mYatay) sag = gx;
        mTemizle.layout(sag - mTemizle.getMeasuredWidth(), cy - mTemizle.getMeasuredHeight() / 2, sag,
                cy - mTemizle.getMeasuredHeight() / 2 + mTemizle.getMeasuredHeight());
        int bx = mYatay ? mGecmisDugmesi.getRight() + px(4) : x + px(24);
        mBaslik.layout(bx, cy - mBaslik.getMeasuredHeight() / 2, bx + mBaslik.getMeasuredWidth(),
                cy - mBaslik.getMeasuredHeight() / 2 + mBaslik.getMeasuredHeight());
        yerinde();
    }

    /** The rows come down from behind the heading: the page's own ground lies over them there. */
    @Override
    protected boolean drawChild(Canvas c, View v, long an) {
        boolean ciz = super.drawChild(c, v, an);
        if (v != mGecmis || v.getVisibility() != VISIBLE) return ciz;
        int ust = ustSerit();
        int gecis = px(22);
        if (mPerde == null) mPerde = new Paint();
        mPerde.setShader(new LinearGradient(0, ust, 0, ust + gecis, mZemin, mZemin & 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, getWidth(), ust + gecis, mPerde);
        return ciz;
    }

    /** Everything on its place for the present pull. */
    private void yerinde() {
        final float yol = yol();
        final float v = mCek.value();
        final float p = yol <= 0f ? 0f : Math.max(0f, Math.min(1f, v / yol));
        mEkran.setTranslationY(v);
        mTuslar.setTranslationY(v);
        if (mIslevler != null) mIslevler.setTranslationY(v);
        mGecmis.setTranslationY(v - yol);
        // the history shows itself when there is room for it, not behind the number
        final float g = Math.max(0f, Math.min(1f, (p - 0.15f) / 0.6f));
        mGecmis.setAlpha(g);
        mGecmis.setVisibility(p > 0.001f ? VISIBLE : INVISIBLE);
        mBaslik.setAlpha(g);
        mBaslik.setTranslationY((1f - g) * -px(10));
        mTemizle.setAlpha(g);
        temizleGorunsun();
        boolean kapat = p > 0.5f;
        if (!Boolean.valueOf(kapat).equals(mGecmisDugmesi.getTag())) {
            mGecmisDugmesi.setTag(kapat);
            mGecmisDugmesi.sembol(kapat ? ParcaSembol.KAPAT : ParcaSembol.GECMIS)
                    .aciklama(getContext().getString(kapat ? R.string.kapat : R.string.gecmis));
            if (mAcilinca != null) mAcilinca.run();
        }
    }

    /** Told when the history is open or closed again (the back gesture closes it first). */
    void gecmisDegisince(Runnable r) {
        mAcilinca = r;
    }

    private void temizleGorunsun() {
        mTemizle.setVisibility(mTemizle.getAlpha() > 0.01f && !mKayitlar.isEmpty() ? VISIBLE : INVISIBLE);
    }

    // ------------------------------------------------------------------ pulling

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mBasX = e.getX();
                mBasY = e.getY();
                mCekiyor = false;
                olc(e, true);
                return false;
            case MotionEvent.ACTION_MOVE: {
                olc(e, false);
                float dx = e.getX() - mBasX;
                float dy = e.getY() - mBasY;
                if (Math.abs(dy) < mSlop || Math.abs(dy) < Math.abs(dx) * 1.2f) return false;
                boolean acik = acik();
                boolean ekranda = mBasY >= mEkran.getTop() + mEkran.getTranslationY()
                        && mBasY < mEkran.getBottom() + mEkran.getTranslationY();
                boolean olur = acik ? dy < 0 && (ekranda || mGecmis.sonda()) : dy > 0 && ekranda;
                if (!olur) return false;
                basla(e);
                return true;
            }
            default:
                birakHiz();
                return false;
        }
    }

    private void basla(MotionEvent e) {
        mCekiyor = true;
        mBasY = e.getY();
        mCek0 = mCek.value();
        if (!acik()) mGecmis.sonaGit();
        getParent().requestDisallowInterceptTouchEvent(true);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        olc(e, false);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                return true;
            case MotionEvent.ACTION_MOVE: {
                if (!mCekiyor) return true;
                float v = mCek0 + e.getY() - mBasY;
                float yol = yol();
                // past either end the page follows ever less
                if (v < 0f) v *= 0.25f;
                else if (v > yol) v = yol + (v - yol) * 0.25f;
                mCek.snapTo(v);
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                if (mCekiyor) {
                    mHiz.computeCurrentVelocity(1000);
                    float hiz = mHiz.getYVelocity();
                    boolean ac = mCek.value() + hiz * 0.18f > yol() * 0.5f;
                    mCek.kick(hiz);
                    mCek.animateTo(ac ? yol() : 0f);
                    LoxyHaptics.tick(this);
                }
                mCekiyor = false;
                birakHiz();
                return true;
            }
            default:
                return true;
        }
    }

    private void olc(MotionEvent e, boolean yeni) {
        if (yeni) birakHiz();
        if (mHiz == null) mHiz = VelocityTracker.obtain();
        mHiz.addMovement(e);
    }

    private void birakHiz() {
        if (mHiz != null) mHiz.recycle();
        mHiz = null;
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        mCek.stop();
        birakHiz();
    }
}
