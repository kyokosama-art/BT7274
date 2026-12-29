# BT7274 稳定性测试报告（Flagship Evolution 当前快照）

> 记录时间：2026-12-29；环境：Windows 11，JDK 17，Android SDK 35，Gradle 8.11.1（隔离 `GRADLE_USER_HOME`）；真机 Xiaomi 25102RKBEC / Android 17 / API 37 / LSPosed 2.2.3。
> 未执行/未连接真机的项目明确标为“未验证”；不伪造设备日志、CI 结果或性能数据。

## 1. 已实际执行

| 检查 | 命令 | 结果 | 日志 |
|---|---|---|---|
| JVM 单元测试 | `./gradlew :app:testReleaseUnitTest :app:assembleRelease --rerun-tasks` | BUILD SUCCESSFUL；99 tests / 0 failures / 0 errors / 0 skipped | `work/round3/release_530_test_build.log` 与测试 XML（15 个文件） |
| Android Lint | `./gradlew :app:lintRelease` | BUILD SUCCESSFUL；0 errors / 184 warnings | `work/round3/release_530_lint.log` |
| Release 构建 | `./gradlew :app:assembleRelease` | BUILD SUCCESSFUL；生成 unsigned APK，SHA-256 `46695C1B...` | `work/round3/release_530_test_build.log` |

本轮新增/修改测试覆盖：

- `HookRuntimeRegistryTest`（6）：状态机、INSTALLED≠ACTIVE、DEGRADED/FAILED/UNSUPPORTED/DISABLED、异常记录、8 线程并发命中计数。
- `UpdaterSecurityTest`（8）：SHA-256 归一化/文件计算、checksums 解析、HTTPS/白名单、重定向解析、APK 大小边界、locale 无关格式化、固定发布证书指纹格式。
- `TimCompatibilityTest`（5）：官方 TIM 4.1.0/4050 + 官方签名 SUPPORTED；错误包名/低 SDK/其它版本 UNSUPPORTED；版本匹配但签名未验证 PARTIAL；功能评估。
- `ConfigCompatibilityTest`（7）：依赖缺失 BLOCKED/VERIFIED；潜在冲突仅提示；组合评估；`enforceDependencies` 只关闭违例子项并链式收敛。
- `NoSeqHintPolicyTest`（3）：启用且 sendStatus==3 才显示；关闭不显示；其它状态不误报。
- `FeatureRegistrySanityTest`（6）：37 模块/45 开关唯一、分类与双向引用、依赖存在且无环、默认关闭项/HIGH 风险默认关闭、standaloneEntry 契约。
- `ExactUnreadCountPolicyTest`（4）：>99 精确文本、关闭保持、≤99 不变、上限提升开关。
- `SystemEmojiPolicyTest`（2）：关闭保持原映射、开启返回 `-1` 系统字形 fallback。
- 既有 `security.*` 49 项与 `DisableBigEmojiPolicyTest` 9 项全部回归通过。

### Android 17 真机补充（2026-12-29）

- 提交 `a49284a` 修复 Android 17 / LSPosed 新管理器偏好重定向：ConfigProvider 新增受同一认证策略保护的只读 `config` 方法，`HookEntry` 在 `Application.attachBaseContext` 后同步完整布尔快照再安装 Hook。
- 真机结果：`providerConfig=true`；TIM 加载快照 41/44（`disableBigEmoji`/`noSeqHint`/`exactUnreadCount` 都为 true）；三个新模块 INSTALLED；`exact_unread_count` ACTIVE，TIM 首页会话徽标显示 `1356`、`561`、`835` 等完整整数，底栏隐藏优先成立。
- 代理侧未触发 `no_seq_hint` 的 `sendStatus==3` 场景；用户已自行完成该场景的提示测试并明确不再由代理复测。Updater 真机已从 5.2.0/38 通过 GitHub Release v5.3.0 升级到 5.3.0/39（InstallerX、摘要/证书校验通过）；BT7274 冷启动 5 次平均 265ms（248–279ms），单次 PSS 约 89.5MiB。详见 `docs/testing/DEVICE_VERIFICATION_2026-12-29.md`。

## 2. 静态审查结果（不等同动态验证）

- `HookRuntimeRegistry` 使用 `ConcurrentHashMap.compute` 原子更新；每次状态只复制小对象，无磁盘/网络/新线程。
- `Telemetry.runHook` 接入生命周期；`reportMiss` 降级；未更改 Round 2 校验器允许的状态集合、Provider 认证或限频协议。
- `GitHubUpdater` 变为强制 HTTPS + GitHub 域名白名单 + 逐跳重定向校验 + 响应/APK 大小上限 + 强制 SHA-256 + 包名/版本/签名一致性校验；缺失摘要拒绝更新。
- 未发现对 Prototype 1 已验收实现的行为修改（仍为 afterHook + 原 true 门控 + 发送上下文）。

## 3. 未执行项目（必须明确）

1. **Hosted Runner**：`v5.3.0` 前的 Android 17 配置修复与文档 run 已通过；最终 `release: prepare v5.3.0` 的 [run 52357229701](https://github.com/kyokosama-art/BT7274/actions/runs/52357229701)（head `fa3f1df`）结论 **success**，JVM 测试计数为 **99**，unsigned Release 构建、APK 检查、Lint 全部通过。该结果只覆盖只读 unsigned CI，不包含自动签名发布或真机测试。
2. **真机**：Android 17 已完成运行时验证（Provider 配置同步、精确未读、底栏隐藏优先）、NoSeq 真实 status=3 用户验证、Updater 从 5.2.0/38 升级到 5.3.0/39、冷启动与内存基线；Android 8–16、多 ROM 与长时稳定性未验证。Prototype 1 的真机验收由用户确认，不在本轮重测。
3. **Android 8–16 兼容矩阵**：未逐版本实机/模拟器执行。
4. **性能测试**：已取得 BT7274 冷启动 5 次（平均 265ms）和单次内存快照（PSS 约 89.5MiB）；未测 TIM 冷启动、Hook 安装耗时、消息发送耗时、滚动 FPS、CPU、长时间驻留与 Android 8–16 对比。
5. **Updater 真机安装流程**：Android 17 已通过 GitHub Release `v5.3.0` 的摘要/digest、固定证书、下载与 InstallerX 安装确认；未验证 Android 8–16 签名读取分支与多厂商安装器。
6. **配置预设/迁移 UI**：本轮仅实现配置依赖/冲突纯策略与测试；未接入完整 UI/迁移流程，需标为后续工作。
7. **TIM 新功能**：精确未读在 Android 17 的已核实 QUIBadge/widget.b.a 路径由代理真机通过；NoSeq 真实 status=3 按用户确认记为已验证（代理侧仅有安装证据，不复测）；其余候选未实现/未验证。

## 4. 结论

当前可验证的工程稳定性结论仅限：

- 99 项 JVM 测试全部通过（最终复跑）；
- Release Lint 无 error（184 warnings 基线）；
- Release unsigned 构建成功；
- 新增 Runtime/Updater/兼容/配置策略的纯逻辑测试通过。
- Android 17 真机：官方 TIM 识别、Provider 配置同步、精确未读 ACTIVE 与完整徽标、底栏隐藏优先通过；NoSeq 真实 status=3 由用户自行验证；Updater 真机升级成功；BT7274 冷启动平均 265ms。

不能据此宣称：所有 Android 版本兼容、全部 Hook 已实际命中、滚动/长时性能已测量或所有阶段 D 新 TIM 功能均已真机通过。后续必须按 `docs/testing/COMPATIBILITY_MATRIX.md` 与 `docs/testing/REGRESSION_TEST_PLAN.md` 补齐 Android 8–16、长时性能、D-03/D-04/D-05 等证据。
