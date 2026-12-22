package io.github.collins.balbar;

import android.util.Log;

/**
 * 旋转锁定保护。
 *
 * vivo/OriginOS 在任意 Activity 被拉起时，会把 WindowManager 的
 * mUserRotationMode 从 USER_ROTATION_LOCKED 改成 USER_ROTATION_FREE
 * （等价于把「方向锁定」关掉 / 打开自动旋转）。本模块的自动读取需要
 * 拉起营业厅 App（广电每次、联通仅 Cookie 失效时），于是每次读取都会
 * 顺手解开用户的旋转锁。
 *
 * 解决：拉起营业厅之前 snapshot() 记下 accelerometer_rotation / user_rotation，
 * 读完并 force-stop 之后 restore()。原来就是「锁定」的才还原，「自动旋转」不动。
 */
final class Rot {

    private static final String TAG = "BalBarRot";

    private Rot() {
    }

    /** 返回 {accelerometer_rotation, user_rotation}；失败返回 null。 */
    static String[] snapshot() {
        Su.Result r = Su.exec(
                "settings get system accelerometer_rotation; settings get system user_rotation",
                4000);
        if (r.timedOut || r.stdout.trim().isEmpty()) {
            Log.w(TAG, "snapshot fail exit=" + r.exit + " timeout=" + r.timedOut);
            return null;
        }
        String[] lines = r.stdout.trim().split("\\n");
        String a = lines[0].trim();
        String u = lines.length > 1 ? lines[1].trim() : "0";
        return new String[]{a, u};
    }

    /** 若之前是锁定（accelerometer_rotation=0），恢复锁定；否则不动。 */
    static void restore(String[] snap) {
        if (snap == null || snap.length < 2) return;
        if (!"0".equals(snap[0])) return;   // 原来就是自动旋转，保持
        String cmd = "settings put system user_rotation " + snap[1]
                + "; settings put system accelerometer_rotation 0";
        Su.Result r = Su.exec(cmd, 4000);
        if (r.ok()) {
            Log.i(TAG, "rotation lock restored (user_rotation=" + snap[1] + ")");
        } else {
            Log.w(TAG, "restore fail exit=" + r.exit + " timeout=" + r.timedOut);
        }
    }
}
