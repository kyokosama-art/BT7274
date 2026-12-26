package com.bt7274

import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers

/** 统一日志 + 安全 Hook 封装：任何失败只记日志，绝不向上抛，避免宿主崩溃。 */
object L {
    private const val TAG = "[BT7274]"

    fun log(msg: String) {
        XposedBridge.log("$TAG $msg")
    }

    fun dbg(msg: String) {
        if (Config.debugLog) XposedBridge.log("$TAG[D] $msg")
    }

    inline fun safe(tag: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            val msg = "${t.javaClass.simpleName}: ${t.message}"
            log("$tag MISS: $msg")
            // Stage 4：模块安装期间（Telemetry.runHook 设置当前模块）由 L.safe 吞掉的 MISS 也进入运行时遥测
            Telemetry.reportMiss(tag, msg)
        }
    }

    /** after 钩子：替换返回值 */
    fun hookReturn(cls: String, cl: ClassLoader, method: String, value: Any?, tag: String) {
        safe(tag) {
            val c = XposedHelpers.findClass(cls, cl)
            XposedHelpers.findAndHookMethod(c, method, object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    param.result = value
                }
            })
            log("$tag OK -> $cls#$method = $value")
        }
    }

    /**
     * 栈内命中任一前缀即视为“敏感链路”（登录 / 鉴权 / 票据 / MSF 认证）。
     * 用于 AppID 的局部伪装：登录鉴权保留 TIM 原生 AppID。
     */
    private val AUTH_FRAMES = arrayOf(
        "oicq.wlogin_sdk",
        "com.tencent.mobileqq.msf.core.auth",
        "com.tencent.mobileqq.msf.core",
        "com.tencent.qqnt.kernel.api.impl.LoginServiceImpl",
        "com.tencent.mobileqq.login",
        "com.tencent.mobileqq.closeguard",
        "com.tencent.mobileqq.msf.sdk",
        "mqq.manager.WtloginManager",
        "com.tencent.mobileqq.wtlogin"
    )

    fun inAuthStack(): Boolean {
        val st = Throwable().stackTrace
        for (i in 1 until st.size) {
            val n = st[i].className
            for (p in AUTH_FRAMES) if (n.startsWith(p)) return true
        }
        return false
    }
}
