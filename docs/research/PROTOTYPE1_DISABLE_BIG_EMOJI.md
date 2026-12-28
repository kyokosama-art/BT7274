# Prototype 1 — 关闭大号 Emoji（Disable Big Emoji）实现说明

目标 TIM：`com.tencent.tim` 4.1.0.4050；目标环境：Android 8.0+ / LSPosed；默认关闭，`TIM_RESTART` 生效。

## 目标证据

- `classes10.dex`：`com.tencent.mobileqq.aio.utils.t`
- smali 实际方法：`.method public final b(Ljava/lang/String;)Z`（public final `boolean b(String)`）
- 方法内真实字符串：`is Valid EmojiFaceId`；日志 tag `"LottieCheckUtil"`
- 静态单例字段：`public static final t f79120a`
- 行为：该方法判断输入是否为单个有效大号 Emoji；将 before 结果置 `false` 只会关闭大号 Emoji 判定，不会将 Emoji 转贴纸、不会替换表情、不会屏蔽普通 Emoji。

## 实现变更

- `app/src/main/java/com/bt7274/hooks/DisableBigEmojiHook.kt`（新增）
  - 直接使用 BT7274 当前 `XposedHelpers.findClass` + `XposedHelpers.findAndHookMethod`，无 DexKit/第三方依赖。
  - `beforeHookedMethod`：仅当 `Config.disableBigEmoji` 开启时设置 `param.result = false`；不读取/修改 `content` 或消息对象，不发送请求。
  - 安装阶段不吞异常：类/方法缺失抛给 `Telemetry.runHook`，记录 ERROR；回调内部异常保护 TIM，不逐消息写日志。
  - `installed` 防重复注册；不启动线程/不进行反射扫描。
  - 纯逻辑 `DisableBigEmojiPolicy.shouldOverride/outcome` 与 Android/Xposed 解耦，供 JVM 测试覆盖开关/目标方法/内容输入。
- `Config.kt`
  - 新增 `@Volatile var disableBigEmoji = false`（默认关闭）。
  - `snapshot()` 与 `init()` 加入 `disableBigEmoji`；配置快照由 41 项变为 42 项。
- `FeatureRegistry.kt`
  - 新增模块 `disable_big_emoji`（`DisableBigEmojiHook`，消息分类，`applyMode=TIM_RESTART`）。
  - 新增独立 `ToggleSpec`：`disableBigEmoji`，默认 `false`，`Risk.LOW`，无依赖。
  - 模块 scopes 不假定只在主进程加载；说明所有 TIM 进程尝试安装，类/方法缺失按安装失败上报。
- `HookEntry.kt`
  - 导入并在 `Config.disableBigEmoji` 时调用 `Telemetry.runHook("disable_big_emoji", "mod:bigemoji", proc) { DisableBigEmojiHook.install(cl) }`。
  - 不按主进程过滤；`Telemetry.runHook` 负责安装结果为 INSTALLED/ERROR 的当前协议上报。
- `MainActivity.kt`
  - 仅将备份/预设/诊断界面中硬编码的“41 个开关/项”改为 `FeatureRegistry.toggles.size`，避免新增开关后计数文案失真；未改 UI 结构或现有功能逻辑。
- `app/src/test/java/com/bt7274/hooks/DisableBigEmojiPolicyTest.kt`（新增）
  - 4 个 JVM 测试：关闭保留原结果、开启目标强制 false、非目标不受影响、null/空串/普通文本/Emoji/控制字符/超大文本不崩溃且不改变策略。

## 验证结果

- `./gradlew testReleaseUnitTest --rerun-tasks`：**BUILD SUCCESSFUL in 30s**；原有 49 项 + 新增 4 项 = **53 tests / 0 failures / 0 errors / 0 skipped**（日志 `work/round3/prototype1_test.log`）。
- `./gradlew assembleRelease`：**BUILD SUCCESSFUL in 27s**；产物为 unsigned APK（未签名、未安装、未推送）。
- 未修改 Manifest、ConfigProvider、Telemetry 协议、GitHubUpdater、其他现有 Hook、Gradle 依赖或 Android SDK 配置。
- 未生成正式签名包，未推送/合并/发布。

## 真机验证状态（未验证）

**本轮无真机 Hook 日志、无开启/关闭对照测试记录**：执行前检查 `adb devices` 无设备连接，无法在 TIM 4.1.0.4050 + LSPosed 环境安装/验证。按照任务要求，以下项目均标记为**未验证**，不写成通过：

| 真机场景 | 状态 |
|---|---|
| 功能关闭，发送大号 Emoji 保持原生 | 未验证 |
| 功能开启，发送大号 Emoji 按普通 Emoji 处理 | 未验证 |
| 功能开启，普通 Emoji 不受影响 | 未验证 |
| 功能开启，普通文本不受影响 | 未验证 |
| 连续发送表情不崩溃、不重复 Hook | 未验证（静态代码仅确认 `installed` 幂等与无逐消息日志） |
| 切换聊天会话行为一致 | 未验证 |
| 关闭功能后恢复原生行为 | 未验证（`applyMode=TIM_RESTART`，需重启 TIM 生效） |
| 与其他 Hook 同时启用无冲突 | 未验证 |

## 已知风险 / 待验证

1. 目标类实际加载进程：已确认 `t` 在 `classes10.dex`；未做真机进程枚举，因此实现不按主进程过滤，所有 TIM 进程尝试安装。若某进程类不可用，`runHook` 会报告 ERROR（不会伪报 INSTALLED），需真机确认是否产生额外 ERROR 事件。
2. 真机未验证 `t.b(String)` 的调用者/发送路径；静态字符串证据与 QAux 分支一致，但不能替代运行时命中日志。
3. 开关为进程启动时读取（与现有 Hook 一致，模块 `ApplyMode.TIM_RESTART`）；关闭功能需要重启 TIM，不能假定立即恢复。
4. 不改全局表情配置/不屏蔽 Emoji/不转贴纸；普通 Emoji 与普通文本是否完全无影响必须真机对照。
5. 目标方法返回 false 的 UI 表现可能与 QAux 版本存在差异；需真机测试大号 Emoji、普通 Emoji、连续发送、切换会话。

## 回滚

回滚本次 commit（或恢复修改文件、删除新 Hook/测试/文档）即可；没有新增数据库/备份 schema，`disableBigEmoji` 默认 false，回退后不会影响已有配置；TIM 数据无迁移。
