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
 *
 * v3.0（v2.9 实测防撤回无效后重写）：TIM 的撤回由 native 内核直接处理，等 Java
 *   onMsgRecall / getElements 再恢复已经太晚（日志里没有任何 recall: 触发）。
 *   改为在 MSF → native 的入口 IQQNTWrapperSession$CppProxy.onMsfPush(cmd, pb, extra) before：
 *     cmd == "trpc.msg.olpush.OlPushService.MsgPush" 时用最小 protobuf wire 解析
 *       MsgPush.message(1).content_head(2) → 读 type(1) / sub_type(2)
 *       群撤回 type=732, sub_type=17；C2C 撤回 type=528, sub_type=138
 *     命中就 setResult(null) 丢掉这条推送：native_onMsfPush 不执行，原消息不被删，
 *     也不需要事后伪造灰条/本地消息。旧快照/文案改写保留作兜底。
 */
object AntiRecallHook {

    private const val MSG_RECORD = "com.tencent.qqnt.kernel.nativeinterface.MsgRecord"
    private const val CPP_PROXY = "com.tencent.qqnt.kernel.nativeinterface.IQQNTWrapperSession\$CppProxy"
    private const val MAX_CACHE = 800
    private val recallDrops = java.util.concurrent.atomic.AtomicInteger(0)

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
        installMsfRecallBlock(cl)
    }

    // ---------------- v3.0 MSF 撤回推送拦截 ----------------

    /** 读取 varint，返回 (值, 新下标)；失败返回 null。 */
    private fun readVarint(data: ByteArray, start: Int, end: Int = data.size): Pair<Long, Int>? {
        var result = 0L
        var shift = 0
        var i = start
        while (i < end && shift < 64) {
            val b = data[i].toInt() and 0xFF
            result = result or ((b and 0x7F).toLong() shl shift)
            i++
            if ((b and 0x80) == 0) return result to i
            shift += 7
        }
        return null
    }

    /** 从 protobuf message bytes 中取第一个指定 field number 的 length-delimited 值。 */
    private fun protoBytesField(data: ByteArray, target: Int): ByteArray? {
        var i = 0
        try {
            while (i < data.size) {
                val (tag, i1) = readVarint(data, i) ?: return null
                i = i1
                val field = (tag ushr 3).toInt()
                val wire = (tag and 7L).toInt()
                when (wire) {
                    0 -> { // varint
                        val (_, ni) = readVarint(data, i) ?: return null
                        i = ni
                    }
                    1 -> i += 8
                    2 -> { // length-delimited
                        val (len, ni) = readVarint(data, i) ?: return null
                        val n = len.toInt()
                        if (n < 0 || ni + n > data.size) return null
                        if (field == target) return data.copyOfRange(ni, ni + n)
                        i = ni + n
                    }
                    5 -> i += 4
                    else -> return null
                }
            }
        } catch (_: Throwable) {
            return null
        }
        return null
    }

    private fun protoVarintField(data: ByteArray, target: Int): Long? {
        var i = 0
        try {
            while (i < data.size) {
                val (tag, i1) = readVarint(data, i) ?: return null
                i = i1
                val field = (tag ushr 3).toInt()
                val wire = (tag and 7L).toInt()
                when (wire) {
                    0 -> {
                        val (v, ni) = readVarint(data, i) ?: return null
                        if (field == target) return v
                        i = ni
                    }
                    1 -> i += 8
                    2 -> {
                        val (len, ni) = readVarint(data, i) ?: return null
                        i = ni + len.toInt()
                    }
                    5 -> i += 4
                    else -> return null
                }
            }
        } catch (_: Throwable) {
            return null
        }
        return null
    }

    /**
     * MsgPush { Message message = 1; }
     * Message { RoutingHead routing_head=1; ContentHead content_head=2; MessageBody body=3; }
     * ContentHead { uint32 type=1; optional uint32 sub_type=2; ... }
     */
    private fun parseRecallType(pb: ByteArray): Int {
        val message = protoBytesField(pb, 1) ?: return 0
        val head = protoBytesField(message, 2) ?: return 0
        val type = (protoVarintField(head, 1) ?: return 0).toInt()
        val subType = (protoVarintField(head, 2) ?: 0L).toInt()
        return when {
            type == 732 && subType == 17 -> 2   // group recall
            type == 528 && subType == 138 -> 1  // c2c recall
            else -> 0
        }
    }

    private fun installMsfRecallBlock(cl: ClassLoader) = L.safe("recall:msf") {
        val proxy = XposedHelpers.findClass(CPP_PROXY, cl)
        val m = proxy.declaredMethods.firstOrNull {
            it.name == "onMsfPush" && it.parameterTypes.size == 3 &&
                    it.parameterTypes[0] == String::class.java && it.parameterTypes[1] == ByteArray::class.java
        } ?: run {
            L.log("recall: MISS onMsfPush")
            return@safe
        }
        XposedBridge.hookMethod(m, object : XC_MethodHook() {
            override fun beforeHookedMethod(p: MethodHookParam) {
                try {
                    val cmd = p.args.getOrNull(0) as? String ?: return
                    if (cmd != "trpc.msg.olpush.OlPushService.MsgPush") return
                    val pb = p.args.getOrNull(1) as? ByteArray ?: return
                    val kind = parseRecallType(pb)
                    if (kind != 0) {
                        p.result = null
                        val n = recallDrops.incrementAndGet()
                        L.log("recall: BLOCKED ${if (kind == 2) "group" else "c2c"} recall MsgPush #$n（native 未收到）")
                    }
                } catch (t: Throwable) {
                    L.dbg("recall: msf parse error $t")
                }
            }
        })
        L.log("recall: onMsfPush 撤回推送拦截已挂（v3.0）")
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
