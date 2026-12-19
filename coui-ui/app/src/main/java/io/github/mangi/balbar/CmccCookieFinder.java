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
            "com.acid.browser",   // vivo 系统浏览器
            "com.vivo.browser",
            "com.tentcent.mm",    // 微信内置浏览器（若曾在那登录）
            "com.quark.browser"
    };

    private CmccCookieFinder() {}

    static boolean read(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
        File out = new File(ctx.getCacheDir(), "cmcc_cookies.db");
        try { if (out.exists()) out.delete(); } catch (Throwable ignored) {}

        boolean ok = false;
        for (String pkg : PKGS) {
            if (copyCookie(pkg, out)) { ok = true; Log.i(TAG, "copied from " + pkg); break; }
        }
        if (!ok) { Log.w(TAG, "no browser cookie db"); return false; }
        try {
            SQLiteDatabase db = SQLiteDatabase.openDatabase(out.getAbsolutePath(), null, SQLiteDatabase.OPEN_READONLY);
            StringBuilder sb = new StringBuilder();
            java.util.HashSet<String> seen = new java.util.HashSet<String>();
            Cursor c = db.rawQuery("select host_key,name,value from cookies where host_key like '%10086.cn%' and length(value)>0 order by host_key,name", null);
            // 只要 wx.10086.cn 自己的 cookie：带 `.10086.cn` 的通用域名 cookie（gdp_* / cmccssotoken 之类）
            // 一路改名后会变成 9e4e5fa7244c6b6e_gdp_cs1，堆在请求头里能把接口挤 400/HTML
            StringBuilder fallback = new StringBuilder();
            while (c.moveToNext()) {
                String h = c.getString(0), n = c.getString(1), v = c.getString(2);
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
            if (ck.length() < 40 || !ck.contains("riskToken")) { Log.w(TAG, "cookie incomplete len=" + ck.length()); return false; }
            sp.edit().putString(Common.KEY_CMCC_COOKIE, ck).apply();
            Log.i(TAG, "cmcc cookie saved len=" + ck.length());
            return true;
        } catch (Throwable t) { Log.w(TAG, "parse fail", t); return false; }
    }

    private static boolean copyCookie(String pkg, File out) {
        try {
            String o = out.getAbsolutePath();
            String cmd = "P=$(pidof " + pkg + " | awk '{print $1}');"
                    + "cp -f /proc/$P/root/data/user/0/" + pkg + "/app_webview/Default/Cookies '" + o + "' 2>/dev/null"
                    + " || cp -f /data/user/0/" + pkg + "/app_webview/Default/Cookies '" + o + "' 2>/dev/null"
                    + " || cp -f /data/data/" + pkg + "/app_webview/Default/Cookies '" + o + "' 2>/dev/null"
                    + " || cp -f /data/user_de/0/" + pkg + "/app_webview/Default/Cookies '" + o + "' 2>/dev/null"
                    + " || cp -f /proc/$P/root/data/data/" + pkg + "/app_webview/Default/Cookies '" + o + "' 2>/dev/null;"
                    + "[ -s '" + o + "' ] && chmod 666 '" + o + "';"
                    + "echo P=$P; ls -l '" + o + "' 2>&1";
            Process p = Runtime.getRuntime().exec(new String[]{"/system/bin/su", "-c", cmd});
            readAll(p.getInputStream()); readAll(p.getErrorStream());
            p.waitFor();
            return out.exists() && out.length() > 0;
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
