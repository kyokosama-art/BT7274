package com.bt7274

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam
import com.bt7274.hooks.AntiRecallHook
import com.bt7274.hooks.AntiUpdateHook
import com.bt7274.hooks.ArkClickHook
import com.bt7274.hooks.AutoSendOriginalPhotoHook
import com.bt7274.hooks.CardFallbackHook
import com.bt7274.hooks.ChannelProxyHook
import com.bt7274.hooks.ChatInputHintHook
import com.bt7274.hooks.DisableCrashReportHook
import com.bt7274.hooks.DisableBigEmojiHook
import com.bt7274.hooks.DisableLeftSwipeVibrateHook
import com.bt7274.hooks.ExactUnreadCountHook
import com.bt7274.hooks.FeatureUnlockHook
import com.bt7274.hooks.GalleryBgHook
import com.bt7274.hooks.HideFrameTabUnreadHook
import com.bt7274.hooks.FlashPicHook
import com.bt7274.hooks.FullTroopJoinTimeHook
import com.bt7274.hooks.HideQZoneBannerHook
import com.bt7274.hooks.IdentityHook
import com.bt7274.hooks.LinkJumpHook
import com.bt7274.hooks.MiniAppHook
import com.bt7274.hooks.NoAppletHook
import com.bt7274.hooks.NoSeqHintHook
import com.bt7274.hooks.OffRelationshipHook
import com.bt7274.hooks.QZoneAdHook
import com.bt7274.hooks.QZoneVipTipHook
import com.bt7274.hooks.RemoveDotOneHook
import com.bt7274.hooks.RemoveQbossAdHook
import com.bt7274.hooks.RemoveSelectedMediaHook
import com.bt7274.hooks.RemoveShareLimitHook
import com.bt7274.hooks.ShowAccurateGaggedTimeHook
import com.bt7274.hooks.SortAtListHook
import com.bt7274.hooks.SystemEmojiHook
import com.bt7274.hooks.TimEntryHook
import com.bt7274.hooks.TimProfileSelectableHook
import com.bt7274.hooks.TroopTitleUnlockHook
import com.bt7274.hooks.UnlockLeftSlipHook
import com.bt7274.hooks.YearReportHook

/**
 * BT7274 — Better TIM
 * LSPosed 模块入口。六个子模块彼此独立，任一失败只记日志、不影响宿主与其余模块。
 *
 * 注意：这里只实现 IXposedHookLoadPackage，不实现 IXposedHookZygoteInit。
 * v1.1 曾在 initZygote 里访问 StartupParam.getModulePath()——真实 Xposed API 的 StartupParam
 * 只有公开字段 modulePath、没有 getter，入口直接 NoSuchMethodError，整个模块等于没装。
 * 行为配置全部走 XSharedPreferences 默认值，不需要 modulePath。
 */
class HookEntry : IXposedHookLoadPackage {

    @Volatile private var modulesInstalled = false

    override fun handleLoadPackage(lpparam: LoadPackageParam) {
        if (lpparam.packageName != Config.TARGET_PKG) return

        val proc = lpparam.processName ?: lpparam.packageName
        val cl = lpparam.classLoader

        Config.init(null)
        Telemetry.setProc(proc)
        Telemetry.info("boot", "BT7274 v${Telemetry.MODULE_VERSION} 加载入口 · proc=$proc")
        // 遥测兜底：Application.onCreate 后拿到 Context 再上报心跳并 flush 队列（hook 安装期间先入内存队列）
        L.safe("telemetry-attach") {
            XposedHelpers.findAndHookMethod(
                Application::class.java, "onCreate", object : XC_MethodHook() {
                    override fun afterHookedMethod(p: MethodHookParam) {
                        val app = p.thisObject as? Application ?: return
                        runCatching { Telemetry.attach(app, proc) }
                    }
                })
        }
        // 配置依赖真实 TIM Context：Android 17 / LSPosed 新管理器下 XSharedPreferences 读不到
        // apexdata 中的 App 私有偏好，必须先在 attachBaseContext 用已认证只读 Provider 同步，
        // 再按真实配置安装 Hook；否则会按默认值漏装用户开启的模块。
        L.safe("config-bootstrap") {
            XposedHelpers.findAndHookMethod(
                ContextWrapper::class.java, "attachBaseContext", Context::class.java,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(p: MethodHookParam) {
                        if (p.thisObject !is Application) return
                        if (modulesInstalled) return
                        val base = p.args?.firstOrNull() as? Context ?: return
                        ConfigRuntime.appContext = base.applicationContext ?: base
                        val providerSynced = runCatching { Config.syncConfigFromProvider(base) }.getOrDefault(false)
                        L.safe("config-link") { Config.syncLinkConfig(base) }
                        Telemetry.reportApplied(Config.snapshot())
                        Telemetry.info("boot", "BT7274 v${Telemetry.MODULE_VERSION} 启动配置 · proc=$proc · providerConfig=$providerSynced")
                        L.log("BT7274 v${Telemetry.MODULE_VERSION} load proc=$proc providerConfig=$providerSynced " +
                                "id=${Config.identity} feat=${Config.featureUnlock} " +
                                "card=${Config.cardFallback} recall=${Config.antiRecall} " +
                                "ark=${Config.arkClickBypass} ua=${Config.fixWebViewUa}")
                        modulesInstalled = true
                        installModules(proc, cl)
                    }
                })
        }
    }

    /** 在 Application.attachBaseContext 之后、onCreate 之前按已同步的 Config 安装模块。 */
    private fun installModules(proc: String, cl: ClassLoader) {

        // 主进程：全部模块
        // :MSF（网络/长连）与 :qzone / :mini*（容器进程）：仅身份与开关类 Hook
        // :tool 等 WebView 渲染进程：UA 清理必须覆盖到（见下）
        val isMain = proc == Config.TARGET_PKG
        val isNet = proc.endsWith(":MSF") || proc.endsWith(":peak") || proc.endsWith(":openSdk")
        val isQzone = proc.endsWith(":qzone") || proc.endsWith(":qzonevideo")
        val isMini = proc.contains(":mini") || proc.contains(":miniapp") ||
                proc.contains(":minibox") || proc.endsWith(":tool") || proc.endsWith(":plugins")

        // ⑥ 年度报告 / H5：UA 去 TIM/MIT 标记。与归档实现一致，所有进程都尝试挂载；
        //    类不在该进程的 dex 里时 YearReportHook 内部 safe() 会静默记 MISS。
        if (Config.fixWebViewUa) {
            Telemetry.runHook("webview_ua", "mod:ua", proc) { YearReportHook.install(cl, proc) }
        }

        if (Config.identity && (isMain || isNet || isQzone || isMini)) {
            Telemetry.runHook("identity", "mod:identity", proc) { IdentityHook.install(cl) }
        }
        if (Config.featureUnlock && (isMain || isMini)) {
            Telemetry.runHook("feature_unlock", "mod:feature", proc) { FeatureUnlockHook.install(cl) }
        }

        // ⑤ Ark 卡片点击白名单绕过：与归档实现一致，所有进程都尝试挂载（主进程肯定有该类）
        if (Config.arkClickBypass) {
            Telemetry.runHook("ark_click", "mod:ark", proc) { ArkClickHook.install(cl, proc) }
        }

        if (Config.cardFallback && (isMain || isQzone)) {
            Telemetry.runHook("card_fallback", "mod:card", proc) { CardFallbackHook.install(cl) }
        }
        if (isMain) {
            // ⑦⑧⑨ 移植自 QAuxiliary 的 TIM 专用增强（UI 相关，只在主进程挂）
            if (Config.timMineEntry) Telemetry.runHook("tim_entry", "mod:entry", proc) { TimEntryHook.install(cl) }
            if (Config.profileSelectable) Telemetry.runHook("profile_selectable", "mod:profile", proc) { TimProfileSelectableHook.install(cl) }
            if (Config.suppressUpdateDialog) Telemetry.runHook("anti_update", "mod:antiupdate", proc) { AntiUpdateHook.install(cl) }
        }

        // ⑩–⑰ 更多 QAuxiliary 移植（v1.6）
        if (isMain) {
            if (Config.unlockLeftSlip) Telemetry.runHook("left_slip", "mod:leftslip", proc) { UnlockLeftSlipHook.install(cl) }
            if (Config.accurateGagTime) Telemetry.runHook("gag_time", "mod:gagtime", proc) { ShowAccurateGaggedTimeHook.install(cl) }
            if (Config.chatInputHint) Telemetry.runHook("input_hint", "mod:inputhint", proc) { ChatInputHintHook.install(cl) }
            if (Config.hideTabUnread) {
                Telemetry.runHook("hide_tab_unread", "mod:tabunread", proc) { HideFrameTabUnreadHook.install(cl) }
            } else {
                // 动态条件钩子预装但不注入遥测，避免关闭状态下把模块误报为 INSTALLED；
                // 用户在运行中重新打开时只需刷新配置即可生效，无需重启 TIM。
                L.safe("mod:tabunread-preinstall") { HideFrameTabUnreadHook.install(cl) }
            }
            if (Config.flashPicAsImage) Telemetry.runHook("flash_pic", "mod:flashpic", proc) { FlashPicHook.install(cl) }
            // 与其余 AIO 发送模块同处 isMain 块：仅在 TIM 主进程安装；类/方法缺失由 Telemetry.runHook 记录 ERROR。
            if (Config.disableBigEmoji) {
                Telemetry.runHook("disable_big_emoji", "mod:bigemoji", proc) { DisableBigEmojiHook.install(cl) }
            }
            if (Config.systemEmoji) {
                Telemetry.runHook("system_emoji", "mod:sysemoji", proc) { SystemEmojiHook.install(cl) }
            }
            if (Config.noSeqHint) {
                Telemetry.runHook("no_seq_hint", "mod:noseq", proc) { NoSeqHintHook.install(cl) }
            }
            if (Config.exactUnreadCount) {
                Telemetry.runHook("exact_unread_count", "mod:unreadcount", proc) { ExactUnreadCountHook.install(cl) }
            }
            if (Config.miniAppToLink || Config.miniAppBrowser) Telemetry.runHook("miniapp", "mod:miniapp", proc) { MiniAppHook.install(cl) }
            if (Config.noApplet) Telemetry.runHook("no_applet", "mod:noapplet", proc) { NoAppletHook.install() }
            if (Config.removeSelectedMediaLimit) Telemetry.runHook("media_limit", "mod:medialimit", proc) { RemoveSelectedMediaHook.install(cl) }
            if (Config.removeShareLimit) Telemetry.runHook("share_limit", "mod:sharelimit", proc) { RemoveShareLimitHook.install(cl) }
            if (Config.removeQbossAd) Telemetry.runHook("qboss_ad", "mod:qboss", proc) { RemoveQbossAdHook.install(cl) }
            if (Config.disableLeftSwipeVibrate) Telemetry.runHook("swipe_vibrate", "mod:swipevibrate", proc) { DisableLeftSwipeVibrateHook.install(cl) }
            if (Config.removeDotOne) Telemetry.runHook("dot_one", "mod:dotone", proc) { RemoveDotOneHook.install(cl) }
            if (Config.offRelationship) Telemetry.runHook("off_relationship", "mod:offrelation", proc) { OffRelationshipHook.install(cl) }
            if (Config.fullTroopJoinTime) Telemetry.runHook("join_time", "mod:troopjointime", proc) { FullTroopJoinTimeHook.install(cl) }
            if (Config.sortAtList) Telemetry.runHook("sort_at", "mod:sortat", proc) { SortAtListHook.install(cl) }
            if (Config.unlockTroopTitles) Telemetry.runHook("troop_titles", "mod:trooprank", proc) { TroopTitleUnlockHook.install(cl) }
            Telemetry.runHook("link_jump", "mod:linkjump", proc) { LinkJumpHook.install(cl) }
        }
        if (isMain || isQzone) {
            if (Config.hideQZoneAd) Telemetry.runHook("qzone_ad", "mod:qzonead", proc) { QZoneAdHook.install(cl) }
            if (Config.hideQZoneVipTip) Telemetry.runHook("qzone_vip_tip", "mod:qzviptip", proc) { QZoneVipTipHook.install(cl) }
            if (Config.hideQZoneBanner) Telemetry.runHook("qzone_banner", "mod:qzonebanner", proc) { HideQZoneBannerHook.install(cl) }
        }
        if (isMain || proc.endsWith(":peak")) {
            if (Config.autoSendOriginalPhoto) Telemetry.runHook("original_photo", "mod:origphoto", proc) { AutoSendOriginalPhotoHook.install(cl) }
            if (Config.galleryTransparentBg) Telemetry.runHook("gallery_bg", "mod:gallerybg", proc) { GalleryBgHook.install(cl) }
        }
        // ⑭ 环境检测包拦截：只在 MSF 进程；默认关闭
        if (proc.endsWith(":MSF") && Config.channelProxyBlock) {
            Telemetry.runHook("channel_proxy", "mod:channelproxy", proc) { ChannelProxyHook.install(cl) }
        }
        // 崩溃上报可能在任意进程触发，按 QAux 的 PROC_ANY 在所有进程都尝试安装
        if (Config.disableCrashReport) {
            Telemetry.runHook("crash_report", "mod:crashreport", proc) { DisableCrashReportHook.install(cl) }
        }
        if (Config.antiRecall && (isMain || isNet)) {
            // Application 早于 NT 初始化，确保防撤回钩子在 MsgRecord 首次被读之前生效
            Telemetry.runHook("anti_recall", "mod:recall-boot", proc) {
                XposedHelpers.findAndHookMethod(
                    Application::class.java, "onCreate", object : XC_MethodHook() {
                        override fun afterHookedMethod(p: MethodHookParam) {
                            L.safe("mod:recall") { AntiRecallHook.install(cl) }
                        }
                    })
            }
            Telemetry.runHook("anti_recall", "mod:recall-direct", proc) { AntiRecallHook.install(cl) }
        }
    }

}
