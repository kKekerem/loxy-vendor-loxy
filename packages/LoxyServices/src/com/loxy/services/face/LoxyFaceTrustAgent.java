/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services.face;

import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.service.trust.TrustAgentService;
import android.util.Log;

/**
 * Loxy 2D face unlock, as a trust agent ("Trusted Face" of the old Smart Lock, on the Active
 * Unlock rules of TrustManagerService):
 * <ol>
 *   <li>after every unlock by the user (PIN / pattern / password / fingerprint) the agent grants
 *       renewable trust ({@code FLAG_GRANT_TRUST_TEMPORARY_AND_RENEWABLE}); when the screen goes
 *       off the system turns that into "trustable";</li>
 *   <li>when the lock screen is shown with the screen on (screen on, wake, swipe up / unlock
 *       intent) the front camera looks for the enrolled face; a match renews the trust, which
 *       unlocks the phone (and with {@link FaceStore#KEY_BYPASS} dismisses the lock screen).</li>
 * </ol>
 * The system's own limits stay: after 8 h idle / 24 h, after a restart or a lockdown the
 * PIN / pattern / password is needed again. A photo of the user can unlock it (no depth camera);
 * Settings says so before it can be turned on.
 */
public class LoxyFaceTrustAgent extends TrustAgentService {
    private static final String TAG = "LoxyFaceTrust";
    private static final String MESSAGE = "Yüzünüzle açıldı";

    private final Handler mMain = new Handler(Looper.getMainLooper());
    private FaceMatcher mMatcher;
    private boolean mLocked;

    private final BroadcastReceiver mScreen = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_ON.equals(intent.getAction())) {
                tryUnlock("screen on");
            } else if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                stopMatching();
            }
        }
    };

    private final ContentObserver mSettings = new ContentObserver(mMain) {
        @Override
        public void onChange(boolean selfChange) {
            updateManaging();
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        mMatcher = new FaceMatcher(this);
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        registerReceiver(mScreen, f, Context.RECEIVER_NOT_EXPORTED);
        for (String k : new String[] {FaceStore.KEY_ENABLED, FaceStore.KEY_ENROLLED}) {
            getContentResolver().registerContentObserver(Settings.Secure.getUriFor(k), false,
                    mSettings);
        }
        KeyguardManager km = getSystemService(KeyguardManager.class);
        mLocked = km != null && km.isDeviceLocked();
        updateManaging();
    }

    @Override
    public void onDestroy() {
        stopMatching();
        try {
            unregisterReceiver(mScreen);
        } catch (IllegalArgumentException ignored) {
            // not registered
        }
        getContentResolver().unregisterContentObserver(mSettings);
        super.onDestroy();
    }

    private boolean enabled() {
        return FaceStore.enabled(getContentResolver()) && FaceEngine.available();
    }

    private void updateManaging() {
        boolean on = enabled();
        setManagingTrust(on);
        if (!on) {
            stopMatching();
            revokeTrust();
        } else if (!mLocked) {
            grantRenewable(); // turned on while unlocked: ready for the next lock
        }
    }

    /** Renewable trust while the user is in: becomes "trustable" when the screen goes off. */
    private void grantRenewable() {
        try {
            grantTrust("", 0, FLAG_GRANT_TRUST_TEMPORARY_AND_RENEWABLE);
        } catch (IllegalStateException e) {
            Log.w(TAG, "grantTrust failed", e);
        }
    }

    @Override
    public void onUnlockAttempt(boolean successful) {
        if (successful && enabled()) grantRenewable();
    }

    @Override
    public void onDeviceUnlocked() {
        mLocked = false;
        stopMatching();
        if (enabled()) grantRenewable();
    }

    @Override
    public void onDeviceLocked() {
        mLocked = true;
        // Locked while the screen is still on (e.g. lock now): look right away.
        tryUnlock("locked");
    }

    @Override
    public void onUserMayRequestUnlock() {
        tryUnlock("may request");
    }

    @Override
    public void onUserRequestedUnlock(boolean dismissKeyguard) {
        tryUnlock("requested");
    }

    @Override
    public void onDeviceUnlockLockout(long timeoutMs) {
        stopMatching();
    }

    private void tryUnlock(String why) {
        if (!enabled() || mMatcher.isRunning()) return;
        PowerManager pm = getSystemService(PowerManager.class);
        KeyguardManager km = getSystemService(KeyguardManager.class);
        if (pm == null || !pm.isInteractive() || km == null || !km.isKeyguardLocked()) return;
        Log.d(TAG, "Looking for the face (" + why + ")");
        mMatcher.start(new FaceMatcher.Callback() {
            @Override
            public void onMatch() {
                if (km.isKeyguardLocked() && enabled()) {
                    boolean bypass = Settings.Secure.getInt(getContentResolver(),
                            FaceStore.KEY_BYPASS, 1) == 1;
                    int flags = FLAG_GRANT_TRUST_TEMPORARY_AND_RENEWABLE
                            | FLAG_GRANT_TRUST_DISPLAY_MESSAGE
                            | (bypass ? FLAG_GRANT_TRUST_DISMISS_KEYGUARD : 0);
                    try {
                        grantTrust(MESSAGE, 0, flags);
                    } catch (IllegalStateException e) {
                        Log.w(TAG, "grantTrust failed", e);
                    }
                }
            }

            @Override
            public void onGiveUp() {
                // Nothing to do: the lock screen stays; the next wake or swipe tries again.
            }
        });
    }

    private void stopMatching() {
        if (mMatcher != null) mMatcher.stop();
    }
}
