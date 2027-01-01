/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.anaekran;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.parca.ParcaAltSayfa;
import com.loxy.parca.ParcaDugme;
import com.loxy.parca.ParcaMenu;
import com.loxy.parca.ParcaOnay;
import com.loxy.parca.ParcaSembol;
import com.loxy.parca.ParcaYay;
import com.loxy.parca.ParcaYazi;

import java.util.ArrayList;
import java.util.List;
import com.loxy.common.LoxySquircle;

/**
 * The notes widget's sheet: the user's own list, written and ticked right on the home screen. A floating glass
 * sheet (THE glass) rises with a spring; a capsule field writes a new note (Enter adds it), each note has the round
 * tick of the parts library, a long press offers "Düzenle" / "Sil", and "Tamamlananları sil" clears the ticked ones.
 * The scrim behind dims the home screen and closes the sheet on a tap.
 */
public final class EvNotSayfasi extends FrameLayout implements EvVeri.Dinleyici {

    private final float d;
    private final EvNotlar mNotlar;
    private final EvVeri mVeri;
    private final ParcaAltSayfa mSayfa;
    private final LinearLayout mListe;
    private final EditText mAlan;
    private final ParcaDugme mTemizle;
    private final TextView mBosYazi;
    private final LoxySpringValue mKarart;
    private final Paint mKarartP = new Paint();
    private long mDuzenlenen = -1;
    private Runnable mKapaninca;

    public EvNotSayfasi(Context c, EvVeri veri) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        mVeri = veri;
        mNotlar = veri.notlar;
        setWillNotDraw(false);
        mKarart = new LoxySpringValue(0f, ParcaYay.APPLE_SMOOTH, (v, hz, s) -> invalidate());

        mSayfa = new ParcaAltSayfa(c).duraklar(0.62f, 0.92f).yuzen(true).koyu(true);
        mSayfa.setLiquidGlass(true);
        mSayfa.setDinleyici(new ParcaAltSayfa.Dinleyici() {
            @Override
            public void konum(ParcaAltSayfa s, float yukseklik, float oran) {
                mKarart.snapTo(Math.min(1f, oran / 0.62f));
            }

            @Override
            public void kapandi(ParcaAltSayfa s) {
                klavyeyiKapat();
                if (mKapaninca != null) mKapaninca.run();
            }
        });

        LinearLayout govde = new LinearLayout(c);
        govde.setOrientation(LinearLayout.VERTICAL);
        int ic = dp(20);
        govde.setPadding(ic, dp(22), ic, dp(16));

        // title row: "Notlar" and "Bitti"
        FrameLayout ust = new FrameLayout(c);
        TextView baslik = new TextView(c);
        baslik.setText("Notlar");
        baslik.setTextColor(0xFFFFFFFF);
        baslik.setTypeface(ParcaYazi.yuz(700));
        baslik.setTextSize(TypedValue.COMPLEX_UNIT_DIP, ParcaYazi.Stil.BASLIK1.sp);
        ust.addView(baslik, new LayoutParams(-2, -2, Gravity.START | Gravity.CENTER_VERTICAL));
        ParcaDugme bitti = new ParcaDugme(c).tur(ParcaDugme.Tur.IKINCIL).boy(ParcaDugme.Boy.KUCUK).yazi("Bitti")
                .koyu(true);
        bitti.setLiquidGlass(true);
        bitti.setOnClickListener(v -> kapat());
        ust.addView(bitti, new LayoutParams(-2, -2, Gravity.END | Gravity.CENTER_VERTICAL));
        govde.addView(ust, new LinearLayout.LayoutParams(-1, -2));

        // the field: a capsule, Enter adds
        LinearLayout giris = new LinearLayout(c);
        giris.setOrientation(LinearLayout.HORIZONTAL);
        giris.setGravity(Gravity.CENTER_VERTICAL);
        mAlan = new EditText(c);
        mAlan.setHint("Yeni not");
        mAlan.setHintTextColor(0x80FFFFFF);
        mAlan.setTextColor(0xFFFFFFFF);
        mAlan.setTypeface(ParcaYazi.yuz(500));
        mAlan.setTextSize(TypedValue.COMPLEX_UNIT_DIP, ParcaYazi.Stil.GOVDE.sp);
        mAlan.setSingleLine(true);
        mAlan.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        mAlan.setImeOptions(EditorInfo.IME_ACTION_DONE);
        mAlan.setBackground(new Kapsul(0x24FFFFFF));
        mAlan.setPadding(dp(18), 0, dp(18), 0);
        mAlan.setOnEditorActionListener((v, eylem, olay) -> {
            if (eylem == EditorInfo.IME_ACTION_DONE || (olay != null && olay.getKeyCode() == KeyEvent.KEYCODE_ENTER
                    && olay.getAction() == KeyEvent.ACTION_DOWN)) {
                gonder();
                return true;
            }
            return false;
        });
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(0, dp(46), 1f);
        giris.addView(mAlan, ap);
        ParcaDugme ekle = new ParcaDugme(c).tur(ParcaDugme.Tur.DAIRE_BIRINCIL).boy(ParcaDugme.Boy.ORTA)
                .sembol(ParcaSembol.ARTI).aciklama("Ekle").koyu(true);
        ekle.setLiquidGlass(true);
        ekle.setOnClickListener(v -> gonder());
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(dp(46), dp(46));
        ep.leftMargin = dp(10);
        giris.addView(ekle, ep);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-1, -2);
        gp.topMargin = dp(16);
        govde.addView(giris, gp);

        // the list
        ScrollView kaydir = new ScrollView(c);
        kaydir.setVerticalScrollBarEnabled(false);
        kaydir.setOverScrollMode(OVER_SCROLL_NEVER);
        mListe = new LinearLayout(c);
        mListe.setOrientation(LinearLayout.VERTICAL);
        kaydir.addView(mListe, new ScrollView.LayoutParams(-1, -2));
        LinearLayout.LayoutParams kp = new LinearLayout.LayoutParams(-1, 0, 1f);
        kp.topMargin = dp(12);
        govde.addView(kaydir, kp);

        mBosYazi = new TextView(c);
        mBosYazi.setText("Henüz not yok. Yukarıya yaz, Enter ile ekle.");
        mBosYazi.setTextColor(0x99FFFFFF);
        mBosYazi.setTypeface(ParcaYazi.yuz(500));
        mBosYazi.setTextSize(TypedValue.COMPLEX_UNIT_DIP, ParcaYazi.Stil.ALT_BASLIK.sp);
        mBosYazi.setPadding(dp(4), dp(18), dp(4), dp(18));

        mTemizle = new ParcaDugme(c).tur(ParcaDugme.Tur.DUZ).boy(ParcaDugme.Boy.KUCUK)
                .yazi("Tamamlananları sil").koyu(true);
        mTemizle.setOnClickListener(v -> mNotlar.tamamlananlariSil());
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2);
        tp.gravity = Gravity.CENTER_HORIZONTAL;
        tp.topMargin = dp(6);
        govde.addView(mTemizle, tp);

        mSayfa.addView(govde, new LayoutParams(-1, -1));
        addView(mSayfa, new LayoutParams(-1, -1));
        yenile();
    }

    /** Runs [r] once the sheet has closed (the host removes the view). */
    public void setKapaninca(Runnable r) {
        mKapaninca = r;
    }

    public void ac() {
        mSayfa.ac(0);
        mKarart.animateTo(1f);
    }

    public void kapat() {
        klavyeyiKapat();
        mSayfa.kapat();
        mKarart.animateTo(0f);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        mVeri.ekle(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        mVeri.cikar(this);
        super.onDetachedFromWindow();
    }

    @Override
    public void evVerisiDegisti() {
        yenile();
    }

    @Override
    protected void onDraw(Canvas c) {
        float k = Math.max(0f, Math.min(1f, mKarart.value()));
        if (k > 0.001f) {
            mKarartP.setColor(0xFF000000);
            mKarartP.setAlpha(Math.round(110 * k));
            c.drawRect(0, 0, getWidth(), getHeight(), mKarartP);
        }
        super.onDraw(c);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        // a tap on the scrim (outside the sheet) closes it
        if (e.getActionMasked() == MotionEvent.ACTION_UP && e.getY() < getHeight() - mSayfa.yukseklik()) {
            kapat();
        }
        return true;
    }

    private void gonder() {
        String t = mAlan.getText().toString();
        if (t.trim().isEmpty()) return;
        if (mDuzenlenen >= 0) {
            mNotlar.degistir(mDuzenlenen, t);
            mDuzenlenen = -1;
            mAlan.setHint("Yeni not");
        } else {
            mNotlar.ekle(t);
        }
        mAlan.setText("");
    }

    private void klavyeyiKapat() {
        InputMethodManager imm = getContext().getSystemService(InputMethodManager.class);
        if (imm != null) imm.hideSoftInputFromWindow(mAlan.getWindowToken(), 0);
        mAlan.clearFocus();
    }

    /** Rebuilds the rows from the notes. */
    private void yenile() {
        mListe.removeAllViews();
        List<EvNotlar.Not> l = mNotlar.liste();
        if (l.isEmpty()) {
            mListe.addView(mBosYazi, new LinearLayout.LayoutParams(-1, -2));
        }
        boolean tamamVar = false;
        for (EvNotlar.Not n : l) {
            mListe.addView(satir(n), new LinearLayout.LayoutParams(-1, dp(52)));
            if (n.tamam) tamamVar = true;
        }
        mTemizle.setVisibility(tamamVar ? VISIBLE : GONE);
    }

    private View satir(EvNotlar.Not n) {
        Context c = getContext();
        LinearLayout s = new LinearLayout(c);
        s.setOrientation(LinearLayout.HORIZONTAL);
        s.setGravity(Gravity.CENTER_VERTICAL);
        ParcaOnay o = new ParcaOnay(c);
        o.setBicim(ParcaOnay.Bicim.DAIRE_ONAY);
        o.setKoyu(true);
        o.setBoy(24);
        o.setVurgu(LoxyColors.YELLOW[1]);
        o.setChecked(n.tamam);
        o.setDinleyici((x, secili) -> {
            // let the tick finish its spring before the list re-sorts
            postDelayed(() -> mNotlar.isaretle(n.kimlik, secili), 260);
        });
        LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(dp(40), dp(40));
        s.addView(o, op);
        TextView t = new TextView(c);
        t.setText(n.metin);
        t.setTextColor(n.tamam ? 0x80FFFFFF : 0xFFFFFFFF);
        t.setTypeface(ParcaYazi.yuz(n.tamam ? 500 : 600));
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, ParcaYazi.Stil.GOVDE.sp);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        if (n.tamam) t.setPaintFlags(t.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, -2, 1f);
        tp.leftMargin = dp(8);
        s.addView(t, tp);
        s.setOnLongClickListener(v -> {
            List<ParcaMenu.Oge> m = new ArrayList<>();
            m.add(new ParcaMenu.Oge("Düzenle").sembol(ParcaSembol.KALEM).eylem(() -> {
                mDuzenlenen = n.kimlik;
                mAlan.setText(n.metin);
                mAlan.setSelection(mAlan.getText().length());
                mAlan.setHint("Notu düzenle");
                mAlan.requestFocus();
                InputMethodManager imm = getContext().getSystemService(InputMethodManager.class);
                if (imm != null) imm.showSoftInput(mAlan, 0);
            }));
            m.add(new ParcaMenu.Oge("Sil").sembol(ParcaSembol.COP).yikici(true).eylem(() -> mNotlar.sil(n.kimlik)));
            ParcaMenu.goster(v, this, m, null, true);
            return true;
        });
        s.setOnClickListener(v -> o.toggle());
        return s;
    }

    private int dp(float v) {
        return Math.round(v * d);
    }

    /** A capsule fill for the field (round ends, nothing square). */
    private static final class Kapsul extends Drawable {
        private final Paint mP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mR = new RectF();

        Kapsul(int renk) {
            mP.setColor(renk);
        }

        @Override
        public void draw(Canvas c) {
            mR.set(getBounds());
            float r = mR.height() / 2f;
            LoxySquircle.draw(c, mR, r, mP);
        }

        @Override
        public void setAlpha(int a) {
            mP.setAlpha(a);
        }

        @Override
        public void setColorFilter(ColorFilter cf) {
            mP.setColorFilter(cf);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
