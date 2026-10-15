/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

/**
 * Offline solar position (NOAA simplified algorithm). Used by the default
 * "solar adaptive" theme: the UI is lightest at solar noon, darkens gradually
 * through the afternoon and twilight and reaches Extra Dark after sunset.
 * No network access, only an approximate location is needed.
 */
public final class SolarCalculator {
    private SolarCalculator() {}

    /** Solar elevation in degrees for the given UTC epoch millis and location. */
    public static double elevation(long utcMillis, double latDeg, double lonDeg) {
        double jd = utcMillis / 86400000.0 + 2440587.5;
        double t = (jd - 2451545.0) / 36525.0;
        double l0 = norm(280.46646 + t * (36000.76983 + t * 0.0003032));
        double m = 357.52911 + t * (35999.05029 - 0.0001537 * t);
        double e = 0.016708634 - t * (0.000042037 + 0.0000001267 * t);
        double mr = Math.toRadians(m);
        double c = Math.sin(mr) * (1.914602 - t * (0.004817 + 0.000014 * t))
                + Math.sin(2 * mr) * (0.019993 - 0.000101 * t)
                + Math.sin(3 * mr) * 0.000289;
        double trueLong = l0 + c;
        double omega = 125.04 - 1934.136 * t;
        double lambda = trueLong - 0.00569 - 0.00478 * Math.sin(Math.toRadians(omega));
        double eps0 = 23.0 + (26.0 + (21.448 - t * (46.815 + t * (0.00059 - t * 0.001813))) / 60.0) / 60.0;
        double eps = eps0 + 0.00256 * Math.cos(Math.toRadians(omega));
        double decl = Math.asin(Math.sin(Math.toRadians(eps)) * Math.sin(Math.toRadians(lambda)));
        double y = Math.pow(Math.tan(Math.toRadians(eps / 2)), 2);
        double l0r = Math.toRadians(l0);
        double eqTime = 4 * Math.toDegrees(y * Math.sin(2 * l0r) - 2 * e * Math.sin(mr)
                + 4 * e * y * Math.sin(mr) * Math.cos(2 * l0r)
                - 0.5 * y * y * Math.sin(4 * l0r) - 1.25 * e * e * Math.sin(2 * mr));
        double minutesUtc = ((utcMillis % 86400000L) + 86400000L) % 86400000L / 60000.0;
        double trueSolarTime = (minutesUtc + eqTime + 4 * lonDeg) % 1440;
        if (trueSolarTime < 0) trueSolarTime += 1440;
        double hourAngle = trueSolarTime / 4 - 180;
        double latR = Math.toRadians(latDeg);
        double cosZenith = Math.sin(latR) * Math.sin(decl)
                + Math.cos(latR) * Math.cos(decl) * Math.cos(Math.toRadians(hourAngle));
        cosZenith = Math.max(-1, Math.min(1, cosZenith));
        return 90.0 - Math.toDegrees(Math.acos(cosZenith));
    }

    /**
     * Darkness level 0..100 for a given elevation and the day's maximum
     * elevation. 0 at solar noon, smoothly rising to 100 at the end of civil
     * twilight (-6 degrees).
     */
    public static int darkness(double elevation, double noonElevation) {
        double top = Math.max(1.0, noonElevation);
        double x = (top - elevation) / (top + 6.0); // 0 at noon, 1 at -6 deg
        x = Math.max(0, Math.min(1, x));
        double s = x * x * (3 - 2 * x); // smoothstep, no sudden jumps
        return (int) Math.round(s * 100);
    }

    /** Elevation at local solar noon (scan the day at 10 minute resolution). */
    public static double noonElevation(long utcMillis, double latDeg, double lonDeg) {
        long dayStart = utcMillis - (((utcMillis % 86400000L) + 86400000L) % 86400000L);
        double best = -90;
        for (int i = 0; i < 144; i++) {
            best = Math.max(best, elevation(dayStart + i * 600000L, latDeg, lonDeg));
        }
        return best;
    }

    private static double norm(double deg) {
        double d = deg % 360.0;
        return d < 0 ? d + 360.0 : d;
    }
}
