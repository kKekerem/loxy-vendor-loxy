/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.kestirme;

import android.app.NotificationManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.provider.Settings;
import android.view.KeyEvent;

/**
 * Runs the shortcuts for real: the torch through the camera service, the ringer through the audio service, Do
 * Not Disturb through the notification policy (when the user has allowed it), media keys through the audio
 * service, the camera / assistant / calculator / an app through their intents. What the host must do itself (a
 * screenshot of its own screen, its Denetim Merkezi) it is asked through {@link Ev}.
 *
 * <p>Every run ends in a {@link Sonuc}: the action, whether it happened, the state it left (on / off) and the
 * words for it. The host shows that where the state lives (island, status bar, tile).
 */
public final class KestirmeMotoru {

    /** What the host does for the motor. */
    public interface Ev {
        /** Take the host's screenshot; call [bitti] with true when it is saved. */
        void ekranGoruntusu(java.util.function.Consumer<Boolean> bitti);

        /** Open the host's Denetim Merkezi (true if it could). */
        boolean kontrolMerkezi();

        /** The result of a run, to be shown where it lives. */
        void sonuc(Sonuc s);
    }

    /** The outcome of one run. */
    public static final class Sonuc {
        public final KestirmeEylemi eylem;
        public final boolean oldu;
        /** The state left behind (toggles). */
        public final boolean acik;
        public final String metin;
        public final long zaman = SystemClock.uptimeMillis();

        Sonuc(KestirmeEylemi e, boolean oldu, boolean acik, String metin) {
            this.eylem = e;
            this.oldu = oldu;
            this.acik = acik;
            this.metin = metin;
        }
    }

    /** A result for a preview that shows a state without switching anything (offscreen renders). */
    public static Sonuc ornek(KestirmeEylemi e, boolean acik) {
        return new Sonuc(e, true, acik, e.degistirir ? (acik ? e.acikMetin : e.kapaliMetin) : e.acikMetin);
    }

    private final Context c;
    private final Ev mEv;
    private final Handler mAna = new Handler(Looper.getMainLooper());
    private final CameraManager mKamera;
    private final AudioManager mSes;
    private final NotificationManager mBildirim;
    private String mFenerKamera;
    private boolean mFenerAcik;
    private final CameraManager.TorchCallback mFenerGeri = new CameraManager.TorchCallback() {
        @Override
        public void onTorchModeChanged(String id, boolean acik) {
            if (id.equals(mFenerKamera)) mFenerAcik = acik;
        }
    };

    public KestirmeMotoru(Context c, Ev ev) {
        this.c = c;
        mEv = ev;
        mKamera = c.getSystemService(CameraManager.class);
        mSes = c.getSystemService(AudioManager.class);
        mBildirim = c.getSystemService(NotificationManager.class);
        mFenerKamera = fenerliKamera();
        if (mKamera != null && mFenerKamera != null) mKamera.registerTorchCallback(mFenerGeri, mAna);
    }

    /** Stops following the torch. */
    public void birak() {
        if (mKamera != null) mKamera.unregisterTorchCallback(mFenerGeri);
    }

    /** The state of a toggle now (for tiles and the status bar). */
    public boolean acikMi(KestirmeEylemi e) {
        switch (e) {
            case FENER:
                return mFenerAcik;
            case SESSIZ:
                return mSes != null && mSes.getRingerMode() != AudioManager.RINGER_MODE_NORMAL;
            case RAHATSIZ_ETME:
                return mBildirim != null && mBildirim.getCurrentInterruptionFilter()
                        > NotificationManager.INTERRUPTION_FILTER_ALL;
            case MEDYA:
                return mSes != null && mSes.isMusicActive();
            default:
                return false;
        }
    }

    /** Runs [e] ([paket]: the app for {@link KestirmeEylemi#UYGULAMA}). */
    public void calistir(KestirmeEylemi e, String paket) {
        switch (e) {
            case FENER:
                fener();
                break;
            case SESSIZ:
                sessiz();
                break;
            case RAHATSIZ_ETME:
                rahatsizEtme();
                break;
            case MEDYA:
                medyaTusu(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
                // the player answers a moment later: the state is read then
                mAna.postDelayed(() -> bildir(e, true, mSes != null && mSes.isMusicActive(), null), 350);
                break;
            case SONRAKI_PARCA:
                medyaTusu(KeyEvent.KEYCODE_MEDIA_NEXT);
                bildir(e, true, false, null);
                break;
            case KAMERA:
                ac(e, new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA));
                break;
            case ASISTAN: {
                Intent i = new Intent(Intent.ACTION_VOICE_COMMAND);
                if (c.getPackageManager().resolveActivity(i, 0) == null) i = new Intent(Intent.ACTION_ASSIST);
                ac(e, i);
                break;
            }
            case HESAP_MAKINESI:
                ac(e, Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR));
                break;
            case UYGULAMA: {
                Intent i = paket == null ? null : c.getPackageManager().getLaunchIntentForPackage(paket);
                if (i == null) {
                    bildir(e, false, false, "Uygulama seçilmedi");
                } else {
                    ac(e, i);
                }
                break;
            }
            case EKRAN_GORUNTUSU:
                mEv.ekranGoruntusu(tamam -> bildir(e, tamam, false, tamam ? "Kaydedildi" : "Kaydedilemedi"));
                break;
            case KONTROL_MERKEZI:
                bildir(e, mEv.kontrolMerkezi(), false, null);
                break;
            default:
                break;
        }
    }

    private void bildir(KestirmeEylemi e, boolean oldu, boolean acik, String metin) {
        String m = metin != null ? metin : e.degistirir ? (acik ? e.acikMetin : e.kapaliMetin) : e.acikMetin;
        Sonuc s = new Sonuc(e, oldu, acik, m == null ? e.ad : m);
        mAna.post(() -> mEv.sonuc(s));
    }

    private void ac(KestirmeEylemi e, Intent i) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(i);
            bildir(e, true, false, null);
        } catch (ActivityNotFoundException | SecurityException x) {
            bildir(e, false, false, "Bu telefonda yok");
        }
    }

    // ------------------------------------------------------------------ toggles

    private String fenerliKamera() {
        if (mKamera == null) return null;
        try {
            for (String id : mKamera.getCameraIdList()) {
                CameraCharacteristics k = mKamera.getCameraCharacteristics(id);
                Boolean flas = k.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer yon = k.get(CameraCharacteristics.LENS_FACING);
                if (Boolean.TRUE.equals(flas) && yon != null && yon == CameraCharacteristics.LENS_FACING_BACK) {
                    return id;
                }
            }
        } catch (CameraAccessException | RuntimeException e) {
            return null;
        }
        return null;
    }

    private void fener() {
        if (mFenerKamera == null) {
            bildir(KestirmeEylemi.FENER, false, false, "Fener yok");
            return;
        }
        boolean yeni = !mFenerAcik;
        try {
            mKamera.setTorchMode(mFenerKamera, yeni);
            mFenerAcik = yeni;
            bildir(KestirmeEylemi.FENER, true, yeni, null);
        } catch (CameraAccessException | RuntimeException e) {
            // the camera is in use (an app is filming)
            bildir(KestirmeEylemi.FENER, false, mFenerAcik, "Kamera kullanımda");
        }
    }

    private void sessiz() {
        if (mSes == null) return;
        boolean simdi = mSes.getRingerMode() != AudioManager.RINGER_MODE_NORMAL;
        try {
            mSes.setRingerMode(simdi ? AudioManager.RINGER_MODE_NORMAL : AudioManager.RINGER_MODE_VIBRATE);
            bildir(KestirmeEylemi.SESSIZ, true, !simdi, null);
        } catch (SecurityException e) {
            // leaving silent (not vibrate) touches Do Not Disturb: that needs the policy access
            bildir(KestirmeEylemi.SESSIZ, false, simdi, "İzin gerekli");
            ayarAc(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS);
        }
    }

    private void rahatsizEtme() {
        if (mBildirim == null) return;
        if (!mBildirim.isNotificationPolicyAccessGranted()) {
            bildir(KestirmeEylemi.RAHATSIZ_ETME, false, acikMi(KestirmeEylemi.RAHATSIZ_ETME), "İzin gerekli");
            ayarAc(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS);
            return;
        }
        boolean acik = acikMi(KestirmeEylemi.RAHATSIZ_ETME);
        mBildirim.setInterruptionFilter(acik ? NotificationManager.INTERRUPTION_FILTER_ALL
                : NotificationManager.INTERRUPTION_FILTER_PRIORITY);
        bildir(KestirmeEylemi.RAHATSIZ_ETME, true, !acik, null);
    }

    private void medyaTusu(int kod) {
        if (mSes == null) return;
        long t = SystemClock.uptimeMillis();
        mSes.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, kod, 0));
        mSes.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, kod, 0));
    }

    private void ayarAc(String eylem) {
        try {
            c.startActivity(new Intent(eylem).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (ActivityNotFoundException e) {
            // nothing to open
        }
    }
}
