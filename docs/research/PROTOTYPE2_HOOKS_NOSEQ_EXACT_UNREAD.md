# Flagship 原型说明 — NoSeq 提示与精确未读数量

> 两个原型均默认关闭、`TIM_RESTART` 生效，只有静态目标证据与 JVM 策略测试，**真机未验证**，不能计入已验证新功能。
> 相关研究：[TIM_FEATURE_RESEARCH_R2.md](TIM_FEATURE_RESEARCH_R2.md)。相关代码：`app/src/main/java/com/bt7274/hooks/NoSeqHintHook.kt`、`ExactUnreadCountHook.kt`。

## 1. NoSeq 发送状态提示（D-01）

- 模块/开关：`no_seq_hint` / `noSeqHint`，默认 `false`，`Risk.LOW`，分类 `message`。
- 静态目标：
  - `com.tencent.mobileqq.aio.msglist.holder.AIOBubbleMsgItemVB.Y1(int, com.tencent.aio.data.a.a, List, Bundle)`（classes2 smali L1550）；
  - 绑定参数 2 为 `AIOMsgItem`，提供 `getMsgRecord()`；
  - `MsgRecord.sendStatus` 为 `3` 时代表 `KSENDSTATUSSUCCESSNOSEQ`（TIM `MenuReplyProcessor` 也检查 `==3`）；
  - 根视图字段 `E` 为 `View`，实际模板 `TemplateLayout`（ConstraintLayout 子类）。
- 实现：
  - after `Y1`；`param.hasThrowable()` 为 true 直接返回；
  - 仅 `sendStatus == 3` 且 `E` 为 `ViewGroup` 时，复用/添加 tag=`bt7274_noseq_hint` 的 `TextView`；
  - 使用 ConstraintLayout.LayoutParams 反射约束到底部居中，失败回退 `addView`；所有异常捕获；
  - `sendStatus != 3` 时移除已存在提示；
  - 不修改消息数据、不发请求、不写数据库；仅当提示视图成功复用/添加后调用 `Telemetry.noteHookHit("no_seq_hint")`。
- JVM 测试：`NoSeqHintPolicyTest` 3 项通过（status=3 才展示、关闭不展示、其它状态不误报）。

## 2. 精确未读数量（D-02，仅已核实 QUIBadge/widget.b.a 路径）

- 模块/开关：`exact_unread_count` / `exactUnreadCount`，默认 `false`，`Risk.MEDIUM`，分类 `ui_clean`。
- 静态目标：
  - `com.tencent.mobileqq.quibadge.QUIBadge.updateNum(int)`（classes3 smali L1066）：`mNum=count`，`count>99` 时 `mText="99+"`，否则精确字符串；
  - `com.tencent.widget.b.a(QUIBadge, int, int, int, String)`（smali L10）：case 5 在 `count>max` 时走调用方 `"<max>+"` 文本路径；否则 `setRedNum(count)`。
- 实现：
  - `widget.b.a` before：仅开启时把上限参数 `args[3]` 提升为 `Int.MAX_VALUE`；
  - `QUIBadge.updateNum` after：仅 `count>99` 时把 `mText` 改为完整整数，同步 contentDescription 并 invalidate；
  - 保留 `mNum` 真实计数；不改其它 UI；异常全部捕获；
  - 仅实际覆盖 >99 文本时调用 `Telemetry.noteHookHit("exact_unread_count")`；
  - 不声明覆盖私聊/小程序/隐藏会话等未核实路径。
- 与既有 Hook 的关系：`HideFrameTabUnreadHook` 在 `TabFrameControllerImpl.updateRedTouch` 与 `FrameControllerInjectImpl.b` 上游直接 no-op；若隐藏路径被阻断，不会调用本 Hook 的 `widget.b.a`，因此不会反向显示底栏；其它徽标路径若仍调用则显示精确数。该优先级仍需真机确认。
- JVM 测试：`ExactUnreadCountPolicyTest` 4 项通过（>99、关闭、≤99、上限）。

## 3. 运行时与配置接入

- `Config`：新增 `noSeqHint`、`exactUnreadCount`，默认 false；当前 44 个布尔配置项。
- `FeatureRegistry`：当前 36 个 Hook 模块 / 44 个开关；`FeatureRegistrySanityTest` 6 项契约通过。
- `HookEntry`：主进程按开关注册 `Telemetry.runHook("no_seq_hint", "mod:noseq", proc)` / `Telemetry.runHook("exact_unread_count", "mod:unreadcount", proc)`。
- 两者安装时均调用 `HookRuntimeRegistry.markResolved`；实际命中时 `Telemetry.noteHookHit` 首次推进 ACTIVE。
- 现有原有 42 个配置 key 未改名或删除；新增 key 仅追加。

## 4. 未验证项与风险

1. **NoSeq 真机**：`E` 的实际布局/子节点 ID、底部居中是否遮挡时间戳/状态、列表复用是否重复添加、滚动/切换后是否误留提示、深色/浅色可读性均未验证。
2. **精确未读真机**：高频更新（`QUIBadge.updateNum` 约百次/秒量级）下的分配/掉帧、长数字宽度/裁切/布局挤压、与 `hideTabUnread` 的实际优先级组合、私聊/小程序/隐藏会话路径未验证。
3. 两个原型未在 Android 8–16 / 不同 LSPosed 环境验证；未做长时间运行/性能测量。
4. 仅做策略级 JVM 测试，没有 `androidTest` 或真实 View 渲染测试。
5. 在真机确认前，发布说明/验收不得把它们写成“已生效/已验证功能”。

## 5. 失败回滚

- 默认关闭；回滚只需移除/禁用对应模块与 key 的启用，或回退相关提交；
- 无数据库/备份 schema 变更；配置 key 可保留而不启用，不影响既有配置。
