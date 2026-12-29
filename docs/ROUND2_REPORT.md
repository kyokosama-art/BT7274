# Round 2 交付报告 — ConfigProvider 安全加固（BT7274 5.2.0 / versionCode 38）

状态：**实现、JVM 单测、Gradle 构建、真机验证完成**；未进入 Round 3，等待负责人验收。
基线：`main` commit `797511d`（v5.2.0 + Round 1 审计报告）。变更分支：`round2/config-provider-security`。未修改 Hook/Config key/默认值/备份结构/RuleEngine/UI/更新器/诊断存储格式。

## 1. 最终设计（A）

见 `docs/ROUND2_DESIGN.md`。要点：

- `ProviderAccessPolicy`（纯 Kotlin）：
  - `callingUid == ownUid` → `SELF`；
  - 其它调用方必须同时满足 `callingUid == timPackageUid`、`getPackagesForUid(callingUid)` 包含 `com.tencent.tim`、TIM APK 签名证书集合恰好一个且 SHA-256 == `aa06629a932c0554aac4eb180cbc1c6c68dfa33cf8475936cf3a2beab11a5f36`；任一不满足拒绝（fail closed）。
  - TIM 证书来源：API 28+ `GET_SIGNING_CERTIFICATES → signingInfo.apkContentsSigners`；API 26–27 `GET_SIGNATURES`；实际设备 TIM UID 10416 / BT UID 10417，安装版 base.apk 与官方 TIM 4.1.0.4050 APK 证书指纹一致（CN=shiangzhang, OU=tencent, O=tim；v2 单签名）。
  - 方法白名单：`SELF`/`TIM` 仅 `link` / `resolve` / `report`；`bool` 分支已删除（返回 `method_removed` 拒绝），未知方法 `method_not_allowed`；身份不通过直接 `SecurityException`。
- `TelemetryPayloadValidator`（纯 Kotlin + org.json）：
  - payload ≤ 32 KiB（字符与 UTF-8 字节双检查）、`kind` 仅 5 种、严格字段白名单/类型/长度、进程名必须 `com.tencent.tim` 或 `com.tencent.tim:<suffix>`、`moduleVersion` 语义化版本、`moduleId` 必须属于 FeatureRegistry 的 33 个真实模块 id；
  - `applied.toggles` 必须键集合**恰好等于** 41 个已知开关且值全是 boolean；`hook.status` 仅 INSTALLED/MISS/ERROR/SKIPPED；`config.hookTag` 仅已知配置键（41 toggles + 3 link keys）；
  - 时间策略：所有 kind 拒绝 > now+5min 的未来时间；**历史事件 `hook/init/config` 不设 10 分钟下限（迟到旧事件允许）**；状态快照 `heartbeat/applied` 单独要求 `ts >= now-10min`（`stale_state_snapshot` 拒绝），防止旧快照被当成当前状态；
  - 产出规范化 JSON，Provider 只写入规范化结果；非法数据不调用 `DiagnosticsStore.record`。
- `ReportRateLimiter`（纯 Kotlin）：按 `callingUid` 60s 滑动窗口；一般请求 600/窗口（正常 TIM 启动 ~200 条），状态快照 120/窗口；非法 payload 也占一般配额，防 CPU/存储滥用；一般限额超限返回 `retry/rate_limited`，状态限额返回 `retry/rate_limited_state`。
- `ResolveUrlValidator`（纯 Kotlin）：非空、≤4096、禁止控制字符/原始空白/反斜杠、仅 http/https、authority/host 非空、端口校验；非法返回 `mode=none,error=<reason>`，不解析、不误跳。
- `ReportProtocol`（纯 Kotlin）：`status=accepted|rejected|retry` 优先；兼容旧 Provider 无 status 时 `ok=true→ACCEPTED`、`ok=false→REJECTED`、缺失→`RETRYABLE`；绝不把缺失/未知结果当成功。

## 2. 逐文件修改说明

| 文件 | 类型 | 修改 |
|---|---|---|
| `app/src/main/java/com/bt7274/ConfigProvider.kt` | 修改 | 入口加 `Binder.getCallingUid()` 身份快照 + `ProviderAccessPolicy`；`link`/`resolve`/`report` 分派白名单；删除 `bool` 与旧无校验 `report`；`handleResolve` 接入 `ResolveUrlValidator`；`handleReport` 接入限频 + validator，返回 accepted/rejected/retry Bundle；签名证书读取（API28+ / 旧 API）；fail-closed；保留原 `link`/`resolve` 成功返回字段与 `RuleEngine`/`PackageManager` 解析逻辑 |
| `app/src/main/java/com/bt7274/Telemetry.kt` | 修改（仅投递） | `flush()` 用 `deliver()` 调 `ReportProtocol.classify`：ACCEPTED 继续、REJECTED 丢弃不重排（不误判成功、避免 poison pill）、RETRYABLE 放回队列并 break；`SecurityException→REJECTED`、其它异常/null→RETRYABLE；未改事件/心跳/快照格式、队列上限、周期、Hook 调用 |
| `app/src/main/java/com/bt7274/security/ProviderAccessPolicy.kt` | 新增 | UID/包/签名证书/方法纯策略；`sha256Hex` 纯 JVM 实现 |
| `app/src/main/java/com/bt7274/security/TelemetryPayloadValidator.kt` | 新增 | 上述 Payload 校验器 |
| `app/src/main/java/com/bt7274/security/ReportRateLimiter.kt` | 新增 | 按 UID 双窗口限频 |
| `app/src/main/java/com/bt7274/security/ResolveUrlValidator.kt` | 新增 | resolve URL 约束 |
| `app/src/main/java/com/bt7274/security/ReportProtocol.kt` | 新增 | 三态分类与协议 key 常量 |
| `app/src/test/java/com/bt7274/security/ProviderAccessPolicyTest.kt` | 新增 | 12 用例：自身 UID、TIM 正常、bool/未知、签名大小写、UID/包缺一、错 UID、错/多/空签名、shell、普通 App、非法 UID、SHA-256 向量 |
| `app/src/test/java/com/bt7274/security/TelemetryPayloadValidatorTest.kt` | 新增 | 10 用例：五 kind 合法、TIM 多进程/版本后缀、全部 Hook 状态/已知模块/配置键、空/非法/超长/Unicode 字节、未知 kind/字段、历史事件 8 天前接受、状态快照 10 分钟边界、未来 5 分钟边界、各字段类型/范围/未知 key/缺 key/非 boolean/非对象 toggles |
| `app/src/test/java/com/bt7274/security/ResolveUrlValidatorTest.kt` | 新增 | 4 用例：http/https/端口/用户信息/IPv6、空/空白/控制字符、4096 边界、非 http(s)/畸形 authority/反斜杠 |
| `app/src/test/java/com/bt7274/security/ReportRateLimiterTest.kt` | 新增 | 3 用例：一般窗口滑动、UID 隔离、状态快照独立配额 |
| `app/src/test/java/com/bt7274/security/ReportProtocolTest.kt` | 新增 | 2 用例：显式 status 优先、旧 ok fallback/未知结果不判成功 |
| `app/build.gradle.kts` | 修改（仅测试依赖） | 增加 `testImplementation("junit:junit:4.13.2")`、`testImplementation("org.json:json:20231013")`；未改版本/依赖/签名/Hook |
| `tools/round2-probe/**` | 新增测试夹具 | instrumentation `SelfCallInstrumentation`（以 target app UID 调用 Provider）+ `ProbeActivity`（独立普通 App UID 攻击探针）；仅测试用，未打包进正式 APK |
| `docs/ROUND2_DESIGN.md` / `docs/ROUND2_REPORT.md` | 新增文档 | 设计/交付报告 |

**未修改**：`Config.kt`、`HookEntry.kt`、全部 `hooks/*.kt`、`FeatureRegistry.kt`、`RuleEngine.kt`、`BackupManager.kt`、`DiagnosticsStore.kt`、`GitHubUpdater.kt`、`MainActivity.kt`、`AndroidManifest.xml`、`res/*`、`Changelog.kt`、版本号（仍 5.2.0/38）。`Telemetry.kt` 仅 flush 投递与 imports 变化。

## 3. 单元测试结果

命令：
```
GRADLE_USER_HOME=work/gradle_clean JAVA_HOME=C:\tools\jdk\jdk-17.0.21.1+2 ANDROID_HOME=C:\tools\android-sdk \
gradle.bat -p work/ui2_stage2/bt7274-ui20 --offline --no-daemon --console=plain clean :app:testReleaseUnitTest :app:assembleRelease
```
结果：**BUILD SUCCESSFUL in 43s**（51 actionable tasks: 49 executed, 2 up-to-date）。

- `com.bt7274.security.ProviderAccessPolicyTest` — 12 tests, 0 failures
- `com.bt7274.security.TelemetryPayloadValidatorTest` — 10 tests, 0 failures
- `com.bt7274.security.ResolveUrlValidatorTest` — 4 tests, 0 failures
- `com.bt7274.security.ReportRateLimiterTest` — 3 tests, 0 failures
- `com.bt7274.security.ReportProtocolTest` — 2 tests, 0 failures
- **TOTAL: 31 tests, 0 failures, 0 errors, 0 skipped**（日志 `work/round2/build_test.log`，XML 在 `app/build/test-results/testReleaseUnitTest/`）

## 4. 构建结果

- Gradle clean + test + assembleRelease：BUILD SUCCESSFUL；唯一新警告为 API26–27 兼容分支 `PackageInfo.signatures` 的 deprecation（保留是为覆盖 Android 8–11）。
- 签名：`scripts/sign_bt7274.ps1` → `work/round2/bt7274-5.2.0-round2.apk`（kyokosama，`9ac4b32d…43899498`）。
- 真机 `adb install -r` Success；`versionCode=38 versionName=5.2.0`；`dumpsys package` 正常；未修改 Manifest（仍 `ConfigProvider exported=true` + `UpdateFileProvider exported=false`）。

## 5. 真机验证结果（Xiaomi K90 系列 / Android 17 / TIM 4.1.0 4050）

### 5.1 正常路径（合法 UID）

| 验收项 | 证据 | 结果 |
|---|---|---|
| 正常 TIM 主进程调用 | 新 APK 安装后强停并重启 TIM（先启动 BT App 进程以确保 Provider 可用）：新 `events_json` 最近事件 44 条中 `com.tencent.tim` 35 条（hook INSTALLED 38/init 6 汇总）、`applied` 报告 proc `com.tencent.tim:MSF` version 5.2.0 toggles 41/on 38、心跳 `proc=com.tencent.tim pid=21184 version=5.2.0` | **通过** |
| TIM :MSF 共享 UID 调用 | 上述重启后 `recent` 统计 `com.tencent.tim:MSF` 9 条（init/hook）并成功写入 `applied_json`（proc `com.tencent.tim:MSF`）；后续周期心跳 `heartbeat ts=1798348358178 proc=com.tencent.tim:MSF pid=20447` 更新 | **通过** |
| 正常 Telemetry 上报 | 重启 TIM 后 300 条事件环从旧进程基线滚动为新进程真实数据（INSTALLED 245 / init 51 / config 4），无任何 `SecurityException`、无 rejected/丢失；`changes_json` 仍 9 条 | **通过** |
| 正常链接跳转 | self-UID instrumentation 调用 Provider `resolve("https://www.coolapk.com/feed/1")` → `mode=deep; pkg=com.coolapk.market`；`link` → `coolapk.com=com.coolapk.market / linkPkgBili / linkPkgXhs` 原值返回；`LinkRouter.kt` 未修改，仍按同一 Provider 返回构造显式 Intent | Provider resolve/link **通过**；真机 TIM 聊天实际点击未重发消息复测（不向用户群发送测试链接），`LinkRouter` 源码无改动，后续可人工点现有链接补验 |

### 5.2 拒绝路径

| 验收项 | 命令/证据 | 结果 |
|---|---|---|
| BT7274 自身 UID（10417）调用 | `am instrument -w com.bt7274.selftest/com.bt7274.selftest.SelfCallInstrumentation`（target=com.bt7274，同签名）；输出见下 | **通过** |
| shell UID 调用拒绝 | `adb shell content call --uri content://com.bt7274.config --method link/bool/resolve` → `java.lang.SecurityException: BT7274 ConfigProvider: caller rejected (caller_not_tim_or_self)`（保存 `work/round2/shell_rejection.txt`） | **通过** |
| 其他普通 App UID 调用拒绝 | `ProbeActivity` 以独立包 `com.bt7274.selftest` UID **10211**（已声明 `<queries><provider .../></queries>` 确保能到达 Provider）调用 link/bool/resolve/report，四项均 `SecurityException: BT7274 ConfigProvider: caller rejected (caller_not_tim_or_self)`（`work/round2/third_party_probe.txt`） | **通过** |
| 非法 Payload 拒绝 | self-UID `report("{not-json")` → `status=rejected; ok=false; reason=invalid_json`；未知方法 → `method_not_allowed`；`bool` → `method_removed, hasKey=false` | **通过** |
| 超大 Payload 拒绝 | self-UID `report` 以 40,000 字节 message 构造合法 hook JSON → `status=rejected; ok=false; reason=payload_too_large` | **通过** |
| 伪造心跳/Hook 无法进入诊断 | shell UID 发送伪 heartbeat（`proc=com.tencent.tim:evil,pid=99999`）与伪 hook（message `FORGED BY SHELL`）均 `SecurityException`；调用前后 `bt7274_diag.xml` 完全一致（89556 → 89556 字节）；普通 App UID 10211 的伪 heartbeat 同被拒；最终诊断无 `FORGED`/`evil`/`99999` | **通过** |
| 伪造心跳/Hook 从其他 App UID 拒绝 | 同上 ProbeActivity `report=SecurityException`；保存文件 `third_party_probe.txt` | **通过** |
| 正常 prefs 未受影响 | 测试前后 `bt7274.xml` 完全一致（2695 字节；`normal prefs identical: True`），`linkOpenRules=coolapk.com=com.coolapk.market` 等保留 | **通过** |

**自身 UID instrumentation 原始输出**（`work/round2/self_uid_instrument.txt`）：
```
INSTRUMENTATION_RESULT: report=uid=10417;pkg=com.bt7274
link.rules=coolapk.com=com.coolapk.market
resolve.valid=deep;pkg=com.coolapk.market
resolve.invalid=none;error=unsupported_scheme
bool=status=rejected;ok=false;reason=method_removed;hasKey=false
report.invalidJson=status=rejected;ok=false;reason=invalid_json
report.oversize=status=rejected;ok=false;reason=payload_too_large
unknownMethod=status=rejected;ok=false;reason=method_not_allowed
```
**普通 App UID 10211 探针输出**（`work/round2/third_party_probe.txt`）：
```
I/BT7274Round2Probe: uid=10211;pkg=com.bt7274.selftest
I/BT7274Round2Probe: link=SecurityException:BT7274 ConfigProvider: caller rejected (caller_not_tim_or_self)
I/BT7274Round2Probe: bool=SecurityException:BT7274 ConfigProvider: caller rejected (caller_not_tim_or_self)
I/BT7274Round2Probe: resolve=SecurityException:BT7274 ConfigProvider: caller rejected (caller_not_tim_or_self)
I/BT7274Round2Probe: report=SecurityException:BT7274 ConfigProvider: caller rejected (caller_not_tim_or_self)
```
> 说明：ProbeActivity 最终已 `adb uninstall com.bt7274.selftest`；探针源码在 `tools/round2-probe/`，未进入正式 APK。探针需先启动 BT App 确保 Provider 进程在运行（否则系统返回 `Unknown authority` 而非到达 Provider，这是 Android 对已停进程的调度行为，不是放行）。

### 5.3 Telemetry.flush 三态设备验证

- **ACCEPTED**：TIM 重启后（BT App 进程运行）新事件/心跳/applied 正常写入，见 5.1。
- **RETRYABLE**：强制停 BT App → 强停/重启 TIM（Provider 不可用）→ `diag` 保持旧心跳 `ts=1798348358178, proc=MSF, pid=20447`（无新状态）；启动 BT App 后等待下一周期心跳（~60s）→ `diag` 更新为 `heartbeat ts=1798348583237 proc=com.tencent.tim pid=26471`、`applied ts=1798348523140 proc=com.tencent.tim`，事件环滚动为新 TIM 进程数据（`retry_unavailable.xml` → `retry_recovered.xml`）。失败 payload 被保留并在恢复后投递。
- **REJECTED**：self-UID instrumentation 收到 `status=rejected`；`Telemetry.flush` 的 `deliver()` 按 `ReportProtocol.classify` 分类，`SecurityException→REJECTED`、其它异常/null→RETRYABLE；纯 JVM `ReportProtocolTest` 覆盖 accepted/rejected/retry/legacy/未知结果，不把拒绝判成功。

### 5.4 修改前后诊断数据对比

| 指标 | 修改前（`before_diag.xml`） | 修改后（`after_tim_round2_diag.xml`，TIM 重启后） | 修改后最终（`after_all_diag.xml`，含周期心跳/恢复测试） |
|---|---|---|---|
| heartbeat | ts=1798345007869 · proc=com.tencent.tim · pid=3067 · module 5.2.0 | ts=1798348238055 · proc=com.tencent.tim · pid=21184 · module 5.2.0 | ts=1798348583237 · proc=com.tencent.tim · pid=26471 · module 5.2.0 |
| appliedSnapshot | ts=1798345007805 · proc=MSF · module 5.2.0 · 41 toggles / 38 on | ts=1798348238063 · proc=MSF · module 5.2.0 · 41 / 38 | ts=1798348523140 · proc=main · module 5.2.0 · 41 / 38 |
| events | 300 · hook 217 / init 79 / config 4 | 300 · hook 245 / init 51 / config 4；最近 44 条：main 35 + MSF 9 | 300 · hook 256 / init 41 / config 3；main 233 + MSF 64 + ui 3 |
| changes_json | 9 | 9 | 9 |
| 伪造标记 `FORGED`/`evil`/`99999` | False | False | False |
| 普通 prefs | 2695 B | — | 2695 B（与 before 完全一致） |

> events 计数变化来自 300 条环形缓冲在新进程真实上报后滚动及旧 config 事件被挤出；`changes_json` 9 条独立历史保留。修改前基线是旧 TIM 进程长跑后的状态，修改后均为新 Telemetry 进程上报。

## 6. 回滚方案

- 本地 Git：`git checkout main`（基线 `797511d`）或 `git revert <round2-commit>`；本轮无 prefs schema/配置 key/默认值/备份结构变更，回退 APK 即可完全恢复旧行为。
- 只回退单项：
  - Provider/Validator：恢复 `ConfigProvider.kt` + 删除 `app/src/main/java/com/bt7274/security/`；`Telemetry.kt` 恢复 `flush()` 旧逻辑；删除 `app/src/test`；删除测试依赖；删除 `tools/round2-probe`。
  - 真机安装：`adb install -r -d dist/BT7274-v5.2.0.apk`（旧正式 APK，kyokosama 签名）并强停重启 TIM；旧 Provider 恢复旧行为（无身份校验），诊断 prefs 无需迁移。
- 不涉及数据库迁移/数据清理，回滚不丢配置。

## 7. 已知边界/待确认

- 固定 TIM 签名指纹：若腾讯未来更换 TIM 签名证书需同步更新 `ProviderAccessPolicy.TIM_SIGNER_SHA256`；当前设备 TIM 4.1.0(4050) 与官方 APK 均匹配。API 26–27 使用 `GET_SIGNATURES` 为静态代码路径，真机为 Android 17 未实机覆盖旧系统。
- 实际在 TIM 群聊点击链接未重发测试消息（避免向用户群发链接）；Provider `resolve` 已真机返回 `deep / com.coolapk.market`，`LinkRouter.kt` 未改，TIM UID 认证已由真实 Telemetry `link`/`report` 路径验证（`resolve` 与其共用同一 `ProviderAccessPolicy`）。建议验收时人工点一次现有酷安链接确认最终跳转。
- Provenance：本地 `main` 基线 commit `797511d`，变更分支 `round2/config-provider-security`；未 push 远端。
- 构建/测试日志与诊断 before/after XML、instrumentation 输出保存在 `work/round2/`（非源码提交内容，供验收复现）。
