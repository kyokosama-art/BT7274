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
import org.json.JSONObject

/**
 * ⑳ 小程序 → 文本链接 / 系统浏览器（v2.0）
 *
 * 两个独立能力：
 *  A. 接收侧转换（Config.miniAppToLink）：TIM 读取消息元素时，若 Ark 卡片是 QQ/微信小程序
 *     （JSON.app 含 com.tencent.miniapp）且不是游戏小程序，就把 Ark 元素替换成一个文本消息
 *     “prompt\nhttps://...”，不再显示为小程序卡片。
 *     字段口径参考 QAuxiliary me.singleneuron.hook.decorator.MiniAppToStruckMsg：
 *       QQ 小程序   meta.detail_1.qqdocurl / meta.detail_1.url
 *       微信小程序  meta.miniapp.jumpUrl
 *     只有 http(s) 链接才转换；mqqapi:// 等内部 scheme 保持原样。
 *  B. 点击侧兜底（Config.miniAppBrowser）：对未被转换的小程序卡片（例如模块后开启、或转换失败），
 *     在 AIOArkContentComponent$b.onTouch 的 ACTION_UP 时从 ArkMsgModel 的 meta 取 http(s) 链接，
 *     直接用系统浏览器打开并吞掉本次触摸；游戏小程序不拦截。
 *
 * 游戏小程序判定（保守）：app/view 含 game/minigame，prompt 含“小游戏”，
 * meta 中存在 game/minigame 对象，或原始 JSON 含 "game"/"minigame"/"mini_game"/"isGame"/"gameType" 键。
 *
 * TIM 4.1.0.4050 实证：
 *   MsgRecord.getElements() 直接 return this.elements（原地替换有效）
 *   MsgElement 有 public 无参构造，字段 arkElement / textElement
 *   ArkElement.bytesData:Ljava/lang/String;  TextElement.content:Ljava/lang/String;
 *   AIOArkContentComponent$b#onTouch(View,MotionEvent) 与 ArkMsgModel(com.tencent.qqnt.msg.a.b) 已用于 ArkClickHook/CardFallbackHook
 *
 * 许可：AGPL-3.0 + QAuxiliary 通用许可协议 v2，见 NOTICE.md。
 */
object MiniAppHook {

    private const val MSG_RECORD = "com.tencent.qqnt.kernel.nativeinterface.MsgRecord"
    private const val MSG_ELEMENT = "com.tencent.qqnt.kernel.nativeinterface.MsgElement"
    private const val TEXT_ELEMENT = "com.tencent.qqnt.kernel.nativeinterface.TextElement"
    private const val ARK_HANDLER = "com.tencent.mobileqq.aio.msglist.holder.component.ark.AIOArkContentComponent\$b"

    private val URL_KEYS = listOf("qqdocurl", "jumpUrl", "url", "sourceUrl", "openUrl", "h5Url", "landingUrl")
    private val GAME_KEY_RE = Regex("\"(?:game|minigame|mini_game|isGame|gameType)\"\\s*:")

    @Volatile private var installed = false

    fun install(cl: ClassLoader) {
        if (installed) return
        installed = true
        if (Config.miniAppToLink) L.safe("miniapp:convert") { installConvert(cl) }
        if (Config.miniAppBrowser) L.safe("miniapp:browser") { installClick(cl) }
    }

    // ---------------- A. 接收侧：小程序卡片 → 文本链接 ----------------

    private fun installConvert(cl: ClassLoader) = L.safe("miniapp:convert-hook") {
        val recordCls = XposedHelpers.findClass(MSG_RECORD, cl)

        XposedHelpers.findAndHookMethod(recordCls, "getElements", object : XC_MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                try {
                    val rec = p.thisObject ?: return
                    val list = p.result as? ArrayList<*> ?: return
                    convertRecord(rec, list)
                } catch (t: Throwable) {
                    L.dbg("miniapp: convert error: $t")
                }
            }
        })

        // 关键时机：LMsgListUtil.f(MsgRecord, boolean) 是 createMsgItemByType 的私有实现，
        // 在 AIOMsgItem 构造之前把 MsgRecord 改成文本，后续 holder 才会按文本类型选择；
        // 只在 getElements 里改的话，AIOMsgItem 已按原 Ark/未知类型建好，刷新后仍落到 AIOUnsuportContentComponent。
        L.safe("miniapp:create-item") {
            val util = XposedHelpers.findClass("MsgListUtil", cl)
            val m = util.declaredMethods.firstOrNull {
                it.name == "f" && it.parameterTypes.size == 2 &&
                        it.parameterTypes[0].name == MSG_RECORD &&
                        it.returnType.name == "com.tencent.mobileqq.aio.msg.AIOMsgItem"
            }
            if (m == null) {
                L.log("miniapp: MISS MsgListUtil.f(MsgRecord,boolean)")
                return@safe
            }
            de.robv.android.xposed.XposedBridge.hookMethod(m, object : XC_MethodHook() {
                override fun beforeHookedMethod(p: MethodHookParam) {
                    try {
                        val rec = p.args.getOrNull(0) ?: return
                        @Suppress("UNCHECKED_CAST")
                        val list = XposedHelpers.getObjectField(rec, "elements") as? ArrayList<*> ?: return
                        convertRecord(rec, list)
                    } catch (t: Throwable) {
                        L.dbg("miniapp: create-item convert error: $t")
                    }
                }
            })
            L.log("miniapp: MsgListUtil.f before 转换已挂（AIOMsgItem 构造前）")
        }
        L.log("miniapp: 接收侧小程序卡片转文本链接已挂（MsgRecord.getElements + MsgListUtil.f）")
    }

    /** 把 MsgRecord 里的小程序 Ark 元素替换成标准文本元素；成功返回 true。 */
    private fun convertRecord(rec: Any, list: ArrayList<*>): Boolean {
        if (list.isEmpty()) return false
        var arkData: String? = null
        for (e in list) {
            if (e == null) continue
            val ark = runCatching { XposedHelpers.getObjectField(e, "arkElement") }.getOrNull() ?: continue
            val data = runCatching { XposedHelpers.getObjectField(ark, "bytesData") as? String }.getOrNull()
            if (!data.isNullOrBlank()) {
                arkData = data
                break
            }
        }
        val raw = arkData ?: return false
        val link = parseMiniApp(raw) ?: return false

        // 延迟解析类，确保由宿主 ClassLoader 加载
        val cl = rec.javaClass.classLoader
        val elementCls = XposedHelpers.findClass(MSG_ELEMENT, cl)
        val textCls = XposedHelpers.findClass(TEXT_ELEMENT, cl)
        val text = link.prompt + "\n" + link.url
        val te = XposedHelpers.newInstance(textCls)
        XposedHelpers.setObjectField(te, "content", text)
        val me = XposedHelpers.newInstance(elementCls)
        // 与 QAux MsgBuilder.nt_build_text 一致：文本元素 elementType 必须为 1
        XposedHelpers.setIntField(me, "elementType", 1)
        XposedHelpers.setObjectField(me, "textElement", te)

        @Suppress("UNCHECKED_CAST")
        val mutable = list as ArrayList<Any>
        mutable.clear()
        mutable.add(me)
        runCatching { XposedHelpers.setIntField(rec, "msgType", 2) }
        runCatching { XposedHelpers.setIntField(rec, "subMsgType", 0) }
        L.dbg("miniapp: converted card -> text link: $text")
        return true
    }

    // ---------------- B. 点击侧：小程序卡片 → 系统浏览器 ----------------

    private fun installClick(cl: ClassLoader) = L.safe("miniapp:browser-hook") {
        val handler = XposedHelpers.findClass(ARK_HANDLER, cl)
        XposedHelpers.findAndHookMethod(handler, "onTouch", View::class.java, MotionEvent::class.java,
            object : XC_MethodHook() {
                override fun beforeHookedMethod(p: MethodHookParam) {
                    try {
                        val ev = p.args[1] as? MotionEvent ?: return
                        if (ev.actionMasked != MotionEvent.ACTION_UP) return
                        val self = p.thisObject ?: return
                        val model = XposedHelpers.getObjectField(self, "e") ?: return
                        val app = XposedHelpers.callMethod(model, "d") as? String ?: ""
                        if (!app.contains("com.tencent.miniapp", ignoreCase = true)) return

                        val prompt = runCatching { XposedHelpers.callMethod(model, "n") as? String }.getOrNull() ?: ""
                        val metaStr = XposedHelpers.callMethod(model, "m") as? String ?: return
                        val meta = runCatching { JSONObject(metaStr) }.getOrNull() ?: return

                        if (isGameMiniApp(app, prompt, meta, metaStr)) return
                        val url = pickHttpUrl(meta) ?: return
                        val ctx = resolveContext(self) ?: return
                        LinkRouter.open(ctx, url)
                        p.result = true
                        L.log("miniapp: 点击小程序卡片 → ${if (LinkRouter.hasPackageFor(url)) "配置的 APP / 浏览器兜底" else "系统浏览器"} $url")
                    } catch (t: Throwable) {
                        L.dbg("miniapp: click intercept error: $t")
                    }
                }
            })
        L.log("miniapp: 点击小程序卡片用系统浏览器打开已挂（AIOArkContentComponent\$b.onTouch）")
    }

    // ---------------- parsing ----------------

    private data class MiniLink(val prompt: String, val url: String)

    private fun parseMiniApp(raw: String): MiniLink? {
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val app = json.optString("app")
        if (!app.contains("com.tencent.miniapp", ignoreCase = true)) return null
        val prompt = json.optString("prompt").ifBlank { "小程序" }
        val meta = json.optJSONObject("meta") ?: return null
        if (isGameMiniApp(app, prompt, meta, raw)) return null
        val url = pickHttpUrl(meta) ?: return null
        return MiniLink(prompt, url)
    }

    private fun isGameMiniApp(app: String, prompt: String, meta: JSONObject, raw: String): Boolean {
        val appLower = app.lowercase()
        if (appLower.contains("game") || appLower.contains("minigame")) return true
        if (prompt.contains("小游戏")) return true
        if (meta.optJSONObject("game") != null || meta.optJSONObject("minigame") != null) return true
        if (GAME_KEY_RE.containsMatchIn(raw)) return true
        return false
    }

    private fun isHttp(s: String): Boolean = s.startsWith("http://") || s.startsWith("https://")

    /**
     * v3.4：按用户要求，裸首页（如 https://www.bilibili.com）也照样转成链接；
     * 点击时由 LinkRouter 决定用配置的第三方 APP 还是系统浏览器打开。
     * 仅过滤无 scheme 的 m.q.qq.com/a/s/<token> 落地页（本来就是非 http，交由 isHttp 处理即可）。
     */
    private fun isUsableBrowserUrl(s: String): Boolean = isHttp(s)

    /** meta 可能直接是 {"detail_1":{...}}，也兼容把它当作整份 Ark JSON 传入 */
    private fun pickHttpUrl(metaOrJson: JSONObject): String? {
        val meta = metaOrJson.optJSONObject("meta") ?: metaOrJson

        meta.optJSONObject("detail_1")?.let { d ->
            for (k in URL_KEYS) {
                val v = d.optString(k)
                if (isUsableBrowserUrl(v)) return v
            }
        }
        meta.optJSONObject("miniapp")?.let { m ->
            for (k in URL_KEYS) {
                val v = m.optString(k)
                if (isUsableBrowserUrl(v)) return v
            }
        }
        for (k in URL_KEYS) {
            val v = meta.optString(k)
            if (isUsableBrowserUrl(v)) return v
        }
        val it = meta.keys()
        while (it.hasNext()) {
            val v = meta.opt(it.next())
            if (v is JSONObject) {
                val u = pickHttpUrl(v)
                if (u != null) return u
            }
        }
        return null
    }

    private fun resolveContext(handler: Any?): Context? {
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
