package com.bt7274.hooks

import com.bt7274.Config
import com.bt7274.L
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers

/**
 * ⑨ 屏蔽 TIM 升级弹窗（QAuxiliary AntiUpdate 的子集）
 *
 * 移植自 QAuxiliary: cc.ioctl.hook.misc.AntiUpdate（"屏蔽更新"）。
 * 许可：AGPL-3.0 + QAuxiliary 通用许可协议 v2，见 NOTICE.md。
 *
 * 原版会 hook UpgradeController 的所有 void/boolean 方法 + UpgradeBannerProcessor；BT7274 只取风险最低的
 * 一段：ConfigHandler 中签名为 void(UpgradeDetailWrapper) 的方法（TIM 4.1.0.4050 的 ConfigHandler
 * 里为 A2/D1 两个私有方法）在 before 时 setResult(null)，直接跳过升级详情处理/弹窗。
 * 目的：避免 TIM 后台自动升级导致 BT7274 适配的类名全部失效。未 hook UpgradeController 本体。
 */
object AntiUpdateHook {

    private const val CONFIG_HANDLER = "com.tencent.mobileqq.app.ConfigHandler"
    private const val WRAPPER = "com.tencent.mobileqq.upgrade.UpgradeDetailWrapper"

    @Volatile private var installed = false

    fun install(cl: ClassLoader) {
        if (!Config.suppressUpdateDialog || installed) return
        val wrapper = XposedHelpers.findClass(WRAPPER, cl)
        val handler = XposedHelpers.findClass(CONFIG_HANDLER, cl)
        var n = 0
        for (m in handler.declaredMethods) {
            if (m.returnType == java.lang.Void.TYPE && m.parameterTypes.size == 1 &&
                m.parameterTypes[0] == wrapper) {
                XposedBridge.hookMethod(m, object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        param.result = null
                        L.dbg("update: upgrade dialog handler skipped: ${m.name}")
                    }
                })
                n++
            }
        }
        installed = true
        if (n > 0) {
            L.log("update: 升级弹窗拦截 OK（ConfigHandler 中 $n 个 void(UpgradeDetailWrapper) 方法）")
        } else {
            L.log("update: 未找到 ConfigHandler.void(UpgradeDetailWrapper)，MISS")
        }
    }
}
