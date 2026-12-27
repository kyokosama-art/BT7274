package com.bt7274.security

/** resolve 方法 URL 输入约束（纯 Kotlin；不依赖 android.net.Uri，便于 JVM 单测）。 */
object ResolveUrlValidator {
    const val MAX_URL_LENGTH = 4096

    data class Result(val valid: Boolean, val reason: String? = null)

    fun validate(raw: String?): Result {
        if (raw == null) return Result(false, "empty_url")
        if (raw.isEmpty() || raw.isBlank()) return Result(false, "empty_url")
        if (raw.length > MAX_URL_LENGTH) return Result(false, "url_too_long")
        for (ch in raw) {
            if (ch.code < 0x20 || ch.code == 0x7f) return Result(false, "control_character")
            if (ch.isWhitespace()) return Result(false, "whitespace")
        }
        val url = raw
        val sep = url.indexOf("://")
        if (sep <= 0) return Result(false, "invalid_scheme")
        val scheme = url.substring(0, sep).lowercase()
        if (scheme != "http" && scheme != "https") return Result(false, "unsupported_scheme")
        val rest = url.substring(sep + 3)
        val authority = rest.substringBefore('/').substringBefore('?').substringBefore('#')
        if (authority.isBlank()) return Result(false, "missing_host")
        if (rest.any { it == '\\' }) return Result(false, "backslash_not_allowed")
        val hostPort = authority.substringAfterLast('@')
        if (hostPort.isBlank()) return Result(false, "missing_host")
        val host = if (hostPort.startsWith("[")) {
            val end = hostPort.indexOf(']')
            if (end <= 1) return Result(false, "invalid_host")
            hostPort.substring(1, end)
        } else {
            hostPort.substringBefore(':')
        }
        if (host.isBlank()) return Result(false, "missing_host")
        // 端口若非空必须是 1..65535 的数字
        if (!hostPort.startsWith("[") && hostPort.contains(':')) {
            val portText = hostPort.substringAfter(':')
            if (portText.isEmpty() || portText.length > 5 || portText.any { !it.isDigit() }) return Result(false, "invalid_port")
            val port = portText.toIntOrNull() ?: return Result(false, "invalid_port")
            if (port !in 1..65535) return Result(false, "invalid_port")
        }
        return Result(true)
    }
}
