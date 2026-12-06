# COUI-Kit 接口使用说明（ColorOS「凝光」）

本应用自 v1.2.0 起，设置 / 流量统计界面改用 **COUI-Kit（ColorOS 17「凝光」Compose 组件库）** 构建，源码在 `coui-ui/`。
v1.4.0 起的手动录入弹窗同样使用 COUI-Kit 的 `Group / Item` 组件。

## 依赖（`coui-ui/app/build.gradle.kts`）

```kotlin
implementation("io.github.itoseo:coui:0.0.1-alpha12")
implementation("io.github.itoseo:coui-icons:0.0.1-alpha12")
// 配套：Compose BOM 2026.09.00 / activity-compose 1.13.0
// compileSdk 37 / minSdk 34（COUI 要求 NavigationBar 至少 34）
```

## 调用的 COUI-Kit 接口一览

| 组件 / API | 包名（`com.itos.coui.*`） | 使用位置 / 说明 |
|---|---|---|
| `CouiTheme` | `theme` | 根主题；`CouiTheme.isDark`、`CouiTheme.colorScheme`（accent / surface / container / onSurface / onSurfaceVariant / onAccent / outlineVariant / background） |
| `Scaffold` | `layout` | 页面骨架（`containerColor = colorScheme.background`） |
| `Group` | `layout` | 设置分组卡片；弹窗内按运营商分组 |
| `Item` | `layout` | 列表行（标题 + trailing）；弹窗每行输入 |
| `Divider` | `layout` | 行分隔 |
| `CouiPageDefaults` | `layout` | `rowPadding/iconSize/iconSpacing` 计算分隔缩进 |
| `CollapsingTopAppBar` | `topappbar` | 可折叠大标题栏 |
| `CouiTopAppBarDefaults.exitUntilCollapsedScrollBehavior` | `topappbar` | 折叠滚动行为 |
| `CouiCollapsingAppBarState.contentPadding` | `topappbar` | 内容按栏位避让 |
| `NavigationBar` | `navigation` | 底部浮动导航（概览 / 统计 / 设置 + 左右圆钮） |
| `CouiNavigationItem` | `navigation` | 导航项 |
| `CouiFloatingRenderer` | `effect` | 导航栏浮动渲染器 |
| `CouiFabDefaults.containerColor` + `CouiFabColor` | `floatingactionbutton` | 右侧 FAB 配色 |
| `CouiIcons.Filled.*` | `icons`（coui-icons） | Grid / CloudData / Setting / Radar / Add / ShieldCheck / ShieldKey / Phone / SafeBox / SquareEyeClosed |
| `Text` + `CouiTextKind` | `text` | 全站文字层级：`HomeTitle/GroupTitle/ItemTitle/ItemSummary/ItemValue` |
| `Switch` | `switch` | 设置页「在通知面板显示」开关 |
| `rememberCouiSearchBarState` | `search` | 顶栏搜索态（CollapsingTopAppBar 需要） |

> 说明：COUI-Kit 未提供 TextField / Dialog / Button 组件，输入框用 `androidx.compose.foundation.text.BasicTextField`、弹窗用 `androidx.compose.ui.window.Dialog`，但外观（圆角、填充色、文本层级、胶囊按钮）均取自 `CouiTheme.colorScheme` 与 `CouiTextKind`，以贴合 COUI 规范。

## 构建环境（本机实测）
- Gradle 9.5.0 + AGP 9.3.2 + Kotlin Compose 插件；`compileSdk=37 / compileSdkMinor=2`，`buildToolsVersion=36.0.0`
- arm64 宿主：aapt2 用 qemu 跑 x86_64（`android.aapt2FromMavenOverride` 指向 arm64 包装）
- `android.builder.sdkDownload=false`；`generateLocaleConfig=false`
- 详见 `coui-ui/build_coui.sh` 与 `记录/`（记录不入库）
