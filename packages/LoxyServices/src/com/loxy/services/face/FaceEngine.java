/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services.face;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;

import org.tensorflow.lite.Interpreter;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;

/**
 * On-device face models of the Loxy 2D face unlock (nothing leaves the phone):
 * <ul>
 *   <li>detection: MediaPipe BlazeFace short range (Apache-2.0), 128 x 128 input, 896 anchors,
 *       box + six key points (eyes, nose, mouth, ears);</li>
 *   <li>recognition: MobileFaceNet (MIT, syaringan357), 112 x 112 aligned face, 192-d embedding,
 *       compared by cosine similarity.</li>
 * </ul>
 * The face is aligned on the eyes to the ArcFace 112 x 112 template before the embedding. One
 * instance per thread; every buffer is allocated once.
 */
final class FaceEngine implements AutoCloseable {
    static final String DETECTOR = "/product/etc/loxy/face_detector.tflite";
    static final String EMBEDDER = "/product/etc/loxy/mobilefacenet.tflite";
    static final int EMBEDDING = 192;

    private static final int DET = 128;
    private static final int ANCHORS = 896;
    private static final float MIN_SCORE = 0.6f;
    private static final int EMB_IN = 112;
    // ArcFace template eye centres in the 112 x 112 crop.
    private static final float LEFT_EYE_X = 38.2946f;
    private static final float RIGHT_EYE_X = 73.5318f;
    private static final float EYE_Y = 51.6f;

    /** One detected face, in frame pixels. */
    static final class Face {
        final RectF box = new RectF();
        float score;
        /** Image-left and image-right eye centres. */
        float lx, ly, rx, ry;
        float noseX, noseY;

        float eyeDistance() {
            return (float) Math.hypot(rx - lx, ry - ly);
        }
    }

    private final Interpreter mDetector;
    private final Interpreter mEmbedder;
    private final int mEmbBatch;
    private final float[] mAnchorX = new float[ANCHORS];
    private final float[] mAnchorY = new float[ANCHORS];
    private final ByteBuffer mDetIn;
    private final ByteBuffer mEmbIn;
    private final float[][][] mRegs = new float[1][ANCHORS][16];
    private final float[][][] mScores = new float[1][ANCHORS][1];
    private final Map<Integer, Object> mDetOut = new HashMap<>();
    private final Object[] mDetInputs = new Object[1];
    private final float[][] mEmbOut;
    private final Bitmap mDetBitmap = Bitmap.createBitmap(DET, DET, Bitmap.Config.ARGB_8888);
    private final Bitmap mFaceBitmap = Bitmap.createBitmap(EMB_IN, EMB_IN, Bitmap.Config.ARGB_8888);
    private final Canvas mDetCanvas = new Canvas(mDetBitmap);
    private final Canvas mFaceCanvas = new Canvas(mFaceBitmap);
    private final Paint mPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Matrix mMatrix = new Matrix();
    private final int[] mDetPx = new int[DET * DET];
    private final int[] mFacePx = new int[EMB_IN * EMB_IN];
    private final Face mFace = new Face();

    static boolean available() {
        return new File(DETECTOR).canRead() && new File(EMBEDDER).canRead();
    }

    FaceEngine() {
        Interpreter.Options o = new Interpreter.Options().setNumThreads(2);
        mDetector = new Interpreter(new File(DETECTOR), o);
        mEmbedder = new Interpreter(new File(EMBEDDER), new Interpreter.Options().setNumThreads(2));
        // MobileFaceNet was exported with a batch of two; run one face if the graph allows it.
        int[] in = mEmbedder.getInputTensor(0).shape();
        int batch = in.length > 0 ? in[0] : 1;
        if (batch != 1) {
            try {
                mEmbedder.resizeInput(0, new int[] {1, EMB_IN, EMB_IN, 3});
                mEmbedder.allocateTensors();
                batch = 1;
            } catch (RuntimeException e) {
                // Fixed batch (the graph's reshape ops): resizeInput() already changed the
                // input to one face, only allocateTensors() failed. Put the exported shape
                // back and feed the face to every slot. Before, the input stayed at one face
                // while the buffer held two and the first camera frame crashed the enrolment
                // screen, so no face was ever enrolled (LOXY_YAPILACAKLAR_1111.md, items 54
                // and 60).
                mEmbedder.resizeInput(0, in);
                mEmbedder.allocateTensors();
            }
        }
        mEmbBatch = Math.max(1, batch);
        mEmbOut = new float[mEmbBatch][EMBEDDING];
        mDetIn = ByteBuffer.allocateDirect(DET * DET * 3 * 4).order(ByteOrder.nativeOrder());
        mEmbIn = ByteBuffer.allocateDirect(mEmbBatch * EMB_IN * EMB_IN * 3 * 4)
                .order(ByteOrder.nativeOrder());
        // Output order: the regressors have 16 values per anchor, the scores one.
        int regIndex = 0;
        int scoreIndex = 1;
        for (int i = 0; i < mDetector.getOutputTensorCount(); i++) {
            int[] s = mDetector.getOutputTensor(i).shape();
            if (s[s.length - 1] == 16) regIndex = i;
            else if (s[s.length - 1] == 1) scoreIndex = i;
        }
        mDetOut.put(regIndex, mRegs);
        mDetOut.put(scoreIndex, mScores);
        buildAnchors();
        mPaint.setAntiAlias(true);
    }

    /** SSD anchors of the short-range model: stride 8 (2 per cell), stride 16 (6 per cell). */
    private void buildAnchors() {
        int k = 0;
        int[][] layers = {{8, 2}, {16, 6}};
        for (int[] l : layers) {
            int fm = DET / l[0];
            for (int y = 0; y < fm; y++) {
                for (int x = 0; x < fm; x++) {
                    for (int a = 0; a < l[1]; a++) {
                        mAnchorX[k] = (x + 0.5f) / fm;
                        mAnchorY[k] = (y + 0.5f) / fm;
                        k++;
                    }
                }
            }
        }
    }

    /** The most confident face in {@code frame}, or null. The result is reused by the next call. */
    Face detect(Bitmap frame) {
        int w = frame.getWidth();
        int h = frame.getHeight();
        // Letterbox into 128 x 128 (aspect kept, black bars), as MediaPipe feeds the model.
        float s = DET / (float) Math.max(w, h);
        float ox = (DET - w * s) / 2f;
        float oy = (DET - h * s) / 2f;
        mDetCanvas.drawColor(Color.BLACK);
        mMatrix.setScale(s, s);
        mMatrix.postTranslate(ox, oy);
        mDetCanvas.drawBitmap(frame, mMatrix, mPaint);
        mDetBitmap.getPixels(mDetPx, 0, DET, 0, 0, DET, DET);
        mDetIn.rewind();
        for (int c : mDetPx) {
            mDetIn.putFloat(Color.red(c) / 127.5f - 1f);
            mDetIn.putFloat(Color.green(c) / 127.5f - 1f);
            mDetIn.putFloat(Color.blue(c) / 127.5f - 1f);
        }
        mDetIn.rewind();
        mDetInputs[0] = mDetIn;
        mDetector.runForMultipleInputsOutputs(mDetInputs, mDetOut);
        int best = -1;
        float bestScore = MIN_SCORE;
        for (int i = 0; i < ANCHORS; i++) {
            float raw = Math.max(-100f, Math.min(100f, mScores[0][i][0]));
            float score = 1f / (1f + (float) Math.exp(-raw));
            if (score > bestScore) {
                bestScore = score;
                best = i;
            }
        }
        if (best < 0) return null;
        float[] r = mRegs[0][best];
        float cx = r[0] / DET + mAnchorX[best];
        float cy = r[1] / DET + mAnchorY[best];
        float bw = r[2] / DET;
        float bh = r[3] / DET;
        Face f = mFace;
        f.score = bestScore;
        f.box.set(toFrameX(cx - bw / 2f, s, ox), toFrameY(cy - bh / 2f, s, oy),
                toFrameX(cx + bw / 2f, s, ox), toFrameY(cy + bh / 2f, s, oy));
        float e0x = toFrameX(r[4] / DET + mAnchorX[best], s, ox);
        float e0y = toFrameY(r[5] / DET + mAnchorY[best], s, oy);
        float e1x = toFrameX(r[6] / DET + mAnchorX[best], s, ox);
        float e1y = toFrameY(r[7] / DET + mAnchorY[best], s, oy);
        if (e0x <= e1x) {
            f.lx = e0x; f.ly = e0y; f.rx = e1x; f.ry = e1y;
        } else {
            f.lx = e1x; f.ly = e1y; f.rx = e0x; f.ry = e0y;
        }
        f.noseX = toFrameX(r[8] / DET + mAnchorX[best], s, ox);
        f.noseY = toFrameY(r[9] / DET + mAnchorY[best], s, oy);
        return f;
    }

    private static float toFrameX(float n, float s, float ox) {
        return (n * DET - ox) / s;
    }

    private static float toFrameY(float n, float s, float oy) {
        return (n * DET - oy) / s;
    }

    /**
     * L2-normalised embedding of {@code face} in {@code frame} (eyes aligned to the ArcFace
     * template), written into {@code out} (length {@link #EMBEDDING}).
     */
    void embed(Bitmap frame, Face face, float[] out) {
        float dx = face.rx - face.lx;
        float dy = face.ry - face.ly;
        float dist = Math.max(1f, (float) Math.hypot(dx, dy));
        float deg = (float) Math.toDegrees(Math.atan2(dy, dx));
        float s = (RIGHT_EYE_X - LEFT_EYE_X) / dist;
        mMatrix.setTranslate(-face.lx, -face.ly);
        mMatrix.postRotate(-deg);
        mMatrix.postScale(s, s);
        mMatrix.postTranslate(LEFT_EYE_X, EYE_Y);
        mFaceCanvas.drawColor(Color.BLACK);
        mFaceCanvas.drawBitmap(frame, mMatrix, mPaint);
        mFaceBitmap.getPixels(mFacePx, 0, EMB_IN, 0, 0, EMB_IN, EMB_IN);
        mEmbIn.rewind();
        for (int b = 0; b < mEmbBatch; b++) {
            for (int c : mFacePx) {
                mEmbIn.putFloat((Color.red(c) - 127.5f) / 128f);
                mEmbIn.putFloat((Color.green(c) - 127.5f) / 128f);
                mEmbIn.putFloat((Color.blue(c) - 127.5f) / 128f);
            }
        }
        mEmbIn.rewind();
        mEmbedder.run(mEmbIn, mEmbOut);
        float n = 0f;
        for (int i = 0; i < EMBEDDING; i++) n += mEmbOut[0][i] * mEmbOut[0][i];
        n = (float) Math.sqrt(Math.max(n, 1e-10f));
        for (int i = 0; i < EMBEDDING; i++) out[i] = mEmbOut[0][i] / n;
    }

    /** Cosine similarity of two normalised embeddings. */
    static float similarity(float[] a, float[] b) {
        float d = 0f;
        for (int i = 0; i < EMBEDDING; i++) d += a[i] * b[i];
        return d;
    }

    @Override
    public void close() {
        mDetector.close();
        mEmbedder.close();
    }
}
