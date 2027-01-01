/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.anaekran;

import android.Manifest;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.CalendarContract;
import android.provider.ContactsContract;

import com.loxy.common.LoxyColors;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The home screen's search (Spotlight-like), entirely on the phone and entirely real: the installed apps (fuzzy,
 * Turkish letters folded, frequent ones first), the suggested apps of this hour ({@link EvKullanim}), contacts,
 * the system's settings pages ({@link EvAyarDizini}), calendar events of the coming month, a calculator and unit
 * converter ({@link EvHesap}), and a last row that hands the words to the web search the phone has.
 *
 * <p>Typing re-runs the fast parts at once (apps, settings, calculation) and the provider queries (contacts,
 * calendar) on a background thread after a short pause; each answer replaces the last one only if it is for the
 * text still in the field.
 */
public final class EvArama {

    /** Result kinds, in the order the sections show. */
    public enum Tur {
        HESAP("Hesap"), UYGULAMA("Uygulamalar"), KISI("Kişiler"), AYAR("Ayarlar"), TAKVIM("Takvim"), WEB("Web");

        public final String baslik;

        Tur(String baslik) {
            this.baslik = baslik;
        }
    }

    /** One result row. */
    public static final class Sonuc {
        public final Tur tur;
        public String baslik;
        public String alt;
        public EvModeli.Uygulama uygulama;
        public EvAyarDizini.Sayfa ayar;
        public EvHesap.Sonuc hesap;
        public Intent niyet;
        /** A second action (a contact's call button). */
        public Intent ikinci;
        public int renk;
        public String harfler;

        Sonuc(Tur t) {
            tur = t;
        }
    }

    public interface Dinleyici {
        void aramaSonuclari(String sorgu, List<Sonuc> sonuclar);
    }

    private final Context c;
    private final Handler mAna = new Handler(Looper.getMainLooper());
    private final ExecutorService mIs = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "loxy-ev-arama");
        t.setDaemon(true);
        return t;
    });
    private List<EvModeli.Uygulama> mUygulamalar = new ArrayList<>();
    private Dinleyici mDinleyici;
    private volatile String mSorgu = "";
    private List<Sonuc> mHizli = new ArrayList<>();
    private List<Sonuc> mYavas = new ArrayList<>();
    private final Runnable mSorgula = this::yavasBaslat;

    public EvArama(Context c) {
        this.c = c.getApplicationContext();
    }

    public void setDinleyici(Dinleyici d) {
        mDinleyici = d;
    }

    public void setUygulamalar(List<EvModeli.Uygulama> l) {
        mUygulamalar = new ArrayList<>(l);
    }

    public String sorgu() {
        return mSorgu;
    }

    /** Suggested apps for now (the "Önerilen" row): the hour's habits, filled with the dock's apps if new. */
    public List<EvModeli.Uygulama> oneriler(int n, List<EvModeli.Uygulama> yedek) {
        Set<String> var = new HashSet<>();
        for (EvModeli.Uygulama u : mUygulamalar) var.add(u.bilesen.flattenToShortString());
        List<String> l = EvKullanim.al(c).oneriler(n, var);
        List<EvModeli.Uygulama> s = new ArrayList<>();
        for (String b : l) {
            for (EvModeli.Uygulama u : mUygulamalar) {
                if (u.bilesen.flattenToShortString().equals(b)) {
                    s.add(u);
                    break;
                }
            }
        }
        if (yedek != null) {
            for (EvModeli.Uygulama u : yedek) {
                if (s.size() >= n) break;
                if (!s.contains(u)) s.add(u);
            }
        }
        return s;
    }

    /** The field changed: new results now for the fast sources, shortly for the others. */
    public void yaz(String sorgu) {
        String q = sorgu == null ? "" : sorgu;
        mSorgu = q;
        mAna.removeCallbacks(mSorgula);
        mHizli = hizli(q);
        mYavas = new ArrayList<>();
        bildir();
        if (q.trim().length() >= 2) mAna.postDelayed(mSorgula, 140);
    }

    private void bildir() {
        if (mDinleyici == null) return;
        List<Sonuc> l = new ArrayList<>(mHizli);
        // the slow sources slot in at their place in the section order
        for (Sonuc s : mYavas) l.add(s);
        Collections.sort(l, (a, b) -> a.tur.ordinal() - b.tur.ordinal());
        mDinleyici.aramaSonuclari(mSorgu, l);
    }

    // ------------------------------------------------------------------ fast: apps, settings, the calculator

    private List<Sonuc> hizli(String sorgu) {
        List<Sonuc> l = new ArrayList<>();
        String q = sorgu.trim();
        if (q.isEmpty()) return l;
        EvHesap.Sonuc h = EvHesap.hesapla(q);
        if (h != null) {
            Sonuc s = new Sonuc(Tur.HESAP);
            s.hesap = h;
            s.baslik = h.sonuc;
            s.alt = h.ifade;
            l.add(s);
        }
        for (EvModeli.Uygulama u : uygulamalar(q, 8)) {
            Sonuc s = new Sonuc(Tur.UYGULAMA);
            s.uygulama = u;
            s.baslik = u.ad;
            l.add(s);
        }
        for (EvAyarDizini.Sayfa a : EvAyarDizini.ara(c, q, 4)) {
            Sonuc s = new Sonuc(Tur.AYAR);
            s.ayar = a;
            s.baslik = a.baslik;
            s.alt = a.yol.isEmpty() ? "Ayarlar" : "Ayarlar › " + a.yol;
            s.niyet = a.niyet();
            s.renk = a.renk;
            l.add(s);
        }
        Sonuc w = new Sonuc(Tur.WEB);
        w.baslik = "“" + q + "” için web'de ara";
        Intent i = new Intent(Intent.ACTION_WEB_SEARCH);
        i.putExtra(android.app.SearchManager.QUERY, q);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (c.getPackageManager().resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY) == null) {
            i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://duckduckgo.com/?q=" + Uri.encode(q)));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        w.niyet = i;
        l.add(w);
        return l;
    }

    /** The apps matching [q], best first. */
    public List<EvModeli.Uygulama> uygulamalar(String q, int n) {
        String k = EvSehirler.katla(q.trim());
        List<EvModeli.Uygulama> l = new ArrayList<>();
        if (k.isEmpty()) return l;
        List<Object[]> puan = new ArrayList<>();
        EvKullanim kul = EvKullanim.al(c);
        for (EvModeli.Uygulama u : mUygulamalar) {
            int p = eslesme(EvSehirler.katla(u.ad), k);
            if (p <= 0) continue;
            double s = p + Math.min(20.0, kul.puan(u.bilesen.flattenToShortString()) * 2.0);
            puan.add(new Object[] {s, u});
        }
        puan.sort((a, b) -> Double.compare((Double) b[0], (Double) a[0]));
        for (int i = 0; i < Math.min(n, puan.size()); i++) l.add((EvModeli.Uygulama) puan.get(i)[1]);
        return l;
    }

    /**
     * How well [ad] matches [q] (both folded): whole-name prefix 100, a word's prefix 80, initials ("gm" → Google
     * Maps) 70, inside 50, the letters in order 20; 0 = no match.
     */
    static int eslesme(String ad, String q) {
        if (ad.startsWith(q)) return 100 - Math.min(10, ad.length() - q.length());
        String[] kelime = ad.split("[\\s\\-_.:]+");
        for (String w : kelime) if (w.startsWith(q)) return 80;
        if (q.length() >= 2 && kelime.length >= q.length()) {
            StringBuilder bas = new StringBuilder();
            for (String w : kelime) if (!w.isEmpty()) bas.append(w.charAt(0));
            if (bas.toString().startsWith(q)) return 70;
        }
        if (q.length() >= 2 && ad.contains(q)) return 50;
        if (q.length() >= 3) {
            int j = 0;
            for (int i = 0; i < ad.length() && j < q.length(); i++) if (ad.charAt(i) == q.charAt(j)) j++;
            if (j == q.length()) return 20;
        }
        return 0;
    }

    // ------------------------------------------------------------------ slow: contacts, calendar

    private void yavasBaslat() {
        final String q = mSorgu;
        mIs.execute(() -> {
            List<Sonuc> l = new ArrayList<>();
            kisiler(q, l);
            takvim(q, l);
            mAna.post(() -> {
                if (!q.equals(mSorgu)) return;
                mYavas = l;
                bildir();
            });
        });
    }

    private boolean izin(String i) {
        return c.checkSelfPermission(i) == PackageManager.PERMISSION_GRANTED;
    }

    /** Whether contacts can be searched (the results say so when they cannot). */
    public boolean kisiIzni() {
        return izin(Manifest.permission.READ_CONTACTS);
    }

    private void kisiler(String q, List<Sonuc> l) {
        if (!kisiIzni()) return;
        Uri u = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_FILTER_URI, Uri.encode(q.trim()));
        String[] alan = {ContactsContract.Contacts._ID, ContactsContract.Contacts.LOOKUP_KEY,
                ContactsContract.Contacts.DISPLAY_NAME_PRIMARY, ContactsContract.Contacts.HAS_PHONE_NUMBER};
        try (Cursor cu = c.getContentResolver().query(u, alan, null, null,
                ContactsContract.Contacts.TIMES_CONTACTED + " DESC")) {
            if (cu == null) return;
            int n = 0;
            while (cu.moveToNext() && n < 4) {
                long id = cu.getLong(0);
                String ad = cu.getString(2);
                if (ad == null || ad.trim().isEmpty()) continue;
                Sonuc s = new Sonuc(Tur.KISI);
                s.baslik = ad;
                s.harfler = harfler(ad);
                s.renk = avatarRengi(ad);
                Uri kisi = ContactsContract.Contacts.getLookupUri(id, cu.getString(1));
                s.niyet = new Intent(Intent.ACTION_VIEW, kisi).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (cu.getInt(3) > 0) {
                    String tel = ilkNumara(id);
                    if (tel != null) {
                        s.alt = tel;
                        s.ikinci = new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", tel, null))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    }
                }
                l.add(s);
                n++;
            }
        } catch (RuntimeException e) {
            // the provider went away; contacts just do not show
        }
    }

    private String ilkNumara(long kisi) {
        try (Cursor cu = c.getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[] {ContactsContract.CommonDataKinds.Phone.NUMBER},
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID + "=?", new String[] {String.valueOf(kisi)},
                ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY + " DESC")) {
            if (cu != null && cu.moveToFirst()) return cu.getString(0);
        } catch (RuntimeException e) {
            // no number then
        }
        return null;
    }

    private void takvim(String q, List<Sonuc> l) {
        if (!izin(Manifest.permission.READ_CALENDAR)) return;
        long simdi = System.currentTimeMillis();
        Uri.Builder b = CalendarContract.Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(b, simdi - 7L * 86_400_000L);
        ContentUris.appendId(b, simdi + 60L * 86_400_000L);
        String[] alan = {CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.END, CalendarContract.Instances.EVENT_ID,
                CalendarContract.Instances.DISPLAY_COLOR, CalendarContract.Instances.ALL_DAY};
        String k = EvSehirler.katla(q.trim());
        try (Cursor cu = c.getContentResolver().query(b.build(), alan, CalendarContract.Instances.VISIBLE + "=1",
                null, CalendarContract.Instances.BEGIN + " ASC")) {
            if (cu == null) return;
            int n = 0;
            while (cu.moveToNext() && n < 3) {
                String t = cu.getString(0);
                if (t == null || !EvSehirler.katla(t).contains(k)) continue;
                Sonuc s = new Sonuc(Tur.TAKVIM);
                s.baslik = t;
                long bas = cu.getLong(1);
                java.util.Calendar g = java.util.Calendar.getInstance();
                g.setTimeInMillis(bas);
                String gun = g.get(java.util.Calendar.DAY_OF_MONTH) + " "
                        + EvTakvim.ayAdi(g.get(java.util.Calendar.MONTH));
                s.alt = cu.getInt(5) == 1 ? gun + " · Tüm gün" : gun + " · " + EvTakvim.saat(bas);
                s.renk = cu.isNull(4) ? LoxyColors.RED[1] : (cu.getInt(4) | 0xFF000000);
                Intent i = new Intent(Intent.ACTION_VIEW,
                        ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, cu.getLong(3)));
                i.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, bas);
                i.putExtra(CalendarContract.EXTRA_EVENT_END_TIME, cu.getLong(2));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                s.niyet = i;
                l.add(s);
                n++;
            }
        } catch (RuntimeException e) {
            // no calendar results then
        }
    }

    /** "Ayşe Yılmaz" → "AY". */
    public static String harfler(String ad) {
        String[] p = ad.trim().split("\\s+");
        StringBuilder b = new StringBuilder();
        for (String s : p) {
            if (!s.isEmpty() && Character.isLetter(s.charAt(0))) b.append(Character.toUpperCase(s.charAt(0)));
            if (b.length() == 2) break;
        }
        return b.length() == 0 ? "#" : b.toString();
    }

    /** A steady avatar colour per name (the same name always gets the same gradient start). */
    public static int avatarRengi(String ad) {
        int[] r = {LoxyColors.RED[1], LoxyColors.ORANGE[1], LoxyColors.YELLOW[1], LoxyColors.MINT[1], LoxyColors.CYAN[1], LoxyColors.BLUE[1], LoxyColors.INDIGO[1], LoxyColors.PINK[1],
                LoxyColors.TEAL[1], LoxyColors.GRAY[1]};
        return r[Math.floorMod(ad.hashCode(), r.length)];
    }
}
