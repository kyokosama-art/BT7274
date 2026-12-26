package com.bt7274.diagnostics

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * 运行遥测存储（Stage 4）。
 *
 * TIM 进程里的 Telemetry 通过 ContentResolver.call(content://com.bt7274.config, "report", payload)
 * 把 JSON 交给 ConfigProvider；Provider 与面板在同一 App 进程，调用本对象写入私有 SharedPreferences。
 * 只保存 Hook 初始化结果、进程心跳与错误消息；不保存账号、票据、Cookie、设备标识或聊天内容。
 */
object DiagnosticsStore {
    private const val PREFS = "bt7274_diag"
    private const val KEY_EVENTS = "events_json"
    private const val KEY_HEARTBEAT = "heartbeat_json"
    private const val KEY_APPLIED = "applied_json"
    private const val KEY_CHANGES = "changes_json"
    const val MAX_EVENTS = 300
    const val MAX_CHANGES = 100

    data class Heartbeat(
        val ts: Long, val proc: String, val pid: Int,
        val moduleVersion: String, val timVersionName: String, val timVersionCode: Long
    )

    data class Event(
        val ts: Long, val kind: String, val moduleId: String, val hookTag: String,
        val proc: String, val status: String, val message: String
    )

    /** Stage 6：TIM 进程启动读取后的已生效配置快照（41 项布尔值）。 */
    data class Applied(val ts: Long, val proc: String, val moduleVersion: String, val toggles: Map<String, Boolean>)

    /** 独立持久化的配置变更历史（最近 100 条），不会被遥测事件挤出。 */
    data class ConfigChange(val ts: Long, val key: String, val message: String, val source: String)

    data class Snapshot(val heartbeat: Heartbeat?, val events: List<Event>, val applied: Applied? = null, val changes: List<ConfigChange> = emptyList())

    private val lock = Any()

    private fun appendEvent(p: android.content.SharedPreferences, obj: JSONObject) {
        val arr = try { JSONArray(p.getString(KEY_EVENTS, "[]") ?: "[]") } catch (_: Throwable) { JSONArray() }
        arr.put(obj)
        val start = if (arr.length() > MAX_EVENTS) arr.length() - MAX_EVENTS else 0
        val trimmed = JSONArray()
        for (i in start until arr.length()) trimmed.put(arr.get(i))
        p.edit().putString(KEY_EVENTS, trimmed.toString()).apply()
    }

    private fun appendChange(p: android.content.SharedPreferences, obj: JSONObject) {
        val arr = try { JSONArray(p.getString(KEY_CHANGES, "[]") ?: "[]") } catch (_: Throwable) { JSONArray() }
        arr.put(obj)
        val start = if (arr.length() > MAX_CHANGES) arr.length() - MAX_CHANGES else 0
        val trimmed = JSONArray()
        for (i in start until arr.length()) trimmed.put(arr.get(i))
        p.edit().putString(KEY_CHANGES, trimmed.toString()).apply()
    }

    fun record(ctx: Context, payload: String) {
        synchronized(lock) {
            try {
                val o = JSONObject(payload)
                val p = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                val kind = o.optString("kind", "hook")
                val ts = o.optLong("ts", System.currentTimeMillis())
                if (kind == "applied") {
                    val proc = o.optString("proc", "")
                    val togglesObj = o.optJSONObject("toggles") ?: JSONObject()
                    val count = togglesObj.length()
                    val on = togglesObj.keys().asSequence().count { togglesObj.optBoolean(it, false) }
                    val applied = JSONObject().apply {
                        put("ts", ts); put("proc", proc); put("moduleVersion", o.optString("moduleVersion", ""))
                        put("toggles", togglesObj)
                    }
                    p.edit().putString(KEY_APPLIED, applied.toString()).apply()
                    appendEvent(p, JSONObject().apply {
                        put("ts", ts); put("kind", "init"); put("moduleId", ""); put("hookTag", "applied")
                        put("proc", proc); put("status", "INFO")
                        put("message", "TIM 已加载配置快照 · 开启 $on / $count 项 · 模块 ${o.optString("moduleVersion", "")}")
                    })
                } else if (kind == "heartbeat") {
                    val proc = o.optString("proc", "")
                    val pid = o.optInt("pid", 0)
                    val prev = try { JSONObject(p.getString(KEY_HEARTBEAT, "{}") ?: "{}") } catch (_: Throwable) { JSONObject() }
                    val sameProc = prev.optString("proc", "") == proc && prev.optInt("pid", -1) == pid
                    val hb = JSONObject().apply {
                        put("ts", ts); put("proc", proc); put("pid", pid)
                        put("moduleVersion", o.optString("moduleVersion", ""))
                        put("timVersionName", o.optString("timVersionName", ""))
                        put("timVersionCode", o.optLong("timVersionCode", 0L))
                    }
                    p.edit().putString(KEY_HEARTBEAT, hb.toString()).apply()
                    if (!sameProc) {
                        appendEvent(p, JSONObject().apply {
                            put("ts", ts); put("kind", "init"); put("moduleId", ""); put("hookTag", "heartbeat")
                            put("proc", proc); put("status", "INFO")
                            put("message", "TIM 进程心跳已连接 · v${o.optString("moduleVersion", "")} · TIM ${o.optString("timVersionName", "")} (${o.optLong("timVersionCode", 0L)})")
                        })
                    }
                } else {
                    val ev = JSONObject().apply {
                        put("ts", ts); put("kind", kind)
                        put("moduleId", o.optString("moduleId", ""))
                        put("hookTag", o.optString("hookTag", ""))
                        put("proc", o.optString("proc", ""))
                        put("status", o.optString("status", ""))
                        put("message", o.optString("message", ""))
                    }
                    appendEvent(p, ev)
                    if (kind == "config") {
                        appendChange(p, JSONObject().apply {
                            put("ts", ts); put("key", o.optString("hookTag", "")); put("source", o.optString("proc", ""))
                            put("message", o.optString("message", ""))
                        })
                    }
                }
            } catch (_: Throwable) {
                // 遥测失败绝不影响宿主或 UI
            }
        }
    }

    fun snapshot(ctx: Context): Snapshot {
        synchronized(lock) {
            try {
                val p = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                val hbObj = try { JSONObject(p.getString(KEY_HEARTBEAT, "{}") ?: "{}") } catch (_: Throwable) { JSONObject() }
                val heartbeat = if (hbObj.has("ts")) Heartbeat(
                    hbObj.optLong("ts"), hbObj.optString("proc"), hbObj.optInt("pid"),
                    hbObj.optString("moduleVersion"), hbObj.optString("timVersionName"), hbObj.optLong("timVersionCode")
                ) else null
                val appliedObj = try { JSONObject(p.getString(KEY_APPLIED, "{}") ?: "{}") } catch (_: Throwable) { JSONObject() }
                val applied = if (appliedObj.has("ts")) {
                    val togglesObj = appliedObj.optJSONObject("toggles") ?: JSONObject()
                    val map = LinkedHashMap<String, Boolean>()
                    val it = togglesObj.keys()
                    while (it.hasNext()) { val k = it.next(); map[k] = togglesObj.optBoolean(k, false) }
                    Applied(appliedObj.optLong("ts"), appliedObj.optString("proc"), appliedObj.optString("moduleVersion"), map)
                } else null
                val arr = try { JSONArray(p.getString(KEY_EVENTS, "[]") ?: "[]") } catch (_: Throwable) { JSONArray() }
                val events = ArrayList<Event>()
                for (i in 0 until arr.length()) {
                    val e = arr.optJSONObject(i) ?: continue
                    events.add(Event(
                        e.optLong("ts"), e.optString("kind"), e.optString("moduleId"), e.optString("hookTag"),
                        e.optString("proc"), e.optString("status"), e.optString("message")
                    ))
                }
                val changes = ArrayList<ConfigChange>()
                val changesArr = try { JSONArray(p.getString(KEY_CHANGES, "[]") ?: "[]") } catch (_: Throwable) { JSONArray() }
                for (i in 0 until changesArr.length()) {
                    val c = changesArr.optJSONObject(i) ?: continue
                    changes.add(ConfigChange(c.optLong("ts"), c.optString("key"), c.optString("message"), c.optString("source")))
                }
                if (changes.isEmpty()) {
                    // 兼容 Stage 6 旧数据：从事件环形缓冲里的 config 事件恢复变更历史
                    for (e in events) if (e.kind == "config") changes.add(ConfigChange(e.ts, e.hookTag, e.message, e.proc))
                }
                return Snapshot(heartbeat, events, applied, changes)
            } catch (_: Throwable) {
                return Snapshot(null, emptyList())
            }
        }
    }

    /** 只清空事件日志，保留最近心跳。 */
    fun clearEvents(ctx: Context) {
        synchronized(lock) {
            try {
                ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().putString(KEY_EVENTS, "[]").apply()
            } catch (_: Throwable) {
            }
        }
    }

    /** Stage 6：记录一次配置变更（UI / 预设 / 导入 / 规则编辑）。写入事件日志，保留在最近 300 条事件中。 */
    fun recordConfigChange(ctx: Context, key: String, before: String?, after: String?, label: String, source: String) {
        try {
            val msg = "$label：${before ?: "空"} → ${after ?: "空"}"
            val ev = JSONObject().apply {
                put("ts", System.currentTimeMillis()); put("kind", "config")
                put("moduleId", ""); put("hookTag", key); put("proc", source); put("status", "CHANGE")
                put("message", msg.take(500))
            }
            record(ctx, ev.toString())
        } catch (_: Throwable) {
        }
    }
}
