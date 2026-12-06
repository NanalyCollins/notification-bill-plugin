package io.github.collins.balbar;

import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.TextView;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * 广电 App（com.ai.obc.cbn.app）进程内：
 * hook TextView.setText，配对首页的「话费余额 / 语音剩余 / 通用流量」标签与其数值，
 * 通过 PUSH 广播把 话费(卡2) 与 通用流量(卡2) 送到 SystemUI 的 balbar 面板。
 *
 * 首页文本顺序（实测 dump）：话费余额 / 值 / 元 / 充话费 / 语音剩余 / 值 / 分钟 / 充语音 /
 *                          通用流量 / 值 / GB / 充流量
 */
final class CbnProbe {

    private static final String TAG = "[BalBar/Cbn] ";
    private static final String L_BAL = "话费余额";
    private static final String L_VOICE = "语音剩余";
    private static final String L_FLOW = "通用流量";

    private static volatile String sLabel = null;
    private static volatile String sLastBal = "";
    private static volatile String sLastFlow = "";
    private static volatile Context sCtx = null;
    private static final java.util.Set<String> sSeenCls =
            java.util.Collections.synchronizedSet(new java.util.HashSet<String>());

    private CbnProbe() {
    }

    static void install(ClassLoader cl) {
        // 探测用的网络/类加载 hook 已关闭（实测壳走 native、App 无权限读自身 mem），
        // 需要重新脱壳时再打开：hookOkhttp(cl); hookClasses(); hookWebViewReq(cl);
        try {
            XposedBridge.hookAllMethods(TextView.class, "setText", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        if (param.args == null || param.args.length == 0) return;
                        Object a0 = param.args[0];
                        if (!(a0 instanceof CharSequence)) return;
                        String t = a0.toString().trim();
                        if (t.isEmpty() || t.length() > 24) return;
                        if (param.thisObject instanceof View) {
                            View v = (View) param.thisObject;
                            Context c = v.getContext();
                            if (c != null) sCtx = c;
                            String idn = "";
                            try {
                                idn = v.getResources().getResourceEntryName(v.getId());
                            } catch (Throwable ignored) {
                            }
                            handle(t, idn);
                        } else {
                            handle(t, "");
                        }
                    } catch (Throwable ignored) {
                    }
                }
            });
            XposedBridge.log(TAG + "TextView.setText hooked (cbn)");
        } catch (Throwable t) {
            XposedBridge.log(TAG + "hook failed: " + t);
        }
    }

    /** 探测：hook WebViewClient.shouldInterceptRequest，记录 H5 请求 URL 与请求头（含 Cookie/Authorization）。 */
    private static void hookWebViewReq(ClassLoader cl) {
        try {
            Class<?> wvc = cl.loadClass("android.webkit.WebViewClient");
            XposedBridge.hookAllMethods(wvc, "shouldInterceptRequest", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    try {
                        if (p.args == null || p.args.length < 2 || p.args[1] == null) return;
                        Object req = p.args[1];
                        Object urlObj = req.getClass().getMethod("getUrl").invoke(req);
                        String u = String.valueOf(urlObj);
                        if (!interestingUrl(u)) return;
                        Object hdrs = req.getClass().getMethod("getRequestHeaders").invoke(req);
                        String hs = String.valueOf(hdrs);
                        XposedBridge.log(TAG + "wvreq " + u + " hdrs=" + (hs.length() > 300 ? hs.substring(0, 300) : hs));
                    } catch (Throwable ignored) {
                    }
                }
            });
            XposedBridge.log(TAG + "webview req hook installed");
        } catch (Throwable t) {
            XposedBridge.log(TAG + "webview req hook fail: " + t);
        }
    }

    /** 探测用：记录加载的网络相关类名，定位 App 用的是哪套网络库。 */
    private static void hookClasses() {
        try {
            XposedBridge.hookAllMethods(ClassLoader.class, "loadClass", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    try {
                        if (p.args == null || p.args.length == 0) return;
                        String n = String.valueOf(p.args[0]);
                        String l = n.toLowerCase();
                        if ((l.contains("transport") || l.contains("okhttp") || l.contains("anet")
                                || l.contains("mnet") || l.contains("network") || l.contains("httpclient")
                                || l.contains("request") || l.contains("mpaas"))
                                && sSeenCls.add(n) && sSeenCls.size() < 400) {
                            XposedBridge.log(TAG + "cls " + n);
                        }
                    } catch (Throwable ignored) {
                    }
                }
            });
            XposedBridge.log(TAG + "class probe hooked");
        } catch (Throwable t) {
            XposedBridge.log(TAG + "class probe fail: " + t);
        }
    }

    /** 探测用：记录网络请求 URL 与关键请求头（Authorization/Cookie/token），用于定位登录链。 */
    private static void hookOkhttp(ClassLoader cl) {
        try {
            XposedBridge.hookAllMethods(java.net.URL.class, "openConnection", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    try {
                        String u = String.valueOf(p.thisObject);
                        if (interestingUrl(u)) XposedBridge.log(TAG + "url " + u);
                    } catch (Throwable ignored) {
                    }
                }
            });
        } catch (Throwable t) {
            XposedBridge.log(TAG + "url hook fail: " + t);
        }
        try {
            XposedBridge.hookAllMethods(java.net.URLConnection.class, "setRequestProperty", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    try {
                        if (p.args == null || p.args.length < 2) return;
                        String k = String.valueOf(p.args[0]);
                        String v = String.valueOf(p.args[1]);
                        String lk = k.toLowerCase();
                        if (lk.contains("authorization") || lk.contains("cookie") || lk.contains("token")
                                || lk.contains("sign") || lk.contains("auth")) {
                            XposedBridge.log(TAG + "hdr " + k + ": " + (v.length() > 160 ? v.substring(0, 160) : v));
                        }
                    } catch (Throwable ignored) {
                    }
                }
            });
        } catch (Throwable t) {
            XposedBridge.log(TAG + "hdr hook fail: " + t);
        }
        try {
            XposedBridge.hookAllMethods(android.webkit.WebView.class, "loadUrl", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    try {
                        if (p.args != null && p.args.length > 0) {
                            String u = String.valueOf(p.args[0]);
                            if (interestingUrl(u)) XposedBridge.log(TAG + "webview " + u);
                        }
                    } catch (Throwable ignored) {
                    }
                }
            });
        } catch (Throwable t) {
            XposedBridge.log(TAG + "webview hook fail: " + t);
        }
        XposedBridge.log(TAG + "net probe hooked (url/hdr/webview)");
    }

    private static boolean interestingUrl(String u) {
        if (u == null) return false;
        String l = u.toLowerCase();
        return u.contains("10099") || l.contains("login") || l.contains("token")
                || l.contains("user") || l.contains("fee") || l.contains("balance")
                || l.contains("bill") || l.contains("query") || l.contains("oauth")
                || l.contains("sso") || l.contains("passport");
    }

    private static void handle(String t, String idn) {
        // 用控件 id 判定（实测：tvFlow=流量值、tvFee=话费值、tvVoice=语音值），不依赖文本顺序
        String id = idn == null ? "" : idn.toLowerCase();
        boolean isFlow = id.contains("flow");
        boolean isFee = id.contains("fee") || id.contains("balance") || id.contains("huafei");
        if (!isFlow && !isFee) return;
        if (t.contains("*")) return;                          // 手机号掩码
        if (!t.matches("^[0-9]+(\\.[0-9]+)?$")) return;       // 只接受纯数字
        if (isFlow) {
            String v = t + "GB";                              // 单位 id 固定 GB，与数值是两个 TextView
            if (v.equals(sLastFlow)) return;
            sLastFlow = v;
            push(Common.EXTRA_REMAIN2, v);
        } else {
            if (t.equals(sLastBal)) return;
            sLastBal = t;
            push(Common.EXTRA_BALANCE2, t);
        }
    }

    private static String normalizeFlow(String t) {
        String s = t.trim().toUpperCase();
        // 形如 "1.80GB" / "512MB" / "0.5G"
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("([0-9]+(?:\\.[0-9]+)?)\\s*(TB|GB|MB|KB|G|M|K)?")
                .matcher(s);
        if (!m.find()) return "";
        String num = m.group(1);
        String u = m.group(2) == null ? "GB" : m.group(2);
        if (u.equals("G")) u = "GB";
        else if (u.equals("M")) u = "MB";
        else if (u.equals("K")) u = "KB";
        else if (u.equals("T")) u = "TB";
        return num + u;
    }

    private static void push(final String key, final String value) {
        XposedBridge.log(TAG + "got " + key + "=" + value);
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Context ctx = sCtx;
                    if (ctx == null) {
                        XposedBridge.log(TAG + "no app context");
                        return;
                    }
                    if (ctx.getApplicationContext() != null) ctx = ctx.getApplicationContext();
                    Intent i = new Intent(Common.ACTION_PUSH).setPackage(Common.SYSTEMUI);
                    i.putExtra(key, value);
                    ctx.sendBroadcast(i);
                    XposedBridge.log(TAG + "pushed " + key + "=" + value);
                } catch (Throwable t) {
                    XposedBridge.log(TAG + "push failed: " + t);
                }
            }
        }, "balbar-cbn-push").start();
    }
}
