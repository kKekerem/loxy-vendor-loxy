/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.anaekran;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * Places for the weather and clock widgets, offline: Turkey's 81 provinces and the world's large cities, with their
 * coordinates (to a tenth of a degree or better: enough to name the nearest city and ask for its weather). No
 * geocoder, no network: the widget can name where it is even without a connection.
 */
public final class EvSehirler {

    private EvSehirler() {
    }

    /** A city: its Turkish name, latitude, longitude. */
    public static final class Sehir {
        public final String ad;
        public final double enlem;
        public final double boylam;

        Sehir(String ad, double enlem, double boylam) {
            this.ad = ad;
            this.enlem = enlem;
            this.boylam = boylam;
        }
    }

    /** Turkey's 81 provinces (the province centre). */
    public static final Sehir[] TURKIYE = {
            new Sehir("Adana", 37.00, 35.32), new Sehir("Adıyaman", 37.76, 38.28),
            new Sehir("Afyonkarahisar", 38.76, 30.54), new Sehir("Ağrı", 39.72, 43.05),
            new Sehir("Amasya", 40.65, 35.83), new Sehir("Ankara", 39.93, 32.86),
            new Sehir("Antalya", 36.90, 30.70), new Sehir("Artvin", 41.18, 41.82),
            new Sehir("Aydın", 37.85, 27.85), new Sehir("Balıkesir", 39.65, 27.88),
            new Sehir("Bilecik", 40.14, 29.98), new Sehir("Bingöl", 38.88, 40.50),
            new Sehir("Bitlis", 38.40, 42.11), new Sehir("Bolu", 40.74, 31.61),
            new Sehir("Burdur", 37.72, 30.29), new Sehir("Bursa", 40.19, 29.06),
            new Sehir("Çanakkale", 40.15, 26.41), new Sehir("Çankırı", 40.60, 33.62),
            new Sehir("Çorum", 40.55, 34.95), new Sehir("Denizli", 37.78, 29.09),
            new Sehir("Diyarbakır", 37.91, 40.24), new Sehir("Edirne", 41.68, 26.56),
            new Sehir("Elazığ", 38.68, 39.22), new Sehir("Erzincan", 39.75, 39.49),
            new Sehir("Erzurum", 39.90, 41.27), new Sehir("Eskişehir", 39.78, 30.52),
            new Sehir("Gaziantep", 37.07, 37.38), new Sehir("Giresun", 40.91, 38.39),
            new Sehir("Gümüşhane", 40.46, 39.48), new Sehir("Hakkari", 37.57, 43.74),
            new Sehir("Hatay", 36.20, 36.16), new Sehir("Isparta", 37.76, 30.55),
            new Sehir("Mersin", 36.81, 34.64), new Sehir("İstanbul", 41.01, 28.98),
            new Sehir("İzmir", 38.42, 27.14), new Sehir("Kars", 40.60, 43.10),
            new Sehir("Kastamonu", 41.38, 33.78), new Sehir("Kayseri", 38.73, 35.49),
            new Sehir("Kırklareli", 41.73, 27.22), new Sehir("Kırşehir", 39.15, 34.16),
            new Sehir("Kocaeli", 40.77, 29.92), new Sehir("Konya", 37.87, 32.48),
            new Sehir("Kütahya", 39.42, 29.98), new Sehir("Malatya", 38.35, 38.31),
            new Sehir("Manisa", 38.61, 27.43), new Sehir("Kahramanmaraş", 37.58, 36.94),
            new Sehir("Mardin", 37.31, 40.74), new Sehir("Muğla", 37.22, 28.36),
            new Sehir("Muş", 38.74, 41.49), new Sehir("Nevşehir", 38.62, 34.71),
            new Sehir("Niğde", 37.97, 34.68), new Sehir("Ordu", 40.98, 37.88),
            new Sehir("Rize", 41.02, 40.52), new Sehir("Sakarya", 40.78, 30.40),
            new Sehir("Samsun", 41.29, 36.33), new Sehir("Siirt", 37.93, 41.94),
            new Sehir("Sinop", 42.03, 35.15), new Sehir("Sivas", 39.75, 37.02),
            new Sehir("Tekirdağ", 40.98, 27.51), new Sehir("Tokat", 40.31, 36.55),
            new Sehir("Trabzon", 41.00, 39.72), new Sehir("Tunceli", 39.11, 39.55),
            new Sehir("Şanlıurfa", 37.16, 38.79), new Sehir("Uşak", 38.68, 29.41),
            new Sehir("Van", 38.49, 43.38), new Sehir("Yozgat", 39.82, 34.81),
            new Sehir("Zonguldak", 41.46, 31.79), new Sehir("Aksaray", 38.37, 34.03),
            new Sehir("Bayburt", 40.26, 40.23), new Sehir("Karaman", 37.18, 33.22),
            new Sehir("Kırıkkale", 39.85, 33.51), new Sehir("Batman", 37.89, 41.13),
            new Sehir("Şırnak", 37.52, 42.46), new Sehir("Bartın", 41.64, 32.34),
            new Sehir("Ardahan", 41.11, 42.70), new Sehir("Iğdır", 39.92, 44.05),
            new Sehir("Yalova", 40.65, 29.27), new Sehir("Karabük", 41.20, 32.62),
            new Sehir("Kilis", 36.72, 37.12), new Sehir("Osmaniye", 37.07, 36.25),
            new Sehir("Düzce", 40.84, 31.16),
    };

    /** Large cities of the world, Turkish names. */
    static final Sehir[] DUNYA = {
            new Sehir("Lefkoşa", 35.19, 33.38), new Sehir("Londra", 51.51, -0.13),
            new Sehir("Paris", 48.86, 2.35), new Sehir("Berlin", 52.52, 13.40),
            new Sehir("Amsterdam", 52.37, 4.90), new Sehir("Brüksel", 50.85, 4.35),
            new Sehir("Viyana", 48.21, 16.37), new Sehir("Roma", 41.90, 12.50),
            new Sehir("Madrid", 40.42, -3.70), new Sehir("Lizbon", 38.72, -9.14),
            new Sehir("Atina", 37.98, 23.73), new Sehir("Sofya", 42.70, 23.32),
            new Sehir("Bükreş", 44.43, 26.10), new Sehir("Budapeşte", 47.50, 19.04),
            new Sehir("Prag", 50.08, 14.44), new Sehir("Varşova", 52.23, 21.01),
            new Sehir("Stokholm", 59.33, 18.07), new Sehir("Oslo", 59.91, 10.75),
            new Sehir("Kopenhag", 55.68, 12.57), new Sehir("Helsinki", 60.17, 24.94),
            new Sehir("Moskova", 55.76, 37.62), new Sehir("Kiev", 50.45, 30.52),
            new Sehir("Bakü", 40.41, 49.87), new Sehir("Tiflis", 41.72, 44.79),
            new Sehir("Tahran", 35.69, 51.39), new Sehir("Dubai", 25.20, 55.27),
            new Sehir("Riyad", 24.71, 46.68), new Sehir("Doha", 25.29, 51.53),
            new Sehir("Kahire", 30.04, 31.24), new Sehir("Tel Aviv", 32.09, 34.78),
            new Sehir("New York", 40.71, -74.01), new Sehir("Los Angeles", 34.05, -118.24),
            new Sehir("Chicago", 41.88, -87.63), new Sehir("Toronto", 43.65, -79.38),
            new Sehir("San Francisco", 37.77, -122.42), new Sehir("Meksiko", 19.43, -99.13),
            new Sehir("São Paulo", -23.55, -46.63), new Sehir("Buenos Aires", -34.60, -58.38),
            new Sehir("Tokyo", 35.68, 139.69), new Sehir("Seul", 37.57, 126.98),
            new Sehir("Pekin", 39.90, 116.41), new Sehir("Şanghay", 31.23, 121.47),
            new Sehir("Hong Kong", 22.32, 114.17), new Sehir("Singapur", 1.35, 103.82),
            new Sehir("Bangkok", 13.76, 100.50), new Sehir("Delhi", 28.61, 77.21),
            new Sehir("Mumbai", 19.08, 72.88), new Sehir("Sidney", -33.87, 151.21),
            new Sehir("Melbourne", -37.81, 144.96), new Sehir("Johannesburg", -26.20, 28.05),
            new Sehir("Almatı", 43.24, 76.89), new Sehir("Taşkent", 41.30, 69.24),
            new Sehir("Bişkek", 42.87, 74.59), new Sehir("Aşkabat", 37.96, 58.33),
            new Sehir("Saraybosna", 43.86, 18.41), new Sehir("Üsküp", 41.99, 21.43),
            new Sehir("Belgrad", 44.79, 20.45), new Sehir("Zagreb", 45.81, 15.98),
            new Sehir("Dublin", 53.35, -6.26), new Sehir("Zürih", 47.38, 8.54),
            new Sehir("Münih", 48.14, 11.58), new Sehir("Frankfurt", 50.11, 8.68),
            new Sehir("Hamburg", 53.55, 9.99), new Sehir("Köln", 50.94, 6.96),
            new Sehir("Barselona", 41.39, 2.17), new Sehir("Milano", 45.46, 9.19),
    };

    /** Zone ids whose last part is not the Turkish name of the city. */
    private static final Map<String, String> BOLGE = new HashMap<>();

    static {
        String[][] b = {
                {"Istanbul", "İstanbul"}, {"London", "Londra"}, {"Brussels", "Brüksel"}, {"Vienna", "Viyana"},
                {"Rome", "Roma"}, {"Lisbon", "Lizbon"}, {"Athens", "Atina"}, {"Sofia", "Sofya"},
                {"Bucharest", "Bükreş"}, {"Budapest", "Budapeşte"}, {"Prague", "Prag"}, {"Warsaw", "Varşova"},
                {"Stockholm", "Stokholm"}, {"Copenhagen", "Kopenhag"}, {"Moscow", "Moskova"}, {"Kiev", "Kiev"},
                {"Kyiv", "Kiev"}, {"Baku", "Bakü"}, {"Tbilisi", "Tiflis"}, {"Tehran", "Tahran"},
                {"Riyadh", "Riyad"}, {"Cairo", "Kahire"}, {"Tel_Aviv", "Tel Aviv"}, {"Jerusalem", "Kudüs"},
                {"New_York", "New York"}, {"Los_Angeles", "Los Angeles"}, {"Mexico_City", "Meksiko"},
                {"Sao_Paulo", "São Paulo"}, {"Buenos_Aires", "Buenos Aires"}, {"Seoul", "Seul"},
                {"Shanghai", "Şanghay"}, {"Hong_Kong", "Hong Kong"}, {"Singapore", "Singapur"},
                {"Kolkata", "Kalküta"}, {"Sydney", "Sidney"}, {"Nicosia", "Lefkoşa"}, {"Famagusta", "Gazimağusa"},
                {"Almaty", "Almatı"}, {"Tashkent", "Taşkent"}, {"Bishkek", "Bişkek"}, {"Ashgabat", "Aşkabat"},
                {"Sarajevo", "Saraybosna"}, {"Skopje", "Üsküp"}, {"Belgrade", "Belgrad"}, {"Zurich", "Zürih"},
                {"Berlin", "Berlin"}, {"Paris", "Paris"}, {"Madrid", "Madrid"}, {"Amsterdam", "Amsterdam"},
                {"Dubai", "Dubai"}, {"Tokyo", "Tokyo"}, {"Chicago", "Chicago"}, {"Toronto", "Toronto"},
                {"Helsinki", "Helsinki"}, {"Oslo", "Oslo"}, {"Dublin", "Dublin"}, {"Kiritimati", "Kiritimati"},
        };
        for (String[] e : b) BOLGE.put(e[0], e[1]);
    }

    /** The city of the phone's time zone ("Europe/Istanbul" → "İstanbul"); never empty. */
    public static String saatDilimiSehri() {
        return bolgeSehri(TimeZone.getDefault().getID());
    }

    /** The city of zone [id]. */
    public static String bolgeSehri(String id) {
        if (id == null || id.isEmpty()) return "";
        int i = id.lastIndexOf('/');
        String son = i >= 0 ? id.substring(i + 1) : id;
        String t = BOLGE.get(son);
        if (t != null) return t;
        if (son.startsWith("GMT") || son.startsWith("UTC") || son.startsWith("Etc")) return son;
        return son.replace('_', ' ');
    }

    /** The city whose name is the zone's city, if the table has it (for weather without a location). */
    public static Sehir saatDilimiKonumu() {
        return bul(saatDilimiSehri());
    }

    /** The city named [ad] (case and Turkish letters folded), or null. */
    public static Sehir bul(String ad) {
        if (ad == null) return null;
        String k = katla(ad);
        for (Sehir s : TURKIYE) if (katla(s.ad).equals(k)) return s;
        for (Sehir s : DUNYA) if (katla(s.ad).equals(k)) return s;
        return null;
    }

    /** The nearest city of the tables to ([enlem], [boylam]); in Turkey only provinces count. */
    public static Sehir enYakin(double enlem, double boylam) {
        Sehir en = null;
        double ed = Double.MAX_VALUE;
        for (Sehir s : TURKIYE) {
            double dd = mesafeKm(enlem, boylam, s.enlem, s.boylam);
            if (dd < ed) {
                ed = dd;
                en = s;
            }
        }
        // a point far from every province (abroad): the world table decides
        if (ed > 160) {
            for (Sehir s : DUNYA) {
                double dd = mesafeKm(enlem, boylam, s.enlem, s.boylam);
                if (dd < ed) {
                    ed = dd;
                    en = s;
                }
            }
        }
        return en;
    }

    /** Great-circle distance in km (haversine). */
    public static double mesafeKm(double a1, double o1, double a2, double o2) {
        double r = 6371.0;
        double da = Math.toRadians(a2 - a1);
        double dob = Math.toRadians(o2 - o1);
        double h = Math.sin(da / 2) * Math.sin(da / 2) + Math.cos(Math.toRadians(a1)) * Math.cos(Math.toRadians(a2))
                * Math.sin(dob / 2) * Math.sin(dob / 2);
        return 2 * r * Math.asin(Math.min(1.0, Math.sqrt(h)));
    }

    /** Folds case and the Turkish letters to ASCII, for comparisons ("İzmir" = "izmir" = "IZMIR"). */
    public static String katla(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (char ch : s.toCharArray()) {
            switch (ch) {
                case 'ç': case 'Ç': b.append('c'); break;
                case 'ğ': case 'Ğ': b.append('g'); break;
                case 'ı': case 'I': case 'İ': case 'i': b.append('i'); break;
                case 'ö': case 'Ö': b.append('o'); break;
                case 'ş': case 'Ş': b.append('s'); break;
                case 'ü': case 'Ü': b.append('u'); break;
                case 'â': case 'Â': b.append('a'); break;
                case 'î': case 'Î': b.append('i'); break;
                case 'û': case 'Û': b.append('u'); break;
                case 'ã': b.append('a'); break;
                default: b.append(Character.toLowerCase(ch));
            }
        }
        return b.toString().toLowerCase(Locale.ROOT);
    }
}
