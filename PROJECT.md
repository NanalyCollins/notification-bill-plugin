# PROJECT

## 概述
通知栏话费插件（包名 `io.github.collins.balbar`）：一个 LSPosed 模块，
Hook `com.android.systemui`，把通知面板「手机管家流量/话费」两行改写为自定义内容；
并提供 App 界面（COUI/Compose）做配置、统计、桌面小组件与更新检查。

## 组件与职责
- `Bar.java`（SystemUI 侧）：Hook 文本行、接收 App 广播更新文案、解析并展示；
  另含「其它运营商后台抓取」的实验代码（受 su 限制，默认不生效，见记录）。
- `UnicomApi.java`：用联通 Cookie 调 `queryUserInfoSeven`（首页）与
  `queryOcsPackageFlowLeftContentRevisedInJune`（余量：已用/总量/套餐），推给面板；并把配置推给 SystemUI。
- `AutoCookie.java` / `CarrierAuto.java`：读取联通 WebView Cookie、拉起营业厅 App 让无障碍读取其它运营商。
- `BalbarA11y.java`：无障碍读屏，解析话费/流量文本。
- `A11yKeeper.java`：常驻保活，并用其 60s 定时器统一驱动周期刷新（联通按卡1、其它按卡2 间隔）。
- `StatsStore.java`：历史快照（趋势/区间/最近记录，按运营商去重）。
- `BalbarWidget.java`：桌面小组件（4×2，字段/卡1卡2 可配）。
- `MainActivity.kt`：COUI 界面与更新弹窗。

## 数据来源
- 联通：官方 App 接口（Cookie 明文），可读已用/总量/套餐/语音/积分/星级等。
- 其它运营商：无障碍读屏营业厅首页，仅话费/剩余流量。

## 构建
见 README「构建」。`coui-ui/build_coui.sh` 封装 gradle 调用（依赖本机 aapt2 覆盖）。

## 版本与发布
- 版本 `vMAJOR.MINOR.PATCH`（versionName），versionCode 递增。
- Release 正文分段：`## 变更（vX.Y.Z）` / `### 修复` `### 新增` / `### 校验和` / 安装说明。
- 资产：`NotificationBill-vX.Y.Z.apk` + `.sha256`。
- 强制更新：仅在 Release 正文写 `FORCE_UPDATE` 时触发（普通版本勿写）。
- 下载命名对外可用 `通知栏话费插件-vX.Y.Z-coui.apk`。

## 许可证
Apache-2.0（LICENSE）。第三方见 THIRD-PARTY-NOTICES.md（COUI-Kit 为 MPL-2.0）。
