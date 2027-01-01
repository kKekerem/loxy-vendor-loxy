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
 * OLACAK"). The line makes the part the system's glass ({@link SistemCam}); the part only gives its shape through its
 * outline and, while it is glass, leaves out its own flat body so the glass shows.
 */
public interface CamliParca {

    /** isLiquidGlass: true makes this part glass, false takes it away. */
    default void setLiquidGlass(boolean acik) {
        ParcaCam.elle((View) this, acik);
        if (acik) ParcaCam.uygula((View) this);
        else ParcaCam.kaldir((View) this);
    }

    default boolean isLiquidGlass() {
        return ParcaCam.camli((View) this);
    }
}
