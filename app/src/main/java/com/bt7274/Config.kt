package com.bt7274

import android.content.Context
import android.content.SharedPreferences
import de.robv.android.xposed.XSharedPreferences

/**
 * BT7274（Better TIM）— 各子模块彼此独立，任一模块失败不影响其余模块。
 * 运行时读取 LSPosed 共享偏好；读取失败一律回落到下方安全默认值。
 */
object Config {
    const val TARGET_PKG = "com.tencent.tim"

    private const val PREFS = "bt7274"

    // ---- 模块总开关 ----
    @Volatile var identity = true          // ① QUA/身份局部伪装
    @Volatile var featureUnlock = true     // ② 本地灰度开关解锁
    @Volatile var cardFallback = true      // ③ 卡片外链系统浏览器兜底
    @Volatile var antiRecall = true        // ④ 消息防撤回
    @Volatile var arkClickBypass = true    // ⑤ Ark 卡片点击白名单绕过（归档任务已验证）
    @Volatile var fixWebViewUa = true      // ⑥ WebView UA 去 TIM/MIT 标记 → 年度报告/H5 解禁（归档任务已验证）

    // ---- ① 伪装范围（分级，默认只动 QUA 版本串）----
    @Volatile var spoofQua = true          // 只改版本段/build/渠道，风险最低
    @Volatile var spoofAppId = false       // 改 AppID：涉及票据，默认关闭
    @Volatile var spoofOnlyOutsideAuth = true // 真时，登录/鉴权栈不动 AppID

    // ---- ② 细项 ----
    @Volatile var unlockMiniApp = true

    // ---- ④ ----
    @Volatile var keepRecallContent = true
    @Volatile var recallTipRewrite = true
    @Volatile var blockLegacyRevoke = true   // QAuxiliary 方案：直接阻断经典层撤回处理器
    @Volatile var debugLog = true

    // ---- ⑥ TIM 内部增强（移植自 QAuxiliary 的 TIM 专用 Hook）----
    @Volatile var timMineEntry = true          // TIM「我」页注入 BT7274 入口（TimMineAddPdFunc）
    @Volatile var profileSelectable = true     // 资料卡文字可选中（TimProfileSelectable）
    @Volatile var suppressUpdateDialog = true  // 屏蔽升级弹窗（AntiUpdate 子集）

    // ---- ⑦ 更多 QAuxiliary 移植（v1.6）----
    @Volatile var unlockLeftSlip = true          // 允许各种消息左滑回复（UnlockLeftSlipLimit）
    @Volatile var hideQZoneAd = true             // 隐藏空间推荐广告（HideQZoneAD）
    @Volatile var autoSendOriginalPhoto = true   // 聊天自动发送原图（AutoSendOriginalPhoto）
    @Volatile var hideQZoneVipTip = false        // 隐藏空间 VIP 提示（副作用：小眼睛动画消失）
    @Volatile var channelProxyBlock = false      // 拦截 trpc.o3.* 环境检测上报（实验性，默认关）
    @Volatile var accurateGagTime = true         // 被禁言剩余时间精确到秒（ShowAccurateGaggedTime）
    @Volatile var galleryTransparentBg = true    // 聊天看图透明背景（GalleryBgHook）
    @Volatile var chatInputHint = true           // 输入框提示文字（ChatInputHint）
    @Volatile var hideTabUnread = true           // 隐藏底栏未读消息数（HideFrameTabUnreadMsgCount）
    @Volatile var flashPicAsImage = true         // 以图片方式打开闪照（FlashPicHook）
    @Volatile var disableBigEmoji = false        // 关闭大号 Emoji（DisableBigEmojiHook，默认关闭）
    @Volatile var noSeqHint = false              // NoSeq 发送状态提示（NoSeqHintHook，默认关闭）
    @Volatile var exactUnreadCount = false       // 精确未读数量（ExactUnreadCountHook，默认关闭）
    @Volatile var systemEmoji = false            // 强制系统 Emoji（SystemEmojiHook，默认关闭）

    // ---- ⑧ 小程序增强（v2.0）----
    @Volatile var miniAppToLink = true           // 接收侧：小程序卡片转文本链接（游戏小程序除外）
    @Volatile var miniAppBrowser = true          // 点击侧：小程序卡片直接用系统浏览器打开（游戏小程序除外）

    // ---- ⑨ 更多 QAuxiliary 移植（v2.1）----
    @Volatile var noApplet = true                // 发送侧：分享跳转转文本链接（NoApplet）
    @Volatile var removeSelectedMediaLimit = true // 移除选图 20 张限制（RemoveSelectedMedia）
    @Volatile var removeShareLimit = true        // 去除转发 9 人限制（RemoveShareLimit）
    @Volatile var disableCrashReport = true      // 禁用崩溃日志上报（DisableQQCrashReportManager）
    @Volatile var removeQbossAd = true           // 移除消息列表顶栏横幅广告（RemoveQbossAD）
    @Volatile var disableLeftSwipeVibrate = true // 禁用左滑回复震动（DisableLeftSwipeReplyVibrate）
    @Volatile var hideQZoneBanner = true         // 隐藏空间动态顶部横幅（HideQZoneGuidePublishMoodBanner）
    @Volatile var removeDotOne = true            // 自动移除 apk 文件后的 .1（RemoveDotOne）
    @Volatile var offRelationship = true         // 精简陌生人资料卡关系标识（OffRelationshipIdentification）

    // ---- ⑩ 群组增强（v2.2）----
    @Volatile var fullTroopJoinTime = true        // 显示完整群成员入群时间（精确到日）
    @Volatile var sortAtList = true               // @ 列表群主/管理员优先排序

    // ---- ⑪ 群头衔与成员等级（v2.3，QQ × TIM 差异对照）----
    @Volatile var unlockTroopTitles = true        // 放行群成员等级/群头衔的灰度过滤（TroopMemberLevel 灰度恒 true）

    // ---- ⑫ 链接跳转 APP（v3.4）----
    @Volatile var linkPkgBili = ""                // 第三方哔哩哔哩包名（bilibili.com / b23.tv 等）
    @Volatile var linkPkgXhs = ""                 // 小红书国际版包名（xiaohongshu.com / xhslink.com 等）
    @Volatile var linkOpenRules = ""              // 额外规则，每行一个：domain=package


    /** Stage 6：TIM 进程启动加载后的 44 项布尔开关快照，供面板判断“待重启生效”。 */
    fun snapshot(): Map<String, Boolean> = linkedMapOf(
        "identity" to identity,
        "featureUnlock" to featureUnlock,
        "cardFallback" to cardFallback,
        "antiRecall" to antiRecall,
        "arkClickBypass" to arkClickBypass,
        "fixWebViewUa" to fixWebViewUa,
        "spoofQua" to spoofQua,
        "spoofAppId" to spoofAppId,
        "spoofOnlyOutsideAuth" to spoofOnlyOutsideAuth,
        "unlockMiniApp" to unlockMiniApp,
        "keepRecallContent" to keepRecallContent,
        "recallTipRewrite" to recallTipRewrite,
        "blockLegacyRevoke" to blockLegacyRevoke,
        "debugLog" to debugLog,
        "timMineEntry" to timMineEntry,
        "profileSelectable" to profileSelectable,
        "suppressUpdateDialog" to suppressUpdateDialog,
        "unlockLeftSlip" to unlockLeftSlip,
        "hideQZoneAd" to hideQZoneAd,
        "autoSendOriginalPhoto" to autoSendOriginalPhoto,
        "hideQZoneVipTip" to hideQZoneVipTip,
        "channelProxyBlock" to channelProxyBlock,
        "accurateGagTime" to accurateGagTime,
        "galleryTransparentBg" to galleryTransparentBg,
        "chatInputHint" to chatInputHint,
        "hideTabUnread" to hideTabUnread,
        "flashPicAsImage" to flashPicAsImage,
        "disableBigEmoji" to disableBigEmoji,
        "noSeqHint" to noSeqHint,
        "exactUnreadCount" to exactUnreadCount,
        "systemEmoji" to systemEmoji,
        "miniAppToLink" to miniAppToLink,
        "miniAppBrowser" to miniAppBrowser,
        "noApplet" to noApplet,
        "removeSelectedMediaLimit" to removeSelectedMediaLimit,
        "removeShareLimit" to removeShareLimit,
        "disableCrashReport" to disableCrashReport,
        "removeQbossAd" to removeQbossAd,
        "disableLeftSwipeVibrate" to disableLeftSwipeVibrate,
        "hideQZoneBanner" to hideQZoneBanner,
        "removeDotOne" to removeDotOne,
        "offRelationship" to offRelationship,
        "fullTroopJoinTime" to fullTroopJoinTime,
        "sortAtList" to sortAtList,
        "unlockTroopTitles" to unlockTroopTitles,
    )

    private var prefs: XSharedPreferences? = null

    fun init(modulePath: String?) {
        try {
            val p = XSharedPreferences("com.bt7274", PREFS)
            try { p.makeWorldReadable() } catch (_: Throwable) {}
            prefs = p
            identity = p.getBoolean("identity", identity)
            featureUnlock = p.getBoolean("featureUnlock", featureUnlock)
            cardFallback = p.getBoolean("cardFallback", cardFallback)
            antiRecall = p.getBoolean("antiRecall", antiRecall)
            arkClickBypass = p.getBoolean("arkClickBypass", arkClickBypass)
            fixWebViewUa = p.getBoolean("fixWebViewUa", fixWebViewUa)
            spoofQua = p.getBoolean("spoofQua", spoofQua)
            spoofAppId = p.getBoolean("spoofAppId", spoofAppId)
            spoofOnlyOutsideAuth = p.getBoolean("spoofOnlyOutsideAuth", spoofOnlyOutsideAuth)
            unlockMiniApp = p.getBoolean("unlockMiniApp", unlockMiniApp)
            keepRecallContent = p.getBoolean("keepRecallContent", keepRecallContent)
            recallTipRewrite = p.getBoolean("recallTipRewrite", recallTipRewrite)
            blockLegacyRevoke = p.getBoolean("blockLegacyRevoke", blockLegacyRevoke)
            debugLog = p.getBoolean("debugLog", debugLog)
            timMineEntry = p.getBoolean("timMineEntry", timMineEntry)
            profileSelectable = p.getBoolean("profileSelectable", profileSelectable)
            suppressUpdateDialog = p.getBoolean("suppressUpdateDialog", suppressUpdateDialog)
            unlockLeftSlip = p.getBoolean("unlockLeftSlip", unlockLeftSlip)
            hideQZoneAd = p.getBoolean("hideQZoneAd", hideQZoneAd)
            autoSendOriginalPhoto = p.getBoolean("autoSendOriginalPhoto", autoSendOriginalPhoto)
            hideQZoneVipTip = p.getBoolean("hideQZoneVipTip", hideQZoneVipTip)
            channelProxyBlock = p.getBoolean("channelProxyBlock", channelProxyBlock)
            accurateGagTime = p.getBoolean("accurateGagTime", accurateGagTime)
            galleryTransparentBg = p.getBoolean("galleryTransparentBg", galleryTransparentBg)
            chatInputHint = p.getBoolean("chatInputHint", chatInputHint)
            hideTabUnread = p.getBoolean("hideTabUnread", hideTabUnread)
            flashPicAsImage = p.getBoolean("flashPicAsImage", flashPicAsImage)
            disableBigEmoji = p.getBoolean("disableBigEmoji", disableBigEmoji)
            noSeqHint = p.getBoolean("noSeqHint", noSeqHint)
            exactUnreadCount = p.getBoolean("exactUnreadCount", exactUnreadCount)
            systemEmoji = p.getBoolean("systemEmoji", systemEmoji)
            miniAppToLink = p.getBoolean("miniAppToLink", miniAppToLink)
            miniAppBrowser = p.getBoolean("miniAppBrowser", miniAppBrowser)
            noApplet = p.getBoolean("noApplet", noApplet)
            removeSelectedMediaLimit = p.getBoolean("removeSelectedMediaLimit", removeSelectedMediaLimit)
            removeShareLimit = p.getBoolean("removeShareLimit", removeShareLimit)
            disableCrashReport = p.getBoolean("disableCrashReport", disableCrashReport)
            removeQbossAd = p.getBoolean("removeQbossAd", removeQbossAd)
            disableLeftSwipeVibrate = p.getBoolean("disableLeftSwipeVibrate", disableLeftSwipeVibrate)
            hideQZoneBanner = p.getBoolean("hideQZoneBanner", hideQZoneBanner)
            removeDotOne = p.getBoolean("removeDotOne", removeDotOne)
            offRelationship = p.getBoolean("offRelationship", offRelationship)
            fullTroopJoinTime = p.getBoolean("fullTroopJoinTime", fullTroopJoinTime)
            sortAtList = p.getBoolean("sortAtList", sortAtList)
            unlockTroopTitles = p.getBoolean("unlockTroopTitles", unlockTroopTitles)
            linkPkgBili = p.getString("linkPkgBili", linkPkgBili) ?: ""
            linkPkgXhs = p.getString("linkPkgXhs", linkPkgXhs) ?: ""
            linkOpenRules = p.getString("linkOpenRules", linkOpenRules) ?: ""
        } catch (t: Throwable) {
            L.log("Config.init fallback: $t")
        }
    }

    fun reload() = init(null)

    /**
     * 从模块 App 的只读 ConfigProvider 同步链接跳转配置。
     * 用于 TIM 进程读不到模块私有偏好文件（Android 17 / LSPosed prefs 0660）的场景；
     * 失败时保留当前值（通常是启动时 XSharedPreferences 读到的值或空默认值）。
     */
    fun syncLinkConfig(ctx: Context?) {
        if (ctx == null) return
        try {
            val uri = android.net.Uri.parse("content://com.bt7274.config")
            val b = ctx.contentResolver.call(uri, "link", null, null) ?: return
            linkPkgBili = b.getString("linkPkgBili", "") ?: ""
            linkPkgXhs = b.getString("linkPkgXhs", "") ?: ""
            linkOpenRules = b.getString("linkOpenRules", "") ?: ""
        } catch (t: Throwable) {
            L.dbg("Config.syncLinkConfig failed: $t")
        }
    }

    /**
     * 从已认证的 ConfigProvider 读取完整布尔开关快照。
     *
     * Android 17 + LSPosed 新管理器会把模块 App 的 SharedPreferences 重定向到
     * apexdata，TIM 进程里的 XSharedPreferences 仍读旧路径，只能拿到代码默认值。
     * 该 fallback 在 Hook 安装前调用；只有完整、类型正确且带版本标记的快照才一次性应用，
     * 任何异常/缺项都保留原值并返回 false。
     */
    fun syncConfigFromProvider(ctx: Context?): Boolean {
        if (ctx == null) return false
        return try {
            val uri = android.net.Uri.parse("content://com.bt7274.config")
            val b = ctx.contentResolver.call(uri, "config", null, null) ?: return false
            if (!b.getBoolean("_config_snapshot_v1", false)) return false
            val keys = snapshot().keys
            val values = LinkedHashMap<String, Boolean>(keys.size)
            for (key in keys) {
                if (!b.containsKey(key)) return false
                val value = b.get(key)
                if (value !is Boolean) return false
                values[key] = value
            }
            applyToggles(values)
            true
        } catch (t: Throwable) {
            L.dbg("Config.syncConfigFromProvider failed: $t")
            false
        }
    }

    /**
     * 只刷新「隐藏底栏未读数」一个开关，供已安装的动态 Hook 在运行中响应用户修改。
     * 读取仍走已认证 Provider 的完整快照校验，但不改动其它静态 Hook 的配置，
     * 避免热更新造成“配置已变但对应 Hook 未安装”的半生效状态。
     */
    fun syncHideTabUnreadFromProvider(ctx: Context?): Boolean {
        if (ctx == null) return false
        return try {
            val uri = android.net.Uri.parse("content://com.bt7274.config")
            val b = ctx.contentResolver.call(uri, "config", null, null) ?: return false
            if (!b.getBoolean("_config_snapshot_v1", false)) return false
            val value = b.get("hideTabUnread") as? Boolean ?: return false
            hideTabUnread = value
            true
        } catch (t: Throwable) {
            L.dbg("Config.syncHideTabUnreadFromProvider failed: $t")
            false
        }
    }

    private fun applyToggles(values: Map<String, Boolean>) {
        for ((key, value) in values) {
            when (key) {
                "identity" -> identity = value
                "featureUnlock" -> featureUnlock = value
                "cardFallback" -> cardFallback = value
                "antiRecall" -> antiRecall = value
                "arkClickBypass" -> arkClickBypass = value
                "fixWebViewUa" -> fixWebViewUa = value
                "spoofQua" -> spoofQua = value
                "spoofAppId" -> spoofAppId = value
                "spoofOnlyOutsideAuth" -> spoofOnlyOutsideAuth = value
                "unlockMiniApp" -> unlockMiniApp = value
                "keepRecallContent" -> keepRecallContent = value
                "recallTipRewrite" -> recallTipRewrite = value
                "blockLegacyRevoke" -> blockLegacyRevoke = value
                "debugLog" -> debugLog = value
                "timMineEntry" -> timMineEntry = value
                "profileSelectable" -> profileSelectable = value
                "suppressUpdateDialog" -> suppressUpdateDialog = value
                "unlockLeftSlip" -> unlockLeftSlip = value
                "hideQZoneAd" -> hideQZoneAd = value
                "autoSendOriginalPhoto" -> autoSendOriginalPhoto = value
                "hideQZoneVipTip" -> hideQZoneVipTip = value
                "channelProxyBlock" -> channelProxyBlock = value
                "accurateGagTime" -> accurateGagTime = value
                "galleryTransparentBg" -> galleryTransparentBg = value
                "chatInputHint" -> chatInputHint = value
                "hideTabUnread" -> hideTabUnread = value
                "flashPicAsImage" -> flashPicAsImage = value
                "disableBigEmoji" -> disableBigEmoji = value
                "noSeqHint" -> noSeqHint = value
                "exactUnreadCount" -> exactUnreadCount = value
                "systemEmoji" -> systemEmoji = value
                "miniAppToLink" -> miniAppToLink = value
                "miniAppBrowser" -> miniAppBrowser = value
                "noApplet" -> noApplet = value
                "removeSelectedMediaLimit" -> removeSelectedMediaLimit = value
                "removeShareLimit" -> removeShareLimit = value
                "disableCrashReport" -> disableCrashReport = value
                "removeQbossAd" -> removeQbossAd = value
                "disableLeftSwipeVibrate" -> disableLeftSwipeVibrate = value
                "hideQZoneBanner" -> hideQZoneBanner = value
                "removeDotOne" -> removeDotOne = value
                "offRelationship" -> offRelationship = value
                "fullTroopJoinTime" -> fullTroopJoinTime = value
                "sortAtList" -> sortAtList = value
                "unlockTroopTitles" -> unlockTroopTitles = value
            }
        }
    }

    /** 供模块 UI 写入（同一 prefs 文件）；可读性由 UI 侧调用 makeWorldReadable 处理 */
    fun edit(ctx: Context): SharedPreferences = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    const val PREFS_NAME = PREFS
}
