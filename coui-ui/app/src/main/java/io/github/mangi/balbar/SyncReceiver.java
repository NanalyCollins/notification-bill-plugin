package io.github.collins.balbar;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.util.Log;

import org.json.JSONObject;

/**
 * SystemUI -> App 的两条通道：
 *  - ACTION_SYNC：同步到的数据回传，写入 App prefs 并刷新统计/提醒/小组件；
 *  - ACTION_RENEW：SystemUI 进程没有 su，Cookie/浏览器续期回 App 做。
 * 主通道是 SyncProvider.call()（避免 SystemUI 发非 protected 广播触发 am_wtf），
 * 广播只作为 provider 不可用时的降级。两条通道都校验发送方是 SystemUI。
 */
public final class SyncReceiver extends BroadcastReceiver {

    private static final String TAG = "BalBarSync";

    static boolean fromSystemUi(Context context, BroadcastReceiver r) {
        int uid = -1;
        try {
            uid = r.getSentFromUid();
        } catch (Throwable ignored) {
        }
        int sysUid = -1;
        try {
            ApplicationInfo ai = context.getPackageManager()
                    .getApplicationInfo(Common.SYSTEMUI, 0);
            sysUid = ai.uid;
        } catch (Throwable ignored) {
        }
        // fail-closed：广播只是降级通道，无法校验发送方时一律拒绝；
        // 主通道 SyncProvider.call() 有 Binder uid 校验，不受此影响。
        if (uid < 0 || sysUid < 0) return false;
        return uid == sysUid;
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        try {
            if (intent == null) return;
            String action = intent.getAction();
            if (!Common.ACTION_SYNC.equals(action) && !Common.ACTION_RENEW.equals(action)) return;
            if (!fromSystemUi(context, this)) {
                Log.w(TAG, "reject sender for " + action);
                return;
            }
            if (Common.ACTION_RENEW.equals(action)) {
                startRenew(context, intent.getStringExtra(Common.EXTRA_RENEW_KIND));
                return;
            }
            applySync(context, intent.getStringExtra(Common.EXTRA_SYNC_JSON));
        } catch (Throwable t) {
            Log.w(TAG, "apply fail", t);
        }
    }

    /** 写入回传的数据并刷新统计/提醒/小组件/常驻通知。 */
    static void applySync(Context context, String json) {
        try {
            if (json == null || json.isEmpty()) return;
            JSONObject o = new JSONObject(json);
            SharedPreferences sp = context.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
            SharedPreferences.Editor ed = sp.edit();
            // 时间戳只增不减：SystemUI 旧值回传时不覆盖 App 刚手动刷新写入的新值
            java.util.HashSet<String> skip = new java.util.HashSet<String>();
            for (String pre : new String[]{"api", "cbn", "cmcc"}) {
                String lk = pre + "_last";
                if (!o.has(lk)) continue;
                long nv = 0, cur = 0;
                try { nv = Long.parseLong(String.valueOf(o.opt(lk))); } catch (Throwable ignored) {}
                try { cur = Long.parseLong(sp.getString(lk, "0")); } catch (Throwable ignored) {}
                if (nv < cur) skip.add(pre);
            }
            for (String k : Common.DATA_KEYS) {
                if (!o.has(k)) continue;
                int us = k.indexOf('_');
                if (us > 0 && skip.contains(k.substring(0, us))) continue;
                Object v = o.opt(k);
                if (v instanceof Boolean) ed.putBoolean(k, (Boolean) v);
                else if (v instanceof Number) ed.putLong(k, ((Number) v).longValue());
                else ed.putString(k, String.valueOf(v));
            }
            ed.apply();
            final Context app = context.getApplicationContext();
            new Thread(new Runnable() {
                @Override public void run() {
                    try { StatsStore.recordFromPrefs(app); } catch (Throwable ignored) {}
                    try { Notify.check(app); } catch (Throwable ignored) {}
                    try { BalbarWidget.updateAll(app); } catch (Throwable ignored) {}
                    try { KeepAlive.updateNotif(app); } catch (Throwable ignored) {}
                }
            }, "balbar-sync-apply").start();
        } catch (Throwable t) {
            Log.w(TAG, "applySync fail", t);
        }
    }

    /** 在 App 进程做续期（读浏览器/联通 Cookies 库需要 su）。 */
    static void startRenew(Context context, final String kind) {
        Log.i(TAG, "renew request kind=" + kind);
        final Context app = context.getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    if (Common.RENEW_UNICOM.equals(kind)) {
                        // 清掉 pushed_sig：即使 App 侧 cookie 没变，也强制把最新 cookie 推回 SystemUI
                        app.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE)
                                .edit().remove("pushed_sig").apply();
                        AutoCookie.refresh(app, true);
                        UnicomApi.sync(app);
                    } else if (Common.RENEW_CMCC.equals(kind)) {
                        // 清掉 cmcc_pushed：强制把 App 侧有效 cookie 推回 SystemUI
                        app.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE)
                                .edit().remove("cmcc_pushed").apply();
                        CmccWeb.sync(app);
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "renew fail", t);
                }
            }
        }, "balbar-renew").start();
    }
}
