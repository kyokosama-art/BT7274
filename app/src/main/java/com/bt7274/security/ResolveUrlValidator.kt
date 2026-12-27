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
        if (hostPort.startsWith("[")) {
            val end = hostPort.indexOf(']')
            if (end < 0) return Result(false, "invalid_bracket")
            if (end <= 1) return Result(false, "invalid_host")
            val inner = hostPort.substring(1, end)
            // IPv6 字面量：仅允许十六进制、冒号与 IPv4 映射点号；必须含冒号（排除 [example.com]）。
            if (!inner.contains(':') || inner.any { !(it.isDigit() || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.') }) {
                return Result(false, "invalid_ipv6")
            }
            val tail = hostPort.substring(end + 1)
            if (tail.isNotEmpty()) {
                // ']' 右侧只允许空字符串，或 ':' + 合法的 1..65535 端口；不能跳过端口/尾随字符检查。
                if (!tail.startsWith(":")) return Result(false, "invalid_ipv6_suffix")
                if (!validPort(tail.substring(1))) return Result(false, "invalid_port")
            }
            return Result(true)
        }
        // 非方括号形式出现任何方括号都是非法 authority（未闭合/错位/尾随括号）。
        if (hostPort.any { it == '[' || it == ']' }) return Result(false, "invalid_bracket")
        val host = hostPort.substringBefore(':')
        if (host.isBlank()) return Result(false, "missing_host")
        if (hostPort.contains(':')) {
            if (!validPort(hostPort.substringAfter(':'))) return Result(false, "invalid_port")
        }
        return Result(true)
    }

    private fun validPort(portText: String): Boolean {
        if (portText.isEmpty() || portText.length > 5 || portText.any { !it.isDigit() }) return false
        val port = portText.toIntOrNull() ?: return false
        return port in 1..65535
    }
}
