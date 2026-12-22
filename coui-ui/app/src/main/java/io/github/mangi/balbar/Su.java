package io.github.collins.balbar;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.concurrent.TimeUnit;

/**
 * 统一的 su 命令执行封装。
 *
 * 旧写法普遍是「先 readLine() 再 waitFor(timeout)」：su 授权弹窗未处理或命令
 * 无输出时 readLine() 本身就永久阻塞，超时形同虚设；且只读 stdout 不读 stderr，
 * stderr 写满管道会死锁。这里改为：
 *  - stdout / stderr 各起一个线程并发消费（各限 256KB，防异常输出撑爆内存）；
 *  - waitFor(timeout) 真正生效，超时 destroyForcibly 强杀；
 *  - 无论成功/超时/异常都返回 Result，不抛异常，调用方按 exit/timedOut 判断。
 *
 * 注意：本方法仍会阻塞调用线程最长 timeoutMs，主线程调用方应自行切后台线程。
 */
final class Su {

    /** 单路输出上限，超出部分丢弃（只保留前 256KB）。 */
    private static final int MAX_OUT = 256 * 1024;
    /** 默认超时。 */
    static final long DEFAULT_TIMEOUT_MS = 5000L;

    static final class Result {
        /** 进程退出码；启动失败或超时被杀时为 -1。 */
        final int exit;
        final String stdout;
        final String stderr;
        final boolean timedOut;

        Result(int exit, String stdout, String stderr, boolean timedOut) {
            this.exit = exit;
            this.stdout = stdout == null ? "" : stdout;
            this.stderr = stderr == null ? "" : stderr;
            this.timedOut = timedOut;
        }

        boolean ok() {
            return !timedOut && exit == 0;
        }

        /** stdout 第一行（trim 后）；无输出返回 ""。 */
        String firstLine() {
            String s = stdout.trim();
            int nl = s.indexOf('\n');
            return (nl >= 0 ? s.substring(0, nl) : s).trim();
        }
    }

    private Su() {
    }

    static Result exec(String cmd) {
        return exec(cmd, DEFAULT_TIMEOUT_MS);
    }

    static Result exec(String cmd, long timeoutMs) {
        Process p = null;
        Thread outT = null;
        Thread errT = null;
        final ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
        final ByteArrayOutputStream errBuf = new ByteArrayOutputStream();
        try {
            p = Runtime.getRuntime().exec(new String[]{"/system/bin/su", "-c", cmd});
            try { p.getOutputStream().close(); } catch (Throwable ignored) {}
            outT = drain(p.getInputStream(), outBuf, "balbar-su-out");
            errT = drain(p.getErrorStream(), errBuf, "balbar-su-err");
            boolean done = p.waitFor(Math.max(1L, timeoutMs), TimeUnit.MILLISECONDS);
            if (!done) {
                try { p.destroyForcibly(); } catch (Throwable ignored) {}
                // 强杀后给进程一点收尾时间，避免僵尸；仍不退也不再等
                try { p.waitFor(500, TimeUnit.MILLISECONDS); } catch (Throwable ignored) {}
                joinQuiet(outT);
                joinQuiet(errT);
                return new Result(-1, text(outBuf), text(errBuf), true);
            }
            joinQuiet(outT);
            joinQuiet(errT);
            return new Result(p.exitValue(), text(outBuf), text(errBuf), false);
        } catch (Throwable t) {
            if (p != null) {
                try { p.destroyForcibly(); } catch (Throwable ignored) {}
            }
            joinQuiet(outT);
            joinQuiet(errT);
            return new Result(-1, text(outBuf), text(errBuf), false);
        }
    }

    private static Thread drain(final InputStream in, final ByteArrayOutputStream buf, String name) {
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                byte[] b = new byte[4096];
                try {
                    int n;
                    while ((n = in.read(b)) > 0) {
                        synchronized (buf) {
                            int room = MAX_OUT - buf.size();
                            if (room > 0) buf.write(b, 0, Math.min(n, room));
                            // 超限部分继续读完丢弃，避免管道写满反压子进程
                        }
                    }
                } catch (Throwable ignored) {
                } finally {
                    try { in.close(); } catch (Throwable ignored) {}
                }
            }
        }, name);
        t.setDaemon(true);
        t.start();
        return t;
    }

    private static void joinQuiet(Thread t) {
        if (t == null) return;
        try { t.join(500); } catch (Throwable ignored) {}
    }

    private static String text(ByteArrayOutputStream buf) {
        try {
            synchronized (buf) {
                return buf.toString("UTF-8");
            }
        } catch (Throwable t) {
            return "";
        }
    }
}
