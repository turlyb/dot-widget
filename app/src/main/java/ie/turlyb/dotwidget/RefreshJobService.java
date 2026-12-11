package ie.turlyb.dotwidget;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/** Background refresh: every 15 minutes (Android's minimum), plus one-off runs. */
public class RefreshJobService extends JobService {

    private static final int PERIODIC_ID = 5101;
    private static final int ONE_OFF_ID = 5102;
    private static final long PERIOD_MS = 15 * 60 * 1000L;

    /** Schedule the 15-minute job if it isn't already (re-scheduling would reset its timer). */
    static void ensurePeriodic(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js == null || js.getPendingJob(PERIODIC_ID) != null) return;
        js.schedule(new JobInfo.Builder(PERIODIC_ID, new ComponentName(c, RefreshJobService.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(PERIOD_MS)
                .setPersisted(true)
                .build());
    }

    /** Run once as soon as there's a network connection. */
    static void runSoon(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js == null) return;
        js.schedule(new JobInfo.Builder(ONE_OFF_ID, new ComponentName(c, RefreshJobService.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .build());
    }

    static void cancelAll(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js == null) return;
        js.cancel(PERIODIC_ID);
        js.cancel(ONE_OFF_ID);
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        Context app = getApplicationContext();
        new Thread(() -> {
            Fetcher.refreshAndRender(app);
            jobFinished(params, false); // a failure is shown on the widget; the next period retries
        }, "dot-job").start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true;
    }
}
