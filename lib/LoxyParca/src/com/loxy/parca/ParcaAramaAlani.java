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
import android.text.InputType;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsAnimation;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

import java.util.ArrayList;
import java.util.List;

/**
 * The search field (item 161.15), Loxy's own, with everything the list asked for.
 *
 * <ul>
 *   <li>A capsule: magnifier, placeholder, the real text field (the system keyboard, search key); a microphone at
 *       the end while it is empty (only when the host gives it something to do: {@link #mikrofon}), the clear
 *       circle (×) once there is text.</li>
 *   <li>Focus: the capsule shortens on a spring and "Vazgeç" slides in at its end; "Vazgeç" clears the text, drops
 *       the focus and the keyboard. The scope bar ({@link #kapsamlar}, a {@link ParcaSegment}) opens under the field
 *       while it has the focus.</li>
 *   <li>Suggestions ({@link #oneriler}): rows under the field ("Gönderen içerir: Ayşe"); choosing one turns it into
 *       a token — an accent chip at the start of the capsule — and the field goes on with the next words; backspace
 *       on an empty field takes the last token away.</li>
 *   <li>With the keyboard ({@link #klavyeyleKay}): a field at the bottom of the screen rides up with the keyboard,
 *       frame by frame with the keyboard's own motion, and settles just above it.</li>
 *   <li>Glass: {@link #setLiquidGlass} makes THE glass the capsule.</li>
 * </ul>
 */
public class ParcaAramaAlani extends ViewGroup implements CamliParca {

    public interface Dinleyici {
        default void metinDegisti(String metin, List<String> jetonlar) {
        }

        default void arandi(String metin, List<String> jetonlar) {
        }

        default void kapsamSecildi(int indeks) {
        }

        default void vazgecildi() {
        }
    }

    /** A suggestion row: a symbol, its text, and the token it becomes (null = it fills the text instead). */
    public static final class Oneri {
        final int sembol;
        final String yazi;
        final String jeton;

        public Oneri(int sembol, String yazi, String jeton) {
            this.sembol = sembol;
            this.yazi = yazi;
            this.jeton = jeton;
        }
    }

    private static final float ALAN_DP = 44f;
    /** The field's height, dp. */
    private float mBoy = ALAN_DP;
    private static final float SATIR_DP = 46f;

    private final float d;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mVazgecYazi;
    private final TextPaint mJetonYazi;
    private final TextPaint mOneriYazi;
    private final RectF mKapsul = new RectF();
    private final RectF mR = new RectF();
    private final EditText mAlan;
    private final ParcaSembol mBuyutec = ParcaSembol.of(ParcaSembol.ARA, ParcaSembol.Agirlik.YARI_KALIN);
    private final ParcaSembol mMikrofon = ParcaSembol.of(ParcaSembol.MIKROFON, ParcaSembol.Agirlik.YARI_KALIN);
    private final ParcaSembol mTemizle = ParcaSembol.of(ParcaSembol.KAPAT_DAIRE, ParcaSembol.Agirlik.YARI_KALIN);
    private final LoxySpringValue mOdak;
    private final LoxySpringValue mKapsamAcik;
    private final LoxySpringValue mTemizleGor;
    private final LoxySpringValue mBasili;
    private final List<String> mJetonlar = new ArrayList<>();
    private final List<Oneri> mOneriler = new ArrayList<>();
    private final List<ParcaSembol> mOneriSembolleri = new ArrayList<>();
    private ParcaSegment mKapsam;
    private Runnable mMikrofonIs;
    private Dinleyici mDinleyici;
    private Boolean mKoyuZorla;
    private boolean mKlavyeyleKay;
    private boolean mOdakta;
    private int mBasilanOneri = -1;
    private int mBasilanBolge;
    private String mYerTutucu = "Ara";
    /** The width being laid out (set in onMeasure, before getWidth() knows it). */
    private int mEn;

    public ParcaAramaAlani(Context c) {
        this(c, null);
    }

    public ParcaAramaAlani(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        setClipChildren(false);
        mVazgecYazi = ParcaYazi.boya(ParcaYazi.Stil.GOVDE, d);
        mJetonYazi = ParcaYazi.boya(ParcaYazi.Stil.ALT_BASLIK_KALIN, d);
        mOneriYazi = ParcaYazi.boya(ParcaYazi.Stil.GOVDE, d);
        mOdak = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SNAPPY), (v, h, s) -> {
            requestLayout();
            invalidate();
            invalidateOutline();
        });
        mKapsamAcik = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SMOOTH), (v, h, s) -> {
            requestLayout();
            invalidate();
        });
        mTemizleGor = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_BOUNCY), (v, h, s) -> invalidate());
        mBasili = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.BASMA), (v, h, s) -> {
            invalidate();
            invalidateOutline();
        });
        mAlan = new EditText(c) {
            @Override
            public boolean onKeyDown(int keyCode, KeyEvent e) {
                // backspace on an empty field takes the last token away
                if (keyCode == KeyEvent.KEYCODE_DEL && length() == 0 && !mJetonlar.isEmpty()) {
                    mJetonlar.remove(mJetonlar.size() - 1);
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    alanYeri();
                    bildir();
                    return true;
                }
                return super.onKeyDown(keyCode, e);
            }
        };
        mAlan.setBackground(null);
        mAlan.setPadding(0, 0, 0, 0);
        mAlan.setSingleLine(true);
        mAlan.setInputType(InputType.TYPE_CLASS_TEXT);
        mAlan.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        mAlan.setGravity(Gravity.CENTER_VERTICAL);
        TextPaint gov = ParcaYazi.boya(ParcaYazi.Stil.GOVDE, d);
        mAlan.setTypeface(gov.getTypeface());
        mAlan.setTextSize(TypedValue.COMPLEX_UNIT_PX, gov.getTextSize());
        mAlan.setHint(mYerTutucu);
        mAlan.setOnFocusChangeListener((v, f) -> odakDegisti(f));
        mAlan.setOnEditorActionListener((v, id, e) -> {
            if (id == EditorInfo.IME_ACTION_SEARCH) {
                if (mDinleyici != null) mDinleyici.arandi(metin(), jetonlar());
                klavyeyiKapat();
                return true;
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
                mTemizleGor.animateTo(s.length() > 0 || !mJetonlar.isEmpty() ? 1f : 0f);
                bildir();
                invalidate();
            }
        });
        addView(mAlan);
        setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                kapsul(mR);
                o.setRoundRect(Math.round(mR.left), Math.round(mR.top), Math.round(mR.right), Math.round(mR.bottom),
                        mR.height() / 2f);
            }
        });
        renkler();
        // Apple's functional layer is glass by default (Anayasa Madde 71, LOXY_SIVI_CAM_YERLERI D1)
        ParcaCam.varsayilan(this, () -> true);
    }

    // ------------------------------------------------------------------ API (chainable)

    public ParcaAramaAlani yerTutucu(String y) {
        mYerTutucu = y == null ? "Ara" : y;
        mAlan.setHint(mYerTutucu);
        setContentDescription(mYerTutucu);
        return this;
    }

    public ParcaAramaAlani dinleyici(Dinleyici l) {
        mDinleyici = l;
        return this;
    }

    /** The microphone at the end of an empty field runs [is] (dictation is the host's: it owns the permission). */
    public ParcaAramaAlani mikrofon(Runnable is) {
        mMikrofonIs = is;
        invalidate();
        return this;
    }

    /** Scopes shown under the field while it has the focus ("Tümü", "Bu Klasör"); none = no scope bar. */
    public ParcaAramaAlani kapsamlar(String... adlar) {
        if (mKapsam != null) {
            removeView(mKapsam);
            mKapsam = null;
        }
        if (adlar != null && adlar.length > 1) {
            mKapsam = new ParcaSegment(getContext());
            mKapsam.setOgeler(adlar);
            mKapsam.setKoyu(mKoyuZorla);
            mKapsam.setDinleyici((s, i, kullanici) -> {
                if (kullanici && mDinleyici != null) mDinleyici.kapsamSecildi(i);
            });
            addView(mKapsam);
        }
        requestLayout();
        return this;
    }

    /** Suggestions under the field (the host updates them as the text changes). */
    public ParcaAramaAlani oneriler(List<Oneri> l) {
        mOneriler.clear();
        mOneriSembolleri.clear();
        if (l != null) {
            for (Oneri o : l) {
                mOneriler.add(o);
                mOneriSembolleri.add(o.sembol >= 0 ? ParcaSembol.of(o.sembol, ParcaSembol.Agirlik.ORTA) : null);
            }
        }
        requestLayout();
        invalidate();
        return this;
    }

    /** A field at the bottom of the screen rides up with the keyboard (iOS 26). */
    public ParcaAramaAlani klavyeyleKay(boolean k) {
        mKlavyeyleKay = k;
        if (k) {
            setWindowInsetsAnimationCallback(new WindowInsetsAnimation.Callback(
                    WindowInsetsAnimation.Callback.DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
                @Override
                public WindowInsets onProgress(WindowInsets i, List<WindowInsetsAnimation> anims) {
                    klavyeyeGore(i);
                    return i;
                }
            });
        } else {
            setWindowInsetsAnimationCallback(null);
            setTranslationY(0f);
        }
        return this;
    }

    public ParcaAramaAlani koyu(Boolean k) {
        mKoyuZorla = k;
        if (mKapsam != null) mKapsam.setKoyu(k);
        renkler();
        invalidate();
        return this;
    }

    public String metin() {
        return mAlan.getText().toString();
    }

    public List<String> jetonlar() {
        return new ArrayList<>(mJetonlar);
    }

    public EditText alan() {
        return mAlan;
    }

    public void temizle() {
        mJetonlar.clear();
        mAlan.setText("");
        alanYeri();
    }

    // ------------------------------------------------------------------ keyboard

    private void klavyeyeGore(WindowInsets i) {
        if (!mKlavyeyleKay || !isAttachedToWindow()) return;
        int ime = i.getInsets(WindowInsets.Type.ime()).bottom;
        // no keyboard, or insets that come before the first layout (no height yet): the field stays where the host put it
        if (ime <= 0 || !isLaidOut()) {
            setTranslationY(0f);
            return;
        }
        int[] k = new int[2];
        getLocationInWindow(k);
        float altKenar = k[1] - getTranslationY() + mBoy * d;
        float klavyeUst = getRootView().getHeight() - ime;
        setTranslationY(-Math.max(0f, altKenar - klavyeUst + 8 * d));
    }

    @Override
    public WindowInsets onApplyWindowInsets(WindowInsets i) {
        klavyeyeGore(i);
        return super.onApplyWindowInsets(i);
    }

    private void klavyeyiKapat() {
        InputMethodManager imm = getContext().getSystemService(InputMethodManager.class);
        if (imm != null) imm.hideSoftInputFromWindow(mAlan.getWindowToken(), 0);
    }

    private void odakDegisti(boolean f) {
        mOdakta = f;
        mOdak.animateTo(f ? 1f : 0f);
        mKapsamAcik.animateTo(f && mKapsam != null ? 1f : 0f);
    }

    private void bildir() {
        if (mDinleyici != null) mDinleyici.metinDegisti(metin(), jetonlar());
    }

    // ------------------------------------------------------------------ layout

    private boolean koyu() {
        if (mKoyuZorla != null) return mKoyuZorla;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    private void renkler() {
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        mAlan.setTextColor(ramp.labelPrimary);
        mAlan.setHintTextColor(ramp.labelSecondary);
        mAlan.setHighlightColor((ParcaVurgu.renk(getContext()) & 0x00FFFFFF) | 0x4D000000);
    }

    private float vazgecEni() {
        return mVazgecYazi.measureText("Vazgeç") + 16 * d;
    }

    private float kapsamYuksekligi() {
        return mKapsam == null ? 0f : (32 + 12) * d;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        mEn = w;
        float acik = Math.max(0f, Math.min(1f, mKapsamAcik.value()));
        float h = mBoy * d + 2 * 4 * d + kapsamYuksekligi() * acik;
        float odak = Math.max(0f, Math.min(1f, mOdak.value()));
        if (!mOneriler.isEmpty()) h += (mOneriler.size() * SATIR_DP * d + 8 * d) * odak;
        setMeasuredDimension(w, resolveSize(Math.round(h), hSpec));
        mAlan.measure(MeasureSpec.makeMeasureSpec(Math.max(0, Math.round(alanEni())), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(Math.round(mBoy * d), MeasureSpec.EXACTLY));
        if (mKapsam != null) {
            mKapsam.measure(MeasureSpec.makeMeasureSpec(Math.max(0, w - Math.round(8 * d)), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(Math.round(40 * d), MeasureSpec.AT_MOST));
        }
    }

    /** The capsule's rectangle now (shortened by "Vazgeç" while focused, swollen a little under the finger). */
    private void kapsul(RectF out) {
        float odak = Math.max(0f, Math.min(1.05f, mOdak.value()));
        float sag = (mEn > 0 ? mEn : getWidth()) - 4 * d - vazgecEni() * odak;
        float b = 1f + 0.025f * Math.max(0f, Math.min(1.2f, mBasili.value()));
        float l = 4 * d;
        float t = 4 * d;
        float w = (sag - l) * b;
        float h = mBoy * d * b;
        float cx = (l + sag) / 2f;
        float cy = t + mBoy * d / 2f;
        out.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
    }

    private float jetonlarEni() {
        float w = 0f;
        for (String j : mJetonlar) w += mJetonYazi.measureText(j) + 20 * d + 6 * d;
        return w;
    }

    private float alanSol() {
        return 4 * d + metinSol() + jetonlarEni();
    }

    /** From the capsule's start to its text: the magnifier's room, wider in a taller field. */
    private float metinSol() {
        return (mBoy - 4f + (mBoy - ALAN_DP) * 0.2f) * d;
    }

    /** The field's height in dp (44 in a page, more where the field is the page's own bar). */
    public ParcaAramaAlani boy(float dp) {
        mBoy = Math.max(ALAN_DP, dp);
        requestLayout();
        invalidate();
        return this;
    }

    private float alanEni() {
        kapsul(mR);
        return Math.max(40 * d, mR.right - 40 * d - alanSol());
    }

    private void alanYeri() {
        requestLayout();
        invalidate();
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int x = Math.round(alanSol());
        int y = Math.round(4 * d);
        mAlan.layout(x, y, x + mAlan.getMeasuredWidth(), y + mAlan.getMeasuredHeight());
        if (mKapsam != null) {
            float acik = Math.max(0f, Math.min(1f, mKapsamAcik.value()));
            int ky = Math.round(4 * d + mBoy * d + 10 * d - (1f - acik) * 16 * d);
            int kx = Math.round(4 * d);
            mKapsam.layout(kx, ky, kx + mKapsam.getMeasuredWidth(), ky + mKapsam.getMeasuredHeight());
            mKapsam.setAlpha(acik);
            mKapsam.setVisibility(acik > 0.01f ? VISIBLE : INVISIBLE);
        }
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void onDraw(Canvas c) {
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        int vurgu = ParcaVurgu.renk(getContext());
        boolean cam = ParcaCam.camli(this);
        kapsul(mKapsul);
        if (cam) {
            invalidateOutline();
        } else {
            // the reference's tertiary fill
            mBoya.setColor(koyu ? 0x3D767680 : 0x1F767680);
            ParcaKenar.govde(c, mKapsul, mKapsul.height() / 2f, mBoya, koyu, d);
        }
        int ikon = cam ? (koyu ? 0xCCFFFFFF : 0x99000000) : ramp.labelSecondary;
        float cy = mKapsul.centerY();
        int g = Math.round((mBoy > ALAN_DP ? 20 : 18) * d);
        float bx = mKapsul.left + mBoy / 2f * d;
        mBuyutec.setBounds(Math.round(bx - g / 2f), Math.round(cy - g / 2f), Math.round(bx + g / 2f),
                Math.round(cy + g / 2f));
        mBuyutec.setTint(ikon);
        mBuyutec.draw(c);
        // tokens
        float x = mKapsul.left + metinSol();
        for (String j : mJetonlar) {
            float w = mJetonYazi.measureText(j) + 20 * d;
            mR.set(x, cy - 14 * d, x + w, cy + 14 * d);
            mBoya.setColor(vurgu);
            LoxySquircle.draw(c, mR, mR.height() / 2f, mBoya);
            mJetonYazi.setColor(0xFFFFFFFF);
            mJetonYazi.setTextAlign(Paint.Align.CENTER);
            c.drawText(j, mR.centerX(), ParcaYazi.ortaTaban(mJetonYazi, cy), mJetonYazi);
            x += w + 6 * d;
        }
        // the end: × once there is text, else the microphone
        float tg = Math.max(0f, Math.min(1.2f, mTemizleGor.value()));
        float ex = mKapsul.right - 22 * d;
        if (tg > 0.01f) {
            int gg = Math.round(18 * d * tg);
            mTemizle.setBounds(Math.round(ex - gg / 2f), Math.round(cy - gg / 2f), Math.round(ex + gg / 2f),
                    Math.round(cy + gg / 2f));
            mTemizle.setTint(cam ? ikon : ramp.labelTertiary);
            mTemizle.draw(c);
        }
        if (mMikrofonIs != null && tg < 0.99f) {
            int gg = Math.round(18 * d * (1f - Math.min(1f, tg)));
            mMikrofon.setBounds(Math.round(ex - gg / 2f), Math.round(cy - gg / 2f), Math.round(ex + gg / 2f),
                    Math.round(cy + gg / 2f));
            mMikrofon.setTint(ikon);
            mMikrofon.draw(c);
        }
        // "Vazgeç"
        float odak = Math.max(0f, Math.min(1f, mOdak.value()));
        if (odak > 0.01f) {
            mVazgecYazi.setColor(vurgu);
            mVazgecYazi.setAlpha(Math.round(255 * odak));
            mVazgecYazi.setTextAlign(Paint.Align.LEFT);
            float vx = getWidth() - vazgecEni() * odak + 8 * d;
            c.drawText("Vazgeç", vx, ParcaYazi.ortaTaban(mVazgecYazi, cy), mVazgecYazi);
        }
        // suggestions
        if (!mOneriler.isEmpty() && odak > 0.01f) {
            float y0 = 4 * d + mBoy * d + 8 * d + kapsamYuksekligi() * Math.max(0f, mKapsamAcik.value());
            int a = Math.round(255 * odak);
            for (int i = 0; i < mOneriler.size(); i++) {
                float ty = y0 + i * SATIR_DP * d;
                if (i == mBasilanOneri) {
                    mR.set(4 * d, ty, getWidth() - 4 * d, ty + SATIR_DP * d);
                    mBoya.setColor(ramp.pressed);
                    LoxySquircle.draw(c, mR, 14 * d, mBoya);
                }
                ParcaSembol s = mOneriSembolleri.get(i);
                float scy = ty + SATIR_DP * d / 2f;
                if (s != null) {
                    int sg = Math.round(18 * d);
                    s.setBounds(Math.round(22 * d - sg / 2f), Math.round(scy - sg / 2f), Math.round(22 * d + sg / 2f),
                            Math.round(scy + sg / 2f));
                    s.setTint(vurgu);
                    s.setAlpha(a);
                    s.draw(c);
                }
                mOneriYazi.setColor(ramp.labelPrimary);
                mOneriYazi.setAlpha(a);
                String y = TextUtils.ellipsize(mOneriler.get(i).yazi, mOneriYazi, getWidth() - 64 * d,
                        TextUtils.TruncateAt.END).toString();
                c.drawText(y, 44 * d, ParcaYazi.ortaTaban(mOneriYazi, scy), mOneriYazi);
            }
        }
    }

    // ------------------------------------------------------------------ touch

    /** 0 nothing, 1 the capsule, 2 the end button (× / microphone), 3 "Vazgeç", 4 a suggestion. */
    private int bolge(float x, float y) {
        kapsul(mR);
        if (y >= mR.top - 6 * d && y <= mR.bottom + 6 * d) {
            if (x > mR.right && mOdakta) return 3;
            if (x > mR.right - 44 * d && x <= mR.right) {
                boolean temizle = mTemizleGor.value() > 0.5f;
                return temizle || mMikrofonIs != null ? 2 : 1;
            }
            if (x >= mR.left) return 1;
        }
        return oneri(y) >= 0 ? 4 : 0;
    }

    private int oneri(float y) {
        if (mOneriler.isEmpty() || mOdak.value() < 0.5f) return -1;
        float y0 = 4 * d + mBoy * d + 8 * d + kapsamYuksekligi() * Math.max(0f, mKapsamAcik.value());
        int i = (int) Math.floor((y - y0) / (SATIR_DP * d));
        return y >= y0 && i >= 0 && i < mOneriler.size() ? i : -1;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        // the end buttons, "Vazgeç" and the suggestions are ours, even over the text field
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            int b = bolge(e.getX(), e.getY());
            return b == 2 || b == 3 || b == 4 || (b == 1 && !mOdakta);
        }
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mBasilanBolge = bolge(e.getX(), e.getY());
                if (mBasilanBolge == 1) mBasili.animateTo(1f);
                if (mBasilanBolge == 4) {
                    mBasilanOneri = oneri(e.getY());
                    invalidate();
                }
                return mBasilanBolge != 0;
            case MotionEvent.ACTION_UP: {
                mBasili.animateTo(0f);
                int b = bolge(e.getX(), e.getY());
                if (b == mBasilanBolge) dokunuldu(b, e.getY());
                mBasilanOneri = -1;
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                mBasili.animateTo(0f);
                mBasilanOneri = -1;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    private void dokunuldu(int b, float y) {
        switch (b) {
            case 1:
                mAlan.requestFocus();
                InputMethodManager imm = getContext().getSystemService(InputMethodManager.class);
                if (imm != null) imm.showSoftInput(mAlan, 0);
                break;
            case 2:
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                if (mTemizleGor.value() > 0.5f) {
                    temizle();
                    mAlan.requestFocus();
                } else if (mMikrofonIs != null) {
                    mMikrofonIs.run();
                }
                break;
            case 3:
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                temizle();
                mAlan.clearFocus();
                klavyeyiKapat();
                if (mDinleyici != null) mDinleyici.vazgecildi();
                break;
            case 4: {
                int i = oneri(y);
                if (i < 0) break;
                Oneri o = mOneriler.get(i);
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                if (o.jeton != null) {
                    mJetonlar.add(o.jeton);
                    mAlan.setText("");
                } else {
                    mAlan.setText(o.yazi);
                    mAlan.setSelection(mAlan.length());
                }
                mTemizleGor.animateTo(1f);
                alanYeri();
                bildir();
                break;
            }
            default:
                break;
        }
    }

    // ------------------------------------------------------------------ accessibility

    @Override
    public CharSequence getAccessibilityClassName() {
        return android.widget.SearchView.class.getName();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (!mJetonlar.isEmpty()) info.setStateDescription(TextUtils.join(", ", mJetonlar));
    }

    @Override
    protected void onDetachedFromWindow() {
        mOdak.stop();
        mKapsamAcik.stop();
        super.onDetachedFromWindow();
    }
}
