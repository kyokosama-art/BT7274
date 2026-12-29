# Round 2 设计方案 — ConfigProvider 安全加固（基于 v5.2.0 / 38）

## 1. 目标与边界

- 仅修改 `ConfigProvider` 安全边界及 `Telemetry.flush` 对 Provider 结果的处理。
- 不改 Hook 条件/注册顺序、配置 key/默认值、RuleEngine、备份结构、诊断存储格式、UI。
- 不关闭 `exported`（TIM 是独立 UID 的合法调用方）；采用运行时调用者认证。
- 本地 Git：`main` 基线 commit `797511d`（5.2.0 + Round1 审计报告），变更分支 `round2/config-provider-security`；不 push。

## 2. 调用方身份模型（ProviderAccessPolicy，纯 Kotlin）

输入 `CallerSnapshot(callingUid, ownUid, packagesForCallingUid, timPackageUid, timSignerSha256s)`，输出 `Decision(allowed, role, method, reason)`。

1. `callingUid == ownUid` → `SELF`（BT7274 自身 UID 10417 实测）。
2. 否则必须同时满足：
   - `timPackageUid != null && callingUid == timPackageUid`（`PackageManager.getPackageUid("com.tencent.tim",0)`）；
   - `packagesForCallingUid.contains("com.tencent.tim")`（`getPackagesForUid` 只作为其中一项，**不单独信任**）；
   - 读取 `com.tencent.tim` 的 APK 签名证书：API 28+ `getPackageInfo(pkg, GET_SIGNING_CERTIFICATES).signingInfo.apkContentsSigners`；API 26–27 `GET_SIGNATURES.signatures`；计算每个证书 DER 的 SHA-256 hex；
   - **签名证书必须恰好一个，且等于固定 TIM 证书指纹** `aa06629a932c0554aac4eb180cbc1c6c68dfa33cf8475936cf3a2beab11a5f36`（CN=shiangzhang/OU=tencent/O=tim；已用设备已安装 base.apk 与官方 TIM 4.1.0.4050 APK 双重校验；v2 单签名）。多个/零个/不匹配均拒绝（fail closed）。
3. 其他 UID（含 shell 2000、任意第三应用）→ `REJECTED`。TIM 的 :MSF/:peak/:video 等进程共享 UID 10416，因此由 UID＋包＋证书共同验证，不依赖进程名。
4. 方法表：`SELF` 与 `TIM` 仅 `link` / `resolve` / `report`；`bool` 与未知方法一律拒绝（`bool` 无调用方，删除其分支）。

## 3. 方法行为

- `link`：内容不变（只读 prefs 三个链接字段）。
- `resolve`：先经纯 Kotlin `ResolveUrlValidator`：非空、总长度 ≤ 4096、无控制字符/原始空白、scheme 为 http/https、authority 非空、host 非空；不合法直接返回 `mode=none,error=<reason>`（LinkRouter 已对 `none` 返回 null，不会回退误跳）；合法后沿用原 `RuleEngine.match` + `PackageManager` 解析逻辑，返回字段不变。
- `report`：见下。
- 未通过身份校验 → 抛 `SecurityException`（不返回任何数据；Telemetry 将其视为 rejected，绝不重试）。合法调用方访问被禁用/未知方法 → 拒绝 Bundle `ok=false,status=rejected,reason=method_not_allowed`，无数据。

## 4. TelemetryPayloadValidator（纯 Kotlin，org.json）

- `MAX_PAYLOAD_BYTES = 32 KiB`（先检查 length 上限并检查 UTF-8 字节数，避免超大 JSON 解析）；
- `kind` 仅 `heartbeat` / `hook` / `init` / `config` / `applied`；
- 严格字段类型与允许字段集合（未知顶层字段拒绝，防止夹带）：
  - `heartbeat`: `ts:long>0`, `proc` TIM 进程格式（`com.tencent.tim` 或 `com.tencent.tim:<suffix>`）, `pid:int>0`, `moduleVersion` 版本格式, `timVersionName:string<=64`, `timVersionCode:int>=0`;
  - `hook`: `moduleId` 必须属于 `FeatureRegistry.modules` 的 33 个真实 id；`hookTag` 1–128；`proc` TIM 格式；`status` ∈ `INSTALLED/MISS/ERROR/SKIPPED`；`message` string ≤ 2048（禁止 NUL/除 \n\r\t 外控制字符）；
  - `init`: `moduleId==""`, `hookTag` 1–128, `status=="INFO"`, `proc` TIM 格式, `message` ≤ 2048；
  - `config`: `moduleId==""`, `hookTag` 必须属于已知配置键（41 toggles + `linkPkgBili/linkPkgXhs/linkOpenRules`）, `status=="CHANGE"`, `proc` TIM 格式, `message` ≤ 2048；
  - `applied`: `proc` TIM 格式, `moduleVersion` 版本格式, `toggles` 必须是 JSONObject，**键集合必须恰好等于当前 41 个已知开关 key**，所有值必须为 JSON boolean；
- 时间策略：所有 kind `ts` 必须为正、且不晚于 `now + 5min`（未来容差）；**历史事件 `hook/init/config` 不设固定 10 分钟下限（允许迟到旧事件重试）**；状态快照 `heartbeat/applied` 额外要求 `ts >= now - 10min`（过旧状态拒绝 `stale_state_snapshot`，避免旧进程/旧快照覆盖当前状态）；最终单调保护由 Provider/DiagnosticsStore 当前状态保持；
- 返回 `Result(accepted, normalizedJson, kind, reason)`；Provider 只将 `normalizedJson` 交给 `DiagnosticsStore.record`，原始 payload 不再直接入库；失败只返回 reason code，无异常泄漏。

## 5. ReportRateLimiter（纯 Kotlin）

- 按 `callingUid` 滑动窗口（默认 60s）：一般请求 600 次/窗口（正常 TIM 启动一次性 ~200 条 hook/init + applied 的开销足够）；状态快照（heartbeat/applied）120 次/窗口；
- `allowRequest(uid, now)` 在所有 `report` 入口（认证后）先扣一般配额（包含非法 payload 尝试，防 CPU 滥用）；仅校验通过的 heartbeat/applied 再扣状态配额；超限返回 `status=retry, reason=rate_limited`（可重试，不误报成功）。

## 6. Provider report 结果协议 & Telemetry.flush

Provider `report` 返回 Bundle：
- 接受：`ok=true, status="accepted", kind=<kind>`；
- 拒绝：`ok=false, status="rejected", reason=<reason>`（非法 JSON/超长/字段/键/时间/未知 kind；不写诊断）；
- 可重试：`ok=false, status="retry", reason="rate_limited"`（或 provider 暂不可用由调用方判 null/异常）。
- 认证失败抛 `SecurityException`。

`Telemetry.flush`：
- 每项 payload 调 `deliver()` 得到 `ACCEPTED / REJECTED / RETRYABLE`：
  - Bundle `status` 优先；旧 Provider 无 status 时 `ok=true→ACCEPTED`，`ok=false→REJECTED`，未知/空→RETRYABLE；`null`→RETRYABLE；抛 `SecurityException`→REJECTED；其他 Throwable→RETRYABLE；
  - `ACCEPTED`：继续下一条；
  - `REJECTED`：**丢弃该 payload，不重排队，继续下一条**（避免 poison pill 卡住队列）；
  - `RETRYABLE`：放回队列尾（队列<400）并 break；下一次 60s 心跳/LinkRouter flush 重试。
- 绝不把 rejected 当成功；普通 provider 不可用仍保持重试语义。

## 7. 验收计划

- 纯 JVM 单测：ProviderAccessPolicy 角色/UID/包/证书/方法矩阵；ResolveUrlValidator 边界；TelemetryPayloadValidator 全 kind 合法 + 非法/超大/未知键/类型错/历史旧事件接受/状态过旧拒绝/未来拒绝；ReportRateLimiter 额度/窗口/UID 隔离；ReportProtocol.classify。
- 真机：shell UID 拒绝（link/bool/resolve/report）；合法 BT 自身 UID 接受（权限切换或 instrumentation）；TIM 主进程/:MSF 合法上报（重启 TIM 后 applied/heartbeat/hook 来自多进程、diagnostic 正常）；其他第三 App UID 拒绝；非法/超大 payload 无法入库；正常链接跳转（coolapk rules）仍工作；伪造心跳/Hook 事件不进入诊断；前后 prefs 对比。
- 回滚：`git checkout main` / `git revert` 指定 commit；不涉及 prefs schema 变更，回退 APK 即可恢复；记录完整变更文件/提交。
