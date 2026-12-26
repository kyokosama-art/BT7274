# BT7274 UI 2.0 优化 — Phase G 回归与最终交付报告（v5.2.0）

## 1. 基线与改动文件

- 基线：`dist/BT7274-UI2-v5.1.2.zip`（Phase A 逐文件 SHA-256：活动源码与 zip 0 差异）。
- 最终对基线 zip 的差异（仅 4 个已跟踪文件被修改）：
  - `app/build.gradle.kts`：versionCode 37→38，versionName 5.1.2→5.2.0（版本递增，不涉及依赖/混淆/Manifest 变更）。
  - `app/src/main/java/com/bt7274/Telemetry.kt`：仅 `MODULE_VERSION = "5.2.0"`（41 项快照、心跳/事件 JSON 格式未改）。
  - `app/src/main/java/com/bt7274/ui/Changelog.kt`：追加 5.2.0 条目（保留全部历史条目）。
  - `app/src/main/java/com/bt7274/ui/MainActivity.kt`：Phase B–F UI 修改。
- 新增：`app/libs/xposed-api-stub-1.5.jar`（Gradle 编译期 stub，补齐原缺失）、`docs/OPTIMIZATION_AUDIT.md`、`OPTIMIZATION_PHASE_B…F.md`、本报告、`docs/assets/opt-*.png`。
- **未改动（SHA-256 与基线完全一致）**：`Config.kt`、`ConfigProvider.kt`、`HookEntry.kt`、全部 `hooks/*.kt`（含 LinkRouter/防撤回/小程序/链接跳转等）、`ui/data/FeatureRegistry.kt`、`rules/RuleEngine.kt`、`backup/BackupManager.kt`、`diagnostics/DiagnosticsStore.kt`、`update/GitHubUpdater.kt`、`AndroidManifest.xml`、`res/*`、`LICENSE/NOTICE`。`Telemetry.kt` 除版本串外无差异。

## 2. 构建与产物

- 完整 Gradle 构建：`GRADLE_USER_HOME=work/gradle_clean JAVA_HOME=C:\tools\jdk\jdk-17.0.21.1+2 ANDROID_HOME=C:\tools\android-sdk gradle.bat -p work/ui2_stage2/bt7274-ui20 --offline --no-daemon --console=plain clean assembleRelease` → **BUILD SUCCESSFUL in 46s**（45 actionable tasks: 43 executed, 2 up-to-date）。
- `app/build/outputs/apk/release/app-release-unsigned.apk` → `scripts/sign_bt7274.ps1` → `dist/BT7274-v5.2.0.apk`（1,367,424 bytes）。
- `aapt2 dump badging`：`com.bt7274 versionCode 38 versionName 5.2.0`；`apksigner verify`：CN=kyokosama / SHA-256 `9ac4b32d1b4d3dc93d822767d5ed9c5aee9bfc61e1aab49fc92f608043899498`。
- 源码包：`dist/BT7274-UI2-v5.2.0.zip`（8,067,346 bytes，146 文件，排除 app/build 中间产物）。
- 每阶段 Gradle 离线构建均通过并分别产出签名 APK：`work/opt_build/bt7274-5.2.0-phase{B,C,D,E,F}.apk`；最终安装 `dist/BT7274-v5.2.0.apk` → `adb install -r` Success。

## 3. 真机回归（Xiaomi 25102RKBEC / Android 17 / 1200×2608，TIM 4.1.0 (4050)）

- **TIM 重启后遥测（最终）**：`heartbeat proc=com.tencent.tim:video, moduleVersion=5.2.0, TIM 4.1.0 (4050)`；`appliedSnapshot proc=com.tencent.tim:video, version=5.2.0, 41 toggles / 38 on`；事件统计 300 条（上限）· INSTALLED 204 · init 94 · config 2；无 MISS/ERROR。
- **首页最终**：`● 目标已识别`、`4.1.0 (4050) · com.tencent.tim`、`33`、`41`、`已上报`、`配置｜已启用 38 / 41 项 · 仅本地偏好，不代表 Hook 已加载`、`运行｜心跳 com.tencent.tim:video · 已上报 31 个模块 INSTALLED`；无待重启 Banner（快照一致）。TIM 未运行/心跳超时场景实测显示「待检查 · TIM 心跳已超时…」，不显示绿色健康。
- **设置**：Monet 开 → 主色调行不可点、alpha 0.62、文案「自定义色板暂不生效，关闭 Monet 后可选」；关闭 Monet → 行恢复可点、显示「当前：品牌青绿（默认）· 点击选择…」，点击弹出色板对话框；取消后恢复 Monet 开，最终 `monet=true, colorMode=system, themeSeed=0, uiStyle=miuix`。
- **功能/详情**：分类计数 `身份与解锁 · 2 个模块（2 个已启用）`、`消息增强 · 6 个模块（6 个已启用）`；身份伪装详情显示真实 `运行状态：正常（来自 TIM 进程真实上报）INSTALLED · 13 次上报 @ com.tencent.tim`、快照 `com.tencent.tim:video · 模块 5.2.0 · 本模块配置为开启`；高风险开关点击弹出确认（具体风险说明），点「保持关闭」未修改。
- **规则**：`coolapk.com → com.coolapk.market · 第 1 行 · 优先级 1`；点「停用规则」→ 显示已停用/不参与匹配/启用规则；点「启用规则」恢复；最终 prefs `linkOpenRules = coolapk.com=com.coolapk.market`（原格式）。RuleEngine/LinkRouter 未改。
- **配置/兼容性**：prefs 布尔 43 项 = 41 开关 + monet + autoUpdate；true 40 / false 3，false 仍为 `spoofAppId`、`hideQZoneVipTip`、`channelProxyBlock`；linkPkgBili=com.example.piliplus、linkPkgXhs=com.xingin.xhs、linkOpenRules 保留；`lastRunVersionCode=38`。FeatureRegistry/Config 未改，key/默认值/风险/依赖与基线一致。
- **截图**（`docs/assets/`）：`opt-b-home-dark.png`、`opt-b-home-light.png`、`opt-c-features-light.png`、`opt-c-detail-light.png`、`opt-c-risk-confirm.png`、`opt-d-rules-light.png`、`opt-d-rules-disabled-light.png`、`opt-e-diag-light.png`、`opt-e-events-light.png`、`opt-f-settings-light.png`、`opt-f-settings-monet-off-light.png`、`opt-g-home-dark.png`（最终 5.2.0 深色首页）。

## 4. 最终验收对照

- [x] 基于 v5.1.2 原工程修改（差异仅 4 文件 + 构建 stub/docs/assets，未另起空壳）。
- [x] Kotlin + 原生 Android View；未引入 Compose/Flutter/RN/WebView。
- [x] Hook 实现/注册顺序未改（`HookEntry.kt`、全部 `hooks/*.kt` SHA-256 同基线）。
- [x] 配置 key/默认值/SharedPreferences/ConfigProvider/备份 schema 兼容（Config/ConfigProvider/BackupManager/DiagnosticsStore/RuleEngine 未改）。
- [x] 统计以 registry 为准：33 Hook 模块 / 41 布尔配置项（界面显示自真实 FeatureRegistry.size）。
- [x] 首页真实数据，配置状态与运行状态分行/分文案。
- [x] 五页共享 pageTitle/topBar/Token/卡片规范；详情/规则/诊断/设置弹窗已统一高风险/破坏性确认（详情高风险、规则删除、日志清空）。
- [x] Monet、品牌色回退（API<31/关闭 Monet 使用种子）、浅色/深色：真实切换验证；Android 8–11 仅静态代码路径验证（当前真机 Android 17，无法实机覆盖旧版本，已明确记录）。
- [x] Insets：root `fitsSystemWindows=true` + 滚动底部 36dp；手势/三键导航未在本轮分别切换验证（设备当前导航模式单一，记录为限制）。
- [x] 底部图标资源审计无缺失/方块（5.1.2 已删除 24 个 SVG 边界框，`audit_vector_paths.py` BAD=0）；选中态一致；不遮挡内容（首页截图中四快捷操作与底部导航均完整）。
- [x] 完整 Gradle 构建成功；提供源码 zip、签名 APK、分阶段文档/截图、最终报告。
- 已知限制：Gradle 使用隔离 `work/gradle_clean` 缓存（用户级 `~/.gradle` transforms 损坏，非工程问题）；诊断页工具栏的复制/清空确认、备份导入预览、更新检查等未在本轮全部自动点击复测（前三者逻辑未改，仅 Phase E 新增复制/清空代码已编译安装）；群接龙为 5.1.2 既有实现（TIM 收到的 #接龙 文本为纯文本 msgType=2，无 TeamUp/Ark 数据，详见 `RELEASE_5.1.2.md`）；旧版本 Android/Monet 回退与三键导航为静态审计项，真机为 Android 17 + 当前手势导航。

## 5. 交付物

- `dist/BT7274-v5.2.0.apk`（签名可安装）
- `dist/BT7274-UI2-v5.2.0.zip`（完整可构建源码，146 文件）
- `dist/BT7274-UI2-v5.1.2.zip`（基线保留）
- 文档：`docs/OPTIMIZATION_AUDIT.md`、`docs/OPTIMIZATION_PHASE_B.md`…`F.md`、本报告、`RELEASE_5.1.2.md`
- 截图：`docs/assets/opt-*.png`（12 张，深/浅/Monet 覆盖首页、功能、详情、风险确认、规则、诊断、设置）
