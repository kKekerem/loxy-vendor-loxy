/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.SoundPool;
import android.provider.Settings;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.Random;

/**
 * Loxy's own interface sounds (item 159.0, "Ses geri bildirimi seti … Kendi seslerimiz"), made by code — no
 * recordings, no one else's sounds. Each sound is a few partials with their own envelopes, glides and a touch of
 * filtered noise, rendered once to 16-bit PCM at 48 kHz and kept.
 *
 * <p>The set: lock and unlock (a soft wooden latch, the unlock lighter and rising), key tap and delete (a short
 * tick, delete lower), sent and received (an upward and a downward airy glide), payment (two bright bell tones),
 * charging (a rising three-note glass chime), screenshot (a soft shutter), success, error (two falling tones), a
 * notification chime, a toggle on/off pair, a page turn and the camera timer beep.
 *
 * <p>Playing respects the phone: nothing in silent or vibrate mode; the key and touch sounds only when the system's
 * "touch sounds" setting is on. The sounds can be written out as WAV ({@link #wavYaz}) for the system image.
 */
public final class ParcaSes {

    public enum Tur {
        KILIT("Kilit"), KILIT_AC("Kilit açma"), TUS("Tuş"), SIL("Silme"), GONDERILDI("Gönderildi"),
        ALINDI("Alındı"), ODEME("Ödeme"), SARJ("Şarj"), EKRAN_GORUNTUSU("Ekran görüntüsü"), BASARI("Başarı"),
        HATA("Hata"), BILDIRIM("Bildirim"), ACIK("Açık"), KAPALI("Kapalı"), SAYFA("Sayfa"), ZAMANLAYICI("Zamanlayıcı");

        public final String ad;

        Tur(String ad) {
            this.ad = ad;
        }

        /** Touch-class sounds (only with the system's touch sounds on). */
        boolean dokunma() {
            return this == TUS || this == SIL || this == ACIK || this == KAPALI || this == SAYFA;
        }
    }

    public static final int ORNEKLEME = 48000;

    private static final Map<Tur, short[]> ONBELLEK = new EnumMap<>(Tur.class);

    /** Bump when the synthesis changes, so the cached WAVs are written again. */
    private static final int SURUM = 2;

    /** Low-latency playback: the sounds as cached WAVs in a SoundPool (filled in the background on first use). */
    private static SoundPool sHavuz;
    private static final int[] sKimlik = new int[Tur.values().length];
    private static final Set<Integer> sYuklenen = new HashSet<>();

    private static boolean sKapali;

    private ParcaSes() {
    }

    // ------------------------------------------------------------------ playing

    /** Turns every part's sounds off (an app that makes its own) or back on. */
    public static void kapat(boolean kapali) {
        sKapali = kapali;
    }

    /** Plays [t] now (respecting silent mode and the touch sounds setting); false when it stays quiet. */
    public static boolean cal(Context c, Tur t) {
        if (sKapali || c == null) return false;
        AudioManager am = c.getSystemService(AudioManager.class);
        if (am != null && am.getRingerMode() != AudioManager.RINGER_MODE_NORMAL) return false;
        if (t.dokunma() && Settings.System.getInt(c.getContentResolver(), Settings.System.SOUND_EFFECTS_ENABLED, 1)
                == 0) {
            return false;
        }
        return calZorla(c, t, t.dokunma() ? 0.5f : 0.8f);
    }

    /** Plays [t] whatever the settings say, through the low-latency pool once it is ready. */
    public static boolean calZorla(Context c, Tur t, float ses) {
        havuzHazirla(c);
        int id;
        boolean hazir;
        synchronized (ParcaSes.class) {
            id = sKimlik[t.ordinal()];
            hazir = id != 0 && sYuklenen.contains(id);
        }
        if (hazir && sHavuz != null) {
            float v = Math.max(0f, Math.min(1f, ses));
            if (sHavuz.play(id, v, v, 1, 0, 1f) != 0) return true;
        }
        return calZorla(t, ses);
    }

    /** Writes the sounds to the app's cache once and loads them into a SoundPool, off the main thread. */
    private static void havuzHazirla(Context c) {
        synchronized (ParcaSes.class) {
            if (sHavuz != null || c == null) return;
            sHavuz = new SoundPool.Builder().setMaxStreams(4)
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .build();
            sHavuz.setOnLoadCompleteListener((sp, id, durum) -> {
                if (durum == 0) {
                    synchronized (ParcaSes.class) {
                        sYuklenen.add(id);
                    }
                }
            });
        }
        File dizin = new File(c.getApplicationContext().getCacheDir(), "loxy_ses");
        SoundPool havuz = sHavuz;
        Thread th = new Thread(() -> {
            dizin.mkdirs();
            for (Tur t : Tur.values()) {
                File f = new File(dizin, t.name().toLowerCase() + "_" + SURUM + ".wav");
                try {
                    if (!f.exists() || f.length() < 64) wavYaz(t, f.getPath());
                } catch (IOException e) {
                    continue;
                }
                int id = havuz.load(f.getPath(), 1);
                synchronized (ParcaSes.class) {
                    sKimlik[t.ordinal()] = id;
                }
            }
            // old versions' files go
            File[] hepsi = dizin.listFiles();
            if (hepsi != null) {
                for (File f : hepsi) if (!f.getName().endsWith("_" + SURUM + ".wav")) f.delete();
            }
        }, "loxy-ses");
        th.setDaemon(true);
        th.start();
    }

    /** Plays [t] whatever the settings say (a preview the user asked for) at [ses] 0..1. */
    public static boolean calZorla(Tur t, float ses) {
        short[] pcm = pcm(t);
        try {
            AudioTrack at = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(ORNEKLEME).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(pcm.length * 2)
                    .build();
            at.write(pcm, 0, pcm.length);
            at.setVolume(Math.max(0f, Math.min(1f, ses)));
            at.setNotificationMarkerPosition(pcm.length);
            at.setPlaybackPositionUpdateListener(new AudioTrack.OnPlaybackPositionUpdateListener() {
                @Override
                public void onMarkerReached(AudioTrack track) {
                    track.release();
                }

                @Override
                public void onPeriodicNotification(AudioTrack track) {
                }
            });
            at.play();
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** The sound's samples (rendered once). */
    public static synchronized short[] pcm(Tur t) {
        short[] p = ONBELLEK.get(t);
        if (p == null) {
            p = uret(t);
            ONBELLEK.put(t, p);
        }
        return p;
    }

    /** Length in milliseconds. */
    public static int sureMs(Tur t) {
        return Math.round(pcm(t).length * 1000f / ORNEKLEME);
    }

    /** [n] peak values (0..1) of the sound, for drawing its shape. */
    public static float[] zarf(Tur t, int n) {
        short[] p = pcm(t);
        float[] out = new float[n];
        int adim = Math.max(1, p.length / n);
        for (int i = 0; i < n; i++) {
            int tepe = 0;
            int bas = i * adim;
            for (int j = bas; j < Math.min(p.length, bas + adim); j++) tepe = Math.max(tepe, Math.abs(p[j]));
            out[i] = tepe / 32767f;
        }
        return out;
    }

    /** Writes [t] as a 16-bit mono WAV file (for /product/media/audio/ui in the image). */
    public static void wavYaz(Tur t, String yol) throws IOException {
        short[] p = pcm(t);
        ByteBuffer b = ByteBuffer.allocate(44 + p.length * 2).order(ByteOrder.LITTLE_ENDIAN);
        b.put(new byte[] {'R', 'I', 'F', 'F'}).putInt(36 + p.length * 2).put(new byte[] {'W', 'A', 'V', 'E'});
        b.put(new byte[] {'f', 'm', 't', ' '}).putInt(16).putShort((short) 1).putShort((short) 1).putInt(ORNEKLEME)
                .putInt(ORNEKLEME * 2).putShort((short) 2).putShort((short) 16);
        b.put(new byte[] {'d', 'a', 't', 'a'}).putInt(p.length * 2);
        for (short s : p) b.putShort(s);
        try (FileOutputStream f = new FileOutputStream(yol)) {
            f.write(b.array());
        }
    }

    // ------------------------------------------------------------------ synthesis

    /** A buffer being mixed into: float samples, then normalised to 16 bit. */
    private static final class Karisim {
        final float[] s;
        final Random rnd = new Random(7);

        Karisim(float saniye) {
            s = new float[Math.round(saniye * ORNEKLEME)];
        }

        /**
         * A partial: from [bas] s, frequency [f0] gliding to [f1] (exponentially over [kayma] s), amplitude [a],
         * attack [atak] s, then an exponential decay with time constant [tau] s.
         */
        void ton(float bas, float f0, float f1, float kayma, float a, float atak, float tau) {
            int i0 = Math.round(bas * ORNEKLEME);
            double faz = 0;
            for (int i = i0; i < s.length; i++) {
                float t = (i - i0) / (float) ORNEKLEME;
                float g = kayma <= 0 ? 1f : Math.min(1f, t / kayma);
                double f = f0 * Math.pow(f1 / f0, 1 - Math.pow(1 - g, 2));
                faz += 2 * Math.PI * f / ORNEKLEME;
                float zarf = (t < atak ? t / atak : (float) Math.exp(-(t - atak) / tau));
                if (t > atak && zarf < 0.0005f) break;
                s[i] += (float) (a * zarf * Math.sin(faz));
            }
        }

        /** A bell-like tone: the fundamental and a few inharmonic partials decaying faster. */
        void can(float bas, float f, float a, float tau) {
            ton(bas, f, f, 0, a, 0.002f, tau);
            ton(bas, f * 2.0f, f * 2.0f, 0, a * 0.32f, 0.002f, tau * 0.55f);
            ton(bas, f * 2.76f, f * 2.76f, 0, a * 0.18f, 0.001f, tau * 0.35f);
            ton(bas, f * 5.4f, f * 5.4f, 0, a * 0.07f, 0.001f, tau * 0.18f);
        }

        /**
         * Filtered noise: [sure] s from [bas], a one-pole low-pass at [kesim] Hz (and the same high-passed when
         * [yuksekGecir]), shaped by attack [atak] and decay [tau].
         */
        void gurultu(float bas, float sure, float kesim, boolean yuksekGecir, float a, float atak, float tau) {
            int i0 = Math.round(bas * ORNEKLEME);
            int n = Math.round(sure * ORNEKLEME);
            float rc = (float) (1.0 / (2 * Math.PI * kesim));
            float dt = 1f / ORNEKLEME;
            float k = dt / (rc + dt);
            float lp = 0;
            for (int i = 0; i < n && i0 + i < s.length; i++) {
                float t = i / (float) ORNEKLEME;
                float x = rnd.nextFloat() * 2f - 1f;
                lp += k * (x - lp);
                float y = yuksekGecir ? x - lp : lp;
                float zarf = t < atak ? t / atak : (float) Math.exp(-(t - atak) / tau);
                s[i0 + i] += a * zarf * y;
            }
        }

        /** Normalises to [tepe] of full scale; the last 60 ms fade out on a half cosine (no click at the cut). */
        short[] bitir(float tepe) {
            float m = 1e-6f;
            int son = s.length;
            while (son > 1 && Math.abs(s[son - 1]) < 1e-4f) son--;
            for (int i = 0; i < son; i++) m = Math.max(m, Math.abs(s[i]));
            int sonuk = Math.min(son, Math.round(0.06f * ORNEKLEME));
            short[] out = new short[son];
            for (int i = 0; i < son; i++) {
                float v = s[i] / m * tepe;
                if (i >= son - sonuk) {
                    float f = (i - (son - sonuk)) / (float) sonuk;
                    v *= 0.5f * (1f + (float) Math.cos(Math.PI * f));
                }
                // a gentle soft clip so no partial pile-up ever cracks
                v = (float) Math.tanh(v * 1.1f) / (float) Math.tanh(1.1f);
                out[i] = (short) Math.round(Math.max(-1f, Math.min(1f, v)) * 32767f);
            }
            return out;
        }
    }

    private static short[] uret(Tur t) {
        Karisim k;
        switch (t) {
            case KILIT:
                // a soft wooden latch: a low knock and a short filtered click
                k = new Karisim(0.26f);
                k.ton(0f, 210f, 140f, 0.05f, 1f, 0.001f, 0.028f);
                k.ton(0f, 620f, 480f, 0.02f, 0.35f, 0.0005f, 0.012f);
                k.gurultu(0f, 0.03f, 2600f, false, 0.5f, 0.0005f, 0.006f);
                k.ton(0.045f, 160f, 120f, 0.03f, 0.45f, 0.001f, 0.022f);
                return k.bitir(0.82f);
            case KILIT_AC:
                // lighter and rising: two quick wooden taps, the second higher
                k = new Karisim(0.26f);
                k.ton(0f, 300f, 360f, 0.03f, 0.7f, 0.001f, 0.02f);
                k.gurultu(0f, 0.02f, 3200f, false, 0.35f, 0.0005f, 0.005f);
                k.ton(0.055f, 420f, 520f, 0.03f, 0.8f, 0.001f, 0.024f);
                k.ton(0.055f, 1260f, 1500f, 0.02f, 0.18f, 0.0005f, 0.01f);
                return k.bitir(0.75f);
            case TUS:
                k = new Karisim(0.05f);
                k.gurultu(0f, 0.012f, 5200f, true, 0.6f, 0.0003f, 0.0025f);
                k.ton(0f, 1850f, 1600f, 0.008f, 0.4f, 0.0003f, 0.004f);
                return k.bitir(0.55f);
            case SIL:
                k = new Karisim(0.06f);
                k.gurultu(0f, 0.014f, 2400f, false, 0.6f, 0.0004f, 0.003f);
                k.ton(0f, 980f, 820f, 0.01f, 0.45f, 0.0004f, 0.005f);
                return k.bitir(0.55f);
            case GONDERILDI:
                // an airy upward glide with a little shimmer at its top
                k = new Karisim(0.6f);
                k.ton(0f, 380f, 1250f, 0.22f, 0.8f, 0.02f, 0.09f);
                k.gurultu(0f, 0.25f, 6000f, true, 0.12f, 0.06f, 0.07f);
                k.ton(0.16f, 1660f, 1700f, 0.05f, 0.18f, 0.004f, 0.06f);
                return k.bitir(0.7f);
            case ALINDI:
                // the opposite: down and settling
                k = new Karisim(0.6f);
                k.ton(0f, 1180f, 520f, 0.16f, 0.7f, 0.006f, 0.1f);
                k.ton(0.11f, 780f, 780f, 0, 0.35f, 0.003f, 0.09f);
                return k.bitir(0.66f);
            case ODEME:
                // two bright bell tones a fifth apart
                k = new Karisim(1.5f);
                k.can(0f, 1318.5f, 0.7f, 0.28f);
                k.can(0.11f, 1975.5f, 0.8f, 0.36f);
                return k.bitir(0.7f);
            case SARJ:
                // a rising three-note glass chime
                k = new Karisim(1.5f);
                k.can(0f, 783.99f, 0.55f, 0.22f);
                k.can(0.09f, 1046.5f, 0.6f, 0.26f);
                k.can(0.18f, 1567.98f, 0.7f, 0.34f);
                return k.bitir(0.66f);
            case EKRAN_GORUNTUSU:
                // a soft shutter: two filtered clicks, the curtain between them
                k = new Karisim(0.22f);
                k.gurultu(0f, 0.03f, 4200f, false, 0.9f, 0.0006f, 0.008f);
                k.ton(0f, 900f, 600f, 0.02f, 0.3f, 0.0005f, 0.01f);
                k.gurultu(0.012f, 0.07f, 1800f, false, 0.25f, 0.01f, 0.02f);
                k.gurultu(0.085f, 0.03f, 3600f, false, 0.7f, 0.0006f, 0.009f);
                k.ton(0.085f, 700f, 520f, 0.02f, 0.25f, 0.0005f, 0.01f);
                return k.bitir(0.72f);
            case BASARI:
                k = new Karisim(1.1f);
                k.can(0f, 1046.5f, 0.6f, 0.18f);
                k.can(0.075f, 1318.5f, 0.7f, 0.26f);
                return k.bitir(0.62f);
            case HATA:
                // two falling, darker tones
                k = new Karisim(0.7f);
                k.ton(0f, 440f, 415f, 0.06f, 0.7f, 0.004f, 0.07f);
                k.ton(0f, 880f, 830f, 0.06f, 0.18f, 0.004f, 0.04f);
                k.ton(0.12f, 349.2f, 320f, 0.08f, 0.75f, 0.004f, 0.09f);
                k.ton(0.12f, 698.5f, 640f, 0.08f, 0.16f, 0.004f, 0.05f);
                return k.bitir(0.64f);
            case BILDIRIM:
                // a round chime: a major third, the second note held a little longer
                k = new Karisim(1.8f);
                k.can(0f, 1174.66f, 0.6f, 0.22f);
                k.can(0.13f, 1479.98f, 0.7f, 0.42f);
                return k.bitir(0.68f);
            case ACIK:
                k = new Karisim(0.08f);
                k.gurultu(0f, 0.01f, 4400f, true, 0.45f, 0.0003f, 0.002f);
                k.ton(0f, 1250f, 1500f, 0.01f, 0.5f, 0.0004f, 0.008f);
                return k.bitir(0.5f);
            case KAPALI:
                k = new Karisim(0.08f);
                k.gurultu(0f, 0.01f, 3800f, true, 0.45f, 0.0003f, 0.002f);
                k.ton(0f, 1150f, 900f, 0.01f, 0.5f, 0.0004f, 0.008f);
                return k.bitir(0.5f);
            case SAYFA:
                // a paper whisper: band-limited noise swelling and fading
                k = new Karisim(0.2f);
                k.gurultu(0f, 0.16f, 3000f, true, 0.6f, 0.05f, 0.03f);
                k.gurultu(0f, 0.16f, 900f, false, 0.25f, 0.05f, 0.03f);
                return k.bitir(0.42f);
            case ZAMANLAYICI:
            default:
                k = new Karisim(0.32f);
                k.ton(0f, 2093f, 2093f, 0, 0.6f, 0.002f, 0.05f);
                k.ton(0f, 4186f, 4186f, 0, 0.12f, 0.002f, 0.02f);
                return k.bitir(0.6f);
        }
    }
}
