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
import android.os.Bundle;
import android.text.InputType;
import android.text.TextPaint;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewStructure;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.autofill.AutofillValue;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

/**
 * Code / PIN entry (item 161.4, "Kod / PIN girişi"): one cell per digit, the next cell lit, each digit popping in
 * as it is typed, the whole row shaking and clearing when the code is wrong.
 *
 * <p>Two looks: {@link Bicim#HUCRE} — continuous-cornered cells (never square: radius 16 dp on 46 × 58) showing the
 * digits, the current cell ringed in the accent; {@link Bicim#NOKTA} — the reference's passcode dots: rings that
 * fill as digits arrive (the digits are never shown). The view takes the keyboard itself (number pad), accepts a
 * pasted or autofilled code (the SMS one-time-code hint), and reports {@link Dinleyici#tamamlandi} when every cell
 * is filled. {@link #hata()} shakes the row on a spring (a strong kick that dies out), vibrates, clears it and says
 * so to a screen reader; {@link #basari()} turns the cells green.
 */
public class ParcaKodGirisi extends View {

    public enum Bicim {
        HUCRE, NOKTA
    }

    public interface Dinleyici {
        void tamamlandi(ParcaKodGirisi k, String kod);

        default void degisti(ParcaKodGirisi k, String kod) {
        }
    }

    private final float d;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mRakam;
    private final RectF mR = new RectF();
    private final StringBuilder mKod = new StringBuilder();
    private int mUzunluk = 6;
    private Bicim mBicim = Bicim.HUCRE;
    private LoxySpringValue[] mGiris = new LoxySpringValue[0];
    private final LoxySpringValue mSarsinti;
    private final LoxySpringValue mImlec;
    private final LoxySpringValue mBasari;
    private boolean mGizli;
    private boolean mHataSonrasi;
    private Boolean mKoyuZorla;
    private Dinleyici mDinleyici;

    public ParcaKodGirisi(Context c) {
        this(c, null);
    }

    public ParcaKodGirisi(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        mRakam = ParcaYazi.boya(ParcaYazi.Stil.BASLIK1, d);
        mRakam.setTextAlign(Paint.Align.CENTER);
        mRakam.setFontFeatureSettings("tnum");
        mSarsinti = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.SARSINTI), (v, h, s) -> {
            setTranslationX(v);
            // the row clears once the shake has died out (no timer)
            if (s && mHataSonrasi) {
                mHataSonrasi = false;
                temizle();
            }
        });
        mImlec = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.SECIM), (v, h, s) -> invalidate());
        mBasari = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SMOOTH), (v, h, s) -> invalidate());
        setFocusable(true);
        setFocusableInTouchMode(true);
        setImportantForAutofill(IMPORTANT_FOR_AUTOFILL_YES);
        setAutofillHints("smsOTPCode");
        uzunluk(6);
    }

    // ------------------------------------------------------------------ API (chainable)

    public ParcaKodGirisi uzunluk(int n) {
        mUzunluk = Math.max(1, Math.min(10, n));
        mGiris = new LoxySpringValue[mUzunluk];
        for (int i = 0; i < mUzunluk; i++) {
            mGiris[i] = new LoxySpringValue(i < mKod.length() ? 1f : 0f, ParcaYay.uygun(getContext(), ParcaYay.SISME),
                    (v, h, s) -> invalidate());
        }
        if (mKod.length() > mUzunluk) mKod.setLength(mUzunluk);
        requestLayout();
        invalidate();
        return this;
    }

    public ParcaKodGirisi bicim(Bicim b) {
        mBicim = b == null ? Bicim.HUCRE : b;
        requestLayout();
        invalidate();
        return this;
    }

    /** Cells show a dot instead of the digit (a PIN). */
    public ParcaKodGirisi gizli(boolean g) {
        mGizli = g;
        invalidate();
        return this;
    }

    public ParcaKodGirisi koyu(Boolean k) {
        mKoyuZorla = k;
        invalidate();
        return this;
    }

    public ParcaKodGirisi dinleyici(Dinleyici l) {
        mDinleyici = l;
        return this;
    }

    public String kod() {
        return mKod.toString();
    }

    public void temizle() {
        mKod.setLength(0);
        for (LoxySpringValue s : mGiris) s.animateTo(0f);
        mBasari.snapTo(0f);
        mImlec.snapTo(0f);
        invalidate();
    }

    /** Wrong code: the row shakes on a spring, a reject vibration, then it clears. */
    public void hata() {
        performHapticFeedback(HapticFeedbackConstants.REJECT);
        ParcaSes.cal(getContext(), ParcaSes.Tur.HATA);
        mSarsinti.snapTo(0f);
        mSarsinti.kick(-2600 * d);
        mSarsinti.animateTo(0f);
        announceForAccessibility("Kod yanlış, yeniden gir");
        mHataSonrasi = true;
    }

    /** Right code: the cells turn green. */
    public void basari() {
        performHapticFeedback(HapticFeedbackConstants.CONFIRM);
        ParcaSes.cal(getContext(), ParcaSes.Tur.BASARI);
        mBasari.animateTo(1f);
        announceForAccessibility("Kod doğru");
    }

    /** Opens the number pad for this view. */
    public void klavyeAc() {
        requestFocus();
        InputMethodManager imm = getContext().getSystemService(InputMethodManager.class);
        if (imm != null) imm.showSoftInput(this, 0);
    }

    // ------------------------------------------------------------------ input

    private void ekle(CharSequence t) {
        boolean degisti = false;
        for (int i = 0; i < t.length() && mKod.length() < mUzunluk; i++) {
            char ch = t.charAt(i);
            if (ch >= '0' && ch <= '9') {
                mKod.append(ch);
                mGiris[mKod.length() - 1].snapTo(0f);
                mGiris[mKod.length() - 1].animateTo(1f);
                degisti = true;
            }
        }
        if (!degisti) return;
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        ParcaSes.cal(getContext(), ParcaSes.Tur.TUS);
        mImlec.snapTo(0f);
        mImlec.animateTo(1f);
        sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED);
        if (mDinleyici != null) mDinleyici.degisti(this, kod());
        if (mKod.length() == mUzunluk && mDinleyici != null) {
            String k = kod();
            post(() -> mDinleyici.tamamlandi(this, k));
        }
        invalidate();
    }

    private void sil() {
        if (mKod.length() == 0) return;
        mGiris[mKod.length() - 1].animateTo(0f);
        mKod.setLength(mKod.length() - 1);
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        ParcaSes.cal(getContext(), ParcaSes.Tur.SIL);
        mImlec.snapTo(0f);
        mImlec.animateTo(1f);
        if (mDinleyici != null) mDinleyici.degisti(this, kod());
        invalidate();
    }

    @Override
    public boolean onCheckIsTextEditor() {
        return true;
    }

    @Override
    public InputConnection onCreateInputConnection(EditorInfo out) {
        out.inputType = InputType.TYPE_CLASS_NUMBER | (mGizli ? InputType.TYPE_NUMBER_VARIATION_PASSWORD : 0);
        out.imeOptions = EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_FULLSCREEN;
        return new BaseInputConnection(this, false) {
            @Override
            public boolean commitText(CharSequence text, int newCursorPosition) {
                ekle(text);
                return true;
            }

            @Override
            public boolean deleteSurroundingText(int before, int after) {
                for (int i = 0; i < Math.max(1, before); i++) sil();
                return true;
            }

            @Override
            public boolean sendKeyEvent(KeyEvent e) {
                if (e.getAction() == KeyEvent.ACTION_DOWN) {
                    if (e.getKeyCode() == KeyEvent.KEYCODE_DEL) sil();
                    else if (e.getKeyCode() >= KeyEvent.KEYCODE_0 && e.getKeyCode() <= KeyEvent.KEYCODE_9) {
                        ekle(String.valueOf((char) ('0' + e.getKeyCode() - KeyEvent.KEYCODE_0)));
                    }
                }
                return true;
            }
        };
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_DEL) {
            sil();
            return true;
        }
        int u = event.getUnicodeChar();
        if (u >= '0' && u <= '9') {
            ekle(String.valueOf((char) u));
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_UP) {
            klavyeAc();
            performClick();
        }
        return true;
    }

    @Override
    protected void onFocusChanged(boolean f, int dir, android.graphics.Rect r) {
        super.onFocusChanged(f, dir, r);
        mImlec.animateTo(f ? 1f : 0f);
    }

    // ------------------------------------------------------------------ autofill (SMS one-time code)

    @Override
    public int getAutofillType() {
        return AUTOFILL_TYPE_TEXT;
    }

    @Override
    public AutofillValue getAutofillValue() {
        return AutofillValue.forText(kod());
    }

    @Override
    public void autofill(AutofillValue value) {
        if (value == null || !value.isText()) return;
        mKod.setLength(0);
        for (LoxySpringValue s : mGiris) s.snapTo(0f);
        ekle(value.getTextValue());
    }

    @Override
    public void onProvideAutofillStructure(ViewStructure s, int flags) {
        super.onProvideAutofillStructure(s, flags);
        s.setAutofillHints(new String[] {"smsOTPCode"});
        s.setAutofillType(AUTOFILL_TYPE_TEXT);
        s.setAutofillValue(getAutofillValue());
        s.setInputType(InputType.TYPE_CLASS_NUMBER);
    }

    // ------------------------------------------------------------------ geometry and drawing

    private float hucreEn() {
        return mBicim == Bicim.NOKTA ? 14 * d : 46 * d;
    }

    private float hucreBosluk() {
        return mBicim == Bicim.NOKTA ? 22 * d : (mUzunluk > 6 ? 6 * d : 10 * d);
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        float w = mUzunluk * hucreEn() + (mUzunluk - 1) * hucreBosluk() + 24 * d;
        float h = mBicim == Bicim.NOKTA ? 40 * d : 58 * d + 16 * d;
        setMeasuredDimension(resolveSize(Math.round(w), wSpec), resolveSize(Math.round(h), hSpec));
    }

    private boolean koyu() {
        if (mKoyuZorla != null) return mKoyuZorla;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    @Override
    protected void onDraw(Canvas c) {
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        int vurgu = LoxyColors.mix(LoxyColors.pick(LoxyColors.BLUE, koyu), LoxyColors.pick(LoxyColors.GREEN, koyu),
                Math.max(0f, Math.min(1f, mBasari.value())));
        float en = hucreEn();
        float bos = hucreBosluk();
        float toplam = mUzunluk * en + (mUzunluk - 1) * bos;
        float x0 = (getWidth() - toplam) / 2f;
        float cy = getHeight() / 2f;
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        for (int i = 0; i < mUzunluk; i++) {
            int sira = rtl ? mUzunluk - 1 - i : i;
            float cx = x0 + sira * (en + bos) + en / 2f;
            float g = Math.max(0f, Math.min(1.25f, mGiris[i].value()));
            boolean dolu = i < mKod.length();
            if (mBicim == Bicim.NOKTA) {
                float r = 7 * d;
                mBoya.setStyle(Paint.Style.STROKE);
                mBoya.setStrokeWidth(1.5f * d);
                mBoya.setColor(koyu ? 0xCCFFFFFF : 0x99000000);
                c.drawCircle(cx, cy, r, mBoya);
                mBoya.setStyle(Paint.Style.FILL);
                if (g > 0.01f) {
                    mBoya.setColor(mBasari.value() > 0.01f ? vurgu : (koyu ? 0xFFFFFFFF : 0xFF000000));
                    c.drawCircle(cx, cy, r * Math.min(1.15f, g), mBoya);
                }
                continue;
            }
            float h = 58 * d;
            mR.set(cx - en / 2f, cy - h / 2f, cx + en / 2f, cy + h / 2f);
            float b = mBasari.value();
            mBoya.setColor(LoxyColors.mix(ramp.fill | 0xFF000000 & ramp.fill,
                    LoxyColors.mix(koyu ? 0xFF1C1C1E : 0xFFFFFFFF, vurgu, 0.25f), Math.max(0f, Math.min(1f, b))));
            LoxySquircle.draw(c, mR, 16 * d, mBoya);
            // the current cell: an accent ring that comes in on a spring
            boolean simdiki = i == Math.min(mKod.length(), mUzunluk - 1) && isFocused() && mBasari.value() < 0.01f;
            float im = Math.max(0f, Math.min(1f, mImlec.value()));
            if (simdiki && im > 0.01f) {
                mBoya.setStyle(Paint.Style.STROKE);
                mBoya.setStrokeWidth(2f * d * im);
                mBoya.setColor(vurgu);
                RectF h2 = new RectF(mR);
                h2.inset(d, d);
                LoxySquircle.draw(c, h2, 15 * d, mBoya);
                mBoya.setStyle(Paint.Style.FILL);
                if (!dolu) {
                    // the caret: a short accent line growing in
                    float ch = 24 * d * im;
                    mR.set(cx - 1f * d, cy - ch / 2f, cx + 1f * d, cy + ch / 2f);
                    mBoya.setColor(vurgu);
                    LoxySquircle.draw(c, mR, d, mBoya);
                }
            }
            if (dolu && g > 0.01f) {
                c.save();
                c.scale(g, g, cx, cy);
                if (mGizli) {
                    mBoya.setColor(ramp.labelPrimary);
                    c.drawCircle(cx, cy, 6 * d, mBoya);
                } else {
                    mRakam.setColor(ramp.labelPrimary);
                    c.drawText(String.valueOf(mKod.charAt(i)), cx, ParcaYazi.ortaTaban(mRakam, cy), mRakam);
                }
                c.restore();
            }
        }
    }

    // ------------------------------------------------------------------ accessibility

    @Override
    public CharSequence getAccessibilityClassName() {
        return android.widget.EditText.class.getName();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setEditable(true);
        info.setPassword(mGizli || mBicim == Bicim.NOKTA);
        info.setHintText(mUzunluk + " haneli kod");
        if (!(mGizli || mBicim == Bicim.NOKTA)) info.setText(kod());
        info.setStateDescription(mKod.length() + " / " + mUzunluk);
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_TEXT);
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle args) {
        if (action == AccessibilityNodeInfo.ACTION_SET_TEXT && args != null) {
            CharSequence t = args.getCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE);
            mKod.setLength(0);
            for (LoxySpringValue s : mGiris) s.snapTo(0f);
            if (t != null) ekle(t);
            invalidate();
            return true;
        }
        return super.performAccessibilityAction(action, args);
    }

    @Override
    protected void onDetachedFromWindow() {
        mSarsinti.stop();
        setTranslationX(0f);
        super.onDetachedFromWindow();
    }
}
