/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

/**
 * Where the parts of a control board stand (item 340.4): square cells in columns, a part covers 1..n of them. Parts are
 * placed in the order they are given, each at the first free place from the top that is wide and high enough, so a small
 * control fills a hole a wide one had to leave.
 */
public final class ParcaTahta {
    /** Side of a cell and the gap between two, dp: a round control of Apple's size on this width. */
    public static final float HUCRE = 78f;
    public static final float ARA = 16f;
    /** Corner of a card two cells high, dp. */
    public static final float KOSE = 39f;

    private final int[] mSutun;
    private final int[] mSatir;
    private int mSatirSayisi;

    /**
     * @param en cells a part is wide, by part
     * @param boy cells it is high
     * @param sag parts that look for their place from the right side (the sliders, the media card)
     */
    public ParcaTahta(int[] en, int[] boy, boolean[] sag, int sutun) {
        int n = en.length;
        mSutun = new int[n];
        mSatir = new int[n];
        int enCok = 1;
        for (int b : boy) enCok += b;
        boolean[][] dolu = new boolean[enCok][sutun];
        for (int i = 0; i < n; i++) {
            int w = Math.min(en[i], sutun);
            koy(i, w, boy[i], sag != null && sag[i], dolu, sutun);
        }
    }

    private void koy(int i, int w, int h, boolean sag, boolean[][] dolu, int sutun) {
        for (int y = 0; y + h <= dolu.length; y++) {
            for (int k = 0; k + w <= sutun; k++) {
                int x = sag ? sutun - w - k : k;
                if (!bos(dolu, x, y, w, h)) continue;
                for (int b = y; b < y + h; b++) {
                    for (int a = x; a < x + w; a++) dolu[b][a] = true;
                }
                mSutun[i] = x;
                mSatir[i] = y;
                mSatirSayisi = Math.max(mSatirSayisi, y + h);
                return;
            }
        }
    }

    private static boolean bos(boolean[][] dolu, int x, int y, int w, int h) {
        for (int b = y; b < y + h; b++) {
            for (int a = x; a < x + w; a++) {
                if (dolu[b][a]) return false;
            }
        }
        return true;
    }

    public int sutun(int i) {
        return mSutun[i];
    }

    public int satir(int i) {
        return mSatir[i];
    }

    public int satirSayisi() {
        return mSatirSayisi;
    }
}
