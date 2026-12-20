package io.github.collins.balbar;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * 话费状态栏：只注入 com.android.systemui，把话费/剩余流量写进通知面板的流量信息行。
 * 联通/广电/移动 App 不再注入（探针已删除；联通 App 是梆梆加固，注入会闪退）。
 */
public final class HookEntry implements IXposedHookLoadPackage {

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lp) {
        if (!Common.SYSTEMUI.equals(lp.packageName)) return;
        XposedBridge.log(Common.TAG + "loaded in main process=" + lp.processName);
        try {
            Bar.install(lp.classLoader);
        } catch (Throwable t) {
            XposedBridge.log(Common.TAG + "install failed");
            XposedBridge.log(t);
        }
    }
}
