package io.github.collins.balbar;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.util.Log;

/**
 * SystemUI -> App 的主通道（ContentProvider.call）。
 * SystemUI 发自定义广播会被 ActivityManager 打 "Sending non-protected broadcast" wtf，
 * 改用 provider 调用：不产生 wtf，且调用本身会拉起 App 进程（续期需要 App 进程的 su）。
 * 只接受 SystemUI uid 的调用。
 */
public final class SyncProvider extends ContentProvider {

    private static final String TAG = "BalBarSync";
    static final String AUTHORITY = "io.github.collins.balbar.sync";
    static final String METHOD_PUSH_DATA = "pushData";
    static final String METHOD_RENEW = "renew";

    private static int sSysUid = -2;

    private static int sysUid(Context c) {
        if (sSysUid == -2) {
            try {
                ApplicationInfo ai = c.getPackageManager()
                        .getApplicationInfo(Common.SYSTEMUI, 0);
                sSysUid = ai.uid;
            } catch (Throwable t) {
                sSysUid = -1;
            }
        }
        return sSysUid;
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        Context c = getContext();
        if (c == null) return null;
        int caller = Binder.getCallingUid();
        int sys = sysUid(c);
        if (sys < 0 || caller != sys) {
            Log.w(TAG, "reject provider call method=" + method + " uid=" + caller + " sys=" + sys);
            return null;
        }
        try {
            if (METHOD_PUSH_DATA.equals(method)) {
                String json = extras == null ? null : extras.getString(Common.EXTRA_SYNC_JSON);
                SyncReceiver.applySync(c, json);
            } else if (METHOD_RENEW.equals(method)) {
                String kind = extras == null ? null : extras.getString(Common.EXTRA_RENEW_KIND);
                SyncReceiver.startRenew(c, kind);
            }
        } catch (Throwable t) {
            Log.w(TAG, "provider call fail", t);
        }
        return null;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
