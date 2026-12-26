package com.bt7274.hooks

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.content.pm.PackageManager
import com.bt7274.Config
import com.bt7274.L
import com.bt7274.Telemetry
import com.bt7274.rules.RuleEngine

/**
 * ⑫ 链接 → 配置的第三方 APP（v3.4）
 *
 * 用户在面板里填写包名：
 *   linkPkgBili  第三方哔哩哔哩（bilibili.com / b23.tv / bili2233.cn 等域名）
 *   linkPkgXhs   小红书国际版（xiaohongshu.com / xhslink.com / xhs.cn 等域名）
 *   linkOpenRules 额外规则，每行一个 domain=package
 * TIM 里点击 http(s) 链接（文本消息链接、转链接后的小程序分享、浏览器兜底）时：
 *   1) 按 URL host 匹配域名规则，取对应包名；包名为空/格式非法/未安装 → 不处理，走原浏览器
 *   2) 先尝试 Intent.ACTION_VIEW + setPackage(pkg) 深链：APP 声明了该域名的 intent-filter 时由 APP 直接打开对应页面
 *   3) 若 APP 不处理 http 链接但已安装：回退到 getLaunchIntentForPackage(pkg) 打开 APP 主界面
 *   4) 都没有则交给原逻辑（系统浏览器/选择器）
 * 需要 QUERY_ALL_PACKAGES 才能在 Android 11+ 查询并拉起任意用户填写的包。
 */
object LinkRouter {
    @Volatile private var lastConfigSync = 0L

    /** 跨进程从 BT7274 App 的 ConfigProvider 拉取最新包名配置（1.5 秒节流） */
    private fun ensureConfig(ctx: Context) {
        val now = System.currentTimeMillis()
        if (now - lastConfigSync < 1500) return
        lastConfigSync = now
        // TIM 进程内首次拿到 Context 时也把遥测队列 flush 出去（Application.onCreate hook 的兜底）
        runCatching { Telemetry.attach(ctx) }
        val before = Config.linkPkgBili + "|" + Config.linkPkgXhs + "|" + Config.linkOpenRules
        Config.syncLinkConfig(ctx)
        val after = Config.linkPkgBili + "|" + Config.linkPkgXhs + "|" + Config.linkOpenRules
        if (before != after) {
            L.log("linkjump: config synced bili='${Config.linkPkgBili}' xhs='${Config.linkPkgXhs}' rules=${Config.linkOpenRules.length}chars")
        }
    }

    /** 返回 URL 对应的包名（未配置返回 null；不检查是否安装）。与规则中心共用 RuleEngine。 */
    fun packageFor(url: String): String? =
        RuleEngine.match(url, Config.linkPkgBili, Config.linkPkgXhs, Config.linkOpenRules)?.packageName

    fun hasPackageFor(url: String): Boolean = packageFor(url) != null

    private fun isInstalled(ctx: Context, pkg: String): Boolean =
        runCatching { ctx.packageManager.getApplicationInfo(pkg, 0); true }.getOrDefault(false)

    /**
     * 根据 URL 计算配置 APP 的 Intent：优先深链，其次打开 APP 主界面；未配置/未安装/无法处理返回 null。
     */
    fun resolveTarget(ctx: Context, url: String): Intent? {
        try {
            ensureConfig(ctx)
            val data = Uri.parse(url)
            val scheme = data.scheme?.lowercase() ?: return null
            if (scheme != "http" && scheme != "https") return null
            // Stage 7：优先由模块 App 进程解析目标（该进程有 QUERY_ALL_PACKAGES，能看到酷安等仅声明 http 链接的 APP）。
            // TIM 进程自身没有 QUERY_ALL_PACKAGES；对 com.coolapk.market 这类包，getApplicationInfo / resolveActivity /
            // getLaunchIntentForPackage 在 TIM UID 下可能全部不可见，旧逻辑直接返回 null → 链接留在 TIM 内置浏览器。
            val remote = try {
                ctx.contentResolver.call(Uri.parse("content://com.bt7274.config"), "resolve", url, null)
            } catch (_: Throwable) { null }
            if (remote != null) {
                val mode = remote.getString("mode") ?: "none"
                val pkg = remote.getString("pkg") ?: ""
                val component = remote.getString("component")
                when (mode) {
                    "none" -> return null
                    "not_installed" -> {
                        L.log("linkjump: configured package not installed (provider): $pkg (url=$url)")
                        return null
                    }
                    "deep" -> if (component != null) {
                        val cn = android.content.ComponentName.unflattenFromString(component)
                        if (cn != null) {
                            L.log("linkjump: $url -> $pkg (deep link via provider)")
                            return Intent(Intent.ACTION_VIEW, data).setComponent(cn).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    }
                    "main" -> if (component != null) {
                        val cn = android.content.ComponentName.unflattenFromString(component)
                        if (cn != null) {
                            val action = remote.getString("action") ?: Intent.ACTION_MAIN
                            L.log("linkjump: $url -> $pkg (launch app main via provider)")
                            return Intent(action).setComponent(cn).addCategory(Intent.CATEGORY_LAUNCHER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    }
                    "no_entry" -> {
                        L.log("linkjump: package visible but no launchable activity: $pkg (url=$url)")
                        return null
                    }
                }
            }
            // 兜底：Provider 不可用（例如模块 App 被 force-stop）时沿用本地解析
            val pkg = packageFor(url) ?: return null
            if (!isInstalled(ctx, pkg)) {
                L.log("linkjump: configured package not installed: $pkg (url=$url)")
                return null
            }
            // 1) 深链：APP 自己声明了该域名的 intent-filter
            val probe = Intent(Intent.ACTION_VIEW, data).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val resolved = runCatching {
                ctx.packageManager.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY)
            }.getOrNull()
            if (resolved != null) {
                L.log("linkjump: $url -> $pkg (deep link)")
                return probe
            }
            // 2) 回退：APP 不处理 http 链接但已安装 → 打开主界面
            val launch = runCatching { ctx.packageManager.getLaunchIntentForPackage(pkg) }.getOrNull()
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                L.log("linkjump: $url -> $pkg (launch app main)")
                return launch
            }
            return null
        } catch (t: Throwable) {
            L.dbg("linkjump: redirect error $t")
            return null
        }
    }

    /**
     * 给原始 ACTION_VIEW intent 计算替代 intent；无需/无法替代返回 null（保留原逻辑）。
     */
    fun redirect(ctx: Context, intent: Intent): Intent? {
        try {
            if (intent.action != Intent.ACTION_VIEW) return null
            val data = intent.data ?: return null
            if (intent.`package` != null || intent.component != null) return null
            return resolveTarget(ctx, data.toString())
        } catch (t: Throwable) {
            L.dbg("linkjump: redirect error $t")
            return null
        }
    }

    /**
     * TIM 文本链接实际不是 ACTION_VIEW，而是显式启动自己的 QQBrowserActivity，
     * URL 放在 Intent.data 或 extras（常见 key：url / key_url / start_url / ...，甚至嵌套 Bundle）。
     * 这里收集 Intent 中所有 http(s) 候选，优先选命中配置域名的那个，再走 resolveTarget。
     */
    fun redirectBrowser(ctx: Context, intent: Intent): Intent? {
        try {
            ensureConfig(ctx)
            val comp = intent.component?.className ?: return null
            if (!comp.contains("BrowserActivity", ignoreCase = true) &&
                !comp.contains("QQBrowser", ignoreCase = true) &&
                !comp.contains("WebView", ignoreCase = true)) return null
            val urls = ArrayList<String>()
            fun add(s: String?) {
                val v = s?.trim() ?: return
                if ((v.startsWith("http://") || v.startsWith("https://")) && !urls.contains(v)) urls.add(v)
            }
            add(intent.dataString)
            fun scanBundle(b: android.os.Bundle?, depth: Int) {
                if (b == null || depth > 3) return
                for (k in b.keySet()) {
                    val v = runCatching { b.get(k) }.getOrNull()
                    when (v) {
                        is String -> add(v)
                        is Uri -> add(v.toString())
                        is android.os.Bundle -> scanBundle(v, depth + 1)
                    }
                }
            }
            scanBundle(runCatching { intent.extras }.getOrNull(), 0)
            if (urls.isEmpty()) return null
            val picked = urls.firstOrNull { packageFor(it) != null } ?: return null
            val target = resolveTarget(ctx, picked) ?: return null
            L.log("linkjump: browser intent [$comp] url=$picked")
            return target
        } catch (t: Throwable) {
            L.dbg("linkjump: redirectBrowser error $t")
            return null
        }
    }

    /** 直接打开 URL：命中配置 APP 则用 APP（深链或主界面），否则系统默认浏览器。 */
    fun open(ctx: Context, url: String): Boolean {
        val view = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val target = resolveTarget(ctx, url) ?: view
        return try {
            ctx.startActivity(target)
            true
        } catch (t: Throwable) {
            L.log("linkjump: open failed for $url: ${t.javaClass.simpleName}")
            false
        }
    }
}
