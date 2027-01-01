/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

import com.loxy.common.LoxyColors;
import com.loxy.common.LoxySpringValue;

import java.lang.ref.WeakReference;

/**
 * Every symbol's OWN animation (user, 8 Dec: "ikonlar baya güzel, her birine animasyon yapmanı istiyorum. Şu an var
 * hepsinde ama hepsi aynı. Her birine ayrı ve uygun olacak, mümkünse renkli olacak. Mesela tike tıkladım: yeşil bir
 * katman alttan üste gelecek tikin, ama tamamı yeşil olmayacak, ince bir katman alttan yukarıya gelecek").
 *
 * <p>Each symbol has a {@link Tanim}: one MOTION that suits what it shows (a bell swings from its top, a gear turns,
 * a heart beats twice, a plane takes off, arrows move the way they point, a magnifier searches, an eye blinks) and
 * one COLOUR LAYER in a fitting system colour that passes through the symbol and leaves (a thin band rising through
 * a tick, waves lighting up from their source for Wi-Fi and speakers, a shine sweeping across a photo or a bolt, a
 * pulse for record / power). The symbol keeps its own colour; the colour layer is clipped to its shape and is thin,
 * so it never turns the whole symbol into another colour.
 *
 * <p>All motion is springs ({@link LoxySpringValue}, constitution Madde 24): the colour layer runs on a critically
 * damped spring, the wiggles and bounces are springs kicked with a velocity that settle by themselves (they go
 * past and come back — both ways). Colours are the iOS 26 system colours ({@link LoxyColors}).
 */
public final class ParcaSembolEfekti {

    /** The motion part of an effect. */
    public enum Hareket {
        YOK,
        /** Scale dips and springs back past 1 (tap). */
        ZIPLA,
        /** Rotates back and forth around a pivot, settling (bell, magnifier, flag). */
        SALLAN,
        /** Shakes left-right ("no", close, delete). */
        TITRE,
        /** Turns by an angle and springs back (gear, refresh, plus, sun). */
        DON,
        /** Moves along a direction and springs back (arrows, plane, share, download). */
        KAY,
        /** Two quick beats (heart). */
        KALP,
        /** Closes vertically and opens (eye blink). */
        KIRP,
        /** Squashes and stretches (pause, filter, minus). */
        SIKIS
    }

    /** The colour part of an effect, clipped to the symbol. */
    public enum Renk {
        YOK,
        /** A thin band rising from the bottom to the top (tick, battery, house lights). */
        BANT_YUKARI,
        /** A thin band falling from the top (download, pin, bookmark). */
        BANT_ASAGI,
        /** A shine sweeping diagonally (photo, bolt, bulb, star). */
        PARILTI,
        /** Rings spreading from a source (Wi-Fi, speaker waves, antenna, AirDrop, hotspot). */
        DALGA,
        /** The whole symbol flushes with the colour and back (record, power, mic, bluetooth). */
        NABIZ,
        /** A vertical scan line (scan). */
        TARAMA
    }

    /** One symbol's animation. */
    public static final class Tanim {
        public final Hareket hareket;
        public final Renk renk;
        /** The system colour pair {light, dark}. */
        public final int[] sistemRengi;
        /** Pivot / source on the 24-unit grid. */
        public final float px;
        public final float py;
        /** Angle (DON, SALLAN amplitude) in degrees, or direction for KAY (dx, dy units). */
        public final float a;
        public final float dx;
        public final float dy;

        Tanim(Hareket h, Renk r, int[] renk, float px, float py, float a, float dx, float dy) {
            hareket = h;
            this.renk = r;
            sistemRengi = renk;
            this.px = px;
            this.py = py;
            this.a = a;
            this.dx = dx;
            this.dy = dy;
        }
    }

    private static Tanim t(Hareket h, Renk r, int[] renk, float px, float py, float a) {
        return new Tanim(h, r, renk, px, py, a, 0f, 0f);
    }

    private static Tanim kay(Renk r, int[] renk, float dx, float dy) {
        return new Tanim(Hareket.KAY, r, renk, 12f, 12f, 0f, dx, dy);
    }

    /** The animation written for symbol [id] ({@link ParcaSembol} ids). */
    public static Tanim tanim(int id) {
        final int[] mavi = LoxyColors.BLUE;
        final int[] yesil = LoxyColors.GREEN;
        final int[] kirmizi = LoxyColors.RED;
        final int[] turuncu = LoxyColors.ORANGE;
        final int[] sari = LoxyColors.YELLOW;
        final int[] pembe = LoxyColors.PINK;
        final int[] mor = LoxyColors.PURPLE;
        final int[] civit = LoxyColors.INDIGO;
        final int[] camgobegi = LoxyColors.CYAN;
        final int[] kahve = LoxyColors.BROWN;
        final int[] gri = LoxyColors.GRAY;
        switch (id) {
            case ParcaSembol.ONAY:
            case ParcaSembol.ONAY_DAIRE:
                return t(Hareket.ZIPLA, Renk.BANT_YUKARI, yesil, 12f, 12f, 0f);
            case ParcaSembol.KAPAT:
            case ParcaSembol.KAPAT_DAIRE:
                return t(Hareket.TITRE, Renk.NABIZ, kirmizi, 12f, 12f, 0f);
            case ParcaSembol.ARTI:
            case ParcaSembol.ARTI_DAIRE:
                return t(Hareket.DON, Renk.NABIZ, mavi, 12f, 12f, 90f);
            case ParcaSembol.EKSI:
                return t(Hareket.SIKIS, Renk.NABIZ, kirmizi, 12f, 12f, 0f);
            case ParcaSembol.EV:
                return t(Hareket.ZIPLA, Renk.BANT_YUKARI, mavi, 12f, 20f, 0f);
            case ParcaSembol.ARA:
                return t(Hareket.SALLAN, Renk.PARILTI, mavi, 10.3f, 10.3f, 16f);
            case ParcaSembol.FOTO:
                return t(Hareket.ZIPLA, Renk.PARILTI, sari, 12f, 12f, 0f);
            case ParcaSembol.AYARLAR:
            case ParcaSembol.AYARLAR_KAYDIRICI:
                return t(Hareket.DON, Renk.NABIZ, gri, 12f, 12f, 120f);
            case ParcaSembol.KISI:
            case ParcaSembol.KISI_DAIRE:
                return t(Hareket.ZIPLA, Renk.BANT_YUKARI, mavi, 12f, 20f, 0f);
            case ParcaSembol.MUZIK:
                return t(Hareket.SALLAN, Renk.NABIZ, pembe, 10.6f, 18f, 14f);
            case ParcaSembol.SAAT:
            case ParcaSembol.ZAMANLAYICI:
                return t(Hareket.DON, Renk.DALGA, turuncu, 12f, 12f, 60f);
            case ParcaSembol.TAKVIM:
                return t(Hareket.ZIPLA, Renk.BANT_ASAGI, kirmizi, 12f, 12f, 0f);
            case ParcaSembol.ZARF:
                return kay(Renk.PARILTI, mavi, 0f, -4f);
            case ParcaSembol.MESAJ:
            case ParcaSembol.SOHBET_BALONLARI:
                return t(Hareket.ZIPLA, Renk.BANT_YUKARI, yesil, 4f, 20f, 0f);
            case ParcaSembol.TELEFON:
                return t(Hareket.TITRE, Renk.DALGA, yesil, 12f, 12f, 0f);
            case ParcaSembol.YILDIZ:
                return t(Hareket.DON, Renk.BANT_YUKARI, sari, 12f, 12.8f, 72f);
            case ParcaSembol.KALP:
                return t(Hareket.KALP, Renk.BANT_YUKARI, pembe, 12f, 12f, 0f);
            case ParcaSembol.KLASOR:
            case ParcaSembol.KUTUPHANE:
                return t(Hareket.ZIPLA, Renk.BANT_YUKARI, camgobegi, 12f, 20f, 0f);
            case ParcaSembol.UCAK:
                return kay(Renk.PARILTI, turuncu, 5f, -3f);
            case ParcaSembol.WIFI:
                return t(Hareket.ZIPLA, Renk.DALGA, mavi, 12f, 19f, 0f);
            case ParcaSembol.BLUETOOTH:
                return t(Hareket.ZIPLA, Renk.NABIZ, mavi, 12f, 12f, 0f);
            case ParcaSembol.ANTEN:
                return t(Hareket.ZIPLA, Renk.DALGA, yesil, 12f, 10.2f, 0f);
            case ParcaSembol.AIRDROP:
                return t(Hareket.ZIPLA, Renk.DALGA, mavi, 12f, 12.4f, 0f);
            case ParcaSembol.ERISIM_NOKTASI:
                return t(Hareket.ZIPLA, Renk.DALGA, yesil, 12f, 12f, 0f);
            case ParcaSembol.AY:
            case ParcaSembol.ODAK:
                return t(Hareket.SALLAN, Renk.PARILTI, civit, 12f, 12f, 22f);
            case ParcaSembol.FENER:
                return t(Hareket.ZIPLA, Renk.BANT_ASAGI, sari, 12f, 12f, 0f);
            case ParcaSembol.HESAP:
            case ParcaSembol.KLAVYE:
                return t(Hareket.ZIPLA, Renk.BANT_YUKARI, turuncu, 12f, 12f, 0f);
            case ParcaSembol.KAMERA:
                return t(Hareket.ZIPLA, Renk.PARILTI, gri, 12f, 12f, 0f);
            case ParcaSembol.KAYIT:
            case ParcaSembol.GUC:
                return t(Hareket.ZIPLA, Renk.NABIZ, kirmizi, 12f, 12f, 0f);
            case ParcaSembol.DONME_KILIDI:
            case ParcaSembol.YENILE:
                return t(Hareket.DON, Renk.NABIZ, id == ParcaSembol.YENILE ? yesil : kirmizi, 12f, 12f, -300f);
            case ParcaSembol.GUNES:
            case ParcaSembol.GUNES_KUCUK:
                return t(Hareket.DON, Renk.DALGA, sari, 12f, 12f, 45f);
            case ParcaSembol.HOPARLOR_0:
            case ParcaSembol.HOPARLOR_1:
            case ParcaSembol.HOPARLOR_2:
            case ParcaSembol.HOPARLOR_3:
                return t(Hareket.ZIPLA, Renk.DALGA, mavi, 10.5f, 12f, 0f);
            case ParcaSembol.OYNAT:
                return kay(Renk.NABIZ, pembe, 3f, 0f);
            case ParcaSembol.DURAKLAT:
                return t(Hareket.SIKIS, Renk.NABIZ, pembe, 12f, 12f, 0f);
            case ParcaSembol.ILERI:
                return kay(Renk.PARILTI, pembe, 4f, 0f);
            case ParcaSembol.GERI_SAR:
                return kay(Renk.PARILTI, pembe, -4f, 0f);
            case ParcaSembol.ZIL:
                return t(Hareket.SALLAN, Renk.NABIZ, sari, 12f, 3f, 24f);
            case ParcaSembol.ZIL_KAPALI:
                return t(Hareket.SALLAN, Renk.NABIZ, kirmizi, 12f, 3f, 12f);
            case ParcaSembol.AMPUL:
                return t(Hareket.ZIPLA, Renk.PARILTI, sari, 12f, 20f, 0f);
            case ParcaSembol.AYNA:
            case ParcaSembol.KOPYALA:
                return t(Hareket.ZIPLA, Renk.PARILTI, mavi, 12f, 12f, 0f);
            case ParcaSembol.KILIT:
                return t(Hareket.TITRE, Renk.BANT_YUKARI, turuncu, 12f, 12f, 0f);
            case ParcaSembol.GERI:
                return kay(Renk.YOK, mavi, -4f, 0f);
            case ParcaSembol.SAG:
                return kay(Renk.YOK, mavi, 4f, 0f);
            case ParcaSembol.ASAGI:
                return kay(Renk.YOK, mavi, 0f, 4f);
            case ParcaSembol.YUKARI:
                return kay(Renk.YOK, mavi, 0f, -4f);
            case ParcaSembol.YUKARI_ASAGI:
                return t(Hareket.SIKIS, Renk.YOK, mavi, 12f, 12f, 0f);
            case ParcaSembol.DAHA:
            case ParcaSembol.DAHA_DAIRE:
                return t(Hareket.ZIPLA, Renk.PARILTI, mavi, 12f, 12f, 0f);
            case ParcaSembol.PAYLAS:
                return kay(Renk.BANT_YUKARI, mavi, 0f, -4f);
            case ParcaSembol.COP:
                return t(Hareket.TITRE, Renk.BANT_ASAGI, kirmizi, 12f, 12f, 0f);
            case ParcaSembol.YAZ:
            case ParcaSembol.KALEM:
                return t(Hareket.SALLAN, Renk.PARILTI, sari, 6f, 18f, 12f);
            case ParcaSembol.FILTRE:
                return t(Hareket.SIKIS, Renk.BANT_ASAGI, mavi, 12f, 12f, 0f);
            case ParcaSembol.GERI_AL:
                return t(Hareket.DON, Renk.YOK, mavi, 12f, 12f, -40f);
            case ParcaSembol.YINELE:
                return t(Hareket.DON, Renk.YOK, mavi, 12f, 12f, 40f);
            case ParcaSembol.BILGI:
                return t(Hareket.ZIPLA, Renk.BANT_YUKARI, mavi, 12f, 12f, 0f);
            case ParcaSembol.KONUM:
                return kay(Renk.BANT_YUKARI, mavi, 3f, -3f);
            case ParcaSembol.MIKROFON:
                return t(Hareket.ZIPLA, Renk.NABIZ, kirmizi, 12f, 12f, 0f);
            case ParcaSembol.YER_IMI:
            case ParcaSembol.RAPTIYE:
                return kay(Renk.BANT_ASAGI, turuncu, 0f, 3f);
            case ParcaSembol.INDIR:
                return kay(Renk.BANT_ASAGI, mavi, 0f, 3f);
            case ParcaSembol.BAGLANTI:
                return t(Hareket.DON, Renk.PARILTI, mavi, 12f, 12f, 25f);
            case ParcaSembol.ARSIV:
                return t(Hareket.ZIPLA, Renk.BANT_ASAGI, kahve, 12f, 12f, 0f);
            case ParcaSembol.BAYRAK:
                return t(Hareket.SALLAN, Renk.PARILTI, turuncu, 5f, 21f, 10f);
            case ParcaSembol.GOZ:
                return t(Hareket.KIRP, Renk.NABIZ, mavi, 12f, 12f, 0f);
            case ParcaSembol.UYARI:
                return t(Hareket.TITRE, Renk.NABIZ, sari, 12f, 12f, 0f);
            case ParcaSembol.DUNYA:
                return t(Hareket.DON, Renk.PARILTI, camgobegi, 12f, 12f, 90f);
            case ParcaSembol.PIL:
                return t(Hareket.ZIPLA, Renk.BANT_YUKARI, yesil, 12f, 12f, 0f);
            case ParcaSembol.SIMSEK:
                return t(Hareket.ZIPLA, Renk.PARILTI, sari, 12f, 12f, 0f);
            case ParcaSembol.IZGARA:
            case ParcaSembol.LISTE:
                return t(Hareket.ZIPLA, Renk.BANT_ASAGI, mavi, 12f, 12f, 0f);
            case ParcaSembol.TARA:
                return t(Hareket.ZIPLA, Renk.TARAMA, mavi, 12f, 12f, 0f);
            case ParcaSembol.ETIKET:
                return t(Hareket.SALLAN, Renk.PARILTI, turuncu, 7.6f, 7.6f, 14f);
            case ParcaSembol.SAYI:
                return t(Hareket.ZIPLA, Renk.NABIZ, mor, 12f, 12f, 0f);
            // the second set
            case ParcaSembol.BULUT:
                return kay(Renk.PARILTI, mavi, 3f, 0f);
            case ParcaSembol.PARCALI_BULUT:
                return kay(Renk.PARILTI, sari, 3f, 0f);
            case ParcaSembol.GECE_BULUT:
                return kay(Renk.PARILTI, civit, 3f, 0f);
            case ParcaSembol.SIS:
                return kay(Renk.PARILTI, gri, 3f, 0f);
            case ParcaSembol.RUZGAR:
                return kay(Renk.PARILTI, camgobegi, 4f, 0f);
            case ParcaSembol.YAGMUR:
            case ParcaSembol.SAGANAK:
            case ParcaSembol.CISENTI:
                return kay(Renk.BANT_ASAGI, mavi, 0f, 2f);
            case ParcaSembol.DAMLA:
                return kay(Renk.BANT_ASAGI, mavi, 0f, 3f);
            case ParcaSembol.KAR:
                return t(Hareket.DON, Renk.PARILTI, camgobegi, 12f, 12f, 60f);
            case ParcaSembol.FIRTINA:
                return t(Hareket.TITRE, Renk.PARILTI, sari, 12f, 12f, 0f);
            case ParcaSembol.TERMOMETRE:
                return t(Hareket.ZIPLA, Renk.BANT_YUKARI, kirmizi, 12f, 20f, 0f);
            case ParcaSembol.KULAKLIK:
                return t(Hareket.SALLAN, Renk.NABIZ, mavi, 12f, 12f, 12f);
            case ParcaSembol.SAAT_KOL:
                return t(Hareket.TITRE, Renk.NABIZ, turuncu, 12f, 12f, 0f);
            case ParcaSembol.ADIM:
                return kay(Renk.BANT_YUKARI, yesil, 0f, -3f);
            case ParcaSembol.NOT_KAGIT:
                return t(Hareket.SALLAN, Renk.PARILTI, sari, 12f, 3f, 10f);
            case ParcaSembol.DIZUSTU:
            case ParcaSembol.TELEVIZYON:
            case ParcaSembol.MONITOR:
            case ParcaSembol.TABLET:
                return t(Hareket.ZIPLA, Renk.PARILTI, mavi, 12f, 20f, 0f);
            case ParcaSembol.GUNES_DOGUS:
                return kay(Renk.BANT_YUKARI, turuncu, 0f, -3f);
            case ParcaSembol.GUNES_BATIS:
                return kay(Renk.BANT_ASAGI, turuncu, 0f, 3f);
            case ParcaSembol.AY_GECE:
                return t(Hareket.SALLAN, Renk.PARILTI, civit, 12f, 12f, 22f);
            case ParcaSembol.KALKAN:
                return t(Hareket.ZIPLA, Renk.BANT_YUKARI, yesil, 12f, 12f, 0f);
            case ParcaSembol.ANAHTAR:
                return t(Hareket.DON, Renk.PARILTI, sari, 12f, 12f, 40f);
            case ParcaSembol.PARMAK_IZI:
            case ParcaSembol.YUZ_TANIMA:
                return t(Hareket.ZIPLA, Renk.TARAMA, yesil, 12f, 12f, 0f);
            case ParcaSembol.EL:
                return t(Hareket.SALLAN, Renk.YOK, mavi, 12f, 20f, 16f);
            case ParcaSembol.CIP:
                return t(Hareket.ZIPLA, Renk.NABIZ, mor, 12f, 12f, 0f);
            case ParcaSembol.AKILLI_TELEFON:
            case ParcaSembol.TITRESIM:
                return t(Hareket.TITRE, Renk.YOK, mavi, 12f, 12f, 0f);
            case ParcaSembol.ALARM:
                return t(Hareket.TITRE, Renk.NABIZ, turuncu, 12f, 12f, 0f);
            case ParcaSembol.KRONOMETRE:
                return t(Hareket.DON, Renk.DALGA, turuncu, 12f, 13.4f, 60f);
            case ParcaSembol.KUM_SAATI:
                return t(Hareket.DON, Renk.BANT_ASAGI, turuncu, 12f, 12f, 180f);
            case ParcaSembol.HARITA:
                return t(Hareket.SIKIS, Renk.PARILTI, yesil, 12f, 12f, 0f);
            case ParcaSembol.PUSULA:
                return t(Hareket.SALLAN, Renk.NABIZ, kirmizi, 12f, 12f, 30f);
            case ParcaSembol.ARABA:
                return t(Hareket.ZIPLA, Renk.PARILTI, mavi, 12f, 20f, 0f);
            case ParcaSembol.CANTA:
                return t(Hareket.SALLAN, Renk.PARILTI, pembe, 12f, 5f, 10f);
            case ParcaSembol.SEPET:
                return kay(Renk.PARILTI, turuncu, 4f, 0f);
            case ParcaSembol.KART:
                return t(Hareket.ZIPLA, Renk.PARILTI, mavi, 12f, 12f, 0f);
            case ParcaSembol.CUZDAN:
                return t(Hareket.ZIPLA, Renk.BANT_YUKARI, kahve, 12f, 12f, 0f);
            case ParcaSembol.HEDIYE:
                return t(Hareket.TITRE, Renk.BANT_YUKARI, pembe, 12f, 12f, 0f);
            case ParcaSembol.KUPA:
                return t(Hareket.ZIPLA, Renk.PARILTI, sari, 12f, 20f, 0f);
            case ParcaSembol.ATES:
                return t(Hareket.SIKIS, Renk.BANT_YUKARI, turuncu, 12f, 12f, 0f);
            case ParcaSembol.YAPRAK:
                return t(Hareket.SALLAN, Renk.BANT_YUKARI, yesil, 6f, 20f, 12f);
            case ParcaSembol.NABIZ:
                return t(Hareket.KALP, Renk.PARILTI, kirmizi, 12f, 12f, 0f);
            case ParcaSembol.YATAK:
                return t(Hareket.ZIPLA, Renk.NABIZ, civit, 12f, 20f, 0f);
            case ParcaSembol.FINCAN:
                return t(Hareket.SALLAN, Renk.BANT_YUKARI, kahve, 12f, 20f, 8f);
            case ParcaSembol.CATAL_BICAK:
                return t(Hareket.SALLAN, Renk.PARILTI, turuncu, 12f, 20f, 8f);
            case ParcaSembol.BINA:
                return t(Hareket.ZIPLA, Renk.BANT_YUKARI, sari, 12f, 21f, 0f);
            case ParcaSembol.MEZUN:
                return kay(Renk.PARILTI, mavi, 0f, -4f);
            case ParcaSembol.KITAP:
                return t(Hareket.SIKIS, Renk.PARILTI, turuncu, 12f, 12f, 0f);
            case ParcaSembol.GAZETE:
                return t(Hareket.ZIPLA, Renk.BANT_ASAGI, gri, 12f, 12f, 0f);
            case ParcaSembol.VIDEO:
                return t(Hareket.ZIPLA, Renk.NABIZ, kirmizi, 12f, 12f, 0f);
            case ParcaSembol.FILM:
                return kay(Renk.TARAMA, mor, 3f, 0f);
            case ParcaSembol.YAZICI:
                return kay(Renk.BANT_ASAGI, mavi, 0f, 2f);
            case ParcaSembol.HAFIZA_KARTI:
                return kay(Renk.BANT_ASAGI, turuncu, 0f, 3f);
            case ParcaSembol.SUNUCU:
                return t(Hareket.ZIPLA, Renk.BANT_ASAGI, yesil, 12f, 12f, 0f);
            case ParcaSembol.VERITABANI:
                return t(Hareket.ZIPLA, Renk.BANT_ASAGI, mavi, 12f, 12f, 0f);
            case ParcaSembol.KOD:
            case ParcaSembol.GELISTIRICI:
                return t(Hareket.ZIPLA, Renk.PARILTI, mor, 12f, 12f, 0f);
            case ParcaSembol.TERMINAL:
                return kay(Renk.NABIZ, yesil, 3f, 0f);
            case ParcaSembol.BOCEK:
                return t(Hareket.TITRE, Renk.NABIZ, yesil, 12f, 12f, 0f);
            case ParcaSembol.INGILIZ_ANAHTARI:
                return t(Hareket.SALLAN, Renk.PARILTI, gri, 12f, 12f, 24f);
            case ParcaSembol.CEKIC:
                return t(Hareket.SALLAN, Renk.NABIZ, turuncu, 6f, 18f, 26f);
            case ParcaSembol.FIRCA:
                return t(Hareket.SALLAN, Renk.PARILTI, pembe, 6f, 18f, 14f);
            case ParcaSembol.PALET:
                return t(Hareket.DON, Renk.NABIZ, mor, 12f, 12f, 40f);
            case ParcaSembol.DAMLALIK:
                return kay(Renk.BANT_ASAGI, camgobegi, -2f, 2f);
            case ParcaSembol.YAZI_TIPI:
                return t(Hareket.SIKIS, Renk.BANT_YUKARI, mavi, 12f, 12f, 0f);
            case ParcaSembol.KIRP:
            case ParcaSembol.MATRIS:
                return t(Hareket.ZIPLA, Renk.TARAMA, kirmizi, 12f, 12f, 0f);
            case ParcaSembol.DONDUR:
                return t(Hareket.DON, Renk.YOK, mavi, 12f, 12f, -90f);
            case ParcaSembol.YAKINLASTIR:
                return t(Hareket.ZIPLA, Renk.NABIZ, mavi, 10.3f, 10.3f, 0f);
            case ParcaSembol.UZAKLASTIR:
                return t(Hareket.SIKIS, Renk.NABIZ, mavi, 12f, 12f, 0f);
            case ParcaSembol.KILIT_ACIK:
                return t(Hareket.SALLAN, Renk.BANT_YUKARI, yesil, 12f, 12f, 10f);
            case ParcaSembol.BAGLANTI_KOPUK:
                return t(Hareket.TITRE, Renk.NABIZ, kirmizi, 12f, 12f, 0f);
            case ParcaSembol.BULUT_YUKLE:
            case ParcaSembol.YUKLE:
                return kay(Renk.BANT_YUKARI, mavi, 0f, -3f);
            case ParcaSembol.BULUT_INDIR:
                return kay(Renk.BANT_ASAGI, mavi, 0f, 3f);
            case ParcaSembol.SENKRON:
            case ParcaSembol.YEDEK:
                return t(Hareket.DON, Renk.NABIZ, yesil, 12f, 12f, -180f);
            case ParcaSembol.GECMIS:
                return t(Hareket.DON, Renk.DALGA, mavi, 12f, 12f, 120f);
            case ParcaSembol.CUBUK_GRAFIK:
                return t(Hareket.SIKIS, Renk.BANT_YUKARI, yesil, 12f, 20f, 0f);
            case ParcaSembol.PASTA_GRAFIK:
                return t(Hareket.DON, Renk.PARILTI, turuncu, 12f, 12f, 60f);
            case ParcaSembol.HEDEF:
                return t(Hareket.ZIPLA, Renk.DALGA, kirmizi, 12f, 12f, 0f);
            case ParcaSembol.FIS:
                return kay(Renk.NABIZ, yesil, 0f, -3f);
            case ParcaSembol.PIL_SARJ:
                return t(Hareket.ZIPLA, Renk.BANT_YUKARI, yesil, 12f, 12f, 0f);
            case ParcaSembol.GOZ_KAPALI:
                return t(Hareket.KIRP, Renk.YOK, mavi, 12f, 12f, 0f);
            case ParcaSembol.HOPARLOR_KAPALI:
                return t(Hareket.TITRE, Renk.NABIZ, kirmizi, 12f, 12f, 0f);
            case ParcaSembol.MIKROFON_KAPALI:
                return t(Hareket.ZIPLA, Renk.NABIZ, turuncu, 12f, 12f, 0f);
            case ParcaSembol.YON_OKU:
                return kay(Renk.BANT_YUKARI, mavi, 3f, -3f);
            case ParcaSembol.KISI_EKLE:
            case ParcaSembol.KISILER:
            case ParcaSembol.AILE:
                return t(Hareket.ZIPLA, Renk.BANT_YUKARI, mavi, 12f, 20f, 0f);
            case ParcaSembol.CIFT_ONAY:
                return t(Hareket.ZIPLA, Renk.BANT_YUKARI, yesil, 12f, 12f, 0f);
            case ParcaSembol.SEKMELER:
                return t(Hareket.ZIPLA, Renk.PARILTI, mavi, 12f, 12f, 0f);
            case ParcaSembol.YUKSELIS:
                return kay(Renk.BANT_YUKARI, yesil, 3f, -2f);
            case ParcaSembol.YUZDE:
                return t(Hareket.DON, Renk.YOK, mavi, 12f, 12f, 40f);
            case ParcaSembol.HESAP_MAKINESI:
                return t(Hareket.ZIPLA, Renk.BANT_ASAGI, turuncu, 12f, 12f, 0f);
            case ParcaSembol.OYUN_KOLU:
                return t(Hareket.SALLAN, Renk.NABIZ, mor, 12f, 12f, 14f);
            case ParcaSembol.YAPBOZ:
                return t(Hareket.SALLAN, Renk.PARILTI, yesil, 12f, 12f, 14f);
            case ParcaSembol.SAAT_DILIMI:
                return t(Hareket.DON, Renk.PARILTI, mavi, 12f, 12f, 60f);
            case ParcaSembol.GUNCELLEME:
                return t(Hareket.ZIPLA, Renk.BANT_ASAGI, yesil, 12f, 12f, 0f);
            case ParcaSembol.ERISILEBILIRLIK:
                return t(Hareket.ZIPLA, Renk.DALGA, mavi, 12f, 12f, 0f);
            case ParcaSembol.DIL:
                return t(Hareket.ZIPLA, Renk.PARILTI, mavi, 12f, 12f, 0f);
            case ParcaSembol.DEPOLAMA:
                return t(Hareket.ZIPLA, Renk.BANT_YUKARI, gri, 12f, 12f, 0f);
            case ParcaSembol.GIZLILIK:
            case ParcaSembol.HAKKINDA:
                return t(Hareket.ZIPLA, Renk.BANT_YUKARI, mavi, 12f, 12f, 0f);
            case ParcaSembol.BAGLI_CIHAZLAR:
                return t(Hareket.ZIPLA, Renk.DALGA, yesil, 12f, 12f, 0f);
            case ParcaSembol.NFC:
                return t(Hareket.ZIPLA, Renk.DALGA, mavi, 6f, 12f, 0f);
            case ParcaSembol.YANSITMA:
                return t(Hareket.ZIPLA, Renk.DALGA, mavi, 4f, 20f, 0f);
            case ParcaSembol.SIFIRLA:
                return t(Hareket.DON, Renk.NABIZ, turuncu, 12f, 12f, 200f);
            case ParcaSembol.KOYU_GORUNUM:
                return t(Hareket.DON, Renk.YOK, mavi, 12f, 12f, 180f);
            case ParcaSembol.SILGI:
                return kay(Renk.PARILTI, pembe, 3f, 0f);
            case ParcaSembol.YAPISTIR:
            case ParcaSembol.DOSYA:
                return t(Hareket.ZIPLA, Renk.BANT_ASAGI, mavi, 12f, 12f, 0f);
            case ParcaSembol.CEVIR_DIKEY:
                return t(Hareket.KIRP, Renk.YOK, mavi, 12f, 12f, 0f);
            case ParcaSembol.CEVIR_YATAY:
                return t(Hareket.SIKIS, Renk.YOK, mavi, 12f, 12f, 0f);
            case ParcaSembol.ONE_GETIR:
                return kay(Renk.BANT_YUKARI, mavi, -2f, -2f);
            case ParcaSembol.FARE:
                return kay(Renk.NABIZ, mavi, 3f, -2f);
            case ParcaSembol.DUR:
                return t(Hareket.SIKIS, Renk.NABIZ, kirmizi, 12f, 12f, 0f);
            case ParcaSembol.GONDER:
                return kay(Renk.BANT_YUKARI, mavi, 0f, -4f);
            case ParcaSembol.BUYUK_HARF:
                return kay(Renk.BANT_YUKARI, mavi, 0f, -3f);
            case ParcaSembol.HARF_SIL:
                return kay(Renk.NABIZ, kirmizi, -3f, 0f);
            case ParcaSembol.SINYAL:
                return t(Hareket.ZIPLA, Renk.DALGA, yesil, 4f, 20f, 0f);
            default:
                return t(Hareket.ZIPLA, Renk.YOK, mavi, 12f, 12f, 0f);
        }
    }

    // ------------------------------------------------------------------ the player of one drawable

    private static final float[] SALLANMA = {320f, 0.22f};
    private static final float[] TITREME = {1500f, 0.22f};
    private static final float[] KAYMA = {300f, 0.45f};
    private static final float TITREME_YOLU = 2f;

    /** The kick that takes a spring as far as [yol] from where it rests. */
    private static float vurus(float[] yay, float yol) {
        final double w = Math.sqrt(yay[0]);
        final double z = yay[1];
        final double k = Math.sqrt(1 - z * z);
        return (float) (yol * w * Math.exp(z / k * Math.atan(k / z)));
    }

    private final Tanim mTanim;
    private LoxySpringValue mIlerleme;
    private final LoxySpringValue mSalinim;
    private LoxySpringValue mOlcek;
    private final Paint mBoya = new Paint(Paint.ANTI_ALIAS_FLAG);
    private WeakReference<View> mHost;
    private Runnable mYenile;
    private boolean mCalisiyor;
    private int mKalpSayac;

    ParcaSembolEfekti(int id, Runnable yenile) {
        mTanim = tanim(id);
        mYenile = yenile;
        // the colour layer: a critically damped sweep (0.55 s response)
        mIlerleme = new LoxySpringValue(0f, com.loxy.common.LoxyMotion.spring(0.55f, 1f), (v, vel, s) -> {
            if (s && v >= 0.999f) {
                mCalisiyor = false;
                mIlerleme.snapTo(0f);
            }
            yenile();
        });
        // wiggles: an under-damped oscillator around 0, kicked; its value is the way itself (degrees, units of the grid)
        mSalinim = new LoxySpringValue(0f, SALLANMA, (v, vel, s) -> yenile());
        // bounces: the scale springs back past 1 and settles
        mOlcek = new LoxySpringValue(1f, new float[] {460f, 0.38f}, (v, vel, s) -> {
            if (s && mTanim.hareket == Hareket.KALP && mKalpSayac == 1) {
                mKalpSayac = 2;
                mOlcek.snapTo(1.16f);
                mOlcek.animateTo(1f);
            }
            yenile();
        });
    }

    void yenile() {
        View h = mHost == null ? null : mHost.get();
        if (h != null) h.postInvalidateOnAnimation();
        if (mYenile != null) mYenile.run();
    }

    public Tanim tanim() {
        return mTanim;
    }

    /** Plays the effect once; [host] is redrawn while it runs (may be null if the drawable has a callback). */
    public void oynat(View host) {
        mHost = host == null ? null : new WeakReference<>(host);
        mCalisiyor = true;
        mIlerleme.snapTo(0f);
        mIlerleme.animateTo(1f);
        switch (mTanim.hareket) {
            case ZIPLA:
                mOlcek.snapTo(0.8f);
                mOlcek.animateTo(1f);
                break;
            case SIKIS:
                mOlcek.snapTo(0.72f);
                mOlcek.animateTo(1f);
                break;
            case KALP:
                mKalpSayac = 1;
                mOlcek.snapTo(1.22f);
                mOlcek.animateTo(1f);
                break;
            case KIRP:
                mOlcek.snapTo(0.08f);
                mOlcek.animateTo(1f);
                break;
            case SALLAN:
                mSalinim.snapTo(0f);
                mSalinim.kick(vurus(SALLANMA, mTanim.a));
                break;
            case TITRE:
                mSalinim.snapTo(0f);
                mSalinim.setSpring(TITREME);
                mSalinim.kick(vurus(TITREME, TITREME_YOLU));
                break;
            case DON:
                mSalinim.snapTo(mTanim.a);
                mSalinim.setSpring(new float[] {260f, 0.55f});
                mSalinim.animateTo(0f);
                break;
            case KAY:
                mSalinim.snapTo(0f);
                mSalinim.setSpring(KAYMA);
                mSalinim.kick(vurus(KAYMA, 1f));
                break;
            default:
                break;
        }
        yenile();
    }

    public boolean calisiyor() {
        return mCalisiyor || Math.abs(mSalinim.value()) > 0.01f || Math.abs(mOlcek.value() - 1f) > 0.002f;
    }

    /** The motion, applied to a canvas already in the 24-unit grid. */
    void donustur(Canvas c) {
        float s = mSalinim.value();
        switch (mTanim.hareket) {
            case ZIPLA:
            case KALP: {
                float k = mOlcek.value();
                c.scale(k, k, mTanim.px, mTanim.py);
                break;
            }
            case SIKIS: {
                float k = mOlcek.value();
                c.scale(1f + (1f - k) * 0.35f, k, 12f, 12f);
                break;
            }
            case KIRP:
                c.scale(1f, Math.max(0.05f, mOlcek.value()), 12f, 12f);
                break;
            case SALLAN:
                c.rotate(Math.max(-mTanim.a * 1.4f, Math.min(mTanim.a * 1.4f, s)), mTanim.px, mTanim.py);
                break;
            case TITRE:
                c.translate(Math.max(-3f, Math.min(3f, s)), 0f);
                break;
            case DON:
                c.rotate(s, mTanim.px, mTanim.py);
                break;
            case KAY: {
                float u = Math.max(-1.2f, Math.min(1.2f, s));
                c.translate(mTanim.dx * u, mTanim.dy * u);
                break;
            }
            default:
                break;
        }
    }

    /**
     * The colour layer, drawn clipped to [sekil] (the symbol's path, already transformed by the canvas) with the
     * theme's system colour; [alfa] the symbol's own opacity.
     */
    void renkCiz(Canvas c, Path sekil, boolean koyu, int alfa) {
        float t = mIlerleme.value();
        if (!mCalisiyor || t <= 0.001f || mTanim.renk == Renk.YOK) return;
        int renk = LoxyColors.pick(mTanim.sistemRengi, koyu);
        int r = renk & 0x00FFFFFF;
        float sol = (float) Math.sin(Math.PI * Math.min(1f, t));
        int a = Math.round(alfa * Math.min(1f, sol * 1.4f));
        int on = (a << 24) | r;
        int bos = r;
        int save = c.save();
        c.clipPath(sekil);
        Shader sh;
        switch (mTanim.renk) {
            case BANT_YUKARI: {
                float y = 27f - 32f * t;
                sh = new LinearGradient(0f, y - 4f, 0f, y + 4f, new int[] {bos, on, on, bos},
                        new float[] {0f, 0.35f, 0.65f, 1f}, Shader.TileMode.CLAMP);
                break;
            }
            case BANT_ASAGI: {
                float y = -3f + 32f * t;
                sh = new LinearGradient(0f, y - 4f, 0f, y + 4f, new int[] {bos, on, on, bos},
                        new float[] {0f, 0.35f, 0.65f, 1f}, Shader.TileMode.CLAMP);
                break;
            }
            case PARILTI: {
                float x = -8f + 40f * t;
                sh = new LinearGradient(x - 5f, 26f, x + 5f, -2f, new int[] {bos, on, bos}, null,
                        Shader.TileMode.CLAMP);
                break;
            }
            case TARAMA: {
                float y = 3f + 18f * (0.5f - 0.5f * (float) Math.cos(Math.PI * 2 * t));
                sh = new LinearGradient(0f, y - 2.2f, 0f, y + 2.2f, new int[] {bos, on, bos}, null,
                        Shader.TileMode.CLAMP);
                break;
            }
            case DALGA: {
                float rr = 2f + 24f * t;
                sh = new RadialGradient(mTanim.px, mTanim.py, Math.max(0.5f, rr + 3.5f),
                        new int[] {bos, bos, on, bos}, new float[] {0f, Math.max(0f, (rr - 3.5f) / (rr + 3.5f)),
                        Math.max(0.01f, rr / (rr + 3.5f)), 1f}, Shader.TileMode.CLAMP);
                break;
            }
            case NABIZ:
            default:
                sh = null;
                mBoya.setColor((Math.round(alfa * 0.85f * sol) << 24) | r);
                break;
        }
        mBoya.setShader(sh);
        if (sh != null) mBoya.setColor(0xFFFFFFFF);
        c.drawRect(-4f, -4f, 28f, 28f, mBoya);
        mBoya.setShader(null);
        c.restoreToCount(save);
    }

    void dur() {
        mIlerleme.stop();
        mSalinim.stop();
        mOlcek.stop();
        mIlerleme.snapTo(0f);
        mSalinim.snapTo(0f);
        mOlcek.snapTo(1f);
        mCalisiyor = false;
    }
}
