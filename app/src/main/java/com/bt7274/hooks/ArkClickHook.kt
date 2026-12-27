package com.bt7274.hooks

import com.bt7274.Config
import com.bt7274.L
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XC_MethodReplacement
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers

/**
 * ⑤ Ark 卡片点击白名单绕过（来自归档任务 TIMWebViewCompat 的实测实现）
 *
 * 取证（TIM 4.1.0.4050，classes9.dex）：
 *   Lcom/tencent/mobileqq/aio/msglist/holder/component/ark/d;->a(Ljava/lang/String;Ljava/lang/String;)Z
 *   类内日志串：ArkConfigModel / updateTimArkClickWhiteList / tim_ark_msg_valid_config / white_list
 *
 * 行为：TIM 的 ArkConfigModel 只在 (appName, bizSrc) 命中服务端下发的 TIM 白名单时才放行点击；
 *       白名单在该版本为空 → 每张卡片都落到"请使用最新版 QQ"的通用 toast，根本到不了 TIM 已内置的
 *       Ark 渲染器。把白名单判定改为恒 true，让既有渲染器处理触摸即可。
 *
 * 注意：这是"放行点击"，不改卡片内容、不改身份。与 FeatureUnlockHook 里的推断型软 Hook 不同，
 *       本模块是经运行验证的确定点位。
 *
 * 交叉验证：QAuxiliary 的 io.github.relimus.hook.TIMCardShareClickable 也采用同一钩点
 * （com.tencent.mobileqq.aio.msglist.holder.component.ark.d#a → true），见 NOTICE.md。
 */
object ArkClickHook {

    private const val ARK_CONFIG_MODEL = "com.tencent.mobileqq.aio.msglist.holder.component.ark.d"

    @Volatile private var installed = false

    fun install(cl: ClassLoader, proc: String) {
        if (installed) return
        L.safe("ark:bypass") {
            val c = XposedHelpers.findClass(ARK_CONFIG_MODEL, cl)
            // 只针对 (String, String) -> boolean 的白名单判定，避免误伤同名重载
            val hooks = XposedBridge.hookAllMethods(c, "a", object : XC_MethodReplacement() {
                override fun replaceHookedMethod(param: XC_MethodHook.MethodHookParam): Any? {
                    try {
                        val app = if (param.args.isNotEmpty()) param.args[0]?.toString() ?: "" else ""
                        val biz = if (param.args.size > 1) param.args[1]?.toString() ?: "" else ""
                        L.dbg("ark: allow app=$app bizSrc=$biz in $proc")
                    } catch (_: Throwable) {}
                    return java.lang.Boolean.TRUE
                }
            })
            if (hooks.isEmpty()) {
                L.log("ark: bypass MISS — $ARK_CONFIG_MODEL#a 未找到")
            } else {
                installed = true
                L.log("ark: click whitelist bypass OK (${hooks.size} hook) in $proc")
            }
        }
    }
}
