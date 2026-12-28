package com.bt7274.hooks

import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.bt7274.Config
import com.bt7274.L
import com.bt7274.Telemetry
import com.bt7274.runtime.HookRuntimeRegistry
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers

/**
 * Prototype — NoSeq 发送状态提示（TIM 4.1.0.4050，默认关闭）。
 *
 * 静态证据：
 *   - 目标：com.tencent.mobileqq.aio.msglist.holder.AIOBubbleMsgItemVB
 *     （classes2.dex）Y1(int, com.tencent.aio.data.a.a, List<Object>, Bundle)；
 *   - Y1 在消息绑定时同步执行，参数 2 实际为 AIOMsgItem，提供 getMsgRecord()；
 *   - MsgRecord.sendStatus == 3（MsgConstant.KSENDSTATUSSUCCESSNOSEQ）是 TIM 已识别的 NoSeq 状态；
 *   - 根视图字段 E 为 View，实际模板 TemplateLayout（ConstraintLayout 子类）；本实现仅在 E 为 ViewGroup 时
 *     追加/复用一个带 tag 的 TextView，E 不可用时静默跳过，不改消息、不写数据库、不发请求。
 *
 * 该视图布局/外观仍属真机待验证原型：只对 sendStatus==3 展示“可能未成功发送”，不把 0/1/2/未知状态映射为失败。
 */
object NoSeqHintPolicy {
    const val NOSEQ_STATUS = 3
    const val HINT_TEXT = "这条消息可能未成功发送"

    fun shouldShow(enabled: Boolean, sendStatus: Int): Boolean = enabled && sendStatus == NOSEQ_STATUS
}

object NoSeqHintHook {
    private const val BUBBLE_CLASS = "com.tencent.mobileqq.aio.msglist.holder.AIOBubbleMsgItemVB"
    private const val MSG_BASE_CLASS = "com.tencent.aio.data.a.a"
    private const val HINT_TAG = "bt7274_noseq_hint"

    @Volatile
    private var installed = false

    fun install(cl: ClassLoader) {
        if (!Config.noSeqHint || installed) return
        val bubble = XposedHelpers.findClass(BUBBLE_CLASS, cl)
        val msgBase = XposedHelpers.findClass(MSG_BASE_CLASS, cl)
        XposedHelpers.findAndHookMethod(
            bubble,
            "Y1",
            Int::class.javaPrimitiveType!!,
            msgBase,
            List::class.java,
            Bundle::class.java,
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    try {
                        if (param.hasThrowable()) return
                        val holder = param.thisObject ?: return
                        val msgItem = param.args.getOrNull(1) ?: return
                        updateHint(holder, msgItem)
                    } catch (_: Throwable) {
                        // UI 展示失败绝不影响 TIM 消息列表。
                    }
                }
            }
        )
        HookRuntimeRegistry.markResolved("no_seq_hint", classResolved = true, methodResolved = true)
        installed = true
        L.log("noseq: $BUBBLE_CLASS.Y1 after 提示钩子已挂（仅 sendStatus==3）")
    }

    private fun updateHint(holder: Any, msgItem: Any) {
        val root = try {
            XposedHelpers.getObjectField(holder, "E") as? ViewGroup
        } catch (_: Throwable) {
            null
        } ?: return
        val record = try {
            XposedHelpers.callMethod(msgItem, "getMsgRecord")
        } catch (_: Throwable) {
            null
        } ?: return
        val status = try {
            XposedHelpers.getIntField(record, "sendStatus")
        } catch (_: Throwable) {
            return
        }
        val existing = root.findViewWithTag<View>(HINT_TAG)
        val show = NoSeqHintPolicy.shouldShow(Config.noSeqHint, status)
        if (!show) {
            if (existing != null && existing.parent === root) root.removeView(existing)
            return
        }
        val tv: TextView = if (existing is TextView) {
            existing
        } else {
            if (existing != null && existing.parent === root) root.removeView(existing)
            createHintView(root)
        }
        if (tv.parent === root) {
            tv.visibility = View.VISIBLE
            Telemetry.noteHookHit("no_seq_hint")
            return
        }
        if (addToRoot(root, tv)) {
            Telemetry.noteHookHit("no_seq_hint")
        }
    }

    private fun createHintView(root: ViewGroup): TextView = TextView(root.context).apply {
        tag = HINT_TAG
        text = NoSeqHintPolicy.HINT_TEXT
        textSize = 12f
        setTextColor(0xFFB45309.toInt())
        includeFontPadding = false
        contentDescription = NoSeqHintPolicy.HINT_TEXT
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        val density = resources.displayMetrics.density
        val padH = (8 * density + 0.5f).toInt()
        val padV = (3 * density + 0.5f).toInt()
        setPadding(padH, padV, padH, padV)
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 6 * density
            setColor(0x22B45309)
        }
    }

    private fun addToRoot(root: ViewGroup, tv: TextView): Boolean {
        var added = false
        try {
            val lpClass = Class.forName(
                "androidx.constraintlayout.widget.ConstraintLayout\$LayoutParams",
                false,
                root.javaClass.classLoader
            )
            val ctor = lpClass.getConstructor(Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
            val lp = ctor.newInstance(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            trySetIntField(lpClass, lp, "bottomToBottom", 0)
            trySetIntField(lpClass, lp, "startToStart", 0)
            trySetIntField(lpClass, lp, "endToEnd", 0)
            if (lp is ViewGroup.MarginLayoutParams) {
                lp.bottomMargin = (2 * root.resources.displayMetrics.density + 0.5f).toInt()
            }
            if (lp is ViewGroup.LayoutParams) {
                root.addView(tv, lp)
                added = true
            }
        } catch (_: Throwable) {
        }
        if (!added) {
            try {
                root.addView(tv)
                added = true
            } catch (_: Throwable) {
            }
        }
        return added
    }

    private fun trySetIntField(clazz: Class<*>, target: Any, name: String, value: Int) {
        try {
            clazz.getField(name).setInt(target, value)
        } catch (_: Throwable) {
        }
    }
}
