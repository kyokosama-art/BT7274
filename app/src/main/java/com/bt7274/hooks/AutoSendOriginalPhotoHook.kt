package com.bt7274.hooks

import com.bt7274.Config
import com.bt7274.L
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers

/**
 * ⑬ 聊天自动发送原图 — 移植自 QAuxiliary xyz.nextalone.hook.AutoSendOriginalPhoto（TIM≥4.0.95 分支）。
 * 许可：AGPL-3.0 + QAuxiliary 通用许可协议 v2，见 NOTICE.md。
 *
 * TIM 4.1.0.4050 实证：
 *   classes8.dex : Lcom/tencent/mobileqq/aio/panel/photo/PhotoPanelVB;->Q0()V / s(Z)V
 *   classes17.dex: Lcom/tencent/qqnt/qbasealbum/model/Config;->z()Z
 * 做法：半屏相册 PhotoPanelVB.Q0() after → 调用 s(true) 勾选原图；全屏相册 Config.z() → true。
 * 安装进程：主进程与 :peak。
 */
object AutoSendOriginalPhotoHook {
    private const val PANEL = "com.tencent.mobileqq.aio.panel.photo.PhotoPanelVB"
    private const val CONFIG = "com.tencent.qqnt.qbasealbum.model.Config"
    @Volatile private var installed = false

    fun install(cl: ClassLoader) {
        if (!Config.autoSendOriginalPhoto || installed) return
        val panel = XposedHelpers.findClass(PANEL, cl)
        val setChecked = panel.getDeclaredMethod("s", java.lang.Boolean.TYPE).apply { isAccessible = true }
        XposedHelpers.findAndHookMethod(panel, "Q0", object : XC_MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                try {
                    setChecked.invoke(p.thisObject, true)
                } catch (t: Throwable) {
                    L.dbg("origphoto: setChecked failed $t")
                }
            }
        })
        val cfg = XposedHelpers.findClass(CONFIG, cl)
        XposedHelpers.findAndHookMethod(cfg, "z", object : XC_MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                p.result = true
            }
        })
        installed = true
        L.log("origphoto: PhotoPanelVB.Q0→s(true) + Config.z→true 已挂")
    }
}
