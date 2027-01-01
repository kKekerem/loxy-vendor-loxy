/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The one-time code in a message (detail 54): "Onay kodunuz: 482913" gives "482913". Only a number that stands beside a
 * word for a code counts, so sums of money, dates, times, phone numbers and the end of a card number are never taken.
 */
public final class LoxyKod {

    /** Words that say "this is a code", folded: small letters without Turkish signs. */
    private static final Pattern SOZ = Pattern.compile("(?<![a-z0-9])(?:"
            + "kod(?:u|un|unu|unuz|unuzu|unuzun|umuz|a|la|uyla|unuzla)?|(?:sms|mobil)?sifre(?:n|si|niz|nizi|sini|yi|siyle|nizle)?"
            + "|parola(?:n|si|niz|nizi|sini|yi)?|pin(?:i|iniz|inizi|kodu)?|otp|2fa|tac|tan|dogrulama|aktivasyon"
            + "|(?:pass)?code|password|passwort|verification|codigo|kodunuz)(?![a-z0-9])");

    /** The same words, but about another thing. */
    private static final Pattern BASKA = Pattern.compile("(?:posta|alan|ulke|kampanya|indirim|promosyon|hediye|kupon"
            + "|referans|davet|urun|stok|qr|kare|hata|kaynak|barkod|sube|banka|swift|iban|musteri|abone|tesisat|siparis"
            + "|zip|postal|area|country|promo|discount|coupon|referral|invite|error|product|source|gift|dress)"
            + "[ -]*$");

    /** What a code looks like, on the folded text. The longest forms first. */
    private static final Pattern SAYI = Pattern.compile("(?<![a-z0-9.,:/+*#-])(?:"
            + "([a-z]{1,2}-\\d{4,8})|(\\d{3}[ -]\\d{3})|(\\d{4} \\d{4})|(\\d{4,8})"
            + "|((?=[a-z]*\\d)(?=\\d*[a-z])[a-z0-9]{5,8}))(?![a-z0-9*]|[.,:/-]\\d|\\s?[-/]\\s?\\d)");

    /** Straight after the number: money, a share, a unit, the end of a card, a year's or a line's ending. */
    private static final Pattern ARDI = Pattern.compile("^(?:[ ]?(?:tl|try|usd|eur|gbp|lira|kurus|dolar|euro|puan|mil|kr|gb"
            + "|mb|dk|dakika|saniye|sn|saat|gun|ay|yil|adet|kg|km|metre|taksit)(?![a-z])|[ ]?[₺$€£%]"
            + "|[ ]?(?:ile|le) (?:biten|sonlanan)|[ ]?(?:nolu|numarali|no'lu|sayili)|'?(?:ye|ya|e|a) (?:sms|mesaj|gonder|yaz)"
            + "|[ ]?(?:yilin|senesi))");

    /** Straight before the number: money, the end of a card, a number that is somebody's or something's. */
    private static final Pattern ONU = Pattern.compile("(?:[₺$€£%]|(?:tl|try|usd|eur)|(?:son|sonu|biten|ending in|ending)"
            + "|(?:siparis|takip|fatura|kart|hesap|musteri|referans|basvuru|kargo|dosya|islem|bilet|ref|order|tracking"
            + "|invoice|card|account|tel|telefon|mersis|vergi)(?: ?(?:no|nu|numarasi|numaraniz|numarali|number))?"
            + "|(?:no|nu|numara))[ :.]*$");

    /** The words of a sender, not of a friend who writes about code. */
    private static final Pattern SENIN = Pattern.compile("kodun|sifren|parolan|dogrulama|onay kodu|your|verification|otp|pin");

    private static final int UZAK = 70;

    private LoxyKod() {}

    /** The code in a notification's words, null when there is none. */
    public static String bul(CharSequence baslik, CharSequence metin) {
        String k = ara(metin, false);
        if (k == null) k = ara(baslik, false);
        // "Doğrulama kodu" above a bare number
        if (k == null && baslik != null && soz(sade(baslik), 0) != null) k = ara(metin, true);
        return k;
    }

    /** [yalin]: the word for a code stood elsewhere, so there may be only one number here. */
    private static String ara(CharSequence yazi, boolean yalin) {
        if (yazi == null || yazi.length() < 4) return null;
        // a long mail is no code message; its beginning says enough
        final String asil = yazi.length() > 600 ? yazi.subSequence(0, 600).toString() : yazi.toString();
        final String s = sade(asil);
        String en = null;
        int uzak = Integer.MAX_VALUE;
        int kac = 0;
        final Matcher m = SAYI.matcher(s);
        while (m.find()) {
            final String once = s.substring(Math.max(0, m.start() - 30), m.start());
            if (ARDI.matcher(s.substring(m.end())).find() || ONU.matcher(once).find()) continue;
            final String ham = asil.substring(m.start(), m.end());
            // letters and digits together: a code is written in capitals, a word such as "covid19" is not
            if (m.group(5) != null && !ham.equals(ham.toUpperCase(java.util.Locale.ROOT))) continue;
            final boolean yil = m.group(4) != null && ham.length() == 4 && (ham.startsWith("19") || ham.startsWith("20"));
            kac++;
            int u = yalin ? 0 : yakin(s, m.start(), m.end());
            // four digits are many things: they stand right beside the word, or belong to "your code"
            if (!yalin && m.group(4) != null && ham.length() == 4 && u > 12 && !SENIN.matcher(s).find()) u = UZAK + 1;
            // a year is a code only right after the word
            if (yil) u = u > 12 || yalin ? Integer.MAX_VALUE : u + 40;
            if (u < uzak) {
                uzak = u;
                en = ham;
            }
        }
        if (en == null || uzak > UZAK || (yalin && kac != 1)) return null;
        // "123 456" is typed without the space; "G-482913" is typed without its sender's letter
        final int tire = en.indexOf('-');
        if (tire > 0 && Character.isLetter(en.charAt(0))) en = en.substring(tire + 1);
        return en.replace(" ", "").replace("-", "");
    }

    /** How far the nearest word for a code is; a word before the number counts for more than one after it. */
    private static int yakin(String s, int bas, int son) {
        int en = Integer.MAX_VALUE;
        int i = 0;
        int[] y;
        while ((y = soz(s, i)) != null) {
            final int u = y[1] <= bas ? bas - y[1] : y[0] >= son ? y[0] - son + 6 : Integer.MAX_VALUE;
            if (u < en) en = u;
            i = y[1];
        }
        return en;
    }

    private static int[] soz(String s, int ilk) {
        final Matcher m = SOZ.matcher(s);
        int i = ilk;
        while (i <= s.length() && m.find(i)) {
            if (!BASKA.matcher(s.substring(Math.max(0, m.start() - 16), m.start())).find()) return new int[] {m.start(), m.end()};
            i = m.end();
        }
        return null;
    }

    /** Small letters without their signs, one for one, so that places stay the same; one kind of space, dash and tick. */
    private static String sade(CharSequence yazi) {
        return LoxyHarf.sade(yazi).replace('\n', ' ').replace('\t', ' ').replace('\u00A0', ' ').replace('\u202F', ' ')
                .replace('\u2011', '-').replace('\u2013', '-').replace('\u2019', '\'');
    }
}
