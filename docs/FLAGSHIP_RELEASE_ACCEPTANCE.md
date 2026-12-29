# BT7274 Flagship Evolution — 整合验收报告

> 基线：`round3/engineering-excellence`，包含 Android 17 配置修复 `a49284a`、TDesign 图标、D-07 原型与 README/真机记录等提交，最终版本以 `v5.3.0` tag 为准。
> 发布版本 `5.3.0` / `versionCode 39`；已推送分支到 `origin/round3/engineering-excellence`，正式 Release 见 GitHub Releases（未合并 `main`）。
> 本报告严格区分“已实现/已本地验证/已真机验证”与“设计/待实现/未验证”；真机细节见 [`DEVICE_VERIFICATION_2026-12-29.md`](testing/DEVICE_VERIFICATION_2026-12-29.md)。

## 1. 最终版本与产物

- 分支：`round3/engineering-excellence`
- 应用：`com.bt7274`，5.3.0 / 39，minSdk 26，compileSdk 35，targetSdk 34。
- Release unsigned APK：`app/build/outputs/apk/release/app-release-unsigned.apk`
- 大小：1,404,537 字节（5.3.0 正式版候选，含 TDesign Icons 与 D-07 默认关闭原型）
- SHA-256：`46695C1BB2837D49EE2979B5780D48689928A7AE2221E747B8CAEDAB8E0584C2`
  - aapt：`package='com.bt7274' versionCode='39' versionName='5.3.0'`，minSdk 26，targetSdk 34
  - `apksigner verify`：按预期失败（`DOES NOT VERIFY`，无 MANIFEST.MF），确认是 unsigned 验证包
- 正式发布 APK（同签名，GitHub Release `v5.3.0` 资产）：`work/round3/release_v5.3.0/BT7274-v5.3.0.apk`（本地准备/已上传）
- 大小：1,420,952 字节
- SHA-256：`0BF4C409476B35AD140AD28A83E6699B8457F55ECCA1CF7CA2DA590A99216CE8`
  - 单签名者 `CN=kyokosama, OU=BT7274, O=kyokosama, C=CN`，证书 SHA-256 `9ac4b32d1b4d3dc93d822767d5ed9c5aee9bfc61e1aab49fc92f608043899498`
  - `apksigner verify`：Verifies；v1=false，v2=true，v3=true，单签名者
- 发布附件 `SHA256SUMS.txt`：`0bf4c409476b35ad140ad28a83e6699b8457f55ecca1cf7ca2da590a99216ce8  BT7274-v5.3.0.apk`

> Android 17 真机功能验证使用的是图标替换前的 `work/round3/flagship_release_signed_devicefix.apk`（SHA-256 `CF16C0E4...`，记录见 `docs/testing/DEVICE_VERIFICATION_2026-12-29.md`）；`flagship_release_signed_tdesign.apk` / `flagship_release_signed_systememoji.apk` 保留为分阶段产物；正式资产为 `v5.3.0` 的 `BT7274-v5.3.0.apk`。

## 2. 保护边界核对

- Round 2 `security.*` 49 项 JVM 测试全部通过；ConfigProvider 的身份/UID/官方 TIM 签名认证、Payload Validator、限频、三态报告协议保持原逻辑，`bool` 仍被移除。Android 17 真机发现新管理器偏好重定向导致 TIM 读不到用户开关，因此新增经同一认证策略保护的只读 `config` 方法（返回 45 个已知布尔开关），并更新 `ProviderAccessPolicyTest` 覆盖四方法白名单；未向未知调用方开放。
- `QUERY_ALL_PACKAGES` 保留，仅加范围最小、带理由注释的 Lint 抑制。
- 未删除/弱化 `makeWorldReadable()` 与 XSharedPreferences 回退逻辑；新增 Provider 完整快照校验并仅在完整时应用。
- 未修改 Gradle 依赖、Android SDK/minSdk/targetSdk、包名、Xposed 技术路线、Manifest Provider/权限安全边界。
- Prototype 1「关闭大号 Emoji」保持已验证实现（afterHook + 原 true 门控 + 发送上下文）；按任务书记录为用户真机验收通过，不重新标记待验证。
- 未修改其它 Hook 类的功能行为。`HookEntry` 为修复 Android 17 配置读取，把模块安装延后到 `Application.attachBaseContext` 后先同步 Provider 配置再安装；这是真机发现并验证的修复。

## 3. 各阶段完成度

### 阶段 A：工程质量与 CI —— 本地与 GitHub Hosted Runner 均通过

- 修复 `lintRelease` 唯一 error（`QueryAllPackagesPermission` 定向抑制），本地 `lintRelease` BUILD SUCCESSFUL：**0 errors / 184 warnings**。
- CI 工作流已核对，`EXPECTED_JVM_TESTS` 更新为实际 **99**；保留测试 XML 总数/失败/跳过断言、unsigned APK 检查、Lint、artifact 保留策略。
- CI 增加拒绝跟踪签名密钥/`local.properties`/APK 的检查；`.gitignore` 增加 `*.jks`、`*.keystore`、`keystore.properties`。
- 建立 `docs/engineering/QUALITY_BASELINE.md`。
- **Hosted Runner 已通过**：分支已推送至 `origin/round3/engineering-excellence`；[run 52336815658](https://github.com/kyokosama-art/BT7274/actions/runs/52336815658)（head `7ba79bc`）结论 success。随后工作流升级到 Node24 兼容主版本（checkout v7、setup-java v6、setup-gradle v5、upload-artifact v7，setup-android 保持 v4），[run 52338712076](https://github.com/kyokosama-art/BT7274/actions/runs/52338712076)（head `2443b5d`）再次成功，且页面无 Node.js 20 弃用告警。Android 17 配置修复提交 `a49284a` 的 [run 52345450317](https://github.com/kyokosama-art/BT7274/actions/runs/52345450317) 与验收文档提交 `f9b7439` 的 [run 52346472807](https://github.com/kyokosama-art/BT7274/actions/runs/52346472807) 均结论 success；JVM 测试/计数（97）、unsigned Release、APK 检查、Lint 全通过并上传 artifact。CI 仍只覆盖只读 unsigned 验证，不含正式签名发布或真机。

### 阶段 B：Hook Runtime —— 核心框架与首条跨进程 ACTIVE 链路落地，逐 Hook 接入未完成

- 新增 `runtime/HookRuntime.kt`：9 状态生命周期、`HookRuntimeState`、线程安全 `HookRuntimeRegistry`；6 项 JVM 测试通过。
- `Telemetry.runHook`/`reportMiss` 接入安装生命周期、失败记录与 DEGRADED；遥测状态白名单只做严格扩展（新增 ACTIVE/DEGRADED/UNSUPPORTED），Round 2 身份认证/字段/限频逻辑不变。
- 新增 `Telemetry.noteHookHit()`/`reportUnsupported()`；`DisableBigEmojiHook`、`NoSeqHintHook` 与 `ExactUnreadCountHook` 已接入 `markResolved` 与首次真实命中上报 ACTIVE，形成跨进程命中证据链。
- Android 17 真机：Provider 配置同步后，`disable_big_emoji`/`no_seq_hint`/`exact_unread_count` 均上报 `INSTALLED`；`exact_unread_count` 实际命中并上报 `ACTIVE`；`no_seq_hint` 由用户另行真机验证真实 `sendStatus==3` 场景（用户明确无需代理复测）。
- UI `moduleHealth` 不再把 `INSTALLED` 显示“正常”，改为“已安装（未确认命中）”。
- 文档：`docs/architecture/HOOK_RUNTIME.md`。
- **未完成**：其余 Hook 的 `markResolved`/`recordHit`/`reportUnsupported` 接入；多进程/历史事件 UI 可信度测试；异步回调显式 moduleId 归属。

### 阶段 C：配置中心与冲突管理 —— 纯策略与文档落地，主链路集成待做

- 新增 `config/ConfigCompatibility.kt` 与 7 项 JVM 测试：依赖缺失 BLOCKED/VERIFIED、潜在冲突仅提示、组合评估、`enforceDependencies` 预设/导入归一化（只关子项、不自动开父项）。
- 新增 `FeatureRegistrySanityTest` 6 项契约测试：37 模块/45 开关唯一性、分类引用、双向引用、依赖存在/无环、当前默认关闭集合、HIGH 风险默认关闭、standaloneEntry 一致性。
- 文档：`docs/architecture/CONFIGURATION_SYSTEM.md`（34 模块/42 开关基线 + 新增 noSeqHint 说明；依赖/冲突等级、预设/迁移/回滚设计）。
- 已接入诊断页依赖检查、预设 `applyPreset` 与备份导入 `planBackup/applyBackup` 的防御性依赖归一化（子项父依赖缺失时自动关闭并在预览提示）；原有 42 key 未改名/删除，新增 `noSeqHint`/`exactUnreadCount`/`systemEmoji`（当前 37 模块/45 开关），3 个链接字符串不变。`BackupManager.parse` 本身仍只做 schema/字段白名单校验，迁移/自定义完整 UI 未实现。

### 阶段 D：TIM 深度逆向研究与功能扩展 —— 精确未读代理真机通过，NoSeq 用户已验证，D-07 默认关闭原型已实现

- 产出 `docs/research/TIM_FEATURE_RESEARCH_R2.md`（653 行）：前五评分 D-01 NoSeq 89.70、D-02 精确未读 76.90、D-07 强制系统 Emoji 76.30、D-03 消息复读 60.10、D-04 群聊信息增强 58.55。
- D-01 NoSeq 已实现默认关闭原型：`NoSeqHintHook` 仅对 `sendStatus==3` 在 `AIOBubbleMsgItemVB.Y1` after 追加本地 TextView，不改消息、不发请求；`NoSeqHintPolicyTest` 3 项通过；代理在 Android 17 真机确认 Hook 安装（`no_seq_hint`=INSTALLED）。**用户已自行测试真实 `sendStatus==3` 的提示布局/复用/视觉并确认无需代理复测，本报告按用户确认记录为“用户已验证”**；代理侧未提供额外截图细节。
- D-02 精确未读已实现默认关闭原型：`ExactUnreadCountHook` 在 `widget.b.a` before 提升上限、在 `QUIBadge.updateNum` after 对 >99 覆盖 `mText` 为完整整数；仅覆盖已核实的 QUIBadge/widget.b.a 路径，隐藏底栏 `HideFrameTabUnreadHook` 仍优先；`ExactUnreadCountPolicyTest` 4 项通过。Android 17 真机确认 `ACTIVE`，TIM 首页多维徽标显示完整整数（如 1356、561、835 等），`hideTabUnread=true` 时底栏仍不显示未读，隐藏优先成立；高频/裁切/其它路径仍未验证。
- D-07 强制系统 Emoji 已实现默认关闭原型：`SystemEmojiHook` 在 `EmotcationConstants.getSingleEmoji(I)I` 与 `getDoubleEmoji(II)I` before 返回 `-1`，使 `QQEmoticonSpanProcessor` 走系统字形 fallback；不改输入文本/消息/资源，不发请求。`SystemEmojiPolicyTest` 2 项通过；代理真机视觉/字体/输入法/性能矩阵尚未验证，详见 `docs/research/PROTOTYPE3_SYSTEM_EMOJI.md`。
- 动态证据口径：D-02 在 Android 17 / TIM 4.1.0(4050) 的已核实 QUIBadge 路径真机通过；D-01 仅安装；其余候选未实现/未验证。
- 明确拒绝高风险的未验证路线；Prototype 1 不重复开发。
- **结论**：阶段 D 完成研究、NoSeq/精确未读/D-07 三个默认关闭原型与 JVM 策略测试；精确未读获得 Android 17 代理真机通过证据；NoSeq 按用户确认已由用户完成真实 status=3 的真机验证（代理不再复测）；D-07 仅完成代码与构建验证；其余候选未实现，不能把阶段 D 计为全部完成。

### 阶段 E：TIM 多版本兼容引擎 —— 纯引擎/检测器落地，安装门禁/报告 UI 未接

- 新增 `compat/TimCompatibility.kt`：官方 TIM 4.1.0/4050 + 官方单签名才 SUPPORTED；同版本未知签名 PARTIAL；其它版本 UNSUPPORTED；5 项 JVM 测试。
- 新增 `compat/TimEnvironmentDetector.kt`：读取包信息/签名，异常 fail-closed。
- 首页目标卡与诊断页 `runDiagnosis()` 已接入兼容判定，替换原先 versionName/versionCode OR 误判；诊断页新增配置依赖检查。
- Android 17 真机实际显示“TIM 4.1.0/4050 + 官方签名已核验 / 目标已验证”，兼容引擎对官方签名 TIM 的判定通过。
- 文档：`docs/architecture/TIM_COMPATIBILITY_ENGINE.md`。
- **未完成**：HookEntry 尚未按版本/签名门禁；逐 Hook 目标规格/多版本适配器矩阵、兼容报告独立 UI/遥测仍为设计/后续。

### 阶段 F：UI 2.0 —— 增量改进与规范完成，完整体验仍有后续

- 首页目标卡与指标已接入兼容引擎；指标新增环境行（BT7274/Android release/API/TIM）与兼容行；Hook 健康状态支持运行中/已安装未确认/部分可用/不支持并区分安装与命中。
- 诊断页已接入兼容引擎与配置依赖检查；已为返回键/开关补充 contentDescription、装饰图标标记为无障碍忽略；文档：`docs/design/BT7274_UI2_DESIGN_SPEC.md`（页面结构、组件/颜色/状态规范、无障碍/性能审计、渐进模块化建议）。
- 应用内 27 个基础 `res/drawable/ic_*.xml` 已统一替换为 TDesign Icons（`tdesign-icons-svg@0.4.8`，MIT）24px SVG 转换的 Android VectorDrawable，并新增 5 个底部导航选中 filled 版本（共 32 个）；未选中用 outline/描边、选中用 filled/填充，由 `MainActivity.buildBottomNavigation()` 与 `updateNavigationSelection()` 切换 drawable。映射、许可与转换说明见 `NOTICE.md`，图标规范见 `docs/ui2/01-design-spec.md`。
- **未完成**：8 类功能中心重构、诊断中心完整 8 项、个性化卡片布局/预设、完整 TalkBack 走查/其它纯图标控件标签、真机 UI 回归/截图基线；未整体重写 MainActivity。

### 阶段 G：Updater 与安全发布 —— 真机更新链路通过，v5.3.0 已发布

- 新增 `update/UpdaterSecurity.kt` 与 8 项 JVM 测试：SHA-256、checksum 解析、HTTPS/GitHub host 白名单、逐跳重定向、大小边界、locale 无关格式化、固定发布证书格式。
- `GitHubUpdater`：安全连接、响应/APK 上限、强制 SHA-256（`digest` 或 checksum 附件）、版本/包名/固定发布证书校验；失败清理 `.part`。
- `MainActivity`：缺摘要的 Release 拒绝更新；下载/校验传入摘要；不进入安装器。
- 文档：`docs/engineering/RELEASE_PIPELINE.md`（顶部已更新实际实现状态）。
- **已发布**：[BT7274 v5.3.0](https://github.com/kyokosama-art/BT7274/releases/tag/v5.3.0) 为 GitHub 正式（Latest）Release，tag `fa3f1df`，资产 `BT7274-v5.3.0.apk`（`0bf4c409...`）与 `SHA256SUMS.txt`。
- **Android 17 真机更新已通过**：设备从 `5.2.0 / 38` 经 GitHub Release `v5.3.0` 下载/摘要与固定证书校验，弹出系统“打开 InstallerX Revived”确认，允许后安装成功，`dumpsys package` 确认 `5.3.0 / 39`；应用重启显示“更新日志 · v5.3.0”。
- **未完成**：Android 8–16 真机矩阵、不同 ROM/LSPosed 版本、长时间性能稳定性；正式签名发布仍为本地签名后人工发布，未接入自动签名 job。

### 阶段 H：兼容性、稳定性与自动化测试 —— 本地/Android 17/性能基线已记录，Android 8–16 未测

- 产出 `docs/testing/COMPATIBILITY_MATRIX.md`、`REGRESSION_TEST_PLAN.md`、`STABILITY_TEST_REPORT.md`。
- 实际执行：99 JVM 测试全过、lintRelease 0 errors / 184 warnings、Release unsigned 构建成功。
- **Android 17 真机已验证**：官方 TIM 签名/版本识别、Provider 配置同步、精确未读 ACTIVE 与首页徽标完整整数、底栏隐藏优先级；NoSeq 按用户确认已完成真实 status=3 测试；Updater 从 5.2.0/38 升级到 5.3.0/39；冷启动 5 次平均 265ms（248–279ms），BT7274 PSS 约 89.5 MiB；详见 [`DEVICE_VERIFICATION_2026-12-29.md`](testing/DEVICE_VERIFICATION_2026-12-29.md)。
- **未完成/未验证**：Android 8–16 真机矩阵、LSPosed 多版本、长时间稳定性/滚动 FPS、D-03/D-04/D-05 等其余 TIM 候选。

## 4. 质量与兼容性摘要

| 项目 | 实际结果 |
|---|---|
| JVM 测试 | 99 tests / 0 failures / 0 errors / 0 skipped（15 个测试类） |
| Round 2 安全回归 | 49 项全部通过（未改协议） |
| 本轮新增测试 | 41 项：compat 5、config 7、FeatureRegistry 契约 6、runtime 6、updater 8、NoSeq 3、精确未读 4、SystemEmoji 2；Prototype1 原有 9 项保留并回归通过 |
| Android Lint | `lintRelease` BUILD SUCCESSFUL；0 errors / 184 warnings |
| Release 构建 | BUILD SUCCESSFUL；unsigned APK 生成 |
| unsigned APK 验证 | 包名/versionCode/versionName/minSdk/targetSdk 正确；apksigner 预期 `DOES NOT VERIFY` |
| Hosted Runner | **通过**：代码修复 [run 52345450317](https://github.com/kyokosama-art/BT7274/actions/runs/52345450317)（head `a49284a`）与文档 [run 52346472807](https://github.com/kyokosama-art/BT7274/actions/runs/52346472807)（head `f9b7439`）均 success；只覆盖只读 unsigned CI |
| 真机（Android 17 / API 37） | **通过关键路径**：官方 TIM 兼容判定、Provider 配置同步、精确未读 ACTIVE/完整徽标、底栏隐藏优先、NoSeq 用户已验证；Updater 已从 5.2.0/38 成功升级至 5.3.0/39；冷启动平均 265ms、BT7274 PSS 约 89.5MiB（单设备基线） |
| 真机（Android 8–16 / 多 ROM / 长时稳定性 / 滚动 FPS） | **未验证**（仅一台 Android 17 设备，SDK 无 system-images） |

## 5. 已知问题 / 未验证事项

1. Hosted GitHub Actions 已验证通过（2026-12-29 多个 run）；`v5.3.0` GitHub Release 已通过浏览器人工发布（tag `fa3f1df`、APK 与 SHA256SUMS.txt，asset digest 与本地 SHA-256 一致）；自动签名发布 job 仍未实现。
2. Android 17 真机已验证兼容判定、Provider 配置同步、精确未读 ACTIVE/完整徽标与底栏隐藏优先；NoSeq 真实 status=3 由用户验证；Updater 已真机从 5.2.0/38 升级至 5.3.0/39；Android 8–16、多 ROM、LSPosed 多版本仍未验证。
3. 阶段 D NoSeq（D-01）已实现默认关闭原型并通过 JVM 策略测试，真实 status=3 场景按用户确认记为已验证（代理不再复测）；精确未读（D-02）在 Android 17 的 QUIBadge/widget.b.a 路径代理真机通过，但高频、超长数字裁切、其它路径仍待验证。
4. 跨进程 ACTIVE 已支持状态与 DisableBigEmoji/NoSeqHint/ExactUnreadCount 命中链；其余 Hook 尚未接入命中证据，多数模块仍显示已安装未确认命中。
5. 配置依赖策略已接入诊断/预设/导入，但配置迁移、BackupManager schema 升级与完整预设 UI 未完成。Android 17 上 Provider 必须可用：安装/更新后若从未打开过 BT7274，TIM 首次重启会得到 `Unknown authority com.bt7274.config` 并回落旧路径/默认值；打开一次 App 后同步成功。
6. Updater 强制要求摘要和固定发布证书；旧 Release 缺摘要会拒绝更新，这是安全策略预期，需要发布侧提供摘要文件；v5.3.0 的真机下载/安装流程已验证。
7. Lint 仍有 184 warnings（SetTextI18n、UnusedResources、ApplySharedPref、私有 API 兼容等）；未清零。
8. 性能仅有 Android 17 单设备基线（BT7274 冷启动 5 次平均 265ms、单次内存快照）；未做 Android 8–16 对比、滚动 FPS、Hook 安装耗时或长时驻留。
9. 文档部分历史文件（README/PUBLISHING/DEVELOPMENT 等）仍存在版本漂移；新阶段文档为准。

## 6. 发布建议

**当前定位：v5.3.0 已作为 GitHub 正式 Release 发布；发布后继续补齐 Android 8–16 矩阵、长时性能与其余 TIM 候选。**

可交付/可评审：Round 2 安全回归、Prototype 1 已验收行为、Hook Runtime 状态模型、兼容性纯引擎、配置冲突纯策略、Updater 安全代码与 JVM 测试、Lint/Release 本地门禁、完整阶段文档。

发布后继续补齐：

1. ~~推送并验证真实 GitHub Hosted Runner CI~~：已完成（run 52336815658 success，head `7ba79bc`）；后续提交仍需重新观察 CI。
2. ~~真机验证 Updater 摘要/签名/安装器~~：已完成（Android 17，从 5.2.0/38 升级到 5.3.0/39）；继续补 Android 8–16 兼容矩阵、长时间/滚动性能。
3. NoSeq 真实 `sendStatus==3` 的布局/复用/视觉已由用户自行验证，代理不再复测；精确未读已做 Android 17 路径验证，继续补高频/长数字裁切/其它路径后再决定后续 TIM 功能。
4. 继续把运行时命中/解析/UNSUPPORTED 证据接入其余关键 Hook，并补齐多进程/历史事件 UI 可信度测试；配置冲突策略已接入诊断/预设/导入，仍待导入解析器级迁移。
5. 清理关键 Lint warnings / 补齐性能测量与稳定性回归。
