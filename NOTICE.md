# NOTICE — 第三方来源与许可

BT7274（Better TIM）自 v1.4 起以 **AGPL-3.0-only** 发布（见 `LICENSE`），因为部分实现参考/移植自 **QAuxiliary**，其代码与许可要求如下。

## QAuxiliary

- 项目：QAuxiliary — An Xposed module for QQ/TIM
- 仓库：<https://github.com/cinit/QAuxiliary>
- 本次参考的提交：`a8a661eb9e5b55e779e5939d2e05800311caa1e1`（`main`，2026-12-10 拉取）
- 版权：Copyright (C) 2019-2026 QAuxiliary developers / qwq233@qwq2333.top 等，详见各源文件头
- 许可：源文件头声明为 **GNU Affero General Public License v3.0 or later**，并附 **QAuxiliary 通用许可协议 v2（EULA）**；协议原文副本见 `LICENSE-QAUXILIARY.md`。该协议限制商业使用，并要求修改作品沿用同一协议、保留署名并声明修改。

### BT7274 中参考/移植自 QAuxiliary 的部分

| BT7274 文件 | QAuxiliary 来源 | 使用方式与修改说明 |
|---|---|---|
| `app/src/main/java/com/bt7274/hooks/AntiRecallHook.kt`（`installClassicRevoke` 的 `blockLegacyRevoke` 分支） | `app/src/main/java/cc/ioctl/hook/msg/RevokeMsgHook.java`（`initOnce()` 的 legacy hook：`hookBefore` → `param.setResult(null)`、遍历/清空 `ArrayList<RevokeMsgInfo>`） | 移植了"在经典层 `QQMessageFacade` 的 `void(ArrayList<boolean>)` 处理器前直接阻断并清空列表"的思路与做法；**未**移植其 native 钩子、Protobuf 解析、灰条构造（GreyTipBuilder）与配置 UI。BT7274 中的版本用 Kotlin 重写，加入 `blockLegacyRevoke` 开关与日志。 |
| `app/src/main/java/com/bt7274/hooks/AntiRecallHook.kt`（v3.0 的 `installMsfRecallBlock`） | `app/src/main/java/cc/ioctl/hook/msg/RevokeMsgHook.java`（`initNtRecallMsgHookV2` / `onMsfPushNtMethodCallback`）+ `app/src/main/proto/trpc/msg/{MsgPush,Message,ContentHead}.proto` | 参考其“在 `IQQNTWrapperSession$CppProxy.onMsfPush` 拦截 MSF 推送并按 protobuf 判断撤回类型”的思路与字段编号（C2C `528/138`、群 `732/17`）。BT7274 用自写的极简 protobuf wire 解析器读取 `MsgPush.message(1).content_head(2).type(1)/sub_type(2)`，命中后 `setResult(null)` 丢弃推送使 native 不执行撤回；未移植 QAux 的 native .so、生成式 protobuf 类、灰条伪造与本地补消息逻辑。 |
| `app/src/main/java/com/bt7274/hooks/ArkClickHook.kt` | `app/src/main/java/io/github/relimus/hook/TIMCardShareClickable.kt` | 钩点相同（`com.tencent.mobileqq.aio.msglist.holder.component.ark.d#a` 返回 true）。BT7274 版本来自归档任务实测，现与 QAuxiliary 交叉验证；未复制其框架代码。 |
| `app/src/main/java/com/bt7274/hooks/CardFallbackHook.kt` | `app/src/main/java/me/singleneuron/hook/decorator/MiniAppToStruckMsg.kt` | 采用其总结的卡片 JSON 字段名知识：QQ 小程序 `meta.detail_1.qqdocurl/url`、微信小程序 `meta.miniapp.jumpUrl`；实现为独立编写。 |
| `app/src/main/java/com/bt7274/hooks/TimEntryHook.kt`（v1.5） | `app/src/main/java/me/hd/hook/TimMineAddPdFunc.kt` | 移植「在 TIM『我』页二维码旁注入入口」的 Hook 点与布局思路（`com.tencent.mobileqq.activity.tim.mine.e` 构造 after → binding.a 根布局 + binding.d 二维码 ImageView + ConstraintSet 约束）。修改：入口文字改为 `BT7274`，点击改为启动 `com.bt7274.ui.MainActivity`；原版直接引用 AndroidX 类型，本实现改用反射以去掉 AndroidX 编译依赖。 |
| `app/src/main/java/com/bt7274/hooks/TimProfileSelectableHook.kt`（v1.5） | `app/src/main/java/com/xiaoniu/hook/TimProfileSelectable.kt` | 移植其 TIM 4.0.95+ 分支：hook `com.tencent.mobileqq.profilecard.ProfileCellView` 全部构造器 after → `mTvProfileContent.setTextIsSelectable(true)`。 |
| `app/src/main/java/com/bt7274/hooks/AntiUpdateHook.kt`（v1.5） | `app/src/main/java/cc/ioctl/hook/misc/AntiUpdate.kt` | 只移植其 `ConfigHandler` 里 `void(UpgradeDetailWrapper)` 候选方法 before `setResult(null)` 的部分（抑制升级详情/弹窗）；**未**移植 hook `UpgradeController` 全部 void/boolean 方法与 `UpgradeBannerProcessor` 的宽范围逻辑。 |
| `app/src/main/java/com/bt7274/hooks/UnlockLeftSlipHook.kt`（v1.6） | `app/src/main/java/cc/hicore/hook/UnlockLeftSlipLimit.java` | 移植 TIM≥4.0.95 分支：`ArkHelperImpl.isSupportReply(String,String,String)` → true。 |
| `app/src/main/java/com/bt7274/hooks/QZoneAdHook.kt`（v1.6） | `app/src/main/java/io/github/relimus/hook/HideQZoneAD.kt` | 移植 TIM 分支：`QZoneAdFeedDataExtKt.isShowingRecommendAd(BusinessFeedData)` before → true。 |
| `app/src/main/java/com/bt7274/hooks/AutoSendOriginalPhotoHook.kt`（v1.6） | `app/src/main/java/xyz/nextalone/hook/AutoSendOriginalPhoto.kt` | 移植 TIM≥4.0.95 分支：`PhotoPanelVB.Q0()` after 调 `s(true)`；`qbasealbum.model.Config.z()` → true。 |
| `app/src/main/java/com/bt7274/hooks/QZoneVipTipHook.kt`（v1.6） | `app/src/main/java/io/github/relimus/hook/HideQZoneVipTip.kt` | 移植两个 header 类构造器 after 把字段 `h` 置 null；默认关闭。 |
| `app/src/main/java/com/bt7274/hooks/ChannelProxyHook.kt`（v1.6） | `app/src/main/java/awoo/linwenxuan04/hook/ChannelProxyHook.kt` | 移植 `ChannelProxyExt.sendMessage(String,[BJ)V` 替换为空实现并记日志；仅在 `:MSF`，默认关闭（上游警告新版启用可能导致账号异常）。 |
| `app/src/main/java/com/bt7274/hooks/ShowAccurateGaggedTimeHook.kt`（v1.6） | `app/src/main/java/cc/hicore/hook/ShowAccurateGaggedTime.java` | 移植 TIM≥4.0.95 分支：`TroopGagUtils.remainingTimeToStringCountDown(long)` before 返回自算时间串（含 `secondToTime` 的 Kotlin 重写）。 |
| `app/src/main/java/com/bt7274/hooks/GalleryBgHook.kt`（v1.6） | `app/src/main/java/cc/ioctl/hook/chat/GalleryBgHook.java` | 只移植 TIM 4.x 走的 `RFWLayerAnimPart.updateBackgroundAlpha(int)` before 置 0；未移植其 QQ 旧画廊/DexKit 分支。 |
| `app/src/main/java/com/bt7274/hooks/ChatInputHintHook.kt`（v1.6） | `app/src/main/java/xyz/nextalone/hook/ChatInputHint.kt` | 移植 TIM≥4.0.95 分支：`TimAIOInputSimpleUIVBDelegate.B()` after 找唯一 EditText 字段设置 hint；原版提示语由配置 UI 自定义，本实现固定为“输入消息…”。 |
| `app/src/main/java/com/bt7274/hooks/HideFrameTabUnreadHook.kt`（v1.8） | `app/src/main/java/xyz/nextalone/hook/HideFrameTabUnreadMsgCount.kt` | 移植 TIM≥4.0.95 分支的两处：`TabFrameControllerImpl.updateRedTouch` 置空；`FrameControllerInjectImpl.b(QUIBadge,int,String,int,int)` 置空（原版用 DexKit 目标 `CFrameControllerInjectImpl` 定位，本实现直接按已核实的签名定位）。 |
| `app/src/main/java/com/bt7274/hooks/FlashPicHook.kt`（v1.8） | `app/src/main/java/cc/ioctl/hook/msg/FlashPicHook.java` | 只移植 NT / TIM≥4.0.95 分支：`AIOMsgItem.getMsgRecord()` after 清除 `MsgRecord.subMsgType` 的 0x2000 闪照位；未移植其旧 QQ 的 DexKit/Gallery 分支与 `NT_remember` 标记。 |
| `app/src/main/java/com/bt7274/hooks/MiniAppHook.kt`（v2.0） | `app/src/main/java/me/singleneuron/hook/decorator/MiniAppToStruckMsg.kt` | 参考其 NT 分支思路与小程序 Ark JSON 字段口径（`app` 含 `com.tencent.miniapp`，`meta.detail_1.qqdocurl/url`、`meta.miniapp.jumpUrl`，`mqqapi://` 不转），独立实现为两个 Hook：`MsgRecord.getElements()` after 把小程序 Ark 元素替换为 `TextElement` 文本链接；`AIOArkContentComponent$b.onTouch` 在 ACTION_UP 时直接打开系统浏览器。游戏小程序排除规则（app/view/prompt/meta/JSON 键含 game 或“小游戏”）为 BT7274 自行添加，QAuxiliary 原实现未做此区分。未移植其 `ItemBuilderFactoryHook` 装饰器框架。 v3.0 补：新建文本 `MsgElement` 设置 `elementType=1`，与 QAuxiliary `cc.hicore.message.common.MsgBuilder.nt_build_text` 的构造方式一致，修复二次刷新落入 AIOUnsuportContentComponent。v3.1 再补：在 `LMsgListUtil;->f(MsgRecord,boolean)`（`createMsgItemByType`，含字符串 `[createMsgItemByType] err. msgType=`）before 就把 MsgRecord 替换为文本，确保 `AIOMsgItem` 以文本类型构造；对应 QAux 的 `ItemBuilderFactoryHook` hook `MsgListUtil_createMsgItem` before 时机，但 BT7274 直接按 TIM 4.1.0.4050 的类/方法描述符定位。v3.3 追加：`pickHttpUrl` 改用 `isUsableBrowserUrl`，过滤 B 站官网裸首页（`bilibili.com/www.bilibili.com/m.bilibili.com` 且 path 为空或 `/`）以及 `m.q.qq.com/a/s/<token>` 小程序落地页；这类泛小程序卡片保留原样，仅带 `b23.tv/xxxx`、`/video/BV...` 等真实内容路径的链接才转换。 |

| `app/src/main/java/com/bt7274/hooks/NoAppletHook.kt`（v2.1） | `me/singleneuron/hook/NoApplet.kt` + `me/singleneuron/util/NoAppletUtil.java` | 移植 `Activity.getIntent`（仅 `JumpActivity`）对 `mqqapi://share/to_fri` Base64 参数改写成 `ACTION_SEND` text/plain，及 `mini_program` scheme 去参数/`req_type=MQ==`；原作者 Alcatraz323 / noapplet。 |
| `app/src/main/java/com/bt7274/hooks/RemoveSelectedMediaHook.kt`（v2.1） | `me/hd/hook/auxiliary/chat/RemoveSelectedMedia.kt` | 移植：`SelectedMediaViewModel.V()Z` before → true。 |
| `app/src/main/java/com/bt7274/hooks/RemoveShareLimitHook.kt`（v2.1） | `io/github/memory2314/hook/RemoveShareLimit.kt` | 移植 `ForwardRecentActivity.add2ForwardTargetList(ResultRecord)` before 的反射逻辑（手动加入 `mForwardTargetMap`、`refreshRightBtn`、同步 `mSelectedAndSearchBar`/`mSearchFragment`、result=true）。 |
| `app/src/main/java/com/bt7274/hooks/DisableCrashReportHook.kt`（v2.1） | `cc/ioctl/hook/misc/DisableQQCrashReportManager.kt` | 移植 `QQCrashReportManager` 唯一 public 非 static void 两参方法 before 置空。 |
| `app/src/main/java/com/bt7274/hooks/RemoveQbossAdHook.kt`（v2.1） | `cc/ioctl/hook/ui/title/RemoveQbossAD.kt` | 移植 `VasADBannerManager` 唯一 public 非 static boolean 无参方法 → false；`RenewalsBannerProcessor.onMessage(Message,long,boolean)` → 置空。 |
| `app/src/main/java/com/bt7274/hooks/DisableLeftSwipeVibrateHook.kt`（v2.1） | `me/hd/hook/auxiliary/chat/DisableLeftSwipeReplyVibrate.kt` | 移植 `AIOConfigImpl` / `AIOConfigNtImpl` 的 `canSwipeReplyVibrate(Context)` → false。 |
| `app/src/main/java/com/bt7274/hooks/HideQZoneBannerHook.kt`（v2.1） | `io/github/fusumayuki/hook/HideQZoneGuidePublishMoodBanner.kt` | 移植 `QZoneGuidePublishMoodBanner.h(ViewStub)` before 置空并禁用点击。 |
| `app/src/main/java/com/bt7274/hooks/RemoveDotOneHook.kt`（v2.1） | `cc/microblock/hook/RemoveDotOne.kt` | 移植 `FileElement.getFileName` before 把 `fileName` 末尾 `.1` 去掉。 |
| `app/src/main/java/com/bt7274/hooks/OffRelationshipHook.kt`（v2.1） | `top/linl/hook/OffRelationshipIdentification.java` | 移植 `ProfileInStepComponent.onDataUpdate(ProfileCardInfo)` after 隐藏关系标识容器（实现上按字段类型找 RFWCardListView 并 GONE 其 parent）。 |

| `app/src/main/java/com/bt7274/hooks/FullTroopJoinTimeHook.kt`（v2.2） | `com/xiaoniu/hook/FullTroopMemberJoinTime.kt` | 移植 `ElegantProfileTroopMemInfoComponent.getTroopMemeJoinTime(Context, ProfileCardInfo)` after：把“xxxx年加入该群”补全为 `DateFormat.format("yyyy年MM月dd日加入该群", joinTime*1000)`。原版仅 QQ 可用，本移植在 TIM 4.1.0.4050 核实了同一类/方法存在。 |
| `app/src/main/java/com/bt7274/hooks/SortAtListHook.kt`（v2.2） | `top/suzhelan/hook/item/SortAtList.kt` | 移植 `SubmitListEvent.getItemList()` after 按 rank 稳定排序（OWNER=1、ADMIN=2、isRobot=3、MEMBER=4、其它=5、异常=99），全部用原名/原字段反射实现。 |

| `app/src/main/java/com/bt7274/hooks/TroopTitleUnlockHook.kt`（v2.3） | 无（BT7274 自行逆向 QQ 9.5.0.44475 × TIM 4.1.0.4050，未复制 QAuxiliary 代码） | 差异：QQ `TroopMemberLevelUtilsApiImpl.isNewRealLevelGrayTroop(String)Z` 恒 true，TIM 同方法及 `TroopMemberLevelServiceImpl.isNewRealLevelGrayTroop` 查询 `getConfig().i(troopUin)` 灰名单；`SwitchFilter.a` 用该判定过滤成员等级块。本 Hook after 将 TIM 服务层/工具层 `isNewRealLevelGrayTroop` 及配置类 `TroopMemberLevelConfig.i(String)Z` 的结果置 true，恢复 QQ 行为。v2.4 追加：直接 after 强制 \TroopMemberLevelServiceImpl.isAllowDisplayInAIO(AppRuntime,TroopInfo,AIOMsgItem)Z\ → true（绕过 Anonymous/SpecialAccount/Robot/SwitchFilter 全部过滤器），并加只读诊断日志（getMemberLevelInfo / AIOMsgItem.X0 / AIOTroopMemberLevelBlock.z）。v2.5 追加：before 强制 TroopMemberLevelUtilsApiImpl.getTroopMemberRankItem(9 参) 的 TroopInfo.extDBInfo.cNewGroupRankUserFlag / cGroupRankUserFlag = 1，解除普通成员因两个开关为 false 提前 return 空 g0.a 的问题（群主/管理员因 300/301 特判不受影响，所以之前只显示群主/管理员）。v2.6 追加：在 TroopMemberLevelServiceImpl.getTroopMemberLevelForAIO 返回后，对普通成员空 MemberLevelInfo（rankTitle 空且 isShowRank=false）补 rankTitle（优先 TroopMemberInfo.getSpecialTitleStr()，否则 LV{level} 或“群成员”）、rankId=302、isShowRank=true；并 Hook AIOTroopMemberLevelBlock.h(AIOMsgItem,List) after，当 TIM 传入 payloads=0 导致 z()=false 时主动反射调用 C(msgItem) 强制绑定视图。v2.7 修复：TroopMemberInfo.level 在 TIM 实测为 10315 这类内部值，v2.6 误拼成 LV10315；改为标题优先专属头衔，其次 newRealLevel/realLevel>0 时 LV{n}，否则“群成员”，raw level 仅用于日志。v2.8 追加：Hook com.tencent.mobileqq.aio.msg.c.i(AIOMsgItem) after，按 msgId 去重后调用 ITroopMemberLevelService.sendMemberLevelUpdateEvent(peerUid, senderUid, N())，为缓存命中路径补发刷新事件，触发 TIM 自己的成员等级刷新/重绑，修复先绑定行头衔时有时无。 |
| `app/src/main/java/com/bt7274/hooks/SystemEmojiHook.kt`（D-07） | `app/src/main/java/me/singleneuron/hook/SystemEmoji.kt`（方法思路参考） | 参考 before 将 `EmotcationConstants.getSingleEmoji(I)I` 与 `getDoubleEmoji(II)I` 结果置 `-1` 的做法，BT7274 以独立 Kotlin 实现并用 `Config.systemEmoji` 默认关闭；未移植 QAux 的 DexKit/框架代码。 |

| `app/src/main/java/com/bt7274/hooks/LinkRouter.kt` + `LinkJumpHook.kt`（v3.4） | `top/xunflash/hook/MiniAppDirectJump.kt`（功能灵感，未复制代码） | QAux 的 MiniAppDirectJump 是长按卡片菜单跳原生 APP + 可配置 packageNames/regex；BT7274 做成更直接的链接路由：面板填写第三方 B 站/小红书国际版包名与 `domain=package` 规则，Hook TIM 的 `ContextWrapper/Activity.startActivity*` 中 ACTION_VIEW http(s) Intent，按 host 匹配后 `setPackage(pkg)` 深链，APP 不处理则 `getLaunchIntentForPackage` 打开主界面，否则回退浏览器；需要 QUERY_ALL_PACKAGES。v3.4.1 追加：同时识别 TIM 文本链接实际启动的 `QQBrowserActivity / QQBrowserDelegationActivity` 等显式浏览器 Intent（从 data/extras 递归提取 http(s) URL）；并通过模块 App 的只读 `ConfigProvider`（content://com.bt7274.config）跨进程读取最新包名配置，绕过 Android 17 / LSPosed 偏好文件 0660 不可读的问题。 |

| `app/src/main/java/com/bt7274/ui/MainActivity.kt`（v4.0 设置面板 UI/UX） | [SukiSU-Nova/SukiSU-Nova](https://github.com/SukiSU-Nova/SukiSU-Nova)（GPL-3.0-or-later，设计语言参考，未复制代码或资源） | 参考其 Material 3 Expressive / Miuix 设计语言：`ui/theme/Colors.kt` 的 fallback seed `#FF9CA8` 与动态取色、`Shape.kt` 的 8/12/18/24/32dp 圆角体系、`HomeMaterial.kt` 的 Hero 状态卡（primary 底+装饰环+状态胶囊+displaySmall 标题+等宽版本号）、Tonal UpdateCard、Segmented 列表与 IconTile、`FloatingBottomBar` 的悬浮 Dock 思路。BT7274 以纯平台 View 自行实现，无 Compose/AndroidX 依赖，不包含其任何源码或图片资源。v4.1 追加 Miuix 壳参考：`ui/theme/MiuixTheme.kt`（Monet 动态取色、纯黑深色选项）、`HomeMiuix.kt` ActiveStatusCard（secondaryContainerVariant 软色调 Hero 卡、CheckCircleOutline 大对勾装饰、状态胶囊、36sp 标题、等宽副标题）与 Miuix TopAppBar/AppCard 的干净留白列表语言；BT7274 在纯平台 View 内实现可切换的 Miuix / Material 两套风格，并新增首次启动更新日志弹窗。v4.1.1 起使用 Google Material Icons（Apache-2.0）矢量图标替代汉字字形方块；Material Hero 改纯 primary，Miuix Hero 软色改用 accent2 派生的 secondaryContainer。 |

### 图标

`app/src/main/res/drawable/ic_*.xml` 已改用 [TDesign Icons](https://tdesign.tencent.com/icons) 的 24px SVG 转换而成（npm 包 `tdesign-icons-svg@0.4.8`，MIT License，Copyright (c) 2021-present TDesign）。

- 来源仓库：<https://github.com/Tencent/tdesign-icons>
- 图标库页面：<https://tdesign.tencent.com/icons>
- 转换方式：保留 TDesign 的 `currentColor` 描边/填充路径，转换为 Android VectorDrawable（24dp / 24×24 viewport；描边宽度 2、square linecap 按源 SVG 保留），项目内通过 `ImageView` 的 tint 着色。
- 当前映射（BT7274 drawable → TDesign 图标）：`ic_home`→`home`、`ic_home_filled`→`home-filled`、`ic_apps`→`app`、`ic_apps_filled`→`app-filled`、`ic_link`→`usercase-link`、`ic_link_filled`→`usercase-link-filled`、`ic_bug`→`bug`、`ic_bug_filled`→`bug-filled`、`ic_settings`→`setting`、`ic_settings_filled`→`setting-filled`、`ic_arrow_back`→`arrow-left`、`ic_arrow_up`→`arrow-up`、`ic_auto_awesome`→`star-1`、`ic_chat`→`chat`、`ic_check_circle`→`check-circle`、`ic_chevron_right`→`chevron-right`、`ic_close`→`close`、`ic_error`→`error-circle`、`ic_expand_less`→`chevron-up`、`ic_expand_more`→`chevron-down`、`ic_groups`→`usergroup`、`ic_info`→`info-circle`、`ic_palette`→`palette`、`ic_refresh`→`refresh`、`ic_restore`→`history`、`ic_schedule`→`time`、`ic_science`→`tools`、`ic_search`→`search`、`ic_send`→`send`、`ic_shield`→`user-safety`、`ic_tune`→`adjustment`、`ic_warning`→`error-triangle`。
- 底部导航未选中使用 outline 版本，选中使用同语义的 filled 版本（home/app/usercase-link/bug/setting 五组），由 `MainActivity.buildBottomNavigation()` 与 `updateNavigationSelection()` 切换 drawable 并保留 tint。

TDesign Icons MIT License 原文：

```text
MIT License

Copyright (c) 2021-present TDesign

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```


### QAuxiliary 中评估过但未纳入的实现（供后续参考）

- `RevokeMsgHook` 的 NT 内核完整方案（native `nativeInitNtKernelRecallMsgHookV1p2` + `onMsfPush` Protobuf 解析 + `GreyTipBuilder`）依赖其 JNI 原生库与生成的 protobuf 类，移植成本高，未纳入。
- `MiniAppToStruckMsg`（小程序分享转可点击文本，依赖其 `ItemBuilderFactoryHook` 装饰器框架）、`HideMsgListGuild`（隐藏频道）、`RevokeGuildMsg`（频道防撤回，且上游标注 `!isTim()`）未纳入。
- 仅适用于 TIM 3.x 的 `TimReplyMsgMenu` / `FxxkPasteHereForTIM` / `RemoveTIMOpenContactTip` / `FxxkGroupChangeNotificationTipsForTIM` / `TimRemoveToastTips` 未移植（TIM 4.1.0.4050 类名/版本不匹配）。
- `TimBarAddEssenceHook`（群标题栏精华入口，依赖其 `SessionHooker` 框架）未纳入。
- v1.8 已补入 `HideFrameTabUnreadMsgCount`（用已核实的 `FrameControllerInjectImpl.b` 签名替代 DexKit 目标）与 `FlashPicHook` 的 TIM 分支。
- 第二组中仍未移植的项：`Emoji2Sticker`、`SendPangu`、`ShowMsgCount`、`MultiActionHook`、`PromptForNoSeqMessage`、`GagInfoDisclosure` 依赖 QAuxiliary 构建期生成的 DexKit 目标类（如 `EmoMsgUtils_isSingleLottie_QQNT`、`AIOTextElementCtor`、`CCustomWidgetUtil_updateCustomNoteTxt_NT`、`NBaseChatPie_createMulti`、`CMessageRecordFactory` 等，仓库源码树中不存在这些生成文件），或依赖其 `NtGrayTipHelper`/`BaseBubbleBuilderHook` 框架；`SimplifyChatLongItem` / `SimplifyContactTabs` / `SimplifyEmoPanel` / `SimplifyRecentDialog` 依赖其多选偏好 UI（`MultiItemDelayableHook`），尚未做简化定值版。

## Material3TIM（设计灵感，未复制代码）

- 项目：Material3TIM — Delicious Material 3 Expressive (and MIUIX) UI for NT TIM
- 仓库：<https://github.com/linx3141/Material3TIM>
- 许可：GPL-3.0
- 用途：v1.9 的 BT7274 设置面板与 TIM「我」页入口的视觉风格参考了其 Material 3 Expressive / KernelSU Manager 风格（大圆角、色调卡片、单一强调色、Expressive 开关、胶囊入口）。它是基于 Jetpack Compose 的整套 TIM UI 替换，而 BT7274 是零 AndroidX/Compose 依赖的纯平台 View 模块，因此**没有复制其任何代码或资源**，仅借鉴设计语言。

## 声明

- BT7274 与 QAuxiliary、Material3TIM、腾讯均无关联。
- 若移除上述 QAuxiliary 相关实现，BT7274 的其余原创部分可另行以 MIT 发布；当前合并分发版本以 `LICENSE`（AGPL-3.0）+ `LICENSE-QAUXILIARY.md` 为准。
