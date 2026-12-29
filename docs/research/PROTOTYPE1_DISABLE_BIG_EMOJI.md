# Prototype 1 修订版 — 关闭大号 Emoji（Disable Big Emoji）

目标 TIM：`com.tencent.tim` 4.1.0.4050；目标环境：Android 8.0+ / LSPosed；默认关闭，`TIM_RESTART` 生效。

## 1. 最终产品边界

启用后仅调整**普通消息发送**中的单个大号 Emoji，使其按普通 Emoji 形式处理；具体做法是在 TIM 原方法返回 `true` 时改为 `false`，原方法返回 `false` 或抛异常时不修改结果。关闭后完全保持 TIM 原生行为。

以下路径不得进入发送上下文，保持原生结果：

- 草稿保存；
- 转发、合并转发、转发评论；
- 调试面板；
- 普通 Emoji、Unicode Emoji、普通文本；
- 表情面板预备/发送事件等直接走 `t.a`/`n.a` 的路径。

## 2. 已核实的目标与调用方

- `classes10.dex`：`com.tencent.mobileqq.aio.utils.t`
- 目标签名：`.method public final b(Ljava/lang/String;)Z`
- 方法职责：判断**整段 content** 是否恰好为一个有效、本地可识别的大号表情编码；`true` 只表示单次命中。
- 唯一直接调用点：`classes3.dex` 的 `com.tencent.mobileqq.aio.utils.n.c(...)` 在 smali L873 调用 `t.b(content)`，结果传给 `n.a(serverId, zB)`。
- `n.c` 被多处复用：普通发送、草稿保存、转发、转发评论、调试面板。因此旧版“对 `t.b` 无条件 before-false”会改变草稿等非发送路径，已废弃。

关键调用链：

```text
n.b(Intent) / n.d(合成默认参数) -> n.c(...) -> t.b(content) -> t.a(serverId)
n.c -> n.a(serverId, zB) -> 大号贴纸类型 X(3)（zB=true）或普通类型 X(1/2)（zB=false）
```

## 3. 发送入口调用链与线程验证

只在实际进入 `n.b`/`n.d`/`n.c`/`t.b` 的普通发送入口建立上下文；**不在共享中间层**（`msg.a.b.j`、`n.b`、`n.d`、`n.c`、`t.b`）建立上下文。

| 入口方法 | 到 `t.b` 的调用链 | 调用方/上下文 | 入口内 t.b 是否同步 |
|---|---|---|---|
| `AIOSendMsgVMDelegate.H(List)`（classes9，L767） | L816 `n.b` → `n.c` → L873 `t.b` | private；仅 `k0` L3406 调用；`k0` 由 `C` L493、`S` L1725、`W` L2095、`p0` L4014 的发送组合路径调用 | 是；H 内直接循环调用 `n.b`，无协程/线程切换 |
| `AIOSendMsgVMDelegate.I(List, input.a)`（L828） | L1073 `n.b` → `n.c` → `t.b` | private；仅 `k0` L3301 调用 | 是 |
| `AIOSendMsgVMDelegate.N(AtMsgSendEvent)`（L1447） | L1557 `msg.a.b.j` → `n.b` → `n.c` → `t.b` | private；仅 `L(MsgIntent)` L1347 在 `AtMsgSendEvent` 分支调用；转换后 L1572 调 `m0` | 是；`t.b` 在 `m0` 之前执行 |
| `AIOSendMsgVMDelegate.w0(String)`（L5007） | L5038 `msg.a.b.j` → `n.b` → `n.c` → `t.b` | private；仅 `L(MsgIntent)` L1287 在 `TextSendEvent` 分支调用；转换后 L5053 调 `m0` | 是 |
| `MsgSendHelperImpl.sendAtTextMsg(AIOElementType.h, String, int, String)`（classes16，L842） | L939 `n.d` → `n.c` → `t.b` | public 发送 API；随后 L967 `send(...)` | 是；n.d 在 send 之前执行 |
| `MsgSendHelperImpl.sendAtTextMsg(String, String, int, String)`（L972） | L1086 `n.d` → `n.c` → `t.b` | public 发送 API；随后 L1114 `send(...)` | 是 |
| `MsgSendHelperImpl.sendText(String, int, String)`（L1561） | L1636 `n.d` → `n.c` → `t.b` | public 发送 API；随后 L1640 `send(...)` | 是 |
| `MsgSendHelperImpl.syncSendText(String, int, String)`（L1920） | L1995 `n.d` → `n.c` → `t.b` | public 发送 API；随后 L1999 `doSendMsg(...)` | 是 |

线程结论：

- `msg.a.b.j`、`n.b`、`n.c`、`t.b` 的调用在入口当前线程直接同步执行；在到 `t.b` 之前未发现 `Thread`/`ThreadManagerV2`/协程/Handler 切线程。
- `MsgSendHelperImpl.send(...)` 内部确实可能通过 `ThreadManagerV2.excute(...)` 调度异步 Runnable（L358），但这一步在 `n.d` 已同步完成之后执行；异步任务接收的是已经构造好的元素列表，不再需要发送上下文。
- `AIOSendMsgVMDelegate.N/w0` 在 `msg.a.b.j` 完成之后才调用 `m0(...)`；`t.b` 在 `m0` 之前已经同步返回。
- 因此可以使用每线程上下文；上下文**不需要跨线程传播**。

## 4. 明确不建立上下文的路径

这些调用仍会进入 `t.b`，但没有发送上下文，故 `t.b` 保持原生结果：

- `DraftUtil.e(...)`（classes10，L509）→ `msg.a.b.j` → `n.b` → `n.c` → `t.b`；后续由 `DraftUtil$saveDrafts$1.run()`（L125/L143）调用 `IMsgService.deleteDraft/setDraft`。
- `MultiForwardHelper.v(MsgForwardEvent$MultiForwardSelectResult)`（classes2，L1831）→ `n.d` → `n.c` → `t.b`。
- `AIOMsgItemApiImpl.getForwardCommentElement(String)`（classes3，L383）→ `n.d` → `n.c` → `t.b`；调用方为 `NtMsgForwardUtils.o(...)`（classes16，L1962）和 `RealNTChatHistoryMsgForwardSingleton.msgForward(...)`（classes23，L736）。
- `MsgSendHelperImpl$forward$1.run()`（classes16，L196）→ `n.d` → `n.c` → `t.b`。
- `com.tencent.mobileqq.aio.panel.debug.b.j0(...)`（classes8，L2099）→ `n.d` → `n.c` → `t.b`。

不经过 `t.b` 的表情相关路径（因此也不受本 Hook 影响）：

- `AIOSendMsgVMDelegate.U(ChainStickerSendEvent)` L1852、`V(EmojiFaceSendEvent)` L1949 → `n.a(int, boolean)`。
- `AIOEmoApiImpl.syncSendEmoMsgFromOther(...)` L892 及 `sendEmoMsgFromOther$$inlined$let$lambda$1.run` L190 → `n.a`。
- 底栏/表情适配器 `.../assistedchat/bottombar/sectionbar/adapter/b.smali` L414、`d$b.smali` L134 → `t.a(int)`。
- `com.tencent.mobileqq.aio.msg.y.i2()` L720 → `n.i(String)`。

## 5. 修订后的实现

文件：`app/src/main/java/com/bt7274/hooks/DisableBigEmojiHook.kt`（未 commit，当前工作区修改）。

### 5.1 发送上下文

`DisableBigEmojiSendContext` 是纯 Kotlin 的 `ThreadLocal<Int>` 深度计数：

- `enter()`：当前线程深度 +1；
- `exit()`：深度减 1；归零调用 `remove()`；无配对时安全返回；
- `isActive()`：当前线程深度 > 0。

因此：

- 支持嵌套入口（例如 `sendAtTextMsg` 两个重载或其他发送入口内部重入）；内层退出不会清除外层；
- 不同线程互不共享（ThreadLocal）；
- 归零后移除 ThreadLocal 项，避免线程池复用线程上的上下文泄漏；
- 不创建新线程、不做磁盘 I/O、不在每条消息写日志。

### 5.2 入口 Hook

`DisableBigEmojiHook` 对第 3 节列出的 8 个方法安装同一个 `sendEntryHook`：

- `beforeHookedMethod`：`DisableBigEmojiSendContext.enter()`，并在本次 `MethodHookParam` 上写入 `EXTRA_CONTEXT_ENTERED=true`；若标记失败则立即 `exit()` 回滚；
- `afterHookedMethod`：仅当该次调用确有标记时 `exit()` 并清理标记。Xposed 在原方法正常返回或抛异常时都会调用 after hook，等价于 finally 清理；
- 入口 Hook 不修改参数、返回值或消息对象。

### 5.3 目标 `t.b` Hook

`targetHook` 使用 `afterHookedMethod`，避免 before Hook 跳过 TIM 原生方法逻辑：

```kotlin
override fun afterHookedMethod(param: MethodHookParam) {
    if (param.hasThrowable()) return
    val originalResult = param.result as? Boolean ?: return
    if (DisableBigEmojiPolicy.shouldOverride(
            enabled = Config.disableBigEmoji,
            targetMethod = true,
            inSendContext = DisableBigEmojiSendContext.isActive(),
            originalResult = originalResult
        )
    ) {
        param.result = false
    }
}
```

`shouldOverride = enabled && targetMethod && inSendContext && originalResult`，不读取/解析 `content`。

- 开关关闭：不覆盖，TIM 原生行为完整保留；
- 开关开启但不在发送上下文：不覆盖，草稿/转发/评论/调试等保持原生；
- 开关开启且在已验证发送上下文，且 TIM 原方法返回 `true`：将返回值改为 `false`，由 `n.a(serverId, false)` 将单个本地大号 Emoji 的元素类型从默认 `3` 改为 `1/2`；
- TIM 原方法返回 `false`：不满足 `originalResult` 条件，不执行任何赋值；
- TIM 原方法抛异常：`param.hasThrowable()` 为 true，直接返回，不吞异常、不改结果；
- 不修改 content、消息对象、全局表情配置或网络请求。
- Flagship 阶段在不改变上述行为的前提下，接入 `HookRuntimeRegistry.markResolved` 与 `Telemetry.noteHookHit("disable_big_emoji")`：仅在实际发生 true→false 覆盖后记录轻量命中并首次上报 ACTIVE，不新增逐消息日志/磁盘写入，不影响已验收功能语义。

### 5.4 安装顺序与失败语义

`install(cl)` 先解析以下全部类和方法，再安装任何 Hook：

- `com.tencent.mobileqq.aio.utils.t.b(String)`；
- `AIOSendMsgVMDelegate` 的 `H`, `I`, `N`, `w0`；
- `MsgSendHelperImpl` 的 `sendText`, `syncSendText`, 两个 `sendAtTextMsg`；
- 关联参数类 `input.a`、`AIOMsgSendEvent$AtMsgSendEvent`、`AIOElementType$h`。

解析全部成功后才先安装入口 Hook、最后安装 `t.b` Hook。任一目标缺失会抛出异常给 `Telemetry.runHook` 记录 ERROR，不会留下“无门控的 `t.b` 全局 Hook”。入口 Hook 自身不改变业务结果，部分安装失败时最多只留下维护上下文的入口 Hook，不会造成 `t.b` 误覆盖。

### 5.5 配置/注册保持

- `Config.disableBigEmoji`：保持原 key、原默认值 `false`（未改 Config）。
- `FeatureRegistry`：保持模块 `disable_big_emoji`、toggle `disableBigEmoji`、默认关闭、`Risk.LOW`、`TIM_RESTART`；仅更新摘要/机制文案以说明作用域。
- `HookEntry`：保持 `Config.disableBigEmoji` 条件下调用 `Telemetry.runHook("disable_big_emoji", "mod:bigemoji", proc) { DisableBigEmojiHook.install(cl) }`。
  - 注意：当前该调用位于 `if (isMain)` 块内（既有代码现状）；因此实际只在 TIM 主进程安装，非主进程不会安装。本次只更正了该处过时注释，未修改注册条件或调用方式。
- 未修改 Manifest、ConfigProvider、Telemetry 协议、GitHubUpdater、其他 Hook、Gradle/SDK 配置。

## 6. 测试与构建结果

### JVM 单元测试

`app/src/test/java/com/bt7274/hooks/DisableBigEmojiPolicyTest.kt` 共 9 个用例：

1. 原始结果 `true` + 开关开启 + 发送上下文有效 → 改为 `false`；
2. 原始结果 `false` + 开关开启 + 发送上下文有效 → 仍为 `false`，且 `shouldOverride` 为 false（不发生额外覆盖）；
3. 原始结果 `true` + 开关关闭（上下文内/外）→ 保持 `true`；
4. 原始结果 `true` + 开关开启 + 上下文无效 → 保持 `true`；
5. 非目标方法永不覆盖（原始 true/false 均保持）；
6. null/空串/普通文本/中文/Emoji/控制字符/未配对代理项/换行制表符/10 万字符输入不崩溃且策略不变；
7. ThreadLocal 深度嵌套：内层退出不清除外层，归零清除，额外退出安全；
8. 线程隔离：主线程上下文不泄漏到工作线程，工作线程退出不影响主线程；
9. 异常路径可用 finally 清理上下文。

实际运行：

```text
./gradlew :app:testReleaseUnitTest --rerun-tasks
BUILD SUCCESSFUL in 27s
23 actionable tasks: 23 executed

TOTAL 58 tests / 0 failures / 0 errors / 0 skipped
（DisableBigEmojiPolicyTest 9 + 原有 49）
```

日志：`work/round3/prototype1_revision_test.log`

### Release 构建

```text
./gradlew :app:assembleRelease
BUILD SUCCESSFUL in 23s
44 actionable tasks: 7 executed, 37 up-to-date
```

产物：`work/ui2_stage2/bt7274-ui20/app/build/outputs/apk/release/app-release-unsigned.apk`

另已用项目既有一致签名生成测试安装包：`work/round3/bt7274_revision_signed.apk`（只用于真机安装尝试，不是仓库提交物）。

日志：`work/round3/prototype1_revision_assembleRelease.log`

最终 APK 的 SHA-256：

- `app-release-unsigned.apk`：`038D867C01FC6C431DA34277917AF60ABC210BA529BCE24D81E9CFA51E0C4206`
- `bt7274_revision_signed.apk`：`F6C9669B0BDF0AA1C97D15CDD5108D2C0D597B54CA01D6EA04CD199E66AEB7DD`

## 7. 真机验证状态（用户已验收）

Prototype 1「关闭大号 Emoji」已经由用户完成真机验证并正式验收通过，按任务书要求不得重新标记为待验证。具体真机测试记录由用户/验收方留存；本轮只记录该已验收事实，不伪造测试日志。

| 验收项 | 状态 |
|---|---|
| 关闭功能，发送大号 Emoji 保持原生 | 用户已验收 |
| 开启功能，普通发送单个大号 Emoji 按普通 Emoji 处理 | 用户已验收 |
| 开启功能，普通 Emoji/Unicode/普通文本不受影响 | 用户已验收 |
| 开启功能，草稿保存、转发、合并转发、转发评论保持原生 | 用户已验收 |
| 开启功能，调试面板保持原生 | 用户已验收 |
| 连续发送/切换会话/关闭开关/与其他 Hook 共存 | 用户已验收 |

## 8. 已知风险与未决项

1. **版本升级风险**：入口范围静态依赖混淆方法名；H/I/N/w0 为 TIM 4.1.0.4050 混淆名，版本升级后可能失效；安装时按精确签名解析，失败由 Telemetry 报 ERROR，不会静默全局覆盖。
2. **共享函数上的潜在同步副作用**：`MsgSendHelperImpl.send` 在 t.b 完成后可能异步调度；已验证 t.b 在调度前同步发生。若未来版本把转换挪入异步任务，ThreadLocal 不会传播，需重新验证或改挂点。
3. **主进程限制**：HookEntry 既有代码把该模块放在 `if (isMain)` 内；若未来确认目标调用还出现在其他进程，应单独评估进程范围，不得擅自扩大进程作用域。

## 9. 回滚

本修订仅修改工作区 3 个文件（Hook、FeatureRegistry 文案、JVM 测试）及本说明文档；未改变配置 key、数据库或备份 schema。回滚到基线 commit `41986259288e0fc63fc11bd661c5daa43c412a3b` 的工作区文件即可恢复旧实现；`disableBigEmoji` 默认 false，无迁移成本。
