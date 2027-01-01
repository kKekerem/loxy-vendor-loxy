/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;

import java.util.function.BooleanSupplier;

/**
 * Permission request page (item 159.5, "\"Yenilikler\" ve izin isteği sayfaları"): before the system's own
 * permission dialog (or the special-access page in Settings), a page that says plainly what is asked for and why —
 * a symbol in a tinted circle, a title, the reason, what it will and will not be used for — with "İzin ver" and
 * "Şimdi değil".
 *
 * <p>It checks the real state: when the permission is already given it says so (a green tick, the button turns
 * into "Verildi" and is disabled); when the user comes back from Settings (window focus) it checks again. Two
 * kinds: {@link #calismaZamani} for runtime permissions (the system dialog asks; the activity must forward
 * {@code onRequestPermissionsResult} to {@link #sonuc}) and {@link #ozelErisim} for special access such as
 * notification access or usage access (the exact Settings page opens; nothing is granted behind the user's back).
 */
public class ParcaIzinIstegi extends LinearLayout {

    private final float d;
    private final Rozet mRozet;
    private final TextView mBaslik;
    private final TextView mNeden;
    private final LinearLayout mMaddeler;
    private final ParcaDugme mIzin;
    private final ParcaDugme mSonra;
    private BooleanSupplier mVerildiMi;
    private Runnable mIste;
    private Runnable mSonraEylem;
    private Runnable mVerilince;
    private boolean mSonDurum;
    private Boolean mKoyu;

    public ParcaIzinIstegi(Context c) {
        this(c, null);
    }

    public ParcaIzinIstegi(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        int yatay = Math.round(28 * d);
        setPadding(yatay, Math.round(36 * d), yatay, Math.round(24 * d));
        mRozet = new Rozet(c);
        addView(mRozet, new LayoutParams(Math.round(84 * d), Math.round(84 * d)));
        mBaslik = new TextView(c);
        ParcaYazi.uygula(mBaslik, ParcaYazi.Stil.BASLIK1);
        mBaslik.setGravity(Gravity.CENTER);
        LayoutParams bl = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        bl.topMargin = Math.round(18 * d);
        addView(mBaslik, bl);
        mNeden = new TextView(c);
        ParcaYazi.uygula(mNeden, ParcaYazi.Stil.GOVDE);
        mNeden.setGravity(Gravity.CENTER);
        mNeden.setLineSpacing(2 * d, 1f);
        LayoutParams nl = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        nl.topMargin = Math.round(10 * d);
        addView(mNeden, nl);
        mMaddeler = new LinearLayout(c);
        mMaddeler.setOrientation(VERTICAL);
        LayoutParams ml = new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f);
        ml.topMargin = Math.round(24 * d);
        addView(mMaddeler, ml);
        mIzin = new ParcaDugme(c).tur(ParcaDugme.Tur.BIRINCIL).boy(ParcaDugme.Boy.BUYUK).yazi("İzin ver")
                .tamGenislik(true);
        mIzin.setOnClickListener(v -> {
            if (mIste != null && !durum()) mIste.run();
        });
        LayoutParams il = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        il.topMargin = Math.round(16 * d);
        addView(mIzin, il);
        mSonra = new ParcaDugme(c).tur(ParcaDugme.Tur.DUZ).boy(ParcaDugme.Boy.ORTA).yazi("Şimdi değil")
                .tamGenislik(true);
        mSonra.setOnClickListener(v -> {
            if (mSonraEylem != null) mSonraEylem.run();
        });
        LayoutParams sl = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        sl.topMargin = Math.round(4 * d);
        addView(mSonra, sl);
        renkleriUygula();
    }

    // ------------------------------------------------------------------ the two kinds

    /** A runtime permission ([izin], e.g. READ_CONTACTS): "İzin ver" shows the system dialog. */
    public static ParcaIzinIstegi calismaZamani(Activity a, String izin, int istekKodu, int sembol, int[] renk,
            String baslik, String neden) {
        ParcaIzinIstegi p = new ParcaIzinIstegi(a);
        p.mRozet.ayarla(sembol, renk);
        p.mBaslik.setText(baslik);
        p.mNeden.setText(neden);
        p.mVerildiMi = () -> a.checkSelfPermission(izin) == PackageManager.PERMISSION_GRANTED;
        p.mIste = () -> a.requestPermissions(new String[] {izin}, istekKodu);
        p.guncelle(false);
        return p;
    }

    /** A special access ([ayar] its Settings page; [verildiMi] reads the real state). */
    public static ParcaIzinIstegi ozelErisim(Context c, Intent ayar, BooleanSupplier verildiMi, int sembol,
            int[] renk, String baslik, String neden) {
        ParcaIzinIstegi p = new ParcaIzinIstegi(c);
        p.mRozet.ayarla(sembol, renk);
        p.mBaslik.setText(baslik);
        p.mNeden.setText(neden);
        p.mVerildiMi = verildiMi;
        p.mIste = () -> ParcaBosDurum.ac(c, ayar);
        p.mIzin.yazi("Ayarlar'da aç");
        p.guncelle(false);
        return p;
    }

    // ------------------------------------------------------------------ API (chainable)

    /** A line under the reason: [kullanilir] true "used for", false "never used for". */
    public ParcaIzinIstegi madde(boolean kullanilir, String yazi) {
        LinearLayout s = new LinearLayout(getContext());
        s.setOrientation(HORIZONTAL);
        s.setGravity(Gravity.CENTER_VERTICAL);
        s.setPadding(0, Math.round(6 * d), 0, Math.round(6 * d));
        Isaret i = new Isaret(getContext(), kullanilir);
        LayoutParams il = new LayoutParams(Math.round(22 * d), Math.round(22 * d));
        il.setMarginEnd(Math.round(12 * d));
        s.addView(i, il);
        TextView t = new TextView(getContext());
        ParcaYazi.uygula(t, ParcaYazi.Stil.ALT_BASLIK);
        t.setText(yazi);
        t.setTextColor(LoxyColors.ramp(koyu()).labelPrimary);
        s.addView(t, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        s.setContentDescription((kullanilir ? "Kullanılır: " : "Kullanılmaz: ") + yazi);
        mMaddeler.addView(s);
        return this;
    }

    public ParcaIzinIstegi sonra(Runnable r) {
        mSonraEylem = r;
        return this;
    }

    /** Runs once when the permission becomes given (here or in Settings). */
    public ParcaIzinIstegi verilince(Runnable r) {
        mVerilince = r;
        return this;
    }

    public ParcaIzinIstegi koyu(Boolean k) {
        mKoyu = k;
        mIzin.koyu(k);
        mSonra.koyu(k);
        renkleriUygula();
        return this;
    }

    /** Forward the activity's permission result here. */
    public void sonuc(int istekKodu, String[] izinler, int[] sonuclar) {
        guncelle(true);
    }

    /** Whether it is given now. */
    public boolean durum() {
        return mVerildiMi != null && mVerildiMi.getAsBoolean();
    }

    /** Reads the real state again and shows it ([yayla]: the tick animates in). */
    public void guncelle(boolean yayla) {
        boolean v = durum();
        if (v) {
            mIzin.yazi("Verildi").sembol(ParcaSembol.ONAY);
            mIzin.setEnabled(false);
            mSonra.setVisibility(GONE);
        } else {
            mIzin.setEnabled(true);
            mSonra.setVisibility(VISIBLE);
        }
        mRozet.verildi(v, yayla);
        if (v && !mSonDurum && mVerilince != null && yayla) mVerilince.run();
        mSonDurum = v;
        setStateDescription(v ? "İzin verildi" : "İzin verilmedi");
    }

    @Override
    public void onWindowFocusChanged(boolean odak) {
        super.onWindowFocusChanged(odak);
        // back from Settings or the system dialog
        if (odak) guncelle(true);
    }

    private boolean koyu() {
        if (mKoyu != null) return mKoyu;
        int m = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return m == Configuration.UI_MODE_NIGHT_YES;
    }

    private void renkleriUygula() {
        LoxyColors.Ramp r = LoxyColors.ramp(koyu());
        mBaslik.setTextColor(r.labelPrimary);
        mNeden.setTextColor(r.labelSecondary);
        mRozet.mKoyu = koyu();
        mRozet.invalidate();
    }

    // ------------------------------------------------------------------ drawn pieces

    /** The symbol in a tinted circle; a green tick badge swells in when given. */
    private static final class Rozet extends View {
        private final float d;
        private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final LoxySpringValue mOnay;
        private ParcaSembol mSembol;
        private final ParcaSembol mTik = ParcaSembol.of(ParcaSembol.ONAY, ParcaSembol.Agirlik.KALIN);
        private int[] mRenk = ParcaVurgu.cift(getContext());
        boolean mKoyu;

        Rozet(Context c) {
            super(c);
            d = getResources().getDisplayMetrics().density;
            mOnay = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.SISME), (v, h, s) -> invalidate());
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void ayarla(int sembol, int[] renk) {
            mSembol = ParcaSembol.of(sembol, ParcaSembol.Agirlik.YARI_KALIN);
            mSembol.setCallback(this);
            mRenk = renk;
            invalidate();
        }

        void verildi(boolean v, boolean yayla) {
            if (yayla) mOnay.animateTo(v ? 1f : 0f);
            else mOnay.snapTo(v ? 1f : 0f);
        }

        @Override
        protected boolean verifyDrawable(android.graphics.drawable.Drawable who) {
            return who == mSembol || super.verifyDrawable(who);
        }

        @Override
        protected void onDraw(Canvas c) {
            float r = Math.min(getWidth(), getHeight()) / 2f;
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            int renk = LoxyColors.pick(mRenk, mKoyu);
            mBoya.setColor(renk);
            ParcaKenar.daireGovde(c, cx, cy, r, mBoya, mKoyu, d);
            if (mSembol != null) {
                float s = r * 1.05f;
                mSembol.setTint(LoxyColors.onColor(renk));
                mSembol.setBounds(Math.round(cx - s / 2f), Math.round(cy - s / 2f), Math.round(cx + s / 2f),
                        Math.round(cy + s / 2f));
                mSembol.draw(c);
            }
            float o = Math.max(0f, mOnay.value());
            if (o > 0.01f) {
                float br = r * 0.36f * Math.min(1.15f, o);
                float bx = cx + r * 0.7f;
                float by = cy + r * 0.7f;
                mBoya.setColor(mKoyu ? 0xFF000000 : 0xFFFFFFFF);
                c.drawCircle(bx, by, br + 3 * d, mBoya);
                mBoya.setColor(LoxyColors.pick(LoxyColors.GREEN, mKoyu));
                ParcaKenar.daireGovde(c, bx, by, br, mBoya, mKoyu, d);
                float ts = br * 1.1f;
                mTik.setTint(0xFFFFFFFF);
                mTik.setBounds(Math.round(bx - ts / 2f), Math.round(by - ts / 2f), Math.round(bx + ts / 2f),
                        Math.round(by + ts / 2f));
                mTik.draw(c);
            }
        }
    }

    /** A green tick (used for) or a grey cross (never used for). */
    private static final class Isaret extends View {
        private final ParcaSembol mS;
        private final boolean mEvet;

        Isaret(Context c, boolean evet) {
            super(c);
            mEvet = evet;
            mS = ParcaSembol.of(evet ? ParcaSembol.ONAY : ParcaSembol.KAPAT, ParcaSembol.Agirlik.YARI_KALIN);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override
        protected void onDraw(Canvas c) {
            boolean koyu = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                    == Configuration.UI_MODE_NIGHT_YES;
            mS.setTint(mEvet ? LoxyColors.pick(LoxyColors.GREEN, koyu) : LoxyColors.ramp(koyu).labelTertiary);
            mS.setBounds(0, 0, getWidth(), getHeight());
            mS.draw(c);
        }
    }
}
