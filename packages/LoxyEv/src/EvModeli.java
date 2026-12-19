/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.anaekran;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** What the home screen holds: the installed apps, the pages (apps, folders, widgets), the dock, the library. */
public final class EvModeli {

    public static final class Uygulama {
        public final String ad;
        public final ComponentName bilesen;
        public final Drawable ikon;

        Uygulama(String ad, ComponentName bilesen, Drawable ikon) {
            this.ad = ad;
            this.bilesen = bilesen;
            this.ikon = ikon;
        }

        public String paket() {
            return bilesen.getPackageName();
        }
    }

    public enum WidgetTur {
        SAAT("Saat"), HAVA("Hava durumu"), TAKVIM("Takvim"), PIL("Piller"), FOTO("Fotoğraflar"), MUZIK("Müzik"),
        ADIM("Etkinlik"), NOT("Notlar"), BILDIRIM("Bildirimler"), KISILER("Kişiler"), DENETIM("Denetimler");

        public final String ad;

        WidgetTur(String ad) {
            this.ad = ad;
        }
    }

    /** One thing on a page: an app, a folder or a widget, with its cell and span. */
    public static final class Oge {
        public Uygulama uygulama;
        public String klasorAdi;
        public List<Uygulama> klasor;
        public WidgetTur widget;
        /** A real app widget hosted live ({@link EvWidgetEvi}); -1 = none (10 Dec). */
        public int uygulamaWidget = -1;
        /** Its provider (flattened component), kept so a lost widget can be told apart. */
        public String saglayici;
        public M3Sekil.Tur sekil;
        /**
         * A stack of Loxy widgets in one place (Apple's Smart Stack, 10 Dec): [widget] is the one on show, swiped
         * vertically through; null = a single widget.
         */
        public List<WidgetTur> yigin;
        public int yiginSira;
        /** Smart rotation: the stack turns to what matters now (the playing track, the next event, new mail). */
        public boolean akilli = true;
        /** The clock widget's world cities, chosen by the user (zone ids; null = chosen automatically). */
        public List<String> saatDilimleri;
        public int sutun;
        public int satir;
        public int en = 1;
        public int boy = 1;

        public boolean widgetMi() {
            return widget != null || uygulamaWidget >= 0;
        }

        public boolean yiginMi() {
            return widget != null && yigin != null && yigin.size() > 1;
        }

        /** Shows stack member [i] (clamped). */
        public void yiginGoster(int i) {
            if (yigin == null || yigin.isEmpty()) return;
            yiginSira = Math.max(0, Math.min(yigin.size() - 1, i));
            widget = yigin.get(yiginSira);
        }

        /** A real app widget (not one of Loxy's own drawn ones). */
        public boolean gercekWidget() {
            return uygulamaWidget >= 0;
        }

        public boolean klasorMu() {
            return klasor != null;
        }
    }

    public final List<Uygulama> hepsi = new ArrayList<>();
    public final List<List<Oge>> sayfalar = new ArrayList<>();
    public final List<Uygulama> dok = new ArrayList<>();
    public final LinkedHashMap<String, List<Uygulama>> kategoriler = new LinkedHashMap<>();

    private static final String[] DOK = {"dialer", "messaging", "chrome", "camera"};
    private static final String[][] KATEGORI = {
            {"Sosyal", "whatsapp", "instagram", "facebook", "twitter", "telegram", "messaging", "snapchat", "discord"},
            {"Eğlence", "youtube", "netflix", "spotify", "music", "video", "tiktok", "twitch", "game", "block"},
            {"Verimlilik", "gmail", "calendar", "docs", "drive", "chrome", "keep", "office", "notion", "claude",
                    "chatgpt", "gemini", "deepl"},
            {"Araçlar", "calculator", "clock", "files", "documentsui", "settings", "camera", "contacts", "dialer",
                    "photos", "gallery", "weather", "maps", "accuweather"},
    };

    public static EvModeli yukle(Context c, EvAyarlari a) {
        return yukle(c, a, false);
    }

    /**
     * [kalici] = the real launcher: the user's own arrangement (pages, folders, widgets, dock) is read back from
     * {@link #kaydet}; apps installed since then go to the end, apps removed since then drop out. Stüdyo's previews
     * always start from the default arrangement.
     */
    public static EvModeli yukle(Context c, EvAyarlari a, boolean kalici) {
        EvModeli m = new EvModeli();
        PackageManager pm = c.getPackageManager();
        List<ResolveInfo> l = pm.queryIntentActivities(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
        for (ResolveInfo r : l) {
            if (c.getPackageName().equals(r.activityInfo.packageName)) continue;
            m.hepsi.add(new Uygulama(String.valueOf(r.loadLabel(pm)),
                    new ComponentName(r.activityInfo.packageName, r.activityInfo.name), r.loadIcon(pm)));
        }
        Collections.sort(m.hepsi, (x, y) -> x.ad.compareToIgnoreCase(y.ad));
        for (String p : DOK) {
            Uygulama u = m.bul(p);
            if (u != null && !m.dok.contains(u)) m.dok.add(u);
        }
        for (Uygulama u : m.hepsi) {
            if (m.dok.size() >= 4) break;
            if (!m.dok.contains(u)) m.dok.add(u);
        }
        if (!kalici || !m.oku(c, a)) m.varsayilanSayfalar(a);
        m.kategorile(c);
        return m;
    }

    // ------------------------------------------------------------------ the user's arrangement (real launcher)

    private static final String DUZEN = "loxy_ev_duzen";

    private static String ad(Uygulama u) {
        return u.bilesen.flattenToShortString();
    }

    private Uygulama bilesen(String b) {
        for (Uygulama u : hepsi) if (ad(u).equals(b)) return u;
        return null;
    }

    /** Writes pages, folders, widgets and the dock (only the real launcher calls this). */
    public void kaydet(Context c, EvAyarlari a) {
        try {
            org.json.JSONObject j = new org.json.JSONObject();
            j.put("sutun", a.sutun);
            j.put("satir", a.satir);
            org.json.JSONArray d = new org.json.JSONArray();
            for (Uygulama u : dok) d.put(ad(u));
            j.put("dok", d);
            org.json.JSONArray ss = new org.json.JSONArray();
            for (List<Oge> l : sayfalar) {
                org.json.JSONArray sj = new org.json.JSONArray();
                for (Oge o : l) {
                    org.json.JSONObject oj = new org.json.JSONObject();
                    oj.put("x", o.sutun).put("y", o.satir).put("w", o.en).put("h", o.boy);
                    if (o.gercekWidget()) {
                        oj.put("aw", o.uygulamaWidget);
                        if (o.saglayici != null) oj.put("sag", o.saglayici);
                        if (o.sekil != null) oj.put("sekil", o.sekil.name());
                    } else if (o.widgetMi()) {
                        oj.put("widget", o.widget.name());
                        if (o.sekil != null) oj.put("sekil", o.sekil.name());
                        if (o.saatDilimleri != null) {
                            org.json.JSONArray z = new org.json.JSONArray();
                            for (String dz : o.saatDilimleri) z.put(dz);
                            oj.put("dilimler", z);
                        }
                        if (o.yiginMi()) {
                            org.json.JSONArray y = new org.json.JSONArray();
                            for (WidgetTur t : o.yigin) y.put(t.name());
                            oj.put("yigin", y).put("sira", o.yiginSira).put("akilli", o.akilli);
                        }
                    } else if (o.klasorMu()) {
                        oj.put("klasor", o.klasorAdi == null ? "" : o.klasorAdi);
                        org.json.JSONArray k = new org.json.JSONArray();
                        for (Uygulama u : o.klasor) k.put(ad(u));
                        oj.put("ic", k);
                    } else if (o.uygulama != null) {
                        oj.put("app", ad(o.uygulama));
                    }
                    sj.put(oj);
                }
                ss.put(sj);
            }
            j.put("sayfalar", ss);
            c.getSharedPreferences(DUZEN, Context.MODE_PRIVATE).edit().putString("duzen", j.toString()).apply();
        } catch (org.json.JSONException e) {
            // nothing written: the last good arrangement stays
        }
    }

    /** Reads the saved arrangement; false = none (or written for another grid): use the default one. */
    private boolean oku(Context c, EvAyarlari a) {
        String t = c.getSharedPreferences(DUZEN, Context.MODE_PRIVATE).getString("duzen", null);
        if (t == null) return false;
        try {
            org.json.JSONObject j = new org.json.JSONObject(t);
            if (j.getInt("sutun") != a.sutun || j.getInt("satir") != a.satir) return false;
            List<Uygulama> yerli = new ArrayList<>();
            List<Uygulama> yeniDok = new ArrayList<>();
            org.json.JSONArray d = j.getJSONArray("dok");
            for (int i = 0; i < d.length(); i++) {
                Uygulama u = bilesen(d.getString(i));
                if (u != null && !yeniDok.contains(u)) yeniDok.add(u);
            }
            List<List<Oge>> yeni = new ArrayList<>();
            org.json.JSONArray ss = j.getJSONArray("sayfalar");
            for (int i = 0; i < ss.length(); i++) {
                org.json.JSONArray sj = ss.getJSONArray(i);
                List<Oge> l = new ArrayList<>();
                for (int k = 0; k < sj.length(); k++) {
                    org.json.JSONObject oj = sj.getJSONObject(k);
                    Oge o = new Oge();
                    o.sutun = oj.getInt("x");
                    o.satir = oj.getInt("y");
                    o.en = oj.optInt("w", 1);
                    o.boy = oj.optInt("h", 1);
                    if (oj.has("aw")) {
                        o.uygulamaWidget = oj.getInt("aw");
                        o.saglayici = oj.optString("sag", null);
                        o.sekil = oj.has("sekil") ? M3Sekil.Tur.valueOf(oj.getString("sekil")) : M3Sekil.Tur.KARE;
                    } else if (oj.has("widget")) {
                        o.widget = WidgetTur.valueOf(oj.getString("widget"));
                        o.sekil = oj.has("sekil") ? M3Sekil.Tur.valueOf(oj.getString("sekil")) : M3Sekil.Tur.KARE;
                        if (oj.has("dilimler")) {
                            org.json.JSONArray z = oj.getJSONArray("dilimler");
                            o.saatDilimleri = new ArrayList<>();
                            for (int n = 0; n < z.length(); n++) o.saatDilimleri.add(z.getString(n));
                        }
                        if (oj.has("yigin")) {
                            org.json.JSONArray y = oj.getJSONArray("yigin");
                            o.yigin = new ArrayList<>();
                            for (int n = 0; n < y.length(); n++) {
                                try {
                                    o.yigin.add(WidgetTur.valueOf(y.getString(n)));
                                } catch (IllegalArgumentException eski) {
                                    // a type this build no longer has
                                }
                            }
                            o.akilli = oj.optBoolean("akilli", true);
                            if (o.yigin.size() > 1) o.yiginGoster(oj.optInt("sira", 0));
                            else o.yigin = null;
                        }
                    } else if (oj.has("ic")) {
                        o.klasorAdi = oj.getString("klasor");
                        o.klasor = new ArrayList<>();
                        org.json.JSONArray ic = oj.getJSONArray("ic");
                        for (int n = 0; n < ic.length(); n++) {
                            Uygulama u = bilesen(ic.getString(n));
                            if (u != null && !yerli.contains(u)) {
                                o.klasor.add(u);
                                yerli.add(u);
                            }
                        }
                        if (o.klasor.isEmpty()) continue;
                    } else {
                        o.uygulama = bilesen(oj.optString("app"));
                        if (o.uygulama == null || yerli.contains(o.uygulama)) continue;
                        yerli.add(o.uygulama);
                    }
                    l.add(o);
                }
                if (!l.isEmpty()) yeni.add(l);
            }
            // apps installed since the last save: into the first free cells from the last page on
            List<Uygulama> kalan = new ArrayList<>(hepsi);
            kalan.removeAll(yerli);
            kalan.removeAll(yeniDok);
            if (yeni.isEmpty()) yeni.add(new ArrayList<>());
            int hucreSayisi = a.sutun * a.satir;
            List<Oge> son = yeni.get(yeni.size() - 1);
            int i = 0;
            while (!kalan.isEmpty()) {
                if (i >= hucreSayisi) {
                    son = new ArrayList<>();
                    yeni.add(son);
                    i = 0;
                }
                if (dolu(son, i % a.sutun, i / a.sutun)) {
                    i++;
                    continue;
                }
                Oge o = new Oge();
                o.uygulama = kalan.remove(0);
                o.sutun = i % a.sutun;
                o.satir = i / a.sutun;
                son.add(o);
                i++;
            }
            sayfalar.clear();
            sayfalar.addAll(yeni);
            dok.clear();
            dok.addAll(yeniDok);
            return true;
        } catch (org.json.JSONException | IllegalArgumentException e) {
            return false;
        }
    }

    private static boolean dolu(List<Oge> l, int x, int y) {
        for (Oge o : l) {
            if (x >= o.sutun && x < o.sutun + o.en && y >= o.satir && y < o.satir + o.boy) return true;
        }
        return false;
    }

    public Uygulama bul(String parca) {
        for (Uygulama u : hepsi) {
            if (u.paket().toLowerCase(Locale.ROOT).contains(parca)) return u;
        }
        return null;
    }

    /** First page: two widgets on top, apps under them, a folder; then the rest of the apps page by page. */
    private void varsayilanSayfalar(EvAyarlari a) {
        sayfalar.clear();
        List<Uygulama> kalan = new ArrayList<>(hepsi);
        kalan.removeAll(dok);
        int sut = a.sutun;
        int sat = a.satir;
        List<Oge> s0 = new ArrayList<>();
        Oge w1 = new Oge();
        w1.widget = WidgetTur.SAAT;
        w1.sekil = M3Sekil.Tur.KURABIYE_9;
        w1.en = 2;
        w1.boy = 2;
        s0.add(w1);
        Oge w2 = new Oge();
        w2.widget = WidgetTur.HAVA;
        // a smart stack from the start (10 Dec): weather, the day's events, what plays — it turns by itself to
        // the one that matters, and is swiped through vertically
        w2.yigin = new ArrayList<>(java.util.Arrays.asList(WidgetTur.HAVA, WidgetTur.TAKVIM, WidgetTur.MUZIK));
        w2.sekil = M3Sekil.Tur.GUNESLI;
        w2.sutun = 2;
        w2.en = 2;
        w2.boy = 2;
        s0.add(w2);
        // a folder of tools
        List<Uygulama> arac = new ArrayList<>();
        for (String p : new String[] {"calculator", "clock", "documentsui", "files", "contacts", "settings"}) {
            Uygulama u = bul(p);
            if (u != null && kalan.contains(u) && !arac.contains(u)) arac.add(u);
        }
        int hucre = 0;
        int ilkBos = 2 * sut;
        if (arac.size() >= 2) {
            Oge k = new Oge();
            k.klasorAdi = "Araçlar";
            k.klasor = arac;
            k.sutun = 0;
            k.satir = 2;
            s0.add(k);
            kalan.removeAll(arac);
            hucre = 1;
        }
        int sayfaHucre = sut * sat;
        for (int i = ilkBos + hucre; i < sayfaHucre && !kalan.isEmpty(); i++) {
            Oge o = new Oge();
            o.uygulama = kalan.remove(0);
            o.sutun = i % sut;
            o.satir = i / sut;
            s0.add(o);
        }
        sayfalar.add(s0);
        while (!kalan.isEmpty() && sayfalar.size() < 4) {
            List<Oge> s = new ArrayList<>();
            int baslangic = 0;
            if (sayfalar.size() == 1) {
                Oge w = new Oge();
                w.widget = WidgetTur.MUZIK;
                w.sekil = M3Sekil.Tur.KAPSUL;
                w.en = sut;
                w.boy = 2;
                s.add(w);
                baslangic = 2 * sut;
            }
            for (int i = baslangic; i < sayfaHucre && !kalan.isEmpty(); i++) {
                Oge o = new Oge();
                o.uygulama = kalan.remove(0);
                o.sutun = i % sut;
                o.satir = i / sut;
                s.add(o);
            }
            sayfalar.add(s);
        }
    }

    /**
     * The App Library's categories (item 2.13), from real data (10 Dec): "Önerilenler" are what the user opens at
     * this hour ({@link EvKullanim}; the dock until there is a history), "Son eklenenler" the apps installed last
     * (the package manager's install time), then the category each app declares to the system
     * (ApplicationInfo.category); apps that declare none are placed by their name, the rest go to "Diğer".
     */
    private void kategorile(Context c) {
        kategoriler.clear();
        PackageManager pm = c.getPackageManager();
        // suggested: real habits
        java.util.Set<String> var = new java.util.HashSet<>();
        for (Uygulama u : hepsi) var.add(u.bilesen.flattenToShortString());
        List<Uygulama> oneri = new ArrayList<>();
        for (String b : EvKullanim.al(c).oneriler(8, var)) {
            for (Uygulama u : hepsi) {
                if (u.bilesen.flattenToShortString().equals(b)) {
                    oneri.add(u);
                    break;
                }
            }
        }
        for (Uygulama u : dok) {
            if (oneri.size() >= 4) break;
            if (!oneri.contains(u)) oneri.add(u);
        }
        if (!oneri.isEmpty()) kategoriler.put("Önerilenler", oneri);
        // recently added: install times; apps that came with the system image (installed at its first boot) are
        // not "added", so only those installed after the earliest time on the phone count
        List<Object[]> zaman = new ArrayList<>();
        long enEski = Long.MAX_VALUE;
        for (Uygulama u : hepsi) {
            try {
                android.content.pm.PackageInfo pi = pm.getPackageInfo(u.paket(), 0);
                enEski = Math.min(enEski, pi.firstInstallTime);
                boolean sistem = pi.applicationInfo != null
                        && (pi.applicationInfo.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
                        && (pi.applicationInfo.flags & android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0;
                if (!sistem) zaman.add(new Object[] {pi.firstInstallTime, u});
            } catch (PackageManager.NameNotFoundException e) {
                // gone meanwhile
            }
        }
        zaman.sort((x, y) -> Long.compare((Long) y[0], (Long) x[0]));
        List<Uygulama> son = new ArrayList<>();
        for (Object[] z : zaman) {
            if (son.size() >= 8) break;
            if ((Long) z[0] <= enEski + 60_000L) continue;
            son.add((Uygulama) z[1]);
        }
        if (!son.isEmpty()) kategoriler.put("Son eklenenler", son);
        // the declared categories
        Map<String, List<Uygulama>> k = new LinkedHashMap<>();
        for (String ad : SISTEM_KATEGORI) k.put(ad, new ArrayList<>());
        for (String[] kat : KATEGORI) if (!k.containsKey(kat[0])) k.put(kat[0], new ArrayList<>());
        List<Uygulama> diger = new ArrayList<>();
        for (Uygulama u : hepsi) {
            String ad = null;
            try {
                android.content.pm.ApplicationInfo ai = pm.getApplicationInfo(u.paket(), 0);
                ad = sistemKategorisi(ai.category);
            } catch (PackageManager.NameNotFoundException e) {
                // keep it in by name
            }
            if (ad == null) {
                String p = (u.paket() + " " + u.ad).toLowerCase(Locale.ROOT);
                for (String[] kat : KATEGORI) {
                    for (int i = 1; i < kat.length && ad == null; i++) {
                        if (p.contains(kat[i])) ad = kat[0];
                    }
                    if (ad != null) break;
                }
            }
            if (ad == null) {
                diger.add(u);
            } else {
                k.get(ad).add(u);
            }
        }
        for (Map.Entry<String, List<Uygulama>> e : k.entrySet()) {
            if (!e.getValue().isEmpty()) kategoriler.put(e.getKey(), e.getValue());
        }
        if (!diger.isEmpty()) kategoriler.put("Diğer", diger);
    }

    /** The system's app categories, in the order the library shows them. */
    private static final String[] SISTEM_KATEGORI = {"Sosyal", "Verimlilik", "Oyunlar", "Müzik ve ses", "Video",
            "Fotoğraf", "Haberler", "Harita ve seyahat", "Erişilebilirlik"};

    private static String sistemKategorisi(int k) {
        switch (k) {
            case android.content.pm.ApplicationInfo.CATEGORY_GAME: return "Oyunlar";
            case android.content.pm.ApplicationInfo.CATEGORY_AUDIO: return "Müzik ve ses";
            case android.content.pm.ApplicationInfo.CATEGORY_VIDEO: return "Video";
            case android.content.pm.ApplicationInfo.CATEGORY_IMAGE: return "Fotoğraf";
            case android.content.pm.ApplicationInfo.CATEGORY_SOCIAL: return "Sosyal";
            case android.content.pm.ApplicationInfo.CATEGORY_NEWS: return "Haberler";
            case android.content.pm.ApplicationInfo.CATEGORY_MAPS: return "Harita ve seyahat";
            case android.content.pm.ApplicationInfo.CATEGORY_PRODUCTIVITY: return "Verimlilik";
            case android.content.pm.ApplicationInfo.CATEGORY_ACCESSIBILITY: return "Erişilebilirlik";
            default: return null;
        }
    }

}
