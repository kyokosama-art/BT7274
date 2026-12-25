package com.bt7274.hooks

import com.bt7274.Config
import com.bt7274.L
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.ConcurrentHashMap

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
    private val rankBeforeCalls = AtomicInteger(0)
    private val rankAfterCalls = AtomicInteger(0)
    private val patchFCalls = AtomicInteger(0)
    private val forceBindCalls = AtomicInteger(0)
    private val notifyCalls = AtomicInteger(0)
    private val notifiedMsgIds: MutableSet<Long> = ConcurrentHashMap.newKeySet()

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

        // E. v2.5：普通成员提前 return 的根因——强制 extDBInfo 两个群等级开关为 1
        installRankItemBypass(cl)

        // F. v2.6：普通成员 newRealLevel/realLevel=0 仍可能拿到空 f → 在 getTroopMemberLevelForAIO 返回后补头衔
        installPatchMemberLevelInfo(cl)

        // G. v2.6：TIM 初始绑定 Block 时 payloads=0 → z() 直接 false，主动调用 C(msgItem) 强制绑定
        installForceBind(cl)

        // H. v2.8：缓存命中路径 c.i() 设置完 N/M 后不会发 memberLevelUpdateEvent，导致先绑定的行漏刷新
        installRefreshAfterCacheUpdate(cl)

        if (n == 0) L.log("trooprank: MISS（一个灰度/显示方法都没命中）")
        else L.log("trooprank: 群成员等级/头衔开关已放行（$n 处）")
    }

    /**
     * v2.8：com.tencent.mobileqq.aio.msg.c.i(AIOMsgItem) 会：
     *   f = getMemberLevelInfo(item) → item.v1(f) (N)
     *   item.u1(c.d(item))            (M)
     *   cache.i(peerUid, senderUid, f)
     * 但缓存命中时它不发 sendMemberLevelUpdateEvent；异步取回才会由 AIONickBlockApiImpl$b 发。
     * 先绑定的行在 h() 时 M=null，forceBind 跳过；之后 c.i 补上 M 也没人通知 UI 重绑 → 头衔时有时无。
     * 这里 after c.i 时对每条消息（按 msgId 去重）调用 TIM 自己的
     * ITroopMemberLevelService.sendMemberLevelUpdateEvent(troopUin, memberUin, f)，
     * 触发 MsgItemRefreshBuisVM 的正常刷新流程（与异步回调走同一条路）。
     */
    private fun installRefreshAfterCacheUpdate(cl: ClassLoader) {
        L.safe("trooprank:refresh") {
            val msgC = XposedHelpers.findClass("com.tencent.mobileqq.aio.msg.c", cl)
            val itemCls = XposedHelpers.findClass(MSG_ITEM, cl)
            XposedHelpers.findAndHookMethod(msgC, "i", itemCls, object : XC_MethodHook() {
                override fun afterHookedMethod(p: MethodHookParam) {
                    try {
                        val item = p.args.getOrNull(0) ?: return
                        val f = runCatching { XposedHelpers.callMethod(item, "N") }.getOrNull() ?: return
                        if (f.javaClass.name != "com.tencent.qqnt.aio.nick.f") return
                        val rec = runCatching { XposedHelpers.callMethod(item, "getMsgRecord") }.getOrNull() ?: return
                        val troop = runCatching { XposedHelpers.getObjectField(rec, "peerUid") as? String }.getOrNull() ?: return
                        val member = runCatching { XposedHelpers.getObjectField(rec, "senderUid") as? String }.getOrNull() ?: return
                        val msgId = runCatching { (XposedHelpers.getObjectField(rec, "msgId") as? Number)?.toLong() }.getOrNull()
                            ?: System.identityHashCode(item).toLong()
                        if (!notifiedMsgIds.add(msgId)) return
                        val mqqCls = XposedHelpers.findClass("mqq.app.MobileQQ", cl)
                        val runtime = XposedHelpers.callStaticMethod(mqqCls, "peekAppRuntime") ?: return
                        val svcCls = XposedHelpers.findClass("com.tencent.mobileqq.troop.api.ITroopMemberLevelService", cl)
                        val svc = XposedHelpers.callMethod(runtime, "getRuntimeService", svcCls, "") ?: return
                        XposedHelpers.callMethod(svc, "sendMemberLevelUpdateEvent", troop, member, f)
                        if (notifyCalls.incrementAndGet() <= 8) {
                            L.log("trooprank: notify refresh after c.i msgId=$msgId f=${f.javaClass.simpleName}")
                        }
                    } catch (t: Throwable) {
                        L.dbg("trooprank: refresh after c.i error $t")
                    }
                }
            })
            L.log("trooprank: c.i 后补发 memberLevelUpdateEvent 已挂（每消息一次）")
        }
    }

    /**
     * v2.6：getTroopMemberLevelForAIO(TroopInfo, TroopMemberInfo) 返回的 f 若为普通成员空对象：
     *   rankId=0, realLevel=0, rankTitle="", isShowLevel=false, isShowRank=false
     * （普通成员 TroopMemberInfo.newRealLevel/realLevel 为 0 时 9 参方法仍提前 return）。
     * 这里补：优先 rankTitle=成员专属头衔 getSpecialTitleStr()；否则按成员 level/新等级生成 "LV{n}"；
     * 注意：TroopMemberInfo.level 在 TIM 4.1.0.4050 实测是 10315 这类内部值，不能当展示等级（v2.6 的 LV10315 即此 bug）；
     * v2.7 起只用 newRealLevel/realLevel 作为等级回退，均为 0 时显示“群成员”。
     * 置 rankId=302、isShowRank=true；rankColor 为空时补一组默认渐变。QQ 里普通成员头衔本质也是
     * rankTitle 文本 + 渐变底色，所以 TroopMemberLevelView2 会用 k()==true 的文本分支绘制出来。
     */
    private fun installPatchMemberLevelInfo(cl: ClassLoader) {
        L.safe("trooprank:patchf") {
            val service = XposedHelpers.findClass(SERVICE, cl)
            val m = service.declaredMethods.firstOrNull {
                it.name == "getTroopMemberLevelForAIO" && it.parameterTypes.size == 2 &&
                        it.returnType.name == "com.tencent.qqnt.aio.nick.f"
            } ?: run {
                L.log("trooprank: MISS getTroopMemberLevelForAIO")
                return@safe
            }
            XposedBridge.hookMethod(m, object : XC_MethodHook() {
                override fun afterHookedMethod(p: MethodHookParam) {
                    try {
                        val f = p.result ?: return
                        val title = runCatching { XposedHelpers.getObjectField(f, "c") as? String }.getOrNull() ?: ""
                        val showLevel = runCatching { XposedHelpers.getBooleanField(f, "f") }.getOrDefault(false)
                        val showRank = runCatching { XposedHelpers.getBooleanField(f, "g") }.getOrDefault(false)
                        if (title.isNotBlank() && (showLevel || showRank)) return

                        val member = p.args.getOrNull(1)
                        var newTitle = ""
                        var shownLevel = 0
                        var rawLevel = 0
                        if (member != null) {
                            newTitle = runCatching { XposedHelpers.callMethod(member, "getSpecialTitleStr") as? String }.getOrNull().orEmpty()
                            // 注意：TroopMemberInfo.level 在 TIM 里不是展示等级（实测为 10315 这类内部值），只用于诊断，不参与标题拼装。
                            rawLevel = runCatching { (XposedHelpers.getObjectField(member, "level") as? Number)?.toInt() }.getOrNull() ?: 0
                            shownLevel = runCatching { (XposedHelpers.getObjectField(member, "newRealLevel") as? Number)?.toInt() }.getOrNull() ?: 0
                            if (shownLevel <= 0) {
                                shownLevel = runCatching { (XposedHelpers.getObjectField(member, "realLevel") as? Number)?.toInt() }.getOrNull() ?: 0
                            }
                        }
                        if (newTitle.isBlank()) newTitle = if (shownLevel > 0) "LV$shownLevel" else "群成员"
                        runCatching { XposedHelpers.setObjectField(f, "c", newTitle) }
                        runCatching { XposedHelpers.setIntField(f, "a", 302) }
                        runCatching { XposedHelpers.setBooleanField(f, "g", true) }
                        if (title.isBlank()) {
                            // g0.a.d → f.d 渐变底色；有些空对象这里是空的
                            val colors = runCatching { XposedHelpers.getObjectField(f, "d") as? IntArray }.getOrNull()
                            if (colors == null || colors.isEmpty()) {
                                runCatching { XposedHelpers.setObjectField(f, "d", intArrayOf(0xFF5B8DEF.toInt(), 0xFF3F6FE0.toInt())) }
                            }
                        }
                        if (patchFCalls.incrementAndGet() <= 10) {
                            L.log("trooprank: patch empty f -> title=$newTitle shownLevel=$shownLevel rawLevel=$rawLevel showRank=true (member=${member?.javaClass?.simpleName})")
                        }
                    } catch (t: Throwable) {
                        L.dbg("trooprank: patchf error $t")
                    }
                }
            })
            L.log("trooprank: getTroopMemberLevelForAIO 返回后补普通成员头衔已挂")
        }
    }

    /**
     * v2.6：日志显示 TIM 初始绑定时 AIOTroopMemberLevelBlock.z 收到 payloads=0 → false，
     * h() 直接 return，永远不执行 C(msgItem)。这里在 h() after 主动调用 C(msgItem)，
     * 让 N()/M() 已有值的消息立即执行 A(f,e,mosaic) 显示；重复调用是幂等的。
     */
    private fun installForceBind(cl: ClassLoader) {
        L.safe("trooprank:forcebind") {
            val block = XposedHelpers.findClass(LEVEL_BLOCK, cl)
            val itemCls = XposedHelpers.findClass(MSG_ITEM, cl)
            XposedHelpers.findAndHookMethod(block, "h", itemCls, List::class.java, object : XC_MethodHook() {
                override fun afterHookedMethod(p: MethodHookParam) {
                    try {
                        val self = p.thisObject ?: return
                        val item = p.args.getOrNull(0) ?: return
                        val f = runCatching { XposedHelpers.callMethod(item, "N") }.getOrNull() ?: return
                        val e = runCatching { XposedHelpers.callMethod(item, "M") }.getOrNull() ?: return
                        val payloads = p.args.getOrNull(1) as? Collection<*>
                        runCatching { XposedHelpers.callMethod(self, "C", item) }
                        if (forceBindCalls.incrementAndGet() <= 10) {
                            L.log("trooprank: forceBind block.h after -> C(msgItem) payloads=${payloads?.size ?: -1} f=${f.javaClass.simpleName} e=${e.javaClass.simpleName}")
                        }
                    } catch (t: Throwable) {
                        L.dbg("trooprank: forcebind error $t")
                    }
                }
            })
            L.log("trooprank: AIOTroopMemberLevelBlock.h 强制绑定已挂（payloads 为空时主动 C）")
        }
    }

    /**
     * v2.5 新增：TIM 4.1.0.4050 的 TroopMemberLevelUtilsApiImpl.getTroopMemberRankItem(9 参)
     * 开头读取 TroopInfo.extDBInfo.cNewGroupRankUserFlag / cGroupRankUserFlag，写入 item.f / item.g；
     * 对普通成员（非群主/管理员）若 item.f、item.g 均为 false 就直接 return，
     * 只有群主/管理员会因后面的 rankId=300/301 特判而绕过早退，所以表现为“只有群主和管理员有头衔”。
     * 在 before 把 extDBInfo 的两个 byte 字段都置 1，普通成员即可继续执行：
     *   item.a = rankId / item.b = mappedLevel / getSelfSelectRankItem 或 getDefaultRankItem
     *   → getNewTroopLevelMap().get(level) 或 getRankTitleByLevelInConfig(level, config) 取等级头衔。
     */
    private fun installRankItemBypass(cl: ClassLoader) {
        L.safe("trooprank:rankitem") {
            val utils = XposedHelpers.findClass(UTILS, cl)
            val m = utils.declaredMethods.firstOrNull {
                it.name == "getTroopMemberRankItem" && it.parameterTypes.size == 9 &&
                        it.returnType.name == "com.tencent.mobileqq.troop.g0.a"
            } ?: run {
                L.log("trooprank: MISS getTroopMemberRankItem(9 params)")
                return@safe
            }
            XposedBridge.hookMethod(m, object : XC_MethodHook() {
                override fun beforeHookedMethod(p: MethodHookParam) {
                    try {
                        val troop = p.args.getOrNull(0) ?: return
                        val ext = XposedHelpers.getObjectField(troop, "extDBInfo") ?: return
                        val fNew = ext.javaClass.getDeclaredField("cNewGroupRankUserFlag")
                        val fOld = ext.javaClass.getDeclaredField("cGroupRankUserFlag")
                        fNew.isAccessible = true
                        fOld.isAccessible = true
                        val oldNew = fNew.getByte(ext)
                        val oldOld = fOld.getByte(ext)
                        if (oldNew != 1.toByte()) fNew.setByte(ext, 1.toByte())
                        if (oldOld != 1.toByte()) fOld.setByte(ext, 1.toByte())
                        if (rankBeforeCalls.incrementAndGet() <= 8) {
                            L.log("trooprank: rankItem flags cNew=$oldNew cOld=$oldOld -> 1/1")
                        }
                    } catch (t: Throwable) {
                        L.dbg("trooprank: rankItem before error $t")
                    }
                }

                override fun afterHookedMethod(p: MethodHookParam) {
                    if (rankAfterCalls.incrementAndGet() <= 8) {
                        try {
                            val item = p.result
                            if (item == null) {
                                L.log("trooprank: rankItem result=null")
                            } else {
                                val a = runCatching { XposedHelpers.getObjectField(item, "a") }.getOrNull()
                                val b = runCatching { XposedHelpers.getObjectField(item, "b") }.getOrNull()
                                val c = runCatching { XposedHelpers.getObjectField(item, "c") }.getOrNull()
                                val f = runCatching { XposedHelpers.getObjectField(item, "f") }.getOrNull()
                                val g = runCatching { XposedHelpers.getObjectField(item, "g") }.getOrNull()
                                L.log("trooprank: rankItem a=$a b=$b c=$c f=$f g=$g")
                            }
                        } catch (_: Throwable) {
                        }
                    }
                }
            })
            L.log("trooprank: getTroopMemberRankItem(9) extDBInfo 两个群等级开关 → 1 已挂")
        }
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
