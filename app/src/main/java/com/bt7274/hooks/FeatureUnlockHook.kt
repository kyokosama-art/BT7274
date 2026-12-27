package com.bt7274.hooks

import com.bt7274.Config
import com.bt7274.L
import de.robv.android.xposed.XC_MethodReplacement
import de.robv.android.xposed.XposedHelpers

/**
 * ② 本地判定解锁（v1.3 清理后只保留已验证点位）
 *
 * 已取证：
 *   com.tencent.qqmini.sdk.utils.QUAUtil.isTimApp()
 *       = "tim".equals(MiniAppProxy.getAppName())   → TIM 走小程序降级分支
 *   Hook isTimApp() 返回 false 即可生效；不再 Hook 抽象方法 MiniAppProxy.getAppName（无法 Hook）。
 *
 * v1.2 里频道/空间两组软 Hook（GuildUserServiceImpl / GuildUtilApiImpl / GuildMainFrameApiImpl /
 * QZoneConfigImpl / QZoneConfig）在 TIM 4.1.0.4050 上全部 ClassNotFound，属于无效开关，已移除，
 * 待定位到 TIM 自己的真实入口后再加回。
 */
object FeatureUnlockHook {

    /** 点状开关：(类, 方法, 期望返回值, 说明) */
    private data class SoftHook(val cls: String, val method: String, val value: Any?, val why: String)

    private val MINI_HOOKS = listOf(
        SoftHook("com.tencent.qqmini.sdk.utils.QUAUtil", "isTimApp", false, "mini-sdk TIM 分支")
    )

    fun install(cl: ClassLoader) {
        if (Config.unlockMiniApp) apply(cl, MINI_HOOKS, "feat:mini")
    }

    private fun apply(cl: ClassLoader, list: List<SoftHook>, tag: String) {
        for (h in list) L.safe(tag) { hookOne(cl, h) }
    }

    private fun hookOne(cl: ClassLoader, h: SoftHook) {
        val c = XposedHelpers.findClass(h.cls, cl)
        // 方法不存在时 findMethodExact 抛 NoSuchMethodError，由外层 safe() 记成 MISS
        val m = XposedHelpers.findMethodExact(c, h.method)
        val ret = m.returnType
        val replacement: XC_MethodReplacement = when (ret) {
            java.lang.Boolean.TYPE -> XC_MethodReplacement.returnConstant(h.value as Boolean)
            java.lang.Integer.TYPE -> XC_MethodReplacement.returnConstant(
                when (val raw = h.value) {
                    is Boolean -> if (raw) 1 else 0
                    is Int -> raw
                    else -> 1
                } as Any
            )
            String::class.java -> XC_MethodReplacement.returnConstant(h.value as String)
            else -> {
                L.log("$h.why SKIP: 返回类型 $ret 非布尔/整型/字符串")
                return
            }
        }
        XposedHelpers.findAndHookMethod(c, h.method, replacement)
        L.log("$h.why OK: ${h.cls}#${h.method} -> ${h.value}")
    }
}
