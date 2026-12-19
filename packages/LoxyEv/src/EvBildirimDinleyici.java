/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.anaekran;

import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/**
 * The phone's notification listener for Loxy's own surfaces (the lock screen's notifications, the island, Studio's
 * previews). The system binds it only after the user allows "Bildirim erişimi" for the app in Settings; nothing is
 * read before that. It keeps no copy of its own: every change is handed to {@link EvBildirim}, which turns it into
 * what the interface draws.
 *
 * <p>Its component also lets an app without the media permission follow the playing media
 * ({@code MediaSessionManager.getActiveSessions(listener)}), so the music widget works in Studio too.
 */
public final class EvBildirimDinleyici extends NotificationListenerService {

    private static volatile EvBildirimDinleyici sBagli;

    /** The connected listener (null = not allowed, or the system has not bound it yet). */
    static EvBildirimDinleyici bagli() {
        return sBagli;
    }

    @Override
    public void onListenerConnected() {
        sBagli = this;
        StatusBarNotification[] l;
        try {
            l = getActiveNotifications();
        } catch (RuntimeException e) {
            l = null;
        }
        EvBildirim.hepsi(getApplicationContext(), l, true, rozetler(getCurrentRanking()));
    }

    /** Which notifications may show on their app's icon, from the system's ranking. */
    private static java.util.Map<String, Boolean> rozetler(RankingMap r) {
        java.util.Map<String, Boolean> m = new java.util.HashMap<>();
        if (r == null) return m;
        Ranking k = new Ranking();
        for (String a : r.getOrderedKeys()) {
            if (r.getRanking(a, k)) m.put(a, k.canShowBadge());
        }
        return m;
    }

    @Override
    public void onNotificationRankingUpdate(RankingMap r) {
        EvBildirim.rozetler(rozetler(r));
    }

    @Override
    public void onListenerDisconnected() {
        if (sBagli == this) sBagli = null;
        EvBildirim.hepsi(getApplicationContext(), null, false);
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn, RankingMap r) {
        boolean rozet = true;
        if (r != null) {
            Ranking k = new Ranking();
            if (r.getRanking(sbn.getKey(), k)) rozet = k.canShowBadge();
        }
        EvBildirim.geldi(getApplicationContext(), sbn, rozet);
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn, RankingMap r, int neden) {
        EvBildirim.gitti(sbn.getKey());
    }

    /** Dismisses the notification [anahtar] (as the user swiping it away). */
    boolean kaldir(String anahtar) {
        try {
            cancelNotification(anahtar);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Dismisses every clearable notification. */
    boolean hepsiniKaldir() {
        try {
            cancelAllNotifications();
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }
}
