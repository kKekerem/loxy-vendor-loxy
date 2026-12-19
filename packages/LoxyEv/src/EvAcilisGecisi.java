/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.launcher;

import android.app.ActivityOptions;
import android.content.Context;
import android.graphics.Matrix;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.RemoteException;
import android.os.SystemClock;
import android.util.Log;
import android.view.Choreographer;
import android.view.SurfaceControl;
import android.window.IRemoteTransition;
import android.window.IRemoteTransitionFinishedCallback;
import android.window.RemoteTransition;
import android.window.TransitionInfo;
import android.window.WindowAnimationState;

import com.loxy.common.LoxySquircle;

import java.util.ArrayList;
import java.util.List;

/**
 * Opening an app from Loxy Ev the iOS way, with the system's shell transitions: Loxy Ev animates the opening
 * window's surface itself (a remote transition). The window starts as the icon — the icon's rectangle, the icon's
 * continuous corner — and grows to the screen on a spring (the home's own spring, so the user's animation settings
 * apply), its corner easing to the display's corner; the home behind sinks a little. No fixed durations: every
 * frame is the spring's value. The transition is always finished: when the spring settles, when another transition
 * takes over, or at the latest after 1.6 s (a watchdog), so a stalled animation can never hold the system.
 *
 * <p>Needs CONTROL_REMOTE_APP_TRANSITION_ANIMATIONS (signature: Loxy Ev is platform-signed). If anything is missing
 * {@link #secenekler} returns null and the caller falls back to the plain scale-up.
 */
final class EvAcilisGecisi {

    private static final String TAG = "LoxyEvGecis";
    private static final int TRANSIT_OPEN = 1;
    private static final int TRANSIT_CLOSE = 2;
    private static final int TRANSIT_TO_FRONT = 3;
    private static final int TRANSIT_TO_BACK = 4;
    private static final long BEKCI_MS = 1600;

    /** The spring: stiffness k and damping ratio ζ (ParcaYay convention). */
    private final float mK;
    private final float mZeta;
    private final Handler mAna = new Handler(Looper.getMainLooper());
    private final RectF mKaynak = new RectF();
    private final float mKaynakKose;
    private final float mEkranKose;
    private final Runnable mBitti;

    /**
     * @param kaynak     the icon's rectangle on screen
     * @param kaynakKose the icon's corner radius (px)
     * @param ekranKose  the display's corner radius (px; 0 if unknown)
     * @param yay        {stiffness, damping ratio}
     * @param bitti      run on the main thread when the animation is over (the home shows its icon again)
     */
    EvAcilisGecisi(RectF kaynak, float kaynakKose, float ekranKose, float[] yay, Runnable bitti) {
        mKaynak.set(kaynak);
        mKaynakKose = kaynakKose;
        mEkranKose = ekranKose;
        mK = yay[0];
        mZeta = Math.max(0.55f, yay[1]);
        mBitti = bitti;
    }

    /** The options that make the system hand this opening to us; null if remote transitions are not available. */
    ActivityOptions secenekler(Context c) {
        try {
            RemoteTransition rt = new RemoteTransition(new Kosucu(), c.getIApplicationThread(), "LoxyEvAcilis");
            return ActivityOptions.makeRemoteTransition(rt);
        } catch (Throwable t) {
            Log.w(TAG, "remote transition unavailable: " + t);
            return null;
        }
    }

    /** One window being animated. */
    private static final class Pencere {
        SurfaceControl leash;
        final Rect son = new Rect();
        final Point kok = new Point();
        boolean acilan;
    }

    private final class Kosucu extends IRemoteTransition.Stub {
        private volatile Calisma mCalisma;

        @Override
        public void startAnimation(IBinder token, TransitionInfo info, SurfaceControl.Transaction t,
                IRemoteTransitionFinishedCallback bitis) {
            List<Pencere> l = new ArrayList<>();
            boolean acilanVar = false;
            for (TransitionInfo.Change ch : info.getChanges()) {
                if (ch.getLeash() == null) continue;
                Pencere p = new Pencere();
                p.leash = ch.getLeash();
                p.son.set(ch.getEndAbsBounds());
                int ri = info.findRootIndex(ch.getEndDisplayId());
                if (ri >= 0 && ri < info.getRootCount()) p.kok.set(info.getRoot(ri).getOffset().x,
                        info.getRoot(ri).getOffset().y);
                int m = ch.getMode();
                p.acilan = (m == TRANSIT_OPEN || m == TRANSIT_TO_FRONT) && ch.getTaskInfo() != null;
                if (p.acilan) acilanVar = true;
                if (p.acilan || ((m == TRANSIT_CLOSE || m == TRANSIT_TO_BACK) && ch.getTaskInfo() != null)) l.add(p);
            }
            if (!acilanVar) {
                // nothing to grow (e.g. the app was already in front): let the system's state stand
                t.apply();
                bitir(bitis);
                mAna.post(mBitti);
                return;
            }
            // the first frame is set before anything shows: the window starts as the icon
            for (Pencere p : l) {
                t.show(p.leash);
                if (p.acilan) {
                    t.setAlpha(p.leash, 0f);
                    t.setLayer(p.leash, Integer.MAX_VALUE / 2);
                }
            }
            Calisma c = new Calisma(l, bitis);
            c.kare(t, 0f, 0f);
            t.apply();
            mCalisma = c;
            mAna.post(c::basla);
        }

        @Override
        public void mergeAnimation(IBinder transition, TransitionInfo info, SurfaceControl.Transaction t,
                IBinder mergeTarget, IRemoteTransitionFinishedCallback bitis) {
            // not merged: the next transition plays after ours
        }

        @Override
        public void takeOverAnimation(IBinder transition, TransitionInfo info, SurfaceControl.Transaction t,
                IRemoteTransitionFinishedCallback bitis, WindowAnimationState[] durumlar) {
            t.apply();
            bitir(bitis);
        }

        @Override
        public void onTransitionConsumed(IBinder transition, boolean iptal) {
            Calisma c = mCalisma;
            if (c != null) mAna.post(c::kes);
        }
    }

    private static void bitir(IRemoteTransitionFinishedCallback bitis) {
        try {
            bitis.onTransitionFinished(null, null);
        } catch (RemoteException e) {
            Log.w(TAG, "finish: " + e);
        }
    }

    /** The running spring and the frames it drives. */
    private final class Calisma implements Choreographer.FrameCallback {
        private final List<Pencere> mPencere;
        private final IRemoteTransitionFinishedCallback mBitis;
        private final Matrix mM = new Matrix();
        private final float[] mDokuz = new float[9];
        private float mX;
        private float mV;
        private long mSon;
        private long mBas;
        private boolean mBitti0;

        Calisma(List<Pencere> l, IRemoteTransitionFinishedCallback bitis) {
            mPencere = l;
            mBitis = bitis;
        }

        void basla() {
            mBas = SystemClock.uptimeMillis();
            mSon = 0;
            mAna.postDelayed(this::kes, BEKCI_MS);
            Choreographer.getInstance().postFrameCallback(this);
        }

        @Override
        public void doFrame(long nanos) {
            if (mBitti0) return;
            long ms = nanos / 1_000_000L;
            float dt = mSon == 0 ? 1f / 60f : Math.min(1f / 30f, (ms - mSon) / 1000f);
            mSon = ms;
            // the spring, integrated in small steps (semi-implicit Euler, stable for any frame time)
            float c = 2f * mZeta * (float) Math.sqrt(mK);
            int adim = 4;
            float h = dt / adim;
            for (int i = 0; i < adim; i++) {
                float a = -mK * (mX - 1f) - c * mV;
                mV += a * h;
                mX += mV * h;
            }
            boolean durdu = Math.abs(mX - 1f) < 0.0015f && Math.abs(mV) < 0.02f;
            if (durdu) {
                mX = 1f;
                mV = 0f;
            }
            SurfaceControl.Transaction t = new SurfaceControl.Transaction();
            float sure = (SystemClock.uptimeMillis() - mBas) / 1000f;
            kare(t, mX, sure);
            t.apply();
            if (durdu) {
                kes();
            } else {
                Choreographer.getInstance().postFrameCallback(this);
            }
        }

        /** The windows at spring value [x] ([sure] s since the start, for the fade). */
        void kare(SurfaceControl.Transaction t, float x, float sure) {
            for (Pencere p : mPencere) {
                float W = p.son.width();
                float H = p.son.height();
                if (W <= 0 || H <= 0) continue;
                if (!p.acilan) {
                    // the home sinks a little behind the growing window
                    float k = 1f - 0.06f * Math.min(1f, Math.max(0f, x));
                    mM.reset();
                    mM.setScale(k, k, W / 2f, H / 2f);
                    mM.postTranslate(p.son.left - p.kok.x, p.son.top - p.kok.y);
                    t.setMatrix(p.leash, mM, mDokuz);
                    continue;
                }
                // the rectangle the window fills on screen: from the icon to the window's bounds (may overshoot)
                float l = mKaynak.left + (p.son.left - mKaynak.left) * x;
                float tp = mKaynak.top + (p.son.top - mKaynak.top) * x;
                float r = mKaynak.right + (p.son.right - mKaynak.right) * x;
                float b = mKaynak.bottom + (p.son.bottom - mKaynak.bottom) * x;
                float w = Math.max(1f, r - l);
                float hh = Math.max(1f, b - tp);
                // the window keeps its own aspect: it is scaled to the rectangle's width and cropped to its height
                float s = w / W;
                float kesH = Math.min(H, hh / s);
                float kesUst = (H - kesH) / 2f;
                Rect kes = new Rect(0, Math.round(kesUst), Math.round(W), Math.round(kesUst + kesH));
                t.setWindowCrop(p.leash, kes);
                mM.reset();
                mM.setScale(s, s);
                mM.postTranslate(l - p.kok.x, tp - p.kok.y - kesUst * s);
                t.setMatrix(p.leash, mM, mDokuz);
                // the corner: the icon's continuous corner (as the extent of a circular one) to the display's
                float ikon = Math.min(mKaynakKose * 1.0f, Math.min(mKaynak.width(), mKaynak.height()) / 2f);
                float kose = ikon + (mEkranKose - ikon) * Math.min(1f, Math.max(0f, x));
                t.setCornerRadius(p.leash, Math.max(0f, kose) / s);
                // the app's first frame fades in over the icon within the first part of the growth
                float alfa = Math.min(1f, Math.max(0f, x / 0.18f));
                t.setAlpha(p.leash, alfa);
            }
        }

        void kes() {
            if (mBitti0) return;
            mBitti0 = true;
            Choreographer.getInstance().removeFrameCallback(this);
            // the final state, exactly
            SurfaceControl.Transaction t = new SurfaceControl.Transaction();
            for (Pencere p : mPencere) {
                if (!p.acilan) {
                    t.setMatrix(p.leash, 1f, 0f, 0f, 1f);
                    t.setPosition(p.leash, p.son.left - p.kok.x, p.son.top - p.kok.y);
                } else {
                    t.setWindowCrop(p.leash, new Rect(0, 0, p.son.width(), p.son.height()));
                    t.setMatrix(p.leash, 1f, 0f, 0f, 1f);
                    t.setPosition(p.leash, p.son.left - p.kok.x, p.son.top - p.kok.y);
                    t.setCornerRadius(p.leash, 0f);
                    t.setAlpha(p.leash, 1f);
                }
            }
            t.apply();
            bitir(mBitis);
            mBitti.run();
        }
    }

    /** The display's corner radius as the system knows it (0 when the device does not say). */
    static float ekranKosesi(Context c) {
        try {
            return com.android.internal.policy.ScreenDecorationsUtils.getWindowCornerRadius(c);
        } catch (Throwable t) {
            return 0f;
        }
    }

    /** The visible corner of an app icon of size [boy] (the icon's continuous corner, as px). */
    static float ikonKosesi(float boy) {
        return LoxySquircle.extent(boy * 0.225f, LoxySquircle.N_APP_ICON) * 0.55f;
    }
}
