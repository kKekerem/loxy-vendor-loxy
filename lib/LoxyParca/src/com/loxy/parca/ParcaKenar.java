/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxyEdge;
import com.loxy.common.LoxySquircle;

/**
 * The body of a part with the hairline on its edge (user, 23 Dec: "her parçanın kenarına ince bir jilet çizgi ve ışık",
 * Anayasa Madde 76; 1 Jan: sharp, lit from above, half transparent elsewhere, nothing else). Every solid body inside a part
 * is drawn here, in one flat colour; a part whose whole outline is one object gets the line from the system instead
 * ({@link ParcaCam#serit}).
 */
final class ParcaKenar {
    private static final int KOYU_KART = LoxyColors.CELL_DARK;

    private ParcaKenar() {
    }

    /** A filled body and its line. */
    static void govde(Canvas c, RectF r, float yaricap, Paint p, boolean koyu, float d) {
        dolu(c, r, yaricap, p, d);
        cizgi(c, r, yaricap, p.getColor(), koyu, d);
    }

    /** Only the body. */
    static void dolu(Canvas c, RectF r, float yaricap, Paint p, float d) {
        LoxySquircle.draw(c, r, yaricap, p);
    }

    /** A body with another outline inside [r]. */
    static void dolu(Canvas c, Path yol, RectF r, float yaricap, Paint p, float d) {
        c.drawPath(yol, p);
    }

    /** A round body and its line. */
    static void daireGovde(Canvas c, float cx, float cy, float r, Paint p, boolean koyu, float d) {
        cizgi(c, daireDolu(c, cx, cy, r, p, d), r, p.getColor(), koyu, d);
    }

    /** Only the round body. */
    static RectF daireDolu(Canvas c, float cx, float cy, float r, Paint p, float d) {
        c.drawCircle(cx, cy, r, p);
        return new RectF(cx - r, cy - r, cx + r, cy + r);
    }

    /** Only the line of a body of colour [renk] (its alpha is how much it covers the card under it). */
    static void cizgi(Canvas c, RectF r, float yaricap, int renk, boolean koyu, float d) {
        int a = renk >>> 24;
        if (a < 6) return;
        int gorunen = a == 255 ? renk : LoxyColors.mix(koyu ? KOYU_KART : 0xFFFFFFFF, renk | 0xFF000000, a / 255f);
        LoxyEdge.row(c, r, yaricap, true, true, gorunen, 1f, d);
    }

    /** The line of a round body. */
    static void daire(Canvas c, float cx, float cy, float r, int renk, boolean koyu, float d) {
        cizgi(c, new RectF(cx - r, cy - r, cx + r, cy + r), r, renk, koyu, d);
    }
}
