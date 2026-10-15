/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.UserHandle;
import android.view.DisplayCutout;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;

import com.loxy.common.LoxyKeys;
import com.loxy.common.LoxyMaterial;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySprings;
import com.loxy.common.LoxySquircle;

import java.util.List;

/**
 * Loxy live capsule. Modes (Settings > Loxy UI > Live capsule):
 *  auto   - by hardware: punch-hole camera -> island around it; wide notch ->
 *           "wings" on both sides (iPhone 13 style); no cutout -> software pill
 *  island / notch / pill - forced shape at the top, nowbar - bottom centre
 *  off    - hidden
 * Shows the playing media (tap: expand with controls) and charging (⚡ %).
 * Motion is spring-driven and interruptible.
 */
final class IslandController {
    private final Context mContext;
    private final Handler mHandler;
    private final ContentResolver mResolver;
    private final WindowManager mWm;
    private IslandView mView;
    private WindowManager.LayoutParams mLp;
    private MediaController mMedia;
    private String mMode = "auto";
    private String mChargeText;

    private final MediaController.Callback mMediaCallback = new MediaController.Callback() {
        @Override
        public void onPlaybackStateChanged(PlaybackState state) {
            update();
        }

        @Override
        public void onMetadataChanged(MediaMetadata metadata) {
            update();
        }

        @Override
        public void onSessionDestroyed() {
            pickController(null);
        }
    };

    IslandController(Context context, Handler mainHandler) {
        mContext = context;
        mHandler = mainHandler;
        mResolver = context.getContentResolver();
        mWm = context.getSystemService(WindowManager.class);
    }

    void start() {
        mResolver.registerContentObserver(LoxyKeys.uri(LoxyKeys.ISLAND_MODE), false,
                new ContentObserver(mHandler) {
                    @Override
                    public void onChange(boolean selfChange) {
                        rebuild();
                    }
                }, UserHandle.USER_ALL);
        MediaSessionManager msm = mContext.getSystemService(MediaSessionManager.class);
        try {
            msm.addOnActiveSessionsChangedListener(this::pickController,
                    null, mHandler);
            pickController(msm.getActiveSessions(null));
        } catch (SecurityException e) {
            // MEDIA_CONTENT_CONTROL missing: island still shows charging.
        }
        IntentFilter f = new IntentFilter(Intent.ACTION_POWER_CONNECTED);
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                Intent b = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                int level = b == null ? 0 : b.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100
                        / Math.max(1, b.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
                mChargeText = "⚡ %" + level;
                update();
                mHandler.postDelayed(() -> {
                    mChargeText = null;
                    update();
                }, 2600);
            }
        }, f, null, mHandler, Context.RECEIVER_EXPORTED);
        rebuild();
    }

    private void pickController(List<MediaController> controllers) {
        if (mMedia != null) mMedia.unregisterCallback(mMediaCallback);
        mMedia = null;
        if (controllers != null) {
            for (MediaController c : controllers) {
                PlaybackState s = c.getPlaybackState();
                if (mMedia == null || (s != null && s.getState() == PlaybackState.STATE_PLAYING)) {
                    mMedia = c;
                }
            }
        }
        if (mMedia != null) mMedia.registerCallback(mMediaCallback, mHandler);
        update();
    }

    private void rebuild() {
        mMode = LoxyKeys.getString(mResolver, LoxyKeys.ISLAND_MODE, "auto");
        if (mView != null) {
            try {
                mWm.removeView(mView);
            } catch (RuntimeException ignored) {
                // not attached
            }
            mView = null;
        }
        if ("off".equals(mMode)) return;
        mView = new IslandView(mContext);
        mLp = new WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        mLp.gravity = "nowbar".equals(mMode) ? Gravity.BOTTOM : Gravity.TOP;
        mLp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        mLp.setFitInsetsTypes(0);
        mLp.setTitle("LoxyIsland");
        try {
            mWm.addView(mView, mLp);
        } catch (RuntimeException e) {
            mView = null;
            return;
        }
        update();
    }

    private void update() {
        if (mView == null) return;
        String title = null, artist = null;
        Bitmap art = null;
        boolean playing = false;
        if (mMedia != null) {
            MediaMetadata md = mMedia.getMetadata();
            PlaybackState st = mMedia.getPlaybackState();
            playing = st != null && st.getState() == PlaybackState.STATE_PLAYING;
            if (md != null) {
                title = md.getString(MediaMetadata.METADATA_KEY_TITLE);
                artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST);
                art = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
                if (art == null) art = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
            }
        }
        boolean hasMedia = mMedia != null && title != null && (playing
                || (mMedia.getPlaybackState() != null
                && mMedia.getPlaybackState().getState() == PlaybackState.STATE_PAUSED));
        mView.setContent(hasMedia ? title : null, artist, art, playing, mChargeText);
    }

    private void transport(int action) {
        if (mMedia == null) return;
        MediaController.TransportControls t = mMedia.getTransportControls();
        switch (action) {
            case 0: t.skipToPrevious(); break;
            case 1:
                PlaybackState s = mMedia.getPlaybackState();
                if (s != null && s.getState() == PlaybackState.STATE_PLAYING) t.pause(); else t.play();
                break;
            default: t.skipToNext(); break;
        }
    }

    /** The capsule itself: geometry from the display cutout, spring morphing. */
    private final class IslandView extends View {
        private final float d = getResources().getDisplayMetrics().density;
        private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mText = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mArtPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Path mPath = new Path();
        private final RectF mRect = new RectF();
        private final LoxySpringValue mWidth;
        private final LoxySpringValue mHeight;
        private String mTitle, mArtist, mCharge;
        private Bitmap mArt;
        private boolean mPlaying;
        private boolean mExpanded;
        private Rect mCutout;

        IslandView(Context c) {
            super(c);
            mWidth = new LoxySpringValue(0f, LoxySprings.ISLAND, (v, vel, done) -> invalidate());
            mHeight = new LoxySpringValue(0f, LoxySprings.ISLAND, (v, vel, done) -> {
                requestLayout();
                invalidate();
            });
            mText.setColor(Color.WHITE);
            mText.setTypeface(Typeface.create(Typeface.DEFAULT, 600, false));
        }

        // Only the capsule itself is touchable; everything else (status bar,
        // shade pull-down, apps) receives touches normally.
        private final android.view.ViewTreeObserver.OnComputeInternalInsetsListener mInsets =
                info -> {
                    info.setTouchableInsets(android.view.ViewTreeObserver.InternalInsetsInfo
                            .TOUCHABLE_INSETS_REGION);
                    if (hasContent() && mRect.width() > 2) {
                        info.touchableRegion.set(Math.round(mRect.left), Math.round(mRect.top),
                                Math.round(mRect.right), Math.round(mRect.bottom));
                    } else {
                        info.touchableRegion.setEmpty();
                    }
                };

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            getViewTreeObserver().addOnComputeInternalInsetsListener(mInsets);
        }

        @Override
        protected void onDetachedFromWindow() {
            getViewTreeObserver().removeOnComputeInternalInsetsListener(mInsets);
            super.onDetachedFromWindow();
        }

        void setContent(String title, String artist, Bitmap art, boolean playing, String charge) {
            mTitle = title;
            mArtist = artist;
            mArt = art;
            mPlaying = playing;
            mCharge = charge;
            if (mTitle == null && mCharge == null) mExpanded = false;
            retarget();
        }

        private boolean hasContent() {
            return mTitle != null || mCharge != null;
        }

        private String shape() {
            if (!"auto".equals(mMode)) return mMode;
            if (mCutout == null || mCutout.isEmpty()) return "pill";
            float w = getResources().getDisplayMetrics().widthPixels;
            return mCutout.width() > w * 0.25f ? "notch" : "island";
        }

        private void retarget() {
            float baseW, baseH;
            String s = shape();
            if (mCutout != null && !mCutout.isEmpty() && ("island".equals(s) || "notch".equals(s))) {
                baseW = mCutout.width() + 12 * d;
                baseH = Math.max(mCutout.height(), 30 * d);
            } else {
                baseW = 0;
                baseH = 30 * d;
            }
            float w, h;
            if (!hasContent()) {
                // Idle: island hugs the camera; pill / now bar disappear.
                w = "island".equals(s) ? baseW : 0;
                h = "island".equals(s) ? baseH : 0;
            } else if (mExpanded && mTitle != null) {
                w = getResources().getDisplayMetrics().widthPixels - 24 * d;
                h = 150 * d;
            } else {
                w = Math.max(baseW + 150 * d, 200 * d);
                h = Math.max(baseH, 34 * d);
            }
            mWidth.animateTo(w);
            mHeight.animateTo(h);
        }

        @Override
        public WindowInsets onApplyWindowInsets(WindowInsets insets) {
            DisplayCutout dc = insets.getDisplayCutout();
            mCutout = dc == null ? null : dc.getBoundingRectTop();
            retarget();
            return insets;
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int top = "nowbar".equals(mMode) ? 0 : Math.round(6 * d);
            int bottom = "nowbar".equals(mMode) ? Math.round(64 * d) : 0;
            setMeasuredDimension(MeasureSpec.getSize(wSpec),
                    Math.round(Math.max(1f, mHeight.value())) + top + bottom);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = mWidth.value(), h = mHeight.value();
            if (w < 2 || h < 2) return;
            float top = "nowbar".equals(mMode) ? 0 : 6 * d;
            float cx = getWidth() / 2f;
            if (mCutout != null && !mCutout.isEmpty() && !"pill".equals(shape())
                    && !"nowbar".equals(mMode)) {
                cx = mCutout.exactCenterX();
                top = mCutout.top;
            }
            mRect.set(cx - w / 2, top, cx + w / 2, top + h);
            ContentResolver cr = getContext().getContentResolver();
            LoxyMaterial.Spec spec = LoxyMaterial.resolve(cr, LoxyMaterial.ISLAND, d);
            mFill.setColor(spec.material == LoxyMaterial.OPAQUE ? Color.BLACK
                    : Color.argb(Math.max(140, spec.fillAlpha), 12, 12, 14));
            mPath.reset();
            LoxySquircle.addRect(mPath, mRect, Math.min(h / 2, 32 * d), LoxySquircle.N_ICON);
            c.drawPath(mPath, mFill);
            if (w < 120 * d) return; // content appears once the capsule is wide enough
            c.save();
            c.clipPath(mPath);
            float pad = 10 * d;
            if (mCharge != null && mTitle == null) {
                mText.setTextSize(14 * d);
                mText.setColor(0xFF30D158);
                c.drawText(mCharge, mRect.left + pad * 1.6f, mRect.centerY() + 5 * d, mText);
            } else if (mTitle != null) {
                float artSize = mExpanded ? 64 * d : Math.min(h - 8 * d, 26 * d);
                RectF artR = new RectF(mRect.left + pad, mRect.top + (mExpanded ? pad
                        : (h - artSize) / 2), mRect.left + pad + artSize,
                        mRect.top + (mExpanded ? pad : (h - artSize) / 2) + artSize);
                if (mArt != null) {
                    c.save();
                    Path ap = LoxySquircle.rect(artR, artSize * 0.25f, LoxySquircle.N_ICON);
                    c.clipPath(ap);
                    c.drawBitmap(mArt, null, artR, mArtPaint);
                    c.restore();
                }
                mText.setColor(Color.WHITE);
                mText.setTextSize((mExpanded ? 16 : 13) * d);
                float tx = artR.right + pad;
                float ty = mExpanded ? artR.top + 22 * d : mRect.centerY() + 4.5f * d;
                c.drawText(ellipsize(mTitle, mRect.right - tx - pad), tx, ty, mText);
                if (mExpanded) {
                    mText.setTextSize(13 * d);
                    mText.setColor(0xFFAEAEB2);
                    if (mArtist != null) c.drawText(ellipsize(mArtist, mRect.right - tx - pad), tx,
                            ty + 20 * d, mText);
                    mText.setColor(Color.WHITE);
                    mText.setTextSize(26 * d);
                    String[] ctl = {"⏮", mPlaying ? "⏸" : "▶", "⏭"};
                    for (int i = 0; i < 3; i++) {
                        float bx = mRect.left + mRect.width() * (0.3f + i * 0.2f);
                        c.drawText(ctl[i], bx - 12 * d, mRect.bottom - 22 * d, mText);
                    }
                } else {
                    // Tiny equaliser when playing.
                    mFill.setColor(0xFF30D158);
                    for (int i = 0; i < 3; i++) {
                        float bh = (mPlaying ? (6 + (i * 5) % 9) : 3) * d;
                        c.drawRect(mRect.right - pad - (3 - i) * 5 * d, mRect.centerY() - bh / 2,
                                mRect.right - pad - (3 - i) * 5 * d + 3 * d, mRect.centerY() + bh / 2,
                                mFill);
                    }
                }
            }
            c.restore();
        }

        private String ellipsize(String s, float maxW) {
            if (s == null) return "";
            if (mText.measureText(s) <= maxW) return s;
            int n = mText.breakText(s, true, Math.max(0, maxW - mText.measureText("…")), null);
            return s.substring(0, Math.max(0, n)) + "…";
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (!mRect.contains(e.getX(), e.getY())) return false;
            if (e.getActionMasked() != MotionEvent.ACTION_UP) return true;
            if (mExpanded && mTitle != null && e.getY() > mRect.bottom - 56 * d) {
                float rel = (e.getX() - mRect.left) / mRect.width();
                transport(rel < 0.4f ? 0 : rel < 0.6f ? 1 : 2);
            } else if (mTitle != null) {
                mExpanded = !mExpanded;
                retarget();
            }
            return true;
        }
    }
}
