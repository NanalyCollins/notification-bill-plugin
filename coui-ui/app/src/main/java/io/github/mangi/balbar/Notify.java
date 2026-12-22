package io.github.collins.balbar;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Log;

/**
 * 提醒：话费余额不足 10 元、流量剩余降到 10G/5G/1G/0G 时各发一条通知（每档只提醒一次，回升后重新武装）。
 * 流量按绝对剩余 GB 判断，无需套餐总量。
 */
final class Notify {

    static final String TAG = "BalBarNotify";
    static final String CH = "balbar_alert";
    static final int[] TH = {10, 5, 1, 0};
    private static final int FEE_LOW = 10;

    private Notify() {
    }

    static void ensureChannel(Context c) {
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null) {
                    NotificationChannel ch = new NotificationChannel(CH, "话费流量提醒", NotificationManager.IMPORTANCE_DEFAULT);
                    ch.setShowBadge(true);
                    nm.createNotificationChannel(ch);
                }
            }
        } catch (Throwable t) {
        }
    }

    static void post(Context c, int id, String title, String text) {
        try {
            ensureChannel(c);
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            Intent i = new Intent(c, MainActivity.class);
            i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent p = PendingIntent.getActivity(c, id, i,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification n = new Notification.Builder(c, CH)
                    .setSmallIcon(android.R.drawable.stat_notify_error)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setStyle(new Notification.BigTextStyle().bigText(text))
                    .setAutoCancel(true)
                    .setContentIntent(p)
                    .build();
            nm.notify(id, n);
            Log.i(TAG, "post id=" + id + " | " + title + " | " + text);
        } catch (Throwable t) {
            Log.w(TAG, "post fail", t);
        }
    }

    static void check(Context c) {
        // SystemUI 进程不发提醒：通知应以插件身份由 App 进程发出，避免重复/归属异常
        if (Common.SYSTEMUI.equals(c.getPackageName())) return;
        try {
            SharedPreferences sp = c.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
            checkSlot(c, sp, 1);
            checkSlot(c, sp, 2);
        } catch (Throwable t) {
            Log.w(TAG, "check fail", t);
        }
    }

    private static void checkSlot(Context c, SharedPreferences sp, int slot) {
        String carrier = sp.getString(slot == 1 ? Common.KEY_CARRIER1 : Common.KEY_CARRIER2, "");
        if (carrier == null || carrier.isEmpty()) carrier = "卡" + slot;
        String tag = carrier + "（卡" + slot + "）";

        // 话费 < 10（num 无单位原样返回元；-1 为解析失败哨兵，其余负数是欠费，同样提醒）
        double fee = StatsStore.num(sp.getString(slot == 1 ? Common.KEY_BALANCE1 : Common.KEY_BALANCE2, ""));
        String feeKey = "alert_fee" + slot;
        if (fee != -1 && fee < FEE_LOW) {
            if (!sp.getBoolean(feeKey, false)) {
                post(c, 1100 + slot, "话费余额不足", tag + " 话费仅剩 " + trim(fee) + " 元（低于 " + FEE_LOW + " 元），请及时充值。");
                sp.edit().putBoolean(feeKey, true).apply();
            }
        } else if (fee >= FEE_LOW + 1) {
            if (sp.getBoolean(feeKey, false)) sp.edit().putBoolean(feeKey, false).apply();
        }

        // 流量剩余（StatsStore.num 已把 MB/KB/TB 统一换算为 GB；-1 为解析失败）
        double remain = StatsStore.num(sp.getString(slot == 1 ? Common.KEY_REMAIN1 : Common.KEY_REMAIN2, ""));
        if (remain == -1) return;
        String gbKey = "alert_gb" + slot;
        int last = sp.getInt(gbKey, 99999);
        for (int t : TH) {
            if (remain <= t && t < last) {
                post(c, 1200 + slot, "流量不足提醒",
                        tag + " 剩余流量约 " + trim(remain) + "GB（不足 " + t + "GB）");
                last = t;
                sp.edit().putInt(gbKey, last).apply();
                break;
            }
        }
        if (remain > TH[0] + 1 && last != 99999) {
            sp.edit().putInt(gbKey, 99999).apply();
        }
    }

    private static String trim(double v) {
        if (Math.abs(v - Math.rint(v)) < 0.001) return String.valueOf((long) Math.rint(v));
        return String.format(java.util.Locale.US, "%.2f", v);
    }

    private static String trim1(double v) {
        return String.format(java.util.Locale.US, "%.1f", v);
    }
}
