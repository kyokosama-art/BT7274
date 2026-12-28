package com.bt7274

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Process
import com.bt7274.security.ReportOutcome
import com.bt7274.security.ReportProtocol
import com.bt7274.runtime.HookLifecycle
import com.bt7274.runtime.HookRuntimeRegistry
import org.json.JSONObject
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * TIM 进程内的轻量遥测（Stage 4）。
 *
 * - HookEntry 在进程加载时 setProc(proc)，并在 Application.onCreate 后 attach(app)；
 * - 每个 Hook 安装用 runHook(moduleId, tag, proc) { ... } 包裹：正常返回报告 INSTALLED，
 *   未捕获异常报告 ERROR；模块内部 L.safe 捕获的 MISS 通过 reportMiss 归到当前模块；
 * - 每个进程 attach 后上报一次 heartbeat（模块版本、TIM 版本、pid、proc）；
 * - 通过 ContentResolver.call("content://com.bt7274.config", "report", json) 发到 BT7274 App 进程，
 *   后台线程异步发送，失败静默丢弃，绝不影响 TIM。
 */
object Telemetry {
    const val MODULE_VERSION = "5.2.0"

    @Volatile private var app: Context? = null
    @Volatile private var proc: String = ""
    @Volatile private var heartbeatSent: Boolean = false
    @Volatile private var periodicHeartbeatScheduled: Boolean = false

    private val queue = ConcurrentLinkedQueue<String>()
    private val currentModule = ThreadLocal<String?>()
    private val activeReported = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "BT7274-telemetry").apply { isDaemon = true }
    }
    private val scheduler = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "BT7274-heartbeat").apply { isDaemon = true }
    }

    fun setProc(name: String) {
        if (proc.isEmpty()) proc = name
    }

    /** Application.onCreate 或 LinkRouter 首次拿到 Context 时调用；幂等。 */
    fun attach(ctx: Context, procName: String? = null) {
        if (!procName.isNullOrEmpty() && proc.isEmpty()) proc = procName
        val application = ctx.applicationContext ?: ctx
        if (app == null) app = application
        if (!heartbeatSent) {
            heartbeatSent = true
            queue.add(buildHeartbeat(application))
        }
        if (!periodicHeartbeatScheduled) {
            periodicHeartbeatScheduled = true
            try {
                scheduler.scheduleAtFixedRate({
                    try {
                        val ctx = app ?: return@scheduleAtFixedRate
                        queue.add(buildHeartbeat(ctx))
                        flush()
                    } catch (_: Throwable) {
                    }
                }, 60L, 60L, TimeUnit.SECONDS)
            } catch (_: Throwable) {
            }
        }
        flush()
    }

    private fun buildHeartbeat(ctx: Context): String {
        var timName = ""
        var timCode = 0L
        try {
            val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
            timName = pi.versionName ?: ""
            timCode = if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode.toLong()
        } catch (_: Throwable) {
        }
        return JSONObject().apply {
            put("kind", "heartbeat")
            put("ts", System.currentTimeMillis())
            put("proc", proc.ifEmpty { ctx.packageName })
            put("pid", Process.myPid())
            put("moduleVersion", MODULE_VERSION)
            put("timVersionName", timName)
            put("timVersionCode", timCode)
        }.toString()
    }

    private fun enqueue(json: String) {
        if (queue.size >= 400) queue.poll()
        queue.add(json)
        flush()
    }

    private fun flush() {
        val ctx = app ?: return
        if (queue.isEmpty()) return
        try {
            executor.execute {
                while (true) {
                    val payload = queue.poll() ?: break
                    when (deliver(ctx, payload)) {
                        ReportOutcome.ACCEPTED -> continue
                        ReportOutcome.REJECTED -> {
                            // Provider 明确拒绝（非法 payload/被安全策略拒绝等）：丢弃 poison pill，不重排、不误判成功。
                            continue
                        }
                        ReportOutcome.RETRYABLE -> {
                            // Provider 暂不可用/限流/进程被杀/时钟跳变导致的时间窗口暂未通过（future_timestamp、
                            // stale_state_snapshot）：保留本条，下一次心跳或 LinkRouter.flush 重试，避免永久丢弃。
                            if (queue.size < 400) queue.add(payload)
                            break
                        }
                    }
                }
            }
        } catch (_: Throwable) {
        }
    }

    /** 将一次 ContentResolver.call 的结果分成 accepted / rejected / retryable 三类。 */
    @Suppress("DEPRECATION")
    private fun deliver(ctx: Context, payload: String): ReportOutcome {
        val result: android.os.Bundle? = try {
            ctx.contentResolver.call(Uri.parse("content://com.bt7274.config"), "report", payload, null)
        } catch (_: SecurityException) {
            // Provider 认证失败或主动拒绝：不可重试，避免死循环；正常 TIM 进程不会触发。
            return ReportOutcome.REJECTED
        } catch (_: Throwable) {
            // Provider 未运行/被 force-stop/DeadObjectException 等：可重试。
            return ReportOutcome.RETRYABLE
        }
        if (result == null) return ReportOutcome.RETRYABLE
        // 注意：只有 Bundle 根本不包含 status key 才允许旧 Provider 的 ok 兼容。
        // status 存在但类型错误（如 Int/Boolean/Parcelable）或值为 null，必须 RETRYABLE，不能被 ok=true 误判成 ACCEPTED。
        val statusPresent = try { result.containsKey(ReportProtocol.KEY_STATUS) } catch (_: Throwable) { true }
        val rawStatus: Any? = if (statusPresent) {
            try { result.get(ReportProtocol.KEY_STATUS) } catch (_: Throwable) { null }
        } else null
        val statusValue = rawStatus as? String
        val statusTypeOk = rawStatus is String
        val ok: Boolean? = try {
            if (result.containsKey(ReportProtocol.KEY_OK)) result.get(ReportProtocol.KEY_OK) as? Boolean else null
        } catch (_: Throwable) {
            null
        }
        return ReportProtocol.classifyBundleFields(statusPresent, statusValue, statusTypeOk, ok)
    }

    private fun reportHook(moduleId: String, tag: String, procName: String, status: String, message: String) {
        if (moduleId.isEmpty()) return
        val json = JSONObject().apply {
            put("kind", "hook")
            put("ts", System.currentTimeMillis())
            put("moduleId", moduleId)
            put("hookTag", tag)
            put("proc", procName.ifEmpty { proc })
            put("status", status)
            put("message", message.take(800))
        }.toString()
        enqueue(json)
    }

    /**
     * 包裹一个 Hook 模块安装流程。正常情况下 block 返回即报告 INSTALLED；
     * 模块内部的 L.safe 捕获到 MISS 时由 reportMiss 另记一条 MISS（健康度按最严重状态聚合）。
     */
    fun runHook(moduleId: String, tag: String, procName: String, block: () -> Unit) {
        val prev = currentModule.get()
        currentModule.set(moduleId)
        HookRuntimeRegistry.markResolving(moduleId)
        HookRuntimeRegistry.markInstalling(moduleId)
        try {
            block()
            HookRuntimeRegistry.markInstalled(moduleId)
            reportHook(moduleId, tag, procName, "INSTALLED", "Hook 安装流程完成")
        } catch (t: Throwable) {
            val msg = "${t.javaClass.simpleName}: ${t.message}"
            HookRuntimeRegistry.markFailed(moduleId, t)
            L.log("$tag MISS: $msg")
            reportHook(moduleId, tag, procName, "ERROR", msg)
        } finally {
            currentModule.set(prev)
        }
    }

    /** 供 L.safe 在 catch 中调用；只归属到当前正在 runHook 的模块。 */
    fun reportMiss(tag: String, message: String) {
        val moduleId = currentModule.get() ?: return
        HookRuntimeRegistry.markDegraded(moduleId, "$tag: $message")
        reportHook(moduleId, tag, proc.ifEmpty { "?" }, "MISS", message)
    }

    /**
     * 轻量运行命中记录：先在进程内推进 Runtime 状态；只有从 INSTALLED/其它非 ACTIVE 状态
     * 首次推进到 ACTIVE 时，才向面板上报一次 ACTIVE（每个进程每模块最多一次），避免逐消息 IO。
     */
    fun noteHookHit(moduleId: String, tag: String = "runtime:hit") {
        if (moduleId.isEmpty()) return
        val before = HookRuntimeRegistry.snapshot(moduleId).lifecycle
        HookRuntimeRegistry.recordHit(moduleId)
        val after = HookRuntimeRegistry.snapshot(moduleId).lifecycle
        if (before != HookLifecycle.ACTIVE && after == HookLifecycle.ACTIVE && activeReported.add(moduleId)) {
            reportHook(moduleId, tag, proc.ifEmpty { "?" }, "ACTIVE", "首次运行命中（原方法实际执行证据）")
        }
    }

    /** 显式声明当前环境不支持该模块（只允许运行期确实确认版本/目标不兼容时调用）。 */
    fun reportUnsupported(moduleId: String, tag: String, reason: String) {
        if (moduleId.isEmpty()) return
        HookRuntimeRegistry.markUnsupported(moduleId, reason)
        reportHook(moduleId, tag, proc.ifEmpty { "?" }, "UNSUPPORTED", reason.take(800))
    }

    /** 通用初始化/提示事件。 */
    fun info(tag: String, message: String) {
        val json = JSONObject().apply {
            put("kind", "init")
            put("ts", System.currentTimeMillis())
            put("moduleId", "")
            put("hookTag", tag)
            put("proc", proc)
            put("status", "INFO")
            put("message", message.take(800))
        }.toString()
        enqueue(json)
    }

    /** Stage 6：TIM 进程读取配置后上报“已加载的 41 项布尔快照”，面板据此判断待重启差异。 */
    fun reportApplied(toggles: Map<String, Boolean>) {
        val json = JSONObject().apply {
            put("kind", "applied")
            put("ts", System.currentTimeMillis())
            put("proc", proc)
            put("moduleVersion", MODULE_VERSION)
            put("toggles", JSONObject(toggles as Map<*, *>))
        }.toString()
        enqueue(json)
    }
}
