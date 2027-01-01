/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.common;

import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.os.StrictMode;
import android.provider.Settings;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Item 421: the one file all glass is made from. What the glass is made of, how its edge bends, its line, its light, its
 * blur and colour, and which part of the system uses which kind stand in {@code cam.conf} and nowhere else; this class is the
 * only one that reads it, and the formulas that turn its numbers into what a shader takes are here too, once.
 *
 * <ul>
 *   <li>{@code /system/etc/loxy/cam.conf}: as the phone was made;</li>
 *   <li>{@code /data/misc/loxy/cam.conf}: as the user wants it. Loxy UI writes it ({@link #put}), a hand may too; gone, the
 *       phone is as it was made.</li>
 * </ul>
 * A value is named as in the file: {@code section.name} ("parca.dock.tur"). {@code malzeme.name} is the chosen material's.
 * With {@link #KEY} before it the same name is the key of a row in Settings.
 *
 * <p>Twice in the system: written here, copied into com.android.internal.loxy by Loxy-HQ/tools/cizim/cam_sekil_uret.py
 * (the framework cannot use this library, nor the apps the framework's hidden classes).
 */
public final class LoxyCam {
    private static final String TAG = "LoxyCam";

    private static final File FACTORY = new File("/system/etc/loxy/cam.conf");
    private static final File USER = new File("/data/misc/loxy/cam.conf");
    /** The factory's file the user's was written from: after an update it says which lines are the user's own. */
    private static final File BASE = new File("/data/misc/loxy/cam.fabrika");
    /** The same file inside a program that runs where the system has none. */
    private static final String INSIDE = "/loxy/cam.conf";

    /** Before the name of a value: its key in Settings' pages. */
    public static final String KEY = "loxy_cam.";
    /** Settings.Secure: says that the user's file is another one now. The values themselves are only in the file. */
    public static final String CHANGED = "loxy_cam_degisti";

    public static final int NONE = 0;
    /** Nothing to read on it: no blur. */
    public static final int CLEAR = 1;
    /** Almost everywhere. */
    public static final int LIGHT = 2;
    /** Where words stand on it. */
    public static final int HEAVY = 3;
    private static final String[] KINDS = {"yok", "seffaf", "hafif", "yogun"};

    public static final String YES = "evet";
    public static final String NO = "hayir";
    /** A colour: the phone's own. */
    public static final String OWN = "kendi";

    /** What a glass that is read itself (numerals) stands on. */
    public static final int GROUND_NONE = 0;
    public static final int GROUND_DARK = 1;
    public static final int GROUND_LIGHT = 2;

    // ------------------------------------------------------------------ the file

    private static final String sFactoryText = factoryText();
    private static final Map<String, String> sFactory = Collections.unmodifiableMap(parse(sFactoryText, null));

    private static String factoryText() {
        final String t = text(FACTORY);
        if (t != null) return t;
        try (InputStream in = LoxyCam.class.getResourceAsStream(INSIDE)) {
            if (in != null) {
                final ByteArrayOutputStream out = new ByteArrayOutputStream(16384);
                final byte[] b = new byte[8192];
                for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
                return new String(out.toByteArray(), StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            Log.w(TAG, "own glass file", e);
        }
        Log.w(TAG, "no glass file");
        return "";
    }

    /** What stands in {@code f}, null when there is none or this process may not see it. */
    private static String text(File f) {
        final StrictMode.ThreadPolicy before = StrictMode.allowThreadDiskReads();
        try {
            return f.isFile() ? new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8) : null;
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, String.valueOf(f), e);
            return null;
        } finally {
            StrictMode.setThreadPolicy(before);
        }
    }

    /** Every value by its name; {@code notes}: what is said behind it, when somebody wants to know. */
    private static Map<String, String> parse(String text, Map<String, String> notes) {
        final Map<String, String> out = new LinkedHashMap<>(256);
        String section = "";
        int at = 0;
        while (at < text.length()) {
            int end = text.indexOf('\n', at);
            if (end < 0) end = text.length();
            final String line = text.substring(at, end).trim();
            at = end + 1;
            if (line.isEmpty() || line.charAt(0) == '#') continue;
            if (line.charAt(0) == '[') {
                final int shut = line.indexOf(']');
                if (shut > 0) section = line.substring(1, shut).trim() + ".";
                continue;
            }
            final int eq = line.indexOf('=');
            if (eq < 1) continue;
            final String name = section + line.substring(0, eq).trim();
            final String rest = line.substring(eq + 1).trim();
            final int stop = wordEnd(rest, 0);
            if (stop == 0) continue;
            out.put(name, rest.substring(0, stop));
            if (notes == null) continue;
            final int note = rest.indexOf('#', stop);
            if (note >= 0) notes.put(name, rest.substring(note + 1).trim());
        }
        return out;
    }

    private static int wordEnd(String s, int from) {
        int i = from;
        while (i < s.length() && !Character.isWhitespace(s.charAt(i))) i++;
        return i;
    }

    // ------------------------------------------------------------------ as it is now

    private static volatile LoxyCam sNow;
    /** What a finger is trying in Settings: shown by this process's glass, in no file yet. */
    private static final Map<String, String> sTrial = new HashMap<>();
    private static final CopyOnWriteArrayList<Runnable> sListeners = new CopyOnWriteArrayList<>();
    private static boolean sWatching;

    private final Map<String, String> mValues;
    private final ConcurrentHashMap<String, Glass> mGlass = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Float> mNumbers = new ConcurrentHashMap<>();
    private final String mMaterial;
    private final LoxyGlassHue mHue;
    private final Line mLine;
    private final Line mSolid;
    private final ConcurrentHashMap<String, String> mStates = new ConcurrentHashMap<>();

    private LoxyCam(Map<String, String> values) {
        mValues = values;
        final String m = values.get("cam.malzeme");
        mMaterial = m != null && values.containsKey("malzeme." + m + ".kirilma") ? m : sFactory.get("cam.malzeme");
        mHue = new LoxyGlassHue(this);
        mLine = new Line(this, null, 1f);
        mSolid = new Line(this, null, share("cizgi.dolu"));
    }

    /** The phone's glass. Free to ask at any time and on any thread. */
    public static LoxyCam now() {
        final LoxyCam c = sNow;
        return c != null ? c : load();
    }

    private static synchronized LoxyCam load() {
        final String user = text(USER);
        final Map<String, String> v = new HashMap<>(sFactory);
        if (user != null) v.putAll(parse(user, null));
        v.putAll(sTrial);
        final LoxyCam c = new LoxyCam(v);
        sNow = c;
        return c;
    }

    /** The same glass with other values (named as in the file, or as the keys of Settings' rows). */
    public LoxyCam with(Map<String, String> other) {
        if (other.isEmpty()) return this;
        final Map<String, String> v = new HashMap<>(mValues);
        final String m = other.containsKey("cam.malzeme") ? other.get("cam.malzeme") : other.get(KEY + "cam.malzeme");
        for (Map.Entry<String, String> e : other.entrySet()) {
            if (e.getValue() != null) v.put(path(e.getKey(), m != null ? m : mMaterial), e.getValue());
        }
        return new LoxyCam(v);
    }

    public LoxyCam with(String name, String value) {
        return with(Collections.singletonMap(name, value));
    }

    /**
     * Reads the file again whenever it changes, for the life of this process, and tells {@code changed} then (main thread).
     * Asking twice with the same one is the same as once.
     */
    public static void watch(Context c, Runnable changed) {
        if (changed != null) sListeners.addIfAbsent(changed);
        synchronized (LoxyCam.class) {
            if (sWatching || c == null) return;
            sWatching = true;
        }
        final Context app = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        try {
            app.getContentResolver().registerContentObserver(Settings.Secure.getUriFor(CHANGED), false,
                    new ContentObserver(new Handler(Looper.getMainLooper())) {
                        @Override
                        public void onChange(boolean self) {
                            synchronized (LoxyCam.class) {
                                sTrial.clear();
                            }
                            renewed();
                        }
                    });
        } catch (RuntimeException e) {
            // a process without settings: it sees the file as it was when it started
        }
    }

    /** {@code changed} is told no more: for what comes and goes, like a view. */
    public static void unwatch(Runnable changed) {
        sListeners.remove(changed);
    }

    private static void renewed() {
        load();
        for (Runnable r : sListeners) r.run();
    }

    /**
     * Item 337: a value a finger is moving in Settings. The glass of this process shows it at once; it is written, for
     * everybody, when the finger lets go ({@link #put}). Names of something else are ignored. Main thread.
     */
    public static void trial(String key, String value) {
        if (!isKey(key)) return;
        synchronized (LoxyCam.class) {
            if (value.equals(sTrial.put(path(key, now().mMaterial), value))) return;
        }
        renewed();
    }

    // ------------------------------------------------------------------ single values

    /** Whether a row of Settings is one of this file's. */
    public static boolean isKey(String key) {
        return key != null && key.startsWith(KEY);
    }

    /** The name in the file: {@code malzeme.kirilma} is the chosen material's, {@code malzeme.buz.kirilma}. */
    private static String path(String name, String material) {
        final String n = name.startsWith(KEY) ? name.substring(KEY.length()) : name;
        return n.startsWith("malzeme.") && n.indexOf('.', 8) < 0 ? "malzeme." + material + n.substring(7) : n;
    }

    /** A value as it is written, null when the file has none of that name. */
    public String word(String name) {
        return mValues.get(path(name, mMaterial));
    }

    /** What the phone was made with. */
    public static String factory(String name) {
        return sFactory.get(path(name, sFactory.get("cam.malzeme")));
    }

    /** {@link #word} as a row of Settings has it: a colour nobody chose is "". */
    public String row(String name) {
        final String v = word(name);
        return v == null || OWN.equals(v) || v.startsWith("#") && v.equalsIgnoreCase(factory(name)) ? "" : v;
    }

    public boolean on(String name) {
        return YES.equals(word(name));
    }

    /** A value's number; one that cannot be read is the factory's. */
    public float num(String name) {
        final String p = path(name, mMaterial);
        final Float known = mNumbers.get(p);
        if (known != null) return known;
        float v = 0f;
        try {
            v = number(mValues.get(p));
        } catch (NumberFormatException e) {
            Log.w(TAG, p + ": " + mValues.get(p));
            try {
                v = number(sFactory.get(p));
            } catch (NumberFormatException none) {
                // not in the file at all: nothing of it
            }
        }
        mNumbers.put(p, v);
        return v;
    }

    private static float number(String s) {
        if (s == null) throw new NumberFormatException("missing");
        return Float.parseFloat(s.replace(',', '.'));
    }

    /** A percentage as 0..1. */
    public float share(String name) {
        return num(name) / 100f;
    }

    public int color(String name) {
        for (String s : new String[] {word(name), sFactory.get(path(name, mMaterial))}) {
            try {
                if (s != null) return Color.parseColor(s) | 0xFF000000;
            } catch (IllegalArgumentException e) {
                // the factory's then
            }
        }
        return 0;
    }

    /** One of {@link #NONE} .. {@link #HEAVY}: what {@code name} ("zemin.panel.tur") says. */
    public int kindAt(String name) {
        final int k = kindOf(word(name));
        return k >= 0 ? k : Math.max(NONE, kindOf(sFactory.get(name)));
    }

    private static int kindOf(String word) {
        for (int i = 0; i < KINDS.length; i++) if (KINDS[i].equals(word)) return i;
        return -1;
    }

    public static String kindName(int kind) {
        return KINDS[Math.max(NONE, Math.min(HEAVY, kind))];
    }

    /** The kind the part {@code place} is made of; a part the file does not know is a light one. */
    public int kind(String place) {
        final String name = "parca." + place + ".tur";
        return mValues.containsKey(name) ? kindAt(name) : LIGHT;
    }

    /** The chosen material. */
    public String material() {
        return mMaterial;
    }

    public LoxyGlassHue hue() {
        return mHue;
    }

    /** The line of a glass that is no part of its own. */
    public Line line() {
        return mLine;
    }

    /** The line of everything that is not glass. */
    public Line solid() {
        return mSolid;
    }

    /** Whether the line on a solid part of this colour is the one for something dark. */
    public boolean dark(int ground) {
        return 0.2126f * Color.red(ground) + 0.7152f * Color.green(ground) + 0.0722f * Color.blue(ground)
                <= 255f * share("cizgi.acik_zemin");
    }

    /**
     * Changes when what is drawn once with glass in it has to be drawn anew; {@code groups}: only what begins like one of
     * these matters ("cizgi.").
     */
    public String state(String... groups) {
        final String key = String.join(" ", groups);
        String s = mStates.get(key);
        if (s == null) {
            int sum = 0;
            for (Map.Entry<String, String> e : mValues.entrySet()) {
                boolean in = groups.length == 0;
                for (String g : groups) in |= e.getKey().startsWith(g);
                if (in) sum += e.hashCode();
            }
            s = Integer.toHexString(sum);
            mStates.put(key, s);
        }
        return s;
    }

    /** Every part the file knows, in its order; {@code name}: only those that have such a line ("renkli"). */
    public static List<String> parts(String name) {
        final List<String> out = new ArrayList<>();
        for (String k : sFactory.keySet()) {
            if (k.startsWith("parca.") && k.endsWith("." + name)) out.add(k.substring(6, k.length() - name.length() - 1));
        }
        return out;
    }

    // ------------------------------------------------------------------ the line

    /** The line on an edge: how wide, how bright where light falls on it, what there is of it where none does. */
    public static final class Line {
        /** Dp; whole pixels when it is drawn ({@link #px}). */
        public final float width;
        public final float lit;
        public final float fall;
        private final float mRest;
        private final float mRestLight;

        private Line(LoxyCam c, String place, float solid) {
            width = Math.max(0f, c.of(place, "eni", "cizgi.eni"));
            lit = Math.max(0f, c.of(place, "isik", "cizgi.isik") / 100f) * solid;
            fall = Math.max(0.1f, c.of(place, "dagilim", "cizgi.dagilim"));
            mRest = Math.max(0f, c.of(place, "isiksiz", "cizgi.isiksiz") / 100f) * solid;
            // a dark line on something light is no stronger for lying on glass
            mRestLight = Math.max(0f, c.of(place, "isiksiz_acik", "cizgi.isiksiz_acik") / 100f);
        }

        /** What there is of the line without light, as {@link LoxyLine} reads it: above 0 a white one, below 0 a dark one. */
        public float rest(boolean onDark) {
            return onDark ? mRest : -mRestLight;
        }

        /** Its width in whole pixels. */
        public float px(float density) {
            return LoxyLine.width(width * density);
        }
    }

    // ------------------------------------------------------------------ the glass

    /** {@code name} of the part itself when it has one, otherwise {@code common}. */
    private float of(String place, String name, String common) {
        if (place != null) {
            final String own = "parca." + place + "." + name;
            if (mValues.containsKey(own)) return num(own);
        }
        return num(common);
    }

    /** The glass of a part ({@code place} null: of none) in one of the kinds. */
    public Glass glass(String place, int kind) {
        final int k = Math.max(CLEAR, Math.min(HEAVY, kind));
        final String key = place + "/" + k;
        Glass g = mGlass.get(key);
        if (g == null) {
            g = new Glass(this, place, k);
            mGlass.put(key, g);
        }
        return g;
    }

    /** The glass the user wants for a part. */
    public Glass glass(String place) {
        return glass(place, kind(place));
    }

    /** What a shader takes, in pixels of the screen it is drawn on. */
    public static final class Look {
        /** The bending edge: how wide, how far it moves the picture behind at most, and how steep it gets (LENS). */
        public float rim;
        public float bend;
        public float sin;
        public float cot;
        public float split;
        public float magnify;
        public float saturation;
        public float lift;
        /** What is inside: a colour and its strength (see DYE). */
        public float red;
        public float green;
        public float blue;
        public float amount;
        /**
         * How much a coloured inside is lightened or deepened by what is behind; without a colour of its own: how much of
         * its light goes into the colour behind, and how white it is over a page that is nearly white (DYE).
         */
        public float up;
        public float down;
        /** What keeps words on it readable (legible). */
        public float read;
        public float blur;
        /** The line (LoxyLine.CODE). */
        public float line;
        public float lit;
        public float rest;
        public float fall;
        /** Whether the unlit line is white. One answer for the whole glass: the line never changes its kind along an edge. */
        public boolean onDark;
    }

    public static final class Glass {
        private final LoxyCam mCam;
        public final int kind;
        /** Dp. */
        public final float rim;
        public final float bend;
        public final float blur;
        public final Line line;
        private final float mSin;
        private final float mCot;
        private final float mSplit;
        private final float mMagnify;
        private final float mLift;
        private final float mPure;
        private final float mPureDark;
        private final float mTone;
        private final float mIce;

        private Glass(LoxyCam c, String place, int kind) {
            mCam = c;
            this.kind = kind;
            final String k = KINDS[kind];
            rim = Math.max(0f, c.of(place, "kenar_eni", "malzeme.kenar_eni"));
            bend = Math.max(0f, c.of(place, "kirilma", "malzeme.kirilma"));
            blur = Math.max(0f, c.of(place, "bulaniklik", "malzeme.bulaniklik_" + k));
            // the surface is flat in the middle and turns down by this angle towards its edge, as a part of a circle does
            final double angle = Math.toRadians(Math.max(5f, Math.min(87f, c.of(place, "kenar_acisi", "malzeme.kenar_acisi"))));
            mSin = (float) Math.sin(angle);
            mCot = (float) (1.0 / Math.tan(angle));
            mSplit = Math.max(0f, c.of(place, "ayrisma", "malzeme.ayrisma") / 100f);
            mMagnify = c.of(place, "buyutme", "malzeme.buyutme") / 100f;
            mLift = c.of(place, "aydinlik", "malzeme.aydinlik") / 100f;
            mPure = c.of(place, "canlilik", "malzeme.canlilik") / 100f;
            mPureDark = c.of(place, "canlilik_koyu", "malzeme.canlilik_koyu") / 100f;
            mTone = Math.max(0f, c.of(place, "ton", "tur." + k + ".ton") / 100f);
            mIce = Math.max(0f, c.of(place, "buz", "malzeme.buz") / 100f * c.of(place, "buz_payi", "tur." + k + ".buz_payi") / 100f);
            line = new Line(c, place, 1f);
        }

        public int blurPx(float density) {
            return Math.round(blur * density);
        }

        /**
         * For a box.
         *
         * @param half half its shorter side, px
         * @param dark the theme
         * @param ground what a glass that is read itself stands on; {@link #GROUND_NONE} for every other
         * @param tint a colour of its own (its alpha: how strong), 0 = none
         * @param hue {@link LoxyGlassHue#of}
         */
        public Look box(float half, float density, boolean dark, int ground, int tint, int hue) {
            return look(Math.min(rim * density, half * mCam.share("kucuk.kenar_en_cok")), half, density, dark, ground, tint, hue);
        }

        /** For a free shape whose bending edge was fitted to it already ({@code rimPx}). */
        public Look free(float rimPx, float density, boolean dark, int ground, int tint, int hue) {
            return look(rimPx, rimPx, density, dark, ground, tint, hue);
        }

        /** The widest the bending edge of a free shape may be. */
        public float rimPx(float density) {
            return Math.max(1f, rim * density);
        }

        /** What this glass looks like over a page of one even grey: there is nothing to bend, only its tone and its ice (DYE). */
        public int over(int ground, boolean dark) {
            final Look l = look(1f, Float.MAX_VALUE, 1f, dark, GROUND_NONE, 0, LoxyGlassHue.NEUTRAL);
            final float b = (0.2126f * Color.red(ground) + 0.7152f * Color.green(ground) + 0.0722f * Color.blue(ground)) / 255f;
            final float t = Math.max(0f, Math.min(1f, (b - 0.8f) / 0.2f));
            final float a = l.amount + (1f - l.amount) * l.down * t * t * (3f - 2f * t);
            return Color.rgb(Math.round(Color.red(ground) * (1f - a) + 255f * l.red * a),
                    Math.round(Color.green(ground) * (1f - a) + 255f * l.green * a),
                    Math.round(Color.blue(ground) * (1f - a) + 255f * l.blue * a));
        }

        private Look look(float rimPx, float size, float density, boolean dark, int ground, int tint, int hue) {
            final LoxyCam c = mCam;
            final Look l = new Look();
            l.rim = rimPx;
            final float k = rim > 0f ? Math.min(1f, rimPx / (rim * density)) : 1f;
            l.bend = bend * density * Math.max(c.share("kucuk.kirilma_en_az"), k);
            l.sin = mSin;
            l.cot = mCot;
            l.split = size < c.num("kucuk.sinir") * density ? mSplit * c.share("kucuk.ayrisma") : mSplit;
            l.magnify = mMagnify;
            l.lift = mLift;
            l.blur = blur * density;

            final boolean read = ground != GROUND_NONE;
            final boolean onDark = read ? ground == GROUND_DARK : dark;
            float pure = onDark ? mPureDark : mPure;
            float tone = mTone;
            // black over dark pages, white over light ones; numerals the other way round, they are to be seen
            final boolean white = read ? ground == GROUND_DARK : !dark;
            if (read) {
                tone = Math.min(1f, tone + c.share("okunan.ton"));
                if (kind == HEAVY) pure = Math.min(pure, c.share("okunan.canlilik"));
            } else if (white) {
                tone = Math.min(1f, tone * c.share("tema.acik_ton"));
            }
            final int own = read || tint != 0 ? LoxyGlassHue.NEUTRAL : hue;
            l.saturation = c.mHue.saturation(own, pure);
            final boolean tinted = Color.alpha(tint) > 0;
            if (tinted) {
                l.red = Color.red(tint) / 255f;
                l.green = Color.green(tint) / 255f;
                l.blue = Color.blue(tint) / 255f;
                // a colour of its own has its full strength over dark pages and light ones (414, see DYE)
                final float s = Color.alpha(tint) / 255f;
                l.amount = dark ? 1f + s : -s;
            } else {
                inside(l, c.mHue.inside(own, !white), c.mHue.share(own, tone), dark, ground, own != LoxyGlassHue.NEUTRAL);
            }
            if (tinted) {
                l.up = c.share("renkli_dugme.acilma");
                l.down = c.share("renkli_dugme.koyulma");
            } else if (!read) {
                l.up = dark && (own == LoxyGlassHue.NEUTRAL || own == LoxyGlassHue.BEHIND) ? c.share("tema.koyu_renk") : 0f;
                l.down = !dark && own == LoxyGlassHue.NEUTRAL ? c.share("tema.acik_beyaz") : 0f;
            }
            l.read = kind == HEAVY && !tinted && !read
                    ? dark ? c.share("yazi.koyu_en_acik") : c.share("yazi.acik_en_koyu") - 1f : 0f;

            l.onDark = read ? ground == GROUND_DARK : tinted || dark;
            l.line = line.px(density);
            l.lit = line.lit;
            l.rest = line.rest(l.onDark);
            l.fall = line.fall;
            return l;
        }

        /** The tone and the ice, as one even colour over the whole glass: nothing in it changes from top to bottom (419). */
        private void inside(Look l, int color, float tone, boolean dark, int ground, boolean hued) {
            final LoxyCam c = mCam;
            float ice = mIce;
            if (ground == GROUND_DARK) {
                // white numerals of ice: they have to be read from their body
                ice = Math.min(c.share("okunan.koyuda_en_cok"), ice * c.share("okunan.koyuda_buz"));
            } else if (ground == GROUND_LIGHT) {
                // on a light picture ice is dark: white on white is not read
                ice = Math.min(c.share("okunan.acikta_en_cok"), ice * c.share("okunan.acikta_buz"));
            } else {
                // on a dark ground white only turns grey, and over a colour it makes it pale (414)
                if (dark) ice *= c.share("tema.koyu_buz");
                if (hued) ice *= c.share("renk.buz_payi");
            }
            ice = Math.min(1f, ice);
            final float all = 1f - (1f - tone) * (1f - ice);
            final int snow = ground == GROUND_LIGHT ? 0xFF15151C : 0xFFFFFFFF;
            if (all <= 0f) {
                l.red = l.green = l.blue = 1f;
                l.amount = 0f;
                return;
            }
            final float a = tone * (1f - ice) / all;
            final float b = ice / all;
            l.red = (Color.red(color) * a + Color.red(snow) * b) / 255f;
            l.green = (Color.green(color) * a + Color.green(snow) * b) / 255f;
            l.blue = (Color.blue(color) * a + Color.blue(snow) * b) / 255f;
            l.amount = all;
        }

        /**
         * The tone of a surface whose blur is not this glass's own and which cannot look at what is behind: a colour with
         * its alpha. The heavy kind has as much of it as words need over the opposite ground.
         */
        public int veil(boolean dark) {
            float a = Math.min(1f, dark ? mTone : mTone * mCam.share("tema.acik_ton"));
            if (kind == HEAVY) a = Math.max(a, mCam.share(dark ? "yazi.koyu_perde" : "yazi.acik_perde"));
            return Math.round(a * 255f) << 24 | (dark ? 0x000000 : 0xFFFFFF);
        }

        /** The same tone without what words need: for a surface that does without the blur. */
        public float tone() {
            return mTone;
        }
    }

    // ------------------------------------------------------------------ what may be written

    /** What the file says a value can be. */
    public static final class Range {
        public final float min;
        public final float max;
        /** A slider works with whole numbers: the value times this. */
        public final int scale;
        /** "dp", "yüzde", "derece", "kat" or empty. */
        public final String unit;
        /** The words it can be, null for a number. */
        public final String[] choices;

        private Range(float min, float max, int scale, String unit, String[] choices) {
            this.min = min;
            this.max = max;
            this.scale = scale;
            this.unit = unit;
            this.choices = choices;
        }
    }

    private static Map<String, String> sNotes;
    private static final Map<String, Range> sRanges = new HashMap<>();

    /** The limits of a value, from what is said behind it in the file; null when nothing is. */
    public static synchronized Range range(String name) {
        final String p = path(name, sFactory.get("cam.malzeme"));
        if (sRanges.containsKey(p)) return sRanges.get(p);
        if (sNotes == null) {
            sNotes = new HashMap<>();
            parse(sFactoryText, sNotes);
        }
        String note = sNotes.get(p);
        if (note == null || note.isEmpty() || !note.contains("..") && !note.contains("|") && !note.startsWith("renk")) {
            // the other materials' lines and a part's own ones are what the first line of that name is
            final String last = "." + p.substring(p.lastIndexOf('.') + 1);
            for (String k : sFactory.keySet()) {
                if (!k.endsWith(last) || sNotes.get(k) == null || !sNotes.get(k).contains("..")) continue;
                note = sNotes.get(k);
                break;
            }
        }
        final Range r = note == null ? null : said(note);
        sRanges.put(p, r);
        return r;
    }

    private static Range said(String note) {
        final int dot = note.indexOf('·');
        final String head = (dot < 0 ? note : note.substring(0, dot)).trim();
        final int dots = head.indexOf("..");
        if (dots > 0) {
            final int end = wordEnd(head, 0);
            final String top = head.substring(dots + 2, end);
            final int point = top.indexOf('.');
            int scale = 1;
            for (int i = 0; point >= 0 && i < top.length() - point - 1; i++) scale *= 10;
            try {
                return new Range(Float.parseFloat(head.substring(0, dots)), Float.parseFloat(top), scale,
                        head.substring(end).trim(), null);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        if (head.indexOf('|') < 0) return null;
        final String[] words = head.split("\\|");
        for (int i = 0; i < words.length; i++) words[i] = words[i].trim();
        return new Range(0f, words.length - 1, 1, "", words);
    }

    /** A number as the whole number a slider works with. */
    public int slider(String name) {
        final Range r = range(name);
        return Math.round(num(name) * (r == null ? 1 : r.scale));
    }

    /** What a slider's whole number is in the file. */
    public static String fromSlider(String name, float at) {
        final Range r = range(name);
        final int scale = r == null ? 1 : r.scale;
        int places = 0;
        for (int s = scale; s > 1; s /= 10) places++;
        final String sign = at < 0f ? "-" : "";
        final int all = Math.abs(Math.round(at));
        if (places == 0) return sign + all;
        final StringBuilder low = new StringBuilder(String.valueOf(all % scale));
        while (low.length() < places) low.insert(0, '0');
        return sign + all / scale + "." + low;
    }

    // ------------------------------------------------------------------ the user's file

    /** What the user has made different from the factory. */
    public static synchronized Map<String, String> own() {
        final Map<String, String> out = new LinkedHashMap<>();
        final String user = text(USER);
        if (user == null) return out;
        final String base = text(BASE);
        final Map<String, String> was = base == null ? sFactory : parse(base, null);
        for (Map.Entry<String, String> e : parse(user, null).entrySet()) {
            if (!e.getValue().equals(was.get(e.getKey()))) out.put(e.getKey(), e.getValue());
        }
        return out;
    }

    /**
     * Writes values into the user's file (null: as the phone was made) and tells every process. Only the system's own apps
     * may. False when the file could not be written.
     */
    public static boolean put(ContentResolver cr, Map<String, String> changes) {
        synchronized (LoxyCam.class) {
            final Map<String, String> mine = own();
            String material = null;
            for (Map.Entry<String, String> e : changes.entrySet()) {
                if (!"cam.malzeme".equals(path(e.getKey(), ""))) continue;
                material = e.getValue() == null ? sFactory.get("cam.malzeme") : e.getValue();
            }
            if (material == null) material = mine.containsKey("cam.malzeme") ? mine.get("cam.malzeme") : sFactory.get("cam.malzeme");
            for (Map.Entry<String, String> e : changes.entrySet()) {
                final String p = path(e.getKey(), material);
                final String v = e.getValue() == null ? null : e.getValue().trim();
                if (v == null || v.isEmpty() || v.equals(sFactory.get(p))) mine.remove(p);
                else mine.put(p, v);
            }
            if (!write(mine)) return false;
            sTrial.clear();
        }
        tell(cr);
        renewed();
        return true;
    }

    public static boolean put(ContentResolver cr, String name, String value) {
        return put(cr, Collections.singletonMap(name, value));
    }

    /** What the phone was made with again: everything, or only the values whose names begin with one of {@code groups}. */
    public static boolean reset(ContentResolver cr, String... groups) {
        final Map<String, String> back = new HashMap<>();
        for (String k : own().keySet()) {
            boolean out = groups.length == 0;
            for (String g : groups) out |= k.startsWith(g);
            if (out) back.put(k, null);
        }
        return back.isEmpty() || put(cr, back);
    }

    /** After an update of the system: the user's file is written anew from the new one, with the user's own values in it. */
    public static boolean renew(ContentResolver cr) {
        final String base = text(BASE);
        if (text(USER) == null || sFactoryText.equals(base)) return true;
        return put(cr, Collections.<String, String>emptyMap());
    }

    /** Says that the file is another one; also for a file a hand has changed. Nothing when everybody knows already. */
    public static void tell(ContentResolver cr) {
        final String now = USER.isFile() ? USER.lastModified() + "/" + USER.length() : "0";
        if (now.equals(Settings.Secure.getString(cr, CHANGED))) return;
        Settings.Secure.putString(cr, CHANGED, now);
    }

    /** Where a hand can change it: LoxyServices watches this folder. */
    public static File folder() {
        return USER.getParentFile();
    }

    private static boolean write(Map<String, String> mine) {
        if (mine.isEmpty()) {
            final boolean gone = !USER.exists() || USER.delete();
            return (!BASE.exists() || BASE.delete()) && gone;
        }
        return write(USER, merged(mine)) && write(BASE, sFactoryText);
    }

    private static boolean write(File f, String text) {
        final File fresh = new File(f.getPath() + ".yeni");
        try (FileOutputStream out = new FileOutputStream(fresh)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        } catch (IOException e) {
            Log.w(TAG, String.valueOf(fresh), e);
            return false;
        }
        // every app draws glass, so every app may read it
        fresh.setReadable(true, false);
        if (fresh.renameTo(f)) return true;
        Log.w(TAG, "not renamed: " + fresh);
        return false;
    }

    /** The factory's file, words and order and all, with these values in it. */
    private static String merged(Map<String, String> mine) {
        final Map<String, String> left = new LinkedHashMap<>(mine);
        final List<String> lines = new ArrayList<>();
        Collections.addAll(lines, sFactoryText.split("\n", -1));
        String section = "";
        // the last line of each section that has a value: what the file does not have yet goes behind it
        final Map<String, Integer> ends = new HashMap<>();
        for (int i = 0; i < lines.size(); i++) {
            final String line = lines.get(i);
            final String t = line.trim();
            if (t.isEmpty() || t.charAt(0) == '#') continue;
            if (t.charAt(0) == '[') {
                section = t.substring(1, Math.max(1, t.indexOf(']'))).trim();
                ends.put(section, i);
                continue;
            }
            final int eq = line.indexOf('=');
            if (eq < 1) continue;
            ends.put(section, i);
            final String v = left.remove(section + "." + line.substring(0, eq).trim());
            if (v == null) continue;
            int from = eq + 1;
            while (from < line.length() && line.charAt(from) == ' ') from++;
            final int to = wordEnd(line, from);
            final int note = line.indexOf('#', to);
            final StringBuilder b = new StringBuilder(line.substring(0, from)).append(v);
            if (note >= 0) {
                do b.append(' '); while (b.length() < note);
                b.append(line.substring(note));
            }
            lines.set(i, b.toString());
        }
        // from the last section up, so that the places found above stay right
        final Map<Integer, List<String>> more = new java.util.TreeMap<>(Collections.reverseOrder());
        for (Map.Entry<String, String> e : left.entrySet()) {
            final int dot = e.getKey().lastIndexOf('.');
            final Integer at = dot < 1 ? null : ends.get(e.getKey().substring(0, dot));
            // a part of the system that is gone
            if (at == null) continue;
            more.computeIfAbsent(at, k -> new ArrayList<>())
                    .add(pad(e.getKey().substring(dot + 1)) + "= " + e.getValue());
        }
        for (Map.Entry<Integer, List<String>> e : more.entrySet()) lines.addAll(e.getKey() + 1, e.getValue());
        return String.join("\n", lines);
    }

    private static String pad(String name) {
        final StringBuilder b = new StringBuilder(name);
        do b.append(' '); while (b.length() < 19);
        return b.toString();
    }
}
