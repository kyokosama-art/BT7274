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
     * 新 Provider 用 status 明确三态；仅当 status == null（旧 Provider 没有 status 字段）时才用 ok 兼容。
     * accepted/rejected/retry 之外的任何非 null 未知 status 一律 RETRYABLE；绝不把未知 status + ok=true 当成功。
     */
    fun classify(status: String?, ok: Boolean?): ReportOutcome {
        if (status == null) {
            return when (ok) {
                true -> ReportOutcome.ACCEPTED
                false -> ReportOutcome.REJECTED
                null -> ReportOutcome.RETRYABLE
            }
        }
        return when (status) {
            STATUS_ACCEPTED -> ReportOutcome.ACCEPTED
            STATUS_REJECTED -> ReportOutcome.REJECTED
            STATUS_RETRY -> ReportOutcome.RETRYABLE
            else -> ReportOutcome.RETRYABLE
        }
    }

    /**
     * Bundle 字段级分类：只有 key 根本不存在（statusPresent=false）才允许走旧 Provider 的 ok 兼容。
     * status key 存在但类型错误（statusTypeOk=false）或值为 null → 一律 RETRYABLE，绝不能借 ok=true 当成 ACCEPTED。
     */
    fun classifyBundleFields(statusPresent: Boolean, statusValue: String?, statusTypeOk: Boolean, ok: Boolean?): ReportOutcome {
        if (!statusPresent) return classify(null, ok)
        if (!statusTypeOk || statusValue == null) return ReportOutcome.RETRYABLE
        return classify(statusValue, ok)
    }

    /** Provider 收到校验失败时：仅时间窗口类失败（validator.retryable）返回 RETRYABLE，其余结构/安全失败 REJECTED。 */
    fun rejectionOutcome(retryable: Boolean): ReportOutcome =
        if (retryable) ReportOutcome.RETRYABLE else ReportOutcome.REJECTED
}
