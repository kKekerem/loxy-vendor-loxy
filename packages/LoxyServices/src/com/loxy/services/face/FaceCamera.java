/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services.face;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.ImageFormat;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.OutputConfiguration;
import android.hardware.camera2.params.SessionConfiguration;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.util.Log;
import android.util.Size;
import android.view.Surface;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;

/**
 * Front camera frames for the face unlock: YUV frames from an ImageReader, turned upright and
 * halved into one reused ARGB bitmap (about 240 x 320), handed to the listener on the camera
 * thread. Frames that arrive while the listener is busy are dropped. An optional preview surface
 * (enrollment) gets the same stream.
 */
final class FaceCamera {
    private static final String TAG = "LoxyFaceCamera";

    interface Listener {
        /** A new upright frame (reused: valid until this call returns). */
        void onFrame(Bitmap frame);

        /** The camera could not be opened or was lost. */
        void onCameraError();
    }

    private final CameraManager mManager;
    private final Handler mHandler;
    private final Executor mExecutor;
    private CameraDevice mDevice;
    private CameraCaptureSession mSession;
    private ImageReader mReader;
    private Listener mListener;
    private Surface mPreview;
    private int mRotation;
    private boolean mClosed = true;

    private byte[] mY;
    private byte[] mU;
    private byte[] mV;
    private int[] mArgb;
    private Bitmap mFrame;

    FaceCamera(Context context, Handler cameraThread) {
        mManager = context.getSystemService(CameraManager.class);
        mHandler = cameraThread;
        mExecutor = cameraThread::post;
    }

    /** The front camera id, or null when the phone has none. */
    static String frontCamera(CameraManager m) {
        try {
            for (String id : m.getCameraIdList()) {
                Integer facing = m.getCameraCharacteristics(id)
                        .get(CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == CameraCharacteristics.LENS_FACING_FRONT) return id;
            }
        } catch (CameraAccessException | RuntimeException e) {
            Log.w(TAG, "No camera list", e);
        }
        return null;
    }

    /** Size of the YUV stream (sensor orientation, before turning upright). */
    Size streamSize(String id) throws CameraAccessException {
        StreamConfigurationMap map = mManager.getCameraCharacteristics(id)
                .get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
        Size best = null;
        if (map != null) {
            for (Size s : map.getOutputSizes(ImageFormat.YUV_420_888)) {
                // The smallest 4:3 size of at least 640 x 480: enough for a face, cheap to read.
                if (s.getWidth() < 640 || s.getHeight() < 480) continue;
                if (s.getWidth() * 3 != s.getHeight() * 4) continue;
                if (best == null || s.getWidth() < best.getWidth()) best = s;
            }
        }
        return best != null ? best : new Size(640, 480);
    }

    /** Opens the front camera; {@code preview} (may be null) shows the stream. Call on any thread. */
    void open(Surface preview, Listener listener) {
        mHandler.post(() -> openInternal(preview, listener));
    }

    private void openInternal(Surface preview, Listener listener) {
        closeInternal();
        mListener = listener;
        mPreview = preview;
        mClosed = false;
        String id = mManager != null ? frontCamera(mManager) : null;
        if (id == null) {
            listener.onCameraError();
            return;
        }
        try {
            Integer orientation = mManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.SENSOR_ORIENTATION);
            mRotation = orientation != null ? orientation : 270;
            Size size = streamSize(id);
            mReader = ImageReader.newInstance(size.getWidth(), size.getHeight(),
                    ImageFormat.YUV_420_888, 2);
            mReader.setOnImageAvailableListener(this::onImage, mHandler);
            mManager.openCamera(id, mExecutor, new CameraDevice.StateCallback() {
                @Override
                public void onOpened(CameraDevice device) {
                    if (mClosed) {
                        device.close();
                        return;
                    }
                    mDevice = device;
                    startSession();
                }

                @Override
                public void onDisconnected(CameraDevice device) {
                    device.close();
                    if (mDevice == device) mDevice = null;
                    fail();
                }

                @Override
                public void onError(CameraDevice device, int error) {
                    Log.w(TAG, "Camera error " + error);
                    device.close();
                    if (mDevice == device) mDevice = null;
                    fail();
                }
            });
        } catch (CameraAccessException | RuntimeException e) {
            Log.w(TAG, "Could not open the front camera", e);
            fail();
        }
    }

    private void startSession() {
        try {
            List<OutputConfiguration> outs = new ArrayList<>();
            outs.add(new OutputConfiguration(mReader.getSurface()));
            if (mPreview != null) outs.add(new OutputConfiguration(mPreview));
            SessionConfiguration config = new SessionConfiguration(
                    SessionConfiguration.SESSION_REGULAR, outs, mExecutor,
                    new CameraCaptureSession.StateCallback() {
                        @Override
                        public void onConfigured(CameraCaptureSession session) {
                            if (mClosed || mDevice == null) {
                                session.close();
                                return;
                            }
                            mSession = session;
                            try {
                                CaptureRequest.Builder b = mDevice.createCaptureRequest(
                                        mPreview != null ? CameraDevice.TEMPLATE_PREVIEW
                                                : CameraDevice.TEMPLATE_STILL_CAPTURE);
                                b.addTarget(mReader.getSurface());
                                if (mPreview != null) b.addTarget(mPreview);
                                b.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO);
                                b.set(CaptureRequest.CONTROL_AE_MODE,
                                        CaptureRequest.CONTROL_AE_MODE_ON);
                                session.setRepeatingRequest(b.build(), null, mHandler);
                            } catch (CameraAccessException | RuntimeException e) {
                                Log.w(TAG, "Could not start the stream", e);
                                fail();
                            }
                        }

                        @Override
                        public void onConfigureFailed(CameraCaptureSession session) {
                            fail();
                        }
                    });
            mDevice.createCaptureSession(config);
        } catch (CameraAccessException | RuntimeException e) {
            Log.w(TAG, "Could not configure the camera", e);
            fail();
        }
    }

    private void fail() {
        Listener l = mListener;
        boolean wasOpen = !mClosed;
        closeInternal();
        if (wasOpen && l != null) l.onCameraError();
    }

    void close() {
        mHandler.post(this::closeInternal);
    }

    private void closeInternal() {
        mClosed = true;
        if (mSession != null) {
            try {
                mSession.close();
            } catch (RuntimeException ignored) {
                // already gone
            }
            mSession = null;
        }
        if (mDevice != null) {
            mDevice.close();
            mDevice = null;
        }
        if (mReader != null) {
            mReader.close();
            mReader = null;
        }
        mListener = null;
    }

    // ------------------------------------------------------------------ frames
    private void onImage(ImageReader reader) {
        Image img;
        try {
            img = reader.acquireLatestImage();
        } catch (RuntimeException e) {
            return;
        }
        if (img == null) return;
        try {
            if (mClosed || mListener == null) return;
            Bitmap frame = toUpright(img);
            if (frame != null) mListener.onFrame(frame);
        } finally {
            img.close();
        }
    }

    /** YUV_420_888 -> ARGB at half size, rotated by the sensor orientation. */
    private Bitmap toUpright(Image img) {
        int w = img.getWidth();
        int h = img.getHeight();
        int hw = w / 2;
        int hh = h / 2;
        Image.Plane[] p = img.getPlanes();
        mY = copy(p[0].getBuffer(), mY);
        mU = copy(p[1].getBuffer(), mU);
        mV = copy(p[2].getBuffer(), mV);
        int yRow = p[0].getRowStride();
        int yPix = p[0].getPixelStride();
        int uvRow = p[1].getRowStride();
        int uvPix = p[1].getPixelStride();
        boolean swap = mRotation == 90 || mRotation == 270;
        int ow = swap ? hh : hw;
        int oh = swap ? hw : hh;
        if (mArgb == null || mArgb.length != ow * oh) mArgb = new int[ow * oh];
        if (mFrame == null || mFrame.getWidth() != ow || mFrame.getHeight() != oh) {
            mFrame = Bitmap.createBitmap(ow, oh, Bitmap.Config.ARGB_8888);
        }
        for (int y = 0; y < hh; y++) {
            int sy = y * 2;
            for (int x = 0; x < hw; x++) {
                int sx = x * 2;
                int yy = mY[sy * yRow + sx * yPix] & 0xFF;
                int uvi = (sy / 2) * uvRow + (sx / 2) * uvPix;
                int u = (uvi < mU.length ? mU[uvi] & 0xFF : 128) - 128;
                int v = (uvi < mV.length ? mV[uvi] & 0xFF : 128) - 128;
                int r = clamp(yy + ((91881 * v) >> 16));
                int g = clamp(yy - ((22554 * u + 46802 * v) >> 16));
                int b = clamp(yy + ((116130 * u) >> 16));
                int dx;
                int dy;
                switch (mRotation) {
                    case 90: dx = hh - 1 - y; dy = x; break;
                    case 180: dx = hw - 1 - x; dy = hh - 1 - y; break;
                    case 270: dx = y; dy = hw - 1 - x; break;
                    default: dx = x; dy = y; break;
                }
                mArgb[dy * ow + dx] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }
        mFrame.setPixels(mArgb, 0, ow, 0, 0, ow, oh);
        return mFrame;
    }

    private static byte[] copy(ByteBuffer b, byte[] reuse) {
        b.rewind();
        int n = b.remaining();
        byte[] out = reuse != null && reuse.length >= n ? reuse : new byte[n];
        b.get(out, 0, n);
        return out;
    }

    private static int clamp(int v) {
        return v < 0 ? 0 : (v > 255 ? 255 : v);
    }
}
