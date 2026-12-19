/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.content.Context;
import android.text.TextPaint;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.loxy.common.LoxyColors;

import java.util.ArrayList;
import java.util.List;

/**
 * An action sheet (item 161.11), the reference's new kind: not a sheet from the bottom of the screen, but a small
 * glass panel that grows out of the button that asked ("X" at the top left of a draft, say) with full-width capsule
 * buttons in it — "Taslağı sil" in red, "Taslağı kaydet" — and an optional line of explanation above them. The
 * screen behind is not dimmed; a tap outside or back closes it without doing anything.
 *
 * <p>Built from Loxy's own parts: {@link ParcaPopover} (the card and its motion) and {@link ParcaDugme} (the
 * capsules, secondary kind; destructive actions in the destructive kind). Choosing an action closes the panel into
 * its button and then runs the action, so what the action opens does not fight the closing card.
 */
public final class ParcaEylemSayfasi {

    /** One button of the sheet. */
    public static final class Eylem {
        final String yazi;
        int sembol = -1;
        boolean yikici;
        boolean birincil;
        Runnable is;

        public Eylem(String yazi) {
            this.yazi = yazi;
        }

        public Eylem sembol(int s) {
            sembol = s;
            return this;
        }

        /** Red label: an action that deletes or cannot be undone. */
        public Eylem yikici(boolean y) {
            yikici = y;
            return this;
        }

        /** The accent-filled capsule (one per sheet at most, the action the user most likely wants). */
        public Eylem birincil(boolean b) {
            birincil = b;
            return this;
        }

        public Eylem is(Runnable r) {
            is = r;
            return this;
        }
    }

    private ParcaEylemSayfasi() {
    }

    /** Shows the sheet growing out of [kaynak] in the window's content frame; returns its popover. */
    public static ParcaPopover goster(View kaynak, String aciklama, List<Eylem> eylemler, boolean cam) {
        ViewGroup kok = ParcaPopover.kokBul(kaynak);
        if (kok == null) return null;
        return ParcaPopover.goster(kaynak, kok, icerik(kaynak.getContext(), aciklama, eylemler, cam, null), cam);
    }

    /** The sheet's content (also for previews): the explanation and the capsule buttons, 260 dp wide. */
    public static View icerik(Context c, String aciklama, List<Eylem> eylemler, boolean cam, Boolean koyu) {
        float d = c.getResources().getDisplayMetrics().density;
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        int en = Math.round(260 * d);
        if (aciklama != null && !aciklama.isEmpty()) {
            TextView t = new TextView(c);
            TextPaint stil = ParcaYazi.boya(ParcaYazi.Stil.DIPNOT, d);
            t.setTypeface(stil.getTypeface());
            t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, stil.getTextSize());
            t.setLetterSpacing(stil.getLetterSpacing());
            boolean k = koyu != null ? koyu : (c.getResources().getConfiguration().uiMode
                    & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                    == android.content.res.Configuration.UI_MODE_NIGHT_YES;
            t.setTextColor(cam || k ? 0xB3FFFFFF : LoxyColors.ramp(false).labelSecondary);
            t.setText(aciklama);
            t.setGravity(Gravity.CENTER_HORIZONTAL);
            t.setPadding(Math.round(10 * d), Math.round(6 * d), Math.round(10 * d), Math.round(10 * d));
            l.addView(t, new LinearLayout.LayoutParams(en, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        List<Eylem> sira = new ArrayList<>(eylemler);
        for (Eylem e : sira) {
            ParcaDugme b = new ParcaDugme(c);
            b.yazi(e.yazi).boy(ParcaDugme.Boy.BUYUK).tamGenislik(true).koyu(koyu);
            b.tur(e.birincil ? ParcaDugme.Tur.BIRINCIL : e.yikici ? ParcaDugme.Tur.YIKICI : ParcaDugme.Tur.IKINCIL);
            if (e.sembol >= 0) b.sembol(e.sembol);
            b.setOnClickListener(v -> {
                // close into the button first; the action runs when the card has gone
                ParcaPopover p = popover(v);
                if (p == null) {
                    if (e.is != null) e.is.run();
                    return;
                }
                Runnable onceki = p.kapanincaYedek();
                p.kapaninca(() -> {
                    if (onceki != null) onceki.run();
                    if (e.is != null) e.is.run();
                });
                p.kapat();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(en, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Math.round(-4 * d);
            l.addView(b, lp);
        }
        return l;
    }

    private static ParcaPopover popover(View v) {
        for (android.view.ViewParent p = v.getParent(); p != null; p = p.getParent()) {
            if (p instanceof ParcaPopover) return (ParcaPopover) p;
        }
        return null;
    }
}
