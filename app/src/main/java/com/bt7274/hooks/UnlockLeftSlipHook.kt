package com.bt7274.hooks

import com.bt7274.Config
import com.bt7274.L
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers

/**
 * ⑩ 允许各种消息左滑回复 — 移植自 QAuxiliary cc.hicore.hook.UnlockLeftSlipLimit（TIM_4_0_95_BETA 分支）。
 * 许可：AGPL-3.0 + QAuxiliary 通用许可协议 v2，见 NOTICE.md。
 * TIM 4.1.0.4050 实证：classes10.dex 中存在
 *   Lcom/tencent/mobileqq/ark/api/impl/ArkHelperImpl;->isSupportReply(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)Z
 */
object UnlockLeftSlipHook {
    private const val HELPER = "com.tencent.mobileqq.ark.api.impl.ArkHelperImpl"
    @Volatile private var installed = false

    fun install(cl: ClassLoader) {
        if (!Config.unlockLeftSlip || installed) return
        val c = XposedHelpers.findClass(HELPER, cl)
        XposedHelpers.findAndHookMethod(c, "isSupportReply", String::class.java, String::class.java,
            String::class.java, object : XC_MethodHook() {
                override fun afterHookedMethod(p: MethodHookParam) {
                    p.result = true
                }
            })
        installed = true
        L.log("leftslip: ArkHelperImpl.isSupportReply -> true 已挂")
    }
}
