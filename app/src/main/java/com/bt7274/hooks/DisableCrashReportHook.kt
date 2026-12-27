package com.bt7274.hooks

import com.bt7274.Config
import com.bt7274.L
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.lang.reflect.Modifier

/**
 * ㉕ 禁用崩溃日志上报 — 移植自 QAuxiliary cc.ioctl.hook.misc.DisableQQCrashReportManager。
 * 许可：AGPL-3.0 + QAuxiliary 通用许可协议 v2，见 NOTICE.md。
 * 做法：在 com.tencent.qqperf.monitor.crash.QQCrashReportManager 中找唯一的
 *       public、非 static、返回 void、参数 2 个 的方法（QAux 原逻辑），before 置空。
 * 目的：防止崩溃日志带上模块信息上报。类/方法不符时只记 MISS，不影响其它模块。
 * 安装进程：所有 TIM 进程（QAux targetProc = ANY）。
 */
object DisableCrashReportHook {
    private const val CLS = "com.tencent.qqperf.monitor.crash.QQCrashReportManager"
    @Volatile private var installed = false

    fun install(cl: ClassLoader) {
        if (!Config.disableCrashReport || installed) return
        installed = true
        L.safe("crashreport") {
            val c = XposedHelpers.findClass(CLS, cl)
            val cands = c.declaredMethods.filter {
                Modifier.isPublic(it.modifiers) && !Modifier.isStatic(it.modifiers) &&
                        it.returnType == java.lang.Void.TYPE && it.parameterTypes.size == 2
            }
            if (cands.size != 1) {
                L.log("crashreport: MISS candidates=${cands.size} in ${c.name}")
                return@safe
            }
            XposedBridge.hookMethod(cands[0], object : XC_MethodHook() {
                override fun beforeHookedMethod(p: MethodHookParam) {
                    p.result = null
                }
            })
            L.log("crashreport: QQCrashReportManager.${cands[0].name} 已拦截")
        }
    }
}
