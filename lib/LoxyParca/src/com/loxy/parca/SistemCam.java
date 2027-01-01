/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.util.Log;
import android.view.View;

import java.lang.reflect.Method;

/**
 * The system's material (Loxy OS 15 Dec 2026: "bunu sistemsel olarak yapacaksın. sistemin kodlarında olacak bu is
 * glass true"). {@code android.view.View} carries the "is glass" flag and the edge strip itself
 * ({@code setLoxyGlass}, {@code setLoxyEdge}, frameworks/base, com.android.internal.loxy.LoxyMaterial); this class
 * only reaches them from the parts. On a system without them (the workshop's, another phone's) it says so, and the parts
 * are solid.
 */
public final class SistemCam {
    private static final String TAG = "SistemCam";

    private static final Method CAM;
    private static final Method CAM_MI;
    private static final Method SERIT;

    static {
        Method cam = null;
        Method camMi = null;
        Method serit = null;
        try {
            cam = View.class.getMethod("setLoxyGlass", boolean.class);
            camMi = View.class.getMethod("isLoxyGlass");
            serit = View.class.getMethod("setLoxyEdge", boolean.class);
        } catch (Throwable t) {
            cam = null;
            camMi = null;
            serit = null;
        }
        CAM = cam;
        CAM_MI = camMi;
        SERIT = serit;
    }

    private SistemCam() {
    }

    /** Whether this system draws the glass and the edge strip itself. */
    public static boolean var() {
        return CAM != null && SERIT != null;
    }

    /** "is glass": true makes [v] glass in the system (with its edge strip). False if the system cannot. */
    public static boolean cam(View v, boolean acik) {
        if (CAM == null || v == null) return false;
        try {
            CAM.invoke(v, acik);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "setLoxyGlass: " + t);
            return false;
        }
    }

    /** Glass kinds (LoxyMaterial): none, clear (no blur), light blur (default), heavy blur (legibility). */
    public static final int YOK = 0;
    public static final int SEFFAF = 1;
    public static final int HAFIF = 2;
    public static final int YOGUN = 3;

    /** The kind of glass for [v] (YOK..YOGUN). False if the system cannot. */
    public static boolean tur(View v, int tur) {
        return cagir(v, "setLoxyGlassKind", int.class, tur);
    }

    /** Glass whose kind the user picks for this place in Loxy UI ("dock", "bildirim", "menu"...). */
    public static boolean yer(View v, String yer) {
        return cagir(v, "setLoxyGlassPlace", String.class, yer);
    }

    /** A colour inside the glass of [v], as strong as its alpha; what is behind still bends through it. 0 = none. */
    public static boolean ton(View v, int renk) {
        return cagir(v, "setLoxyGlassTint", int.class, renk);
    }

    private static boolean cagir(View v, String ad, Class<?> tip, Object deger) {
        if (!var() || v == null) return false;
        try {
            View.class.getMethod(ad, tip).invoke(v, deger);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, ad + ": " + t);
            return false;
        }
    }

    /** Whether the system has [v] as glass. */
    public static boolean camMi(View v) {
        if (CAM_MI == null || v == null) return false;
        try {
            return (Boolean) CAM_MI.invoke(v);
        } catch (Throwable t) {
            return false;
        }
    }

    /** The edge strip alone (an object that is not glass still shows its edge). False if the system cannot. */
    public static boolean serit(View v, boolean acik) {
        if (SERIT == null || v == null) return false;
        try {
            SERIT.invoke(v, acik);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "setLoxyEdge: " + t);
            return false;
        }
    }
}
