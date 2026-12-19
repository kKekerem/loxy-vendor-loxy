/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services.face;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.util.Size;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.button.MaterialButton;
import com.loxy.common.LoxyDesign;
import com.loxy.common.LoxySpringValue;

import java.util.ArrayList;
import java.util.List;

/**
 * Enrollment of the Loxy 2D face unlock (started by Settings > Loxy UI > Güvenlik): live front
 * camera in a circle, a ring that springs forward with every captured view of the face. Five
 * different views (the user turns the head slowly) are stored as embeddings by {@link FaceStore};
 * the picture itself is never stored. RESULT_OK when the face is saved.
 */
public class FaceEnrollActivity extends Activity implements TextureView.SurfaceTextureListener {
    private static final int NEEDED = 5;
    /** A new view must differ this much from every stored one (cosine below). */
    private static final float NEW_VIEW = 0.92f;
    /** ...and still be the same person as the first one. */
    private static final float SAME_PERSON = 0.45f;
    private static final float MIN_EYES = 16f;
    private static final float[] RING_SPRING = {380f, 0.62f};

    private final Handler mMain = new Handler(Looper.getMainLooper());
    private HandlerThread mThread;
    private Handler mWorker;
    private FaceCamera mCamera;
    private FaceEngine mEngine;
    private final List<float[]> mTemplates = new ArrayList<>();
    private final float[] mEmbedding = new float[FaceEngine.EMBEDDING];
    private int mSinceLast;
    private volatile boolean mDone;

    private TextureView mPreview;
    private RingView mRing;
    private TextView mHint;
    private com.android.internal.loxy.LoxyButton mButton;
    private Size mStream;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(Color.BLACK);
        getWindow().setNavigationBarColor(Color.BLACK);
        Context m3 = new ContextThemeWrapper(this,
                com.google.android.material.R.style.Theme_Material3_DynamicColors_Dark);
        float d = getResources().getDisplayMetrics().density;

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setBackgroundColor(Color.BLACK);
        int pad = Math.round(24 * d);
        col.setPadding(pad, Math.round(56 * d), pad, pad);

        TextView title = text("Yüzünü tanıt", 28, 600, Color.WHITE);
        col.addView(title);
        TextView sub = text("Telefonu yüz hizanda tut ve başını yavaşça sağa, sola, yukarı, aşağı "
                + "çevir. Yalnızca yüzünün sayısal özeti saklanır, fotoğrafı değil.", 14, 400,
                LoxyDesign.withAlpha(Color.WHITE, 0.7f));
        sub.setPadding(0, Math.round(8 * d), 0, Math.round(28 * d));
        col.addView(sub);

        int side = Math.min(getResources().getDisplayMetrics().widthPixels - 2 * pad,
                Math.round(300 * d));
        FrameLayout stage = new FrameLayout(this);
        mPreview = new TextureView(this);
        mPreview.setSurfaceTextureListener(this);
        int inset = Math.round(14 * d);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(side - 2 * inset,
                side - 2 * inset, Gravity.CENTER);
        mPreview.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                o.setOval(0, 0, v.getWidth(), v.getHeight());
            }
        });
        mPreview.setClipToOutline(true);
        stage.addView(mPreview, plp);
        mRing = new RingView(this);
        stage.addView(mRing, new FrameLayout.LayoutParams(side, side, Gravity.CENTER));
        col.addView(stage, new LinearLayout.LayoutParams(side, side));

        mHint = text("Yüzünü çemberin içine getir", 17, 500, Color.WHITE);
        mHint.setPadding(0, Math.round(28 * d), 0, Math.round(28 * d));
        col.addView(mHint);

        // item 263: THE system button (glass capsule over the camera)
        mButton = new com.android.internal.loxy.LoxyButton(m3);
        mButton.setTextColor(Color.WHITE);
        mButton.setText("Vazgeç");
        mButton.setOnClickListener(v -> finish());
        col.addView(mButton, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(col);

        mThread = new HandlerThread("LoxyFaceEnroll");
        mThread.start();
        mWorker = new Handler(mThread.getLooper());
        mCamera = new FaceCamera(this, mWorker);
        mWorker.post(() -> {
            if (FaceEngine.available()) {
                try {
                    mEngine = new FaceEngine();
                } catch (RuntimeException e) {
                    mEngine = null;
                }
            }
            if (mEngine == null) {
                mMain.post(() -> fail("Yüz modelleri bulunamadı"));
            }
        });
    }

    private TextView text(CharSequence s, float sp, int weight, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTypeface(android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, weight,
                false));
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    @Override
    protected void onPause() {
        super.onPause();
        mCamera.close();
        if (!mDone) finish(); // enrollment is one go; a half-done face is not kept
    }

    @Override
    protected void onDestroy() {
        mCamera.close();
        mWorker.post(() -> {
            if (mEngine != null) mEngine.close();
            mEngine = null;
        });
        mThread.quitSafely();
        super.onDestroy();
    }

    // ------------------------------------------------------------------ preview
    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture st, int width, int height) {
        CameraManager cm = getSystemService(CameraManager.class);
        String id = cm != null ? FaceCamera.frontCamera(cm) : null;
        if (id == null) {
            fail("Ön kamera bulunamadı");
            return;
        }
        try {
            mStream = mCamera.streamSize(id);
        } catch (Exception e) {
            mStream = new Size(640, 480);
        }
        st.setDefaultBufferSize(mStream.getWidth(), mStream.getHeight());
        fitPreview(width, height);
        mCamera.open(new Surface(st), new FaceCamera.Listener() {
            @Override
            public void onFrame(Bitmap frame) {
                handleFrame(frame);
            }

            @Override
            public void onCameraError() {
                mMain.post(() -> fail("Kamera açılamadı"));
            }
        });
    }

    /** Centre-crops the (portrait after rotation) stream into the square view. */
    private void fitPreview(int w, int h) {
        if (mStream == null || w <= 0 || h <= 0) return;
        float sw = Math.min(mStream.getWidth(), mStream.getHeight());
        float sh = Math.max(mStream.getWidth(), mStream.getHeight());
        float scale = Math.max(w / sw, h / sh);
        Matrix m = new Matrix();
        m.setScale(sw * scale / w, sh * scale / h, w / 2f, h / 2f);
        mPreview.setTransform(m);
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture st, int width, int height) {
        fitPreview(width, height);
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
        mCamera.close();
        return true;
    }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture st) {}

    // ------------------------------------------------------------------ capture (worker thread)
    private void handleFrame(Bitmap frame) {
        if (mDone || mEngine == null) return;
        FaceEngine.Face f = mEngine.detect(frame);
        if (f == null) {
            hint("Yüzünü çemberin içine getir");
            return;
        }
        float cx = f.box.centerX() / frame.getWidth();
        float cy = f.box.centerY() / frame.getHeight();
        if (f.eyeDistance() < MIN_EYES) {
            hint("Biraz yaklaş");
            return;
        }
        if (cx < 0.25f || cx > 0.75f || cy < 0.2f || cy > 0.8f) {
            hint("Yüzünü ortala");
            return;
        }
        mSinceLast++;
        mEngine.embed(frame, f, mEmbedding);
        if (!mTemplates.isEmpty()) {
            if (FaceEngine.similarity(mEmbedding, mTemplates.get(0)) < SAME_PERSON) {
                hint("Yalnızca senin yüzün görünsün");
                return;
            }
            float closest = -1f;
            for (float[] t : mTemplates) {
                closest = Math.max(closest, FaceEngine.similarity(mEmbedding, t));
            }
            if (closest >= NEW_VIEW || mSinceLast < 3) {
                hint("Başını yavaşça çevirmeye devam et");
                return;
            }
        }
        mTemplates.add(mEmbedding.clone());
        mSinceLast = 0;
        final int count = mTemplates.size();
        mMain.post(() -> mRing.setProgress(count / (float) NEEDED));
        if (count >= NEEDED) {
            mDone = true;
            boolean ok = FaceStore.save(this, mTemplates);
            mCamera.close();
            mMain.post(() -> done(ok));
        } else {
            hint("Güzel, başını biraz daha çevir");
        }
    }

    private void hint(String s) {
        mMain.post(() -> {
            if (!mDone && !s.contentEquals(mHint.getText())) mHint.setText(s);
        });
    }

    private void done(boolean ok) {
        if (!ok) {
            fail("Yüz kaydedilemedi");
            return;
        }
        mHint.setText("Yüzün kaydedildi");
        mButton.setText("Bitti");
        setResult(RESULT_OK);
        mButton.setOnClickListener(v -> finish());
    }

    private void fail(String why) {
        mDone = true;
        mCamera.close();
        mHint.setText(why);
        mButton.setText("Kapat");
        mButton.setOnClickListener(v -> finish());
    }

    // ------------------------------------------------------------------ ring
    /** Accent progress ring around the preview; grows with a slightly bouncy spring. */
    private static final class RingView extends View {
        private final Paint mTrack = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mArc = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mRect = new RectF();
        private final LoxySpringValue mValue;
        private float mShown;

        RingView(Context c) {
            super(c);
            float d = c.getResources().getDisplayMetrics().density;
            mTrack.setStyle(Paint.Style.STROKE);
            mTrack.setStrokeWidth(5 * d);
            mTrack.setColor(LoxyDesign.withAlpha(Color.WHITE, 0.16f));
            mArc.setStyle(Paint.Style.STROKE);
            mArc.setStrokeWidth(5 * d);
            mArc.setStrokeCap(Paint.Cap.ROUND);
            mArc.setColor(LoxyDesign.accent(c));
            mValue = new LoxySpringValue(0f, RING_SPRING, (v, vel, done) -> {
                mShown = v;
                invalidate();
            });
        }

        void setProgress(float p) {
            mValue.animateTo(Math.max(0f, Math.min(1f, p)));
        }

        @Override
        protected void onDraw(Canvas c) {
            float half = mArc.getStrokeWidth();
            mRect.set(half, half, getWidth() - half, getHeight() - half);
            c.drawOval(mRect, mTrack);
            float sweep = 360f * Math.max(0f, Math.min(1.04f, mShown));
            if (sweep > 0.5f) c.drawArc(mRect, -90f, sweep, false, mArc);
        }
    }
}
