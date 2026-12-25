package com.bt7274.hooks

import android.os.Message
import com.bt7274.Config
import com.bt7274.L
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.lang.reflect.Modifier

/**
 * ㉖ 移除消息列表顶栏横幅广告 — 移植自 QAuxiliary cc.ioctl.hook.ui.title.RemoveQbossAD。
 * 许可：AGPL-3.0 + QAuxiliary 通用许可协议 v2，见 NOTICE.md。
 *
 * 两处：
 *  1) cooperation.vip.qqbanner.manager.VasADBannerManager 中唯一的
 *     public 非 static boolean 无参方法 → before 返回 false。
 *  2) com.tencent.mobileqq.activity.recent.bannerprocessor.RenewalsBannerProcessor
 *     的 onMessage(Message,long,boolean)V → before 置空。
 * TIM 4.1.0.4050：两个类均存在（classes.dex 等）。安装主进程。
 */
object RemoveQbossAdHook {
    private const val BANNER = "cooperation.vip.qqbanner.manager.VasADBannerManager"
    private const val RENEW = "com.tencent.mobileqq.activity.recent.bannerprocessor.RenewalsBannerProcessor"
    @Volatile private var installed = false

    fun install(cl: ClassLoader) {
        if (!Config.removeQbossAd || installed) return
        installed = true
        var ok = 0
        L.safe("qboss:vas") {
            val c = XposedHelpers.findClass(BANNER, cl)
            val cands = c.declaredMethods.filter {
                Modifier.isPublic(it.modifiers) && !Modifier.isStatic(it.modifiers) &&
                        it.returnType == java.lang.Boolean.TYPE && it.parameterTypes.isEmpty()
            }
            if (cands.size == 1) {
                XposedBridge.hookMethod(cands[0], object : XC_MethodHook() {
                    override fun beforeHookedMethod(p: MethodHookParam) {
                        p.result = false
                    }
                })
                L.log("qboss: VasADBannerManager.${cands[0].name} -> false")
                ok++
            } else {
                L.log("qboss: VasADBannerManager candidates=${cands.size}，跳过")
            }
        }
        L.safe("qboss:renew") {
            val c = XposedHelpers.findClass(RENEW, cl)
            val m = c.declaredMethods.firstOrNull {
                it.name == "onMessage" && it.returnType == java.lang.Void.TYPE && it.parameterTypes.size == 3 &&
                        it.parameterTypes[0] == Message::class.java &&
                        it.parameterTypes[1] == java.lang.Long.TYPE &&
                        it.parameterTypes[2] == java.lang.Boolean.TYPE
            } ?: return@safe
            XposedBridge.hookMethod(m, object : XC_MethodHook() {
                override fun beforeHookedMethod(p: MethodHookParam) {
                    p.result = null
                }
            })
            L.log("qboss: RenewalsBannerProcessor.onMessage 已拦截")
            ok++
        }
        if (ok == 0) L.log("qboss: MISS（两个目标都未命中）")
    }
}
