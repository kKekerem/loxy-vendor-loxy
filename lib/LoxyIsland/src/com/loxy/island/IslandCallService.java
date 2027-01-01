/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.island;

import android.os.Handler;
import android.os.Looper;
import android.telecom.Call;
import android.telecom.CallAudioState;
import android.telecom.InCallService;

import java.util.ArrayList;
import java.util.List;

/**
 * Non-UI in-call service: Telecom binds it next to the dialer's in-call UI because SystemUI (its manifest declares
 * this service) holds CONTROL_INCALL_EXPERIENCE. It gives the live capsule the real calls (caller, state,
 * connect time) and the real controls (mute, audio route, hold, answer, end). Telecom calls it on
 * the main thread, like the capsule, so no locking is needed.
 */
public final class IslandCallService extends InCallService {
    interface Listener {
        void onCallsChanged();
    }

    private static final List<Call> sCalls = new ArrayList<>();
    private static IslandCallService sInstance;
    private static CallAudioState sAudio;
    private static Listener sListener;

    private final Handler mMain = new Handler(Looper.getMainLooper());

    private final Call.Callback mCallback = new Call.Callback() {
        @Override
        public void onStateChanged(Call call, int state) {
            changed();
        }

        @Override
        public void onDetailsChanged(Call call, Call.Details details) {
            changed();
        }

        @Override
        public void onParentChanged(Call call, Call parent) {
            changed();
        }

        @Override
        public void onChildrenChanged(Call call, List<Call> children) {
            changed();
        }
    };

    static void setListener(Listener listener) {
        sListener = listener;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        sInstance = this;
    }

    @Override
    public void onDestroy() {
        if (sInstance == this) {
            sInstance = null;
            for (Call c : sCalls) c.unregisterCallback(mCallback);
            sCalls.clear();
            sAudio = null;
            changed();
        }
        super.onDestroy();
    }

    @Override
    public void onCallAdded(Call call) {
        if (!sCalls.contains(call)) {
            sCalls.add(call);
            call.registerCallback(mCallback, mMain);
        }
        changed();
    }

    @Override
    public void onCallRemoved(Call call) {
        call.unregisterCallback(mCallback);
        sCalls.remove(call);
        changed();
    }

    @Override
    public void onCallAudioStateChanged(CallAudioState audioState) {
        sAudio = audioState;
        changed();
    }

    /**
     * The call the capsule shows: ringing first, then the active one, then one being set up,
     * then one on hold. Conference participants are represented by their conference.
     */
    static Call primaryCall() {
        Call best = null;
        int bestRank = -1;
        for (Call c : sCalls) {
            if (c.getParent() != null) continue;
            int rank = rank(c.getDetails().getState());
            if (rank > bestRank) {
                best = c;
                bestRank = rank;
            }
        }
        return bestRank > 0 ? best : null;
    }

    private static int rank(int state) {
        switch (state) {
            case Call.STATE_RINGING:
            case Call.STATE_SIMULATED_RINGING:
                return 5;
            case Call.STATE_ACTIVE:
                return 4;
            case Call.STATE_DIALING:
            case Call.STATE_CONNECTING:
            case Call.STATE_PULLING_CALL:
            case Call.STATE_SELECT_PHONE_ACCOUNT:
            case Call.STATE_NEW:
            case Call.STATE_AUDIO_PROCESSING:
                return 3;
            case Call.STATE_HOLDING:
                return 2;
            case Call.STATE_DISCONNECTING:
                return 1;
            default:
                return 0;
        }
    }

    static boolean isMuted() {
        return sAudio != null && sAudio.isMuted();
    }

    static boolean isSpeakerOn() {
        return sAudio != null && sAudio.getRoute() == CallAudioState.ROUTE_SPEAKER;
    }

    static boolean canUseSpeaker() {
        return sAudio != null
                && (sAudio.getSupportedRouteMask() & CallAudioState.ROUTE_SPEAKER) != 0;
    }

    static void setMutedState(boolean muted) {
        IslandCallService s = sInstance;
        if (s != null) s.setMuted(muted);
    }

    @SuppressWarnings("deprecation") // requestCallEndpointChange needs the endpoint list
    static void setSpeaker(boolean on) {
        IslandCallService s = sInstance;
        if (s == null) return;
        s.setAudioRoute(on ? CallAudioState.ROUTE_SPEAKER
                : CallAudioState.ROUTE_WIRED_OR_EARPIECE);
    }

    private static void changed() {
        Listener l = sListener;
        if (l != null) l.onCallsChanged();
    }
}
