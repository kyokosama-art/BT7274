package com.bt7274.hooks

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.util.Base64
import com.bt7274.Config
import com.bt7274.L
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge

/**
 * ㉑ 小程序分享转链接（发送侧）— 移植自 QAuxiliary me.singleneuron.hook.NoApplet
 * + me.singleneuron.util.NoAppletUtil（原作者 Alcatraz323 / noapplet）。
 * 许可：AGPL-3.0 + QAuxiliary 通用许可协议 v2，见 NOTICE.md。
 *
 * Hook Activity.getIntent after：只处理 JumpActivity。
 *  - mqqapi://share/to_fri?...：title / description / url 是 Base64 查询参数，解码后组装成
 *    “标题\n描述\n链接”的 ACTION_SEND text/plain Intent，替代原来的小程序/卡片分享。
 *  - 含 mini_program 的 scheme：去掉 mini_program* 参数，并把 req_type 改成 Base64("MQ")=="MQ=="。
 *
 * TIM 4.1.0.4050 核实：字符串 JumpActivity（20 个 dex）、mini_program（14 个 dex）存在；
 * mqqapi://share/to_fri 字面量未直接搜到（可能由 SDK 拼接），真机需验证。
 */
object NoAppletHook {

    @Volatile private var installed = false

    fun install() {
        if (!Config.noApplet || installed) return
        installed = true
        XposedBridge.hookAllMethods(Activity::class.java, "getIntent", object : XC_MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                try {
                    val self = p.thisObject ?: return
                    if (self.javaClass.simpleName != "JumpActivity") return
                    val origin = p.result as? Intent ?: return
                    val originUri: Uri = origin.data ?: return
                    val schemeUri = originUri.toString()

                    if (schemeUri.contains("mqqapi://share/to_fri")) {
                        val title = decode(originUri.getQueryParameter("title"))
                        val desc = decode(originUri.getQueryParameter("description"))
                        val url = decode(originUri.getQueryParameter("url"))
                        val sb = StringBuilder()
                        if (!title.isNullOrBlank()) sb.append(title).append('\n')
                        if (!desc.isNullOrBlank()) sb.append(desc).append('\n')
                        if (!url.isNullOrBlank()) sb.append(url).append('\n')
                        val shareText = sb.toString()
                        if (shareText.isNotBlank()) {
                            p.result = Intent(origin).apply {
                                data = null
                                component = null
                                action = Intent.ACTION_SEND
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, shareText)
                            }
                            L.log("noapplet: share/to_fri -> text/plain (${shareText.length} chars)")
                        }
                    } else if (schemeUri.contains("mini_program")) {
                        val processed = schemeUri.replace(Regex("(mini_program.*?)=([^&]*)&"), "")
                        val newScheme = processed.replace(Regex("(req_type=[^&]*)"), "req_type=MQ==")
                        p.result = Intent(origin).apply {
                            data = Uri.parse(newScheme)
                            component = null
                        }
                        L.log("noapplet: mini_program scheme rewritten")
                    }
                } catch (t: Throwable) {
                    L.dbg("noapplet: error $t")
                }
            }
        })
        L.log("noapplet: 发送侧小程序分享转链接已挂（Activity.getIntent / JumpActivity）")
    }

    private fun decode(value: String?): String? {
        if (value.isNullOrEmpty()) return null
        return runCatching {
            String(Base64.decode(value.replace(' ', '+'), Base64.DEFAULT), Charsets.UTF_8)
        }.getOrNull()
    }
}
