/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.anaekran;

import android.content.Context;
import android.graphics.Canvas;
import android.view.View;

/** A child that only draws: it puts drawn content between two glass layers of the home screen. */
final class EvKatman extends View {

    interface Cizici {
        void ciz(Canvas c);
    }

    private final Cizici mC;

    EvKatman(Context c, Cizici cz) {
        super(c);
        mC = cz;
        // icons, labels and dimming sit ABOVE the glass under them (dock, folders, widgets): the glass stage lifts
        // these layers over the glass in order, and the glass after a layer sees it (10 Dec, real glass)
        com.loxy.parca.ParcaCamSahnesi.ustKatman(this);
    }

    @Override
    public void draw(Canvas c) {
        if (com.loxy.parca.ParcaCamSahnesi.atlaUst(this, c)) return;
        super.draw(c);
    }

    @Override
    protected void onDraw(Canvas c) {
        mC.ciz(c);
    }
}
