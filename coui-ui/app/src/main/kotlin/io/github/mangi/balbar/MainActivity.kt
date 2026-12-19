package io.github.collins.balbar

import android.content.Context
import android.content.Intent
import android.app.AlertDialog
import android.net.Uri
import java.net.HttpURLConnection
import java.net.URL
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogPlacement
import com.itos.coui.dialog.Dialog
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.textfield.TextField
import com.itos.coui.floatingactionbutton.CouiFabColor
import com.itos.coui.floatingactionbutton.CouiFabDefaults
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.layout.Scaffold
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu
import com.itos.coui.menu.couiMenuAnchor
import com.itos.coui.menu.rememberCouiMenuAnchor
import com.itos.coui.navigation.CouiNavigationBarAction
import com.itos.coui.navigation.CouiNavigationItem
import com.itos.coui.navigation.NavigationBar
import com.itos.coui.search.rememberCouiSearchBarState
import com.itos.coui.switch.Switch
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import com.itos.coui.topappbar.CollapsingTopAppBar
import com.itos.coui.topappbar.CouiTopAppBarDefaults
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        if (Build.VERSION.SDK_INT >= 33) {
            try { requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 9) } catch (_: Throwable) {}
        }
        if (intent != null && intent.getBooleanExtra("test_alert", false)) {
            Ui.testAlert(this)
        }
        Ui.startForeground(this)
        val openAuto = getSharedPreferences(Common.PREFS, MODE_PRIVATE).getBoolean(Common.KEY_AUTO_ON_OPEN, true)
        if (openAuto && (intent == null || !intent.getBooleanExtra("read_cookie", false))) {
            window.decorView.postDelayed({ try { Ui.refreshAll(this) } catch (_: Throwable) {} }, 1200)
        }
        if (intent != null && intent.getBooleanExtra("read_cookie", false)) {
            window.decorView.postDelayed({ Ui.readCookieNow(this) }, 500)
        }
        if (intent != null && intent.getBooleanExtra("check_update", false)) {
            window.decorView.postDelayed({ Updater.check(this) }, 500)
        }
        // 启动时把 广电 session / 移动 cookie 推给 SystemUI，让它们在常驻侧定时刷新
        window.decorView.postDelayed({
            try { CbnApi.pushSessionToSystemUi(this) } catch (_: Throwable) {}
            try { CmccWeb.pushCookieToSystemUi(this) } catch (_: Throwable) {}
        }, 2000)
        setContent { CouiTheme { App() } }
    }
}

// ---------------------------------------------------------------- 数据

data class Snap(val t: Long, val c: String, val r: Double, val f: Double)

data class UiState(
    val carrier1: String,
    val carrier2: String,
    val apiMsg: String,
    val apiLast: String,
    val interval1: String,
    val interval2: String,
    val prefix: String,
    val suffix: String,
    val fprefix: String,
    val fsuffix: String,
    val enabled: Boolean,
    val autoOn: Boolean,
    val autoOpen: Boolean,
    val apiOk: Boolean,
    val usedFlow: String,
    val totalFlow: String,
    val flowPct: String,
    val pkgName: String,
    val voiceRemain: String,
    val smsRemain: String,
    val point: String,
    val cloudDisk: String,
    val cloudMachine: String,
    val flowPkgs: String,
    val star: String,
    val cbnOk: Boolean,
    val cbnLast: String,
    val cbnUsed: String,
    val cbnTotal: String,
    val cbnPct: String,
    val cbnVoice: String,
    val cbnPack: String,
    val cbnPkgs: String,
    val cmccOk: Boolean,
    val cmccLast: String,
    val cmccPack: String,
    val cmccUsed: String,
    val cmccTotal: String,
    val cmccPct: String,
    val cmccVoice: String,
    val cmccPkgs: String,
    val cmccFee: String,
    val cmccOwe: String,
    val cmccRealFee: String,
)

private fun readState(ctx: Context): UiState {
    val sp = ctx.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE)
    fun g(k: String, d: String) = sp.getString(k, d) ?: d
    return UiState(
        carrier1 = g(Common.KEY_CARRIER1, ""),
        carrier2 = g(Common.KEY_CARRIER2, ""),
        apiMsg = g(Common.KEY_API_MSG, "尚未拉取"),
        apiLast = g(Common.KEY_API_LAST, ""),
        interval1 = sp.getInt(Common.KEY_API_INTERVAL1, sp.getInt(Common.KEY_API_INTERVAL, Common.DEFAULT_API_INTERVAL)).toString(),
        interval2 = sp.getInt(Common.KEY_API_INTERVAL2, sp.getInt(Common.KEY_API_INTERVAL, Common.DEFAULT_API_INTERVAL)).toString(),
        prefix = g(Common.KEY_PREFIX, Common.DEFAULT_PREFIX),
        suffix = g(Common.KEY_SUFFIX, Common.DEFAULT_SUFFIX),
        fprefix = g(Common.KEY_FLOW_PREFIX, Common.DEFAULT_FLOW_PREFIX),
        fsuffix = g(Common.KEY_FLOW_SUFFIX, Common.DEFAULT_FLOW_SUFFIX),
        enabled = sp.getBoolean(Common.KEY_ENABLED, true),
        autoOn = sp.getBoolean(Common.KEY_AUTO_ON, true),
        autoOpen = sp.getBoolean(Common.KEY_AUTO_ON_OPEN, true),
        apiOk = sp.getBoolean(Common.KEY_API_OK, false),
        usedFlow = g(Common.KEY_USED_FLOW, ""),
        totalFlow = g(Common.KEY_TOTAL_FLOW, ""),
        flowPct = g(Common.KEY_FLOW_PCT, ""),
        pkgName = g(Common.KEY_PKG_NAME, ""),
        voiceRemain = g(Common.KEY_VOICE_REMAIN, ""),
        smsRemain = g(Common.KEY_SMS_REMAIN, ""),
        point = g(Common.KEY_POINT, ""),
        cloudDisk = g(Common.KEY_CLOUD_DISK, ""),
        cloudMachine = g(Common.KEY_CLOUD_MACHINE, ""),
        flowPkgs = g(Common.KEY_FLOW_PKGS, ""),
        star = g(Common.KEY_STAR, ""),
        cbnOk = sp.getBoolean(Common.KEY_CBN_OK, false),
        cbnLast = g(Common.KEY_CBN_LAST, ""),
        cbnUsed = g(Common.KEY_CBN_USED, ""),
        cbnTotal = g(Common.KEY_CBN_TOTAL, ""),
        cbnPct = g(Common.KEY_CBN_PCT, ""),
        cbnVoice = g(Common.KEY_CBN_VOICE, ""),
        cbnPack = g(Common.KEY_CBN_PACK, ""),
        cbnPkgs = g(Common.KEY_CBN_PKGS, ""),
        cmccOk = sp.getBoolean(Common.KEY_CMCC_OK, false),
        cmccLast = g(Common.KEY_CMCC_LAST, ""),
        cmccPack = g(Common.KEY_CMCC_PACK, ""),
        cmccUsed = g(Common.KEY_CMCC_USED, ""),
        cmccTotal = g(Common.KEY_CMCC_TOTAL, ""),
        cmccPct = g(Common.KEY_CMCC_PCT, ""),
        cmccVoice = g(Common.KEY_CMCC_VOICE, ""),
        cmccPkgs = g(Common.KEY_CMCC_PKGS, ""),
        cmccFee = g(Common.KEY_CMCC_FEE, ""),
        cmccOwe = g(Common.KEY_CMCC_OWE, ""),
        cmccRealFee = g(Common.KEY_CMCC_REALFEE, ""),
    )
}

private fun normCarrier(name: String): String = when {
    name.contains("联通") -> "联通"
    name.contains("广电") -> "广电"
    name.contains("移动") -> "移动"
    name.contains("电信") -> "电信"
    else -> name
}

private fun readSnaps(ctx: Context): List<Snap> {
    val out = ArrayList<Snap>()
    try {
        val arr = JSONArray(StatsStore.raw(ctx))
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(
                Snap(
                    o.optLong("t"),
                    normCarrier(o.optString("c", "")),
                    if (o.has("r")) o.optDouble("r", -1.0) else -1.0,
                    if (o.has("f")) o.optDouble("f", -1.0) else -1.0,
                )
            )
        }
    } catch (_: Throwable) {
    }
    return out
}

private fun fmtTime(t: Long): String {
    if (t <= 0) return ""
    return try {
        SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(t))
    } catch (_: Throwable) {
        ""
    }
}

private fun gb(v: Double): String {
    if (v < 0) return "--"
    return if (v >= 100) String.format(Locale.US, "%.1fGB", v)
    else String.format(Locale.US, "%.2fGB", v)
}

// ---------------------------------------------------------------- 基础件

@Composable
private fun T(text: String, kind: CouiTextKind = CouiTextKind.ItemTitle, color: Color = Color.Unspecified) {
    if (color == Color.Unspecified) Text(text = text, kind = kind)
    else Text(text = text, kind = kind, color = color)
}

@Composable
private fun VIcon(v: ImageVector, size: androidx.compose.ui.unit.Dp = 22.dp, tint: Color = Color.Unspecified) {
    Image(
        painter = rememberVectorPainter(v),
        contentDescription = null,
        modifier = Modifier.size(size),
        colorFilter = if (tint == Color.Unspecified) null else androidx.compose.ui.graphics.ColorFilter.tint(tint),
    )
}

@Composable
private fun RowDivider() {
    Divider(startIndent = CouiPageDefaults.rowPadding + CouiPageDefaults.iconSize + CouiPageDefaults.iconSpacing)
}

// ---------------------------------------------------------------- 入口

@Composable
private fun App() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val dark = CouiTheme.isDark
    val colors = CouiTheme.colorScheme

    var updVisible by remember { mutableStateOf(false) }
    var updTag by remember { mutableStateOf("") }
    var updForced by remember { mutableStateOf(false) }
    var updNotes by remember { mutableStateOf("") }
    var licVisible by remember { mutableStateOf(false) }
    var licText by remember { mutableStateOf("") }
    val curVer = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (_: Throwable) { "" }

    fun doCheck(silentIfLatest: Boolean) {
        scope.launch {
            val res = try {
                withContext(Dispatchers.IO) {
                    val t = fetchLatestTag()
                    if (t.isNullOrEmpty()) null
                    else if (cmpVer(t.replace("v", ""), curVer) <= 0) arrayOf(t, "latest", "")
                    else { val m = fetchReleaseMeta(t); arrayOf(t, if (m.first) "force" else "soft", m.second) }
                }
            } catch (_: Throwable) { null }
            if (res == null) {
                if (!silentIfLatest) try { Toast.makeText(ctx, "检查更新失败（网络）", Toast.LENGTH_LONG).show() } catch (_: Throwable) {}
                return@launch
            }
            if (res[1] == "latest") {
                if (!silentIfLatest) try { Toast.makeText(ctx, "已是最新版本（$curVer）", Toast.LENGTH_LONG).show() } catch (_: Throwable) {}
                return@launch
            }
            updTag = res[0]; updForced = res[1] == "force"; updNotes = res[2]; updVisible = true
        }
    }

    LaunchedEffect(Unit) { doCheck(true) }

    Dialog(
        visible = updVisible,
        onDismissRequest = { if (!updForced) updVisible = false },
        title = if (updForced) "请更新 $updTag（强制）" else "发现新版本 $updTag",
        message = updNotes.ifBlank { if (updForced) "发布者要求更新到 $updTag，请更新后使用。" else "有新版本可用，可在“关于”里检查更新。" },
        confirmAction = CouiDialogAction("去更新", onClick = {
            try {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/NanalyCollins/notification-bill-plugin/releases/latest")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Throwable) {}
            updVisible = false
            if (updForced) (ctx as? android.app.Activity)?.finish()
        }),
        dismissAction = if (updForced) null else CouiDialogAction("稍后", onClick = { updVisible = false }),
        material = null,
        backdrop = null,
    )

    Dialog(
        visible = licVisible,
        onDismissRequest = { licVisible = false },
        title = "开源许可 / 第三方声明",
        message = licText,
        confirmAction = CouiDialogAction("关闭", onClick = { licVisible = false }),
        material = null,
        backdrop = null,
    )

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var range by rememberSaveable { mutableIntStateOf(1) }
    var ver by remember { mutableIntStateOf(0) }
    val startManual = (LocalContext.current as? android.app.Activity)?.intent?.getBooleanExtra("show_manual", false) ?: false
    var showManual by rememberSaveable { mutableStateOf(startManual) }

    var dataVer by remember { mutableIntStateOf(0) }
    var detailCarrier by rememberSaveable { mutableStateOf<String?>(null) }
    val state = remember(ver, dataVer) { readState(ctx) }
    val snaps = remember(ver, dataVer) { readSnaps(ctx) }
    // 概览/统计自动跟随：每 4s 重读 prefs（后台同步写入后自动刷新界面）
    LaunchedEffect(Unit) {
        var tick = 0
        try { CarrierSlots.sync(ctx) } catch (_: Throwable) {}   // 启动即识别卡1/卡2 运营商
        while (true) {
            delay(4000)
            tick++
            if (tick % 8 == 0) { try { CarrierSlots.sync(ctx) } catch (_: Throwable) {} }
            dataVer++
        }
    }

    // 编辑态（设置页）
    var prefix by remember(ver) { mutableStateOf(state.prefix) }
    var suffix by remember(ver) { mutableStateOf(state.suffix) }
    var fprefix by remember(ver) { mutableStateOf(state.fprefix) }
    var fsuffix by remember(ver) { mutableStateOf(state.fsuffix) }
    var interval1 by remember(ver) { mutableStateOf(state.interval1) }
    var interval2 by remember(ver) { mutableStateOf(state.interval2) }
    var enabled by remember(ver) { mutableStateOf(state.enabled) }

    fun toast(s: String) = Toast.makeText(ctx, s, Toast.LENGTH_SHORT).show()

    fun doRefresh() {
        Ui.refreshAll(ctx)
        toast("正在自动读取各运营商…")
        scope.launch {
            delay(12000)
            Ui.snapshot(ctx)
            ver++
        }
    }

    fun saveStyle() {
        val sp = ctx.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE)
        sp.edit()
            .putString(Common.KEY_PREFIX, prefix)
            .putString(Common.KEY_SUFFIX, suffix)
            .putString(Common.KEY_FLOW_PREFIX, fprefix)
            .putString(Common.KEY_FLOW_SUFFIX, fsuffix)
            .putBoolean(Common.KEY_ENABLED, enabled)
            .apply()
        try {
            val i = Intent(Common.ACTION_PUSH).setPackage(Common.SYSTEMUI)
                .putExtra(Common.EXTRA_PREFIX, prefix)
                .putExtra(Common.EXTRA_SUFFIX, suffix)
                .putExtra(Common.EXTRA_FLOW_PREFIX, fprefix)
                .putExtra(Common.EXTRA_FLOW_SUFFIX, fsuffix)
                .putExtra(Common.EXTRA_ENABLED, enabled)
            ctx.sendBroadcast(i)
        } catch (_: Throwable) {
        }
        toast("显示样式已保存")
    }

    fun saveInterval() {
        val iv1 = interval1.trim().toIntOrNull()?.coerceIn(1, 1440) ?: 30
        val iv2 = interval2.trim().toIntOrNull()?.coerceIn(1, 1440) ?: 30
        interval1 = iv1.toString()
        interval2 = iv2.toString()
        ctx.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE).edit()
            .putInt(Common.KEY_API_INTERVAL1, iv1)
            .putInt(Common.KEY_API_INTERVAL2, iv2)
            .apply()
        Ui.reschedule(ctx)
        toast("刷新频率已保存：卡1 $iv1 分钟 / 卡2 $iv2 分钟")
    }

    LaunchedEffect(Unit) {
        Ui.snapshot(ctx)
        ver++
    }

    if (showManual) {
        ManualEntryDialog(
            ctx = ctx,
            carrier1 = state.carrier1,
            carrier2 = state.carrier2,
            onDismiss = { showManual = false },
            onSaved = { showManual = false; toast("已保存手动数据"); ver++ },
        )
    }

    // 二级页拦截系统返回：先回概览，不要直接退出 App
    androidx.activity.compose.BackHandler(enabled = detailCarrier != null) { detailCarrier = null }

    val scroll = rememberScrollState()
    val behavior = CouiTopAppBarDefaults.exitUntilCollapsedScrollBehavior(canScroll = { scroll.maxValue > 0 })
    val header = behavior.state
    val search = rememberCouiSearchBarState(false)
    val renderer = remember { CouiFloatingRenderer() }

    val titles = listOf("话费概览", "流量统计", "设置")
    val navItems = listOf(
        CouiNavigationItem("概览", CouiIcons.Filled.Grid, CouiIcons.Filled.Grid),
        CouiNavigationItem("统计", CouiIcons.Filled.CloudData, CouiIcons.Filled.CloudData),
        CouiNavigationItem("设置", CouiIcons.Filled.Setting, CouiIcons.Filled.Setting),
    )

    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(behavior.nestedScrollConnection),
        containerColor = colors.background,
        topBar = {
            // 统一 COUI 折叠标题栏：二级页只是换标题，保持折叠/搜索规范
            CollapsingTopAppBar(
                state = header,
                searchState = search,
                title = detailCarrier ?: titles[tab],
                color = colors.onSurface,
                backgroundColor = colors.background,
                dark = dark,
            )
        },
        bottomBar = {
            if (detailCarrier != null) return@Scaffold
            Box(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
            NavigationBar(
                modifier = Modifier.align(Alignment.BottomCenter),
                renderer = renderer,
                items = navItems,
                selectedIndex = tab,
                leftAction = CouiNavigationBarAction(
                    icon = CouiIcons.Filled.Radar,
                    contentDescription = "刷新",
                    onClick = { doRefresh() },
                ),
                rightAction = CouiNavigationBarAction(
                    icon = CouiIcons.Filled.Add,
                    contentDescription = "手动录入",
                    onClick = { showManual = true },
                ),
                dark = dark,
                onSelection = { tab = it; scope.launch { scroll.animateScrollTo(0) } },
            )
            }
        },
    ) { inner ->
        val padding: PaddingValues = header.contentPadding(inner, LocalDensity.current)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(padding)
                .padding(bottom = 16.dp)
        ) {
            val dc = detailCarrier
            if (dc != null) {
                CarrierDetailTab(state = state, carrier = dc, onBack = { detailCarrier = null })
            } else when (tab) {
                0 -> OverviewTab(state = state, snaps = snaps, onRefresh = { doRefresh() }, onDetail = { detailCarrier = it })
                1 -> StatsTab(snaps, range, onRange = { range = it }, dark = dark)
                else -> SettingsTab(
                    state.carrier1, state.carrier2, prefix, suffix, fprefix, fsuffix, interval1, interval2, enabled, state.autoOn, state.autoOpen,
                    onPrefix = { prefix = it }, onSuffix = { suffix = it },
                    onFprefix = { fprefix = it }, onFsuffix = { fsuffix = it },
                    onInterval1 = { interval1 = it }, onInterval2 = { interval2 = it }, onEnabled = { enabled = it },
                    onToggleAuto = { v -> ctx.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE).edit().putBoolean(Common.KEY_AUTO_ON, v).apply(); Ui.reschedule(ctx); ver++ },
                    onToggleAutoOpen = { v -> ctx.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE).edit().putBoolean(Common.KEY_AUTO_ON_OPEN, v).apply(); ver++ },
                    onSaveStyle = { saveStyle() }, onSaveInterval = { saveInterval() },
                    onReadCookie = { Ui.readCookieNow(ctx); toast("正在读取联通 Cookie…") },
                    onCheckUpdate = { doCheck(false) },
                    onShowLicense = {
                        try { licText = ctx.assets.open("THIRD_PARTY_NOTICES.txt").bufferedReader().readText() } catch (_: Throwable) { licText = "见仓库 THIRD-PARTY-NOTICES.md" }
                        licVisible = true
                    },
                    onOpenA11y = {
                        try {
                            ctx.startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        } catch (_: Throwable) {
                        }
                    },
                )
            }
        }
    }
}

// ---------------------------------------------------------------- 概览

@Composable
private fun OverviewTab(
    state: UiState,
    snaps: List<Snap>,
    onRefresh: () -> Unit,
    onDetail: (String) -> Unit,
) {
    val dark = CouiTheme.isDark
    val colors = CouiTheme.colorScheme
    val carriers = snaps.map { it.c }.distinct()

    Group(title = "登录状态") {
        Item(
            icon = { VIcon(CouiIcons.Filled.ShieldKey) },
            summary = { T(if (state.apiOk) "有效（最近拉取成功）" else "失效 / 需重新获取", CouiTextKind.ItemSummary) },
            trailing = { T(if (state.apiLast.isNotEmpty()) fmtTime(state.apiLast.toLongOrNull() ?: 0L) else "未同步", CouiTextKind.ItemValue) },
        ) { T("联通状态") }
        if (state.carrier1.contains("广电") || state.carrier2.contains("广电") || state.cbnLast.isNotEmpty()) {
            RowDivider()
            Item(
                icon = { VIcon(CouiIcons.Filled.ShieldCheck) },
                summary = { T(if (state.cbnOk) "有效（最近拉取成功）" else "未登录 / 需短信登录", CouiTextKind.ItemSummary) },
                trailing = { T(if (state.cbnLast.isNotEmpty()) fmtTime(state.cbnLast.toLongOrNull() ?: 0L) else "未同步", CouiTextKind.ItemValue) },
            ) { T("广电状态") }
        }
        if (state.carrier1.contains("移动") || state.carrier2.contains("移动") || state.cmccLast.isNotEmpty()) {
            RowDivider()
            Item(
                icon = { VIcon(CouiIcons.Filled.CloudData) },
                summary = { T(if (state.cmccOk) "有效（最近拉取成功）" else "无 Cookie / 已过期", CouiTextKind.ItemSummary) },
                trailing = { T(if (state.cmccLast.isNotEmpty()) fmtTime(state.cmccLast.toLongOrNull() ?: 0L) else "未同步", CouiTextKind.ItemValue) },
            ) { T("移动状态") }
        }
    }

    // 首页：卡一 / 卡二 各自选登录态（联通 / 广电 / 移动），两个不能选成一样的
    val ctxO = androidx.compose.ui.platform.LocalContext.current
    val spO = ctxO.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE)
    var login1 by remember { mutableStateOf(spO.getString(Common.KEY_SLOT1_LOGIN, "") ?: "") }
    var login2 by remember { mutableStateOf(spO.getString(Common.KEY_SLOT2_LOGIN, "") ?: "") }
    var menuSlot by remember { mutableStateOf(0) }
    val slotAnchor = rememberCouiMenuAnchor()

    fun saveLogin(slot: Int, value: String) {
        val sp = ctxO.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE)
        // 同一个运营商不能同时分配给两张卡：给了这张，另一张自动清掉，避免重复选
        if (slot == 1) {
            if (value == login2) { login2 = ""; sp.edit().putString(Common.KEY_SLOT2_LOGIN, "").apply() }
            login1 = value
            sp.edit().putString(Common.KEY_SLOT1_LOGIN, value).apply()
        } else {
            if (value == login1) { login1 = ""; sp.edit().putString(Common.KEY_SLOT1_LOGIN, "").apply() }
            login2 = value
            sp.edit().putString(Common.KEY_SLOT2_LOGIN, value).apply()
        }
        // 卡槽手动指定（移动那项）跟着同步：两张卡的登录态由这里决定，不再靠 KEY_CMCC_SLOT_MANUAL
        val cmccSlot = when {
            "移动" == login1 -> 1
            "移动" == login2 -> 2
            else -> 0
        }
        if (cmccSlot != 0) {
            sp.edit().putInt(Common.KEY_CMCC_SLOT_MANUAL, cmccSlot).apply()
        }
        Thread { try { CmccWeb.sync(ctxO) } catch (_: Throwable) {} }.start()
        onRefresh()
    }

    Group(title = "登录的卡", footer = "选定每张卡用哪个运营商的登录态；同一运营商不能同时给两张卡") {
        listOf(1 to login1, 2 to login2).forEachIndexed { i, (slotIdx, cur) ->
            if (i > 0) RowDivider()
            // 每行一个独立锚点，菜单贴着各自的行走
            val anchor = rememberCouiMenuAnchor()
            var open by remember { mutableStateOf(false) }
            Box {
                Item(
                    modifier = Modifier.couiMenuAnchor(anchor),
                    icon = { VIcon(CouiIcons.Filled.Phone) },
                    summary = {
                        val other = if (slotIdx == 1) login2 else login1
                        val opts = listOf("联通", "广电", "移动").filter { it != other }
                        T(if (cur.isEmpty()) "未选（可选：${opts.joinToString(" / ")}）" else "已选 $cur", CouiTextKind.ItemSummary)
                    },
                    trailing = { T(cur.ifEmpty { "未选" }, CouiTextKind.ItemValue) },
                    onClick = { anchor.open { open = true } },
                ) { T(if (slotIdx == 1) "卡一 登录态" else "卡二 登录态") }
                val phoneIcon = CouiIcons.Filled.Phone
                val other = if (slotIdx == 1) login2 else login1
                Menu(
                    expanded = open,
                    onDismissRequest = { open = false },
                    items = listOf("联通", "广电", "移动").map { op ->
                        CouiMenuItem(op, op, icon = phoneIcon, selected = cur == op, enabled = op != other)
                    },
                    onItemClick = { item -> saveLogin(slotIdx, item.value); open = false },
                    anchor = anchor,
                    showSelectionCheckmark = true,
                )
            }
        }
    }

    Group(title = "当前状态") {
        if (carriers.isEmpty()) {
            Item(icon = { VIcon(CouiIcons.Filled.CloudData) }) {
                T("暂无数据，点右下刷新或点击刷新", CouiTextKind.ItemSummary)
            }
        } else {
            carriers.forEachIndexed { idx, c ->
                if (idx > 0) RowDivider()
                val last = snaps.lastOrNull { it.c == c }
                val prev = snaps.dropLast(1).lastOrNull { it.c == c }
                val delta = if (last != null && prev != null && last.r >= 0 && prev.r >= 0) last.r - prev.r else 0.0
                Item(
                    icon = { VIcon(if (idx == 0) CouiIcons.Filled.Grid else CouiIcons.Filled.ShieldCheck) },
                    summary = {
                        val fee = if (last != null && last.f >= 0) String.format(Locale.US, "话费 %.2f 元", last.f) else "话费 --"
                        T(fee, CouiTextKind.ItemSummary)
                    },
                    trailing = {
                        val d = if (delta != 0.0) (if (delta > 0) " ↑" else " ↓") + gb(Math.abs(delta)) else ""
                        T(gb(last?.r ?: -1.0) + d, CouiTextKind.ItemValue)
                    },
                    onClick = { onDetail(c) },
                ) { T(c) }
            }
        }
    }

    Group(title = "操作", footer = "点击上方运营商可进入详情，查看套餐、已用/总量与逐包明细") {
        Item(
            icon = { VIcon(CouiIcons.Filled.Radar) },
            summary = { T("联通 / 广电 / 移动走官方接口；未接接口的运营商自动拉起营业厅读取后关闭", CouiTextKind.ItemSummary) },
            onClick = onRefresh,
        ) { T("立即刷新") }
    }
}
// ---------------------------------------------------------------- 运营商详情（COUI 二级页）

@Composable
private fun CarrierDetailTab(
    state: UiState,
    carrier: String,
    onBack: () -> Unit,
) {
    val isUnicom = carrier.contains("联通")
    val isCbn = carrier.contains("广电")

    Group {
        Item(
            icon = { VIcon(CouiIcons.Filled.Back) },
            summary = { T("返回概览", CouiTextKind.ItemSummary) },
            onClick = onBack,
        ) { T("返回") }
    }

    if (isUnicom) {
        Group(title = "套餐与余量") {
            if (state.pkgName.isNotEmpty()) {
                Item(icon = { VIcon(CouiIcons.Filled.Grid) },
                    summary = { T("套餐", CouiTextKind.ItemSummary) }) { T(state.pkgName) }
                RowDivider()
            }
            Item(icon = { VIcon(CouiIcons.Filled.CloudData) },
                summary = { T("已用流量", CouiTextKind.ItemSummary) },
                trailing = {
                    T(state.usedFlow + (if (state.flowPct.isNotEmpty()) " · " + state.flowPct + "%" else ""),
                        CouiTextKind.ItemValue)
                }) { T("已用") }
            RowDivider()
            Item(icon = { VIcon(CouiIcons.Filled.ShieldCheck) },
                summary = { T("总量", CouiTextKind.ItemSummary) },
                trailing = { T(state.totalFlow, CouiTextKind.ItemValue) }) { T("总量") }
        }
        if (state.flowPkgs.isNotEmpty()) {
            Group(title = "逐包明细") {
                var first = true
                state.flowPkgs.split("\n").forEach { line ->
                    if (line.isNotEmpty()) {
                        if (!first) RowDivider()
                        first = false
                        val seg = line.split("|")
                        Item(
                            icon = { VIcon(CouiIcons.Filled.CloudData) },
                            summary = { T(seg.getOrElse(1) { "" }, CouiTextKind.ItemSummary) },
                            trailing = { T(seg.getOrElse(2) { "" }, CouiTextKind.ItemValue) },
                        ) { T(seg.getOrElse(0) { "" }) }
                    }
                }
            }
        }
        val others = listOfNotNull(
            state.star.takeIf { it.isNotEmpty() }?.let { Triple(CouiIcons.Filled.ShieldCheck, "星级", "V$it") },
            state.voiceRemain.takeIf { it.isNotEmpty() }?.let { Triple(CouiIcons.Filled.Phone, "剩余语音", it) },
            state.smsRemain.takeIf { it.isNotEmpty() }?.let { Triple(CouiIcons.Filled.Grid, "剩余短信", it) },
            state.point.takeIf { it.isNotEmpty() }?.let { Triple(CouiIcons.Filled.ShieldCheck, "到期积分", it) },
            state.cloudDisk.takeIf { it.isNotEmpty() }?.let { Triple(CouiIcons.Filled.CloudData, "云盘", it) },
            state.cloudMachine.takeIf { it.isNotEmpty() }?.let { Triple(CouiIcons.Filled.Grid, "云智手机", it) },
        )
        if (others.isNotEmpty()) {
            Group(title = "其它信息") {
                others.forEachIndexed { i, (icon, label, value) ->
                    if (i > 0) RowDivider()
                    Item(
                        icon = { VIcon(icon) },
                        summary = { T(label, CouiTextKind.ItemSummary) },
                        trailing = { T(value, CouiTextKind.ItemValue) },
                    ) { T(label) }
                }
            }
        }
    }

    if (isCbn) {
        Group(title = "套餐与余量") {
            if (state.cbnPack.isNotEmpty()) {
                Item(icon = { VIcon(CouiIcons.Filled.CloudData) }, trailing = { T(state.cbnPack, CouiTextKind.ItemValue) }) { T("套餐") }
                RowDivider()
            }
            Item(icon = { VIcon(CouiIcons.Filled.CloudData) }, trailing = { T(state.cbnUsed + " (" + state.cbnPct + ")", CouiTextKind.ItemValue) }) { T("已用") }
            RowDivider()
            Item(icon = { VIcon(CouiIcons.Filled.CloudData) }, trailing = { T(state.cbnTotal, CouiTextKind.ItemValue) }) { T("总量") }
        }
        val pkgs = state.cbnPkgs.split("\n").filter { it.isNotBlank() }
        if (pkgs.isNotEmpty()) {
            Group(title = "逐包明细") {
                pkgs.forEachIndexed { i, line ->
                    if (i > 0) RowDivider()
                    val seg = line.split("|")
                    Item(
                        icon = { VIcon(CouiIcons.Filled.CloudData) },
                        summary = { T(seg.getOrElse(1) { "" }, CouiTextKind.ItemSummary) },
                        trailing = { T(seg.getOrElse(2) { "" }, CouiTextKind.ItemValue) },
                    ) { T(seg.getOrElse(0) { "" }) }
                }
            }
        }
        if (state.cbnVoice.isNotEmpty()) {
            Group(title = "其它信息") {
                Item(icon = { VIcon(CouiIcons.Filled.Phone) }, trailing = { T(state.cbnVoice + " 分钟", CouiTextKind.ItemValue) }) { T("剩余语音") }
            }
        }
    }

    if (carrier.contains("移动")) {
        if (state.cmccFee.isNotEmpty()) {
            Group(title = "话费") {
                Item(icon = { VIcon(CouiIcons.Filled.ShieldCheck) },
                    summary = { T("账户可用余额", CouiTextKind.ItemSummary) },
                    trailing = { T(state.cmccFee + " 元", CouiTextKind.ItemValue) }) { T("余额") }
                if (state.cmccRealFee.isNotEmpty()) {
                    RowDivider()
                    Item(icon = { VIcon(CouiIcons.Filled.CloudData) },
                        summary = { T("本月实时话费", CouiTextKind.ItemSummary) },
                        trailing = { T(state.cmccRealFee + " 元", CouiTextKind.ItemValue) }) { T("实时话费") }
                }
                if (state.cmccOwe.isNotEmpty() && state.cmccOwe != "0.00") {
                    RowDivider()
                    Item(icon = { VIcon(CouiIcons.Filled.SafeBox) },
                        summary = { T("欠费", CouiTextKind.ItemSummary) },
                        trailing = { T(state.cmccOwe + " 元", CouiTextKind.ItemValue) }) { T("欠费") }
                }
            }
        }
        Group(title = "套餐与余量") {
            if (state.cmccPack.isNotEmpty()) {
                Item(icon = { VIcon(CouiIcons.Filled.Grid) },
                    summary = { T("套餐", CouiTextKind.ItemSummary) }) { T(state.cmccPack) }
                RowDivider()
            }
            Item(icon = { VIcon(CouiIcons.Filled.CloudData) },
                summary = { T("已用流量", CouiTextKind.ItemSummary) },
                trailing = { T(state.cmccUsed + (if (state.cmccPct.isNotEmpty()) " · " + state.cmccPct + "%" else ""), CouiTextKind.ItemValue) }) { T("已用") }
            RowDivider()
            Item(icon = { VIcon(CouiIcons.Filled.ShieldCheck) },
                summary = { T("总量", CouiTextKind.ItemSummary) },
                trailing = { T(state.cmccTotal, CouiTextKind.ItemValue) }) { T("总量") }
        }
        val mPkgs = state.cmccPkgs.split("\n").filter { it.isNotBlank() }
        if (mPkgs.isNotEmpty()) {
            Group(title = "逐包明细") {
                mPkgs.forEachIndexed { i, line ->
                    if (i > 0) RowDivider()
                    val seg = line.split("|")
                    Item(
                        icon = { VIcon(CouiIcons.Filled.CloudData) },
                        summary = { T(seg.getOrElse(1) { "" }, CouiTextKind.ItemSummary) },
                        trailing = { T(seg.getOrElse(2) { "" }, CouiTextKind.ItemValue) },
                    ) { T(seg.getOrElse(0) { "" }) }
                }
            }
        }
        if (state.cmccVoice.isNotEmpty()) {
            Group(title = "其它信息") {
                Item(icon = { VIcon(CouiIcons.Filled.Phone) }, trailing = { T(state.cmccVoice + " 分钟", CouiTextKind.ItemValue) }) { T("剩余语音") }
            }
        }
    }

    if (!isUnicom && !isCbn && !carrier.contains("移动")) {
        Group(title = "说明") {
            Item(icon = { VIcon(CouiIcons.Filled.CloudData) },
                summary = { T("该运营商仅提供话费与剩余流量", CouiTextKind.ItemSummary) }) { T("无更多明细") }
        }
    }
}

// ---------------------------------------------------------------- 流量统计

@Composable
private fun StatsTab(snaps: List<Snap>, range: Int, onRange: (Int) -> Unit, dark: Boolean) {
    val colors = CouiTheme.colorScheme
    val now = System.currentTimeMillis()
    val cutoff = when (range) {
        0 -> now - 24L * 3600_000
        1 -> now - 7L * 24 * 3600_000
        2 -> now - 30L * 24 * 3600_000
        else -> 0L
    }
    val inRange = snaps.filter { it.t >= cutoff }
    val carriers = inRange.map { it.c }.distinct()

    // 区间选择
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        val labels = listOf("今天", "近7天", "近30天", "全部")
        labels.forEachIndexed { i, s ->
            val selected = range == i
            Box(
                Modifier
                    .padding(end = 8.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (selected) colors.accent else colors.container)
                    .clickable { onRange(i) }
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            ) {
                T(s, CouiTextKind.ItemValue, if (selected) colors.onAccent else colors.onSurfaceVariant)
            }
        }
    }

    Group(title = "区间用量") {
        if (carriers.isEmpty()) {
            Item { T("该时间段内没有记录，先刷新一次", CouiTextKind.ItemSummary) }
        } else {
            carriers.forEachIndexed { idx, c ->
                if (idx > 0) RowDivider()
                val list = inRange.filter { it.c == c && it.r >= 0 }
                val first = list.firstOrNull()?.r ?: -1.0
                val last = list.lastOrNull()?.r ?: -1.0
                val used = if (first >= 0 && last >= 0) first - last else 0.0
                Item(
                    icon = { VIcon(if (idx == 0) CouiIcons.Filled.Grid else CouiIcons.Filled.ShieldCheck) },
                    summary = { T(if (used > 0) "区间已用 ${gb(used)}" else "区间无明显消耗", CouiTextKind.ItemSummary) },
                    trailing = { T("现存 " + gb(last), CouiTextKind.ItemValue) },
                ) { T(c) }
            }
        }
    }

    Group(title = "趋势（剩余流量）", footer = "每个点为一次记录；Y 轴为实际剩余流量（GB）") {
        FlowChart(inRange, dark, Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), xMin = if (range == 3 && inRange.isNotEmpty()) inRange.minOf { it.t } else cutoff, xMax = now)
    }

    Group(title = "最近记录") {
        // 展示层按运营商去重：同一运营商值没变的重复记录只保留最新一条
        val dedup = ArrayList<Snap>()
        val idxOf = HashMap<String, Int>()
        for (sn in inRange) {
            val pi = idxOf[sn.c]
            if (pi != null) {
                val pv = dedup[pi]
                if (pv.r == sn.r && pv.f == sn.f) { dedup[pi] = sn; continue }
            }
            idxOf[sn.c] = dedup.size
            dedup.add(sn)
        }
        val recent = dedup.sortedBy { it.t }.takeLast(12).reversed()  // 按时间排序后取最近 12 条（最新在上）
        if (recent.isEmpty()) {
            Item { T("暂无记录", CouiTextKind.ItemSummary) }
        } else {
            recent.forEachIndexed { idx, s ->
                if (idx > 0) RowDivider()
                Item(
                    summary = { T(fmtTime(s.t), CouiTextKind.ItemSummary) },
                    trailing = {
                        val fee = if (s.f >= 0) String.format(Locale.US, "  ${'¥'}%.2f", s.f) else ""
                        T(gb(s.r) + fee, CouiTextKind.ItemValue)
                    },
                ) { T(s.c) }
            }
        }
    }
}

@Composable
private fun FlowChart(snaps: List<Snap>, dark: Boolean, modifier: Modifier, xMin: Long, xMax: Long) {
    val colors = CouiTheme.colorScheme
    val palette = listOf(colors.accent, Color(0xFF34C759), Color(0xFFFF9F0A), Color(0xFFBF5AF2))
    val carriers = snaps.map { it.c }.distinct()
    val valid = snaps.filter { it.r >= 0 }

    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp)) {
            carriers.forEachIndexed { ci, c ->
                val pts = valid.filter { it.c == c }.sortedBy { it.t }
                val cur = pts.lastOrNull()?.r
                val col = palette[ci % palette.size]
                Box(Modifier.padding(end = 4.dp, top = 4.dp).size(8.dp).clip(CircleShape).background(col))
                Spacer(Modifier.width(5.dp))
                T(c, CouiTextKind.ItemValue, colors.onSurface)
                if (cur != null) {
                    Spacer(Modifier.width(4.dp))
                    T(gb(cur), CouiTextKind.ItemValue, col)
                }
                Spacer(Modifier.width(14.dp))
            }
        }
        Box(Modifier.fillMaxWidth().height(170.dp)) {
            if (valid.size < 2 || carriers.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    T("记录不足，无法绘制趋势", CouiTextKind.ItemSummary, colors.onSurfaceVariant)
                }
                return@Box
            }
            val minT = xMin
            val maxT = xMax.coerceAtLeast(minT + 1)
            val vmaxAll = valid.maxOf { it.r }.coerceAtLeast(1.0)
            val spanAll = vmaxAll
            Canvas(Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)).background(colors.container)) {
                val axisW = 76f
                val padL = axisW
                val padR = size.width - 12f
                val padT = 16f
                val padB = size.height - 12f
                val np = android.graphics.Paint()
                np.isAntiAlias = true
                np.color = colors.onSurfaceVariant.toArgb()
                np.textSize = 22f
                np.textAlign = android.graphics.Paint.Align.RIGHT
                for (g in 0..3) {
                    val gy = padT + (padB - padT) * g / 3f
                    drawLine(
                        color = colors.outlineVariant.copy(alpha = 0.45f),
                        start = androidx.compose.ui.geometry.Offset(padL, gy),
                        end = androidx.compose.ui.geometry.Offset(padR, gy),
                        strokeWidth = 1f,
                    )
                    val v = vmaxAll * (1.0 - g / 3.0)
                    val label = if (v >= 10) String.format(Locale.US, "%.0f", v) else String.format(Locale.US, "%.1f", v)
                    drawContext.canvas.nativeCanvas.drawText(label, padL - 6f, gy + 9f, np)
                }
                carriers.forEachIndexed { ci, c ->
                    val pts = valid.filter { it.c == c }.sortedBy { it.t }
                    if (pts.isEmpty()) return@forEachIndexed
                    val color = palette[ci % palette.size]
                    fun px(t: Long) = padL + (padR - padL) * ((t - minT).toFloat() / (maxT - minT).toFloat())
                    fun py(v: Double) = padB - (padB - padT) * (v.toFloat() / spanAll.toFloat())
                    if (pts.size >= 2) {
                        val area = Path()
                        area.moveTo(px(pts.first().t), padB)
                        for (p in pts) area.lineTo(px(p.t), py(p.r))
                        area.lineTo(px(pts.last().t), padB)
                        area.close()
                        drawPath(area, color = color.copy(alpha = 0.12f))
                        val path = Path()
                        var first = true
                        for (p in pts) {
                            val x = px(p.t)
                            val y = py(p.r)
                            if (first) { path.moveTo(x, y); first = false } else path.lineTo(x, y)
                        }
                        drawPath(path, color = color, style = Stroke(width = 3f))
                    }
                    for (p in pts) {
                        drawCircle(color, 3.5f, androidx.compose.ui.geometry.Offset(px(p.t), py(p.r)))
                    }
                }
            }
        }
    }
}
// ---------------------------------------------------------------- 设置

@Composable
private fun SettingsTab(
    carrier1: String, carrier2: String,
    prefix: String, suffix: String, fprefix: String, fsuffix: String,
    interval1: String, interval2: String, enabled: Boolean, autoOn: Boolean, autoOpen: Boolean,
    onPrefix: (String) -> Unit, onSuffix: (String) -> Unit,
    onFprefix: (String) -> Unit, onFsuffix: (String) -> Unit,
    onInterval1: (String) -> Unit, onInterval2: (String) -> Unit, onEnabled: (Boolean) -> Unit, onToggleAuto: (Boolean) -> Unit, onToggleAutoOpen: (Boolean) -> Unit,
    onSaveStyle: () -> Unit, onSaveInterval: () -> Unit,
    onReadCookie: () -> Unit, onOpenA11y: () -> Unit, onCheckUpdate: () -> Unit, onShowLicense: () -> Unit,
) {
    val dark = CouiTheme.isDark
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val ver = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (_: Throwable) { "" }
    fun openUrl(u: String) {
        try {
            ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(u)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Throwable) {
        }
    }
    Group(title = "显示样式", footer = "每行格式：流量前缀+剩余+流量后缀 ｜ 话费前缀+余额+话费后缀") {
        InputItem("流量前缀", fprefix, onFprefix, dark, CouiIcons.Filled.CloudData)
        RowDivider()
        InputItem("流量后缀", fsuffix, onFsuffix, dark, CouiIcons.Filled.CloudData)
        RowDivider()
        InputItem("话费前缀", prefix, onPrefix, dark, CouiIcons.Filled.ShieldCheck)
        RowDivider()
        InputItem("话费后缀", suffix, onSuffix, dark, CouiIcons.Filled.ShieldCheck)
        RowDivider()
        Item(
            icon = { VIcon(CouiIcons.Filled.SquareEyeClosed) },
            trailing = { Switch(checked = enabled, onCheckedChange = { onEnabled(it) }, dark = dark) },
        ) { T("在通知面板显示") }
        RowDivider()
        Item(icon = { VIcon(CouiIcons.Filled.SafeBox) }, onClick = onSaveStyle) {
            T("保存样式并刷新")
        }
    }

    Group(title = "自动刷新", footer = "关闭后不再定时拉起运营商 / 刷新，仍可手动刷新") {
        Item(
            icon = { VIcon(CouiIcons.Filled.Radar) },
            summary = { T(if (autoOn) "已启用定时刷新" else "已关闭定时刷新", CouiTextKind.ItemSummary) },
            trailing = { Switch(checked = autoOn, onCheckedChange = onToggleAuto, dark = dark) },
        ) { T("自动刷新") }
        RowDivider()
        Item(
            icon = { VIcon(CouiIcons.Filled.SquareEyeClosed) },
            summary = { T(if (autoOpen) "每次打开 App 自动获取" else "打开 App 不自动获取", CouiTextKind.ItemSummary) },
            trailing = { Switch(checked = autoOpen, onCheckedChange = onToggleAutoOpen, dark = dark) },
        ) { T("打开 App 时自动获取信息") }
        RowDivider()
        InputItem("卡1 · ${carrier1.ifBlank { "未知" }} 刷新频率（分钟）", interval1, onInterval1, dark, CouiIcons.Filled.Phone)
        RowDivider()
        InputItem("卡2 · ${carrier2.ifBlank { "未知" }} 刷新频率（分钟）", interval2, onInterval2, dark, CouiIcons.Filled.Phone)
        RowDivider()
        Item(icon = { VIcon(CouiIcons.Filled.SafeBox) }, onClick = onSaveInterval) {
            T("保存更新间隔并刷新")
        }
    }

    WidgetFieldsGroup(carrier1 = carrier1, carrier2 = carrier2)

    Group(title = "登录态") {
        Item(
            icon = { VIcon(CouiIcons.Filled.ShieldKey) },
            summary = { T("root 读联通 App 的 WebView Cookie（明文）", CouiTextKind.ItemSummary) },
            onClick = onReadCookie,
        ) { T("从联通 App 读取 Cookie（需 root）") }
        RowDivider()
        Item(
            icon = { VIcon(CouiIcons.Filled.Radar) },
            summary = { T("重启 SystemUI 使通知栏 Hook 生效", CouiTextKind.ItemSummary) },
            onClick = {
                Ui.restartSystemUi(ctx)
                try { android.widget.Toast.makeText(ctx, "已重启 SystemUI", android.widget.Toast.LENGTH_SHORT).show() } catch (_: Throwable) {}
            },
        ) { T("重启 SystemUI") }
    }


    var cbnPhone by remember { mutableStateOf("") }
    var cbnCode by remember { mutableStateOf("") }
    Group(title = "广电接口登录", footer = "短信验证码登录后，广电余量走接口（不再依赖无障碍/拉起 App）") {
        Item(icon = { VIcon(CouiIcons.Filled.Phone) }) {
            TextField(value = cbnPhone, onValueChange = { cbnPhone = it }, title = "广电手机号", placeholder = "192...")
        }
        RowDivider()
        Item(icon = { VIcon(CouiIcons.Filled.ShieldKey) }) {
            TextField(value = cbnCode, onValueChange = { cbnCode = it }, title = "短信验证码", placeholder = "6 位")
        }
        RowDivider()
        Item(
            icon = { VIcon(CouiIcons.Filled.CloudData) },
            summary = { T("把验证码发到上面的手机号", CouiTextKind.ItemSummary) },
            onClick = {
                val p = cbnPhone.trim()
                Thread {
                    val ok = CbnApi.sendCode(p)
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        android.widget.Toast.makeText(ctx, if (ok) "验证码已发送" else "发送失败", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }.start()
            },
        ) { T("发送验证码") }
        RowDivider()
        Item(
            icon = { VIcon(CouiIcons.Filled.ShieldCheck) },
            summary = { T("登录并立即拉取广电余量", CouiTextKind.ItemSummary) },
            onClick = {
                val p = cbnPhone.trim(); val c = cbnCode.trim()
                Thread {
                    val ok = CbnApi.login(ctx, p, c) && CbnApi.sync(ctx)
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        android.widget.Toast.makeText(ctx, if (ok) "登录成功，已刷新广电数据" else "登录失败", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }.start()
            },
        ) { T("登录并刷新") }
    }
    RowDivider()

    var cmccPhone by remember { mutableStateOf("") }
    var cmccCode by remember { mutableStateOf("") }
    var cmccCookie by remember { mutableStateOf("") }
    Group(title = "移动网页登录", footer = "wx.10086.cn 登录态。移动短信码接口经常返回 4050（次数上限/限流），此时请用「粘贴 Cookie」；Cookie 里需含 d.sid 与 riskToken") {
        Item(
            icon = { VIcon(CouiIcons.Filled.CloudData) },
            summary = { T("打开移动绑定登录页；登录后回来点下一个按钮读 Cookie", CouiTextKind.ItemSummary) },
            onClick = {
                try {
                    // 直接用默认浏览器打开（不再弹选择器，避免跳来跳去）
                    val url = "https://wx.10086.cn/website/bind/bindAccount/new?ys=2136959FW5611000001&yx=&touch_id="
                    val view = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    ctx.startActivity(view)
                } catch (_: Throwable) {}
            },
        ) { T("浏览器登录（打开绑定页）") }
        RowDivider()
        Item(
            icon = { VIcon(CouiIcons.Filled.ShieldKey) },
            summary = { T("从浏览器 Cookies 库读 wx.10086.cn 的 d.sid / riskToken", CouiTextKind.ItemSummary) },
            onClick = {
                Thread {
                    // 填了手机号就记下来：双卡都是移动时用它比对 SIM 号码，只改登录态那张卡的通知栏行
                    try {
                        val typed = cmccPhone.trim()
                        if (typed.isNotEmpty()) {
                            ctx.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE).edit()
                                .putString(Common.KEY_CMCC_PHONE, Common.normPhone(typed)).apply()
                        }
                    } catch (_: Throwable) {}
                    val ok = CmccCookieFinder.read(ctx) && CmccWeb.sync(ctx)
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        android.widget.Toast.makeText(ctx, if (ok) "已从浏览器读到 Cookie 并刷新移动数据" else "读不到浏览器 Cookie（请先在浏览器里登录）", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }.start()
            },
        ) { T("从浏览器读 Cookie 并刷新") }
        RowDivider()
        Item(icon = { VIcon(CouiIcons.Filled.Phone) }) {
            TextField(value = cmccPhone, onValueChange = { cmccPhone = it }, title = "移动手机号", placeholder = "138...")
        }
        RowDivider()
        Item(icon = { VIcon(CouiIcons.Filled.ShieldKey) }) {
            TextField(value = cmccCode, onValueChange = { cmccCode = it }, title = "短信验证码", placeholder = "6 位")
        }
        RowDivider()
        Item(
            icon = { VIcon(CouiIcons.Filled.Phone) },
            summary = { T("需已有 Cookie（含 riskToken）", CouiTextKind.ItemSummary) },
            onClick = {
                val p = cmccPhone.trim()
                Thread {
                    val ok = CmccWeb.sendCode(ctx, p)
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        android.widget.Toast.makeText(ctx, if (ok) "移动验证码已发送" else "移动发码失败：常见为限流(4050)，请改用下方「粘贴 Cookie」或等次日再试", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }.start()
            },
        ) { T("发送移动验证码") }
        RowDivider()
        Item(
            icon = { VIcon(CouiIcons.Filled.ShieldCheck) },
            summary = { T("提交验证码并拉取移动余量", CouiTextKind.ItemSummary) },
            onClick = {
                val p = cmccPhone.trim(); val c = cmccCode.trim()
                Thread {
                    val ok = CmccWeb.login(ctx, p, c) && CmccWeb.sync(ctx)
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        android.widget.Toast.makeText(ctx, if (ok) "移动登录成功" else "登录失败", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }.start()
            },
        ) { T("移动登录并刷新") }
        RowDivider()
        Item(icon = { VIcon(CouiIcons.Filled.ShieldKey) }) {
            TextField(value = cmccCookie, onValueChange = { cmccCookie = it }, title = "移动 Cookie（粘贴）", placeholder = "d.sid=...; riskToken=...")
        }
        RowDivider()
        Item(
            icon = { VIcon(CouiIcons.Filled.CloudData) },
            summary = { T("保存粘贴的 Cookie 并立即拉一次", CouiTextKind.ItemSummary) },
            onClick = {
                val ck = cmccCookie.trim()
                if (ck.isNotEmpty()) {
                    ctx.getSharedPreferences(Common.PREFS, android.content.Context.MODE_PRIVATE).edit().putString(Common.KEY_CMCC_COOKIE, ck).apply()
                    Thread {
                        val ok = CmccWeb.sync(ctx)
                        android.os.Handler(android.os.Looper.getMainLooper()).post {
                            android.widget.Toast.makeText(ctx, if (ok) "移动数据已刷新" else "拉取失败", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }.start()
                }
            },
        ) { T("保存 Cookie 并刷新") }
    }
    RowDivider()

    Group(title = "关于", footer = "通知栏话费插件 · LSPosed 模块") {
        Item(
            icon = { VIcon(CouiIcons.Filled.SafeBox) },
            summary = { T("当前版本", CouiTextKind.ItemSummary) },
            trailing = { T(ver, CouiTextKind.ItemValue) },
        ) { T("版本") }
        RowDivider()
        Item(
            icon = { VIcon(CouiIcons.Filled.CloudData) },
            summary = { T("github.com/NanalyCollins/notification-bill-plugin", CouiTextKind.ItemSummary) },
            onClick = { openUrl("https://github.com/NanalyCollins/notification-bill-plugin") },
        ) { T("项目仓库") }
        RowDivider()
        Item(
            icon = { VIcon(CouiIcons.Filled.Radar) },
            summary = { T("对比 GitHub 最新 Release", CouiTextKind.ItemSummary) },
            onClick = { onCheckUpdate() },
        ) { T("检查更新") }
        RowDivider()
        Item(
            icon = { VIcon(CouiIcons.Filled.Grid) },
            summary = { T("github.com/ItosEO/COUI-Kit", CouiTextKind.ItemSummary) },
            onClick = { openUrl("https://github.com/ItosEO/COUI-Kit") },
        ) { T("COUI-Kit 仓库") }
        RowDivider()
        Item(
            icon = { VIcon(CouiIcons.Filled.SafeBox) },
            summary = { T("第三方开源许可声明 / MPL-2.0", CouiTextKind.ItemSummary) },
            onClick = { onShowLicense() },
        ) { T("开源许可") }
    }
}


@Composable
private fun InputItem(label: String, value: String, onChange: (String) -> Unit, dark: Boolean, icon: androidx.compose.ui.graphics.vector.ImageVector? = null) {
    val colors = CouiTheme.colorScheme
    Item(
        icon = { if (icon != null) VIcon(icon) else Box(Modifier.size(CouiPageDefaults.iconSize)) },
        trailing = {
            Box(
                Modifier
                    .width(150.dp)
                    .height(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.container)
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                BasicTextField(
                    value = value,
                    onValueChange = onChange,
                    singleLine = true,
                    textStyle = TextStyle(color = colors.onSurface, fontSize = 14.sp),
                    cursorBrush = SolidColor(colors.accent),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
    ) { T(label, CouiTextKind.ItemTitle) }
}



// ---------------------------------------------------------------- 手动录入弹窗（COUI Dialog + TextField）

@Composable
private fun ManualEntryDialog(
    ctx: Context,
    carrier1: String,
    carrier2: String,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val dark = CouiTheme.isDark
    val sp = ctx.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE)
    var b1 by remember { mutableStateOf(sp.getString(Common.KEY_BALANCE1, "") ?: "") }
    var r1 by remember { mutableStateOf(sp.getString(Common.KEY_REMAIN1, "") ?: "") }
    var b2 by remember { mutableStateOf(sp.getString(Common.KEY_BALANCE2, "") ?: "") }
    var r2 by remember { mutableStateOf(sp.getString(Common.KEY_REMAIN2, "") ?: "") }

    fun save() {
        val ed = sp.edit()
        ed.putString(Common.KEY_BALANCE1, b1.trim())
        ed.putString(Common.KEY_REMAIN1, r1.trim())
        ed.putString(Common.KEY_BALANCE2, b2.trim())
        ed.putString(Common.KEY_REMAIN2, r2.trim())
        if ((sp.getString(Common.KEY_CARRIER1, "") ?: "").isEmpty()) ed.putString(Common.KEY_CARRIER1, carrier1)
        if ((sp.getString(Common.KEY_CARRIER2, "") ?: "").isEmpty()) ed.putString(Common.KEY_CARRIER2, carrier2)
        ed.putBoolean(Common.KEY_ENABLED, true)
        ed.apply()
        try {
            val i = Intent(Common.ACTION_PUSH).setPackage(Common.SYSTEMUI)
            i.putExtra(Common.EXTRA_BALANCE1, b1.trim())
            i.putExtra(Common.EXTRA_REMAIN1, r1.trim())
            i.putExtra(Common.EXTRA_BALANCE2, b2.trim())
            i.putExtra(Common.EXTRA_REMAIN2, r2.trim())
            i.putExtra(Common.EXTRA_ENABLED, true)
            ctx.sendBroadcast(i)
        } catch (_: Throwable) {
        }
        Ui.snapshot(ctx)
        onSaved()
    }

    Dialog(
        onDismissRequest = onDismiss,
        confirmAction = CouiDialogAction("保存", { save() }),
        dismissAction = CouiDialogAction("取消", { onDismiss() }),
        dark = dark,
        placement = CouiDialogPlacement.Center,
        title = "手动录入",
    ) {
        TextField(value = b1, onValueChange = { b1 = it }, title = carrier1.ifBlank { "卡1" } + " · 剩余话费", placeholder = "元")
        Spacer(Modifier.height(8.dp))
        TextField(value = r1, onValueChange = { r1 = it }, title = carrier1.ifBlank { "卡1" } + " · 剩余流量", placeholder = "如 20GB")
        Spacer(Modifier.height(14.dp))
        TextField(value = b2, onValueChange = { b2 = it }, title = carrier2.ifBlank { "卡2" } + " · 剩余话费", placeholder = "元")
        Spacer(Modifier.height(8.dp))
        TextField(value = r2, onValueChange = { r2 = it }, title = carrier2.ifBlank { "卡2" } + " · 剩余流量", placeholder = "如 20GB")
    }
}

@Composable
private fun WidgetFieldsGroup(carrier1: String = "", carrier2: String = "") {
    val ctx = LocalContext.current
    val dark = CouiTheme.isDark
    var rev by remember { mutableIntStateOf(0) }
    val fields = listOf(
        "fee" to "话费", "remain" to "剩余流量", "used" to "已用流量", "total" to "总量",
        "pkg" to "套餐", "voice" to "剩余语音", "point" to "积分", "star" to "星级",
    )
    val sp = ctx.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE)
    val enabled = remember(rev) {
        (sp.getString(Common.KEY_WIDGET_FIELDS, Common.DEFAULT_WIDGET_FIELDS) ?: "")
            .split(",").filter { it.isNotBlank() }.toSet()
    }
    Group(title = "桌面小组件", footer = "长按桌面空白处 → 小组件 → 添加「通知栏话费插件」；卡1/卡2 是否加入；下面勾选卡1要显示的字段") {
        val card1On = sp.getBoolean(Common.KEY_WIDGET_CARD1, true)
        val card2On = sp.getBoolean(Common.KEY_WIDGET_CARD2, true)
        Item(
            icon = { VIcon(CouiIcons.Filled.Phone) },
            summary = { T(if (card1On) "显示" else "隐藏", CouiTextKind.ItemSummary) },
            trailing = {
                Switch(checked = card1On, dark = dark, onCheckedChange = { v ->
                    sp.edit().putBoolean(Common.KEY_WIDGET_CARD1, v).apply()
                    BalbarWidget.updateAll(ctx); rev++
                })
            },
        ) { T("卡1" + (if (carrier1.isNotBlank()) " · " + carrier1 else "（当前无卡）")) }
        RowDivider()
        Item(
            icon = { VIcon(CouiIcons.Filled.Phone) },
            summary = { T(if (card2On) "显示" else "隐藏", CouiTextKind.ItemSummary) },
            trailing = {
                Switch(checked = card2On, dark = dark, onCheckedChange = { v ->
                    sp.edit().putBoolean(Common.KEY_WIDGET_CARD2, v).apply()
                    BalbarWidget.updateAll(ctx); rev++
                })
            },
        ) { T("卡2" + (if (carrier2.isNotBlank()) " · " + carrier2 else "（当前无卡）")) }
        RowDivider()
        fields.forEachIndexed { i, pair ->
            if (i > 0) RowDivider()
            val key = pair.first
            val label = pair.second
            Item(
                icon = { VIcon(CouiIcons.Filled.Grid) },
                summary = { T(if (enabled.contains(key)) "显示" else "隐藏", CouiTextKind.ItemSummary) },
                trailing = {
                    Switch(checked = enabled.contains(key), dark = dark, onCheckedChange = { v ->
                        val cur = (sp.getString(Common.KEY_WIDGET_FIELDS, Common.DEFAULT_WIDGET_FIELDS) ?: "")
                            .split(",").filter { it.isNotBlank() }.toMutableSet()
                        if (v) cur.add(key) else cur.remove(key)
                        sp.edit().putString(Common.KEY_WIDGET_FIELDS, cur.joinToString(",")).apply()
                        BalbarWidget.updateAll(ctx)
                        rev++
                    })
                },
            ) { T(label) }
        }
    }
}

private fun fetchLatestTag(): String? {
    var c: HttpURLConnection? = null
    return try {
        c = URL("https://github.com/NanalyCollins/notification-bill-plugin/releases/latest").openConnection() as HttpURLConnection
        c.instanceFollowRedirects = false
        c.connectTimeout = 8000
        c.readTimeout = 8000
        c.setRequestProperty("User-Agent", "balbar")
        c.responseCode
        val loc = c.getHeaderField("Location")
        if (loc != null) {
            val i = loc.indexOf("/releases/tag/")
            if (i >= 0) loc.substring(i + "/releases/tag/".length).trim() else null
        } else null
    } catch (e: Throwable) { try { android.util.Log.w("BalBarUpd", "fetch latest fail", e) } catch (_: Throwable) {}; null } finally { try { c?.disconnect() } catch (_: Throwable) {} }
}

private fun cmpVer(a: String, b: String): Int {
    val x = a.replace(Regex("[^0-9.]"), "").split(".").filter { it.isNotEmpty() }
    val y = b.replace(Regex("[^0-9.]"), "").split(".").filter { it.isNotEmpty() }
    val n = maxOf(x.size, y.size)
    for (i in 0 until n) {
        val xi = x.getOrNull(i)?.toIntOrNull() ?: 0
        val yi = y.getOrNull(i)?.toIntOrNull() ?: 0
        if (xi != yi) return xi - yi
    }
    return 0
}

private fun fetchReleaseMeta(tag: String): Pair<Boolean, String> {
    var c: HttpURLConnection? = null
    return try {
        c = URL("https://github.com/NanalyCollins/notification-bill-plugin/releases/tag/" + tag).openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 8000
        c.setRequestProperty("User-Agent", "balbar")
        val html = c.inputStream.bufferedReader().readText()
        val forced = html.contains("FORCE_UPDATE")
        var n = extractNotes(html)
        for (mk in arrayOf("校验和", "MD5", "安装：")) {
            val k = n.indexOf(mk)
            if (k > 0) { n = n.substring(0, k); break }
        }
        Pair(forced, n.trim().take(2000))
    } catch (_: Throwable) { Pair(false, "") } finally { try { c?.disconnect() } catch (_: Throwable) {} }
}

private fun extractNotes(html: String): String {
    val i = html.indexOf("markdown-body")
    if (i < 0) return ""
    val open = html.indexOf('>', i)
    if (open < 0) return ""
    var depth = 1
    var p = open + 1
    var end = -1
    while (true) {
        val nd = html.indexOf("<div", p)
        val cd = html.indexOf("</div>", p)
        if (cd < 0) return ""
        if (nd in (p until cd)) { depth++; p = nd + 4 } else { depth--; if (depth == 0) { end = cd; break }; p = cd + 6 }
    }
    if (end < 0) return ""
    return htmlToText(html.substring(open + 1, end))
}

private fun htmlToText(h: String): String {
    var s = h
    s = s.replace(Regex("(?i)<br\\s*/?>"), "\n")
    s = s.replace(Regex("(?i)</p>"), "\n")
    s = s.replace(Regex("(?i)</h[1-6]>"), "\n")
    s = s.replace(Regex("(?i)<li[^>]*>"), "• ")
    s = s.replace(Regex("(?i)</li>"), "\n")
    s = s.replace(Regex("<[^>]+>"), "")
    s = s.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
    s = s.replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ")
    s = s.replace(Regex("\n[ \t]+"), "\n").replace(Regex("\n{3,}"), "\n\n")
    return s.trim()
}
