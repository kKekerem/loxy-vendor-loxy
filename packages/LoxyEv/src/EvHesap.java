/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.anaekran;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The search field's calculator and unit converter (like Spotlight): "12*(3+4)", "2^10", "%18 of 250",
 * "15 km mil", "70 kg lb", "36,6 c f", "3 saat dakika". A recursive-descent parser over decimals (comma or point),
 * + − × ÷ ^ %, parentheses and a few functions (karekök/sqrt, sin, cos, tan in degrees, ln, log, pi, e).
 * Returns null when the text is not a calculation, so the search shows only real answers.
 */
public final class EvHesap {

    private EvHesap() {
    }

    /** A result: what to show big ([sonuc]) and how it was read ([ifade]). */
    public static final class Sonuc {
        public final String ifade;
        public final String sonuc;
        /** The plain value (for copying). */
        public final String deger;

        Sonuc(String ifade, String sonuc, String deger) {
            this.ifade = ifade;
            this.sonuc = sonuc;
            this.deger = deger;
        }
    }

    private static final MathContext MC = new MathContext(16, RoundingMode.HALF_EVEN);

    /** Calculates [s] if it is a calculation or a conversion. */
    public static Sonuc hesapla(String s) {
        if (s == null) return null;
        String t = s.trim();
        if (t.isEmpty()) return null;
        Sonuc d = cevir(t);
        if (d != null) return d;
        // a calculation needs an operator or a function: "12" alone is not a calculation
        if (!t.matches(".*[-+*/×÷x^%()].*") && !t.matches("(?i).*(sqrt|karekök|sin|cos|tan|ln|log|pi|π).*")) {
            return null;
        }
        if (!t.matches("[0-9.,\\s+\\-*/×÷xX^%()a-zA-ZçÇğĞıİöÖşŞüÜπ]+")) return null;
        try {
            Ayristirici a = new Ayristirici(t);
            double v = a.ifade();
            a.bosluk();
            if (a.i < a.s.length()) return null;
            if (Double.isNaN(v) || Double.isInfinite(v)) return null;
            String g = bicim(v);
            return new Sonuc(t.replace('*', '×').replace('/', '÷') + " =", g, g.replace(".", "").replace(',', '.'));
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Turkish number style: 1.234.567,89 (at most 10 decimals, no trailing zeros). */
    public static String bicim(double v) {
        if (Math.abs(v) >= 1e15 || (Math.abs(v) < 1e-9 && v != 0)) {
            return String.format(Locale.ROOT, "%.6e", v).replace('.', ',');
        }
        BigDecimal b = new BigDecimal(v, MC).setScale(10, RoundingMode.HALF_EVEN).stripTrailingZeros();
        String p = b.toPlainString();
        boolean eksi = p.startsWith("-");
        if (eksi) p = p.substring(1);
        String tam = p;
        String ondalik = "";
        int n = p.indexOf('.');
        if (n >= 0) {
            tam = p.substring(0, n);
            ondalik = p.substring(n + 1);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < tam.length(); i++) {
            if (i > 0 && (tam.length() - i) % 3 == 0) sb.append('.');
            sb.append(tam.charAt(i));
        }
        if (!ondalik.isEmpty()) sb.append(',').append(ondalik);
        return (eksi ? "−" : "") + sb;
    }

    // ------------------------------------------------------------------ the parser

    private static final class Ayristirici {
        final String s;
        int i;

        Ayristirici(String s) {
            this.s = s.toLowerCase(new Locale("tr", "TR"));
        }

        void bosluk() {
            while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
        }

        boolean al(char c) {
            bosluk();
            if (i < s.length() && s.charAt(i) == c) {
                i++;
                return true;
            }
            return false;
        }

        boolean alKelime(String k) {
            bosluk();
            if (s.startsWith(k, i)) {
                i += k.length();
                return true;
            }
            return false;
        }

        /** ifade = terim (('+' | '−') terim)* */
        double ifade() {
            double v = terim();
            while (true) {
                if (al('+')) {
                    double r = terim();
                    // "250 + %18" → 250 × 1,18
                    v = yuzdeMi ? v * (1 + r / 100) : v + r;
                    yuzdeMi = false;
                } else if (al('-') || al('−')) {
                    double r = terim();
                    v = yuzdeMi ? v * (1 - r / 100) : v - r;
                    yuzdeMi = false;
                } else {
                    return v;
                }
            }
        }

        boolean yuzdeMi;

        /** terim = us (('×' | '÷') us)* */
        double terim() {
            double v = us();
            while (true) {
                if (al('*') || al('×') || al('x')) {
                    double r = us();
                    v = yuzdeMi ? v * r / 100 : v * r;
                    yuzdeMi = false;
                } else if (al('/') || al('÷')) {
                    double r = us();
                    if (r == 0) throw new ArithmeticException("sıfıra bölme");
                    v = v / r;
                } else {
                    return v;
                }
            }
        }

        /** us = tekli ('^' us)? (right-associative) */
        double us() {
            double v = tekli();
            if (al('^')) return Math.pow(v, us());
            return v;
        }

        double tekli() {
            if (al('-') || al('−')) return -tekli();
            if (al('+')) return tekli();
            if (al('%')) {
                // "%18" before a number: a percentage
                double v = birincil();
                yuzdeMi = true;
                return v;
            }
            double v = birincil();
            if (al('%')) {
                yuzdeMi = true;
            }
            return v;
        }

        double birincil() {
            bosluk();
            if (al('(')) {
                double v = ifade();
                if (!al(')')) throw new IllegalArgumentException("parantez");
                return v;
            }
            if (alKelime("pi") || alKelime("π")) return Math.PI;
            if (alKelime("karekök") || alKelime("sqrt") || alKelime("kök")) return Math.sqrt(birincil());
            if (alKelime("sin")) return Math.sin(Math.toRadians(birincil()));
            if (alKelime("cos")) return Math.cos(Math.toRadians(birincil()));
            if (alKelime("tan")) return Math.tan(Math.toRadians(birincil()));
            if (alKelime("ln")) return Math.log(birincil());
            if (alKelime("log")) return Math.log10(birincil());
            if (alKelime("e") && (i >= s.length() || !Character.isLetter(s.charAt(i)))) return Math.E;
            return sayi();
        }

        double sayi() {
            bosluk();
            int b = i;
            while (i < s.length() && (Character.isDigit(s.charAt(i)) || s.charAt(i) == '.' || s.charAt(i) == ',')) {
                i++;
            }
            if (b == i) throw new IllegalArgumentException("sayı yok");
            return sayiOku(s.substring(b, i));
        }
    }

    /**
     * Reads "1.234,5", "1,5", "1.5", "1234": a comma is the decimal mark; points are thousands separators when
     * they group by three, otherwise a decimal mark.
     */
    static double sayiOku(String t) {
        if (t.indexOf(',') >= 0) {
            return Double.parseDouble(t.replace(".", "").replace(',', '.'));
        }
        int n = t.indexOf('.');
        if (n >= 0 && t.lastIndexOf('.') != n) return Double.parseDouble(t.replace(".", ""));
        if (n >= 0 && t.length() - n - 1 == 3 && n <= 3 && n > 0) {
            // "1.500" reads as fifteen hundred in Turkish
            return Double.parseDouble(t.replace(".", ""));
        }
        return Double.parseDouble(t);
    }

    // ------------------------------------------------------------------ units

    /** A unit: its group, its factor to the group's base (temperature is special). */
    private static final class Birim {
        final String grup;
        final double carpan;
        final String ad;

        Birim(String grup, double carpan, String ad) {
            this.grup = grup;
            this.carpan = carpan;
            this.ad = ad;
        }
    }

    private static final Map<String, Birim> BIRIM = new HashMap<>();

    private static void b(String grup, double carpan, String ad, String... adlar) {
        Birim x = new Birim(grup, carpan, ad);
        for (String a : adlar) BIRIM.put(a, x);
    }

    static {
        b("uzunluk", 1, "m", "m", "metre", "meter");
        b("uzunluk", 1000, "km", "km", "kilometre");
        b("uzunluk", 0.01, "cm", "cm", "santim", "santimetre");
        b("uzunluk", 0.001, "mm", "mm", "milimetre");
        b("uzunluk", 1609.344, "mil", "mil", "mile", "miles", "mi");
        b("uzunluk", 0.3048, "ft", "ft", "feet", "fit", "ayak");
        b("uzunluk", 0.0254, "inç", "inç", "inc", "inch", "in");
        b("uzunluk", 0.9144, "yarda", "yd", "yarda", "yard");
        b("uzunluk", 1852, "deniz mili", "nmi", "denizmili");
        b("kütle", 1, "kg", "kg", "kilo", "kilogram");
        b("kütle", 0.001, "g", "g", "gr", "gram");
        b("kütle", 1000, "ton", "ton", "t");
        b("kütle", 0.45359237, "lb", "lb", "lbs", "pound", "libre");
        b("kütle", 0.028349523125, "oz", "oz", "ons", "ounce");
        b("hacim", 1, "L", "l", "litre", "lt");
        b("hacim", 0.001, "mL", "ml", "mililitre");
        b("hacim", 3.785411784, "galon", "gal", "galon", "gallon");
        b("hacim", 0.2365882365, "fincan", "cup", "fincan");
        b("hız", 1, "km/sa", "km/s", "km/sa", "kmh", "km/h");
        b("hız", 1.609344, "mil/sa", "mph", "mil/sa");
        b("hız", 3.6, "m/sn", "m/sn", "m/s");
        b("hız", 1.852, "knot", "knot", "kn", "deniz");
        b("zaman", 1, "sn", "sn", "saniye", "s", "sec");
        b("zaman", 60, "dk", "dk", "dakika", "min");
        b("zaman", 3600, "sa", "sa", "saat", "h");
        b("zaman", 86400, "gün", "gün", "gun", "day");
        b("zaman", 604800, "hafta", "hafta", "week");
        b("alan", 1, "m²", "m2", "m²", "metrekare");
        b("alan", 10000, "hektar", "ha", "hektar");
        b("alan", 1000, "dönüm", "dönüm", "donum", "dekar");
        b("alan", 1e6, "km²", "km2", "km²");
        b("alan", 4046.8564224, "akre", "acre", "akre");
        b("veri", 1, "B", "b", "bayt", "byte");
        b("veri", 1024, "KB", "kb", "kilobayt");
        b("veri", 1048576, "MB", "mb", "megabayt");
        b("veri", 1073741824, "GB", "gb", "gigabayt");
        b("veri", 1099511627776.0, "TB", "tb", "terabayt");
        b("enerji", 1, "kcal", "kcal", "kalori");
        b("enerji", 0.239005736, "kJ", "kj", "kilojoule");
        b("sıcaklık", 0, "°C", "c", "°c", "celsius", "santigrat");
        b("sıcaklık", 1, "°F", "f", "°f", "fahrenheit");
        b("sıcaklık", 2, "K", "k", "kelvin");
    }

    /** "15 km mil", "15 km to mi", "15 km kaç mil", "36,6 c f". */
    static Sonuc cevir(String t) {
        String s = t.toLowerCase(new Locale("tr", "TR")).replace(" kaç ", " ").replace(" to ", " ")
                .replace(" in ", " ").replace("=", " ").replace(" → ", " ").replace("->", " ").trim();
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("^(-?[0-9][0-9.,]*)\\s*([a-zçğıöşü°/²0-9]+)\\s+([a-zçğıöşü°/²0-9]+)$").matcher(s);
        if (!m.matches()) return null;
        Birim a = BIRIM.get(m.group(2));
        Birim b = BIRIM.get(m.group(3));
        if (a == null || b == null || !a.grup.equals(b.grup) || a == b) return null;
        double v;
        try {
            v = sayiOku(m.group(1));
        } catch (NumberFormatException e) {
            return null;
        }
        double r;
        if (a.grup.equals("sıcaklık")) {
            double c = a.carpan == 0 ? v : a.carpan == 1 ? (v - 32) * 5 / 9 : v - 273.15;
            r = b.carpan == 0 ? c : b.carpan == 1 ? c * 9 / 5 + 32 : c + 273.15;
        } else {
            r = v * a.carpan / b.carpan;
        }
        String g = bicim(r);
        return new Sonuc(bicim(v) + " " + a.ad + " =", g + " " + b.ad, g.replace(".", "").replace(',', '.'));
    }
}
