package com.bt7274

import android.content.ContentProvider
import android.content.ContentValues
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import com.bt7274.diagnostics.DiagnosticsStore
import com.bt7274.rules.RuleEngine

/**
 * 只读配置 Provider（authority: com.bt7274.config）。
 * 模块 App 的偏好文件在 Android 17 / LSPosed 下可能位于 /data/misc/apexdata/.../prefs/com.bt7274/bt7274.xml，
 * 权限 0660 导致 TIM 进程的 XSharedPreferences 读不到字符串配置（如 linkPkgBili / linkPkgXhs）。
 * TIM 进程中的 LinkRouter 在点击链接时通过 ContentResolver.call() 跨进程向本 Provider 读取最新配置，
 * Provider 运行在 BT7274 App 进程内，读取的是用户输入保存的同一份 SharedPreferences。
 */
class ConfigProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val out = Bundle()
        val ctx = context ?: return out
        val p = ctx.getSharedPreferences(Config.PREFS_NAME, android.content.Context.MODE_PRIVATE)
        when (method) {
            "link" -> {
                out.putString("linkPkgBili", p.getString("linkPkgBili", "") ?: "")
                out.putString("linkPkgXhs", p.getString("linkPkgXhs", "") ?: "")
                out.putString("linkOpenRules", p.getString("linkOpenRules", "") ?: "")
            }
            "bool" -> {
                // 可选：供未来同步布尔开关（当前未使用）
                val key = arg ?: ""
                out.putBoolean(key, p.getBoolean(key, true))
            }
            "report" -> {
                // TIM 进程遥测：心跳 / Hook 状态 / 初始化事件。写入仅本 App 可读的私有诊断存储。
                if (arg != null) DiagnosticsStore.record(ctx, arg)
                out.putBoolean("ok", true)
            }
            "resolve" -> {
                // Stage 7：由模块 App 进程（拥有 QUERY_ALL_PACKAGES）解析链接目标。
                // TIM 进程没有 QUERY_ALL_PACKAGES，PackageManager 看不到仅注册 http 链接但无 launcher 可见性的第三方 APP
                // （例如酷安 com.coolapk.market），导致旧逻辑 isInstalled/resolveActivity 返回空、无法跳转。
                val url = arg ?: ""
                val match = RuleEngine.match(
                    url,
                    p.getString("linkPkgBili", "") ?: "",
                    p.getString("linkPkgXhs", "") ?: "",
                    p.getString("linkOpenRules", "") ?: ""
                )
                if (match == null) {
                    out.putString("mode", "none")
                } else {
                    val pkg = match.packageName
                    out.putString("pkg", pkg)
                    out.putString("source", match.sourceLabel)
                    val pm = ctx.packageManager
                    val installed = runCatching { pm.getApplicationInfo(pkg, 0); true }.getOrDefault(false)
                    if (!installed) {
                        out.putString("mode", "not_installed")
                    } else {
                        val probe = Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(pkg).addCategory(Intent.CATEGORY_BROWSABLE)
                        val resolved = runCatching { pm.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY) }.getOrNull()
                        val ai = resolved?.activityInfo
                        if (ai != null) {
                            out.putString("mode", "deep")
                            out.putString("component", ComponentName(ai.packageName, ai.name).flattenToString())
                        } else {
                            val launch = runCatching { pm.getLaunchIntentForPackage(pkg) }.getOrNull()
                            if (launch != null && launch.component != null) {
                                out.putString("mode", "main")
                                out.putString("component", launch.component!!.flattenToString())
                                out.putString("action", launch.action ?: Intent.ACTION_MAIN)
                                out.putInt("flags", launch.flags)
                            } else {
                                out.putString("mode", "no_entry")
                            }
                        }
                    }
                }
            }
        }
        return out
    }

    override fun getType(uri: Uri): String? = null
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
