/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.view.View;

import com.loxy.common.LoxySpringValue;

import java.lang.ref.WeakReference;

/**
 * A symbol with parts ({@link ParcaSembol#WIFI}, {@link ParcaSembol#SINYAL}) while its connection is being made: the
 * dot, then one wave after the other lights up, all of them go soft again, and so on. When the connection is there the
 * parts settle on what they show then. Each part has its own spring; it rests while nobody sees the symbol.
 */
final class ParcaSembolArayis implements Runnable {
    /** From one part to the next. */
    static final long ADIM_MS = 240;
    private static final float[] YAY = {200f, 0.95f};
    private final LoxySpringValue[] mKat;
    private final float mSonuk;
    private final Runnable mYenile;
    private WeakReference<View> mHost;
    private boolean mAriyor;
    private boolean mCalisiyor;
    private int mAdim;
    /** Steps since the symbol was last drawn: a symbol that has been replaced stops by itself. */
    private int mGorulmedi;

    /** [yanik] of the [parca] parts are lit now, the others show at [sonuk]. */
    ParcaSembolArayis(int parca, int yanik, float sonuk, Runnable yenile) {
        mSonuk = sonuk;
        mYenile = yenile;
        mKat = new LoxySpringValue[parca];
        for (int i = 0; i < parca; i++) {
            mKat[i] = new LoxySpringValue(i < yanik ? 1f : sonuk, YAY, (v, hiz, durdu) -> yenile());
        }
    }

    void basla(View host) {
        mHost = new WeakReference<>(host);
        mAriyor = true;
        canli();
    }

    /** The search is over: [yanik] parts stay lit. */
    void bitir(int yanik) {
        mAriyor = false;
        dur();
        for (int i = 0; i < mKat.length; i++) mKat[i].animateTo(i < yanik ? 1f : mSonuk);
    }

    /** The level has changed: it counts once nothing is searched for. */
    void seviye(int yanik) {
        if (!mAriyor) bitir(yanik);
    }

    /** From the symbol's drawing: whoever draws it sees it, so the search goes on. */
    void canli() {
        View h = mHost == null ? null : mHost.get();
        mGorulmedi = 0;
        if (!mAriyor || mCalisiyor || h == null || !h.isAttachedToWindow()) return;
        mCalisiyor = true;
        mAdim = 0;
        h.post(this);
    }

    void dur() {
        View h = mHost == null ? null : mHost.get();
        if (h != null) h.removeCallbacks(this);
        mCalisiyor = false;
    }

    /** How lit part [i] is, 0..1. */
    float kat(int i) {
        return Math.max(0f, Math.min(1f, mKat[i].value()));
    }

    @Override
    public void run() {
        View h = mHost.get();
        if (!mAriyor || h == null || !h.isShown() || ++mGorulmedi > mKat.length) {
            mCalisiyor = false;
            return;
        }
        adim();
        h.postDelayed(this, ADIM_MS);
    }

    /** All soft, the parts one by one, and a moment with all of them. */
    void adim() {
        int n = mAdim++ % (mKat.length + 2);
        for (int i = 0; i < mKat.length; i++) mKat[i].animateTo(n > i ? 1f : mSonuk);
    }

    private void yenile() {
        mYenile.run();
        View h = mHost == null ? null : mHost.get();
        if (h != null) h.postInvalidateOnAnimation();
    }
}
