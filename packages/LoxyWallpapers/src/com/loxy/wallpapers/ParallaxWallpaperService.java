/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.wallpapers;

import android.app.WallpaperColors;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.service.wallpaper.WallpaperService;
import android.util.Log;
import android.view.Choreographer;
import android.view.SurfaceHolder;

import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Parallax wallpaper (iPhone "perspective"): tilting or shaking the phone moves the background
 * behind the glass while the subject (the Loxy pictures' depth layer) stays where it is (user
 * decision 10 Nov), on the home screen, the lock screen and AOD (dimmed there). The lock-screen
 * clock's depth mask matches the fixed subject. The background is zoomed just enough that its
 * edges never show.
 *
 * <p>Tilt comes from the game rotation vector (gyro + accelerometer, no compass jumps), relative
 * to a reference orientation that slowly follows the phone, so any way of holding it is "centre".
 * The offsets follow the tilt through a slightly underdamped spring. Frames are drawn only while
 * the springs move; sensors are registered only while the wallpaper is visible (screen off or
 * covered by an app = no sensor, no frames). Dark / light pairs follow the system theme.
 */
public class ParallaxWallpaperService extends WallpaperService {
    static final String PREF_SOURCE = "parallax_source";
    /**
     * What the lock-screen glass clock needs to match this wallpaper (LoxyClocks
     * LoxyGlassBackdrop): the picture and depth layer files ("" = a photo, no glass backdrop)
     * and the zoom over a centre crop. The subject stays put, so the clock's depth stays exact.
     */
    static final String KEY_PICTURE = "loxy_parallax_picture";
    static final String KEY_DEPTH = "loxy_parallax_depth";
    static final String KEY_ZOOM = "loxy_parallax_zoom";
    private static final ExecutorService sLoader = Executors.newSingleThreadExecutor();

    private final ArrayList<ParallaxEngine> mEngines = new ArrayList<>();

    @Override
    public Engine onCreateEngine() {
        return new ParallaxEngine();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        for (ParallaxEngine e : new ArrayList<>(mEngines)) e.onThemeMaybeChanged();
    }

    private boolean isDark() {
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    private final class ParallaxEngine extends Engine implements SensorEventListener,
            Choreographer.FrameCallback, SharedPreferences.OnSharedPreferenceChangeListener {
        /** Tilt (rad) that moves a layer by its full range. */
        private static final float MAX_ANGLE = 0.30f;
        /** Background range (dp): the deepest layer moves most, like a scene behind glass. */
        private static final float BACK_RANGE_DP = 26f;
        /** Subject range (dp): 0, the subject stays put and only the background moves. */
        private static final float FRONT_RANGE_DP = 0f;
        /** Shake: linear acceleration (m/s^2) to spring velocity (range units per second). */
        private static final float SHAKE_GAIN = 0.35f;
        /** Accelerations below this (m/s^2) are hand tremor, not a shake. */
        private static final float SHAKE_MIN = 1.2f;
        private static final float SHAKE_MAX_VELOCITY = 6f;
        /** AOD: the picture dimmed under a black veil (subject and depth stay visible). */
        private static final float AMBIENT_VEIL = 0.55f;
        /** Seconds for the reference orientation to catch up with how the phone is held. */
        private static final float RECENTER_SECONDS = 1.6f;
        /** Soft, slightly underdamped follow (a small overshoot when the tilt stops). */
        private static final float STIFFNESS = 130f;
        private static final float DAMPING = 0.72f;

        private final Handler mMain = new Handler(Looper.getMainLooper());
        private final Paint mPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Matrix mMatrix = new Matrix();
        private final float[] mQuat = new float[4];
        private final float[] mRef = new float[4];
        private final float[] mRel = new float[4];
        private SensorManager mSensors;
        private Sensor mSensor;
        private Sensor mShakeSensor;
        private boolean mAmbient;
        private final Paint mVeil = new Paint();
        private boolean mHasRef;
        private long mLastSensorNanos;

        private ParallaxLayers mLayers;
        private String mSource;
        private boolean mDark;
        private int mLoadGeneration;
        private int mWidth;
        private int mHeight;
        private float mCoverScale = 1f;
        private float mBackRange;
        private float mFrontRange;
        private boolean mVisible;
        private boolean mFramePosted;
        private long mLastFrameNanos;

        // Spring state: x / y offsets in -1..1 units of each layer's range.
        private float mTargetX;
        private float mTargetY;
        private float mX;
        private float mY;
        private float mVx;
        private float mVy;

        @Override
        public void onCreate(SurfaceHolder holder) {
            super.onCreate(holder);
            mEngines.add(this);
            mSensors = getSystemService(SensorManager.class);
            if (mSensors != null) {
                mSensor = mSensors.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR);
                if (mSensor == null) mSensor = mSensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
                mShakeSensor = mSensors.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION);
            }
            mVeil.setColor(Color.BLACK);
            float density = getResources().getDisplayMetrics().density;
            mBackRange = BACK_RANGE_DP * density;
            mFrontRange = FRONT_RANGE_DP * density;
            mDark = isDark();
            mSource = prefs().getString(PREF_SOURCE, ParallaxLayers.DEFAULT_SOURCE);
            prefs().registerOnSharedPreferenceChangeListener(this);
        }

        private SharedPreferences prefs() {
            return GalleryActivity.Prefs.get(ParallaxWallpaperService.this);
        }

        @Override
        public void onDestroy() {
            mEngines.remove(this);
            prefs().unregisterOnSharedPreferenceChangeListener(this);
            stopSensor();
            Choreographer.getInstance().removeFrameCallback(this);
            mFramePosted = false;
            mLoadGeneration++;
            if (mLayers != null) {
                mLayers.recycle();
                mLayers = null;
            }
            super.onDestroy();
        }

        @Override
        public boolean shouldZoomOutWallpaper() {
            // The system scales the surface on app open / overview, as for ImageWallpaper.
            return true;
        }

        @Override
        public void onSharedPreferenceChanged(SharedPreferences p, String key) {
            if (!PREF_SOURCE.equals(key)) return;
            String source = p.getString(PREF_SOURCE, ParallaxLayers.DEFAULT_SOURCE);
            if (source.equals(mSource)) return;
            mSource = source;
            load();
        }

        void onThemeMaybeChanged() {
            boolean dark = isDark();
            if (dark == mDark) return;
            mDark = dark;
            load();
        }

        @Override
        public void onSurfaceChanged(SurfaceHolder holder, int format, int width, int height) {
            super.onSurfaceChanged(holder, format, width, height);
            boolean grew = width > mWidth || height > mHeight;
            mWidth = width;
            mHeight = height;
            if (mLayers == null || grew) {
                load();
            } else {
                layout();
                draw();
            }
        }

        @Override
        public void onSurfaceRedrawNeeded(SurfaceHolder holder) {
            draw();
        }

        @Override
        public void onVisibilityChanged(boolean visible) {
            mVisible = visible;
            if (visible) {
                startSensor();
                draw();
            } else {
                stopSensor();
                Choreographer.getInstance().removeFrameCallback(this);
                mFramePosted = false;
            }
        }

        @Override
        public void onAmbientModeChanged(boolean inAmbientMode, long animationDuration) {
            if (inAmbientMode == mAmbient) return;
            mAmbient = inAmbientMode;
            if (mVisible) {
                // Same motion in AOD at a calmer sensor rate.
                stopSensor();
                startSensor();
            }
            draw();
        }

        @Override
        public WallpaperColors onComputeColors() {
            ParallaxLayers l = mLayers;
            return l != null ? WallpaperColors.fromBitmap(l.colors) : null;
        }

        // ------------------------------------------------------------------ loading
        private void load() {
            if (mWidth <= 0 || mHeight <= 0) return;
            final int generation = ++mLoadGeneration;
            final String source = mSource;
            final boolean dark = mDark;
            // Decode no smaller than the zoomed surface.
            final int minW = Math.round(mWidth + 2 * mBackRange);
            final int minH = Math.round(mHeight + 2 * mBackRange);
            sLoader.execute(() -> {
                ParallaxLayers layers = ParallaxLayers.load(ParallaxWallpaperService.this,
                        source, dark, minW, minH);
                if (layers == null && !ParallaxLayers.DEFAULT_SOURCE.equals(source)) {
                    // The picked photo is gone (deleted, permission revoked): the Loxy default.
                    layers = ParallaxLayers.load(ParallaxWallpaperService.this,
                            ParallaxLayers.DEFAULT_SOURCE, dark, minW, minH);
                }
                final ParallaxLayers loaded = layers;
                mMain.post(() -> {
                    if (generation != mLoadGeneration) {
                        if (loaded != null) loaded.recycle();
                        return;
                    }
                    ParallaxLayers old = mLayers;
                    mLayers = loaded;
                    layout();
                    publish();
                    draw();
                    if (old != null) old.recycle();
                    notifyColorsChanged();
                });
            });
        }

        private void layout() {
            ParallaxLayers l = mLayers;
            if (l == null || mWidth <= 0) return;
            float bw = l.back.getWidth();
            float bh = l.back.getHeight();
            // Cover the surface plus the background's travel on every side.
            mCoverScale = Math.max((mWidth + 2 * mBackRange) / bw, (mHeight + 2 * mBackRange) / bh);
        }

        /** Tells the lock-screen clock which picture is shown and how it is scaled. */
        private void publish() {
            ParallaxLayers l = mLayers;
            if (isPreview() || l == null || mWidth <= 0) return;
            float plain = Math.max(mWidth / (float) l.back.getWidth(),
                    mHeight / (float) l.back.getHeight());
            try {
                android.content.ContentResolver cr = getContentResolver();
                Settings.Secure.putString(cr, KEY_PICTURE,
                        l.pictureFile != null ? l.pictureFile.getPath() : "");
                Settings.Secure.putString(cr, KEY_DEPTH,
                        l.depthFile != null ? l.depthFile.getPath() : "");
                Settings.Secure.putFloat(cr, KEY_ZOOM, mCoverScale / plain);
            } catch (SecurityException e) {
                Log.w("LoxyParallax", "Cannot tell the clock about the picture", e);
            }
        }

        // ------------------------------------------------------------------ sensor
        private void startSensor() {
            if (mSensor == null || mSensors == null) return;
            mHasRef = false;
            mLastSensorNanos = 0;
            int rate = mAmbient ? SensorManager.SENSOR_DELAY_UI : SensorManager.SENSOR_DELAY_GAME;
            mSensors.registerListener(this, mSensor, rate, mMain);
            if (mShakeSensor != null) mSensors.registerListener(this, mShakeSensor, rate, mMain);
        }

        private void stopSensor() {
            if (mSensors != null) mSensors.unregisterListener(this);
        }

        @Override
        public void onSensorChanged(SensorEvent event) {
            if (event.sensor.getType() == Sensor.TYPE_LINEAR_ACCELERATION) {
                onShake(event.values[0], event.values[1]);
                return;
            }
            SensorManager.getQuaternionFromVector(mQuat, event.values); // w, x, y, z
            if (!mHasRef) {
                System.arraycopy(mQuat, 0, mRef, 0, 4);
                mHasRef = true;
                mLastSensorNanos = event.timestamp;
                return;
            }
            float dt = Math.max(0f, Math.min(0.1f, (event.timestamp - mLastSensorNanos) / 1e9f));
            mLastSensorNanos = event.timestamp;
            // The reference slowly follows the phone (normalised lerp, same hemisphere).
            float dot = mRef[0] * mQuat[0] + mRef[1] * mQuat[1] + mRef[2] * mQuat[2]
                    + mRef[3] * mQuat[3];
            float sign = dot < 0f ? -1f : 1f;
            float k = 1f - (float) Math.exp(-dt / RECENTER_SECONDS);
            float len = 0f;
            for (int i = 0; i < 4; i++) {
                mRef[i] += (sign * mQuat[i] - mRef[i]) * k;
                len += mRef[i] * mRef[i];
            }
            len = (float) Math.sqrt(len);
            if (len > 0f) for (int i = 0; i < 4; i++) mRef[i] /= len;
            // Relative rotation conj(ref) * q, in the phone's own axes.
            multiplyConjugate(mRef, mQuat, mRel);
            float s = mRel[0] < 0f ? -2f : 2f; // small-angle rotation vector = 2 * (x, y, z)
            float rx = mRel[1] * s; // about the screen's horizontal axis: up / down
            float ry = mRel[2] * s; // about the screen's vertical axis: left / right
            // A scene behind the glass shifts with the rotation (+y rotation moves it right,
            // +x rotation moves it down on screen); soft saturation at the edge of the range.
            float tx = soft(ry / MAX_ANGLE);
            float ty = soft(rx / MAX_ANGLE);
            if (Math.abs(tx - mTargetX) * mBackRange > 0.2f
                    || Math.abs(ty - mTargetY) * mBackRange > 0.2f) {
                mTargetX = tx;
                mTargetY = ty;
                postFrame();
            }
        }

        /**
         * A shake pushes the background against the hand's motion (inertia), then the spring
         * brings it back to the tilt position with a small overshoot.
         */
        private void onShake(float ax, float ay) {
            float mag = (float) Math.hypot(ax, ay);
            if (mag < SHAKE_MIN) return;
            float k = SHAKE_GAIN * (mag - SHAKE_MIN) / mag;
            // Device x is screen right; device y is screen up, screen y grows down.
            mVx = clampVelocity(mVx - ax * k);
            mVy = clampVelocity(mVy + ay * k);
            postFrame();
        }

        private float clampVelocity(float v) {
            return Math.max(-SHAKE_MAX_VELOCITY, Math.min(SHAKE_MAX_VELOCITY, v));
        }

        private float soft(float v) {
            return (float) Math.tanh(v);
        }

        /** out = conj(a) * b for quaternions stored as (w, x, y, z). */
        private void multiplyConjugate(float[] a, float[] b, float[] out) {
            float aw = a[0];
            float ax = -a[1];
            float ay = -a[2];
            float az = -a[3];
            out[0] = aw * b[0] - ax * b[1] - ay * b[2] - az * b[3];
            out[1] = aw * b[1] + ax * b[0] + ay * b[3] - az * b[2];
            out[2] = aw * b[2] - ax * b[3] + ay * b[0] + az * b[1];
            out[3] = aw * b[3] + ax * b[2] - ay * b[1] + az * b[0];
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {}

        // ------------------------------------------------------------------ frames
        private void postFrame() {
            if (mFramePosted || !mVisible) return;
            mFramePosted = true;
            mLastFrameNanos = 0;
            Choreographer.getInstance().postFrameCallback(this);
        }

        @Override
        public void doFrame(long now) {
            mFramePosted = false;
            if (!mVisible) return;
            float dt = mLastFrameNanos == 0 ? 1f / 60f
                    : Math.min(1f / 30f, (now - mLastFrameNanos) / 1e9f);
            mLastFrameNanos = now;
            float c = 2f * DAMPING * (float) Math.sqrt(STIFFNESS);
            float h = dt / 4f;
            for (int i = 0; i < 4; i++) {
                mVx += (-STIFFNESS * (mX - mTargetX) - c * mVx) * h;
                mVy += (-STIFFNESS * (mY - mTargetY) - c * mVy) * h;
                mX += mVx * h;
                mY += mVy * h;
            }
            boolean settled = Math.abs(mX - mTargetX) * mBackRange < 0.1f
                    && Math.abs(mY - mTargetY) * mBackRange < 0.1f
                    && Math.abs(mVx) * mBackRange < 2f && Math.abs(mVy) * mBackRange < 2f;
            if (settled) {
                mX = mTargetX;
                mY = mTargetY;
                mVx = 0f;
                mVy = 0f;
            }
            draw();
            if (!settled) {
                mFramePosted = true;
                Choreographer.getInstance().postFrameCallback(this);
            }
        }

        private void draw() {
            if (mWidth <= 0 || mHeight <= 0) return;
            SurfaceHolder holder = getSurfaceHolder();
            Canvas c = null;
            try {
                c = holder.lockHardwareCanvas();
                if (c == null) return;
                ParallaxLayers l = mLayers;
                if (l == null) {
                    c.drawColor(Color.BLACK);
                    return;
                }
                drawLayer(c, l.back, mX * mBackRange, mY * mBackRange);
                if (l.front != null) {
                    drawLayer(c, l.front, mX * mFrontRange, mY * mFrontRange);
                }
                if (mAmbient) {
                    mVeil.setAlpha(Math.round(255 * AMBIENT_VEIL));
                    c.drawPaint(mVeil);
                }
            } catch (IllegalStateException | IllegalArgumentException e) {
                // surface went away while drawing
            } finally {
                if (c != null) {
                    try {
                        holder.unlockCanvasAndPost(c);
                    } catch (IllegalStateException ignored) {
                        // surface released
                    }
                }
            }
        }

        private void drawLayer(Canvas c, android.graphics.Bitmap b, float dx, float dy) {
            float w = b.getWidth() * mCoverScale;
            float h = b.getHeight() * mCoverScale;
            mMatrix.setScale(mCoverScale, mCoverScale);
            mMatrix.postTranslate((mWidth - w) / 2f + dx, (mHeight - h) / 2f + dy);
            c.drawBitmap(b, mMatrix, mPaint);
        }
    }
}
