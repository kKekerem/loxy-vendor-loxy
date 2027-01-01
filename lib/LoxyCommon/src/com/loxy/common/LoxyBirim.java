/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Units somebody writes in one breath (detail 33): "5 mil", "70 f", "180 cm kaç inç", "5'11". Fixed factors only, so it
 * works without a network and is never out of date; money is therefore not here.
 */
public final class LoxyBirim {

    /** The answer: {@code deger} "8,05", {@code birim} "km", {@code soru} "5 mil". */
    public static final class Sonuc {
        public final String deger;
        public final String birim;
        public final String soru;

        Sonuc(String deger, String birim, String soru) {
            this.deger = deger;
            this.birim = birim;
            this.soru = soru;
        }

        public String yazi() {
            return deger + " " + birim;
        }
    }

    private static final class Birim {
        final char tur;
        final String ad;
        final BigDecimal carpan;
        final BigDecimal kayma;
        final String hedef;
        final String[] adlar;

        Birim(char tur, String ad, String carpan, String kayma, String hedef, String... adlar) {
            this.tur = tur;
            this.ad = ad;
            this.carpan = kesir(carpan);
            this.kayma = kesir(kayma);
            this.hedef = hedef;
            this.adlar = adlar;
        }

        private static BigDecimal kesir(String s) {
            int i = s.indexOf('/');
            return i < 0 ? new BigDecimal(s)
                    : new BigDecimal(s.substring(0, i)).divide(new BigDecimal(s.substring(i + 1)), MC);
        }
    }

    private static final MathContext MC = new MathContext(24, RoundingMode.HALF_EVEN);
    private static final List<Birim> BIRIMLER = new ArrayList<>();

    /** A name that starts with "~" is too short to mean a unit by itself ("4 g"): it counts beside a second unit. */
    private static void ekle(char tur, String ad, String carpan, String hedef, String... adlar) {
        BIRIMLER.add(new Birim(tur, ad, carpan, "0", hedef, adlar));
    }

    static {
        // length, in metres
        ekle('u', "mil", "1609.344", "km", "mil", "mile", "miles", "mi");
        ekle('u', "deniz mili", "1852", "km", "deniz mili", "nautical mile", "nmi");
        ekle('u', "yarda", "0.9144", "m", "yarda", "yard", "yards", "yd");
        ekle('u', "fit", "0.3048", "m", "fit", "ayak", "ft", "feet", "foot", "'");
        ekle('u', "inç", "0.0254", "cm", "inc", "in", "inch", "inches", "parmak", "\"");
        ekle('u', "km", "1000", "mil", "km", "kilometre", "kilometer");
        ekle('u', "m", "1", "fit", "metre", "meter", "~m", "mt");
        ekle('u', "cm", "0.01", "inç", "cm", "santim", "santimetre", "centimeter");
        ekle('u', "mm", "0.001", "inç", "mm", "milimetre", "millimeter");
        // weight, in kilograms
        ekle('k', "libre", "0.45359237", "kg", "libre", "pound", "pounds", "lb", "lbs", "paunt");
        ekle('k', "ons altın", "0.0311034768", "g", "ons altin", "altin ons", "troy ons", "troy ounce", "ozt");
        ekle('k', "ons", "0.028349523125", "g", "ons", "oz", "ounce", "ounces");
        ekle('k', "stone", "6.35029318", "kg", "stone", "~st");
        ekle('k', "kg", "1", "libre", "kg", "kilo", "kilogram");
        ekle('k', "g", "0.001", "ons", "gram", "gr", "~g");
        ekle('k', "ton", "1000", "kg", "ton", "tonne");
        // volume, in litres
        ekle('h', "galon", "3.785411784", "L", "galon", "gallon", "gallons", "gal");
        ekle('h', "su bardağı", "0.2", "ml", "su bardagi", "bardak");
        ekle('h', "çay bardağı", "0.1", "ml", "cay bardagi");
        ekle('h', "yemek kaşığı", "0.015", "ml", "yemek kasigi", "tbsp");
        ekle('h', "tatlı kaşığı", "0.01", "ml", "tatli kasigi");
        ekle('h', "çay kaşığı", "0.005", "ml", "cay kasigi", "tsp");
        ekle('h', "cup", "0.2365882365", "ml", "cup", "cups");
        ekle('h', "sıvı ons", "0.0295735295625", "ml", "sivi ons", "fl oz", "floz");
        ekle('h', "L", "1", "galon", "litre", "liter", "lt", "~l");
        ekle('h', "ml", "0.001", "su bardağı", "ml", "mililitre", "milliliter");
        ekle('h', "cl", "0.01", "ml", "cl", "santilitre");
        // temperature, in °C
        BIRIMLER.add(new Birim('t', "°F", "5/9", "-160/9", "°C", "fahrenheit", "fahrenhayt", "f"));
        BIRIMLER.add(new Birim('t', "°C", "1", "0", "°F", "santigrat", "celsius", "derece", "c"));
        BIRIMLER.add(new Birim('t', "K", "1", "-273.15", "°C", "kelvin", "~k"));
        // speed, in m/s
        ekle('v', "mil/sa", "0.44704", "km/sa", "mil/sa", "mil/saat", "mph");
        ekle('v', "knot", "1852/3600", "km/sa", "knot", "knots", "kn", "deniz mili/saat");
        ekle('v', "km/sa", "1000/3600", "mil/sa", "km/sa", "km/saat", "km/h", "kmh", "kms/h");
        ekle('v', "m/sn", "1", "km/sa", "m/sn", "m/s", "metre/saniye");
        // area, in m²
        ekle('a', "dönüm", "1000", "m²", "donum");
        ekle('a', "hektar", "10000", "dönüm", "hektar", "hectare", "ha");
        ekle('a', "akre", "4046.8564224", "dönüm", "akre", "acre", "acres");
        ekle('a', "ft²", "0.09290304", "m²", "ft2", "fit kare", "sqft", "sq ft");
        ekle('a', "m²", "1", "dönüm", "m2", "metrekare", "metre kare");
        ekle('a', "km²", "1000000", "dönüm", "km2", "kilometrekare");
        // power, in kW; the "beygir" of car papers is the metric one
        ekle('g', "beygir", "0.73549875", "kW", "beygir", "bg", "hp", "ps", "beygir gucu");
        ekle('g', "kW", "1", "beygir", "kw", "kilovat", "kilowatt");
        // pressure, in bar
        ekle('b', "psi", "0.0689475729", "bar", "psi");
        ekle('b', "atm", "1.01325", "bar", "atm", "atmosfer");
        ekle('b', "bar", "1", "psi", "bar");
        // energy, in kJ
        ekle('e', "kcal", "4.184", "kJ", "kcal", "kalori", "kilokalori");
        ekle('e', "kJ", "1", "kcal", "kj", "kilojul");
        // what a connection carries, in megabits a second
        ekle('d', "Mb/sn", "1", "MB/sn", "mbps", "mbit", "megabit");
        ekle('d', "MB/sn", "8", "Mb/sn", "mb/s", "mb/sn", "megabayt/saniye");
        // time, in minutes
        ekle('z', "saniye", "1/60", "dakika", "saniye", "sn");
        ekle('z', "dakika", "1", "saat", "dakika", "dk", "dak");
        ekle('z', "saat", "60", "dakika", "saat", "sa");
        ekle('z', "gün", "1440", "saat", "gun");
        ekle('z', "hafta", "10080", "gün", "hafta");
    }

    private LoxyBirim() {
    }

    /** A number, or a short sum, in front of the unit. */
    private static final Pattern MIKTAR = Pattern.compile("^([-−–+]?[0-9(][0-9.,+*/×÷()\\-−– ]*)(.*)$");
    private static final Pattern FIT_INC = Pattern.compile(
            "^([0-9]{1,2}) ?(?:'|’|′|ft|fit|feet) ?([0-9]{1,2}(?:[.,][0-9]+)?) ?(?:\"|”|″|''|in|inc|inch)?$");

    /** What [yazi] asks for, null when it is no amount of something. */
    public static Sonuc cevir(CharSequence yazi) {
        if (yazi == null || yazi.length() < 2 || yazi.length() > 60) return null;
        String s = LoxyHarf.sade(yazi).replace('²', '2').replace("°", "").replace('\u00a0', ' ')
                .trim().replaceAll("\\s+", " ");
        Matcher boy = FIT_INC.matcher(s);
        if (boy.matches()) {
            BigDecimal inc = new BigDecimal(boy.group(1)).multiply(BigDecimal.valueOf(12))
                    .add(new BigDecimal(boy.group(2).replace(',', '.')));
            return new Sonuc(goster(inc.multiply(new BigDecimal("2.54"))), "cm",
                    boy.group(1) + " fit " + boy.group(2).replace('.', ',') + " inç");
        }
        Matcher m = MIKTAR.matcher(s);
        if (!m.matches()) return null;
        String ifade = LoxyHesap.anla(m.group(1));
        if (ifade == null) return null;
        BigDecimal miktar;
        try {
            miktar = LoxyHesap.hesapla(ifade, true);
        } catch (LoxyHesap.Tanimsiz t) {
            return null;
        }
        if (miktar == null) return null;
        String kalan = (" " + m.group(2) + " ").replaceAll("->|→|=|\\?", " ").replace(" kac ", " ")
                .replace(" eder ", " ").replace(" yapar ", " ").replace(" to ", " ").replaceAll("\\s+", " ").trim();
        if (kalan.isEmpty()) return null;
        Birim neden = bul(kalan, false);
        Birim neye = neden == null ? null : adiyla(neden.hedef);
        // "180 cm inç", "5 ft in cm": the first unit is as long as it can be
        for (int i = kalan.lastIndexOf(' '); neden == null && i > 0; i = kalan.lastIndexOf(' ', i - 1)) {
            Birim ilk = bul(kalan.substring(0, i), true);
            String son = kalan.substring(i + 1);
            Birim ikinci = bul(son.startsWith("in ") ? son.substring(3) : son, true);
            if (ilk != null && ikinci != null && ilk != ikinci && ilk.tur == ikinci.tur) {
                neden = ilk;
                neye = ikinci;
            }
        }
        if (neden == null || neye == null) return null;
        if (miktar.signum() < 0 && neden.tur != 't') return null;
        BigDecimal temel = miktar.multiply(neden.carpan, MC).add(neden.kayma, MC);
        BigDecimal r = temel.subtract(neye.kayma, MC).divide(neye.carpan, MC);
        if (r.precision() - r.scale() > 15) return null;
        return new Sonuc(goster(r), neye.ad, LoxyHesap.okunur(ifade) + " " + neden.ad);
    }

    /** Two places after the comma; a small value keeps three digits that say something. */
    private static String goster(BigDecimal v) {
        BigDecimal r = v.setScale(2, RoundingMode.HALF_UP);
        if (v.abs().compareTo(BigDecimal.ONE) < 0) r = v.round(new MathContext(3, RoundingMode.HALF_UP));
        return LoxyHesap.grupla(LoxyHesap.sayi(r));
    }

    private static Birim adiyla(String ad) {
        for (Birim b : BIRIMLER) if (b.ad.equals(ad)) return b;
        return null;
    }

    private static Birim bul(String s, boolean yaninda) {
        for (Birim b : BIRIMLER) {
            for (String ad : b.adlar) {
                if (ad.charAt(0) == '~' ? yaninda && s.equals(ad.substring(1)) : s.equals(ad)) return b;
            }
        }
        return null;
    }
}
