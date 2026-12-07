# 通知栏话费插件（BalBar）

在 OriginOS 通知面板的「流量信息」两行里显示双卡话费 / 剩余流量，并附带统计、提醒、自动刷新等。由 **LSPosed 模块（SystemUI 侧改写）** + **普通 App（Compose 设置界面 / 无障碍 / 前台保活 / 接口）** 组成。

- 包名：`io.github.collins.balbar`
- 目标系统：OriginOS / Android 15、16（vivo V2426A 实测）
- 界面：**Jetpack Compose + COUI-Kit**（ColorOS「凝光」组件库 17.0.0），源码在 `coui-ui/`
- 历史：旧的原生 View 版仍在 `src/`（仅存档），当前实际构建以 `coui-ui/` 为准

## 数据来源

| 卡 | 获取方式 | 说明 |
|---|---|---|
| 联通 | App 内 Cookie → 直调 `queryUserInfoSeven` | root 读联通 App 的 `app_webview/Default/Cookies`（明文 `a_token` 等）；Cookie 有效直接用接口刷新，**失效才**打开联通 App 重取并自动关闭 |
| 广电 / 移动 / 电信 | **无障碍读屏** | 自动拉起营业厅 App → 无障碍读取首页话费/流量 → **读完自动 `force-stop` 关闭**；识别当前 SIM 运营商自动匹配 |

- 数据源描述（概览页）按**实际有数据的卡**动态生成，没有某卡就不显示该卡。
- 广电接口化未做成：其 WebView Cookie 库为空、登录态是应用级 token，且业务接口加固 + 证书校验，抓包被拒（详见 `项目/cbn/记录`，不入库）。

## 功能

- **通知栏显示**：双卡话费 + 剩余流量，前后缀可自定义；单/双卡模式处理。
- **通知提醒**：话费余额 < 10 元、流量剩余到 10G / 5G / 1G / 0G 各提醒一次。
- **统计页**：区间（今天/7天/30天/全部）用量、趋势图（Y 轴 0~最大剩余、按区间统一起点、数据点/网格/面积）、最近记录。
- **自动刷新**：设置页开关 + **双卡分别刷新频率**（卡1/卡2 自动显示识别到的运营商名），关闭后仍可手动刷新。
- **无障碍持久化**：用 root 定时（60s）+ 启动时把本应用无障碍**幂等**写回 `enabled_accessibility_services`（已开启则不写，避免系统跳设置）；刷新流程本身不写无障碍。
- **重启 SystemUI**：一键 `kill` SystemUI 进程使其自动重启，让通知栏 Hook 立即生效。
- **关于页**：版本、项目仓库、**检查更新**（对比 GitHub 最新 Release）、COUI-Kit 仓库。
- **手动录入**：双卡话费/流量弹窗（COUI Dialog + TextField）。
- **旋转锁定保护**：自动读取要拉起营业厅 App，而 vivo 在任意 App 启动时会解掉系统旋转锁；模块在拉起前 `snapshot`、读完关闭后 `restore`，不影响你原有的方向锁定（`Rot`）。

## 目录结构

```
coui-ui/                     当前实际构建工程（Compose + COUI-Kit）
  app/src/main/java/io/github/mangi/balbar/   Java（Xposed/接口/无障碍/保活/通知/图标）
  app/src/main/kotlin/io/github/mangi/balbar/ MainActivity.kt（Compose UI）
  app/src/main/assets/xposed_init             LSPosed 入口 -> io.github.collins.balbar.HookEntry
  build_coui.sh                               构建脚本
COUI-KIT-USAGE.md            调用的 COUI-Kit 组件/接口清单（指向上游仓库）
src/                         旧版原生 View 源码（历史存档，非当前构建）
```

## 依赖

- `com.github.itoseo.coui-kit:coui:17.0.1-alpha1`（JitPack；上游 https://github.com/ItosEO/COUI-Kit ）
- `com.github.itoseo.coui-kit:coui-icons:17.0.1-alpha1`（JitPack；Maven Central 最新为 17.0.0）
- Compose BOM 2026.09.00 / activity-compose 1.13.0；compileSdk 37 / minSdk 34

## 构建

见 `coui-ui/build_coui.sh` 与 `COUI-KIT-USAGE.md`：
- Gradle 9.5.0 + AGP 9.3.2（本机 arm64：aapt2 走 qemu 包装）
- 需要自带签名 `keystore.jks`（不入库）

## 安装前提

- Magisk / KernelSU + **LSPosed**：启用本模块并勾选作用域（`com.android.systemui`、联通、广电等）。
- **root**：读联通 Cookie、拉起/关闭营业厅 App、写回无障碍、重启 SystemUI。
- 无障碍：可用「设置页 / root 持久化」自动写回；首次安装后如未生效可在系统设置手动开一次。

## 与旧版（v1.0.x）的区别

- UI 从原生 View 改为 **Compose + COUI-Kit**（`coui-ui/`）。
- 包名 `io.github.mangi.balbar` → **`io.github.collins.balbar`**（LSPosed 需按新包重新启用作用域，旧包建议卸载）。
- 新增：统计趋势图、通知提醒、双卡独立刷新频率、无障碍 root 持久化、重启 SystemUI、检查更新、App 图标重绘。

## 版本 / 下载

- Releases：https://github.com/NanalyCollins/notification-bill-plugin/releases

## 开源许可 / Third-Party Notices

本项目依赖的第三方组件（含 **COUI-Kit，Mozilla Public License 2.0**）的许可证信息与源码获取方式，
见 [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)。

- COUI-Kit（`com.github.itoseo.coui-kit:coui` / `coui-icons`，MPL-2.0，版本 17.0.1-alpha1）
  以上游 AAR 未修改依赖方式使用，源码：https://github.com/ItosEO/COUI-Kit/tree/v17.0.1-alpha1
- MPL-2.0 许可证全文：https://www.mozilla.org/MPL/2.0/
