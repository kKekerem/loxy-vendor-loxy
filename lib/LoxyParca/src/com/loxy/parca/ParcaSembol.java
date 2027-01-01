/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.util.SparseArray;
import android.view.View;

import com.loxy.common.LoxySpringValue;

/**
 * Loxy's saved symbol set (item 165): solid, weighted symbols drawn the way the reference system draws its own —
 * filled shapes with cut-outs where it uses ".fill" symbols (tab bars, Control Center, toolbars), strokes with round
 * caps whose weight follows the text weight next to them. The thin outline glyphs of the first gallery read like a
 * web icon font ("ikonlar … kötü HTML'e benziyor"); these are the replacement.
 *
 * <p>Every symbol is built once on a 24-unit grid as ONE filled {@link Path} (strokes are converted to outlines with
 * {@link Paint#getFillPath}, cut-outs are {@link Path.Op#DIFFERENCE}), cached per weight, and scaled to the bounds.
 * So a symbol is a single anti-aliased fill: crisp at any size, and it can be tinted, faded and animated (see
 * {@link #setCizim} for the draw-on effect) like any drawable. Not copies of any vendor's artwork: each is composed
 * here from geometric primitives to the same optical rules (about 20 units tall inside 24, centred on the visual
 * mass, 45-degree diagonals, round joins).
 */
public final class ParcaSembol extends Drawable {

    // ---- tabs and navigation
    public static final int EV = 0;
    public static final int ARA = 1;
    public static final int FOTO = 2;
    public static final int AYARLAR = 3;
    public static final int KISI = 4;
    public static final int KISI_DAIRE = 5;
    public static final int MUZIK = 6;
    public static final int SAAT = 7;
    public static final int TAKVIM = 8;
    public static final int ZARF = 9;
    public static final int MESAJ = 10;
    public static final int TELEFON = 11;
    public static final int YILDIZ = 12;
    public static final int KALP = 13;
    public static final int KLASOR = 14;
    public static final int KUTUPHANE = 15;
    // ---- Control Center
    public static final int UCAK = 16;
    public static final int WIFI = 17;
    public static final int BLUETOOTH = 18;
    public static final int ANTEN = 19;
    public static final int AIRDROP = 20;
    public static final int AY = 21;
    public static final int FENER = 22;
    public static final int ZAMANLAYICI = 23;
    public static final int HESAP = 24;
    public static final int KAMERA = 25;
    public static final int KAYIT = 26;
    public static final int DONME_KILIDI = 27;
    public static final int GUNES = 28;
    public static final int GUNES_KUCUK = 29;
    public static final int HOPARLOR_0 = 30;
    public static final int HOPARLOR_1 = 31;
    public static final int HOPARLOR_2 = 32;
    public static final int HOPARLOR_3 = 33;
    public static final int OYNAT = 34;
    public static final int DURAKLAT = 35;
    public static final int ILERI = 36;
    public static final int GERI_SAR = 37;
    public static final int ZIL = 38;
    public static final int ZIL_KAPALI = 39;
    public static final int AMPUL = 40;
    public static final int AYNA = 41;
    public static final int KILIT = 42;
    public static final int GUC = 43;
    public static final int ODAK = 44;
    public static final int ERISIM_NOKTASI = 45;
    // ---- toolbars, menus, lists
    public static final int ARTI = 46;
    public static final int EKSI = 47;
    public static final int KAPAT = 48;
    public static final int GERI = 49;
    public static final int SAG = 50;
    public static final int ASAGI = 51;
    public static final int YUKARI = 52;
    public static final int YUKARI_ASAGI = 53;
    public static final int DAHA = 54;
    public static final int PAYLAS = 55;
    public static final int COP = 56;
    public static final int YAZ = 57;
    public static final int FILTRE = 58;
    public static final int GERI_AL = 59;
    public static final int YINELE = 60;
    public static final int BILGI = 61;
    public static final int ONAY = 62;
    public static final int KALEM = 63;
    public static final int KONUM = 64;
    public static final int MIKROFON = 65;
    public static final int YER_IMI = 66;
    public static final int INDIR = 67;
    public static final int KOPYALA = 68;
    public static final int BAGLANTI = 69;
    public static final int RAPTIYE = 70;
    public static final int ARSIV = 71;
    public static final int BAYRAK = 72;
    public static final int GOZ = 73;
    public static final int UYARI = 74;
    public static final int DUNYA = 75;
    public static final int PIL = 76;
    public static final int SIMSEK = 77;
    public static final int KLAVYE = 78;
    public static final int IZGARA = 79;
    public static final int LISTE = 80;
    public static final int TARA = 81;
    public static final int ETIKET = 82;
    public static final int AYARLAR_KAYDIRICI = 83;
    public static final int YENILE = 84;
    public static final int DAHA_DAIRE = 85;
    public static final int ONAY_DAIRE = 86;
    public static final int KAPAT_DAIRE = 87;
    public static final int ARTI_DAIRE = 88;
    public static final int SOHBET_BALONLARI = 89;
    public static final int SAYI = 90;
    // weather and devices (10 Dec: the home widgets show real weather and real batteries)
    public static final int BULUT = 91;
    public static final int PARCALI_BULUT = 92;
    public static final int GECE_BULUT = 93;
    public static final int YAGMUR = 94;
    public static final int SAGANAK = 95;
    public static final int KAR = 96;
    public static final int SIS = 97;
    public static final int FIRTINA = 98;
    public static final int CISENTI = 99;
    public static final int RUZGAR = 100;
    public static final int DAMLA = 101;
    public static final int TERMOMETRE = 102;
    public static final int KULAKLIK = 103;
    public static final int SAAT_KOL = 104;
    public static final int ADIM = 105;
    public static final int NOT_KAGIT = 106;
    public static final int DIZUSTU = 107;
    public static final int GUNES_DOGUS = 108;
    public static final int GUNES_BATIS = 109;
    public static final int AY_GECE = 110;
    // ---- the second set (10 Dec, toward 300+): drawn in ParcaSembolEk
    public static final int KALKAN = 111;
    public static final int ANAHTAR = 112;
    public static final int PARMAK_IZI = 113;
    public static final int YUZ_TANIMA = 114;
    public static final int EL = 115;
    public static final int CIP = 116;
    public static final int AKILLI_TELEFON = 117;
    public static final int ALARM = 118;
    public static final int KRONOMETRE = 119;
    public static final int KUM_SAATI = 120;
    public static final int HARITA = 121;
    public static final int PUSULA = 122;
    public static final int ARABA = 123;
    public static final int CANTA = 124;
    public static final int SEPET = 125;
    public static final int KART = 126;
    public static final int CUZDAN = 127;
    public static final int HEDIYE = 128;
    public static final int KUPA = 129;
    public static final int ATES = 130;
    public static final int YAPRAK = 131;
    public static final int NABIZ = 132;
    public static final int YATAK = 133;
    public static final int FINCAN = 134;
    public static final int CATAL_BICAK = 135;
    public static final int BINA = 136;
    public static final int MEZUN = 137;
    public static final int KITAP = 138;
    public static final int GAZETE = 139;
    public static final int VIDEO = 140;
    public static final int FILM = 141;
    public static final int TELEVIZYON = 142;
    public static final int MONITOR = 143;
    public static final int TABLET = 144;
    public static final int YAZICI = 145;
    public static final int HAFIZA_KARTI = 146;
    public static final int SUNUCU = 147;
    public static final int VERITABANI = 148;
    public static final int KOD = 149;
    public static final int TERMINAL = 150;
    public static final int BOCEK = 151;
    public static final int INGILIZ_ANAHTARI = 152;
    public static final int CEKIC = 153;
    public static final int FIRCA = 154;
    public static final int PALET = 155;
    public static final int DAMLALIK = 156;
    public static final int YAZI_TIPI = 157;
    public static final int KIRP = 158;
    public static final int DONDUR = 159;
    public static final int YAKINLASTIR = 160;
    public static final int UZAKLASTIR = 161;
    public static final int KILIT_ACIK = 162;
    public static final int BAGLANTI_KOPUK = 163;
    public static final int BULUT_YUKLE = 164;
    public static final int BULUT_INDIR = 165;
    public static final int YUKLE = 166;
    public static final int SENKRON = 167;
    public static final int GECMIS = 168;
    public static final int CUBUK_GRAFIK = 169;
    public static final int PASTA_GRAFIK = 170;
    public static final int HEDEF = 171;
    public static final int FIS = 172;
    public static final int PIL_SARJ = 173;
    public static final int GOZ_KAPALI = 174;
    public static final int HOPARLOR_KAPALI = 175;
    public static final int MIKROFON_KAPALI = 176;
    public static final int YON_OKU = 177;
    public static final int KISI_EKLE = 178;
    public static final int KISILER = 179;
    public static final int CIFT_ONAY = 180;
    public static final int SEKMELER = 181;
    public static final int YUKSELIS = 182;
    public static final int YUZDE = 183;
    public static final int HESAP_MAKINESI = 184;
    public static final int OYUN_KOLU = 185;
    public static final int YAPBOZ = 186;
    public static final int SAAT_DILIMI = 187;
    public static final int GUNCELLEME = 188;
    public static final int ERISILEBILIRLIK = 189;
    public static final int DIL = 190;
    public static final int DEPOLAMA = 191;
    public static final int GIZLILIK = 192;
    public static final int BAGLI_CIHAZLAR = 193;
    public static final int NFC = 194;
    public static final int YANSITMA = 195;
    public static final int YEDEK = 196;
    public static final int SIFIRLA = 197;
    public static final int HAKKINDA = 198;
    public static final int GELISTIRICI = 199;
    public static final int AILE = 200;
    /** Dark appearance: a disc, half of it filled. */
    public static final int KOYU_GORUNUM = 201;
    // ---- drawing and arranging (the lock screen's editor)
    public static final int SILGI = 202;
    public static final int YAPISTIR = 203;
    public static final int CEVIR_YATAY = 204;
    public static final int CEVIR_DIKEY = 205;
    public static final int ONE_GETIR = 206;
    /** A field of lights, one shape of them lit. */
    public static final int MATRIS = 207;
    // ---- a computer beside the phone, and sending
    /** A computer mouse. */
    public static final int FARE = 208;
    /** Stop: what runs ends here. */
    public static final int DUR = 209;
    /** An arrow upwards: send what was written. */
    public static final int GONDER = 210;
    /** A file: a page with its corner folded over. */
    public static final int DOSYA = 211;
    /** The keyboard's shift and delete. */
    public static final int BUYUK_HARF = 212;
    public static final int HARF_SIL = 213;
    /** The four bars of a mobile network; how many are lit: {@link #seviye}. */
    public static final int SINYAL = 214;
    /** A phone that shakes: it does not ring, it vibrates. */
    public static final int TITRESIM = 215;
    /** One past the last id (for galleries that list every symbol). */
    public static final int SON = 216;

    /** Stroke weights on the 24-unit grid, matched to the text weight beside the symbol. */
    public enum Agirlik {
        INCE(1.55f), NORMAL(1.85f), ORTA(2.1f), YARI_KALIN(2.35f), KALIN(2.7f);

        public final float cizgi;

        Agirlik(float cizgi) {
            this.cizgi = cizgi;
        }
    }

    private static final SparseArray<Path> CACHE = new SparseArray<>();

    private final int mId;
    private Agirlik mAgirlik = Agirlik.ORTA;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int mColor = 0xFF000000;
    private int mAlpha = 255;
    private float mCizim = 1f;
    private float mOlcek = 1f;
    private float mDonme = 0f;
    private boolean mOptik;
    private int mBoy = -1;
    private ParcaSembolEfekti mEfekt;
    private Boolean mKoyuZorla;
    /** How far the line across the symbol has come, 0..1; below 0 = as the symbol is ({@link #cizgi}). */
    private float mCizgi = -1f;
    private LoxySpringValue mCizgiYay;
    private static final float[] CIZGI_YAY = {240f, 0.9f};
    /** Two-tone (user, 9 Dec: "çift renkli ikon"): second layer colour; 0 = one colour. */
    private int mIkinci;
    /** Hierarchical: the second layer is the tint itself at this opacity (0 = off). */
    private float mHiyerarsi;
    private final Paint mIkinciBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final SparseArray<Path[]> KATMAN = new SparseArray<>();
    /** Parts of WIFI and SINYAL that are lit, 0..{@link #SEVIYE}; -1 = the symbol has no level. */
    private int mSeviye = -1;
    private static final int SEVIYE = 4;
    /** How much the parts that are not lit still show. */
    private static final float SONUK = 0.32f;
    private static final SparseArray<Path> YANAN = new SparseArray<>();
    /** WIFI and SINYAL: the connection is being made ({@link #arar}). */
    private ParcaSembolArayis mArayis;

    public ParcaSembol(int id) {
        mId = id;
        mPaint.setStyle(Paint.Style.FILL);
    }

    /** The Turkish name of a symbol of the second set (galleries, accessibility); null for the first set. */
    public static String ad(int id) {
        return ParcaSembolEk.ad(id);
    }

    public static ParcaSembol of(int id) {
        return new ParcaSembol(id);
    }

    public static ParcaSembol of(int id, Agirlik a) {
        ParcaSembol s = new ParcaSembol(id);
        s.mAgirlik = a;
        return s;
    }

    public int id() {
        return mId;
    }

    public ParcaSembol setAgirlik(Agirlik a) {
        mAgirlik = a == null ? Agirlik.ORTA : a;
        invalidateSelf();
        return this;
    }

    /**
     * Draw-on progress 0..1 (Apple's "draw on / draw off" symbol effect): the symbol is revealed by a soft wipe from
     * its leading-top corner along its diagonal. 1 = fully drawn.
     */
    public ParcaSembol setCizim(float t) {
        mCizim = Math.max(0f, Math.min(1f, t));
        invalidateSelf();
        return this;
    }

    /** Scale around the centre (bounce / scale effects). */
    public ParcaSembol setOlcek(float s) {
        mOlcek = s;
        invalidateSelf();
        return this;
    }

    /**
     * Plays this symbol's OWN animation once (its motion and its colour layer, {@link ParcaSembolEfekti#tanim}):
     * the tick gets a thin green band rising through it, the bell swings from its top, Wi-Fi waves light up from the
     * dot... [host] is the view that draws the symbol (redrawn while the effect runs).
     */
    public ParcaSembol oynat(View host) {
        if (mEfekt == null) mEfekt = new ParcaSembolEfekti(mId, this::invalidateSelf);
        final boolean ustuCizili = mId == kapali(mId);
        final float bas = ustuCizili ? Math.max(0f, mCizgi) : mCizgi;
        mEfekt.oynat(host);
        if (kapali(mId) >= 0 && bas >= 0f) {
            if (mCizgiYay == null) {
                mCizgiYay = new LoxySpringValue(bas, CIZGI_YAY, (v, hiz, durdu) -> {
                    mCizgi = durdu ? -1f : Math.max(0f, Math.min(1f, v));
                    mEfekt.yenile();
                });
            }
            mCizgiYay.snapTo(bas);
            mCizgi = bas;
            mCizgiYay.animateTo(ustuCizili ? 1f : 0f);
        }
        return this;
    }

    /** Stops a running effect. */
    public void durdur() {
        if (mEfekt != null) mEfekt.dur();
        if (mCizgiYay != null) mCizgiYay.stop();
        mCizgi = -1f;
    }

    /**
     * A symbol that can be crossed out (the bell, the eye, the microphone) on its way between its two states: how far
     * the line across it has come, 0 = open, 1 = crossed out, below 0 = as the symbol is. {@link #oynat} takes the
     * line from here to where the symbol stands: across a crossed-out one, back off an open one.
     */
    public ParcaSembol cizgi(float t) {
        mCizgi = t < 0f ? -1f : Math.min(1f, t);
        invalidateSelf();
        return this;
    }

    /** Takes the place of its twin: it looks like the other one first, then the line is drawn, or taken back. */
    public ParcaSembol ikizinden(View host) {
        return cizgi(mId == kapali(mId) ? 0f : 1f).oynat(host);
    }

    /** The same thing open and crossed out. */
    public static boolean ikiz(int a, int b) {
        return a != b && kapali(a) >= 0 && kapali(a) == kapali(b);
    }

    /** The crossed-out one of the two twins [id] belongs to, or -1. */
    private static int kapali(int id) {
        switch (id) {
            case ZIL:
            case ZIL_KAPALI:
                return ZIL_KAPALI;
            case GOZ:
            case GOZ_KAPALI:
                return GOZ_KAPALI;
            case MIKROFON:
            case MIKROFON_KAPALI:
                return MIKROFON_KAPALI;
            default:
                return -1;
        }
    }

    private static int acik(int kapali) {
        return kapali == ZIL_KAPALI ? ZIL : kapali == GOZ_KAPALI ? GOZ : MIKROFON;
    }

    /**
     * An open symbol with the line across it, [t] of its way from the top left to the bottom right; beside the line the
     * symbol is cut away, so that the line reads on its own ink.
     */
    static Path ustuCizili(int kapali, float w, float t) {
        final Path p = build(acik(kapali), w);
        if (t <= 0.01f) return p;
        final boolean zil = kapali == ZIL_KAPALI;
        final float x0 = zil ? 3.6f : 4.2f;
        final float x1 = x0 + ((zil ? 20.4f : 19.8f) - x0) * t;
        final float dy = zil ? -0.4f : 0f;
        final float ote = zil ? 0.6f : 0.8f;
        final Path bosluk = line(x0 - ote, x0 - ote + dy, x1 + ote, x1 + ote + dy, w * (zil ? 2.4f : 2.6f));
        return union(minus(p, bosluk), line(x0, x0 + dy, x1, x1 + dy, w));
    }

    /** Which colour of each system pair the effect uses; null = guessed from the tint (light tint = dark theme). */
    public ParcaSembol setKoyu(Boolean koyu) {
        mKoyuZorla = koyu;
        return this;
    }

    /** Rotation in degrees around the centre (rotate / wiggle effects). */
    public ParcaSembol setDonme(float derece) {
        mDonme = derece;
        invalidateSelf();
        return this;
    }

    /**
     * Two colours (Apple's palette rendering): the symbol's inner areas and its secondary strokes (Wi-Fi's outer
     * waves, the speaker's waves, the battery's shell...) are drawn in [renk], the main strokes in the tint.
     * 0 = one colour.
     */
    public ParcaSembol setIkinciRenk(int renk) {
        mIkinci = renk;
        mHiyerarsi = 0f;
        invalidateSelf();
        return this;
    }

    /**
     * Hierarchical (Apple's hierarchical rendering): the second layer is the tint itself at [oran] opacity
     * (0.3..0.5 looks right). 0 = one colour.
     */
    public ParcaSembol setHiyerarsik(float oran) {
        mHiyerarsi = Math.max(0f, Math.min(1f, oran));
        if (mHiyerarsi > 0f) mIkinci = 0;
        invalidateSelf();
        return this;
    }

    /**
     * Same size for the eye (item 365.2): a flat battery, a narrow padlock and a round sun drawn on the same grid look
     * like three sizes. With this the ink of every symbol takes the same room and stands in the middle of the bounds.
     * For symbols that stand beside each other (rows, tiles, round buttons), not for chevrons and other small marks.
     */
    public ParcaSembol optik() {
        mOptik = true;
        invalidateSelf();
        return this;
    }

    /** WIFI and SINYAL: how strong the network is, 0..1; the parts above it stay faint. Below 0: no level. */
    public ParcaSembol seviye(float guc) {
        mSeviye = guc < 0f ? -1 : guc <= 0f ? 0 : Math.max(1, Math.round(Math.min(1f, guc) * SEVIYE));
        if (mArayis != null) mArayis.seviye(yanik());
        invalidateSelf();
        return this;
    }

    /**
     * WIFI and SINYAL: [evet] = the connection is being made, the parts light up one after the other until it is there.
     * With reduced motion the symbol stays still. [host] is the view that draws the symbol.
     */
    public ParcaSembol arar(boolean evet, View host) {
        if (mId != WIFI && mId != SINYAL) return this;
        if (evet && !ParcaYay.hareketAzalt(host.getContext())) {
            if (mArayis == null) mArayis = new ParcaSembolArayis(SEVIYE, yanik(), SONUK, this::invalidateSelf);
            mArayis.basla(host);
        } else if (mArayis != null) {
            mArayis.bitir(yanik());
        }
        return this;
    }

    private int yanik() {
        return mSeviye < 0 ? SEVIYE : mSeviye;
    }

    /** Part [i] of a symbol with a level alone (cached). */
    private static synchronized Path kat(int id, Agirlik a, int i) {
        if (i == 0) return yanan(id, a, 1);
        int key = -1 - ((id * 8 + a.ordinal()) * 8 + i);
        Path p = YANAN.get(key);
        if (p == null) {
            p = new Path(i + 1 >= SEVIYE ? path(id, a) : yanan(id, a, i + 1));
            p.op(yanan(id, a, i), Path.Op.DIFFERENCE);
            YANAN.put(key, p);
        }
        return p;
    }

    /** The lit part of a symbol with a level (cached). */
    private static synchronized Path yanan(int id, Agirlik a, int n) {
        int key = (id * 8 + a.ordinal()) * 8 + n;
        Path p = YANAN.get(key);
        if (p != null) return p;
        Path bolge = new Path();
        if (id == WIFI) {
            // between the rings around the dot
            float[] r = {2.3f, 6.6f, 11f};
            bolge.addCircle(12f, 19f, r[n - 1], Path.Direction.CW);
        } else {
            bolge.addRect(0f, 0f, ParcaSembolEk.sinyalSonu(n - 1), 24f, Path.Direction.CW);
        }
        p = new Path(path(id, a));
        p.op(bolge, Path.Op.INTERSECT);
        YANAN.put(key, p);
        return p;
    }

    /** Its own size in px, for a view that asks its picture how large it is (a row of a settings page). */
    public ParcaSembol boy(int px) {
        mBoy = px;
        return this;
    }

    private static final SparseArray<float[]> OPTIK = new SparseArray<>();
    /** Units of the 24-unit grid the ink of an evened symbol takes. */
    private static final float OPTIK_BOY = 20f;

    /** {scale, centre x, centre y} of a symbol's ink. */
    private static synchronized float[] optik(int id, Agirlik a) {
        int key = id * 8 + a.ordinal();
        float[] o = OPTIK.get(key);
        if (o != null) return o;
        RectF r = new RectF();
        path(id, a).computeBounds(r, true);
        // between the longer side and the side of a square with the same area
        float boy = (Math.max(r.width(), r.height()) + (float) Math.sqrt(r.width() * r.height())) / 2f;
        float k = boy < 1f ? 1f : Math.max(0.86f, Math.min(1.22f, OPTIK_BOY / boy));
        // a triangle that points to the side stands on its weight, not on its box
        boolean kutleli = id == OYNAT || id == ILERI || id == GERI_SAR;
        o = new float[] {k, kutleli ? 12f : r.centerX(), kutleli ? 12f : r.centerY()};
        OPTIK.put(key, o);
        return o;
    }

    public boolean ikiRenkli() {
        return mHiyerarsi > 0f || mIkinci != 0;
    }

    @Override
    public void setTint(int tintColor) {
        mColor = tintColor;
        invalidateSelf();
    }

    @Override
    public void draw(Canvas c) {
        if (getBounds().isEmpty() || mCizim <= 0f) return;
        float s = Math.min(getBounds().width(), getBounds().height()) / 24f;
        int save = c.save();
        c.translate(getBounds().exactCenterX(), getBounds().exactCenterY());
        if (mDonme != 0f) c.rotate(mDonme);
        if (mOptik) {
            float[] o = optik(mId, mAgirlik);
            s *= o[0];
            c.scale(s * mOlcek, s * mOlcek);
            c.translate(-o[1], -o[2]);
        } else {
            c.scale(s * mOlcek, s * mOlcek);
            c.translate(-12f, -12f);
        }
        if (mEfekt != null && mEfekt.calisiyor()) mEfekt.donustur(c);
        int a = Math.round(((mColor >>> 24) / 255f) * mAlpha);
        mPaint.setColor((mColor & 0x00FFFFFF) | (a << 24));
        if (mCizim < 1f) {
            // wipe along the diagonal, 2 units soft
            float d = -4f + 32f * mCizim;
            c.clipRect(-2f, -2f, Math.min(26f, d + 2f), Math.min(26f, d + 2f));
        }
        final boolean yarim = mCizgi >= 0f && kapali(mId) >= 0;
        Path p = yarim ? ustuCizili(kapali(mId), mAgirlik.cizgi, mCizgi) : path(mId, mAgirlik);
        int ikinci = 0;
        if (mHiyerarsi > 0f) {
            ikinci = (mColor & 0x00FFFFFF) | (Math.round(a * mHiyerarsi) << 24);
        } else if (mIkinci != 0) {
            ikinci = (mIkinci & 0x00FFFFFF) | (Math.round(((mIkinci >>> 24) / 255f) * mAlpha) << 24);
        }
        if (mArayis != null) {
            mArayis.canli();
            for (int i = 0; i < SEVIYE; i++) {
                mPaint.setAlpha(Math.round(a * mArayis.kat(i)));
                c.drawPath(kat(mId, mAgirlik, i), mPaint);
            }
            mPaint.setAlpha(a);
        } else if (mSeviye >= 0 && mSeviye < SEVIYE && (mId == WIFI || mId == SINYAL)) {
            mPaint.setAlpha(Math.round(a * SONUK));
            c.drawPath(p, mPaint);
            mPaint.setAlpha(a);
            if (mSeviye > 0) c.drawPath(yanan(mId, mAgirlik, mSeviye), mPaint);
        } else if (ikinci != 0 && !yarim) {
            Path[] k = katmanlar(mId, mAgirlik);
            mIkinciBoya.setColor(ikinci);
            mIkinciBoya.setColorFilter(mPaint.getColorFilter());
            c.drawPath(k[1], mIkinciBoya);
            c.drawPath(k[0], mPaint);
        } else {
            c.drawPath(p, mPaint);
        }
        if (mEfekt != null && mEfekt.calisiyor()) {
            boolean koyu = mKoyuZorla != null ? mKoyuZorla
                    : com.loxy.common.LoxyColors.luminance(mColor | 0xFF000000) > 0.4;
            mEfekt.renkCiz(c, p, koyu, a);
        }
        c.restoreToCount(save);
    }

    @Override
    public void setAlpha(int alpha) {
        mAlpha = alpha;
        invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter cf) {
        mPaint.setColorFilter(cf);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    @Override
    public int getIntrinsicWidth() {
        return mBoy;
    }

    @Override
    public int getIntrinsicHeight() {
        return mBoy;
    }

    /** The symbol's filled outline on the 24-unit grid (cached). */
    public static synchronized Path path(int id, Agirlik a) {
        int key = id * 8 + a.ordinal();
        Path p = CACHE.get(key);
        if (p == null) {
            p = build(id, a.cizgi);
            CACHE.put(key, p);
        }
        return p;
    }

    /**
     * The two layers of a symbol for two-tone drawing: [0] the main strokes, [1] the second layer = the areas the
     * strokes enclose (filled silhouette minus the strokes) plus the strokes that are secondary for this symbol.
     * Computed once from the outline, so every symbol gets its second tone without hand-drawn layers.
     */
    public static synchronized Path[] katmanlar(int id, Agirlik a) {
        int key = id * 8 + a.ordinal();
        Path[] k = KATMAN.get(key);
        if (k != null) return k;
        Path p = path(id, a);
        Path birincil = new Path(p);
        Path ikincil = new Path();
        if (!dolgusuz(id)) {
            ikincil = siluet(p);
            ikincil.op(p, Path.Op.DIFFERENCE);
        }
        Path bolge = ikinciBolge(id);
        if (bolge != null) {
            Path tasinan = new Path(p);
            tasinan.op(bolge, Path.Op.INTERSECT);
            birincil.op(bolge, Path.Op.DIFFERENCE);
            ikincil.op(tasinan, Path.Op.UNION);
        }
        k = new Path[] {birincil, ikincil};
        KATMAN.put(key, k);
        return k;
    }

    /** The outline with every hole filled: each contour filled on its own, all joined. */
    private static Path siluet(Path p) {
        Path out = new Path();
        PathMeasure pm = new PathMeasure(p, true);
        do {
            float len = pm.getLength();
            if (len < 0.5f) continue;
            Path k = new Path();
            pm.getSegment(0f, len, k, true);
            k.close();
            k.setFillType(Path.FillType.WINDING);
            out.op(k, Path.Op.UNION);
        } while (pm.nextContour());
        return out;
    }

    /** Symbols whose second tone is only their secondary strokes (no inner fill). */
    private static boolean dolgusuz(int id) {
        switch (id) {
            case WIFI: case ANTEN: case PIL: case HOPARLOR_0: case HOPARLOR_1: case HOPARLOR_2: case HOPARLOR_3:
            case GUNES: case GUNES_KUCUK: case AIRDROP: case SIMSEK: case ARTI: case EKSI: case KAPAT:
            case GERI: case SAG: case ASAGI: case YUKARI: case YUKARI_ASAGI: case ONAY:
                return true;
            default:
                return false;
        }
    }

    /** Where a symbol's secondary strokes are (24-unit grid); null = none. */
    private static Path ikinciBolge(int id) {
        Path tam = new Path();
        tam.addRect(-4f, -4f, 28f, 28f, Path.Direction.CW);
        Path d = new Path();
        switch (id) {
            case WIFI:
                d.addCircle(12f, 19f, 6.6f, Path.Direction.CW);
                tam.op(d, Path.Op.DIFFERENCE);
                return tam;
            case ANTEN:
                d.addCircle(12f, 10.2f, 7.0f, Path.Direction.CW);
                tam.op(d, Path.Op.DIFFERENCE);
                return tam;
            case PIL:
                d.addRect(4.0f, 9.0f, 17.8f, 15.0f, Path.Direction.CW);
                tam.op(d, Path.Op.DIFFERENCE);
                return tam;
            case HOPARLOR_1:
            case HOPARLOR_2:
            case HOPARLOR_3: {
                int waves = id - HOPARLOR_0;
                float sx = waves == 1 ? 1.6f : (waves == 2 ? 0f : -1.4f);
                d.addRect(13.0f + sx, -4f, 28f, 28f, Path.Direction.CW);
                return d;
            }
            case GUNES:
            case GUNES_KUCUK:
                d.addCircle(12f, 12f, 6.2f, Path.Direction.CW);
                tam.op(d, Path.Op.DIFFERENCE);
                return tam;
            case AIRDROP:
                d.addCircle(12f, 12f, 5.4f, Path.Direction.CW);
                tam.op(d, Path.Op.DIFFERENCE);
                return tam;
            default:
                return null;
        }
    }

    // ------------------------------------------------------------------ geometry helpers (24-unit grid)

    static Path stroke(Path src, float w) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(w);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        Path out = new Path();
        p.getFillPath(src, out);
        return out;
    }

    static Path line(float x0, float y0, float x1, float y1, float w) {
        Path p = new Path();
        p.moveTo(x0, y0);
        p.lineTo(x1, y1);
        return stroke(p, w);
    }

    static Path poly(float w, boolean close, float... xy) {
        Path p = new Path();
        p.moveTo(xy[0], xy[1]);
        for (int i = 2; i < xy.length; i += 2) p.lineTo(xy[i], xy[i + 1]);
        if (close) p.close();
        return stroke(p, w);
    }

    /** A filled polygon whose corners are rounded by [r] (a filled shape plus a stroke of width 2r). */
    static Path roundPoly(float r, float... xy) {
        Path p = new Path();
        p.moveTo(xy[0], xy[1]);
        for (int i = 2; i < xy.length; i += 2) p.lineTo(xy[i], xy[i + 1]);
        p.close();
        Path s = stroke(p, 2f * r);
        s.op(p, Path.Op.UNION);
        return s;
    }

    /**
     * The cloud of the weather symbols: one flat-bottomed body with two domes, on the 24 grid, moved by
     * ([dx], [dy]) and scaled by [k] about the grid's bottom-right corner (so a smaller cloud leaves room top-left
     * for the sun or the moon).
     */
    static Path bulut(float dx, float dy, float k) {
        Path b = union(rr(3.0f, 11.8f, 21.0f, 19.2f, 3.7f), circle(8.4f, 12.8f, 4.7f), circle(14.2f, 10.6f, 6.2f));
        Path out = new Path();
        Matrix m = new Matrix();
        m.setScale(k, k, 22.0f, 20.0f);
        m.postTranslate(dx, dy);
        b.transform(m, out);
        return out;
    }

    /** A small six-armed snowflake at ([cx], [cy]). */
    static Path kar(float cx, float cy, float r, float w) {
        Path p = new Path();
        for (int i = 0; i < 3; i++) {
            double a = Math.PI / 3 * i + Math.PI / 2;
            float dx = (float) Math.cos(a) * r;
            float dy = (float) Math.sin(a) * r;
            p.op(line(cx - dx, cy - dy, cx + dx, cy + dy, w * 0.62f), Path.Op.UNION);
        }
        return p;
    }

    /** A four-pointed sparkle (night sky). */
    static Path yildiz(float cx, float cy, float r) {
        Path p = new Path();
        p.moveTo(cx, cy - r);
        p.quadTo(cx, cy, cx + r, cy);
        p.quadTo(cx, cy, cx, cy + r);
        p.quadTo(cx, cy, cx - r, cy);
        p.quadTo(cx, cy, cx, cy - r);
        p.close();
        return p;
    }

    /** A footprint: sole and heel, turned by [aci] degrees about ([cx], [cy]). */
    static Path ayak(float cx, float cy, float aci) {
        Path p = new Path();
        p.addOval(new RectF(cx - 2.6f, cy - 5.4f, cx + 2.6f, cy + 1.6f), Path.Direction.CW);
        p.addOval(new RectF(cx - 2.0f, cy + 2.4f, cx + 2.0f, cy + 6.0f), Path.Direction.CW);
        Path out = new Path();
        Matrix m = new Matrix();
        m.setRotate(aci, cx, cy);
        p.transform(m, out);
        return out;
    }

    /** [p] scaled by [k] about ([px], [py]). */
    static Path olcekle(Path p, float k, float px, float py) {
        Path out = new Path();
        Matrix m = new Matrix();
        m.setScale(k, k, px, py);
        p.transform(m, out);
        return out;
    }

    static Path circle(float cx, float cy, float r) {
        Path p = new Path();
        p.addCircle(cx, cy, r, Path.Direction.CW);
        return p;
    }

    static Path ring(float cx, float cy, float r, float w) {
        return stroke(circle(cx, cy, r), w);
    }

    static Path oval(float l, float t, float r, float b) {
        Path p = new Path();
        p.addOval(new RectF(l, t, r, b), Path.Direction.CW);
        return p;
    }

    static Path rr(float l, float t, float r, float b, float rad) {
        Path p = new Path();
        p.addRoundRect(new RectF(l, t, r, b), rad, rad, Path.Direction.CW);
        return p;
    }

    static Path arc(float cx, float cy, float r, float start, float sweep, float w) {
        Path p = new Path();
        p.addArc(new RectF(cx - r, cy - r, cx + r, cy + r), start, sweep);
        return stroke(p, w);
    }

    static Path union(Path... ps) {
        Path out = new Path(ps[0]);
        for (int i = 1; i < ps.length; i++) out.op(ps[i], Path.Op.UNION);
        return out;
    }

    static Path minus(Path a, Path... cuts) {
        Path out = new Path(a);
        for (Path c : cuts) out.op(c, Path.Op.DIFFERENCE);
        return out;
    }

    static Path inter(Path a, Path b) {
        Path out = new Path(a);
        out.op(b, Path.Op.INTERSECT);
        return out;
    }

    static Path rotated(Path p, float deg, float cx, float cy) {
        Path out = new Path(p);
        Matrix m = new Matrix();
        m.setRotate(deg, cx, cy);
        out.transform(m);
        return out;
    }

    static Path mirroredX(Path p) {
        Path out = new Path(p);
        Matrix m = new Matrix();
        m.setScale(-1f, 1f, 12f, 12f);
        out.transform(m);
        return out;
    }

    static Path moved(Path p, float dx, float dy) {
        Path out = new Path(p);
        out.offset(dx, dy);
        return out;
    }

    // ------------------------------------------------------------------ the symbols

    private static Path build(int id, float w) {
        switch (id) {
            case EV: {
                Path body = union(rr(5.4f, 9.6f, 18.6f, 20.6f, 2.4f),
                        roundPoly(0.9f, 5.4f, 11.4f, 12f, 5.6f, 18.6f, 11.4f));
                Path roof = poly(w * 1.2f, false, 3.0f, 11.6f, 12f, 3.6f, 21.0f, 11.6f);
                Path door = rr(10.1f, 14.4f, 13.9f, 21.4f, 1.3f);
                return minus(union(body, roof), door);
            }
            case ARA: {
                Path lens = ring(10.3f, 10.3f, 6.3f, w * 1.15f);
                Path handle = line(15.0f, 15.0f, 20.2f, 20.2f, w * 1.4f);
                return union(lens, handle);
            }
            case FOTO: {
                Path card = rr(2.6f, 4.6f, 21.4f, 19.4f, 3.2f);
                Path hills = roundPoly(0.5f, 5.2f, 17.0f, 9.7f, 11.2f, 12.9f, 14.8f, 14.9f, 12.6f, 18.8f, 17.0f);
                Path sun = circle(15.8f, 8.6f, 1.75f);
                return minus(card, hills, sun);
            }
            case AYARLAR: {
                Path gear = circle(12f, 12f, 7.3f);
                Path tooth = rr(10.15f, 2.2f, 13.85f, 6.4f, 1.2f);
                for (int i = 0; i < 8; i++) gear.op(rotated(tooth, 45f * i, 12f, 12f), Path.Op.UNION);
                return minus(gear, circle(12f, 12f, 3.1f));
            }
            case KISI: {
                Path head = circle(12f, 7.4f, 4.0f);
                Path body = new Path();
                body.moveTo(4.2f, 19.0f);
                body.cubicTo(4.2f, 15.4f, 7.6f, 13.2f, 12f, 13.2f);
                body.cubicTo(16.4f, 13.2f, 19.8f, 15.4f, 19.8f, 19.0f);
                body.cubicTo(19.8f, 20.1f, 19.1f, 20.8f, 18.0f, 20.8f);
                body.lineTo(6.0f, 20.8f);
                body.cubicTo(4.9f, 20.8f, 4.2f, 20.1f, 4.2f, 19.0f);
                body.close();
                return union(head, body);
            }
            case KISI_DAIRE: {
                Path disc = circle(12f, 12f, 9.8f);
                Path head = circle(12f, 9.3f, 3.5f);
                Path body = inter(oval(5.4f, 14.3f, 18.6f, 25.5f), circle(12f, 12f, 8.3f));
                return minus(disc, head, body);
            }
            case MUZIK: {
                Path head = rotated(oval(4.6f, 15.2f, 11.4f, 20.0f), -20f, 8f, 17.6f);
                Path stem = rr(9.6f, 3.4f, 11.6f, 17.6f, 0.6f);
                Path flag = new Path();
                flag.moveTo(10.6f, 3.4f);
                flag.cubicTo(13.4f, 3.6f, 18.4f, 5.0f, 18.4f, 8.6f);
                flag.lineTo(18.4f, 9.8f);
                flag.cubicTo(16.6f, 8.0f, 13.6f, 7.4f, 10.6f, 7.6f);
                flag.close();
                return union(head, stem, flag);
            }
            case SAAT: {
                Path disc = circle(12f, 12f, 9.6f);
                Path hands = poly(w * 0.95f, false, 12f, 6.4f, 12f, 12.4f, 15.8f, 14.6f);
                return minus(disc, hands);
            }
            case TAKVIM: {
                Path frame = stroke(rr(3.6f, 4.6f, 20.4f, 20.6f, 3.0f), w);
                Path band = rr(3.6f, 4.6f, 20.4f, 9.2f, 3.0f);
                band.op(rr(3.6f, 7.0f, 20.4f, 9.2f, 0f), Path.Op.UNION);
                Path rings = union(line(8.2f, 2.6f, 8.2f, 5.6f, w), line(15.8f, 2.6f, 15.8f, 5.6f, w));
                Path dots = new Path();
                for (int r = 0; r < 2; r++) {
                    for (int col = 0; col < 3; col++) {
                        dots.addCircle(8.0f + col * 4.0f, 12.8f + r * 3.8f, 1.15f, Path.Direction.CW);
                    }
                }
                return union(frame, band, rings, dots);
            }
            case ZARF: {
                Path body = rr(2.6f, 5.0f, 21.4f, 19.0f, 2.8f);
                Path flap = poly(w * 0.9f, false, 3.2f, 6.6f, 12f, 13.2f, 20.8f, 6.6f);
                return minus(body, flap);
            }
            case MESAJ: {
                Path bubble = oval(2.6f, 3.6f, 21.4f, 18.4f);
                Path tail = new Path();
                tail.moveTo(5.2f, 15.0f);
                tail.cubicTo(5.0f, 17.6f, 4.0f, 19.4f, 2.8f, 20.6f);
                tail.cubicTo(5.6f, 20.6f, 8.0f, 19.4f, 9.4f, 17.6f);
                tail.close();
                return union(bubble, tail);
            }
            case TELEFON: {
                Path h = new Path();
                h.moveTo(6.6f, 2.9f);
                h.cubicTo(7.6f, 2.5f, 8.6f, 3.0f, 9.0f, 3.9f);
                h.lineTo(10.5f, 7.4f);
                h.cubicTo(10.9f, 8.3f, 10.6f, 9.3f, 9.8f, 9.9f);
                h.lineTo(8.6f, 10.8f);
                h.cubicTo(9.6f, 13.0f, 11.0f, 14.4f, 13.2f, 15.4f);
                h.lineTo(14.1f, 14.2f);
                h.cubicTo(14.7f, 13.4f, 15.7f, 13.1f, 16.6f, 13.5f);
                h.lineTo(20.1f, 15.0f);
                h.cubicTo(21.0f, 15.4f, 21.5f, 16.4f, 21.1f, 17.4f);
                h.lineTo(20.4f, 19.3f);
                h.cubicTo(19.9f, 20.6f, 18.6f, 21.4f, 17.2f, 21.2f);
                h.cubicTo(9.6f, 20.2f, 3.8f, 14.4f, 2.8f, 6.8f);
                h.cubicTo(2.6f, 5.4f, 3.4f, 4.1f, 4.7f, 3.6f);
                h.close();
                return h;
            }
            case YILDIZ: {
                float[] pts = new float[20];
                for (int i = 0; i < 10; i++) {
                    double ang = Math.toRadians(-90 + 36 * i);
                    float r = i % 2 == 0 ? 9.6f : 4.1f;
                    pts[2 * i] = 12f + (float) Math.cos(ang) * r;
                    pts[2 * i + 1] = 12.8f + (float) Math.sin(ang) * r;
                }
                return roundPoly(0.9f, pts);
            }
            case KALP: {
                Path h = new Path();
                h.moveTo(12f, 20.4f);
                h.cubicTo(6.2f, 16.6f, 2.6f, 13.2f, 2.6f, 8.8f);
                h.cubicTo(2.6f, 5.8f, 4.8f, 3.8f, 7.5f, 3.8f);
                h.cubicTo(9.5f, 3.8f, 11.1f, 4.9f, 12f, 6.6f);
                h.cubicTo(12.9f, 4.9f, 14.5f, 3.8f, 16.5f, 3.8f);
                h.cubicTo(19.2f, 3.8f, 21.4f, 5.8f, 21.4f, 8.8f);
                h.cubicTo(21.4f, 13.2f, 17.8f, 16.6f, 12f, 20.4f);
                h.close();
                return h;
            }
            case KLASOR: {
                Path tab = rr(2.6f, 4.4f, 10.6f, 9.0f, 2.0f);
                Path body = rr(2.6f, 6.8f, 21.4f, 19.6f, 2.6f);
                return union(tab, body);
            }
            case KUTUPHANE: {
                Path back = stroke(rr(5.6f, 2.8f, 18.4f, 5.4f, 1.3f), w * 0.8f);
                Path mid = stroke(rr(4.0f, 6.4f, 20.0f, 9.0f, 1.3f), w * 0.8f);
                Path front = rr(2.6f, 10.2f, 21.4f, 21.0f, 2.6f);
                return union(inter(back, rr(0, 0, 24, 4.6f, 0)), inter(mid, rr(0, 0, 24, 8.2f, 0)), front);
            }
            case UCAK: {
                Path pl = new Path();
                pl.moveTo(21.4f, 12f);
                pl.cubicTo(21.4f, 13.1f, 19.8f, 13.5f, 18.4f, 13.5f);
                pl.lineTo(14.3f, 13.5f);
                pl.lineTo(9.6f, 21.0f);
                pl.lineTo(7.6f, 21.0f);
                pl.lineTo(10.0f, 13.5f);
                pl.lineTo(5.6f, 13.5f);
                pl.lineTo(4.0f, 16.0f);
                pl.lineTo(2.6f, 16.0f);
                pl.lineTo(3.6f, 12f);
                pl.lineTo(2.6f, 8.0f);
                pl.lineTo(4.0f, 8.0f);
                pl.lineTo(5.6f, 10.5f);
                pl.lineTo(10.0f, 10.5f);
                pl.lineTo(7.6f, 3.0f);
                pl.lineTo(9.6f, 3.0f);
                pl.lineTo(14.3f, 10.5f);
                pl.lineTo(18.4f, 10.5f);
                pl.cubicTo(19.8f, 10.5f, 21.4f, 10.9f, 21.4f, 12f);
                pl.close();
                Path round = stroke(pl, 0.9f);
                round.op(pl, Path.Op.UNION);
                return round;
            }
            case WIFI: {
                float cx = 12f;
                float cy = 19.0f;
                float bw = w * 1.3f;
                Path a1 = arc(cx, cy, 13.2f, -135f, 90f, bw);
                Path a2 = arc(cx, cy, 8.8f, -135f, 90f, bw);
                Path a3 = arc(cx, cy, 4.4f, -135f, 90f, bw);
                Path dot = circle(cx, cy, 1.9f);
                return union(a1, a2, a3, dot);
            }
            case BLUETOOTH:
                return poly(w * 1.05f, false, 6.6f, 7.4f, 16.8f, 15.6f, 12f, 20.2f, 12f, 3.8f, 16.8f, 8.4f, 6.6f, 16.6f);
            case ANTEN: {
                Path stem = line(12f, 12.4f, 12f, 21.0f, w * 1.1f);
                Path dot = circle(12f, 10.2f, 2.1f);
                Path l1 = arc(12f, 10.2f, 5.0f, 135f, 90f, w);
                Path l2 = arc(12f, 10.2f, 8.8f, 140f, 80f, w);
                Path r1 = arc(12f, 10.2f, 5.0f, -45f, 90f, w);
                Path r2 = arc(12f, 10.2f, 8.8f, -40f, 80f, w);
                return union(stem, dot, l1, l2, r1, r2);
            }
            case AIRDROP: {
                Path dot = circle(12f, 12.4f, 2.0f);
                Path a1 = arc(12f, 12.4f, 5.4f, 135f, 270f, w);
                Path a2 = arc(12f, 12.4f, 9.2f, 130f, 280f, w);
                return union(dot, a1, a2);
            }
            case AY:
                return minus(circle(11.6f, 12.4f, 9.0f), circle(17.0f, 7.4f, 7.6f));
            case FENER: {
                Path f = new Path();
                f.moveTo(7.0f, 2.8f);
                f.lineTo(17.0f, 2.8f);
                f.lineTo(17.0f, 6.8f);
                f.lineTo(14.8f, 10.4f);
                f.lineTo(14.8f, 19.6f);
                f.cubicTo(14.8f, 20.7f, 13.9f, 21.4f, 12.9f, 21.4f);
                f.lineTo(11.1f, 21.4f);
                f.cubicTo(10.1f, 21.4f, 9.2f, 20.7f, 9.2f, 19.6f);
                f.lineTo(9.2f, 10.4f);
                f.lineTo(7.0f, 6.8f);
                f.close();
                Path round = stroke(f, 0.8f);
                round.op(f, Path.Op.UNION);
                Path band = rr(6.0f, 6.0f, 18.0f, 6.9f, 0f);
                return minus(round, band, circle(12f, 14.2f, 1.45f));
            }
            case ZAMANLAYICI: {
                Path face = ring(12f, 13.2f, 8.0f, w);
                Path hand = line(12f, 13.2f, 12f, 8.6f, w);
                Path crown = line(10.0f, 2.8f, 14.0f, 2.8f, w);
                Path stem = line(12f, 2.8f, 12f, 5.0f, w);
                Path dot = circle(12f, 13.2f, 1.6f);
                return union(face, hand, crown, stem, dot);
            }
            case HESAP: {
                Path body = rr(5.0f, 2.4f, 19.0f, 21.6f, 3.4f);
                Path screen = rr(7.3f, 4.7f, 16.7f, 8.5f, 1.2f);
                Path keys = new Path();
                for (int r = 0; r < 3; r++) {
                    for (int col = 0; col < 3; col++) {
                        keys.addCircle(8.6f + col * 3.4f, 11.9f + r * 3.25f, 1.2f, Path.Direction.CW);
                    }
                }
                return minus(body, screen, keys);
            }
            case KAMERA: {
                Path b = new Path();
                b.moveTo(2.4f, 8.6f);
                b.cubicTo(2.4f, 7.3f, 3.4f, 6.4f, 4.7f, 6.4f);
                b.lineTo(7.3f, 6.4f);
                b.lineTo(8.6f, 4.4f);
                b.cubicTo(8.9f, 4.0f, 9.3f, 3.8f, 9.8f, 3.8f);
                b.lineTo(14.2f, 3.8f);
                b.cubicTo(14.7f, 3.8f, 15.1f, 4.0f, 15.4f, 4.4f);
                b.lineTo(16.7f, 6.4f);
                b.lineTo(19.3f, 6.4f);
                b.cubicTo(20.6f, 6.4f, 21.6f, 7.3f, 21.6f, 8.6f);
                b.lineTo(21.6f, 18.0f);
                b.cubicTo(21.6f, 19.3f, 20.6f, 20.2f, 19.3f, 20.2f);
                b.lineTo(4.7f, 20.2f);
                b.cubicTo(3.4f, 20.2f, 2.4f, 19.3f, 2.4f, 18.0f);
                b.close();
                Path lensCut = circle(12f, 12.9f, 4.6f);
                Path lens = circle(12f, 12.9f, 3.1f);
                return union(minus(b, lensCut), lens);
            }
            case KAYIT:
                return union(ring(12f, 12f, 9.0f, w), circle(12f, 12f, 5.2f));
            case DONME_KILIDI: {
                Path a = arc(12f, 12f, 8.8f, -50f, 300f, w);
                Path head = poly(w, false, 18.6f, 3.2f, 17.9f, 5.6f, 20.4f, 6.4f);
                Path lock = rr(8.7f, 11.0f, 15.3f, 16.4f, 1.4f);
                Path shackle = arc(12f, 11.0f, 2.1f, 180f, 180f, w * 0.8f);
                return union(a, head, lock, shackle);
            }
            case GUNES:
            case GUNES_KUCUK: {
                boolean k = id == GUNES_KUCUK;
                Path s = circle(12f, 12f, k ? 3.6f : 4.6f);
                float in = k ? 6.0f : 7.2f;
                float out = k ? 7.8f : 9.8f;
                for (int i = 0; i < 8; i++) {
                    double ang = Math.PI / 4 * i;
                    float cx = (float) Math.cos(ang);
                    float sy = (float) Math.sin(ang);
                    s.op(line(12f + cx * in, 12f + sy * in, 12f + cx * out, 12f + sy * out, w * 1.05f),
                            Path.Op.UNION);
                }
                return s;
            }
            case HOPARLOR_0:
            case HOPARLOR_1:
            case HOPARLOR_2:
            case HOPARLOR_3: {
                int waves = id - HOPARLOR_0;
                float sx = waves == 0 ? 3.4f : (waves == 1 ? 1.6f : (waves == 2 ? 0f : -1.4f));
                Path sp = new Path();
                sp.moveTo(2.4f + sx, 9.7f);
                sp.cubicTo(2.4f + sx, 9.0f, 2.9f + sx, 8.5f, 3.6f + sx, 8.5f);
                sp.lineTo(6.3f + sx, 8.5f);
                sp.lineTo(10.4f + sx, 4.9f);
                sp.cubicTo(11.1f + sx, 4.3f, 12.2f + sx, 4.8f, 12.2f + sx, 5.7f);
                sp.lineTo(12.2f + sx, 18.3f);
                sp.cubicTo(12.2f + sx, 19.2f, 11.1f + sx, 19.7f, 10.4f + sx, 19.1f);
                sp.lineTo(6.3f + sx, 15.5f);
                sp.lineTo(3.6f + sx, 15.5f);
                sp.cubicTo(2.9f + sx, 15.5f, 2.4f + sx, 15.0f, 2.4f + sx, 14.3f);
                sp.close();
                Path out = new Path(sp);
                float mx = 12.2f + sx;
                for (int i = 0; i < waves; i++) {
                    float r = 3.4f + i * 3.4f;
                    float sweep = 76f - i * 6f;
                    out.op(arc(mx, 12f, r, -sweep / 2f, sweep, w), Path.Op.UNION);
                }
                return out;
            }
            case OYNAT:
                return roundPoly(1.4f, 7.4f, 4.6f, 19.4f, 12f, 7.4f, 19.4f);
            case DURAKLAT:
                return union(rr(6.2f, 4.4f, 10.2f, 19.6f, 1.5f), rr(13.8f, 4.4f, 17.8f, 19.6f, 1.5f));
            case ILERI:
                return union(roundPoly(0.9f, 2.8f, 6.0f, 11.6f, 12f, 2.8f, 18.0f),
                        roundPoly(0.9f, 12.4f, 6.0f, 21.2f, 12f, 12.4f, 18.0f));
            case GERI_SAR:
                return mirroredX(build(ILERI, w));
            case ZIL: {
                Path b = new Path();
                b.moveTo(12f, 3.0f);
                b.cubicTo(15.7f, 3.0f, 17.8f, 5.8f, 17.8f, 9.4f);
                b.lineTo(17.8f, 13.0f);
                b.lineTo(20.0f, 16.2f);
                b.cubicTo(20.4f, 16.9f, 20.0f, 17.8f, 19.1f, 17.8f);
                b.lineTo(4.9f, 17.8f);
                b.cubicTo(4.0f, 17.8f, 3.6f, 16.9f, 4.0f, 16.2f);
                b.lineTo(6.2f, 13.0f);
                b.lineTo(6.2f, 9.4f);
                b.cubicTo(6.2f, 5.8f, 8.3f, 3.0f, 12f, 3.0f);
                b.close();
                Path clapper = new Path();
                clapper.addArc(new RectF(9.4f, 16.6f, 14.6f, 21.6f), 0f, 180f);
                clapper.close();
                return union(b, clapper);
            }
            case ZIL_KAPALI:
            case GOZ_KAPALI:
            case MIKROFON_KAPALI:
                return ustuCizili(id, w, 1f);
            case AMPUL: {
                Path bulb = new Path();
                bulb.moveTo(12f, 2.6f);
                bulb.cubicTo(16.2f, 2.6f, 18.8f, 5.6f, 18.8f, 9.2f);
                bulb.cubicTo(18.8f, 11.6f, 17.6f, 13.2f, 16.2f, 14.6f);
                bulb.cubicTo(15.4f, 15.4f, 15.0f, 16.0f, 15.0f, 16.8f);
                bulb.lineTo(9.0f, 16.8f);
                bulb.cubicTo(9.0f, 16.0f, 8.6f, 15.4f, 7.8f, 14.6f);
                bulb.cubicTo(6.4f, 13.2f, 5.2f, 11.6f, 5.2f, 9.2f);
                bulb.cubicTo(5.2f, 5.6f, 7.8f, 2.6f, 12f, 2.6f);
                bulb.close();
                Path base1 = rr(9.0f, 17.8f, 15.0f, 19.2f, 0.7f);
                Path base2 = rr(10.0f, 20.0f, 14.0f, 21.4f, 0.7f);
                return union(bulb, base1, base2);
            }
            case AYNA: {
                Path back = stroke(rr(6.6f, 3.4f, 21.4f, 14.4f, 2.4f), w);
                Path frontCut = rr(1.6f, 8.0f, 18.4f, 21.6f, 3.4f);
                Path front = rr(2.6f, 9.0f, 17.4f, 20.6f, 2.4f);
                return union(minus(back, frontCut), front);
            }
            case KILIT: {
                Path body = rr(5.2f, 10.4f, 18.8f, 21.2f, 2.6f);
                Path sh = new Path();
                sh.moveTo(8.0f, 10.8f);
                sh.lineTo(8.0f, 7.4f);
                sh.cubicTo(8.0f, 4.9f, 9.7f, 3.0f, 12f, 3.0f);
                sh.cubicTo(14.3f, 3.0f, 16.0f, 4.9f, 16.0f, 7.4f);
                sh.lineTo(16.0f, 10.8f);
                return union(body, stroke(sh, w * 1.15f));
            }
            case GUC:
                return union(arc(12f, 12.8f, 8.2f, -55f, 290f, w * 1.1f), line(12f, 2.8f, 12f, 11.4f, w * 1.1f));
            case ODAK: {
                Path moon = minus(circle(12f, 12f, 8.0f), circle(15.8f, 8.4f, 6.4f));
                return moon;
            }
            case ERISIM_NOKTASI: {
                Path l1 = stroke(rr(2.6f, 9.0f, 12.4f, 15.0f, 3.0f), w);
                Path l2 = stroke(rr(11.6f, 9.0f, 21.4f, 15.0f, 3.0f), w);
                return union(minus(l1, rr(9.6f, 8.0f, 13.4f, 16.0f, 0f)), l2);
            }
            case ARTI:
                return union(line(12f, 4.4f, 12f, 19.6f, w * 1.15f), line(4.4f, 12f, 19.6f, 12f, w * 1.15f));
            case EKSI:
                return line(4.4f, 12f, 19.6f, 12f, w * 1.15f);
            case KAPAT:
                return union(line(5.6f, 5.6f, 18.4f, 18.4f, w * 1.15f), line(18.4f, 5.6f, 5.6f, 18.4f, w * 1.15f));
            case GERI:
                return poly(w * 1.2f, false, 15.0f, 4.4f, 7.6f, 12f, 15.0f, 19.6f);
            case SAG:
                return poly(w * 1.2f, false, 9.0f, 4.4f, 16.4f, 12f, 9.0f, 19.6f);
            case ASAGI:
                return poly(w * 1.2f, false, 4.4f, 9.0f, 12f, 16.4f, 19.6f, 9.0f);
            case YUKARI:
                return poly(w * 1.2f, false, 4.4f, 15.0f, 12f, 7.6f, 19.6f, 15.0f);
            case YUKARI_ASAGI:
                return union(poly(w * 1.1f, false, 7.2f, 9.2f, 12f, 4.6f, 16.8f, 9.2f),
                        poly(w * 1.1f, false, 7.2f, 14.8f, 12f, 19.4f, 16.8f, 14.8f));
            case DAHA:
                return union(circle(5.0f, 12f, 1.9f), circle(12f, 12f, 1.9f), circle(19.0f, 12f, 1.9f));
            case PAYLAS: {
                Path box = new Path();
                box.moveTo(8.6f, 9.4f);
                box.lineTo(7.4f, 9.4f);
                box.cubicTo(6.3f, 9.4f, 5.4f, 10.3f, 5.4f, 11.4f);
                box.lineTo(5.4f, 19.0f);
                box.cubicTo(5.4f, 20.1f, 6.3f, 21.0f, 7.4f, 21.0f);
                box.lineTo(16.6f, 21.0f);
                box.cubicTo(17.7f, 21.0f, 18.6f, 20.1f, 18.6f, 19.0f);
                box.lineTo(18.6f, 11.4f);
                box.cubicTo(18.6f, 10.3f, 17.7f, 9.4f, 16.6f, 9.4f);
                box.lineTo(15.4f, 9.4f);
                return union(stroke(box, w), line(12f, 14.4f, 12f, 3.0f, w),
                        poly(w, false, 8.4f, 6.4f, 12f, 2.8f, 15.6f, 6.4f));
            }
            case COP: {
                Path lid = line(3.8f, 6.0f, 20.2f, 6.0f, w);
                Path handle = new Path();
                handle.moveTo(9.0f, 6.0f);
                handle.lineTo(9.0f, 4.6f);
                handle.cubicTo(9.0f, 3.7f, 9.7f, 3.0f, 10.6f, 3.0f);
                handle.lineTo(13.4f, 3.0f);
                handle.cubicTo(14.3f, 3.0f, 15.0f, 3.7f, 15.0f, 4.6f);
                handle.lineTo(15.0f, 6.0f);
                Path body = new Path();
                body.moveTo(5.6f, 7.6f);
                body.lineTo(18.4f, 7.6f);
                body.lineTo(17.4f, 19.4f);
                body.cubicTo(17.3f, 20.5f, 16.4f, 21.4f, 15.3f, 21.4f);
                body.lineTo(8.7f, 21.4f);
                body.cubicTo(7.6f, 21.4f, 6.7f, 20.5f, 6.6f, 19.4f);
                body.close();
                Path cuts = union(line(10.0f, 10.6f, 10.2f, 18.2f, w * 0.7f), line(14.0f, 10.6f, 13.8f, 18.2f, w * 0.7f));
                return union(lid, stroke(handle, w * 0.9f), minus(body, cuts));
            }
            case YAZ: {
                Path box = new Path();
                box.moveTo(11.4f, 4.6f);
                box.lineTo(6.4f, 4.6f);
                box.cubicTo(5.0f, 4.6f, 4.0f, 5.6f, 4.0f, 7.0f);
                box.lineTo(4.0f, 17.6f);
                box.cubicTo(4.0f, 19.0f, 5.0f, 20.0f, 6.4f, 20.0f);
                box.lineTo(17.0f, 20.0f);
                box.cubicTo(18.4f, 20.0f, 19.4f, 19.0f, 19.4f, 17.6f);
                box.lineTo(19.4f, 12.6f);
                Path pencil = rotated(rr(10.2f, 9.6f, 22.6f, 13.0f, 1.2f), -45f, 14.6f, 9.6f);
                Path tip = rotated(roundPoly(0.3f, 10.2f, 9.6f, 7.8f, 11.3f, 10.2f, 13.0f), -45f, 14.6f, 9.6f);
                return union(stroke(box, w), pencil, tip);
            }
            case FILTRE:
                return union(line(3.8f, 6.6f, 20.2f, 6.6f, w), line(6.8f, 12f, 17.2f, 12f, w),
                        line(9.8f, 17.4f, 14.2f, 17.4f, w));
            case GERI_AL:
            case YINELE: {
                Path p = new Path();
                p.moveTo(4.6f, 9.2f);
                p.lineTo(14.6f, 9.2f);
                p.cubicTo(17.8f, 9.2f, 20.0f, 11.6f, 20.0f, 14.6f);
                p.cubicTo(20.0f, 17.6f, 17.8f, 20.0f, 14.6f, 20.0f);
                p.lineTo(11.4f, 20.0f);
                Path s = union(stroke(p, w), poly(w, false, 8.6f, 5.0f, 4.4f, 9.2f, 8.6f, 13.4f));
                return id == GERI_AL ? s : mirroredX(s);
            }
            case BILGI: {
                Path disc = circle(12f, 12f, 9.8f);
                Path dot = circle(12f, 7.3f, 1.45f);
                Path stem = union(rr(10.9f, 10.0f, 13.1f, 17.4f, 0.6f), rr(9.6f, 10.0f, 13.1f, 11.6f, 0.6f),
                        rr(9.4f, 16.0f, 14.6f, 17.6f, 0.6f));
                return minus(disc, dot, stem);
            }
            case ONAY:
                return poly(w * 1.2f, false, 4.8f, 12.8f, 9.6f, 17.6f, 19.2f, 6.4f);
            case KALEM: {
                Path body = rotated(rr(4.6f, 10.2f, 18.4f, 13.8f, 1.2f), -45f, 12f, 12f);
                Path tip = rotated(roundPoly(0.3f, 4.6f, 10.2f, 2.0f, 12f, 4.6f, 13.8f), -45f, 12f, 12f);
                Path cut = rotated(rr(15.0f, 9.8f, 15.9f, 14.2f, 0f), -45f, 12f, 12f);
                return minus(union(body, tip), cut);
            }
            case KONUM:
                return roundPoly(0.9f, 20.0f, 4.0f, 12.2f, 20.4f, 10.8f, 13.2f, 3.6f, 11.8f);
            case MIKROFON: {
                Path cap = rr(8.8f, 2.4f, 15.2f, 14.2f, 3.2f);
                Path stand = arc(12f, 9.6f, 6.6f, 0f, 180f, w);
                Path stem = line(12f, 16.2f, 12f, 20.2f, w);
                Path base = line(8.8f, 20.6f, 15.2f, 20.6f, w);
                return union(cap, stand, stem, base);
            }
            case YER_IMI:
                return roundPoly(0.8f, 6.4f, 3.2f, 17.6f, 3.2f, 17.6f, 20.6f, 12f, 16.4f, 6.4f, 20.6f);
            case INDIR: {
                Path disc = circle(12f, 12f, 9.8f);
                Path arrow = union(line(12f, 6.4f, 12f, 16.0f, w), poly(w, false, 8.2f, 12.6f, 12f, 16.4f, 15.8f, 12.6f));
                return minus(disc, arrow);
            }
            case KOPYALA: {
                Path back = stroke(rr(8.4f, 2.8f, 20.6f, 15.6f, 2.6f), w);
                Path frontCut = rr(2.4f, 7.4f, 16.6f, 22.2f, 3.4f);
                Path front = rr(3.4f, 8.4f, 15.6f, 21.2f, 2.6f);
                return union(minus(back, frontCut), front);
            }
            case BAGLANTI: {
                Path l1 = stroke(rotated(rr(2.4f, 9.2f, 13.6f, 14.8f, 2.8f), -45f, 12f, 12f), w);
                Path l2 = stroke(rotated(rr(10.4f, 9.2f, 21.6f, 14.8f, 2.8f), -45f, 12f, 12f), w);
                return union(l1, l2);
            }
            case RAPTIYE: {
                Path head = roundPoly(0.8f, 8.4f, 2.8f, 15.6f, 2.8f, 14.6f, 9.0f, 17.6f, 13.2f, 6.4f, 13.2f, 9.4f, 9.0f);
                Path needle = line(12f, 13.2f, 12f, 21.2f, w * 0.85f);
                return union(head, needle);
            }
            case ARSIV: {
                Path lid = rr(2.6f, 3.6f, 21.4f, 8.2f, 1.6f);
                Path box = rr(4.0f, 9.4f, 20.0f, 20.6f, 2.0f);
                Path slot = rr(9.4f, 11.6f, 14.6f, 13.4f, 0.9f);
                return union(lid, minus(box, slot));
            }
            case BAYRAK: {
                Path pole = line(5.0f, 3.0f, 5.0f, 21.2f, w);
                Path flag = new Path();
                flag.moveTo(5.6f, 4.0f);
                flag.cubicTo(9.0f, 2.6f, 11.6f, 5.4f, 14.6f, 5.0f);
                flag.cubicTo(16.4f, 4.8f, 18.0f, 4.0f, 19.4f, 3.6f);
                flag.lineTo(19.4f, 13.4f);
                flag.cubicTo(18.0f, 13.8f, 16.4f, 14.6f, 14.6f, 14.8f);
                flag.cubicTo(11.6f, 15.2f, 9.0f, 12.4f, 5.6f, 13.8f);
                flag.close();
                return union(pole, flag);
            }
            case GOZ: {
                Path eye = new Path();
                eye.moveTo(1.8f, 12f);
                eye.cubicTo(4.2f, 7.6f, 7.8f, 5.0f, 12f, 5.0f);
                eye.cubicTo(16.2f, 5.0f, 19.8f, 7.6f, 22.2f, 12f);
                eye.cubicTo(19.8f, 16.4f, 16.2f, 19.0f, 12f, 19.0f);
                eye.cubicTo(7.8f, 19.0f, 4.2f, 16.4f, 1.8f, 12f);
                eye.close();
                return union(minus(eye, circle(12f, 12f, 4.6f)), circle(12f, 12f, 2.9f));
            }
            case UYARI: {
                Path tri = roundPoly(1.6f, 12f, 3.4f, 21.0f, 19.6f, 3.0f, 19.6f);
                Path bar = rr(10.9f, 8.6f, 13.1f, 14.8f, 1.1f);
                Path dot = circle(12f, 17.1f, 1.25f);
                return minus(tri, bar, dot);
            }
            case DUNYA: {
                Path globe = ring(12f, 12f, 9.0f, w);
                Path meridian = stroke(oval(8.0f, 3.0f, 16.0f, 21.0f), w * 0.85f);
                Path eq = line(3.4f, 12f, 20.6f, 12f, w * 0.85f);
                Path lat1 = line(4.8f, 7.6f, 19.2f, 7.6f, w * 0.75f);
                Path lat2 = line(4.8f, 16.4f, 19.2f, 16.4f, w * 0.75f);
                return union(globe, inter(union(meridian, eq, lat1, lat2), circle(12f, 12f, 9.0f)));
            }
            case PIL: {
                Path shell = stroke(rr(2.4f, 7.4f, 19.4f, 16.6f, 2.8f), w * 0.85f);
                Path level = rr(4.6f, 9.6f, 17.2f, 14.4f, 1.4f);
                Path cap = rr(20.4f, 10.4f, 22.0f, 13.6f, 0.8f);
                return union(shell, level, cap);
            }
            case SIMSEK:
                return roundPoly(0.6f, 13.6f, 2.4f, 5.6f, 13.6f, 11.4f, 13.6f, 10.4f, 21.6f, 18.4f, 10.4f, 12.6f, 10.4f);
            case KLAVYE: {
                Path body = rr(1.8f, 5.6f, 22.2f, 18.4f, 2.6f);
                Path keys = new Path();
                for (int r = 0; r < 2; r++) {
                    for (int col = 0; col < 6; col++) {
                        keys.addRoundRect(new RectF(4.1f + col * 2.8f, 8.0f + r * 2.9f, 5.9f + col * 2.8f,
                                9.8f + r * 2.9f), 0.5f, 0.5f, Path.Direction.CW);
                    }
                }
                keys.addRoundRect(new RectF(7.0f, 14.0f, 17.0f, 15.8f), 0.6f, 0.6f, Path.Direction.CW);
                return minus(body, keys);
            }
            case IZGARA:
                return union(rr(3.2f, 3.2f, 10.8f, 10.8f, 2.4f), rr(13.2f, 3.2f, 20.8f, 10.8f, 2.4f),
                        rr(3.2f, 13.2f, 10.8f, 20.8f, 2.4f), rr(13.2f, 13.2f, 20.8f, 20.8f, 2.4f));
            case LISTE:
                return union(circle(4.6f, 6.4f, 1.5f), circle(4.6f, 12f, 1.5f), circle(4.6f, 17.6f, 1.5f),
                        line(9.0f, 6.4f, 20.4f, 6.4f, w), line(9.0f, 12f, 20.4f, 12f, w),
                        line(9.0f, 17.6f, 20.4f, 17.6f, w));
            case TARA: {
                Path corners = new Path();
                corners.moveTo(3.2f, 8.4f);
                corners.lineTo(3.2f, 5.6f);
                corners.cubicTo(3.2f, 4.3f, 4.3f, 3.2f, 5.6f, 3.2f);
                corners.lineTo(8.4f, 3.2f);
                corners.moveTo(15.6f, 3.2f);
                corners.lineTo(18.4f, 3.2f);
                corners.cubicTo(19.7f, 3.2f, 20.8f, 4.3f, 20.8f, 5.6f);
                corners.lineTo(20.8f, 8.4f);
                corners.moveTo(20.8f, 15.6f);
                corners.lineTo(20.8f, 18.4f);
                corners.cubicTo(20.8f, 19.7f, 19.7f, 20.8f, 18.4f, 20.8f);
                corners.lineTo(15.6f, 20.8f);
                corners.moveTo(8.4f, 20.8f);
                corners.lineTo(5.6f, 20.8f);
                corners.cubicTo(4.3f, 20.8f, 3.2f, 19.7f, 3.2f, 18.4f);
                corners.lineTo(3.2f, 15.6f);
                return union(stroke(corners, w), line(7.0f, 12f, 17.0f, 12f, w));
            }
            case ETIKET: {
                Path tag = roundPoly(1.2f, 3.4f, 3.4f, 12.0f, 3.4f, 20.8f, 12.2f, 12.2f, 20.8f, 3.4f, 12.0f);
                return minus(tag, circle(7.6f, 7.6f, 1.6f));
            }
            case AYARLAR_KAYDIRICI:
                return union(line(3.6f, 7.0f, 20.4f, 7.0f, w), line(3.6f, 17.0f, 20.4f, 17.0f, w),
                        minus(circle(15.4f, 7.0f, 3.0f), circle(15.4f, 7.0f, 0.01f)), circle(8.6f, 17.0f, 3.0f));
            case YENILE: {
                Path a = arc(12f, 12f, 7.8f, -40f, 300f, w);
                Path head = poly(w, false, 15.0f, 3.0f, 18.2f, 4.6f, 16.8f, 8.0f);
                return union(a, head);
            }
            case DAHA_DAIRE:
                return minus(circle(12f, 12f, 9.8f), circle(7.4f, 12f, 1.55f), circle(12f, 12f, 1.55f),
                        circle(16.6f, 12f, 1.55f));
            case KOYU_GORUNUM: {
                Path half = new Path();
                half.addRect(12f, 0f, 24f, 24f, Path.Direction.CW);
                half.op(circle(12f, 12f, 9.4f), Path.Op.INTERSECT);
                half.op(minus(circle(12f, 12f, 9.4f), circle(12f, 12f, 9.4f - w)), Path.Op.UNION);
                return half;
            }
            case ONAY_DAIRE:
                return minus(circle(12f, 12f, 9.8f), poly(w * 1.05f, false, 7.4f, 12.4f, 10.6f, 15.6f, 16.8f, 8.6f));
            case KAPAT_DAIRE:
                return minus(circle(12f, 12f, 9.8f), line(8.6f, 8.6f, 15.4f, 15.4f, w * 1.05f),
                        line(15.4f, 8.6f, 8.6f, 15.4f, w * 1.05f));
            case ARTI_DAIRE:
                return minus(circle(12f, 12f, 9.8f), line(12f, 7.4f, 12f, 16.6f, w * 1.05f),
                        line(7.4f, 12f, 16.6f, 12f, w * 1.05f));
            case SOHBET_BALONLARI: {
                Path back = moved(build(MESAJ, w), 3.2f, -1.6f);
                Path backScaled = new Path();
                Matrix m = new Matrix();
                m.setScale(0.72f, 0.72f, 18.0f, 4.0f);
                back.transform(m, backScaled);
                Path front = new Path();
                Matrix m2 = new Matrix();
                m2.setScale(0.78f, 0.78f, 2.0f, 21.0f);
                build(MESAJ, w).transform(m2, front);
                Path frontCut = stroke(front, 2.2f);
                frontCut.op(front, Path.Op.UNION);
                return union(minus(backScaled, frontCut), front);
            }
            case BULUT:
                return bulut(0f, 0f, 1f);
            case PARCALI_BULUT: {
                Path gunes = olcekle(build(GUNES_KUCUK, w), 0.78f, 3.0f, 3.0f);
                Path b = bulut(2.0f, 2.6f, 0.86f);
                return union(minus(gunes, stroke(b, 2.6f)), b);
            }
            case GECE_BULUT:
            case AY_GECE: {
                Path ay = olcekle(minus(circle(11.6f, 12.4f, 9.0f), circle(17.0f, 7.4f, 7.6f)), 0.62f, 2.4f, 2.4f);
                if (id == AY_GECE) {
                    Path y1 = yildiz(17.6f, 6.4f, 1.9f);
                    Path y2 = yildiz(20.2f, 12.6f, 1.2f);
                    return union(minus(circle(11.6f, 12.4f, 9.0f), circle(17.0f, 7.4f, 7.6f)), y1, y2);
                }
                Path b = bulut(2.0f, 2.6f, 0.86f);
                return union(minus(ay, stroke(b, 2.6f)), b);
            }
            case YAGMUR:
            case SAGANAK:
            case CISENTI: {
                Path b = bulut(0f, -3.4f, 0.92f);
                Path d = new Path();
                if (id == CISENTI) {
                    d = union(circle(8.2f, 19.4f, 1.05f), circle(12.4f, 21.2f, 1.05f), circle(16.6f, 19.4f, 1.05f));
                } else {
                    int n = id == SAGANAK ? 4 : 3;
                    float bas = id == SAGANAK ? 6.2f : 7.6f;
                    float ara = id == SAGANAK ? 3.9f : 4.4f;
                    float uz = id == SAGANAK ? 6.2f : 4.2f;
                    for (int i = 0; i < n; i++) {
                        float x = bas + i * ara;
                        d.op(line(x + 0.9f, 16.6f, x - 0.9f, 16.6f + uz, w * 0.95f), Path.Op.UNION);
                    }
                }
                return union(b, d);
            }
            case KAR: {
                Path b = bulut(0f, -3.4f, 0.92f);
                return union(b, kar(7.8f, 19.6f, 1.9f, w), kar(12.4f, 21.0f, 1.9f, w), kar(17.0f, 19.6f, 1.9f, w));
            }
            case SIS: {
                Path b = bulut(0f, -4.2f, 0.88f);
                return union(b, line(4.4f, 17.0f, 19.6f, 17.0f, w), line(6.4f, 20.6f, 17.6f, 20.6f, w));
            }
            case FIRTINA: {
                Path b = bulut(0f, -3.4f, 0.92f);
                Path s2 = roundPoly(0.4f, 13.2f, 14.0f, 8.6f, 19.2f, 11.8f, 19.2f, 10.8f, 23.0f, 15.8f, 17.4f, 12.6f,
                        17.4f);
                return union(minus(b, stroke(s2, 2.2f)), s2);
            }
            case RUZGAR: {
                Path a = new Path();
                a.moveTo(2.6f, 9.0f);
                a.lineTo(15.2f, 9.0f);
                a.cubicTo(17.6f, 9.0f, 18.8f, 7.6f, 18.8f, 6.2f);
                a.cubicTo(18.8f, 4.8f, 17.6f, 3.8f, 16.2f, 3.8f);
                a.cubicTo(15.0f, 3.8f, 14.0f, 4.6f, 13.8f, 5.6f);
                Path b2 = new Path();
                b2.moveTo(2.6f, 13.4f);
                b2.lineTo(19.0f, 13.4f);
                b2.cubicTo(20.8f, 13.4f, 21.8f, 14.6f, 21.8f, 16.0f);
                b2.cubicTo(21.8f, 17.4f, 20.6f, 18.4f, 19.2f, 18.4f);
                b2.cubicTo(18.2f, 18.4f, 17.4f, 17.8f, 17.0f, 17.0f);
                Path c2 = new Path();
                c2.moveTo(2.6f, 17.6f);
                c2.lineTo(11.0f, 17.6f);
                return union(stroke(a, w), stroke(b2, w), stroke(c2, w));
            }
            case DAMLA: {
                Path d = new Path();
                d.moveTo(12f, 2.6f);
                d.cubicTo(12f, 2.6f, 5.0f, 10.4f, 5.0f, 14.6f);
                d.cubicTo(5.0f, 18.5f, 8.1f, 21.6f, 12f, 21.6f);
                d.cubicTo(15.9f, 21.6f, 19.0f, 18.5f, 19.0f, 14.6f);
                d.cubicTo(19.0f, 10.4f, 12f, 2.6f, 12f, 2.6f);
                d.close();
                return d;
            }
            case TERMOMETRE: {
                Path dis = union(rr(9.2f, 2.4f, 14.8f, 15.2f, 2.8f), circle(12f, 17.2f, 4.6f));
                Path ic = union(rr(10.9f, 4.4f, 13.1f, 15.4f, 1.1f), circle(12f, 17.2f, 2.9f));
                Path sivi = union(rr(11.1f, 9.2f, 12.9f, 16.0f, 0.9f), circle(12f, 17.2f, 2.3f));
                return union(minus(dis, ic), sivi);
            }
            case KULAKLIK: {
                Path kemer = arc(12f, 13.2f, 8.4f, 180f, 180f, w * 1.05f);
                Path sol = rr(2.8f, 12.6f, 8.0f, 21.0f, 2.2f);
                Path sag = rr(16.0f, 12.6f, 21.2f, 21.0f, 2.2f);
                return union(kemer, sol, sag);
            }
            case SAAT_KOL: {
                Path govde = rr(6.0f, 5.6f, 18.0f, 18.4f, 3.6f);
                Path ust = rr(8.4f, 1.8f, 15.6f, 6.6f, 1.6f);
                Path alt = rr(8.4f, 17.4f, 15.6f, 22.2f, 1.6f);
                Path kurma = rr(17.6f, 10.0f, 19.6f, 13.6f, 0.8f);
                Path yuz = rr(7.9f, 7.5f, 16.1f, 16.5f, 2.4f);
                Path akrep = union(line(12f, 12f, 12f, 9.2f, w * 0.75f), line(12f, 12f, 14.2f, 13.2f, w * 0.75f));
                return union(minus(union(govde, ust, alt, kurma), yuz), akrep);
            }
            case ADIM: {
                Path sol = ayak(8.0f, 14.6f, -12f);
                Path sag = ayak(15.8f, 9.0f, 10f);
                return union(sol, sag);
            }
            case NOT_KAGIT: {
                Path sayfa = rr(4.6f, 2.8f, 19.4f, 21.2f, 3.0f);
                Path cizgiler = union(rr(7.6f, 7.0f, 16.4f, 8.6f, 0.8f), rr(7.6f, 11.2f, 16.4f, 12.8f, 0.8f),
                        rr(7.6f, 15.4f, 13.2f, 17.0f, 0.8f));
                return minus(sayfa, cizgiler);
            }
            case DIZUSTU: {
                Path ekran = minus(rr(4.2f, 4.6f, 19.8f, 15.8f, 2.0f), rr(6.0f, 6.4f, 18.0f, 14.0f, 0.9f));
                Path taban = rr(1.6f, 16.8f, 22.4f, 19.2f, 1.2f);
                return union(ekran, taban);
            }
            case GUNES_DOGUS:
            case GUNES_BATIS: {
                Path ufuk = line(2.6f, 18.6f, 21.4f, 18.6f, w);
                Path yarim = inter(circle(12f, 18.6f, 5.2f), rr(-4f, -4f, 28f, 17.2f, 0f));
                Path isinlar = union(line(12f, 10.0f, 12f, 11.4f, w), line(5.4f, 12.6f, 6.4f, 13.6f, w),
                        line(18.6f, 12.6f, 17.6f, 13.6f, w));
                boolean dogus = id == GUNES_DOGUS;
                Path ok = dogus ? poly(w, false, 9.2f, 5.4f, 12f, 2.6f, 14.8f, 5.4f)
                        : poly(w, false, 9.2f, 3.0f, 12f, 5.8f, 14.8f, 3.0f);
                Path govde = line(12f, dogus ? 2.8f : 2.4f, 12f, dogus ? 7.6f : 5.6f, w);
                return union(ufuk, yarim, isinlar, ok, govde);
            }
            case SAYI: {
                Path disc = circle(12f, 12f, 9.8f);
                Path hash = union(line(9.8f, 6.6f, 8.8f, 17.4f, w * 0.9f), line(15.2f, 6.6f, 14.2f, 17.4f, w * 0.9f),
                        line(6.8f, 10.0f, 17.6f, 10.0f, w * 0.9f), line(6.4f, 14.0f, 17.2f, 14.0f, w * 0.9f));
                return minus(disc, hash);
            }
            default: {
                Path ek = ParcaSembolEk.yol(id, w);
                return ek != null ? ek : circle(12f, 12f, 3f);
            }
        }
    }

    // ------------------------------------------------------------------ the first glyph set, mapped

    /**
     * The closest saved symbol for a {@code com.loxy.common.LoxyGlyphs} id, so a part written against the first set
     * moves to this one by changing one call. Ids without a better symbol keep a neutral dot (never happens for the
     * ids the parts use).
     */
    public static ParcaSembol karsilik(int loxyGlyph) {
        return of(esle(loxyGlyph));
    }

    public static int esle(int g) {
        switch (g) {
            case 0: return WIFI;
            case 1: return BLUETOOTH;
            case 2: return UCAK;
            case 3: return ANTEN;
            case 4: return AY;
            case 5: return FENER;
            case 6: return ZAMANLAYICI;
            case 7: return HESAP;
            case 8: return KAMERA;
            case 9: return KAYIT;
            case 10: return DONME_KILIDI;
            case 11: return GUNES;
            case 12: return GUNES_KUCUK;
            case 13: return HOPARLOR_1;
            case 14: return HOPARLOR_3;
            case 15: return OYNAT;
            case 16: return ILERI;
            case 17: return GERI_SAR;
            case 18: return ARTI;
            case 19: return AYARLAR;
            case 20: return GUC;
            case 21: return ERISIM_NOKTASI;
            case 22: return AYNA;
            case 23: return KILIT;
            case 24: return PIL;
            case 25: return ZIL;
            case 26: return ONAY;
            case 27: return SAG;
            case 28: return ARA;
            case 29: return AYARLAR_KAYDIRICI;
            case 30: return IZGARA;
            case 31: return KUTUPHANE;
            case 32: return KALEM;
            case 33: return AIRDROP;
            case 34: return KAPAT;
            case 35: return GERI;
            case 36: return ASAGI;
            case 37: return YUKARI;
            case 38: return YUKARI_ASAGI;
            case 39: return DAHA;
            case 40: return PAYLAS;
            case 41: return BILGI;
            case 42: return EKSI;
            case 43: return COP;
            case 44: return YAZ;
            case 45: return FILTRE;
            case 46: return GERI_AL;
            case 47: return YINELE;
            case 48: return YILDIZ;
            case 49: return YILDIZ;
            case 50: return KALP;
            case 51: return KLASOR;
            case 52: return TAKVIM;
            case 53: return SAAT;
            case 54: return KISI;
            case 55: return MIKROFON;
            case 56: return YUKARI;
            case 57: return LISTE;
            case 58: return RAPTIYE;
            case 59: return YER_IMI;
            case 60: return KOPYALA;
            case 61: return BAGLANTI;
            case 62: return KONUM;
            case 63: return EV;
            case 64: return FOTO;
            case 65: return INDIR;
            case 66: return YENILE;
            case 67: return BAYRAK;
            case 68: return ARSIV;
            case 69: return ZARF;
            case 70: return MESAJ;
            case 71: return TELEFON;
            case 72: return DURAKLAT;
            case 73: return ZIL_KAPALI;
            case 74: return GOZ;
            case 75: return GOZ;
            case 76: return KALEM;
            case 77: return TARA;
            case 78: return IZGARA;
            case 79: return DAHA_DAIRE;
            case 80: return FILTRE;
            case 81: return ONAY_DAIRE;
            case 82: return KAPAT_DAIRE;
            case 83: return ARTI_DAIRE;
            case 84: return EKSI;
            case 85: return UYARI;
            case 86: return BILGI;
            case 87: return AMPUL;
            case 88: return MUZIK;
            case 89: return DUNYA;
            case 90: return KLAVYE;
            case 91: return AYARLAR_KAYDIRICI;
            case 92: return ETIKET;
            case 93: return YAZ;
            case 94: return IZGARA;
            case 95: return LISTE;
            case 96: return HOPARLOR_2;
            case 97: return HOPARLOR_0;
            default: return DAHA;
        }
    }
}
