package io.github.collins.balbar

import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.Scaffold
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.LocalCouiTextStyle
import com.itos.coui.topappbar.CouiTopAppBarButtonDefaults
import com.itos.coui.topappbar.CouiTopAppBarDefaults
import com.itos.coui.topappbar.LargeTopAppBar
import com.itos.coui.topappbar.TopAppBarButton
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** App 内 WebView 登录移动网页（COUI 可折叠大标题 + WebView；不依赖系统浏览器，Chrome 加密 cookie 也能用）。 */
class WebLoginActivity : ComponentActivity() {

    private var web: WebView? = null
    private var saved = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CouiTheme {
                val dark = CouiTheme.isDark
                val colors = CouiTheme.colorScheme
                var canGoBack by remember { mutableStateOf(false) }
                BackHandler(enabled = canGoBack) { web?.goBack() }
                // COUI 标准可折叠大标题：滚动时大标题收起为紧凑标题
                val behavior = CouiTopAppBarDefaults.exitUntilCollapsedScrollBehavior(canScroll = { true })
                val header = behavior.state
                val scope = rememberCoroutineScope()
                val settleJob = remember { arrayOfNulls<Job>(1) }
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = colors.background,
                    topBar = {
                        LargeTopAppBar(
                            title = {
                                BasicText(
                                    text = "移动网页登录",
                                    style = LocalCouiTextStyle.current,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            actions = {
                                TopAppBarButton(
                                    onClick = { saveAndSync() },
                                    style = CouiTopAppBarButtonDefaults.style(dark),
                                    themeTint = CouiTheme.materialTintFor(dark),
                                ) {
                                    Image(
                                        painter = rememberVectorPainter(CouiIcons.Filled.SafeBox),
                                        contentDescription = "读取并保存",
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                                TopAppBarButton(
                                    onClick = { finish() },
                                    style = CouiTopAppBarButtonDefaults.style(dark),
                                    themeTint = CouiTheme.materialTintFor(dark),
                                ) {
                                    Image(
                                        painter = rememberVectorPainter(CouiIcons.Filled.Close),
                                        contentDescription = "关闭",
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            },
                            scrollBehavior = behavior,
                            dark = dark,
                            colors = CouiTopAppBarDefaults.colors(titleColor = colors.onSurface, dark = dark),
                        )
                    },
                ) { inner ->
                    val padding = header.contentPadding(inner, LocalDensity.current)
                    Box(Modifier.fillMaxSize().padding(padding)) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    val cm = CookieManager.getInstance()
                                    cm.setAcceptCookie(true)
                                    cm.setAcceptThirdPartyCookies(this, true)
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    // 关 file/content 访问与混合内容（JS/DOM storage 登录需要，保留）
                                    CmccWebView.harden(settings)
                                    settings.javaScriptCanOpenWindowsAutomatically = true
                                    settings.setSupportMultipleWindows(false)
                                    webViewClient = object : WebViewClient() {
                                        override fun shouldOverrideUrlLoading(
                                            view: WebView,
                                            request: WebResourceRequest?,
                                        ): Boolean {
                                            // 非 https 一律拦截；未知 https 域名放行并记日志，
                                            // 避免登录跳转链/验证码风控域名被白名单卡死
                                            return !CmccWebView.shouldAllowNavigation(
                                                request?.url?.toString(), false)
                                        }

                                        override fun onPageFinished(view: WebView, url: String) {
                                            canGoBack = view.canGoBack()
                                            // 登录成功后（cookie 里出现 riskToken）自动保存
                                            try {
                                                val ck = cm.getCookie("https://wx.10086.cn") ?: ""
                                                if (!saved && ck.contains("d.sid=") && ck.contains("riskToken=")) {
                                                    saveAndSync()
                                                }
                                            } catch (_: Throwable) {
                                            }
                                        }
                                    }
                                    // WebView 不参与 Compose 嵌套滚动：把滚动增量喂给顶栏的折叠状态
                                    setOnScrollChangeListener { _, _, scrollY, _, oldScrollY ->
                                        val dy = (oldScrollY - scrollY).toFloat()
                                        if (dy < 0f) {
                                            behavior.nestedScrollConnection.onPreScroll(
                                                Offset(0f, dy), NestedScrollSource.UserInput)
                                        } else if (dy > 0f) {
                                            behavior.nestedScrollConnection.onPostScroll(
                                                Offset.Zero, Offset(0f, dy), NestedScrollSource.UserInput)
                                        }
                                        settleJob[0]?.cancel()
                                        settleJob[0] = scope.launch {
                                            delay(150)
                                            behavior.nestedScrollConnection.onPostFling(Velocity.Zero, Velocity.Zero)
                                        }
                                    }
                                    loadUrl(CmccWebView.LOGIN)
                                    web = this
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    private fun saveAndSync() {
        if (saved) return
        val ck = CmccWebView.readCookie()
        if (!ck.contains("riskToken=")) {
            Toast.makeText(this, "还没登录成功（cookie 里没有 riskToken）", Toast.LENGTH_SHORT).show()
            return
        }
        if (!CmccWebView.saveCookie(this, ck)) {
            Toast.makeText(this, "保存 Cookie 失败", Toast.LENGTH_SHORT).show()
            return
        }
        saved = true
        Toast.makeText(this, "已保存 Cookie，正在刷新移动数据…", Toast.LENGTH_SHORT).show()
        Thread {
            val ok = try { CmccWeb.sync(applicationContext) } catch (_: Throwable) { false }
            runOnUiThread {
                Toast.makeText(this, if (ok) "移动数据已刷新" else "已保存 Cookie，但拉取失败（稍后自动重试）", Toast.LENGTH_SHORT).show()
                finish()
            }
        }.start()
    }

    override fun onDestroy() {
        try {
            web?.stopLoading()
            web?.destroy()
        } catch (_: Throwable) {
        }
        super.onDestroy()
    }
}
