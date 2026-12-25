package com.bt7274.hooks

import android.content.Context
import com.bt7274.Config
import com.bt7274.L
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers

/**
 * ㉗ 禁用左滑回复震动 — 移植自 QAuxiliary me.hd.hook.auxiliary.chat.DisableLeftSwipeReplyVibrate。
 * 许可：AGPL-3.0 + QAuxiliary 通用许可协议 v2，见 NOTICE.md。
 * TIM 4.1.0.4050 实证：
 *   classes3.dex  AIOConfigImpl.canSwipeReplyVibrate(Context)Z
 *   classes16.dex AIOConfigNtImpl.canSwipeReplyVibrate(Context)Z
 * 做法：两个类的 canSwipeReplyVibrate(Context) before 返回 false。
 */
object DisableLeftSwipeVibrateHook {
    private val CLASSES = listOf(
        "com.tencent.qqnt.aio.adapter.api.impl.AIOConfigImpl",
        "com.tencent.qqnt.aio.adapter.api.impl.AIOConfigNtImpl"
    )
    @Volatile private var installed = false

    fun install(cl: ClassLoader) {
        if (!Config.disableLeftSwipeVibrate || installed) return
        installed = true
        var n = 0
        for (name in CLASSES) {
            L.safe("swipevibrate") {
                val c = XposedHelpers.findClass(name, cl)
                XposedHelpers.findAndHookMethod(c, "canSwipeReplyVibrate", Context::class.java,
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(p: MethodHookParam) {
                            p.result = false
                        }
                    })
                n++
            }
        }
        L.log("swipevibrate: canSwipeReplyVibrate -> false（$n/2 类已挂）")
    }
}
