/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.text.TextPaint;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.accessibility.AccessibilityNodeInfo;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxyHaptics;
import com.loxy.common.LoxySpringValue;

import java.util.ArrayList;
import java.util.List;
import com.loxy.common.LoxySquircle;

/**
 * Pop-up button (user, 9 Dec: "seçim elemanları"): shows the chosen value with the up-down chevron; a tap opens
 * the system menu ({@link ParcaMenu}) growing out of it with a tick on the current choice. A new choice rolls in
 * (old value up and out, new value up from below) while the button's width springs to the new text. Plain (value
 * in the accent) or a capsule; with {@code setLiquidGlass(true)} the capsule is our glass.
 */
public class ParcaAcilirDugme extends View implements CamliParca {

    public interface Dinleyici {
        void secildi(ParcaAcilirDugme d, int indeks);
    }

    private final float mDensity;
    private final TextPaint mYazi = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ParcaSembol mOk = ParcaSembol.of(ParcaSembol.YUKARI_ASAGI, ParcaSembol.Agirlik.YARI_KALIN);
    private final LoxySpringValue mBasili;
    private final LoxySpringValue mGecis;
    private final LoxySpringValue mGenislik;
    private String[] mOgeler = new String[0];
    private int mSecili;
    private String mEski;
    private boolean mKapsul;
    private Boolean mKoyuZorla;
    private Dinleyici mDinleyici;

    public ParcaAcilirDugme(Context context) {
        super(context);
        mDensity = getResources().getDisplayMetrics().density;
        ParcaYazi.uygula(mYazi, ParcaYazi.Stil.GOVDE, mDensity);
        mBasili = new LoxySpringValue(0f, ParcaYay.BASMA, (v, h, d) -> invalidate());
        mGecis = new LoxySpringValue(1f, ParcaYay.uygun(context, ParcaYay.SECIM), (v, h, d) -> {
            if (d) mEski = null;
            invalidate();
        });
        mGenislik = new LoxySpringValue(0f, ParcaYay.uygun(context, ParcaYay.APPLE_SNAPPY), (v, h, d) -> requestLayout());
        setClickable(true);
        setFocusable(true);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), v.getHeight() / 2f);
            }
        });
        // Apple's functional layer is glass by default (Anayasa Madde 71, LOXY_SIVI_CAM_YERLERI D1)
        ParcaCam.varsayilan(this, () -> true);
    }

    public ParcaAcilirDugme ogeler(String... ogeler) {
        mOgeler = ogeler;
        mSecili = Math.max(0, Math.min(ogeler.length - 1, mSecili));
        mGenislik.snapTo(hedefGenislik());
        requestLayout();
        return this;
    }

    public ParcaAcilirDugme secili(int i) {
        mSecili = Math.max(0, Math.min(mOgeler.length - 1, i));
        mGenislik.snapTo(hedefGenislik());
        requestLayout();
        invalidate();
        return this;
    }

    public int secili() {
        return mSecili;
    }

    /** A capsule around the value (toolbars, glass); default plain like a value in a list row. */
    public ParcaAcilirDugme kapsul(boolean k) {
        mKapsul = k;
        mGenislik.snapTo(hedefGenislik());
        requestLayout();
        return this;
    }

    public ParcaAcilirDugme koyu(Boolean k) {
        mKoyuZorla = k;
        invalidate();
        return this;
    }

    public ParcaAcilirDugme dinleyici(Dinleyici d) {
        mDinleyici = d;
        return this;
    }

    private boolean koyu() {
        if (mKoyuZorla != null) return mKoyuZorla;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    private String metin() {
        return mOgeler.length == 0 ? "" : mOgeler[mSecili];
    }

    /** Room at the sides: a body (grey capsule or glass) needs its round ends, a plain value only a finger's edge. */
    private float yanPay() {
        return (mKapsul || ParcaCam.camli(this) ? 14 : 2) * mDensity;
    }

    private float hedefGenislik() {
        return yanPay() * 2 + mYazi.measureText(metin()) + 6 * mDensity + 13 * mDensity;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        // the glass can come or go after the words were given; the width follows without a movement
        if (mGecis.value() >= 1f && mEski == null) mGenislik.snapTo(hedefGenislik());
        // the edge line belongs to a body: a plain value in a row has none, an empty frame around it says nothing
        SistemCam.serit(this, mKapsul || ParcaCam.camli(this));
        int h = Math.round((mKapsul ? 36 : 32) * mDensity);
        setMeasuredDimension(resolveSize(Math.round(mGenislik.value()), wSpec), resolveSize(h, hSpec));
    }

    /** A value longer than the row leaves room for ends with dots instead of running out of its body. */
    private String sigan(String s, float en) {
        return android.text.TextUtils.ellipsize(s, mYazi, Math.max(0f, en), android.text.TextUtils.TruncateAt.END).toString();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        invalidateOutline();
    }

    @Override
    protected void onDraw(Canvas c) {
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        int vurgu = ParcaVurgu.renk(getContext());
        float w = getWidth();
        float h = getHeight();
        float b = Math.max(0f, Math.min(1f, mBasili.value()));
        if (mKapsul && !ParcaCam.camli(this)) {
            mBoya.setColor(koyu ? 0x3D767680 : 0x1F767680);
            LoxySquircle.draw(c, 0, 0, w, h, h / 2f, mBoya);
        }
        int renk = mKapsul ? ramp.labelPrimary : vurgu;
        float soluk = 1f - 0.65f * b;
        float pay = yanPay();
        float en = w - 2 * pay - 19 * mDensity;
        Paint.FontMetrics fm = mYazi.getFontMetrics();
        float taban = h / 2f - (fm.ascent + fm.descent) / 2f;
        float g = Math.max(0f, Math.min(1.2f, mGecis.value()));
        c.save();
        c.clipRect(0, 0, w - pay - 13 * mDensity - 2 * mDensity, h);
        mYazi.setTextAlign(Paint.Align.LEFT);
        if (mEski != null && g < 1f) {
            mYazi.setColor(renk);
            mYazi.setAlpha(Math.round(255 * soluk * (1f - g)));
            c.drawText(mEski, pay, taban - g * h * 0.55f, mYazi);
        }
        mYazi.setColor(renk);
        mYazi.setAlpha(Math.round(255 * soluk * Math.min(1f, mEski != null ? g : 1f)));
        // while the width is still springing to a new word the clip does the cutting, dots would flicker
        c.drawText(mEski == null ? sigan(metin(), en) : metin(), pay, taban + (mEski != null ? (1f - Math.min(1f, g)) * h * 0.55f : 0f), mYazi);
        c.restore();
        int os = Math.round(13 * mDensity);
        float ox = w - pay - os;
        mOk.setBounds(Math.round(ox), Math.round(h / 2f - os / 2f), Math.round(ox + os), Math.round(h / 2f + os / 2f));
        mOk.setTint((mKapsul ? ramp.labelSecondary : vurgu));
        mOk.setAlpha(Math.round(255 * soluk));
        mOk.draw(c);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mBasili.animateTo(1f);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                mBasili.animateTo(0f);
                break;
            default:
                break;
        }
        return super.onTouchEvent(e);
    }

    @Override
    public boolean performClick() {
        super.performClick();
        ViewGroup kok = ParcaPopover.kokBul(this);
        if (kok == null || mOgeler.length == 0) return true;
        LoxyHaptics.tick(this);
        List<ParcaMenu.Oge> l = new ArrayList<>();
        for (int i = 0; i < mOgeler.length; i++) {
            final int idx = i;
            l.add(new ParcaMenu.Oge(mOgeler[i]).secili(i == mSecili).eylem(() -> sec(idx)));
        }
        ParcaMenu.goster(this, kok, l, null, true);
        return true;
    }

    private void sec(int i) {
        if (i == mSecili) return;
        String eski = metin();
        mSecili = i;
        // snapTo reports "settled", whose listener clears the old text — so the old value is set after it,
        // otherwise it vanished at once and only the new one rolled in (note 176)
        mGecis.snapTo(0f);
        mEski = eski;
        mGecis.animateTo(1f);
        mGenislik.animateTo(hedefGenislik());
        if (mDinleyici != null) mDinleyici.secildi(this, i);
        sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_SELECTED);
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.Spinner");
        info.setText(metin());
    }
}
