/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.launcher;

import android.app.Activity;
import android.app.ActivityOptions;
import android.app.WallpaperManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Window;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.window.OnBackInvokedDispatcher;

import com.loxy.anaekran.EvAyarlari;
import com.loxy.anaekran.EvWidgetEvi;
import com.loxy.anaekran.LoxyEv;

/**
 * Loxy's own home app (item 184: "Quickstep'i ve Launcher3'ü bırakıyoruz, kendi launcher'ını yaz"). The whole home is
 * {@link LoxyEv}, the same view Stüdyo shows in its phone frame, here full screen and for real: a tap starts the app,
 * the arrangement the user makes is kept, back closes what is open, home springs back to the first page. The glass
 * bends the real system wallpaper (read with the platform permission; the app is platform-signed).
 */
public final class EvActivity extends Activity {
    private static final String TAG = "LoxyEv";

    private LoxyEv mEv;
    /** The real app widgets on the home (10 Dec): Android's widget host, kept across wallpaper rebuilds. */
    private EvWidgetEvi mWidget;
    private static final int WIDGET_AYARI = 0x4C;
    private int mAyarlanan = -1;
    private boolean mOnde;
    private final Handler mH = new Handler(Looper.getMainLooper());
    private WallpaperManager.OnColorsChangedListener mRenkDinleyici;

    private final BroadcastReceiver mPaket = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            if (i.getBooleanExtra(Intent.EXTRA_REPLACING, false)
                    && Intent.ACTION_PACKAGE_REMOVED.equals(i.getAction())) {
                return;
            }
            // several broadcasts come together on an install: rebuild once
            mH.removeCallbacks(mYenile);
            mH.postDelayed(mYenile, 400);
        }
    };

    private final Runnable mYenile = () -> {
        if (mEv == null) return;
        mEv.kaydet();
        mEv.modelKur();
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Window w = getWindow();
        w.setDecorFitsSystemWindows(false);
        w.setStatusBarColor(0);
        w.setNavigationBarColor(0);
        w.setNavigationBarContrastEnforced(false);
        w.setStatusBarContrastEnforced(false);
        WindowManager.LayoutParams lp = w.getAttributes();
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        w.setAttributes(lp);
        mWidget = new EvWidgetEvi(this);
        mWidget.setDinleyici(id -> {
            // the widget's own configuration screen (a contact, a city, a playlist...)
            mAyarlanan = id;
            if (!mWidget.ayarAc(this, id, WIDGET_AYARI)) mWidget.ayarBitti(id, false);
        });
        kur();
        WindowInsetsController ic = w.getInsetsController();
        if (ic != null) {
            // white status and navigation symbols over the wallpaper
            ic.setSystemBarsAppearance(0, WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
        }
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addAction(Intent.ACTION_PACKAGE_CHANGED);
        f.addDataScheme("package");
        registerReceiver(mPaket, f, Context.RECEIVER_EXPORTED);
        mRenkDinleyici = (renk, hangi) -> {
            if ((hangi & WallpaperManager.FLAG_SYSTEM) != 0) mH.post(this::duvarDegisti);
        };
        WallpaperManager.getInstance(this).addOnColorsChangedListener(mRenkDinleyici, mH);
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                () -> {
                    // home never finishes on back; it only closes what is open
                    if (mEv != null) mEv.geri();
                });
    }

    private void kur() {
        mEv = new LoxyEv(this, duvar(), EvAyarlari.oku(this), false);
        mEv.setDinleyici(this::ac);
        mEv.setWidgetEvi(mWidget);
        com.loxy.parca.ParcaCamAyar.bagla(this);
        setContentView(mEv);
        // 10 Dec ("loxy evdeki liquid glass eskisi gibi"): the home on a glass stage — the dock, folders, widgets
        // and search bend what is really behind them (the wallpaper, the icons passing under), live
        com.loxy.parca.ParcaCamSahnesi.kur(this);
    }

    @Override
    protected void onStart() {
        super.onStart();
        // widgets update only while the home can be seen
        if (mWidget != null) mWidget.basla();
    }

    @Override
    protected void onStop() {
        if (mWidget != null) mWidget.dur();
        super.onStop();
    }

    @Override
    protected void onActivityResult(int istek, int sonuc, Intent veri) {
        super.onActivityResult(istek, sonuc, veri);
        if (istek != WIDGET_AYARI || mWidget == null) return;
        int id = veri != null ? veri.getIntExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, mAyarlanan)
                : mAyarlanan;
        mAyarlanan = -1;
        if (id >= 0) mWidget.ayarBitti(id, sonuc == RESULT_OK);
    }

    @Override
    public void onRequestPermissionsResult(int istek, String[] izinler, int[] sonuclar) {
        super.onRequestPermissionsResult(istek, izinler, sonuclar);
        if (istek == LoxyEv.IZIN_ISTEGI && mEv != null) mEv.izinSonucu();
    }

    private void duvarDegisti() {
        if (mEv != null) mEv.kaydet();
        kur();
    }

    /** The system wallpaper as a bitmap no larger than the screen's long side (the glass reads it). */
    private Bitmap duvar() {
        Drawable d = null;
        try {
            d = WallpaperManager.getInstance(this).getDrawable();
        } catch (SecurityException e) {
            Log.w(TAG, "wallpaper not readable: " + e.getMessage());
        }
        if (d == null) d = WallpaperManager.getInstance(this).getBuiltInDrawable();
        DisplayMetrics m = getResources().getDisplayMetrics();
        int uzun = Math.max(m.widthPixels, m.heightPixels);
        if (d instanceof BitmapDrawable && ((BitmapDrawable) d).getBitmap() != null) {
            Bitmap k = ((BitmapDrawable) d).getBitmap();
            float s = Math.min(1f, uzun / (float) Math.max(k.getWidth(), k.getHeight()));
            if (s >= 0.999f) return k;
            return Bitmap.createScaledBitmap(k, Math.round(k.getWidth() * s), Math.round(k.getHeight() * s), true);
        }
        Bitmap b = Bitmap.createBitmap(m.widthPixels, m.heightPixels, Bitmap.Config.ARGB_8888);
        if (d != null) {
            d.setBounds(0, 0, b.getWidth(), b.getHeight());
            d.draw(new Canvas(b));
        }
        return b;
    }

    /**
     * Opens app [u] growing out of its icon at [kaynak] (view coordinates): the window is Loxy Ev's to animate
     * ({@link EvAcilisGecisi}, springs, continuous corners); if the system does not hand it over, the plain
     * scale-up opens it.
     */
    private void ac(com.loxy.anaekran.EvModeli.Uygulama u, android.graphics.RectF kaynak) {
        android.content.ComponentName bilesen = u.bilesen;
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(bilesen)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        int[] yer = new int[2];
        mEv.getLocationOnScreen(yer);
        android.graphics.RectF ekran = new android.graphics.RectF(kaynak);
        ekran.offset(yer[0], yer[1]);
        Rect r = new Rect(Math.round(ekran.left), Math.round(ekran.top), Math.round(ekran.right),
                Math.round(ekran.bottom));
        i.setSourceBounds(r);
        ActivityOptions o = null;
        if (mGecisVar) {
            EvAcilisGecisi g = new EvAcilisGecisi(ekran, mEv.ikonKosesi(), EvAcilisGecisi.ekranKosesi(this),
                    mEv.yay(), () -> mEv.ikonGizle(null));
            o = g.secenekler(this);
        }
        boolean uzak = o != null;
        if (o == null) o = ActivityOptions.makeScaleUpAnimation(mEv, Math.round(kaynak.left), Math.round(kaynak.top),
                Math.round(kaynak.width()), Math.round(kaynak.height()));
        try {
            if (uzak) mEv.ikonGizle(u);
            startActivity(i, o.toBundle());
        } catch (ActivityNotFoundException e) {
            mEv.ikonGizle(null);
            Log.w(TAG, "cannot start " + bilesen + ": " + e.getMessage());
        } catch (SecurityException e) {
            // the remote transition was refused (no permission): never again this run, open plainly now
            mEv.ikonGizle(null);
            if (uzak) {
                mGecisVar = false;
                ac(u, kaynak);
            } else {
                Log.w(TAG, "cannot start " + bilesen + ": " + e.getMessage());
            }
        }
        // the icon comes back even if the system never runs our transition
        mEv.postDelayed(() -> mEv.ikonGizle(null), 2500);
    }

    /** Whether the iOS-like opening is available (it is switched off for this run after a refusal). */
    private boolean mGecisVar = true;

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        // home pressed while home was already in front: close what is open, back to the first page
        if (mOnde && mEv != null && Intent.ACTION_MAIN.equals(i.getAction())) mEv.eveDon();
    }

    @Override
    protected void onResume() {
        super.onResume();
        mOnde = true;
    }

    @Override
    protected void onPause() {
        super.onPause();
        mOnde = false;
        if (mEv != null) mEv.kaydet();
    }

    @Override
    protected void onDestroy() {
        try {
            unregisterReceiver(mPaket);
        } catch (IllegalArgumentException ignored) {
            // never registered
        }
        if (mRenkDinleyici != null) {
            WallpaperManager.getInstance(this).removeOnColorsChangedListener(mRenkDinleyici);
        }
        mH.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
