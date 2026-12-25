package com.bt7274.hooks

import com.bt7274.Config
import com.bt7274.L
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers

/**
 * ⑮ 被禁言剩余时间精确到秒 — 移植自 QAuxiliary cc.hicore.hook.ShowAccurateGaggedTime（TIM≥4.0.95 分支）。
 * 许可：AGPL-3.0 + QAuxiliary 通用许可协议 v2，见 NOTICE.md。
 *
 * TIM 4.1.0.4050 实证：classes17.dex 中存在
 *   Lcom/tencent/qqnt/troop/impl/TroopGagUtils;->remainingTimeToStringCountDown(J)Ljava/lang/String;
 * 做法：before 直接返回自算的 “X天X小时X分钟X秒” 字符串；<=0 时返回 "[0秒]"。
 */
object ShowAccurateGaggedTimeHook {
    private const val UTILS = "com.tencent.qqnt.troop.impl.TroopGagUtils"
    @Volatile private var installed = false

    fun install(cl: ClassLoader) {
        if (!Config.accurateGagTime || installed) return
        val c = XposedHelpers.findClass(UTILS, cl)
        XposedHelpers.findAndHookMethod(c, "remainingTimeToStringCountDown", java.lang.Long.TYPE,
            object : XC_MethodHook() {
                override fun beforeHookedMethod(p: MethodHookParam) {
                    val time = p.args[0] as? Long ?: 0L
                    p.result = if (time <= 0L) "[0秒]" else format(time)
                }
            })
        installed = true
        L.log("gagtime: TroopGagUtils.remainingTimeToStringCountDown 已挂")
    }

    private fun format(second0: Long): String {
        var second = second0
        val days = second / 86400L
        second %= 86400L
        val hours = second / 3600L
        second %= 3600L
        val minutes = second / 60L
        second %= 60L
        val sb = StringBuilder()
        if (days > 0) sb.append(days).append("天")
        if (hours > 0) sb.append(hours).append("小时")
        if (minutes > 0) sb.append(minutes).append("分钟")
        if (second > 0) sb.append(second).append("秒")
        return sb.toString()
    }
}
