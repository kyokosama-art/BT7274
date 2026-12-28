package com.bt7274.hooks

import com.bt7274.Config
import com.bt7274.L
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers

/**
 * Prototype 1 — 关闭大号 Emoji（TIM 4.1.0.4050）。
 *
 * 已核实目标（classes10.dex，JADX/smali）：
 *   com.tencent.mobileqq.aio.utils.t.b(Ljava/lang/String;)Z
 *   public final boolean b(String content) — 含字符串 “is Valid EmojiFaceId”，日志 tag “LottieCheckUtil”。
 *
 * 仅改变该判定方法的返回值：功能开启时 before 将结果置 false；不读取/修改 content，不修改消息对象，
 * 不拦截发送流程，不改变普通 Emoji / 表情面板。目标类在哪些进程加载不应预先假定，HookEntry 对所有 TIM
 * 进程尝试安装；类/方法缺失时让安装异常抛给 Telemetry.runHook（记录 ERROR，而非伪报 INSTALLED）。
 */
object DisableBigEmojiHook {
    private const val TARGET_CLASS = "com.tencent.mobileqq.aio.utils.t"
    private const val TARGET_METHOD = "b"

    @Volatile
    private var installed = false

    fun install(cl: ClassLoader) {
        if (installed) return
        // 安装阶段不吞异常：findClass / findAndHookMethod 失败必须由 Telemetry.runHook 上报 ERROR。
        val target = XposedHelpers.findClass(TARGET_CLASS, cl)
        XposedHelpers.findAndHookMethod(
            target,
            TARGET_METHOD,
            String::class.java,
            object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    try {
                        val content = param.args.getOrNull(0) as? String
                        if (DisableBigEmojiPolicy.shouldOverride(Config.disableBigEmoji, true, content)) {
                            param.result = false
                        }
                    } catch (_: Throwable) {
                        // 单次回调异常不得影响 TIM；不在此处逐消息打日志。
                    }
                }
            }
        )
        installed = true
        L.log("bigemoji: $TARGET_CLASS.$TARGET_METHOD(String) -> false 已挂")
    }
}

/**
 * 纯逻辑策略，和 Android/Xposed 解耦，供 JVM 单测覆盖开关/目标方法判断。
 * content 仅作显式审计参数：刻意不解析、不读取、不修改；null/空串/普通文本/任意 Unicode 均不影响结果。
 */
object DisableBigEmojiPolicy {
    fun shouldOverride(enabled: Boolean, targetMethod: Boolean, @Suppress("UNUSED_PARAMETER") content: String? = null): Boolean =
        enabled && targetMethod

    fun outcome(enabled: Boolean, targetMethod: Boolean, originalResult: Boolean, content: String? = null): Boolean =
        if (shouldOverride(enabled, targetMethod, content)) false else originalResult
}
