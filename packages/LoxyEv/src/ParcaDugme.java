/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.Choreographer;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

/**
 * Loxy button (item 161.2), from Stüdyo round "düğme" (v1–v7) and the reference's metrics.
 *
 * <p>The user's rules for buttons: no square or rounded-rectangle buttons — capsules and circles only ("kare buton
 * olmaz"); vivid colour like the reference's Done button ("renk canlılığı, Apple'a çok benzesin"); every part
 * swells a little and settles back ("yay efekti, biraz daha fazla genişlesin sonra geri sönsün"); and with
 * {@link #setLiquidGlass} the button is our glass, the recipe chosen by its kind ({@link ParcaCamTarifi.Dugme}).
 *
 * <p>Kinds: prominent (filled accent, white label), secondary (grey, primary label), plain (accent label, no
 * surface; glass rises under the finger), destructive (grey, red label), symbol circle (toolbar, sheet header) and
 * prominent circle (Done ✓). Sizes from the reference: 28 / 34 / 44 / 50 / 56 dp; labels 13 / 15 / 17 / 17 / 17 sp
 * semibold. A symbol before the label, a loading state (eight-petal indicator before the label, the label may
 * change: "Kaydet" → "Kaydediliyor"), a selected state for circles (white disc, dark symbol), disabled state.
 *
 * <p>Press: the button grows 8.5 % on {@link ParcaYay#BASMA} and springs back past its size before settling; flat
 * filled buttons darken a little, plain ones fade, glass ones bend more and swell. Haptic tick on release.
 *
 * <p>10 Dec (161.2, the rest): two more kinds — outlined (an accent ring, accent label) and clear (only a thin rim;
 * with glass it is the clear glass); a symbol after the label ({@link #sonSembol}: "Devam ›", "Seç ⌄"); a second
 * line under the label ({@link #altYazi}: "Uygula" / "3 değişiklik"); a success state ({@link #basari}: the
 * indicator or the symbol becomes a tick that is written in, the prominent colour turns green, the label may
 * change — "Kaydedildi"); and the standard buttons as ready-made ones: {@link #geri}, {@link #geriYazili},
 * {@link #kapat}, {@link #bitti}, {@link #paylas}, {@link #bilgi}, {@link #ekle}, {@link #kaldir},
 * {@link #dahaFazla}.
 */
public class ParcaDugme extends View implements CamliParca {

    public enum Tur {
        BIRINCIL, IKINCIL, DUZ, YIKICI, DAIRE, DAIRE_BIRINCIL,
        /** An accent ring and an accent label, nothing inside. */
        CERCEVELI,
        /** Clear: only a thin rim (with glass: the clear glass, the picture behind shows through). */
        KENAR
    }

    public enum Boy {
        MINI(28f, ParcaYazi.Stil.DIPNOT_KALIN, 12f),
        KUCUK(34f, ParcaYazi.Stil.ALT_BASLIK_KALIN, 14f),
        ORTA(44f, ParcaYazi.Stil.GOVDE_KALIN, 18f),
        BUYUK(50f, ParcaYazi.Stil.GOVDE_KALIN, 20f),
        COK_BUYUK(56f, ParcaYazi.Stil.GOVDE_KALIN, 22f);

        final float yukseklik;
        final ParcaYazi.Stil stil;
        final float yatayDolgu;

        Boy(float yukseklik, ParcaYazi.Stil stil, float yatayDolgu) {
            this.yukseklik = yukseklik;
            this.stil = stil;
            this.yatayDolgu = yatayDolgu;
        }
    }

    private final float mDensity;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mText;
    private final RectF mGovde = new RectF();
    private final RectF mCizim = new RectF();
    private final LoxySpringValue mBasili;
    private Tur mTur = Tur.BIRINCIL;
    private Boy mBoy = Boy.BUYUK;
    private Boolean mKoyuZorla;
    private Integer mRenk;
    private String mYazi = "";
    private String mYukleniyorYazi;
    private ParcaSembol mSembol;
    private ParcaSembol mSonSembol;
    private final ParcaSembol mTik = ParcaSembol.of(ParcaSembol.ONAY, ParcaSembol.Agirlik.KALIN);
    private String mAltYazi;
    private final TextPaint mAltText;
    private final LoxySpringValue mBasari;
    private boolean mBasarili;
    private String mBasariYazi;
    private boolean mSecili;
    private boolean mYukleniyor;
    private boolean mTamGenislik;
    private float mDonme;
    private long mSonKare;
    private final Choreographer.FrameCallback mDondur = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long t) {
            if (!mYukleniyor) return;
            if (mSonKare != 0) mDonme = (mDonme + (t - mSonKare) / 1e9f * 1.25f) % 1f;
            mSonKare = t;
            invalidate();
            Choreographer.getInstance().postFrameCallback(this);
        }
    };

    public ParcaDugme(Context context) {
        this(context, null);
    }

    public ParcaDugme(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDensity = getResources().getDisplayMetrics().density;
        mText = ParcaYazi.boya(mBoy.stil, mDensity);
        mText.setTextAlign(Paint.Align.CENTER);
        mBasili = new LoxySpringValue(0f, ParcaYay.uygun(context, ParcaYay.BASMA), (v, vel, s) -> invalidate());
        mBasari = new LoxySpringValue(0f, ParcaYay.uygun(context, ParcaYay.APPLE_SMOOTH), (v, vel, s) -> {
            mTik.setCizim(Math.max(0f, Math.min(1f, v)));
            invalidate();
        });
        mAltText = ParcaYazi.boya(ParcaYazi.Stil.ACIKLAMA1, mDensity);
        mAltText.setTextAlign(Paint.Align.CENTER);
        camSekli();
        setClickable(true);
        setFocusable(true);
        // Apple's functional layer is glass by default (Anayasa Madde 71, LOXY_SIVI_CAM_YERLERI D1)
        ParcaCam.varsayilan(this, () -> mTur != Tur.DUZ && mTur != Tur.CERCEVELI);
    }

    // ------------------------------------------------------------------ API (chainable)

    public ParcaDugme tur(Tur t) {
        mTur = t == null ? Tur.BIRINCIL : t;
        // a plain text button is not glass; every other kind is (Anayasa Madde 71)
        ParcaCam.varsayilaniYenile(this);
        requestLayout();
        invalidate();
        return this;
    }

    public ParcaDugme boy(Boy b) {
        mBoy = b == null ? Boy.BUYUK : b;
        ParcaYazi.uygula(mText, mBoy.stil, mDensity);
        requestLayout();
        invalidate();
        return this;
    }

    public ParcaDugme yazi(String y) {
        mYazi = y == null ? "" : y;
        setContentDescription(mYazi);
        requestLayout();
        invalidate();
        return this;
    }

    /** A symbol: alone in a circle kind, before the label in a capsule kind. */
    public ParcaDugme sembol(int sembol) {
        mSembol = sembol < 0 ? null : ParcaSembol.of(sembol, ParcaSembol.Agirlik.YARI_KALIN);
        requestLayout();
        invalidate();
        return this;
    }

    /** A symbol after the label ("Devam ›", "Seç ⌄"); -1 takes it away. */
    public ParcaDugme sonSembol(int sembol) {
        mSonSembol = sembol < 0 ? null : ParcaSembol.of(sembol, ParcaSembol.Agirlik.YARI_KALIN);
        requestLayout();
        invalidate();
        return this;
    }

    /** A second, smaller line under the label (sizes 44 dp and up); null takes it away. */
    public ParcaDugme altYazi(String a) {
        mAltYazi = a;
        requestLayout();
        invalidate();
        return this;
    }

    /**
     * Success: the loading indicator (or the symbol) becomes a tick written in on a spring, a prominent button turns
     * green, and the label may change ("Kaydedildi"); false goes back to the normal look.
     */
    public ParcaDugme basari(boolean b, String yazi) {
        if (b && mYukleniyor) yukleniyor(false, null);
        mBasarili = b;
        mBasariYazi = yazi;
        if (b) {
            mTik.setCizim(0f);
            mBasari.snapTo(0f);
            mBasari.animateTo(1f);
            performHapticFeedback(HapticFeedbackConstants.CONFIRM);
            announceForAccessibility(yazi != null ? yazi : "Tamamlandı");
        } else {
            mBasari.animateTo(0f);
        }
        requestLayout();
        invalidate();
        return this;
    }

    public boolean basarili() {
        return mBasarili;
    }

    // ------------------------------------------------------------------ the standard buttons

    /** Back as a glass circle "‹" (navigation bars). */
    public static ParcaDugme geri(Context c) {
        return daireDugme(c, ParcaSembol.GERI, "Geri");
    }

    /** Back as a capsule "‹ Geri" (or the previous page's name). */
    public static ParcaDugme geriYazili(Context c, String onceki) {
        ParcaDugme d = new ParcaDugme(c).tur(Tur.DUZ).boy(Boy.ORTA).sembol(ParcaSembol.GERI)
                .yazi(onceki == null ? "Geri" : onceki);
        d.setLiquidGlass(true);
        return d;
    }

    /** Close: an X in a glass circle (sheets, popovers). */
    public static ParcaDugme kapat(Context c) {
        return daireDugme(c, ParcaSembol.KAPAT, "Kapat");
    }

    /** Done: an accent circle with a tick; grey and disabled until there is something to save. */
    public static ParcaDugme bitti(Context c, boolean etkin) {
        ParcaDugme d = new ParcaDugme(c).tur(Tur.DAIRE_BIRINCIL).boy(Boy.ORTA).sembol(ParcaSembol.ONAY)
                .aciklama("Bitti");
        d.setLiquidGlass(true);
        d.setEnabled(etkin);
        return d;
    }

    public static ParcaDugme paylas(Context c) {
        return daireDugme(c, ParcaSembol.PAYLAS, "Paylaş");
    }

    public static ParcaDugme bilgi(Context c) {
        return daireDugme(c, ParcaSembol.BILGI, "Bilgi");
    }

    public static ParcaDugme ekle(Context c) {
        return daireDugme(c, ParcaSembol.ARTI, "Ekle");
    }

    public static ParcaDugme kaldir(Context c) {
        return daireDugme(c, ParcaSembol.EKSI, "Kaldır");
    }

    public static ParcaDugme dahaFazla(Context c) {
        return daireDugme(c, ParcaSembol.DAHA, "Daha fazla");
    }

    private static ParcaDugme daireDugme(Context c, int sembol, String ad) {
        ParcaDugme d = new ParcaDugme(c).tur(Tur.DAIRE).boy(Boy.ORTA).sembol(sembol).aciklama(ad);
        d.setLiquidGlass(true);
        return d;
    }

    /** Spoken label for symbol-only buttons. */
    public ParcaDugme aciklama(String a) {
        setContentDescription(a);
        return this;
    }

    /** A colour other than the accent (prominent fill, plain label). */
    public ParcaDugme renk(int r) {
        mRenk = r;
        invalidate();
        return this;
    }

    public ParcaDugme tamGenislik(boolean t) {
        mTamGenislik = t;
        requestLayout();
        return this;
    }

    public ParcaDugme koyu(Boolean k) {
        mKoyuZorla = k;
        invalidate();
        return this;
    }

    /** Circle kinds: the selected look (white disc, dark symbol). */
    public ParcaDugme secili(boolean s) {
        mSecili = s;
        invalidate();
        return this;
    }

    /** Loading: an eight-petal indicator before the label, optionally another label ("Kaydediliyor"). */
    public ParcaDugme yukleniyor(boolean y, String yazi) {
        mYukleniyor = y;
        mYukleniyorYazi = yazi;
        mSonKare = 0;
        if (y) Choreographer.getInstance().postFrameCallback(mDondur);
        else Choreographer.getInstance().removeFrameCallback(mDondur);
        setEnabled(!y);
        requestLayout();
        invalidate();
        return this;
    }

    // ------------------------------------------------------------------ measuring

    private boolean koyu() {
        if (mKoyuZorla != null) return mKoyuZorla;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    private boolean daire() {
        return mTur == Tur.DAIRE || mTur == Tur.DAIRE_BIRINCIL;
    }

    private String gorunenYazi() {
        if (mBasarili && mBasariYazi != null) return mBasariYazi;
        return mYukleniyor && mYukleniyorYazi != null ? mYukleniyorYazi : mYazi;
    }

    private boolean onSembolVar() {
        return mSembol != null || mYukleniyor || mBasarili;
    }

    private boolean ikiSatir() {
        return mAltYazi != null && mBoy.yukseklik >= 44f && !daire();
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int h = Math.round(mBoy.yukseklik * mDensity);
        int w;
        if (daire()) {
            w = h;
        } else {
            float icerik = mText.measureText(gorunenYazi());
            if (ikiSatir()) icerik = Math.max(icerik, mAltText.measureText(mAltYazi));
            if (onSembolVar()) icerik += mBoy.yukseklik * 0.42f * mDensity + 8 * mDensity;
            if (mSonSembol != null) icerik += mBoy.yukseklik * 0.32f * mDensity + 6 * mDensity;
            w = Math.round(icerik + 2 * mBoy.yatayDolgu * mDensity);
            w = Math.max(w, h);
        }
        int pad = Math.round(8 * mDensity); // room for the swell and the shadow
        int ws = mTamGenislik ? MeasureSpec.getSize(wSpec) : resolveSize(w + 2 * pad, wSpec);
        setMeasuredDimension(ws, resolveSize(h + 2 * pad, hSpec));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        float bh = mBoy.yukseklik * mDensity;
        float pad = 8 * mDensity;
        float bw = daire() ? bh : w - 2 * pad;
        float cx = w / 2f;
        float cy = h / 2f;
        mGovde.set(cx - bw / 2f, cy - bh / 2f, cx + bw / 2f, cy + bh / 2f);
        invalidateOutline();
    }

    // ------------------------------------------------------------------ drawing

    private int vurgu(boolean koyu) {
        int v = mRenk != null ? mRenk : LoxyColors.pick(LoxyColors.BLUE, koyu);
        float b = Math.max(0f, Math.min(1f, mBasari.value()));
        if (b > 0.001f && (mTur == Tur.BIRINCIL || mTur == Tur.DAIRE_BIRINCIL)) {
            v = LoxyColors.mix(v, LoxyColors.pick(LoxyColors.GREEN, koyu), b);
        }
        return v;
    }

    /** The accent exactly as the system colour (iOS 26 values in LoxyColors are already the vivid ones). */
    private int canli(int c) {
        return c;
    }

    @Override
    protected void onDraw(Canvas c) {
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        boolean cam = ParcaCam.camli(this);
        boolean etkin = isEnabled() || mYukleniyor;
        float b = Math.max(0f, Math.min(1.2f, mBasili.value())) * ParcaYay.sismeCarpani(getContext());
        float b1 = Math.min(1f, b);
        float k = 1f + ParcaYay.Sisme.DUGME * b;
        // a wide button grows only as far as the room around it (never cut at the view edge)
        float kx = Math.min(k, (getWidth() - 2f * mDensity) / Math.max(1f, mGovde.width()));
        float ky = Math.min(k, (getHeight() - 2f * mDensity) / Math.max(1f, mGovde.height()));
        mCizim.set(mGovde);
        float cx = mCizim.centerX();
        float cy = mCizim.centerY();
        mCizim.set(cx - mGovde.width() * kx / 2f, cy - mGovde.height() * ky / 2f, cx + mGovde.width() * kx / 2f,
                cy + mGovde.height() * ky / 2f);
        float r = mCizim.height() / 2f;
        int renk = canli(vurgu(koyu));
        int yazi;
        if (!etkin) c.saveLayerAlpha(null, cam ? 150 : 100);
        if (cam) {
            // THE glass is behind (shape = the capsule); a prominent button lays its colour on it
            int dolgu = 0;
            if (mSecili && daire()) dolgu = 0xF2FFFFFF;
            else if (mTur == Tur.BIRINCIL || mTur == Tur.DAIRE_BIRINCIL) dolgu = (renk & 0x00FFFFFF) | 0xE0000000;
            ParcaCamKatmani katman = ParcaCam.katman(this);
            if (katman != null) {
                // 10 Dec (note 79, "onlarda sıvı cam yok"): the colour is carried inside the glass (72 %), so the
                // bend, the hairline and the picture behind still show; a press deepens it a little
                int ton = 0;
                if (dolgu != 0) {
                    int a = (dolgu >>> 24) == 0xF2 ? 0xD9 : 0xB8;
                    ton = (LoxyColors.mix(dolgu, 0xFF000000, 0.10f * b1) & 0x00FFFFFF) | (a << 24);
                }
                katman.setTon(ton);
            } else if (dolgu != 0) {
                mPaint.setColor(LoxyColors.mix(dolgu, 0xFF000000, 0.10f * b1));
                LoxySquircle.draw(c, mCizim, r, mPaint);
            }
            yazi = yaziRengi(koyu, ramp, renk, true);
        } else {
            int dolgu = duzDolgu(koyu, ramp, renk);
            if (dolgu != 0) {
                // filled buttons darken a little under the finger
                mPaint.setColor(LoxyColors.mix(dolgu, 0xFF000000, 0.12f * b1));
                LoxySquircle.draw(c, mCizim, r, mPaint);
            }
            if (mTur == Tur.CERCEVELI || mTur == Tur.KENAR) {
                // the ring: accent for outlined, a hairline of the label colour for clear; a press fills a tint
                float cizgi = (mTur == Tur.CERCEVELI ? 1.5f : 1f) * mDensity;
                if (b1 > 0.01f) {
                    mPaint.setColor((mTur == Tur.CERCEVELI ? renk : ramp.labelPrimary) & 0x00FFFFFF
                            | (Math.round(255 * 0.12f * b1) << 24));
                    LoxySquircle.draw(c, mCizim, r, mPaint);
                }
                mPaint.setStyle(Paint.Style.STROKE);
                mPaint.setStrokeWidth(cizgi);
                mPaint.setColor(mTur == Tur.CERCEVELI ? renk : (ramp.labelTertiary));
                RectF h = new RectF(mCizim);
                h.inset(cizgi / 2f, cizgi / 2f);
                LoxySquircle.draw(c, h, h.height() / 2f, mPaint);
                mPaint.setStyle(Paint.Style.FILL);
            }
            yazi = yaziRengi(koyu, ramp, renk, false);
            if (mTur == Tur.DUZ) yazi = (yazi & 0x00FFFFFF) | (Math.round(255 * (1f - 0.45f * b1)) << 24);
        }
        icerik(c, yazi, k);
        if (isFocused() && !isInTouchMode()) {
            mPaint.setStyle(Paint.Style.STROKE);
            mPaint.setStrokeWidth(2f * mDensity);
            mPaint.setColor(vurgu(koyu));
            RectF f = new RectF(mGovde);
            f.inset(-4f * mDensity, -4f * mDensity);
            LoxySquircle.draw(c, f, f.height() / 2f, mPaint);
            mPaint.setStyle(Paint.Style.FILL);
        }
        if (!etkin) c.restore();
    }

    /** The glass shape: the capsule (a circle for circle kinds). */
    private void camSekli() {
        setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                o.setRoundRect(Math.round(mGovde.left), Math.round(mGovde.top), Math.round(mGovde.right),
                        Math.round(mGovde.bottom), mGovde.height() / 2f);
            }
        });
    }

    private int duzDolgu(boolean koyu, LoxyColors.Ramp ramp, int renk) {
        if (mSecili && daire()) return 0xFFFFFFFF;
        switch (mTur) {
            case BIRINCIL:
            case DAIRE_BIRINCIL:
                return renk;
            case IKINCIL:
            case YIKICI:
            case DAIRE:
                return ramp.fill | 0xFF000000 & ramp.fill;
            default:
                return 0;
        }
    }

    private int yaziRengi(boolean koyu, LoxyColors.Ramp ramp, int renk, boolean cam) {
        if (mSecili && daire()) return 0xFF000000;
        switch (mTur) {
            case BIRINCIL:
            case DAIRE_BIRINCIL:
                return LoxyColors.onColor(renk);
            case YIKICI:
                return LoxyColors.pick(LoxyColors.RED, koyu);
            case DUZ:
                return cam ? (koyu ? 0xFFFFFFFF : 0xE6000000) : vurgu(koyu);
            case CERCEVELI:
                return cam ? (koyu ? 0xFFFFFFFF : 0xE6000000) : renk;
            default:
                return cam ? (koyu ? 0xFFFFFFFF : 0xE6000000) : ramp.labelPrimary;
        }
    }

    private void icerik(Canvas c, int renk, float k) {
        float cx = mCizim.centerX();
        float cy = mCizim.centerY();
        float basari = Math.max(0f, Math.min(1f, mBasari.value()));
        if (daire()) {
            int g = Math.round(mBoy.yukseklik * 0.45f * mDensity * k);
            if (mBasarili || basari > 0.01f) {
                // the symbol shrinks away while the tick is written in
                if (mSembol != null && basari < 0.99f) {
                    float s = 1f - basari;
                    int gs = Math.round(g * s);
                    mSembol.setBounds(Math.round(cx - gs / 2f), Math.round(cy - gs / 2f), Math.round(cx + gs / 2f),
                            Math.round(cy + gs / 2f));
                    mSembol.setTint(renk);
                    mSembol.setAlpha(Math.round(255 * s));
                    mSembol.draw(c);
                    mSembol.setAlpha(255);
                }
                mTik.setBounds(Math.round(cx - g / 2f), Math.round(cy - g / 2f), Math.round(cx + g / 2f),
                        Math.round(cy + g / 2f));
                mTik.setTint(renk);
                mTik.draw(c);
                return;
            }
            if (mSembol == null) return;
            mSembol.setBounds(Math.round(cx - g / 2f), Math.round(cy - g / 2f), Math.round(cx + g / 2f),
                    Math.round(cy + g / 2f));
            mSembol.setTint(renk);
            mSembol.draw(c);
            return;
        }
        String y = gorunenYazi();
        float maxW = mCizim.width() - 2 * mBoy.yatayDolgu * mDensity;
        float onde = onSembolVar() ? mBoy.yukseklik * 0.42f * mDensity : 0f;
        float bosluk = onde > 0 ? 8 * mDensity : 0f;
        float sonda = mSonSembol != null ? mBoy.yukseklik * 0.32f * mDensity : 0f;
        float sonBosluk = sonda > 0 ? 6 * mDensity : 0f;
        boolean iki = ikiSatir();
        String alt = iki ? TextUtils.ellipsize(mAltYazi, mAltText, Math.max(0f, maxW - onde - bosluk - sonda
                - sonBosluk), TextUtils.TruncateAt.END).toString() : null;
        y = TextUtils.ellipsize(y, mText, Math.max(0f, maxW - onde - bosluk - sonda - sonBosluk),
                TextUtils.TruncateAt.END).toString();
        float tw = mText.measureText(y);
        if (alt != null) tw = Math.max(tw, mAltText.measureText(alt));
        float total = onde + bosluk + tw + sonBosluk + sonda;
        float x0 = cx - total / 2f;
        if (mBasarili || basari > 0.01f) {
            int g = Math.round(onde);
            mTik.setBounds(Math.round(x0), Math.round(cy - g / 2f), Math.round(x0) + g, Math.round(cy + g / 2f));
            mTik.setTint(renk);
            mTik.draw(c);
        } else if (mYukleniyor) {
            yaprakli(c, x0 + onde / 2f, cy, onde / 2f, renk);
        } else if (mSembol != null) {
            int g = Math.round(onde);
            mSembol.setBounds(Math.round(x0), Math.round(cy - g / 2f), Math.round(x0) + g, Math.round(cy + g / 2f));
            mSembol.setTint(renk);
            mSembol.draw(c);
        }
        float tx = x0 + onde + bosluk + tw / 2f;
        mText.setColor(renk);
        mText.setTextSize(mBoy.stil.sp * mDensity * k * (iki ? 0.9f : 1f));
        if (alt != null) {
            c.drawText(y, tx, ParcaYazi.ortaTaban(mText, cy - 8 * mDensity), mText);
            mAltText.setColor((renk & 0x00FFFFFF) | 0xB3000000);
            mAltText.setTextSize(ParcaYazi.Stil.ACIKLAMA1.sp * mDensity * k);
            c.drawText(alt, tx, ParcaYazi.ortaTaban(mAltText, cy + 9 * mDensity), mAltText);
        } else {
            c.drawText(y, tx, ParcaYazi.ortaTaban(mText, cy), mText);
        }
        mText.setTextSize(mBoy.stil.sp * mDensity);
        if (mSonSembol != null) {
            int g = Math.round(sonda);
            float sx = x0 + onde + bosluk + tw + sonBosluk;
            mSonSembol.setBounds(Math.round(sx), Math.round(cy - g / 2f), Math.round(sx) + g, Math.round(cy + g / 2f));
            mSonSembol.setTint(renk);
            mSonSembol.draw(c);
        }
    }

    /** The reference's eight-petal activity indicator, the bright petal turning. */
    private void yaprakli(Canvas c, float cx, float cy, float r, int renk) {
        mPaint.setStrokeCap(Paint.Cap.ROUND);
        mPaint.setStrokeWidth(r * 0.24f);
        mPaint.setStyle(Paint.Style.STROKE);
        int bas = (int) Math.floor(mDonme * 8f);
        for (int i = 0; i < 8; i++) {
            int yas = (i - bas + 8) % 8;
            float a = 1f - yas / 8f * 0.75f;
            mPaint.setColor((renk & 0x00FFFFFF) | (Math.round(255 * a) << 24));
            double ang = Math.PI * 2 * i / 8 - Math.PI / 2;
            float ix = cx + (float) Math.cos(ang) * r * 0.45f;
            float iy = cy + (float) Math.sin(ang) * r * 0.45f;
            float ox = cx + (float) Math.cos(ang) * r * 0.92f;
            float oy = cy + (float) Math.sin(ang) * r * 0.92f;
            c.drawLine(ix, iy, ox, oy, mPaint);
        }
        mPaint.setStyle(Paint.Style.FILL);
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mBasili.animateTo(1f);
                setPressed(true);
                return true;
            case MotionEvent.ACTION_MOVE: {
                float slop = 16 * mDensity;
                boolean icinde = e.getX() > -slop && e.getY() > -slop && e.getX() < getWidth() + slop
                        && e.getY() < getHeight() + slop;
                if (icinde != isPressed()) {
                    setPressed(icinde);
                    mBasili.animateTo(icinde ? 1f : 0f);
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
                mBasili.animateTo(0f);
                if (isPressed()) {
                    setPressed(false);
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    if (mSembol != null) mSembol.setKoyu(koyu()).oynat(this);
                    performClick();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                mBasili.animateTo(0f);
                setPressed(false);
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (isEnabled() && (keyCode == KeyEvent.KEYCODE_SPACE || keyCode == KeyEvent.KEYCODE_ENTER
                || keyCode == KeyEvent.KEYCODE_DPAD_CENTER)) {
            mBasili.snapTo(0.6f);
            mBasili.animateTo(0f);
            performClick();
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }

    @Override
    public CharSequence getAccessibilityClassName() {
        return android.widget.Button.class.getName();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (getContentDescription() == null) info.setText(gorunenYazi());
        if (daire()) {
            info.setSelected(mSecili);
        }
        if (mYukleniyor) info.setStateDescription("Yükleniyor");
        if (mBasarili) info.setStateDescription(mBasariYazi != null ? mBasariYazi : "Tamamlandı");
        if (ikiSatir() && getContentDescription() == null) info.setText(gorunenYazi() + ", " + mAltYazi);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (mYukleniyor) Choreographer.getInstance().postFrameCallback(mDondur);
    }

    @Override
    protected void onDetachedFromWindow() {
        mBasili.stop();
        mBasili.snapTo(0f);
        Choreographer.getInstance().removeFrameCallback(mDondur);
        super.onDetachedFromWindow();
    }

    /** The real glass: a glass part is drawn in its stage's glass layer, not with the content. */
    @Override
    public void draw(android.graphics.Canvas c) {
        if (ParcaCamSahnesi.atla(this, c)) return;
        super.draw(c);
    }
}
