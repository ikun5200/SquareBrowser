# 方屏浏览器（SquareBrowser）v2.0.1

面向小方屏 Android 手表的单内核浏览器。**只使用随 APK 打包的 GeckoView 128 内核，不调用系统 WebView，也没有“极速模式 / 兼容模式”切换。** 原来的浏览、标签、地址、书签、历史、下载、密码、DoH、暗黑、全屏、页内查找、分享等功能均保留，并补上了四入口底栏、网页铺满/完整避角两种显示方式和 R 角安全区校准。

- 包名：`com.squarebrowser.watch`
- 版本：`2.0.1`（versionCode 8）
- 正式签名证书 SHA-256：`c26d52eed41a0037990f0216371213f44399d933a6305be9d1c70fb32d1ecaeb`
- 内核：Mozilla GeckoView `128.0.20240715142704`，随 APK 离线携带
- 适用：Android 8.0+（API 26+），`arm64-v8a` 或 `armeabi-v7a`
- 仓库与在线更新：[github.com/ikun5200/SquareBrowser](https://github.com/ikun5200/SquareBrowser)

---

## 一、装哪个 APK

安装包在 `手表浏览器/2.0.1/`，也可以从 [GitHub Releases](https://github.com/ikun5200/SquareBrowser/releases/latest) 下载：

| 文件 | 大小 | 适用 |
|---|---|---|
| `SquareBrowser-2.0.1-arm64-v8a.apk` | 约 75 MB | **优先**。ZM10/M16 为 arm64-v8a 系统 |
| `SquareBrowser-2.0.1-armeabi-v7a.apk` | 约 72 MB | 32 位系统或上面安装失败时使用 |

两个包不能同时安装（同一个包名），按设备架构选一个即可。正式包使用与 1.5 相同的签名，可直接覆盖升级，书签、历史、设置和密码记录沿用原 SharedPreferences / Keystore 别名。

安装方式：

```bash
adb install -r "2.0.1/SquareBrowser-2.0.1-arm64-v8a.apk"
```

或把 APK 拷进手表，用文件管理器点开安装（需要允许“安装未知应用”）。

### 在线更新

- 应用启动约 4 秒后静默检查一次 `update.json`；也可在“菜单 → 设置 → 检查更新”手动检查。
- 清单与 APK 优先使用镜像（jsDelivr、ghproxy、gh-proxy），失败后回退 GitHub 直连。
- 下载完成后校验 SHA-256 与文件大小，通过后才交给系统安装器；首次更新需要允许本应用“安装未知应用”。
- 每次发布由 `tools/publish_release.sh` 自动生成 `update.json`、创建 GitHub Release 并上传两个 APK。

### 2.0.1 修复

- 修复点击 `target="_blank"` / `window.open()` 外部链接时的崩溃：
  `AssertionError: Must use an unopened GeckoSession instance`。新会话现在以未打开状态交给 GeckoView，Gecko 打开并开始加载后再切换标签。
- 修复从其他应用通过 `ACTION_VIEW` 打开 http(s) 链接时只显示主页的问题。
- 新增 GitHub 镜像在线更新与 SHA-256 校验。
- 2.0 的界面、安全区、DoH、密码、下载与媒体暂停保持不变。

### 覆盖升级说明

- 1.5 / 2.0 可以原地升级到 2.0.1，不需要卸载；旧目录中的安装包保持原样。
- 升级后首次启动只加载当前标签；其余恢复标签先显示标题和地址，点开时才联网加载。
- 1.5 的系统 WebView 模式被移除；所有网页都由内置 GeckoView 渲染。

---

## 二、2.0 的主要变化

### 1. 内核

- 不再依赖系统 WebView 74，避免旧内核导致的论坛、阅读和视频网站兼容问题。
- APK 内固定 GeckoView 128；初始化失败时停留在应用内错误页，**不会回退到系统内核**。
- 曾按要求优先验证内置 Chromium 138：内核签名、ABI、ICU/pak、地址空间和 Provider 替换均通过。首次失败于 Android 8.1 框架在应用内 Provider 的资源表查找（`Resources$NotFoundException` / `DeviceFormFactor`）；后续通过 `ResourcesManager` 注入资源后 Provider 可以初始化，但 138 在 8.1 上继续因系统缺少 `android.webkit.PacProcessor` 发生原生崩溃。该版本虽然标称 Android 8.0+，实测在 8.1 上不可用（同类项目的公开测试也记录了这一情况）。按已确认的“完整性优先、可采用其他内置内核”原则，正式版采用内置 GeckoView 128。

### 2. 界面与安全区

- 底栏四个入口：**后退、地址、标签、菜单**；前进放在菜单内，地址区域占剩余宽度。
- 主要按钮触控容器至少 44dp，图标与触控区分离。
- 网页默认**尽量铺满**；设置中可切到**完整避角**，此时真实网页视口四边内缩，而不是盖一层遮罩。
- 设置 → **屏幕 R 角校准**：四边各 0–48dp、圆角预设 0–48dp，即时保存并预览四角。原生工具栏、菜单、标签、设置与全屏恢复按钮始终避让安全区。
- 全屏后右下角保留恢复按钮，退出视频全屏不会丢失工具栏。

### 3. 标签与媒体

- 标签元数据与页面实例分离：冷启动只加载选中页，其余标签按需加载。
- 后台标签调用 `setActive(false)` 并显式暂停页面媒体；切标签、锁屏或离开应用时视频/音频暂停，返回后不自动续播。
- 标签上限、恢复标签、崩溃恢复、隐私标签、默认隐私等 1.5 能力保留。

### 4. 网络、密码与下载

- DoH 三态：关 / 优先 / 仅 DoH。默认 DNS.SB IP（`185.222.222.222`），可切换 DoH 服务器。
- “优先”允许回退系统 DNS；“仅 DoH”解析失败时不会偷偷回退。
- 密码使用 Android Keystore AES/GCM 保存在本机；按来源域名匹配，登录成功后由内核提示保存，刷新/再次打开登录页可自动回填。
- 下载任务继续落盘到公共下载目录；旧系统会请求存储权限，下载列表可打开、删除，进度在页面底部显示。

保留的其他功能：主页、搜索引擎、书签、历史、页内查找、分享、手机/适屏/桌面模式、全屏、JavaScript 开关、强制暗黑、跟踪保护、保持屏幕常亮、清除浏览数据、关于、退出。

---

## 三、验证结果

验证环境：Android 11（API 28）模拟器，逻辑分辨率 320×385、160dpi，arm64-v8a；**尚未在 ZM10/M16 实机验证**。因此下表中的模拟器结论不能替代手表上的速度、耗电和真实 R 角验收。

| 项目 | 结果 | 说明 |
|---|---|---|
| 覆盖升级 1.5 → 2.0.1 | 通过 | 同包名、同签名，`versionCode 6 → 8`，无需卸载 |
| 新窗口外部链接 | 通过 | 修复 `target=_blank` 的 `Must use an unopened GeckoSession` 崩溃，新标签正常打开 |
| ACTION_VIEW 外部链接 | 通过 | 从其他应用打开 http(s) 链接直达网页，不再只显示主页 |
| 在线更新检查 | 通过 | 自动发现 2.0.1，显示版本、说明、架构与大小 |
| 更新下载 | 通过 | 镜像下载进度正常推进；SHA-256 与系统安装确认待在实机完成 |
| 仅内置内核启动 | 通过 | 无系统 WebView 初始化；Gecko 进程正常 |
| 冷启动（模拟器） | 0.7–1.5 秒 | `am start -W` 实测；手表会明显更慢 |
| 内存（模拟器） | 约 182 MB PSS | 含 Gecko 主进程；后台标签按需加载 |
| 四入口底栏 | 通过 | 后退/地址/标签/菜单；前进在菜单 |
| 网页铺满 / 完整避角 | 通过 | 完整避角时 WebView 实际 bounds 四边各缩 8dp |
| R 角校准 | 通过 | 四边 + 圆角预设、即时预览、全部控件可滚动到达 |
| 标签惰性恢复 | 通过 | 冷启动后后台标签不发请求；选中后才加载 |
| 媒体仅当前页 | 通过 | 切标签触发 `pause`，返回保持暂停 |
| 密码保存/回填 | 通过 | 本地测试页保存 1 条，刷新后自动填充；未使用真实账号 |
| DoH 仅模式 | 通过 | “仅 DoH”下成功打开未缓存过的 `example.com` |
| 下载 | 通过 | 下载 1 KB 文件，`/sdcard/Download/browser-test.bin`，列表可见 |
| 论坛（linux.do） | 通过 | Cloudflare 人机验证后进入首页；首次验证在模拟器上卡住一次，重新提交后通过 |
| 哔哩哔哩 | 部分通过 | 首页、视频页、桌面模式播放通过；手机版播放会尝试拉起 App |
| 全屏 / 恢复 | 通过 | 全屏隐藏工具栏，右下角按钮恢复 |
| 真实 R 角、手表速度、耗电 | 未验证 | 需要实机 |
| B 站手机版网页播放 | 受限 | 站点主动跳转客户端；桌面 UA 下可播放 |

截图见 `dist/screenshots/`：`home.png`、`menu.png`、`tabs.png`、`settings.png`、`calibration.png`、`page-inset.png`、`fullscreen.png`、`bookmarks.png`、`password-save.png`、`password-autofill.png`、`downloads.png`、`forum.png`、`bilibili-home.png`、`bilibili-play.png`、`media-pause.png`、`update.png`。

---

## 四、已知限制

1. **未实机验收。** 模拟器无法还原 ZM10/M16 的圆角实际半径、1.4 GHz 四核速度、发热和续航；R 角默认 8dp 只是保守起点，建议在手表上用“屏幕 R 角校准”调到四角标记都完整可见。
2. 内核版本选择：140 及以上版本的 GeckoView 会引入要求 compileSdk 35 的 AndroidX（本机只有 android-34 平台，未在未获授权时安装新 SDK）。133 可以编译运行，但在模拟器加载 Cloudflare 论坛时出现过一次内容进程崩溃（自动恢复），且 APK 从 75 MB 增至约 130 MB、冷启动变慢，因此正式包保留已通过完整回归的 128。128 与 1.5 兼容模式同源，但 2.0 通过单内核、惰性标签和显式媒体暂停解决了 1.5 的模式切换与后台负载问题。
3. B 站手机版会拦截网页播放并引导安装 App；切到“桌面”页面模式后可正常播放。其他视频站点的 MSE/DRM 行为取决于站点和内核。
4. “强制暗黑”通过内置 WebExtension 反转页面颜色，复杂站点可能显示异常。
5. 下载在 Android 8.1 需要存储权限；拒绝后只能保留任务记录，不能写入公共下载目录。

---

## 五、从源码构建

工程目录：`手表浏览器/SquareBrowser-gecko/`

```bash
cd SquareBrowser-gecko
JAVA_HOME=/path/to/jdk17 ./gradlew :app:assembleRelease
```

- `app/build.gradle`：`minSdk 26`、`targetSdk 34`、`versionCode 8`、ABI splits（arm64-v8a / armeabi-v7a）。
- 签名读取根目录的 `keystore.properties` 与 `keystore/`（不随源码包分发）。
- GeckoView 128 AAR 固定在本地 Maven 仓库（`~/.m2/repository`），`settings.gradle` 已加入 `mavenLocal()`；离线构建不再依赖 Mozilla Maven 的大文件下载。
- 单元测试：`./gradlew :app:testDebugUnitTest`（本次主要验证为模拟器端到端测试，Gecko 内核本身没有离线单测）。

第三方组件与许可证见 `dist/THIRD_PARTY_NOTICES.md`。
