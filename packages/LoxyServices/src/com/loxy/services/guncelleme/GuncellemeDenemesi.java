/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services.guncelleme;

import android.app.Activity;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;

import com.loxy.services.R;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.Locale;

/**
 * The update screen on the whole screen without an update (item 406.9): it plays its stages, the snake can be played, and
 * behind "for the curious" runs this phone's own log. Back leaves it.
 */
public class GuncellemeDenemesi extends Activity {

    private SahneGorunumu mSahne;
    private volatile Process mGunluk;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        mSahne = SahneGorunumu.dene(this, GuncellemeYoneticisi.al(this).ekran(), getString(R.string.merakli_ornek));
        setContentView(mSahne);
        WindowInsetsController c = getWindow().getInsetsController();
        if (c != null) {
            c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            c.hide(WindowInsets.Type.systemBars());
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        new Thread(this::gunlukOku, "loxy-gunluk").start();
    }

    @Override
    protected void onStop() {
        Process p = mGunluk;
        if (p != null) p.destroy();
        super.onStop();
    }

    /** Linux's lines and Android's, as they come: "I/ActivityManager( 1234): ..." */
    private void gunlukOku() {
        Process p = null;
        try {
            p = new ProcessBuilder("logcat", "-b", "main,system,crash,kernel", "-v", "brief", "-T", "200").redirectErrorStream(true).start();
            mGunluk = p;
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            for (String s; (s = r.readLine()) != null;) {
                char c = s.length() > 1 && s.charAt(1) == '/' ? s.charAt(0) : 'D';
                double t = SystemClock.elapsedRealtime() / 1000.;
                mSahne.gunluk(c == 'E' || c == 'F' ? 3 : c == 'W' ? 2 : c == 'I' ? 1 : 0,
                        String.format(Locale.ROOT, "%02d:%05.2f", (int) (t / 60) % 100, t % 60), s);
            }
        } catch (IOException e) {
            // closing the page ends it this way
            Log.i("LoxyGuncelleme", "günlük bitti: " + e.getMessage());
        } finally {
            if (p != null) p.destroy();
        }
    }
}
