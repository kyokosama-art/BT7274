package com.bt7274.security

import org.junit.Assert.assertEquals
import org.junit.Test

class ReportProtocolTest {
    @Test fun explicitStatusWins() {
        assertEquals(ReportOutcome.ACCEPTED, ReportProtocol.classify("accepted", null))
        assertEquals(ReportOutcome.ACCEPTED, ReportProtocol.classify("accepted", false))
        assertEquals(ReportOutcome.REJECTED, ReportProtocol.classify("rejected", true))
        assertEquals(ReportOutcome.REJECTED, ReportProtocol.classify("rejected", null))
        assertEquals(ReportOutcome.RETRYABLE, ReportProtocol.classify("retry", true))
        assertEquals(ReportOutcome.RETRYABLE, ReportProtocol.classify("retry", null))
    }

    @Test fun legacyOkFallbackNeverTreatsMissingAsAccepted() {
        assertEquals(ReportOutcome.ACCEPTED, ReportProtocol.classify(null, true))
        assertEquals(ReportOutcome.REJECTED, ReportProtocol.classify(null, false))
        assertEquals(ReportOutcome.RETRYABLE, ReportProtocol.classify(null, null))
    }

    @Test fun unknownNonNullStatusWithTrueIsRetryableNeverAccepted() {
        assertEquals(ReportOutcome.RETRYABLE, ReportProtocol.classify("something_new", true))
        assertEquals(ReportOutcome.RETRYABLE, ReportProtocol.classify("", true))
        assertEquals(ReportOutcome.RETRYABLE, ReportProtocol.classify("ACCEPTED", true))
        assertEquals(ReportOutcome.RETRYABLE, ReportProtocol.classify("accepted ", true))
    }

    @Test fun unknownNonNullStatusWithFalseIsRetryableNotRejected() {
        assertEquals(ReportOutcome.RETRYABLE, ReportProtocol.classify("something_new", null))
        assertEquals(ReportOutcome.RETRYABLE, ReportProtocol.classify("something_new", false))
        assertEquals(ReportOutcome.RETRYABLE, ReportProtocol.classify("unknown_status", false))
    }

    @Test fun validationRejectionOnlyRetryableForTimeWindowFailures() {
        assertEquals(ReportOutcome.RETRYABLE, ReportProtocol.rejectionOutcome(true))
        assertEquals(ReportOutcome.REJECTED, ReportProtocol.rejectionOutcome(false))
        // 与 classify 的新协议闭环：retry -> RETRYABLE，rejected -> REJECTED
        assertEquals(ReportOutcome.RETRYABLE, ReportProtocol.classify(ReportProtocol.STATUS_RETRY, false))
        assertEquals(ReportOutcome.REJECTED, ReportProtocol.classify(ReportProtocol.STATUS_REJECTED, false))
    }

    @Test fun bundleStatusKeyPresentWithWrongTypeIsRetryableEvenWhenOkTrue() {
        // 模拟 Bundle status 存的是 Int/Boolean/Parcelable：类型不对，statusValue 不可用
        assertEquals(ReportOutcome.RETRYABLE, ReportProtocol.classifyBundleFields(statusPresent = true, statusValue = null, statusTypeOk = false, ok = true))
        assertEquals(ReportOutcome.RETRYABLE, ReportProtocol.classifyBundleFields(statusPresent = true, statusValue = null, statusTypeOk = false, ok = false))
        assertEquals(ReportOutcome.RETRYABLE, ReportProtocol.classifyBundleFields(statusPresent = true, statusValue = null, statusTypeOk = false, ok = null))
    }

    @Test fun bundleStatusKeyPresentWithNullValueIsRetryableEvenWhenOkTrue() {
        assertEquals(ReportOutcome.RETRYABLE, ReportProtocol.classifyBundleFields(statusPresent = true, statusValue = null, statusTypeOk = true, ok = true))
        assertEquals(ReportOutcome.RETRYABLE, ReportProtocol.classifyBundleFields(statusPresent = true, statusValue = null, statusTypeOk = true, ok = false))
    }

    @Test fun bundleStatusAbsentOnlyThenLegacyOkFallbackAndExplicitStatusesUnchanged() {
        // key 根本不存在才走 ok 兼容
        assertEquals(ReportOutcome.ACCEPTED, ReportProtocol.classifyBundleFields(statusPresent = false, statusValue = null, statusTypeOk = true, ok = true))
        assertEquals(ReportOutcome.REJECTED, ReportProtocol.classifyBundleFields(statusPresent = false, statusValue = null, statusTypeOk = true, ok = false))
        assertEquals(ReportOutcome.RETRYABLE, ReportProtocol.classifyBundleFields(statusPresent = false, statusValue = null, statusTypeOk = true, ok = null))
        // 正常三态保持（即使 ok 与之冲突也以 status 为准）
        assertEquals(ReportOutcome.ACCEPTED, ReportProtocol.classifyBundleFields(true, "accepted", true, false))
        assertEquals(ReportOutcome.REJECTED, ReportProtocol.classifyBundleFields(true, "rejected", true, true))
        assertEquals(ReportOutcome.RETRYABLE, ReportProtocol.classifyBundleFields(true, "retry", true, true))
        // 未知非空 status 继续 RETRYABLE
        assertEquals(ReportOutcome.RETRYABLE, ReportProtocol.classifyBundleFields(true, "unknown_status", true, true))
        assertEquals(ReportOutcome.RETRYABLE, ReportProtocol.classifyBundleFields(true, "", true, true))
    }
}
