# BT7274 UI 2.0 设计规格 — Flagship Evolution 阶段 F

> **文档性质**：阶段 F 设计规格（现状审计 + 目标设计 + 渐进式落地建议），**不是实现完成报告**。文中未标“已实现”的内容均为规划。
>
> **代码基线**：`round3/engineering-excellence` 工作区。文档主要核对时 `FeatureRegistry` 为 34 个 Hook 模块 / 42 个布尔配置项；后续并行新增 `no_seq_hint`/`noSeqHint` 与 `exact_unread_count`/`exactUnreadCount` 后当前为 **37 个 Hook 模块 / 45 个布尔配置项**（`debugLog` 仍是不绑定 Hook 的独立配置项）。正文按 34/42 基线描述，新增项按实际动态计数理解；本文档是并行工作流之一，工作树中的其他阶段改动在编写期间继续进入（见 §0.5）；**行号以函数名/章节定位为准，可能因并行改动有数行偏移**。
>
> **编写边界**：本文件只新增 `docs/design/BT7274_UI2_DESIGN_SPEC.md`；不修改源码、现有文档、测试或构建文件；不提交。本文所有“后续实现”均为待立项建议，不代表本次已改动。
>
> **方向约束**：保留 UI 2.0 方向（Miuix 默认 + Material 外观变体、Monet 动态取色与回退种子、Dark First、五页导航、Kotlin + 原生 Android View、零 Compose/AndroidX）。采用渐进式抽取组件与数据聚合，**不整体重写 `MainActivity`**。
>
> **状态图例**：✅ 当前代码已实现；◐ 部分实现或口径不统一；○ 规划（仅有设计，尚未落地）。
>
> **命名说明**：本文的“阶段 F”是 Flagship Evolution 的阶段项；`docs/OPTIMIZATION_PHASE_F.md` 是 v5.2.0 优化阶段的设置页润色记录，两者不是同一事项。

---

## 0. 基线与证据

### 0.1 本次只读检查的来源

| 来源 | 读取要点 |
|---|---|
| `app/src/main/java/com/bt7274/ui/MainActivity.kt` | 约 5.1k 行；`renderDestination()` 五页路由（0 首页 / 1 功能 / 2 规则 / 3 诊断 / 4 设置）；功能详情与群接龙为隐藏顶栏/Dock 的二级全屏页；全部页面为程序化原生 View 构建 |
| `app/src/main/java/com/bt7274/ui/data/FeatureRegistry.kt` | 7 个 `categoryId`；34 个 Hook 模块；42 个 `ToggleSpec`；独立配置项 `debugLog` 的展示卡 `standaloneEntry`；状态/依赖/搜索辅助函数 |
| `app/src/main/java/com/bt7274/ui/design/ThemeManager.kt` | 着色模式、Monet/种子解析、`UiPalette` 全部语义色的实际计算 |
| `app/src/main/java/com/bt7274/ui/design/UiTokens.kt` | 间距/圆角/尺寸/字号/动效/阴影 token 与 `UiPalette` 字段 |
| `app/src/main/java/com/bt7274/diagnostics/DiagnosticsStore.kt` | 本地遥测存储；事件上限 300、配置变更历史上限 100；心跳/已加载快照/变更记录 |
| `app/src/main/java/com/bt7274/Telemetry.kt`、`ConfigProvider.kt` | TIM 进程内上报 → 本地 `ConfigProvider` 的链路；无诊断上传端 |
| `app/src/main/java/com/bt7274/compat/TimCompatibility.kt`、`compat/TimEnvironmentDetector.kt`、`runtime/HookRuntime.kt` | 纯 Kotlin 的兼容引擎（+ Android 侧环境探测器）与 Hook 生命周期模型（均有单测）。**并行改动已把兼容引擎/探测器接入首页 TIM 目标卡**；HookRuntime 已接入 `Telemetry`，面板已把仅 INSTALLED 标为“已安装（未确认命中）”（详见 §0.2） |
| `docs/engineering/FLAGSHIP_EXECUTION_PLAN.md`、`docs/architecture/HOOK_RUNTIME.md` | Flagship Evolution 的分阶段实施计划与阶段 B 的运行态设计/边界说明 |
| `docs/ui2/*.md`、`docs/UI_DESIGN_SYSTEM.md`、`docs/OPTIMIZATION_*.md` | 历史设计方向与 v5.2.0 优化记录；其中模块/开关计数与部分取值已过期（见 §0.3） |
| `app/build.gradle.kts`、`app/src/main/AndroidManifest.xml` | `versionCode 38` / `versionName 5.2.0`；compileSdk 35 / targetSdk 34 / minSdk 26；`INTERNET`、`REQUEST_INSTALL_PACKAGES`、`QUERY_ALL_PACKAGES` 权限 |

### 0.2 运行证据模型（现状）

- **采集链**：TIM 进程内 `Telemetry` → `ContentResolver.call("content://com.bt7274.config", "report", …)` → `ConfigProvider` → `DiagnosticsStore` 写入模块 App 私有 prefs（`bt7274_diag`）。`DiagnosticsStore` 的注释与实现声明不保存账号、票据、Cookie、设备标识或聊天内容。
- **心跳**：`Telemetry` 每个进程 attach 后上报，之后每 60 秒周期上报；UI 以 `now - hb.ts <= 150_000 ms` 判新鲜（`MainActivity.heartbeatFresh()`，约 L2477-2478）。
- **容量**：`MAX_EVENTS = 300`、`MAX_CHANGES = 100`（`DiagnosticsStore` L20-21）；已加载配置快照 `applied` 来自 `Config.snapshot()`（当前为 **42** 个布尔项）。
- **Hook 生命周期模型**：`runtime/HookRuntime.kt` 定义 `UNINITIALIZED / RESOLVING / INSTALLING / INSTALLED / ACTIVE / DEGRADED / FAILED / DISABLED / UNSUPPORTED`，并约定“INSTALLED 只表示安装流程成功；ACTIVE 必须由显式命中证据推进；MISS/DEGRADED 不能被后续 INSTALLED 洗白；FAILED 不能降级”。`Telemetry.runHook()` 已调用 `markResolving/markInstalling/markInstalled/markFailed`，`reportMiss()` 调用 `markDegraded()`；现已扩展只读 hook 状态白名单支持 ACTIVE/DEGRADED/UNSUPPORTED，`Telemetry.noteHookHit()` 首次命中时上报 ACTIVE，`DisableBigEmojiHook` 已接入该链路；但遥测协议仍没有 hitCount/lastHitAt 字段，其它 Hook 也尚未接入，因此面板大多数模块仍显示 **“已安装（未确认命中）”**，只有 ACTIVE 证据的模块显示“运行中”；多进程历史事件与完整跨进程运行时聚合仍待完善（见 `docs/architecture/HOOK_RUNTIME.md`）。
- **兼容引擎**：`compat/TimCompatibility.kt` 的 `TimCompatibilityEngine` 以包名、`versionName + versionCode` 同时匹配、官方签名 SHA-256、Android SDK ≥ 26 及 `FeatureTarget`（支持版本码/minSdk）判定 `SUPPORTED / PARTIAL / UNSUPPORTED` 与 `SUPPORTED / UNVERIFIED / UNSUPPORTED`（特性级）。`compat/TimEnvironmentDetector.kt` 已提供 Android 侧探测器（API 28+ 用 `GET_SIGNING_CERTIFICATES`，旧 API 用 `GET_SIGNATURES`，失败 fail-closed 返回空值）。**并行改动已把两者接入首页 TIM 目标卡**（`TimEnvironmentDetector.detect(this)` + `TimCompatibilityEngine.evaluate(env)`），状态胶囊改为“目标已验证 / 版本匹配·签名未验证 / TIM 版本未验证 / Android 版本不支持 / 包身份异常 / 环境不支持”，并显示对应原因；**诊断页 `runDiagnosis()` 现已接入同一兼容引擎**，并新增 `ConfigCompatibility` 的配置依赖检查（缺失父依赖为 WARN）；模块级 `FeatureTarget` 尚未逐 Hook 接入。
- **隐私默认值**：诊断数据只写本机私有 prefs；`复制诊断报告` 只把聚合文本写入剪贴板；仓库内没有诊断上传代码。`INTERNET` 权限用于 GitHub Releases 更新（设置/首页更新条）。
- **已加载快照的边界**：`pendingToggleDiffs()` 只遍历 `applied.toggles` 里存在的 key（`applied.toggles[t.key] ?: continue`）。旧版本快照缺少新增 key 时，该 key 不会被判为待重启，也不会触发首页 PendingBanner（诊断页心跳检查中的模块版本比对可能另行 WARN）。

### 0.3 文档口径漂移（必须按代码纠正）

| 位置 | 旧口径 | 当前工作区事实 | 处理 |
|---|---|---|---|
| `docs/ui2/README.md`、`02-feature-registry.md`、`feature-catalog.generated.md` | 33 个 Hook / 41 个开关（v4.1.1 时代） | **34 / 42**（新增 `disable_big_emoji`；`debugLog` 独立） | 视为历史 Phase 0 草案；界面计数已动态取 registry；同步旧文档另立任务 |
| `docs/ui2/02-feature-registry.md` 的数据模型 | 提出 `description` / `keywords` / `sideEffects` 等字段 | 当前 `ToggleSpec` 只有 key/title/summary/risk/warning/defaultOn/categoryId/moduleId/dependsOn/applyMode | 搜索别名、冲突、兼容性描述属于**后续模型扩展**（§2） |
| `docs/UI_DESIGN_SYSTEM.md` §4.1 / §4.3 的参考色 | fallback seed `#4B9B91`；深色 `#101113`、浅色 `#F5F5F7` | `ThemeManager` 实际背景 `#0D0F10`（深）/ `#F5F6F5`（浅）；`seed=0` 且非 Monet 时 primary 为 `#8BCBC1`（深）/ `#397F76`（浅） | 以 §6.3 代码实际值为唯一基准 |
| `docs/OPTIMIZATION_FINAL_REPORT.md` | v5.2.0 真机回归、33/41 | 当前工作树 34/42，且 DisableBigEmoji 改动未提交 | 历史真机结果不等于当前构建已验证；本阶段未做任何构建或真机测试 |
| `DiagnosticsStore.kt` L33 注释 | “已生效配置快照（41 项布尔值）” | `Config.snapshot()` 实际 42 项 | 仅注释过期；行为按 map 动态读取 |
| `FeatureRegistry.kt` L10 注释 | 提到 `FeatureRegistrySanity` 校验 34/42 | 后续并行新增 `FeatureRegistrySanityTest` 6 项，现校验 37/45 结构、引用、依赖与默认关闭集合 | 已补基础契约测试；备份/导入/预设 UI 集成仍无自动化覆盖 |

### 0.4 并行工作流的时点说明

本文档编写期间，同一工作树还有其他阶段的任务在并行推进（`git status` 观察到的未提交/未跟踪项）：阶段 B 的 HookRuntime 接入与 UI 文案修正、阶段 E 的 `TimCompatibilityEngine` / `TimEnvironmentDetector`、阶段 G 的 Updater 安全、`docs/architecture/*` 与 `docs/engineering/*`。它们**属于其他工作流，不是本文档的改动**；本文档只新增本文件。最终核对时，并行改动已把兼容引擎/探测器接入首页 TIM 目标卡（`buildHomeTargetCard()`）和诊断页 `runDiagnosis()`（含配置依赖检查）；`MainActivity.kt` 的行号因此已有偏移，请以函数名定位。凡本文与最新工作区冲突之处，以“函数名 + 最新代码”复核为准。`docs/engineering/FLAGSHIP_EXECUTION_PLAN.md` 的阶段 F 仍把“首页/诊断/个性化增量改进与回归”列为未完成项，因此本文 §1–§4 的目标设计仍应视为规划。

### 0.5 当前不可达的存量代码（清理候选，非本次修改）

`buildRulesDestination()` / `buildLogsDestination()` / `buildSettingsDestination()`（L342-370）、`buildHeroCard()` / `buildMaterialHero()` / `buildMiuixHero()`（L4144-4241）、`buildStylePicker()`（L4016-4033）、`buildDock()` / `buildMiuixDock()` / `buildMaterialDock()`（L4847 起）没有被 `renderDestination()` 或当前页面调用（grep 仅定义处出现）。当前可见壳是 `buildTopBar()` + 五页 + `buildBottomNavigation()`。建议另立清理任务，避免把它们误认为现行视觉规范。

---

## 1. F1 首页仪表盘

### 1.1 当前已实现（按 `buildHomePage()` L419-434 的渲染顺序）

| 顺序 | 区块 | 当前内容/来源 | 状态 |
|---|---|---|---|
| 1 | 页面标题 | `pageTitle("控制中心", "TIM 识别 · Hook 运行状态 · 常用功能")` | ✅ |
| 2 | TIM 目标卡 | `buildHomeTargetCard()`（并行改动后）：`TimEnvironmentDetector.detect()` + `TimCompatibilityEngine.evaluate()`；TIM 版本名(版本码) · `com.tencent.tim`；状态胶囊“TIM 未安装 / 目标已验证 / 版本匹配·签名未验证 / TIM 版本未验证 / Android 版本不支持 / 包身份异常 / 环境不支持”；未达 SUPPORTED 时显示对应原因（签名未核验、仅 4.1.0/4050 已验证、最低 API 26 等） | ✅ 首页与诊断页均已接引擎（模块级未接，见 §3） |
| 3 | 指标与状态 | `buildHomeMetrics()`：三格 `34`（Hook 模块）/ `42`（配置项目）/ `待检查／已连接／已上报／有异常`（Hook 运行状态）；其下“配置｜已启用 N / 42 项 · 仅本地偏好，不代表 Hook 已加载”“运行｜心跳探测结果与模块上报数” | ◐ |
| 4 | 待重启横幅 | 仅当 `pendingToggleDiffs()` 非空；显示差异数、前 3 项与“查看变更记录 →” | ✅ |
| 5 | 运行概览 | 固定 4 个模块：`anti_recall`、`link_jump`、`feature_unlock`、`troop_titles`；右侧为**配置状态**（`FeatureRegistry.moduleState`），点击进详情 | ✅（是配置状态，不是运行状态） |
| 6 | 快捷操作 | 管理功能 / 链接规则 / 群接龙 / 运行诊断 | ✅ |
| 7 | 最近动态 | `snapshot.events` 按时间倒序取 3 条，含 init / hook / config 全部种类；空态文案“暂无运行事件”并提示检查作用域 | ◐（非异常专项） |
| 8 | 更新小条 | `lastUpdateStatusText` + `v${appVersionName()}`，点击进设置 | ✅ |

### 1.2 目标信息 vs 当前实现（逐项核对）

| F1 要求 | 目标定义 | 当前实现（证据） | 状态 |
|---|---|---|---|
| BT7274 版本 | 在仪表盘信息区内可见 `versionName`（建议同时给 `versionCode`） | 仅全局顶栏右上角 `v$ver`（`buildTopBar()` L4080-4142）、首页更新小条的 `v${appVersionName()}`（L710-743）、设置→关于；首页状态区没有 | ◐ |
| TIM 版本 | 安装状态、`versionName`、`versionCode`、包名、兼容/未验证/不支持结论 | `buildHomeTargetCard()`：`TimEnvironmentDetector.detect()` → `TimCompatibilityEngine.evaluate()`；`SUPPORTED` 显示“目标已验证”，`PARTIAL` 显示“版本匹配·签名未验证”，`UNSUPPORTED` 按 reason 显示版本未验证/Android 不支持/包身份异常/环境不支持；`runDiagnosis()` 使用同一引擎输出 PASS/WARN | ✅ 首页与诊断页均已接引擎（模块级未接，见 §3.2） |
| Android 版本 | `Build.VERSION.RELEASE` + `SDK_INT`（用于兼容性展示） | `MainActivity` 无任何 Android 版本文案展示；`SDK_INT` 只在 Monet/安装等分支里使用 | ○ |
| 模块运行状态 | 以 TIM 进程真实上报判定“待检查 / 已上报 / 有异常”等 | 指标第三格 + 两行状态说明（L494-550）：`heartbeatFresh` 判定新鲜；无心跳/超时→待检查；有 MISS/ERROR→有异常；有 INSTALLED→已上报；否则已连接 | ◐（见 1.3 口径问题） |
| 启用数量 | 本地偏好开启数，并区分“依赖满足后真正生效”的数量 | “已启用 N / 42 项”＝`enabledPreferenceCount()`（裸偏好，L699-700）；`effectiveEnabledCount()`（L702-703）已存在但**UI 未使用**；附有“仅本地偏好”声明 | ◐ |
| Hook 健康 | 按模块输出 已安装（未确认命中）/ MISS / 异常 / 待检查 / 已关闭 / 已跳过 的汇总 | 首页 `badModules`＝300 条事件缓冲中**出现过** MISS/ERROR 的模块去重（不是最新状态）；完整分类只在诊断页 `buildHookHealthCard()`（约 L3640-3696）；详情页有 `moduleHealth()`（阶段 B 已把仅 INSTALLED 标为“已安装（未确认命中）”） | ◐ |
| 最近异常 | 最近的 ERROR/MISS 条目（模块、进程、时间、截断消息） | “最近动态”取最近 3 条**全部事件**（含 init/心跳/config），没有异常专用区，也没有“最近无异常”语义 | ◐ |
| 兼容性 | TIM/Android/模块版本/签名等兼容结论 | 首页 TIM 目标卡与诊断页均已接 `TimCompatibilityEngine`（包身份/版本/签名/Android SDK；见上）；首页指标新增“环境”行展示 BT7274/Android release/API/TIM，新增“兼容”行展示引擎结论；仍不比较已加载模块版本与安装版、无模块级兼容结论 | ◐ |
| 待重启 | 当前 prefs 与 TIM 已加载快照的差异 | `pendingToggleDiffs()` + `buildPendingBanner()`（L2529-2590）；无快照时静默不显示；旧快照缺 key 时漏报（§0.2） | ✅（有边界缺口） |
| 最近动态/更新 | 事件回放 + 更新状态 | L650-743 | ✅ |

### 1.3 当前运行态口径的问题（设计需先统一）

1. **“有异常”是历史集合，不是最新状态**：`badModules` 只要在 300 条缓冲里出现过一次 MISS/ERROR 就计入；某模块旧 ERROR 后重新 INSTALLED 仍会显示“有异常”。详情/诊断的 `moduleHealth()` 也不是按时间取最新：它分别 `lastOrNull { status == "ERROR" }`、`lastOrNull { status == "MISS" }`、`lastOrNull { status == "INSTALLED" }`，再按 `ERROR > MISS > INSTALLED > SKIPPED` 的固定优先级返回（约 L3602-3634）。因此“上次 ERROR、后来 INSTALLED”仍显示异常；“上次 INSTALLED、后来 SKIPPED”仍会命中 `installed != null` 分支，显示“已安装（未确认命中）”。
2. **首页与详情/诊断可能给出不同结论**：首页按事件集合去重，详情/诊断按固定优先级聚合；应抽成一个共享聚合器，首页与诊断页只消费同一结果。
3. **配置开启数不等于生效数**：裸偏好里父开关关闭时子开关仍可能为 true；`enabledPreferenceCount` 会把它们算进“已启用”。应同时展示“本地偏好开启 X / 42”与“依赖满足后生效 Y”。
4. **INSTALLED ≠ 命中**：`INSTALLED` 仅代表安装流程返回成功；`HookRuntimeRegistry` 的 ACTIVE/hitCount 目前没有生产调用点，首页/诊断页不得用“命中”“实际生效”等文案描述 INSTALLED。
5. **旧快照缺 key 的漏报**：见 §0.2 最后一条；新增开关后旧 TIM 进程快照不会进入 PendingBanner。

### 1.4 F1 目标设计（规划，非现状）

**布局建议（保留紧凑 Control Center，不新增大彩色 Hero）：**

1. **环境状态卡**（由现有 TIM 目标卡扩展）：BT7274 `versionName (versionCode)`；TIM `versionName (versionCode)` + 包名 + 安装/版本匹配状态；Android `release · API n`。BT7274 版本从顶栏“顺带看到”提升为仪表盘可扫读字段，但顶栏不重复放第二份。
2. **三格指标**（沿用 `metricCard`）：`本地偏好开启 X / 42`（副行给“依赖满足后生效 Y”）、`Hook 健康`（已安装（未确认命中） n · 异常/MISS n · 待检查 n；无上报显示“待检查”，不得显示 0 正常/0 异常冒充健康）、`Hook 模块 34`。若空间不足，模块总数可收进状态卡。
3. **优先提醒区**（最多一条主横幅 + 一条次级提示）：待重启（沿用现有 PendingBanner）优先；其次显示 Hook 异常/MISS 汇总；再次显示兼容性警示（未验证签名/非已验证版本）。三者都必须是真实证据，未知不升级为警告。
4. **快捷操作**：保留现有 4 项。
5. **运行概览**：保留固定 4 模块，但明确标为“配置状态”；或在卡片标题写明“配置”，避免与运行健康混淆。
6. **最近异常**：新增（规划）：最近 3 条 ERROR/MISS（模块标题 · 进程 · 时间 · 消息摘要 ≤ 80 字），空态“最近未收到异常上报”；点击进入诊断并带 MISS/ERROR 过滤。
7. **最近动态 / 更新条**：保留。

**数据契约建议（规划）：**

- `HookHealthSummary`：按 `moduleId` 聚合出 `已安装（未确认命中）/ MISS / 异常 / 待检查 / 已关闭 / 已跳过` 的计数与每模块最新证据。短期规则：在保留的事件中按 `ts` 取每个模块的**最新一条 hook 事件**，不用“曾出现过”或固定优先级；长期规则：TIM 在事件/`applied` 中带进程启动时间或 generation，UI 只统计当前进程这一代的事件（需要遥测协议变更，另立任务）。
- `EffectiveEnableSummary`：`enabledPreferenceCount` 与 `effectiveEnabledCount` 并列；模块级继续使用 `FeatureRegistry.moduleState()`（父项关闭时子项不计生效）。
- `CompatibilitySummary`：优先复用 `TimCompatibilityEngine.evaluate(env)`：包名、`versionName + versionCode` 同时匹配、签名 SHA-256、Android SDK ≥ 26 才是 `SUPPORTED`；版本碰巧相同但签名不是已核验证书只能是 `PARTIAL`；其它版本 `UNSUPPORTED`。**“版本匹配（当前首页口径）”与“已验证兼容（引擎口径）”是两个字段，不可互相替代。** 签名摘要的读取需平台 `PackageManager`（API 28+ 的 `SigningInfo`，旧 API 回退），这是后续实现点。
- `RecentAnomalies`：只取 ERROR/MISS，按时间倒序，不把 config/心跳/初始化混入。

**当前首页缺失清单**：Android 版本、BT7274 版本面板内展示、生效数、异常专项区、签名/Android/模块加载版本兼容信息、统一健康口径、旧快照缺 key 检测。

**后续验收标准（F1）**：
- 仪表盘上的 BT7274/TIM/Android 三个版本均为真实读取；首页兼容结论与诊断页使用同一 `TimCompatibilityEngine` 口径（当前首页与诊断页均已接），并明确区分“版本匹配”“签名未验证”“已验证兼容”；
- 首页与诊断页对同一 `HookHealthSummary` 展示一致；无心跳/无事件时为“待检查”，不得给出标绿的健康结论；
- 配置区同时给出“偏好开启 X/42”与“生效 Y”；依赖被父项阻断时 Y < X；
- 新增开关且旧快照缺 key 时，首页出现“需要重启 TIM 以加载新配置”类提示（或至少诊断页给出 WARN，不能静默）；
- 上述均为实现后验收，本次未改代码。

---

## 2. F2 功能中心分类与发现

### 2.1 当前已实现：7 个 `categoryId`

来源：`FeatureRegistry.categories`（L53-61）。下表的模块/开关数由当前工作区源码统计（不含独立的 `debug_log` 展示卡）。

| categoryId | 标题 | Hook 模块数 | 配置项数 | 摘要 |
|---|---|---:|---:|---|
| `identity` | 身份与解锁 | 2 | 6 | QUA、AppID、小程序 SDK 与本地灰度解锁 |
| `message` | 消息增强 | 7 | 10 | 防撤回、左滑回复、闪照、输入框、禁言时间、大号 Emoji 等 |
| `card_link` | 卡片与链接 | 6 | 6 | Ark、WebView UA、卡片兜底、小程序转链接、链接路由 |
| `ui_clean` | 界面净化 | 10 | 10 | 入口、广告、横幅、未读数、透明背景、关系标识 |
| `group` | 群组增强 | 3 | 3 | 入群时间、@ 排序、群头衔/成员等级 |
| `send_share` | 发送与分享 | 3 | 3 | 原图、选图限制、转发限制 |
| `system` | 系统与隐私 | 3 | 4 | 升级弹窗、崩溃上报、环境检测、调试日志 |

**合计：34 个 Hook 模块 / 42 个配置项。** 另：`standaloneEntry`（id `debug_log`，标题“调试日志”，`moduleId = null`）不计入 34 个 Hook，但在“全部”和“系统与隐私”分类下会作为独立配置卡片出现在列表里（`searchModules()` L721-733），因此未筛选时列表行数为 35。页头文案“34 个 Hook 模块 · 42 个配置项”与列表行数不同是当前设计，不是漏显示。

**当前能力逐项对照（F2 要求）：**

| 能力 | 现状 | 证据 | 状态/缺口 |
|---|---|---|---|
| 搜索 | 匹配模块 `title/summary/hookClass/id`，以及子开关的 `key/title/summary`；输入即重建列表，显示“找到 N 个匹配模块”；空结果有清除筛选按钮 | `FeatureRegistry.searchModules()` L721-733；`buildFeatureSearch()` L758-800；`populateFeatureList()` L847-884 | ◐ 基本可用；无关键词别名、无防抖（每次按键重建）、无高亮、无结果内筛选 |
| 分类浏览 | “全部” + 7 个分类横向 chips；分组标题显示“分类 · N 个模块（M 个已启用）”；M 统计 `moduleState != DISABLED` | `buildCategoryChips()` L802-831；`featureCategoryHeader()` L833-845；`moduleState()` L708-718 | ✅ 分类为单一互斥选择，无组合筛选 |
| 风险展示 | 模块风险取子开关最高级（HIGH > MEDIUM > LOW）；列表/详情对非 LOW 显示“高风险/中风险”文字胶囊；详情有“风险与兼容性”卡；开启带警告或 HIGH 的开关需二次确认；关闭有子项的总开关需确认 | `moduleRiskLevel()` L314-319；`buildModuleRow()` L914-990；`buildRiskCard()` L1263-1292；`showRiskConfirm()` L1237-1256；`onToggleRequested()` L1209-1235 | ✅ 展示与确认；无风险筛选、无按项冲突 |
| 兼容性 | 详情“风险与兼容性”卡只列有风险的开关（风险等级+摘要）；机制卡列出作用进程与 Hook 类；不显示 TIM/Android/签名兼容结论 | `buildRiskCard()`（仅 `warning = true` 或 `risk != LOW` 的开关）；`buildMechanismCard()` L1294-1330 | ◐ “兼容性”名不副实，未接 `TimCompatibilityEngine` |
| 详情 | 标题/分类/Hook 类；配置状态与摘要；子开关（key、当前值、默认值、风险提示、依赖提示）；风险卡；工作机制（机制、Hook 类、作用进程、日志标签）；生效方式；运行状态（TIM 真实上报）+ 快照；入口到运行诊断 | `buildModuleDetailPage()` L1032-1125；`buildDetailToggleRow()` L1127-1207；`buildMechanismCard()`；`buildApplyModeCard()` L1332-1375；`buildRuntimeStatusCard()` L1377-1433 | ✅ 信息完整；无逐项冲突/兼容矩阵、无每项最近事件 |
| 冲突提醒 | 仅依赖提醒：父项关闭时子开关禁用并显示“依赖「X」已关闭…已保存的值会保留”；关闭父项时弹窗列出将停用的子项。`FeatureRegistry` 无 `conflictsWith` / `compatibleWith` 数据 | `blockingParent()` L693-697；`childrenByParent` L674；`buildDetailToggleRow()` L1192-1199；`onToggleRequested()` L1219-1231 | ◐ 仅父子依赖；通用冲突数据与提醒为 ○ |
| 状态查看 | 列表：单开关（非规则驱动、无 warning）行尾直接 Switch，其余显示状态文字+chevron 进详情；多开关/规则驱动/带警告项进详情；详情同时给配置状态与运行健康 | `buildModuleRow()` L963-989；`buildRuntimeStatusCard()`；`moduleHealth()` L3603-3635 | ✅ 存在；状态词与首页口径需统一（§1.3） |

**当前 `FeatureRegistry` 的辅助函数**（供后续复用）：`isEffectivelyEnabled()` L687-691、`blockingParent()` L693-697、`childrenByParent` L674、`moduleState()` L708-718、`searchModules()` L721-733、`modulesWithRisk()` L735（未被 UI 使用）。当前数据类字段见 L23-51，**没有** `keywords`、`conflictsWith`、`sideEffects`、`description`、逐项兼容性字段。

### 2.2 目标分类（8 类）——规划，尚未落地

> ⚠️ 本节是新分类**设计提案**。当前代码仍然只有上述 7 个 `categoryId`；新增分类、改名、迁移归属都必须经过后续代码变更、评审与测试，**不能声称已实现**。

| 目标分类 | 建议 id（待评审） | 归属候选（基于现有 34 模块的提案，非既成事实） | 备注 |
|---|---|---|---|
| 消息增强 | `message`（沿用） | 防撤回（1 模块）、左滑回复、闪照、禁用左滑震动、禁言时间（5 模块）+ 发送与分享 3 模块（自动原图、选图上限、转发 9 人上限） | 8 模块 |
| 群聊增强 | `group`（沿用 id，标题改“群聊增强”） | 入群时间、@ 排序、群头衔/成员等级 | 3 模块 |
| 好友增强 | `friend`（新增） | `off_relationship`（陌生人资料卡关系标识）；`profile_selectable` 是否迁入待评审 | 仅 1 个候选，属“稀疏分类”，未来新增功能前可能显得空 |
| 表情增强 | `emoji`（新增） | `disable_big_emoji` | 1 模块 |
| 输入增强 | `input`（新增） | `chat_input_hint` | 1 模块 |
| 界面增强 | `interface`（新增，或沿用 `ui_clean` 并改名） | 原 `ui_clean` 除 `off_relationship` 外 9 模块 + 原 `card_link` 6 模块（Ark/UA/卡片兜底/小程序转链接/链接路由） | 15 模块，容量最大；`link_jump` 是否改归系统增强待评审 |
| 系统增强 | `system`（沿用） | 原 `identity` 2 模块（身份伪装、小程序解锁）+ 屏蔽升级弹窗、禁用崩溃日志上报 + 独立配置项 `debug_log`（不计 Hook） | 4 个 Hook 模块 + 1 个独立配置卡 |
| 实验性功能 | `experimental`（新增） | `channel_proxy`（环境检测上报拦截，当前 registry 摘要即标注“实验性”，HIGH 风险默认关闭） | 1 模块；实验性标签不能替代风险确认 |

按上表候选归属合计：8+3+1+1+1+15+4+1 = **34 个 Hook 模块**（`debug_log` 另计）。该归属只用于说明可行划分，最终成员需产品/工程评审。

**迁移约束与风险（后续实现时必须处理）：**

1. **不要改任何开关 key、默认值、Hook 类名、`dependsOn`、风险等级。** 分类只是分组元数据；`Config.kt` 与 42 个 key 的兼容性是硬约束。
2. **`极简` 预设依赖现有 categoryId**：`presetOnKeys("minimal")` 以 `categoryId in listOf("message","ui_clean")` 计算（`MainActivity` L1962-1968）。一旦把 `disable_big_emoji`、`chat_input_hint`、`off_relationship` 等迁出，极简预设成员会变化。迁移前必须把预设改为显式 key 列表（或新分类下的显式规则），并验证结果不变，否则是行为回归。
3. **文档与目录过期**：`docs/ui2/feature-catalog.generated.md`、`feature-registry.draft.json` 仍是 33/41 口径；任何分类变更都需另立任务重新生成/校对，不能只改代码。
4. **空分类与稀疏分类**：当前空分类文案是“这个分类暂无功能”；若新分类暂无模块，应隐藏 chip 还是显示“规划中/即将支持”需评审。建议：无模块不显示 chip，避免死路；稀疏分类（好友/表情/输入）保留但不在默认首屏强推。
5. **单数据源**：首页概览、功能中心、详情、预设、备份、诊断读取同一 `FeatureRegistry`；分类映射也必须只有一处定义，避免 UI 层硬编码第二套分组。
6. **行数/计数文案**：分类标题的“(M 个已启用)”是当前过滤结果内的非 DISABLED 模块数，含 PARTIAL/CONFIGURED；新的状态筛选上线后必须明确计数口径，防止“筛选后计数”被误读为全书总数。

### 2.3 搜索、筛选、风险、兼容性、详情、冲突、状态查看——目标交互（规划）

- **搜索**：保留当前 5 类匹配字段；新增 `searchKeywords`（别名/同义词，如“撤回/recall”“大号表情”）与分类/风险/状态筛选的组合；输入 150–300 ms 防抖（不再是每键全量重建）；搜索态列表平铺不分组、显示“找到 N 个模块”、一键清除；中文输入法组合期间不破坏输入焦点（当前只刷新列表容器，需保持）。
- **筛选**：在分类 chips 之外增加可折叠的筛选条：风险（含 HIGH / 含 MEDIUM）、配置状态（已启用/未启用/部分启用）、运行状态（已安装（未确认命中）/异常/MISS/待检查/已关闭/已跳过）、兼容性（已验证/未验证/不支持）。筛选条件可叠加，显示“已选 N 项筛选”与“清除全部”；空结果按“搜索无匹配 / 筛选无结果 / 分类本身为空”区分文案。
- **风险**：沿用三级 `Risk` 与文字胶囊；列表行必须同时有文字（已有），不能只靠颜色；HIGH 每一次从关到开都要确认（已有），预设永不自动开启 HIGH（已有）；增加“含 HIGH 的模块”快捷筛选；**不得**用“稳定/推荐”等含糊词弱化 HIGH 文案。
- **兼容性**：在功能中心与详情展示每模块兼容结论（来源：`FeatureRegistry` 的逐模块声明 + `TimCompatibilityEngine` 的环境判定 + 已加载模块版本）。状态至少四种：`已验证 / 未验证（如签名不匹配）/ 不支持（版本或 Android 过低）/ 未知（无数据）`；未知不得显示为通过。当前引擎是全局 TIM 环境判定，`FeatureTarget` 可按模块声明支持版本码与 minSdk（模型已在 `compat/TimCompatibility.kt`，需要接入数据与 UI）。
- **详情**：保留现有信息架构，并增减以下位：
  - 顶部双状态行：`配置状态` 与 `运行健康`（已有，需统一状态词）；
  - 开关与子功能（已有）；
  - 风险（已有）；**冲突**（新增，见下）；**兼容性**（新增结论与原因）；
  - 机制（已有，可折叠长文）；生效方式（已有；逻辑上所有布尔开关均为 TIM 重启生效，`link_jump` 规则实时读取，UI 不应让用户误以为可热切）；
  - 运行证据（已有 + 增加最近一次 ERROR/MISS 的时间、进程、截断消息，不夸大“命中”）；
  - 规则驱动模块提供“打开规则中心”。
- **冲突提醒（规划数据模型）**：在 `ModuleSpec`/`ToggleSpec` 上扩展（不改现有字段）如 `conflictsWith: List<String>`、`requires: List<String>`（已有 `dependsOn` 可视为 requires 的开关级实现）。触发场景：
  1. 某开关与另一开关互斥/互相降效：详情内联“会与 X 冲突/叠加失效”，开启前确认，不静默关闭对方；
  2. 子项已开启但父项关闭：显示“依赖未满足，当前不生效（值已保留）”（已有子项禁用与提示，需在首页/诊断汇总计数）；
  3. 规则驱动模块与布尔开关无依赖，不纳入快照比较（已有逻辑）。
  所有冲突条目必须给出可执行解释（影响什么、如何恢复），并进入 F3 的“配置异常”。
- **状态查看**：列表只显示**配置状态**（已启用/部分启用/已关闭/已配置/未配置）；运行健康只在详情与诊断（已有）与后续首页摘要中出现。新增“运行状态”筛选后，点击可跳到诊断对应的过滤视图；不得把配置状态词汇（已启用）与运行健康词汇（已安装（未确认命中）/MISS/异常/待检查）混用。

### 2.4 后续验收标准（F2）

- 8 分类若落地，chips、分组标题、`searchModules` 计数、首页/详情导航和预设结果全部一致；`FeatureRegistry` 仍是唯一分组来源；
- 34 个 Hook 模块与 42 个配置项在“全部”中可被发现（含独立 `debug_log` 卡片），搜索 `key`、中文标题、别名均可命中；
- 风险筛选与 HIGH 二次确认、父项关闭确认、子项依赖提示行为不回退；预设不自动开启 HIGH；
- 冲突/兼容性只有在数据真实存在时才显示，未知/未接线一律显示“未知/待检查”；
- 现有 `linkPkgBili`、`linkPkgXhs`、`linkOpenRules` 三个规则 key 的存储格式与即时生效语义不变。

---

## 3. F3 诊断中心

### 3.1 当前已实现（`buildDiagnosticsPage()` L3223-3251）

诊断页（底部导航“日志”页，标题“运行诊断”）自上而下：

1. **摘要卡**（`buildDiagSummaryCard()` L3354-3458）：TIM 心跳胶囊（未收到/超时/已收到）；最近心跳时间、进程、PID、模块版本、TIM 版本名/版本码；Hook 上报计数（INSTALLED 去重模块数 / MISS+ERROR 去重模块数 / 事件总数）；配置生效状态（无快照 / 全部一致 / 待重启 N 项）；“一键诊断”“刷新”按钮。
2. **最近一次诊断**：仅当本 Activity 内存中的 `diagnosisChecks != null` 时显示（`buildDiagnosisResultCard()` L3536-3599）：总体 PASS/WARN/FAIL/INCONCLUSIVE + 分项计数 + 每项标题/状态/详情。
3. **Hook 健康度**（`buildHookHealthCard()` 约 L3640-3696）：汇总行“已安装（未确认命中） / MISS / 异常 / 待检查 / 已关闭 / 已跳过”；逐模块行（34 个）显示最新健康摘要与标签，点击弹窗（`showModuleHealthDialog()` 约 L3698-3724）显示该模块配置状态、运行健康、心跳、最近最多 10 条上报、Hook 类与作用进程。
4. **事件日志**：工具栏“复制诊断报告 / 清空日志”（清空有确认，`confirmClearDiagnosticEvents()` L3290-3304）；搜索框（模块、进程、等级或内容，48dp 高）；筛选 chips（全部/初始化/成功/跳过/MISS/异常/配置变更）；事件列表最多显示 100 条（`buildEventList()` L3754-3859），点击查看详情弹窗。配置变更来自独立 `changes_json`（最近 100 条），不与 300 条事件缓冲互相挤占。

**一键诊断的 6 项检查（`runDiagnosis()` L3460-3513）**：

| # | 检查项 | 逻辑 | 当前局限 |
|---:|---|---|---|
| 1 | TIM 安装与版本 | 未安装 FAIL；版本码 4050 或版本名 4.1.0 / 4.1.0.* 为 PASS；否则 WARN | 未校验签名；与兼容引擎的严格口径不一致 |
| 2 | 模块版本与注册表 | 打印当前版本、34 模块 / 42 配置项、TIM 上报的模块版本；**固定返回 PASS** | 不实际校验注册表完整性；不判断版本不一致（由心跳项兜底） |
| 3 | TIM 进程心跳 | 无心跳 INCONCLUSIVE；超 150 秒 WARN；模块版本与当前安装版不一致 WARN；否则 PASS（60 秒周期、150 秒内视为在线） | 作用域无法直接读取，只能靠心跳推断（设计上应保持这一诚实提示） |
| 4 | Hook 健康度 | 无报告→INCONCLUSIVE/WARN；有 MISS/ERROR→WARN 并列出模块；否则 PASS | 聚合非“最新证据优先”（§1.3） |
| 5 | 规则校验 | 应用规则包名格式 + 自定义规则非法行数；有问题 WARN | 不校验规则冲突/重复语义；不验证目标应用一定可深链 |
| 6 | 配置生效 | 无快照 INCONCLUSIVE；`pendingToggleDiffs` 为空 PASS；否则 WARN 并列差异 | 旧快照缺 key 会漏报（§0.2） |

**状态常量**：`PASS / WARN / FAIL / INCONCLUSIVE`；UI 映射：通过（success）/ 警告（warn）/ 失败（error）/ 待检查（textSub）（`diagStatusLabel/Color/Icon` L3515-3534）。**“最近一次诊断”只存在 Activity 字段里**，旋转屏幕、切换主题触发 `recreate()`、进程重建或切换页面后的重建都会清空；只有点“清空日志”会显式置空。无时间戳、无历史记录。

**复制诊断报告（`copyDiagnosticReport()` L3306-3343）**：写入系统剪贴板的纯文本，字段包括模块版本（应用版本 + `Telemetry.MODULE_VERSION`）、TIM 安装/版本、心跳状态/进程/模块版本/时间、已加载快照时间/进程/模块版本/开启数、待重启项数与前 6 项标题、事件/配置变更历史计数、Hook 各状态计数、初始化条数、最近一次诊断结果与各检查项；明确说明“不含群号、账号、私聊内容或原始事件消息”。它**不是文件导出**，没有分享面板、没有 JSON/文件、没有导出前预览；也没有任何上传调用。

### 3.2 目标诊断能力（8 项，现状见下）

| 目标能力 | 目标定义 | 当前实现/证据 | 状态 |
|---|---|---|---|
| 安装 | BT7274 安装版本/versionCode；TIM 安装/版本；模块是否被 LSPosed 加载（不能直接读作用域时用心跳推断并明确写“推断”）；LSPosed 版本若无法读取则显示“未知” | 诊断页已展示 BT7274 版本、TIM 版本、心跳/上报；无 LSPosed 版本、无“作用域未验证”的独立行 | ◐ |
| 实际命中 | 区分“安装流程成功（INSTALLED）”“已注册但不是实际命中”“ACTIVE（有命中证据，hitCount/lastHitAt）” | 无命中数据：`HookRuntimeRegistry.recordHit()` 无生产调用，遥测无命中字段；阶段 B 已把仅 INSTALLED 的显示修正为“已安装（未确认命中）”，不再称“正常”，但面板仍看不到 ACTIVE/hitCount | ○ |
| 异常 | 按模块汇总最近 ERROR/MISS：时间、进程、Hook 标签、截断消息；保留计数，不清洗旧错误 | 事件日志 + `moduleHealth()` + 健康度弹窗已有；但聚合非最新优先、没有按模块去重后的异常清单/时间线 | ◐ |
| 兼容报告 | 包名 + `versionName` 与 `versionCode` + 官方签名 + Android SDK；模块级 minSdk/支持版本码；输出 SUPPORTED/PARTIAL/UNSUPPORTED/UNKNOWN 及原因 | 引擎/探测器已实现并有单测；**首页 TIM 目标卡与诊断页 `runDiagnosis()` 已接入**；诊断页另增加配置依赖检查；模块级 `FeatureTarget` 未接 | ◐（首页/诊断已接；模块级未接） |
| 配置异常 | 无快照、待重启差异、旧快照缺 key、模块版本不一致、规则非法/重复、父项关闭但子项保存为开 | 已有待重启差异与规则非法行检查；无“快照缺 key”“父项-子项影响数”“规则重复”的独立检测 | ◐ |
| 运行环境 | Android release/API、模块版本、已加载模块版本、TIM 版本、观察到的心跳进程/应用进程、ABI 可选、LSPosed 版本（可读则显示，否则未知） | 仅有心跳里的进程/PID/模块版本/TIM 版本；无 Android 版本、无 ABI、无 LSPosed 版本 | ◐ |
| 最近诊断 | 带时间戳的最近 N 次（建议 5 次）诊断结果，重启后仍在；可一键重跑；清除策略明确 | 仅 Activity 内存中的单次结果；无时间戳、无持久化；重建即丢 | ◐（仅有即时结果） |
| 脱敏导出 | 导出前预览；字段白名单；默认不含账号/群号/聊天/票据/设备标识/原始事件消息；仅本地生成；支持复制；文件导出需另行评审 | 已有剪贴板聚合文本，内容已排除账号/群号/聊天/原始事件；无预览、无文件导出/分享、无 schema | ◐（基础已有） |

**导出数据模型建议（规划，未实现）**：在 `DiagnosticsStore` 或新 `diagnostics/DiagnosticsExport.kt` 中定义 `schema=1` 的导出对象；字段白名单建议：

```json
{
  "schema": 1,
  "generatedAt": 0,
  "app": { "versionName": "", "versionCode": 0, "moduleVersion": "" },
  "environment": {
    "androidRelease": "",
    "sdkInt": 0,
    "targetPackage": "com.tencent.tim",
    "targetVersionName": "",
    "targetVersionCode": 0,
    "compatibility": "SUPPORTED | PARTIAL | UNSUPPORTED | UNKNOWN"
  },
  "heartbeat": { "fresh": false, "proc": "", "moduleVersion": "", "timVersionName": "", "timVersionCode": 0, "at": 0 },
  "hookSummary": { "normal": 0, "miss": 0, "error": 0, "pending": 0, "disabled": 0, "skipped": 0 },
  "modules": [{ "id": "", "status": "", "proc": "", "lastReportAt": 0 }],
  "diagnosis": { "at": 0, "overall": "", "checks": [{ "id": "", "status": "", "detail": "" }] }
}
```

- 设备序列号、IMEI、MAC、账号、群号、聊天内容、文件路径、原始堆栈/原始事件消息**一律不导出**；设备型号等可识别信息默认不包含（若未来需要，必须单独开关+明示）。
- 默认**不上传**：导出只在本地生成并可复制/分享；仓库无诊断上传端；`INTERNET` 仅更新用途。未来若引入任何上传，必须是显式、独立、可关闭的能力，不能混入本设计。

**“实际命中”的落地前提（必须另立任务）**：
- HOOK 侧需在已确认的关键入口调用 `HookRuntimeRegistry.recordHit(moduleId)`（热路径只写内存，不写盘；`HookRuntimeState` 已有 `hitCount/lastHitAt/exceptionCount/lastExceptionType/updatedAt`）；
- TIM 侧需把 `hitCount / lastHitAt / lifecycle / exceptionCount` 等通过遥测（新 kind 或扩展字段）带给 `ConfigProvider`；需同步 `ReportProtocol`/`TelemetryPayloadValidator` 白名单与单测；
- UI 才能显示“已命中（n 次，最近 …）”与 `ACTIVE`，并把“已安装但无命中证据”明确写成“已安装（尚无命中证据）”。在此之前，界面只能使用“安装上报/异常上报/待检查”。

### 3.3 后续验收标准（F3）

- 安装/实际命中/异常/兼容/配置异常/运行环境/最近诊断/脱敏导出 8 项都有明确状态来源，未知一律显示“未知/待检查”，无证据不标绿；
- `TimCompatibilityEngine` 接入后，首页与诊断对同一环境给出一致结论；签名未验证时不能显示“已验证兼容”；
- 最近诊断持久化（含时间戳），Activity 重建后仍可见；清除日志是否清诊断记录需在文案中写清；
- 导出内容有预览且默认不含敏感字段；诊断仍无自动上传路径；
- 64 位/32 位、旧 Android（API 26–30）与当前真机（Android 17）等验证项必须实际执行后才在后续实现报告中标记通过；本次未执行。

---

## 4. F4 个性化

### 4.1 当前已实现

| 个性化项 | 当前选项/行为 | prefs key（默认值） | 生效方式 | 证据 |
|---|---|---|---|---|
| 页面风格 | `Miuix`（默认，柔和留白/中性表面）或 `Material`（仅外观变体：对 background/surface/surfaceVariant 按 primary 混色，幅度见 §6.3） | `uiStyle`（`"miuix"`） | `commit()` + `recreate()` | `buildStyleSettingCard()` L1462-1488；`applyPalette()` L3995-4000 |
| 颜色模式 | 跟随系统 / 浅色 / 深色 | `colorMode`（`"system"`） | `commit()` + `recreate()` | `buildThemeSettingCard()` L1502-1534；`ThemeManager.isDark()` |
| Monet 动态取色 | 默认开；Android 12+（API 31+）从系统 `system_accent1/2/3_500(600)` 取色；Android 8–11 无动态色；文案已说明 | `monet`（`true`） | `commit()` + `recreate()` | L1540-1570；`ThemeManager.resolve()` L44-109 |
| 主色调 | “跟随壁纸（Monet）”/ 5 个预设 / 自定义 Hex；Monet 且 API31+ 时整行不可点（alpha 0.62，无右箭头），文案“自定义色板暂不生效，关闭 Monet 后可选” | `themeSeed`（`0`） | 选预设/自定义 Hex 时写入 `monet=false` + `themeSeed`，再重建 | L1576-1684；`ACCENT_PRESETS` 见 §6.3 |
| 配置预设 | 极简 / 日常 / 完整增强；先预览（开启/关闭项数、风险项），再应用；完整增强的 `hideQZoneVipTip`（MEDIUM）需再次确认；HIGH 风险项永不自动开启 | 无独立 key；写入 42 个布尔开关 | 应用后重启 TIM 生效；可看首页 PendingBanner | `presetOnKeys()` L1962-1969；`showPresetPreview()` L2005-2038；`applyPreset()` L2054-2081 |
| 自动更新 | 启动时检查新版本；发现后自动下载并拉起系统安装器 | `autoUpdate`（`true`） | 立即可用（设置开关） | 设置→软件更新卡片；`buildMiuixUpdateCard()` L4387-4474 |
| 数据备份 | 导出/导入 JSON（schema=1），包含 42 个开关、3 个链接规则、外观（`uiStyle/colorMode/monet/themeSeed`）与 `autoUpdate`；不含账号/票据/设备标识/诊断数据/`lastRunVersionCode`/待安装文件 | 见 `BackupManager.kt` L19-28 | 导入前差异预览与风险确认；布尔开关需重启 TIM，规则与外观立即生效 | `buildBackupCard()` L1686-1726；`BackupManager` |

**未实现（F4 明确缺口）**：
- **卡片布局**：没有独立的卡片布局/密度偏好。只有 `uiStyle` 两套外观变体（Miuix / Material），不是布局选择器；`cardDensity` 之类 key 不存在。
- **自定义/命名预设**：只有三个内置预设；代码里出现的“自定义”只是 `applyPreset()` 的 `else` 名称，没有 UI 入口，也不能保存用户预设。
- **预设文案硬编码**：设置卡与预览中“极简 18 项 / 日常 38 项”“三个默认关闭项（含 HIGH 风险）保持关闭”是写死的；当前 `defaultOn=false` 已有 **4** 项（`spoofAppId`、`disableBigEmoji`、`hideQZoneVipTip`、`channelProxyBlock`），“三个默认关闭项”已过时；实际计数由 `FeatureRegistry.toggles.size` 与 `presetOnKeys()` 动态计算，但文案未跟随。
- **主题默认种子与界面展示不一致**（见 4.3）。
- **背景/共享色**：`UiPalette.FIXED_*` 未被 `ThemeManager` 使用，运行时 warning/success 与常量不同（见 §6.3）。

### 4.2 目标个性化设计（规划）

| 个性化项 | 目标规格 | 实施注意 |
|---|---|---|
| Monet | API 31+ 默认开；关闭后使用所选种子；API 26–30 固定回退，文案写“不支持”而非“已关闭”；Monet 开启时主色调行保持禁用（现有行为正确） | 复用 `ThemeManager.resolve()`；不要在 Activity 里再算一套颜色 |
| 明暗 | 跟随系统 / 浅色 / 深色；切换后立即重建；系统切换（uiMode 变化）时 Activity 默认重建，需在真机验证；`Dark First` 是设计基线，不是默认强制深色（默认 `colorMode=system`） | 只在 `ThemeManager.isDark()` 判定一次并传给 `resolve()`；不要出现页面内两处判断 |
| 自定义强调色 | 保留 5 个预设（品牌青绿 `#4B9B91`、冰川蓝 `#2F7FD8`、紫罗兰 `#7C5CDB`、琥珀橙 `#C77A12`、玫瑰红 `#C2475F`）；自定义只接受 `#RRGGBB`（当前正则 `^[0-9a-fA-F]{6}$`，补全 alpha `0xFF`）；应用自定义色自动关闭 Monet；建议增加对比度提示（不阻断） | 当前会强制覆盖 `themeSeed` 并关 Monet；要保证取消/返回不产生半提交；新加提示需另立实现 |
| 卡片布局 | 规划选项：舒适（默认）/ 紧凑；只调整卡片内边距、行垂直间距、区块间距，不缩小字号、不改触控目标下限（仍 ≥ 48dp）；存储建议独立 key（如 `cardDensity`），不挤占任何现有开关 key | **未实现**；若新增 key，需同步 `BackupManager` 的 schema 策略（schema=1 外观白名单目前只有 4 个 key，未知 key 会被列入 unknown 忽略）；需回归所有卡片 helper，不能只改首页 |
| 偏好 | 明确“外观偏好（外观立即生效，除重建类）/ 更新偏好（autoUpdate）/ 功能偏好（42 个开关）”三类；预设只动功能开关、不动外观/规则/更新（现状已如此）；设置页分组保持 | 现有分组已按“外观/主题/更新/备份/预设/关于”排列；后续只做层级与文案统一，不新增重复入口 |
| 预设 | 文案与计数从 registry 实时派生；预览列出“将开启/将关闭”的实际项（至少可展开）；保留 MEDIUM 二次确认与 HIGH 永不自动开启；可选“自定义”仅作为不做修改的预览，不写任何 key；用户自定义预设属 P2 规划 | 改预设必须同步更新 `presetOnKeys()`、`showPresetPreview()` 文本与 `BackupManager` 无关（预设不导出）；不要改变既有“只改布尔开关”的边界 |

### 4.3 主题解析审计发现（必须如实记录）

- **默认回退色与展示不一致**：`accentName(0)` 返回“品牌青绿（默认）”，设置页的预览色点用 `ThemeManager.BRAND_SEED`（`#4B9B91`）；但 `ThemeManager.resolve()` 在 `seedColor == 0` 且非 Monet 时，实际 primary 是深色 `#8BCBC1`、浅色 `#397F76`（L71-77）。用户显式选“品牌青绿”预设会写入 `seedColor=0xFF4B9B91`，浅色 primary 即 `#4B9B91`、深色为 `mix(#4B9B91, white, .30)`——与“默认”不是同一结果。**结果**：关闭 Monet 后界面显示“品牌青绿”和 `#4B9B91` 色块，但按钮/开关实际用的是 `#397F76` 或 `#8BCBC1`。后续需二选一：让 `seed=0` 真正回退到品牌种子，或把默认状态改名/改色块并说明；不能在文档中称“品牌青绿即默认 primary”。
- **`val seed` 变量未被使用**：`ThemeManager.resolve()` L71 定义后，后续 fallback 分支直接用 `seedColor`；`BRAND_SEED` 主要出现在 `accentName()`/UI 色块/预设项。清理时要小心保持现有用户种子行为。
- **固定语义色重复**：`UiPalette.FIXED_ERROR=#BA1A1A`、`FIXED_WARNING=#9A6500`、`FIXED_SUCCESS=#287A55`（换算后）；`ThemeManager` 实际 warning 为 `#8A4F08`（浅）/`#FFB86B`（深），success 为 `#176B4A`（浅）/`#70D6A8`（深），且未引用 `FIXED_*`。以哪个为准需在设计系统层面统一（建议：日后再统一常量与 ThemeManager，先记录，不在本次修改）。
- **对比度算法**：`on(color)` 用加权 sRGB 亮度 `> 0.55` 决定黑/白文字（L66-69），不是 WCAG 相对亮度对比度计算；自定义种子/系统 Monet 下不能保证对比度达标。当前没有自动化对比度测试证据（详见 §5）。
- **Material 变体混色**（`applyPalette()` L3995-4000）：`background = mix(background, primary, 深 0.12 / 浅 0.06)`；`surface = mix(surface, primary, 深 0.06 / 浅 0.02)`；`surfaceVariant = mix(surfaceVariant, primary, 深 0.14 / 浅 0.08)`。这只改表面染色，不改字号/间距/组件结构。Miuix 使用 ThemeManager 原值。
- **动态色取值**：Monet 开启且 API32+ 时取系统色；API31 也可用；浅色 primary 取 `system_accent1_600`，深色取 `system_accent1_500`；secondary 固定取 `system_accent2_500`，tertiary 固定取 `system_accent3_500`；取不到资源名时回退到上面的 fallback。系统 <31 直接回退。`ResolvedTheme.usesMonet` 只反映“本次是否实际使用动态色”。

### 4.4 后续验收标准（F4）

- 4 个外观 key（`uiStyle`、`colorMode`、`monet`、`themeSeed`）的默认值与行为不变；切换重建后值不丢；Monet 开启时主色调行不可点；关闭后可选预设/自定义 Hex；
- 设置页所有“当前：…”文案、色块、实际 primary 三者一致（修复 4.3 第一条后）；
- 预设卡片/预览的计数与默认关闭项数量从 registry 派生（当前 18/38 与“三个默认关闭项”是过期文案）；
- 若新增 `cardDensity` 等偏好，必须有备份 schema 方案与真机回归，不得只加 prefs 写入而不处理备份/恢复；
- 真机验证范围与结果写进后续实现报告；本次没有进行任何构建/真机验证。

---

## 5. F5 交互与无障碍检查

> **声明**：本节只做了**静态源码检查**（含 grep 计数）与构建配置阅读，**没有**真机测试、TalkBack 走查、Accessibility Scanner 扫描或性能测量。以下“发现”不等于“测试失败”，以下“改进项”均为后续实现建议，**不得写成已通过或已修复**。

### 5.1 逐项现状与可执行改进项

| 检查项 | 当前证据（静态） | 风险/结论 | 可执行改进项（规划） | 后续验证方式 |
|---|---|---|---|---|
| 屏幕适配 | `root.fitsSystemWindows = true`（L171）显式消费系统栏 insets；`pageScroll` 内容 padding 18/4/18/36dp；底部导航是独立 sibling，不在页面内叠加；无最大宽度限制、无 `sw600dp` 资源、无折叠屏/横屏专门布局；`onSaveInstanceState` 只保存当前 destination（L188-191） | ◐ 基础 insets 已有；大屏/横屏/分屏未验证；旋转后搜索词、分类、日志筛选、诊断结果会丢失 | 用外层宽度限制容器把内容限制在设计文档建议的 640dp 并居中（后续实现）；保存 `featureCategory/logFilter/featureQuery/diagSearch` 与最近诊断或在重建时重算；横屏/分屏/折叠屏回归；不要依赖系统默认 decor 处理 cutout | 在 320dp 窄屏/411dp 常规/横屏/平板模拟器与真机旋转，截图对比；检查导航条与系统手势区不重叠 |
| 字体缩放 | 全部文本用 `TextView.setTextSize(float)`（默认单位 sp），会随系统 fontScale 放大；但存在固定高度（搜索框 `dp(48)`、返回键 44dp、底部导航项 `dp(50)`、`minimumHeight` 仅部分行）与 `maxLines=1/2` + `ellipsize` 的文本；没有任何 fontScale 专项判断 | ◐ 基础支持在，但大字模式下可能截断标题/标签或挤压开关；未验证 1.3×/1.5×/2.0× | 把文本容器的固定高度改为 `wrap_content + minimumHeight`；增加 `maxLines` 仅用于非关键摘要，关键标签允许换行；底部导航在 1.3× 时检查图标+两行标签高度；禁止用 `scaleX/scaleY` 压字 | 系统字体大小调到最大，走查首页/功能/详情/诊断/设置五页与弹窗；用 Layout Inspector 检查裁切/重叠 |
| 深色对比度 | 语义色由 `ThemeManager` 提供，error/warning/success 不随壁纸变色；但 `on()` 的 0.55 亮度阈值不是 WCAG 相对亮度；多处 `withAlpha(outline, 0.55~0.9)`、`withAlpha(onPrimaryContainer, 0.78)`、`alpha = 0.62` 等降低对比；未见对比度测试 | ◐ 有深/浅两套语义角色；无法从静态检查断定 AA 通过 | 建立色对审计脚本/单测（primary/onPrimary、各 container/on*Container、error/warning/success 与容器、textSub on surface/background、outline 分割线 ≥ 3:1 用于必要图形）；移除承载信息的任意 alpha 文本色；不要仅靠色块表达状态（现状有文字，保持） | 对浅色/深色/Monet 开启/关闭/自定义种子逐对计算 WCAG 对比度；真机截图人工核对；不改变用户已保存配色 |
| 动态颜色 | `ThemeManager.resolve()` 按 API 31+ 读取 `system_accent1/2/3`；`MainActivity` 无 `onConfigurationChanged` 覆写，系统主题/壁纸变化时依赖 Activity 重建；旧系统回退静态色 | ◐ 实现路径存在；壁纸切换、深浅切换、Monet 开关组合未在本阶段实机验证 | 在 API 31+ 真机验证壁纸切换/日夜模式切换后重新取色；在 API 26–30/模拟器验证回退路径；确保配置变更触发重建（不要加 `configChanges` 吞掉 uiMode）；修复 §4.3 默认种子展示问题 | 真机切换壁纸与深浅模式，记录实际 primary 值与截图；模拟器 API 26/30 验证回退 |
| 点击区域 | 仅部分控件明确设置 48dp：功能模块行 `minimumHeight = dp(48)`（L917）、规则行（L2834）、诊断搜索框（L3259）；返回键固定 44dp（L298）；底部导航项高 50dp（L400）；大量可点 `TextView`（分类/筛选 chips、`stageTextButton`、`settingsActionButton`、`themeChoiceChip`、首页快捷操作）只有文字 padding，未保证 48dp；相邻 chips 间距多为 8dp | ◐ 不满足“所有可交互控件至少 48dp”的设计目标；触控区域可能偏小，尤其小屏与单手操作 | 统一给可点控件加 `minHeight/minWidth = 48dp`（视觉可保持矮胶囊，用 `TouchDelegate` 扩大热区）；对文字按钮增加垂直 padding；检查开关行整行可点或 Switch 自身热区 ≥48dp；相邻控件间距保持 ≥8dp | 用 Accessibility Scanner / Layout Inspector 看触控区域；逐页盲点测试；TalkBack 聚焦顺序检查 |
| contentDescription / 无障碍语义 | 初始静态审计为 0 处；后续并行改动已为返回键加 `contentDescription="返回"`、装饰 `iconImage()` 设 `importantForAccessibility=NO`、`stageSwitch()`/`makeSwitch()` 以功能标题设置 contentDescription；底部导航/搜索清除/其它纯图标容器、状态朗读与 TalkBack 全页走查仍未覆盖 | ◐ 已有基础朗读名，但仍需逐页补齐纯图标按钮/点击容器的名称与操作结果 | 为所有纯图标可点控件设置 `contentDescription`（返回、清除搜索、chevron 不需要重复读）；装饰图形（hero 圆环、状态点）设 `importantForAccessibility=NO`；为开关设置包含功能名+开/关状态的朗读文本（API 30+ 可用 stateDescription，旧版本用 contentDescription）；clickable 文字容器设 `isFocusable=true` 并确保至少一个可读标签 | TalkBack 逐页走查：每个可点控件能读出名称/角色/状态/操作结果；关闭 TalkBack 后重启不做回归 |
| 动画性能 | `UiTokens.Motion` 在 `MainActivity` 中引用 0 次；当前没有自定义动画/转场（只有系统 Switch 与 `recreate()`）；`UiTokens.Motion` 定义了 100/180/260/300ms | ✅ 没有持续动画，静态性能风险低；◐ 未来加动效时无现成约束接入 | 后续若加导航/展开动效，统一用 `UiTokens.Motion` 时长并尊重系统“动画时长缩放 0/移除动画”；不要用无限循环装饰动画；动效不能作为唯一状态载体 | 开发者选项关闭动画与正常动画各走查一次；用帧率工具确认无掉帧 |
| 低端设备/列表性能 | 页面为程序化全量 `LinearLayout` 构建，无 RecyclerView；每次 `renderDestination()` 会 `removeAllViews()` 重建整页；详情中每次 `writeToggle()` 后 `renderModuleDetail()` 全页重建（L1258-1261）；诊断页一次构建 34 个健康行 + 最多 100 条事件；多处 `DiagnosticsStore.snapshot()` 每次构建都解析 SharedPreferences JSON | ◐ 大列表+高频重建在低端机上可能有掉帧/内存压力；未测量 | 一次渲染只取一次 snapshot 并传入各卡片；开关写入后只更新受影响行/卡片而非整页；长列表（诊断健康度/事件）分页或延迟构建，保留“最多 100 条”上限并给出总数；避免在列表子构建函数里重复读 prefs；无 AndroidX 前提下可评估平台 `ListView`/`RecyclerView` 不可用时的替代方案 | 以 Perfetto/`adb shell dumpsys gfxinfo` 在低端真机测首页与诊断页首帧、滚动掉帧；记录内存峰值；对比改动前后（后续） |

### 5.2 补充的健壮性问题（与 F5 相关）

- **状态保存不全**：`onSaveInstanceState()` 只写 `ui2_destination`；`featureQuery`、`featureCategory`、`logFilter`、`diagSearch`、`diagnosisChecks` 都会在旋转/进程重建后丢失（主题切换 `recreate()` 亦同）。建议至少保存筛选条件与诊断结果，或在重建后重新计算；不要把原始日志/大对象塞进 Bundle（用 `DiagnosticsStore` 持久化）。
- **作用域不可读是事实约束**：UI 不能读取 LSPosed 作用域列表；只能通过心跳/上报推断，并继续显示“请在 LSPosed 中确认作用域”的诚实提示。不要设计“作用域正常”这样的虚假检查项。
- **无网络时**：更新检查失败不应阻塞首页其他卡片；当前更新状态有 `lastUpdateStatusText`/warn 样式，后续保持。
- **空态/错误态统一**：现有三种空态（无事件、搜索无结果、筛选无事件）文案不同且有对应动作，保持并抽取为统一样式；不要用鼓励性空话。

---

## 6. F6 页面结构、组件规范、颜色体系、状态展示与交互规范

### 6.1 页面结构与导航（现状，代码可达）

**全局壳（`onCreate()` L147-186）：**

- 根布局：纵向 `LinearLayout`，`fitsSystemWindows = true`；`appBar`（`buildTopBar()`）+ `pageHost`（`FrameLayout`，weight=1）+ `navigationBar`（`buildBottomNavigation()`，左右 12dp、底部 10dp margin）。
- 顶栏：左侧启动图标 + `BT7274`，右侧 `v$ver`（Miuix 为纯文字；Material 为 `primaryContainer` 胶囊）。无搜索图标/更多菜单。
- 底部导航（`buildBottomNavigation()` L374-402）：`首页 / 功能 / 规则 / 日志 / 设置`，图标 `ic_home/ic_apps/ic_link/ic_bug/ic_settings`；每项等高 `dp(50)`、weight=1；图标 `UiTokens.Size.icon`（22dp）；文字 11sp；容器 `rounded(surface 94% alpha, 24dp, outline 55% alpha)`、elevation 3dp（`UiTokens.Elevation.raised`）。选中项：图标/文字 primary、文字加粗、背景 `primaryContainer` 92% alpha 圆角 16dp；未选中为 textSub、无背景。切换通过 `renderDestination(index)`；`detailModuleId`/`solitaireOpen` 时会重置并清掉子页。
- 返回：`onBackPressed()` 先关群接龙，再关功能详情；详情/群接龙隐藏顶栏与底部导航，页内用 `backButton()` 返回。
- 状态保存：仅保存 `ui2_destination`（0–4，coerce）。
- **没有 WindowInsetsCompat/系统栏高度计算**：`fitsSystemWindows=true` + `pageScroll` 底部 36dp 是仅有的安全边距策略；edge-to-edge 未启用；横屏/三键/手势切换未在本次验证。

**页面清单：**

| 页面 | 入口/路由 | 自上而下的主要内容 | 现状/备注 |
|---|---|---|---|
| 首页 | tab 0 → `buildHomePage()` | 标题 → TIM 目标卡 → 三指标+两状态行 → 条件 PendingBanner → 运行概览 → 快捷操作 → 最近动态 → 更新小条 | 见 §1；无 Android 版本、无异常专项 |
| 功能中心 | tab 1 → `buildFeaturesPage()` | 标题（动态计数）→ 搜索框 → 分类 chips → 分组模块卡（每组一个圆角卡，组内行间 1dp 分隔）→ 空态 | 见 §2；7 类；搜索实时重建列表 |
| 功能详情 | 点击模块行/单开关文本区/首页概览行 → `renderModuleDetail()`（隐藏顶栏+Dock） | 返回键+标题（含分类·Hook 类）→ 配置状态摘要卡 → 开关与子功能 → 风险与兼容性（仅有风险时）→ 工作机制 → 生效方式 → 运行状态 → “查看运行诊断 →” | 结构完整；隐藏底部导航，系统返回键可退 |
| 规则中心 | tab 2 → `buildRulesPage()` | 标题（“保存后立即生效，无需重启 TIM”）→ 默认处理方式（系统浏览器兜底）→ 应用规则（哔哩哔哩/小红书）→ 自定义域名规则（可添加/编辑/删除/停用，停用为 `#` 注释行）→ 规则错误卡（有错时）→ 规则测试 → 规则帮助 | `linkPkgBili`/`linkPkgXhs`/`linkOpenRules`；即时生效；`RuleEngine` 与 LinkRouter 共享 |
| 运行诊断（日志） | tab 3 → `buildDiagnosticsPage()` | 标题 → 摘要卡 → 最近一次诊断（有则显示）→ Hook 健康度 → 事件日志（工具栏：复制诊断报告/清空日志；搜索；筛选 chips；列表） | 见 §3；最近诊断仅在内存中 |
| 设置 | tab 4 → `buildSettingsPage()` | 页面风格 → 颜色模式/Monet/主色调 → 软件更新 → 数据与备份 → 配置预设 → 关于 → 页脚说明 | 见 §4；`recreate()` 生效 |
| 群接龙工具 | 首页快捷操作“群接龙” → `showSolitaireTool()`（隐藏顶栏+Dock） | 原生群接龙（TeamUp）与文本接龙（备用）两个区块，输入群号/接龙内容，预览/发送 | 非底部导航；当前为已有工具页，不纳入 F1–F4 信息架构改造 |

**存量不可达构建函数**见 §0.5，不应作为现行页面结构参考。

### 6.2 组件规范（现状值来自代码）

| 组件 | 当前实现（证据） | 规范结论/差距 |
|---|---|---|
| TopBar | `buildTopBar()` L4080-4142：padding 16/6/16/2dp；图标 26dp（Miuix）/28dp（Material）；“BT7274” 21f（Miuix）/20f（Material）`sans-serif-black`；版本 11.5f / 11f `monospace`；Material 版本为 `primaryContainer` 胶囊 10/3dp padding | 品牌区已收敛；未用 token 字号常量；Material/Miuix 两套略有尺寸差异（可保留） |
| PageTitle | `pageTitle()` L226-237：标题 23f `sans-serif` bold，`includeFontPadding=false`；副标题 13f（`UiTokens.TypeScale.bodySmall`）textSub；padding 2/4/2/12dp；`pageScroll` 内容 padding 18/4/18/36dp | 23f 不在 `TypeScale`（20/24）中，属历史取值；后续统一时需截图回归，不得只改数字 |
| SectionLabel | `stageSectionLabel()` L261-284：13.5f medium bold、textSub、letterSpacing 0.03；padding 4/22/4/8dp；可选动作 12.5f primary | 功能分组标题与卡片标题层级可读；建议后续映射到 token 的 label/titleSmall 派生值 |
| Card | 分组卡大多 `rounded(surface, dp(20))` + elevation 0.3–0.6dp + padding 16/2–16/15dp；指标卡圆角 18dp；快捷操作 16dp + outline；圆角调用共 87 处、值含 12/14/16/18/20/24/28/999 | 20dp 是主导值；圆角/阴影未完全 token 化；建议抽取 `Card`/`MetricTile` helper 后统一，避免一次全改 |
| ListRow | 功能行：minHeight 48dp、上下 12dp、标题 15f medium bold、摘要 12f textSub maxLines=2 ellipsize END、右侧风险胶囊（10.5f）/Switch/状态文字+chevron；设置行：`buildMiuixRow()` 15.5f 标题 + 12f 摘要；规则行最小 48dp | 行高与安全目标部分达成（见 §5 点击区域）；开关与文本区职责已分离（单开关仅 Switch 可切，文本/箭头进详情） |
| Switch | `stageSwitch()` L992-1007：系统 `Switch`，`scaleX/scaleY=1.04`；选中 track=primary、未选 `mix(surface,textSub,0.38)`；thumb 为 `surfaceLow`（深）或白色；禁用时 alpha 0.45 | 无 Material Switch（零 AndroidX）；`scale 1.04` 不改变布局尺寸；后续保持系统 Switch 交互语义 |
| 文字按钮 | `stageTextButton()` L286-295：13.5f medium bold、可选颜色（默认 primary）、padding 2/9/2/4dp，仅文字可点；`settingsActionButton()` L1728-1738：13.5f medium bold、圆角 999、padding 10/11dp、可 `stroke`；`themeChoiceChip` 13f、padding 6/9dp、圆角 999 | 视觉层级清楚；触控高度未统一（§5）；应统一成主按钮/次按钮/危险按钮三种语义 |
| Chips | 分类/日志筛选：13f、padding 14/8dp、圆角 999；选中 `primaryContainer`+`onPrimaryContainer`、粗体；未选 `surface`+`outline`；横向 `HorizontalScrollView` | 选中态颜色与文字粗细双编码，满足非颜色唯一编码 |
| 状态胶囊/徽标 | `pillTag()` 11.5f medium、padding 11/5dp、圆角 999；`telemetryBadge()` 11.5f、10/5dp；风险胶囊 10.5f、6/1dp；状态文字用语义色 | 颜色+文案同时编码（已满足）；继续禁止只用色点表达状态 |
| Dialog | 22 处 `AlertDialog.Builder`；风险确认/父项关闭/删除规则/清空日志/预设预览/备份导入预览均有确认或预览；无 BottomSheet；自定义 Hex 与规则编辑为自定义 View 弹窗；长内容（更新日志、关于、备份预览）为纯文本/ScrollView | 后续抽 `ConfirmDialog`/`InfoDialog` 统一按钮顺序与危险色；长文本需确认可滚动、按钮可达（当前无自动化验证） |
| EmptyState | 功能空态（图标+原因+清除筛选动作，L886-912）；首页最近动态空态（标题+说明，L656-670）；诊断事件空态区分三种原因（L3772-3791） | 已有“原因+动作”的雏形；保持不写空洞鼓励语 |
| BottomNav | 见 §6.1；5 项等宽、图标 22dp、文字 11sp、Dock 圆角 24dp、elevation 3dp、surface 94% alpha、outline 55% alpha | 无动画；选中仅颜色/粗细/背景；无 contentDescription（导航项含文字，需 TalkBack 确认） |
| 图标 | `iconImage()` 按名称查 drawable、tint、FIT_CENTER；后续改动设 `importantForAccessibility=NO`/contentDescription=null（装饰语义）；`iconTile()` 为图标+圆角容器；返回键容器有“返回”描述 | 装饰图标不再被读成无名按钮；仍需验证所有纯图标可点容器都有名称（§5） |

**文本与尺寸事实（初始静态检查 + 后续并行改动）**：初查 `MainActivity.kt` 中 `rounded(` 87 处、`textSize =` 206 处、`dp(` 862 处；`UiTokens.Motion` 0 处、初始 `contentDescription`/`importantForAccessibility` 0 处。后续已为返回键/开关/装饰图标补充基础无障碍语义（见 §5），但仍未全面覆盖点击容器、状态朗读和 TalkBack 走查；token 已部分接入（`Spacing/Radius/Size/TypeScale/Elevation` 的部分引用），大量尺寸/字号/圆角仍是字面量，后续应随组件抽取逐步收敛，不是一次性替换。

### 6.3 颜色体系（实际值，来自 `ThemeManager.kt` / `UiTokens.kt`）

**解析优先级（非 Monet 或 API<31 时）：** `seedColor != 0` → 使用用户种子；`seedColor == 0` → 使用内置回退 primary；Monet 且 API31+ → 尝试系统 `system_accent1/2/3_*`，取不到回退。

| 语义角色（`UiPalette`） | Light（代码实际） | Dark（代码实际） | 说明 |
|---|---|---|---|
| `primary`（默认 seed=0、非 Monet） | `#397F76` | `#8BCBC1` | 自定义 seed：Light=seed，Dark=`mix(seed, white, 0.30)`；Monet：Light=`system_accent1_600`，Dark=`system_accent1_500` |
| `onPrimary` | `on(primary)` | `on(primary)` | `on()`：加权 sRGB 亮度 >0.55 取黑，否则白（非 WCAG 相对亮度） |
| `primaryContainer` | `mix(primary, #FFFFFF, 0.84)` | `mix(primary, #172B28, 0.72)` | `onPrimaryContainer = on(primaryContainer)` |
| `secondary` | `#6D8F89` | `#6D8F89` | 自定义 seed：`mix(primary, black/white, 0.16)`；Monet：`system_accent2_500` |
| `onSecondary` | `on(secondary)` | `on(secondary)` | — |
| `secondaryContainer` | `mix(secondary, #FFFFFF, 0.84)` | `mix(secondary, #202727, 0.72)` | `onSecondaryContainer = on(secondaryContainer)` |
| `tertiary` | `#8A9B69` | `#8A9B69` | 自定义 seed：`mix(primary, #D4A017, 0.40)`；Monet：`system_accent3_500` |
| `onTertiary` | `on(tertiary)` | `on(tertiary)` | — |
| `tertiaryContainer` | `mix(tertiary, #FFFFFF, 0.84)` | `mix(tertiary, #24291D, 0.72)` | `onTertiaryContainer = on(tertiaryContainer)` |
| `background` | `#F5F6F5` | `#0D0F10` | Material 变体另混 primary（见下） |
| `onBackground` | `#171B1A` | `#F1F3F2` | — |
| `surface` | `#FFFFFF` | `#171A1B` | Material 变体另混 primary |
| `onSurface` | `#171B1A` | `#F1F3F2` | `textMain` 取此值 |
| `surfaceVariant` | `#EEF1F0` | `#222627` | `surfaceLow` 取此值；Material 变体另混 primary |
| `onSurfaceVariant` | `#454D4A` | `#C0C8C5` | `textSub` 取此值 |
| `outline` | `#E0E6E4` | `#353B3B` | 分割线/描边；UI 中常以 0.55–0.9 alpha 使用 |
| `outlineVariant` | `#E7ECEA` | `#292F2E` | 调色板字段；MainActivity 未单独取用 |
| `error` | `#BA1A1A` | `#BA1A1A` | 固定语义色，不随壁纸/Monet |
| `onError` | `#FFFFFF` | `#FFFFFF` | — |
| `errorContainer` | `#FFDAD6` | `#5C1717` | HIGH 风险/异常弱底 |
| `onErrorContainer` | `#410002` | `#FFB4AB` | — |
| `warning` | `#8A4F08` | `#FFB86B` | 固定语义色（实际与 `UiPalette.FIXED_WARNING=#9A6500` 不同） |
| `warningContainer` | `#FFEED8` | `#382717` | 待重启/中风险弱底 |
| `onWarningContainer` | `#573500` | `#FFDDB8` | — |
| `success` | `#176B4A` | `#70D6A8` | 固定语义色（实际与 `UiPalette.FIXED_SUCCESS=#287A55` 不同） |
| `successContainer` | `#D0F3E1` | `#17372A` | — |
| `onSuccessContainer` | `#002114` | `#B1F0CE` | — |

- **品牌/预设/固定常量**：`ThemeManager.BRAND_SEED = #4B9B91`；`ACCENT_PRESETS`：品牌青绿 `#4B9B91`、冰川蓝 `#2F7FD8`、紫罗兰 `#7C5CDB`、琥珀橙 `#C77A12`、玫瑰红 `#C2475F`。
- **`UiPalette.FALLBACK_SEED = 0xFF4B9B91`**（十进制 -11822191）；`FIXED_ERROR = 0xFFBA1A1A`；`FIXED_WARNING = 0xFF9A6500`；`FIXED_SUCCESS = 0xFF287A55`。**`ThemeManager.resolve()` 没有引用这些 FIXED_* 常量**（它自己硬编码了 error/warning/success），因此两处固定色目前不一致；这是后续统一的候选（本次不改）。
- **Material 外观变体的表面混色**（`applyPalette()` L3995-4000）：background `mix(background, primary, dark 0.12 / light 0.06)`；surface `mix(surface, primary, dark 0.06 / light 0.02)`；surfaceVariant `mix(surfaceVariant, primary, dark 0.14 / light 0.08)`。注意：`mix()` 的第三参数是混合到第二色的比例（L3962-3974），浅色是“向 primary 混 6%”等。
- **UiTokens 实际值**（`UiTokens.kt`）：Spacing 2/4/8/12/16/20/24/32dp，section 28dp；Radius compact 12/control 14/card 20/prominent 24/hero 28/pill 999dp；Size iconSmall 18/icon 22/iconLarge 26/touchTarget 48/navigationBar 76/divider 1dp；TypeScale 12/13/15/16/20/24/30sp；Motion micro 100/standard 180/emphasized 260/page 300ms；Elevation 0/1/3/8dp。
- **状态色使用规则**：成功/健康用 `success`；异常/失败/HIGH 用 `error`；待检查/中风险/待重启用 `warning`；交互主色/选中/“已配置”用 `primary`；正文/次要文字用 `onSurface`/`onSurfaceVariant`。**成功/警告/错误不得取壁纸动态色**（当前 ThemeManager 已固定；不要回退到动态 primary）。

### 6.4 状态展示规范（现状映射）

| 状态域 | 文案 | 视觉（当前实现） | 证据 |
|---|---|---|---|
| 模块配置状态 | 已启用 / 部分启用 / 已关闭 / 已配置 / 未配置 | 已启用→success；部分启用→warn；已配置→primary；已关闭/未配置→textSub | `FeatureRegistry.ModuleState` L21；`moduleState()` L708-718；`stateColor()` L307-312 |
| 开关开/关 | 开 / 关（详情等宽小字“key · 当前 开 · 默认 开”） | 不单独着色；依赖被父项关闭时该行额外显示 warn 提示并禁用 Switch（alpha 0.45） | `buildDetailToggleRow()` L1175-1200；`stageSwitch()` L992-1007 |
| 风险 | 高风险 / 中风险（LOW 不显示徽标） | 高风险 errorContainer/onErrorContainer；中风险 warnContainer/onWarnContainer；详情风险卡同样语义 | `buildRiskCard()`；`buildDetailToggleRow()` L1156-1166 |
| 运行健康（详情/诊断） | 已安装（未确认命中）/ 异常 / MISS / 已关闭 / 已跳过 / 待检查 | 已安装（未确认命中）→primary；异常→error；MISS→warn；已关闭/已跳过→textSub；待检查→warn | `moduleHealth()` 约 L3602-3634（阶段 B 修改后的标签） |
| 首页 Hook 运行状态 | 待检查 / 有异常 / 已上报 / 已连接 | 待检查 warn；有异常 error；已上报 success；已连接 primary | `buildHomeMetrics()` L502-518 |
| 心跳 | 未收到 / 超时 / 已收到（摘要卡：“待检查 · 未收到”、“心跳超时”、“已收到心跳”） | 未收到/超时用 warnContainer/onWarnContainer；已收到用 successContainer/onSuccessContainer | `buildDiagSummaryCard()` L3374-3377 |
| 诊断检查 | 通过 / 警告 / 失败 / 待检查（PASS/WARN/FAIL/INCONCLUSIVE） | success / warn / error / textSub；图标 `ic_check_circle` / `ic_warning` / `ic_error` / `ic_info` | `diagStatus*()` L3515-3534 |
| 待重启 | “配置已修改，需要重启 TIM” | warnContainer 弱底 + onWarnContainer 文案 + primary 链接；仅 diff 非空时出现 | `buildPendingBanner()` L2551-2590 |

**统一规则（后续所有新页面遵守）**：
1. 状态必须“颜色 + 文字（+图标）”至少两种编码；颜色仅作强化。
2. 配置状态与运行健康不得互相替代：`已启用` 不是 `已安装（未确认命中）`，`INSTALLED` 不是 `命中`；无真实上报显示 `待检查`。
3. 缺失/未知使用 `待检查` 或“未知”，不使用绿色；`FAIL`（错误）与 `WARN`（可能有问题/需确认）区分，不把警告写成失败。
4. 风险等级文字与提示始终出现在确认弹窗内（现有文案“这是高风险功能：可能影响登录/票据或触发账号风控…”“开启后需要重启 TIM 才会生效。”）；不得只靠颜色。
5. 所有状态变化都保留可追溯记录：配置变化写 `DiagnosticsStore.recordConfigChange`（现状），诊断结果/导出后续加时间戳；不要伪造事件。

### 6.5 交互规范（现状与目标）

- **导航**：底部 tab 点击即 `renderDestination`；点击当前 tab 且无详情时不重建；有详情/群接龙时会退出子页回到该 tab。进入详情/群接龙隐藏顶栏与 Dock，必须提供返回键；系统返回键顺序为“群接龙 → 详情 → 系统返回”。滚动位置只在 `rerenderPreservingScroll()`（同页重绘）时保留，跨页不保留。
- **开关写入流程（详情）**：读取当前值 → 若开启且 `warning || HIGH` 弹 `showRiskConfirm`（确认才写，取消保留原值并重绘）→ 若关闭且存在子项，弹“关闭总开关？”列出子项 → `commit()` 写 prefs → `makePrefsWorldReadable()` → `DiagnosticsStore.recordConfigChange()`（source=ui）→ 重绘详情。**不自动重启 TIM**；仅规则驱动模块保存后立即生效；其余显示待重启横幅/运行快照提示。
- **列表行**：单开关且非规则、非 warning 的模块行尾 Switch 直接写；其余点击行（文本区/箭头）进详情；避免误触（文本区可点区域与 Switch 分离）。搜索实时过滤只刷新列表容器；分类切换整页重建。
- **预设**：点击预设 → 预览（数量、将开启/关闭差异、风险项）→ 若完整增强包含 MEDIUM 项且当前为关，再弹一次确认（可只应用 LOW 项）→ 应用：写入所有 42 个布尔值（不在 onSet/extraOn 的一律置 false！）→ 按变化项写 config change（source=preset）→ 结果弹窗。**注意**：当前预设会显式把集合外的开关置为关，不是“只开不关”；请在后续 UI 预览中如实说明“将关闭 N 项”。
- **备份/恢复**：导出通过 SAF `ACTION_CREATE_DOCUMENT`，导入通过 `ACTION_OPEN_DOCUMENT` 读取 JSON；`schema=1`、`app="BT7274"` 校验；先出差异预览，包含高风险/带副作用开启状态需再次确认；布尔开关导入后需重启 TIM，规则/外观立即生效；不含运行态/敏感数据。失败要有状态文案，不静默。
- **诊断**：`一键诊断` 后 `rerenderPreservingScroll`；刷新重算；清空事件有确认并明确保留 `changes_json` 与 `appliedSnapshot`；复制报告只写剪贴板并 Toast；搜索/筛选只刷新事件容器（不清空输入框）；点击事件行弹完整详情。
- **规则**：应用规则包名保存后 `commit` + `makePrefsWorldReadable`，规则在 TIM 内点击时实时读取，无需重启；停用规则以 `# ` 前缀保存并仍展示；编辑停用规则保持停用；删除规则二次确认；测试器结果与 `LinkEngine` 共用。
- **主题/风格**：任何外观变更 `commit()` 后立即 `recreate()`，确保 TIM 侧 `ConfigProvider` 读取同源 prefs（`makePrefsWorldReadable`）；不要在 `apply()` 异步写后重建。
- **确认弹窗**：破坏性操作（删除规则、清空日志）与高风险开启都必须二次确认并给出后果；确认按钮用行动性文案（“删除规则”“清空日志”“我了解风险，仍然开启”），取消用“取消/保持关闭”；不要用“确定”了事。
- **空态/失败**：未收到 TIM 心跳、未收到快照、无数据时给可执行指引（检查 LSPosed 作用域/重启 TIM），不显示伪造的“正常”；搜索/筛选空结果区分原因。
- **文案规范**：中文优先、句末不加多余感叹号；英文微标签克制；术语统一（`TIM`/`Hook`/`MISS`/`配置状态`/`运行健康`/`待重启`/`待检查`）；不出现“实际命中”除非有命中证据（§3.2）；不承诺“安全/稳定/零风险”。

### 6.6 渐进式模块化建议（不改 MainActivity 的页面分派）

当前问题不是“要不要重写”，而是把可复用的展示/聚合逻辑从 5k 行 Activity 中**逐步**抽出来。建议后续按以下顺序、小步验证：

1. **新增纯函数聚合层（不动 UI 行为）**：如 `ui/state/HookHealthAggregator.kt`（输入 `Snapshot` + prefs + registry，输出 `HookHealthSummary`、每模块状态、最近异常），复用现有 `moduleHealth()` 口径修正版；`TimCompatibilityEngine` 直接引用现有 `compat`。单测覆盖：无心跳、无事件、旧 ERROR 后 INSTALLED、父项关闭、旧快照缺 key。只有测试通过后再让首页/诊断/详情切换到它。
2. **新增 UI helper 包（先新后旧）**：例如 `ui/components/Cards.kt`、`SectionHeader.kt`、`StatusPill.kt`、`ActionButton.kt`、`EmptyState.kt`、`ConfirmDialogs.kt`，内部使用 `UiTokens` 常量；新页面/改造的组件先调用，旧页面保持原样。每次只替换一个 helper 调用点，并截图回归。
3. **数据模型扩展向后兼容**：`FeatureRegistry` 只新增带默认值的字段（如 `searchKeywords`、`conflictsWith`、`CompatibilitySpec`）；`ToggleSpec` 现有构造可保持兼容；涉及分类迁移时按 §2.2 逐步推进，先不改 `categoryId`。
4. **主题层收敛**：先修复/冻结 §4.3 的种子与常量口径，再让 `ThemeManager` 引用 `UiPalette.FIXED_*`（或删除重复常量），保留 palette 字段与现取值兼容；`MainActivity.applyPalette()` 仅做字段赋值 + Material 混色，不再新增颜色常量。
5. **遥测协议兼容扩展**：若做“实际命中”“跨进程代际”，在 `Telemetry`/`ReportProtocol`/`TelemetryPayloadValidator` 新增可选字段并保持旧字段可解析；需要单独的测试与版本兼容审查，不与纯 UI 提交混做。
6. **清理不可达代码**：`buildHeroCard*`、`buildStylePicker`、`buildDock*`、旧 `build*Destination` 单独提交删除，并确认无外部引用。

**禁止事项**：不要一次性移动全部页面；不要为了模块化引入 Compose/AndroidX；不要更改 42 个开关 key/默认值/Hook 注册；不要把“计划中的字段/分类/控件”写成“已有”；没有真机结果就不在实现报告中打勾。

---

## 7. 实施优先级与验收清单（后续）

| 优先级 | 事项 | 涉及（后续）文件 | 验收要点 |
|---|---|---|---|
| P0 | 统一 Hook 健康聚合（最新证据/进程代际）；首页增加 Android 版本、BT7274 版本、生效开启数、最近异常；旧快照缺 key 告警 | `ui/MainActivity.kt`、新 `ui/state/*.kt`；可能需要遥测协议任务 | 首页/诊断一致；未知不标绿；不改 42 key；单测覆盖§1.3 场景 |
| P0 | 诊断“最近一次”持久化（带时间戳）与导出预览白名单；显式“未知/未验证”字段 | `diagnostics/DiagnosticsStore.kt`（或新 export 文件）、`MainActivity.kt` | 重建后仍可见；导出不含敏感字段；无上传 |
| P1 | 将 `TimCompatibilityEngine` 统一接入诊断页（当前只有首页已接）与模块级 `FeatureTarget`；区分“版本匹配/已验证兼容” | `compat/`、`ui/MainActivity.kt`、`FeatureRegistry.kt` | 引擎单测保持通过；首页/诊断口径一致；签名不符显示 PARTIAL 而非 SUPPORTED |
| P1 | 8 分类迁移（先 UI 映射、显式预设 key 列表、后迁 `categoryId`）与筛选/冲突模型 | `FeatureRegistry.kt`、`MainActivity.kt`、后续 docs/catalog 生成 | 34/42 行为不变；极简预设结果不变；chips/搜索/详情一致 |
| P1 | 主题默认种子一致性、固定常量统一、预设文案动态化 | `ThemeManager.kt`、`UiTokens.kt`、`MainActivity.kt` | 默认/显式品牌色行为有明确选择；设置页展示=实际；预设文案实时 |
| P1 | 无障碍基础：可点控件 48dp、contentDescription、装饰图标 NO、状态朗读、字体缩放/深色回归 | `MainActivity.kt`/`ui/components/*` | TalkBack 走查、最大字体、深浅色、点击热区检查；本次未做 |
| P2 | 卡片布局偏好（`cardDensity`，需备份 schema 决策）；自定义预设；动效接入；低端机列表/重建优化 | 设置页、`BackupManager.kt`、列表 helper | 不破坏 schema=1；无动画降低体验；帧率/首帧有测量数据 |
| P2 | 清理不可达构建函数 | `MainActivity.kt` | 删除后构建通过、页面无变化 |

**通用硬约束**：`Config.kt` 的 42 个 key 与默认值、Hook 类/注册顺序、`RuleEngine` 匹配顺序、`BackupManager` schema=1 现有字段、`DiagnosticsStore` 现有 key/事件结构保持兼容；仅 `UiTokens`/`ThemeManager` 允许在保持 palette 字段兼容下扩展；任何新 prefs key 都需单独评估备份与迁移。

**本次未做**：未修改任何源码/现有文档/测试/构建文件；未运行构建或测试；未进行真机/模拟器、无障碍扫描或性能测量。本文的所有“已实现”仅指当前工作区代码中存在对应路径，不代表当前分支已通过构建/回归。

---

## 附录 A：关键证据索引（文件:近似行号）

> 行号为编写时读取值；并行工作流对 `MainActivity.kt` 的改动会造成偏移（首页目标卡接入兼容引擎后其后的行号整体后移），请以函数名为准。

- 路由与导航：`MainActivity.kt` L321-340（`renderDestination`）、L374-415（底部导航/选中态）、L188-205（状态保存/返回）。
- 首页：L419-434（结构）、L436-492（TIM 卡）、L494-550（指标/状态）、L552-566（运行概览）、L630-648（快捷操作）、L650-708（最近动态）、L710-743（更新条）。
- 功能：L747-912（页面/搜索/分类/空态）、L914-1007（模块行/开关）、L1032-1433（详情各区）。
- 设置/主题：L1437-1460（分节）、L1462-1684（风格/颜色/Monet/主色调/导入）、L1962-2081（预设）、L3982-4001（`applyPalette`）、L4080-4142（顶栏）。
- 诊断：L3223-3251（结构）、L3306-3343（复制报告）、L3460-3513（一键诊断 6 项）、L3515-3534（状态映射）、L3603-3693（健康度）、L3754-3875（事件列表/详情）。
- 注册表：`FeatureRegistry.kt` L19-51（枚举/数据类）、L53-61（7 分类）、L63-371（模块）、L373-668（开关）、L674-745（依赖/状态/搜索/独立项）。
- 主题/Token：`ThemeManager.kt` L22-30（种子/预设）、L32-42（isDark/accentName）、L44-109（resolve）；`UiTokens.kt` L11-109（全部 token 与 UiPalette）。
- 运行数据：`DiagnosticsStore.kt` L14-39（模型/上限/常量）、L61-123（record）、L168-191（clear/变更记录）；`Telemetry.kt` L26、L152-216（runHook/reportMiss/reportApplied；工作树中还含 `HookRuntimeRegistry` 的 mark* 调用）；`compat/TimCompatibility.kt` L46-94；`compat/TimEnvironmentDetector.kt` L13-57；`runtime/HookRuntime.kt` L14-152。
- 构建/权限：`app/build.gradle.kts` L9-16；`app/src/main/AndroidManifest.xml`（权限、Activity、无 `configChanges`）。
- 并行阶段的架构/计划文档：`docs/engineering/FLAGSHIP_EXECUTION_PLAN.md`（阶段 B/E/F/G 的完成项与未完成项）；`docs/architecture/HOOK_RUNTIME.md`（INSTALLED≠ACTIVE、跨进程协议边界）；`docs/architecture/TIM_COMPATIBILITY_ENGINE.md`、`docs/architecture/CONFIGURATION_SYSTEM.md`。
- 历史设计：`docs/ui2/01-design-spec.md`、`02-feature-registry.md`、`03-wireframes.md`、`docs/UI_DESIGN_SYSTEM.md`、`docs/OPTIMIZATION_PHASE_B…F.md`、`docs/OPTIMIZATION_FINAL_REPORT.md`。

## 附录 B：本阶段仍需评审的开放决策

1. 8 分类的最终 id 与成员（特别是 `link_jump`、`off_relationship`、`profile_selectable` 的归属）；是否引入“主分类 + 标签”两层模型以减小迁移风险。
2. 健康聚合的“进程代际”是否随本阶段做遥测协议扩展，还是先用“最新证据优先”的短周期方案。
3. “已验证兼容”是否作为首页一级状态、以及签名无法读取时显示 `UNKNOWN` 还是 `PARTIAL`。
4. 脱敏导出的载体：仅剪贴板文本，还是纳入 JSON 文件/分享；是否保留“最近 5 次诊断”。
5. 卡片布局偏好是否立项；若立项，新增 prefs key 的备份 schema 采用 `schema=2` 还是 `schema=1` 的可选字段扩展。
6. 默认种子 `seed=0` 的统一方案（回退到 `#4B9B91` 语义，还是保留现有 `#397F76/#8BCBC1` 并修改文案/色块）。
7. 预设文案是否改为完全动态生成，以及是否把“将关闭 N 项”的明细也放进预览弹窗。
