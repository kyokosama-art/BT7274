package com.bt7274.hooks

import com.bt7274.Config
import com.bt7274.L
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XC_MethodReplacement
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
 */
object HideFrameTabUnreadHook {
    private const val TAB = "com.tencent.mobileqq.activity.home.impl.TabFrameControllerImpl"
    private const val INJECT = "com.tencent.mobileqq.activity.framebusiness.controllerinject.FrameControllerInjectImpl"
    @Volatile private var installed = false

    private val noop = object : XC_MethodReplacement() {
        override fun replaceHookedMethod(param: XC_MethodHook.MethodHookParam): Any? = null
    }

    fun install(cl: ClassLoader) {
        if (!Config.hideTabUnread || installed) return
        val tab = XposedHelpers.findClass(TAB, cl)
        val m1 = XposedBridge.hookAllMethods(tab, "updateRedTouch", noop)
        val inject = XposedHelpers.findClass(INJECT, cl)
        val badge = XposedHelpers.findClass("com.tencent.mobileqq.quibadge.QUIBadge", cl)
        XposedHelpers.findAndHookMethod(inject, "b", badge, Int::class.javaPrimitiveType,
            String::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, noop)
        installed = true
        L.log("tabunread: 底栏未读数已隐藏（updateRedTouch hooks=${m1.size}, FrameControllerInjectImpl.b）")
    }
}
