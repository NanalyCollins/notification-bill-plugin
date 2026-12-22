package io.github.collins.balbar;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 读手机管家（com.iqoo.secure）的「流量套餐」设置：
 * /data/data/com.iqoo.secure/shared_prefs/secure_netpolicy.xml
 *
 * 其中每张卡一条 &lt;network-policy ... subscriberId="4600…" monthlimitopen="1"
 * monthlimittext="300" monthlimitunit="GB" /&gt;
 * monthlimitopen == 1 表示这张卡开了「月度流量套餐」，text+unit 就是套餐总量。
 * 这样「哪张卡显示、总量多少」完全跟随手机管家自己的设置，而不是模块另设一套。
 */
final class PlanLoader {

    static final String PATH =
            "/data/data/com.iqoo.secure/shared_prefs/secure_netpolicy.xml";

    private static final Pattern POLICY = Pattern.compile("<network-policy\\s+([^>]*)>");
    private static final Pattern ATTR =
            Pattern.compile("([a-zA-Z]+)=\"([^\"]*)\"");

    static final class Result {
        String plan1 = "";
        String plan2 = "";
        boolean show1;
        boolean show2;
        String error;
    }

    private PlanLoader() {
    }

    static Result load() {
        Result r = new Result();
        String xml = read();
        if (xml == null) {
            r.error = "读不到手机管家设置（需要 root）";
            return r;
        }
        String[] plans = new String[2];
        int n = 0;
        Matcher m = POLICY.matcher(xml);
        while (m.find() && n < 2) {
            String open = attr(m.group(1), "monthlimitopen");
            if (!"1".equals(open)) continue;
            String text = attr(m.group(1), "monthlimittext");
            String unit = attr(m.group(1), "monthlimitunit");
            if (text == null || text.isEmpty() || unit == null || unit.isEmpty()) continue;
            plans[n++] = text + unit.toUpperCase();
        }
        r.plan1 = n > 0 ? plans[0] : "";
        r.plan2 = n > 1 ? plans[1] : "";
        r.show1 = n > 0;
        r.show2 = n > 1;
        if (n == 0) r.error = "手机管家里没有开启月度流量套餐的卡";
        return r;
    }

    private static String attr(String attrs, String name) {
        Matcher m = ATTR.matcher(attrs);
        while (m.find()) {
            if (name.equals(m.group(1))) return m.group(2);
        }
        return null;
    }

    private static String read() {
        Process p = null;
        InputStream in = null;
        try {
            p = Runtime.getRuntime().exec(new String[]{"/system/bin/su", "-c", "cat " + PATH});
            in = p.getInputStream();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int len;
            while ((len = in.read(buf)) > 0) bos.write(buf, 0, len);
            // 加超时：su 卡住时不能让调用线程无限等（旧实现无参 waitFor 会永久阻塞）
            try {
                p.waitFor(5, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
            String s = new String(bos.toByteArray(), "UTF-8");
            return s.contains("network-policy") ? s : null;
        } catch (Throwable t) {
            return null;
        } finally {
            if (in != null) try {
                in.close();
            } catch (Throwable ignored) {
            }
            if (p != null) try {
                p.destroy();
            } catch (Throwable ignored) {
            }
        }
    }
}