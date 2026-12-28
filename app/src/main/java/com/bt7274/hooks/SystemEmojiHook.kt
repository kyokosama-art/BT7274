package com.bt7274.hooks

import com.bt7274.Config
import com.bt7274.L
import com.bt7274.Telemetry
import com.bt7274.runtime.HookRuntimeRegistry
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.util.concurrent.atomic.AtomicBoolean

/**
 * D-07 — 强制系统 Emoji（TIM 4.1.0.4050，默认关闭）。
 *
 * 已核实的静态目标：
 *   - com.tencent.mobileqq.text.EmotcationConstants.getSingleEmoji(I)I
 *   - com.tencent.mobileqq.text.EmotcationConstants.getDoubleEmoji(II)I
 *
 * 文本处理器 QQEmoticonSpanProcessor 用 -1 表示该表情码点没有 QQ 内置映射；
 * 开启时在 before 直接返回 -1，使文本走系统 Emoji 字形。不修改输入文本、不修改
 * 资源、不修改消息内容、不发请求。仅影响经过该文本处理链的展示，具体视觉与性能
 * 仍需真机矩阵验证；默认关闭。
 */
object SystemEmojiPolicy {
    const val UNMAPPED_SENTINEL = -1

    fun overrideResult(enabled: Boolean): Int? =
        if (enabled) UNMAPPED_SENTINEL else null
}

object SystemEmojiHook {
    private const val MODULE_ID = "system_emoji"
    private const val TARGET_CLASS = "com.tencent.mobileqq.text.EmotcationConstants"

    @Volatile
    private var installed = false
    private val hitReported = AtomicBoolean(false)

    fun install(cl: ClassLoader) {
        if (!Config.systemEmoji || installed) return
        val target = XposedHelpers.findClass(TARGET_CLASS, cl)
        val intClass = Int::class.javaPrimitiveType!!
        val single = XposedHelpers.findMethodExact(target, "getSingleEmoji", intClass)
        val double = XposedHelpers.findMethodExact(target, "getDoubleEmoji", intClass, intClass)

        val hook = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                if (!Config.systemEmoji) return
                val override = SystemEmojiPolicy.overrideResult(true) ?: return
                param.result = override
                if (hitReported.compareAndSet(false, true)) {
                    Telemetry.noteHookHit(MODULE_ID)
                }
            }
        }
        XposedBridge.hookMethod(single, hook)
        XposedBridge.hookMethod(double, hook)
        HookRuntimeRegistry.markResolved(MODULE_ID, classResolved = true, methodResolved = true)
        installed = true
        L.log("sysemoji: EmotcationConstants.getSingleEmoji(I) + getDoubleEmoji(II) before -1 已挂（默认关闭）")
    }
}
