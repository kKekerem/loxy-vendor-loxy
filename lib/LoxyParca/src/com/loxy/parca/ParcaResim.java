/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.graphics.Canvas;
import android.graphics.RectF;
import android.view.View;

import java.util.WeakHashMap;

/**
 * A part in a picture (item 363.3): the live picture over a list of options, the picture of a page, a question on the
 * phone. It is the very part the system's screens are made of, only it stands in no window: whoever draws the picture
 * poses it ({@code resimde(…)} of the part) and paints the glass with the picture's own glass, because the system's
 * glass bends a window's content and a picture has none.
 */
public final class ParcaResim {

    /** The glass a part has inside itself, painted by the picture. */
    public interface Cam {
        /**
         * The knob the finger holds: glass on [r] (corner [yaricap]) over what [alti] draws, [t] 0..1 there; all in the
         * coordinates of [c]. False: the user has no glass there, and the knob stays what it is.
         */
        boolean mercek(Canvas c, RectF r, float yaricap, float t, ParcaMercek.Icerik alti);
    }

    private static final Cam CAMSIZ = (c, r, yaricap, t, alti) -> false;
    private static final WeakHashMap<View, Cam> sIc = new WeakHashMap<>();
    private static final WeakHashMap<View, Boolean> sGovde = new WeakHashMap<>();

    private ParcaResim() {
    }

    /**
     * [v] lives in a picture from now on.
     *
     * @param govdeCam the picture paints the part's body (glass or not) before the part: the part leaves its own out
     * @param ic the glass inside the part, null when it has none
     */
    public static <V extends View> V koy(V v, boolean govdeCam, Cam ic) {
        ParcaCam.elle(v, false);
        ParcaCam.kaldir(v);
        SistemCam.serit(v, false);
        sIc.put(v, ic == null ? CAMSIZ : ic);
        sGovde.put(v, govdeCam);
        return v;
    }

    /** The picture's glass for the inside of [v]; null: [v] stands in a window. */
    static Cam ic(View v) {
        return sIc.get(v);
    }

    /** Whether a picture paints the body of [v]. */
    static boolean govdesiCam(View v) {
        return !sGovde.isEmpty() && Boolean.TRUE.equals(sGovde.get(v));
    }
}
