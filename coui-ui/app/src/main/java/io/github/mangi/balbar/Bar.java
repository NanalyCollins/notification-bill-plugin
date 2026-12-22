package io.github.collins.balbar;

import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

/**
 * SystemUI 侧：改写通知面板里「手机管家流量信息」两行的文字。
 *
 * 依据本机 SystemUI（16 / SDK36）：
 *   com.vivo.systemui.statusbar.network.VivoFlowDisplayView（flow1 / flow2 两行）
 *   文本经 com.vivo.systemui.statusbar.phone.VivoStatusBarEx.setSimcardFlow(str1, str2) 下发。
 *
 * 改写规则（每张卡一行）：
 *   本月剩余 = 手机管家套餐总量(plan) − 原文本里的「本月已用」
 *   显示为「本月剩余：X ｜ 话费 12.34元」，话费只挂在第一个显示的卡上。
 *   哪张卡显示 / 套餐总量多少，跟随手机管家「流量套餐」设置（monthlimitopen == 1）。
 *
 * 状态栏不注入任何内容。
 */
final class Bar {

    /** 中文/英文的「本月已用」。 */
    private static final Pattern USED = Pattern.compile(
            "本月已用[：:]\\s*([0-9]+(?:\\.[0-9]+)?)\\s*(TB|GB|MB|KB|B)?");
    private static final Pattern USED_EN = Pattern.compile(
            "Used this month[:：]\\s*([0-9]+(?:\\.[0-9]+)?)\\s*(TB|GB|MB|KB|B)",
            Pattern.CASE_INSENSITIVE);
    /** 原文开头的运营商名（联通 / 广电 / China Unicom …）。 */
    private static final Pattern CARRIER = Pattern.compile(
            "(.+?)(?:今日已用|本月已用|Used today|Used this month)",
            Pattern.CASE_INSENSITIVE);

    private static ClassLoader sCl;
    private static Context sApp;
    private static boolean sReceiverRegistered;
    /** 上次尝试获取 Context 的时间（ensureContext 失败后惰性重试的节流）。 */
    private static long sLastContextTryMs;
    /** 三家 schedule 是否已成功启动（防 ensureContext 重试时重复启动）。 */
    private static boolean sSchedulesStarted;
    /** 历史误发通知是否已清理（Context 迟到时补做，只做一次）。 */
    private static boolean sNotifCleared;

    private static volatile String sBalance = "";
    private static volatile String sBalance1 = "";
    private static volatile String sBalance2 = "";
    private static volatile String sRemain = "";
    private static volatile String sRemain1 = "";
    private static volatile String sRemain2 = "";
    /* 该槽是否被显式设置过（包含显式清空）：空值不再回落共享旧值。 */
    private static volatile boolean sB1Set;
    private static volatile boolean sB2Set;
    private static volatile boolean sR1Set;
    private static volatile boolean sR2Set;
    private static volatile String sPrefix = Common.DEFAULT_PREFIX;
    private static volatile String sSuffix = Common.DEFAULT_SUFFIX;
    private static volatile String sFlowPrefix = Common.DEFAULT_FLOW_PREFIX;
    private static volatile String sFlowSuffix = Common.DEFAULT_FLOW_SUFFIX;
    private static volatile boolean sEnabled = true;
    private static volatile String[] sPlan = {"", ""};
    private static volatile boolean[] sShow = {true, true};
    /**
     * 我们自己产物里带的零宽哨兵（U+200B，不可见、不占宽度）。
     * 二次进入判定只看它，不再靠「前缀是否出现在文本里」——前缀被用户设成
     * 「剩余 / GB / 流量」这类原文里本来就有的词时，原文会被误判成产物而跳过改写。
     */
    private static final String MARK = "\u200B";

    /** vivo 原始下发的两行文本（含「本月已用」），刷新时用它重算。 */
    private static volatile String[] sOrig = {"", ""};
    /** 上一次改写后写回参数的两行文本（用户把前后缀清空时，靠它识别二次进入的产物）。 */
    private static volatile String sLastOut0 = "";
    private static volatile String sLastOut1 = "";

    private Bar() {
    }

    static void log(String s) {
        XposedBridge.log(Common.TAG + s);
    }

    // ---------------------------------------------------------------- 安装

    static void install(ClassLoader cl) {
        sCl = cl;
        hookSetSimcardFlow();
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                // Context 还没就绪也不要紧：rewrite/apply 入口会节流重试 ensureContext，
                // 成功后在那里补注册接收器、清历史通知并启动三家 schedule。
                ensureContext();
            }
        });
    }

        private static void hookSetSimcardFlow() {
        final String[] names = {
                "com.vivo.systemui.statusbar.phone.VivoStatusBarEx",
                "com.vivo.systemui.statusbar.network.VivoFlowDisplayView",
        };
        for (String name : names) {
            try {
                Class<?> cls = Class.forName(name, false, sCl);
                XposedBridge.hookAllMethods(cls, "setSimcardFlow", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        rewrite(param);
                    }
                });
                log("setSimcardFlow hooked: " + name);
            } catch (Throwable t) {
                log("setSimcardFlow hook skipped " + name + ": " + t);
            }
        }
    }

    private static void rewrite(XC_MethodHook.MethodHookParam param) {
        try {
            if (sApp == null) ensureContext();   // install 时 Context 未就绪则在此惰性重试（内部节流）
            Object[] args = param.args;
            if (args == null || args.length < 2) return;
            if (!sEnabled) return;
            // 仅联网卡模式下，另一张卡传 null：视为不显示（保持空），不要给它挂话费
            boolean a0Null = args[0] == null;
            boolean a1Null = args[1] == null;
            String s0 = a0Null ? "" : String.valueOf(args[0]);
            String s1 = a1Null ? "" : String.valueOf(args[1]);
            // VivoStatusBarEx 会把改写后的文本再传给 VivoFlowDisplayView.setSimcardFlow，
            // 第二次进来时入参已经是我们的产物，必须原样放行，否则会被二次改写只剩话费。
            if (isOurs(s0) || isOurs(s1)) {
                log("rewrite skipped (already rewritten)");
                return;
            }
            rememberOrig(0, s0);
            rememberOrig(1, s1);
            // 原文为空（比如双卡都是移动、手机管家不给这两行）也用我们自己的数据生成
            String t1 = a0Null ? null : text(0, s0);
            String t2 = a1Null ? null : text(1, s1);
            if (t1 == null && t2 == null) return;   // 无数据：保持 vivo 原文
            // 该卡没数据（null）就保留 vivo 原文那一行，别把它清空；只有显式隐藏（sShow=false 返回 ""）才清空
            if (!a0Null) args[0] = t1 == null ? s0 : t1;
            if (!a1Null) args[1] = t2 == null ? s1 : t2;
            sLastOut0 = (!a0Null && t1 != null) ? String.valueOf(args[0]) : "";
            sLastOut1 = (!a1Null && t2 != null) ? String.valueOf(args[1]) : "";
            log("rewrite -> [" + args[0] + "] [" + args[1] + "]");
        } catch (Throwable t) {
            log("rewrite failed: " + t);
        }
    }

    /**
     * 某张卡那一行的文字。返回 null 表示「本次不改写该卡」（只有两卡都不改写时才保持原样）；
     * 返回 "" 表示隐藏该卡。
     */
    /**
     * 是不是我们自己上一次写进去的产物。
     * 判定顺序：零宽哨兵 → 与上次输出逐字相等 → vivo 原文特征（已用 / Used）。
     * **不再用前缀子串判断**（用户把前缀设成「剩余」「GB」时会把原文误判成产物）。
     */
    private static boolean isOurs(String s) {
        if (s == null || s.isEmpty()) return false;
        if (s.indexOf(MARK) >= 0) return true;                       // 我们自己的产物（零宽哨兵）
        if (s.equals(sLastOut0) || s.equals(sLastOut1)) return true; // 旧版产物 / 哨兵被裁掉的兜底
        if (s.contains("已用") || s.toLowerCase().contains("used")) return false;  // vivo 原文
        if (s.equals(sOrig[0]) || s.equals(sOrig[1])) return false;  // 已知原文
        return false;   // 认不出来一律当原文处理：宁可多改写一次，也不要漏改写
    }

    /** 只记住 vivo 原始文本（含「已用」字样），避免把自己的输出当成原文。 */
    private static void rememberOrig(int slot, String s) {
        if (s == null || s.isEmpty()) return;
        if (!s.contains("已用") && !s.toLowerCase().contains("used")) return;
        sOrig[slot] = s;
    }

    private static String text(int slot, String original) {
        if (!sShow[slot]) return "";
        boolean any = false;
        StringBuilder sb = new StringBuilder();
        String carrier = carrierOf(original);
        if (carrier.isEmpty()) {
            try {
                SharedPreferences sp = sApp.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
                carrier = Common.prefString(sp, slot == 0 ? Common.KEY_CARRIER1 : Common.KEY_CARRIER2, "");
            } catch (Throwable ignored) {}
        }
        String remain = remainOf(slot, original);
        if (remain != null && !remain.isEmpty()) {
            if (!carrier.isEmpty()) sb.append(carrier).append(' ');
            sb.append(sFlowPrefix).append(remain).append(sFlowSuffix);
            any = true;
        }
        String bal = balanceOf(slot);
        if (!bal.isEmpty()) {
            if (!any && !carrier.isEmpty()) sb.append(carrier).append(' ');
            if (any) sb.append(" ｜ ");
            sb.append(sPrefix).append(bal).append(sSuffix);
            any = true;
        }
        // 两端各加一个零宽哨兵：vivo 二次下发（或被裁首尾）时仍能认出是自己的产物
        return any ? MARK + sb + MARK : null;   // null = 没数据，不改写该卡
    }

    /** 显式清空是有意义的：只有从未设置过该槽时才沿用旧共享值。 */
    private static String balanceOf(int slot) {
        if (slot == 0) return sB1Set ? sBalance1 : sBalance;
        return sB2Set ? sBalance2 : sBalance;
    }

    /** 从 vivo 原文里取运营商名，取不到就返回空串。 */
    private static String carrierOf(String original) {
        if (original == null || original.isEmpty()) return "";
        Matcher m = CARRIER.matcher(original);
        if (!m.find()) return "";
        String c = m.group(1);
        if (c == null) return "";
        c = c.replace(' ', ' ').trim();
        // 只保留运营商名，避免带进奇怪的符号
        return c.length() > 12 ? c.substring(0, 12).trim() : c;
    }

    /** 剩余 = 套餐总量 − 原文本「本月已用」；手填的剩余流量优先。 */
    private static String remainOf(int slot, String original) {
        if (slot == 0 && sR1Set) return sRemain1;
        if (slot == 1 && sR2Set) return sRemain2;
        if (!sRemain.isEmpty()) return sRemain;
        String plan = sPlan[slot];
        if (plan == null || plan.isEmpty()) return null;
        long planBytes = bytesOf(plan);
        if (planBytes <= 0) return null;
        long used = usedBytes(original);
        if (used < 0) return null;
        long left = planBytes - used;
        if (left < 0) left = 0;
        return formatBytes(left);
    }

    private static long usedBytes(String original) {
        if (original == null) return -1;
        Matcher m = USED.matcher(original);
        if (!m.find()) {
            m = USED_EN.matcher(original);
            if (!m.find()) return -1;
        }
        String num = m.group(1);
        String unit = m.groupCount() >= 2 ? m.group(2) : null;
        try {
            return bytesOf(num + (unit == null ? "B" : unit));
        } catch (Throwable t) {
            return -1;
        }
    }

    private static long bytesOf(String text) {
        if (text == null) return -1;
        Matcher m = Pattern.compile("^([0-9]+(?:\\.[0-9]+)?)\\s*(TB|GB|MB|KB|B)?$",
                Pattern.CASE_INSENSITIVE).matcher(text.trim());
        if (!m.find()) return -1;
        double v;
        try {
            v = Double.parseDouble(m.group(1));
        } catch (Throwable t) {
            return -1;
        }
        String u = m.group(2) == null ? "B" : m.group(2).toUpperCase();
        long base = 1024L;
        switch (u) {
            case "TB":
                return (long) (v * base * base * base * base);
            case "GB":
                return (long) (v * base * base * base);
            case "MB":
                return (long) (v * base * base);
            case "KB":
                return (long) (v * base);
            default:
                return (long) v;
        }
    }

    private static String formatBytes(long bytes) {
        double gb = bytes / 1024.0 / 1024.0 / 1024.0;
        if (gb >= 1) return String.format(java.util.Locale.US, "%.2fGB", gb);
        double mb = bytes / 1024.0 / 1024.0;
        if (mb >= 1) return String.format(java.util.Locale.US, "%.1fMB", mb);
        return bytes + "B";
    }

    // ------------------------------------------------------------ 状态

    /**
     * 拿 SystemUI 的 Application Context。install 时 currentApplication() 可能为 null
     * （SystemUI 早期），所以失败后允许在 rewrite/apply 入口重试，至少间隔 5 秒，
     * 避免每次下发都反射 + 打日志。成功后补齐一次性初始化：load、注册接收器
     * （sReceiverRegistered 防重）、清历史通知、启动三家 schedule（标志位防重，
     * 且各 Api.schedule 自身也有 sRunning 守卫）。
     */
    static synchronized Context ensureContext() {
        if (sApp != null) {
            startSchedulesOnce();
            return sApp;
        }
        long now = System.currentTimeMillis();
        if (now - sLastContextTryMs < 5000) return null;
        sLastContextTryMs = now;
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Object app = at.getMethod("currentApplication").invoke(null);
            if (app instanceof Context) {
                sApp = (Context) app;
                load();
                registerReceiver();
                clearLegacyNotifOnce();
                startSchedulesOnce();
            }
        } catch (Throwable t) {
            log("context unavailable: " + t);
        }
        return sApp;
    }

    private static void clearLegacyNotifOnce() {
        if (sNotifCleared || sApp == null) return;
        sNotifCleared = true;
        try {
            NotificationManager nm = (NotificationManager) sApp.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(1);   // 清掉历史误发的 SystemUI「话费状态栏」通知
        } catch (Throwable ignored) {
        }
    }

    /** 调用方须持有 Bar 类锁（ensureContext 已 synchronized）。全部成功才置标志，失败的下次重试。 */
    private static void startSchedulesOnce() {
        if (sSchedulesStarted || sApp == null) return;
        boolean ok = true;
        try {
            UnicomApi.schedule(sApp);
        } catch (Throwable t) {
            ok = false;
            log("api schedule failed: " + t);
        }
        try {
            CbnApi.schedule(sApp);
        } catch (Throwable t) {
            ok = false;
            log("cbn schedule failed: " + t);
        }
        try {
            CmccWeb.schedule(sApp);
        } catch (Throwable t) {
            ok = false;
            log("cmcc schedule failed: " + t);
        }
        if (ok) sSchedulesStarted = true;
    }

    private static void load() {
        try {
            SharedPreferences sp = sApp.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
            sBalance = Common.prefString(sp, Common.KEY_BALANCE, "");
            sBalance1 = Common.prefString(sp, Common.KEY_BALANCE1, "");
            sBalance2 = Common.prefString(sp, Common.KEY_BALANCE2, "");
            sRemain = Common.prefString(sp, Common.KEY_REMAIN, "");
            sRemain1 = Common.prefString(sp, Common.KEY_REMAIN1, "");
            sRemain2 = Common.prefString(sp, Common.KEY_REMAIN2, "");
            sB1Set = Common.prefBoolean(sp, Common.KEY_BALANCE1_SET, false) || sp.contains(Common.KEY_BALANCE1);
            sB2Set = Common.prefBoolean(sp, Common.KEY_BALANCE2_SET, false) || sp.contains(Common.KEY_BALANCE2);
            sR1Set = Common.prefBoolean(sp, Common.KEY_REMAIN1_SET, false) || sp.contains(Common.KEY_REMAIN1);
            sR2Set = Common.prefBoolean(sp, Common.KEY_REMAIN2_SET, false) || sp.contains(Common.KEY_REMAIN2);
            sPrefix = Common.prefString(sp, Common.KEY_PREFIX, Common.DEFAULT_PREFIX);
            sSuffix = Common.prefString(sp, Common.KEY_SUFFIX, Common.DEFAULT_SUFFIX);
            sFlowPrefix = Common.prefString(sp, Common.KEY_FLOW_PREFIX, Common.DEFAULT_FLOW_PREFIX);
            sFlowSuffix = Common.prefString(sp, Common.KEY_FLOW_SUFFIX, Common.DEFAULT_FLOW_SUFFIX);
            sEnabled = Common.prefBoolean(sp, Common.KEY_ENABLED, true);
            sPlan = new String[]{Common.prefString(sp, Common.KEY_PLAN1, ""),
                    Common.prefString(sp, Common.KEY_PLAN2, "")};
            sShow = new boolean[]{Common.prefBoolean(sp, Common.KEY_SHOW1, true),
                    Common.prefBoolean(sp, Common.KEY_SHOW2, true)};
            log("state loaded: balance=" + sBalance + " plan=" + sPlan[0] + "/" + sPlan[1]
                    + " show=" + sShow[0] + "/" + sShow[1] + " enabled=" + sEnabled);
        } catch (Throwable t) {
            log("load failed: " + t);
        }
    }

    private static void save() {
        try {
            SharedPreferences sp = sApp.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
            sp.edit()
                    .putString(Common.KEY_BALANCE, sBalance)
                    .putString(Common.KEY_BALANCE1, sBalance1)
                    .putString(Common.KEY_BALANCE2, sBalance2)
                    .putString(Common.KEY_REMAIN, sRemain)
                    .putString(Common.KEY_REMAIN1, sRemain1)
                    .putString(Common.KEY_REMAIN2, sRemain2)
                    .putBoolean(Common.KEY_BALANCE1_SET, sB1Set)
                    .putBoolean(Common.KEY_BALANCE2_SET, sB2Set)
                    .putBoolean(Common.KEY_REMAIN1_SET, sR1Set)
                    .putBoolean(Common.KEY_REMAIN2_SET, sR2Set)
                    .putString(Common.KEY_PLAN1, sPlan[0])
                    .putString(Common.KEY_PLAN2, sPlan[1])
                    .putBoolean(Common.KEY_SHOW1, sShow[0])
                    .putBoolean(Common.KEY_SHOW2, sShow[1])
                    .putString(Common.KEY_PREFIX, sPrefix)
                    .putString(Common.KEY_SUFFIX, sSuffix)
                    .putString(Common.KEY_FLOW_PREFIX, sFlowPrefix)
                    .putString(Common.KEY_FLOW_SUFFIX, sFlowSuffix)
                    .putBoolean(Common.KEY_ENABLED, sEnabled)
                    .apply();
        } catch (Throwable ignored) {
        }
    }

    private static void registerReceiver() {
        if (sReceiverRegistered || sApp == null) return;
        try {
            IntentFilter f = new IntentFilter(Common.ACTION_PUSH);
            sApp.registerReceiver(new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    // 只接受本模块 App 发来的广播（receiver 是 EXPORTED，防止其它应用伪造余额/cookie）。
                    // fail-closed：getSentFromUid() 在 Android 14+ 可用（本模块 minSdk 34），
                    // 合法发送方就是本 App；拿不到发送方 uid 或查不到本 App uid 时无法校验，
                    // 一律拒绝处理，宁可丢一次推送也不能让伪造广播写入登录态。
                    int uid = -1;
                    int appUid = -1;
                    try {
                        uid = getSentFromUid();
                    } catch (Throwable ignored) {
                    }
                    try {
                        appUid = context.getPackageManager()
                                .getApplicationInfo(Common.APP, 0).uid;
                    } catch (Throwable ignored) {
                    }
                    if (uid < 0 || appUid < 0 || uid != appUid) {
                        log("reject push from uid=" + uid + " app=" + appUid);
                        return;
                    }
                    apply(intent);
                }
            }, f, Context.RECEIVER_EXPORTED);
            sReceiverRegistered = true;
            log("push receiver registered");
        } catch (Throwable t) {
            log("registerReceiver failed: " + t);
        }
    }

    /** SystemUI 进程内直接应用（等价于收到 ACTION_PUSH 广播，切回主线程）。 */
    static void applyLocal(final Intent i) {
        try {
            new Handler(Looper.getMainLooper()).post(new Runnable() {
                @Override
                public void run() {
                    apply(i);
                }
            });
        } catch (Throwable t) {
            log("applyLocal failed: " + t);
        }
    }

    private static void apply(Intent i) {
        if (i == null) return;
        try {
            if (sApp == null) ensureContext();   // Context 迟到时先补初始化（内部节流），否则 cookie/session 等分支会被 sApp!=null 挡掉
            if (i.hasExtra(Common.EXTRA_BALANCE)) {
                sBalance = str(i, Common.EXTRA_BALANCE);
            }
            if (i.hasExtra(Common.EXTRA_BALANCE1)) {
                sBalance1 = str(i, Common.EXTRA_BALANCE1);
                sB1Set = true;
            }
            if (i.hasExtra(Common.EXTRA_BALANCE2)) {
                sBalance2 = str(i, Common.EXTRA_BALANCE2);
                sB2Set = true;
            }
            if (i.hasExtra(Common.EXTRA_REMAIN)) {
                sRemain = str(i, Common.EXTRA_REMAIN);
            }
            if (i.hasExtra(Common.EXTRA_REMAIN1)) {
                sRemain1 = str(i, Common.EXTRA_REMAIN1);
                sR1Set = true;
            }
            if (i.hasExtra(Common.EXTRA_REMAIN2)) {
                sRemain2 = str(i, Common.EXTRA_REMAIN2);
                sR2Set = true;
            }
            String[] plan = sPlan.clone();
            // 空串不覆盖旧套餐：App 没读到手机管家设置时推送的就是空串，不能把已有套餐清掉
            if (i.hasExtra(Common.EXTRA_PLAN1) && !str(i, Common.EXTRA_PLAN1).isEmpty()) {
                plan[0] = str(i, Common.EXTRA_PLAN1);
            }
            if (i.hasExtra(Common.EXTRA_PLAN2) && !str(i, Common.EXTRA_PLAN2).isEmpty()) {
                plan[1] = str(i, Common.EXTRA_PLAN2);
            }
            sPlan = plan;
            boolean[] show = sShow.clone();
            if (i.hasExtra(Common.EXTRA_SHOW1)) show[0] = i.getBooleanExtra(Common.EXTRA_SHOW1, true);
            if (i.hasExtra(Common.EXTRA_SHOW2)) show[1] = i.getBooleanExtra(Common.EXTRA_SHOW2, true);
            sShow = show;
            if (i.hasExtra(Common.EXTRA_PREFIX)) sPrefix = str(i, Common.EXTRA_PREFIX);
            if (i.hasExtra(Common.EXTRA_SUFFIX)) sSuffix = str(i, Common.EXTRA_SUFFIX);
            if (i.hasExtra(Common.EXTRA_FLOW_PREFIX)) sFlowPrefix = str(i, Common.EXTRA_FLOW_PREFIX);
            if (i.hasExtra(Common.EXTRA_FLOW_SUFFIX)) sFlowSuffix = str(i, Common.EXTRA_FLOW_SUFFIX);
            if (i.hasExtra(Common.EXTRA_ENABLED)) {
                sEnabled = i.getBooleanExtra(Common.EXTRA_ENABLED, true);
            }
            // 内部测试钩子：用给定原文刷新一遍，验证完整链路
            if (i.getBooleanExtra("setorig", false)) {
                sOrig = new String[]{str(i, "orig1"), str(i, "orig2")};
            }
            if (i.hasExtra("orig1") || i.hasExtra("orig2")) {
                log("selftest [" + text(0, str(i, "orig1")) + "] ["
                        + text(1, str(i, "orig2")) + "]");
            }
            if (i.hasExtra(Common.EXTRA_API_COOKIE) && sApp != null) {
                String ck = str(i, Common.EXTRA_API_COOKIE);
                boolean on = i.getBooleanExtra(Common.EXTRA_API_ON, true);
                String aid = str(i, Common.EXTRA_API_APPID);
                SharedPreferences spx = sApp.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
                String oldCk = Common.prefString(spx, Common.KEY_API_COOKIE, "");
                boolean oldOn = Common.prefBoolean(spx, Common.KEY_API_ON, true);
                String oldAid = Common.prefString(spx, Common.KEY_API_APPID, "");
                // pushConfig 每次都带全量登录态：值没变就别写 prefs、别刷日志（SystemUI 侧每次 pushConfig 都会打）
                boolean ckChanged = !ck.equals(oldCk);
                if (ckChanged || on != oldOn || !aid.equals(oldAid)) {
                    spx.edit()
                            .putString(Common.KEY_API_COOKIE, ck)
                            .putBoolean(Common.KEY_API_ON, on)
                            .putString(Common.KEY_API_APPID, aid)
                            .apply();
                    log("api config saved len=" + ck.length() + " on=" + on + " appId=" + aid);
                }                // Cookie 未变化就不再触发同步（避免配置广播与 sync 互相回环导致 CPU 飙高）
                if (ckChanged) {
                    UnicomApi.syncAsync(sApp, false);
                }
            }
            if (i.hasExtra(Common.EXTRA_CMCC_COOKIE) && sApp != null) {
                String ck2 = str(i, Common.EXTRA_CMCC_COOKIE);
                SharedPreferences spm = sApp.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
                String oldCk2 = Common.prefString(spm, Common.KEY_CMCC_COOKIE, "");
                // 只有真的变化才写/重启/拉取：pushConfig 每次都带 cookie，相同值反复处理只会重置定时器
                if (!ck2.equals(oldCk2)) {
                    spm.edit().putString(Common.KEY_CMCC_COOKIE, ck2).apply();
                    log("cmcc cookie saved len=" + ck2.length());
                    try { CmccWeb.restart(sApp); } catch (Throwable t) { log("cmcc restart fail: " + t); }
                    if (!ck2.isEmpty()) {
                        new Thread(new Runnable() { @Override public void run() {
                            try { CmccWeb.sync(sApp); } catch (Throwable ignored) {}
                        }}, "balbar-cmcc").start();
                    }
                }
            }
            if (i.hasExtra(Common.EXTRA_CBN_SESSION) && sApp != null) {
                String sid = str(i, Common.EXTRA_CBN_SESSION);
                SharedPreferences spx = sApp.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
                String oldSid = Common.prefString(spx, Common.KEY_CBN_SESSION, "");
                if (!sid.equals(oldSid)) {
                    spx.edit().putString(Common.KEY_CBN_SESSION, sid).apply();
                    log("cbn session saved len=" + sid.length());
                    try { CbnApi.restart(sApp); } catch (Throwable t) { log("cbn restart fail: " + t); }
                    if (!sid.isEmpty()) {
                        new Thread(new Runnable() { @Override public void run() {
                            try { CbnApi.sync(sApp); } catch (Throwable ignored) {}
                        }}, "balbar-cbn").start();
                    }
                }
            }
            if (i.hasExtra(Common.EXTRA_AUTO_ON) && sApp != null) {
                boolean on = i.getBooleanExtra(Common.EXTRA_AUTO_ON, true);
                SharedPreferences spa = sApp.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
                boolean oldOn = Common.prefBoolean(spa, Common.KEY_AUTO_ON, true);
                // 只在真正翻转时 restart：pushConfig 每次都带 auto_on=true，
                // 以前每次都 restart 会把三家定时器重置回「完整间隔之后」，App 经常打开就永远到不了点
                if (oldOn != on) {
                    spa.edit().putBoolean(Common.KEY_AUTO_ON, on).apply();
                    log("auto_on = " + on);
                    if (on) {
                        UnicomApi.restart(sApp);
                        try { CbnApi.restart(sApp); } catch (Throwable ignored) {}
                        try { CmccWeb.restart(sApp); } catch (Throwable ignored) {}
                    }
                }
            }
            if (sApp != null && (i.hasExtra(Common.EXTRA_HAS_SIM1) || i.hasExtra(Common.EXTRA_HAS_SIM2)
                    || i.hasExtra(Common.EXTRA_CARRIER1) || i.hasExtra(Common.EXTRA_CARRIER2))) {
                // 物理 SIM 布局（CarrierSlots 的结果）落到 SystemUI prefs，slotsOf* 的自动识别才不是老黄历
                SharedPreferences spc = sApp.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
                SharedPreferences.Editor edc = spc.edit();
                boolean changed = false;
                // 用本地变量记录目标值：apply() 是异步落盘，同一次会话里 spc.getString 可能还读到旧值
                boolean curHas1 = Common.prefBoolean(spc, Common.KEY_HAS_SIM1, false);
                boolean curHas2 = Common.prefBoolean(spc, Common.KEY_HAS_SIM2, false);
                String curCar1 = Common.prefString(spc, Common.KEY_CARRIER1, "");
                String curCar2 = Common.prefString(spc, Common.KEY_CARRIER2, "");
                if (i.hasExtra(Common.EXTRA_HAS_SIM1)) {
                    boolean v = i.getBooleanExtra(Common.EXTRA_HAS_SIM1, false);
                    if (v != curHas1) {
                        edc.putBoolean(Common.KEY_HAS_SIM1, v);
                        curHas1 = v;
                        changed = true;
                    }
                }
                if (i.hasExtra(Common.EXTRA_HAS_SIM2)) {
                    boolean v = i.getBooleanExtra(Common.EXTRA_HAS_SIM2, false);
                    if (v != curHas2) {
                        edc.putBoolean(Common.KEY_HAS_SIM2, v);
                        curHas2 = v;
                        changed = true;
                    }
                }
                // 空串不覆盖：App 侧暂未识别出来时保留 SystemUI 已有的物理运营商
                if (i.hasExtra(Common.EXTRA_CARRIER1)) {
                    String v = str(i, Common.EXTRA_CARRIER1);
                    if (!v.isEmpty() && !v.equals(curCar1)) {
                        edc.putString(Common.KEY_CARRIER1, v);
                        curCar1 = v;
                        changed = true;
                    }
                }
                if (i.hasExtra(Common.EXTRA_CARRIER2)) {
                    String v = str(i, Common.EXTRA_CARRIER2);
                    if (!v.isEmpty() && !v.equals(curCar2)) {
                        edc.putString(Common.KEY_CARRIER2, v);
                        curCar2 = v;
                        changed = true;
                    }
                }
                if (changed) {
                    edc.apply();
                    log("sim layout has=" + curHas1 + "/" + curHas2
                            + " carrier=" + curCar1 + "/" + curCar2);
                }
            }
            if ((i.hasExtra(Common.EXTRA_SLOT1_LOGIN) || i.hasExtra(Common.EXTRA_SLOT2_LOGIN)) && sApp != null) {
                SharedPreferences sps = sApp.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
                SharedPreferences.Editor eds = sps.edit();
                if (i.hasExtra(Common.EXTRA_SLOT1_LOGIN)) {
                    eds.putString(Common.KEY_SLOT1_LOGIN, str(i, Common.EXTRA_SLOT1_LOGIN));
                }
                if (i.hasExtra(Common.EXTRA_SLOT2_LOGIN)) {
                    eds.putString(Common.KEY_SLOT2_LOGIN, str(i, Common.EXTRA_SLOT2_LOGIN));
                }
                eds.apply();
                log("slot login = " + Common.prefString(sps, Common.KEY_SLOT1_LOGIN, "")
                        + "/" + Common.prefString(sps, Common.KEY_SLOT2_LOGIN, ""));
            }
            if (i.hasExtra(Common.EXTRA_API_INTERVAL1) && sApp != null) {
                int m = i.getIntExtra(Common.EXTRA_API_INTERVAL1, Common.DEFAULT_API_INTERVAL);
                if (m < 1) m = 1;
                if (m > 1440) m = 1440;
                SharedPreferences spi = sApp.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
                int old = Common.prefInt(spi, Common.KEY_API_INTERVAL1, -1);
                if (old != m) {
                    spi.edit().putInt(Common.KEY_API_INTERVAL1, m).apply();
                    log("api interval1 = " + m + " min");
                    UnicomApi.restart(sApp);
                }
            }
            if (i.hasExtra(Common.EXTRA_API_INTERVAL2) && sApp != null) {
                int m = i.getIntExtra(Common.EXTRA_API_INTERVAL2, Common.DEFAULT_API_INTERVAL);
                if (m < 1) m = 1;
                if (m > 1440) m = 1440;
                SharedPreferences spi = sApp.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
                int old = Common.prefInt(spi, Common.KEY_API_INTERVAL2, -1);
                if (old != m) {
                    spi.edit().putInt(Common.KEY_API_INTERVAL2, m).apply();
                    log("api interval2 = " + m + " min");
                    try { CbnApi.restart(sApp); } catch (Throwable ignored) {}
                    try { CmccWeb.restart(sApp); } catch (Throwable ignored) {}
                }
            }
            if (i.hasExtra(Common.EXTRA_API_INTERVAL) && sApp != null) {
                int m = i.getIntExtra(Common.EXTRA_API_INTERVAL, Common.DEFAULT_API_INTERVAL);
                if (m < 1) m = 1;
                if (m > 1440) m = 1440;
                SharedPreferences spi = sApp.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
                int old = Common.prefInt(spi, Common.KEY_API_INTERVAL, -1);
                if (old != m) {
                    spi.edit().putInt(Common.KEY_API_INTERVAL, m).apply();
                    log("api interval = " + m + " min");
                    UnicomApi.restart(sApp);
                    try { CbnApi.restart(sApp); } catch (Throwable ignored) {}
                    try { CmccWeb.restart(sApp); } catch (Throwable ignored) {}
                }
            }
            if (i.hasExtra(Common.EXTRA_SYNC_JSON) && sApp != null) {
                applyDataJson(str(i, Common.EXTRA_SYNC_JSON));
            }
            save();
            log("push applied: plan=" + sPlan[0] + "/" + sPlan[1]
                    + " show=" + sShow[0] + "/" + sShow[1]);
            refreshFlow();
        } catch (Throwable t) {
            log("apply failed: " + t);
        }
    }

    /** App 侧刷新后的数据并入 SystemUI prefs：每组时间戳只增不减，旧值不会把新值盖回去。 */
    private static void applyDataJson(String js) {
        try {
            if (js == null || js.isEmpty()) return;
            org.json.JSONObject o = new org.json.JSONObject(js);
            SharedPreferences sp = sApp.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
            SharedPreferences.Editor ed = sp.edit();
            java.util.HashSet<String> skip = new java.util.HashSet<String>();
            for (String pre : new String[]{"api", "cbn", "cmcc"}) {
                String lk = pre + "_last";
                if (!o.has(lk)) continue;
                long nv = 0, cur = 0;
                try { nv = Long.parseLong(String.valueOf(o.opt(lk))); } catch (Throwable ignored) {}
                cur = Common.prefLong(sp, lk, 0);
                if (nv < cur) skip.add(pre);
            }
            for (String k : Common.DATA_KEYS) {
                if (!o.has(k)) continue;
                int us = k.indexOf('_');
                if (us > 0 && skip.contains(k.substring(0, us))) continue;
                Object v = o.opt(k);
                // 按 DATA_KEYS 规范类型落盘（*_ok=Boolean，其余=String）：
                // Number 转字符串不截断小数，JSONObject.NULL / "null" 清除该键，
                // 不再 putLong / 写 "null" 造成类型漂移后被 catch-ignored 吞掉。
                Object norm = Common.putDataValue(ed, k, v);
                // balance1/2、remain1/2 在内存里有对应字段，apply() 紧接着的 save()
                // 会用内存值全量写回这组键；只写 prefs 不更新内存，刚合并的新值
                // 立刻被旧值盖掉、refreshFlow 用的也是旧值。所以合并时同步内存字段
                // 与「已显式设置」标志，让 save() 写回的正是合并后的值。
                // norm 为 null 表示对端明确无值（NULL/"null"），内存同步清空。
                if (norm instanceof String || norm == null) {
                    String sv = norm == null ? "" : (String) norm;
                    if (Common.KEY_BALANCE1.equals(k)) {
                        sBalance1 = sv;
                        sB1Set = true;
                    } else if (Common.KEY_BALANCE2.equals(k)) {
                        sBalance2 = sv;
                        sB2Set = true;
                    } else if (Common.KEY_REMAIN1.equals(k)) {
                        sRemain1 = sv;
                        sR1Set = true;
                    } else if (Common.KEY_REMAIN2.equals(k)) {
                        sRemain2 = sv;
                        sR2Set = true;
                    }
                }
            }
            ed.apply();
            log("data merged from app");
        } catch (Throwable t) {
            log("applyDataJson failed: " + t);
        }
    }

    private static String str(Intent i, String key) {
        String v = i.getStringExtra(key);
        return v == null ? "" : v.trim();
    }

    /** 反射调一次 VivoStatusBarEx.setSimcardFlow（参数会被改写），让面板当场刷新。 */
    private static void refreshFlow() {
        try {
            Class<?> depCls = Class.forName("com.android.systemui.Dependency", false, sCl);
            Object dep = depCls.getField("sDependency").get(null);
            if (dep == null) return;
            Class<?> barExCls = Class.forName(
                    "com.vivo.systemui.statusbar.phone.VivoStatusBarEx", false, sCl);
            Object ex = null;
            for (java.lang.reflect.Method m : dep.getClass().getMethods()) {
                if ("getDependencyInner".equals(m.getName()) && m.getParameterCount() == 1) {
                    m.setAccessible(true);
                    ex = m.invoke(dep, barExCls);
                    break;
                }
            }
            if (ex == null) return;
            if (sOrig[0].isEmpty() && sOrig[1].isEmpty()
                    && sBalance.isEmpty() && sBalance1.isEmpty() && sBalance2.isEmpty()
                    && sRemain.isEmpty() && sRemain1.isEmpty() && sRemain2.isEmpty()) return;   // 完全没数据才等 vivo 自己刷新
            java.lang.reflect.Method set = barExCls.getMethod(
                    "setSimcardFlow", String.class, String.class);
            set.setAccessible(true);
            set.invoke(ex, sOrig[0], sOrig[1]);
            log("flow refreshed");
        } catch (Throwable t) {
            log("refreshFlow failed: " + t);
        }
    }
}