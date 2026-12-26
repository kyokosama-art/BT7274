package com.bt7274

import android.app.Application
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
import com.bt7274.hooks.DisableLeftSwipeVibrateHook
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
import com.bt7274.hooks.OffRelationshipHook
import com.bt7274.hooks.QZoneAdHook
import com.bt7274.hooks.QZoneVipTipHook
import com.bt7274.hooks.RemoveDotOneHook
import com.bt7274.hooks.RemoveQbossAdHook
import com.bt7274.hooks.RemoveSelectedMediaHook
import com.bt7274.hooks.RemoveShareLimitHook
import com.bt7274.hooks.ShowAccurateGaggedTimeHook
import com.bt7274.hooks.SortAtListHook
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

    override fun handleLoadPackage(lpparam: LoadPackageParam) {
        if (lpparam.packageName != Config.TARGET_PKG) return

        val proc = lpparam.processName ?: lpparam.packageName
        val cl = lpparam.classLoader

        Config.init(null)
        L.log("BT7274 v3.4.1 load proc=$proc  id=${Config.identity} feat=${Config.featureUnlock} " +
                "card=${Config.cardFallback} recall=${Config.antiRecall} " +
                "ark=${Config.arkClickBypass} ua=${Config.fixWebViewUa}")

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
            L.safe("mod:ua") { YearReportHook.install(cl, proc) }
        }

        if (Config.identity && (isMain || isNet || isQzone || isMini)) {
            L.safe("mod:identity") { IdentityHook.install(cl) }
        }
        if (Config.featureUnlock && (isMain || isMini)) {
            L.safe("mod:feature") { FeatureUnlockHook.install(cl) }
        }

        // ⑤ Ark 卡片点击白名单绕过：与归档实现一致，所有进程都尝试挂载（主进程肯定有该类）
        if (Config.arkClickBypass) {
            L.safe("mod:ark") { ArkClickHook.install(cl, proc) }
        }

        if (Config.cardFallback && (isMain || isQzone)) {
            L.safe("mod:card") { CardFallbackHook.install(cl) }
        }
        if (isMain) {
            // ⑦⑧⑨ 移植自 QAuxiliary 的 TIM 专用增强（UI 相关，只在主进程挂）
            if (Config.timMineEntry) L.safe("mod:entry") { TimEntryHook.install(cl) }
            if (Config.profileSelectable) L.safe("mod:profile") { TimProfileSelectableHook.install(cl) }
            if (Config.suppressUpdateDialog) L.safe("mod:antiupdate") { AntiUpdateHook.install(cl) }
        }

        // ⑩–⑰ 更多 QAuxiliary 移植（v1.6）
        if (isMain) {
            if (Config.unlockLeftSlip) L.safe("mod:leftslip") { UnlockLeftSlipHook.install(cl) }
            if (Config.accurateGagTime) L.safe("mod:gagtime") { ShowAccurateGaggedTimeHook.install(cl) }
            if (Config.chatInputHint) L.safe("mod:inputhint") { ChatInputHintHook.install(cl) }
            if (Config.hideTabUnread) L.safe("mod:tabunread") { HideFrameTabUnreadHook.install(cl) }
            if (Config.flashPicAsImage) L.safe("mod:flashpic") { FlashPicHook.install(cl) }
            if (Config.miniAppToLink || Config.miniAppBrowser) L.safe("mod:miniapp") { MiniAppHook.install(cl) }
            if (Config.noApplet) L.safe("mod:noapplet") { NoAppletHook.install() }
            if (Config.removeSelectedMediaLimit) L.safe("mod:medialimit") { RemoveSelectedMediaHook.install(cl) }
            if (Config.removeShareLimit) L.safe("mod:sharelimit") { RemoveShareLimitHook.install(cl) }
            if (Config.removeQbossAd) L.safe("mod:qboss") { RemoveQbossAdHook.install(cl) }
            if (Config.disableLeftSwipeVibrate) L.safe("mod:swipevibrate") { DisableLeftSwipeVibrateHook.install(cl) }
            if (Config.removeDotOne) L.safe("mod:dotone") { RemoveDotOneHook.install(cl) }
            if (Config.offRelationship) L.safe("mod:offrelation") { OffRelationshipHook.install(cl) }
            if (Config.fullTroopJoinTime) L.safe("mod:troopjointime") { FullTroopJoinTimeHook.install(cl) }
            if (Config.sortAtList) L.safe("mod:sortat") { SortAtListHook.install(cl) }
            if (Config.unlockTroopTitles) L.safe("mod:trooprank") { TroopTitleUnlockHook.install(cl) }
            L.safe("mod:linkjump") { LinkJumpHook.install(cl) }
        }
        if (isMain || isQzone) {
            if (Config.hideQZoneAd) L.safe("mod:qzonead") { QZoneAdHook.install(cl) }
            if (Config.hideQZoneVipTip) L.safe("mod:qzviptip") { QZoneVipTipHook.install(cl) }
            if (Config.hideQZoneBanner) L.safe("mod:qzonebanner") { HideQZoneBannerHook.install(cl) }
        }
        if (isMain || proc.endsWith(":peak")) {
            if (Config.autoSendOriginalPhoto) L.safe("mod:origphoto") { AutoSendOriginalPhotoHook.install(cl) }
            if (Config.galleryTransparentBg) L.safe("mod:gallerybg") { GalleryBgHook.install(cl) }
        }
        // ⑭ 环境检测包拦截：只在 MSF 进程；默认关闭
        if (proc.endsWith(":MSF") && Config.channelProxyBlock) {
            L.safe("mod:channelproxy") { ChannelProxyHook.install(cl) }
        }
        // 崩溃上报可能在任意进程触发，按 QAux 的 PROC_ANY 在所有进程都尝试安装
        if (Config.disableCrashReport) {
            L.safe("mod:crashreport") { DisableCrashReportHook.install(cl) }
        }
        if (Config.antiRecall && (isMain || isNet)) {
            // Application 早于 NT 初始化，确保防撤回钩子在 MsgRecord 首次被读之前生效
            L.safe("mod:recall-boot") {
                XposedHelpers.findAndHookMethod(
                    Application::class.java, "onCreate", object : XC_MethodHook() {
                        override fun afterHookedMethod(p: MethodHookParam) {
                            L.safe("mod:recall") { AntiRecallHook.install(cl) }
                        }
                    })
            }
            L.safe("mod:recall-direct") { AntiRecallHook.install(cl) }
        }
    }
}
