package com.bt7274.hooks

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoSeqHintPolicyTest {
    @Test fun enabledStatus3ShowsHint() {
        assertTrue(NoSeqHintPolicy.shouldShow(enabled = true, sendStatus = 3))
    }

    @Test fun disabledNeverShowsHintEvenForNoSeq() {
        assertFalse(NoSeqHintPolicy.shouldShow(enabled = false, sendStatus = 3))
    }

    @Test fun onlyStatus3IsMappedToNoSeqHint() {
        for (status in listOf(0, 1, 2, 4, 99, -1, Int.MAX_VALUE, Int.MIN_VALUE)) {
            assertFalse("status=$status must not show NoSeq hint", NoSeqHintPolicy.shouldShow(true, status))
        }
    }
}
