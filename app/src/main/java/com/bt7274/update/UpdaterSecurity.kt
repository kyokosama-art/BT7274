package com.bt7274.update

import java.io.File
import java.io.FileInputStream
import java.net.URI
import java.security.MessageDigest
import java.util.Locale

/**
 * Updater 的纯 Kotlin 安全策略（可 JVM 单测，无 Android 依赖）。
 *
 * 设计原则：
 * - 只接受约定 GitHub 域名的 HTTPS 下载/重定向；
 * - 下载 APK 必须有可解析的 SHA-256，且流式/落盘后再次校验；
 * - 大小边界同时覆盖 Content-Length 与实际字节数；
 * - 不信任文件名或 URL 单独作为身份依据，Android 层还会校验包名、版本和签名证书。
 */
object UpdaterSecurity {
    const val MIN_APK_BYTES = 1024L
    const val MAX_APK_BYTES = 100L * 1024L * 1024L
    const val MAX_REDIRECTS = 5
    const val MAX_METADATA_BYTES = 2L * 1024L * 1024L
    /** 现有 BT7274 发布签名证书 SHA-256（CN=kyokosama；不因更新器而轮换）。 */
    const val EXPECTED_RELEASE_SIGNER_SHA256 = "9ac4b32d1b4d3dc93d822767d5ed9c5aee9bfc61e1aab49fc92f608043899498"

    private val SHA256_HEX = Regex("^[0-9a-f]{64}$")
    private val WHITESPACE = Regex("\\s+")

    fun normalizeSha256(raw: String?): String? {
        if (raw == null) return null
        var s = raw.trim()
        if (s.startsWith("sha256:", ignoreCase = true)) s = s.substring(7)
        s = s.lowercase(Locale.ROOT)
        return s.takeIf { SHA256_HEX.matches(it) }
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val out = CharArray(digest.size * 2)
        val hex = "0123456789abcdef"
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xff
            out[i * 2] = hex[v ushr 4]
            out[i * 2 + 1] = hex[v and 0x0f]
        }
        return String(out)
    }

    fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                digest.update(buf, 0, n)
            }
        }
        val bytes = digest.digest()
        val out = CharArray(bytes.size * 2)
        val hex = "0123456789abcdef"
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xff
            out[i * 2] = hex[v ushr 4]
            out[i * 2 + 1] = hex[v and 0x0f]
        }
        return String(out)
    }

    /**
     * 解析标准 sha256sum 文本（`<hex>  filename` / `<hex> *filename`，支持 `sha256:` 前缀）。
     * 返回以小写文件名（去掉目录前缀）为 key 的映射；未知/畸形行忽略。
     */
    fun parseChecksums(text: String?): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        if (text == null) return out
        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val tokens = line.split(WHITESPACE)
            if (tokens.size < 2) continue
            val hash = normalizeSha256(tokens[0]) ?: continue
            val name = tokens[1].removePrefix("*").substringAfterLast('/').substringAfterLast('\\')
            if (name.isEmpty()) continue
            out[name.lowercase(Locale.ROOT)] = hash
        }
        return out
    }

    fun checksumForAsset(checksumText: String?, assetName: String?): String? {
        if (assetName.isNullOrBlank()) return null
        return parseChecksums(checksumText)[assetName.lowercase(Locale.ROOT)]
    }

    fun isAllowedHost(host: String?): Boolean {
        val h = host?.trim()?.lowercase(Locale.ROOT) ?: return false
        if (h.isEmpty()) return false
        return h == "github.com" || h == "api.github.com" || h.endsWith(".githubusercontent.com")
    }

    /** 仅允许 HTTPS + 约定 GitHub 域名 + 无 userinfo + 默认/443 端口；拒绝明文和任意域名。 */
    fun isAllowedDownloadUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return try {
            val uri = URI(url.trim())
            if (!uri.scheme.equals("https", ignoreCase = true)) return false
            if (uri.userInfo != null) return false
            val port = uri.port
            if (port != -1 && port != 443) return false
            isAllowedHost(uri.host)
        } catch (_: Throwable) {
            false
        }
    }

    /** 解析并验证重定向目标；相对 Location 按当前 URL 解析，任何非 HTTPS/非白名单目标返回 null。 */
    fun resolveRedirect(currentUrl: String, location: String?): String? {
        if (location.isNullOrBlank()) return null
        return try {
            val resolved = URI(currentUrl).resolve(location.trim()).toString()
            resolved.takeIf { isAllowedDownloadUrl(it) }
        } catch (_: Throwable) {
            null
        }
    }

    fun isApkSizeAcceptable(size: Long): Boolean = size in MIN_APK_BYTES..MAX_APK_BYTES

    public fun formatSize(bytes: Long): String {
        if (bytes <= 0) return "未知大小"
        val mb = bytes / 1024.0 / 1024.0
        return if (mb >= 1) String.format(Locale.ROOT, "%.2f MB", mb)
        else String.format(Locale.ROOT, "%.0f KB", bytes / 1024.0)
    }
}
