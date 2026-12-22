package io.github.collins.balbar;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;

/**
 * App 侧：用 root 从联通 App 的 WebView Cookies 库读出登录态，写入 prefs 并触发 SystemUI 同步。
 *
 * v1.3.0：读取成功后，如果是本流程自动拉起的联通 App，读到就自动关闭联通 App。
 */
final class AutoCookie {

    static final String TAG = "BalBarAuto";
    private static final String UNICOM = "com.sinovatech.unicom.ui";

    private AutoCookie() {
    }

    /** 读 Cookie。launchIfNeeded=true 时，若直读失败会拉起联通 App 再重试；成功后若为本次拉起则关闭联通。 */
    static boolean refresh(Context ctx, boolean launchIfNeeded) {
        if (!new File("/system/bin/su").exists()) {
            Log.w(TAG, "no su in this process, skip cookie read");
            return false;
        }
        SharedPreferences sp = ctx.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
        if (!sp.getBoolean(Common.KEY_API_ON, false)) {
            Log.w(TAG, "api off, skip cookie read");
            return false;
        }
        File out = new File(ctx.getCacheDir(), "auto_cookies.db");
        deleteCopies(out);

        boolean launchedByUs = false;
        String[] rot = null;
        try {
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
            if (!ok || !out.exists() || out.length() == 0) {
                Log.w(TAG, "cookie db read fail running=" + isRunning());
                if (launchIfNeeded) killUnicom();
                return false;
            }
            SQLiteDatabase db = null;
            Cursor c = null;
            try {
                db = SQLiteDatabase.openDatabase(out.getAbsolutePath(), null,
                        SQLiteDatabase.OPEN_READONLY);
                StringBuilder sb = new StringBuilder();
                java.util.HashSet<String> seen = new java.util.HashSet<String>();
                c = db.rawQuery("select name,value from cookies where host_key in "
                        + "('.10010.com','m.client.10010.com','.m.client.10010.com') and length(value)>0 "
                        + "order by host_key,name", null);
                while (c.moveToNext()) {
                    String n = c.getString(0);
                    String v = c.getString(1);
                    if (n == null || v == null || v.isEmpty() || !seen.add(n)) continue;
                    if (sb.length() > 0) sb.append("; ");
                    sb.append(n).append("=").append(v);
                }
                String ck = sb.toString();
                // 联通 App 13.3（2026-12 更新）起 WebView 不再写 a_token/TOKEN_UID，改由 ecs_token/t3_token/c_mobile 等标识登录态
                boolean hasLogin = ck.contains("a_token=") || ck.contains("TOKEN_UID")
                        || ck.contains("ecs_token=") || ck.contains("t3_token=")
                        || ck.contains("c_mobile=") || ck.contains("u_account=");
                if (ck.length() < 60 || !hasLogin) {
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
            } finally {
                if (c != null) {
                    try { c.close(); } catch (Throwable ignored) {}
                }
                if (db != null) {
                    try { db.close(); } catch (Throwable ignored) {}
                }
            }
        } finally {
            Rot.restore(rot);
            // 副本含完整登录态：无论成功失败，用完即删（含 SQLite 旁文件）
            deleteCopies(out);
        }
    }

    /** 删除 Cookie 库副本及其 -wal/-shm/-journal 旁文件。 */
    private static void deleteCopies(File out) {
        for (String suffix : new String[]{"", "-wal", "-shm", "-journal"}) {
            try {
                File f = suffix.isEmpty() ? out : new File(out.getAbsolutePath() + suffix);
                if (f.exists()) f.delete();
            } catch (Throwable ignored) {
            }
        }
    }

    private static boolean isRunning() {
        SuResult r = runSu("pidof " + UNICOM, 4);
        return r.out.trim().length() > 0;
    }

    /** 主用 /proc/<单个pid>/root（联通须在运行，由 refresh 负责拉起）；直读路径兜底。 */
    private static boolean copyCookie(File out) {
        try {
            String o = out.getAbsolutePath();
            int uid = android.os.Process.myUid();
            // umask 077 让副本从创建起就不可被其他 App 读；再 chown 回本 App 并 chmod 600
            String cmd = "umask 077;"
                    + "P=$(pidof " + UNICOM + " | awk '{print $1}');"
                    + "cp -f /proc/$P/root/data/data/" + UNICOM + "/app_webview/Default/Cookies '" + o + "' 2>/dev/null"
                    + " || cp -f /data/data/" + UNICOM + "/app_webview/Default/Cookies '" + o + "' 2>/dev/null;"
                    + "[ -s '" + o + "' ] && chown " + uid + ":" + uid + " '" + o + "' && chmod 600 '" + o + "';"
                    + "echo P=$P; ls -l '" + o + "' 2>&1";
            SuResult r = runSu(cmd, 8);
            long len = out.exists() ? out.length() : -1;
            Log.i(TAG, "copy rc=" + r.rc + " len=" + len + " | " + r.out.replace('\n', ' '));
            return out.exists() && out.length() > 0;
        } catch (Throwable t) {
            Log.w(TAG, "copy fail", t);
            return false;
        }
    }

    private static final class SuResult {
        int rc = -1;
        String out = "";
        String err = "";
    }

    /**
     * 跑一条 su 命令：stdout/stderr 各起一线程并发消费（防管道写满死锁），
     * 主线程 waitFor(timeout) 真超时（su 授权弹窗未处理时不再永久阻塞），超时 destroy。
     */
    private static SuResult runSu(String cmd, int timeoutSec) {
        SuResult r = new SuResult();
        Process p = null;
        try {
            p = Runtime.getRuntime().exec(new String[]{"/system/bin/su", "-c", cmd});
            final Process proc = p;
            final String[] outs = new String[]{""};
            final String[] errs = new String[]{""};
            Thread tOut = new Thread(new Runnable() {
                @Override public void run() { outs[0] = readAll(proc.getInputStream()); }
            }, "balbar-su-out");
            Thread tErr = new Thread(new Runnable() {
                @Override public void run() { errs[0] = readAll(proc.getErrorStream()); }
            }, "balbar-su-err");
            tOut.setDaemon(true);
            tErr.setDaemon(true);
            tOut.start();
            tErr.start();
            boolean done = p.waitFor(timeoutSec, java.util.concurrent.TimeUnit.SECONDS);
            if (!done) {
                try { p.destroy(); } catch (Throwable ignored) {}
                try { p.waitFor(2, java.util.concurrent.TimeUnit.SECONDS); } catch (Throwable ignored) {}
            } else {
                r.rc = p.exitValue();
            }
            try { tOut.join(1000); } catch (Throwable ignored) {}
            try { tErr.join(1000); } catch (Throwable ignored) {}
            r.out = outs[0];
            r.err = errs[0];
        } catch (Throwable t) {
            if (p != null) {
                try { p.destroy(); } catch (Throwable ignored) {}
            }
        }
        return r;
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
