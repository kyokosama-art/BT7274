package com.bt7274.security

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 时钟跳变策略测试：
 * - Payload ts 保持 Unix wall-clock 协议；校验失败中的 future_timestamp / stale_state_snapshot 标记 retryable，
 *   Provider 将其映射为 status=retry，Telemetry.flush 重排队而不是永久丢弃；结构错误仍 rejected。
 * - ReportRateLimiter 只使用单调时钟（Provider 传 SystemClock.elapsedRealtime），wall clock 回拨不影响窗口。
 */
class ClockJumpHandlingTest {
    private val T = 1_800_000_000_000L
    private val toggles = linkedMapOf("identity" to true, "antiRecall" to false)
    private val validator = TelemetryPayloadValidator(
        knownToggleKeys = toggles.keys,
        knownModuleIds = setOf("identity", "ark_click"),
        knownConfigKeys = toggles.keys + TelemetryPayloadValidator.LINK_KEYS
    )

    private fun hook(ts: Long) = JSONObject().apply {
        put("kind", "hook"); put("ts", ts); put("moduleId", "identity"); put("hookTag", "mod:identity")
        put("proc", "com.tencent.tim"); put("status", "INSTALLED"); put("message", "Hook 安装流程完成")
    }

    private fun heartbeat(ts: Long) = JSONObject().apply {
        put("kind", "heartbeat"); put("ts", ts); put("proc", "com.tencent.tim"); put("pid", 1234)
        put("moduleVersion", "5.2.0"); put("timVersionName", "4.1.0"); put("timVersionCode", 4050L)
    }

    private fun applied(ts: Long) = JSONObject().apply {
        put("kind", "applied"); put("ts", ts); put("proc", "com.tencent.tim:MSF"); put("moduleVersion", "5.2.0")
        put("toggles", JSONObject(toggles as Map<*, *>))
    }

    @Test fun backwardWallClockRollbackFutureTimestampIsRetryableThenAcceptedAfterClockRestored() {
        // 事件在 T 时刻入队；系统时间回拨 30 分钟后才投递 → 当前 wall now 小于 payload ts。
        val queuedHook = hook(T).toString()
        val queuedHeartbeat = heartbeat(T).toString()
        val rolledBackNow = T - 30L * 60_000L

        val hookResult = validator.validate(queuedHook, rolledBackNow)
        assertFalse(hookResult.accepted)
        assertEquals("future_timestamp", hookResult.reason)
        assertTrue("future window failure must be retryable, not permanent reject", hookResult.retryable)
        assertEquals(ReportOutcome.RETRYABLE, ReportProtocol.rejectionOutcome(hookResult.retryable))

        val hbResult = validator.validate(queuedHeartbeat, rolledBackNow)
        assertFalse(hbResult.accepted)
        assertEquals("future_timestamp", hbResult.reason)
        assertTrue(hbResult.retryable)

        // 时间限制仍生效（未取消）；时钟恢复后同一条原始 payload（ts 未改）再次校验即可通过。
        val restoredHook = validator.validate(queuedHook, T + 1_000L)
        assertTrue("retry after clock restored must be accepted", restoredHook.accepted)
        val restoredHb = validator.validate(queuedHeartbeat, T + 1_000L)
        assertTrue("heartbeat retry after clock restored must be accepted", restoredHb.accepted)
        // 规范化输出里的 Unix ts 与原协议一致（未被改写成 elapsedRealtime）
        assertEquals(T, JSONObject(restoredHook.normalized!!).getLong("ts"))
        assertEquals(T, JSONObject(restoredHb.normalized!!).getLong("ts"))
    }

    @Test fun forwardWallClockJumpStaleHeartbeatAppliedAreRetryableAndFreshStateStillAccepted() {
        // 状态快照在 T 时刻入队；系统时间向前跳 30 分钟后投递 → 旧状态不允许覆盖当前状态。
        val jumpedNow = T + 30L * 60_000L
        for (payload in listOf(heartbeat(T).toString(), applied(T).toString())) {
            val r = validator.validate(payload, jumpedNow)
            assertFalse(r.accepted)
            assertEquals("stale_state_snapshot", r.reason)
            assertTrue("stale state failure must be retryable, not permanent reject", r.retryable)
            assertEquals(ReportOutcome.RETRYABLE, ReportProtocol.rejectionOutcome(r.retryable))
            // 若系统时间校准回正常，原 payload 仍可被接受（ts 保持原协议值）
            val restored = validator.validate(payload, T + 1_000L)
            assertTrue(restored.accepted)
            assertEquals(T, JSONObject(restored.normalized!!).getLong("ts"))
        }
        // 向前跳后的新 heartbeat/applied（ts=跳后时间）是当前状态，应正常通过新鲜度限制。
        val freshNow = jumpedNow + 5_000L
        assertTrue(validator.validate(heartbeat(jumpedNow).toString(), freshNow).accepted)
        assertTrue(validator.validate(applied(jumpedNow).toString(), freshNow).accepted)
    }

    @Test fun forwardJumpDoesNotRejectLateHistoricalEvents() {
        val jumpedNow = T + 30L * 60_000L
        val oldHook = hook(T).toString()
        val r = validator.validate(oldHook, jumpedNow)
        assertTrue("historical hook event should be accepted after forward clock jump (late but valid history)", r.accepted)
        assertEquals(T, JSONObject(r.normalized!!).getLong("ts"))
    }

    @Test fun freshnessAndFutureLimitsRemainEnforcedAtBoundary() {
        val maxAge = TelemetryPayloadValidator.STATE_SNAPSHOT_MAX_AGE_MS
        val tolerate = TelemetryPayloadValidator.FUTURE_TOLERANCE_MS
        assertTrue(validator.validate(heartbeat(T).toString(), T + maxAge).accepted)
        val stale = validator.validate(heartbeat(T).toString(), T + maxAge + 1)
        assertEquals("stale_state_snapshot", stale.reason)
        assertTrue(stale.retryable)
        assertTrue(validator.validate(heartbeat(T).toString(), T - tolerate).accepted)
        val future = validator.validate(heartbeat(T).toString(), T - tolerate - 1)
        assertEquals("future_timestamp", future.reason)
        assertTrue(future.retryable)
        // 结构错误仍然是永久 rejected（非 retryable）
        val malformed = validator.validate(hook(T).put("status", "BOGUS").toString(), T)
        assertFalse(malformed.accepted)
        assertFalse(malformed.retryable)
        assertEquals(ReportOutcome.REJECTED, ReportProtocol.rejectionOutcome(malformed.retryable))
    }

    @Test fun rateLimiterUsesMonotonicClockAndIsNotWedgedByWallClockRollback() {
        var wallNow = T
        val monoBase = 100_000L
        val limiter = ReportRateLimiter(maxRequestsPerWindow = 2, maxStateSnapshotsPerWindow = 1, windowMs = 60_000L)
        val uid = 10416

        // 正常在单调窗口内消耗额度
        assertTrue(limiter.allowRequest(uid, monoBase))
        assertTrue(limiter.allowRequest(uid, monoBase + 1_000))
        assertFalse(limiter.allowRequest(uid, monoBase + 2_000))

        // 系统 wall clock 回拨 1 小时；limiter 不接收 wallNow，旧单调时间戳仍按单调窗口正常滑出。
        wallNow -= 3_600_000L
        assertFalse(limiter.allowRequest(uid, monoBase + 3_000))
        assertTrue("after monotonic window elapses, old entries must be pruned despite wall clock rollback",
            limiter.allowRequest(uid, monoBase + 61_001))

        // 状态快照配额同样只随单调时间滑出；wall clock 再前跳/回拨都不影响。
        assertTrue(limiter.allowStateSnapshot(uid, monoBase + 61_001))
        assertFalse(limiter.allowStateSnapshot(uid, monoBase + 62_000))
        wallNow += 7_200_000L
        assertTrue(limiter.allowStateSnapshot(uid, monoBase + 121_002))
        assertEquals(T - 3_600_000L + 7_200_000L, wallNow)
    }
}
