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
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 桌面小组件：显示话费/流量等信息，字段/运营商可在 App 设置页自定义。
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

        rv.setTextViewText(R.id.w_title, c1 + " · 话费流量");
        rv.setTextViewText(R.id.w_time, "更新 " + timeText(sp));

        // 已用 + 进度条（仅联通）
        String used = nz(sp.getString(Common.KEY_USED_FLOW, ""));
        String total = nz(sp.getString(Common.KEY_TOTAL_FLOW, ""));
        String pct = nz(sp.getString(Common.KEY_FLOW_PCT, ""));
        boolean showUsed = d1 && c1Unicom && on.contains("used") && !used.isEmpty();
        if (showUsed) {
            StringBuilder u = new StringBuilder("已用 ").append(used);
            if (on.contains("total") && !total.isEmpty()) u.append(" / 总 ").append(total);
            if (!pct.isEmpty()) u.append(" · ").append(pct).append("%");
            rv.setTextViewText(R.id.w_used, u.toString());
            rv.setViewVisibility(R.id.w_used, View.VISIBLE);
            int pv = 0;
            try { pv = Math.max(0, Math.min(100, Integer.parseInt(pct.replaceAll("[^0-9]", "")))); } catch (Throwable ignored) {}
            rv.setProgressBar(R.id.w_bar, 100, pv, false);
            rv.setViewVisibility(R.id.w_bar, View.VISIBLE);
        } else {
            rv.setViewVisibility(R.id.w_used, View.GONE);
            rv.setViewVisibility(R.id.w_bar, View.GONE);
        }

        row(rv, R.id.w_remain, d1 && on.contains("remain") && !rem1.isEmpty(), "剩余流量", rem1, "");
        row(rv, R.id.w_fee, d1 && on.contains("fee") && !bal1.isEmpty(), "话费", bal1, " 元");
        String pkg = nz(sp.getString(Common.KEY_PKG_NAME, ""));
        row(rv, R.id.w_pkg, d1 && c1Unicom && on.contains("pkg") && !pkg.isEmpty(), "套餐", pkg, "");

        // 语音 / 积分 / 星级 合一行
        List<String> meta = new ArrayList<>();
        if (d1 && c1Unicom) {
            if (on.contains("voice")) { String v = nz(sp.getString(Common.KEY_VOICE_REMAIN, "")); if (!v.isEmpty()) meta.add("语音 " + v); }
            if (on.contains("point")) { String v = nz(sp.getString(Common.KEY_POINT, "")); if (!v.isEmpty()) meta.add("积分 " + v); }
            if (on.contains("star")) { String v = nz(sp.getString(Common.KEY_STAR, "")); if (!v.isEmpty()) meta.add("星级 V" + v); }
        }
        if (meta.isEmpty()) {
            rv.setViewVisibility(R.id.w_meta, View.GONE);
        } else {
            rv.setTextViewText(R.id.w_meta, String.join(" · ", meta));
            rv.setViewVisibility(R.id.w_meta, View.VISIBLE);
        }

        // ---- 卡2（其它运营商，如广电；数据来自无障碍） ----
        boolean card2 = sp.getBoolean(Common.KEY_WIDGET_CARD2, true);
        String c2 = nz(sp.getString(Common.KEY_CARRIER2, ""));
        if (c2.isEmpty()) c2 = "其它运营商";
        String bal2 = nz(sp.getString(Common.KEY_BALANCE2, ""));
        String rem2 = nz(sp.getString(Common.KEY_REMAIN2, ""));
        boolean d2 = card2 && (!bal2.isEmpty() || !rem2.isEmpty());
        rv.setViewVisibility(R.id.w_title2, d2 ? View.VISIBLE : View.GONE);
        if (d2) rv.setTextViewText(R.id.w_title2, c2 + " · 话费流量");
        row(rv, R.id.w_fee2, d2 && !bal2.isEmpty(), "话费", bal2, " 元");
        row(rv, R.id.w_remain2, d2 && !rem2.isEmpty(), "剩余流量", rem2, "");

        try {
            Intent open = new Intent(ctx, MainActivity.class);
            PendingIntent pi = PendingIntent.getActivity(ctx, 0, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            rv.setOnClickPendingIntent(R.id.w_root, pi);
        } catch (Throwable ignored) {
        }
        return rv;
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

    private static void row(RemoteViews rv, int id, boolean enabled, String label, String value, String unit) {
        if (enabled && value != null && !value.isEmpty()) {
            rv.setTextViewText(id, label + " " + value + unit);
            rv.setViewVisibility(id, View.VISIBLE);
        } else {
            rv.setViewVisibility(id, View.GONE);
        }
    }
}
