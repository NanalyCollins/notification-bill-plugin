package io.github.collins.balbar;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.util.concurrent.TimeUnit;

/**
 * 用 root 定期把本应用的无障碍服务写回 enabled_accessibility_services，保持持久启用；
 * 同时用它这个「已验证能按时触发」的 60s 定时器，统一驱动周期刷新：
 *  - 卡1（联通）按 api_interval1 拉接口；
 *  - 其它运营商按 api_interval2 走 CarrierAuto.runCycle（拉起→无障碍读→关闭）。
 * 之前 UnicomApi/AutoCookie 各自的 Handler 定时实测不触发，故并入此处统一调度。
 */
final class A11yKeeper {

    private static final String TAG = "BalBarA11yKeep";
    private static final String COMP = "io.github.collins.balbar/io.github.collins.balbar.BalbarA11y";
    private static Handler sHandler;
    private static boolean sStarted;
    /** ensure() 要起 su 并等最多 6s，不能在主线程调，否则每 60s 卡一次主线程。 */
    private static final java.util.concurrent.ExecutorService sEnsureExec =
            java.util.concurrent.Executors.newSingleThreadExecutor(new java.util.concurrent.ThreadFactory() {
                @Override
                public Thread newThread(Runnable r) {
                    Thread t = new Thread(r, "balbar-a11y-ensure");
                    t.setDaemon(true);
                    return t;
                }
            });

    private A11yKeeper() {
    }

    static void ensure(Context c) {
        try {
            String script =
                    "C=$(settings get secure enabled_accessibility_services);"
                            + "E=$(settings get secure accessibility_enabled);"
                            + "case \"$C\" in *" + COMP + "*) ;; *)"
                            + " if [ -z \"$C\" ]; then settings put secure enabled_accessibility_services \"" + COMP + "\";"
                            + " else settings put secure enabled_accessibility_services \"$C:" + COMP + "\"; fi ;;"
                            + " esac;"
                            + "[ \"$E\" = \"1\" ] || settings put secure accessibility_enabled 1;"
                            + "echo DONE";
            Process p = Runtime.getRuntime().exec(new String[]{"/system/bin/su", "-c", script});
            try {
                p.waitFor(6, TimeUnit.SECONDS);
            } catch (Throwable t) {
                try { p.destroy(); } catch (Throwable t2) {}
            }
            Log.i(TAG, "ensure done");
        } catch (Throwable t) {
            Log.w(TAG, "ensure fail", t);
        }
    }

    /** 每 60s 一次：校准无障碍 + 到点触发周期刷新。 */
    static void schedule(final Context ctx) {
        if (sStarted) return;
        sStarted = true;
        if (sHandler == null) sHandler = new Handler(Looper.getMainLooper());
        sHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                tick(ctx.getApplicationContext());
                sHandler.postDelayed(this, 60000);
            }
        }, 4000);
    }

    private static void tick(final Context ctx) {
        try {
            sEnsureExec.execute(new Runnable() {
                @Override
                public void run() {
                    try { ensure(ctx); } catch (Throwable t) { Log.w(TAG, "ensure", t); }
                }
            });
        } catch (Throwable t) {
            Log.w(TAG, "ensure submit fail", t);
        }
        try {
            final SharedPreferences sp = ctx.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
            if (!sp.getBoolean(Common.KEY_AUTO_ON, true)) return;   // 关闭定时刷新
            final long now = System.currentTimeMillis();
            long lastU = sp.getLong("auto_last_u", 0L);
            long lastO = sp.getLong("auto_last_o", 0L);
            int m1 = sp.getInt(Common.KEY_API_INTERVAL1,
                    sp.getInt(Common.KEY_API_INTERVAL, Common.DEFAULT_API_INTERVAL));
            int m2 = sp.getInt(Common.KEY_API_INTERVAL2,
                    sp.getInt(Common.KEY_API_INTERVAL, Common.DEFAULT_API_INTERVAL));
            if (m1 < 1) m1 = 1;
            if (m2 < 1) m2 = 1;
            boolean dueO = now - lastO >= (long) m2 * 60000L;
            boolean dueU = now - lastU >= (long) m1 * 60000L;

            if (dueO) {
                // App 进程只做无障碍保活 + 无接口登录态时拉起营业厅读屏；API 同步由 SystemUI 负责
                sp.edit().putLong("auto_last_o", now).apply();
                Log.i(TAG, "periodic a11y cycle (m2=" + m2 + "min)");
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        try { CarrierAuto.runA11yCycle(ctx); } catch (Throwable t) { Log.w(TAG, "cycle", t); }
                    }
                }, "balbar-tick-cycle").start();
            }
            if (dueU) {
                // 兜底：SystemUI 超过 2 个周期没同步（对应 *_last 没更新）才由 App 补一次
                sp.edit().putLong("auto_last_u", now).apply();
                long lastApi = 0L;
                try { lastApi = Long.parseLong(sp.getString(Common.KEY_API_LAST, "0")); } catch (Throwable ignored) {}
                if (now - lastApi > 2L * m1 * 60000L) {
                    Log.i(TAG, "periodic unicom fallback (m1=" + m1 + "min)");
                    try { UnicomApi.syncAsync(ctx, false); } catch (Throwable t) { Log.w(TAG, "sync", t); }
                }
                long lastCbn = 0L;
                try { lastCbn = Long.parseLong(sp.getString(Common.KEY_CBN_LAST, "0")); } catch (Throwable ignored) {}
                if (now - lastCbn > 2L * m2 * 60000L
                        && !sp.getString(Common.KEY_CBN_SESSION, "").isEmpty()) {
                    Log.i(TAG, "periodic cbn fallback (m2=" + m2 + "min)");
                    new Thread(new Runnable() {
                        @Override public void run() {
                            try { CbnApi.sync(ctx); } catch (Throwable t) { Log.w(TAG, "cbn sync", t); }
                        }
                    }, "balbar-cbn-fb").start();
                }
                long lastCmcc = 0L;
                try { lastCmcc = Long.parseLong(sp.getString(Common.KEY_CMCC_LAST, "0")); } catch (Throwable ignored) {}
                if (now - lastCmcc > 2L * m2 * 60000L
                        && !sp.getString(Common.KEY_CMCC_COOKIE, "").isEmpty()) {
                    Log.i(TAG, "periodic cmcc fallback (m2=" + m2 + "min)");
                    new Thread(new Runnable() {
                        @Override public void run() {
                            try { CmccWeb.sync(ctx); } catch (Throwable t) { Log.w(TAG, "cmcc sync", t); }
                        }
                    }, "balbar-cmcc-fb").start();
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "tick fail", t);
        }
    }
}
