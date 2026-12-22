package io.github.collins.balbar;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.net.Uri;
import android.webkit.CookieManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 移动网页登录态：用 App 自己的 WebView 登录/续期。
 * 不依赖系统浏览器，绕开 Chrome v10/v11 加密 cookie（Keystore 密钥不可导出）读不到的问题。
 */
final class CmccWebView {

    static final String TAG = "BalBarCmccWv";
    static final String HOME = "https://wx.10086.cn/website/spa/main/newHome";
    static final String LOGIN =
            "https://wx.10086.cn/website/bind/bindAccount/new?ys=2136959FW5611000001&yx=&touch_id=";

    /** 续期互斥：同一时间只建一个隐藏 WebView，后来者直接返回 ""（调用方已有退避）。 */
    private static final AtomicBoolean sRenewing = new AtomicBoolean(false);

    private CmccWebView() {
    }

    /**
     * 主框架导航域名白名单（子域名放行）。依据：代码实际只加载 wx.10086.cn；
     * 移动登录/SSO 跳转链常见 chinamobile.com、139.com，验证码风控常见 geetest.com。
     * 未知 https 域名：登录 WebView 放行并记日志（防卡死正常登录），
     * 隐藏续期 WebView 严格拦截（只加载硬编码首页，无跳第三方必要）。
     */
    private static final String[] ALLOWED_HOSTS = {
            "10086.cn", "chinamobile.com", "139.com", "geetest.com",
    };

    static boolean isAllowedHost(String host) {
        if (host == null) return false;
        String h = host.toLowerCase(java.util.Locale.ROOT);
        for (String d : ALLOWED_HOSTS) {
            if (h.equals(d) || h.endsWith("." + d)) return true;
        }
        return false;
    }

    /**
     * 主框架导航是否放行。非 https（file/content/intent/javascript 等）一律拦截；
     * strict=true 时名单外 https 也拦截，strict=false 时放行但只打域名日志。
     */
    static boolean shouldAllowNavigation(String url, boolean strict) {
        try {
            Uri u = Uri.parse(url == null ? "" : url);
            String scheme = u.getScheme();
            String host = u.getHost();
            if (!"https".equalsIgnoreCase(scheme)) {
                Log.w(TAG, "block non-https nav scheme=" + scheme + " host=" + host);
                return false;
            }
            if (isAllowedHost(host)) return true;
            if (strict) {
                Log.w(TAG, "block nav host=" + host);
                return false;
            }
            Log.w(TAG, "allow unknown https nav host=" + host);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** WebView 配置收紧（登录/续期共用）：关 file/content 访问与混合内容，JS/DOM storage 保留（登录需要）。 */
    @SuppressWarnings("deprecation")
    static void harden(WebSettings s) {
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setAllowFileAccessFromFileURLs(false);
        s.setAllowUniversalAccessFromFileURLs(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setGeolocationEnabled(false);
    }

    static void openLogin(Activity a) {
        try {
            a.startActivity(new Intent(a, WebLoginActivity.class));
        } catch (Throwable t) {
            Log.w(TAG, "openLogin fail", t);
        }
    }

    /** 读 App WebView 里 wx.10086.cn 的 cookie（主线程调用）。 */
    static String readCookie() {
        try {
            String ck = CookieManager.getInstance().getCookie("https://wx.10086.cn");
            return ck == null ? "" : ck;
        } catch (Throwable t) {
            return "";
        }
    }

    /** 保存 cookie 到 prefs 并推给 SystemUI；返回是否有效。 */
    static boolean saveCookie(Context ctx, String raw) {
        try {
            String ck = CmccWeb.clean(raw);
            if (ck.isEmpty()) return false;
            // 绑定页未登录时也会下发 d.sid（匿名会话），只有登录后才会出现 riskToken
            boolean hasLogin = ck.contains("d.sid=") && ck.contains("riskToken=");
            if (!hasLogin || ck.length() < 40) {
                Log.w(TAG, "cookie incomplete len=" + ck.length());
                return false;
            }
            SharedPreferences sp = ctx.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
            sp.edit().putString(Common.KEY_CMCC_COOKIE, ck).apply();
            try { CmccWeb.pushCookieToSystemUi(ctx); } catch (Throwable ignored) {}
            Log.i(TAG, "cookie saved len=" + ck.length());
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "saveCookie fail", t);
            return false;
        }
    }

    /** 后台线程调用：主线程开一个隐藏 WebView 加载首页刷新会话，返回最新 cookie（失败返回 ""）。 */
    static String renewBlocking(Context ctx, long timeoutMs) {
        if (!sRenewing.compareAndSet(false, true)) {
            Log.i(TAG, "renew already in flight, skip");
            return "";
        }
        final Context app = ctx.getApplicationContext();
        final CountDownLatch latch = new CountDownLatch(1);
        final String[] out = {""};
        final WebView[] holder = {null};
        // done：完成标记，回调/超时只认第一次，迟到的 onPageFinished 不再写 out；
        // destroyed：destroy 只执行一次（主线程），并在 destroy 后才释放互斥，
        // 保证不会出现两个隐藏 WebView 同时活着。
        final AtomicBoolean done = new AtomicBoolean(false);
        final AtomicBoolean destroyed = new AtomicBoolean(false);
        final Runnable destroyOnce = new Runnable() {
            @Override public void run() {
                if (!destroyed.compareAndSet(false, true)) return;
                try {
                    if (holder[0] != null) {
                        holder[0].stopLoading();
                        holder[0].destroy();
                        holder[0] = null;
                    }
                } catch (Throwable ignored) {
                } finally {
                    sRenewing.set(false);
                }
            }
        };
        try {
            boolean posted = new Handler(Looper.getMainLooper()).post(new Runnable() {
                @Override public void run() {
                    try {
                        if (done.get()) { destroyOnce.run(); return; }
                        WebView wv = new WebView(app);
                        holder[0] = wv;
                        WebSettings s = wv.getSettings();
                        s.setJavaScriptEnabled(true);
                        s.setDomStorageEnabled(true);
                        harden(s);
                        CookieManager cm = CookieManager.getInstance();
                        cm.setAcceptCookie(true);
                        cm.setAcceptThirdPartyCookies(wv, true);
                        wv.setWebViewClient(new WebViewClient() {
                            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                                // 隐藏续期只加载硬编码首页，严格白名单
                                return !shouldAllowNavigation(
                                        req == null || req.getUrl() == null ? null : req.getUrl().toString(), true);
                            }

                            @Override public void onPageFinished(WebView view, String url) {
                                if (!done.compareAndSet(false, true)) return;
                                try {
                                    String ck = cm.getCookie("https://wx.10086.cn");
                                    if (ck != null && ck.contains("d.sid=") && ck.contains("riskToken=")) out[0] = ck;
                                } catch (Throwable ignored) {
                                }
                                latch.countDown();
                            }
                        });
                        wv.loadUrl(HOME);
                    } catch (Throwable t) {
                        Log.w(TAG, "renew webview fail", t);
                        if (done.compareAndSet(false, true)) latch.countDown();
                    }
                }
            });
            if (!posted) {
                done.set(true);
                sRenewing.set(false);
                return "";
            }
            latch.await(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (Throwable t) {
            Log.w(TAG, "renewBlocking fail", t);
        }
        // 超时（或正常完成）后封口：迟到回调不再改 out，随后主线程幂等 destroy。
        done.set(true);
        try {
            if (!new Handler(Looper.getMainLooper()).post(destroyOnce)) {
                sRenewing.set(false);
            }
        } catch (Throwable ignored) {
            sRenewing.set(false);
        }
        return out[0];
    }
}
