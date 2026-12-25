# OpenLive

<p align="center"><img src="docs/logo.png" alt="OpenLive" width="640"></p>

**纯净开源的 Android TV / 手机电视直播播放器**：一套 Kotlin + Compose 代码，同时产出手机端与 TV 端两个 APK；无广告、无统计、无账号、不做影视点播聚合。

- 当前版本：`v0.5.0`（versionCode 6）
- 许可：GPL-3.0（见 [LICENSE](LICENSE)）· 使用前请阅读 [DISCLAIMER.md](DISCLAIMER.md)
- 方案与调研：[docs/方案.md](docs/方案.md)（48 个 GitHub 同类项目调研 + 28 条建议）

## 功能

- **直播源**：M3U / M3U8 / TXT（`频道名,地址` + `分组,#genre#`）、本地文件（SAF）导入；导入前需勾选来源合法确认（未填地址 / 未勾选时在按钮旁提示原因）；支持刷新（ETag / Last-Modified 条件请求，按钮行内显示进度）、取消导入、失败先弹原因再回填草稿、删除确认展示频道/线路数、删除失败提示；卡片展示该源贡献的频道数与线路数，以及上次刷新失败原因；所有写操作串行执行
- **内置源**：**首次启动后台自动导入**两个第三方公开地址（只预置 URL，不打包内容；可删除，删除后不会再自动加回；单项失败下次冷启动继续重试），首次导入在直播页非阻塞展示进度，可随时进入源管理：
  - 直播源 `https://gh-proxy.com/raw.githubusercontent.com/vbskycn/iptv/refs/heads/master/tv/iptv4.m3u`
  - 节目单 `http://epg.51zmt.top:8000/e.xml.gz`（gzip 自动解压）
- **播放**：Media3 / ExoPlayer（HLS、HTTP 渐进式、RTSP；`rtp://` / `udp://` 组播提示先经 rtp2httpd / udpxy 转单播）；首选线路优先、失败或首帧 8 秒超时自动换线、失败遮罩可直接重试或换线；音频焦点、播放期间保持唤醒；首次启动或移动网络下不自动起播（显示「点击播放」），之后 Wi-Fi / 非计费网络自动续播上次可播频道；切到源管理页或退后台自动暂停并保留缓冲，返回后无缝续播
- **全屏观看**：播放中点击视频或右上角全屏按钮进入全屏（铺满整屏、避开刘海与手势条）；点屏幕切换控件显隐，3 秒无操作自动淡出；返回键或右上角关闭退出全屏；横竖屏旋转、切后台恢复均保持全屏与播放进度
- **频道**：搜索（输入轻量防抖，键盘弹出时自动收起播放区让结果可见，拖动列表或选台自动收起键盘）、分组筛选（全部/收藏互斥，分组标签半露时自动完整滚入）、收藏（列表不跳行，行尾星标可直接点选，不触发换台）、多线路切换、失败重试、分类失效自动回退；列表序号稳定不随收藏变化；筛选变化回到顶部，换台后才滚动到选中频道
- **手机 UI**：深海军蓝 + 青色主题；播放环品牌字标、16:9 播放卡（紧凑区间让首屏可见 5 行以上频道）、紧凑当前频道与节目单卡片、搜索框、分组标签、圆角频道列表（序号头像 / 状态点 / 收藏星 / 48dp 触控目标）
- **TV UI（电视家风格）**：全屏视频为底，左侧半透明频道面板（分组 + 频道列表），顶部叠加当前频道 / 线路 / 节目单与操作，底部遥控提示与项目联系方式；遥控器方向键移动焦点、确认键换台
- **关于入口**：手机端「直播源」页底部展示 OpenLive 版本、GitHub 项目主页与作者联系方式（点击可直接打开）
- **EPG**：XMLTV 解析（`tvg-id` 精确匹配 → 频道名归一化匹配 → 频道稳定 ID 兜底），显示当前 / 下一节目与进度；解析阶段只保留 `[-24h, +72h]` 窗口；切台后前 60 秒每 5 秒刷新，之后 30 秒
- **其他**：退出重进恢复上次可播频道与线路；TV / 宽屏 / 手机三套布局；中英双语；失败原因按 HTTP / 超时 / 网络 / 解析 / 解码分类显示

## 安装包与兼容性

同一套代码通过 `form` flavor 生成两个 APK（debug 签名，单 APK 通用，正式签名与发布流程待后续阶段）：

| 形态 | 文件 | applicationId | 入口 | 兼容性 |
|---|---|---|---|---|
| 手机端 | `app/build/outputs/apk/mobile/debug/app-mobile-debug.apk` | `io.github.looomix.openlive` | 手机桌面 | Android 5.0+（minSdk 21），arm64-v8a / armeabi-v7a / x86 / x86_64 |
| TV 端 | `app/build/outputs/apk/tv/debug/app-tv-debug.apk` | `io.github.looomix.openlive.tv` | Android TV Leanback 桌面（同时保留普通桌面入口，兼容国产盒子） | Android 5.0+（minSdk 21），含 TV 横幅 |

两包名不同，可同机共存；应用无按 ABI 拆分的原生代码（仅 AndroidX 自带 4 种 ABI 的 path 库），因此手机端无需选择架构版本。

## 构建与测试

需要 JDK 17、Android SDK 35（Build-Tools 35.0.0），版本固定在 `gradle/libs.versions.toml`。

```powershell
# 全部单测（49 个）
gradle :core:parser:test :core:data:testDebugUnitTest :core:player:testDebugUnitTest :feature:live:testDebugUnitTest
# 两个 APK
gradle :app:assembleMobileDebug :app:assembleTvDebug
# Lint
gradle :app:lintMobileDebug :app:lintTvDebug
```

## 模块

| 模块 | 说明 |
|---|---|
| `app` | 壳：`OpenLiveApp`、`AppContainer`（手写 DI + 内置源首次导入）、`MainActivity`（live ↔ sources 路由）、主题、`mobile` / `tv` 双 flavor 清单与入口 |
| `core:model` | 纯 Kotlin 模型：`Channel` / `Stream` / `EpgProgram` / `EpgChannel` / `SourceSubscription` / `SourceKind` |
| `core:parser` | 纯 Kotlin 解析器：`M3uParser`、`TxtPlaylistParser`、`XmltvParser`（SAX 流式 + 时间窗口过滤）、`PlaylistParser`、`ChannelNameNormalizer` |
| `core:data` | Room v3（含 2→3 迁移，不静默清库）、`SourceFetcher` / `AndroidSourceFetcher`（条件请求、跨协议重定向、可取消、gzip 解压、32 MB 上限、UTF-8→GB18030 回退）、`ImportCoordinator`、`SourceImporter`、`PresetSources` / `PresetSeeder`、`PlaybackMemory` |
| `core:player` | `LivePlayer`、`Media3LivePlayer`、`PlaybackController`（首选线路、自动换线、同线路重试、首帧超时、结构化失败原因） |
| `feature:live` | `LiveViewModel` / `LiveScreen`（手机 / 宽屏 / TV 布局）、`SourcesViewModel` / `SourcesScreen`、`ChannelFiltering`、`OpenLiveDesign` |

## 隐私与合规

- 权限仅 `INTERNET`、`ACCESS_NETWORK_STATE`、`WAKE_LOCK`；无广告、统计、账号、崩溃上报。
- 首次启动预置的两个公开源由第三方运营，本项目不托管其内容；可随时删除。其他来源由用户自行导入并自行确保合法。
- 运营商 IPTV 组播 / 单播地址仅限本人合法开通的宽带账号在授权范围内使用。
- 订阅、节目单、收藏、观看记录只存在本机 SQLite / SharedPreferences。