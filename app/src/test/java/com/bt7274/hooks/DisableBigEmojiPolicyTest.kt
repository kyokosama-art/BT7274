package com.bt7274.hooks

import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DisableBigEmojiPolicyTest {
    private fun clearSendContext() {
        while (DisableBigEmojiSendContext.isActive()) {
            DisableBigEmojiSendContext.exit()
        }
    }

    @Test fun trueOriginalInSendContextForcesFalseWhenEnabled() {
        assertTrue(
            DisableBigEmojiPolicy.shouldOverride(
                enabled = true, targetMethod = true, inSendContext = true, originalResult = true
            )
        )
        assertFalse(
            DisableBigEmojiPolicy.outcome(
                enabled = true, targetMethod = true, inSendContext = true, originalResult = true
            )
        )
    }

    @Test fun falseOriginalInSendContextIsNeverOverridden() {
        assertFalse(
            DisableBigEmojiPolicy.shouldOverride(
                enabled = true, targetMethod = true, inSendContext = true, originalResult = false
            )
        )
        assertFalse(
            DisableBigEmojiPolicy.outcome(
                enabled = true, targetMethod = true, inSendContext = true, originalResult = false
            )
        )
    }

    @Test fun trueOriginalStaysTrueWhenDisabled() {
        for (inSendContext in listOf(false, true)) {
            assertFalse(
                DisableBigEmojiPolicy.shouldOverride(
                    enabled = false, targetMethod = true, inSendContext = inSendContext, originalResult = true
                )
            )
            assertTrue(
                DisableBigEmojiPolicy.outcome(
                    enabled = false, targetMethod = true, inSendContext = inSendContext, originalResult = true
                )
            )
        }
    }

    @Test fun trueOriginalStaysTrueOutsideSendContext() {
        assertFalse(
            DisableBigEmojiPolicy.shouldOverride(
                enabled = true, targetMethod = true, inSendContext = false, originalResult = true
            )
        )
        assertTrue(
            DisableBigEmojiPolicy.outcome(
                enabled = true, targetMethod = true, inSendContext = false, originalResult = true
            )
        )
    }

    @Test fun nonTargetMethodIsNeverOverridden() {
        for (originalResult in listOf(true, false)) {
            assertFalse(
                DisableBigEmojiPolicy.shouldOverride(
                    enabled = true, targetMethod = false, inSendContext = true, originalResult = originalResult
                )
            )
            assertEquals(
                originalResult,
                DisableBigEmojiPolicy.outcome(
                    enabled = true, targetMethod = false, inSendContext = true, originalResult = originalResult
                )
            )
        }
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
            val enabledInSendContext = runCatching {
                DisableBigEmojiPolicy.outcome(
                    enabled = true,
                    targetMethod = true,
                    inSendContext = true,
                    originalResult = true,
                    content = content
                )
            }.getOrThrow()
            assertEquals("true original in send context must be changed to false", false, enabledInSendContext)

            val falseOriginalInSendContext = runCatching {
                DisableBigEmojiPolicy.outcome(
                    enabled = true,
                    targetMethod = true,
                    inSendContext = true,
                    originalResult = false,
                    content = content
                )
            }.getOrThrow()
            assertEquals("false original must remain false", false, falseOriginalInSendContext)
            assertFalse(
                DisableBigEmojiPolicy.shouldOverride(
                    enabled = true,
                    targetMethod = true,
                    inSendContext = true,
                    originalResult = false,
                    content = content
                )
            )

            val enabledOutsideContext = runCatching {
                DisableBigEmojiPolicy.outcome(
                    enabled = true,
                    targetMethod = true,
                    inSendContext = false,
                    originalResult = true,
                    content = content
                )
            }.getOrThrow()
            assertEquals("enabled target outside send context must preserve original", true, enabledOutsideContext)

            val disabledInSendContext = runCatching {
                DisableBigEmojiPolicy.outcome(
                    enabled = false,
                    targetMethod = true,
                    inSendContext = true,
                    originalResult = true,
                    content = content
                )
            }.getOrThrow()
            assertEquals("disabled target must preserve original result", true, disabledInSendContext)
        }
    }

    @Test fun sendContextIsNestedAndClearsAtDepthZero() {
        clearSendContext()
        try {
            assertFalse(DisableBigEmojiSendContext.isActive())

            DisableBigEmojiSendContext.enter()
            assertTrue(DisableBigEmojiSendContext.isActive())

            DisableBigEmojiSendContext.enter()
            assertTrue(DisableBigEmojiSendContext.isActive())

            DisableBigEmojiSendContext.exit()
            assertTrue("inner exit must not clear outer send context", DisableBigEmojiSendContext.isActive())

            DisableBigEmojiSendContext.exit()
            assertFalse("last exit must clear send context", DisableBigEmojiSendContext.isActive())

            DisableBigEmojiSendContext.exit()
            assertFalse("extra exit must be harmless", DisableBigEmojiSendContext.isActive())
        } finally {
            clearSendContext()
        }
    }

    @Test fun sendContextIsThreadLocal() {
        clearSendContext()
        val workerSawActive = AtomicBoolean(true)
        val workerEnteredAfterStart = AtomicBoolean(false)
        try {
            DisableBigEmojiSendContext.enter()
            assertTrue(DisableBigEmojiSendContext.isActive())

            val worker = Thread {
                workerSawActive.set(DisableBigEmojiSendContext.isActive())
                DisableBigEmojiSendContext.enter()
                try {
                    workerEnteredAfterStart.set(DisableBigEmojiSendContext.isActive())
                } finally {
                    DisableBigEmojiSendContext.exit()
                }
            }
            worker.start()
            worker.join()

            assertFalse("send context must not leak to another thread", workerSawActive.get())
            assertTrue("worker must be able to establish its own context", workerEnteredAfterStart.get())
            assertTrue("worker exit must not clear main thread context", DisableBigEmojiSendContext.isActive())
        } finally {
            clearSendContext()
        }
    }

    @Test fun sendContextCanBeCleanedInFinally() {
        clearSendContext()
        try {
            runCatching {
                DisableBigEmojiSendContext.enter()
                error("simulated send failure")
            }
        } finally {
            DisableBigEmojiSendContext.exit()
        }
        assertFalse(DisableBigEmojiSendContext.isActive())
    }
}
