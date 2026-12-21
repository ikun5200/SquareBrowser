# 方屏浏览器（SquareBrowser）

面向小方屏 Android 手表的单内核浏览器。只使用随 APK 内置的 GeckoView 128，不调用系统 WebView；针对 320×385、2 GB 内存的手表做了标签惰性加载、媒体暂停和 R 角安全区适配。

- 包名：`com.squarebrowser.watch`
- 当前版本：`2.1.0`（versionCode 9）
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

## 2.1.0 新功能

- **外部链接跳转**：支持其他应用通过 `ACTION_VIEW` 打开 http(s) 链接、`intent://` 外链，以及分享文本中的网址；冷启动和已运行状态都会直达目标页。
- **下载管理重做**：下载列表新增“下载中”分区，实时显示每个任务的速度、已下载/总大小、百分比和进度条。
- **暂停与断点续传**：下载中任务可暂停、继续；暂停或应用被关闭后保留 `.part` 文件，重新打开应用会恢复未完成任务并自动续传（HTTP Range / If-Range）。
- **安装包一键安装**：下载的 `.apk` 在列表中显示“安装”，自动申请“安装未知应用”权限并拉起系统安装器；失败或未授权的声音均有提示。
- **GitHub 高速镜像**：内置 gh-proxy.com、ghfast.top、ghproxy.net、gh-proxy.org、hk.gh-proxy.org、cors.isteed.cc、fastgit.cc。识别到 GitHub 资源下载（Release / Archive / Raw 等）时自动选择测速最快的镜像，失败自动回退其他镜像和 GitHub 直连；设置中可手动指定镜像或直连。
- **镜像测速页**：设置 → 镜像测速，逐个用 256 KB 样本测试延迟与速度，显示结果并可直接选用某个镜像；“自动选择最快镜像”会恢复自动模式（结果缓存 6 小时，过期后下载前自动探测）。
- **在线更新**也复用同一套镜像选择与测速结果；仍使用 SHA-256 与文件大小校验后交给系统安装器。

## 在线更新

应用启动 4 秒后静默检查一次 GitHub 上的 `update.json`，也可在“菜单 → 设置 → 检查更新”手动检查。

- 清单与安装包按“GitHub 下载镜像”设置选择最快/指定镜像，失败后回退其他镜像与 GitHub 直连。
- 下载完成后按清单中的 SHA-256 与文件大小校验，校验通过才会打开系统安装器。
- Android 8+ 首次更新或安装下载的 APK 需要允许本应用“安装未知应用”。

`update.json` 由 `tools/publish_release.sh` 在每次发布时生成并提交。

## 构建

```bash
JAVA_HOME=/path/to/jdk17 ./gradlew :app:assembleRelease
```

- `compileSdk 34` / `targetSdk 34` / `minSdk 26`
- GeckoView AAR 从 `maven.mozilla.org` 或本地 `~/.m2` 获取
- 正式签名读取本地 `keystore.properties` 与 `keystore/`，两者不会提交到仓库

## 目录

- `app/src/main/java/com/squarebrowser/watch/`：浏览器、标签、设置、下载管理、GitHub 镜像、密码、更新
- `app/src/main/assets/home.html`：内置主页
- `app/src/main/assets/extensions/`：强制暗黑扩展
- `dist/`：完整说明、验证结果、第三方声明与截图
- `tools/publish_release.sh`：构建、发布 GitHub Release、更新 `update.json`

## 说明

源码公开用于审阅、构建和问题复现；未另行授予再分发许可。GeckoView 及其依赖遵循各自许可证，见 [THIRD_PARTY_NOTICES](dist/THIRD_PARTY_NOTICES.md)。GitHub 镜像为第三方代理服务，仅用于公开资源加速，请勿通过镜像传输私密或需登录的内容。本项目与 Mozilla、Google 无隶属关系。
