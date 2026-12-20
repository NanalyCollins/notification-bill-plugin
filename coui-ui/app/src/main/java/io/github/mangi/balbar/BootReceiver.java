package io.github.collins.balbar;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/** 开机/更新后拉起前台保活服务并排程兜底 Job（App 进程被杀后由系统重新拉起）。 */
public final class BootReceiver extends BroadcastReceiver {

    private static final String TAG = "BalBarBoot";

    @Override
    public void onReceive(Context context, Intent intent) {
        try {
            context.startForegroundService(new Intent(context, KeepAlive.class));
            Log.i(TAG, "keepalive started on " + (intent == null ? "?" : intent.getAction()));
        } catch (Throwable t) {
            Log.w(TAG, "start keepalive fail", t);
        }
        try {
            KeepAliveJobService.schedule(context);
        } catch (Throwable t) {
            Log.w(TAG, "schedule job fail", t);
        }
    }
}
