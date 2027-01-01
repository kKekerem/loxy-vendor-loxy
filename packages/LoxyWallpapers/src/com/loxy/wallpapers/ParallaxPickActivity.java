/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.wallpapers;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.WindowInsets;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.loxy.common.LoxyDesign;
import com.loxy.parca.ParcaBolum;
import com.loxy.parca.ParcaDugme;
import com.loxy.parca.ParcaResimKarti;
import com.loxy.parca.ParcaSatir;
import com.loxy.parca.ParcaSembol;
import com.loxy.parca.ParcaYazi;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The picture of the wallpaper with depth: every Loxy picture has a prepared depth layer, a photo of the user's moves as
 * one. Opened by Settings (extra "onizle": the live preview follows the choice) or by that preview's own settings
 * button (the choice goes back to it).
 */
public class ParallaxPickActivity extends Activity {
    private static final int PHOTO = 1;
    private static final int COLUMNS = 3;

    private final ExecutorService mWork = Executors.newFixedThreadPool(2);
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private boolean mDark;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        mDark = LoxyDesign.theme(this) != LoxyDesign.THEME_LIGHT;
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int side = dp(LoxyDesign.PAGE_MARGIN);
        page.setPadding(side, dp(8), side, dp(24));
        ParcaDugme back = ParcaDugme.geri(this).koyu(mDark);
        back.setOnClickListener(v -> finish());
        page.addView(back, new LinearLayout.LayoutParams(-2, -2));
        page.addView(text(R.string.section_parallax, ParcaYazi.Stil.BUYUK_BASLIK, LoxyDesign.textPrimary(this)), below(14));
        page.addView(text(R.string.parallax_hint, ParcaYazi.Stil.ALT_BASLIK, LoxyDesign.textSecondary(this)), below(4));
        page.addView(pictures(), below(20));
        ParcaBolum own = new ParcaBolum(this).ayirici(false).koyu(mDark).dipnot(getString(R.string.parallax_own_photo_sub));
        own.satir(getString(R.string.parallax_own_photo)).sembol(ParcaSembol.FOTO).aksesuar(ParcaSatir.Aksesuar.OK)
                .setOnClickListener(v -> startActivityForResult(Wallpapers.document("image/*"), PHOTO));
        page.addView(own, below(20));

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(LoxyDesign.bg(this));
        scroll.setClipToPadding(false);
        scroll.addView(page);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        setContentView(scroll);
    }

    @Override
    protected void onDestroy() {
        mWork.shutdown();
        mMain.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private GridLayout pictures() {
        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(COLUMNS);
        String now = Wallpapers.prefs(this).getString(ParallaxWallpaperService.PREF_SOURCE, ParallaxLayers.DEFAULT_SOURCE);
        for (int i = 0; i < Wallpapers.PAIRS.length; i++) add(grid, Wallpapers.PAIRS[i], Wallpapers.PAIR_NAMES[i], now);
        for (int i = 0; i < Wallpapers.SINGLES.length; i++) add(grid, Wallpapers.SINGLES[i], Wallpapers.SINGLE_NAMES[i], now);
        return grid;
    }

    private void add(GridLayout grid, String picture, String name, String now) {
        String source = ParallaxLayers.LOXY + picture;
        ParcaResimKarti card = new ParcaResimKarti(this).ad(name).koyu(mDark)
                .secili(source.equals(now), LoxyDesign.accent(this));
        card.setOnClickListener(v -> choose(source));
        int i = grid.getChildCount();
        GridLayout.LayoutParams lp = new GridLayout.LayoutParams(GridLayout.spec(i / COLUMNS),
                GridLayout.spec(i % COLUMNS, 1f));
        lp.width = 0;
        int half = dp(6);
        lp.setMargins(i % COLUMNS == 0 ? 0 : half, i < COLUMNS ? 0 : dp(10), i % COLUMNS == COLUMNS - 1 ? 0 : half, 0);
        grid.addView(card, lp);
        String path = Wallpapers.file(ParallaxLayers.loxyVariant(picture, mDark)).getPath();
        mWork.execute(() -> {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 2;
            Bitmap b = BitmapFactory.decodeFile(path, o);
            mMain.post(() -> card.resim(b));
        });
    }

    private void choose(String source) {
        Wallpapers.prefs(this).edit().putString(ParallaxWallpaperService.PREF_SOURCE, source).apply();
        if (getIntent().getBooleanExtra("onizle", false)) Wallpapers.preview(this, ParallaxWallpaperService.class);
        finish();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        Uri uri = Wallpapers.picked(this, result, data);
        if (request == PHOTO && uri != null) choose(ParallaxLayers.URI + uri);
    }

    private TextView text(int id, ParcaYazi.Stil style, int color) {
        TextView t = ParcaYazi.uygula(new TextView(this), style);
        t.setText(id);
        t.setTextColor(color);
        return t;
    }

    private LinearLayout.LayoutParams below(int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(top);
        return lp;
    }

    private int dp(float v) {
        return LoxyDesign.dpi(this, v);
    }
}
