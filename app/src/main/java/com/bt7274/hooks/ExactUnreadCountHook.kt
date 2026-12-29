package com.bt7274.hooks

import android.view.View
import com.bt7274.Config
import com.bt7274.L
import com.bt7274.Telemetry
import com.bt7274.runtime.HookRuntimeRegistry
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers

/**
 * Prototype — 精确未读数量（TIM 4.1.0.4050，默认关闭）。
 *
 * 已核实路径（R1/R2 静态证据）：
 *   - com.tencent.widget.b.a(QUIBadge, int, int, int, String)：
 *     case 5 在 count > max 时把显示文字改成 "<max>+"；本 Hook 在 before 将 max 参数提升为 Int.MAX_VALUE，
 *     使计数落入 setRedNum(count) 分支；
 *   - com.tencent.mobileqq.quibadge.QUIBadge.updateNum(int)：
 *     原方法在 count > 99 时把 mText 写成 "99+"；after 只对 >99 覆盖 mText 为完整整数并 invalidate。
 *
 * 约束：不改 mNum 真实计数、不发请求、不隐藏任何视图；隐藏底栏未读数仍由 HideFrameTabUnreadHook
 * 在上游 no-op，若它已阻断调用则本 Hook 不会反向恢复。仅已验证 QUIBadge/widget.b.a 路径，不宣称覆盖
 * 所有私聊/小程序/隐藏会话路径；默认关闭，真机高频/布局表现仍待验证。
 */
object ExactUnreadCountPolicy {
    const val TRUNCATE_THRESHOLD = 99

    fun effectiveMax(enabled: Boolean, originalMax: Int): Int =
        if (enabled) Int.MAX_VALUE else originalMax

    fun displayedText(enabled: Boolean, count: Int, originalText: String?): String? =
        if (enabled && count > TRUNCATE_THRESHOLD) count.toString() else originalText
}

object ExactUnreadCountHook {
    private const val MODULE_ID = "exact_unread_count"
    private const val BADGE_CLASS = "com.tencent.mobileqq.quibadge.QUIBadge"
    private const val WIDGET_B_CLASS = "com.tencent.widget.b"

    @Volatile
    private var installed = false

    fun install(cl: ClassLoader) {
        if (!Config.exactUnreadCount || installed) return
        val badge = XposedHelpers.findClass(BADGE_CLASS, cl)
        val widgetB = XposedHelpers.findClass(WIDGET_B_CLASS, cl)
        val intClass = Int::class.javaPrimitiveType!!
        val updateNum = XposedHelpers.findMethodExact(badge, "updateNum", intClass)
        val widgetUpdate = XposedHelpers.findMethodExact(
            widgetB,
            "a",
            badge,
            intClass,
            intClass,
            intClass,
            String::class.java
        )

        XposedBridge.hookMethod(widgetUpdate, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                try {
                    if (!Config.exactUnreadCount) return
                    val args = param.args ?: return
                    if (args.size > 3 && args[3] is Int) {
                        args[3] = ExactUnreadCountPolicy.effectiveMax(true, args[3] as Int)
                    }
                } catch (_: Throwable) {
                    // 单次 UI 更新失败不得影响 TIM。
                }
            }
        })

        XposedBridge.hookMethod(updateNum, object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                try {
                    if (param.hasThrowable() || !Config.exactUnreadCount) return
                    val count = param.args.getOrNull(0) as? Int ?: return
                    val original = XposedHelpers.getObjectField(param.thisObject, "mText") as? String
                    val text = ExactUnreadCountPolicy.displayedText(true, count, original) ?: return
                    if (text != original) {
                        XposedHelpers.setObjectField(param.thisObject, "mText", text)
                        (param.thisObject as? View)?.let { view ->
                            view.contentDescription = text
                            view.invalidate()
                        }
                        Telemetry.noteHookHit(MODULE_ID)
                    }
                } catch (_: Throwable) {
                    // 单次徽标更新失败不得影响 TIM。
                }
            }
        })

        HookRuntimeRegistry.markResolved(MODULE_ID, classResolved = true, methodResolved = true)
        installed = true
        L.log("unreadcount: QUIBadge.updateNum after + widget.b.a before 精确计数钩子已挂")
    }
}
