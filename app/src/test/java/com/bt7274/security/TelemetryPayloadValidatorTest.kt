package com.bt7274.security

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

class TelemetryPayloadValidatorTest {
    private val now = 1_800_000_000_000L
    private val toggles = linkedMapOf("identity" to true, "antiRecall" to false, "hideQZoneAd" to true)
    private val validator = TelemetryPayloadValidator(
        knownToggleKeys = toggles.keys,
        knownModuleIds = setOf("identity", "ark_click", "anti_recall"),
        knownConfigKeys = toggles.keys + TelemetryPayloadValidator.LINK_KEYS
    )

    private fun heartbeat(ts: Long = now - 1000, proc: String = "com.tencent.tim") = JSONObject().apply {
        put("kind", "heartbeat"); put("ts", ts); put("proc", proc); put("pid", 4242)
        put("moduleVersion", "5.2.0"); put("timVersionName", "4.1.0"); put("timVersionCode", 4050L)
    }

    private fun hook(ts: Long = now - 1000, status: String = "INSTALLED") = JSONObject().apply {
        put("kind", "hook"); put("ts", ts); put("moduleId", "identity"); put("hookTag", "mod:identity")
        put("proc", "com.tencent.tim:peak"); put("status", status); put("message", "Hook 安装流程完成")
    }

    private fun init(ts: Long = now - 1000) = JSONObject().apply {
        put("kind", "init"); put("ts", ts); put("moduleId", ""); put("hookTag", "boot")
        put("proc", "com.tencent.tim:MSF"); put("status", "INFO"); put("message", "BT7274 v5.2.0 加载 · proc=com.tencent.tim:MSF")
    }

    private fun config(ts: Long = now - 1000, key: String = "linkOpenRules") = JSONObject().apply {
        put("kind", "config"); put("ts", ts); put("moduleId", ""); put("hookTag", key)
        put("proc", "com.tencent.tim"); put("status", "CHANGE"); put("message", "自定义域名规则：a → b")
    }

    private fun applied(ts: Long = now - 1000, proc: String = "com.tencent.tim:video", version: String = "5.2.0") = JSONObject().apply {
        put("kind", "applied"); put("ts", ts); put("proc", proc); put("moduleVersion", version)
        put("toggles", JSONObject(toggles as Map<*, *>))
    }

    private fun ok(obj: JSONObject): TelemetryPayloadValidator.Result =
        validator.validate(obj.toString(), now).also { assertTrue("expected accepted, got ${it.reason}", it.accepted) }

    private fun rejected(raw: String?, expectedReason: String? = null): TelemetryPayloadValidator.Result =
        validator.validate(raw, now).also {
            assertFalse("expected rejected", it.accepted)
            if (expectedReason != null) assertEquals(expectedReason, it.reason)
        }

    @Test fun acceptsAllFiveLegitimateKinds() {
        val hb = ok(heartbeat()); assertEquals("heartbeat", hb.kind); assertNotNull(hb.normalized)
        val hk = ok(hook()); assertEquals("hook", hk.kind)
        val in0 = ok(init()); assertEquals("init", in0.kind)
        val cf = ok(config()); assertEquals("config", cf.kind)
        val ap = ok(applied()); assertEquals("applied", ap.kind)
        // 规范化输出过滤源字段并按协议保留类型
        val n = JSONObject(hb.normalized!!)
        assertEquals(4242, n.getInt("pid")); assertEquals("com.tencent.tim", n.getString("proc"))
        val a = JSONObject(ap.normalized!!)
        assertEquals(3, a.getJSONObject("toggles").length())
        assertTrue(a.getJSONObject("toggles").getBoolean("identity"))
        assertFalse(a.getJSONObject("toggles").getBoolean("antiRecall"))
    }

    @Test fun acceptsTimMultiProcessNamesAndVersionSuffix() {
        for (p in listOf("com.tencent.tim", "com.tencent.tim:MSF", "com.tencent.tim:peak", "com.tencent.tim:video", "com.tencent.tim:tool", "com.tencent.tim:mini1", "com.tencent.tim:qzonevideo")) {
            ok(heartbeat(proc = p)); ok(hook().put("proc", p)); ok(init().put("proc", p))
            ok(applied(proc = p, version = "5.2.0-stage6")); ok(applied(proc = p, version = "5.2.0-probe"))
        }
    }

    @Test fun acceptsAllHookStatusesAndKnownModules() {
        for (s in listOf("INSTALLED", "ACTIVE", "DEGRADED", "UNSUPPORTED", "MISS", "ERROR", "SKIPPED")) ok(hook(status = s))
        ok(hook().put("moduleId", "ark_click").put("hookTag", "mod:ark"))
        ok(hook().put("moduleId", "anti_recall").put("hookTag", "mod:recall-boot"))
        ok(config(key = "identity"))
        ok(config(key = "linkPkgBili"))
        ok(config(key = "linkPkgXhs"))
        ok(config(key = "linkOpenRules"))
    }

    @Test fun rejectsEmptyMalformedAndOversize() {
        rejected(null, "empty_payload"); rejected("", "empty_payload")
        rejected("not json", "invalid_json"); rejected("[]", "invalid_json")
        rejected("null", "invalid_json")
        // 字符数和 UTF-8 字节数均受限
        val hugeAscii = heartbeat().put("message", "a".repeat(TelemetryPayloadValidator.MAX_PAYLOAD_BYTES)).toString()
        rejected(hugeAscii, "payload_too_large")
        val justOver = "{" + "\"kind\":\"" + "x".repeat(TelemetryPayloadValidator.MAX_PAYLOAD_BYTES) + "\"}"
        rejected(justOver, "payload_too_large")
        val unicode = "{\"a\":\"" + "测".repeat(TelemetryPayloadValidator.MAX_PAYLOAD_BYTES / 2) + "\"}"
        rejected(unicode, "payload_too_large")
    }

    @Test fun rejectsUnknownKindAndUnknownFields() {
        rejected(hook().put("kind", "evil").toString(), "unknown_kind")
        rejected(hook().put("kind", 5).toString(), "invalid_kind")
        rejected(hook().put("extra", "x").toString(), "unknown_field")
        rejected(heartbeat().put("moduleId", "").toString(), "unknown_field")
        rejected(applied().put("status", "INFO").toString(), "unknown_field")
        rejected("{\"kind\":\"hook\"}", "invalid_ts")
    }

    @Test fun historyEventsAllowLateDeliveryButFutureIsRejected() {
        val eightDaysAgo = now - 8L * 24 * 3600 * 1000
        ok(hook(ts = eightDaysAgo)); ok(init(ts = eightDaysAgo)); ok(config(ts = eightDaysAgo))
        // 状态快照有独立的新鲜度要求（10 分钟）
        val staleHb = rejected(heartbeat(ts = now - TelemetryPayloadValidator.STATE_SNAPSHOT_MAX_AGE_MS - 1).toString(), "stale_state_snapshot")
        assertTrue("stale state must be retryable (clock jump), not permanently rejected", staleHb.retryable)
        val staleAp = rejected(applied(ts = now - TelemetryPayloadValidator.STATE_SNAPSHOT_MAX_AGE_MS - 1).toString(), "stale_state_snapshot")
        assertTrue(staleAp.retryable)
        ok(heartbeat(ts = now - TelemetryPayloadValidator.STATE_SNAPSHOT_MAX_AGE_MS))
        ok(applied(ts = now - TelemetryPayloadValidator.STATE_SNAPSHOT_MAX_AGE_MS))
        // 未来时间容差 5 分钟（所有 kind）
        ok(heartbeat(ts = now + TelemetryPayloadValidator.FUTURE_TOLERANCE_MS))
        val futureHb = rejected(heartbeat(ts = now + TelemetryPayloadValidator.FUTURE_TOLERANCE_MS + 1).toString(), "future_timestamp")
        assertTrue("future timestamp must be retryable (clock rollback), not permanently rejected", futureHb.retryable)
        val futureHook = rejected(hook(ts = now + TelemetryPayloadValidator.FUTURE_TOLERANCE_MS + 1).toString(), "future_timestamp")
        assertTrue(futureHook.retryable)
        // 类型/范围
        assertFalse(rejected(hook().put("ts", "1800000000000").toString(), "invalid_ts").retryable)
        assertFalse(rejected(hook().put("ts", now - 0.5).toString(), "invalid_ts").retryable)
        assertFalse(rejected(hook().put("ts", 0).toString(), "invalid_ts").retryable)
        assertFalse(rejected(hook().put("ts", true).toString(), "invalid_ts").retryable)
    }

    @Test fun heartbeatFieldTypesAndRanges() {
        rejected(heartbeat(proc = "com.example.app").toString(), "invalid_proc")
        rejected(heartbeat(proc = "com.tencent.tim:").toString(), "invalid_proc")
        rejected(heartbeat(proc = "com.tencent.tim:MSF evil").toString(), "invalid_proc")
        rejected(heartbeat().put("proc", 123).toString(), "invalid_proc")
        rejected(heartbeat().put("pid", "4242").toString(), "invalid_pid")
        rejected(heartbeat().put("pid", 0).toString(), "invalid_pid")
        rejected(heartbeat().put("pid", -1).toString(), "invalid_pid")
        rejected(heartbeat().put("moduleVersion", "bad").toString(), "invalid_module_version")
        rejected(heartbeat().put("moduleVersion", "5.2.0 ").toString(), "invalid_module_version")
        rejected(heartbeat().put("timVersionName", 1).toString(), "invalid_tim_version_name")
        rejected(heartbeat().put("timVersionName", "x".repeat(65)).toString(), "invalid_tim_version_name")
        rejected(heartbeat().put("timVersionCode", -1).toString(), "invalid_tim_version_code")
        rejected(heartbeat().put("timVersionCode", "4050").toString(), "invalid_tim_version_code")
        rejected(heartbeat().put("toggles", JSONObject()).toString(), "unknown_field")
        ok(heartbeat().put("timVersionName", "").put("timVersionCode", 0))
    }

    @Test fun hookFieldsAreStrict() {
        rejected(hook().put("moduleId", "not_a_real_module").toString(), "unknown_module_id")
        rejected(hook().put("moduleId", "").toString(), "unknown_module_id")
        rejected(hook().put("moduleId", 1).toString(), "invalid_module_id")
        rejected(hook().put("hookTag", "bad tag").toString(), "invalid_hook_tag")
        rejected(hook().put("hookTag", "x".repeat(129)).toString(), "invalid_hook_tag")
        rejected(hook().put("status", "NORMAL").toString(), "invalid_status")
        rejected(hook().put("status", "SKIP").toString(), "invalid_status")
        rejected(hook().put("message", "x".repeat(TelemetryPayloadValidator.MAX_MESSAGE_CHARS + 1)).toString(), "invalid_message")
        rejected(hook().put("message", "bad\u0000msg").toString(), "invalid_message")
        rejected(hook().put("message", 123).toString(), "invalid_message")
        ok(hook().put("message", "line1\nline2\t\r"))
    }

    @Test fun initAndConfigFieldsAreStrict() {
        rejected(init().put("moduleId", "identity").toString(), "invalid_module_id")
        rejected(init().put("status", "INSTALLED").toString(), "invalid_status")
        rejected(init().put("hookTag", "bad tag").toString(), "invalid_hook_tag")
        rejected(config().put("moduleId", "identity").toString(), "invalid_module_id")
        rejected(config(key = "evilUnknownKey").toString(), "unknown_config_key")
        rejected(config(key = "notARealToggle").toString(), "unknown_config_key")
        rejected(config().put("status", "INFO").toString(), "invalid_status")
        rejected(config().put("message", "x".repeat(2049)).toString(), "invalid_message")
    }

    @Test fun appliedTogglesMustBeExactKnownBooleanMap() {
        rejected(applied().put("toggles", JSONArray()).toString(), "invalid_toggles")
        rejected(applied().put("toggles", "identity").toString(), "invalid_toggles")
        rejected(applied().put("toggles", JSONObject().apply { put("identity", true) }).toString(), "missing_toggle_key")
        rejected(applied().put("toggles", JSONObject().apply {
            put("identity", true); put("antiRecall", false); put("hideQZoneAd", true); put("notARealToggle", true)
        }).toString(), "unknown_toggle_key")
        rejected(applied().put("toggles", JSONObject().apply {
            put("identity", "true"); put("antiRecall", false); put("hideQZoneAd", true)
        }).toString(), "invalid_toggle_type")
        rejected(applied().put("toggles", JSONObject().apply {
            put("identity", 1); put("antiRecall", false); put("hideQZoneAd", true)
        }).toString(), "invalid_toggle_type")
        rejected(applied().put("toggles", JSONObject().apply {
            put("identity", JSONObject.NULL); put("antiRecall", false); put("hideQZoneAd", true)
        }).toString(), "invalid_toggle_type")
        rejected(applied().put("toggles", JSONObject(toggles as Map<*, *>)).put("moduleVersion", "5.2").toString(), "invalid_module_version")
    }

    /**
     * JSON 字符串里的 Long.MIN/MAX 经 org.json 解析后是 Long，不会进入 BigInteger 分支；
     * 这里直接调用私有 strictLong（仅测试反射，不扩大生产可见性）覆盖 BigInteger 的 compareTo 边界。
     */
    private fun strictLongOf(value: Number): Long? {
        val obj = JSONObject().apply { put("value", value) }
        val method = TelemetryPayloadValidator::class.java.getDeclaredMethod(
            "strictLong", JSONObject::class.java, String::class.java
        )
        method.isAccessible = true
        return method.invoke(validator, obj, "value") as Long?
    }

    @Test fun bigIntegerStrictLongBoundaryValues() {
        val max = BigInteger.valueOf(Long.MAX_VALUE)
        val min = BigInteger.valueOf(Long.MIN_VALUE)
        assertEquals(Long.MAX_VALUE, strictLongOf(max)!!)
        assertEquals(Long.MIN_VALUE, strictLongOf(min)!!)
        assertNull(strictLongOf(max.add(BigInteger.ONE)))
        assertNull(strictLongOf(min.subtract(BigInteger.ONE)))
        assertEquals(42L, strictLongOf(BigInteger.valueOf(42))!!)
        assertEquals(-42L, strictLongOf(BigInteger.valueOf(-42))!!)
    }

    @Test fun heartbeatTimVersionCodeBoundaryUsesActualJsonNumberTypesAndExistingRejectReasons() {
        // org.json 20231013: within-Long-range integers parse as Long; out-of-range integers parse as BigInteger.
        val maxRaw = heartbeat().put("timVersionCode", Long.MAX_VALUE).toString()
        assertTrue(JSONObject(maxRaw).opt("timVersionCode") is Long)
        val maxAccepted = ok(JSONObject(maxRaw))
        assertEquals(Long.MAX_VALUE, JSONObject(maxAccepted.normalized!!).getLong("timVersionCode"))

        val maxPlusOne = BigInteger.valueOf(Long.MAX_VALUE).add(BigInteger.ONE)
        val maxPlusOneRaw = heartbeat().put("timVersionCode", maxPlusOne).toString()
        assertTrue(JSONObject(maxPlusOneRaw).opt("timVersionCode") is BigInteger)
        rejected(maxPlusOneRaw, "invalid_tim_version_code")

        val minRaw = heartbeat().put("timVersionCode", Long.MIN_VALUE).toString()
        assertTrue(JSONObject(minRaw).opt("timVersionCode") is Long)
        rejected(minRaw, "invalid_tim_version_code")

        val minMinusOne = BigInteger.valueOf(Long.MIN_VALUE).subtract(BigInteger.ONE)
        val minMinusOneRaw = heartbeat().put("timVersionCode", minMinusOne).toString()
        assertTrue(JSONObject(minMinusOneRaw).opt("timVersionCode") is BigInteger)
        rejected(minMinusOneRaw, "invalid_tim_version_code")

        val positive = ok(heartbeat().put("timVersionCode", 4050))
        assertEquals(4050L, JSONObject(positive.normalized!!).getLong("timVersionCode"))
        rejected(heartbeat().put("timVersionCode", -1).toString(), "invalid_tim_version_code")
    }
}
