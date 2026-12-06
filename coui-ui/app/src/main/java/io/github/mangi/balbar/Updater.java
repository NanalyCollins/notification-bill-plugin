package io.github.collins.balbar;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 「检查更新」：请求 GitHub 最新 Release，比较版本并 Toast。 */
final class Updater {
    private static final String API = "https://api.github.com/repos/NanalyCollins/notification-bill-plugin/releases/latest";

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
                    HttpURLConnection c = (HttpURLConnection) new URL(API).openConnection();
                    c.setConnectTimeout(8000);
                    c.setReadTimeout(8000);
                    c.setRequestProperty("Accept", "application/vnd.github+json");
                    c.setRequestProperty("User-Agent", "balbar");
                    int code = c.getResponseCode();
                    if (code != 200) {
                        msg = "检查更新失败：HTTP " + code;
                    } else {
                        StringBuilder sb = new StringBuilder();
                        BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream()));
                        String line;
                        while ((line = r.readLine()) != null) sb.append(line);
                        Matcher m = Pattern.compile("\"tag_name\"\\s*:\\s*\"([^\"]+)\"").matcher(sb);
                        String tag = m.find() ? m.group(1) : "";
                        String cur = "";
                        try {
                            cur = app.getPackageManager().getPackageInfo(app.getPackageName(), 0).versionName;
                        } catch (Throwable t) {
                        }
                        if (tag.isEmpty()) {
                            msg = "检查更新失败：无 tag";
                        } else if (cur != null && cur.equalsIgnoreCase(tag.replace("v", ""))) {
                            msg = "已是最新版本（" + cur + "）";
                        } else {
                            msg = "发现新版本 " + tag + "（当前 " + (cur == null ? "" : cur) + "）";
                        }
                    }
                } catch (Throwable t) {
                    msg = "检查更新失败：" + t.getMessage();
                }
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
}
