/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.wallpapers;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.WallpaperManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.LruCache;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.loxy.common.LoxyDesign;
import com.loxy.common.LoxySquircle;
import com.loxy.common.LoxySquircleDrawable;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Loxy wallpaper gallery: the Loxy pairs (dark/light follow the theme
 * automatically through LoxyServices), single extras, procedural classics, and
 * the animated / video / weather live wallpapers.
 */
public class GalleryActivity extends Activity {
    static final String DIR = "/product/media/wallpaper/loxy/";
    private static final ExecutorService sExecutor = Executors.newFixedThreadPool(4);
    private static final LruCache<String, Bitmap> sThumbCache = new LruCache<>(32);
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    static final String[] PAIRS = {
        "pair01_loxy_genesis", "pair02_fluid_void", "pair03_prismatic_caustics",
        "pair04_geometric_obsidian", "pair05_spectral_aurora", "pair06_matrix"
    };
    static final String[] EXTRAS = {
        "extra_spatial_ribbon_dark", "extra_fluid_crystal_dark", "extra_prism_crystal_light"
    };
    static final int[][] CLASSICS = {
        {0xFF0F172A, 0xFF1E3A8A}, {0xFF111111, 0xFF3A3A3C}, {0xFFE7D9C4, 0xFFB89F7E},
        {0xFF003B46, 0xFF07575B}, {0xFF2E1065, 0xFF7C3AED}, {0xFFF2F2F7, 0xFFD1D1D6},
    };
    private static final int REQ_VIDEO = 1, REQ_PHOTO = 2, REQ_PARALLAX_PHOTO = 3;
    /** Activity alias used as the parallax wallpaper's settings: only the parallax section. */
    private static final String PARALLAX_PICK = "com.loxy.wallpapers.ParallaxPickActivity";
    static final String EXTRA_PREVIEW_AFTER_PICK = "preview_after_pick";

    private float mDensity;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mDensity = getResources().getDisplayMetrics().density;
        ScrollView scroll = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        col.setPadding(pad, dp(72), pad, pad); // top third stays calm (title only)
        scroll.addView(col);

        if (isParallaxScreen()) {
            col.addView(text(getString(R.string.section_parallax), 30, true));
            addParallaxSection(col, isParallaxPick());
            setContentView(scroll);
            return;
        }

        TextView title = text(getString(R.string.app_name), 30, true);
        col.addView(title);
        col.addView(text(getString(R.string.auto_pair), 13, false));

        col.addView(header(R.string.section_loxy));
        GridLayout loxy = grid();
        int loxyIdx = 0;
        for (String pair : PAIRS) {
            String variant = pair + (isDark() ? "_dark" : "_light");
            loxy.addView(tile(variant, loxyIdx++, v -> choosePair(pair)));
        }
        col.addView(loxy);

        col.addView(header(R.string.section_extra));
        GridLayout extra = grid();
        int extraIdx = 0;
        for (String name : EXTRAS) {
            extra.addView(tile(name, extraIdx++, v -> chooseSingle(name)));
        }
        col.addView(extra);

        col.addView(header(R.string.section_classic));
        GridLayout classic = grid();
        for (int i = 0; i < CLASSICS.length; i++) {
            final int idx = i;
            classic.addView(tile(null, idx, v -> chooseClassic(idx)));
        }
        col.addView(classic);

        col.addView(header(R.string.section_live));
        col.addView(action(R.string.live_crystal, v -> {
            Prefs.get(this).edit().putString(Prefs.SHADER, "crystal").apply();
            preview(ShaderWallpaperService.class);
        }));
        col.addView(action(R.string.live_aurora, v -> {
            Prefs.get(this).edit().putString(Prefs.SHADER, "aurora").apply();
            preview(ShaderWallpaperService.class);
        }));
        col.addView(action(R.string.live_video, v -> pick("video/*", REQ_VIDEO)));
        col.addView(action(R.string.live_weather, v -> pick("image/*", REQ_PHOTO)));

        col.addView(header(R.string.section_parallax));
        addParallaxSection(col, false);
        setContentView(scroll);
    }

    /**
     * Opened as the parallax wallpaper's settings from its live preview: picking only changes
     * the picture and goes back to that preview. Settings > Loxy UI opens the same screen with
     * {@link #EXTRA_PREVIEW_AFTER_PICK}, then a pick opens the live preview.
     */
    private boolean isParallaxPick() {
        ComponentName cn = getComponentName();
        return cn != null && PARALLAX_PICK.equals(cn.getClassName())
                && !getIntent().getBooleanExtra(EXTRA_PREVIEW_AFTER_PICK, false);
    }

    private boolean isParallaxScreen() {
        ComponentName cn = getComponentName();
        return cn != null && PARALLAX_PICK.equals(cn.getClassName());
    }

    /**
     * Parallax wallpaper pictures: every Loxy picture (each has a depth layer, so its subject
     * moves apart from the background) and the user's own photo (one layer).
     * {@code pickOnly}: opened from the live wallpaper preview, which shows the result itself.
     */
    private void addParallaxSection(LinearLayout col, boolean pickOnly) {
        col.addView(text(getString(R.string.parallax_hint), 13, false));
        String current = Prefs.get(this).getString(ParallaxWallpaperService.PREF_SOURCE,
                ParallaxLayers.DEFAULT_SOURCE);
        GridLayout g = grid();
        String[] names = new String[PAIRS.length + EXTRAS.length];
        System.arraycopy(PAIRS, 0, names, 0, PAIRS.length);
        System.arraycopy(EXTRAS, 0, names, PAIRS.length, EXTRAS.length);
        int idx = 0;
        for (String name : names) {
            String source = ParallaxLayers.LOXY + name;
            View t = tile(ParallaxLayers.loxyVariant(name, isDark()), idx++,
                    v -> chooseParallax(source, pickOnly));
            if (source.equals(current)) {
                t.setForeground(new SelectionRing(dp(18), dp(3)));
                t.setContentDescription(getString(R.string.parallax_selected));
            }
            g.addView(t);
        }
        col.addView(g);
        TextView own = action(R.string.parallax_own_photo,
                v -> pick("image/*", REQ_PARALLAX_PHOTO));
        own.setText(getString(R.string.parallax_own_photo) + "\n"
                + getString(R.string.parallax_own_photo_sub));
        col.addView(own);
    }

    private void chooseParallax(String source, boolean pickOnly) {
        Prefs.get(this).edit().putString(ParallaxWallpaperService.PREF_SOURCE, source).apply();
        if (pickOnly) {
            finish(); // back to the live preview, which already shows the new picture
        } else {
            preview(ParallaxWallpaperService.class);
        }
    }

    /** Accent ring over the selected tile (squircle, the tile's own corners). */
    private final class SelectionRing extends android.graphics.drawable.Drawable {
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path mPath = new android.graphics.Path();
        private final android.graphics.RectF mRect = new android.graphics.RectF();
        private final float mRadius;

        SelectionRing(float radius, float stroke) {
            mRadius = radius;
            mPaint.setStyle(Paint.Style.STROKE);
            mPaint.setStrokeWidth(stroke);
            mPaint.setColor(LoxyDesign.accent(GalleryActivity.this));
        }

        @Override
        public void draw(Canvas c) {
            float half = mPaint.getStrokeWidth() / 2f;
            mRect.set(getBounds());
            mRect.inset(half, half);
            mPath.reset();
            LoxySquircle.addRect(mPath, mRect, mRadius, LoxySquircle.N_ICON);
            c.drawPath(mPath, mPaint);
        }

        @Override
        public void setAlpha(int alpha) {
            mPaint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter cf) {
            mPaint.setColorFilter(cf);
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    private boolean isDark() {
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    static File resolveFile(String name) {
        if (name == null || name.isEmpty()) return new File(DIR);
        String cleanName = name;
        if (cleanName.startsWith("loxy_wall_")) cleanName = cleanName.substring("loxy_wall_".length());
        if (cleanName.endsWith(".jpg")) cleanName = cleanName.substring(0, cleanName.length() - 4);

        String[] candidates = {
            DIR + "loxy_wall_" + cleanName,
            DIR + "loxy_wall_" + cleanName + ".jpg",
            DIR + cleanName,
            DIR + cleanName + ".jpg",
            "/product/media/wallpaper/" + cleanName,
            "/product/media/wallpaper/" + cleanName + ".jpg",
            DIR + name,
            DIR + name + ".jpg"
        };
        for (String c : candidates) {
            File f = new File(c);
            if (f.canRead() && f.isFile()) return f;
        }
        return new File(DIR + "loxy_wall_" + cleanName);
    }

    private void choosePair(String pair) {
        askTarget(which -> {
            String variant = pair + (isDark() ? "_dark" : "_light");
            File f = resolveFile(variant);
            try (InputStream in = new FileInputStream(f)) {
                int id = WallpaperManager.getInstance(this).setStream(in, null, true, which);
                // LoxyServices swaps dark/light versions when the theme changes and
                // stops once the wallpaper id no longer matches (picked elsewhere).
                if ((which & WallpaperManager.FLAG_SYSTEM) != 0) {
                    Settings.Secure.putInt(getContentResolver(), "loxy_wall_id", id);
                }
                Settings.Secure.putString(getContentResolver(), "loxy_wall_applied", variant);
                Settings.Secure.putString(getContentResolver(), "loxy_wall_pair", pair);
                done();
            } catch (IOException | SecurityException e) {
                Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }

    private void chooseSingle(String name) {
        askTarget(which -> {
            File f = resolveFile(name);
            try (InputStream in = new FileInputStream(f)) {
                WallpaperManager.getInstance(this).setStream(in, null, true, which);
                Settings.Secure.putString(getContentResolver(), "loxy_wall_pair", "");
                done();
            } catch (IOException | SecurityException e) {
                Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }

    private void chooseClassic(int idx) {
        askTarget(which -> {
            try {
                Bitmap b = classicBitmap(idx, getResources().getDisplayMetrics().widthPixels,
                        getResources().getDisplayMetrics().heightPixels);
                WallpaperManager.getInstance(this).setBitmap(b, null, true, which);
                try {
                    Settings.Secure.putString(getContentResolver(), "loxy_wall_pair", "");
                } catch (SecurityException ignored) {
                    // read-only caller
                }
                done();
            } catch (IOException e) {
                Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }

    interface Target {
        void apply(int which);
    }

    private void askTarget(Target t) {
        String[] items = {getString(R.string.apply_both), getString(R.string.apply_home),
                getString(R.string.apply_lock)};
        new AlertDialog.Builder(this).setItems(items, (d, i) -> t.apply(i == 0
                ? WallpaperManager.FLAG_SYSTEM | WallpaperManager.FLAG_LOCK
                : i == 1 ? WallpaperManager.FLAG_SYSTEM : WallpaperManager.FLAG_LOCK)).show();
    }

    private void pick(String type, int req) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(type);
        startActivityForResult(i, req);
    }

    @Override
    protected void onActivityResult(int req, int result, Intent data) {
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try {
            getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException ignored) {
            // provider without persistable grants
        }
        if (req == REQ_VIDEO) {
            Prefs.get(this).edit().putString(Prefs.VIDEO, uri.toString()).apply();
            preview(VideoWallpaperService.class);
        } else if (req == REQ_PARALLAX_PHOTO) {
            chooseParallax(ParallaxLayers.URI + uri, isParallaxPick());
        } else {
            Prefs.get(this).edit().putString(Prefs.PHOTO, uri.toString()).apply();
            preview(WeatherWallpaperService.class);
        }
    }

    private void preview(Class<?> service) {
        Intent i = new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                        new ComponentName(this, service));
        try {
            startActivity(i);
        } catch (RuntimeException e) {
            startActivity(new Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER));
        }
    }

    private void done() {
        Toast.makeText(this, R.string.applied, Toast.LENGTH_SHORT).show();
    }

    // ------------------------------------------------------------------ views
    static Bitmap classicBitmap(int idx, int w, int h) {
        Bitmap b = Bitmap.createBitmap(Math.max(1, w), Math.max(1, h), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint();
        p.setShader(new LinearGradient(0, 0, w * 0.4f, h, CLASSICS[idx][0], CLASSICS[idx][1],
                Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        return b;
    }

    private Bitmap thumb(String name) {
        Bitmap cached = sThumbCache.get(name);
        if (cached != null && !cached.isRecycled()) return cached;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = 2;
        o.inPreferredConfig = Bitmap.Config.RGB_565;
        File f = resolveFile(name);
        Bitmap b = (f != null && f.canRead()) ? BitmapFactory.decodeFile(f.getPath(), o) : null;
        if (b != null) sThumbCache.put(name, b);
        return b != null ? b : classicBitmap(0, 240, 520);
    }

    private GridLayout grid() {
        GridLayout g = new GridLayout(this);
        g.setColumnCount(3);
        return g;
    }

    private View tile(String wallpaperName, int placeholderIdx, View.OnClickListener l) {
        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setClipToOutline(true);
        iv.setBackground(new LoxySquircleDrawable(0xFF1C1C1E, dp(18)));
        int w = (getResources().getDisplayMetrics().widthPixels - dp(32) - dp(24)) / 3;
        GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
        lp.width = w;
        lp.height = Math.round(w * 2.05f);
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        iv.setLayoutParams(lp);

        if (wallpaperName != null) {
            Bitmap cached = sThumbCache.get(wallpaperName);
            if (cached != null && !cached.isRecycled()) {
                iv.setImageBitmap(cached);
            } else {
                iv.setImageBitmap(classicBitmap(placeholderIdx % CLASSICS.length, 240, 520));
                iv.setTag(wallpaperName);
                sExecutor.execute(() -> {
                    File f = resolveFile(wallpaperName);
                    if (f != null && f.canRead()) {
                        BitmapFactory.Options o = new BitmapFactory.Options();
                        o.inSampleSize = 2; // High-res, crisp thumbnail
                        o.inPreferredConfig = Bitmap.Config.RGB_565;
                        Bitmap b = BitmapFactory.decodeFile(f.getPath(), o);
                        if (b != null) {
                            sThumbCache.put(wallpaperName, b);
                            mMainHandler.post(() -> {
                                if (wallpaperName.equals(iv.getTag())) {
                                    iv.setImageBitmap(b);
                                }
                            });
                        }
                    }
                });
            }
        } else {
            iv.setImageBitmap(classicBitmap(placeholderIdx % CLASSICS.length, 240, 520));
        }

        iv.setOnClickListener(l);
        return iv;
    }

    private View tile(Bitmap b, View.OnClickListener l) {
        ImageView iv = new ImageView(this);
        iv.setImageBitmap(b);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setClipToOutline(true);
        iv.setBackground(new LoxySquircleDrawable(0xFF1C1C1E, dp(18)));
        int w = (getResources().getDisplayMetrics().widthPixels - dp(32) - dp(24)) / 3;
        GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
        lp.width = w;
        lp.height = Math.round(w * 2.05f);
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        iv.setLayoutParams(lp);
        iv.setOnClickListener(l);
        return iv;
    }

    private TextView action(int label, View.OnClickListener l) {
        TextView t = text(getString(label), 16, true);
        t.setPadding(dp(18), dp(16), dp(18), dp(16));
        t.setBackground(new LoxySquircleDrawable(isDark() ? 0xFF1C1C1E : 0xFFFFFFFF, dp(20)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(6), 0, dp(6));
        t.setLayoutParams(lp);
        t.setOnClickListener(l);
        return t;
    }

    private TextView header(int res) {
        TextView t = text(getString(res), 14, true);
        t.setPadding(dp(4), dp(22), 0, dp(8));
        t.setAlpha(0.7f);
        return t;
    }

    private TextView text(String s, int sp, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        if (bold) t.setTypeface(android.graphics.Typeface.create(
                android.graphics.Typeface.DEFAULT, 600, false));
        t.setGravity(Gravity.START);
        return t;
    }

    private int dp(int v) {
        return Math.round(v * mDensity);
    }

    /** Shared preferences used by the live wallpapers. */
    static final class Prefs {
        static final String VIDEO = "video_uri";
        static final String PHOTO = "photo_uri";
        static final String SHADER = "shader";

        static android.content.SharedPreferences get(Context c) {
            return c.createDeviceProtectedStorageContext()
                    .getSharedPreferences("loxy_wallpapers", MODE_PRIVATE);
        }
    }
}
