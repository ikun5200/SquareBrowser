# 方屏浏览器（SquareBrowser）

面向小方屏 Android 手表的单内核浏览器。只使用随 APK 内置的 GeckoView 128，不调用系统 WebView；针对 320×385、2 GB 内存的手表做了标签惰性加载、媒体暂停和 R 角安全区适配。

- 包名：`com.squarebrowser.watch`
- 当前版本：`2.0.1`（versionCode 8）
- 最低系统：Android 8.0（API 26）
- 架构：`arm64-v8a` / `armeabi-v7a`
- 内核：Mozilla GeckoView `128.0.20240715142704`（MPL 2.0）
- 正式签名证书 SHA-256：`c26d52eed41a0037990f0216371213f44399d933a6305be9d1c70fb32d1ecaeb`

## 下载与安装

从 [Releases](https://github.com/ikun5200/SquareBrowser/releases/latest) 下载与手表架构匹配的 APK：

| 文件 | 适用 |
|---|---|
| `SquareBrowser-<版本>-arm64-v8a.apk` | ZM10/M16 等 arm64 手表，优先 |
| `SquareBrowser-<版本>-armeabi-v7a.apk` | 32 位系统 |

两个包不能同时安装；使用与旧版相同的签名，可直接覆盖升级并保留书签、历史、设置和密码记录。

## 在线更新

应用启动 4 秒后静默检查一次 GitHub 上的 `update.json`，也可在“菜单 → 设置 → 检查更新”手动检查。

- 更新清单和安装包优先走镜像（jsDelivr / ghproxy / gh-proxy），失败后回退 `raw.githubusercontent.com` 与 GitHub Releases 直连。
- 下载完成后按清单中的 SHA-256 与文件大小校验，校验通过才会打开系统安装器。
- Android 8+ 首次更新需要允许本应用“安装未知应用”。

`update.json` 由 `tools/publish_release.sh` 在每次发布时生成并提交。

## 2.0.1 修复

- 修复点击 `target="_blank"` / `window.open()` 外部链接时的崩溃：
  `GeckoResult.UncaughtException: AssertionError: Must use an unopened GeckoSession instance`。
  新窗口会话现在以未打开状态交给 GeckoView，Gecko 打开并开始加载后再切换到该标签。
- 修复从其他应用通过 `ACTION_VIEW` 打开 http(s) 链接时只显示主页的问题。
- 新增 GitHub 在线更新（镜像回退 + SHA-256 校验 + 系统安装器）。
- 2.0 的四入口底栏、网页铺满/完整避角、R 角校准、DoH、密码、下载、媒体当前页暂停等保持不变。

## 构建

```bash
JAVA_HOME=/path/to/jdk17 ./gradlew :app:assembleRelease
```

- `compileSdk 34` / `targetSdk 34` / `minSdk 26`
- GeckoView AAR 从 `maven.mozilla.org` 或本地 `~/.m2` 获取
- 正式签名读取本地 `keystore.properties` 与 `keystore/`，两者不会提交到仓库

## 目录

- `app/src/main/java/com/squarebrowser/watch/`：浏览器、标签、设置、下载、密码、更新
- `app/src/main/assets/home.html`：内置主页
- `app/src/main/assets/extensions/`：强制暗黑扩展
- `dist/`：完整说明、验证结果、第三方声明与截图
- `tools/publish_release.sh`：构建、发布 GitHub Release、更新 `update.json`

## 说明

源码公开用于审阅、构建和问题复现；未另行授予再分发许可。GeckoView 及其依赖遵循各自许可证，见 [THIRD_PARTY_NOTICES](dist/THIRD_PARTY_NOTICES.md)。本项目与 Mozilla、Google 无隶属关系。
