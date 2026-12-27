# Round 2 最终修正验证（P1 ReportProtocol / P1 时钟跳变 / P2 IPv6 authority）

状态：**Round 2 最终修正 + 第二轮审查两项修正 + ASCII 严格数字判断完成，已暂停，未进入 Round 3**。
基线：`main` `797511d` → Round 2 首版 `e221a68` → 第一轮最终修正 `2edf53c` → 验证文档 `a785991` → 第二轮审查修正 `8fbbc9a` → 验证文档 `d6fe372` → **ASCII 严格数字判断（最终代码提交）`b189e9b`**（分支 `round2/config-provider-security`）。本文件为最新验证记录（文档更新提交后最终 HEAD 以 `git log -1` 为准）。
约束遵守：未修改 Hook 条件/注册顺序、Config key/默认值、备份格式、RuleEngine、UI、TIM APK；未改现有 Provider 合法调用路径；**未生成新版本 APK**（`work/round2/bt7274-5.2.0-round2.apk` 仍是 13:17 的首版构建）；未推送远端；未进入 Round 3。
第二轮审查修正严格限定两处：`Telemetry.kt` 的 Bundle `status` 类型/存在性处理（配套纯函数 `ReportProtocol.classifyBundleFields`）与 `ResolveUrlValidator.kt` 的真正 IPv6 字面量语法验证；未改 Provider 身份认证、Payload 字段协议、时间跳变策略、限频阈值、Hook/Config/RuleEngine/UI/TIM APK。

## 1. P1 修正：ReportProtocol 分类

**修改文件**：`app/src/main/java/com/bt7274/security/ReportProtocol.kt`

最终规则：

1. `status == null` 时才允许旧 Provider `ok` 兼容：`ok=true→ACCEPTED`，`ok=false→REJECTED`，`ok==null→RETRYABLE`。
2. `status == "accepted"→ACCEPTED`，`"rejected"→REJECTED`，`"retry"→RETRYABLE`（大小写/空格严格匹配）。
3. 任何非 null 的未知 status（含 `something_new`、`""`、`"ACCEPTED"`、`"accepted "`、`unknown_status` 等）**一律 RETRYABLE**，无论 `ok=true/false/null`。
4. 新增 `rejectionOutcome(retryable: Boolean)`：`retryable=true→RETRYABLE`，否则 `REJECTED`；Provider 校验失败的返回值统一走它。

测试证据（`ReportProtocolTest` 5 用例全过）：
- `explicitStatusWins` / `legacyOkFallbackNeverTreatsMissingAsAccepted`（保留）
- `unknownNonNullStatusWithTrueIsRetryableNeverAccepted`：`something_new+true`、`""+true`、`"ACCEPTED"+true`、`"accepted "+true` 全部 `RETRYABLE`
- `unknownNonNullStatusWithFalseIsRetryableNotRejected`：`unknown_status+false` 等全部 `RETRYABLE`
- `validationRejectionOnlyRetryableForTimeWindowFailures`：`rejectionOutcome(true)=RETRYABLE`、`rejectionOutcome(false)=REJECTED`

### 1.1 P1 第二轮审查修正：Telemetry Bundle status 类型/存在性

**修改文件**：`app/src/main/java/com/bt7274/Telemetry.kt`、`app/src/main/java/com/bt7274/security/ReportProtocol.kt`、`app/src/test/java/com/bt7274/security/ReportProtocolTest.kt`

问题：旧 `deliver()` 用 `getString("status")`，当 Bundle 里 status 是错误类型（Int/Boolean/Parcelable 等）或读取异常时会得到 null，随后进入 `ok` 兼容分支，`status=错误类型 + ok=true` 被误判为 ACCEPTED。

最终实现：
- `ReportProtocol.classifyBundleFields(statusPresent, statusValue, statusTypeOk, ok)`（纯 Kotlin，可 JVM 测试）：
  - `statusPresent == false`（Bundle **根本不包含** status key）才走旧 Provider `ok` 兼容：`ok=true→ACCEPTED`、`ok=false→REJECTED`、`ok=null→RETRYABLE`；
  - `statusPresent == true` 且 `statusTypeOk == false`（错误类型）→ **RETRYABLE**，无视 `ok=true/false`；
  - `statusPresent == true` 且 `statusValue == null`（存在但 null）→ **RETRYABLE**，无视 `ok`；
  - status 存在且为非 null 字符串：`accepted/rejected/retry` 行为不变；未知非空值（含 `""`）→ `RETRYABLE`。
- `Telemetry.deliver()`：用 `Bundle.containsKey("status")` + `Bundle.get("status")` 读取原始类型；`statusTypeOk = rawStatus is String`，`statusValue = rawStatus as? String`；`ok` 同样用 `get("ok") as? Boolean`（类型错误按 null，不误判成功）；随后调用 `classifyBundleFields`。`@Suppress("DEPRECATION")` 仅用于读取 `Bundle.get`，不改变行为。
- 正常 `accepted/rejected/retry` 行为与旧 Provider 兼容路径不变。

新增 JVM 测试（`ReportProtocolTest` 由 5 增至 8 用例，全部通过）：
- `bundleStatusKeyPresentWithWrongTypeIsRetryableEvenWhenOkTrue`：错误类型 + `ok=true/false/null` 全部 RETRYABLE；
- `bundleStatusKeyPresentWithNullValueIsRetryableEvenWhenOkTrue`：status 存在但 null + `ok=true/false` 全部 RETRYABLE；
- `bundleStatusAbsentOnlyThenLegacyOkFallbackAndExplicitStatusesUnchanged`：缺失 key 才走 ok 兼容；accepted/rejected/retry 即使与 ok 冲突仍按 status；未知非空 status/empty string 继续 RETRYABLE。

## 2. P1 修正：系统时间跳变

### 2.1 风险确认（修改前）

- **时钟向后调整**：排队事件的 Unix `ts` 在事件创建时写入（`System.currentTimeMillis()`）；Provider 在投递时用新的 wall clock。`ts > now + 5min` 被 `future_timestamp` 拒绝，旧 `Telemetry.flush` 对 `rejected` 丢弃 → 事件永久丢失。
- **时钟向前调整**：排队中的 `heartbeat/applied` 的 `ts` 早于新 wall clock，`ts < now - 10min` 被 `stale_state_snapshot` 拒绝 → 若 rejected 即丢弃则永久丢失；同时旧状态也不应被接受为“当前状态”。
- **时钟回拨与限频**：`ReportRateLimiter` 旧实现接收 `System.currentTimeMillis()`；回拨后 `cutoff = now - window` 变小，队首旧时间戳 `> cutoff` 无法清理，窗口内请求数一直 ≥ 上限 → 正常请求持续被限流。

### 2.2 最终处理策略（不取消限制）

| 场景 | 时间限制（仍生效） | 失败分类 | Provider 返回 | Telemetry.flush 行为 |
|---|---|---|---|---|
| 正常结构错误/非法键/超大/未知 kind | 校验失败 | `retryable=false` | `ok=false,status=rejected,reason=…` | 丢弃，不重排（poison pill 不阻塞队列） |
| 时钟回拨导致排队历史事件 `ts > now+5min` | 拒收（`future_timestamp`） | **`retryable=true`** | `ok=false,status=retry,reason=future_timestamp` | **RETRYABLE：放回队列，下一次心跳/flush 重试**；时钟恢复后同一条原始 payload（ts 不变）即可接受 |
| 时钟回拨导致排队 heartbeat/applied 未来时间 | 拒收（`future_timestamp`） | `retryable=true` | `status=retry` | 重试；时钟恢复后接受 |
| 时钟前跳导致排队 heartbeat/applied 过旧 | 仍拒收为当前状态（`stale_state_snapshot`；不取消 10 分钟新鲜度） | `retryable=true` | `status=retry` | 重试而非永久丢弃；跳后新产生的 fresh heartbeat/applied 使用新 wall ts 正常接受；若时钟校准回正常，旧 payload 也可接受 |
| 历史事件 `hook/init/config` 迟到（即使时钟前跳 30 分钟/8 天前） | 无 10 分钟下限（原本即允许） | 接受 | recorded | 正常投递，保留历史真实性 |
| 限频 | 一般 600/60s、状态 120/60s（不变） | 超限可重试 | `status=retry,reason=rate_limited(_state)` | 重试；**窗口时基已改单调时钟** |

**时基分离（关键）**：
- Payload `ts` 仍是 Unix wall-clock 毫秒，写入 `DiagnosticsStore` 的 `ts`、心跳/事件时间与 `applied_json` 时间戳保持原协议，未改用 `elapsedRealtime`，未改写已排队 payload 的 `ts`。
- `ConfigProvider.handleReport()`：`nowWall = System.currentTimeMillis()` 仅传 `TelemetryPayloadValidator`；`nowElapsed = SystemClock.elapsedRealtime()` 仅传 `ReportRateLimiter`，两者不得混用。
- `ReportRateLimiter` 文档/参数改为 `nowElapsedMillis`（调用方必须传单调时钟）；窗口切割 `cutoff = nowElapsed - windowMs`，旧条目按单调时间正常清理，系统 wall clock 回拨不影响。
- `TelemetryPayloadValidator.Result` 新增 `retryable: Boolean=false`；仅 `future_timestamp` 与 `stale_state_snapshot` 设为 `true`；`invalid_ts`（类型/非正数）、结构/字段/键错误仍为 false。
- `ConfigProvider` 校验失败时用 `ReportProtocol.rejectionOutcome(validated.retryable)`：`RETRYABLE→retryBundle(reason)`，`REJECTED→rejectedBundle(reason)`；`Telemetry.deliver()` 的 `status=retry` 已分类 `RETRYABLE`，`flush` 对 RETRYABLE 保留尾部重排队并 break（不误判成功、不永久丢弃）。
- 边界：如果系统时间永久保持向前跳且旧状态始终过期，旧状态不会被接收为当前状态（这是正确的新鲜度语义），但会重试/被队列上限自然淘汰；跳后的新鲜状态继续正常接受；历史事件不受影响。

### 2.3 时钟跳变测试（`ClockJumpHandlingTest`，5 用例全过）

1. `backwardWallClockRollbackFutureTimestampIsRetryableThenAcceptedAfterClockRestored`
   - 事件 `ts=T`，模拟 wall now=`T-30min`：queued hook 与 heartbeat 都 `accepted=false, reason=future_timestamp, retryable=true`，`ReportProtocol.rejectionOutcome(true)=RETRYABLE`；
   - 时钟恢复到 `now=T+1s`：同一条原始 payload（`ts` 未改）校验通过；规范化 JSON 的 `ts` 仍为原始 `T`。
2. `forwardWallClockJumpStaleHeartbeatAppliedAreRetryableAndFreshStateStillAccepted`
   - 排队 heartbeat/applied `ts=T`，模拟 wall now=`T+30min`：`accepted=false, reason=stale_state_snapshot, retryable=true` → Provider 映射 RETRYABLE；
   - 时钟校准回 `T+1s`：原 payload 可接受且 `ts=T`；
   - 跳后新 heartbeat/applied `ts=T+30min` 在 `now=T+30min+5s` 正常接受（新鲜状态不受影响）。
3. `forwardJumpDoesNotRejectLateHistoricalEvents`
   - 30 分钟前入队的 hook `ts=T` 在 `now=T+30min` 仍 `accepted=true`，`ts=T` 保留（历史事件无 10 分钟下限）。
4. `freshnessAndFutureLimitsRemainEnforcedAtBoundary`
   - `now=T+10min` 接受 heartbeat；`T+10min+1ms` → `stale_state_snapshot, retryable=true`；
   - `now=T-5min` 接受；`T-5min-1ms` → `future_timestamp, retryable=true`；
   - 结构错误（`hook.status=BOGUS`）`retryable=false` → `REJECTED`（限制未被取消）。
5. `rateLimiterUsesMonotonicClockAndIsNotWedgedByWallClockRollback`
   - 用单调基准 `monoBase` 消耗 2 次一般额度后第 3 次被限；
   - 将模拟 wall clock 回拨 1 小时（limiter 不接收 wall clock）：单调窗口内仍限流；单调时间到达 `monoBase+61s` 后旧条目被清理、请求恢复通过；
   - 状态快照独立配额同理：`monoBase+61s` 用掉 1 次后 `+62s` 被限，单调 `+121s`（wall clock 再前跳 2h）后恢复通过。

> 设备真机 Round2 验收（Provider 合法/拒绝/伪造/恢复投递/前后诊断）已在 `ROUND2_REPORT.md` 记录；本轮按约束**未生成新 APK、未重新安装设备**，以上时钟跳变修正由 JVM 测试覆盖（含 Provider 依赖的 retryable→retry 分类纯函数与 rate limiter 单调输入策略）。

## 3. P2 修正：ResolveUrlValidator IPv6 authority（含第二轮真正语法验证）

**修改文件**：`app/src/main/java/com/bt7274/security/ResolveUrlValidator.kt`

第二轮审查指出旧实现只有字符白名单，无法验证 IPv6 字面量结构。最终版本新增纯 Kotlin `isValidIpv6Literal(address)`（纯字符串解析，**不调用 `InetAddress`/不做任何 DNS 查询**），由 `hostPort` 方括号内层调用：

- **authority 括号/端口层**（保留并强化）：
  - `hostPort` 以 `[` 开头必须找到 `]`（否则 `invalid_bracket`），`[]`/位置 1 的 `]` 拒绝 `invalid_host`；
  - `]` 右侧 **只允许空字符串或 `:` + 合法端口**；`validPort()` 要求非空、1–5 位数字、值 1..65535；`:0`、`:65536`、`:abc`、`:80x`、`:80:90`、`:` 空端口、`[::1]x`、`[::1]garbage`、`[::1]]`、`[::1][:80]`、`[[::1]]`、`[::1] :80` 全部拒绝；
  - 非方括号形式出现任何 `[`/`]` 一律 `invalid_bracket`（`::1]`、`example.com]`、`example[::1]`、未闭合 `[::1`）。
- **IPv6 字面量语法层**（`isValidIpv6Literal`）：
  - 仅允许 ASCII 十六进制字符/冒号/IPv4 点号；**数字判断统一使用 `isAsciiDigit()`（仅 `'0'..'9'`），不使用会接受 Unicode Nd 的 `Char.isDigit()`**；非 IPv6 字符（`g`、`z`、`%` zone、空格、空串、阿拉伯-印度数字/扩展阿拉伯-印度数字/天城文数字/全角数字等）直接拒绝；IPv4 段与端口校验同样使用 ASCII 严格判断；
  - 只允许最多一个 `::` 压缩标记；多个 `::`（`1::2::3`、`2001:db8::1::2`、`::1::`）与 `:::` 等拒绝；
  - 无压缩时必须恰好 8 组；有压缩时显式组数必须 ≤ 7（`::` 至少压缩一组）；超过 8 组、压缩但未省组（`1:2:3:4:5:6:7::8`、`1:2:3:4:5:6:7:8::`）拒绝；
  - 每组 1–4 位十六进制；空组、单冒号开头/结尾、错误冒号组合（`:`、`:::`、`1:::2`、`:1::2`、`1::2:`、`1:2:3:4:5:6:7` 等）拒绝；
  - IPv4-mapped/embedded 末段必须是合法点分 IPv4（4 段、每段 0–255、禁止多位数前导零），且只能位于整个地址最后且不能后接 `::`；`::ffff:192.0.2.128`、`::ffff:0:192.0.2.128`、`2001:db8::192.0.2.1`、`1:2:3:4:5:6:192.0.2.1` 接受；`::ffff:192.0.2.256`、`::ffff:192.0.2`、`::ffff:192.0.2.1.5`、`192.0.2.1::`、`1.2.3.4:1:2:3:4:5:6:7`、`::ffff:192.168.001.1` 拒绝。
- **合法样例**：`::`、`::1`、`1::`、`2001:db8::1`、`fe80::`、`2001:0db8:0000:0000:0000:ff00:0042:8329`、`1:2:3:4:5:6:7:8`、`::ffff:192.0.2.128`、`::ffff:0:192.0.2.128`、`2001:db8::192.0.2.1`、`1:2:3:4:5:6:192.0.2.1`、大写十六进制；URL 形式 `http://[::1]`、`http://[::1]:80/a`、`https://[2001:db8::1]:443/x?q=1`、`http://[::ffff:192.0.2.1]:65535/a`、`https://user@[::1]:8443/a` 继续接受。
- **无 DNS 验证**：测试包含语法合法但现实中不需要解析的地址 `2001:db8:ffff:ffff:ffff:ffff:ffff:fffe`，`isValidIpv6Literal` 与 URL 校验均直接通过，不依赖网络。

测试证据（`ResolveUrlValidatorTest` 由 6 增至 **9 用例**全过）：`ipv6LiteralAcceptsCompressedFullAndIpv4MappedForms`、`ipv6LiteralRejectsMultipleCompressionOverflowBadHexAndColonCombos`、**`rejectsUnicodeDecimalDigitsInIpv6Ipv4MappedAndPorts`**（`U+0660/U+06F0/U+0966/U+FF10` 在 IPv6 组、IPv4-mapped 末段、端口位置全部拒绝；同位置 ASCII 数字仍接受）；旧有 IPv4/https/边界长度/控制字符/非法端口/括号/尾随字符用例保留。

## 4. 本轮逐文件 diff（相对 `e221a68`）

| 文件 | 修改 |
|---|---|
| `app/src/main/java/com/bt7274/security/ReportProtocol.kt` | `classify()` 仅 `status==null` 用 ok 兼容；未知非 null status 一律 RETRYABLE；新增 `rejectionOutcome(retryable)`；第二轮新增 `classifyBundleFields(statusPresent,statusValue,statusTypeOk,ok)`：只有 key 不存在才走 ok 兼容，类型错误或值 null 一律 RETRYABLE |
| `app/src/main/java/com/bt7274/security/TelemetryPayloadValidator.kt` | `Result` 增加 `retryable`；`future_timestamp` 与 `stale_state_snapshot` 标记 `retryable=true`；结构错误仍 false |
| `app/src/main/java/com/bt7274/ConfigProvider.kt` | 导入 `SystemClock`、`ReportOutcome`；`nowWall` 只做 payload 校验，`nowElapsed=SystemClock.elapsedRealtime()` 只做 rate limiter；retryable 校验失败经 `ReportProtocol.rejectionOutcome` 映射 `retryBundle`（不再 rejected） |
| `app/src/main/java/com/bt7274/Telemetry.kt` | RETRYABLE 注释补充时钟跳变说明；第二轮 `deliver()` 改为 `containsKey + Bundle.get` 原始类型检查，类型错误/存在但 null 不再进入 ok 兼容，转由 `classifyBundleFields` 分类；正常 accepted/rejected/retry 行为不变 |
| `app/src/main/java/com/bt7274/security/ReportRateLimiter.kt` | 参数/文档改为单调时钟语义 `nowElapsedMillis`；逻辑仍是单调滑动窗口（未改限值） |
| `app/src/main/java/com/bt7274/security/ResolveUrlValidator.kt` | IPv6 方括号/右侧端口/尾随字符严格校验；`validPort()` 共用；真正的纯 Kotlin IPv6 字面量语法解析 `isValidIpv6Literal`/`countIpv6Groups`/`isValidIpv4`（无 DNS）；**数字判断全部改为 ASCII 严格 `isAsciiDigit()`，拒绝 Unicode 数字** |
| `app/src/test/java/com/bt7274/security/ReportProtocolTest.kt` | 更新旧 unknown+false 期望；新增 unknown non-null + true/false、rejectionOutcome、Bundle 字段错误类型/null/缺失 key 三组测试（共 8 用例） |
| `app/src/test/java/com/bt7274/security/TelemetryPayloadValidatorTest.kt` | 断言 future/stale 的 `retryable=true`；结构错误 `retryable=false` |
| `app/src/test/java/com/bt7274/security/ResolveUrlValidatorTest.kt` | 新增 IPv6 权威端口/括号/尾随字符 + 压缩/完整/IPv4-mapped/多压缩/超 8 组/非法 hex/空段/非法 IPv4 + **Unicode 数字（Arabic-Indic/Extended Arabic-Indic/Devanagari/Fullwidth）拒绝测试**（共 9 用例） |
| `app/src/test/java/com/bt7274/security/ClockJumpHandlingTest.kt` | 新增时钟跳变/限频单调时钟/边界 5 用例 |

**未修改**：Hook 条件/顺序、Config key/默认值、备份格式、RuleEngine、UI、TIM APK、Manifest、版本号、Provider 合法调用返回结构；`Chat/Telemetry` 事件/心跳/快照 JSON 字段与协议不变。

## 5. 更新后的 JVM 测试结果

命令（只运行 JVM 单测，不打包 APK）：
```
GRADLE_USER_HOME=work/gradle_clean JAVA_HOME=C:\tools\jdk\jdk-17.0.21.1+2 ANDROID_HOME=C:\tools\android-sdk \
gradle.bat -p work/ui2_stage2/bt7274-ui20 --offline --no-daemon --console=plain :app:testReleaseUnitTest
```
结果：**BUILD SUCCESSFUL in 13s**（23 actionable tasks），日志 `work/round2/final_fix3_test.log`。

| 测试类 | 用例数 | 失败 | 错误 | 跳过 |
|---|---:|---:|---:|---:|
| `ClockJumpHandlingTest` | 5 | 0 | 0 | 0 |
| `ProviderAccessPolicyTest` | 12 | 0 | 0 | 0 |
| `ReportProtocolTest` | 8 | 0 | 0 | 0 |
| `ReportRateLimiterTest` | 3 | 0 | 0 | 0 |
| `ResolveUrlValidatorTest` | 9 | 0 | 0 | 0 |
| `TelemetryPayloadValidatorTest` | 10 | 0 | 0 | 0 |
| **TOTAL** | **47** | **0** | **0** | **0** |

测试结果源：`app/build/test-results/testReleaseUnitTest/TEST-com.bt7274.security.*.xml`；用例名清单见 `work/round2/final_unit_tests.txt`（已按 47 项最新结果重生成）。测试任务编译了主源码但未调用 `assembleRelease`，未生成新 APK（`work/round2/bt7274-5.2.0-round2.apk` 修改时间保持 13:17:01、大小 1,379,712 B 不变）。

## 6. 提交与工作区

- 基线 `797511d`；Round 2 首版 `e221a68`；第一轮最终修正 `2edf53c`；验证文档 `a785991`；第二轮审查修正 `8fbbc9a`；验证文档 `d6fe372`；**ASCII 严格数字判断（最新代码提交）`b189e9b`**（`Round 2: reject Unicode digits in IPv6/IPv4/port literals with ASCII-only checks`）。
- 分支：`round2/config-provider-security`；本验证文档最新更新随后单独提交到同一分支（最终 HEAD 以 `git log -1` 为准）；未 push 远端。
- 交付 diff：`work/round2/round2-final.patch` = `git diff main..HEAD`（包含完整 Round 2 + 最终修正）。

## 7. 回滚方案（本轮修正）

- 仅回退 ASCII 严格数字判断：`git revert b189e9b`（回到 `d6fe372` 状态）。
- 仅回退第二轮审查修正：`git revert 8fbbc9a`（回到 `a785991`/第一轮最终修正代码 `2edf53c` 状态）。
- 仅回退时钟/IPv6/ReportProtocol 第一轮最终修正：`git revert 2edf53c`（回到 Round 2 首版 `e221a68`）或 checkout 对应文件。
- 完全回退 Round 2：`git checkout main`（`797511d`）或按 `2edf53c`、`8fbbc9a`、`b189e9b` 顺序 revert；无需数据迁移/prefs 清理（本轮无存储 schema/配置 key/默认值变更）。
- 未生成新 APK，无需设备回退操作；设备当前仍安装 Round 2 首版 APK（e221a68 逻辑），本轮时钟/状态/IPv6 修正未打包到 APK。

## 8. Android 8–11（API 26–27）尚未验证的兼容范围说明

本专项真机环境只有 **Xiaomi / Android 17（API 36 级）**，Android 8.0–11（API 26–30）未实机验证；JVM 单测只覆盖纯 Kotlin 逻辑，不能代替旧系统 Android Framework 行为验证。具体未验证范围：

1. **TIM 签名证书读取旧路径**：`ConfigProvider.timSignerDigests()` 在 API 28+ 使用 `GET_SIGNING_CERTIFICATES → signingInfo.apkContentsSigners`（真机已验证 TIM 主进程/:MSF 通过）；API 26–27 分支使用已废弃但可编译的 `GET_SIGNATURES → info.signatures`，未在 Android 8/9 实机验证返回签名 DER 与固定指纹一致；若旧系统返回 null/deprecated 行为差异，会 fail-closed 拒绝 TIM 调用（不会放行），需在 API 26/27 真机回归。Android 10–11（API 29–30）走 API 28+ 新路径但未实机验证。
2. **PackageManager 多进程/UID 查询**：`getPackagesForUid`、`getPackageUid`、`GET_SIGNING_CERTIFICATES` 在 API 28 以下/Android 10 的签名/包可见性差异未实机验证；当前真机 Android 17 已验证 TIM UID 10416、多进程 :MSF 通过，普通 App UID 10211 与 shell 拒绝。
3. **`SystemClock.elapsedRealtime()` 限频**：Java/Kotlin API 自 API 1 可用；JVM 测试用单调值验证窗口逻辑，但旧系统休眠/重启后的 elapsedRealtime 行为未实机验证（重启后 Provider 进程与 limiter 内存状态重建，窗口清空）。
4. **`Bundle.get()`/`containsKey` 旧系统行为**：`Telemetry.deliver()` 用 `Bundle.containsKey/get` 检测 status 类型；JVM 测试只验证纯函数 `classifyBundleFields`（不存在/错误类型/null/未知/三态）。Android 8–11 上 Binder Bundle 对错误类型返回/抛异常的具体行为未实机验证；策略在 `containsKey=true` 时对任何非 String 或 null 一律 RETRYABLE，不依赖 `getString` 的 null/异常细节。
5. **IPv6 纯解析器**：纯 Kotlin，与 Android 版本无关；未在 Android 8–11 真机调用 `ContentResolver.call("resolve", ...)` 验证 URL 过滤回归；旧系统 `android.net.Uri` 对 IPv6 authority 的处理未实机覆盖（Provider 在调用 RuleEngine.match 前已用纯校验器拒绝非法字面量，合法字面量仍按原 URL 处理）。
6. **其他**：Android 8–11 的 `fitsSystemWindows`/Insets、后台启动限制、Provider 进程调度与 `elapsedRealtime` 深睡、TIM 旧版证书轮换均未覆盖；后续必须在 API 26/27/29/30 真机或模拟器跑同一套真机验收（尤其合法 TIM link/report/resolve、错误签名/普通 App 拒绝、时钟手动回拨/前跳）。
