# BT7274 Flagship Evolution — 实施计划、依赖与风险

> 基线：`round3/engineering-excellence`，起点 HEAD `41986259288e0fc63fc11bd661c5daa43c412a3b`。
> 工作区起点保留上一阶段未提交的 Prototype 1 修订文件（`HookEntry.kt`、`DisableBigEmojiHook.kt`、`FeatureRegistry.kt`、`DisableBigEmojiPolicyTest.kt`、`PROTOTYPE1_DISABLE_BIG_EMOJI.md`）及既有未跟踪研究文档；不清理、不覆盖、不推送。
> 说明：本文件记录阶段推进；完成状态以最终 `docs/FLAGSHIP_RELEASE_ACCEPTANCE.md` 与真实命令输出为准。

## 1. 保护边界

- 不改变包名 `com.bt7274`、applicationId、minSdk 26（Android 8.0）与现有 Xposed 技术路线。
- 保留 Round 2 已验收的 ConfigProvider 身份认证、方法白名单、Payload Validator、限频、三态报告协议。
- 保留原有 42 个布尔配置 key + 3 个链接字符串的兼容性；新增 key 只能追加（当前新增 `noSeqHint`/`exactUnreadCount`，共 44 个）；不改名、不删除、不改原有默认行为。
- 保留 `QUERY_ALL_PACKAGES` 动态包名查询能力；仅做可审计的定向 Lint 抑制。
- 保留 `makeWorldReadable()`/XSharedPreferences 兼容性逻辑，不在未验证前移除。
- Prototype 1「关闭大号 Emoji」按用户真机确认视为已验收，不重新标为待验证；本轮不改变其已确认行为。
- 不擅自扩大 Hook 进程作用域，不修改 Manifest 安全边界，不改 Updater 以外的签名身份。
- 不推送、不合并、不正式发布；需要用户授权或外部 Runner 的验证明确标为未完成。

## 2. 阶段依赖关系

```text
基线/保护边界
   │
   ├─ A 工程质量与 CI ──► H 自动化/回归（Worker: 测试数量、Lint、构建）
   ├─ B Hook Runtime ───► F 诊断/首页状态（运行态可信）
   ├─ C 配置/依赖/冲突 ─► F 功能中心、G 发布预检
   ├─ D TIM 研究/功能 ──► E 兼容矩阵 ──► H 回归/稳定性
   ├─ E 多版本引擎 ─────► B/F 的 UNSUPPORTED/DEGRADED 展示
   ├─ G Updater/发布 ───► I 最终验收（签名、哈希、可追溯）
   └─ F UI 规范 ────────► I 最终验收
```

公共架构只做一套：FeatureRegistry 继续作为功能注册唯一数据源；Telemetry/DiagnosticsStore 不另起重复遥测；Hook Runtime 只补充生命周期态，不复制功能注册表。

## 3. 分阶段执行清单

### 阶段 A：工程质量与 CI 收尾
- [x] 读取 `.github/workflows/android-ci.yml` 并核对测试数量断言（原 47 已过期）。
- [x] 修复 `lintRelease` 唯一 error：`QUERY_ALL_PACKAGES` 使用带原因注释的 `tools:ignore`，保留权限功能用途。
- [x] `lintRelease` 本地通过（0 errors / 184 warnings，见质量基线）。
- [x] 按最终测试总数更新 `EXPECTED_JVM_TESTS` 并记录（当前实际 97）。
- [x] 创建 `docs/engineering/QUALITY_BASELINE.md`（随最终数字更新）。
- [x] Hosted Runner 验证：已配置 SSH origin 并推送 `round3/engineering-excellence`；GitHub Actions run 52336815658（head 7ba79bc）success，JVM 测试/计数、unsigned Release、APK 检查、Lint 全通过并上传 artifact。

### 阶段 B：Hook Runtime 管理系统
- [x] 新增纯 Kotlin `HookLifecycle`、`HookRuntimeState`、`HookRuntimeRegistry`（`runtime/HookRuntime.kt`）与 6 项 JVM 测试。
- [x] `Telemetry.runHook`/`reportMiss` 接入 RESOLVING/INSTALLING/INSTALLED/FAILED/DEGRADED；不改变 Round 2 协议状态集合。
- [x] UI 明确区分安装与命中：`INSTALLED` 显示“已安装（未确认命中）”，不再显示“正常”。
- [x] 交付 `docs/architecture/HOOK_RUNTIME.md`；已严格扩展遥测状态白名单（ACTIVE/DEGRADED/UNSUPPORTED）并接入 DisableBigEmoji 的 markResolved + 首次命中 ACTIVE；其余 Hook 命中/解析仍为后续事项。
- [ ] 逐 Hook 接入 `markResolved`/`recordHit`（不一次性改动全部 Hook；后续阶段/专项）。

### 阶段 C：配置中心与功能冲突管理
- [x] 配置系统架构文档（`docs/architecture/CONFIGURATION_SYSTEM.md`，由并行文档任务产出/核对）。
- [x] 纯逻辑配置/冲突策略与测试（`ConfigCompatibility.kt` + 7 项测试；未改现有 key/默认值）；已接入诊断页依赖检查、预设 `applyPreset` 与备份导入 `planBackup/applyBackup` 的依赖归一化；`BackupManager.parse` 迁移/字段级完整校验未改。
- [ ] 预设/迁移/导入导出检查与 UI 集成评估。
- [x] 现有 `BackupManager` 白名单与 Round 2 ConfigProvider 安全边界回归（49 项 security 测试通过；新增 `config` 方法使用同一认证策略并更新 `ProviderAccessPolicyTest`）。

### 阶段 D：TIM 深度逆向研究与功能扩展
- [x] `docs/research/TIM_FEATURE_RESEARCH_R2.md`（并行研究任务产出/核对；D-01 NoSeq 89.70、D-02 精确未读 76.90 为首批候选）。
- [x] D-01 NoSeq 与 D-02 精确未读均已实现默认关闭原型（`NoSeqHintHook` + 3 项策略测试；`ExactUnreadCountHook` + 4 项策略测试，仅已核实 QUIBadge/widget.b.a 路径）；代理 Android 17 真机精确未读 ACTIVE + 首页完整徽标 + 底栏隐藏优先；NoSeq 代理侧 INSTALLED，真实 status=3 布局/复用/视觉由用户自行验证、代理不再复测。
- [x] D-07 强制系统 Emoji 已实现默认关闭原型（`SystemEmojiHook` + 2 项策略测试；`EmotcationConstants` 双映射 before `-1`）；代理真机视觉/字体/输入法/性能矩阵待补。
- [ ] 新功能必须：逆向证据、调用链/线程/副作用、冲突检查、JVM 测试、Release 构建、真机验证记录（精确未读已补齐 Android 17 指定路径；NoSeq 实际提示 UI、高频/裁切、其它候选仍未完成）。

### 阶段 E：TIM 多版本兼容引擎
- [x] 纯 Kotlin `TimCompatibilityEngine` + 5 项 JVM 测试；官方 TIM 4.1.0/4050 + 官方签名才 SUPPORTED；未知版本 UNSUPPORTED；签名未验证 PARTIAL。
- [x] Android 侧 `TimEnvironmentDetector`（读取包信息/签名，失败 fail-closed）。
- [x] 兼容文档 `docs/architecture/TIM_COMPATIBILITY_ENGINE.md`（并行文档任务产出/核对）。
- [x] 首页目标卡与诊断页已接入 TimEnvironmentDetector/TimCompatibilityEngine；Android 17 真机显示官方 TIM“目标已验证”；逐 Hook 版本门禁仍为后续增量。

### 阶段 F：UI 2.0 完整体验
- [x] 运行状态文案修正（INSTALLED→“已安装（未确认命中）”）。
- [x] `docs/design/BT7274_UI2_DESIGN_SPEC.md`（并行文档任务产出/核对）。
- [x] 首页目标卡与诊断页接入兼容引擎（取代 versionName/versionCode OR 匹配；诊断页新增配置依赖检查）；个性化其余增量与真机回归仍为后续事项；未整体重写 MainActivity。

### 阶段 G：Updater 与安全发布体系
- [x] 新增纯 Kotlin `UpdaterSecurity` + 8 项 JVM 测试。
- [x] `GitHubUpdater` 强制 HTTPS/域名白名单/逐跳重定向校验/大小限制；要求 SHA-256（asset digest 或 `SHA256SUMS`/`SHA256SUMS.txt`/`checksums.txt`/`<apk>.sha256` 附件），下载后校验；安装前校验包名/versionName/versionCode/固定发布证书指纹一致性；缺失摘要拒绝更新。
- [x] `MainActivity` 更新流程接入摘要校验，缺失摘要时拒绝下载/安装。
- [x] `docs/engineering/RELEASE_PIPELINE.md`（并行文档任务产出/核对，顶部已加实际实现状态更新）。
- [ ] 真机验证更新下载/拒绝错误签名/缺摘要/超大/重定向（未执行前标记未验证）。
- [ ] 正式签名发布 job 尚未实现/未验证（PR/分支只读 unsigned CI 已验证通过）。

### 阶段 H：兼容性、稳定性与自动化测试
- [x] `docs/testing/COMPATIBILITY_MATRIX.md`
- [x] `docs/testing/REGRESSION_TEST_PLAN.md`
- [x] `docs/testing/STABILITY_TEST_REPORT.md`
- [x] 实际执行 JVM 测试（97）、Lint（0 errors / 184 warnings）、Release 构建；Android 17 真机部分验证已记录，Android 8–16/多 LSPosed 环境仍未测。

### 阶段 I：旗舰版整合与最终验收
- [x] `docs/FLAGSHIP_RELEASE_ACCEPTANCE.md`（含 Android 17 真机验证与残余未验证项）。
- [x] 复核 Round 2 安全机制、Prototype 1、CI/Lint/测试/构建/签名/哈希、文档一致性。
- [x] 报告剩余外部阻塞：Android 8–16/多 ROM 矩阵、NoSeq 实际 status=3 UI、Updater 真机安装器、性能测试、其余 TIM 功能与正式发布需用户决策。

## 4. 风险评估

| 风险 | 概率/影响 | 缓解 |
|---|---|---|
| Updater 要求摘要导致旧 Release 无 digest 时拒绝自动更新 | 确定/中 | 这是安全优先的预期行为；文档写明发布必须提供 SHA256SUMS 或 asset.digest；手动发布页仍由用户访问 |
| 签名证书对比在 Android 8–11 / 签名轮换分支上行为不同 | 中/高 | API 26–27 使用 GET_SIGNATURES，28+ 使用 GET_SIGNING_CERTIFICATES；无法读取即拒绝；需真机矩阵验证 |
| Runtime 状态跨进程不可见导致 UI 仍显示未确认 | 确定/中 | 明确 UI 文案“已安装（未确认命中）”；不伪造 ACTIVE；后续协议扩展独立评审 |
| 新增测试导致 CI EXPECTED_JVM_TESTS 不同步 | 中/中 | 最终以 JUnit XML 总数为准更新，并本地运行 CI 的计数脚本核对 |
| 修改 MainActivity 大文件引入回归 | 中/高 | 仅做小范围文案/流程改动；不整体重构；每次编译与测试 |
| Lint 184 warnings 掩盖新错误 | 中/中 | 记录基线分类；CI 仍以 `lintRelease` 退出码为准；后续按阶段减少关键类别 |
| Hosted Runner / origin 推送 | 已缓解 | SSH origin 已配置，分支已推送，只读 CI run 52345450317（代码修复 a49284a）与 52346472807（文档 f9b7439）通过；正式发布仍需独立签名 job |
| 真机验证范围不足 | 中/中 | Android 17 已部分验证（Provider 配置同步、精确未读、兼容识别、底栏隐藏优先）；NoSeq 真实 status=3 按用户确认由用户自行验证；Updater、Android 8–16、性能仍未验证；不伪造动态结果 |
