/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services.guncelleme;

import android.app.AlarmManager;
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
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Icon;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.PowerManager;
import android.os.Process;
import android.os.RecoverySystem;
import android.os.StatFs;
import android.os.SystemProperties;
import android.os.UserHandle;
import android.provider.Settings;
import android.telecom.TelecomManager;
import android.text.format.Formatter;
import android.util.Log;

import com.loxy.common.LoxyColors;
import com.loxy.parca.ParcaSembol;
import com.loxy.services.R;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Loxy updates, all three kinds through one channel of the Loxy update server ({@link GuncellemeSunucusu}):
 * <ul>
 *   <li><b>uygulama</b>: Loxy apps (APK) — installed in place through PackageInstaller (this process is the system
 *       uid: no prompt), only after the file's SHA-256 matches the signed list and its signing certificate matches
 *       the one the list names;</li>
 *   <li><b>ozellik</b>: a feature pack (zip + ozellik.json): APKs, overlays to install and switch on, Loxy settings
 *       (only keys starting with "loxy_") and files for Loxy components;</li>
 *   <li><b>sistem</b>: a system package for this device, the way Android has always done it: downloaded, handed to
 *       recovery, which checks its signature and runs the installer in it (native/kur). It writes the system partition
 *       and nothing else (boot is shared with the iOS dual boot), and only where persist.loxy.ota.sistem says that this
 *       phone's recovery can do it. What became of it is read after the restart ({@link #acilista}).</li>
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
    /** A system package that is here, checked, and waits for the user's restart. */
    static final int INDI = 7;

    /** Download by itself, on Wi-Fi and on the charger. */
    static final String AYAR_INDIR = "loxy_guncelleme_indir";
    /** Ask before an app is updated; a system package always asks. */
    static final String AYAR_SOR = "loxy_guncelleme_sor";
    /** When a downloaded system package goes in: whenever the user says so, in the coming night, at a time of their own. */
    static final int PLAN_YOK = 0;
    static final int PLAN_GECE = 1;
    static final int PLAN_SAAT = 2;
    /** The phone is in use or its battery is low: looked at again after this long, and at a chosen time no longer than that. */
    private static final long YENIDEN_BAK = 10L * 60 * 1000;
    private static final long EN_GEC = 3L * 60 * 60 * 1000;
    /** No restart this shortly before an alarm rings. */
    private static final long ALARM_PAYI = 30L * 60 * 1000;
    private static final int GECMIS_BOYU = 20;

    /** Read by Settings (LoxyUpdateRowController). */
    private static final String BEKLEYEN = "loxy_guncelleme_bekleyen";

    private static final String KANAL_BILDIRIM = "loxy_guncelleme";
    private static final int BILDIRIM_KIMLIGI = 0x4C6F78;
    private static final String KURULUM_EYLEMI = "com.loxy.services.guncelleme.KURULUM";

    /**
     * Where a system package waits for recovery: a folder without encryption (init.loxy.rc), so that recovery can read its
     * blocks. In an encrypted one Android would write them out plain under the mounted data partition.
     */
    private static final String SISTEM_KLASORU = "/data/loxy_ota";
    private static final File SON_KURULUM = new File("/cache/recovery/last_install");
    /** The least a phone off the charger must have before it restarts into an installation. */
    private static final int EN_AZ_PIL = 30;
    /** Core persistent packages an update never replaces while running. */
    private static final Set<String> DOKUNULMAZ = new HashSet<>(Arrays.asList(
            "android", "com.android.systemui", "com.android.phone", "com.android.providers.settings",
            "com.android.networkstack", "com.android.permissioncontroller", "com.android.shell"));

    /** State of one update. */
    static final class Durum {
        int asama = HAZIR;
        float ilerleme;
        /** Seconds until the download is there at the speed of the last moments; -1 = not known yet. */
        long kalan = -1;
        String hata;
    }

    /** What became of the last system update, until the next one. */
    static final class Sonuc {
        boolean oldu;
        long zaman;
        String neden;
    }

    /** A system this phone has run: since when, and what its update was called and brought (null: written from a computer). */
    static final class Gecmis {
        long yapi;
        long zaman;
        String baslik;
        String notlar;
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
        mIs.post(this::sakliListe);
    }

    /** After every start of the phone: what became of the update it restarted for, and what is still planned. */
    public static void acilista(Context c) {
        GuncellemeYoneticisi y = al(c);
        y.mIs.post(() -> {
            y.sonucuOku();
            // a system written from a computer has no name and no notes, but the day it came is known
            y.gecmiseYaz(null, null);
            y.saatiKur();
        });
    }

    /** {@link GuncellemeSaati}: the planned time has come. */
    static void vakit(Context c) {
        GuncellemeYoneticisi y = al(c);
        PowerManager.WakeLock u = c.getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "loxy:guncelleme-vakti");
        u.acquire(60_000);
        y.mIs.post(() -> {
            try {
                y.planVakti();
            } finally {
                if (u.isHeld()) u.release();
            }
        });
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
            k.kalan = d.kalan;
            k.hata = d.hata;
        }
        return k;
    }

    /** The newest system package on offer, null when the phone has the newest. */
    synchronized GuncellemeBildirimi.Oge sistem() {
        GuncellemeBildirimi.Oge en = null;
        for (GuncellemeBildirimi.Oge g : mSunulan) {
            if (g.tur == GuncellemeBildirimi.TUR_SISTEM && (en == null || g.surum > en.surum)) en = g;
        }
        return en;
    }

    /** Null when the last start had nothing to do with an update, or the user has seen its end. */
    Sonuc sonuc() {
        if (!mTercih.contains("sonuc_zaman")) return null;
        Sonuc s = new Sonuc();
        s.oldu = mTercih.getBoolean("sonuc_oldu", false);
        s.zaman = mTercih.getLong("sonuc_zaman", 0);
        s.neden = mTercih.getString("sonuc_neden", null);
        return s;
    }

    void sonucGoruldu() {
        mTercih.edit().remove("sonuc_zaman").remove("sonuc_oldu").remove("sonuc_neden").apply();
        haberVer();
    }

    /** The systems this phone has run, the running one first. */
    List<Gecmis> gecmis() {
        List<Gecmis> l = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(mTercih.getString("gecmis", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Gecmis g = new Gecmis();
                g.yapi = o.getLong("yapi");
                g.zaman = o.getLong("zaman");
                g.baslik = o.has("baslik") ? o.getString("baslik") : null;
                g.notlar = o.has("notlar") ? o.getString("notlar") : null;
                l.add(g);
            }
        } catch (JSONException e) {
            Log.w(TAG, "geçmiş", e);
        }
        return l;
    }

    /** How the running system came; null until the phone has been started with it once. */
    Gecmis sonKurulan() {
        List<Gecmis> l = gecmis();
        return l.isEmpty() || l.get(0).yapi != yapi() ? null : l.get(0);
    }

    /** The running system, from now on the first of {@link #gecmis}; nothing when it already is. */
    private void gecmiseYaz(String baslik, String notlar) {
        List<Gecmis> l = gecmis();
        if (!l.isEmpty() && l.get(0).yapi == yapi()) return;
        Gecmis bu = new Gecmis();
        bu.yapi = yapi();
        bu.zaman = System.currentTimeMillis();
        bu.baslik = baslik;
        bu.notlar = notlar;
        l.add(0, bu);
        JSONArray a = new JSONArray();
        try {
            for (Gecmis g : l.subList(0, Math.min(l.size(), GECMIS_BOYU))) {
                a.put(new JSONObject().put("yapi", g.yapi).put("zaman", g.zaman).put("baslik", g.baslik).put("notlar", g.notlar));
            }
        } catch (JSONException e) {
            Log.w(TAG, "geçmiş", e);
            return;
        }
        mTercih.edit().putString("gecmis", a.toString()).apply();
    }

    /** When the running system was made. */
    long yapiZamani() {
        return yapi() * 1000;
    }

    // ------------------------------------------------------------------ when it is installed

    /** Downloaded packages go in at night by themselves; otherwise the user is asked. */
    boolean geceKurar() {
        return mTercih.getBoolean("gece_kur", false);
    }

    void geceKur(boolean gece) {
        mTercih.edit().putBoolean("gece_kur", gece).apply();
        mIs.post(() -> {
            GuncellemeBildirimi.Oge g = sistem();
            if (gece && plan() == PLAN_YOK && g != null && durum(g).asama == INDI) planla(PLAN_GECE, 0);
            else if (!gece && plan() == PLAN_GECE) planla(PLAN_YOK, 0);
            else haberVer();
        });
    }

    /** The night's beginning and end, minutes of the day. */
    int geceBasi() {
        return mTercih.getInt("gece_bas", 2 * 60);
    }

    int geceSonu() {
        return mTercih.getInt("gece_son", 5 * 60);
    }

    void geceyiAyarla(int bas, int son) {
        mTercih.edit().putInt("gece_bas", bas).putInt("gece_son", son).apply();
        mIs.post(this::saatiKur);
        haberVer();
    }

    int plan() {
        return mTercih.getInt("plan", PLAN_YOK);
    }

    /** The chosen time of {@link #PLAN_SAAT}. */
    long planZamani() {
        return mTercih.getLong("plan_zaman", 0);
    }

    /** The downloaded package goes in at [zaman] ({@link #PLAN_SAAT}) or in the coming night; {@link #PLAN_YOK}: not by itself. */
    void planla(int plan, long zaman) {
        mTercih.edit().putInt("plan", plan).putLong("plan_zaman", zaman).apply();
        mIs.post(() -> {
            saatiKur();
            bildir();
        });
        haberVer();
    }

    /** One alarm for what is planned; none when nothing is. */
    private void saatiKur() {
        int plan = plan();
        if (plan == PLAN_YOK) saatiKur(0);
        else saatiKur(plan == PLAN_SAAT ? planZamani() : geceZamani());
    }

    private void saatiKur(long zaman) {
        AlarmManager am = mC.getSystemService(AlarmManager.class);
        PendingIntent pi = PendingIntent.getBroadcast(mC, 0, new Intent(mC, GuncellemeSaati.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        if (zaman == 0) am.cancel(pi);
        else am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, Math.max(zaman, System.currentTimeMillis() + 5000), pi);
    }

    /** The next moment inside the night: now, or when it begins. */
    private long geceZamani() {
        Calendar c = Calendar.getInstance();
        if (geceMi(c)) return c.getTimeInMillis();
        long simdi = c.getTimeInMillis();
        c.set(Calendar.HOUR_OF_DAY, geceBasi() / 60);
        c.set(Calendar.MINUTE, geceBasi() % 60);
        c.set(Calendar.SECOND, 0);
        if (c.getTimeInMillis() <= simdi) c.add(Calendar.DAY_OF_MONTH, 1);
        return c.getTimeInMillis();
    }

    private boolean geceMi(Calendar c) {
        int dk = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
        int bas = geceBasi();
        int son = geceSonu();
        // a night that goes over midnight ends on the smaller number
        return bas < son ? dk >= bas && dk < son : dk >= bas || dk < son;
    }

    /** Installs what is planned if nobody would notice, otherwise tries again a little later. */
    private void planVakti() {
        int plan = plan();
        if (plan == PLAN_YOK) return;
        GuncellemeBildirimi.Oge g = sistem();
        if (g == null || durum(g).asama != INDI) {
            planla(PLAN_YOK, 0);
            return;
        }
        long simdi = System.currentTimeMillis();
        if (plan == PLAN_SAAT && simdi - planZamani() > EN_GEC) {
            // the phone was in use all that time: from here on it asks again
            planla(PLAN_YOK, 0);
            return;
        }
        boolean gece = plan != PLAN_GECE || geceMi(Calendar.getInstance());
        if (gece && bosta(plan == PLAN_GECE)) sistemKur(g);
        else saatiKur(gece ? simdi + YENIDEN_BAK : geceZamani());
    }

    /** Nobody is using the phone, nothing plays, no call, no alarm about to ring, and power enough. */
    private boolean bosta(boolean sarjda) {
        if (mC.getSystemService(PowerManager.class).isInteractive() || !pilYeter() || sarjda && !takili()) return false;
        TelecomManager tm = mC.getSystemService(TelecomManager.class);
        if (tm != null && tm.isInCall()) return false;
        if (mC.getSystemService(AudioManager.class).isMusicActive()) return false;
        AlarmManager.AlarmClockInfo a = mC.getSystemService(AlarmManager.class).getNextAlarmClock();
        long kalan = a == null ? Long.MAX_VALUE : a.getTriggerTime() - System.currentTimeMillis();
        return kalan < 0 || kalan > ALARM_PAYI;
    }

    /** On the charger, whether or not the battery still takes something. */
    private boolean takili() {
        Intent i = mC.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        return i != null && i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
    }

    /** The connection of the moment is paid for by what it carries. */
    boolean olculu() {
        ConnectivityManager cm = mC.getSystemService(ConnectivityManager.class);
        return cm == null || cm.isActiveNetworkMetered();
    }

    boolean pilYeter() {
        BatteryManager p = mC.getSystemService(BatteryManager.class);
        return p == null || p.isCharging() || p.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) >= EN_AZ_PIL;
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

    /** The servers the user can choose from: Loxy's own first, then those the user added. */
    List<String> sunucular() {
        Set<String> l = new LinkedHashSet<>();
        l.add(GuncellemeSunucusu.VARSAYILAN_ADRES);
        for (String s : mTercih.getString("sunucular", "").split("\n")) if (!s.isEmpty()) l.add(s);
        return new ArrayList<>(l);
    }

    /** The one that is asked. */
    String sunucu() {
        String s = mTercih.getString("sunucu", GuncellemeSunucusu.VARSAYILAN_ADRES);
        return sunucular().contains(s) ? s : GuncellemeSunucusu.VARSAYILAN_ADRES;
    }

    /** Takes [adres] (added when it is new) and looks there at once; what the last one offered is no longer on offer. */
    void sunucuSec(String adres) {
        List<String> l = sunucular();
        if (!l.contains(adres)) l.add(adres);
        sunuculariYaz(l, adres);
    }

    /** Forgets a server the user added; Loxy's own always stays. */
    void sunucuSil(String adres) {
        List<String> l = sunucular();
        l.remove(adres);
        sunuculariYaz(l, sunucu().equals(adres) ? GuncellemeSunucusu.VARSAYILAN_ADRES : sunucu());
    }

    private void sunuculariYaz(List<String> l, String secili) {
        boolean ayni = secili.equals(sunucu());
        l.remove(GuncellemeSunucusu.VARSAYILAN_ADRES);
        mTercih.edit().putString("sunucular", String.join("\n", l)).putString("sunucu", secili).apply();
        if (ayni) {
            haberVer();
            return;
        }
        durdur();
        mIs.post(() -> {
            synchronized (this) {
                mSunulan.clear();
                mDurum.values().removeIf(d -> d.asama != KURULDU && d.asama != YENIDEN_BASLAT);
            }
            denetleIs();
        });
    }

    /** The number on the row of Settings' first page: what is on offer and not installed. */
    private void bekleyeniYaz() {
        int n = 0;
        synchronized (this) {
            for (GuncellemeBildirimi.Oge g : mSunulan) {
                Durum d = mDurum.get(g.anahtar());
                if (d == null || d.asama != KURULDU) n++;
            }
        }
        if (Settings.Secure.getInt(mC.getContentResolver(), BEKLEYEN, 0) != n) Settings.Secure.putInt(mC.getContentResolver(), BEKLEYEN, n);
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

    /** Downloads it; an app or a feature is installed at once, a system package then waits for {@link #sistemiKur}. */
    void kur(GuncellemeBildirimi.Oge g) {
        mIs.post(() -> uygula(g));
    }

    /** Every app and feature on offer. */
    void uygulamalariKur() {
        mIs.post(() -> {
            for (GuncellemeBildirimi.Oge g : sunulan()) {
                if (mDur) return;
                if (g.tur != GuncellemeBildirimi.TUR_SISTEM) uygula(g);
            }
        });
    }

    /** Restarts the phone into the installation of [g], which has been downloaded. */
    void sistemiKur(GuncellemeBildirimi.Oge g) {
        mIs.post(() -> sistemKur(g));
    }

    // ------------------------------------------------------------------ the periodic job

    /** From the job (worker of the job, blocking): check, then quietly take what the user allowed. */
    void otomatik(Runnable bitti) {
        mIs.post(() -> {
            try {
                if (!denetleIs()) return;
                BatteryManager pil = mC.getSystemService(BatteryManager.class);
                boolean uygun = !olculu() && pil != null && pil.isCharging();
                boolean kalan = false;
                for (GuncellemeBildirimi.Oge g : sunulan()) {
                    if (mDur) return;
                    // a system package only comes down: when it is installed is always the user's decision
                    boolean izinli = g.tur == GuncellemeBildirimi.TUR_SISTEM ? ayar(AYAR_INDIR, true)
                            : !ayar(AYAR_SOR, true) && (g.tur != GuncellemeBildirimi.TUR_UYGULAMA || kurulu(g.kimlik) >= 0);
                    if (!izinli) continue;
                    if (uygun) uygula(g);
                    else kalan = true;
                }
                // the rest comes as soon as the phone is on Wi-Fi and on the charger
                if (kalan) GuncellemeIsi.indirmeyiPlanla(mC);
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

    /** A quiet notification while something waits for the user; none when everything is current. */
    private void bildir() {
        GuncellemeBildirimi.Oge s = sistem();
        if (s != null) {
            boolean indi = durum(s).asama == INDI;
            if (indi && plan() == PLAN_GECE) {
                bildir(mC.getString(R.string.guncelleme_planli_gece), mC.getString(R.string.guncelleme_bildirim_gece_alt), -1);
                return;
            }
            bildir(mC.getString(indi ? R.string.guncelleme_bildirim_hazir : R.string.guncelleme_bildirim_var),
                    indi ? mC.getString(R.string.guncelleme_bildirim_hazir_alt)
                            : mC.getString(R.string.guncelleme_bildirim_var_alt, s.baslik, Formatter.formatShortFileSize(mC, s.boyut)), -1);
            return;
        }
        int bekleyen = 0;
        for (GuncellemeBildirimi.Oge g : sunulan()) if (durum(g).asama != KURULDU) bekleyen++;
        if (bekleyen > 0) {
            bildir(mC.getResources().getQuantityString(R.plurals.guncelleme_bildirim_uygulama, bekleyen, bekleyen), null, -1);
            return;
        }
        NotificationManager nm = mC.getSystemService(NotificationManager.class);
        if (nm != null) nm.cancel(BILDIRIM_KIMLIGI);
    }

    /** [yuzde] -1: something to know; otherwise a download that is under way. */
    private void bildir(String baslik, String metin, int yuzde) {
        NotificationManager nm = mC.getSystemService(NotificationManager.class);
        if (nm == null) return;
        nm.createNotificationChannel(new NotificationChannel(KANAL_BILDIRIM,
                mC.getString(R.string.guncelleme_bildirim_kanal), NotificationManager.IMPORTANCE_LOW));
        // straight to what it is about, with the update page behind it
        boolean sistem = sistem() != null || sonuc() != null;
        PendingIntent ac = PendingIntent.getActivities(mC, 0, new Intent[] {
                new Intent(mC, GuncellemeEkrani.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP),
                new Intent(mC, sistem ? GuncellemeAkisi.class : GuncellemeUygulamalari.class)},
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder n = new Notification.Builder(mC, KANAL_BILDIRIM)
                .setSmallIcon(simge())
                .setContentTitle(baslik)
                .setContentText(metin)
                .setContentIntent(ac)
                .setAutoCancel(yuzde < 0)
                .setOngoing(yuzde >= 0)
                .setOnlyAlertOnce(true);
        if (yuzde >= 0) n.setCategory(Notification.CATEGORY_PROGRESS).setProgress(100, yuzde, false);
        nm.notify(BILDIRIM_KIMLIGI, n.build());
    }

    /** Loxy's own update symbol, white on nothing as the status bar wants it. */
    private Icon simge() {
        int boy = Math.round(24 * mC.getResources().getDisplayMetrics().density);
        Bitmap b = Bitmap.createBitmap(boy, boy, Bitmap.Config.ARGB_8888);
        ParcaSembol s = ParcaSembol.of(ParcaSembol.GUNCELLEME, ParcaSembol.Agirlik.YARI_KALIN);
        s.setTint(0xFFFFFFFF);
        s.setBounds(0, 0, boy, boy);
        s.draw(new Canvas(b));
        return Icon.createWithBitmap(b);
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
            String sunucu = sunucu();
            byte[] liste = GuncellemeSunucusu.oku(sunucu, yol, 1 << 20);
            byte[] imza = GuncellemeSunucusu.oku(sunucu, yol + ".imza", 1024);
            if (!GuncellemeSunucusu.imzaDogru(liste, imza)) {
                return hata(mC.getString(R.string.guncelleme_imza_hatali));
            }
            GuncellemeBildirimi b = GuncellemeBildirimi.coz(liste);
            long gorulen = mTercih.getLong("sira", 0);
            if (b.sira < gorulen) return hata(mC.getString(R.string.guncelleme_eski_liste));
            mTercih.edit().putLong("sira", b.sira).putLong("son_denetim", System.currentTimeMillis()).apply();
            Files.write(listeDosyasi().toPath(), liste);
            temizle(sun(b));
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

    /** What of the list [b] is something for this phone, from now on what is on offer. */
    private List<GuncellemeBildirimi.Oge> sun(GuncellemeBildirimi b) {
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
            for (GuncellemeBildirimi.Oge g : uygun) {
                if (!mDurum.containsKey(g.anahtar())) mDurum.put(g.anahtar(), diskten(g));
            }
        }
        bekleyeniYaz();
        return uygun;
    }

    /** How far [g] came before the phone or this process was started again. */
    private Durum diskten(GuncellemeBildirimi.Oge g) {
        Durum d = new Durum();
        File son = hedef(g);
        if (g.tur == GuncellemeBildirimi.TUR_SISTEM && son.length() == g.boyut && g.sha256.equals(mTercih.getString("inen", null))) {
            d.asama = INDI;
            d.ilerleme = 1f;
        } else {
            d.ilerleme = Math.min(1f, new File(son.getPath() + ".part").length() / (float) g.boyut);
        }
        return d;
    }

    /** Our own storage: it is there before the first unlock, and nobody else writes it. */
    private File listeDosyasi() {
        return new File(mC.getFilesDir(), "guncelleme-liste.json");
    }

    /** The last list that was read and trusted, so that a downloaded update is still on offer without a connection. */
    private void sakliListe() {
        try {
            if (listeDosyasi().exists()) sun(GuncellemeBildirimi.coz(Files.readAllBytes(listeDosyasi().toPath())));
        } catch (Exception e) {
            Log.w(TAG, "saklı liste", e);
        }
        haberVer();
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
            d.kalan = -1;
            d.hata = hata;
        }
        haberVer();
    }

    private void uygula(GuncellemeBildirimi.Oge g) {
        int simdi = durum(g).asama;
        if (simdi == KURULDU || simdi == INDI || simdi == YENIDEN_BASLAT) return;
        PowerManager.WakeLock uyanik = uyanikKal();
        WifiManager.WifiLock wifi = mC.getSystemService(WifiManager.class)
                .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "loxy:guncelleme");
        wifi.acquire();
        try {
            File f = indir(g);
            if (f == null) { // stopped: what has come stays, the next start goes on from there
                asama(g, HAZIR, new File(hedef(g).getPath() + ".part").length() / (float) g.boyut, null);
                bildir();
                return;
            }
            if (g.tur == GuncellemeBildirimi.TUR_SISTEM) {
                asama(g, INDI, 1f, null);
                if (geceKurar()) planla(PLAN_GECE, 0);
                else bildir();
                return;
            }
            asama(g, KURULUYOR, 1f, null);
            if (g.tur == GuncellemeBildirimi.TUR_UYGULAMA) {
                uygulamaKur(f, g.kimlik, g.surum, g.imzaSha256);
            } else {
                ozellikUygula(g, f);
                mTercih.edit().putLong("ozellik." + g.kimlik, g.surum).apply();
            }
            f.delete();
            asama(g, KURULDU, 1f, null);
            bekleyeniYaz();
        } catch (KullaniciHatasi e) {
            asama(g, HATA, 0f, e.getMessage());
        } catch (Exception e) {
            Log.w(TAG, "uygula " + g.anahtar(), e);
            asama(g, HATA, 0f, mC.getString(R.string.guncelleme_kurulamadi, String.valueOf(e.getMessage())));
        } finally {
            wifi.release();
            uyanik.release();
            // a download that failed leaves no bar behind
            if (durum(g).asama == HATA) bildir();
        }
    }

    /** The processor stays awake while something comes down or is made ready; six hours at most, whatever happens. */
    private PowerManager.WakeLock uyanikKal() {
        PowerManager.WakeLock u = mC.getSystemService(PowerManager.class)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "loxy:guncelleme");
        u.setReferenceCounted(false);
        u.acquire(6L * 60 * 60 * 1000);
        return u;
    }

    private static final class KullaniciHatasi extends Exception {
        KullaniciHatasi(String m) {
            super(m);
        }
    }

    private File klasor(GuncellemeBildirimi.Oge g) {
        File k = g.tur == GuncellemeBildirimi.TUR_SISTEM
                ? new File(SISTEM_KLASORU) : new File(mC.getFilesDir(), "guncelleme");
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
        if (son.exists() && son.length() == g.boyut) {
            asama(g, DOGRULANIYOR, 1f, null);
            if (sha256(son).equals(g.sha256)) {
                mTercih.edit().putString("inen", g.sha256).apply();
                return son;
            }
        }
        son.delete();
        File parca = new File(son.getPath() + ".part");
        StatFs fs = new StatFs(klasor(g).getPath());
        long eksik = g.boyut - parca.length() + (64L << 20) - fs.getAvailableBytes();
        if (eksik > 0) {
            throw new KullaniciHatasi(mC.getString(R.string.guncelleme_yer_yok, Formatter.formatShortFileSize(mC, eksik)));
        }
        if (parca.length() > g.boyut) parca.delete();
        asama(g, INIYOR, parca.length() / (float) g.boyut, null);
        // a connection that breaks is taken up again where it broke; five times without a single byte is a real end
        for (int bos = 0; parca.length() < g.boyut; ) {
            long once = parca.length();
            try {
                if (!indirParca(g, parca)) return null;
            } catch (IOException e) {
                Log.w(TAG, "indirme koptu", e);
            }
            if (parca.length() >= g.boyut) break;
            bos = parca.length() > once ? 0 : bos + 1;
            if (bos == 5) throw new KullaniciHatasi(mC.getString(R.string.guncelleme_koptu));
            for (int i = 0; i < 10 << bos; i++) {
                if (mDur) return null;
                Thread.sleep(200);
            }
        }
        asama(g, DOGRULANIYOR, 1f, null);
        if (parca.length() != g.boyut || !sha256(parca).equals(g.sha256)) {
            parca.delete();
            throw new KullaniciHatasi(mC.getString(R.string.guncelleme_dosya_bozuk));
        }
        if (!parca.renameTo(son)) throw new IOException("taşınamadı");
        mTercih.edit().putString("inen", g.sha256).apply();
        return son;
    }

    /** One connection's worth of [g] at the end of [parca]. False when it was stopped. */
    private boolean indirParca(GuncellemeBildirimi.Oge g, File parca) throws IOException, java.security.GeneralSecurityException {
        long var = parca.length();
        HttpURLConnection h = GuncellemeSunucusu.ac(sunucu(), g.dosya, var);
        try {
            int kod = h.getResponseCode();
            boolean ekle = kod == 206;
            if (kod == 200) var = 0;
            else if (!ekle) throw new IOException("sunucu " + kod);
            try (InputStream in = h.getInputStream();
                    FileOutputStream o = new FileOutputStream(parca, ekle)) {
                byte[] b = new byte[64 * 1024];
                int n;
                long gosterilen = 0;
                long olcum = System.nanoTime();
                long olcumde = var;
                float hiz = 0f; // bytes a second, smoothed
                while ((n = in.read(b)) > 0) {
                    if (mDur) return false;
                    o.write(b, 0, n);
                    var += n;
                    if (var > g.boyut) throw new IOException("fazla veri");
                    long simdi = System.nanoTime();
                    if (simdi - olcum > 1_000_000_000L) {
                        float yeni = (var - olcumde) * 1e9f / (simdi - olcum);
                        hiz = hiz == 0f ? yeni : hiz * 0.85f + yeni * 0.15f;
                        olcum = simdi;
                        olcumde = var;
                        iniyorBildir(g, var, hiz);
                    }
                    if (simdi - gosterilen > 100_000_000L) {
                        gosterilen = simdi;
                        iniyor(g, var, hiz);
                    }
                }
                o.getFD().sync();
            }
        } finally {
            h.disconnect();
        }
        return true;
    }

    private void iniyor(GuncellemeBildirimi.Oge g, long var, float hiz) {
        synchronized (this) {
            Durum d = mDurum.get(g.anahtar());
            if (d == null) return;
            d.asama = INIYOR;
            d.ilerleme = var / (float) g.boyut;
            d.kalan = hiz > 1f ? (long) ((g.boyut - var) / hiz) : -1;
        }
        haberVer();
    }

    /** A system package takes a while: how far it is stands among the notifications too. */
    private void iniyorBildir(GuncellemeBildirimi.Oge g, long var, float hiz) {
        if (g.tur != GuncellemeBildirimi.TUR_SISTEM) return;
        int yuzde = (int) (var * 100 / g.boyut);
        bildir(mC.getString(R.string.guncelleme_bildirim_iniyor), inen(mC, g, var, hiz > 1f ? (long) ((g.boyut - var) / hiz) : -1), yuzde);
    }

    /** "610 MB / 1,42 GB, 4 dakika kaldı" */
    static String inen(Context c, GuncellemeBildirimi.Oge g, long var, long kalan) {
        String s = c.getString(R.string.guncelleme_inen, Formatter.formatShortFileSize(c, var), Formatter.formatShortFileSize(c, g.boyut));
        if (kalan < 0) return s;
        return s + ", " + (kalan < 60 ? c.getString(R.string.guncelleme_kalan_az)
                : c.getString(R.string.guncelleme_kalan_dk, (kalan + 30) / 60));
    }

    /** Old downloads no longer on offer. */
    private void temizle(List<GuncellemeBildirimi.Oge> uygun) {
        Set<String> gerekli = new HashSet<>();
        for (GuncellemeBildirimi.Oge g : uygun) {
            gerekli.add(hedef(g).getName());
            gerekli.add(hedef(g).getName() + ".part");
        }
        // the last folder is where builds before 35 put a system package
        for (String k : new String[] {new File(mC.getFilesDir(), "guncelleme").getPath(), SISTEM_KLASORU, "/data/ota_package"}) {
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

    /** Hands the downloaded package to recovery and restarts into it. */
    private void sistemKur(GuncellemeBildirimi.Oge g) {
        if (durum(g).asama != INDI) return;
        PowerManager.WakeLock uyanik = uyanikKal();
        boolean planli = plan() != PLAN_YOK;
        mTercih.edit().remove("plan").remove("plan_zaman").commit();
        saatiKur(0);
        try {
            for (String b : g.dokunur) {
                if (!"system".equals(b)) throw new KullaniciHatasi(mC.getString(R.string.guncelleme_bolum_yasak));
            }
            if (!SystemProperties.getBoolean("persist.loxy.ota.sistem", false)) {
                throw new KullaniciHatasi(mC.getString(R.string.guncelleme_sistem_kapali));
            }
            if (!pilYeter()) throw new KullaniciHatasi(mC.getString(R.string.guncelleme_pil_az));
            File f = hedef(g);
            asama(g, KURULUYOR, 0f, null);
            // where the file lies on the flash; recovery reads it from there and checks its signature before anything else
            RecoverySystem.processPackage(mC, f, p -> asama(g, KURULUYOR, p / 100f, null), mAna);
            SON_KURULUM.delete();
            mTercih.edit().putLong("kurulan", g.surum).putLong("onceki", yapi()).putString("kurulan_notlar", g.notlar)
                    .putString("kurulan_baslik", g.baslik).putString("kurulan_paket", paketYaz(g))
                    .remove("sonuc_zaman").remove("sonuc_oldu").remove("sonuc_neden").commit();
            // recovery and the boot animation show the update in the look that is chosen and in the phone's colour of today
            ekraniBildir();
            asama(g, YENIDEN_BASLAT, 1f, null);
            RecoverySystem.installPackage(mC, f, true);
        } catch (KullaniciHatasi e) {
            asama(g, HATA, 0f, e.getMessage());
        } catch (Exception e) {
            Log.w(TAG, "sistemKur", e);
            mTercih.edit().remove("kurulan").commit();
            asama(g, HATA, 0f, mC.getString(R.string.guncelleme_kurulamadi, String.valueOf(e.getMessage())));
        } finally {
            uyanik.release();
        }
        // nobody was looking when a planned one could not begin
        Durum d = durum(g);
        if (planli && d.asama == HATA) bildir(mC.getString(R.string.guncelleme_olmadi), d.hata, -1);
    }

    /** The first start after an installation: the running build tells whether it is the new one. */
    private void sonucuOku() {
        long yeni = mTercih.getLong("kurulan", 0);
        if (yeni == 0) return;
        boolean oldu = yapi() == yeni;
        String baslik = mTercih.getString("kurulan_baslik", null);
        String notlar = mTercih.getString("kurulan_notlar", null);
        String paket = mTercih.getString("kurulan_paket", null);
        SharedPreferences.Editor e = mTercih.edit().remove("kurulan").remove("onceki").remove("kurulan_notlar").remove("kurulan_baslik")
                .remove("kurulan_paket");
        // neither the new one nor the old one: somebody wrote another system from a computer, that is no failed update
        if (!oldu && yapi() != mTercih.getLong("onceki", 0)) {
            e.apply();
            return;
        }
        e.putBoolean("sonuc_oldu", oldu).putLong("sonuc_zaman", System.currentTimeMillis());
        String neden = null;
        if (oldu) {
            gecmiseYaz(baslik, notlar);
            e.remove("inen").putString("paket", paket);
        } else {
            boolean bozuk = kurtarmaNedeni().startsWith("paket_") || kurtarmaNedeni().equals("dizin_bozuk");
            neden = mC.getString(bozuk ? R.string.guncelleme_olmadi_bozuk : R.string.guncelleme_olmadi_eski);
            e.putString("sonuc_neden", neden);
            // the same broken file would fail the same way again
            if (bozuk) e.remove("inen");
        }
        e.commit();
        sakliListe();
        if (oldu) temizle(sunulan());
        bildir(mC.getString(oldu ? R.string.guncelleme_guncellendi : R.string.guncelleme_olmadi),
                oldu ? mC.getString(R.string.guncelleme_neler_yeni) : neden, -1);
    }

    // ------------------------------------------------------------------ for the curious (item 406.9)

    /** How the update screen looks: "nokta" (thousands of points) or "damla" (merging drops). */
    String ekran() {
        return "damla".equals(mTercih.getString("ekran", null)) ? "damla" : "nokta";
    }

    void ekran(String mod) {
        mTercih.edit().putString("ekran", mod).apply();
        ekraniBildir();
    }

    private void ekraniBildir() {
        SystemProperties.set("persist.loxy.guncelleme.sahne", ekranAyari(ekran()));
    }

    /** The look and the phone's main colour, as native/serit reads them: "nokta:0091ff". */
    static String ekranAyari(String mod) {
        return mod + String.format(java.util.Locale.ROOT, ":%06x", LoxyColors.pick(LoxyColors.BLUE, true) & 0xFFFFFF);
    }

    private static String paketYaz(GuncellemeBildirimi.Oge g) {
        try {
            return new JSONObject().put("surum", g.surum).put("taban", g.taban).put("baslik", g.baslik).put("boyut", g.boyut)
                    .put("sha256", g.sha256).put("dokunur", new JSONArray(Arrays.asList(g.dokunur))).toString();
        } catch (JSONException e) {
            Log.w(TAG, "paket", e);
            return null;
        }
    }

    /** The system package there is something to tell about: the one on offer, else the one this phone runs; null = neither. */
    GuncellemeBildirimi.Oge paket() {
        GuncellemeBildirimi.Oge g = sistem();
        String s = g == null ? mTercih.getString("paket", null) : null;
        if (s == null) return g;
        try {
            JSONObject o = new JSONObject(s);
            if (o.getLong("surum") != yapi()) return null;
            g = new GuncellemeBildirimi.Oge();
            g.tur = GuncellemeBildirimi.TUR_SISTEM;
            g.surum = o.getLong("surum");
            g.taban = o.getLong("taban");
            g.baslik = o.getString("baslik");
            g.boyut = o.getLong("boyut");
            g.sha256 = o.getString("sha256");
            JSONArray d = o.getJSONArray("dokunur");
            g.dokunur = new String[d.length()];
            for (int i = 0; i < g.dokunur.length; i++) g.dokunur[i] = d.getString(i);
            return g;
        } catch (JSONException e) {
            Log.w(TAG, "paket", e);
            return null;
        }
    }

    /** Compiles the apps now, as [profil] says; com.android.server.pm.LoxyDexPlan listens in the system server. */
    void derle(String profil) {
        Settings.Global.putString(mC.getContentResolver(), "loxy_derleme_simdi", profil + ":" + System.currentTimeMillis());
    }

    void derlemeyiDurdur() {
        Settings.Global.putString(mC.getContentResolver(), "loxy_derleme_simdi", "dur:" + System.currentTimeMillis());
    }

    /** "3/96 WhatsApp" while apps are compiled, otherwise "". */
    String derlemeHali() {
        return SystemProperties.get("sys.loxy.derleme");
    }

    /** The word our installer left in recovery's report; "" when it did not come that far. */
    private static String kurtarmaNedeni() {
        try {
            for (String s : Files.readAllLines(SON_KURULUM.toPath())) {
                int i = s.indexOf("loxy_sonuc: ");
                if (i >= 0) return s.substring(i + 12).trim();
            }
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "son kurulum okunamadı", e);
        }
        return "";
    }
}
