package com.example.driversafe.data;

import android.app.job.JobParameters;
import android.app.job.JobService;

/** Periodic background check for new camera / road data. */
public final class DataUpdateJobService extends JobService {
    @Override
    public boolean onStartJob(JobParameters params) {
        Thread t = new Thread(() -> {
            DataUpdater.checkAndUpdate(this, false);
            jobFinished(params, false);
        }, "data-update");
        t.setPriority(Thread.MIN_PRIORITY + 1);
        t.start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true;
    }
}
