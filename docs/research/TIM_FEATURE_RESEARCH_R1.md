# BT7274 — TIM 深度逆向研究 Round 1（TIM 4.1.0.4050 / 候选增强可行性）

> 研究性质：离线只读研究与报告。未修改任何业务代码、Hook、FeatureRegistry、Config、Telemetry、Manifest，未生成 APK、未推送、未合并、未进入 Stage 3。本文件是唯一新增的仓库文件。
> 研究样本：`C:\Users\Administrator\Downloads\Programs\tim_4.1.0.4050.apk`（包名 `com.tencent.tim`，versionName 4.1.0，versionCode 4050），以及现有 `analysis/tim_smali`、`analysis/tim_java_core`、`work/qaux/full`（QAuxiliary 参考源码）。JADX 反编译产物与搜索日志位于 `work/tim/r3_out`～`r9_out`、`work/tim/r*_search.log`；本次没有真机 LSPosed 动态 Hook 实验日志，所有动态行为均标注为“待真机验证”。
> QAuxiliary 参考快照：`work/qaux/full`（`NOTICE.md` 记录的 QAuxiliary 提交 `a8a661eb9e5b55e779e5939d2e05800311caa1e1`）；BT7274 当前版本仍为 **5.2.0 / versionCode 38**。

---

## 0. 结论速览

| # | 功能 | TIM 4.1.0.4050 可行性（静态证据） | 首个原型建议 |
|---|---|---|---|
| 1 | 发送失败/NoSeq 消息提示 | **高**：`MsgRecord.sendStatus`、`MsgConstant` 0/1/2/3、`AIOMsgItem.getMsgRecord/S()`、`AIOBubbleMsgItemVB.Y1` 均已核实 | **推荐首批**：仅 `sendStatus==3` 显示“可能未成功发送” |
| 2 | 多选消息撤回 | **中**：工具栏、选择列表、`c.h` SelectToBottom、`IKernelMsgService.recallMsg` 已核实；QAux 用 sentinel/intent 拦截，侵入性较大 | 后续专项（需处理 anti-recall 冲突、服务端权限/限制） |
| 3 | 显示具体消息数量 | **高/中**：`QUIBadge.updateNum`、`com.tencent.widget.b.a/d`、mini `CustomWidgetUtil` 已核实；不同 UI 路径/性能需实测 | **推荐首批**：群徽标 + 总数路径分别验证 |
| 4 | 消息复读增强 | **中**：`AIOMsgFollowComponent.S1/f2`、`AIOMsgItem.getMsgRecord`、`IKernelMsgService` 发送/转发 API 已核实；多媒体/钱包/Ark 限制与异步发送复杂 | 后续专项 |
| 5 | 中英文自动排版（Pangu） | **低/中（目标未确认）**：`TextElement.content`/`MsgRecord.elements`/`y`/`TextMsgContent` 已核实；QAux `AIOTextElementCtor` 在 TIM 未找到同名目标 | 需先重找发送构造点，再独立实现算法 |
| 6 | 禁言操作者显示 | **中**：`af.f.k(ArrayList<MessageRecord>, MsgInfo)` 与 `MsgInfo.vMsg` 字节布局已核实；TIM 本地灰条 API 待映射 | 后续专项（必须标注本地生成、去重） |
| 7 | 大号 Emoji 控制 | **高**：`com.tencent.mobileqq.aio.utils.t.b(String):boolean` 与 `f79120a` 单例已核实；只需将结果置 false | **推荐首批**：语义明确为“关闭大号 Emoji”，不是 Emoji 转贴纸 |
| 8 | 群消息快捷设精华 | **低（需重新研究）**：QAux `TimBarAddEssenceHook` 实际只是标题栏“打开精华页面”入口，不是快捷设精华；`IKernelGroupService.addGroupEssence(DigestReq, IDigestCallback)` 存在但菜单/权限/UI 未打通 | 不纳入首批，先研究菜单入口与权限/失败反馈 |

**推荐首批 3 项：NoSeq 提示、关闭大号 Emoji、显示具体消息数量。** 三者均有已核实的 TIM 目标类/方法，副作用可用本地 UI/展示控制，不需要修改 TIM 数据或绕过服务端权限；Pangu 需先找到发送构造点，群快捷设精华在 QAux 中没有可直接复现的快捷设 API 调用。

---

## 1. 现有 BT7274 检查与冲突结论

检查了 `FeatureRegistry.kt`（33 `ModuleSpec` / 41 `ToggleSpec`）、`HookEntry.kt` 和 `app/src/main/java/com/bt7274/hooks/*.kt`；全仓检索 `NoSeq|MultiSelect|ShowMsgCount|Repeater|Pangu|GagInfo|Emoji2|singleLottie|Essence|精华|撤回`。

- **8 项目前均未实现**：没有对应 Hook、配置 key 或 FeatureRegistry module。`NOTICE.md` 的“评估过但未纳入”也明确列出 `Emoji2Sticker`、`SendPangu`、`ShowMsgCount`、`MultiActionHook`、`PromptForNoSeqMessage`、`GagInfoDisclosure`、`TimBarAddEssenceHook` 未移植；`RepeaterPlus` 同样不在现有 hooks 中。
- **相邻已有功能与潜在交互**：
  - `AntiRecallHook`：MSF 推送层阻断 incoming 撤回（群 `type=732/sub=17`、C2C `type=528/sub=138`），并保留灰条重写/回填。**多选撤回**会调用原生 `recallMsg`；服务端成功后可能产生 own recall 推送，若 `AntiRecallHook` 仍拦截所有同类型 incoming 推送，可能出现“服务端已撤回但本机界面仍保留/被回填”的假象。二者必须做联合真机矩阵，不能直接认为兼容。
  - `ShowAccurateGaggedTimeHook`：TIM 4.1.0.4050 已实证 hook `com.tencent.qqnt.troop.impl.TroopGagUtils.remainingTimeToStringCountDown(J)Ljava/lang/String;` 自定义剩余时间格式。**禁言操作者显示**是在 `af.f.k` 的推送旁路生成本地灰条，二者层次不同，理论可共存；但同一禁言事件同时显示本地灰条和原生/改写灰条时需确认不重复、文案一致。
  - `HideFrameTabUnreadHook`：hook `FrameControllerInjectImpl.b(QUIBadge,int,String,int,int)` 和 `TabFrameControllerImpl.updateRedTouch` 隐藏底栏未读数。**显示具体消息数量**会修改 `QUIBadge.updateNum`/`com.tencent.widget.b.a`；两开关同时开启时“隐藏底栏”应仍优先，需避免在隐藏路径反复注入/重复绘制。
  - `TimEntryHook`、`LinkJumpHook`、`AntiUpdateHook` 等不涉及上述 8 项目标；无直接 Hook 冲突。

---

## 2. 逐项 TIM 证据、QAux 对照与风险

> 下列“JADX 反编译证据”均来自 TIM 4.1.0.4050 APK 的真实反编译输出；`loaded from: classesN.dex` 是 JADX 标识。类名/字段名若为混淆名，同时给出 JADX 可读名或原始 smali 文件名；方法签名以 JADX 输出为准。不能确认的部分明确写“待验证”，不将其写成事实。

### 2.1 发送失败/NoSeq 消息提示

#### 现有 BT7274
无对应模块/开关/key；仅 `AntiRecallHook` 处理撤回，`ShowAccurateGaggedTimeHook` 处理禁言倒计时，不提供 NoSeq 提示。

#### TIM 4.1.0.4050 实际证据
- **消息对象**：`com.tencent.qqnt.kernel.nativeinterface.MsgRecord`（`classes.dex`）
  - 字段 `public int sendStatus`（反编译 L64）；`public int getSendStatus()`（L318-320）。
  - 同一对象包含 `msgType`、`subMsgType`、`elements`、`msgId`、`chatType`、`senderUid`、`peerUid` 等字段（`toString` L347 可见）。
- **状态枚举**：`com.tencent.qqnt.kernel.nativeinterface.MsgConstant`（`classes17.dex`）
  ```text
  KSENDSTATUSFAILED = 0
  KSENDSTATUSSENDING = 1
  KSENDSTATUSSUCCESS = 2
  KSENDSTATUSSUCCESSNOSEQ = 3
  ```
  （实际 L373-376）。**状态 0 为 failed、1 为 sending、2 为 success、3 为 success_no_seq**；不能把 0/1/3 一概标成“发送失败”。TIM 的 `sendStatus` 没有看到独立的“服务端拒绝/拦截”枚举值；服务端拒绝可能仍是 0 或由其它错误字段/回调表达，**待进一步确认**。
- **消息包装**：`com.tencent.mobileqq.aio.msg.AIOMsgItem`（`classes2.dex`，继承 `com.tencent.aio.data.a.a`）
  - `public final MsgRecord getMsgRecord()`：反编译 L1320。
  - `public int S()`：返回 `this.o1.sendStatus`（反编译 L764）。
  - `AIOMsgItem` 是 AIO 列表消息项，`o1` 为 `MsgRecord`（构造函数 `AIOMsgItem(MsgRecord)`）。
- **真实发送状态使用证据**：`com.tencent.qqnt.aio.menu.processor.MenuReplyProcessor`（`classes16.dex`）
  - `public void a(com.tencent.qqnt.aio.menu.ui.e menu, com.tencent.qqnt.aio.menu.ui.f menuItem, Bundle bundle)`。
  - 方法内明确检查 `aIOMsgItemD.getMsgRecord().sendStatus == 3`，并打印 `doAddMenu, sendStatus==MsgConstant.KSENDSTATUSSUCCESSNOSEQ no reply`（见 JADX 输出文件 `work/tim/r4_out/code/com_tencent_qqnt_aio_menu_processor_MenuReplyProcessor.java`）。这证明状态 3 在 TIM 实际菜单逻辑中被识别为 NoSeq。
- **气泡绑定**：`com.tencent.mobileqq.aio.msglist.holder.AIOBubbleMsgItemVB`（`classes2.dex`）
  - `public final void Y1(int i2, @NotNull com.tencent.aio.data.a.a msgItem, @NotNull List<Object> payloads, @NotNull Bundle params)`（反编译 L534）；内部将 `msgItem` 转为 `AIOMsgItem`，设置 `this.x`，再遍历 components 调 `S1`，最后设置长按/无障碍/状态等。
  - `AIOBubbleMsgItemVB` 有 `private final View E`，`J(com.tencent.a0.a.c.a)`、`k2(IMsgItemMviUIState)`（L704/L713 调用 `Y1`）、`z(AIOMsgItem)`（L818）。
  - `com.tx.x2j.AioSenderBubbleTemplateBinding`（`classes3.dex`）是该气泡模板的 Binding 类；实际根布局/约束由 `AIOBubbleMsgItemVB` 持有/绑定。
  - QAux 在 `BaseBubbleBuilderHook`（`me/ketal/dispacher/BaseBubbleBuilderHook.kt`）通过 `AIOBubbleMsgItemVB` 的绑定方法和 `getHostView()` 拿到 `rootView`；TIM 的 `AIOBubbleMsgItemVB` 继承 `com.tencent.aio.api.list.a`，`getHostView()` 的确切继承实现需在真机/完整反编译中再确认（QAux 有 `getHostView` 回退路径）。
- **生命周期/进程/异步**：`AIOBubbleMsgItemVB`/`AIOMsgItem` 属于 AIO 消息列表（主进程 `com.tencent.tim`），`Y1` 在消息项创建/复用时同步执行；状态更新通过 MVI payload/state 绑定再次进入 `Y1`（不是发送线程）。NoSeq 提示只需在绑定后读取当前 `MsgRecord.sendStatus`，不发送任何网络请求。
- **UI 绑定结构**：QAux 在 `PromptForNoSeqMessage.kt` 的 `onGetViewNt(rootView, MsgRecord, param)` 中，在 `rootView` 下插入 `LinearLayout`（ID `0x114515`）+ `TextView`（ID `0x114516`），用 ConstraintLayout `ConstraintSet` 连接消息气泡/昵称；对 TIM≥4.0.95 该 NT 分支可命中；文本是“这条消息可能未成功发送！”。

#### QAuxiliary 对照
- 文件：[PromptForNoSeqMessage.kt](C:/Users/Administrator/Documents/deepseek-harness/default-workspace/work/qaux/full/app/src/main/java/nep/timeline/PromptForNoSeqMessage.kt)（GPL-3.0-or-later 文件头）；Hook 入口不是 `runHook`，而是作为 `BaseBubbleBuilderHook` 的 `OnBubbleBuilder` 装饰器，TIM≥4.0.95 用 `AIOBubbleMsgItemVB` + `OnBubbleBuilder.onGetViewNt`，状态判断在 `MessageUtils.isNoSeqMessage(status)`（仅 `status == 3`，`MessageUtils.java` L43-45），标题/文案写死“可能未成功发送”。
- **通用逻辑**：判断 `sendStatus==3`、跳过灰条、在消息根视图追加局部提示、左右对齐/边距。
- **QAux 专有依赖**：`BaseBubbleBuilderHook`、`OnBubbleBuilder` 框架、`com.github.kyuubiran.ezxhelper`、`com.lxj.xpopup.XPopupUtils`、AndroidX `ConstraintLayout`/Core `children`、`MsgConstants`/`Timeline` 版本工具。
- **能否独立重实现**：**可以**；BT7274 已有纯 View 布局与 Xposed 反射工具，可直接 hook `AIOBubbleMsgItemVB.Y1` 并读取 `AIOMsgItem.getMsgRecord().sendStatus`，使用普通 `TextView`/`FrameLayout` 或 `ConstraintLayout`（如项目不依赖 AndroidX，可用追加 View + 简单布局/边距实现）。不要复制上游代码；文案、布局、状态分类独立实现。
- **需完全重找 TIM 目标**：不需要类名级重找（QAux 的 `AIOBubbleMsgItemVB` 与 `Y1` 已在 TIM 4.1 核实）；需重新确认根视图 ConstraintLayout 类型/子节点 ID，以及 `getHostView()` 继承方法；`MsgConstants.MSG_TYPE_GRAY_TIPS` 在 TIM 的具体值/消息类型需重新核实。
- **上游 TIM 分支**：`requireMinTimVersion(TIM_4_0_95_BETA)`，TIM 4.1.0.4050 满足（QAux `TIMVersion.TIM_4_0_95_BETA=4000`，4.1.0.4050 versionCode=4050）。

#### 可行性与风险
- **可行性：高**（状态字段、状态常量、真实使用点、气泡绑定均已核实；UI 注入是常规 View 操作）。
- 只应提示 `sendStatus==3`（NoSeq）；不要提示 `sendStatus==1`（发送中）或未知值；`0`（failed）是否也提示需产品单独定义且文案应为“发送失败”而不是“可能未成功”。`MenuReplyProcessor` 的 3 判断是最直接上游证据。
- 风险：UI 根布局/子节点变化导致 `addView` 抛错或错位；重复绑定导致重复 TextView（必须按 ID/tag 去重）；灰条消息/系统消息误提示；不修改 `MsgRecord`，不伪造服务端状态；Token/消息内容不写日志。
- 进程：主进程；无需多进程 Hook。JVM 可测纯状态分类/文案决策；UI 注入必须真机。

---

### 2.2 多选消息撤回

#### 现有 BT7274
无多选撤回模块；现有 `AntiRecallHook` 仅针对 incoming 撤回，可能拦截多选撤回后的服务端确认推送（见第 1 节冲突）。

#### TIM 4.1.0.4050 实际证据
- **多选工具栏 UI/控制器**：`com.tencent.tim.aio.inputbar.TimMultiSelectBarVB`（`classes18.dex`）
  - 类声明：`public final class TimMultiSelectBarVB extends com.tencent.c.a.b.a<c, MultiSelectUIState> implements View.OnClickListener, com.tencent.mobileqq.aio.input.multiselect.a`。
  - `public View J(@NotNull com.tencent.a0.a.c.a createViewParams)`（反编译 L606）：无多余逻辑，返回 `k2()`，即 `private final LinearLayout k2()`（L514-516）的懒加载 `mMultiButtonBar`（字段 `y: Lazy<LinearLayout>`）。
  - `public void Q0()`（L616）：初始化工具栏背景；`public void onClick(View v)`（L659-688）：根据 `v.getId()` 分派 `R.id.awa/awb/aw9/aw_/awc/n0w`，分别调用 `L1(c.e/a/C1383c/d/f/b)` 并 `p2(operation, 3)`。**注意 `L1` 不在该类反编译源码中（继承自父类/框架），需要运行时反射确认父类方法**。
  - 结构字段：`x:int`、`y:Lazy<LinearLayout>`、`z:Lazy<SelectTouchBarView>`、`A:Lazy<LinearLayout>`、`B..F:Lazy<View>`（forward/delete/more/fav/longShot 按钮）；操作布局通过 `SelectTouchBarView`/`mMultiButtonBar` 组合。
- **选择列表**：`com.tencent.mobileqq.aio.msglist.holder.component.multifoward.b`（`classes9.dex`）
  - `public final List<AIOMsgItem> e(@NotNull com.tencent.aio.api.f.a context)`：构造 `MultiSelectEvent.GetSelectMsgList`，经 `context.e().h(...)` 取 `getSelectMsgList.a()`；这是实际选中消息列表入口（JADX 文件 `work/tim/r7_out/code/com_tencent_mobileqq_aio_msglist_holder_component_multifoward_b.java`）。
  - 其余方法 `a/c/d/f/g/h/i/j/k` 负责选择计数/状态/模式；`getMsgId()` 继承自 `com.tencent.aio.data.a.a`（抽象 `long getMsgId()`）。
- **ViewModel 意图**：`com.tencent.mobileqq.aio.input.multiselect.b`（`classes9.dex`，继承 `com.tencent.qqnt.aio.d.a<c, MultiSelectUIState>`）
  - `public void d0(@NotNull c intent)`（L349-379）：处理 `c.e/a/C1383c/d/f/b/h`；`c.h` 分支发送 `AIOMsgListEvent.MultiSelectToBottom(...)`。
  - `public /* bridge */ void L(com.tencent.mvi.base.mvi.a aVar)`（L319-326）：桥接调用 `d0((c) aVar)`。
- **SelectToBottom 意图**：`com.tencent.mobileqq.aio.input.multiselect.c.h`（`classes9.dex`，JADX 内嵌类 `c.h`）
  - 字段 `private final int f75937d`；构造函数 `public h(int i2)`；`public final int a()`；`toString()` 为 `"SelectToBottom(dividingLineTop=" + f75937d`（L294-301，实际证据与 QAux trait 字符串一致）。
  - 其他操作意图为 `c.a/b/d/e/f/C1383c`（与 `TimMultiSelectBarVB.onClick` 对应）。
- **撤回原生 API**：`com.tencent.qqnt.kernel.nativeinterface.IKernelMsgService`（`classes2.dex`）
  - `public void recallMsg(Contact contact, ArrayList<Long> arrayList, IOperateCallback iOperateCallback)`（反编译 L2047；对应 native `native_recallMsg` L375）。
  - 同接口有 `getMsgsByMsgId(Contact,ArrayList<Long>,IMsgOperateCallback)`、`forwardMsg(...)`、`sendMsg(...)`、`generateMsgUniqueId(int,long)` 等。
  - `com.tencent.qqnt.kernel.api.impl.MsgService`（`classes2.dex`）的 `public void recallMsg(@NotNull Contact peer, long j2, IOperateCallback cb)`（L4974）把单个 `msgId` 包装为 `ArrayList<Long>` 后调用 `IKernelMsgService.recallMsg(peer, ids, cb)`（L5022）。服务端权限/撤回时限由 TIM/服务端校验；**不能在客户端绕过**。
- **QAux Hook 入口**：`MultiActionHook`（`me.ketal.hook`）：TIM≥4.0.95 分支 hook `TimMultiSelectBarVB.J` after；在 `OnClick` 中通过 sentinel 值 `-114514` 构造 `c.h` 意图并调用父类 `L1`，再由 `MultiSelectBarVM.L`（实际 `b.L` 桥接方法）before 拦截；后台线程取 `multifoward.b.e(context)` 的选中项 → `getMsgId()`，按 10 个一组调用 `IKernelMsgService.recallMsg`，每组 sleep 3500ms。
- **进程/生命周期/异步**：主进程 UI；`J` 在工具栏创建时调用；`onClick` 在 UI 线程；选中列表通过 MVI 事件取得；原生撤回请求/回调异步；多选状态在 `MultiSelectEvent`/`MultiSelectUIState` 中持续更新。
- **UI 结构**：`TimMultiSelectBarVB` 的 `LinearLayout` 多按钮栏 + `SelectTouchBarView` + 操作按钮 `ImageView`；QAux 通过 `J` after 找到 `LinearLayout`（懒加载字段，`findViewNt`）并插入 `ImageView`，布局参数复用首个子 View。实际按钮 ID/懒加载字段已列。

#### QAuxiliary 对照
- 文件：[MultiActionHook.kt](C:/Users/Administrator/Documents/deepseek-harness/default-workspace/work/qaux/full/app/src/main/java/me/ketal/hook/MultiActionHook.kt)（AGPL-3.0-or-later + EULA 文件头）。
- Hook 入口：`@FunctionHookEntry` + `CommonSwitchFunctionHook`；TIM 分支 `TimMultiSelectBarVB.J` after、`MultiSelectBarVM` `L` before；注入 `ImageView` 点击后发送 sentinel `c.h(-114514)` 意图，并用 `MsgServiceHelper`/`KernelMsgServiceCompat` 调 `recallMsg`。
- 通用逻辑：多选列表读取、原生撤回 API 调用、结果回调/Toast、分片限速。
- QAux 专有依赖：DexKit（`CMultiMsgManager`、`MultiSelectBarVM`、`MultiSelectToBottomIntent` 等生成目标）、`SessionHooker`、`QAppUtils`、`AppRuntimeHelper`、`MsgServiceHelper`、`KernelMsgServiceCompat`、`Reflex`、`FaultyDialog`、`Toasts`、Android 资源 `R.id.ketalRecallImageView`；旧非 NT 分支还依赖 `CMultiMsgManager`/`QQMessageFacade.revokeMessage`。
- 独立重实现：**理论上可**，类/方法与原生 API 已核实；但需要避免 sentinel 侵入（更可审计方案是在工具栏添加自己的可见操作按钮并直接读取选中列表、经确认对话框后调用 `IKernelMsgService.recallMsg`，或通过实际 ViewModel 的公开意图入口发送正常操作；不要依赖 `-114514` 这种私有哨兵）。必须保留服务端权限/限制与回调失败反馈；不要按组盲发。
- 需完全重找 TIM 目标：`TimMultiSelectBarVB.J`、`b.L` bridge、`c.h`、`multifoward.b.e`、`IKernelMsgService.recallMsg` 均已在 TIM 4.1 核实；未确认的是 `TimMultiSelectBarVB` 父类 `L1` 的实际签名/可见性、UI 栏的精确父布局以及 `MsgServiceHelper` 等框架在 BT 内替代实现。
- 上游 TIM 分支：`requireMinTimVersion(TIM_4_0_95_BETA)`（TIM≥4.0.95 选中 `TimMultiSelectBarVB.J` 与 `MultiSelectBarVM.L`，`MultiSelectToBottomIntent`）；否则走旧 QQ/`NBaseChatPie_createMulti`。4.1.0.4050 命中 TIM 分支。

#### 可行性与风险
- **可行性：中**。难点不在 API（已核实），而在 UI 注入/意图拦截/批量回调时序；必须防止重复撤回请求、权限绕过和与现有防撤回冲突。
- 风险：`-114514` sentinel 与真实 `dividingLineTop` 碰撞/上游改动；hook `b.L` 桥接方法可能影响所有多选意图（必须只在命中哨兵时 `result=null`，其他原样放行）；`TimMultiSelectBarVB.onClick`/`L1` 父类未确认；UI 多按钮溢出；批量 sleep/线程；超出服务端频率/时限会失败，不能伪造成功；现有 `AntiRecallHook` 可能把 own recall 推送当 incoming 撤回拦截，需联合测试或明确开关互斥/优先规则。
- 进程主进程；原生回调异步；JVM 只能测选中 ID 分片/错误分类/权限前置判断，UI 和 `IKernelMsgService` 调用需真机。

---

### 2.3 显示具体消息数量

#### 现有 BT7274
无“显示具体数量”；已有 `HideFrameTabUnreadHook`（隐藏底栏未读数）可能交互；`FeatureRegistry` 没有 count 开关。

#### TIM 4.1.0.4050 实际证据
- **群/通用徽标**：`com.tencent.mobileqq.quibadge.QUIBadge`（`classes3.dex`，`public class QUIBadge extends View ...`）
  - 字段 `protected int mNum`、`protected String mText`（L45/L49）。
  - `private void updateNum(int i2)`（L261-268）：`this.mNum = i2; if (i2 > 99) this.mText = "99+"; else this.mText = String.valueOf(i2);`。这是 TIM 实际 99+ 截断点。
  - `setRedNum(int)`/`setGrayNum(int)` 等公开样式方法内部使用 `updateNum`（`QUIBadge` 的 `onDraw` 绘制 `mText`/`mNum`）；QAux hook 该私有方法 before 并把 `mNum/mText` 直接设为精确值、`result=null`，即可绕过 99+。
- **徽标/文本更新汇合**：`com.tencent.widget.b`（`classes3.dex`，`public class b implements CustomWidgetConstants`）
  - `public static void a(QUIBadge,int i2,int i3,int i4,String str)`：switch 操作类型；case 3/7/9 用 `i4` 作为上限，`i3 <= i4` 才 `setRedNum(i3)`，否则 `setRedText(i4+"+")`；case 4 直接 `setRedNum(i3)`。
  - `public static void d(TextView,int i2,int i3,int i4,int i5,String str,boolean z)`：TextView 徽标 7 参版本，case 3/7/9 同样 `i3 > i5` 截断并调用 `RedWidgetUtil.fixTextViewLayout(textView,...)`；case 4 固定 `i3 > 99 ? "99+"`。
  - 类内有 `NEW`、`99+` 字符串，正好匹配 QAux `DexKit` 目标 `NCustomWidgetUtil_updateCustomNoteTxt` 的 trait `^NEW$` 与 filter `com/tencent/widget`；**JADX 无 `com.tencent.widget.CustomWidgetUtil` 类，实际目标是 `com.tencent.widget.b`**。
- **小程序/迷你界面数量**：`com.tencent.qqmini.sdk.core.utils.CustomWidgetUtil`（`classes16.dex`）
  - `public static void updateCustomNoteTxt(TextView textView, int i2)`：`i2 > 99 ? "99+" : String.valueOf(i2)`，设置 `textView` 文本/圆角背景。QAux 的 mini 分支要求 QQ≥8.9.63，未看到 TIM 条件，TIM 是否走此路径待验证。
- **群聊/总消息/私聊差异**：
  - QAux `ShowMsgCount`（`cc.ioctl.hook.msg`）在 TIM≥4.0.95 时：group badge 通过 `QUIBadge.updateNum`；总消息通过 `NCustomWidgetUtil_updateCustomNoteTxt` 对应的 `com.tencent.widget.b.a(QUIBadge,...)`（参数 `QUIBadge,int,int,int,String`）将 `args[3]=Int.MAX_VALUE`；mini 菜单与隐藏会话分支源码仅以 QQ 版本门控；私聊消息数没有看到单独 hook。
  - TIM 4.1 的 `QUIBadge` 是所有 `QUIBadge` 通用自定义 View；是否所有群/总/私聊位置都使用它，必须在真机逐页面验证（JADX 只证明类/方法存在与调用结构，不证明所有业务路径都经过）。
- **性能证据**：QAux 源码注释 `Peak frequency: ~172 invocations per second`（ShowMsgCount.kt L56）；`QUIBadge.onDraw` 是高频 Canvas 绘制，`updateNum` 可能每次徽标更新调用。hook 逻辑应只做字段赋值/整型比较，不分配对象、不打印日志、不遍历视图树；否则有掉帧风险。
- **进程/生命周期/异步**：主进程 UI 线程（徽标设置/绘制同步）；无网络/异步；UI 组件是 `QUIBadge`（自定义 View）及 `com.tencent.widget.b` 更新的 `TextView`。
- **UI 布局**：`QUIBadge` 的 `onDraw` 绘制背景/文字；`com.tencent.widget.b` 负责红点/数字/NEW 文案和 `TextView` 布局；群按钮/标题栏 badge 位于 AIO/会话列表/底栏组件中。

#### QAuxiliary 对照
- 文件：[ShowMsgCount.kt](C:/Users/Administrator/Documents/deepseek-harness/default-workspace/work/qaux/full/app/src/main/java/cc/ioctl/hook/msg/ShowMsgCount.kt)（GPL-3.0-or-later）；Hook 入口 `@FunctionHookEntry` + `CommonSwitchFunctionHook`，`targetProc = SyncUtils.PROC_ANY`；group badge 直接反射 `QUIBadge.updateNum`；总消息/其它走 DexKit `NCustomWidgetUtil_updateCustomNoteTxt` 和版本分支。
- 通用逻辑：绕过 99+ 上限、保留精确计数、最小宽度/布局修正。
- 专有依赖：DexKit 生成目标 `CCustomWidgetUtil_updateCustomNoteTxt_NT`、`AIOTitleVB_updateLeftTopBack_NT`、`NCustomWidgetUtil_updateCustomNoteTxt`，`Initiator`、`SyncUtils`、`HookUtils`、`EzXHelper`、`LayoutHelper`、`findViewByType` 等；还有多项 QQ 版本分支/`QQVersion`。
- 独立重实现：**可以**；TIM 4.1 群徽标直接 `QUIBadge.updateNum`；总消息可在确认调用路径后 hook `com.tencent.widget.b.a`/`d`；mini 若确认走 `CustomWidgetUtil.updateCustomNoteTxt` 可单独处理。不要复制 DexKit/框架；使用实际类名/签名和最小反射缓存。
- 需重找/确认：`com.tencent.widget.b.a(QUIBadge,int,int,int,String)` 在 TIM 4.1 是否负责所有总消息；`b.d(TextView,...)` 的 7 参版本是否被调用；私聊/隐藏会话/小程序路径未确认；`QUIBadge` 的所有 setter 是否都走 `updateNum`。
- 上游 TIM 分支：`requireMinTimVersion(TIM_4_0_95_BETA)` 用于 `QUIBadge.updateNum` 与 `NCustomWidgetUtil_updateCustomNoteTxt` 总消息分支；mini/隐藏会话分支只有 QQ 条件；QQ≥9.0.8/9.0.15 的分支不直接代表 TIM。

#### 可行性与风险
- **可行性：高（群徽标）/中（全场景）**；仅改显示文本，不改计数来源/会话状态；PM 需确认“具体数量”是否含总消息、私聊、隐藏会话。
- 风险：高频 hook 开销；TextView/QUIBadge 宽度不足导致布局重叠/裁切；与 `HideFrameTabUnreadHook` 同时开启时隐藏优先级；数字边界/负数/超大（`Int.MAX_VALUE`）不能溢出字符串；小程序/私聊差异误改；应当保留 `mNum` 真实整数供其他逻辑读取，不能只改文本。
- 主进程；无多进程必要性（`PROC_ANY` 仅上游通用声明）；JVM 可测 0/1/99/100/999/1000/`Int.MAX_VALUE` 等纯格式化，渲染/布局需真机。

---

### 2.4 消息复读增强

#### 现有 BT7274
无复读模块/配置 key；`AntiRecallHook` 只处理撤回；`AntiUpdateHook` 等不相关。

#### TIM 4.1.0.4050 实际证据
- **消息底部 UI 组件**：`com.tencent.mobileqq.aio.msglist.holder.component.msgfollow.AIOMsgFollowComponent`（`classes2.dex`）
  - 类声明：`public final class AIOMsgFollowComponent extends com.tencent.mobileqq.aio.msglist.holder.component.b implements View.OnClickListener`。
  - 字段 `private AIOMsgItem y`（当前消息）、`private final Lazy z`（ImageView）、`private final Context A`。
  - `public void S1(int i2, @NotNull com.tencent.aio.data.a.a msgItem, @NotNull List<Object> payloads)`（反编译 L201）：将 `msgItem` 转 `AIOMsgItem`，设置 `this.y`；检查 payloads 状态（`g2` 中的 `SEND_STATUS_PAYLOAD`/`DOU_TU_PAYLOAD`）后控制 `ImageView` 可见性。
  - `private final ImageView f2()`（L151）返回 `z.getValue()`；`public View T1()`（L222）返回 `f2()`。实际类没有名为 `getMsgRecord` 的方法（由 `AIOMsgItem` 提供）。
  - `AIOBubbleMsgItemVB.Y1` 在绑定组件时调用每个 component 的 `S1`（L554-560），因此 `S1` 在消息绑定/刷新时被执行。
- **消息对象**：`com.tencent.mobileqq.aio.msg.AIOMsgItem`（`classes2.dex`）：`public final MsgRecord getMsgRecord()`（L1320），`getMsgId()` 继承自 `com.tencent.aio.data.a.a`；`MsgRecord` 字段 `msgType`、`subMsgType`、`elements`、`peerUid`、`senderUid` 等（`MsgRecord` 类）。
- **复读实际发送/转发 API**：`com.tencent.qqnt.kernel.nativeinterface.IKernelMsgService`（`classes2.dex`）
  - `public void getMsgsByMsgId(Contact contact, ArrayList<Long> list, IMsgOperateCallback cb)`（L1917）。
  - `public void forwardMsg(ArrayList<Long> msgIds, Contact srcContact, ArrayList<Contact> dstContacts, HashMap<Integer,MsgAttributeInfo> attrs, IForwardOperateCallback cb)`（L1827）。
  - `public void sendMsg(long msgUniqueId, Contact contact, ArrayList<MsgElement> elements, HashMap<Integer,MsgAttributeInfo> attrs, IOperateCallback cb)`（L1456）。
  - `public long generateMsgUniqueId(int chatType, long time)`（L851）。
  - `com.tencent.qqnt.kernel.api.impl.MsgService` 的对应包装方法（`forwardMsg` L2208、`getMsgsByMsgId` L3320、`sendMsg` L5354、`generateMsgUniqueId` L851）表明原生异步调用链。
- **QAux 的复读调用链**：`RepeaterPlus.repeatByForwardNt(msgObj)` 先取 `contact`/`msgId`，`IKernelMsgService.getMsgsByMsgId(contact,[msgId],callback)`；回调中若消息首元素为 `picElement`/`marketFaceElement`/`structMsgElement`/`arkElement` 则 `forwardMsg`，否则 `generateMsgUniqueId` + `sendMsg`；所有调用均经 TIM 原生 service/callback；`isMessageRepeatable` 仅排除 `MSG_TYPE_WALLET`（注释 `red packet should not be repeated`）。
- **UI/生命周期**：`AIOMsgFollowComponent` 在 AIO 消息项底部；`S1` 同步 UI 绑定；点击复读后调用原生 service，回调异步；主进程；QAux 在 `S1` after 及返回 `ImageView` 的零参方法 after 中修改图标/点击，菜单路径为 `OnMenuBuilder` 装饰器。
- **消息类型/多媒体**：QAux `getTargetComponentTypes()` 列出 `ani_sticker/card/file/location/long_msg/market_face/mix/multi_forward/pic/reply/text/video`；实际 TIM `MsgRecord` 类型常量/元素类很多，`MsgElement` 有 `textElement`、`picElement`、`marketFaceElement`、`arkElement`、`structMsgElement` 等；完整类型映射需运行时/更多反编译。对红包/Ark/结构消息的转发/发送语义不能简单等同普通文本。

#### QAuxiliary 对照
- 文件：[RepeaterPlus.java](C:/Users/Administrator/Documents/deepseek-harness/default-workspace/work/qaux/full/app/src/main/java/cc/hicore/hook/RepeaterPlus.java)（qwq233 Universal License v2 + EULA），辅助 [Repeater.java](C:/Users/Administrator/Documents/deepseek-harness/default-workspace/work/qaux/full/app/src/main/java/cc/hicore/hook/Repeater.java)、[RepeaterHelper.java](C:/Users/Administrator/Documents/deepseek-harness/default-workspace/work/qaux/full/app/src/main/java/cc/hicore/hook/RepeaterHelper.java)、图标 Dialog。
- Hook 入口：`@FunctionHookEntry` + `BaseFunctionHook` + `SessionHooker.IAIOParamUpdate` + `OnMenuBuilder`；TIM≥4.0.95 分支 hook `AIOMsgFollowComponent` 的 `(int,? ,List)`/返回 ImageView 方法，旧版本走 `ChatAdapter1.getView` 等分支；另有 `CommonMenu`/`OnMenuBuilder` 菜单。
- 通用逻辑：点击复读入口、排除钱包、通过原生 service 取原消息并转发/发送、双触/延迟防抖。
- QAux 专有依赖：DexKit（`AbstractQQCustomMenuItem`、`VasAttrBuilder`）、`SessionHooker`/`SessionUtils`、`CustomMenu`、`MsgServiceHelper`、`KernelMsgServiceCompat`、`QAppUtils`、`XField/XMethod/Reflex`、`com.xiaoniu.dispatcher` 的 `OnMenuBuilder`/`ComponentType`、`RepeaterPlusIconSettingDialog` 等。
- 独立重实现：**可以但复杂**；UI 绑定点 `AIOMsgFollowComponent.S1` 与图像返回点已在 TIM 核实；发送必须通过 `IKernelMsgService`，不能复制 `ChatMessage` 对象直接调用 `sendMsg`；多媒体限制、异步回调、重复点击/失败提示需重新设计。`VasAttrBuilder`/`CustomMenu` 属 QAux 依赖，可改用简单 `HashMap<Integer,MsgAttributeInfo>` 或核实 TIM 需要的属性；不要复制框架。
- 需重找/确认：TIM 的完整消息元素类型→可复读策略、钱包/红包/Ark/Struct/合并转发等限制、`AIOMsgFollowComponent` 的 icon 实际位置/多布局模板、TIM 自身是否已有原生复读能力；QAux 的多媒体限制只来自 `isMessageRepeatable` 和 QAux `MsgConstants`，需逐类型验证。
- 上游 TIM 分支：`requireMinTimVersion(TIM_4_0_95_BETA)` 进入 `AIOMsgFollowComponent` 路径；QQ≥9.2.30 分支优先，不适用于 TIM；旧非 NT 分支在 TIM 4.1 不应使用。

#### 可行性与风险
- **可行性：中**；核心服务 API/消息组件已核实，但“哪些消息允许复读”与原生属性/发送参数需要大量真机测试。
- 风险：重复发送（快速点击/回调重试）；对红包、撤回、系统消息、Ark/小程序、合并转发等元素直接发送导致副作用或失败；`sendMsg` 的属性/uniqueId 参数不正确；异步回调失败的 UI 反馈；服务端频率/风控；访问消息内容需遵守隐私；无 TIM 数据写入但可能产生真实发送副作用（原型必须默认关闭且确认）。
- 主进程；原生调用异步；JVM 只能测类型决策/回调状态管理，UI 与真实发送必须真机/测试群。

---

### 2.5 中英文自动排版（Pangu）

#### 现有 BT7274
无 Pangu/排版模块或 key；无发送文本处理 hook。

#### TIM 4.1.0.4050 实际证据
- **文本元素**：`com.tencent.qqnt.kernel.nativeinterface.TextElement`（`classes.dex`）
  - `public String content`（L14）；`public LinkInfo linkInfo`、`atType/atUid/atNtUid/...` 等字段（L5-17）；`getContent()/setContent(String)`（L55/L103）。最终发送/显示文本承载在 `MsgElement.textElement.content`。
- **消息元素容器**：`com.tencent.qqnt.kernel.nativeinterface.MsgRecord`（`classes.dex`）有 `elements`（`ArrayList<MsgElement>`）；`MsgElement` 含 `textElement`、`picElement`、`arkElement` 等。
- **文本消息对象**：`com.tencent.mobileqq.aio.msg.AIOMsgItem`（`classes2.dex`）→ `com.tencent.mobileqq.aio.msg.y`（`classes2.dex`，`public class y extends AIOMsgItem implements m`）
  - `public y(@NotNull MsgRecord msgRecord)`（反编译 L236）；字段 `A1/t1/v1: CharSequence` 等文本缓存；`R()` 读取 `MsgRecord.elements[].textElement.content`（L397-410）；`e2()` 返回 `String.valueOf(t1)`（L554-556）。
  - 相关基类/同包类 `com.tencent.mobileqq.aio.msg.q`（`classes2.dex`，`public class q extends w`）内部 `b(ArrayList<MsgElement>, MsgElement, MsgElement)`、`r2` 等处理文本元素（JADX 输出中 `textElement.content` 在 L273-288）；`TextMsgContent`（`classes2.dex`）构造 `TextMsgContent(Context,View)`，`private boolean D(y, CharSequence)` 更新显示 CharSequence（L309-331），并有 `TextMsgContent.D` 等文本绑定路径。
- **发送/构造目标**：TIM 有 `TextElement`/`MsgElement` 数据模型，AIOMsgItem 的展示模型能读 `textElement.content`；但**没有在 TIM 4.1.0.4050 找到与 QAux `AIOTextElementCtor` 同名的类/方法/字段 `"d"`**。JADX `CLS AIOTextElement|AIOMsgElement` 返回 0；针对 `com.tencent.mobileqq.aio.msg` 类中搜索 `textElement` 仅命中 `TextMsgContent`、`ZPlanMsgItem`、`q`、`y`（没有 `AIOMsgElement$AIOTextElementCtor`）。因此 QAux 的 target 很可能依赖 QQ 版本/生成类，不能作为 TIM 4.1 的目标；**真正发送入口待重新定位**（候选方向：发送消息构造 `MsgRecord.elements`/`TextElement.content` 的 `AIOMsgService`/发送 VM 或 `IMsgUtilApi.createTextElement` 调用链，仍需反汇编确认）。
- **进程/生命周期/异步**：文本展示模型在 AIO UI 主进程、绑定/刷新同步；真正发送构造路径若在发送按钮/发送 VM，可能同步构造 `MsgRecord` 后异步 `IKernelMsgService.sendMsg`；当前未确认 `AIOTextElementCtor` 对应方法。

#### QAuxiliary 对照
- 文件：[Pangu.kt](C:/Users/Administrator/Documents/deepseek-harness/default-workspace/work/qaux/full/app/src/main/java/cc/microblock/hook/Pangu.kt)（qwq233 Universal License v2 + EULA；文件头明确 qwq233，不是普通 GPL）；`SendPangu` 为 `@FunctionHookEntry`/`CommonSwitchFunctionHook("sendMsgPangu", arrayOf(AIOTextElementCtor))`。
- Hook 入口：`DexKit.requireMethodFromCache(AIOTextElementCtor).hookBefore`；TIM≥4.0.95 取对象字段 `"d"` 作为 String，若文本不以 `，，`/`,,` 开头则 `processPangu(content)` 写回，否则去掉前两字符并写回。`isAvailable = QAppUtils.isQQnt()`。
- 通用逻辑：发送前取文本、判断用户跳过前缀、调用纯文本转换。
- 专有依赖：DexKit 生成目标 `AIOTextElementCtor`、`TimVersion`/`QQVersion`、`QAppUtils`、Xposed 框架、`xyz.nextalone.util` 反射工具；`pangu_spacing` 注释承认是 pangu.js 的不完整实现（L94-97），全角符号转换逻辑 L106-124 被注释掉，当前实现会改变符号/标点但未保护 URL/Markdown/代码块/Emoji/连续空格；它只有 `,,`/`，，` 前缀跳过，没有完整单条跳过 UI。
- 独立重实现：**可以且必须独立实现完整算法**；不复制上游正则/代码。建议实现保护区间分词器：先扫描并标记 URL（http/https、链接/裸链）、Markdown 行内/块语法（代码块 triple backtick、inline code、链接、图片、引用、列表等）、Emoji/短码/At/QQ 表情标记、连续空格/制表符/换行，然后只对未被保护的普通 CJK↔拉丁/数字边界插入空格，保留用户主动输入的标点、全角/半角选择权；提供全局开关、`sendMsgPangu` 配置、单条前缀跳过（沿用 `,,`/`，，`，但明确文档化）以及可选发送前预览/取消；Pangu 只做空白插入，尽量不改标点，避免破坏用户格式。
- 需完全重找 TIM 目标：**是**。QAux `AIOTextElementCtor`/字段 `"d"` 在 TIM 4.1 未确认；不要在 TIM 上盲目 hook 不存在的类；需要定位发送流程中改写 `TextElement.content` 的时机（发送前、构造 MsgRecord 前），并验证发送后 UI 显示/编辑框/引用/转发是否一致。
- 上游 TIM 分支：`requireMinTimVersion(TIM_4_0_95_BETA)` 仅用于字段名 `"d"` 的选择；目标类名是 DexKit 动态查找，不存在明确 TIM 分支类名；TIM 4.1.0.4050 尚不能确认该目标命中。

#### 可行性与风险
- **可行性：中（算法独立可行）/低（TIM 目标尚未确认）**；不能只因 `TextElement.content` 存在就宣称可发送前排版。
- 风险：错误修改 URL/Markdown/代码/Emoji/连续空格/用户标点；发送后无法撤回/编辑；重复转换；多消息分段/富文本/引用/回复；发送失败仍改了本地草稿；全局开关与单条跳过需 UI；发送路径若 hook 失败可能抛异常影响发送，必须 `L.safe` 包裹且可关闭；算法可做 JVM 大量单测，但 TIM 实际 hook 必须真机验证。
- 主进程；若在发送 VM 异步回调中处理需注意线程/顺序；当前不推荐首批。

---

### 2.6 禁言操作者显示

#### 现有 BT7274
无禁言操作者显示模块；已有 `ShowAccurateGaggedTimeHook`（仅格式化剩余时间）与 `AntiRecallHook` 等；无 key 冲突。

#### TIM 4.1.0.4050 实际证据
- **禁言事件入口**：`com.tencent.imcore.message.af`（`classes8.dex`，`public class af extends g`），内部类 `f`（smali `com/tencent/imcore/message/af$f.smali`，JADX 输出 `public class f extends g.a`）
  - 实际方法：`private boolean k(ArrayList<MessageRecord> arrayList, MsgInfo msgInfo)`（JADX L507-549）。
  - 方法读取 `msgInfo.vMsg` 字节数组；`byte b2 = bArr2[4]`；`QLog.d("Q.msg.BaseMessageProcessor", 2, "<---0x2dc push  groupCode:" + PkgTools.getLongData(msgInfo.vMsg, 0) + " subType:" + ((int)b2) + "msgSeq:" + ((int)msgInfo.shMsgSeq))`（L515-518）。
  - 分支：`b2 == 16/17/20/21` 走 `TroopTask/TROOP_TIPS_MSG_MANAGER` 解析；`b2 != 12 && b2 != 14` 才处理 15/6/11/13 等；**subType 12/14 在此方法内不做原生消息生成、返回 false**，所以 QAux 选择 hook 该方法 after 观察 subtype 12，再自行生成 **本地灰条**。
- **事件数据类**：`OnlinePushPack.MsgInfo`（`classes5.dex`）：`public byte[] vMsg`（L37）、`public long lFromUin`（L22）、`public long uMsgTime`（L33）、`public int uRealMsgTime`（L34）、`public short shMsgSeq`（L25）、`public short shMsgType`（L26）、`public long lMsgUid`（L24）等；方法 `getVMsg()` L133-134。QAux `GagInfoDisclosure` 在 after 中以 `param.args[1] as MsgInfo`、`msgInfo.get("vMsg")` 读取；`getLongData` 使用大端拼接（`shl 24/16/8/0`）。
- **QAux 实际字节布局**（`GagInfoDisclosure.kt` L131-141）：`vMsg[4].toInt() == 12`；`groupUin = getLongData(vMsg,0)`；`opUinTmp = getLongData(vMsg,6)`；`victimUinTmp = getLongData(vMsg,16)`；`victimTime = getLongData(vMsg,20)`；`opUin/victimUin` 对 `>0` 原值，否则取 `and 0xFFFFFFFFL`；`victimUin == "0"` 表示全员禁言（victimTime==0 关闭/否则开启）；`victimTime==0` 表示解除禁言，否则禁言时长秒数。对 TIM 4.1 仍需用真实 push 样本验证偏移、端序和 subtype 12 是否对应群禁言（静态代码+QAux 分支高度一致，但未动态抓包）。
- **本地灰条 API**：QAux 使用 `NtGrayTipHelper.NtGrayTipJsonBuilder`/`ContactUtils.getTroopMemberNick`/`RelationNTUinAndUidApi.getUidFromUin`/`NtGrayTipHelper.addLocalJsonGrayTipMsg`（QAux `bridge/ntapi/NtGrayTipHelper.java`，非 TIM 原生类）；它最终走 QAux 框架/反射。TIM 4.1 反编译中发现相关候选类（dex 字符串/refs）：`com.tencent.qqnt.graytips.local.LocalGrayTip`、`LocalGrayTip$LocalGrayTipBuilder`、`com.tencent.qqnt.graytips.api.INtGrayTipApi`，以及 `com.tencent.mobileqq.graytip.MessageForUniteGrayTip`/`IMessageForGrayTips`；**具体插入方法/参数/是否走本地 gray tip 需继续反编译确认**，不能直接复制 QAux `NtGrayTipHelper`。
- **进程/生命周期/异步**：QAux `targetProc=PROC_MAIN | PROC_MSF`；事件在消息推送处理链 `af.f.k` 中同步到达；本地灰条插入可能有异步 callback（`addLocalJsonGrayTipMsg` 回调 result/uin），需处理失败日志；若 qzone/多进程重复进入会重复生成灰条，需要按 `(groupUin, opUin, victimUin, victimTime, msgSeq)` 去重，并只在主 UI/合法会话插入。
- **UI**：灰条是群会话中本地生成的系统提示消息（`MessageForUniteGrayTip`/`LocalGrayTip` 类体系）；必须明确显示为本地提示（例如文案前缀/“本地提示”标记），不伪造服务端事件。

#### QAuxiliary 对照
- 文件：[GagInfoDisclosure.kt](C:/Users/Administrator/Documents/deepseek-harness/default-workspace/work/qaux/full/app/src/main/java/cc/ioctl/hook/chat/GagInfoDisclosure.kt)（GPL-3.0-or-later）；Hook 入口 `@FunctionHookEntry` + `CommonSwitchFunctionHook`；TIM≥4.0.95 分支 hook `DexKit.requireMethodFromCache(Hd_GagInfoDisclosure_Method)` after（trait `<---0x2dc push  groupCode:`），否则旧 `TroopGagMgr` 5 参方法；`isAvailable = QAppUtils.isQQnt()`。
- 通用逻辑：解析固定字节布局、拼操作者/目标/时间文案、区分全员/个人/解除禁言、生成灰条。
- 专有依赖：DexKit 目标、`NtGrayTipHelper`（构建 JSON + 本地灰条）、`AppRuntimeHelper`、`ContactUtils`、`ContactCompat`、`ChatTypeConstants`、`RelationNTUinAndUidApi`、`QQVersion/TIMVersion`、`HookUtils`/`Toasts` 等；大部分是 QAux 框架桥接。
- 独立重实现：**可以但需要补 TIM 本地灰条 API 映射**；字节解析可以独立重写并做 JVM 测试；灰条插入不能假设 QAux 的 `NtGrayTipHelper` 可用；建议先用最小不可见/仅日志原型验证事件解析和去重，再接入 TIM 实际 `LocalGrayTip`/`INtGrayTipApi`/`MessageForUniteGrayTip` 路径（需要进一步反编译）。
- 需完全重找：QAux target 指向 `com.tencent.imcore.message.af$f#k` 已用 trait 在 TIM 定位到实际方法（`af.f.k`）；**TIM 本地灰条插入方法仍需重找**；QQ 旧 `TroopGagMgr` 分支不适用于 TIM 4.1。
- 上游 TIM 分支：`requireMinTimVersion(TIM_4_0_95_BETA)` 使用 NT `Hd_GagInfoDisclosure_Method`；4.1.0.4050 命中。

#### 可行性与风险
- **可行性：中**（事件源已核实，本地灰条 API 未完成映射）。
- 风险：错误字节偏移/端序导致显示错人/错时间；subtype 12/14/不同 TIM 版本变化；全员/解除/重复事件；本地灰条被误认为服务端事件（必须加本地标记）；重复推送/双进程 hook 重复插入；`MessageForUniteGrayTip` 的插入可能影响消息列表/漫游/通知（应优先仅本地、不落库/不上报）；`ContactUtils` 获取昵称失败时 UIN 回退；和 `ShowAccurateGaggedTimeHook` 文案重复；必须真机抓真实禁言 push 验证。
- 主进程/`:MSF`（QAux 双进程；实际 `af` 载入进程需运行时确认）；本地插入异步；JVM 可测字节解析/文案/去重键，灰条 UI 必须真机。

---

### 2.7 大号 Emoji 发送行为控制

#### 现有 BT7274
无 Emoji/大号表情模块或 key；无相应 Hook。

#### TIM 4.1.0.4050 实际证据
- **真实判定类**：`com.tencent.mobileqq.aio.utils.t`（`classes10.dex`，`public final class t`）
  - 单例字段 `public static final t f79120a`（JADX 静态初始化 L20）。
  - `public final boolean b(@NotNull String content)`（反编译 L53-77）：循环扫描 content，检查 `QQSysFaceUtil`/`IEmojiSpanService.isValidEmojiFaceId(content,i4)`、`QQSysFaceUtil.convertToLocal`、`QQSysFaceUtil.isBigStickerById`，返回“恰好一个有效大贴纸 Emoji”的判断；日志 tag `"LottieCheckUtil"`，并打印 `is Valid EmojiFaceId`（L68）。该字符串与 QAux `EmoMsgUtils_isSingleLottie_QQNT` 的 trait 精确一致。
  - `public final boolean a(int i2)`（L40-52）：将 server emoji id 转 local 后调用 `QQSysFaceUtil.isBigStickerById`，是单个 Emoji 资源的判定辅助。
- **调用语义**：`b(String)` 返回 true 表示输入内容被视为单个大号 Emoji（Lottie/大贴纸）条件；TIM 的发送/输入路径使用该判定决定大号表情行为。QAux 在 `isSingleLottieMethod` before 将 `result=false`（TIM 4.1 `QAppUtils.isQQnt` 且未达到 QQ 9.2.30 分支），因此**关闭大号 Emoji** = 让该判定永远不成立，发送普通 Emoji，而不是把 Emoji 转贴纸。`Emoji2Sticker` QAux 的类名容易误导：其功能名实际是“关闭大号Emoji”，没有转贴纸逻辑。
- **进程/生命周期/异步**：输入/发送校验在主进程 UI 线程同步；无网络；调用者位于 Emoji 输入/发送逻辑（具体 caller 尚未在 JADX 展开，需运行时栈确认）。
- **UI**：无新 UI；影响输入框/发送后大贴纸展示；表情面板本身不修改。

#### QAuxiliary 对照
- 文件：[Emoji2Sticker.kt](C:/Users/Administrator/Documents/deepseek-harness/default-workspace/work/qaux/full/app/src/main/java/me/ketal/hook/Emoji2Sticker.kt)（AGPL-3.0-or-later + EULA）；Hook 入口 `@FunctionHookEntry` + `CommonSwitchFunctionHook(arrayOf(EmoMsgUtils_isSingleLottie_QQNT))`；TIM≥4.0.95 可用；`DexKit.requireMethodFromCache(EmoMsgUtils_isSingleLottie_QQNT)`；TME 分支将匹配方法 before `result=false`；QQ 旧分支 after 设置 `singleAniSticker=false`（TIM 4.1 不适用）。
- 通用逻辑：关闭单个大号 Emoji 的判定。
- 专有依赖：DexKit 目标 `EmoMsgUtils_isSingleLottie_QQNT`、`QAppUtils`、`EzXHelper`、`QQVersion/TIMVersion`、`CommonSwitchFunctionHook`。
- 独立重实现：**可以**，TIM 目标已核实为 `com.tencent.mobileqq.aio.utils.t.b(String)`；用一个 `XposedBridge.hookMethod`/`findAndHookMethod` before 返回 false 即可；不需要 DexKit/QAux 框架；不复制上游代码。
- 需完全重找：**不需要**（类/方法已核实）；需要确认调用者/输入路径和默认开关状态。
- 上游 TIM 分支：`requireMinTimVersion(TIM_4_0_95_BETA)` 使功能可用；`QAppUtils.isQQnt()` 走 NT 逻辑；TIM 4.1 未进入 QQ≥9.2.30 特殊分支，结果置 false。

#### 可行性与风险
- **可行性：高**；唯一目标是 `t.b(String)` 的布尔结果，无消息数据修改、无网络、无多进程。
- 风险：仅关闭大号 Emoji 条件；不是禁止发送 Emoji、不是转贴纸；需确认 TIM 4.1 输入/发送路径确实调用 `t.b`（字符串 trait 强证据，仍需真机验证）；Hook 失败只影响该功能，但必须用 `L.safe` 防止影响输入；与其他 Emoji/输入 Hook 不冲突（现有 BT 无 Emoji hook）。
- 主进程；无异步；JVM 无法直接测 `QQSysFaceUtil`（Android 依赖），可测纯规则包装；必须真机验证单 Emoji/多 Emoji/普通文本/贴纸。

---

### 2.8 群消息快捷设精华

#### 现有 BT7274
无精华设置/标题栏精华入口模块或 key；`NOTICE.md` 明确 `TimBarAddEssenceHook` 未纳入。

#### TIM 4.1.0.4050 实际证据
- **QAux 实际 hook 的标题栏组件**：`com.tencent.tim.aio.titlebar.TimRight1VB`（`classes18.dex`，`public final class TimRight1VB extends com.tencent.c.a.b.a<com.tencent.mobileqq.aio.title.right1.a, Right1UIState>`）。
  - `public RedDotImageView V1(@NotNull com.tencent.a0.a.c.a createViewParams)`（反编译 L169-175）：`return T1()`；`private final RedDotImageView T1()`（L91-92）返回 `(RedDotImageView) this.x.getValue()`；`public /* bridge */ View J(com.tencent.a0.a.c.a aVar)`（L128-131）调用 `V1`；`public void Q0()`（L134-144）初始化点击监听和图片资源。
  - QAux `TimBarAddEssenceHook` 通过 `Initiator.loadClass("com.tencent.tim.aio.titlebar.TimRight1VB").findMethod { returnType == RedDotImageView }`，实际命中 `V1`；after 中取 `param.result as View`，在父 `ViewGroup` 添加 `ImageView`（图标 `qui_tui_brand_products`），点击打开 `com.tencent.mobileqq.activity.QQBrowserDelegationActivity`，URL：
    `https://qun.qq.com/essence/index?gc=<troopUin>`（`TimBarAddEssenceHook.kt` L66-109）。
  - **结论：QAux 的“TimBarAddEssenceHook”只是“标题栏添加打开群精华页面的入口”，并没有调用 TIM 原生“设为精华”的 API，也不是消息工具栏快捷设精华。**
- **实际精华原生 API（存在但未被 QAux 调用）**：`com.tencent.qqnt.kernel.nativeinterface.IKernelGroupService`（`classes2.dex`）
  - `public void addGroupEssence(DigestReq digestReq, IDigestCallback iDigestCallback)`（L301-302，native_addGroupEssence L27）。
  - `public void removeGroupEssence(DigestReq digestReq, IDigestCallback iDigestCallback)`（L836-837）。
  - 同服务有 `isEssenceMsg(EssenceKey, ICheckEssenceCallback)`、`fetchGroupEssenceList(...)`、`getSwitchStatusForEssenceMsg(long, ...)`。
  - `com.tencent.qqnt.kernel.nativeinterface.DigestReq`（`classes17.dex`，smali）：字段 `public long groupCode`、`public int msgRandom`、`public int msgSeq`；构造函数无参。
  - `com.tencent.qqnt.kernel.nativeinterface.IDigestCallback`（`classes17.dex`）：`public abstract void onResult(int result, String errMsg, DigestRsp rsp)`（反编译/接口签名）。
  - `com.tencent.qqnt.aio.adapter.api.impl.AIOEssenceApiNtImpl`（`classes16.dex`）：`getEssenceMenuType(AIOMsgItem)` 返回 0；`onEssenceMenuClicked(Context, AIOMsgItem, boolean)` 仅参数检查（无实际操作）；`setEssenceMsgFromFullScreen(MsgRecord)` 仅参数检查（无实际操作）——说明 TIM 4.1 的这个 AIO 适配实现没有可直接复用的菜单逻辑。
  - `com.tencent.mobileqq.troop.essence.api.impl.TroopEssenceMsgApiImpl`（`classes23.dex`）：只提供 handler 类与跳转灰条信息（`getEssenceMsgHandlerClz`/`getGrayTipsToDetailsWebActionInfo`），没有设精华请求封装。
- **权限/服务端/UI/生命周期**：
  - `addGroupEssence`/`removeGroupEssence` 是 kernel native 接口，实际权限（群主/管理员/群开关/是否允许设精华）由 TIM/服务端校验；客户端不能绕过。`IDigestCallback.onResult(result,errMsg,DigestRsp)` 是唯一成功/失败反馈来源，必须异步/主线程提示，不能假定成功。
  - 需要把消息工具栏扩展入口（消息菜单/多选/长按）映射到实际 TIM 4.1 的菜单构建器（尚未定位）；`TimRight1VB` 只是标题栏，不是消息菜单。
  - 无 QAux quick-set 调用可参考；`AIOEssenceApiNtImpl` 无实际实现；因此快捷设精华需要独立寻找消息菜单入口、调用 native Add API，并校验权限/开关/反馈。

#### QAuxiliary 对照
- 文件：[TimBarAddEssenceHook.kt](C:/Users/Administrator/Documents/deepseek-harness/default-workspace/work/qaux/full/app/src/main/java/me/hd/hook/TimBarAddEssenceHook.kt)（GPL-3.0-or-later）；Hook 入口 `@FunctionHookEntry` + `CommonSwitchFunctionHook` + `SessionHooker.IAIOParamUpdate`；可用条件 `requireMinTimVersion(TIM_4_0_95_BETA)`；hook `com.tencent.tim.aio.titlebar.TimRight1VB` 返回 `RedDotImageView` 的方法 after；点击仅打开群精华网页 URL。
- 通用逻辑：标题栏添加图标、获取 `AIOParam` 的 `peerUid` 作为群号、打开内置浏览器。
- 专有依赖：`SessionHooker`/`SessionUtils`、`IAIOParamUpdate`、`Initiator`、`Toasts`、`LayoutHelper`、`getIdentifier`、`QQBrowserDelegationActivity`、AndroidX `children`、`RelativeLayout` 布局；无原生设精华 API 调用。
- 独立重实现：标题栏页面入口可以独立实现（已核实 `TimRight1VB.V1`），但它**不是**任务要求的快捷设精华；快捷设精华需要另行实现，不能把 QAux 此 hook 当成方案。原生 API 已核实 (`IKernelGroupService.addGroupEssence`)；请求 DTO (`DigestReq`) 字段/回调已核实；消息菜单入口/权限提示/服务端失败反馈未完成。
- 需完全重找：消息工具栏（AIO 菜单）快捷设精华入口；TIM 当前群管理员权限/群精华开关的读取路径；实际 `DigestRsp`/`DigestErrCode` 语义；`IKernelGroupService` 服务获取路径（`IKernelService`/`getGroupService` 或现有 runtime）及进程。
- 上游 TIM 分支：`requireMinTimVersion(TIM_4_0_95_BETA)`；TIM 4.1.0.4050 满足；QAux 仅有标题栏入口，不覆盖快捷设精华。

#### 可行性与风险
- **可行性：低（需要新的 UI/权限研究，不可直接列为可原型功能）**；标题栏入口本身高可行但不是所需功能；native API 存在，但入口、权限判断、错误反馈均未确认。
- 风险：绕过管理员/群开关/服务端校验（必须避免）；错误构造 `DigestReq`（`groupCode/msgRandom/msgSeq`）导致设错消息/失败；异步失败不提示；`AIOEssenceApiNtImpl` 是空实现可能误导；标题栏与消息菜单 UI 注入可能冲突；服务端频率/操作审计。
- 主进程 UI + native async callback；JVM 可测请求构造/错误码映射（若后期确认），必须真机管理员/普通成员/群开关关闭矩阵。

---

## 3. QAuxiliary 对照汇总

| 功能 | QAux 文件 / Hook 入口 | 通用逻辑 | 专有框架/依赖（不能直接搬） | 可独立重实现 | 需重找 TIM 目标 | 上游 TIM 分支 | 文件许可（见文件头） |
|---|---|---|---|---|---|---|---|
| NoSeq | `PromptForNoSeqMessage.kt`；`BaseBubbleBuilderHook` 的 `OnBubbleBuilder` 装饰器，`AIOBubbleMsgItemVB` 绑定后注入 TextView | 状态 `==3`、灰条过滤、添加提示 View | EzXHelper/XPopup/AndroidX ConstraintLayout/BaseBubbleBuilderHook 框架 | 是 | 否（类/绑定已核实；根布局细节/灰条常量待验证） | `TIM_4_0_95_BETA` 分支 | GPL-3.0-or-later |
| 多选撤回 | `MultiActionHook.kt`；`TimMultiSelectBarVB.J` after、VM `L` before、sentinel `-114514` | 选中列表、分片调用原生 recall、反馈 | DexKit（多个目标）、SessionHooker、MsgServiceHelper/KernelMsgServiceCompat、QAppUtils、FaultyDialog、资源 R.id | 可（需重新设计更可审计入口，避免 sentinel） | 部分（多选目标已核实；父类 `L1`/服务获取/UI 父布局待验证） | `TIM_4_0_95_BETA` 分支 | AGPL-3.0-or-later + EULA |
| 数量显示 | `ShowMsgCount.kt`；`QUIBadge.updateNum` before；`NCustomWidgetUtil_updateCustomNoteTxt`/DexKit | 绕过 99+、保留精确数字、调整文字宽度 | DexKit 生成目标、HookUtils/EzXHelper、SyncUtils、LayoutHelper、版本工具 | 是（TIM 直接类/方法） | 部分（总消息/小程序的 TIM 路径待验证） | `TIM_4_0_95_BETA` 分支；mini 等仅 QQ 门控 | GPL-3.0-or-later |
| 复读 | `RepeaterPlus.java`（+Repeater/Helper）；`AIOMsgFollowComponent` after/菜单 OnMenuBuilder；原生 getMsgsByMsgId/forwardMsg/sendMsg | 点击取原消息、按类型转发/发送、防抖 | DexKit、SessionHooker、CustomMenu、MsgServiceHelper、KernelMsgServiceCompat、VasAttrBuilder、OnMenuBuilder/ComponentType、图标 Dialog | 可但复杂 | 部分（消息组件/native API 已核实；菜单和类型策略待验证） | `TIM_4_0_95_BETA` 分支；QQ≥9.2.30 分支不适用 | qwq233 Universal v2 + EULA |
| Pangu | `Pangu.kt`；`SendPangu` hook DexKit `AIOTextElementCtor`，字段 `"d"` | 取发送文本、跳过 `,,`/`，，`、空格转换 | DexKit 生成目标、TimVersion/QQVersion、QAppUtils；算法本身为不完整 pangu.js 风格正则 | 是（但必须独立重写完整保护算法） | **是**（TIM 4.1 未找到该目标） | `TIM_4_0_95_BETA` 仅决定字段名 | qwq233 Universal v2 + EULA |
| 禁言操作者 | `GagInfoDisclosure.kt`；DexKit `Hd_GagInfoDisclosure_Method` after（`af.f.k`），或旧 TroopGagMgr | 字节解析、文案拼接、全员/个人/解除 | DexKit、NtGrayTipHelper/AppRuntimeHelper/ContactUtils/ContactCompat/RelationNTUinAndUidApi/HookUtils | 解析可；本地灰条需重找 API | 事件源已核实；本地灰条 API 待确认 | `TIM_4_0_95_BETA` 分支 | GPL-3.0-or-later |
| 大号 Emoji | `Emoji2Sticker.kt`；DexKit `EmoMsgUtils_isSingleLottie_QQNT` before，TIM 分支 result=false | 单个大 Emoji 判定取反 | DexKit、QAppUtils、EzXHelper、TIMVersion/QQVersion | 是（TIM 目标已核实） | 否（`t.b` 已核实；调用路径待真机） | `TIM_4_0_95_BETA` 分支 | AGPL-3.0-or-later + EULA |
| 群快捷设精华 | `TimBarAddEssenceHook.kt`；`TimRight1VB` 返回 RedDotImageView 方法 after | 仅添加标题栏图标并打开精华网页 | SessionHooker/IAIOParamUpdate、SessionUtils、Initiator、Toasts、LayoutHelper、getIdentifier、AndroidX children | 标题栏入口可；**快捷设精华无上游实现** | 是（消息菜单入口/权限/native 服务获取未确认） | `TIM_4_0_95_BETA` | GPL-3.0-or-later |

**许可证提示**：BT7274 当前为 AGPL-3.0 + `LICENSE-QAUXILIARY.md`；QAux 文件头存在 GPL-3.0-or-later、AGPL-3.0-or-later + EULA、qwq233 Universal v2 + EULA 等不同声明。上述研究未复制任何上游源码；后续若考虑复用，必须先做许可证/署名/修改声明审查并保留第三方许可副本；优先按本报告的 TIM 目标独立实现。

---

## 4. 可行性 / 风险矩阵

| 功能 | TIM 4.1.0.4050 可行性 | QQ/TIM NT 依赖 | Android 8–17 风险 | Hook 失败影响 | UI/消息数据/重复发送风险 | 多进程 | JVM 测试 | 必须真机 |
|---|---|---|---|---|---|---|---|---|
| NoSeq 提示 | 高 | TIM NT（MsgRecord/AIO） | 中：根布局/Constraint 差异；Android 版本 View 行为 | 低（本地提示不显示，不阻断消息） | 中：重复/错位提示；不改消息数据；无发送 | 否（主） | 是（状态分类/文案） | 是 |
| 多选撤回 | 中 | TIM NT | 中：多选栏父布局/资源 ID 差异 | 中：误拦意图/按钮失效；应仅命中自己的入口 | 高：重复请求、服务端权限/时限、anti-recall 冲突 | 否（主） | 是（选择/分片/状态） | 是 |
| 数量显示 | 高（群）/中（全路径） | TIM NT（QUIBadge/widget b） | 低：自定义 View/字体测量；旧系统无 Monet 等 | 低（显示不更新/布局溢出） | 中：高频掉帧/裁切；hideTabUnread 交互；不改真实计数 | 可选（PROC_ANY 上游） | 是（格式化） | 是 |
| 复读 | 中 | TIM NT（AIOMsgItem/IKernelMsgService） | 中：消息类型/元素结构 | 中：点击无反应/异常需 L.safe | 高：重复发送、钱包/Ark/多媒体限制、异步失败 | 否（主） | 是（类型策略） | 是 |
| Pangu | 低（目标未明）/中（算法） | TIM NT/文本元素 | 中：文本 UI/发送链 | 中高：发送文本/草稿异常 | 高：URL/Markdown/代码/Emoji/标点破坏；需跳过 | 否（主） | 是（算法大量） | 是 |
| 禁言操作者 | 中 | TIM NT/legacy push | 中：push 字节/灰条类 | 中：仅本地提示失败；需 L.safe | 中高：错人/错时长、重复灰条、误认服务端事件 | 主/`:MSF`（待确认） | 是（字节解析/文案/去重） | 是 |
| 大号 Emoji | 高 | TIM NT | 低 | 低（仅大 Emoji 表现） | 低：不影响普通发送；不要误称转贴纸 | 否（主） | 有限（Android QQSysFaceUtil） | 是 |
| 群快捷设精华 | 低（快捷设）/高（标题栏入口） | TIM NT + native group API | 中：群权限/菜单 UI | 中：需 L.safe；不绕权限 | 高：服务端失败/设错消息/越权；回调反馈 | 否（主） | 有限（请求/错误码） | 是（多身份矩阵） |

---

## 5. 推荐首批 2–3 项及最小原型方案

### 首批建议
1. **NoSeq 消息提示**（目标最明确、纯本地展示；显式限定 `sendStatus==3`）。
2. **关闭大号 Emoji**（目标单方法，代码量最小，无数据/发送副作用）。
3. **显示具体消息数量**（目标徽标类/方法已核实；需先聚焦群徽标，再验证总消息/私聊路径）。

暂不把 **多选撤回 / 复读 / Pangu / 禁言操作者 / 群快捷设精华** 放入首批：前两者需处理 UI 框架与原生回调/发送副作用；Pangu 目标未找到；禁言本地灰条 API 未映射；群快捷设精华的 QAux 参考并不是该功能。

### 原型 1：NoSeq 消息提示
- **配置**：新增独立开关（默认关闭，后续阶段才改 Config/FeatureRegistry；本轮不实现）；不改已有 key。
- **目标**：TIM 主进程，hook `com.tencent.mobileqq.aio.msglist.holder.AIOBubbleMsgItemVB.Y1(int,com.tencent.aio.data.a.a,List<Object>,Bundle)` after（或确认后的对应绑定方法）；`args[1]` 转 `AIOMsgItem`，`getMsgRecord()` 读取 `sendStatus`。
- **状态分类（必须实现为独立纯函数，可 JVM 测试）**：
  ```text
  status=0 -> 发送失败（若产品决定提示）
  status=1 -> 发送中（不提示失败）
  status=2 -> 发送成功（不提示）
  status=3 -> NoSeq：显示“这条消息可能未成功发送！”（上游语义）
  其他/缺失 -> 未知，不显示发送失败
  ```
  `服务端拒绝/拦截` 没有单独确认的状态值，不能映射成 NoSeq；原型先只对 `3` 展示 NoSeq 文案。`0` 的“发送失败”提示若要加入，需独立产品确认并避免与 `3` 混用。
- **视图**：在 `AIOBubbleMsgItemVB` 根 View（先真机确认 `getHostView`/`E` 类型）追加一个带固定 tag/id 的 `TextView`（可无 AndroidX 依赖，使用 `FrameLayout`/`LinearLayout` 参数；若根为 ConstraintLayout 则使用已有约束 API 或简单底部插入并在真机检查重叠）。绑定前先移除/复用旧 tag，禁止重复添加；`L.safe` 包裹，异常不影响 TIM。
- **不做**：不修改 `MsgRecord`、不发送网络请求、不伪造服务端状态、不改 `sendStatus`；不复制 QAux 的 Builder/Bridge；不触碰其它 7 项。
- **验证**：JVM 测纯状态分类（0/1/2/3/未知/缺字段）；真机弱网/正常/服务端拒收、群/私聊、收发双方、灰色系统提示、滚动复用/重复绑定；关闭开关后无 UI 改动/无异常；检查诊断日志不记录消息内容。

### 原型 2：关闭大号 Emoji
- **配置**：独立开关（默认关闭；后续阶段才接入 Config/FeatureRegistry），语义写清楚“关闭大号 Emoji（使其按普通 Emoji 发送）”，**不是“Emoji 转贴纸”**。
- **目标**：TIM 主进程 `com.tencent.mobileqq.aio.utils.t` 单例 `f79120a`；hook `public final boolean b(@NotNull String content)` before；命中时 `param.result = false`。不要 hook `a(int)`/修改 `QQSysFaceUtil` 全局状态。
- **实现方式**：按实际方法签名 `findAndHookMethod` 或 `findMethod` + `XposedBridge.hookMethod`；缓存 class/method；`L.safe("mod:emoji")` 包裹；仅当配置开启时安装。
- **验证**：单 Emoji、双 Emoji、普通文本、普通 QQ 表情、贴纸/大表情、复制粘贴/输入法输入；对比开关前后发送结果；确认只是不触发单个大号 Emoji 判定、不影响普通发送与原生表情面板；任何 Hook 异常只影响该开关。JVM 可测纯包装决策（但实际 `QQSysFaceUtil` 依赖 Android，最终必须真机）。

### 原型 3：显示具体消息数量（先群徽标）
- **配置**：独立开关（默认关闭，后续阶段才接入 Config/FeatureRegistry）；不改 `HideFrameTabUnreadHook` 的隐藏逻辑。
- **目标**：
  1. `com.tencent.mobileqq.aio.utils` 不相关；数量目标为 `com.tencent.mobileqq.quibadge.QUIBadge.updateNum(int)`（私有，主进程）；before 缓存 `mNum`/`mText` 字段，设置为 `i2` 与 `i2.toString()`，`param.result=null`（保留原始整数计数，不改变其他状态）。
  2. 对 `com.tencent.widget.b.a(QUIBadge,int,int,int,String)`（5 参）before 将 `args[3]` 临时设为 `Int.MAX_VALUE`，避免其 `i3 <= i4` 99+分支；不要全局替换所有文本。
  3. 若真机确认总消息走 `com.tencent.widget.b.d(TextView,int,int,int,int,String,boolean)`，再单独评估其 `args[4]`（上限）与 TextView 布局，不与 mini/隐藏会话路径混在一起。
- **UI/性能**：缓存反射 Field/Method；before 只做整型比较/字段赋值/字符串仅在需要时生成；避免每秒百次以上时创建新对象/打日志；若 hook `QUIBadge.updateNum` 后显示宽度变化，沿用 TIM 自己的 `requestLayout/invalidate`，不直接改 View 尺寸；与 `HideFrameTabUnreadHook` 同时开启时保持隐藏优先（若隐藏方法直接吞掉调用，数量 hook 不应反向显示）。
- **验证**：JVM 测 0/1/99/100/999/1000/`Int.MAX_VALUE` 格式化与上限分支；真机群聊/会话列表/标题栏/总消息/私聊/小程序（判断是否实际走该路径）、开启/关闭 `hideTabUnread`、滚动/后台恢复；观察掉帧/内存分配；不要仅凭 `QUIBadge` 类存在就宣称覆盖所有数量 UI。

---

## 6. 尚未确认的证据与待验证事项

1. **运行时 Hook 实验**：本轮只有 JADX 静态证据与 dex 字符串检索，没有在 TIM 4.1.0.4050 真机运行原型，所有 UI/原生回调/进程归属需 LSPosed 真机日志确认。
2. **NoSeq**：`AIOBubbleMsgItemVB.getHostView()` 的继承/公开性（QAux 有 fallback）未在 JADX 类中直接看到；`AioSenderBubbleTemplateBinding` 根布局是否 ConstraintLayout、子节点 ID/左右对齐需真机 UI 树；TIM `MsgRecord.msgType` 灰条常量值待确认；`sendStatus` 是否存在 >3 的未知/服务端拒绝枚举未确认。
3. **多选撤回**：`TimMultiSelectBarVB` 继承链的 `L1` 方法实际签名/可见性、父类 `com.tencent.c.a.b.a` 未完整反编译；`b.L` 是桥接方法，拦截所有 `mvi.a` 的行为需真机验证；`c.h` sentinel `-114514` 是否与其他调用冲突；选中列表在工具栏打开/切换时的异步时序；服务端撤回权限/频率/失败码；`AntiRecallHook` 与 own recall 推送的联合行为。
4. **数量**：`com.tencent.widget.b.a/d` 的每组参数与 TIM 实际调用路径（群/总/私聊/标题栏/隐藏会话/小程序）尚未逐页验证；`QUIBadge.updateNum` 是否覆盖所有徽标 setter；`HideFrameTabUnreadHook` 同时开启时优先级；高频性能无真机测量。
5. **复读**：TIM 具体 `MsgRecord.msgType`/元素类型与 QAux `getTargetComponentTypes` 的完整映射、钱包/Ark/Struct/合并转发/撤回消息的限制；`IKernelMsgService` 获取路径/属性 map（`HashMap<Integer,MsgAttributeInfo>`）在 TIM 4.1 的实际构造；异步回调失败/重复点击；菜单扩展入口 `OnMenuBuilder` 在 TIM 的实际实现。
6. **Pangu**：QAux `AIOTextElementCtor`（字段 `"d"`）在 TIM 4.1 未找到对应类/方法；实际发送前改写 `TextElement.content` 的目标尚未定位；TIM 发送是否在 `MsgRecord.elements` 构造前经过 `IMsgUtilApi.createTextElement`/发送 VM；完整保护算法需重新设计并验证 URL/Markdown/代码块/Emoji/连续空格/标点；无上游完整算法可复用。
7. **禁言操作者**：TIM 实际 `LocalGrayTip`/`INtGrayTipApi`/`MessageForUniteGrayTip` 的本地灰条插入方法、参数、回调、是否落库/漫游未确认；`af.f.k` 所在进程集合（main/MSF）待真机确认；subtype 12/14 的真实 push 字节偏移/端序需抓包对照；全员禁言/解除禁言/重复提示/昵称失败回退。
8. **大号 Emoji**：TIM 4.1 输入/发送路径对 `com.tencent.mobileqq.aio.utils.t.b(String)` 的实际调用点未反编译展开；需确认 TIM 4.1 与 QAux `TIM_4_0_95_BETA` 分支一致；Android 8–17 的 `QQSysFaceUtil` 资源/API 行为需真机。
9. **群快捷设精华**：QAux 仅标题栏打开网页；实际消息工具栏（长按/多选/AIO 菜单）设精华入口未找到；TIM 4.1 `AIOEssenceApiNtImpl` 的 `getEssenceMenuType=0`/空实现意味着需要独立调用 `IKernelGroupService.addGroupEssence(DigestReq, IDigestCallback)`；`IKernelGroupService` 获取路径、管理员权限/群开关判断、`DigestRsp`/`DigestErrCode` 语义与实际失败反馈未确认；不能用标题栏 URL 当作快捷设精华。
10. **JVM 与真机边界**：纯决策/字节解析/格式化/算法可做 JVM 单测；真实 TIM 类加载、资源/布局、Hook 异常、原生异步发送、服务端权限/接口限制必须在真机/测试群验证；不得以编译通过代替。

---

## 7. 本次证据来源索引

- TIM 样本：`C:\Users\Administrator\Downloads\Programs\tim_4.1.0.4050.apk`。
- JADX 目标反编译证据（工作区外部，未放入仓库）：
  - `work/tim/r3_out/code/com_tencent_tim_aio_inputbar_TimMultiSelectBarVB.java`（classes18）
  - `work/tim/r3_out/code/com_tencent_tim_aio_titlebar_TimRight1VB.java`（classes18）
  - `work/tim/r3_out/code/com_tencent_mobileqq_aio_msglist_holder_component_msgfollow_AIOMsgFollowComponent.java`（classes2）
  - `work/tim/r3_out/code/com_tencent_mobileqq_quibadge_QUIBadge.java`（classes3）
  - `work/tim/r3_out/code/com_tencent_mobileqq_aio_msg_AIOMsgItem.java`、`...AIOBubbleMsgItemVB.java`、`...AioSenderBubbleTemplateBinding.java`
  - `work/tim/r4_out/code/com_tencent_imcore_message_af.java`（classes8）
  - `work/tim/r4_out/code/com_tencent_mobileqq_aio_utils_t.java`（classes10）
  - `work/tim/r4_out/code/com_tencent_widget_b.java`（classes3）
  - `work/tim/r4_out/code/com_tencent_qqnt_kernel_nativeinterface_MsgConstant.java`（classes17）
  - `work/tim/r4_out/code/com_tencent_qqnt_aio_menu_processor_MenuReplyProcessor.java`（classes16）
  - `work/tim/r4_out/code/com_tencent_mobileqq_aio_input_multiselect_{a,b,c}.java`（classes9）
  - `work/tim/r4_out/code/com_tencent_qqnt_kernel_nativeinterface_IKernelMsgService.java`、`com_tencent_qqnt_kernel_api_impl_MsgService.java`（classes2）
  - `work/tim/r6_out/code/com_tencent_mobileqq_aio_msg_{q,y,TextMsgContent}.java`（classes2）
  - `work/tim/r7_out/code/com_tencent_mobileqq_aio_msglist_holder_component_multifoward_b.java`（classes9）
  - `work/tim/r7_out/code/com_tencent_qqnt_kernel_nativeinterface_MsgRecord.java`、`TextElement.java`（classes.dex）
  - `work/tim/r7_out/code/OnlinePushPack_MsgInfo.java`（classes5）
  - `work/tim/r9_out/code/com_tencent_qqnt_kernel_nativeinterface_IKernelGroupService.java`（classes2）
  - `work/tim/r9_out/code/com_tencent_mobileqq_troop_essence_api_impl_TroopEssenceMsgApiImpl.java`（classes23）
  - `work/tim/r9_out/code/com_tencent_qqnt_aio_adapter_api_impl_AIOEssenceApiNtImpl.java`（classes16）
  - 搜索日志：`work/tim/r1_search.log`～`r9_search.log`；QAux 源码：`work/qaux/full/app/src/main/java/...`（文件头许可证及 NOTICE 引用）。
- 当前 BT7274 代码基线：`work/ui2_stage2/bt7274-ui20`，FeatureRegistry/HookEntry/hooks 检查见第 1 节；本轮未修改任何业务代码。
