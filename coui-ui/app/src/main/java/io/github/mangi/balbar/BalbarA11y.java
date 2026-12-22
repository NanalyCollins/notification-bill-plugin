package io.github.collins.balbar;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.content.SharedPreferences;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 无障碍读屏：在「中国联通 / 中国广电营业厅」里把首页的话费余额、剩余流量读出来。
 *
 * 这么做的原因：联通 App 是梆梆加固，注入会被检测到直接闪退；无障碍是系统侧读屏，
 * 完全在 App 外面，壳看不到，也不需要 root。
 *
 * 读到的数据写进本模块 prefs 并广播给 SystemUI，通知面板那一行立即更新。
 */
public class BalbarA11y extends AccessibilityService {

    private static final String UNICOM = "com.sinovatech.unicom.ui";
    private static final String CMCC = "com.greenpoint.android.mc10086.activity";
    private static final String CBN = "com.ai.obc.cbn.app";
    private static final String CTCC = "com.ct.client";

    /** 营业厅包名 -> 运营商关键字（用于和 SIM 卡的 carrierName 对上）。 */
    private static String carrierKeyword(String pkg) {
        if (UNICOM.equals(pkg)) return "联通";
        if (CMCC.equals(pkg)) return "移动";
        if (CBN.equals(pkg)) return "广电";
        if (CTCC.equals(pkg)) return "电信";
        return null;
    }

    /** 没权限读订阅信息时的兜底：双卡按 0/1 顺序。 */
    private static final java.util.Map<String, Integer> FALLBACK_SLOT =
            new java.util.HashMap<String, Integer>() {{
                put("联通", 0); put("广电", 1);
            }};

    private static final Pattern BALANCE = Pattern.compile(
            "(?:剩余话费|话费余额|可用余额|账户余额|当前余额|账户当前可用余额|余额)"
                    + "[^0-9]{0,14}?([0-9]{1,7}(?:\\.[0-9]{1,2})?)\\s*元");
    private static final Pattern REMAIN_DATA = Pattern.compile(
            "(?:通用流量|专属流量|定向流量|剩余流量|可用流量|剩余国内流量|国内剩余流量|剩余)"
                    + "[^0-9]{0,10}?([0-9]{1,7}(?:\\.[0-9]{1,3})?)\\s*(TB|GB|MB|KB)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern USED_DATA = Pattern.compile(
            "已用[^0-9]{0,10}?([0-9]{1,7}(?:\\.[0-9]{1,3})?)\\s*(TB|GB|MB|KB)",
            Pattern.CASE_INSENSITIVE);

    /** 移动 App 首页布局是「值在前、标签在后」，例如：25.95|元|话费余额、12.3|GB|通用流量 */
    private static final Pattern CMCC_BAL = Pattern.compile(
            "([0-9]{1,7}(?:\\.[0-9]{1,2})?)\\s*\\|\\s*元\\s*\\|\\s*话费余额");
    private static final Pattern CMCC_FLOW = Pattern.compile(
            "([0-9]{1,7}(?:\\.[0-9]{1,3})?)\\s*\\|\\s*(TB|GB|MB|KB)\\s*\\|\\s*通用流量",
            Pattern.CASE_INSENSITIVE);

    /** 整屏文本调试日志开关（prefs，默认关）：关时只打包名/长度等元信息，不落 a11y.log。 */
    static final String KEY_DEBUG_A11Y_LOG = "debug_a11y_log";
    private static final int MAX_NODES = 500;
    /** a11y.log 文件 IO 专用单线程，避免在无障碍回调（主线程）里写文件。 */
    private static final java.util.concurrent.ExecutorService sLogExec =
            java.util.concurrent.Executors.newSingleThreadExecutor(new java.util.concurrent.ThreadFactory() {
                @Override
                public Thread newThread(Runnable r) {
                    Thread t = new Thread(r, "balbar-a11y-log");
                    t.setDaemon(true);
                    return t;
                }
            });

    private long lastScan;

    private boolean debugLog() {
        try {
            return getSharedPreferences(Common.PREFS, MODE_PRIVATE)
                    .getBoolean(KEY_DEBUG_A11Y_LOG, false);
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        // 能连上说明用户已开启：记为「希望开启」，A11yKeeper 才可保活写回
        try {
            getSharedPreferences(Common.PREFS, MODE_PRIVATE).edit()
                    .putBoolean(A11yKeeper.KEY_A11Y_WANTED, true)
                    .putBoolean(A11yKeeper.KEY_A11Y_LAST_PRESENT, true).apply();
        } catch (Throwable ignored) {
        }
        if (!debugLog()) {
            // 调试开关关时清掉历史 a11y.log（旧版本可能已写入整屏文本，含手机号/姓名）
            try {
                new java.io.File(getFilesDir(), "a11y.log").delete();
                new java.io.File(getFilesDir(), "a11y.log.old").delete();
            } catch (Throwable ignored) {
            }
        }
        log("service connected");
        // 无障碍服务被系统绑定即启动 60s 调度（不依赖 KeepAlive 是否已起来）
        try {
            A11yKeeper.schedule(this);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        try {
            if (event == null) return;
            CharSequence p = event.getPackageName();
            if (p == null) return;
            String pkg = p.toString();
            if (carrierKeyword(pkg) == null) return;
            long now = System.currentTimeMillis();
            if (now - lastScan < 2000) return;   // 防抖
            lastScan = now;
            StringBuilder sb = new StringBuilder();
            int[] budget = new int[]{MAX_NODES};
            boolean hit = false;
            try {
                java.util.List<android.view.accessibility.AccessibilityWindowInfo> wins = getWindows();
                if (wins != null) {
                    for (android.view.accessibility.AccessibilityWindowInfo w : wins) {
                        if (w == null) continue;
                        AccessibilityNodeInfo r = null;
                        try {
                            r = w.getRoot();
                            if (r == null) continue;
                            CharSequence rp = r.getPackageName();
                            if (rp != null && pkg.equals(rp.toString())) {
                                collect(r, sb, 0, budget);
                                hit = true;
                            }
                        } finally {
                            recycleQuietly(r);
                            recycleQuietly(w);
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
            if (!hit) {
                AccessibilityNodeInfo root = getRootInActiveWindow();
                if (root == null) return;
                try {
                    CharSequence rootPkg = root.getPackageName();
                    if (rootPkg == null || !pkg.equals(rootPkg.toString())) return;
                    collect(root, sb, 0, budget);
                } finally {
                    recycleQuietly(root);
                }
            }
            String text = sb.toString();
            log("scan " + pkg + " len=" + text.length());
            parse(pkg, text);
        } catch (Throwable t) {
            log("event error " + t);
        }
    }

    /** API 33+ recycle 已废弃（无操作），低版本仍需释放；统一吞异常。 */
    @SuppressWarnings("deprecation")
    private static void recycleQuietly(AccessibilityNodeInfo n) {
        if (n == null) return;
        try { n.recycle(); } catch (Throwable ignored) {}
    }

    @SuppressWarnings("deprecation")
    private static void recycleQuietly(android.view.accessibility.AccessibilityWindowInfo w) {
        if (w == null) return;
        try { w.recycle(); } catch (Throwable ignored) {}
    }

    /** 遍历收集文本；budget 为剩余节点数上限，子节点用完即 recycle（node 本身由调用方释放）。 */
    private void collect(AccessibilityNodeInfo node, StringBuilder sb, int depth, int[] budget) {
        if (node == null || depth > 25 || sb.length() > 4000 || budget[0]-- <= 0) return;
        CharSequence t = node.getText();
        if (t != null && t.length() > 0) sb.append(t).append('\n');
        CharSequence d = node.getContentDescription();
        if (d != null && d.length() > 0) sb.append(d).append('\n');
        int n = node.getChildCount();
        for (int i = 0; i < n; i++) {
            AccessibilityNodeInfo c = node.getChild(i);
            if (c == null) continue;
            try {
                collect(c, sb, depth + 1, budget);
            } finally {
                recycleQuietly(c);
            }
        }
    }

    private void parse(String pkg, String text) {
        SharedPreferences sp = getSharedPreferences(Common.PREFS, MODE_PRIVATE);
        SharedPreferences.Editor e = sp.edit();
        StringBuilder logLine = new StringBuilder();

        Matcher b = BALANCE.matcher(text);
        int slot = slotOf(pkg);
        if (slot < 0) {   // 本机没插这张卡：不解析，避免把数据写到错的卡上
            return;
        }
        // 只在 carrier 为空时写入，避免覆盖 CarrierSlots 的物理运营商识别（映射≠物理时会抖动）
        String cKey = slot == 0 ? Common.KEY_CARRIER1 : Common.KEY_CARRIER2;
        if (sp.getString(cKey, "").isEmpty()) e.putString(cKey, carrierName(pkg));
        String bKey = slot == 0 ? Common.KEY_BALANCE1 : Common.KEY_BALANCE2;
        String rKey = slot == 0 ? Common.KEY_REMAIN1 : Common.KEY_REMAIN2;
        if (CMCC.equals(pkg)) {
            String norm = text.replace('\n', '|');
            Matcher mb = CMCC_BAL.matcher(norm);
            if (mb.find()) {
                String v = mb.group(1);
                e.putString(bKey, v);
                logLine.append("balance=").append(v).append(' ');
            }
            Matcher mf = CMCC_FLOW.matcher(norm);
            if (mf.find()) {
                String v = mf.group(1) + mf.group(2).toUpperCase();
                e.putString(rKey, v);
                logLine.append("remain=").append(v).append(' ');
            }
        } else if (b.find()) {
            String v = b.group(1);
            e.putString(bKey, v);
            logLine.append("balance=").append(v).append(' ');
        }
        if (!CMCC.equals(pkg)) {
        Matcher r = REMAIN_DATA.matcher(text);
        // 广电的剩余流量也由无障碍读（App 进程广播能到 SystemUI；广电进程内的 hook 广播送不出）
        if (r.find()) {
            String v = r.group(1) + r.group(2).toUpperCase();
            e.putString(rKey, v);
            logLine.append("remain=").append(v).append(' ');
        } else {
            Matcher u = USED_DATA.matcher(text);
            if (u.find()) {
                logLine.append("used=").append(u.group(1)).append(u.group(2)).append(' ');
            }
        }
        }
        // 便于排错：把含关键词的原始文本行也记下来
        if (logLine.length() > 0) {
            e.putBoolean(Common.KEY_ENABLED, true);
            e.apply();
            try {
                StatsStore.add(this, carrierKeyword(pkg),
                        StatsStore.num(sp.getString(rKey, "")),
                        StatsStore.num(sp.getString(bKey, "")));
            } catch (Throwable ignored) {
            }
            log("got " + pkg + " " + logLine);
            push();
            if (!UNICOM.equals(pkg)) closeApp(pkg);
        }
        // 整屏全文只在调试开关开时打（可能含手机号/姓名）；关时只留元信息
        if (debugLog()) {
            String flat = text.replace('\n', '|');
            if (flat.length() > 700) flat = flat.substring(0, 700);
            log((logLine.length() > 0 ? "text=" : "no match; text=") + flat);
        } else if (logLine.length() == 0) {
            log("no match " + pkg + " len=" + text.length());
        }
    }

    /** 营业厅 App -> 运营商显示名（用于设置页标注「卡1 · 中国联通」）。 */
    private String carrierName(String pkg) {
        if (UNICOM.equals(pkg)) return "中国联通";
        if (CMCC.equals(pkg)) return "中国移动";
        if (CBN.equals(pkg)) return "中国广电";
        if (CTCC.equals(pkg)) return "中国电信";
        return "";
    }

    /**
     * 这个营业厅对应的卡槽：按当前 SIM 的运营商名匹配；读不到订阅信息时用兜底表。
     * 返回 -1 表示当前没有该运营商的卡（这时不解析，避免把数据写到错的卡上）。
     */
    private int slotOf(String pkg) {
        String kw = carrierKeyword(pkg);
        if (kw == null) return -1;
        // 首页「登录的卡」明确指定了这个运营商的槽位时以它为准（和三个 slotsOf* 的映射一致）
        try {
            SharedPreferences sp = getSharedPreferences(Common.PREFS, MODE_PRIVATE);
            String l1 = sp.getString(Common.KEY_SLOT1_LOGIN, "");
            String l2 = sp.getString(Common.KEY_SLOT2_LOGIN, "");
            if (kw.equals(l1)) return 0;
            if (kw.equals(l2)) return 1;
        } catch (Throwable ignored) {
        }
        try {
            android.telephony.SubscriptionManager sm =
                    (android.telephony.SubscriptionManager) getSystemService(
                            android.content.Context.TELEPHONY_SUBSCRIPTION_SERVICE);
            java.util.List<android.telephony.SubscriptionInfo> list =
                    sm == null ? null : sm.getActiveSubscriptionInfoList();
            if (list != null) {
                for (android.telephony.SubscriptionInfo si : list) {
                    String name = String.valueOf(si.getCarrierName()) + " "
                            + String.valueOf(si.getDisplayName());
                    if (name.contains(kw)) {
                        int idx = si.getSimSlotIndex();
                        log("slot(" + pkg + ")=" + idx);
                        if (idx >= 0) return idx;
                    }
                }
                // 有列表但没匹配到（运营商名可能被改/为空）：落到兜底表，不要直接放弃
            }
        } catch (Throwable ignored) {
        }
        Integer fb = FALLBACK_SLOT.get(kw);
        int out = fb == null ? -1 : fb;
        // 订阅名读不到时优先用 CarrierSlots 的缓存（要求该槽 has_sim 为真），最后才用旧机型的固定顺序
        try {
            SharedPreferences sp = getSharedPreferences(Common.PREFS, MODE_PRIVATE);
            String c1 = sp.getString(Common.KEY_CARRIER1, "");
            String c2 = sp.getString(Common.KEY_CARRIER2, "");
            boolean h1 = sp.getBoolean(Common.KEY_HAS_SIM1, false);
            boolean h2 = sp.getBoolean(Common.KEY_HAS_SIM2, false);
            if (h1 && c1.contains(kw)) out = 0;
            else if (h2 && c2.contains(kw)) out = 1;
        } catch (Throwable ignored) {
        }
        log("slot(" + pkg + ") fallback=" + out);
        return out;
    }

    /** 读到非联通运营商数据后，稍等再强制关闭该营业厅 App（自动读→关）。 */
    private void closeApp(final String pkg) {
        // 只关闭「本模块自己拉起」的营业厅；用户从桌面自己打开的不要关
        if (!CarrierAuto.isSelfLaunched(pkg)) {
            log("keep " + pkg + " (user launched)");
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Thread.sleep(1500);
                    Runtime.getRuntime().exec(new String[]{"/system/bin/su", "-c", "am force-stop " + pkg})
                            .waitFor(5, java.util.concurrent.TimeUnit.SECONDS);
                    log("auto-close " + pkg);
                } catch (Throwable t) {
                }
            }
        }, "balbar-a11y-close").start();
    }

    private void push() {
        SharedPreferences sp = getSharedPreferences(Common.PREFS, MODE_PRIVATE);
        Intent i = new Intent(Common.ACTION_PUSH).setPackage(Common.SYSTEMUI);
        // 只带非空值，避免把另一张卡已有的读数清空
        putIfNotEmpty(i, Common.EXTRA_BALANCE1, sp.getString(Common.KEY_BALANCE1, ""));
        putIfNotEmpty(i, Common.EXTRA_BALANCE2, sp.getString(Common.KEY_BALANCE2, ""));
        putIfNotEmpty(i, Common.EXTRA_REMAIN1, sp.getString(Common.KEY_REMAIN1, ""));
        putIfNotEmpty(i, Common.EXTRA_REMAIN2, sp.getString(Common.KEY_REMAIN2, ""));
        i.putExtra(Common.EXTRA_PREFIX, sp.getString(Common.KEY_PREFIX, Common.DEFAULT_PREFIX));
        i.putExtra(Common.EXTRA_SUFFIX, sp.getString(Common.KEY_SUFFIX, Common.DEFAULT_SUFFIX));
        i.putExtra(Common.EXTRA_ENABLED, sp.getBoolean(Common.KEY_ENABLED, true));
        sendBroadcast(i);
        try {
            BalbarWidget.updateAll(this);
        } catch (Throwable ignored) {
        }
        try {
            KeepAlive.updateNotif(this);
        } catch (Throwable ignored) {
        }
    }

    private void putIfNotEmpty(Intent i, String key, String v) {
        if (v != null && !v.isEmpty()) i.putExtra(key, v);
    }

    private void log(final String s) {
        android.util.Log.i("BalBarA11y", s);
        // 持久化 a11y.log 同样受调试开关控制（默认关）；文件 IO 挪到后台单线程
        if (!debugLog()) return;
        try {
            sLogExec.execute(new Runnable() {
                @Override
                public void run() {
                    try {
                        java.io.File dir = getFilesDir();
                        java.io.File f = new java.io.File(dir, "a11y.log");
                        // 日志有上限：超过 256KB 轮转一份 a11y.log.old，只保留最近两份
                        if (f.exists() && f.length() > 256 * 1024) {
                            java.io.File old = new java.io.File(dir, "a11y.log.old");
                            if (old.exists()) old.delete();
                            f.renameTo(old);
                        }
                        java.io.FileWriter w = new java.io.FileWriter(f, true);
                        w.write(new java.text.SimpleDateFormat("MM-dd HH:mm:ss")
                                .format(new java.util.Date()) + " " + s + "\n");
                        w.close();
                    } catch (Throwable ignored) {
                    }
                }
            });
        } catch (Throwable ignored) {
        }
    }

    @Override
    public boolean onUnbind(Intent intent) {
        // 被解绑且已不在 enabled 列表 = 用户在系统设置手动关闭：清「希望开启」，保活不再写回。
        // 仍在列表的解绑（系统/ROM 异常）保留标记，靠 A11yKeeper 校准自愈。
        try {
            if (!A11yKeeper.isListed(this)) {
                getSharedPreferences(Common.PREFS, MODE_PRIVATE).edit()
                        .putBoolean(A11yKeeper.KEY_A11Y_WANTED, false)
                        .putBoolean(A11yKeeper.KEY_A11Y_LAST_PRESENT, false).apply();
                log("unbound and not listed: respect user disable");
            }
        } catch (Throwable ignored) {
        }
        return super.onUnbind(intent);
    }

    @Override
    public void onInterrupt() {
    }
}