/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services.guncelleme;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** The alarm of a planned installation; it outlives this process, a restart of the phone sets it anew. */
public class GuncellemeSaati extends BroadcastReceiver {

    @Override
    public void onReceive(Context c, Intent i) {
        GuncellemeYoneticisi.vakit(c);
    }
}
