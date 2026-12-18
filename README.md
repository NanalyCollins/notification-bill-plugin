<div align="center">

# 💰 通知栏话费插件

### LSPosed 模块 · 在通知面板显示话费/流量 · 联通 / 广电 / 移动接口取数 · COUI 风格界面

[![Download APK](https://img.shields.io/badge/下载_APK-Releases-00F2FE?style=for-the-badge&logo=android&logoColor=white&labelColor=12151D)](https://github.com/NanalyCollins/notification-bill-plugin/releases/latest)
[![Version](https://img.shields.io/github/v/release/NanalyCollins/notification-bill-plugin?include_prereleases&label=Release&color=7BD5FF&style=for-the-badge&labelColor=12151D)](https://github.com/NanalyCollins/notification-bill-plugin/releases/latest)
[![Stars](https://img.shields.io/github/stars/NanalyCollins/notification-bill-plugin?style=for-the-badge&logo=github&label=Stars&color=FF8FC7&labelColor=12151D)](https://github.com/NanalyCollins/notification-bill-plugin/stargazers)
[![Downloads](https://img.shields.io/github/downloads/NanalyCollins/notification-bill-plugin/total?label=Downloads&color=00F5A0&style=for-the-badge&labelColor=12151D)](https://github.com/NanalyCollins/notification-bill-plugin/releases)
[![License](https://img.shields.io/badge/License-Apache_2.0-B68CFF?style=for-the-badge&labelColor=12151D)](LICENSE)

</div>

把手机通知面板里「手机管家」那两行，改写成你自己的**话费 / 剩余流量**。**联通 / 广电 / 移动**三家都走官方接口（联通 Cookie、广电小程序短信登录、移动网页 Cookie），可读**已用 / 总量 / 套餐 / 逐包明细 / 语音 / 积分 / 星级**，并支持桌面小组件。

> 数据来源按运营商区分：**联通** App 接口(Cookie)｜**广电** 微信小程序接口(短信登录，含逐包明细)｜**移动** 网页接口(wx.10086.cn，AES)｜其它运营商走无障碍读屏。

## 功能特性

| | |
|---|---|
| 💬 **通知栏改写** | 把状态栏下拉的流量/话费两行改成自定义文案（前后缀可改） |
| 📊 **联通富信息** | 已用流量 / 总量 / 已用百分比 / 套餐名 / 逐包明细 / 剩余语音 / 短信 / 积分 / 星级 |
| 📶 **多运营商** | 卡1/卡2 分别显示；联通/广电/移动各自走接口，其它运营商走无障碍；按运营商自适应 |
| 🧩 **桌面小组件** | 4×2 网格，字段可自定义；卡1/卡2 可分别纳入 |
| 🔄 **后台自动刷新** | 联通 / 广电 / 移动都由常驻 SystemUI 侧定时拉取（后台、锁屏也刷）；未插卡运营商另有独立开关与间隔 |
| 📈 **流量统计** | 记录剩余流量趋势、区间用量、最近记录（按时间排序、按运营商去重） |
| 🎨 **COUI 界面** | 基于 COUI-Kit，跟随系统深浅色 |
| 🔔 **更新提示** | 打开即检查新版本，弹窗展示更新内容（发布者标记时才强制更新） |

## 安装

1. 手机已 Root（KernelSU / Magisk），已装 **LSPosed**。
2. 从 [Releases](https://github.com/NanalyCollins/notification-bill-plugin/releases/latest) 下载最新 `通知栏话费插件-vX.Y.Z-coui.apk` 安装。
3. 在 **LSPosed 中启用本模块，作用域勾选 `com.android.systemui`**（必须），重启 SystemUI。
4. 打开 App：设置里获取登录态 —— 「从联通 App 读取 Cookie」、「广电接口登录」（短信验证码）、「移动网页登录」（浏览器登录后读 Cookie 或粘贴）；按需开启无障碍（用于其它运营商读屏）。

> **适配：OriginOS 6 / OriginOS 7（vivo）** —— 通知面板（系统化话费/流量改写）与富信息在 OriginOS 6、7 上验证可用。
> 其它系统：仅显示通知横幅（常驻通知里的运营商话费/流量提示），不改写通知面板。
> 需 Android 14+（minSdk 34）。联通富信息要求已登录联通营业厅 App。

## 构建

工程在 `coui-ui/`（AGP + Kotlin + Jetpack Compose + COUI-Kit）。

```bash
cd coui-ui
# 使用本机 Gradle 构建 release APK（脚本封装 gradle + aapt2）
sh build_coui.sh
# 产物：coui-ui/app/build/outputs/apk/release/app-release.apk
```

依赖：COUI-Kit `17.0.1-alpha1`（JitPack，MPL-2.0，见 [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)），AndroidX/Compose。

发布构建开启 R8（`isMinifyEnabled=true` + keep 规则保住 Xposed 入口），仅打包 **arm64-v8a**，APK 约 2.6 MB。

## 目录结构

```
coui-ui/                 # 当前主工程（Compose + COUI）
  app/src/main/java/...  # SystemUI 侧 Hook、接口、调度、无障碍等
  app/src/main/kotlin/... # 主界面
  app/src/main/res/      # 小组件布局、资源
  app/src/main/assets/   # 第三方许可声明
docs/                    # 说明文档
src/ res/ AndroidManifest.xml  # 旧版（保留）
THIRD-PARTY-NOTICES.md   # 第三方开源许可声明
PROJECT.md               # 项目说明与发布流程
LICENSE                  # Apache-2.0
```

## 更新与强制更新

- 打开 App 会检查 GitHub 最新 Release；有新版弹 COUI 弹窗展示**更新内容**，可「稍后」。
- 仅当发布者在 Release 正文加入强制标记 `FORCE_UPDATE` 时，才弹**不可取消**的强制更新。

## 开源许可

本项目以 **Apache License 2.0** 发布（见 [LICENSE](LICENSE)）。第三方组件许可见 [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)。
其中 **COUI-Kit 为 Mozilla Public License 2.0**，以未修改的二进制依赖方式使用，源码：https://github.com/ItosEO/COUI-Kit 。

## 免责声明

本项目仅供个人学习与技术研究；数据来自运营商官方 App，使用产生的任何后果由使用者自行承担。请勿用于商业或违规用途。

## 数据来源与登录态（当前进展）

| 运营商 | 来源 | 登录方式 | 备注 |
|---|---|---|---|
| 中国联通 | App 接口 `queryUserInfoSeven` / `queryOcsPackageFlowLeft…` | 读 App 的 WebView Cookie | 已用/总量/套餐/逐包/语音/短信/积分/云盘/星级 |
| 中国广电 | 微信小程序接口 `wx.10099.com.cn/contact-web/api` | 短信验证码（`/login/gwLogin`）→ sessionId | 流量/话费/语音/套餐 + 逐包明细 `qryUserRes`；session TTL 短 |
| 中国移动 | 网页接口 `wx.10086.cn/website/uniApi/*` | 网页短信登录（`/bind/sendMsg` + `/bind/bindAccount/new`）→ Cookie | AES-CBC 加解密（key 1234123412ABCDEF / iv ABCDEF1234123412），需 csrf-token/Lrsbhbg8/随机头 |
| 其它运营商 | 无障碍读屏（拉起营业厅 App → 读屏 → 自动关闭） | 无需登录 | 仅话费 + 剩余流量 |

- 设置页有「广电接口登录」「移动网页登录」入口（可短信登录或直接粘贴 Cookie）；
- 概览顶部「登录状态」卡显示 联通 / 广电 / 移动 状态（有效 / 需登录或过期 + 最近同步时间）；
- 后台刷新：联通、广电、移动均由 SystemUI 侧定时（不被冻结）；未插卡运营商按自己的开关与间隔刷新。
