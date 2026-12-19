/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.anaekran;

import android.Manifest;
import android.content.ContentUris;
import android.content.Intent;
import android.database.ContentObserver;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.provider.ContactsContract;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The user's own people, for the surfaces that show someone (a call in the island, the share sheet's row, a
 * message): the favourites first, then the most recently contacted, with their real pictures and numbers. Nothing
 * is invented — without the contacts permission the list is empty and {@link #hata()} says why; a phone with no
 * contacts has an empty list.
 */
public final class EvKisiler extends EvVeri.EvKaynak {

    /** One person. */
    public static final class Kisi {
        public final long kimlik;
        public final String ad;
        public final String harfler;
        public final int renk;
        public Bitmap foto;
        public String telefon;
        public boolean favori;
        public final String arama;

        Kisi(long kimlik, String ad, String arama) {
            this.kimlik = kimlik;
            this.ad = ad;
            this.harfler = EvArama.harfler(ad);
            this.renk = EvArama.avatarRengi(ad);
            this.arama = arama;
        }

        /** The person's card in Contacts. */
        public Intent kart() {
            return new Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI,
                    kimlik)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }

        /** Dials the person (the dialer opens with the number; Loxy never calls by itself). */
        public Intent ara() {
            return telefon == null ? kart()
                    : new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", telefon, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }

        /** A new message to the person. */
        public Intent mesaj() {
            return telefon == null ? kart()
                    : new Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", telefon, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
    }

    private static final int EN_COK = 16;
    private volatile List<Kisi> mKisiler = Collections.emptyList();
    private boolean mIzliyor;
    private final ContentObserver mGozcu = new ContentObserver(v.ana) {
        @Override
        public void onChange(boolean kendi) {
            yenile();
        }
    };

    EvKisiler(EvVeri v) {
        super(v);
    }

    /** The people, favourites first (at most 16). */
    public List<Kisi> liste() {
        return mKisiler;
    }

    /** The first [n]. */
    public List<Kisi> ilk(int n) {
        List<Kisi> l = mKisiler;
        return l.size() <= n ? l : l.subList(0, n);
    }

    @Override
    void basla() {
        if (!v.izin(Manifest.permission.READ_CONTACTS)) {
            hata = "Kişi izni yok";
            mKisiler = Collections.emptyList();
            degisti();
            return;
        }
        hata = null;
        try {
            c.getContentResolver().registerContentObserver(ContactsContract.Contacts.CONTENT_URI, true, mGozcu);
            mIzliyor = true;
        } catch (RuntimeException e) {
            mIzliyor = false;
        }
        yenile();
    }

    @Override
    void dur() {
        if (mIzliyor) c.getContentResolver().unregisterContentObserver(mGozcu);
        mIzliyor = false;
    }

    @Override
    void yenile() {
        if (!v.izin(Manifest.permission.READ_CONTACTS)) return;
        v.arkada(() -> {
            List<Kisi> l = oku();
            mKisiler = l;
            hata = null;
            degisti();
        });
    }

    private List<Kisi> oku() {
        List<Kisi> l = new ArrayList<>();
        String[] p = {ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
                ContactsContract.Contacts.STARRED, ContactsContract.Contacts.LOOKUP_KEY,
                ContactsContract.Contacts.HAS_PHONE_NUMBER};
        // favourites, then whoever was contacted last (the provider keeps that), then by name
        String sira = ContactsContract.Contacts.STARRED + " DESC, " + ContactsContract.Contacts.LAST_TIME_CONTACTED
                + " DESC, " + ContactsContract.Contacts.DISPLAY_NAME_PRIMARY + " COLLATE LOCALIZED ASC";
        try (Cursor k = c.getContentResolver().query(ContactsContract.Contacts.CONTENT_URI, p,
                ContactsContract.Contacts.DISPLAY_NAME_PRIMARY + " IS NOT NULL", null, sira)) {
            if (k == null) return l;
            while (k.moveToNext() && l.size() < EN_COK) {
                long id = k.getLong(0);
                String ad = k.getString(1);
                if (ad == null || ad.trim().isEmpty()) continue;
                Kisi s = new Kisi(id, ad.trim(), k.getString(3));
                s.favori = k.getInt(2) != 0;
                if (k.getInt(4) != 0) s.telefon = telefon(id);
                s.foto = foto(id);
                l.add(s);
            }
        } catch (RuntimeException e) {
            hata = "Kişiler okunamadı";
        }
        return l;
    }

    private String telefon(long id) {
        String[] p = {ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY};
        try (Cursor k = c.getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, p,
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID + "=?", new String[] {String.valueOf(id)},
                ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY + " DESC")) {
            if (k != null && k.moveToFirst()) return k.getString(0);
        } catch (RuntimeException e) {
            return null;
        }
        return null;
    }

    private Bitmap foto(long id) {
        Uri u = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, id);
        try (InputStream in = ContactsContract.Contacts.openContactPhotoInputStream(c.getContentResolver(), u,
                false)) {
            if (in == null) return null;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 1;
            return BitmapFactory.decodeStream(in, null, o);
        } catch (Exception e) {
            return null;
        }
    }
}
