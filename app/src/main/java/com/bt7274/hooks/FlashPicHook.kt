package com.bt7274.hooks

import com.bt7274.Config
import com.bt7274.L
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers

/**
 * ⑲ 以图片方式打开闪照 — 移植自 QAuxiliary cc.ioctl.hook.msg.FlashPicHook 的 NT / TIM≥4.0.95 分支
 * （AGPL-3.0 + QAuxiliary 通用许可协议 v2，见 NOTICE.md）。
 *
 * QAuxiliary 原实现（NT 分支）：
 *   AIOMsgItem.getMsgRecord() after → MsgRecord.getSubMsgType()；若 (subMsgType & 8192) != 0，
 *   NT_remember(msgRecord) 并把 MsgRecord.subMsgType 改为 subMsgType & ~8192。
 * 闪照位：SubMsgType 8194(0x2002)→去掉 8192 后为 2；12288(0x3000)→去掉后为 4096。
 * BT7274 只移植“清位”部分（NT_remember 是 QAuxiliary 其它未移植钩子用的标记，这里无需）。
 *
 * TIM 4.1.0.4050 实证：
 *   classes2.dex: Lcom/tencent/mobileqq/aio/msg/AIOMsgItem;->getMsgRecord()Lcom/tencent/qqnt/kernel/nativeinterface/MsgRecord; 存在
 *   MsgRecord.subMsgType:I 字段存在（此前已 dump）。
 */
object FlashPicHook {
    private const val AIO_MSG_ITEM = "com.tencent.mobileqq.aio.msg.AIOMsgItem"
    private const val FLASH_BIT = 8192
    @Volatile private var installed = false

    fun install(cl: ClassLoader) {
        if (!Config.flashPicAsImage || installed) return
        val c = XposedHelpers.findClass(AIO_MSG_ITEM, cl)
        XposedHelpers.findAndHookMethod(c, "getMsgRecord", object : XC_MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                val rec = p.result ?: return
                try {
                    val sub = XposedHelpers.getIntField(rec, "subMsgType")
                    if ((sub and FLASH_BIT) != 0) {
                        XposedHelpers.setIntField(rec, "subMsgType", sub and FLASH_BIT.inv())
                        L.dbg("flashpic: cleared bit 8192, subMsgType $sub -> ${sub and FLASH_BIT.inv()}")
                    }
                } catch (_: Throwable) {
                }
            }
        })
        installed = true
        L.log("flashpic: AIOMsgItem.getMsgRecord 清闪照位 8192 已挂")
    }
}
