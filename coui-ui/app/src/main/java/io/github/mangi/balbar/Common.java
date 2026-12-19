package io.github.collins.balbar;

/** 模块与 SystemUI 之间共享的常量（余额经广播同步，无需重启 SystemUI）。 */
final class Common {

    static final String TAG = "[BalBar] ";

    /** 模块 App -> SystemUI 的余额同步广播。 */
    static final String ACTION_PUSH = "io.github.collins.balbar.PUSH";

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

    /** 移动登录手机号（短信验证登录时填的）与两个卡槽的 SIM 号码（CarrierSlots 读取）。 */
    static final String KEY_CMCC_PHONE = "cmcc_phone";
    /** 移动通知栏卡槽手动指定（旧，已被 slot1_login/slot2_login 取代）。 */
    static final String KEY_CMCC_SLOT_MANUAL = "cmcc_slot_manual";
    /** 首页「卡一 / 卡二 选择登录态」：值为 联通 / 广电 / 移动，空=按 SIM 自动识别。两者不可相同。 */
    static final String KEY_SLOT1_LOGIN = "slot1_login";
    static final String KEY_SLOT2_LOGIN = "slot2_login";
    static final String KEY_SIM_NUM1 = "sim_num1";
    static final String KEY_SIM_NUM2 = "sim_num2";

    private Common() {
    }

    /** 只留数字，去掉 +86 / 空格等，便于手机号比对。 */
    static String normPhone(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') sb.append(c);
        }
        String d = sb.toString();
        if (d.length() > 11) d = d.substring(d.length() - 11);
        return d;
    }

    /**
     * 同运营商占着、但这次 mask 里没包含的槽（登录态收窄/手动指定时），用来把旧推送清掉，恢复原文。
     */
    static int staleOtherMask(android.content.Context ctx, int mask, String carrierKeyword) {
        int stale = 0;
        try {
            android.content.SharedPreferences sp =
                    ctx.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE);
            if ((mask & 1) == 0 && sp.getBoolean(KEY_HAS_SIM1, false)
                    && sp.getString(KEY_CARRIER1, "").contains(carrierKeyword)) stale |= 1;
            if ((mask & 2) == 0 && sp.getBoolean(KEY_HAS_SIM2, false)
                    && sp.getString(KEY_CARRIER2, "").contains(carrierKeyword)) stale |= 2;
        } catch (Throwable ignored) {
        }
        return stale;
    }

    /**
     * 双卡同运营商时，用登录手机号把「该运营商占的槽位掩码」收窄到登录态对应的那一张卡。
     * 拿不到号码/对不上时保持原掩码（两张都填）。
     */
    static int narrowByPhone(android.content.Context ctx, int mask, String loginPhone) {
        try {
            if (mask == 0 || (mask & (mask - 1)) == 0) return mask;   // 最多一个槽
            String lp = normPhone(loginPhone);
            if (lp.isEmpty()) return mask;
            android.content.SharedPreferences sp =
                    ctx.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE);
            String n1 = normPhone(sp.getString(KEY_SIM_NUM1, ""));
            String n2 = normPhone(sp.getString(KEY_SIM_NUM2, ""));
            if ((mask & 1) != 0 && !n1.isEmpty() && n1.equals(lp)) return 1;
            if ((mask & 2) != 0 && !n2.isEmpty() && n2.equals(lp)) return 2;
        } catch (Throwable ignored) {
        }
        return mask;
    }
}