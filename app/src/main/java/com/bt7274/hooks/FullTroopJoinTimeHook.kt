package com.bt7274.hooks

import android.content.Context
import android.text.format.DateFormat
import com.bt7274.Config
import com.bt7274.L
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers

/**
 * ㉚ 显示完整群成员入群时间 — 移植自 QAuxiliary com.xiaoniu.hook.FullTroopMemberJoinTime。
 * 许可：AGPL-3.0 + QAuxiliary 通用许可协议 v2，见 NOTICE.md。
 * 原 QAux 仅对 QQ 开放（isQQ()）；TIM 4.1.0.4050 实测同一方法存在：
 *   classes23.dex: com.tencent.mobileqq.profilecard.component.troop.ElegantProfileTroopMemInfoComponent
 *                    .getTroopMemeJoinTime(Context, ProfileCardInfo)String
 * 做法：after 若结果是“xxxx年加入该群”（缺月日），从 ProfileCardInfo.troopMemberCard.joinTime（秒）取时间，
 *      用 DateFormat 输出 “yyyy年MM月dd日加入该群”。
 */
object FullTroopJoinTimeHook {
    private const val COMPONENT = "com.tencent.mobileqq.profilecard.component.troop.ElegantProfileTroopMemInfoComponent"
    private const val CARD_INFO = "com.tencent.mobileqq.profilecard.data.ProfileCardInfo"
    @Volatile private var installed = false

    fun install(cl: ClassLoader) {
        if (!Config.fullTroopJoinTime || installed) return
        val comp = XposedHelpers.findClass(COMPONENT, cl)
        val info = XposedHelpers.findClass(CARD_INFO, cl)
        XposedHelpers.findAndHookMethod(comp, "getTroopMemeJoinTime", Context::class.java, info,
            object : XC_MethodHook() {
                override fun afterHookedMethod(p: MethodHookParam) {
                    try {
                        val s = p.result as? String ?: return
                        if (!s.endsWith("年加入该群")) return
                        val cardInfo = p.args[1] ?: return
                        val memberCard = XposedHelpers.getObjectField(cardInfo, "troopMemberCard") ?: return
                        val joinTime = (XposedHelpers.getObjectField(memberCard, "joinTime") as? Number)?.toLong() ?: return
                        p.result = DateFormat.format("yyyy年MM月dd日加入该群", joinTime * 1000L).toString()
                    } catch (t: Throwable) {
                        L.dbg("troopjointime: $t")
                    }
                }
            })
        installed = true
        L.log("troopjointime: ElegantProfileTroopMemInfoComponent.getTroopMemeJoinTime 精确到日已挂")
    }
}
