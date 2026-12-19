/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Bundle;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

import java.util.ArrayList;
import java.util.List;

/**
 * Split button (item 161.2, "Bölünmüş düğme"): the main action and, joined to it, a narrow menu half with "⌄" that
 * offers the related actions ("Kaydet" | ⌄ → "Farklı kaydet", "Kopya olarak kaydet").
 *
 * <p>One capsule split by a thin gap; each half presses on its own spring (the pressed half swells toward its outer
 * side, the other stays). The main half runs {@link #anaEylem}; the arrow half opens our menu ({@link ParcaMenu})
 * from the button, its arrow turning while the menu is open. Kinds: prominent (accent fill, white label) or
 * secondary (grey); glass via {@link #setLiquidGlass} (the glass shape is the whole capsule).
 *
 * <p>Accessibility: two separate buttons ("Kaydet", "Diğer kaydetme seçenekleri").
 */
public class ParcaBolunmusDugme extends View implements CamliParca {

    private final float d;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mYazi;
    private final RectF mGovde = new RectF();
    private final RectF mR = new RectF();
    private final Path mYol = new Path();
    private final LoxySpringValue mAnaBasili;
    private final LoxySpringValue mOkBasili;
    private final LoxySpringValue mOkDonme;
    private final ParcaSembol mOk = ParcaSembol.of(ParcaSembol.ASAGI, ParcaSembol.Agirlik.KALIN);
    private ParcaSembol mSembol;
    private String mMetin = "";
    private String mMenuAdi = "Diğer seçenekler";
    private boolean mBirincil = true;
    private Integer mVurgu;
    private Boolean mKoyuZorla;
    private Runnable mAna;
    private final List<ParcaMenu.Oge> mOgeler = new ArrayList<>();
    private int mBasilan = -1; // 0 main, 1 arrow

    public ParcaBolunmusDugme(Context c) {
        this(c, null);
    }

    public ParcaBolunmusDugme(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        mYazi = ParcaYazi.boya(ParcaYazi.Stil.GOVDE_KALIN, d);
        mYazi.setTextAlign(Paint.Align.CENTER);
        mAnaBasili = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.BASMA), (v, h, s) -> invalidate());
        mOkBasili = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.BASMA), (v, h, s) -> invalidate());
        mOkDonme = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.MENU), (v, h, s) -> invalidate());
        setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                o.setRoundRect(Math.round(mGovde.left), Math.round(mGovde.top), Math.round(mGovde.right),
                        Math.round(mGovde.bottom), mGovde.height() / 2f);
            }
        });
        setFocusable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        // Apple's functional layer is glass by default (Anayasa Madde 71, LOXY_SIVI_CAM_YERLERI D1)
        ParcaCam.varsayilan(this, () -> true);
    }

    // ------------------------------------------------------------------ API (chainable)

    public ParcaBolunmusDugme metin(String m) {
        mMetin = m == null ? "" : m;
        requestLayout();
        invalidate();
        return this;
    }

    public ParcaBolunmusDugme sembol(int s) {
        mSembol = s < 0 ? null : ParcaSembol.of(s, ParcaSembol.Agirlik.YARI_KALIN);
        requestLayout();
        invalidate();
        return this;
    }

    public ParcaBolunmusDugme anaEylem(Runnable r) {
        mAna = r;
        return this;
    }

    /** The arrow half's menu; [ad] is what a screen reader calls the arrow ("Diğer kaydetme seçenekleri"). */
    public ParcaBolunmusDugme menu(String ad, List<ParcaMenu.Oge> ogeler) {
        if (ad != null) mMenuAdi = ad;
        mOgeler.clear();
        if (ogeler != null) mOgeler.addAll(ogeler);
        return this;
    }

    /** True: accent fill (default); false: grey (secondary). */
    public ParcaBolunmusDugme birincil(boolean b) {
        mBirincil = b;
        invalidate();
        return this;
    }

    public ParcaBolunmusDugme vurgu(int r) {
        mVurgu = r;
        invalidate();
        return this;
    }

    public ParcaBolunmusDugme koyu(Boolean k) {
        mKoyuZorla = k;
        invalidate();
        return this;
    }

    // ------------------------------------------------------------------ geometry

    private float okEn() {
        return 46 * d;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        float ic = mYazi.measureText(mMetin) + (mSembol != null ? 20 * d + 8 * d : 0f);
        int w = Math.round(ic + 2 * 20 * d + okEn() + 2 * 8 * d);
        int h = Math.round(50 * d + 2 * 8 * d);
        setMeasuredDimension(resolveSize(w, wSpec), resolveSize(h, hSpec));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        mGovde.set(8 * d, 8 * d, w - 8 * d, h - 8 * d);
        invalidateOutline();
    }

    private boolean rtl() {
        return getLayoutDirection() == LAYOUT_DIRECTION_RTL;
    }

    /** The split line's x (the arrow half is at the end). */
    private float bolme() {
        return rtl() ? mGovde.left + okEn() : mGovde.right - okEn();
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
        int vurgu = mVurgu != null ? mVurgu : LoxyColors.pick(LoxyColors.BLUE, koyu);
        int dolgu = mBirincil ? vurgu : (ramp.fill | 0xFF000000 & ramp.fill);
        int yazi = mBirincil ? LoxyColors.onColor(vurgu) : ramp.labelPrimary;
        if (cam) {
            ParcaCamKatmani katman = ParcaCam.katman(this);
            if (katman != null) katman.setTon(mBirincil ? (vurgu & 0x00FFFFFF) | 0xB8000000 : 0);
            if (!mBirincil) yazi = koyu ? 0xFFFFFFFF : 0xE6000000;
        }
        if (!isEnabled()) c.saveLayerAlpha(null, 110);
        float x = bolme();
        float r = mGovde.height() / 2f;
        float bosluk = 1.5f * d;
        float ab = Math.max(0f, Math.min(1.2f, mAnaBasili.value()));
        float ob = Math.max(0f, Math.min(1.2f, mOkBasili.value()));
        // main half: swells away from the split
        float ad = 4 * d * ab;
        mR.set(rtl() ? x + bosluk / 2f : mGovde.left - ad, mGovde.top - ad * 0.6f,
                rtl() ? mGovde.right + ad : x - bosluk / 2f, mGovde.bottom + ad * 0.6f);
        yarim(c, mR, r + ad * 0.6f, !rtl(), cam ? 0 : LoxyColors.mix(dolgu, 0xFF000000, 0.12f * Math.min(1f, ab)));
        float mcx = mR.centerX();
        // arrow half
        float od = 4 * d * ob;
        mR.set(rtl() ? mGovde.left - od : x + bosluk / 2f, mGovde.top - od * 0.6f,
                rtl() ? x - bosluk / 2f : mGovde.right + od, mGovde.bottom + od * 0.6f);
        yarim(c, mR, r + od * 0.6f, rtl(), cam ? 0 : LoxyColors.mix(dolgu, 0xFF000000, 0.12f * Math.min(1f, ob)));
        float ocx = mR.centerX();
        float cy = mGovde.centerY();
        if (cam) {
            // the split shows as a hairline on the glass
            mBoya.setColor(koyu ? 0x33FFFFFF : 0x26000000);
            c.drawRect(x - 0.5f * d, mGovde.top + 10 * d, x + 0.5f * d, mGovde.bottom - 10 * d, mBoya);
        }
        // the label (and symbol) centred in the main half
        float sg = mSembol != null ? 20 * d : 0f;
        float sb = mSembol != null ? 8 * d : 0f;
        float maxW = (rtl() ? mGovde.right - x : x - mGovde.left) - 2 * 16 * d - sg - sb;
        String m = TextUtils.ellipsize(mMetin, mYazi, Math.max(0f, maxW), TextUtils.TruncateAt.END).toString();
        float tw = mYazi.measureText(m);
        float x0 = mcx - (sg + sb + tw) / 2f;
        if (mSembol != null) {
            mSembol.setBounds(Math.round(x0), Math.round(cy - sg / 2f), Math.round(x0 + sg), Math.round(cy + sg / 2f));
            mSembol.setTint(yazi);
            mSembol.draw(c);
        }
        mYazi.setColor(yazi);
        c.drawText(m, x0 + sg + sb + tw / 2f, ParcaYazi.ortaTaban(mYazi, cy), mYazi);
        // the arrow, turning while the menu is open
        int og = Math.round(16 * d);
        c.save();
        c.rotate(180f * Math.max(0f, Math.min(1f, mOkDonme.value())), ocx, cy);
        mOk.setBounds(Math.round(ocx - og / 2f), Math.round(cy - og / 2f), Math.round(ocx + og / 2f),
                Math.round(cy + og / 2f));
        mOk.setTint(yazi);
        mOk.draw(c);
        c.restore();
        if (isFocused() && !isInTouchMode()) {
            mBoya.setStyle(Paint.Style.STROKE);
            mBoya.setStrokeWidth(2 * d);
            mBoya.setColor(vurgu);
            mR.set(mGovde);
            mR.inset(-4 * d, -4 * d);
            LoxySquircle.draw(c, mR, mR.height() / 2f, mBoya);
            mBoya.setStyle(Paint.Style.FILL);
        }
        if (!isEnabled()) c.restore();
    }

    /**
     * One half: continuous corners on its outer side only, a straight edge at the split (so the two halves read as
     * one capsule cut in two).
     */
    private void yarim(Canvas c, RectF r, float yaricap, boolean solYuvarlak, int renk) {
        if (renk == 0) return;
        mBoya.setColor(renk);
        mYol.rewind();
        float rr = Math.min(yaricap, r.height() / 2f);
        // a capsule twice as wide, clipped at the split: the straight side is exactly the cut
        c.save();
        c.clipRect(r);
        RectF genis = new RectF(r);
        if (solYuvarlak) genis.right += rr * 2f;
        else genis.left -= rr * 2f;
        LoxySquircle.draw(c, genis, rr, mBoya);
        c.restore();
    }

    // ------------------------------------------------------------------ touch

    private int yarimAt(float x) {
        boolean okta = rtl() ? x < bolme() : x > bolme();
        return okta ? 1 : 0;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mBasilan = yarimAt(e.getX());
                (mBasilan == 0 ? mAnaBasili : mOkBasili).animateTo(1f);
                setPressed(true);
                return true;
            case MotionEvent.ACTION_MOVE: {
                boolean icinde = e.getX() > -16 * d && e.getY() > -16 * d && e.getX() < getWidth() + 16 * d
                        && e.getY() < getHeight() + 16 * d && yarimAt(e.getX()) == mBasilan;
                if (icinde != isPressed()) {
                    setPressed(icinde);
                    (mBasilan == 0 ? mAnaBasili : mOkBasili).animateTo(icinde ? 1f : 0f);
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
                mAnaBasili.animateTo(0f);
                mOkBasili.animateTo(0f);
                if (isPressed()) {
                    setPressed(false);
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    if (mBasilan == 0) anaCalistir();
                    else menuAc();
                }
                mBasilan = -1;
                return true;
            case MotionEvent.ACTION_CANCEL:
                mAnaBasili.animateTo(0f);
                mOkBasili.animateTo(0f);
                setPressed(false);
                mBasilan = -1;
                return true;
            default:
                return true;
        }
    }

    private void anaCalistir() {
        sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_CLICKED);
        if (mAna != null) mAna.run();
    }

    private void menuAc() {
        ViewGroup kok = ParcaPopover.kokBul(this);
        if (kok == null || mOgeler.isEmpty()) return;
        mOkDonme.animateTo(1f);
        ParcaMenu m = ParcaMenu.goster(this, kok, new ArrayList<>(mOgeler), null, true);
        if (m != null) {
            m.addOnAttachStateChangeListener(new OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(View v) {
                }

                @Override
                public void onViewDetachedFromWindow(View v) {
                    mOkDonme.animateTo(0f);
                }
            });
        } else {
            mOkDonme.animateTo(0f);
        }
    }

    // ------------------------------------------------------------------ accessibility: two buttons

    @Override
    public AccessibilityNodeProvider getAccessibilityNodeProvider() {
        return new AccessibilityNodeProvider() {
            @Override
            public AccessibilityNodeInfo createAccessibilityNodeInfo(int id) {
                if (id == View.NO_ID) {
                    AccessibilityNodeInfo info = AccessibilityNodeInfo.obtain(ParcaBolunmusDugme.this);
                    onInitializeAccessibilityNodeInfo(info);
                    info.addChild(ParcaBolunmusDugme.this, 0);
                    info.addChild(ParcaBolunmusDugme.this, 1);
                    return info;
                }
                AccessibilityNodeInfo info = AccessibilityNodeInfo.obtain(ParcaBolunmusDugme.this, id);
                info.setPackageName(getContext().getPackageName());
                info.setClassName(android.widget.Button.class.getName());
                info.setParent(ParcaBolunmusDugme.this);
                info.setContentDescription(id == 0 ? mMetin : mMenuAdi);
                Rect r = new Rect();
                float x = bolme();
                boolean ok = id == 1;
                boolean solda = rtl() ? ok : !ok;
                r.set(Math.round(solda ? mGovde.left : x), Math.round(mGovde.top), Math.round(solda ? x : mGovde.right),
                        Math.round(mGovde.bottom));
                info.setBoundsInParent(r);
                int[] k = new int[2];
                getLocationOnScreen(k);
                r.offset(k[0], k[1]);
                info.setBoundsInScreen(r);
                info.setVisibleToUser(true);
                info.setEnabled(isEnabled());
                info.setClickable(true);
                info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);
                return info;
            }

            @Override
            public boolean performAction(int id, int action, Bundle args) {
                if (id == View.NO_ID) return performAccessibilityAction(action, args);
                if (action == AccessibilityNodeInfo.ACTION_CLICK) {
                    if (id == 0) anaCalistir();
                    else menuAc();
                    return true;
                }
                return false;
            }
        };
    }

    @Override
    protected void onDetachedFromWindow() {
        mAnaBasili.stop();
        mOkBasili.stop();
        super.onDetachedFromWindow();
    }

    /** The real glass: a glass part is drawn in its stage's glass layer, not with the content. */
    @Override
    public void draw(android.graphics.Canvas c) {
        if (ParcaCamSahnesi.atla(this, c)) return;
        super.draw(c);
    }
}
