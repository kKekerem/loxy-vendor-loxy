/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.anaekran;

import android.app.ActivityOptions;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Person;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcelable;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The phone's real notifications, as Loxy's surfaces draw them (Stüdyo note 75 and the rule "SAHTE İSTEMİYORUM":
 * the lock screen showed "Elif: Kahveye geliyor musun?" and other made-up cards).
 *
 * <p>{@link EvBildirimDinleyici} hands every posted / removed notification here; each one is turned once, on a
 * background thread, into a {@link Bildirim}: the app's name and icon, who wrote (a conversation's last sender),
 * the text (the last message, the big text, the inbox's last line), the person's picture, a big picture, progress,
 * the actions. Media notifications are left to the music widget; group summaries are dropped when their children
 * are here; notifications with nothing to read are dropped.
 *
 * <p>Nothing is read before the user allows the app's notification access; until then {@link #hata()} says so and
 * {@link #izinIste} opens the very page where it is allowed.
 */
public final class EvBildirim extends EvVeri.EvKaynak {

    /** One notification, ready to draw. */
    public static final class Bildirim {
        public final String anahtar;
        public String paket;
        public String uygulama;
        public Drawable ikon;
        /** The app's accent (the notification's colour, 0 = none). */
        public int renk;
        public String baslik;
        public String metin;
        /** A conversation's last sender (null = not a conversation). */
        public String gonderen;
        /** The person's (or the sender's) picture. */
        public Bitmap resim;
        public Bitmap buyukResim;
        public long zaman;
        public boolean surekli;
        public boolean sessiz;
        public boolean kapatilabilir;
        boolean otomatikKapan;
        boolean ozet;
        String grup;
        /** How many messages / lines it carries (1 = one). */
        public int adet = 1;
        /** The app's own count on it ({@link Notification#number}; 0 = it gives none). */
        public int sayi;
        /** Whether its channel lets it show on the app icon (the system's ranking; true until known). */
        public boolean rozet = true;
        /** Progress 0..max, -1 = none; [belirsiz]: running without a known end. */
        public int ilerleme = -1;
        public int ilerlemeMax;
        public boolean belirsiz;
        public PendingIntent niyet;
        public final List<Eylem> eylemler = new ArrayList<>();
        public String kategori;

        Bildirim(String anahtar) {
            this.anahtar = anahtar;
        }

        /** "şimdi", "5 dk", "2 sa", "Dün", "8 Ara". */
        public String zamanMetni() {
            return EvBildirim.zamanMetni(zaman);
        }
    }

    /**
     * Cove (the user's PC bridge, com.cove.bridge) as it reports itself on its ongoing notification: the link,
     * the PC and its battery, what the PC plays, the file on its way (the {@code loxy.cove.*} extras).
     */
    public static final class Cove {
        /** Disconnected / Discovering / Connecting / Connected. */
        public String baglanti;
        public String yol;
        public String pc;
        public boolean pcPilli;
        public int pcPil = -1;
        public boolean pcSarjda;
        public String medyaBaslik;
        public String medyaSanatci;
        public String medyaKaynak;
        public boolean medyaCaliyor;
        public long medyaKonum;
        public long medyaSure;
        public String aktarimDosya;
        /** "up" (to the PC) / "down" (from it). */
        public String aktarimYon;
        public float aktarimIlerleme = -1f;
        public int yansitilan;
        String anahtar;

        public boolean bagli() {
            return "Connected".equals(baglanti);
        }

        /** "Bağlı", "Aranıyor", "Bağlanıyor", "Bağlı değil". */
        public String durumMetni() {
            if (baglanti == null) return "Bağlı değil";
            switch (baglanti) {
                case "Connected":
                    return "Bağlı";
                case "Connecting":
                    return "Bağlanıyor";
                case "Discovering":
                    return "Aranıyor";
                default:
                    return "Bağlı değil";
            }
        }
    }

    /** A notification's button. */
    public static final class Eylem {
        public final String ad;
        final PendingIntent niyet;
        /** Whether it wants typed text (a reply): opened as the app's own reply then. */
        public final boolean yazi;

        Eylem(String ad, PendingIntent niyet, boolean yazi) {
            this.ad = ad;
            this.niyet = niyet;
            this.yazi = yazi;
        }
    }

    // ------------------------------------------------------------------ the process-wide store

    private static final Object KILIT = new Object();
    private static final LinkedHashMap<String, Bildirim> HEPSI = new LinkedHashMap<>();
    private static final Map<String, Drawable> IKON = new HashMap<>();
    private static final Map<String, String> AD = new HashMap<>();
    private static final CopyOnWriteArrayList<Runnable> DINLEYEN = new CopyOnWriteArrayList<>();
    private static final Handler ANA = new Handler(Looper.getMainLooper());
    private static final ExecutorService IS = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "loxy-bildirim");
        t.setDaemon(true);
        return t;
    });
    private static volatile boolean sBagli;
    private static volatile Cove sCove;

    /** Cove's state now (null = Cove is not running or its notification is not readable). */
    public Cove cove() {
        return sCove;
    }

    /** The listener connected ([bagli]) with [l], or went away. */
    static void hepsi(Context c, StatusBarNotification[] l, boolean bagli) {
        hepsi(c, l, bagli, null);
    }

    /** As above, with each notification's "may show a badge" from the system's ranking (null = unknown). */
    static void hepsi(Context c, StatusBarNotification[] l, boolean bagli, Map<String, Boolean> rozet) {
        sBagli = bagli;
        IS.execute(() -> {
            LinkedHashMap<String, Bildirim> yeni = new LinkedHashMap<>();
            if (l != null) {
                for (StatusBarNotification s : l) {
                    Bildirim b = cevir(c, s);
                    if (b == null) continue;
                    if (rozet != null && rozet.containsKey(b.anahtar)) b.rozet = rozet.get(b.anahtar);
                    yeni.put(b.anahtar, b);
                }
            }
            Cove cv = null;
            if (l != null) {
                for (StatusBarNotification s : l) {
                    Cove k = coveOku(s);
                    if (k != null) cv = k;
                }
            }
            sCove = cv;
            synchronized (KILIT) {
                HEPSI.clear();
                HEPSI.putAll(yeni);
            }
            duyur();
        });
    }

    static void geldi(Context c, StatusBarNotification s) {
        geldi(c, s, true);
    }

    /** A notification came (or changed); [rozet]: its channel lets it show on the app icon. */
    static void geldi(Context c, StatusBarNotification s, boolean rozet) {
        sBagli = true;
        IS.execute(() -> {
            Cove k = coveOku(s);
            if (k != null) sCove = k;
            Bildirim b = cevir(c, s);
            if (b != null) b.rozet = rozet;
            synchronized (KILIT) {
                HEPSI.remove(s.getKey());
                if (b != null) HEPSI.put(b.anahtar, b);
            }
            duyur();
        });
    }

    /** The system re-ranked: which notifications may show a badge now. */
    static void rozetler(Map<String, Boolean> rozet) {
        IS.execute(() -> {
            boolean degisti = false;
            synchronized (KILIT) {
                for (Bildirim b : HEPSI.values()) {
                    Boolean v = rozet.get(b.anahtar);
                    if (v != null && v != b.rozet) {
                        b.rozet = v;
                        degisti = true;
                    }
                }
            }
            if (degisti) duyur();
        });
    }

    /**
     * The count each app shows on its icon: its notifications that may badge (ongoing ones, summaries with
     * children and the playing media leave it out), each as the app's own number or one.
     */
    public Map<String, Integer> rozetSayilari() {
        Map<String, Integer> m = new HashMap<>();
        for (Bildirim b : liste()) {
            if (b.surekli || !b.rozet) continue;
            m.merge(b.paket, b.sayi > 0 ? b.sayi : 1, Integer::sum);
        }
        return m;
    }

    static void gitti(String anahtar) {
        IS.execute(() -> {
            boolean vardi;
            synchronized (KILIT) {
                vardi = HEPSI.remove(anahtar) != null;
            }
            Cove cv = sCove;
            if (cv != null && anahtar.equals(cv.anahtar)) {
                sCove = null;
                vardi = true;
            }
            if (vardi) duyur();
        });
    }

    private static void duyur() {
        ANA.post(() -> {
            for (Runnable r : DINLEYEN) r.run();
        });
    }

    // ------------------------------------------------------------------ the source

    private final Runnable mDegisti = this::degisti;

    EvBildirim(EvVeri v) {
        super(v);
    }

    @Override
    void basla() {
        DINLEYEN.addIfAbsent(mDegisti);
        hata = erisimVar(c) ? null : "Bildirim erişimi yok";
        degisti();
    }

    @Override
    void dur() {
        DINLEYEN.remove(mDegisti);
    }

    @Override
    void yenile() {
        hata = erisimVar(c) ? null : "Bildirim erişimi yok";
        EvBildirimDinleyici d = EvBildirimDinleyici.bagli();
        if (d != null) {
            try {
                hepsi(c, d.getActiveNotifications(), true);
            } catch (RuntimeException e) {
                // the listener is being rebound
            }
        }
        degisti();
    }

    /** Whether the listener is connected now (access allowed and bound). */
    public boolean bagli() {
        return sBagli && EvBildirimDinleyici.bagli() != null;
    }

    /** The notifications to show, newest first: conversations and alerts before the silent ones. */
    public List<Bildirim> liste() {
        List<Bildirim> l;
        synchronized (KILIT) {
            l = new ArrayList<>(HEPSI.values());
        }
        // a summary stays only when none of its children is here
        Map<String, Integer> cocuk = new HashMap<>();
        for (Bildirim b : l) {
            if (!b.ozet && b.grup != null) cocuk.merge(b.paket + "/" + b.grup, 1, Integer::sum);
        }
        List<Bildirim> sonuc = new ArrayList<>();
        for (Bildirim b : l) {
            if (b.ozet && b.grup != null && cocuk.containsKey(b.paket + "/" + b.grup)) continue;
            sonuc.add(b);
        }
        Collections.sort(sonuc, (a, b) -> {
            if (a.sessiz != b.sessiz) return a.sessiz ? 1 : -1;
            return Long.compare(b.zaman, a.zaman);
        });
        return sonuc;
    }

    /** The notifications grouped by app (each group newest first; groups by their newest). */
    public List<List<Bildirim>> uygulamaya() {
        LinkedHashMap<String, List<Bildirim>> g = new LinkedHashMap<>();
        for (Bildirim b : liste()) g.computeIfAbsent(b.paket, k -> new ArrayList<>()).add(b);
        return new ArrayList<>(g.values());
    }

    /** Opens what the notification points to (and clears it if it asks to be cleared on open). */
    public boolean ac(Bildirim b) {
        if (b.niyet == null) return uygulamaAc(b.paket);
        try {
            b.niyet.send(c, 0, null, null, null, null, gonderSecenegi());
        } catch (PendingIntent.CanceledException | RuntimeException e) {
            return uygulamaAc(b.paket);
        }
        if (b.otomatikKapan) kaldir(b);
        return true;
    }

    /** Runs a notification's button (a reply button opens the app instead: Loxy does not type for the user). */
    public boolean eylem(Bildirim b, Eylem e) {
        if (e.yazi || e.niyet == null) return ac(b);
        try {
            e.niyet.send(c, 0, null, null, null, null, gonderSecenegi());
            return true;
        } catch (PendingIntent.CanceledException | RuntimeException x) {
            return false;
        }
    }

    /** Dismisses it, as a swipe would (false when the listener is not connected or it cannot be cleared). */
    public boolean kaldir(Bildirim b) {
        EvBildirimDinleyici d = EvBildirimDinleyici.bagli();
        if (d == null || !b.kapatilabilir) return false;
        boolean tamam = d.kaldir(b.anahtar);
        if (tamam) gitti(b.anahtar);
        return tamam;
    }

    /** Dismisses every clearable notification. */
    public boolean hepsiniKaldir() {
        EvBildirimDinleyici d = EvBildirimDinleyici.bagli();
        return d != null && d.hepsiniKaldir();
    }

    private boolean uygulamaAc(String paket) {
        Intent i = c.getPackageManager().getLaunchIntentForPackage(paket);
        if (i == null) return false;
        try {
            c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static Bundle gonderSecenegi() {
        if (Build.VERSION.SDK_INT < 34) return null;
        ActivityOptions o = ActivityOptions.makeBasic();
        o.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
        return o.toBundle();
    }

    // ------------------------------------------------------------------ access

    /** The listener's component in this app. */
    public static ComponentName bilesen(Context c) {
        return new ComponentName(c, EvBildirimDinleyici.class);
    }

    /** Whether the user has allowed this app's notification access. */
    public static boolean erisimVar(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        try {
            return nm != null && nm.isNotificationListenerAccessGranted(bilesen(c));
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Opens the page where the user allows (or takes back) this app's notification access. */
    public static void izinIste(Context c) {
        Intent i;
        if (Build.VERSION.SDK_INT >= 30) {
            i = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                    .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, bilesen(c).flattenToString());
        } else {
            i = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(i);
        } catch (RuntimeException e) {
            try {
                c.startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (RuntimeException e2) {
                // no Settings page for it on this build
            }
        }
    }

    // ------------------------------------------------------------------ reading one notification

    private static Cove coveOku(StatusBarNotification s) {
        Notification n = s.getNotification();
        Bundle x = n == null ? null : n.extras;
        if (x == null || !"cove".equals(x.getString("loxy.ada.tur"))) return null;
        Cove c = new Cove();
        c.anahtar = s.getKey();
        c.baglanti = x.getString("loxy.cove.baglanti");
        c.yol = x.getString("loxy.cove.yol");
        c.pc = x.getString("loxy.cove.pc");
        c.pcPilli = x.getBoolean("loxy.cove.pc_pilli");
        c.pcPil = x.getInt("loxy.cove.pc_pil", -1);
        c.pcSarjda = x.getBoolean("loxy.cove.pc_sarjda");
        c.medyaBaslik = x.getString("loxy.cove.medya_baslik");
        c.medyaSanatci = x.getString("loxy.cove.medya_sanatci");
        c.medyaKaynak = x.getString("loxy.cove.medya_kaynak");
        c.medyaCaliyor = x.getBoolean("loxy.cove.medya_caliyor");
        c.medyaKonum = x.getLong("loxy.cove.medya_konum");
        c.medyaSure = x.getLong("loxy.cove.medya_sure");
        c.aktarimDosya = x.getString("loxy.cove.aktarim_dosya");
        c.aktarimYon = x.getString("loxy.cove.aktarim_yon");
        c.aktarimIlerleme = x.containsKey("loxy.cove.aktarim_ilerleme") ? x.getFloat("loxy.cove.aktarim_ilerleme")
                : -1f;
        c.yansitilan = x.getInt("loxy.cove.yansitilan");
        return c;
    }

    private static Bildirim cevir(Context c, StatusBarNotification s) {
        Notification n = s.getNotification();
        if (n == null) return null;
        Bundle x = n.extras;
        if (x == null) x = new Bundle();
        // the playing media has its own widget
        if (x.containsKey(Notification.EXTRA_MEDIA_SESSION)) return null;
        Bildirim b = new Bildirim(s.getKey());
        b.paket = s.getPackageName();
        b.uygulama = uygulamaAdi(c, b.paket);
        b.ikon = uygulamaIkonu(c, b.paket);
        b.renk = n.color == Notification.COLOR_DEFAULT ? 0 : n.color | 0xFF000000;
        // when it reached the phone (an app's own "when" can be a countdown's end)
        b.zaman = s.getPostTime();
        b.surekli = (n.flags & Notification.FLAG_ONGOING_EVENT) != 0
                || (n.flags & Notification.FLAG_FOREGROUND_SERVICE) != 0;
        b.kapatilabilir = s.isClearable();
        b.sayi = Math.max(0, n.number);
        b.otomatikKapan = (n.flags & Notification.FLAG_AUTO_CANCEL) != 0;
        b.ozet = (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0;
        b.grup = n.getGroup();
        b.kategori = n.category;
        b.niyet = n.contentIntent;
        // low-importance channels (and services) are the quiet section
        b.sessiz = b.surekli && Notification.CATEGORY_SERVICE.equals(n.category);

        CharSequence baslik = x.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE);
        if (baslik == null) baslik = x.getCharSequence(Notification.EXTRA_TITLE_BIG);
        if (baslik == null) baslik = x.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence metin = null;

        // a conversation: the last message and who sent it
        Parcelable[] mesajlar = x.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (mesajlar != null && mesajlar.length > 0) {
            Parcelable son = mesajlar[mesajlar.length - 1];
            if (son instanceof Bundle) {
                Bundle m = (Bundle) son;
                metin = m.getCharSequence("text");
                CharSequence g = m.getCharSequence("sender");
                Person p = m.getParcelable("sender_person");
                if (p != null && p.getName() != null) g = p.getName();
                if (g != null) b.gonderen = g.toString();
                if (p != null && p.getIcon() != null) b.resim = bitmap(c, p.getIcon(), 96);
            }
            b.adet = mesajlar.length;
            boolean grupSohbeti = x.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)
                    || x.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) != null;
            if (baslik == null && b.gonderen != null) baslik = b.gonderen;
            if (grupSohbeti && b.gonderen != null && metin != null) metin = b.gonderen + ": " + metin;
        }
        // an inbox: its last line
        CharSequence[] satirlar = x.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
        if (metin == null && satirlar != null && satirlar.length > 0) {
            metin = satirlar[satirlar.length - 1];
            b.adet = satirlar.length;
        }
        if (metin == null) metin = x.getCharSequence(Notification.EXTRA_BIG_TEXT);
        if (metin == null) metin = x.getCharSequence(Notification.EXTRA_TEXT);
        if (metin == null) metin = x.getCharSequence(Notification.EXTRA_SUB_TEXT);
        b.baslik = baslik == null ? null : baslik.toString().trim();
        b.metin = metin == null ? null : metin.toString().trim();
        if (isEmpty(b.baslik) && isEmpty(b.metin)) {
            // a service with nothing to read (a running app's marker) is not shown
            if (b.surekli || b.ozet) return null;
            b.baslik = b.uygulama;
        }
        if (isEmpty(b.baslik)) b.baslik = b.uygulama;

        // progress
        int max = x.getInt(Notification.EXTRA_PROGRESS_MAX, 0);
        boolean belirsiz = x.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE);
        if (max > 0 || belirsiz) {
            b.ilerlemeMax = Math.max(1, max);
            b.ilerleme = x.getInt(Notification.EXTRA_PROGRESS, 0);
            b.belirsiz = belirsiz;
        }
        // pictures
        if (b.resim == null && n.getLargeIcon() != null) b.resim = bitmap(c, n.getLargeIcon(), 96);
        Object resim = x.get(Notification.EXTRA_PICTURE);
        if (resim instanceof Bitmap) {
            b.buyukResim = kucult((Bitmap) resim, 720);
        } else if (Build.VERSION.SDK_INT >= 31) {
            Object ik = x.get(Notification.EXTRA_PICTURE_ICON);
            if (ik instanceof Icon) b.buyukResim = bitmap(c, (Icon) ik, 720);
        }
        // buttons
        if (n.actions != null) {
            for (Notification.Action a : n.actions) {
                if (a == null || a.title == null) continue;
                boolean yazi = a.getRemoteInputs() != null && a.getRemoteInputs().length > 0;
                b.eylemler.add(new Eylem(a.title.toString(), a.actionIntent, yazi));
                if (b.eylemler.size() >= 3) break;
            }
        }
        return b;
    }

    private static boolean isEmpty(String s) {
        return s == null || s.isEmpty();
    }

    private static String uygulamaAdi(Context c, String paket) {
        synchronized (AD) {
            String a = AD.get(paket);
            if (a != null) return a;
        }
        String a;
        try {
            PackageManager pm = c.getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(paket, 0);
            a = pm.getApplicationLabel(ai).toString();
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            a = paket;
        }
        synchronized (AD) {
            AD.put(paket, a);
        }
        return a;
    }

    private static Drawable uygulamaIkonu(Context c, String paket) {
        synchronized (IKON) {
            Drawable d = IKON.get(paket);
            if (d != null) return d.getConstantState() != null ? d.getConstantState().newDrawable() : d;
        }
        Drawable d;
        try {
            d = c.getPackageManager().getApplicationIcon(paket);
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            d = c.getPackageManager().getDefaultActivityIcon();
        }
        synchronized (IKON) {
            IKON.put(paket, d);
        }
        return d.getConstantState() != null ? d.getConstantState().newDrawable() : d;
    }

    /** An icon as a bitmap no larger than [boy] px on its long side (null when it cannot be read). */
    static Bitmap bitmap(Context c, Icon i, int boy) {
        try {
            Drawable d = i.loadDrawable(c);
            if (d == null) return null;
            if (d instanceof BitmapDrawable && ((BitmapDrawable) d).getBitmap() != null) {
                return kucult(((BitmapDrawable) d).getBitmap(), boy);
            }
            int w = d.getIntrinsicWidth() > 0 ? d.getIntrinsicWidth() : boy;
            int h = d.getIntrinsicHeight() > 0 ? d.getIntrinsicHeight() : boy;
            float s = Math.min(1f, boy / (float) Math.max(w, h));
            Bitmap b = Bitmap.createBitmap(Math.max(1, Math.round(w * s)), Math.max(1, Math.round(h * s)),
                    Bitmap.Config.ARGB_8888);
            d.setBounds(0, 0, b.getWidth(), b.getHeight());
            d.draw(new Canvas(b));
            return b;
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    private static Bitmap kucult(Bitmap b, int boy) {
        if (b == null || b.isRecycled()) return null;
        int en = Math.max(b.getWidth(), b.getHeight());
        if (en <= boy) return b;
        float s = boy / (float) en;
        try {
            return Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * s)),
                    Math.max(1, Math.round(b.getHeight() * s)), true);
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    /** "şimdi", "5 dk", "2 sa", "Dün", "8 Ara". */
    public static String zamanMetni(long t) {
        long fark = System.currentTimeMillis() - t;
        if (fark < 60_000) return "şimdi";
        if (fark < 3_600_000) return (fark / 60_000) + " dk";
        Calendar simdi = Calendar.getInstance();
        Calendar k = Calendar.getInstance();
        k.setTimeInMillis(t);
        boolean bugun = simdi.get(Calendar.YEAR) == k.get(Calendar.YEAR)
                && simdi.get(Calendar.DAY_OF_YEAR) == k.get(Calendar.DAY_OF_YEAR);
        if (bugun || fark < 6 * 3_600_000L) return (fark / 3_600_000) + " sa";
        simdi.add(Calendar.DAY_OF_YEAR, -1);
        if (simdi.get(Calendar.YEAR) == k.get(Calendar.YEAR)
                && simdi.get(Calendar.DAY_OF_YEAR) == k.get(Calendar.DAY_OF_YEAR)) {
            return "Dün";
        }
        String ay = EvTakvim.ayAdi(k.get(Calendar.MONTH));
        return k.get(Calendar.DAY_OF_MONTH) + " " + (ay.length() > 3 ? ay.substring(0, 3) : ay);
    }
}
