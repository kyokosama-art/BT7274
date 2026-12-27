package com.bt7274.hooks

import com.bt7274.Config
import com.bt7274.L
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers

/**
 * ㉓ 去除转发 9 名联系人限制 — 移植自 QAuxiliary io.github.memory2314.hook.RemoveShareLimit。
 * 许可：AGPL-3.0 + QAuxiliary 通用许可协议 v2，见 NOTICE.md。
 *
 * TIM 4.1.0.4050 实证（classes9.dex）：
 *   com.tencent.mobileqq.activity.ForwardRecentActivity
 *     add2ForwardTargetList(ResultRecord)Z
 *     getForwardTargetKey(String,int)String
 *     refreshRightBtn()V
 * 做法：before 手动把 ResultRecord 塞进 mForwardTargetMap（key=getForwardTargetKey(uin,uinType)），
 *       刷新右侧按钮、同步 mSelectedAndSearchBar 与 mSearchFragment，然后 result=true 跳过原本的 9 人上限判断。
 * 任何一步失败则不设置 result，让 TIM 原生逻辑继续。
 */
object RemoveShareLimitHook {
    private const val ACTIVITY = "com.tencent.mobileqq.activity.ForwardRecentActivity"
    private const val RESULT = "com.tencent.mobileqq.selectmember.ResultRecord"
    @Volatile private var installed = false

    fun install(cl: ClassLoader) {
        if (!Config.removeShareLimit || installed) return
        val act = XposedHelpers.findClass(ACTIVITY, cl)
        val rec = XposedHelpers.findClass(RESULT, cl)
        XposedHelpers.findAndHookMethod(act, "add2ForwardTargetList", rec, object : XC_MethodHook() {
            override fun beforeHookedMethod(p: MethodHookParam) {
                try {
                    val self = p.thisObject ?: return
                    val record = p.args[0] ?: return
                    val uin = (XposedHelpers.getObjectField(record, "uin") as? String)
                        ?: (XposedHelpers.callMethod(record, "getUin") as? String) ?: return
                    val uinType = (XposedHelpers.callMethod(record, "getUinType") as? Number)?.toInt() ?: return
                    val key = XposedHelpers.callMethod(self, "getForwardTargetKey", uin, uinType) ?: return

                    @Suppress("UNCHECKED_CAST")
                    val map = XposedHelpers.getObjectField(self, "mForwardTargetMap") as? MutableMap<Any, Any?>
                        ?: return
                    val copy = runCatching { XposedHelpers.callMethod(record, "copyResultRecord", record) }.getOrNull() ?: record
                    map[key] = copy
                    XposedHelpers.callMethod(self, "refreshRightBtn")

                    val bar = runCatching { XposedHelpers.getObjectField(self, "mSelectedAndSearchBar") }.getOrNull()
                    if (bar != null) {
                        val m = bar.javaClass.declaredMethods.firstOrNull {
                            it.returnType == java.lang.Void.TYPE && it.parameterTypes.size == 2 &&
                                    it.parameterTypes[0] == List::class.java &&
                                    it.parameterTypes[1] == java.lang.Boolean.TYPE
                        }
                        m?.isAccessible = true
                        m?.invoke(bar, ArrayList(map.values), true)
                    }
                    val search = runCatching { XposedHelpers.getObjectField(self, "mSearchFragment") }.getOrNull()
                    if (search != null) {
                        val uins = map.values.mapNotNull {
                            if (it == null) null else runCatching { XposedHelpers.getObjectField(it, "uin") as? String }.getOrNull()
                        }
                        runCatching { XposedHelpers.callMethod(search, "setSelectedAndJoinedUins", ArrayList(uins), ArrayList(uins)) }
                    }
                    p.result = true
                    L.dbg("sharelimit: added $uin type=$uinType, map size=${map.size}")
                } catch (t: Throwable) {
                    L.dbg("sharelimit: fallback to original ($t)")
                }
            }
        })
        installed = true
        L.log("sharelimit: ForwardRecentActivity.add2ForwardTargetList 绕过 9 人上限已挂")
    }
}
