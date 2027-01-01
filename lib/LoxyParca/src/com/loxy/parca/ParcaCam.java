/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.view.View;
import android.view.ViewParent;

import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;

/**
 * Which parts are glass, and where. What glass looks like is not known here: the system draws it
 * ({@code android.view.View}, {@link SistemCam}), with the numbers of the one glass file (item 421,
 * {@link com.loxy.common.LoxyCam}). The user's words: "tek cam olacak", "asla her materyalin koduna cam yazma",
 * "bir ana dosya yap, orası tüm camlar için geçerli".
 *
 * <p>Rules the parts follow (Apple's own, item 165.5): glass only on the functional layer (bars, controls, floating
 * cards), never on content; lists are flat; no glass on glass.
 */
public final class ParcaCam {

    private ParcaCam() {
    }

    // ------------------------------------------------------------------ one line

    /** Makes [v] glass: of the kind the user chose for its place in Loxy UI, or of the light kind when it has none. */
    public static void uygula(View v) {
        final String yer = yer(v);
        if (yer != null) SistemCam.yer(v, yer);
        else SistemCam.cam(v, true);
        v.invalidate();
    }

    /** Takes the glass off [v]. */
    public static void kaldir(View v) {
        if (!SistemCam.camMi(v)) return;
        SistemCam.ton(v, 0);
        SistemCam.cam(v, false);
        v.invalidate();
    }

    /** Whether [v] is glass (parts use it to leave out their own body). */
    public static boolean camli(View v) {
        return v != null && (ParcaResim.govdesiCam(v) || SistemCam.camMi(v));
    }

    // ------------------------------------------------------------------ glass by default (Anayasa Madde 71)

    /** Parts whose glass the caller chose explicitly (setLiquidGlass): the default leaves them alone. */
    private static final WeakHashMap<View, Boolean> sElle = new WeakHashMap<>();
    /** Parts that are glass by default, with their own condition (e.g. a plain text button is not). */
    private static final WeakHashMap<View, BooleanSupplier> sVarsayilan = new WeakHashMap<>();

    /** Records an explicit choice made with setLiquidGlass. */
    static void elle(View v, boolean acik) {
        sElle.put(v, acik);
    }

    /**
     * Makes [v] glass by default: the parts of Apple's functional layer (buttons, bars, menus, popovers, sheets,
     * alerts, search, media controls; LOXY_SIVI_CAM_YERLERI.md D1) are glass without anyone asking. Never inside another
     * glass part (the inner one keeps its plain fill), never when the caller chose otherwise, and only while [uygunMu]
     * holds. Call at the end of the part's constructor.
     */
    public static void varsayilan(View v, BooleanSupplier uygunMu) {
        sVarsayilan.put(v, uygunMu);
        // every object shows its edge, glass or not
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
        final BooleanSupplier s = sVarsayilan.get(v);
        if (s == null) return;
        final boolean ist = s.getAsBoolean() && !camAtasiVar(v);
        if (ist && !camli(v)) uygula(v);
        else if (!ist && camli(v)) kaldir(v);
    }

    /** Whether a glass part holds [v]. */
    public static boolean camAtasiVar(View v) {
        for (ViewParent p = v.getParent(); p instanceof View; p = p.getParent()) {
            if (camli((View) p)) return true;
        }
        return false;
    }

    /**
     * The place of a part in the glass file ([parca.…]), so its kind follows Loxy UI → Sıvı cam → "Cam nerede, hangi
     * tür". Null for parts without a place.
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
            case "ParcaMedyaKutusu":
                return "medya_kontrol";
            case "ParcaDenetimKontrolu":
            case "ParcaBaglantiGrubu":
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

    /** The edge line on [v], drawn by the system along its outline. */
    public static void serit(View v) {
        SistemCam.serit(v, true);
    }
}
