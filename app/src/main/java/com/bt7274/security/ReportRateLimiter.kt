package com.bt7274.security

import java.util.ArrayDeque
import java.util.HashMap

/**
 * 按 callingUid 的滑动窗口限频（纯 Kotlin，可 JVM 单测）。
 * 正常 TIM 启动时 33 模块 × 多进程的 hook/init 集中到达约 200 条；默认 600 次/分钟留有充足余量。
 *
 * 所有时间参数必须是**单调时钟**（Provider 传 SystemClock.elapsedRealtime()），不得使用 System.currentTimeMillis()；
 * 否则系统时间回拨会让旧时间戳无法滑出窗口，导致正常请求持续被限流。
 */
class ReportRateLimiter(
    private val maxRequestsPerWindow: Int = 600,
    private val maxStateSnapshotsPerWindow: Int = 120,
    private val windowMs: Long = 60_000L
) {
    private val requests = HashMap<Int, ArrayDeque<Long>>()
    private val states = HashMap<Int, ArrayDeque<Long>>()

    fun allowRequest(uid: Int, nowElapsedMillis: Long): Boolean =
        allow(requests, uid, nowElapsedMillis, maxRequestsPerWindow)

    fun allowStateSnapshot(uid: Int, nowElapsedMillis: Long): Boolean =
        allow(states, uid, nowElapsedMillis, maxStateSnapshotsPerWindow)

    @Synchronized
    private fun allow(map: HashMap<Int, ArrayDeque<Long>>, uid: Int, nowElapsedMillis: Long, limit: Int): Boolean {
        if (limit <= 0) return false
        val q = map[uid] ?: ArrayDeque<Long>().also { map[uid] = it }
        val cutoff = nowElapsedMillis - windowMs
        while (true) {
            val head: Long = q.peekFirst() ?: break
            if (head <= cutoff) q.removeFirst() else break
        }
        if (q.size >= limit) return false
        q.addLast(nowElapsedMillis)
        return true
    }
}
