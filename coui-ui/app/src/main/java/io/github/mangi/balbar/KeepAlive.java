package io.github.collins.balbar;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;
import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStreamReader;

/**
 * 保活用的前台服务：给 balbar 一个前台进程身份，避免被 vivo 冻结/低内存杀掉；
 * 同时常驻通知里显示默认数据卡信息（剩余/话费），不再包含「联网卡」字样与槽位标签。
 */
public class KeepAlive extends Service {

    private static final String CH = "balbar_keep";

    @Override
    public void onCreate() {
        super.onCreate();
        try {
            ensureChannel(this);
            Notification n = build(this);
            startForeground(1, n);
            Log.i("BalBarKeep", "foreground started");
        } catch (Throwable t) {
            Log.w("BalBarKeep", "startForeground failed: " + t);
        }
        try {
            A11yKeeper.schedule(this);   // 统一由无障碍保活定时器驱动周期刷新（联通按卡1、其它按卡2间隔）
            Log.i("BalBarKeep", "api scheduler started");
        } catch (Throwable t) {
            Log.w("BalBarKeep", "api schedule failed: " + t);
        }
        try {
            KeepAliveJobService.schedule(this);   // 15 分钟兜底 Job：服务被杀后由系统拉起
        } catch (Throwable t) {
            Log.w("BalBarKeep", "job schedule failed: " + t);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            A11yKeeper.schedule(this);   // 幂等：服务被重新拉起时补一次调度
        } catch (Throwable ignored) {
        }
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private static void ensureChannel(Context c) {
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(NOTIFICATION_SERVICE);
            if (nm == null) return;
            NotificationChannel ch = new NotificationChannel(CH, "话费状态栏", NotificationManager.IMPORTANCE_MIN);
            ch.setShowBadge(false);
            ch.setSound(null, null);
            ch.enableVibration(false);
            nm.createNotificationChannel(ch);
        } catch (Throwable ignored) {
        }
    }

    private static Notification build(Context c) {
        String full = netCardText(c);
        // 折叠态也要显示流量与余额（用紧凑写法，避免和展开态一字不差）
        String shortText = full.replace(" 剩余 ", " ").replace("剩余 ", "")
                .replace(" ｜ 话费 ", " · ¥").replace("话费 ", "¥").replace(" 元", "");
        if (shortText.length() > 48) shortText = shortText.substring(0, 48);
        return new Notification.Builder(c, CH)
                .setSmallIcon(android.R.drawable.stat_notify_sync)
                .setContentTitle("话费状态栏")
                .setContentText(shortText)
                .setStyle(new Notification.BigTextStyle().bigText(full))
                .setOngoing(true)
                .setPriority(Notification.PRIORITY_MIN)
                .build();
    }

    /** 别处（刷新成功后）调用：重发同 id 通知，更新默认数据卡信息。 */
    public static void updateNotif(Context c) {
        try {
            // 只在 App 自身进程发；模块在 SystemUI 进程里也会调到这里，必须跳过，否则会出现第二条通知
            if (!"io.github.collins.balbar".equals(c.getPackageName())) return;
            ensureChannel(c);
            NotificationManager nm = (NotificationManager) c.getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(1, build(c));
        } catch (Throwable ignored) {
        }
    }

    /** 默认数据卡信息：运营商名 + 剩余/话费（不含「联网卡」字样、不含槽位标签）。 */
    static String netCardText(Context c) {
        try {
            SharedPreferences sp = c.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
            String c1 = nz(sp.getString(Common.KEY_CARRIER1, ""));
            String c2 = nz(sp.getString(Common.KEY_CARRIER2, ""));
            String r1 = nz(sp.getString(Common.KEY_REMAIN1, ""));
            String b1 = nz(sp.getString(Common.KEY_BALANCE1, ""));
            String r2 = nz(sp.getString(Common.KEY_REMAIN2, ""));
            String b2 = nz(sp.getString(Common.KEY_BALANCE2, ""));

            int slot = resolveDataSlot(c);
            String carrier = null;
            try {
                int v = Settings.Global.getInt(c.getContentResolver(), "multi_sim_data_call", -1);
                if (v == 0 || v == 1) {
                    slot = v;   // 老式：直接是槽位
                } else if (v > 0) {
                    try {
                        SubscriptionManager sm = (SubscriptionManager) c.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE);
                        SubscriptionInfo si = sm == null ? null : sm.getActiveSubscriptionInfo(v);
                        if (si != null) {
                            slot = si.getSimSlotIndex();
                            CharSequence cn = si.getCarrierName();
                            if (cn != null) carrier = cn.toString();
                        }
                    } catch (Throwable ignored) {
                    }
                }
            } catch (Throwable ignored) {
            }
            if (carrier == null) {
                try {
                    TelephonyManager tm = (TelephonyManager) c.getSystemService(Context.TELEPHONY_SERVICE);
                    String op = tm == null ? null : tm.getNetworkOperatorName();
                    if (op != null && !op.trim().isEmpty()) carrier = op.trim();
                } catch (Throwable ignored) {
                }
            }
            // 用运营商名回推槽位
            if (slot < 0 && carrier != null) {
                if (!c1.isEmpty() && (carrier.contains(c1) || c1.contains(carrier))) slot = 0;
                else if (!c2.isEmpty() && (carrier.contains(c2) || c2.contains(carrier))) slot = 1;
            }

            if (slot == 0 || slot == 1) {
                String name = slot == 0 ? c1 : c2;
                String rem = slot == 0 ? r1 : r2;
                String bal = slot == 0 ? b1 : b2;
                StringBuilder s = new StringBuilder();
                if (!name.isEmpty()) s.append(name);
                if (!rem.isEmpty()) s.append(s.length() > 0 ? " 剩余 " : "剩余 ").append(rem);
                if (!bal.isEmpty()) s.append(s.length() > 0 ? " ｜ 话费 " : "话费 ").append(bal).append(" 元");
                String out = s.toString().trim();
                return out.isEmpty() ? "剩余 " + (slot == 0 ? r1 : r2) : out;
            }

            // 无法确定槽位：显示两卡摘要
            StringBuilder s = new StringBuilder();
            if (!c1.isEmpty()) s.append(c1).append(" 剩 ").append(r1.isEmpty() ? "--" : r1);
            if (!c2.isEmpty()) s.append(s.length() > 0 ? " ／ " : "").append(c2).append(" 剩 ").append(r2.isEmpty() ? "--" : r2);
            return s.toString().trim();
        } catch (Throwable t) {
            return "读取失败";
        }
    }

    /** 用 root 缓存查「默认数据卡」所在槽位（data subId -> sim_id），10 分钟缓存。 */
    private static int resolveDataSlot(Context c) {
        SharedPreferences sp = c.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        int cached = sp.getInt("data_slot2", -2);
        long ts = sp.getLong("data_slot2_ts", 0L);
        if (cached != -2 && now - ts < 600000L) return cached;
        int slot = -1;
        try {
            String cmd = "v=$(settings get global multi_sim_data_call); "
                    + "content query --uri content://telephony/siminfo 2>/dev/null "
                    + "| grep \"_id=$v,\" | grep -o \"sim_id=[0-9-]*\" | head -1 | cut -d= -f2";
            Process p = Runtime.getRuntime().exec(new String[]{"/system/bin/su", "-c", cmd});
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String l = r.readLine();
            try { p.waitFor(); } catch (Throwable ignored) {}
            if (l != null) {
                l = l.trim();
                if (!l.isEmpty()) slot = Integer.parseInt(l);
            }
        } catch (Throwable ignored) {
        }
        if (slot >= 0) sp.edit().putInt("data_slot2", slot).putLong("data_slot2_ts", now).apply();
        return slot;
    }

    private static String nz(String s) {
        return s == null ? "" : s.trim();
    }
}