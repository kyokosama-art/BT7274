package com.bt7274.hooks

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.MotionEvent
import android.view.View
import com.bt7274.Config
import com.bt7274.L
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
import org.json.JSONArray
import org.json.JSONObject

/**
 * ③ 卡片外链兜底 —— v1.3 真正实现（替换 v1.2 的“发现模式”占位）
 *
 * 数据来源（TIM 4.1.0.4050 反编译源码，com.tencent.qqnt.msg.a.b = ArkMsgModel）：
 *   字段 a=prompt b=app c=view d=bizsrc e=desc f=ver g=meta h=config
 *        i=appID j=sourceName k=actionData l=actionData_A m=sourceUrl n=text ...
 *   方法 d()/b()/f() 分别是 onTouch 日志里的 appName/bizID/bizSrc
 *   方法 m() 返回 meta JSON，k() 返回 sourceUrl，r() 返回整个模型重新序列化的 JSON
 *
 * 触发时机：AIOArkContentComponent$b.onTouch 返回 false（ArkAppView 没有消费这次触摸，
 * 例如该卡片对应的 Ark 应用包本地不存在/未初始化）。此时从 ArkMsgModel 的 meta/sourceUrl
 * 中提取 http(s) 跳转链接，交给系统浏览器打开，并把 onTouch 结果改为 true。
 *
 * 说明：Ark 自己成功处理点击时（返回 true）本模块不介入；Ark 引擎自身的 mqqapi/https 跳转
 * 仍走原逻辑。白名单放行由 ArkClickHook 负责。
 *
 * 字段名参考了 QAuxiliary 的 me.singleneuron.hook.decorator.MiniAppToStruckMsg：
 * QQ 小程序 meta.detail_1 用 qqdocurl / url，微信小程序 meta.miniapp 用 jumpUrl。见 NOTICE.md。
 */
object CardFallbackHook {

    private const val ARK_HANDLER =
        "com.tencent.mobileqq.aio.msglist.holder.component.ark.AIOArkContentComponent\$b"

    private val PREF_KEYS = listOf(
        "jumpUrl", "qqdocurl", "qqdocurl2", "sourceUrl", "openUrl", "shareUrl",
        "h5Url", "landingUrl", "url", "destUrl", "detailUrl", "mqqdocurl"
    )

    private val HTTP_URL = Regex("https?://[^\\s\"'<>\\\\]+")

    @Volatile private var installed = false

    fun install(cl: ClassLoader) {
        if (!Config.cardFallback || installed) return
        val c = runCatching { XposedHelpers.findClass(ARK_HANDLER, cl) }.getOrNull()
        if (c == null) {
            L.log("card: MISS $ARK_HANDLER")
            return
        }
        XposedHelpers.findAndHookMethod(c, "onTouch", View::class.java, MotionEvent::class.java,
            object : XC_MethodHook() {
                override fun afterHookedMethod(p: MethodHookParam) {
                    val handled = p.result as? Boolean ?: false
                    if (handled) return
                    L.safe("card:fallback") {
                        val url = extractUrl(p.thisObject)
                        if (url == null) {
                            L.dbg("card: Ark 未处理触摸，但 meta 中没有可用的 http(s) 链接")
                            return
                        }
                        L.log("card: Ark 未处理触摸，转系统浏览器 $url")
                        if (openInBrowser(p.thisObject, url)) p.result = true
                    }
                }
            })
        installed = true
        L.log("card: 外链兜底已挂载（onTouch 未被 Ark 消费时打开 meta 中的 http(s) 链接）")
    }

    private fun extractUrl(handler: Any?): String? {
        val model = runCatching { XposedHelpers.getObjectField(handler, "e") }.getOrNull() ?: return null
        val preferred = ArrayList<String>()
        val fallback = ArrayList<String>()

        // m() -> meta JSON
        val meta = runCatching { XposedHelpers.callMethod(model, "m") as? String }.getOrNull()
        if (!meta.isNullOrBlank()) collectFromJson(meta, preferred, fallback)

        // k() -> sourceUrl
        val src = runCatching { XposedHelpers.callMethod(model, "k") as? String }.getOrNull()
        if (!src.isNullOrBlank() && isHttp(src)) preferred.add(src)

        // r() -> 整个模型重新序列化后的 JSON
        val all = runCatching { XposedHelpers.callMethod(model, "r") as? String }.getOrNull()
        if (!all.isNullOrBlank()) collectFromJson(all, preferred, fallback)

        // 正则兜底：原始 JSON 文本里的 http(s) 链接
        val raw = (meta ?: "") + "\n" + (all ?: "")
        HTTP_URL.findAll(raw.replace("\\/", "/")).forEach { fallback.add(it.value) }

        return preferred.firstOrNull() ?: fallback.firstOrNull()
    }

    private fun isHttp(s: String): Boolean =
        s.startsWith("http://") || s.startsWith("https://")

    private fun collectFromJson(text: String, preferred: MutableList<String>, fallback: MutableList<String>) {
        val cleaned = text.replace("\\/", "/")
        try {
            walk(JSONObject(cleaned), preferred, fallback, 0)
        } catch (_: Throwable) {
            // 非对象 JSON 或截断：交给正则兜底
        }
    }

    private fun walk(
        obj: JSONObject,
        preferred: MutableList<String>,
        fallback: MutableList<String>,
        depth: Int
    ) {
        if (depth > 8) return
        for (k in PREF_KEYS) {
            val v = obj.optString(k, "")
            if (isHttp(v)) preferred.add(v)
        }
        val it = obj.keys()
        while (it.hasNext()) {
            val key = it.next()
            when (val v = obj.opt(key)) {
                is JSONObject -> walk(v, preferred, fallback, depth + 1)
                is JSONArray -> for (i in 0 until v.length()) {
                    when (val item = v.opt(i)) {
                        is JSONObject -> walk(item, preferred, fallback, depth + 1)
                        is String -> if (isHttp(item)) fallback.add(item)
                    }
                }
                is String -> if (isHttp(v) && !PREF_KEYS.contains(key)) fallback.add(v)
            }
        }
    }

    private fun openInBrowser(handler: Any?, url: String): Boolean {
        val ctx = resolveContext(handler) ?: return false
        return try {
            val i = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
            true
        } catch (t: Throwable) {
            L.log("card: 打开失败 $t")
            false
        }
    }

    private fun resolveContext(handler: Any?): Context? {
        // handler.d 是 AIOArkContentComponent（FrameworkVB），a1() 返回 Context
        runCatching {
            val outer = XposedHelpers.getObjectField(handler, "d")
            val c = XposedHelpers.callMethod(outer, "a1") as? Context
            if (c != null) return c
        }
        runCatching {
            val at = Class.forName("android.app.ActivityThread")
            val c = XposedHelpers.callStaticMethod(at, "currentApplication") as? Context
            if (c != null) return c
        }
        return null
    }
}
