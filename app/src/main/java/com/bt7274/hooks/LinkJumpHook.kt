package com.bt7274.hooks

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import com.bt7274.Config
import com.bt7274.L
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge

/**
 * ⑫ 拦截 TIM 内所有 http(s) ACTION_VIEW 启动：
 * 在 Activity / ContextWrapper 的 startActivity / startActivityForResult 之前，
 * 若 URL 命中 LinkRouter 的域名规则，就把 Intent 换成配置 APP 的深链或主界面 Intent；
 * 否则不改动，继续走 TIM 原生浏览器/选择器逻辑。
 */
object LinkJumpHook {
    @Volatile private var installed = false

    fun install(cl: ClassLoader) {
        if (installed) return
        installed = true
        L.safe("linkjump") {
            var n = 0
            val hook = object : XC_MethodHook() {
                override fun beforeHookedMethod(p: MethodHookParam) {
                    try {
                        val intent = p.args.getOrNull(0) as? Intent ?: return
                        val ctx = p.thisObject as? Context ?: return
                        val target = LinkRouter.redirect(ctx, intent)
                            ?: LinkRouter.redirectBrowser(ctx, intent)
                            ?: return
                        p.args[0] = target
                    } catch (t: Throwable) {
                        L.dbg("linkjump: hook error $t")
                    }
                }
            }
            for (cls in listOf(ContextWrapper::class.java, Activity::class.java)) {
                for (m in cls.declaredMethods) {
                    if ((m.name == "startActivity" || m.name == "startActivityForResult") &&
                        m.parameterTypes.isNotEmpty() && m.parameterTypes[0] == Intent::class.java) {
                        XposedBridge.hookMethod(m, hook)
                        n++
                    }
                }
            }
            L.log("linkjump: TIM 链接跳转 APP 钩子已挂（$n 个 startActivity 入口） bili='${Config.linkPkgBili}' xhs='${Config.linkPkgXhs}' rules=${Config.linkOpenRules.length}chars")
        }
    }
}
