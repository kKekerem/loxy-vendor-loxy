/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services.guncelleme;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.om.OverlayManager;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.ConnectivityManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;
import android.os.RecoverySystem;
import android.os.StatFs;
import android.os.SystemProperties;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.Log;

import com.loxy.services.R;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.net.ssl.HttpsURLConnection;

/**
 * Loxy updates, all three kinds through one channel of the Loxy update server ({@link GuncellemeSunucusu}):
 * <ul>
 *   <li><b>uygulama</b>: Loxy apps (APK) — installed in place through PackageInstaller (this process is the system
 *       uid: no prompt), only after the file's SHA-256 matches the signed list and its signing certificate matches
 *       the one the list names;</li>
 *   <li><b>ozellik</b>: a feature pack (zip + ozellik.json): APKs, overlays to install and switch on, Loxy settings
 *       (only keys starting with "loxy_") and files for Loxy components;</li>
 *   <li><b>sistem</b>: a system package for this device, verified against the OTA keys and installed by recovery —
 *       only writing system / system_ext / product / vendor / odm (the boot partition is shared with the iOS
 *       dual boot and is never touched by an update), and only where persist.loxy.ota.sistem allows it.</li>
 * </ul>
 * Nothing is accepted without the list's signature, and a list older than one already seen is refused.
 */
public final class GuncellemeYoneticisi {

    private static final String TAG = "LoxyGuncelleme";

    static final int HAZIR = 0;
    static final int INIYOR = 1;
    static final int DOGRULANIYOR = 2;
    static final int KURULUYOR = 3;
    static final int KURULDU = 4;
    static final int HATA = 5;
    static final int YENIDEN_BASLAT = 6;

    static final String AYAR_DENETLE = "loxy_guncelleme_otomatik_denetle";
    static final String AYAR_OTOMATIK = "loxy_guncelleme_otomatik_uygulama";
    static final String AYAR_WIFI = "loxy_guncelleme_yalniz_wifi";

    private static final String KANAL_BILDIRIM = "loxy_guncelleme";
    private static final int BILDIRIM_KIMLIGI = 0x4C6F78;
    private static final String KURULUM_EYLEMI = "com.loxy.services.guncelleme.KURULUM";

    /** Partitions a system package may write (the rest — boot first — is never written by an update). */
    private static final Set<String> IZINLI_BOLUM = new HashSet<>(Arrays.asList(
            "system", "system_ext", "product", "vendor", "odm"));
    /** Core persistent packages an update never replaces while running. */
    private static final Set<String> DOKUNULMAZ = new HashSet<>(Arrays.asList(
            "android", "com.android.systemui", "com.android.phone", "com.android.providers.settings",
            "com.android.networkstack", "com.android.permissioncontroller", "com.android.shell"));

    /** State of one update. */
    static final class Durum {
        int asama = HAZIR;
        float ilerleme;
        String hata;
    }

    interface Dinleyici {
        void degisti();
    }

    private static GuncellemeYoneticisi sOrnek;

    static synchronized GuncellemeYoneticisi al(Context c) {
        if (sOrnek == null) sOrnek = new GuncellemeYoneticisi(c.getApplicationContext());
        return sOrnek;
    }

    private final Context mC;
    private final Handler mIs;
    private final Handler mAna = new Handler(Looper.getMainLooper());
    private final SharedPreferences mTercih;
    private final List<Dinleyici> mDinleyiciler = new ArrayList<>();

    // owned by the worker thread; the UI reads copies through the getters (synchronized)
    private final List<GuncellemeBildirimi.Oge> mSunulan = new ArrayList<>();
    private final Map<String, Durum> mDurum = new HashMap<>();
    private boolean mDenetleniyor;
    private String mDenetimHatasi;
    private volatile boolean mDur;

    private GuncellemeYoneticisi(Context c) {
        mC = c;
        HandlerThread t = new HandlerThread("loxy-guncelleme", Process.THREAD_PRIORITY_BACKGROUND);
        t.start();
        mIs = new Handler(t.getLooper());
        mTercih = c.getSharedPreferences("guncelleme", Context.MODE_PRIVATE);
    }

    // ------------------------------------------------------------------ what the screen reads

    void dinle(Dinleyici d) {
        synchronized (this) {
            if (!mDinleyiciler.contains(d)) mDinleyiciler.add(d);
        }
    }

    void birak(Dinleyici d) {
        synchronized (this) {
            mDinleyiciler.remove(d);
        }
    }

    synchronized List<GuncellemeBildirimi.Oge> sunulan() {
        return new ArrayList<>(mSunulan);
    }

    synchronized Durum durum(GuncellemeBildirimi.Oge g) {
        Durum d = mDurum.get(g.anahtar());
        Durum k = new Durum();
        if (d != null) {
            k.asama = d.asama;
            k.ilerleme = d.ilerleme;
            k.hata = d.hata;
        }
        return k;
    }

    synchronized boolean denetleniyor() {
        return mDenetleniyor;
    }

    synchronized String denetimHatasi() {
        return mDenetimHatasi;
    }

    long sonDenetim() {
        return mTercih.getLong("son_denetim", 0);
    }

    boolean ayar(String anahtar, boolean varsayilan) {
        return Settings.Secure.getInt(mC.getContentResolver(), anahtar, varsayilan ? 1 : 0) != 0;
    }

    void ayarla(String anahtar, boolean deger) {
        Settings.Secure.putInt(mC.getContentResolver(), anahtar, deger ? 1 : 0);
    }

    private void haberVer() {
        mAna.post(() -> {
            List<Dinleyici> l;
            synchronized (this) {
                l = new ArrayList<>(mDinleyiciler);
            }
            for (Dinleyici d : l) d.degisti();
        });
    }

    // ------------------------------------------------------------------ actions (from the screen)

    void denetle() {
        mIs.post(this::denetleIs);
    }

    void kur(GuncellemeBildirimi.Oge g) {
        mIs.post(() -> uygula(g, true));
    }

    void hepsiniKur() {
        mIs.post(() -> {
            // apps and features first, the system package (which restarts the phone) last
            List<GuncellemeBildirimi.Oge> l = sunulan();
            Collections.sort(l, (a, b) -> Integer.compare(b.tur, a.tur));
            for (GuncellemeBildirimi.Oge g : l) {
                if (mDur) return;
                Durum d = durum(g);
                if (d.asama == KURULDU || d.asama == YENIDEN_BASLAT) continue;
                uygula(g, true);
            }
        });
    }

    // ------------------------------------------------------------------ the periodic job

    /** From the job (worker of the job, blocking): check, then quietly take what the user allowed. */
    void otomatik(Runnable bitti) {
        mIs.post(() -> {
            try {
                if (!denetleIs()) return;
                if (!ayar(AYAR_OTOMATIK, true) || !indirmeyeUygun()) {
                    bildir();
                    return;
                }
                for (GuncellemeBildirimi.Oge g : sunulan()) {
                    if (mDur) return;
                    if (g.tur == GuncellemeBildirimi.TUR_SISTEM) continue; // always the user's decision
                    if (g.tur == GuncellemeBildirimi.TUR_UYGULAMA && kurulu(g.kimlik) < 0) continue; // new apps: ask
                    uygula(g, false);
                }
                bildir();
            } finally {
                bitti.run();
            }
        });
    }

    void durdur() {
        mDur = true;
        mIs.post(() -> mDur = false);
    }

    private boolean indirmeyeUygun() {
        if (!ayar(AYAR_WIFI, true)) return true;
        ConnectivityManager cm = mC.getSystemService(ConnectivityManager.class);
        return cm != null && !cm.isActiveNetworkMetered();
    }

    /** A quiet notification while updates wait for the user; none when everything is current. */
    private void bildir() {
        NotificationManager nm = mC.getSystemService(NotificationManager.class);
        if (nm == null) return;
        int bekleyen = 0;
        for (GuncellemeBildirimi.Oge g : sunulan()) {
            int a = durum(g).asama;
            if (a != KURULDU && a != YENIDEN_BASLAT) bekleyen++;
        }
        if (bekleyen == 0) {
            nm.cancel(BILDIRIM_KIMLIGI);
            return;
        }
        nm.createNotificationChannel(new NotificationChannel(KANAL_BILDIRIM,
                mC.getString(R.string.guncelleme_bildirim_kanal), NotificationManager.IMPORTANCE_LOW));
        PendingIntent ac = PendingIntent.getActivity(mC, 0,
                new Intent(mC, GuncellemeEkrani.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(mC, KANAL_BILDIRIM)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(mC.getString(R.string.guncelleme_bildirim_baslik))
                .setContentText(mC.getString(R.string.guncelleme_bildirim_metin, bekleyen))
                .setContentIntent(ac)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .build();
        nm.notify(BILDIRIM_KIMLIGI, n);
    }

    // ------------------------------------------------------------------ check

    /** The signed list → what this device can take. True when the list was read and trusted. */
    private boolean denetleIs() {
        synchronized (this) {
            mDenetleniyor = true;
            mDenetimHatasi = null;
        }
        haberVer();
        try {
            String yol = "kanal/" + GuncellemeSunucusu.KANAL + "/bildirim.json";
            byte[] liste = GuncellemeSunucusu.oku(yol, 1 << 20);
            byte[] imza = GuncellemeSunucusu.oku(yol + ".imza", 1024);
            if (!GuncellemeSunucusu.imzaDogru(liste, imza)) {
                return hata(mC.getString(R.string.guncelleme_imza_hatali));
            }
            GuncellemeBildirimi b = GuncellemeBildirimi.coz(liste);
            long gorulen = mTercih.getLong("sira", 0);
            if (b.sira < gorulen) return hata(mC.getString(R.string.guncelleme_eski_liste));
            mTercih.edit().putLong("sira", b.sira).putLong("son_denetim", System.currentTimeMillis()).apply();
            List<GuncellemeBildirimi.Oge> uygun = new ArrayList<>();
            for (GuncellemeBildirimi.Oge g : b.ogeler) {
                if (uygunMu(g)) uygun.add(g);
            }
            synchronized (this) {
                mSunulan.clear();
                mSunulan.addAll(uygun);
                // keep the state of updates still on offer, drop the rest
                Set<String> anahtarlar = new HashSet<>();
                for (GuncellemeBildirimi.Oge g : uygun) anahtarlar.add(g.anahtar());
                mDurum.keySet().retainAll(anahtarlar);
            }
            temizle(uygun);
            return true;
        } catch (Exception e) {
            Log.w(TAG, "denetim", e);
            return hata(mC.getString(R.string.guncelleme_ulasilamadi));
        } finally {
            synchronized (this) {
                mDenetleniyor = false;
            }
            haberVer();
        }
    }

    private boolean hata(String m) {
        synchronized (this) {
            mDenetimHatasi = m;
        }
        return false;
    }

    private long yapi() {
        return SystemProperties.getLong("ro.build.date.utc", 0);
    }

    private boolean uygunMu(GuncellemeBildirimi.Oge g) {
        if (g.enAzYapi > 0 && yapi() < g.enAzYapi) return false;
        switch (g.tur) {
            case GuncellemeBildirimi.TUR_SISTEM:
                return g.kimlik.equals(Build.DEVICE) && g.surum > yapi() && (g.taban == 0 || g.taban == yapi());
            case GuncellemeBildirimi.TUR_OZELLIK:
                return mTercih.getLong("ozellik." + g.kimlik, 0) < g.surum;
            default:
                return !DOKUNULMAZ.contains(g.kimlik) && kurulu(g.kimlik) < g.surum;
        }
    }

    /** Installed versionCode, -1 when not installed. */
    private long kurulu(String paket) {
        try {
            return mC.getPackageManager().getPackageInfo(paket, PackageManager.MATCH_ALL).getLongVersionCode();
        } catch (PackageManager.NameNotFoundException e) {
            return -1;
        }
    }

    // ------------------------------------------------------------------ download + install

    private void asama(GuncellemeBildirimi.Oge g, int a, float ilerleme, String hata) {
        synchronized (this) {
            Durum d = mDurum.get(g.anahtar());
            if (d == null) {
                d = new Durum();
                mDurum.put(g.anahtar(), d);
            }
            d.asama = a;
            d.ilerleme = ilerleme;
            d.hata = hata;
        }
        haberVer();
    }

    private void uygula(GuncellemeBildirimi.Oge g, boolean kullanici) {
        int simdi = durum(g).asama;
        if (simdi == KURULDU || simdi == YENIDEN_BASLAT) return;
        try {
            File f = indir(g);
            if (f == null) return; // stopped
            asama(g, KURULUYOR, 1f, null);
            switch (g.tur) {
                case GuncellemeBildirimi.TUR_UYGULAMA:
                    uygulamaKur(f, g.kimlik, g.surum, g.imzaSha256);
                    f.delete();
                    asama(g, KURULDU, 1f, null);
                    break;
                case GuncellemeBildirimi.TUR_OZELLIK:
                    ozellikUygula(g, f);
                    f.delete();
                    mTercih.edit().putLong("ozellik." + g.kimlik, g.surum).apply();
                    asama(g, KURULDU, 1f, null);
                    break;
                default:
                    if (!kullanici) return;
                    sistemKur(g, f);
                    break;
            }
        } catch (KullaniciHatasi e) {
            asama(g, HATA, 0f, e.getMessage());
        } catch (Exception e) {
            Log.w(TAG, "uygula " + g.anahtar(), e);
            asama(g, HATA, 0f, mC.getString(R.string.guncelleme_kurulamadi, String.valueOf(e.getMessage())));
        }
    }

    private static final class KullaniciHatasi extends Exception {
        KullaniciHatasi(String m) {
            super(m);
        }
    }

    private File klasor(GuncellemeBildirimi.Oge g) {
        // recovery reads system packages from /data/ota_package (system:cache); the rest stays private to us
        File k = g.tur == GuncellemeBildirimi.TUR_SISTEM
                ? new File("/data/ota_package") : new File(mC.getFilesDir(), "guncelleme");
        k.mkdirs();
        return k;
    }

    private File hedef(GuncellemeBildirimi.Oge g) {
        String ad = g.tur == GuncellemeBildirimi.TUR_SISTEM ? "loxy-" + g.surum + ".zip" : g.sha256 + ".dat";
        return new File(klasor(g), ad);
    }

    /** Downloads (resuming a partial file), checks size + SHA-256. Null when stopped. */
    private File indir(GuncellemeBildirimi.Oge g) throws Exception {
        File son = hedef(g);
        if (son.exists() && son.length() == g.boyut && sha256(son).equals(g.sha256)) return son;
        son.delete();
        File parca = new File(son.getPath() + ".part");
        StatFs fs = new StatFs(klasor(g).getPath());
        if (fs.getAvailableBytes() < g.boyut - parca.length() + (64L << 20)) {
            throw new KullaniciHatasi(mC.getString(R.string.guncelleme_yer_yok));
        }
        long var = parca.exists() ? parca.length() : 0;
        if (var > g.boyut) {
            parca.delete();
            var = 0;
        }
        asama(g, INIYOR, var / (float) g.boyut, null);
        if (var < g.boyut) {
            HttpsURLConnection h = GuncellemeSunucusu.ac(g.dosya, var);
            try {
                int kod = h.getResponseCode();
                boolean ekle = kod == 206;
                if (kod == 200) var = 0;
                else if (!ekle) throw new IOException("sunucu " + kod);
                try (InputStream in = h.getInputStream();
                        OutputStream o = new FileOutputStream(parca, ekle)) {
                    byte[] b = new byte[64 * 1024];
                    int n;
                    long son0 = 0;
                    while ((n = in.read(b)) > 0) {
                        if (mDur) return null;
                        o.write(b, 0, n);
                        var += n;
                        if (var > g.boyut) throw new IOException("fazla veri");
                        long simdi = System.nanoTime();
                        if (simdi - son0 > 100_000_000L) {
                            son0 = simdi;
                            asama(g, INIYOR, var / (float) g.boyut, null);
                        }
                    }
                }
            } finally {
                h.disconnect();
            }
        }
        asama(g, DOGRULANIYOR, 1f, null);
        if (parca.length() != g.boyut || !sha256(parca).equals(g.sha256)) {
            parca.delete();
            throw new KullaniciHatasi(mC.getString(R.string.guncelleme_dosya_bozuk));
        }
        if (!parca.renameTo(son)) throw new IOException("taşınamadı");
        return son;
    }

    /** Old downloads no longer on offer. */
    private void temizle(List<GuncellemeBildirimi.Oge> uygun) {
        Set<String> gerekli = new HashSet<>();
        for (GuncellemeBildirimi.Oge g : uygun) {
            gerekli.add(hedef(g).getName());
            gerekli.add(hedef(g).getName() + ".part");
        }
        for (String k : new String[] {new File(mC.getFilesDir(), "guncelleme").getPath(), "/data/ota_package"}) {
            File[] l = new File(k).listFiles();
            if (l == null) continue;
            for (File f : l) {
                String n = f.getName();
                boolean bizim = n.endsWith(".dat") || n.endsWith(".dat.part") || n.startsWith("loxy-");
                if (bizim && f.isFile() && !gerekli.contains(n)) f.delete();
            }
        }
    }

    private static String sha256(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(f)) {
            byte[] b = new byte[256 * 1024];
            int n;
            while ((n = in.read(b)) > 0) md.update(b, 0, n);
        }
        return hex(md.digest());
    }

    private static String hex(byte[] b) {
        StringBuilder s = new StringBuilder(b.length * 2);
        for (byte x : b) s.append(String.format("%02x", x & 0xff));
        return s.toString();
    }

    // ------------------------------------------------------------------ apps

    /**
     * Installs one APK in place. [paket]/[surum]/[imza] (any may be null/0 for an APK inside a feature pack, whose
     * whole zip was already matched against the signed list) are checked against the file itself first.
     */
    private void uygulamaKur(File apk, String paket, long surum, String imza) throws Exception {
        PackageManager pm = mC.getPackageManager();
        PackageInfo pi = pm.getPackageArchiveInfo(apk.getPath(), PackageManager.GET_SIGNING_CERTIFICATES);
        if (pi == null) throw new IOException("APK okunamadı");
        if (paket != null && !paket.equals(pi.packageName)) throw new IOException("paket adı tutmuyor");
        if (DOKUNULMAZ.contains(pi.packageName)) throw new IOException("çekirdek paket: " + pi.packageName);
        if (surum > 0 && pi.getLongVersionCode() != surum) throw new IOException("sürüm tutmuyor");
        if (imza != null) {
            boolean tutuyor = false;
            if (pi.signingInfo != null) {
                for (Signature s : pi.signingInfo.getApkContentsSigners()) {
                    if (hex(MessageDigest.getInstance("SHA-256").digest(s.toByteArray())).equals(imza)) {
                        tutuyor = true;
                    }
                }
            }
            if (!tutuyor) throw new IOException("imza sertifikası tutmuyor");
        }
        PackageInstaller yukleyici = pm.getPackageInstaller();
        PackageInstaller.SessionParams p =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        p.setAppPackageName(pi.packageName);
        p.setSize(apk.length());
        p.setInstallReason(PackageManager.INSTALL_REASON_POLICY);
        p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        int kimlik = yukleyici.createSession(p);
        final int[] sonuc = {PackageInstaller.STATUS_FAILURE};
        final String[] mesaj = {null};
        CountDownLatch bekle = new CountDownLatch(1);
        String eylem = KURULUM_EYLEMI + "." + kimlik;
        BroadcastReceiver alici = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                int s = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
                if (s == PackageInstaller.STATUS_PENDING_USER_ACTION) return; // not for the system uid
                sonuc[0] = s;
                mesaj[0] = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                bekle.countDown();
            }
        };
        mC.registerReceiver(alici, new IntentFilter(eylem), Context.RECEIVER_NOT_EXPORTED);
        try {
            try (PackageInstaller.Session s = yukleyici.openSession(kimlik)) {
                try (OutputStream o = s.openWrite("base.apk", 0, apk.length());
                        InputStream in = new FileInputStream(apk)) {
                    byte[] b = new byte[256 * 1024];
                    int n;
                    while ((n = in.read(b)) > 0) o.write(b, 0, n);
                    s.fsync(o);
                }
                PendingIntent pi2 = PendingIntent.getBroadcast(mC, kimlik,
                        new Intent(eylem).setPackage(mC.getPackageName()),
                        PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
                s.commit(pi2.getIntentSender());
            }
            if (!bekle.await(5, TimeUnit.MINUTES)) throw new IOException("kurulum yanıt vermedi");
        } finally {
            mC.unregisterReceiver(alici);
        }
        if (sonuc[0] != PackageInstaller.STATUS_SUCCESS) {
            throw new IOException(mesaj[0] != null ? mesaj[0] : "durum " + sonuc[0]);
        }
    }

    // ------------------------------------------------------------------ feature packs

    private void ozellikUygula(GuncellemeBildirimi.Oge g, File zip) throws Exception {
        File acik = new File(mC.getFilesDir(), "guncelleme/acik-" + g.kimlik);
        sil(acik);
        ac(zip, acik);
        JSONObject j = new JSONObject(new String(Files.readAllBytes(new File(acik, "ozellik.json").toPath()),
                StandardCharsets.UTF_8));
        if (!g.kimlik.equals(j.getString("kimlik")) || g.surum != j.getLong("surum")) {
            throw new IOException("ozellik.json listedeki ile tutmuyor");
        }
        try {
            JSONArray apk = j.optJSONArray("apk");
            for (int i = 0; apk != null && i < apk.length(); i++) {
                uygulamaKur(icinde(acik, apk.getString(i)), null, 0, null);
            }
            JSONArray katman = j.optJSONArray("katman");
            for (int i = 0; katman != null && i < katman.length(); i++) {
                uygulamaKur(icinde(acik, katman.getString(i)), null, 0, null);
            }
            JSONArray katmanAc = j.optJSONArray("katman_ac");
            if (katmanAc != null && katmanAc.length() > 0) {
                OverlayManager om = mC.getSystemService(OverlayManager.class);
                for (int i = 0; i < katmanAc.length(); i++) {
                    om.setEnabled(katmanAc.getString(i), true, UserHandle.SYSTEM);
                }
            }
            JSONObject ayar = j.optJSONObject("ayar");
            if (ayar != null) ayarlariYaz(ayar);
            File varlik = new File(acik, "varlik");
            if (varlik.isDirectory()) {
                File yer = new File(mC.getFilesDir(), "ozellik/" + g.kimlik);
                sil(yer);
                yer.getParentFile().mkdirs();
                if (!varlik.renameTo(yer)) throw new IOException("varlıklar taşınamadı");
            }
        } finally {
            sil(acik);
        }
    }

    /** Only Loxy's own settings (keys starting with "loxy_"); anything else in a pack is refused. */
    private void ayarlariYaz(JSONObject ayar) throws Exception {
        ContentResolver cr = mC.getContentResolver();
        for (String tablo : new String[] {"secure", "global", "system"}) {
            JSONObject t = ayar.optJSONObject(tablo);
            if (t == null) continue;
            for (Iterator<String> it = t.keys(); it.hasNext(); ) {
                String k = it.next();
                if (!k.startsWith("loxy_")) throw new IOException("izinsiz ayar: " + k);
                String v = t.isNull(k) ? null : t.get(k).toString();
                if (tablo.equals("secure")) Settings.Secure.putString(cr, k, v);
                else if (tablo.equals("global")) Settings.Global.putString(cr, k, v);
                else Settings.System.putString(cr, k, v);
            }
        }
    }

    private static File icinde(File kok, String ad) throws IOException {
        File f = new File(kok, ad);
        if (!f.getCanonicalPath().startsWith(kok.getCanonicalPath() + File.separator)) {
            throw new IOException("paket dışına yol: " + ad);
        }
        return f;
    }

    /** Unzips [zip] into [hedef]: no path outside it, at most 10 000 entries / 4 GB. */
    private static void ac(File zip, File hedef) throws IOException {
        hedef.mkdirs();
        long toplam = 0;
        int sayi = 0;
        try (ZipInputStream z = new ZipInputStream(new FileInputStream(zip))) {
            ZipEntry e;
            byte[] b = new byte[64 * 1024];
            while ((e = z.getNextEntry()) != null) {
                if (++sayi > 10000) throw new IOException("çok fazla dosya");
                File f = icinde(hedef, e.getName());
                if (e.isDirectory()) {
                    f.mkdirs();
                    continue;
                }
                f.getParentFile().mkdirs();
                try (OutputStream o = new FileOutputStream(f)) {
                    int n;
                    while ((n = z.read(b)) > 0) {
                        toplam += n;
                        if (toplam > (4L << 30)) throw new IOException("çok büyük");
                        o.write(b, 0, n);
                    }
                }
            }
        }
    }

    private static void sil(File f) {
        if (f.isDirectory()) {
            File[] l = f.listFiles();
            if (l != null) for (File x : l) sil(x);
        }
        f.delete();
    }

    // ------------------------------------------------------------------ system packages

    private void sistemKur(GuncellemeBildirimi.Oge g, File f) throws Exception {
        for (String b : g.dokunur) {
            if (!IZINLI_BOLUM.contains(b)) throw new KullaniciHatasi(mC.getString(R.string.guncelleme_bolum_yasak));
        }
        if (!SystemProperties.getBoolean("persist.loxy.ota.sistem", false)) {
            throw new KullaniciHatasi(mC.getString(R.string.guncelleme_sistem_kapali));
        }
        RecoverySystem.verifyPackage(f, null, null);
        RecoverySystem.processPackage(mC, f, null);
        asama(g, YENIDEN_BASLAT, 1f, null);
        RecoverySystem.installPackage(mC, f);
    }
}
