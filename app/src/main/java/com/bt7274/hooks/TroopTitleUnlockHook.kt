package com.bt7274.hooks

import com.bt7274.Config
import com.bt7274.L
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.util.concurrent.atomic.AtomicInteger

/**
 * ㉜ 强制显示群成员等级 / 群头衔标识（QQ × TIM 差异对照，v2.3 → v2.4 加强）
 *
 * 逆向依据（TIM 4.1.0.4050 vs QQ 9.5.0.44475）：
 *  1. TIM 的 nick 块工厂 com.tencent.qqnt.aio.nick.d.a(Context,LinearLayout) 已注册
 *     AIOTroopMemberLevelBlock、AIOTroopMemberGradeLevelBlock、AIOTroopHonorNickBlock；不是缺类。
 *  2. 真正的显示链：
 *       AIOTroopMemberLevelBlock.h(msgItem,payloads) → z() 查 payload 里是否有 MEMBER_LEVEL_PAYLOAD
 *         → C(msgItem) → A(f=msgItem.N(), e=msgItem.M(), mosaic)
 *       AIOMsgItem.X0()：U = MemberLevelInfoCache.d(peerUid, senderUid)（当 chatType==2）
 *                       V = IAIOMsgItemExtApi.getMemberLevelDrawable(this) → aio.msg.c.d() → refresher.aa → handler refresher.z
 *       aio.msg.c.i(msgItem)：实际取数 = IAIONickBlockApi.getMemberLevelInfo(msgItem)
 *         → AIONickBlockApiImpl.getMemberLevelInfo()：
 *             chatType 检查 → findTroopInfo(peerUid) → isAllowDisplayInAIO(runtime,troopInfo,msgItem)
 *             → getTroopMemberFromCacheOrFetchAsync → getTroopMemberLevel(...)
 *  3. 差异/闸门：
 *       QQ  TroopMemberLevelUtilsApiImpl.isNewRealLevelGrayTroop(String)Z → 恒 true
 *       TIM 同方法 → getConfig().i(troopUin)（灰名单）
 *       TIM TroopMemberLevelServiceImpl.isNewRealLevelGrayTroop(String)Z → getConfig().i(troopUin)
 *       TIM TroopMemberLevelServiceImpl.isAllowDisplayInAIO(runtime,troopInfo,msgItem) 会遍历
 *           mFilterList：AnonymousFilter / SpecialAccountFilter / RobotFilter / SwitchFilter，
 *           任一返回 false 就 return false；SwitchFilter 里就调用 isNewRealLevelGrayTroop(peerUid)，
 *           另外还看 cGroupRankUserFlag/cNewGroupRankUserFlag、是否群主/管理员、SimpleUI 等。
 *       QQ 也有同一个 isAllowDisplayInAIO + 同样过滤器，但 QQ 的 SwitchFilter 走的是恒 true 的路径。
 *
 * v2.4 做法：
 *   A. 直接 after 强制 TroopMemberLevelServiceImpl.isAllowDisplayInAIO(...)Z → true（绕过全部过滤器，最关键）
 *   B. after 强制 TroopMemberLevelServiceImpl / TroopMemberLevelUtilsApiImpl.isNewRealLevelGrayTroop → true
 *   C. after 强制 TroopMemberLevelConfig.i(String)Z → true（兜底直接调 config 的路径）
 *   D. 诊断（每处只打前 8 次，避免刷屏）：记录 isAllowDisplayInAIO 原始返回值、
 *      AIONickBlockApiImpl.getMemberLevelInfo 的返回对象（null？）、AIOMsgItem.X0 后的 N()/M()、
 *      AIOTroopMemberLevelBlock.z() 的返回值与 payload 数量。
 *
 * 说明：解除客户端过滤后，服务端是否给该群/该成员下发等级、专属头衔数据仍取决于腾讯。
 * 许可：AGPL-3.0；方法定位与差异为 BT7274 自行逆向，未复制 QAuxiliary 代码。
 */
object TroopTitleUnlockHook {
    private const val SERVICE = "com.tencent.mobileqq.troop.api.impl.TroopMemberLevelServiceImpl"
    private const val UTILS = "com.tencent.mobileqq.troop.memberlevel.api.impl.TroopMemberLevelUtilsApiImpl"
    private const val CONFIG = "com.tencent.mobileqq.troop.memberlevel.api.b"
    private const val NICK_API_IMPL = "com.tencent.qqnt.aio.nick.api.impl.AIONickBlockApiImpl"
    private const val MSG_ITEM = "com.tencent.mobileqq.aio.msg.AIOMsgItem"
    private const val LEVEL_BLOCK = "com.tencent.qqnt.aio.nick.memberlevel.AIOTroopMemberLevelBlock"

    private val allowCalls = AtomicInteger(0)
    private val infoCalls = AtomicInteger(0)
    private val initCalls = AtomicInteger(0)
    private val blockCalls = AtomicInteger(0)

    @Volatile private var installed = false

    fun install(cl: ClassLoader) {
        if (!Config.unlockTroopTitles || installed) return
        installed = true
        var n = 0

        n += hookGrayMethod(cl, SERVICE, "isNewRealLevelGrayTroop")
        n += hookGrayMethod(cl, UTILS, "isNewRealLevelGrayTroop")

        L.safe("trooprank:config") {
            val c = XposedHelpers.findClass(CONFIG, cl)
            val m = c.declaredMethods.firstOrNull {
                it.name == "i" && it.returnType == java.lang.Boolean.TYPE &&
                        it.parameterTypes.size == 1 && it.parameterTypes[0] == String::class.java
            }
            if (m != null) {
                XposedBridge.hookMethod(m, object : XC_MethodHook() {
                    override fun afterHookedMethod(p: MethodHookParam) {
                        p.result = true
                    }
                })
                n++
                L.log("trooprank: TroopMemberLevelConfig.i(String) → true")
            }
        }

        // A. 最直接：绕过 isAllowDisplayInAIO 的全部过滤器
        L.safe("trooprank:allow") {
            val c = XposedHelpers.findClass(SERVICE, cl)
            val m = c.declaredMethods.firstOrNull {
                it.name == "isAllowDisplayInAIO" && it.returnType == java.lang.Boolean.TYPE && it.parameterTypes.size == 3
            }
            if (m != null) {
                XposedBridge.hookMethod(m, object : XC_MethodHook() {
                    override fun afterHookedMethod(p: MethodHookParam) {
                        val old = p.result
                        p.result = true
                        if (allowCalls.incrementAndGet() <= 8) {
                            L.log("trooprank: isAllowDisplayInAIO original=$old -> true")
                        }
                    }
                })
                n++
                L.log("trooprank: TroopMemberLevelServiceImpl.isAllowDisplayInAIO → true 已挂（绕过全部过滤器）")
            } else {
                L.log("trooprank: MISS isAllowDisplayInAIO")
            }
        }

        installDiagnostics(cl)

        if (n == 0) L.log("trooprank: MISS（一个灰度/显示方法都没命中）")
        else L.log("trooprank: 群成员等级/头衔开关已放行（$n 处）")
    }

    /** D. 只读诊断：每处最多 8 行，不改逻辑（除 isAllowDisplayInAIO 已在上面强制放行） */
    private fun installDiagnostics(cl: ClassLoader) {
        L.safe("trooprank:diag-info") {
            val c = XposedHelpers.findClass(NICK_API_IMPL, cl)
            val itemCls = XposedHelpers.findClass(MSG_ITEM, cl)
            XposedHelpers.findAndHookMethod(c, "getMemberLevelInfo", itemCls, object : XC_MethodHook() {
                override fun afterHookedMethod(p: MethodHookParam) {
                    if (infoCalls.incrementAndGet() <= 8) {
                        val r = p.result
                        L.log("trooprank: getMemberLevelInfo -> ${r?.javaClass?.simpleName ?: "null"} ${r ?: ""}")
                    }
                }
            })
        }
        L.safe("trooprank:diag-x0") {
            val c = XposedHelpers.findClass(MSG_ITEM, cl)
            XposedHelpers.findAndHookMethod(c, "X0", object : XC_MethodHook() {
                override fun afterHookedMethod(p: MethodHookParam) {
                    if (initCalls.incrementAndGet() <= 8) {
                        val self = p.thisObject
                        val f = runCatching { XposedHelpers.callMethod(self, "N") }.getOrNull()
                        val e = runCatching { XposedHelpers.callMethod(self, "M") }.getOrNull()
                        L.log("trooprank: AIOMsgItem.X0 -> N=${f?.javaClass?.simpleName ?: "null"} M=${e?.javaClass?.simpleName ?: "null"}")
                    }
                }
            })
        }
        L.safe("trooprank:diag-block") {
            val c = XposedHelpers.findClass(LEVEL_BLOCK, cl)
            val itemCls = XposedHelpers.findClass(MSG_ITEM, cl)
            XposedHelpers.findAndHookMethod(c, "z", itemCls, List::class.java, object : XC_MethodHook() {
                override fun afterHookedMethod(p: MethodHookParam) {
                    if (blockCalls.incrementAndGet() <= 8) {
                        val payloads = p.args.getOrNull(1) as? Collection<*>
                        L.log("trooprank: AIOTroopMemberLevelBlock.z -> ${p.result} payloads=${payloads?.size ?: -1}")
                    }
                }
            })
        }
    }

    private fun hookGrayMethod(cl: ClassLoader, className: String, methodName: String): Int {
        var cnt = 0
        L.safe("trooprank") {
            val c = XposedHelpers.findClass(className, cl)
            for (m in c.declaredMethods) {
                if (m.name == methodName && m.returnType == java.lang.Boolean.TYPE && m.parameterTypes.size == 1) {
                    XposedBridge.hookMethod(m, object : XC_MethodHook() {
                        override fun afterHookedMethod(p: MethodHookParam) {
                            p.result = true
                        }
                    })
                    cnt++
                    L.log("trooprank: ${c.simpleName}.$methodName → true")
                }
            }
        }
        return cnt
    }
}
