package com.bt7274.hooks

import com.bt7274.Config
import com.bt7274.L
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers

/**
 * ㉔ 自动移除 apk 文件后的 ".1" — 移植自 QAuxiliary cc.microblock.hook.RemoveDotOne。
 * 许可：AGPL-3.0 + QAuxiliary 通用许可协议 v2，见 NOTICE.md。
 * TIM 4.1.0.4050 实证：FileElement.getFileName()Ljava/lang/String; 与字段 fileName 存在（nativeinterface）。
 * 做法：getFileName before 时若 this.fileName 以 ".1" 结尾，把字段改掉（QAux 原实现如此，返回 getter 读字段）。
 */
object RemoveDotOneHook {
    private const val FILE_ELEMENT = "com.tencent.qqnt.kernel.nativeinterface.FileElement"
    @Volatile private var installed = false

    fun install(cl: ClassLoader) {
        if (!Config.removeDotOne || installed) return
        val c = XposedHelpers.findClass(FILE_ELEMENT, cl)
        XposedHelpers.findAndHookMethod(c, "getFileName", object : XC_MethodHook() {
            override fun beforeHookedMethod(p: MethodHookParam) {
                try {
                    val self = p.thisObject ?: return
                    val name = XposedHelpers.getObjectField(self, "fileName") as? String ?: return
                    if (name.endsWith(".1")) {
                        XposedHelpers.setObjectField(self, "fileName", name.substring(0, name.length - 2))
                        L.dbg("dotone: $name -> ${name.substring(0, name.length - 2)}")
                    }
                } catch (_: Throwable) {
                }
            }
        })
        installed = true
        L.log("dotone: FileElement.getFileName 去 .1 后缀已挂")
    }
}
