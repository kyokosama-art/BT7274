package com.bt7274.hooks

import android.content.res.Resources
import com.bt7274.Config
import com.bt7274.L
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers

/**
 * ④ 消息防撤回（NT 底座 + 经典层兼容）—— v1.3 重写
 *
 * 取证：
 *   IKernelMsgListener.onMsgRecall(ILjava/lang/String;J)V    native → Java 通知
 *   MsgServiceImpl.deleteRecallMsg / deleteRecallMsgForLocal 删除/落库
 *   MsgRecord{ msgType, elements, msgId, peerUid }           唯一稳定的读写面
 *   QQMessageFacade.S1(ArrayList<RevokeMsgInfo>, boolean)    经典层汇合点
 *
 * v1.3 修复 v1.2 的三个问题：
 *   1. 旧逻辑只在 elements 条数变化时恢复。文字消息撤回是 1 个 TextElement 被替换成 1 个
 *      RevokeElement/GrayTipElement，条数不变 → 永远不触发。现在比较**元素类型序列**，
 *      并识别"撤回态"元素（类名含 Revoke/GrayTip）。
 *   2. install() 之前被 Application.onCreate 与直接调用各装一次，所有 Hook 重复。加 installed 幂等保护。
 *   3. 灰条字符串改写收窄到"短、含撤回、含消息/一条"的资源串，避免影响无关文案。
 */
object AntiRecallHook {

    private const val MSG_RECORD = "com.tencent.qqnt.kernel.nativeinterface.MsgRecord"
    private const val MAX_CACHE = 800

    @Volatile private var installed = false

    /** msgId -> 首次见到的原始元素快照 */
    private val snapshots = object : LinkedHashMap<Long, Snapshot>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, Snapshot>?): Boolean =
            size > MAX_CACHE
    }

    private class Snapshot(
        val elements: ArrayList<Any>,
        val types: List<String>,
        val msgType: Int
    )

    @Synchronized
    fun install(cl: ClassLoader) {
        if (installed) {
            L.dbg("recall: already installed, skip duplicate")
            return
        }
        installed = true
        if (Config.keepRecallContent) installElements(cl)
        if (Config.recallTipRewrite) installTipRewrite(cl)
        installClassicRevoke(cl)
        installListener(cl)
    }

    private fun typeNames(list: List<*>): List<String> =
        list.map { it?.javaClass?.name ?: "null" }

    private fun isRevokeLike(types: List<String>): Boolean =
        types.any { it.contains("Revoke", ignoreCase = true) || it.contains("GrayTip", ignoreCase = true) }

    private fun installElements(cl: ClassLoader) = L.safe("recall:elements") {
        val c = XposedHelpers.findClass(MSG_RECORD, cl)
        XposedHelpers.findAndHookMethod(c, "getElements", object : XC_MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                try {
                    val self = p.thisObject ?: return
                    val msgId = XposedHelpers.getLongField(self, "msgId")
                    val current = p.result as? ArrayList<*> ?: return
                    if (current.isEmpty()) return
                    val currentTypes = typeNames(current)

                    val snap = snapshots[msgId]
                    if (snap == null) {
                        // 首次见到已是撤回态（例如打开聊天前就已撤回）：没有原文可存，跳过
                        if (isRevokeLike(currentTypes)) return
                        val copy = ArrayList<Any>(current.size)
                        for (e in current) if (e != null) copy.add(e)
                        val msgType = runCatching { XposedHelpers.getIntField(self, "msgType") }.getOrDefault(0)
                        snapshots[msgId] = Snapshot(copy, currentTypes, msgType)
                        return
                    }

                    val replaced = isRevokeLike(currentTypes) || snap.types != currentTypes
                    if (replaced) {
                        p.result = ArrayList(snap.elements)
                        runCatching { XposedHelpers.setIntField(self, "msgType", snap.msgType) }
                        L.dbg("recall: restore msgId=$msgId types=${snap.types} -> $currentTypes")
                    }
                } catch (t: Throwable) {
                    L.dbg("recall: elements hook error: $t")
                }
            }
        })
        L.log("recall: MsgRecord.getElements 类型序列恢复钩子已挂")
    }

    /**
     * 经典层汇合点（TIM 4.1 仍保留）：
     *   QQMessageFacade.S1(ArrayList<RevokeMsgInfo>, boolean)
     *   RevokeMsgInfo{ f117929f=frienduin, f117931h=msguid, t=showGrayTips, u=wordingId, v=wording }
     * 统一改写灰条文案并记录被撤回的 (peer, msguid)。
     */
    private fun installClassicRevoke(cl: ClassLoader) = L.safe("recall:classic") {
        val facade = XposedHelpers.findClass("com.tencent.imcore.message.QQMessageFacade", cl)
        XposedHelpers.findAndHookMethod(facade, "S1", ArrayList::class.java,
            java.lang.Boolean.TYPE, object : XC_MethodHook() {
                override fun beforeHookedMethod(p: MethodHookParam) {
                    val list = p.args[0] as? ArrayList<*> ?: return
                    if (list.isEmpty()) return

                    // 策略来自 QAuxiliary RevokeMsgHook.initOnce() 的 legacy hook：
                    //   hookBefore → param.setResult(null) 跳过原撤回处理器，然后 list.clear()。
                    // BT7274 以 AGPL-3.0 + QAuxiliary 通用许可协议使用该实现，见 NOTICE.md。
                    if (Config.keepRecallContent && Config.blockLegacyRevoke) {
                        p.result = null
                        for (o in list) {
                            if (o == null) continue
                            L.safe("recall:classic-item") {
                                val peer = XposedHelpers.getObjectField(o, "f117929f") as? String
                                val msguid = XposedHelpers.getLongField(o, "f117931h")
                                L.dbg("recall: legacy revoke blocked peer=$peer msguid=$msguid")
                            }
                        }
                        val n = list.size
                        list.clear()
                        L.dbg("recall: legacy S1 blocked and list cleared ($n item)")
                        return
                    }

                    for (o in list) {
                        if (o == null) continue
                        L.safe("recall:classic-item") {
                            val peer = XposedHelpers.getObjectField(o, "f117929f") as? String
                            val msguid = XposedHelpers.getLongField(o, "f117931h")
                            L.dbg("recall: classic revoke peer=$peer msguid=$msguid")
                            if (Config.recallTipRewrite) {
                                XposedHelpers.setObjectField(o, "v", "对方尝试撤回此消息")
                                XposedHelpers.setBooleanField(o, "t", true)
                            }
                        }
                    }
                }
            })
        L.log("recall: QQMessageFacade.S1 已挂（经典层阻断 + 文案改写）")
    }

    /** 仅做日志/即时感知，不依赖它来恢复内容 */
    private fun installListener(cl: ClassLoader) = L.safe("recall:listener") {
        val lc = XposedHelpers.findClass("com.tencent.qqnt.kernel.api.impl.MsgService\$b", cl)
        XposedHelpers.findAndHookMethod(lc, "onMsgRecall", Int::class.javaPrimitiveType,
            String::class.java, Long::class.javaPrimitiveType, object : XC_MethodHook() {
                override fun beforeHookedMethod(p: MethodHookParam) {
                    val peer = p.args[1] as? String
                    val msgId = p.args[2] as? Long ?: return
                    L.dbg("recall: onMsgRecall msgId=$msgId peer=$peer cached=${snapshots.containsKey(msgId)}")
                }
            })
        L.log("recall: onMsgRecall 监听已挂")
    }

    /** 灰条文案：只改写"短、含撤回、含消息/一条"的资源串 */
    private fun installTipRewrite(cl: ClassLoader) = L.safe("recall:tip") {
        XposedBridge.hookAllMethods(Resources::class.java, "getString", object : XC_MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                val s = p.result as? String ?: return
                if (s.length < 40 && s.contains("撤回") && (s.contains("消息") || s.contains("一条"))) {
                    if (s != "对方尝试撤回此消息") {
                        p.result = "对方尝试撤回此消息"
                        L.dbg("recall: tip rewritten <- $s")
                    }
                }
            }
        })
        L.log("recall: 灰条文案已改写")
    }
}
