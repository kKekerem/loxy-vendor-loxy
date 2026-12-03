/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.gallery;

import android.app.Activity;
import android.app.UiModeManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.loxy.common.LoxyButtonView;
import com.loxy.common.LoxyControlTileView;
import com.loxy.common.LoxyGlass;
import com.loxy.common.LoxyGlassPanel;
import com.loxy.common.LoxyGlyphs;
import com.loxy.common.LoxyMenuView;
import com.loxy.common.LoxySegmentedView;
import com.loxy.common.LoxySheetView;
import com.loxy.common.LoxySliderView;
import com.loxy.common.LoxySwitchView;
import com.loxy.common.LoxyVerticalSliderView;

import java.util.ArrayList;
import java.util.List;

/**
 * Loxy Galeri (item 153): every material and control of the Loxy UI library on one scrolling page over a vivid
 * backdrop, so prototypes can be judged on the phone before they are wired into the system. Light / dark switch
 * and the transparency slider re-style everything live.
 */
public class GalleryActivity extends Activity {

    private static final String[] MATERIAL_NAMES = {
            "Ultra ince", "İnce", "Normal", "Kalın", "Krom", "Şeffaf sıvı cam", "Sıvı cam"};
    private static final String[] MATERIAL_NOTES = {
            "Büyük yüzeyler, en çok arkasını gösterir",
            "Bildirim paneli, çekmece",
            "Bildirim kartları, widget'lar",
            "Menüler, sayfalar, iletişim kutuları",
            "Çubuklar: durum, sekme, klavye",
            "Kontroller ve yüzen parçalar, yalnız kenarlar",
            "Okunması gereken yüzen parçalar"};

    private float mDensity;
    private boolean mDark;
    private int mTransparency = LoxyGlass.TRANSPARENCY_DEFAULT;
    private Bitmap mWall;
    private FrameLayout mRoot;
    private final List<LoxyGlassPanel> mPanels = new ArrayList<>();
    private final List<Integer> mPanelMaterials = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mDensity = getResources().getDisplayMetrics().density;
        mDark = LoxyGlass.isDark(this);
        Window w = getWindow();
        w.setDecorFitsSystemWindows(false);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);

        DisplayMetrics dm = getResources().getDisplayMetrics();
        mWall = makeWallpaper(dm.widthPixels / 2, dm.heightPixels / 2, mDark);
        mRoot = new FrameLayout(this);
        View bg = new View(this) {
            private final Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);

            @Override
            protected void onDraw(Canvas c) {
                c.save();
                c.scale(getWidth() / (float) mWall.getWidth(), getHeight() / (float) mWall.getHeight());
                c.drawBitmap(mWall, 0f, 0f, p);
                c.restore();
            }
        };
        mRoot.addView(bg, new FrameLayout.LayoutParams(-1, -1));

        ScrollView scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        col.setPadding(pad, pad, pad, pad);
        scroll.addView(col, new ScrollView.LayoutParams(-1, -2));
        mRoot.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets s = insets.getInsets(WindowInsets.Type.systemBars());
            v.setPadding(0, s.top, 0, s.bottom);
            return insets;
        });

        col.addView(title("Loxy Malzemeleri"));
        col.addView(caption("Cam, kontroller ve Denetim Merkezi önizlemesi. Elle çizildi."));
        col.addView(settingsCard());
        col.addView(header("Malzemeler"));
        for (int i = 0; i <= LoxyGlass.LIQUID; i++) col.addView(materialCard(i));
        col.addView(header("Kontroller"));
        col.addView(controlsCard());
        col.addView(header("Düğmeler"));
        col.addView(buttonsCard());
        col.addView(header("Denetim Merkezi"));
        col.addView(controlCenterPreview());
        col.addView(header("Menü ve sayfa"));
        col.addView(menuSheetCard());
        View spacer = new View(this);
        col.addView(spacer, new LinearLayout.LayoutParams(-1, dp(80)));
        setContentView(mRoot);
    }

    // ------------------------------------------------------------------ sections

    private View settingsCard() {
        LoxyGlassPanel card = panel(LoxyGlass.REGULAR);
        LinearLayout box = vbox();
        LoxySegmentedView appearance = new LoxySegmentedView(this);
        appearance.setSegments("Açık", "Koyu");
        appearance.setSelected(mDark ? 1 : 0, false);
        appearance.setOnSelectListener((v, index, fromUser) -> {
            if (!fromUser) return;
            UiModeManager um = getSystemService(UiModeManager.class);
            um.setApplicationNightMode(index == 1 ? UiModeManager.MODE_NIGHT_YES : UiModeManager.MODE_NIGHT_NO);
        });
        box.addView(label("Görünüm", false));
        box.addView(appearance, lp(-1, dp(36), 6));
        box.addView(label("Cam şeffaflığı", false));
        LoxySliderView t = new LoxySliderView(this);
        t.setIcons(LoxyGlyphs.of(LoxyGlyphs.SUN_SMALL), LoxyGlyphs.of(LoxyGlyphs.SUN));
        t.setValue(mTransparency / 100f, false);
        t.setOnChangeListener((s, value, fromUser) -> {
            mTransparency = Math.round(value * 100f);
            restyle();
        });
        box.addView(t, lp(-1, dp(44), 6));
        card.addView(box);
        return wrap(card, -2);
    }

    private View materialCard(int material) {
        LoxyGlassPanel card = panel(material);
        LinearLayout box = vbox();
        TextView name = label(MATERIAL_NAMES[material], true);
        TextView note = label(MATERIAL_NOTES[material], false);
        box.addView(name);
        box.addView(note);
        card.addView(box);
        card.setTag(new TextView[] {name, note});
        return wrap(card, dp(96));
    }

    private View controlsCard() {
        LoxyGlassPanel card = panel(LoxyGlass.REGULAR);
        LinearLayout box = vbox();
        box.addView(label("Kaydırıcı (tutunca cam merceğe dönüşür)", false));
        LoxySliderView s1 = new LoxySliderView(this);
        s1.setIcons(LoxyGlyphs.of(LoxyGlyphs.SPEAKER), LoxyGlyphs.of(LoxyGlyphs.SPEAKER_LOUD));
        s1.setValue(0.55f, false);
        box.addView(s1, lp(-1, dp(44), 4));
        box.addView(label("Adımlı kaydırıcı", false));
        LoxySliderView s2 = new LoxySliderView(this);
        s2.setSteps(6);
        s2.setValue(0.5f, false);
        box.addView(s2, lp(-1, dp(44), 4));

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView sw = label("Anahtar", false);
        row.addView(sw, new LinearLayout.LayoutParams(0, -2, 1f));
        LoxySwitchView a = new LoxySwitchView(this);
        a.setChecked(true, false, false);
        row.addView(a);
        LoxySwitchView b = new LoxySwitchView(this);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, -2);
        blp.leftMargin = dp(12);
        row.addView(b, blp);
        box.addView(row, lp(-1, dp(48), 6));

        box.addView(label("Segment", false));
        LoxySegmentedView seg = new LoxySegmentedView(this);
        seg.setSegments("Küçük", "Büyük");
        box.addView(seg, lp(-1, dp(36), 6));
        LoxySegmentedView seg3 = new LoxySegmentedView(this);
        seg3.setSegments("Gün", "Hafta", "Ay", "Yıl");
        seg3.setSelected(1, false);
        box.addView(seg3, lp(-1, dp(36), 10));
        card.addView(box);
        return wrap(card, -2);
    }

    private View buttonsCard() {
        LoxyGlassPanel card = panel(LoxyGlass.REGULAR);
        LinearLayout box = vbox();
        int[] kinds = {LoxyButtonView.FILLED, LoxyButtonView.TINTED, LoxyButtonView.GLASS, LoxyButtonView.PLAIN,
                LoxyButtonView.DESTRUCTIVE};
        String[] names = {"Bitti", "Paylaş", "Cam düğme", "Şimdi değil", "Sil"};
        for (int i = 0; i < kinds.length; i++) {
            LoxyButtonView btn = new LoxyButtonView(this);
            btn.setKind(kinds[i]);
            btn.setLabel(names[i]);
            box.addView(btn, lp(-1, dp(50), 8));
        }
        LinearLayout icons = new LinearLayout(this);
        icons.setGravity(Gravity.CENTER);
        int[] glyphs = {LoxyGlyphs.PLUS, LoxyGlyphs.SEARCH, LoxyGlyphs.GEAR, LoxyGlyphs.PALETTE};
        for (int g : glyphs) {
            LoxyButtonView ib = new LoxyButtonView(this);
            ib.setKind(LoxyButtonView.GLASS);
            ib.setIcon(LoxyGlyphs.of(g));
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(50), dp(50));
            ilp.leftMargin = dp(8);
            ilp.rightMargin = dp(8);
            icons.addView(ib, ilp);
        }
        box.addView(icons, lp(-1, dp(58), 8));
        card.addView(box);
        return wrap(card, -2);
    }

    /** iOS 18+ style Control Center layout made of Loxy liquid glass controls. */
    private View controlCenterPreview() {
        LoxyGlassPanel shade = panel(LoxyGlass.THIN);
        shade.setCornerRadius(dp(36));
        FrameLayout grid = new FrameLayout(this);
        float cell = (getResources().getDisplayMetrics().widthPixels - dp(32) - dp(32) - 3 * dp(14)) / 4f;
        int gap = dp(14);
        // connectivity cluster (2x2 glass block with four round toggles)
        View cluster = new View(this);
        LoxyGlass.GlassDrawable cg = new LoxyGlass.GlassDrawable(
                LoxyGlass.style(LoxyGlass.LIQUID, mDark, mTransparency, false, 0), mDensity);
        cg.setRounded(cell * 0.42f, 3.6f, 15);
        cluster.setBackground(cg);
        place(grid, cluster, cell, gap, 0, 0, 2, 2);
        int[][] conn = {{LoxyGlyphs.AIRPLANE, LoxyControlTileView.COLOR_ORANGE, 0},
                {LoxyGlyphs.AIRDROP, LoxyControlTileView.COLOR_BLUE, 1},
                {LoxyGlyphs.WIFI, LoxyControlTileView.COLOR_BLUE, 1},
                {LoxyGlyphs.BLUETOOTH, LoxyControlTileView.COLOR_BLUE, 1}};
        float inner = (2 * cell + gap) / 2f;
        for (int i = 0; i < 4; i++) {
            LoxyControlTileView t = tile(LoxyControlTileView.SIZE_SMALL, conn[i][0], "", "", conn[i][1], conn[i][2] == 1);
            float d = inner * 0.66f;
            t.setCellSize(d);
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(Math.round(d), Math.round(d));
            p.leftMargin = Math.round((i % 2) * inner + (inner - d) / 2f);
            p.topMargin = Math.round((i / 2) * inner + (inner - d) / 2f);
            grid.addView(t, p);
        }
        // media 2x2
        LoxyControlTileView media = tile(LoxyControlTileView.SIZE_LARGE, LoxyGlyphs.PLAY, "Çalmıyor", "Müzik",
                LoxyControlTileView.COLOR_RED, false);
        media.setCellSize(cell);
        place(grid, media, cell, gap, 2, 0, 2, 2);
        // focus 2x1
        LoxyControlTileView focus = tile(LoxyControlTileView.SIZE_WIDE, LoxyGlyphs.MOON, "Odak", "Kapalı",
                LoxyControlTileView.COLOR_INDIGO, false);
        focus.setCellSize(cell);
        place(grid, focus, cell, gap, 0, 2, 2, 1);
        // brightness / volume 1x2
        LoxyVerticalSliderView bright = new LoxyVerticalSliderView(this);
        bright.setIcons(LoxyGlyphs.of(LoxyGlyphs.SUN), null);
        bright.setCornerRadius(cell * 0.42f);
        bright.setValue(0.6f, false);
        place(grid, bright, cell, gap, 2, 2, 1, 2);
        LoxyVerticalSliderView vol = new LoxyVerticalSliderView(this);
        vol.setIcons(LoxyGlyphs.of(LoxyGlyphs.SPEAKER), LoxyGlyphs.of(LoxyGlyphs.SPEAKER_LOUD));
        vol.setCornerRadius(cell * 0.42f);
        vol.setValue(0.35f, false);
        place(grid, vol, cell, gap, 3, 2, 1, 2);
        // small controls
        int[][] small = {
                {LoxyGlyphs.ROTATION_LOCK, LoxyControlTileView.COLOR_RED, 0, 3},
                {LoxyGlyphs.MIRROR, LoxyControlTileView.COLOR_BLUE, 1, 3},
                {LoxyGlyphs.FLASHLIGHT, LoxyControlTileView.COLOR_WHITE, 0, 4},
                {LoxyGlyphs.TIMER, LoxyControlTileView.COLOR_ORANGE, 1, 4},
                {LoxyGlyphs.CALCULATOR, LoxyControlTileView.COLOR_ORANGE, 2, 4},
                {LoxyGlyphs.CAMERA, LoxyControlTileView.COLOR_WHITE, 3, 4},
                {LoxyGlyphs.RECORD, LoxyControlTileView.COLOR_RED, 0, 5},
                {LoxyGlyphs.HOTSPOT, LoxyControlTileView.COLOR_GREEN, 1, 5},
                {LoxyGlyphs.BATTERY, LoxyControlTileView.COLOR_YELLOW, 2, 5},
                {LoxyGlyphs.CELLULAR, LoxyControlTileView.COLOR_GREEN, 3, 5}};
        for (int[] s : small) {
            LoxyControlTileView t = tile(LoxyControlTileView.SIZE_SMALL, s[0], "", "", s[1], false);
            t.setCellSize(cell);
            place(grid, t, cell, gap, s[2], s[3], 1, 1);
        }
        int pad = dp(16);
        grid.setPadding(pad, pad, pad, pad);
        shade.addView(grid, new FrameLayout.LayoutParams(-1, Math.round(6 * cell + 5 * gap) + 2 * pad));
        return wrap(shade, -2);
    }

    private View menuSheetCard() {
        LoxyGlassPanel card = panel(LoxyGlass.REGULAR);
        LinearLayout box = vbox();
        LoxyButtonView menuBtn = new LoxyButtonView(this);
        menuBtn.setKind(LoxyButtonView.GLASS);
        menuBtn.setLabel("Düzenle menüsü");
        menuBtn.setOnClickListener(v -> new LoxyMenuView(this)
                .add(new LoxyMenuView.Item(1, "Widget ekle").icon(LoxyGlyphs.of(LoxyGlyphs.WIDGETS)))
                .add(new LoxyMenuView.Item(2, "Özelleştir").icon(LoxyGlyphs.of(LoxyGlyphs.PALETTE)))
                .add(new LoxyMenuView.Item(3, "Sayfaları düzenle").icon(LoxyGlyphs.of(LoxyGlyphs.PAGES)))
                .add(new LoxyMenuView.Item(4, "Duvar kâğıdı").icon(LoxyGlyphs.of(LoxyGlyphs.SUN)).newGroup())
                .add(new LoxyMenuView.Item(5, "Ana ekranı sıfırla").destructive())
                .setOnItemListener((m, item) -> {
                    if (item.id == 2) openCustomize();
                })
                .show(mRoot, v));
        box.addView(menuBtn, lp(-1, dp(50), 8));
        LoxyButtonView sheetBtn = new LoxyButtonView(this);
        sheetBtn.setKind(LoxyButtonView.FILLED);
        sheetBtn.setLabel("Ana ekranı özelleştir");
        sheetBtn.setOnClickListener(v -> openCustomize());
        box.addView(sheetBtn, lp(-1, dp(50), 8));
        card.addView(box);
        return wrap(card, -2);
    }

    /** Prototype of the Home Screen "Özelleştir" sheet (items 139 / 140). */
    private void openCustomize() {
        LoxySheetView sheet = new LoxySheetView(this);
        sheet.setTitle("Özelleştir");
        LinearLayout box = vbox();
        box.setPadding(dp(20), dp(8), dp(20), dp(24));
        LoxySegmentedView size = new LoxySegmentedView(this);
        size.setSegments("Küçük", "Büyük");
        box.addView(size, lp(-1, dp(36), 6));
        LoxySegmentedView mode = new LoxySegmentedView(this);
        mode.setSegments("Açık", "Koyu", "Otomatik", "Tinted", "Şeffaf");
        mode.setSelected(2, false);
        box.addView(mode, lp(-1, dp(40), 14));
        box.addView(label("Renk tonu", false));
        LoxySliderView hue = new LoxySliderView(this);
        hue.setValue(0.6f, false);
        box.addView(hue, lp(-1, dp(44), 4));
        box.addView(label("Doygunluk", false));
        LoxySliderView sat = new LoxySliderView(this);
        sat.setValue(0.8f, false);
        box.addView(sat, lp(-1, dp(44), 4));
        LoxyButtonView done = new LoxyButtonView(this);
        done.setLabel("Bitti");
        done.setOnClickListener(v -> sheet.dismiss());
        box.addView(done, lp(-1, dp(50), 16));
        sheet.setContent(box);
        sheet.setFitToContent();
        sheet.show(mRoot, 0);
    }

    // ------------------------------------------------------------------ helpers

    private LoxyControlTileView tile(int size, int glyph, String title, String state, int color, boolean on) {
        LoxyControlTileView t = new LoxyControlTileView(this);
        t.setSize(size);
        t.setIcon(LoxyGlyphs.of(glyph));
        t.setTexts(title, state);
        t.setActiveColor(color);
        t.setOn(on, false);
        t.setMaterial(LoxyGlass.style(LoxyGlass.LIQUID, mDark, mTransparency, false, 0));
        t.setListener(tile -> tile.setOn(!tile.isOn(), true));
        return t;
    }

    private void place(FrameLayout grid, View v, float cell, int gap, int col, int row, int cs, int rs) {
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(Math.round(cs * cell + (cs - 1) * gap),
                Math.round(rs * cell + (rs - 1) * gap));
        p.leftMargin = Math.round(col * (cell + gap));
        p.topMargin = Math.round(row * (cell + gap));
        grid.addView(v, p);
    }

    private LoxyGlassPanel panel(int material) {
        LoxyGlassPanel p = new LoxyGlassPanel(this);
        p.setMaterial(LoxyGlass.style(material, mDark, mTransparency, false, 0));
        p.setBackdrop(mWall, mRoot);
        mPanels.add(p);
        mPanelMaterials.add(material);
        return p;
    }

    private void restyle() {
        for (int i = 0; i < mPanels.size(); i++) {
            LoxyGlassPanel p = mPanels.get(i);
            LoxyGlass.Style s = LoxyGlass.style(mPanelMaterials.get(i), mDark, mTransparency, false, 0);
            p.setMaterial(s);
            Object tag = p.getTag();
            if (tag instanceof TextView[]) {
                TextView[] t = (TextView[]) tag;
                t[0].setTextColor(s.labelPrimary());
                t[1].setTextColor(s.labelSecondary());
            }
        }
    }

    private View wrap(View v, int height) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, height);
        p.topMargin = dp(10);
        v.setLayoutParams(p);
        return v;
    }

    private LinearLayout vbox() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(14), dp(18), dp(14));
        return box;
    }

    private LinearLayout.LayoutParams lp(int w, int h, int topDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.topMargin = dp(topDp);
        return p;
    }

    private TextView title(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(34f);
        t.setTypeface(Typeface.create(Typeface.DEFAULT, 700, false));
        t.setTextColor(mDark ? Color.WHITE : 0xFF000000);
        return t;
    }

    private TextView caption(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(15f);
        t.setTextColor(mDark ? 0x99FFFFFF : 0x8C000000);
        return t;
    }

    private TextView header(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(22f);
        t.setTypeface(Typeface.create(Typeface.DEFAULT, 700, false));
        t.setTextColor(mDark ? Color.WHITE : 0xFF000000);
        t.setPadding(dp(4), dp(22), 0, dp(2));
        return t;
    }

    private TextView label(String text, boolean strong) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(strong ? 17f : 14f);
        if (strong) t.setTypeface(Typeface.create(Typeface.DEFAULT, 600, false));
        t.setTextColor(strong ? (mDark ? 0xF2FFFFFF : 0xE6000000) : (mDark ? 0x99FFFFFF : 0x8C000000));
        return t;
    }

    private int dp(float v) {
        return Math.round(v * mDensity);
    }

    /** A vivid, varied backdrop: gradient, soft colour blobs and a few sharp light streaks (to show the blur). */
    private static Bitmap makeWallpaper(int w, int h, boolean dark) {
        Bitmap b = Bitmap.createBitmap(Math.max(1, w), Math.max(1, h), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        int top = dark ? 0xFF0B1E3A : 0xFF7FC8FF;
        int bottom = dark ? 0xFF2A0B3A : 0xFFFFB0D0;
        p.setShader(new LinearGradient(0, 0, w, h, top, bottom, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        int[][] blobs = {
                {(int) (w * 0.2f), (int) (h * 0.18f), (int) (w * 0.55f), dark ? 0xFF1E6BFF : 0xFFFF8A3D},
                {(int) (w * 0.85f), (int) (h * 0.35f), (int) (w * 0.5f), dark ? 0xFF9B2BFF : 0xFF9B6BFF},
                {(int) (w * 0.3f), (int) (h * 0.65f), (int) (w * 0.6f), dark ? 0xFF00B3A4 : 0xFF2EE6C8},
                {(int) (w * 0.8f), (int) (h * 0.85f), (int) (w * 0.45f), dark ? 0xFFFF3B6B : 0xFFFFE14D}};
        for (int[] bl : blobs) {
            p.setShader(new RadialGradient(bl[0], bl[1], bl[2], bl[3], bl[3] & 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawCircle(bl[0], bl[1], bl[2], p);
        }
        p.setShader(null);
        p.setColor(dark ? 0x33FFFFFF : 0x66FFFFFF);
        p.setStrokeWidth(Math.max(2f, w / 120f));
        for (int i = 0; i < 9; i++) {
            float x = w * (i / 8f);
            c.drawLine(x - h * 0.3f, h, x + h * 0.3f, 0, p);
        }
        return b;
    }
}
