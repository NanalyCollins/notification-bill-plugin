package io.github.collins.balbar;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 「检查更新」。优先用 GitHub 网页的 releases/latest 302 跳转取最新 tag，
 * 绕开 api.github.com 未认证 60 次/小时/IP 的限流（之前一直 403 就是这个）。
 * 取不到时再退回 API，并解析 tag_name。
 */
final class Updater {
    private static final String TAG = "BalBarUpdater";
    private static final String REDIRECT =
            "https://github.com/NanalyCollins/notification-bill-plugin/releases/latest";
    private static final String API =
            "https://api.github.com/repos/NanalyCollins/notification-bill-plugin/releases/latest";

    private Updater() {
    }

    static void check(final Context ctx) {
        final Context app = ctx.getApplicationContext();
        final Handler h = new Handler(Looper.getMainLooper());
        new Thread(new Runnable() {
            @Override
            public void run() {
                String msg;
                try {
                    String tag = latestTagByRedirect();
                    if (tag == null || tag.isEmpty()) tag = latestTagByApi();
                    String cur = "";
                    try {
                        cur = app.getPackageManager().getPackageInfo(app.getPackageName(), 0).versionName;
                    } catch (Throwable t) {
                    }
                    if (tag == null || tag.isEmpty()) {
                        msg = "检查更新失败：无法获取版本";
                    } else if (cur != null && cmpVersion(tag.replace("v", ""), cur) <= 0) {
                        msg = "已是最新版本（" + cur + "）";
                    } else {
                        msg = "发现新版本 " + tag + "（当前 " + (cur == null ? "" : cur) + "）";
                    }
                } catch (Throwable t) {
                    msg = "检查更新失败：" + t.getMessage();
                }
                Log.i(TAG, msg);
                final String fm = msg;
                h.post(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            Toast.makeText(app, fm, Toast.LENGTH_LONG).show();
                        } catch (Throwable t) {
                        }
                    }
                });
            }
        }, "ui-update-check").start();
    }

    /** 语义化比较 a、b（点分数字）；a>b 返回 >0，相等 0，a<b <0。 */
    private static int cmpVersion(String a, String b) {
        try {
            String[] x = a.replaceAll("[^0-9.]", "").split("\\.");
            String[] y = b.replaceAll("[^0-9.]", "").split("\\.");
            int n = Math.max(x.length, y.length);
            for (int i = 0; i < n; i++) {
                int xi = i < x.length && !x[i].isEmpty() ? Integer.parseInt(x[i]) : 0;
                int yi = i < y.length && !y[i].isEmpty() ? Integer.parseInt(y[i]) : 0;
                if (xi != yi) return xi - yi;
            }
        } catch (Throwable t) {
        }
        return a.compareToIgnoreCase(b);
    }

    /** 302 跳转法：GET /releases/latest，不自动跟随，从 Location 取 /releases/tag/<tag>。 */
    private static String latestTagByRedirect() {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(REDIRECT).openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            c.setRequestProperty("User-Agent", "balbar");
            int code = c.getResponseCode();
            String loc = c.getHeaderField("Location");
            Log.i(TAG, "redirect code=" + code + " loc=" + loc);
            if (loc != null) {
                int i = loc.indexOf("/releases/tag/");
                if (i >= 0) {
                    String tag = loc.substring(i + "/releases/tag/".length()).trim();
                    int q = tag.indexOf('?');
                    if (q >= 0) tag = tag.substring(0, q);
                    return tag;
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "redirect fail", t);
        } finally {
            if (c != null) c.disconnect();
        }
        return null;
    }

    /** 退路：api.github.com 解析 tag_name（可能被限流）。 */
    private static String latestTagByApi() {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(API).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            c.setRequestProperty("Accept", "application/vnd.github+json");
            c.setRequestProperty("User-Agent", "balbar");
            int code = c.getResponseCode();
            if (code != 200) {
                Log.w(TAG, "api code=" + code);
                return null;
            }
            StringBuilder sb = new StringBuilder();
            BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream()));
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
            Matcher m = Pattern.compile("\"tag_name\"\\s*:\\s*\"([^\"]+)\"").matcher(sb);
            return m.find() ? m.group(1) : null;
        } catch (Throwable t) {
            Log.w(TAG, "api fail", t);
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
