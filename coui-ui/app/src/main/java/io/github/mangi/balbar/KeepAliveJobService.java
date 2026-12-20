package io.github.collins.balbar;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/** 15 分钟兜底：前台服务被杀后由 JobScheduler 拉起 App 进程并恢复保活/调度。 */
public final class KeepAliveJobService extends JobService {

    private static final String TAG = "BalBarJob";
    private static final int JOB_ID = 0x62616c; // "bal"

    static void schedule(Context c) {
        try {
            JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js == null) return;
            JobInfo job = new JobInfo.Builder(JOB_ID, new ComponentName(c, KeepAliveJobService.class))
                    .setPeriodic(15 * 60 * 1000L)
                    .setPersisted(true)
                    .build();
            js.schedule(job);
        } catch (Throwable t) {
            Log.w(TAG, "schedule fail", t);
        }
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        Log.i(TAG, "job start");
        try {
            startForegroundService(new Intent(this, KeepAlive.class));
        } catch (Throwable t) {
            Log.w(TAG, "start keepalive fail", t);
        }
        try {
            A11yKeeper.schedule(this);
        } catch (Throwable t) {
            Log.w(TAG, "schedule a11y fail", t);
        }
        return false;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true;
    }
}
