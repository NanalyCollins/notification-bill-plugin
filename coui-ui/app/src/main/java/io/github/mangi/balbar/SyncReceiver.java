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
 * 只接受 SystemUI uid 发来的广播。
 */
public final class SyncReceiver extends BroadcastReceiver {

    private static final String TAG = "BalBarSync";

    private static boolean fromSystemUi(Context context, BroadcastReceiver r) {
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
        if (uid >= 0 && sysUid >= 0) return uid == sysUid;
        return true;   // 取不到 uid 时不阻断（旧系统/隐藏 API 限制）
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
            final Context app = context.getApplicationContext();
            if (Common.ACTION_RENEW.equals(action)) {
                final String kind = intent.getStringExtra(Common.EXTRA_RENEW_KIND);
                Log.i(TAG, "renew request kind=" + kind);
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
                return;
            }
            String json = intent.getStringExtra(Common.EXTRA_SYNC_JSON);
            if (json == null || json.isEmpty()) return;
            JSONObject o = new JSONObject(json);
            SharedPreferences sp = context.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
            SharedPreferences.Editor ed = sp.edit();
            for (String k : Common.DATA_KEYS) {
                if (!o.has(k)) continue;
                Object v = o.opt(k);
                if (v instanceof Boolean) ed.putBoolean(k, (Boolean) v);
                else if (v instanceof Number) ed.putLong(k, ((Number) v).longValue());
                else ed.putString(k, String.valueOf(v));
            }
            ed.apply();
            new Thread(new Runnable() {
                @Override public void run() {
                    try { StatsStore.recordFromPrefs(app); } catch (Throwable ignored) {}
                    try { Notify.check(app); } catch (Throwable ignored) {}
                    try { BalbarWidget.updateAll(app); } catch (Throwable ignored) {}
                    try { KeepAlive.updateNotif(app); } catch (Throwable ignored) {}
                }
            }, "balbar-sync-apply").start();
        } catch (Throwable t) {
            Log.w(TAG, "apply fail", t);
        }
    }
}
