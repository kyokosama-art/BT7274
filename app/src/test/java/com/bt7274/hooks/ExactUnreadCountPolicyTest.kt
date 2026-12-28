package com.bt7274.hooks

import org.junit.Assert.assertEquals
import org.junit.Test

class ExactUnreadCountPolicyTest {
    @Test fun enabledOverridesTruncatedTextForCountsAbove99() {
        assertEquals("100", ExactUnreadCountPolicy.displayedText(true, 100, "99+"))
        assertEquals("1024", ExactUnreadCountPolicy.displayedText(true, 1024, "99+"))
        assertEquals(Int.MAX_VALUE.toString(), ExactUnreadCountPolicy.displayedText(true, Int.MAX_VALUE, "99+"))
    }

    @Test fun disabledPreservesOriginalText() {
        assertEquals("99+", ExactUnreadCountPolicy.displayedText(false, 100, "99+"))
        assertEquals("12", ExactUnreadCountPolicy.displayedText(false, 12, "12"))
    }

    @Test fun countsAtOrBelow99RemainOriginal() {
        for (count in listOf(0, 1, 98, 99)) {
            val original = count.toString()
            assertEquals(original, ExactUnreadCountPolicy.displayedText(true, count, original))
        }
    }

    @Test fun effectiveMaxOnlyRaisesLimitWhenEnabled() {
        assertEquals(99, ExactUnreadCountPolicy.effectiveMax(false, 99))
        assertEquals(Int.MAX_VALUE, ExactUnreadCountPolicy.effectiveMax(true, 99))
        assertEquals(5, ExactUnreadCountPolicy.effectiveMax(false, 5))
    }
}
