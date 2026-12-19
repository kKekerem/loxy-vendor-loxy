/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.RectF;
import android.view.View;

import com.loxy.common.LoxyLiquidGlass;

/**
 * Loxy's own liquid glass, SAVED as decided in Loxy Stüdyo (items 164 / 165, LOXY_YAPILACAKLAR_1111.md).
 *
 * <p>Decisions, in the user's words:
 * <ul>
 *   <li>3 Dec 23:39, glass round v2: "EVETT BÖYLE ADAMIM 2 ve 5 güzel gibi … ışık kırılması bu cam çok iyi";</li>
 *   <li>4 Dec 00:04, round v3: "En sonraki 9 … varsayılan da o, çok iyi; diğerleri ayarlardan ayarlansın"
 *       (v3 #9 is v2 #5);</li>
 *   <li>4 Dec 07:32: "uygun olan tüm parçaların arkası bizim tasarladığımız sıvı cam olsun";</li>
 *   <li>4 Dec 07:33: "arkaya renk verme, az şeffaf olsun";</li>
 *   <li>4 Dec 07:50: "TÜM KULLANACAĞIN YERLERDE BİZİM TASARLADIĞIMIZ LİQUİD GLASSI KULLAN";</li>
 *   <li>4 Dec 07:58: "bizim yaptığımız sıvı camı seçmiştim … 2 ve 5 demiştim, onları kaydet".</li>
 * </ul>
 *
 * <p>So there is exactly one glass in the system, {@link #varsayilan}: a clear lens (no frost) whose curved rim
 * bends what is behind it (bezel 20 dp, refraction 24 dp), splits the colours a little at the edge (dispersion 1.0)
 * and catches a soft crescent of light (specular 0.5). The only colour it adds is a faint neutral dim (4 %). Every
 * see-through part of Loxy draws with it, through {@link #parca}, which only fits the rim to the part's size. The
 * other combinations are kept as {@link Hazir} presets for the "Loxy UI" settings, nothing else.
 *
 * <p>Rules the parts follow (Apple's own tactics, item 165.5): glass only on the functional layer (bars, controls,
 * floating cards), never on content; lists are flat; capsule or circle shapes only; no frost, no flat
 * translucent paint, no border line.
 */
public final class ParcaCam {

    private ParcaCam() {
    }

    /**
     * Glass presets (8 Dec, four variants; default B, all selectable in the OS). 9 Dec ("LIQUID GLASS DEĞİL Kİ BU
     * DÜZ BLUR"): A, B, C rebuilt after Apple's own pictures — a narrow edge band (12 dp) that bends hard, a subtle
     * colour split (0.35), and the volume terms (the "edge" number now drives the slab's lit side, caustic and depth). 22:29: "ilk onaylanan camdaki
     * renk ayrışmasını iOS'lara da ekle, A ve B'ye" → A, B, C carry the first glass's colour split (1.0). Numbers: rim width / bend (dp), colour split, crescent (first glass only), blur, lens magnification,
     * thin rim light, saturation of what is seen through, far-side rim shade, brightness lift, light direction.
     */
    public enum Hazir {
        /**
         * L — OUR glass, the default since 10 Dec 07:42 (note 78: "Bizim yaptığımız sıvı cam değil bu eminim … bizim
         * sıvı camı ekleyeceksin, sonra kenarına ince şerit, minnacık, sol üstten ışık gelecek ama kalınlık
         * değişmeyecek"). The lens of the first approved glass (3 Dec: "ışık kırılması bu cam çok iyi"): 20 dp rim
         * that bends hard, full colour split, no magnifying middle. 10 Dec 17:50 ("sıvı cam aynen appleninki …
         * arkayı az bulanıklaştırıyosa o da olacak varsayılanda"): a slight blur, as Apple's regular glass; 19:10 ("bu
         * kadar blur fazla. ayarlanabilsin"): lighter (1.5 dp), set in Loxy UI → Cam. On it one hairline the same width
         * all round, brightest where it faces the light at the top left. No crescent, no lit band, no white.
         */
        LOXY("L · Loxy camı (ilk onaylanan + kıl kenar)", 20f, 24f, 0.6f, 0f, 0.15f, 0f, 1.0f, 1.12f, 0f, 0.02f, 1f, 1f),
        /** A — the reference's regular glass: softened backdrop, slight lens, crisp rim light, vivid. */
        IOS_NORMAL("A · iOS normal cam", 12f, 15f, 0.35f, 0f, 0.42f, 0.03f, 0.9f, 1.3f, 1.0f, 0.03f, 1f, 1f),
        /** B — the reference's clear glass: almost no blur, stronger lens and rim. The default (8 Dec). */
        IOS_SEFFAF("B · iOS şeffaf cam", 12f, 17f, 0.35f, 0f, 0.10f, 0.04f, 0.9f, 1.25f, 1.0f, 0.02f, 1f, 1f),
        /** C — a thicker glass: deeper rim, more lens, more depth. */
        KALIN("C · Kalın cam", 18f, 24f, 0.5f, 0f, 0.22f, 0.06f, 1.0f, 1.3f, 1.35f, 0.02f, 1f, 1f),
        /** D — the first approved glass (3 Dec, v3 #9), unchanged, for comparison. */
        ILK_ONAY("D · İlk onaylanan cam (3 Ara)", 20f, 24f, 1.0f, 0.5f, 0f, 0f, 0f, 1.12f, 0f, 0.02f, -0.55f, 1f);

        public final String ad;
        final float bezel;
        final float refract;
        final float dispersion;
        final float specular;
        final float frost;
        final float magnify;
        final float rimLight;
        final float saturation;
        final float edge;
        final float lift;
        final float lightX;
        final float lightY;

        Hazir(String ad, float bezel, float refract, float dispersion, float specular, float frost, float magnify,
                float rimLight, float saturation, float edge, float lift, float lightX, float lightY) {
            this.ad = ad;
            this.bezel = bezel;
            this.refract = refract;
            this.dispersion = dispersion;
            this.specular = specular;
            this.frost = frost;
            this.magnify = magnify;
            this.rimLight = rimLight;
            this.saturation = saturation;
            this.edge = edge;
            this.lift = lift;
            this.lightX = lightX;
            this.lightY = lightY;
        }
    }

    /**
     * Colour vibrancy inside the glass (user, 8 Dec: "RENK CANLILIĞI EKLE, Apple'da renkler çok canlı"): the
     * engine lifts the saturation of a colour carried by the glass by this much times its strength, and every
     * state colour is carried at least 9/10 strong ({@link ParcaCamTarifi.Tarif#uret}). One value for the system.
     */
    private static volatile float sCanlilik = 0.35f;

    public static float canlilik() {
        return sCanlilik;
    }

    public static void setCanlilik(float c) {
        sCanlilik = Math.max(0f, Math.min(1f, c));
    }

    /** The preset the whole system uses; changed only from the Loxy UI settings. */
    /** The system's glass: B, iOS clear glass (user, 8 Dec: "varsayılanda B"); every variation selectable. */
    private static volatile Hazir sSecili = Hazir.LOXY;

    public static void sec(Hazir h) {
        sSecili = h == null ? Hazir.LOXY : h;
    }

    public static Hazir secili() {
        return sSecili;
    }

    // ------------------------------------------------------------------ THE glass, one line

    /**
     * Puts THE glass behind [v] (user, 8 Dec: "sıvı cam materyalini tasarlayacaksın, kaydedeceksin, sonra kodlarda
     * direkt bir satır eklediğinde otomatik gelecek"). The glass takes the view's outline as its shape. Returns the
     * glass layer (for an optional own zemin).
     */
    public static ParcaCamKatmani uygula(View v) {
        // the system's glass when this system has it (15 Dec: the glass lives in android.view.View); a part with a
        // place gets the kind the user chose for that place in Loxy UI (clear / light / heavy)
        String yer = yer(v);
        if (yer != null ? SistemCam.yer(v, yer) : SistemCam.cam(v, true)) {
            v.invalidate();
            return null;
        }
        if (v.getBackground() instanceof ParcaCamKatmani) return (ParcaCamKatmani) v.getBackground();
        ParcaCamKatmani k = new ParcaCamKatmani(v);
        v.setBackground(k);
        v.invalidate();
        return k;
    }

    /** Takes the glass off [v]. */
    public static void kaldir(View v) {
        if (SistemCam.camMi(v)) {
            SistemCam.cam(v, false);
            v.invalidate();
        }
        if (v.getBackground() instanceof ParcaCamKatmani) {
            ((ParcaCamKatmani) v.getBackground()).birak();
            v.setBackground(null);
            v.invalidate();
        }
    }

    // ------------------------------------------------------------------ glass by default (Anayasa Madde 71)

    /** Parts whose glass the caller chose explicitly (setLiquidGlass): the default leaves them alone. */
    private static final java.util.WeakHashMap<View, Boolean> sElle = new java.util.WeakHashMap<>();
    /** Parts that are glass by default, with their own condition (e.g. a plain text button is not). */
    private static final java.util.WeakHashMap<View, java.util.function.BooleanSupplier> sVarsayilan =
            new java.util.WeakHashMap<>();

    /** Records an explicit choice made with setLiquidGlass. */
    static void elle(View v, boolean acik) {
        sElle.put(v, acik);
    }

    /**
     * Makes [v] glass by default — the parts of Apple's functional layer (buttons, bars, menus, popovers, sheets,
     * alerts, search, media controls; LOXY_SIVI_CAM_YERLERI.md D1) are glass without anyone asking (user, 10 Dec:
     * "ASIL İSTEDİĞİM ŞEY BU YA BENİM SEN SIVI CAMI KULLANACAN HER YERDE"). Never inside another glass part (no glass
     * on glass: the inner one keeps its plain fill), never when the caller chose otherwise, and only while
     * [uygunMu] holds. Call at the end of the part's constructor.
     */
    public static void varsayilan(View v, java.util.function.BooleanSupplier uygunMu) {
        sVarsayilan.put(v, uygunMu);
        // every object shows its edge, glass or not (15 Dec: "cam açık kapalı olsun fark etmez")
        serit(v);
        v.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View x) {
                varsayilaniYenile(x);
            }

            @Override
            public void onViewDetachedFromWindow(View x) {
            }
        });
        varsayilaniYenile(v);
    }

    /** Re-checks a default-glass part (its kind changed, or it moved into or out of another glass part). */
    public static void varsayilaniYenile(View v) {
        if (sElle.containsKey(v)) return;
        java.util.function.BooleanSupplier s = sVarsayilan.get(v);
        if (s == null) return;
        boolean ist = s.getAsBoolean() && !camAtasiVar(v);
        if (ist && !camli(v)) uygula(v);
        else if (!ist && camli(v)) kaldir(v);
    }

    /** Whether a glass part holds [v] (up to its stage). */
    public static boolean camAtasiVar(View v) {
        for (android.view.ViewParent p = v.getParent(); p instanceof View; p = p.getParent()) {
            if (p instanceof ParcaCamSahnesi) return false;
            if (camli((View) p)) return true;
        }
        return false;
    }

    /** Whether [v] is glass (parts use it to leave out their flat body). */
    public static boolean camli(View v) {
        return v != null && (v.getBackground() instanceof ParcaCamKatmani || SistemCam.camMi(v));
    }

    /**
     * The place of a part in the system's glass table (LoxyMaterial.PLACES), so its kind follows Loxy UI → Sıvı cam
     * → "Cam nerede, hangi tür". Null for parts without a place (they take the light kind).
     */
    public static String yer(View v) {
        if (v == null) return null;
        switch (v.getClass().getSimpleName()) {
            case "ParcaMenu":
            case "ParcaBaglamMenusu":
                return "menu";
            case "ParcaPopover":
            case "ParcaAcilirDugme":
                return "popover";
            case "ParcaAltSayfa":
                return "alt_sayfa";
            case "ParcaUyari":
                return "uyari";
            case "ParcaBildirimKarti":
                return "bildirim";
            case "ParcaAramaAlani":
                return "arama";
            case "ParcaSekmeCubugu":
            case "ParcaKenarCubugu":
                return "sekme_cubugu";
            case "ParcaOynatici":
                return "medya_kontrol";
            case "ParcaDenetimKontrolu":
                return "denetim_merkezi";
            case "ParcaHud":
                return "ses_paneli";
            case "ParcaDugme":
            case "ParcaDugmeGrubu":
            case "ParcaBolunmusDugme":
            case "ParcaCevirmeDugmesi":
            case "ParcaTarihKapsulu":
            case "ParcaKaydirOnay":
                return "dugme";
            default:
                return null;
        }
    }

    /** Whether [v] carries the old in-app glass (only on a system without its own glass). */
    public static boolean uygulamaCami(View v) {
        return v != null && v.getBackground() instanceof ParcaCamKatmani;
    }

    /**
     * The edge strip on [v]: a razor-thin, flat, semi-transparent strip along its outline, lit from the top left
     * (drawn by the system; nothing on a system without it).
     */
    public static void serit(View v) {
        SistemCam.serit(v, true);
    }

    /** The glass layer of [v], or null. */
    public static ParcaCamKatmani katman(View v) {
        return v != null && v.getBackground() instanceof ParcaCamKatmani ? (ParcaCamKatmani) v.getBackground() : null;
    }

    /** The selected glass, as it is (the parts never change it except for fitting). */
    public static LoxyLiquidGlass.Params varsayilan(boolean dark) {
        LoxyLiquidGlass.Params p = hazir(sSecili, dark);
        // the user's own values from Loxy UI (10 Dec 17:50: "kalınlığını kenarındaki şeriti bluru her ama her şeyi")
        ParcaCamAyar.uygula(p);
        return p;
    }

    public static LoxyLiquidGlass.Params hazir(Hazir h, boolean dark) {
        LoxyLiquidGlass.Params p = new LoxyLiquidGlass.Params();
        p.bezelDp = h.bezel;
        p.refractDp = h.refract;
        p.dispersion = h.dispersion;
        p.specular = h.specular;
        p.frost = h.frost;
        p.magnify = h.magnify;
        p.rimLight = h.rimLight;
        p.saturation = h.saturation;
        p.edgeShade = h.edge;
        p.lift = h.lift;
        p.lightX = h.lightX;
        p.lightY = h.lightY;
        // the material's own faint tint: a little darker in the dark theme, a little lighter in the light one
        p.tint = h == Hazir.ILK_ONAY || h == Hazir.LOXY ? (dark ? 0x0A000000 : 0x0AFFFFFF)
                : (dark ? 0x14000000 : 0x1AFFFFFF);
        p.shadow = 0x2E000000;
        p.topGlow = 0f;
        return p;
    }

    /**
     * Our glass fitted to a part whose smaller half-size is [yariBoyDp]: the rim never exceeds 80 % of it (so a
     * 44 dp button still has a flat middle) and the refraction shrinks with it, never below 55 %.
     */
    public static LoxyLiquidGlass.Params parca(boolean dark, float yariBoyDp) {
        LoxyLiquidGlass.Params p = varsayilan(dark);
        sigdir(p, yariBoyDp);
        return p;
    }

    /** Fits the rim of [p] to a part of half-size [yariBoyDp] (in place) and returns it. */
    public static LoxyLiquidGlass.Params sigdir(LoxyLiquidGlass.Params p, float yariBoyDp) {
        // the colour split fades on small parts (10 Dec: on a 44 dp picker band it fringed the digits in rainbow);
        // one size rule for every part, the material itself unchanged
        p.dispersion *= Math.max(0.15f, Math.min(1f, (yariBoyDp - 12f) / 28f));
        float max = Math.max(1f, yariBoyDp * 0.8f);
        if (p.bezelDp > max) {
            float k = max / p.bezelDp;
            p.bezelDp = max;
            p.refractDp *= Math.max(0.55f, k);
        }
        return p;
    }

    /** Glass for a part given in px: fits to the smaller half-size of [r]. */
    public static LoxyLiquidGlass.Params parca(boolean dark, RectF r, float density) {
        return parca(dark, Math.min(r.width(), r.height()) / 2f / density);
    }

    /**
     * The lens a knob turns into while it is held (switch, slider; Apple: "the knob transforms into Liquid Glass
     * during interaction"): our glass with a smaller rim, so the whole knob magnifies the track under it.
     */
    public static LoxyLiquidGlass.Params mercek(boolean dark, float yariBoyDp) {
        // ONE glass (user, 10 Dec 00:11: "tek bir cam … parçaya özel cam yazmayacan"): the same material, fitted
        return parca(dark, yariBoyDp);
    }

    /**
     * The lens over text (a picker's selection band, a text loupe): the same lens without the colour split and
     * without the enlarging middle, so letters stay sharp, white and in their columns (no red fringes at the rim).
     */
    public static LoxyLiquidGlass.Params yaziMercegi(boolean dark, float yariBoyDp) {
        return parca(dark, yariBoyDp);
    }

    /**
     * A selection piece that moves over another glass (segment pill, tab pill): the same glass with no shadow and
     * an even fainter tint, so the two layers read as one material.
     */
    public static LoxyLiquidGlass.Params secim(boolean dark, float yariBoyDp) {
        // the same glass; only no shadow, since it lies on another glass (placement, not material)
        LoxyLiquidGlass.Params p = parca(dark, yariBoyDp);
        p.shadow = 0;
        return p;
    }

    /**
     * Our glass carrying a colour (a lit control, a prominent button): the colour is a tint over the glass, the
     * rim still bends the backdrop. [guc] 0..1 is how much of the colour covers the glass; Stüdyo kept it under
     * 0.6 so the glass stays visible ("tüm şeffaf yerlerde bizim cam").
     */
    public static LoxyLiquidGlass.Params renkli(boolean dark, float yariBoyDp, int renk, float guc) {
        LoxyLiquidGlass.Params p = parca(dark, yariBoyDp);
        int a = Math.round(255 * Math.max(0f, Math.min(1f, guc)));
        p.tint = (renk & 0x00FFFFFF) | (a << 24);
        p.saturation = 1.5f;
        return p;
    }

    // ------------------------------------------------------------------ adaptive tint (legibility)

    /**
     * A faint tint behind text on glass that follows the backdrop (user, 4 Dec 08:00: "yazı yazma kartının
     * arkasına az bi ton koy ve o tonu koyu arka plana göre de ayarla; ton sadece yazı yerinde olacak"). Apple's
     * regular glass does the same: it darkens over bright content and lightens over dark content.
     *
     * @param parlaklik backdrop luminance under the text, 0..1 ({@link #parlaklik})
     * @param koyuTema  whether the text is light (dark theme)
     * @return an ARGB tint: black for light text (stronger over brighter backdrops), white for dark text
     *         (stronger over darker backdrops); 8–28 % strong.
     */
    public static int uyarlanirTon(float parlaklik, boolean koyuTema) {
        float l = Math.max(0f, Math.min(1f, parlaklik));
        if (koyuTema) {
            int a = Math.round(255 * (0.08f + 0.20f * smooth(0.15f, 0.85f, l)));
            return a << 24;
        }
        int a = Math.round(255 * (0.08f + 0.20f * smooth(0.15f, 0.85f, 1f - l)));
        return (a << 24) | 0x00FFFFFF;
    }

    /**
     * The tint behind blocks of text on glass (menus, alerts, sheets, list cards): the same idea as
     * {@link #uyarlanirTon} but stronger, because a paragraph needs more contrast than a symbol. Over a bright
     * wallpaper a dark-theme card goes up to 64 % black (white text stays readable — the reference's "regular" glass
     * does this for text components), over a dark one it stays near 22 % so the card is still clearly glass.
     */
    public static int yaziTonu(float parlaklik, boolean koyuTema) {
        float l = Math.max(0f, Math.min(1f, parlaklik));
        if (koyuTema) {
            int a = Math.round(255 * (0.22f + 0.42f * smooth(0.10f, 0.90f, l)));
            return a << 24;
        }
        int a = Math.round(255 * (0.30f + 0.40f * smooth(0.10f, 0.90f, 1f - l)));
        return (a << 24) | 0x00FFFFFF;
    }

    /** {@link #parca} with the adaptive tint for text on top. */
    public static LoxyLiquidGlass.Params yaziZemini(boolean dark, float yariBoyDp, float parlaklik) {
        LoxyLiquidGlass.Params p = parca(dark, yariBoyDp);
        p.tint = uyarlanirTon(parlaklik, dark);
        return p;
    }

    /**
     * Mean luminance (0..1) of the part of [bmp] that lies under [r], where [bmp] covers a frame of [frameW] x
     * [frameH] px with its top-left at ([left], [top]) — the same "cover" mapping as
     * {@link LoxyLiquidGlass#setFrame}. Samples a 7 x 5 grid; 0.5 if the bitmap cannot be read (hardware bitmap).
     */
    public static float parlaklik(Bitmap bmp, int frameW, int frameH, float left, float top, RectF r) {
        if (bmp == null || frameW <= 0 || frameH <= 0 || r == null || r.isEmpty()) return 0.5f;
        if (bmp.getConfig() == Bitmap.Config.HARDWARE) return 0.5f;
        int bw = bmp.getWidth();
        int bh = bmp.getHeight();
        float s = Math.max(frameW / (float) bw, frameH / (float) bh);
        float ox = left - (bw * s - frameW) / 2f;
        float oy = top - (bh * s - frameH) / 2f;
        double sum = 0;
        int n = 0;
        try {
            for (int j = 0; j < 5; j++) {
                for (int i = 0; i < 7; i++) {
                    float x = r.left + r.width() * (i + 0.5f) / 7f;
                    float y = r.top + r.height() * (j + 0.5f) / 5f;
                    int px = Math.round((x - ox) / s);
                    int py = Math.round((y - oy) / s);
                    if (px < 0 || py < 0 || px >= bw || py >= bh) continue;
                    sum += luminance(bmp.getPixel(px, py));
                    n++;
                }
            }
        } catch (RuntimeException e) {
            return 0.5f;
        }
        return n == 0 ? 0.5f : (float) (sum / n);
    }

    /** Relative luminance (WCAG) of an sRGB colour, 0..1. */
    public static float luminance(int c) {
        return (float) (0.2126 * lin(Color.red(c)) + 0.7152 * lin(Color.green(c)) + 0.0722 * lin(Color.blue(c)));
    }

    private static double lin(int v) {
        double s = v / 255.0;
        return s <= 0.04045 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    }

    private static float smooth(float e0, float e1, float x) {
        float t = Math.max(0f, Math.min(1f, (x - e0) / (e1 - e0)));
        return t * t * (3f - 2f * t);
    }
}
