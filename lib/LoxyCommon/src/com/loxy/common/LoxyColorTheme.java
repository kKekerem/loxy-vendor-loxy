/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.app.Activity;
import android.app.Application;
import android.content.ContentResolver;
import android.content.Context;
import android.content.ContextWrapper;
import android.database.ContentObserver;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import java.io.File;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

/**
 * Item 424: the colours the user gives the phone (Loxy UI, "Tema oluştur"). They stand in one file, {@code renk.conf}, beside
 * the glass file; without it the phone has its own colours and nothing here does anything.
 *
 * <ul>
 *   <li>{@link #ONE}: one colour and how strong it is. Pages, cards, words, controls and symbols all take its tones.</li>
 *   <li>{@link #PARTS}: a colour for what a part is (the page, a card, a switch that is on...), everywhere or in one app.</li>
 * </ul>
 * Everything Loxy draws asks {@link LoxyColors#ramp} and {@link LoxyColors#pick}, and these ask here, so no part knows of it.
 * Android's own apps get the same colours through the system palette (SystemUI, ThemeOverlayController).
 */
public final class LoxyColorTheme {
    private static final File FILE = new File("/data/misc/loxy/renk.conf");
    /** Settings.Secure: says that the file is another one now. */
    public static final String CHANGED = "loxy_renk_degisti";

    public static final String OFF = "kapali";
    public static final String ONE = "tek_renk";
    public static final String PARTS = "parca";

    /** The section for every app; any other section of colours has an app's package for its name. */
    public static final String EVERYWHERE = "her_yer";

    // What a part is. The words are the ones of the file.
    public static final String PAGE = "zemin";
    public static final String CARD = "kart";
    public static final String WORDS = "yazi";
    public static final String NOTES = "aciklama";
    /** Chosen things, values, links, filled buttons. */
    public static final String ACCENT = "vurgu";
    public static final String SWITCH = "anahtar";
    /** What a control lies in: the track of a slider or of a switch that is off, a field. */
    public static final String TRACK = "yuva";
    /** The coloured symbols in front of rows and the colours of charts. */
    public static final String SYMBOLS = "simge";
    public static final String[] ROLES = {PAGE, CARD, WORDS, NOTES, ACCENT, SWITCH, TRACK, SYMBOLS};

    /**
     * What {@link #MARKS} paints each role in, in the order of {@link #ROLES}: far from each other and from what two of them
     * make where they meet.
     */
    private static final int[] MARK = {0xFFFF0000, 0xFF00FF00, 0xFF0000FF, 0xFFFFFF00, 0xFFFF00FF, 0xFF00FFFF, 0xFFFF80C0, 0xFFFF8000};
    /** How far a colour may be from a mark and still be it. */
    private static final int NEAR = 46;

    private static final int STRENGTH = 60;
    /** Words that stand on a page or a card have at least this much contrast, else the user is told. */
    public static final double READABLE = 3.0;

    private final Map<String, String> mValues;
    private final String mWay;
    private final int mTint;
    private final float mStrength;
    /** By app and appearance. */
    private final Map<String, LoxyColors.Ramp> mRamps = Collections.synchronizedMap(new LinkedHashMap<>());

    private LoxyColorTheme(Map<String, String> values) {
        mValues = values;
        mTint = color(values.get("tek_renk.renk"));
        final String way = values.get("tema.yol");
        mWay = ONE.equals(way) && mTint != 0 ? ONE : PARTS.equals(way) ? PARTS : OFF;
        float s = STRENGTH;
        try {
            if (values.get("tek_renk.guc") != null) s = Float.parseFloat(values.get("tek_renk.guc").replace(',', '.'));
        } catch (NumberFormatException e) {
            // as strong as it is at first
        }
        mStrength = Math.max(0f, Math.min(100f, s)) / 100f;
    }

    private static int color(String s) {
        if (s == null) return 0;
        try {
            return Color.parseColor(s) | 0xFF000000;
        } catch (IllegalArgumentException e) {
            return 0;
        }
    }

    // ------------------------------------------------------------------ as it is now

    private static volatile LoxyColorTheme sNow;
    private static final CopyOnWriteArrayList<Runnable> sListeners = new CopyOnWriteArrayList<>();
    private static final List<WeakReference<Activity>> sPages = new ArrayList<>();
    private static boolean sWatching;
    private static String sApp;

    public static LoxyColorTheme now() {
        final LoxyColorTheme t = sNow;
        return t != null ? t : load();
    }

    private static synchronized LoxyColorTheme load() {
        final LoxyColorTheme t = read();
        sNow = t;
        return t;
    }

    /** As the file is at this moment, for who is told of a change before this class is. */
    public static LoxyColorTheme read() {
        final String text = LoxyCam.text(FILE);
        return new LoxyColorTheme(text == null ? Collections.<String, String>emptyMap() : LoxyCam.parse(text, null));
    }

    /** The app this process belongs to. */
    private static String app() {
        if (sApp == null) {
            final String p = Application.getProcessName();
            sApp = p == null ? "" : p.indexOf(':') > 0 ? p.substring(0, p.indexOf(':')) : p;
        }
        return sApp;
    }

    /** In a saved look ({@link LoxyThemes}) the lines of this file are called by this and their own name. */
    static final String KEY = "loxy_renk.";

    /** A theme of other values alone. */
    static LoxyColorTheme of(Map<String, String> values) {
        return new LoxyColorTheme(new LinkedHashMap<>(values));
    }

    /** The same theme with other values; a null value takes one away. For a picture of what is being chosen. */
    public LoxyColorTheme with(Map<String, String> other) {
        final Map<String, String> v = new LinkedHashMap<>(mValues);
        for (Map.Entry<String, String> e : other.entrySet()) {
            if (e.getValue() == null) v.remove(e.getKey());
            else v.put(e.getKey(), e.getValue());
        }
        return new LoxyColorTheme(v);
    }

    public LoxyColorTheme with(String name, String value) {
        return with(Collections.singletonMap(name, value));
    }

    public Map<String, String> values() {
        return Collections.unmodifiableMap(mValues);
    }

    public String way() {
        return mWay;
    }

    public boolean on() {
        return !OFF.equals(mWay);
    }

    /** The colour of {@link #ONE}, 0 = none was chosen yet. */
    public int tint() {
        return mTint;
    }

    public int strength() {
        return Math.round(mStrength * 100f);
    }

    /** What the user gave {@code role} in {@code app} or everywhere, 0 = nothing. */
    public int role(String app, String role) {
        final int c = app == null ? 0 : color(mValues.get(app + "." + role));
        return c != 0 ? c : color(mValues.get(EVERYWHERE + "." + role));
    }

    /** The apps that have a colour of their own. */
    public Set<String> apps() {
        final Set<String> out = new LinkedHashSet<>();
        for (String k : mValues.keySet()) {
            final int dot = k.lastIndexOf('.');
            final String s = dot < 0 ? "" : k.substring(0, dot);
            if (s.indexOf('.') > 0) out.add(s);
        }
        return out;
    }

    // ------------------------------------------------------------------ what LoxyColors asks

    /** A picture's theme, for what is made and drawn inside {@link #inside}. */
    private static final class Scope {
        final LoxyColorTheme theme;
        final String app;

        Scope(LoxyColorTheme theme, String app) {
            this.theme = theme;
            this.app = app;
        }
    }

    private static final ThreadLocal<Scope> sScope = new ThreadLocal<>();
    private static volatile int sScopes;

    /** Makes or draws something as it looks with {@code theme} in {@code app}: a picture in Settings of another app's page. */
    public static <T> T inside(LoxyColorTheme theme, String app, Supplier<T> what) {
        final Scope before = sScope.get();
        sScope.set(new Scope(theme, app));
        sScopes++;
        try {
            return what.get();
        } finally {
            sScopes--;
            if (before == null) sScope.remove();
            else sScope.set(before);
        }
    }

    private static Scope scope() {
        return sScopes > 0 ? sScope.get() : null;
    }

    /** The neutral colours of this app, null = the phone's own. */
    static LoxyColors.Ramp ramp(boolean dark, LoxyColors.Ramp plain) {
        final Scope s = scope();
        final LoxyColorTheme t = s != null ? s.theme : now();
        return t.on() ? t.ramp(s != null ? s.app : app(), dark, plain) : null;
    }

    /** One of the clear colours ({@code pair}: light, dark) in this app. */
    static int pick(int[] pair, int plain) {
        final Scope s = scope();
        final LoxyColorTheme t = s != null ? s.theme : now();
        if (!t.on()) return plain;
        return t.pick(s != null ? s.app : app(), pair, plain);
    }

    /** The accent in this app; {@code plain}: the one chosen in Loxy UI. */
    public static int accent(int plain) {
        final Scope s = scope();
        final LoxyColorTheme t = s != null ? s.theme : now();
        if (!t.on()) return plain;
        if (ONE.equals(t.mWay)) return t.mTint;
        final int c = t.role(s != null ? s.app : app(), ACCENT);
        return c != 0 ? c : plain;
    }

    /** A switch that is on; {@code plain}: as it is without a theme. */
    public static int switched(int plain) {
        final Scope s = scope();
        final LoxyColorTheme t = s != null ? s.theme : now();
        if (!t.on()) return plain;
        if (ONE.equals(t.mWay)) return t.mTint;
        final int c = t.role(s != null ? s.app : app(), SWITCH);
        return c != 0 ? c : plain;
    }

    private int pick(String app, int[] pair, int plain) {
        // what deletes and what warns keeps its colour: it is a word, not a decoration
        if (pair == LoxyColors.RED || pair == LoxyColors.RED_HC) return plain;
        if (ONE.equals(mWay)) return tone(plain);
        // green says "call", "full", "done"
        if (pair == LoxyColors.GREEN || pair == LoxyColors.GREEN_HC || pair == LoxyColors.GRAY) return plain;
        final int c = role(app, SYMBOLS);
        return c != 0 ? c : plain;
    }

    // ------------------------------------------------------------------ which part is where

    /**
     * The theme that paints every role in a colour of its own. A page drawn with it, unseen, tells what lies under a finger
     * ({@link #marked}): the real parts answer, no page has to list its own.
     */
    public static final LoxyColorTheme MARKS = marks();

    private static LoxyColorTheme marks() {
        final Map<String, String> v = new LinkedHashMap<>();
        v.put("tema.yol", PARTS);
        for (int i = 0; i < ROLES.length; i++) v.put(EVERYWHERE + "." + ROLES[i], word(MARK[i]));
        return new LoxyColorTheme(v);
    }

    /** Whether what is drawn now is drawn with {@link #MARKS}: no colour may be made lighter or deeper then. */
    public static boolean marking() {
        final Scope s = scope();
        return s != null && s.theme == MARKS;
    }

    /** The role that {@link #MARKS} painted in {@code color}, null = none. */
    public static String marked(int color) {
        if (Color.alpha(color) < 200) return null;
        for (int i = 0; i < MARK.length; i++) {
            final int m = MARK[i];
            if (Math.abs(Color.red(color) - Color.red(m)) <= NEAR && Math.abs(Color.green(color) - Color.green(m)) <= NEAR
                    && Math.abs(Color.blue(color) - Color.blue(m)) <= NEAR) {
                return ROLES[i];
            }
        }
        return null;
    }

    /**
     * A colour as the one of {@link #ONE}: several of them side by side (a chart) stay apart by being lighter or deeper, as
     * they were.
     */
    public int tone(int color) {
        final double by = LoxyColors.luminance(color) - 0.35;
        final int to = by > 0 ? 0xFFFFFFFF : 0xFF000000;
        return LoxyColors.mix(mTint, to, (float) Math.min(0.32, Math.abs(by) * 0.9));
    }

    /** The colours of {@code app} (null: what is the same everywhere). {@code plain}: the phone's own. */
    public LoxyColors.Ramp ramp(String app, boolean dark, LoxyColors.Ramp plain) {
        final String key = app + (dark ? "/koyu/" : "/acik/") + plain.raised;
        LoxyColors.Ramp r = mRamps.get(key);
        if (r == null) {
            r = ONE.equals(mWay) ? tinted(dark, plain) : painted(app, dark, plain);
            mRamps.put(key, r);
        }
        return r;
    }

    private LoxyColors.Ramp tinted(boolean dark, LoxyColors.Ramp p) {
        final float g = mStrength;
        final int t = mTint;
        final LoxyColors.Ramp.Maker m = new LoxyColors.Ramp.Maker(p);
        final int ink = LoxyColors.mix(dark ? 0xFFFFFFFF : 0xFF000000, t, (dark ? 0.26f : 0.34f) * g);
        final int soft = LoxyColors.mix(dark ? 0xFFEBEBF5 : 0xFF3C3C43, t, 0.60f * g);
        m.page = LoxyColors.mix(p.groupedBackground, t, (dark ? 0.12f : 0.20f) * g);
        m.plain = LoxyColors.mix(p.background, t, (dark ? 0.12f : 0.10f) * g);
        m.cell = LoxyColors.mix(p.cell, t, (dark ? 0.24f : 0.07f) * g);
        m.raised = LoxyColors.mix(p.raised, t, (dark ? 0.34f : 0.26f) * g);
        m.words = ink;
        m.notes = with(soft, dark ? 0xB3 : 0xB3);
        m.faint = with(soft, 0x66);
        m.onGlass = with(soft, 0xD9);
        m.line = with(t, dark ? 0x40 : 0x38);
        m.pressed = with(t, dark ? 0x33 : 0x24);
        m.track = with(LoxyColors.mix(p.fill | 0xFF000000, t, g), dark ? 0x57 : 0x47);
        return m.make();
    }

    private LoxyColors.Ramp painted(String app, boolean dark, LoxyColors.Ramp p) {
        final int page = role(app, PAGE);
        final int card = role(app, CARD);
        final int words = role(app, WORDS);
        final int notes = role(app, NOTES);
        final int track = role(app, TRACK);
        if (page == 0 && card == 0 && words == 0 && notes == 0 && track == 0) return p;
        final LoxyColors.Ramp.Maker m = new LoxyColors.Ramp.Maker(p);
        if (page != 0) m.page = m.plain = page;
        if (card != 0) {
            m.cell = card;
            m.raised = LoxyColors.mix(card, LoxyColors.luminance(card) < 0.3 ? 0xFFFFFFFF : 0xFF000000, 0.10f);
        }
        final int ink = words != 0 ? words : ink(m.page, m.cell, p.labelPrimary);
        if (ink != p.labelPrimary) {
            m.words = ink;
            m.notes = with(ink, 0xA6);
            m.faint = with(ink, 0x59);
            m.line = with(ink, 0x2E);
            m.pressed = with(ink, 0x1F);
            m.track = with(ink, 0x33);
        }
        if (notes != 0) {
            m.notes = notes;
            m.faint = with(notes, 0x80);
        }
        if (track != 0) m.track = track;
        return m.make();
    }

    /** White or black words: the one that is read better where it is read worst; {@code own} as long as it is read. */
    private static int ink(int page, int card, int own) {
        if (worst(own, page, card) >= 4.5) return own;
        final int other = LoxyColors.luminance(own) > 0.5 ? 0xFF000000 : 0xFFFFFFFF;
        return worst(other, page, card) > worst(own, page, card) ? other : own;
    }

    private static double worst(int ink, int page, int card) {
        return Math.min(LoxyColors.contrast(ink, page), LoxyColors.contrast(ink, card));
    }

    /** Whether the words of {@code app} can be read on its pages and cards; what the user is told when they cannot. */
    public boolean readable(String app, boolean dark) {
        final LoxyColors.Ramp r = inside(this, app, () -> LoxyColors.ramp(dark));
        return worst(r.labelPrimary | 0xFF000000, r.groupedBackground, r.cell) >= READABLE;
    }

    private static int with(int color, int alpha) {
        return color & 0x00FFFFFF | alpha << 24;
    }

    // ------------------------------------------------------------------ changes

    /**
     * Keeps this process's colours the file's. Called with every context that asks for a colour, does something once.
     * {@code changed} (may be null) is told on the main thread.
     */
    public static void watch(Context c, Runnable changed) {
        if (changed != null) sListeners.addIfAbsent(changed);
        if (sWatching || c == null) return;
        final Context app = c.getApplicationContext();
        if (app == null) return;
        synchronized (LoxyColorTheme.class) {
            if (sWatching) return;
            sWatching = true;
        }
        final Activity first = activity(c);
        if (first != null) sPages.add(new WeakReference<>(first));
        if (app instanceof Application) ((Application) app).registerActivityLifecycleCallbacks(new Pages());
        try {
            app.getContentResolver().registerContentObserver(Settings.Secure.getUriFor(CHANGED), false,
                    new ContentObserver(new Handler(Looper.getMainLooper())) {
                        @Override
                        public void onChange(boolean self) {
                            changed();
                        }
                    });
        } catch (RuntimeException e) {
            // a process without settings: it has the colours it started with
        }
    }

    public static void unwatch(Runnable changed) {
        sListeners.remove(changed);
    }

    private static void changed() {
        final LoxyColorTheme before = now();
        final LoxyColorTheme after = load();
        for (Runnable r : sListeners) r.run();
        // a colour that is another one everywhere changes the system palette, and with it Android makes every page anew
        if (!before.section(EVERYWHERE).equals(after.section(EVERYWHERE)) || before.section(app()).equals(after.section(app()))) return;
        for (WeakReference<Activity> w : new ArrayList<>(sPages)) {
            final Activity a = w.get();
            if (a != null && !a.isFinishing() && !a.isDestroyed()) a.recreate();
        }
    }

    /** What decides the colours of {@code section}, as one word. */
    private String section(String section) {
        final StringBuilder s = new StringBuilder(mWay);
        if (ONE.equals(mWay) && EVERYWHERE.equals(section)) s.append(mTint).append('/').append(mStrength);
        if (PARTS.equals(mWay)) for (String r : ROLES) s.append('/').append(mValues.get(section + "." + r));
        return s.toString();
    }

    /** One word for the colours of {@code app}: another one as soon as one of them is. */
    public String sign(String app) {
        return Integer.toHexString((section(EVERYWHERE) + section(app)).hashCode());
    }

    private static Activity activity(Context c) {
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) return (Activity) c;
            c = ((ContextWrapper) c).getBaseContext();
        }
        return null;
    }

    private static final class Pages implements Application.ActivityLifecycleCallbacks {
        @Override
        public void onActivityCreated(Activity a, Bundle b) {
            sPages.add(new WeakReference<>(a));
        }

        @Override
        public void onActivityDestroyed(Activity a) {
            sPages.removeIf(w -> w.get() == null || w.get() == a);
        }

        @Override
        public void onActivityStarted(Activity a) { }

        @Override
        public void onActivityResumed(Activity a) { }

        @Override
        public void onActivityPaused(Activity a) { }

        @Override
        public void onActivityStopped(Activity a) { }

        @Override
        public void onActivitySaveInstanceState(Activity a, Bundle b) { }
    }

    /** Writes this theme for the whole phone. False when this process may not. */
    public boolean save(ContentResolver cr) {
        final boolean done = mValues.isEmpty() ? !FILE.exists() || FILE.delete() : LoxyCam.write(FILE, text());
        if (!done) return false;
        sNow = this;
        Settings.Secure.putString(cr, CHANGED, FILE.isFile() ? FILE.lastModified() + "/" + FILE.length() + "/" + mValues.hashCode() : "0");
        return true;
    }

    private String text() {
        final StringBuilder s = new StringBuilder(2048);
        s.append("# LOXY OS · TELEFONUN RENKLERİ\n#\n")
                .append("#  Loxy UI > Görünüm > Tema oluştur bu dosyayı yazar; elle değiştirsen de olur. Dosya yoksa telefon kendi renklerindedir.\n")
                .append("#\n#  yol = kapali | tek_renk | parca\n")
                .append("#    tek_renk   her şey tek bir rengin tonlarında; guc 0..100\n")
                .append("#    parca      her parçanın kendi rengi: [her_yer] bütün uygulamalarda, [uygulamanın.adı] yalnız onda geçer\n")
                .append("#\n#  Parçalar: ").append(String.join(", ", ROLES)).append("\n");
        // the same order every time
        final Map<String, List<String>> by = new LinkedHashMap<>();
        for (String first : new String[] {"tema", "tek_renk", EVERYWHERE}) by.put(first, new ArrayList<>());
        for (Map.Entry<String, String> e : mValues.entrySet()) {
            final int dot = e.getKey().lastIndexOf('.');
            if (dot < 1) continue;
            by.computeIfAbsent(e.getKey().substring(0, dot), k -> new ArrayList<>())
                    .add(e.getKey().substring(dot + 1) + " = " + e.getValue());
        }
        for (Map.Entry<String, List<String>> e : by.entrySet()) {
            if (e.getValue().isEmpty()) continue;
            s.append("\n[").append(e.getKey()).append("]\n");
            for (String l : e.getValue()) s.append(l).append('\n');
        }
        return s.toString();
    }

    /** {@code #RRGGBB}, as the file has it. */
    public static String word(int color) {
        return String.format(java.util.Locale.ROOT, "#%06X", color & 0x00FFFFFF);
    }
}
