# BT7274 工程质量基线（Flagship Evolution）

> 记录时间：2026-12-28（Asia/Shanghai）；基线分支：`round3/engineering-excellence`，HEAD `41986259288e0fc63fc11bd661c5daa43c412a3b` 加当前工作区。
> 本文件只记录实际执行结果；未执行或外部条件阻塞的项目明确标注“未验证/未完成”。

## 1. 当前测试

### JVM 单元测试

- 执行：`./gradlew :app:testReleaseUnitTest --rerun-tasks`
- 结果：**BUILD SUCCESSFUL；97 tests / 0 failures / 0 errors / 0 skipped**。
- 14 个测试类：

| 测试类 | 数量 | 覆盖范围 |
|---|---:|---|
| `com.bt7274.compat.TimCompatibilityTest` | 5 | TIM 4.1.0/4050 官方环境识别、错误包名/旧 SDK/未知版本/签名未验证、功能兼容判定 |
| `com.bt7274.config.ConfigCompatibilityTest` | 7 | 必需依赖 BLOCKED/VERIFIED、潜在冲突仅提示、组合评估、依赖归一化与链式收敛 |
| `com.bt7274.hooks.DisableBigEmojiPolicyTest` | 9 | Prototype 1 发送上下文、原返回值门控、嵌套/线程隔离/异常清理 |
| `com.bt7274.hooks.NoSeqHintPolicyTest` | 3 | 仅 sendStatus==3 展示、关闭不展示、其它状态不误报 |
| `com.bt7274.hooks.ExactUnreadCountPolicyTest` | 4 | >99 精确文本、关闭保持、≤99 不变、上限提升开关 |
| `com.bt7274.runtime.HookRuntimeRegistryTest` | 6 | 生命周期、INSTALLED≠ACTIVE、MISS 降级、失败记录、并发命中 |
| `com.bt7274.security.*` | 49 | Round 2 身份认证、Payload 校验、三态协议、时钟跳变、URL 校验、限频（已验收回归） |
| `com.bt7274.ui.data.FeatureRegistrySanityTest` | 6 | 36/44 计数、id/key 唯一、分类/模块/开关双向引用、依赖存在且无环、默认关闭项、HIGH 风险默认关闭、standaloneEntry |
| `com.bt7274.update.UpdaterSecurityTest` | 8 | SHA-256、checksums、HTTPS/白名单/重定向、大小边界、格式化、固定发布证书指纹格式 |

统计以 `app/build/test-results/testReleaseUnitTest/TEST-*.xml` 实际合计为准。

### 未做的测试

- 无 `androidTest` instrumentation 测试。
- 无真机/模拟器自动化 UI 测试、性能测试、长时间稳定性测试。
- 本阶段新增的 Updater 摘要/签名校验尚无真机安装器与 Android 8–11 实机矩阵记录。
- Prototype 1 真机验证与验收由用户完成并确认通过；本文件不将其重新标记为待验证，也不伪造其测试日志。

## 2. 构建

- 执行：`./gradlew :app:assembleRelease`
- 结果：**BUILD SUCCESSFUL**；`app/build/outputs/apk/release/app-release-unsigned.apk` 生成。
- 版本：`versionCode=38`，`versionName=5.2.0`；本轮未擅自升级版本。
- 签名策略：CI 产物为 unsigned 验证包；本地测试签名包不进入 Git/不发布。

## 3. Lint 与静态检查

- 执行：`./gradlew :app:lintRelease`
- 结果：**BUILD SUCCESSFUL；0 errors，179 warnings**。
- 已关闭的唯一 error：`QueryAllPackagesPermission`。
  - 处理：`AndroidManifest.xml` 保留 `QUERY_ALL_PACKAGES`，仅在权限节点加 `tools:ignore="QueryAllPackagesPermission"`，并附注释说明 LinkRouter 需要解析用户自定义的任意目标包名，无法用静态 `<queries>` 穷举。
  - 审计依据：只做了定向抑制，没有删除权限或扩大/缩小安全边界。
- 剩余 179 warnings 为基线技术债，按问题类别分布（`lint-results-release.txt`）：
  - 大量 `SetTextI18n`（MainActivity 动态文本拼接）、`UnusedResources`、`ApplySharedPref`、`DiscouragedApi`/`PrivateApi`、图标/资源兼容等。
  - 其中 `SetWorldReadable`、`DiscouragedPrivateApi`、`PrivateApi`、`ExportedContentProvider` 属于 Round 2 已知/已评审的兼容性与安全边界，不为了清零警告贸然修改行为。
- 静态检查：当前 Gradle 工程未配置 ktlint/detekt/spotless；本轮未引入额外依赖，避免为了检查数量增加供应链风险。后续可将 ktlint/detekt 作为独立门禁评估。

## 4. CI 与 Hosted Runner

- `.github/workflows/android-ci.yml` 已包含：
  - checkout、JDK 17、Android SDK 35/build-tools 35；
  - Xposed stub 校验；
  - 强制重跑 JVM 测试并用 Python 校验 XML 总数/失败/错误/跳过；
  - unsigned Release 构建、APK 大小/包名/版本/未签名特征验证；
  - `lintRelease`；
  - 失败也上传日志/测试报告/Lint 报告/APK 的 artifact 策略。
- `EXPECTED_JVM_TESTS` 已从过期的 47 更新为当前实际值 **97**（后续若新增测试必须同步更新并复核）。
- **Hosted Runner 已实际运行并通过（2026-12-29 北京时间）**：
  - 已将 `round3/engineering-excellence` 推送到 `git@github.com:kyokosama-art/BT7274.git`，触发 `BT7274 Android CI`；
  - 运行 [52336815658](https://github.com/kyokosama-art/BT7274/actions/runs/52336815658)，head `7ba79bc834b7c37e035e43230db0d495ea3d27e1`，结论 **success**；
  - 最新工作流升级运行 [52338712076](https://github.com/kyokosama-art/BT7274/actions/runs/52338712076)，head `2443b5d5630a7d001a657ca9363f57a2572a7bea`，结论 **success**；19 个 job 步骤完成，页面无 Node.js 20 弃用告警；
  - JVM 测试、测试数量/结果校验、unsigned Release 构建、APK 检查、Lint 全部通过，artifact 已上传；
  - 首次运行曾因 `android-actions/setup-android@v3`（Node20 强制 Node24）失败，改用 `@v4` 后重跑通过；
  - 已将 GitHub Actions 依赖升级为 Node24 兼容主版本：`actions/checkout@v7`、`actions/setup-java@v6`、`gradle/actions/setup-gradle@v5`（保留 MIT 的 v5，不引入 v6 商业缓存组件）、`actions/upload-artifact@v7`、`android-actions/setup-android@v4`；
  - 该成功仅覆盖只读 unsigned CI，不包含正式签名、Release 发布或真机测试。

## 5. 已知技术债务

1. `MainActivity.kt` 仍为约 5,100 行单体；本阶段只做小范围 UI 文案/更新流程改动，不做整体重写。
2. 36 个 Hook 仅 `DisableBigEmojiHook`/`NoSeqHintHook`/`ExactUnreadCountHook` 接入了 `markResolved`/命中上报；其余 Hook 尚未逐一接入。遥测状态白名单已严格扩展 ACTIVE/DEGRADED/UNSUPPORTED，面板对仅有 INSTALLED 的模块仍显示“已安装（未确认命中）”。
3. Updater 旧 Release 若没有 SHA-256 digest/校验和附件会被安全策略拒绝自动更新；发布流程必须提供 `SHA256SUMS`/`<apk>.sha256` 或 GitHub asset digest。
4. Lint 179 warnings 未清零；本阶段仅消除 error 并锁定基线。
5. `makeWorldReadable()` / 反射路径兼容性仍需按审计建议在 Android 8–17 矩阵验证后另行收敛；本轮未删除。
6. 无真机动态自动化测试与性能测试；新增兼容、Updater、Runtime 模块目前以静态/纯 JVM 证据为主。
7. `docs/DEVELOPMENT.md`、`docs/PUBLISHING.md` 等旧文档仍有历史版本/架构漂移；新工程文档与本文件为准，后续按阶段整理。

## 6. 当前兼容性范围

- 最低 Android API 26（Android 8.0），compileSdk 35，targetSdk 34。
- 官方目标环境：TIM 4.1.0.4050 + 官方签名证书（`aa06629a...`）+ Android 8.0+ + LSPosed。
- 仅 TIM 4.1.0/4050 经过本项目验证；其它版本在兼容引擎中为 `UNSUPPORTED`，相同版本但签名未核验为 `PARTIAL`，不得宣称支持。
- Android 8–16 全版本、不同厂商 ROM、非 LSPosed 注入环境未验证。

## 7. 尚未验证事项

- Updater 在真实 GitHub Release 上的摘要获取、重定向、签名比对、系统安装器/未知应用权限流程。
- Android 8–16 的签名读取分支（API 26–27 GET_SIGNATURES vs 28+ GET_SIGNING_CERTIFICATES）。
- Hook Runtime 其余 Hook 的命中证据/解析/UNSUPPORTED 接入；多进程历史事件聚合 UX 与测试。
- 新增 TIM 功能的真机行为（阶段 D 研究见 R2；未实现/未验证的功能不计入完成）。
