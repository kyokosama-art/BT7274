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
}
