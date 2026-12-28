# BT7274 回归测试计划（Flagship Evolution）

> 目标：每次候选发布前用可重复步骤确认功能、配置、安全协议和构建产物。未执行项目不得写成通过。
> 已有自动化：JVM 单元测试、Android Lint（release）、Release 构建、CI 工作流（Hosted Runner 已在 run 52336815658 / 52338712076 / 52345450317 / 52346472807 验证通过，只读 unsigned CI）。

## 1. 自动化门禁（每次改动/发布候选）

| 编号 | 项目 | 命令/入口 | 通过标准 | 当前状态 |
|---|---|---|---|---|
| A1 | JVM 单元测试 | `./gradlew :app:testReleaseUnitTest --rerun-tasks` | 全部 tests/failures/errors/skipped 为 0；总数与 CI `EXPECTED_JVM_TESTS` 一致（当前 97） | 本地通过（97/0/0/0） |
| A2 | Release Lint | `./gradlew :app:lintRelease` | BUILD SUCCESSFUL，0 errors；warnings 对照质量基线 | 本地通过（0 errors / 178 warnings） |
| A3 | Release 构建 | `./gradlew :app:assembleRelease` | 生成 `app-release-unsigned.apk`；大小/包名/版本检查通过 | 本地通过 |
| A4 | 未签名验证 | CI `apksigner verify` 预期失败 `DOES NOT VERIFY` | 仅验证 CI unsigned 产物；不是发布签名验证 | 本地脚本逻辑已读；Hosted 未验证 |
| A5 | 安全协议回归 | `com.bt7274.security.*` 测试（49 项） | Round 2 身份/Payload/三态/时钟/URL/限频全部通过 | 本地通过 |
| A6 | Updater 纯策略 | `UpdaterSecurityTest`（8 项） | 摘要/校验和/HTTPS/重定向/大小边界/固定指纹格式通过 | 本地通过；Android 签名/安装器未验证 |
| A7 | Runtime 状态机 | `HookRuntimeRegistryTest`（6 项） | INSTALLED≠ACTIVE、DEGRADED/FAILED、并发计数通过 | 本地通过 |
| A8 | 兼容性判定 | `TimCompatibilityTest`（5 项） | 官方环境 SUPPORTED；未知版本 UNSUPPORTED；未知签名 PARTIAL | 本地通过 |
| A9 | 配置依赖/冲突 | `ConfigCompatibilityTest`（7 项） | 必需依赖 BLOCKED、潜在冲突仅提示、enforceDependencies 归一化 | 本地通过；预设/诊断已接依赖归一化，导入/BackupManager 未接 |
| A10 | Prototype 1 | `DisableBigEmojiPolicyTest`（9 项） | 原值门控、上下文隔离、嵌套/线程/异常清理通过 | 本地通过；用户已验收真机行为 |
| A11 | NoSeq 提示策略 | `NoSeqHintPolicyTest`（3 项） | 仅 sendStatus==3 展示、关闭与其它状态不展示 | 本地通过；代理 Android 17 确认为 INSTALLED；真实 status=3 布局/复用/视觉由用户自行测试确认，代理不再复测 |
| A12 | 注册表契约 | `FeatureRegistrySanityTest`（6 项） | 36/44 计数、id/key 唯一、分类/引用/依赖/默认值/standalone 契约 | 本地通过 |
| A13 | 精确未读策略 | `ExactUnreadCountPolicyTest`（4 项） | >99 精确文本、关闭保持、≤99 不变、上限提升 | 本地通过；Android 17 真机 ACTIVE，首页徽标 1356/561/835 等完整整数，底栏隐藏优先通过；高频/裁切/其它路径未验证 |

## 2. 配置与迁移回归（真机/集成）

1. 首次安装默认配置：全部默认值不变，`disableBigEmoji=false`，不自动启用新功能。
2. 全部功能关闭：TIM 无新增崩溃；Hook 不安装/不生效；Updater 仍可手动检查但缺摘要拒绝下载。
3. 单独启用每个功能：逐模块报告与 36 模块注册表一致；失败只影响该模块。
4. 多功能组合：`FeatureRegistry` 依赖关系、`hideTabUnread` 与未来精确未读功能、防撤回/多选撤回、链接规则等。
5. 配置导入/导出：`BackupManager` schema=1 白名单；未知 key/错误类型拒绝或跳过；不改既有 prefs。
6. 配置异常：损坏 JSON、缺字段、超大值、WALL/elapsed 时钟跳变、Provider 不可用；TIM 不得崩溃。
7. TIM 升级/降级：`TimCompatibilityEngine` 对未知版不宣称支持；逐个 Hook 失效隔离。
8. 模块更新/卸载：重启 TIM 后无残留 Hook 崩溃；Updater 签名/摘要校验拒绝错误包。
9. 预设/冲突（设计后续）：应用预设必须先显示依赖/冲突；POTENTIAL 不强制禁用；CONFLICT/BLOCKED 需明确证据。
10. Android 17 / LSPosed 新管理器偏好重定向：打开 BT7274 后重启 TIM，`providerConfig=true` 且 `applied` 快照为 41/44；确认 `disableBigEmoji`/`noSeqHint`/`exactUnreadCount` 均被 TIM 读取。若安装/更新后从未启动 BT7274，Provider 可能为 stopped，此时应回落旧路径/默认值并在启动 App 后恢复。

## 3. Updater 回归（真机与夹具）

- 正常：HTTPS 安全的 GitHub Release + asset `digest`/`SHA256SUMS` + 正确签名/版本 → 下载并安装器可启动。
- 缺失摘要：Release 无 digest 且无 checksum 附件 → 拒绝下载/安装，提示清楚。
- 摘要不匹配：修改 APK 任一字节 → 下载后校验失败、`.part` 清理、不进入安装器。
- 签名不匹配：用不同证书签名但包名/版本相同 → 拒绝安装。
- 版本异常：versionCode 不高于当前或 versionName 不匹配 → 拒绝。
- 大小异常：Content-Length/实际流超过 100 MiB → 中断并清理。
- 重定向异常：http 降级、非 GitHub 白名单 host、超过 5 跳 → 拒绝。
- 安装器流程：未知来源授权、返回继续安装、系统安装失败恢复。
- API 26–27 与 28+ 的签名读取分支。

## 4. Runtime/诊断回归

- 正常安装：显示“已安装（未确认命中）”，不显示“正常/已生效”。
- 命中证据接入后：只有真实命中才显示 ACTIVE；MISS 使 DEGRADED；ERROR 使 FAILED。
- 配置关闭：不安装，状态不应误报 ERROR。
- 目标类/方法缺失：Telemetry ERROR；Runtime FAILED；不阻塞其它模块。
- 多进程：区分 proc；不把其他进程历史 `INSTALLED` 冒充当前进程 ACTIVE。
- 清空事件不删独立 changes/applied（既有行为回归）。

## 5. Prototype 1 回归（不得退化）

- 功能关闭：普通发送大号 Emoji 保持原生。
- 功能开启：仅普通发送中原 `t.b` 返回 true 的单个本地大号 Emoji 改为 false；普通 Emoji/Unicode/文本不变。
- 原返回 false 不改；原异常不吞。
- 草稿保存、转发、合并转发、转发评论、调试面板保持原生。
- 静音/复用线程/连续发送：ThreadLocal 上下文不泄漏；嵌套退出正确。
- 用户已完成真机验收，本计划用于后续变更的回归复测，不得重新将其标为待验证。

## 6. 执行记录

每次执行的命令、结果、日志位置记录在 `docs/testing/STABILITY_TEST_REPORT.md`、`docs/testing/DEVICE_VERIFICATION_2026-12-29.md` 或阶段报告中。真机缺失时只写“未验证”，不得用静态/JVM 结果代替。
