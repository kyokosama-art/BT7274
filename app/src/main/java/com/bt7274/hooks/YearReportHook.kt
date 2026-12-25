package com.bt7274.hooks

import com.bt7274.Config
import com.bt7274.L
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers

/**
 * ⑥ 年度报告 / H5 页面解禁 —— WebView UA 去 TIM 标记（来自归档任务的实测实现）
 *
 * 取证（TIM 4.1.0.4050，classes14.dex）：
 *   Lcom/tencent/mobileqq/webview/swift/startup/step/UAStep$a;->a()Ljava/lang/String;
 *   其字符串池含：" MIT/"、" MIT/AND_"、"QQ/"、"AppId/"、"Pixel/"
 *   运行时 UA 形如：... QQ/9.0.95 ... MIT/4.1.0 MIT/AND_4.1.0 AppId/... Pixel/...
 *
 * 腾讯 H5（如 QQ 年度盘点 ti.qq.com/qq-act/year2026/）用 UA 里的 MIT/TIM 标记识别"这是 TIM"，
 * 识别到就弹"TIM 版本暂不支持当前功能，可以下载最新版手Q体验"并拦住页面。
 * 这里只在进程内把 MIT/… 与 TIM/… 标记 token 去掉，UA 其余部分（QQ/版本、AppId、Pixel…）原样保留。
 *
 * 归档任务已实机验证：去掉标记后同一个"QQ年度盘点"越过拦截并进入实际报告页。
 * 必须覆盖 WebView 渲染所在的 :tool 进程 —— HookEntry 对该模块不按进程过滤。
 */
object YearReportHook {

    private const val UA_FACTORY = "com.tencent.mobileqq.webview.swift.startup.step.UAStep\$a"

    // 原始 UA 里的 TIM 标记：" MIT/4.1.0"、" MIT/AND_4.1.0"；顺带覆盖 TIM 与下划线变体。
    private val CLIENT_MARKER = Regex("\\s+(?:MIT|TIM)[/_][^\\s]*")

    @Volatile private var loggedOnce = false

    fun install(cl: ClassLoader, proc: String) {
        if (!Config.fixWebViewUa) return
        L.safe("ua:sanitize") {
            val c = XposedHelpers.findClass(UA_FACTORY, cl)
            XposedHelpers.findAndHookMethod(c, "a", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val original = param.result as? String ?: return
                    if (!CLIENT_MARKER.containsMatchIn(original)) return
                    val cleaned = CLIENT_MARKER.replace(original, "")
                    if (cleaned == original) return
                    param.result = cleaned
                    if (!loggedOnce) {
                        loggedOnce = true
                        L.log("ua: TIM/MIT marker stripped in $proc")
                        L.dbg("ua: before=$original")
                        L.dbg("ua: after =$cleaned")
                    }
                }
            })
            L.dbg("ua: sanitizer installed in $proc")
        }
    }
}
