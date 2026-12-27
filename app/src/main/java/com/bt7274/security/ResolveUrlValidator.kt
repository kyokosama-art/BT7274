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
            // 真正的 IPv6 字面量语法校验（纯字符串解析，不解析主机名、不做任何 DNS 查询）。
            if (!isValidIpv6Literal(inner)) return Result(false, "invalid_ipv6")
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
        if (portText.isEmpty() || portText.length > 5 || portText.any { !isAsciiDigit(it) }) return false
        val port = portText.toIntOrNull() ?: return false
        return port in 1..65535
    }

    /**
     * 纯 Kotlin IPv6 字面量语法验证（不调用 InetAddress/不做 DNS）。
     * 覆盖：完整 8 组、单次 "::" 压缩（含 0 组全压缩 "::"）、IPv4-mapped/embedded 末段点分 IPv4、前缀零；
     * 拒绝：多个 "::"、超过 8 组、组内非十六进制/超过 4 位、空组与错误冒号组合、IPv4 不在最后或非法 IPv4。
     */
    fun isValidIpv6Literal(address: String): Boolean {
        if (address.isEmpty()) return false
        // 仅允许十六进制、冒号和 IPv4 点号；其他字符（含 zone %、空格）直接拒绝。
        if (address.any { !(isAsciiDigit(it) || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.') }) return false
        val firstCompression = address.indexOf("::")
        val hasCompression = firstCompression >= 0
        if (hasCompression && firstCompression != address.lastIndexOf("::")) return false // 多个 "::" 或 ":::"
        val leftPart: String
        val rightPart: String
        if (hasCompression) {
            leftPart = address.substring(0, firstCompression)
            rightPart = address.substring(firstCompression + 2)
        } else {
            leftPart = address
            rightPart = ""
        }
        // "::" 两侧只允许是空的或完整的组字符串；单冒号开头/结尾（如 ":1::2"、"1::2:"）均为非法。
        if (hasCompression) {
            if (leftPart.startsWith(":") || leftPart.endsWith(":")) return false
            if (rightPart.startsWith(":") || rightPart.endsWith(":")) return false
        } else {
            if (leftPart.startsWith(":") || leftPart.endsWith(":") || leftPart.isEmpty()) return false
        }
        val leftCount = if (leftPart.isEmpty()) 0 else countIpv6Groups(leftPart, allowIpv4Last = !hasCompression)
        if (leftCount < 0) return false
        val rightCount = if (rightPart.isEmpty()) 0 else countIpv6Groups(rightPart, allowIpv4Last = hasCompression)
        if (rightCount < 0) return false
        val total = leftCount + rightCount
        return if (hasCompression) total <= 7 else total == 8
    }

    /** 返回该段占用的 16-bit 组数（IPv4 末段占 2 组）；非法返回 -1。 */
    private fun countIpv6Groups(part: String, allowIpv4Last: Boolean): Int {
        val groups = part.split(':')
        var count = 0
        for (i in groups.indices) {
            val g = groups[i]
            if (g.isEmpty()) return -1 // 中间空组（如 "1::" 已被拆分，这里的空组是非法 ":::"/前导/尾随残留）
            if (g.contains('.')) {
                if (!allowIpv4Last || i != groups.lastIndex) return -1
                if (!isValidIpv4(g)) return -1
                count += 2
            } else {
                if (g.length > 4 || g.any { !(isAsciiDigit(it) || it in 'a'..'f' || it in 'A'..'F') }) return -1
                count += 1
            }
            if (count > 8) return -1
        }
        return count
    }

    private fun isValidIpv4(s: String): Boolean {
        val parts = s.split('.')
        if (parts.size != 4) return false
        for (p in parts) {
            if (p.isEmpty() || p.length > 3 || p.any { !isAsciiDigit(it) }) return false
            if (p.length > 1 && p[0] == '0') return false // 避免八进制歧义
            val v = p.toIntOrNull() ?: return false
            if (v !in 0..255) return false
        }
        return true
    }

    /** 只承认 ASCII 0-9；Char.isDigit() 会接受阿拉伯-印度数字/全角数字等 Unicode Nd 字符，不能用于 URI 字面量。 */
    private fun isAsciiDigit(c: Char): Boolean = c in '0'..'9'
}
