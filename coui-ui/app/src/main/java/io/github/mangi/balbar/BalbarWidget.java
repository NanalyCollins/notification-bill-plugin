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

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * 桌面小组件（4×2 网格）：显示话费/流量等，字段/运营商可在 App 设置页自定义。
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

    public static void updateAll(Context ctx) {
        // SystemUI 进程不刷小组件：RemoteViews 的包名是 SystemUI，layout 是插件的 R，跨进程更新会失败
        if (Common.SYSTEMUI.equals(ctx.getPackageName())) return;
        try { CarrierSlots.sync(ctx); } catch (Throwable ignored) {}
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

        boolean card1 = sp.getBoolean(Common.KEY_WIDGET_CARD1, true);
        String c1 = nz(sp.getString(Common.KEY_CARRIER1, "联通"));
        if (c1.isEmpty()) c1 = "联通";
        boolean c1Unicom = c1.contains("联通");
        boolean d1 = card1;

        rv.setTextViewText(R.id.w_title, c1 + " · 话费流量");
        rv.setTextViewText(R.id.w_time, "更新 " + timeText(sp));

        String bal1 = nz(sp.getString(Common.KEY_BALANCE1, ""));
        String rem1 = nz(sp.getString(Common.KEY_REMAIN1, ""));
        String used = nz(sp.getString(Common.KEY_USED_FLOW, ""));
        String total = nz(sp.getString(Common.KEY_TOTAL_FLOW, ""));
        String pct = nz(sp.getString(Common.KEY_FLOW_PCT, ""));
        String pkg = nz(sp.getString(Common.KEY_PKG_NAME, ""));
        String voice = nz(sp.getString(Common.KEY_VOICE_REMAIN, ""));
        String point = nz(sp.getString(Common.KEY_POINT, ""));
        String star = nz(sp.getString(Common.KEY_STAR, ""));

        cell(rv, R.id.w_fee, d1 && on.contains("fee"), bal1.isEmpty() ? "" : bal1 + " 元");
        cell(rv, R.id.w_remain, d1 && on.contains("remain"), rem1);
        String usedTxt = used.isEmpty() ? "" : used + (pct.isEmpty() ? "" : " (" + pct + "%)");
        cell(rv, R.id.w_used, d1 && c1Unicom && on.contains("used"), usedTxt);
        cell(rv, R.id.w_total, d1 && c1Unicom && on.contains("total"), total);
        cell(rv, R.id.w_pkg, d1 && c1Unicom && on.contains("pkg"), pkg);
        cell(rv, R.id.w_voice, d1 && c1Unicom && on.contains("voice"), voice);
        cell(rv, R.id.w_point, d1 && c1Unicom && on.contains("point"), point);
        cell(rv, R.id.w_star, d1 && c1Unicom && on.contains("star"), star.isEmpty() ? "" : "V" + star);

        // 卡2（其它运营商，如广电）——底部一行
        boolean card2 = sp.getBoolean(Common.KEY_WIDGET_CARD2, true);
        String c2 = nz(sp.getString(Common.KEY_CARRIER2, ""));
        if (c2.isEmpty()) c2 = "其它运营商";
        String bal2 = nz(sp.getString(Common.KEY_BALANCE2, ""));
        String rem2 = nz(sp.getString(Common.KEY_REMAIN2, ""));
        boolean d2 = card2 && (!bal2.isEmpty() || !rem2.isEmpty());
        if (d2) {
            StringBuilder b = new StringBuilder(c2).append(" · ");
            if (!bal2.isEmpty()) b.append("话费 ").append(bal2).append(" 元 ");
            if (!rem2.isEmpty()) b.append("剩余 ").append(rem2);
            rv.setTextViewText(R.id.w_card2, b.toString().trim());
            rv.setViewVisibility(R.id.w_card2, View.VISIBLE);
        } else {
            rv.setViewVisibility(R.id.w_card2, View.GONE);
        }

        try {
            Intent open = new Intent(ctx, MainActivity.class);
            PendingIntent pi = PendingIntent.getActivity(ctx, 0, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            rv.setOnClickPendingIntent(R.id.w_root, pi);
        } catch (Throwable ignored) {
        }
        return rv;
    }

    /** 网格单元：可用且有值 → 显示值；否则显示「—」保持对齐。 */
    private static void cell(RemoteViews rv, int id, boolean enabled, String value) {
        String v = (enabled && value != null && !value.trim().isEmpty()) ? value.trim() : "—";
        rv.setTextViewText(id, v);
    }

    private static String timeText(SharedPreferences sp) {
        try {
            String ms = sp.getString(Common.KEY_API_LAST, "");
            long t = 0;
            if (ms != null && !ms.isEmpty()) t = Long.parseLong(ms.trim());
            if (t <= 0) return "点击刷新";
            return new SimpleDateFormat("MM-dd HH:mm", Locale.US).format(new Date(t));
        } catch (Throwable t) {
            return "";
        }
    }

    private static String nz(String s) {
        return s == null ? "" : s.trim();
    }
}
