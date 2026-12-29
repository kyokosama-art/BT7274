package com.bt7274.security

import org.json.JSONObject

/**
 * ConfigProvider.report 的纯 Kotlin 校验器（可 JVM 单测）。
 *
 * 安全边界：只接受 Telemetry 协议中真实存在的 kind/字段；拒绝未知字段、类型不符、超大 payload、
 * 未知配置键、非 TIM 进程名、未来时间；历史事件允许迟到，状态快照（heartbeat/applied）单独要求新鲜度。
 * 通过后返回规范化 JSON，Provider 只把规范化结果交给 DiagnosticsStore。
 */
class TelemetryPayloadValidator(
    knownToggleKeys: Set<String>,
    knownModuleIds: Set<String>,
    knownConfigKeys: Set<String> = knownToggleKeys + LINK_KEYS
) {
    private val toggleKeys: Set<String> = knownToggleKeys.toSet()
    private val moduleIds: Set<String> = knownModuleIds.toSet()
    private val configKeys: Set<String> = knownConfigKeys.toSet()

    data class Result(
        val accepted: Boolean,
        val normalized: String? = null,
        val kind: String? = null,
        val reason: String? = null,
        /** 仅时间窗口类失败（future_timestamp / stale_state_snapshot）为 true：Provider 返回 retry，Telemetry 重排队而非永久丢弃。 */
        val retryable: Boolean = false
    )

    companion object {
        const val MAX_PAYLOAD_BYTES = 32 * 1024
        const val MAX_MESSAGE_CHARS = 2048
        const val MAX_HOOK_TAG_CHARS = 128
        const val MAX_MODULE_VERSION_CHARS = 64
        const val MAX_PROC_CHARS = 96
        const val MAX_TIM_VERSION_CHARS = 64
        const val STATE_SNAPSHOT_MAX_AGE_MS = 10 * 60_000L
        const val FUTURE_TOLERANCE_MS = 5 * 60_000L

        val LINK_KEYS = setOf("linkPkgBili", "linkPkgXhs", "linkOpenRules")
        val ALLOWED_KINDS = setOf("heartbeat", "hook", "init", "config", "applied")
        val ALLOWED_HOOK_STATUSES = setOf("INSTALLED", "ACTIVE", "DEGRADED", "UNSUPPORTED", "MISS", "ERROR", "SKIPPED")

        private val HEARTBEAT_FIELDS = setOf("kind", "ts", "proc", "pid", "moduleVersion", "timVersionName", "timVersionCode")
        private val EVENT_FIELDS = setOf("kind", "ts", "moduleId", "hookTag", "proc", "status", "message")
        private val APPLIED_FIELDS = setOf("kind", "ts", "proc", "moduleVersion", "toggles")

        private val PROC_REGEX = Regex("^com\\.tencent\\.tim(?::[A-Za-z0-9_.-]{1,64})?$")
        private val MODULE_VERSION_REGEX = Regex("^\\d+\\.\\d+\\.\\d+(?:[-+][A-Za-z0-9._-]+)?$")
        private val HOOK_TAG_REGEX = Regex("^[A-Za-z0-9_.:-]{1,128}$")
        private val BIG_INT_LONG_MIN = java.math.BigInteger.valueOf(Long.MIN_VALUE)
        private val BIG_INT_LONG_MAX = java.math.BigInteger.valueOf(Long.MAX_VALUE)
    }

    private fun reject(reason: String, retryable: Boolean = false): Result = Result(false, reason = reason, retryable = retryable)

    private fun strictString(o: JSONObject, key: String): String? = (o.opt(key) as? String)?.takeIf { o.has(key) }

    private fun strictLong(o: JSONObject, key: String): Long? {
        if (!o.has(key)) return null
        val n = o.opt(key) as? Number ?: return null
        return try {
            when (n) {
                is Double -> {
                    if (!n.isFinite() || n != Math.floor(n)) return null
                    n.toLong()
                }
                is Float -> {
                    val d = n.toDouble()
                    if (!d.isFinite() || d != Math.floor(d)) return null
                    d.toLong()
                }
                is java.math.BigInteger ->
                    if (n.compareTo(BIG_INT_LONG_MIN) < 0 || n.compareTo(BIG_INT_LONG_MAX) > 0) null
                    else n.toLong()
                is java.math.BigDecimal -> n.longValueExact()
                else -> n.toLong()
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun validProc(proc: String): Boolean =
        proc.isNotEmpty() && proc.length <= MAX_PROC_CHARS && PROC_REGEX.matches(proc)

    private fun validModuleVersion(v: String): Boolean =
        v.isNotEmpty() && v.length <= MAX_MODULE_VERSION_CHARS && MODULE_VERSION_REGEX.matches(v)

    private fun validHookTag(v: String): Boolean =
        v.isNotEmpty() && v.length <= MAX_HOOK_TAG_CHARS && HOOK_TAG_REGEX.matches(v)

    private fun validMessage(v: String): Boolean {
        if (v.length > MAX_MESSAGE_CHARS) return false
        for (ch in v) {
            if (ch.code < 0x20 && ch != '\n' && ch != '\r' && ch != '\t') return false
            if (ch.code == 0x7f) return false
        }
        return true
    }

    private fun normalize(json: JSONObject): String = json.toString()

    fun validate(raw: String?, nowMillis: Long): Result {
        if (raw == null || raw.isEmpty()) return reject("empty_payload")
        if (raw.length > MAX_PAYLOAD_BYTES) return reject("payload_too_large")
        val byteSize = try { raw.toByteArray(Charsets.UTF_8).size } catch (_: Throwable) { return reject("invalid_payload") }
        if (byteSize > MAX_PAYLOAD_BYTES) return reject("payload_too_large")
        val o = try { JSONObject(raw) } catch (_: Throwable) { return reject("invalid_json") }

        val kind = strictString(o, "kind") ?: return reject("invalid_kind")
        if (kind !in ALLOWED_KINDS) return reject("unknown_kind")
        val allowedFields = when (kind) {
            "heartbeat" -> HEARTBEAT_FIELDS
            "applied" -> APPLIED_FIELDS
            else -> EVENT_FIELDS
        }
        val keys = o.keys()
        while (keys.hasNext()) {
            if (keys.next() !in allowedFields) return reject("unknown_field")
        }

        val ts = strictLong(o, "ts") ?: return reject("invalid_ts")
        if (ts <= 0L) return reject("invalid_ts")
        if (ts > nowMillis + FUTURE_TOLERANCE_MS) return reject("future_timestamp", retryable = true)
        val isStateSnapshot = kind == "heartbeat" || kind == "applied"
        if (isStateSnapshot && ts < nowMillis - STATE_SNAPSHOT_MAX_AGE_MS) return reject("stale_state_snapshot", retryable = true)
        // 历史事件（hook/init/config）不设 10 分钟下限：排队迟到的旧事件仍应被接受并保留历史真实性。

        val proc = strictString(o, "proc") ?: return reject("invalid_proc")
        if (!validProc(proc)) return reject("invalid_proc")

        val out = JSONObject().apply {
            put("kind", kind)
            put("ts", ts)
        }

        when (kind) {
            "heartbeat" -> {
                val pid = strictLong(o, "pid") ?: return reject("invalid_pid")
                if (pid <= 0L || pid > 10_000_000L) return reject("invalid_pid")
                val moduleVersion = strictString(o, "moduleVersion") ?: return reject("invalid_module_version")
                if (!validModuleVersion(moduleVersion)) return reject("invalid_module_version")
                val timVersionName = strictString(o, "timVersionName") ?: return reject("invalid_tim_version_name")
                if (timVersionName.length > MAX_TIM_VERSION_CHARS) return reject("invalid_tim_version_name")
                val timVersionCode = strictLong(o, "timVersionCode") ?: return reject("invalid_tim_version_code")
                if (timVersionCode < 0L) return reject("invalid_tim_version_code")
                out.put("proc", proc).put("pid", pid).put("moduleVersion", moduleVersion)
                    .put("timVersionName", timVersionName).put("timVersionCode", timVersionCode)
            }
            "hook" -> {
                val moduleId = strictString(o, "moduleId") ?: return reject("invalid_module_id")
                if (moduleId.isEmpty() || moduleId !in moduleIds) return reject("unknown_module_id")
                val hookTag = strictString(o, "hookTag") ?: return reject("invalid_hook_tag")
                if (!validHookTag(hookTag)) return reject("invalid_hook_tag")
                val status = strictString(o, "status") ?: return reject("invalid_status")
                if (status !in ALLOWED_HOOK_STATUSES) return reject("invalid_status")
                val message = strictString(o, "message") ?: return reject("invalid_message")
                if (!validMessage(message)) return reject("invalid_message")
                out.put("moduleId", moduleId).put("hookTag", hookTag).put("proc", proc)
                    .put("status", status).put("message", message)
            }
            "init" -> {
                val moduleId = strictString(o, "moduleId") ?: return reject("invalid_module_id")
                if (moduleId.isNotEmpty()) return reject("invalid_module_id")
                val hookTag = strictString(o, "hookTag") ?: return reject("invalid_hook_tag")
                if (!validHookTag(hookTag)) return reject("invalid_hook_tag")
                val status = strictString(o, "status") ?: return reject("invalid_status")
                if (status != "INFO") return reject("invalid_status")
                val message = strictString(o, "message") ?: return reject("invalid_message")
                if (!validMessage(message)) return reject("invalid_message")
                out.put("moduleId", "").put("hookTag", hookTag).put("proc", proc)
                    .put("status", status).put("message", message)
            }
            "config" -> {
                val moduleId = strictString(o, "moduleId") ?: return reject("invalid_module_id")
                if (moduleId.isNotEmpty()) return reject("invalid_module_id")
                val key = strictString(o, "hookTag") ?: return reject("invalid_hook_tag")
                if (!validHookTag(key) || key !in configKeys) return reject("unknown_config_key")
                val status = strictString(o, "status") ?: return reject("invalid_status")
                if (status != "CHANGE") return reject("invalid_status")
                val message = strictString(o, "message") ?: return reject("invalid_message")
                if (!validMessage(message)) return reject("invalid_message")
                out.put("moduleId", "").put("hookTag", key).put("proc", proc)
                    .put("status", status).put("message", message)
            }
            "applied" -> {
                val moduleVersion = strictString(o, "moduleVersion") ?: return reject("invalid_module_version")
                if (!validModuleVersion(moduleVersion)) return reject("invalid_module_version")
                val toggles = o.opt("toggles") as? JSONObject ?: return reject("invalid_toggles")
                if (toggleKeys.isEmpty()) return reject("invalid_toggles")
                val actualKeys = HashSet<String>()
                val it = toggles.keys()
                while (it.hasNext()) {
                    val k = it.next()
                    if (k !in toggleKeys) return reject("unknown_toggle_key")
                    actualKeys.add(k)
                    if (toggles.opt(k) !is Boolean) return reject("invalid_toggle_type")
                }
                if (actualKeys != toggleKeys) return reject("missing_toggle_key")
                val normalizedToggles = JSONObject()
                for (k in toggleKeys) normalizedToggles.put(k, toggles.opt(k) as Boolean)
                out.put("proc", proc).put("moduleVersion", moduleVersion).put("toggles", normalizedToggles)
            }
        }
        return Result(true, normalize(out), kind, null)
    }
}
