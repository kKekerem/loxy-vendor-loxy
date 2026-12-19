/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.anaekran;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetProviderInfo;
import android.graphics.Outline;
import android.graphics.Rect;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxyHaptics;
import com.loxy.common.LoxyLiquidGlass;
import com.loxy.common.LoxySpringValue;
import com.loxy.common.LoxySquircle;
import com.loxy.parca.ParcaCamYuzey;
import com.loxy.parca.ParcaIkonKutusu;
import com.loxy.parca.ParcaMenu;
import com.loxy.parca.ParcaSembol;
import com.loxy.parca.ParcaUygulamaSimgesi;
import com.loxy.parca.ParcaYay;
import com.loxy.parca.ParcaYazi;
import com.loxy.parca.ParcaZemin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The Loxy home screen (item 184: "Quickstep'i ve Launcher3'ü bırakıyoruz, kendi launcher'ını yaz; iOS ana ekranına
 * benzesin, widget'lar Material 3 şekilleri alabilsin, animasyonlar ve her şey özelleştirilebilir"). The same view
 * runs in Stüdyo (inside a phone frame, [onizleme] = true: opening an app is played here) and in the real launcher
 * (the activity starts the app). Every length is phone dp × {@code u = width / 393}.
 *
 * <p>Pages: Today (widgets) · home pages · App Library. The dock, the search capsule, the folders, the library tiles
 * and the iOS-look widgets are THE glass (glass surfaces with the one flag). Long press an icon: its menu; long
 * press the wallpaper: edit mode (icons wiggle, drag to reorder, "−" to remove, "Düzenle" › add widget / customise).
 * Pull down: search. Every motion uses the springs from {@link EvAyarlari}.
 */
public class LoxyEv extends FrameLayout implements ParcaZemin.Saglayici {

    public interface Dinleyici {
        void ac(EvModeli.Uygulama u, RectF kaynak);
    }

    private static final class Hal {
        LoxySpringValue x;
        LoxySpringValue y;
        LoxySpringValue bas;
        LoxySpringValue gor;
        ParcaCamYuzey cam;
        boolean kalkti;
        /** A widget stack's position (a member index; fractions while it slides). */
        LoxySpringValue yigin;
        /** The stack's dots (shown while swiping, then fading). */
        LoxySpringValue nokta;
        /** When the user last turned the stack by hand (smart rotation waits after that). */
        long elle;
    }

    private final float d;
    private float u = 1f;
    private final EvAyarlari mA;
    private EvModeli mM;
    private final Bitmap mDuvar;
    private final Matrix mDuvarM = new Matrix();
    private ParcaZemin mZemin;
    private final boolean mOnizleme;
    private Dinleyici mDinleyici;
    private final EvWidgetCizici mW;
    /** The real data behind Loxy's own widgets (10 Dec: nothing invented). */
    private final EvVeri mVeri;
    private final EvVeri.Dinleyici mVeriDinleyici = this::veriDegisti;
    /** Redraws the widgets that move with time (a second hand, a playing track) at their own pace. */
    private final Runnable mWidgetTik = this::widgetTik;
    /** The icon whose app is growing out of it (hidden until the opening transition ends). */
    private EvModeli.Uygulama mGizliIkon;
    /** The search (10 Dec: real; apps, suggestions, contacts, settings, calendar, calculator, web). */
    private final EvArama mAramaMotoru;
    private final android.widget.EditText mAramaAlani;
    private List<EvArama.Sonuc> mAramaSonuc = new ArrayList<>();
    private final List<Object[]> mAramaBolge = new ArrayList<>();
    private boolean mAramaAcik;
    private final Map<EvModeli.Oge, Hal> mHal = new HashMap<>();
    private final Map<EvModeli.Uygulama, ParcaUygulamaSimgesi> mSimge = new HashMap<>();
    private final List<EvModeli.Oge> mBugun = new ArrayList<>();
    private final List<ParcaCamYuzey> mKitaplikCam = new ArrayList<>();
    private final List<String> mKitaplikAd = new ArrayList<>();

    // real app widgets (the real launcher only, 10 Dec): the host, the live views by widget id, the gallery
    private EvWidgetEvi mEvi;
    private final Map<Integer, AppWidgetHostView> mAw = new HashMap<>();
    private EvKatman mWidgetUstu;
    /** A touch that began on a live widget: the widget gets it until it becomes a swipe or a long press. */
    private boolean mWidgetDokunus;
    private List<EvWidgetEvi.Kaynak> mGaleri;
    /** The app whose widgets the gallery shows (null = the list of apps). */
    private EvWidgetEvi.Kaynak mGaleriKaynak;
    private final Map<String, ParcaUygulamaSimgesi> mGaleriSimge = new HashMap<>();
    private final Map<AppWidgetProviderInfo, android.graphics.drawable.Drawable> mGaleriResim = new HashMap<>();
    private LoxySpringValue mGaleriKaydir;
    private float mIlkGaleri;

    // geometry (px)
    private float mYan;
    private float mUst;
    private float mHucreW;
    private float mHucreH;
    private float mIkon;
    private final RectF mDokR = new RectF();

    // springs
    private final LoxySpringValue mSayfa;
    private final LoxySpringValue mDuzen;
    private LoxySpringValue mTitreme;
    private final LoxySpringValue mKlasor;
    private final LoxySpringValue mArama;
    private final LoxySpringValue mSheet;
    private final LoxySpringValue mAc;
    private int mSayfaHedef;
    private float mDokGor = 1f;

    // glass
    private final ParcaCamYuzey mDokCam;
    private final ParcaCamYuzey mAraCam;
    private final ParcaCamYuzey mKlasorCam;
    private final ParcaCamYuzey mAramaCam;
    private final ParcaCamYuzey mDuzenleCam;
    private final ParcaCamYuzey mBittiCam;
    private final ParcaCamYuzey mSheetCam;
    private final ParcaCamYuzey mPencereCam;
    /** The glass lenses over the chosen tiles of the customise sheet (look · size · widget look). */
    private final ParcaCamYuzey[] mSecimCam = new ParcaCamYuzey[3];
    private final LoxySpringValue[] mSecimT = new LoxySpringValue[3];
    private boolean mSecimHazir;
    private int mCamSiniri;

    private EvModeli.Oge mAcikKlasor;
    private final RectF mKlasorKaynak = new RectF();
    private EvModeli.Uygulama mAcilan;
    private final RectF mAcKaynak = new RectF();
    private int mSheetTur;

    private final Paint mP = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final TextPaint mYazi = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mEtiket = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mR = new RectF();
    private final RectF mR2 = new RectF();
    /** Cell targets: never [mR], which every spring step (yerlestir) reuses as scratch. */
    private final RectF mHucre = new RectF();
    private boolean mToplu;
    private final LoxySpringValue mKitKaydir;
    private float mIlkKit;
    private final Path mYol = new Path();
    private final ParcaSembol mAraS = ParcaSembol.of(ParcaSembol.ARA, ParcaSembol.Agirlik.YARI_KALIN);
    private final ParcaSembol mEksiS = ParcaSembol.of(ParcaSembol.EKSI, ParcaSembol.Agirlik.KALIN);

    // touch
    private float mIlkX;
    private float mIlkY;
    private float mIlkSayfa;
    private boolean mKaydi;
    private boolean mYatay;
    private boolean mUzun;
    private EvModeli.Oge mDokunulan;
    private EvModeli.Uygulama mDokunulanDok;
    private EvModeli.Oge mTasinan;
    private float mTasX;
    private float mTasY;
    private android.view.VelocityTracker mHiz;
    private final Runnable mUzunBas = this::uzunBasildi;

    public LoxyEv(Context c, Bitmap duvar, EvAyarlari a, boolean onizleme) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        mA = a;
        mDuvar = duvar;
        mOnizleme = onizleme;
        setWillNotDraw(false);
        setClipChildren(false);
        mW = new EvWidgetCizici(duvar);
        mW.camGorunumu(a.simgeStili == ParcaUygulamaSimgesi.Stil.TONLU ? EvWidgetCizici.Gorunum.TONLU
                : EvWidgetCizici.Gorunum.CAM);
        mVeri = EvVeri.al(c);
        mW.setVeri(mVeri);
        mSayfa = new LoxySpringValue(0f, a.yay(), (v, hz, s) -> yerlestir());
        mDuzen = new LoxySpringValue(0f, ParcaYay.APPLE_SMOOTH, (v, hz, s) -> yerlestir());
        // the wiggle: an under-damped oscillator kept alive with a kick whenever it settles
        mTitreme = new LoxySpringValue(0f, new float[] {380f, 0.04f}, (v, hz, s) -> {
            if (s && mDuzen.value() > 0.5f) mTitreme.kick(9f);
            if (!mAw.isEmpty()) gercekWidgetlar();
            invalidateKatmanlar();
        });
        mGaleriKaydir = new LoxySpringValue(0f, ParcaYay.SAYFA, (v, hz, st) -> invalidateKatmanlar());
        mKlasor = new LoxySpringValue(0f, a.yay(), (v, hz, s) -> yerlestir());
        mArama = new LoxySpringValue(0f, ParcaYay.APPLE_SMOOTH, (v, hz, s) -> {
            aramaDurumu(v, s);
            yerlestir();
        });
        mSheet = new LoxySpringValue(0f, ParcaYay.SAYFA, (v, hz, s) -> yerlestir());
        mKitKaydir = new LoxySpringValue(0f, ParcaYay.SAYFA, (v, hz, s) -> yerlestir());
        mAc = new LoxySpringValue(0f, a.yay(), (v, hz, s) -> {
            if (s && v < 0.01f) mAcilan = null;
            yerlestir();
        });
        mEtiket.setTextAlign(Paint.Align.CENTER);
        mEtiket.setColor(0xFFFFFFFF);
        mDokCam = cam(c);
        mAraCam = cam(c);
        addView(new EvKatman(c, this::sayfalarCiz), new LayoutParams(-1, -1));
        // live app widgets go right below this layer, which draws their "−" in edit mode above them
        mWidgetUstu = new EvKatman(c, this::widgetUstuCiz);
        addView(mWidgetUstu, new LayoutParams(-1, -1));
        addView(mDokCam, new LayoutParams(-1, -1));
        addView(mAraCam, new LayoutParams(-1, -1));
        addView(new EvKatman(c, this::dokCiz), new LayoutParams(-1, -1));
        addView(new EvKatman(c, this::karartCiz), new LayoutParams(-1, -1));
        mKlasorCam = cam(c);
        addView(mKlasorCam, new LayoutParams(-1, -1));
        addView(new EvKatman(c, this::klasorCiz), new LayoutParams(-1, -1));
        mAramaCam = cam(c);
        addView(mAramaCam, new LayoutParams(-1, -1));
        addView(new EvKatman(c, this::aramaCiz), new LayoutParams(-1, -1));
        mAramaMotoru = new EvArama(c);
        mAramaMotoru.setDinleyici((q, l) -> {
            mAramaSonuc = l;
            invalidateKatmanlar();
        });
        mAramaAlani = aramaAlaniKur(c);
        addView(mAramaAlani, new LayoutParams(1, 1));
        mDuzenleCam = cam(c);
        mBittiCam = cam(c);
        addView(mDuzenleCam, new LayoutParams(-1, -1));
        addView(mBittiCam, new LayoutParams(-1, -1));
        addView(new EvKatman(c, this::duzenCiz), new LayoutParams(-1, -1));
        mSheetCam = cam(c);
        addView(mSheetCam, new LayoutParams(-1, -1));
        for (int k = 0; k < 3; k++) {
            mSecimCam[k] = cam(c);
            mSecimT[k] = new LoxySpringValue(0f, ParcaYay.APPLE_BOUNCY, (v, hz, st) -> yerlestir());
            addView(mSecimCam[k], new LayoutParams(-1, -1));
        }
        addView(new EvKatman(c, this::sheetCiz), new LayoutParams(-1, -1));
        mPencereCam = cam(c);
        addView(mPencereCam, new LayoutParams(-1, -1));
        addView(new EvKatman(c, this::pencereCiz), new LayoutParams(-1, -1));
        modelKur();
    }

    private static ParcaCamYuzey cam(Context c) {
        ParcaCamYuzey y = new ParcaCamYuzey(c);
        y.setVisibility(INVISIBLE);
        return y;
    }

    public void setDinleyici(Dinleyici d) {
        mDinleyici = d;
    }

    public EvAyarlari ayarlar() {
        return mA;
    }

    /** (Re)reads the apps and builds the pages; the glass of widgets, folders and library tiles is made here. */
    public void modelKur() {
        for (Hal h : mHal.values()) if (h.cam != null) removeView(h.cam);
        for (ParcaCamYuzey y : mKitaplikCam) removeView(y);
        mHal.clear();
        mKitaplikCam.clear();
        mKitaplikAd.clear();
        mM = EvModeli.yukle(getContext(), mA, !mOnizleme);
        if (mAramaMotoru != null) mAramaMotoru.setUygulamalar(mM.hepsi);
        mBugun.clear();
        // 10 Dec (note 81, "arayüzle bütünleşik"): the phone's real notifications live on the Today page
        Object[][] bugun = {{EvModeli.WidgetTur.SAAT, M3Sekil.Tur.KURABIYE_12, 0, 0, 2, 2},
                {EvModeli.WidgetTur.TAKVIM, M3Sekil.Tur.KARE, 2, 0, 2, 2},
                {EvModeli.WidgetTur.BILDIRIM, M3Sekil.Tur.KARE, 0, 2, 4, 2},
                {EvModeli.WidgetTur.PIL, M3Sekil.Tur.YONCA_4, 0, 4, 2, 2},
                {EvModeli.WidgetTur.NOT, M3Sekil.Tur.KEMER, 2, 4, 2, 2}};
        for (Object[] b : bugun) {
            EvModeli.Oge o = new EvModeli.Oge();
            o.widget = (EvModeli.WidgetTur) b[0];
            o.sekil = (M3Sekil.Tur) b[1];
            o.sutun = (int) b[2];
            o.satir = (int) b[3];
            o.en = (int) b[4];
            o.boy = (int) b[5];
            mBugun.add(o);
        }
        int index = 0;
        List<EvModeli.Oge> hepsi = new ArrayList<>(mBugun);
        for (List<EvModeli.Oge> s : mM.sayfalar) hepsi.addAll(s);
        for (EvModeli.Oge o : hepsi) {
            Hal h = new Hal();
            h.x = new LoxySpringValue(0f, mA.yay(), (v, hz, s) -> yerlestir());
            h.y = new LoxySpringValue(0f, mA.yay(), (v, hz, s) -> yerlestir());
            h.bas = new LoxySpringValue(0f, ParcaYay.BASMA, (v, hz, s) -> yerlestir());
            h.gor = new LoxySpringValue(1f, mA.yay(), (v, hz, s) -> yerlestir());
            if (o.widget != null) yiginYaylari(o, h);
            if ((o.widgetMi() && !o.gercekWidget()) || o.klasorMu()) {
                h.cam = cam(getContext());
                addView(h.cam, index++, new LayoutParams(-1, -1));
            }
            mHal.put(o, h);
        }
        for (String k : mM.kategoriler.keySet()) {
            ParcaCamYuzey y = cam(getContext());
            addView(y, index++, new LayoutParams(-1, -1));
            mKitaplikCam.add(y);
            mKitaplikAd.add(k);
            if (mKitaplikCam.size() >= 8) break;
        }
        mCamSiniri = index;
        if (mEvi != null) widgetlariKur();
        mSayfaHedef = bugunVar() ? 1 : 0;
        mSayfa.snapTo(mSayfaHedef);
        if (getWidth() > 0) olcuHesapla(getWidth(), getHeight(), true);
    }

    private ParcaUygulamaSimgesi simge(EvModeli.Uygulama a) {
        ParcaUygulamaSimgesi s = mSimge.get(a);
        if (s == null) {
            android.graphics.drawable.Drawable dr = a.ikon.getConstantState() != null
                    ? a.ikon.getConstantState().newDrawable().mutate() : a.ikon;
            s = new ParcaUygulamaSimgesi(dr);
            mSimge.put(a, s);
        }
        s.setStil(mA.simgeStili).setKoyu(true);
        return s;
    }

    /** Applies changed settings (icon look, size, springs...) right away. */
    public void ayarlarDegisti() {
        // tinted icons tint the widgets too (the reference's one "Tinted" choice for the whole home screen)
        mW.camGorunumu(mA.simgeStili == ParcaUygulamaSimgesi.Stil.TONLU ? EvWidgetCizici.Gorunum.TONLU
                : EvWidgetCizici.Gorunum.CAM);
        mSayfa.setSpring(mA.yay());
        mKlasor.setSpring(mA.yay());
        mAc.setSpring(mA.yay());
        for (Hal h : mHal.values()) {
            h.x.setSpring(mA.yay());
            h.y.setSpring(mA.yay());
        }
        if (getWidth() > 0) olcuHesapla(getWidth(), getHeight(), false);
        invalidateKatmanlar();
    }

    // ------------------------------------------------------------------ pages and geometry

    private boolean bugunVar() {
        return mA.bugunSayfasi;
    }

    private int sayfaSayisi() {
        return (bugunVar() ? 1 : 0) + mM.sayfalar.size() + (mA.kitaplik ? 1 : 0);
    }

    private int evSayfasi(int i) {
        int k = i - (bugunVar() ? 1 : 0);
        return k >= 0 && k < mM.sayfalar.size() ? k : -1;
    }

    private boolean kitaplikMi(int i) {
        return mA.kitaplik && i == sayfaSayisi() - 1;
    }

    private boolean bugunMu(int i) {
        return bugunVar() && i == 0;
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (w > 0 && h > 0) olcuHesapla(w, h, true);
    }

    private void olcuHesapla(int w, int h, boolean hemen) {
        u = w / 393f;
        float s = Math.max(w / (float) mDuvar.getWidth(), h / (float) mDuvar.getHeight());
        mDuvarM.setScale(s, s);
        mDuvarM.postTranslate(-(mDuvar.getWidth() * s - w) / 2f, -(mDuvar.getHeight() * s - h) / 2f);
        mIkon = (mA.buyukSimge ? 74 : 62) * u;
        mYan = 14 * u;
        mUst = 66 * u;
        mDokR.set(12 * u, h - 112 * u, w - 12 * u, h - 22 * u);
        float alt = mDokR.top - (mA.araKapsulu ? 54 : 26) * u;
        mHucreW = (w - 2 * mYan) / mA.sutun;
        mHucreH = (alt - mUst) / mA.satir;
        mToplu = true;
        for (EvModeli.Oge o : mHal.keySet()) {
            Hal hl = mHal.get(o);
            hucreYeri(o, mHucre);
            if (hemen) {
                hl.x.snapTo(mHucre.left);
                hl.y.snapTo(mHucre.top);
            } else {
                hl.x.animateTo(mHucre.left);
                hl.y.animateTo(mHucre.top);
            }
        }
        mToplu = false;
        yerlestir();
    }

    /** The rect of [o] on its page at rest (page-local: x from 0). */
    private void hucreYeri(EvModeli.Oge o, RectF out) {
        float padX = (mHucreW - mIkon) / 2f;
        float x = mYan + o.sutun * mHucreW + padX;
        float y = mUst + o.satir * mHucreH;
        float w = (o.en - 1) * mHucreW + mIkon;
        float h = (o.boy - 1) * mHucreH + mIkon;
        out.set(x, y, x + w, y + h);
    }

    /** Page [i]'s transform for the chosen page transition: translate, scale and fade. */
    private float[] sayfaDonusum(int i) {
        float p = mSayfa.value();
        float f = i - p;
        float w = getWidth();
        float tx = f * w;
        float sx = 1f;
        float sy = 1f;
        float px = w / 2f;
        float a = 1f;
        switch (mA.sayfaGecisi) {
            case DERINLIK:
                if (f < 0) {
                    tx = f * w * 0.3f;
                    sx = sy = 1f + 0.14f * Math.max(-1f, f);
                    a = 1f + Math.max(-1f, f);
                }
                break;
            case KUP:
                // the pages fold at their shared edge: the leaving one shrinks to its left edge, the coming one
                // grows from the right edge
                tx = 0f;
                if (f < 0) {
                    sx = Math.max(0f, 1f + f);
                    px = 0f;
                } else {
                    sx = Math.max(0f, 1f - f);
                    px = w;
                }
                a = 1f - Math.min(1f, Math.abs(f)) * 0.35f;
                break;
            case YIGIN:
                if (f < 0) {
                    tx = 0f;
                    sx = sy = 1f + 0.08f * Math.max(-1f, f);
                    a = 1f + Math.max(-1f, f);
                }
                break;
            default:
                break;
        }
        return new float[] {tx, sx, sy, px, a};
    }

    private void donustur(RectF r, float[] t) {
        float l = (r.left - t[3]) * t[1] + t[3] + t[0];
        float rr = (r.right - t[3]) * t[1] + t[3] + t[0];
        float cy = getHeight() / 2f;
        float tp = (r.top - cy) * t[2] + cy;
        float b = (r.bottom - cy) * t[2] + cy;
        r.set(l, tp, rr, b);
    }

    private float ikonKose(RectF r) {
        return Math.min(r.width(), r.height()) * ParcaUygulamaSimgesi.KOSE;
    }

    /**
     * The opening window's corner (note 70: "kare bir şey olmayacak"): while it grows it keeps the icon's
     * squircle ratio of its short side, so it is never a slightly rounded square; full size it has a big,
     * display-like corner.
     */
    private float pencereKose(RectF r) {
        return Math.min(Math.max(ikonKose(mAcKaynak), Math.min(r.width(), r.height()) * 0.24f), 58 * u);
    }

    private final Path mGeriYol = new Path();
    private final RectF mGeriR = new RectF();

    /** The receding home's outline: the screen as a big squircle (no square edge shows when it steps back). */
    private Path geriYol() {
        mGeriR.set(0, 0, getWidth(), getHeight());
        mGeriYol.reset();
        LoxySquircle.addRect(mGeriYol, mGeriR, 58 * u, LoxySquircle.N_CARD);
        return mGeriYol;
    }

    /** Positions every glass surface from the springs; called on every spring step. */
    private void yerlestir() {
        if (mToplu || getWidth() == 0 || mM == null) return;
        float duzenA = 1f - mDuzen.value() * 0;
        int n = sayfaSayisi();
        float kapan = 1f - Math.max(mKlasor.value(), Math.max(mArama.value(), mAc.value())) * 0.0f;
        // page glass: widgets (iOS look), folders, library tiles
        for (int i = 0; i < n; i++) {
            List<EvModeli.Oge> l = bugunMu(i) ? mBugun : evSayfasi(i) >= 0 ? mM.sayfalar.get(evSayfasi(i)) : null;
            float[] t = sayfaDonusum(i);
            boolean gor = Math.abs(i - mSayfa.value()) < 0.999f;
            if (l != null) {
                for (EvModeli.Oge o : l) {
                    Hal h = mHal.get(o);
                    if (h == null || h.cam == null) continue;
                    boolean m3 = o.widgetMi() && (mA.m3Widget || bugunMu(i));
                    if (!gor || m3 || h.kalkti || h.gor.value() < 0.05f) {
                        h.cam.setVisibility(INVISIBLE);
                        continue;
                    }
                    ogeYeri(o, h, mR);
                    donustur(mR, t);
                    if (mR.width() < 2f || mR.height() < 2f || t[4] < 0.02f) {
                        h.cam.setVisibility(INVISIBLE);
                        continue;
                    }
                    h.cam.setVisibility(VISIBLE);
                    h.cam.setAlpha(t[4] * duzenA * kapan);
                    h.cam.setSekil(new RectF(mR), o.widgetMi() ? Math.min(mR.width(), mR.height()) * 0.2f
                            : ikonKose(mR));
                }
            }
        }
        boolean kitGor = mA.kitaplik && Math.abs(n - 1 - mSayfa.value()) < 0.999f;
        float[] kt = sayfaDonusum(n - 1);
        for (int k = 0; k < mKitaplikCam.size(); k++) {
            ParcaCamYuzey y = mKitaplikCam.get(k);
            if (!kitGor) {
                y.setVisibility(INVISIBLE);
                continue;
            }
            kitaplikKutusu(k, mR);
            donustur(mR, kt);
            y.setVisibility(mR.bottom < 104 * u || mR.top > getHeight() || mR.width() < 2f || kt[4] < 0.02f
                    ? INVISIBLE : VISIBLE);
            y.setAlpha(kt[4]);
            y.setSekil(new RectF(mR), mR.width() * 0.2f);
        }
        // dock and search capsule (they stay on every page; the dock hides in the library)
        float kit = mA.kitaplik ? Math.max(0f, 1f - Math.abs(n - 1 - mSayfa.value())) : 0f;
        mDokGor = 1f - kit;
        mDokCam.setVisibility(mA.camDok && mDokGor > 0.02f ? VISIBLE : INVISIBLE);
        mR.set(mDokR);
        mR.offset(0, kit * 140 * u);
        mDokCam.setSekil(new RectF(mR), 34 * u);
        mDokCam.setAlpha(mDokGor);
        mAraCam.setVisibility(mA.araKapsulu && mDuzen.value() < 0.5f && mDokGor > 0.5f ? VISIBLE : INVISIBLE);
        mAraCam.setAlpha(Math.max(0f, mDokGor * 2f - 1f));
        mR.set(getWidth() / 2f - 44 * u, mDokR.top - 44 * u, getWidth() / 2f + 44 * u, mDokR.top - 14 * u);
        mAraCam.setSekil(new RectF(mR), 15 * u);
        // folder
        float kl = mKlasor.value();
        mKlasorCam.setVisibility(mAcikKlasor != null && kl > 0.01f ? VISIBLE : INVISIBLE);
        if (mAcikKlasor != null) {
            klasorPaneli(mR2);
            lerp(mKlasorKaynak, mR2, kl, mR);
            mKlasorCam.setSekil(new RectF(mR), karistir(ikonKose(mKlasorKaynak), 38 * u, kl));
        }
        // search
        float ar = mArama.value();
        mAramaCam.setVisibility(ar > 0.01f ? VISIBLE : INVISIBLE);
        mR.set(10 * u, karistir(-60 * u, 54 * u, ar), getWidth() - 10 * u, karistir(-10 * u, 54 * u + 52 * u, ar));
        mAramaCam.setSekil(new RectF(mR), 26 * u);
        if (mAramaAlani != null) {
            LayoutParams lp = (LayoutParams) mAramaAlani.getLayoutParams();
            int l = Math.round(mR.left + 42 * u);
            int t = Math.round(mR.top);
            int w = Math.round(mR.width() - 42 * u - 12 * u);
            int h = Math.round(mR.height());
            if (lp.leftMargin != l || lp.topMargin != t || lp.width != w || lp.height != h) {
                lp.leftMargin = l;
                lp.topMargin = t;
                lp.width = Math.max(1, w);
                lp.height = Math.max(1, h);
                mAramaAlani.setLayoutParams(lp);
            }
            mAramaAlani.setAlpha(Math.max(0f, Math.min(1f, (ar - 0.6f) / 0.4f)));
        }
        // edit bar
        float dz = mDuzen.value();
        mDuzenleCam.setVisibility(dz > 0.02f ? VISIBLE : INVISIBLE);
        mBittiCam.setVisibility(dz > 0.02f ? VISIBLE : INVISIBLE);
        float ey = karistir(-30 * u, 40 * u, dz);
        mDuzenleCam.setSekil(new RectF(16 * u, ey, 108 * u, ey + 34 * u), 17 * u);
        mBittiCam.setSekil(new RectF(getWidth() - 86 * u, ey, getWidth() - 16 * u, ey + 34 * u), 17 * u);
        // sheet
        float sh = mSheet.value();
        mSheetCam.setVisibility(sh > 0.01f ? VISIBLE : INVISIBLE);
        float sy = karistir(getHeight() + 10 * u, getHeight() * 0.42f, sh);
        mSheetCam.setSekil(new RectF(8 * u, sy, getWidth() - 8 * u, getHeight() + 40 * u), 38 * u);
        secimYerlestir();
        if (!mAw.isEmpty()) gercekWidgetlar();
        // the app window, glass while it grows (opening style "Cam")
        float ac = mAc.value();
        boolean pc = mOnizleme && mAcilan != null && mA.acilis == EvAyarlari.Acilis.CAM && ac > 0.01f;
        mPencereCam.setVisibility(pc ? VISIBLE : INVISIBLE);
        if (pc) {
            pencereYeri(mR);
            mPencereCam.setSekil(new RectF(mR), pencereKose(mR));
        }
        invalidateKatmanlar();
    }

    private void invalidateKatmanlar() {
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v instanceof EvKatman) v.invalidate();
        }
        invalidate();
    }

    private void ogeYeri(EvModeli.Oge o, Hal h, RectF out) {
        float w = (o.en - 1) * mHucreW + mIkon;
        float hh = (o.boy - 1) * mHucreH + mIkon;
        if (mTasinan == o) {
            out.set(mTasX - w / 2f, mTasY - hh / 2f, mTasX + w / 2f, mTasY + hh / 2f);
        } else {
            out.set(h.x.value(), h.y.value(), h.x.value() + w, h.y.value() + hh);
        }
        if (mTasinan != o) out.offset(0, (mBugun.contains(o) ? 44 * u : 0) + 16 * u * mDuzen.value());
        float s = (1f - (1f - mA.basmaOlcek) * h.bas.value()) * (0.3f + 0.7f * Math.max(0f, h.gor.value()));
        if (mTasinan == o) s = 1.12f;
        float cx = out.centerX();
        float cy = out.centerY();
        out.set(cx - out.width() / 2f * s, cy - out.height() / 2f * s, cx + out.width() / 2f * s,
                cy + out.height() / 2f * s);
    }

    private void kitaplikKutusu(int k, RectF out) {
        float w = getWidth();
        float kutu = (w - 2 * 24 * u - 22 * u) / 2f;
        float x = 24 * u + (k % 2) * (kutu + 22 * u);
        float y = 118 * u + (k / 2) * (kutu + 38 * u) - mKitKaydir.value();
        out.set(x, y, x + kutu, y + kutu);
    }

    /** How far the library scrolls: its last row ends above the home indicator. */
    private float kitaplikSiniri() {
        float w = getWidth();
        float kutu = (w - 2 * 24 * u - 22 * u) / 2f;
        int satir = (mKitaplikCam.size() + 1) / 2;
        float alt = 118 * u + satir * (kutu + 38 * u) + 20 * u;
        return Math.max(0f, alt - getHeight());
    }

    private void klasorPaneli(RectF out) {
        int n = mAcikKlasor == null ? 0 : mAcikKlasor.klasor.size();
        int satir = Math.max(1, (int) Math.ceil(n / 3f));
        float w = getWidth() - 56 * u;
        float h = 40 * u + satir * 96 * u;
        float cy = getHeight() * 0.46f;
        out.set(28 * u, cy - h / 2f, 28 * u + w, cy + h / 2f);
    }

    private void pencereYeri(RectF out) {
        float t = mAc.value();
        mR2.set(0, 0, getWidth(), getHeight());
        lerp(mAcKaynak, mR2, t, out);
    }

    private static void lerp(RectF a, RectF b, float t, RectF out) {
        out.set(a.left + (b.left - a.left) * t, a.top + (b.top - a.top) * t, a.right + (b.right - a.right) * t,
                a.bottom + (b.bottom - a.bottom) * t);
    }

    private static float karistir(float a, float b, float t) {
        return a + (b - a) * t;
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public ParcaZemin parcaZemini() {
        if (mZemin == null) mZemin = ParcaZemin.resim(mDuvar, this);
        return mZemin;
    }

    @Override
    protected void onDraw(Canvas c) {
        // the home recedes while an app opens over it (opening style "Derinlik" recedes more)
        float ac = mOnizleme && mAcilan != null ? mAc.value() : 0f;
        float geri = mA.acilis == EvAyarlari.Acilis.DERINLIK ? 0.12f : 0.05f;
        if (ac > 0.001f) c.drawColor(0xFF000000);
        c.save();
        float s = 1f - geri * ac;
        c.scale(s, s, getWidth() / 2f, getHeight() / 2f);
        if (ac > 0.001f) c.clipPath(geriYol());
        c.drawBitmap(mDuvar, mDuvarM, mP);
        c.restore();
    }

    @Override
    protected boolean drawChild(Canvas c, View child, long t) {
        // the whole home (glass and content) recedes under an opening app, like the wallpaper
        float ac = mOnizleme && mAcilan != null ? mAc.value() : 0f;
        int i = indexOfChild(child);
        boolean pencere = child == mPencereCam || i == getChildCount() - 1;
        if (ac > 0.001f && !pencere) {
            float geri = mA.acilis == EvAyarlari.Acilis.DERINLIK ? 0.12f : 0.05f;
            c.save();
            float s = 1f - geri * ac;
            c.scale(s, s, getWidth() / 2f, getHeight() / 2f);
            c.clipPath(geriYol());
            boolean r = super.drawChild(c, child, t);
            c.restore();
            return r;
        }
        return super.drawChild(c, child, t);
    }

    private final Path mSurekliYol = new Path();
    private final RectF mSurekliR = new RectF();

    /** A continuous-corner (G2 squircle) shape with [mP]: nothing on the home has a circular-arc or square corner. */
    private void surekli(Canvas c, float l, float t, float r, float b, float k) {
        mSurekliR.set(l, t, r, b);
        mSurekliYol.reset();
        com.loxy.common.LoxySquircle.addRect(mSurekliYol, mSurekliR, Math.min(k, Math.min(r - l, b - t) / 2f),
                com.loxy.common.LoxySquircle.N_CARD);
        c.drawPath(mSurekliYol, mP);
    }

    // ------------------------------------------------------------------ widget stacks (10 Dec)

    /** The stack under the finger while it is being turned (null = none). */
    private EvModeli.Oge mYiginKay;
    private float mIlkYigin;

    private void yiginYaylari(EvModeli.Oge o, Hal h) {
        h.yigin = new LoxySpringValue(o.yiginSira, ParcaYay.SAYFA, (v, hz, st) -> invalidateKatmanlar());
        h.nokta = new LoxySpringValue(0f, ParcaYay.APPLE_SMOOTH, (v, hz, st) -> invalidateKatmanlar());
    }

    /**
     * A stack: the member on show and, while it turns, the next one sliding in from below / above inside the
     * widget's own shape; the leaving one steps back a little (depth). The dots at its side show where it is.
     */
    private void yiginCiz(Canvas c, EvModeli.Oge o, Hal h, RectF r, boolean m3, float olc, float a) {
        float v = h.yigin.value();
        int n = o.yigin.size();
        EvModeli.WidgetTur gosterilen = o.widget;
        int yakin = Math.max(0, Math.min(n - 1, Math.round(v)));
        int komsu = v >= yakin ? yakin + 1 : yakin - 1;
        c.save();
        c.clipPath(mW.sekil(o, r, m3));
        // the neighbour first, the nearest last (its taps are the ones recorded)
        for (int k = 0; k < 2; k++) {
            int i = k == 0 ? komsu : yakin;
            if (i < 0 || i >= n) continue;
            float fark = i - v;
            if (k == 0 && Math.abs(fark) > 0.999f) continue;
            float t = Math.min(1f, Math.abs(fark));
            o.widget = o.yigin.get(i);
            c.save();
            c.translate(0, fark * r.height());
            float sc = 1f - 0.07f * t;
            c.scale(sc, sc, r.centerX(), r.centerY());
            mW.ciz(c, o, new RectF(r), m3, olc, a * (1f - 0.55f * t));
            c.restore();
        }
        c.restore();
        o.widget = gosterilen;
        // the dots: just outside the widget's trailing edge, the current one bright
        float na = h.nokta == null ? 0f : h.nokta.value();
        if (na > 0.02f) {
            float ara = 8.5f * u;
            float x = Math.min(getWidth() - 5 * u, r.right + 7 * u);
            float y0 = r.centerY() - (n - 1) * ara / 2f;
            for (int i = 0; i < n; i++) {
                float yak = Math.max(0f, 1f - Math.abs(i - v));
                mP.setColor(0xFFFFFFFF);
                mP.setAlpha(Math.round(255 * na * a * (0.35f + 0.65f * yak)));
                c.drawCircle(x, y0 + i * ara, (2.4f + 0.8f * yak) * u, mP);
            }
        }
    }

    /** Lets go of a turned stack: it settles on a member (a flick goes one further) and remembers it. */
    private void yiginBirak(EvModeli.Oge o) {
        Hal h = mHal.get(o);
        if (h == null || h.yigin == null) return;
        float boy = Math.max(1f, ogeYuksekligi(o));
        float vy = mHiz == null ? 0 : -mHiz.getYVelocity() / boy;
        int n = o.yigin.size();
        int hedef = Math.round(h.yigin.value() + vy * 0.16f);
        if (Math.abs(vy) > 0.5f && hedef == Math.round(mIlkYigin)) hedef = Math.round(mIlkYigin) + (vy > 0 ? 1 : -1);
        hedef = Math.max(0, Math.min(n - 1, hedef));
        if (hedef != o.yiginSira) LoxyHaptics.tick(this);
        h.yigin.kick(vy);
        h.yigin.animateTo(hedef);
        o.yiginGoster(hedef);
        h.elle = System.currentTimeMillis();
        postDelayed(() -> h.nokta.animateTo(0f), 900);
        kaydet();
        invalidateKatmanlar();
    }

    private float ogeYuksekligi(EvModeli.Oge o) {
        ogeYeri(o, mHal.get(o), mR2);
        return mR2.height();
    }

    /** Turns [o] to member [i] on its spring (smart rotation, or a menu choice). */
    private void yiginCevir(EvModeli.Oge o, int i) {
        Hal h = mHal.get(o);
        if (h == null || !o.yiginMi()) return;
        if (h.yigin == null) yiginYaylari(o, h);
        o.yiginGoster(i);
        h.yigin.animateTo(o.yiginSira);
        h.nokta.animateTo(1f);
        postDelayed(() -> h.nokta.animateTo(0f), 1100);
        invalidateKatmanlar();
    }

    /**
     * Smart rotation from the phone's real state: a stack turns to the playing track, to an event starting within
     * the hour, or to new notifications — never sooner than 10 minutes after the user turned it by hand, and only
     * when something actually changed.
     */
    private void akilliDondur() {
        if (mM == null || mDuzen.value() > 0.5f || mYiginKay != null) return;
        long simdi = System.currentTimeMillis();
        List<EvModeli.Oge> hepsi = new ArrayList<>(mBugun);
        for (List<EvModeli.Oge> l : mM.sayfalar) hepsi.addAll(l);
        for (EvModeli.Oge o : hepsi) {
            if (!o.yiginMi() || !o.akilli) continue;
            Hal h = mHal.get(o);
            if (h == null || simdi - h.elle < 10 * 60_000L) continue;
            EvModeli.WidgetTur hedef = onemli(o, simdi);
            if (hedef == null || hedef == o.widget) continue;
            int i = o.yigin.indexOf(hedef);
            if (i >= 0) yiginCevir(o, i);
        }
    }

    /** What in [o]'s stack matters most now (null = nothing in particular). */
    private EvModeli.WidgetTur onemli(EvModeli.Oge o, long simdi) {
        EvMuzik.Calan m = mVeri.muzik.calan();
        if (o.yigin.contains(EvModeli.WidgetTur.MUZIK) && m != null && m.caliyor) return EvModeli.WidgetTur.MUZIK;
        if (o.yigin.contains(EvModeli.WidgetTur.TAKVIM)) {
            for (EvTakvim.Etkinlik e : mVeri.takvim.gun(0)) {
                if (!e.tumGun && e.bas > simdi - 5 * 60_000L && e.bas - simdi < 60 * 60_000L) {
                    return EvModeli.WidgetTur.TAKVIM;
                }
            }
        }
        if (o.yigin.contains(EvModeli.WidgetTur.BILDIRIM)) {
            for (EvBildirim.Bildirim b : mVeri.bildirim.liste()) {
                if (!b.surekli && !b.sessiz && simdi - b.zaman < 15 * 60_000L) return EvModeli.WidgetTur.BILDIRIM;
            }
        }
        return null;
    }

    /** Long press on one of Loxy's own widgets: its menu (stack, smart rotation, edit, remove). */
    private void widgetMenusu(EvModeli.Oge o) {
        Hal h = mHal.get(o);
        ogeYeri(o, h, mR);
        View capa = new View(getContext());
        LayoutParams lp = new LayoutParams(Math.round(mR.width()), Math.round(mR.height()));
        lp.leftMargin = Math.round(mR.left);
        lp.topMargin = Math.round(mR.top);
        addView(capa, lp);
        List<ParcaMenu.Oge> ogeler = new ArrayList<>();
        if (o.widget == EvModeli.WidgetTur.SAAT && (o.en >= 3 || o.boy >= 3)) {
            ogeler.add(new ParcaMenu.Oge("Şehirleri düzenle").alt("Dünya saatleri").sembol(ParcaSembol.DUNYA)
                    .altMenu(true).eylem(() -> post(() -> sehirMenusu(o))));
        }
        ogeler.add(new ParcaMenu.Oge("Yığına widget ekle").sembol(ParcaSembol.ARTI_DAIRE).altMenu(true)
                .eylem(() -> post(() -> yiginaEkleMenusu(o))));
        if (o.yiginMi()) {
            ogeler.add(new ParcaMenu.Oge("Akıllı döndürme").alt("Çalan müzik, yaklaşan etkinlik, yeni bildirim")
                    .sembol(ParcaSembol.YENILE).secili(o.akilli).eylem(() -> {
                        o.akilli = !o.akilli;
                        kaydet();
                    }));
            ogeler.add(new ParcaMenu.Oge(o.widget.ad + " yığından çıksın").sembol(ParcaSembol.EKSI)
                    .eylem(() -> yigindanCikar(o)));
        }
        ogeler.add(new ParcaMenu.Oge("Ana ekranı düzenle").sembol(ParcaSembol.KALEM).grupBasi(true)
                .eylem(this::duzenAc));
        ogeler.add(new ParcaMenu.Oge(o.yiginMi() ? "Yığını kaldır" : "Widget'ı kaldır").sembol(ParcaSembol.COP)
                .yikici(true).eylem(() -> kaldir(o)));
        capa.post(() -> {
            ParcaMenu.goster(capa, this, ogeler, null, true);
            postDelayed(() -> removeView(capa), 600);
        });
        LoxyHaptics.longPress(this);
    }

    /**
     * The clock widget's world cities: a tap adds or removes a city (three besides the phone's own; a fourth
     * replaces the oldest). "Otomatik" goes back to the cities chosen by offset.
     */
    private void sehirMenusu(EvModeli.Oge o) {
        Hal h = mHal.get(o);
        if (h == null) return;
        ogeYeri(o, h, mR);
        View capa = new View(getContext());
        LayoutParams lp = new LayoutParams(Math.round(mR.width()), Math.round(mR.height()));
        lp.leftMargin = Math.round(mR.left);
        lp.topMargin = Math.round(mR.top);
        addView(capa, lp);
        List<ParcaMenu.Oge> ogeler = new ArrayList<>();
        ogeler.add(new ParcaMenu.Oge("Otomatik").alt("Telefonun saatinden farklı olanlar")
                .secili(o.saatDilimleri == null).eylem(() -> {
                    o.saatDilimleri = null;
                    kaydet();
                    invalidateKatmanlar();
                }));
        String yerel = java.util.TimeZone.getDefault().getID();
        for (String z : EvWidgetCizici.SECILEBILIR_DILIMLER) {
            if (z.equals(yerel)) continue;
            boolean secili = o.saatDilimleri != null && o.saatDilimleri.contains(z);
            java.util.TimeZone tz = java.util.TimeZone.getTimeZone(z);
            ogeler.add(new ParcaMenu.Oge(EvSehirler.bolgeSehri(z)).alt(EvWidgetCizici.fark(tz)).secili(secili)
                    .eylem(() -> {
                        if (o.saatDilimleri == null) o.saatDilimleri = new ArrayList<>();
                        if (o.saatDilimleri.contains(z)) {
                            o.saatDilimleri.remove(z);
                            if (o.saatDilimleri.isEmpty()) o.saatDilimleri = null;
                        } else {
                            o.saatDilimleri.add(z);
                            while (o.saatDilimleri.size() > 3) o.saatDilimleri.remove(0);
                        }
                        kaydet();
                        invalidateKatmanlar();
                    }));
        }
        capa.post(() -> {
            ParcaMenu.goster(capa, this, ogeler, null, true);
            postDelayed(() -> removeView(capa), 600);
        });
    }

    /** The Loxy widgets not yet in [o]'s stack; the chosen one joins it and comes to the front. */
    private void yiginaEkleMenusu(EvModeli.Oge o) {
        Hal h = mHal.get(o);
        if (h == null) return;
        ogeYeri(o, h, mR);
        View capa = new View(getContext());
        LayoutParams lp = new LayoutParams(Math.round(mR.width()), Math.round(mR.height()));
        lp.leftMargin = Math.round(mR.left);
        lp.topMargin = Math.round(mR.top);
        addView(capa, lp);
        List<ParcaMenu.Oge> ogeler = new ArrayList<>();
        for (EvModeli.WidgetTur t : LOXY_SIRA) {
            if (t == o.widget || o.yigin != null && o.yigin.contains(t)) continue;
            // a photo widget fills its shape edge to edge: it does not share a stack's surface
            if (t == EvModeli.WidgetTur.FOTO || o.widget == EvModeli.WidgetTur.FOTO) continue;
            ogeler.add(new ParcaMenu.Oge(t.ad).eylem(() -> {
                if (o.yigin == null) {
                    o.yigin = new ArrayList<>();
                    o.yigin.add(o.widget);
                }
                o.yigin.add(t);
                if (h.yigin == null) yiginYaylari(o, h);
                h.elle = System.currentTimeMillis();
                yiginCevir(o, o.yigin.size() - 1);
                kaydet();
            }));
        }
        if (ogeler.isEmpty()) {
            removeView(capa);
            return;
        }
        capa.post(() -> {
            ParcaMenu.goster(capa, this, ogeler, null, true);
            postDelayed(() -> removeView(capa), 600);
        });
    }

    private void yigindanCikar(EvModeli.Oge o) {
        if (!o.yiginMi()) return;
        o.yigin.remove(o.yiginSira);
        if (o.yigin.size() <= 1) {
            o.widget = o.yigin.get(0);
            o.yigin = null;
            o.yiginSira = 0;
        } else {
            o.yiginGoster(Math.min(o.yiginSira, o.yigin.size() - 1));
        }
        mW.unut(o);
        Hal h = mHal.get(o);
        if (h != null && h.yigin != null) h.yigin.snapTo(o.yiginSira);
        kaydet();
        invalidateKatmanlar();
    }

    // ------------------------------------------------------------------ badges (10 Dec, note 81)

    /**
     * The real counts on the app icons (package → count) from the notifications the phone really has; empty
     * without notification access or when the system's "notification dot on app icon" is off.
     */
    private java.util.Map<String, Integer> mRozet = java.util.Collections.emptyMap();
    /** The last count of each badge (kept while it shrinks away). */
    private final java.util.Map<String, Integer> mRozetSon = new java.util.HashMap<>();
    /** Each badge's spring: it pops in with an overshoot when a notification comes, shrinks away when read. */
    private final java.util.Map<String, LoxySpringValue> mRozetYay = new java.util.HashMap<>();
    private final Paint mRozetYazi = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRozetR = new RectF();

    /** Reads the counts again (on every data change). */
    private void rozetOku() {
        boolean acik = true;
        try {
            acik = android.provider.Settings.Secure.getInt(getContext().getContentResolver(), "notification_badging", 1)
                    == 1;
        } catch (RuntimeException e) {
            acik = true;
        }
        mRozet = acik ? mVeri.bildirim.rozetSayilari() : java.util.Collections.emptyMap();
        for (java.util.Map.Entry<String, Integer> e : mRozet.entrySet()) {
            Integer once = mRozetSon.put(e.getKey(), e.getValue());
            LoxySpringValue v = rozetYayi(e.getKey());
            if (once == null || once < e.getValue()) {
                // a new one: a small pop past full size, then it settles
                v.animateTo(1f);
                if (once != null) {
                    v.snapTo(1.18f);
                    v.animateTo(1f);
                }
            }
        }
        for (java.util.Map.Entry<String, LoxySpringValue> e : mRozetYay.entrySet()) {
            if (!mRozet.containsKey(e.getKey())) e.getValue().animateTo(0f);
        }
    }

    private LoxySpringValue rozetYayi(String paket) {
        LoxySpringValue v = mRozetYay.get(paket);
        if (v == null) {
            v = new LoxySpringValue(0f, ParcaYay.APPLE_BOUNCY, (x, hz, st) -> invalidateKatmanlar());
            mRozetYay.put(paket, v);
        }
        return v;
    }

    /** The badge of [paket] on [ikon] (nothing when it has none). */
    private void rozetCiz(Canvas c, String paket, RectF ikon, float a) {
        LoxySpringValue v = mRozetYay.get(paket);
        if (v == null) return;
        Integer n = mRozetSon.get(paket);
        if (n == null) return;
        rozetCiz(c, n, v.value(), ikon, a);
    }

    /**
     * A red continuous capsule over the icon's top-right corner with the count in white (Apple's badge: it stands
     * a little outside the icon; never a square, never a plain dot).
     */
    private void rozetCiz(Canvas c, int n, float t, RectF ikon, float a) {
        if (t < 0.02f || a < 0.02f || n <= 0) return;
        String yazi = n > 99 ? "99+" : String.valueOf(n);
        float boy = ikon.width() * 0.37f;
        mRozetYazi.setTypeface(ParcaYazi.yuz(600));
        mRozetYazi.setTextSize(boy * 0.6f);
        mRozetYazi.setTextAlign(Paint.Align.CENTER);
        float en = Math.max(boy, mRozetYazi.measureText(yazi) + boy * 0.55f);
        float sag = ikon.right + boy * 0.22f;
        float ust = ikon.top - boy * 0.22f;
        float cx = sag - en / 2f;
        float cy = ust + boy / 2f;
        float k = Math.max(0f, t);
        mRozetR.set(cx - en / 2f * k, cy - boy / 2f * k, cx + en / 2f * k, cy + boy / 2f * k);
        mP.setColor(0xFFFF3B30);
        mP.setAlpha(Math.round(255 * a * Math.min(1f, t)));
        surekli(c, mRozetR.left, mRozetR.top, mRozetR.right, mRozetR.bottom, boy / 2f * k);
        mRozetYazi.setColor(0xFFFFFFFF);
        mRozetYazi.setAlpha(Math.round(255 * a * Math.min(1f, t)));
        c.save();
        c.scale(k, k, cx, cy);
        c.drawText(yazi, cx, cy + boy * 0.21f, mRozetYazi);
        c.restore();
    }

    /** A folder's badge: the sum of its apps' counts (its spring is the largest of theirs). */
    private void klasorRozeti(Canvas c, EvModeli.Oge o, RectF ikon, float a) {
        int top = 0;
        float t = 0f;
        for (EvModeli.Uygulama u2 : o.klasor) {
            String p = u2.paket();
            LoxySpringValue v = mRozetYay.get(p);
            Integer n = mRozetSon.get(p);
            if (v == null || n == null || v.value() < 0.02f) continue;
            if (mRozet.containsKey(p)) top += n;
            t = Math.max(t, v.value());
        }
        if (top == 0) {
            // all read: the last ones shrink away with their own count
            for (EvModeli.Uygulama u2 : o.klasor) {
                LoxySpringValue v = mRozetYay.get(u2.paket());
                Integer n = mRozetSon.get(u2.paket());
                if (v != null && n != null && v.value() >= 0.02f) top += n;
            }
        }
        rozetCiz(c, top, t, ikon, a);
    }

    private void sayfalarCiz(Canvas c) {
        if (mM == null) return;
        int n = sayfaSayisi();
        float p = mSayfa.value();
        for (int i = 0; i < n; i++) {
            if (Math.abs(i - p) >= 0.999f) continue;
            float[] t = sayfaDonusum(i);
            c.save();
            c.translate(t[0], 0);
            c.scale(t[1], t[2], t[3], getHeight() / 2f);
            int katman = t[4] < 0.999f ? c.saveLayerAlpha(0, 0, getWidth(), getHeight(), Math.round(255
                    * Math.max(0f, t[4]))) : -1;
            if (bugunMu(i)) bugunCiz(c);
            else if (kitaplikMi(i)) kitaplikCiz(c);
            else sayfaCiz(c, mM.sayfalar.get(evSayfasi(i)), i);
            if (katman >= 0) c.restoreToCount(katman);
            c.restore();
        }
        if (mTasinan != null) {
            Hal h = mHal.get(mTasinan);
            ogeCiz(c, mTasinan, h, false);
        }
        if (!mA.araKapsulu) sayfaNoktalari(c);
    }

    private void sayfaCiz(Canvas c, List<EvModeli.Oge> l, int sayfaIndex) {
        int k = 0;
        for (EvModeli.Oge o : l) {
            if (o == mTasinan) continue;
            Hal h = mHal.get(o);
            if (h == null || h.gor.value() < 0.01f) continue;
            c.save();
            // wiggle in edit mode: alternating phases
            float dz = mDuzen.value();
            if (dz > 0.01f) {
                ogeYeri(o, h, mR);
                float aci = mTitreme.value() * 0.22f * mA.titreme * dz * (k % 2 == 0 ? 1f : -1f)
                        * (o.widgetMi() ? 0.4f : 1f);
                c.rotate(aci, mR.centerX(), mR.centerY());
            }
            ogeCiz(c, o, h, true);
            c.restore();
            k++;
        }
    }

    private void ogeCiz(Canvas c, EvModeli.Oge o, Hal h, boolean sayfada) {
        ogeYeri(o, h, mR);
        float a = Math.max(0f, Math.min(1f, h.gor.value()));
        if (o.gercekWidget()) {
            // the live widget view draws itself (gercekWidgetlar); nothing on the page layer
            return;
        } else if (o.widgetMi()) {
            boolean m3 = mA.m3Widget;
            if (o.sekil == null) o.sekil = mA.widgetSekli;
            M3Sekil.Tur eski = o.sekil;
            if (m3 && mA.widgetSekli != M3Sekil.Tur.KARE) o.sekil = mA.widgetSekli;
            float olc = u * (mR.width() / ((o.en - 1) * mHucreW + mIkon));
            if (o.yiginMi() && h.yigin != null) yiginCiz(c, o, h, new RectF(mR), m3, olc, a);
            else mW.ciz(c, o, new RectF(mR), m3, olc, a);
            o.sekil = eski;
        } else if (o.klasorMu()) {
            // nine minis inside the folder's glass (the glass itself is the folder's surface)
            float m = mR.width() * 0.2f;
            float ic = (mR.width() - 2 * m) / 3f;
            for (int i = 0; i < Math.min(9, o.klasor.size()); i++) {
                ParcaUygulamaSimgesi s = simge(o.klasor.get(i));
                float x = mR.left + m * 0.8f + (i % 3) * ic;
                float y = mR.top + m * 0.8f + (i / 3) * ic;
                s.setBounds(Math.round(x + ic * 0.08f), Math.round(y + ic * 0.08f), Math.round(x + ic * 0.92f),
                        Math.round(y + ic * 0.92f));
                s.setAlpha(Math.round(255 * a));
                s.draw(c);
            }
            etiket(c, o.klasorAdi, mR, a);
            klasorRozeti(c, o, mR, a);
        } else {
            if (o.uygulama == mGizliIkon) return;
            ParcaUygulamaSimgesi s = simge(o.uygulama);
            s.setBounds(Math.round(mR.left), Math.round(mR.top), Math.round(mR.right), Math.round(mR.bottom));
            s.setAlpha(Math.round(255 * a));
            s.draw(c);
            if (mTasinan != o) etiket(c, o.uygulama.ad, mR, a);
            rozetCiz(c, o.uygulama.paket(), mR, a);
        }
        // "−" in edit mode
        float dz = mDuzen.value();
        if (dz > 0.05f && mTasinan != o) {
            float bx = mR.left + 2 * u;
            float by = mR.top + 2 * u;
            mP.setColor(0xFF7C7C80);
            mP.setAlpha(Math.round(235 * dz * a));
            c.drawCircle(bx, by, 10.5f * u * dz, mP);
            sembol(c, mEksiS, bx, by, 11 * u * dz, 0xFFFFFFFF, dz * a);
        }
    }

    private void etiket(Canvas c, String ad, RectF r, float a) {
        if (!mA.etiketler || mA.buyukSimge) return;
        ParcaYazi.uygula(mEtiket, ParcaYazi.Stil.ACIKLAMA2, d);
        mEtiket.setTextSize(11.5f * u);
        mEtiket.setColor(0xFFFFFFFF);
        mEtiket.setAlpha(Math.round(255 * a));
        mEtiket.setShadowLayer(3 * u, 0, 0.5f * u, 0x59000000);
        CharSequence s = TextUtils.ellipsize(ad, mEtiket, mHucreW - 4 * u, TextUtils.TruncateAt.END);
        c.drawText(s, 0, s.length(), r.centerX(), r.bottom + 15 * u, mEtiket);
        mEtiket.clearShadowLayer();
    }

    private void bugunCiz(Canvas c) {
        yazi(c, "Bugün", mYan + 8 * u, mUst + 12 * u, 28 * u, 700, 0xFFFFFFFF, 1f, Paint.Align.LEFT);
        for (EvModeli.Oge o : mBugun) {
            Hal h = mHal.get(o);
            ogeYeri(o, h, mR);
            mW.ciz(c, o, new RectF(mR), true, u, 1f);
        }
    }

    private final Paint mSolmaP = new Paint();
    private android.graphics.LinearGradient mSolma;
    private float mSolmaUst = -1f;

    /**
     * Starts content that scrolls up to [ust] and fades out there over 24 dp, instead of a straight clip that cut
     * tiles flat (item 217). Returns the layer to hand to {@link #yumusakKesBitir}.
     */
    private int yumusakKesBasla(Canvas c, float ust) {
        return yumusakKesBasla(c, 0, ust, getWidth());
    }

    /** The same between [sol] and [sag] (the sides stay a plain clip: the sheet's own edges). */
    private int yumusakKesBasla(Canvas c, float sol, float ust, float sag) {
        return c.saveLayer(sol, ust - 24 * u, sag, getHeight(), null);
    }

    private void yumusakKesBitir(Canvas c, int sc, float ust) {
        if (mSolma == null || mSolmaUst != ust) {
            mSolmaUst = ust;
            mSolma = new android.graphics.LinearGradient(0, ust - 24 * u, 0, ust + 4 * u, 0x00000000, 0xFF000000,
                    android.graphics.Shader.TileMode.CLAMP);
            mSolmaP.setShader(mSolma);
            mSolmaP.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN));
        }
        c.drawRect(0, ust - 24 * u, getWidth(), ust + 4 * u, mSolmaP);
        c.restoreToCount(sc);
    }

    private void kitaplikCiz(Canvas c) {
        float w = getWidth();
        // the tiles scroll under the search field
        // the tiles fade out under the search field (15 Dec, item 217: no straight cut across them)
        int sc = yumusakKesBasla(c, 104 * u);
        kitaplikKutulari(c);
        yumusakKesBitir(c, sc, 104 * u);
        mP.setColor(0x33FFFFFF);
        surekli(c, 24 * u, 62 * u, w - 24 * u, 98 * u, 18 * u);
        sembol(c, mAraS, 44 * u, 80 * u, 15 * u, 0xCCFFFFFF, 1f);
        yazi(c, "Uygulama Kitaplığı", 60 * u, 85 * u, 15.5f * u, 400, 0xCCFFFFFF, 1f, Paint.Align.LEFT);
    }

    private void kitaplikKutulari(Canvas c) {
        int k = 0;
        for (Map.Entry<String, List<EvModeli.Uygulama>> e : mM.kategoriler.entrySet()) {
            if (k >= mKitaplikCam.size()) break;
            kitaplikKutusu(k, mR);
            List<EvModeli.Uygulama> l = e.getValue();
            float g = mR.width();
            float p = g * 0.1f;
            float buyuk = (g - 3 * p) / 2f;
            for (int i = 0; i < Math.min(3, l.size()); i++) {
                float x = mR.left + p + (i % 2) * (buyuk + p);
                float y = mR.top + p + (i / 2) * (buyuk + p);
                ParcaUygulamaSimgesi s = simge(l.get(i));
                s.setBounds(Math.round(x), Math.round(y), Math.round(x + buyuk), Math.round(y + buyuk));
                s.setAlpha(255);
                s.draw(c);
                // the App Library's big icons carry their badges too (as Apple's do)
                rozetCiz(c, l.get(i).paket(), new RectF(x, y, x + buyuk, y + buyuk), 1f);
            }
            // the fourth quadrant: four minis (or the third app when only three)
            float x0 = mR.left + p + buyuk + p;
            float y0 = mR.top + p + buyuk + p;
            float mini = (buyuk - p * 0.5f) / 2f;
            for (int i = 3; i < Math.min(7, l.size()); i++) {
                int j = i - 3;
                float x = x0 + (j % 2) * (mini + p * 0.5f);
                float y = y0 + (j / 2) * (mini + p * 0.5f);
                ParcaUygulamaSimgesi s = simge(l.get(i));
                s.setBounds(Math.round(x), Math.round(y), Math.round(x + mini), Math.round(y + mini));
                s.draw(c);
            }
            yazi(c, e.getKey(), mR.centerX(), mR.bottom + 20 * u, 13 * u, 600, 0xFFFFFFFF, 1f, Paint.Align.CENTER);
            k++;
        }
    }

    private void sayfaNoktalari(Canvas c) {
        int n = sayfaSayisi();
        float cx = getWidth() / 2f;
        float y = mDokR.top - 14 * u;
        float ar = 14 * u;
        for (int i = 0; i < n; i++) {
            float x = cx + (i - (n - 1) / 2f) * ar;
            float akt = 1f - Math.min(1f, Math.abs(mSayfa.value() - i));
            mP.setColor(0xFFFFFFFF);
            mP.setAlpha(Math.round(255 * (0.35f + 0.65f * akt)));
            if (bugunMu(i) || kitaplikMi(i)) {
                sembol(c, bugunMu(i) ? ParcaSembol.of(ParcaSembol.YILDIZ) : ParcaSembol.of(ParcaSembol.IZGARA), x, y,
                        8 * u, 0xFFFFFFFF, 0.35f + 0.65f * akt);
            } else {
                c.drawCircle(x, y, 3.6f * u, mP);
            }
        }
    }

    private void dokCiz(Canvas c) {
        if (mM == null) return;
        float ikon = 62 * u;
        float bos = (mDokR.width() - 4 * ikon) / 5f;
        float inis = (1f - mDokGor) * 140 * u;
        for (int i = 0; i < mM.dok.size() && mDokGor > 0.02f; i++) {
            float x = mDokR.left + bos + i * (ikon + bos);
            if (mM.dok.get(i) == mGizliIkon) continue;
            ParcaUygulamaSimgesi s = simge(mM.dok.get(i));
            float b = mDokunulanDok == mM.dok.get(i) && !mKaydi ? mA.basmaOlcek + (1 - mA.basmaOlcek) * 0.4f : 1f;
            float cx = x + ikon / 2f;
            float cy = mDokR.centerY() + inis;
            s.setBounds(Math.round(cx - ikon / 2f * b), Math.round(cy - ikon / 2f * b), Math.round(cx + ikon / 2f * b),
                    Math.round(cy + ikon / 2f * b));
            s.setAlpha(Math.round(255 * mDokGor));
            s.draw(c);
            s.setAlpha(255);
            mRozetR.set(s.getBounds());
            RectF dokIkon = new RectF(mRozetR);
            rozetCiz(c, mM.dok.get(i).paket(), dokIkon, mDokGor);
        }
        if (mAraCam.getVisibility() == VISIBLE) {
            RectF a = mAraCam.sekil();
            float aa = mAraCam.getAlpha();
            sembol(c, mAraS, a.left + 20 * u, a.centerY(), 13 * u, 0xFFFFFFFF, aa);
            yazi(c, "Ara", a.left + 32 * u, a.centerY() + 4.6f * u, 13 * u, 600, 0xFFFFFFFF, aa, Paint.Align.LEFT);
        }
    }

    private void karartCiz(Canvas c) {
        float k = Math.max(mKlasor.value(), Math.max(mArama.value(), mSheet.value() * 0.8f));
        if (k < 0.005f) return;
        // the home darkens behind a folder, the search or a sheet (no blur: the glass panels carry it)
        c.drawColor(((int) (120 * Math.min(1f, k)) << 24));
    }

    private void klasorCiz(Canvas c) {
        if (mAcikKlasor == null) return;
        float kl = mKlasor.value();
        if (kl < 0.01f) return;
        RectF r = mKlasorCam.sekil();
        float a = Math.max(0f, Math.min(1f, (kl - 0.25f) / 0.6f));
        yazi(c, mAcikKlasor.klasorAdi, getWidth() / 2f, r.top - 26 * u, 30 * u, 700, 0xFFFFFFFF, a,
                Paint.Align.CENTER);
        List<EvModeli.Uygulama> l = mAcikKlasor.klasor;
        float hw = (r.width() - 24 * u) / 3f;
        for (int i = 0; i < l.size(); i++) {
            float cx = r.left + 12 * u + (i % 3) * hw + hw / 2f;
            float cy = r.top + 24 * u + (i / 3) * 96 * u + 31 * u;
            float s = 62 * u * (0.6f + 0.4f * kl);
            ParcaUygulamaSimgesi p = simge(l.get(i));
            p.setBounds(Math.round(cx - s / 2f), Math.round(cy - s / 2f), Math.round(cx + s / 2f),
                    Math.round(cy + s / 2f));
            p.setAlpha(Math.round(255 * a));
            p.draw(c);
            mR.set(cx - s / 2f, cy - s / 2f, cx + s / 2f, cy + s / 2f);
            etiket(c, l.get(i).ad, mR, a);
            rozetCiz(c, l.get(i).paket(), new RectF(mR), a);
        }
    }

    /** The field: white text on the glass, the keyboard's search key closes the keyboard, nothing square. */
    private android.widget.EditText aramaAlaniKur(Context c) {
        android.widget.EditText e = new android.widget.EditText(c);
        e.setBackground(null);
        e.setPadding(0, 0, 0, 0);
        e.setSingleLine(true);
        e.setHint("Ara");
        e.setHintTextColor(0x99FFFFFF);
        e.setTextColor(0xFFFFFFFF);
        e.setTypeface(ParcaYazi.yuz(400));
        e.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 17 * d);
        e.setGravity(Gravity.CENTER_VERTICAL);
        e.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        e.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setVisibility(INVISIBLE);
        e.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int n) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int n) {
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
                mAramaMotoru.yaz(s.toString());
            }
        });
        e.setOnEditorActionListener((v, eylem, olay) -> {
            // Enter opens the first result, like Spotlight
            if (!mAramaSonuc.isEmpty()) {
                aramaSonucuAc(mAramaSonuc.get(0), null);
            } else {
                klavye(false);
            }
            return true;
        });
        return e;
    }

    /** The search spring moved: once open the field takes the keyboard; once closed it is emptied. */
    private void aramaDurumu(float v, boolean durdu) {
        if (mAramaAlani == null || mOnizleme) return;
        if (v > 0.98f && durdu && !mAramaAcik) {
            mAramaAcik = true;
            mAramaAlani.setVisibility(VISIBLE);
            mAramaAlani.requestFocus();
            klavye(true);
            mAramaMotoru.yaz(mAramaAlani.getText().toString());
        } else if (v < 0.5f && mAramaAcik) {
            mAramaAcik = false;
            klavye(false);
            mAramaAlani.setText("");
            mAramaAlani.setVisibility(INVISIBLE);
            mAramaSonuc = new ArrayList<>();
        }
    }

    private void klavye(boolean goster) {
        android.view.inputmethod.InputMethodManager imm = getContext().getSystemService(
                android.view.inputmethod.InputMethodManager.class);
        if (imm == null) return;
        if (goster) {
            mAramaAlani.post(() -> imm.showSoftInput(mAramaAlani, 0));
        } else {
            imm.hideSoftInputFromWindow(mAramaAlani.getWindowToken(), 0);
            mAramaAlani.clearFocus();
        }
    }

    private void aramaCiz(Canvas c) {
        float ar = mArama.value();
        if (ar < 0.01f) return;
        RectF r = mAramaCam.sekil();
        float a = Math.min(1f, ar * 1.3f);
        mAramaBolge.clear();
        sembol(c, mAraS, r.left + 24 * u, r.centerY(), 17 * u, 0xCCFFFFFF, a);
        boolean alanVar = mAramaAlani != null && mAramaAlani.getVisibility() == VISIBLE;
        if (!alanVar) {
            yazi(c, "Ara", r.left + 44 * u, r.centerY() + 5.5f * u, 17 * u, 400, 0x99FFFFFF, a, Paint.Align.LEFT);
        }
        float sol = 26 * u;
        float sag = getWidth() - 26 * u;
        float y = r.bottom + 34 * u;
        String q = mAramaMotoru.sorgu().trim();
        if (q.isEmpty() || mOnizleme) {
            // suggestions of this hour, from what the user really opens (the dock fills in at first)
            yazi(c, "Önerilen", sol, y, 15 * u, 700, 0xFFFFFFFF, a, Paint.Align.LEFT);
            List<EvModeli.Uygulama> one = mAramaMotoru.oneriler(4, mM.dok.isEmpty() ? mM.hepsi : mM.dok);
            float ikon = 58 * u;
            float bos = (getWidth() - 4 * ikon) / 5f;
            for (int i = 0; i < one.size(); i++) {
                float x = bos + i * (ikon + bos);
                ParcaUygulamaSimgesi s = simge(one.get(i));
                s.setBounds(Math.round(x), Math.round(y + 14 * u), Math.round(x + ikon), Math.round(y + 14 * u + ikon));
                s.setAlpha(Math.round(255 * a));
                s.draw(c);
                mR.set(x, y + 14 * u, x + ikon, y + 14 * u + ikon);
                etiket(c, one.get(i).ad, mR, a);
                EvArama.Sonuc sn = new EvArama.Sonuc(EvArama.Tur.UYGULAMA);
                sn.uygulama = one.get(i);
                mAramaBolge.add(new Object[] {new RectF(x - bos / 2f, y, x + ikon + bos / 2f, y + 14 * u + ikon + 22 * u),
                        sn, null});
            }
            y += 128 * u;
            yazi(c, "Uygulama, kişi, ayar, hesap ya da birim yaz", sol, y, 13.5f * u, 500, 0x80FFFFFF, a,
                    Paint.Align.LEFT);
            return;
        }
        // the results, in sections
        EvArama.Tur bolum = null;
        List<EvModeli.Uygulama> uygulamaSatiri = new ArrayList<>();
        for (EvArama.Sonuc sn : mAramaSonuc) {
            if (sn.tur == EvArama.Tur.UYGULAMA) uygulamaSatiri.add(sn.uygulama);
        }
        for (int i = 0; i < mAramaSonuc.size() && y < getHeight(); i++) {
            EvArama.Sonuc sn = mAramaSonuc.get(i);
            if (sn.tur != bolum) {
                bolum = sn.tur;
                if (bolum != EvArama.Tur.HESAP && bolum != EvArama.Tur.WEB) {
                    yazi(c, bolum.baslik, sol, y, 15 * u, 700, 0xFFFFFFFF, a, Paint.Align.LEFT);
                    y += 12 * u;
                }
                if (bolum == EvArama.Tur.UYGULAMA) {
                    // apps as icons, up to two rows of four
                    float ikon = 58 * u;
                    float bos = (getWidth() - 4 * ikon) / 5f;
                    for (int k = 0; k < Math.min(8, uygulamaSatiri.size()); k++) {
                        float x = bos + (k % 4) * (ikon + bos);
                        float iy = y + 4 * u + (k / 4) * (ikon + 34 * u);
                        EvModeli.Uygulama app = uygulamaSatiri.get(k);
                        ParcaUygulamaSimgesi s = simge(app);
                        s.setBounds(Math.round(x), Math.round(iy), Math.round(x + ikon), Math.round(iy + ikon));
                        s.setAlpha(Math.round(255 * a));
                        s.draw(c);
                        mR.set(x, iy, x + ikon, iy + ikon);
                        etiket(c, app.ad, mR, a);
                        EvArama.Sonuc as = new EvArama.Sonuc(EvArama.Tur.UYGULAMA);
                        as.uygulama = app;
                        mAramaBolge.add(new Object[] {new RectF(x - bos / 2f, iy - 4 * u, x + ikon + bos / 2f,
                                iy + ikon + 24 * u), as, null});
                    }
                    int satir = (Math.min(8, uygulamaSatiri.size()) + 3) / 4;
                    y += 4 * u + satir * (ikon + 34 * u) + 14 * u;
                }
            }
            if (sn.tur == EvArama.Tur.UYGULAMA) continue;
            y = aramaSatiri(c, sn, sol, sag, y, a);
        }
        if (!mAramaMotoru.kisiIzni() && q.length() >= 2 && y + 40 * u < getHeight()) {
            yazi(c, "Kişilerde de aramak için dokun", sol, y + 18 * u, 13.5f * u, 600, 0xFF0A84FF, a,
                    Paint.Align.LEFT);
            EvArama.Sonuc iz = new EvArama.Sonuc(EvArama.Tur.KISI);
            iz.baslik = null;
            mAramaBolge.add(new Object[] {new RectF(sol, y, sag, y + 30 * u), iz, "izin"});
        }
    }

    /** One result row on a glass-light capsule card; returns the y under it. */
    private float aramaSatiri(Canvas c, EvArama.Sonuc sn, float sol, float sag, float y, float a) {
        float h = sn.tur == EvArama.Tur.HESAP ? 76 * u : 56 * u;
        mR.set(sol - 10 * u, y, sag + 10 * u, y + h);
        mYol.reset();
        LoxySquircle.addRect(mYol, mR, 18 * u, LoxySquircle.N_CARD);
        mP.setColor(0xFFFFFFFF);
        mP.setAlpha(Math.round(26 * a));
        c.drawPath(mYol, mP);
        mP.setAlpha(255);
        float cy = mR.centerY();
        switch (sn.tur) {
            case HESAP:
                yazi(c, sn.alt, sol + 4 * u, y + 26 * u, 14 * u, 500, 0x99FFFFFF, a, Paint.Align.LEFT);
                yazi(c, sn.baslik, sol + 4 * u, y + 58 * u, 28 * u, 600, 0xFFFFFFFF, a, Paint.Align.LEFT);
                yazi(c, "Kopyala", sag, y + 58 * u, 14 * u, 600, 0xFF0A84FF, a, Paint.Align.RIGHT);
                break;
            case KISI: {
                float r = 18 * u;
                float cx = sol + r;
                mP.setShader(new android.graphics.LinearGradient(cx, cy - r, cx, cy + r, sn.renk,
                        LoxyColors.mix(sn.renk, 0xFF000000, 0.35f), android.graphics.Shader.TileMode.CLAMP));
                mP.setAlpha(Math.round(255 * a));
                c.drawCircle(cx, cy, r, mP);
                mP.setShader(null);
                yazi(c, sn.harfler, cx, cy + 5.5f * u, 15 * u, 700, 0xFFFFFFFF, a, Paint.Align.CENTER);
                yazi(c, sn.baslik, sol + 48 * u, sn.alt == null ? cy + 5.5f * u : cy - 2 * u, 16 * u, 600, 0xFFFFFFFF,
                        a, Paint.Align.LEFT);
                if (sn.alt != null) {
                    yazi(c, sn.alt, sol + 48 * u, cy + 16 * u, 13 * u, 500, 0x99FFFFFF, a, Paint.Align.LEFT);
                }
                if (sn.ikinci != null) {
                    float bx = sag - 16 * u;
                    mP.setColor(0xFF30D158);
                    mP.setAlpha(Math.round(255 * a));
                    c.drawCircle(bx, cy, 16 * u, mP);
                    sembol(c, mTelefonS, bx, cy, 16 * u, 0xFFFFFFFF, a);
                    mAramaBolge.add(new Object[] {new RectF(bx - 26 * u, y, sag + 10 * u, y + h), sn, "ara"});
                }
                break;
            }
            case AYAR:
            case TAKVIM: {
                float r = 15 * u;
                float cx = sol + r;
                mP.setColor(sn.renk);
                mP.setAlpha(Math.round(255 * a));
                c.drawCircle(cx, cy, r, mP);
                if (sn.ayar != null) {
                    ParcaSembol s = mAramaSembol.get(sn.ayar.sembol);
                    if (s == null) {
                        s = ParcaSembol.of(sn.ayar.sembol, ParcaSembol.Agirlik.YARI_KALIN);
                        mAramaSembol.put(sn.ayar.sembol, s);
                    }
                    sembol(c, s, cx, cy, 17 * u, 0xFFFFFFFF, a);
                } else {
                    sembol(c, mTakvimS, cx, cy, 16 * u, 0xFFFFFFFF, a);
                }
                yazi(c, sn.baslik, sol + 44 * u, cy - 2 * u, 16 * u, 600, 0xFFFFFFFF, a, Paint.Align.LEFT);
                yazi(c, sn.alt, sol + 44 * u, cy + 16 * u, 13 * u, 500, 0x99FFFFFF, a, Paint.Align.LEFT);
                sembol(c, mSagOk, sag - 4 * u, cy, 11 * u, 0x66FFFFFF, a);
                break;
            }
            case WEB:
                sembol(c, mDunyaS, sol + 15 * u, cy, 20 * u, 0xFF0A84FF, a);
                yazi(c, sn.baslik, sol + 44 * u, cy + 5.5f * u, 16 * u, 600, 0xFFFFFFFF, a, Paint.Align.LEFT);
                break;
            default:
                break;
        }
        mAramaBolge.add(new Object[] {new RectF(mR), sn, null});
        return y + h + 10 * u;
    }

    private final java.util.Map<Integer, ParcaSembol> mAramaSembol = new java.util.HashMap<>();
    private final ParcaSembol mTelefonS = ParcaSembol.of(ParcaSembol.TELEFON, ParcaSembol.Agirlik.YARI_KALIN);
    private final ParcaSembol mTakvimS = ParcaSembol.of(ParcaSembol.TAKVIM, ParcaSembol.Agirlik.YARI_KALIN);
    private final ParcaSembol mDunyaS = ParcaSembol.of(ParcaSembol.DUNYA, ParcaSembol.Agirlik.YARI_KALIN);

    /** A tap while the search is open: a result (true), or outside them (false: the search closes). */
    private boolean aramaDokun(float x, float y) {
        if (mAramaCam.sekil().contains(x, y)) {
            if (mAramaAlani != null && mAramaAcik) {
                mAramaAlani.requestFocus();
                klavye(true);
            }
            return true;
        }
        // later rows were drawn later: the most specific region (a call button) is found first
        for (int i = mAramaBolge.size() - 1; i >= 0; i--) {
            Object[] b = mAramaBolge.get(i);
            if (!((RectF) b[0]).contains(x, y)) continue;
            EvArama.Sonuc sn = (EvArama.Sonuc) b[1];
            String ne = (String) b[2];
            if ("izin".equals(ne)) {
                if (getContext() instanceof android.app.Activity) {
                    ((android.app.Activity) getContext()).requestPermissions(
                            new String[] {android.Manifest.permission.READ_CONTACTS}, IZIN_ISTEGI);
                }
                return true;
            }
            aramaSonucuAc(sn, ne);
            return true;
        }
        // an empty spot under the results with the keyboard up: the keyboard goes first
        android.view.inputmethod.InputMethodManager imm = getContext().getSystemService(
                android.view.inputmethod.InputMethodManager.class);
        if (imm != null && mAramaAlani != null && mAramaAlani.hasFocus()) {
            klavye(false);
            return true;
        }
        return false;
    }

    private void aramaSonucuAc(EvArama.Sonuc sn, String ne) {
        LoxyHaptics.tick(this);
        switch (sn.tur) {
            case UYGULAMA: {
                klavye(false);
                RectF k = new RectF(getWidth() / 2f - 30 * u, getHeight() / 3f, getWidth() / 2f + 30 * u,
                        getHeight() / 3f + 60 * u);
                uygulamaAc(sn.uygulama, k);
                mArama.animateTo(0f);
                return;
            }
            case HESAP: {
                android.content.ClipboardManager cb = getContext().getSystemService(
                        android.content.ClipboardManager.class);
                if (cb != null) cb.setPrimaryClip(android.content.ClipData.newPlainText("Hesap", sn.hesap.deger));
                return;
            }
            default: {
                Intent i = "ara".equals(ne) && sn.ikinci != null ? sn.ikinci : sn.niyet;
                if (i == null) return;
                try {
                    klavye(false);
                    getContext().startActivity(i);
                    mArama.animateTo(0f);
                } catch (android.content.ActivityNotFoundException | SecurityException e) {
                    LoxyHaptics.reject(this);
                }
            }
        }
    }

    private void duzenCiz(Canvas c) {
        float dz = mDuzen.value();
        if (dz < 0.02f) return;
        RectF l = mDuzenleCam.sekil();
        RectF r = mBittiCam.sekil();
        yazi(c, "Düzenle", l.centerX(), l.centerY() + 4.8f * u, 14 * u, 600, 0xFFFFFFFF, dz, Paint.Align.CENTER);
        yazi(c, "Bitti", r.centerX(), r.centerY() + 4.8f * u, 14 * u, 700, 0xFFFFFFFF, dz, Paint.Align.CENTER);
    }

    // ------------------------------------------------------------------ sheets (widget gallery, customise)
    // Note 60 (9 Dec, "Çin malı ana ekrana benziyor"): the sheets are pictures, not rows of text pills. The
    // customise sheet shows each choice as it will look (a real app's icon in every look, the grid small and
    // large, a glass and a shaped widget) and a glass lens springs to the chosen one; the widget gallery has a
    // search field, two large featured widgets and the widget sources as a list.

    private static final int SHEET_WIDGET = 1;
    private static final int SHEET_OZEL = 2;
    private final Map<ParcaUygulamaSimgesi.Stil, ParcaUygulamaSimgesi> mStilSimge = new HashMap<>();
    private final ParcaSembol mSagOk = ParcaSembol.of(ParcaSembol.SAG, ParcaSembol.Agirlik.YARI_KALIN);
    private final ParcaSembol mGeriOk = ParcaSembol.of(ParcaSembol.GERI, ParcaSembol.Agirlik.YARI_KALIN);

    /** Section tops of the customise sheet, from the sheet's top. */
    private float ozelBolum(int i) {
        return (i == 0 ? 74 : i == 1 ? 204 : 328) * u;
    }

    private float karoEn(RectF r) {
        return (r.width() - 40 * u - 3 * 10 * u) / 4f;
    }

    /** Tile [i] (0..3) of section [b] of the customise sheet. */
    private void karo(RectF r, int b, float i, RectF out) {
        float en = karoEn(r);
        float x = r.left + 20 * u + i * (en + 10 * u);
        float y = r.top + ozelBolum(b) + 12 * u;
        out.set(x, y, x + en, y + (b == 0 ? 96 : 88) * u);
    }

    /** Positions the glass lenses of the customise sheet over the chosen tiles. */
    private void secimYerlestir() {
        boolean gor = mSheetTur == SHEET_OZEL && mSheet.value() > 0.02f;
        RectF r = mSheetCam.sekil();
        int[] hedef = {mA.simgeStili.ordinal(), mA.buyukSimge ? 1 : 0, mA.m3Widget ? 3 : 2};
        if (gor && !mSecimHazir) {
            mSecimHazir = true;
            for (int k = 0; k < 3; k++) mSecimT[k].snapTo(hedef[k]);
        }
        if (!gor) mSecimHazir = false;
        for (int k = 0; k < 3; k++) {
            ParcaCamYuzey y = mSecimCam[k];
            y.setVisibility(gor ? VISIBLE : INVISIBLE);
            if (!gor) continue;
            karo(r, k == 0 ? 0 : 1, mSecimT[k].value(), mR2);
            y.setSekil(new RectF(mR2), 22 * u);
            y.setAlpha(Math.min(1f, mSheet.value() * 1.4f));
        }
    }

    private ParcaUygulamaSimgesi stilSimgesi(ParcaUygulamaSimgesi.Stil st) {
        ParcaUygulamaSimgesi s = mStilSimge.get(st);
        if (s == null && !mM.dok.isEmpty()) {
            EvModeli.Uygulama a = mM.bul("messaging") != null ? mM.bul("messaging") : mM.dok.get(0);
            android.graphics.drawable.Drawable dr = a.ikon.getConstantState() != null
                    ? a.ikon.getConstantState().newDrawable().mutate() : a.ikon;
            s = new ParcaUygulamaSimgesi(dr);
            s.setStil(st).setKoyu(true);
            mStilSimge.put(st, s);
        }
        return s;
    }

    private void sheetCiz(Canvas c) {
        float sh = mSheet.value();
        if (sh < 0.01f) return;
        RectF r = mSheetCam.sekil();
        float a = Math.min(1f, sh * 1.3f);
        mP.setColor(0xFFFFFFFF);
        mP.setAlpha(Math.round(90 * a));
        LoxySquircle.draw(c, r.centerX() - 18 * u, r.top + 8 * u, r.centerX() + 18 * u, r.top + 13 * u, 3 * u, mP);
        mP.setAlpha(255);
        if (mSheetTur == SHEET_WIDGET) widgetGalerisi(c, r, a);
        else ozellestir(c, r, a);
    }

    private void ozellestir(Canvas c, RectF r, float a) {
        yazi(c, "Özelleştir", r.centerX(), r.top + 46 * u, 17 * u, 600, 0xFFFFFFFF, a, Paint.Align.CENTER);
        // 1 · the look of the icons: the same real app in each look
        yazi(c, "Simge görünümü", r.left + 24 * u, r.top + ozelBolum(0), 13 * u, 500, 0x99FFFFFF, a,
                Paint.Align.LEFT);
        ParcaUygulamaSimgesi.Stil[] st = ParcaUygulamaSimgesi.Stil.values();
        for (int i = 0; i < st.length; i++) {
            karo(r, 0, i, mR);
            ParcaUygulamaSimgesi s = stilSimgesi(st[i]);
            float ik = 52 * u;
            if (s != null) {
                s.setBounds(Math.round(mR.centerX() - ik / 2f), Math.round(mR.top + 12 * u),
                        Math.round(mR.centerX() + ik / 2f), Math.round(mR.top + 12 * u + ik));
                s.setAlpha(Math.round(255 * a));
                s.draw(c);
                s.setAlpha(255);
            }
            boolean sec = mA.simgeStili == st[i];
            yazi(c, st[i].ad, mR.centerX(), mR.bottom - 12 * u, 12.5f * u, sec ? 600 : 500,
                    sec ? 0xFFFFFFFF : 0xB3FFFFFF, a, Paint.Align.CENTER);
        }
        // 2 · size (left pair) and widget look (right pair)
        yazi(c, "Simge boyu", r.left + 24 * u, r.top + ozelBolum(1), 13 * u, 500, 0x99FFFFFF, a, Paint.Align.LEFT);
        karo(r, 1, 2, mR);
        yazi(c, "Widget'lar", mR.left + 4 * u, r.top + ozelBolum(1), 13 * u, 500, 0x99FFFFFF, a, Paint.Align.LEFT);
        String[] ad = {"Küçük", "Büyük", "Cam", "Şekilli"};
        boolean[] sec = {!mA.buyukSimge, mA.buyukSimge, !mA.m3Widget, mA.m3Widget};
        for (int i = 0; i < 4; i++) {
            karo(r, 1, i, mR);
            float cx = mR.centerX();
            float cy = mR.top + 34 * u;
            mP.setColor(0xFFFFFFFF);
            switch (i) {
                case 0: // a small grid with labels
                    for (int k = 0; k < 9; k++) {
                        float x = cx - 21 * u + (k % 3) * 15 * u;
                        float y = cy - 20 * u + (k / 3) * 15 * u;
                        mP.setAlpha(Math.round(220 * a));
                        surekli(c, x - 5 * u, y - 5 * u, x + 5 * u, y + 5 * u, 2.4f * u);
                        mP.setAlpha(Math.round(110 * a));
                        LoxySquircle.draw(c, x - 4 * u, y + 6.5f * u, x + 4 * u, y + 7.8f * u, 0.6f * u, mP);
                    }
                    break;
                case 1: // a large grid, no labels
                    for (int k = 0; k < 4; k++) {
                        float x = cx - 11 * u + (k % 2) * 22 * u;
                        float y = cy - 11 * u + (k / 2) * 22 * u;
                        mP.setAlpha(Math.round(220 * a));
                        surekli(c, x - 9 * u, y - 9 * u, x + 9 * u, y + 9 * u, 4.2f * u);
                    }
                    break;
                case 2: { // a glass widget: clear, a fine light rim from the top left
                    mR2.set(cx - 22 * u, cy - 22 * u, cx + 22 * u, cy + 22 * u);
                    mYol.reset();
                    LoxySquircle.addRect(mYol, mR2, 11 * u, LoxySquircle.N_CARD);
                    mP.setAlpha(Math.round(40 * a));
                    c.drawPath(mYol, mP);
                    Paint kenar = new Paint(Paint.ANTI_ALIAS_FLAG);
                    kenar.setStyle(Paint.Style.STROKE);
                    kenar.setStrokeWidth(1.2f * u);
                    kenar.setShader(new android.graphics.LinearGradient(mR2.left, mR2.top, mR2.right, mR2.bottom,
                            0xCCFFFFFF, 0x1AFFFFFF, android.graphics.Shader.TileMode.CLAMP));
                    kenar.setAlpha(Math.round(255 * a));
                    c.drawPath(mYol, kenar);
                    break;
                }
                default: { // a shaped widget (M3 cookie)
                    mR2.set(cx - 23 * u, cy - 23 * u, cx + 23 * u, cy + 23 * u);
                    mP.setColor(0xFFE9DDFF);
                    mP.setAlpha(Math.round(255 * a));
                    c.drawPath(M3Sekil.yol(M3Sekil.Tur.KURABIYE_9, mR2), mP);
                    break;
                }
            }
            mP.setAlpha(255);
            yazi(c, ad[i], cx, mR.bottom - 12 * u, 12.5f * u, sec[i] ? 600 : 500, sec[i] ? 0xFFFFFFFF : 0xB3FFFFFF, a,
                    Paint.Align.CENTER);
        }
        // 3 · motion: two rows in one rounded group; a tap moves to the next style
        float y2 = r.top + ozelBolum(2);
        yazi(c, "Hareket", r.left + 24 * u, y2, 13 * u, 500, 0x99FFFFFF, a, Paint.Align.LEFT);
        mR.set(r.left + 20 * u, y2 + 12 * u, r.right - 20 * u, y2 + 12 * u + 96 * u);
        mYol.reset();
        LoxySquircle.addRect(mYol, mR, 22 * u, LoxySquircle.N_CARD);
        mP.setColor(0xFFFFFFFF);
        mP.setAlpha(Math.round(26 * a));
        c.drawPath(mYol, mP);
        mP.setAlpha(255);
        String[][] sat = {{"Sayfa geçişi", mA.sayfaGecisi.ad}, {"Uygulama açılışı", acilisKisa()}};
        for (int i = 0; i < 2; i++) {
            float sy = mR.top + 24 * u + i * 48 * u + 4 * u;
            yazi(c, sat[i][0], mR.left + 18 * u, sy + 5 * u, 15.5f * u, 400, 0xFFFFFFFF, a, Paint.Align.LEFT);
            yazi(c, sat[i][1], mR.right - 34 * u, sy + 5 * u, 15.5f * u, 400, 0x99FFFFFF, a, Paint.Align.RIGHT);
            sembol(c, mSagOk, mR.right - 20 * u, sy, 11 * u, 0x66FFFFFF, a);
        }
    }

    private String acilisKisa() {
        switch (mA.acilis) {
            case YAYLI:
                return "Yaylı";
            case CAM:
                return "Cam";
            case DERINLIK:
                return "Derinlik";
            default:
                return "iOS";
        }
    }

    private static final EvModeli.WidgetTur[] LISTE = {EvModeli.WidgetTur.TAKVIM, EvModeli.WidgetTur.PIL,
            EvModeli.WidgetTur.MUZIK, EvModeli.WidgetTur.FOTO};
    private static final String[][] KAYNAK = {{"calendar", "Takvim"}, {"settings", "Piller"},
            {"music", "Müzik"}, {"photos", "Fotoğraflar"}};

    private void widgetGalerisi(Canvas c, RectF r, float a) {
        if (mEvi != null) {
            gercekGaleri(c, r, a);
            return;
        }
        // the search field
        mR.set(r.left + 20 * u, r.top + 30 * u, r.right - 20 * u, r.top + 66 * u);
        mP.setColor(0xFFFFFFFF);
        mP.setAlpha(Math.round(30 * a));
        surekli(c, mR.left, mR.top, mR.right, mR.bottom, 18 * u);
        mP.setAlpha(255);
        sembol(c, mAraS, mR.left + 20 * u, mR.centerY(), 15 * u, 0x99FFFFFF, a);
        yazi(c, "Widget ara", mR.left + 36 * u, mR.centerY() + 5.5f * u, 16 * u, 400, 0x80FFFFFF, a,
                Paint.Align.LEFT);
        // two large featured widgets, in the home's current look
        yazi(c, "Öne çıkanlar", r.left + 24 * u, r.top + 96 * u, 13 * u, 500, 0x99FFFFFF, a, Paint.Align.LEFT);
        float fw = (r.width() - 40 * u - 14 * u) / 2f;
        EvModeli.WidgetTur[] one = {EvModeli.WidgetTur.SAAT, EvModeli.WidgetTur.HAVA};
        for (int i = 0; i < 2; i++) {
            float x = r.left + 20 * u + i * (fw + 14 * u);
            mR.set(x, r.top + 108 * u, x + fw, r.top + 108 * u + fw);
            EvModeli.Oge o = new EvModeli.Oge();
            o.widget = one[i];
            o.sekil = mA.m3Widget ? (i == 0 ? M3Sekil.Tur.KURABIYE_9 : M3Sekil.Tur.GUNESLI) : M3Sekil.Tur.KARE;
            if (!mA.m3Widget) {
                mYol.reset();
                LoxySquircle.addRect(mYol, mR, fw * 0.2f, LoxySquircle.N_CARD);
                mP.setColor(0xFFFFFFFF);
                mP.setAlpha(Math.round(30 * a));
                c.drawPath(mYol, mP);
                mP.setAlpha(255);
            }
            mW.ciz(c, o, new RectF(mR), mA.m3Widget, u, a);
            yazi(c, one[i].ad, mR.centerX(), mR.bottom + 20 * u, 13.5f * u, 600, 0xFFFFFFFF, a, Paint.Align.CENTER);
        }
        // the widget sources, as a list
        float y = r.top + 108 * u + fw + 40 * u;
        for (int i = 0; i < LISTE.length && y + 44 * u < getHeight(); i++) {
            EvModeli.Uygulama app = mM.bul(KAYNAK[i][0]);
            float ik = 32 * u;
            float cy = y + 22 * u;
            if (app != null) {
                ParcaUygulamaSimgesi s = simge(app);
                s.setBounds(Math.round(r.left + 24 * u), Math.round(cy - ik / 2f), Math.round(r.left + 24 * u + ik),
                        Math.round(cy + ik / 2f));
                s.setAlpha(Math.round(255 * a));
                s.draw(c);
                s.setAlpha(255);
            } else {
                mP.setColor(0xFF3A3A3C);
                surekli(c, r.left + 24 * u, cy - ik / 2f, r.left + 24 * u + ik, cy + ik / 2f,
                        ik * com.loxy.parca.ParcaUygulamaSimgesi.KOSE);
            }
            yazi(c, KAYNAK[i][1], r.left + 70 * u, cy + 5.5f * u, 16 * u, 400, 0xFFFFFFFF, a, Paint.Align.LEFT);
            sembol(c, mSagOk, r.right - 30 * u, cy, 11 * u, 0x66FFFFFF, a);
            y += 48 * u;
        }
    }

    /** A tap on a sheet: which choice. */
    private boolean sheetDokun(float x, float y) {
        RectF r = mSheetCam.sekil();
        if (!r.contains(x, y)) return false;
        if (mSheetTur == SHEET_WIDGET && mEvi != null) {
            gercekGaleriDokun(r, x, y);
            return true;
        }
        if (mSheetTur == SHEET_WIDGET) {
            float fw = (r.width() - 40 * u - 14 * u) / 2f;
            float ft = r.top + 108 * u;
            if (y >= ft && y <= ft + fw) {
                widgetEkle(x < r.centerX() ? EvModeli.WidgetTur.SAAT : EvModeli.WidgetTur.HAVA);
                return true;
            }
            float ly = ft + fw + 40 * u;
            int i = (int) ((y - ly) / (48 * u));
            if (y >= ly && i >= 0 && i < LISTE.length) widgetEkle(LISTE[i]);
            return true;
        }
        for (int b = 0; b < 2; b++) {
            for (int i = 0; i < 4; i++) {
                karo(r, b, i, mR);
                if (!mR.contains(x, y)) continue;
                if (b == 0) {
                    mA.simgeStili = ParcaUygulamaSimgesi.Stil.values()[i];
                    mSecimT[0].animateTo(i);
                } else if (i < 2) {
                    mA.buyukSimge = i == 1;
                    mSecimT[1].animateTo(i);
                } else {
                    mA.m3Widget = i == 3;
                    mSecimT[2].animateTo(i);
                }
                secildi();
                return true;
            }
        }
        float y2 = r.top + ozelBolum(2) + 12 * u;
        if (y >= y2 && y < y2 + 48 * u) {
            EvAyarlari.SayfaGecisi[] g = EvAyarlari.SayfaGecisi.values();
            mA.sayfaGecisi = g[(mA.sayfaGecisi.ordinal() + 1) % g.length];
            secildi();
        } else if (y >= y2 + 48 * u && y < y2 + 96 * u) {
            EvAyarlari.Acilis[] g = EvAyarlari.Acilis.values();
            mA.acilis = g[(mA.acilis.ordinal() + 1) % g.length];
            secildi();
        }
        return true;
    }

    private void secildi() {
        LoxyHaptics.tick(this);
        mA.yaz(getContext());
        ayarlarDegisti();
    }

    /** Adds a 2×2 widget at the top of the current page; the apps make room (one row pair down). */
    private void widgetEkle(EvModeli.WidgetTur t) {
        int s = evSayfasi(mSayfaHedef);
        if (s < 0) s = 0;
        List<EvModeli.Oge> l = mM.sayfalar.get(s);
        for (EvModeli.Oge o : l) o.satir += 2;
        EvModeli.Oge w = new EvModeli.Oge();
        w.widget = t;
        w.sekil = mA.widgetSekli;
        w.en = 2;
        w.boy = 2;
        l.add(0, w);
        Hal h = new Hal();
        h.x = new LoxySpringValue(0f, mA.yay(), (v, hz, st) -> yerlestir());
        h.y = new LoxySpringValue(0f, mA.yay(), (v, hz, st) -> yerlestir());
        h.bas = new LoxySpringValue(0f, ParcaYay.BASMA, (v, hz, st) -> yerlestir());
        h.gor = new LoxySpringValue(0f, mA.yay(), (v, hz, st) -> yerlestir());
        h.cam = cam(getContext());
        addView(h.cam, 0, new LayoutParams(-1, -1));
        mCamSiniri++;
        mHal.put(w, h);
        hucreYeri(w, mHucre);
        h.x.snapTo(mHucre.left);
        h.y.snapTo(mHucre.top);
        h.gor.animateTo(1f);
        mSheet.animateTo(0f);
        LoxyHaptics.tick(this);
        olcuHesapla(getWidth(), getHeight(), false);
    }

    // ------------------------------------------------------------------ real app widgets (the real launcher)

    /**
     * Gives the home its widget host (the real launcher only; Stüdyo's previews never get one). From then on the
     * widget gallery lists the apps' real widgets and the pages show them live.
     */
    public void setWidgetEvi(EvWidgetEvi e) {
        mEvi = e;
        if (mM != null && e != null) {
            widgetlariKur();
            if (getWidth() > 0) yerlestir();
        }
    }

    /** Puts every saved live widget on its page (a widget whose app is gone drops out) and frees unused ids. */
    private void widgetlariKur() {
        java.util.Set<Integer> var = new java.util.HashSet<>();
        for (List<EvModeli.Oge> l : mM.sayfalar) {
            for (java.util.Iterator<EvModeli.Oge> it = l.iterator(); it.hasNext(); ) {
                EvModeli.Oge o = it.next();
                if (!o.gercekWidget()) continue;
                AppWidgetHostView v = mAw.get(o.uygulamaWidget);
                if (v == null) {
                    v = mEvi.gorunum(o.uygulamaWidget);
                    if (v == null) {
                        it.remove();
                        mHal.remove(o);
                        continue;
                    }
                    widgetGorunumuEkle(o, v);
                }
                var.add(o.uygulamaWidget);
            }
        }
        for (Integer id : new ArrayList<>(mAw.keySet())) {
            if (!var.contains(id)) {
                View v = mAw.remove(id);
                removeView(v);
                mEvi.birak(v);
            }
        }
        mEvi.temizle(var);
    }

    private void widgetGorunumuEkle(EvModeli.Oge o, AppWidgetHostView v) {
        if (v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v);
        v.setVisibility(INVISIBLE);
        LayoutParams lp = new LayoutParams(1, 1);
        lp.gravity = Gravity.TOP | Gravity.START;
        addView(v, indexOfChild(mWidgetUstu), lp);
        mAw.put(o.uygulamaWidget, v);
    }

    /**
     * Lays out and moves the live widgets with their pages: each is sized to its cells, then moved, scaled and
     * faded by the same springs and page transition as everything drawn on the page (translation and scale only,
     * so a moving page never re-lays out a widget).
     */
    private void gercekWidgetlar() {
        if (mM == null) return;
        int n = sayfaSayisi();
        float dz = mDuzen.value();
        java.util.Set<View> gorunen = new java.util.HashSet<>();
        for (int i = 0; i < n; i++) {
            int s = evSayfasi(i);
            if (s < 0 || s >= mM.sayfalar.size() || Math.abs(i - mSayfa.value()) >= 0.999f) continue;
            float[] t = sayfaDonusum(i);
            int k = 0;
            for (EvModeli.Oge o : mM.sayfalar.get(s)) {
                if (o == mTasinan) continue;
                int sira = k++;
                if (!o.gercekWidget()) continue;
                AppWidgetHostView v = mAw.get(o.uygulamaWidget);
                Hal h = mHal.get(o);
                if (v == null || h == null) continue;
                int bw = Math.max(1, Math.round((o.en - 1) * mHucreW + mIkon));
                int bh = Math.max(1, Math.round((o.boy - 1) * mHucreH + mIkon));
                LayoutParams lp = (LayoutParams) v.getLayoutParams();
                M3Sekil.Tur tur = mA.m3Widget ? (o.sekil != null ? o.sekil : mA.widgetSekli) : M3Sekil.Tur.KARE;
                if (lp.width != bw || lp.height != bh || v.getTag() != tur) {
                    lp.width = bw;
                    lp.height = bh;
                    v.setLayoutParams(lp);
                    widgetSekli(v, tur, bw, bh);
                    if (mEvi != null) mEvi.boyut(o.uygulamaWidget, bw / d, bh / d);
                }
                ogeYeri(o, h, mR);
                donustur(mR, t);
                float a = Math.max(0f, Math.min(1f, h.gor.value())) * Math.max(0f, Math.min(1f, t[4]));
                if (a < 0.02f || mR.width() < 2f || mR.height() < 2f) continue;
                v.setPivotX(bw / 2f);
                v.setPivotY(bh / 2f);
                v.setScaleX(mR.width() / bw);
                v.setScaleY(mR.height() / bh);
                v.setTranslationX(mR.centerX() - bw / 2f);
                v.setTranslationY(mR.centerY() - bh / 2f);
                v.setRotation(dz > 0.01f ? mTitreme.value() * 0.22f * mA.titreme * dz * 0.4f
                        * (sira % 2 == 0 ? 1f : -1f) : 0f);
                v.setAlpha(a);
                gorunen.add(v);
            }
        }
        for (View v : mAw.values()) {
            int g = gorunen.contains(v) ? VISIBLE : INVISIBLE;
            if (v.getVisibility() != g) v.setVisibility(g);
        }
        if (mWidgetUstu != null) mWidgetUstu.invalidate();
    }

    /** Clips a live widget to the chosen shape: an M3 shape, or the rounded corner of every card. */
    private void widgetSekli(View v, M3Sekil.Tur tur, int bw, int bh) {
        final Path p = M3Sekil.yol(tur, new RectF(0, 0, bw, bh));
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View vv, Outline out) {
                out.setPath(p);
            }
        });
        v.setClipToOutline(true);
        v.setTag(tur);
        v.invalidateOutline();
    }

    /** Above the live widgets: their "−" in edit mode. */
    private void widgetUstuCiz(Canvas c) {
        float dz = mDuzen.value();
        if (dz < 0.05f || mAw.isEmpty()) return;
        for (Map.Entry<Integer, AppWidgetHostView> e : mAw.entrySet()) {
            View v = e.getValue();
            if (v.getVisibility() != VISIBLE) continue;
            v.getHitRect(mVurus);
            float bx = mVurus.left + 6 * u;
            float by = mVurus.top + 6 * u;
            mP.setColor(0xFF7C7C80);
            mP.setAlpha(Math.round(235 * dz * v.getAlpha()));
            c.drawCircle(bx, by, 10.5f * u * dz, mP);
            sembol(c, mEksiS, bx, by, 11 * u * dz, 0xFFFFFFFF, dz * v.getAlpha());
        }
    }

    private static final float GALERI_UST = 70f;
    private static final float GALERI_SATIR = 58f;
    private static final float GALERI_KART = 186f;

    private void galeriSifirla() {
        mGaleri = null;
        mGaleriKaynak = null;
        mGaleriLoxy = null;
        if (mGaleriKaydir != null) mGaleriKaydir.snapTo(0f);
    }

    private ParcaUygulamaSimgesi galeriSimgesi(EvWidgetEvi.Kaynak k) {
        if (k.ikon == null) return null;
        ParcaUygulamaSimgesi s = mGaleriSimge.get(k.paket);
        if (s == null) {
            s = new ParcaUygulamaSimgesi(k.ikon);
            mGaleriSimge.put(k.paket, s);
        }
        s.setStil(mA.simgeStili).setKoyu(true);
        return s;
    }

    private android.graphics.drawable.Drawable galeriResmi(AppWidgetProviderInfo i) {
        if (mGaleriResim.containsKey(i)) return mGaleriResim.get(i);
        android.graphics.drawable.Drawable r = mEvi.onizleme(i, getResources().getDisplayMetrics().densityDpi);
        mGaleriResim.put(i, r);
        return r;
    }

    /** How far the gallery list scrolls. */
    private float galeriSiniri() {
        if (mGaleri == null) return 0f;
        RectF r = mSheetCam.sekil();
        float gor = getHeight() - (r.top + GALERI_UST * u) - 24 * u;
        galeriDuzenle(r);
        return Math.max(0f, mGaleriBoy - gor);
    }

    /** One thing in the widget gallery, laid out in content coordinates (scroll 0 = the top of the list). */
    private static final class GaleriOge {
        static final int BASLIK = 0;
        static final int LOXY = 1;
        static final int LOXY_BOY = 2;
        static final int KAYNAK = 3;
        static final int UYGULAMA_WIDGET = 4;
        final RectF r = new RectF();
        int tur;
        String yazi;
        EvModeli.WidgetTur loxy;
        int en;
        int boy;
        EvWidgetEvi.Kaynak kaynak;
        AppWidgetProviderInfo bilgi;
    }

    private final List<GaleriOge> mGaleriDuzen = new ArrayList<>();
    private float mGaleriBoy;
    /** The Loxy widget whose sizes are on show (null = the gallery's first page). */
    private EvModeli.WidgetTur mGaleriLoxy;
    private final java.util.Map<EvModeli.WidgetTur, EvModeli.Oge> mGaleriOrnek = new java.util.EnumMap<>(
            EvModeli.WidgetTur.class);

    private static final EvModeli.WidgetTur[] LOXY_SIRA = {EvModeli.WidgetTur.HAVA, EvModeli.WidgetTur.TAKVIM,
            EvModeli.WidgetTur.SAAT, EvModeli.WidgetTur.PIL, EvModeli.WidgetTur.MUZIK, EvModeli.WidgetTur.FOTO,
            EvModeli.WidgetTur.ADIM, EvModeli.WidgetTur.NOT, EvModeli.WidgetTur.BILDIRIM, EvModeli.WidgetTur.KISILER,
            EvModeli.WidgetTur.DENETIM};

    private static String loxyAciklama(EvModeli.WidgetTur t) {
        switch (t) {
            case HAVA: return "Bulunduğun yerin hava durumu, saatlik ve günlük";
            case TAKVIM: return "Bugünün ve yarının etkinlikleri, ay görünümü";
            case SAAT: return "Saat ve dünya saatleri, sıradaki alarm";
            case PIL: return "Telefonun ve bağlı cihazların pilleri";
            case MUZIK: return "Çalan medya ve kontrolleri";
            case FOTO: return "Geçmiş yıllardan bugün ve favori fotoğraflar";
            case ADIM: return "Bugünkü adımlar ve son yedi gün";
            case NOT: return "Kendi notların, ana ekrandan yaz ve işaretle";
            default: return "";
        }
    }

    /**
     * Lays the gallery out for sheet [r]. First page: Loxy's widgets as live 2×2 cards (real data, two columns),
     * then every app that offers widgets. A Loxy widget's page: its three sizes, live. An app's page: its widgets
     * with the pictures the app gives and their size in cells.
     */
    private void galeriDuzenle(RectF r) {
        mGaleriDuzen.clear();
        float y = 0f;
        float sol = r.left + 20 * u;
        float sag = r.right - 20 * u;
        if (mGaleriLoxy != null) {
            int[][] boylar = {{2, 2}, {mA.sutun, 2}, {mA.sutun, 4}};
            String[] adlar = {"Küçük", "Orta", "Büyük"};
            GaleriOge ac = new GaleriOge();
            ac.tur = GaleriOge.BASLIK;
            ac.yazi = loxyAciklama(mGaleriLoxy);
            ac.r.set(sol, y, sag, y + 34 * u);
            mGaleriDuzen.add(ac);
            y += 40 * u;
            for (int i = 0; i < 3; i++) {
                float w = (boylar[i][0] - 1) * mHucreW + mIkon;
                float h = (boylar[i][1] - 1) * mHucreH + mIkon;
                float k = Math.min(1f, (sag - sol) / w);
                GaleriOge o = new GaleriOge();
                o.tur = GaleriOge.LOXY_BOY;
                o.loxy = mGaleriLoxy;
                o.en = boylar[i][0];
                o.boy = boylar[i][1];
                o.yazi = adlar[i];
                float x = r.centerX() - w * k / 2f;
                o.r.set(x, y, x + w * k, y + h * k);
                mGaleriDuzen.add(o);
                y += h * k + 46 * u;
            }
        } else if (mGaleriKaynak != null) {
            for (AppWidgetProviderInfo i : mGaleriKaynak.widgetlar) {
                GaleriOge o = new GaleriOge();
                o.tur = GaleriOge.UYGULAMA_WIDGET;
                o.bilgi = i;
                o.r.set(sol, y, sag, y + GALERI_KART * u);
                mGaleriDuzen.add(o);
                y += GALERI_KART * u;
            }
        } else {
            GaleriOge b = new GaleriOge();
            b.tur = GaleriOge.BASLIK;
            b.yazi = "LOXY";
            b.r.set(sol, y, sag, y + 26 * u);
            mGaleriDuzen.add(b);
            y += 30 * u;
            float ara = 14 * u;
            float kw = (sag - sol - ara) / 2f;
            for (int i = 0; i < LOXY_SIRA.length; i++) {
                GaleriOge o = new GaleriOge();
                o.tur = GaleriOge.LOXY;
                o.loxy = LOXY_SIRA[i];
                o.en = 2;
                o.boy = 2;
                float x = sol + (i % 2) * (kw + ara);
                float yy = y + (i / 2) * (kw + 36 * u);
                o.r.set(x, yy, x + kw, yy + kw);
                mGaleriDuzen.add(o);
            }
            y += ((LOXY_SIRA.length + 1) / 2) * (kw + 36 * u) + 10 * u;
            if (mGaleri != null && !mGaleri.isEmpty()) {
                GaleriOge u2 = new GaleriOge();
                u2.tur = GaleriOge.BASLIK;
                u2.yazi = "UYGULAMALAR";
                u2.r.set(sol, y, sag, y + 26 * u);
                mGaleriDuzen.add(u2);
                y += 30 * u;
                for (EvWidgetEvi.Kaynak k : mGaleri) {
                    GaleriOge o = new GaleriOge();
                    o.tur = GaleriOge.KAYNAK;
                    o.kaynak = k;
                    o.r.set(sol - 20 * u, y, sag + 20 * u, y + GALERI_SATIR * u);
                    mGaleriDuzen.add(o);
                    y += GALERI_SATIR * u;
                }
            }
        }
        mGaleriBoy = y + 20 * u;
    }

    /** A sample item for the live preview of Loxy widget [t] at [en] × [boy]. */
    private EvModeli.Oge galeriOrnegi(EvModeli.WidgetTur t, int en, int boy) {
        EvModeli.Oge o = mGaleriOrnek.get(t);
        if (o == null) {
            o = new EvModeli.Oge();
            o.widget = t;
            mGaleriOrnek.put(t, o);
        }
        o.en = en;
        o.boy = boy;
        o.sekil = mA.widgetSekli;
        return o;
    }

    /**
     * The widget gallery of the real launcher: Loxy's own widgets with live previews of their real data first,
     * then the apps' widgets. Scrolls.
     */
    private void gercekGaleri(Canvas c, RectF r, float a) {
        if (mGaleri == null) mGaleri = mEvi.kaynaklar();
        String baslik = mGaleriLoxy != null ? mGaleriLoxy.ad : mGaleriKaynak != null ? mGaleriKaynak.ad
                : "Widget ekle";
        yazi(c, baslik, r.centerX(), r.top + 46 * u, 17 * u, 600, 0xFFFFFFFF, a, Paint.Align.CENTER);
        if (mGaleriLoxy != null || mGaleriKaynak != null) {
            sembol(c, mGeriOk, r.left + 28 * u, r.top + 40 * u, 14 * u, 0xFF0A84FF, a);
            yazi(c, "Geri", r.left + 38 * u, r.top + 46 * u, 16 * u, 500, 0xFF0A84FF, a, Paint.Align.LEFT);
        }
        float ust = r.top + GALERI_UST * u;
        galeriDuzenle(r);
        int sc = yumusakKesBasla(c, r.left, ust, r.right);
        float dy = ust - mGaleriKaydir.value();
        boolean m3 = mA.m3Widget;
        for (GaleriOge o : mGaleriDuzen) {
            float top = o.r.top + dy;
            float bot = o.r.bottom + dy;
            if (bot < ust - 40 * u || top > getHeight()) continue;
            mR.set(o.r.left, top, o.r.right, bot);
            switch (o.tur) {
                case GaleriOge.BASLIK:
                    if (mGaleriLoxy != null) {
                        yazi(c, o.yazi, r.centerX(), mR.top + 20 * u, 14 * u, 500, 0x99FFFFFF, a, Paint.Align.CENTER);
                    } else {
                        yazi(c, o.yazi, mR.left + 4 * u, mR.top + 18 * u, 12.5f * u, 650, 0x80FFFFFF, a,
                                Paint.Align.LEFT);
                    }
                    break;
                case GaleriOge.LOXY:
                case GaleriOge.LOXY_BOY: {
                    EvModeli.Oge ornek = galeriOrnegi(o.loxy, o.en, o.boy);
                    float kose = Math.min(mR.width(), mR.height()) * (o.boy >= 3 || o.en >= 3 ? 0.11f : 0.22f);
                    if (!m3 || o.loxy == EvModeli.WidgetTur.FOTO) {
                        mYol.reset();
                        LoxySquircle.addRect(mYol, mR, kose, LoxySquircle.N_CARD);
                        mP.setColor(0xFFFFFFFF);
                        mP.setAlpha(Math.round(34 * a));
                        c.drawPath(mYol, mP);
                        mP.setAlpha(255);
                    }
                    float ws = mR.width() / ((o.en - 1) * mHucreW + mIkon);
                    c.save();
                    mYol.reset();
                    LoxySquircle.addRect(mYol, mR, kose, LoxySquircle.N_CARD);
                    c.clipPath(mYol);
                    mW.ciz(c, ornek, new RectF(mR), m3, u * ws, a);
                    c.restore();
                    String alt = o.tur == GaleriOge.LOXY ? o.loxy.ad : o.yazi + " · " + o.en + " × " + o.boy;
                    yazi(c, alt, mR.centerX(), mR.bottom + 22 * u, 13.5f * u, 600, 0xFFFFFFFF, a,
                            Paint.Align.CENTER);
                    break;
                }
                case GaleriOge.KAYNAK: {
                    EvWidgetEvi.Kaynak k = o.kaynak;
                    float cy = mR.centerY();
                    float ik = 38 * u;
                    ParcaUygulamaSimgesi s = galeriSimgesi(k);
                    if (s != null) {
                        s.setBounds(Math.round(r.left + 22 * u), Math.round(cy - ik / 2f),
                                Math.round(r.left + 22 * u + ik), Math.round(cy + ik / 2f));
                        s.setAlpha(Math.round(255 * a));
                        s.draw(c);
                        s.setAlpha(255);
                    }
                    yazi(c, k.ad, r.left + 74 * u, cy + 5.5f * u, 16 * u, 500, 0xFFFFFFFF, a, Paint.Align.LEFT);
                    int n = k.widgetlar.size();
                    yazi(c, n + " widget", r.right - 46 * u, cy + 5 * u, 14 * u, 400, 0x80FFFFFF, a,
                            Paint.Align.RIGHT);
                    sembol(c, mSagOk, r.right - 28 * u, cy, 11 * u, 0x66FFFFFF, a);
                    break;
                }
                case GaleriOge.UYGULAMA_WIDGET: {
                    AppWidgetProviderInfo i = o.bilgi;
                    RectF kart = new RectF(r.left + 22 * u, top + 8 * u, r.right - 22 * u, bot - 46 * u);
                    mYol.reset();
                    LoxySquircle.addRect(mYol, kart, 24 * u, LoxySquircle.N_CARD);
                    mP.setColor(0xFFFFFFFF);
                    mP.setAlpha(Math.round(20 * a));
                    c.drawPath(mYol, mP);
                    mP.setAlpha(255);
                    android.graphics.drawable.Drawable res = galeriResmi(i);
                    if (res != null) {
                        float iw = res.getIntrinsicWidth() > 0 ? res.getIntrinsicWidth() : kart.width();
                        float ih = res.getIntrinsicHeight() > 0 ? res.getIntrinsicHeight() : kart.height();
                        float k = Math.min((kart.width() - 28 * u) / iw, (kart.height() - 24 * u) / ih);
                        float w = iw * k;
                        float h = ih * k;
                        res.setBounds(Math.round(kart.centerX() - w / 2f), Math.round(kart.centerY() - h / 2f),
                                Math.round(kart.centerX() + w / 2f), Math.round(kart.centerY() + h / 2f));
                        res.setAlpha(Math.round(255 * a));
                        res.draw(c);
                        res.setAlpha(255);
                    }
                    int[] hc = mEvi.hucre(i, mHucreW, mHucreH, d, mA.sutun);
                    yazi(c, mEvi.ad(i), r.left + 28 * u, bot - 17 * u, 15 * u, 600, 0xFFFFFFFF, a,
                            Paint.Align.LEFT);
                    yazi(c, hc[0] + " × " + hc[1], r.right - 28 * u, bot - 17 * u, 14 * u, 400, 0x80FFFFFF, a,
                            Paint.Align.RIGHT);
                    break;
                }
                default:
                    break;
            }
        }
        yumusakKesBitir(c, sc, ust);
    }

    private void gercekGaleriDokun(RectF r, float x, float y) {
        if (mGaleri == null) return;
        float ust = r.top + GALERI_UST * u;
        if (y < ust) {
            if ((mGaleriKaynak != null || mGaleriLoxy != null) && x < r.left + 120 * u) {
                mGaleriKaynak = null;
                mGaleriLoxy = null;
                mGaleriKaydir.snapTo(0f);
                LoxyHaptics.tick(this);
                invalidateKatmanlar();
            }
            return;
        }
        galeriDuzenle(r);
        float yy = y - ust + mGaleriKaydir.value();
        for (GaleriOge o : mGaleriDuzen) {
            // a card's name under it belongs to the card
            float alt = o.tur == GaleriOge.LOXY || o.tur == GaleriOge.LOXY_BOY ? 32 * u : 0f;
            if (x < o.r.left || x > o.r.right || yy < o.r.top || yy > o.r.bottom + alt) continue;
            switch (o.tur) {
                case GaleriOge.LOXY:
                    LoxyHaptics.tick(this);
                    mGaleriLoxy = o.loxy;
                    mGaleriKaydir.snapTo(0f);
                    invalidateKatmanlar();
                    return;
                case GaleriOge.LOXY_BOY:
                    loxyWidgetEkle(o.loxy, o.en, o.boy);
                    return;
                case GaleriOge.KAYNAK:
                    LoxyHaptics.tick(this);
                    if (o.kaynak.widgetlar.size() == 1) {
                        gercekWidgetEkle(o.kaynak.widgetlar.get(0));
                    } else {
                        mGaleriKaynak = o.kaynak;
                        mGaleriKaydir.snapTo(0f);
                        invalidateKatmanlar();
                    }
                    return;
                case GaleriOge.UYGULAMA_WIDGET:
                    gercekWidgetEkle(o.bilgi);
                    return;
                default:
                    break;
            }
        }
    }

    /**
     * Adds Loxy widget [t] at [en] × [boy] cells on top of the current page: what was there moves down by its
     * height, what no longer fits goes on to the next pages.
     */
    private void loxyWidgetEkle(EvModeli.WidgetTur t, int en, int boy) {
        if (mM.sayfalar.isEmpty()) mM.sayfalar.add(new ArrayList<>());
        int s = evSayfasi(mSayfaHedef);
        if (s < 0 || s >= mM.sayfalar.size()) s = 0;
        en = Math.max(1, Math.min(mA.sutun, en));
        boy = Math.max(1, Math.min(mA.satir, boy));
        List<EvModeli.Oge> l = mM.sayfalar.get(s);
        for (EvModeli.Oge o : l) o.satir += boy;
        EvModeli.Oge w = new EvModeli.Oge();
        w.widget = t;
        w.sekil = mA.widgetSekli;
        w.en = en;
        w.boy = boy;
        w.sutun = 0;
        w.satir = 0;
        l.add(0, w);
        Hal h = new Hal();
        h.x = new LoxySpringValue(0f, mA.yay(), (v, hz, st) -> yerlestir());
        h.y = new LoxySpringValue(0f, mA.yay(), (v, hz, st) -> yerlestir());
        h.bas = new LoxySpringValue(0f, ParcaYay.BASMA, (v, hz, st) -> yerlestir());
        h.gor = new LoxySpringValue(0f, mA.yay(), (v, hz, st) -> yerlestir());
        h.cam = cam(getContext());
        addView(h.cam, 0, new LayoutParams(-1, -1));
        mCamSiniri++;
        mHal.put(w, h);
        hucreYeri(w, mHucre);
        h.x.snapTo(mHucre.left);
        h.y.snapTo(mHucre.top);
        h.gor.animateTo(1f);
        tasanlariTasi(s);
        mSheet.animateTo(0f);
        LoxyHaptics.tick(this);
        olcuHesapla(getWidth(), getHeight(), false);
        kaydet();
        removeCallbacks(mWidgetTik);
        post(mWidgetTik);
    }

    /** Binds a real widget and, once it is ready (after its configuration screen if it has one), places it. */
    private void gercekWidgetEkle(AppWidgetProviderInfo i) {
        final int[] hc = mEvi.hucre(i, mHucreW, mHucreH, d, mA.sutun);
        final int[] kimlik = {-1};
        kimlik[0] = mEvi.ekle(i, tamam -> post(() -> {
            if (tamam && kimlik[0] >= 0) widgetYerlestir(kimlik[0], i, hc);
        }));
        if (kimlik[0] < 0) {
            LoxyHaptics.reject(this);
            return;
        }
        mSheet.animateTo(0f);
    }

    /** A new live widget at the top of the current page; the rest move down, what no longer fits goes on. */
    private void widgetYerlestir(int id, AppWidgetProviderInfo i, int[] hc) {
        if (mM.sayfalar.isEmpty()) mM.sayfalar.add(new ArrayList<>());
        int s = evSayfasi(mSayfaHedef);
        if (s < 0 || s >= mM.sayfalar.size()) s = 0;
        List<EvModeli.Oge> l = mM.sayfalar.get(s);
        for (EvModeli.Oge o : l) o.satir += hc[1];
        EvModeli.Oge w = new EvModeli.Oge();
        w.uygulamaWidget = id;
        w.saglayici = i.provider.flattenToShortString();
        w.sekil = mA.widgetSekli;
        w.en = hc[0];
        w.boy = hc[1];
        l.add(0, w);
        Hal h = new Hal();
        h.x = new LoxySpringValue(0f, mA.yay(), (v, hz, st) -> yerlestir());
        h.y = new LoxySpringValue(0f, mA.yay(), (v, hz, st) -> yerlestir());
        h.bas = new LoxySpringValue(0f, ParcaYay.BASMA, (v, hz, st) -> yerlestir());
        h.gor = new LoxySpringValue(0f, mA.yay(), (v, hz, st) -> yerlestir());
        mHal.put(w, h);
        AppWidgetHostView v = mEvi.gorunum(id);
        if (v != null) widgetGorunumuEkle(w, v);
        hucreYeri(w, mHucre);
        h.x.snapTo(mHucre.left);
        h.y.snapTo(mHucre.top);
        h.gor.animateTo(1f);
        tasanlariTasi(s);
        LoxyHaptics.tick(this);
        olcuHesapla(getWidth(), getHeight(), false);
        kaydet();
    }

    /** Items pushed below the grid of page [s] move to the next page's first free cells (pages are added). */
    private void tasanlariTasi(int s) {
        if (s >= mM.sayfalar.size()) return;
        List<EvModeli.Oge> l = mM.sayfalar.get(s);
        List<EvModeli.Oge> tasan = new ArrayList<>();
        for (EvModeli.Oge o : l) if (o.satir + o.boy > mA.satir) tasan.add(o);
        if (tasan.isEmpty()) return;
        l.removeAll(tasan);
        if (s + 1 >= mM.sayfalar.size()) mM.sayfalar.add(new ArrayList<>());
        List<EvModeli.Oge> son = mM.sayfalar.get(s + 1);
        int hucre = 0;
        for (EvModeli.Oge o : tasan) {
            if (o.en > 1 || o.boy > 1) {
                // a widget takes the first spot its whole span fits in
                int yer = yerBul(son, o.en, o.boy);
                o.sutun = yer % mA.sutun;
                o.satir = yer / mA.sutun;
                son.add(o);
                continue;
            }
            while (hucreDolu(son, hucre % mA.sutun, hucre / mA.sutun)) hucre++;
            o.sutun = hucre % mA.sutun;
            o.satir = hucre / mA.sutun;
            son.add(o);
            hucre++;
        }
        tasanlariTasi(s + 1);
    }

    /** The first cell (row-major) where a span of [en] × [boy] is free on page [l]; past the grid if none. */
    private int yerBul(List<EvModeli.Oge> l, int en, int boy) {
        for (int r = 0; r <= mA.satir - boy; r++) {
            for (int c = 0; c <= mA.sutun - en; c++) {
                boolean bos = true;
                for (int dr = 0; dr < boy && bos; dr++) {
                    for (int dc = 0; dc < en && bos; dc++) {
                        if (hucreDolu(l, c + dc, r + dr)) bos = false;
                    }
                }
                if (bos) return r * mA.sutun + c;
            }
        }
        return mA.satir * mA.sutun;
    }

    private static boolean hucreDolu(List<EvModeli.Oge> l, int c, int r) {
        for (EvModeli.Oge o : l) {
            if (c >= o.sutun && c < o.sutun + o.en && r >= o.satir && r < o.satir + o.boy) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ the app window (preview only)

    private void pencereCiz(Canvas c) {
        if (!mOnizleme || mAcilan == null) return;
        float t = mAc.value();
        if (t < 0.002f) return;
        pencereYeri(mR);
        float k = pencereKose(mR);
        mYol.reset();
        LoxySquircle.addRect(mYol, mR, k, LoxySquircle.N_CARD);
        int dolgu = 0xFF1C1C1E;
        float opak = mA.acilis == EvAyarlari.Acilis.CAM ? Math.max(0f, (t - 0.35f) / 0.65f) : 1f;
        mP.setColor(dolgu);
        mP.setAlpha(Math.round(255 * opak));
        c.drawPath(mYol, mP);
        mP.setAlpha(255);
        // the app's icon rides the window and fades as the app takes over
        ParcaUygulamaSimgesi s = simge(mAcilan);
        float ik = karistir(mAcKaynak.width(), 96 * u, t);
        float ia = 1f - Math.max(0f, (t - 0.55f) / 0.45f) * 0.85f;
        s.setBounds(Math.round(mR.centerX() - ik / 2f), Math.round(mR.centerY() - ik / 2f),
                Math.round(mR.centerX() + ik / 2f), Math.round(mR.centerY() + ik / 2f));
        s.setAlpha(Math.round(255 * ia));
        s.draw(c);
        s.setAlpha(255);
        if (t > 0.6f) {
            float ya = (t - 0.6f) / 0.4f;
            yazi(c, mAcilan.ad, mR.centerX(), mR.centerY() + 80 * u, 17 * u, 600, 0xFFFFFFFF, ya,
                    Paint.Align.CENTER);
            yazi(c, "Kapatmak için dokun ya da yukarı kaydır", mR.centerX(), mR.centerY() + 102 * u, 12.5f * u,
                    400, 0x99FFFFFF, ya, Paint.Align.CENTER);
            mP.setColor(0xFFFFFFFF);
            mP.setAlpha(Math.round(220 * ya));
            LoxySquircle.draw(c, mR.centerX() - 62 * u, mR.bottom - 10.5f * u, mR.centerX() + 62 * u, mR.bottom - 5.5f * u, 3 * u, mP);
        }
    }

    private void uygulamaAc(EvModeli.Uygulama a, RectF kaynak) {
        LoxyHaptics.tick(this);
        if (!mOnizleme) {
            EvKullanim.al(getContext()).acildi(a.bilesen.flattenToShortString());
            if (mDinleyici != null) mDinleyici.ac(a, kaynak);
            return;
        }
        mAcilan = a;
        mAcKaynak.set(kaynak);
        float[] yay = mA.acilis == EvAyarlari.Acilis.YAYLI ? com.loxy.common.LoxyMotion.spring(mA.yayTepki,
                Math.min(mA.yaySonum, 0.72f)) : mA.yay();
        mAc.setSpring(yay);
        mAc.animateTo(1f);
    }

    private void uygulamaKapat() {
        mAc.setSpring(mA.yay(0.9f));
        mAc.animateTo(0f);
    }

    // ------------------------------------------------------------------ touch

    private EvModeli.Oge ogeBul(float x, float y) {
        int i = Math.round(mSayfa.value());
        List<EvModeli.Oge> l = bugunMu(i) ? mBugun : evSayfasi(i) >= 0 ? mM.sayfalar.get(evSayfasi(i)) : null;
        if (l == null) return null;
        for (EvModeli.Oge o : l) {
            Hal h = mHal.get(o);
            ogeYeri(o, h, mR);
            mR.inset(-6 * u, -6 * u);
            if (mR.contains(x, y)) return o;
        }
        return null;
    }

    private EvModeli.Uygulama dokBul(float x, float y) {
        if (!mDokR.contains(x, y)) return null;
        float ikon = 62 * u;
        float bos = (mDokR.width() - 4 * ikon) / 5f;
        int i = (int) ((x - mDokR.left - bos / 2f) / (ikon + bos));
        return i >= 0 && i < mM.dok.size() ? mM.dok.get(i) : null;
    }

    private void uzunBasildi() {
        mUzun = true;
        if (mDuzen.value() > 0.5f) {
            if (mDokunulan != null) {
                mTasinan = mDokunulan;
                mHal.get(mTasinan).bas.animateTo(0f);
                LoxyHaptics.longPress(this);
                invalidateKatmanlar();
            }
            return;
        }
        if (mDokunulan != null && !mDokunulan.widgetMi() && !mDokunulan.klasorMu()) {
            mHal.get(mDokunulan).bas.animateTo(0f);
            baglamMenusu(mDokunulan);
            return;
        }
        if (mDokunulan != null && mDokunulan.widget != null && !mOnizlemeBugun(mDokunulan)) {
            mHal.get(mDokunulan).bas.animateTo(0f);
            widgetMenusu(mDokunulan);
            return;
        }
        duzenAc();
    }

    /** The Today page's widgets are fixed (they are not saved): no stack menu there. */
    private boolean mOnizlemeBugun(EvModeli.Oge o) {
        return mBugun.contains(o);
    }

    private void duzenAc() {
        LoxyHaptics.longPress(this);
        mDuzen.animateTo(1f);
        mTitreme.kick(9f);
        for (Hal h : mHal.values()) h.bas.animateTo(0f);
    }

    private void duzenKapat() {
        mDuzen.animateTo(0f);
        mTitreme.animateTo(0f);
        LoxyHaptics.tick(this);
        kaydet();
    }

    /** The real launcher keeps the user's arrangement (Stüdyo's previews never write it). */
    public void kaydet() {
        if (!mOnizleme && mM != null) mM.kaydet(getContext(), mA);
    }

    /** Back: closes the top-most thing (sheet, search, folder, edit mode); false = nothing was open. */
    public boolean geri() {
        if (mAcilan != null) {
            uygulamaKapat();
            return true;
        }
        if (mSheet.value() > 0.5f) {
            mSheet.animateTo(0f);
            return true;
        }
        if (mArama.value() > 0.5f) {
            mArama.animateTo(0f);
            return true;
        }
        if (mKlasor.value() > 0.5f) {
            mKlasor.animateTo(0f);
            return true;
        }
        if (mDuzen.value() > 0.5f) {
            duzenKapat();
            return true;
        }
        return false;
    }

    /** Home pressed while home is showing: close everything, spring back to the first home page. */
    public void eveDon() {
        // springs move on the next frames, so everything open is closed here at once (not geri() in a loop)
        boolean acikti = false;
        if (mAcilan != null) {
            uygulamaKapat();
            acikti = true;
        }
        if (mSheet.value() > 0.02f) {
            mSheet.animateTo(0f);
            acikti = true;
        }
        if (mArama.value() > 0.02f) {
            mArama.animateTo(0f);
            acikti = true;
        }
        if (mKlasor.value() > 0.02f) {
            mKlasor.animateTo(0f);
            acikti = true;
        }
        if (mDuzen.value() > 0.02f) {
            duzenKapat();
            acikti = true;
        }
        int ilk = bugunVar() ? 1 : 0;
        if (!acikti && Math.round(mSayfa.value()) != ilk) {
            mSayfaHedef = ilk;
            mSayfa.animateTo(ilk);
        }
    }

    private void baglamMenusu(EvModeli.Oge o) {
        Hal h = mHal.get(o);
        ogeYeri(o, h, mR);
        View capa = new View(getContext());
        LayoutParams lp = new LayoutParams(Math.round(mR.width()), Math.round(mR.height()));
        lp.leftMargin = Math.round(mR.left);
        lp.topMargin = Math.round(mR.top);
        addView(capa, lp);
        List<ParcaMenu.Oge> ogeler = new ArrayList<>();
        ogeler.add(new ParcaMenu.Oge("Ana ekranı düzenle").sembol(ParcaSembol.KALEM).eylem(this::duzenAc));
        ogeler.add(new ParcaMenu.Oge("Widget'a çevir").sembol(ParcaSembol.IZGARA).eylem(() -> {
            mSheetTur = SHEET_WIDGET;
                galeriSifirla();
            mSheet.animateTo(1f);
        }));
        ogeler.add(new ParcaMenu.Oge("Paylaş").sembol(ParcaSembol.PAYLAS));
        ogeler.add(new ParcaMenu.Oge("Uygulamayı kaldır").sembol(ParcaSembol.COP).yikici(true).grupBasi(true)
                .eylem(() -> kaldir(o)));
        capa.post(() -> {
            ParcaMenu.goster(capa, this, ogeler, null, true);
            postDelayed(() -> removeView(capa), 600);
        });
        LoxyHaptics.longPress(this);
    }

    private void kaldir(EvModeli.Oge o) {
        Hal h = mHal.get(o);
        if (h == null) return;
        h.gor.animateTo(0f);
        LoxyHaptics.tick(this);
        postDelayed(() -> {
            for (List<EvModeli.Oge> l : mM.sayfalar) {
                if (l.remove(o)) {
                    // the rest close the gap in reading order
                    int i = 0;
                    for (EvModeli.Oge k : l) {
                        if (k.widgetMi()) continue;
                        while (doluMu(l, i, k)) i++;
                        k.sutun = i % mA.sutun;
                        k.satir = i / mA.sutun;
                        i++;
                    }
                    break;
                }
            }
            if (h.cam != null) removeView(h.cam);
            if (o.widget != null) mW.unut(o);
            if (o.gercekWidget()) {
                AppWidgetHostView v = mAw.remove(o.uygulamaWidget);
                if (v != null) removeView(v);
                if (mEvi != null) mEvi.sil(o.uygulamaWidget);
            }
            mHal.remove(o);
            olcuHesapla(getWidth(), getHeight(), false);
            kaydet();
        }, 260);
    }

    private boolean doluMu(List<EvModeli.Oge> l, int hucre, EvModeli.Oge haric) {
        int c = hucre % mA.sutun;
        int r = hucre / mA.sutun;
        for (EvModeli.Oge o : l) {
            if (o == haric || !o.widgetMi()) continue;
            if (c >= o.sutun && c < o.sutun + o.en && r >= o.satir && r < o.satir + o.boy) return true;
        }
        return false;
    }

    /** While dragging in edit mode: the item under the finger trades places with the dragged one. */
    private void tasimaYeri(float x, float y) {
        int s = evSayfasi(Math.round(mSayfa.value()));
        if (s < 0 || mTasinan == null || mTasinan.widgetMi()) return;
        int c = (int) ((x - mYan) / mHucreW);
        int r = (int) ((y - mUst) / mHucreH);
        if (c < 0 || c >= mA.sutun || r < 0 || r >= mA.satir) return;
        if (c == mTasinan.sutun && r == mTasinan.satir) return;
        List<EvModeli.Oge> l = mM.sayfalar.get(s);
        for (EvModeli.Oge o : l) {
            if (o == mTasinan) continue;
            if (c >= o.sutun && c < o.sutun + o.en && r >= o.satir && r < o.satir + o.boy) {
                if (o.widgetMi()) return;
                o.sutun = mTasinan.sutun;
                o.satir = mTasinan.satir;
                Hal h = mHal.get(o);
                hucreYeri(o, mHucre);
                h.x.animateTo(mHucre.left);
                h.y.animateTo(mHucre.top);
                break;
            }
        }
        mTasinan.sutun = c;
        mTasinan.satir = r;
        LoxyHaptics.tick(this);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        // a menu added on top takes its own touches; everything else is the home's
        for (int i = 0; i < getChildCount(); i++) {
            if (getChildAt(i) instanceof ParcaMenu || getChildAt(i) instanceof EvNotSayfasi) return false;
        }
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN && mAramaAcik && mAramaAlani.getVisibility() == VISIBLE) {
            mR2.set(mAramaAlani.getLeft(), mAramaAlani.getTop(), mAramaAlani.getRight(), mAramaAlani.getBottom());
            if (mR2.contains(e.getX(), e.getY())) return false;
        }
        if (mAw.isEmpty()) return true;
        // a live widget gets its own taps (play, next, a calendar day...); a swipe that starts on it pages the
        // home, a long press on it opens edit mode, as on any other spot
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                mWidgetDokunus = false;
                boolean serbest = mDuzen.value() < 0.5f && mAcilan == null && mKlasor.value() < 0.5f
                        && mArama.value() < 0.02f && mSheet.value() < 0.02f;
                if (serbest && widgetAltinda(e.getX(), e.getY())) {
                    mWidgetDokunus = true;
                    onTouchEvent(e);
                    return false;
                }
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (!mWidgetDokunus || mUzun) return true;
                if (Math.hypot(e.getX() - mIlkX, e.getY() - mIlkY) > 10 * d) {
                    mWidgetDokunus = false;
                    return true;
                }
                return false;
            }
            default: {
                if (!mWidgetDokunus) return true;
                boolean al = mUzun;
                if (!al) {
                    removeCallbacks(mUzunBas);
                    Hal h = mDokunulan != null ? mHal.get(mDokunulan) : null;
                    if (h != null) h.bas.animateTo(0f);
                }
                mWidgetDokunus = false;
                return al;
            }
        }
    }

    private final Rect mVurus = new Rect();

    private boolean widgetAltinda(float x, float y) {
        for (View v : mAw.values()) {
            if (v.getVisibility() != VISIBLE) continue;
            v.getHitRect(mVurus);
            if (mVurus.contains(Math.round(x), Math.round(y))) return true;
        }
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX();
        float y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                mIlkX = x;
                mIlkY = y;
                mIlkSayfa = mSayfa.value();
                mIlkKit = mKitKaydir.value();
                mKitKaydir.stop();
                mIlkGaleri = mGaleriKaydir.value();
                mGaleriKaydir.stop();
                mKaydi = false;
                mYatay = false;
                mUzun = false;
                mYiginKay = null;
                if (mHiz != null) mHiz.recycle();
                mHiz = android.view.VelocityTracker.obtain();
                mHiz.addMovement(e);
                mDokunulan = null;
                mDokunulanDok = null;
                if (mAcilan != null || mKlasor.value() > 0.5f || mArama.value() > 0.5f || mSheet.value() > 0.5f) {
                    return true;
                }
                mDokunulan = ogeBul(x, y);
                if (mDokunulan == null) mDokunulanDok = dokBul(x, y);
                if (mDokunulan != null && mDuzen.value() < 0.5f) mHal.get(mDokunulan).bas.animateTo(1f);
                if (mDokunulanDok != null) invalidateKatmanlar();
                postDelayed(mUzunBas, mDuzen.value() > 0.5f ? 220 : 520);
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                mHiz.addMovement(e);
                float dx = x - mIlkX;
                float dy = y - mIlkY;
                if (mTasinan != null) {
                    mTasX = x;
                    mTasY = y;
                    tasimaYeri(x, y);
                    yerlestir();
                    return true;
                }
                if (!mKaydi && Math.hypot(dx, dy) > 10 * d) {
                    mKaydi = true;
                    mYatay = Math.abs(dx) > Math.abs(dy);
                    removeCallbacks(mUzunBas);
                    if (mDokunulan != null) mHal.get(mDokunulan).bas.animateTo(0f);
                    mDokunulanDok = null;
                    // a vertical swipe that starts on a stack turns the stack (not the search)
                    if (!mYatay && mDokunulan != null && mDokunulan.yiginMi() && mDuzen.value() < 0.5f
                            && mSheet.value() < 0.02f && mArama.value() < 0.02f && mKlasor.value() < 0.5f) {
                        Hal yh = mHal.get(mDokunulan);
                        if (yh.yigin == null) yiginYaylari(mDokunulan, yh);
                        mYiginKay = mDokunulan;
                        mIlkYigin = yh.yigin.value();
                        yh.yigin.stop();
                        yh.nokta.animateTo(1f);
                    }
                    invalidateKatmanlar();
                }
                if (!mKaydi) return true;
                if (mYiginKay != null) {
                    Hal yh = mHal.get(mYiginKay);
                    float boy = Math.max(1f, ogeYuksekligi(mYiginKay));
                    float v = mIlkYigin - dy / boy;
                    float son = mYiginKay.yigin.size() - 1;
                    if (v < 0) v *= 0.3f;
                    if (v > son) v = son + (v - son) * 0.3f;
                    yh.yigin.snapTo(v);
                    return true;
                }
                if (mAcilan != null) {
                    if (dy < 0) mAc.snapTo(Math.max(0f, 1f + dy / (getHeight() * 0.6f)));
                    return true;
                }
                if (mSheet.value() > 0.5f && mSheetTur == SHEET_WIDGET && mEvi != null && !mYatay) {
                    float k = mIlkGaleri - dy;
                    float son = galeriSiniri();
                    if (k < 0) k *= 0.35f;
                    if (k > son) k = son + (k - son) * 0.35f;
                    mGaleriKaydir.snapTo(k);
                    return true;
                }
                if (mKlasor.value() > 0.5f || mSheet.value() > 0.5f) return true;
                if (mArama.value() > 0.02f && !mYatay) {
                    mArama.snapTo(Math.max(0f, Math.min(1f, (mArama.value() > 0.5f ? 1f : 0f) + dy / (240 * u))));
                    return true;
                }
                if (!mYatay && kitaplikMi(Math.round(mSayfa.value()))) {
                    float k = mIlkKit - dy;
                    float son = kitaplikSiniri();
                    if (k < 0) k *= 0.35f;
                    if (k > son) k = son + (k - son) * 0.35f;
                    mKitKaydir.snapTo(k);
                    return true;
                }
                if (mYatay) {
                    float s = mIlkSayfa - dx / getWidth();
                    float son = sayfaSayisi() - 1;
                    if (s < 0) s *= 0.3f;
                    if (s > son) s = son + (s - son) * 0.3f;
                    mSayfa.snapTo(s);
                } else if (dy > 0 && mDuzen.value() < 0.5f) {
                    mArama.snapTo(Math.min(1f, dy / (240 * u)));
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                removeCallbacks(mUzunBas);
                if (mHiz != null) {
                    mHiz.addMovement(e);
                    mHiz.computeCurrentVelocity(1000);
                }
                EvModeli.Oge o = mDokunulan;
                if (o != null && mHal.get(o) != null) mHal.get(o).bas.animateTo(0f);
                EvModeli.Uygulama dokApp = mDokunulanDok;
                mDokunulanDok = null;
                invalidateKatmanlar();
                if (mTasinan != null) {
                    EvModeli.Oge t = mTasinan;
                    Hal h = mHal.get(t);
                    float w = (t.en - 1) * mHucreW + mIkon;
                    h.x.snapTo(mTasX - w / 2f);
                    h.y.snapTo(mTasY - w / 2f);
                    mTasinan = null;
                    hucreYeri(t, mHucre);
                    h.x.animateTo(mHucre.left);
                    h.y.animateTo(mHucre.top);
                    return true;
                }
                if (mUzun) return true;
                if (mYiginKay != null) {
                    EvModeli.Oge yo = mYiginKay;
                    mYiginKay = null;
                    yiginBirak(yo);
                    return true;
                }
                if (mKaydi) {
                    if (mAcilan != null) {
                        if (mAc.value() < 0.85f) uygulamaKapat();
                        else mAc.animateTo(1f);
                        return true;
                    }
                    if (mSheet.value() > 0.5f && mSheetTur == SHEET_WIDGET && mEvi != null && !mYatay) {
                        float vy = mHiz == null ? 0 : -mHiz.getYVelocity();
                        float hedef = Math.max(0f, Math.min(galeriSiniri(), mGaleriKaydir.value() + vy * 0.28f));
                        mGaleriKaydir.kick(vy);
                        mGaleriKaydir.animateTo(hedef);
                        return true;
                    }
                    if (mArama.value() > 0.01f && mKlasor.value() < 0.5f) {
                        mArama.animateTo(mArama.value() > 0.35f ? 1f : 0f);
                        return true;
                    }
                    if (!mYatay && kitaplikMi(Math.round(mSayfa.value()))) {
                        float vy = mHiz == null ? 0 : -mHiz.getYVelocity();
                        float hedef = Math.max(0f, Math.min(kitaplikSiniri(), mKitKaydir.value() + vy * 0.28f));
                        mKitKaydir.kick(vy);
                        mKitKaydir.animateTo(hedef);
                        return true;
                    }
                    if (mYatay) {
                        float v = mHiz == null ? 0 : -mHiz.getXVelocity() / getWidth();
                        int hedef = Math.round(mSayfa.value() + v * 0.22f);
                        hedef = Math.max(0, Math.min(sayfaSayisi() - 1, hedef));
                        if (Math.abs(v) > 0.4f && hedef == Math.round(mIlkSayfa)) {
                            hedef = Math.max(0, Math.min(sayfaSayisi() - 1, Math.round(mIlkSayfa) + (v > 0 ? 1 : -1)));
                        }
                        mSayfaHedef = hedef;
                        mSayfa.kick(v);
                        mSayfa.animateTo(hedef);
                    }
                    return true;
                }
                if (e.getActionMasked() == MotionEvent.ACTION_CANCEL) return true;
                dokunma(x, y, o, dokApp);
                return true;
            }
            default:
                return true;
        }
    }

    private void dokunma(float x, float y, EvModeli.Oge o, EvModeli.Uygulama dokApp) {
        if (mAcilan != null) {
            uygulamaKapat();
            return;
        }
        if (mSheet.value() > 0.5f) {
            if (!sheetDokun(x, y)) mSheet.animateTo(0f);
            return;
        }
        if (mArama.value() > 0.5f) {
            if (!aramaDokun(x, y)) mArama.animateTo(0f);
            return;
        }
        if (mKlasor.value() > 0.5f) {
            RectF r = mKlasorCam.sekil();
            if (r.contains(x, y)) {
                float hw = (r.width() - 24 * u) / 3f;
                int i = (int) ((x - r.left - 12 * u) / hw) + 3 * (int) ((y - r.top - 24 * u) / (96 * u));
                if (i >= 0 && i < mAcikKlasor.klasor.size()) {
                    float cx = r.left + 12 * u + (i % 3) * hw + hw / 2f;
                    float cy = r.top + 24 * u + (i / 3) * 96 * u + 31 * u;
                    uygulamaAc(mAcikKlasor.klasor.get(i), new RectF(cx - 31 * u, cy - 31 * u, cx + 31 * u,
                            cy + 31 * u));
                }
                return;
            }
            mKlasor.animateTo(0f);
            return;
        }
        if (mDuzen.value() > 0.5f) {
            if (mBittiCam.sekil().contains(x, y)) {
                duzenKapat();
                return;
            }
            if (mDuzenleCam.sekil().contains(x, y)) {
                View capa = new View(getContext());
                RectF r = mDuzenleCam.sekil();
                LayoutParams lp = new LayoutParams(Math.round(r.width()), Math.round(r.height()));
                lp.leftMargin = Math.round(r.left);
                lp.topMargin = Math.round(r.top);
                addView(capa, lp);
                List<ParcaMenu.Oge> m = new ArrayList<>();
                m.add(new ParcaMenu.Oge("Widget ekle").sembol(ParcaSembol.ARTI_DAIRE).eylem(() -> {
                    mSheetTur = SHEET_WIDGET;
                galeriSifirla();
                    mSheet.animateTo(1f);
                }));
                m.add(new ParcaMenu.Oge("Özelleştir").sembol(ParcaSembol.KALEM).eylem(() -> {
                    mSheetTur = SHEET_OZEL;
                    mSheet.animateTo(1f);
                }));
                capa.post(() -> {
                    ParcaMenu.goster(capa, this, m, null, true);
                    postDelayed(() -> removeView(capa), 600);
                });
                return;
            }
            if (o != null) {
                Hal h = mHal.get(o);
                ogeYeri(o, h, mR);
                if (Math.hypot(x - mR.left, y - mR.top) < 20 * u) kaldir(o);
                return;
            }
            duzenKapat();
            return;
        }
        if (mAraCam.getVisibility() == VISIBLE && mAraCam.sekil().contains(x, y)) {
            mArama.animateTo(1f);
            return;
        }
        if (dokApp != null) {
            float ikon = 62 * u;
            float bos = (mDokR.width() - 4 * ikon) / 5f;
            int i = mM.dok.indexOf(dokApp);
            float lx = mDokR.left + bos + i * (ikon + bos);
            uygulamaAc(dokApp, new RectF(lx, mDokR.centerY() - ikon / 2f, lx + ikon, mDokR.centerY() + ikon / 2f));
            return;
        }
        if (o == null) {
            if (kitaplikMi(Math.round(mSayfa.value()))) kitaplikDokun(x, y);
            return;
        }
        Hal h = mHal.get(o);
        ogeYeri(o, h, mR);
        if (o.klasorMu()) {
            mAcikKlasor = o;
            mKlasorKaynak.set(mR);
            mKlasor.animateTo(1f);
            LoxyHaptics.tick(this);
        } else if (o.uygulama != null) {
            uygulamaAc(o.uygulama, new RectF(mR));
        } else if (o.widget != null) {
            widgetDokun(o, x, y);
        }
    }

    // ------------------------------------------------------------------ Loxy's own widgets: data, time, taps

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        mVeri.ekle(mVeriDinleyici);
        post(mWidgetTik);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(mWidgetTik);
        mVeri.cikar(mVeriDinleyici);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onVisibilityChanged(View degisen, int gorunurluk) {
        super.onVisibilityChanged(degisen, gorunurluk);
        removeCallbacks(mWidgetTik);
        if (gorunurluk == VISIBLE && isAttachedToWindow()) post(mWidgetTik);
    }

    private void veriDegisti() {
        rozetOku();
        akilliDondur();
        invalidateKatmanlar();
        removeCallbacks(mWidgetTik);
        post(mWidgetTik);
    }

    /** Draws the widgets again and waits as long as the most impatient one allows. */
    private void widgetTik() {
        removeCallbacks(mWidgetTik);
        if (mM == null || !isShown()) return;
        long en = Long.MAX_VALUE;
        int sayfa = Math.round(mSayfa.value());
        // only the page on screen and its neighbours
        for (int i = Math.max(0, sayfa - 1); i <= Math.min(sayfaSayisi() - 1, sayfa + 1); i++) {
            List<EvModeli.Oge> l = bugunMu(i) ? mBugun : evSayfasi(i) >= 0 ? mM.sayfalar.get(evSayfasi(i)) : null;
            if (l == null) continue;
            for (EvModeli.Oge o : l) {
                if (o.widget != null) en = Math.min(en, mW.yenilemeMs(o));
            }
        }
        if (en == Long.MAX_VALUE) return;
        invalidateKatmanlar();
        postDelayed(mWidgetTik, Math.max(16, en + 5));
    }

    /** Carries out what a tap on one of Loxy's own widgets means there. */
    private void widgetDokun(EvModeli.Oge o, float x, float y) {
        EvWidgetCizici.Eylem e = mW.dokun(o, x, y);
        if (e == null || e.tur == EvWidgetCizici.Eylem.Tur.HIC) return;
        LoxyHaptics.tick(this);
        switch (e.tur) {
            case AC:
                try {
                    Intent i = new Intent(e.niyet);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    getContext().startActivity(i);
                } catch (android.content.ActivityNotFoundException | SecurityException hata) {
                    // nothing on the phone opens it: the tap stays a tick
                }
                break;
            case BEKLEYEN:
                try {
                    e.bekleyen.send();
                } catch (android.app.PendingIntent.CanceledException hata) {
                    // the player dropped its activity
                }
                break;
            case IZIN:
                if (getContext() instanceof android.app.Activity) {
                    ((android.app.Activity) getContext()).requestPermissions(e.izinler, IZIN_ISTEGI);
                }
                break;
            case MUZIK_OYNAT:
                mVeri.muzik.oynatDuraklat();
                break;
            case MUZIK_ILERI:
                mVeri.muzik.sonraki();
                break;
            case MUZIK_GERI:
                mVeri.muzik.onceki();
                break;
            case MUZIK_GIT:
                mVeri.muzik.git(e.oran);
                break;
            case FOTO_SONRAKI:
                mVeri.foto.sonraki();
                break;
            case HAVA_YENILE:
                mVeri.hava.yenile();
                break;
            case NOT_ISARETLE:
                mVeri.notlar.isaretle(e.kimlik, e.deger);
                break;
            case NOT_SAYFASI:
                notSayfasiAc();
                break;
            case BILDIRIM_AC:
                for (EvBildirim.Bildirim b : mVeri.bildirim.liste()) {
                    if (b.anahtar.equals(e.anahtar)) {
                        mVeri.bildirim.ac(b);
                        break;
                    }
                }
                break;
            case BILDIRIM_IZNI:
                EvBildirim.izinIste(getContext());
                break;
            case SISTEM_DEGISTIR: {
                EvSistem.Anahtar a = EvSistem.Anahtar.values()[(int) e.kimlik];
                mVeri.sistem.degistir(a);
                break;
            }
            case PARLAKLIK: {
                android.app.Activity ak = getContext() instanceof android.app.Activity
                        ? (android.app.Activity) getContext() : null;
                mVeri.sistem.parlaklikAyarla(e.oran, ak == null ? null : ak.getWindow());
                invalidateKatmanlar();
                break;
            }
            case SES:
                mVeri.sistem.sesAyarla(e.oran);
                invalidateKatmanlar();
                break;
            default:
                break;
        }
    }

    /** The request code the host activity sees for widget permissions ({@link #izinSonucu}). */
    public static final int IZIN_ISTEGI = 0x4C5A;

    /** The opening transition took [a]'s icon (null: give it back). */
    public void ikonGizle(EvModeli.Uygulama a) {
        mGizliIkon = a;
        invalidateKatmanlar();
    }

    /** The home's spring {stiffness, damping} (the user's animation settings). */
    public float[] yay() {
        return mA.yay();
    }

    /** The visible corner of an app icon on this home (px), for the opening window to start from. */
    public float ikonKosesi() {
        return ikonKose(new RectF(0, 0, mIkon, mIkon));
    }

    /** The host forwards the permission answer: the sources read again with what was granted. */
    public void izinSonucu() {
        mVeri.izinDegisti();
        invalidateKatmanlar();
    }

    private void notSayfasiAc() {
        for (int i = 0; i < getChildCount(); i++) {
            if (getChildAt(i) instanceof EvNotSayfasi) return;
        }
        EvNotSayfasi s = new EvNotSayfasi(getContext(), mVeri);
        addView(s, new LayoutParams(-1, -1));
        s.setKapaninca(() -> post(() -> removeView(s)));
        s.post(s::ac);
    }

    private void kitaplikDokun(float x, float y) {
        int k = 0;
        for (Map.Entry<String, List<EvModeli.Uygulama>> e : mM.kategoriler.entrySet()) {
            if (k >= mKitaplikCam.size()) break;
            kitaplikKutusu(k, mR);
            if (mR.contains(x, y)) {
                float g = mR.width();
                float p = g * 0.1f;
                float buyuk = (g - 3 * p) / 2f;
                int i = (x > mR.left + p + buyuk ? 1 : 0) + (y > mR.top + p + buyuk ? 2 : 0);
                List<EvModeli.Uygulama> l = e.getValue();
                if (i < 3 && i < l.size()) {
                    float ix = mR.left + p + (i % 2) * (buyuk + p);
                    float iy = mR.top + p + (i / 2) * (buyuk + p);
                    uygulamaAc(l.get(i), new RectF(ix, iy, ix + buyuk, iy + buyuk));
                } else {
                    // the minis open the category like a folder
                    EvModeli.Oge f = new EvModeli.Oge();
                    f.klasorAdi = e.getKey();
                    f.klasor = l.subList(0, Math.min(9, l.size()));
                    mAcikKlasor = f;
                    mKlasorKaynak.set(mR);
                    mKlasor.animateTo(1f);
                }
                return;
            }
            k++;
        }
    }

    // ------------------------------------------------------------------ for Stüdyo's offscreen check

    /** Jumps to a state to be seen: 0 rest, 1 edit, 2 folder, 3 search, 4 library, 5 today, 6 app open, 7 customise sheet, 8 widget sheet. */
    public void durum(int d) {
        switch (d) {
            case 1:
                mDuzen.snapTo(1f);
                mTitreme.snapTo(1f);
                break;
            case 2:
                for (EvModeli.Oge o : mM.sayfalar.get(0)) {
                    if (o.klasorMu()) {
                        mAcikKlasor = o;
                        hucreYeri(o, mKlasorKaynak);
                        mKlasor.snapTo(1f);
                    }
                }
                break;
            case 3:
                mArama.snapTo(1f);
                break;
            case 4:
                mSayfa.snapTo(sayfaSayisi() - 1);
                break;
            case 5:
                mSayfa.snapTo(0);
                break;
            case 6:
                if (!mM.dok.isEmpty()) {
                    mAcilan = mM.dok.get(0);
                    mAcKaynak.set(mDokR.left + 10 * u, mDokR.centerY() - 31 * u, mDokR.left + 72 * u,
                            mDokR.centerY() + 31 * u);
                    mAc.snapTo(0.55f);
                }
                break;
            case 7:
                mSheetTur = SHEET_OZEL;
                mSheet.snapTo(1f);
                break;
            case 8:
                mSheetTur = SHEET_WIDGET;
                galeriSifirla();
                mSheet.snapTo(1f);
                break;
            default:
                break;
        }
        yerlestir();
    }

    // ------------------------------------------------------------------ small helpers

    private void sembol(Canvas c, ParcaSembol s, float cx, float cy, float boy, int renk, float a) {
        s.setBounds(Math.round(cx - boy / 2f), Math.round(cy - boy / 2f), Math.round(cx + boy / 2f),
                Math.round(cy + boy / 2f));
        s.setTint(renk);
        s.setAlpha(Math.round(255 * Math.max(0f, Math.min(1f, a))));
        s.draw(c);
        s.setAlpha(255);
    }

    private void yazi(Canvas c, String s, float x, float y, float boy, int agirlik, int renk, float a,
            Paint.Align h) {
        mYazi.setTypeface(ParcaYazi.yuz(agirlik));
        mYazi.setTextSize(boy);
        mYazi.setTextAlign(h);
        mYazi.setColor(renk);
        mYazi.setAlpha(Math.round((renk >>> 24) * Math.max(0f, Math.min(1f, a))));
        c.drawText(s, x, y, mYazi);
    }

    @SuppressWarnings("unused")
    private static ParcaIkonKutusu yedek(int sembol) {
        return new ParcaIkonKutusu(sembol, com.loxy.common.LoxyColors.GRAY);
    }
}
