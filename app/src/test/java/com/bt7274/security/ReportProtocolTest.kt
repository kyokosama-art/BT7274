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
        assertEquals(ReportOutcome.RETRYABLE, ReportProtocol.classify("something_new", null))
        assertEquals(ReportOutcome.REJECTED, ReportProtocol.classify("something_new", false))
    }
}
