package io.github.collins.balbar;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.webkit.CookieManager;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * 联通营业厅进程内：
 * 1) 用 App 自己的 CookieManager 取登录态 Cookie；
 * 2) 直接 POST 话费/流量接口 queryUserInfoSeven；
 * 3) 解析 fee/flow，通过 PUSH 广播把这些值送到 SystemUI 的 balbar 面板。
 *
 * 这样不需要人肉抓包/维护 Cookie：只要联通 App 启动过、处于登录态，就能自动刷新。
 * 另外保留 TextView.setText 探测日志，便于核对页面文本与接口值是否一致。
 */
final class UnicomProbe {

    private static final String TAG = "[BalBar/App] ";
    private static final String API =
            "https://m.client.10010.com/mobileserviceimportant/home/queryUserInfoSeven";
    private static final long MIN_INTERVAL_MS = 5 * 60 * 1000L;   // 同一进程 5 分钟内不重复请求

    private static volatile long sLastFetch = 0L;
    private static volatile boolean sFetching = false;

    private UnicomProbe() {
    }

    static void install(ClassLoader cl) {
        hookTextView();
        hookActivityResume(cl);
    }

    // ------------------------------------------------------------ TextView 探测（保留）
    private static void hookTextView() {
        try {
            XposedBridge.hookAllMethods(TextView.class, "setText", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        if (param.args == null || param.args.length == 0) return;
                        Object a0 = param.args[0];
                        if (!(a0 instanceof CharSequence)) return;
                        CharSequence cs = (CharSequence) a0;
                        if (cs.length() == 0 || cs.length() > 80) return;
                        String text = cs.toString();
                        if (!interesting(text)) return;
                        String cls = param.thisObject == null
                                ? "?" : ((View) param.thisObject).getClass().getName();
                        if (!interestingClass(cls)) return;
                        XposedBridge.log(TAG + cls + " => " + text);
                    } catch (Throwable ignored) {
                    }
                }
            });
            XposedBridge.log(TAG + "TextView.setText hooked in unicom");
        } catch (Throwable t) {
            XposedBridge.log(TAG + "setText hook failed: " + t);
        }
    }

    // ------------------------------------------------------------ 首页 onResume 触发接口
    private static void hookActivityResume(ClassLoader cl) {
        try {
            XposedHelpers.findAndHookMethod("android.app.Activity", cl, "onResume",
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            if (!(param.thisObject instanceof Activity)) return;
                            Activity a = (Activity) param.thisObject;
                            String cn = a.getClass().getName();
                            if (cn.contains("sinovatech") || cn.contains("unicom")) {
                                maybeFetch(a);
                            }
                        }
                    });
            XposedBridge.log(TAG + "Activity.onResume hooked (api trigger)");
        } catch (Throwable t) {
            XposedBridge.log(TAG + "onResume hook failed: " + t);
        }
    }

    private static void maybeFetch(final Activity act) {
        long now = System.currentTimeMillis();
        if (sFetching || now - sLastFetch < MIN_INTERVAL_MS) return;
        sFetching = true;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    doFetch(act);
                } finally {
                    sFetching = false;
                    sLastFetch = System.currentTimeMillis();
                }
            }
        }, "balbar-unicom-api").start();
    }

    private static void doFetch(Context ctx) {
        try {
            String cookie = CookieManager.getInstance().getCookie("https://m.client.10010.com");
            if (empty(cookie)) cookie = CookieManager.getInstance().getCookie("https://10010.com");
            if (empty(cookie)) { log("api skip: no cookie yet"); return; }

            String appId = match(cookie, "d_deviceCode=([0-9a-fA-F]+)");
            if (empty(appId)) appId = "9a6095d7a0c1431aa968c9443e17d71b";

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
            OutputStream os = c.getOutputStream();
            os.write(body.getBytes("UTF-8"));
            os.close();

            int code = c.getResponseCode();
            InputStream in = (code >= 200 && code < 300) ? c.getInputStream() : c.getErrorStream();
            String enc = c.getContentEncoding();
            if (in != null && enc != null && enc.toLowerCase().contains("gzip")) {
                in = new GZIPInputStream(in);
            }
            String resp = readAll(in);
            log("api http=" + code + " len=" + (resp == null ? 0 : resp.length()));
            if (resp == null) return;

            String fee = item(resp, "fee", "number");
            String flowNum = item(resp, "flow", "number");
            String flowUnit = item(resp, "flow", "unit");
            log("api parsed fee=" + fee + " flow=" + flowNum + (flowUnit == null ? "" : flowUnit));

            if (fee == null && flowNum == null) {
                String head = resp.length() > 200 ? resp.substring(0, 200) : resp;
                log("api parsed nothing, resp=" + head);
                return;
            }
            push(ctx, fee, flowNum == null ? null : flowNum + (flowUnit == null ? "" : flowUnit));
        } catch (Throwable t) {
            log("api fail: " + t);
        }
    }

    private static void push(Context ctx, String balance, String remain) {
        try {
            Intent i = new Intent(Common.ACTION_PUSH).setPackage(Common.SYSTEMUI);
            if (balance != null) i.putExtra(Common.EXTRA_BALANCE1, balance);
            if (remain != null) i.putExtra(Common.EXTRA_REMAIN1, remain);
            ctx.sendBroadcast(i);
            log("api pushed balance=" + balance + " remain=" + remain);
        } catch (Throwable t) {
            log("api push failed: " + t);
        }
    }

    // ------------------------------------------------------------ 工具
    /** 取出 dataList 中 type=X 的那一段（到下一个 "type":" 为止）。 */
    private static String segment(String json, String type) {
        int i = json.indexOf("\"type\":\"" + type + "\"");
        if (i < 0) return null;
        int end = json.indexOf("\"type\":\"", i + 8);
        return end > 0 ? json.substring(i, end) : json.substring(i);
    }

    private static String item(String json, String type, String field) {
        String seg = segment(json, type);
        if (seg == null) return null;
        return match(seg, "\"" + field + "\":\"([^\"]+)\"");
    }

    private static String match(String s, String re) {
        Matcher m = Pattern.compile(re).matcher(s);
        return m.find() ? m.group(1) : null;
    }

    private static String readAll(InputStream in) {
        if (in == null) return null;
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            return new String(bos.toByteArray(), "UTF-8");
        } catch (Throwable t) {
            return null;
        } finally {
            try { in.close(); } catch (Throwable ignored) { }
        }
    }

    private static boolean empty(String s) {
        return s == null || s.isEmpty();
    }

    private static void log(String s) {
        XposedBridge.log(TAG + s);
    }

    private static boolean interesting(String s) {
        return s.contains("话费") || s.contains("余额") || s.contains("流量")
                || s.contains("剩余") || s.contains("套餐") || s.contains("余量");
    }

    private static boolean interestingClass(String cls) {
        String c = cls.toLowerCase();
        return c.contains("huafei") || c.contains("flow") || c.contains("balance")
                || c.contains("card") || c.contains("home") || c.contains("fei")
                || c.contains("remain") || c.contains("bill");
    }
}
