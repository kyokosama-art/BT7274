# BT7274 Flagship Evolution 阶段 D — TIM 功能研究 R2

> 编制日期：2026-12-28  
> 目标样本：TIM `com.tencent.tim` 4.1.0.4050（versionName 4.1.0，versionCode 4050）  
> 代码基线：`work/ui2_stage2/bt7274-ui20`，分支 `round3/engineering-excellence`  
> 文档性质：离线静态研究；本轮交付仅新增本文件，未修改源码、现有文档、测试、构建文件，未 commit/push。  
> 关系：本文件是 [TIM_FEATURE_RESEARCH_R1.md](TIM_FEATURE_RESEARCH_R1.md) 的续篇；R1 已完整论证的事实这里只引用结论或补充本轮核对点，不整篇重抄。Prototype 1「关闭大号 Emoji」已按任务书由用户完成真机验证并正式验收通过，本文件不将其重新列为候选，也不重复计分。

---

## 0. 结论速览

本轮的硬结论是：**阶段 D 先立 D-01「NoSeq／可能未成功发送提示」与 D-02「精确未读数量（首批仅限已核实的底栏路径）」两项，按用户价值优先。** 研究时均未实现；后续并行实现已加入 **D-01 NoSeq 与 D-02 精确未读两个默认关闭原型**（`NoSeqHintHook.kt` + 3 项策略测试；`ExactUnreadCountHook.kt` + 4 项策略测试），以及第二梯队 **D-07 强制系统 Emoji 默认关闭原型**（`SystemEmojiHook.kt` + 2 项策略测试，代理尚未做真机视觉矩阵）。2026-12-29 Android 17 / TIM 4.1.0(4050) 真机补充：修复 Provider 配置同步后，D-02 在已核实 QUIBadge/widget.b.a 路径上报 ACTIVE，TIM 首页会话徽标显示 1356/561/835 等完整整数，`hideTabUnread` 仍优先；D-01 由代理确认 Hook 安装，随后**用户自行完成真实 `sendStatus==3` 的提示布局/复用/视觉测试，并明确不再由代理复测**。详见 [`DEVICE_VERIFICATION_2026-12-29.md`](../testing/DEVICE_VERIFICATION_2026-12-29.md)。

加权评分前 5 项如下（0–100，评分口径见第 3 节）：

| 排名 | 编号 | 候选 | 加权分 | 结论 |
|---:|---|---|---:|---|
| 1 | D-01 | NoSeq／可能未成功发送提示 | **89.70** | 首批第一项；仅 `sendStatus == 3`，纯本地 UI，不发送请求 |
| 2 | D-02 | 精确未读数量（底栏已核实路径） | **76.90** | 首批条件第二项；必须把隐藏优先、真实计数、范围限制写清 |
| 3 | D-07 | 强制系统 Emoji（表情残余项） | **76.30** | 目标已确认、风险低，但用户价值中等；列为第二梯队，不进首批 |
| 4 | D-03 | 消息复读增强 | **60.10** | 真实发送副作用明显，先做方案与测试环境，不进首批 |
| 5 | D-04 | 群聊信息增强（群资料附加信息） | **58.55** | 数据字段存在，但 UI 语义与挂点未打通，不进首批 |

未进入前 5：D-05 禁言操作者显示（57.70，灰条插入 API 仍未完成语义映射）、D-08 Pangu 输入排版（51.10，TIM 发送前目标仍未确认）、D-06 批量操作／批量撤回（41.75，与防撤回及服务端权限边界高度冲突）。

**本轮没有新增真机实验。** 除用户已确认验收的 Prototype 1 外，本文所有候选的动态项目继续为「未验证」；本文不把静态调用链、JVM 可测性或 QAuxiliary 在 QQ 上的实现当作 TIM 4.1.0.4050 的动态通过证据。

---

## 1. 研究范围、方法与证据等级

### 1.1 本轮读取的基线与材料

- **阶段 D 规划与第一阶段成果**
  - R1：`docs/research/TIM_FEATURE_RESEARCH_R1.md`，覆盖 NoSeq、多选撤回、数量显示、复读、Pangu、禁言操作者、大号 Emoji、群快捷设精华。
- Prototype 1：`docs/research/PROTOTYPE1_DISABLE_BIG_EMOJI.md`，记录 `DisableBigEmojiHook` 的发送上下文修订、JVM 测试与用户已确认的真机验收状态；本文件不重复开发或重新计分。
- **当前 BT7274 代码**
  - `app/src/main/java/com/bt7274/HookEntry.kt`
  - `app/src/main/java/com/bt7274/ui/data/FeatureRegistry.kt`
  - `app/src/main/java/com/bt7274/hooks/*.kt`，重点核对 `HideFrameTabUnreadHook`、`AntiRecallHook`、`DisableBigEmojiHook`、`ShowAccurateGaggedTimeHook`、`FullTroopJoinTimeHook`、`SortAtListHook`、`TroopTitleUnlockHook`。
  - 研究时注册表静态计数为 **34 个 `ModuleSpec` / 42 个 `ToggleSpec`**；后续新增 `no_seq_hint` 与 `exact_unread_count` 后当前为 **37 个 `ModuleSpec` / 45 个 `ToggleSpec`**（`disable_big_emoji`、`no_seq_hint`、`exact_unread_count` 均已注册）。
- **TIM 4.1.0.4050 反编译证据**
  - 原始 smali：`analysis/tim_smali/smali*`（含 `smali`、`smali_classes2`～`smali_classes24`）。
  - JADX 分轮产物：`work/tim/r3_out/code`（11 个文件）、`r4_out/code`（12 个）、`r6_out/code`（3 个）、`r7_out/code`（5 个）、`r9_out/code`（3 个）、`r10_out/code`（1 个 `com_tencent_mobileqq_aio_utils_n.java`）；`r1/r2/r5/r8` 目录没有代码文件。本轮优先用原始 smali 复核签名、字段和控制流，再用这些 JADX 输出辅助阅读。
- **参考实现，不作为 TIM 动态证明**
  - QAuxiliary 快照：`work/qaux/full`（对应 R1 记录的提交，不自称本仓库代码）。本轮重点阅读 `PromptForNoSeqMessage.kt`、`ShowMsgCount.kt`、`RepeaterPlus.java`、`GagInfoDisclosure.kt`、`MultiActionHook.kt`、`SystemEmoji.kt`。

除另注外，本文证据路径相对**工作区根目录**；仓库文件路径相对 `work/ui2_stage2/bt7274-ui20`。

### 1.2 方法

1. 先看当前 `HookEntry` 的安装进程、配置开关和 `FeatureRegistry` 的模块边界，确认哪些功能已存在、哪些只在 R1 里被研究。
2. 对每个候选，先在 `analysis/tim_smali` 用类名、方法签名、字符串和调用指令定位，再找 JADX 产物对应行；不同来源不能互相冒充。
3. 调用链分三层记录：UI 绑定／输入入口、业务分发、原生或数据对象。只写静态能看到的调用，不把「类存在」写成「全部业务路径都会走」。
4. 对线程和副作用只写静态可支持的结论：例如原生回调是异步的、点击发生在 UI 线程、`updateNum` 是高频绘制相关路径。**没有动态线程日志的，均标为待验证。**
5. 与现有 Hook 逐个比对：是否同一方法、同一返回语义、同一 UI 可见性、同一数据对象。语义冲突（例如隐藏未读优先）单独列出，不当作「没有方法名冲突」。
6. 最后按固定权重评分。高分只表示值得先做研究／验证，不等于自动批准实现。

### 1.3 证据等级与动态标记

| 级别 | 定义 | 在本文中的用途 |
|---|---|---|
| E1 | TIM 4.1.0.4050 原始 smali 直接可见 | 类、字段、方法签名、分支、调用指令的最强静态证据 |
| E2 | TIM 4.1.0.4050 的 JADX 输出 | 便于读懂语义和参数顺序；不能压过 E1，且可能受反编译表达影响 |
| E3 | 跨文件静态调用链／调用点 | 证明「谁调用谁」的范围；不等于运行时会命中全部场景 |
| E4 | QAuxiliary 等外部实现 | 只证明可参考的做法；TIM 类名、版本分支、框架依赖需重新核对 |
| 推断 | 由签名、字段或常量推导，但无直接调用证据 | 只能用于设计假设，必须列入缺口 |

动态标记：

- **U0**：没有真机运行证据（本轮所有重点项均为 U0）。
- **U1**：已有 JVM 纯逻辑测试，仅证明策略函数，不证明 TIM Hook 命中。
- **U2**：真机指定版本、指定路径的 Hook 安装／行为已验证（本轮无新增）。

### 1.4 非目标与不重复项

- 不重新开发 **Prototype 1「关闭大号 Emoji」**。它在当前 `HookEntry.kt:123-125` 和 `FeatureRegistry.kt:164-170` 已存在，机制是普通发送入口的发送上下文 + `com.tencent.mobileqq.aio.utils.t.b(String)` after 覆盖；其目标方法语义与边界见 `PROTOTYPE1_DISABLE_BIG_EMOJI.md:17-30, 98-125`。本文件仅在讨论「表情残余项」时明确区分它。
- 不把 **Pangu** 与 Prototype 1 混为一谈：Pangu 是发送前文本改写，Prototype 1 是单个大号 Emoji 的发送分类，二者目标与风险不同。
- 不把 R1 的「群快捷设精华」重新包装成阶段 D 首批；R1 已证明 QAux `TimBarAddEssenceHook` 只是标题栏打开群精华网页，不是快捷设精华。
- 不写源码补丁、不增配置键、不改注册表、不生成 APK、不 commit/push。

---

## 2. 现有 Hook 与冲突基线

### 2.1 相关既有模块

| 模块 | 当前代码与落点 | 与阶段 D 的关系 |
|---|---|---|
| 消息防撤回 `anti_recall` | `FeatureRegistry.kt:137-143`；`HookEntry.kt:156-167` 在 main／网络进程安装，`AntiRecallHook` 拦截撤回推送、回填元素、处理经典层与灰条文案 | 批量撤回成功后若产生本机撤回推送，可能与入站撤回拦截共用语义链；必须真机联合验证，不能先宣称兼容 |
| 隐藏底栏未读数 `hide_tab_unread` | `HideFrameTabUnreadHook.kt:24-42`；`HookEntry.kt:120` 仅主进程安装；对 `TabFrameControllerImpl.updateRedTouch` 做 `hookAllMethods` 空实现，对 `FrameControllerInjectImpl.b(QUIBadge,int,String,int,int)` 做精确空实现 | 与精确未读不是同一个 Hook 方法，但会从上游截断底栏徽标更新；隐藏优先必须保留 |
| 关闭大号 Emoji `disable_big_emoji` | `FeatureRegistry.kt:164-170`；`HookEntry.kt:123-125`；`DisableBigEmojiHook.kt:77-125` | 已实现，R2 不重复；与残余「强制系统 Emoji」不是同一层，但不能不做组合回归 |
| 禁言剩余时间 `gag_time` | `ShowAccurateGaggedTimeHook.kt:20-31`，覆盖 `TroopGagUtils.remainingTimeToStringCountDown(J)` 的格式化结果 | 与禁言操作者显示的「事件源和插入灰条」不同层；可能在同一禁言事件上出现两条提示，需界面矩阵验证 |
| 群资料相关 `join_time`／`sort_at`／`troop_titles` | `FeatureRegistry.kt:318-343`；`FullTroopJoinTimeHook.kt:14-43` 已做到入群时间精确到日 | 群聊信息增强不能重复已有入群时间，必须定位新增信息与新的 UI 挂点 |

### 2.2 本轮核对到的冲突要点

- **NoSeq**：没有同名或相邻 Hook。`sendStatus` 属于 `MsgRecord` 展示状态，现有 `AntiRecallHook` 改的是撤回推送／元素，不能假设它不会改变气泡重绑时序；组合测试必须列入。
- **精确未读 vs 隐藏底栏**：静态控制流显示 `FrameControllerInjectImpl.b` 唯一的下游渲染调用是 `com.tencent.widget.b.a(QUIBadge,int,int,int,String)`（`analysis/tim_smali/smali_classes3/com/tencent/mobileqq/activity/framebusiness/controllerinject/FrameControllerInjectImpl.smali:315-377`，调用在 `:376`）。隐藏 Hook 直接把 `b` 替换为返回 `null`，因此底栏这条路不会再进入 `widget.b.a`，也就不会进入精确未读的 `widget.b.a` before 或 `QUIBadge.updateNum`。**方法不冲突，语义上隐藏压过精确；实现不能反向恢复底栏数字。**
- **消息复读**：不直接 Hook 现有撤回方法，但防撤回会保留被撤回的源消息，可能让「可复读」覆盖到本应已撤回的内容；这是组合行为，不是简单兼容。
- **禁言操作者**：`ShowAccurateGaggedTimeHook` 只做倒计时文案，不会阻止本地灰条插入；但同一事件可能出现「原生/精确时间提示 + 操作者提示」两条，必须做视觉去重或产品确认，不能在代码上盲去重。
- **批量操作**：与 `AntiRecallHook` 的冲突概率最高，且原生 `recallMsg` 的服务端权限、时限、频率不可绕过。
- **强制系统 Emoji vs Prototype 1**：一个改 `com.tencent.mobileqq.text.EmotcationConstants` 的 Emoji 映射，一个改发送时大号 Emoji 判定 `aio.utils.t.b`。方法不重叠，但视觉结果同时变化，需在同一台真机上测试四种开关组合。

---

## 3. 候选池与加权评分

### 3.1 评分口径

加权公式：

```text
总分 = 用户价值×0.30 + 技术可行性×0.25 + 兼容性×0.20
     + 稳定性得分×0.15 + 维护成本得分×0.10
```

- 每维 0–100，**稳定性得分越高表示风险越低**，**维护成本得分越高表示越省维护**。
- `用户价值` 看是否能解决高频痛点、是否有明确可感知结果。
- `技术可行性` 同时要求类／方法有 TIM 4.1.0.4050 证据、调用链和参数语义；只有字段存在不算高可行。
- `兼容性` 看与现有 Hook、不同 TIM UI 路径、Android 系统差异的共存成本。
- `稳定性得分` 看副作用、数据修改、网络请求、真实发送、重复回调、线程和性能风险。
- `维护成本得分` 看混淆类／方法数量、UI 结构依赖、服务端行为依赖和版本脆弱度。

### 3.2 候选评分表

| 编号 | 候选 | 用户价值 30% | 技术可行 25% | 兼容性 20% | 稳定性得分 15% | 维护得分 10% | 总分 | 本轮判定 |
|---|---|---:|---:|---:|---:|---:|---:|---|
| D-01 | NoSeq／可能未成功发送提示 | 92 | 92 | 88 | 86 | 86 | **89.70** | 首批 1；仅状态 3 |
| D-02 | 精确未读数量（已核实底栏路径） | 86 | 82 | 68 | 68 | 68 | **76.90** | 首批 2；隐藏优先、范围收窄 |
| D-07 | 强制系统 Emoji（表情残余项） | 58 | 85 | 82 | 85 | 85 | **76.30** | 技术备选，非首批 |
| D-03 | 消息复读增强 | 84 | 58 | 52 | 40 | 40 | **60.10** | 后续专项，先试环境 |
| D-04 | 群聊信息增强 | 70 | 45 | 55 | 72 | 45 | **58.55** | 先定产品范围与 UI 挂点 |
| D-05 | 禁言操作者显示 | 68 | 62 | 48 | 48 | 50 | **57.70** | API 已前进，语义仍缺 |
| D-08 | Pangu 输入排版（输入残余项） | 72 | 35 | 50 | 45 | 40 | **51.10** | 目标未确认，不立项 |
| D-06 | 批量操作／批量撤回 | 60 | 40 | 35 | 25 | 30 | **41.75** | 高风险，拒绝首批 |

说明：D-07 是「表情／输入增强」中排除 Prototype 1 后的表情残余项，不代表已把大号 Emoji 重新开发。D-08 是同一大类的输入残余项，两者不能合成一个虚高的综合分。

### 3.3 前 5 项结论

1. **D-01 NoSeq** 同时满足目标明确、调用链完整、纯本地展示、无网络副作用，作为第一项没有争议。
2. **D-02 精确未读** 用户价值高，但它的「兼容性」和「稳定性」被现有 `hide_tab_unread`、高频率更新、徽标宽度、不同 UI 路径拉低。它不是 `HideFrameTabUnreadHook` 的替代，也不是全局把所有数字改掉的理由；首批只做静态能证明的底栏路径，并保留隐藏开关的优先级。
3. **D-07 系统 Emoji** 的工程分高于复读和群信息，原因是目标和方法都已确认、无数据发送副作用；但它的用户价值只有中等，且会影响全局展示效果，所以列为低风险技术备选而不是首批业务优先项。
4. **D-03 消息复读** 的用户价值高，但「点击后真的发出一条消息」带来的重复发送、敏感内容、多媒体、服务端失败、防撤回组合，使它不适合作为无真机环境的首批。
5. **D-04 群聊信息增强** 必须有明确产品定义。已有入群时间精确到日、@ 排序、群头衔解锁都已在现有实现中；R2 不把它们改个名字重新计入。首批不选群信息。

**首批门槛（本报告采用）**：用户价值 ≥ 80、稳定性得分 ≥ 70、目标类／方法／调用链至少到 E1 + E3、不产生真实发送／服务端写入。按此门槛，只有 D-01 完全通过；D-02 因用户价值达标且风险可控，作为「带明确边界和回归条件的第二项」，不满足门槛的部分不得顺手扩大。

---

## 4. 重点候选详查

### 4.1 D-01 NoSeq／可能未成功发送提示

#### 结论

**高价值、高可行、纯本地，首批推荐第一项。** 只处理 `sendStatus == 3`，文案表达「可能未成功发送」，不把它写成确定失败，也不把发送中或未知状态标成失败。

#### TIM 4.1.0.4050 已确认

| 事实 | 证据 | 等级 |
|---|---|---|
| 消息记录有 `public int sendStatus` 和 `getSendStatus()` | `work/tim/r7_out/code/com_tencent_qqnt_kernel_nativeinterface_MsgRecord.java:64,318-320`；原始类 `classes.dex` | E1/E2 |
| 发送状态常量 0/1/2/3 分别有明确名称 | `work/tim/r4_out/code/com_tencent_qqnt_kernel_nativeinterface_MsgConstant.java:373-376`：`KSENDSTATUSFAILED=0`、`KSENDSTATUSSENDING=1`、`KSENDSTATUSSUCCESS=2`、`KSENDSTATUSSUCCESSNOSEQ=3` | E1/E2 |
| `MenuReplyProcessor` 实际识别状态 3 为 NoSeq | `work/tim/r4_out/code/com_tencent_qqnt_aio_menu_processor_MenuReplyProcessor.java:79-80`，判断 `getMsgRecord().sendStatus == 3` 并打印 `KSENDSTATUSSUCCESSNOSEQ no reply` | E2 |
| `AIOMsgItem` 暴露 `S()` 返回 `sendStatus`，并暴露 `getMsgRecord()` | `work/tim/r3_out/code/com_tencent_mobileqq_aio_msg_AIOMsgItem.java:764-766,1320-1324` | E2 |
| 气泡绑定方法签名和初始调用 | `work/tim/r3_out/code/com_tencent_mobileqq_aio_msglist_holder_AIOBubbleMsgItemVB.java:534-560`，`Y1(int, a.a, List<Object>, Bundle)` 将 `msgItem` 转成 `AIOMsgItem`，设置当前项，并遍历组件调用 `S1` | E2 |
| 气泡 VB 有候选视图字段 `E:android.view.View` | `analysis/tim_smali/smali_classes2/com/tencent/mobileqq/aio/msglist/holder/AIOBubbleMsgItemVB.smali:63`；构造函数 `:126-235`，`:215` 把构造参数 `p2` 写入 `E`；`Y1` 在 `:1550` | E1 |
| 旧版 R1 对 `getHostView()` 的缺口可通过 `E` 字段绕开一部分 | R1 第 2.1 节承认 `getHostView()` 继承未直接确认；本轮找到的是 `AIOBubbleMsgItemVB.E`，而不是证明存在公开 `getHostView()` | E1 + 推断 |

#### 调用链、参数、返回值、线程、副作用

静态可见的展示链：

```text
AIO 气泡列表绑定 → AIOBubbleMsgItemVB.Y1(..., msgItem, ...)
                 → msgItem.getMsgRecord() / AIOMsgItem.S()
                 → 读取 sendStatus
```

- **参数**：`Y1` 的第 2 个参数是 `com.tencent.aio.data.a.a`，实际为 `AIOMsgItem` 或子类；读取前需类型校验。`S()` 是无参 `int` 返回；`getMsgRecord()` 返回 `MsgRecord`。
- **返回值**：`Y1` 本身是 `void`。本候选不应修改它，也不应改 `sendStatus` 或 `MsgRecord`；UI after 只观察状态。
- **线程**：这是列表绑定路径，按实现属主线程 UI 操作；本轮没有运行时线程日志，仍标 U0。不能仅凭静态代码保证每次绑定必在主线程。
- **副作用**：只增／更新一个提示 View 和必要的可见性；不发送消息、不调用服务端、不写消息数据库、不改变撤回／防撤回状态。
- **灰条过滤**：QAux 的 `shouldShowTailMsgForMsgRecord` 明确排除 `MSG_TYPE_GRAY_TIPS` 并只认 NoSeq（`work/qaux/full/app/src/main/java/nep/timeline/PromptForNoSeqMessage.kt:100`）。TIM 的灰条 `msgType` 数值本轮没有在原始 smali 中重新定位，因此必须列为缺口；不能拿 QAux 的常量数值硬编码到 TIM。

#### 与现有 Hook 的关系

- 当前 `FeatureRegistry.kt` 没有 NoSeq 模块或同名开关；不重复 Prototype 1，不修改 `DisableBigEmojiHook`。
- 与 `AntiRecallHook` 没有共同目标方法；但防撤回可能触发元素回填、灰条改写和重新绑定，NoSeq 提示要能在回归中「未撤回消息只出现一次、撤回消息不被误标、滚动复用不重复」。
- 与 `ChatInputHintHook`、`HideFrameTabUnreadHook` 无方法冲突。

#### 若进入实现：最小 Hook 与边界

> 以下是立项设计，不是已实现代码。当前阶段未新增源码。

- 安装位置（未来）：`HookEntry` 主进程 `isMain` 块，使用现有 `Telemetry.runHook`，配置默认关闭；不通过修改 `FeatureRegistry` 来提前宣称完成。
- 观察点：`AIOBubbleMsgItemVB.Y1(int, a.a, List<Object>, Bundle)` 的 after。
- 判定：只把 `sendStatus == 3` 映射为「可能未成功发送」；状态 0 是否要做明确的「发送失败」是另一个产品决定，本候选不混入。状态 1/2/未知一律不提示。
- 视图：先真机确认 `E` 是包含气泡内容的 `ViewGroup` 且为实际可视容器；从 `param.thisObject` 反射缓存 `E:View`，仅当它是 `ViewGroup` 时使用固定 tag 查找或更新提示。绑定复用同一 holder 时，状态不再是 3 必须隐藏／移除旧提示，不能每绑定一次就 `addView` 一次。
- 文案与点击：文案建议「这条消息可能未成功发送」；不提供伪造的重发／修改状态按钮。是否显示“未同步到服务器”需产品确认。
- 安全边界：不修改 `MsgRecord`、`sendStatus`、元素列表或网络；不读取消息正文；不在逐条绑定中打印 Token、消息内容或用户标识。
- 范围边界：只在已确认的气泡根视图内做本地提示。若根视图类型、消息类型或灰条过滤无法确认，宁可 skip，不能改变原生占位或把系统提示标成发送失败。

#### 测试与真机验证要求

JVM 纯策略（未来可先写，不属于本文件范围）：`3→显示`，`0/1/2/负数/缺字段→不显示`；null `MsgRecord` 不崩溃；重复回调只产生一个提示决策；不测试视图。

真机（全部 U0）：

1. 正常发送成功、发送中、断网失败、弱网恢复，确认只有状态 3 文案出现；状态 0 是否已有原生气泡失败标记，要分别记录。
2. C2C、群聊、自己／对方、连续多条、长文本、图片、表情、回复、含 @ 的消息。
3. 灰条、系统提示、撤回提示、`AntiRecallHook` 开启／关闭，确认不误标且不重复。
4. 进入聊天、快速滚动、后台恢复、切会话、不同字体缩放／深色模式，确认复用的 View 不残留。
5. 开关关闭重启 TIM 后完全恢复原生；打开后只出现本地 View，抓包／服务端状态不被本模块改动。
6. 取得 `Y1` 安装日志与实际命中日志；没有命中日志就不能称动态通过。

#### 证据缺口

- `MsgRecord.msgType` 灰条常量的 TIM 原始数值与判定入口未在本轮确认。
- `E` 是否始终是可视的根容器、`Y1` 是否始终在主线程、同一 holder 的回收／复用顺序均需真机查看。
- 状态 0 的 UI 是否已有原生错误提示，以及服务端拒绝是否只表现为 0 或错误回调，仍未确认；本候选不把未知服务端拒绝强行映射成 3。
- 没有动态实例：本候选目前不能声称已经看到状态 3 的真实弱网样本。

---

### 4.2 D-02 精确未读数量（与 `HideFrameTabUnreadHook` 的冲突）

#### 结论

**用户价值高、静态证据足够，但首批必须收窄到已核实的底栏路径，且隐藏优先。** 不能把一个全局的「把所有 `99+` 改成精确值」当作首批边界。

#### TIM 4.1.0.4050 已确认

| 事实 | 证据 | 等级 |
|---|---|---|
| 底栏注入 `b` 的唯一确认下游是 `widget.b.a` | `FrameControllerInjectImpl.smali:315-377`，方法签名 `b(QUIBadge,int,String,int,int)`，`:376` 调用 `Lcom/tencent/widget/b;->a(Lcom/tencent/mobileqq/quibadge/QUIBadge;IIILjava/lang/String;)V` | E1 |
| 底栏 `updateRedTouch` 存在，并在内部处理 RedTouch／文案 | `TabFrameControllerImpl.smali:7398` 起；`realUpdateRedTouch` 在 `:5926`，本轮在扫描的 classes3/9/18 中只看到自身引用，未见外部静态调用者（范围有限） | E1/E3 |
| `widget.b.a` 的 5 参签名与截断逻辑 | `work/tim/r4_out/code/com_tencent_widget_b.java:14-45`：类型 3/7/9 在 `i3 <= i4` 时 `setRedNum(i3)`，否则 `setRedText(i4 + "+")`；类型 4 直接 `setRedNum(i3)` | E2 |
| `QUIBadge.updateNum` 把 >99 改成 `99+` | `analysis/tim_smali/smali_classes3/com/tencent/mobileqq/quibadge/QUIBadge.smali:1066-1087`，`:1076` 为 `"99+"`；`mNum`、`mText` 为实例字段 | E1 |
| `setRedNum` 调用 `updateNum`，`setRedText` 可绕过 `updateNum` | `QUIBadge.smali:3210-3245`（`setRedNum` 调用 `updateNum`）；`:3291`（`setRedText` 不依赖计数） | E1 |
| 现有隐藏 Hook 的准确行为 | `HideFrameTabUnreadHook.kt:33-41`：`updateRedTouch` 全部空实现；`FrameControllerInjectImpl.b(QUIBadge,int,String,int,int)` 替换为返回 `null` | E1（本仓库源码） |
| QAux 参考策略 | `ShowMsgCount.kt:80-99` 对 `QUIBadge.updateNum` before 设置真实 `mNum/mText` 并短路；`:155-166` 对 5 参 `widget.b` 的 `param.args[3]` 置 `Int.MAX_VALUE` | E4 |

#### 两个截断层与 Hook 点

精确计数必须同时跨过两层，否则命不中：

1. **`widget.b.a` 的显示截断**：如果 count > cap，原方法不会调用 `setRedNum`，而是调用 `setRedText(cap+"+")`。所以只 Hook `QUIBadge.updateNum` 不够。未来 before 只应在操作类型属于 3/7/9 且确实需要显示数字时，把本方法 `args[3]`（即 JADX 的 `i4` 上限）临时提高到 `Int.MAX_VALUE`；不改变其他类型（红点、NEW、文本、隐藏）。
2. **`QUIBadge.updateNum` 的 99+ 截断**：原方法先写 `mNum=count`，再在 >99 时把 `mText` 写为 `99+`。未来 before 设真实 `mNum` 与 `String.valueOf(count)` 并 `result=null`，让原调用方继续设置自己的视图样式；不要改所有 TextView 的文本。

范围与参数核对的注意事项：

- `widget.b.a` 参数顺序已由 `FrameControllerInjectImpl.b` 的调用指令和 JADX 双证：`QUIBadge, int, int, int, String`；`args[2]` 是真实 count，`args[3]` 是上限；不能把 `args[2]` 和 `args[3]` 写反。
- `com.tencent.widget.b.d(TextView,int,int,int,int,String,boolean)` 是另一条 TextView 路径，JADX `:66-117` 中也有上限和硬编码 `99+`；TIM 4.1 的底栏路径没有直接调用它。**不在首批顺手 Hook**，等真机确认调用者再单列编号。
- `com.tencent.qqmini.sdk.core.utils.CustomWidgetUtil.updateCustomNoteTxt(TextView,int)` 属于小程序路径；R1 已说未确认 TIM 是否使用，本报告不把它算作首批覆盖。
- 当前扫描只对 classes3/9/10/16/18 做了 `widget.b.a` 调用点查找，命中 `FrameControllerInjectImpl`；这不是全 APK 穷尽证明，其他 dex 的反射或未扫描入口仍待运行时验证。

#### 与隐藏开关的优先级（核心）

当前 `HideFrameTabUnreadHook`：

```text
TabFrameControllerImpl.updateRedTouch(...)  ──(隐藏 Hook 空实现)──▶ 不再进入底栏更新
FrameControllerInjectImpl.b(QUIBadge, ...) ──(隐藏 Hook 空实现)──▶ 不再进入 widget.b.a
                                                     │
                                                     └─(隐藏关闭时)─▶ widget.b.a ─▶ QUIBadge.updateNum
```

因此四个组合必须是：

| `hideTabUnread` | D-02 | 预期 |
|---|---|---|
| 关 | 关 | 原生 99+ |
| 关 | 开 | 只显示已核实路径的精确数字 |
| 开 | 关 | 底栏继续隐藏 |
| 开 | 开 | **底栏继续隐藏；D-02 不得用任何回调重新显示它** |

实现建议（仅设计）：

- 不修改、不替换 `HideFrameTabUnreadHook`，不写入它的配置键。
- 在 `widget.b.a` 安装 before/after 时建立本线程的短生命周期上下文（只覆盖从 `widget.b.a` 到 `setRedNum` 的同步链路），`QUIBadge.updateNum` 只在该上下文内改为精确值。这样可避免把所有 `QUIBadge` 调用（未知的群标题、会话条目、小程序等）一并改变。
- 也可未来按产品需要扩大范围，但必须另立 D-02A／D-02B 并列出每个新增入口的调用点与真机证据；不得因为 `QUIBadge` 类存在就宣告全场景覆盖。
- 上下文必须是每线程、结束即清理的配对结构；`setRedNum` 后续调用 `setPaintColorAndValidate` 但不再产生 UI 任务切换，暂未见需要跨线程传播的证据。若真机发现 `postInvalidate` 的绘制晚于 `after`，也只影响绘制，不改已经写入的 `mNum/mText`。
- 使用缓存反射字段／方法；before 路径只做整型比较、字段写入和按需字符串生成。QAux 参考注释估计峰值约 `172 invocations/sec`（`ShowMsgCount.kt:56`），不能用逐次日志、遍历 View 或对象分配实现。

#### 兼容性与副作用

- **不改计数来源**：不调用 IM 接口、不清未读、不改数据库；`mNum` 仍写原始整数。`mText` 只为显示。
- **隐藏优先**：隐藏开启时，底栏路径在上游被空实现，精确 Hook 不会收到该次调用。不要为了「让精确数显示」禁用隐藏开关。
- **宽度与无障碍**：`widget.b.a` 会把真实 count 写入 contentDescription（JADX `:31`），精确文本更长可能超出徽标宽度；`QUIBadge` 的测量／最小尺寸和父布局约束没有动态验证。首批不主动改全局布局参数；如果真机发现裁切，只对已确认底栏 badge 做最小宽度调整，并记得恢复原布局。
- **性能**：`QUIBadge.updateNum` 与绘制／刷新相关，任何高频日志、对象分配都可能影响滑动。建议首批只做整型与字符串，必要时用小型追踪计数器验证开销，不记录计数内容。
- **范围风险**：`setRedText` 的文本提示（如 NEW、带 `+` 的旧上限）不会被本候选误改；但 `widget.b.a` 的其他调用者如果被纳入上下文，可能改变它们不是“未读数字”的语义，必须在实测中确认。

#### 测试与真机验证要求

JVM：

- 纯策略覆盖 `count=0/1/99/100/999/1000/Int.MAX_VALUE`，以及操作类型 1/2/3/4/5/7/8/9/未知；确认只有数字类型在限定上下文里绕过上限；字符串长度不溢出。

真机（全部 U0）：

1. 底栏会话列表 / 消息页签，未读数 99、100、999、1000；消息增加与减少都能回退到真实值。
2. `hideTabUnread` 四组合；尤其「隐藏开、精确开」时底栏仍完全隐藏。
3. 普通会话、群聊标题、总消息、私聊、群消息页、小程序／隐藏会话；逐页记录哪些路径实际命中、哪些没有。未覆盖路径不得在 UI 摘要中声称支持。
4. 字体缩放、宽徽标、红点／NEW／非数字状态、深色模式、旋转、切后台恢复，确认不裁切、不残留旧 `mText`。
5. 高并发消息时观察滑动、CPU/掉帧、内存分配；至少有一份压力对照，不以“编译通过”代替。
6. 开关关闭重启后原生恢复；只需 TIM 重启即生效，不要求重启系统。

#### 证据缺口

- `com.tencent.widget.b.a` 的全部调用者、`com.tencent.widget.b.d` 的 TIM 真实调用、群标题／AIOTitleVB／私聊／mini/hidden 路径未完成。
- `QUIBadge.updateNum` 是否覆盖所有 setter、以及直接 `setRedText` 的路径，只从 smali 可见不能推出全场景。
- `realUpdateRedTouch` 的调用者未做全 APK 穷尽扫描；如果有未扫描路径，隐藏 Hook 是否也覆盖它必须动态核对。
- 无真机宽度、性能、四组合矩阵结果；暂不得把「精确未读」写成已完成。

---

### 4.3 D-03 消息复读增强

#### 结论与范围

**高用户价值、高副作用，后续专项，不进首批。** 仅把「复读」理解为用户主动触发一次发送一条新消息的增强；不包含伪造服务端、绕过权限或自动刷屏。

#### 已确认目标与调用链

- 消息底部组件：`com.tencent.mobileqq.aio.msglist.holder.component.msgfollow.AIOMsgFollowComponent`
  - `S1(int, a.a, List<Object>)` 在 `work/tim/r3_out/code/com_tencent_mobileqq_aio_msglist_holder_component_msgfollow_AIOMsgFollowComponent.java:201-220`；设置 `this.y` 为 `AIOMsgItem`，并依据 payload 处理图标可见性。
  - `T1()` 返回 `f2()` 的 `ImageView`（`:222-226`），是候选点击目标；`onClick` 目前只走事件收集路径（`:247` 起），实际扩展入口需要参考 QAux 的点击注入设计。
- 原生发送 API：`com.tencent.qqnt.kernel.nativeinterface.IKernelMsgService`
  - `getMsgsByMsgId(Contact, ArrayList<Long>, IMsgOperateCallback)`：JADX `:1917`。
  - `forwardMsg(ArrayList<Long>, Contact, ArrayList<Contact>, HashMap<Integer,MsgAttributeInfo>, IForwardOperateCallback)`：`:1827`。
  - `generateMsgUniqueId(int,long)`：`:1835`。
  - `sendMsg(long, Contact, ArrayList<MsgElement>, HashMap<Integer,MsgAttributeInfo>, IOperateCallback)`：`:2077`。
- QAux 参考链：`RepeaterPlus.java:399-447`；先 `getMsgsByMsgId`，在回调里区分图文／表情／结构消息走 `forwardMsg`，普通文本走 `generateMsgUniqueId` + `sendMsg`。`:449-470` 的 `isMessageRepeatable` 只显式排除钱包消息，不等于其它类型都安全。

#### 线程、参数与副作用

- UI 绑定与点击是主线程事件；`getMsgsByMsgId` 及其后的 `forwardMsg/sendMsg` 都是原生异步回调。静态不能保证回调线程一定是 UI，结果提示必须切主线程或只做线程安全状态更新。
- 参数最复杂的是 `HashMap<Integer,MsgAttributeInfo>`；R1 指出 QAux 使用 `VasAttrBuilder` 等框架，TIM 4.1 所需属性映射尚未确定。没有完整属性映射，直接用空 map 或猜 key 都可能导致发送失败、丢属性或错误展示。
- 副作用是真实的：会新增一条发送消息，可能触发服务端频控和对方通知；不是纯 UI 展示，也不属于统计或本地提示。

#### 与现有 Hook 的关系

- 无同方法重合；但 `AntiRecallHook` 保留撤回源内容，复读入口可能对已撤回消息仍可见。必须先决定产品语义：撤回后是否仍允许复读，不能默默把它当成兼容。
- `DisableBigEmojiHook` 不影响复读用的 `sendMsg/forwardMsg` 原料，但复读出的 Emoji 是否经过发送分类链，需真机观察。

#### 若后续推进的最小边界

1. 第一阶段只做「纯文本、非红包/非 Ark/非合并转发/非撤回消息」的复读研究；不一开始覆盖所有多媒体。
2. 入口必须是用户可取消的明确操作；点击后先确认目标和内容类别，再做一次防抖／单一 in-flight 状态，回调完成或失败才释放。
3. 不绕过钱包等敏感类型，不把不可复读的类型默认为文本；服务端失败只显示真实失败，不假装重发成功。
4. 优先评估在菜单中加入可审计入口，而不是模拟内部点击事件或直接改列表内部状态；菜单挂点尚未在 TIM 4.1 定位。

#### 测试与缺口

- 真机测试组、两个账号、公共群，不向生产群自动发送；覆盖文本、`@`、引用、图片、表情、文件、Ark、结构消息、钱包、合并转发、已撤回、已删除、加载中、连点、断网、服务端拒绝。
- 验证新消息的 `msgId`、属性 map、发送状态、撤回能力、通知和防撤回交互；确认无重复发送。
- 缺口：TIM 菜单入口（`OnMenuBuilder` 等价物）、完整消息类型策略、属性 map 构造、回调线程、异步失败反馈、QAux 框架替代方式均未定。

---

### 4.4 D-04 群聊信息增强

#### 先把范围说清

「群聊信息增强」不是一个已确认单一方法的功能。本轮把它收窄为：**在群资料／群成员信息页补全本地已有、可读但分散的群信息（群号、创建时间、群主、成员数／上限等），且不重复现有入群时间、@ 排序、群头衔能力。** 如果产品实际指的是别的 UI（例如快捷设精华），必须另立编号，不能借用本项分数。

#### 已确认可用的数据字段

`analysis/tim_smali/smali_classes13/com/tencent/mobileqq/troop/data/TroopInfoData.smali`（E1）：

| 字段 | 行号 | 用途假设 |
|---|---:|---|
| `mTroopCreateTime:J` | 117 | 群创建时间，单位与有效性待验证 |
| `nActiveMemberNum:I` | 125 | 活跃成员数，和总成员数的显示语义要区分 |
| `troopCode:String` / `troopUin:String` | 169 / 215 | 对外群号／内部标识；不可混为同一个可复制字段 |
| `troopName:String` / `troopOwnerNick:String` | 199 / 201 | 群名／群主展示名 |
| `troopMemberMaxNum:I` | 195 | 成员上限 |
| `troopowneruin:String` / `troopowneruid:String` | 221 / 219 | 群主 UIN／UID，昵称解析失败时需回退策略 |
| `wMemberNum:I` | 225 | 成员数量候选，需确认有效位和 UI 数值来源 |

这些是数据模型字段，**不等于** TIM 4.1.0.4050 的群资料页已把这些值全部显示出来，也不等于可安全改它们。

#### 已确认 UI／入口锚点

- `analysis/tim_smali/smali_classes13/com/tencent/mobileqq/troop/troopcard/reborn/TroopInfoCardFragment.smali`：
  - 字段 `d:TroopBasicInfoViewModel`（`:74`）；
  - `assembleParts()`（`:289`）、`onCreateView`（`:629`）、`onViewCreated`（`:854`）。
- `TroopBasicInfoViewModel.smali` 的 LiveData 字段为混淆名（`A`～`z` 附近），公开 getter 也多为 `W()/X()/Y()/.../p0()`，本轮没有把它们逐个映射到群号、创建时间、成员数。
- `TroopInfoActivityApiImpl.openTroopProfile(Context, Bundle)`（`smali_classes13/.../TroopInfoActivityApiImpl.smali:79`）只是打开入口，不证明最终 UI 结构。
- 群成员资料侧：`ElegantProfileTroopMemInfoComponent` 的 `getTroopMemeJoinTime(Context, ProfileCardInfo)`（`smali_classes23/.../ElegantProfileTroopMemInfoComponent.smali:1959`）已由现有 `FullTroopJoinTimeHook` 使用，不能重复改造。

#### 与现有群功能的关系

- `FullTroopJoinTimeHook` 已在现有实现里把入群时间精确到日；本项不重复。
- `SortAtListHook`（`FeatureRegistry.kt:327-334`）与 `TroopTitleUnlockHook`（`:336-343`）也已在群类目；新增信息条可能共享群资料页，但方法不冲突。若后续做，需要排序、权限、主题、字体缩放的联合回归。

#### 线程、返回值与副作用

- `TroopInfoCardFragment` 是 UI Fragment，`TroopBasicInfoViewModel` 向 UI 暴露 LiveData；读取字段和更新信息条预计在主线程完成，但本轮没有线程日志，仍标 U0。不能因为 ViewModel 存在就断言所有页面都按主线程同步绑定。
- 数据字段是只读输入，没有网络调用和返回值改写；如果未来 hook 返回对象/文案的方法，应先验证调用者是否会把文本用于可编辑或可复制状态，不能改原始 `TroopInfoData`。

#### 最小可审阅方案（尚未具备实现条件）

- 只读本地 `TroopInfoData` 字段，不请求服务端，不写回群资料，不把内部 UID 直接展示给用户。
- 等 UI 映射完成后，在已确认群资料卡／成员列表的某个明确 holder 的绑定点追加只读信息行；固定 tag 去重，资料刷新时更新，离开页面时不残留。
- 复制群号必须是显式的用户动作；不自动复制、不自动加群、不调用管理操作。
- 创建时间与成员数缺失时显示「未获取」或直接隐藏，不能用 0 伪造；总成员数和活跃成员数必须分开标注。

#### 测试、缺口与判定

- 真机：群主、管理员、普通成员、非成员／陌生人资料卡、群人数上限、空群名、创建时间未知、无权限查看群号、复制成功／失败、字体缩放、深色模式、旋转。
- 缺口：`TroopBasicInfoViewModel` 字段到业务语义的映射、真正可注入的 View／Holder 挂点、页面分 Part 架构是否可改、`mTroopCreateTime` 单位、`wMemberNum` 与 `nActiveMemberNum` 的真值来源、群号是否本就显示。上述任何一个不确认，就不能写“可一键实现”。

---

### 4.5 D-05 禁言操作者显示

#### 结论

**事件源已经很强，插入灰条的 TIM API 本轮有实质进展（R1 的缺口缩小），但仍未打通参数语义和去重／落库边界，不进首批。**

#### 已确认事件源和字节入口

- `analysis/tim_smali/smali_classes8/com/tencent/imcore/message/af$f.smali:95`：`private k(ArrayList<MessageRecord>, MsgInfo)Z`。
- 方法先复制 `msgInfo.vMsg`，读取 `vMsg[4]` 作为 subtype（`:101-159` 附近，日志字符串 `<---0x2dc push  groupCode:` 在 `:151`），随后比较 `0x10/0x11/0x14/0x15`、`0x0f` 等分支。
- subtype `0x0c` 与 `0x0e` 直接跳到 `cond_8/goto_1`，最终 `return v6`；`v6` 在方法开头为 0（`:127`，返回在 `:355`）。这和 R1 的「12/14 在此不做原生消息生成」相符。
- QAux 的 TIM≥4.0.95 分支 hook 此方法 after，读 `vMsg[4] == 12`，再取 `vMsg` 的 `0/6/16/20` 偏移拼出 group/op/victim/time（`GagInfoDisclosure.kt:129-141`）。**这些偏移在 TIM 4.1 尚未用真实 push 逐字段校对，只是与 TIM 控制流高度一致的 QAux 参考，必须列为 E4 + 待验证。**

#### 本轮新增的本地灰条 API 映射

R1 只知道候选类；本轮在原始 smali 定位到：

- `NtGrayTipApiImpl.addLocalGrayTip(AppRuntime, LocalGrayTip, IAddJsonGrayTipMsgCallback)`：
  `analysis/tim_smali/smali_classes16/com/tencent/qqnt/graytips/api/impl/NtGrayTipApiImpl.smali:130` 起。
- 方法内部先从 `LocalGrayTip.a()` 取 int、从 `g()` 取 String 构造 `Contact`，再把 `b()/d().toString()/h()` 构造 `JsonGrayElement`，把 `c()` 作为 `JsonGrayMsgInfo`，并用 `f()/e()` 两个 boolean 调用 `com.tencent.qqnt.kernel.api.u.c0(Contact, JsonGrayElement, JsonGrayMsgInfo, boolean, boolean, IAddJsonGrayTipMsgCallback)`（该接口调用在 `NtGrayTipApiImpl.smali:190-300`）。
- `LocalGrayTip$LocalGrayTipBuilder`：
  - 构造器签名 `(String,int,J,int,Z,Z,JsonGrayMsgInfo)`（`LocalGrayTip$LocalGrayTipBuilder.smali:42`）；
  - 终端 `m()` 返回 `LocalGrayTip`（`:1569`）；还有 `a/c/e/g/h/k` 等构造 JSON 片段的 public 方法。
- `LocalGrayTip` 的 `a()`/`g()` 对应构造 `Contact` 的 chatType/peerUid；`b()` 是一个 long；`c()` 是 `JsonGrayMsgInfo`；`d()` 是 JSONObject；`e()/f()` 是两个 boolean。

这证明「TIM 原生有 addLocalGrayTip 通路」，但**没有证明**：

- `LocalGrayTipBuilder` 构造函数的每个 primitive 分别表示 msgUid、msgSeq、chatType、needStore 还是其它字段；
- `m()` 生成的 JSON schema 与群禁言灰条应使用的字段；
- `e()/f()` 对应是否落库、是否本地展示、是否漫游或通知中的哪一个；
- `NtGrayTipApiImpl` 的调用参数在 TIM 4.1 哪些业务入口使用，以及调用后是否真的只在本机可见、是否写数据库。

#### 设计边界与测试

- 事件解析必须是纯函数：输入 `vMsg`，输出 `(groupUin, opUin, victimUin, victimTime, subtype)`；字节长度、端序、无符号值、全员禁言、解除禁言分别测试。普通群成员昵称解析失败时回退到 UIN，不把空字符串显示成「操作者：」。
- `af$f.k(ArrayList, MsgInfo)` 的原生返回是 `boolean`；subtype 12/14 分支最终 `return v6` 且 `v6=0`。未来 after 观察必须保留原返回值，不把 false 改成 true 来影响消息处理链。方法可能在消息处理线程／进程执行，QAux 标过 main／MSF；TIM 4.1 具体线程、进程和回调时机未动态确认。
- 必须按 `(groupUin, opUin, victimUin, victimTime, msgSeq)` 等稳定键去重；仅本地提示，不伪造服务端事件，不写回服务端。
- 由于 `ShowAccurateGaggedTimeHook` 会改倒计时文案，若两个开关同开，要确认同一事件不同时显示两条重复信息；不要在本模块里直接取消另一个模块的输出。
- 真机必须抓取真实 subtype 12/14 push，核对每个偏移；在群成员、管理员、群主、全员禁言／解除、重复推送、被禁言者不是自己、进程 main/MSF 下分别验证。仅展示「本地提示」并核对是否写库／漫游。
- 缺口：偏移端序、真实样本、builder 字段语义、JSON 模板、存储标志、进程归属、线程、重复事件时序全部未动态确认。

---

### 4.6 D-06 批量操作（批量撤回代表项）

#### 结论

**不进入首批；当前只保留为后续专项研究。**「批量操作」在现有证据里最具体的是批量撤回，其余批量转发／删除需要另行定义，不能用一个模糊的总分掩盖差别。

#### 已确认

- `TimMultiSelectBarVB` 的多选工具栏、`AIOMsgListEvent.MultiSelectToBottom`、选中列表和原生撤回 API 在 R1 第 2.2 节已列；原生 `IKernelMsgService.recallMsg(Contact,ArrayList<Long>,IOperateCallback)` 是服务端能力和限制的真实入口，客户端不能绕过权限／时限。
- QAux `MultiActionHook.kt:163-191` 用 `-114514` 哨兵拦截 ViewModel 意图（标记在 `:237`），按 `chunked(10)` 分批调用，并 `sleep(3500)` 限速；这只证明上游做法，不代表 TIM 4.1 的父类 `L1`、桥接方法、父布局可原样照搬。
- 当前 `AntiRecallHook` 的入站撤回拦截在 `FeatureRegistry.kt:137-143`；批量撤回成功后的本机回调／推送若进入同一链，可能与防撤回冲突。没有动态证据前，不能把它设为默认兼容。
- 多选按钮点击在 UI 线程；`IKernelMsgService.recallMsg` 是 `void` 调用，结果通过异步 `IOperateCallback` 返回。回调线程、分批时是否阻塞 UI、sleep 的线程归属本轮未动态确认，不能照抄上游时序。

#### 为什么不进入首批

1. **不是本地展示**：调用 `recallMsg` 会请求服务端执行撤回；服务端可能拒绝超时、无权限、群主限制、风控或已超过时限，客户端必须显示真实失败。
2. **UI／状态机侵入大**：哨兵是私有值，拦截共享 ViewModel 入口可能影响其它多选意图；新按钮注入还要处理多选列表失效、滚动、切换会话和重复点击。
3. **与现有防撤回冲突**：需要四组合验证；不能为了批量撤回去关闭防撤回，也不能伪称成功。
4. **限速／批量时序**：上游按组分片、sleep 3500ms 含有明显风控猜测；盲目扩大批量或去掉限速都不安全。

后续若要研究，先从「单个消息原生 UI 已能撤回」的对照开始，记录权限和错误码；再讨论自己的工具栏按钮和明确确认，不接受 sentinel 直接复用。没有任何实现建议应在本轮变成代码。

---

### 4.7 D-07 表情残余项：强制系统 Emoji

#### 为什么列为残余项

Prototype 1 的「关闭大号 Emoji」已实现，不重复；本轮在「表情／输入增强」里能定位到的另一个具体点是 `SystemEmoji` 类候选。两者层次不同：

- Prototype 1：发送时单条内容被判定为完整大号表情，影响元素类型；
- 强制系统 Emoji：文本渲染阶段覆盖 QQ 表情编码到本地／系统字形的映射。

#### TIM 4.1.0.4050 已确认

- 类 `com.tencent.mobileqq.text.EmotcationConstants` 存在于基础 `classes.dex`：
  - `analysis/tim_smali/smali/com/tencent/mobileqq/text/EmotcationConstants.smali:1237` 为 `getDoubleEmoji(II)I`；
  - `:1354` 为 `getSingleEmoji(I)I`。
- 实际调用点在文本处理链 `QQEmoticonSpanProcessor`：
  - `analysis/tim_smali/smali/com/tencent/mobileqq/text/processor/QQEmoticonSpanProcessor.smali:518` 调用 `getSingleEmoji(I)I`；
  - `:595` 调用 `getDoubleEmoji(II)I`；
  - 后续有 `-1` 分支比较，符合上游「未匹配本表情映射」的用途，但最终显示路径仍需真机证明。
- QAux 参考 `work/qaux/full/app/src/main/java/me/singleneuron/hook/SystemEmoji.kt:46-63`：before 把两个方法结果置 `-1`，默认开启。这是 E4，不等于 TIM 4.1 已验证。

#### 方案边界与冲突

- 若未来立项，只 Hook 这两个静态映射方法，before 返回 `-1`；不改资源、不改全局字体、不 Hook `QQSysFaceUtil`。
- 两个目标都是静态 `int` 返回；before 覆盖结果会改变文本处理器对该码点的判断，不能改写输入文本本身。调用点在文本处理器，预计处于文本测量／显示路径，实际线程、渲染缓存和性能影响未动态确认，仍为 U0。
- 与 Prototype 1 的 `aio.utils.t.b` 无方法重叠；必须做 `disableBigEmoji × systemEmoji` 四组合，确认「大号普通发送」和「系统字形展示」不会互相误判。
- 影响所有经过 `QQEmoticonSpanProcessor` 的文本（聊天、输入预览、可能富文本），所以不能只看发送一条普通 Emoji。系统版本、厂商字体、彩色 Emoji、双码点、Emoji modifier、输入法预编辑都可能出现差异。

#### 测试与缺口

- 真机：单／双编码 Emoji、普通 QQ 表情、彩色肤色、多个连续 Emoji、输入框、聊天显示、引用、转发、复制粘贴、深色模式、Android 8–17 可用设备。
- 缺口：TIM 4.1 渲染链是否始终以 `-1` 表示未匹配、是否影响 QQ 付费表情／贴纸资源、输入面板由谁绘制、性能与缓存影响，均未动态确认。
- 结论：**技术可行性高，但用户价值中等，列第二梯队；不进首批。**

---

### 4.8 D-08 输入残余项：Pangu 发送前排版

- R1 已说明：`TextElement.content`、`MsgRecord.elements`、`AIOMsgItem` 展示模型存在，但 QAux 的 `AIOTextElementCtor`／字段 `d` 在 TIM 4.1 未定位；「类存在」不等于「发送前能改文本」。
- 本轮复看 `r10_out/code/com_tencent_mobileqq_aio_utils_n.java` 是 Prototype 1 的 Emoji 文本辅助，不是 Pangu 发送构造点；没有因此新增 Pangu 可行性证据。
- 因为没有确认发送构造方法，参数列表、返回值、同步线程和元素归属均无 E1/E3 证据；不能从展示模型反推一个可改写的发送方法。
- 在发送链中改文本会带来 URL、Markdown、代码块、连续空格、@、引用、转发、草稿和多段元素被破坏的风险；没有目标调用链、没有单条跳过／预览前，不进入首批。
- 后续只有先定位到「发送元素构造前」的 TIM 目标，并能证明草稿／转发／调试不经过同一改写，才可另立研究编号。

---

## 5. 首批推荐、实现边界与拒绝项

### 5.1 首批推荐（D-01 与 D-02 均已落地默认关闭原型）

| 顺序 | 编号 | 推荐范围 | 当前状态 |
|---:|---|---|---|
| 1 | D-01 | 只对 `sendStatus == 3` 显示本地「可能未成功发送」提示；不改消息，不发请求 | 已实现默认关闭原型 + 3 项 JVM 策略测试；代理 Android 17 确认为 INSTALLED；真实 status=3 提示布局/复用/视觉由用户自行测试确认，代理不再复测 |
| 2 | D-02 | 仅已核实底栏 `widget.b.a → QUIBadge.updateNum` 路径显示精确数字；隐藏未读开关优先 | 已实现默认关闭原型 + 4 项 JVM 策略测试；Android 17 真机 ACTIVE + 首页徽标完整整数；高频/裁切/其它路径未验证 |

这不是“两项已经做完”的声明。D-01 的真实 status=3 布局/交互/复用由用户自行测试确认（代理不再复测），代理侧保留本地原型、策略测试与安装证据；D-02 已在 Android 17 的已核实 QUIBadge/widget.b.a 路径代理真机通过，但高频/超长数字裁切/其它路径仍未验证。Prototype 1 是独立已验收工作项，不代表 D-01／D-02 均已完成；后续必须补齐剩余真机验证和回归后再更新完成状态。

### 5.2 实现边界（如未来批准）

**D-01**

- 独立开关，默认关闭、`TIM_RESTART`；只在主进程安装，走既有 `Telemetry.runHook` 失败记录，不修改其它 Hook。
- Hook 只观察气泡绑定后的展示；`sendStatus == 3` 才显示一条固定 tag 的提示；0/1/2/未知不显示。
- 根视图候选从 `AIOBubbleMsgItemVB.E` 获取，不依赖未经证明的 `getHostView()`；字段反射解析失败时跳过，不影响 TIM；`E` 的容器角色必须先在真机确认。
- 使用固定 tag 去重，绑定新状态时更新或隐藏旧提示；不添加重发按钮，不修改 `MsgRecord`，不写消息内容日志。
- 不扩展为 「状态 0 也显示发送失败」除非另行确认原生 UI 与产品文案。

**D-02**

- 独立开关，默认关闭、`TIM_RESTART`；不修改 `hide_tab_unread` 的实现或默认值。
- 首批只 Hook `widget.b.a` 的已核实 5 参路径，并在受控线程上下文里 Hook `QUIBadge.updateNum(int)`；不改 `TextView` 的 `widget.b.d`、mini `CustomWidgetUtil`、标题栏和未确认的会话类型。
- 操作类型只允许数字型且存在显示值时临时提高上限；真实整数写回 `mNum`，显示文本用无多余格式的十进制字符串；不改计数来源。
- **隐藏优先**：`hideTabUnread=true` 时底栏仍隐藏，D-02 不得恢复；四组合矩阵必须先通过。
- 高频路径不逐次日志、不遍历视图、不创建多余对象；宽度问题只在真机确认后做最小布局处理，不全局改 `QUIBadge`。
- Hook 目标缺失应失败关闭（不安装），不能捕获后退回全局 Hook；安装只在其自身功能开启时尝试。

### 5.3 本阶段明确拒绝的危险 Hook 路线

拒绝的不是“研究”，而是**现在直接进首批实现**：

1. **批量撤回／批量操作（D-06）**：真实调用服务端撤回、与防撤回冲突、哨兵拦截共享 MVI、限速和权限未知；拒绝作为首批实现。
2. **消息复读（D-03）**：会把本地数据变成真实新消息发送，多媒体和属性 map 不明确，容易重复发送；没有测试群、确认流程和回调闭环前不实现。
3. **禁言操作者灰条（D-05）**：事件偏移来自 QAux 而非 TIM 动态样本，builder 参数语义和是否落库未定；直接插本地灰条可能写库／漫游或重复，不实现。
4. **Pangu 全局改文本（D-08）**：目标未确认，错误修改会破坏用户文本且无法撤回；不能用“类存在”冒充调用链，不实现。
5. **把精确未读扩成全局绕过所有上限**：`QUIBadge` 是所有自定义徽标的公共类，标题、私聊、小程序和未知调用者未核对；拒绝全局放开，先限已核实路径。
6. **任何绕过服务端权限、伪造撤回成功、伪造发送成功、把未读数当服务端真实未读写入** 的路线一律不进入实现；这些不是可回滚的本地 UI 增强。

---

## 6. 后续研究编号、回归与文档交付约定

### 6.1 编号与状态

- 研究轮次继续按 `R3`、`R4` 递增；文档名沿用 `TIM_FEATURE_RESEARCH_R<n>.md`。
- 候选 ID 固定为 `D-01`～`D-08`；新增候选递增 `D-09`，不因是否入选改变编号。
- 每个候选只用以下状态之一：
  - `研究`（只有静态证据）
  - `待真机`（目标基本确认，缺运行时）
  - `已立项`（有明确实现边界和测试计划）
  - `已实现待验证`（源码存在，动态未通过）
  - `已验证`（真机矩阵通过）
  - `暂缓／拒绝`（有明确技术理由，保留证据）
- Prototype 1 不占用 D-01；它已有独立编号与文档链接，后续在阶段 D 回归里引用，不重新计分。

### 6.2 R3 建议队列

1. **D-01**：补 TIM 灰条 `msgType` 原始常量，核对 `AIOBubbleMsgItemVB.E` 的真实根视图类型、绑定线程和 holder 复用；找到可复现实例后再谈实现。
2. **D-02**：逐页核对 `widget.b.a` 的全部调用者、`widget.b.d`／mini 路径，做四组合真机矩阵、宽度与性能基线。
3. **D-07**：若产品确实需要系统 Emoji，做与 Prototype 1 的四组合视觉回归，确认 TIM 4.1 fallback 语义。
4. **D-03／D-04／D-05**：只做黑盒路径证据与真实样本；没有目标或没有测试群不写实现。
5. **D-06**：只补权限／失败码与防撤回流程的观察，不碰批量撤回实现。

### 6.3 回归要求

每个进入实现的阶段 D 功能，交付时必须同时附带：

- **纯逻辑测试**：状态分类、字符串格式、参数边界、去重键和异常输入；不依赖 Android 的 policy 先行。
- **安装日志**：模块 tag、进程、精确类／方法签名、开关状态、是否解析失败；不打印消息正文、Token 或用户隐私。
- **真机矩阵**：TIM 4.1.0.4050、目标 Android 版本、开关开／关／重启、与相邻 Hook 的组合（见第 2 节），逐项记录 U0→U1/U2 的证据。
- **失败行为**：目标类或方法缺失时不安装、不崩溃、不退回更宽的公共 Hook；异常只影响该模块。
- **回滚**：独立配置、无数据库 schema 变更、关闭开关重启可恢复原生；若改布局，只改自己注入的 View 并能在移除时恢复。
- **注册表一致性**：新增模块后才更新 `FeatureRegistry`，并同步现有计数与测试；研究文档阶段不改计数。

### 6.4 文档交付约定

- 研究文档只写「证据 + 缺口 + 方案」，不写未执行的源码结果；实现文档单独交付，不能把提议写成已完成。
- 引用事实必须给「路径:行号」或「类.方法 + 原始 smali／JADX 轮次」；引用 QAux 时必须标 E4，不能伪装成 TIM 目标已核实。
- 版本变更（TIM 版本、BT7274 分支、注册表计数）要写入文档头；过期结论要标「对 TIM 4.1.0.4050 有效」，重新验证后再改状态。
- 每轮报告继续把「前 5 项得分」和「首批推荐」分开：前者是排序，后者还必须通过副作用与验证门槛。
- 文档中禁止把 `Compile`、`JVM 测试`、`静态类存在` 写成 `真机已验证`；U2 必须有设备、版本、路径、开关和结果。

---

## 7. 本轮证据索引

| 用途 | 路径／类 | 关键行或事实 |
|---|---|---|
| NoSeq 状态 | `work/tim/r4_out/code/com_tencent_qqnt_kernel_nativeinterface_MsgConstant.java` | 373-376：0/1/2/3 常量名 |
| NoSeq 使用点 | `work/tim/r4_out/code/com_tencent_qqnt_aio_menu_processor_MenuReplyProcessor.java` | 79-80：状态 3 被识别为 NoSeq |
| NoSeq 气泡字段 | `analysis/tim_smali/smali_classes2/com/tencent/mobileqq/aio/msglist/holder/AIOBubbleMsgItemVB.smali` | 63：`E:View`；126 构造；215 初始化 E；1550 绑定 |
| NoSeq 参考 | `work/qaux/full/app/src/main/java/nep/timeline/PromptForNoSeqMessage.kt` | 100：过滤灰条；108 起 UI 注入参考 |
| 精确未读渲染 | `com_tencent_widget_b.java` | 14-45：5 参数字徽标；66-117：TextView 路径 |
| 精确未读上限 | `analysis/tim_smali/smali_classes3/com/tencent/mobileqq/quibadge/QUIBadge.smali` | 1066-1087：`updateNum` 与 99+；3210：`setRedNum`；3291：`setRedText` |
| 隐藏底栏控制流 | `analysis/tim_smali/smali_classes3/com/tencent/mobileqq/activity/framebusiness/controllerinject/FrameControllerInjectImpl.smali` | 315-377：`b` 调用 `widget.b.a` |
| 现有隐藏实现 | `app/src/main/java/com/bt7274/hooks/HideFrameTabUnreadHook.kt` | 33-41：两个空实现目标 |
| 现有注册表 | `app/src/main/java/com/bt7274/ui/data/FeatureRegistry.kt` | 137-143、164-170、219-225、318-343 |
| 复读 UI | `work/tim/r3_out/code/com_tencent_mobileqq_aio_msglist_holder_component_msgfollow_AIOMsgFollowComponent.java` | 201-226：S1/T1；247 起 onClick |
| 复读原生 API | `work/tim/r4_out/code/com_tencent_qqnt_kernel_nativeinterface_IKernelMsgService.java` | 831/851/1056/1456 与接口 1827/1835/1917/2077 |
| 复读参考 | `work/qaux/full/app/src/main/java/cc/hicore/hook/RepeaterPlus.java` | 399-447：取消息、转发/发送；449-470：类型过滤 |
| 群资料数据 | `analysis/tim_smali/smali_classes13/com/tencent/mobileqq/troop/data/TroopInfoData.smali` | 117、125、169、195、199、201、215、221、225 |
| 群资料 UI | `analysis/tim_smali/smali_classes13/com/tencent/mobileqq/troop/troopcard/reborn/TroopInfoCardFragment.smali` | 74、289、629、854 |
| 群资料 VM | `.../troopcard/reborn/vm/TroopBasicInfoViewModel.smali` | 混淆 LiveData 与 getter；语义待映射 |
| 禁言事件 | `analysis/tim_smali/smali_classes8/com/tencent/imcore/message/af$f.smali` | 95 方法；127/355 返回假；207-211 subtype 12/14 分支 |
| TIM 本地灰条 API | `analysis/tim_smali/smali_classes16/com/tencent/qqnt/graytips/api/impl/NtGrayTipApiImpl.smali` | 130：`addLocalGrayTip`；190 起构造 Contact／JsonGrayElement／调用 `u.c0` |
| 灰条 builder | `analysis/tim_smali/smali_classes16/com/tencent/qqnt/graytips/local/LocalGrayTip$LocalGrayTipBuilder.smali` | 42 构造；1569：`m()` |
| 禁言字节参考 | `work/qaux/full/app/src/main/java/cc/ioctl/hook/chat/GagInfoDisclosure.kt` | 129-141：vMsg 偏移与 subtype 12 分支（E4） |
| 批量撤回参考 | `work/qaux/full/app/src/main/java/me/ketal/hook/MultiActionHook.kt` | 163-191：哨兵、分片 10、sleep 3500；237 哨兵值 |
| 系统 Emoji | `analysis/tim_smali/smali/com/tencent/mobileqq/text/EmotcationConstants.smali`；`.../text/processor/QQEmoticonSpanProcessor.smali` | 1237/1354 目标方法；518/595 调用点 |
| Prototype 1 边界 | `docs/research/PROTOTYPE1_DISABLE_BIG_EMOJI.md` | 17-30 调用链与路径；194-215 用户已验收状态 |
| R1 总表 | `docs/research/TIM_FEATURE_RESEARCH_R1.md` | 多选撤回、Pangu、群精华等原始论证与待验证项 |

### 7.1 动态状态汇总

- 本轮新增真机日志：0。
- 本轮新增 JVM 日志：0（没有修改或新增测试）。
- 本阶段 D 源码实现：0。
- 可确认的事实：均来自本仓库源码、TIM 原始 smali 或既有 JADX 输出；QAux 内容仅作参考。
- 需要后续验证的高优先缺口：NoSeq 灰条类型／真实状态样本；未读四组合和全路径；复读属性与测试群；群资料的 VM→字段映射；禁言真实 push 字节；批量撤回与防撤回联动。
