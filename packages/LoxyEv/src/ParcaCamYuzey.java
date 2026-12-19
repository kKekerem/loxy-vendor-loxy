/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.graphics.Outline;
import android.graphics.RectF;
import android.view.View;
import android.view.ViewOutlineProvider;

/**
 * A free glass surface whose shape moves (a home screen dock, a window growing out of an icon, a sheet): a plain
 * view with no body of its own; its shape is its outline, and the glass on it is THE glass, put on with the one flag
 * like every other part (item 181, 9 Dec: "camın tek olarak kodlandığı — is liquid glass ile parça mantığı — bu
 * uygulamada var mı, yoksa yap"). Nothing here draws glass.
 *
 * <p>The view usually fills its parent; {@link #setSekil} places the rounded shape inside it (in the view's own
 * coordinates), so the host can move and grow it every frame without a layout pass.
 */
public class ParcaCamYuzey extends View implements CamliParca, ParcaCamMaske.Sahibi {

    private final RectF mSekil = new RectF();
    private float mKose;
    /** The shape as given, in the parent's coordinates (the view may sit on it, see {@link #layout}). */
    private final RectF mVerilen = new RectF();
    /** Whether the view sits exactly on its shape (the system's glass) instead of filling its parent. */
    private boolean mOturdu;

    public ParcaCamYuzey(Context context) {
        super(context);
        setWillNotDraw(false);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                if (mSekil.isEmpty()) {
                    o.setEmpty();
                    return;
                }
                o.setRoundRect(Math.round(mSekil.left), Math.round(mSekil.top), Math.round(mSekil.right),
                        Math.round(mSekil.bottom), mKose);
            }
        });
        setLiquidGlass(true);
    }

    /** The glass's shape: [r] in this view's coordinates, corner [kose] px (half the short side = a capsule). */
    public void setSekil(RectF r, float kose) {
        if (mMaske == null && r.equals(mVerilen) && kose == mKose) return;
        mMaske = null;
        mVerilen.set(r);
        mKose = kose;
        yerles();
        invalidateOutline();
        invalidate();
    }

    /**
     * With the system's glass (android.view.View "is glass") the view sits exactly on its shape: the system takes
     * a picture of what is behind the whole view for every glass, so a screen-sized view would cost the whole
     * screen each frame. Without it (the old in-app glass) it fills its parent as before.
     */
    private void yerles() {
        mOturdu = SistemCam.var() && mMaske == null && !mVerilen.isEmpty();
        if (mOturdu) {
            mSekil.set(0, 0, mVerilen.width(), mVerilen.height());
            super.layout(Math.round(mVerilen.left), Math.round(mVerilen.top), Math.round(mVerilen.right),
                    Math.round(mVerilen.bottom));
        } else {
            mSekil.set(mVerilen);
        }
    }

    @Override
    public void layout(int l, int t, int r, int b) {
        // the parent lays every surface out over itself; a seated glass keeps to its shape
        if (mOturdu) {
            super.layout(Math.round(mVerilen.left), Math.round(mVerilen.top), Math.round(mVerilen.right),
                    Math.round(mVerilen.bottom));
        } else {
            super.layout(l, t, r, b);
        }
    }

    private ParcaCamMaske mMaske;

    /**
     * A free shape (numerals, letters, any path in this view's coordinates): THE glass takes the path's form, its
     * rim softened over [yumusak] px (about the bezel; thinner strokes are all rim). null returns to the box.
     */
    public void setSekil(android.graphics.Path yol, float yumusak) {
        mMaske = yol == null ? null : ParcaCamMaske.yap(yol, yumusak);
        if (mMaske != null) {
            // a free shape stays in the parent's coordinates (the view fills its parent again)
            mOturdu = false;
            mSekil.set(mMaske.sinir);
            mVerilen.set(mMaske.sinir);
            requestLayout();
        }
        invalidateOutline();
        invalidate();
    }

    @Override
    public ParcaCamMaske camMaskesi() {
        return mMaske;
    }

    /** Another preset of THE glass for this surface only (glass lab); null = the system's. */
    public void setHazir(ParcaCam.Hazir h) {
        ParcaCamKatmani k = ParcaCam.katman(this);
        if (k != null) k.setHazir(h);
    }

    /** The shape in the parent's coordinates (where it is on the surface it was laid over). */
    public RectF sekil() {
        return mVerilen;
    }

    /** The real glass: a glass part is drawn in its stage's glass layer, not with the content. */
    @Override
    public void draw(android.graphics.Canvas c) {
        if (ParcaCamSahnesi.atla(this, c)) return;
        super.draw(c);
    }
}
