package io.github.mangi.balbar;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.io.File;

/**
 * 设置页：双卡话费/剩余流量、自动读取、显示样式。
 * 纯原生 View 构建（项目无 AndroidX 依赖）。
 */
public final class MainActivity extends Activity {

    private static final int REQ_SMS = 1001;

    // 双卡输入
    private EditText b1, b2, r1, r2;
    private EditText etPrefix, etSuffix, etFlowPrefix, etFlowSuffix, etInterval;
    private Switch swEnabled;
    private TextView tvPreview, tvA11y, tvPlan, tvMsg, tvTag1, tvTag2;

    private String plan1 = "", plan2 = "";
    private String name1 = "", name2 = "";
    private boolean show1 = true, show2 = true;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(buildUi());
        startKeepAlive();
        loadFromPrefs();
        if (getIntent() != null && getIntent().getBooleanExtra("read_cookie", false)) {
            getWindow().getDecorView().postDelayed(new Runnable() {
                @Override public void run() { readCookieFromUnicom(); }
            }, 500);
        }
        if (true) {
            // 手机管家套餐读取已停用（不可用），不再自动读取
        }
    }

    private SharedPreferences prefs() {
        return getSharedPreferences(Common.PREFS, MODE_PRIVATE);
    }

    // ------------------------------------------------------------------ UI

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(100), dp(20), dp(32));
        scroll.addView(root);

        // 标题
        TextView title = new TextView(this);
        title.setText("话费状态栏");
        title.setTextSize(26);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        root.addView(title, lp(-2, -2, 0, 2));

        TextView sub = new TextView(this);
        sub.setText("通知面板 · 流量信息位置");
        sub.setTextSize(13);
        sub.setAlpha(0.6f);
        root.addView(sub, lp(-2, -2, 0, 14));

        // ---- 状态卡
        LinearLayout status = card();
        tvPreview = new TextView(this);
        tvPreview.setTextSize(15);
        tvPreview.setLineSpacing(dp(4), 1f);
        status.addView(tvPreview);

        tvA11y = new TextView(this);
        tvA11y.setTextSize(12);
        tvA11y.setAlpha(0.75f);
        status.addView(tvA11y, lp(-1, -2, 8, 0));
        root.addView(status, lp(-1, -2, 0, 6));

        // ---- 双卡数据
        root.addView(section("双卡数据"));
        LinearLayout dataCard = card();
        tvTag1 = tag("卡 1");
        dataCard.addView(tvTag1);
        b1 = numberField(dataCard, "剩余话费（元）", "留空则不显示话费");
        r1 = textField(dataCard, "剩余流量", "留空则按「套餐 − 已用」自动算");
        tvTag2 = tag("卡 2");
        dataCard.addView(tvTag2);
        b2 = numberField(dataCard, "剩余话费（元）", "留空则不显示话费");
        r2 = textField(dataCard, "剩余流量", "留空则按「套餐 − 已用」自动算");

        Button save = new Button(this);
        save.setText("保存并刷新面板");
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveAndPush();
            }
        });
        dataCard.addView(save, lp(-1, -2, 12, 0));
        root.addView(dataCard, lp(-1, -2, 0, 4));

        // ---- 自动读取
        root.addView(section("自动读取"));
        LinearLayout autoCard = card();

        tvPlan = new TextView(this);
        tvPlan.setTextSize(13);
        tvPlan.setAlpha(0.8f);
        autoCard.addView(tvPlan, lp(-1, -2, 0, 10));

        Button a11y = new Button(this);
        a11y.setText("打开无障碍设置");
        a11y.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openA11ySettings();
            }
        });
        autoCard.addView(a11y, lp(-1, -2, 0, 6));

        Button readck = new Button(this);
        readck.setText("从联通 App 读取 Cookie（需 root）");
        readck.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                readCookieFromUnicom();
            }
        });
        autoCard.addView(readck, lp(-1, -2, 0, 6));

        etInterval = new EditText(this);
        etInterval.setInputType(InputType.TYPE_CLASS_NUMBER);
        etInterval.setTextSize(16);
        etInterval.setSingleLine(true);
        LinearLayout ivCol = new LinearLayout(this);
        ivCol.setOrientation(LinearLayout.VERTICAL);
        ivCol.addView(tag("联通自动更新间隔（分钟，1-1440）"));
        ivCol.addView(etInterval);
        autoCard.addView(ivCol, lp(-1, -2, 0, 6));

        Button saveInterval = new Button(this);
        saveInterval.setText("保存更新间隔并刷新");
        saveInterval.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveSettings();
            }
        });
        autoCard.addView(saveInterval, lp(-1, -2, 0, 0));

        TextView autoHint = new TextView(this);
        autoHint.setTextSize(12);
        autoHint.setAlpha(0.55f);
        autoHint.setText("联通走 App 内 Cookie 直接调接口；广电走「无障碍读屏」读首页数值。");
        autoCard.addView(autoHint, lp(-1, -2, 10, 0));
        root.addView(autoCard, lp(-1, -2, 0, 4));

        // ---- 显示样式
        root.addView(section("显示样式"));
        LinearLayout styleCard = card();
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        etPrefix = new EditText(this);
        etPrefix.setHint(Common.DEFAULT_PREFIX);
        etPrefix.setTextSize(16);
        etSuffix = new EditText(this);
        etSuffix.setHint(Common.DEFAULT_SUFFIX);
        etSuffix.setTextSize(16);
        LinearLayout col1 = new LinearLayout(this);
        col1.setOrientation(LinearLayout.VERTICAL);
        col1.addView(tag("话费前缀"));
        col1.addView(etPrefix);
        LinearLayout col2 = new LinearLayout(this);
        col2.setOrientation(LinearLayout.VERTICAL);
        col2.addView(tag("话费后缀"));
        col2.addView(etSuffix);
        row.addView(col1, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(col2, new LinearLayout.LayoutParams(0, -2, 1));
        styleCard.addView(row);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        etFlowPrefix = new EditText(this);
        etFlowPrefix.setHint(Common.DEFAULT_FLOW_PREFIX);
        etFlowPrefix.setTextSize(16);
        etFlowSuffix = new EditText(this);
        etFlowSuffix.setHint(Common.DEFAULT_FLOW_SUFFIX.isEmpty() ? "（空）" : Common.DEFAULT_FLOW_SUFFIX);
        etFlowSuffix.setTextSize(16);
        LinearLayout col3 = new LinearLayout(this);
        col3.setOrientation(LinearLayout.VERTICAL);
        col3.addView(tag("流量前缀"));
        col3.addView(etFlowPrefix);
        LinearLayout col4 = new LinearLayout(this);
        col4.setOrientation(LinearLayout.VERTICAL);
        col4.addView(tag("流量后缀"));
        col4.addView(etFlowSuffix);
        row2.addView(col3, new LinearLayout.LayoutParams(0, -2, 1));
        row2.addView(col4, new LinearLayout.LayoutParams(0, -2, 1));
        styleCard.addView(row2);

        swEnabled = new Switch(this);
        swEnabled.setText("在通知面板显示");
        styleCard.addView(swEnabled, lp(-1, -2, 12, 0));

        Button saveStyle = new Button(this);
        saveStyle.setText("保存样式并刷新");
        saveStyle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveSettings();
            }
        });
        styleCard.addView(saveStyle, lp(-1, -2, 12, 0));
        root.addView(styleCard, lp(-1, -2, 0, 4));

        // ---- 底部提示
        tvMsg = new TextView(this);
        tvMsg.setTextSize(12);
        tvMsg.setAlpha(0.6f);
        root.addView(tvMsg, lp(-1, -2, 16, 0));

        return scroll;
    }

    private LinearLayout card() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        int p = dp(16);
        l.setPadding(p, p, p, p);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x14808080);
        bg.setCornerRadius(dp(18));
        l.setBackground(bg);
        return l;
    }

    private TextView section(String t) {
        TextView tv = new TextView(this);
        tv.setText(t);
        tv.setTextSize(14);
        tv.setTypeface(null, android.graphics.Typeface.BOLD);
        tv.setAlpha(0.9f);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.topMargin = dp(22);
        p.bottomMargin = dp(8);
        tv.setLayoutParams(p);
        return tv;
    }

    private TextView tag(String t) {
        TextView tv = new TextView(this);
        tv.setText(t);
        tv.setTextSize(12);
        tv.setAlpha(0.65f);
        tv.setPadding(0, dp(6), 0, 0);
        return tv;
    }

    private EditText numberField(LinearLayout parent, String label, String hint) {
        EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        et.setHint(hint);
        et.setTextSize(16);
        et.setSingleLine(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(tag(label));
        col.addView(et);
        parent.addView(col);
        return et;
    }

    private EditText textField(LinearLayout parent, String label, String hint) {
        EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_TEXT);
        et.setHint(hint);
        et.setTextSize(16);
        et.setSingleLine(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(tag(label));
        col.addView(et);
        parent.addView(col);
        return et;
    }

    private LinearLayout.LayoutParams lp(int w, int h, int top, int bottom) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.topMargin = dp(top);
        p.bottomMargin = dp(bottom);
        return p;
    }

    // ------------------------------------------------------------- 读写

    private void loadFromPrefs() {
        SharedPreferences sp = prefs();
        String legacyB = sp.getString(Common.KEY_BALANCE, "");
        String legacyR = sp.getString(Common.KEY_REMAIN, "");
        String kb1 = sp.getString(Common.KEY_BALANCE1, legacyB);
        String kr1 = sp.getString(Common.KEY_REMAIN1, legacyR);
        b1.setText(kb1);
        b2.setText(sp.getString(Common.KEY_BALANCE2, ""));
        r1.setText(kr1);
        r2.setText(sp.getString(Common.KEY_REMAIN2, ""));
        if (!legacyB.isEmpty() || !legacyR.isEmpty()) {
            // 把旧的单值键迁移到卡1并清空，避免两张卡都显示同一个值
            prefs().edit()
                    .putString(Common.KEY_BALANCE1, kb1)
                    .putString(Common.KEY_REMAIN1, kr1)
                    .putString(Common.KEY_BALANCE, "")
                    .putString(Common.KEY_REMAIN, "")
                    .apply();
        }
        plan1 = sp.getString(Common.KEY_PLAN1, "");
        plan2 = sp.getString(Common.KEY_PLAN2, "");
        show1 = sp.getBoolean(Common.KEY_SHOW1, true);
        show2 = sp.getBoolean(Common.KEY_SHOW2, true);
        etPrefix.setText(sp.getString(Common.KEY_PREFIX, Common.DEFAULT_PREFIX));
        etSuffix.setText(sp.getString(Common.KEY_SUFFIX, Common.DEFAULT_SUFFIX));
        etFlowPrefix.setText(sp.getString(Common.KEY_FLOW_PREFIX, Common.DEFAULT_FLOW_PREFIX));
        etFlowSuffix.setText(sp.getString(Common.KEY_FLOW_SUFFIX, Common.DEFAULT_FLOW_SUFFIX));
        etInterval.setText(String.valueOf(sp.getInt(Common.KEY_API_INTERVAL, Common.DEFAULT_API_INTERVAL)));
        swEnabled.setChecked(sp.getBoolean(Common.KEY_ENABLED, true));
        name1 = detectCarrier(0);
        name2 = detectCarrier(1);
        refreshStatus();
    }

    /** 刷新顶部状态卡与套餐显示。 */
    private void refreshStatus() {
        SharedPreferences sp = prefs();
        boolean on = sp.getBoolean(Common.KEY_ENABLED, true);
        if (!on) {
            tvPreview.setText("已关闭显示");
        } else {
            String p = sp.getString(Common.KEY_PREFIX, Common.DEFAULT_PREFIX);
            String s = sp.getString(Common.KEY_SUFFIX, Common.DEFAULT_SUFFIX);
            tvPreview.setText(
                    line(sp, labelOf(0), 0, sp.getString(Common.KEY_BALANCE1, ""),
                            sp.getString(Common.KEY_REMAIN1, ""), p, s) + "\n"
                            + line(sp, labelOf(1), 1, sp.getString(Common.KEY_BALANCE2, ""),
                            sp.getString(Common.KEY_REMAIN2, ""), p, s));
        }
        tvA11y.setText(a11yOn() ? "无障碍读屏：已开启（联通/广电等可自动读）"
                : "无障碍读屏：未开启（点下面「打开无障碍设置」开启）");
        tvPlan.setText("数据来源：联通=接口 Cookie，广电=无障碍读屏");
        if (tvTag1 != null) tvTag1.setText("卡 1" + (name1.isEmpty() ? "" : " · " + name1));
        if (tvTag2 != null) tvTag2.setText("卡 2" + (name2.isEmpty() ? "" : " · " + name2));
    }

    private String line(SharedPreferences sp, String name, int slot, String bal, String remain,
                        String prefix, String suffix) {
        String plan = slot == 0 ? plan1 : plan2;
        boolean show = slot == 0 ? show1 : show2;
        if (!show) return name + "：不显示";
        StringBuilder sb = new StringBuilder(name).append("：");
        boolean any = false;
        if (remain != null && !remain.isEmpty()) {
            sb.append("本月剩余：").append(remain);
            any = true;
        } else if (!plan.isEmpty()) {
            sb.append("本月剩余：按套餐 ").append(plan).append(" 计算");
            any = true;
        }
        if (bal != null && !bal.isEmpty()) {
            if (any) sb.append(" ｜ ");
            sb.append(prefix).append(bal).append(suffix);
            any = true;
        }
        return any ? sb.toString() : name + "：暂无数据";
    }

    private void updateStatus(String text) {
        if (tvMsg != null) tvMsg.setText(text);
    }

    /** 只保存「显示样式 + 更新间隔 + 显示开关」，绝不动双卡数据/套餐/显示哪些卡。 */
    private void saveSettings() {
        String prefix = etPrefix.getText().toString();
        String suffix = etSuffix.getText().toString();
        String flowPrefix = etFlowPrefix.getText().toString();
        String flowSuffix = etFlowSuffix.getText().toString();
        int interval = Common.DEFAULT_API_INTERVAL;
        try {
            interval = Integer.parseInt(etInterval.getText().toString().trim());
        } catch (Throwable ignored) {
        }
        if (interval < 1) interval = 1;
        if (interval > 1440) interval = 1440;
        boolean enabled = swEnabled.isChecked();
        prefs().edit()
                .putString(Common.KEY_PREFIX, prefix)
                .putString(Common.KEY_SUFFIX, suffix)
                .putString(Common.KEY_FLOW_PREFIX, flowPrefix)
                .putString(Common.KEY_FLOW_SUFFIX, flowSuffix)
                .putInt(Common.KEY_API_INTERVAL, interval)
                .putBoolean(Common.KEY_ENABLED, enabled)
                .apply();
        Intent push = new Intent(Common.ACTION_PUSH).setPackage(Common.SYSTEMUI)
                .putExtra(Common.EXTRA_PREFIX, prefix)
                .putExtra(Common.EXTRA_SUFFIX, suffix)
                .putExtra(Common.EXTRA_FLOW_PREFIX, flowPrefix)
                .putExtra(Common.EXTRA_FLOW_SUFFIX, flowSuffix)
                .putExtra(Common.EXTRA_API_INTERVAL, interval)
                .putExtra(Common.EXTRA_ENABLED, enabled);
        sendBroadcast(push);
        updateStatus("已保存样式/间隔（未改动双卡数据）");
    }

    private void saveAndPush() {
        String v1 = b1.getText().toString().trim();
        String v2 = b2.getText().toString().trim();
        String m1 = r1.getText().toString().trim();
        String m2 = r2.getText().toString().trim();
        String prefix = etPrefix.getText().toString();
        String suffix = etSuffix.getText().toString();
        String flowPrefix = etFlowPrefix.getText().toString();
        String flowSuffix = etFlowSuffix.getText().toString();
        int interval = Common.DEFAULT_API_INTERVAL;
        try {
            interval = Integer.parseInt(etInterval.getText().toString().trim());
        } catch (Throwable ignored) {
        }
        if (interval < 1) interval = 1;
        if (interval > 1440) interval = 1440;
        boolean enabled = swEnabled.isChecked();
        prefs().edit()
                .putString(Common.KEY_BALANCE1, v1)
                .putString(Common.KEY_BALANCE2, v2)
                .putString(Common.KEY_REMAIN1, m1)
                .putString(Common.KEY_REMAIN2, m2)
                // 清掉旧的单值键，避免影响
                .putString(Common.KEY_BALANCE, "")
                .putString(Common.KEY_REMAIN, "")
                .putString(Common.KEY_PLAN1, plan1)
                .putString(Common.KEY_PLAN2, plan2)
                .putBoolean(Common.KEY_SHOW1, show1)
                .putBoolean(Common.KEY_SHOW2, show2)
                .putString(Common.KEY_PREFIX, prefix)
                .putString(Common.KEY_SUFFIX, suffix)
                .putString(Common.KEY_FLOW_PREFIX, flowPrefix)
                .putString(Common.KEY_FLOW_SUFFIX, flowSuffix)
                .putInt(Common.KEY_API_INTERVAL, interval)
                .putBoolean(Common.KEY_ENABLED, enabled)
                .apply();
        Intent push = new Intent(Common.ACTION_PUSH)
                .setPackage(Common.SYSTEMUI)
                .putExtra(Common.EXTRA_BALANCE1, v1)
                .putExtra(Common.EXTRA_BALANCE2, v2)
                .putExtra(Common.EXTRA_REMAIN1, m1)
                .putExtra(Common.EXTRA_REMAIN2, m2)
                .putExtra(Common.EXTRA_BALANCE, "")
                .putExtra(Common.EXTRA_REMAIN, "")
                .putExtra(Common.EXTRA_SHOW1, show1)
                .putExtra(Common.EXTRA_SHOW2, show2)
                .putExtra(Common.EXTRA_PREFIX, prefix)
                .putExtra(Common.EXTRA_SUFFIX, suffix)
                .putExtra(Common.EXTRA_FLOW_PREFIX, flowPrefix)
                .putExtra(Common.EXTRA_FLOW_SUFFIX, flowSuffix)
                .putExtra(Common.EXTRA_API_INTERVAL, interval)
                .putExtra(Common.EXTRA_ENABLED, enabled);
        if (!plan1.isEmpty()) push.putExtra(Common.EXTRA_PLAN1, plan1);
        if (!plan2.isEmpty()) push.putExtra(Common.EXTRA_PLAN2, plan2);
        sendBroadcast(push);
        refreshStatus();
        updateStatus("已保存并刷新面板");
        Toast.makeText(this, "已刷新通知面板", Toast.LENGTH_SHORT).show();
    }

    private void startKeepAlive() {
        try {
            Intent i = new Intent(this, KeepAlive.class);
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                startForegroundService(i);
            } else {
                startService(i);
            }
        } catch (Throwable ignored) {
        }
    }

    private void openA11ySettings() {
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS));
            updateStatus("请找到「话费状态栏」并开启；之后打开广电营业厅首页即可自动读取");
        } catch (Throwable t) {
            updateStatus("打开无障碍设置失败：" + t);
        }
    }

    private boolean a11yOn() {
        try {
            String s = android.provider.Settings.Secure.getString(getContentResolver(),
                    android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            return s != null && s.contains(getPackageName() + "/" + BalbarA11y.class.getName());
        } catch (Throwable t) {
            return false;
        }
    }

    /** 读 i管家套餐设置（需要 root，会弹一次授权），并把双卡显示策略一起推给 SystemUI。 */
    private void loadPlanFromManager() {
        updateStatus("正在读取手机管家设置…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                final PlanLoader.Result r = PlanLoader.load();
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (r.error != null && r.plan1.isEmpty()) {
                            updateStatus(r.error);
                            return;
                        }
                        plan1 = r.plan1;
                        plan2 = r.plan2;
                        show1 = r.show1;
                        show2 = r.show2;
                        saveAndPush();
                        updateStatus("手机管家套餐：卡1 " + (plan1.isEmpty() ? "未读取" : plan1)
                                + " ／ 卡2 " + (plan2.isEmpty() ? "未读取" : plan2));
                    }
                });
            }
        }).start();
    }

    // ------------------------------------------------------------- 短信

    private static String readStream(java.io.InputStream in) {
        if (in == null) return "";
        try {
            java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            return new String(b.toByteArray(), "UTF-8").trim();
        } catch (Throwable t) {
            return "";
        } finally {
            try { in.close(); } catch (Throwable ignored) { }
        }
    }

    /** 用 root 把联通 App 的 WebView Cookies 库复制出来，读明文 value，保存并注入 SystemUI。 */
    private void readCookieFromUnicom() {
        updateStatus("正在从联通 App 读取 Cookie（首次会弹 root 授权）…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                final File out = new File(getCacheDir(), "uc_cookies.db");
                final File sh = new File(getCacheDir(), "readck.sh");
                try {
                    if (out.exists()) out.delete();
                    String script = "#!/system/bin/sh\n"
                            + "set -- $(pidof com.sinovatech.unicom.ui)\n"
                            + "P=$1\n"
                            + "if [ -z \"$P\" ]; then\n"
                            + "  monkey -p com.sinovatech.unicom.ui -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1\n"
                            + "  sleep 6\n"
                            + "  set -- $(pidof com.sinovatech.unicom.ui)\n"
                            + "  P=$1\n"
                            + "fi\n"
                            + "[ -z \"$P\" ] && exit 3\n"
                            + "cp -f \"/proc/$P/root/data/data/com.sinovatech.unicom.ui/app_webview/Default/Cookies\" \"" + out.getAbsolutePath() + "\"\n"
                            + "chmod 666 \"" + out.getAbsolutePath() + "\"\n";
                    java.io.FileOutputStream fos = new java.io.FileOutputStream(sh);
                    fos.write(script.getBytes("UTF-8"));
                    fos.close();
                    Process p = Runtime.getRuntime().exec(new String[]{"/system/bin/su", "-c", "/system/bin/sh " + sh.getAbsolutePath()});
                    int rc = p.waitFor();
                    String se = readStream(p.getErrorStream());
                    android.util.Log.i("BalBarCookie", "su rc=" + rc + " err=" + se);
                    if (!out.exists() || out.length() == 0) {
                        final String msg = "读取失败（rc=" + rc + "）：" + (se == null || se.isEmpty() ? "请确认已给话费状态栏 root 授权，且联通 App 已登录" : se);
                        runOnUiThread(new Runnable() { public void run() { updateStatus(msg); Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show(); } });
                        return;
                    }
                    SQLiteDatabase db = SQLiteDatabase.openDatabase(out.getAbsolutePath(), null, SQLiteDatabase.OPEN_READONLY);
                    StringBuilder sb = new StringBuilder();
                    java.util.HashSet<String> seen = new java.util.HashSet<String>();
                    Cursor c = db.rawQuery("select name,value from cookies where host_key in ('.10010.com','m.client.10010.com','.m.client.10010.com') and length(value)>0 order by host_key,name", null);
                    while (c.moveToNext()) {
                        String name = c.getString(0);
                        String value = c.getString(1);
                        if (name == null || value == null || value.length() == 0) continue;
                        if (!seen.add(name)) continue;
                        if (sb.length() > 0) sb.append("; ");
                        sb.append(name).append("=").append(value);
                    }
                    c.close();
                    db.close();
                    String ck = sb.toString();
                    android.util.Log.i("BalBarCookie", "parsed cookie len=" + ck.length());
                    if (ck.length() < 60 || !(ck.contains("a_token=") || ck.contains("TOKEN_UID"))) {
                        final String msg = "读到 Cookie " + ck.length() + " 字符，但没有 a_token/TOKEN_UID（联通 App 可能未登录 WebView）";
                        runOnUiThread(new Runnable() { public void run() { updateStatus(msg); Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show(); } });
                        return;
                    }
                    final String cookie = ck;
                    runOnUiThread(new Runnable() {
                        public void run() {
                            saveCookie(cookie);
                            refreshStatus();
                        }
                    });
                } catch (final Throwable t) {
                    android.util.Log.w("BalBarCookie", "fail", t);
                    runOnUiThread(new Runnable() { public void run() { updateStatus("读取异常：" + t); } });
                }
            }
        }, "balbar-read-cookie").start();
    }

    private void saveCookie(String ck) {
        prefs().edit().putString(Common.KEY_API_COOKIE, ck)
                .putBoolean(Common.KEY_API_ON, true).apply();
        Intent push = new Intent(Common.ACTION_PUSH).setPackage(Common.SYSTEMUI)
                .putExtra(Common.EXTRA_API_COOKIE, ck)
                .putExtra(Common.EXTRA_API_ON, true)
                .putExtra(Common.EXTRA_API_APPID,
                        prefs().getString(Common.KEY_API_APPID, ""));
        sendBroadcast(push);
        updateStatus("已保存 Cookie（" + ck.length() + " 字符），已请求刷新，稍等…");
        Toast.makeText(this, "已保存 Cookie", Toast.LENGTH_SHORT).show();
        refreshApiMsgLater();
    }

    /** 保存 Cookie 后延迟读取 App 侧接口同步结果（UnicomApi 会把结果写进 api_msg），刷新底部状态。 */
    private void refreshApiMsgLater() {
        getWindow().getDecorView().postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    String m = prefs().getString(Common.KEY_API_MSG, "");
                    if (m != null && !m.isEmpty()) updateStatus(m);
                } catch (Throwable ignored) {
                }
            }
        }, 7000);
    }

    private void readSmsBalance() {
        if (checkSelfPermission(Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.READ_SMS,
                    Manifest.permission.RECEIVE_SMS}, REQ_SMS);
            return;
        }
        Uri uri = Uri.parse("content://sms/inbox");
        Cursor c = null;
        try {
            c = getContentResolver().query(uri, new String[]{"address", "body", "date"},
                    null, null, "date DESC");
            if (c == null) {
                updateStatus("读不到短信数据库");
                return;
            }
            int n = 0;
            String foundRemain = null;
            String foundBalance = null;
            while (c.moveToNext() && n < 60) {
                n++;
                String address = c.getString(0);
                String body = c.getString(1);
                if (foundRemain == null) foundRemain = BalanceParser.parseRemain(body);
                if (foundBalance == null) {
                    String b = BalanceParser.parse(body);
                    if (b != null && (BalanceParser.looksLikeCarrier(address) || body.contains("余额"))) {
                        foundBalance = b;
                    }
                }
                if (foundBalance != null && foundRemain != null) break;
            }
            if (foundBalance != null) b1.setText(foundBalance);
            if (foundRemain != null) r1.setText(foundRemain);
            if (foundBalance != null || foundRemain != null) {
                swEnabled.setChecked(true);
                saveAndPush();
                updateStatus("短信读取：话费 " + (foundBalance == null ? "—" : foundBalance)
                        + "，剩余流量 " + (foundRemain == null ? "—" : foundRemain) + "（已刷新）");
                return;
            }
            updateStatus("最近 " + n + " 条短信里没找到话费/剩余流量信息");
        } catch (Throwable t) {
            updateStatus("读取失败：" + t);
        } finally {
            if (c != null) c.close();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        if (requestCode == REQ_SMS) {
            for (int r : grantResults) {
                if (r == PackageManager.PERMISSION_GRANTED) {
                    readSmsBalance();
                    return;
                }
            }
            updateStatus("没有短信权限，无法自动读取（可手填）");
        }
    }
    /** 状态的短标签：卡1 · 中国联通 */
    private String labelOf(int slot) {
        String n = slot == 0 ? name1 : name2;
        return "卡" + (slot + 1) + (n == null || n.isEmpty() ? "" : " · " + n);
    }

    /** 自动识别卡槽运营商：先用读屏记录，再尝试系统订阅信息。 */
    private String detectCarrier(int slot) {
        String p = prefs().getString(slot == 0 ? Common.KEY_CARRIER1 : Common.KEY_CARRIER2, "");
        if (p != null && !p.isEmpty()) return p;
        try {
            android.telephony.SubscriptionManager sm =
                    (android.telephony.SubscriptionManager) getSystemService(
                            android.content.Context.TELEPHONY_SUBSCRIPTION_SERVICE);
            java.util.List<android.telephony.SubscriptionInfo> l =
                    sm == null ? null : sm.getActiveSubscriptionInfoList();
            if (l != null) {
                for (android.telephony.SubscriptionInfo si : l) {
                    if (si.getSimSlotIndex() == slot) {
                        String n = String.valueOf(si.getCarrierName());
                        if (!n.isEmpty() && !"null".equals(n)) return n;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return "";
    }
}
