/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Loxy's on-device subject finder (note 72, 10 Dec: "algoritma, AI felan yap, her fotoda çalışsın"): a small neural
 * network that finds the main subject of ANY photo (a person, an animal, a building, a mountain, an object), run in
 * plain Java on the phone's CPU cores, with no network, no Play services and no native library.
 *
 * <p>The network is U²-Netp (Qin et al., 2020, "U²-Net: Going deeper with nested U-structure for salient object
 * detection", Apache-2.0): 1.1 M weights, stored as half floats in Loxy's tiny model file ({@code .lxm}, 2.2 MB). This
 * class is a small interpreter for that file: convolutions (3×3 with dilation, 1×1) with a fused ReLU, 2×2 max
 * pooling, bilinear resizing to another tensor's size, channel concatenation, addition and the sigmoid. Pure Java on
 * float arrays, so it also runs (and is tested) on a desktop JVM.
 *
 * <p>Input: 3×S×S, normalised as the network was trained (ImageNet mean/std after dividing by the image's max).
 * Output: S×S probabilities that a pixel belongs to the salient subject.
 */
public final class LoxyDerinlikAgi {

    private static final byte CONV = 1;
    private static final byte RELU = 2;
    private static final byte POOL = 3;
    private static final byte RESIZE = 4;
    private static final byte CONCAT = 5;
    private static final byte ADD = 6;
    private static final byte SIGM = 7;

    private static final class Op {
        byte tur;
        int a;
        int b;
        int o;
        int[] ins;
        int cin;
        int cout;
        int k;
        int pad;
        int dil;
        boolean relu;
        float[] w;
        float[] bias;
    }

    private final Op[] mOps;
    private final int mTensor;
    private final int mCikis;
    private final int[] mSon;

    private LoxyDerinlikAgi(Op[] ops, int tensor, int cikis) {
        mOps = ops;
        mTensor = tensor;
        mCikis = cikis;
        // each tensor's last use, so it can be dropped as soon as it is no longer needed
        mSon = new int[tensor];
        Arrays.fill(mSon, -1);
        for (int i = 0; i < ops.length; i++) {
            Op op = ops[i];
            if (op.tur == CONCAT) {
                for (int t : op.ins) mSon[t] = i;
            } else {
                mSon[op.a] = i;
                if (op.tur == RESIZE || op.tur == ADD) mSon[op.b] = i;
            }
        }
        mSon[cikis] = Integer.MAX_VALUE;
    }

    /** Reads a {@code .lxm} model. */
    public static LoxyDerinlikAgi yukle(InputStream in) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream(1 << 21);
        byte[] tmp = new byte[1 << 16];
        int n;
        while ((n = in.read(tmp)) > 0) bo.write(tmp, 0, n);
        ByteBuffer b = ByteBuffer.wrap(bo.toByteArray()).order(ByteOrder.LITTLE_ENDIAN);
        if (b.get() != 'L' || b.get() != 'X' || b.get() != 'M' || b.get() != '1') throw new IOException("lxm değil");
        int nops = b.getInt();
        int nt = b.getInt();
        int cikis = b.getInt();
        Op[] ops = new Op[nops];
        for (int i = 0; i < nops; i++) {
            Op op = new Op();
            op.tur = b.get();
            switch (op.tur) {
                case CONV: {
                    op.a = b.getInt();
                    op.o = b.getInt();
                    op.cin = b.getInt();
                    op.cout = b.getInt();
                    op.k = b.getInt();
                    op.pad = b.getInt();
                    op.dil = b.getInt();
                    op.relu = b.getInt() != 0;
                    op.w = new float[op.cout * op.cin * op.k * op.k];
                    for (int j = 0; j < op.w.length; j++) op.w[j] = yarim(b.getShort());
                    op.bias = new float[op.cout];
                    for (int j = 0; j < op.cout; j++) op.bias[j] = yarim(b.getShort());
                    break;
                }
                case RELU:
                case POOL:
                case SIGM:
                    op.a = b.getInt();
                    op.o = b.getInt();
                    break;
                case RESIZE:
                case ADD:
                    op.a = b.getInt();
                    op.b = b.getInt();
                    op.o = b.getInt();
                    break;
                case CONCAT: {
                    int k = b.getInt();
                    op.ins = new int[k];
                    for (int j = 0; j < k; j++) op.ins[j] = b.getInt();
                    op.o = b.getInt();
                    break;
                }
                default:
                    throw new IOException("bilinmeyen işlem " + op.tur);
            }
            ops[i] = op;
        }
        if (b.hasRemaining()) throw new IOException("fazla bayt");
        return new LoxyDerinlikAgi(ops, nt, cikis);
    }

    /** IEEE half → float. */
    static float yarim(short h) {
        int s = (h >>> 15) & 1;
        int e = (h >>> 10) & 0x1F;
        int m = h & 0x3FF;
        float v;
        if (e == 0) {
            v = m * (1f / (1 << 24));
        } else if (e == 31) {
            v = m == 0 ? Float.POSITIVE_INFINITY : Float.NaN;
        } else {
            v = Float.intBitsToFloat(((e - 15 + 127) << 23) | (m << 13));
        }
        return s == 1 ? -v : v;
    }

    /**
     * Runs the network on [giris] (3×[h]×[w], already normalised) with [is] worker threads; returns h×w subject
     * probabilities.
     */
    public float[] calistir(float[] giris, int h, int w, int is) throws Exception {
        float[][] T = new float[mTensor][];
        int[] tc = new int[mTensor];
        int[] th = new int[mTensor];
        int[] tw = new int[mTensor];
        T[0] = giris;
        tc[0] = 3;
        th[0] = h;
        tw[0] = w;
        ExecutorService ex = Executors.newFixedThreadPool(Math.max(1, is), r -> {
            Thread t = new Thread(r, "loxy-derinlik-agi");
            t.setDaemon(true);
            t.setPriority(Thread.NORM_PRIORITY - 1);
            return t;
        });
        try {
            for (int i = 0; i < mOps.length; i++) {
                Op op = mOps[i];
                switch (op.tur) {
                    case CONV: {
                        int hh = th[op.a];
                        int ww = tw[op.a];
                        T[op.o] = conv(ex, is, op, T[op.a], hh, ww);
                        tc[op.o] = op.cout;
                        th[op.o] = hh;
                        tw[op.o] = ww;
                        break;
                    }
                    case RELU: {
                        float[] s = T[op.a];
                        float[] d = new float[s.length];
                        for (int j = 0; j < s.length; j++) d[j] = s[j] > 0 ? s[j] : 0;
                        T[op.o] = d;
                        tc[op.o] = tc[op.a];
                        th[op.o] = th[op.a];
                        tw[op.o] = tw[op.a];
                        break;
                    }
                    case POOL: {
                        int c = tc[op.a];
                        int hh = th[op.a];
                        int ww = tw[op.a];
                        int oh = (hh + 1) / 2;
                        int ow = (ww + 1) / 2;
                        T[op.o] = havuz(T[op.a], c, hh, ww, oh, ow);
                        tc[op.o] = c;
                        th[op.o] = oh;
                        tw[op.o] = ow;
                        break;
                    }
                    case RESIZE: {
                        int c = tc[op.a];
                        int oh = th[op.b];
                        int ow = tw[op.b];
                        T[op.o] = boyutla(T[op.a], c, th[op.a], tw[op.a], oh, ow);
                        tc[op.o] = c;
                        th[op.o] = oh;
                        tw[op.o] = ow;
                        break;
                    }
                    case CONCAT: {
                        int c = 0;
                        for (int t : op.ins) c += tc[t];
                        int hh = th[op.ins[0]];
                        int ww = tw[op.ins[0]];
                        float[] d = new float[c * hh * ww];
                        int p = 0;
                        for (int t : op.ins) {
                            System.arraycopy(T[t], 0, d, p, T[t].length);
                            p += T[t].length;
                        }
                        T[op.o] = d;
                        tc[op.o] = c;
                        th[op.o] = hh;
                        tw[op.o] = ww;
                        break;
                    }
                    case ADD: {
                        float[] x = T[op.a];
                        float[] y = T[op.b];
                        float[] d = new float[x.length];
                        for (int j = 0; j < d.length; j++) d[j] = x[j] + y[j];
                        T[op.o] = d;
                        tc[op.o] = tc[op.a];
                        th[op.o] = th[op.a];
                        tw[op.o] = tw[op.a];
                        break;
                    }
                    case SIGM: {
                        float[] s = T[op.a];
                        float[] d = new float[s.length];
                        for (int j = 0; j < s.length; j++) d[j] = (float) (1.0 / (1.0 + Math.exp(-s[j])));
                        T[op.o] = d;
                        tc[op.o] = tc[op.a];
                        th[op.o] = th[op.a];
                        tw[op.o] = tw[op.a];
                        break;
                    }
                    default:
                        break;
                }
                // drop what is no longer needed
                if (op.tur == CONCAT) {
                    for (int t : op.ins) if (mSon[t] == i && t != 0) T[t] = null;
                } else {
                    if (mSon[op.a] == i && op.a != 0) T[op.a] = null;
                    if ((op.tur == RESIZE || op.tur == ADD) && mSon[op.b] == i && op.b != 0) T[op.b] = null;
                }
            }
        } finally {
            ex.shutdownNow();
        }
        float[] o = T[mCikis];
        return o.length == h * w ? o : Arrays.copyOf(o, h * w);
    }

    /**
     * A same-size convolution (stride 1). The work is cut into many small pieces (4 output channels × a band of
     * rows) taken from a queue, so the fast cores do more of them than the slow ones.
     */
    private static float[] conv(ExecutorService ex, int is, Op op, float[] x, int h, int w) throws Exception {
        final int hw = h * w;
        final float[] d = new float[op.cout * hw];
        final boolean dortlu = op.cout % 4 == 0;
        final int grup = dortlu ? op.cout / 4 : op.cout;
        // about four pieces per worker, bands of at least 4 rows
        int bant = Math.max(1, Math.min(h / 4, (is * 4 + grup - 1) / grup));
        if (grup * bant == 1 || (long) op.cin * op.k * op.k * hw * op.cout < 200_000L) {
            for (int g = 0; g < grup; g++) parca(op, x, h, w, d, g, dortlu, 0, h);
            return d;
        }
        List<Future<?>> isler = new ArrayList<>(grup * bant);
        for (int g = 0; g < grup; g++) {
            for (int b = 0; b < bant; b++) {
                final int gg = g;
                final int ya = h * b / bant;
                final int yb = h * (b + 1) / bant;
                isler.add(ex.submit(() -> parca(op, x, h, w, d, gg, dortlu, ya, yb)));
            }
        }
        for (Future<?> f : isler) f.get();
        return d;
    }

    private static void parca(Op op, float[] x, int h, int w, float[] d, int g, boolean dortlu, int ya, int yb) {
        if (dortlu) {
            dort(op, x, h, w, d, g * 4, ya, yb);
        } else {
            kanal(op, x, h, w, d, g, ya, yb);
        }
    }

    /**
     * Four output channels [co, co+4) over rows [ya, yb): each input value is read once and used for all four, so
     * the inner loop does twelve multiply-adds per three loads.
     */
    private static void dort(Op op, float[] x, int h, int w, float[] d, int co, int ya, int yb) {
        final int hw = h * w;
        final int o0 = co * hw;
        final int o1 = o0 + hw;
        final int o2 = o1 + hw;
        final int o3 = o2 + hw;
        for (int j = 0; j < 4; j++) {
            Arrays.fill(d, o0 + j * hw + ya * w, o0 + j * hw + yb * w, op.bias[co + j]);
        }
        final int k = op.k;
        final int kk = k * k;
        final int cin = op.cin;
        final int pad = op.pad;
        final int dil = op.dil;
        final float[] wt = op.w;
        for (int ci = 0; ci < cin; ci++) {
            final int ib = ci * hw;
            final int w0b = (co * cin + ci) * kk;
            final int w1b = w0b + cin * kk;
            final int w2b = w1b + cin * kk;
            final int w3b = w2b + cin * kk;
            if (k == 1) {
                final float v0 = wt[w0b];
                final float v1 = wt[w1b];
                final float v2 = wt[w2b];
                final float v3 = wt[w3b];
                for (int j = ya * w; j < yb * w; j++) {
                    float a = x[ib + j];
                    d[o0 + j] += v0 * a;
                    d[o1 + j] += v1 * a;
                    d[o2 + j] += v2 * a;
                    d[o3 + j] += v3 * a;
                }
                continue;
            }
            final int d0 = -pad;
            final int d1 = dil - pad;
            final int d2 = 2 * dil - pad;
            final int xa = Math.max(0, -d0);
            final int xb = Math.min(w, w - d2);
            for (int ky = 0; ky < 3; ky++) {
                final int dy = ky * dil - pad;
                final int t = ky * 3;
                final float a0 = wt[w0b + t];
                final float a1 = wt[w0b + t + 1];
                final float a2 = wt[w0b + t + 2];
                final float b0 = wt[w1b + t];
                final float b1 = wt[w1b + t + 1];
                final float b2 = wt[w1b + t + 2];
                final float c0 = wt[w2b + t];
                final float c1 = wt[w2b + t + 1];
                final float c2 = wt[w2b + t + 2];
                final float e0 = wt[w3b + t];
                final float e1 = wt[w3b + t + 1];
                final float e2 = wt[w3b + t + 2];
                final int y0 = Math.max(ya, -dy);
                final int y1 = Math.min(yb, h - dy);
                for (int y = y0; y < y1; y++) {
                    final int o = y * w;
                    final int r = ib + (y + dy) * w;
                    for (int xx = xa; xx < xb; xx++) {
                        final float p0 = x[r + xx + d0];
                        final float p1 = x[r + xx + d1];
                        final float p2 = x[r + xx + d2];
                        d[o0 + o + xx] += a0 * p0 + a1 * p1 + a2 * p2;
                        d[o1 + o + xx] += b0 * p0 + b1 * p1 + b2 * p2;
                        d[o2 + o + xx] += c0 * p0 + c1 * p1 + c2 * p2;
                        d[o3 + o + xx] += e0 * p0 + e1 * p1 + e2 * p2;
                    }
                    final int ea = Math.min(xa, w);
                    final int eb = Math.max(xb, xa);
                    kenar(d, x, o0 + o, r, w, 0, ea, d0, d1, d2, a0, a1, a2);
                    kenar(d, x, o0 + o, r, w, eb, w, d0, d1, d2, a0, a1, a2);
                    kenar(d, x, o1 + o, r, w, 0, ea, d0, d1, d2, b0, b1, b2);
                    kenar(d, x, o1 + o, r, w, eb, w, d0, d1, d2, b0, b1, b2);
                    kenar(d, x, o2 + o, r, w, 0, ea, d0, d1, d2, c0, c1, c2);
                    kenar(d, x, o2 + o, r, w, eb, w, d0, d1, d2, c0, c1, c2);
                    kenar(d, x, o3 + o, r, w, 0, ea, d0, d1, d2, e0, e1, e2);
                    kenar(d, x, o3 + o, r, w, eb, w, d0, d1, d2, e0, e1, e2);
                }
            }
        }
        if (op.relu) {
            for (int j = 0; j < 4; j++) {
                int a = o0 + j * hw + ya * w;
                int b = o0 + j * hw + yb * w;
                for (int i = a; i < b; i++) if (d[i] < 0) d[i] = 0;
            }
        }
    }

    /** One output channel [co] over rows [ya, yb): bias, every input channel's taps row by row, ReLU at the end. */
    private static void kanal(Op op, float[] x, int h, int w, float[] d, int co, int ya, int yb) {
        final int hw = h * w;
        final int ob = co * hw;
        Arrays.fill(d, ob + ya * w, ob + yb * w, op.bias[co]);
        final int k = op.k;
        final int kk = k * k;
        final int pad = op.pad;
        final int dil = op.dil;
        final float[] wt = op.w;
        for (int ci = 0; ci < op.cin; ci++) {
            final int ib = ci * hw;
            final int wb = (co * op.cin + ci) * kk;
            if (k == 1) {
                float v = wt[wb];
                if (v == 0f) continue;
                for (int j = ya * w; j < yb * w; j++) d[ob + j] += v * x[ib + j];
                continue;
            }
            // k == 3: the three taps of a kernel row at once over the columns where all three are inside
            for (int ky = 0; ky < 3; ky++) {
                final int dy = ky * dil - pad;
                final float w0 = wt[wb + ky * 3];
                final float w1 = wt[wb + ky * 3 + 1];
                final float w2 = wt[wb + ky * 3 + 2];
                final int d0 = -pad;
                final int d1 = dil - pad;
                final int d2 = 2 * dil - pad;
                final int y0 = Math.max(ya, -dy);
                final int y1 = Math.min(yb, h - dy);
                // columns where every tap is inside: x + d0 >= 0 and x + d2 < w
                final int xa = Math.max(0, -d0);
                final int xb = Math.min(w, w - d2);
                for (int y = y0; y < y1; y++) {
                    final int o = ob + y * w;
                    final int r = ib + (y + dy) * w;
                    if (xa < xb) {
                        for (int xx = xa; xx < xb; xx++) {
                            d[o + xx] += w0 * x[r + xx + d0] + w1 * x[r + xx + d1] + w2 * x[r + xx + d2];
                        }
                    }
                    // the edge columns, tap by tap
                    kenar(d, x, o, r, w, 0, Math.min(xa, w), d0, d1, d2, w0, w1, w2);
                    kenar(d, x, o, r, w, Math.max(xb, xa), w, d0, d1, d2, w0, w1, w2);
                }
            }
        }
        if (op.relu) {
            for (int j = ob + ya * w; j < ob + yb * w; j++) if (d[j] < 0) d[j] = 0;
        }
    }

    private static void kenar(float[] d, float[] x, int o, int r, int w, int a, int b, int d0, int d1, int d2,
            float w0, float w1, float w2) {
        for (int xx = a; xx < b; xx++) {
            float s = 0;
            int p = xx + d0;
            if (p >= 0 && p < w) s += w0 * x[r + p];
            p = xx + d1;
            if (p >= 0 && p < w) s += w1 * x[r + p];
            p = xx + d2;
            if (p >= 0 && p < w) s += w2 * x[r + p];
            d[o + xx] += s;
        }
    }

    /** 2×2 max pooling, stride 2, ceil mode (a window over the edge keeps only its inside values). */
    private static float[] havuz(float[] x, int c, int h, int w, int oh, int ow) {
        float[] d = new float[c * oh * ow];
        for (int ch = 0; ch < c; ch++) {
            int ib = ch * h * w;
            int ob = ch * oh * ow;
            for (int y = 0; y < oh; y++) {
                int y0 = y * 2;
                int y1 = Math.min(h - 1, y0 + 1);
                for (int xx = 0; xx < ow; xx++) {
                    int x0 = xx * 2;
                    int x1 = Math.min(w - 1, x0 + 1);
                    float m = x[ib + y0 * w + x0];
                    m = Math.max(m, x[ib + y0 * w + x1]);
                    m = Math.max(m, x[ib + y1 * w + x0]);
                    m = Math.max(m, x[ib + y1 * w + x1]);
                    d[ob + y * ow + xx] = m;
                }
            }
        }
        return d;
    }

    /** Bilinear resize, PyTorch "half pixel" (align_corners = false), edges clamped. */
    private static float[] boyutla(float[] x, int c, int h, int w, int oh, int ow) {
        if (oh == h && ow == w) return x.clone();
        int[] ya = new int[oh];
        int[] yb = new int[oh];
        float[] yf = new float[oh];
        tablo(h, oh, ya, yb, yf);
        int[] xa = new int[ow];
        int[] xb = new int[ow];
        float[] xf = new float[ow];
        tablo(w, ow, xa, xb, xf);
        float[] d = new float[c * oh * ow];
        for (int ch = 0; ch < c; ch++) {
            int ib = ch * h * w;
            int ob = ch * oh * ow;
            for (int y = 0; y < oh; y++) {
                int ra = ib + ya[y] * w;
                int rb = ib + yb[y] * w;
                float fy = yf[y];
                for (int xx = 0; xx < ow; xx++) {
                    float fx = xf[xx];
                    float t = x[ra + xa[xx]] * (1 - fx) + x[ra + xb[xx]] * fx;
                    float u = x[rb + xa[xx]] * (1 - fx) + x[rb + xb[xx]] * fx;
                    d[ob + y * ow + xx] = t * (1 - fy) + u * fy;
                }
            }
        }
        return d;
    }

    private static void tablo(int in, int out, int[] a, int[] b, float[] f) {
        float s = in / (float) out;
        for (int i = 0; i < out; i++) {
            float v = Math.max(0f, (i + 0.5f) * s - 0.5f);
            int lo = Math.min((int) Math.floor(v), in - 1);
            a[i] = lo;
            b[i] = Math.min(lo + 1, in - 1);
            f[i] = v - lo;
        }
    }
}
