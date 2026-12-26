# Phase B — 首页与全局导航精修

## 修改清单（文件：`ui/MainActivity.kt`、`app/build.gradle.kts`、`Telemetry.kt`、`app/libs/xposed-api-stub-1.5.jar`）

| 位置 | 修改前 | 修改后 | 理由 |
|---|---|---|---|
| 全局 `pageTitle()` | padding 12/18dp，标题 25sp，副标题 13sp | padding 4/12dp（Token），标题 23sp，副标题 13sp(Token)，`includeFontPadding=false` | 五页共享的页面标题更紧凑，去掉顶部冗余 |
| `buildTopBar()` Miuix | 22/12/20/8 padding，30dp 图标，24sp BT7274 | 16/6/16/2 padding(Token)，26dp 图标，21sp，8dp 间距 | 压低全局品牌区高度，保留品牌识别 |
| `buildTopBar()` Material | 34dp 方形图标、21sp 标题 | 28dp、20sp、同款紧凑 padding；版本胶囊 `Gravity.CENTER` | 两套风格保持同一头部规范 |
| 首页标题 | "控制中心 / BETTER TIM · CONTROL CENTER" | "控制中心 / TIM 识别 · Hook 运行状态 · 常用功能" | 去掉装饰性英文副标题，副标题解释页面用途 |
| `buildHomeTargetCard()` | 竖向：pill + TARGET APPLICATION + 30sp TIM + 版本行，约 150dp 高；padding 18/16/18/18 | 横向：左侧 TIM 22sp + 等宽版本/包名两行、右侧状态 pill；padding 14/12/14/12；版本不匹配时在左侧加一行警告 | 核心信息（识别状态/TIM/版本/包名）全部保留，大幅降低卡片高度 |
| `buildHomeMetrics()` | 两段 11.5sp 长文："当前偏好已启用…" + stateDetail 连排 | 两行带标签的状态："配置｜已启用 38/41 项 · 仅本地偏好，不代表 Hook 已加载"；"运行｜心跳 … 已上报 … INSTALLED"（异常/待检查用语义色） | 明确分离持久配置与运行态，便于扫读 |
| `metricCard()` | elevation 0.4，padding 12/12 | elevation 0.3，padding 11/11，标签上间距 4dp | 统一数字基线与间距，降低阴影 |
| `buildOverviewRow()` | 摘要 maxLines=1，无标题省略 | 标题 maxLines=1+END 省略；摘要 maxLines=2+END 省略+行距 1.35；状态 maxLines=1 | 长摘要保留两行，不挤压右侧状态/箭头 |
| `buildBottomNavigation()` | 6dp padding，surface 0.97+outline 0.9 描边，elevation 6，图标 21dp，标签 10.5sp，item 54dp | 5dp padding，surface 0.94+outline 0.55，elevation 3，图标 22dp(Token)，标签 11sp，item 50dp | 降低 Dock 视觉重量；图标/文字居中保持；选中态仍为 primaryContainer 胶囊 + primary 图标/粗体文字 |
| `updateNavigationSelection()` | 选中背景 primaryContainer dp(18) | primaryContainer 92% alpha dp(16) | 与更轻的 Dock 视觉一致；未选中无背景 |
| `pageScroll()` | 底部 padding 28dp | 36dp | 最后一项内容不被底部 Dock/手势区遮挡 |
| `root` | 无显式 insets | `fitsSystemWindows = true` | 显式消费状态栏/刘海/手势与三键导航 Insets；根为纵向布局，pageHost weight=1，Dock 为独立底部兄弟节点，不与页面内容重叠 |
| `UiTokens` | 只 import 未使用 | 顶栏/标题/导航实际引用 Spacing/Radius/Size/TypeScale/Elevation | 开始把现有 Token 落到组件上，未改动 Token 值 |
| 构建 | v5.1.2（37） | v5.2.0（38）；补齐 `app/libs/xposed-api-stub-1.5.jar` | 优化版本递增；修复 Gradle 可构建性（Phase A 已记录） |

未改动任何 Hook、Config/ConfigProvider/Telemetry 事件格式、FeatureRegistry 数据、RuleEngine、BackupManager、DiagnosticsStore、GitHubUpdater。`Telemetry.MODULE_VERSION` 随版本改为 `5.2.0`（仅版本串）。

## 构建结果

- Gradle：`GRADLE_USER_HOME=work/gradle_clean gradle.bat -p work/ui2_stage2/bt7274-ui20 --offline --no-daemon --console=plain assembleRelease` → **BUILD SUCCESSFUL**（44 tasks，16 executed）。
- 签名：`scripts/sign_bt7274.ps1` 对 Gradle 生成的 `app-release-unsigned.apk` 签名 → `work/opt_build/bt7274-5.2.0-phaseB.apk`；`aapt2 dump badging`：`com.bt7274 versionCode 38 versionName 5.2.0`；kyokosama 证书 SHA-256 `9ac4b32d…43899498`。
- 真机安装：`adb install -r` Success；启动 `com.bt7274/.ui.MainActivity` 正常，无 FATAL；TIM 心跳仍显示 `com.tencent.tim` / `com.tencent.tim:MSF` 上报 31 模块 INSTALLED（真实遥测未改动）。

## 真机截图

- `docs/assets/opt-b-home-dark.png`：深色模式首页（Miuix / Monet 开）。首屏同时可见：顶栏、控制中心、紧凑 TIM 卡、三指标、配置/运行两行、运行概览 4 项、快捷操作 4 项、底部五栏 Dock。
- `docs/assets/opt-b-home-light.png`：切到浅色模式（`colorMode=light` 已通过 prefs 验证）后的同一首页；布局与深色一致。
- `docs/assets/opt-f-settings-light.png`：浅色设置页（同次切换后抓取，供 Phase F 对照）。

## 已知/待后续

- 首页底部导航与页面仍按纵向 sibling 布局，未启用 edge-to-edge；`fitsSystemWindows=true` 确保装饰区不遮挡，后续 Phase G 再验证三键/手势两个 insets 场景。
- 底部导航切换无自定义动画（任务只要求轻量，未新增持续动画/弹跳）。
- TIM 进程遥测版本仍可能上报旧模块版本（未强制重启 TIM 做 5.2.0 遥测验证；UI 首页心跳/上报数值来自真实已有诊断数据，未伪造）。
