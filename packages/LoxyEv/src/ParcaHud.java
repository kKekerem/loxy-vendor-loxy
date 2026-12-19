/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.media.AudioManager;
import android.provider.Settings;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowInsets;
import android.widget.FrameLayout;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;

/**
 * Toast / HUD (item 159.5, "Toast / HUD: ses, parlaklık, sessiz mod, kopyalandı, ekran görüntüsü"): a small glass
 * capsule that drops from the top of the screen, says one thing, and goes.
 *
 * <p>Kinds: a level (volume, brightness — a symbol and a filling capsule bar), a state (silent mode on/off, the bell
 * red or plain), a confirmation (copied, saved, screenshot taken) or any symbol and line. It falls in on a bouncy
 * spring while it grows from 80 %, a new message while it is up gives it a small bump instead of a second capsule,
 * it can be pushed away upward with a finger, and it leaves on its own after a moment. It is THE glass when the
 * activity has glass on (else the system's raised surface with a soft shadow).
 *
 * <p>The ready-made ones read the phone's real state: {@link #ses} the media volume, {@link #parlaklik} the screen
 * brightness setting, {@link #sessizMod} the ringer mode.
 */
public class ParcaHud extends View implements CamliParca {

    public enum Tur {
        /** A level bar (volume, brightness). */
        SEVIYE,
        /** A symbol and a line (and an optional second line). */
        MESAJ
    }

    private static final int ETIKET = 0x7F0B0E02;
    private static final long SURE_SEVIYE = 1300L;
    private static final long SURE_MESAJ = 1800L;

    private final float d;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mBaslik;
    private final TextPaint mAlt;
    private final RectF mR = new RectF();
    private final LoxySpringValue mGorun;
    private final LoxySpringValue mSeviye;
    private final LoxySpringValue mVurus;
    private final LoxySpringValue mCek;
    private final Runnable mGizle = this::gizle;
    private Tur mTur = Tur.MESAJ;
    private ParcaSembol mSembol;
    private int[] mSembolRenk;
    private String mYazi;
    private String mAltYazi;
    private boolean mGidiyor;
    private float mDownY;
    private boolean mSurukle;
    private int mUstBosluk;

    private ParcaHud(Context c) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        mBaslik = ParcaYazi.boya(ParcaYazi.Stil.ALT_BASLIK_KALIN, d);
        mAlt = ParcaYazi.boya(ParcaYazi.Stil.DIPNOT, d);
        mGorun = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_BOUNCY), (v, h, s) -> {
            yerlestir();
            if (s && mGidiyor && v < 0.02f) kaldirKendini();
        });
        mSeviye = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.KAYDIRICI), (v, h, s) -> invalidate());
        mVurus = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.SISME), (v, h, s) -> yerlestir());
        mCek = new LoxySpringValue(0f, ParcaYay.uygun(c, ParcaYay.APPLE_INTERACTIVE), (v, h, s) -> yerlestir());
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), v.getHeight() / 2f);
            }
        });
        setClipToOutline(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        // Apple's functional layer is glass by default (Anayasa Madde 71, LOXY_SIVI_CAM_YERLERI D1)
        ParcaCam.varsayilan(this, () -> true);
    }

    // ------------------------------------------------------------------ showing

    /** Shows [yazi] (and [alt], may be null) with symbol [sembol] in colour pair [renk] (null: label colour). */
    public static ParcaHud mesaj(Activity a, int sembol, int[] renk, String yazi, String alt) {
        ParcaHud h = bul(a);
        h.mTur = Tur.MESAJ;
        h.icerik(sembol, renk, yazi, alt);
        h.ac(SURE_MESAJ);
        return h;
    }

    /** Shows a level 0..1 with symbol [sembol]. */
    public static ParcaHud seviye(Activity a, int sembol, float seviye, String erisim) {
        ParcaHud h = bul(a);
        boolean ilk = h.mTur != Tur.SEVIYE || h.mGorun.value() < 0.05f;
        h.mTur = Tur.SEVIYE;
        h.icerik(sembol, null, erisim, null);
        if (ilk) h.mSeviye.snapTo(Math.max(0f, Math.min(1f, seviye)));
        else h.mSeviye.animateTo(Math.max(0f, Math.min(1f, seviye)));
        h.ac(SURE_SEVIYE);
        return h;
    }

    /** "Kopyalandı". */
    public static ParcaHud kopyalandi(Activity a) {
        return mesaj(a, ParcaSembol.KOPYALA, null, "Kopyalandı", null);
    }

    /** A confirmation in green ("Kaydedildi", "Ekran görüntüsü alındı"). */
    public static ParcaHud tamam(Activity a, String yazi) {
        return mesaj(a, ParcaSembol.ONAY, LoxyColors.GREEN, yazi, null);
    }

    /** The media volume as it is now. */
    public static ParcaHud ses(Activity a) {
        AudioManager am = a.getSystemService(AudioManager.class);
        int max = am != null ? Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)) : 1;
        int simdi = am != null ? am.getStreamVolume(AudioManager.STREAM_MUSIC) : 0;
        float k = simdi / (float) max;
        int s = simdi == 0 ? ParcaSembol.HOPARLOR_KAPALI : k < 0.34f ? ParcaSembol.HOPARLOR_1
                : k < 0.67f ? ParcaSembol.HOPARLOR_2 : ParcaSembol.HOPARLOR_3;
        return seviye(a, s, k, "Ses %" + Math.round(k * 100));
    }

    /** The brightness setting as it is now. */
    public static ParcaHud parlaklik(Activity a) {
        int p = Settings.System.getInt(a.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128);
        float k = Math.max(0f, Math.min(1f, p / 255f));
        return seviye(a, k < 0.4f ? ParcaSembol.GUNES_KUCUK : ParcaSembol.GUNES, k, "Parlaklık %" + Math.round(k * 100));
    }

    /** The ringer mode as it is now: silent (red bell) or not. */
    public static ParcaHud sessizMod(Activity a) {
        AudioManager am = a.getSystemService(AudioManager.class);
        int mod = am != null ? am.getRingerMode() : AudioManager.RINGER_MODE_NORMAL;
        if (mod == AudioManager.RINGER_MODE_NORMAL) {
            return mesaj(a, ParcaSembol.ZIL, null, "Sessiz mod kapalı", null);
        }
        return mesaj(a, ParcaSembol.ZIL_KAPALI, LoxyColors.RED, "Sessiz mod açık",
                mod == AudioManager.RINGER_MODE_VIBRATE ? "Titreşim açık" : null);
    }

    /** Takes the HUD of [a] away now (if any). */
    public static void kapat(Activity a) {
        View dekor = a.getWindow().getDecorView();
        Object o = dekor.getTag(ETIKET);
        if (o instanceof ParcaHud) ((ParcaHud) o).gizle();
    }

    private static ParcaHud bul(Activity a) {
        ViewGroup dekor = (ViewGroup) a.getWindow().getDecorView();
        Object o = dekor.getTag(ETIKET);
        if (o instanceof ParcaHud && ((ParcaHud) o).getParent() == dekor) return (ParcaHud) o;
        ParcaHud h = new ParcaHud(a);
        dekor.setTag(ETIKET, h);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.TOP | android.view.Gravity.CENTER_HORIZONTAL);
        WindowInsets ins = dekor.getRootWindowInsets();
        int ust = ins != null ? ins.getInsets(WindowInsets.Type.statusBars() | WindowInsets.Type.displayCutout()).top
                : Math.round(24 * h.d);
        h.mUstBosluk = ust;
        lp.topMargin = ust + Math.round(6 * h.d);
        dekor.addView(h, lp);
        h.setElevation(12 * h.d);
        h.setLiquidGlass(true);
        return h;
    }

    private void icerik(int sembol, int[] renk, String yazi, String alt) {
        if (mSembol == null || mSembol.id() != sembol) {
            if (mSembol != null) mSembol.setCallback(null);
            mSembol = ParcaSembol.of(sembol, ParcaSembol.Agirlik.YARI_KALIN);
            mSembol.setCallback(this);
        }
        mSembolRenk = renk;
        boolean degisti = !TextUtils.equals(yazi, mYazi) || !TextUtils.equals(alt, mAltYazi);
        mYazi = yazi;
        mAltYazi = alt;
        if (degisti) requestLayout();
        invalidate();
        if (yazi != null) announceForAccessibility(alt != null ? yazi + ", " + alt : yazi);
    }

    private void ac(long sure) {
        removeCallbacks(mGizle);
        boolean zatenAcik = mGorun.value() > 0.5f && !mGidiyor;
        mGidiyor = false;
        if (zatenAcik) {
            if (mTur == Tur.MESAJ) {
                mVurus.snapTo(0f);
                mVurus.kick(6f);
                mVurus.animateTo(0f);
            }
        } else {
            mCek.snapTo(0f);
            mGorun.animateTo(1f);
            if (mSembol != null && mTur == Tur.MESAJ) mSembol.oynat(this);
        }
        postDelayed(mGizle, sure);
    }

    private void gizle() {
        removeCallbacks(mGizle);
        mGidiyor = true;
        mGorun.animateTo(0f);
    }

    private void kaldirKendini() {
        ViewGroup p = (ViewGroup) getParent();
        if (p != null) {
            setLiquidGlass(false);
            p.removeView(this);
            if (p.getTag(ETIKET) == this) p.setTag(ETIKET, null);
        }
    }

    /** Places it: dropped from above the screen by [mGorun], grown from 80 %, bumped, pulled. */
    private void yerlestir() {
        float g = mGorun.value();
        float yol = mUstBosluk + getHeight() + 20 * d;
        setTranslationY(-(1f - g) * yol + Math.min(0f, mCek.value()) + Math.max(0f, mCek.value()) * 0.25f);
        float s = (0.8f + 0.2f * Math.min(1.08f, g)) * (1f + 0.06f * mVurus.value());
        setScaleX(s);
        setScaleY(s);
        setAlpha(Math.max(0f, Math.min(1f, g * 1.4f)));
        invalidateOutline();
    }

    // ------------------------------------------------------------------ touch: push it away

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDownY = e.getRawY();
                mSurukle = true;
                removeCallbacks(mGizle);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (mSurukle) mCek.snapTo(e.getRawY() - mDownY);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                mSurukle = false;
                if (mCek.value() < -18 * d) {
                    gizle();
                } else {
                    mCek.animateTo(0f);
                    postDelayed(mGizle, mTur == Tur.SEVIYE ? SURE_SEVIYE : SURE_MESAJ);
                }
                return true;
            default:
                return true;
        }
    }

    // ------------------------------------------------------------------ size and drawing

    private boolean koyu() {
        int m = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return m == Configuration.UI_MODE_NIGHT_YES;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int h;
        int w;
        if (mTur == Tur.SEVIYE) {
            h = Math.round(44 * d);
            w = Math.round(178 * d);
        } else {
            boolean iki = mAltYazi != null;
            h = Math.round((iki ? 54 : 46) * d);
            float metin = Math.max(mYazi != null ? mBaslik.measureText(mYazi) : 0f,
                    iki ? mAlt.measureText(mAltYazi) : 0f);
            w = Math.round(18 * d + 24 * d + 10 * d + metin + 22 * d);
            w = Math.max(w, Math.round(150 * d));
        }
        int maks = MeasureSpec.getSize(wSpec);
        if (maks > 0) w = Math.min(w, maks - Math.round(32 * d));
        setMeasuredDimension(w, h);
    }

    @Override
    protected boolean verifyDrawable(android.graphics.drawable.Drawable who) {
        return who == mSembol || super.verifyDrawable(who);
    }

    @Override
    protected void onDraw(Canvas c) {
        boolean koyu = koyu();
        LoxyColors.Ramp ramp = LoxyColors.ramp(koyu);
        float w = getWidth();
        float h = getHeight();
        if (!ParcaCam.camli(this)) {
            mBoya.setColor(koyu ? 0xFF2C2C2E : 0xFFFFFFFF);
            mBoya.setShadowLayer(16 * d, 0, 5 * d, koyu ? 0x66000000 : 0x24000000);
            mR.set(0, 0, w, h);
            LoxySquircle.draw(c, mR, h / 2f, mBoya);
            mBoya.clearShadowLayer();
        }
        float ss = 22 * d;
        float sx = 18 * d;
        int sembolRenk = mSembolRenk != null ? LoxyColors.pick(mSembolRenk, koyu) : ramp.labelPrimary;
        if (mSembol != null) {
            mSembol.setTint(sembolRenk);
            mSembol.setBounds(Math.round(sx), Math.round((h - ss) / 2f), Math.round(sx + ss),
                    Math.round((h + ss) / 2f));
            mSembol.draw(c);
        }
        float x = sx + ss + 12 * d;
        if (mTur == Tur.SEVIYE) {
            float bh = 8 * d;
            float sag = w - 20 * d;
            mR.set(x, (h - bh) / 2f, sag, (h + bh) / 2f);
            mBoya.setColor(koyu ? 0x3DFFFFFF : 0x24000000);
            LoxySquircle.draw(c, mR, bh / 2f, mBoya);
            float k = Math.max(0f, Math.min(1f, mSeviye.value()));
            if (k > 0.001f) {
                mR.right = x + Math.max(bh, (sag - x) * k);
                mBoya.setColor(ramp.labelPrimary);
                LoxySquircle.draw(c, mR, bh / 2f, mBoya);
            }
            return;
        }
        float sag = w - 18 * d;
        if (mYazi != null) {
            mBaslik.setColor(ramp.labelPrimary);
            String y = TextUtils.ellipsize(mYazi, mBaslik, sag - x, TextUtils.TruncateAt.END).toString();
            if (mAltYazi == null) {
                c.drawText(y, x, ParcaYazi.ortaTaban(mBaslik, h / 2f), mBaslik);
            } else {
                c.drawText(y, x, ParcaYazi.ortaTaban(mBaslik, h / 2f - 8 * d), mBaslik);
                mAlt.setColor(ramp.labelSecondary);
                String a = TextUtils.ellipsize(mAltYazi, mAlt, sag - x, TextUtils.TruncateAt.END).toString();
                c.drawText(a, x, ParcaYazi.ortaTaban(mAlt, h / 2f + 10 * d), mAlt);
            }
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        setPivotX(w / 2f);
        setPivotY(0f);
        yerlestir();
    }

    /** The real glass: a glass part is drawn in its stage's glass layer, not with the content. */
    @Override
    public void draw(android.graphics.Canvas c) {
        if (ParcaCamSahnesi.atla(this, c)) return;
        super.draw(c);
    }
}
