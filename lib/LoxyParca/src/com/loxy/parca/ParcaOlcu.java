/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

/**
 * How big a symbol is in what carries it (item 365.2, user: "ikon ve buton arasında uyumsuzluk var"). One table for
 * every part, the same numbers as the framework's {@code com.android.internal.loxy.LoxySizes}: a 44 dp round button
 * carries a 24 dp symbol, a row and a tile a 26 dp one. The symbols themselves are evened with
 * {@link ParcaSembol#optik()}, so these numbers are what the eye sees.
 */
final class ParcaOlcu {
    /** A symbol alone in a round body: this share of the body's height. */
    static final float DAIREDE = 24f / 44f;
    /** The symbol in front of a row's or a tile's text, dp. */
    static final float SATIRDA = 26f;
    /** The column that symbol stands in, dp (so that every text of a page starts on one line). */
    static final float SUTUN = 30f;
    /** Between that column and the text, dp. */
    static final float ARA = 14f;

    private ParcaOlcu() {
    }
}
