package com.bt7274.hooks

import com.bt7274.Config
import com.bt7274.L
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers

/**
 * ⑯ 聊天界面查看图片使用透明背景 — 移植自 QAuxiliary cc.ioctl.hook.chat.GalleryBgHook（TIM≥4.0.95 的 RFW 分支）。
 * 许可：AGPL-3.0 + QAuxiliary 通用许可协议 v2，见 NOTICE.md。
 *
 * TIM 4.1.0.4050 实证：classes17.dex 中存在
 *   Lcom/tencent/richframework/gallery/part/RFWLayerAnimPart;->updateBackgroundAlpha(I)V
 * 做法：before 把 alpha 参数改为 0（QAuxiliary 对 TIM 4.x 走的就是这条；其旧 QQ GalleryBaseScene / DexKit 分支未移植）。
 */
object GalleryBgHook {
    private const val PART = "com.tencent.richframework.gallery.part.RFWLayerAnimPart"
    @Volatile private var installed = false

    fun install(cl: ClassLoader) {
        if (!Config.galleryTransparentBg || installed) return
        val c = XposedHelpers.findClass(PART, cl)
        XposedHelpers.findAndHookMethod(c, "updateBackgroundAlpha", Int::class.javaPrimitiveType,
            object : XC_MethodHook() {
                override fun beforeHookedMethod(p: MethodHookParam) {
                    p.args[0] = 0
                }
            })
        installed = true
        L.log("gallerybg: RFWLayerAnimPart.updateBackgroundAlpha -> 0 已挂")
    }
}
