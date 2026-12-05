package io.github.mangi.balbar;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.File;

/**
 * App 侧：按「更新间隔」定时用 root 从联通 App 的 WebView Cookies 库重读最新 Cookie，
 * 广播给 SystemUI 触发一次接口同步。这样 Cookie 过期后只要联通 App 登录态还在，会自动恢复。
 *
 * 前提：balbar 已获得 root（首次会弹一次授权）；间隔取 prefs 的 api_interval（分钟）。
 */
final class AutoCookie {

    static final String TAG = "BalBarAuto";
    private static Handler sHandler;
    private static boolean sRunning;

    private AutoCookie() {
    }

    static void schedule(final Context ctx) {
        if (sRunning) return;
        sRunning = true;
        if (sHandler == null) sHandler = new Handler(Looper.getMainLooper());
        sHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            refresh(ctx);
                        } catch (Throwable t) {
                            Log.w(TAG, "refresh", t);
                        }
                    }
                }, "balbar-auto-cookie").start();
                sHandler.postDelayed(this, intervalMs(ctx));
            }
        }, 8000);
    }

    static long intervalMs(Context ctx) {
        int m = Common.DEFAULT_API_INTERVAL;
        try {
            m = ctx.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE)
                    .getInt(Common.KEY_API_INTERVAL, Common.DEFAULT_API_INTERVAL);
        } catch (Throwable ignored) {
        }
        if (m < 1) m = 1;
        if (m > 1440) m = 1440;
        return m * 60L * 1000L;
    }

    static void refresh(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
        if (!sp.getBoolean(Common.KEY_API_ON, false)) return;   // 未启用接口则不打扰

        File out = new File(ctx.getCacheDir(), "auto_cookies.db");
        try {
            if (out.exists()) out.delete();
        } catch (Throwable ignored) {
        }
        String cmd = "P=$(pidof com.sinovatech.unicom.ui); [ -z \"$P\" ] && exit 3; "
                + "cp -f /proc/$P/root/data/data/com.sinovatech.unicom.ui/app_webview/Default/Cookies '"
                + out.getAbsolutePath() + "' && chmod 666 '" + out.getAbsolutePath() + "'";
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"/system/bin/su", "-c", cmd});
            int rc = p.waitFor();
            if (rc != 0 || !out.exists() || out.length() == 0) {
                Log.w(TAG, "root read fail rc=" + rc);
                return;
            }
            SQLiteDatabase db = SQLiteDatabase.openDatabase(out.getAbsolutePath(), null,
                    SQLiteDatabase.OPEN_READONLY);
            StringBuilder sb = new StringBuilder();
            java.util.HashSet<String> seen = new java.util.HashSet<String>();
            Cursor c = db.rawQuery("select name,value from cookies where host_key in "
                    + "('.10010.com','m.client.10010.com','.m.client.10010.com') and length(value)>0 "
                    + "order by host_key,name", null);
            while (c.moveToNext()) {
                String n = c.getString(0);
                String v = c.getString(1);
                if (n == null || v == null || v.isEmpty() || !seen.add(n)) continue;
                if (sb.length() > 0) sb.append("; ");
                sb.append(n).append("=").append(v);
            }
            c.close();
            db.close();
            String ck = sb.toString();
            if (ck.length() < 60 || !(ck.contains("a_token=") || ck.contains("TOKEN_UID"))) {
                Log.w(TAG, "cookie no token len=" + ck.length());
                return;
            }
            String old = sp.getString(Common.KEY_API_COOKIE, "");
            sp.edit().putString(Common.KEY_API_COOKIE, ck).apply();
            Intent i = new Intent(Common.ACTION_PUSH).setPackage(Common.SYSTEMUI)
                    .putExtra(Common.EXTRA_API_COOKIE, ck)
                    .putExtra(Common.EXTRA_API_ON, true)
                    .putExtra(Common.EXTRA_API_APPID, sp.getString(Common.KEY_API_APPID, ""));
            ctx.sendBroadcast(i);
            Log.i(TAG, "auto cookie pushed len=" + ck.length() + " changed=" + (!ck.equals(old)));
        } catch (Throwable t) {
            Log.w(TAG, "refresh fail", t);
        }
    }
}
