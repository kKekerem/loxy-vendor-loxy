/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.net.TetheredClient;
import android.net.TetheringManager;
import android.os.Handler;
import android.os.PowerManager;
import android.provider.Settings;
import android.service.notification.ZenModeConfig;
import android.text.TextUtils;
import android.util.Log;

import com.loxy.common.LoxyColors;
import com.loxy.parca.ParcaSembol;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * What the phone itself is doing, for the island (item 389). Two things stay on it for as long as they last and can be
 * ended there: the flashlight and internet sharing. The others are only said for a moment, when they are switched: a
 * mode (Do Not Disturb, sleep, ...), battery saver and airplane mode. All of it is read from the system. Main thread.
 */
final class IslandStates {
    private static final String TAG = "LoxyIslandStates";
    static final String TORCH = "torch";
    static final String HOTSPOT = "hotspot";
    /** The light was switched on by hand a moment ago: before the music (30), behind what an app counts down (40). */
    private static final int TORCH_PRIORITY = 35;
    private static final int HOTSPOT_PRIORITY = 25;
    /** With "flash for notifications" the light blinks: only one that stays on is the flashlight. */
    private static final long BLINK_MS = 700;

    interface Listener {
        /** One of the lasting things began, ended or changed. */
        void onStatesChanged();

        /** A state was switched: to be said for a moment. */
        void onSwitched(IslandController.Content what);
    }

    private final Context mContext;
    private final Handler mHandler;
    private final ContentResolver mResolver;
    private final IslandControls mControls;
    private final Listener mListener;
    private final NotificationManager mNotifications;
    private final PowerManager mPower;
    private TetheringManager mTethering;

    private boolean mTorch;
    private boolean mShared;
    private int mDevices;
    /** The name of the mode that is on, null: none. */
    private String mMode;
    private boolean mSaver;
    private boolean mAirplane;

    private final Runnable mLate = this::takeTorch;

    IslandStates(Context context, Handler main, IslandControls controls, Listener listener) {
        mContext = context;
        mHandler = main;
        mResolver = context.getContentResolver();
        mControls = controls;
        mListener = listener;
        mNotifications = context.getSystemService(NotificationManager.class);
        mPower = context.getSystemService(PowerManager.class);
    }

    void start() {
        mMode = mode();
        mSaver = saver();
        mAirplane = airplane();

        final ContentObserver modes = new ContentObserver(mHandler) {
            @Override
            public void onChange(boolean selfChange) {
                takeMode();
            }
        };
        mResolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ZEN_MODE), false, modes);
        // one mode giving way to another leaves ZEN_MODE as it is
        mResolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ZEN_MODE_CONFIG_ETAG), false, modes);

        final IntentFilter f = new IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
        f.addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED);
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                takeSwitches();
            }
        }, f, null, mHandler, Context.RECEIVER_EXPORTED);

        followSharing();
        followTorch();
    }

    // ------------------------------------------------------------------ the flashlight

    /** The controls have news: perhaps the light. */
    void followTorch() {
        if (mControls.torchOn() == mTorch) {
            mHandler.removeCallbacks(mLate);
        } else if (!mTorch && Settings.System.getInt(mResolver, Settings.System.CAMERA_FLASH_NOTIFICATION, 0) != 0) {
            if (!mHandler.hasCallbacks(mLate)) mHandler.postDelayed(mLate, BLINK_MS);
        } else {
            takeTorch();
        }
    }

    private void takeTorch() {
        mHandler.removeCallbacks(mLate);
        final boolean on = mControls.torchOn();
        if (on == mTorch) return;
        mTorch = on;
        mListener.onStatesChanged();
    }

    // ------------------------------------------------------------------ internet sharing

    private void followSharing() {
        mTethering = mContext.getSystemService(TetheringManager.class);
        if (mTethering == null) return;
        try {
            mTethering.registerTetheringEventCallback(mHandler::post, new TetheringManager.TetheringEventCallback() {
                @Override
                public void onTetheredInterfacesChanged(List<String> interfaces) {
                    share(!interfaces.isEmpty(), mDevices);
                }

                @Override
                public void onClientsChanged(Collection<TetheredClient> clients) {
                    share(mShared, clients.size());
                }
            });
        } catch (RuntimeException e) {
            Log.w(TAG, "Internet sharing cannot be followed", e);
        }
    }

    private void share(boolean on, int devices) {
        final boolean news = on != mShared || (on && devices != mDevices);
        mShared = on;
        mDevices = devices;
        if (news) mListener.onStatesChanged();
    }

    // ------------------------------------------------------------------ what is only said

    private void takeMode() {
        final String now = mode();
        if (Objects.equals(now, mMode)) return;
        final String was = mMode;
        mMode = now;
        say(ParcaSembol.AY, now != null ? now : was, now != null, LoxyColors.INDIGO);
    }

    private void takeSwitches() {
        final boolean saver = saver();
        if (saver != mSaver) {
            mSaver = saver;
            say(ParcaSembol.YAPRAK, mContext.getString(R.string.island_saver), saver, LoxyColors.YELLOW);
        }
        final boolean airplane = airplane();
        if (airplane != mAirplane) {
            mAirplane = airplane;
            say(ParcaSembol.UCAK, mContext.getString(R.string.island_airplane), airplane, LoxyColors.ORANGE);
        }
    }

    private void say(int sign, String name, boolean on, int[] color) {
        final IslandController.Content c = content(IslandController.KIND_STATE, sign, name, color);
        c.on = on;
        c.word = mContext.getString(on ? R.string.island_on : R.string.island_off);
        mListener.onSwitched(c);
    }

    /** The mode that is on by its own name, "Rahatsız etme" when it was switched on by hand; null: none is. */
    private String mode() {
        if (mNotifications == null) return null;
        try {
            final ZenModeConfig z = mNotifications.getZenModeConfig();
            if (z != null && !z.isManualActive()) {
                for (ZenModeConfig.ZenRule r : z.automaticRules.values()) {
                    if (r != null && r.isActive() && !TextUtils.isEmpty(r.name)) return r.name;
                }
            }
            final boolean on = z != null && z.isManualActive()
                    || mNotifications.getZenMode() != Settings.Global.ZEN_MODE_OFF;
            return on ? mContext.getString(R.string.island_dnd) : null;
        } catch (RuntimeException e) {
            Log.w(TAG, "Modes cannot be read", e);
            return null;
        }
    }

    private boolean saver() {
        return mPower != null && mPower.isPowerSaveMode();
    }

    private boolean airplane() {
        return Settings.Global.getInt(mResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0;
    }

    // ------------------------------------------------------------------ what lasts

    /** What is going on now, the more important first. */
    List<IslandController.Content> lasting() {
        final List<IslandController.Content> all = new ArrayList<>(2);
        if (mTorch) {
            final IslandController.Content c = content(IslandController.KIND_TORCH, ParcaSembol.FENER,
                    mContext.getString(R.string.island_flashlight), LoxyColors.YELLOW);
            c.id = TORCH;
            c.priority = TORCH_PRIORITY;
            c.word = mContext.getString(R.string.island_on);
            c.more = c.word;
            all.add(c);
        }
        if (mShared) {
            final IslandController.Content c = content(IslandController.KIND_HOTSPOT, ParcaSembol.ERISIM_NOKTASI,
                    mContext.getString(R.string.island_hotspot), LoxyColors.GREEN);
            c.id = HOTSPOT;
            c.priority = HOTSPOT_PRIORITY;
            c.word = mDevices > 0 ? Integer.toString(mDevices) : mContext.getString(R.string.island_on);
            c.more = mDevices > 0 ? mContext.getString(R.string.island_hotspot_devices, mDevices)
                    : mContext.getString(R.string.island_hotspot_nobody);
            all.add(c);
        }
        return all;
    }

    /** Ends what lasts; the island shows it when the system says so. */
    void end(String id) {
        try {
            if (TORCH.equals(id)) {
                if (mControls.torchOn()) mControls.toggleTorch();
            } else if (HOTSPOT.equals(id) && mTethering != null) {
                mTethering.stopAllTethering();
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to end " + id, e);
        }
    }

    private static IslandController.Content content(int kind, int sign, String name, int[] color) {
        final IslandController.Content c = new IslandController.Content();
        c.kind = kind;
        c.sign = sign;
        c.name = name;
        c.color = LoxyColors.pick(color, true);
        c.on = true;
        return c;
    }
}
