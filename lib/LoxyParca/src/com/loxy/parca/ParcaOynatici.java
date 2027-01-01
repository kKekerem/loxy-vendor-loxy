/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

import java.util.Locale;

/**
 * Media controls (item 161.1, "Medya kontrolleri: oynat/duraklat morfu, zaman kaydırıcısı, mini oynatıcı").
 *
 * <p>Two forms of one part:
 * <ul>
 *   <li><b>Full</b> ({@link Bicim#TAM}): title and artist, the time bar with elapsed / remaining time, and the three
 *       controls — back, play / pause, forward.</li>
 *   <li><b>Mini</b> ({@link Bicim#MINI}): the reference's mini player capsule — artwork, title, play / pause and
 *       forward; a tap on the rest opens the full player (the host's {@link Dinleyici#ac}).</li>
 *   <li><b>Card</b> ({@link Bicim#KART}, 372): the player of the notification panel and the lock screen, drawn on the
 *       host's glass — artwork, title and the way the sound goes on top, the time bar between its two times, the
 *       buttons below. Everything follows the card's height, so a card that grows or shrinks is one movement:
 *       at {@link #KART_KISA} there is no time bar, at {@link #KART_BOY} all of it.</li>
 * </ul>
 *
 * <p>Motion and feel:
 * <ul>
 *   <li>Play ↔ pause is one shape morphing on a spring: the triangle splits into the two bars and back.</li>
 *   <li>The time bar is thin at rest and thickens under the finger; dragging sets the position, and moving the
 *       finger down slows the scrub (full, half, quarter, fine — the reference's scrubbing speeds, said under the
 *       bar).</li>
 *   <li>Every control swells a little when pressed and settles back; a tick on release.</li>
 * </ul>
 *
 * <p>Nothing is made up: the position moves only from what the host reports ({@link #konum} with the time it was
 * true and the speed — the way the system's playback state works), and stands still when nothing plays.
 */
public class ParcaOynatici extends View implements CamliParca {

    public enum Bicim {
        TAM, MINI, KART
    }

    /** Heights of the card in dp: with the time bar, and without it. */
    public static final float KART_BOY = 176f;
    public static final float KART_KISA = 128f;

    /** One button of the card; without an [is] it is pale and does nothing. */
    public static final class Tus {
        final String ad;
        final android.graphics.drawable.Drawable simge;
        final Runnable is;
        final boolean oynat;

        private Tus(String ad, android.graphics.drawable.Drawable simge, Runnable is, boolean oynat) {
            this.ad = ad;
            this.simge = simge;
            this.is = is;
            this.oynat = oynat;
        }

        /** A symbol of Loxy's family ({@link ParcaSembol}). */
        public static Tus sembol(String ad, int sembol, Runnable is) {
            return new Tus(ad, ParcaSembol.of(sembol, ParcaSembol.Agirlik.KALIN), is, false);
        }

        /** The player's own picture (a heart, ten seconds back), in the card's ink. */
        public static Tus simge(String ad, android.graphics.drawable.Drawable simge, Runnable is) {
            return new Tus(ad, simge == null ? null : simge.mutate(), is, false);
        }

        /** Play / pause: the triangle and the two bars are one shape. */
        public static Tus oynat(String ad, Runnable is) {
            return new Tus(ad, null, is, true);
        }
    }

    public interface Dinleyici {
        default void oynatDuraklat() {
        }

        default void ileri() {
        }

        default void geri() {
        }

        default void konumSecildi(long ms) {
        }

        /** The finger is on the time bar and stands at [ms]. */
        default void kaydiriliyor(long ms) {
        }

        /** The gesture was taken away from the time bar: nothing is sought. */
        default void kaydirmaBirakildi() {
        }

        /** Mini form: the capsule itself was tapped (open the full player). */
        default void ac() {
        }
    }

    private static final String[] HIZLAR = {"", "Yarım hızda kaydırma", "Çeyrek hızda kaydırma", "İnce kaydırma"};
    private static final float[] HIZ_CARPAN = {1f, 0.5f, 0.25f, 0.1f};

    private final float d;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mKapakBoya = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final TextPaint mBaslik;
    private final TextPaint mSanatci;
    private final TextPaint mZaman;
    private final RectF mR = new RectF();
    private final RectF mCubuk = new RectF();
    private final Path mYol = new Path();
    private final Matrix mM = new Matrix();
    private final ParcaSembol mGeri = ParcaSembol.of(ParcaSembol.GERI_SAR, ParcaSembol.Agirlik.KALIN);
    private final ParcaSembol mIleri = ParcaSembol.of(ParcaSembol.ILERI, ParcaSembol.Agirlik.KALIN);
    private final ParcaSembol mNota = ParcaSembol.of(ParcaSembol.MUZIK, ParcaSembol.Agirlik.ORTA);
    private final LoxySpringValue mOynuyor;
    private final LoxySpringValue mCubukKalin;
    private final LoxySpringValue[] mBas = new LoxySpringValue[10];
    private Bicim mBicim = Bicim.TAM;
    private String mBaslikMetni = "";
    private String mSanatciMetni = "";
    private Bitmap mKapak;
    private long mSure;
    private long mKonum;
    private long mKonumZamani;
    private float mHiz = 1f;
    private boolean mCaliyor;
    private Boolean mKoyuZorla;
    private Dinleyici mDinleyici;
    // scrubbing
    private boolean mKaydiriyor;
    private long mKaydirKonum;
    private float mKaydirX;
    private float mKaydirY;
    private int mKaydirHiz;
    private int mBasilan = -1;
    private float mInisX;
    private float mInisY;
    private android.view.VelocityTracker mHizOlcer;
    // the card
    private final java.util.ArrayList<Tus> mTuslar = new java.util.ArrayList<>();
    /** The buttons at the two ends of the row and the output, as places in [mTuslar] (-1 = none). */
    private int mSolTus = -1;
    private int mSagTus = -1;
    private int mCikis = -1;
    private Integer mMurekkep;
    private boolean mKaydirilabilir = true;
    private boolean mIsaretli;
    /** The finger is on the time bar, but whether it moves the time is not decided yet. */
    private boolean mBekliyor;
    /** "Connect to the headphones?", in the place of the artist. */
    private int mOneri = -1;
    // what stood there before, while the new one comes
    private String mEskiBaslik = "";
    private String mEskiSanatci = "";
    private Bitmap mEskiKapak;
    private final LoxySpringValue mYaziGecis = new LoxySpringValue(1f, new float[]{420f, 1f}, (v, h, s) -> invalidate());
    private final LoxySpringValue mKapakGecis = new LoxySpringValue(1f, new float[]{420f, 1f}, (v, h, s) -> {
        if (s) mEskiKapak = null;
        invalidate();
    });
    private Shader mKapakGolge;
    private Bitmap mGolgeninKapagi;
    /** Until then a report from before the seek is not believed. */
    private long mAramaSonu;
    /** While playing: redraw when the bar has moved a pixel or the second has changed, not every frame. */
    private final Runnable mTik = this::tik;

    private void tik() {
        if (!mCaliyor || !isAttachedToWindow()) return;
        invalidate();
        float en = Math.max(1f, getWidth() - 40 * d);
        long piksel = mSure > 0 ? (long) (mSure / en / Math.max(0.1f, Math.abs(mHiz))) : 1000L;
        long saniyeye = 1000L - (simdikiKonum() % 1000L);
        postDelayed(mTik, Math.max(16L, Math.min(piksel, saniyeye)));
    }

    public ParcaOynatici(Context c) {
        this(c, null);
    }

    public ParcaOynatici(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        mBaslik = ParcaYazi.boya(ParcaYazi.Stil.GOVDE_KALIN, d);
        mSanatci = ParcaYazi.boya(ParcaYazi.Stil.GOVDE, d);
        mZaman = ParcaYazi.boya(ParcaYazi.Stil.ACIKLAMA1, d);
        mZaman.setFontFeatureSettings("tnum");
        mOynuyor = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_BOUNCY), (v, h, s) -> invalidate());
        mCubukKalin = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_SNAPPY), (v, h, s) -> invalidate());
        for (int i = 0; i < mBas.length; i++) {
            mBas[i] = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.BASMA), (v, h, s) -> invalidate());
        }
        setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                if (mBicim != Bicim.MINI) {
                    o.setEmpty();
                    return;
                }
                miniKapsul(mR);
                o.setRoundRect(Math.round(mR.left), Math.round(mR.top), Math.round(mR.right), Math.round(mR.bottom),
                        mR.height() / 2f);
            }
        });
        setFocusable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        // Apple's functional layer is glass by default (Anayasa Madde 71, LOXY_SIVI_CAM_YERLERI D1)
        ParcaCam.varsayilan(this, () -> mBicim != Bicim.KART);
    }

    // ------------------------------------------------------------------ API (chainable)

    public ParcaOynatici bicim(Bicim b) {
        mBicim = b == null ? Bicim.TAM : b;
        ParcaCam.varsayilaniYenile(this);
        requestLayout();
        invalidateOutline();
        invalidate();
        return this;
    }

    public ParcaOynatici parca(String baslik, String sanatci) {
        baslik = baslik == null ? "" : baslik;
        sanatci = sanatci == null ? "" : sanatci;
        if (baslik.equals(mBaslikMetni) && sanatci.equals(mSanatciMetni)) return this;
        if (mBicim == Bicim.KART && isLaidOut() && !mBaslikMetni.isEmpty()) {
            mEskiBaslik = mBaslikMetni;
            mEskiSanatci = mSanatciMetni;
            mYaziGecis.snapTo(0f);
            mYaziGecis.animateTo(1f);
        }
        mBaslikMetni = baslik;
        mSanatciMetni = sanatci;
        invalidate();
        return this;
    }

    /** The card's buttons: [orta] stand around the middle, [sol] and [sag] at the ends of the row (null = none). */
    public ParcaOynatici tuslar(java.util.List<Tus> orta, Tus sol, Tus sag, Tus cikis) {
        mTuslar.clear();
        mOneri = -1;
        mTuslar.addAll(orta);
        mSolTus = kat(sol);
        mSagTus = kat(sag);
        mCikis = kat(cikis);
        invalidate();
        return this;
    }

    /** A way to go on listening elsewhere ("Kulaklığa bağlan"), said in the artist's place; after {@link #tuslar}. */
    public ParcaOynatici oneri(String metin, Runnable is) {
        if (mOneri >= 0) mTuslar.remove(mOneri);
        mOneri = metin == null ? -1 : kat(new Tus(metin, null, is, false));
        invalidate();
        return this;
    }

    private int kat(Tus t) {
        if (t == null || mTuslar.size() >= mBas.length - 1) return -1;
        mTuslar.add(t);
        return mTuslar.size() - 1;
    }

    /** What the card is written in (the lock screen's ink follows the wallpaper); null = by the theme. */
    public ParcaOynatici murekkep(Integer renk) {
        if (java.util.Objects.equals(renk, mMurekkep)) return this;
        mMurekkep = renk;
        invalidate();
        return this;
    }

    /** Whether the player lets its time be moved. */
    public ParcaOynatici kaydirilabilir(boolean b) {
        mKaydirilabilir = b;
        return this;
    }

    /** The small "E" after the title. */
    public ParcaOynatici isaretli(boolean b) {
        if (b == mIsaretli) return this;
        mIsaretli = b;
        invalidate();
        return this;
    }

    public ParcaOynatici kapak(Bitmap b) {
        if (b == mKapak) return this;
        if (mBicim == Bicim.KART && isLaidOut()) {
            Bitmap eski = mKapak;
            mKapakGecis.snapTo(0f);
            mEskiKapak = eski;   // after snapTo: a spring that stands still lets the old one go
            mKapakGecis.animateTo(1f);
        }
        mKapak = b;
        invalidate();
        return this;
    }

    /** Length of the track (0 = unknown: no time bar). */
    public ParcaOynatici sure(long ms) {
        ms = Math.max(0, ms);
        if (ms == mSure) return this;
        mSure = ms;
        invalidate();
        return this;
    }

    /**
     * Where the track was at [zaman] ({@link SystemClock#elapsedRealtime}), playing at [hiz] (1 = normal) — as a
     * PlaybackState reports it; the bar moves on from it by itself while playing.
     */
    public ParcaOynatici konum(long ms, long zaman, float hiz) {
        long fark = Math.abs(ms - simdikiKonum());
        // right after a seek the player still tells where it was
        if (mKaydiriyor || (mAramaSonu != 0 && fark > 1500 && SystemClock.uptimeMillis() < mAramaSonu)) return this;
        mKonum = Math.max(0, ms);
        mKonumZamani = zaman;
        mHiz = hiz;
        // while it plays the bar walks by itself (mTik); a report it already stands at draws nothing
        if (!mCaliyor || fark > 250) invalidate();
        return this;
    }

    public ParcaOynatici caliyor(boolean c) {
        if (c == mCaliyor) return this;
        mCaliyor = c;
        if (isLaidOut()) mOynuyor.animateTo(c ? 1f : 0f);
        else mOynuyor.snapTo(c ? 1f : 0f);
        removeCallbacks(mTik);
        if (c && isAttachedToWindow()) post(mTik);
        setStateDescription(c ? "Çalıyor" : "Duraklatıldı");
        return this;
    }

    public ParcaOynatici dinleyici(Dinleyici l) {
        mDinleyici = l;
        return this;
    }

    public ParcaOynatici koyu(Boolean k) {
        mKoyuZorla = k;
        invalidate();
        return this;
    }

    /** Where the track is now (from the last report and the time since). */
    public long simdikiKonum() {
        if (mKaydiriyor) return mKaydirKonum;
        long k = mKonum;
        if (mCaliyor && mKonumZamani > 0) k += (long) ((SystemClock.elapsedRealtime() - mKonumZamani) * mHiz);
        return mSure > 0 ? Math.max(0, Math.min(mSure, k)) : Math.max(0, k);
    }

    static String zaman(long ms) {
        long s = Math.max(0, ms) / 1000;
        if (s >= 3600) return String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60);
        return String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    // ------------------------------------------------------------------ layout

    private boolean koyu() {
        if (mKoyuZorla != null) return mKoyuZorla;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        if (MeasureSpec.getMode(wSpec) == MeasureSpec.UNSPECIFIED) w = Math.round(340 * d);
        int h = Math.round((mBicim == Bicim.MINI ? 64 : mBicim == Bicim.KART ? KART_BOY : 218) * d);
        setMeasuredDimension(w, resolveSize(h, hSpec));
    }

    private void miniKapsul(RectF out) {
        out.set(6 * d, 6 * d, getWidth() - 6 * d, getHeight() - 6 * d);
    }

    /** Centres of the controls: 0 back, 1 play / pause, 2 forward (full); 1 and 2 at the end (mini). */
    private float dugmeX(int i) {
        if (mBicim == Bicim.MINI) {
            miniKapsul(mR);
            return i == 1 ? mR.right - 76 * d : mR.right - 32 * d;
        }
        if (mBicim == Bicim.KART) return kartX(i);
        float cx = getWidth() / 2f;
        return i == 0 ? cx - 92 * d : i == 1 ? cx : cx + 92 * d;
    }

    private float dugmeY() {
        if (mBicim == Bicim.MINI) {
            miniKapsul(mR);
            return mR.centerY();
        }
        if (mBicim == Bicim.KART) return getHeight() - (34 + 6 * acik() + bosta()) * d;
        return getHeight() - 52 * d;
    }

    private void cubukYeri(RectF out) {
        float kalin = (6f + 6f * Math.max(0f, Math.min(1f, mCubukKalin.value()))) * d;
        if (mBicim == Bicim.KART) {
            // between the artwork and the buttons, its times at its two ends
            float orta = (kapakUstu() + KAPAK * d + dugmeY() - 20 * d) / 2f;
            float yan = PAY * d + mZaman.measureText("-" + zaman(mSure)) + 10 * d;
            out.set(yan, orta - kalin / 2f, getWidth() - yan, orta + kalin / 2f);
            return;
        }
        float y = 92 * d;
        out.set(20 * d, y - kalin / 2f, getWidth() - 20 * d, y + kalin / 2f);
    }

    // ------------------------------------------------------------------ the card

    private static final float PAY = 16f;
    private static final float KAPAK = 48f;
    private static final float CIKIS = 38f;

    /** How far the card is open: 0 = KART_KISA, 1 = KART_BOY. */
    private float acik() {
        return Math.max(0f, Math.min(1f, (getHeight() / d - KART_KISA) / (KART_BOY - KART_KISA)));
    }

    /** Without a time bar the open card shares out its place (dp at each end). */
    private float bosta() {
        return mSure > 0 ? 0f : 8f * acik();
    }

    private float kapakUstu() {
        return (PAY + bosta()) * d;
    }

    /** The button's place in [mTuslar] is its number in touch and press too; the time bar's number, 4, is left out. */
    private static int numara(int yer) {
        return yer < 4 ? yer : yer + 1;
    }

    private static int yer(int numara) {
        return numara < 4 ? numara : numara - 1;
    }

    private float kartX(int i) {
        if (i == mOneri) return (PAY + KAPAK + 12) * d + oneriEni() / 2f;
        if (i == mCikis) return getWidth() - (PAY + CIKIS / 2f) * d;
        if (i == mSolTus) return (PAY + 18) * d;
        if (i == mSagTus) return getWidth() - (PAY + 18) * d;
        int orta = ortadakiler();
        float oynat = -1;
        for (int k = 0; k < orta; k++) if (mTuslar.get(k).oynat) oynat = k;
        float ara = oynat >= 0 ? Math.min(78 * d, getWidth() * 0.2f) : Math.min(62 * d, (getWidth() - 2 * PAY * d) / Math.max(1, orta));
        // play stands in the middle even when only one of its neighbours is there
        return getWidth() / 2f + (i - (oynat >= 0 ? oynat : (orta - 1) / 2f)) * ara;
    }

    private float kartY(int i) {
        if (i == mOneri) return kapakUstu() + KAPAK * d / 2f + 12 * d;
        return i == mCikis ? kapakUstu() + KAPAK * d / 2f : dugmeY();
    }

    private float oneriEni() {
        float boy = mSanatci.getTextSize();
        mSanatci.setTextSize(ParcaYazi.Stil.DIPNOT.sp * d);
        float en = mSanatci.measureText(mTuslar.get(mOneri).ad) + 20 * d;
        mSanatci.setTextSize(boy);
        return Math.min(en, getWidth() - (PAY + KAPAK + 12 + PAY + CIKIS + 12) * d);
    }

    private int ortadakiler() {
        int n = mTuslar.size();
        if (mSolTus >= 0) n--;
        if (mSagTus >= 0) n--;
        if (mCikis >= 0) n--;
        if (mOneri >= 0) n--;
        return n;
    }

    private void kart(Canvas c, boolean koyu, int yazi, int ikinci) {
        float ust = kapakUstu();
        mR.set(PAY * d, ust, (PAY + KAPAK) * d, ust + KAPAK * d);
        float yeni = Math.max(0f, Math.min(1f, mKapakGecis.value()));
        if (yeni < 1f) {
            // the new artwork comes over the old one
            Bitmap b = mKapak;
            mKapak = mEskiKapak;
            kapak(c, mR, 12 * d, koyu);
            mKapak = b;
            int k = c.saveLayerAlpha(mR, Math.round(255 * yeni));
            kapak(c, mR, 12 * d, koyu);
            c.restoreToCount(k);
        } else {
            kapak(c, mR, 12 * d, koyu);
        }
        ParcaKenar.cizgi(c, mR, 12 * d, koyu ? LoxyColors.RAISED_DARK : 0xFFFFFFFF, koyu, d);
        float cy = mR.centerY();
        float t = Math.max(0f, Math.min(1f, mYaziGecis.value()));
        if (t < 1f) adlar(c, cy, mEskiBaslik, mEskiSanatci, yazi, ikinci, Math.max(0f, 1f - 2f * t));
        adlar(c, cy, mBaslikMetni.isEmpty() ? "Çalan bir şey yok" : mBaslikMetni, mSanatciMetni, yazi, ikinci,
                t < 1f ? Math.max(0f, 2f * t - 1f) : 1f);
        if (mOneri >= 0) oneri(c, yazi);
        float cubuk = Math.max(0f, (acik() - 0.35f) / 0.65f);
        if (mSure > 0 && cubuk > 0f) {
            cubukYeri(mCubuk);
            int zemin = (yazi & 0x00FFFFFF) | (Math.round(0x38 * cubuk) << 24);
            mBoya.setColor(zemin);
            LoxySquircle.draw(c, mCubuk, mCubuk.height() / 2f, mBoya);
            mR.set(mCubuk);
            mR.right = mCubuk.left + Math.max(mCubuk.height(), mCubuk.width() * (simdikiKonum() / (float) mSure));
            mBoya.setColor((yazi & 0x00FFFFFF) | (Math.round((mKaydiriyor ? 0xFF : 0xD0) * cubuk) << 24));
            LoxySquircle.draw(c, mR, mCubuk.height() / 2f, mBoya);
            mZaman.setColor(mKaydiriyor ? yazi : ikinci);
            mZaman.setAlpha(Math.round(mZaman.getAlpha() * cubuk));
            float zy = ParcaYazi.ortaTaban(mZaman, mCubuk.centerY());
            mZaman.setTextAlign(Paint.Align.LEFT);
            c.drawText(zaman(simdikiKonum()), PAY * d, zy, mZaman);
            mZaman.setTextAlign(Paint.Align.RIGHT);
            c.drawText("-" + zaman(mSure - simdikiKonum()), getWidth() - PAY * d, zy, mZaman);
        }
        for (int i = 0; i < mTuslar.size(); i++) tus(c, i, yazi);
    }

    private static int sol(int renk, float alfa) {
        return (renk & 0x00FFFFFF) | (Math.round((renk >>> 24) * alfa) << 24);
    }

    private void adlar(Canvas c, float cy, String baslik, String sanatci, int yazi, int ikinci, float alfa) {
        if (alfa <= 0f) return;
        float x = (PAY + KAPAK + 12) * d;
        float sag = getWidth() - (mCikis >= 0 ? PAY + CIKIS + 12 : PAY) * d;
        mBaslik.setColor(sol(yazi, alfa));
        mBaslik.setTextAlign(Paint.Align.LEFT);
        float isaret = mIsaretli ? 21 * d : 0f;
        String kisa = TextUtils.ellipsize(baslik, mBaslik, Math.max(0f, sag - x - isaret), TextUtils.TruncateAt.END).toString();
        boolean tek = sanatci.isEmpty() && mOneri < 0;
        float y1 = tek ? ParcaYazi.ortaTaban(mBaslik, cy) : cy - 3.5f * d;
        c.drawText(kisa, x, y1, mBaslik);
        if (mIsaretli) e(c, x + mBaslik.measureText(kisa) + 7 * d, y1, sol(ikinci, alfa));
        if (tek || mOneri >= 0) return;
        float boy = mSanatci.getTextSize();
        mSanatci.setTextSize(ParcaYazi.Stil.ALT_BASLIK.sp * d);
        mSanatci.setColor(sol(ikinci, alfa));
        c.drawText(TextUtils.ellipsize(sanatci, mSanatci, Math.max(0f, sag - x), TextUtils.TruncateAt.END).toString(), x,
                cy + 16.5f * d, mSanatci);
        mSanatci.setTextSize(boy);
    }

    private void oneri(Canvas c, int yazi) {
        float en = oneriEni();
        float x = kartX(mOneri);
        float y = kartY(mOneri);
        float b = Math.max(0f, Math.min(1.2f, mBas[numara(mOneri)].value()));
        float buyu = 1f + 0.05f * b;
        mR.set(x - en / 2f * buyu, y - 12 * d * buyu, x + en / 2f * buyu, y + 12 * d * buyu);
        mBoya.setColor((yazi & 0x00FFFFFF) | (Math.round(0x24 + 0x14 * b) << 24));
        LoxySquircle.draw(c, mR, mR.height() / 2f, mBoya);
        boolean acikYazi = (yazi & 0xFF) > 0x80;
        ParcaKenar.cizgi(c, mR, mR.height() / 2f, acikYazi ? LoxyColors.RAISED_DARK : 0xFFFFFFFF, acikYazi, d);
        float boy = mSanatci.getTextSize();
        mSanatci.setTextSize(ParcaYazi.Stil.DIPNOT.sp * d);
        mSanatci.setColor(yazi);
        mSanatci.setTextAlign(Paint.Align.CENTER);
        c.drawText(TextUtils.ellipsize(mTuslar.get(mOneri).ad, mSanatci, en - 18 * d, TextUtils.TruncateAt.END).toString(), x,
                ParcaYazi.ortaTaban(mSanatci, y), mSanatci);
        mSanatci.setTextAlign(Paint.Align.LEFT);
        mSanatci.setTextSize(boy);
    }

    private void tus(Canvas c, int i, int yazi) {
        if (i == mOneri) return;
        Tus t = mTuslar.get(i);
        float bx = kartX(i);
        float by = kartY(i);
        float b = Math.max(0f, Math.min(1.2f, mBas[numara(i)].value()));
        int renk = t.is == null ? (yazi & 0x00FFFFFF) | 0x59000000 : yazi;
        if (i == mCikis) {
            float r = CIKIS / 2f * d * (1f + 0.08f * b);
            mBoya.setColor((yazi & 0x00FFFFFF) | 0x24000000);
            c.drawCircle(bx, by, r, mBoya);
            ParcaKenar.daire(c, bx, by, r, (yazi & 0xFF) > 0x80 ? LoxyColors.RAISED_DARK : 0xFFFFFFFF, (yazi & 0xFF) > 0x80, d);
        } else if (b > 0.01f) {
            mBoya.setColor((renk & 0x00FFFFFF) | (Math.round(0x22 * Math.min(1f, b)) << 24));
            c.drawCircle(bx, by, 24 * d * (0.8f + 0.2f * Math.min(1f, b)), mBoya);
        }
        if (t.oynat) {
            oynatDuraklat(c, bx, by, 15 * d * (1f + 0.12f * b), renk);
            return;
        }
        if (t.simge == null) return;
        float g = (i == mCikis ? 20 : i == mSolTus || i == mSagTus ? 24 : 28) * d * (1f + 0.14f * b);
        t.simge.setBounds(Math.round(bx - g / 2f), Math.round(by - g / 2f), Math.round(bx + g / 2f), Math.round(by + g / 2f));
        t.simge.setTint(renk);
        t.simge.draw(c);
    }

    /** The "E" of a track with strong words. */
    private void e(Canvas c, float x, float taban, int renk) {
        float cy = taban - mBaslik.getTextSize() * 0.36f;
        mR.set(x, cy - 7 * d, x + 14 * d, cy + 7 * d);
        mBoya.setColor(sol(renk, 0.3f));
        LoxySquircle.draw(c, mR, 4.5f * d, mBoya);
        float boy = mZaman.getTextSize();
        mZaman.setTextSize(9.5f * d);
        mZaman.setColor(renk);
        mZaman.setTextAlign(Paint.Align.CENTER);
        c.drawText("E", mR.centerX(), ParcaYazi.ortaTaban(mZaman, cy), mZaman);
        mZaman.setTextSize(boy);
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void onDraw(Canvas c) {
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        boolean cam = ParcaCam.camli(this);
        int yazi = cam || koyu ? 0xFFFFFFFF : ramp.labelPrimary;
        int ikinci = cam || koyu ? 0x99FFFFFF : ramp.labelSecondary;
        if (mBicim == Bicim.MINI) {
            mini(c, ramp, koyu, cam, yazi, ikinci);
            return;
        }
        if (mBicim == Bicim.KART) {
            int m = mMurekkep != null ? mMurekkep | 0xFF000000 : koyu ? 0xFFFFFFFF : ramp.labelPrimary;
            kart(c, koyu, m, (m & 0x00FFFFFF) | 0xA6000000);
            return;
        }
        // title and artist
        mBaslik.setColor(yazi);
        mBaslik.setTextAlign(Paint.Align.LEFT);
        String b = mBaslikMetni.isEmpty() ? "Çalan bir şey yok" : mBaslikMetni;
        c.drawText(TextUtils.ellipsize(b, mBaslik, getWidth() - 40 * d, TextUtils.TruncateAt.END).toString(), 20 * d,
                34 * d, mBaslik);
        mSanatci.setColor(ikinci);
        c.drawText(TextUtils.ellipsize(mSanatciMetni, mSanatci, getWidth() - 40 * d, TextUtils.TruncateAt.END)
                .toString(), 20 * d, 56 * d, mSanatci);
        // the time bar
        if (mSure > 0) {
            cubukYeri(mCubuk);
            float oran = simdikiKonum() / (float) mSure;
            mBoya.setColor(cam || koyu ? 0x33FFFFFF : 0x1F000000);
            LoxySquircle.draw(c, mCubuk, mCubuk.height() / 2f, mBoya);
            mR.set(mCubuk.left, mCubuk.top, mCubuk.left + mCubuk.width() * oran, mCubuk.bottom);
            mBoya.setColor(cam || koyu ? (mKaydiriyor ? 0xFFFFFFFF : 0xB3FFFFFF) : (mKaydiriyor ? 0xFF000000
                    : 0x99000000));
            if (mR.width() > 0.5f) LoxySquircle.draw(c, mR, mCubuk.height() / 2f, mBoya);
            mZaman.setColor(ikinci);
            mZaman.setTextAlign(Paint.Align.LEFT);
            float zy = mCubuk.bottom + 20 * d;
            c.drawText(zaman(simdikiKonum()), mCubuk.left, zy, mZaman);
            mZaman.setTextAlign(Paint.Align.RIGHT);
            c.drawText("-" + zaman(mSure - simdikiKonum()), mCubuk.right, zy, mZaman);
            if (mKaydiriyor && mKaydirHiz > 0) {
                mZaman.setTextAlign(Paint.Align.CENTER);
                mZaman.setColor(yazi);
                c.drawText(HIZLAR[mKaydirHiz], getWidth() / 2f, zy, mZaman);
            }
        }
        // controls
        dugme(c, 0, mGeri, 30 * d, yazi);
        oynatDuraklat(c, dugmeX(1), dugmeY(), 22 * d * (1f + 0.12f * bas(1)), yazi);
        dugme(c, 2, mIleri, 30 * d, yazi);
    }

    private float bas(int i) {
        return Math.max(0f, Math.min(1.2f, mBas[i].value()));
    }

    private void dugme(Canvas c, int i, ParcaSembol s, float boy, int renk) {
        float b = bas(i);
        float g = boy * (1f + 0.14f * b);
        float cx = dugmeX(i);
        float cy = dugmeY();
        if (b > 0.01f) {
            // a soft disc under the finger
            float r = 26 * d * (0.8f + 0.2f * Math.min(1f, b));
            mBoya.setColor((renk & 0x00FFFFFF) | (Math.round(0x22 * Math.min(1f, b)) << 24));
            mR.set(cx - r, cy - r, cx + r, cy + r);
            LoxySquircle.draw(c, mR, r, mBoya);
        }
        s.setBounds(Math.round(cx - g / 2f), Math.round(cy - g / 2f), Math.round(cx + g / 2f),
                Math.round(cy + g / 2f));
        s.setTint(renk);
        s.draw(c);
    }

    /**
     * Play ↔ pause as one shape: two quads. At 0 they are the two halves of the triangle ▶ (split down the
     * middle); at 1 they are the two bars ❚❚. In between their corners travel on the spring.
     */
    private void oynatDuraklat(Canvas c, float cx, float cy, float r, int renk) {
        float t = Math.max(-0.1f, Math.min(1.1f, mOynuyor.value()));
        float b = mBicim == Bicim.KART ? 0f : bas(1);   // the card draws its own touch, under any button
        if (b > 0.01f) {
            float rr = r * 1.6f * (0.8f + 0.2f * Math.min(1f, b));
            mBoya.setColor((renk & 0x00FFFFFF) | (Math.round(0x22 * Math.min(1f, b)) << 24));
            mR.set(cx - rr, cy - rr, cx + rr, cy + rr);
            LoxySquircle.draw(c, mR, rr, mBoya);
        }
        // the triangle is two halves that lie on each other in the middle; its point is cut a little so that it can be round
        float h = r;
        float[][] ucgenSol = {{-0.75f * r, -h}, {0.09f * r, -h * 0.53f}, {0.09f * r, h * 0.53f}, {-0.75f * r, h}};
        float[][] ucgenSag = {{0.05f * r, -h * 0.554f}, {0.92f * r, -h * 0.063f}, {0.92f * r, h * 0.063f}, {0.05f * r, h * 0.554f}};
        float bw = 0.52f * r;
        float ara = 0.36f * r;
        float[][] cubukSol = {{-ara - bw, -h * 0.92f}, {-ara, -h * 0.92f}, {-ara, h * 0.92f}, {-ara - bw, h * 0.92f}};
        float[][] cubukSag = {{ara, -h * 0.92f}, {ara + bw, -h * 0.92f}, {ara + bw, h * 0.92f}, {ara, h * 0.92f}};
        mBoya.setColor(renk);
        mYol.rewind();
        // where the halves meet there is a corner only once they part
        float dis = 0.19f * r;
        float ic = dis * Math.max(0f, Math.min(1f, t));
        dortgen(mYol, cx, cy, ucgenSol, cubukSol, t, dis, ic, ic, dis);
        dortgen(mYol, cx, cy, ucgenSag, cubukSag, t, ic, dis, dis, ic);
        c.drawPath(mYol, mBoya);
    }

    /** A four-cornered shape on its way from [a] to [b]; [yuvarlak] = how far from each corner its rounding begins. */
    private static void dortgen(Path p, float cx, float cy, float[][] a, float[][] b, float t, float... yuvarlak) {
        float[] x = new float[4];
        float[] y = new float[4];
        for (int i = 0; i < 4; i++) {
            x[i] = cx + a[i][0] + (b[i][0] - a[i][0]) * t;
            y[i] = cy + a[i][1] + (b[i][1] - a[i][1]) * t;
        }
        for (int i = 0; i < 4; i++) {
            int o = (i + 3) % 4;
            int s = (i + 1) % 4;
            float uo = (float) Math.hypot(x[o] - x[i], y[o] - y[i]);
            float us = (float) Math.hypot(x[s] - x[i], y[s] - y[i]);
            float go = uo < 0.01f ? 0f : Math.min(yuvarlak[i], uo / 2f) / uo;
            float gs = us < 0.01f ? 0f : Math.min(yuvarlak[i], us / 2f) / us;
            float bx = x[i] + (x[o] - x[i]) * go;
            float by = y[i] + (y[o] - y[i]) * go;
            if (i == 0) p.moveTo(bx, by);
            else p.lineTo(bx, by);
            p.quadTo(x[i], y[i], x[i] + (x[s] - x[i]) * gs, y[i] + (y[s] - y[i]) * gs);
        }
        p.close();
    }

    private void mini(Canvas c, LoxyColors.Ramp ramp, boolean koyu, boolean cam, int yazi, int ikinci) {
        miniKapsul(mR);
        if (!cam) {
            mBoya.setColor(koyu ? LoxyColors.RAISED_DARK : 0xFFFFFFFF);
            mBoya.setShadowLayer(14 * d, 0, 4 * d, 0x29000000);
            LoxySquircle.draw(c, mR, mR.height() / 2f, mBoya);
            mBoya.clearShadowLayer();
        } else {
            invalidateOutline();
        }
        float s = 1f + 0.03f * bas(3);
        RectF kap = new RectF(mR.left + 8 * d, mR.top + 8 * d, mR.left + 8 * d + (mR.height() - 16 * d),
                mR.bottom - 8 * d);
        kapak(c, kap, 9 * d * s, koyu);
        float x = kap.right + 12 * d;
        float sag = dugmeX(1) - 26 * d;
        mBaslik.setColor(yazi);
        mBaslik.setTextAlign(Paint.Align.LEFT);
        String b = mBaslikMetni.isEmpty() ? "Çalan bir şey yok" : mBaslikMetni;
        c.drawText(TextUtils.ellipsize(b, mBaslik, sag - x, TextUtils.TruncateAt.END).toString(), x,
                mR.centerY() - 2 * d, mBaslik);
        mSanatci.setColor(ikinci);
        c.drawText(TextUtils.ellipsize(mSanatciMetni, mSanatci, sag - x, TextUtils.TruncateAt.END).toString(), x,
                mR.centerY() + 17 * d, mSanatci);
        oynatDuraklat(c, dugmeX(1), dugmeY(), 11 * d * (1f + 0.12f * bas(1)), yazi);
        dugme(c, 2, mIleri, 24 * d, yazi);
        // the thin progress line under the capsule's text (the reference's mini player shows none; ours does,
        // a hairline, only while something with a length plays)
        if (mSure > 0) {
            float oran = simdikiKonum() / (float) mSure;
            RectF cizgi = new RectF(x, mR.bottom - 9 * d, sag, mR.bottom - 7 * d);
            mBoya.setColor((yazi & 0x00FFFFFF) | 0x26000000);
            LoxySquircle.draw(c, cizgi, cizgi.height() / 2f, mBoya);
            cizgi.right = cizgi.left + cizgi.width() * oran;
            mBoya.setColor((yazi & 0x00FFFFFF) | 0x99000000);
            if (cizgi.width() > 0.5f) LoxySquircle.draw(c, cizgi, cizgi.height() / 2f, mBoya);
        }
    }

    /** The artwork in a continuous-corner square; a note symbol on a soft fill when there is none. */
    private void kapak(Canvas c, RectF r, float k, boolean koyu) {
        mYol.rewind();
        LoxySquircle.addRect(mYol, r, k, LoxySquircle.N_APP_ICON);
        if (mKapak != null) {
            if (mGolgeninKapagi != mKapak) {
                mKapakGolge = new BitmapShader(mKapak, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                mGolgeninKapagi = mKapak;
            }
            Shader sh = mKapakGolge;
            float sc = Math.max(r.width() / mKapak.getWidth(), r.height() / mKapak.getHeight());
            mM.setScale(sc, sc);
            mM.postTranslate(r.centerX() - mKapak.getWidth() * sc / 2f, r.centerY() - mKapak.getHeight() * sc / 2f);
            sh.setLocalMatrix(mM);
            mKapakBoya.setShader(sh);
            c.drawPath(mYol, mKapakBoya);
            mKapakBoya.setShader(null);
            return;
        }
        mBoya.setColor(koyu ? 0xFF3A3A3C : 0xFFE5E5EA);
        c.drawPath(mYol, mBoya);
        int g = Math.round(r.width() * 0.46f);
        mNota.setBounds(Math.round(r.centerX() - g / 2f), Math.round(r.centerY() - g / 2f),
                Math.round(r.centerX() + g / 2f), Math.round(r.centerY() + g / 2f));
        mNota.setTint(koyu ? 0x99FFFFFF : 0x80000000);
        mNota.draw(c);
    }

    // ------------------------------------------------------------------ touch

    /** 0 back, 1 play / pause, 2 forward, 3 the mini capsule, 4 the time bar, -1 nothing. */
    private int bolge(float x, float y) {
        if (mBicim == Bicim.KART) {
            int en = -1;
            double yakin = 30 * d;
            for (int i = 0; i < mTuslar.size(); i++) {
                double u = i == mOneri && Math.abs(x - kartX(i)) < oneriEni() / 2f && Math.abs(y - kartY(i)) < 20 * d ? 0
                        : Math.hypot(x - kartX(i), y - kartY(i));
                if (mTuslar.get(i).is != null && u < yakin) {
                    yakin = u;
                    en = numara(i);
                }
            }
            if (en >= 0 || mSure <= 0 || !mKaydirilabilir || acik() < 0.9f) return en;
            cubukYeri(mCubuk);
            return y > mCubuk.top - 16 * d && y < mCubuk.bottom + 16 * d && x > mCubuk.left - 12 * d && x < mCubuk.right + 12 * d
                    ? 4 : -1;
        }
        for (int i = mBicim == Bicim.MINI ? 1 : 0; i <= 2; i++) {
            if (Math.hypot(x - dugmeX(i), y - dugmeY()) < 30 * d) return i;
        }
        if (mBicim == Bicim.MINI) {
            miniKapsul(mR);
            return mR.contains(x, y) ? 3 : -1;
        }
        if (mSure > 0) {
            cubukYeri(mCubuk);
            if (y > mCubuk.top - 22 * d && y < mCubuk.bottom + 22 * d) return 4;
        }
        return -1;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        float x = e.getX();
        float y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                mBasilan = bolge(x, y);
                if (mBasilan < 0) return false;
                mInisX = x;
                mInisY = y;
                if (mBasilan == 4 && mBicim == Bicim.KART) {
                    // the card lies in a row of cards that is swiped, in a list that is scrolled: the bar takes the finger
                    // only when it goes sideways and is not in a hurry (sahiplen)
                    if (mHizOlcer == null) mHizOlcer = android.view.VelocityTracker.obtain();
                    else mHizOlcer.clear();
                    mHizOlcer.addMovement(e);
                    mBekliyor = true;
                    mCubukKalin.animateTo(1f);
                    return true;
                }
                if (mBicim != Bicim.KART) getParent().requestDisallowInterceptTouchEvent(true);
                if (mBasilan == 4) {
                    mKaydiriyor = true;
                    mKaydirKonum = simdikiKonum();
                    mKaydirX = x;
                    mKaydirY = y;
                    mKaydirHiz = 0;
                    mCubukKalin.animateTo(1f);
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                } else {
                    mBas[mBasilan].animateTo(1f);
                }
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE:
                if (mBekliyor) {
                    mHizOlcer.addMovement(e);
                    sahiplen(x, y);
                } else if (mKaydiriyor) {
                    cubukYeri(mCubuk);
                    // farther below the bar = slower scrubbing
                    float asagi = y - mCubuk.bottom;
                    int hiz = asagi < 60 * d ? 0 : asagi < 120 * d ? 1 : asagi < 180 * d ? 2 : 3;
                    if (hiz != mKaydirHiz) {
                        mKaydirHiz = hiz;
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    }
                    float dx = (x - mKaydirX) * HIZ_CARPAN[mKaydirHiz];
                    mKaydirX = x;
                    mKaydirKonum = Math.max(0, Math.min(mSure, mKaydirKonum + (long) (dx / mCubuk.width() * mSure)));
                    if (mDinleyici != null) mDinleyici.kaydiriliyor(mKaydirKonum);
                    invalidate();
                } else if (mBasilan >= 0 && mBasilan != 4 && mBasilan != bolge(x, y)) {
                    mBas[mBasilan].animateTo(0f);
                    mBasilan = -1;
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (mBekliyor) {
                    // a tap on the bar: there
                    mBekliyor = false;
                    cubukYeri(mCubuk);
                    mKaydirKonum = Math.max(0, Math.min(mSure, (long) ((x - mCubuk.left) / mCubuk.width() * mSure)));
                    mKaydiriyor = true;
                    if (mDinleyici != null) mDinleyici.kaydiriliyor(mKaydirKonum);
                }
                if (mKaydiriyor) {
                    mKaydiriyor = false;
                    mCubukKalin.animateTo(0f);
                    mKonum = mKaydirKonum;
                    mKonumZamani = SystemClock.elapsedRealtime();
                    mAramaSonu = SystemClock.uptimeMillis() + 900;
                    if (mDinleyici != null) mDinleyici.konumSecildi(mKaydirKonum);
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                } else if (mBasilan >= 0 && mBasilan != 4) {
                    mBas[mBasilan].animateTo(0f);
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    calistir(mBasilan);
                }
                mBasilan = -1;
                invalidate();
                return true;
            case MotionEvent.ACTION_CANCEL:
                mCubukKalin.animateTo(0f);
                mBekliyor = false;
                if (mKaydiriyor) {
                    mKaydiriyor = false;
                    if (mDinleyici != null) mDinleyici.kaydirmaBirakildi();
                }
                if (mBasilan >= 0) mBas[mBasilan].animateTo(0f);
                mBasilan = -1;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    /** Whether the finger that came down on the card's time bar moves the time; decided once, before anyone else takes it. */
    private void sahiplen(float x, float y) {
        float dx = Math.abs(x - mInisX);
        float dy = Math.abs(y - mInisY);
        if (Math.max(dx, dy) < 4 * d) return;
        mBekliyor = false;
        mHizOlcer.computeCurrentVelocity(1000);
        if (dy >= dx || Math.abs(mHizOlcer.getXVelocity()) > 700 * d) {
            // a swipe over the bar goes on to the row of cards or the list
            mCubukKalin.animateTo(0f);
            return;
        }
        getParent().requestDisallowInterceptTouchEvent(true);
        mKaydirKonum = simdikiKonum();
        mKaydiriyor = true;
        mKaydirX = x;
        mKaydirY = y;
        mKaydirHiz = 0;
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        invalidate();
    }

    private void calistir(int i) {
        if (mBicim == Bicim.KART) {
            int y = yer(i);
            if (y < mTuslar.size() && mTuslar.get(y).is != null) mTuslar.get(y).is.run();
            return;
        }
        if (mDinleyici == null) return;
        switch (i) {
            case 0:
                mDinleyici.geri();
                break;
            case 1:
                mDinleyici.oynatDuraklat();
                break;
            case 2:
                mDinleyici.ileri();
                break;
            case 3:
                mDinleyici.ac();
                break;
            default:
                break;
        }
    }

    // ------------------------------------------------------------------ accessibility

    private static final int A_OYNAT = View.generateViewId();
    private static final int A_ILERI = View.generateViewId();
    private static final int A_GERI = View.generateViewId();

    @Override
    public CharSequence getAccessibilityClassName() {
        return android.widget.SeekBar.class.getName();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        String b = mBaslikMetni.isEmpty() ? "Çalan bir şey yok" : mBaslikMetni
                + (mSanatciMetni.isEmpty() ? "" : ", " + mSanatciMetni);
        info.setContentDescription(b);
        info.setStateDescription((mCaliyor ? "Çalıyor" : "Duraklatıldı")
                + (mSure > 0 ? ", " + zaman(simdikiKonum()) + " / " + zaman(mSure) : ""));
        if (mBicim != Bicim.KART) {
            info.addAction(new AccessibilityNodeInfo.AccessibilityAction(A_OYNAT, mCaliyor ? "Duraklat" : "Oynat"));
            info.addAction(new AccessibilityNodeInfo.AccessibilityAction(A_ILERI, "Sonraki"));
        }
        if (mBicim == Bicim.TAM) info.addAction(new AccessibilityNodeInfo.AccessibilityAction(A_GERI, "Önceki"));
        if (mSure > 0) {
            info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT,
                    0, mSure / 1000f, simdikiKonum() / 1000f));
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        }
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle args) {
        if (action == A_OYNAT) {
            calistir(1);
            return true;
        }
        if (action == A_ILERI) {
            calistir(2);
            return true;
        }
        if (action == A_GERI) {
            calistir(0);
            return true;
        }
        if (mSure > 0 && (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                || action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) {
            long k = simdikiKonum() + (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? 10_000 : -10_000);
            k = Math.max(0, Math.min(mSure, k));
            mKonum = k;
            mKonumZamani = SystemClock.elapsedRealtime();
            if (mDinleyici != null) mDinleyici.konumSecildi(k);
            invalidate();
            return true;
        }
        return super.performAccessibilityAction(action, args);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (mCaliyor) post(mTik);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(mTik);
        mOynuyor.stop();
        mYaziGecis.snapTo(1f);
        mKapakGecis.snapTo(1f);
        mEskiKapak = null;
        mBekliyor = false;
        super.onDetachedFromWindow();
    }

    /** The card's buttons are things of their own for a screen reader. */
    private final android.view.accessibility.AccessibilityNodeProvider mOkuyucu =
            new android.view.accessibility.AccessibilityNodeProvider() {
        @Override
        public AccessibilityNodeInfo createAccessibilityNodeInfo(int id) {
            if (id == HOST_VIEW_ID) {
                AccessibilityNodeInfo n = AccessibilityNodeInfo.obtain(ParcaOynatici.this);
                onInitializeAccessibilityNodeInfo(n);
                for (int i = 0; i < mTuslar.size(); i++) n.addChild(ParcaOynatici.this, i);
                return n;
            }
            if (id < 0 || id >= mTuslar.size()) return null;
            Tus t = mTuslar.get(id);
            AccessibilityNodeInfo n = AccessibilityNodeInfo.obtain(ParcaOynatici.this, id);
            n.setPackageName(getContext().getPackageName());
            n.setClassName(android.widget.Button.class.getName());
            n.setContentDescription(t.ad);
            n.setParent(ParcaOynatici.this);
            n.setEnabled(t.is != null);
            n.setClickable(true);
            n.setVisibleToUser(isShown());
            n.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);
            int r = Math.round(24 * d);
            int[] p = new int[2];
            getLocationOnScreen(p);
            int cx = p[0] + Math.round(kartX(id));
            int cy = p[1] + Math.round(kartY(id));
            n.setBoundsInScreen(new android.graphics.Rect(cx - r, cy - r, cx + r, cy + r));
            return n;
        }

        @Override
        public boolean performAction(int id, int action, Bundle args) {
            if (id == HOST_VIEW_ID) return performAccessibilityAction(action, args);
            if (action != AccessibilityNodeInfo.ACTION_CLICK || id < 0 || id >= mTuslar.size()) return false;
            calistir(numara(id));
            return true;
        }
    };

    @Override
    public android.view.accessibility.AccessibilityNodeProvider getAccessibilityNodeProvider() {
        return mBicim == Bicim.KART ? mOkuyucu : super.getAccessibilityNodeProvider();
    }
}
