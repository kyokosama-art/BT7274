# Round 2 最终修正验证（P1 ReportProtocol / P1 时钟跳变 / P2 IPv6 authority）

状态：**仅 Round 2 最终修正完成，已暂停，未进入 Round 3**。
基线：`main` `797511d` → Round 2 首版 `e221a68` → 本轮代码/测试提交 `2edf53c`（分支 `round2/config-provider-security`）。本文件为最终验证记录（文档提交后 HEAD 以 `git log` 为准）。
约束遵守：未修改 Hook 条件/注册顺序、Config key/默认值、备份格式、RuleEngine、UI、TIM APK；未改现有 Provider 合法调用路径；**未生成新版本 APK**（`work/round2/bt7274-5.2.0-round2.apk` 仍是 13:17 的首版构建）；未推送远端；未进入 Round 3。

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

## 3. P2 修正：ResolveUrlValidator IPv6 authority

**修改文件**：`app/src/main/java/com/bt7274/security/ResolveUrlValidator.kt`

- 对 `hostPort.startsWith("[")`：
  - 必须存在 `]`（否则 `invalid_bracket`），`]` 不能在位置 0/1（`[]` 拒绝 `invalid_host`）；
  - 方括号内仅允许十六进制字符 `0-9a-fA-F`、`:` 与 IPv4 映射点号，必须包含 `:`；`[example.com]`、`[gggg::1]`、嵌套 `[` 拒绝（`invalid_ipv6`/`invalid_bracket`）；
  - `]` 右侧 **tail 必须为空字符串，或以 `:` 开头后跟合法端口（1..65535 的 1–5 位数字）**；`[::1]:0`、`:65536`、`:abc`、`:80x`、`:80:90`、`:` 空端口、`[::1]x`、`[::1]garbage`、`[::1]]`、`[::1][:80]`、`[[::1]]`、`[::1] :80` 全部拒绝；
  - 非方括号形式出现任何 `[`/`]` 一律 `invalid_bracket`（如 `::1]`、`example.com]`、`example[::1]`、未闭合 `[::1`）。
- IPv6 合法形式继续接受：`http://[::1]`、`http://[::1]/a`、`http://[::1]:80/a`、`https://[2001:db8::1]:443/x?q=1`、`http://[::ffff:192.0.2.1]:65535/a`、`https://user@[::1]:8443/a`。
- 端口校验统一 `validPort()`：非空、1–5 位数字、值 1..65535（IPv4/域名与 IPv6 共用）。

测试证据（`ResolveUrlValidatorTest` 6 用例全过）：新增 `acceptsIpv6WithEmptyOrValidPortOnly`、`rejectsIpv6WithIllegalPortOrBracketsOrTrailingChars`（非法端口/非法括号/尾随字符/full-invalid 矩阵），既有正常 IPv4/https/边界长度/控制字符/非 http(s) 用例保留。

## 4. 本轮逐文件 diff（相对 `e221a68`）

| 文件 | 修改 |
|---|---|
| `app/src/main/java/com/bt7274/security/ReportProtocol.kt` | `classify()` 仅 `status==null` 用 ok 兼容；未知非 null status 一律 RETRYABLE；新增 `rejectionOutcome(retryable)` |
| `app/src/main/java/com/bt7274/security/TelemetryPayloadValidator.kt` | `Result` 增加 `retryable`；`future_timestamp` 与 `stale_state_snapshot` 标记 `retryable=true`；结构错误仍 false |
| `app/src/main/java/com/bt7274/ConfigProvider.kt` | 导入 `SystemClock`、`ReportOutcome`；`nowWall` 只做 payload 校验，`nowElapsed=SystemClock.elapsedRealtime()` 只做 rate limiter；retryable 校验失败经 `ReportProtocol.rejectionOutcome` 映射 `retryBundle`（不再 rejected） |
| `app/src/main/java/com/bt7274/Telemetry.kt` | 仅 RETRYABLE 注释补充“时钟跳变时间窗口暂未通过也会重试”；投递分类/三态逻辑不变 |
| `app/src/main/java/com/bt7274/security/ReportRateLimiter.kt` | 参数/文档改为单调时钟语义 `nowElapsedMillis`；逻辑仍是单调滑动窗口（未改限值） |
| `app/src/main/java/com/bt7274/security/ResolveUrlValidator.kt` | IPv6 方括号/右侧端口/尾随字符严格校验；`validPort()` 共用 |
| `app/src/test/java/com/bt7274/security/ReportProtocolTest.kt` | 更新旧 unknown+false 期望；新增 unknown non-null + true/false 两项及 rejectionOutcome 测试（共 5 用例） |
| `app/src/test/java/com/bt7274/security/TelemetryPayloadValidatorTest.kt` | 断言 future/stale 的 `retryable=true`；结构错误 `retryable=false` |
| `app/src/test/java/com/bt7274/security/ResolveUrlValidatorTest.kt` | 新增 IPv6 合法/非法端口、括号、尾随字符测试（共 6 用例） |
| `app/src/test/java/com/bt7274/security/ClockJumpHandlingTest.kt` | 新增时钟跳变/限频单调时钟/边界 5 用例 |

**未修改**：Hook 条件/顺序、Config key/默认值、备份格式、RuleEngine、UI、TIM APK、Manifest、版本号、Provider 合法调用返回结构；`Chat/Telemetry` 事件/心跳/快照 JSON 字段与协议不变。

## 5. 更新后的 JVM 测试结果

命令（只运行 JVM 单测，不打包 APK）：
```
GRADLE_USER_HOME=work/gradle_clean JAVA_HOME=C:\tools\jdk\jdk-17.0.21.1+2 ANDROID_HOME=C:\tools\android-sdk \
gradle.bat -p work/ui2_stage2/bt7274-ui20 --offline --no-daemon --console=plain :app:testReleaseUnitTest
```
结果：**BUILD SUCCESSFUL in 18s**（23 actionable tasks），日志 `work/round2/final_fix_test.log`。

| 测试类 | 用例数 | 失败 | 错误 | 跳过 |
|---|---:|---:|---:|---:|
| `ClockJumpHandlingTest` | 5 | 0 | 0 | 0 |
| `ProviderAccessPolicyTest` | 12 | 0 | 0 | 0 |
| `ReportProtocolTest` | 5 | 0 | 0 | 0 |
| `ReportRateLimiterTest` | 3 | 0 | 0 | 0 |
| `ResolveUrlValidatorTest` | 6 | 0 | 0 | 0 |
| `TelemetryPayloadValidatorTest` | 10 | 0 | 0 | 0 |
| **TOTAL** | **41** | **0** | **0** | **0** |

测试结果源：`app/build/test-results/testReleaseUnitTest/TEST-com.bt7274.security.*.xml`；用例名清单见 `work/round2/final_unit_tests.txt`。测试任务编译了主源码但未调用 `assembleRelease`，未生成新 APK（`work/round2/bt7274-5.2.0-round2.apk` 修改时间保持 13:17:01、大小 1,379,712 B 不变）。

## 6. 提交与工作区

- 基线 `797511d`；Round 2 首版 `e221a68`；本轮代码/测试修正 commit **`2edf53c`**（`Round 2 final fixes: strict report status, clock-jump retry policy, monotonic rate limiter, IPv6 authority validation`）。
- 分支：`round2/config-provider-security`；本轮验证文档随后单独提交到同一分支（HEAD 以 `git log -1` 为准）；未 push 远端。
- 交付 diff：`work/round2/round2-final.patch` = `git diff main..HEAD`（包含完整 Round 2 + 最终修正）。

## 7. 回滚方案（本轮修正）

- 仅回退最终修正：`git revert 2edf53c`（回到 Round 2 首版 `e221a68`）或 `git checkout e221a68 -- app/src/main/java/com/bt7274/ConfigProvider.kt app/src/main/java/com/bt7274/security app/src/test/java/com/bt7274/security`。
- 完全回退 Round 2：`git checkout main`（`797511d`）或对两个 commit 做 revert；无需数据迁移/prefs 清理（本轮无存储 schema/配置 key/默认值变更）。
- 未生成新 APK，无需设备回退操作；设备当前仍安装 Round 2 首版 APK（e221a68 逻辑），本轮时钟/状态/IPv6 修正未打包到 APK。
