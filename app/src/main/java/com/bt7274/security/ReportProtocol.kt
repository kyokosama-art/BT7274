package com.bt7274.security

/** ConfigProvider.report 的返回协议与 Telemetry.flush 的结果分类（纯 Kotlin，可 JVM 单测）。 */
enum class ReportOutcome { ACCEPTED, REJECTED, RETRYABLE }

object ReportProtocol {
    const val KEY_OK = "ok"
    const val KEY_STATUS = "status"
    const val KEY_REASON = "reason"
    const val KEY_KIND = "kind"

    const val STATUS_ACCEPTED = "accepted"
    const val STATUS_REJECTED = "rejected"
    const val STATUS_RETRY = "retry"

    /**
     * 新 Provider 用 status 明确三态；兼容旧 Provider 的 ok=true（无 status）。
     * 任何未知/缺失的结果都不能当作 accepted。
     */
    fun classify(status: String?, ok: Boolean?): ReportOutcome = when (status) {
        STATUS_ACCEPTED -> ReportOutcome.ACCEPTED
        STATUS_REJECTED -> ReportOutcome.REJECTED
        STATUS_RETRY -> ReportOutcome.RETRYABLE
        else -> when (ok) {
            true -> ReportOutcome.ACCEPTED
            false -> ReportOutcome.REJECTED
            null -> ReportOutcome.RETRYABLE
        }
    }
}
