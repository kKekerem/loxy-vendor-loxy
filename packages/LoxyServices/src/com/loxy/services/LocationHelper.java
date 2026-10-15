/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.Manifest;

import com.loxy.common.LoxyKeys;

import java.util.HashMap;
import java.util.Map;
import java.util.TimeZone;

/**
 * Approximate location for the solar theme. Order: last known coarse location
 * (no active fix is ever requested) -> manual "lat,lon" from Settings ->
 * time zone estimate. Never sends anything to the network.
 */
final class LocationHelper {
    private static final Map<String, double[]> ZONES = new HashMap<>();
    static {
        ZONES.put("Europe/Istanbul", new double[] {41.01, 28.97});
        ZONES.put("Europe/London", new double[] {51.51, -0.13});
        ZONES.put("Europe/Berlin", new double[] {52.52, 13.40});
        ZONES.put("Europe/Paris", new double[] {48.86, 2.35});
        ZONES.put("Europe/Madrid", new double[] {40.42, -3.70});
        ZONES.put("Europe/Rome", new double[] {41.90, 12.50});
        ZONES.put("Europe/Moscow", new double[] {55.76, 37.62});
        ZONES.put("Europe/Athens", new double[] {37.98, 23.73});
        ZONES.put("Europe/Amsterdam", new double[] {52.37, 4.90});
        ZONES.put("Asia/Dubai", new double[] {25.20, 55.27});
        ZONES.put("Asia/Kolkata", new double[] {28.61, 77.21});
        ZONES.put("Asia/Shanghai", new double[] {31.23, 121.47});
        ZONES.put("Asia/Tokyo", new double[] {35.68, 139.69});
        ZONES.put("Asia/Seoul", new double[] {37.57, 126.98});
        ZONES.put("Asia/Baku", new double[] {40.41, 49.87});
        ZONES.put("Asia/Tehran", new double[] {35.69, 51.39});
        ZONES.put("Asia/Riyadh", new double[] {24.71, 46.68});
        ZONES.put("Africa/Cairo", new double[] {30.04, 31.24});
        ZONES.put("America/New_York", new double[] {40.71, -74.01});
        ZONES.put("America/Chicago", new double[] {41.88, -87.63});
        ZONES.put("America/Denver", new double[] {39.74, -104.99});
        ZONES.put("America/Los_Angeles", new double[] {34.05, -118.24});
        ZONES.put("America/Sao_Paulo", new double[] {-23.55, -46.63});
        ZONES.put("Australia/Sydney", new double[] {-33.87, 151.21});
    }

    private final Context mContext;

    LocationHelper(Context context) {
        mContext = context;
    }

    double[] approximateLocation() {
        double[] fromFix = lastKnown();
        if (fromFix != null) return fromFix;
        String manual = LoxyKeys.getString(mContext.getContentResolver(),
                LoxyKeys.SOLAR_MANUAL_LOCATION, "");
        if (!manual.isEmpty()) {
            try {
                String[] p = manual.split(",");
                return new double[] {Double.parseDouble(p[0].trim()), Double.parseDouble(p[1].trim())};
            } catch (RuntimeException ignored) {
                // fall through to the time zone estimate
            }
        }
        return fromTimeZone(TimeZone.getDefault());
    }

    private double[] lastKnown() {
        if (mContext.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            return null;
        }
        LocationManager lm = mContext.getSystemService(LocationManager.class);
        if (lm == null) return null;
        Location best = null;
        for (String provider : new String[] {
                LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER}) {
            try {
                Location l = lm.getLastKnownLocation(provider);
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            } catch (RuntimeException ignored) {
                // provider missing or not permitted
            }
        }
        // Round to ~10 km: an approximate location is all the theme needs.
        return best == null ? null : new double[] {
                Math.round(best.getLatitude() * 10) / 10.0, Math.round(best.getLongitude() * 10) / 10.0};
    }

    static double[] fromTimeZone(TimeZone tz) {
        double[] known = ZONES.get(tz.getID());
        if (known != null) return known;
        double lon = tz.getRawOffset() / 3600000.0 * 15.0;
        String id = tz.getID();
        double lat = id.startsWith("Europe") ? 47 : id.startsWith("America") ? 35
                : id.startsWith("Asia") ? 30 : id.startsWith("Africa") ? 5
                : id.startsWith("Australia") ? -30 : id.startsWith("Pacific") ? -15 : 40;
        return new double[] {lat, lon};
    }
}
