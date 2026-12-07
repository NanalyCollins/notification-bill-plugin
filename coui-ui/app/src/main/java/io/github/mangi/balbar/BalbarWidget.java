package io.github.collins.balbar;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.RemoteViews;

import java.util.HashSet;
import java.util.Set;

/**
 * 桌面小组件：显示联通话费/流量等信息，字段可在 App 设置页自定义。
 * 数据来自本应用 prefs（同进程，可直接读）。
 */
public class BalbarWidget extends AppWidgetProvider {

    public static final String ACTION_REFRESH = "io.github.collins.balbar.WIDGET_REFRESH";

    @Override
    public void onUpdate(Context context, AppWidgetManager mgr, int[] ids) {
        for (int id : ids) mgr.updateAppWidget(id, build(context));
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (ACTION_REFRESH.equals(intent.getAction())) updateAll(context);
    }

    /** 供别处（sync 成功后）主动刷新所有小组件。 */
    public static void updateAll(Context ctx) {
        try {
            AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
            ComponentName cn = new ComponentName(ctx, BalbarWidget.class);
            int[] ids = mgr.getAppWidgetIds(cn);
            if (ids == null || ids.length == 0) return;
            RemoteViews rv = build(ctx);
            for (int id : ids) mgr.updateAppWidget(id, rv);
        } catch (Throwable ignored) {
        }
    }

    private static Set<String> enabledFields(SharedPreferences sp) {
        String s = sp.getString(Common.KEY_WIDGET_FIELDS, Common.DEFAULT_WIDGET_FIELDS);
        Set<String> set = new HashSet<>();
        if (s != null) for (String p : s.split(",")) if (!p.trim().isEmpty()) set.add(p.trim());
        return set;
    }

    private static RemoteViews build(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
        Set<String> on = enabledFields(sp);
        RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.widget_balbar);

        String carrier = sp.getString(Common.KEY_CARRIER1, "联通");
        if (carrier == null || carrier.isEmpty()) carrier = "联通";
        rv.setTextViewText(R.id.w_title, carrier + " · 话费流量");

        setRow(rv, R.id.w_fee, on.contains("fee"), "话费", nz(sp.getString(Common.KEY_BALANCE1, "")) , " 元");
        setRow(rv, R.id.w_remain, on.contains("remain"), "剩余流量", nz(sp.getString(Common.KEY_REMAIN1, "")), "");
        String used = nz(sp.getString(Common.KEY_USED_FLOW, ""));
        String pct = nz(sp.getString(Common.KEY_FLOW_PCT, ""));
        setRow(rv, R.id.w_used, on.contains("used"), "已用", used.isEmpty() ? "" :
                used + (pct.isEmpty() ? "" : " (" + pct + "%)"), "");
        setRow(rv, R.id.w_total, on.contains("total"), "总量", nz(sp.getString(Common.KEY_TOTAL_FLOW, "")), "");
        setRow(rv, R.id.w_pkg, on.contains("pkg"), "套餐", nz(sp.getString(Common.KEY_PKG_NAME, "")), "");
        setRow(rv, R.id.w_voice, on.contains("voice"), "语音", nz(sp.getString(Common.KEY_VOICE_REMAIN, "")), "");
        setRow(rv, R.id.w_point, on.contains("point"), "积分", nz(sp.getString(Common.KEY_POINT, "")), "");
        String star = nz(sp.getString(Common.KEY_STAR, ""));
        setRow(rv, R.id.w_star, on.contains("star"), "星级", star.isEmpty() ? "" : "V" + star, "");

        try {
            Intent open = new Intent(ctx, MainActivity.class);
            PendingIntent pi = PendingIntent.getActivity(ctx, 0, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            rv.setOnClickPendingIntent(R.id.w_root, pi);
        } catch (Throwable ignored) {
        }
        return rv;
    }

    private static String nz(String s) {
        return s == null ? "" : s.trim();
    }

    private static void setRow(RemoteViews rv, int id, boolean enabled, String label, String value, String unit) {
        if (enabled && value != null && !value.isEmpty()) {
            rv.setTextViewText(id, label + " " + value + unit);
            rv.setViewVisibility(id, View.VISIBLE);
        } else {
            rv.setViewVisibility(id, View.GONE);
        }
    }

    @Override
    public void onEnabled(Context context) {
        super.onEnabled(context);
    }
}
