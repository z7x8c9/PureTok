package app.puretok.core;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.os.PowerManager;

/**
 * Battery & wake-lock guard for PureTok power efficiency mode.
 */
public final class PowerGuard {

    private static final long MAX_WAKELOCK_MS = 180_000L; // cap unbounded locks at 3 min

    private PowerGuard() {}

    public static void acquireWakeLock(PowerManager.WakeLock wl) {
        if (wl == null) return;
        if (PureConfig.isPowerSaver()) {
            wl.acquire(MAX_WAKELOCK_MS);
            return;
        }
        wl.acquire();
    }

    public static void acquireWakeLock(PowerManager.WakeLock wl, long timeoutMs) {
        if (wl == null) return;
        if (PureConfig.isPowerSaver() && timeoutMs > MAX_WAKELOCK_MS) {
            wl.acquire(MAX_WAKELOCK_MS);
            return;
        }
        wl.acquire(timeoutMs);
    }

    public static int scheduleJob(JobScheduler js, JobInfo job) {
        if (js == null || job == null) return JobScheduler.RESULT_FAILURE;
        if (PureConfig.isPowerSaver() || PureConfig.isTelemetryBlocked()) {
            ComponentName svc = job.getService();
            String cls = svc == null ? "" : svc.getClassName().toLowerCase();
            if (cls.contains("applog") || cls.contains("appsflyer") || cls.contains("slardar")
                    || cls.contains("monitor") || cls.contains("analytics") || cls.contains("push")
                    || cls.contains("preinstall") || cls.contains("attribution")) {
                return JobScheduler.RESULT_SUCCESS;
            }
        }
        return js.schedule(job);
    }
}
