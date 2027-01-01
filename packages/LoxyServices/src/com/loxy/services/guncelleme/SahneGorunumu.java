/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services.guncelleme;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;

/**
 * The update screen inside an app: the very code recovery and the boot animation draw it with (native/serit), into a bitmap.
 *
 * <p>Three ways: {@link #ornek} plays an installation in a loop as the live preview of the choice between the looks;
 * {@link #dene} does so on the whole screen, touchable, with the snake and this phone's own log; {@link #isaret} is only the
 * sign at the end, without the black around it.
 *
 * <p>Drawing takes some milliseconds, so it happens on a thread of its own; the view shows the picture that was finished last.
 */
final class SahneGorunumu extends View implements Choreographer.FrameCallback {

    static {
        System.loadLibrary("loxy_sahne_jni");
    }

    private static final int EN = 1080;
    private static final int BOY = 2340;
    /** Where the sign stands in the scene. */
    private static final Rect ISARET = new Rect(260, 480, 820, 1040);
    private static final int OLDU = 1;
    /** How long the stages of a preview take, in seconds: they are an example, the real ones take minutes. */
    private static final float[] ASAMA = {5f, 3.5f, 4.5f};

    private final HandlerThread mSerit = new HandlerThread("loxy-sahne");
    private Handler mIs;
    private final Paint mBoya = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF mYer = new RectF();
    private final String mAyar;
    private final boolean mTurkce;
    private boolean mYalnizIsaret;
    private boolean mDokunulur;
    private String mIsSozu = "";

    // the picture that is seen and the one that is drawn; they change places (guarded by this)
    private Bitmap mOn;
    // only on the thread
    private Bitmap mTam;
    private long mSahne;
    private long mSon;
    private int mAsama;
    private float mOran;
    private float mVurus;
    private float mBekle;
    private boolean mSonda;
    private volatile boolean mCiziliyor;
    private volatile boolean mAcik;

    /** [mod]: "nokta" or "damla". */
    private SahneGorunumu(Context c, String mod) {
        super(c);
        mAyar = GuncellemeYoneticisi.ekranAyari(mod);
        mTurkce = "tr".equals(getResources().getConfiguration().getLocales().get(0).getLanguage());
    }

    static SahneGorunumu ornek(Context c, String mod, String soz) {
        SahneGorunumu g = new SahneGorunumu(c, mod);
        g.mIsSozu = soz;
        return g;
    }

    static SahneGorunumu dene(Context c, String mod, String soz) {
        SahneGorunumu g = ornek(c, mod, soz);
        g.mDokunulur = true;
        return g;
    }

    static SahneGorunumu isaret(Context c, String mod) {
        SahneGorunumu g = new SahneGorunumu(c, mod);
        g.mYalnizIsaret = true;
        // the scene is light on black; here its light is laid on the page, whatever colour that has
        g.mBoya.setColorFilter(new ColorMatrixColorFilter(new ColorMatrix(new float[] {
                1, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 1, 0, 0, 0.5f, 1.1f, 0.4f, 0, 0})));
        return g;
    }

    /** A line for the log that lies behind "for the curious"; [onem] 0 (least) to 3 (an error). */
    void gunluk(int onem, String zaman, String satir) {
        Handler is = mIs;
        if (is != null) is.post(() -> {
            if (mSahne != 0) gunluk(mSahne, onem, zaman, satir);
        });
    }

    /** One of the four figures over the log. */
    void olcu(int i, String ad, String deger) {
        Handler is = mIs;
        if (is != null) is.post(() -> {
            if (mSahne != 0) olcu(mSahne, i, ad, deger);
        });
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        mAcik = true;
        mSerit.start();
        mIs = new Handler(mSerit.getLooper());
        mIs.post(this::basla);
        Choreographer.getInstance().postFrameCallback(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        mAcik = false;
        Choreographer.getInstance().removeFrameCallback(this);
        mIs.post(() -> {
            if (mSahne != 0) kapat(mSahne);
            mSahne = 0;
        });
        mSerit.quitSafely();
        mIs = null;
        super.onDetachedFromWindow();
    }

    private void basla() {
        if (mSahne != 0) kapat(mSahne);
        mTam = Bitmap.createBitmap(EN, BOY, Bitmap.Config.ARGB_8888);
        mTam.eraseColor(Color.BLACK);
        mSahne = ac(EN, BOY, mAyar, mTurkce);
        mSon = SystemClock.uptimeMillis();
        mAsama = 0;
        mOran = mVurus = mBekle = 0f;
        mSonda = false;
        is(mSahne, mIsSozu);
        if (mYalnizIsaret) {
            ilerle(mSahne, 2, 1f, false);
            // the sign gathers from what is there: a moment for the globe to form
            for (int i = 0; i < 40; i++) ciz(mSahne, mTam, 0.05f);
        }
    }

    @Override
    public void doFrame(long ns) {
        if (!mAcik) return;
        Choreographer.getInstance().postFrameCallback(this);
        if (mCiziliyor || !isShown()) return;
        mCiziliyor = true;
        mIs.post(this::kare);
    }

    private void kare() {
        if (mSahne == 0) {
            mCiziliyor = false;
            return;
        }
        long simdi = SystemClock.uptimeMillis();
        float sn = Math.min(0.05f, (simdi - mSon) / 1000f);
        mSon = simdi;
        sur(sn);
        ciz(mSahne, mTam, sn);
        Bitmap kare;
        synchronized (this) {
            kare = mOn == null ? mTam.copy(Bitmap.Config.ARGB_8888, true) : mOn;
            if (mOn != null) new Canvas(kare).drawBitmap(mTam, 0, 0, null);
            mOn = kare;
        }
        mCiziliyor = false;
        postInvalidateOnAnimation();
        // a sign that stands needs no more frames
        if (mYalnizIsaret && mSonda && bitti(mSahne)) mAcik = false;
    }

    /** Moves the example on: the three stages, the sign, a moment, and from the beginning. */
    private void sur(float sn) {
        if (mSonda) {
            if (mYalnizIsaret || !bitti(mSahne)) return;
            mBekle += sn;
            if (mBekle > 1.6f) basla();
            return;
        }
        if (mYalnizIsaret) {
            son(mSahne, OLDU);
            mSonda = true;
            return;
        }
        mOran += sn / ASAMA[mAsama];
        mVurus += sn;
        boolean vur = mVurus > 0.12f;
        if (vur) mVurus = 0f;
        ilerle(mSahne, mAsama, Math.min(1f, mOran), vur);
        if (mOran < 1.25f) return;
        mOran = 0f;
        if (mAsama < 2) {
            mAsama++;
        } else {
            son(mSahne, OLDU);
            mSonda = true;
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        mYer.set(0, 0, getWidth(), getHeight());
        synchronized (this) {
            if (mOn != null) c.drawBitmap(mOn, mYalnizIsaret ? ISARET : null, mYer, mBoya);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!mDokunulur || mIs == null) return super.onTouchEvent(e);
        float x = e.getX() * EN / getWidth(), y = e.getY() * BOY / getHeight();
        int ne;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                ne = 0;
                break;
            case MotionEvent.ACTION_MOVE:
                ne = 1;
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                ne = 2;
                break;
            default:
                return true;
        }
        mIs.post(() -> {
            if (mSahne != 0) dokun(mSahne, ne, x, y);
        });
        return true;
    }

    private static native long ac(int en, int boy, String ayar, boolean turkce);

    private static native void kapat(long s);

    private static native void ilerle(long s, int asama, float oran, boolean vur);

    private static native void is(long s, String ne);

    private static native void olcu(long s, int i, String ad, String deger);

    private static native void gunluk(long s, int onem, String zaman, String satir);

    private static native void son(long s, int ne);

    private static native boolean bitti(long s);

    private static native void dokun(long s, int ne, float x, float y);

    private static native boolean ciz(long s, Bitmap resim, float sn);
}
