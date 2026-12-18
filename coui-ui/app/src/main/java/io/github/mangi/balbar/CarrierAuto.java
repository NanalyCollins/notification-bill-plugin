package io.github.collins.balbar;

import android.content.Context;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 一轮「自动读取各运营商」：
 *  - 联通：Cookie 直读（未运行自动拉起），成功后自动关闭联通 App（见 AutoCookie）。
 *  - 其它运营商（广电/移动/电信，按 SIM 自动识别）：自动拉起对应营业厅 App，
 *    等无障碍读出数值，随后自动关闭该 App。
 *
 * SIM 识别优先用 root 读 getprop（无需运行时权限），再兜底 SubscriptionManager；
 * 包可见性用 manifest 的 <queries> 解决。
 */
final class CarrierAuto {

    static final String TAG = "BalBarCarrier";
    static final String UNICOM = "com.sinovatech.unicom.ui";
    static final String CBN = "com.ai.obc.cbn.app";
    static final String CMCC = "com.greenpoint.android.mc10086.activity";
    static final String CTCC = "com.ct.client";

    /** 本模块自己拉起的营业厅包 -> 时间戳；只有这些才允许读完后自动关闭，用户手动打开的不关。 */
    static final java.util.concurrent.ConcurrentHashMap<String, Long> SELF_LAUNCH =
            new java.util.concurrent.ConcurrentHashMap<String, Long>();

    /** 模块拉起后多久内算「自己拉起」（毫秒）。 */
    static final long SELF_WINDOW_MS = 90000L;

    static void markSelf(String pkg) {
        if (pkg != null) SELF_LAUNCH.put(pkg, System.currentTimeMillis());
    }

    /** 该 App 是否是本模块刚刚拉起的（用于决定读完后要不要自动关闭）。 */
    static boolean isSelfLaunched(String pkg) {
        Long t = SELF_LAUNCH.get(pkg);
        if (t == null) return false;
        long age = System.currentTimeMillis() - t;
        if (age > SELF_WINDOW_MS) { SELF_LAUNCH.remove(pkg); return false; }
        return true;
    }

    static void clearSelf(String pkg) {
        if (pkg != null) SELF_LAUNCH.remove(pkg);
    }

    private CarrierAuto() {
    }

    static void runCycle(Context ctx) {
        runCycle(ctx, false);
    }

    /** force=true：手动刷新，忽略「未插卡运营商」的间隔限制，全部立即拉一次。 */
    static void runCycle(Context ctx, boolean force) {
        try { CarrierSlots.sync(ctx); } catch (Throwable ignored) {}   // 卡1/卡2 运营商实时识别
        Set<String> ops = detectOperators(ctx);
        Log.i(TAG, "operators=" + ops);
        boolean hasUnicom = ops.contains("联通");
        Set<String> others = new LinkedHashSet<String>();
        if (ops.contains("广电")) others.add(CBN);
        if (ops.contains("移动")) others.add(CMCC);
        if (ops.contains("电信")) others.add(CTCC);

        // 未插卡运营商（装了营业厅 App 但没插它的卡）：单独开关 + 单独间隔
        android.content.SharedPreferences nsp = ctx.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
        boolean noSimAuto = nsp.getBoolean(Common.KEY_NO_SIM_AUTO, true);
        long noSimIv = Math.max(1, Math.min(1440, nsp.getInt(Common.KEY_NO_SIM_INTERVAL, Common.DEFAULT_NO_SIM_INTERVAL))) * 60_000L;
        long now = System.currentTimeMillis();
        long lastNoSim = nsp.getLong("nosim_last", 0L);
        boolean doNoSim = force || (noSimAuto && (now - lastNoSim >= noSimIv));
        if (noSimAuto && !doNoSim) {
            // 未到间隔：本次不读未插卡运营商
        } else {
            for (String p : new String[]{CBN, CMCC, CTCC}) {
                // 未插卡也可能已通过接口登录（移动 Cookie / 广电 session），此时不需要营业厅 App
                if (!ops.contains(nickOf(p)) && (installed(ctx, p) || hasLogin(nsp, p))) others.add(p);
            }
            if (doNoSim) nsp.edit().putLong("nosim_last", now).apply();
        }
        if (ops.isEmpty() && installed(ctx, UNICOM)) hasUnicom = true;
        try { pruneNoSim(ctx, ops); } catch (Throwable ignored) {}

        // 联通：先用现有 Cookie 拉接口（不跳转 App）；只有当 Cookie 失效(拉不到数据)时才跳转联通重取 Cookie，成功即关
        if (hasUnicom && installed(ctx, UNICOM)) {
            boolean ok = false;
            try {
                ok = UnicomApi.sync(ctx);
            } catch (Throwable t) {
                Log.w(TAG, "unicom sync", t);
            }
            if (!ok) {
                Log.i(TAG, "unicom cookie invalid -> jump app to renew");
                try {
                    AutoCookie.refresh(ctx, true);   // 拉起联通→读→自动关闭
                } catch (Throwable t) {
                    Log.w(TAG, "unicom cookie", t);
                }
                try {
                    UnicomApi.sync(ctx);
                } catch (Throwable t) {
                }
            } else {
                Log.i(TAG, "unicom refreshed via existing cookie (no app jump)");
            }
        }

        // 其它运营商：拉起 → 等无障碍读出 → 关闭
        android.content.SharedPreferences msp = ctx.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
        for (String p : others) {
            if (p.equals(UNICOM)) continue;
            // 已有接口登录态时，不必装营业厅 App 也能拉（移动 Cookie / 广电 session）
            if (!installed(ctx, p) && !hasLogin(msp, p)) continue;
            if (CMCC.equals(p)) {
                try {
                    if (CmccWeb.sync(ctx)) { Log.i(TAG, "cmcc via web api (no app launch)"); continue; }
                } catch (Throwable t) { Log.w(TAG, "cmcc web", t); }
            }
            if (CBN.equals(p)) {
                // 广电优先走小程序接口（已登录 session 时无需拉起 App）
                try {
                    if (CbnApi.sync(ctx)) { Log.i(TAG, "cbn via api (no app launch)"); continue; }
                } catch (Throwable t) { Log.w(TAG, "cbn api", t); }
            }
            if (!installed(ctx, p)) {   // 没装 App 且接口也没拉到（上面 sync 失败）就跳过
                Log.i(TAG, "skip " + p + " (not installed, api failed)");
                continue;
            }
            boolean wasRunning = running(p);
            long before = StatsStore.raw(ctx).length();
            String[] rot = Rot.snapshot();   // 拉起营业厅会解掉旋转锁，先记下
            launch(p);
            for (int i = 0; i < 18; i++) {   // 最多约 9s
                try {
                    Thread.sleep(500);
                } catch (Throwable t) {
                }
                if (StatsStore.raw(ctx).length() > before) break;
            }
            boolean ok = StatsStore.raw(ctx).length() > before;
            Log.i(TAG, "read " + p + " ok=" + ok + " wasRunning=" + wasRunning);
            kill(p);          // 读取完成后一律关闭该运营商 App
            Rot.restore(rot); // 关闭后还原旋转锁定
        }

        try {
            StatsStore.recordFromPrefs(ctx);
        } catch (Throwable t) {
        }
    }

    /** App 包名 -> 运营商别名（用于判断它是否已在已插卡 ops 里）。 */
    static String nickOf(String pkg) {
        if (CBN.equals(pkg)) return "广电";
        if (CMCC.equals(pkg)) return "移动";
        if (CTCC.equals(pkg)) return "电信";
        if (UNICOM.equals(pkg)) return "联通";
        return "";
    }

    /**
     * 已插卡运营商的「未插卡 App」记录要清掉（避免插卡后仍重复显示一份）。
     */
    /** 该运营商是否已有接口登录态（移动 Cookie / 广电 session），有就不必装 App 也能拉。 */
    static boolean hasLogin(android.content.SharedPreferences sp, String pkg) {
        try {
            if (CMCC.equals(pkg)) {
                String ck = sp.getString(Common.KEY_CMCC_COOKIE, "");
                return ck != null && !ck.trim().isEmpty();
            }
            if (CBN.equals(pkg)) {
                String sid = sp.getString(Common.KEY_CBN_SESSION, "");
                return sid != null && !sid.trim().isEmpty();
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    static void pruneNoSim(Context ctx, Set<String> ops) {
        android.content.SharedPreferences sp = ctx.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
        String raw = sp.getString(Common.KEY_NO_SIM_APPS, "");
        if (raw == null || raw.trim().isEmpty()) return;
        StringBuilder sb = new StringBuilder();
        for (String l : raw.split("\n")) {
            if (l.trim().isEmpty()) continue;
            String[] f = l.split("\\|");
            String name = f.length > 0 ? f[0] : "";
            boolean inserted = false;
            for (String op : ops) if (!op.isEmpty() && (name.contains(op) || op.contains(name))) inserted = true;
            if (inserted) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(l);
        }
        if (!sb.toString().equals(raw)) {
            sp.edit().putString(Common.KEY_NO_SIM_APPS, sb.toString()).apply();
            Log.i(TAG, "pruneNoSim -> " + sb);
        }
    }

    /** 自动识别当前 SIM 的运营商（联通/广电/移动/电信）。优先 getprop，兜底 SubscriptionManager。 */
    static Set<String> detectOperators(Context ctx) {
        Set<String> ops = new LinkedHashSet<String>();
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"/system/bin/su", "-c",
                    "getprop gsm.sim.operator.alpha; getprop gsm.sim.operator.alpha.1;"
                    + " getprop gsm.sim.operator.numeric; getprop gsm.sim.operator.numeric.1;"
                    + " getprop gsm.operator.alpha; getprop gsm.operator.numeric"});
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String line;
            while ((line = r.readLine()) != null) {
                for (String part : line.split("[,]")) classify(part, ops);
            }
            p.waitFor();
        } catch (Throwable t) {
        }
        if (ops.isEmpty()) {
            try {
                SubscriptionManager sm = (SubscriptionManager) ctx.getSystemService(
                        Context.TELEPHONY_SUBSCRIPTION_SERVICE);
                List<SubscriptionInfo> list = sm == null ? null : sm.getActiveSubscriptionInfoList();
                if (list != null) for (SubscriptionInfo si : list) {
                    classify(String.valueOf(si.getCarrierName()) + " " + String.valueOf(si.getDisplayName())
                            + " " + si.getMccString() + si.getMncString(), ops);
                }
            } catch (Throwable t) {
            }
        }
        return ops;
    }

    private static void classify(String s, Set<String> ops) {
        if (s == null) return;
        String v = s.trim();
        if (v.isEmpty()) return;
        String u = v.toUpperCase();
        if (v.contains("联通") || u.contains("UNICOM") || u.contains("46001") || u.contains("46006")
                || u.contains("46009") || u.contains("46010")) ops.add("联通");
        else if (v.contains("广电") || u.contains("CBN") || u.contains("10099")
                || u.contains("46015")) ops.add("广电");
        else if (v.contains("移动") || u.contains("MOBILE") || u.contains("CMCC")
                || u.contains("46000") || u.contains("46002") || u.contains("46004")
                || u.contains("46007") || u.contains("46008")) ops.add("移动");
        else if (v.contains("电信") || u.contains("TELECOM") || u.contains("CTCC")
                || u.contains("46003") || u.contains("46005") || u.contains("46011")) ops.add("电信");
    }

    static boolean installed(Context c, String pkg) {
        try {
            c.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    static boolean running(String pkg) {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"/system/bin/su", "-c", "pidof " + pkg});
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String line = r.readLine();
            p.waitFor();
            return line != null && line.trim().length() > 0;
        } catch (Throwable t) {
            return false;
        }
    }

    static void launch(String pkg) {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"/system/bin/su", "-c",
                    "monkey -p " + pkg + " -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1"});
            try {
                p.waitFor(6, java.util.concurrent.TimeUnit.SECONDS);
            } catch (Throwable t) {
                try { p.destroy(); } catch (Throwable t2) {}
            }
            markSelf(pkg);
            Log.i(TAG, "launch " + pkg + " (self)");
        } catch (Throwable t) {
        }
    }

    static void kill(String pkg) {
        clearSelf(pkg);
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"/system/bin/su", "-c", "am force-stop " + pkg});
            try {
                p.waitFor(5, java.util.concurrent.TimeUnit.SECONDS);
            } catch (Throwable t) {
                try { p.destroy(); } catch (Throwable t2) {}
            }
            Log.i(TAG, "force-stop " + pkg);
        } catch (Throwable t) {
        }
    }
}
