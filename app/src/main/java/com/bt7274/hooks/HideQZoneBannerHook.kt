package com.bt7274.hooks

import android.view.View
import android.view.ViewStub
import com.bt7274.Config
import com.bt7274.L
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers

/**
 * ㉘ 隐藏 QQ 空间动态顶部横幅 — 移植自 QAuxiliary io.github.fusumayuki.hook.HideQZoneGuidePublishMoodBanner。
 * 许可：AGPL-3.0 + QAuxiliary 通用许可协议 v2，见 NOTICE.md。
 * TIM 4.1.0.4050 实证：classes21.dex
 *   Lcom/qzone/component/banner/QZoneGuidePublishMoodBanner;->h(Landroid/view/ViewStub;)V
 * 做法：before 把 this 转 View 设不可点击，并置空方法结果。
 */
object HideQZoneBannerHook {
    private const val BANNER = "com.qzone.component.banner.QZoneGuidePublishMoodBanner"
    @Volatile private var installed = false

    fun install(cl: ClassLoader) {
        if (!Config.hideQZoneBanner || installed) return
        val c = XposedHelpers.findClass(BANNER, cl)
        XposedHelpers.findAndHookMethod(c, "h", ViewStub::class.java, object : XC_MethodHook() {
            override fun beforeHookedMethod(p: MethodHookParam) {
                (p.thisObject as? View)?.isClickable = false
                p.result = null
            }
        })
        installed = true
        L.log("qzonebanner: QZoneGuidePublishMoodBanner.h 已隐藏")
    }
}
