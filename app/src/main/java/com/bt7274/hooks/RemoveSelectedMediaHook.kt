package com.bt7274.hooks

import com.bt7274.Config
import com.bt7274.L
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers

/**
 * ㉒ 移除选择媒体限制（最多 20 张图片/视频）— 移植自 QAuxiliary me.hd.hook.auxiliary.chat.RemoveSelectedMedia。
 * 许可：AGPL-3.0 + QAuxiliary 通用许可协议 v2，见 NOTICE.md。
 * TIM 4.1.0.4050 实证：classes17.dex
 *   Lcom/tencent/qqnt/qbasealbum/select/viewmodel/SelectedMediaViewModel;->V()Z
 * 是该类唯一公开无参 boolean 方法；before 返回 true。
 */
object RemoveSelectedMediaHook {
    private const val VM = "com.tencent.qqnt.qbasealbum.select.viewmodel.SelectedMediaViewModel"
    @Volatile private var installed = false

    fun install(cl: ClassLoader) {
        if (!Config.removeSelectedMediaLimit || installed) return
        val c = XposedHelpers.findClass(VM, cl)
        XposedHelpers.findAndHookMethod(c, "V", object : XC_MethodHook() {
            override fun beforeHookedMethod(p: MethodHookParam) {
                p.result = true
            }
        })
        installed = true
        L.log("medialimit: SelectedMediaViewModel.V -> true 已挂")
    }
}
