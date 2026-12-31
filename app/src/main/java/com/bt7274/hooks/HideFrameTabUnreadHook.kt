package com.bt7274.hooks

import android.os.SystemClock
import com.bt7274.Config
import com.bt7274.ConfigRuntime
import com.bt7274.L
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers

/**
 * ⑱ 隐藏消息列表底栏未读消息数 — 移植自 QAuxiliary xyz.nextalone.hook.HideFrameTabUnreadMsgCount
 * 的 TIM≥4.0.95 分支（AGPL-3.0 + QAuxiliary 通用许可协议 v2，见 NOTICE.md）。
 *
 * QAuxiliary 原版两处：
 *   1) com.tencent.mobileqq.activity.home.impl.TabFrameControllerImpl#updateRedTouch → 置空
 *   2) DexKit 目标 CFrameControllerInjectImpl 里签名为
 *        void(QUIBadge, int, String, int, int)
 *      的方法 → 置空
 * TIM 4.1.0.4050 实证：
 *   classes3.dex: TabFrameControllerImpl.updateRedTouch(FrameFragment,int,RedTouch,RedTypeInfo)V 存在
 *   classes3.dex: FrameControllerInjectImpl.b(QUIBadge,int,String,int,int)V 存在（唯一匹配该签名）
 * 安装进程：主进程。
 *
 * 本实现采用可逆的 before Hook：仅在开关为 true 时跳过原方法；false 时让原方法正常执行。
 * 每次最多每 1 秒从已认证 Provider 刷新 hideTabUnread，因此运行中切换开关也无需重启 TIM。
 */
object HideFrameTabUnreadHook {
    private const val TAB = "com.tencent.mobileqq.activity.home.impl.TabFrameControllerImpl"
    private const val INJECT = "com.tencent.mobileqq.activity.framebusiness.controllerinject.FrameControllerInjectImpl"
    private const val POLICY_REFRESH_MS = 1000L

    @Volatile private var installed = false
    @Volatile private var lastPolicyRefresh = 0L

    private fun shouldHide(): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (now - lastPolicyRefresh >= POLICY_REFRESH_MS) {
            lastPolicyRefresh = now
            Config.syncHideTabUnreadFromProvider(ConfigRuntime.appContext)
        }
        return Config.hideTabUnread
    }

    private val suppress = object : XC_MethodHook() {
        override fun beforeHookedMethod(param: MethodHookParam) {
            if (shouldHide()) {
                // 仅抑制 void 方法；开关为 false 时保持原始实现运行。
                param.result = null
            }
        }
    }

    fun install(cl: ClassLoader) {
        if (installed) return
        val tab = XposedHelpers.findClass(TAB, cl)
        val m1 = XposedBridge.hookAllMethods(tab, "updateRedTouch", suppress)
        val inject = XposedHelpers.findClass(INJECT, cl)
        val badge = XposedHelpers.findClass("com.tencent.mobileqq.quibadge.QUIBadge", cl)
        XposedHelpers.findAndHookMethod(inject, "b", badge, Int::class.javaPrimitiveType,
            String::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, suppress)
        installed = true
        L.log("tabunread: 动态条件钩子已挂（updateRedTouch hooks=${m1.size}, FrameControllerInjectImpl.b）")
    }
}
