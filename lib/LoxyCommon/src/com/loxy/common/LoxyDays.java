/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import java.util.Calendar;
import java.util.Locale;

/**
 * Item 403.9: the name of a day that has one, for the line that says the date. Only days whose date is fixed by law or by
 * a rule are worked out here. Those that follow the moon are taken from the phone's own holiday calendar
 * ({@link LoxyFacts#HOLIDAY}): a computed one can be a day off.
 */
public final class LoxyDays {
    private static final String[][] TURKEY = {
            {"01-01", "Yılbaşı"},
            {"02-14", "Sevgililer Günü"},
            {"03-08", "Dünya Kadınlar Günü"},
            {"03-18", "Çanakkale Zaferi"},
            {"04-23", "Ulusal Egemenlik ve Çocuk Bayramı"},
            {"05-01", "Emek ve Dayanışma Günü"},
            {"05-19", "Atatürk'ü Anma, Gençlik ve Spor Bayramı"},
            {"07-15", "Demokrasi ve Millî Birlik Günü"},
            {"08-30", "Zafer Bayramı"},
            {"10-29", "Cumhuriyet Bayramı"},
            {"11-10", "Atatürk'ü Anma Günü"},
            {"11-24", "Öğretmenler Günü"},
            {"12-31", "Yılbaşı gecesi"},
    };

    private LoxyDays() {}

    /** The name of the day {@code now} falls on, null = an ordinary day. */
    public static String name(long now) {
        if (!"TR".equals(Locale.getDefault().getCountry())) return null;
        final Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        final int month = c.get(Calendar.MONTH);
        final String day = String.format(Locale.ROOT, "%02d-%02d", month + 1, c.get(Calendar.DAY_OF_MONTH));
        for (String[] d : TURKEY) {
            if (d[0].equals(day)) return d[1];
        }
        if (c.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY) {
            final int which = (c.get(Calendar.DAY_OF_MONTH) - 1) / 7 + 1;
            if (month == Calendar.MAY && which == 2) return "Anneler Günü";
            if (month == Calendar.JUNE && which == 3) return "Babalar Günü";
        }
        return null;
    }

    /** Whether the New Year's fireworks belong to this moment: the first hour of the year. */
    public static boolean newYear(long now) {
        final Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        return c.get(Calendar.DAY_OF_YEAR) == 1 && c.get(Calendar.HOUR_OF_DAY) == 0;
    }

    /** How long until the year begins, -1 = not today. */
    public static long untilNewYear(long now) {
        final Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        if (c.get(Calendar.MONTH) != Calendar.DECEMBER || c.get(Calendar.DAY_OF_MONTH) != 31) return -1L;
        c.add(Calendar.DAY_OF_MONTH, 1);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return Math.max(0L, c.getTimeInMillis() - now);
    }

    public static int year(long now) {
        final Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        return c.get(Calendar.YEAR);
    }
}
