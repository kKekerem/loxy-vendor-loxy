package com.loxy.parca;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import com.loxy.common.LoxyColors;

/**
 * The marks of a part that is being arranged: the minus badge on its upper left corner and the handle around its lower
 * right one. The same on the settings board ({@link ParcaPano}) and on the control board ({@link ParcaDenetimTahtasi}).
 */
final class DuzenIsareti {

    /** Radius of the badge and how far its middle lies inside the part, dp. */
    static final float ROZET = 12f;
    static final float ROZET_ICTE = 7f;

    private final float d;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mR = new RectF();
    private final ParcaSembol mEksi = ParcaSembol.of(ParcaSembol.EKSI, ParcaSembol.Agirlik.YARI_KALIN);

    DuzenIsareti(float yogunluk) {
        d = yogunluk;
    }

    /** The badge with its middle at ([cx], [cy]); [k] 0 gone .. 1 there. */
    void rozet(Canvas c, float cx, float cy, boolean koyu, float k) {
        if (k < 0.01f) return;
        float r = ROZET * d * k;
        int zemin = koyu ? 0xFF636366 : 0xFFFFFFFF;
        mBoya.setStyle(Paint.Style.FILL);
        mBoya.setColor(zemin);
        c.drawCircle(cx, cy, r, mBoya);
        ParcaKenar.daire(c, cx, cy, r, zemin, koyu, d);
        int g = Math.round(r * 0.62f);
        mEksi.setBounds(Math.round(cx) - g, Math.round(cy) - g, Math.round(cx) + g, Math.round(cy) + g);
        mEksi.setTint(koyu ? 0xFFFFFFFF : 0xFF000000);
        mEksi.draw(c);
    }

    /** The handle along the lower right corner of a part whose corner has the radius [kose]. */
    void tutamak(Canvas c, float sag, float alt, float kose, int renk, float k) {
        if (k < 0.01f) return;
        float ic = 1.5f * d;
        mR.set(sag - 2 * kose - ic, alt - 2 * kose - ic, sag - ic, alt - ic);
        mBoya.setStyle(Paint.Style.STROKE);
        mBoya.setStrokeCap(Paint.Cap.ROUND);
        mBoya.setStrokeWidth(4.5f * d * k);
        mBoya.setColor(renk);
        c.drawArc(mR, 14f, 62f, false, mBoya);
        mBoya.setStyle(Paint.Style.FILL);
    }
}
