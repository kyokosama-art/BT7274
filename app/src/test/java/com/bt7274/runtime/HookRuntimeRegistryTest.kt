package com.bt7274.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HookRuntimeRegistryTest {
    @Test fun installedIsNotActiveWithoutRuntimeEvidence() {
        val id = "test:installed-not-active"
        HookRuntimeRegistry.markResolving(id, "4.1.0.4050", at = 10L)
        HookRuntimeRegistry.markResolved(id, classResolved = true, methodResolved = true, at = 11L)
        HookRuntimeRegistry.markInstalling(id, at = 12L)
        HookRuntimeRegistry.markInstalled(id, at = 13L)

        val installed = HookRuntimeRegistry.snapshot(id)
        assertEquals(HookLifecycle.INSTALLED, installed.lifecycle)
        assertEquals("4.1.0.4050", installed.targetTimVersion)
        assertEquals(true, installed.classResolved)
        assertEquals(true, installed.methodResolved)
        assertEquals(true, installed.installSucceeded)
        assertEquals(0L, installed.hitCount)
        assertEquals(0L, installed.lastHitAt)
        assertEquals(13L, installed.updatedAt)

        HookRuntimeRegistry.markActive(id, at = 14L)
        assertEquals(HookLifecycle.ACTIVE, HookRuntimeRegistry.snapshot(id).lifecycle)
    }

    @Test fun firstRealHitPromotesInstalledToActive() {
        val id = "test:hit-promotes"
        HookRuntimeRegistry.markInstalling(id, at = 1L)
        HookRuntimeRegistry.markInstalled(id, at = 2L)
        HookRuntimeRegistry.recordHit(id, at = 100L)

        val state = HookRuntimeRegistry.snapshot(id)
        assertEquals(HookLifecycle.ACTIVE, state.lifecycle)
        assertEquals(1L, state.hitCount)
        assertEquals(100L, state.lastHitAt)
    }

    @Test fun missDuringInstallDegradesAndIsNotErasedByInstallReturn() {
        val id = "test:miss-degrades"
        HookRuntimeRegistry.markResolving(id)
        HookRuntimeRegistry.markInstalling(id)
        HookRuntimeRegistry.markDegraded(id, "optional target missing", at = 20L)
        HookRuntimeRegistry.markInstalled(id, at = 21L)

        val state = HookRuntimeRegistry.snapshot(id)
        assertEquals(HookLifecycle.DEGRADED, state.lifecycle)
        assertEquals(true, state.installSucceeded)
        assertEquals("optional target missing", state.lastMessage)
        assertEquals(0L, state.exceptionCount)
    }

    @Test fun failureRecordsExceptionAndCannotBeDowngradedByInstallOrHit() {
        val id = "test:failed"
        HookRuntimeRegistry.markInstalling(id, at = 1L)
        HookRuntimeRegistry.markFailed(id, IllegalStateException("boom"), at = 2L)

        val failed = HookRuntimeRegistry.snapshot(id)
        assertEquals(HookLifecycle.FAILED, failed.lifecycle)
        assertEquals(false, failed.installSucceeded)
        assertEquals(1L, failed.exceptionCount)
        assertEquals("IllegalStateException", failed.lastExceptionType)
        assertEquals("boom", failed.lastMessage)

        HookRuntimeRegistry.markInstalled(id, at = 3L)
        HookRuntimeRegistry.recordHit(id, at = 4L)
        val after = HookRuntimeRegistry.snapshot(id)
        assertEquals(HookLifecycle.FAILED, after.lifecycle)
        assertEquals(1L, after.hitCount)
    }

    @Test fun unsupportedAndDisabledStatesAreExplicit() {
        val unsupportedId = "test:unsupported"
        HookRuntimeRegistry.markUnsupported(unsupportedId, "TIM 4.2 target changed", at = 5L)
        val unsupported = HookRuntimeRegistry.snapshot(unsupportedId)
        assertEquals(HookLifecycle.UNSUPPORTED, unsupported.lifecycle)
        assertEquals("TIM 4.2 target changed", unsupported.lastMessage)

        HookRuntimeRegistry.markInstalled(unsupportedId, at = 6L)
        assertEquals(HookLifecycle.UNSUPPORTED, HookRuntimeRegistry.snapshot(unsupportedId).lifecycle)

        val disabledId = "test:disabled"
        HookRuntimeRegistry.markDisabled(disabledId, at = 7L)
        assertEquals(HookLifecycle.DISABLED, HookRuntimeRegistry.snapshot(disabledId).lifecycle)
        assertNull(HookRuntimeRegistry.snapshot(disabledId).installSucceeded)
    }

    @Test fun concurrentHitRecordingDoesNotLoseCounts() {
        val id = "test:concurrent-hits"
        HookRuntimeRegistry.markInstalled(id, at = 1L)
        val failures = java.util.Collections.synchronizedList(mutableListOf<Throwable>())
        val threads = (1..8).map {
            Thread {
                try {
                    repeat(100) { HookRuntimeRegistry.recordHit(id, at = 10L) }
                } catch (t: Throwable) {
                    failures.add(t)
                }
            }
        }
        threads.forEach { it.start() }
        threads.forEach { it.join() }

        assertTrue("worker failures: $failures", failures.isEmpty())
        val state = HookRuntimeRegistry.snapshot(id)
        assertEquals(800L, state.hitCount)
        assertEquals(HookLifecycle.ACTIVE, state.lifecycle)
        assertFalse(state.installSucceeded == false)
    }
}
