package io.github.collins.balbar;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * 移动网页登录态：用 App 自己的 WebView 登录/续期。
 * 不依赖系统浏览器，绕开 Chrome v10/v11 加密 cookie（Keystore 密钥不可导出）读不到的问题。
 */
final class CmccWebView {

    static final String TAG = "BalBarCmccWv";
    static final String HOME = "https://wx.10086.cn/website/spa/main/newHome";
    static final String LOGIN =
            "https://wx.10086.cn/website/bind/bindAccount/new?ys=2136959FW5611000001&yx=&touch_id=";

    private CmccWebView() {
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
        final Context app = ctx.getApplicationContext();
        final CountDownLatch latch = new CountDownLatch(1);
        final String[] out = {""};
        final WebView[] holder = {null};
        try {
            new Handler(Looper.getMainLooper()).post(new Runnable() {
                @Override public void run() {
                    try {
                        WebView wv = new WebView(app);
                        holder[0] = wv;
                        WebSettings s = wv.getSettings();
                        s.setJavaScriptEnabled(true);
                        s.setDomStorageEnabled(true);
                        CookieManager cm = CookieManager.getInstance();
                        cm.setAcceptCookie(true);
                        cm.setAcceptThirdPartyCookies(wv, true);
                        wv.setWebViewClient(new WebViewClient() {
                            @Override public void onPageFinished(WebView view, String url) {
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
                        latch.countDown();
                    }
                }
            });
            latch.await(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (Throwable t) {
            Log.w(TAG, "renewBlocking fail", t);
        }
        try {
            new Handler(Looper.getMainLooper()).post(new Runnable() {
                @Override public void run() {
                    try {
                        if (holder[0] != null) {
                            holder[0].stopLoading();
                            holder[0].destroy();
                        }
                    } catch (Throwable ignored) {
                    }
                }
            });
        } catch (Throwable ignored) {
        }
        return out[0];
    }
}
