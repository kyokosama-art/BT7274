package com.bt7274.hooks

import android.widget.TextView
import com.bt7274.Config
import com.bt7274.L
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers

/**
 * ⑧ TIM 资料卡文字可选中（复制 QQ 号/昵称）
 *
 * 移植自 QAuxiliary: com.xiaoniu.hook.TimProfileSelectable（TIM 3.1.1+，4.0.95+ 走 ProfileCellView）。
 * 许可：AGPL-3.0 + QAuxiliary 通用许可协议 v2，见 NOTICE.md。
 *
 * TIM 4.1.0.4050 实证（classes11.dex）：
 *   Lcom/tencent/mobileqq/profilecard/ProfileCellView;->mTvProfileContent:Landroid/widget/TextView;
 * 做法：hook 该 View 的全部构造器，after 时把 mTvProfileContent.setTextIsSelectable(true)。
 */
object TimProfileSelectableHook {

    private const val PROFILE_CELL = "com.tencent.mobileqq.profilecard.ProfileCellView"

    @Volatile private var installed = false

    fun install(cl: ClassLoader) {
        if (!Config.profileSelectable || installed) return
        val c = XposedHelpers.findClass(PROFILE_CELL, cl)
        val hooks = XposedBridge.hookAllConstructors(c, object : XC_MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                try {
                    val tv = XposedHelpers.getObjectField(p.thisObject, "mTvProfileContent") as? TextView ?: return
                    tv.setTextIsSelectable(true)
                } catch (_: Throwable) {
                }
            }
        })
        installed = true
        L.log("profile: 资料卡文字可选中已挂（${hooks.size} constructors）")
    }
}
