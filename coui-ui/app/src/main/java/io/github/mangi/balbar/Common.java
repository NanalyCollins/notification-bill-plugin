package io.github.collins.balbar;

/** 模块与 SystemUI 之间共享的常量（余额经广播同步，无需重启 SystemUI）。 */
final class Common {

    static final String TAG = "[BalBar] ";

    /** 模块 App -> SystemUI 的余额同步广播。 */
    static final String ACTION_PUSH = "io.github.collins.balbar.PUSH";
    /** SystemUI -> App 的数据回传广播（只接受 SystemUI uid）。 */
    static final String ACTION_SYNC = "io.github.collins.balbar.SYNC";
    static final String EXTRA_SYNC_JSON = "sync_json";
    /** SystemUI -> App 的续期请求（SystemUI 进程没有 su，Cookie/浏览器续期必须回 App 做）。 */
    static final String ACTION_RENEW = "io.github.collins.balbar.RENEW";
    static final String EXTRA_RENEW_KIND = "renew_kind";
    static final String RENEW_UNICOM = "unicom";
    static final String RENEW_CMCC = "cmcc";
    static final String APP = "io.github.collins.balbar";

    static final String EXTRA_BALANCE = "balance";
    /** 按卡读到的余额（卡1 / 卡2，无障碍读屏）。 */
    static final String EXTRA_BALANCE1 = "balance1";
    static final String EXTRA_BALANCE2 = "balance2";
    /** 手填剩余流量（两卡共用，优先级高于按套餐计算）。 */
    static final String EXTRA_REMAIN = "remain";
    /** 按卡读到的剩余流量（卡1 / 卡2，来自无障碍读屏，优先级最高）。 */
    static final String EXTRA_REMAIN1 = "remain1";
    static final String EXTRA_REMAIN2 = "remain2";
    /** 手机管家里的套餐总量（卡 1 / 卡 2，如 300GB / 150GB）。 */
    static final String EXTRA_PLAN1 = "plan1";
    static final String EXTRA_PLAN2 = "plan2";
    /** 手机管家是否为主卡/副卡开启「月度流量套餐」（monthlimitopen==1）。 */
    static final String EXTRA_SHOW1 = "show1";
    static final String EXTRA_SHOW2 = "show2";

    static final String EXTRA_PREFIX = "prefix";
    static final String EXTRA_SUFFIX = "suffix";
    static final String EXTRA_ENABLED = "enabled";

    static final String PREFS = "balbar";
    static final String KEY_BALANCE = "balance";
    static final String KEY_BALANCE1 = "balance1";
    static final String KEY_BALANCE2 = "balance2";
    static final String KEY_REMAIN = "remain";
    static final String KEY_REMAIN1 = "remain1";
    static final String KEY_REMAIN2 = "remain2";
    static final String KEY_BALANCE1_SET = "balance1_set";
    static final String KEY_BALANCE2_SET = "balance2_set";
    static final String KEY_REMAIN1_SET = "remain1_set";
    static final String KEY_REMAIN2_SET = "remain2_set";
    /** 卡1/卡2 是否插着对应运营商的卡（1=占着这个槽位）。没插卡时接口数据只进本模块，不推通知栏。 */
    static final String KEY_HAS_SIM1 = "has_sim1";
    static final String KEY_HAS_SIM2 = "has_sim2";
    /** 卡1/卡2 自动识别到的运营商名（中国联通 / 中国广电 …）。 */
    static final String KEY_CARRIER1 = "carrier1";
    static final String KEY_CARRIER2 = "carrier2";
    static final String KEY_PLAN1 = "plan1";
    static final String KEY_PLAN2 = "plan2";
    static final String KEY_SHOW1 = "show1";
    static final String KEY_SHOW2 = "show2";
    static final String KEY_PREFIX = "prefix";
    static final String KEY_SUFFIX = "suffix";
    static final String KEY_ENABLED = "enabled";
    /** 自动刷新总开关（关闭后不再定时拉起运营商/拉接口，仅手动刷新）。 */
    static final String KEY_AUTO_ON = "auto_on";
    /** 打开 App 时是否自动获取信息（默认开）。 */
    static final String KEY_AUTO_ON_OPEN = "auto_on_open";

    static final String SYSTEMUI = "com.android.systemui";

    static final String DEFAULT_PREFIX = "话费 ";
    static final String DEFAULT_SUFFIX = "元";
    /** 流量那一行的自定义前后缀（默认「本月剩余：」+「」）。 */
    static final String KEY_FLOW_PREFIX = "flow_prefix";
    static final String KEY_FLOW_SUFFIX = "flow_suffix";
    static final String EXTRA_FLOW_PREFIX = "flow_prefix";
    static final String EXTRA_FLOW_SUFFIX = "flow_suffix";
    static final String DEFAULT_FLOW_PREFIX = "本月剩余：";
    static final String DEFAULT_FLOW_SUFFIX = "";

    // ---- 接口同步（SystemUI 侧直接联网拉取，SystemUI 自带 INTERNET 权限）
    static final String KEY_API_ON = "api_on";
    static final String KEY_API_COOKIE = "api_cookie";
    static final String KEY_API_APPID = "api_appid";
    static final String KEY_API_LAST = "api_last";
    static final String KEY_API_MSG = "api_msg";
    /** 最近一次联通接口/ Cookie 是否成功（用于概览显示 Cookie 状态）。 */
    static final String KEY_API_OK = "api_ok";
    /** 联通余量详情（queryOcsPackageFlowLeft）：已用流量 / 总量 / 已用百分比 / 套餐名 / 明细文本。 */
    static final String KEY_USED_FLOW = "used_flow";
    static final String KEY_TOTAL_FLOW = "total_flow";
    static final String KEY_FLOW_PCT = "flow_pct";
    static final String KEY_PKG_NAME = "pkg_name";
    static final String KEY_FLOW_DETAIL = "flow_detail";
    /** 联通其它信息：剩余语音/短信/积分/云盘/云智手机（来自接口明文）。 */
    static final String KEY_VOICE_REMAIN = "voice_remain";
    static final String KEY_SMS_REMAIN = "sms_remain";
    static final String KEY_POINT = "point";
    static final String KEY_CLOUD_DISK = "cloud_disk";
    static final String KEY_CLOUD_MACHINE = "cloud_machine";
    /** 逐包明细（每行：套餐名|已用/总量|百分比）与联通星级。 */
    static final String KEY_FLOW_PKGS = "flow_pkgs";
    static final String KEY_STAR = "star";
    /** 桌面小组件显示字段（逗号分隔：fee,remain,used,total,pkg,voice,point,star）。 */
    static final String KEY_WIDGET_FIELDS = "widget_fields";
    static final String DEFAULT_WIDGET_FIELDS = "fee,remain,used,total,pkg,voice,point,star";
    /** 小组件是否显示卡1/卡2（其它运营商）。 */
    static final String KEY_WIDGET_CARD1 = "widget_card1";
    static final String KEY_WIDGET_CARD2 = "widget_card2";
    static final String EXTRA_API_COOKIE = "api_cookie";
    static final String EXTRA_API_ON = "api_on";
    static final String EXTRA_API_APPID = "api_appid";
    /** 自动刷新间隔（分钟），App 与 SystemUI 两边共用这个键，默认 30。 */
    static final String KEY_API_INTERVAL = "api_interval";
    /** 双卡分开刷新频率（分钟）：卡1（联通接口）/ 卡2（其它运营商）。 */
    static final String KEY_API_INTERVAL1 = "api_interval1";
    static final String KEY_API_INTERVAL2 = "api_interval2";
    static final String EXTRA_API_INTERVAL = "api_interval";
    /** 分卡间隔：卡1（联通）与卡2（其它运营商）分开推给 SystemUI，避免共用一个 extra 互相覆盖。 */
    static final String EXTRA_API_INTERVAL1 = "api_interval1";
    static final String EXTRA_API_INTERVAL2 = "api_interval2";
    /** 自动刷新开关推给 SystemUI（SystemUI 有自己的 prefs，不推就永远默认开）。 */
    static final String EXTRA_AUTO_ON = "auto_on";
    static final int DEFAULT_API_INTERVAL = 30;

    /** 广电小程序接口登录态：sessionId 与手机号（短信验证登录获得）。 */
    static final String KEY_CBN_SESSION = "cbn_session";
    static final String KEY_CBN_PHONE = "cbn_phone";
    static final String KEY_CBN_MSG = "cbn_msg";
    static final String EXTRA_CBN_SESSION = "cbn_session";
    static final String KEY_CBN_LAST = "cbn_last";
    static final String KEY_CBN_OK = "cbn_ok";
    static final String KEY_CBN_USED = "cbn_used";
    static final String KEY_CBN_TOTAL = "cbn_total";
    static final String KEY_CBN_PCT = "cbn_pct";
    static final String KEY_CBN_VOICE = "cbn_voice";
    static final String KEY_CBN_PACK = "cbn_pack";
    static final String KEY_CBN_PKGS = "cbn_pkgs";
    /** 移动网页端（wx.10086.cn）：cookie/余量/状态。 */
    static final String KEY_CMCC_COOKIE = "cmcc_cookie";
    static final String KEY_CMCC_REMAIN = "cmcc_remain";
    static final String KEY_CMCC_BALANCE = "cmcc_balance";
    static final String KEY_CMCC_LAST = "cmcc_last";
    static final String KEY_CMCC_OK = "cmcc_ok";
    /** 移动富信息（对齐联通）：套餐名 / 已用 / 总量 / 百分比 / 语音 / 逐包明细。 */
    static final String KEY_CMCC_PACK = "cmcc_pack";
    static final String KEY_CMCC_USED = "cmcc_used";
    static final String KEY_CMCC_TOTAL = "cmcc_total";
    static final String KEY_CMCC_PCT = "cmcc_pct";
    static final String KEY_CMCC_VOICE = "cmcc_voice";
    /** 移动话费（fareBalance）：可用余额 / 欠费 / 本月实时话费。 */
    static final String KEY_CMCC_FEE = "cmcc_fee";
    static final String KEY_CMCC_OWE = "cmcc_owe";
    static final String KEY_CMCC_REALFEE = "cmcc_realfee";
    static final String KEY_CMCC_PKGS = "cmcc_pkgs";
    static final String EXTRA_CMCC_COOKIE = "cmcc_cookie";
    /** 物理 SIM 布局推给 SystemUI：slotsOf* 的自动识别要用，SystemUI 自己的 prefs 里没有这些键。 */
    static final String EXTRA_HAS_SIM1 = "has_sim1";
    static final String EXTRA_HAS_SIM2 = "has_sim2";
    static final String EXTRA_CARRIER1 = "carrier1";
    static final String EXTRA_CARRIER2 = "carrier2";

    /** 首页「卡一 / 卡二 选择登录态」：值为 联通 / 广电 / 移动，空=按 SIM 自动识别。两者不可相同。 */
    static final String KEY_SLOT1_LOGIN = "slot1_login";
    static final String KEY_SLOT2_LOGIN = "slot2_login";
    /** 选卡映射推给 SystemUI（SystemUI 进程有自己的 prefs，不推就还是按物理 SIM 识别）。 */
    static final String EXTRA_SLOT1_LOGIN = "slot1_login";
    static final String EXTRA_SLOT2_LOGIN = "slot2_login";

    /** SystemUI -> App 回传的数据键（不含 cookie/session/配置/物理运营商）。 */
    static final String[] DATA_KEYS = {
            "balance1", "balance2", "remain1", "remain2",
            "api_last", "api_msg", "api_ok",
            "used_flow", "total_flow", "flow_pct", "pkg_name", "flow_detail", "flow_pkgs",
            "voice_remain", "sms_remain", "point", "cloud_disk", "cloud_machine", "star",
            "cbn_last", "cbn_ok", "cbn_msg", "cbn_used", "cbn_total", "cbn_pct", "cbn_voice", "cbn_pack", "cbn_pkgs",
            "cmcc_last", "cmcc_ok", "cmcc_remain", "cmcc_balance", "cmcc_fee", "cmcc_owe",
            "cmcc_realfee", "cmcc_pack", "cmcc_used", "cmcc_total", "cmcc_pct", "cmcc_voice", "cmcc_pkgs",
    };

    private Common() {
    }

    // ---- prefs 类型安全读写 ----
    // DATA_KEYS 的规范类型：api_ok/cbn_ok/cmcc_ok 是 Boolean，其余（含 *_last
    // 时间戳、余额、流量）全是 String。旧版 JSON 合并把 Number 一律 putLong、
    // JSONObject.NULL 写成字符串 "null"，之后 getString/getBoolean 抛
    // ClassCastException 被各处 catch-ignored 吞掉，表现为同步无声失效；
    // 且漂移值经 getAll 再进 JSON 会在两端互相传染。下面这组助手负责：
    // 写入时按规范类型落盘（顺带治愈已漂移的值），读取时容忍任意旧类型。

    /** DATA_KEYS 里规范类型为 Boolean 的键。 */
    static boolean isBoolDataKey(String k) {
        return KEY_API_OK.equals(k) || KEY_CBN_OK.equals(k) || KEY_CMCC_OK.equals(k);
    }

    /** 旧版把 JSONObject.NULL 写成的字符串 "null"，在数据键上视为无值。 */
    private static boolean isNullString(Object v) {
        return v instanceof String && "null".equals(((String) v).trim());
    }

    /** Number 转规范字符串：整数不带小数点，小数不截断、不丢精度（不用 Float）。 */
    private static String numberString(Number n) {
        if (n instanceof Double || n instanceof Float) {
            double d = n.doubleValue();
            if (Double.isNaN(d) || Double.isInfinite(d)) return String.valueOf(d);
            return java.math.BigDecimal.valueOf(d).stripTrailingZeros().toPlainString();
        }
        return String.valueOf(n.longValue());
    }

    /**
     * 把一个 JSON 数据值按 DATA_KEYS 规范类型写入 prefs，返回规范化后的值
     * （String/Boolean；无值返回 null 且已 remove 该键，清除旧漂移残留）。
     */
    static Object putDataValue(android.content.SharedPreferences.Editor ed, String k, Object v) {
        if (v == null || v == org.json.JSONObject.NULL || isNullString(v)) {
            ed.remove(k);
            return null;
        }
        if (isBoolDataKey(k)) {
            Boolean b = toBoolean(v);
            if (b == null) {
                ed.remove(k);
                return null;
            }
            ed.putBoolean(k, b);
            return b;
        }
        String s = v instanceof Number ? numberString((Number) v) : String.valueOf(v);
        ed.putString(k, s);
        return s;
    }

    private static Boolean toBoolean(Object v) {
        if (v instanceof Boolean) return (Boolean) v;
        if (v instanceof Number) return ((Number) v).doubleValue() != 0;
        if (v instanceof String) {
            String s = ((String) v).trim();
            if ("true".equalsIgnoreCase(s) || "1".equals(s)) return Boolean.TRUE;
            if ("false".equalsIgnoreCase(s) || "0".equals(s)) return Boolean.FALSE;
        }
        return null;
    }

    /** 容错读 String：旧 Long/Float/Boolean 转字符串；数据键的 "null" 视为无值。 */
    static String prefString(android.content.SharedPreferences sp, String k, String def) {
        Object v = sp.getAll().get(k);
        if (v == null) return def;
        if (v instanceof String) {
            return isNullString(v) && isDataKey(k) ? def : (String) v;
        }
        if (v instanceof Number) return numberString((Number) v);
        return String.valueOf(v);
    }

    /** 容错读 Boolean：旧 String "true"/"false"、Number 非零都认；"null" 用默认值。 */
    static boolean prefBoolean(android.content.SharedPreferences sp, String k, boolean def) {
        Object v = sp.getAll().get(k);
        if (v == null || isNullString(v)) return def;
        Boolean b = toBoolean(v);
        return b == null ? def : b;
    }

    /** 容错读 Int：旧 Long 截断到 Int、数字字符串解析；解析不了用默认值。 */
    static int prefInt(android.content.SharedPreferences sp, String k, int def) {
        Object v = sp.getAll().get(k);
        if (v instanceof Number) return ((Number) v).intValue();
        if (v instanceof String && !isNullString(v)) {
            try {
                return Integer.parseInt(((String) v).trim());
            } catch (Throwable ignored) {
            }
        }
        return def;
    }

    /** 容错读 Long（时间戳）：规范是数字字符串，旧 Long/Double 也认。 */
    static long prefLong(android.content.SharedPreferences sp, String k, long def) {
        Object v = sp.getAll().get(k);
        if (v instanceof Number) return ((Number) v).longValue();
        if (v instanceof String && !isNullString(v)) {
            try {
                return Long.parseLong(((String) v).trim());
            } catch (Throwable ignored) {
            }
        }
        return def;
    }

    private static boolean isDataKey(String k) {
        for (String d : DATA_KEYS) if (d.equals(k)) return true;
        return false;
    }

    /**
     * 组装 DATA_KEYS 的同步 JSON：发送前先按规范类型规范化，
     * 已漂移的 Long/"null" 在源头治愈，不再传染给对端。
     */
    private static org.json.JSONObject dataJson(android.content.SharedPreferences sp)
            throws org.json.JSONException {
        org.json.JSONObject o = new org.json.JSONObject();
        java.util.Map<String, ?> all = sp.getAll();
        for (String k : DATA_KEYS) {
            if (!all.containsKey(k)) continue;
            Object v = all.get(k);
            if (v == null || isNullString(v)) continue;
            if (isBoolDataKey(k)) {
                Boolean b = toBoolean(v);
                if (b != null) o.put(k, b.booleanValue());
            } else if (v instanceof Number) {
                o.put(k, numberString((Number) v));
            } else {
                o.put(k, String.valueOf(v));
            }
        }
        return o;
    }

    /** App -> SystemUI：全量配置（启动、改设置、改选卡、改间隔都调它）。 */
    static void pushConfig(android.content.Context ctx) {
        try {
            android.content.SharedPreferences sp =
                    ctx.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE);
            android.content.Intent i = new android.content.Intent(ACTION_PUSH).setPackage(SYSTEMUI);
            i.putExtra(EXTRA_AUTO_ON, prefBoolean(sp, KEY_AUTO_ON, true));
            i.putExtra(EXTRA_SLOT1_LOGIN, prefString(sp, KEY_SLOT1_LOGIN, ""));
            i.putExtra(EXTRA_SLOT2_LOGIN, prefString(sp, KEY_SLOT2_LOGIN, ""));
            i.putExtra(EXTRA_API_INTERVAL1, prefInt(sp, KEY_API_INTERVAL1,
                    prefInt(sp, KEY_API_INTERVAL, DEFAULT_API_INTERVAL)));
            i.putExtra(EXTRA_API_INTERVAL2, prefInt(sp, KEY_API_INTERVAL2,
                    prefInt(sp, KEY_API_INTERVAL, DEFAULT_API_INTERVAL)));
            i.putExtra(EXTRA_ENABLED, prefBoolean(sp, KEY_ENABLED, true));
            i.putExtra(EXTRA_PREFIX, prefString(sp, KEY_PREFIX, DEFAULT_PREFIX));
            i.putExtra(EXTRA_SUFFIX, prefString(sp, KEY_SUFFIX, DEFAULT_SUFFIX));
            i.putExtra(EXTRA_FLOW_PREFIX, prefString(sp, KEY_FLOW_PREFIX, DEFAULT_FLOW_PREFIX));
            i.putExtra(EXTRA_FLOW_SUFFIX, prefString(sp, KEY_FLOW_SUFFIX, DEFAULT_FLOW_SUFFIX));
            i.putExtra(EXTRA_SHOW1, prefBoolean(sp, KEY_SHOW1, true));
            i.putExtra(EXTRA_SHOW2, prefBoolean(sp, KEY_SHOW2, true));
            // SIM 布局：SystemUI 侧的 slotsOfUnicom/Cmcc/Cbn 自动识别读的是它自己的 prefs，不推就永远是旧值
            i.putExtra(EXTRA_HAS_SIM1, prefBoolean(sp, KEY_HAS_SIM1, false));
            i.putExtra(EXTRA_HAS_SIM2, prefBoolean(sp, KEY_HAS_SIM2, false));
            i.putExtra(EXTRA_CARRIER1, prefString(sp, KEY_CARRIER1, ""));
            i.putExtra(EXTRA_CARRIER2, prefString(sp, KEY_CARRIER2, ""));
            // 三家登录态一并带全：SystemUI 侧 prefs 丢过/首装没收到单推广播时，每次全量配置都能自愈
            i.putExtra(EXTRA_API_COOKIE, prefString(sp, KEY_API_COOKIE, ""));
            i.putExtra(EXTRA_API_ON, prefBoolean(sp, KEY_API_ON, true));
            i.putExtra(EXTRA_API_APPID, prefString(sp, KEY_API_APPID, ""));
            i.putExtra(EXTRA_CMCC_COOKIE, prefString(sp, KEY_CMCC_COOKIE, ""));
            i.putExtra(EXTRA_CBN_SESSION, prefString(sp, KEY_CBN_SESSION, ""));
            ctx.sendBroadcast(i);
        } catch (Throwable ignored) {
        }
    }

    /** SystemUI -> App 的 provider 通道（主通道；广播只作降级）。 */
    static final String SYNC_AUTHORITY = "io.github.collins.balbar.sync";

    /** 发给 SystemUI：在 SystemUI 进程内直接本地应用（避免自己给自己发非 protected 广播触发 am_wtf），否则广播。 */
    static void sendToSystemUi(android.content.Context ctx, android.content.Intent i) {
        if (SYSTEMUI.equals(ctx.getPackageName())) {
            Bar.applyLocal(i);
        } else {
            ctx.sendBroadcast(i);
        }
    }

    /** SystemUI -> App：请求续期（只在 SystemUI 进程调用；App 进程有 su 才能读浏览器/联通库）。 */
    static void requestRenew(android.content.Context ctx, String kind) {
        if (!SYSTEMUI.equals(ctx.getPackageName())) return;
        try {
            android.os.Bundle b = new android.os.Bundle();
            b.putString(EXTRA_RENEW_KIND, kind);
            ctx.getContentResolver().call(
                    android.net.Uri.parse("content://" + SYNC_AUTHORITY),
                    "renew", null, b);
            return;
        } catch (Throwable ignored) {
        }
        try {
            android.content.Intent i = new android.content.Intent(ACTION_RENEW).setPackage(APP);
            i.putExtra(EXTRA_RENEW_KIND, kind);
            ctx.sendBroadcast(i);
        } catch (Throwable ignored) {
        }
    }

    /** App -> SystemUI：把 App 侧同步到的最新数据（含时间戳）推给 SystemUI，避免两侧分叉。 */
    static void pushDataToSystemUi(android.content.Context ctx) {
        if (SYSTEMUI.equals(ctx.getPackageName())) return;
        try {
            android.content.SharedPreferences sp =
                    ctx.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE);
            org.json.JSONObject o = dataJson(sp);
            android.content.Intent i = new android.content.Intent(ACTION_PUSH).setPackage(SYSTEMUI);
            i.putExtra(EXTRA_SYNC_JSON, o.toString());
            ctx.sendBroadcast(i);
        } catch (Throwable ignored) {
        }
    }

    /** SystemUI -> App：把刚同步到的数据回传（只在 SystemUI 进程调用）。 */
    static void pushDataToApp(android.content.Context ctx) {
        if (!SYSTEMUI.equals(ctx.getPackageName())) return;
        String json = null;
        try {
            android.content.SharedPreferences sp =
                    ctx.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE);
            org.json.JSONObject o = dataJson(sp);
            json = o.toString();
        } catch (Throwable ignored) {
        }
        if (json == null) return;
        try {
            android.os.Bundle b = new android.os.Bundle();
            b.putString(EXTRA_SYNC_JSON, json);
            ctx.getContentResolver().call(
                    android.net.Uri.parse("content://" + SYNC_AUTHORITY),
                    "pushData", null, b);
            return;
        } catch (Throwable ignored) {
        }
        try {
            android.content.Intent i = new android.content.Intent(ACTION_SYNC).setPackage(APP);
            i.putExtra(EXTRA_SYNC_JSON, json);
            ctx.sendBroadcast(i);
        } catch (Throwable ignored) {
        }
    }

    /**
     * 同运营商占着、但这次 mask 里没包含的槽（登录态收窄/手动指定时），用来把旧推送清掉，恢复原文。
     */
    static int staleOtherMask(android.content.Context ctx, int mask, String carrierKeyword) {
        int stale = 0;
        try {
            android.content.SharedPreferences sp =
                    ctx.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE);
            if ((mask & 1) == 0 && prefBoolean(sp, KEY_HAS_SIM1, false)
                    && prefString(sp, KEY_CARRIER1, "").contains(carrierKeyword)) stale |= 1;
            if ((mask & 2) == 0 && prefBoolean(sp, KEY_HAS_SIM2, false)
                    && prefString(sp, KEY_CARRIER2, "").contains(carrierKeyword)) stale |= 2;
        } catch (Throwable ignored) {
        }
        return stale;
    }
}