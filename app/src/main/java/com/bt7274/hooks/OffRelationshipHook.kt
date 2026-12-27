package com.bt7274.hooks

import android.view.View
import android.view.ViewGroup
import com.bt7274.Config
import com.bt7274.L
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers

/**
 * ㉙ 精简陌生人资料卡“你们的关系”标识 — 移植自 QAuxiliary top.linl.hook.OffRelationshipIdentification。
 * 许可：AGPL-3.0 + QAuxiliary 通用许可协议 v2，见 NOTICE.md。
 *
 * TIM 4.1.0.4050 实证：com.tencent.mobileqq.profilecard.component.ProfileInStepComponent 与
 * com.tencent.mobileqq.profilecard.data.ProfileCardInfo 存在。
 * 做法：onDataUpdate(ProfileCardInfo) after → 找 this 里类型为 RFWCardListView 的字段（取不到则按名字含 RecyclerView 回退），
 *      取其 parent（ViewGroup），把 parent 的所有子 View 与 parent 自身设为 GONE。
 */
object OffRelationshipHook {
    private const val COMPONENT = "com.tencent.mobileqq.profilecard.component.ProfileInStepComponent"
    private const val CARD_INFO = "com.tencent.mobileqq.profilecard.data.ProfileCardInfo"
    private const val RFW_LIST = "com.tencent.biz.richframework.widget.listview.card.RFWCardListView"
    @Volatile private var installed = false

    fun install(cl: ClassLoader) {
        if (!Config.offRelationship || installed) return
        val comp = XposedHelpers.findClass(COMPONENT, cl)
        val info = XposedHelpers.findClass(CARD_INFO, cl)
        XposedHelpers.findAndHookMethod(comp, "onDataUpdate", info, object : XC_MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                try {
                    val self = p.thisObject ?: return
                    val fields = self.javaClass.declaredFields
                    val f = fields.firstOrNull { it.type.name == RFW_LIST }
                        ?: fields.firstOrNull { android.view.View::class.java.isAssignableFrom(it.type) }
                        ?: return
                    f.isAccessible = true
                    val recycler = f.get(self) ?: return
                    val parent = runCatching { recycler.javaClass.getMethod("getParent").invoke(recycler) }.getOrNull() as? ViewGroup ?: return
                    for (i in 0 until parent.childCount) {
                        val child = parent.getChildAt(i)
                        if (child.visibility != View.GONE) child.visibility = View.GONE
                    }
                    if (parent.visibility != View.GONE) parent.visibility = View.GONE
                } catch (t: Throwable) {
                    L.dbg("offrelation: $t")
                }
            }
        })
        installed = true
        L.log("offrelation: ProfileInStepComponent.onDataUpdate 后隐藏关系标识已挂")
    }
}
