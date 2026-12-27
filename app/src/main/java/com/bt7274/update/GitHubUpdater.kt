package com.bt7274.update

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * GitHub Releases 更新器（无第三方依赖，纯 HttpURLConnection + org.json）。
 * 仓库：kyokosama-art/BT7274；发布新版本时在 GitHub Releases 上传签名 APK（tag 形如 v2.9）。
 */
object GitHubUpdater {
    const val REPO = "kyokosama-art/BT7274"
    private const val API_RELEASES = "https://api.github.com/repos/kyokosama-art/BT7274/releases?per_page=10"
    private const val UA = "BT7274-Updater"

    data class ReleaseInfo(
        val version: String,
        val tag: String,
        val name: String,
        val notes: String,
        val htmlUrl: String,
        val apkUrl: String?,
        val apkName: String?,
        val apkSize: Long
    )

    data class CheckResult(val release: ReleaseInfo?, val error: String?)

    @Suppress("DEPRECATION")
    fun versionCodeOf(pi: android.content.pm.PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()

    fun currentVersionName(ctx: Context): String {
        return try {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"
        } catch (_: Throwable) {
            "?"
        }
    }

    fun currentVersionCode(ctx: Context): Long {
        return try {
            versionCodeOf(ctx.packageManager.getPackageInfo(ctx.packageName, 0))
        } catch (_: Throwable) {
            0L
        }
    }

    fun formatSize(bytes: Long): String {
        if (bytes <= 0) return "未知大小"
        val mb = bytes / 1024.0 / 1024.0
        return if (mb >= 1) String.format("%.2f MB", mb) else String.format("%.0f KB", bytes / 1024.0)
    }

    /** 解析 "v2.9" / "2.9.1" / "2.10-beta" 这类版本号为数字数组比较 */
    fun parseVersion(v: String): List<Int> =
        Regex("\\d+").findAll(v).map { it.value.toIntOrNull() ?: 0 }.toList()

    fun isNewer(remote: String, current: String): Boolean {
        val a = parseVersion(remote)
        val b = parseVersion(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private fun httpGet(url: String, accept: String): Pair<Int, String> {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12000
            readTimeout = 20000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", UA)
            setRequestProperty("Accept", accept)
        }
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            return code to text
        } finally {
            conn.disconnect()
        }
    }

    /**
     * 读取 GitHub 最近 releases（数组，按发布时间倒序），取第一个非 draft：
     * 优先非 prerelease；如果没有正式版则取最新 prerelease。不要求 GITHUB_TOKEN（匿名限 60 次/小时/IP）。
     */
    fun checkLatest(): CheckResult {
        return try {
            val (code, body) = httpGet(API_RELEASES, "application/vnd.github+json")
            if (code == 403 || code == 429) return CheckResult(null, "GitHub API 限流（HTTP $code），请稍后再试")
            if (code != 200) return CheckResult(null, "GitHub 返回 HTTP $code")
            val arr = JSONArray(body)
            if (arr.length() == 0) return CheckResult(null, "GitHub 仓库还没有发布 Release")
            var chosen: JSONObject? = null
            var fallback: JSONObject? = null
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (o.optBoolean("draft", false)) continue
                if (fallback == null) fallback = o
                if (!o.optBoolean("prerelease", false)) { chosen = o; break }
            }
            val rel = chosen ?: fallback ?: return CheckResult(null, "没有可用的 Release")
            val tag = rel.optString("tag_name", "").trim()
            val version = tag.trimStart('v', 'V')
            if (version.isBlank()) return CheckResult(null, "Release 缺少 tag_name")
            var apkUrl: String? = null
            var apkName: String? = null
            var apkSize = 0L
            val assets: JSONArray? = rel.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val a = assets.optJSONObject(i) ?: continue
                    val n = a.optString("name", "")
                    if (!n.endsWith(".apk", ignoreCase = true)) continue
                    // 优先 BT7274 开头的签名 APK；跳过明显的 unsigned/debug 包（若同时存在正式包）
                    if (apkUrl == null || n.startsWith("BT7274", ignoreCase = true)) {
                        apkUrl = a.optString("browser_download_url", "").takeIf { it.isNotBlank() }
                        apkName = n
                        apkSize = a.optLong("size", 0L)
                        if (n.startsWith("BT7274", ignoreCase = true)) break
                    }
                }
            }
            CheckResult(
                ReleaseInfo(
                    version = version,
                    tag = tag,
                    name = rel.optString("name", tag),
                    notes = rel.optString("body", ""),
                    htmlUrl = rel.optString("html_url", "https://github.com/$REPO/releases"),
                    apkUrl = apkUrl,
                    apkName = apkName,
                    apkSize = apkSize
                ), null
            )
        } catch (t: Throwable) {
            CheckResult(null, "网络错误：${t.javaClass.simpleName}${t.message?.let { " $it" } ?: ""}")
        }
    }

    /** 下载 APK 到 dest；先写 .part 再改名，失败不会留下半截 APK。 */
    fun downloadApk(url: String, dest: File, onProgress: (Int) -> Unit): File {
        val dir = dest.parentFile ?: throw IOException("no parent dir")
        if (!dir.exists()) dir.mkdirs()
        val tmp = File(dir, dest.name + ".part")
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 30000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", UA)
            setRequestProperty("Accept", "application/octet-stream")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: 0L
            conn.inputStream.use { input ->
                tmp.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var lastPct = -1
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                        done += n
                        if (total > 0) {
                            val pct = ((done * 100) / total).toInt().coerceIn(0, 100)
                            if (pct != lastPct) { lastPct = pct; onProgress(pct) }
                        }
                    }
                    output.flush()
                }
            }
        } finally {
            conn.disconnect()
        }
        if (!tmp.exists() || tmp.length() <= 0L) {
            tmp.delete()
            throw IOException("下载结果为空")
        }
        if (dest.exists()) dest.delete()
        if (!tmp.renameTo(dest)) {
            tmp.copyTo(dest, overwrite = true)
            tmp.delete()
        }
        onProgress(100)
        return dest
    }

    /**
     * 校验下载的 APK：必须是有效 APK、包名 com.bt7274、versionCode 高于当前版本。
     * 返回 null 表示通过，否则返回中文错误原因。
     */
    fun validateDownloadedApk(ctx: Context, file: File): String? {
        if (!file.exists() || file.length() < 1024) return "下载文件为空或过小"
        val info = try {
            ctx.packageManager.getPackageArchiveInfo(file.absolutePath, 0)
        } catch (t: Throwable) {
            return "解析 APK 失败：${t.javaClass.simpleName}"
        } ?: return "下载的文件不是有效 APK"
        if (info.packageName != ctx.packageName) return "APK 包名不匹配（${info.packageName}）"
        val code = versionCodeOf(info)
        if (code <= currentVersionCode(ctx)) return "APK versionCode=$code 不高于当前版本"
        return null
    }

    /**
     * 拉起系统安装器。返回 true 表示已启动安装界面；false 表示已跳转到“安装未知应用”授权页，
     * 用户授权返回后调用方应再次调用本方法（pending apk 仍在）。
     */
    fun installApk(ctx: Context, file: File): Boolean {
        if (Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls()) {
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(intent)
            return false
        }
        val uri = Uri.parse("content://${ctx.packageName}.update/${Uri.encode(file.name)}")
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            clipData = ClipData.newRawUri("apk", uri)
        }
        ctx.startActivity(intent)
        return true
    }
}
