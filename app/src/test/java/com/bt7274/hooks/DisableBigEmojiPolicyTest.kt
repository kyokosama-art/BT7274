package com.bt7274.hooks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DisableBigEmojiPolicyTest {
    @Test fun disabledKeepsOriginalResultForTargetMethod() {
        assertTrue(DisableBigEmojiPolicy.outcome(enabled = false, targetMethod = true, originalResult = true))
        assertFalse(DisableBigEmojiPolicy.outcome(enabled = false, targetMethod = true, originalResult = false))
        assertFalse(DisableBigEmojiPolicy.shouldOverride(enabled = false, targetMethod = true))
    }

    @Test fun enabledForcesFalseForTargetMethod() {
        assertTrue(DisableBigEmojiPolicy.shouldOverride(enabled = true, targetMethod = true))
        assertFalse(DisableBigEmojiPolicy.outcome(enabled = true, targetMethod = true, originalResult = true))
        assertFalse(DisableBigEmojiPolicy.outcome(enabled = true, targetMethod = true, originalResult = false))
    }

    @Test fun nonTargetMethodIsNeverOverridden() {
        assertTrue(DisableBigEmojiPolicy.outcome(enabled = true, targetMethod = false, originalResult = true))
        assertFalse(DisableBigEmojiPolicy.outcome(enabled = true, targetMethod = false, originalResult = false))
        assertFalse(DisableBigEmojiPolicy.shouldOverride(enabled = true, targetMethod = false))
    }

    @Test fun arbitraryContentIsIgnoredAndCannotBreakDecision() {
        val inputs = listOf(
            null,
            "",
            "hello",
            "你好",
            "\uD83D\uDE00",
            "\u0000\uD800",
            "line1\nline2\t",
            "x".repeat(100_000)
        )
        for (content in inputs) {
            val enabledResult = runCatching {
                DisableBigEmojiPolicy.outcome(enabled = true, targetMethod = true, originalResult = true, content = content)
            }.getOrThrow()
            assertEquals("enabled target must return false for content=$content", false, enabledResult)

            val disabledResult = runCatching {
                DisableBigEmojiPolicy.outcome(enabled = false, targetMethod = true, originalResult = true, content = content)
            }.getOrThrow()
            assertEquals("disabled target must preserve original result for content=$content", true, disabledResult)
        }
    }
}
