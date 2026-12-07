# 第三方开源许可声明 / Third-Party Notices

本应用（通知栏话费插件，包名 `io.github.collins.balbar`）在构建/运行时使用了以下第三方组件。
本文件用于满足其许可证的分发告知义务（尤其 Mozilla Public License 2.0）。

## COUI-Kit（UI 组件库）

- 组件：`com.github.itoseo.coui-kit:coui`、`com.github.itoseo.coui-kit:coui-icons`
- 版本：`17.0.1-alpha1`
- 许可证：**Mozilla Public License 2.0 (MPL-2.0)**
- 许可证地址：https://www.mozilla.org/MPL/2.0/
- 上游源码：https://github.com/ItosEO/COUI-Kit
- 获取对应版本源码：https://github.com/ItosEO/COUI-Kit/tree/v17.0.1-alpha1
  （本应用通过 JitPack 从该上游 tag 构建的 AAR 引入，**未修改其源代码**）

> MPL-2.0 仅为文件级 copyleft。本应用对 COUI-Kit 仅作未修改的二进制依赖使用，
> 因此本应用自身源代码不因此被要求以 MPL-2.0 发布；但本应用保留了上述版权与许可证声明，
> 并向接收者提供获取 COUI-Kit 源代码的方式（见上链接）。

## AndroidX / Jetpack Compose

- 组件：`androidx.activity:activity-compose`、`androidx.compose.*`（BOM 2026.09.00）
- 许可证：Apache License 2.0 — https://www.apache.org/licenses/LICENSE-2.0
- 上游：https://github.com/androidx

## Xposed API（stub）

- 组件：`libs/xposed-stub.jar`（编译期 stub，`compileOnly`，不随 APK 分发）
- 许可证：Apache License 2.0 — https://www.apache.org/licenses/LICENSE-2.0
- 上游：https://github.com/LSPosed/LSPosed

---

MPL-2.0 标准声明（摘自 MPL 2.0 Exhibit A）：

> This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0.
> If a copy of the MPL was not distributed with this file, You can obtain one at
> https://mozilla.org/MPL/2.0/.
