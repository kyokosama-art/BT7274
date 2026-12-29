package com.bt7274.hooks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SystemEmojiPolicyTest {
    @Test fun disabledLeavesOriginalEmojiMapping() {
        assertNull(SystemEmojiPolicy.overrideResult(false))
    }

    @Test fun enabledForcesSystemEmojiFallback() {
        assertEquals(-1, SystemEmojiPolicy.overrideResult(true))
    }
}
