package io.github.collins.balbar;

import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.TextView;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

/**
 * 中国移动 App（com.greenpoint.android.mc10086.activity）进程内探测：
 * 先只记录「控件 id + 文本」，用来确定话费/流量/语音分别是哪个控件；
 * 确认后再按 id 推送。避免像广电那样靠文本顺序误配手机号。
 */
final class CmccProbe {

    private static final String TAG = "[BalBar/Cmcc] ";
    private static volatile String sLastBal = "";
    private static volatile String sLastFlow = "";
    private static volatile Context sCtx = null;

    private CmccProbe() {
    }

    static void install(ClassLoader cl) {
        try {
            XposedBridge.hookAllMethods(TextView.class, "setText", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        if (param.args == null || param.args.length == 0) return;
                        Object a0 = param.args[0];
                        if (!(a0 instanceof CharSequence)) return;
                        String t = a0.toString().trim();
                        if (t.isEmpty() || t.length() > 20) return;
                        if (!(param.thisObject instanceof View)) return;
                        View v = (View) param.thisObject;
                        Context c = v.getContext();
                        if (c != null) sCtx = c;
                        String idn = "";
                        try {
                            idn = v.getResources().getResourceEntryName(v.getId());
                        } catch (Throwable ignored) {
                        }
                        boolean numeric = t.matches("^[0-9]+(\\.[0-9]+)?.{0,3}$");
                        String low = idn.toLowerCase();
                        boolean keyId = low.contains("fee") || low.contains("flow") || low.contains("balance")
                                || low.contains("money") || low.contains("data") || low.contains("remain")
                                || low.contains("voice") || low.contains("surplus") || low.contains("num");
                        if (!numeric && !keyId) return;
                        XposedBridge.log(TAG + "id=" + idn + " text=" + t);
                        handle(t, low);
                    } catch (Throwable ignored) {
                    }
                }
            });
            XposedBridge.log(TAG + "TextView.setText hooked (cmcc)");
        } catch (Throwable t) {
            XposedBridge.log(TAG + "hook failed: " + t);
        }
    }

    /** 探测阶段：id 命中已知语义才推送；单位/口径以实测为准。 */
    private static void handle(String t, String idn) {
        if (t.contains("*")) return;
        if (!t.matches("^[0-9]+(\\.[0-9]+)?$")) return;
        boolean isFlow = idn.contains("flow") || idn.contains("data") || idn.contains("remain");
        boolean isFee = idn.contains("fee") || idn.contains("balance") || idn.contains("money");
        if (isFlow) {
            String v = t + "GB";
            if (v.equals(sLastFlow)) return;
            sLastFlow = v;
            push(Common.EXTRA_REMAIN2, v);
        } else if (isFee) {
            if (t.equals(sLastBal)) return;
            sLastBal = t;
            push(Common.EXTRA_BALANCE2, t);
        }
    }

    private static void push(final String key, final String value) {
        XposedBridge.log(TAG + "push " + key + "=" + value);
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Context ctx = sCtx;
                    if (ctx == null) return;
                    if (ctx.getApplicationContext() != null) ctx = ctx.getApplicationContext();
                    Intent i = new Intent(Common.ACTION_PUSH).setPackage(Common.SYSTEMUI);
                    i.putExtra(key, value);
                    ctx.sendBroadcast(i);
                } catch (Throwable t) {
                    XposedBridge.log(TAG + "push failed: " + t);
                }
            }
        }, "balbar-cmcc-push").start();
    }
}
