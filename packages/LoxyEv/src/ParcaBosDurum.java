/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.net.Uri;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;

/**
 * Empty state (item 159.3, "Boş durum: glif + başlık + açıklama + düğme"): what a screen shows when it has nothing
 * real to show — a large symbol, a title, a line that says honestly why, and (when the user can change that) a
 * button that goes to the exact Settings page.
 *
 * <p>This is how Loxy keeps its "no made-up content" rule: a list without access to the data does not fill itself
 * with examples, it says "Bildirimlere erişim yok" and offers "Erişim ver". The pieces come in on springs one after
 * another — the symbol swells in and plays its own animation, the title and the line rise a little and clear.
 *
 * <p>Ready-made honest states: {@link #bildirimErisimi}, {@link #kullanimErisimi}, {@link #ayarYazma},
 * {@link #izin} (an app's own permission page), {@link #bos} (nothing yet).
 */
public class ParcaBosDurum extends LinearLayout {

    private final float d;
    private final SembolGorunumu mSembol;
    private final TextView mBaslik;
    private final TextView mAciklama;
    private final ParcaDugme mDugme;
    private final LoxySpringValue mGiris;
    private Boolean mKoyu;
    private Runnable mEylem;

    public ParcaBosDurum(Context c) {
        this(c, null);
    }

    public ParcaBosDurum(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        int yatay = Math.round(32 * d);
        setPadding(yatay, Math.round(28 * d), yatay, Math.round(28 * d));
        mSembol = new SembolGorunumu(c);
        addView(mSembol, new LayoutParams(Math.round(58 * d), Math.round(58 * d)));
        mBaslik = new TextView(c);
        ParcaYazi.uygula(mBaslik, ParcaYazi.Stil.BASLIK3);
        mBaslik.setGravity(Gravity.CENTER);
        LayoutParams lb = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        lb.topMargin = Math.round(14 * d);
        addView(mBaslik, lb);
        mAciklama = new TextView(c);
        ParcaYazi.uygula(mAciklama, ParcaYazi.Stil.ALT_BASLIK);
        mAciklama.setGravity(Gravity.CENTER);
        mAciklama.setLineSpacing(2 * d, 1f);
        LayoutParams la = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        la.topMargin = Math.round(6 * d);
        addView(mAciklama, la);
        mDugme = new ParcaDugme(c).tur(ParcaDugme.Tur.BIRINCIL).boy(ParcaDugme.Boy.ORTA);
        mDugme.setOnClickListener(v -> {
            if (mEylem != null) mEylem.run();
        });
        LayoutParams ld = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        ld.topMargin = Math.round(20 * d);
        addView(mDugme, ld);
        mDugme.setVisibility(GONE);
        mGiris = new LoxySpringValue(1f, ParcaYay.uygun(c, ParcaYay.APPLE_SMOOTH), (v, h, s) -> girisUygula(v));
        renkleriUygula();
    }

    // ------------------------------------------------------------------ API (chainable)

    public ParcaBosDurum sembol(int id) {
        mSembol.sembol(id);
        return this;
    }

    public ParcaBosDurum baslik(CharSequence b) {
        mBaslik.setText(b);
        mBaslik.setVisibility(TextUtils.isEmpty(b) ? GONE : VISIBLE);
        return this;
    }

    public ParcaBosDurum aciklama(CharSequence a) {
        mAciklama.setText(a);
        mAciklama.setVisibility(TextUtils.isEmpty(a) ? GONE : VISIBLE);
        return this;
    }

    /** The button: [yazi] and what it does; null hides it. */
    public ParcaBosDurum dugme(String yazi, Runnable eylem) {
        mEylem = eylem;
        if (yazi == null) {
            mDugme.setVisibility(GONE);
        } else {
            mDugme.yazi(yazi);
            mDugme.setVisibility(VISIBLE);
        }
        return this;
    }

    /** The button opens [niyet] (a Settings page). */
    public ParcaBosDurum ayarDugmesi(String yazi, Intent niyet) {
        return dugme(yazi, () -> ac(getContext(), niyet));
    }

    public ParcaBosDurum koyu(Boolean koyu) {
        mKoyu = koyu;
        mDugme.koyu(koyu);
        mSembol.invalidate();
        renkleriUygula();
        return this;
    }

    /** Plays the entrance (when the state is shown). */
    public void oynat() {
        mGiris.snapTo(0f);
        girisUygula(0f);
        mGiris.animateTo(1f);
        mSembol.oynat();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!ParcaYay.hareketAzalt(getContext())) oynat();
    }

    // ------------------------------------------------------------------ honest ready-made states

    /** Notification access is not given: says so and opens the listener access page. */
    public static ParcaBosDurum bildirimErisimi(Context c) {
        return new ParcaBosDurum(c).sembol(ParcaSembol.ZIL).baslik("Bildirimlere erişim yok")
                .aciklama("Bildirimleri burada göstermek için Ayarlar'da bu uygulamaya bildirim erişimi ver.")
                .ayarDugmesi("Erişim ver", new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
    }

    /** Usage access is not given (screen time and recent apps need it). */
    public static ParcaBosDurum kullanimErisimi(Context c) {
        return new ParcaBosDurum(c).sembol(ParcaSembol.KUM_SAATI).baslik("Kullanım verisine erişim yok")
                .aciklama("Ekran süresini ve son kullanılan uygulamaları göstermek için kullanım erişimi gerekiyor.")
                .ayarDugmesi("Erişim ver", new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
    }

    /** Write-settings is not given (changing brightness, rotation and the like needs it). */
    public static ParcaBosDurum ayarYazma(Context c) {
        Intent i = new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,
                Uri.parse("package:" + c.getPackageName()));
        return new ParcaBosDurum(c).sembol(ParcaSembol.KILIT).baslik("Ayarları değiştirme izni yok")
                .aciklama("Parlaklık ve ekran döndürme gibi ayarları buradan değiştirmek için izin ver.")
                .ayarDugmesi("İzin ver", i);
    }

    /** A runtime permission ([neden] says what for) is not given: opens the app's own page. */
    public static ParcaBosDurum izin(Context c, int sembol, String baslik, String neden) {
        Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + c.getPackageName()));
        return new ParcaBosDurum(c).sembol(sembol).baslik(baslik).aciklama(neden).ayarDugmesi("Ayarları aç", i);
    }

    /** Nothing yet (no button): an empty list that has access but no items. */
    public static ParcaBosDurum bos(Context c, int sembol, String baslik, String aciklama) {
        return new ParcaBosDurum(c).sembol(sembol).baslik(baslik).aciklama(aciklama);
    }

    /** Opens [niyet] as a new task; falls back to the Settings home when the page is not there. */
    public static void ac(Context c, Intent niyet) {
        try {
            c.startActivity(new Intent(niyet).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (ActivityNotFoundException | SecurityException e) {
            try {
                c.startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (ActivityNotFoundException ignored) {
                // no Settings app at all: nothing to open
            }
        }
    }

    // ------------------------------------------------------------------ inside

    private boolean koyu() {
        if (mKoyu != null) return mKoyu;
        int m = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return m == Configuration.UI_MODE_NIGHT_YES;
    }

    private void renkleriUygula() {
        LoxyColors.Ramp r = LoxyColors.ramp(koyu());
        mBaslik.setTextColor(r.labelPrimary);
        mAciklama.setTextColor(r.labelSecondary);
    }

    /** [v] 0..1: the title and line rise 10 dp and clear, the button a beat after. */
    private void girisUygula(float v) {
        float k1 = Math.max(0f, Math.min(1f, (v - 0.1f) / 0.9f));
        float k2 = Math.max(0f, Math.min(1f, (v - 0.25f) / 0.75f));
        mBaslik.setAlpha(k1);
        mBaslik.setTranslationY((1f - k1) * 10 * d);
        mAciklama.setAlpha(k1);
        mAciklama.setTranslationY((1f - k1) * 12 * d);
        mDugme.setAlpha(k2);
        mDugme.setTranslationY((1f - k2) * 14 * d);
        float s = 0.6f + 0.4f * v;
        mSembol.setScaleX(s);
        mSembol.setScaleY(s);
        mSembol.setAlpha(Math.min(1f, v * 1.6f));
    }

    /** The large symbol, in the tertiary label colour, with its own animation. */
    private final class SembolGorunumu extends View {
        private ParcaSembol mCizim;

        SembolGorunumu(Context c) {
            super(c);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void sembol(int id) {
            if (mCizim != null) mCizim.setCallback(null);
            mCizim = ParcaSembol.of(id, ParcaSembol.Agirlik.ORTA);
            mCizim.setCallback(this);
            invalidate();
        }

        void oynat() {
            if (mCizim != null) mCizim.oynat(this);
        }

        @Override
        protected boolean verifyDrawable(android.graphics.drawable.Drawable who) {
            return who == mCizim || super.verifyDrawable(who);
        }

        @Override
        protected void onDraw(Canvas c) {
            if (mCizim == null) return;
            mCizim.setTint(LoxyColors.ramp(koyu()).labelTertiary);
            mCizim.setBounds(0, 0, getWidth(), getHeight());
            mCizim.draw(c);
        }
    }

    static float sp(Context c, float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, c.getResources().getDisplayMetrics());
    }
}
