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
import android.os.Parcelable;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Checkable;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxyEdge;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

/**
 * Loxy switch, saved from Stüdyo round "anahtar" v3 (user, 4 Dec 07:45: "Çok iyi").
 *
 * <p>Look: a 63 x 28 dp capsule track, green when on, light grey (dark: #39393D) when off; a white 39 x 24 dp
 * capsule knob with a soft shadow. Optional on/off marks ("I" bar on the left when on, "O" ring on the right when
 * off), centred in the strip the knob leaves free (v3 fix: they sat under the knob's edge before).
 *
 * <p>Motion (Apple: "the knob transforms into Liquid Glass during interaction"): when the finger lands, the knob
 * lifts 4 dp, stretches 8 dp and turns into glass ({@link ParcaMercek}) that bends the track under it. Dragging
 * moves it; on release it turns white again and travels on the {@link ParcaYay#ANAHTAR} spring, overshooting a
 * little and settling. With reduced motion the knob does not swell and the spring is critically damped.
 *
 * <p>It is a real control: {@link Checkable}, keyboard (space / enter / d-pad centre), accessibility (announced as
 * a switch with "Açık" / "Kapalı"), right-to-left (on = knob on the left), disabled state, saved state, haptics on
 * every change, and a 44 dp minimum touch target.
 */
public class ParcaAnahtar extends View implements Checkable, CamliParca {
    /** How much larger the track looks through the held knob (the glass file). */
    private static final String BUYUTME = "parca.tutamak.buyut_anahtar";

    /** Visual styles kept from the round (the others were dropped: no translucent tracks, rule 165.1). */
    public enum Bicim {
        /** Default: 63 x 28 track, 39 x 24 capsule knob. */
        STANDART(63f, 28f, 39f, 24f, false, false, false),
        /** With the on/off marks. */
        ETIKETLI(63f, 28f, 39f, 24f, true, false, false),
        /** The older proportions: 51 x 31, round knob. */
        KLASIK(51f, 31f, 27f, 27f, false, false, false),
        /** A check / cross inside the knob. */
        SEMBOLLU(63f, 28f, 39f, 24f, false, true, false),
        /** Compact (dense lists): 48 x 22. */
        KUCUK(48f, 22f, 29f, 18f, false, false, false),
        /** Outlined when off, with bolder marks (high contrast). */
        CERCEVELI(63f, 28f, 39f, 24f, true, false, true);

        final float rayG;
        final float rayY;
        final float topuzG;
        final float topuzY;
        final boolean etiket;
        final boolean sembol;
        final boolean cerceve;

        Bicim(float rayG, float rayY, float topuzG, float topuzY, boolean etiket, boolean sembol, boolean cerceve) {
            this.rayG = rayG;
            this.rayY = rayY;
            this.topuzG = topuzG;
            this.topuzY = topuzY;
            this.etiket = etiket;
            this.sembol = sembol;
            this.cerceve = cerceve;
        }
    }

    /** Called when the user (or code) changes the state. */
    public interface Dinleyici {
        void degisti(ParcaAnahtar a, boolean acik);
    }

    private final float mDensity;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRay = new RectF();
    private final RectF mTopuz = new RectF();
    private final RectF mTmp = new RectF();
    /** THE glass as the held knob's lens (bends the track; what is behind comes from the glass, never black). */
    private final ParcaMercek mMercek;
    private final LoxySpringValue mKonum;
    private final LoxySpringValue mBasili;
    private final int mTouchSlop;
    private Bicim mBicim;
    /** The page chose the look itself; otherwise it is the user's (Loxy UI, "Anahtar görünümü"). */
    private boolean mBicimOzel;
    private Boolean mKoyuZorla;
    private int mAcikRenk;
    private boolean mAcikRenkOzel;
    private boolean mAcik;
    private Dinleyici mDinleyici;
    private float mDownX;
    private float mDownY;
    private float mDownKonum;
    private boolean mSurukleniyor;
    private boolean mDokunuyor;
    private boolean mBildirimde;
    private ParcaSembol mOnay;
    private ParcaSembol mCarpi;
    /** Knob speed (track lengths per second): the knob stretches with it, switching on AND off. */
    private float mHiz;

    public ParcaAnahtar(Context context) {
        this(context, null);
    }

    public ParcaAnahtar(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDensity = getResources().getDisplayMetrics().density;
        mTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        mMercek = new ParcaMercek(this);
        mBicim = ParcaVurgu.anahtar(context);
        // the glass shape (when the part is glass): the track capsule
        setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                o.setRoundRect(Math.round(mRay.left), Math.round(mRay.top), Math.round(mRay.right),
                        Math.round(mRay.bottom), mRay.height() / 2f);
            }
        });
        mKonum = new LoxySpringValue(0f, ParcaYay.uygun(context, ParcaYay.ANAHTAR), (v, vel, s) -> {
            mHiz = vel;
            invalidate();
        });
        mBasili = new LoxySpringValue(0f, ParcaYay.uygun(context, ParcaYay.TOPUZ_CAM), (v, vel, s) -> invalidate());
        setClickable(true);
        setFocusable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        mAcikRenk = ParcaVurgu.anahtarRengi(context, koyu());
    }

    /** Seen (again): the user may have chosen another look or colour for the switches meanwhile. */
    @Override
    public void onVisibilityAggregated(boolean gorunur) {
        super.onVisibilityAggregated(gorunur);
        if (!gorunur) return;
        Bicim b = mBicimOzel ? mBicim : ParcaVurgu.anahtar(getContext());
        int renk = mAcikRenkOzel ? mAcikRenk : ParcaVurgu.anahtarRengi(getContext(), koyu());
        if (b == mBicim && renk == mAcikRenk) return;
        mBicim = b;
        mAcikRenk = renk;
        requestLayout();
        invalidate();
    }

    // ------------------------------------------------------------------ API


    public void setBicim(Bicim b) {
        mBicimOzel = b != null;
        mBicim = b == null ? ParcaVurgu.anahtar(getContext()) : b;
        requestLayout();
        invalidate();
    }

    public Bicim getBicim() {
        return mBicim;
    }

    /** A custom "on" colour (item 161.3: green by default, e.g. purple possible). */
    public void setAcikRenk(int renk) {
        mAcikRenk = renk;
        mAcikRenkOzel = true;
        invalidate();
    }

    /** Forces dark or light drawing; null follows the configuration. */
    public void setKoyu(Boolean koyu) {
        mKoyuZorla = koyu;
        if (!mAcikRenkOzel) mAcikRenk = ParcaVurgu.anahtarRengi(getContext(), koyu());
        invalidate();
    }

    public void setDinleyici(Dinleyici d) {
        mDinleyici = d;
    }

    @Override
    public boolean isChecked() {
        return mAcik;
    }

    @Override
    public void setChecked(boolean acik) {
        setChecked(acik, isAttachedToWindow() && isLaidOut());
    }

    /** Sets the state; [animasyon] false snaps (restoring state, initial binding). */
    public void setChecked(boolean acik, boolean animasyon) {
        if (mAcik == acik) {
            if (!animasyon) mKonum.snapTo(acik ? 1f : 0f);
            return;
        }
        mAcik = acik;
        if (animasyon) mKonum.animateTo(acik ? 1f : 0f);
        else mKonum.snapTo(acik ? 1f : 0f);
        refreshDrawableState();
        if (!mBildirimde) {
            mBildirimde = true;
            if (mDinleyici != null) mDinleyici.degisti(this, acik);
            mBildirimde = false;
        }
        sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_CLICKED);
        invalidate();
    }

    @Override
    public void toggle() {
        setChecked(!mAcik);
    }

    @Override
    public boolean performClick() {
        toggle();
        boolean handled = super.performClick();
        if (!handled) playSoundEffect(android.view.SoundEffectConstants.CLICK);
        return true;
    }

    // ------------------------------------------------------------------ measuring

    private boolean koyu() {
        if (mKoyuZorla != null) return mKoyuZorla;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    private boolean rtl() {
        return getLayoutDirection() == LAYOUT_DIRECTION_RTL;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        // 6 dp each side: the held knob stretches and lifts past the track
        int w = Math.round((mBicim.rayG + 12f) * mDensity) + getPaddingLeft() + getPaddingRight();
        int h = Math.max(Math.round(44f * mDensity), Math.round(mBicim.rayY * mDensity)) + getPaddingTop()
                + getPaddingBottom();
        setMeasuredDimension(resolveSize(w, wSpec), resolveSize(h, hSpec));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        float tw = mBicim.rayG * mDensity;
        float th = mBicim.rayY * mDensity;
        float cx = getPaddingLeft() + (w - getPaddingLeft() - getPaddingRight()) / 2f;
        float cy = getPaddingTop() + (h - getPaddingTop() - getPaddingBottom()) / 2f;
        mRay.set(cx - tw / 2f, cy - th / 2f, cx + tw / 2f, cy + th / 2f);
        invalidateOutline();
    }

    // ------------------------------------------------------------------ drawing

    private int kapaliRenk() {
        return koyu() ? 0xFF39393D : 0xFFE9E9EB;
    }

    private float konum() {
        return Math.max(0f, Math.min(1f, mKonum.value()));
    }

    /** The track (with its marks) into [c] at [r]. */
    private void rayCiz(Canvas c, RectF r) {
        float p = konum();
        float rad = r.height() / 2f;
        mPaint.setStyle(Paint.Style.FILL);
        mPaint.setColor(LoxyColors.mix(kapaliRenk(), mAcikRenk, p));
        ParcaKenar.govde(c, r, rad, mPaint, koyu(), mDensity);
        if (mBicim.cerceve && p < 0.99f) {
            mPaint.setStyle(Paint.Style.STROKE);
            mPaint.setStrokeWidth(1.5f * mDensity);
            int tertiary = koyu() ? 0xFF8E8E93 : 0xFFAEAEB2;
            mPaint.setColor((tertiary & 0x00FFFFFF) | (Math.round(255 * 0.6f * (1f - p)) << 24));
            LoxySquircle.draw(c, r, rad, mPaint);
            mPaint.setStyle(Paint.Style.FILL);
        }
        if (mBicim.etiket) isaretler(c, r, p);
    }

    /** The on/off marks, centred in the strip the knob leaves free. */
    private void isaretler(Canvas c, RectF r, float p) {
        {
            float inset = (r.height() - mBicim.topuzY * mDensity) / 2f;
            float bos = r.width() - 2f * inset - mBicim.topuzG * mDensity;
            float bas = r.left + inset + bos / 2f;
            float son = r.right - inset - bos / 2f;
            float onX = rtl() ? son : bas;
            float offX = rtl() ? bas : son;
            float cy = r.centerY();
            boolean kalin = mBicim.cerceve;
            float lw = (kalin ? 2.2f : 1.6f) * mDensity;
            float bh = r.height() * (kalin ? 0.20f : 0.18f);
            mPaint.setColor(0x00FFFFFF | (Math.round(255 * Math.max(0f, p * 1.6f - 0.6f)) << 24));
            LoxySquircle.draw(c, onX - lw / 2f, cy - bh, onX + lw / 2f, cy + bh, lw / 2f, mPaint);
            mPaint.setStyle(Paint.Style.STROKE);
            mPaint.setStrokeWidth((kalin ? 2.0f : 1.4f) * mDensity);
            int halka = koyu() ? 0x00AEAEB2 : 0x00B8B8BD;
            mPaint.setColor(halka | (Math.round(255 * Math.max(0f, (1f - p) * 1.6f - 0.6f)) << 24));
            c.drawCircle(offX, cy, (kalin ? 4.4f : 3.8f) * mDensity, mPaint);
            mPaint.setStyle(Paint.Style.FILL);
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        boolean koyu = koyu();
        boolean cam = ParcaCam.camli(this);
        if (!isEnabled() && !cam) c.saveLayerAlpha(null, 110);
        float p = konum();
        float yerlesim = rtl() ? 1f - p : p;
        float basili = Math.max(0f, Math.min(1.15f, mBasili.value())) * ParcaYay.sismeCarpani(getContext());
        float kw = mBicim.topuzG * mDensity;
        float kh = mBicim.topuzY * mDensity;
        float inset = (mRay.height() - kh) / 2f;
        // held: 8 dp; moving: a liquid stretch with its speed, the same switching on and off
        float gerilme = ParcaYay.Sisme.TOPUZ_GERILME_DP * mDensity * Math.min(1f, basili)
                + Math.min(9f * mDensity, Math.abs(mHiz) * 1.6f * mDensity) * ParcaYay.sismeCarpani(getContext());
        float yol = mRay.width() - 2 * inset - kw - gerilme;
        float kx = mRay.left + inset + yol * yerlesim;
        float kalk = ParcaYay.Sisme.TOPUZ_KALKMA_DP * mDensity * Math.min(1f, basili);
        mTopuz.set(kx - kalk / 2f, mRay.top + inset - kalk, kx + kw + gerilme + kalk / 2f, mRay.top + inset + kh + kalk);
        float kr = mTopuz.height() / 2f;
        // held: the knob is glass and the track bends under it
        boolean cambilye = basili > 0.01f
                && mMercek.gezdir(c, mTopuz, kr, BUYUTME, this::rayVeyaCam, Math.min(1f, basili));
        if (!cambilye) rayVeyaCam(c);
        float dolu = cambilye ? 1f - Math.min(1f, basili) : 1f;
        if (dolu > 0.01f) {
            mPaint.setColor(0xFFFFFFFF);
            mPaint.setAlpha(Math.round(255 * dolu));
            // 16 Dec (item 244d): on the dark off-track the light-mode shadow read as a black ring around the knob
            // (pixels: track 57,57,61 → 48,48,51 under the knob's rim); Apple's dark switch keeps it faint
            int golge = koyu ? 0x14 : 0x40;
            mPaint.setShadowLayer(3f * mDensity, 0f, 1.5f * mDensity, (Math.round(golge * dolu)) << 24);
            LoxySquircle.draw(c, mTopuz, kr, mPaint);
            mPaint.clearShadowLayer();
            LoxyEdge.row(c, mTopuz, kr, true, true, 0xFFFFFFFF, dolu, mDensity);
            mPaint.setAlpha(255);
        }
        if (mBicim.sembol) sembolCiz(c, p, koyu);
        if (isFocused() && !isInTouchMode()) {
            mPaint.setStyle(Paint.Style.STROKE);
            mPaint.setStrokeWidth(2f * mDensity);
            mPaint.setColor(ParcaVurgu.renk(getContext()));
            mTmp.set(mRay);
            mTmp.inset(-3f * mDensity, -3f * mDensity);
            LoxySquircle.draw(c, mTmp, mTmp.height() / 2f, mPaint);
            mPaint.setStyle(Paint.Style.FILL);
        }
        if (!isEnabled() && !cam) c.restore();
    }

    /** What the knob lies on. A switch that is glass draws no body of its own, only its colour. */
    private void rayVeyaCam(Canvas c) {
        if (!ParcaCam.camli(this)) {
            rayCiz(c, mRay);
            return;
        }
        float p = konum();
        if (p > 0.001f) {
            mPaint.setStyle(Paint.Style.FILL);
            mPaint.setColor((mAcikRenk & 0x00FFFFFF) | (Math.round(255 * p) << 24));
            ParcaKenar.dolu(c, mRay, mRay.height() / 2f, mPaint, mDensity);
        }
        if (mBicim.etiket) isaretler(c, mRay, p);
    }

    /**
     * In a picture ({@link ParcaResim}): the knob at [konum] 0..1, moving at [hiz] lengths a second, held by [basili]
     * 0..1. Nothing runs by itself; the picture gives the pose of every frame.
     */
    public void resimde(float konum, float hiz, float basili) {
        mKonum.snapTo(konum);
        mBasili.snapTo(basili);
        mHiz = hiz;
    }

    private void sembolCiz(Canvas c, float p, boolean koyu) {
        if (mOnay == null) {
            mOnay = ParcaSembol.of(ParcaSembol.ONAY, ParcaSembol.Agirlik.KALIN);
            mCarpi = ParcaSembol.of(ParcaSembol.KAPAT, ParcaSembol.Agirlik.KALIN);
        }
        int g = Math.round(12 * mDensity);
        ParcaSembol s = p > 0.5f ? mOnay : mCarpi;
        s.setBounds(Math.round(mTopuz.centerX() - g / 2f), Math.round(mTopuz.centerY() - g / 2f),
                Math.round(mTopuz.centerX() + g / 2f), Math.round(mTopuz.centerY() + g / 2f));
        s.setTint(p > 0.5f ? LoxyColors.mix(kapaliRenk(), mAcikRenk, p) : (koyu ? 0xFF8E8E93 : 0xFFAEAEB2));
        s.setAlpha(Math.round(255 * Math.abs(p - 0.5f) * 2f));
        s.draw(c);
    }

    // ------------------------------------------------------------------ touch

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDownX = e.getX();
                mDownY = e.getY();
                mDownKonum = mAcik ? 1f : 0f;
                mSurukleniyor = false;
                mDokunuyor = true;
                mBasili.animateTo(1f);
                setPressed(true);
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dx = e.getX() - mDownX;
                if (!mSurukleniyor && Math.abs(dx) > mTouchSlop * 0.6f && Math.abs(dx) > Math.abs(e.getY() - mDownY)) {
                    mSurukleniyor = true;
                    // from here on the finger is the knob's; a finger that goes up or down scrolls the page
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (mSurukleniyor) {
                    float yol = mRay.width() - mBicim.topuzG * mDensity;
                    float v = mDownKonum + (rtl() ? -dx : dx) / Math.max(1f, yol);
                    mKonum.snapTo(Math.max(0f, Math.min(1f, v)));
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                mBasili.animateTo(0f);
                setPressed(false);
                mDokunuyor = false;
                boolean sonraki = mSurukleniyor ? konum() > 0.5f : !mAcik;
                if (sonraki != mAcik) {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    ParcaSes.cal(getContext(), sonraki ? ParcaSes.Tur.ACIK : ParcaSes.Tur.KAPALI);
                    if (!mSurukleniyor) {
                        performClick();
                    } else {
                        setChecked(sonraki, true);
                    }
                } else {
                    mKonum.animateTo(mAcik ? 1f : 0f);
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                mBasili.animateTo(0f);
                setPressed(false);
                mDokunuyor = false;
                mKonum.animateTo(mAcik ? 1f : 0f);
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (isEnabled() && (keyCode == KeyEvent.KEYCODE_SPACE || keyCode == KeyEvent.KEYCODE_ENTER
                || keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER)) {
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            ParcaSes.cal(getContext(), mAcik ? ParcaSes.Tur.KAPALI : ParcaSes.Tur.ACIK);
            performClick();
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }

    @Override
    protected void onFocusChanged(boolean gainFocus, int direction, android.graphics.Rect previouslyFocusedRect) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect);
        invalidate();
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        if (!enabled) {
            mBasili.animateTo(0f);
            mKonum.animateTo(mAcik ? 1f : 0f);
        }
        invalidate();
    }

    // ------------------------------------------------------------------ accessibility

    @Override
    public CharSequence getAccessibilityClassName() {
        return android.widget.Switch.class.getName();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setCheckable(true);
        info.setChecked(mAcik);
        info.setStateDescription(mAcik ? "Açık" : "Kapalı");
    }

    @Override
    public void onInitializeAccessibilityEvent(AccessibilityEvent event) {
        super.onInitializeAccessibilityEvent(event);
        event.setChecked(mAcik);
    }

    // ------------------------------------------------------------------ state

    @Override
    protected Parcelable onSaveInstanceState() {
        Bundle b = new Bundle();
        b.putParcelable("ust", super.onSaveInstanceState());
        b.putBoolean("acik", mAcik);
        return b;
    }

    @Override
    protected void onRestoreInstanceState(Parcelable state) {
        if (state instanceof Bundle) {
            Bundle b = (Bundle) state;
            super.onRestoreInstanceState(b.getParcelable("ust"));
            boolean acik = b.getBoolean("acik");
            mBildirimde = true;
            setChecked(acik, false);
            mBildirimde = false;
        } else {
            super.onRestoreInstanceState(state);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        mKonum.stop();
        mBasili.stop();
        mKonum.snapTo(mAcik ? 1f : 0f);
        mBasili.snapTo(0f);
        super.onDetachedFromWindow();
    }

    @Override
    public int[] onCreateDrawableState(int extraSpace) {
        int[] s = super.onCreateDrawableState(extraSpace + 1);
        if (mAcik) mergeDrawableStates(s, new int[] {android.R.attr.state_checked});
        return s;
    }

    /** Whether the finger is on the switch right now (for hosts that want to delay a re-layout). */
    public boolean dokunuluyor() {
        return mDokunuyor;
    }
}
