package com.bt7274.runtime

import java.util.concurrent.ConcurrentHashMap

/**
 * BT7274 Hook Runtime 生命周期模型（纯 Kotlin，无 Android 依赖，可由 JVM 测试直接验证）。
 *
 * 关键约束：
 * - INSTALLED 只表示安装流程成功，不能等同于功能已经实际运行；
 * - ACTIVE 只能由显式命中证据（recordHit/markActive）推进；
 * - MISS/DEGRADED 不会被后续 INSTALLED 覆盖，FAILED 不会被降级；
 * - 所有状态更新使用 ConcurrentHashMap.compute 原子完成，调用方不应在 Hook 热路径写磁盘。
 */
enum class HookLifecycle {
    UNINITIALIZED,
    RESOLVING,
    INSTALLING,
    INSTALLED,
    ACTIVE,
    DEGRADED,
    FAILED,
    DISABLED,
    UNSUPPORTED
}

data class HookRuntimeState(
    val moduleId: String,
    val lifecycle: HookLifecycle = HookLifecycle.UNINITIALIZED,
    val targetTimVersion: String = "",
    val classResolved: Boolean? = null,
    val methodResolved: Boolean? = null,
    val installSucceeded: Boolean? = null,
    val hitCount: Long = 0L,
    val lastHitAt: Long = 0L,
    val exceptionCount: Long = 0L,
    val lastExceptionType: String = "",
    val lastMessage: String = "",
    val updatedAt: Long = 0L
)

object HookRuntimeRegistry {
    private val states = ConcurrentHashMap<String, HookRuntimeState>()

    fun snapshot(moduleId: String): HookRuntimeState =
        states[moduleId] ?: HookRuntimeState(moduleId)

    fun all(): Map<String, HookRuntimeState> = states.toMap()

    fun clear() {
        states.clear()
    }

    fun markResolving(moduleId: String, targetTimVersion: String = "", at: Long = System.currentTimeMillis()) {
        update(moduleId, at) { s ->
            s.copy(
                lifecycle = HookLifecycle.RESOLVING,
                targetTimVersion = targetTimVersion.ifEmpty { s.targetTimVersion }
            )
        }
    }

    fun markInstalling(moduleId: String, at: Long = System.currentTimeMillis()) {
        update(moduleId, at) { it.copy(lifecycle = HookLifecycle.INSTALLING) }
    }

    fun markResolved(
        moduleId: String,
        classResolved: Boolean,
        methodResolved: Boolean,
        at: Long = System.currentTimeMillis()
    ) {
        update(moduleId, at) { it.copy(classResolved = classResolved, methodResolved = methodResolved) }
    }

    fun markInstalled(moduleId: String, at: Long = System.currentTimeMillis()) {
        update(moduleId, at) { s ->
            // 安装阶段已报告 MISS/DEGRADED 时保持 DEGRADED；不能由“流程正常返回”洗成 ACTIVE 或正常。
            val lifecycle = when (s.lifecycle) {
                HookLifecycle.DEGRADED, HookLifecycle.FAILED, HookLifecycle.UNSUPPORTED -> s.lifecycle
                else -> HookLifecycle.INSTALLED
            }
            val installSucceeded = if (s.lifecycle == HookLifecycle.FAILED || s.lifecycle == HookLifecycle.UNSUPPORTED) {
                s.installSucceeded
            } else true
            s.copy(lifecycle = lifecycle, installSucceeded = installSucceeded)
        }
    }

    fun markFailed(moduleId: String, throwable: Throwable, at: Long = System.currentTimeMillis()) {
        val type = throwable.javaClass.simpleName.ifEmpty { throwable.javaClass.name }
        val message = throwable.message?.take(300) ?: ""
        update(moduleId, at) { s ->
            s.copy(
                lifecycle = HookLifecycle.FAILED,
                installSucceeded = false,
                exceptionCount = s.exceptionCount + 1,
                lastExceptionType = type,
                lastMessage = message
            )
        }
    }

    fun markDegraded(moduleId: String, message: String, at: Long = System.currentTimeMillis()) {
        update(moduleId, at) { s ->
            val lifecycle = if (s.lifecycle == HookLifecycle.FAILED) HookLifecycle.FAILED else HookLifecycle.DEGRADED
            s.copy(lifecycle = lifecycle, lastMessage = message.take(800))
        }
    }

    /** 只有显式证据才把已安装模块推进到 ACTIVE；其它终态不会被静默提升。 */
    fun markActive(moduleId: String, at: Long = System.currentTimeMillis()) {
        update(moduleId, at) { s ->
            if (s.lifecycle == HookLifecycle.INSTALLED || s.lifecycle == HookLifecycle.ACTIVE) {
                s.copy(lifecycle = HookLifecycle.ACTIVE)
            } else s
        }
    }

    /**
     * 记录一次轻量命中。只增加内存计数；INSTALLED 遇到真实命中才推进到 ACTIVE，
     * DEGRADED/FAILED/UNSUPPORTED 保持原状态，避免用一条命中掩盖已有异常。
     */
    fun recordHit(moduleId: String, at: Long = System.currentTimeMillis()) {
        update(moduleId, at) { s ->
            val lifecycle = if (s.lifecycle == HookLifecycle.INSTALLED) HookLifecycle.ACTIVE else s.lifecycle
            s.copy(
                lifecycle = lifecycle,
                hitCount = s.hitCount + 1,
                lastHitAt = at
            )
        }
    }

    fun markDisabled(moduleId: String, at: Long = System.currentTimeMillis()) {
        update(moduleId, at) { it.copy(lifecycle = HookLifecycle.DISABLED) }
    }

    fun markUnsupported(moduleId: String, reason: String, at: Long = System.currentTimeMillis()) {
        update(moduleId, at) {
            it.copy(lifecycle = HookLifecycle.UNSUPPORTED, lastMessage = reason.take(800))
        }
    }

    private fun update(
        moduleId: String,
        at: Long,
        transform: (HookRuntimeState) -> HookRuntimeState
    ) {
        states.compute(moduleId) { id, old ->
            transform(old ?: HookRuntimeState(id)).copy(updatedAt = at)
        }
    }
}
