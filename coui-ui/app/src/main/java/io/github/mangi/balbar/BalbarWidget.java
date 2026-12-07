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
 * 桌面小组件：显示联通话费/流量等信息，字段/运营商可在 App 设置页自定义。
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

    /** 供别处（sync / 无障碍读到后）主动刷新所有小组件。 */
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

        // ---- 卡1（联通） ----
        boolean card1 = sp.getBoolean(Common.KEY_WIDGET_CARD1, true);
        String c1 = nz(sp.getString(Common.KEY_CARRIER1, "联通"));
        if (c1.isEmpty()) c1 = "联通";
        boolean c1Unicom = c1.contains("联通");
        String bal1 = nz(sp.getString(Common.KEY_BALANCE1, ""));
        String rem1 = nz(sp.getString(Common.KEY_REMAIN1, ""));
        boolean d1 = card1 && (!bal1.isEmpty() || !rem1.isEmpty());
        rv.setViewVisibility(R.id.w_title, d1 ? View.VISIBLE : View.GONE);
        if (d1) rv.setTextViewText(R.id.w_title, c1 + " · 话费流量");
        setRow(rv, R.id.w_fee, d1 && on.contains("fee"), "话费", bal1, " 元");
        setRow(rv, R.id.w_remain, d1 && on.contains("remain"), "剩余流量", rem1, "");
        String used = nz(sp.getString(Common.KEY_USED_FLOW, ""));
        String pct = nz(sp.getString(Common.KEY_FLOW_PCT, ""));
        setRow(rv, R.id.w_used, d1 && c1Unicom && on.contains("used"), "已用",
                used.isEmpty() ? "" : used + (pct.isEmpty() ? "" : " (" + pct + "%)"), "");
        setRow(rv, R.id.w_total, d1 && c1Unicom && on.contains("total"), "总量", nz(sp.getString(Common.KEY_TOTAL_FLOW, "")), "");
        setRow(rv, R.id.w_pkg, d1 && c1Unicom && on.contains("pkg"), "套餐", nz(sp.getString(Common.KEY_PKG_NAME, "")), "");
        setRow(rv, R.id.w_voice, d1 && c1Unicom && on.contains("voice"), "语音", nz(sp.getString(Common.KEY_VOICE_REMAIN, "")), "");
        setRow(rv, R.id.w_point, d1 && c1Unicom && on.contains("point"), "积分", nz(sp.getString(Common.KEY_POINT, "")), "");
        String star = nz(sp.getString(Common.KEY_STAR, ""));
        setRow(rv, R.id.w_star, d1 && c1Unicom && on.contains("star"), "星级", star.isEmpty() ? "" : "V" + star, "");

        // ---- 卡2（其它运营商，如广电；数据来自无障碍） ----
        boolean card2 = sp.getBoolean(Common.KEY_WIDGET_CARD2, true);
        String c2 = nz(sp.getString(Common.KEY_CARRIER2, ""));
        if (c2.isEmpty()) c2 = "其它运营商";
        String bal2 = nz(sp.getString(Common.KEY_BALANCE2, ""));
        String rem2 = nz(sp.getString(Common.KEY_REMAIN2, ""));
        boolean d2 = card2 && (!bal2.isEmpty() || !rem2.isEmpty());
        rv.setViewVisibility(R.id.w_title2, d2 ? View.VISIBLE : View.GONE);
        if (d2) rv.setTextViewText(R.id.w_title2, c2 + " · 话费流量");
        setRow(rv, R.id.w_fee2, d2, "话费", bal2, " 元");
        setRow(rv, R.id.w_remain2, d2, "剩余流量", rem2, "");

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
}
