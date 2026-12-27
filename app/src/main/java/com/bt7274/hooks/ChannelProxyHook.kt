package com.bt7274.hooks

import com.bt7274.Config
import com.bt7274.L
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XC_MethodReplacement
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers

/**
 * ⑭ 拦截 trpc.o3.* 环境检测上报 — 移植自 QAuxiliary awoo.linwenxuan04.hook.ChannelProxyHook。
 * 许可：AGPL-3.0 + QAuxiliary 通用许可协议 v2，见 NOTICE.md。
 *
 * TIM 4.1.0.4050 实证：classes5.dex 中存在
 *   Lcom/tencent/mobileqq/channel/ChannelProxyExt;->sendMessage(Ljava/lang/String;[BJ)V
 * 做法：替换为仅记日志（不发送）。
 *
 * 警告（沿用 QAuxiliary 原描述）：属开发调试功能；上游明确提示在较新版本 QQ 上启用可能导致账号异常下线甚至冻结。
 * 因此 Config.channelProxyBlock 默认关闭，仅在用户手动打开时安装；目标进程 :MSF。
 */
object ChannelProxyHook {
    private const val TARGET = "com.tencent.mobileqq.channel.ChannelProxyExt"
    @Volatile private var installed = false

    fun install(cl: ClassLoader) {
        if (!Config.channelProxyBlock || installed) return
        val c = XposedHelpers.findClass(TARGET, cl)
        val m = XposedHelpers.findMethodExact(c, "sendMessage", String::class.java, ByteArray::class.java,
            java.lang.Long.TYPE)
        XposedBridge.hookMethod(m, object : XC_MethodReplacement() {
            override fun replaceHookedMethod(param: XC_MethodHook.MethodHookParam): Any? {
                try {
                    L.dbg("channelproxy: blocked cmd=${param.args[0]} id=${param.args[2]}")
                } catch (_: Throwable) {
                }
                return null
            }
        })
        installed = true
        L.log("channelproxy: ChannelProxyExt.sendMessage 已拦截（实验性）")
    }
}
