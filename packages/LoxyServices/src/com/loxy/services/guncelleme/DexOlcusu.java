/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services.guncelleme;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.SystemProperties;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * How much code the apps on this phone hold, what of it is compiled and about how much it would be with another profile
 * (item 406.9). The same reckoning as com.android.server.pm.LoxyDexPlan, which does it in the first start after an update: the
 * size of what an app was compiled to, read from the files themselves, and the average of those for an app without such files.
 */
final class DexOlcusu {
    private static final String TAG = "LoxyGuncelleme";

    static final String HIZLI = "hizli";
    static final String DENGELI = "dengeli";
    static final String TAM = "tam";
    static final String OZEL = "ozel";
    static final String[] PROFILLER = {HIZLI, DENGELI, TAM, OZEL};

    private static final String PROFIL = "persist.loxy.derleme";
    private static final String SOR = "persist.loxy.derleme.sor";
    private static final File KLASOR = new File("/data/misc/loxy_derleme");

    // What compiled code is: nothing, checked, the parts one uses, everything.
    private static final int YOK = 0;
    private static final int DENETLI = 1;
    private static final int KULLANILAN = 2;
    private static final int HEPSI = 3;
    /** Bytes of compiled code for each byte of dex code; LoxyDexPlan says where they were measured. -1: not known. */
    private static final double[] ILK_ORAN = {0., 0.04, -1., 2.78};

    static final class Uygulama {
        String paket;
        String ad;
        boolean acilir;
        long dex;
        final long[] kod = new long[4];

        long derlenmis() {
            return kod[DENETLI] + kod[KULLANILAN] + kod[HEPSI];
        }
    }

    final List<Uygulama> uygulamalar = new ArrayList<>();
    private final double[] mOran = new double[4];

    private DexOlcusu() {}

    /** Looks at every app: some seconds, never on the main thread. */
    static DexOlcusu olc(Context c) {
        DexOlcusu o = new DexOlcusu();
        PackageManager pm = c.getPackageManager();
        for (ApplicationInfo a : pm.getInstalledApplications(0)) {
            if ((a.flags & ApplicationInfo.FLAG_HAS_CODE) == 0 || a.sourceDir == null) continue;
            Uygulama u = new Uygulama();
            u.paket = a.packageName;
            ekle(u, new File(a.sourceDir));
            if (a.splitSourceDirs != null) for (String s : a.splitSourceDirs) ekle(u, new File(s));
            if (u.dex == 0) continue;
            u.ad = String.valueOf(a.loadLabel(pm));
            u.acilir = pm.getLaunchIntentForPackage(a.packageName) != null;
            o.uygulamalar.add(u);
        }
        // what one opens stands first, the largest of it on top
        o.uygulamalar.sort((x, y) -> x.acilir != y.acilir ? (x.acilir ? -1 : 1) : Long.compare(y.dex, x.dex));
        for (int i = 1; i < 4; i++) {
            double dex = 0;
            double kod = 0;
            int kac = 0;
            for (Uygulama u : o.uygulamalar) {
                if (u.kod[i] <= 0) continue;
                dex += u.dex;
                kod += u.kod[i];
                kac++;
            }
            o.mOran[i] = kac >= 3 ? kod / dex : ILK_ORAN[i];
        }
        return o;
    }

    /** Bytes of [u] once it is compiled with [profil], its dex code included; -1 = nobody can say yet. */
    long sonra(Uygulama u, String profil) {
        int k = profil.equals(HIZLI) ? DENETLI : profil.equals(DENGELI) ? KULLANILAN : HEPSI;
        // what is better already stays as it is
        for (int i = HEPSI; i >= k; i--) if (u.kod[i] > 0) return u.dex + u.derlenmis();
        return mOran[k] < 0 ? -1 : u.dex + Math.round(u.dex * mOran[k]);
    }

    private static void ekle(Uygulama u, File apk) {
        try (ZipFile z = new ZipFile(apk)) {
            for (int i = 1; ; i++) {
                ZipEntry e = z.getEntry(i == 1 ? "classes.dex" : "classes" + i + ".dex");
                if (e == null) break;
                u.dex += Math.max(0, e.getSize());
            }
        } catch (IOException e) {
            Log.w(TAG, "okunamadı: " + apk.getName(), e);
        }
        String ad = apk.getName();
        String kok = ad.endsWith(".apk") ? ad.substring(0, ad.length() - 4) : ad;
        String onbellek = apk.getPath().substring(1).replace('/', '@') + "@classes";
        for (String isa : new String[] {"arm64", "arm"}) {
            String b = "/data/dalvik-cache/" + isa + "/" + onbellek;
            if (kodEkle(u, b + ".dex", b + ".vdex", b + ".art")) continue;
            String y = apk.getParent() + "/oat/" + isa + "/" + kok;
            kodEkle(u, y + ".odex", y + ".vdex", y + ".art");
        }
    }

    private static boolean kodEkle(Uygulama u, String kod, String denetim, String resim) {
        File f = new File(kod);
        if (f.length() == 0) return false;
        String s = suzgec(f);
        int k = s.endsWith("-profile") ? KULLANILAN : s.equals("speed") || s.equals("space") || s.equals("everything") ? HEPSI
                : s.equals("verify") ? DENETLI : YOK;
        if (k == YOK) return false;
        u.kod[k] += f.length() + new File(denetim).length() + new File(resim).length();
        return true;
    }

    /** The compiler filter stands among the first words of an oat file. */
    private static String suzgec(File oat) {
        byte[] anahtar = "compiler-filter\0".getBytes(StandardCharsets.US_ASCII);
        byte[] b = new byte[65536];
        int n = 0;
        try (FileInputStream in = new FileInputStream(oat)) {
            for (int k; n < b.length && (k = in.read(b, n, b.length - n)) > 0;) n += k;
        } catch (IOException e) {
            return "";
        }
        for (int i = 0; i + anahtar.length < n; i++) {
            int k = 0;
            while (k < anahtar.length && b[i + k] == anahtar[k]) k++;
            if (k < anahtar.length) continue;
            int bas = i + k;
            int son = bas;
            while (son < n && b[son] != 0) son++;
            return new String(b, bas, son - bas, StandardCharsets.US_ASCII);
        }
        return "";
    }

    // ------------------------------------------------------------------ what the user chose

    static String profil() {
        String p = SystemProperties.get(PROFIL, DENGELI);
        for (String s : PROFILLER) if (s.equals(p)) return p;
        return DENGELI;
    }

    static void profil(String p) {
        SystemProperties.set(PROFIL, p);
    }

    /** True while the last stage of an update shows what it is going to compile and waits for a yes. */
    static boolean sorar() {
        return SystemProperties.getBoolean(SOR, true);
    }

    static void sorsun(boolean evet) {
        SystemProperties.set(SOR, evet ? "1" : "0");
    }

    /** The apps of the profile "own". */
    static Set<String> secim() {
        try {
            Set<String> s = new HashSet<>(Files.readAllLines(new File(KLASOR, "secim").toPath()));
            s.remove("");
            return s;
        } catch (IOException e) {
            return new HashSet<>();
        }
    }

    static void secim(Collection<String> paketler) {
        File yeni = new File(KLASOR, "secim.yeni");
        try (FileOutputStream o = new FileOutputStream(yeni)) {
            o.write((String.join("\n", paketler) + "\n").getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            Log.w(TAG, "seçim yazılamadı", e);
            return;
        }
        if (!yeni.renameTo(new File(KLASOR, "secim"))) Log.w(TAG, "seçim yerine konamadı");
    }

    /** What the last compilation came to, as LoxyDexPlan wrote it down: zaman, profil, uygulama, olmadi, dex, tahmin, sonra, sure. */
    static Map<String, String> sonuc() {
        Map<String, String> m = new HashMap<>();
        try {
            for (String s : Files.readAllLines(new File(KLASOR, "sonuc").toPath())) {
                int i = s.indexOf('\t');
                if (i > 0) m.put(s.substring(0, i), s.substring(i + 1));
            }
        } catch (IOException e) {
            return m;
        }
        return m;
    }
}
