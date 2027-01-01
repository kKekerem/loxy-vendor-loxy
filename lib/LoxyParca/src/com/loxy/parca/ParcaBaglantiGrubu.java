/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;

import com.loxy.common.LoxyColors;

import java.util.ArrayList;
import java.util.List;

/**
 * The connections of the Control Center in one glass card (Studio round "denetim", item 340.4): up to four round
 * switches (airplane, mobile data, Wi-Fi, Bluetooth), two by two. The card is the glass; the switches in it are not
 * (no glass on glass), they fill with their own colour when they are on. A long press on one opens its list.
 */
public class ParcaBaglantiGrubu extends ViewGroup implements CamliParca, TahtaParcasi {

    /** Share of its quarter of the card a switch covers. */
    private static final float PAY = 0.76f;

    private final float d;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mR = new RectF();
    private final List<ParcaDenetimKontrolu> mKontroller = new ArrayList<>();
    private final Govde mTahta;
    private boolean mZeminKoyu = true;

    public ParcaBaglantiGrubu(Context c) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        mTahta = new Govde(this);
        setWillNotDraw(false);
        setClipChildren(false);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), kose());
            }
        });
        ParcaCam.varsayilan(this, () -> !mTahta.tahtada());
    }

    /** The switch at [i] (0..3), made when it is asked for the first time. */
    public ParcaDenetimKontrolu kontrol(int i) {
        while (mKontroller.size() <= i) {
            ParcaDenetimKontrolu k = yeniKontrol(getContext()).bicim(ParcaDenetimKontrolu.Bicim.DAIRE)
                    .baglanti(true).icte(true).zemin(mZeminKoyu).pay(4f);
            mKontroller.add(k);
            addView(k);
        }
        return mKontroller.get(i);
    }

    /** A host whose windows grow out of a switch makes it of its own class. */
    protected ParcaDenetimKontrolu yeniKontrol(Context c) {
        return new ParcaDenetimKontrolu(c);
    }

    /** How many switches there are; the ones after them go away. */
    public ParcaBaglantiGrubu sayi(int n) {
        while (mKontroller.size() > n) removeView(mKontroller.remove(mKontroller.size() - 1));
        return this;
    }

    /** Whether what lies behind the glass is dark. */
    public ParcaBaglantiGrubu zemin(boolean koyu) {
        if (koyu == mZeminKoyu) return this;
        mZeminKoyu = koyu;
        for (ParcaDenetimKontrolu k : mKontroller) k.zemin(koyu);
        invalidate();
        return this;
    }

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
        int w = resolveSize(tam, wSpec);
        int h = resolveSize(tam, hSpec);
        int c = kontrolBoyu(w, h);
        int s = MeasureSpec.makeMeasureSpec(c, MeasureSpec.EXACTLY);
        for (ParcaDenetimKontrolu k : mKontroller) k.measure(s, s);
        setMeasuredDimension(w, h);
    }

    /** A switch with the 4 dp it swells into. */
    private int kontrolBoyu(int w, int h) {
        return Math.round(Math.min(w, h) / 2f * PAY + 8 * d);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = r - l;
        int h = b - t;
        int c = kontrolBoyu(w, h);
        // the outer margin is as wide as the gap between two switches
        float ara = (Math.min(w, h) - 2 * (c - 8 * d)) / 3f;
        float adim = c - 8 * d + ara;
        int satir = (mKontroller.size() + 1) / 2;
        float ust = (h - (satir * (c - 8 * d) + (satir - 1) * ara)) / 2f - 4 * d;
        float bas = (w - (2 * (c - 8 * d) + ara)) / 2f - 4 * d;
        for (int i = 0; i < mKontroller.size(); i++) {
            int x = Math.round(bas + (i % 2) * adim);
            int y = Math.round(ust + (i / 2) * adim);
            mKontroller.get(i).layout(x, y, x + c, y + c);
        }
        invalidateOutline();
    }

    @Override
    protected void onDraw(Canvas c) {
        if (ParcaCam.camli(this)) return;
        mR.set(0, 0, getWidth(), getHeight());
        if (mTahta.tahtada()) {
            zemin(mTahta.koyu());
            mTahta.ciz(c, mR, kose(), mBoya);
            return;
        }
        mBoya.setColor(LoxyColors.ramp(mZeminKoyu).cell);
        ParcaKenar.govde(c, mR, kose(), mBoya, mZeminKoyu, d);
    }
}
