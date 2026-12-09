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

    private CarrierAuto() {
    }

    static void runCycle(Context ctx) {
        Set<String> ops = detectOperators(ctx);
        Log.i(TAG, "operators=" + ops);
        boolean hasUnicom = ops.contains("联通");
        Set<String> others = new LinkedHashSet<String>();
        if (ops.contains("广电")) others.add(CBN);
        if (ops.contains("移动")) others.add(CMCC);
        if (ops.contains("电信")) others.add(CTCC);

        // 除了插卡的运营商，若还装了别的营业厅（本机没插它的卡），也一并读：
        // BalbarA11y 会把这种「没插卡」的读数存进 KEY_NO_SIM_APPS，只在模块内显示，不占卡槽。
        for (String p : new String[]{CBN, CMCC, CTCC}) {
            if (installed(ctx, p)) others.add(p);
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
        for (String p : others) {
            if (p.equals(UNICOM) || !installed(ctx, p)) continue;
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

    /**
     * 已插卡运营商的「未插卡 App」记录要清掉（避免插卡后仍重复显示一份）。
     */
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
            Log.i(TAG, "launch " + pkg);
        } catch (Throwable t) {
        }
    }

    static void kill(String pkg) {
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
