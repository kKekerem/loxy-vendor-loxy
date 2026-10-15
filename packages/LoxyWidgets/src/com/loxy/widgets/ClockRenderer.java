/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.widgets;

import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.util.Log;
import android.view.View;
import android.widget.RemoteViews;

import com.loxy.common.LoxyKeys;
import com.loxy.common.SolarCalculator;

import java.util.Calendar;

/** Builds the RemoteViews of every style. */
final class ClockRenderer {
    private ClockRenderer() { }

    private static final String TAG = "LoxyWidgets";

    /** Upper bound of the bitmap edge, keeps RemoteViews well under the bitmap memory cap. */
    private static final int MAX_EDGE_PX = 720;

    private static final double DEFAULT_LAT = 41.0082; // Istanbul
    private static final double DEFAULT_LON = 28.9784;

    private static final int[] LAYOUTS = {
            R.layout.widget_flower, R.layout.widget_pill, R.layout.widget_glass,
            R.layout.widget_dot_matrix, R.layout.widget_dotted_analog, R.layout.widget_stacked,
            R.layout.widget_crystal_analog, R.layout.widget_didone, R.layout.widget_hairline,
            R.layout.widget_neon, R.layout.widget_flip, R.layout.widget_word,
            R.layout.widget_world, R.layout.widget_rings, R.layout.widget_solar,
    };

    /** Updates every placed widget (only the minute driven styles when {@code tickOnly}). */
    static void updateAll(Context context, boolean tickOnly) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        if (manager == null) {
            return;
        }
        for (int style = 0; style < ClockWidgets.PROVIDERS.length; style++) {
            if (tickOnly && !ClockWidgets.isTimeDriven(style)) {
                continue;
            }
            int[] ids = manager.getAppWidgetIds(
                    new ComponentName(context, ClockWidgets.PROVIDERS[style]));
            if (ids == null) {
                continue;
            }
            for (int id : ids) {
                update(context, manager, id, style);
            }
        }
    }

    static boolean hasTimeDrivenWidget(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        if (manager == null) {
            return false;
        }
        for (int style = 0; style < ClockWidgets.PROVIDERS.length; style++) {
            if (!ClockWidgets.isTimeDriven(style)) {
                continue;
            }
            int[] ids = manager.getAppWidgetIds(
                    new ComponentName(context, ClockWidgets.PROVIDERS[style]));
            if (ids != null && ids.length > 0) {
                return true;
            }
        }
        return false;
    }

    static void update(Context context, AppWidgetManager manager, int appWidgetId, int style) {
        try {
            manager.updateAppWidget(appWidgetId, build(context, manager, appWidgetId, style));
        } catch (RuntimeException e) {
            Log.e(TAG, "Unable to update widget " + appWidgetId + " style " + style, e);
        }
    }

    private static RemoteViews build(Context context, AppWidgetManager manager, int id,
            int style) {
        Resources res = context.getResources();
        float density = res.getDisplayMetrics().density;
        Bundle options = manager.getAppWidgetOptions(id);
        int wDp = options == null ? 0 : options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH);
        int hDp = options == null ? 0
                : options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT);
        if (wDp <= 0) {
            wDp = 250;
        }
        if (hDp <= 0) {
            hDp = 110;
        }
        int w = Math.min(MAX_EDGE_PX, Math.round(wDp * density));
        int h = Math.min(MAX_EDGE_PX, Math.round(hDp * density));
        float cardRadius = Math.min(28 * density, Math.min(w, h) / 2f);

        RemoteViews rv = new RemoteViews(context.getPackageName(), LAYOUTS[style]);
        Calendar now = Calendar.getInstance();
        int accent = context.getColor(android.R.color.system_accent1_200);
        int dark = 0xE6141418;

        switch (style) {
            case ClockWidgets.FLOWER: {
                int side = Math.min(w, h);
                setBg(rv, ClockArt.flower(side, side,
                        context.getColor(android.R.color.system_accent1_100)));
                break;
            }
            case ClockWidgets.PILL:
                setBg(rv, ClockArt.card(w, h, h / 2f, dark));
                break;
            case ClockWidgets.GLASS:
                setBg(rv, ClockArt.glass(w, h, cardRadius, density));
                break;
            case ClockWidgets.DOT_MATRIX: {
                int hour = now.get(Calendar.HOUR_OF_DAY);
                if (!DateFormat.is24HourFormat(context)) {
                    hour = hour % 12 == 0 ? 12 : hour % 12;
                }
                int minute = now.get(Calendar.MINUTE);
                setBg(rv, ClockArt.dotMatrix(w, h, cardRadius, hour, minute, accent));
                // The bitmap shows the time; keep the text for accessibility only.
                rv.setViewVisibility(R.id.time, View.INVISIBLE);
                rv.setContentDescription(R.id.bg,
                        DateFormat.getTimeFormat(context).format(now.getTime()));
                break;
            }
            case ClockWidgets.NEON:
                setBg(rv, ClockArt.neon(w, h, cardRadius, density));
                break;
            case ClockWidgets.WORD:
                setBg(rv, ClockArt.card(w, h, cardRadius, dark));
                rv.setTextViewText(R.id.word, TurkishTime.format(res,
                        now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE)));
                break;
            case ClockWidgets.RINGS: {
                int side = Math.min(w, h);
                float minute = now.get(Calendar.MINUTE) + now.get(Calendar.SECOND) / 60f;
                float hour = (now.get(Calendar.HOUR_OF_DAY) % 12) + minute / 60f;
                setBg(rv, ClockArt.rings(side, side, hour / 12f, minute / 60f, accent,
                        context.getColor(android.R.color.system_accent3_200), density));
                break;
            }
            case ClockWidgets.SOLAR:
                buildSolar(context, rv, w, h, cardRadius, accent, density);
                break;
            case ClockWidgets.DOTTED_ANALOG:
            case ClockWidgets.CRYSTAL_ANALOG:
                // AnalogClock draws itself from the dial and hand drawables.
                break;
            default:
                // STACKED, DIDONE, HAIRLINE, FLIP, WORLD: dark squircle card.
                setBg(rv, ClockArt.card(w, h, cardRadius, dark));
                break;
        }
        return rv;
    }

    private static void setBg(RemoteViews rv, Bitmap bitmap) {
        rv.setImageViewBitmap(R.id.bg, bitmap);
    }

    // ------------------------------------------------------------------------- solar arc

    private static void buildSolar(Context context, RemoteViews rv, int w, int h, float radius,
            int accent, float density) {
        double[] loc = location(context);
        Calendar day = Calendar.getInstance();
        long now = day.getTimeInMillis();
        day.set(Calendar.HOUR_OF_DAY, 0);
        day.set(Calendar.MINUTE, 0);
        day.set(Calendar.SECOND, 0);
        day.set(Calendar.MILLISECOND, 0);
        long midnight = day.getTimeInMillis();

        // Sample the elevation every 5 minutes to find today's sunrise / sunset.
        final double horizon = -0.833;
        long sunrise = -1;
        long sunset = -1;
        double prev = SolarCalculator.elevation(midnight, loc[0], loc[1]);
        for (int i = 1; i <= 288; i++) {
            long t = midnight + i * 5 * 60_000L;
            double e = SolarCalculator.elevation(t, loc[0], loc[1]);
            if (prev < horizon && e >= horizon && sunrise < 0) {
                sunrise = t;
            } else if (prev >= horizon && e < horizon && sunrise >= 0 && sunset < 0) {
                sunset = t;
            }
            prev = e;
        }

        java.text.DateFormat fmt = DateFormat.getTimeFormat(context);
        Resources res = context.getResources();
        if (sunrise > 0 && sunset > sunrise) {
            boolean isDay = now >= sunrise && now <= sunset;
            float progress = isDay ? (now - sunrise) / (float) (sunset - sunrise)
                    : (now < sunrise ? 0f : 1f);
            rv.setImageViewBitmap(R.id.bg,
                    ClockArt.solar(w, h, radius, progress, isDay, accent, density));
            rv.setTextViewText(R.id.label,
                    res.getString(R.string.sunrise) + " " + fmt.format(sunrise));
            rv.setTextViewText(R.id.label2,
                    res.getString(R.string.sunset) + " " + fmt.format(sunset));
        } else {
            boolean polarDay = prev >= horizon;
            rv.setImageViewBitmap(R.id.bg,
                    ClockArt.solar(w, h, radius, 0.5f, polarDay, accent, density));
            rv.setTextViewText(R.id.label, res.getString(R.string.polar));
            rv.setTextViewText(R.id.label2, "");
        }
    }

    /** Manual location from Loxy settings when readable, else Istanbul. */
    private static double[] location(Context context) {
        try {
            String v = LoxyKeys.getString(context.getContentResolver(),
                    LoxyKeys.SOLAR_MANUAL_LOCATION, null);
            if (v != null) {
                String[] parts = v.split(",");
                if (parts.length == 2) {
                    double lat = Double.parseDouble(parts[0].trim());
                    double lon = Double.parseDouble(parts[1].trim());
                    if (Math.abs(lat) <= 90 && Math.abs(lon) <= 180) {
                        return new double[] {lat, lon};
                    }
                }
            }
        } catch (RuntimeException e) {
            // Settings key not readable for this app or malformed: use the default.
        }
        return new double[] {DEFAULT_LAT, DEFAULT_LON};
    }

    /**
     * Turkish word clock ("saat on iki kirk bes" for 12:45): 12 hour reading, minutes read
     * digit-clock style. The words come from res/values/strings.xml.
     */
    static final class TurkishTime {
        private TurkishTime() { }

        static String format(Resources res, int hourOfDay, int minute) {
            String[] ones = res.getStringArray(R.array.tr_ones);
            String[] tens = res.getStringArray(R.array.tr_tens);
            int hour = hourOfDay % 12 == 0 ? 12 : hourOfDay % 12;
            StringBuilder sb = new StringBuilder(res.getString(R.string.tr_hour_prefix));
            sb.append(' ').append(number(hour, ones, tens));
            if (minute > 0) {
                sb.append(' ');
                if (minute < 10) {
                    sb.append(ones[0]).append(' ');
                }
                sb.append(number(minute, ones, tens));
            }
            return sb.toString();
        }

        private static String number(int n, String[] ones, String[] tens) {
            int t = n / 10;
            int o = n % 10;
            if (t == 0) {
                return ones[o];
            }
            return o == 0 ? tens[t] : tens[t] + " " + ones[o];
        }
    }
}
