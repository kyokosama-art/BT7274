package com.bt7274.hooks

import android.widget.EditText
import com.bt7274.Config
import com.bt7274.L
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers

/**
 * ⑰ 输入框增加提示 — 移植自 QAuxiliary xyz.nextalone.hook.ChatInputHint（TIM≥4.0.95 的 TIM 专用分支）。
 * 许可：AGPL-3.0 + QAuxiliary 通用许可协议 v2，见 NOTICE.md。
 *
 * TIM 4.1.0.4050 实证：classes18.dex 中存在
 *   Lcom/tencent/tim/aio/inputbar/simpleui/TimAIOInputSimpleUIVBDelegate;->B()V
 * 做法：after 时取该类中唯一的 EditText 字段，设置 hint。原版提示语可自定义（默认 "Typing words..."），
 *       BT7274 无文本输入 UI，固定使用中文提示 “输入消息…”。
 */
object ChatInputHintHook {
    private const val DELEGATE = "com.tencent.tim.aio.inputbar.simpleui.TimAIOInputSimpleUIVBDelegate"
    private const val HINT = "输入消息…"
    @Volatile private var installed = false

    fun install(cl: ClassLoader) {
        if (!Config.chatInputHint || installed) return
        val c = XposedHelpers.findClass(DELEGATE, cl)
        val field = c.declaredFields.firstOrNull { it.type == EditText::class.java }
        if (field == null) {
            L.log("inputhint: EditText 字段不存在，MISS")
            installed = true
            return
        }
        field.isAccessible = true
        XposedHelpers.findAndHookMethod(c, "B", object : XC_MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                try {
                    val et = field.get(p.thisObject) as? EditText ?: return
                    et.hint = HINT
                } catch (t: Throwable) {
                    L.dbg("inputhint: set hint failed $t")
                }
            }
        })
        installed = true
        L.log("inputhint: TimAIOInputSimpleUIVBDelegate.B 后设置输入框提示已挂")
    }
}
