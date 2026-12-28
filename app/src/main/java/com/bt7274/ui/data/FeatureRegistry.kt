package com.bt7274.ui.data

import android.content.SharedPreferences

/**
 * BT7274 UI 2.0 Feature Registry（Stage 3 起唯一数据源）。
 *
 * 数据由 v4.1.1 源码审计生成并随 Flagship 阶段扩展：36 个 Hook 安装模块 + 44 个布尔开关（其中 debugLog 不绑定 Hook）。
 * 修改配置 key / 默认值 / 风险 / 依赖时先改 docs/ui2/feature-registry.draft.json 或本文件，
 * 并在 FeatureRegistrySanity 中保持 36 / 44 校验。
 */
object FeatureRegistry {
    const val TARGET_PACKAGE = "com.tencent.tim"
    const val EXPECTED_TIM_VERSION = "4.1.0.4050"
    /** 设备上 TIM 的 versionName 是 4.1.0、versionCode 是 4050；两者任一匹配即视为目标版本。 */
    const val EXPECTED_TIM_VERSION_NAME = "4.1.0"
    const val EXPECTED_TIM_VERSION_CODE = 4050L

    enum class Risk(val label: String) { LOW("低风险"), MEDIUM("中风险"), HIGH("高风险") }
    enum class ApplyMode(val label: String) { IMMEDIATE("立即生效"), TIM_RESTART("重启 TIM 后生效") }
    enum class ModuleState(val label: String) { ENABLED("已启用"), PARTIAL("部分启用"), DISABLED("已关闭"), CONFIGURED("已配置"), UNCONFIGURED("未配置") }

    data class Category(val id: String, val title: String, val icon: String, val summary: String)

    data class ToggleSpec(
        val key: String,
        val title: String,
        val summary: String,
        val risk: Risk,
        val warning: Boolean,
        val defaultOn: Boolean,
        val categoryId: String,
        val moduleId: String?,
        val dependsOn: List<String>,
        val applyMode: ApplyMode
    )

    data class ModuleSpec(
        val id: String,
        val hookClass: String,
        val title: String,
        val summary: String,
        val categoryId: String,
        val icon: String,
        val toggleKeys: List<String>,
        val scopes: String,
        val mechanism: String,
        val logTag: String,
        val applyMode: ApplyMode,
        val ruleDriven: Boolean = false
    )

    val categories: List<Category> = listOf(
        Category("identity", "身份与解锁", "ic_shield", "QUA、AppID、小程序 SDK 与本地灰度解锁"),
        Category("message", "消息增强", "ic_chat", "防撤回、左滑回复、闪照、输入框、禁言时间"),
        Category("card_link", "卡片与链接", "ic_link", "Ark、WebView UA、卡片兜底、小程序转链接、链接路由"),
        Category("ui_clean", "界面净化", "ic_tune", "入口、广告、横幅、未读数、透明背景、关系标识"),
        Category("group", "群组增强", "ic_groups", "入群时间、@ 排序、群头衔/成员等级"),
        Category("send_share", "发送与分享", "ic_send", "原图、选图限制、转发限制"),
        Category("system", "系统与隐私", "ic_science", "升级弹窗、崩溃上报、环境检测、调试日志"),
    )

    val modules: List<ModuleSpec> = listOf(
        ModuleSpec(
            id = "identity", hookClass = "IdentityHook", title = "身份伪装",
            summary = "QUA 版本串伪装、可选局部 AppID 伪装，解除版本墙", categoryId = "identity", icon = "ic_shield",
            toggleKeys = listOf("identity", "spoofQua", "spoofAppId", "spoofOnlyOutsideAuth"),
            scopes = "main / :MSF / :peak / :openSdk / :qzone / :qzonevideo / :mini* / :tool / :plugins",
            mechanism = "按 Build/QUA 与 AppID 调用点做分级替换；spoofQua 只改版本段/build/渠道；spoofAppId 仅在非登录调用栈生效，L.inAuthStack() 命中时保留原生 AppID。",
            logTag = "mod:identity", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
        ModuleSpec(
            id = "feature_unlock", hookClass = "FeatureUnlockHook", title = "小程序 SDK 解锁",
            summary = "解除 TIM 降级分支与本地灰度限制，让小程序容器按 QQ 逻辑运行", categoryId = "identity", icon = "ic_shield",
            toggleKeys = listOf("featureUnlock", "unlockMiniApp"),
            scopes = "main / :mini* / :tool / :plugins",
            mechanism = "QUAUtil.isTimApp() 返回 false，解除 TIM 的残缺分支；放行本地灰度开关。",
            logTag = "mod:feature", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
        ModuleSpec(
            id = "webview_ua", hookClass = "YearReportHook", title = "年度报告 / H5 解禁",
            summary = "去掉 WebView UA 中的 TIM / MIT 标记", categoryId = "card_link", icon = "ic_link",
            toggleKeys = listOf("fixWebViewUa"),
            scopes = "所有进程尝试安装（类不存在时静默 MISS）",
            mechanism = "WebView UA 去除 MIT/4.1.0、MIT/AND_4.1.0；覆盖 :tool 等渲染进程。",
            logTag = "mod:ua", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
        ModuleSpec(
            id = "ark_click", hookClass = "ArkClickHook", title = "Ark 卡片点击放行",
            summary = "绕过 Ark 点击白名单，使用 TIM 内置渲染器打开卡片", categoryId = "card_link", icon = "ic_link",
            toggleKeys = listOf("arkClickBypass"),
            scopes = "所有进程尝试安装（主进程必有目标类）",
            mechanism = "ArkConfigModel 的 (appName, bizSrc) 白名单判定放行，不再弹“请使用最新版 QQ”。",
            logTag = "mod:ark", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
        ModuleSpec(
            id = "card_fallback", hookClass = "CardFallbackHook", title = "卡片外链兜底",
            summary = "Ark 未消费触摸时提取 http(s) 外链交给浏览器 / APP", categoryId = "card_link", icon = "ic_link",
            toggleKeys = listOf("cardFallback"),
            scopes = "main / :qzone / :qzonevideo",
            mechanism = "读取 ArkMsgModel 的 meta / sourceUrl，按 jumpUrl → qqdocurl → url 等顺序提取 http(s) 链接，经 LinkRouter 打开。",
            logTag = "mod:card", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
        ModuleSpec(
            id = "miniapp", hookClass = "MiniAppHook", title = "小程序分享卡转链接",
            summary = "接收侧转文本链接，或点击时直接外部打开", categoryId = "card_link", icon = "ic_link",
            toggleKeys = listOf("miniAppToLink", "miniAppBrowser"),
            scopes = "main",
            mechanism = "接收侧：MsgListUtil.f(MsgRecord, boolean) 构造 AIOMsgItem 之前把非游戏小程序卡片替换为 elementType=1 的文本消息；点击侧：拦截 AIOArkContentComponent.onTouch，从 meta 提取 http(s) 链接交给 LinkRouter。",
            logTag = "mod:miniapp", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
        ModuleSpec(
            id = "no_applet", hookClass = "NoAppletHook", title = "分享跳转改文本",
            summary = "发送侧把 mqqapi://share/to_fri 分享改写为纯文本链接", categoryId = "card_link", icon = "ic_link",
            toggleKeys = listOf("noApplet"),
            scopes = "main",
            mechanism = "JumpActivity 收到分享跳转时解析 Base64 标题/描述/链接，改写为 text/plain 文本分享。",
            logTag = "mod:noapplet", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
        ModuleSpec(
            id = "link_jump", hookClass = "LinkJumpHook", title = "链接跳转 APP",
            summary = "按域名规则把 TIM 内的 http(s) 链接交给配置的第三方 APP 或系统浏览器", categoryId = "card_link", icon = "ic_link",
            toggleKeys = listOf(),
            scopes = "main",
            mechanism = "Hook ContextWrapper / Activity 的 startActivity*，识别 ACTION_VIEW 与 TIM 显式 QQBrowserActivity / QQBrowserDelegationActivity Intent；从 data/extras 提取 URL，经 RuleEngine 匹配；优先深链，其次打开 APP 主界面，否则系统浏览器。规则字符串由 ConfigProvider 实时同步。",
            logTag = "mod:linkjump", applyMode = ApplyMode.IMMEDIATE,
            ruleDriven = true
        ),
        ModuleSpec(
            id = "anti_recall", hookClass = "AntiRecallHook", title = "消息防撤回",
            summary = "保留已接收的撤回消息；推送拦截、元素回填、经典层阻断、灰条改写", categoryId = "message", icon = "ic_chat",
            toggleKeys = listOf("antiRecall", "keepRecallContent", "blockLegacyRevoke", "recallTipRewrite"),
            scopes = "main / :MSF / :peak / :openSdk",
            mechanism = "① 推送层：hook IQQNTWrapperSession\$CppProxy.onMsfPush，解析 trpc.msg.olpush.OlPushService.MsgPush protobuf；C2C type=528/sub=138、群 type=732/sub=17 命中后 result=null，native 收不到撤回。② 元素回填：比较 MsgRecord.elements 类型序列并恢复原元素。③ 经典层：QQMessageFacade 撤回处理器前 setResult(null)。④ 灰条文案改为“对方尝试撤回此消息”。通过 Application.onCreate after 与直接安装双路径确保早于 NT 初始化。",
            logTag = "mod:recall", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
        ModuleSpec(
            id = "left_slip", hookClass = "UnlockLeftSlipHook", title = "左滑回复",
            summary = "允许对各种消息左滑引用回复", categoryId = "message", icon = "ic_chat",
            toggleKeys = listOf("unlockLeftSlip"),
            scopes = "main",
            mechanism = "ArkHelperImpl.isSupportReply 返回 true。",
            logTag = "mod:leftslip", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
        ModuleSpec(
            id = "flash_pic", hookClass = "FlashPicHook", title = "闪照以图片方式打开",
            summary = "清除闪照标记，以普通图片查看且不销毁", categoryId = "message", icon = "ic_chat",
            toggleKeys = listOf("flashPicAsImage"),
            scopes = "main",
            mechanism = "清除 MsgRecord.subMsgType 的 8192 闪照位。",
            logTag = "mod:flashpic", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
        ModuleSpec(
            id = "disable_big_emoji", hookClass = "DisableBigEmojiHook", title = "关闭大号 Emoji",
            summary = "仅普通消息发送中的单个大号 Emoji 按普通 Emoji 处理；草稿、转发、合并转发/评论与调试面板保持原生（不转贴纸、不屏蔽 Emoji）",
            categoryId = "message", icon = "ic_chat",
            toggleKeys = listOf("disableBigEmoji"),
            scopes = "main（主进程；与 HookEntry 中 isMain 注册位置一致；类/方法缺失时按安装失败上报）",
            mechanism = "在已验证的普通发送入口建立每线程嵌套发送上下文；仅上下文有效且原方法返回 true 时，after Hook com.tencent.mobileqq.aio.utils.t.b(String) 将结果改为 false；原返回 false 或异常不处理。草稿/转发/调试等路径不建立上下文。",
            logTag = "mod:bigemoji", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
        ModuleSpec(
            id = "system_emoji", hookClass = "SystemEmojiHook", title = "强制系统 Emoji",
            summary = "让 QQ 表情编码走系统字形 fallback；仅影响文本渲染，不修改输入内容或消息数据",
            categoryId = "message", icon = "ic_chat",
            toggleKeys = listOf("systemEmoji"),
            scopes = "main",
            mechanism = "EmotcationConstants.getSingleEmoji(I)I 与 getDoubleEmoji(II)I before 返回 -1，让 QQEmoticonSpanProcessor 走系统 Emoji 字形；默认关闭，需重启 TIM。",
            logTag = "mod:sysemoji", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
        ModuleSpec(
            id = "no_seq_hint", hookClass = "NoSeqHintHook", title = "NoSeq 发送状态提示",
            summary = "对 TIM 标记为 NoSeq（sendStatus==3）的消息在气泡中显示“可能未成功发送”本地提示",
            categoryId = "message", icon = "ic_chat",
            toggleKeys = listOf("noSeqHint"),
            scopes = "main",
            mechanism = "AIOBubbleMsgItemVB.Y1 after：读取 MsgRecord.sendStatus，仅 ==3 时在气泡根视图附加带 tag 的 TextView；不改消息、不发送请求。",
            logTag = "mod:noseq", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
        ModuleSpec(
            id = "exact_unread_count", hookClass = "ExactUnreadCountHook", title = "显示精确未读数量",
            summary = "对已核实的 QUIBadge/widget.b.a 路径显示完整未读整数，不受 99+ 截断；hideTabUnread 仍优先隐藏底栏",
            categoryId = "ui_clean", icon = "ic_tune",
            toggleKeys = listOf("exactUnreadCount"),
            scopes = "main",
            mechanism = "widget.b.a before 将上限参数提升为 Int.MAX_VALUE；QUIBadge.updateNum after 仅对 >99 覆盖 mText 为完整整数并 invalidate；不改真实计数、不发送请求。",
            logTag = "mod:unreadcount", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
        ModuleSpec(
            id = "gag_time", hookClass = "ShowAccurateGaggedTimeHook", title = "禁言剩余时间精确到秒",
            summary = "被禁言剩余时间显示到秒", categoryId = "message", icon = "ic_chat",
            toggleKeys = listOf("accurateGagTime"),
            scopes = "main",
            mechanism = "TroopGagUtils.remainingTimeToStringCountDown 自定义输出。",
            logTag = "mod:gagtime", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
        ModuleSpec(
            id = "input_hint", hookClass = "ChatInputHintHook", title = "输入框提示文字",
            summary = "输入框 hint 显示为“输入消息…”", categoryId = "message", icon = "ic_chat",
            toggleKeys = listOf("chatInputHint"),
            scopes = "main",
            mechanism = "TimAIOInputSimpleUIVBDelegate.B 后设置 EditText hint。",
            logTag = "mod:inputhint", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
        ModuleSpec(
            id = "swipe_vibrate", hookClass = "DisableLeftSwipeVibrateHook", title = "禁用左滑回复震动",
            summary = "左滑回复时不再触发震动反馈", categoryId = "message", icon = "ic_chat",
            toggleKeys = listOf("disableLeftSwipeVibrate"),
            scopes = "main",
            mechanism = "AIOConfigImpl / AIOConfigNtImpl.canSwipeReplyVibrate → false。",
            logTag = "mod:swipevibrate", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
        ModuleSpec(
            id = "tim_entry", hookClass = "TimEntryHook", title = "TIM「我」页 BT7274 入口",
            summary = "在二维码图标旁注入 BT7274 胶囊入口", categoryId = "ui_clean", icon = "ic_tune",
            toggleKeys = listOf("timMineEntry"),
            scopes = "main",
            mechanism = "在 TimMineAddPdFunc 的入口区域注入胶囊按钮，点击打开 BT7274 面板。",
            logTag = "mod:entry", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
        ModuleSpec(
            id = "profile_selectable", hookClass = "TimProfileSelectableHook", title = "资料卡文字可选中",
            summary = "资料卡文字可长按选中 / 复制", categoryId = "ui_clean", icon = "ic_tune",
            toggleKeys = listOf("profileSelectable"),
            scopes = "main",
            mechanism = "ProfileCellView 的 mTvProfileContent 设为可选中。",
            logTag = "mod:profile", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
        ModuleSpec(
            id = "hide_tab_unread", hookClass = "HideFrameTabUnreadHook", title = "隐藏底栏未读数",
            summary = "隐藏消息列表底栏的未读数字角标", categoryId = "ui_clean", icon = "ic_tune",
            toggleKeys = listOf("hideTabUnread"),
            scopes = "main",
            mechanism = "隐藏 FrameTab 未读消息计数。",
            logTag = "mod:tabunread", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
        ModuleSpec(
            id = "gallery_bg", hookClass = "GalleryBgHook", title = "聊天看图透明背景",
            summary = "大图预览背景透明", categoryId = "ui_clean", icon = "ic_tune",
            toggleKeys = listOf("galleryTransparentBg"),
            scopes = "main / :peak",
            mechanism = "RFWLayerAnimPart.updateBackgroundAlpha 参数置 0。",
            logTag = "mod:gallerybg", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
        ModuleSpec(
            id = "qzone_ad", hookClass = "QZoneAdHook", title = "隐藏空间推荐广告",
            summary = "隐藏 QQ 空间 / 好友动态广告", categoryId = "ui_clean", icon = "ic_tune",
            toggleKeys = listOf("hideQZoneAd"),
            scopes = "main / :qzone / :qzonevideo",
            mechanism = "QZoneAdFeedDataExtKt.isShowingRecommendAd 返回 true。",
            logTag = "mod:qzonead", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
        ModuleSpec(
            id = "qzone_vip_tip", hookClass = "QZoneVipTipHook", title = "隐藏空间 VIP 提示",
            summary = "隐藏空间头像下的 VIP 提示；副作用：小眼睛动画消失", categoryId = "ui_clean", icon = "ic_tune",
            toggleKeys = listOf("hideQZoneVipTip"),
            scopes = "main / :qzone / :qzonevideo",
            mechanism = "隐藏空间头像下的 VIP 提示；属于视觉清理项，默认关闭并标注副作用。",
            logTag = "mod:qzviptip", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
        ModuleSpec(
            id = "qboss_ad", hookClass = "RemoveQbossAdHook", title = "移除消息列表顶栏广告",
            summary = "移除消息列表顶栏横幅广告", categoryId = "ui_clean", icon = "ic_tune",
            toggleKeys = listOf("removeQbossAd"),
            scopes = "main",
            mechanism = "VasADBannerManager + RenewalsBannerProcessor 双拦截。",
            logTag = "mod:qboss", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
        ModuleSpec(
            id = "qzone_banner", hookClass = "HideQZoneBannerHook", title = "隐藏空间顶部横幅",
            summary = "隐藏空间动态顶部横幅", categoryId = "ui_clean", icon = "ic_tune",
            toggleKeys = listOf("hideQZoneBanner"),
            scopes = "main / :qzone / :qzonevideo",
            mechanism = "QZoneGuidePublishMoodBanner.h 置空。",
            logTag = "mod:qzonebanner", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
        ModuleSpec(
            id = "dot_one", hookClass = "RemoveDotOneHook", title = "自动去掉 .1 文件后缀",
            summary = "消息里 apk 文件名后的 .1 自动剥离", categoryId = "ui_clean", icon = "ic_tune",
            toggleKeys = listOf("removeDotOne"),
            scopes = "main",
            mechanism = "FileElement.getFileName 读到 .1 后缀时剥掉。",
            logTag = "mod:dotone", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
        ModuleSpec(
            id = "off_relationship", hookClass = "OffRelationshipHook", title = "精简陌生人资料卡关系标识",
            summary = "隐藏陌生人资料卡的关系标识", categoryId = "ui_clean", icon = "ic_tune",
            toggleKeys = listOf("offRelationship"),
            scopes = "main",
            mechanism = "ProfileInStepComponent.onDataUpdate 后隐藏 RFWCardListView 及其容器。",
            logTag = "mod:offrelation", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
        ModuleSpec(
            id = "original_photo", hookClass = "AutoSendOriginalPhotoHook", title = "聊天自动发送原图",
            summary = "选图时自动勾选原图", categoryId = "send_share", icon = "ic_send",
            toggleKeys = listOf("autoSendOriginalPhoto"),
            scopes = "main / :peak",
            mechanism = "半屏相册自动勾选原图，全屏相册 Config.z() 返回 true。",
            logTag = "mod:origphoto", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
        ModuleSpec(
            id = "media_limit", hookClass = "RemoveSelectedMediaHook", title = "移除选图 20 张限制",
            summary = "选择图片/视频不再受 20 张上限限制", categoryId = "send_share", icon = "ic_send",
            toggleKeys = listOf("removeSelectedMediaLimit"),
            scopes = "main",
            mechanism = "SelectedMediaViewModel.V() 恒为 true。",
            logTag = "mod:medialimit", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
        ModuleSpec(
            id = "share_limit", hookClass = "RemoveShareLimitHook", title = "去除转发 9 人限制",
            summary = "转发联系人不再受 9 人上限限制", categoryId = "send_share", icon = "ic_send",
            toggleKeys = listOf("removeShareLimit"),
            scopes = "main",
            mechanism = "绕过 ForwardRecentActivity.add2ForwardTargetList 的 9 人上限。",
            logTag = "mod:sharelimit", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
        ModuleSpec(
            id = "join_time", hookClass = "FullTroopJoinTimeHook", title = "显示完整入群时间",
            summary = "群成员资料卡入群时间精确到日", categoryId = "group", icon = "ic_groups",
            toggleKeys = listOf("fullTroopJoinTime"),
            scopes = "main",
            mechanism = "把“xxxx年加入该群”补全为“yyyy年MM月dd日加入该群”。",
            logTag = "mod:troopjointime", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
        ModuleSpec(
            id = "sort_at", hookClass = "SortAtListHook", title = "@ 列表身份优先排序",
            summary = "群主 → 管理员 → 机器人 → 普通成员", categoryId = "group", icon = "ic_groups",
            toggleKeys = listOf("sortAtList"),
            scopes = "main",
            mechanism = "@ 列表按群主、管理员、机器人、普通成员排序。",
            logTag = "mod:sortat", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
        ModuleSpec(
            id = "troop_titles", hookClass = "TroopTitleUnlockHook", title = "群头衔 / 成员等级解锁",
            summary = "放行灰度过滤，补全空头衔并强制绑定 AIOTroopMemberLevelBlock", categoryId = "group", icon = "ic_groups",
            toggleKeys = listOf("unlockTroopTitles"),
            scopes = "main",
            mechanism = "isAllowDisplayInAIO=true、isNewRealLevelGrayTroop=true、extDBInfo 群等级开关放行；rankTitle 为空时按专属头衔 → LV{newRealLevel} → “群成员”（不用内部 level=10315）补全；强制 AIOTroopMemberLevelBlock.h after 绑定并补发 sendMemberLevelUpdateEvent。",
            logTag = "mod:trooprank", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
        ModuleSpec(
            id = "channel_proxy", hookClass = "ChannelProxyHook", title = "环境检测上报拦截",
            summary = "拦截 trpc.o3.* 环境检测上报（实验性）", categoryId = "system", icon = "ic_science",
            toggleKeys = listOf("channelProxyBlock"),
            scopes = ":MSF only",
            mechanism = "只在 :MSF 进程拦截 trpc.o3.* 环境检测上报；上游警告新版启用可能导致账号异常下线或冻结。",
            logTag = "mod:channelproxy", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
        ModuleSpec(
            id = "crash_report", hookClass = "DisableCrashReportHook", title = "禁用崩溃日志上报",
            summary = "拦截 QQCrashReportManager 崩溃上报入口", categoryId = "system", icon = "ic_science",
            toggleKeys = listOf("disableCrashReport"),
            scopes = "所有进程",
            mechanism = "拦截 QQCrashReportManager 崩溃上报入口，避免日志携带模块信息。",
            logTag = "mod:crashreport", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
        ModuleSpec(
            id = "anti_update", hookClass = "AntiUpdateHook", title = "屏蔽 TIM 升级弹窗",
            summary = "跳过 TIM 升级弹窗处理", categoryId = "system", icon = "ic_science",
            toggleKeys = listOf("suppressUpdateDialog"),
            scopes = "main",
            mechanism = "跳过 ConfigHandler 的 void(UpgradeDetailWrapper) 弹窗处理；副作用：TIM 不再主动提示升级，可能影响安全更新。",
            logTag = "mod:antiupdate", applyMode = ApplyMode.TIM_RESTART,
            ruleDriven = false
        ),
    )

    val toggles: List<ToggleSpec> = listOf(
        ToggleSpec(
            key = "identity", title = "身份伪装总开关",
            summary = "控制 QUA / AppID 伪装是否生效；关闭后整个 IdentityHook 不安装",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "identity", moduleId = "identity",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "spoofQua", title = "QUA 版本串 → QQ 9.5.0",
            summary = "对外上报 V1_AND_SQ_9.5.0_17430_YYB_D；QUA 是版本串，不参与登录票据",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "identity", moduleId = "identity",
            dependsOn = listOf("identity"), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "spoofAppId", title = "AppID → QQ（高风险）",
            summary = "仅在非登录调用栈把 AppID 伪装成 QQ；涉及 wtlogin 票据派生，默认关闭",
            risk = Risk.HIGH, warning = true, defaultOn = false,
            categoryId = "identity", moduleId = "identity",
            dependsOn = listOf("identity"), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "spoofOnlyOutsideAuth", title = "AppID 仅在非登录链路生效",
            summary = "开启 spoofAppId 时，登录/鉴权调用栈保留 TIM 原生 AppID（局部伪装）",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "identity", moduleId = "identity",
            dependsOn = listOf("identity"), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "featureUnlock", title = "小程序解锁总开关",
            summary = "控制 FeatureUnlockHook 是否安装；关闭后 unlockMiniApp 也失效",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "identity", moduleId = "feature_unlock",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "unlockMiniApp", title = "解除 SDK 的 TIM 降级分支",
            summary = "QUAUtil.isTimApp() 返回 false，不再走 TIM 的残缺分支；依赖 featureUnlock",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "identity", moduleId = "feature_unlock",
            dependsOn = listOf("featureUnlock"), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "antiRecall", title = "防撤回总开关",
            summary = "控制 AntiRecallHook 是否安装；关闭后下面三项防撤回子项不再生效",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "message", moduleId = "anti_recall",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "keepRecallContent", title = "保留原消息内容（回填）",
            summary = "按 elements 类型序列比较并回填被撤回消息；依赖 antiRecall",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "message", moduleId = "anti_recall",
            dependsOn = listOf("antiRecall"), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "blockLegacyRevoke", title = "经典层直接阻断撤回",
            summary = "在 QQMessageFacade 经典层撤回处理器前 setResult(null)；依赖 antiRecall",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "message", moduleId = "anti_recall",
            dependsOn = listOf("antiRecall"), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "recallTipRewrite", title = "灰条文案改为“对方尝试撤回此消息”",
            summary = "收窄到短的撤回类字符串资源；依赖 antiRecall",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "message", moduleId = "anti_recall",
            dependsOn = listOf("antiRecall"), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "unlockLeftSlip", title = "允许各种消息左滑回复",
            summary = "ArkHelperImpl.isSupportReply 返回 true",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "message", moduleId = "left_slip",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "flashPicAsImage", title = "以图片方式打开闪照",
            summary = "清除 MsgRecord.subMsgType 的 8192 闪照位，不再销毁式查看",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "message", moduleId = "flash_pic",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "disableBigEmoji", title = "关闭大号 Emoji",
            summary = "仅普通发送中原判定为 true 的单个大号 Emoji 改为按普通 Emoji 处理；不改变草稿、转发、合并转发/评论、调试面板及普通 Emoji/文本。默认关闭，需重启 TIM",
            risk = Risk.LOW, warning = false, defaultOn = false,
            categoryId = "message", moduleId = "disable_big_emoji",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "systemEmoji", title = "强制系统 Emoji",
            summary = "将 QQ 表情编码映射改为系统字形 fallback；影响经过文本处理器的聊天/输入预览展示，不改输入内容，默认关闭，需重启 TIM",
            risk = Risk.MEDIUM, warning = false, defaultOn = false,
            categoryId = "message", moduleId = "system_emoji",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "noSeqHint", title = "NoSeq 发送状态提示",
            summary = "仅对 sendStatus==3 的消息在气泡显示本地提示；不改消息数据、不发网络请求。默认关闭，需重启 TIM",
            risk = Risk.LOW, warning = false, defaultOn = false,
            categoryId = "message", moduleId = "no_seq_hint",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "exactUnreadCount", title = "显示精确未读数量",
            summary = "已核实的 QUIBadge 路径显示完整未读数（不显示 99+）；hideTabUnread 隐藏底栏仍优先；默认关闭，需重启 TIM",
            risk = Risk.MEDIUM, warning = false, defaultOn = false,
            categoryId = "ui_clean", moduleId = "exact_unread_count",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "accurateGagTime", title = "被禁言剩余时间精确到秒",
            summary = "TroopGagUtils.remainingTimeToStringCountDown 自定义输出",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "message", moduleId = "gag_time",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "chatInputHint", title = "输入框提示文字",
            summary = "TimAIOInputSimpleUIVBDelegate.B 后把 EditText hint 设为“输入消息…”",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "message", moduleId = "input_hint",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "disableLeftSwipeVibrate", title = "禁用左滑回复震动",
            summary = "AIOConfigImpl / AIOConfigNtImpl.canSwipeReplyVibrate → false",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "message", moduleId = "swipe_vibrate",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "fixWebViewUa", title = "WebView UA 去 TIM / MIT 标记",
            summary = "去掉 UA 里的 MIT/4.1.0、MIT/AND_4.1.0，年度报告与 H5 页面正常加载",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "card_link", moduleId = "webview_ua",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "arkClickBypass", title = "Ark 卡片点击白名单绕过",
            summary = "ark.d.a(appName, bizSrc) 恒为 true，让 TIM 已内置的 Ark 渲染器接手",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "card_link", moduleId = "ark_click",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "cardFallback", title = "Ark 未处理触摸时打开卡片外链",
            summary = "从 ArkMsgModel 的 meta / sourceUrl 提取 jumpUrl / qqdocurl / url 等 http(s) 链接交给系统浏览器",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "card_link", moduleId = "card_fallback",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "miniAppToLink", title = "小程序分享卡转为文本链接",
            summary = "接收侧：在 AIOMsgItem 构造前把非游戏小程序卡片转成「标题 + 链接」文本，elementType=1",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "card_link", moduleId = "miniapp",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "miniAppBrowser", title = "点击小程序卡片直接用外部浏览器打开",
            summary = "点击侧：取 meta 里的 http(s) 链接交给外部；游戏小程序与只有 mqqapi:// 的卡片保持原样",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "card_link", moduleId = "miniapp",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "noApplet", title = "小程序分享转链接（发送侧）",
            summary = "JumpActivity 收到分享跳转时把 mqqapi://share/to_fri 的 Base64 标题/描述/链接改写为 text/plain 文本分享",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "card_link", moduleId = "no_applet",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "timMineEntry", title = "TIM「我」页显示 BT7274 入口",
            summary = "在二维码图标旁注入 BT7274 胶囊入口，点击打开面板",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "ui_clean", moduleId = "tim_entry",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "profileSelectable", title = "资料卡文字可选中 / 复制",
            summary = "ProfileCellView 的 mTvProfileContent 设为可选中",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "ui_clean", moduleId = "profile_selectable",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "hideTabUnread", title = "隐藏底栏未读消息数",
            summary = "隐藏消息列表底栏的未读数字角标",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "ui_clean", moduleId = "hide_tab_unread",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "galleryTransparentBg", title = "聊天看图透明背景",
            summary = "RFWLayerAnimPart.updateBackgroundAlpha 参数置 0",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "ui_clean", moduleId = "gallery_bg",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "hideQZoneAd", title = "隐藏 QQ 空间 / 好友动态广告",
            summary = "QZoneAdFeedDataExtKt.isShowingRecommendAd 返回 true",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "ui_clean", moduleId = "qzone_ad",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "hideQZoneVipTip", title = "隐藏空间 VIP 提示（副作用）",
            summary = "隐藏空间头像下的 VIP 提示；副作用：右侧小眼睛动画会消失，默认关闭",
            risk = Risk.MEDIUM, warning = true, defaultOn = false,
            categoryId = "ui_clean", moduleId = "qzone_vip_tip",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "removeQbossAd", title = "移除消息列表顶栏横幅广告",
            summary = "VasADBannerManager + RenewalsBannerProcessor 双拦截",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "ui_clean", moduleId = "qboss_ad",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "hideQZoneBanner", title = "隐藏空间动态顶部横幅",
            summary = "QZoneGuidePublishMoodBanner.h 置空",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "ui_clean", moduleId = "qzone_banner",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "removeDotOne", title = "自动移除 apk 文件后的 .1",
            summary = "FileElement.getFileName 读到 .1 后缀时剥掉",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "ui_clean", moduleId = "dot_one",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "offRelationship", title = "精简陌生人资料卡关系标识",
            summary = "ProfileInStepComponent.onDataUpdate 后隐藏 RFWCardListView 及其容器",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "ui_clean", moduleId = "off_relationship",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "fullTroopJoinTime", title = "显示完整群成员入群时间",
            summary = "群成员资料卡入群时间从“xxxx年加入该群”补全为“yyyy年MM月dd日加入该群”",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "group", moduleId = "join_time",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "sortAtList", title = "@ 列表群主 / 管理员优先排序",
            summary = "群主排最前，其次管理员、机器人、普通成员",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "group", moduleId = "sort_at",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "unlockTroopTitles", title = "显示群成员等级 / 群头衔标识",
            summary = "放行 isAllowDisplayInAIO / isNewRealLevelGrayTroop / extDBInfo 过滤，补全空头衔并强制 AIOTroopMemberLevelBlock 绑定",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "group", moduleId = "troop_titles",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "autoSendOriginalPhoto", title = "聊天自动发送原图",
            summary = "半屏相册自动勾选原图，全屏相册 Config.z() 返回 true",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "send_share", moduleId = "original_photo",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "removeSelectedMediaLimit", title = "移除选择媒体 20 张限制",
            summary = "SelectedMediaViewModel.V() 恒为 true，可选更多图片/视频",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "send_share", moduleId = "media_limit",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "removeShareLimit", title = "去除转发 9 名联系人限制",
            summary = "绕过 ForwardRecentActivity.add2ForwardTargetList 的 9 人上限",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "send_share", moduleId = "share_limit",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "suppressUpdateDialog", title = "屏蔽 TIM 升级弹窗",
            summary = "跳过 ConfigHandler 的 void(UpgradeDetailWrapper) 升级弹窗处理；副作用：TIM 不再主动提示升级",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "system", moduleId = "anti_update",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "channelProxyBlock", title = "拦截 trpc.o3.* 环境检测上报（实验性）",
            summary = "只在 :MSF 进程拦截；上游警告新版启用可能导致账号异常下线或冻结，默认关闭",
            risk = Risk.HIGH, warning = true, defaultOn = false,
            categoryId = "system", moduleId = "channel_proxy",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "disableCrashReport", title = "禁用崩溃日志上报",
            summary = "拦截 QQCrashReportManager 崩溃上报入口，避免日志携带模块信息",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "system", moduleId = "crash_report",
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
        ToggleSpec(
            key = "debugLog", title = "输出调试日志",
            summary = "在 LSPosed 日志输出 [BT7274][D] 详细日志；当前需重启 TIM 生效（Config 在进程启动时读取）",
            risk = Risk.LOW, warning = false, defaultOn = true,
            categoryId = "system", moduleId = null,
            dependsOn = listOf(), applyMode = ApplyMode.TIM_RESTART
        ),
    )

    val toggleByKey: Map<String, ToggleSpec> = toggles.associateBy { it.key }
    val moduleById: Map<String, ModuleSpec> = modules.associateBy { it.id }
    val categoryById: Map<String, Category> = categories.associateBy { it.id }
    /** 父项 key -> 依赖它的子 Toggle（用于关闭父项时的确认与置灰）。 */
    val childrenByParent: Map<String, List<ToggleSpec>> = toggles.filter { it.dependsOn.isNotEmpty() }.groupBy { it.dependsOn.first() }

    fun modulesForCategory(categoryId: String): List<ModuleSpec> =
        if (categoryId == "all") modules else modules.filter { it.categoryId == categoryId }

    fun toggle(key: String): ToggleSpec? = toggleByKey[key]
    fun module(id: String): ModuleSpec? = moduleById[id]
    fun isEnabled(prefs: SharedPreferences, key: String): Boolean {
        val t = toggleByKey[key] ?: return false
        return prefs.getBoolean(key, t.defaultOn)
    }

    /** 实际生效：自身开启且所有 dependsOn 父项也开启。 */
    fun isEffectivelyEnabled(prefs: SharedPreferences, key: String): Boolean {
        val t = toggleByKey[key] ?: return false
        if (!isEnabled(prefs, key)) return false
        return t.dependsOn.all { isEnabled(prefs, it) }
    }

    fun blockingParent(prefs: SharedPreferences, key: String): ToggleSpec? {
        val t = toggleByKey[key] ?: return null
        val parent = t.dependsOn.firstOrNull() ?: return null
        return if (isEnabled(prefs, parent)) null else toggleByKey[parent]
    }

    fun enabledPreferenceCount(prefs: SharedPreferences): Int =
        toggles.count { prefs.getBoolean(it.key, it.defaultOn) }

    fun effectiveEnabledCount(prefs: SharedPreferences): Int =
        toggles.count { isEffectivelyEnabled(prefs, it.key) }

    fun hasLinkRules(prefs: SharedPreferences): Boolean =
        listOf("linkPkgBili", "linkPkgXhs", "linkOpenRules").any { !prefs.getString(it, "").isNullOrBlank() }

    fun moduleState(prefs: SharedPreferences, module: ModuleSpec): ModuleState {
        if (module.ruleDriven) return if (hasLinkRules(prefs)) ModuleState.CONFIGURED else ModuleState.UNCONFIGURED
        val keys = module.toggleKeys
        if (keys.isEmpty()) return ModuleState.DISABLED
        val on = keys.count { isEffectivelyEnabled(prefs, it) }
        return when {
            on == 0 -> ModuleState.DISABLED
            on == keys.size -> ModuleState.ENABLED
            else -> ModuleState.PARTIAL
        }
    }

    /** 搜索：模块标题、摘要、Hook 类、模块 id、子开关 key/标题/摘要。 */
    fun searchModules(query: String, categoryId: String): List<ModuleSpec> {
        val q = query.trim().lowercase()
        val base = modulesForCategory(categoryId) + if (categoryId == "all" || categoryId == "system") listOf(standaloneEntry) else emptyList()
        if (q.isEmpty()) return base
        return base.filter { m ->
            m.title.lowercase().contains(q) || m.summary.lowercase().contains(q) ||
                m.hookClass.lowercase().contains(q) || m.id.lowercase().contains(q) ||
                m.toggleKeys.any { k ->
                    val t = toggleByKey[k]
                    k.lowercase().contains(q) || (t != null && (t.title.lowercase().contains(q) || t.summary.lowercase().contains(q)))
                }
        }
    }

    fun modulesWithRisk(): List<ModuleSpec> = modules.filter { m -> m.toggleKeys.any { toggleByKey[it]?.warning == true } }

    /** debugLog 不绑定 Hook，但属于 44 个配置项；功能中心作为独立配置卡片展示，不计入 36 个 Hook 模块。 */
    val standaloneEntry: ModuleSpec = ModuleSpec(
        id = "debug_log", hookClass = "", title = "调试日志",
        summary = "在 LSPosed 日志输出 [BT7274][D] 详细日志；Config 在 TIM 启动时读取，需重启生效",
        categoryId = "system", icon = "ic_science", toggleKeys = listOf("debugLog"),
        scopes = "模块日志（不属于 Hook）",
        mechanism = "L.dbg() 仅在 Config.debugLog=true 时输出 [BT7274][D] 详细日志；仅影响日志输出，不影响任何 Hook 的安装。",
        logTag = "—", applyMode = ApplyMode.TIM_RESTART, ruleDriven = false
    )
}
