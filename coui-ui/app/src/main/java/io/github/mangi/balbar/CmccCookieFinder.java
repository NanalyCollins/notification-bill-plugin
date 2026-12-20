package io.github.collins.balbar;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;

/** 移动网页登录态：从系统浏览器（vivo 系）WebView 的 Cookies 库读 wx.10086.cn 的 cookie。 */
final class CmccCookieFinder {
    static final String TAG = "BalBarCmccCk";
    private static final String[] PKGS = new String[]{
            "com.acid.browser",   // vivo 系统浏览器（app_webview）
            "com.android.chrome", // Chrome（app_chrome/Default/Cookies）
            "com.android.browser",
            "com.vivo.browser",   // app_v5_webview
            "com.tencent.mm",     // 微信内置浏览器（若曾在那登录）
            "com.quark.browser"   // app_u4_webview
    };

    private CmccCookieFinder() {}

    static boolean read(Context ctx) {
        return readWith(ctx, null);
    }

    /** 只从指定浏览器读（自动续期时用：只跟默认浏览器走）。 */
    static boolean readFrom(Context ctx, String pkg) {
        return readWith(ctx, pkg);
    }

    private static boolean readWith(Context ctx, String onlyPkg) {
        if (!new File("/system/bin/su").exists()) {
            Log.w(TAG, "no su in this process, skip cookie read");
            return false;
        }
        SharedPreferences sp = ctx.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
        File out = new File(ctx.getCacheDir(), "cmcc_cookies.db");
        try { if (out.exists()) out.delete(); } catch (Throwable ignored) {}

        boolean ok = false;
        if (onlyPkg != null && !onlyPkg.isEmpty()) {
            if (copyCookie(onlyPkg, out)) { ok = true; Log.i(TAG, "copied from " + onlyPkg); }
        } else {
            // 默认浏览器优先，其次才按 PKGS 顺序找
            String def = CmccWeb.defaultBrowserPkg(ctx);
            if (def != null && !def.isEmpty() && copyCookie(def, out)) {
                ok = true; Log.i(TAG, "copied from " + def + " (default)");
            }
            if (!ok) for (String pkg : PKGS) {
                if (pkg.equals(def)) continue;
                if (copyCookie(pkg, out)) { ok = true; Log.i(TAG, "copied from " + pkg); break; }
            }
        }
        if (!ok) { Log.w(TAG, "no browser cookie db"); return false; }
        try {
            SQLiteDatabase db = SQLiteDatabase.openDatabase(out.getAbsolutePath(), null, SQLiteDatabase.OPEN_READONLY);
            StringBuilder sb = new StringBuilder();
            java.util.HashSet<String> seen = new java.util.HashSet<String>();
            // 有些浏览器（Chrome 系）把值放在 encrypted_value 里、value 为空：优先 value，空则取 encrypted_value 的原始字节
            Cursor c = db.rawQuery(
                    "select host_key,name,value,encrypted_value from cookies where host_key like '%10086.cn%'"
                            + " and (length(value)>0 or length(encrypted_value)>0) order by host_key,name", null);
            // 只要 wx.10086.cn 自己的 cookie：带 `.10086.cn` 的通用域名 cookie（gdp_* / cmccssotoken 之类）
            // 一路改名后会变成 9e4e5fa7244c6b6e_gdp_cs1，堆在请求头里能把接口挤 400/HTML
            StringBuilder fallback = new StringBuilder();
            while (c.moveToNext()) {
                String h = c.getString(0), n = c.getString(1), v = c.getString(2);
                if (v == null || v.isEmpty()) {
                    try {
                        byte[] ev = c.getBlob(3);
                        if (ev != null && ev.length > 0) {
                            // Chrome 系会用 v10/v11（AES-GCM，钥匙在 Keystore）加密 cookie，解不了就跳过
                            if (ev.length >= 3 && (ev[0] == 'v' && (ev[1] == '1' || ev[1] == '0'))
                                    && (ev[2] == '0' || ev[2] == '1')) {
                                continue;
                            }
                            v = new String(ev, "ISO-8859-1");
                        }
                    } catch (Throwable ignored) {}
                }
                if (n == null || v == null || v.isEmpty()) continue;
                boolean isWx = h != null && h.startsWith("wx.10086.cn");
                if (!isWx) {
                    if (fallback.length() < 2000 && fallback.indexOf(n + "=") < 0) {
                        if (fallback.length() > 0) fallback.append("; ");
                        fallback.append(n).append('=').append(v);
                    }
                    continue;
                }
                if (!seen.add(n)) continue;
                if (sb.length() > 0) sb.append("; ");
                sb.append(n).append('=').append(v);
            }
            if (sb.length() == 0) sb.append(fallback);
            c.close(); db.close();
            String ck = sb.toString();
            // vivo 浏览器等未必带 riskToken（只有短信登录流程才要），有 d.sid 登录态就能拉余量
            boolean hasLogin = ck.contains("d.sid=") || ck.contains("riskToken=") || ck.contains("_zw_");
            if (ck.length() < 40 || !hasLogin) { Log.w(TAG, "cookie incomplete len=" + ck.length()); return false; }
            sp.edit().putString(Common.KEY_CMCC_COOKIE, ck).apply();
            Log.i(TAG, "cmcc cookie saved len=" + ck.length());
            return true;
        } catch (Throwable t) { Log.w(TAG, "parse fail", t); return false; }
    }

    private static boolean copyCookie(String pkg, File out) {
        try {
            String o = out.getAbsolutePath();
            // 各家 WebView 的库目录名不一样：app_webview（原生/Chrome系）、app_chrome（Chrome）、
            // app_v5_webview（vivo 浏览器）、app_u4_webview（夸克）……统一用通配找，别写死。
            // 注意：路径里不能套单引号，否则 $P 不会展开。
            String cmd = "P=$(pidof " + pkg + " | awk '{print $1}');"
                    + "for R in /proc/$P/root/data/user/0/" + pkg
                    + " /proc/$P/root/data/data/" + pkg
                    + " /data/user/0/" + pkg
                    + " /data/data/" + pkg
                    + " /data/user_de/0/" + pkg
                    + "; do "
                    + "  for F in $R/*/Default/Cookies $R/*/Default/Network/Cookies; do "
                    + "    if [ -s \"$F\" ]; then cp -f \"$F\" " + o + " && break 2; fi; "
                    + "  done; "
                    + "done; "
                    + "[ -s " + o + " ] && chmod 666 " + o + "; "
                    + "echo P=$P; ls -l " + o + " 2>&1";
            Process p = Runtime.getRuntime().exec(new String[]{"/system/bin/su", "-c", cmd});
            String log = readAll(p.getInputStream()) + readAll(p.getErrorStream());
            p.waitFor();
            boolean ok = out.exists() && out.length() > 0;
            if (!ok) Log.w(TAG, "copy fail " + pkg + " :: " + log.trim());
            return ok;
        } catch (Throwable t) { Log.w(TAG, "copy fail " + pkg, t); return false; }
    }

    private static String readAll(java.io.InputStream in) {
        if (in == null) return "";
        try {
            StringBuilder sb = new StringBuilder();
            BufferedReader r = new BufferedReader(new InputStreamReader(in));
            String line;
            while ((line = r.readLine()) != null) sb.append(line).append('\n');
            r.close();
            return sb.toString();
        } catch (Throwable t) { return ""; }
    }
}
