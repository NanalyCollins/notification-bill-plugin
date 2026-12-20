package io.github.collins.balbar;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.security.MessageDigest;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * 移动网页端接口（wx.10086.cn）。
 * 逆向自 app.js / signin.js：
 *  - AES-CBC/PKCS7(hex) 加解密，key=1234123412ABCDEF iv=ABCDEF1234123412
 *  - 发送短信码：POST /website/bind/sendMsg  (telephone=AES(phone), riskToken)
 *  - 登录：POST /website/bind/bindAccount/new (telephone/password 均 AES 后 hex，pwdType=02)
 *  - 余量：POST /website/uniApi/getNewMarginInfo?t=ms  -> hex 密文 -> AES 解密 JSON
 */
final class CmccWeb {
    static final String TAG = "BalBarCmcc";
    static final String BASE = "https://wx.10086.cn";
    static final String API_SEND = "/website/bind/sendMsg";
    static final String API_LOGIN = "/website/bind/bindAccount/new";
    static final String API_MARGIN = "/website/uniApi/getNewMarginInfo";
    static final String API_HOME = "/website/spa/main/newHome";
    static final String API_PLAN = "/website/serviceMargin/getMainPlan";        // GET，套餐名
    static final String API_QUERY = "/website/uniApi/getMarginQueryInfo";        // POST，逐包明细
    static final String API_FARE = "/website/fareBalance";                        // GET，话费余额
    static final String API_PAGE = "/website/bind/bindAccount/new?ys=2136959FW5611000001&yx=&touch_id=";
    static final String KEY = "1234123412ABCDEF";
    static final String IV = "ABCDEF1234123412";
    static final String REQ_TMP = "2025080702";
    static final String LRSBH = "ZS93dUFVa2kzaEpQSjM0SG55MUFDdz09";
    static final String UA = "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 Chrome/140 Mobile Safari/537.36";

    private static android.os.Handler sHandler;
    private static boolean sRunning;

    private CmccWeb() {}

    /** 间隔（分钟）：卡2 的刷新频率（KEY_API_INTERVAL2）。 */
    static long intervalMs(Context c) {
        int m = Common.DEFAULT_API_INTERVAL;
        try {
            SharedPreferences sp = prefs(c);
            m = sp.getInt(Common.KEY_API_INTERVAL2, sp.getInt(Common.KEY_API_INTERVAL, Common.DEFAULT_API_INTERVAL));
        } catch (Throwable ignored) {}
        if (m < 1) m = 1;
        if (m > 1440) m = 1440;
        return m * 60L * 1000L;
    }

    /** SystemUI 侧定时拉移动余量（常驻不被冻结）。 */
    static void schedule(final Context ctx) {
        if (sRunning) return;
        sRunning = true;
        if (sHandler == null) sHandler = new android.os.Handler(android.os.Looper.getMainLooper());
        sHandler.postDelayed(new Runnable() {
            @Override public void run() {
                try {
                    SharedPreferences sp = prefs(ctx);
                    boolean auto = sp.getBoolean(Common.KEY_AUTO_ON, true);
                    String cookie = clean(sp.getString(Common.KEY_CMCC_COOKIE, ""));
                    if (auto && cookie != null && !cookie.isEmpty()) {
                        new Thread(new Runnable() { @Override public void run() {
                            try { sync(ctx); } catch (Throwable ignored) {}
                        }}, "balbar-cmcc").start();
                    }
                } catch (Throwable ignored) {}
                sHandler.postDelayed(this, intervalMs(ctx));
            }
        }, intervalMs(ctx));
    }

    static void restart(final Context ctx) {
        try { if (sHandler != null) sHandler.removeCallbacksAndMessages(null); } catch (Throwable ignored) {}
        sRunning = false;
        schedule(ctx);
    }

    /** App 侧：把移动 Cookie 推给 SystemUI（只在变化时推，避免回环）。 */
    static void pushCookieToSystemUi(Context ctx) {
        try {
            SharedPreferences sp = prefs(ctx);
            String ck = clean(sp.getString(Common.KEY_CMCC_COOKIE, ""));
            if (ck.equals(sp.getString("cmcc_pushed", ""))) return;
            android.content.Intent i = new android.content.Intent(Common.ACTION_PUSH).setPackage(Common.SYSTEMUI);
            i.putExtra(Common.EXTRA_CMCC_COOKIE, ck);
            ctx.sendBroadcast(i);
            sp.edit().putString("cmcc_pushed", ck).apply();
            Log.i(TAG, "pushed cmcc cookie to SystemUI len=" + ck.length());
        } catch (Throwable t) { Log.w(TAG, "push cookie fail", t); }
    }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
    }

    // ---------- AES / hex / md5 ----------
    private static byte[] fromHex(String s) {
        int n = s.length() / 2;
        byte[] b = new byte[n];
        for (int i = 0; i < n; i++) b[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        return b;
    }

    private static String toHex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02X", x));
        return sb.toString();
    }

    static String enc(String plain) {
        try {
            Cipher c = Cipher.getInstance("AES/CBC/PKCS5Padding");
            c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(KEY.getBytes("UTF-8"), "AES"),
                    new IvParameterSpec(IV.getBytes("UTF-8")));
            return toHex(c.doFinal(plain.getBytes("UTF-8")));
        } catch (Throwable t) { Log.w(TAG, "enc", t); return plain; }
    }

    static String dec(String hexStr) {
        try {
            Cipher c = Cipher.getInstance("AES/CBC/PKCS5Padding");
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(KEY.getBytes("UTF-8"), "AES"),
                    new IvParameterSpec(IV.getBytes("UTF-8")));
            return new String(c.doFinal(fromHex(hexStr.trim())), "UTF-8");
        } catch (Throwable t) { Log.w(TAG, "dec", t); return ""; }
    }

    private static String randUuid() {
        StringBuilder sb = new StringBuilder();
        String hex = "0123456789abcdef";
        for (int i = 0; i < 32; i++) sb.append(hex.charAt((int) (Math.random() * 16)));
        return sb.toString();
    }

    /** csrf 取法（登录后绑定页会变成重绑页、没有 csrf，所以先查个人主页）。 */
    private static String fetchCsrf(String cookie) {
        // 1) 个人主页：HTML 里的 "csrf":"xxxx"（可能带 \ 转义，用宽松解析）
        try {
            String h = req("GET", API_HOME, null, null, cookie, null, null);
            String v = pickCsrf(h);
            Log.i(TAG, "csrf(home) htmllen=" + h.length() + " len=" + v.length());
            if (!v.isEmpty()) return v;
        } catch (Throwable t) { Log.w(TAG, "csrf home", t); }
        // 2) 绑定登录页：csrf = 'xxxx'
        try {
            String h = req("GET", API_PAGE, null, null, cookie, null, null);
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("csrf\\s*=\\s*'([^']+)'").matcher(h);
            if (m.find()) { Log.i(TAG, "csrf(bind)=" + m.group(1)); return m.group(1); }
        } catch (Throwable t) { Log.w(TAG, "csrf bind", t); }
        return "";
    }

    /** 从 HTML/JS 文本里抠 csrf 值（csrf":"xxx" 或 csrf: "xxx"，允许反斜杠转义）。 */
    private static String pickCsrf(String h) {
        if (h == null) return "";
        int i = h.indexOf("csrf");
        while (i >= 0) {
            int c = h.indexOf(':', i);
            if (c > i && c - i < 16) {
                int s = c + 1;
                while (s < h.length()) {
                    char ch = h.charAt(s);
                    if (ch == '"' || ch == '\'' || ch == '\\' || ch == ' ') s++;
                    else break;
                }
                int e = s;
                while (e < h.length()) {
                    char ch = h.charAt(e);
                    if (Character.isLetterOrDigit(ch) || ch == '_' || ch == '-') e++;
                    else break;
                }
                if (e - s >= 8) return h.substring(s, e);
            }
            i = h.indexOf("csrf", i + 4);
        }
        return "";
    }

    /** 粘贴时常带 "Cookie: " 前缀，去掉它。 */
    static String clean(String ck) {
        if (ck == null) return "";
        String c = ck.trim();
        if (c.regionMatches(true, 0, "cookie:", 0, 7)) c = c.substring(7).trim();
        return c;
    }

    private static String risk(String cookie) {
        try {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("riskToken=([^;]+)").matcher(cookie);
            if (m.find()) return m.group(1);
        } catch (Throwable ignored) {}
        return "";
    }

    /** 通用请求：返回 (status, body, setCookie) 用 StringBuilder[3] 传回 */
    private static String req(String method, String path, String body, String ctype,
                              String cookie, String csrf, StringBuilder setCookieOut) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(BASE + path).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("Referer", BASE + API_HOME);
        c.setRequestProperty("Origin", BASE);
        if (cookie != null && !cookie.isEmpty()) c.setRequestProperty("Cookie", cookie);
        if (csrf != null && !csrf.isEmpty()) {
            c.setRequestProperty("csrf-token", csrf);
            c.setRequestProperty("reqTmp", REQ_TMP);
            c.setRequestProperty("Lrsbhbg8", LRSBH);
            c.setRequestProperty("e76ccba5165fa9b4966ad82a0088e520", randUuid());
        }
        if (body != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", ctype);
            OutputStream os = c.getOutputStream();
            os.write(body.getBytes("UTF-8"));
            os.close();
        }
        int code = c.getResponseCode();
        if (setCookieOut != null) {
            java.util.Map<String, java.util.List<String>> hs = c.getHeaderFields();
            for (java.util.Map.Entry<String, java.util.List<String>> e : hs.entrySet()) {
                if (e.getKey() != null && e.getKey().equalsIgnoreCase("Set-Cookie")) {
                    for (String v : e.getValue()) setCookieOut.append(v).append(';');
                }
            }
        }
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        if (in != null) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
        }
        return bo.toString("UTF-8");
    }

    /** 发送短信验证码（需要已保存的 cookie：含 riskToken）。成功返回 true。 */
    static boolean sendCode(Context ctx, String phone) {
        try {
            SharedPreferences sp = prefs(ctx);
            String cookie = clean(sp.getString(Common.KEY_CMCC_COOKIE, ""));
            String csrf = fetchCsrf(cookie);
            String r = risk(cookie);
            String body = "telephone=" + URLEncoder.encode(enc(phone), "UTF-8")
                    + "&riskToken=" + URLEncoder.encode(r, "UTF-8");
            String resp = req("POST", API_SEND, body, "application/x-www-form-urlencoded", cookie, csrf, null);
            String dec = dec(resp.trim());
            Log.i(TAG, "sendCode => " + dec);
            return dec.contains("\"status\":\"0\"") || dec.contains("短信下发成功");
        } catch (Throwable t) { Log.w(TAG, "sendCode", t); return false; }
    }

    /** 提交验证码登录：成功后把拿到的新 Cookie 存进 prefs。 */
    static boolean login(Context ctx, String phone, String code) {
        try {
            SharedPreferences sp = prefs(ctx);
            String cookie = clean(sp.getString(Common.KEY_CMCC_COOKIE, ""));
            String csrf = fetchCsrf(cookie);
            String r = risk(cookie);
            String json = "{"
                    + "\"telephone\":\"" + enc(phone) + "\","
                    + "\"password\":\"" + enc(code) + "\","
                    + "\"pwdType\":\"02\","
                    + "\"checkCtrol\":1,"
                    + "\"bindSource\":\"\","
                    + "\"sourcePage\":\"WMH_登录\","
                    + "\"ys\":\"2136959FW5611000001\","
                    + "\"ysTitle\":\"\","
                    + "\"constId\":\"" + r + "\""
                    + "}";
            StringBuilder sc = new StringBuilder();
            String resp = req("POST", API_LOGIN, json, "application/json", cookie, csrf, sc);
            Log.i(TAG, "login resp=" + resp.substring(0, Math.min(200, resp.length())));
            boolean okLogin = resp != null && (resp.contains("000000") || resp.contains("L60006") || resp.contains("成功"));
            if (sc.length() > 0) {
                sp.edit().putString(Common.KEY_CMCC_COOKIE, mergeCookie(cookie, sc.toString())).apply();
                Log.i(TAG, "set-cookie captured len=" + sc.length());
            }
            pushCookieToSystemUi(ctx);
            return okLogin;
        } catch (Throwable t) { Log.w(TAG, "login", t); return false; }
    }

    private static String mergeCookie(String old, String sc) {
        String[] parts = sc.split(";");
        StringBuilder sb = new StringBuilder();
        java.util.LinkedHashMap<String, String> m = new java.util.LinkedHashMap<>();
        for (String kv : (old == null ? "" : old).split(";")) {
            String[] a = kv.trim().split("=", 2);
            if (a.length == 2) m.put(a[0], a[1]);
        }
        for (String p : parts) {
            String[] a = p.trim().split("=", 2);
            if (a.length == 2 && !a[0].toLowerCase().contains("path") && !a[0].toLowerCase().contains("expires")) m.put(a[0], a[1]);
        }
        for (java.util.Map.Entry<String, String> e : m.entrySet()) {
            if (sb.length() > 0) sb.append("; ");
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        return sb.toString();
    }

    /** 有 cookie 来源的浏览器包（顺序即优先：vivo 系浏览器优先）。 */
    private static final String[] BROWSERS = {"com.acid.browser", "com.vivo.browser", "com.quark.browser"};

    /** 用指定浏览器（须已在跑）重读 cookie 再拉余量；成功返回 {json, cookie, csrf, resp}，否则 null。 */
    private static String[] tryBrowserRenew(Context ctx, String pkg) {
        for (int i = 0; i < 3; i++) {
            try {
                if (!CmccCookieFinder.readFrom(ctx, pkg)) { Thread.sleep(1200); continue; }
                String ck2 = clean(prefs(ctx).getString(Common.KEY_CMCC_COOKIE, ""));
                if (ck2.isEmpty()) { Thread.sleep(1200); continue; }
                String csrf2 = fetchCsrf(ck2);
                String resp2 = req("POST", API_MARGIN + "?t=" + System.currentTimeMillis(),
                        "{}", "application/json", ck2, csrf2, null);
                String json2 = dec(resp2.trim());
                if (!json2.isEmpty()) {
                    Log.i(TAG, "tryBrowserRenew ok via " + pkg + " len=" + ck2.length());
                    return new String[]{json2, ck2, csrf2, resp2};
                }
            } catch (Throwable t) { Log.w(TAG, "tryBrowserRenew " + pkg, t); }
            try { Thread.sleep(1200); } catch (Throwable ignored) {}
        }
        return null;
    }

    /** 某个包是否已安装：优先 PackageManager，包可见性受限时退回 su pm path。 */
    private static boolean hasPkg(Context ctx, String pkg) {
        try {
            if (ctx.getPackageManager().getPackageInfo(pkg, 0) != null) return true;
        } catch (Throwable ignored) {}
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"/system/bin/su", "-c", "pm path " + pkg});
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream()));
            String line = r.readLine();
            p.waitFor();
            if (line != null && line.startsWith("package:")) return true;
        } catch (Throwable ignored) {}
        return false;
    }

    /** 该浏览器进程是否还活着（活着的才看得到它的 Cookies 库）。 */
    private static boolean browserAlive(String pkg) {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"/system/bin/su", "-c", "pidof " + pkg});
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream()));
            String line = r.readLine();
            p.waitFor();
            return line != null && line.trim().length() > 0;
        } catch (Throwable t) { return false; }
    }

    /** 系统默认浏览器包名（设置里的默认浏览器），读不到返回 ""。 */
    static String defaultBrowserPkg(Context ctx) {
        try {
            android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse("https://wx.10086.cn/"));
            i.addCategory(android.content.Intent.CATEGORY_BROWSABLE);
            android.content.pm.ResolveInfo ri = ctx.getPackageManager().resolveActivity(i, 0);
            if (ri != null && ri.activityInfo != null) return ri.activityInfo.packageName;
        } catch (Throwable ignored) {}
        return "";
    }

    /**
     * 找一个当前能读 cookie 的浏览器：**默认浏览器优先**（用户在系统里设的那个），
     * 再是已装且在跑的，最后是已装的第一个。只跟默认浏览器走，不主动挑别的。
     */
    private static String pickBrowser(Context ctx, boolean onlyAlive) {
        String def = defaultBrowserPkg(ctx);
        if (!def.isEmpty() && hasPkg(ctx, def)) {
            if (browserAlive(def)) return def;
            if (!onlyAlive) return def;
        }
        for (String pkg : BROWSERS) {
            if (!hasPkg(ctx, pkg)) continue;
            if (browserAlive(pkg)) return pkg;
        }
        return onlyAlive ? null : (def.isEmpty() ? null : def);
    }

    /** root 拉起指定浏览器，让它的 Cookies 库可读（ColorOS 把每个 App 数据隔在各自命名空间，进程不在就看不到库）。 */
    private static void wakeBrowser(String pkg) {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"/system/bin/su", "-c",
                    "monkey -p " + pkg + " -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1"});
            try { p.waitFor(5, java.util.concurrent.TimeUnit.SECONDS); } catch (Throwable t) { try { p.destroy(); } catch (Throwable ignored) {} }
            Thread.sleep(2500);
        } catch (Throwable ignored) {}
    }

    /** 关掉刚拉起的浏览器（只在本次确实由我们拉起时调用）。 */
    private static void closeBrowser(String pkg) {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"/system/bin/su", "-c",
                    "am force-stop " + pkg});
            p.waitFor();
        } catch (Throwable ignored) {}
    }

    /** 拉取移动余量。成功写 prefs（cmcc_*），返回 true。 */
    static boolean sync(Context ctx) {
        try {
            final long t0 = System.currentTimeMillis();
            SharedPreferences sp = prefs(ctx);
            String cookie = clean(sp.getString(Common.KEY_CMCC_COOKIE, ""));
            if (cookie.isEmpty()) return false;
            String csrf = fetchCsrf(cookie);
            String path = API_MARGIN + "?t=" + System.currentTimeMillis();
            String resp = req("POST", path, "{}", "application/json", cookie, csrf, null);
            String json = dec(resp.trim());
            if (json.isEmpty()) {
                // Cookie 过期（手机上 d.sid 约 24h）：从浏览器库里重读最新 cookie 再试，
                // 不比较“是否变了”——并发同步时另一个线程可能已经写入了新 cookie。
                // SystemUI 进程没有 su（/system/bin/su 不可见），续期交给 App 进程做。
                if (Common.SYSTEMUI.equals(ctx.getPackageName())) {
                    Log.w(TAG, "empty dec in systemui, 请求 App 进程续期");
                    try { Common.requestRenew(ctx, Common.RENEW_CMCC); } catch (Throwable ignored) {}
                } else {
                Log.w(TAG, "empty dec, 尝试自动续期（从浏览器重读 cookie）");
                java.util.List<String> waked = new java.util.ArrayList<>();
                try {
                    String[] r = null;
                    // 只用默认浏览器（不再遍历其它浏览器乱跳）
                    java.util.LinkedHashSet<String> order = new java.util.LinkedHashSet<>();
                    String def = defaultBrowserPkg(ctx);
                    if (!def.isEmpty() && hasPkg(ctx, def)) order.add(def);
                    else for (String b : BROWSERS) if (hasPkg(ctx, b) && browserAlive(b)) { order.add(b); break; }
                    for (String b : order) {
                        boolean alive = browserAlive(b);
                        boolean ours = false;
                        if (!alive) {
                            Log.i(TAG, "renew: 浏览器没在跑，拉起 " + b);
                            wakeBrowser(b);
                            ours = true;
                            waked.add(b);
                        }
                        r = tryBrowserRenew(ctx, b);
                        if (r != null) break;
                        if (ours) { try { closeBrowser(b); } catch (Throwable ignored) {} waked.remove(b); }
                    }
                    if (r != null) {
                        Log.i(TAG, "renew ok (cookie 已自动续期)");
                        json = r[0]; cookie = r[1]; csrf = r[2]; resp = r[3];
                        try { if (!Common.SYSTEMUI.equals(ctx.getPackageName())) pushCookieToSystemUi(ctx); } catch (Throwable ignored) {}
                    }
                } catch (Throwable t) { Log.w(TAG, "renew fail", t); }
                finally {
                    for (String w : waked) { try { closeBrowser(w); } catch (Throwable ignored) {} }
                }
                // 浏览器续期失败（如默认浏览器是 Chrome，cookie 加密读不到）：用 App 自己的 WebView 续期
                if (json.isEmpty()) {
                    try {
                        String wvCk = CmccWebView.renewBlocking(ctx, 15000);
                        if (wvCk != null && !wvCk.isEmpty() && CmccWebView.saveCookie(ctx, wvCk)) {
                            String ck2 = clean(wvCk);
                            String csrf2 = fetchCsrf(ck2);
                            String resp2 = req("POST", API_MARGIN + "?t=" + System.currentTimeMillis(),
                                    "{}", "application/json", ck2, csrf2, null);
                            String json2 = dec(resp2.trim());
                            if (!json2.isEmpty()) {
                                Log.i(TAG, "renew ok via WebView len=" + ck2.length());
                                json = json2; cookie = ck2; csrf = csrf2; resp = resp2;
                                try { pushCookieToSystemUi(ctx); } catch (Throwable ignored) {}
                            }
                        }
                    } catch (Throwable t) { Log.w(TAG, "webview renew fail", t); }
                }
                }
            }
            if (json.isEmpty()) {
                // 并发同步时可能另一个线程刚刚成功写入（cmcc_last >= t0），别把它的成功标挫折
                long last = 0L;
                try { last = Long.parseLong(prefs(ctx).getString(Common.KEY_CMCC_LAST, "0")); } catch (Throwable ignored) {}
                if (last < t0) {
                    prefs(ctx).edit().putBoolean(Common.KEY_CMCC_OK, false).apply();
                    Log.w(TAG, "empty dec (cookie 可能已过期); raw head=" + resp.substring(0, Math.min(60, resp.length())));
                } else {
                    Log.i(TAG, "empty dec but 另一线程已成功续期，忽略本次失败");
                }
                return false;
            }
            Log.i(TAG, "margin=" + json.substring(0, Math.min(240, json.length())));

            String flow = "", total = "", used = "", pct = "", voice = "";
            try {
                org.json.JSONObject root = new org.json.JSONObject(json);
                org.json.JSONObject rd = root.optJSONObject("data").optJSONObject("resultData");
                org.json.JSONObject pf = rd.optJSONObject("planRemianFlowInfo");
                org.json.JSONObject pr = pf.optJSONObject("planRemian");
                if (pr != null) {
                    flow = pr.optString("remainNum", "");
                    total = pr.optString("sumNum", "");
                    used = pr.optString("usedNum", "");
                    double t = num(total), u = num(used);
                    if (t > 0) pct = String.valueOf((int) Math.round(u * 100 / t));
                }
                org.json.JSONObject vf = rd.optJSONObject("planRemianVoiceInfo");
                if (vf != null && vf.optJSONObject("planRemian") != null)
                    voice = vf.optJSONObject("planRemian").optString("remainNum", "");
                if (total.isEmpty()) {   // 兜底：老解析
                    flow = grab(json, "planRemian", "remainNum");
                    total = grab(json, "planRemian", "sumNum");
                    voice = grab(json, "planRemianVoiceInfo", "planRemian", "remainNum");
                }
            } catch (Throwable ignored) {}

            if (flow.isEmpty() && total.isEmpty()) {
                // 解密成功但业务失败（如 {"status":400,"message":"非法请求"}）：不能当成功写空值
                long last = 0L;
                try { last = Long.parseLong(prefs(ctx).getString(Common.KEY_CMCC_LAST, "0")); } catch (Throwable ignored) {}
                if (last < t0) {
                    prefs(ctx).edit().putBoolean(Common.KEY_CMCC_OK, false).apply();
                    Log.w(TAG, "margin no data: " + json.substring(0, Math.min(160, json.length())));
                    if (Common.SYSTEMUI.equals(ctx.getPackageName())) {
                        try { Common.requestRenew(ctx, Common.RENEW_CMCC); } catch (Throwable ignored) {}
                    }
                }
                return false;
            }

            // 套餐名（GET getMainPlan）
            String pack = "";
            try {
                String pr = dec(req("GET", API_PLAN + "?t=" + System.currentTimeMillis(), null, null, cookie, csrf, null).trim());
                if (!pr.isEmpty()) {
                    org.json.JSONObject o = new org.json.JSONObject(pr).optJSONObject("object");
                    if (o != null && o.optJSONObject("resultData") != null) {
                        org.json.JSONObject rdd = o.optJSONObject("resultData");
                        pack = rdd.optString("curPlanName", rdd.optString("planName", ""));
                    }
                }
            } catch (Throwable t) { Log.w(TAG, "plan", t); }

            // 逐包明细（POST getMarginQueryInfo）
            String pkgs = "";
            try {
                String qr = dec(req("POST", API_QUERY + "?t=" + System.currentTimeMillis(), "{}", "application/json", cookie, csrf, null).trim());
                if (!qr.isEmpty()) pkgs = parsePkgs(qr);
            } catch (Throwable t) { Log.w(TAG, "query", t); }

            // 话费（GET fareBalance）
            String fee = "", owe = "", realFee = "";
            try {
                String fr = dec(req("GET", API_FARE + "?t=" + System.currentTimeMillis(), null, null, cookie, csrf, null).trim());
                if (!fr.isEmpty()) {
                    org.json.JSONObject o = new org.json.JSONObject(fr).optJSONObject("data");
                    if (o != null && o.optJSONObject("realFeeQryRsp") != null) {
                        org.json.JSONObject rfr = o.optJSONObject("realFeeQryRsp");
                        fee = rfr.optString("curFee", "");
                        owe = rfr.optString("oweFee", "");
                        realFee = rfr.optString("realFee", "");
                    }
                }
            } catch (Throwable t) { Log.w(TAG, "fare", t); }

            SharedPreferences.Editor ed = sp.edit();
            ed.putString(Common.KEY_CMCC_REMAIN, flow)
                    .putString(Common.KEY_CMCC_LAST, String.valueOf(System.currentTimeMillis()))
                    .putBoolean(Common.KEY_CMCC_OK, true);
            if (!total.isEmpty()) ed.putString(Common.KEY_CMCC_TOTAL, total + "MB");
            if (!used.isEmpty()) ed.putString(Common.KEY_CMCC_USED, used + "MB");
            if (!pct.isEmpty()) ed.putString(Common.KEY_CMCC_PCT, pct);
            if (!voice.isEmpty()) ed.putString(Common.KEY_CMCC_VOICE, voice);
            if (!pack.isEmpty()) ed.putString(Common.KEY_CMCC_PACK, pack);
            if (!pkgs.isEmpty()) ed.putString(Common.KEY_CMCC_PKGS, pkgs);
            ed.putString(Common.KEY_CMCC_BALANCE, total);
            if (!fee.isEmpty()) ed.putString(Common.KEY_CMCC_FEE, fee);
            if (!owe.isEmpty()) ed.putString(Common.KEY_CMCC_OWE, owe);
            if (!realFee.isEmpty()) ed.putString(Common.KEY_CMCC_REALFEE, realFee);
            ed.apply();
            // 记入统计快照，让「当前状态」出现移动一行（口径同联通：剩余 GB）
            try {
                double remGb = num(flow) / 1024.0;
                if (remGb > 0) StatsStore.add(ctx, "移动", remGb, fee.isEmpty() ? -1 : num(fee));
            } catch (Throwable ignored) {}
            try {
                if (!"com.android.systemui".equals(ctx.getPackageName())) pushCookieToSystemUi(ctx);
                int mask = slotsOfCmcc(ctx);
                // 双卡都是移动、登录态/手动只指定了一张 → 另一张这次不动，要把它之前的旧推送清掉（恢复手机管家原文）
                int stale = 0;
                try {
                    SharedPreferences spc = prefs(ctx);
                    if ((mask & 1) == 0 && spc.getBoolean(Common.KEY_HAS_SIM1, false)
                            && spc.getString(Common.KEY_CARRIER1, "").contains("移动")) stale |= 1;
                    if ((mask & 2) == 0 && spc.getBoolean(Common.KEY_HAS_SIM2, false)
                            && spc.getString(Common.KEY_CARRIER2, "").contains("移动")) stale |= 2;
                } catch (Throwable ignored) {}
                if (mask == 0 && stale == 0) {
                    Log.i(TAG, "skip push: 没插移动卡，数据只留在本模块");
                } else {
                    // 双卡都是移动时两个槽都要推同一份数据，否则另一行会空（双卡移动此前整两行都不显示）
                    // 话费只用 fareBalance 的 curFee；拿不到就不推话费（以前回退用了套餐总量 MB，显示成「话费 174080 元」）
                    String feeForPush = fee;
                    // flow 是 MB 的数字；≥1024 换成 GB，否则带 MB 单位
                    String flowDisp = flow;
                    if (!flowDisp.isEmpty()) {
                        try {
                            if (flowDisp.matches("[0-9]+(\\.[0-9]+)?")) {
                                double v = Double.parseDouble(flowDisp);
                                flowDisp = v >= 1024 ? String.format(java.util.Locale.US, "%.2fGB", v / 1024.0)
                                        : flowDisp + "MB";
                            }
                        } catch (Throwable ignored) {}
                    }
                    android.content.Intent b = new android.content.Intent(Common.ACTION_PUSH).setPackage(Common.SYSTEMUI);
                    if ((mask & 1) != 0) {
                        b.putExtra(Common.EXTRA_BALANCE1, feeForPush);
                        b.putExtra(Common.EXTRA_REMAIN1, flowDisp);
                    }
                    if ((mask & 2) != 0) {
                        b.putExtra(Common.EXTRA_BALANCE2, feeForPush);
                        b.putExtra(Common.EXTRA_REMAIN2, flowDisp);
                    }
                    // 清掉没改动那槽的旧值：空串让 Bar 那行回到 vivo 原文
                    if ((stale & 1) != 0) {
                        b.putExtra(Common.EXTRA_BALANCE1, "");
                        b.putExtra(Common.EXTRA_REMAIN1, "");
                    }
                    if ((stale & 2) != 0) {
                        b.putExtra(Common.EXTRA_BALANCE2, "");
                        b.putExtra(Common.EXTRA_REMAIN2, "");
                    }
                    b.putExtra(Common.EXTRA_ENABLED, true);
                    Common.sendToSystemUi(ctx, b);
                    // 同步落一份 prefs：App 里的小组件/常驻通知读的是 KEY_BALANCE/REMAIN1/2
                    try {
                        SharedPreferences.Editor ed3 = prefs(ctx).edit();
                        if ((mask & 1) != 0) {
                            ed3.putString(Common.KEY_BALANCE1, feeForPush).putString(Common.KEY_REMAIN1, flowDisp)
                                    .putString(Common.KEY_CARRIER1, "中国移动");
                        }
                        if ((mask & 2) != 0) {
                            ed3.putString(Common.KEY_BALANCE2, feeForPush).putString(Common.KEY_REMAIN2, flowDisp)
                                    .putString(Common.KEY_CARRIER2, "中国移动");
                        }
                        if ((stale & 1) != 0) {
                            ed3.putString(Common.KEY_BALANCE1, "").putString(Common.KEY_REMAIN1, "");
                        }
                        if ((stale & 2) != 0) {
                            ed3.putString(Common.KEY_BALANCE2, "").putString(Common.KEY_REMAIN2, "");
                        }
                        ed3.apply();
                    } catch (Throwable ignored) {}
                    Log.i(TAG, "pushed slots mask=" + mask + (stale != 0 ? " staleClear=" + stale : "")
                            + " balance=" + feeForPush + " remain=" + flowDisp);
                }
            } catch (Throwable ignored) {}
            try { Common.pushDataToApp(ctx); } catch (Throwable ignored) {}
            Log.i(TAG, "sync ok flow=" + flow + " voice=" + voice);
            return true;
        } catch (Throwable t) { Log.w(TAG, "sync", t); return false; }
    }

    /**
     * 移动占着的槽位掩码：bit0=卡1、bit1=卡2，0=没有移动卡。
     * 先读 CarrierSlots 写的 has_sim1/2 + carrier1/2（不依赖再次查询订阅），查不到再退回 SubscriptionManager。
     * 双卡都是移动时返回 3（两个槽都要显示移动数据）。
     */
    static int slotsOfCmcc(Context ctx) {
        int mask = 0;
        try {
            SharedPreferences sp = prefs(ctx);
            String l1 = sp.getString(Common.KEY_SLOT1_LOGIN, "");
            String l2 = sp.getString(Common.KEY_SLOT2_LOGIN, "");
            boolean auto1 = l1.isEmpty();
            boolean auto2 = l2.isEmpty();
            boolean m1 = "移动".equals(l1) || (auto1 && sp.getBoolean(Common.KEY_HAS_SIM1, false)
                    && sp.getString(Common.KEY_CARRIER1, "").contains("移动"));
            boolean m2 = "移动".equals(l2) || (auto2 && sp.getBoolean(Common.KEY_HAS_SIM2, false)
                    && sp.getString(Common.KEY_CARRIER2, "").contains("移动"));
            if ((!m1 && auto1) || (!m2 && auto2)) {
                int s = slotOfCmcc(ctx);
                if (s == 0 && auto1 && !m1) m1 = true;
                if (s == 1 && auto2 && !m2) m2 = true;
            }
            if (m1) mask |= 1;
            if (m2) mask |= 2;
        } catch (Throwable ignored) {}
        return mask;
    }

    /** 移动真正占着的卡槽：0=卡1、1=卡2、-1=本机没插移动卡（没插卡就别推通知栏，数据只留本模块）。 */
    static int slotOfCmcc(Context ctx) {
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
                if (v.contains("移动") || u.contains("MOBILE") || u.contains("CMCC")
                        || u.contains("46000") || u.contains("46002") || u.contains("46004")
                        || u.contains("46007") || u.contains("46008")) return idx;
            }
        } catch (Throwable ignored) {
        }
        return -1;
    }

    /** 解析逐包明细：planName|已用/总量|百分比，每行一个（单位 MB 转 GB）。 */
    private static String parsePkgs(String qr) {
        try {
            org.json.JSONObject root = new org.json.JSONObject(qr);
            org.json.JSONObject data = root.optJSONObject("data");
            org.json.JSONObject rd = data == null ? null : data.optJSONObject("resultData");
            if (rd == null) return "";
            org.json.JSONObject list = rd.optJSONObject("planRemianFlowList");
            if (list == null) return "";
            org.json.JSONArray flows = list.optJSONArray("planRemianFlow");
            if (flows == null) return "";
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < flows.length(); i++) {
                org.json.JSONObject f = flows.optJSONObject(i);
                if (f == null) continue;
                int flowtype = f.optInt("flowtype", 0);
                org.json.JSONArray infos = f.optJSONArray("planRemianFlowInfo");
                if (infos == null) continue;
                for (int j = 0; j < infos.length(); j++) {
                    org.json.JSONObject pi = infos.optJSONObject(j);
                    if (pi == null) continue;
                    String name = pi.optString("planName", "");
                    if (name.isEmpty()) continue;
                    org.json.JSONArray fi = pi.optJSONArray("flowInfo");
                    if (fi == null || fi.length() == 0) continue;
                    org.json.JSONObject fo = fi.optJSONObject(0);
                    if (fo == null) continue;
                    double usedMb = num(fo.optString("usedRes", "0"));
                    double totalMb = num(fo.optString("totalRes", "0"));
                    if (totalMb <= 0) continue;
                    int pct = (int) Math.round(usedMb * 100 / totalMb);
                    String line = (flowtype == 0 ? "" : "[定向] ") + name
                            + "|" + String.format(java.util.Locale.US, "%.2fG / %.2fG", usedMb / 1024, totalMb / 1024)
                            + "|" + pct + "%";
                    if (sb.length() > 0) sb.append('\n');
                    sb.append(line);
                }
            }
            return sb.toString();
        } catch (Throwable t) {
            Log.w(TAG, "parsePkgs", t);
            return "";
        }
    }

    private static double num(String v) {
        try { return Double.parseDouble(v); } catch (Throwable t) { return 0; }
    }

    /** 极简 JSON 取值：找包含给定 key 的对象里的字段（逐层定位）。 */
    private static String grab(String json, String... path) {
        try {
            int from = 0;
            for (int i = 0; i < path.length - 1; i++) {
                int p = json.indexOf("\"" + path[i] + "\"", from);
                if (p < 0) return "";
                from = p + 1;
            }
            int p = json.indexOf("\"" + path[path.length - 1] + "\"", from);
            if (p < 0) return "";
            int q = json.indexOf(':', p);
            int s = q + 1;
            while (s < json.length() && (json.charAt(s) == ' ' || json.charAt(s) == '"')) s++;
            int e = s;
            while (e < json.length() && "\",}".indexOf(json.charAt(e)) < 0) e++;
            return json.substring(s, e).trim();
        } catch (Throwable t) { return ""; }
    }
}
