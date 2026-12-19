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
            SubscriptionManager sm = (SubscriptionManager) ctx.getSystemService(
                    Context.TELEPHONY_SUBSCRIPTION_SERVICE);
            if (sm == null) return false;
            List<SubscriptionInfo> list;
            try {
                list = sm.getActiveSubscriptionInfoList();
            } catch (Throwable t) {
                return false;
            }
            if (list == null || list.isEmpty()) return false;

            String[] slotName = new String[]{"", ""};
            boolean[] hasSim = new boolean[]{false, false};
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

            SharedPreferences sp = ctx.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
            String old1 = sp.getString(Common.KEY_CARRIER1, "");
            String old2 = sp.getString(Common.KEY_CARRIER2, "");
            String new1 = slotName[0].isEmpty() ? old1 : slotName[0];
            String new2 = slotName[1].isEmpty() ? old2 : slotName[1];
            boolean oldHas1 = sp.getBoolean(Common.KEY_HAS_SIM1, false);
            boolean oldHas2 = sp.getBoolean(Common.KEY_HAS_SIM2, false);
            if (new1.equals(old1) && new2.equals(old2)
                    && hasSim[0] == oldHas1 && hasSim[1] == oldHas2) return false;

            sp.edit()
                    .putString(Common.KEY_CARRIER1, new1)
                    .putString(Common.KEY_CARRIER2, new2)
                    .putBoolean(Common.KEY_HAS_SIM1, hasSim[0])
                    .putBoolean(Common.KEY_HAS_SIM2, hasSim[1])
                    .apply();
            Log.i(TAG, "slots carrier1=" + new1 + " carrier2=" + new2
                    + " hasSim=" + hasSim[0] + "/" + hasSim[1]);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "sync fail", t);
            return false;
        }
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