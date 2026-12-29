package com.bt7274

import android.content.ContentProvider
import android.content.ContentValues
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import com.bt7274.diagnostics.DiagnosticsStore
import com.bt7274.rules.RuleEngine
import com.bt7274.security.ProviderAccessPolicy
import com.bt7274.security.ReportOutcome
import com.bt7274.security.ReportProtocol
import com.bt7274.security.ResolveUrlValidator
import com.bt7274.security.ReportRateLimiter
import com.bt7274.security.TelemetryPayloadValidator
import com.bt7274.ui.data.FeatureRegistry

/**
 * 模块跨进程配置/遥测 Provider（authority: com.bt7274.config）。
 *
 * Round 2 安全加固：
 *  - 必须保持 exported=true（TIM 是独立 UID 的合法调用方，LSPosed 不会给它模块签名权限）；
 *  - 运行时校验 callingUid：仅自身 UID 或 TIM（UID == TIM 包 UID && getPackagesForUid 含 com.tencent.tim
 *    && com.tencent.tim 当前签名证书 SHA-256 固定匹配）；不再单凭包名/UID 之一；
 *  - 方法级白名单：仅 config / link / resolve / report；删除无调用方的 bool；
 *  - config 只向已认证的自身/TIM 返回 FeatureRegistry 已知布尔开关快照，供
 *    Android 17 / LSPosed 新管理器偏好路径下 TIM 进程无法用 XSharedPreferences 读取时兜底；
 *  - report 输入经 TelemetryPayloadValidator（大小/类型/字段/41 个已知开关 key/事件类型/时间策略）与
 *    ReportRateLimiter（按 UID 限频）；非法 payload 不写 DiagnosticsStore；
 *  - report 返回 accepted / rejected / retry 三态，Telemetry.flush 据此处理，rejected 不会被当成功。
 */
class ConfigProvider : ContentProvider() {

    private val rateLimiter = ReportRateLimiter()

    private val payloadValidator: TelemetryPayloadValidator by lazy {
        val toggleKeys = FeatureRegistry.toggles.map { it.key }.toSet()
        TelemetryPayloadValidator(
            knownToggleKeys = toggleKeys,
            knownModuleIds = FeatureRegistry.modules.map { it.id }.toSet(),
            knownConfigKeys = toggleKeys + TelemetryPayloadValidator.LINK_KEYS
        )
    }

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val ctx = context ?: return retryBundle("provider_no_context")
        val caller = callerSnapshot(ctx)
        val decision = ProviderAccessPolicy.authorize(caller, method)
        if (!decision.allowed) {
            // 身份不通过：不返回数据、不暴露规则/证书细节，交给调用方按 SecurityException 视为 rejected。
            if (decision.role == ProviderAccessPolicy.Role.REJECTED) {
                throw SecurityException("BT7274 ConfigProvider: caller rejected (${decision.reason})")
            }
            // 合法调用方（自身/TIM）访问已禁用/未知方法（如 bool）：明确拒绝，不返回任何数据。
            return rejectedBundle(decision.reason)
        }
        val m = decision.method ?: return rejectedBundle("method_not_allowed")
        val uid = caller.callingUid
        return when (m) {
            ProviderAccessPolicy.Method.CONFIG -> handleConfig(ctx)
            ProviderAccessPolicy.Method.LINK -> handleLink(ctx)
            ProviderAccessPolicy.Method.RESOLVE -> handleResolve(ctx, arg)
            ProviderAccessPolicy.Method.REPORT -> handleReport(ctx, arg, uid)
        }
    }

    /** 只返回已知布尔开关；值与 UI 写入的共享偏好一致，不含链接规则/账号/日志。 */
    private fun handleConfig(ctx: Context): Bundle {
        val p = ctx.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE)
        return Bundle().apply {
            putBoolean("_config_snapshot_v1", true)
            for (toggle in FeatureRegistry.toggles) {
                putBoolean(toggle.key, p.getBoolean(toggle.key, toggle.defaultOn))
            }
        }
    }

    private fun handleLink(ctx: Context): Bundle {
        val p = ctx.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE)
        return Bundle().apply {
            putString("linkPkgBili", p.getString("linkPkgBili", "") ?: "")
            putString("linkPkgXhs", p.getString("linkPkgXhs", "") ?: "")
            putString("linkOpenRules", p.getString("linkOpenRules", "") ?: "")
        }
    }

    private fun handleResolve(ctx: Context, arg: String?): Bundle {
        val urlCheck = ResolveUrlValidator.validate(arg)
        if (!urlCheck.valid) {
            // LinkRouter 对 mode=none 返回 null（保持原浏览器行为），不会因非法输入误跳转。
            return Bundle().apply {
                putString("mode", "none")
                putString("error", urlCheck.reason ?: "invalid_url")
            }
        }
        val url = arg!!
        val p = ctx.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE)
        val out = Bundle()
        val match = RuleEngine.match(
            url,
            p.getString("linkPkgBili", "") ?: "",
            p.getString("linkPkgXhs", "") ?: "",
            p.getString("linkOpenRules", "") ?: ""
        )
        if (match == null) {
            out.putString("mode", "none")
            return out
        }
        val pkg = match.packageName
        out.putString("pkg", pkg)
        out.putString("source", match.sourceLabel)
        val pm = ctx.packageManager
        val installed = runCatching { pm.getApplicationInfo(pkg, 0); true }.getOrDefault(false)
        if (!installed) {
            out.putString("mode", "not_installed")
            return out
        }
        val probe = Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(pkg).addCategory(Intent.CATEGORY_BROWSABLE)
        val resolved = runCatching { pm.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY) }.getOrNull()
        val ai = resolved?.activityInfo
        if (ai != null) {
            out.putString("mode", "deep")
            out.putString("component", ComponentName(ai.packageName, ai.name).flattenToString())
            return out
        }
        val launch = runCatching { pm.getLaunchIntentForPackage(pkg) }.getOrNull()
        if (launch != null && launch.component != null) {
            out.putString("mode", "main")
            out.putString("component", launch.component!!.flattenToString())
            out.putString("action", launch.action ?: Intent.ACTION_MAIN)
            out.putInt("flags", launch.flags)
        } else {
            out.putString("mode", "no_entry")
        }
        return out
    }

    private fun handleReport(ctx: Context, arg: String?, callingUid: Int): Bundle {
        // 两套时基必须分开：
        //  - Payload 的 ts 是 Unix wall-clock（协议不变，用于诊断时间与状态快照新鲜度）；
        //  - ReportRateLimiter 只用单调 elapsedRealtime，系统时间回拨不会让旧窗口时间戳无法清理。
        val nowWall = System.currentTimeMillis()
        val nowElapsed = SystemClock.elapsedRealtime()
        if (!rateLimiter.allowRequest(callingUid, nowElapsed)) return retryBundle("rate_limited")
        val validated = payloadValidator.validate(arg, nowWall)
        if (!validated.accepted || validated.normalized == null) {
            // 时钟跳变导致的 future_timestamp / stale_state_snapshot 仍受时间限制（不接收），
            // 但返回 retry 而非 rejected，Telemetry.flush 会保留重试而不是永久丢弃。
            return when (ReportProtocol.rejectionOutcome(validated.retryable)) {
                ReportOutcome.RETRYABLE -> retryBundle(validated.reason ?: "retryable_validation")
                else -> rejectedBundle(validated.reason ?: "invalid_payload")
            }
        }
        val kind = validated.kind ?: return rejectedBundle("invalid_kind")
        if (kind == "heartbeat" || kind == "applied") {
            if (!rateLimiter.allowStateSnapshot(callingUid, nowElapsed)) return retryBundle("rate_limited_state")
        }
        return try {
            DiagnosticsStore.record(ctx, validated.normalized)
            acceptedBundle(kind)
        } catch (_: Throwable) {
            // 存储异常属于可重试失败，不能误判为 accepted。
            retryBundle("storage_error")
        }
    }

    private fun callerSnapshot(ctx: Context): ProviderAccessPolicy.CallerSnapshot {
        val callingUid = Binder.getCallingUid()
        val ownUid = Process.myUid()
        val pm = ctx.packageManager
        val packages = try {
            pm.getPackagesForUid(callingUid)?.toSet() ?: emptySet()
        } catch (_: Throwable) {
            emptySet()
        }
        val timUid: Int? = try {
            if (Build.VERSION.SDK_INT >= 33) {
                pm.getPackageUid(ProviderAccessPolicy.TARGET_PACKAGE, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageUid(ProviderAccessPolicy.TARGET_PACKAGE, 0)
            }
        } catch (_: Throwable) {
            null
        }
        val signers = if (timUid != null) timSignerDigests(pm, ProviderAccessPolicy.TARGET_PACKAGE) else emptyList()
        return ProviderAccessPolicy.CallerSnapshot(
            callingUid = callingUid,
            ownUid = ownUid,
            packagesForCallingUid = packages,
            timPackageUid = timUid,
            timSignerSha256s = signers
        )
    }

    /** 只有真实证书摘要参与策略；任何 PackageManager 读取失败都返回空列表 → TIM 调用被 fail-closed 拒绝。 */
    private fun timSignerDigests(pm: PackageManager, pkg: String): List<String> {
        return try {
            if (Build.VERSION.SDK_INT >= 28) {
                val info = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
                val signingInfo = info.signingInfo ?: return emptyList()
                val signatures = signingInfo.apkContentsSigners ?: return emptyList()
                signatures.map { ProviderAccessPolicy.sha256Hex(it.toByteArray()) }
            } else {
                @Suppress("DEPRECATION")
                val info = pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES)
                info.signatures?.map { ProviderAccessPolicy.sha256Hex(it.toByteArray()) } ?: emptyList()
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun acceptedBundle(kind: String): Bundle = Bundle().apply {
        putBoolean(ReportProtocol.KEY_OK, true)
        putString(ReportProtocol.KEY_STATUS, ReportProtocol.STATUS_ACCEPTED)
        putString(ReportProtocol.KEY_KIND, kind)
    }

    private fun rejectedBundle(reason: String): Bundle = Bundle().apply {
        putBoolean(ReportProtocol.KEY_OK, false)
        putString(ReportProtocol.KEY_STATUS, ReportProtocol.STATUS_REJECTED)
        putString(ReportProtocol.KEY_REASON, reason)
    }

    private fun retryBundle(reason: String): Bundle = Bundle().apply {
        putBoolean(ReportProtocol.KEY_OK, false)
        putString(ReportProtocol.KEY_STATUS, ReportProtocol.STATUS_RETRY)
        putString(ReportProtocol.KEY_REASON, reason)
    }

    override fun getType(uri: Uri): String? = null
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
