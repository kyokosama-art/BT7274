package com.bt7274.update

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * GitHub Releases 更新器（无第三方依赖，纯 HttpURLConnection + org.json）。
 * 仓库：kyokosama-art/BT7274；发布新版本时在 GitHub Releases 上传签名 APK（tag 形如 v2.9）。
 *
 * 安全基线（Flagship Evolution Stage G）：
 * - 只允许 HTTPS 且域名属于 GitHub 更新白名单，重定向逐跳校验；
 * - API/校验和响应与 APK 下载均设大小上限；
 * - APK 必须带可解析的 SHA-256（asset digest 或 SHA256SUMS 校验和附件），下载后强制比对；
 * - 安装前校验包名、versionName/versionCode、当前应用与下载 APK 的签名证书一致；
 * - 缺失摘要/摘要不匹配/签名不一致一律拒绝，不进入安装器。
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
        val apkSize: Long,
        val apkSha256: String? = null
    )

    data class CheckResult(val release: ReleaseInfo?, val error: String?)

    @Suppress("DEPRECATION")
    fun versionCodeOf(pi: PackageInfo): Long =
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

    fun formatSize(bytes: Long): String = UpdaterSecurity.formatSize(bytes)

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

    private fun readLimited(stream: InputStream?, maxBytes: Long): String {
        if (stream == null) return ""
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        var total = 0L
        stream.use { input ->
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                total += n
                if (total > maxBytes) throw IOException("响应内容超过上限")
                out.write(buf, 0, n)
            }
        }
        return out.toString("UTF-8")
    }

    /**
     * 建立安全的 HTTP(S) 连接：只允许 https + 白名单域名，手动跟随最多 5 次重定向，
     * 每一跳都重新校验协议/域名/端口。调用方负责 disconnect。
     */
    private fun openSecureConnection(url: String, accept: String): HttpURLConnection {
        var current = url
        var redirects = 0
        while (true) {
            if (!UpdaterSecurity.isAllowedDownloadUrl(current)) throw IOException("不安全的更新地址")
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 30000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", UA)
                setRequestProperty("Accept", accept)
            }
            val code = try {
                conn.responseCode
            } catch (t: Throwable) {
                conn.disconnect()
                throw t
            }
            if (code in setOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                val next = UpdaterSecurity.resolveRedirect(current, location)
                    ?: throw IOException("不安全的更新重定向")
                redirects++
                if (redirects > UpdaterSecurity.MAX_REDIRECTS) throw IOException("更新重定向次数过多")
                current = next
                continue
            }
            return conn
        }
    }

    private fun httpGet(url: String, accept: String): Pair<Int, String> {
        val conn = openSecureConnection(url, accept)
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            return code to readLimited(stream, UpdaterSecurity.MAX_METADATA_BYTES)
        } finally {
            conn.disconnect()
        }
    }

    private fun fetchChecksum(checksumUrl: String?, apkName: String): String? {
        if (checksumUrl.isNullOrBlank()) return null
        return try {
            val (code, body) = httpGet(checksumUrl, "text/plain")
            if (code != 200) null else UpdaterSecurity.checksumForAsset(body, apkName)
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * 读取 GitHub 最近 releases（数组，按发布时间倒序），取第一个非 draft：
     * 优先非 prerelease；如果没有正式版则取最新 prerelease。不要求 GITHUB_TOKEN（匿名限 60 次/小时/IP）。
     * APK 摘要来源：asset.digest（sha256:...）优先；否则尝试同名 .sha256/SHA256SUMS 附件。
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
            var apkSha256: String? = null
            var checksumUrl: String? = null
            val assets: JSONArray? = rel.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val a = assets.optJSONObject(i) ?: continue
                    val n = a.optString("name", "")
                    if (!n.endsWith(".apk", ignoreCase = true)) continue
                    val isPreferred = n.startsWith("BT7274", ignoreCase = true)
                    // 优先 BT7274 开头的签名 APK；跳过明显的 unsigned/debug 包（若同时存在正式包）
                    if (apkUrl == null || isPreferred) {
                        apkUrl = a.optString("browser_download_url", "").takeIf { it.isNotBlank() }
                        apkName = n
                        apkSize = a.optLong("size", 0L)
                        apkSha256 = UpdaterSecurity.normalizeSha256(a.optString("digest", ""))
                        if (isPreferred) break
                    }
                }
            }
            if (apkUrl == null || apkName == null) {
                return CheckResult(null, "Release 没有可用的 APK 附件")
            }
            if (apkSha256 == null && assets != null) {
                val candidates = setOf(
                    "$apkName.sha256".lowercase(),
                    "sha256sums",
                    "sha256sums.txt",
                    "checksums.txt"
                )
                for (i in 0 until assets.length()) {
                    val a = assets.optJSONObject(i) ?: continue
                    val n = a.optString("name", "")
                    if (n.lowercase() in candidates) {
                        checksumUrl = a.optString("browser_download_url", "").takeIf { it.isNotBlank() }
                        if (checksumUrl != null) break
                    }
                }
                apkSha256 = fetchChecksum(checksumUrl, apkName)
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
                    apkSize = apkSize,
                    apkSha256 = apkSha256
                ), null
            )
        } catch (t: Throwable) {
            CheckResult(null, "网络错误：${t.javaClass.simpleName}${t.message?.let { " $it" } ?: ""}")
        }
    }

    /**
     * 下载 APK 到 dest；强制校验 expectedSha256；先写 .part 再改名，失败不会留下半截 APK。
     * 重定向/协议/域名每跳校验；Content-Length 与实际字节数都受 MAX_APK_BYTES 限制。
     */
    fun downloadApk(
        url: String,
        dest: File,
        expectedSha256: String?,
        onProgress: (Int) -> Unit
    ): File {
        val expected = UpdaterSecurity.normalizeSha256(expectedSha256)
            ?: throw IOException("缺少有效的 SHA-256 摘要，拒绝下载")
        val dir = dest.parentFile ?: throw IOException("no parent dir")
        if (!dir.exists()) dir.mkdirs()
        val tmp = File(dir, dest.name + ".part")
        var completed = false
        try {
            val conn = openSecureConnection(url, "application/octet-stream")
            try {
                val code = conn.responseCode
                if (code !in 200..299) throw IOException("HTTP $code")
                val total = conn.contentLengthLong
                if (total > UpdaterSecurity.MAX_APK_BYTES) throw IOException("APK 超过大小上限")
                conn.inputStream.use { input ->
                    tmp.outputStream().use { output ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        var lastPct = -1
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            done += n
                            if (done > UpdaterSecurity.MAX_APK_BYTES) throw IOException("APK 超过大小上限")
                            output.write(buf, 0, n)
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
            if (!tmp.exists() || !UpdaterSecurity.isApkSizeAcceptable(tmp.length())) {
                throw IOException("下载结果为空或大小异常")
            }
            val actual = UpdaterSecurity.sha256Hex(tmp)
            if (actual != expected) {
                throw IOException("APK SHA-256 校验失败")
            }
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
            completed = true
            onProgress(100)
            return dest
        } finally {
            if (!completed) tmp.delete()
        }
    }

    private fun signerDigests(info: PackageInfo?): List<String> {
        if (info == null) return emptyList()
        return try {
            if (Build.VERSION.SDK_INT >= 28) {
                val signingInfo = info.signingInfo ?: return emptyList()
                val signers = signingInfo.apkContentsSigners ?: return emptyList()
                signers.map { UpdaterSecurity.sha256Hex(it.toByteArray()) }.filter { it.isNotEmpty() }.distinct().sorted()
            } else {
                @Suppress("DEPRECATION")
                val signatures = info.signatures ?: return emptyList()
                signatures.map { UpdaterSecurity.sha256Hex(it.toByteArray()) }.filter { it.isNotEmpty() }.distinct().sorted()
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun currentSignerDigests(pm: PackageManager, pkg: String): List<String> {
        return try {
            if (Build.VERSION.SDK_INT >= 28) {
                signerDigests(pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES))
            } else {
                @Suppress("DEPRECATION")
                signerDigests(pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES))
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun archiveSignerDigests(pm: PackageManager, path: String): List<String> {
        return try {
            if (Build.VERSION.SDK_INT >= 28) {
                signerDigests(pm.getPackageArchiveInfo(path, PackageManager.GET_SIGNING_CERTIFICATES))
            } else {
                @Suppress("DEPRECATION")
                signerDigests(pm.getPackageArchiveInfo(path, PackageManager.GET_SIGNATURES))
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    /**
     * 校验下载的 APK：大小、SHA-256、有效 APK、包名、versionName/versionCode、签名证书。
     * 返回 null 表示通过，否则返回中文错误原因。
     */
    fun validateDownloadedApk(
        ctx: Context,
        file: File,
        expectedVersionName: String? = null,
        expectedSha256: String? = null
    ): String? {
        if (!file.exists() || !UpdaterSecurity.isApkSizeAcceptable(file.length())) {
            return "下载文件为空或大小异常"
        }
        val expected = UpdaterSecurity.normalizeSha256(expectedSha256)
            ?: return "缺少有效的 SHA-256 摘要，拒绝安装"
        val actual = try {
            UpdaterSecurity.sha256Hex(file)
        } catch (_: Throwable) {
            return "计算 APK SHA-256 失败"
        }
        if (actual != expected) return "APK SHA-256 校验失败"

        val flags = if (Build.VERSION.SDK_INT >= 28) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
        val info = try {
            ctx.packageManager.getPackageArchiveInfo(file.absolutePath, flags)
        } catch (t: Throwable) {
            return "解析 APK 失败：${t.javaClass.simpleName}"
        } ?: return "下载的文件不是有效 APK"
        if (info.packageName != ctx.packageName) return "APK 包名不匹配（${info.packageName}）"
        if (!expectedVersionName.isNullOrBlank() && info.versionName != expectedVersionName) {
            return "APK versionName=${info.versionName} 与 Release 版本 $expectedVersionName 不一致"
        }
        val code = versionCodeOf(info)
        if (code <= currentVersionCode(ctx)) return "APK versionCode=$code 不高于当前版本"

        val pm = ctx.packageManager
        val pinnedSigner = listOf(UpdaterSecurity.EXPECTED_RELEASE_SIGNER_SHA256)
        val expectedSigners = currentSignerDigests(pm, ctx.packageName)
        if (expectedSigners.isEmpty()) return "无法读取当前应用签名证书，拒绝安装"
        if (expectedSigners != pinnedSigner) return "当前应用签名证书不是预期发布证书，拒绝自动更新"
        val archiveSigners = archiveSignerDigests(pm, file.absolutePath)
        if (archiveSigners.isEmpty()) return "无法读取下载 APK 的签名证书，拒绝安装"
        if (archiveSigners != pinnedSigner) return "APK 签名证书与预期发布证书不一致，拒绝安装"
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
