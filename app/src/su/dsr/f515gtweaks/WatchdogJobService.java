package su.dsr.f515gtweaks;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

import java.util.HashMap;
import java.util.Map;

public class WatchdogJobService extends JobService {
    private static final int JOB_WATCHDOG = 4701;
    private static final int JOB_KICK = 4702;
    private final Map<Integer, Thread> workers = new HashMap<Integer, Thread>();

    @Override
    public boolean onStartJob(final JobParameters params) {
        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    TweakManager.repairIfNeeded(WatchdogJobService.this);
                } catch (Throwable ignored) {
                }
                boolean interrupted = Thread.currentThread().isInterrupted();
                synchronized (WatchdogJobService.this.workers) {
                    Thread current = WatchdogJobService.this.workers.get(params.getJobId());
                    if (current == Thread.currentThread()) {
                        WatchdogJobService.this.workers.remove(params.getJobId());
                    }
                }
                if (!interrupted) {
                    jobFinished(params, false);
                }
            }
        }, "gtweaks-job");
        synchronized (this.workers) {
            this.workers.put(params.getJobId(), thread);
        }
        thread.start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        Thread thread;
        synchronized (this.workers) {
            thread = this.workers.remove(params.getJobId());
        }
        if (thread != null) {
            thread.interrupt();
        }
        return true;
    }

    static void scheduleWatchdog(Context context) {
        try {
            JobScheduler scheduler = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (scheduler == null) {
                return;
            }
            try {
                java.lang.reflect.Method pending = JobScheduler.class.getMethod("getPendingJob", int.class);
                if (pending.invoke(scheduler, JOB_WATCHDOG) != null) {
                    return;
                }
            } catch (Throwable ignored) {
            }
            JobInfo info = new JobInfo.Builder(JOB_WATCHDOG, new ComponentName(context, WatchdogJobService.class))
                    .setPersisted(true)
                    .setPeriodic(15L * 60L * 1000L)
                    .build();
            scheduler.schedule(info);
        } catch (Throwable ignored) {
        }
    }

    static void scheduleKick(Context context) {
        scheduleKickDelayed(context, 1000L);
    }

    static void scheduleKickDelayed(Context context, long delayMs) {
        try {
            JobScheduler scheduler = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (scheduler == null) {
                return;
            }
            long delay = Math.max(0L, delayMs);
            JobInfo.Builder builder = new JobInfo.Builder(JOB_KICK, new ComponentName(context, WatchdogJobService.class))
                    .setPersisted(false);
            if (delay <= 0L) {
                builder.setOverrideDeadline(1000L);
            } else {
                builder.setMinimumLatency(delay);
            }
            scheduler.schedule(builder.build());
        } catch (Throwable ignored) {
        }
    }

    static void cancelWatchdog(Context context) {
        try {
            JobScheduler scheduler = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (scheduler == null) {
                return;
            }
            scheduler.cancel(JOB_WATCHDOG);
            scheduler.cancel(JOB_KICK);
        } catch (Throwable ignored) {
        }
    }
}
