# 通知栏话费插件（balbar）源码包

在通知面板的「流量信息」两行里显示双卡话费/剩余流量。LSPosed 模块（SystemUI）+ 普通 App（设置页 / 无障碍 / 后台服务）。

- 包名：`io.github.mangi.balbar`
- 目标系统：OriginOS / Android 15、16（vivo V2426A 实测）
- 编译：命令行 javac + d8 + apksigner（无 Gradle），见 build 脚本
- 本包版本：2026-12-05 最新（含「仅联网卡显示」修复、流量前后缀、广电 hook 取数）

## 自动更新
联通的自动刷新间隔可在设置页配置（1–1440 分钟，默认 30；键 `api_interval`）。
App 进程（KeepAlive 前台服务）会按该间隔用 root 从联通 App 的 WebView Cookie 库重读最新 Cookie 并触发同步，Cookie 过期后只要联通 App 登录态还在即可自动恢复。

## 数据源（现状）
| 卡 | 来源 |
|---|---|
| 联通 | App 内 Cookie（root 直读 `app_webview/Default/Cookies` 明文 value）→ SystemUI 进程内直调 `queryUserInfoSeven` |
| 广电 | 无障碍读屏（打开广电 App 首页读页面文本） |
| 移动 | 未接入（App 反注入 + 接口双加密） |

已移除：手机管家套餐读取、短信解析、网页登录。

## 通知面板显示规则
- 双卡模式（`data_usage_show_flow_dual_value=2`）：两行都改写
- 仅联网卡模式（`=1`）：vivo 给另一张卡传 `null`，模块把该行留空，只改写联网那张卡
- 每行显示：`流量前缀 + 剩余流量 + 流量后缀 ｜ 话费前缀 + 余额 + 话费后缀`（前后缀可在设置页自定义）

## 文件结构
```
src/io/github/mangi/balbar/
  HookEntry.java      LSPosed 入口（按包名分发）
  Bar.java            SystemUI 侧：hook setSimcardFlow 并改写两行文本（含 null 卡处理）
  Common.java         常量与 prefs 键
  MainActivity.java   设置页（双卡手填 / 接口同步 / 显示样式 / 读 Cookie / 无障碍）
  KeepAlive.java      前台保活服务（含接口定时同步）
  BalbarA11y.java     无障碍读屏（联通/广电页面文本解析）
  UnicomApi.java      SystemUI 内 HTTPS 拉联通话费流量（Cookie 由 root 直读或广播注入）
  CbnProbe.java       广电进程 hook：读 tvFlow/tvFee 取数；网络/类加载探测默认关闭
  CmccProbe.java      移动进程 hook（移动反注入，不生效，保留）
  UnicomProbe.java    联通进程 hook（联通拒注入，保留）
  DumpProbe.java      脱壳探测（默认不启用；壳走 native，Java 层脱不出）
  PlanLoader.java     手机管家套餐读取（已停用）
  SmsReceiver.java    短信解析（已停用，no-op）
  BalanceParser.java  短信文本解析工具
stub/                 编译期 Xposed 桩（不进 APK）
res/ assets/          AndroidManifest.xml 与资源
build_full.sh         全量构建：javac → d8 → 复用底包换 manifest+dex → 签名
build.sh / build_dex*.sh  其他构建变体
mkman.js              给已装 APK 的 manifest 注入 INTERNET 等（自写 AXML 工具）
tools/refresh-cookie.sh   root 一键从联通 App 读 Cookie 并广播注入
tools/抓cookie.sh / update-cookie.md   MITM 抓 Cookie 的备用流程
```

## 构建
需要 android-36 android.jar、build-tools 的 d8、apksigner，及一份底 APK（`base/base.apk`，本包未附带，需自行放入已安装版本）。

```bash
./build_full.sh    # 产出 out3/BalBar.apk
```

## 签名
构建脚本用 `keystore.jks`（本包未附带私钥）。请替换为你自己的 keystore 并改脚本里的别名/密码。

## 已知限制
- SystemUI 侧改动需重启 SystemUI（或整机）才加载新 dex。
- 联通 Cookie 约 60 天过期，用 `tools/refresh-cookie.sh` 或 App「从联通 App 读取 Cookie」刷新。
- 广电进程内的 hook 广播到不了 SystemUI，广电数据由无障碍读屏提供。
- 移动 App 反注入、接口双加密，未接入；无移动卡时其数据不会覆盖其它卡（slot=-1）。

## AI 声明

本项目的源码、构建脚本与文档在 **AI 助手辅助下开发**：

- 代码主要由 AI 编程助手生成与迭代，作者负责需求提出、审阅、真机验证与发布
- 所有功能均经作者在 vivo V2426A / OriginOS 上实测后才发布
- 仓库不包含任何账户凭据、Cookie 或他人数据；运行时读取的登录态仅保存在本机，不上传
- 使用本项目产生的任何后果由使用者自行承担

## 作者

- 柯林斯家族一代目（[@NanalyCollins](https://github.com/NanalyCollins)）

## UI 与 COUI-Kit
自 v1.2.0 起设置/统计界面改用 **COUI-Kit（ColorOS「凝光」Compose 组件库 io.github.itoseo:coui:17.0.0（上游仓库 https://github.com/ItosEO/COUI-Kit））** 构建，源码在 **`coui-ui/`**（Gradle 工程）；旧的原生 View 版仍在 `src/`（历史保留）。
- 调用的全部 COUI 组件/接口清单见 **[COUI-KIT-USAGE.md](COUI-KIT-USAGE.md)**。
- 构建：`coui-ui/build_coui.sh`（本机 arm64：aapt2 走 qemu 包装，见文档）。
- 依赖签名密钥 `keystore.jks` 不入库，构建前需自备。
