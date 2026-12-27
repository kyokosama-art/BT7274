package com.bt7274.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportRateLimiterTest {
    @Test fun requestWindowAndBoundary() {
        val r = ReportRateLimiter(maxRequestsPerWindow = 3, maxStateSnapshotsPerWindow = 2, windowMs = 1000)
        assertTrue(r.allowRequest(10416, 1000))
        assertTrue(r.allowRequest(10416, 1100))
        assertTrue(r.allowRequest(10416, 1200))
        assertFalse(r.allowRequest(10416, 1300))
        // now-window = 1300-1000 = 300；t=1000 已滑出窗口
        assertTrue(r.allowRequest(10416, 2300))
        assertTrue(r.allowRequest(10416, 2301))
        assertTrue(r.allowRequest(10416, 2302))
        assertFalse(r.allowRequest(10416, 2303))
    }

    @Test fun windowsAreIsolatedPerUid() {
        val r = ReportRateLimiter(maxRequestsPerWindow = 1, maxStateSnapshotsPerWindow = 1, windowMs = 1000)
        assertTrue(r.allowRequest(10416, 5000))
        assertTrue(r.allowRequest(10417, 5000))
        assertTrue(r.allowRequest(10418, 5000))
        assertFalse(r.allowRequest(10416, 5001))
    }

    @Test fun stateSnapshotsHaveSeparateQuota() {
        val r = ReportRateLimiter(maxRequestsPerWindow = 10, maxStateSnapshotsPerWindow = 2, windowMs = 1000)
        assertTrue(r.allowStateSnapshot(10416, 1000))
        assertTrue(r.allowStateSnapshot(10416, 1001))
        assertFalse(r.allowStateSnapshot(10416, 1002))
        // 状态配额耗尽不占一般请求的结果：一般请求独立判断
        assertTrue(r.allowRequest(10416, 1003))
        assertTrue(r.allowStateSnapshot(10416, 2000))
    }
}
