package su.dsr.f515gtweaks;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

public class UpdateJobService extends JobService {
    private static final int JOB_UPDATE = 4705;
    private static final int JOB_UPDATE_KICK = 4706;
    private static final long PERIOD_MS = 60L * 60L * 1000L;

    private volatile Thread worker;

    @Override
    public boolean onStartJob(final JobParameters params) {
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    if (UpdateManager.isAutoUpdateEnabled(UpdateJobService.this)) {
                        UpdateManager.runUpdate(UpdateJobService.this);
                    } else {
                        UpdateManager.cleanupLeftovers(UpdateJobService.this);
                    }
                } catch (Throwable ignored) {
                }
                if (!Thread.currentThread().isInterrupted()) {
                    jobFinished(params, false);
                }
            }
        }, "gtweaks-update");
        this.worker = t;
        t.start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        Thread t = this.worker;
        this.worker = null;
        if (t != null) t.interrupt();
        return true;
    }

    static void scheduleAutoUpdate(Context context) {
        try {
            JobScheduler scheduler = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (scheduler == null) return;
            try {
                java.lang.reflect.Method pending = JobScheduler.class.getMethod("getPendingJob", int.class);
                if (pending.invoke(scheduler, JOB_UPDATE) != null) return;
            } catch (Throwable ignored) {
            }
            JobInfo info = new JobInfo.Builder(JOB_UPDATE, new ComponentName(context, UpdateJobService.class))
                    .setPersisted(true)
                    .setPeriodic(PERIOD_MS)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .build();
            scheduler.schedule(info);
        } catch (Throwable ignored) {
        }
    }

    static void scheduleImmediateCheck(Context context) {
        try {
            JobScheduler scheduler = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (scheduler == null) return;
            JobInfo info = new JobInfo.Builder(JOB_UPDATE_KICK, new ComponentName(context, UpdateJobService.class))
                    .setMinimumLatency(25000L)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .build();
            scheduler.schedule(info);
        } catch (Throwable ignored) {
        }
    }

    static void cancelAutoUpdate(Context context) {
        try {
            JobScheduler scheduler = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (scheduler != null) {
                scheduler.cancel(JOB_UPDATE);
                scheduler.cancel(JOB_UPDATE_KICK);
            }
        } catch (Throwable ignored) {
        }
    }
}
