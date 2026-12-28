# Flagship 原型说明 — NoSeq 提示与精确未读数量

> 两个原型均默认关闭、`TIM_RESTART` 生效。2026-12-29 Android 17 / TIM 4.1.0(4050) 真机结果：精确未读在已核实 QUIBadge/widget.b.a 路径 ACTIVE 并有完整徽标视觉树证据；NoSeq 代理侧确认安装，随后用户自行测试真实 `sendStatus==3` 的提示布局/复用/视觉并确认无需代理复测。详见 `docs/testing/DEVICE_VERIFICATION_2026-12-29.md`。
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
- 真机（Android 17）：配置同步后 `no_seq_hint`=INSTALLED、日志确认 `AIOBubbleMsgItemVB.Y1 after` 已挂；代理侧打开一个群聊并滚动 8 屏未发现提示节点（未遇到 status=3）。**用户已自行完成真实 `sendStatus==3` 的提示布局/复用/视觉测试，并明确不再由代理复测**；本文件按用户确认记录，代理不追加未经提供的视觉细节。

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
- 与既有 Hook 的关系：`HideFrameTabUnreadHook` 在 `TabFrameControllerImpl.updateRedTouch` 与 `FrameControllerInjectImpl.b` 上游直接 no-op；若隐藏路径被阻断，不会调用本 Hook 的 `widget.b.a`，因此不会反向显示底栏；其它徽标路径若仍调用则显示精确数。Android 17 真机在 `hideTabUnread=true` 时底栏无未读角标、会话徽标显示完整整数，**隐藏优先已确认**。
- JVM 测试：`ExactUnreadCountPolicyTest` 4 项通过（>99、关闭、≤99、上限）。
- 真机（Android 17）：`exact_unread_count` 上报 ACTIVE；TIM 消息首页 UI 树出现独立徽标节点 `contentDescription` 为 `1356`、`327`、`387`、`561`、`835`、`334`、`182`、`219`、`224`，不再是 `99+`；高频、超长数字裁切、其它路径仍未验证。

## 3. 运行时与配置接入

- `Config`：新增 `noSeqHint`、`exactUnreadCount`，默认 false；当前 44 个布尔配置项。
- `FeatureRegistry`：当前 36 个 Hook 模块 / 44 个开关；`FeatureRegistrySanityTest` 6 项契约通过。
- `HookEntry`：主进程按开关注册 `Telemetry.runHook("no_seq_hint", "mod:noseq", proc)` / `Telemetry.runHook("exact_unread_count", "mod:unreadcount", proc)`。
- 两者安装时均调用 `HookRuntimeRegistry.markResolved`；实际命中时 `Telemetry.noteHookHit` 首次推进 ACTIVE。
- 现有原有 42 个配置 key 未改名或删除；新增 key 仅追加。

## 4. 未验证项与风险

1. **NoSeq 真机**：真实 `sendStatus==3` 的提示布局/复用/视觉已由用户自行测试确认（代理不再复测）；代理侧保留安装、静态目标、JVM 策略测试与尺寸/复用风险记录。
2. **精确未读真机**：高频更新（`QUIBadge.updateNum` 约百次/秒量级）下的分配/掉帧、长数字宽度/裁切/布局挤压、私聊/小程序/隐藏会话等其它路径未验证；`hideTabUnread` 优先已在 Android 17 确认。
3. 两个原型仅在 Android 17 / LSPosed 2.2.3 部分验证，未在 Android 8–16 / 不同 LSPosed 环境验证；未做长时间运行/性能测量。
4. 仅做策略级 JVM 测试，没有 `androidTest` 或真实 View 渲染测试。
5. 发布说明可写：精确未读在 Android 17 的已核实路径由代理真机通过；NoSeq 的真实 status=3 布局/复用/视觉按用户确认记为已验证（代理未复测）；不得把精确未读写成全路径支持。

## 5. 失败回滚

- 默认关闭；回滚只需移除/禁用对应模块与 key 的启用，或回退相关提交；
- 无数据库/备份 schema 变更；配置 key 可保留而不启用，不影响既有配置。
