package io.github.collins.balbar;

import android.content.Context;
import android.content.SharedPreferences;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.util.Log;

import java.util.List;

/**
 * 卡1 / 卡2 运营商实时识别：读 SubscriptionManager 的活动订阅，按 simSlotIndex 写
 * KEY_CARRIER1 / KEY_CARRIER2（中国联通 / 中国广电 / 中国移动 / 中国电信）。
 * 换卡、插拔卡、重启后都能自动对齐；识别不到时保留旧值，不清空。
 */
final class CarrierSlots {

    static final String TAG = "BalBarSlots";

    private CarrierSlots() {
    }

    /** 读一次并写入 prefs。返回是否有变化。 */
    static boolean sync(Context ctx) {
        try {
            String[] slotName = new String[]{"", ""};
            boolean[] hasSim = new boolean[]{false, false};

            // 1) SubscriptionManager（正常路径）
            try {
                SubscriptionManager sm = (SubscriptionManager) ctx.getSystemService(
                        Context.TELEPHONY_SUBSCRIPTION_SERVICE);
                List<SubscriptionInfo> list = sm == null ? null : sm.getActiveSubscriptionInfoList();
                if (list != null) {
                    for (SubscriptionInfo si : list) {
                        int idx = si.getSimSlotIndex();
                        if (idx < 0 || idx > 1) continue;
                        hasSim[idx] = true;
                        String raw = String.valueOf(si.getCarrierName()) + " "
                                + String.valueOf(si.getDisplayName()) + " "
                                + safe(si.getMccString()) + safe(si.getMncString());
                        String n = classify(raw);
                        if (!n.isEmpty()) slotName[idx] = n;
                    }
                }
            } catch (Throwable t) {
                Log.w(TAG, "sm sync", t);
            }

            // 2) 权限被拒 / 列表为空（读取返回空或抛 SecurityException）时，用 root getprop 兜底。
            //    gsm.sim.operator.alpha / numeric 多卡时是逗号分隔（按槽位顺序）。
            if (slotName[0].isEmpty() || slotName[1].isEmpty() || (!hasSim[0] && !hasSim[1])) {
                try {
                    String a0 = prop("gsm.sim.operator.alpha");
                    String a1 = prop("gsm.sim.operator.alpha.1");
                    String n0 = prop("gsm.sim.operator.numeric");
                    String n1 = prop("gsm.sim.operator.numeric.1");
                    String[] pa = splitSlots(a0, a1);
                    String[] pn = splitSlots(n0, n1);
                    for (int i = 0; i < 2; i++) {
                        boolean any = (pa[i] != null && !pa[i].isEmpty())
                                || (pn[i] != null && !pn[i].isEmpty());
                        if (any) hasSim[i] = true;
                        if (slotName[i].isEmpty()) {
                            String c = classify(pa[i]);
                            if (c.isEmpty()) c = classify(pn[i]);
                            if (!c.isEmpty()) slotName[i] = c;
                        }
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "prop sync", t);
                }
            }

            SharedPreferences sp = ctx.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
            String old1 = sp.getString(Common.KEY_CARRIER1, "");
            String old2 = sp.getString(Common.KEY_CARRIER2, "");
            String new1 = slotName[0].isEmpty() ? old1 : slotName[0];
            String new2 = slotName[1].isEmpty() ? old2 : slotName[1];
            boolean oldHas1 = sp.getBoolean(Common.KEY_HAS_SIM1, false);
            boolean oldHas2 = sp.getBoolean(Common.KEY_HAS_SIM2, false);
            if (new1.equals(old1) && new2.equals(old2)
                    && hasSim[0] == oldHas1 && hasSim[1] == oldHas2) return false;

            SharedPreferences.Editor ed = sp.edit();
            ed.putString(Common.KEY_CARRIER1, new1)
                    .putString(Common.KEY_CARRIER2, new2)
                    .putBoolean(Common.KEY_HAS_SIM1, hasSim[0])
                    .putBoolean(Common.KEY_HAS_SIM2, hasSim[1]);
            ed.apply();
            Log.i(TAG, "slots carrier1=" + new1 + " carrier2=" + new2
                    + " hasSim=" + hasSim[0] + "/" + hasSim[1]);
            // 换卡/插拔卡后立刻把新布局同步给 SystemUI（它不会自己跑 CarrierSlots）
            if (!Common.SYSTEMUI.equals(ctx.getPackageName())) {
                try { Common.pushConfig(ctx); } catch (Throwable ignored) {}
            }
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "sync fail", t);
            return false;
        }
    }

    /** 读一个系统属性（root）。 */
    private static String prop(String key) {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"/system/bin/su", "-c", "getprop " + key});
            java.io.BufferedReader r = new java.io.BufferedReader(
                    new java.io.InputStreamReader(p.getInputStream()));
            String line = r.readLine();
            p.waitFor();
            return line == null ? "" : line.trim();
        } catch (Throwable t) {
            return "";
        }
    }

    /** 多卡属性可能是 "A,B"（逗号分隔，按槽位）也可能是 .1 单独一份；统一成 [slot0, slot1]。 */
    private static String[] splitSlots(String v0, String v1) {
        String[] out = new String[]{"", ""};
        if (v0 != null && !v0.isEmpty()) {
            if (v0.contains(",")) {
                String[] parts = v0.split(",");
                if (parts.length > 0) out[0] = parts[0].trim();
                if (parts.length > 1) out[1] = parts[1].trim();
            } else {
                out[0] = v0.trim();
            }
        }
        if (v1 != null && !v1.isEmpty() && out[1].isEmpty()) out[1] = v1.trim();
        return out;
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }

    private static String classify(String s) {
        if (s == null) return "";
        String v = s.trim();
        if (v.isEmpty()) return "";
        String u = v.toUpperCase();
        if (v.contains("联通") || u.contains("UNICOM") || u.contains("46001")
                || u.contains("46006") || u.contains("46009") || u.contains("46010")) return "中国联通";
        if (v.contains("广电") || u.contains("CBN") || u.contains("10099")
                || u.contains("46015")) return "中国广电";
        if (v.contains("移动") || u.contains("MOBILE") || u.contains("CMCC")
                || u.contains("46000") || u.contains("46002") || u.contains("46004")
                || u.contains("46007") || u.contains("46008")) return "中国移动";
        if (v.contains("电信") || u.contains("TELECOM") || u.contains("CTCC")
                || u.contains("46003") || u.contains("46005") || u.contains("46011")) return "中国电信";
        return "";
    }
}