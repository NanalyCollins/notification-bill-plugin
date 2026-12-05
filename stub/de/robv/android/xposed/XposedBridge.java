package de.robv.android.xposed;

import java.util.Set;

import de.robv.android.xposed.callbacks.XC_LoadPackage;

/** Compile-time stub of the legacy Xposed API (real class is provided by LSPosed). */
public class XposedBridge {

    public static void log(String text) {
    }

    public static void log(Throwable t) {
    }

    public static Set<XC_MethodHook.Unhook> hookAllMethods(Class<?> clazz, String methodName, XC_MethodHook hook) {
        return null;
    }

    public static Set<XC_MethodHook.Unhook> hookAllConstructors(Class<?> clazz, XC_MethodHook hook) {
        return null;
    }

    public static XC_MethodHook.Unhook hookMethod(java.lang.reflect.Member method, XC_MethodHook hook) {
        return null;
    }

    public static Object invokeOriginalMethod(java.lang.reflect.Member method, Object thisObject, Object[] args) throws Throwable {
        return null;
    }

    public static void dummy(XC_LoadPackage.LoadPackageParam p) {
    }
}
