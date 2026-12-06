package io.github.collins.balbar;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;

/**
 * App 侧：用 root 从联通 App 的 WebView Cookies 库读出登录态，写入 prefs 并触发 SystemUI 同步。
 *
 * v1.3.0：读取成功后，如果是本流程自动拉起的联通 App，读到就自动关闭联通 App。
 * v1.8.0：拉起联通前记录旋转锁状态，读完自动还原。
 */
final class AutoCookie {

    static final String TAG = "BalBarAuto";
    private static final String UNICOM = "com.sinovatech.unicom.ui";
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
                boolean auto = true;
                try {
                    auto = ctx.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE)
                            .getBoolean(Common.KEY_AUTO_ON, true);
                } catch (Throwable t) {
                }
                if (auto) {
                    new Thread(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                CarrierAuto.runCycle(ctx);
                            } catch (Throwable t) {
                                Log.w(TAG, "cycle", t);
                            }
                        }
                    }, "balbar-auto-cycle").start();
                }
                sHandler.postDelayed(this, intervalMs(ctx));
            }
        }, 8000);
    }

    static long intervalMs(Context ctx) {
        int m = Common.DEFAULT_API_INTERVAL;
        try {
            m = ctx.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE)
                    .getInt(Common.KEY_API_INTERVAL2,
                            ctx.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE)
                                    .getInt(Common.KEY_API_INTERVAL, Common.DEFAULT_API_INTERVAL));
        } catch (Throwable ignored) {
        }
        if (m < 1) m = 1;
        if (m > 1440) m = 1440;
        return m * 60L * 1000L;
    }

    /** 读 Cookie。launchIfNeeded=true 时，若直读失败会拉起联通 App 再重试；成功后若为本次拉起则关闭联通。 */
    static boolean refresh(Context ctx, boolean launchIfNeeded) {
        SharedPreferences sp = ctx.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
        if (!sp.getBoolean(Common.KEY_API_ON, false)) {
            Log.w(TAG, "api off, skip cookie read");
            return false;
        }
        File out = new File(ctx.getCacheDir(), "auto_cookies.db");
        try {
            if (out.exists()) out.delete();
        } catch (Throwable ignored) {
        }

        boolean launchedByUs = false;
        String[] rot = null;
        boolean ok = copyCookie(out);
        if (!ok && launchIfNeeded) {
            rot = Rot.snapshot();   // 拉起联通会解掉旋转锁，先记下
            launchUnicom();
            launchedByUs = true;
            for (int i = 0; i < 7 && !ok; i++) {
                try {
                    Thread.sleep(1000);
                } catch (Throwable ignored) {
                }
                ok = copyCookie(out);
            }
        }
        try {
        if (!ok || !out.exists() || out.length() == 0) {
            Log.w(TAG, "cookie db read fail running=" + isRunning());
            if (launchIfNeeded) killUnicom();
            return false;
        }
        try {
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
                if (launchIfNeeded) killUnicom();
                return false;
            }
            String old = sp.getString(Common.KEY_API_COOKIE, "");
            sp.edit().putString(Common.KEY_API_COOKIE, ck).apply();
            try {
                ctx.sendBroadcast(new Intent(Common.ACTION_PUSH).setPackage(Common.SYSTEMUI)
                        .putExtra(Common.EXTRA_API_COOKIE, ck)
                        .putExtra(Common.EXTRA_API_ON, true)
                        .putExtra(Common.EXTRA_API_APPID, sp.getString(Common.KEY_API_APPID, "")));
            } catch (Throwable t) {
            }
            Log.i(TAG, "cookie pushed len=" + ck.length() + " changed=" + (!ck.equals(old)));
            if (launchIfNeeded) killUnicom();
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "refresh fail", t);
            if (launchIfNeeded) killUnicom();
            return false;
        }
        } finally {
            Rot.restore(rot);
        }
    }

    private static boolean isRunning() {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"/system/bin/su", "-c", "pidof " + UNICOM});
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String line = r.readLine();
            p.waitFor();
            return line != null && line.trim().length() > 0;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 主用 /proc/<单个pid>/root（联通须在运行，由 refresh 负责拉起）；直读路径兜底。 */
    private static boolean copyCookie(File out) {
        try {
            String o = out.getAbsolutePath();
            String cmd = "P=$(pidof " + UNICOM + " | awk '{print $1}');"
                    + "cp -f /proc/$P/root/data/data/" + UNICOM + "/app_webview/Default/Cookies '" + o + "' 2>/dev/null"
                    + " || cp -f /data/data/" + UNICOM + "/app_webview/Default/Cookies '" + o + "' 2>/dev/null;"
                    + "[ -s '" + o + "' ] && chmod 666 '" + o + "';"
                    + "echo P=$P; ls -l '" + o + "' 2>&1";
            Process p = Runtime.getRuntime().exec(new String[]{"/system/bin/su", "-c", cmd});
            String outp = readAll(p.getInputStream());
            readAll(p.getErrorStream());
            int rc = p.waitFor();
            long len = out.exists() ? out.length() : -1;
            Log.i(TAG, "copy rc=" + rc + " len=" + len + " | " + outp.replace('\n', ' '));
            return out.exists() && out.length() > 0;
        } catch (Throwable t) {
            Log.w(TAG, "copy fail", t);
            return false;
        }
    }

    private static void launchUnicom() {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"/system/bin/su", "-c",
                    "monkey -p " + UNICOM + " -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1"});
            try { p.waitFor(6, java.util.concurrent.TimeUnit.SECONDS); } catch (Throwable t) { try { p.destroy(); } catch (Throwable t2) {} }
            Log.i(TAG, "launched unicom for cookie");
        } catch (Throwable t) {
            Log.w(TAG, "launch fail", t);
        }
    }

    private static void killUnicom() {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"/system/bin/su", "-c", "am force-stop " + UNICOM});
            try { p.waitFor(5, java.util.concurrent.TimeUnit.SECONDS); } catch (Throwable t) { try { p.destroy(); } catch (Throwable t2) {} }
            Log.i(TAG, "force-stop unicom after cookie");
        } catch (Throwable t) {
        }
    }

    private static String readAll(java.io.InputStream in) {
        if (in == null) return "";
        try {
            StringBuilder sb = new StringBuilder();
            BufferedReader r = new BufferedReader(new InputStreamReader(in));
            String line;
            while ((line = r.readLine()) != null) sb.append(line).append('\n');
            r.close();
            return sb.toString();
        } catch (Throwable t) {
            return "";
        }
    }
}
