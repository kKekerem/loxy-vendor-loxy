/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.view.View;

/**
 * A Loxy part that can be made of glass with one line: {@code parca.setLiquidGlass(true)}.
 *
 * <p>The part contains no glass code at all (user, 8 Dec: "ASLA HER MATERYALİN KODUNA CAM YAZMA, TEK CAM
 * OLACAK"). The line puts THE glass ({@link ParcaCamKatmani}) behind the part; the part only gives its shape
 * through its outline and, while it is glass, leaves out its own flat body so the glass shows.
 */
public interface CamliParca {

    /** isLiquidGlass: true puts THE glass behind this part, false takes it away. */
    default void setLiquidGlass(boolean acik) {
        ParcaCam.elle((View) this, acik);
        if (acik) ParcaCam.uygula((View) this);
        else ParcaCam.kaldir((View) this);
    }

    default boolean isLiquidGlass() {
        return ParcaCam.camli((View) this);
    }

    /** What is behind this part (optional: else the nearest provider's, else the system default). */
    default void setZemin(ParcaZemin z) {
        ParcaCamKatmani k = ParcaCam.katman((View) this);
        if (k != null) k.setZemin(z);
    }
}
