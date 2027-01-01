/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import android.view.ViewParent;

import com.loxy.common.LoxyColors;

/**
 * A part that can lie on a {@link ParcaDenetimTahtasi}. The board has one glass for all of its parts, so a part on it
 * leaves out its own body and tells the board only how large a press makes it and how far a pull moves it.
 */
public interface TahtaParcasi {

    /** What the body of a part is. */
    enum Zemin {
        /** Not on a board: its own glass. */
        KENDI,
        /** On a board whose glass is still being made: a veil. */
        BEKLIYOR,
        /** On the board's glass: nothing of its own. */
        CAMDA,
        /** On a board that is not glass (the user's choice): a plain card. */
        MAT
    }

    Govde tahtaGovdesi();

    /** The body of a part, wherever it lies. */
    final class Govde {
        private final View mV;
        private final float d;
        private Zemin mZemin = Zemin.KENDI;
        private float mKose = -1f;
        private boolean mKoyu = true;
        /** Size by the press, move by a pull (px): the board gives both to its glass as well. */
        float olcek = 1f;
        float kaymaX;
        float kaymaY;

        Govde(View v) {
            mV = v;
            d = v.getResources().getDisplayMetrics().density;
        }

        boolean tahtada() {
            return mZemin != Zemin.KENDI;
        }

        /** Whether what lies behind the part is dark. */
        boolean koyu() {
            return mKoyu;
        }

        /** Told by the board. */
        void ayarla(Zemin z, float kose, boolean koyu) {
            if (z == mZemin && kose == mKose && koyu == mKoyu) return;
            boolean yer = (z == Zemin.KENDI) != (mZemin == Zemin.KENDI);
            mZemin = z;
            mKose = kose;
            mKoyu = koyu;
            if (yer) {
                ParcaCam.varsayilaniYenile(mV);
                // the strip of the board's glass is this part's edge
                SistemCam.serit(mV, z == Zemin.KENDI);
            }
            mV.invalidate();
            mV.invalidateOutline();
        }

        /** Corner of a body this large, px; [kendi] is the part's own away from a board. */
        float kose(float w, float h, float kendi) {
            return Math.min(mKose >= 0f ? mKose : kendi, Math.min(w, h) / 2f);
        }

        /** Draws the body where the board's glass does not. */
        void ciz(Canvas c, RectF r, float kose, Paint p) {
            if (mZemin == Zemin.CAMDA || mZemin == Zemin.KENDI) return;
            p.setColor(mZemin == Zemin.MAT ? LoxyColors.ramp(mKoyu).cell : mKoyu ? 0x33FFFFFF : 0x66FFFFFF);
            ParcaKenar.govde(c, r, kose, p, mKoyu, d);
        }

        /** The press or the pull changed: the board moves the part and its glass together. */
        void hareket(float yeniOlcek, float x, float y) {
            olcek = yeniOlcek;
            kaymaX = x;
            kaymaY = y;
            ViewParent p = mV.getParent();
            if (p instanceof ParcaDenetimTahtasi) {
                ((ParcaDenetimTahtasi) p).yerlestir(mV);
            } else {
                mV.setScaleX(yeniOlcek);
                mV.setScaleY(yeniOlcek);
                mV.setTranslationX(x);
                mV.setTranslationY(y);
            }
        }
    }
}
