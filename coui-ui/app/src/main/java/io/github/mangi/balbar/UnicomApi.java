package io.github.collins.balbar;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.GZIPInputStream;

/**
 * 模块 App 侧（不依赖 Xposed 注入）：用保存的联通登录 Cookie 直接请求
 * queryUserInfoSeven，解析话费/流量，走 PUSH 广播交给 SystemUI 的 balbar 面板。
 *
 * prefs 键：api_on(boolean) / api_cookie / api_appid / api_last / api_msg
 */
final class UnicomApi {

    static final String TAG = "BalBarApi";
    static final String K_ON = "api_on";
    static final String K_COOKIE = "api_cookie";
    static final String K_APPID = "api_appid";
    static final String K_LAST = "api_last";
    static final String K_MSG = "api_msg";
    private static final String API =
            "https://m.client.10010.com/mobileserviceimportant/home/queryUserInfoSeven";
    /** 余量查询：给「已用流量 / 总量 / 每包百分比 / 套餐名」。带 Cookie + 手机号即可（实测无需加密头）。 */
    private static final String API_DETAIL =
            "https://m.client.10010.com/servicequerybusiness/operationservice/queryOcsPackageFlowLeftContentRevisedInJune";
    private static final long PERIOD_MS = 30 * 60 * 1000L;

    private static Handler sHandler;
    private static boolean sRunning;
    private static Runnable sTick;
    /** 最近一次 sync 是否因登录态失效（响应收到但解析不到数据）失败；网络异常不算。 */
    private static volatile boolean sAuthFail;
    /** single-flight：在飞时重复触发直接跳过，避免并发 sync 互相覆盖 prefs / 重置 sAuthFail。 */
    private static final AtomicBoolean sInFlight = new AtomicBoolean(false);
    /** 响应体硬上限（gzip 解压后计），防异常/被劫持响应把 SystemUI 内存打满。 */
    private static final int MAX_RESP = 2 * 1024 * 1024;

    private UnicomApi() {
    }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
    }

    /** 前台服务里调用：立即拉一次，然后按 prefs 里的间隔（分钟）周期拉取。 */
    static void schedule(final Context ctx) {
        if (sRunning) return;
        sRunning = true;
        if (sHandler == null) sHandler = new Handler(Looper.getMainLooper());
        final Runnable tick = new Runnable() {
            @Override
            public void run() {
                boolean auto = true;
                try {
                    auto = prefs(ctx).getBoolean(Common.KEY_AUTO_ON, true);
                } catch (Throwable t) {
                }
                if (!auto) {
                    sHandler.postDelayed(this, intervalMs(ctx));
                    return;
                }
                if (Common.SYSTEMUI.equals(ctx.getPackageName())) {
                    // SystemUI 侧：拉接口；Cookie 失效时请 App 进程续期（SystemUI 没有 su）
                    final Runnable self = this;
                    new Thread(new Runnable() {
                        @Override public void run() {
                            int st = 0;
                            try { st = syncStatus(ctx); } catch (Throwable ignored) {}
                            long delay = intervalMs(ctx);
                            if (st < 0) {
                                // 已有 sync 在飞（手动刷新等）：不算失败、不请求续期，1 分钟后再看
                                delay = Math.min(delay, 60 * 1000L);
                            } else if (st == 0) {
                                // 连续失败指数退避（5→10→20→30 分钟封顶，对齐移动 CmccWeb），
                                // 避免 Cookie 失效时每 5 分钟反复拉起联通 App 续期。
                                // 失败计数持久化：SystemUI 重启后退避不归零。
                                int fail = 1;
                                try {
                                    SharedPreferences spf = prefs(ctx);
                                    fail = spf.getInt("unicom_fail_n", 0) + 1;
                                    spf.edit().putInt("unicom_fail_n", fail).apply();
                                } catch (Throwable ignored) {}
                                long backoff = 5L * 60 * 1000L * (1L << Math.min(fail - 1, 3));
                                backoff = Math.min(backoff, 30L * 60 * 1000L);
                                delay = Math.min(delay, backoff);
                                // 只有登录态失效才请求续期；网络超时等不拉起联通 App。
                                // 续期另加最小间隔（同退避时长），防多入口短时反复拉起。
                                if (sAuthFail) {
                                    try {
                                        SharedPreferences spf = prefs(ctx);
                                        long lastRenew = spf.getLong("unicom_renew_last", 0L);
                                        if (System.currentTimeMillis() - lastRenew >= backoff) {
                                            spf.edit().putLong("unicom_renew_last",
                                                    System.currentTimeMillis()).apply();
                                            Common.requestRenew(ctx, Common.RENEW_UNICOM);
                                        }
                                    } catch (Throwable ignored) {}
                                }
                            } else {
                                try { prefs(ctx).edit().putInt("unicom_fail_n", 0).apply(); }
                                catch (Throwable ignored) {}
                            }
                            if (sTick == self) sHandler.postDelayed(self, delay);
                        }
                    }, "balbar-api-tick").start();
                } else {
                    syncAsync(ctx, false);
                    sHandler.postDelayed(this, intervalMs(ctx));
                }
            }
        };
        sTick = tick;
        // 首 tick 只等几秒：重启/首次后别等满一个间隔才同步（三家错开，联通 3 秒）。
        // 后续仍走 tick 内的 interval/退避排程，不受影响。
        sHandler.postDelayed(tick, 3000L);
    }

    /** 间隔改变后重新排程。 */
    static void restart(final Context ctx) {
        try {
            if (sHandler != null) sHandler.removeCallbacksAndMessages(null);
        } catch (Throwable ignored) {
        }
        sRunning = false;
        schedule(ctx);
    }

    /** 自动刷新间隔（分钟），从 prefs 读，限制 1..1440。 */
    static long intervalMs(Context ctx) {
        int m = Common.DEFAULT_API_INTERVAL;
        try {
            m = prefs(ctx).getInt(Common.KEY_API_INTERVAL1,
                    prefs(ctx).getInt(Common.KEY_API_INTERVAL, Common.DEFAULT_API_INTERVAL));
        } catch (Throwable ignored) {
        }
        if (m < 1) m = 1;
        if (m > 1440) m = 1440;
        return m * 60L * 1000L;
    }

    static void syncAsync(final Context ctx, final boolean toastMsg) {
        final Context app = ctx.getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    sync(app);
                } catch (Throwable t) {
                    setMsg(app, "接口失败：" + t);
                    Log.w(TAG, "sync failed", t);
                }
            }
        }, "balbar-api").start();
    }

    /** 同步拉取。成功返回 true；已有 sync 在飞时直接跳过并返回 false。 */
    static boolean sync(Context ctx) {
        return syncStatus(ctx) == 1;
    }

    /**
     * single-flight 入口：1=成功，0=失败，-1=已有 sync 在飞被跳过。
     * 区分跳过与失败，避免调用方把跳过误判为登录态失效而去续期/拉起 App。
     * sync 内部只调 syncDetail、不递归调 sync，续期在 sync 返回后由调用方触发，不会自锁。
     */
    static int syncStatus(Context ctx) {
        if (!sInFlight.compareAndSet(false, true)) {
            Log.i(TAG, "sync already in flight, skip");
            return -1;
        }
        try {
            return syncInternal(ctx) ? 1 : 0;
        } finally {
            sInFlight.set(false);
        }
    }

    private static boolean syncInternal(Context ctx) {
        sAuthFail = false;
        SharedPreferences sp = prefs(ctx);
        if (!sp.getBoolean(K_ON, false)) {
            Log.i(TAG, "api off");
            return false;
        }
        String cookie = sp.getString(K_COOKIE, "");
        if (cookie == null || cookie.isEmpty()) {
            setMsg(ctx, "未配置 Cookie");
            return false;
        }
        String appId = sp.getString(K_APPID, "");
        if (appId == null || appId.isEmpty()) {
            appId = match(cookie, "d_deviceCode=([0-9a-fA-F]+)");
        }
        if (appId == null || appId.isEmpty()) appId = "9a6095d7a0c1431aa968c9443e17d71b";

        // 把登录态/配置推给 SystemUI：SystemUI 常驻不被冻结，由它在后台独立定时拉联通接口
        // 注意：只在配置真正变化时推送，否则 SystemUI 每次 sync 成功都会再广播回来 → 自激死循环
        // SystemUI 进程自己不推（否则 SystemUI 发非 protected 广播会被 AM 打 wtf）
        if (!Common.SYSTEMUI.equals(ctx.getPackageName())) try {
            int iv = sp.getInt(Common.KEY_API_INTERVAL1,
                    sp.getInt(Common.KEY_API_INTERVAL, Common.DEFAULT_API_INTERVAL));
            String sig = cookie.hashCode() + "|" + appId + "|" + iv;
            if (!sig.equals(sp.getString("pushed_sig", ""))) {
                Intent cfg = new Intent(Common.ACTION_PUSH).setPackage(Common.SYSTEMUI);
                cfg.putExtra(Common.EXTRA_API_COOKIE, cookie);
                cfg.putExtra(Common.EXTRA_API_ON, true);
                cfg.putExtra(Common.EXTRA_API_APPID, appId);
                cfg.putExtra(Common.EXTRA_API_INTERVAL1, iv);
                ctx.sendBroadcast(cfg);
                sp.edit().putString("pushed_sig", sig).apply();
                Log.i(TAG, "pushed api config to SystemUI interval=" + iv + "min");
            }
        } catch (Throwable t) {
            Log.w(TAG, "push config failed", t);
        }

        try {
            String body = "{\"appId\":\"" + appId + "\",\"appVersion\":\"android@13.0201\"}";
            HttpURLConnection c = (HttpURLConnection) new URL(API).openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(15000);
            c.setReadTimeout(20000);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("Origin", "https://img.client.10010.com");
            c.setRequestProperty("Referer", "https://img.client.10010.com/");
            c.setRequestProperty("X-Requested-With", "com.sinovatech.unicom.ui");
            c.setRequestProperty("Accept", "application/json, text/plain, */*");
            c.setRequestProperty("Cookie", cookie);
            c.setRequestProperty("User-Agent",
                    "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36 (KHTML, like Gecko) "
                    + "Version/4.0 Chrome/140.0.7339.25 Mobile Safari/537.36; "
                    + "unicom{version:android@13.0201,desmobile:0}");
            int code;
            String resp;
            try {
                OutputStream os = c.getOutputStream();
                os.write(body.getBytes("UTF-8"));
                os.close();
                code = c.getResponseCode();
                InputStream in = (code >= 200 && code < 300) ? c.getInputStream() : c.getErrorStream();
                String enc = c.getContentEncoding();
                if (in != null && enc != null && enc.toLowerCase().contains("gzip")) {
                    in = new GZIPInputStream(in);
                }
                resp = readAll(in);
            } finally {
                c.disconnect();
            }
            if (resp == null) {
                setMsg(ctx, "HTTP " + code + " 空响应");
                return false;
            }
            String fee = item(resp, "fee", "number");
            String flowNum = item(resp, "flow", "number");
            String flowUnit = item(resp, "flow", "unit");
            String flow = flowNum == null ? null : flowNum + (flowUnit == null ? "" : flowUnit);
            if (fee == null && flow == null) {
                sAuthFail = true;   // 收到响应但解析不到数据：多半是 Cookie 失效
                setMsg(ctx, "HTTP " + code + " 未解析到数据");
                Log.w(TAG, "parsed nothing http=" + code + " len=" + resp.length());
                return false;
            }
            if (fee == null || flow == null) {
                // 半截数据（话费/流量只拉到一半）：不写 prefs、不刷 api_ok/时间戳，
                // 保留旧值，别把半截冒充新鲜数据。响应本身有数据，不算登录失效、不触发续期。
                setMsg(ctx, "HTTP " + code + " 数据不完整（话费" + (fee == null ? "缺失" : "正常")
                        + "，流量" + (flow == null ? "缺失" : "正常") + "），保留旧值");
                Log.w(TAG, "partial data fee=" + (fee != null) + " flow=" + (flow != null)
                        + " http=" + code);
                return false;
            }
            push(ctx, fee, flow);
            try {
                StatsStore.add(ctx, "联通", StatsStore.num(flow), StatsStore.num(fee));
            } catch (Throwable ignored) {
            }
            try {
                android.content.SharedPreferences.Editor ed = sp.edit();
                int maskU = slotsOfUnicom(ctx);
                if ((maskU & 1) != 0) {
                    if (flow != null) ed.putString(Common.KEY_REMAIN1, flow);
                    if (fee != null) ed.putString(Common.KEY_BALANCE1, fee);
                }
                if ((maskU & 2) != 0) {
                    if (flow != null) ed.putString(Common.KEY_REMAIN2, flow);
                    if (fee != null) ed.putString(Common.KEY_BALANCE2, fee);
                }
                int staleU = Common.staleOtherMask(ctx, maskU, "联通");
                if ((staleU & 1) != 0) ed.putString(Common.KEY_REMAIN1, "").putString(Common.KEY_BALANCE1, "");
                if ((staleU & 2) != 0) ed.putString(Common.KEY_REMAIN2, "").putString(Common.KEY_BALANCE2, "");
                // 顺带把首页其它项也存下：语音 / 积分 / 云盘 / 云智手机
                String voice = item(resp, "voice", "number");
                String voiceU = item(resp, "voice", "unit");
                String point = item(resp, "point", "number");
                String cloud = item(resp, "cloudDisk", "number");
                String cloudU = item(resp, "cloudDisk", "unit");
                String cm = item(resp, "cloud_machine", "number");
                if (voice != null) ed.putString(Common.KEY_VOICE_REMAIN, voice + (voiceU == null ? "" : voiceU));
                if (point != null) ed.putString(Common.KEY_POINT, point);
                if (cloud != null) ed.putString(Common.KEY_CLOUD_DISK, cloud + (cloudU == null ? "" : cloudU));
                if (cm != null) ed.putString(Common.KEY_CLOUD_MACHINE, cm);
                String star = match(resp, "\"levelNum\"\\s*:\\s*\"?([^\"},]+)");
                if (star != null) ed.putString(Common.KEY_STAR, star.trim());
                ed.apply();
                // 不再无条件回填 carrier1=中国联通：联通可能在卡2，运营商名归 CarrierSlots 物理识别写
            } catch (Throwable ignored) {
            }
            try {
                Notify.check(ctx);
            } catch (Throwable ignored) {
            }
            try {
                syncDetail(ctx);   // 顺手拉「余量详情」：已用 / 总量 / 每包百分比
            } catch (Throwable ignored) {
            }
            try {
                BalbarWidget.updateAll(ctx);   // 刷新桌面小组件
            } catch (Throwable ignored) {
            }
            try {
                KeepAlive.updateNotif(ctx);   // 刷新常驻通知里的联网卡信息
            } catch (Throwable ignored) {
            }
            sp.edit().putString(K_LAST, String.valueOf(System.currentTimeMillis()))
                    .putString(K_MSG, "话费 " + fee + " ｜ 流量 " + flow)
                    .putBoolean(Common.KEY_API_OK, true)
                    .apply();
            try { Common.pushDataToApp(ctx); } catch (Throwable ignored) {}
            try { Common.pushDataToSystemUi(ctx); } catch (Throwable ignored) {}
            Log.i(TAG, "sync ok fee=" + fee + " flow=" + flow + " http=" + code);
            return true;
        } catch (Throwable t) {
            setMsg(ctx, "接口异常：" + t);
            Log.w(TAG, "sync exception", t);
            return false;
        }
    }

    /** 拉「余量查询」详情：已用 / 总量 / 已用百分比 / 套餐名（带 Cookie + 手机号即可，明文）。 */
    static void syncDetail(Context ctx) {
        SharedPreferences sp = prefs(ctx);
        String cookie = sp.getString(K_COOKIE, "");
        if (cookie == null || cookie.isEmpty()) return;
        String phone = match(cookie, "c_mobile=([0-9]{6,})");
        if (phone == null || phone.isEmpty()) {
            Log.i(TAG, "detail: no phone in cookie");
            return;
        }
        try {
            String body = "{\"userNumber\":\"" + phone + "\",\"language\":\"chinese\"}";
            HttpURLConnection c = (HttpURLConnection) new URL(API_DETAIL).openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(15000);
            c.setReadTimeout(20000);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("Origin", "https://m.client.10010.com");
            c.setRequestProperty("Referer", "https://imgxx.client.10010.com/yuliangchaxunsf/");
            c.setRequestProperty("Accept", "application/json, text/plain, */*");
            c.setRequestProperty("Cookie", cookie);
            c.setRequestProperty("User-Agent",
                    "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36 (KHTML, like Gecko) "
                    + "Version/4.0 Chrome/140.0.7339.25 Mobile Safari/537.36; "
                    + "unicom{version:android@13.0201,desmobile:0}");
            int code;
            String resp;
            try {
                OutputStream os = c.getOutputStream();
                os.write(body.getBytes("UTF-8"));
                os.close();
                code = c.getResponseCode();
                InputStream in = (code >= 200 && code < 300) ? c.getInputStream() : c.getErrorStream();
                String enc = c.getContentEncoding();
                if (in != null && enc != null && enc.toLowerCase().contains("gzip")) {
                    in = new GZIPInputStream(in);
                }
                resp = readAll(in);
            } finally {
                c.disconnect();
            }
            if (resp == null) {
                Log.i(TAG, "detail: empty resp http=" + code);
                return;
            }
            String remain = match(resp, "\"canUseFlowAll\"\\s*:\\s*\"?(-?[0-9.]+)");
            String usedMb = match(resp, "\"allUserFlow\"\\s*:\\s*\"?(-?[0-9.]+)");
            String pkg = match(resp, "\"packageName\"\\s*:\\s*\"([^\"]*)\"");
            String sms = match(resp, "\"smsSumresource\"\\s*:\\s*\"?(-?[0-9.]+)");
            if (remain == null || usedMb == null) {
                // 剩余/已用缺一个就算出的总量/百分比都是假的：保留旧详情，不写半截
                Log.i(TAG, "detail: parse partial remain=" + (remain != null)
                        + " used=" + (usedMb != null) + " http=" + code);
                return;
            }
            double r = Double.parseDouble(remain);      // 剩余, GB
            double u = Double.parseDouble(usedMb) / 1024.0; // 已用, MB→GB
            double total = r + u;
            int pct = total > 0 ? (int) Math.round(u / total * 100) : 0;
            String usedS = String.format(Locale.US, "%.2fGB", u);
            String totalS = String.format(Locale.US, "%.2fGB", total);
            String remainS = String.format(Locale.US, "%.2fGB", r);
            sp.edit()
                    .putString(Common.KEY_USED_FLOW, usedS)
                    .putString(Common.KEY_TOTAL_FLOW, totalS)
                    .putString(Common.KEY_FLOW_PCT, String.valueOf(pct))
                    .putString(Common.KEY_PKG_NAME, pkg == null ? "" : pkg)
                    .putString(Common.KEY_FLOW_DETAIL, "剩余 " + remainS)
                    .putString(Common.KEY_SMS_REMAIN, sms == null ? "" : sms)
                    .putString(Common.KEY_FLOW_PKGS, flowPkgs(resp))
                    .apply();
            Log.i(TAG, "detail ok used=" + usedS + " total=" + totalS + " remain=" + remainS
                    + " pct=" + pct + "% pkg=" + pkg + " sms=" + sms);
        } catch (Throwable t) {
            Log.w(TAG, "detail fail", t);
        }
    }

    /** 逐包明细：取 resources[0]（流量）的 details[]，每行「套餐名|已用 xG / 总 yG|p%」。 */
    private static String flowPkgs(String json) {
        StringBuilder out = new StringBuilder();
        try {
            int res = json.indexOf("\"resources\"");
            if (res < 0) return "";
            int d = json.indexOf("\"details\"", res);
            if (d < 0) return "";
            int arr = json.indexOf('[', d);
            if (arr < 0) return "";
            int i = arr + 1;
            while (i < json.length()) {
                char ch = json.charAt(i);
                if (ch == '{') {
                    int j = i, depth = 0;
                    for (; j < json.length(); j++) {
                        char c2 = json.charAt(j);
                        if (c2 == '{') depth++;
                        else if (c2 == '}') { depth--; if (depth == 0) break; }
                    }
                    String obj = json.substring(i, j + 1);
                    String name = match(obj, "\"feePolicyName\"\\s*:\\s*\"([^\"]*)\"");
                    String use = match(obj, "\"use\"\\s*:\\s*\"?(-?[0-9.]+)");
                    String tot = match(obj, "\"total\"\\s*:\\s*\"?(-?[0-9.]+)");
                    String pct = match(obj, "\"usedPercent\"\\s*:\\s*\"?(-?[0-9.]+)");
                    if (name != null && tot != null && tot.length() > 0) {
                        double u = use == null ? 0 : Double.parseDouble(use);
                        double t = Double.parseDouble(tot);
                        if (out.length() > 0) out.append('\n');
                        out.append(name).append('|')
                                .append(String.format(Locale.US, "已用 %.2fG / 总 %.2fG", u / 1024, t / 1024)).append('|')
                                .append(pct == null ? "" : pct + "%");
                    }
                    i = j + 1;
                } else if (ch == ']') {
                    break;
                } else {
                    i++;
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "flowPkgs fail", t);
        }
        return out.toString();
    }

    /** 联通占着的槽位掩码：bit0=卡1、bit1=卡2；首页指定了登录态就按指定，未指定才按 SIM 识别。 */
    static int slotsOfUnicom(Context ctx) {
        try {
            SharedPreferences sp = prefs(ctx);
            String l1 = sp.getString(Common.KEY_SLOT1_LOGIN, "");
            String l2 = sp.getString(Common.KEY_SLOT2_LOGIN, "");
            int mask = 0;
            boolean auto1 = l1.isEmpty();
            boolean auto2 = l2.isEmpty();
            if ("联通".equals(l1) || (auto1 && sp.getBoolean(Common.KEY_HAS_SIM1, false)
                    && sp.getString(Common.KEY_CARRIER1, "").contains("联通"))) mask |= 1;
            if ("联通".equals(l2) || (auto2 && sp.getBoolean(Common.KEY_HAS_SIM2, false)
                    && sp.getString(Common.KEY_CARRIER2, "").contains("联通"))) mask |= 2;
            if (mask == 0 && (auto1 || auto2)) {
                // SystemUI 首装/清 prefs 时没有 CarrierSlots 的缓存，按真实订阅识别
                int s = slotOfUnicom(ctx);
                if (s == 0 && auto1) mask |= 1;
                else if (s == 1 && auto2) mask |= 2;
            }
            // 识别不到就返回 0：不猜卡1（猜错会把联通数据写到别的运营商那行），
            // 本次跳过卡槽写入，数据只留模块 prefs，等 CarrierSlots/订阅识别出来再推。
            return mask;
        } catch (Throwable t) { return 0; }
    }

    /** 按活动订阅识别联通卡槽，供 SystemUI 侧没有缓存时兜底。 */
    private static int slotOfUnicom(Context ctx) {
        try {
            android.telephony.SubscriptionManager sm =
                    (android.telephony.SubscriptionManager) ctx.getSystemService(
                            Context.TELEPHONY_SUBSCRIPTION_SERVICE);
            java.util.List<android.telephony.SubscriptionInfo> list =
                    sm == null ? null : sm.getActiveSubscriptionInfoList();
            if (list == null || list.isEmpty()) return -1;
            for (android.telephony.SubscriptionInfo si : list) {
                int idx = si.getSimSlotIndex();
                if (idx < 0 || idx > 1) continue;
                String raw = String.valueOf(si.getCarrierName()) + " "
                        + String.valueOf(si.getDisplayName()) + " "
                        + String.valueOf(si.getMccString()) + String.valueOf(si.getMncString());
                String v = raw.trim();
                String u = v.toUpperCase();
                if (v.contains("联通") || u.contains("UNICOM") || u.contains("46001")
                        || u.contains("46006") || u.contains("46009") || u.contains("46010")) return idx;
            }
        } catch (Throwable ignored) {
        }
        return -1;
    }

    private static void push(Context ctx, String balance, String remain) {
        try {
            int mask = slotsOfUnicom(ctx);
            int stale = Common.staleOtherMask(ctx, mask, "联通");
            if (mask == 0 && stale == 0) { Log.i(TAG, "skip push: 没插联通卡，数据只留在本模块"); return; }
            Intent i = new Intent(Common.ACTION_PUSH).setPackage(Common.SYSTEMUI);
            if ((mask & 1) != 0) {
                if (balance != null) i.putExtra(Common.EXTRA_BALANCE1, balance);
                if (remain != null) i.putExtra(Common.EXTRA_REMAIN1, remain);
            }
            if ((mask & 2) != 0) {
                if (balance != null) i.putExtra(Common.EXTRA_BALANCE2, balance);
                if (remain != null) i.putExtra(Common.EXTRA_REMAIN2, remain);
            }
            if ((stale & 1) != 0) {
                i.putExtra(Common.EXTRA_BALANCE1, "");
                i.putExtra(Common.EXTRA_REMAIN1, "");
            }
            if ((stale & 2) != 0) {
                i.putExtra(Common.EXTRA_BALANCE2, "");
                i.putExtra(Common.EXTRA_REMAIN2, "");
            }
            i.putExtra(Common.EXTRA_ENABLED, true);
            Common.sendToSystemUi(ctx, i);
            Log.i(TAG, "pushed slots mask=" + mask + " balance=" + balance + " remain=" + remain);
        } catch (Throwable t) {
            Log.w(TAG, "push failed", t);
        }
    }

    private static void setMsg(Context ctx, String msg) {
        try {
            prefs(ctx).edit().putString(K_MSG, msg).putBoolean(Common.KEY_API_OK, false).apply();
        } catch (Throwable ignored) {
        }
        Log.w(TAG, msg);
    }

    private static String segment(String json, String type) {
        Matcher m = Pattern.compile("\"type\"\\s*:\\s*\"" + type + "\"").matcher(json);
        if (!m.find()) return null;
        int i = m.start();
        Matcher next = Pattern.compile("\"type\"\\s*:\\s*\"").matcher(json);
        int end = next.find(m.end()) ? next.start() : -1;
        return end > 0 ? json.substring(i, end) : json.substring(i);
    }

    /**
     * 取 type=X 的条目里的 field。优先 JSONObject 递归找 {"type":"X",...} 对象，
     * 字段顺序变化、number 是数字型还是字符串型都能解析；
     * JSON 解析失败才退回放宽后的正则（容忍空格与数字型）。
     */
    private static String item(String json, String type, String field) {
        try {
            org.json.JSONObject hit = findTyped(new org.json.JSONObject(json), type);
            if (hit != null && hit.has(field) && !hit.isNull(field)) {
                String v = hit.optString(field, "");
                return v.isEmpty() ? null : v;
            }
            if (hit != null) return null;   // 条目在但没这个字段，别去别处乱抓
        } catch (Throwable ignored) {
        }
        String seg = segment(json, type);
        if (seg == null) return null;
        String v = match(seg, "\"" + field + "\"\\s*:\\s*\"([^\"]+)\"");
        if (v == null) v = match(seg, "\"" + field + "\"\\s*:\\s*(-?[0-9]+(?:\\.[0-9]+)?)");
        return v;
    }

    /** 深度优先找 type 字段等于目标值的对象（响应是 data 里嵌条目数组）。 */
    private static org.json.JSONObject findTyped(Object node, String type) {
        if (node instanceof org.json.JSONObject) {
            org.json.JSONObject o = (org.json.JSONObject) node;
            if (type.equals(o.optString("type", ""))) return o;
            java.util.Iterator<String> keys = o.keys();
            while (keys.hasNext()) {
                org.json.JSONObject hit = findTyped(o.opt(keys.next()), type);
                if (hit != null) return hit;
            }
        } else if (node instanceof org.json.JSONArray) {
            org.json.JSONArray a = (org.json.JSONArray) node;
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject hit = findTyped(a.opt(i), type);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private static String match(String s, String re) {
        Matcher m = Pattern.compile(re).matcher(s);
        return m.find() ? m.group(1) : null;
    }

    /**
     * 读完整响应（上限 MAX_RESP，gzip 解压后同样计）。超限抛 IOException 中断，
     * 不再无上限读入内存；in 为 null 返回 null。流在本方法内关闭，
     * 连接由调用方 finally 里 disconnect。
     */
    private static String readAll(InputStream in) throws IOException {
        if (in == null) return null;
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            int total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > MAX_RESP) {
                    throw new IOException("response too large > " + MAX_RESP + " bytes");
                }
                bos.write(buf, 0, n);
            }
            return new String(bos.toByteArray(), "UTF-8");
        } finally {
            try { in.close(); } catch (Throwable ignored) { }
        }
    }
}
