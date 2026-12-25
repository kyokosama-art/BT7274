package com.bt7274.hooks

import com.bt7274.Config
import com.bt7274.L
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers

/**
 * ⑪ 隐藏 QQ 空间/好友动态里的广告 — 移植自 QAuxiliary io.github.relimus.hook.HideQZoneAD（TIM≥4.0.95 的 else 分支）。
 * 许可：AGPL-3.0 + QAuxiliary 通用许可协议 v2，见 NOTICE.md。
 * TIM 4.1.0.4050 实证：classes4.dex 中存在
 *   Lcom/qzone/proxy/feedcomponent/model/gdt/QZoneAdFeedDataExtKt;->isShowingRecommendAd(Lcom/qzone/proxy/feedcomponent/model/BusinessFeedData;)Z
 * QAuxiliary 对 TIM 分支的做法：hookBefore → result = true。
 */
object QZoneAdHook {
    private const val EXT = "com.qzone.proxy.feedcomponent.model.gdt.QZoneAdFeedDataExtKt"
    private const val FEED = "com.qzone.proxy.feedcomponent.model.BusinessFeedData"
    @Volatile private var installed = false

    fun install(cl: ClassLoader) {
        if (!Config.hideQZoneAd || installed) return
        val c = XposedHelpers.findClass(EXT, cl)
        val feed = XposedHelpers.findClass(FEED, cl)
        XposedHelpers.findAndHookMethod(c, "isShowingRecommendAd", feed, object : XC_MethodHook() {
            override fun beforeHookedMethod(p: MethodHookParam) {
                p.result = true
            }
        })
        installed = true
        L.log("qzonead: isShowingRecommendAd -> true 已挂")
    }
}
