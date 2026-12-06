package io.github.collins.balbar;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.util.concurrent.TimeUnit;

/** 用 root 定期把本应用的无障碍服务写回 enabled_accessibility_services，保持持久启用。 */
final class A11yKeeper {

    private static final String TAG = "BalBarA11yKeep";
    private static final String COMP = "io.github.collins.balbar/io.github.collins.balbar.BalbarA11y";
    private static Handler sHandler;
    private static boolean sStarted;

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

    /** 每 60s 校准一次（配合 KeepAlive 前台进程常驻）。 */
    static void schedule(final Context ctx) {
        if (sStarted) return;
        sStarted = true;
        if (sHandler == null) sHandler = new Handler(Looper.getMainLooper());
        sHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                ensure(ctx.getApplicationContext());
                sHandler.postDelayed(this, 60000);
            }
        }, 4000);
    }
}