/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;

/**
 * The one arithmetic of Loxy (403): Loxy Hesap Makinesi and the app search ("12x8") calculate with it.
 *
 * <p>Expressions are kept the way they are shown, without the dots between the thousands: digits, a decimal comma,
 * {@code + − × ÷ % ^ ! ( )}, {@code √ π e} and {@code sin cos tan ln log}. Numbers are decimal and exact (34 digits
 * while calculating, 15 shown), so 0,1 + 0,2 is 0,3.
 *
 * <p>What people expect rather than what a textbook says: {@code 100 + %20} is 120 (the percentage is taken of what
 * stands before it), {@code 2(3+4)} multiplies, an unfinished end ("12 ×") is left out, "%20" and "20%" are the same.
 */
public final class LoxyHesap {

    public static final char ARTI = '+';
    public static final char EKSI = '−';
    public static final char CARPI = '×';
    public static final char BOLU = '÷';

    /** Most digits that are shown; a longer whole number is written with a power of ten. */
    private static final int GORUNEN = 15;
    private static final MathContext MC = new MathContext(34, RoundingMode.HALF_EVEN);
    private static final String[] ISLEVLER = {"sin", "cos", "tan", "ln", "log"};

    private LoxyHesap() {
    }

    /** There is no answer: a division by zero, the root of a negative number. */
    public static final class Tanimsiz extends ArithmeticException {
        Tanimsiz() {
            super("undefined");
        }
    }

    public static boolean islem(char c) {
        return c == ARTI || c == EKSI || c == CARPI || c == BOLU || c == '^';
    }

    private static boolean rakam(char c) {
        return c >= '0' && c <= '9';
    }

    /** The end of a value: a digit, a closed bracket, a percentage, a constant. */
    private static boolean degerSonu(char c) {
        return rakam(c) || c == ',' || c == ')' || c == '%' || c == '!' || c == 'π' || c == 'e';
    }

    // ------------------------------------------------------------------ writing with keys

    /** {@code ifade} after the key {@code tus}: a digit, ",", an operation, "%", "( )", "⌫", or a function name. */
    public static String yaz(String ifade, String tus) {
        final char son = ifade.isEmpty() ? 0 : ifade.charAt(ifade.length() - 1);
        switch (tus) {
            case "⌫":
                return sil(ifade);
            case "( )": {
                int acik = 0;
                for (int i = 0; i < ifade.length(); i++) {
                    if (ifade.charAt(i) == '(') acik++;
                    else if (ifade.charAt(i) == ')') acik--;
                }
                return ifade + (acik > 0 && degerSonu(son) ? ")" : "(");
            }
            case ",": {
                int i = ifade.length();
                while (i > 0 && (rakam(ifade.charAt(i - 1)) || ifade.charAt(i - 1) == ',')) i--;
                String sayi = ifade.substring(i);
                return sayi.indexOf(',') >= 0 ? ifade : ifade + (sayi.isEmpty() ? "0," : ",");
            }
            case "%":
            case "!":
                return degerSonu(son) && son != ',' ? ifade + tus : ifade;
            case "x²":
                return degerSonu(son) ? ifade + "^2" : ifade;
            case "1/x":
                return degerSonu(son) ? ifade + "^" + EKSI + "1" : ifade + "1" + BOLU;
            case "10^":
                return degerSonu(son) ? ifade + CARPI + tus : ifade + tus;
            case "sin":
            case "cos":
            case "tan":
            case "ln":
            case "log":
                return ifade + tus + "(";
            default:
        }
        final char c = tus.charAt(0);
        if (islem(c)) {
            if (ifade.isEmpty() || son == '(') return c == EKSI ? ifade + c : ifade;
            if (islem(son)) {
                // "×−" is a real beginning (5 × −3); every other pair is a change of mind.
                if (c == EKSI && (son == CARPI || son == BOLU || son == '^')) return ifade + c;
                String kok = ifade.substring(0, ifade.length() - 1);
                if (!kok.isEmpty() && islem(kok.charAt(kok.length() - 1))) kok = kok.substring(0, kok.length() - 1);
                return kok.isEmpty() || kok.endsWith("(") ? (c == EKSI ? kok + c : kok) : kok + c;
            }
            return son == ',' ? ifade.substring(0, ifade.length() - 1) + c : ifade + c;
        }
        if (rakam(c)) {
            // "05" is "5"
            int n = ifade.length();
            if (son == '0' && (n == 1 || !rakam(ifade.charAt(n - 2)) && ifade.charAt(n - 2) != ',')) {
                return ifade.substring(0, n - 1) + c;
            }
        }
        return ifade + tus;
    }

    /** Takes the last sign away; a function name goes as a whole. */
    public static String sil(String ifade) {
        for (String s : ISLEVLER) if (ifade.endsWith(s + "(")) return kes(ifade, s.length() + 1);
        return ifade.isEmpty() ? ifade : kes(ifade, 1);
    }

    private static String kes(String s, int n) {
        return s.substring(0, s.length() - n);
    }

    // ------------------------------------------------------------------ calculating

    /** The value of {@code ifade}, null when there is nothing to calculate yet. Angles in degrees or radians. */
    public static BigDecimal hesapla(String ifade, boolean derece) throws Tanimsiz {
        String s = ifade;
        while (!s.isEmpty()) {
            char son = s.charAt(s.length() - 1);
            if (islem(son) || son == '(' || son == '√') s = kes(s, 1);
            else if (Character.isLetter(son) && son != 'π' && son != 'e') s = kes(s, 1);
            else break;
        }
        if (s.isEmpty()) return null;
        try {
            return new Cozucu(s, derece).coz();
        } catch (Tanimsiz t) {
            throw t;
        } catch (ArithmeticException | IllegalArgumentException e) {
            return null;
        }
    }

    /** True when there is something to work out: more than a number standing alone. */
    public static boolean islemVar(String ifade) {
        for (int i = 0; i < ifade.length(); i++) {
            char c = ifade.charAt(i);
            if (islem(c) && i > 0 || c == '%' || c == '!' || c == '√' || c == 'π' || Character.isLetter(c)) {
                return true;
            }
        }
        return false;
    }

    /** The last step of {@code ifade} ("5+3" → "+3"), done again by a second "="; "" when there is none. */
    public static String sonAdim(String ifade) {
        int derinlik = 0;
        for (int i = ifade.length() - 1; i > 0; i--) {
            char c = ifade.charAt(i);
            if (c == ')') derinlik++;
            else if (c == '(') derinlik--;
            else if (derinlik == 0 && islem(c) && degerSonu(ifade.charAt(i - 1))) return ifade.substring(i);
        }
        return "";
    }

    private static final class Cozucu {
        private final String s;
        private final boolean derece;
        private int i;
        /** The value just read was nothing but a percentage. */
        private boolean yuzde;

        Cozucu(String s, boolean derece) {
            this.s = s;
            this.derece = derece;
        }

        BigDecimal coz() {
            BigDecimal v = toplam();
            if (i != s.length()) throw new IllegalArgumentException("junk");
            return v;
        }

        private char bak() {
            return i < s.length() ? s.charAt(i) : 0;
        }

        private BigDecimal toplam() {
            BigDecimal v = carpim();
            while (bak() == ARTI || bak() == EKSI) {
                char op = s.charAt(i++);
                BigDecimal r = carpim();
                if (yuzde) r = v.multiply(r, MC); // 100 + %20: twenty percent of the hundred
                v = op == ARTI ? v.add(r, MC) : v.subtract(r, MC);
                yuzde = false;
            }
            return v;
        }

        private BigDecimal carpim() {
            BigDecimal v = tekli();
            while (true) {
                char c = bak();
                boolean bitisik = c == '(' || c == '√' || c == 'π' || Character.isLetter(c) || rakam(c) || c == '%';
                if (c != CARPI && c != BOLU && !bitisik) return v;
                if (!bitisik) i++;
                BigDecimal r = tekli();
                if (c == BOLU) {
                    if (r.signum() == 0) throw new Tanimsiz();
                    v = v.divide(r, MC);
                } else {
                    v = v.multiply(r, MC);
                }
                yuzde = false;
            }
        }

        private BigDecimal tekli() {
            if (bak() == EKSI) {
                i++;
                return tekli().negate();
            }
            if (bak() == ARTI) {
                i++;
                return tekli();
            }
            if (bak() == '%') { // written the Turkish way: %20
                i++;
                BigDecimal v = us().movePointLeft(2);
                yuzde = true;
                return v;
            }
            return us();
        }

        private BigDecimal us() {
            BigDecimal v = arka();
            if (bak() != '^') return v;
            i++;
            boolean eksi = bak() == EKSI;
            if (eksi) i++;
            BigDecimal u = us();
            yuzde = false;
            return kuvvet(v, eksi ? u.negate() : u);
        }

        private BigDecimal arka() {
            BigDecimal v = atom();
            yuzde = false;
            while (bak() == '%' || bak() == '!') {
                if (s.charAt(i) == '%' && i + 1 < s.length() && rakam(s.charAt(i + 1))) break; // 50%20
                if (s.charAt(i++) == '%') {
                    v = v.movePointLeft(2);
                    yuzde = true;
                } else {
                    v = carpanli(v);
                    yuzde = false;
                }
            }
            return v;
        }

        private BigDecimal atom() {
            char c = bak();
            if (c == '(') {
                i++;
                BigDecimal v = toplam();
                if (bak() == ')') i++;
                return v;
            }
            if (c == 'π') {
                i++;
                return new BigDecimal("3.1415926535897932384626433832795029");
            }
            if (c == '√') {
                i++;
                BigDecimal v = arka();
                if (v.signum() < 0) throw new Tanimsiz();
                return v.sqrt(MC);
            }
            for (String ad : ISLEVLER) {
                if (s.startsWith(ad, i)) {
                    i += ad.length();
                    return islev(ad, atom());
                }
            }
            if (c == 'e') {
                i++;
                return new BigDecimal("2.7182818284590452353602874713526625");
            }
            int bas = i;
            while (rakam(bak()) || bak() == ',') i++;
            if (bas == i) throw new IllegalArgumentException("number expected");
            String sayi = s.substring(bas, i).replace(',', '.');
            return new BigDecimal(sayi.endsWith(".") ? kes(sayi, 1) : sayi);
        }

        private BigDecimal islev(String ad, BigDecimal x) {
            if (ad.equals("ln") || ad.equals("log")) {
                if (x.signum() <= 0) throw new Tanimsiz();
                return kayan(ad.equals("ln") ? Math.log(x.doubleValue()) : Math.log10(x.doubleValue()));
            }
            double a = x.doubleValue();
            if (derece) {
                // the round angles exactly: sin 180° is 0, tan 90° does not exist
                double t = ((a % 360) + 360) % 360;
                if (ad.equals("tan") && (t == 90 || t == 270)) throw new Tanimsiz();
                if (t % 90 == 0) {
                    int q = (int) (t / 90);
                    if (ad.equals("sin")) return BigDecimal.valueOf(new int[] {0, 1, 0, -1}[q]);
                    if (ad.equals("cos")) return BigDecimal.valueOf(new int[] {1, 0, -1, 0}[q]);
                    return BigDecimal.ZERO;
                }
                a = Math.toRadians(a);
            }
            return kayan(ad.equals("sin") ? Math.sin(a) : ad.equals("cos") ? Math.cos(a) : Math.tan(a));
        }
    }

    /** A value from the floating functions: 14 sure digits, the noise around zero gone. */
    private static BigDecimal kayan(double d) {
        if (Double.isNaN(d) || Double.isInfinite(d)) throw new Tanimsiz();
        if (Math.abs(d) < 1e-15) return BigDecimal.ZERO;
        return new BigDecimal(d).round(new MathContext(14, RoundingMode.HALF_EVEN));
    }

    private static BigDecimal kuvvet(BigDecimal v, BigDecimal u) {
        if (v.signum() == 0 && u.signum() < 0) throw new Tanimsiz();
        BigDecimal tam = u.stripTrailingZeros();
        if (tam.scale() <= 0 && tam.abs().compareTo(BigDecimal.valueOf(9999)) <= 0) {
            int n = tam.intValueExact();
            BigDecimal r = v.pow(Math.abs(n), MC);
            return n < 0 ? BigDecimal.ONE.divide(r, MC) : r;
        }
        return kayan(Math.pow(v.doubleValue(), u.doubleValue()));
    }

    private static BigDecimal carpanli(BigDecimal v) {
        BigDecimal t = v.stripTrailingZeros();
        if (t.signum() < 0 || t.scale() > 0) throw new Tanimsiz();
        if (t.compareTo(BigDecimal.valueOf(1000)) > 0) throw new IllegalArgumentException("too large");
        BigInteger r = BigInteger.ONE;
        for (int n = t.intValueExact(); n > 1; n--) r = r.multiply(BigInteger.valueOf(n));
        return new BigDecimal(r);
    }

    // ------------------------------------------------------------------ showing

    /** The value the way it goes on being calculated with: no dots, a comma, the long minus. */
    public static String sayi(BigDecimal v) {
        BigDecimal r = v.round(new MathContext(GORUNEN, RoundingMode.HALF_EVEN)).stripTrailingZeros();
        if (r.signum() == 0) return "0";
        int ust = r.precision() - r.scale() - 1;
        if (ust >= GORUNEN || ust < -9) {
            BigDecimal m = r.movePointLeft(ust).round(new MathContext(10, RoundingMode.HALF_EVEN))
                    .stripTrailingZeros();
            return isaret(m.toPlainString()) + CARPI + "10^" + isaret(Integer.toString(ust));
        }
        return isaret(r.toPlainString());
    }

    private static String isaret(String s) {
        return s.replace('.', ',').replace('-', EKSI);
    }

    /** Puts the dots between the thousands: 1234567,5+3000 → 1.234.567,5+3.000. */
    public static String grupla(String ifade) {
        StringBuilder b = new StringBuilder(ifade.length() + 8);
        int i = 0;
        while (i < ifade.length()) {
            if (!rakam(ifade.charAt(i))) {
                b.append(ifade.charAt(i++));
                continue;
            }
            int j = i;
            while (j < ifade.length() && rakam(ifade.charAt(j))) j++;
            boolean kesir = i > 0 && ifade.charAt(i - 1) == ',';
            for (int k = i; k < j; k++) {
                if (!kesir && k > i && (j - k) % 3 == 0) b.append('.');
                b.append(ifade.charAt(k));
            }
            i = j;
        }
        return b.toString();
    }

    /** {@link #grupla} with a little air around the operations, as the calculator's display has it. */
    public static String okunur(String ifade) {
        String s = grupla(ifade);
        StringBuilder b = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean iki = c != '^' && islem(c) && i > 0 && i < s.length() - 1 && !islem(s.charAt(i - 1))
                    && s.charAt(i - 1) != '(';
            if (iki) b.append(HAVA).append(c).append(HAVA);
            else b.append(c);
        }
        return b.toString();
    }

    /** A thin space. */
    private static final char HAVA = '\u2009';

    // ------------------------------------------------------------------ reading what somebody wrote

    /**
     * Makes an expression out of pasted or typed text ("12 x 1.250,50", "3*(4-1)", "100+%20"); null when it is
     * something else. A single dot or comma is the decimal sign unless it stands before exactly three digits more
     * than once ("1.234.567") or together with the other one.
     */
    public static String anla(CharSequence yazi) {
        if (yazi == null) return null;
        String s = yazi.toString().trim();
        if (s.isEmpty() || s.length() > 200) return null;
        if (s.endsWith("=")) s = kes(s, 1);
        if (s.startsWith("=")) s = s.substring(1);
        StringBuilder b = new StringBuilder();
        int i = 0;
        boolean sayiVar = false;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (rakam(c) || (c == ',' || c == '.') && i + 1 < s.length() && rakam(s.charAt(i + 1))) {
                int j = i;
                while (j < s.length() && (rakam(s.charAt(j)) || s.charAt(j) == '.' || s.charAt(j) == ',')) j++;
                String n = sayiOku(s.substring(i, j));
                if (n == null) return null;
                b.append(n);
                sayiVar = true;
                i = j;
                continue;
            }
            i++;
            switch (c) {
                case ' ':
                case '\u00a0':
                case '\u202f':
                    break;
                case '+':
                case '%':
                case '(':
                case ')':
                case '^':
                case '!':
                case '√':
                case 'π':
                    b.append(c);
                    break;
                case '-':
                case '–':
                case EKSI:
                    b.append(EKSI);
                    break;
                case '*':
                case '·':
                case 'x':
                case 'X':
                case CARPI:
                    b.append(CARPI);
                    break;
                case '/':
                case ':':
                case BOLU:
                    b.append(BOLU);
                    break;
                default:
                    return null;
            }
        }
        return sayiVar ? b.toString() : null;
    }

    private static String sayiOku(String s) {
        int nokta = s.lastIndexOf('.');
        int virgul = s.lastIndexOf(',');
        if (nokta >= 0 && virgul >= 0) {
            char ondalik = nokta > virgul ? '.' : ',';
            char ayrac = ondalik == '.' ? ',' : '.';
            if (s.indexOf(ondalik) != s.lastIndexOf(ondalik)) return null;
            return s.replace(String.valueOf(ayrac), "").replace(ondalik, ',');
        }
        char tek = nokta >= 0 ? '.' : ',';
        int ilk = s.indexOf(tek);
        if (ilk < 0) return s;
        if (ilk != s.lastIndexOf(tek)) { // more than one: thousands
            String[] p = s.split(tek == '.' ? "\\." : ",", -1);
            for (int k = 1; k < p.length; k++) if (p[k].length() != 3) return null;
            return s.replace(String.valueOf(tek), "");
        }
        // One dot before three digits is the Turkish thousand (1.250); a comma never is.
        if (tek == '.' && ilk > 0 && ilk <= 3 && s.length() - ilk == 4 && s.charAt(0) != '0') {
            return s.replace(".", "");
        }
        String r = s.replace('.', ',');
        return r.startsWith(",") ? "0" + r : r;
    }
}
