package io.github.collins.balbar;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * 话费状态栏：
 *  - com.android.systemui：把话费/剩余流量写进通知面板的流量信息行；
 *  - com.sinovatech.unicom.ui（联通营业厅）：只做探测，抓首页话费/流量文本。
 */
public final class HookEntry implements IXposedHookLoadPackage {

    private static final String UNICOM = "com.sinovatech.unicom.ui";
    private static final String CBN = "com.ai.obc.cbn.app";
    private static final String MC10086 = "com.greenpoint.android.mc10086.activity";

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lp) {
        if (Common.SYSTEMUI.equals(lp.packageName)) {
            XposedBridge.log(Common.TAG + "loaded in main process=" + lp.processName);
            try {
                Bar.install(lp.classLoader);
            } catch (Throwable t) {
                XposedBridge.log(Common.TAG + "install failed");
                XposedBridge.log(t);
            }
            return;
        }
        if (UNICOM.equals(lp.packageName)) {
            XposedBridge.log(Common.TAG + "loaded in carrier process=" + lp.packageName
                    + "/" + lp.processName);
            try {
                UnicomProbe.install(lp.classLoader);
            } catch (Throwable t) {
                XposedBridge.log(Common.TAG + "unicom probe failed");
                XposedBridge.log(t);
            }
            return;
        }
        if (CBN.equals(lp.packageName)) {
            XposedBridge.log(Common.TAG + "loaded in cbn process=" + lp.processName);
            try {
                CbnProbe.install(lp.classLoader);
            } catch (Throwable t) {
                XposedBridge.log(Common.TAG + "cbn probe failed");
                XposedBridge.log(t);
            }
            return;
        }
        if (MC10086.equals(lp.packageName)) {
            XposedBridge.log(Common.TAG + "loaded in cmcc process=" + lp.processName);
            try {
                CmccProbe.install(lp.classLoader);
            } catch (Throwable t) {
                XposedBridge.log(Common.TAG + "cmcc probe failed");
                XposedBridge.log(t);
            }
        }
    }
}