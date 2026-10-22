/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Binder;
import android.os.Bundle;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;
import android.util.Log;

import com.loxy.shortcuts.contract.ShortcutsContract;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * content://com.loxy.services.bridge: system facts the Kestirmeler editor needs and cannot read
 * as a normal app (saved Wi-Fi networks, paired Bluetooth devices, which hardware exists).
 * Only {@link #call} is used; it checks com.loxy.permission.SHORTCUTS itself because provider
 * read / write permissions do not cover call().
 */
public class ShortcutBridgeProvider extends ContentProvider {
    private static final String TAG = "LoxyShortcutBridge";

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        Context c = getContext();
        if (c == null) return null;
        if (c.checkCallingPermission(ShortcutsContract.PERMISSION)
                != PackageManager.PERMISSION_GRANTED) {
            throw new SecurityException("Requires " + ShortcutsContract.PERMISSION);
        }
        long token = Binder.clearCallingIdentity();
        try {
            switch (method) {
                case ShortcutsContract.METHOD_WIFI_NETWORKS:
                    return wifiNetworks(c);
                case ShortcutsContract.METHOD_BT_DEVICES:
                    return bluetoothDevices(c);
                case ShortcutsContract.METHOD_CAPABILITIES:
                    return capabilities(c);
                default:
                    return null;
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "call " + method + " failed", e);
            return new Bundle();
        } finally {
            Binder.restoreCallingIdentity(token);
        }
    }

    static String unquote(String ssid) {
        if (ssid == null) return null;
        if (ssid.length() >= 2 && ssid.startsWith("\"") && ssid.endsWith("\"")) {
            return ssid.substring(1, ssid.length() - 1);
        }
        return WifiManager.UNKNOWN_SSID.equals(ssid) ? null : ssid;
    }

    @SuppressWarnings("deprecation") // getConnectionInfo: the system uid gets the real SSID
    private static Bundle wifiNetworks(Context c) {
        Bundle b = new Bundle();
        WifiManager wifi = c.getSystemService(WifiManager.class);
        ArrayList<String> names = new ArrayList<>();
        if (wifi != null) {
            List<WifiConfiguration> saved = wifi.getPrivilegedConfiguredNetworks();
            if (saved != null) {
                for (WifiConfiguration w : saved) {
                    String s = unquote(w.SSID);
                    if (s != null && !s.isEmpty() && !names.contains(s)) names.add(s);
                }
            }
            WifiInfo info = wifi.getConnectionInfo();
            String current = info == null ? null : unquote(info.getSSID());
            if (current != null && !current.isEmpty()) {
                b.putString(ShortcutsContract.KEY_CURRENT, current);
                if (!names.contains(current)) names.add(0, current);
            }
        }
        b.putStringArrayList(ShortcutsContract.KEY_NAMES, names);
        return b;
    }

    private static Bundle bluetoothDevices(Context c) {
        Bundle b = new Bundle();
        ArrayList<String> names = new ArrayList<>();
        ArrayList<String> addresses = new ArrayList<>();
        BluetoothManager bm = c.getSystemService(BluetoothManager.class);
        BluetoothAdapter bt = bm == null ? null : bm.getAdapter();
        Set<BluetoothDevice> bonded = bt == null ? null : bt.getBondedDevices();
        if (bonded != null) {
            for (BluetoothDevice d : bonded) {
                String name = d.getAlias();
                if (name == null || name.isEmpty()) name = d.getName();
                if (name == null || name.isEmpty()) name = d.getAddress();
                names.add(name);
                addresses.add(d.getAddress());
            }
        }
        b.putStringArrayList(ShortcutsContract.KEY_NAMES, names);
        b.putStringArrayList(ShortcutsContract.KEY_ADDRESSES, addresses);
        return b;
    }

    private static Bundle capabilities(Context c) {
        Bundle b = new Bundle();
        b.putBoolean(ShortcutsContract.KEY_TORCH, LoxyActions.get(c).hasTorch());
        b.putBoolean(ShortcutsContract.KEY_WIFI, c.getSystemService(WifiManager.class) != null);
        BluetoothManager bm = c.getSystemService(BluetoothManager.class);
        b.putBoolean(ShortcutsContract.KEY_BLUETOOTH, bm != null && bm.getAdapter() != null);
        TelephonyManager tm = c.getSystemService(TelephonyManager.class);
        b.putBoolean(ShortcutsContract.KEY_MOBILE_DATA, tm != null && tm.isDataCapable()
                && SubscriptionManager.isValidSubscriptionId(
                        SubscriptionManager.getDefaultDataSubscriptionId()));
        return b;
    }

    // Data rows are not offered here.
    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs,
            String sortOrder) {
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
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
