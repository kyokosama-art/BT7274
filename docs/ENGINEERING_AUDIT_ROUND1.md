# BT7274 Engineering Excellence — 第一轮审计报告（基线 v5.2.0 / versionCode 38）

> 审计性质：只读审计。未修改任何生产源码、Manifest、Gradle、Hook 或配置。本报告写入 `docs/` 作为交付记录。
> 基线：`work/ui2_stage2/bt7274-ui20/`（与 `dist/BT7274-UI2-v5.2.0.zip` 一致，5.2.0 / 38，kyokosama 签名）。真机：Xiaomi 25102RKBEC / Android 17 / 1200×2608，serial `acf938d4`，BT7274 5.2.0 已安装。

---

## 一、审计结论摘要（按优先级）

| 优先级 | 项目 | 结论 | 风险级别 |
|---|---|---|---|
| **P0** | `ConfigProvider` 访问控制 | `exported=true`，**无任何调用方校验**；真机实测 shell UID 可直接读取链接规则和任意布尔 key；`report` 可被任意外部 App 注入心跳/快照/Hook 事件/配置变更，直接污染诊断可信度 | 高（安全 + 诊断真实性） |
| **P1** | `GitHubUpdater` APK 校验 | 现有：HTTPS API、跳过 draft、包名、versionCode、最小文件大小、`.part` 落盘、系统安装器签名约束。缺失：**SHA-256 校验、APK 签名证书校验**、下载 URL/重定向/大小约束、hash 与 Release/资产对应 | 高（供应链） |
| **P1** | `Telemetry` 状态语义 | `INSTALLED` 只代表 `runHook { block() }` 正常返回，内部 `L.safe` 捕获的 MISS 仍会额外报 INSTALLED；异步回调/`L.safe` 外失败不进遥测；`SKIPPED` 在 UI 有标签但 Telemetry **没有生产者**；心跳/快照 payload 无校验、旧事件会长期主导健康度 | 中（诊断真实性） |
| P2 | 测试 / Gradle / CI | 无 `app/src/test`、无 `androidTest`、无 `.github`/任何 CI；Gradle 无测试依赖；release 无签名配置；README/DEVELOPMENT 大幅过期；`app/libs/*.jar` 被 `.gitignore` 忽略而 Gradle 又依赖它 | 中（可维护性/回归） |

---

## 二、P0：`ConfigProvider`、Manifest 与跨进程调用链

### 2.1 当前实现事实

**Manifest**（`app/src/main/AndroidManifest.xml`）
- `allowBackup="false"`；权限：`INTERNET`、`REQUEST_INSTALL_PACKAGES`、`QUERY_ALL_PACKAGES`。
- `.update.UpdateFileProvider`：`authorities="com.bt7274.update"`、`exported="false"`、`grantUriPermissions="true"`。
- `.ConfigProvider`：`authorities="com.bt7274.config"`、`exported="true"`；**未声明 `android:permission` / `readPermission` / `writePermission`，未配置 `android:process`（与 UI 同进程）**。
- `.ui.MainActivity`：`exported="true"`（仅 LAUNCHER intent-filter，正常桌面入口）。

**`ConfigProvider.call()`**（`ConfigProvider.kt` L25-89）对任意调用方开放全部方法：
| method | arg/extras | 行为 | 实际调用方 |
|---|---|---|---|
| `link` | 无 | 用模块 App 的私有 prefs 返回 `linkPkgBili` / `linkPkgXhs` / `linkOpenRules`（完整自定义域名规则原文） | `Config.syncLinkConfig(ctx)` L191-202（TIM 进程 `LinkRouter.ensureConfig` 调用） |
| `bool` | `arg=key` | `p.getBoolean(key, true)` 返回任意 SharedPreferences 布尔 key；**无任何调用方**（全文 grep 仅定义处） | 无 |
| `report` | `arg=JSON` | 直接 `DiagnosticsStore.record(ctx, arg)`，随后恒返回 `ok=true` | `Telemetry.flush()` L103（TIM 各进程） |
| `resolve` | `arg=url` | 在模块 App 进程用 `RuleEngine.match` 解析 URL，再用拥有 `QUERY_ALL_PACKAGES` 的 `PackageManager` 计算 `mode=deep/main/not_installed/no_entry/none`、`component`、`action`、`flags` 并返回 | `LinkRouter.resolveTarget(ctx,url)` L66（TIM 主进程） |

其余 provider 方法 `getType=null`、`query=null`、`insert=null`、`delete=0`、`update=0`，未提供 SQL/文件读写面；`onCreate=true`。

**跨进程调用链（真实）**
1. **遥测路径**：TIM 进程 `HookEntry.handleLoadPackage` → `Config.init` → `Telemetry.setProc/reportApplied/info` → 排队；`Application.onCreate` hook → `Telemetry.attach` → 后台 `executor` 线程 `ContentResolver.call(content://com.bt7274.config, "report", payload)` → BT7274 进程 `ConfigProvider.call` → `DiagnosticsStore.record` → 写模块私有的 `bt7274_diag` SharedPreferences（`events_json` 上限 300、`changes_json` 上限 100、`heartbeat_json`、`applied_json`）。`flush` 在 call 抛异常或返回 null 时把该 payload 放回队列尾并 break，下次心跳（60s）重试；队列上限 400，满了 `enqueue` 丢最旧。
2. **链接配置路径**：TIM 主进程 `LinkRouter.ensureConfig`（1.5s 节流）→ `Telemetry.attach(ctx)` + `Config.syncLinkConfig(ctx)` → provider `"link"`。
3. **链接解析路径**：TIM 主进程 `LinkRouter.resolveTarget` → provider `"resolve"` → 模块 App 进程的 `RuleEngine.match` + `PackageManager.resolveActivity/getLaunchIntentForPackage` → 返回组件名给 TIM 构造显式 Intent。Provider 不可用（如模块 App 被 force-stop）才回退到 TIM 本地的 `packageFor/isInstalled/resolveActivity`。
4. Provider 与 `MainActivity` 同进程（无 `android:process`），因此调用 provider 会在 BT7274 被正常调度时拉起/复用面板进程；`DiagnosticsStore` 与 UI 读同一份私有 prefs。

### 2.2 已存在的安全机制

- `ConfigProvider` 仅暴露 `call()`，CRUD/file 面不返回数据（无 SQL 注入面/文件读取面）。
- `UpdateFileProvider`：`exported=false` + 临时 URI 授权；`openFile` 强制只读、文件名白名单 `[A-Za-z0-9._-]+\.apk`、`canonicalFile` 校验父目录必须是 `filesDir/updates`，无目录穿越。
- `allowBackup=false`；无导出 Service/Receiver；仅 LAUNCHER Activity 正常导出。
- `resolve` 的 `RuleEngine.match` 只处理 http/https 且有 host 的 URL；`getApplicationInfo/resolveActivity/getLaunchIntent` 都 `runCatching` 包裹；provider 内不拼接 shell/不执行外部命令。
- `report` 写入的是本 App 私有 SharedPreferences，不写外部存储；`DiagnosticsStore` 对 events/changes 有上限（300/100），整个 `record` 有 `synchronized` 与 try/catch。

### 2.3 潜在风险（带可复现证据）

1. **外部任意 App 可读链接规则与包名**（隐私/指纹泄露）：`link` 返回完整 `linkOpenRules`、`linkPkgBili`、`linkPkgXhs`。`bool` 可把任意 key 当布尔探测（不存在返回 true，存在 false 返回 false）。**真机实测**（独立 UID 的 `adb shell`）：
   ```
   adb shell content call --uri content://com.bt7274.config --method link
   → Result: Bundle[{linkOpenRules=coolapk.com=com.coolapk.market, linkPkgXhs=com.xingin.xhs, linkPkgBili=com.example.piliplus}]
   adb shell content call --uri content://com.bt7274.config --method bool --arg antiRecall
   → Result: Bundle[{antiRecall=true}]
   ```
   shell UID 并非 BT7274、亦非 TIM；说明任何普通应用都能调用。
2. **遥测/诊断投毒（P0 最关键）**：任意 App 可 `call("report", json)`：
   - 伪造 `kind=heartbeat`（任选 `ts/proc/pid/moduleVersion/timVersionName/timVersionCode`）→ UI 显示假“已上报/正常”、伪造心跳时间；即使 TIM 未运行也可显示有心跳。
   - 伪造 `kind=applied` + 任意 `toggles` JSON 对象 → 写入 `applied_json`；UI 据此计算待重启差异、Hook 健康度“按已加载快照”、配置生效 PASS → 可伪造“配置已生效/全部正常”。`DiagnosticsStore.record` 不校验 toggles 是否 41 个已知 key，也不校验值类型/大小。
   - 伪造 `kind=hook,status=INSTALLED/ERROR/MISS`、`kind=config` → 污染事件日志与独立变更历史；`config` 还会被加入 `changes_json`（上限 100，可挤出真实变更）。
   - 大量/超大 payload → JSON 解析、SharedPreferences 写入、300 环形数组反复序列化；`applied_json` 可存超大对象；可造成面板卡顿/ANR/电量消耗（无大小上限、无速率限制）。
   - 由于 `report` 恒返回 `ok=true`，合法 Telemetry 与恶意调用无法区分；`heartbeat_json`/`applied_json` 没有调用来源或签名。
3. **`resolve` 外部可达**：任何 App 可拿候选 URL 调 `resolve`，得到 `not_installed/no_entry/deep/main` 及 `component`：可利用用户已配置的域名规则做安装/组件探测（规则本身又可通过 `link` 直接读走），也可重复调用消耗 PackageManager/CPU。`resolve` 只接受 RuleEngine 命中 URL，故不能任意注入 Intent，但仍属无谓暴露面。
4. **`bool` 方法未使用且默认 true**：即使不认为布尔配置敏感，它的存在让外部可枚举/误读任意 SharedPreferences key，属于不必要的攻击面。
5. **Binder 线程无速率/长度约束**：provider 默认跑在应用主线程外的 Binder 线程池，但 `DiagnosticsStore.record` 的 `synchronized` 与 SharedPreferences 序列化/apply 可被外部高频调用放大。
6. **兼容性约束**：`ConfigProvider` 必须对 TIM 的独立 UID（`com.tencent.tim` 及其 `:MSF/:peak/:tool` 等共享 UID 进程）可调用，**不能简单把 `exported=false` 或改成仅 signature 权限**（TIM 是腾讯签名，不会持有 BT7274 自定义签名权限），否则会直接破坏 LinkRouter/Telemetry。必须在 provider 内做运行时调用者校验。

### 2.4 推荐修改方案（P0，需负责人确认后实施）

在 `ConfigProvider.call()` 入口最早处加统一策略（新文件如 `security/ProviderAccessPolicy.kt`，纯 Kotlin 便于单测）：

1. 取 `val callingUid = Binder.getCallingUid()`，白名单：
   - `callingUid == Process.myUid()`（自身 App/测试）允许；
   - 否则必须 `packageManager.getPackagesForUid(callingUid)?.contains("com.tencent.tim") == true`，且建议进一步校验 TIM 签名证书 SHA-256 固定值（`PackageManager.GET_SIGNING_CERTIFICATES` API28+ / `GET_SIGNATURES` 旧路径）——防止系统里被替换成同包名但不同签名的伪造 TIM；证书 digest 存常量并记入文档，TIM 官方升级若换签名需同步更新（腾讯 TIM 签名稳定）。
   - 不满足 → 立即抛出 `SecurityException` 或返回空 Bundle（建议抛 `SecurityException` 便于日志/测试观测；不要在异常里回显规则内容）。
2. **方法级白名单**：
   - TIM UID：仅允许 `link`、`resolve`、`report`；拒绝 `bool` 与未知方法。
   - 自身 UID：上述 + 可选测试方法；建议 **删除/完全禁用 `bool`**（全项目无调用方，不影响功能）。
   - 其他 UID：已在上一步拒绝。
3. **`report` 内容校验**（provider 或 DiagnosticsStore 入口，建议纯函数 `TelemetryPayloadValidator` 便于 JVM 单测）：
   - 原始字符串最大长度（如 32 KiB；config 事件单独更小上限），超限拒绝；
   - `kind` 仅允许 `heartbeat` / `hook` / `init` / `config` / `applied`；
   - 必需字段类型检查；`proc` 必须等于 `com.tencent.tim` 或以 `com.tencent.tim:` 开头；`moduleVersion` 需匹配 `^\d+\.\d+\.\d+([-.][A-Za-z0-9]+)*$` 或长度上限；`ts` 限制合理范围（如不早于当前 10 分钟且不晚于当前+5 分钟，或至少不能覆盖更新的已有快照）；
   - `applied.toggles`：仅接受 41 个已知 `FeatureRegistry` key、值必须为 boolean，最多 41 项；不认识的 key 丢弃/拒绝；
   - 字段截断：`message`、`hookTag`、`proc`、`moduleVersion` 服务端再次截断（目前 `DiagnosticsStore` 对 hook/init 的 message 没有长度上限，仅 Telemetry 客户端 `take(800)`，provider 必须重做）；
   - `moduleId`/`status` 仅允许已知集合；`hook` 的 status 仅 `INSTALLED/MISS/ERROR/SKIPPED`（按 P1 语义）；
   - 非法 payload 不计入遥测、不写任何 prefs、不抛给调用方崩溃，返回可观测的拒绝结果（仅本地 logcat/诊断，不回显敏感细节）。
4. **`resolve` 输入约束**：URL 长度上限（如 2048/4096），只允许 http/https；可加单调用超时/长度保护；返回字段保持现有 `mode/pkg/source/component/action/flags` 不变。
5. **兼容性与回归**：TIM 的 `Telemetry.flush`、`Config.syncLinkConfig`、`LinkRouter.resolveTarget` 代码路径不需要改变；合法 UID/证书下返回内容/格式保持字节级兼容；Hook/配置/备份/规则 UI 不改；`adb shell` 外部调用应从“成功”变为 `SecurityException`/拒绝。

### 2.5 可能影响的现有功能

- 若校验过严（例如只允许 `com.tencent.tim` 精确包却漏了 `getPackagesForUid` 多进程/证书获取异常）→ TIM 遥测、链接规则同步、酷安解析全部失败；因此需要先做“自身 UID”“TIM UID”“其他 UID”三路径真机回归。
- `report` schema 校验必须与 `Telemetry` 产生的字段完全对齐（当前 heartBeat 有 `pid/timVersionName/timVersionCode`，hook 有 `hookTag/proc/status/message`，applied 有 `toggles/moduleVersion`，init 有 `hookTag/status/message/proc`，config 由 `recordConfigChange` 写 `hookTag/proc/status/message`）；不匹配会丢真实遥测。建议先加“宽松模式日志对比”（只记录拒绝原因）再启用强制拒绝。
- `bool` 无调用方；删除不影响现有功能。
- `LinkRouter` 回退逻辑在 provider 不可用时仍走本地解析（保持）；Provider 抛异常被 `runCatching` 接住（TIM 侧），不崩溃。

### 2.6 测试与验收方法（P0）

1. JVM 单元测试（新增 `app/src/test`）：
   - `ProviderAccessPolicy.isAllowed(callingUid, packagesForUid, ownUid, method)`：自身 UID、TIM UID（多包列表）、其他 UID、TIM 缺失签名/错误签名、空包列表、未知 method；
   - `TelemetryPayloadValidator`：合法 5 种 kind 全通过；超长、未知 kind、缺字段、非 boolean toggles、未知 toggle key、非法 proc/版本/ts、巨大嵌套 JSON 全部拒绝且不写 store。
2. 真机（adb + 设备）：
   - `adb shell content call --uri content://com.bt7274.config --method link` → 拒绝（shell UID）；`bool`、`resolve` 同；
   - 正常打开 TIM 点击 `https://www.coolapk.com/...` 仍走 `deep/main via provider` 日志；`linkjump` 规则中心 URL 测试器仍命中；
   - 重启 TIM 后 `bt7274_diag.xml` 仍有 5.2.0 `applied_json` / heartbeat / hook 事件；停用 TIM 后无假心跳；
   - 尝试用测试 App（不同 UID）调用 `report` 伪造心跳 → 被拒，诊断页仍显示真实“待检查/超时”，不出现绿色假上报；
   - 恶意超大 payload → 被拒且 BT7274/TIM 无 ANR/崩溃。
3. 验收标准：外部 UID 全部方法拒绝；合法 TIM 的 3 条 provider 路径全部工作；诊断页实际数据无回退；`git diff` 不含 Hook/Config key/备份/规则语义改动。

---

## 三、P1：`GitHubUpdater` APK 校验机制

### 3.1 当前实现事实（`update/GitHubUpdater.kt` + `MainActivity` L4957-5073）

**已有验证/机制：**
- API：`https://api.github.com/repos/kyokosama-art/BT7274/releases?per_page=10`（常量 HTTPS）；`connectTimeout=12s`、`readTimeout=20s`；`User-Agent=BT7274-Updater`；`Accept: application/vnd.github+json`。
- 选择 Release：遍历数组，跳过 `draft`；优先第一个 `prerelease=false`，否则回退最新非 draft prerelease；要求 `tag_name` 非空；按 asset 名 `.apk` 优先 `BT7274` 开头；不检查 `published_at`/版本号与 tag 一致性（版本取 tag 去掉 v/V）。
- 下载：`URL(url).openConnection() as HttpURLConnection`，超时 15s/30s，`instanceFollowRedirects=true`，`Accept: application/octet-stream`；写 `dest.part`（64KiB buffer；Content-Length 仅用于进度），完成检查文件存在且长度>0，删除旧 dest 后 rename/copy；返回 dest。无大小上限、无 hash、无 HTTPS/重定向目标校验、无断点续传/磁盘空间检查。
- 校验：`validateDownloadedApk(ctx,file)`：文件存在且 `length>=1024`；`getPackageArchiveInfo(path, 0)` 能解析；`packageName == ctx.packageName`；`versionCode > currentVersionCode`。不通过返回中文错误，调用方 `dest.delete()` 且不拉起安装器。
- 安装：`installApk`：Android 8+ 检查 `canRequestPackageInstalls()`，未授权跳 `ACTION_MANAGE_UNKNOWN_APP_SOURCES`；通过 `content://com.bt7274.update/<name>` + `ACTION_VIEW` + `application/vnd.android.package-archive` + `FLAG_GRANT_READ_URI_PERMISSION/NEW_TASK` + ClipData 拉起系统安装器；`UpdateFileProvider` 只读/路径安全。
- UI：`startDownload` 后台 `Thread`；`safeName` 正则 `[A-Za-z0-9._-]+\.apk`，否则 `BT7274-v${rel.version}.apk`，落在 `filesDir/updates`；`pendingApk/pendingInstall` 内存态；自动更新由 `autoUpdate` 默认 true 触发。

**缺失：**
1. **无 SHA-256**：不读取 GitHub asset 的 `digest`（新 API 字段）或独立 `SHA256SUMS`；下载过程不计算摘要；校验不比对任何期望摘要；仅凭长度/包名/版本号。
2. **无 APK 签名证书验证**：`getPackageArchiveInfo(...,0)` 不验签；不比较签名证书与当前已安装 BT7274 的签名证书（更无固定 `9ac4b32d…` 指纹校验）；未检查是否未签名/多签名/签名方案。
3. **无下载来源约束**：不验证 API 返回的 `browser_download_url` 是 HTTPS/GitHub 域；`instanceFollowRedirects=true` 会跟随任意重定向，无最终 URL/scheme/host 校验。
4. **无大小/资源界限**：不按 API `apkSize` 或最大上限限制下载；不校验 `Content-Length` 与 `apkSize` 一致；无磁盘空间/超时重试策略；极端大文件可写满 `filesDir`/拖慢。
5. **无 Release/资产关联校验**：`validateDownloadedApk` 不接收 `ReleaseInfo`，不检查 APK 的 `versionName` 与 `rel.version`/tag 一致性、不检查 APK 的 minSdk/targetSdk、不检查 `apkSize`；`apkName` 来自 API 仅做文件名 sanitize；不校验 `versionCode` 与 `versionName` 对应关系。
6. **信任模型**：唯一信任根是系统 TLS + GitHub API/账号/Release 资产；若 GitHub 账号/Release 被篡改或中间证书/代理信任被破坏，应用会把任意满足包名/版本号的 APK 交给系统安装器。系统安装器通常会在覆盖安装时拒绝签名不一致的更新，但这是**安装阶段事后拒绝**，不是 app 更新器验证；且不能替代 hash/证书校验，用户可能被诱导卸载重装/安装恶意包。
7. **签名配置/发布流程**：Gradle `release` 无 `signingConfig`，产出 `app-release-unsigned.apk`；当前真机签名靠 `scripts/sign_bt7274.ps1`（kyokosama）手动签名；README/DEVELOPMENT 还写 debug keystore/v1.9；更新器固定校验逻辑没有与发布脚本强制绑定。
8. **CI/测试缺位**：更新器无单测/仪器测试；无测试假服务/夹具 APK；`parseVersion/isNewer` 仅自带逻辑，无边界用例（`v5.2.0` vs `5.2.0-beta`、多段、缺段、leading zero 等）。

### 3.2 推荐修改方案（P1 更新器，分两步）

**Step 1（发布侧 + 客户端 hash）：**
- 发布流程为每个 APK 资产同时发布 SHA-256：优先使用 GitHub Release Asset API 的 `digest`（形如 `sha256:<64hex>`），同时可上传 `SHA256SUMS.txt`（包含 `BT7274-vX.Y.Z.apk` 的 hex）作为兼容源；文档规定发布必须带摘要。
- `checkLatest()` 解析并保存 `apkSha256`（优先 `digest`；缺失时从同一 Release 的 `SHA256SUMS.txt` 获取；仍缺失则**拒绝对话框/自动更新并提示“Release 缺少摘要，已拒绝自动更新”**，不要静默降级）。
- `downloadApk()` 流式计算 `MessageDigest("SHA-256")`；下载前 `https` 校验；仅允许 GitHub 发布域的重定向（如 `github.com`、`objects.githubusercontent.com`、`raw.githubusercontent.com` 按实际资产跳转白名单；对每个重定向手动处理并校验 scheme=https/主机白名单，禁用任意跟随或校验最终 URL）；强制最大大小（如 `apkSize` 存在时要求 `contentLength` 匹配；总字节 ≤ 例如 50MB）；`flush`+`fd.sync()`（可选）；流式边下边算，失败/超限删除 `.part`。
- 新增 `ApkSignatureVerifier`：在 `validateDownloadedApk(ctx,file,expectedSha256,release)` 中：
  1. 先比 SHA-256（hex 常量时间比较），不符立即返回错误并删除；
  2. `getPackageArchiveInfo(path, GET_SIGNING_CERTIFICATES)`（API28+；<28 GET_SIGNATURES）取 signer 证书 DER → SHA-256；与当前安装包 signer SHA-256 比对，并建议与固定常量 `9ac4b32d1b4d3dc93d822767d5ed9c5aee9bfc61e1aab49fc92f608043899498` 比对（当前 kyokosama 发布证书）；无签名/多签名/历史签名异常均拒绝；
  3. 包名 == `ctx.packageName`；versionCode > current；versionName 与 tag 规范化版本一致（明确规则 e.g. `tag.trimStart('v','V') == info.versionName`）；`apkSize` 与实际长度一致；minSdk 合理；
  4. 全部通过才进入 `installApk`；否则 `dest.delete()`、不设置 `pendingApk`、不启动安装器、UI 显示具体原因（不显示内部敏感路径）。
- 保留现有 `UpdateFileProvider`（已安全）；无需修改 Manifest Provider 导出。

**Step 2（测试/发布硬化）：**
- 纯 Kotlin `Sha256`/`ApkVerifier`/`ReleaseIntegrity` 函数便于 JVM 单测；不把 release keystore 放入仓库/CI；CI 只产 unsigned + 测试证书夹具；真机发布用受保护的 keystore。
- `checkLatest`/`downloadApk` 接受可注入 `HttpFetcher`/URL 流接口，默认实现仍 `HttpURLConnection`；以便 mock 403/429/非法 JSON/缺资产/重定向到 http/长度超限。

### 3.3 可能影响的现有功能

- `checkForUpdate`/`startDownload` 调用签名需扩展 `ReleaseInfo` 字段（新增 `apkSha256`），旧 Release 无摘要 → 首次上线该版本后，**没有 digest/SHA256SUMS 的历史 Release 将不能自动更新**（应明确提示并保留手动 GitHub Releases 入口；发布新版本时必须带摘要）。这是有意的安全取舍，需负责人确认。
- 证书与当前安装包比对：若用户当前装的是 debug/第三方重签版，正式签名更新会被拒（符合安全预期，需在错误提示说明）；当前真机为 kyokosama 签名，合法发布不受影响。
- 下载流程变严格（大小/域名/重定向）可能拒绝异常网络环境下的代理跳转；需在白名单和错误文案上兼容。
- 自动更新默认开启保持不变；校验失败不得拉起安装器（当前也是仅 err==null 才 launch；新增失败分支保持）。

### 3.4 测试与验收方法（P1 更新器）

- 单元测试（JVM，新增）：`Sha256.hex` 空/小/大字节流、已知向量；`validateApkMetadata` 包名/版本/versionName/大小边界；`parseVersion/isNewer` 边界；`pickApkAsset` 跳过 unsigned/debug/优先 BT7274 与 digest 解析；fake HTTP 响应 403/429/非 JSON/缺 digest/重定向到 http/超 30MB → 全部拒绝。
- 仪器/真机：准备夹具（同一 kyokosama key 签的更高版本 APK；不同 key 签的同包名 APK；同包名同 key 但版本号更低；正确 APK 改 1 字节；截断文件；额外大文件）；预期：
  - 正确且 hash 匹配/证书匹配 → `validateDownloadedApk` 返回 null → 系统安装器出现；
  - hash 改 1 字节 → 返回 SHA-256 不匹配、文件删除、不启动安装器；
  - 不同签名 → 返回签名/证书不匹配、文件删除、不启动安装器；
  - 低 versionCode/错包名/错 versionName → 拒绝；
  - Release 无 digest → 不自动下载、提示缺摘要；
  - 正常从 v5.2.0 升 v5.2.1 真机回归。
- 验收标准：代码中不存在“只凭包名/versionCode 即允许安装”的路径；每个 APK 在进入 `installApk` 前均经过 hash + signer 证书 + 包名 + 版本 + 大小校验；有真实成功与失败结果记录。

---

## 四、P1：`Telemetry`、`L.safe()` 与 Hook 注册流程语义

### 4.1 当前流程事实

- `HookEntry.handleLoadPackage(lpparam)` 只处理 `com.tencent.tim`；`Config.init(null)` → `Telemetry.setProc(proc)`（首次有效）→ `Telemetry.reportApplied(Config.snapshot())` → `Telemetry.info("boot",...)` → `L.safe("telemetry-attach")` hook `Application.onCreate`（after → `Telemetry.attach(app, proc)`）→ 按 `Config.*` 与进程类型条件调用 `Telemetry.runHook(moduleId, tag, proc) { XHook.install(cl, proc) }`；`link_jump` 在主进程无条件 runHook；`anti_recall` 主/网络进程有两个 runHook（`mod:recall-boot` 仅注册 Application.onCreate hook；`mod:recall-direct` 直接 install），实际 AntiRecallHook 在 Application.onCreate 回调里由 `L.safe("mod:recall")` 安装。
- `Telemetry.runHook`：`currentModule.set(moduleId)` → `try { block(); reportHook(..., "INSTALLED", "Hook 安装流程完成") } catch (Throwable) { reportHook(..., "ERROR", msg) } finally { currentModule.set(prev) }`。**正常返回即 INSTALLED**。
- `L.safe(tag) { block() }`：捕获 `Throwable` → `L.log("$tag MISS: ...")` → `Telemetry.reportMiss(tag,msg)`；`reportMiss` 仅当 `currentModule.get() != null` 时上报 `kind=hook,status=MISS`，否则静默返回（仅 logcat）。许多 Hook 在安装函数内部使用 `L.safe`（如 `ArkClickHook`、`LinkJumpHook`、`TimEntryHook`），或在 afterHookedMethod 回调里使用 `L.safe`（如 `TimEntryHook` 的 `entry:inject`、`AntiRecallHook` 的 `mod:recall`）；后者执行时 `runHook` 已返回，ThreadLocal 通常为 null。
- Telemetry 其他：`reportApplied`/`info`/`heartbeat`/`hook` JSON 见 `Telemetry.kt`；心跳首次 attach 时入队 + `scheduleAtFixedRate(60s)` 周期入队；`MODULE_VERSION = 5.2.0` 编译进事件；队列并发队列上限 400；`flush` 单线程 executor 顺序投递，失败重排队首条到尾部（最多保留 400）。
- `DiagnosticsStore.record`：`kind=applied` 覆盖写入 `applied_json` 并追加 `init` 事件（不校验 toggles 数量/key/boolean 类型）；`heartbeat` 覆盖 `heartbeat_json`，仅 proc/pid 改变才追加事件；其他 kind 追加 events（最多 300）；`config` 同时 appendChange（最多 100）；事件没有 moduleVersion 字段，`snapshot` 按文件顺序读回。
- 当前 UI 语义（5.2.0）：`moduleHealth` 对每个模块取 `evs = events.filter { kind=="hook" && moduleId==id }`，结果优先级 `ERROR > MISS > INSTALLED > SKIPPED > 待检查`；`runtimeEnabled` 有 `applied` 时按快照判断（关闭→已关闭）；`heartbeatFresh` 150 秒；`eventLabel/eventColor` 支持 `SKIPPED`，Phase E 筛选 chip 加入“跳过”，`moduleHealth` 新增 SKIPPED→“已跳过”不计异常；**但 Telemetry 中没有任何产生 SKIPPED 的代码路径**（grep `SKIPPED` 仅 UI/Diagnostics 读取与 label）。

### 4.2 真实语义问题（证据）

1. **INSTALLED ≠ 目标 Hook 成功**：
   - `ArkClickHook.install`：`L.safe("ark:bypass") { ... if (hooks.isEmpty()) { L.log("ark: bypass MISS — ...") } else { installed=true; ... } }`。若 `hooks.isEmpty()`，没有抛异常/没有 `reportMiss`，`L.safe` 正常返回 → `runHook` 报 **INSTALLED**，尽管目标方法未找到、模块并未挂上。logcat 只有 “MISS”，遥测/健康度显示“正常”。
   - `LinkJumpHook.install`：`L.safe("linkjump") { ... }` 内若 `hookMethod` 抛异常 → `L.safe` 上报 MISS 后正常返回 → `runHook` 又报 INSTALLED；同一 run 同时有 MISS 与 INSTALLED 两条事件；`moduleHealth` 目前因 MISS 优先显示 MISS，但事件流/计数含假 INSTALLED。
   - `AntiRecallHook`：`runHook("anti_recall", boot)` 只注册了一个 Application.onCreate hook 即报 INSTALLED；真正的 `AntiRecallHook.install` 在之后 `L.safe("mod:recall")` 中执行，失败时 ThreadLocal 为空 → `reportMiss` 丢弃；安装失败只留 logcat，界面报 INSTALLED。
   - `TimEntryHook.install`：注册构造器 hook 后即返回；之后每次 `entry:inject` 的 `L.safe` 失败同样无法归因到模块（ThreadLocal 已清）。
   - `Telemetry.runHook` 的 `INSTALLED` 文案“Hook 安装流程完成”其实是准确措辞，但 UI 把它显示为“正常/INSTALLED 次上报”容易被读作“功能已实际生效”；README/UI 也把它当健康度。这是语义层问题，不是编译问题。
2. **`L.safe` 归因窗口过窄**：只在 Swift? `runHook` 同步 block 内；`L.safe` 捕获的 `Throwable` 全部触发 `reportMiss`（包括 `Error`），但只在 currentModule 存在时记录；异步/后续回调、其它 `try/catch`+`L.dbg`（`LinkJumpHook` 的 beforeHookedMethod、许多 Hook callback）不会进入遥测；`L.dbg` 仅在 debugLog 下写 logcat，不是诊断事件。
3. **重复/空报告**：`anti_recall` 一个模块两次 runHook（boot/direct）→ 健康度可看到重复 INSTALLED；`runHook` 的 `if (installed) return` / 条件不满足 early return 仍报 INSTALLED（例如多个 Hook 有 `if (installed) return` 幂等保护）；`Telemetry` 无“未找到目标”独立状态。
4. **SKIPPED 无生产者**：`Telemetry` 只有 `reportHook`（INSTALLED/ERROR）、`reportMiss`（MISS）、`info`、`reportApplied`、heartbeat；没有 SKIPPED 方法。HookEntry 通过 `if (Config.xxx)` 直接把关闭的模块排除，不产生任何事件；UI 的“已关闭”由 prefs/applied 推导，不是 SKIPPED 事件；Phase E 新增的“跳过”筛选/健康度标签目前永远为 0（除非未来外部/异常写入）。需要明确“关闭 = 无事件 + 已关闭；显式跳过 = SKIPPED 事件”的语义。
5. **健康度聚合未按时间/版本过滤**：`events_json` 环形只保留 300 条，历史跨版本/跨模块；`moduleHealth` 只按 moduleId 取所有历史；某模块曾 MISS，即使新进程/新版本已 INSTALLED，只要旧 MISS 仍在 300 环内，健康度仍显示 MISS（优先级 miss > installed）；反之 `installed` 也只看最后一条，不验证当前进程/心跳新鲜度（`moduleHealth` 未检查 `heartbeatFresh`；首页“运行状态”检查，但健康度卡片在心跳过期时仍可能显示“正常 31”；UI 需诚实区分“最近一次上报”）。事件没有 `moduleVersion`/`runId`，无法判断是否属于当前模块版本；`applied`/heartbeat 只保留最新一次写入（跨进程覆盖），旧进程心跳/快照可能覆盖新进程；无 ts 单调校验（恶意/乱序旧时间可覆盖新状态）。
6. **队列/重试语义**：`flush` 失败时 `queue.add(payload)` 把失败项移到队尾后 break，可能打乱顺序（对 events 顺序/Ring 有影响）；`enqueue` 超过 400 丢最旧；`reportApplied` 在 attach 前入队，provider 不可用时保留；Provider 被拒绝（P0 加校验后）合法 TIM 仍应通过；`provider.call("report")` 返回值非 null 才认为 delivered（`ok=true`），P0 校验后要保持合法返回 Bundle。
7. **多进程心跳**：每个 TIM 进程（main/:MSF/:peak/:tool/:video/:qzone 等）独立 attach/60s heartbeat；DiagnosticsStore 只保存最后写入的单个 heartbeat（按 proc/pid 是否变化追加 init）；UI `heartbeatFresh` = 最近任一次心跳 ≤150s，只说明“最近 150 秒内至少有一个 TIM 进程上报”，不能说明所需进程（如 main、:MSF）都存活；`moduleVersion` 不一致时 runDiagnosis 校验的是最新 heartbeat 的版本，可能被另一进程更新版本遮盖。
8. **配置/事件语义**：`reportConfigChange` 只由 UI/preset/import 写 events + changes；TIM 上报 `kind=config` 也会写 changes（但合法 Telemetry 目前没有发送 config，只有 provider 外部可伪造）；`clearEvents` 保留 changes/applied/heartbeat；`applied` 事件和 `heartbeat` 事件分别影响“配置与运行状态区分”，UI 5.2.0 已分行，但数据来源/验证仍缺。

### 4.3 推荐修改方案（P1 Telemetry 语义，不改变 Hook 行为）

**原则**：保留事件 JSON key/status 兼容（`INSTALLED/MISS/ERROR/SKIPPED`），不新增会让旧 UI/备份不认的存储结构；先语义诚实，后考虑 UI 文案；任何 Hook 逻辑改动都必须单独评审。

1. **`runHook` 结果聚合（核心）**
   - 在 `Telemetry` 为当前线程 run 维护 `HookRun(moduleId, misses: MutableList<String>, startTs)`；`L.safe` 的 `reportMiss` 命中当前 run 时标记 `miss`；`runHook` 正常返回后：
     - `misses.isEmpty()` → 报 `INSTALLED`（但仅代表“安装流程正常返回”，不是“所有目标已验证”）；
     - `misses.isNotEmpty()` → 报一条 `MISS`（message 含第一个/数量/失败 tag），**不再追加 INSTALLED**（避免同一 run 同时成功+失败；旧 UI 已优先 MISS）。
   - `runHook` 捕获到逃逸异常 → 保持 `ERROR`（不要同时 INSTALLED）。
   - 增加 JVM 可测的纯策略函数（如 `HookStatusPolicy.outcome(escapedThrowable, misses)`），无需 Xposed 即可单测（正常→INSTALLED；内部 MISS→MISS；异常→ERROR；多次 MISS 聚合；空 block→需见下）。
2. **消除“空返回假成功”**
   - 给关键安装函数明确失败信号（不要改变实际 Hook 逻辑）：`ArkClickHook` 在 `hooks.isEmpty()` 时 `throw IllegalStateException("ARK_CONFIG_MODEL#a not found")`（或返回 Boolean 由调用方 throw）；`LinkJumpHook` 在 `n==0` 时抛错；`TimEntryHook` 在找不到 binding/类时抛错而非仅 return；或在 `runHook` 增加必须由 hook 显式确认的 `HookInstallResult`（`Installed(count)`/`Skipped(reason)`/`Failed(reason)`）；第一阶段建议对已识别“0 hook”分支加显式失败，其他 Hook 逐个审计（列表在实施阶段补齐）。
   - `installed` 幂等保护提前返回时，不应再报一次 INSTALLED；给 `runHook` 传 `alreadyInstalled` 跳过一次或改为每个模块一次注册。
3. **`L.safe` 归因修复**
   - 新增 `L.safeFor(moduleId: String, tag: String, block)` 或 `Telemetry.withModule(moduleId) { ... }` 用于异步/回调（`TimEntryHook.entry:inject`、`AntiRecallHook` Application.onCreate 回调、LinkJump before 回调等）；只改变遥测归因，不改 Hook 条件/返回值。
   - `L.safe` 继续保留全局 logcat；当无 module context 时允许 `reportMissFor(moduleId...)`（明确模块）或记录 `unattributed MISS` 诊断（可选，不改变健康度），至少不要静默丢失真实异常。
   - 给 `reportMiss` 增加 moduleVersion/ts/proc 可选字段（向后兼容 JSON；旧记录读取忽略未知字段）。
4. **SKIPPED 语义落地**
   - 定义：仅当模块被启用但 Hook 主动判定“当前宿主/版本/进程不适用而跳过”时产生 `SKIPPED`，由 `Telemetry.reportSkipped(moduleId, tag, proc, reason)` 发出；配置关闭的模块不产生事件，UI 继续用 `appliedSnapshot`/当前 prefs 显示“已关闭”；不要把跨进程未执行都当 SKIPPED（避免 31 个模块 × 多进程噪音）。
   - 先对明确“故意跳过”的分支接入（如 host 版本不匹配的软 Hook，若有），并保证 `moduleHealth` 将 SKIPPED 排为“已跳过/非故障”；JVM 测试用例覆盖 SKIPPED 不计异常、不覆盖 INSTALLED/MISS/ERROR 的优先级。
   - Phase E 的 `已跳过` UI/chip 保留，文档如实说明生产者接入范围；不要把 UI 已有标签当作功能已实现。
5. **心跳/快照语义**
   - Provider 校验（P0）先保证来源真实；在 `DiagnosticsStore.record` 对同一状态加 ts 单调保护：旧 ts 的 heartbeat/applied 不得覆盖新 ts（允许同 ts 幂等）；保留旧键兼容。
   - 推荐新增可选 `heartbeats_json`（按 `proc` 映射）或至少记录 `lastHeartbeatProc`；UI 明确显示“最近一次心跳（任选进程）”；`runDiagnosis` 版本/新鲜度判断按当前心跳逐字段；不删除旧 `heartbeat_json`，旧版本备份/读取兼容。
   - `moduleHealth` 只聚合**当前 moduleVersion / 当前 run 窗口**的 hook 事件（若新增可选 `moduleVersion`/`runId` 字段则过滤；旧事件无字段按兼容策略保留并标注“历史/版本未知”），避免旧 MISS 永久压制新版本真实状态；至少 UI 标注“最近一次上报”而非绝对“正常”。
   - telemetry JSON 字段上限/校验在 provider 层统一做（P0），Telemetry 发送端仍截断 800。
6. **不要做的事**：不要通过简单把所有 `INSTALLED` 改成“正常”来掩盖问题；不要删除现有 events 字段导致 `DiagnosticsStore`/备份不兼容；不要把 SKIPPED 当 ERROR；不要修改任何 Hook 条件/开关默认值。

### 4.4 可能影响的现有功能

- `moduleHealth`、诊断卡片、首页“已上报”、事件筛选/计数、`appliedSnapshot` 待重启差异、TIM 进程心跳显示都会受语义改动影响；必须在同一 PR 中给出前后真机数据对比（空 hook 模块应从“正常”变“MISS/未找到目标”；真实正常模块保持“正常”；关闭模块保持“已关闭”；SKIPPED 不显示为异常）。
- Hook 行为不变（只改变异常报告/返回信号）；`Config` key/default、备份 schema（`BackupManager` 不存诊断）、RuleEngine 不变。
- 旧设备上已存 events 仍按旧语义读取；不能要求用户清空日志才能得到诚实结果；必要时版本过滤+UI 说明。

### 4.5 测试与验收（P1 Telemetry）

- 新增纯 JVM 单测（无需 Android）：`HookStatusPolicy`（block 正常→INSTALLED；L.safe 捕获 MISS→MISS 且无 INSTALLED；block 抛异常→ERROR；多条 MISS 聚合；SKIPPED 优先级）；`TelemetryPayloadValidator`（见 P0）；`HeartbeatPolicy`（150s 边界、旧 ts 不覆盖新 ts、多 proc 选择）。
- 集成/真机：
  1. 正常 TIM 重启：真实 31 模块 INSTALLED、0 MISS/ERROR（记录 5.2.0 当前基线）；健康度数字、首页数字。
  2. 注入“找不到目标”夹具（或 hook 一个测试类不存在的模块）：遥测只出现 `MISS`，UI 模块状态为 MISS/已跳过而非正常；logcat 与诊断一致。
  3. 关闭某模块并重启 TIM：applied snapshot 开数减少；该模块显示“已关闭”，无 SKIPPED/MISS；故障数不增加。
  4. 停 TIM/超过 150s：首页显示“待检查/心跳超时”，健康度不能被旧心跳伪装正常（可配合 P0 拒绝伪造心跳）。
  5. 多进程（main/:MSF/:tool）分别重启：心跳/快照按进程真实更新；旧版本/旧时间事件不覆盖新快照。
- 验收：每个诊断状态都能在代码中找到唯一生产者（INSTALLED/MISS/ERROR/SKIPPED/已关闭/待检查各自定义），且 UI 文案与实际证据一致；测试覆盖上述转移。

---

## 五、测试目录、Gradle 配置与 CI 工作流审计

### 5.1 当前事实

- **无 Git 元数据**：活动工程不是 git 仓库（无 `.git`），无分支/提交/PR 历史；无法用 `git diff`/blame 追溯；本次以 `dist/BT7274-UI2-v5.2.0.zip` 作为基线。
- **无测试代码**：`app/src/test`、`app/src/androidTest` 均不存在；全项目扫描 `Test.kt/Test.java/test/` 0 个；`app/build.gradle.kts` 无 `testImplementation`/`androidTestImplementation`，无 JUnit/Robolectric/Mockito；仅 `compileOnly(fileTree("libs"){ include("xposed-api-stub*.jar") })`；无 `testOptions`。
- **无 CI**：无 `.github/`、无 workflow、无 `.gitlab-ci.yml`/Jenkinsfile/Azure pipelines（扫描 0）。
- **Gradle**：根 `build.gradle.kts` 固定 AGP 8.7.3 / Kotlin 2.0.21；Gradle 8.11.1 wrapper；`compileSdk 35 / minSdk 26 / targetSdk 34`；`android.useAndroidX=false`；`release { isMinifyEnabled=false }`；**无 signingConfig / productFlavors / lint 配置 / test 配置 / dependency lock / dependency verification**。`release` 产物为 `app-release-unsigned.apk`（1.3MB 级），发布签名靠工程外 `scripts/sign_bt7274.ps1`（kyokosama）。
- **Stub 陷阱**：`app/build.gradle.kts` 依赖 `app/libs/xposed-api-stub*.jar`；当前工作区物理存在 `app/libs/xposed-api-stub-1.5.jar`（9,234 B），但 `.gitignore` 明确 `app/libs/*.jar` 忽略；`docs/DEVELOPMENT.md` L127-135 说必须从 `stub-src/` 现场生成；README L211 只写 `./gradlew :app:assembleDebug`，未提 stub 生成/离线缓存/签名步骤。干净 clone 直接 Gradle 会因找不到 Xposed API 类失败（Phase A 已实测）。当前构建成功依赖隔离 `GRADLE_USER_HOME=work/gradle_clean`（用户级 `~/.gradle` transform metadata 损坏）+ 手工放 stub jar；CI 需显式解决这两点。
- **已有可用构建**：Phase G 实测 `gradle assembleRelease --offline --no-daemon` 成功（45 tasks），手工 Kotlin+aapt2+d8+zipalign+apksigner 流水线（`scripts/build_bt7274_any.ps1`/`sign_bt7274.ps1`）也可用；但这些都是 ad-hoc 脚本，位于 `.gitignore` 的 `scripts/`/`work/` 下，不随源码包交付/不可复现于 CI。
- **Lint/质量工具**：无 ktlint/detekt/Android Lint 基线/静态分析规则；无测试覆盖率；无依赖清单锁定（仅 stub compileOnly，无第三方运行时依赖是优点）。
- **文档/构建真实差异**：README 的 `./gradlew :app:assembleDebug` 未验证（实际验证的是 `assembleRelease`）；DEVELOPMENT 路线 B 是旧 `BT7274\` 根目录、`versionCode 10/versionName 1.9`、debug keystore 旧命令。

### 5.2 推荐修改方案（P2 工程基线，建议 P0/P1 后启动）

1. **建立最小可重复测试基线**：
   - `app/build.gradle.kts` 增加 `testImplementation("junit:junit:4.13.2")`（或 Kotlin test，若离线缓存不可用则在 CI 联网拉取；勿加 AndroidX/Compose 运行时依赖）；新增 `app/src/test/java/...` 纯 JVM 测试（不依赖 Android 框架的 policy/validator/version/sha256/rule parsing 优先；Android 依赖用仪器测试/真机脚本）。
   - 将 `ProviderAccessPolicy`、`TelemetryPayloadValidator`、`Sha256/ReleaseIntegrity/ApkVerifier`、`RuleEngine`、`BackupManager` JSON schema 校验设计为纯函数/可注入，便于无 Xposed 单元测试；Xposed Hook 行为用真机 + logcat/诊断数据验收。
2. **CI 工作流**（建议 `.github/workflows/ci.yml`）：
   - ubuntu-latest，Java 17，Android SDK 35/build-tools 35（使用 android-actions/setup-android 或预装 SDK）；
   - step 1：从 `stub-src/` `javac --release 8` 生成 `app/libs/xposed-api-stub-1.5.jar`（或决定将现有 stub jar 纳入版本控制并移除 `.gitignore` 规则，二者选一，保证 docs 与实际一致）；
   - step 2：`./gradlew test lint assembleRelease`（网络允许首次下载 AGP/Kotlin；缓存 Gradle）；
   - step 3：若 secrets 提供 release keystore 则签名并验证 `apksigner verify --print-certs`；无 secrets 时仅产 unsigned，不把密钥放入仓库；上传 APK/测试报告/校验和；
   - 可选：Android emulator instrumentation（需处理 Xposed stub/非 root 环境）只跑纯 Android 组件测试（provider/updater 校验）；Hook 真机回归仍需自托管 root 设备（如当前 Xiaomi/Android 17）或手工验收清单。
3. **工程配置**：固定 Gradle wrapper distribution SHA-256；锁定依赖版本（已有精确版本）；启用 dependency verification（可选）；`release` 保持 `isMinifyEnabled=false`（LSPosed 反射 Hook 不混淆可降低风险）；增加 `lint { abortOnError = true }` 前先清理基线告警；添加 `gradlew --version`/SDK 检查说明；`.gitignore` 与 docs 决定 stub jar 入库或生成，二者统一。
4. **回归脚本**：把本次使用的真机验证（安装/重启 TIM、`adb shell content call` 拒绝测试、诊断 prefs 检查、截图）整理为仓库内 `scripts/verify-*.ps1` 并纳入版本控制（当前 `scripts/` 被 `.gitignore` 忽略，必须调整 `.gitignore` 或放 `tools/`）；不得依赖本机绝对路径。
5. **验收**：干净容器 `git clone` 后按 README 一条命令可完成 `test + assembleRelease`；CI 绿灯；故意破坏一个测试/校验会红灯；unsigned/签名产物可追溯；源码包与仓库一致。

---

## 六、README 与 DEVELOPMENT 版本/实现描述不一致清单

### 6.1 `README.md`（当前 159 行，badge/当前版本段是 5.2.0，但正文大量 v4.x 内容）

| 行号 | 当前文字（摘要） | 实际实现（v5.2.0） | 建议 |
|---|---|---|---|
| L110 | `<summary>📦 查看全部 32 个 Hook 模块` | 实际 `FeatureRegistry` 33 个 Hook 模块 / 41 布尔配置（另有独立 debugLog 入口）；5.2.0 UI 显示 `33 Hook 模块` | 改为“33 个 Hook 模块 / 41 个配置项”，说明 33 含独立 debugLog；或由 registry 生成表格 |
| L81 | 自动更新：“校验包名必须 com.bt7274 且 versionCode 高于当前版本” | 当前确实只做这些，但未说明**没有** SHA-256/签名证书校验 | 在实现前补“尚待 P1 加入 digest/签名验证”，避免把包名/版本校验误读为完整验证；实现后更新为真实校验列表 |
| L82 | “只用 HTTPS 访问 GitHub” | API 常量是 HTTPS，但 `downloadApk` 未限制输入 URL/重定向 scheme/host；`HttpURLConnection` 自动跟随 | 改为实现事实；P1 落地后再写“只允许 HTTPS GitHub 域名并校验重定向” |
| L87 | “TIM 进程通过只读 ContentProvider 读取…修改后需强停 TIM 重启才生效” | Provider 实际有 `report`（写入诊断）/`resolve`/`bool`，不是只读；链接配置由 `ensureConfig` 1.5s 节流同步，修改后通常无需重启 TIM 即生效（规则面板编辑立即可读）；Provider 与 UI 同进程 | 分为“ConfigProvider 方法/来源校验/缓存策略 + 规则实时生效”准确描述；强调 `resolve` 为何由 App 进程执行 |
| L90 | fallback seed `#FF9CA8` 粉色系 | `ThemeManager.BRAND_SEED = #4B9B91`（品牌青绿），`UiTokens.FALLBACK_SEED=-11822191` 即 `#4B9B91` | 改为 `#4B9B91`；删除粉色描述 |
| L91 | “primary 渐变卡片 + 同心装饰环 + Hero…” | 现 `buildMaterialHero` 为纯 primary + 装饰环（README L106 自己写了去掉渐变）；Miuix 无渐变 | 与 L106/当前 `ThemeManager`/`MainActivity` 对齐 |
| L94 | “悬浮玻璃 Dock（半透明渐变 surface + 高光描边 + 大阴影）” | 5.2.0 `buildMiuixDock`：surface alpha .94 + outline .55、radius24、elevation3；Material `dock` 用 surface/surfaceLow 渐变 + 1dp stroke + elevation10，不是旧“玻璃”描述 | 更新为当前 Miuix/Material 两套 Dock 实际规格 |
| L98-101 | Miuix 用 `secondaryContainerVariant`、36sp 标题/等宽副标题；Material 渐变；fallback `#FF9CA8` | `UiPalette` 无 `secondaryContainerVariant` 字段（Miuix hero 由 `mix(secondaryContainer,surface,.30/.08)` 派生）；当前 Miuix hero 字号 34/30sp 级；fallback `#4B9B91`；两套风格都已 UI 2.0 五页 | 以 5.2.0 实际 token/代码为准更新描述，避免与 `OPTIMIZATION_AUDIT.md`/`UiTokens.kt` 冲突 |
| L150-151 | 展示 `docs/assets/screenshot-settings.png`，caption “Material 3 Expressive 风格设置面板” | 该文件现在是 5.1.2 时期 Miuix 浅色设置页截图（`docs/assets/opt-f-settings-light.png` 才是当前 5.2.0）；README 未引用当前 12 张 `opt-*.png`；当前默认 Miuix | 更新截图为当前 `opt-f-settings-light.png`/`opt-g-home-dark.png`，caption 改 Miuix 默认（Material 可另附），补首页/规则/诊断/详情截图或链接 `OPTIMIZATION_FINAL_REPORT.md` |
| L161, L172 | 最新版本 `v4.1.1`（versionCode 29）/ 安装 `BT7274-v4.1.1.apk` | 当前 `5.2.0` / `versionCode 38` / `dist/BT7274-v5.2.0.apk`（Gradle 构建的 unsigned 需签名脚本产出的 kyokosama APK） | 更新版本/文件名/签名/安装说明；说明从旧 debug 签名/`com.timunlock` 迁移规则；删除过时的 v4.1.1 文案 |
| L202 | “不会联网/收集数据：没有网络权限，不采集、不上报” | Manifest 声明 `INTERNET`（更新器访问 GitHub API/下载 APK）；无外部遥测上传，但本地跨进程 telemetry/诊断/配置变更存在本机 SharedPreferences；P0 审计发现 provider 外部可读/可注入 | 改为“仅更新检查/下载访问 GitHub；无第三方分析/SDK；运行遥测仅保存在本机私有存储；当前 ContentProvider 暴露面与 P1 修复计划见审计报告” |
| L211 | `./gradlew :app:assembleDebug` | 当前验证的是 `GRADLE_USER_HOME=work/gradle_clean ... gradle assembleRelease`；干净环境需先生成/提供 `app/libs/xposed-api-stub*.jar`（README 未提），`.gitignore` 排斥 jar；release 需用签名脚本，Gradle 默认无 signingConfig | 补前置生成 stub、JDK/SDK 版本、离线/缓存说明、`assembleRelease` + 签名命令；或直接链接 `docs/OPTIMIZATION_FINAL_REPORT.md` 构建章 |
| L104-107 | v4.1.1 修复描述“全部改用真正 Material 图标…去掉方块” | 5.1.2 才发现之前抓 SVG 透明边界框被误填充导致 **24 个图标显示方块**并在 5.1.2 修复；README 未记录 5.1.2/5.2.0 变更（只 badge 和 L31 当前段） | 追加 5.1.2（TeamUp、Coolapk provider resolve、返回键居中、图标边界框）与 5.2.0（优化版）摘要；或指向 `docs/RELEASE_5.1.2.md`、`OPTIMIZATION_FINAL_REPORT.md` |
| L85 | “设置面板新增链接跳转输入区” | 5.2.0 链接配置在「规则中心」页（应用规则/自定义规则/URL 测试器），设置页是外观/更新/备份/预设/关于；README 未描述规则中心/运行诊断/设置页新结构 | 更新功能清单：规则中心、诊断、设置、配置备份 schema=1、预设、群接龙等 |

### 6.2 `docs/DEVELOPMENT.md`（22KB，历史内容大幅过期）

| 行号 | 当前文字（摘要） | 实际实现 | 建议 |
|---|---|---|---|
| L98-118 | 仓库结构只列 `app/build.gradle.kts`、Manifest、assets、`res/values/arrays.xml`、`HookEntry/Config/L/hooks/ui`；`hooks/ # 六个独立子模块`；`ui/MainActivity.kt # 极简开关面板` | 实际有 `ConfigProvider.kt`、`Telemetry.kt`、`diagnostics/DiagnosticsStore.kt`、`rules/RuleEngine.kt`、`backup/BackupManager.kt`、`update/{GitHubUpdater,UpdateFileProvider}.kt`、`ui/data/FeatureRegistry.kt`、`ui/design/{UiTokens,ThemeManager}.kt`、`ui/MainActivity.kt`（5,106 行，五页 UI + 规则/诊断/设置/群接龙等）、`docs/ui2/`、`app/libs/xposed-api-stub-1.5.jar` 等；Hook 模块 30+ 个 Hook 类 | 重写仓库结构为 5.2.0 实际树；标注各模块职责；保留历史变更段但加“截至 v…” |
| L127-135 | `app/libs/*.jar` 不入库，必须从 `stub-src/` 现场生成；命令生成 `xposed-api-stub.jar` | 5.2.0 源码包物理包含 `app/libs/xposed-api-stub-1.5.jar`，但 `.gitignore` 仍忽略 `app/libs/*.jar`；若 Git 追踪则不会被提交；Gradle 的 `fileTree("libs"){ include("xposed-api-stub*.jar") }` 依赖该文件；Phase A 实测缺它 Gradle 失败 | 统一策略：将 stub jar 入库（改 `.gitignore`，记录 provenance/checksum）或继续生成但把 README/CI/`build.gradle` 都写成先决步骤；jar 文件名与生成脚本保持一致；不要把“工作区有、仓库无”矛盾留给人踩坑 |
| L137-145 | 路线 A `./gradlew :app:assembleDebug`；首次联网；未提签名/Release | 5.2.0 构建用 `assembleRelease`，产出 unsigned；发布签名用 `scripts/sign_bt7274.ps1`（kyokosama）；Gradle wrapper AGP 8.7.3/Kotlin2.0.21 正确；离线需隔离缓存/stub | 更新为当前真实构建命令（Debug/Release、生成 stub、离线缓存、签名脚本、`aapt2 dump badging`/`apksigner verify` 验证）；说明 Gradle release 无 signingConfig |
| L147-169 | 路线 B 使用 `BT7274\...` 根、`versionCode 10/versionName 1.9`、debug.keystore、`BT7274-v1.9.apk`；注释“本机以此构建出 v1.9” | 当前活动项目路径为 `work/ui2_stage2/bt7274-ui20`，版本 38/5.2.0；签名为 kyokosama release keystore（凭据在 `~/.android/kyokosama-bt7274.credentials.json`）；脚本在 `scripts/build_bt7274_any.ps1`/`sign_bt7274.ps1`；硬编码 C:\tools 仅本机路径 | 明确“历史路线/旧版本示例”，或替换为当前可复制的命令并标出机器相关变量；不要保留 debug keystore 为正式发布建议 |
| L176-180 | 发布物 `BT7274-v1.9.apk`、versionCode 10、debug keystore | 当前发布物 `BT7274-v5.2.0.apk`、versionCode 38、kyokosama 签名；Gradle 产物 unsigned | 更新发布产物/签名/验证命令；说明 `REQUEST_INSTALL_PACKAGES`/`INTERNET` 权限与更新校验现状 |
| L182-185 | 安装旧 `BT7274-v1.9.apk` | 当前 `BT7274-v5.2.0.apk` | 更新安装/升级/数据保留说明 |
| L197 | 日志示例 `BT7274 v1.9 load proc=…` | `HookEntry` 日志格式 `BT7274 v5.2.0 load proc=… id=…` | 更新示例与版本 |
| 全文 | 无 `ConfigProvider`/`Telemetry`/`DiagnosticsStore`/`RuleEngine`/`BackupManager`/`GitHubUpdater`/`UiTokens`/`ThemeManager` 说明；无测试/CI/安全审计段 | 这些已是当前核心模块；P0/P1 修改后需在文档记录 access policy/updater 验证/telemetry 语义 | 新增“跨进程 Provider 与安全边界”“遥测状态语义”“更新校验”“测试与 CI”章节；把“开发调试”与“发布合规”分开 |

### 6.3 其他文档（非本轮重点但同样过期）
- `docs/RELEASE_5.1.2.md`/`OPTIMIZATION_FINAL_REPORT.md` 是历史版本记录，保留作历史证据；`docs/RELEASE_5.1.2.md` 里“应用版本 5.1.2”与当前 5.2.0 不同属正常历史，不应被当成当前实现。
- `README.md` 图片 `screenshot-settings.png` 与 `opt-f-settings-light.png` 重复且说明不一致（见上）。
- `docs/ANALYSIS`/`TELEGRAM_GLASS_PLAN.md` 等为历史/设计文档，未纳入本轮版本一致性核对；若仍需维护，建议加 `Status: historical` 标注。

---

## 七、建议实施顺序（先审计确认，再逐步改动）

1. **Round 2 — P0 Provider 加固**（独立 PR/变更集）
   - 新增 `security/ProviderAccessPolicy.kt` + `security/TelemetryPayloadValidator.kt`；`ConfigProvider.call` 入口校验 UID/包/证书 + 方法白名单；删除/禁用 `bool`；`report` 严格校验/长度限制；`resolve` URL 限额；保持合法 TIM/自身路径兼容。
   - 测试：JVM 单测 + 真机 `adb shell content call` 拒绝 + 正常 LinkRouter/Telemetry 回归（必须重启 TIM 看 `bt7274_diag` 真实 heartbeat/applied/hook）。
   - 验收：外部 UID 全部拒绝；TIM 合法 3 路径正常；诊断无假数据；无 Hook/Config/备份/规则语义改动。
2. **Round 3 — P1 更新器完整性**
   - Release 资产 SHA-256 发布约定（digest/SHA256SUMS）→ `ReleaseInfo.apkSha256`；下载流式 hash + URL/重定向/大小约束；`validateDownloadedApk` 接入 SHA-256 + signer 证书（当前安装签名 + 固定 kyokosama 指纹）+ package/version/versionName/size；失败清理不安装。
   - 测试：JVM 单测（hash/签名/元数据/asset 选择/重定向）+ 夹具 APK 真机拒绝/成功矩阵；真实 v5.2.x 更新链路验收。
3. **Round 4 — P1 Telemetry 语义**
   - `runHook` MISS 聚合（MISS 时不报 INSTALLED）、显式空 hook 失败、`L.safeFor`/异步归因、SKIPPED 定义与生产者、心跳/快照 ts 单调、健康度仅当前版本/窗口或“最近一次上报”文案；保持 events/changes/heartbeat/applied key 兼容。
   - 测试：HookStatusPolicy JVM + 真机正常/关闭/缺目标/超时/多进程矩阵；先对照 5.2.0 基线数值。
4. **Round 5 — P2 工程基线/文档**
   - 决定 stub jar 追踪策略；`testImplementation` + 单测目录 + `lint`；CI workflow（生成 stub→test→lint→assembleRelease→签名(可选 secrets)→artifact）；把验证脚本放入版本控制；更新 README/DEVELOPMENT 版本/架构/构建/权限/网络声明与安全说明。
   - 验收：干净 CI 通过；README 命令可复现；截图与版本一致。

### 每轮通用验收门禁
- 禁止修改 Hook 条件/顺序/配置 key/default；若必须改跨层先说明影响与回归范围（Telemetry 语义修改涉及 `L.safe`/runHook/Hook 返回信号时逐文件评审）。
- 必须真实构建（`gradle clean assembleRelease` + 签名验证），不以编译通过代替真机功能验证；记录 UID/版本/签名/实际输出。
- P0 后执行：正常 TIM 遥测/链接跳转/规则测试器；P1 更新器后执行：成功/失败/篡改矩阵；P1 Telemetry 后执行：状态转移矩阵。
- 文档变更与代码同轮提交；无 Git 环境时以 `dist/BT7274-UI2-v5.2.0.zip` 为 diff 基线并保留 `docs/ENGINEERING_AUDIT_ROUND1.md` 证据。

---

## 八、本轮证据与未改动声明

- 只读命令/证据：`ConfigProvider.kt`、`AndroidManifest.xml`、`Config.kt`、`LinkRouter.kt`、`Telemetry.kt`、`L.kt`、`HookEntry.kt`、`DiagnosticsStore.kt`、`GitHubUpdater.kt`、`UpdateFileProvider.kt`、`MainActivity.kt` 相关段落、`app/build.gradle.kts`/`settings.gradle.kts`/`.gitignore`；真机 `adb shell content call` 两次；无源码修改。
- 现有 5.2.0 真机基线（同日早前 Phase G）：TIM 重启后 `moduleVersion=5.2.0`、`appliedSnapshot 41/38`、心跳 `com.tencent.tim:video`、300 events（INSTALLED 204/init 94/config 2）；本轮审计不重跑完整构建/回归，但未改生产源码。
- 待项目负责人确认：是否按 P0 → P1（更新器）→ P1（Telemetry）→ P2 的顺序开始 Round 2；以及更新器缺摘要时“拒绝自动更新（保留手动 Releases 入口）”与证书 pin 策略是否接受。
