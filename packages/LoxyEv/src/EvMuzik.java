/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.anaekran;

import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The media actually playing, for the music widget: title, artist, album art and position of the active media
 * session (any player: Spotify, YouTube Music, the browser...), with real controls (play / pause, next, previous,
 * seek). Reading sessions needs MEDIA_CONTENT_CONTROL, which Loxy Ev holds as a platform app. When nothing plays,
 * the widget shows the last session that did, paused, or says "Çalan bir şey yok".
 */
public final class EvMuzik extends EvVeri.EvKaynak {

    /** What is playing. */
    public static final class Calan {
        public String baslik;
        public String sanatci;
        public String album;
        public Bitmap kapak;
        public String uygulama;
        public String paket;
        public boolean caliyor;
        /** Milliseconds; -1 = unknown. */
        public long sure = -1;
        long konum;
        long konumZamani;
        float hiz = 1f;

        /** The position now, moved on by the time since the player reported it. */
        public long konum() {
            if (!caliyor) return konum;
            long g = konum + (long) ((SystemClock.elapsedRealtime() - konumZamani) * hiz);
            return sure > 0 ? Math.min(sure, Math.max(0, g)) : Math.max(0, g);
        }

        /** 0..1 along the track (0 when the length is unknown). */
        public float ilerleme() {
            return sure > 0 ? Math.min(1f, konum() / (float) sure) : 0f;
        }
    }

    private MediaSessionManager mMsm;
    private MediaController mEtkin;
    private volatile Calan mCalan;
    private boolean mDinliyor;

    private final MediaController.Callback mGeri = new MediaController.Callback() {
        @Override
        public void onPlaybackStateChanged(PlaybackState s) {
            oku();
        }

        @Override
        public void onMetadataChanged(MediaMetadata m) {
            oku();
        }

        @Override
        public void onSessionDestroyed() {
            sec(oturumlar());
        }
    };

    private final MediaSessionManager.OnActiveSessionsChangedListener mOturumlar = this::sec;

    EvMuzik(EvVeri v) {
        super(v);
    }

    /** What plays (or played last); null = nothing yet. */
    public Calan calan() {
        return mCalan;
    }

    @Override
    void basla() {
        mMsm = c.getSystemService(MediaSessionManager.class);
        if (mMsm == null) {
            hata = "Medya yok";
            return;
        }
        try {
            mMsm.addOnActiveSessionsChangedListener(mOturumlar, dinleyici(), v.ana);
            mDinliyor = true;
            hata = null;
            sec(oturumlar());
        } catch (SecurityException e) {
            hata = izinMetni();
            degisti();
        }
    }

    @Override
    void dur() {
        if (mMsm != null && mDinliyor) {
            try {
                mMsm.removeOnActiveSessionsChangedListener(mOturumlar);
            } catch (RuntimeException e) {
                // gone with the service
            }
        }
        mDinliyor = false;
        if (mEtkin != null) {
            mEtkin.unregisterCallback(mGeri);
            mEtkin = null;
        }
    }

    private List<MediaController> oturumlar() {
        if (mMsm == null) return Collections.emptyList();
        try {
            return mMsm.getActiveSessions(dinleyici());
        } catch (SecurityException e) {
            hata = izinMetni();
            return Collections.emptyList();
        }
    }

    /**
     * Who asks for the sessions: a platform app (Loxy Ev) asks as itself; any other app (Studio) asks through its
     * notification listener, which the system accepts once the user has allowed the app's notification access.
     */
    private android.content.ComponentName dinleyici() {
        if (v.izin("android.permission.MEDIA_CONTENT_CONTROL")) return null;
        return EvBildirim.erisimVar(c) ? EvBildirim.bilesen(c) : null;
    }

    private String izinMetni() {
        return v.izin("android.permission.MEDIA_CONTENT_CONTROL") ? "Medya okunamadı" : "Bildirim erişimi yok";
    }

    /** Picks the session to show: the one playing, else the first one with a title. */
    private void sec(List<MediaController> l) {
        if (l == null) l = new ArrayList<>();
        MediaController en = null;
        for (MediaController m : l) {
            PlaybackState s = m.getPlaybackState();
            if (s != null && s.getState() == PlaybackState.STATE_PLAYING) {
                en = m;
                break;
            }
        }
        if (en == null) {
            for (MediaController m : l) {
                MediaMetadata md = m.getMetadata();
                if (md != null && md.getString(MediaMetadata.METADATA_KEY_TITLE) != null) {
                    en = m;
                    break;
                }
            }
        }
        if (mEtkin != null && (en == null || !mEtkin.getSessionToken().equals(en.getSessionToken()))) {
            mEtkin.unregisterCallback(mGeri);
            mEtkin = null;
        }
        if (en != null && mEtkin == null) {
            mEtkin = en;
            mEtkin.registerCallback(mGeri, v.ana);
        }
        oku();
    }

    private void oku() {
        MediaController m = mEtkin;
        if (m == null) {
            Calan eski = mCalan;
            if (eski != null) eski.caliyor = false;
            hata = eski == null ? "Çalan bir şey yok" : null;
            degisti();
            return;
        }
        MediaMetadata md = m.getMetadata();
        PlaybackState s = m.getPlaybackState();
        Calan k = new Calan();
        k.paket = m.getPackageName();
        k.uygulama = uygulamaAdi(k.paket);
        if (md != null) {
            k.baslik = md.getString(MediaMetadata.METADATA_KEY_TITLE);
            k.sanatci = md.getString(MediaMetadata.METADATA_KEY_ARTIST);
            if (k.sanatci == null) k.sanatci = md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
            k.album = md.getString(MediaMetadata.METADATA_KEY_ALBUM);
            k.sure = md.getLong(MediaMetadata.METADATA_KEY_DURATION);
            if (k.sure <= 0) k.sure = -1;
            Bitmap b = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
            if (b == null) b = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
            if (b == null) b = md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
            k.kapak = b;
        }
        if (k.baslik == null || k.baslik.isEmpty()) k.baslik = k.uygulama;
        if (s != null) {
            k.caliyor = s.getState() == PlaybackState.STATE_PLAYING
                    || s.getState() == PlaybackState.STATE_BUFFERING;
            k.konum = Math.max(0, s.getPosition());
            k.konumZamani = s.getLastPositionUpdateTime() > 0 ? s.getLastPositionUpdateTime()
                    : SystemClock.elapsedRealtime();
            k.hiz = s.getPlaybackSpeed() == 0 ? 1f : s.getPlaybackSpeed();
        }
        mCalan = k;
        hata = null;
        degisti();
    }

    private String uygulamaAdi(String paket) {
        try {
            return c.getPackageManager().getApplicationLabel(c.getPackageManager().getApplicationInfo(paket, 0))
                    .toString();
        } catch (Exception e) {
            return paket;
        }
    }

    // ------------------------------------------------------------------ controls

    /** Play / pause the shown session. */
    public void oynatDuraklat() {
        MediaController m = mEtkin;
        if (m == null) return;
        Calan k = mCalan;
        if (k != null && k.caliyor) {
            m.getTransportControls().pause();
        } else {
            m.getTransportControls().play();
        }
    }

    public void sonraki() {
        if (mEtkin != null) mEtkin.getTransportControls().skipToNext();
    }

    public void onceki() {
        if (mEtkin != null) mEtkin.getTransportControls().skipToPrevious();
    }

    /** Seeks to [oran] (0..1) of the track. */
    public void git(float oran) {
        Calan k = mCalan;
        if (mEtkin == null || k == null || k.sure <= 0) return;
        mEtkin.getTransportControls().seekTo((long) (k.sure * Math.max(0f, Math.min(1f, oran))));
    }

    /** The player's own launch intent, to open it from the widget. */
    public android.content.Intent uygulamaAc() {
        Calan k = mCalan;
        if (k == null || k.paket == null) return null;
        if (mEtkin != null && mEtkin.getSessionActivity() != null) return null;
        return c.getPackageManager().getLaunchIntentForPackage(k.paket);
    }

    /** The session's own activity, if it gave one (opens the player at the track). */
    public android.app.PendingIntent oturumEtkinligi() {
        return mEtkin == null ? null : mEtkin.getSessionActivity();
    }

    /** "1:05". */
    public static String sure(long ms) {
        if (ms < 0) return "–:––";
        long s = ms / 1000;
        return (s / 60) + ":" + (s % 60 < 10 ? "0" : "") + (s % 60);
    }
}
