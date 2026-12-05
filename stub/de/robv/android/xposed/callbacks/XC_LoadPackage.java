package de.robv.android.xposed.callbacks;

import android.content.pm.ApplicationInfo;

/** Compile-time stub of the legacy Xposed API (real class is provided by LSPosed). */
public final class XC_LoadPackage {

    public static class LoadPackageParam {
        public String packageName;
        public String processName;
        public ClassLoader classLoader;
        public ApplicationInfo appInfo;
        public boolean isFirstApplication;
    }
}