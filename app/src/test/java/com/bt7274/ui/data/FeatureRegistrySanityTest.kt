package com.bt7274.ui.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * FeatureRegistry 结构契约测试：防止模块/开关计数、引用、依赖和默认值在扩展时静默漂移。
 * 这是纯内存元数据检查，不验证 Hook 在 TIM 中的真实运行。
 */
class FeatureRegistrySanityTest {
    @Test fun moduleIdsTogglesKeysAndCategoryIdsAreUnique() {
        assertEquals(FeatureRegistry.modules.size, FeatureRegistry.modules.map { it.id }.distinct().size)
        assertEquals(FeatureRegistry.toggles.size, FeatureRegistry.toggles.map { it.key }.distinct().size)
        assertEquals(FeatureRegistry.categories.size, FeatureRegistry.categories.map { it.id }.distinct().size)
    }

    @Test fun moduleAndToggleReferencesAreValidAndBidirectional() {
        val moduleIds = FeatureRegistry.modules.map { it.id }.toSet()
        val toggleKeys = FeatureRegistry.toggles.map { it.key }.toSet()
        val categoryIds = FeatureRegistry.categories.map { it.id }.toSet()

        for (module in FeatureRegistry.modules) {
            assertTrue("unknown category ${module.categoryId}", module.categoryId in categoryIds)
            for (key in module.toggleKeys) {
                assertTrue("module ${module.id} references unknown toggle $key", key in toggleKeys)
            }
        }
        for (toggle in FeatureRegistry.toggles) {
            assertTrue("unknown category ${toggle.categoryId}", toggle.categoryId in categoryIds)
            if (toggle.moduleId != null) {
                assertTrue("toggle ${toggle.key} references unknown module ${toggle.moduleId}", toggle.moduleId in moduleIds)
                val module = FeatureRegistry.module(toggle.moduleId!!)
                assertTrue("module ${module?.id} does not list toggle ${toggle.key}", module?.toggleKeys?.contains(toggle.key) == true)
            }
        }
    }

    @Test fun dependsOnReferencesAreValidAndAcyclic() {
        val byKey = FeatureRegistry.toggleByKey
        for (toggle in FeatureRegistry.toggles) {
            for (parent in toggle.dependsOn) {
                assertTrue("toggle ${toggle.key} depends on unknown $parent", parent in byKey)
                assertTrue("toggle ${toggle.key} depends on itself", parent != toggle.key)
            }
        }
        fun visit(key: String, stack: MutableSet<String>, done: MutableSet<String>) {
            if (key in done) return
            assertTrue("dependency cycle at $key", stack.add(key))
            for (parent in byKey[key]?.dependsOn.orEmpty()) visit(parent, stack, done)
            stack.remove(key)
            done.add(key)
        }
        val done = HashSet<String>()
        for (key in byKey.keys) visit(key, HashSet(), done)
    }

    @Test fun currentRegistryCountsAndDefaultsMatchExpectedBaseline() {
        assertEquals(37, FeatureRegistry.modules.size)
        assertEquals(45, FeatureRegistry.toggles.size)
        val expectedDefaultOff = setOf(
            "spoofAppId", "hideQZoneVipTip", "channelProxyBlock",
            "disableBigEmoji", "systemEmoji", "noSeqHint", "exactUnreadCount"
        )
        assertEquals(expectedDefaultOff, FeatureRegistry.toggles.filter { !it.defaultOn }.map { it.key }.toSet())
    }

    @Test fun highRiskTogglesAreNotDefaultOn() {
        for (toggle in FeatureRegistry.toggles) {
            assertFalse("HIGH risk toggle ${toggle.key} must be default off", toggle.risk == FeatureRegistry.Risk.HIGH && toggle.defaultOn)
        }
    }

    @Test fun standaloneEntryDoesNotRequireMissingModule() {
        val standalone = FeatureRegistry.standaloneEntry
        assertEquals("debug_log", standalone.id)
        assertTrue(standalone.hookClass.isEmpty())
        assertFalse(standalone.id in FeatureRegistry.modules.map { it.id })
        for (key in standalone.toggleKeys) assertTrue(key in FeatureRegistry.toggleByKey)
    }
}
