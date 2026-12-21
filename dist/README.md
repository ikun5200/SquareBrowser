# 方屏浏览器（SquareBrowser）v2.1.0

面向小方屏 Android 手表的单内核浏览器。**只使用随 APK 打包的 GeckoView 128 内核，不调用系统 WebView，也没有“极速模式 / 兼容模式”切换。** 保留原有浏览、标签、地址、书签、历史、下载、密码、DoH、暗黑、全屏、页内查找、分享等功能，并补齐四入口底栏、网页铺满/完整避角、R 角安全区校准、持久化断点下载与 GitHub 镜像加速。

- 包名：`com.squarebrowser.watch`
- 版本：`2.1.0`（versionCode 9）
- 正式签名证书 SHA-256：`c26d52eed41a0037990f0216371213f44399d933a6305be9d1c70fb32d1ecaeb`
- 内核：Mozilla GeckoView `128.0.20240715142704`，随 APK 离线携带
- 适用：Android 8.0+（API 26+），`arm64-v8a` 或 `armeabi-v7a`
- 仓库与在线更新：[github.com/ikun5200/SquareBrowser](https://github.com/ikun5200/SquareBrowser)

---

## 一、装哪个 APK

安装包在 `手表浏览器/2.1.0/`，也可以从 [GitHub Releases](https://github.com/ikun5200/SquareBrowser/releases/latest) 下载：

| 文件 | 大小 | 适用 |
|---|---|---|
| `SquareBrowser-2.1.0-arm64-v8a.apk` | 约 75 MB | **优先**。ZM10/M16 为 arm64-v8a 系统 |
| `SquareBrowser-2.1.0-armeabi-v7a.apk` | 约 72 MB | 32 位系统或上面安装失败时使用 |

两个包不能同时安装（同一个包名），按设备架构选一个即可。正式包使用与 1.5/2.0/2.0.1 相同的签名，可直接覆盖升级，书签、历史、设置和密码记录沿用原 SharedPreferences / Keystore 别名。

安装方式：

```bash
adb install -r "2.1.0/SquareBrowser-2.1.0-arm64-v8a.apk"
```

或把 APK 拷进手表，用文件管理器点开安装（需要允许“安装未知应用”）。

### 2.1.0 新功能

- **从其他应用跳转**：支持 `ACTION_VIEW` 打开 http(s) 链接（冷启动和已运行状态都直达目标页），并兼容 `intent://` 外链与分享文本里的网址；打开外链时会自动收起当前覆盖层并切到新标签。
- **下载中显示进度**：菜单 → 下载 分为“下载中”和“已完成”。下载中任务显示文件名、实时速度、已下载/总大小、百分比和进度条；底部下载条同步显示进度，点击可直接进入下载列表。
- **暂停 / 继续 / 断点续传**：下载中或排队任务可点“暂停”，暂停后可点“继续”；使用 HTTP Range + If-Range 从断点续传，服务器不支持 Range 时自动从头下载。
- **重新打开应用继续下载**：任务元数据和 `.part` 文件保存在应用私有目录；退出或进程被杀后重新打开，未完成任务会自动恢复续传，手动暂停的任务保留暂停状态等待继续。
- **安装包点击安装**：已完成列表里的 `.apk` 显示“安装”，点击后检查并引导开启“安装未知应用”，返回应用自动拉起系统安装器（`FileProvider` 授权读取）；普通文件仍用“打开”。
- **GitHub 高速下载镜像**：自动识别 GitHub Release / Archive / Raw 等下载（包括跳转后的签名资源地址，会尽量保留原始 GitHub 链接以便过期后仍可续传），下载前按测速结果自动使用最快镜像；镜像失败自动回退其他镜像和 GitHub 直连。
- **镜像设置与测速页**：设置 → **GitHub 下载镜像** 可选“自动（选择最快）”“直连”或指定某一个镜像；设置 → **镜像测速** 逐个测试镜像的延迟与 256 KB 样本速度，可直接点选镜像或恢复自动选择。测速结果缓存 6 小时，过期或未测速时在下载前用 128 KB 样本自动探测（并发）。
- **在线更新复用镜像**：`update.json` 与更新 APK 也走同一套镜像排序/手动指定/回退逻辑，仍校验文件大小与 SHA-256 后再安装。

### 内置镜像说明

当前内置并在模拟器环境实测过的候选：

| 镜像 | 说明 |
|---|---|
| `https://gh-proxy.com/` | 全球 CDN，raw 与 Release 均可用（本次测速最快） |
| `https://ghfast.top/` | 多国 CDN，社区常用（测试网络下 DNS 未解析时自动跳过） |
| `https://ghproxy.net/` | 老牌 ghproxy 线路（测试网络下超时则自动跳过） |
| `https://gh-proxy.org/` | 美国节点分支 |
| `https://hk.gh-proxy.org/` | 香港节点分支 |
| `https://cors.isteed.cc/` | CORS 代理线路 |
| `https://fastgit.cc/` | 备用线路 |

这些是第三方公共代理，可用性会变化，且代理方理论上能看到中转内容。应用只会在检测到 GitHub 下载时使用它们；私密或需要登录的链接请选择“直连”。每次下载失败都会继续尝试下一个候选，最后回退 GitHub 直连。

### 下载文件位置与权限

- Android 8.0/8.1（API 26–28）：首次下载会请求存储权限；允许后保存到公共下载目录 `/sdcard/Download/`，拒绝或写入失败则保存到应用下载目录（`Android/data/com.squarebrowser.watch/files/Download/`），仍可在下载列表中打开/安装。
- Android 10+：保存到系统公共下载目录（MediaStore）。
- 同名文件自动追加 `(1)`、`(2)` 避免覆盖；下载完成前的临时文件位于应用私有目录 `files/downloads/*.part`，取消任务会删除临时文件。
- 下载列表长按任务/已完成条目可取消或删除；删除已完成条目会同时删除文件。

### 在线更新

- 应用启动约 4 秒后静默检查一次 `update.json`；也可在“菜单 → 设置 → 检查更新”手动检查。
- 清单与 APK 按“GitHub 下载镜像”设置使用最快/指定镜像，失败回退其他镜像与 GitHub 直连。
- 下载完成后校验 SHA-256 与文件大小，通过后才交给系统安装器；首次更新需要允许本应用“安装未知应用”。
- 每次发布由 `tools/publish_release.sh` 自动生成 `update.json`、创建 GitHub Release 并上传两个 APK。

### 覆盖升级说明

- 1.5 / 2.0 / 2.0.1 可以原地升级到 2.1.0，不需要卸载；旧目录中的安装包保持原样。
- 2.0.1 已包含外部链接与在线更新修复；2.1.0 继续沿用内置 GeckoView 128、四入口底栏、惰性标签、媒体当前页暂停与安全区校准。

---

## 二、原有功能（2.0 起）

### 1. 内核

- 不再依赖系统 WebView 74，避免旧内核导致的论坛、阅读和视频网站兼容问题。
- APK 内固定 GeckoView 128；初始化失败时停留在应用内错误页，**不会回退到系统内核**。
- 曾按要求优先验证内置 Chromium 138：内核签名、ABI、ICU/pak、地址空间和 Provider 替换均通过。首次失败于 Android 8.1 框架在应用内 Provider 的资源表查找（`Resources$NotFoundException` / `DeviceFormFactor`）；通过 `ResourcesManager` 注入资源后 Provider 可以初始化，但 138 在 8.1 上继续因系统缺少 `android.webkit.PacProcessor` 发生原生崩溃。后续又验证了 Cromite 137（minSdk 26、arm64），同样因缺少 `PacProcessor` 与 renderer crash 失败。按“完整性优先、可采用其他内置内核”原则，正式版采用内置 GeckoView 128。

### 2. 界面与安全区

- 底栏四个入口：**后退、地址、标签、菜单**；前进放在菜单内，地址区域占剩余宽度。
- 主要按钮触控容器至少 44dp，图标与触控区分离。
- 网页默认**尽量铺满**；设置中可切到**完整避角**，此时真实网页视口四边内缩，而不是盖一层遮罩。
- 设置 → **屏幕 R 角校准**：四边各 0–48dp、圆角预设 0–48dp，即时保存并预览四角。原生工具栏、菜单、标签、设置、下载与镜像页始终避让安全区。
- 全屏后右下角保留恢复按钮，退出视频全屏不会丢失工具栏。

### 3. 标签与媒体

- 标签元数据与页面实例分离：冷启动只加载选中页，其余标签按需加载。
- 后台标签调用 `setActive(false)` 并显式暂停页面媒体；切标签、锁屏或离开应用时视频/音频暂停，返回后不自动续播。
- 标签上限、恢复标签、崩溃恢复、隐私标签、默认隐私等能力保留。

### 4. 网络、密码与隐私

- DoH 三态：关 / 优先 / 仅 DoH。默认 DNS.SB IP（`185.222.222.222`），可切换 DoH 服务器。
- “优先”允许回退系统 DNS；“仅 DoH”解析失败时不会偷偷回退。
- 密码使用 Android Keystore AES/GCM 保存在本机；按来源域名匹配，登录成功后由内核提示保存，刷新/再次打开登录页可自动回填。
- 隐私标签、默认隐私、跟踪保护、强制暗黑、JavaScript 开关、保持屏幕常亮、清除浏览数据等设置保留。

保留的其他功能：主页、搜索引擎、书签、历史、页内查找、分享、手机/适屏/桌面模式、全屏、关于、退出。

---

## 三、验证结果

验证环境：Android 9（API 28）模拟器，逻辑分辨率 320×385、160dpi，arm64-v8a；**尚未在 ZM10/M16 实机验证**。因此下表中的模拟器结论不能替代手表上的速度、耗电和真实 R 角验收。

| 项目 | 结果 | 说明 |
|---|---|---|
| 外部链接（已运行） | 通过 | `am start -a VIEW` 传入本地测试页，在运行中的浏览器新标签直达，不再停留主页 |
| 外部链接（冷启动） | 通过 | 强制停止后从 `ACTION_VIEW` 冷启动，直接打开目标页；`cmd package query-activities` 可见浏览器注册 |
| 下载中进度显示 | 通过 | “下载中”分区显示文件名、实时速度、大小/百分比与进度条；底部下载条同步，可点击进入列表 |
| 暂停 / 继续 | 通过 | 6MB/12MB 慢速测试文件暂停后 `.part` 不再增长，状态写为“已暂停”；继续时服务端收到 `Range: bytes=<已下载>-` 并返回 206 |
| 重开应用续传 | 通过 | 暂停后强杀重开保留暂停任务并可继续；下载中强杀重开自动恢复，服务端收到从 `.part` 长度开始的 Range 请求 |
| 下载完成保存 | 通过 | 允许存储权限后保存到 `/sdcard/Download/`；未授权时保存到应用下载目录；同名自动编号 |
| APK 点击安装 | 通过 | 下载 81.5MB 测试 APK → 点“安装” → 跳转“安装未知应用” → 开启返回后自动拉起 PackageInstaller → 显示“App installed” |
| GitHub 自动镜像 | 通过 | 无缓存时并发探测选择 gh-proxy.com；下载 2.0.1 armeabi-v7a APK 与源码 ZIP 均完成，APK SHA-256 与 `update.json` 一致 |
| 镜像测速页 | 通过 | 7 个镜像逐个显示 256KB 样本速度/延迟/失败原因；最快标记正确，可点选镜像或恢复自动 |
| 手动指定镜像 | 通过 | 设置对话框选择 gh-proxy.com 后，设置行与镜像测速页显示“使用中”，下载日志首候选为该镜像 |
| 在线更新逻辑 | 通过（构建后校验） | 清单仍由 `publish_release.sh` 生成，清单与 APK 通过同一镜像模块排序；实机安装确认待在手表完成 |
| 仅内置内核启动 | 通过 | 无系统 WebView 初始化；Gecko 进程正常 |
| 四入口底栏 / 安全区 | 通过 | 后退/地址/标签/菜单；完整避角时 WebView 实际 bounds 四边内缩 |
| 标签惰性恢复 / 媒体暂停 | 通过 | 后台标签不预加载；切标签触发 `pause`，返回保持暂停 |
| 论坛（linux.do）/ 哔哩哔哩 | 通过 / 部分通过 | 论坛可进首页；B 站桌面模式下可播放，手机版会尝试拉起客户端 |
| 真实 R 角、手表速度、耗电 | 未验证 | 需要实机 |

截图见 `dist/screenshots/`：`downloads-2.1.png`、`download-paused-2.1.png`、`mirror-test-2.1.png`、`apk-installer-2.1.png`，以及 2.0 的 `home.png`、`menu.png`、`tabs.png`、`settings.png`、`calibration.png`、`page-inset.png`、`fullscreen.png`、`bookmarks.png`、`password-save.png`、`password-autofill.png`、`downloads.png`、`forum.png`、`bilibili-home.png`、`bilibili-play.png`、`media-pause.png`、`update.png`。

---

## 四、已知限制

1. **未实机验收。** 模拟器无法还原 ZM10/M16 的圆角实际半径、真实网络到国内镜像的速度、发热和续航；R 角默认值只是保守起点，建议在手表上用“屏幕 R 角校准”调整。
2. 内核版本：140+ GeckoView 需要 compileSdk 35（本机未安装也未擅自接受 SDK 许可），133 在模拟器加载论坛时出现过内容进程崩溃且包体明显增大；正式包保留 128。Chromium 137/138 已确认在 Android 8.1 上因缺少 `android.webkit.PacProcessor` 不可用。
3. 下载暂停/续传依赖 HTTP Range。普通 HTTP(S) 文件与 GitHub 资源均支持；极少数必须依赖登录 Cookie、一次性 POST 或 `blob:` 的链接，暂停后继续或重启后可能失败，需要重新从页面下载；`blob:` 等非 HTTP 链接不支持断点续传。
4. GitHub 镜像是第三方公共服务，域名可能失效、限速或调整策略；本版会自动探测并跳过失败镜像、回退直连，也可在设置中固定镜像或关闭镜像。镜像方理论上可见中转 URL 与内容，请勿用于私密下载。
5. 在线更新和浏览器下载使用两套界面：浏览器下载支持暂停/续传/持久化列表；应用内“检查更新”保持独立进度对话框与 SHA-256 校验流程。
6. “强制暗黑”通过内置 WebExtension 反转页面颜色，复杂站点可能显示异常。

---

## 五、从源码构建

工程目录：`手表浏览器/SquareBrowser-gecko/`

```bash
cd SquareBrowser-gecko
JAVA_HOME=/path/to/jdk17 ./gradlew :app:assembleRelease
```

- `app/build.gradle`：`minSdk 26`、`targetSdk 34`、`versionCode 9`、ABI splits（arm64-v8a / armeabi-v7a）。
- 签名读取根目录的 `keystore.properties` 与 `keystore/`（不随源码包分发）。
- GeckoView 128 AAR 固定在本地 Maven 仓库（`~/.m2/repository`），`settings.gradle` 已加入 `mavenLocal()`；离线构建不再依赖 Mozilla Maven 的大文件下载。
- 发布：`tools/publish_release.sh "发布说明"`（自动递增补丁版本并生成 `update.json`），或手动修改版本号后 `tools/publish_release.sh --no-bump "发布说明"`。

第三方组件与许可证见 `dist/THIRD_PARTY_NOTICES.md`。
