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
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

import java.util.ArrayList;
import java.util.List;

/**
 * One row of a Loxy list, saved from Stüdyo round "liste" v4 (user, 4 Dec 07:42, pick #8 "Gruplu + bölüm başlığı ve
 * dipnotu": "Çok iyi; kare logo olmayacak, sadece o simgesi olacak, arka plan rengi yok, ikonun rengi de seçilen
 * vurgu rengiyle olacak").
 *
 * <p>Look (iOS 26 list metrics, item 161.7): 52 dp tall (64 dp with a subtitle), 16 dp side insets; a leading
 * symbol 24 dp in the accent colour on no plate, in a 30 dp column; title 17 sp regular; optional subtitle 14 sp
 * secondary; trailing value text 17 sp secondary, then the accessory (chevron, info, check, a switch, a badge or any
 * view). Rows are flat — lists never use glass (rule 165.1). Under the finger the row darkens to the theme's pressed
 * colour on the {@link ParcaYay#SATIR} spring and springs back.
 *
 * <p>Rows live in a {@link ParcaBolum}, which draws the card, the separators and the header/footer.
 *
 * <p>10 Dec (161.7, the rest of the list): <b>swipe actions</b> on either side (the reference's iOS 26 capsules:
 * the row slides, coloured capsules appear in the gap; a full swipe runs the outermost one, a destructive one folds
 * the row away first), <b>edit mode</b> (a red minus circle slides in at the start — a tap turns it and offers
 * "Sil" at the end — and a reorder handle at the end; the section moves the rows, see
 * {@link ParcaBolum#siralama}), an <b>avatar</b> in front (a photo, or the initials on the reference's grey
 * gradient) and any trailing view, a date pill included ({@link ParcaTarihKapsulu} through {@link #ozel}).
 */
public class ParcaSatir extends ViewGroup {

    public enum Aksesuar {
        YOK, OK, BILGI, ONAY, ANAHTAR, ROZET, OZEL,
        /** A symbol of the host's choice ({@link #aksesuarSembol}). */
        SEMBOL
    }

    private final float mDensity;
    private final TextPaint mText = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final LoxySpringValue mBasili;
    private Boolean mKoyuZorla;
    private ParcaSembol mSembol;
    private Integer mSembolRengi;
    private String mBaslik = "";
    private String mAlt;
    private String mDeger;
    private Aksesuar mAksesuar = Aksesuar.YOK;
    private ParcaSembol mAksesuarSembol;
    private ParcaAnahtar mAnahtar;
    private View mOzel;
    private int mRozet;
    private boolean mSecili;
    private boolean mYikici;
    private ParcaOnay mOnayCizer;
    private ParcaIkonKutusu mKutu;
    private ParcaUygulamaSimgesi mUygSimge;
    private android.graphics.drawable.Drawable mSimge;
    private boolean mKapakVar;
    private boolean mKartta;
    private boolean mFerah;
    /** The disc in front of the title: the symbol of a thing that is on (coloured) or not (quiet). */
    private android.graphics.drawable.Drawable mDaire;
    /** Small quiet signs at the end of the row, before the accessory (a lock: this network asks for a password). */
    private ParcaSembol[] mIsaretler;
    private int[] mDaireRengi;
    private final LoxySpringValue mDaireAcik;
    private boolean mCamda;
    private boolean mBas;
    private Integer mAltRengi;
    private android.text.StaticLayout mAltYazi;
    /** The name in two lines; null while it fits into one. */
    private android.text.StaticLayout mAdYazi;
    /** Side space of the content, px (none when the row sits in somebody else's card). */
    private float mYan;
    // avatar
    private Bitmap mAvatar;
    private String mAvatarAd;
    private BitmapShader mAvatarShader;
    private final Matrix mAvatarM = new Matrix();
    // swipe actions and edit mode
    private final List<KaydirmaEylemi> mSag = new ArrayList<>();
    private final List<KaydirmaEylemi> mSol = new ArrayList<>();
    private final LoxySpringValue mKay;
    private final LoxySpringValue mDuzen;
    private final LoxySpringValue mEksiDonme;
    private final LoxySpringValue mCokme;
    private final RectF mR = new RectF();
    private final Path mYol = new Path();
    private boolean mDuzenleme;
    private Runnable mSilinince;
    private Runnable mCokunce;
    private VelocityTracker mHiz;
    private float mIlkX;
    private float mIlkY;
    private float mIlkKay;
    private boolean mKarar;
    private boolean mYatay;
    private boolean mTamEsik;
    private boolean mSurukluyor;

    /** One swipe action: a coloured capsule revealed beside the row. */
    public static final class KaydirmaEylemi {
        final String yazi;
        int sembol = -1;
        Integer renk;
        boolean yikici;
        Runnable is;
        final int kimlik = View.generateViewId();

        public KaydirmaEylemi(String yazi) {
            this.yazi = yazi;
        }

        public KaydirmaEylemi sembol(int s) {
            sembol = s;
            return this;
        }

        /** The capsule's colour (default: grey; red when destructive). */
        public KaydirmaEylemi renk(int r) {
            renk = r;
            return this;
        }

        /** Destructive: red, and a full swipe folds the row away before running it. */
        public KaydirmaEylemi yikici(boolean y) {
            yikici = y;
            return this;
        }

        public KaydirmaEylemi is(Runnable r) {
            is = r;
            return this;
        }
    }

    public ParcaSatir(Context context) {
        this(context, null);
    }

    public ParcaSatir(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDensity = getResources().getDisplayMetrics().density;
        mYan = 16 * mDensity;
        mBasili = new LoxySpringValue(0f, ParcaYay.uygun(context, ParcaYay.SATIR), (v, vel, s) -> invalidate());
        mDaireAcik = new LoxySpringValue(0f, ParcaYay.uygun(context, ParcaYay.DENETIM), (v, vel, s) -> invalidate());
        mKay = new LoxySpringValue(0f, ParcaYay.uygun(context, ParcaYay.APPLE_SNAPPY), (v, vel, s) -> invalidate());
        mDuzen = new LoxySpringValue(0f, ParcaYay.uygun(context, ParcaYay.APPLE_SMOOTH), (v, vel, s) -> {
            View tail = mAnahtar != null ? mAnahtar : mOzel;
            if (tail != null) tail.setAlpha(1f - Math.max(0f, Math.min(1f, v)));
            invalidate();
        });
        mEksiDonme = new LoxySpringValue(0f, ParcaYay.uygun(context, ParcaYay.APPLE_BOUNCY), (v, vel, s) ->
                invalidate());
        mCokme = new LoxySpringValue(1f, ParcaYay.uygun(context, ParcaYay.APPLE_SMOOTH), (v, vel, s) -> {
            requestLayout();
            invalidate();
            if (s && v <= 0.001f && mCokunce != null) {
                Runnable r = mCokunce;
                mCokunce = null;
                setVisibility(GONE);
                r.run();
            }
        });
        setWillNotDraw(false);
        setClickable(true);
        setFocusable(true);
    }

    // ------------------------------------------------------------------ API (chainable)

    public ParcaSatir baslik(String b) {
        mBaslik = b == null ? "" : b;
        invalidate();
        return this;
    }

    public ParcaSatir alt(String a) {
        mAlt = a;
        requestLayout();
        invalidate();
        return this;
    }

    public ParcaSatir deger(String d) {
        mDeger = d;
        invalidate();
        return this;
    }

    /** Leading symbol in the accent colour (no plate). */
    public ParcaSatir sembol(int sembol) {
        mSembol = sembol < 0 ? null : ParcaSembol.of(sembol, ParcaSembol.Agirlik.ORTA).optik();
        invalidate();
        return this;
    }

    /** A symbol colour other than the accent (e.g. red for a destructive row). */
    /** A system icon on a tile (two-tone symbol, the system's icon style) in front of the title. */
    public ParcaSatir kutu(ParcaIkonKutusu k) {
        if (mKutu != null) mKutu.setCallback(null);
        mKutu = k;
        if (k != null) k.setCallback(this);
        mSembol = null;
        invalidate();
        return this;
    }

    /** A drawing of the host's own in front of the title, as large as a bare symbol and in its own colours. */
    public ParcaSatir simge(android.graphics.drawable.Drawable s) {
        if (mSimge != null) mSimge.setCallback(null);
        mSimge = s;
        if (s != null) {
            s.setCallback(this);
            mSembol = null;
            kutu(null);
        }
        requestLayout();
        invalidate();
        return this;
    }

    /**
     * The row is the content of a card its host draws (a preference list): the card has the side space, the press and
     * the click, the row only draws.
     */
    public ParcaSatir ferah(boolean f) {
        mFerah = f;
        mYan = (f ? 22f : 16f) * mDensity;
        requestLayout();
        invalidate();
        return this;
    }

    /**
     * A disc in front of the title, the one of the controls of the panel: a network, a device, a mode. It is in
     * [renk] while that thing is in use ([acik]), quiet otherwise.
     */
    public ParcaSatir daire(int sembol, int[] renk, boolean acik) {
        return daire(ParcaSembol.of(sembol, ParcaSembol.Agirlik.YARI_KALIN).optik(), renk, acik);
    }

    /** As above, with the drawing the thing itself brings (a mode, a paired device); it is tinted. */
    public ParcaSatir daire(android.graphics.drawable.Drawable sembol, int[] renk, boolean acik) {
        mDaire = sembol;
        mDaireRengi = renk;
        mSembol = null;
        if (isAttachedToWindow() && isLaidOut()) mDaireAcik.animateTo(acik ? 1f : 0f);
        else mDaireAcik.snapTo(acik ? 1f : 0f);
        requestLayout();
        invalidate();
        return this;
    }

    /** What stands in the disc; null = no disc. */
    public android.graphics.drawable.Drawable daireSimgesi() {
        return mDaire;
    }

    /** Small quiet signs at the end of the row; none = no signs. */
    public ParcaSatir isaretler(int... semboller) {
        mIsaretler = new ParcaSembol[semboller.length];
        for (int i = 0; i < semboller.length; i++) {
            mIsaretler[i] = ParcaSembol.of(semboller[i], ParcaSembol.Agirlik.ORTA).optik();
        }
        invalidate();
        return this;
    }

    /** The row lies on glass: what the finger presses is a round body inside the glass, not a strip across it. */
    public ParcaSatir camda(boolean cam) {
        mCamda = cam;
        invalidate();
        return this;
    }

    /** The row names the group under it and has its switch: the name is a heading. */
    public ParcaSatir bas(boolean bas) {
        mBas = bas;
        requestLayout();
        invalidate();
        return this;
    }

    /** The second line in this colour: it is the present value ("30 saniye"), not an explanation. */
    public ParcaSatir altRengi(Integer renk) {
        mAltRengi = renk;
        invalidate();
        return this;
    }

    public ParcaSatir kartta(boolean k) {
        mKartta = k;
        mYan = k ? 0f : 16 * mDensity;
        setClickable(!k);
        setFocusable(!k);
        setImportantForAccessibility(k ? IMPORTANT_FOR_ACCESSIBILITY_NO : IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        requestLayout();
        invalidate();
        return this;
    }

    /** An app's own icon in front of the title (in the system's continuous shape; square logos filled). */
    public ParcaSatir uygulamaSimgesi(android.graphics.drawable.Drawable ikon) {
        if (mUygSimge != null) mUygSimge.setCallback(null);
        mUygSimge = ikon == null ? null : new ParcaUygulamaSimgesi(ikon.getConstantState() != null
                ? ikon.getConstantState().newDrawable().mutate() : ikon);
        if (mUygSimge != null) mUygSimge.setCallback(this);
        mSembol = null;
        invalidate();
        return this;
    }

    /** The value text on the trailing side (null = none). */
    public String degerYazi() {
        return mDeger;
    }

    public ParcaIkonKutusu kutu() {
        return mKutu;
    }

    @Override
    protected boolean verifyDrawable(android.graphics.drawable.Drawable who) {
        return who == mKutu || who == mUygSimge || who == mSimge || super.verifyDrawable(who);
    }

    public ParcaSatir sembolRengi(int renk) {
        mSembolRengi = renk;
        invalidate();
        return this;
    }

    /** A destructive action row: title in red, no accessory. */
    public ParcaSatir yikici(boolean y) {
        mYikici = y;
        invalidate();
        return this;
    }

    public ParcaSatir aksesuar(Aksesuar a) {
        mAksesuar = a == null ? Aksesuar.YOK : a;
        if (mAnahtar != null && mAksesuar != Aksesuar.ANAHTAR) {
            removeView(mAnahtar);
            mAnahtar = null;
        }
        if (mAksesuar == Aksesuar.ANAHTAR && mAnahtar == null) {
            mAnahtar = new ParcaAnahtar(getContext());
            mAnahtar.setKoyu(mKoyuZorla);
            addView(mAnahtar);
        }
        switch (mAksesuar) {
            case OK:
                mAksesuarSembol = ParcaSembol.of(ParcaSembol.SAG, ParcaSembol.Agirlik.YARI_KALIN);
                break;
            case BILGI:
                mAksesuarSembol = ParcaSembol.of(ParcaSembol.BILGI, ParcaSembol.Agirlik.ORTA);
                break;
            default:
                mAksesuarSembol = null;
                break;
        }
        if (mAksesuar == Aksesuar.ONAY && mOnayCizer == null) {
            mOnayCizer = new ParcaOnay(getContext());
            mOnayCizer.setBicim(ParcaOnay.Bicim.TIK);
            mOnayCizer.setBoy(20f);
        }
        requestLayout();
        invalidate();
        return this;
    }

    /**
     * A symbol of its own at the end (share sheet actions: copy, save, print…), in the secondary label colour; -1
     * takes it away. The row keeps no other accessory.
     */
    public ParcaSatir aksesuarSembol(int sembol) {
        mAksesuar = sembol < 0 ? Aksesuar.YOK : Aksesuar.SEMBOL;
        mAksesuarSembol = sembol < 0 ? null : ParcaSembol.of(sembol, ParcaSembol.Agirlik.ORTA);
        requestLayout();
        invalidate();
        return this;
    }

    /** Any trailing view (stepper, segmented control, button). */
    public ParcaSatir ozel(View v) {
        if (mOzel != null) removeView(mOzel);
        mOzel = v;
        if (v != null) {
            addView(v);
            mAksesuar = Aksesuar.OZEL;
        }
        requestLayout();
        return this;
    }

    public ParcaSatir rozet(int sayi) {
        mRozet = sayi;
        mAksesuar = sayi > 0 ? Aksesuar.ROZET : mAksesuar;
        invalidate();
        return this;
    }

    /** For {@link Aksesuar#ONAY}: shows the tick (single-choice lists). */
    public ParcaSatir secili(boolean s) {
        mSecili = s;
        if (mOnayCizer != null) mOnayCizer.setChecked(s);
        invalidate();
        return this;
    }

    public boolean isSecili() {
        return mSecili;
    }

    /** The tick in the colour of its page instead of the accent (one lead colour per page). */
    public ParcaSatir onayRengi(int renk) {
        if (mOnayCizer != null) mOnayCizer.setVurgu(renk);
        return this;
    }

    public ParcaAnahtar anahtar() {
        return mAnahtar;
    }

    public ParcaSatir koyu(Boolean koyu) {
        mKoyuZorla = koyu;
        if (mAnahtar != null) mAnahtar.setKoyu(koyu);
        if (mOnayCizer != null) mOnayCizer.setKoyu(koyu);
        invalidate();
        return this;
    }

    /** A round photo in front of the title; without a photo the initials of [ad] on a grey gradient. */
    public ParcaSatir avatar(Bitmap foto, String ad) {
        mAvatar = foto;
        mAvatarAd = ad;
        mAvatarShader = foto == null ? null : new BitmapShader(foto, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        mSembol = null;
        if (mKutu != null) mKutu.setCallback(null);
        mKutu = null;
        requestLayout();
        invalidate();
        return this;
    }

    /** The cover of what is playing in front of the title, a note where there is none; [var] false: no cover. */
    public ParcaSatir kapak(boolean var, Bitmap resim) {
        if (mKapakVar == var && mAvatar == resim) return this;
        mKapakVar = var;
        mAvatar = resim;
        mAvatarAd = null;
        mAvatarShader = resim == null ? null : new BitmapShader(resim, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        requestLayout();
        invalidate();
        return this;
    }

    private void kapakCiz(Canvas c, float cx, float cy, boolean koyu) {
        float yari = KAPAK / 2f * mDensity;
        float kose = KAPAK * 0.4f * mDensity;
        mR.set(cx - yari, cy - yari, cx + yari, cy + yari);
        int zemin = koyu ? 0xFF3A3A3C : 0xFFE5E5EA;
        mPaint.setColor(zemin);
        if (mAvatarShader != null) {
            float s = 2 * yari / Math.min(mAvatar.getWidth(), mAvatar.getHeight());
            mAvatarM.setScale(s, s);
            mAvatarM.postTranslate(cx - mAvatar.getWidth() * s / 2f, cy - mAvatar.getHeight() * s / 2f);
            mAvatarShader.setLocalMatrix(mAvatarM);
            mPaint.setShader(mAvatarShader);
        }
        LoxySquircle.draw(c, mR, kose, mPaint);
        mPaint.setShader(null);
        ParcaKenar.cizgi(c, mR, kose, zemin, koyu, mDensity);
        if (mAvatarShader == null) {
            int g = Math.round(KAPAK * 0.23f * mDensity);
            ParcaSembol nota = ParcaSembol.of(ParcaSembol.MUZIK, ParcaSembol.Agirlik.ORTA).optik();
            nota.setBounds(Math.round(cx) - g, Math.round(cy) - g, Math.round(cx) + g, Math.round(cy) + g);
            nota.setTint(LoxyColors.ramp(koyu).labelSecondary);
            nota.draw(c);
        }
    }

    /** Actions revealed by swiping the row to the left (at its end), the first one outermost. */
    public ParcaSatir sagEylemler(KaydirmaEylemi... e) {
        mSag.clear();
        if (e != null) for (KaydirmaEylemi k : e) mSag.add(k);
        return this;
    }

    /** Actions revealed by swiping to the right (at its start), the first one outermost. */
    public ParcaSatir solEylemler(KaydirmaEylemi... e) {
        mSol.clear();
        if (e != null) for (KaydirmaEylemi k : e) mSol.add(k);
        return this;
    }

    /** Edit mode: the minus circle at the start, the reorder handle at the end (on a spring). */
    public ParcaSatir duzenleme(boolean acik) {
        mDuzenleme = acik;
        mDuzen.animateTo(acik ? 1f : 0f);
        if (!acik) {
            mEksiDonme.animateTo(0f);
            if (Math.abs(mKay.value()) > 0.5f) mKay.animateTo(0f);
            if (mSilEklendi && !mSag.isEmpty()) {
                mSag.remove(mSag.size() - 1);
                mSilEklendi = false;
            }
        }
        return this;
    }

    public boolean duzenlemede() {
        return mDuzenleme;
    }

    /** What "Sil" does in edit mode (the row folds away first; the host then drops the item). */
    public ParcaSatir silinince(Runnable r) {
        mSilinince = r;
        return this;
    }

    /** Closes the revealed actions (another row opened, or the list scrolled). */
    public void eylemleriKapat() {
        mKay.animateTo(0f);
        mEksiDonme.animateTo(0f);
    }

    /** Folds the row to nothing on a spring and then runs [sonra] (the row is GONE by then). */
    public void cok(Runnable sonra) {
        mCokunce = sonra;
        mKay.animateTo(mKay.value() < 0 ? -getWidth() : getWidth());
        mCokme.animateTo(0f);
    }

    // ------------------------------------------------------------------ layout

    boolean koyu() {
        if (mKoyuZorla != null) return mKoyuZorla;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    private boolean rtl() {
        return getLayoutDirection() == LAYOUT_DIRECTION_RTL;
    }

    /** Where the text starts (separators start here). */
    public float yaziBasi() {
        float x = mYan;
        if (mSembol != null || mKutu != null || mUygSimge != null || mSimge != null) {
            x += 30 * mDensity + 14 * mDensity;
        } else if (mDaire != null) {
            x += (DAIRE + 14) * mDensity;
        }
        else if (mKapakVar) x += (KAPAK + 14) * mDensity;
        else if (mAvatarAd != null || mAvatar != null) x += 40 * mDensity + 12 * mDensity;
        x += 40 * mDensity * Math.max(0f, Math.min(1f, mDuzen.value()));
        return rtl() ? getWidth() - x : x;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        // on glass the row is a page of the panel: as airy, but the whole list stays under the thumb
        int tam = Math.round((mAlt != null || mAvatarAd != null ? (mCamda ? 68f : mFerah ? 78f : 64f)
                : mCamda ? 60f : mFerah ? 66f : 52f) * mDensity);
        View tail = mAnahtar != null ? mAnahtar : mOzel;
        if (tail != null) {
            tail.measure(MeasureSpec.makeMeasureSpec(w / 2, MeasureSpec.AT_MOST),
                    MeasureSpec.makeMeasureSpec(tam, MeasureSpec.AT_MOST));
        }
        mAltYazi = null;
        mAdYazi = null;
        float en = w - 2 * mYan - (mDaire != null ? (DAIRE + 14f) * mDensity : mKapakVar ? (KAPAK + 14f) * mDensity : simgeli() ? 46f * mDensity : 0f) - sondaki(tail);
        if (mFerah && (mDeger == null || mDeger.isEmpty())) {
            // a name that is longer than the row goes on in a second line instead of ending in dots
            mText.setTypeface(ParcaYazi.yuz(mBas ? 600 : 400));
            mText.setTextSize((mBas ? BAS_FERAH : AD_FERAH) * mDensity);
            mText.setLetterSpacing(-0.01f);
            if (mText.measureText(mBaslik) > en) {
                mAdYazi = android.text.StaticLayout.Builder.obtain(mBaslik, 0, mBaslik.length(), new TextPaint(mText),
                        Math.max(1, Math.round(en))).setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END)
                        .setLineSpacing(1f * mDensity, 1f).setIncludePad(false).build();
                tam = Math.max(tam, Math.round(mAdYazi.getHeight() + 36f * mDensity));
            }
            mText.setLetterSpacing(0f);
        }
        if (mFerah && mAlt != null) {
            // an explanation may take a second line; it is never cut in the middle of a thought
            mText.setTypeface(ParcaYazi.yuz(400));
            mText.setTextSize(ALT_FERAH * mDensity);
            mAltYazi = android.text.StaticLayout.Builder.obtain(mAlt, 0, mAlt.length(), new TextPaint(mText),
                    Math.max(1, Math.round(en))).setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END)
                    .setLineSpacing(2f * mDensity, 1f).setIncludePad(false).build();
            float ad = mAdYazi != null ? mAdYazi.getHeight() - 22f * mDensity : 0f;
            tam = Math.max(tam, Math.round(ad + mAltYazi.getHeight() + (mCamda ? 48f : 58f) * mDensity));
        }
        int h = Math.round(tam * Math.max(0f, Math.min(1f, mCokme.value())));
        setMeasuredDimension(w, resolveSize(h, hSpec));
    }

    /** The room the words leave at the end of the row, as onDraw takes it. */
    private float sondaki(View tail) {
        float s = mIsaretler == null ? 0f : mIsaretler.length * (ISARET + 10f);
        if (tail != null) return s * mDensity + tail.getMeasuredWidth() + 8f * mDensity;
        if (mAksesuar == Aksesuar.ONAY) s += 28f;
        else if (mAksesuar == Aksesuar.BILGI || mAksesuar == Aksesuar.SEMBOL) s += 30f;
        else if (mAksesuar == Aksesuar.OK) s += 22f;
        else if (mAksesuar == Aksesuar.ROZET) s += 44f;
        return s * mDensity;
    }

    private boolean simgeli() {
        return mKapakVar || mAvatar != null || mAvatarAd != null || mUygSimge != null || mKutu != null || mSimge != null
                || mSembol != null || mDaire != null;
    }

    /** The disc in front of the title, dp across. */
    private static final float DAIRE = 40f;
    private static final float KAPAK = 48f;
    private static final float ISARET = 18f;

    /** Text sizes of the airy row, sp. */
    private static final float AD_FERAH = 18f;
    private static final float ALT_FERAH = 14.5f;
    private static final float BAS_FERAH = 20f;

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        View tail = mAnahtar != null ? mAnahtar : mOzel;
        if (tail == null) return;
        int w = r - l;
        int h = b - t;
        int tw = tail.getMeasuredWidth();
        int th = tail.getMeasuredHeight();
        // a switch keeps some room around its track
        int kenar = Math.round(mYan - 4 * mDensity);
        int right = w - kenar;
        int left = rtl() ? kenar : right - tw;
        int top = (h - th) / 2;
        // edit mode: the trailing view gives its place to the reorder handle
        int duz = Math.round(44 * mDensity * Math.max(0f, Math.min(1f, mDuzen.value())));
        left += rtl() ? duz : -duz;
        tail.layout(left, top, left + tw, top + th);
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void onDraw(Canvas c) {
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        int vurgu = ParcaVurgu.renk(getContext());
        float w = getWidth();
        float h = getHeight();
        float basili = Math.max(0f, Math.min(1f, mBasili.value()));
        if (basili > 0.01f) {
            mPaint.setColor(ramp.pressed);
            mPaint.setAlpha(Math.round(mPaint.getAlpha() * basili));
            if (mCamda) {
                float in = 8 * mDensity;
                float dik = 3 * mDensity;
                LoxySquircle.draw(c, in, dik, w - in, h - dik, Math.min((h - 2 * dik) / 2f, 26 * mDensity), mPaint);
            } else {
                c.drawRect(0, 0, w, h, mPaint);
            }
            mPaint.setAlpha(255);
        }
        boolean r2l = rtl();
        float cy = h / 2f;
        float x = mYan;
        float duzen = Math.max(0f, Math.min(1f, mDuzen.value()));
        if (duzen > 0.001f) {
            eksiDairesi(c, r2l ? w - (mYan - 40 * mDensity * (1f - duzen)) - 11 * mDensity
                    : mYan - 40 * mDensity * (1f - duzen) + 11 * mDensity, cy, duzen, koyu);
            x += 40 * mDensity * duzen;
        }
        if (mKapakVar) {
            float col = KAPAK * mDensity;
            kapakCiz(c, r2l ? w - x - col / 2f : x + col / 2f, cy, koyu);
            x += col + 14 * mDensity;
        } else if (mAvatar != null || mAvatarAd != null) {
            float col = 40 * mDensity;
            float cx = r2l ? w - x - col / 2f : x + col / 2f;
            avatarCiz(c, cx, cy, col / 2f, koyu);
            x += col + 12 * mDensity;
        } else if (mUygSimge != null) {
            float col = 30 * mDensity;
            float cx = r2l ? w - x - col / 2f : x + col / 2f;
            mUygSimge.setBounds(Math.round(cx - col / 2f), Math.round(cy - col / 2f), Math.round(cx + col / 2f),
                    Math.round(cy + col / 2f));
            mUygSimge.draw(c);
            x += col + 14 * mDensity;
        } else if (mKutu != null) {
            float col = 30 * mDensity;
            float cx = r2l ? w - x - col / 2f : x + col / 2f;
            mKutu.setKoyu(koyu);
            float g = mKutu.yalin() ? ParcaOlcu.SATIRDA * mDensity : col;
            mKutu.setBounds(Math.round(cx - g / 2f), Math.round(cy - g / 2f), Math.round(cx + g / 2f),
                    Math.round(cy + g / 2f));
            mKutu.draw(c);
            x += col + 14 * mDensity;
        } else if (mSimge != null) {
            float col = 30 * mDensity;
            float g = ParcaOlcu.SATIRDA * mDensity;
            float cx = r2l ? w - x - col / 2f : x + col / 2f;
            mSimge.setBounds(Math.round(cx - g / 2f), Math.round(cy - g / 2f), Math.round(cx + g / 2f),
                    Math.round(cy + g / 2f));
            mSimge.draw(c);
            x += col + 14 * mDensity;
        } else if (mDaire != null) {
            float yari = DAIRE / 2f * mDensity;
            float cx = r2l ? w - x - yari : x + yari;
            float acik = Math.max(0f, Math.min(1f, mDaireAcik.value()));
            int on = LoxyColors.pick(mDaireRengi, koyu);
            mPaint.setColor(LoxyColors.mix(koyu ? 0x2EFFFFFF : 0x1F000000, on, acik));
            ParcaKenar.daireGovde(c, cx, cy, yari, mPaint, koyu, mDensity);
            mPaint.setAlpha(255);
            float g = DAIRE * ParcaOlcu.DAIREDE * mDensity;
            mDaire.setBounds(Math.round(cx - g / 2f), Math.round(cy - g / 2f), Math.round(cx + g / 2f),
                    Math.round(cy + g / 2f));
            mDaire.setTint(LoxyColors.mix(ramp.labelPrimary, LoxyColors.onColor(on), acik));
            mDaire.draw(c);
            x += 2 * yari + 14 * mDensity;
        } else if (mSembol != null) {
            int g = Math.round(ParcaOlcu.SATIRDA * mDensity);
            float col = ParcaOlcu.SUTUN * mDensity;
            float cx = r2l ? w - x - col / 2f : x + col / 2f;
            mSembol.setBounds(Math.round(cx - g / 2f), Math.round(cy - g / 2f), Math.round(cx + g / 2f),
                    Math.round(cy + g / 2f));
            mSembol.setTint(mSembolRengi != null ? mSembolRengi
                    : (mYikici ? LoxyColors.pick(LoxyColors.RED, koyu) : vurgu));
            mSembol.draw(c);
            x += col + 14 * mDensity;
        }
        // trailing side (edit mode: fades and gives its place to the reorder handle)
        float right = w - mYan;
        if (duzen > 0.001f) {
            tutamac(c, r2l ? mYan + 11 * mDensity : w - mYan - 11 * mDensity, cy, duzen, ramp);
            right -= 44 * mDensity * duzen;
        }
        int sonuk = duzen > 0.001f ? c.saveLayerAlpha(0, 0, w, h, Math.round(255 * (1f - duzen))) : -1;
        if (mAksesuarSembol != null) {
            int cs = Math.round((mAksesuar == Aksesuar.BILGI || mAksesuar == Aksesuar.SEMBOL ? 22 : 14) * mDensity);
            float ax = r2l ? mYan : right - cs;
            mAksesuarSembol.setBounds(Math.round(ax), Math.round(cy - cs / 2f), Math.round(ax + cs),
                    Math.round(cy + cs / 2f));
            mAksesuarSembol.setTint(mAksesuar == Aksesuar.BILGI ? vurgu
                    : mAksesuar == Aksesuar.SEMBOL ? ramp.labelPrimary : ramp.labelTertiary);
            if (r2l && mAksesuar == Aksesuar.OK) mAksesuarSembol.setDonme(180f);
            mAksesuarSembol.draw(c);
            right -= cs + 8 * mDensity;
        } else if (mAksesuar == Aksesuar.ONAY && mOnayCizer != null) {
            float ax = r2l ? 26 * mDensity : right - 10 * mDensity;
            mOnayCizer.isaretCiz(c, ax, cy, koyu, ramp);
            if (mOnayCizer.hareketli()) postInvalidateOnAnimation();
            right -= 28 * mDensity;
        } else if (mAksesuar == Aksesuar.ROZET && mRozet > 0) {
            String s = mRozet > 99 ? "99+" : String.valueOf(mRozet);
            mText.setTextSize(15 * mDensity);
            mText.setTypeface(ParcaYazi.yuz(600));
            float bw = Math.max(24 * mDensity, mText.measureText(s) + 14 * mDensity);
            float bh = 24 * mDensity;
            float bx = r2l ? mYan : right - bw;
            mPaint.setColor(LoxyColors.pick(LoxyColors.RED, koyu));
            LoxySquircle.draw(c, bx, cy - bh / 2f, bx + bw, cy + bh / 2f, bh / 2f, mPaint);
            mText.setColor(0xFFFFFFFF);
            mText.setTextAlign(Paint.Align.CENTER);
            Paint.FontMetrics fm = mText.getFontMetrics();
            c.drawText(s, bx + bw / 2f, cy - (fm.ascent + fm.descent) / 2f, mText);
            right -= bw + 8 * mDensity;
        } else if (mAnahtar != null || mOzel != null) {
            View tail = mAnahtar != null ? mAnahtar : mOzel;
            right -= tail.getMeasuredWidth() + 8 * mDensity;
        }
        if (mIsaretler != null) {
            float g = ISARET * mDensity;
            for (ParcaSembol i : mIsaretler) {
                float ax = r2l ? w - right : right - g;
                i.setBounds(Math.round(ax), Math.round(cy - g / 2f), Math.round(ax + g), Math.round(cy + g / 2f));
                i.setTint(ramp.labelSecondary);
                i.draw(c);
                right -= g + 10 * mDensity;
            }
        }
        if (sonuk >= 0) c.restoreToCount(sonuk);
        if (mFerah) {
            ferahYazi(c, ramp, koyu, r2l, x, right, cy, w);
            odak(c, vurgu, w, h);
            return;
        }
        mText.setTypeface(ParcaYazi.yuz(400));
        mText.setTextSize(17 * mDensity);
        Paint.FontMetrics fm = mText.getFontMetrics();
        float valueW = 0f;
        if (mDeger != null && !mDeger.isEmpty()) {
            mText.setColor(ramp.labelSecondary);
            String v = TextUtils.ellipsize(mDeger, mText, (right - x) * 0.45f, TextUtils.TruncateAt.END).toString();
            valueW = mText.measureText(v);
            mText.setTextAlign(r2l ? Paint.Align.LEFT : Paint.Align.RIGHT);
            float vx = r2l ? w - right : right;
            c.drawText(v, vx, cy - (fm.ascent + fm.descent) / 2f, mText);
            valueW += 8 * mDensity;
        }
        float avail = right - x - valueW;
        mText.setTextAlign(r2l ? Paint.Align.RIGHT : Paint.Align.LEFT);
        float tx = r2l ? w - x : x;
        mText.setColor(mYikici ? LoxyColors.pick(LoxyColors.RED, koyu) : ramp.labelPrimary);
        String title = TextUtils.ellipsize(mBaslik, mText, avail, TextUtils.TruncateAt.END).toString();
        if (mAlt != null) {
            mText.setTypeface(ParcaYazi.yuz(mAvatarAd != null ? 600 : 400));
            c.drawText(title, tx, cy - 3 * mDensity, mText);
            mText.setTypeface(ParcaYazi.yuz(400));
            mText.setTextSize(14 * mDensity);
            mText.setColor(ramp.labelSecondary);
            String sub = TextUtils.ellipsize(mAlt, mText, avail, TextUtils.TruncateAt.END).toString();
            c.drawText(sub, tx, cy + 15 * mDensity, mText);
        } else {
            c.drawText(title, tx, cy - (fm.ascent + fm.descent) / 2f, mText);
        }
        odak(c, vurgu, w, h);
    }

    /** The airy row's words: the name, and under it the value or what it means, as one block in the middle. */
    private void ferahYazi(Canvas c, LoxyColors.Ramp ramp, boolean koyu, boolean r2l, float x, float right, float cy,
            float w) {
        float tx = r2l ? w - x : x;
        mText.setTypeface(ParcaYazi.yuz(mBas ? 600 : 400));
        mText.setTextSize((mBas ? BAS_FERAH : AD_FERAH) * mDensity);
        mText.setLetterSpacing(-0.01f);
        mText.setTextAlign(r2l ? Paint.Align.RIGHT : Paint.Align.LEFT);
        mText.setColor(mYikici ? LoxyColors.pick(LoxyColors.RED, koyu) : ramp.labelPrimary);
        float sag = right;
        if (mDeger != null && !mDeger.isEmpty()) {
            mText.setTypeface(ParcaYazi.yuz(400));
            mText.setTextSize(16f * mDensity);
            mText.setColor(ramp.labelSecondary);
            String v = TextUtils.ellipsize(mDeger, mText, (right - x) * 0.45f, TextUtils.TruncateAt.END).toString();
            mText.setTextAlign(r2l ? Paint.Align.LEFT : Paint.Align.RIGHT);
            c.drawText(v, r2l ? w - right : right, ParcaYazi.ortaTaban(mText, cy), mText);
            sag -= mText.measureText(v) + 12 * mDensity;
            mText.setTypeface(ParcaYazi.yuz(400));
            mText.setTextSize(AD_FERAH * mDensity);
            mText.setTextAlign(r2l ? Paint.Align.RIGHT : Paint.Align.LEFT);
            mText.setColor(mYikici ? LoxyColors.pick(LoxyColors.RED, koyu) : ramp.labelPrimary);
        }
        if (mAdYazi != null) {
            float ara = 4f * mDensity;
            float ust = cy - (mAdYazi.getHeight() + (mAltYazi != null ? ara + mAltYazi.getHeight() : 0f)) / 2f;
            mAdYazi.getPaint().setColor(mText.getColor());
            c.save();
            c.translate(r2l ? w - x - mAdYazi.getWidth() : x, ust);
            mAdYazi.draw(c);
            if (mAltYazi != null) {
                mAltYazi.getPaint().setColor(mAltRengi != null ? mAltRengi : mCamda ? ramp.labelOnGlass : ramp.labelSecondary);
                c.translate(0f, mAdYazi.getHeight() + ara);
                mAltYazi.draw(c);
            }
            c.restore();
            mText.setLetterSpacing(0f);
            return;
        }
        String ad = TextUtils.ellipsize(mBaslik, mText, sag - x, TextUtils.TruncateAt.END).toString();
        if (mAltYazi == null) {
            c.drawText(ad, tx, ParcaYazi.ortaTaban(mText, cy), mText);
        } else {
            float satir = 22f * mDensity;
            float ara = 4f * mDensity;
            float ust = cy - (satir + ara + mAltYazi.getHeight()) / 2f;
            c.drawText(ad, tx, ParcaYazi.ortaTaban(mText, ust + satir / 2f), mText);
            mAltYazi.getPaint().setColor(mAltRengi != null ? mAltRengi : mCamda ? ramp.labelOnGlass : ramp.labelSecondary);
            c.save();
            c.translate(r2l ? w - x - mAltYazi.getWidth() : x, ust + satir + ara);
            mAltYazi.draw(c);
            c.restore();
        }
        mText.setLetterSpacing(0f);
    }

    private void odak(Canvas c, int vurgu, float w, float h) {
        if (isFocused() && !isInTouchMode()) {
            mPaint.setStyle(Paint.Style.STROKE);
            mPaint.setStrokeWidth(2f * mDensity);
            mPaint.setColor(vurgu);
            c.drawRect(mDensity, mDensity, w - mDensity, h - mDensity, mPaint);
            mPaint.setStyle(Paint.Style.FILL);
        }
    }

    /** The avatar: the photo in a circle, or the initials on the name's colour ({@link ParcaAvatar}). */
    private void avatarCiz(Canvas c, float cx, float cy, float r, boolean koyu) {
        mR.set(cx - r, cy - r, cx + r, cy + r);
        if (mAvatarShader != null && mAvatar != null) {
            float sc = Math.max(mR.width() / mAvatar.getWidth(), mR.height() / mAvatar.getHeight());
            mAvatarM.setScale(sc, sc);
            mAvatarM.postTranslate(cx - mAvatar.getWidth() * sc / 2f, cy - mAvatar.getHeight() * sc / 2f);
            mAvatarShader.setLocalMatrix(mAvatarM);
            mPaint.setShader(mAvatarShader);
            LoxySquircle.draw(c, mR, r, mPaint);
            mPaint.setShader(null);
            return;
        }
        int renk = LoxyColors.pick(ParcaAvatar.renk(mAvatarAd), koyu);
        mPaint.setColor(renk);
        LoxySquircle.draw(c, mR, r, mPaint);
        ParcaKenar.daire(c, cx, cy, r, renk, koyu, mDensity);
        mText.setTypeface(ParcaYazi.yuz(600));
        mText.setTextSize(r * 0.78f);
        mText.setColor(0xFFFFFFFF);
        mText.setTextAlign(Paint.Align.CENTER);
        Paint.FontMetrics fm = mText.getFontMetrics();
        c.drawText(basHarfler(mAvatarAd), cx, cy - (fm.ascent + fm.descent) / 2f, mText);
    }

    /** "Ayşe Yılmaz" → "AY"; one word → its first letter; nothing → "?". */
    static String basHarfler(String ad) {
        if (ad == null || ad.trim().isEmpty()) return "?";
        String[] p = ad.trim().split("\\s+");
        String a = p[0].substring(0, 1);
        if (p.length > 1) a += p[p.length - 1].substring(0, 1);
        return a.toUpperCase(new java.util.Locale("tr", "TR"));
    }

    /** Edit mode's red minus circle; it turns a quarter when "Sil" is offered. */
    private void eksiDairesi(Canvas c, float cx, float cy, float a, boolean koyu) {
        float r = 11 * mDensity;
        mPaint.setColor(LoxyColors.pick(LoxyColors.RED, koyu));
        mPaint.setAlpha(Math.round(255 * a));
        mR.set(cx - r, cy - r, cx + r, cy + r);
        LoxySquircle.draw(c, mR, r, mPaint);
        c.save();
        c.rotate(-90f * Math.max(0f, Math.min(1.2f, mEksiDonme.value())), cx, cy);
        mPaint.setColor(0xFFFFFFFF);
        mPaint.setAlpha(Math.round(255 * a));
        mR.set(cx - r * 0.52f, cy - 1.1f * mDensity, cx + r * 0.52f, cy + 1.1f * mDensity);
        LoxySquircle.draw(c, mR, 1.1f * mDensity, mPaint);
        c.restore();
        mPaint.setAlpha(255);
    }

    /** The reorder handle: three short lines. */
    private void tutamac(Canvas c, float cx, float cy, float a, LoxyColors.Ramp ramp) {
        mPaint.setColor(ramp.labelTertiary);
        mPaint.setAlpha(Math.round(((ramp.labelTertiary >>> 24) & 0xFF) * a));
        float yw = 9 * mDensity;
        for (int i = -1; i <= 1; i++) {
            float y = cy + i * 5.5f * mDensity;
            mR.set(cx - yw, y - 0.9f * mDensity, cx + yw, y + 0.9f * mDensity);
            LoxySquircle.draw(c, mR, 0.9f * mDensity, mPaint);
        }
        mPaint.setAlpha(255);
    }

    private float eylemEni() {
        return 72 * mDensity;
    }

    private List<KaydirmaEylemi> taraf(float kay) {
        // a left swipe (negative) reveals the end (right side in LTR)
        boolean son = kay < 0;
        if (rtl()) son = !son;
        return son ? mSag : mSol;
    }

    /**
     * The revealed capsules in the gap the row left (drawn under the sliding row). Past the full-swipe point the
     * outermost capsule takes the whole gap.
     */
    private void eylemleriCiz(Canvas c, float kay) {
        List<KaydirmaEylemi> l = taraf(kay);
        if (l.isEmpty()) return;
        boolean koyu = koyu();
        float w = getWidth();
        float h = getHeight();
        float bosluk = Math.abs(kay);
        boolean solda = kay > 0;
        float pad = 5 * mDensity;
        float tamEsik = w * 0.6f;
        int n = l.size();
        float tekEn = bosluk / n;
        for (int i = n - 1; i >= 0; i--) {
            KaydirmaEylemi e = l.get(i);
            // outermost first (index 0) sits at the row's edge
            float sira = i;
            float bas;
            float en;
            if (bosluk >= tamEsik && i == 0) {
                bas = solda ? 0 : w - bosluk;
                en = bosluk;
            } else if (bosluk >= tamEsik) {
                continue;
            } else {
                en = tekEn;
                bas = solda ? (n - 1 - sira) * tekEn : w - (sira + 1) * tekEn;
            }
            mR.set(bas + pad, pad, bas + en - pad, h - pad);
            if (mR.width() < 2 * mDensity) continue;
            int renk = e.renk != null ? e.renk : e.yikici ? LoxyColors.pick(LoxyColors.RED, koyu)
                    : LoxyColors.pick(LoxyColors.GRAY, koyu);
            mPaint.setColor(renk);
            LoxySquircle.draw(c, mR, Math.min(mR.height(), mR.width()) / 2f, mPaint);
            float gor = Math.max(0f, Math.min(1f, (mR.width() - 24 * mDensity) / (24 * mDensity)));
            if (gor <= 0.01f) continue;
            float cx = bosluk >= tamEsik && i == 0 ? (solda ? bosluk - eylemEni() / 2f : w - bosluk + eylemEni() / 2f)
                    : mR.centerX();
            float cy = h / 2f;
            if (e.sembol >= 0) {
                ParcaSembol s = ParcaSembol.of(e.sembol, ParcaSembol.Agirlik.YARI_KALIN);
                int g = Math.round(20 * mDensity);
                s.setBounds(Math.round(cx - g / 2f), Math.round(cy - g / 2f), Math.round(cx + g / 2f),
                        Math.round(cy + g / 2f));
                s.setTint(0xFFFFFFFF);
                s.setAlpha(Math.round(255 * gor));
                s.draw(c);
            } else {
                mText.setTypeface(ParcaYazi.yuz(600));
                mText.setTextSize(14 * mDensity);
                mText.setColor(0xFFFFFFFF);
                mText.setAlpha(Math.round(255 * gor));
                mText.setTextAlign(Paint.Align.CENTER);
                Paint.FontMetrics fm = mText.getFontMetrics();
                String y = TextUtils.ellipsize(e.yazi, mText, Math.max(0f, mR.width() - 12 * mDensity),
                        TextUtils.TruncateAt.END).toString();
                c.drawText(y, cx, cy - (fm.ascent + fm.descent) / 2f, mText);
                mText.setAlpha(255);
            }
        }
    }

    @Override
    public void draw(Canvas c) {
        float kay = mKay.value();
        float cokme = Math.max(0f, Math.min(1f, mCokme.value()));
        if (cokme < 0.999f) {
            c.save();
            c.clipRect(0, 0, getWidth(), getHeight());
        }
        if (Math.abs(kay) > 0.5f) eylemleriCiz(c, kay);
        c.save();
        c.translate(kay, 0);
        super.draw(c);
        c.restore();
        if (cokme < 0.999f) c.restore();
    }

    // ------------------------------------------------------------------ touch

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        // a horizontal swipe over the trailing view (a switch, a pill) still slides the row
        if (mSag.isEmpty() && mSol.isEmpty()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mIlkX = e.getX();
                mIlkY = e.getY();
                return false;
            case MotionEvent.ACTION_MOVE:
                float dx = e.getX() - mIlkX;
                return Math.abs(dx) > 10 * mDensity && Math.abs(dx) > Math.abs(e.getY() - mIlkY) * 1.5f;
            default:
                return false;
        }
    }

    private boolean eylemVar() {
        return !mSag.isEmpty() || !mSol.isEmpty() || (mDuzenleme && mSilinince != null);
    }

    /** The open width on the side being revealed (negative = the end). */
    private float acikGenislik(boolean son) {
        List<KaydirmaEylemi> l = (son ^ rtl()) ? mSag : mSol;
        int n = l.size();
        if (n == 0 && son && mDuzenleme && mSilinince != null) n = 1;
        return n * eylemEni();
    }

    /** Edit mode's "Sil": shown as the end action while the minus circle is turned. */
    private void silmeyiGoster() {
        if (mSilinince == null) return;
        if (mSag.isEmpty()) {
            mSag.add(new KaydirmaEylemi("Sil").yikici(true).is(null));
            mSilEklendi = true;
        }
        mEksiDonme.animateTo(1f);
        kardesleriKapat();
        mKay.animateTo(rtl() ? acikGenislik(true) : -acikGenislik(true));
    }

    private boolean mSilEklendi;

    private void kardesleriKapat() {
        if (!(getParent() instanceof ViewGroup)) return;
        ViewGroup p = (ViewGroup) getParent();
        for (int i = 0; i < p.getChildCount(); i++) {
            View v = p.getChildAt(i);
            if (v != this && v instanceof ParcaSatir) ((ParcaSatir) v).eylemleriKapat();
        }
    }

    private void eylemCalistir(KaydirmaEylemi e) {
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        boolean sil = e.yikici && (e.is == null && mSilinince != null || mSilEklendi && e.is == null);
        Runnable is = sil ? mSilinince : e.is;
        if (e.yikici) {
            cok(is != null ? is : () -> { });
        } else {
            eylemleriKapat();
            if (is != null) is.run();
        }
    }

    /** The action whose capsule is under x (while open), or null. */
    private KaydirmaEylemi eylemAt(float x) {
        float kay = mKay.value();
        if (Math.abs(kay) < 1f) return null;
        List<KaydirmaEylemi> l = taraf(kay);
        int n = l.size();
        if (n == 0) return null;
        float bosluk = Math.abs(kay);
        float tekEn = bosluk / n;
        float w = getWidth();
        for (int i = 0; i < n; i++) {
            float bas = kay > 0 ? (n - 1 - i) * tekEn : w - (i + 1) * tekEn;
            if (x >= bas && x < bas + tekEn) return l.get(i);
        }
        return null;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled() || mKartta) return false;
        float x = e.getX();
        float y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mIlkX = x;
                mIlkY = y;
                mIlkKay = mKay.value();
                mKarar = false;
                mYatay = false;
                mTamEsik = false;
                mSurukluyor = false;
                if (mHiz != null) mHiz.recycle();
                mHiz = VelocityTracker.obtain();
                mHiz.addMovement(e);
                // edit mode: the handle drags the row, the minus circle offers "Sil"
                if (mDuzenleme && getParent() instanceof ParcaBolum && ((ParcaBolum) getParent()).siralanabilir()
                        && (rtl() ? x < 52 * mDensity : x > getWidth() - 52 * mDensity)) {
                    mSurukluyor = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    ((ParcaBolum) getParent()).surukleBasla(this, e.getRawY());
                    return true;
                }
                if (Math.abs(mIlkKay) < 1f) {
                    mBasili.animateTo(1f);
                    setPressed(true);
                }
                return true;
            case MotionEvent.ACTION_MOVE: {
                if (mSurukluyor) {
                    ((ParcaBolum) getParent()).surukle(e.getRawY());
                    return true;
                }
                mHiz.addMovement(e);
                float dx = x - mIlkX;
                float dy = y - mIlkY;
                if (!mKarar && Math.hypot(dx, dy) > 8 * mDensity) {
                    mKarar = true;
                    mYatay = eylemVar() && Math.abs(dx) > Math.abs(dy);
                    mBasili.animateTo(0f);
                    setPressed(false);
                    if (mYatay) {
                        getParent().requestDisallowInterceptTouchEvent(true);
                        kardesleriKapat();
                    }
                }
                if (mYatay) {
                    float k = mIlkKay + dx;
                    float sonMax = acikGenislik(true);
                    float basMax = acikGenislik(false);
                    // no actions on a side: that side resists; past the full-swipe point the row follows freely
                    boolean sonTaraf = rtl() ? k > 0 : k < 0;
                    float max = sonTaraf ? sonMax : basMax;
                    if (max <= 0f) k *= 0.15f;
                    mKay.snapTo(k);
                    boolean tam = max > 0f && Math.abs(k) > getWidth() * 0.6f;
                    if (tam != mTamEsik) {
                        mTamEsik = tam;
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    }
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                if (mSurukluyor) {
                    mSurukluyor = false;
                    ((ParcaBolum) getParent()).birak();
                    return true;
                }
                mBasili.animateTo(0f);
                if (mYatay) {
                    mHiz.computeCurrentVelocity(1000);
                    float v = mHiz.getXVelocity();
                    float k = mKay.value();
                    boolean sonTaraf = rtl() ? k > 0 : k < 0;
                    float acik = acikGenislik(sonTaraf);
                    if (mTamEsik) {
                        List<KaydirmaEylemi> l = taraf(k);
                        if (!l.isEmpty()) eylemCalistir(l.get(0));
                        else mKay.animateTo(0f);
                    } else if (acik > 0f && (Math.abs(k) > acik / 2f || Math.abs(v) > 900 * mDensity
                            && Math.signum(v) == Math.signum(k))) {
                        mKay.kick(v);
                        mKay.animateTo(Math.signum(k) * acik);
                    } else {
                        mKay.kick(v);
                        mKay.animateTo(0f);
                    }
                    return true;
                }
                if (!mKarar) {
                    // a tap: on an open row it runs the capsule under it or closes the row
                    if (Math.abs(mKay.value()) > 1f) {
                        KaydirmaEylemi a = eylemAt(x);
                        if (a != null) eylemCalistir(a);
                        else eylemleriKapat();
                        setPressed(false);
                        return true;
                    }
                    if (mDuzenleme && mSilinince != null && (rtl() ? x > getWidth() - 52 * mDensity
                            : x < 52 * mDensity)) {
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        silmeyiGoster();
                        setPressed(false);
                        return true;
                    }
                }
                if (isPressed()) {
                    setPressed(false);
                    if (mAksesuar == Aksesuar.ANAHTAR && mAnahtar != null) {
                        // tapping a switch row flips its switch, like the reference
                        mAnahtar.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        mAnahtar.toggle();
                    } else {
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        if (mSembol != null) mSembol.setKoyu(koyu()).oynat(this);
                        if (mKutu != null) mKutu.oynat(this);
                        performClick();
                    }
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                if (mSurukluyor) {
                    mSurukluyor = false;
                    ((ParcaBolum) getParent()).birak();
                }
                mBasili.animateTo(0f);
                setPressed(false);
                if (mYatay) mKay.animateTo(Math.abs(mKay.value()) > 1f && !mTamEsik
                        ? Math.signum(mKay.value()) * acikGenislik(rtl() ? mKay.value() > 0 : mKay.value() < 0) : 0f);
                return true;
            default:
                return true;
        }
    }

    // ------------------------------------------------------------------ accessibility

    @Override
    public CharSequence getAccessibilityClassName() {
        return mAksesuar == Aksesuar.ANAHTAR ? android.widget.Switch.class.getName()
                : android.widget.Button.class.getName();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        StringBuilder sb = new StringBuilder(mBaslik);
        if (mAlt != null) sb.append(", ").append(mAlt);
        if (mDeger != null && !mDeger.isEmpty()) sb.append(", ").append(mDeger);
        if (mAksesuar == Aksesuar.ROZET && mRozet > 0) sb.append(", ").append(mRozet);
        info.setText(sb.toString());
        if (mAksesuar == Aksesuar.ANAHTAR && mAnahtar != null) {
            info.setCheckable(true);
            info.setChecked(mAnahtar.isChecked());
        } else if (mAksesuar == Aksesuar.ONAY) {
            info.setCheckable(true);
            info.setChecked(mSecili);
        }
        for (KaydirmaEylemi k : mSol) info.addAction(new AccessibilityNodeInfo.AccessibilityAction(k.kimlik, k.yazi));
        for (KaydirmaEylemi k : mSag) info.addAction(new AccessibilityNodeInfo.AccessibilityAction(k.kimlik, k.yazi));
        if (mDuzenleme && mSilinince != null && mSag.isEmpty()) {
            info.addAction(new AccessibilityNodeInfo.AccessibilityAction(SIL_KIMLIGI, "Sil"));
        }
    }

    private static final int SIL_KIMLIGI = View.generateViewId();

    @Override
    public boolean performAccessibilityAction(int action, Bundle args) {
        List<KaydirmaEylemi> hepsi = new ArrayList<>(mSol);
        hepsi.addAll(mSag);
        for (KaydirmaEylemi k : hepsi) {
            if (k.kimlik == action) {
                eylemCalistir(k);
                return true;
            }
        }
        if (action == SIL_KIMLIGI && mSilinince != null) {
            cok(mSilinince);
            return true;
        }
        return super.performAccessibilityAction(action, args);
    }

    @Override
    protected void onDetachedFromWindow() {
        mBasili.stop();
        mBasili.snapTo(0f);
        mKay.stop();
        if (mHiz != null) {
            mHiz.recycle();
            mHiz = null;
        }
        super.onDetachedFromWindow();
    }
}
