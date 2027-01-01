/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.calculator;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import com.loxy.common.LoxyDesign;
import com.loxy.common.LoxyHesap;

/** Loxy Hesap Makinesi. */
public class CalculatorActivity extends Activity {
    /** An expression to begin with: the app search hands over what it has worked out. */
    private static final String IFADE = "com.loxy.calculator.IFADE";

    private HesapSayfasi mSayfa;
    private final OnBackInvokedCallback mGeri = () -> mSayfa.gecmis(false);
    private boolean mGeriBagli;

    @Override
    protected void onCreate(Bundle durum) {
        super.onCreate(durum);
        getWindow().setDecorFitsSystemWindows(false);
        boolean yatay = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        mSayfa = new HesapSayfasi(this, yatay);
        setContentView(mSayfa);
        int acikZemin = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        WindowInsetsController ic = getWindow().getInsetsController();
        if (ic != null) ic.setSystemBarsAppearance(LoxyDesign.theme(this) == 0 ? acikZemin : 0, acikZemin);
        mSayfa.setOnApplyWindowInsetsListener((v, i) -> {
            mSayfa.kenarlar(i.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()));
            return WindowInsets.CONSUMED;
        });
        mSayfa.gecmisDegisince(this::geriyiBagla);
        String[] eski = durum == null ? null : durum.getStringArray("durum");
        if (eski == null) eski = gelen(getIntent());
        mSayfa.durum(eski);
    }

    @Override
    protected void onNewIntent(Intent niyet) {
        super.onNewIntent(niyet);
        String[] d = gelen(niyet);
        if (d != null) mSayfa.durum(d);
    }

    private static String[] gelen(Intent niyet) {
        String s = niyet == null ? null : LoxyHesap.anla(niyet.getStringExtra(IFADE));
        return s == null ? null : new String[] {s, null, "", ""};
    }

    /** While the history is open, back closes it; otherwise the system's own back plays. */
    private void geriyiBagla() {
        boolean acik = mSayfa.acik();
        if (acik == mGeriBagli) return;
        mGeriBagli = acik;
        if (acik) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, mGeri);
        } else {
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(mGeri);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putStringArray("durum", mSayfa.durum());
    }

    /** A real keyboard types as well. */
    @Override
    public boolean onKeyDown(int kod, KeyEvent e) {
        if (e.isCtrlPressed()) {
            if (kod == KeyEvent.KEYCODE_C) {
                mSayfa.kopyala();
                return true;
            }
            if (kod == KeyEvent.KEYCODE_V) {
                mSayfa.yapistir();
                return true;
            }
        }
        switch (kod) {
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                mSayfa.bas("=");
                return true;
            case KeyEvent.KEYCODE_DEL:
                mSayfa.bas("⌫");
                return true;
            case KeyEvent.KEYCODE_FORWARD_DEL:
                mSayfa.bas("C");
                return true;
            default:
        }
        int c = e.getUnicodeChar();
        String tus = c == 0 ? null : tus((char) c);
        if (tus == null) return super.onKeyDown(kod, e);
        mSayfa.bas(tus);
        return true;
    }

    private static String tus(char c) {
        if (c >= '0' && c <= '9') return String.valueOf(c);
        switch (c) {
            case ',':
            case '.':
                return ",";
            case '+':
            case '%':
            case '^':
            case '!':
            case '=':
                return String.valueOf(c);
            case '-':
                return String.valueOf(LoxyHesap.EKSI);
            case '*':
            case 'x':
                return String.valueOf(LoxyHesap.CARPI);
            case '/':
            case ':':
                return String.valueOf(LoxyHesap.BOLU);
            case '(':
            case ')':
                return "( )";
            default:
                return null;
        }
    }
}
