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
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.AttributeSet;
import android.util.Patterns;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Token field (item 159.2, "Jeton alanı (kişiler)"): the "Kime:" line of a message or a mail — people as capsules,
 * typed text that finds them, and the free address that becomes a capsule of its own.
 *
 * <ul>
 *   <li>Typing asks the host's {@link Kaynak} (on a worker thread, never the UI thread) and lists what it finds
 *       under the line: avatar, name, the address and its label ("cep", "iş"). A tap turns the row into a capsule.
 *       </li>
 *   <li>A typed address that is a real e-mail or phone number becomes a capsule with a comma, the return key or
 *       leaving the field; anything else stays text. An address that matched no one is drawn grey.</li>
 *   <li>Backspace on an empty field first selects the last capsule (it fills with the accent), a second backspace
 *       takes it away; a tap on a capsule selects it too. Works with soft keyboards that only send
 *       "delete before the cursor" and with hardware keys.</li>
 *   <li>Capsules wrap onto lines; each one moves to its place on a spring and a new one swells in. Without the focus
 *       the field folds into one line — "Ayşe Yılmaz ve 2 kişi daha" — and opens again with a tap.</li>
 * </ul>
 */
public class ParcaJetonAlani extends ViewGroup {

    /** Where the suggestions come from; called on a worker thread. */
    public interface Kaynak {
        List<Oneri> ara(String sorgu);
    }

    public interface Dinleyici {
        default void degisti(ParcaJetonAlani a, List<Jeton> jetonlar) {
        }
    }

    /** A suggestion row. */
    public static final class Oneri {
        public final String ad;
        public final String adres;
        public final String etiket;
        public final Bitmap foto;
        public final int renk;
        public final Object veri;

        public Oneri(String ad, String adres, String etiket, Bitmap foto, int renk, Object veri) {
            this.ad = ad;
            this.adres = adres;
            this.etiket = etiket;
            this.foto = foto;
            this.renk = renk;
            this.veri = veri;
        }
    }

    /** A capsule in the field. */
    public static final class Jeton {
        public final String ad;
        public final String adres;
        public final Bitmap foto;
        public final int renk;
        /** It came from a suggestion (a known person), not from typed text. */
        public final boolean tanindi;
        public final Object veri;
        final RectF kutu = new RectF();
        LoxySpringValue x;
        LoxySpringValue y;
        LoxySpringValue olcek;
        float hedefX;
        float hedefY;
        float en;
        boolean gidiyor;

        Jeton(String ad, String adres, Bitmap foto, int renk, boolean tanindi, Object veri) {
            this.ad = ad;
            this.adres = adres;
            this.foto = foto;
            this.renk = renk;
            this.tanindi = tanindi;
            this.veri = veri;
        }
    }

    private static final float SATIR_DP = 38f;
    private static final float JETON_DP = 28f;
    private static final float ONERI_DP = 58f;
    private static final int ONERI_EN_FAZLA = 5;

    private final float d;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mEtiketYazi;
    private final TextPaint mJetonYazi;
    private final TextPaint mOneriAd;
    private final TextPaint mOneriAdres;
    private final TextPaint mHarf;
    private final RectF mR = new RectF();
    private final Matrix mM = new Matrix();
    private final EditText mAlan;
    private final List<Jeton> mJetonlar = new ArrayList<>();
    private final List<Jeton> mGiden = new ArrayList<>();
    private final List<Oneri> mOneriler = new ArrayList<>();
    private final LoxySpringValue mAcik;
    private final LoxySpringValue mOneriGor;
    private final ExecutorService mIsci = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "loxy-jeton");
        t.setDaemon(true);
        return t;
    });
    private final Handler mAna = new Handler(Looper.getMainLooper());
    private String mEtiket = "Kime:";
    private Kaynak mKaynak;
    private Dinleyici mDinleyici;
    private Boolean mKoyu;
    private Jeton mSecili;
    private int mBasilanOneri = -1;
    private int mSorguNo;
    private float mAlanX;
    private float mAlanY;
    private float mSatirlarH;

    public ParcaJetonAlani(Context c) {
        this(c, null);
    }

    public ParcaJetonAlani(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        setClipChildren(false);
        mEtiketYazi = ParcaYazi.boya(ParcaYazi.Stil.GOVDE, d);
        mJetonYazi = ParcaYazi.boya(ParcaYazi.Stil.ALT_BASLIK, d);
        mOneriAd = ParcaYazi.boya(ParcaYazi.Stil.GOVDE_KALIN, d);
        mOneriAdres = ParcaYazi.boya(ParcaYazi.Stil.ALT_BASLIK, d);
        mHarf = ParcaYazi.boya(ParcaYazi.Stil.DIPNOT_KALIN, d);
        mHarf.setTextAlign(Paint.Align.CENTER);
        mAcik = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SNAPPY), (v, h, s) -> {
            requestLayout();
            invalidate();
        });
        mOneriGor = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SMOOTH), (v, h, s) -> {
            requestLayout();
            invalidate();
        });
        mAlan = new EditText(c) {
            @Override
            public boolean onKeyDown(int keyCode, KeyEvent e) {
                if (keyCode == KeyEvent.KEYCODE_DEL && length() == 0 && geriSil()) return true;
                return super.onKeyDown(keyCode, e);
            }

            @Override
            public InputConnection onCreateInputConnection(EditorInfo o) {
                InputConnection ic = super.onCreateInputConnection(o);
                if (ic == null) return null;
                // soft keyboards often send "delete before" instead of a key: catch it on an empty field
                return new InputConnectionWrapper(ic, true) {
                    @Override
                    public boolean deleteSurroundingText(int once, int sonra) {
                        if (length() == 0 && once > 0 && geriSil()) return true;
                        return super.deleteSurroundingText(once, sonra);
                    }

                    @Override
                    public boolean sendKeyEvent(KeyEvent e) {
                        if (e.getAction() == KeyEvent.ACTION_DOWN && e.getKeyCode() == KeyEvent.KEYCODE_DEL
                                && length() == 0 && geriSil()) {
                            return true;
                        }
                        return super.sendKeyEvent(e);
                    }
                };
            }
        };
        mAlan.setBackground(null);
        mAlan.setPadding(0, 0, 0, 0);
        mAlan.setSingleLine(true);
        mAlan.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        mAlan.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        mAlan.setGravity(Gravity.CENTER_VERTICAL);
        TextPaint gov = ParcaYazi.boya(ParcaYazi.Stil.GOVDE, d);
        mAlan.setTypeface(gov.getTypeface());
        mAlan.setTextSize(TypedValue.COMPLEX_UNIT_PX, gov.getTextSize());
        mAlan.setContentDescription("Alıcı ekle");
        mAlan.setOnFocusChangeListener((v, f) -> {
            mAcik.animateTo(f || mJetonlar.isEmpty() ? 1f : 0f);
            if (!f) {
                serbestYaziyiJetonla();
                secimiBirak();
                oneriler(Collections.emptyList());
            }
        });
        mAlan.setOnEditorActionListener((v, id, e) -> {
            if (!serbestYaziyiJetonla() && !mOneriler.isEmpty()) oneriSec(0);
            return true;
        });
        mAlan.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c2) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c2) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (s.length() > 0) secimiBirak();
                String t = s.toString();
                int virgul = Math.max(t.indexOf(','), t.indexOf(';'));
                if (virgul >= 0) {
                    String once = t.substring(0, virgul).trim();
                    mAlan.post(() -> {
                        mAlan.setText(t.substring(virgul + 1).trim());
                        if (!once.isEmpty()) serbestJeton(once);
                    });
                    return;
                }
                sorgula(t.trim());
            }
        });
        addView(mAlan);
        mAcik.snapTo(1f);
        setFocusable(false);
    }

    // ------------------------------------------------------------------ API

    public ParcaJetonAlani etiket(String e) {
        mEtiket = e == null ? "" : e;
        requestLayout();
        return this;
    }

    public ParcaJetonAlani kaynak(Kaynak k) {
        mKaynak = k;
        return this;
    }

    public ParcaJetonAlani dinleyici(Dinleyici l) {
        mDinleyici = l;
        return this;
    }

    public ParcaJetonAlani koyu(Boolean k) {
        mKoyu = k;
        renkler();
        invalidate();
        return this;
    }

    /** The capsules, in order. */
    public List<Jeton> jetonlar() {
        return Collections.unmodifiableList(mJetonlar);
    }

    /** Adds a capsule for a known person (from outside, e.g. the contact picker's result). */
    public ParcaJetonAlani ekle(Oneri o) {
        jetonEkle(new Jeton(o.ad, o.adres, o.foto, o.renk, true, o.veri));
        return this;
    }

    public void temizle() {
        mJetonlar.clear();
        mSecili = null;
        mAlan.setText("");
        requestLayout();
        bildir();
    }

    // ------------------------------------------------------------------ behaviour

    private boolean koyu() {
        if (mKoyu != null) return mKoyu;
        int m = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return m == Configuration.UI_MODE_NIGHT_YES;
    }

    private void renkler() {
        LoxyColors.Ramp r = LoxyColors.ramp(koyu());
        mAlan.setTextColor(r.labelPrimary);
        mAlan.setHintTextColor(r.labelTertiary);
        mAlan.setHighlightColor(ParcaVurgu.renk(getContext()) & 0x55FFFFFF);
    }

    /** Backspace on an empty field: select the last capsule, or remove the selected one. */
    private boolean geriSil() {
        if (mSecili != null) {
            jetonSil(mSecili);
            return true;
        }
        if (mJetonlar.isEmpty()) return false;
        mSecili = mJetonlar.get(mJetonlar.size() - 1);
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        announceForAccessibility(mSecili.ad + " seçildi. Silmek için yine geri tuşu.");
        invalidate();
        return true;
    }

    private void secimiBirak() {
        if (mSecili == null) return;
        mSecili = null;
        invalidate();
    }

    private void jetonEkle(Jeton j) {
        for (Jeton v : mJetonlar) {
            if (v.adres != null && v.adres.equalsIgnoreCase(j.adres)) {
                // already there: nudge it instead of adding it twice
                v.olcek.kick(6f);
                v.olcek.animateTo(1f);
                return;
            }
        }
        Context c = getContext();
        j.x = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SNAPPY), (v, h, s) -> invalidate());
        j.y = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SNAPPY), (v, h, s) -> invalidate());
        j.olcek = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.SISME), (v, h, s) -> {
            invalidate();
            if (s && j.gidiyor && v < 0.02f) {
                mGiden.remove(j);
                invalidate();
            }
        });
        j.en = jetonEni(j);
        mJetonlar.add(j);
        j.olcek.animateTo(1f);
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        announceForAccessibility(j.ad + " eklendi");
        requestLayout();
        bildir();
    }

    private void jetonSil(Jeton j) {
        int i = mJetonlar.indexOf(j);
        if (i < 0) return;
        mJetonlar.remove(i);
        if (mSecili == j) mSecili = null;
        j.gidiyor = true;
        mGiden.add(j);
        j.olcek.animateTo(0f);
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        announceForAccessibility(j.ad + " kaldırıldı");
        requestLayout();
        bildir();
    }

    /** The typed text, if it is a real address, becomes a capsule. */
    private boolean serbestYaziyiJetonla() {
        String t = mAlan.getText().toString().trim();
        if (t.isEmpty()) return false;
        if (!adresMi(t)) return false;
        mAlan.setText("");
        serbestJeton(t);
        return true;
    }

    private void serbestJeton(String t) {
        if (!adresMi(t)) {
            mAlan.setText(t);
            mAlan.setSelection(t.length());
            return;
        }
        // a typed address that matches a suggestion row takes the person's name and face
        for (Oneri o : mOneriler) {
            if (o.adres != null && telefonSade(o.adres).equalsIgnoreCase(telefonSade(t))) {
                jetonEkle(new Jeton(o.ad, o.adres, o.foto, o.renk, true, o.veri));
                return;
            }
        }
        jetonEkle(new Jeton(t, t, null, 0, false, null));
    }

    static boolean adresMi(String t) {
        if (Patterns.EMAIL_ADDRESS.matcher(t).matches()) return true;
        String s = telefonSade(t);
        return s.length() >= 7 && s.length() <= 15 && s.matches("\\+?[0-9]+");
    }

    private static String telefonSade(String t) {
        return t.replaceAll("[\\s()\\-.]", "");
    }

    private void sorgula(String q) {
        final int no = ++mSorguNo;
        if (q.isEmpty() || mKaynak == null) {
            oneriler(Collections.emptyList());
            return;
        }
        final Kaynak k = mKaynak;
        mIsci.execute(() -> {
            List<Oneri> l;
            try {
                l = k.ara(q);
            } catch (RuntimeException e) {
                l = Collections.emptyList();
            }
            final List<Oneri> son = l == null ? Collections.emptyList() : l;
            mAna.post(() -> {
                if (no == mSorguNo) oneriler(son);
            });
        });
    }

    private void oneriler(List<Oneri> l) {
        mOneriler.clear();
        for (Oneri o : l) {
            if (mOneriler.size() >= ONERI_EN_FAZLA) break;
            boolean var = false;
            for (Jeton j : mJetonlar) if (j.adres != null && j.adres.equalsIgnoreCase(o.adres)) var = true;
            if (!var) mOneriler.add(o);
        }
        mOneriGor.animateTo(mOneriler.isEmpty() ? 0f : 1f);
        requestLayout();
        invalidate();
    }

    private void oneriSec(int i) {
        if (i < 0 || i >= mOneriler.size()) return;
        Oneri o = mOneriler.get(i);
        mAlan.setText("");
        jetonEkle(new Jeton(o.ad, o.adres, o.foto, o.renk, true, o.veri));
        oneriler(Collections.emptyList());
    }

    private void bildir() {
        if (mDinleyici != null) mDinleyici.degisti(this, jetonlar());
        StringBuilder b = new StringBuilder(mEtiket);
        for (Jeton j : mJetonlar) b.append(' ').append(j.ad).append(',');
        setContentDescription(b.toString());
    }

    private void ac() {
        mAlan.setVisibility(VISIBLE);
        mAlan.requestFocus();
        InputMethodManager imm = getContext().getSystemService(InputMethodManager.class);
        if (imm != null) imm.showSoftInput(mAlan, 0);
    }

    // ------------------------------------------------------------------ layout

    private float jetonEni(Jeton j) {
        float metin = Math.min(mJetonYazi.measureText(j.ad), 200 * d);
        float avatar = j.tanindi ? JETON_DP * d - 4 * d + 6 * d : 0f;
        return metin + avatar + 2 * 11 * d;
    }

    private float etiketEni() {
        return mEtiket.isEmpty() ? 0f : mEtiketYazi.measureText(mEtiket) + 8 * d;
    }

    /** Places the capsules and the text field; returns the height of the lines. */
    private float yerlestir(int w) {
        float sol = getPaddingLeft() + 16 * d;
        float sag = w - getPaddingRight() - 16 * d;
        float satir = SATIR_DP * d;
        float x = sol + etiketEni();
        float y = getPaddingTop();
        for (Jeton j : mJetonlar) {
            float en = Math.min(j.en, sag - sol);
            if (x + en > sag && x > sol + etiketEni()) {
                x = sol;
                y += satir;
            }
            j.hedefX = x;
            j.hedefY = y + (satir - JETON_DP * d) / 2f;
            x += en + 6 * d;
        }
        float alanMin = 90 * d;
        if (x + alanMin > sag && !mJetonlar.isEmpty()) {
            x = sol;
            y += satir;
        }
        mAlanX = x;
        mAlanY = y;
        return y + satir - getPaddingTop();
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        if (w == 0) w = Math.round(360 * d);
        mSatirlarH = yerlestir(w);
        float acik = Math.max(0f, Math.min(1f, mAcik.value()));
        float satirlar = SATIR_DP * d + (mSatirlarH - SATIR_DP * d) * acik;
        float oneri = mOneriler.size() * ONERI_DP * d * Math.max(0f, Math.min(1f, mOneriGor.value()));
        int h = Math.round(getPaddingTop() + satirlar + oneri + getPaddingBottom());
        int alanEn = Math.round(w - getPaddingRight() - 16 * d - mAlanX);
        mAlan.measure(MeasureSpec.makeMeasureSpec(Math.max(1, alanEn), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(Math.round(SATIR_DP * d), MeasureSpec.EXACTLY));
        setMeasuredDimension(w, resolveSize(h, hSpec));
    }

    @Override
    protected void onLayout(boolean degisti, int l, int t, int r, int b) {
        mAlan.layout(Math.round(mAlanX), Math.round(mAlanY), Math.round(mAlanX) + mAlan.getMeasuredWidth(),
                Math.round(mAlanY) + mAlan.getMeasuredHeight());
        for (Jeton j : mJetonlar) {
            if (j.x.value() == 0f && j.y.value() == 0f) {
                j.x.snapTo(j.hedefX);
                j.y.snapTo(j.hedefY);
            } else {
                j.x.animateTo(j.hedefX);
                j.y.animateTo(j.hedefY);
            }
        }
        float acik = mAcik.value();
        mAlan.setAlpha(Math.max(0f, Math.min(1f, acik)));
        mAlan.setVisibility(acik < 0.05f && !mAlan.hasFocus() ? INVISIBLE : VISIBLE);
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void onDraw(Canvas c) {
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        int vurgu = ParcaVurgu.renk(getContext());
        float acik = Math.max(0f, Math.min(1f, mAcik.value()));
        float sol = getPaddingLeft() + 16 * d;
        float satir = SATIR_DP * d;
        float satirlar = satir + (mSatirlarH - satir) * acik;
        // the label
        mEtiketYazi.setColor(ramp.labelSecondary);
        c.drawText(mEtiket, sol, ParcaYazi.ortaTaban(mEtiketYazi, getPaddingTop() + satir / 2f), mEtiketYazi);
        // folded: one line of names
        if (acik < 0.99f && !mJetonlar.isEmpty()) {
            mEtiketYazi.setColor(ramp.labelPrimary);
            mEtiketYazi.setAlpha(Math.round(255 * (1f - acik)));
            String ozet = ozet(getWidth() - getPaddingRight() - 16 * d - sol - etiketEni());
            c.drawText(ozet, sol + etiketEni(), ParcaYazi.ortaTaban(mEtiketYazi, getPaddingTop() + satir / 2f),
                    mEtiketYazi);
            mEtiketYazi.setAlpha(255);
        }
        // the capsules
        if (acik > 0.01f) {
            c.save();
            c.clipRect(0, 0, getWidth(), getPaddingTop() + satirlar);
            for (Jeton j : mGiden) jetonCiz(c, j, koyu, ramp, vurgu, acik);
            for (Jeton j : mJetonlar) jetonCiz(c, j, koyu, ramp, vurgu, acik);
            c.restore();
        }
        // the separator and the suggestions
        float og = Math.max(0f, Math.min(1f, mOneriGor.value()));
        float ust = getPaddingTop() + satirlar;
        mBoya.setColor(ramp.separator);
        c.drawRect(sol, ust - Math.max(1f, d * 0.5f), getWidth() - getPaddingRight(), ust, mBoya);
        if (og > 0.01f && !mOneriler.isEmpty()) {
            c.save();
            c.clipRect(0, ust, getWidth(), ust + mOneriler.size() * ONERI_DP * d * og);
            for (int i = 0; i < mOneriler.size(); i++) {
                oneriCiz(c, i, ust + i * ONERI_DP * d, koyu, ramp, og);
            }
            c.restore();
        }
    }

    private String ozet(float en) {
        if (mJetonlar.isEmpty()) return "";
        String ilk = mJetonlar.get(0).ad;
        int kalan = mJetonlar.size() - 1;
        String s = kalan == 0 ? ilk : ilk + " ve " + kalan + " kişi daha";
        if (mEtiketYazi.measureText(s) <= en) return s;
        String son = kalan == 0 ? "" : " +" + kalan;
        return TextUtils.ellipsize(ilk, mEtiketYazi, Math.max(0f, en - mEtiketYazi.measureText(son)),
                TextUtils.TruncateAt.END) + son;
    }

    private void jetonCiz(Canvas c, Jeton j, boolean koyu, LoxyColors.Ramp ramp, int vurgu, float acik) {
        float s = Math.max(0f, j.olcek.value());
        if (s < 0.01f) return;
        boolean secili = j == mSecili;
        float h = JETON_DP * d;
        float en = Math.min(j.en, getWidth() - getPaddingLeft() - getPaddingRight() - 32 * d);
        j.kutu.set(j.x.value(), j.y.value(), j.x.value() + en, j.y.value() + h);
        c.save();
        c.scale(s, s, j.kutu.centerX(), j.kutu.centerY());
        int renk = j.tanindi ? vurgu : ramp.labelSecondary;
        mBoya.setColor(secili ? renk : (renk & 0x00FFFFFF) | (koyu ? 0x33000000 : 0x1F000000));
        mBoya.setAlpha(Math.round(mBoya.getAlpha() * acik));
        ParcaKenar.govde(c, j.kutu, h / 2f, mBoya, koyu, d);
        float tx = j.kutu.left + 11 * d;
        if (j.tanindi) {
            float r = h / 2f - 3 * d;
            float cx = j.kutu.left + 3 * d + r;
            float cy = j.kutu.centerY();
            avatarCiz(c, j.foto, j.ad, j.renk, cx, cy, r, Math.round(255 * acik));
            tx = cx + r + 6 * d;
        }
        mJetonYazi.setColor(secili ? 0xFFFFFFFF : renk);
        mJetonYazi.setAlpha(Math.round(255 * acik));
        String ad = TextUtils.ellipsize(j.ad, mJetonYazi, j.kutu.right - 11 * d - tx, TextUtils.TruncateAt.END)
                .toString();
        c.drawText(ad, tx, ParcaYazi.ortaTaban(mJetonYazi, j.kutu.centerY()), mJetonYazi);
        c.restore();
    }

    private void avatarCiz(Canvas c, Bitmap foto, String ad, int renk, float cx, float cy, float r, int alfa) {
        if (foto != null && !foto.isRecycled()) {
            BitmapShader sh = new BitmapShader(foto, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            float sc = 2 * r / Math.min(foto.getWidth(), foto.getHeight());
            mM.setScale(sc, sc);
            mM.postTranslate(cx - foto.getWidth() * sc / 2f, cy - foto.getHeight() * sc / 2f);
            sh.setLocalMatrix(mM);
            mBoya.setShader(sh);
            mBoya.setAlpha(alfa);
            c.drawCircle(cx, cy, r, mBoya);
            mBoya.setShader(null);
            return;
        }
        int zemin = renk != 0 ? renk : LoxyColors.pick(ParcaAvatar.renk(ad), koyu());
        mBoya.setColor(zemin);
        mBoya.setAlpha(alfa);
        ParcaKenar.daireGovde(c, cx, cy, r, mBoya, koyu(), d);
        mHarf.setColor(0xFFFFFFFF);
        mHarf.setAlpha(alfa);
        mHarf.setTextSize(r * 0.9f);
        c.drawText(ParcaAvatar.basHarfler(ad), cx, ParcaYazi.ortaTaban(mHarf, cy), mHarf);
    }

    private void oneriCiz(Canvas c, int i, float y, boolean koyu, LoxyColors.Ramp ramp, float og) {
        Oneri o = mOneriler.get(i);
        float h = ONERI_DP * d;
        int alfa = Math.round(255 * og);
        if (i == mBasilanOneri) {
            mBoya.setColor(ramp.pressed);
            mR.set(getPaddingLeft() + 6 * d, y + 2 * d, getWidth() - getPaddingRight() - 6 * d, y + h - 2 * d);
            ParcaKenar.govde(c, mR, 14 * d, mBoya, koyu, d);
        }
        float sol = getPaddingLeft() + 16 * d;
        float r = 18 * d;
        avatarCiz(c, o.foto, o.ad, o.renk, sol + r, y + h / 2f, r, alfa);
        float tx = sol + 2 * r + 12 * d;
        float sag = getWidth() - getPaddingRight() - 16 * d;
        mOneriAd.setColor(ramp.labelPrimary);
        mOneriAd.setAlpha(alfa);
        c.drawText(TextUtils.ellipsize(o.ad, mOneriAd, sag - tx, TextUtils.TruncateAt.END).toString(), tx,
                y + h / 2f - 3 * d, mOneriAd);
        String alt = o.etiket != null && !o.etiket.isEmpty() ? o.etiket + "  " + o.adres : o.adres;
        mOneriAdres.setColor(ramp.labelSecondary);
        mOneriAdres.setAlpha(alfa);
        c.drawText(TextUtils.ellipsize(alt == null ? "" : alt, mOneriAdres, sag - tx, TextUtils.TruncateAt.END)
                .toString(), tx, y + h / 2f + 15 * d, mOneriAdres);
        if (i < mOneriler.size() - 1) {
            mBoya.setColor(ramp.separator);
            mBoya.setAlpha(Math.round(alfasi(ramp.separator) * og));
            c.drawRect(tx, y + h - Math.max(1f, d * 0.5f), getWidth() - getPaddingRight(), y + h, mBoya);
        }
    }

    private static int alfasi(int argb) {
        return argb >>> 24;
    }

    // ------------------------------------------------------------------ touch

    private int oneriAt(float y) {
        float ust = getPaddingTop() + mSatirlarH;
        if (y < ust || mOneriGor.value() < 0.5f) return -1;
        int i = (int) ((y - ust) / (ONERI_DP * d));
        return i >= 0 && i < mOneriler.size() ? i : -1;
    }

    private Jeton jetonAt(float x, float y) {
        for (Jeton j : mJetonlar) if (j.kutu.contains(x, y)) return j;
        return null;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        // taps on capsules and suggestions are ours; taps on the text field go to it
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            if (mAcik.value() < 0.5f) return true;
            return jetonAt(e.getX(), e.getY()) != null || oneriAt(e.getY()) >= 0;
        }
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mBasilanOneri = oneriAt(e.getY());
                invalidate();
                return true;
            case MotionEvent.ACTION_UP: {
                if (mAcik.value() < 0.5f) {
                    ac();
                    return true;
                }
                int o = oneriAt(e.getY());
                if (o >= 0 && o == mBasilanOneri) {
                    oneriSec(o);
                } else {
                    Jeton j = jetonAt(e.getX(), e.getY());
                    if (j != null) {
                        mSecili = j == mSecili ? null : j;
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        if (mSecili != null) announceForAccessibility(j.ad + " seçildi. Silmek için geri tuşu.");
                    }
                    ac();
                }
                mBasilanOneri = -1;
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                mBasilanOneri = -1;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        mSorguNo++;
        super.onDetachedFromWindow();
    }

    /** Lower-case, Turkish-aware match helper for hosts building a {@link Kaynak}. */
    public static boolean eslesir(String ad, String sorgu) {
        if (ad == null || sorgu == null) return false;
        Locale tr = Locale.forLanguageTag("tr");
        String a = ad.toLowerCase(tr);
        String q = sorgu.toLowerCase(tr);
        if (a.startsWith(q)) return true;
        for (String p : a.split("\\s+")) if (p.startsWith(q)) return true;
        return false;
    }
}
