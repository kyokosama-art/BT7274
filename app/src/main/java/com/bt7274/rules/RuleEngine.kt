package com.bt7274.rules

import android.net.Uri

/**
 * 链接路由的纯匹配/校验逻辑。UI 规则中心、URL 测试器与 TIM 进程内的 LinkRouter 共用本文件，
 * 保证“测试结果”与“实际点击行为”一致。
 *
 * 规则存储保持 v3.4 格式：
 *   linkPkgBili  String   第三方哔哩哔哩包名
 *   linkPkgXhs   String   小红书国际版包名
 *   linkOpenRules String  每行一个 domain=package；空行/# 开头为注释；非法行忽略并可在规则中心查看原因
 *
 * 匹配优先级：自定义规则（按行序，第一个命中）→ 内置哔哩哔哩 → 内置小红书 → 默认系统浏览器。
 */
object RuleEngine {
    val BILI_DOMAINS = listOf("bilibili.com", "b23.tv", "bili2233.cn", "bili22.cn", "bili33.cn")
    val XHS_DOMAINS = listOf("xiaohongshu.com", "xhslink.com", "xhs.cn", "xiaohongshu.net")

    private val PKG_RE = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$")
    private val DOMAIN_RE = Regex("^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+$")

    enum class Source(val label: String) {
        CUSTOM("自定义规则"),
        BILIBILI("内置规则 · 哔哩哔哩"),
        XHS("内置规则 · 小红书"),
        NONE("默认处理")
    }

    data class ParsedRule(
        val lineIndex: Int,       // 0-based line number in linkOpenRules (for CRUD)
        val domain: String,
        val packageName: String,
        val rawLine: String
    )

    data class RuleError(val lineIndex: Int, val rawLine: String, val reason: String)

    data class ExtraRules(val rules: List<ParsedRule>, val errors: List<RuleError>)

    data class Match(
        val url: String,
        val host: String,
        val domain: String,
        val packageName: String,
        val source: Source,
        val lineIndex: Int? = null,   // custom rule line index; null for built-in
        val lineNumber: Int? = null   // 1-based display number for custom rule
    ) {
        val sourceLabel: String get() = if (source == Source.CUSTOM && lineNumber != null) "自定义规则 #$lineNumber" else source.label
    }

    fun isValidPackage(pkg: String): Boolean = PKG_RE.matches(pkg)

    /** 仅做格式检查，返回中文错误原因或 null。 */
    fun validatePackage(input: String): String? {
        val p = input.trim()
        if (p.isEmpty()) return "包名不能为空"
        if (!PKG_RE.matches(p)) return "包名格式不合法（如 com.example.app；仅字母/数字/下划线/点，不能有空格）"
        return null
    }

    fun normalizeDomain(input: String): String {
        var d = input.trim().lowercase()
        d = d.removePrefix("https://").removePrefix("http://")
        d = d.trimEnd('/').trimStart('.')
        return d
    }

    fun validateDomain(input: String): String? {
        val d = normalizeDomain(input)
        if (d.isEmpty()) return "域名不能为空"
        if (d.contains('/') || d.contains(':') || d.contains('*') || d.contains(' ')) {
            return "只填写域名，不含协议、路径、端口或通配符"
        }
        if (!DOMAIN_RE.matches(d)) return "域名格式不合法（如 example.com；支持子域名匹配）"
        return null
    }

    fun hostMatches(host: String, domain: String): Boolean =
        host == domain || host.endsWith(".$domain")

    /** 解析自定义规则；非法行不会进入 rules，而是进入 errors 供 UI 展示。 */
    fun parseExtraRules(raw: String): ExtraRules {
        val rules = ArrayList<ParsedRule>()
        val errors = ArrayList<RuleError>()
        raw.lines().forEachIndexed { idx, original ->
            val line = original.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
            val sep = line.indexOf('=').takeIf { it > 0 } ?: line.indexOf(',')
            if (sep <= 0) {
                errors.add(RuleError(idx, original, "缺少 '=' 分隔符，应为 domain=package"))
                return@forEachIndexed
            }
            val domainRaw = line.substring(0, sep).trim()
            val pkg = line.substring(sep + 1).trim()
            val de = validateDomain(domainRaw)
            if (de != null) {
                errors.add(RuleError(idx, original, de))
                return@forEachIndexed
            }
            val pe = validatePackage(pkg)
            if (pe != null) {
                errors.add(RuleError(idx, original, pe))
                return@forEachIndexed
            }
            rules.add(ParsedRule(idx, normalizeDomain(domainRaw), pkg, original))
        }
        return ExtraRules(rules, errors)
    }

    /**
     * 匹配 URL。仅处理 http/https 且有 host 的 URL；未配置/包名非法/未命中返回 null。
     * 注意：这里不检查包名是否已安装（安装状态由调用方/UI 用 PackageManager 判断）。
     */
    fun match(url: String, linkPkgBili: String, linkPkgXhs: String, linkOpenRules: String): Match? {
        val uri = runCatching { Uri.parse(url.trim()) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null

        val extra = parseExtraRules(linkOpenRules)
        for (r in extra.rules) {
            if (hostMatches(host, r.domain)) {
                return Match(url, host, r.domain, r.packageName, Source.CUSTOM, r.lineIndex, r.lineIndex + 1)
            }
        }
        val bili = linkPkgBili.trim()
        if (bili.isNotEmpty() && isValidPackage(bili)) {
            val domain = BILI_DOMAINS.firstOrNull { hostMatches(host, it) }
            if (domain != null) return Match(url, host, domain, bili, Source.BILIBILI)
        }
        val xhs = linkPkgXhs.trim()
        if (xhs.isNotEmpty() && isValidPackage(xhs)) {
            val domain = XHS_DOMAINS.firstOrNull { hostMatches(host, it) }
            if (domain != null) return Match(url, host, domain, xhs, Source.XHS)
        }
        return null
    }

    // ---- CRUD helpers over the legacy newline-delimited storage (preserve comments/blank lines) ----

    fun addRule(raw: String, domainInput: String, packageInput: String): Pair<String, String?> {
        val de = validateDomain(domainInput)
        if (de != null) return raw to de
        val pe = validatePackage(packageInput)
        if (pe != null) return raw to pe
        val domain = normalizeDomain(domainInput)
        val pkg = packageInput.trim()
        val parsed = parseExtraRules(raw)
        if (parsed.rules.any { it.domain == domain }) {
            return raw to "已存在相同域名规则：$domain（请编辑已有规则）"
        }
        val line = "$domain=$pkg"
        val newRaw = when {
            raw.isBlank() -> line
            raw.endsWith("\n") -> raw + line
            else -> raw + "\n" + line
        }
        return newRaw to null
    }

    fun updateRule(raw: String, lineIndex: Int, domainInput: String, packageInput: String): Pair<String, String?> {
        val lines = raw.split("\n").toMutableList()
        if (lineIndex !in lines.indices) return raw to "规则已不存在，请刷新后重试"
        val de = validateDomain(domainInput)
        if (de != null) return raw to de
        val pe = validatePackage(packageInput)
        if (pe != null) return raw to pe
        val domain = normalizeDomain(domainInput)
        val pkg = packageInput.trim()
        val parsed = parseExtraRules(raw)
        if (parsed.rules.any { it.lineIndex != lineIndex && it.domain == domain }) {
            return raw to "已存在相同域名规则：$domain"
        }
        lines[lineIndex] = "$domain=$pkg"
        return lines.joinToString("\n") to null
    }

    fun removeRule(raw: String, lineIndex: Int): String {
        val lines = raw.split("\n").toMutableList()
        if (lineIndex in lines.indices) lines.removeAt(lineIndex)
        return lines.joinToString("\n")
    }
}
