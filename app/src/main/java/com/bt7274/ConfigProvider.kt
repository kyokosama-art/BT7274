package com.bt7274

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import com.bt7274.diagnostics.DiagnosticsStore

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
        }
        return out
    }

    override fun getType(uri: Uri): String? = null
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
