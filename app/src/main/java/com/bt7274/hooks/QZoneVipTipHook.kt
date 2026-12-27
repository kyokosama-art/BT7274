package com.bt7274.hooks

import com.bt7274.Config
import com.bt7274.L
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers

/**
 * ⑫ 隐藏 QQ 空间头像下的“开通 VIP”提示 — 移植自 QAuxiliary io.github.relimus.hook.HideQZoneVipTip。
 * 许可：AGPL-3.0 + QAuxiliary 通用许可协议 v2，见 NOTICE.md。
 * TIM 4.1.0.4050 实证：QZoneFeedxHeaderVipElement（classes6/24.dex）、…header.ax（classes24.dex）存在。
 * 做法：hook 两个类的全部构造器，after 把字段 h 置 null（QAuxiliary 原实现）。副作用：右侧小眼睛动画消失。
 * 默认关闭（Config.hideQZoneVipTip = false）。
 */
object QZoneVipTipHook {
    private val CLASSES = listOf(
        "com.qzone.reborn.feedx.widget.header.QZoneFeedxHeaderVipElement",
        "com.qzone.reborn.feedx.widget.header.ax"
    )
    @Volatile private var installed = false

    fun install(cl: ClassLoader) {
        if (!Config.hideQZoneVipTip || installed) return
        var n = 0
        for (name in CLASSES) {
            L.safe("qzviptip") {
                val c = XposedHelpers.findClass(name, cl)
                XposedBridge.hookAllConstructors(c, object : XC_MethodHook() {
                    override fun afterHookedMethod(p: MethodHookParam) {
                        try {
                            XposedHelpers.setObjectField(p.thisObject, "h", null)
                        } catch (_: Throwable) {
                        }
                    }
                })
                n++
            }
        }
        installed = true
        L.log("qzviptip: hooked $n classes（字段 h 置 null）")
    }
}
