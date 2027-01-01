/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewOutlineProvider;
import android.view.accessibility.AccessibilityNodeInfo;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxyHaptics;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

/**
 * Brightness or volume as one large glass body that fills with white (Studio round "denetim", item 340.4): higher than
 * wide it fills from below, wider than high from its start. The level moves as far as the finger does, wherever it went
 * down; past an end the whole body follows the finger a little and springs back.
 */
public class ParcaSutunKaydirici extends View implements CamliParca, TahtaParcasi {

    public interface Dinleyici {
        /** [seviye] 0..1 while the finger moves. */
        void degisti(ParcaSutunKaydirici k, float seviye);

        /** The finger went up. */
        default void bitti(ParcaSutunKaydirici k, float seviye) {
        }

        /** Touched while it cannot be used. */
        default void kapaliyken(ParcaSutunKaydirici k) {
        }
    }

    private static final int BEYAZ = 0xFFFFFFFF;
    private static final int DOLU = 0xF0FFFFFF;
    private static final int KOYU_MUREKKEP = 0xFF1C1C1E;

    private final float d;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mR = new RectF();
    private final Path mKirp = new Path();
    private final Govde mGovde;
    private final LoxySpringValue mSeviye;
    private final LoxySpringValue mBasili;
    private final LoxySpringValue mCekme;
    private int[] mSemboller = {ParcaSembol.GUNES};
    private ParcaSembol mSembol = ParcaSembol.of(ParcaSembol.GUNES, ParcaSembol.Agirlik.YARI_KALIN).optik();
    private int mSembolSira;
    private Dinleyici mDinleyici;
    private Runnable mUzun;
    private boolean mTutuluyor;
    private boolean mKaydi;
    private boolean mUcta;
    private float mHedef;
    private float mBasX;
    private float mBasY;
    private float mBasSeviye;
    private boolean mKullanilir = true;
    private Integer mDolu;
    private Boolean mSayfa;
    /** The level ends as round as the body: on a page, where it stands beside other round things. */
    private boolean mYuvarlak;
    private Runnable mDokunus;
    private final Runnable mUzunBasis = () -> {
        if (mKaydi || mUzun == null) return;
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        birak(false);
        mUzun.run();
    };

    public ParcaSutunKaydirici(Context c) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        mGovde = new Govde(this);
        mSeviye = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.KAYDIRICI), (v, h, s) -> {
            sembolSec();
            invalidate();
        });
        mBasili = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.DENETIM), (v, h, s) -> oynat());
        mCekme = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.DENETIM), (v, h, s) -> oynat());
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), kose());
            }
        });
        setClickable(true);
        setFocusable(true);
        ParcaCam.varsayilan(this, () -> !mGovde.tahtada());
    }

    // ------------------------------------------------------------------ API (chainable)

    /** The symbols from empty to full: the speaker's waves come with the level. */
    public ParcaSutunKaydirici semboller(int... s) {
        if (java.util.Arrays.equals(s, mSemboller)) return this;
        mSemboller = s.clone();
        mSembolSira = -1;
        sembolSec();
        invalidate();
        return this;
    }

    public ParcaSutunKaydirici ad(String a) {
        setContentDescription(a);
        return this;
    }

    /** The phone's own level; left alone while the finger holds it. */
    public ParcaSutunKaydirici seviye(float s) {
        if (mTutuluyor) return this;
        float hedef = Math.max(0f, Math.min(1f, s));
        if (hedef == mHedef) return this;
        mHedef = hedef;
        if (isLaidOut()) mSeviye.animateTo(hedef);
        else mSeviye.snapTo(hedef);
        return this;
    }

    public float seviye() {
        return mHedef;
    }

    /** On a page instead of on glass: a solid well in the page's own tone. */
    public ParcaSutunKaydirici sayfada(boolean koyu) {
        mSayfa = koyu;
        mYuvarlak = true;
        mGovde.ayarla(TahtaParcasi.Zemin.MAT, -1f, koyu);
        return this;
    }

    /** On a page that is one sheet of glass: a veil on it, never a second glass. */
    public ParcaSutunKaydirici camda(boolean koyu) {
        mSayfa = null;
        mYuvarlak = true;
        mGovde.ayarla(TahtaParcasi.Zemin.BEKLIYOR, -1f, koyu);
        return this;
    }

    /** The level in a colour (a settings page's own) instead of the panel's white; the symbol on it stays white. */
    public ParcaSutunKaydirici dolu(Integer renk) {
        mDolu = renk;
        invalidate();
        return this;
    }

    public ParcaSutunKaydirici dinleyici(Dinleyici l) {
        mDinleyici = l;
        return this;
    }

    public ParcaSutunKaydirici uzunBasinca(Runnable r) {
        mUzun = r;
        return this;
    }

    /** A tap that does not move the level (silent and back). */
    public ParcaSutunKaydirici dokununca(Runnable r) {
        mDokunus = r;
        return this;
    }

    /** False: it shows the level but a policy keeps it (touching it tells the listener). */
    public ParcaSutunKaydirici kullanilir(boolean k) {
        mKullanilir = k;
        return this;
    }

    @Override
    public Govde tahtaGovdesi() {
        return mGovde;
    }

    // ------------------------------------------------------------------ drawing

    private boolean dikey() {
        return getHeight() >= getWidth();
    }

    private float kose() {
        return mGovde.kose(getWidth(), getHeight(), ParcaTahta.KOSE * d);
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        setMeasuredDimension(resolveSize(Math.round(ParcaTahta.HUCRE * d), wSpec),
                resolveSize(Math.round((2 * ParcaTahta.HUCRE + ParcaTahta.ARA) * d), hSpec));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        invalidateOutline();
        // a lying slider reaches the edge where the back gesture begins
        setSystemGestureExclusionRects(w > h ? java.util.List.of(new android.graphics.Rect(0, 0, w, h))
                : java.util.List.of());
    }

    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }

    private float goster() {
        return Math.max(0f, Math.min(1f, mSeviye.value()));
    }

    /** The symbol of the level that is shown. */
    private void sembolSec() {
        int n = mSemboller.length;
        float s = goster();
        // the first one means "none at all"
        int i = n == 1 || s <= 0.004f ? 0 : Math.min(n - 1, 1 + (int) (s * (n - 1) * 0.999f));
        if (i == mSembolSira) return;
        mSembolSira = i;
        mSembol = ParcaSembol.of(mSemboller[i], ParcaSembol.Agirlik.YARI_KALIN).optik();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        float kose = kose();
        mR.set(0, 0, w, h);
        if (mSayfa != null) {
            mBoya.setColor(mDolu != null ? LoxyColors.track(mDolu, mSayfa) : LoxyColors.ramp(mSayfa).raised);
            ParcaKenar.govde(c, mR, kose, mBoya, mSayfa, d);
        } else {
            mGovde.ciz(c, mR, kose, mBoya);
        }
        float s = goster();
        boolean dikey = dikey();
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        float boy = dikey ? h : w;
        mBoya.setColor(mDolu != null ? mDolu : DOLU);
        if (s >= 0.999f) {
            LoxySquircle.draw(c, mR, kose, mBoya);
        } else if (s > 0f) {
            mKirp.rewind();
            LoxySquircle.addRect(mKirp, mR, kose, LoxySquircle.N_CARD);
            c.save();
            c.clipPath(mKirp);
            if (mYuvarlak) {
                // on a page the level ends as round as everything else there
                float yum = Math.min(kose, 18 * d);
                if (dikey) mR.set(0, h * (1f - s), w, h + 2 * yum);
                else if (rtl) mR.set(w * (1f - s), 0, w + 2 * yum, h);
                else mR.set(-2 * yum, 0, w * s, h);
                LoxySquircle.draw(c, mR, yum, mBoya);
                mR.set(0, 0, w, h);
            } else if (dikey) c.drawRect(0, h * (1f - s), w, h, mBoya);
            else if (rtl) c.drawRect(w * (1f - s), 0, w, h, mBoya);
            else c.drawRect(0, 0, w * s, h, mBoya);
            c.restore();
        }
        // the glass under a full body lies in another layer: its edge is drawn here
        if (s >= 0.999f && mGovde.tahtada()) ParcaKenar.cizgi(c, mR, kose, mDolu != null ? mDolu : BEYAZ, mGovde.koyu(), d);
        float g = Math.min(dikey ? w : h, 78 * d) * 0.36f;
        float pay = 18 * d;
        float cx = dikey ? w / 2f : rtl ? w - pay - g / 2f : pay + g / 2f;
        float cy = dikey ? h - pay - g / 2f : h / 2f;
        // where the level has passed the middle of the symbol it lies on white
        float gecti = Math.max(0f, Math.min(1f, (s * boy - pay - g * 0.25f) / (g * 0.5f)));
        int bos = mGovde.koyu() ? BEYAZ : KOYU_MUREKKEP;
        mSembol.setTint(LoxyColors.mix(bos, mDolu != null ? BEYAZ : KOYU_MUREKKEP, gecti));
        mSembol.setBounds(Math.round(cx - g / 2f), Math.round(cy - g / 2f), Math.round(cx + g / 2f),
                Math.round(cy + g / 2f));
        mSembol.draw(c);
    }

    // ------------------------------------------------------------------ touch

    /** The body as the finger holds it: a little larger, and pulled along past an end. */
    private void oynat() {
        float c = mCekme.value() * 10 * d;
        boolean dikey = dikey();
        mGovde.hareket(1f + 0.035f * Math.max(0f, mBasili.value()), dikey ? 0f : c, dikey ? -c : 0f);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (!mKullanilir) {
                    if (mDinleyici != null) mDinleyici.kapaliyken(this);
                    LoxyHaptics.reject(this);
                    return true;
                }
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                mTutuluyor = true;
                mKaydi = false;
                mBasX = e.getRawX();
                mBasY = e.getRawY();
                mBasSeviye = goster();
                mUcta = mBasSeviye <= 0f || mBasSeviye >= 1f;
                mBasili.animateTo(1f);
                if (mUzun != null) postDelayed(mUzunBasis, ViewConfiguration.getLongPressTimeout());
                return true;
            case MotionEvent.ACTION_MOVE: {
                if (!mTutuluyor) return true;
                boolean dikey = dikey();
                float yol = dikey ? mBasY - e.getRawY() : e.getRawX() - mBasX;
                if (!dikey && getLayoutDirection() == LAYOUT_DIRECTION_RTL) yol = -yol;
                float esik = 4 * d;
                if (!mKaydi && Math.abs(yol) < esik) return true;
                if (!mKaydi) {
                    mKaydi = true;
                    removeCallbacks(mUzunBasis);
                    // the level starts under the finger, without a step
                    float at = Math.copySign(esik, yol);
                    if (dikey) mBasY -= at;
                    else mBasX += getLayoutDirection() == LAYOUT_DIRECTION_RTL ? -at : at;
                    yol -= at;
                }
                float ham = mBasSeviye + yol / Math.max(1f, dikey ? getHeight() : getWidth());
                float s = Math.max(0f, Math.min(1f, ham));
                float tasma = ham - s;
                // the further out, the less it gives
                mCekme.snapTo(Math.signum(tasma) * (1f - 1f / (1f + 3f * Math.abs(tasma))));
                boolean ucta = s <= 0f || s >= 1f;
                if (ucta && !mUcta) LoxyHaptics.edge(this);
                mUcta = ucta;
                if (s != mHedef) {
                    mHedef = s;
                    mSeviye.snapTo(s);
                    if (mDinleyici != null) mDinleyici.degisti(this, s);
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                boolean dokunus = mTutuluyor && !mKaydi;
                birak(mKaydi);
                if (dokunus) performClick();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                birak(mKaydi);
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean performClick() {
        boolean biri = super.performClick();
        if (mDokunus == null) return biri;
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        mDokunus.run();
        return true;
    }

    private void birak(boolean bitti) {
        removeCallbacks(mUzunBasis);
        if (!mTutuluyor) return;
        mTutuluyor = false;
        mBasili.animateTo(0f);
        mCekme.animateTo(0f);
        if (bitti && mDinleyici != null) mDinleyici.bitti(this, mHedef);
    }

    /** Whether the finger holds it. */
    public boolean tutuluyor() {
        return mTutuluyor;
    }

    @Override
    protected void onDetachedFromWindow() {
        birak(mKaydi);
        super.onDetachedFromWindow();
    }

    // ------------------------------------------------------------------ accessibility

    @Override
    public CharSequence getAccessibilityClassName() {
        return android.widget.SeekBar.class.getName();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setRangeInfo(new AccessibilityNodeInfo.RangeInfo(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_PERCENT, 0f,
                100f, mHedef * 100f));
        if (!mKullanilir) return;
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS);
        if (mHedef < 1f) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        if (mHedef > 0f) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle args) {
        if (mKullanilir) {
            float s = -1f;
            if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) s = mHedef + 0.1f;
            else if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) s = Math.max(0f, mHedef - 0.1f);
            else if (action == AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId() && args != null) {
                s = args.getFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, -100f) / 100f;
            }
            if (s >= 0f) {
                seviye(s);
                if (mDinleyici != null) {
                    mDinleyici.degisti(this, mHedef);
                    mDinleyici.bitti(this, mHedef);
                }
                return true;
            }
        }
        return super.performAccessibilityAction(action, args);
    }
}
