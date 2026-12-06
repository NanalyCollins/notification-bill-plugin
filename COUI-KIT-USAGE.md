# COUI-Kit 接口使用说明（ColorOS「凝光」）

本应用自 v1.2.0 起，设置 / 流量统计界面使用 **COUI-Kit** 构建，源码在 `coui-ui/`。
自 **v1.5.0** 起升级到 **上游最新版 17.0.0**，并按新版 API 迁移。

- 上游仓库：**https://github.com/ItosEO/COUI-Kit**
- 文档站点：https://itoseo.github.io/COUI-Kit/
- 依赖来源：Maven Central（由上游仓库发布）

## 依赖（`coui-ui/app/build.gradle.kts`）

```kotlin
implementation("io.github.itoseo:coui:17.0.0")
implementation("io.github.itoseo:coui-icons:17.0.0")
// 配套：Compose BOM 2026.09.00 / activity-compose 1.13.0
// compileSdk 37 / minSdk 34（COUI 的 NavigationBar 至少需 34）
```

## 调用的 COUI-Kit 接口一览（17.0.0）

| 组件 / API | 包名（`com.itos.coui.*`） | 使用位置 / 说明 |
|---|---|---|
| `CouiTheme` | `theme` | 根主题；`CouiTheme.isDark`、`CouiTheme.colorScheme`（accent / surface / container / onSurface / onSurfaceVariant / onAccent / outlineVariant / background） |
| `Scaffold` | `layout` | 页面骨架；为顶栏/底栏提供 backdrop |
| `Group` | `layout` | 分组卡片（title/footer/content） |
| `Item` | `layout` | 列表行（icon / summary / trailing / onClick / **title** 为末位必需参数） |
| `Divider` | `layout` | 行分隔（`startIndent`） |
| `CouiPageDefaults` | `layout` | `rowPadding/rowMinHeight/iconSize/iconSpacing` |
| `CollapsingTopAppBar` | `topappbar` | 可折叠大标题栏；17.0.0 的搜索区参数为 `searchBar: (@Composable ()->Unit)?`（不传则为 null） |
| `CouiTopAppBarDefaults.exitUntilCollapsedScrollBehavior` | `topappbar` | 折叠滚动行为 |
| `CouiCollapsingAppBarState.contentPadding` | `topappbar` | 内容按栏位避让 |
| `NavigationBar` | `navigation` | 底部浮动导航；17.0.0 左右按钮改为 `leftAction/rightAction: CouiNavigationBarAction` |
| `CouiNavigationBarAction` | `navigation` | `(icon, contentDescription, onClick, visible, style)` |
| `CouiNavigationItem` | `navigation` | 导航项 `(title, icon, selectedIcon)` |
| `CouiFloatingRenderer` | `effect` | 导航栏浮动渲染器 |
| `CouiIcons.Filled.*` | `icons`（coui-icons） | Grid / CloudData / Setting / Radar / Add / ShieldCheck / ShieldKey / Phone / SafeBox / SquareEyeClosed |
| `Text` + `CouiTextKind` | `text` | 全站文字层级：`HomeTitle/GroupTitle/ItemTitle/ItemSummary/ItemValue` |
| `Switch` | `switch` | 设置页开关 `(checked, onCheckedChange, dark, enabled)` |
| `rememberCouiSearchBarState` | `search` | 顶栏搜索态 |

> 说明：17.0.0 已自带 `textfield / dialog / button / sheet / picker` 等新组件（`com.itos.coui.textfield.TextField`、`com.itos.coui.dialog.InputDialog` 等）。手动录入弹窗当前用 `androidx.compose.ui.window.Dialog` + COUI `Group/Item` + `BasicTextField` 组合，外观（圆角/填充色/文本层级/胶囊按钮）取自 `CouiTheme.colorScheme` 与 `CouiTextKind`。

## v1.2.0→v1.5.0 的 17.0.0 迁移要点
1. `NavigationBar`：`leftIcon/leftDescription/rightIcon/rightDescription/leftVisible/rightVisible/onLeftClick/onRightClick/rightContainerColor/circleShape/capsuleShape` 全部移除 → 改 `leftAction/rightAction = CouiNavigationBarAction(...)`。
2. `CollapsingTopAppBar`：末尾内容参数改为 `searchBar`（可空）；不再传尾随空 lambda。
3. `NavigationBar`/`CollapsingTopAppBar` 的 `backdrop` 默认取自 `LocalCouiBackdrop`（由 `Scaffold` 提供，放在 Scaffold 槽位内即可，无需显式传）。
4. `Item` 的标题仍为末位 `title: @Composable ()->Unit`，可用尾随 lambda。

## 构建环境（本机实测）
- Gradle 9.5.0 + AGP 9.3.2 + Kotlin Compose 插件；`compileSdk=37 / compileSdkMinor=2`，`buildToolsVersion=36.0.0`
- arm64 宿主：aapt2 用 qemu 跑 x86_64（`android.aapt2FromMavenOverride` 指向 arm64 包装）
- `android.builder.sdkDownload=false`；`generateLocaleConfig=false`
- 详见 `coui-ui/build_coui.sh`