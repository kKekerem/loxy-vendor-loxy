/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.anaekran;

import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.UserHandle;
import android.util.SizeF;
import android.view.View;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The real app widgets of Loxy Ev (10 Dec, Stüdyo notes 74/81: "Loxy Ev'i açtım bok gibi", decision 23 Oct: real
 * AOSP / M3 widgets everywhere). The home screen hosts the widgets the installed apps offer, live, through Android's
 * own {@link AppWidgetHost}: Clock, Calendar, Weather, Gmail, Keep, Spotify... — not drawings of them.
 *
 * <p>Loxy Ev is platform-signed and privileged, so it holds {@code BIND_APPWIDGET} and binds a widget without the
 * system's "allow this app to create widgets?" dialog. A widget whose provider asks for a configuration screen gets
 * it through the activity ({@link Dinleyici#ayarla}). Only the real launcher creates this; Stüdyo's previews draw
 * Loxy's own widgets.
 */
public final class EvWidgetEvi {

    /** Our host id (any number fixed for this app; "LX"). */
    public static final int HOST_ID = 0x4C58;

    /** What the home needs from the activity. */
    public interface Dinleyici {
        /** The provider wants its configuration screen for [id]; call {@link #ayarBitti} with the result. */
        void ayarla(int id);
    }

    /** All widgets of one app, for the gallery. */
    public static final class Kaynak {
        public final String paket;
        public final String ad;
        public final Drawable ikon;
        public final List<AppWidgetProviderInfo> widgetlar = new ArrayList<>();

        Kaynak(String paket, String ad, Drawable ikon) {
            this.paket = paket;
            this.ad = ad;
            this.ikon = ikon;
        }
    }

    /** A widget being added: waits for its configuration screen, then lands at its cell. */
    public interface Bekleyen {
        void sonuc(boolean tamam);
    }

    private final Context mC;
    private final AppWidgetManager mYonetici;
    private final AppWidgetHost mEv;
    private final Map<Integer, AppWidgetHostView> mGorunum = new HashMap<>();
    private final Map<Integer, Bekleyen> mBekleyen = new HashMap<>();
    private Dinleyici mDinleyici;
    private boolean mDinliyor;

    public EvWidgetEvi(Context c) {
        mC = c.getApplicationContext();
        mYonetici = AppWidgetManager.getInstance(mC);
        mEv = new AppWidgetHost(mC, HOST_ID);
    }

    public void setDinleyici(Dinleyici d) {
        mDinleyici = d;
    }

    /** From onStart: widgets update while the home is visible. */
    public void basla() {
        if (mDinliyor) return;
        try {
            mEv.startListening();
            mDinliyor = true;
        } catch (RuntimeException e) {
            // the widget service is not ready yet (very early after boot): the next onStart tries again
        }
    }

    /** From onStop. */
    public void dur() {
        if (!mDinliyor) return;
        try {
            mEv.stopListening();
        } catch (RuntimeException e) {
            // already stopped
        }
        mDinliyor = false;
    }

    // ------------------------------------------------------------------ the gallery

    /** Every app that offers widgets, by name, each with its widgets (smallest first). */
    public List<Kaynak> kaynaklar() {
        List<AppWidgetProviderInfo> l;
        try {
            l = mYonetici.getInstalledProvidersForProfile(null);
        } catch (RuntimeException e) {
            return new ArrayList<>();
        }
        PackageManager pm = mC.getPackageManager();
        LinkedHashMap<String, Kaynak> m = new LinkedHashMap<>();
        for (AppWidgetProviderInfo i : l) {
            if ((i.widgetCategory & AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN) == 0) continue;
            String p = i.provider.getPackageName();
            Kaynak k = m.get(p);
            if (k == null) {
                String ad = p;
                Drawable ikon = null;
                try {
                    ad = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(p, 0)));
                    ikon = pm.getApplicationIcon(p);
                } catch (PackageManager.NameNotFoundException e) {
                    // the label stays the package name
                }
                k = new Kaynak(p, ad, ikon);
                m.put(p, k);
            }
            k.widgetlar.add(i);
        }
        List<Kaynak> s = new ArrayList<>(m.values());
        Collections.sort(s, (a, b) -> a.ad.compareToIgnoreCase(b.ad));
        for (Kaynak k : s) {
            Collections.sort(k.widgetlar, (a, b) -> Integer.compare(a.minWidth * a.minHeight, b.minWidth * b.minHeight));
        }
        return s;
    }

    /** The widget's label as the app writes it. */
    public String ad(AppWidgetProviderInfo i) {
        try {
            return i.loadLabel(mC.getPackageManager());
        } catch (RuntimeException e) {
            return i.provider.getShortClassName();
        }
    }

    /** The picture the app gives for the gallery (null if none). */
    public Drawable onizleme(AppWidgetProviderInfo i, int yogunluk) {
        try {
            Drawable d = i.loadPreviewImage(mC, yogunluk);
            return d != null ? d : i.loadIcon(mC, yogunluk);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * The widget's size in cells for cells of [hucreW] × [hucreH] px, clamped to [sutun] columns and 4 rows. Uses the
     * provider's target cells when it gives them (Android 12+), else its minimum size (the classic 70n − 30 rule).
     */
    public int[] hucre(AppWidgetProviderInfo i, float hucreW, float hucreH, float yogunluk, int sutun) {
        int w;
        int h;
        if (i.targetCellWidth > 0 && i.targetCellHeight > 0) {
            w = i.targetCellWidth;
            h = i.targetCellHeight;
        } else {
            w = (int) Math.ceil(i.minWidth / Math.max(1f, hucreW));
            h = (int) Math.ceil(i.minHeight / Math.max(1f, hucreH));
        }
        w = Math.max(1, Math.min(sutun, w));
        h = Math.max(1, Math.min(4, h));
        // a 1×1 widget looks lost among icons: Loxy's smallest widget is 2×2, like iOS
        if (w == 1 && h == 1) {
            w = Math.min(2, sutun);
            h = 2;
        }
        return new int[] {w, h};
    }

    // ------------------------------------------------------------------ adding, showing, removing

    /**
     * Allocates and binds a widget of [i]. Returns its id, or -1 if the system refused. [bekleyen] is told when the
     * widget is ready: at once, or after the provider's configuration screen.
     */
    public int ekle(AppWidgetProviderInfo i, Bekleyen bekleyen) {
        int id = mEv.allocateAppWidgetId();
        boolean bagli;
        try {
            UserHandle kim = i.getProfile();
            bagli = mYonetici.bindAppWidgetIdIfAllowed(id, kim, i.provider, null);
        } catch (RuntimeException e) {
            bagli = false;
        }
        if (!bagli) {
            mEv.deleteAppWidgetId(id);
            return -1;
        }
        boolean ayarli = i.configure != null
                && (i.widgetFeatures & AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL) == 0;
        if (ayarli && mDinleyici != null) {
            mBekleyen.put(id, bekleyen);
            mDinleyici.ayarla(id);
        } else if (bekleyen != null) {
            bekleyen.sonuc(true);
        }
        return id;
    }

    /** Starts the provider's configuration screen for [id] from [a] (request code [kod]). */
    public boolean ayarAc(android.app.Activity a, int id, int kod) {
        try {
            mEv.startAppWidgetConfigureActivityForResult(a, id, 0, kod, null);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** The configuration screen for [id] finished; [tamam] = RESULT_OK. A cancelled widget is deleted. */
    public void ayarBitti(int id, boolean tamam) {
        Bekleyen b = mBekleyen.remove(id);
        if (!tamam) sil(id);
        if (b != null) b.sonuc(tamam);
    }

    /** The live view of widget [id] (created once, then reused). Null if the widget no longer exists. */
    public AppWidgetHostView gorunum(int id) {
        AppWidgetHostView v = mGorunum.get(id);
        if (v != null) return v;
        AppWidgetProviderInfo i = mYonetici.getAppWidgetInfo(id);
        if (i == null) return null;
        try {
            v = mEv.createView(mC, id, i);
        } catch (RuntimeException e) {
            return null;
        }
        v.setAppWidget(id, i);
        mGorunum.put(id, v);
        return v;
    }

    /** Tells the provider the size it is shown at (dp), so it can pick its layout. */
    public void boyut(int id, float enDp, float boyDp) {
        AppWidgetHostView v = mGorunum.get(id);
        if (v == null) return;
        ArrayList<SizeF> l = new ArrayList<>();
        l.add(new SizeF(enDp, boyDp));
        try {
            v.updateAppWidgetSize(new Bundle(), l);
        } catch (RuntimeException e) {
            // an old provider: it keeps its default layout
        }
    }

    /** Deletes widget [id] (removed from the home). */
    public void sil(int id) {
        mGorunum.remove(id);
        mBekleyen.remove(id);
        try {
            mEv.deleteAppWidgetId(id);
        } catch (RuntimeException e) {
            // already gone
        }
    }

    /** The provider of widget [id], or null. */
    public ComponentName saglayici(int id) {
        AppWidgetProviderInfo i = mYonetici.getAppWidgetInfo(id);
        return i == null ? null : i.provider;
    }

    /** Whether widget [id] still exists (its app may have been removed). */
    public boolean var(int id) {
        return mYonetici.getAppWidgetInfo(id) != null;
    }

    /** Drops ids our host still holds that the home no longer shows (left over from a crash or an old layout). */
    public void temizle(java.util.Set<Integer> kullanilan) {
        int[] ids;
        try {
            ids = mEv.getAppWidgetIds();
        } catch (RuntimeException e) {
            return;
        }
        for (int id : ids) {
            if (!kullanilan.contains(id) && !mBekleyen.containsKey(id)) sil(id);
        }
    }

    /** Unused views of removed widgets let go. */
    public void birak(View v) {
        if (v == null) return;
        for (Map.Entry<Integer, AppWidgetHostView> e : new ArrayList<>(mGorunum.entrySet())) {
            if (e.getValue() == v) mGorunum.remove(e.getKey());
        }
    }
}
