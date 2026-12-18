package io.github.collins.balbar;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

/** 供 Compose 界面调用的公开门面（同包访问内部类）。 */
public final class Ui {

    private Ui() {
    }

    public static void startForeground(Context c) {
        try {
            c.startForegroundService(new Intent(c, KeepAlive.class));
        } catch (Throwable t) {
            try {
                c.startService(new Intent(c, KeepAlive.class));
            } catch (Throwable t2) {
            }
        }
    }

    /** 立即用已存 Cookie 拉一次联通接口。 */
    public static void syncNow(Context c) {
        try {
            UnicomApi.syncAsync(c.getApplicationContext(), true);
        } catch (Throwable t) {
        }
    }

    /** 一轮完整刷新：联通取 Cookie（读后自动关联通）+ 其它运营商拉起/无障碍读/关闭，再拉接口、落快照。 */
    public static void refreshAll(final Context c) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    CarrierAuto.runCycle(c.getApplicationContext(), true);   // 手动刷新：忽略未插卡间隔
                } catch (Throwable t) {
                }
                try {
                    StatsStore.recordFromPrefs(c.getApplicationContext());
                } catch (Throwable t) {
                }
            }
        }, "ui-refresh-all").start();
    }

    /** root 读联通 App 的 WebView Cookie 库（联通没运行会自动拉起再读，读后自动关闭），结果 toast。 */
    public static void readCookieNow(final Context c) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    c.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE)
                            .edit().putBoolean(Common.KEY_API_ON, true).apply();
                } catch (Throwable t) {
                }
                boolean ok = false;
                try {
                    ok = AutoCookie.refresh(c.getApplicationContext(), true);
                } catch (Throwable t) {
                }
                try {
                    StatsStore.recordFromPrefs(c.getApplicationContext());
                } catch (Throwable t) {
                }
                if (ok) {
                    try {
                        UnicomApi.sync(c.getApplicationContext());
                    } catch (Throwable t) {
                    }
                }
                final boolean okf = ok;
                try {
                    new Handler(Looper.getMainLooper()).post(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                Toast.makeText(c.getApplicationContext(),
                                        okf ? "已读取联通 Cookie 并同步" : "读取失败：联通未登录或未安装",
                                        Toast.LENGTH_SHORT).show();
                            } catch (Throwable t) {
                            }
                        }
                    });
                } catch (Throwable t) {
                }
            }
        }, "ui-cookie").start();
    }

    /** 间隔变更后重新排程。 */
    public static void reschedule(Context c) {
        try {
            UnicomApi.restart(c.getApplicationContext());
        } catch (Throwable t) {
        }
        try {
            AutoCookie.schedule(c.getApplicationContext());
        } catch (Throwable t) {
        }
    }

    public static void snapshot(Context c) {
        try {
            StatsStore.recordFromPrefs(c.getApplicationContext());
        } catch (Throwable t) {
        }
    }

    /** 发一条测试提醒，验证通知通道。 */
    public static void testAlert(Context c) {
        try {
            Notify.post(c.getApplicationContext(), 9001, "测试：话费余额不足",
                    "这是一条测试提醒，确认通知通道正常。");
        } catch (Throwable t) {
        }
    }

    /** 重启 SystemUI，使通知栏 Hook 生效。 */
    public static void restartSystemUi(Context c) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Runtime.getRuntime().exec(new String[]{"/system/bin/su", "-c",
                            "kill -9 $(pidof com.android.systemui)"}).waitFor();
                } catch (Throwable t) {
                }
            }
        }, "ui-restart-sysui").start();
    }
}
