# BT7274 稳定性测试报告（Flagship Evolution 当前快照）

> 记录时间：2026-12-28；环境：Windows 11，JDK 17，Android SDK 35，Gradle 8.11.1（隔离 `GRADLE_USER_HOME`）。
> 未执行/未连接真机的项目明确标为“未验证”；不伪造设备日志、CI 结果或性能数据。

## 1. 已实际执行

| 检查 | 命令 | 结果 | 日志 |
|---|---|---|---|
| JVM 单元测试 | `./gradlew :app:testReleaseUnitTest --rerun-tasks` | BUILD SUCCESSFUL；97 tests / 0 failures / 0 errors / 0 skipped | `work/round3/flagship_final_test.log` |
| Android Lint | `./gradlew :app:lintRelease` | BUILD SUCCESSFUL；0 errors / 179 warnings | `work/round3/flagship_final_lint.log` |
| Release 构建 | `./gradlew :app:assembleRelease` | BUILD SUCCESSFUL；生成 unsigned APK | `work/round3/flagship_final_assembleRelease.log` |

本轮新增/修改测试覆盖：

- `HookRuntimeRegistryTest`（6）：状态机、INSTALLED≠ACTIVE、DEGRADED/FAILED/UNSUPPORTED/DISABLED、异常记录、8 线程并发命中计数。
- `UpdaterSecurityTest`（8）：SHA-256 归一化/文件计算、checksums 解析、HTTPS/白名单、重定向解析、APK 大小边界、locale 无关格式化、固定发布证书指纹格式。
- `TimCompatibilityTest`（5）：官方 TIM 4.1.0/4050 + 官方签名 SUPPORTED；错误包名/低 SDK/其它版本 UNSUPPORTED；版本匹配但签名未验证 PARTIAL；功能评估。
- `ConfigCompatibilityTest`（7）：依赖缺失 BLOCKED/VERIFIED；潜在冲突仅提示；组合评估；`enforceDependencies` 只关闭违例子项并链式收敛。
- `NoSeqHintPolicyTest`（3）：启用且 sendStatus==3 才显示；关闭不显示；其它状态不误报。
- `FeatureRegistrySanityTest`（6）：36 模块/44 开关唯一、分类与双向引用、依赖存在且无环、默认关闭项/HIGH 风险默认关闭、standaloneEntry 契约。
- `ExactUnreadCountPolicyTest`（4）：>99 精确文本、关闭保持、≤99 不变、上限提升开关。
- 既有 `security.*` 49 项与 `DisableBigEmojiPolicyTest` 9 项全部回归通过。

## 2. 静态审查结果（不等同动态验证）

- `HookRuntimeRegistry` 使用 `ConcurrentHashMap.compute` 原子更新；每次状态只复制小对象，无磁盘/网络/新线程。
- `Telemetry.runHook` 接入生命周期；`reportMiss` 降级；未更改 Round 2 校验器允许的状态集合、Provider 认证或限频协议。
- `GitHubUpdater` 变为强制 HTTPS + GitHub 域名白名单 + 逐跳重定向校验 + 响应/APK 大小上限 + 强制 SHA-256 + 包名/版本/签名一致性校验；缺失摘要拒绝更新。
- 未发现对 Prototype 1 已验收实现的行为修改（仍为 afterHook + 原 true 门控 + 发送上下文）。

## 3. 未执行项目（必须明确）

1. **Hosted Runner**：已通过 SSH origin 推送分支并实际运行 [run 52336815658](https://github.com/kyokosama-art/BT7274/actions/runs/52336815658)（head `7ba79bc`），结论 **success**。随后升级动作主版本（checkout v7、setup-java v6、setup-gradle v5、upload-artifact v7、setup-android v4），[run 52338712076](https://github.com/kyokosama-art/BT7274/actions/runs/52338712076)（head `2443b5d`）再次成功，且页面无 Node.js 20 弃用告警。JVM 测试/计数、unsigned Release 构建、APK 检查、Lint 全部通过并上传 artifact。该结果只覆盖只读 unsigned CI，不包含正式签名/Release 发布或真机测试。
2. **真机**：当前设备断开/不可用，本轮未取得新 Hook Runtime、Updater、TIM 发送/草稿/转发/调试面板运行日志。Prototype 1 的真机验收由用户确认，不在本轮重测。
3. **Android 8–16 兼容矩阵**：未逐版本实机/模拟器执行。
4. **性能测试**：未测 TIM 冷启动、Hook 安装耗时、消息发送耗时、滚动 FPS、内存/CPU、长时间运行；因此不宣称性能提升。
5. **Updater 真机安装流程**：未验证系统安装器、未知来源授权、签名读取 API 分支、真实 GitHub Release 摘要获取。
6. **配置预设/迁移 UI**：本轮仅实现配置依赖/冲突纯策略与测试；未接入完整 UI/迁移流程，需标为后续工作。
7. **TIM 新功能**：阶段 D R2 研究文档产出后按证据决定；未实现的候选不计入完成，不伪造真机命中。

## 4. 结论

当前可验证的工程稳定性结论仅限：

- 97 项 JVM 测试全部通过（最终复跑）；
- Release Lint 无 error（179 warnings 基线）；
- Release unsigned 构建成功；
- 新增 Runtime/Updater/兼容/配置策略的纯逻辑测试通过。

不能据此宣称：所有 Android 版本兼容、全部 Hook 已实际命中、Updater 已在真机安全安装成功、Hosted CI 已通过、性能已测量或阶段 D 新 TIM 功能已经实现。后续必须按 `docs/testing/COMPATIBILITY_MATRIX.md` 与 `REGRESSION_TEST_PLAN.md` 补齐真机和外部 Runner 证据。
