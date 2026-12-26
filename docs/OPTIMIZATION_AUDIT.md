# BT7274 UI 2.0 优化 — Phase A 基线审计与规范冻结

基准：`dist/BT7274-UI2-v5.1.2.zip`（127 个文件）。审计时活动工程 `work/ui2_stage2/bt7274-ui20/` 与该 zip 逐文件 SHA-256 比对：**0 diff / 0 missing**。

## 1. 仓库 / 版本 / 构建

- Git：工作目录与父目录均无 `.git`（`fatal: not a git repository`），无分支/HEAD 可报告；以 v5.1.2 zip 作为唯一基线，通过文件对比控制改动，不创建提交。
- 项目版本：`versionCode 37`、`versionName 5.1.2`（`app/build.gradle.kts`）；`Telemetry.MODULE_VERSION = 5.1.2`；`applicationId com.bt7274`，compileSdk 35 / minSdk 26 / targetSdk 34；Kotlin 2.0.21 / AGP 8.7.3 / Gradle 8.11.1。
- 基线构建问题与修复：Gradle 初始因 `app/libs/` 缺少 `xposed-api-stub-1.5.jar`（`compileOnly(fileTree("libs"))`）编译失败；从原 v4 工程复制同一 stub jar 到 `app/libs/`，并将用户级损坏的 transform 缓存隔离为 `work/gradle_clean`（仅复用 `modules-2`）后：
  - `gradle.bat -p work\ui2_stage2\bt7274-ui20 --no-daemon --console=plain assembleRelease` → **BUILD SUCCESSFUL**（44 tasks），产物 `app/build/outputs/apk/release/app-release-unsigned.apk`（1,343,385 bytes）。
  - 手工无 Gradle 路径（已验证）：`scripts/build_bt7274_any.ps1` = Kotlin K2JVMCompiler(2.0.20) → aapt2 compile/link → jar → d8 → zipalign → kyokosama 签名；输出已签名 APK。
- 真机：Xiaomi 25102RKBEC / Android 17 / 1200×2608，serial `acf938d4`，adb 在线；TIM 4.1.0 (4050)；BT7274 已由用户手动安装 5.1.2 (37)，审计结束时已恢复为正式 5.1.2（无探测 Hook）。

## 2. 页面入口与实现位置（均在 `ui/MainActivity.kt`，4,820 行）

| 页面 | 入口 | 实现位置 |
|---|---|---|
| 首页 | `selectedDestination=0`，`buildBottomNavigation()` 五栏 | `renderDestination()` → `buildHomePage()` L411；`buildHomeTargetCard`/`buildHomeMetrics`/`buildPendingBanner`/`buildHomeOverviewCard`/`buildHomeQuickActions`/`buildHomeRecentCard` |
| 功能中心 | tab 1 | `buildFeaturesPage()` L725；搜索 EditText/filter chips/`buildModuleRow`/`renderDestination(1)` |
| 功能详情（子页） | 点击模块行/单开关→`renderModuleDetail(id)`，`detailModuleId`，隐藏顶栏与 Dock，`backButton{}` 返回 | `renderModuleDetail()` L993；`closeModuleDetail()`；`writeToggle`、`showRiskConfirm` |
| 规则中心 | tab 2 | `buildRulesPage()` L2506；应用规则卡/自定义规则 `commitPref`/URL 测试器 `RuleEngine.match` |
| 日志/运行诊断 | tab 3 | `buildDiagnosticsPage()` L3059；`buildDiagSummaryCard`、`buildHookHealthCard`、`runDiagnosis`、`buildEventList`、`buildLogFilterChips`、`moduleHealth` |
| 设置 | tab 4 | `buildSettingsPage()` L1352；`buildStyleSettingCard`/`buildThemeSettingCard`/`showAccentPickerDialog`/`buildBackupCard`/`buildPresetsCard`/`buildAboutCard`/`buildUpdateCard` |
| 群接龙工具（二级全屏页） | 首页快捷操作 `showSolitaireTool()` | `buildSolitairePage()`；`solitaireOpen` 时隐藏顶栏/Dock，`backButton{}` 返回 |

- 底部导航：`buildBottomNavigation()` L366，五项 LinearLayout 等宽 weight=1；`buildDock()`/`buildMiuixDock()`/`buildMaterialDock()` 为内容区悬浮快捷 Dock。
- 首页/设置共享 `buildTopBar()` L3861（品牌区）；`pageTitle()`、`stageSectionLabel()`、`stageTextButton()`、`pageScroll()` 为全局组件雏形。
- 返回键：`backButton()` L289（44dp FrameLayout + 22dp `ic_arrow_back`，`FrameLayout.LayoutParams(..., Gravity.CENTER)`，5.1.2 已修复居中问题）。

## 3. 设计与主题文件

- `ui/design/UiTokens.kt`（109 行）：Spacing 2/4/8/12/16/20/24/32/section28，Radius 12/14/20/24/28/999，Size iconSmall18/icon22/iconLarge26/touch48/nav76，TypeScale 12/13/15/16/20/24/30，Motion 100/180/260/300，Elevation 0/1/3/8；`UiPalette`（30 个语义色角色 + FALLBACK_SEED/FIXED_ERROR/WARNING/SUCCESS）。
- `ui/design/ThemeManager.kt`（110 行）：`isDark(colorMode)`；`resolve(context, dark, monetEnabled, seedColor)` → `ResolvedTheme`；API31+ Monet 读取 `system_accent1/2/3`；fallback 品牌种子 `#4B9B91`；`ACCENT_PRESETS` 5 色 + 自定义 Hex；error/warning/success 固定语义色；palette 全部由 ThemeManager 解析。
- 主题应用入口：`MainActivity.onCreate()` 先读 `colorMode`/`setTheme`，`applyPalette()` L3714 根据 `miuix`/`monet`/`themeSeed` 生成 `UiPalette` 并赋给 `primary/background/surface/...`；`buildTopBar()`/卡片/控件全部读这些字段；风格/颜色变更 `commit`+`recreate()`。
- 导航实现位置：见上表；`navigationBar` 添加到 root 底部（`-1 × wrap` + 左右 12dp/底部 10dp margin），页面在 `pageHost`（weight=1 ScrollView）；现状**没有 WindowInsets 处理**，未消费 padding（根 LinearLayout 无 fitsSystemWindows），依赖系统默认 decor 而非显式 insets。

## 4. 现有截图与设计文档

- 现有页面截图仅 3 个文件：`docs/assets/icon.png`、`screenshot-home.png`（5.0.0 首页）、`screenshot-settings.png`（Stage5 设置页）。Stage3–6 历史截图已按用户要求清理；**功能中心、功能详情、规则中心、日志诊断、群接龙、深浅色对比当前没有最新截图** → 后续各 Phase 在真机补拍并存 `docs/assets/opt-*.png`。
- 设计文档：`docs/ui2/README.md`、`01-design-spec.md`、`02-feature-registry.md`、`03-wireframes.md`、`feature-catalog.generated.md`、`feature-registry.draft.json`；`docs/UI_DESIGN_SYSTEM.md`、`docs/DEVELOPMENT.md`、`docs/RELEASE_5.1.2.md`、`docs/analysis.md`、`docs/TELEGRAM_GLASS_PLAN.md`。

## 5. Token 使用审计

| 项目 | 现状 | 结论 |
|---|---|---|
| `UiTokens` 引用 | MainActivity 仅 `import`（1 处，0 实际使用）；其他 Kotlin 文件 0 引用 | Token 文件存在但未接入实际布局，全部尺寸仍是 `dp()` 硬编码 |
| `dp()` 调用 | 444 处；`dpf()` 0 处（局部用 `dp(1).toFloat()` 等） | 尺寸散落；可按组件 helper 收敛，不改变视觉尺度 |
| 字号 | `textSize = <数字>` 198 处 | 同屏层级混用（如 25f/22f/24f/34f 标题并存）；需固定标题层级常量 |
| 圆角/背景 | `rounded(` 83 处 | 大卡片主要 20–24dp、hero 28dp、pill 999；局部 14/16/18/26 混用；可接受但需统一 helper |
| 硬编码颜色 | `Color.parseColor/Color.rgb/0xFF…` 25 处；语义色主要由 `ThemeManager` 提供 | `UiPalette.FIXED_*` 未被 ThemeManager 引用（ThemeManager 自己重复写了固定色）；`HeroRingsView` 为装饰性自绘画 | 
| 对话框 | `AlertDialog.Builder` 20 处 | 标题/按钮顺序/正文样式各自为政；需统一 helper（风险确认、破坏性确认、信息提示） |
| 页面结构 | MainActivity 4,820 行，页面/组件/工具全在同一个 Activity；helper 在文件后部 | 不推倒重写；通过新增 `ui/design`/`ui/components` 低风险 helper 逐步收敛，MainActivity 保留分派 |
| 弹窗/长内容 | 部分弹窗消息直接用长文本；备份/导入预览带 ScrollView 自定义 | 需检查长文本可滚动、按钮可达 |
| 空状态/真实数据 | 首页数字来自 FeatureRegistry/DiagnosticsStore；Hook 健康度基于 `appliedSnapshot`/hook 事件；心跳 150s 超时 | 方向正确，保留，不写死状态 |

## 6. 现状已知问题与体验差距（对照任务书）

1. **首页纵向臃肿**：`buildTopBar`（品牌 30dp 图标 + 24sp 标题 + 版本）、`pageTitle("控制中心", "BETTER TIM · CONTROL CENTER")`、`buildHomeTargetCard`、三指标、运行概览、快捷操作、最近动态，首屏到有效信息（概览/快捷操作）需滚动；英文副标题多。
2. **指标/文案混合**：`当前偏好已启用 38 / 41 项 · 配置状态不代表 Hook 已成功加载` 与心跳/模块上报连在 `stageDetail` 长段中，配置 vs 运行态界限不够清晰。
3. **首页概览/最近动态**：`buildHomeOverviewCard` 摘要 `maxLines=2` 需核验；最近动态取 events 最近 3 条，含 config 事件（可接受）；空状态存在但需核验文案。
4. **底部导航**：Dock 背景 `surface` 0.97 + `outline` 0.9 描边较重；选中态已有 primaryContainer/primary 三态一致；图标 21dp 不全是 Task 的 22/26 规范；标签 10.5sp 略小；无系统 insets 处理，存在手势区/三键导航遮挡风险。
5. **设置页**：风格切换卡片与主题卡并列、首屏视觉权重高；`Monet` 开启时主色调行仍可点击弹出色板（会误导，虽选择会关闭 Monet）；说明文字偏长（如页风卡两行解释 + 主题卡说明）；需验证选中值/预览/文案一致；`settingsActionButton`/卡片已统一圆角胶囊但分组风格仍多。
6. **功能中心**：搜索/7 分类/34 条目已实现；分类标题显示计数但口径需标明（模块数，不是配置项数）；详情信息已很全（机制/key/风险/依赖/生效方式/真实健康度），但大卡片和文本层级可统一；需确认所有 33 模块/41 开关可搜索到。
7. **规则中心**：`RuleEngine` 共享已满足；需检查应用规则/自定义规则/测试器分区、优先级说明、添加编辑删除启停是否完整（现有自定义规则支持新增/删除/编辑/清除，**没有独立启停开关**；可评估加“启用/停用”而不改 key 格式/兼容性）；错误原因与修复提示已有部分；URL 测试器结果与 `LinkRouter` provider resolve 已一致（5.1.1 修复）。
8. **日志诊断**：事件 kind: init/hook/config，status: INSTALLED/MISS/ERROR/INFO/CHANGE；**没有 SKIPPED 类型**（当前关闭的模块不上报为 SKIPPED，健康度标“已关闭”），任务要求“关闭导致 SKIPPED 不统计故障”；需确认是否补 SKIPPED 语义而不改遥测协议。筛选 chips 有 全部/初始化/成功/MISS/异常/配置变更，**无搜索框**；无“复制诊断报告”按钮；清空事件有确认？需核验（`buildEventList` section action `清空日志` 可能直接清空）；事件详情弹窗需可滚动/完整摘要。
9. **图标/对齐**：5.1.2 已修复 24 个 vector 方块（透明边界框误填充）与 `backButton`/`iconTile` 居中、Dock 标签居中；需逐页深/浅色截图复核。
10. **动效**：目前无自定义动画，仅切换/重建；`UiTokens.Motion` 未使用；任务不要求大量动画，可做轻量水波纹/按下态（`selectableItemBackground`/RippleDrawable），不新增持续动画。
11. **Insets**：未处理 `WindowInsetsCompat`/系统栏高度；需实现根布局/滚动底 padding/Dock 与手势区域适配；注意 targetSdk 34/enforced edge-to-edge? 当前 `Theme_Material_NoActionBar` 非 edge-to-edge，仍应显式处理 cutout/手势。

## 7. 明确不修改的核心逻辑清单

- `Config.kt`（41 个 key、默认值、字段类型、`snapshot()`）、`ConfigProvider.kt`（report/resolve 协议）、`Telemetry.kt`（MODULE_VERSION、事件/心跳格式）、`HookEntry.kt`（Hook 注册顺序与开关门控）、各 `hooks/*.kt` 的 Hook 行为（除为 UI 一致性必要的只读接口，不在此次 UI 优化内更改）。
- `ui/data/FeatureRegistry.kt`：33 模块/41 开关的 id/title/key/defaultOn/risk/dependsOn/category 等数据不变。
- `rules/RuleEngine.kt` 的匹配/校验语法与顺序、`LinkRouter.kt` 的跳转行为不变；`backup/BackupManager.kt` schema=1 字段/兼容性不变；`diagnostics/DiagnosticsStore.kt` 存储 key/事件结构不变；`update/GitHubUpdater.kt` 更新机制不变；`Changelog.kt` 已有条目保留（仅可追加）。
- 允许改动：`ui/MainActivity.kt` UI 构建/主题应用/组件 helper、新增 `ui/components`/`ui/design` 纯 UI 代码、`ui/design/UiTokens.kt`/`ThemeManager.kt`（仅扩展 token/语义角色，保持 palette 字段与现值兼容）、资源 drawable（仅新增/修复视觉资源）、docs 与构建配置（修补 Gradle stub/签名流程）。

## 8. 预计修改文件清单

- `app/src/main/java/com/bt7274/ui/MainActivity.kt`：页面头部/首页/导航/各页面布局与弹窗按阶段精修；新增共享 helper 调用。
- `app/src/main/java/com/bt7274/ui/design/UiTokens.kt`：接入实际使用（尺寸/字号/圆角/动效常量；可补充语义别名，不改已有字段）。
- `app/src/main/java/com/bt7274/ui/design/ThemeManager.kt`：固定语义色引用 `UiPalette.FIXED_*`；必要时补充容器色（保持现有字段/构造兼容）；不改 Monet/种子算法。
- 新增 `ui/components/` 或纯函数 helper（若拆分）：统一 Section/Row/Badge/Dialog/Insets；不在 Phase B 一次性搬迁全部页面。
- `app/src/main/AndroidManifest.xml` / `res/*`：仅在需要 Insets/主题适配/图标资源时改；不动权限与组件导出。
- `app/build.gradle.kts`：仅版本号随阶段/最终交付递增（5.2.x）；不增加 Compose/AndroidX UI。
- `app/libs/xposed-api-stub-1.5.jar`：补齐 Gradle 编译期 stub（Phase A 构建修复）。
- `docs/OPTIMIZATION_*.md`、`docs/assets/opt-*.png`：各阶段修改清单/构建/截图记录。

## 9. 分阶段计划与验收

- **Phase B**：压缩全局顶栏/首页品牌区与目标卡；首页指标/运行态分组、概览摘要截断、最近动态空态；底部导航减重与统一选中态、图标光学尺寸；处理 Insets/手势遮挡；深/浅色首页截图 + Monet 关键截图。
- **Phase C**：功能中心分类计数口径/搜索/单开关行触控、详情分组与状态分离、风险确认文案；全部 33/41 可发现性测试。
- **Phase D**：规则中心分区/优先级/校验/冲突提示/URL 测试器一致；自定义规则可加启停（兼容原格式）需评估。
- **Phase E**：事件 SKIPPED 语义（不改遥测协议）、健康度/心跳断言、事件搜索、清空确认、复制诊断报告（不含敏感数据）、空态说明。
- **Phase F**：设置页层级/文案/Monet 色板禁用逻辑、备份预览/风险/长内容、更新/关于/预设统一；全页深/浅色回归。
- **Phase G**：Gradle 完整构建 + 手工签名构建；Manifest/资源/依赖/混淆检查；配置 key/默认值/注册表/顺序快照比对；回归链接跳转/防撤回/小程序/更新/日志/备份；截图五个主页 + ≥2 详情 + 高风险弹窗；交付 zip/apk/报告。
