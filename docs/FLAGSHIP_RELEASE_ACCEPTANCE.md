# BT7274 Flagship Evolution — 整合验收报告

> 基线：`round3/engineering-excellence`，HEAD `41986259288e0fc63fc11bd661c5daa43c412a3b` + 当前未提交工作区。
> 版本保持 `5.2.0` / `versionCode 38`；未擅自升级版本、未推送、未合并、未正式发布。
> 本报告严格区分“已实现/已本地验证”与“设计/待实现/未验证”；未将研究文档或外部 Runner 阻塞写成完成。

## 1. 最终版本与产物

- 分支：`round3/engineering-excellence`
- 应用：`com.bt7274`，5.2.0 / 38，minSdk 26，compileSdk 35，targetSdk 34。
- Release unsigned APK：`app/build/outputs/apk/release/app-release-unsigned.apk`
- 大小：1,395,525 字节
- SHA-256：`FB2F01D43A4CA8CD12F5373A2E2A5EADAD17AD6BAF2F3362AB1A85E862413925`
  - aapt：`package='com.bt7274' versionCode='38' versionName='5.2.0'`，minSdk 26，targetSdk 34
  - `apksigner verify`：按预期失败（`DOES NOT VERIFY`，无 MANIFEST.MF），确认是 unsigned 验证包
- 同签名测试 APK：`work/round3/flagship_release_signed.apk`（仓库外测试产物）
- 大小：1,412,480 字节
- SHA-256：`B4CC350DD63E78CD74BB78ECB969F0C7833AF45BB312C1374620A83F5F520111`
  - 单签名者 `CN=kyokosama, OU=BT7274, O=kyokosama, C=CN`，证书 SHA-256 `9ac4b32d1b4d3dc93d822767d5ed9c5aee9bfc61e1aab49fc92f608043899498`
  - `apksigner verify`：Verifies；v1=false，v2=true，v3=true，单签名者

## 2. 保护边界核对

- Round 2 `security.*` 49 项 JVM 测试全部通过；ConfigProvider 的身份认证、方法白名单、Payload Validator、限频、三态报告协议保持原逻辑，未修改 Provider 协议或校验状态集合。
- `QUERY_ALL_PACKAGES` 保留，仅加范围最小、带理由注释的 Lint 抑制。
- 未删除/弱化 `makeWorldReadable()` 与 XSharedPreferences 兼容逻辑。
- 未修改 Gradle 依赖、Android SDK/minSdk/targetSdk、包名、Xposed 技术路线、Manifest Provider/权限安全边界。
- Prototype 1「关闭大号 Emoji」保持已验证实现（afterHook + 原 true 门控 + 发送上下文）；按任务书记录为用户真机验收通过，不重新标记待验证。
- 未修改其它 Hook 的功能行为（HookEntry 仅保留上一阶段主进程注释更正）。

## 3. 各阶段完成度

### 阶段 A：工程质量与 CI —— 本地与 GitHub Hosted Runner 均通过

- 修复 `lintRelease` 唯一 error（`QueryAllPackagesPermission` 定向抑制），本地 `lintRelease` BUILD SUCCESSFUL：**0 errors / 179 warnings**。
- CI 工作流已核对，`EXPECTED_JVM_TESTS` 更新为实际 **97**；保留测试 XML 总数/失败/跳过断言、unsigned APK 检查、Lint、artifact 保留策略。
- CI 增加拒绝跟踪签名密钥/`local.properties`/APK 的检查；`.gitignore` 增加 `*.jks`、`*.keystore`、`keystore.properties`。
- 建立 `docs/engineering/QUALITY_BASELINE.md`。
- **Hosted Runner 已通过**：分支已推送至 `origin/round3/engineering-excellence`；[run 52336815658](https://github.com/kyokosama-art/BT7274/actions/runs/52336815658)（head `7ba79bc`）结论 success。随后工作流升级到 Node24 兼容主版本（checkout v7、setup-java v6、setup-gradle v5、upload-artifact v7，setup-android 保持 v4），[run 52338712076](https://github.com/kyokosama-art/BT7274/actions/runs/52338712076)（head `2443b5d`）再次成功，且页面无 Node.js 20 弃用告警。JVM 测试/计数、unsigned Release、APK 检查、Lint 全通过并上传 artifact。CI 仍只覆盖只读 unsigned 验证，不含正式签名发布或真机。

### 阶段 B：Hook Runtime —— 核心框架与首条跨进程 ACTIVE 链路落地，逐 Hook 接入未完成

- 新增 `runtime/HookRuntime.kt`：9 状态生命周期、`HookRuntimeState`、线程安全 `HookRuntimeRegistry`；6 项 JVM 测试通过。
- `Telemetry.runHook`/`reportMiss` 接入安装生命周期、失败记录与 DEGRADED；遥测状态白名单只做严格扩展（新增 ACTIVE/DEGRADED/UNSUPPORTED），Round 2 身份认证/字段/限频逻辑不变。
- 新增 `Telemetry.noteHookHit()`/`reportUnsupported()`；`DisableBigEmojiHook`、`NoSeqHintHook` 与 `ExactUnreadCountHook` 已接入 `markResolved` 与首次真实命中上报 ACTIVE，形成跨进程命中证据链。
- UI `moduleHealth` 不再把 `INSTALLED` 显示“正常”，改为“已安装（未确认命中）”。
- 文档：`docs/architecture/HOOK_RUNTIME.md`。
- **未完成**：其余 Hook 的 `markResolved`/`recordHit`/`reportUnsupported` 接入；多进程/历史事件 UI 可信度测试；异步回调显式 moduleId 归属。

### 阶段 C：配置中心与冲突管理 —— 纯策略与文档落地，主链路集成待做

- 新增 `config/ConfigCompatibility.kt` 与 7 项 JVM 测试：依赖缺失 BLOCKED/VERIFIED、潜在冲突仅提示、组合评估、`enforceDependencies` 预设/导入归一化（只关子项、不自动开父项）。
- 新增 `FeatureRegistrySanityTest` 6 项契约测试：36 模块/44 开关唯一性、分类引用、双向引用、依赖存在/无环、当前默认关闭集合、HIGH 风险默认关闭、standaloneEntry 一致性。
- 文档：`docs/architecture/CONFIGURATION_SYSTEM.md`（34 模块/42 开关基线 + 新增 noSeqHint 说明；依赖/冲突等级、预设/迁移/回滚设计）。
- 已接入诊断页依赖检查、预设 `applyPreset` 与备份导入 `planBackup/applyBackup` 的防御性依赖归一化（子项父依赖缺失时自动关闭并在预览提示）；原有 42 key 未改名/删除，新增 `noSeqHint`/`exactUnreadCount`（当前 36 模块/44 开关），3 个链接字符串不变。`BackupManager.parse` 本身仍只做 schema/字段白名单校验，迁移/自定义完整 UI 未实现。

### 阶段 D：TIM 深度逆向研究与功能扩展 —— R2 研究完成，NoSeq/精确未读原型已实现但真机未验证

- 产出 `docs/research/TIM_FEATURE_RESEARCH_R2.md`（653 行）：前五评分 D-01 NoSeq 89.70、D-02 精确未读 76.90、D-07 强制系统 Emoji 76.30、D-03 消息复读 60.10、D-04 群聊信息增强 58.55。
- D-01 NoSeq 已实现默认关闭原型：`NoSeqHintHook` 仅对 `sendStatus==3` 在 `AIOBubbleMsgItemVB.Y1` after 追加本地 TextView，不改消息、不发请求；`NoSeqHintPolicyTest` 3 项通过；真机布局/外观仍为 U0 未验证。
- D-02 精确未读已实现默认关闭原型：`ExactUnreadCountHook` 在 `widget.b.a` before 提升上限、在 `QUIBadge.updateNum` after 对 >99 覆盖 `mText` 为完整整数；仅覆盖已核实的 QUIBadge/widget.b.a 路径，隐藏底栏 `HideFrameTabUnreadHook` 仍优先；`ExactUnreadCountPolicyTest` 4 项通过；真机高频/布局表现 U0 未验证。
- 所有新增候选动态证据仍为 U0（无本轮真机验证）。
- 明确拒绝高风险的未验证路线；Prototype 1 不重复开发。
- **结论**：阶段 D 完成研究以及 NoSeq/精确未读两个默认关闭原型与 JVM 策略测试，但未完成真机验证；其余候选未实现，不能把阶段 D 计为全部完成。

### 阶段 E：TIM 多版本兼容引擎 —— 纯引擎/检测器落地，安装门禁/报告 UI 未接

- 新增 `compat/TimCompatibility.kt`：官方 TIM 4.1.0/4050 + 官方单签名才 SUPPORTED；同版本未知签名 PARTIAL；其它版本 UNSUPPORTED；5 项 JVM 测试。
- 新增 `compat/TimEnvironmentDetector.kt`：读取包信息/签名，异常 fail-closed。
- 首页目标卡与诊断页 `runDiagnosis()` 已接入兼容判定，替换原先 versionName/versionCode OR 误判；诊断页新增配置依赖检查。
- 文档：`docs/architecture/TIM_COMPATIBILITY_ENGINE.md`。
- **未完成**：HookEntry 尚未按版本/签名门禁；逐 Hook 目标规格/多版本适配器矩阵、兼容报告独立 UI/遥测仍为设计/后续。

### 阶段 F：UI 2.0 —— 增量改进与规范完成，完整体验仍有后续

- 首页目标卡与指标已接入兼容引擎；指标新增环境行（BT7274/Android release/API/TIM）与兼容行；Hook 健康状态支持运行中/已安装未确认/部分可用/不支持并区分安装与命中。
- 诊断页已接入兼容引擎与配置依赖检查；已为返回键/开关补充 contentDescription、装饰图标标记为无障碍忽略；文档：`docs/design/BT7274_UI2_DESIGN_SPEC.md`（页面结构、组件/颜色/状态规范、无障碍/性能审计、渐进模块化建议）。
- **未完成**：8 类功能中心重构、诊断中心完整 8 项、个性化卡片布局/预设、完整 TalkBack 走查/其它纯图标控件标签、真机 UI 回归/截图基线；未整体重写 MainActivity。

### 阶段 G：Updater 与安全发布 —— 核心安全代码落地，外部/真机未验证

- 新增 `update/UpdaterSecurity.kt` 与 8 项 JVM 测试：SHA-256、checksum 解析、HTTPS/GitHub host 白名单、逐跳重定向、大小边界、locale 无关格式化、固定发布证书格式。
- `GitHubUpdater`：安全连接、响应/APK 上限、强制 SHA-256（`digest` 或 checksum 附件）、版本/包名/固定发布证书校验；失败清理 `.part`。
- `MainActivity`：缺摘要的 Release 拒绝更新；下载/校验传入摘要；不进入安装器。
- 文档：`docs/engineering/RELEASE_PIPELINE.md`（顶部已更新实际实现状态）。
- **未完成**：真实 GitHub Release/Android 8–16/签名安装器真机验证；Hosted Runner 签名发布流水线；签名密钥与发布仍需用户外部操作。

### 阶段 H：兼容性、稳定性与自动化测试 —— 本地证据已记录，真机/性能未测

- 产出 `docs/testing/COMPATIBILITY_MATRIX.md`、`REGRESSION_TEST_PLAN.md`、`STABILITY_TEST_REPORT.md`。
- 实际执行：97 JVM 测试全过、lintRelease 0 errors、Release unsigned 构建成功。
- **未完成/未验证**：Android 8–16 真机矩阵、LSPosed 多版本、性能/长时间稳定性、Updater 真机安装流程、Hosted CI。

## 4. 质量与兼容性摘要

| 项目 | 实际结果 |
|---|---|
| JVM 测试 | 97 tests / 0 failures / 0 errors / 0 skipped（14 个测试类） |
| Round 2 安全回归 | 49 项全部通过（未改协议） |
| 本轮新增测试 | 39 项：compat 5、config 7、FeatureRegistry 契约 6、runtime 6、updater 8、NoSeq 3、精确未读 4；Prototype1 原有 9 项保留并回归通过 |
| Android Lint | `lintRelease` BUILD SUCCESSFUL；0 errors / 179 warnings |
| Release 构建 | BUILD SUCCESSFUL；unsigned APK 生成 |
| unsigned APK 验证 | 包名/versionCode/versionName/minSdk/targetSdk 正确；apksigner 预期 `DOES NOT VERIFY` |
| Hosted Runner | **通过**：最新 [run 52338712076](https://github.com/kyokosama-art/BT7274/actions/runs/52338712076)，head `2443b5d`，success；只覆盖只读 unsigned CI |
| 真机（新 Runtime/Updater/兼容/UI） | **未验证** |

## 5. 已知问题 / 未验证事项

1. Hosted GitHub Actions 已验证通过（run 52336815658）；正式签名/Release 发布 job 仍未实现。
2. 真机不可用/未连接，新模块没有运行时 Hook 命中、Updater 安装器/签名分支、Android 8–16 矩阵证据。
3. 阶段 D NoSeq（D-01）与精确未读（D-02）已实现默认关闭原型并通过 JVM 策略测试，但无真机布局/高频/视觉验证；阶段 D 不能计入已验证新功能。
4. 跨进程 ACTIVE 已支持状态与 DisableBigEmoji/NoSeqHint 命中链，但其余 Hook 尚未接入命中证据；多数模块仍显示已安装未确认命中。
5. 配置依赖策略已接入诊断/预设/导入，但配置迁移、BackupManager schema 升级与完整预设 UI 未完成。
6. Updater 强制要求摘要和固定发布证书；旧 Release 缺摘要会拒绝更新，这是安全策略预期，需要发布侧提供摘要文件。
7. Lint 仍有 179 warnings（SetTextI18n、UnusedResources、ApplySharedPref、私有 API 兼容等）；未清零。
8. 性能测试未执行，不得宣称启动/发送/滚动性能提升。
9. 文档部分历史文件（README/PUBLISHING/DEVELOPMENT 等）仍存在版本漂移；新阶段文档为准。

## 6. 发布建议

**当前定位：工程基础阶段候选（internal candidate），不建议宣称旗舰版完整验收或正式发布。**

可交付/可评审：Round 2 安全回归、Prototype 1 已验收行为、Hook Runtime 状态模型、兼容性纯引擎、配置冲突纯策略、Updater 安全代码与 JVM 测试、Lint/Release 本地门禁、完整阶段文档。

正式发布前必须补齐：

1. ~~推送并验证真实 GitHub Hosted Runner CI~~：已完成（run 52336815658 success，head `7ba79bc`）；后续提交仍需重新观察 CI。
2. 真机验证 Updater 摘要/签名/安装器、Android 8–16 兼容矩阵、Runtime/UI 行为。
3. 真机验证 NoSeq 提示与精确未读的高频/布局/隐藏优先级，再决定后续 TIM 功能；未真机验证前不计入完成。
4. 继续把运行时命中/解析/UNSUPPORTED 证据接入其余关键 Hook，并补齐多进程/历史事件 UI 可信度测试；配置冲突策略已接入诊断/预设/导入，仍待导入解析器级迁移。
5. 清理关键 Lint warnings / 补齐性能测量与稳定性回归。
