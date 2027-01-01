/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.anaekran;

import android.Manifest;
import android.content.SharedPreferences;
import android.location.Location;
import android.location.LocationManager;

import com.loxy.common.LoxyColors;
import com.loxy.parca.ParcaSembol;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Calendar;
import java.util.Locale;

/**
 * Real weather for the home widgets: Open-Meteo (open data, no account, no key). Where: the phone's last known
 * position if the app may read it (rounded to about a kilometre before it leaves the phone), otherwise the city of
 * the phone's time zone. Kept for 30 minutes and on disk, so a home screen without a connection still shows the
 * last real reading and says how old it is.
 */
public final class EvHava extends EvVeri.EvKaynak {

    /** One reading. */
    public static final class Durum {
        public String sehir;
        /** °C, now. */
        public int sicaklik;
        public int hissedilen;
        public int nem;
        /** km/h. */
        public int ruzgar;
        /** WMO weather code. */
        public int kod;
        public boolean gunduz = true;
        public int enYuksek;
        public int enDusuk;
        /** The next 12 hours: hour of day, °C, code, day or night. */
        public int[] saat = new int[0];
        public int[] saatSicaklik = new int[0];
        public int[] saatKod = new int[0];
        public boolean[] saatGunduz = new boolean[0];
        /** The next 6 days: day of week (Calendar.DAY_OF_WEEK), high, low, code. */
        public int[] gun = new int[0];
        public int[] gunYuksek = new int[0];
        public int[] gunDusuk = new int[0];
        public int[] gunKod = new int[0];
        /** Today's sunrise and sunset as minutes after midnight (-1 = unknown). */
        public int dogus = -1;
        public int batis = -1;
        public int uv = -1;
        /** When it was read (System.currentTimeMillis). */
        public long zaman;

        /** Minutes since the reading. */
        public long yasDakika() {
            return Math.max(0, (System.currentTimeMillis() - zaman) / 60000L);
        }
    }

    private static final long TAZE_MS = 30L * 60L * 1000L;
    private static final String ONBELLEK = "loxy_ev_hava";

    private volatile Durum mDurum;
    private volatile boolean mYukleniyor;
    private final Runnable mDongu = new Runnable() {
        @Override
        public void run() {
            yenile();
            v.ana.postDelayed(this, TAZE_MS);
        }
    };

    EvHava(EvVeri v) {
        super(v);
    }

    /** The last reading, or null if there never was one. */
    public Durum durum() {
        return mDurum;
    }

    public boolean yukleniyor() {
        return mYukleniyor;
    }

    @Override
    void basla() {
        if (mDurum == null) mDurum = oku();
        long yas = mDurum == null ? Long.MAX_VALUE : System.currentTimeMillis() - mDurum.zaman;
        v.ana.removeCallbacks(mDongu);
        if (yas >= TAZE_MS) {
            v.ana.post(mDongu);
        } else {
            v.ana.postDelayed(mDongu, TAZE_MS - yas);
        }
        degisti();
    }

    @Override
    void dur() {
        v.ana.removeCallbacks(mDongu);
    }

    @Override
    void yenile() {
        if (mYukleniyor) return;
        mYukleniyor = true;
        v.arkada(() -> {
            try {
                cek();
            } finally {
                mYukleniyor = false;
                degisti();
            }
        });
    }

    @Override
    void gunDegisti() {
        yenile();
    }

    // ------------------------------------------------------------------ reading

    private void cek() {
        double enlem;
        double boylam;
        String sehir;
        Location l = konum();
        if (l != null) {
            enlem = l.getLatitude();
            boylam = l.getLongitude();
            EvSehirler.Sehir s = EvSehirler.enYakin(enlem, boylam);
            sehir = s != null ? s.ad : EvSehirler.saatDilimiSehri();
        } else {
            EvSehirler.Sehir s = EvSehirler.saatDilimiKonumu();
            if (s == null) {
                hata = "Konum yok";
                return;
            }
            enlem = s.enlem;
            boylam = s.boylam;
            sehir = s.ad;
        }
        // about a kilometre: the service never gets the exact position
        String adres = String.format(Locale.ROOT, "https://api.open-meteo.com/v1/forecast?latitude=%.2f"
                + "&longitude=%.2f&current=temperature_2m,apparent_temperature,relative_humidity_2m,"
                + "wind_speed_10m,weather_code,is_day&hourly=temperature_2m,weather_code,is_day"
                + "&daily=weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset,uv_index_max"
                + "&timezone=auto&forecast_days=7", enlem, boylam);
        String govde;
        try {
            govde = indir(adres);
        } catch (IOException | SecurityException e) {
            hata = mDurum == null ? "Bağlantı yok" : null;
            return;
        }
        try {
            Durum d = coz(new JSONObject(govde), sehir);
            mDurum = d;
            hata = null;
            yaz(govde, sehir, d.zaman);
        } catch (JSONException e) {
            hata = mDurum == null ? "Hava verisi okunamadı" : null;
        }
    }

    /** The newest last-known position among the providers, if the app may read it. */
    private Location konum() {
        if (!v.izin(Manifest.permission.ACCESS_COARSE_LOCATION) && !v.izin(Manifest.permission.ACCESS_FINE_LOCATION)) {
            return null;
        }
        LocationManager lm = c.getSystemService(LocationManager.class);
        if (lm == null) return null;
        Location en = null;
        for (String p : lm.getProviders(true)) {
            try {
                Location l = lm.getLastKnownLocation(p);
                if (l != null && (en == null || l.getTime() > en.getTime())) en = l;
            } catch (SecurityException | IllegalArgumentException e) {
                // this provider is not ours to read
            }
        }
        return en;
    }

    private static String indir(String adres) throws IOException {
        HttpURLConnection b = (HttpURLConnection) new URL(adres).openConnection();
        b.setConnectTimeout(8000);
        b.setReadTimeout(10000);
        b.setRequestProperty("Accept", "application/json");
        b.setRequestProperty("User-Agent", "LoxyEv/1");
        try {
            int kod = b.getResponseCode();
            if (kod != 200) throw new IOException("http " + kod);
            try (InputStream in = b.getInputStream(); ByteArrayOutputStream o = new ByteArrayOutputStream()) {
                byte[] t = new byte[8192];
                int n;
                while ((n = in.read(t)) > 0) {
                    o.write(t, 0, n);
                    if (o.size() > 512 * 1024) throw new IOException("too large");
                }
                return o.toString("UTF-8");
            }
        } finally {
            b.disconnect();
        }
    }

    /** Parses Open-Meteo's answer (local times, as asked with timezone=auto). */
    static Durum coz(JSONObject j, String sehir) throws JSONException {
        Durum d = new Durum();
        d.sehir = sehir;
        JSONObject now = j.getJSONObject("current");
        d.sicaklik = (int) Math.round(now.getDouble("temperature_2m"));
        d.hissedilen = (int) Math.round(now.optDouble("apparent_temperature", d.sicaklik));
        d.nem = (int) Math.round(now.optDouble("relative_humidity_2m", -1));
        d.ruzgar = (int) Math.round(now.optDouble("wind_speed_10m", -1));
        d.kod = now.optInt("weather_code", 0);
        d.gunduz = now.optInt("is_day", 1) == 1;
        String simdi = now.optString("time", "");
        JSONObject h = j.optJSONObject("hourly");
        if (h != null) {
            JSONArray zaman = h.getJSONArray("time");
            JSONArray t = h.getJSONArray("temperature_2m");
            JSONArray k = h.getJSONArray("weather_code");
            JSONArray g = h.optJSONArray("is_day");
            int bas = 0;
            String saatBasi = simdi.length() >= 13 ? simdi.substring(0, 13) : "";
            for (int i = 0; i < zaman.length(); i++) {
                if (zaman.getString(i).startsWith(saatBasi)) {
                    bas = i;
                    break;
                }
            }
            int n = Math.max(0, Math.min(12, zaman.length() - bas));
            d.saat = new int[n];
            d.saatSicaklik = new int[n];
            d.saatKod = new int[n];
            d.saatGunduz = new boolean[n];
            for (int i = 0; i < n; i++) {
                String z = zaman.getString(bas + i);
                d.saat[i] = z.length() >= 13 ? Integer.parseInt(z.substring(11, 13)) : 0;
                d.saatSicaklik[i] = (int) Math.round(t.getDouble(bas + i));
                d.saatKod[i] = k.getInt(bas + i);
                d.saatGunduz[i] = g == null || g.getInt(bas + i) == 1;
            }
        }
        JSONObject gn = j.optJSONObject("daily");
        if (gn != null) {
            JSONArray zaman = gn.getJSONArray("time");
            JSONArray yk = gn.getJSONArray("temperature_2m_max");
            JSONArray ds = gn.getJSONArray("temperature_2m_min");
            JSONArray kd = gn.getJSONArray("weather_code");
            int n = Math.min(7, zaman.length());
            d.gun = new int[n];
            d.gunYuksek = new int[n];
            d.gunDusuk = new int[n];
            d.gunKod = new int[n];
            for (int i = 0; i < n; i++) {
                d.gun[i] = haftaGunu(zaman.getString(i));
                d.gunYuksek[i] = (int) Math.round(yk.getDouble(i));
                d.gunDusuk[i] = (int) Math.round(ds.getDouble(i));
                d.gunKod[i] = kd.getInt(i);
            }
            if (n > 0) {
                d.enYuksek = d.gunYuksek[0];
                d.enDusuk = d.gunDusuk[0];
            }
            JSONArray dg = gn.optJSONArray("sunrise");
            JSONArray bt = gn.optJSONArray("sunset");
            if (dg != null && dg.length() > 0) d.dogus = dakika(dg.getString(0));
            if (bt != null && bt.length() > 0) d.batis = dakika(bt.getString(0));
            JSONArray uv = gn.optJSONArray("uv_index_max");
            if (uv != null && uv.length() > 0 && !uv.isNull(0)) d.uv = (int) Math.round(uv.getDouble(0));
        }
        d.zaman = System.currentTimeMillis();
        return d;
    }

    private static int haftaGunu(String tarih) {
        try {
            Calendar c = Calendar.getInstance();
            c.clear();
            c.set(Integer.parseInt(tarih.substring(0, 4)), Integer.parseInt(tarih.substring(5, 7)) - 1,
                    Integer.parseInt(tarih.substring(8, 10)));
            return c.get(Calendar.DAY_OF_WEEK);
        } catch (RuntimeException e) {
            return 0;
        }
    }

    private static int dakika(String zaman) {
        try {
            return Integer.parseInt(zaman.substring(11, 13)) * 60 + Integer.parseInt(zaman.substring(14, 16));
        } catch (RuntimeException e) {
            return -1;
        }
    }

    // ------------------------------------------------------------------ disk

    private void yaz(String govde, String sehir, long zaman) {
        c.getSharedPreferences(ONBELLEK, android.content.Context.MODE_PRIVATE).edit()
                .putString("govde", govde).putString("sehir", sehir).putLong("zaman", zaman).apply();
    }

    private Durum oku() {
        SharedPreferences p = c.getSharedPreferences(ONBELLEK, android.content.Context.MODE_PRIVATE);
        String g = p.getString("govde", null);
        if (g == null) return null;
        try {
            Durum d = coz(new JSONObject(g), p.getString("sehir", ""));
            d.zaman = p.getLong("zaman", 0);
            return d;
        } catch (JSONException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ words and symbols

    /** The condition in Turkish for WMO code [k]. */
    public static String metin(int k, boolean gunduz) {
        switch (k) {
            case 0: return gunduz ? "Güneşli" : "Açık";
            case 1: return gunduz ? "Çoğunlukla güneşli" : "Çoğunlukla açık";
            case 2: return "Parçalı bulutlu";
            case 3: return "Kapalı";
            case 45: case 48: return "Sisli";
            case 51: case 53: case 55: return "Çisenti";
            case 56: case 57: return "Dondurucu çisenti";
            case 61: return "Hafif yağmur";
            case 63: return "Yağmurlu";
            case 65: return "Kuvvetli yağmur";
            case 66: case 67: return "Dondurucu yağmur";
            case 71: return "Hafif kar";
            case 73: return "Karlı";
            case 75: return "Yoğun kar";
            case 77: return "Kar taneleri";
            case 80: return "Hafif sağanak";
            case 81: return "Sağanak";
            case 82: return "Şiddetli sağanak";
            case 85: case 86: return "Kar sağanağı";
            case 95: return "Gök gürültülü";
            case 96: case 99: return "Dolu ile fırtına";
            default: return "—";
        }
    }

    /** The symbol for WMO code [k]. */
    public static int sembol(int k, boolean gunduz) {
        switch (k) {
            case 0: return gunduz ? ParcaSembol.GUNES : ParcaSembol.AY_GECE;
            case 1: case 2: return gunduz ? ParcaSembol.PARCALI_BULUT : ParcaSembol.GECE_BULUT;
            case 3: return ParcaSembol.BULUT;
            case 45: case 48: return ParcaSembol.SIS;
            case 51: case 53: case 55: case 56: case 57: return ParcaSembol.CISENTI;
            case 61: case 63: case 66: return ParcaSembol.YAGMUR;
            case 65: case 67: case 80: case 81: case 82: return ParcaSembol.SAGANAK;
            case 71: case 73: case 75: case 77: case 85: case 86: return ParcaSembol.KAR;
            case 95: case 96: case 99: return ParcaSembol.FIRTINA;
            default: return ParcaSembol.BULUT;
        }
    }

    /** The colour the symbol is tinted with (sun amber, moon pale, rain blue...). */
    public static int sembolRengi(int k, boolean gunduz) {
        switch (k) {
            case 0: case 1: return gunduz ? LoxyColors.YELLOW[1] : 0xFFFFFFFF;
            case 2: return gunduz ? LoxyColors.YELLOW[1] : 0xFFFFFFFF;
            case 61: case 63: case 65: case 66: case 67: case 80: case 81: case 82:
            case 51: case 53: case 55: case 56: case 57: return LoxyColors.CYAN[1];
            case 71: case 73: case 75: case 77: case 85: case 86: return 0xFFFFFFFF;
            case 95: case 96: case 99: return LoxyColors.YELLOW[1];
            default: return 0xFFFFFFFF;
        }
    }

    /** The sky behind a weather widget: two colours, top to bottom, for the hour and the condition. */
    public static int[] gokyuzu(int k, boolean gunduz) {
        boolean kapali = k >= 3;
        boolean yagis = k >= 51;
        if (!gunduz) return kapali ? new int[] {0xFF1C2333, 0xFF2D3648} : new int[] {0xFF0B1530, 0xFF24345E}; // parca: göğün kendi rengi
        if (yagis) return new int[] {0xFF4E5D74, 0xFF6F7F96}; // parca: göğün kendi rengi
        if (kapali) return new int[] {0xFF6B7D95, 0xFF95A4B8}; // parca: göğün kendi rengi
        return new int[] {0xFF2E7CF6, 0xFF6BB2FF}; // parca: göğün kendi rengi
    }

    /** "Pzt", "Sal"... for Calendar.DAY_OF_WEEK [g]. */
    public static String kisaGun(int g) {
        switch (g) {
            case Calendar.MONDAY: return "Pzt";
            case Calendar.TUESDAY: return "Sal";
            case Calendar.WEDNESDAY: return "Çar";
            case Calendar.THURSDAY: return "Per";
            case Calendar.FRIDAY: return "Cum";
            case Calendar.SATURDAY: return "Cmt";
            case Calendar.SUNDAY: return "Paz";
            default: return "";
        }
    }
}
