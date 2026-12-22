package io.github.collins.balbar;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 流量/话费历史快照（App 进程私有）。每次拉取或手动刷新时记一条，
 * 供设置界面「流量统计」画趋势与区间用量。仅本机保存，不上传。
 */
final class StatsStore {

    static final String P = "balbar_stats";
    static final String K = "history";
    static final int MAX = 800;

    private StatsStore() {
    }

    static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(P, Context.MODE_PRIVATE);
    }

    // 带可选符号/千分位/流量单位的数字，如「512MB」「201.15GB」「1,234.56 元」「-5元」
    private static final java.util.regex.Pattern NUM = java.util.regex.Pattern.compile(
            "([-+\\u2212\\uFF0D])?\\s*([0-9][0-9,]*(?:\\.[0-9]+)?)\\s*(TB|GB|MB|KB|T|G|M|K)?",
            java.util.regex.Pattern.CASE_INSENSITIVE);

    /**
     * 从「201.15GB」「512MB」「12.49 元」这类字符串里抽第一个数字，失败返回 -1。
     * 带流量单位时统一换算为 GB（1024 进制，与移动 MB/1024 口径一致）；
     * 无单位时原样返回（话费元）。支持负号与千分位逗号。
     * 注意：-1 同时是失败哨兵，恰好 -1 元/-1GB 与解析失败不可区分，调用方按缺失处理。
     */
    static double num(String s) {
        if (s == null) return -1;
        java.util.regex.Matcher m = NUM.matcher(s);
        if (!m.find()) return -1;
        try {
            double v = Double.parseDouble(m.group(2).replace(",", ""));
            if (m.group(1) != null && !"+".equals(m.group(1))) v = -v;
            String unit = m.group(3);
            if (unit != null) {
                switch (Character.toUpperCase(unit.charAt(0))) {
                    case 'T': v *= 1024.0; break;
                    case 'M': v /= 1024.0; break;
                    case 'K': v /= 1024.0 * 1024.0; break;
                    default: break;   // G：已是 GB
                }
            }
            return v;
        } catch (Throwable t) {
            return -1;
        }
    }

    static double round(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    static synchronized void add(Context c, String carrier, double remain, double fee) {
        // SystemUI 进程不写统计：数据回传 App 后由 App 统一记录（否则写进 SystemUI 自己的 stats 文件，UI 读不到）
        if (Common.SYSTEMUI.equals(c.getPackageName())) return;
        if (carrier == null) return;
        // remain 为 GB（>=0 有效）；fee 为元，-1 是缺失哨兵，其余负数是真实欠费，要记录
        boolean remainOk = remain >= 0;
        boolean feeOk = fee != -1;
        if (!remainOk && !feeOk) return;
        try {
            Log.i("BalBarStats", "add " + carrier + " r=" + remain + " f=" + fee);
            JSONArray a = new JSONArray(sp(c).getString(K, "[]"));
            long now = System.currentTimeMillis();
            JSONObject o = new JSONObject();
            o.put("t", now);
            o.put("c", carrier);
            if (remainOk) o.put("r", round(remain));
            if (feeOk) o.put("f", round(fee));
            int idx = -1;
            for (int i = a.length() - 1; i >= 0; i--) {
                if (carrier.equals(a.getJSONObject(i).optString("c"))) {
                    idx = i;
                    break;
                }
            }
            if (idx >= 0) {
                JSONObject last = a.getJSONObject(idx);
                long dt = now - last.optLong("t");
                boolean sameVal = true;
                if (remainOk) sameVal = sameVal && (Math.abs(last.optDouble("r", Double.NaN) - round(remain)) < 0.001);
                if (feeOk) sameVal = sameVal && (Math.abs(last.optDouble("f", Double.NaN) - round(fee)) < 0.001);
                // 同一运营商：60 秒内、或数值没变 → 只更新那条的时间/值，不再追加（消除重复）
                if (dt < 60000L || sameVal) {
                    last.put("t", now);
                    if (remainOk) last.put("r", round(remain));
                    if (feeOk) last.put("f", round(fee));
                    a.put(idx, last);
                    sp(c).edit().putString(K, a.toString()).apply();
                    return;
                }
            }
            a.put(o);
            while (a.length() > MAX) a.remove(0);
            sp(c).edit().putString(K, a.toString()).apply();
        } catch (Throwable t) {
        }
    }

    /** 运营商名归一化成短名（中国联通→联通、中国广电→广电…），保证同一张卡只有一条序列。 */
    static String shortName(String name) {
        if (name == null) return "";
        if (name.contains("联通")) return "联通";
        if (name.contains("广电")) return "广电";
        if (name.contains("移动")) return "移动";
        if (name.contains("电信")) return "电信";
        return name;
    }

    /** 直接按「运营商 + 原始字符串」记一条（无障碍解析到就调用，自动识别运营商）。 */
    static void record(Context c, String carrier, String remainStr, String feeStr) {
        String nm = shortName(carrier);
        if (nm.isEmpty()) return;
        add(c, nm, num(remainStr), num(feeStr));
    }

    /** 读 prefs 当前的余额/流量，各记一条快照。 */
    static void recordFromPrefs(Context c) {
        try {
            SharedPreferences sp = c.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
            String car1 = sp.getString(Common.KEY_CARRIER1, "");
            String car2 = sp.getString(Common.KEY_CARRIER2, "");
            String r1 = sp.getString(Common.KEY_REMAIN1, "");
            String b1 = sp.getString(Common.KEY_BALANCE1, "");
            String r2 = sp.getString(Common.KEY_REMAIN2, "");
            String b2 = sp.getString(Common.KEY_BALANCE2, "");
            if (car1 == null || car1.isEmpty()) car1 = "卡1";
            if (car2 == null || car2.isEmpty()) car2 = "卡2";
            Log.i("BalBarStats", "snapshot c1=" + car1 + " r1=" + r1 + " b1=" + b1
                    + " c2=" + car2 + " r2=" + r2 + " b2=" + b2);
            double rr1 = num(r1), ff1 = num(b1);
            double rr2 = num(r2), ff2 = num(b2);
            if (rr1 >= 0 || ff1 != -1) add(c, shortName(car1), rr1, ff1);
            if (rr2 >= 0 || ff2 != -1) add(c, shortName(car2), rr2, ff2);
            try {
                Notify.check(c);
            } catch (Throwable ignored) {
            }
        } catch (Throwable t) {
        }
    }

    static String raw(Context c) {
        return sp(c).getString(K, "[]");
    }
}
