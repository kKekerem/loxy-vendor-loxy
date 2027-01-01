/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.method.PasswordTransformationMethod;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

/**
 * Text field (item 161.4, "Metin alanı"): the one field every form uses.
 *
 * <p>Shape: a capsule for one line, a continuous-cornered card (20 dp) for several — never a square box. Inside: an
 * optional symbol in front, the label (it sits in the middle while the field is empty and rises to a small line
 * over the text when focused or filled, on a spring — the One UI / M3 way, so the field keeps its name while
 * typing), the text, and at the end the clear "×" (while there is text and focus), the eye for passwords, a unit
 * ("₺", "kg") or a symbol. Under it: help text, replaced by the error in red ({@link #hata}), and a character counter
 * when a maximum is set.
 *
 * <p>Kinds ({@link Tur}): text, password (show / hide), number, money (Turkish grouping as you type: 1.234,56),
 * e-mail, phone, address (URL), multi-line. Focus: an accent ring comes in on a spring; an error turns the ring
 * red and shakes the field once. Glass via {@link #setLiquidGlass} (the shape follows the box).
 */
public class ParcaMetinAlani extends ViewGroup implements CamliParca {

    public enum Tur {
        METIN, SIFRE, SAYI, PARA, EPOSTA, TELEFON, ADRES, COK_SATIR
    }

    public interface Dinleyici {
        default void degisti(ParcaMetinAlani a, String metin) {
        }

        default void bitti(ParcaMetinAlani a, String metin) {
        }
    }

    private final float d;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mEtiketYazi;
    private final TextPaint mAltYazi;
    private final TextPaint mBirimYazi;
    private final RectF mKutu = new RectF();
    private final RectF mR = new RectF();
    private final EditText mAlan;
    private final LoxySpringValue mOdak;
    private final LoxySpringValue mYukari;
    private final LoxySpringValue mTemizleGor;
    private final LoxySpringValue mHataGor;
    private final LoxySpringValue mSarsinti;
    private Tur mTur = Tur.METIN;
    private String mEtiket;
    private String mYardim;
    private String mHata;
    private String mBirim;
    private ParcaSembol mOnSembol;
    private final ParcaSembol mCarpi = ParcaSembol.of(ParcaSembol.KAPAT_DAIRE, ParcaSembol.Agirlik.YARI_KALIN);
    private final ParcaSembol mGoz = ParcaSembol.of(ParcaSembol.GOZ, ParcaSembol.Agirlik.YARI_KALIN);
    private boolean mSifreGorunur;
    private int mSayac;
    private int mSatirMin = 3;
    private int mSatirMax = 8;
    private boolean mBicimleniyor;
    private Boolean mKoyuZorla;
    private Dinleyici mDinleyici;

    public ParcaMetinAlani(Context c) {
        this(c, null);
    }

    public ParcaMetinAlani(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        setClipChildren(false);
        mEtiketYazi = ParcaYazi.boya(ParcaYazi.Stil.GOVDE, d);
        mAltYazi = ParcaYazi.boya(ParcaYazi.Stil.DIPNOT, d);
        mBirimYazi = ParcaYazi.boya(ParcaYazi.Stil.GOVDE, d);
        mOdak = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SNAPPY), (v, h, s) -> invalidate());
        mYukari = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SNAPPY), (v, h, s) -> {
            invalidate();
            alanKonumu();
        });
        mTemizleGor = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_BOUNCY), (v, h, s) -> invalidate());
        mHataGor = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SMOOTH), (v, h, s) -> {
            requestLayout();
            invalidate();
        });
        mSarsinti = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.SARSINTI), (v, h, s) -> setTranslationX(v));
        mAlan = new EditText(c);
        mAlan.setBackground(null);
        mAlan.setPadding(0, 0, 0, 0);
        mAlan.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        TextPaint gov = ParcaYazi.boya(ParcaYazi.Stil.GOVDE, d);
        mAlan.setTypeface(gov.getTypeface());
        mAlan.setTextSize(TypedValue.COMPLEX_UNIT_PX, gov.getTextSize());
        mAlan.setOnFocusChangeListener((v, f) -> {
            mOdak.animateTo(f ? 1f : 0f);
            etiketYeri();
            mTemizleGor.animateTo(f && mAlan.length() > 0 && temizlenebilir() ? 1f : 0f);
        });
        mAlan.setOnEditorActionListener((v, id, e) -> {
            if (id == EditorInfo.IME_ACTION_DONE || id == EditorInfo.IME_ACTION_NEXT) {
                if (mDinleyici != null) mDinleyici.bitti(this, metin());
            }
            return false;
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
                if (mBicimleniyor) return;
                if (mTur == Tur.PARA) paraBicimle(s);
                if (mHata != null) hata(null);
                mTemizleGor.animateTo(mAlan.hasFocus() && s.length() > 0 && temizlenebilir() ? 1f : 0f);
                etiketYeri();
                if (mDinleyici != null) mDinleyici.degisti(ParcaMetinAlani.this, metin());
                if (mTur == Tur.COK_SATIR) requestLayout();
                invalidate();
            }
        });
        mAlan.setAccessibilityDelegate(new AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                if (mEtiket != null) info.setHintText(mEtiket);
                if (mHata != null) {
                    info.setContentInvalid(true);
                    info.setError(mHata);
                }
                if (mSayac > 0) info.setMaxTextLength(mSayac);
            }
        });
        addView(mAlan);
        setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                o.setRoundRect(Math.round(mKutu.left), Math.round(mKutu.top), Math.round(mKutu.right),
                        Math.round(mKutu.bottom), kose());
            }
        });
        tur(Tur.METIN);
        koyu(null);
    }

    // ------------------------------------------------------------------ API (chainable)

    public ParcaMetinAlani tur(Tur t) {
        mTur = t == null ? Tur.METIN : t;
        int tip;
        switch (mTur) {
            case SIFRE:
                tip = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD;
                break;
            case SAYI:
                tip = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED;
                break;
            case PARA:
                tip = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL;
                break;
            case EPOSTA:
                tip = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS;
                break;
            case TELEFON:
                tip = InputType.TYPE_CLASS_PHONE;
                break;
            case ADRES:
                tip = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI;
                break;
            case COK_SATIR:
                tip = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                        | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;
                break;
            default:
                tip = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;
        }
        mAlan.setInputType(tip);
        boolean cok = mTur == Tur.COK_SATIR;
        mAlan.setSingleLine(!cok);
        mAlan.setGravity((cok ? Gravity.TOP : Gravity.CENTER_VERTICAL) | Gravity.START);
        if (cok) {
            mAlan.setMinLines(mSatirMin);
            mAlan.setMaxLines(mSatirMax);
            mAlan.setVerticalScrollBarEnabled(true);
        }
        mAlan.setImeOptions(cok ? EditorInfo.IME_ACTION_NONE : EditorInfo.IME_ACTION_DONE);
        if (mTur == Tur.SIFRE) {
            mSifreGorunur = false;
            mAlan.setTransformationMethod(PasswordTransformationMethod.getInstance());
        } else {
            mAlan.setTransformationMethod(null);
        }
        if (mTur == Tur.PARA && mBirim == null) mBirim = "₺";
        mAlan.setTypeface(ParcaYazi.boya(ParcaYazi.Stil.GOVDE, d).getTypeface());
        if (mTur == Tur.PARA || mTur == Tur.SAYI) mAlan.setFontFeatureSettings("tnum");
        requestLayout();
        invalidate();
        return this;
    }

    public ParcaMetinAlani etiket(String e) {
        mEtiket = e;
        mAlan.setContentDescription(null);
        etiketYeri();
        requestLayout();
        invalidate();
        return this;
    }

    /** Help text under the field (replaced by the error while there is one). */
    public ParcaMetinAlani yardim(String y) {
        mYardim = y;
        requestLayout();
        invalidate();
        return this;
    }

    /** A symbol in front of the text; -1 takes it away. */
    public ParcaMetinAlani onSembol(int s) {
        mOnSembol = s < 0 ? null : ParcaSembol.of(s, ParcaSembol.Agirlik.YARI_KALIN);
        requestLayout();
        invalidate();
        return this;
    }

    /** A unit at the end ("₺", "kg", "dk"); null takes it away. */
    public ParcaMetinAlani birim(String b) {
        mBirim = b;
        requestLayout();
        invalidate();
        return this;
    }

    /** A character limit with a counter under the field (0 = none). */
    public ParcaMetinAlani sayac(int en) {
        mSayac = Math.max(0, en);
        mAlan.setFilters(mSayac > 0 ? new InputFilter[] {new InputFilter.LengthFilter(mSayac)} : new InputFilter[0]);
        requestLayout();
        invalidate();
        return this;
    }

    /** Multi-line: the field grows from [min] to [max] lines, then scrolls. */
    public ParcaMetinAlani satirlar(int min, int max) {
        mSatirMin = Math.max(1, min);
        mSatirMax = Math.max(mSatirMin, max);
        if (mTur == Tur.COK_SATIR) tur(Tur.COK_SATIR);
        return this;
    }

    public ParcaMetinAlani metin(String m) {
        mAlan.setText(m);
        mAlan.setSelection(mAlan.length());
        etiketYeri();
        return this;
    }

    public String metin() {
        return mAlan.getText().toString();
    }

    /** The money field's value (1.234,56 → 1234.56); NaN when empty. */
    public double sayiDegeri() {
        String s = metin().replace(".", "").replace(',', '.').trim();
        if (s.isEmpty() || s.equals("-")) return Double.NaN;
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    public EditText alan() {
        return mAlan;
    }

    /** In a picture ({@link ParcaResim}) no spring runs: [odak] = the ring of the field one writes in, [hata] = the red. */
    public ParcaMetinAlani resimde(float odak, float hata) {
        mOdak.snapTo(odak);
        mHataGor.snapTo(hata);
        mYukari.snapTo(mEtiket == null || odak > 0f || mAlan.length() > 0 || mTur == Tur.COK_SATIR ? 1f : 0f);
        return this;
    }

    public ParcaMetinAlani koyu(Boolean k) {
        mKoyuZorla = k;
        int renk = LoxyColors.ramp(koyu()).labelPrimary;
        mAlan.setTextColor(renk);
        mAlan.setHintTextColor(LoxyColors.ramp(koyu()).labelTertiary);
        invalidate();
        return this;
    }

    public ParcaMetinAlani dinleyici(Dinleyici l) {
        mDinleyici = l;
        return this;
    }

    /** Shows [h] in red under the field and shakes it once; null clears the error. */
    public ParcaMetinAlani hata(String h) {
        boolean yeni = h != null && !h.equals(mHata);
        mHata = h;
        mHataGor.animateTo(h != null ? 1f : 0f);
        if (yeni) {
            performHapticFeedback(HapticFeedbackConstants.REJECT);
            mSarsinti.snapTo(0f);
            mSarsinti.kick(-1800 * d);
            mSarsinti.animateTo(0f);
            announceForAccessibility(h);
        }
        requestLayout();
        invalidate();
        return this;
    }

    // ------------------------------------------------------------------ money formatting

    private void paraBicimle(Editable s) {
        String ham = s.toString();
        StringBuilder tam = new StringBuilder();
        StringBuilder kesir = null;
        for (int i = 0; i < ham.length(); i++) {
            char ch = ham.charAt(i);
            if (ch >= '0' && ch <= '9') {
                if (kesir != null) {
                    if (kesir.length() < 2) kesir.append(ch);
                } else {
                    tam.append(ch);
                }
            } else if ((ch == ',' || (ch == '.' && i == ham.length() - 1)) && kesir == null) {
                // a comma (or a dot just typed, as some keyboards give) starts the decimals
                kesir = new StringBuilder();
            }
        }
        while (tam.length() > 1 && tam.charAt(0) == '0') tam.deleteCharAt(0);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < tam.length(); i++) {
            if (i > 0 && (tam.length() - i) % 3 == 0) out.append('.');
            out.append(tam.charAt(i));
        }
        if (kesir != null) {
            if (out.length() == 0) out.append('0');
            out.append(',').append(kesir);
        }
        if (!out.toString().equals(ham)) {
            mBicimleniyor = true;
            s.replace(0, s.length(), out);
            mBicimleniyor = false;
            mAlan.setSelection(mAlan.length());
        }
    }

    // ------------------------------------------------------------------ geometry

    private boolean temizlenebilir() {
        return mTur != Tur.SIFRE && mTur != Tur.COK_SATIR;
    }

    private float kose() {
        return mTur == Tur.COK_SATIR ? 20 * d : mKutu.height() / 2f;
    }

    private float kutuYuksekligi() {
        if (mTur != Tur.COK_SATIR) return (mEtiket != null ? 58 : 50) * d;
        return mAlan.getMeasuredHeight() + (mEtiket != null ? 34 : 24) * d;
    }

    private float altSatir(int w) {
        boolean var = mYardim != null || mHata != null || mSayac > 0;
        if (!var) return 0f;
        android.text.StaticLayout alt = altYazi(w);
        return Math.max(24 * d, alt != null ? alt.getHeight() + 9 * d : 0f);
    }

    /** What stands under the field: a sentence goes on in the next line, it never ends in dots before its point. */
    private android.text.StaticLayout altYazi(int w) {
        String alt = mHata != null ? mHata : mYardim;
        if (alt == null) return null;
        mAltYazi.setTextAlign(Paint.Align.LEFT);
        int en = Math.max(1, Math.round(w - 36 * d - (mSayac > 0 ? 60 * d : 0f)));
        return android.text.StaticLayout.Builder.obtain(alt, 0, alt.length(), mAltYazi, en).setMaxLines(3)
                .setEllipsize(TextUtils.TruncateAt.END).setLineSpacing(2 * d, 1f).setIncludePad(false).build();
    }

    private float solBosluk() {
        return 18 * d + (mOnSembol != null ? 28 * d : 0f);
    }

    private float sagBosluk() {
        float r = 18 * d;
        if (mTur == Tur.SIFRE) r += 30 * d;
        else if (temizlenebilir()) r += 26 * d;
        if (mBirim != null) r += mBirimYazi.measureText(mBirim) + 6 * d;
        return r;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getMode(wSpec) == MeasureSpec.UNSPECIFIED ? Math.round(300 * d)
                : MeasureSpec.getSize(wSpec);
        int aw = Math.max(1, Math.round(w - solBosluk() - sagBosluk()));
        mAlan.measure(MeasureSpec.makeMeasureSpec(aw, MeasureSpec.EXACTLY),
                mTur == Tur.COK_SATIR ? MeasureSpec.UNSPECIFIED
                        : MeasureSpec.makeMeasureSpec(Math.round(28 * d), MeasureSpec.EXACTLY));
        int h = Math.round(kutuYuksekligi() + altSatir(w) + 4 * d);
        setMeasuredDimension(w, resolveSize(h, hSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        mKutu.set(0, 2 * d, r - l, 2 * d + kutuYuksekligi());
        alanKonumu();
        invalidateOutline();
    }

    /** The text sits lower when the label is up (single line), under the label (multi-line). */
    private void alanKonumu() {
        int aw = mAlan.getMeasuredWidth();
        int ah = mAlan.getMeasuredHeight();
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        int x = Math.round(rtl ? mKutu.right - solBosluk() - aw : mKutu.left + solBosluk());
        int y;
        if (mTur == Tur.COK_SATIR) {
            y = Math.round(mKutu.top + (mEtiket != null ? 26 : 12) * d);
        } else {
            float kay = mEtiket != null ? 8 * d * Math.max(0f, Math.min(1f, mYukari.value())) : 0f;
            y = Math.round(mKutu.centerY() - ah / 2f + kay);
        }
        mAlan.layout(x, y, x + aw, y + ah);
    }

    private void etiketYeri() {
        boolean yukari = mEtiket == null || mAlan.hasFocus() || mAlan.length() > 0 || mTur == Tur.COK_SATIR;
        if (isLaidOut()) mYukari.animateTo(yukari ? 1f : 0f);
        else mYukari.snapTo(yukari ? 1f : 0f);
        // the label is drawn by the field; the EditText shows no hint of its own while the label is in the middle
        mAlan.setHint(null);
    }

    // ------------------------------------------------------------------ drawing

    private boolean koyu() {
        if (mKoyuZorla != null) return mKoyuZorla;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    @Override
    protected void onDraw(Canvas c) {
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        boolean cam = ParcaCam.camli(this);
        int vurgu = ParcaVurgu.renk(getContext());
        int kirmizi = LoxyColors.pick(LoxyColors.RED, koyu);
        float hata = Math.max(0f, Math.min(1f, mHataGor.value()));
        float odak = Math.max(0f, Math.min(1f, mOdak.value()));
        float kose = kose();
        if (!cam) {
            mBoya.setColor(ramp.fill | 0xFF000000 & ramp.fill);
            ParcaKenar.govde(c, mKutu, kose, mBoya, koyu, d);
        }
        float halka = Math.max(odak, hata);
        if (halka > 0.01f) {
            mBoya.setStyle(Paint.Style.STROKE);
            mBoya.setStrokeWidth(2f * d * halka);
            mBoya.setColor(LoxyColors.mix(vurgu, kirmizi, hata));
            mR.set(mKutu);
            mR.inset(d, d);
            LoxySquircle.draw(c, mR, Math.max(0f, kose - d), mBoya);
            mBoya.setStyle(Paint.Style.FILL);
        }
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        float cy = mTur == Tur.COK_SATIR ? mKutu.top + 25 * d : mKutu.centerY();
        int ikincil = cam ? (koyu ? 0xB3FFFFFF : 0x99000000) : ramp.labelSecondary;
        if (mOnSembol != null) {
            int g = Math.round(20 * d);
            float x = rtl ? mKutu.right - 18 * d - g : mKutu.left + 18 * d;
            mOnSembol.setBounds(Math.round(x), Math.round(cy - g / 2f), Math.round(x) + g, Math.round(cy + g / 2f));
            mOnSembol.setTint(ikincil);
            mOnSembol.draw(c);
        }
        // the label: in the middle (body size) → up (small, accent while focused)
        if (mEtiket != null) {
            float y = Math.max(0f, Math.min(1f, mYukari.value()));
            float bas = mTur == Tur.COK_SATIR ? 1f : y;
            float boy = ParcaYazi.Stil.GOVDE.sp + (ParcaYazi.Stil.ACIKLAMA1.sp - ParcaYazi.Stil.GOVDE.sp) * bas;
            mEtiketYazi.setTextSize(boy * d);
            mEtiketYazi.setColor(LoxyColors.mix(LoxyColors.mix(ikincil, vurgu, odak * bas), kirmizi, hata * bas));
            float ortaY = mKutu.centerY();
            float ustY = mKutu.top + 15 * d;
            float ey = mTur == Tur.COK_SATIR ? ustY : ortaY + (ustY - ortaY) * bas;
            float x = rtl ? mKutu.right - solBosluk() : mKutu.left + solBosluk();
            mEtiketYazi.setTextAlign(rtl ? Paint.Align.RIGHT : Paint.Align.LEFT);
            float en = mKutu.width() - solBosluk() - sagBosluk();
            c.drawText(TextUtils.ellipsize(mEtiket, mEtiketYazi, en, TextUtils.TruncateAt.END).toString(), x,
                    ParcaYazi.ortaTaban(mEtiketYazi, ey), mEtiketYazi);
        }
        // the end: unit, clear / eye
        float sag = rtl ? mKutu.left + 18 * d : mKutu.right - 18 * d;
        if (mTur == Tur.SIFRE) {
            int g = Math.round(22 * d);
            float x = rtl ? sag : sag - g;
            mGoz.setBounds(Math.round(x), Math.round(cy - g / 2f), Math.round(x) + g, Math.round(cy + g / 2f));
            mGoz.setTint(mSifreGorunur ? vurgu : ikincil);
            mGoz.draw(c);
            if (!mSifreGorunur) {
                // a stroke across the eye while the password is hidden
                mBoya.setStyle(Paint.Style.STROKE);
                mBoya.setStrokeCap(Paint.Cap.ROUND);
                mBoya.setStrokeWidth(1.8f * d);
                mBoya.setColor(ikincil);
                c.drawLine(x + 3 * d, cy - g / 2f + 3 * d, x + g - 3 * d, cy + g / 2f - 3 * d, mBoya);
                mBoya.setStyle(Paint.Style.FILL);
            }
            sag += rtl ? g + 8 * d : -(g + 8 * d);
        } else if (temizlenebilir()) {
            float t = Math.max(0f, Math.min(1.2f, mTemizleGor.value()));
            int g = Math.round(18 * d);
            float x = rtl ? sag : sag - g;
            if (t > 0.01f) {
                int gs = Math.round(g * t);
                float cx = x + g / 2f;
                mCarpi.setBounds(Math.round(cx - gs / 2f), Math.round(cy - gs / 2f), Math.round(cx + gs / 2f),
                        Math.round(cy + gs / 2f));
                mCarpi.setTint(ramp.labelTertiary);
                mCarpi.draw(c);
            }
            sag += rtl ? g + 8 * d : -(g + 8 * d);
        }
        if (mBirim != null) {
            mBirimYazi.setColor(ikincil);
            mBirimYazi.setTextAlign(rtl ? Paint.Align.LEFT : Paint.Align.RIGHT);
            float by = mTur == Tur.COK_SATIR ? cy : mAlan.getTop() + mAlan.getHeight() / 2f;
            c.drawText(mBirim, sag, ParcaYazi.ortaTaban(mBirimYazi, by), mBirimYazi);
        }
        // under the field: help or error, and the counter
        float altY = mKutu.bottom + 13 * d;
        mAltYazi.setColor(mHata != null ? kirmizi : ramp.labelSecondary);
        android.text.StaticLayout alt = altYazi(Math.round(mKutu.width()));
        if (alt != null) {
            c.save();
            c.translate(rtl ? mKutu.right - 18 * d - alt.getWidth() : mKutu.left + 18 * d, mKutu.bottom + 6 * d);
            alt.draw(c);
            c.restore();
        }
        if (mSayac > 0) {
            int n = mAlan.length();
            mAltYazi.setColor(n >= mSayac ? kirmizi : ramp.labelTertiary);
            mAltYazi.setTextAlign(rtl ? Paint.Align.LEFT : Paint.Align.RIGHT);
            c.drawText(n + " / " + mSayac, rtl ? mKutu.left + 18 * d : mKutu.right - 18 * d,
                    ParcaYazi.ortaTaban(mAltYazi, altY), mAltYazi);
        }
    }

    // ------------------------------------------------------------------ touch

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        // the end buttons are the field's own; everything else goes to the text
        return e.getActionMasked() == MotionEvent.ACTION_DOWN && sondaMi(e.getX()) && sondaEylemVar();
    }

    private boolean sondaEylemVar() {
        return mTur == Tur.SIFRE || (temizlenebilir() && mTemizleGor.value() > 0.5f);
    }

    private boolean sondaMi(float x) {
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        float s = 52 * d;
        return rtl ? x < mKutu.left + s : x > mKutu.right - s;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                return true;
            case MotionEvent.ACTION_UP:
                if (sondaMi(e.getX()) && sondaEylemVar()) {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    if (mTur == Tur.SIFRE) {
                        mSifreGorunur = !mSifreGorunur;
                        int sec = mAlan.getSelectionEnd();
                        mAlan.setTransformationMethod(mSifreGorunur ? null
                                : PasswordTransformationMethod.getInstance());
                        mAlan.setSelection(Math.max(0, Math.min(mAlan.length(), sec)));
                        announceForAccessibility(mSifreGorunur ? "Şifre gösteriliyor" : "Şifre gizlendi");
                        invalidate();
                    } else {
                        mAlan.setText("");
                    }
                } else {
                    mAlan.requestFocus();
                    InputMethodManager imm = getContext().getSystemService(InputMethodManager.class);
                    if (imm != null) imm.showSoftInput(mAlan, 0);
                }
                return true;
            default:
                return true;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        mSarsinti.stop();
        setTranslationX(0f);
        super.onDetachedFromWindow();
    }
}
