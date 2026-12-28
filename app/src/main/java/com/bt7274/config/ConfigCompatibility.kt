package com.bt7274.config

/**
 * 配置依赖/功能冲突的纯 Kotlin 策略层。
 *
 * 设计边界：
 * - 依赖关系由 FeatureRegistry 声明（不在此重复注册功能），调用方把已启用快照与依赖表传入；
 * - VERIFIED 只用于代码中已明确定义/已证实的依赖或冲突；
 * - POTENTIAL 仅提示用户，不作为强制禁用依据（除非未来以独立评审升级为 CONFLICT/BLOCKED）。
 */
enum class ConflictLevel { INFO, WARNING, CONFLICT, BLOCKED }

enum class EvidenceLevel { VERIFIED, POTENTIAL }

data class FeatureRelation(
    val id: String,
    val requiredKeys: Set<String>,
    val level: ConflictLevel,
    val evidence: EvidenceLevel,
    val message: String
)

data class ConfigFinding(
    val id: String,
    val level: ConflictLevel,
    val evidence: EvidenceLevel,
    val keys: List<String>,
    val message: String
)

object ConfigCompatibility {
    /**
     * 检查已启用开关的必需依赖。依赖关系来自 FeatureRegistry.ToggleSpec.dependsOn 等显式声明。
     * 父项关闭时返回 BLOCKED（当前配置下不允许生效）；这不是推测性冲突。
     */
    fun detectDependencyViolations(
        enabled: Map<String, Boolean>,
        dependencies: Map<String, Collection<String>>
    ): List<ConfigFinding> {
        val out = ArrayList<ConfigFinding>()
        for ((key, parents) in dependencies) {
            if (enabled[key] != true) continue
            val missing = parents.filter { enabled[it] != true }.sorted()
            if (missing.isNotEmpty()) {
                out.add(
                    ConfigFinding(
                        id = "dependency:$key",
                        level = ConflictLevel.BLOCKED,
                        evidence = EvidenceLevel.VERIFIED,
                        keys = listOf(key) + missing,
                        message = "开关 $key 依赖未启用的父项：${missing.joinToString("、")}"
                    )
                )
            }
        }
        return out
    }

    /** 当 relation.requiredKeys 全部为 true 时产生对应提示；未全启用不产生 finding。 */
    fun evaluateRelations(
        enabled: Map<String, Boolean>,
        relations: List<FeatureRelation>
    ): List<ConfigFinding> {
        return relations
            .filter { rel -> rel.requiredKeys.isNotEmpty() && rel.requiredKeys.all { enabled[it] == true } }
            .map { rel ->
                ConfigFinding(
                    id = rel.id,
                    level = rel.level,
                    evidence = rel.evidence,
                    keys = rel.requiredKeys.sorted(),
                    message = rel.message
                )
            }
    }

    fun evaluate(
        enabled: Map<String, Boolean>,
        dependencies: Map<String, Collection<String>>,
        relations: List<FeatureRelation> = emptyList()
    ): List<ConfigFinding> =
        detectDependencyViolations(enabled, dependencies) + evaluateRelations(enabled, relations)

    /**
     * 预设/导入的防御性归一化：若某开关启用但其显式父依赖未启用，则关闭该子开关，
     * 直到不再存在依赖违例。只改 true→false，不会替用户自动开启任何父项；
     * 返回新 Map，不修改入参。
     */
    fun enforceDependencies(
        enabled: Map<String, Boolean>,
        dependencies: Map<String, Collection<String>>
    ): Map<String, Boolean> {
        val out = LinkedHashMap(enabled)
        repeat(dependencies.size + 1) {
            val findings = detectDependencyViolations(out, dependencies)
            if (findings.isEmpty()) return out
            for (finding in findings) {
                val child = finding.keys.firstOrNull() ?: continue
                out[child] = false
            }
        }
        return out
    }
}
