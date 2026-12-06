package io.github.collins.balbar;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

/**
 * 保活用的前台服务：给 balbar 一个前台进程身份，避免被 vivo 的冻结/低内存机制杀掉，
 * 这样它里面的无障碍服务（BalbarA11y）才能持续接收营业厅界面的变化；
 * 同时在这里起「接口同步」定时器（UnicomApi），用保存的联通 Cookie 直接拉话费/流量。
 */
public class KeepAlive extends Service {

    private static final String CH = "balbar_keep";

    @Override
    public void onCreate() {
        super.onCreate();
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm != null) {
                NotificationChannel ch = new NotificationChannel(
                        CH, "话费状态栏", NotificationManager.IMPORTANCE_MIN);
                ch.setShowBadge(false);
                ch.setSound(null, null);
                ch.enableVibration(false);
                nm.createNotificationChannel(ch);
            }
            Notification n = new Notification.Builder(this, CH)
                    .setSmallIcon(android.R.drawable.stat_notify_sync)
                    .setContentTitle("话费状态栏")
                    .setContentText("正在读取营业厅话费/流量")
                    .setOngoing(true)
                    .setPriority(Notification.PRIORITY_MIN)
                    .build();
            startForeground(1, n);
            Log.i("BalBarKeep", "foreground started");
        } catch (Throwable t) {
            Log.w("BalBarKeep", "startForeground failed: " + t);
        }
        try {
            UnicomApi.schedule(this);
            AutoCookie.schedule(this);
            A11yKeeper.schedule(this);
            Log.i("BalBarKeep", "api scheduler started");
        } catch (Throwable t) {
            Log.w("BalBarKeep", "api schedule failed: " + t);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
