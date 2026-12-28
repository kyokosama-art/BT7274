# BT7274 TIM 兼容性引擎设计（阶段 E）

> 文档性质：阶段 E 架构设计，不是“已实现”声明，也不是 TIM 其他版本的兼容性公告。本文件只新增本文档，不修改源码、现有文档、测试或构建文件，不执行 git commit/push。
>
> 证据截点：仓库 `work/ui2_stage2/bt7274-ui20`，分支 `round3/engineering-excellence`。当前源码为 BT7274 **5.3.0 / versionCode 39**；文档核对时 `FeatureRegistry.kt` 有 **34 个 `ModuleSpec`、42 个 `ToggleSpec`**（与 `Config.snapshot()` 的 42 个 key 一致）；后续新增 `no_seq_hint`/`noSeqHint`、`exact_unread_count`/`exactUnreadCount` 与 `system_emoji`/`systemEmoji` 后当前为 **37 个 `ModuleSpec`、45 个 `ToggleSpec`**，原有 key 未改名/删除。`README.md` 与 R1 中的旧计数属于历史口径；正文表格按 34/42 基线描述，新增项按实际动态计数理解。
>
> 关键结论：**当前实现是“按包名/进程注册 Hook + 逐模块 opportunistically 安装 + 版本展示/安装事件上报”，还不是兼容性引擎。** 唯一有实证基线的 TIM 目标是 **`com.tencent.tim` 4.1.0 / versionCode 4050**；其他 TIM 版本未验证，不得宣称已支持。仓库内真机记录仅覆盖 Android 17 的部分场景；`minSdk 26` 是构建下限，不等于 Android 8–16 已验证。
>
> **2026-12-29 真机补证**：Xiaomi 25102RKBEC / Android 17 (API 37) / LSPosed 2.2.3 真机上，`TimCompatibilityEngine` + 检测器实际显示“TIM 4.1.0/4050 + 官方签名已核验 / 目标已验证”（TIM 实测签名 `aa06629a...`）；`HookEntry` 仍未按版本/签名做逐 Hook 安装门禁，Android 8–16 与其它 TIM 版本未验证。详见 `docs/testing/DEVICE_VERIFICATION_2026-12-29.md`。

## 0. 阅读约定与证据等级

全文区分以下证据等级，界面和报告中不得把低等级证据写成高等级结论：

| 标记 | 含义 | 可以证明 | 不能证明 |
|---|---|---|---|
| **【静态-点】** | 当前 Kotlin 源码或 TIM APK/JADX 中的类、方法、字段存在性 | 目标点及其代码形态 | 真实设备上一定命中、业务一定生效 |
| **【静态-链】** | 反编译代码或研究报告中给出的调用链/结构关系 | 在样本上的调用关系 | 所有入口、运行时线程、未来版本仍如此 |
| **【JVM】** | 纯 Kotlin/JVM 单测或构建结果 | 纯策略、校验器、序列化等确定性逻辑 | Hook、Android Framework、原生回调、服务端行为 |
| **【动态-历史】** | 仓库既有报告记录的真机日志（未在本阶段重新执行） | 记录当时的进程/版本/场景 | 未覆盖的功能、设备、Android 或 TIM 版本 |
| **【未验证】** | 有设计/静态线索，但缺运行证据 | 需要继续验证 | 不应在界面显示为“已支持/正常” |
| **【缺失】** | 目标身份、签名或结构尚不完整 | 应视为当前无法做确定性匹配 | 不得靠模糊匹配猜测补齐 |

本阶段只读到的关键证据：

1. **【静态-点】** [`FeatureRegistry.kt`](../../app/src/main/java/com/bt7274/ui/data/FeatureRegistry.kt)：目标包名 `com.tencent.tim`，`EXPECTED_TIM_VERSION = "4.1.0.4050"`，另有 `EXPECTED_TIM_VERSION_NAME = "4.1.0"` 和 `EXPECTED_TIM_VERSION_CODE = 4050L`；34 个模块、42 个开关。
2. **【静态-点】** [`HookEntry.kt`](../../app/src/main/java/com/bt7274/HookEntry.kt)：`handleLoadPackage` 只按 `lpparam.packageName != Config.TARGET_PKG` 过滤；不读 TIM 版本、不验 APK 签名、不读 Android SDK；按 `processName` 后缀/包含关系分组注册。
3. **【静态-点】** [`ProviderAccessPolicy.kt`](../../app/src/main/java/com/bt7274/security/ProviderAccessPolicy.kt)：固定官方 TIM 签名证书 SHA-256 `aa06629a932c0554aac4eb180cbc1c6c68dfa33cf8475936cf3a2beab11a5f36`（注释注明 4.1.0/4050、单签名）；`ConfigProvider.kt` 在 API 28+ 读 `signingInfo.apkContentsSigners`，API 26–27 读 `info.signatures`，读取失败 fail-closed。**这只保护 Provider 调用方身份，不参与 HookEntry 的 Hook 安装门禁。**
4. **【静态-点】** [`Telemetry.kt`](../../app/src/main/java/com/bt7274/Telemetry.kt) / [`DiagnosticsStore.kt`](../../app/src/main/java/com/bt7274/diagnostics/DiagnosticsStore.kt)：心跳上报 `proc`、`pid`、`moduleVersion`、`timVersionName`、`timVersionCode`；没有 `packageName`、签名摘要、Android 版本或兼容性状态。`DiagnosticsStore` 只保存**一个**最新 `heartbeat_json`，不同进程会相互覆盖。
5. **【静态-点】** [`MainActivity.kt`](../../app/src/main/java/com/bt7274/ui/MainActivity.kt)：首页和 `runDiagnosis()` 的版本匹配使用 `versionCode == 4050 || versionName == "4.1.0" || versionName.startsWith("4.1.0.")`；没有签名、Android 或目标规格核对。
6. **【静态-点】** [`HookRuntime.kt`](../../app/src/main/java/com/bt7274/runtime/HookRuntime.kt)：当前工作树已有 `HookLifecycle`（`UNINITIALIZED/RESOLVING/INSTALLING/INSTALLED/ACTIVE/DEGRADED/FAILED/DISABLED/UNSUPPORTED`）与目标版本字段，但它是**运行生命周期模型**，不是版本/目标兼容性矩阵；当前也没有把完整环境指纹、目标和差异持久化到兼容性报告。运行态细节见 [`HOOK_RUNTIME.md`](HOOK_RUNTIME.md)。
7. **【静态/JADX】** [`TIM_FEATURE_RESEARCH_R1.md`](../research/TIM_FEATURE_RESEARCH_R1.md)：8 项候选增强的目标来自 TIM 4.1.0.4050 APK 的 JADX 静态反编译；报告明确“没有真机 LSPosed 动态 Hook 实验日志，所有动态行为均待真机验证”。
8. **【JVM + 用户验收】** [`PROTOTYPE1_DISABLE_BIG_EMOJI.md`](../research/PROTOTYPE1_DISABLE_BIG_EMOJI.md)：修订版用静态调用链定位 8 个发送入口和 `t.b(String)`；JVM 单测与 Release 构建成功。按任务书，Prototype 1 已由用户完成真机验证并正式验收通过，不得重新标记为待验证；具体真机日志由用户/验收方留存。
9. **【动态-历史】** [`ROUND2_FINAL_VERIFICATION.md`](../ROUND2_FINAL_VERIFICATION.md)、[`OPTIMIZATION_FINAL_REPORT.md`](../OPTIMIZATION_FINAL_REPORT.md)、[`ROUND3_STAGE1_AUDIT.md`](../ROUND3_STAGE1_AUDIT.md)：记录过 Android 17 / TIM 4.1.0 (4050) 设备上的 Provider 合法/拒绝路径、心跳/已加载快照/UI 回归；同时明确 Android 8–11 未实机覆盖、Stage 1 未操作真机。它们不能替代逐功能的真机命中/业务验收。
10. **【静态-点】** `README.md` / `PUBLISHING.md` 只声明目标为 TIM 4.1.0.4050、Android 8.0+、LSPosed API 93+，没有给出其他 TIM 版本的已验证矩阵。
11. **【JVM 实现】【工作区新增】** `app/src/main/java/com/bt7274/compat/TimCompatibility.kt` 已提供纯 Kotlin 的 `TimCompatibilityEngine`，按 `(packageName, versionName/versionCode, signerSha256s, androidSdk)` 做 fail-closed 判定；官方 TIM 4.1.0/4050 + 官方单签名才为 `SUPPORTED`，版本相同但签名未核验为 `PARTIAL`，其它版本为 `UNSUPPORTED`；`TimCompatibilityTest` 5 项通过。Android 侧 `TimEnvironmentDetector` 已读取包信息/签名并在读取失败时返回 fail-closed 环境；**已接入首页目标卡与诊断页 `runDiagnosis`**，尚未接入跨进程报告与逐模块兼容 UI。此处仍不代表 HookEntry 已按版本/签名门禁。

---

## 1. E1 — TIM 环境识别

### 1.1 必须识别的环境要素

| 要素 | 建议字段 | 说明 | 当前状态 |
|---|---|---|---|
| 包名 | `packageName` | 必须为 `com.tencent.tim` | HookEntry 已精确过滤；心跳未带此字段 |
| TIM 版本名 | `versionName` | 例如设备上的 `4.1.0`，与构建号共同组成显示标签 `4.1.0.4050` | 心跳/UI 已读取；HookEntry 未校验 |
| TIM 版本号 | `versionCode` | 4.1.0/4050 的 `4050`；版本识别的必要组成 | 心跳/UI 已读取；HookEntry 未校验 |
| APK 签名证书摘要 | `signerSha256s[]` | 证书 DER 的 SHA-256 小写十六进制；官方 4.1.0/4050 期望单签名摘要 | Provider 访问策略已有；HookEntry/心跳/状态展示没有 |
| Android 版本 | `androidSdkInt`、`androidRelease` | 运行时 SDK 与发布串；最小 SDK 26 只是编译下限 | 仅在构建配置/主题判断中出现；未上报、未参与支持判定 |
| 目标进程 | `processName`、`processRole` | `com.tencent.tim` 主进程及各子进程；同一 TIM 包不同进程可加载不同 dex | HookEntry 已有进程分组；心跳只有 `proc`，无结构化角色 |
| 支持状态 | `environmentVerdict`、`profileId` | 精确支持 / 未验证 / 不支持 / 身份不符 / 检测失败 | 当前只有 UI 的“目标已识别 / 版本不匹配”二态 |
| 检测时间/来源 | `detectedAt`、`source` | 模块 UI 读取、TIM 进程内检测或心跳上报 | 当前无统一结构 |

### 1.2 为什么只看版本号不够

1. **同一版本号不等于同一身份**：包名相同、`versionName/versionCode` 相同仍可能是重打包、改签或非官方变体；必须结合签名摘要。
2. **版本名和版本号不是同一个值**：`EXPECTED_TIM_VERSION` 是复合展示串 `4.1.0.4050`，设备上是 `versionName=4.1.0`、`versionCode=4050`。当前 UI 用 `||` 和 `startsWith("4.1.0.")`，单独命中 `versionCode=4050` 或 `4.1.0.*` 就会显示“目标已识别”，属于误报风险。
3. **TIM 的内部类名/方法名依赖 APK**：当前目标大量使用混淆名（`a`、`b`、`f`、`i`、`H`、`w0` 等）和结构匹配；只比版本不能发现目标是否仍在。
4. **同一 TIM 版本也受 Android Framework 影响**：签名读取 API（API 28+ 与 API 26–27）、View/Activity/Bundle 行为、Provider 调度在旧系统未实证；`minSdk 26` 不是兼容性证明。
5. **多进程加载不同 dex**：主进程、`:MSF`、`:peak`、`:qzone*`、`:mini*`、`:tool`、`:plugins` 等进程的目标可见性不同；只在主进程识别的版本不能说明子进程目标存在。
6. **Hook 安装成功不是功能支持**：`runHook` 正常返回会报 `INSTALLED`；模块内部 `L.safe` 捕获的 `MISS` 会另报一条，且 `hooks.isEmpty()` 等分支可能只打日志。支持结论必须来自目标规格匹配，不是安装事件或开关状态。

### 1.3 现状 vs 提案：环境识别

| 维度 | 当前实现（静态证据） | 提案 |
|---|---|---|
| 包名/进程 | `HookEntry` 精确过滤包名；按进程后缀分组 | 保留精确包名；增加结构化 `ProcessRole`，把进程与 capability 的 `processes` 白名单比较 |
| 版本识别 | 心跳/UI 有 name+code；UI 用 OR/前缀匹配；HookEntry 不拦截 | 以 `(packageName, versionCode, versionName, signer)` 作为严格指纹；任何字段不完整即 `UNVERIFIED/DIFF`，不得 OR 匹配 |
| 签名 | `ProviderAccessPolicy` 校验 IPC 调用方，API 26–27/28+ 分支 | 抽出通用证书摘要读取器供模块 UI、TIM 进程报告复用；Hook 安装前校验官方档案；读取失败不显示绿色 |
| Android | 仅 `minSdk 26` 与真机 Android 17 历史记录 | 采集 `Build.VERSION.SDK_INT/RELEASE`，与每个 `CompatibilityProfile` 的已测 SDK 范围比对；未覆盖范围标 `UNVERIFIED` |
| 状态 | 首页二态、诊断 PASS/WARN；无环境枚举 | 统一环境判定与原因码，传给 E2/E3/E4，不按“装了/开关开了”推断 |
| 报告 | 心跳缺少关键字段，且单槽覆盖 | 新增版本化兼容性报告（E4）；心跳字段保持向后兼容 |

### 1.4 提案数据结构

```kotlin
enum class ProcessRole { MAIN, MSF, PEAK, OPEN_SDK, QZONE, QZONE_VIDEO, MINI, TOOL, PLUGINS, OTHER_TIM }

enum class EnvironmentVerdict {
    SUPPORTED_EXACT,      // 包、签名、版本、Android 均命中已登记档案
    UNVERIFIED,           // 包/签名可识别，但没有该版本/平台的已验证档案
    UNSUPPORTED,          // 明确命中“不支持”档案（例如已声明不兼容的版本/平台）
    IDENTITY_MISMATCH,    // 签名非官方档案、签名集合异常或非 TIM 包
    TARGET_MISSING,       // TIM 未安装
    DETECTION_FAILED      // PackageManager/签名读取异常，结论不可用
}

data class TimEnvironment(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val signerSha256s: List<String>, // 证书 DER 的 SHA-256，小写
    val androidSdkInt: Int,
    val androidRelease: String,
    val processName: String,
    val processRole: ProcessRole,
    val detectedAt: Long,
    val source: DetectionSource // MODULE_UI / TIM_PROCESS / HEARTBEAT
)
```

规则：

- `profileId` 只由已验证的 `CompatibilityProfile` 产生；**没有档案就是 `UNVERIFIED`，不得自动创建“兼容”结论**。
- 官方 TIM 档案要求签名摘要集合**恰好一个**且等于固定官方指纹；多个签名、空集合、读取异常均为 `IDENTITY_MISMATCH` 或 `DETECTION_FAILED`（fail-closed）。
- 版本匹配必须同时核对 `versionName` 与 `versionCode`；`EXPECTED_TIM_VERSION = "4.1.0.4050"` 仅作为展示串，不能替代结构化比较。
- 进程角色只做分类，不因 `processName` 含 `:mini` 就当目标存在；能力仍需按进程白名单和目标解析结果判断。

### 1.5 检测时机与可信来源

```text
模块 App 进程（首页/诊断/报告）
  └─ PackageManager.getPackageInfo("com.tencent.tim", 0)
     + 签名证书摘要（API 28+ GET_SIGNING_CERTIFICATES / API 26–27 GET_SIGNATURES）
     + Build.VERSION.SDK_INT / RELEASE
        ↓
TIM 进程（HookEntry.handleLoadPackage + Application.onCreate）
  ├─ packageName / processName（早识别）
  └─ 取得 Context 后：PackageInfo、签名摘要、Build 版本 → 环境快照
        ↓
既有 ContentProvider（已校验调用方 UID/包名/官方签名）
  └─ 心跳/报告落盘；诊断页按进程展示

```

注意：`HookEntry.handleLoadPackage` 当下没有 `Context`。E1 的实现不能把“先跑所有 Hook、事后发心跳”当成门禁；需要把**早期可得的包名/进程识别**与**取得 Context 后的完整环境核验**分层设计。若严格门禁必须在所有 Hook 之前完成，应由模块 App 侧预检并把可信的档案/允许结果带到 TIM 进程，或让早期 Hook 仅做可延迟安装的最小集合（例如沿用 `Application.onCreate` 延迟路径），不得用反射失败后猜测目标的方式补齐。此段是设计约束，不要求本阶段改代码。

---

## 2. E2 — 每 Hook 独立目标特征

### 2.1 当前实现盘点

当前已有的正确基础：

- 目标类/方法以**硬编码类名**为主，并用 `XposedHelpers.findClass` 精确加载；
- 多个 Hook 已使用 `findAndHookMethod(owner, name, paramTypes...)` 或 `findMethodExact(...)` 的精确签名解析（如 `ChannelProxyHook`、`DisableBigEmojiHook`、`ShowAccurateGaggedTimeHook`、`GalleryBgHook` 等）；
- `FeatureRegistry` 已把每个模块的 `id`、`hookClass`、`scopes`、`mechanism`、`toggleKeys`、`logTag`、`applyMode` 集中管理；
- `L.safe` 和 `Telemetry.runHook` 已做逐模块异常隔离与日志/遥测；
- 当前工作树新增的 `HookRuntimeState` 已把 `INSTALLED` 与 `ACTIVE` 分开，并要求 `ACTIVE` 由显式命中证据推进。

当前不足（均为静态代码事实）：

| 类型 | 当前例子 | 问题 |
|---|---|---|
| 只按名字 + 参数个数/返回类型筛选 | `AntiUpdateHook` 取 `ConfigHandler` 中任意 `void(UpgradeDetailWrapper)`；`DisableCrashReportHook` 取唯一 `public !static void(2 参数)`；`ArkClickHook` 对 `ark.d#a` 调 `hookAllMethods` | 重载、返回类型相同的方法增加时可能误挂；无法证明具体方法身份 |
| 按返回类型/字段类型回退 | `TroopTitleUnlockHook` 的若干 `firstOrNull` 只校验名字/参数个数/返回类型；`OffRelationshipHook` 注释说按 `RecyclerView` 名字回退，代码实际回退任意 `View` 字段 | 与注释不一致，且结构变化时行为不可预测 |
| 挂父类/全局方法后再筛选 | `NoAppletHook` 挂 `Activity.getIntent` 全部重载，再按 `simpleName == "JumpActivity"` 过滤；`LinkJumpHook` 遍历 `ContextWrapper`/`Activity` 的 `startActivity*`；`AntiRecallHook` 的 `Resources.getString` 全部重载 | 影响面大，目标筛选依赖类名/结果文本，不是目标身份级匹配 |
| 简单名/简单约束定位 | `MiniAppHook` 用 `findClass("MsgListUtil")`，只检查 `f`、参数数 2、首参/返回类型，未显式校验第二参类型；`TroopTitleUnlockHook` 灰度方法不校验单参类型 | 混淆/继承/签名变化时可能错配 |
| Registry 缺目标规格 | `ModuleSpec` 只有 `hookClass/mechanism/scopes` 文本，没有 `TargetSpec`、方法描述符、必备字段、版本档案 | UI 无法报告“缺少哪个目标/差异是什么”，无法做结构化匹配和回归 |
| 运行时状态与支持状态混用风险 | `INSTALLED` 表示安装流程正常返回；内部 `L.safe` 捕获 MISS 时仍可能同时出现 INSTALLED；`ArkClickHook` 的 `hooks.isEmpty()` 只打日志 | 不能用安装事件推断“支持”或“已生效” |

### 2.2 提案数据结构

以下为**设计数据结构**，不是当前代码。实现时建议放在 `com.bt7274.compatibility`（或 `runtime` 同级的新包），由纯 Kotlin 部分做可 JVM 测试的匹配逻辑，Android/Xposed 部分只做 ClassLoader/反射适配。

```kotlin
enum class EvidenceLevel {
    STATIC_POINT,
    STATIC_CALL_CHAIN,
    JVM_UNIT,
    DEVICE_INSTALL,
    DEVICE_HIT,
    DEVICE_FUNCTIONAL
}

enum class TargetRole { LOAD, GUARD, ENTRY, TARGET, OBSERVE, STRUCTURE }

enum class SupportState {
    SUPPORTED,       // 精确档案 + 必备目标全部匹配（兼容性通过；功能验收见 evidence/runtime）
    UNSUPPORTED,     // 已知不支持的环境/版本/平台
    UNVERIFIED,      // 没有该版本/平台的已验证档案
    TARGET_MISSING,  // 目标类/方法/字段缺失
    DIFFERENCE       // 目标存在但描述符/结构/前置条件不符合
}

data class JvmType(val descriptor: String) // 如 "Z", "I", "J", "Ljava/lang/String;", "[B"

sealed interface MemberSpec {
    data class Method(
        val name: String,
        val parameters: List<JvmType>,
        val returnType: JvmType
    ) : MemberSpec

    data class Constructor(val parameters: List<JvmType>) : MemberSpec

    data class Field(val name: String, val type: JvmType) : MemberSpec
}

data class TargetSpec(
    val id: String,
    val featureId: String,
    val owner: String,              // 完整类名，不使用 simpleName/包名通配
    val member: MemberSpec,         // 精确名字 + 精确参数/返回或字段类型
    val role: TargetRole = TargetRole.TARGET,
    val required: Boolean = true,
    val checks: List<StructuralCheck> = emptyList(),
    val evidence: List<EvidenceRef> = emptyList()
)

sealed interface StructuralCheck {
    data class FieldExists(val name: String, val type: JvmType) : StructuralCheck
    data class SupertypeIs(val name: String) : StructuralCheck
    data class ConstructorSet(val signatures: List<List<JvmType>>) : StructuralCheck
    // 调用关系属于离线静态证据或运行时探针，不把“猜测的回调顺序”当成反射可验证条件
}
```

```kotlin
data class CompatibilityProfile(
    val id: String,                 // 例如 "tim-4.1.0-4050-official"
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val signerSha256: String,
    val androidSdkRange: IntRange,  // 只填已实测范围；未测范围不自动包含
    val evidence: EvidenceLevel
)

enum class TargetCheckState {
    MATCH, CLASS_MISSING, MEMBER_MISSING, DESCRIPTOR_MISMATCH, CONSTRAINT_FAILED, NOT_CHECKED
}

data class TargetResult(
    val specId: String,
    val expected: String,
    val actual: String? = null,
    val state: TargetCheckState,
    val detail: String = ""
)

data class FeatureCompatibility(
    val featureId: String,          // 可细分到 capability，例如 "miniapp#browser"
    val profileId: String?,
    val status: SupportState,
    val reasonCode: String,
    val reason: String,
    val targets: List<TargetResult>,
    val missingTargetIds: List<String>,
    val differences: List<String>,
    val evidence: List<EvidenceLevel>,
    val recommendation: Recommendation
)
```

建议的 `FeatureCompatibility` 与现有 `FeatureRegistry` 的关系：

- **保持 `ModuleSpec` 的现有字段与 key 不变**，继续作为功能目录/开关/风险/依赖的唯一 UI 数据源。
- 为每个模块增加或不破坏地挂接 `featureId`（可与 `ModuleSpec.id` 一致；多能力模块细分为 `moduleId#subcapability`），以及 `List<TargetSpec>` 或指向独立 `FeatureTargets` 的关联。
- `hookClass`、`logTag`、`applyMode` 等仍用于安装/日志；**兼容性判断不再从 `mechanism` 文本推断**。
- 不复制第二套开关表；`FeatureCompatibility` 只引用 `featureId` 与 `profileId`，实际开关仍读 `FeatureRegistry`/`Config` 的既有 key。
- `HookRuntimeState` 只承接运行阶段（`RESOLVING → INSTALLING → INSTALLED → ACTIVE/DEGRADED/FAILED/UNSUPPORTED`）；`UNSUPPORTED` 只能由 E2/E3 的兼容性判定产生，并在报告中与环境原因对应。

### 2.3 匹配规则：禁止宽泛模糊匹配

以下规则建议作为代码评审硬门槛，并配套纯 JVM 单测：

1. 目标类必须先由**完整类名**解析；禁止按 `simpleName`、包前缀、字符串包含或“只出现一次”来猜类。
2. 方法必须同时匹配**方法名 + 全部参数描述符 + 返回类型**；禁止只按参数个数、只按返回类型、只按 `hookAllMethods(name)` 后不加过滤地接管。
3. 构造器改挂时，必须在 `TargetSpec` 中列出**完整构造器签名集合**，并与目标档案核对；不得用 `hookAllConstructors` 作为未知版本的通用兜底，除非该档案静态验证过“全部构造器均是安全目标”。
4. 字段必须匹配**声明类 + 字段名 + 字段类型**；禁止“找第一个 `EditText`/`View`/`MemberInfo` 字段”这类无所有者约束的回退。
5. `StructuralCheck` 只能做确定性的补充约束；不能作为跳过精确签名的理由。调用关系（如“入口必须经过目标方法”）是离线静态证据/探针结论，不能靠运行时猜测。
6. 缺失或类型不符时，返回 `TARGET_MISSING` / `DIFFERENCE` 并停止该能力的安装；**不得回退 `findMethod` 模糊查找、旧版本分支猜测或反射遍历**。
7. 对当前已存在的宽泛点（`AntiUpdateHook`、`DisableCrashReportHook`、`ArkClickHook`、`LinkJumpHook`、`NoAppletHook`、`OffRelationshipHook`、`TimProfileSelectableHook`、`QZoneVipTipHook`、`MiniAppHook`、`TroopTitleUnlockHook` 等）建立迁移清单：先在目标 APK 上提取精确签名/构造器集合，再切换匹配器；未提取完的能力维持“未验证”，不宣称已纳入强匹配。

### 2.4 建议匹配与安装流程（现状 → 提案）

```text
[现状]
packageName 匹配
  → 按开关逐个调用 Hook.install()
    → 每个 Hook 自行 findClass / hookAllMethods / firstOrNull / L.safe
      → runHook 正常返回记 INSTALLED，内部失败另行记 MISS；没有版本/目标档案

[提案]
1. 环境识别（E1）
   → 得到 TimEnvironment + EnvironmentVerdict
2. 取精确 CompatibilityProfile
   → 无档案：本包所有能力标 UNVERIFIED，不安装 Hook（或仅进入只读诊断）
   → 身份不符/读取失败：不安装，给明确原因
3. 对每个已启用能力：
   a. 选择 profile 对应的 FeatureCompatibility / TargetSpec 列表
   b. 用目标 ClassLoader 精确解析 Class → Member（方法/构造器/字段）
   c. 执行 StructuralCheck / 字段类型 / 返回类型核对
   d. 任一 required target 缺失或描述符不符
        → TARGET_MISSING / DIFFERENCE，记录 expected/actual
        → 不安装该能力的任何 Hook（禁止“装一半先跑了再说”）
4. 全部目标匹配 → 生成安装计划
   → 按进程白名单 + 依赖关系安装
   → 每个能力独立异常边界
5. 运行阶段
   → INSTALLED：安装流程完成
   → 只有显式命中才允许 ACTIVE
   → 回调异常 / 部分子 Hook 失败 → DEGRADED / FAILED
6. 写报告（E4）
   → support（E2/E3）与 runtime（INSTALLED/ACTIVE）分栏，不互相替代
```

说明：第 3.d 步的“不装一半”适用于一个能力的全部 required targets。若某能力确实有可独立使用的子能力（如 `miniAppToLink` 与 `miniAppBrowser`），应拆成独立 `featureId` 或显式 capability，不要用“已安装部分 Hook”冒充完整支持；`optional` 目标首版不建议引入，确需引入时必须单独定义降级状态和原因，不能静默忽略。

---

## 3. 当前已定位目标清单（静态证据）

以下内容从当前 `FeatureRegistry.kt` 与 [`hooks/*.kt`](../../app/src/main/java/com/bt7274/hooks) 源码提取；方法名、大小写、参数类型均按当前代码/注释保留。**“已定位”只表示当前代码/研究里已有目标线索，不等于已通过真机验证。** 表中特意标出非精确/宽泛匹配，供 E2 迁移。

### 3.1 模块目标总表（34 个模块）

| 模块 / Hook | 当前源码中的目标点（静态） | 匹配特征 / 证据缺口 |
|---|---|---|
| `identity` / `IdentityHook` | `cooperation.qzone.QUA.getQUA3(): String`、`getCoreInQua(): String`；`com.tencent.common.app.BaseApplicationImpl.getQua(): String`；`com.tencent.qqnt.kernel.api.impl.LoginServiceImpl.initConfig(InitLoginConfig)`；`InitLoginConfig.getQua(): String`；`com.tencent.common.config.AppSetting.f(): int` | 以精确方法名注册；QUA 常量/AppID 常量写死在本 Hook。源码注释提到 `g()` 平板分支，但当前代码只挂 `f()`；`TIM_QUA` 常量未参与当前伪装结果。【静态-点】 |
| `feature_unlock` / `FeatureUnlockHook` | `com.tencent.qqmini.sdk.utils.QUAUtil.isTimApp(): boolean` | `findMethodExact(owner, method)` 后按返回类型 replacement；当前只有这一处软 Hook。【静态-点】 |
| `webview_ua` / `YearReportHook` | `com.tencent.mobileqq.webview.swift.startup.step.UAStep$a.a(): String` | 精确无参方法；按结果正则删除 `MIT/TIM` UA token，所有进程尝试。【静态-点 / 动态-历史】 |
| `ark_click` / `ArkClickHook` | 注释目标：`com.tencent.mobileqq.aio.msglist.holder.component.ark.d.a(String, String): boolean` | **实际代码 `hookAllMethods(c, "a")`，未校验 `(String,String)->boolean`**；`hooks.isEmpty()` 只打日志，不返回 MISS/ERROR。【静态-点；匹配偏宽】 |
| `card_fallback` / `CardFallbackHook` | `...aio.msglist.holder.component.ark.AIOArkContentComponent$b.onTouch(View, MotionEvent): boolean` | 精确方法；after 仅在返回 false 时读字段 `e` 的 `m()/k()/r()`；模型字段名/Obscured 结构待强校验。【静态-点】 |
| `miniapp` / `MiniAppHook` | `MsgRecord.getElements()`；`MsgListUtil.f(MsgRecord, boolean): AIOMsgItem`；`AIOArkContentComponent$b.onTouch(View, MotionEvent): boolean` | `MsgListUtil` 用简单类名 `findClass("MsgListUtil")`；`f` 只检查参数数、首参与返回类名，**第二参类型未校验**；`onTouch` 读 `e/d/a1()` 结构。【静态-点；匹配偏弱】 |
| `no_applet` / `NoAppletHook` | `android.app.Activity.getIntent()`（全部重载）→ 过滤 `self.javaClass.simpleName == "JumpActivity"`；解析 `mqqapi://share/to_fri`、`mini_program` | **挂全局 Activity.getIntent 后按简单类名筛选**；研究/代码注释注明 `mqqapi://share/to_fri` 字面量未在 TIM 中直接搜到，需真机验证。【静态-点；未验证】 |
| `link_jump` / `LinkJumpHook` | `android.content.ContextWrapper` / `android.app.Activity` 的 `startActivity*`、`startActivityForResult`（首参 Intent） | **遍历框架类 declaredMethods，按名字 + 首参类型筛选**；未限定 TIM 自有调用点，需严格评估进程与误改其他 Intent 的风险。【静态-点；匹配偏宽】 |
| `anti_recall` / `AntiRecallHook` | `IQQNTWrapperSession$CppProxy.onMsfPush`（3 参，前两参为 `String`、`byte[]`）；`MsgRecord.getElements(): ArrayList`；`QQMessageFacade.S1(ArrayList, boolean)`；`MsgService$b.onMsgRecall(int, String, long)`；`Resources.getString` 全部重载（结果过滤） | `onMsfPush` 第三参类型未约束；`Resources.getString` 为全局重载 hook；解析 MsgPush 的 `message(1) → content_head(2) → type(1)/sub_type(2)` 常量 732/17、528/138 为静态/R1 证据。【静态-点/链；部分动态-历史待核对】 |
| `left_slip` / `UnlockLeftSlipHook` | `com.tencent.mobileqq.ark.api.impl.ArkHelperImpl.isSupportReply(String, String, String): boolean` | 精确签名。【静态-点】 |
| `flash_pic` / `FlashPicHook` | `com.tencent.mobileqq.aio.msg.AIOMsgItem.getMsgRecord(): MsgRecord`；字段 `MsgRecord.subMsgType: int` | 精确 getter；掩码 `8192` 为静态/README 证据。【静态-点】 |
| `disable_big_emoji` / `DisableBigEmojiHook` | 8 个发送入口精确方法 + `com.tencent.mobileqq.aio.utils.t.b(String): boolean` | **最接近提案规范的一组**：所有入口先解析、全部成功后安装；详见 3.2。Prototype 1 已由用户真机验收通过（任务书确认），本表按用户验收记录。【静态-点/链 + JVM + 用户验收】 |
| `gag_time` / `ShowAccurateGaggedTimeHook` | `com.tencent.qqnt.troop.impl.TroopGagUtils.remainingTimeToStringCountDown(long): String` | 精确签名，before 返回自算字符串。【静态-点】 |
| `input_hint` / `ChatInputHintHook` | `com.tencent.tim.aio.inputbar.simpleui.TimAIOInputSimpleUIVBDelegate.B()`；该类中**第一个 `EditText` 字段** | 方法精确；字段按类型 `firstOrNull` 获取，缺字段时当前只 log 并 `installed=true`。【静态-点；字段匹配偏弱】 |
| `swipe_vibrate` / `DisableLeftSwipeVibrateHook` | `com.tencent.qqnt.aio.adapter.api.impl.AIOConfigImpl.canSwipeReplyVibrate(Context): boolean`；`...AIOConfigNtImpl` 同名同签名 | 精确签名，两个类逐个 `L.safe`；允许一个存在一个缺失。【静态-点】 |
| `tim_entry` / `TimEntryHook` | `com.tencent.mobileqq.activity.tim.mine.e.<init>(Context, View)`；字段 `d`（binding），其中 `a` 根布局、`d` 二维码 ImageView；反射 `androidx.constraintlayout.widget.ConstraintSet` | 构造器精确；依赖具体混淆字段与 TIM 内 AndroidX ConstraintSet 存在性；注入后校验 tag。【静态-点；动态-历史 UI 回归范围有限】 |
| `profile_selectable` / `TimProfileSelectableHook` | `com.tencent.mobileqq.profilecard.ProfileCellView` 的**全部构造器**；字段 `mTvProfileContent: TextView` | `hookAllConstructors` + 字段名；需从 TIM 4.1.0.4050 提取构造器签名集合再强匹配。【静态-点；构造器匹配偏宽】 |
| `hide_tab_unread` / `HideFrameTabUnreadHook` | `com.tencent.mobileqq.activity.home.impl.TabFrameControllerImpl.updateRedTouch`（`hookAllMethods`）；`...controllerinject.FrameControllerInjectImpl.b(QUIBadge, int, String, int, int): void` | 第二处精确；第一处全部重载替换为 noop，需限定重载集合。【静态-点；匹配偏宽】 |
| `gallery_bg` / `GalleryBgHook` | `com.tencent.richframework.gallery.part.RFWLayerAnimPart.updateBackgroundAlpha(int): void` | 精确签名，before `args[0]=0`。【静态-点】 |
| `qzone_ad` / `QZoneAdHook` | `com.qzone.proxy.feedcomponent.model.gdt.QZoneAdFeedDataExtKt.isShowingRecommendAd(BusinessFeedData): boolean` | 精确签名，before 返回 true。【静态-点】 |
| `qzone_vip_tip` / `QZoneVipTipHook` | `com.qzone.reborn.feedx.widget.header.QZoneFeedxHeaderVipElement` 与 `...header.ax` 的**全部构造器**；字段 `h` 置 null | 全部构造器 + 字段名；默认关闭且有动画副作用。【静态-点；构造器匹配偏宽】 |
| `qboss_ad` / `RemoveQbossAdHook` | `cooperation.vip.qqbanner.manager.VasADBannerManager` 中唯一 `public !static boolean()`；`...bannerprocessor.RenewalsBannerProcessor.onMessage(Message, long, boolean): void` | 第一处按修饰符/返回/零参唯一筛选，未指定方法名；第二处精确。两处独立 `L.safe`。【静态-点；第一处偏宽】 |
| `qzone_banner` / `HideQZoneBannerHook` | `com.qzone.component.banner.QZoneGuidePublishMoodBanner.h(ViewStub): void` | 精确签名；before 置 `isClickable=false`、result=null。【静态-点】 |
| `dot_one` / `RemoveDotOneHook` | `com.tencent.qqnt.kernel.nativeinterface.FileElement.getFileName(): String`；字段 `fileName` | 方法和字段名精确；before 改字段。【静态-点】 |
| `off_relationship` / `OffRelationshipHook` | `com.tencent.mobileqq.profilecard.component.ProfileInStepComponent.onDataUpdate(ProfileCardInfo): void`；字段类型 `RFWCardListView`（注释称缺失时按 RecyclerView 名回退，**代码实际回退任意 View 字段**），然后找 parent | 方法与参数类型精确；字段回退宽泛且与注释不符；需明确字段名/类型与注入范围。【静态-点；结构逻辑有风险】 |
| `original_photo` / `AutoSendOriginalPhotoHook` | `...aio.panel.photo.PhotoPanelVB.Q0(): void` 与 `s(boolean): void`；`com.tencent.qqnt.qbasealbum.model.Config.z(): boolean` | 方法精确；`s` 通过 `getDeclaredMethod("s", boolean)` 缓存，全屏 `z` after 返回 true。【静态-点】 |
| `media_limit` / `RemoveSelectedMediaHook` | `com.tencent.qqnt.qbasealbum.select.viewmodel.SelectedMediaViewModel.V(): boolean` | 精确无参方法；注释称该类唯一公开无参 boolean 方法。【静态-点】 |
| `share_limit` / `RemoveShareLimitHook` | `com.tencent.mobileqq.activity.ForwardRecentActivity.add2ForwardTargetList(ResultRecord): boolean`；反射 `getForwardTargetKey(String,int)`、`refreshRightBtn()`、字段 `mForwardTargetMap`、`mSelectedAndSearchBar`、`mSearchFragment`；辅助方法/字段按名称或形状获取 | 主入口精确签名；多处反射按名称/参数形状，非正式 TargetSpec；失败时回退原生逻辑。【静态-点；辅助结构待补齐】 |
| `join_time` / `FullTroopJoinTimeHook` | `com.tencent.mobileqq.profilecard.component.troop.ElegantProfileTroopMemInfoComponent.getTroopMemeJoinTime(Context, ProfileCardInfo): String`；读取 `ProfileCardInfo.troopMemberCard.joinTime` | 方法精确（注意源码拼写是 `Meme`）；字段链待结构校验；格式化分支仅在结果以“年加入该群”结尾时触发。【静态-点】 |
| `sort_at` / `SortAtListHook` | `com.tencent.mobileqq.aio.input.at.common.SubmitListEvent.getItemList(): List`；元素字段类型名含 `MemberInfo`，读取 `isRobot`、`role` | 方法精确；排序依赖反射字段/字符串匹配，属于结构逻辑；异常项 rank=0/99 等需单测固化。【静态-点】 |
| `troop_titles` / `TroopTitleUnlockHook` | 多个服务/工具/配置/渲染目标，详见 3.3 | 多处按名字/返回/参数个数筛选，非全部精确；依赖混淆字段和内部流程。【静态-点/链；动态不足】 |
| `channel_proxy` / `ChannelProxyHook` | `com.tencent.mobileqq.channel.ChannelProxyExt.sendMessage(String, byte[], long): void` | `findMethodExact` 精确；默认关闭，仅在 `:MSF` 安装，实验性高风险。【静态-点】 |
| `crash_report` / `DisableCrashReportHook` | `com.tencent.qqperf.monitor.crash.QQCrashReportManager` 中唯一 `public !static void(2 参数)` | 按修饰符/返回/个数唯一筛选，**未指定方法名/参数类型**；候选数不为 1 时仅日志拒绝；需补精确签名。【静态-点；偏宽】 |
| `anti_update` / `AntiUpdateHook` | `com.tencent.mobileqq.app.ConfigHandler` 中任意 `void(UpgradeDetailWrapper)`（注释称 TIM 4.1.0.4050 为 `A2/D1` 两个私有方法） | 按返回/单参类型遍历，没有方法名限制；两处均 before `result=null`。注释的具体 `A2/D1` 需以反编译证据固定到 TargetSpec。【静态-点；偏宽】 |

### 3.2 `DisableBigEmojiHook` 的精确目标与调用结构

这是当前最适合作为 E2 首个迁移样板的能力（也因为它的动态结论必须严格标注）：

| 角色 | 目标（当前代码） | 说明 |
|---|---|---|
| 发送入口 | `com.tencent.mobileqq.aio.input.sendmsg.AIOSendMsgVMDelegate.H(List)` | 精确 `findMethodExact`；仅建立发送上下文 |
| 发送入口 | `...AIOSendMsgVMDelegate.I(List, com.tencent.mobileqq.aio.input.a)` | 精确 |
| 发送入口 | `...AIOSendMsgVMDelegate.N(com.tencent.mobileqq.aio.event.AIOMsgSendEvent$AtMsgSendEvent)` | 精确 |
| 发送入口 | `...AIOSendMsgVMDelegate.w0(String)` | 精确 |
| 发送入口 | `com.tencent.qqnt.aio.api.impl.MsgSendHelperImpl.sendText(String, int, String)` | 精确 |
| 发送入口 | `...MsgSendHelperImpl.syncSendText(String, int, String)` | 精确 |
| 发送入口 | `...MsgSendHelperImpl.sendAtTextMsg(com.tencent.qqnt.aio.msg.element.AIOElementType$h, String, int, String)` | 精确 |
| 发送入口 | `...MsgSendHelperImpl.sendAtTextMsg(String, String, int, String)` | 精确 |
| 判定目标 | `com.tencent.mobileqq.aio.utils.t.b(String): boolean` | 精确；仅在发送上下文且原结果 true 时改 false |

静态调用关系（来自 `PROTOTYPE1_DISABLE_BIG_EMOJI.md` 的 JADX 追踪）：

```text
发送入口（8 个）→ msg.a.b.j / n.b / n.d → n.c(...) → t.b(content)
                                      → t.b 之前为当前线程同步执行
non-send 路径（DraftUtil / MultiForwardHelper / forward / debug 等）→ n.c → t.b，但不建立发送上下文
```

该能力的证据边界：**【静态-点/链】成立，JVM 纯策略测试通过；【动态-历史】明确未完成**（测试设备曾连接，但未取得 `bigemoji` 安装/命中日志，后续设备断开）。因此兼容性报告不得将其写成“真机功能已验收/已生效”；即使目标匹配为 `SUPPORTED`，也只能表示兼容性目标匹配。

### 3.3 `TroopTitleUnlockHook` 目标分组

当前源码中的目标（按安装顺序/用途分组；精确名仅列已从源码确认者）：

| 分组 | 当前代码目标 | 当前匹配方式 / 待补 |
|---|---|---|
| 灰度放行 | `TroopMemberLevelServiceImpl.isNewRealLevelGrayTroop`、`TroopMemberLevelUtilsApiImpl.isNewRealLevelGrayTroop` | 按方法名 + 单参 + boolean 遍历；参数类型未强制 `String`，需精确化 |
| 配置放行 | `com.tencent.mobileqq.troop.memberlevel.api.b.i(String): boolean`（注释称 `TroopMemberLevelConfig`） | 精确方法名/返回/单参类型；混淆类名需固定档案 |
| 显示总开关 | `TroopMemberLevelServiceImpl.isAllowDisplayInAIO(3 参数): boolean` | 只校验名字/返回/参数数 3，**未校验三个参数类型**；需补 `(AppRuntime, TroopInfo, AIOMsgItem)` 等精确描述符 |
| 普通成员早退放行 | `TroopMemberLevelUtilsApiImpl.getTroopMemberRankItem(9 参数): com.tencent.mobileqq.troop.g0.a` | 名字/参数数/返回类型；需固定 9 个参数类型 |
| 空信息补全 | `TroopMemberLevelServiceImpl.getTroopMemberLevelForAIO(2 参数): com.tencent.qqnt.aio.nick.f` | 名字/参数数/返回类型；字段 `c/a/g/d` 等为混淆字段，需强校验及文档化 |
| 强制绑定 | `com.tencent.qqnt.aio.nick.memberlevel.AIOTroopMemberLevelBlock.h(AIOMsgItem, List)`（after 调 `C`） | 方法精确可加强；内部方法 `C` 依赖行为需运行时验证 |
| 缓存后刷新 | `com.tencent.mobileqq.aio.msg.c.i(AIOMsgItem)`（after 调 `ITroopMemberLevelService.sendMemberLevelUpdateEvent`） | 方法精确；`com.tencent.qqnt.aio.nick.f` 类名/实例类型、`N()/M()` 返回值需动态确认 |
| 诊断只读 | `AIONickBlockApiImpl.getMemberLevelInfo(AIOMsgItem)`、`AIOMsgItem.X0()`、`AIOTroopMemberLevelBlock.z(AIOMsgItem, List)` | 方法精确（`X0` 无参）；仅日志用途，不应作为支持证据 |

这说明 E2 的 `FeatureCompatibility` 不能只存“类名 + hook 类名”：一个模块可能依赖多个服务、配置、工具、字段和行为链，需要按 `TargetSpec` 分组并记录每个关键字段/结构。

### 3.4 代表性调用/结构关系（均需标注证据等级）

- **AntiRecall**：`IQQNTWrapperSession$CppProxy.onMsfPush` 是 `:MSF` → native 的边界；`MsgPush.message(1).content_head(2)` 的 `type(1)/sub_type(2)` 判定 732/17（群）与 528/138（C2C）后置 result=null；另以 `MsgRecord.getElements` 元素类型序列恢复、`QQMessageFacade.S1` 经典层阻断、`MsgService$b.onMsgRecall` 观测、`Resources.getString` 文案改写。多层目标需独立记录，不可只报“防撤回已安装”。【静态-点/链；动态-历史未覆盖所有分支】
- **CardFallback / MiniApp 点击侧**：同一个 `AIOArkContentComponent$b.onTouch(View, MotionEvent)` 被两个能力共用；`CardFallback` 在 after 且返回 false 时从字段 `e`（ArkMsgModel）提取链接，MiniApp 点击侧在 before 读取 `e` 并调用模型 `d()/n()/m()` 后打开链接。共用目标必须做能力级去重/优先级，不能各装一份造成互相覆盖。【静态-点】
- **MiniApp 接收侧**：`MsgListUtil.f(MsgRecord, boolean)` 是 `AIOMsgItem` 构造前的关键时机，`MsgRecord.getElements` 是补充转换点；代码注释和研究报告说明只在 `getElements` 改会导致 TIM 刷新落入不支持组件，需两处配合。当前定位 `MsgListUtil` 的简单名定位是迁移风险。【静态-点/链】
- **Identity**：`BaseApplicationImpl.getQua()` 与 `QUA.getQUA3()/getCoreInQua()` 形成多级 QUA 来源；`AppSetting.f()` 提供 AppID；`LoginServiceImpl.initConfig(InitLoginConfig)` 把字段交给 native。当前只挂 `f()`，未挂注释里的 `g()`；此差异需在兼容性清单中显式记录，而不是自动猜分支。【静态-点/链】
- **TroopTitleUnlock**：源码注释给出 `AIOTroopMemberLevelBlock.h → z/C`、`aio.msg.c.i → getMemberLevelInfo`、`getTroopMemberRankItem(9)` 等结构；这些是当前功能的依赖链，但多处参数类型/返回对象尚未被目标规格固定。【静态-点/链】

---

## 4. E3 — 多版本适配与能力矩阵

### 4.1 当前基线与声明边界

| 环境 | 当前结论 | 说明 |
|---|---|---|
| TIM **4.1.0 / 4050**（`com.tencent.tim`，官方签名） | **唯一声明目标 / 静态研究与历史真机基线** | `FeatureRegistry` 常量、全部 hook 的目标、`TIM_FEATURE_RESEARCH_R1` 的 APK 静态研究、Provider/心跳历史记录都指向此版。**这不等于 34 个模块逐项动态功能验收通过。** |
| 其他 TIM 4.x 版本 | **未验证** | 未提供 APK 样本、目标映射或真机日志；`README` 只提示“其他版本类名可能不同，日志会打印 MISS”。当前实现仍按包名尝试安装，必须在提案 E3 中改为不宣称支持 |
| TIM 3.x / 其他包/重打包版本 | **不支持或未验证** | 目标包名/类名/签名均不匹配；不得用旧 QQ/TIM 分支、类名推断或模糊匹配兜底 |
| Android 17（历史真机记录） | **已记录部分验证** | 仓库历史报告记录过心跳/Provider/UI 等路径；不等于所有模块功能验证；本文不重新声称该设备仍在线 |
| Android 8–16 | **未完整验证** | `minSdk 26` 只是构建/安装下限；`ROUND2_FINAL_VERIFICATION.md` 明确 Android 8–11 未实机覆盖，其他版本也缺完整逐功能记录。不得写“支持 Android 8–17” |

### 4.2 多版本适配模型

提案采用**显式版本档案 + 显式能力矩阵**，不采用 `versionCode >= min` 的区间猜测：

```kotlin
interface TimVersionAdapter {
    val profile: CompatibilityProfile
    fun compatibilityOf(featureId: String): FeatureCompatibility
    fun installPlanOf(environment: TimEnvironment): List<PlannedFeature>
}

data class PlannedFeature(
    val featureId: String,
    val moduleId: String,
    val compatibility: FeatureCompatibility,
    val enabledAfterDependencyCheck: Boolean
)
```

- 一个 `CompatibilityProfile` 只对应一个已经验证过的环境指纹：包名、`versionName`、`versionCode`、签名证书摘要、Android SDK 范围、证据等级。
- 未来支持新 TIM 版本时必须新增 profile / adapter / 目标规格，不能修改旧 profile 的目标来“猜”新版本。
- 一个模块的能力可以按 capability 拆分（例如 `miniapp#convert`、`miniapp#browser`；`anti_recall#push`、`anti_recall#restore`、`anti_recall#legacy`、`anti_recall#tip`；`identity#qua`、`identity#appid`）；矩阵必须能表达“某子能力支持、另一子能力未验证”，不能用模块级“支持”覆盖全部子能力。
- 每个能力的状态集合固定为 `SUPPORTED / UNSUPPORTED / UNVERIFIED / TARGET_MISSING / DIFFERENCE`；状态与原因码一起存储，不能只有布尔值。

### 4.3 Feature capability matrix 结构

建议报告和内部测试都用同一矩阵，行是 capability，列是 profile：

| capability | `tim-4.1.0-4050-official` | 其他 TIM 版本 | 备注 |
|---|---|---|---|
| `identity#qua` | 以精确档案检查其目标后标 `SUPPORTED`（静态基线；动态功能未逐项证明） | `UNVERIFIED` | 目标集合包含 QUA/AppImpl/LoginConfig；不是“按版本号自动成立” |
| `identity#appid` | 目标 `AppSetting.f()` 存在；高风险默认关闭 | `UNVERIFIED` | `g()` 平板分支未在代码中挂载，需证据 |
| `anti_recall#push` | 目标与静态协议常量有研究证据；历史动态范围有限 | `UNVERIFIED` | `onMsfPush` 第三参类型/报文结构需精确化 |
| `anti_recall#restore` | `MsgRecord.getElements` 路径静态定位 | `UNVERIFIED` | 需与 push/legacy 分层测试 |
| `anti_recall#legacy` | `QQMessageFacade.S1` 路径静态定位 | `UNVERIFIED` | 旧 NT/经典层差异待实测 |
| `miniapp#convert` / `#browser` | 两个独立 capability，各有目标点 | `UNVERIFIED` | 不得因共享 `onTouch` 而相互替代 |
| `disable_big_emoji#send` | 8 个入口 + `t.b` 精确目标全部静态匹配；可标 `SUPPORTED`（仅兼容性）；JVM 通过、用户已验收 | `SUPPORTED`（用户验收） | `SUPPORTED` 表示兼容；Prototype 1 已由用户真机验收，本行不重新标未验证 |
| `troop_titles#display` 等 | 多目标 + 结构链，部分匹配偏宽 | `UNVERIFIED` | 先把 9 参/3 参/字段规格补齐 |
| `channel_proxy` | 精确 `sendMessage`；默认关闭 | `UNVERIFIED` | 高风险、仅 `:MSF`；不得与其他配置混淆 |
| 其余模块 | 按 E2 `TargetSpec` 逐项核定；当前仅部分达到精确签名 | `UNVERIFIED` | 当前没有完整 capability matrix，须由 E2 生成 |

**重要**：上表的“目标存在”是静态基线，不是所有能力的动态功能结论。真正发布支持矩阵时，每个 `SUPPORTED` 至少要有对应的目标规格全部 MATCH，并把证据等级写入报告；`SUPPORTED` 只表示“在这个精确档案下，兼容性目标匹配”，不等于 `DEVICE_FUNCTIONAL`。若只有静态点证据，UI 应显示“兼容通过（目标匹配） / 尚未完成功能验证”等更细语义，不得暗示已完整验收。

### 4.4 不支持能力隔离与明确原因

1. **环境级隔离**：`IDENTITY_MISMATCH / TARGET_MISSING / DETECTION_FAILED` 时，不进入任何 Hook 安装；只展示环境原因与修复建议。
2. **版本级隔离**：无精确 profile 的 TIM 版本默认 `UNVERIFIED`；不得安装未验证 Hook。若未来提供“未验证试运行”，必须是单独、显式、默认关闭且带高风险提示的发布策略，并记录在报告里；当前设计不要求该开关。
3. **能力级隔离**：某能力缺目标或描述符不符时，禁止安装该能力的任何 Hook；依赖该能力的其他能力不因“模块名相同”而自动运行。
4. **运行时隔离**：单个 Hook 的目标解析或回调异常不影响其他能力；`HookRuntime` 记 `DEGRADED/FAILED/UNSUPPORTED` 等状态，`L.safe` 不吞掉支持判定信息。当前 `Telemetry.runHook` 中“正常返回即 INSTALLED”的语义必须在兼容性报告里与 `support` 分离。
5. **原因可读**：每个不支持/未验证/缺失/差异都必须带稳定的 `reasonCode` 与中文可读原因，例如：
   - `no_profile_for_version`：TIM 版本不在已验证档案；
   - `signer_mismatch`：安装包签名证书与官方档案不一致；
   - `android_sdk_unverified`：Android SDK 不在该档案已验证范围；
   - `class_missing` / `method_missing` / `field_missing` / `descriptor_mismatch`；
   - `target_not_in_process`：该进程不是该能力声明的作用域；
   - `runtime_install_failed` / `runtime_degraded` / `runtime_not_hit`（后者只能说明未观测到命中，不能反推目标缺失）。

### 4.5 TIM 更新后的重新检测

当前 `AntiUpdateHook` 只“屏蔽升级弹窗”，不是兼容性更新检测。建议：

- **进程启动**：每次 `HookEntry.handleLoadPackage` 新进程加载时重新读取环境指纹（允许缓存仅限同一指纹）；环境指纹变化立即丢弃旧的兼容性结论。
- **模块 UI 前台/诊断刷新**：每次打开首页、功能详情、诊断页或点击“重新检测”时读取当前 TIM 包信息；若 `versionName/versionCode/signerDigests/androidSdk` 变化，重新判定。
- **动作**：TIM 已更新但新版本无 profile → 立即标 `UNVERIFIED`，默认不安装；旧许可/旧报告应归档为“旧版本历史”而非继续展示为当前。提示用户：当前 TIM 版本、上次已验证版本、差异及建议（回退已验证版本 / 等待模块适配 / 仅查看诊断）。
- **失效范围**：清理/重建派生兼容性缓存；不重置用户的既有开关偏好（开关仍是用户配置，只是被兼容性门禁挡住）。
- **历史事件**：历史记录保留，但报告只引用当前版本档案或明确标记历史版本，避免阶段错配。

---

## 5. E4 — 兼容性报告

### 5.1 当前报告/诊断能力与缺口

| 能力 | 当前实现（静态） | 缺口 |
|---|---|---|
| 心跳 | `Telemetry.buildHeartbeat` 报 `proc/pid/moduleVersion/timVersionName/timVersionCode` | 无 packageName、签名摘要、Android 版本、support/profile、分进程聚合 |
| Hook 事件 | `kind=hook`，字段 `moduleId/hookTag/proc/status/message`；`INSTALLED/MISS/ERROR/SKIPPED` 白名单 | `INSTALLED` 只是流程完成；`MISS/ERROR` 可能同轮并存；没有目标 level 的 missing/diff |
| 配置快照 | `kind=applied` 报 42 个开关（与 `Config.snapshot()` 同步） | 只能证明开关加载，不证明 Hook 支持/命中 |
| 持久化 | `DiagnosticsStore` 最多 300 条事件、一个最新 heartbeat、一个最新 applied、100 条配置变更 | 单 heartbeat 被多进程覆盖；无兼容性报告分区；无当前 profile 失效逻辑 |
| 校验 | `TelemetryPayloadValidator` 严格允许 kind 与字段白名单 | 任何新增字段/kind 都会被旧 Provider 拒绝，需要显式协议升级 |
| UI | 首页目标卡与诊断页已接入 TimCompatibilityEngine（签名/Android/版本判定）；Hook 健康度与模块级兼容仍未接入 | 模块级兼容分桶/差异报告仍待实现；模块健康度不等同兼容性 |

### 5.2 报告 Schema（提案，`bt7274.compat.report/1`）

> 以下为结构定义，不是现有 Telemetry 协议；数值和条目仅为格式示意，**不代表当前评估结论**。

#### 顶层字段

| 字段 | 类型 | 必填 | 含义 |
|---|---|---:|---|
| `schema` | string | 是 | 固定 `bt7274.compat.report/1`，为未来扩展留版本 |
| `generatedAt` | number | 是 | 报告生成时间（Unix ms） |
| `module` | object | 是 | `versionName`、`versionCode`、`moduleVersion`（用于发现“TIM 内运行旧模块”） |
| `environment` | object | 是 | 当前安装包/版本/签名/Android/进程与判定 |
| `profiles` | array | 否 | 当前可用兼容档案摘要（`id/versionName/versionCode/androidSdkRange/evidence`）；未来可含多个已验证版本 |
| `summary` | object | 是 | 五类计数：`supported/unsupported/unverified/targetMissing/difference`；另有 `runtime` 计数 |
| `buckets` | object | 是 | 同五类 id 列表，便于 UI 直接展示“已支持/不支持/未验证/目标缺失/差异” |
| `features` | array | 是 | 每项为一个 capability/模块的详细结论 |
| `recommendations` | array | 否 | 全局建议（如“升级模块”“重启 TIM”“等待适配”） |

#### `environment`

```json
{
  "packageName": "com.tencent.tim",
  "installed": true,
  "expected": {
    "packageName": "com.tencent.tim",
    "displayVersion": "4.1.0.4050",
    "versionName": "4.1.0",
    "versionCode": 4050,
    "signerSha256": "aa06629a932c0554aac4eb180cbc1c6c68dfa33cf8475936cf3a2beab11a5f36"
  },
  "detected": {
    "versionName": "4.1.0",
    "versionCode": 4050,
    "signerSha256s": ["aa06629a932c0554aac4eb180cbc1c6c68dfa33cf8475936cf3a2beab11a5f36"],
    "android": { "sdkInt": 36, "release": "17" },
    "processes": [
      { "name": "com.tencent.tim", "role": "MAIN", "pid": 12345, "lastHeartbeatAt": 1760000000000 }
    ]
  },
  "verdict": {
    "state": "SUPPORTED_EXACT",
    "profileId": "tim-4.1.0-4050-official",
    "reasonCode": "exact_profile",
    "reason": "包名、版本与官方签名均命中已验证档案"
  }
}
```

`versionName/versionCode/signerSha256s/android.sdkInt` 缺失时必须是显式 `null` + `DETECTION_FAILED`/`UNVERIFIED`，不能省略后让 UI 按默认值显示绿色。

#### `features[]`

| 字段 | 类型 | 含义 |
|---|---|---|
| `featureId` | string | capability id（如 `identity#qua`、`miniapp#browser`） |
| `moduleId` | string | 所属 `FeatureRegistry.ModuleSpec.id` |
| `title` | string | 展示名 |
| `toggleKeys` | string[] | 用户开关 key；开关状态不等于兼容性 |
| `support` | enum | `SUPPORTED/UNSUPPORTED/UNVERIFIED/TARGET_MISSING/DIFFERENCE` |
| `profileId` | string? | 用于判定的档案；未验证可为空 |
| `reasonCode` / `reason` | string | 稳定原因码 + 中文可读说明 |
| `evidence` | string[] | `STATIC_POINT/STATIC_CALL_CHAIN/JVM_UNIT/DEVICE_INSTALL/DEVICE_HIT/DEVICE_FUNCTIONAL` 列表 |
| `targets` | array | 每个 `TargetResult`：`specId/owner/member/expected/actual/check/detail` |
| `runtime` | object | 各进程生命周期（`UNINITIALIZED/RESOLVING/INSTALLING/INSTALLED/ACTIVE/DEGRADED/FAILED/DISABLED/UNSUPPORTED`）、最近安装/命中时间；无证据时写 `NOT_OBSERVED`，不要补 0 命中为成功 |
| `recommendation` | object | `action` + `message`（见下） |
| `difference` | array | 结构/身份/版本差异摘要，目标级细节可同时放 `targets[]` |

#### 示例（仅结构）

```json
{
  "schema": "bt7274.compat.report/1",
  "generatedAt": 1760000000000,
  "module": { "versionName": "5.2.0", "versionCode": 38, "moduleVersion": "5.2.0" },
  "environment": {
    "packageName": "com.tencent.tim",
    "installed": true,
    "expected": { "packageName": "com.tencent.tim", "displayVersion": "4.1.0.4050", "versionName": "4.1.0", "versionCode": 4050 },
    "detected": { "versionName": "4.1.0", "versionCode": 4050, "signerSha256s": ["aa06629a932c0554aac4eb180cbc1c6c68dfa33cf8475936cf3a2beab11a5f36"], "android": { "sdkInt": 36, "release": "17" }, "processes": [] },
    "verdict": { "state": "SUPPORTED_EXACT", "profileId": "tim-4.1.0-4050-official", "reasonCode": "exact_profile", "reason": "命中已验证档案" }
  },
  "summary": {
    "support": { "supported": 2, "unsupported": 0, "unverified": 0, "targetMissing": 0, "difference": 0 },
    "runtime": { "installed": 1, "active": 0, "degraded": 0, "failed": 0, "disabled": 0 }
  },
  "buckets": {
    "supported": ["identity#qua", "disable_big_emoji#send"],
    "unsupported": [],
    "unverified": [],
    "targetMissing": [],
    "differences": []
  },
  "features": [
    {
      "featureId": "identity#qua",
      "moduleId": "identity",
      "title": "QUA 版本串伪装",
      "toggleKeys": ["identity", "spoofQua"],
      "support": "SUPPORTED",
      "profileId": "tim-4.1.0-4050-official",
      "reasonCode": "targets_matched",
      "reason": "该档案下所有必需目标匹配（目标静态证据；功能命中证据见 runtime）",
      "evidence": ["STATIC_POINT"],
      "targets": [],
      "runtime": { "state": "INSTALLED", "hitObserved": false, "processes": [] },
      "recommendation": { "action": "NONE", "message": "无需处理" }
    },
    {
      "featureId": "disable_big_emoji#send",
      "moduleId": "disable_big_emoji",
      "title": "关闭大号 Emoji",
      "toggleKeys": ["disableBigEmoji"],
      "support": "SUPPORTED",
      "profileId": "tim-4.1.0-4050-official",
      "reasonCode": "targets_matched",
      "reason": "8 个发送入口与 t.b 精确签名匹配；真机安装/命中和功能对照尚未完成",
      "evidence": ["STATIC_POINT", "STATIC_CALL_CHAIN", "JVM_UNIT"],
      "targets": [],
      "runtime": { "state": "NOT_OBSERVED", "hitObserved": false, "processes": [] },
      "recommendation": { "action": "VALIDATE_ON_DEVICE", "message": "重启 TIM 后完成单/多 Emoji、草稿和转发对照" }
    }
  ],
  "recommendations": [{ "action": "NONE", "message": "可复制的诊断报告" }]
}
```

上例把兼容性（目标匹配）与运行/证据分开：`disable_big_emoji#send` 的目标签名在精确档案下匹配；Prototype 1 已由用户真机验收，应在实现时把 `DEVICE_FUNCTIONAL` 作为用户验收证据记录，而不是把 `SUPPORTED` 本身当作运行验收。其它未实现/未验证功能仍必须显示“未验证”。

### 5.3 状态与建议动作

| 状态 | 含义 | 建议动作示例 |
|---|---|---|
| `SUPPORTED` | 精确 profile 下全部 required 目标匹配（不等同于功能已动态验收） | `NONE`；仍展示 `INSTALLED/ACTIVE/DEVICE_*` 等独立运行与证据 |
| `UNVERIFIED` | 无该版本/平台的已验证档案，无法由精确 profile 确认兼容性 | `USE_VERIFIED_VERSION` / `WAIT_FOR_ADAPTER` / `VALIDATE_ON_DEVICE` |
| `UNSUPPORTED` | 明确不支持的环境/版本/平台（例如签名不符或声明不兼容） | `USE_OFFICIAL_VERSION` / `DISABLE_FEATURE` |
| `TARGET_MISSING` | 类/方法/字段缺失 | `COLLECT_TARGET_DIFF` / `WAIT_FOR_ADAPTER` / `DISABLE_FEATURE` |
| `DIFFERENCE` | 目标存在但签名/结构/前置条件不符 | `COLLECT_TARGET_DIFF` / `WAIT_FOR_ADAPTER` |
| `NOT_OBSERVED`（runtime） | 没有安装/命中证据 | `RESTART_TIM` / `CHECK_SCOPE`；不能写成功能失败或成功 |

### 5.4 UI / 诊断集成建议

1. **首页目标卡**：只以 `environment.verdict` 和 profile 渲染，不再用 name/code 的 OR 匹配。建议态：
   - `SUPPORTED_EXACT`：“已验证版本 4.1.0 (4050) · 官方签名”；
   - `UNVERIFIED`：“TIM 版本/平台未验证，Hook 默认不启用”；
   - `IDENTITY_MISMATCH`：“非官方签名或签名读取异常，兼容性引擎拒绝”；
   - `TARGET_MISSING`：“未安装 TIM”；
   - `DETECTION_FAILED`：“无法读取环境，点击重试”。
   同时显示当前实际版本与上次已验证版本，避免用户误以为 `5.2.0` 是 TIM 版本。
2. **功能中心**：在标题/行尾展示兼容性 chip（`兼容通过（目标匹配）`/`未验证`/`目标缺失`/`有差异`），不要只显示开关状态；对 `UNVERIFIED/UNSUPPORTED/TARGET_MISSING/DIFFERENCE` 的功能，开关 UI 可保持用户偏好值，但必须标注“配置开启，兼容性阻止安装”，并给原因与建议。关闭开关与兼容性阻止必须是两种不同状态。
3. **功能详情**：新增“目标与兼容性”卡：profile、目标列表（expected/actual/check）、缺哪个目标/哪个描述符不符、证据等级（静态/动态/JVM）、最近一次检测时间；和现有“运行状态”（`INSTALLED/ACTIVE/DEGRADED/FAILED`）分开展示。`INSTALLED` 只能写“安装流程完成（未确认命中）”，`ACTIVE` 必须来自真实命中/明确证据。
4. **诊断页**：把“TIM 安装与版本”拆为“TIM 环境身份”和“兼容性结论”；增加环境详情（包名、versionName/versionCode、签名摘要、Android SDK/Release、各进程/心跳）和“兼容性报告”卡/分页。诊断 PASS 不得只由 `versionName` 匹配产生。
5. **重新检测与更新提示**：TIM 更新后首页显示横幅“当前 TIM 版本未验证，已暂停未验证 Hook”，提供“重新检测”；不要自动把旧 profile 的 `SUPPORTED` 继承给新版本。旧报告可折叠为历史，不覆盖用户配置。
6. **复制报告**：继续遵守现有隐私边界（不包含账号、票据、Cookie、聊天内容、设备标识）；增加 `schema`、环境 verdict、五类桶、目标差异与建议；大段 target 列表可按需展开/复制，避免 UI 过载。
7. **多进程诊断**：把当前单一 `heartbeat_json` 演进为按 `proc` 分组的快照；读取旧格式时兼容回退到一个进程。兼容性结论是包/档案级，运行态和命中证据按进程分开显示，避免一个进程的 INSTALLED 掩盖另一个进程的 FAILED/MISS。

### 5.5 遥测协议集成边界

- 现有 `TelemetryPayloadValidator.ALLOWED_KINDS = {heartbeat, hook, init, config, applied}` 且字段白名单严格；**旧 Provider 会拒绝未知 kind/字段**。因此兼容性报告应使用新的版本化 kind（例如 `compat`）或独立本地报告通道，并同步扩展校验器/存储/UI；本阶段不修改协议。
- 保留现有 heartbeat/applied 字段兼容；不要在其中偷偷塞入未校验的新字段，也不要把安装事件 message 当作结构化目标列表。
- 若未来把 `HookRuntime` 生命周期实时上报，需明确事件大小、频率、跨进程覆盖与 `HookLifecycle.ACTIVE` 的命中证据来源；未观测到命中不能伪造为 0 命中成功。
- 报告为本地诊断数据，不应纳入备份/同步；认证 Provider 仅允许既有合法调用方，签名/环境信息均通过既有安全边界传输。

---

## 6. 缺失证据清单

按优先级排列；在补齐前，对应兼容性判定只能依据已知档案落到 `UNVERIFIED/TARGET_MISSING/DIFFERENCE`；功能动态未验收由 `evidence/runtime` 单独标明，不得补写“已动态验收/已生效”：

### 6.1 环境与平台证据

- [ ] 没有在仓库内固定的 TIM 4.1.0/4050 官方 APK 文件哈希、manifest 快照或可复现样本说明；研究依赖 `work/tim/r*_out` 等仓库外 JADX 产物（见 `TIM_FEATURE_RESEARCH_R1.md`）。
- [ ] 没有 Android 8–16 的逐版本真机验证记录；Android 17 的历史记录不等于全范围兼容。
- [ ] API 26–27 的 `GET_SIGNATURES → info.signatures` 签名摘要与固定 SHA-256 一致性未真机验证；读取失败时的 UI/报告表现亦未验证。
- [ ] 没有在 Hook 安装前完成的签名/版本/Android 门禁；Provider 的签名校验不等于 HookEntry 校验。
- [ ] 没有每个 TIM 进程的完整环境心跳（当前心跳单槽覆盖、无 Android/签名/packageName/support）。
- [ ] 没有 `EnvironmentVerdict` / `CompatibilityProfile` 的现有代码或测试；上述枚举是提案。

### 6.2 目标规格精确化证据（按当前偏宽匹配）

- [ ] `AntiUpdateHook`：`ConfigHandler` 中 `void(UpgradeDetailWrapper)` 的实际方法名/可见性/完整描述符（注释称 `A2/D1`，代码未固定）及两个重载是否都安全。
- [ ] `ArkClickHook`：`ark.d#a` 的全部重载清单，确认仅 `(String,String)->boolean` 应被接管；当前 `hookAllMethods` 与注释不一致。
- [ ] `DisableCrashReportHook`：`QQCrashReportManager` 唯一 `public !static void(2 参数)` 的真实方法名/参数类型；候选数变化时如何区分差异。
- [ ] `HideFrameTabUnreadHook`：`TabFrameControllerImpl.updateRedTouch` 全部重载的精确签名、是否均适合 noop。
- [ ] `QZoneVipTipHook` / `TimProfileSelectableHook`：目标类的全部构造器签名集合与字段类型；当前 `hookAllConstructors` 是宽匹配。
- [ ] `LinkJumpHook`：`ContextWrapper/Activity` 哪些 `startActivity*` 重载实际被 TIM 调用、对非目标 Intent 的影响范围、`startActivityForResult` 重载覆盖是否完整。
- [ ] `NoAppletHook`：`JumpActivity` 的完整类名/包名（当前仅简单名筛选）、`mqqapi://share/to_fri` 在 TIM 4.1.0.4050 的运行时实际入口（R1/注释称字面量未直接搜到）。
- [ ] `MiniAppHook`：`MsgListUtil` 的完整类名、`f(MsgRecord, boolean)` 第二参类型与继承关系；`AIOArkContentComponent$b` 的 `e/d/a1` 结构在目标版本中的稳定性。
- [ ] `OffRelationshipHook`：`RFWCardListView` 声明字段名/类型；去除“任意 View 字段”回退；确认 `onDataUpdate` 后 parent 隐藏不会误伤其他资料卡区域。
- [ ] `ChatInputHintHook`：`EditText` 字段真实名与类型；去除“第一个 EditText 字段”的不精确查找。
- [ ] `TroopTitleUnlockHook`：`isNewRealLevelGrayTroop` 的参数类型、`isAllowDisplayInAIO` 三参精确类型、`getTroopMemberRankItem` 九参精确类型、`getTroopMemberLevelForAIO` 两参精确类型，以及混淆字段 `c/a/g/d`、`N()/M()` 返回对象、`C()` 绑定方法的静态/动态证据。
- [ ] `RemoveShareLimitHook`：`getForwardTargetKey`、`refreshRightBtn`、`copyResultRecord`、`mSelectedAndSearchBar` 内 2 参方法的完整描述符及返回类型；失败回退是否会被误判为支持。
- [ ] `AntiRecallHook`：`onMsfPush` 第三参类型；`Resources.getString` 全部重载的过滤风险；`onMsgRecall` 是观测还是实际恢复链；`MsgRecord.getElements` 对列表替换的副作用范围。
- [ ] `IdentityHook`：`AppSetting.g()`（注释中的平板分支）是否也需要适配；`LoginServiceImpl.initConfig` 的真实可见性/签名与调用链；`QUA`/AppID 常量随 TIM 版本的变化规则。
- [ ] `TimEntryHook`：TIM 4.1.0.4050 内嵌的 `ConstraintSet` 版本/构造器兼容性、混淆字段 `d/a/d` 的稳定性、非主进程不安装是否符合预期。
- [ ] `QZoneVipTipHook`、`TimEntryHook` 等 UI 注入在不同分辨率/字体缩放/Android 版本的布局证据。
- [ ] `AntiUpdateHook` 的具体目标、`SortAtListHook` 的成员角色字段与字符串匹配、`TroopTitleUnlockHook` 的渲染结构均缺对应的 JVM 夹具/目标规格测试。

### 6.3 动态/功能证据

- [ ] `TIM_FEATURE_RESEARCH_R1` 的其余候选增强没有代理真机 LSPosed 实验日志；AIO 菜单、多选撤回、Pangu、灰条插入、群快捷设精华等仍需后续验证（NoSeq 真实 status=3 布局/复用/视觉已由用户自行验证，代理不再复测）。
- [x] `DisableBigEmoji`（已在代码中，默认关闭）：JVM 纯策略/Release 构建证据通过；按任务书，Prototype 1 已由用户完成真机验证并正式验收通过，记录于 `PROTOTYPE1_DISABLE_BIG_EMOJI.md`，本项不作为待验证事项。
- [ ] 没有逐能力 `DEVICE_HIT` / `DEVICE_FUNCTIONAL` 矩阵；现有历史报告只证明部分全链路（心跳/Provider/UI），不能外推所有 Hook。
- [ ] 没有“目标缺失/描述符差异/错误签名/未验证版本”的真机负向测试证据；没有验证新版本 TIM 启动时 Hook 不误装。
- [ ] 没有 Android 17 之外的多进程、旧系统、不同厂商 ROM 的完整目标解析/回调/点击验证。

### 6.4 工程与文档一致性

- [ ] 没有 `FeatureTargets` / `TargetSpec` / `CompatibilityProfile` / `FeatureCompatibility` 的现成测试夹具与 schema 校验。
- [ ] 当前文档版本漂移：`README.md` 写 32 个 Hook、下载段仍写 v4.1.1；R1 研究写 33/41；当前 `FeatureRegistry.kt` 为 34/42、Gradle/Telemetry 为 5.2.0/38（`ROUND3_STAGE1_AUDIT.md` 中 33/41 是更早基线）。实现兼容性报告时必须引用当前 registry/version 或显式标注历史基线。
- [ ] `HookRuntime.kt` 当前只有内存态和部分生命周期迁移点；`markResolved/markUnsupported/markActive/recordHit/markDisabled` 的完整生产者、持久化和报告映射尚未形成闭环，不能当作已有兼容性结果来源。
- [ ] `runHook` 的 `INSTALLED` 语义、`L.safe` 的 MISS 归因、`SKIPPED` 生产者和异步回调失败归因仍是既有工程风险（`ROUND3_STAGE1_AUDIT.md`）；报告方案必须避免重复放大这些歧义。

---

## 7. 风险清单

| 风险 | 当前触发点（静态） | 影响 | 建议控制 |
|---|---|---|---|
| 版本误判 | `MainActivity` 的版本匹配（`versionCode` / `versionName` / `startsWith("4.1.0.")` 的 OR 条件） | 未验证/重打包 TIM 被显示为“目标已识别” | E1 严格指纹 + 精确 profile；去掉 OR/前缀匹配 |
| 签名未参与 Hook 门禁 | `HookEntry` 只过滤包名；签名只在 Provider 校验 | 非官方同包名样本仍可能装入 Hook | 安装前校验官方签名；失败返回 `IDENTITY_MISMATCH` |
| 宽泛匹配误挂 | `hookAllMethods`、`firstOrNull` 按返回/参数个数、`Resources.getString` 全局、`Activity.getIntent` 全局 | 同名重载/其他业务路径被误改，崩溃或行为漂移 | E2 精确 `TargetSpec`；逐个迁移偏宽点；禁用模糊回退 |
| 部分安装/假正常 | `L.safe` 吞异常、`installed=true` 提前置位、`hooks.isEmpty()` 仅打日志 | 报告 `INSTALLED` 但实际无 Hook，功能静默失效 | 全目标解析后再安装；支持状态来自目标结果；运行态 `DEGRADED/FAILED/UNSUPPORTED` 与安装成功分离 |
| 多进程假健康 | `DiagnosticsStore` 单心跳槽；不同进程相互覆盖 | 诊断页/server 只看到最后进程，掩盖另一进程失败 | 按 `proc` 存心跳；报告按进程展示 runtime |
| 旧协议拒绝 | `TelemetryPayloadValidator` 只接受固定 kind/字段 | 新字段无法上报、旧 Provider 返回 rejected；看起来像“没数据” | 新 kind + schema 版本 + 校验器升级；兼容 fallback |
| 更新后沿用旧结论 | 无 environment 缓存失效逻辑；`AntiUpdateHook` 只屏蔽提示 | TIM 升级后仍显示旧版支持或继续挂钩 | 版本/签名/Android 指纹变化即失效；启动/刷新重检测 |
| 结构漂移 | 混淆名、字段名、9 参/3 参结构、构造器集合未固定 | TIM 小版本升级即 `MISS`/错挂 | 每个能力独立 TargetSpec + 差异报告；CI 夹具验证；禁止模糊兜底 |
| 高风险功能副作用放大 | `ChannelProxyHook` 默认关、`spoofAppId` 默认关、`AntiUpdate` 关闭更新提示等 | 账号/票据/风控/安全更新风险 | 矩阵保留 Risk/默认关/生效方式；未验证时更不得自动启用 |
| 证据被过度解读 | 历史 Android 17 报告、静态目标、JVM 测试混在同一“正常”状态 | 用户误以为所有模块已真机验证 | 报告分列 support/runtime/evidence；UI 显示证据等级和未验证提示 |
| 隐私/安全边界回退 | 为诊断新增字段/导出 | 泄露账号、消息、票据或设备标识 | 仅收集包名/版本/证书摘要/Android/进程/生命周期等非内容字段；沿用 Provider 白名单与脱敏报告 |
| 文档漂移 | README/R1 计数、版本号与当前代码不一致 | 评审/迁移基于错误能力清单 | 以 `FeatureRegistry` 与 Gradle 版本为单一来源；报告 schema 加版本；迁移前对账 |

---

## 8. 测试矩阵与验收门槛

### 8.1 自动化/JVM 测试

| 测试组 | 用例/夹具 | 通过标准 |
|---|---|---|
| 环境匹配 | package 不符、安装缺失、signer 0/1/2 个、signer 不匹配、versionName 单匹配、versionCode 单匹配、Android 在/不在 range、读取异常 | 仅精确指纹得到 `SUPPORTED_EXACT`；其余分别得到明确 verdict，不出现绿色 |
| Profile/矩阵 | 4.1.0/4050 精确档案；未知版本；空 profile；多 profile 选择 | 无档案一律 `UNVERIFIED`；不继承其他版本支持 |
| TargetResolver | 类缺失、方法名正确但参数类型错、返回类型错、字段类型错、重载新增、构造器集合变化 | `TARGET_MISSING/DIFFERENCE` 精确到 target，禁止 fallback 命中其他重载 |
| 能力隔离 | 一个 required 目标缺失、optional 目标缺失、子能力错误、依赖父开关关闭 | 缺失能力不安装任何部分 Hook；子能力互不误报；依赖关系符合注册表 |
| 生命周期 | `INSTALLED`、内部 `MISS`、`DEGRADED`、`FAILED`、显式 `ACTIVE`、`UNSUPPORTED` | `INSTALLED` 不被误判为 `ACTIVE/SUPPORTED`；终态不回退 |
| 报告 schema | 序列化/反序列化、必填字段、枚举合法性、五类桶与 features 一致、旧 heartbeat 兼容解析 | schema 校验通过；不可能出现同一 feature 两处矛盾状态；旧数据可读 |
| 缓存失效 | TIM version/signer/Android 改变、进程重启、同指纹刷新 | 旧结论失效并重建；同指纹不重复误报 |
| 现有 JVM 回归 | `DisableBigEmojiPolicyTest`、`ProviderAccessPolicyTest`、`TelemetryPayloadValidatorTest`、`ReportProtocolTest`、`ReportRateLimiterTest`、`ClockJumpHandlingTest`、`ResolveUrlValidatorTest` | 既有 47+ 项与新增夹具全部通过；不降低既有校验强度 |

现有 JVM 证据只能证明上述纯逻辑类中的已覆盖部分；`TargetResolver`、兼容矩阵、报告 schema 与缓存失效是待新增测试，不是当前已有。

### 8.2 静态/夹具对账

- 对 TIM 4.1.0/4050 官方 APK 维护一份**可复现的目标清单**（包名、versionName/code、签名摘要、类/方法描述符摘要/字段描述符）；对每个 `TargetSpec` 校验“存在且签名一致”，不只校验 `hookClass` 存在。
- 对 `hookAllMethods`/构造器/结构回退做 lint 规则：新增代码若未经 `TargetSpec` 显式白名单即失败；README/R1/注册表计数一致性单独检查。
- 对 UI 版本匹配做单测：`versionCode == 4050` 但 `versionName != 4.1.0`、`versionName == "4.1.0.9999"`、错误签名均不得显示“已支持”。

### 8.3 真机/动态测试矩阵（需在条件具备时执行）

| 维度 | 场景 | 期望 |
|---|---|---|
| 已验证基线 | TIM 4.1.0/4050 官方签名 + 历史 Android 17 设备、LSPosed API 93+；每一能力逐项启用 | 目标全部 MATCH；逐项记录 `DEVICE_INSTALL`、命中/功能结果；未命中的能力不得写 ACTIVE |
| 未验证 TIM 版本 | 任意其他 TIM 版本或同版本不同构建 | 默认 `UNVERIFIED`，不安装 Hook；UI 显示当前/已验证版本及原因；不崩溃 |
| 签名/身份 | 重打包/其他签名/签名读取失败（可行夹具 + 权限边界） | `IDENTITY_MISMATCH/DETECTION_FAILED`；Hook 不安装；Provider 拒绝；报告不伪造绿色 |
| Android 版本 | API 26/27（旧签名 API）、API 28–30、API 31–34、Android 17；同一包路径回归 | 签名读取/Provider/报告/UI 在各版本按声明工作；未测范围仍标未验证 |
| 进程矩阵 | main、`:MSF`、`:peak`、`:openSdk`、`:qzone`、`:qzonevideo`、`:mini*`、`:tool`、`:plugins` | 每能力只在其白名单进程安装；心跳按进程可追踪；不因主进程成功推断子进程 |
| 目标负向 | 删除/改签/移动目标后的测试夹具或新版本 APK | `TARGET_MISSING/DIFFERENCE` 精确列出 class/method/field；不落入宽泛回退 |
| TIM 更新 | 安装新版本 TIM → 打开面板/重启 TIM | 旧 profile 立即失效；未验证则暂停未验证 Hook；重新检测后显示新差异 |
| 功能回归 | 高/中风险项默认关闭；已验证项开关开/关；异常进程 / 多次重启 / 多进程切换 | 开关不丢；兼容性不覆盖用户偏好；关闭/异常隔离；无全局崩溃 |
| 报告/UI | 首页、功能列表/详情、诊断、复制报告；无心跳/旧心跳/多进程/超时 | 五类桶与证据等级一致；不把 INSTALLED 写成 ACTIVE；不展示敏感数据 |
| 性能 | 仅在启动/刷新生成报告，不在热路径写盘/打日志；目标解析缓存按 ClassLoader/进程失效 | 不阻塞 TIM 启动；重检测无重复 Hook；无内存泄漏 |

### 8.4 阶段 E 验收门槛（提案）

- [ ] **证据声明**：报告与 UI 只把 TIM 4.1.0/4050 声明为已验证目标；任何其他版本显示 `UNVERIFIED`，不出现“支持”。
- [ ] **身份门禁**：packageName + versionName + versionCode + signer 摘要 + Android 档案共同判定；fail-closed。
- [ ] **目标门禁**：每个 enabled capability 的全部 required `TargetSpec` 精确匹配才安装；没有模糊回退。
- [ ] **状态分层**：`support`、`runtime.lifecycle`、`evidence` 三层分离；`INSTALLED` 不推断 `ACTIVE/SUPPORTED`。
- [ ] **更新失效**：TIM 更新/重装/换签后旧结论失效并重新检测。
- [ ] **报告可审计**：schema 校验、五类桶、明确原因码、差异细节、建议动作可复制；不泄露账号/消息内容。
- [ ] **测试**：新增 JVM 架构/目标解析/schema 测试 + 既有回归全部通过；未验证动态项在测试矩阵中有明确“待设备”状态，不得伪报通过。

---

## 9. 迁移、兼容与回滚

### 9.1 本阶段的回滚

本阶段只新增本文档，不涉及运行行为。回滚本阶段只需删除 `docs/architecture/TIM_COMPATIBILITY_ENGINE.md`；无需回滚 APK、prefs、Provider 或 TIM。

### 9.2 未来实现的分阶段迁移

1. **阶段 0：影子报告（不改 Hook 行为）**
   - 新增环境指纹读取、`CompatibilityProfile` 数据与**只读**兼容性报告；不改变现有 Hook 安装顺序/条件。
   - 对现有运行结果做离线对账：哪些能力目标全部匹配、哪些仍是宽匹配/静态-only、哪些缺动态证据；为 E2 迁移清单提供依据。
2. **阶段 1：把目标规格接入安装链**
   - 先迁移已经精确的模块（如 `DisableBigEmoji`、`ChannelProxy`、`ShowAccurateGaggedTime`、`GalleryBg`、`QzoneAd` 等），再迁移宽匹配点。
   - 宽匹配点迁移前必须完成 E2 缺失证据清单；不得“猜一个签名先上线”。
3. **阶段 2：启用环境/目标门禁**
   - 只对精确 profile 且 required 目标全 MATCH 的能力安装；未验证版本默认停止；保留 `HookRuntime` 生命周期与明确原因。
   - 如产品确需试运行未验证版本，必须单独开关、默认关闭、二次确认并在报告中显式标记；当前设计不默认开启。
4. **阶段 3：UI/诊断与协议**
   - 首页/功能/诊断改为读取兼容性报告；新增协议 kind 与 validator/存储；按进程聚合心跳；保留旧 heartbeat/event 字段兼容。

### 9.3 配置、备份与存储迁移

- **不新增用户开关 key 来实现 E1–E4**：继续使用现有 42 个 key、默认值、依赖和 `FeatureRegistry` 接口；兼容性门禁是运行时判定，不是新的用户偏好。
- **备份**：派生兼容性报告/缓存不应导出到现有配置备份；`BackupManager` 的既有 schema 不因本设计改变。若未来新增开关，必须单独升级备份 schema 并保留旧版导入行为。
- **诊断存储**：新兼容性报告放独立 key/对象（如 `compat_report_v1`），不覆盖 `heartbeat_json`；多进程心跳扩展时，读取旧单对象格式回退，写入按 `proc` 映射，旧数据不删除。
- **协议**：新 kind 为追加式版本化协议；旧 Provider 拒绝未知 kind 时不得让宿主崩溃。升级顺序应为“BT7274 App（Provider/UI）+ 模块 APK 同步升级 → 重启 TIM”。若先更新 App 或先回滚一侧，旧心跳/开关应继续可用，新报告可能暂缺并在 UI 标“待检测/未收到”。

### 9.4 回滚触发与操作

建议的回滚触发（满足任一且影响已验证用户）：

- 已验证 profile 下多个核心能力因目标解析失败/异常率上升；
- 为 `UNVERIFIED` 用户误开 Hook 或版本误判导致自动安装；
- Provider 拒绝正常 TIM 报告/配置请求，导致心跳、规则或 UI 大面积异常；
- 新报告/UI 出现假绿色、把 `INSTALLED` 当 `ACTIVE` 或泄露敏感数据；
- Android 26/27 等旧路径出现 fail-closed 误拒绝且无法快速修复。

回滚操作（未来实施后）：

1. 停止发布并保留当前 prefs/诊断数据备份；记录触发版本、TIM 版本、签名摘要与复现日志。
2. 回退到上一个已验证的 BT7274 APK/模块版本；先停 TIM，再安装回滚 APK，随后重启 TIM，确认旧版心跳/Provider 正常。
3. 若新版本曾写入独立兼容性报告/多进程心跳 key：保留旧 key 不删除；若回滚版本不能读取，直接忽略，必要时由新版本工具清理派生缓存；**不要清空用户 42 个开关与规则**。
4. 回滚后重新检测 TIM 版本/签名；在问题定位前，不恢复对未验证版本自动挂钩。
5. 若需回滚某一 adapter：保留旧 profile 的目标规格，不要修改已验证 profile 来“兼容”新版本；回退模块代码或暂时关闭新 profile 注册。

### 9.5 兼容性迁移原则

- **profile 只增不改**：已发布 profile 的目标规格/签名/Android 范围保持不可变；修正必须新增 profile 版本并记录原因。
- **旧版本报告可见但不可冒充当前**：历史报告带 `profileId/version` 归档，当前视图只显示当前环境判定。
- **开关不回滚、结论可回滚**：用户开启的开关是偏好；兼容性门禁和报告可从 `SUPPORTED` 降为 `UNVERIFIED/TARGET_MISSING`，但不得擅自修改用户开关。
- **不承诺未知**：任何没有出现在已验证 `profiles` + 完整 `TargetSpec` 中的能力，兼容性状态只能是 `UNVERIFIED/TARGET_MISSING/DIFFERENCE`，不是“应该能用”；动态功能证据另行展示，不能用兼容性 `SUPPORTED` 冒充满贯验收。

---

## 10. 结论（给实现与评审的短清单）

1. **唯一已声明目标**：`com.tencent.tim` 4.1.0 / versionCode 4050，官方签名；其他版本未验证。
2. **当前实现已有**：包名过滤、进程分组、逐模块精确/半精确 Hook、`FeatureRegistry`、Provider 签名保护、心跳/诊断、`HookRuntime` 生命周期底座。
3. **当前缺失**：严格环境指纹与支持状态、`TargetSpec`/`FeatureCompatibility`/能力矩阵、精确目标匹配器、版本更新失效机制、结构化兼容性报告与 UI/诊断分桶。
4. **首先补的工程能力**：E1 环境判定 + E2 `TargetSpec` 精确匹配 + E4 报告 schema；先只读影子运行，再按能力逐个替换宽泛匹配，最后启用未验证版本隔离。
5. **绝不能再写出的声明**：“其他 TIM 版本已支持”“Android 8–17 全部兼容”“`INSTALLED` 即功能生效”“开关开启即已支持”“34 个模块均已真机功能验证”。只有证据等级和精确 profile 能决定结论。
