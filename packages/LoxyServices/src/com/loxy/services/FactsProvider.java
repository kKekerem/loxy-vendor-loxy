/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

import com.loxy.common.LoxyCanvasStore;
import com.loxy.common.LoxyFacts;

/**
 * Item 399: gives the lock screen, the AOD and their editor what {@link LockFactsKeeper} knows. It tells of the user's
 * day (their next event, what they listen to), so only holders of {@link LoxyCanvasStore#PERMISSION} (signature) get it.
 */
public class FactsProvider extends ContentProvider {
    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        getContext().enforceCallingOrSelfPermission(LoxyCanvasStore.PERMISSION, "LoxyFacts");
        if (!LoxyFacts.METHOD_GET.equals(method)) throw new IllegalArgumentException("unknown method " + method);
        return LockFactsKeeper.now();
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] args) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] args) {
        return 0;
    }
}
