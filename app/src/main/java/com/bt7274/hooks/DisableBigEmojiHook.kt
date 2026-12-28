package com.bt7274.hooks

import com.bt7274.Config
import com.bt7274.L
import com.bt7274.Telemetry
import com.bt7274.runtime.HookRuntimeRegistry
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.lang.reflect.Method

/**
 * Prototype 1 修订版 — 关闭大号 Emoji（TIM 4.1.0.4050）。
 *
 * 目标：com.tencent.mobileqq.aio.utils.t.b(String) 只判断整段 content 是否恰好为一个本地大号表情。
 * 其唯一直接调用方 n.c 同时服务普通发送、转发、转发评论、草稿保存和调试面板，不能全局改写 t.b。
 *
 * 修订策略：
 *   - 只在已核实的普通发送入口内建立 ThreadLocal 发送上下文（深度计数，支持嵌套）：
 *       AIOSendMsgVMDelegate.H / I / N / w0；
 *       MsgSendHelperImpl.sendText / syncSendText / sendAtTextMsg（两个重载）。
 *   - t.b 的 after 仅在原方法正常返回 true、Config.disableBigEmoji 开启且当前线程处于发送上下文时改为 false；
 *     原方法返回 false 或抛异常时不做任何修改。
 *   - 草稿保存、转发、合并转发、转发评论、调试面板不建立上下文，其 t.b 调用保持原生结果。
 *   - 这些入口在调用 t.b 前均在当前线程同步执行（没有协程、线程切换或异步调度夹在中间）；
 *     入口之后真正的异步发送只接收已构造好的元素列表，不需要也不传播此上下文。
 *   - 旧版“所有 t.b 调用无条件返回 false”的全局覆盖已废弃。
 */
object DisableBigEmojiHook {
    private const val TARGET_CLASS = "com.tencent.mobileqq.aio.utils.t"
    private const val TARGET_METHOD = "b"

    private const val SEND_VM = "com.tencent.mobileqq.aio.input.sendmsg.AIOSendMsgVMDelegate"
    private const val SEND_HELPER = "com.tencent.qqnt.aio.api.impl.MsgSendHelperImpl"
    private const val INPUT_A = "com.tencent.mobileqq.aio.input.a"
    private const val AT_MSG_SEND_EVENT = "com.tencent.mobileqq.aio.event.AIOMsgSendEvent\$AtMsgSendEvent"
    private const val AIO_ELEMENT_TEXT = "com.tencent.qqnt.aio.msg.element.AIOElementType\$h"
    private const val EXTRA_CONTEXT_ENTERED = "bt7274.disable_big_emoji.send_context_entered"

    @Volatile
    private var installed = false

    private val sendEntryHook = object : XC_MethodHook() {
        override fun beforeHookedMethod(param: MethodHookParam) {
            try {
                DisableBigEmojiSendContext.enter()
            } catch (_: Throwable) {
                // 单次入口异常不得影响 TIM。
                return
            }
            try {
                // 用本次调用独立的 MethodHookParam 标记“确实进入过”，避免 enter 失败时 after 误减外层深度。
                param.setObjectExtra(EXTRA_CONTEXT_ENTERED, true)
            } catch (_: Throwable) {
                // 标记失败时立即回滚本次 enter，不留下无法在 after 清理的上下文。
                try {
                    DisableBigEmojiSendContext.exit()
                } catch (_: Throwable) {
                }
            }
        }

        override fun afterHookedMethod(param: MethodHookParam) {
            try {
                if (param.getObjectExtra(EXTRA_CONTEXT_ENTERED) == true) {
                    // Xposed 在原方法正常返回或抛异常后都会调用 afterHookedMethod，等价于 finally 清理。
                    DisableBigEmojiSendContext.exit()
                    try {
                        param.setObjectExtra(EXTRA_CONTEXT_ENTERED, null)
                    } catch (_: Throwable) {
                    }
                }
            } catch (_: Throwable) {
                // 不向宿主抛出上下文清理异常。
            }
        }
    }

    private val targetHook = object : XC_MethodHook() {
        override fun afterHookedMethod(param: MethodHookParam) {
            try {
                if (param.hasThrowable()) return
                val originalResult = param.result as? Boolean ?: return
                if (DisableBigEmojiPolicy.shouldOverride(
                        enabled = Config.disableBigEmoji,
                        targetMethod = true,
                        inSendContext = DisableBigEmojiSendContext.isActive(),
                        originalResult = originalResult
                    )
                ) {
                    param.result = false
                    // 只有真正发生覆盖才记录一次轻量命中；首次命中时向面板上报 ACTIVE。
                    Telemetry.noteHookHit("disable_big_emoji")
                }
            } catch (_: Throwable) {
                // 单次回调异常不得影响 TIM；不在此处逐消息打日志。
            }
        }
    }

    fun install(cl: ClassLoader) {
        if (!Config.disableBigEmoji || installed) return

        val targetClass = XposedHelpers.findClass(TARGET_CLASS, cl)
        val sendVm = XposedHelpers.findClass(SEND_VM, cl)
        val sendHelper = XposedHelpers.findClass(SEND_HELPER, cl)
        val inputA = XposedHelpers.findClass(INPUT_A, cl)
        val atMsgSendEvent = XposedHelpers.findClass(AT_MSG_SEND_EVENT, cl)
        val aioElementText = XposedHelpers.findClass(AIO_ELEMENT_TEXT, cl)
        val intClass = Int::class.javaPrimitiveType!!

        // 先解析全部入口和最终目标；任何目标缺失都会在安装 t.b Hook 前抛出异常。
        val entryMethods: List<Method> = listOf(
            entry(sendVm, "H", List::class.java),
            entry(sendVm, "I", List::class.java, inputA),
            entry(sendVm, "N", atMsgSendEvent),
            entry(sendVm, "w0", String::class.java),
            entry(sendHelper, "sendText", String::class.java, intClass, String::class.java),
            entry(sendHelper, "syncSendText", String::class.java, intClass, String::class.java),
            entry(sendHelper, "sendAtTextMsg", aioElementText, String::class.java, intClass, String::class.java),
            entry(sendHelper, "sendAtTextMsg", String::class.java, String::class.java, intClass, String::class.java)
        )
        val targetMethod = XposedHelpers.findMethodExact(targetClass, TARGET_METHOD, String::class.java)
        HookRuntimeRegistry.markResolved("disable_big_emoji", classResolved = true, methodResolved = true)

        // 入口 Hook 只维护上下文，不修改参数/返回值；先安装入口，再安装最终的 t.b Hook。
        for (method in entryMethods) {
            XposedBridge.hookMethod(method, sendEntryHook)
        }
        XposedBridge.hookMethod(targetMethod, targetHook)

        installed = true
        L.log("bigemoji: 发送上下文门控 ${entryMethods.size} 个入口 + $TARGET_CLASS.$TARGET_METHOD(String) 已挂")
    }

    private fun entry(clazz: Class<*>, methodName: String, vararg parameterTypes: Class<*>): Method =
        XposedHelpers.findMethodExact(clazz, methodName, *parameterTypes)
}

/**
 * 每个线程独立的普通发送上下文深度。
 *
 * 使用深度计数而非布尔量：发送入口可能嵌套（例如某个发送方法内部再调用另一个发送转换入口），
 * 内层退出不能把外层上下文错误清除。归零后 remove()，避免 ThreadLocal 条目留在复用线程上。
 */
internal object DisableBigEmojiSendContext {
    private val depth = ThreadLocal<Int>()

    fun enter() {
        depth.set((depth.get() ?: 0) + 1)
    }

    fun exit() {
        val current = depth.get() ?: return
        if (current <= 1) depth.remove() else depth.set(current - 1)
    }

    fun isActive(): Boolean = (depth.get() ?: 0) > 0
}

/**
 * 纯逻辑策略，和 Android/Xposed 解耦，供 JVM 单测覆盖开关、目标方法和发送上下文判断。
 * content 仅作显式审计参数：刻意不解析、不读取、不修改；null/空串/普通文本/任意 Unicode 均不影响结果。
 */
object DisableBigEmojiPolicy {
    fun shouldOverride(
        enabled: Boolean,
        targetMethod: Boolean,
        inSendContext: Boolean,
        originalResult: Boolean,
        @Suppress("UNUSED_PARAMETER") content: String? = null
    ): Boolean = enabled && targetMethod && inSendContext && originalResult

    fun outcome(
        enabled: Boolean,
        targetMethod: Boolean,
        inSendContext: Boolean,
        originalResult: Boolean,
        @Suppress("UNUSED_PARAMETER") content: String? = null
    ): Boolean = if (shouldOverride(enabled, targetMethod, inSendContext, originalResult, content)) false else originalResult
}
