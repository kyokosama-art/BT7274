package com.bt7274.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigCompatibilityTest {
    @Test fun missingRequiredParentIsBlockedVerified() {
        val enabled = mapOf("child" to true, "parent" to false)
        val findings = ConfigCompatibility.detectDependencyViolations(enabled, mapOf("child" to listOf("parent")))
        assertEquals(1, findings.size)
        val f = findings[0]
        assertEquals("dependency:child", f.id)
        assertEquals(ConflictLevel.BLOCKED, f.level)
        assertEquals(EvidenceLevel.VERIFIED, f.evidence)
        assertEquals(listOf("child", "parent"), f.keys)
        assertTrue(f.message.contains("parent"))
    }

    @Test fun enabledParentAndDisabledChildProduceNoDependencyFinding() {
        val findings = ConfigCompatibility.detectDependencyViolations(
            mapOf("child" to false, "parent" to true),
            mapOf("child" to listOf("parent"))
        )
        assertTrue(findings.isEmpty())
    }

    @Test fun multipleDependenciesReportAllMissingParents() {
        val findings = ConfigCompatibility.detectDependencyViolations(
            mapOf("child" to true, "a" to false, "b" to false),
            mapOf("child" to listOf("a", "b"))
        )
        assertEquals(1, findings.size)
        assertEquals(listOf("child", "a", "b"), findings[0].keys)
    }

    @Test fun potentialRelationOnlyFiresWhenAllKeysEnabledAndKeepsEvidenceLevel() {
        val relation = FeatureRelation(
            id = "hide_unread_vs_exact_unread",
            requiredKeys = setOf("hideTabUnread", "exactUnreadCount"),
            level = ConflictLevel.WARNING,
            evidence = EvidenceLevel.POTENTIAL,
            message = "隐藏底栏未读数与未来精确未读数可能互相遮蔽，需真机确认"
        )
        assertTrue(ConfigCompatibility.evaluateRelations(mapOf("hideTabUnread" to true), listOf(relation)).isEmpty())
        val findings = ConfigCompatibility.evaluateRelations(
            mapOf("hideTabUnread" to true, "exactUnreadCount" to true),
            listOf(relation)
        )
        assertEquals(1, findings.size)
        assertEquals(ConflictLevel.WARNING, findings[0].level)
        assertEquals(EvidenceLevel.POTENTIAL, findings[0].evidence)
        assertEquals(listOf("exactUnreadCount", "hideTabUnread"), findings[0].keys)
    }

    @Test fun evaluateCombinesDependencyAndRelationFindings() {
        val relation = FeatureRelation(
            id = "r1", requiredKeys = setOf("child", "other"), level = ConflictLevel.INFO,
            evidence = EvidenceLevel.POTENTIAL, message = "info"
        )
        val findings = ConfigCompatibility.evaluate(
            enabled = mapOf("child" to true, "parent" to false, "other" to true),
            dependencies = mapOf("child" to listOf("parent")),
            relations = listOf(relation)
        )
        assertEquals(2, findings.size)
        assertEquals(setOf("dependency:child", "r1"), findings.map { it.id }.toSet())
        assertEquals(ConflictLevel.BLOCKED, findings.first { it.id == "dependency:child" }.level)
        assertEquals(ConflictLevel.INFO, findings.first { it.id == "r1" }.level)
    }

    @Test fun enforceDependenciesDisablesChildrenButNeverEnablesParents() {
        val input = mapOf("child" to true, "parent" to false, "unrelated" to true)
        val out = ConfigCompatibility.enforceDependencies(input, mapOf("child" to listOf("parent")))
        assertEquals(false, out["child"])
        assertEquals(false, out["parent"])
        assertEquals(true, out["unrelated"])
        assertEquals(true, input["child"]) // 入参不被修改
    }

    @Test fun enforceDependenciesRepeatsUntilChainedViolationsAreGone() {
        // 依赖方向：leaf -> mid -> root；root 关闭时必须把 leaf、mid 都收敛为 false。
        val deps = mapOf("leaf" to listOf("mid"), "mid" to listOf("root"))
        val out = ConfigCompatibility.enforceDependencies(
            mapOf("leaf" to true, "mid" to true, "root" to false),
            deps
        )
        assertEquals(false, out["leaf"])
        assertEquals(false, out["mid"])
        assertEquals(false, out["root"])
        assertTrue(ConfigCompatibility.detectDependencyViolations(out, deps).isEmpty())
    }
}
