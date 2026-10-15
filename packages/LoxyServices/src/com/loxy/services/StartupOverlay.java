/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.os.Handler;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.loxy.common.LoxyKeys;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySprings;

/**
 * Boot flow "stable" (default): after the first PIN entry the user sees a calm
 * "Telefon başlatılıyor…" screen until the system has finished starting, then
 * the home screen appears without stutter. "instant" skips it.
 */
final class StartupOverlay {
    private static final long MAX_SHOW_MS = 8000;
    private static final long AFTER_BOOT_MS = 900;

    private final Context mContext;
    private final Handler mHandler;
    private boolean mBootCompleted;
    private boolean mShownOnce;
    private LinearLayout mView;
    private LoxySpringValue mAlpha;

    StartupOverlay(Context context, Handler mainHandler) {
        mContext = context;
        mHandler = mainHandler;
    }

    void start() {
        IntentFilter f = new IntentFilter(Intent.ACTION_USER_UNLOCKED);
        f.addAction(Intent.ACTION_BOOT_COMPLETED);
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                if (Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())) {
                    mBootCompleted = true;
                    mHandler.postDelayed(StartupOverlay.this::hide, AFTER_BOOT_MS);
                } else {
                    maybeShow();
                }
            }
        }, f, null, mHandler, Context.RECEIVER_EXPORTED);
    }

    private void maybeShow() {
        if (mShownOnce || mBootCompleted) return;
        String flow = LoxyKeys.getString(mContext.getContentResolver(), LoxyKeys.BOOT_FLOW, "stable");
        if (!"stable".equals(flow)) return;
        mShownOnce = true;
        float d = mContext.getResources().getDisplayMetrics().density;
        mView = new LinearLayout(mContext);
        mView.setOrientation(LinearLayout.VERTICAL);
        mView.setGravity(Gravity.CENTER);
        mView.setBackgroundColor(Color.BLACK);
        ImageView logo = new ImageView(mContext);
        logo.setImageResource(R.drawable.loxy_crystal);
        mView.addView(logo, new LinearLayout.LayoutParams(Math.round(64 * d), Math.round(120 * d)));
        TextView t = new TextView(mContext);
        t.setText(R.string.starting_phone);
        t.setTextColor(0xFFE6E7EB);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        t.setTypeface(Typeface.create(Typeface.DEFAULT, 500, false));
        t.setPadding(0, Math.round(28 * d), 0, 0);
        mView.addView(t);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        lp.setFitInsetsTypes(0);
        lp.setTitle("LoxyStartup");
        try {
            mContext.getSystemService(WindowManager.class).addView(mView, lp);
        } catch (RuntimeException e) {
            mView = null;
            return;
        }
        // Breathing logo while services start (spring pulse, no durations).
        mAlpha = new LoxySpringValue(1f, new float[] {40f, 0.9f}, (v, vel, done) -> {
            if (mView != null) mView.setAlpha(v);
            if (done && mView != null && v <= 0.01f) remove();
        });
        LoxySpringValue pulse = new LoxySpringValue(1f, new float[] {30f, 0.3f}, (v, vel, done) -> {
            logo.setScaleX(v);
            logo.setScaleY(v);
        });
        pulse.kick(0.6f);
        mHandler.postDelayed(this::hide, MAX_SHOW_MS);
    }

    private void hide() {
        if (mView == null || mAlpha == null) return;
        mAlpha.animateTo(0f);
    }

    private void remove() {
        if (mView == null) return;
        try {
            mContext.getSystemService(WindowManager.class).removeView(mView);
        } catch (RuntimeException ignored) {
            // already gone
        }
        mView = null;
    }
}
