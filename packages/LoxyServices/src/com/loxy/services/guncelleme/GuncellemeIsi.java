/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services.guncelleme;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/**
 * Looks at the Loxy update server twice a day while there is a network ("Kendiliğinden denetle"), and quietly takes
 * the app and feature updates the user allowed. Planned at every start of Loxy services; persisted across reboots.
 */
public class GuncellemeIsi extends JobService {

    static final int IS_KIMLIGI = 0x4C6F7879;
    private static final long ARALIK = 12L * 60 * 60 * 1000;
    private static final long ESNEKLIK = 2L * 60 * 60 * 1000;

    /** Plans the periodic check (once; JobScheduler keeps it). */
    public static void planla(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js == null || js.getPendingJob(IS_KIMLIGI) != null) return;
        js.schedule(new JobInfo.Builder(IS_KIMLIGI, new ComponentName(c, GuncellemeIsi.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(ARALIK, ESNEKLIK)
                .setPersisted(true)
                .build());
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        GuncellemeYoneticisi y = GuncellemeYoneticisi.al(this);
        if (!y.ayar(GuncellemeYoneticisi.AYAR_DENETLE, true)) return false;
        y.otomatik(() -> jobFinished(params, false));
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        GuncellemeYoneticisi.al(this).durdur();
        return true;
    }
}
