/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.widgets;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.os.Bundle;

/** The 15 Loxy clock widget providers. Each provider only declares its style. */
public final class ClockWidgets {
    private ClockWidgets() { }

    public static final int FLOWER = 0;
    public static final int PILL = 1;
    public static final int GLASS = 2;
    public static final int DOT_MATRIX = 3;
    public static final int DOTTED_ANALOG = 4;
    public static final int STACKED = 5;
    public static final int CRYSTAL_ANALOG = 6;
    public static final int DIDONE = 7;
    public static final int HAIRLINE = 8;
    public static final int NEON = 9;
    public static final int FLIP = 10;
    public static final int WORD = 11;
    public static final int WORLD = 12;
    public static final int RINGS = 13;
    public static final int SOLAR = 14;

    /** Provider class per style, indexed by style id. */
    static final Class<?>[] PROVIDERS = {
            Flower.class, Pill.class, Glass.class, DotMatrix.class, DottedAnalog.class,
            Stacked.class, CrystalAnalog.class, Didone.class, Hairline.class, Neon.class,
            Flip.class, WordClock.class, WorldClock.class, Rings.class, SolarArc.class,
    };

    /** Styles whose bitmap or text changes every minute. */
    static boolean isTimeDriven(int style) {
        return style == DOT_MATRIX || style == WORD || style == RINGS || style == SOLAR;
    }

    /** Common provider: renders on update / resize and keeps the minute tick alive. */
    public abstract static class Base extends AppWidgetProvider {

        abstract int style();

        @Override
        public void onUpdate(Context context, AppWidgetManager manager, int[] appWidgetIds) {
            for (int id : appWidgetIds) {
                ClockRenderer.update(context, manager, id, style());
            }
            TickReceiver.schedule(context);
        }

        @Override
        public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager,
                int appWidgetId, Bundle newOptions) {
            ClockRenderer.update(context, manager, appWidgetId, style());
        }

        @Override
        public void onEnabled(Context context) {
            TickReceiver.schedule(context);
        }

        @Override
        public void onDisabled(Context context) {
            TickReceiver.schedule(context);
        }
    }

    public static class Flower extends Base {
        @Override int style() { return FLOWER; }
    }

    public static class Pill extends Base {
        @Override int style() { return PILL; }
    }

    public static class Glass extends Base {
        @Override int style() { return GLASS; }
    }

    public static class DotMatrix extends Base {
        @Override int style() { return DOT_MATRIX; }
    }

    public static class DottedAnalog extends Base {
        @Override int style() { return DOTTED_ANALOG; }
    }

    public static class Stacked extends Base {
        @Override int style() { return STACKED; }
    }

    public static class CrystalAnalog extends Base {
        @Override int style() { return CRYSTAL_ANALOG; }
    }

    public static class Didone extends Base {
        @Override int style() { return DIDONE; }
    }

    public static class Hairline extends Base {
        @Override int style() { return HAIRLINE; }
    }

    public static class Neon extends Base {
        @Override int style() { return NEON; }
    }

    public static class Flip extends Base {
        @Override int style() { return FLIP; }
    }

    public static class WordClock extends Base {
        @Override int style() { return WORD; }
    }

    public static class WorldClock extends Base {
        @Override int style() { return WORLD; }
    }

    public static class Rings extends Base {
        @Override int style() { return RINGS; }
    }

    public static class SolarArc extends Base {
        @Override int style() { return SOLAR; }
    }
}
