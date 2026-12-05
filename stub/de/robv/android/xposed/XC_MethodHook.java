package de.robv.android.xposed;

import java.lang.reflect.Member;

/** Compile-time stub of the legacy Xposed API (real class is provided by LSPosed). */
public abstract class XC_MethodHook {

    public XC_MethodHook() {
    }

    protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
    }

    protected void afterHookedMethod(MethodHookParam param) throws Throwable {
    }

    public class Unhook {
        public Object getHookedMethod() {
            return null;
        }

        public void unhook() {
        }
    }

    public static final class MethodHookParam {
        public Member method;
        public Object thisObject;
        public Object[] args;
        private Object result;
        private Throwable throwable;

        public Object getResult() {
            return result;
        }

        public void setResult(Object r) {
            this.result = r;
        }

        public void setResult(boolean r) {
            this.result = r;
        }

        public void setResult(int r) {
            this.result = r;
        }

        public void setResult(long r) {
            this.result = r;
        }

        public Throwable getThrowable() {
            return throwable;
        }

        public void setThrowable(Throwable t) {
            this.throwable = t;
        }

        public Object getObjectExtra(String key) {
            return null;
        }

        public void setObjectExtra(String key, Object value) {
        }
    }
}