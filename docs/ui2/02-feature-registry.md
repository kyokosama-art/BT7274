# BT7274 UI 2.0 · Feature Registry 与运行数据规格

> Phase 0 草案，基于 **BT7274 v4.1.1** 源码审计：`HookEntry.kt`、`Config.kt`、`hooks/*.kt`、`ConfigProvider.kt`、`LinkRouter.kt`。
> 完整目录（33 模块 / 41 开关 / 分类 / 默认值 / 风险 / 依赖 / 预设 / 规则配置）见 [feature-catalog.generated.md](feature-catalog.generated.md)；机器可读草案见 [feature-registry.draft.json](feature-registry.draft.json)。

## 1. 源码审计结论（先纠正旧文案）

| 项目 | 旧文案 / 界面 | v4.1.1 源码实际 | 处理 |
|---|---:|---:|---|
| Hook 安装入口 | 32 个 | **33 个**（`HookEntry` 中 33 个 `*Hook.install`；v3.4 新增 `LinkJumpHook`） | registry 统计为 33；首页、README、关于页不再写死 32 |
| 布尔开关 | 41 | **41**（`Config` 中 41 个 `@Volatile var ... = Boolean`） | 全部纳入 registry，key 原样保留 |
| 默认开启 / 关闭 | — | **38 开 / 3 关** | 3 个默认关：`spoofAppId`、`hideQZoneVipTip`、`channelProxyBlock`，同时都是警告项 |
| 链接规则配置 | 3 个输入 | `linkPkgBili`、`linkPkgXhs`、`linkOpenRules` 三个字符串 | 规则中心管理；不属于 41 个布尔开关 |
| 独立配置项 | — | `debugLog` 不绑定任何 Hook，只控制 `L.dbg()` | 归入「系统与隐私 / 调试日志」，共 41 项之一 |
| 模块日志 | `L.safe(tag){...}` 仅异常时记 MISS | 多数成功安装没有结构化状态 | Phase 1 增加 `HookHealth` 上报，不能由开关推断正常 |

**分类统计（7 类，合计 33 模块 / 41 开关）**：身份与解锁 2/6、消息增强 6/9、卡片与链接 6/6（含 0 开关的 LinkJumpHook）、界面净化 10/10、群组增强 3/3、发送与分享 3/3、系统与隐私 3/4（AntiUpdate、ChannelProxy、DisableCrashReport + 独立 debugLog）。完整表格见生成目录。

## 2. Registry 数据模型（Phase 1 落地为 `FeatureRegistry.kt`）

```kotlin
enum class Risk { LOW, MEDIUM, HIGH }
enum class ApplyMode { IMMEDIATE, TIM_RESTART }
enum class Category { IDENTITY, MESSAGE, CARD_LINK, UI_CLEAN, GROUP, SEND_SHARE, SYSTEM }

data class ToggleSpec(
    val key: String,                 // 与 SharedPreferences / Config 完全一致的 key
    val title: String,               // 列表 / 详情标题
    val summary: String,             // 列表一行摘要（不超过 ~28 个汉字）
    val description: String,         // 详情页完整说明（人话）
    val mechanism: String,           // 详情页「工作机制」：Hook 目标、行为、边界
    val risk: Risk,
    val warning: Boolean,            // 是否用警告视觉权重（3 个默认关项）
    val defaultOn: Boolean,
    val applyMode: ApplyMode,
    val category: Category,
    val moduleId: String?,           // 所属 Hook 模块；debugLog 为 null
    val dependsOn: List<String> = emptyList(), // 父项 key；父项关时子项置灰
    val sideEffects: List<String> = emptyList(),
    val keywords: List<String> = emptyList()   // 搜索别名（如 撤回/recall/防撤回）
)

data class HookModuleSpec(
    val id: String,
    val hookClass: String,
    val title: String,
    val summary: String,
    val category: Category,
    val icon: String,                // Material Symbols 名称
    val toggleKeys: List<String>,    // 空表示规则驱动（LinkJumpHook）
    val scopes: String,              // 安装进程范围（来自 HookEntry）
    val applyMode: ApplyMode,
    val mechanism: String,           // 详情页「工作机制」
    val logTag: String,              // HookEntry 的 L.safe tag，如 mod:identity
    val ruleDriven: Boolean = false
)
```

- `toggleKeys` 扁平查询：`FeatureRegistry.toggle(key)`；按分类：[`FeatureRegistry.modulesByCategory(category)`]。
- **唯一数据源**：功能中心、首页概览、详情页、预设、依赖检测、备份白名单、变更记录、诊断全部读同一份 registry；禁止在 Activity 里再硬编码开关名称/顺序。
- 旧 v4.1.1 `MainActivity` 里的 41 行 `Row(...)` 在 Phase 2 删除，由 registry 生成。

## 3. 生效方式（ApplyMode）与“待重启”

- **当前真实情况**：41 个布尔配置由 TIM 进程在 `HookEntry.handleLoadPackage → Config.init()` 时读取，Hook 是否安装也取决于这些值（`if (Config.x) safe { XHook.install }`）。因此 41 个开关当前都是 `TIM_RESTART`；`debugLog` 也由 TIM 进程启动时读取，仍是 `TIM_RESTART`。
- **链接规则**是例外：`LinkJumpHook` 在主进程无条件安装，`LinkRouter` 每次点击通过 `ConfigProvider.call("link")` 取最新 `linkPkgBili/linkPkgXhs/linkOpenRules`（1.5s 节流），所以 3 个规则配置为 `IMMEDIATE`，**不进待重启计数**。
- **应用外观设置**（`uiStyle` 等）只影响模块 App 自己，`IMMEDIATE` 或 `recreate()` 即时生效，与 TIM 无关。
- `Config` 必须记录**已加载快照**：TIM 进程启动、`Config.init()` 完成后，把当时的 41 个布尔值（或 hash + 完整 map）通过 `ConfigProvider.call("markApplied", extras)` 上报给模块 App 进程保存为 `appliedSnapshot`。UI 的“待重启”= 当前 prefs 的 registry 布尔项 vs `appliedSnapshot` 的差异；快照缺失时显示“尚未收到 TIM 加载记录”，不臆测。
- 待重启横幅只在 `diff.isNotEmpty()` 时出现；点击进入日志中心的“配置变更 / 待生效”视图，列出每个 diff key 的「已保存值 → 生效值」。
- 预设/导入应用后立即计算 diff；链接规则变化不触发横幅。

## 4. 运行日志与 Hook 健康度（真实数据设计）

### 4.1 数据结构

```kotlin
enum class HookStatus { INSTALLED, SKIPPED, MISS, ERROR, UNKNOWN }

data class HookReport(
    val moduleId: String,       // registry id；未匹配到模块的 tag 归入 UNMAPPED
    val hookTag: String,        // 如 mod:identity
    val proc: String,           // com.tencent.tim / :MSF / :peak / :tool ...
    val status: HookStatus,
    val message: String,
    val reportedAt: Long,
    val pid: Int,
    val moduleVersion: String   // v5.0
)

data class Heartbeat(
    val proc: String, val pid: Int, val moduleVersion: String,
    val timVersionName: String, val timVersionCode: Long,
    val startedAt: Long
)
```

### 4.2 采集方式

- 跨进程传输仍走模块 App 的 `ConfigProvider`（`content://com.bt7274.config`，导出只读/受限写；新增 `call` 方法：`reportHook`、`markApplied`、`heartbeat`、`reportEvent`、`configChanged`）。不依赖模块私有 prefs 的世界可读权限。
- **HookEntry**：在每个 `L.safe(tag) { Hook.install(...) }` 完成后上报 `INSTALLED`；条件不满足（开关关闭）上报 `SKIPPED`；`L.safe` catch 异常上报 `ERROR`（消息含异常类型与类名/方法名）；Hook 内部 `L.safe` 的 MISS 通过回调上报 `MISS`。
- 当前很多 Hook 的 `install(cl)` 没有明确返回成功/失败，只是内部用 `L.safe` 捕获异常；Phase 1 需要把安装入口改为返回 `HookInstallResult` 或在安装结束上报；`L.hookReturn` 等已记录 OK 的路径可直接映射 `INSTALLED`。
- **心跳**：TIM 主进程 `handleLoadPackage` 时先写内存队列；等 `Application.onCreate`/`ActivityThread` 可用上下文时通过 ContentResolver 上报（避免 attach 早期没有 Context）。每个进程可上报自己的 pid/proc；UI 只把最近一次心跳视为“当前运行”。
- **策略**：日志/报告在模块 App 的 `filesDir/diagnostics/` 或 prefs 环形缓冲保存：最近 300 条事件、每模块最近一次报告、最近 8 次心跳；写满滚动淘汰；不包含账号、票据、Cookie、设备标识。
- **作用域**：App 无法直接读取 LSPosed 授权的作用域列表；作用域是否正确只能通过“是否收到 TIM 进程心跳/报告”间接判断。没有心跳时诊断结果必须是 `INCONCLUSIVE / 未收到心跳`，提示“请在 LSPosed 中确认 BT7274 已勾选 com.tencent.tim 并重启 TIM”，不能显示“作用域正常”或“模块未启用”这类臆断。

### 4.3 状态聚合规则

| 场景 | 功能中心 / 健康度显示 |
|---|---|
| 开关关闭（SKIPPED） | `已关闭`（不算异常） |
| 该模块所有期望进程均 INSTALLED，且无 MISS/ERROR | `正常` |
| 任一进程 ERROR，或主进程 MISS | `异常`（展开看进程与原因） |
| 部分进程有报告、部分缺失且整体无错误 | `部分正常 / 待检查` |
| 没有收到该模块任何报告（且 TIM 无心跳） | `待检查`（不要写“正常”） |
| 开启但所有目标进程都 SKIPPED/MISS | `未生效` |
| 配置修改后未重启 TIM | 模块健康仍显示上次运行状态，另由“待生效”徽标标注新值 |

### 4.4 日志中心分类

- `初始化`：HookEntry 收到 load、Config.init 完成、各模块安装开始/结束。
- `Hook 成功`：INSTALLED / hook OK。
- `Hook MISS`：目标类/方法找不到，含 tag、进程、类名。
- `异常`：ERROR / 未捕获 Throwable（经 L.safe 包装，不让宿主崩）。
- `配置变更`：来自 UI/预设/导入的 `configChanged` 事件（见 §6）。
- 过滤条件可叠加：分类 chip + 文本搜索（tag/key/消息）+ 进程（main/:MSF/:peak/...）。支持复制单条日志/导出文本（仅本地日志内容，不含设备信息）。

### 4.5 一键诊断项

1. **TIM 安装与版本**：包名 `com.tencent.tim`，当前 `versionName` 对比预期 `4.1.0.4050`；不一致 → WARN（Hook 可能 MISS，不等于必然失败）。
2. **模块版本与注册**：当前 BT7274 versionName/versionCode；registry 完整性（41 开关 / 33 模块）。
3. **TIM 进程心跳**：最近 30 秒内是否有主进程心跳；无 → INCONCLUSIVE，提示检查 LSPosed 作用域/强制重启 TIM。
4. **Hook 健康汇总**：INSTALLED / SKIPPED / MISS / ERROR / UNKNOWN 计数，列出异常模块（来自真实报告）。
5. **待重启差异**：当前 prefs vs `appliedSnapshot` 的 key 列表。
6. **规则校验**：检查 `linkPkgBili`、`linkPkgXhs`、`linkOpenRules` 的包名/域名格式与冲突；只报告规则是否合法，不声称 APP 一定可深链（需实际 resolve）。
7. **诊断结果**：`PASS` / `WARN` / `FAIL` / `INCONCLUSIVE` 四档；每项附一句可执行建议；可一键复制诊断文本。

## 5. 规则中心与 RuleEngine

- **存储兼容**：继续使用 `linkPkgBili`（默认 `""`）、`linkPkgXhs`（默认 `""`）、`linkOpenRules`（默认 `""`，每行 `domain=package`，`#` 开头为注释）。v5.0 不破坏旧格式；规则中心编辑这些 key 时通过同一 SharedPreferences 写入（`commit` + `makePrefsWorldReadable`），`ConfigProvider.call("link")` 实时返回。
- **内置域名**（来自 `LinkRouter`）：
  - 哔哩哔哩：`bilibili.com`、`b23.tv`、`bili2233.cn`、`bili22.cn`、`bili33.cn`。
  - 小红书：`xiaohongshu.com`、`xhslink.com`、`xhs.cn`、`xiaohongshu.net`。
- **匹配优先级**：自定义 `linkOpenRules` 逐行匹配（按行序，第一个命中即用）→ 内置哔哩哔哩 → 内置小红书；`host == domain || host.endsWith(".$domain")`；域名大小写不敏感；package 必须匹配 `^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z0-9_]+)+$`。
- **目标解析**：配置包名非空且格式合法 → `PackageManager.getApplicationInfo` 判断是否安装；未安装：不跳转，回退原浏览器/原逻辑，并在规则中心标注“未安装”。已安装：`Intent(ACTION_VIEW, uri).setPackage(pkg)`，若 `resolveActivity` 命中则深链；否则 `getLaunchIntentForPackage(pkg)` 打开 APP 主界面；无启动 Intent 则回退浏览器。
- **规则中心 UI 操作**：默认处理方式固定显示“系统浏览器”（兜底）；应用规则两张卡（哔哩哔哩 / 小红书）：包名输入/修改、匹配域展示、已配置/未配置、目标 APP 已安装/未安装状态、清除按钮；自定义规则列表：domain → package、来源（自定义）、编辑/删除、添加规则；保存时校验：域名不能包含协议/路径/端口/通配符（仅允许 host 及其子域匹配）、package 格式、空值处理、完全重复冲突（后出现的同 domain 提示覆盖/忽略）。
- **URL 测试器**：输入任意 http(s) URL → 输出：规范化 host、命中的规则（自定义第 N 行 / 内置哔哩哔哩 / 内置小红书 / 无 → 浏览器兜底）、目标包名、是否已安装、将采用的动作（深链 / 打开主界面 / 浏览器）。纯函数 `RuleEngine.match(url, rules, installedChecker)` 与 `LinkRouter` 共用；UI 进程没有目标 APP 时用 `PackageManager` 查询安装状态（`QUERY_ALL_PACKAGES` 已声明）。
- **REST 变更联动**：规则保存后立即生效（无需重启 TIM）；规则中心的测试结果与 TIM 内实际行为必须一致（同一 RuleEngine、同一包名解析顺序）。

## 6. 配置备份、预设、变更记录

### 6.1 变更记录（ChangeLog）

```kotlin
data class ConfigChange(
    val timestamp: Long,
    val key: String,
    val before: String?,     // 布尔值 "true"/"false" 或规则旧值
    val after: String?,
    val source: String,      // "ui" / "preset" / "import" / "restore"
    val applyMode: ApplyMode,
    val moduleVersion: String
)
```

- 仅记录通过 BT7274 UI 发生的修改（包括单开关、预设、导入、恢复）；外部直接改 prefs 不记录。
- 环形保留最近 100 条；展示在「日志 → 配置变更」；首页“待重启”查看变更记录跳到该页并带 `pending` 过滤。
- 不记录账号/设备信息；规则字符串可能包含用户填写的包名（非敏感），原样记录 but 详情展示可折叠。

### 6.2 预设（Preset）

- 预设定义在 `FeatureRegistry.PRESETS`，**只操作 41 个布尔开关**；不改链接规则、外观、更新设置、`lastRunVersionCode`；不写 `appliedSnapshot`。
- 应用前预览：列出“将开启 / 将关闭 / 因父项关闭将失效的子项 / 风险项”；应用后展示“已应用，N 项需重启 TIM 生效”，并写入 ChangeLog（source=preset，每个 key 一条或合并批次 + 明细）。
- 具体草案（与生成目录一致；Phase 2 实现前确认）：
  - **极简模式**：仅开启「消息增强 + 界面净化」中 `defaultOn=true && risk=LOW` 的项（18 项），其余 23 项关闭；不改变链接规则。
  - **日常模式（推荐）**：开启所有 `defaultOn=true && risk=LOW` 的项（38 项）；三个默认关闭项保持关闭；等同于“恢复推荐默认”。
  - **完整增强**：日常模式基础上，`hideQZoneVipTip`（MEDIUM，默认关）需在预览页二次确认后才开启；`spoofAppId`、`channelProxyBlock`（HIGH）**永不自动开启**，预览页提供“去详情手动开启”链接，用户必须在详情页单独二次确认。
  - **自定义**：不做任何修改，只展示当前值与差异。
- 依赖处理：关闭父项时同时把其子项在预览中标为“将随父项停用”，但不擅自清除用户已保存的子项 preference；父项重新开启后子项保持用户原值。预设应用时如包含父项关闭，子项值按预设结果写入（并在 diff 中标注原因）。

### 6.3 备份与恢复

- 导出通过 SAF `ACTION_CREATE_DOCUMENT`（`application/json`，建议文件名 `BT7274-backup-v5.0-YYYYMMDD-HHmm.json`）；导入通过 `ACTION_OPEN_DOCUMENT` 读取并校验，不申请存储权限。
- Schema：

```json
{
  "schema": 1,
  "app": "BT7274",
  "appVersion": "5.0",
  "exportedAt": 1766800000000,
  "toggles": { "identity": true, "spoofAppId": false, "...": "41 keys" },
  "linkRules": { "linkPkgBili": "com.example.piliplus", "linkPkgXhs": "com.xingin.xhs", "linkOpenRules": "example.com=com.example.app" },
  "appearance": { "uiStyle": "miuix", "colorMode": "system", "monet": true, "themeSeed": null },
  "settings": { "autoUpdate": true }
}
```

- **白名单**：仅 41 个 registry 布尔 key、3 个链接规则字符串、`uiStyle` / 计划中的外观 key、`autoUpdate`；`linkOpenRules` 以原始多行字符串保存（或结构化 rules 数组 + 还原；v5.0 先保持字符串兼容）。
- **明确排除**：`appliedSnapshot`、`lastRunVersionCode`、hook 诊断/日志/心跳、`pendingInstall`、APK 文件、任何设备标识/账号/票据/Cookie/文件路径、GitHub 请求缓存等运行态数据。
- **导入校验**：`schema` 必须为 1 且 `app=="BT7274"`；未知 key 忽略并在结果页列出；类型不符（布尔应为 bool、规则应为 string）跳过该字段；`spoofAppId`/`channelProxyBlock` 若在备份中为 true，导入前单独风险确认；`hideQZoneVipTip=true` 单独警告确认；导入默认只预览差异，用户点“应用导入”才写入；应用后记录 ChangeLog（source=import），链接规则立即生效，其余进入待重启 diff。
- 备份不包含登录态，因此换机/重装后可恢复配置但不会恢复任何账号数据。

## 7. 文档卫生（实现时同步修正）

v4.1.1 README/NOTICE 中以下旧表述在 v5.0 实现时必须修正：

1. “32 个模块 / 32 个 Hook 模块” → **33 个 Hook 安装模块**（registry 动态计数）。
2. “不会联网 / 没有网络权限” → 现有 `INTERNET`（仅 GitHub Releases 更新）与 `QUERY_ALL_PACKAGES`（链接跳转查询/拉起 APP）；隐私表述改为“仅访问 GitHub Releases API，不采集/不上报本地数据”。
3. “链接规则需强停 TIM 重启生效” → v3.4.1 起 ConfigProvider 点击时同步，链接规则即时生效；只有布尔 Hook 开关需要重启 TIM。
4. “v4.1.1 深色/浅色双主题” → v5.0 新增外观设置（浅色/深色/跟随系统、Monet 开关、主色）落地后按实现更新。
5. Hook 健康度/首页状态：只描述真实采集链路，不宣传尚未覆盖的“作用域自动校验”。
