# BT7274 配置系统、依赖与预设设计（阶段 C）

> **文档状态：设计稿（现状核对 + 阶段 C 建议）。** 当前工作树已有并行落地的纯逻辑种子 `config/ConfigCompatibility.kt` 与 `compat/TimCompatibility.kt`（见 §1.6）；其中 TIM 环境引擎已用于首页 TIM 目标卡与诊断页 `runDiagnosis()`，`ConfigCompatibility` 已用于诊断页的显式依赖检查、预设 `applyPreset` 和备份导入 `planBackup/applyBackup` 的依赖归一化（命中父依赖缺失的子项会被关闭且预览提示）；Hook 安装链路已在 `Application.attachBaseContext` 后接入经认证的 Provider 布尔快照同步（修复 Android 17 / LSPosed 新管理器偏好重定向），但 `BackupManager.parse` 本身与配置迁移完整管线尚未接入。除明确标注“现状”及 §1.6 的内容外，本文的统一 `ConfigCatalog`/类型校验器、完整预设管线、六预设、用户自定义、迁移与回滚、批量变更记录均为**建议，尚未实现**；本次只新增本文件，不修改源码、现有文档、测试或构建文件。
>
> - 仓库：`work/ui2_stage2/bt7274-ui20`
> - 分支：`round3/engineering-excellence`（HEAD `4198625`；行号按撰写时当前工作树核对）
> - 源码路径约定：下文 `Config.kt` 等源码文件均位于 `app/src/main/java/com/bt7274/`；文档文件位于仓库根目录下 `docs/`。
> - 计数口径：文档基线为 **34 个 Hook 模块 / 42 个布尔开关 / 3 个链接字符串**；后续并行新增 `no_seq_hint`/`noSeqHint` 与 `exact_unread_count`/`exactUnreadCount` 后当前为 **36 个模块 / 44 个布尔开关**（原有 42 key 未改名/删除）。`docs/ROUND3_STAGE1_AUDIT.md` 的 33/41 是更早快照，不当作现状；正文表格按 34/42 基线说明，新增项按此注记理解。
> - Android 17 真机补充（2026-12-29）：LSPosed 新管理器将 App 偏好重定向到 apexdata，TIM 内 `XSharedPreferences` 读到默认值（38/44）；修复 `a49284a` 由 `ConfigProvider` 新增受同一认证策略保护的只读 `config` 方法返回 44 个布尔开关，`HookEntry` 先同步再安装。真机 `providerConfig=true`、快照 41/44、`exact_unread_count` ACTIVE；详见 `docs/testing/DEVICE_VERIFICATION_2026-12-29.md`。

---

## 0. 结论摘要

| 能力 | 当前实现（证据） | 阶段 C 结论（未实现部分均为设计） |
|---|---|---|
| 键集合 | `Config.kt:17-81` 定义 42 个布尔字段和 3 个链接字符串；`Config.snapshot()` 返回 42 项（`Config.kt:84-128`）；`FeatureRegistry.kt:373-668` 有 42 个 `ToggleSpec`，另有 34 个 `ModuleSpec`（`63-371`） | **冻结 45 个 key 的字面名称与含义**；新增只允许追加，不改名、不删除旧 key |
| 定义来源 | 功能元数据主要在 `FeatureRegistry`；但 `Config.kt` 与 `FeatureRegistry.defaultOn` 各写一份默认值；非功能键（外观、`autoUpdate`、链接）散落在 `BackupManager`/`MainActivity` | 以 `FeatureRegistry` 为功能开关唯一元数据源，新增**派生的** `ConfigCatalog` 联合非功能键；不新建第二份 42 项注册表 |
| 类型校验 | `Config.init` 逐个调用 `getBoolean/getString`，整体包在一个 `try`（`Config.kt:132-184`）；备份解析只做有限 JSON 类型/枚举校验（`BackupManager.kt:73-135`） | 增加纯 Kotlin 的定义/类型/取值校验；所有导入、预设、自定义、迁移共用同一个校验器 |
| 依赖与冲突 | `FeatureRegistry` 仅有 `dependsOn` 父项标记和 UI 置灰/生效判定（`FeatureRegistry.kt:686-697`）；并行新增的 `ConfigCompatibility.kt` 已提供 `ConflictLevel/EvidenceLevel/FeatureRelation/ConfigFinding` 及纯逻辑依赖/关系评估（`ConfigCompatibility.kt:11-82`，5 个 JVM 测试）；**未接入 UI/备份/预设，生产关系表为空** | 复用 `ConfigCompatibility` 与 `FeatureRegistry`，派生依赖图并接入导入/预设；完成证据化规则目录与版本化集成，不新建第二套 finding 模型 |
| 环境/TIM 版本 | 并行新增 `TimCompatibilityEngine`/`TimEnvironmentDetector` 纯逻辑与探测（`TimCompatibility.kt`、`TimEnvironmentDetector.kt`，5 个测试），**已用于首页目标卡与诊断页 `runDiagnosis`，尚未接入预设/导入/BackupManager/HookEntry** | 复用该引擎输出 `SUPPORTED/UNVERIFIED/UNSUPPORTED`；预设/导入按证据映射等级；未知版本与签名只标未验证，不冒充兼容 |
| 版本与迁移 | 备份 `SCHEMA=1`，`schema` 必须精确相等，否则报错（`BackupManager.kt:19,73-77`）；无迁移器；`appVersion` 仅供展示 | 保持 schema 1 永久可读；新增显式迁移链与版本元数据；带快照再迁移 |
| 导入导出 | 导出 42 开关 + 3 链接 + 外观 + `autoUpdate`；导入有 512 KiB 读取上限、差异预览、高风险二次确认（`MainActivity.kt:1787-1978`）；无依赖/冲突/版本校验、无回滚 | 在现有导出格式上增加解析管线、问题清单、显式确认、提交失败检测和回滚快照 |
| 配置预设 | 只有 `minimal/daily/full` 三个按钮，按 `defaultOn && LOW` 及分类筛选（`MainActivity.kt:1981-1988,2009`）；无六个预设、无自定义、无预设校验器 | **默认体验、轻量增强、消息增强、群聊增强、完整增强、用户自定义**六入口；一律走同一依赖/冲突/环境安全检查 |
| 异常恢复 | `Config.init` 一个宽 `try`；导入/预设忽略 `commit()` 返回值且没有回滚（`MainActivity.kt:1949,2077`） | 应用前快照；逐 key 校验；提交结果检查；失败/回滚可审计；读取失败不混用半份配置 |
| 变更记录 | `changes_json` 最多 100 条（`DiagnosticsStore.kt:20-21,52-59`）；只记录部分按键写入；外观/`autoUpdate` 的普通修改没有记录 | 批量 `applyId`、来源、前后值、结果统一记录；保留旧 `changes_json` 结构兼容 |
| 预设/导入安全 | 预设排除 HIGH 风险项、`full` 对 MEDIUM 项二次确认；导入的高风险/副作用开启项走二次确认（`MainActivity.kt:1918-1936,2002,2042`） | 保留这些保护，但不再依赖散落在 UI 的条件；让校验器输出结构化问题并阻断 `CONFLICT/BLOCKED` |

**核心判断：** 现有 42+3 键、`FeatureRegistry`、备份 schema=1 和差异预览已经是可用基础；阶段 C 应做的是在这些基础之上加“一个校验器 + 一个应用服务 + 一个证据化的规则表”，而不是重写配置格式或替换注册表。

---

## 1. 现状基线（代码事实）

### 1.1 键、默认值和当前计数

- **布尔键**：`Config.kt:17-81` 中 `@Volatile var` 布尔字段共 42 个；`Config.snapshot()` 在 `Config.kt:84-128` 明确列出同名 42 项，供 TIM 进程上报已加载快照使用。
- **链接字符串**：`linkPkgBili`、`linkPkgXhs`、`linkOpenRules`，默认空串（`Config.kt:78-81`）；本地读取见 `Config.kt:179-181`，跨进程读取见 `ConfigProvider.kt:74-81`。
- **FeatureRegistry**：头部注释称 34 个 Hook 安装模块 + 42 个布尔开关、`debugLog` 不绑定 Hook（`FeatureRegistry.kt:5-10`）；实际 `modules` 列表位于 `FeatureRegistry.kt:63-371`，`toggles` 列表位于 `373-668`，独立展示项 `standaloneEntry` 在 `737-745`。UI、备份、Provider 的配置键白名单均从这里取。
- **默认值分布**：布尔默认值同时写在 `Config.kt` 字段初始化值和 `FeatureRegistry.ToggleSpec.defaultOn` 中。本次只读逐项比对，42 个布尔默认值目前完全一致；但这是人工/脚本核对，不是仓内自动测试（参见 §8）。
- **当前默认关闭的 4 项**：`spoofAppId`（HIGH、warning，`FeatureRegistry.kt:388-394`）、`disableBigEmoji`（LOW，`FeatureRegistry.kt:458-464`）、`hideQZoneVipTip`（MEDIUM、warning，`FeatureRegistry.kt:563-569`）、`channelProxyBlock`（HIGH、warning，`FeatureRegistry.kt:647-653`）。其余 38 项 `defaultOn=true` 且为 LOW。
- **风险/警告标记**：`warning=true` 的 3 项为 `spoofAppId`、`hideQZoneVipTip`、`channelProxyBlock`。`risk` 枚举只有 LOW/MEDIUM/HIGH（`FeatureRegistry.kt:19`），现有 `ToggleSpec` 没有每功能兼容版本字段（并行新增的兼容引擎见 §1.6）。
- **同一 SharedPreferences 中的其他键**：外观 `uiStyle`、`colorMode`、`monet`、`themeSeed`，更新 `autoUpdate` 等不在 42 个 FeatureRegistry 布尔键内；它们由备份白名单单独列出（`BackupManager.kt:21-28,51-59`），其中按键名在 `MainActivity` 中也有硬编码读写。它们属于本次统一配置管理范围，但不是 42 个功能开关的一部分。

**冻结的兼容性红线：**

1. 42 个布尔 key 的名称和默认语义不改名、不删除（完整清单见附录 A）；3 个链接 key 不改名、不删除。
2. 现有 `bt7274` SharedPreferences 文件仍是唯一功能开关/链接配置源；`Config.kt` 字段及 `Config.snapshot()` 的键集合必须持续等于 `FeatureRegistry.toggles` 的键集合。
3. 备份 `schema=1` 的读取兼容必须保留；不能要求用户先清空 prefs 或重新导入。
4. TIM 进程启动读取链路（`XSharedPreferences` 启动读取 + `ConfigProvider.link` 实时同步）不能被模块 App 的迁移/写入流程阻塞。

### 1.2 当前读写链路

```
模块 App 进程（MainActivity / BackupManager）
  └─ Config.edit(ctx) → SharedPreferences("bt7274")，commit()/apply()
        ├─ 布尔开关：FeatureRegistry.toggles + Config.kt 默认值
        ├─ 链接字符串：linkPkgBili/Xhs/OpenRules
        └─ 外观/更新：uiStyle/colorMode/monet/themeSeed/autoUpdate
                    │
                    │ XSharedPreferences / ContentProvider("com.bt7274.config")
                    ▼
TIM 进程（HookEntry / Config / LinkRouter）
  ├─ Config.init()  ← XSharedPreferences 启动读取
  ├─ Config.snapshot() → Telemetry.reportApplied() → ConfigProvider.report → DiagnosticsStore
  ├─ LinkRouter.ensureConfig() → Config.syncLinkConfig() → ConfigProvider.link（约 1.5s 节流）
  └─ HookEntry 条件安装各 Hook
```

证据：

- App 侧写入口：`Config.kt:207-210` 的 `edit(ctx)`；UI 的布尔写入统一经过 `MainActivity.kt:2559-2568` 的 `setTogglePreference`，导入/预设则批量写 prefs（见 §1.4）。
- TIM 侧启动读取：`HookEntry.kt:60-63` 调 `Config.init(null)` 后立即 `Telemetry.reportApplied(Config.snapshot())`；`Config.kt:132-184` 从 `XSharedPreferences("com.bt7274", PREFS)` 读取 42 bool + 3 string。
- 链接跨进程同步：`Config.kt:194-205` 调 `content://com.bt7274.config` 的 `link`；Provider 的 `handleLink` 在 `ConfigProvider.kt:74-81` 直接读同名 prefs 的三个字符串；`LinkRouter.kt:29-41` 负责节流与回退。
- Provider 方法仅 `link/resolve/report`，调用前过身份策略（`ConfigProvider.kt:53-71`）；没有重新开放 `bool` 等未授权配置读取接口。

### 1.3 当前已有校验与完整性保护

| 保护 | 现状 | 证据 |
|---|---|---|
| Provider 报告键白名单 | `ConfigProvider` 从 `FeatureRegistry.toggles` 和 `modules` 构造校验器；`knownConfigKeys = toggleKeys + LINK_KEYS` | `ConfigProvider.kt:26-49` |
| `applied` 快照完整性 | `applied.toggles` 只允许已知 toggle key，值必须是 Boolean，并且键集合必须与当前 `toggleKeys` **完全相等**；未知键/缺键/错类型均拒绝 | `TelemetryPayloadValidator.kt:187-203` |
| 备份 JSON 校验 | 仅接受 `schema==1`、`app=="BT7274"`；只解析白名单 section；未知 key 收集，错类型/枚举值收集错误并跳过 | `BackupManager.kt:73-135` |
| 高风险/副作用确认 | 备份中 `true` 且 `warning || risk!=LOW` 的开关进入二次确认；HIGH 有额外提示 | `BackupManager.kt:138-140`；`MainActivity.kt:1867-1936` |
| 预设静态过滤 | `presetOnKeys` 只取 `defaultOn && risk==LOW`（`minimal` 再限定 message/ui_clean）；HIGH 不会被选中 | `MainActivity.kt:1981-1988,2002` |
| 规则格式校验 | `RuleEngine.validatePackage`、`parseExtraRules` 校验包名/域名/自定义行；诊断页汇总规则问题 | `RuleEngine.kt:53-110`；`MainActivity.kt:3515-3524` |
| TIM 版本诊断 | 全局目标版本；匹配失败给 WARN，不阻止 Hook 安装 | `FeatureRegistry.kt:13-17`；`MainActivity.kt:3479-3492` |

**当前主链路仍缺少的校验：**

- 没有统一的 `ConfigDefinition/Catalog` 来同时覆盖功能开关、链接、外观和更新设置；
- 旧 UI/备份/预设链路没有跨 key 的依赖闭合校验、互斥/冲突规则执行，也没有接入每功能的环境/版本检查（并行新增的纯逻辑种子见 §1.6，尚未接线）；
- 备份导入不调用 `RuleEngine`/依赖图/版本检查，也不验证 42 项是否齐全；
- 预设只靠 `defaultOn/LOW/category` 过滤，不显式检查 `dependsOn`、冲突或 TIM 版本；
- 后续并行工作已新增 `FeatureRegistrySanityTest`（6 项），覆盖当前 36/44 计数、id/key 唯一、分类与双向引用、依赖存在且无环、默认关闭项与 HIGH 风险默认关闭、standaloneEntry 契约；仍不覆盖备份/导入、预设 UI 行为或迁移/回滚集成。

### 1.4 导入/导出、预设与变更记录现状

#### 导入/导出

- 导出格式固定为 `app/schema/appVersion/exportedAt/toggles/linkRules/appearance/settings`（`BackupManager.kt:43-70`）；`toggles` 遍历 `FeatureRegistry.toggles`，因此当前会导出 42 项（尽管类注释仍写 “41 个”，见 `BackupManager.kt:9-16`）。不包含诊断事件、心跳、applied 快照、安装包、账号、票据、Cookie、设备标识或运行态数据。
- 导入读取限制为 512×1024 个字符量（`MainActivity.kt:1801-1815`，按字符计数而非精确 UTF-8 字节数），随后调用 `BackupManager.parse`（`1816-1821`）。只有 JSON 无效、`schema` 不支持、`app` 不符才算顶层失败；某字段错类型会被收集到 `typeErrors` 后继续导入。
- 差异预览在 `MainActivity.kt:1835-1916` 生成；提交写入 `MainActivity.kt:1937-1977`。`applyBackup` 用一次 `Editor.commit()` 写入解析出的值（`1938-1950`），但没有检查 `commit()` 的 Boolean 返回值，也没有写前快照/回滚路径；导入时只记录实际变化的 toggle 和 link 配置（`1951-1963`），外观/`autoUpdate` 的变化不会进入配置变更历史。
- 链接包名/自定义规则的语义校验不在 `BackupManager.parse` 中；格式错误的值可由备份直接写入，只在规则中心/诊断页事后显示（`MainActivity.kt:3515-3524`）。

#### 当前预设

- UI 只有 `minimal`（极简）、`daily`（日常）、`full`（完整增强）三个按钮（`MainActivity.kt:2009`）。
- `presetOnKeys`：`daily`/`full` 都取 `defaultOn && LOW` 的 38 项；`minimal` 取 `message + ui_clean` 分类中 `defaultOn && LOW` 的 18 项（`MainActivity.kt:1981-1988`）。
- `full` 的额外项只有 `hideQZoneVipTip`（MEDIUM，二次确认后开启），HIGH 仍保持关闭（`MainActivity.kt:2024-2030,2059-2066`）。
- `applyPreset` 对 42 项全部写入目标值（`MainActivity.kt:2073-2078`），不修改链接/外观/`autoUpdate`，但没有统一的依赖/冲突/版本校验、没有回滚、也不检查 `commit()` 返回值。
- 当前文案 `MainActivity.kt:2033` 写“三个默认关闭项”，当前工作树实际有四个默认关闭项（含 `disableBigEmoji`）；这是文案漂移，不是功能开关被自动修改。

#### 变更记录

- `DiagnosticsStore` 的独立 `changes_json` 限 100 条（`DiagnosticsStore.kt:20-21,52-59`）；旧数据可从事件环回退恢复（`151-160`）。
- `recordConfigChange` 记录 `ts/key/message/source`，消息是“label：before → after”的截断字符串（`DiagnosticsStore.kt:180-191`）；来源值目前使用 `ui`、`preset`、`import`。
- 布尔切换统一记录（`MainActivity.kt:2559-2568`）；链接规则经 `commitPref` 记录（`2530-2544`）；预设和导入分别在 `MainActivity.kt:2079-2084,1951-1963` 记录。
- 外观（`uiStyle`、`colorMode`、`monet`、`themeSeed`）和 `autoUpdate` 的普通 UI 修改直接写 prefs，没有调用 `recordConfigChange`（例如 `MainActivity.kt:1545-1548,1585-1588,4092-4098,4706-4722`）。因此变更历史不是“全部配置变更”的完整账本。

### 1.5 与旧审计文档的关系

- `docs/ROUND2_FINAL_VERIFICATION.md:5,130,164` 确认 Round 2 未修改 Config key/默认值/备份格式，且回退无需 prefs 迁移；这是阶段 C 必须保持的兼容性基线。
- `docs/ROUND3_STAGE1_AUDIT.md:545-552` 的“33 模块/41 开关”是较早工作树快照；文档基线为 34/42，后续新增 `no_seq_hint`/`exact_unread_count` 后当前为 36/44。后续已补 `FeatureRegistrySanityTest`（6 项）；备份/导入、预设 UI 行为仍缺少自动化集成测试。
- 当前文件里仍有几处旧计数注释：`BackupManager.kt:12`（“41 个”）、`ConfigProvider.kt:34`（“41 个已知开关”）、`DiagnosticsStore.kt:33`（“41 项布尔值”）。本文件不修改这些源码注释，只把它们列为阶段 C 的文档/校验漂移风险。

### 1.6 已落地的纯策略与接线边界（ConfigCompatibility 未接入主链路；TimCompatibility 仅接首页展示）

**状态结论：** `config/ConfigCompatibility.kt` 与 `ConfigCompatibilityTest.kt`（7 项）**已存在，并已接入诊断页 `runDiagnosis()` 的显式依赖检查、预设 `applyPreset()` 及备份导入 `planBackup/applyBackup` 的依赖归一化（只关闭父依赖缺失的子项，不自动开父项）；`BackupManager.parse` 本身与配置迁移完整管线尚未接入**；`compat/TimCompatibility.kt`、`TimEnvironmentDetector.kt` 与 `TimCompatibilityTest.kt`（5 项）已接入首页目标卡和诊断页，尚未接入备份/预设/Hook 门禁/跨进程兼容报告。不能误写成“全部尚未落地”，也不能写成“已经端到端生效”。

在本次文档撰写期间，工作树中并行新增了以下纯逻辑/测试文件；它们属于当前可核对的实现。本节短名对应的路径是：`ConfigCompatibility.kt` → `config/ConfigCompatibility.kt`，`ConfigCompatibilityTest.kt` → `app/src/test/java/com/bt7274/config/ConfigCompatibilityTest.kt`；`TimCompatibility.kt`/`TimEnvironmentDetector.kt` → `compat/…`，`TimCompatibilityTest.kt` → `app/src/test/java/com/bt7274/compat/TimCompatibilityTest.kt`。

#### `config/ConfigCompatibility.kt`（依赖/关系纯逻辑）

- 定义了 `ConflictLevel { INFO, WARNING, CONFLICT, BLOCKED }`、`EvidenceLevel { VERIFIED, POTENTIAL }`（`ConfigCompatibility.kt:11-13`）；`POTENTIAL` 注释明确“不作为强制禁用依据”（`ConfigCompatibility.kt:8-9`）。
- `FeatureRelation(id, requiredKeys, level, evidence, message)`（`15-21`）与 `ConfigFinding(id, level, evidence, keys, message)`（`23-29`）。
- `detectDependencyViolations(enabled, dependencies)`：对所有传入依赖检查启用子项的父项，缺少的父项返回 **`BLOCKED`、`VERIFIED`**，并支持一次报告多个缺失父项（`36-57`）；`evaluateRelations` 仅在 `requiredKeys` 全部为 true 时返回对应 relation 的 finding（`60-75`）；`evaluate` 合并两者（`77-82`）。
- 对应 `app/src/test/java/com/bt7274/config/ConfigCompatibilityTest.kt` 当前有 7 个测试：缺失父项为 BLOCKED/VERIFIED、父开子关无 finding、多父全部列出、POTENTIAL 关系示例、dependency+relation 合并、`enforceDependencies` 不自动开父项、链式依赖收敛。
- 该测试的 POTENTIAL 示例使用了一个**仅存在于测试夹具的** `exactUnreadCount`（`ConfigCompatibilityTest.kt:37-54`）；生产 `FeatureRegistry` 当前没有这个 key，也没有生产关系表。这正是“`hideTabUnread` 与未来精确未读数只能作为潜在/设计预留”的代码化隔离例子，见 §3.3、§4.2。

#### `compat/TimCompatibility.kt` 与 `compat/TimEnvironmentDetector.kt`（TIM 环境纯逻辑/探测）

- `TimSupportStatus { SUPPORTED, PARTIAL, UNSUPPORTED }`、`FeatureCompatibilityState { SUPPORTED, UNVERIFIED, UNSUPPORTED }`（`TimCompatibility.kt:12-14`）；`TimEnvironment` 保存包名、versionName/Code、签名摘要、Android SDK、进程名（`16-23`）。
- `TimCompatibilityEngine` 常量固定目标包 `com.tencent.tim`、已验证版本 `4.1.0`/`4050`、最低 Android SDK 26（`46-50`）；`evaluate` 仅在包名、Android SDK、versionName+versionCode 完全匹配且唯一签名为 `ProviderAccessPolicy.TIM_SIGNER_SHA256` 时返回 `SUPPORTED`，同名错版本/缺签名返回 `UNSUPPORTED`，版本相符但签名未证实返回 `PARTIAL`（`55-76`）。
- `FeatureTarget(moduleId, supportedVersionCodes={4050}, minAndroidSdk=26)`（`34-38`）；`evaluateFeature` 将全局 `PARTIAL` 映射为 `UNVERIFIED`，版本/SDK 不满足映射为 `UNSUPPORTED`（`78-94`）。当前没有生产代码为各模块传入差异化的显式证据，默认意味着“只承认 4.1.0/4050 + SDK≥26”。
- `TimEnvironmentDetector.detect` 在 Android 侧读取包信息与签名（API 28+ `GET_SIGNING_CERTIFICATES`，旧 API `GET_SIGNATURES`），任何读取异常返回空值/空签名让引擎 fail-closed（`TimEnvironmentDetector.kt:13-56`）。
- 对应 `app/src/test/java/com/bt7274/compat/TimCompatibilityTest.kt` 当前有 5 个测试（`9-80`），覆盖官方环境、错包/低 SDK、其他版本/仅 name 匹配、签名错误/多签名/大小写、按功能版本/SDK 判定。

#### 接线状态与边界

- 截止本次只读核对：`ConfigCompatibility` 在自身包外**没有调用方**；`TimCompatibilityEngine`/`TimEnvironmentDetector` 已在 `MainActivity.buildHomeTargetCard` 中调用（import 于 `MainActivity.kt:27-28`，调用/状态文案约 `MainActivity.kt:445-470`），只用于首页 TIM 目标卡的状态 pill（已验证/签名未验证/版本未验证等）。
- 但 `ConfigCompatibility` 仍未接入 `MainActivity`/`BackupManager`/预设；TIM 环境引擎也尚未接入 `runDiagnosis`（该函数仍使用旧版本匹配，约 `MainActivity.kt:3479-3491`）、`HookEntry`（无版本门禁）、`BackupManager` 或预设。因此备份/预设不会自动跑这些校验，HookEntry 也不会因引擎返回 UNSUPPORTED 而跳过安装。
- `ConfigCompatibility` 的 `BLOCKED`（缺失父项）语义与旧 UI 的“禁用子项、子值保留”尚未统一；集成时应选择唯一语义并让 UI 显示可修复的 resolution，而不是产生两套相互矛盾的等级。本文后续按现有 `ConfigCompatibility` 的 `BLOCKED/VERIFIED` 记录依赖违规，不再另造一个 `CONFLICT` 等级定义。
- 这些新文件的最终归属/提交由并行实现任务决定；本文件只把它们视为当前工作树的现状证据，不修改其代码。

---

## 2. 统一配置管理设计（阶段 C 目标；下列新增结构尚未实现）

### 2.1 组件与单一事实源

```
FeatureRegistry（现有；功能开关、风险、默认、category、module、dependsOn）
       │ 派生
       ├──> ConfigCatalog：功能键视图 + 仅 3 个链接键 + 外观/更新键的小型非功能定义
       │        （不复制 42 个功能键的清单）
       ├──> DependencyGraph / ConflictRules（复用 config/ConfigCompatibility.kt）
       ├──> 功能 -> compat/FeatureTarget 映射（复用 TimCompatibilityEngine）
       │
       └──> ConfigValidator（纯 Kotlin，无 Android 框架依赖）
                     │
                ConfigPlan（变更、自动补齐父项、问题清单、预检结果）
                     │
               ConfigApplyService（仅模块 App 进程写 prefs）
                  ├─ 快照/回滚文件
                  ├─ commit + 结果检查
                  └─ DiagnosticsStore 批量变更记录

导入：BackupManager.parse → BackupMigrator → ConfigValidator
预设/自定义：PresetCatalog.resolve → ConfigValidator
TIM 运行态：Config.kt 读取同一 prefs；FeatureRegistry 仍是安装条件元数据
```

设计要点：

1. **复用现有 `FeatureRegistry`**：42 个功能的 key、title、summary、risk、warning、defaultOn、categoryId、moduleId、dependsOn、applyMode 全部继续以 `FeatureRegistry.ToggleSpec` 为准；只在 `ToggleSpec` 末尾增加可选的依赖/环境元数据（带默认值，不改变现有构造参数），并在 `FeatureRegistry` 内增加规则表。禁止新建另一份 42 项 `List<ToggleSpec>` 或第二套功能 id 映射。
2. **只给不在注册表中的键补小型定义**：`ConfigCatalog` 为 3 个链接键、4 个外观键、`autoUpdate` 提供 `ConfigDef`；这些定义共享现有字符串常量（建议将 `BackupManager.KEY_*` 与 `Config` 的 prefs 名提升为只读常量，字面值不变），不把 42 个布尔键重列一遍。
3. **纯逻辑与 Android 边界分离**：校验器、依赖图、预设/迁移器都接受普通 Map/Kotlin 数据类型，便于在现有 JVM 单元测试环境运行；只有 `ConfigApplyService`、`SharedPreferences`、SAF 导入导出接触 Android API。
4. **单向写入口**：所有用户动作（单个 toggle、规则编辑、导入、预设、自定义、迁移回滚）都通过 App 进程的应用服务写入；TIM 进程只读（`Config.init`/`syncLinkConfig`），Provider 仅保留现有 `link/resolve/report`，不新增可写配置方法。
5. **复用已落地的纯逻辑类型**：不新建与 `ConfigCompatibility.kt` 平行的 `Severity`/`EvidenceLevel`/finding 模型；直接复用 `ConflictLevel`、`EvidenceLevel`、`FeatureRelation`、`ConfigFinding`、`TimEnvironment`、`FeatureTarget`、`FeatureEvaluation` 等类型。需要 `resolution`/证据来源补充时，优先做可选字段扩展并同步测试，避免两套等级语义。

### 2.2 建议的数据结构与接口

```kotlin
enum class ConfigValueType { BOOLEAN, STRING, INT }
enum class ConfigDomain { FEATURE, LINK_RULE, APPEARANCE, SETTINGS }

// 以下为新增结构建议；由 FeatureRegistry.ToggleSpec 派生功能项，
// 仅链接/外观/更新等非功能键单独列少量定义。
data class ConfigDef(
    val key: String,                       // 现有 key 字面值，禁止改名/删除
    val type: ConfigValueType,
    val defaultValue: Any,                 // Boolean / String / Int
    val domain: ConfigDomain,
    val exportable: Boolean = true,
    val applyMode: FeatureRegistry.ApplyMode,
    val maxLength: Int? = null             // 字符串建议上限；现有值超限时仅告警
)

// 复用现有 com.bt7274.config.ConflictLevel / EvidenceLevel / ConfigFinding / FeatureRelation
// 复用现有 com.bt7274.compat.TimEnvironment / FeatureTarget / FeatureEvaluation
// 必需依赖仍来自 FeatureRegistry.toggles[].dependsOn。
// 仅“可选激活条件”（如 spoofOnlyOutsideAuth 需要 spoofAppId）需要补充元数据：
data class OptionalActivation(
    val childKey: String,
    val requiredOtherKey: String,
    val note: String
)

// 可放入 FeatureRegistry 的单一关系表；finding 仍复用 ConfigCompatibility.evaluateRelations
// 额外补充“resolution”时，建议给 ConfigFinding 增加可选字段，而不是复制 finding 类：
data class ConflictRule(
    val id: String,
    val keys: Set<String>,                 // 当前表达能力为“这些 key 同时为开”
    val level: ConflictLevel,
    val evidence: EvidenceLevel,
    val message: String,
    val resolution: String? = null
)

data class ConfigPlan(
    val applyId: String,
    val source: String,                    // ui/link/preset:<id>/custom/import/migration/rollback
    val changes: List<Pair<String, Any?>>, // 仅实际变化；类型化前后值由应用服务保存
    val autoEnabled: Set<String>,          // 预设/解析自动补齐的必需父项
    val findings: List<ConfigFinding>,     // 依赖/关系校验结果（复用现有类型）
    val resolutions: Map<String, String> = emptyMap(), // key = finding.id
    val blockedByError: Boolean = false    // JSON/schema/IO/提交失败等非 finding 类阻断
) {
    val canApply: Boolean
        get() = !blockedByError && findings.none {
            it.level == ConflictLevel.CONFLICT || it.level == ConflictLevel.BLOCKED
        }
}
```

建议接口（仅为签名，不含实现）：

```kotlin
ConfigCatalog.def(key: String): ConfigDef?
ConfigCatalog.allDefs(): List<ConfigDef>             // FeatureRegistry 派生 + 非功能定义
ConfigCatalog.validate(candidate: Map<String, Any>, mode: ApplyModeHint, env: TimEnvironment): List<ConfigFinding>
ConfigDependencyGraph.fromFeatureRegistry(): Map<String, Collection<String>>   // 从 toggles[].dependsOn 派生
PresetCatalog.resolve(presetId: String, current: Map<String, Boolean>, optIn: Set<String>): Map<String, Boolean>
PresetCatalog.validateAndResolve(presetId: String, current: Map<String, Boolean>, env: TimEnvironment): ConfigPlan
BackupMigrator.parseAndMigrate(text: String): BackupParseResult   // 1..N schema
ConfigApplyService.plan(source: String, candidate: Map<String, Any>, mode: ApplyModeHint, env: TimEnvironment): ConfigPlan
ConfigApplyService.apply(ctx: Context, plan: ConfigPlan, acknowledged: Set<String>): ApplyResult
```

`ConfigPlan` 中 `applyId` 由应用服务生成（时间戳 + 随机后缀或单调序号），作为变更日志和回滚文件关联键；UI 不应自行拼接/覆盖。`ApplyModeHint` 用于区分 `SINGLE_UI`、`PRESET`、`CUSTOM`、`IMPORT`、`MIGRATION`、`ROLLBACK`，决定是否自动补齐父项、是否要求确认 HIGH/MEDIUM、是否允许部分导入。`EvidenceLevel` 当前只有 `VERIFIED`/`POTENTIAL`；若需要细分“代码证据/测试证据/真机观测”，建议以可选 `evidenceSource` 字段增量扩展或在规则 id 中保留来源，不在设计阶段另起一套等级枚举。

### 2.3 类型校验、默认值与取值约束

| 配置域 | 类型与默认值 | 校验规则（建议；标注“保持”的是现行为兼容） |
|---|---|---|
| 42 个功能开关 | Boolean；默认取 `FeatureRegistry.ToggleSpec.defaultOn` | 只接受 JSON Boolean / SharedPreferences Boolean；禁止把 `"true"`、`1`、`null` 强转成 true。读 prefs 时缺键用默认值；错类型必须产生 `CONFIG_TYPE_MISMATCH` 并按失败策略处理，而不是默默当作默认 |
| `linkPkgBili`、`linkPkgXhs` | String；默认 `""` | 空串合法；非空建议调用 `RuleEngine.validatePackage`（`RuleEngine.kt:53-61`）校验格式；保留原始输入，不在读取/导出时自动改写（保持现有规则中心可查看/修正原始值的体验） |
| `linkOpenRules` | String；默认 `""`，多行 `domain=package` | 调用 `RuleEngine.parseExtraRules`（`RuleEngine.kt:84-110`）；格式错误作为 WARNING/错误列表提示，不自动删除原行；是否为阻断取决于导入来源和显式严格模式（见 §2.5） |
| `uiStyle` | String；默认 `"miuix"` | 仅允许 `miuix` / `material`（`BackupManager.kt:110`；`MainActivity.kt:1481-1508`） |
| `colorMode` | String；默认 `"system"` | 仅允许 `system` / `light` / `dark`（`BackupManager.kt:111`） |
| `monet` | Boolean；默认 `true` | 仅 Boolean（`BackupManager.kt:112`） |
| `themeSeed` | Int；默认 `0` | 建议限定 `0` 或完整 ARGB 色值（现有 UI 写入 `0xFFRRGGBB`，见 `MainActivity.kt:1696-1697`）；不合法值作为 WARNING，不越界写入（保持现有 `BackupManager` 的整数类型检查，另补范围检查） |
| `autoUpdate` | Boolean；默认 `true` | 仅 Boolean（`BackupManager.kt:125-126`） |

默认值策略：

- **功能开关单一默认源**：目标态以 `FeatureRegistry.toggleByKey[key].defaultOn` 为准；`Config.kt` 的初始值/读取默认值应派生或至少由契约单测强制相等，避免两份字面值漂移。本次不修改源码。
- **读取缺失与导入缺失区分**：读取 prefs 时缺键使用默认值；schema=1 导入时某键缺失保持当前已保存值（现行为，避免旧备份把未包含的键意外重置）。预设/自定义因为按目标集合显式写入全部 42 项，缺项视为预设定义错误而不是“用默认值补齐”。
- **字符串长度**：建议对两个包名给出合理上限（例如 256 字符），对 `linkOpenRules` 给出总量上限（例如 64 KiB，具体数值需在实现前确认）；超限只作为 WARNING/错误提示，旧数据不被自动截断。

### 2.4 版本与迁移

#### 当前事实

- 备份 schema 固定 `SCHEMA=1`，解析时 `schema != SCHEMA` 直接错误（`BackupManager.kt:19,75-77`）；`appVersion` 仅读取字符串（`75-77,131-133`），没有被用于兼容性判断。
- prefs 没有独立的配置 schema 版本字段；现有扁平 key 实际上构成“隐式 v1”。
- 当前没有迁移函数或迁移审计；`docs/ROUND2_FINAL_VERIFICATION.md:164` 也确认此前回退无需迁移。

#### 设计

1. **保留 v1 读取器**：`BackupManager` 继续永久接受 schema=1 并保持相同的键名、类型和默认值；即使将来新增 schema=2，也不能删除 schema=1 的解析与测试。
2. **显式版本元数据**：建议在模块私有的独立元数据 prefs（例如 `bt7274_meta`，不导出到备份、不需要 world-readable）保存 `configSchemaVersion`、`lastMigration`、`lastApplyId`；缺字段视为 1。该元数据只由模块 App 进程读写，TIM 进程不参与迁移。
3. **版本何时增加**：只有改变顶层备份结构、值类型、必需字段或跨 key 语义时才增加备份 `schema`；仅新增可选元数据且旧读取器可安全忽略时，可以保留当前 schema 但必须有兼容测试。`appVersion` 永远只用于展示/诊断，不作为硬门槛。
4. **迁移流程（未来实现）**：
   - 读取当前原始配置并生成 prefs 快照（§6.3）；
   - 纯函数链式迁移（`v1→v2→…→current`），所有迁移必须幂等、可重复执行，不重命名/删除现有 45 个 key；
   - 新键只在迁移器中追加，旧键继续可读；迁移器不自动启用 HIGH/MEDIUM 或改变用户已保存的功能值，除非明确记录迁移规则和用户可见说明；
   - 对迁移后的候选值跑 `ConfigValidator`；失败则恢复快照、更新迁移状态为失败并保留旧配置；
   - 迁移完成后写入版本 meta；不把迁移塞进 `Config.init()` 或 TIM Hook 回调，避免 TIM 启动竞态。
5. **版本不兼容**：没有可用迁移路径的 `schema` 返回 `BLOCKED`（如当前 `BackupManager.parse` 对错误 schema 直接拒绝，`BackupManager.kt:75-77`）；不得静默忽略未知版本或只应用部分字段。

### 2.5 导入导出的目标管线

导出保持现有字段和语义：

```json
{
  "schema": 1,
  "app": "BT7274",
  "appVersion": "模块版本（仅展示）",
  "exportedAt": 1700000000000,
  "toggles": { "identity": true, "spoofAppId": false },
  "linkRules": { "linkPkgBili": "", "linkPkgXhs": "", "linkOpenRules": "" },
  "appearance": { "uiStyle": "miuix", "colorMode": "system", "monet": true, "themeSeed": 0 },
  "settings": { "autoUpdate": true }
}
```

导入/导出的目标管线：

1. **读文件**：沿用 `MainActivity.kt:1801-1816` 的 SAF 读取；建议把限制明确为 UTF-8 字节数上限（当前是字符数上限），并保留 512 KiB 量级限制，超限中止。
2. **信封校验**：JSON 无效、`schema` 不在支持范围（含未来且无迁移器）、`app != "BT7274"` → `BLOCKED`，不写任何值（与现行为一致）。
3. **白名单/类型**：只允许已知 key；未知顶层/嵌套 key 只记 `INFO`/`unknownKeys`，不写入；错类型字段跳过并返回稳定错误 code。对 schema=1，保持“未知/类型错误不直接让导入整个失败”的兼容，但 UI 必须把这些项显示为“将被跳过”，并要求对部分导入显式确认（当前只显示数量，随后可直接继续，`MainActivity.kt:1868-1916`）。
4. **值域/语义校验**：枚举/颜色/包名/链接规则格式按 §2.3 执行；对 schema=1 中已有但格式错误的链接字符串，建议保留原值并给出 `WARNING`，避免升级后丢失用户原始规则；错误必须在规则中心/导入预览可见。
5. **跨 key 校验**：对“导入后将生效的候选全部 42 个布尔值”跑依赖/冲突/环境校验（§3、§4）。缺失键按当前值补齐候选后再评估，不能只看备份中包含的键；有 `CONFLICT/BLOCKED` 时禁止直接应用，给出修复建议。
6. **预览与确认**：展示变更分项、被跳过/被忽略项、依赖自动补齐项、WARNING 风险项、HIGH/MEDIUM 二次确认、最终将启用的计数；所有确认基于 `plan.applyId`，用户取消则无写入、无日志。
7. **应用**：按 §2.7 原子应用，只写解析后实际存在的键（保持 schema=1 的“部分备份不重置缺失键”语义）；若实现 schema=2 的完整备份模式，可要求 42 项齐全，否则 `BLOCKED`。
8. **导出**：继续沿用 `BackupManager.build` 的字段；不导出诊断事件、心跳、`applied_json`、回滚文件、临时状态、账号/票据/Cookie/设备标识。导出本身不触发预检（它只读已保存值）；可在导出提示里写明当前 schema 和键计数。

### 2.6 完整性检查清单

| 阶段 | 建议检查 | 失败动作 |
|---|---|---|
| 开发/测试期（纯 JVM） | `FeatureRegistry.toggles` 键唯一且共 42；`Config.snapshot()` 键集合完全一致；Config 默认值与 `defaultOn` 一致；42 键无未知/重复；34 个 module id 与 `toggle.moduleId` 引用有效；`dependsOn` 目标存在且无环；无 `risk != LOW` 的 `defaultOn=true`；备份白名单为 42 bool + 3 link + 外观/设置固定集合 | 测试失败，禁止合并 |
| 运行时读取 | 逐 key 类型安全读取；汇总缺失/错类型；`Config.snapshot()` 必须仍为 42 键；读取失败不得把半份新配置当成完整配置 | 记录 issue；按 §2.7 回退到上一完整快照或默认值；TIM 不因配置异常崩溃 |
| 外部上报 | 现有 `applied` 校验必须继续要求键集合与 `FeatureRegistry.toggles` 完全相等（`TelemetryPayloadValidator.kt:187-203`）；`config` 事件 key 必须在 `toggle + LINK_KEYS` 内（`175-186`） | Provider 返回 rejected；不污染 `applied_json` |
| 导入 | JSON/schema/app、白名单、类型、枚举、链接格式、42 键候选闭合、HIGH/MEDIUM、环境 | 顶层/结构错误与依赖违规按校验器给 `BLOCKED`（依赖违规为 `VERIFIED`，附修复建议）；互斥/风险/潜在冲突按规则给 `CONFLICT/WARNING/INFO`；全部展示并阻止不合规 apply |
| 预设/自定义 | 预设定义本身（是否误含 HIGH、缺 key、计数不对）；候选的依赖/冲突/环境 | 预设定义错误 `BLOCKED`；无法自动修复的依赖违规或互斥阻止 apply 并给 resolution；不写 prefs |
| 应用后 | `commit()` 返回值、回读校验（仅读回已写 key 的预期值）、变更日志记录成功、回滚快照存在 | 失败则尝试恢复快照并返回失败；不得显示“已应用” |
| 配置生效 | 用 `appliedSnapshot` 对照当前 prefs 得到 pending diff（现有 `MainActivity.kt:2548-2557,2570-2609`）；多进程快照语义需在后续单独完善 | 展示“待重启 TIM”，不把已保存误报成已生效 |

**注意：** 当前 `applied_json` 是单槽快照，`pendingToggleDiffs` 只比较这份快照（`MainActivity.kt:2548-2557`）；多进程 TIM（main/:MSF 等）会覆盖同一快照。阶段 C 不应虚假声称“所有进程均已生效”；至少保留“需要重启 TIM + 快照只是最近一次上报”的提示，多进程完善另列后续事项。

### 2.7 异常恢复与原子应用

当前行为：

- `Config.init` 把 42 次布尔读取和 3 次字符串读取包在一个 `try/catch` 中（`Config.kt:132-184`）。如果中途某次 `getBoolean/getString` 因类型错误抛异常，前面的字段已被赋值、后面的字段保留旧值，可能形成“半份新配置 + 半份旧值/默认值”；异常被静默记录到 LSPosed 日志，UI 不会看到具体问题。这是当前代码路径风险，不是已观测到的真机事故。
- `Config.syncLinkConfig` 失败时保留当前三个值（`Config.kt:194-205`）；`BackupManager.parse` 的字段级错误不阻止返回 `data`（`BackupManager.kt:131-134`）；`applyBackup`/`applyPreset` 的 `commit()` 结果被忽略（`MainActivity.kt:1949,2077`），之后仍显示成功文案。

目标设计：

1. **读取隔离**：先读成普通 `Map<String, Any?>`，每个 key 单独做类型判断和取值转换；收集所有错误后，只有在可以形成完整候选时才发布到 `Config`。发布阶段（给 `@Volatile` 字段赋值）本身不抛异常，因此可把“解析/校验”与“发布”分离，避免半份写入。长期可进一步把运行态改为不可变 `ConfigSnapshot` 访问器，但这不是阶段 C 必须完成的重构。
2. **写前快照**：任何会修改 prefs 的批量操作（导入、预设、自定义、迁移、回滚）先创建一个回滚文件（§6.3），并验证写入成功；没有可用快照则不进入写入阶段（或由调用方明确选择“无快照风险”，默认不选）。
3. **提交结果检查**：使用 `commit()` 并检查返回值；返回 false 时停止，尝试从回滚文件恢复并报告失败；不得继续显示“导入完成/已应用”。单键 UI 切换同样应用此规则。
4. **失败分类**：解析/校验失败不写入；提交失败/存储异常标记为 `BLOCKED`（可重试）；用户取消无副作用；回滚/恢复失败保留错误现场供诊断，不覆盖回滚文件。
5. **回滚不以校验器为门槛**：回滚是恢复已存在的前一快照，不应因依赖/风险验证不通过而拒绝恢复；但回滚本身必须写变更记录并标明来源 `rollback`。

### 2.8 变更记录设计

建议在保留 `changes_json` 旧字段可读性的前提下，扩展写入接口：

```kotlin
data class ConfigChangeV2(
    val ts: Long,
    val applyId: String,        // 同一次批量操作共享
    val key: String,
    val before: String?,        // 类型化值的安全展示/截断
    val after: String?,
    val source: String,         // ui/link/preset:<id>/custom/import/migration/rollback
    val outcome: String,        // APPLIED / ROLLED_BACK / FAILED
    val note: String? = null
)
```

- **覆盖范围**：42 布尔、3 链接、`uiStyle`、`colorMode`、`monet`、`themeSeed`、`autoUpdate` 的实际变更都要进入账本；无变化不写记录。
- **批量语义**：一次导入/预设/自定义/迁移/回滚共享一个 `applyId`；先写批次摘要还是逐 key 记录要在实现时二选一，但 UI 必须能按 `applyId` 聚合；`ConfigPlan.canApply=false` 时不允许出现 `APPLIED` 记录。
- **兼容性**：保留旧 `recordConfigChange(ctx,key,before,after,label,source)` 重载；`DiagnosticsStore.snapshot` 仍可读旧格式。新字段可选，不改变旧 `changes_json` 上限和 `snapshot.changes` 的读取路径。
- **隐私与截断**：沿用对链接规则的截断展示（`MainActivity.kt:2535-2543`）；不记录账号、票据、Cookie、设备标识或完整诊断 payload。日志中字符串建议记录长度/短摘要，避免把大段 `linkOpenRules` 写进诊断。
- **时间**：记录展示时间可用 wall clock；如果后续要做严格顺序/重试去重，应用服务的排序键应使用单调时钟或应用内递增序号，不能只依赖 `System.currentTimeMillis()`。

---

## 3. C2 功能依赖系统

### 3.1 已核实的依赖（当前代码）

`FeatureRegistry.toggles` 中 `dependsOn` 非空的条目共 7 个，全部是单父、深度 1：

| 子项 | 必需父项 | 注册表证据 | 运行时代码证据 | 结论 |
|---|---|---|---|---|
| `spoofQua` | `identity` | `FeatureRegistry.kt:373-380` | `HookEntry.kt:93-95`；`IdentityHook.kt:33-39` | **已证实**：父项关时 `IdentityHook` 根本不安装；安装后只在 `spoofQua=true` 才挂 QUA 相关 Hook |
| `spoofAppId` | `identity` | `FeatureRegistry.kt:388-394` | `HookEntry.kt:93-95`；`IdentityHook.kt:33-41,112-124` | **已证实**：父项关时不安装；安装后 `spoofAppId=true` 才调用 `hookAppId`，且 `initConfig` 路径也检查该开关（`92-94`） |
| `spoofOnlyOutsideAuth` | `identity` | `FeatureRegistry.kt:395-401` | `HookEntry.kt:93-95`；`IdentityHook.kt:92-94,112-124` | **部分依赖**：`identity` 是必需父项；该开关实际只在 `spoofAppId=true` 时改变 `authGuarded()` 结果，注册表没有把 `spoofAppId` 列为可选触发条件 |
| `unlockMiniApp` | `featureUnlock` | `FeatureRegistry.kt:409-415` | `HookEntry.kt:96-98`；`FeatureUnlockHook.kt:29-31` | **已证实**：父项关时不安装 `FeatureUnlockHook`，子项无法生效 |
| `keepRecallContent` | `antiRecall` | `FeatureRegistry.kt:423-429` | `HookEntry.kt:156-167`；`AntiRecallHook.kt:56-68` | **已证实**：`antiRecall` 关时不安装整个 Hook；安装后 `keepRecallContent=true` 才安装元素回填 |
| `blockLegacyRevoke` | `antiRecall` | `FeatureRegistry.kt:430-436` | `HookEntry.kt:156-167`；`AntiRecallHook.kt:253-267` | **已证实（父项）**：`antiRecall` 关时不安装；但经典层阻断分支还要求 `Config.keepRecallContent` 为 true，否则不会进入 `setResult(null)` 分支（见 §3.2 可选条件） |
| `recallTipRewrite` | `antiRecall` | `FeatureRegistry.kt:437-443` | `HookEntry.kt:156-167`；`AntiRecallHook.kt:64,275-278` | **已证实**：父项关时不安装；安装后独立决定是否覆盖/改写灰条文案 |

其他模块没有声明 `dependsOn`。尤其是：

- `miniAppToLink` 与 `miniAppBrowser` **互不依赖**：`HookEntry.kt:126` 在二者任一为 true 时安装 `MiniAppHook`，Hook 内各自安装转换/点击 Hook（`MiniAppHook.kt:52-57`）。
- `link_jump` 没有布尔开关，是 `ruleDriven=true` 的链接路由模块（`FeatureRegistry.kt:128-135`），其“数据依赖”是 3 个链接字符串；空规则是合法状态，不应被当作依赖缺失。
- `debugLog` 不绑定模块（`FeatureRegistry.kt:662-666,737-745`），没有父项依赖。
- 现有 34 个模块 id 与 HookEntry 安装调用在 42 键快照下匹配；本轮只读核对不做额外模块重构。

### 3.2 依赖语义与实现注意

**目标语义：**

- `REQUIRED`：子项选中且生效时，父项必须打开；依赖应递归求值，而不是只看直接父项。
- `OPTIONAL`：不影响“能否打开”，但说明“何时才有实际作用”；例如 `spoofOnlyOutsideAuth` 依赖 `spoofAppId` 作为激活条件、`blockLegacyRevoke` 的经典层分支依赖 `keepRecallContent`。这类组合产生 `INFO`（或需要提醒时 `WARNING`），不冒充硬依赖。
- `REQUIRED` 父项缺失：
  - 在单个手动开关场景，当前 UI 通过 `blockingParent` 置灰并说明父项已关闭（`MainActivity.kt:1147-1224`）；
  - 当前并行新增的 `ConfigCompatibility.detectDependencyViolations` 把该情况输出为 **`BLOCKED` + `VERIFIED`**（`ConfigCompatibility.kt:36-57`，测试见 `ConfigCompatibilityTest.kt:8-18`）；阶段 C 集成沿用这个已有语义，并在 finding 旁提供“开启父项”的 resolution；不要另造与之矛盾的 `CONFLICT` 级别；
  - 如果父项 key 本身不存在于注册表，则是数据定义错误，应为 `BLOCKED`（可无 toggle resolution）。
- **当前实现只支持单父、直接层**：`childrenByParent` 只取 `dependsOn.first()`（`FeatureRegistry.kt:674`），`isEffectivelyEnabled` 只检查直接父项的 `isEnabled`（`686-691`），`blockingParent` 只看第一个父项（`693-697`）。当前 7 条边都是单父且深度 1，所以没有已知运行时错误；未来新增多父/多层依赖前必须先把这些 helper 改为完整的图求值，并新增测试。
- **建议在 `FeatureRegistry` 现有条目上追加元数据，而非另建注册表**：
  - `dependsOn` 继续作为 `REQUIRED` 父项列表；
  - 新增 `optionalDependsOn`/说明字段（仅声明“激活条件”）；
  - 新增单表 `conflictRules`（规则 id、涉及 key、等级、证据、说明/修复建议）；
  - 环境要求复用 `compat/TimCompatibility.kt` 的 `FeatureTarget`/`FeatureEvaluation`；由 `FeatureRegistry` 派生 module→FeatureTarget 的映射（未补证据时使用引擎默认值并标记为未验证），不再另建一套 `EnvRequirement` 枚举；功能 key 集仍只来自 `FeatureRegistry.toggles`。
- **UI 展示**：应在预览/详情中显示“必需父项”“可选激活条件”“冲突/警告/未验证”三种信息，避免把“打开但无效”当成已生效；`moduleState`/`isEffectivelyEnabled` 继续参与展示，但不能替代结构化校验。

### 3.3 互斥、潜在冲突、运行环境与 TIM 版本

#### 互斥与潜在冲突

- **当前没有已证实的硬互斥对**（没有任何两个布尔 key 在代码中表现为“同时开启必然冲突/互相破坏”）。因此阶段 C 的互斥表应为空或只有经代码 + 测试证实的条目；不得为了界面效果编造。
- **潜在/设计预留**：`hideTabUnread`（当前仅安装 `HideFrameTabUnreadHook`，`FeatureRegistry.kt:543-548`、`HookEntry.kt:120`）与“未来精确未读数显示”如果将来出现，可能涉及底栏展示口径冲突，但该功能当前不在注册表、源码或 Hook 中，**现在不能给出正式冲突规则或阻断结论**。`ConfigCompatibilityTest.kt:37-54` 已用测试夹具 `exactUnreadCount` 演示 `POTENTIAL + WARNING` 只会提示、不阻断；该 key 不存在于生产注册表，生产关系表也尚未填充，因此它不是当前产品生效的规则。未来实现时必须先找到真实 Hook 路径和可复现验证，再决定是否加入生产规则。
- **已证实的非冲突交互（只可作为 INFO/说明，不是互斥）**：
  - `miniAppToLink` + `miniAppBrowser`：先接收侧转换，转换失败/未转换卡片再走点击侧兜底（`MiniAppHook.kt:15-27,52-57`），两者可同时开启。
  - 链接规则为空 + 卡片兜底/小程序等功能：空规则时 `RuleEngine.match` 返回 null，走原浏览器/保留行为（`RuleEngine.kt:116-139`），不是配置冲突。
- **副作用/风险不是互斥**：`hideQZoneVipTip` 的小眼睛动画消失、`suppressUpdateDialog` 不再提示升级等属于单个开关的副作用（`FeatureRegistry.kt:246-253,363-369`），应按 `WARNING`/确认处理，不伪装成冲突。

#### 运行环境/TIM 版本

当前事实：

- 目标包固定 `com.tencent.tim`：`Config.TARGET_PKG`（`Config.kt:12`）、`FeatureRegistry.TARGET_PACKAGE`（`FeatureRegistry.kt:13`）、HookEntry 包名过滤（`HookEntry.kt:54-56`）。
- 全局目标版本为 `4.1.0.4050`（`FeatureRegistry.kt:14-17`）；诊断页匹配条件为 `versionCode == 4050` 或 `versionName == "4.1.0"` 或 `versionName` 以 `"4.1.0."` 开头（`MainActivity.kt:3483-3492`）；不匹配仅 `WARN`，不阻止 Hook 安装。
- 每个功能的 `ModuleSpec.scopes` 是说明性字符串（如 `main / :MSF / ...`），**实际安装进程条件在 `HookEntry.kt:81-167` 的硬编码分支中**，二者可能漂移。代码示例：
  - `fixWebViewUa`：所有进程尝试安装（`HookEntry.kt:89-91`）；
  - `identity`：`isMain || isNet || isQzone || isMini`（`93-95`）；
  - `featureUnlock`：`isMain || isMini`（`96-98`）；
  - `link_jump`：仅 `isMain`（`137`）；
  - `channelProxyBlock`：仅 `proc.endsWith(":MSF")`（`149-151`）；
  - `antiRecall`：`isMain || isNet`（`156-167`）；
  - QZone 项：`isMain || isQzone`（`139-143`）；原图/看图背景：`isMain || proc.endsWith(":peak")`（`144-147`）。
- 当前没有“每功能最低/最高 TIM 版本”字段，也没有任何 Hook 因 TIM 版本被跳过；只有全局诊断提示。
- 当前工作树并行新增的 `TimCompatibilityEngine` 已能以纯逻辑方式做比旧诊断更严格的判定（目标包、Android SDK≥26、版本必须在 `supportedVersionCodes` 内、版本名/Code 必须同时匹配、唯一官方签名；见 §1.6）；目前已接入首页目标卡与诊断页 `runDiagnosis`，尚未接入 `HookEntry`/`BackupManager`/预设。

设计：

1. 复用 `TimCompatibilityEngine.evaluateFeature(target, env)` 的 `FeatureCompatibilityState`，不另定义第二套环境枚举：`SUPPORTED` → 通过；`UNVERIFIED`（通常对应签名未核实等 PARTIAL）→ 只作 `WARNING`，不能声称已验证；`UNSUPPORTED` → 默认预设/导入中作为 `BLOCKED`（附原因），除非用户手动选择并留痕覆盖。
2. 复用 `FeatureTarget(moduleId, supportedVersionCodes, minAndroidSdk)`；未补 per-module 证据时沿用当前默认 `supportedVersionCodes={4050}`、`minAndroidSdk=26`，并明确这只是“只承认已验证默认版本”，不是对其它版本的兼容推断。接入前旧诊断/预设仍不调用该引擎，不能把设计写成已生效。
3. 进程条件当前以 `HookEntry` 的安装分支为运行时事实；`TimEnvironment.processName` 已存在但引擎尚未据此拦截功能。后续把 `scopes` 元数据与 `HookEntry` 的一致性做成测试，再决定是否在环境校验中按进程阻断；在实现前不得用 `scopes` 文本替代真实安装分支。

---

## 4. C3 冲突等级与实证标准

### 4.1 等级定义

| 等级 | 含义 | UI/应用行为 | 当前例子 |
|---|---|---|---|
| **INFO** | 仅说明，无风险/无阻断；或已证实的预期分层行为 | 可静默展示或不打断；不要求确认 | `spoofOnlyOutsideAuth=true` 且 `spoofAppId=false` 时该子项无作用（`IdentityHook.kt:92-94,112-124`）；`miniAppToLink` 与 `miniAppBrowser` 的分层（`MiniAppHook.kt:15-27`） |
| **WARNING** | 允许继续，但需用户明确确认；风险、副作用、部分未验证兼容性 | 预览显示原因；确认后可 apply；记录确认的 issue code/指纹 | `spoofAppId=true` 且 `spoofOnlyOutsideAuth=false` 时取消鉴权栈保护（代码路径见下）；单个 HIGH/MEDIUM 开关；TIM 版本与全局目标不一致（当前诊断 `WARN`，`MainActivity.kt:3489-3491`）；`POTENTIAL` 关系提示（不能阻断） |
| **CONFLICT** | 已登记的互斥/内部矛盾规则命中（当前生产关系表为空） | 禁止 apply，直到用户修复；显示 resolution（如“关闭冲突项”） | 当前没有经代码+测试证实的生产硬互斥；仅保留规则类型。不要虚构 `unlockMiniApp`/`featureUnlock` 为 CONFLICT（依赖违规走 BLOCKED） |
| **BLOCKED** | 当前校验器判定不可应用；需修正父项/结构/环境/存储后才能继续 | 禁止 apply；不写入；显示原因与可执行的修复建议 | 已有纯逻辑：缺失必需父项（`ConfigCompatibility.kt:36-57`，`VERIFIED`）；不支持的备份 schema（无迁移器，`BackupManager.kt:75-77`）；切换为接入设计后：`TimCompatibilityEngine` 返回 UNSUPPORTED（错包、低 SDK、未验证版本）映射 `BLOCKED`；registry 中父项/规则缺失；提交/存储失败；预设定义误含 HIGH（见 §5） |

**严重度排序：** `BLOCKED > CONFLICT > WARNING > INFO`；`canApply` 仅当没有 BLOCKED/CONFLICT，且所有 WARNING 已获确认。WARNING 的确认绑定 `applyId + issue code + key 集`，不能把一次确认复用到后来变化的预案。

### 4.2 实证标签与例子边界

- **证据等级（复用现有枚举）**：`EvidenceLevel { VERIFIED, POTENTIAL }`（`ConfigCompatibility.kt:13`）。`VERIFIED` 表示有明确代码路径/已通过测试证实的依赖或关系；`POTENTIAL` 仅作提示，源码注释明确“不作为强制禁用依据”（`ConfigCompatibility.kt:8-9`）。如果将来需要区分“代码证据/测试证据/真机观测”，建议增加可选来源字段，不在阶段 C 另建并行枚举。
- 可驱动硬阻断的规则必须标为 `VERIFIED` 且有代码/测试依据；`POTENTIAL` 只能产生 `WARNING`/`INFO`，不能作为 `CONFLICT/BLOCKED` 的依据。当前 `ConfigCompatibility.evaluateRelations` 会保留调用方传入的 level，所以接入方的规则目录必须禁止把 `POTENTIAL` 写成 `CONFLICT/BLOCKED`（并用测试锁定）。
- **真实例子核对**：
  1. `spoofAppId=true` + `spoofOnlyOutsideAuth=false`：`IdentityHook.authGuarded()` 为 `Config.spoofOnlyOutsideAuth && L.inAuthStack()`（`IdentityHook.kt:124`），因此关闭 `spoofOnlyOutsideAuth` 会让 `hookAppId`（`112-120`）和 `initConfig`（`92-94`）在鉴权栈也不再跳过。行为已被代码证实；对应风险为登录/票据相关 HIGH 风险（`FeatureRegistry.kt:388-394`），建议等级 **WARNING（需二次确认）**，不是功能互斥。
  2. `spoofOnlyOutsideAuth=true` 且 `spoofAppId=false`：`hookAppId` 不安装、`initConfig` 分支也不改 appid（`IdentityHook.kt:38-40,92-94,112-124`），该子项没有实际作用；建议 **INFO**。
  3. `blockLegacyRevoke=true` 且 `keepRecallContent=false`：经典层阻断要求两者同时为 true（`AntiRecallHook.kt:253-267`），否则只走普通 listener/文案分支；建议 **INFO（可选激活条件）**，不要误报成父项缺失。
  4. `unlockMiniApp=true` 且 `featureUnlock=false`：必需父项关闭，`HookEntry.kt:96-98` 不会安装 Hook；现有 `ConfigCompatibility.detectDependencyViolations` 将其判为 **`BLOCKED` + `VERIFIED`**（`ConfigCompatibility.kt:36-57`；测试 `ConfigCompatibilityTest.kt:8-18`），UI 可附“开启 `featureUnlock`”的 resolution。当前 UI 通过 `blockingParent` 禁止直接开启子项（`MainActivity.kt:1147-1224`），但导入/预设尚未接入该校验器。
  5. `hideTabUnread` 与“未来精确未读数”：当前无该功能、无对应 Hook/注册表项；仅列为**设计预留**。`ConfigCompatibilityTest.kt:37-54` 的 `exactUnreadCount` 示例明确是测试夹具，等级为 `WARNING`、证据为 `POTENTIAL`（只提示、不阻断）；生产注册表/规则目录不应包含它。若未来实现，必须再查代码/实测后才能决定是否加入生产规则。
  6. `spoofAppId`/`channelProxyBlock` 被预设自动设为 true：当前 `presetOnKeys` 的 LOW 过滤避免了这种情况（`MainActivity.kt:1981-1988`）；未来预设定义若误含 HIGH，应判为**预设完整性 BLOCKED**，而不是普通 WARNING；自定义/手动开启则按单开关 WARNING + 二次确认。
  7. 备份 `schema=2`（当前无迁移器）：当前 `BackupManager.parse` 直接返回错误（`BackupManager.kt:75-77`）；在阶段 C 的等级语言里属于 **BLOCKED**。
- **没有已证实的互斥项**：不要将 `miniAppToLink`/`miniAppBrowser`、QZone 去广告项、防撤回子项等未经验证的组合写成互斥。互斥规则表先保留结构，等有代码 + 测试实证再填入；生产关系表当前为空，只有 `ConfigCompatibilityTest` 中的测试夹具示例。

---

## 5. C4 配置预设设计

### 5.1 当前实现与限制

- 当前仅有 `minimal`（极简）、`daily`（日常）、`full`（完整增强）三项按钮（`MainActivity.kt:2009`）。
- 选择规则是运行时按 `FeatureRegistry.toggles` 的 `defaultOn`/`risk`/`categoryId` 计算（`MainActivity.kt:1981-1988`），不是声明式预设表；`daily` 与 `full` 的 onSet 都是 38 项，`full` 只是额外对 `hideQZoneVipTip` 二次确认（`MainActivity.kt:2024-2030,2059-2066`）。
- 当前**没有**“默认体验/轻量增强/消息增强/群聊增强/用户自定义”六入口，也没有保存用户自定义预设。
- 当前预设应用前只预览“将开启/关闭多少项”和 MEDIUM 说明；**不执行**依赖闭合、冲突判定、TIM 版本检查；应用时不检查 `commit()` 返回值，也没有回滚（`MainActivity.kt:2024-2071,2073-2100`）。LOW 过滤在现有数据上碰巧让父项和子项一起被选中，但不能替代规则校验器。

### 5.2 六个预设（建议，均未实现）

下表以当前工作树的 42 个键计算。**ID 为建议值，当前代码并不存在这组六个 ID**；预设只修改 42 个布尔开关，不修改 3 个链接规则、外观或 `autoUpdate`（保持现有预设边界，`MainActivity.kt:2002,2037`）。

| 显示名 | 建议 ID | 目标 onSet | 当前工作树计数 | 说明 |
|---|---|---|---:|---|
| 默认体验 | `default_experience` | `defaultOn == true` 的 38 项 | 38 | 回到内置默认偏好；`spoofAppId`、`hideQZoneVipTip`、`channelProxyBlock`、`disableBigEmoji` 保持关闭；会重置用户之前改过的布尔开关，应用前预览差异 |
| 轻量增强 | `light` | `category ∈ {message, ui_clean}` 且 `defaultOn && LOW` | 18 | 与现有 `minimal` 的 onSet 相同；适合只保留消息与界面净化默认项 |
| 消息增强 | `message` | `category == message` 且 `defaultOn && LOW` | 9 | 包括 `antiRecall` 及其 3 个默认开启子项；不含默认关闭的 `disableBigEmoji` |
| 群聊增强 | `group` | `category == group` 且 `defaultOn && LOW` | 3 | `fullTroopJoinTime`、`sortAtList`、`unlockTroopTitles` |
| 完整增强 | `full` | 默认体验的 38 项 + 经二次确认的 `hideQZoneVipTip`（MEDIUM） | 38；确认后 39 | 保持当前 `full` 语义：不自动启用任何 HIGH；不自动启用默认关闭的 LOW（`disableBigEmoji`），如将来要纳入需单独评审/显式勾选 |
| 用户自定义 | `custom` | 用户显式选择的集合（0–42） | 视用户选择 | 不自动开启父项；缺少必需父项时按现有 `ConfigCompatibility` 给出 `BLOCKED/VERIFIED` 和“一键开启父项”操作；HIGH/MEDIUM 一律逐项确认 |

说明：

- 默认关闭的 4 项及其风险见 §1.1；当前 `full` 文案仍写“三个默认关闭项”（`MainActivity.kt:2033`），实现六预设时应改为由注册表动态计数，避免再次漂移。
- `默认体验` 与 `完整增强` 的差异只有经确认的 `hideQZoneVipTip`，这与当前 `daily`/`full` 的数据关系一致；不要把 `完整增强` 解释为“风险全部接受”或“所有开关都开”。
- 预设的 `onSet` 是完整布尔目标，不是增量集合；应用时 42 项全部显式写入目标值（与现有 `applyPreset` 一致，`MainActivity.kt:2073-2078`）。因此“关闭父项不擦除子项保存值”的手动开关行为不应被误套到预设；预设预览必须明确显示会被关闭的子项。

### 5.3 预设必须经过的依赖/冲突/版本检查

任何内置预设、未来的自定义预设，都必须走以下管线；**当前完整管线尚未接入**（当前只有 `ConfigCompatibility`/`TimCompatibilityEngine` 纯逻辑可复用），它属于阶段 C 实现目标：

1. **定义完整性**：从 `FeatureRegistry` 派生候选；先校验预设定义本身——只含已知 key、恰好决定 42 项、无 HIGH（内置预设）、MEDIUM 只作为显式 opt-in、不遗漏父项。定义不合法 → 整个预设 `BLOCKED`，不能显示为可应用。
2. **必需依赖闭合**：对每个 `true` 的子项检查 `REQUIRED` 父项；内置预设仅可自动开启 `LOW && defaultOn` 的父项并记入 `autoEnabled`。自动补齐后再调用 `ConfigCompatibility.detectDependencyViolations`；无法自动补齐时它会返回 `BLOCKED` + `VERIFIED`（可附“手动开启某父项”的 resolution），预设不得静默补开 HIGH/MEDIUM 父项。当前 7 条依赖的父项均为 LOW 且默认开，因此现有预设集可自然闭合。
3. **可选依赖/互斥/潜在冲突**：按 §3、§4 的规则评估：互斥命中 → `CONFLICT`；已证实的风险组合 → `WARNING`（需确认）；可选条件未满足 → `INFO`。`POTENTIAL` 关系只能产生提示级 finding，不得被规则目录写成 `CONFLICT/BLOCKED`。
4. **环境/TIM 版本**：接入 `TimEnvironmentDetector`/`TimCompatibilityEngine`（当前尚未接入预设）；`SUPPORTED` 才通过，`UNVERIFIED` 给 `WARNING` 并写明不是已证实兼容，`UNSUPPORTED` 在默认严格预设/导入中作为 `BLOCKED`。**不得用 `versionName` 大致匹配或旧诊断的 `WARN` 冒充逐 Hook 兼容验证。**
5. **风险确认**：MEDIUM（如 `hideQZoneVipTip`）只在其被显式选入时显示副作用并确认；HIGH（`spoofAppId`、`channelProxyBlock`）对内置预设禁止出现，对自定义/手动只能逐项确认。确认后的结果和 issue 指纹写入 apply 记录。
6. **差异预览**：显示开启/关闭/保持项、`autoEnabled` 父项、WARNING/CONFLICT/BLOCKED、将触碰的 key 范围；“不改链接/外观/更新策略”仍是硬边界。
7. **原子应用 + 回滚 + 变更记录**：按 §2.7/§2.8 执行；如果提交失败，预设界面不得显示“已应用”，并报告失败/恢复结果。应用后仍提示布尔开关需重启 TIM，链接/外观的实时语义不受预设影响。

### 5.4 用户自定义

- 自定义不是固定预设，而是“当前草稿/用户选择的 42 项集合”；建议先提供“以当前配置为起点”和“以默认体验为起点”两种草稿来源，最终视图能逐项编辑并实时显示问题。
- 自定义**不自动补父项**：用户勾选子项而父项未勾时，预览显示 `BLOCKED/VERIFIED`（与 `ConfigCompatibility` 现有输出一致），提供“开启必要父项”按钮；这比导入/内置预设的自动闭合更透明，避免静默改变用户选择。
- HIGH 可手动开启但必须二次确认；MEDIUM 显示副作用确认；所有项都必须经过与预设相同的环境检查和冲突规则。
- 首期不要求持久化“我的预设列表”；如果以后增加命名自定义预设，应和内置预设共用同一 `PresetDef` 结构、同一校验器和版本策略，而不是另存一份未校验 JSON。

---

## 6. 迁移与回滚策略

### 6.1 兼容红线

- 现有 45 个 key（42 bool + 3 link）**永不变名、删除或复用**；`Config.kt` 字段名/`FeatureRegistry` key/`Config.snapshot()` 键一一对应。
- 现有 `bt7274` prefs 的写入和 TIM 读取链路不变：模块 App 写，TIM 通过 `XSharedPreferences` 与 `ConfigProvider.link` 读。阶段 C 的校验/回滚不能要求 TIM 进程做写入或迁移。
- 旧备份 schema=1 永久可读；新代码不能因为“更严格”而拒绝所有 schema=1 旧备份。导入策略的变化（例如部分导入要显式确认）只影响 UI 确认流程，不改变 accept 的字段兼容性。
- 现有 `changes_json`/`applied_json`/`events_json` 的结构须向后兼容；新字段必须可选。

### 6.2 版本迁移建议

| 版本场景 | 处理 |
|---|---|
| 现有未标记的扁平 prefs | 视为隐式 v1；读缺失键用默认值，不改 key；不触发回写 |
| 备份 schema=1 | 永远支持；字段缺失保持当前值；`appVersion` 不阻断 |
| 未来 schema=2 | 先运行纯函数 `migrate1to2`，保留 45 个旧键、补新键/新节；对于结构变更给出明确默认；写入前跑全量校验 |
| 高版本文件在旧客户端 | 旧客户端继续按 schema 精确判断拒绝，不能猜测；新客户端若没有迁移器则返回 `BLOCKED` |
| 迁移失败 | 不更改旧 key；若已写入任何新值则从写前快照恢复；记录失败 issue；下次仍按旧版本读取 |
| 回退旧模块版本 | 旧版本忽略新增未知元数据键；45 个既有键仍在且语义未变，因此可回退（前提：没有提前删除任何旧键） |

### 6.3 回滚快照与失败恢复

建议实现（阶段 C 以后）：

1. **快照内容**：`ConfigApplyService` 在写入前，用现有 `BackupManager` 兼容的 schema=1 结构导出当前 `toggles`（42）、`linkRules`（3）、`appearance`（4）、`settings`（`autoUpdate`）；或仅导出本次将触碰的键。为简单且可恢复完整配置，建议保存完整受管键集合。
2. **快照位置/命名**：模块私有 `filesDir/config-rollback/<applyId>.json`，不放入 SharedPreferences、不导出、不交给 TIM；保留最近 3–5 个成功 apply 的回滚点（具体个数实现时定），用元数据记录 `applyId/source/ts`。
3. **恢复时点**：`commit()` 失败、写入后回读不一致、迁移校验失败、用户点击“撤销上次导入/预设”时恢复；恢复本身应绕过依赖/风险 WARNING 门槛（回到已知旧状态），但不绕过文件 JSON/schema 基本校验。
4. **回滚影响**：恢复 prefs 后，布尔开关要等 TIM 重启才生效（当前生效模型）；链接规则由 `LinkRouter.ensureConfig` 在下一次链接点击同步，存在 1.5s 节流/时钟回拨边界（`LinkRouter.kt:29-33`，既有审计 P2-R3）；外观在 UI 重新加载后生效。回滚提示必须说明这一生效时延。
5. **审计**：回滚动作写 `source=rollback`、关联原 `applyId` 的变更记录；若回滚失败保留错误并给出快照文件/applyId，不覆盖原快照。

### 6.4 建议落地顺序（仅路线，不在本次执行）

1. **先把现状固化成测试**：在现有 JVM 测试框架加纯逻辑契约/解析/预设/校验器测试，不改 Hook/Config 行为。
2. **抽纯校验层**：扩展 `FeatureRegistry` 可选元数据，建立派生 `ConfigCatalog`/`ConfigValidator`；`MainActivity` 先接只读校验结果，不启用新写入行为。
3. **接入导入/预设**：`BackupManager` 接迁移与候选校验，六预设 + 自定义改用 `PresetCatalog`；保留旧三个入口的兼容行为测试。
4. **应用服务/回滚/变更记录**：先加快照、`commit()` 检查、批量日志，再启用严格确认和失败恢复。
5. **真机矩阵**：最后做 SAF、XSharedPreferences、多进程 TIM 重启生效、Android 8–11 兼容性验证；未实测前不要把“版本/预设安全检查已通过”写成既定事实。

---

## 7. 测试矩阵

原有 47 个 JVM 测试均为 `security` 纯逻辑（`docs/ROUND3_STAGE1_AUDIT.md:591-596`）；当前工作树另行新增了 §1.6 的 `ConfigCompatibilityTest`（7 例）、`TimCompatibilityTest`（5 例）与 `FeatureRegistrySanityTest`（6 例），并已把依赖策略接入诊断页、预设与备份导入归一化，但仍**没有 Backup/导入解析器、预设 UI 行为、配置迁移/回滚的自动化集成覆盖**。阶段 C 实现时应至少补齐下表（未标“已有”的均为未来测试建议，本次未添加）：

| 编号 | 层级 | 场景 | 预期 |
|---|---|---|---|
| T01 | 纯 JVM 契约 | `FeatureRegistry.toggles` 数量=42、唯一 key；`Config.snapshot()` 键集合与之一致；34 个 module id 有效；`Config` 默认值=registry `defaultOn`；3 个链接 key 固定；无 `defaultOn && risk!=LOW` | 契约失败即测试失败；防止 33/41↔34/42、三人三口径漂移 |
| T02 | 纯 JVM 依赖 | 已有 `ConfigCompatibilityTest` 覆盖缺失父/多父；待补：7 条现存依赖从 `FeatureRegistry` 派生、递归多父、环、未知父 key、可选激活条件 | 必需父缺失=`BLOCKED` + `VERIFIED`（与现有测试一致）并附 resolution；未知/环=`BLOCKED`；可选未满足=`INFO`；不得误判为运行时已生效 |
| T03 | 纯 JVM 冲突/证据 | 已有 POTENTIAL 关系夹具（`exactUnreadCount`）；待补：`spoofAppId`+`spoofOnlyOutsideAuth=false`、`spoofOnlyOutsideAuth` 单独开、MiniApp 两项同开、HIGH 自动入预设、生产规则表不含未实现 key | 前两者分别为 WARNING/INFO；MiniApp 为 INFO 非冲突；HIGH 自动预设=BLOCKED；`POTENTIAL` 仅 WARNING/INFO；未实现功能不产生活跃 issue |
| T04 | 纯 JVM 预设 | 六个预设的 onSet/计数（38/18/9/3/38+1/用户选择）；`default` 重置；`full` MEDIUM 需确认；HIGH 永不自动；`autoEnabled` 父项；链接/外观/autoUpdate 不变；no-op 不记变更 | 计数、确认、差异、来源日志全部符合；预设有任何 CONFLICT/BLOCKED 时禁止 apply |
| T05 | 纯 JVM 备份编解码 | 有效 schema=1；无效 JSON；错 `app`；缺失/错误 schema；未知顶层/嵌套 key；错误类型；缺 `toggles`/`linkRules`/`appearance`/`settings`；枚举非法；`themeSeed` 类型/范围；部分备份；风险项 true/false；schema=2 无迁移器 | 顶层错误不产出可应用数据；字段错误进入问题清单；schema=1 兼容；HIGH/MEDIUM WARNING 准确；未知不写 |
| T06 | 纯 JVM 迁移 | 隐式 v1；1→2 幂等/保留旧 key/复用新键默认；重复迁移；坏迁移数据；无迁移器的高 schema | 不丢 key、不改名、失败可回滚；高版本=BLOCKED；迁移不外溢到 TIM 读取 |
| T07 | JVM 假存储应用服务 | plan→apply；`commit=false`；写后回读不一致；回滚成功/失败；快照文件缺失；单键、导入、预设三个来源的 applyId；日志失败 | 失败不显示成功；恢复精确旧值；批次关联正确；不写无效候选 |
| T08 | 纯 JVM 变更记录 | bool/link/appearance/autoUpdate 改变；无变化；截断；100 条上限；旧 `changes_json` 兼容；rollback outcome | 覆盖所有受管键；无重复 no-op；旧快照仍可读；来源/applyId 可审计 |
| T09 | 纯 JVM 环境/版本 | 已有 `TimCompatibilityTest`：官方 `4.1.0/4050` + 官方签名=SUPPORTED；其它版本/错包/SDK<26=UNSUPPORTED；同名错签名=PARTIAL→UNVERIFIED；`FeatureTarget` 版本/SDK 判断。待补：与预设/导入/诊断接线后的投影、旧诊断 `4.1.0.x` 行为是否保留为 WARN、进程作用域 | 未验证不冒充通过；`UNSUPPORTED` 在严格预设中为 BLOCKED；`UNVERIFIED` 为 WARNING；进程范围与 HookEntry 一致 |
| T10 | Android 仪器/真机 | 真实 SAF 导入导出（含 512 KiB 边界/编码）、高风险确认、prefs 写入与 XSharedPreferences 读取、重启 TIM 生效、撤销回滚；Android 8–11 分支与 Android 17 基线 | 仅在目标设备实际验证后才宣称通过；当前受测基线与已知未测项见 §8 |

测试要求：纯 JVM 层不依赖 AndroidX/Compose；现有测试命令与 Gradle 配置保持；每个 `CONFLICT/BLOCKED/WARNING` 规则至少有一个正例和一个反例，`POTENTIAL` 规则必须验证“不能阻断/不能伪装成 VERIFIED”。任何新增依赖/冲突表条目都必须绑定 `evidence` 测试或代码行证据。

---

## 8. 风险与未验证事项

### 8.1 当前实现风险（只读核对结论）

1. **默认值/key 双写与校验**：默认值在 `Config.kt` 和 `FeatureRegistry.kt` 各有一份；已新增 `FeatureRegistrySanityTest` 校验当前 36/44 结构、默认关闭集合与依赖无环，但仍不直接断验 `Config` 字段与 registry 默认值逐项一致（需后者在 JVM 可加载或抽纯目录）；旧计数注释（`ConfigProvider.kt:34`、`BackupManager.kt:12`、`DiagnosticsStore.kt:33`）和部分预设文案仍需后续同步。
2. **读取异常可能造成半份配置**：`Config.kt:132-184` 的宽 `try` 包住 45 次读取；若中途类型错误/异常，前面赋值已生效、后面保持旧值。该行为由代码直接可见，尚无对应单测或真机日志证明实际触发概率；建议按 §2.7 改成隔离读取后再发布。
3. **导入不评估依赖/冲突/版本**：`BackupManager.kt:73-135` 只做结构/类型/枚举检查，`MainActivity.kt:1868-1916` 直接预览后进入 `applyBackup`；可导入“子项开、父项关”的组合，得到保存值但运行时不生效；链接语义错误也不在导入时被 `RuleEngine` 拦截。
4. **部分导入会被当作完成**：`parse` 在字段错误/缺失 section 时仍返回 `data`（`BackupManager.kt:131-134`），`applyBackup` 随后一次写入并可显示“导入完成”（`MainActivity.kt:1949-1977`）；目前只显示错误数量，没有强制确认“接受部分导入”。实现新校验器时需保留旧格式兼容，但应让部分导入行为显式。
5. **应用无回滚/忽略提交结果**：`applyBackup` 与 `applyPreset` 均调用 `commit()` 后直接显示成功（`MainActivity.kt:1949-1977,2073-2100`），无 `commit()` 返回值检查、无写前快照；存储失败时存在误报成功的风险。
6. **变更历史不完整**：外观、`autoUpdate` 直接写 prefs 不记录（`MainActivity.kt:1545-1548,1585-1588,4092-4098,4706-4722`）；仅保留最近 100 条（`DiagnosticsStore.kt:20-21`）；source 与当前 `proc` 字段复用，缺少批次/回滚语义。
7. **单父/单层依赖 helper 限制扩展**：`childrenByParent`、`isEffectivelyEnabled`、`blockingParent` 只处理首个/直接父项（`FeatureRegistry.kt:674,686-697`）；当前 7 条边都是单父深度 1，没有已知现状错误，但未来多依赖必须先改评估器。
8. **环境约束尚未全量接线**：`HookEntry` 进程分支没有从注册表读取 `scopes`；并行新增的 `TimCompatibilityEngine` 已接入首页目标卡与诊断页（见 §1.6），但尚未接入预设/导入/BackupManager/HookEntry，也没有各模块差异化证据；TIM 升级后配置系统目前仍不能实际阻断不兼容功能。`ConfigCompatibility` 已接入预设与导入的依赖归一化，但备份 schema/迁移仍只做白名单解析，不替代完整版本兼容检查。
9. **当前预设名称/数量不满足阶段 C 目标**：只有 3 个且在 UI 中硬编码（`MainActivity.kt:2009`）；没有“默认体验/轻量增强/消息增强/群聊增强/用户自定义”，也没有保存自定义预设的机制；这些属于待实现，不应被产品或测试误认为已存在。
10. **旧备份与 key 数量变更的兼容性约束**：`TelemetryPayloadValidator` 要求 `applied.toggles` 与当前 `toggleKeys` 完全相等（`TelemetryPayloadValidator.kt:187-203`）；若未来在 TIM 仍运行旧模块时增减 key，旧进程上报可能被拒绝，表现为 `appliedSnapshot` 不更新/诊断待检查，而不是配置值丢失。这也是“不删除/不改名 key”以及升级时重启 TIM 的另一原因。
11. **纯逻辑种子尚未集成，等级语义待统一**：`ConfigCompatibility` 把缺失父项判为 `BLOCKED`（`ConfigCompatibility.kt:36-57`），旧 UI 只是置灰子项；`TimCompatibilityEngine` 与旧诊断的匹配口径也不同（严格版本/签名 vs 仅版本名/Code WARN）。集成时必须统一 finding/UI 文案和生效门槛，不能一边显示“已应用”一边让未验证环境继续安装。

### 8.2 尚未验证/未完成事项

- **阶段 C 集成仍大量未实现/未测试**：已有的是 §1.6 的纯逻辑与 10 个单测；统一 ConfigCatalog/类型校验器、把 `ConfigCompatibility`/`TimCompatibilityEngine` 接入主链路、六预设、用户自定义、迁移器、回滚快照、批量变更记录均为文档方案，尚未实现或接线；本次没有修改源码、测试、构建或现有文档。
- **真机/系统边界**：近轮审计明确未在设备执行 SAF 导入导出、真实配置导入的高风险确认交互、TIM 重启/多进程应用链路及 Android 8–11 的 XSharedPreferences/Provider 行为（参见 `docs/ROUND3_STAGE1_AUDIT.md:658-665`；Round 2 文档 `docs/ROUND2_FINAL_VERIFICATION.md:167-176` 也列了旧系统未验证范围）。本文件不把这些记为已验证。
- **TIM 版本证据**：当前只有全局 4.1.0.4050 目标；`TimCompatibilityEngine` 仅能对已传入的包/版本/签名/SDK 做纯逻辑判定，其他 TIM 版本、未来版本、不同进程的 Hook 实际命中/兼容性未验证；不能由 `scopes` 字符串、旧诊断 `WARN` 或引擎默认 `FeatureTarget` 推出逐功能已实测兼容。
- **互斥/冲突实证**：当前没有经代码 + 测试证实的生产硬互斥对；`hideTabUnread` 与未来精确未读数是未实现的设计预留，仅有测试夹具 `exactUnreadCount` 演示 POTENTIAL 提示，不得据此生成生产阻断规则。未来新增规则前需补真实 Hook 路径证据与回归测试。
- **新纯逻辑的接线/边界验证**：`ConfigCompatibility`/`TimCompatibilityEngine`/`TimEnvironmentDetector` 目前只做纯逻辑/本地探测；尚未验证它们在备份导入、预设应用、诊断页、HookEntry 版本门禁中的映射与兼容行为，也尚无 Android 8–11 真机结果。
- **多进程 applied 快照**：`applied_json` 目前是单槽最近一次上报；某进程的快照不证明所有进程已生效。阶段 C 的 pending 提示仍只能说明“最近快照”，多进程语义需另行设计/验证。
- **配置类型错误实际表现**：`Config.init` 宽 try 的具体异常触发频率、Android 各版本 `XSharedPreferences` 对错误类型的行为未做真机覆盖；风险来自静态代码路径，不能当作已发生的线上故障。
- **数据导入的边界编码**：`MainActivity.kt:1802-1815` 的 512 KiB 是按字符计；UTF-8 多字节字符、异常内容/超大文件在不同 ContentProvider 的实现差异未实测；实现字节上限时需补测试。

---

## 附录 A：42 个布尔 key 清单（当前工作树）

> 所有键均取自 `Config.kt:85-128` 与 `FeatureRegistry.kt:373-668`，当前二者一致；`默认` 为 `defaultOn`，`风险` 后括号为 `dependsOn`。`warning=true` 仅 `spoofAppId`、`hideQZoneVipTip`、`channelProxyBlock`。`debugLog` 为独立配置项，不绑定 Hook。

| 分类 | key | 默认 | 风险（依赖） |
|---|---|---|---|
| identity | `identity` | 开 | LOW |
| identity | `spoofQua` | 开 | LOW（`identity`） |
| identity | `spoofAppId` | 关 | HIGH（`identity`） |
| identity | `spoofOnlyOutsideAuth` | 开 | LOW（`identity`） |
| identity | `featureUnlock` | 开 | LOW |
| identity | `unlockMiniApp` | 开 | LOW（`featureUnlock`） |
| message | `antiRecall` | 开 | LOW |
| message | `keepRecallContent` | 开 | LOW（`antiRecall`） |
| message | `blockLegacyRevoke` | 开 | LOW（`antiRecall`） |
| message | `recallTipRewrite` | 开 | LOW（`antiRecall`） |
| message | `unlockLeftSlip` | 开 | LOW |
| message | `flashPicAsImage` | 开 | LOW |
| message | `disableBigEmoji` | 关 | LOW |
| message | `accurateGagTime` | 开 | LOW |
| message | `chatInputHint` | 开 | LOW |
| message | `disableLeftSwipeVibrate` | 开 | LOW |
| card_link | `fixWebViewUa` | 开 | LOW |
| card_link | `arkClickBypass` | 开 | LOW |
| card_link | `cardFallback` | 开 | LOW |
| card_link | `miniAppToLink` | 开 | LOW |
| card_link | `miniAppBrowser` | 开 | LOW |
| card_link | `noApplet` | 开 | LOW |
| ui_clean | `timMineEntry` | 开 | LOW |
| ui_clean | `profileSelectable` | 开 | LOW |
| ui_clean | `hideTabUnread` | 开 | LOW |
| ui_clean | `galleryTransparentBg` | 开 | LOW |
| ui_clean | `hideQZoneAd` | 开 | LOW |
| ui_clean | `hideQZoneVipTip` | 关 | MEDIUM |
| ui_clean | `removeQbossAd` | 开 | LOW |
| ui_clean | `hideQZoneBanner` | 开 | LOW |
| ui_clean | `removeDotOne` | 开 | LOW |
| ui_clean | `offRelationship` | 开 | LOW |
| group | `fullTroopJoinTime` | 开 | LOW |
| group | `sortAtList` | 开 | LOW |
| group | `unlockTroopTitles` | 开 | LOW |
| send_share | `autoSendOriginalPhoto` | 开 | LOW |
| send_share | `removeSelectedMediaLimit` | 开 | LOW |
| send_share | `removeShareLimit` | 开 | LOW |
| system | `suppressUpdateDialog` | 开 | LOW |
| system | `channelProxyBlock` | 关 | HIGH |
| system | `disableCrashReport` | 开 | LOW |
| system | `debugLog` | 开 | LOW（无 Hook 模块） |

**链接 key（appearance/settings 也在现有备份白名单中）：**

| 域 | key | 默认 | 现有校验/说明 |
|---|---|---|---|
| linkRules | `linkPkgBili` | `""` | `RuleEngine.validatePackage`；`ConfigProvider.link` 跨进程同步 |
| linkRules | `linkPkgXhs` | `""` | 同上 |
| linkRules | `linkOpenRules` | `""` | `RuleEngine.parseExtraRules`（`domain=package`，首 `=` 或 `,` 分隔） |
| appearance | `uiStyle` | `"miuix"` | `miuix` / `material` |
| appearance | `colorMode` | `"system"` | `system` / `light` / `dark` |
| appearance | `monet` | `true` | Boolean |
| appearance | `themeSeed` | `0` | 现为 Int；建议范围校验见 §2.3 |
| settings | `autoUpdate` | `true` | Boolean |

---

## 附录 B：主要证据索引

| 主题 | 证据位置 |
|---|---|
| 42 布尔 + 3 链接定义 | `Config.kt:17-81,84-128,132-185` |
| FeatureRegistry 结构/计数/依赖 | `FeatureRegistry.kt:8-36,53-61,63-371,373-668,670-718,737-745` |
| Provider 注册表派生校验 | `ConfigProvider.kt:26-49,53-81,134-160` |
| applied 精确键集合约束 | `TelemetryPayloadValidator.kt:40-42,104-127,175-203` |
| 备份格式/白名单/解析 | `BackupManager.kt:9-28,30-70,73-135,138-140` |
| 导入导出 UI、预览、确认、应用 | `MainActivity.kt:1705-1745,1787-1825,1835-1916,1918-1978` |
| 当前预设三者与 preview/apply | `MainActivity.kt:1981-1988,1990-2022,2024-2071,2073-2100` |
| 单独开关写入/待重启差异 | `MainActivity.kt:2548-2568,2570-2609` |
| 运行诊断（TIM 版本、规则、配置生效） | `MainActivity.kt:3479-3532,3622-3654` |
| 变更记录存储/上限/旧结构回退 | `DiagnosticsStore.kt:20-21,33-39,52-59,112-117,151-160,180-191` |
| 依赖运行时的 Hook 安装分支 | `HookEntry.kt:53-63,89-98,126,137-151,156-167`；`IdentityHook.kt:33-41,92-94,112-124`；`FeatureUnlockHook.kt:29-31`；`AntiRecallHook.kt:56-68,253-278`；`MiniAppHook.kt:15-27,52-57` |
| 链接格式/路由 | `RuleEngine.kt:53-61,84-110,116-139`；`LinkRouter.kt:29-46` |
| 并行纯逻辑：依赖/关系 | `config/ConfigCompatibility.kt:8-82`；`app/src/test/java/com/bt7274/config/ConfigCompatibilityTest.kt:1-71` |
| 并行纯逻辑：TIM 环境/兼容 | `compat/TimCompatibility.kt:12-95`；`compat/TimEnvironmentDetector.kt:13-56`；`app/src/test/java/com/bt7274/compat/TimCompatibilityTest.kt:1-81` |
| 旧审计/验证基线 | `docs/ROUND3_STAGE1_AUDIT.md:545-552,591-596,635-641,658-665`；`docs/ROUND2_FINAL_VERIFICATION.md:5,130,164,167-176` |
