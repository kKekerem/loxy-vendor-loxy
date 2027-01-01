/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewOutlineProvider;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

/**
 * What plays, in a glass square two cells wide (Studio round "denetim", item 340.4): the cover and the way to choose
 * where the sound goes, title and artist, and back / play / forward. A tap on the card opens the player. With nothing
 * playing it says so and its buttons are pale: it never shows a song that is not there.
 */
public class ParcaMedyaKutusu extends View implements CamliParca, TahtaParcasi {

    /** The buttons, also their order for a screen reader. */
    public static final int GERI = 0;
    public static final int OYNAT = 1;
    public static final int ILERI = 2;
    public static final int CIKIS = 3;

    private static final float PAY = 16f;
    private static final float KAPAK = 52f;

    private final float d;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final TextPaint mBaslikBoya;
    private final TextPaint mAltBoya;
    private final RectF mR = new RectF();
    private final RectF mKapakYeri = new RectF();
    private final Path mYol = new Path();
    private final RectF[] mYer = {new RectF(), new RectF(), new RectF(), new RectF()};
    private final Runnable[] mIs = new Runnable[4];
    private final LoxySpringValue[] mBasili = new LoxySpringValue[4];
    private final LoxySpringValue mKart;
    private final Govde mTahta;
    private final ParcaSembol[] mSembol = {
            ParcaSembol.of(ParcaSembol.GERI_SAR, ParcaSembol.Agirlik.KALIN),
            ParcaSembol.of(ParcaSembol.OYNAT, ParcaSembol.Agirlik.KALIN),
            ParcaSembol.of(ParcaSembol.ILERI, ParcaSembol.Agirlik.KALIN),
            ParcaSembol.of(ParcaSembol.YANSITMA, ParcaSembol.Agirlik.YARI_KALIN),
    };
    private final ParcaSembol mDuraklat = ParcaSembol.of(ParcaSembol.DURAKLAT, ParcaSembol.Agirlik.KALIN);
    private final ParcaSembol mNota = ParcaSembol.of(ParcaSembol.MUZIK, ParcaSembol.Agirlik.YARI_KALIN);
    private final String[] mSoylenen = {"Önceki", "Oynat", "Sonraki", "Ses çıkışı"};

    private String mBaslik;
    private String mAlt;
    private String mBos = "Çalmıyor";
    private Bitmap mKapak;
    private Drawable mUygulama;
    private Shader mKapakBoyasi;
    private boolean mCaliyor;
    private boolean mZeminKoyu = true;
    private Runnable mAc;
    private Runnable mUzun;
    /** Which player is shown and of how many; a swipe over the card goes to the next. */
    private int mSira;
    private int mKac = 1;
    private java.util.function.IntConsumer mSecince;
    private final LoxySpringValue mKayma;
    private float mBasX;
    private boolean mKayiyor;
    /** One cell high: the cover, the text and the buttons stand in a row; [mDar] has no room for the text. */
    private boolean mYatay;
    private boolean mDar;
    private int mDokunulan = -1;
    private boolean mUzunOldu;
    private final Runnable mUzunBasis = () -> {
        mUzunOldu = true;
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        birak();
        if (mUzun != null) mUzun.run();
    };

    public ParcaMedyaKutusu(Context c) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        mTahta = new Govde(this);
        mBaslikBoya = ParcaYazi.boya(ParcaYazi.Stil.ALT_BASLIK_KALIN, d);
        mAltBoya = ParcaYazi.boya(ParcaYazi.Stil.DIPNOT, d);
        for (int i = 0; i < mBasili.length; i++) {
            mBasili[i] = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.BASMA), (v, h, s) -> invalidate());
        }
        mKart = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.DENETIM),
                (v, h, s) -> mTahta.hareket(1f + 0.03f * Math.max(0f, v), 0f, 0f));
        mKayma = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SNAPPY), (v, h, s) -> invalidate());
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), kose());
            }
        });
        setClickable(true);
        setFocusable(true);
        ParcaCam.varsayilan(this, () -> !mTahta.tahtada());
    }

    // ------------------------------------------------------------------ API (chainable)

    /** What plays; a null title means nothing does. */
    public ParcaMedyaKutusu calan(String baslik, String alt, boolean caliyor) {
        if (TextUtils.equals(baslik, mBaslik) && TextUtils.equals(alt, mAlt) && caliyor == mCaliyor) return this;
        if (caliyor != mCaliyor && mBaslik != null) mSembol[OYNAT].oynat(this);
        mBaslik = baslik;
        mAlt = alt;
        mCaliyor = caliyor;
        mSoylenen[OYNAT] = caliyor ? "Duraklat" : "Oynat";
        setContentDescription(baslik == null ? mBos : TextUtils.isEmpty(alt) ? baslik : baslik + ", " + alt);
        invalidate();
        return this;
    }

    /** The cover; without one the player's own icon stands in its place, else a note. */
    public ParcaMedyaKutusu kapak(Bitmap b, Drawable uygulama) {
        if (b == mKapak && uygulama == mUygulama) return this;
        mKapak = b;
        mUygulama = uygulama == null ? null : uygulama.mutate();
        // the picture's copy on the graphics card: a software copy would be uploaded again for the first frame
        mKapakBoyasi = b == null || b.isRecycled() ? null
                : new android.graphics.BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        kapagiOturt();
        invalidate();
        return this;
    }

    /** What a button does; null: it is not there right now (pale). */
    public ParcaMedyaKutusu dugme(int hangi, Runnable is) {
        boolean degisti = (is == null) != (mIs[hangi] == null);
        mIs[hangi] = is;
        if (degisti) invalidate();
        return this;
    }

    /** Several players: this is number [sira] of [kac]; [secince] hears which one the finger asks for. */
    public ParcaMedyaKutusu sayfalar(int sira, int kac, java.util.function.IntConsumer secince) {
        mSira = sira;
        mKac = kac;
        mSecince = secince;
        return this;
    }

    /** Opens the player. */
    public ParcaMedyaKutusu acinca(Runnable r) {
        mAc = r;
        return this;
    }

    public ParcaMedyaKutusu uzunBasinca(Runnable r) {
        mUzun = r;
        return this;
    }

    /** Whether what lies behind the glass is dark. */
    public ParcaMedyaKutusu zemin(boolean koyu) {
        if (koyu == mZeminKoyu) return this;
        mZeminKoyu = koyu;
        invalidate();
        return this;
    }

    // ------------------------------------------------------------------ geometry

    @Override
    public Govde tahtaGovdesi() {
        return mTahta;
    }

    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }

    private float kose() {
        return mTahta.kose(getWidth(), getHeight(), ParcaTahta.KOSE * d);
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int tam = Math.round((2 * ParcaTahta.HUCRE + ParcaTahta.ARA) * d);
        setMeasuredDimension(resolveSize(tam, wSpec), resolveSize(tam, hSpec));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        mYatay = w > 1.5f * h;
        mDar = mYatay && w < 3.2f * h;
        if (mYatay) {
            yatayDiz(w, h, rtl);
            kapagiOturt();
            invalidateOutline();
            return;
        }
        float pay = PAY * d;
        float k = Math.min(KAPAK * d, h * 0.32f);
        float kx = rtl ? w - pay - k : pay;
        mKapakYeri.set(kx, pay, kx + k, pay + k);
        // the round button for the output stands in the corner opposite the cover, on the corner's own circle
        float cy = pay + 17 * d;
        float cx = rtl ? pay + 17 * d : w - pay - 17 * d;
        yer(CIKIS, cx, cy, 22 * d);
        float alt = h - pay - 15 * d;
        float adim = Math.min(48 * d, (w - 2 * pay) / 3f);
        yer(GERI, w / 2f - adim, alt, 23 * d);
        yer(OYNAT, w / 2f, alt, 24 * d);
        yer(ILERI, w / 2f + adim, alt, 23 * d);
        kapagiOturt();
        invalidateOutline();
    }

    /** One cell high: the cover at the start, the buttons at the end, as far from the round ends as from the edge. */
    private void yatayDiz(int w, int h, boolean rtl) {
        float k = h - 2 * 13 * d;
        float kx = 17 * d;
        mKapakYeri.set(rtl ? w - kx - k : kx, h / 2f - k / 2f, rtl ? w - kx : kx + k, h / 2f + k / 2f);
        float adim = 44 * d;
        float son = w - 36 * d;
        int[] sira = mDar ? new int[] {ILERI, OYNAT} : new int[] {ILERI, OYNAT, GERI};
        for (RectF y : mYer) y.setEmpty();
        for (int i = 0; i < sira.length; i++) {
            float cx = son - i * adim;
            yer(sira[i], rtl ? w - cx : cx, h / 2f, 22 * d);
        }
    }

    private void yer(int i, float cx, float cy, float r) {
        mYer[i].set(cx - r, cy - r, cx + r, cy + r);
    }

    /** The cover fills its square, whatever its own shape. */
    private void kapagiOturt() {
        if (mKapakBoyasi == null || mKapakYeri.isEmpty()) return;
        float s = Math.max(mKapakYeri.width() / mKapak.getWidth(), mKapakYeri.height() / mKapak.getHeight());
        Matrix m = new Matrix();
        m.setScale(s, s);
        m.postTranslate(mKapakYeri.centerX() - mKapak.getWidth() * s / 2f,
                mKapakYeri.centerY() - mKapak.getHeight() * s / 2f);
        mKapakBoyasi.setLocalMatrix(m);
    }

    // ------------------------------------------------------------------ drawing

    private int murekkep(float a) {
        int renk = mZeminKoyu ? 0xFFFFFF : 0x1C1C1E;
        return Math.round(255 * a) << 24 | renk;
    }

    @Override
    protected void onDraw(Canvas c) {
        mR.set(0, 0, getWidth(), getHeight());
        if (mTahta.tahtada()) {
            mZeminKoyu = mTahta.koyu();
            mTahta.ciz(c, mR, kose(), mBoya);
        } else if (!ParcaCam.camli(this)) {
            mBoya.setColor(LoxyColors.ramp(mZeminKoyu).cell);
            ParcaKenar.govde(c, mR, kose(), mBoya, mZeminKoyu, d);
        }
        float kay = mKayma.value();
        if (Math.abs(kay) > 0.5f) {
            // the other player's cover and name slide in; the buttons stay where they are
            float a = 1f - Math.min(1f, Math.abs(kay) / (0.45f * getWidth()));
            c.saveLayerAlpha(mR, Math.round(255 * a));
            c.translate(kay, 0f);
            kapakCiz(c);
            yaziCiz(c);
            c.restore();
        } else {
            kapakCiz(c);
            yaziCiz(c);
        }
        dugmeCiz(c, CIKIS, mSembol[CIKIS], 19 * d);
        dugmeCiz(c, GERI, mSembol[GERI], 24 * d);
        dugmeCiz(c, OYNAT, mCaliyor ? mDuraklat : mSembol[OYNAT], 28 * d);
        dugmeCiz(c, ILERI, mSembol[ILERI], 24 * d);
    }

    private void kapakCiz(Canvas c) {
        float kose = mKapakYeri.width() * 0.26f;
        mYol.rewind();
        LoxySquircle.addRect(mYol, mKapakYeri, kose, LoxySquircle.N_CARD);
        if (mKapakBoyasi != null) {
            mBoya.setColor(0xFF000000);
            mBoya.setShader(mKapakBoyasi);
            c.drawPath(mYol, mBoya);
            mBoya.setShader(null);
            ParcaKenar.cizgi(c, mKapakYeri, kose, 0xFF3A3A3C, true, d);
            return;
        }
        mBoya.setColor(murekkep(mZeminKoyu ? 0.18f : 0.10f));
        c.drawPath(mYol, mBoya);
        ParcaKenar.cizgi(c, mKapakYeri, kose, mBoya.getColor(), mZeminKoyu, d);
        Drawable s = mBaslik != null && mUygulama != null ? mUygulama : mNota;
        int g = Math.round(mKapakYeri.width() * 0.46f);
        int x = Math.round(mKapakYeri.centerX() - g / 2f);
        int y = Math.round(mKapakYeri.centerY() - g / 2f);
        s.setBounds(x, y, x + g, y + g);
        s.setTint(murekkep(0.6f));
        s.draw(c);
    }

    private void yaziCiz(Canvas c) {
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        if (mDar) return;
        float pay = PAY * d;
        float en = getWidth() - 2 * pay;
        float x = rtl ? getWidth() - pay : pay;
        if (mYatay) {
            x = rtl ? mKapakYeri.left - 12 * d : mKapakYeri.right + 12 * d;
            en = Math.abs((rtl ? mYer[GERI].right : mYer[GERI].left) - x) - 4 * d;
        }
        Paint.Align h = rtl ? Paint.Align.RIGHT : Paint.Align.LEFT;
        mBaslikBoya.setTextAlign(h);
        mAltBoya.setTextAlign(h);
        // the two lines stand in the middle between the cover and the buttons
        float orta = mYatay ? getHeight() / 2f : (mKapakYeri.bottom + mYer[OYNAT].centerY() - 14 * d) / 2f;
        if (mBaslik == null) {
            mBaslikBoya.setColor(murekkep(0.6f));
            c.drawText(sigdir(mBos, mBaslikBoya, en), x, ParcaYazi.ortaTaban(mBaslikBoya, orta), mBaslikBoya);
            return;
        }
        boolean tek = TextUtils.isEmpty(mAlt);
        mBaslikBoya.setColor(murekkep(1f));
        c.drawText(sigdir(mBaslik, mBaslikBoya, en), x,
                ParcaYazi.ortaTaban(mBaslikBoya, tek ? orta : orta - 9 * d), mBaslikBoya);
        if (tek) return;
        mAltBoya.setColor(murekkep(0.7f));
        c.drawText(sigdir(mAlt, mAltBoya, en), x, ParcaYazi.ortaTaban(mAltBoya, orta + 9 * d), mAltBoya);
    }

    private static String sigdir(String s, TextPaint p, float en) {
        return TextUtils.ellipsize(s, p, en, TextUtils.TruncateAt.END).toString();
    }

    private void dugmeCiz(Canvas c, int i, ParcaSembol s, float boy) {
        RectF y = mYer[i];
        if (y.isEmpty()) return;
        float b = Math.max(0f, mBasili[i].value());
        boolean cikis = i == CIKIS;
        if (cikis || b > 0.01f) {
            // the output always stands on its disc; the others show one under the finger
            float r = cikis ? 17 * d * (1f + 0.08f * b) : y.width() / 2f * (0.7f + 0.3f * Math.min(1f, b));
            mBoya.setColor(murekkep(cikis ? 0.14f + 0.10f * Math.min(1f, b) : 0.16f * Math.min(1f, b)));
            if (cikis) ParcaKenar.daireGovde(c, y.centerX(), y.centerY(), r, mBoya, mZeminKoyu, d);
            else c.drawCircle(y.centerX(), y.centerY(), r, mBoya);
        }
        float g = boy * (1f - 0.12f * b);
        s.setBounds(Math.round(y.centerX() - g / 2f), Math.round(y.centerY() - g / 2f),
                Math.round(y.centerX() + g / 2f), Math.round(y.centerY() + g / 2f));
        s.setTint(murekkep(mIs[i] == null ? 0.32f : 1f));
        s.draw(c);
    }

    // ------------------------------------------------------------------ touch

    /** The button at a point, or -1 for the card itself. */
    private int bul(float x, float y) {
        for (int i = 0; i < mYer.length; i++) {
            if (mYer[i].contains(x, y)) return i;
        }
        return -1;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mUzunOldu = false;
                mKayiyor = false;
                mBasX = e.getX();
                mDokunulan = bul(e.getX(), e.getY());
                setPressed(true);
                if (mDokunulan < 0) mKart.animateTo(1f);
                else if (mIs[mDokunulan] != null) mBasili[mDokunulan].animateTo(1f);
                if (mUzun != null && mDokunulan < 0) {
                    postDelayed(mUzunBasis, ViewConfiguration.getLongPressTimeout());
                }
                return true;
            case MotionEvent.ACTION_MOVE: {
                float yol = e.getX() - mBasX;
                if (!mKayiyor && mKac > 1 && !mUzunOldu
                        && Math.abs(yol) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                    mKayiyor = true;
                    birak();
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (mKayiyor) {
                    mKayma.snapTo(0.7f * yol);
                    return true;
                }
                float pay = 16 * d;
                RectF y = mDokunulan < 0 ? mR : mYer[mDokunulan];
                if (isPressed() && (e.getX() < y.left - pay || e.getX() > y.right + pay || e.getY() < y.top - pay
                        || e.getY() > y.bottom + pay)) {
                    birak();
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                if (mKayiyor) {
                    kaydir(e.getX() - mBasX);
                    return true;
                }
                boolean olsun = isPressed() && !mUzunOldu;
                int i = mDokunulan;
                birak();
                if (olsun) calistir(i);
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                birak();
                if (mKayiyor) mKayma.animateTo(0f);
                mKayiyor = false;
                return true;
            default:
                return true;
        }
    }

    /** The finger let go after a swipe: far enough, the next player comes in from the other side. */
    private void kaydir(float yol) {
        mKayiyor = false;
        boolean ileri = getLayoutDirection() == LAYOUT_DIRECTION_RTL ? yol > 0 : yol < 0;
        int yeni = mSira + (ileri ? 1 : -1);
        if (Math.abs(yol) > 0.22f * getWidth() && yeni >= 0 && yeni < mKac && mSecince != null) {
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            mKayma.snapTo(-Math.signum(yol) * 0.4f * getWidth());
            mSecince.accept(yeni);
        }
        mKayma.animateTo(0f);
    }

    private void birak() {
        removeCallbacks(mUzunBasis);
        setPressed(false);
        mKart.animateTo(0f);
        for (LoxySpringValue b : mBasili) b.animateTo(0f);
    }

    private void calistir(int i) {
        Runnable is = i < 0 ? mAc : mIs[i];
        if (is == null) return;
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        if (i < 0) playSoundEffect(android.view.SoundEffectConstants.CLICK);
        else mSembol[i].oynat(this);
        is.run();
    }

    @Override
    public boolean performClick() {
        super.performClick();
        calistir(-1);
        return true;
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(mUzunBasis);
        super.onDetachedFromWindow();
    }

    // ------------------------------------------------------------------ accessibility

    private final AccessibilityNodeProvider mOkuyucu = new AccessibilityNodeProvider() {
        @Override
        public AccessibilityNodeInfo createAccessibilityNodeInfo(int id) {
            if (id == HOST_VIEW_ID) {
                AccessibilityNodeInfo n = AccessibilityNodeInfo.obtain(ParcaMedyaKutusu.this);
                onInitializeAccessibilityNodeInfo(n);
                for (int i = 0; i < mYer.length; i++) n.addChild(ParcaMedyaKutusu.this, i);
                return n;
            }
            if (id < 0 || id >= mYer.length) return null;
            AccessibilityNodeInfo n = AccessibilityNodeInfo.obtain(ParcaMedyaKutusu.this, id);
            n.setPackageName(getContext().getPackageName());
            n.setClassName(android.widget.Button.class.getName());
            n.setContentDescription(mSoylenen[id]);
            n.setParent(ParcaMedyaKutusu.this);
            n.setEnabled(mIs[id] != null);
            n.setClickable(true);
            n.setVisibleToUser(isShown() && !mYer[id].isEmpty());
            n.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);
            android.graphics.Rect r = new android.graphics.Rect();
            mYer[id].round(r);
            int[] p = new int[2];
            getLocationOnScreen(p);
            r.offset(p[0], p[1]);
            n.setBoundsInScreen(r);
            return n;
        }

        @Override
        public boolean performAction(int id, int action, Bundle args) {
            if (id == HOST_VIEW_ID) return performAccessibilityAction(action, args);
            if (action != AccessibilityNodeInfo.ACTION_CLICK || id < 0 || id >= mIs.length || mIs[id] == null) {
                return false;
            }
            calistir(id);
            return true;
        }
    };

    @Override
    public AccessibilityNodeProvider getAccessibilityNodeProvider() {
        return mOkuyucu;
    }
}
