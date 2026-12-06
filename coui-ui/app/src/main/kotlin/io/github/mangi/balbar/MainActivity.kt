package io.github.mangi.balbar

import android.content.Context
import android.content.Intent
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
import androidx.compose.ui.window.Dialog
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.floatingactionbutton.CouiFabColor
import com.itos.coui.floatingactionbutton.CouiFabDefaults
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.layout.Scaffold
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
        if (intent != null && intent.getBooleanExtra("read_cookie", false)) {
            window.decorView.postDelayed({ Ui.readCookieNow(this) }, 500)
        }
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
    val interval: String,
    val prefix: String,
    val suffix: String,
    val fprefix: String,
    val fsuffix: String,
    val enabled: Boolean,
)

private fun readState(ctx: Context): UiState {
    val sp = ctx.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE)
    fun g(k: String, d: String) = sp.getString(k, d) ?: d
    return UiState(
        carrier1 = g(Common.KEY_CARRIER1, "联通").ifEmpty { "联通" },
        carrier2 = g(Common.KEY_CARRIER2, "广电").ifEmpty { "广电" },
        apiMsg = g(Common.KEY_API_MSG, "尚未拉取"),
        apiLast = g(Common.KEY_API_LAST, ""),
        interval = sp.getInt(Common.KEY_API_INTERVAL, Common.DEFAULT_API_INTERVAL).toString(),
        prefix = g(Common.KEY_PREFIX, Common.DEFAULT_PREFIX),
        suffix = g(Common.KEY_SUFFIX, Common.DEFAULT_SUFFIX),
        fprefix = g(Common.KEY_FLOW_PREFIX, Common.DEFAULT_FLOW_PREFIX),
        fsuffix = g(Common.KEY_FLOW_SUFFIX, Common.DEFAULT_FLOW_SUFFIX),
        enabled = sp.getBoolean(Common.KEY_ENABLED, true),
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
        colorFilter = if (tint == Color.Unspecified) null
        else androidx.compose.ui.graphics.ColorFilter.tint(tint),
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

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var range by rememberSaveable { mutableIntStateOf(1) }
    var ver by remember { mutableIntStateOf(0) }
    val startManual = (LocalContext.current as? android.app.Activity)?.intent?.getBooleanExtra("show_manual", false) ?: false
    var showManual by rememberSaveable { mutableStateOf(startManual) }

    val state = remember(ver) { readState(ctx) }
    val snaps = remember(ver) { readSnaps(ctx) }

    // 编辑态（设置页）
    var prefix by remember(ver) { mutableStateOf(state.prefix) }
    var suffix by remember(ver) { mutableStateOf(state.suffix) }
    var fprefix by remember(ver) { mutableStateOf(state.fprefix) }
    var fsuffix by remember(ver) { mutableStateOf(state.fsuffix) }
    var interval by remember(ver) { mutableStateOf(state.interval) }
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
        val iv = interval.trim().toIntOrNull()?.coerceIn(1, 1440) ?: 30
        interval = iv.toString()
        ctx.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE)
            .edit().putInt(Common.KEY_API_INTERVAL, iv).apply()
        try {
            ctx.sendBroadcast(
                Intent(Common.ACTION_PUSH).setPackage(Common.SYSTEMUI)
                    .putExtra(Common.EXTRA_API_INTERVAL, iv)
            )
        } catch (_: Throwable) {
        }
        Ui.reschedule(ctx)
        toast("更新间隔已保存：$iv 分钟")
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

    val scroll = rememberScrollState()
    val behavior = CouiTopAppBarDefaults.exitUntilCollapsedScrollBehavior(canScroll = { scroll.maxValue > 0 })
    val header = behavior.state
    val search = rememberCouiSearchBarState(false)
    val renderer = remember { CouiFloatingRenderer() }
    val fabColor = CouiFabDefaults.containerColor(CouiFabColor.Notes, dark)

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
            CollapsingTopAppBar(
                state = header,
                searchState = search,
                title = titles[tab],
                color = colors.onSurface,
                backgroundColor = colors.background,
                dark = dark,
            ) {}
        },
        floatingActionButton = {
            NavigationBar(
                modifier = Modifier.align(Alignment.BottomCenter),
                renderer = renderer,
                items = navItems,
                selectedIndex = tab,
                leftIcon = CouiIcons.Filled.Radar,
                leftDescription = "刷新",
                rightIcon = CouiIcons.Filled.Add,
                rightDescription = "记录一次快照",
                leftVisible = true,
                rightVisible = true,
                rightContainerColor = fabColor,
                onLeftClick = { doRefresh() },
                onRightClick = { showManual = true },
                circleShape = CircleShape,
                capsuleShape = RoundedCornerShape(50),
                dark = dark,
                onSelection = { tab = it; scope.launch { scroll.animateScrollTo(0) } },
            )
        },
    ) { inner ->
        val padding: PaddingValues = header.contentPadding(inner, LocalDensity.current)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(padding)
                .padding(bottom = 180.dp)
        ) {
            when (tab) {
                0 -> OverviewTab(state, snaps, onRefresh = { doRefresh() })
                1 -> StatsTab(snaps, range, onRange = { range = it }, dark = dark)
                else -> SettingsTab(
                    prefix, suffix, fprefix, fsuffix, interval, enabled,
                    onPrefix = { prefix = it }, onSuffix = { suffix = it },
                    onFprefix = { fprefix = it }, onFsuffix = { fsuffix = it },
                    onInterval = { interval = it }, onEnabled = { enabled = it },
                    onSaveStyle = { saveStyle() }, onSaveInterval = { saveInterval() },
                    onReadCookie = { Ui.readCookieNow(ctx); toast("正在读取联通 Cookie…") },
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
private fun OverviewTab(state: UiState, snaps: List<Snap>, onRefresh: () -> Unit) {
    val carriers = snaps.map { it.c }.distinct()
    Group(title = "当前状态", footer = "数据来源：联通接口 / 广电无障碍读屏") {
        if (carriers.isEmpty()) {
            Item(icon = { VIcon(CouiIcons.Filled.CloudData) }) {
                T("暂无数据，点右下刷新或读取 Cookie", CouiTextKind.ItemSummary)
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
                ) { T(c) }
            }
        }
    }
    Group(title = "同步") {
        Item(
            icon = { VIcon(CouiIcons.Filled.CloudData) },
            summary = { T(state.apiMsg, CouiTextKind.ItemSummary) },
            trailing = { T(if (state.apiLast.isNotEmpty()) fmtTime(state.apiLast.toLongOrNull() ?: 0L) else "未同步", CouiTextKind.ItemValue) },
        ) { T("联通接口") }
        RowDivider()
        Item(
            icon = { VIcon(CouiIcons.Filled.Radar) },
            summary = { T("每 ${state.interval} 分钟自动拉取一次", CouiTextKind.ItemSummary) },
            trailing = { T(if (state.enabled) "已启用" else "已关闭", CouiTextKind.ItemValue) },
        ) { T("自动刷新") }
    }
    Group(title = "操作") {
        Item(icon = { VIcon(CouiIcons.Filled.Radar) }, summary = { T("联通走 Cookie；其它运营商自动拉起读取后关闭", CouiTextKind.ItemSummary) }, onClick = onRefresh) {
            T("立即刷新")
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

    Group(title = "趋势（剩余流量）", footer = "每条竖线为一次记录，向下表示消耗") {
        FlowChart(inRange, dark, Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp))
    }

    Group(title = "最近记录") {
        val recent = inRange.takeLast(12).reversed()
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
private fun FlowChart(snaps: List<Snap>, dark: Boolean, modifier: Modifier) {
    val colors = CouiTheme.colorScheme
    val c1 = colors.accent
    val c2 = Color(0xFF34C759)
    val carriers = snaps.map { it.c }.distinct()
    val values = snaps.filter { it.r >= 0 }.map { it.r }
    Box(modifier.height(170.dp)) {
        if (values.size < 2) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                T("记录不足，无法绘制趋势", CouiTextKind.ItemSummary, colors.onSurfaceVariant)
            }
            return@Box
        }
        val minV = values.min()
        val maxV = values.max()
        val spanV = (maxV - minV).coerceAtLeast(0.5)
        val ts = snaps.map { it.t }
        val minT = ts.min()
        val maxT = ts.max().coerceAtLeast(minT + 1)
        Canvas(Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)).background(colors.container)) {
            val padL = 8f
            val padR = size.width - 8f
            val padT = 10f
            val padB = size.height - 10f
            // 基线
            drawLine(
                color = colors.outlineVariant,
                start = androidx.compose.ui.geometry.Offset(padL, padB),
                end = androidx.compose.ui.geometry.Offset(padR, padB),
                strokeWidth = 1f,
            )
            carriers.forEachIndexed { ci, c ->
                val pts = snaps.filter { it.c == c && it.r >= 0 }
                if (pts.size < 2) return@forEachIndexed
                val path = Path()
                var first = true
                for (p in pts) {
                    val x = padL + (padR - padL) * ((p.t - minT).toFloat() / (maxT - minT).toFloat())
                    val y = padB - (padB - padT) * ((p.r - minV).toFloat() / spanV.toFloat())
                    if (first) {
                        path.moveTo(x, y); first = false
                    } else path.lineTo(x, y)
                }
                drawPath(path, color = if (ci == 0) c1 else c2, style = Stroke(width = 3f))
            }
        }
        Row(Modifier.align(Alignment.TopStart).padding(6.dp)) {
            carriers.forEachIndexed { ci, c ->
                Box(Modifier.padding(end = 10.dp).size(8.dp).clip(CircleShape).background(if (ci == 0) c1 else c2))
                Spacer(Modifier.width(4.dp))
                T(c, CouiTextKind.ItemValue, colors.onSurfaceVariant)
                Spacer(Modifier.width(10.dp))
            }
        }
    }
}

// ---------------------------------------------------------------- 设置

@Composable
private fun SettingsTab(
    prefix: String, suffix: String, fprefix: String, fsuffix: String,
    interval: String, enabled: Boolean,
    onPrefix: (String) -> Unit, onSuffix: (String) -> Unit,
    onFprefix: (String) -> Unit, onFsuffix: (String) -> Unit,
    onInterval: (String) -> Unit, onEnabled: (Boolean) -> Unit,
    onSaveStyle: () -> Unit, onSaveInterval: () -> Unit,
    onReadCookie: () -> Unit, onOpenA11y: () -> Unit,
) {
    val dark = CouiTheme.isDark
    Group(title = "显示样式", footer = "每行格式：流量前缀+剩余+流量后缀 ｜ 话费前缀+余额+话费后缀") {
        InputItem("流量前缀", fprefix, onFprefix, dark)
        RowDivider()
        InputItem("流量后缀", fsuffix, onFsuffix, dark)
        RowDivider()
        InputItem("话费前缀", prefix, onPrefix, dark)
        RowDivider()
        InputItem("话费后缀", suffix, onSuffix, dark)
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

    Group(title = "自动刷新") {
        InputItem("联通更新间隔（分钟，1-1440）", interval, onInterval, dark)
        RowDivider()
        Item(icon = { VIcon(CouiIcons.Filled.Radar) }, onClick = onSaveInterval) {
            T("保存更新间隔并刷新")
        }
    }

    Group(title = "登录态") {
        Item(
            icon = { VIcon(CouiIcons.Filled.ShieldKey) },
            summary = { T("root 读联通 App 的 WebView Cookie（明文）", CouiTextKind.ItemSummary) },
            onClick = onReadCookie,
        ) { T("从联通 App 读取 Cookie（需 root）") }
        RowDivider()
        Item(
            icon = { VIcon(CouiIcons.Filled.Phone) },
            summary = { T("广电走无障碍读屏，需开启本模块的无障碍服务", CouiTextKind.ItemSummary) },
            onClick = onOpenA11y,
        ) { T("打开无障碍设置") }
    }
}

@Composable
private fun InputItem(label: String, value: String, onChange: (String) -> Unit, dark: Boolean) {
    val colors = CouiTheme.colorScheme
    Item(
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



// ---------------------------------------------------------------- 手动录入弹窗（COUI Group/Item）

@Composable
private fun ManualEntryDialog(
    ctx: Context,
    carrier1: String,
    carrier2: String,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val dark = CouiTheme.isDark
    val colors = CouiTheme.colorScheme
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
            if (b1.trim().isNotEmpty()) i.putExtra(Common.EXTRA_BALANCE1, b1.trim())
            if (r1.trim().isNotEmpty()) i.putExtra(Common.EXTRA_REMAIN1, r1.trim())
            if (b2.trim().isNotEmpty()) i.putExtra(Common.EXTRA_BALANCE2, b2.trim())
            if (r2.trim().isNotEmpty()) i.putExtra(Common.EXTRA_REMAIN2, r2.trim())
            i.putExtra(Common.EXTRA_ENABLED, true)
            ctx.sendBroadcast(i)
        } catch (_: Throwable) {
        }
        Ui.snapshot(ctx)
        onSaved()
    }

    val shape = RoundedCornerShape(28.dp)
    Dialog(onDismissRequest = onDismiss) {
        Box(
            Modifier
                .fillMaxWidth(0.94f)
                .shadow(24.dp, shape)
                .clip(shape)
                .background(colors.background)
        ) {
            Column(
                Modifier
                    .heightIn(max = 640.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 12.dp)
            ) {
                Box(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
                    T("手动录入", CouiTextKind.GroupTitle)
                }
                Group(title = carrier1) {
                    EntryRow("剩余话费（元）", b1) { b1 = it }
                    Divider()
                    EntryRow("剩余流量（如 20GB）", r1) { r1 = it }
                }
                Spacer(Modifier.height(6.dp))
                Group(title = carrier2) {
                    EntryRow("剩余话费（元）", b2) { b2 = it }
                    Divider()
                    EntryRow("剩余流量（如 20GB）", r2) { r2 = it }
                }
                Spacer(Modifier.height(16.dp))
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.clip(RoundedCornerShape(50)).clickable { onDismiss() }.padding(horizontal = 18.dp, vertical = 10.dp)) {
                        T("取消", CouiTextKind.ItemTitle, colors.onSurfaceVariant)
                    }
                    Spacer(Modifier.width(12.dp))
                    Box(Modifier.clip(RoundedCornerShape(50)).background(colors.accent).clickable { save() }.padding(horizontal = 24.dp, vertical = 10.dp)) {
                        T("保存", CouiTextKind.ItemTitle, colors.onAccent)
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun EntryRow(label: String, value: String, onChange: (String) -> Unit) {
    val colors = CouiTheme.colorScheme
    Item(
        trailing = {
            Box(
                Modifier
                    .width(150.dp)
                    .height(40.dp)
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
