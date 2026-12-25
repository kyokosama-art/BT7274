package com.bt7274.hooks

import com.bt7274.Config
import com.bt7274.L
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers

/**
 * ㉛ @ 列表重新排序 — 移植自 QAuxiliary top.suzhelan.hook.item.SortAtList。
 * 许可：AGPL-3.0 + QAuxiliary 通用许可协议 v2，见 NOTICE.md。
 * 功能：把 @ 列表里的群主、管理员排在最前面（机器人排在管理员之后、普通成员之前）。
 * TIM 4.1.0.4050 实证：classes9.dex 存在
 *   com.tencent.mobileqq.aio.input.at.common.SubmitListEvent
 * 做法：hook 其 getItemList()（无参、返回 List）after，把返回列表按 rank 稳定排序：
 *   OWNER=1，ADMIN=2，isRobot=3，MEMBER=4，其它=5，异常项=99（保持原顺序，不抛异常）。
 */
object SortAtListHook {
    private const val EVENT = "com.tencent.mobileqq.aio.input.at.common.SubmitListEvent"
    @Volatile private var installed = false

    fun install(cl: ClassLoader) {
        if (!Config.sortAtList || installed) return
        installed = true
        L.safe("sortat") {
            val c = XposedHelpers.findClass(EVENT, cl)
            val m = c.declaredMethods.firstOrNull {
                it.name == "getItemList" && it.parameterTypes.isEmpty() && it.returnType == List::class.java
            }
            if (m == null) {
                L.log("sortat: MISS SubmitListEvent.getItemList")
                return@safe
            }
            XposedBridge.hookMethod(m, object : XC_MethodHook() {
                override fun afterHookedMethod(p: MethodHookParam) {
                    @Suppress("UNCHECKED_CAST")
                    val original = p.result as? List<Any> ?: return
                    try {
                        p.result = original.sortedBy { rank(it) }
                    } catch (t: Throwable) {
                        L.dbg("sortat: $t")
                    }
                }
            })
            L.log("sortat: SubmitListEvent.getItemList 群主/管理员优先排序已挂")
        }
    }

    private fun rank(item: Any?): Int {
        if (item == null) return 99
        return try {
            val memberField = item.javaClass.declaredFields.firstOrNull { it.type.name.contains("MemberInfo") } ?: return 0
            memberField.isAccessible = true
            val memberInfo = memberField.get(item) ?: return 0
            val isRobot = runCatching { XposedHelpers.getBooleanField(memberInfo, "isRobot") }.getOrDefault(false)
            if (isRobot) return 3
            val role = runCatching { XposedHelpers.getObjectField(memberInfo, "role")?.toString() ?: "" }.getOrDefault("")
            when {
                role.contains("OWNER") -> 1
                role.contains("ADMIN") -> 2
                role.contains("MEMBER") -> 4
                else -> 5
            }
        } catch (_: Throwable) {
            0
        }
    }
}
