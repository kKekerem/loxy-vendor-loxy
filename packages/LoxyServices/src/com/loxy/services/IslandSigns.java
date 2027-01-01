/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.content.Context;
import android.graphics.drawable.Drawable;

import com.loxy.parca.ParcaSembol;

/**
 * The island's symbols, all out of Loxy's one family (item 389, 402): the layouts and the code name a drawable, what is
 * drawn is the symbol the rest of the system shows for the same thing. A call that is ended is the receiver laid down.
 */
final class IslandSigns {
    private static final float LAID_DOWN = 135f;

    private IslandSigns() {
    }

    static Drawable of(Context context, int res) {
        if (res == R.drawable.ic_island_call_end) return sign(ParcaSembol.TELEFON).setDonme(LAID_DOWN);
        final int id = id(res);
        return id < 0 ? context.getDrawable(res) : sign(id);
    }

    static ParcaSembol sign(int id) {
        return ParcaSembol.of(id, ParcaSembol.Agirlik.YARI_KALIN);
    }

    private static int id(int res) {
        if (res == R.drawable.ic_island_call) return ParcaSembol.TELEFON;
        if (res == R.drawable.ic_island_music) return ParcaSembol.MUZIK;
        if (res == R.drawable.ic_island_play) return ParcaSembol.OYNAT;
        if (res == R.drawable.ic_island_pause || res == R.drawable.ic_island_hold) return ParcaSembol.DURAKLAT;
        if (res == R.drawable.ic_island_next) return ParcaSembol.ILERI;
        if (res == R.drawable.ic_island_prev) return ParcaSembol.GERI_SAR;
        if (res == R.drawable.ic_island_alarm) return ParcaSembol.ALARM;
        if (res == R.drawable.ic_island_brightness) return ParcaSembol.GUNES;
        if (res == R.drawable.ic_island_speaker) return ParcaSembol.HOPARLOR_2;
        if (res == R.drawable.ic_island_volume_off) return ParcaSembol.HOPARLOR_KAPALI;
        if (res == R.drawable.ic_island_charging) return ParcaSembol.SIMSEK;
        if (res == R.drawable.ic_island_battery_alert) return ParcaSembol.PIL;
        if (res == R.drawable.ic_island_headset) return ParcaSembol.KULAKLIK;
        if (res == R.drawable.ic_island_computer) return ParcaSembol.DIZUSTU;
        if (res == R.drawable.ic_island_ringer) return ParcaSembol.ZIL;
        if (res == R.drawable.ic_island_ringer_mute) return ParcaSembol.ZIL_KAPALI;
        if (res == R.drawable.ic_island_ringer_vibrate) return ParcaSembol.TITRESIM;
        if (res == R.drawable.ic_island_mic) return ParcaSembol.MIKROFON;
        if (res == R.drawable.ic_island_mic_off) return ParcaSembol.MIKROFON_KAPALI;
        if (res == R.drawable.ic_island_dialpad) return ParcaSembol.IZGARA;
        if (res == R.drawable.ic_island_open) return ParcaSembol.SAG;
        if (res == R.drawable.ic_island_wifi) return ParcaSembol.WIFI;
        if (res == R.drawable.ic_island_bluetooth) return ParcaSembol.BLUETOOTH;
        if (res == R.drawable.ic_island_flashlight) return ParcaSembol.FENER;
        if (res == R.drawable.ic_island_dnd) return ParcaSembol.AY;
        if (res == R.drawable.ic_island_rotation) return ParcaSembol.DONME_KILIDI;
        if (res == R.drawable.ic_island_location) return ParcaSembol.KONUM;
        if (res == R.drawable.ic_island_dark) return ParcaSembol.KOYU_GORUNUM;
        if (res == R.drawable.ic_island_saver) return ParcaSembol.YAPRAK;
        if (res == R.drawable.ic_island_airplane) return ParcaSembol.UCAK;
        return -1;
    }
}
