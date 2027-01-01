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
 * Looks at the update server twice a day while there is a network, and takes what the user lets it take. What has to come
 * down waits for Wi-Fi and the charger ({@link #indirmeyiPlanla}); a job that is stopped goes on where it was. Planned at
 * every start of Loxy services; persisted across restarts.
 */
public class GuncellemeIsi extends JobService {

    static final int IS_KIMLIGI = 0x4C6F7879;
    private static final int INDIRME_KIMLIGI = 0x4C6F787A;
    private static final long ARALIK = 12L * 60 * 60 * 1000;
    private static final long ESNEKLIK = 2L * 60 * 60 * 1000;

    /** Plans the periodic look (once; JobScheduler keeps it). */
    public static void planla(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js == null || js.getPendingJob(IS_KIMLIGI) != null) return;
        js.schedule(new JobInfo.Builder(IS_KIMLIGI, new ComponentName(c, GuncellemeIsi.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(ARALIK, ESNEKLIK)
                .setPersisted(true)
                .build());
    }

    /** Something is waiting to come down: as soon as the phone is on Wi-Fi and on the charger. */
    static void indirmeyiPlanla(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js == null || js.getPendingJob(INDIRME_KIMLIGI) != null) return;
        js.schedule(new JobInfo.Builder(INDIRME_KIMLIGI, new ComponentName(c, GuncellemeIsi.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
                .setRequiresCharging(true)
                .setPersisted(true)
                .build());
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        GuncellemeYoneticisi.al(this).otomatik(() -> jobFinished(params, false));
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        GuncellemeYoneticisi.al(this).durdur();
        return true;
    }
}
