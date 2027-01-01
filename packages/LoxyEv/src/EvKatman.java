/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.anaekran;

import android.content.Context;
import android.graphics.Canvas;
import android.view.View;

/**
 * A child that only draws: it puts drawn content between two glass layers of the home screen. Icons, labels and dimming lie
 * over the glass before it (dock, folders, widgets), and the glass after it sees them.
 */
final class EvKatman extends View {

    interface Cizici {
        void ciz(Canvas c);
    }

    private final Cizici mC;

    EvKatman(Context c, Cizici cz) {
        super(c);
        mC = cz;
    }

    @Override
    protected void onDraw(Canvas c) {
        mC.ciz(c);
    }
}
