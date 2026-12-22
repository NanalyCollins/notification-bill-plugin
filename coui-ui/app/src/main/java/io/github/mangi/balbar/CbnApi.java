package io.github.collins.balbar;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.crypto.Cipher;

/**
 * 广电（中国广电）小程序接口客户端。
 * 逆向自微信小程序包：网关 https://wx.10099.com.cn/contact-web/api
 * 签名：参数含 timestamp/v=w0050，按 key 排序拼 k=v&... 取 md5 → 请求头 Access
 * 请求体：{"data": base64(RSA_PKCS1v15(encodeURIComponent(json)))}
 * 登录：/login/getVerifyCode → /login/gwLogin → sessionId；查询：/busi/qryUserInfo
 */
final class CbnApi {
    static final String TAG = "BalBarCbn";
    static final String BASE = "https://wx.10099.com.cn/contact-web/api";
    static final String CHANNEL = "cd_20220516_173041";
    static final String PUB =
        "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEA4QJmWsYFtBbd/yoySbBAy7pBbfrgHr2SGSOGoBukd65IUqQ9uWhvzCN9r0nWESIXWW6FR2A5adHUFFeETucXGjU61BZxbLLf0ARL4F1NkkFMUF/D3GMY401+6TK8jVMxy4vLb6EKzlyZaI8jKBJ9jh0HMli6U7JHydsXstGRUnyx8Mu11bJ3+ZMUcKe51Zi+85Ez756EdZhGTXSY7pUAvh8/0Fea6mtsOs9OLMHbGMKAOE0alN1QdfqE3QMKgB58MVwlPY7uljelSocjNxCIS58CLvu1iWFrLvsCp8t3DavyA1OD/PPcXRrNLYZgzG5304/LAqfurOpU35AaB5tOnwIDAQAB";

    private static android.os.Handler sHandler;
    private static boolean sRunning;
    private static Runnable sTick;
    /** single-flight：在飞时重复触发直接跳过，避免并发 sync 互相覆盖 prefs。 */
    private static final AtomicBoolean sInFlight = new AtomicBoolean(false);
    /** 响应体硬上限，防异常/被劫持响应把 SystemUI 内存打满。 */
    private static final int MAX_RESP = 2 * 1024 * 1024;

    private CbnApi() {}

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

    /** 定时拉取（SystemUI 进程常驻，不被冻结）。 */
    static void schedule(final Context ctx) {
        if (sRunning) return;
        sRunning = true;
        if (sHandler == null) sHandler = new android.os.Handler(android.os.Looper.getMainLooper());
        final Runnable tick = new Runnable() {
            @Override public void run() {
                boolean auto = true;
                String sid = "";
                try {
                    SharedPreferences sp = prefs(ctx);
                    auto = sp.getBoolean(Common.KEY_AUTO_ON, true);
                    sid = sp.getString(Common.KEY_CBN_SESSION, "");
                } catch (Throwable ignored) {}
                if (!auto || sid == null || sid.isEmpty()) {
                    sHandler.postDelayed(this, intervalMs(ctx));
                    return;
                }
                final Runnable self = this;
                new Thread(new Runnable() { @Override public void run() {
                    int st = 0;
                    try { st = syncStatus(ctx); } catch (Throwable ignored) {}
                    long delay = intervalMs(ctx);
                    if (st < 0) {
                        // 已有 sync 在飞：不算失败、不计退避，1 分钟后再看
                        delay = Math.min(delay, 60 * 1000L);
                    } else if (st == 0) {
                        // 连续失败指数退避（5→10→20→30 分钟封顶，对齐移动 CmccWeb），
                        // session 过期时不再每 5 分钟无限重试。计数持久化，重启不归零。
                        int fail = 1;
                        try {
                            SharedPreferences spf = prefs(ctx);
                            fail = spf.getInt("cbn_fail_n", 0) + 1;
                            spf.edit().putInt("cbn_fail_n", fail).apply();
                        } catch (Throwable ignored) {}
                        long backoff = 5L * 60 * 1000L * (1L << Math.min(fail - 1, 3));
                        delay = Math.min(delay, Math.min(backoff, 30L * 60 * 1000L));
                    } else {
                        try { prefs(ctx).edit().putInt("cbn_fail_n", 0).apply(); }
                        catch (Throwable ignored) {}
                    }
                    if (sTick == self) sHandler.postDelayed(self, delay);
                }}, "balbar-cbn").start();
            }
        };
        sTick = tick;
        // 首 tick 只等几秒：重启/首次后别等满一个间隔才同步（三家错开，广电 4 秒）。
        // 后续仍走 tick 内的 interval/退避排程，不受影响。
        sHandler.postDelayed(tick, 4000L);
    }

    static void restart(final Context ctx) {
        try { if (sHandler != null) sHandler.removeCallbacksAndMessages(null); } catch (Throwable ignored) {}
        sRunning = false;
        schedule(ctx);
    }

    /** App 侧调用：把 session 配置推给 SystemUI（只在变化时推，避免回环）。 */
    static void pushSessionToSystemUi(Context ctx) {
        try {
            SharedPreferences sp = prefs(ctx);
            String sid = sp.getString(Common.KEY_CBN_SESSION, "");
            if (sid == null) sid = "";
            int iv = sp.getInt(Common.KEY_API_INTERVAL2, sp.getInt(Common.KEY_API_INTERVAL, Common.DEFAULT_API_INTERVAL));
            String sig = sid.hashCode() + "|" + iv;
            if (sig.equals(sp.getString("cbn_pushed_sig", ""))) return;
            Intent i = new Intent(Common.ACTION_PUSH).setPackage(Common.SYSTEMUI);
            i.putExtra(Common.EXTRA_CBN_SESSION, sid);
            i.putExtra(Common.EXTRA_API_INTERVAL2, iv);
            ctx.sendBroadcast(i);
            sp.edit().putString("cbn_pushed_sig", sig).apply();
            Log.i(TAG, "pushed cbn session to SystemUI len=" + sid.length() + " interval=" + iv);
        } catch (Throwable t) { Log.w(TAG, "push session fail", t); }
    }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
    }

    private static String dstr(Map<String, Object> m, boolean nested) {
        if (m == null) return "";
        List<String> keys = new ArrayList<String>(m.keySet());
        Collections.sort(keys);
        StringBuilder sb = new StringBuilder();
        for (String k : keys) {
            Object v = m.get(k);
            if (v == null) continue;
            if (v instanceof Map && !nested) {
                if (sb.length() > 0) sb.append('&');
                sb.append(k).append('=').append(dstr((Map<String, Object>) v, true));
            } else if (!(v instanceof Map) && !(v instanceof List) && !String.valueOf(v).isEmpty()) {
                if (sb.length() > 0) sb.append('&');
                sb.append(k).append('=').append(String.valueOf(v));
            }
        }
        return sb.toString();
    }

    private static String md5(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] d = md.digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Throwable t) { return ""; }
    }

    private static String b64(byte[] b) {
        return android.util.Base64.encodeToString(b, android.util.Base64.NO_WRAP);
    }

    private static byte[] unb64(String s) {
        return android.util.Base64.decode(s, android.util.Base64.DEFAULT);
    }

    /** 对应小程序 encryptLong：按 244 字符分段 RSA 加密后拼接（JS 是 hex 拼接再 base64，等价于字节拼接）。 */
    private static String rsa(String plain) throws Exception {
        PublicKey key = KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(unb64(PUB)));
        Cipher c = Cipher.getInstance("RSA/ECB/PKCS1Padding");
        c.init(Cipher.ENCRYPT_MODE, key);
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        int max = 244;
        for (int i = 0; i < plain.length(); i += max) {
            int end = Math.min(plain.length(), i + max);
            out.write(c.doFinal(plain.substring(i, end).getBytes("UTF-8")));
            c.init(Cipher.ENCRYPT_MODE, key);
        }
        return b64(out.toByteArray());
    }

    /** 宽松 JSON 取值（不用 org.json 以避开 stub） */
    private static String jsonStr(String s, String key) {
        if (s == null) return null;
        int i = s.indexOf("\"" + key + "\"");
        if (i < 0) return null;
        i = s.indexOf(':', i + key.length() + 2);
        if (i < 0) return null;
        i++;
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
        if (i >= s.length()) return null;
        if (s.charAt(i) == '\"') {
            int j = s.indexOf('\"', i + 1);
            return j < 0 ? null : s.substring(i + 1, j);
        }
        int j = i;
        while (j < s.length() && ",}".indexOf(s.charAt(j)) < 0) j++;
        return s.substring(i, j).trim();
    }

    /**
     * 在目标对象范围内取值：先 JSONObject 递归找同时含 anchorKeys 的对象，
     * 只从那个对象里读 key，避免 jsonStr 抓到全文第一个同名键（嵌套里同名键串值）。
     * JSON 解析失败或找不到锚点对象时退回 jsonStr 全文匹配（保持旧行为兜底）。
     */
    private static org.json.JSONObject scopedObj(String s, String... anchorKeys) {
        try {
            return findObj(new org.json.JSONObject(s), anchorKeys);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static org.json.JSONObject findObj(Object node, String... anchorKeys) {
        if (node instanceof org.json.JSONObject) {
            org.json.JSONObject o = (org.json.JSONObject) node;
            boolean all = true;
            for (String k : anchorKeys) if (!o.has(k) || o.isNull(k)) { all = false; break; }
            if (all) return o;
            Iterator<String> keys = o.keys();
            while (keys.hasNext()) {
                org.json.JSONObject hit = findObj(o.opt(keys.next()), anchorKeys);
                if (hit != null) return hit;
            }
        } else if (node instanceof org.json.JSONArray) {
            org.json.JSONArray a = (org.json.JSONArray) node;
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject hit = findObj(a.opt(i), anchorKeys);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private static String objStr(org.json.JSONObject o, String key) {
        if (o == null || !o.has(key) || o.isNull(key)) return null;
        String v = o.optString(key, "");
        return v.isEmpty() ? null : v;
    }

    private static String scopedStr(String s, String key, String... anchorKeys) {
        org.json.JSONObject o = scopedObj(s, anchorKeys);
        if (o != null) return objStr(o, key);
        return jsonStr(s, key);
    }

    private static String post(String path, Map<String, Object> params, String session) throws Exception {
        Map<String, Object> p = new TreeMap<String, Object>(params);
        p.put("timestamp", String.valueOf(System.currentTimeMillis()));
        p.put("v", "w0050");
        String access = md5(dstr(p, false));
        String body;
        if (path.contains("/insert") || path.contains("/getChannelInfo")) {
            StringBuilder sb = new StringBuilder("{");
            for (Iterator<Map.Entry<String, Object>> it = p.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<String, Object> e = it.next();
                if (sb.length() > 1) sb.append(',');
                sb.append('"').append(e.getKey()).append("\":\"").append(e.getValue()).append('"');
            }
            body = sb.append('}').toString();
        } else {
            StringBuilder js = new StringBuilder("{");
            for (Iterator<Map.Entry<String, Object>> it = p.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<String, Object> e = it.next();
                if (js.length() > 1) js.append(',');
                js.append('"').append(e.getKey()).append("\":\"").append(e.getValue()).append('"');
            }
            js.append('}');
            // encodeURIComponent：保留 !'()*-._~ 和字母数字
            String enc = URLEncoderCompat(js.toString());
            body = "{\"data\":\"" + rsa(enc) + "\"}";
        }
        HttpURLConnection c = (HttpURLConnection) new URL(BASE + path).openConnection();
        c.setRequestMethod("POST");
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("Access", access);
        if (session != null && !session.isEmpty()) c.setRequestProperty("Session", session);
        c.setRequestProperty("User-Agent", "Mozilla/5.0 MicroMessenger/8.0.50 miniProgram");
        try {
            OutputStream os = c.getOutputStream();
            os.write(body.getBytes("UTF-8"));
            os.close();
            int code = c.getResponseCode();
            // HTTP>=400 读 errorStream 保留错误体（旧写法 getInputStream 直接抛、错误信息丢失）
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            String resp = readLimited(in);
            if (code >= 400) {
                String head = resp.length() > 500 ? resp.substring(0, 500) : resp;
                throw new IOException("HTTP " + code + ": " + head);
            }
            return resp;
        } finally {
            c.disconnect();
        }
    }

    /** 读完整响应（上限 MAX_RESP），超限抛 IOException 中断；流在本方法内关闭。 */
    private static String readLimited(InputStream in) throws IOException {
        if (in == null) return "";
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            int total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > MAX_RESP) {
                    throw new IOException("response too large > " + MAX_RESP + " bytes");
                }
                bo.write(buf, 0, n);
            }
            return bo.toString("UTF-8");
        } finally {
            try { in.close(); } catch (Throwable ignored) {}
        }
    }

    private static String URLEncoderCompat(String s) throws Exception {
        StringBuilder sb = new StringBuilder();
        byte[] b = s.getBytes("UTF-8");
        for (byte x : b) {
            int c = x & 0xff;
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                    || "!'()*-._~".indexOf(c) >= 0) {
                sb.append((char) c);
            } else {
                sb.append(String.format("%%%02X", c));
            }
        }
        return sb.toString();
    }

    static boolean sendCode(String phone) {
        try {
            Map<String, Object> p = new TreeMap<String, Object>();
            p.put("recieveNum", phone);
            p.put("channelId", CHANNEL);
            p.put("type", "1");
            String r = post("/login/getVerifyCode", p, null);
            Log.i(TAG, "sendCode status=" + jsonStr(r, "status") + " len=" + r.length());
            return r.contains("\"status\":\"000000\"");
        } catch (Throwable t) {
            Log.w(TAG, "sendCode fail", t);
            return false;
        }
    }

    static boolean login(Context ctx, String phone, String code) {
        try {
            Map<String, Object> p = new TreeMap<String, Object>();
            p.put("loginPhone", phone);
            p.put("loginPassWord", code);
            p.put("channelId", CHANNEL);
            p.put("loginType", "1");
            p.put("channelType", "1");
            String r = post("/login/gwLogin", p, null);
            String sid = scopedStr(r, "sessionId", "sessionId");
            Log.i(TAG, "login status=" + jsonStr(r, "status")
                    + " sidLen=" + (sid == null ? 0 : sid.length()));
            if (sid == null || sid.isEmpty()) return false;
            prefs(ctx).edit().putString(Common.KEY_CBN_SESSION, sid).putString(Common.KEY_CBN_PHONE, phone).apply();
            pushSessionToSystemUi(ctx);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "login fail", t);
            return false;
        }
    }

    /** 逐包明细：/busi/qryUserRes → userResList（itemTypeCode=3 流量）：discntName|已用GB/总量GB|百分比 */
    static String fetchPkgs(Context ctx, SharedPreferences sp, String sid) {
        try {
            String phone = sp.getString(Common.KEY_CBN_PHONE, "");
            if (phone == null || phone.isEmpty()) return null;
            Map<String, Object> p = new TreeMap<String, Object>();
            p.put("channelId", CHANNEL);
            p.put("sessionId", sid);
            p.put("accessNum", phone);
            String r = post("/busi/qryUserRes", p, sid);
            org.json.JSONObject root = new org.json.JSONObject(r);
            org.json.JSONObject data = root.optJSONObject("data");
            if (data == null) return null;
            org.json.JSONObject bean = data.optJSONObject("intfResultBean");
            if (bean == null) return null;
            org.json.JSONArray arr = bean.optJSONArray("userResList");
            if (arr == null) return null;
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < arr.length(); i++) {
                org.json.JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                if (!"3".equals(o.optString("itemTypeCode", ""))) continue;
                String name = o.optString("discntName", "");
                if (name.isEmpty()) continue;
                double total = num(o.optString("highFee", "0")) / 1048576.0;
                double used = num(o.optString("addupValue", "0")) / 1048576.0;
                if (total <= 0) continue;
                int pct = (int) Math.round(used * 100 / total);
                String line = name + "|" + String.format(java.util.Locale.US, "%.2fG / %.2fG", used, total) + "|" + pct + "%";
                if (sb.length() > 0) sb.append('\n');
                sb.append(line);
            }
            return sb.toString();
        } catch (Throwable t) {
            Log.w(TAG, "fetchPkgs fail", t);
            return null;
        }
    }

    private static double num(String v) {
        try { return Double.parseDouble(v); } catch (Throwable t) { return 0; }
    }

    /** 用已存 session 拉广电余量；成功写入 卡2（广电）并推送。 */
    /** 广电占着的槽位掩码：bit0=卡1、bit1=卡2、0=没有广电卡；首页指定了登录态就按指定。 */
    static int slotsOfCbn(Context ctx) {
        int mask = 0;
        try {
            SharedPreferences sp = prefs(ctx);
            String l1 = sp.getString(Common.KEY_SLOT1_LOGIN, "");
            String l2 = sp.getString(Common.KEY_SLOT2_LOGIN, "");
            boolean auto1 = l1.isEmpty();
            boolean auto2 = l2.isEmpty();
            boolean m1 = "广电".equals(l1) || (auto1 && sp.getBoolean(Common.KEY_HAS_SIM1, false)
                    && sp.getString(Common.KEY_CARRIER1, "").contains("广电"));
            boolean m2 = "广电".equals(l2) || (auto2 && sp.getBoolean(Common.KEY_HAS_SIM2, false)
                    && sp.getString(Common.KEY_CARRIER2, "").contains("广电"));
            if ((!m1 && auto1) || (!m2 && auto2)) {
                int s = slotOfCbn(ctx);
                if (s == 0 && auto1 && !m1) m1 = true;
                if (s == 1 && auto2 && !m2) m2 = true;
            }
            if (m1) mask |= 1;
            if (m2) mask |= 2;
        } catch (Throwable ignored) {}
        return mask;
    }

    /** 广电真正占着的卡槽：0=卡1、1=卡2、-1=本机没插广电卡（没插卡就不推通知栏）。 */
    static int slotOfCbn(Context ctx) {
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
                if (v.contains("广电") || u.contains("CBN") || u.contains("10099")
                        || u.contains("46015")) return idx;
            }
        } catch (Throwable ignored) {
        }
        return -1;
    }

    /** 成功返回 true；已有 sync 在飞时直接跳过并返回 false。 */
    static boolean sync(Context ctx) {
        return syncStatus(ctx) == 1;
    }

    /**
     * single-flight 入口：1=成功，0=失败，-1=已有 sync 在飞被跳过。
     * sync 内部只调 fetchPkgs、不递归调 sync，不会自锁。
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
        SharedPreferences sp = prefs(ctx);
        String sid = sp.getString(Common.KEY_CBN_SESSION, "");
        if (sid == null || sid.isEmpty()) {
            sp.edit().putBoolean(Common.KEY_CBN_OK, false).apply();
            return false;
        }
        try {
            Map<String, Object> p = new TreeMap<String, Object>();
            p.put("channelId", CHANNEL);
            p.put("sessionId", sid);
            String r = post("/busi/qryUserInfo", p, sid);
            // 只在含 finBalance 的目标对象里取值，别抓全文第一个同名键（flow/voice 等嵌套同名会串）
            org.json.JSONObject qo = scopedObj(r, "finBalance", "flow");
            if (qo == null) qo = scopedObj(r, "finBalance");
            String bal = qo != null ? objStr(qo, "finBalance") : jsonStr(r, "finBalance");
            String flow = qo != null ? objStr(qo, "flow") : jsonStr(r, "flow");
            String pack = qo != null ? objStr(qo, "packName") : jsonStr(r, "packName");
            if (bal == null || flow == null) {
                sp.edit().putBoolean(Common.KEY_CBN_OK, false).apply();
                Log.w(TAG, "qry no data bal=" + (bal != null) + " flow=" + (flow != null)
                        + " len=" + (r == null ? 0 : r.length()));
                return false;
            }
            double gb = Double.parseDouble(flow) / 1048576.0;   // KB -> GB
            String rem = String.format(java.util.Locale.US, "%.2fGB", gb);
            String all = qo != null ? objStr(qo, "flowAll") : jsonStr(r, "flowAll");
            String used = qo != null ? objStr(qo, "flowUserd") : jsonStr(r, "flowUserd");
            String voice = qo != null ? objStr(qo, "voice") : jsonStr(r, "voice");
            String usedTxt = "", totalTxt = "", pctTxt = "";
            try {
                if (all != null && used != null) {
                    double t = Double.parseDouble(all) / 1048576.0;
                    double u = Double.parseDouble(used) / 1048576.0;
                    totalTxt = String.format(java.util.Locale.US, "%.2fGB", t);
                    usedTxt = String.format(java.util.Locale.US, "%.2fGB", u);
                    int pct = t > 0 ? (int) Math.round(u * 100 / t) : 0;
                    pctTxt = pct + "%";
                }
            } catch (Throwable ignored) {}
            SharedPreferences.Editor ed = sp.edit();
            int maskCbn = slotsOfCbn(ctx);
            if ((maskCbn & 1) != 0) {
                ed.putString(Common.KEY_BALANCE1, bal);
                ed.putString(Common.KEY_REMAIN1, rem);
                if (sp.getString(Common.KEY_CARRIER1, "").isEmpty()) {
                    ed.putString(Common.KEY_CARRIER1, "中国广电");
                }
            }
            if ((maskCbn & 2) != 0) {
                ed.putString(Common.KEY_BALANCE2, bal);
                ed.putString(Common.KEY_REMAIN2, rem);
                if (sp.getString(Common.KEY_CARRIER2, "").isEmpty()) {
                    ed.putString(Common.KEY_CARRIER2, "中国广电");
                }
            }
            int staleCbn = Common.staleOtherMask(ctx, maskCbn, "广电");
            if ((staleCbn & 1) != 0) ed.putString(Common.KEY_BALANCE1, "").putString(Common.KEY_REMAIN1, "");
            if ((staleCbn & 2) != 0) ed.putString(Common.KEY_BALANCE2, "").putString(Common.KEY_REMAIN2, "");
            ed.putString(Common.KEY_CBN_MSG, "话费 " + bal + " ｜ 流量 " + rem + (pack == null ? "" : " ｜ " + pack));
            ed.putString(Common.KEY_CBN_LAST, String.valueOf(System.currentTimeMillis()));
            ed.putBoolean(Common.KEY_CBN_OK, true);
            if (!usedTxt.isEmpty()) ed.putString(Common.KEY_CBN_USED, usedTxt);
            if (!totalTxt.isEmpty()) ed.putString(Common.KEY_CBN_TOTAL, totalTxt);
            if (!pctTxt.isEmpty()) ed.putString(Common.KEY_CBN_PCT, pctTxt);
            if (voice != null) ed.putString(Common.KEY_CBN_VOICE, voice);
            if (pack != null) ed.putString(Common.KEY_CBN_PACK, pack);
            try {
                String pk = fetchPkgs(ctx, sp, sid);
                if (pk != null && !pk.isEmpty()) ed.putString(Common.KEY_CBN_PKGS, pk);
            } catch (Throwable ignored) {}
            ed.apply();
            try { StatsStore.add(ctx, "广电", StatsStore.num(rem), StatsStore.num(bal)); } catch (Throwable ignored) {}
            try { BalbarWidget.updateAll(ctx); } catch (Throwable ignored) {}
            try { KeepAlive.updateNotif(ctx); } catch (Throwable ignored) {}
            try { Notify.check(ctx); } catch (Throwable ignored) {}
            // 推给 SystemUI 更新面板（推给所有广电占着的卡槽；没插广电卡就不推）
            if (maskCbn == 0 && staleCbn == 0) {
                Log.i(TAG, "skip push: 没插广电卡，数据只留在本模块");
            } else {
                Intent i = new Intent(Common.ACTION_PUSH).setPackage(Common.SYSTEMUI);
                if ((maskCbn & 1) != 0) {
                    i.putExtra(Common.EXTRA_BALANCE1, bal);
                    i.putExtra(Common.EXTRA_REMAIN1, rem);
                }
                if ((maskCbn & 2) != 0) {
                    i.putExtra(Common.EXTRA_BALANCE2, bal);
                    i.putExtra(Common.EXTRA_REMAIN2, rem);
                }
                if ((staleCbn & 1) != 0) {
                    i.putExtra(Common.EXTRA_BALANCE1, "");
                    i.putExtra(Common.EXTRA_REMAIN1, "");
                }
                if ((staleCbn & 2) != 0) {
                    i.putExtra(Common.EXTRA_BALANCE2, "");
                    i.putExtra(Common.EXTRA_REMAIN2, "");
                }
                i.putExtra(Common.EXTRA_ENABLED, true);
                Common.sendToSystemUi(ctx, i);
                Log.i(TAG, "pushed slots mask=" + maskCbn + " fee=" + bal + " flow=" + rem);
            }
            if (!"com.android.systemui".equals(ctx.getPackageName())) pushSessionToSystemUi(ctx);
            try { Common.pushDataToApp(ctx); } catch (Throwable ignored) {}
            try { Common.pushDataToSystemUi(ctx); } catch (Throwable ignored) {}
            Log.i(TAG, "sync ok fee=" + bal + " flow=" + rem + " pack=" + pack);
            return true;
        } catch (Throwable t) {
            sp.edit().putBoolean(Common.KEY_CBN_OK, false).apply();
            Log.w(TAG, "sync fail", t);
            return false;
        }
    }
}
