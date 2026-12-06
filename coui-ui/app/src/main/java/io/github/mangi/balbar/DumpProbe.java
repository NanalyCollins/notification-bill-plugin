package io.github.collins.balbar;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Constructor;
import java.nio.ByteBuffer;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * 脱壳用：在加固 App 进程内 hook dex 加载入口，把解密后的 dex 字节 dump 到 App cache。
 * - InMemoryDexClassLoader(ByteBuffer / ByteBuffer[])  ← 壳最常见的内存加载方式
 * - DexClassLoader(dexPath,...) / PathClassLoader(dexPath,...) ← 记录路径
 */
final class DumpProbe {

    private static final String TAG = "[BalBar/Dump] ";
    private static volatile Context sCtx = null;
    private static volatile int sSeq = 0;

    private DumpProbe() {
    }

    static void install(ClassLoader cl) {
        try {
            Class<?> c = cl.loadClass("android.app.ActivityThread");
            Object app = XposedHelpers.callStaticMethod(c, "currentApplication");
            if (app instanceof Context) sCtx = (Context) app;
        } catch (Throwable ignored) {
        }
        hookInMemory(cl);
        hookDexClassLoader(cl, "dalvik.system.DexClassLoader");
        hookDexClassLoader(cl, "dalvik.system.PathClassLoader");
        hookBaseDex(cl);
        XposedBridge.log(TAG + "dump probe installed");
        // 启动 ~8 秒后，在本进程内扫描 /proc/self/mem 找 dex magic 并落盘（App 读自己内存，无需 root）
        try {
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
                @Override
                public void run() {
                    new Thread(new Runnable() {
                        @Override
                        public void run() {
                            dumpSelfMem();
                        }
                    }, "balbar-memdump").start();
                }
            }, 8000);
        } catch (Throwable ignored) {
        }
    }

    private static void hookInMemory(ClassLoader cl) {
        try {
            Class<?> c = cl.loadClass("dalvik.system.InMemoryDexClassLoader");
            for (final Constructor<?> ctor : c.getDeclaredConstructors()) {
                XposedBridge.hookMethod(ctor, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        try {
                            if (p.args == null) return;
                            for (Object o : p.args) {
                                if (o instanceof ByteBuffer) {
                                    dumpBuf((ByteBuffer) o);
                                } else if (o instanceof ByteBuffer[]) {
                                    for (ByteBuffer b : (ByteBuffer[]) o) dumpBuf(b);
                                }
                            }
                        } catch (Throwable t) {
                            XposedBridge.log(TAG + "dump err: " + t);
                        }
                    }
                });
            }
            XposedBridge.log(TAG + "InMemoryDexClassLoader hooked");
        } catch (Throwable t) {
            XposedBridge.log(TAG + "inmem hook fail: " + t);
        }
    }

    private static void hookDexClassLoader(ClassLoader cl, String name) {
        try {
            Class<?> c = cl.loadClass(name);
            for (final Constructor<?> ctor : c.getDeclaredConstructors()) {
                XposedBridge.hookMethod(ctor, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam p) {
                        try {
                            if (p.args != null && p.args.length > 0 && p.args[0] instanceof String) {
                                XposedBridge.log(TAG + "dexpath(" + name + ")=" + p.args[0]);
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                });
            }
            XposedBridge.log(TAG + name + " hooked");
        } catch (Throwable t) {
            XposedBridge.log(TAG + "hook " + name + " fail: " + t);
        }
    }

    /** hook BaseDexClassLoader 构造：壳若把解密 dex 释放成文件再用它加载，这里能立刻复制出来。 */
    private static void hookBaseDex(ClassLoader cl) {
        try {
            Class<?> c = cl.loadClass("dalvik.system.BaseDexClassLoader");
            for (final Constructor<?> ctor : c.getDeclaredConstructors()) {
                XposedBridge.hookMethod(ctor, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam p) {
                        try {
                            if (p.args == null || p.args.length == 0) return;
                            if (p.args[0] instanceof String) {
                                String dp = (String) p.args[0];
                                XposedBridge.log(TAG + "BaseDexClassLoader dexPath=" + dp);
                                copyDexPaths(dp);
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                });
            }
            XposedBridge.log(TAG + "BaseDexClassLoader hooked");
        } catch (Throwable t) {
            XposedBridge.log(TAG + "basedex hook fail: " + t);
        }
        try {
            XposedHelpers.findAndHookMethod("dalvik.system.DexFile", cl, "loadDex",
                    String.class, String.class, int.class, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam p) {
                            try {
                                String src = String.valueOf(p.args[0]);
                                XposedBridge.log(TAG + "DexFile.loadDex src=" + src);
                                copyDexPaths(src);
                            } catch (Throwable ignored) {
                            }
                        }
                    });
        } catch (Throwable t) {
            XposedBridge.log(TAG + "loadDex hook fail: " + t);
        }
    }

    private static void copyDexPaths(String dexPath) {
        try {
            for (String one : dexPath.split(":")) {
                java.io.File src = new java.io.File(one);
                if (!src.isFile()) continue;
                if (src.length() < 1024) continue;
                java.io.File dst = new java.io.File(sCtx != null ? sCtx.getCacheDir()
                        : new java.io.File("/data/local/tmp"), "copy_" + (sSeq++)
                        + "_" + src.getName());
                java.io.FileInputStream in = new java.io.FileInputStream(src);
                java.io.FileOutputStream out = new java.io.FileOutputStream(dst);
                byte[] b = new byte[8192];
                int n;
                while ((n = in.read(b)) > 0) out.write(b, 0, n);
                in.close();
                out.close();
                try {
                    dst.setReadable(true, false);
                } catch (Throwable ignored) {
                }
                XposedBridge.log(TAG + "copied -> " + dst.getAbsolutePath() + " size=" + dst.length());
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + "copyDex fail: " + t);
        }
    }

    /** 扫描自己进程的内存映射，找 dex 文件头并落盘（App 读 /proc/self/mem，无需 root）。 */
    private static void dumpSelfMem() {
        java.io.RandomAccessFile mem = null;
        try {
            java.io.BufferedReader br = new java.io.BufferedReader(
                    new java.io.FileReader("/proc/self/maps"));
            mem = new java.io.RandomAccessFile("/proc/self/mem", "r");
            String line;
            int idx = 0;
            byte[] buf = new byte[1024 * 1024];
            while ((line = br.readLine()) != null) {
                String[] p = line.split("\\s+");
                if (p.length < 2) continue;
                if (!p[1].startsWith("rw")) continue;
                String[] r = p[0].split("-");
                long start = Long.parseLong(r[0], 16);
                long end = Long.parseLong(r[1], 16);
                long len = end - start;
                if (len <= 0 || len > 200L * 1024 * 1024) continue;
                String name = p.length >= 6 ? p[5] : "";
                if (name.startsWith("/") && !name.contains("dalvik")) continue;
                long off = start;
                while (off < end) {
                    int toRead = (int) Math.min(buf.length, end - off);
                    mem.seek(off);
                    int got;
                    try { got = mem.read(buf, 0, toRead); } catch (Throwable e) { break; }
                    if (got <= 0) break;
                    for (int i = 0; i + 0x24 < got; i++) {
                        if (buf[i] == 0x64 && buf[i + 1] == 0x65 && buf[i + 2] == 0x78
                                && buf[i + 3] == 0x0A && buf[i + 4] == 0x30) {
                            int ver = buf[i + 6];
                            if (ver < '3' || ver > '9') continue;
                            int fs = (buf[i + 0x20] & 0xff) | ((buf[i + 0x21] & 0xff) << 8)
                                    | ((buf[i + 0x22] & 0xff) << 16) | ((buf[i + 0x23] & 0xff) << 24);
                            if (fs <= 0 || fs > 60 * 1024 * 1024) continue;
                            long dexOff = off + i;
                            byte[] dex = new byte[fs];
                            mem.seek(dexOff);
                            int rd = 0;
                            try {
                                while (rd < fs) {
                                    int k = mem.read(dex, rd, fs - rd);
                                    if (k <= 0) break;
                                    rd += k;
                                }
                            } catch (Throwable ignored) {
                            }
                            if (rd != fs) continue;
                            Context ctx = sCtx;
                            java.io.File dir = ctx != null ? ctx.getCacheDir() : new java.io.File("/data/local/tmp");
                            java.io.File f = new java.io.File(dir, "mem_" + (idx++) + "_" + fs + ".dex");
                            java.io.FileOutputStream out = new java.io.FileOutputStream(f);
                            out.write(dex);
                            out.close();
                            try { f.setReadable(true, false); } catch (Throwable ignored) { }
                            XposedBridge.log(TAG + "memdex " + f.getAbsolutePath() + " size=" + fs);
                            i += fs;
                        }
                    }
                    off += got;
                }
            }
            br.close();
            XposedBridge.log(TAG + "memdump done, " + idx + " dex");
        } catch (Throwable t) {
            XposedBridge.log(TAG + "memdump fail: " + t);
        } finally {
            try { if (mem != null) mem.close(); } catch (Throwable ignored) { }
        }
    }

    private static void dumpBuf(ByteBuffer b) {
        try {
            if (b == null) return;
            ByteBuffer d = b.duplicate();
            d.position(0);
            byte[] arr = new byte[d.remaining()];
            d.get(arr);
            // 只 dump 带 dex magic 的
            if (arr.length < 8 || arr[0] != 0x64 || arr[1] != 0x65 || arr[2] != 0x78 || arr[3] != 0x0A) {
                XposedBridge.log(TAG + "skip buf len=" + arr.length + " magic=" + Integer.toHexString(
                        (arr.length > 0 ? (arr[0] & 0xff) : 0)));
                return;
            }
            Context ctx = sCtx;
            File dir = ctx != null ? ctx.getCacheDir() : new File("/data/local/tmp");
            File f = new File(dir, "dump_" + (sSeq++) + "_" + System.currentTimeMillis() + ".dex");
            FileOutputStream fos = new FileOutputStream(f);
            fos.write(arr);
            fos.close();
            try {
                f.setReadable(true, false);
            } catch (Throwable ignored) {
            }
            XposedBridge.log(TAG + "dumped " + f.getAbsolutePath() + " size=" + arr.length);
        } catch (Throwable t) {
            XposedBridge.log(TAG + "dumpBuf fail: " + t);
        }
    }
}
