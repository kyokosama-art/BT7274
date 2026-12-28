# BT7274 Hook Runtime 设计与现状

> 阶段 B（Flagship Evolution）。本文件区分“当前已实现”与“后续扩展”，不把计划能力写成已落地。
> 相关代码：`app/src/main/java/com/bt7274/runtime/HookRuntime.kt`、`Telemetry.kt`、`diagnostics/DiagnosticsStore.kt`、`ui/MainActivity.kt`。

## 1. 要解决的问题

Round 3 Stage 1 审计确认了两个可信度缺口：

1. `Telemetry.runHook()` 只要安装 block 正常返回就上报 `INSTALLED`；模块内部 `L.safe` 捕获的 `MISS` 虽另记一条，但安装流程仍可能被 UI 显示为“正常”。`INSTALLED` 并不等于目标 Hook 已成功挂载，更不等于已经实际命中。
2. `MainActivity.moduleHealth()` 将 `INSTALLED` 渲染成“正常”，没有区分“安装成功”和“运行中/已命中”，也没有轻量的命中计数与最近命中时间。

Flagship 阶段要求：安装结果、运行证据与配置状态分离；任何状态下都不能用假状态代替真实运行状态。

## 2. 生命周期状态机

`HookLifecycle` 定义：

| 状态 | 含义 | 进入条件 |
|---|---|---|
| `UNINITIALIZED` | 尚未开始解析 | 注册表默认值 |
| `RESOLVING` | 正在解析目标类/方法 | `markResolving(moduleId)` |
| `INSTALLING` | 解析完成，正在安装 Hook | `markInstalling(moduleId)` |
| `INSTALLED` | 安装流程返回成功，但**尚无运行命中证据** | `markInstalled(moduleId)` 且未处于 DEGRADED/FAILED/UNSUPPORTED |
| `ACTIVE` | 有显式运行证据（命中或 `markActive`） | 从 `INSTALLED` 经 `recordHit()`/`markActive()` 推进 |
| `DEGRADED` | 部分可用或存在非致命问题 | `markDegraded()`（`reportMiss` 调用）；后续 `markInstalled()` 不会将其洗白 |
| `FAILED` | 安装/运行失败 | `markFailed()`；记录异常次数、异常类型与消息 |
| `DISABLED` | 用户配置关闭 | `markDisabled()` |
| `UNSUPPORTED` | 当前 TIM/Android 版本不支持 | `markUnsupported()` |

核心约束：

- **严禁**仅凭 `INSTALLED` 显示“功能已生效”；UI 显示文案必须明确“未确认命中”。
- `FAILED` 不会被 `markInstalled()`、`markActive()` 或 `recordHit()` 静默覆盖；`UNSUPPORTED` 同理。
- `DEGRADED` 已有内部 MISS 时，安装 block 正常返回仍保持 `DEGRADED`。
- 状态转换全部通过 `ConcurrentHashMap.compute` 原子完成；状态是每进程内存态，不写磁盘。
- `HookRuntimeRegistry.recordHit()` 只做内存原子递增，适合在 Hot Hook 回调里调用，不做逐次日志/磁盘写入。

## 3. 当前实现中的实际集成

### 3.1 `Telemetry.runHook`

当前已接入：

```text
runHook(moduleId, tag, proc) {
    markResolving(moduleId)
    markInstalling(moduleId)
    try {
        block()
        markInstalled(moduleId)             // DEGRADED/FAILED/UNSUPPORTED 不会被覆盖
        reportHook(..., "INSTALLED", ...)   // 现有 Round 2 遥测协议保持不变
    } catch (t) {
        markFailed(moduleId, t)
        reportHook(..., "ERROR", ...)
    }
}
```

`reportMiss()` 同时调用 `HookRuntimeRegistry.markDegraded(moduleId, ...)`，因此安装期间的内部 MISS 会在进程内状态中标为 DEGRADED。

### 3.2 跨进程展示与协议边界

- `TelemetryPayloadValidator` 的 `ALLOWED_HOOK_STATUSES` 已严格扩展为 `INSTALLED/ACTIVE/DEGRADED/UNSUPPORTED/MISS/ERROR/SKIPPED`；`ConfigProvider` 身份认证、字段白名单、限频和 payload 校验逻辑未改动（另新增经同一认证策略保护的只读 `config` 方法，用于 Android 17 配置同步）。
- App 面板与 TIM 进程是不同进程：`HookRuntimeRegistry` 仍是 TIM 进程内存态。现已在不放松原有身份认证/字段白名单/限频的前提下，把只读 `hook` 事件的状态白名单扩展为 `INSTALLED/ACTIVE/DEGRADED/UNSUPPORTED/MISS/ERROR/SKIPPED`；`Telemetry.noteHookHit()` 在首次从 INSTALLED 进入 ACTIVE 时每进程上报一次，`reportUnsupported()` 可显式上报 UNSUPPORTED。当前 `DisableBigEmojiHook`（发送上下文内原 true→false 覆盖）、`NoSeqHintHook`（状态 3 提示视图成功复用/添加）与 `ExactUnreadCountHook`（>99 精确文本覆盖）会调用 `noteHookHit`，形成跨进程 ACTIVE 证据链；其余 Hook 仍需逐个接入，不能把安装成功当成运行成功。
- 当前面板侧已做的可信度修正：`MainActivity.moduleHealth()` 不再把仅有 `INSTALLED` 的模块显示为“正常”，而显示 **“已安装（未确认命中）”**，并说明“INSTALLED 仅证明安装流程完成，尚无实际命中证据”。

### 3.3 命中与解析结果的扩展接口

`HookRuntimeRegistry` 已提供纯 JVM 可测接口：

- `markResolving(moduleId, targetTimVersion)`
- `markResolved(moduleId, classResolved, methodResolved)`
- `markInstalling`, `markInstalled`
- `markDegraded`, `markFailed`
- `markActive`, `recordHit`
- `markDisabled`, `markUnsupported`
- `snapshot(moduleId)`, `all()`

当前限制（诚实记录）：

1. 现有 37 个 Hook 仅 `DisableBigEmojiHook`/`NoSeqHintHook`/`ExactUnreadCountHook`/`SystemEmojiHook` 接入了 `markResolved` 及命中上报；其余模块的命中统计仍需逐个接入。
2. 面板已支持显示 ACTIVE/DEGRADED/UNSUPPORTED，并按最新事件时间判当前态；Android 17 真机中 `exact_unread_count` 已上报 ACTIVE，代理侧 `disable_big_emoji`/`no_seq_hint` 为 INSTALLED（NoSeq 真实 status=3 由用户另行验证，代理不再复测）；其余模块只有 INSTALLED，因此仍显示“已安装（未确认命中）”。多进程历史事件与跨进程运行时聚合 UX 仍需完善。
3. 异步 `L.safe` 回调仍缺少当前模块上下文；`Telemetry.reportMiss()` 无上下文时不会凭空归属到某个模块。后续 Hook 应在异步回调中显式传入 moduleId（需要扩展 API，不得伪造归属）。

## 4. 与该平台其他系统的关系

- Android 17 / LSPosed 新管理器偏好重定向：`HookEntry` 在 `Application.attachBaseContext` 后先用真实 TIM Context 调用已认证的 `content://com.bt7274.config` `config` 方法同步完整布尔快照，再按真实开关安装 Hook；`XSharedPreferences` 保留为旧路径回退。该修复经 Android 17 真机验证（`providerConfig=true`，41/44），见 `docs/testing/DEVICE_VERIFICATION_2026-12-29.md`。
- **FeatureRegistry**：提供模块 ID、开关、依赖、风险、作用域与机制说明；Runtime 不重复注册功能，只维护运行态。
- **Config**：配置决定是否尝试安装；Runtime 的 `DISABLED` 是配置关闭的显式映射，`UNSUPPORTED` 是环境不支持的映射，不能混淆。
- **Telemetry**：通过现有 `runHook`/`reportMiss` 承接安装/异常事件；Runtime 是进程内权威轻量态，Telemetry 是受控跨进程上报通道。
- **DiagnosticsStore**：保存 Round 2 协议事件；UI 读取时需区分历史事件与当前进程态，不能把旧 `INSTALLED` 当成当前实际命中。

## 5. 异常隔离规范

1. 每个模块的 `install` 独立包裹在 `Telemetry.runHook` 中；一个模块失败不阻塞其他模块安装。
2. Hook 回调内部必须捕获非致命异常，禁止把异常传播到 TIM 业务流程。
3. 安装阶段异常不得被吞掉后仍显示成功；必须抛给 `runHook`，由其记录 `FAILED` 与 `ERROR`。
4. 消息发送等关键路径必须做上下文隔离与严格返回值门控（参考已验收的 `DisableBigEmojiHook`）。
5. 产生副作用的 Hook 需提供失败恢复/关闭策略；隔离失败以 `DEGRADED`/`FAILED` 表示，不能伪报 ACTIVE。

## 6. 性能与线程安全

- 状态更新只用 `ConcurrentHashMap.compute` 与不可变 `HookRuntimeState` 拷贝；每次更新产生小对象，适合安装期/低频命中。
- `recordHit` 不做日志、磁盘或跨进程调用；如未来高频 Hook 需要计数，应使用各自 `LongAdder`/批量汇总后再写入 Runtime，避免每个消息对象创建。
- `Telemetry` 现有队列与单线程 executor 保持；Runtime 不创建新线程。
- `ThreadLocal` 类上下文（如发送上下文）不放入 Runtime 全局表，避免跨线程污染；Runtime 只记录模块级计数/状态。

## 7. 验证

已添加纯 JVM 测试 `app/src/test/java/com/bt7274/runtime/HookRuntimeRegistryTest.kt`（6 项）：

- `INSTALLED` 不会自动成为 `ACTIVE`；
- 首条真实命中把 `INSTALLED` 推进到 `ACTIVE`；
- 安装期 MISS 降级为 `DEGRADED` 且不被后续安装返回覆盖；
- 失败记录异常次数/类型/消息，且不被安装或命中覆盖；
- `UNSUPPORTED`/`DISABLED` 显式状态；
- 8 线程并发命中计数不丢失。

当前总 JVM 测试数见 `docs/engineering/QUALITY_BASELINE.md`（会随阶段推进更新）。

## 8. 后续工作（未完成事项）

- 把 `markResolved`/`recordHit` 按模块逐个接入（优先关键路径），避免一次性改动全部 Hook。
- 继续把 `markResolved`/`recordHit`/`reportUnsupported` 接到其余关键 Hook；补充多进程/历史事件与当前态 UI 的可信度测试；当前已扩展状态白名单并接入 DisableBigEmoji 的 ACTIVE 报告，协议安全校验与限频保持不变。
- 为异步回调添加显式 moduleId 归属 API 与测试。
- 真机验证：安装、关闭、目标缺失、超时、多进程、异常回调；未执行前不得标记通过。
