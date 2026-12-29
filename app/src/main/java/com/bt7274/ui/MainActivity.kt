package com.bt7274.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import com.bt7274.Config
import com.bt7274.Telemetry
import com.bt7274.backup.BackupManager
import com.bt7274.compat.TimCompatibilityEngine
import com.bt7274.compat.TimEnvironmentDetector
import com.bt7274.compat.TimSupportStatus
import com.bt7274.config.ConfigCompatibility
import com.bt7274.diagnostics.DiagnosticsStore
import com.bt7274.rules.RuleEngine
import com.bt7274.update.GitHubUpdater
import com.bt7274.ui.data.FeatureRegistry
import com.bt7274.ui.design.ThemeManager
import com.bt7274.ui.design.UiTokens
import de.robv.android.xposed.XSharedPreferences
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * BT7274 设置面板 v4.0 —— UI/UX 设计语言参考 SukiSU-Nova（Material 3 Expressive / Miuix）。
 *
 * 参考要点（仅参考源码中的设计语言，不复制其 Compose 实现/资源；本项目仍为纯平台 View、零 AndroidX）：
 *  - Monet 动态取色：Android 12+ 从 android.R.color.system_accent1/2/3_500 取壁纸主色，fallback seed #FF9CA8（SukiSU-Nova Colors.kt）
 *  - 大圆角形状体系：Hero 28dp、卡片 24dp、icon tile 13-14dp、胶囊 999dp（SukiSU-Nova Shape.kt）
 *  - 首页 Hero 状态卡：primary 容器 + 装饰同心情环 + 状态胶囊 + displaySmall 黑体标题 + 等宽版本号
 *  - Tonal 更新卡片（primaryContainer）+ 主色胶囊按钮
 *  - Segmented 分组列表：大圆角卡片 + 圆角 icon tile 字形徽标 + 行间 inset 分割线 + Expressive Switch
 *  - 底部悬浮玻璃 Dock：半透明 surface + 高光描边 + 大阴影，三个快捷操作（更新 / 顶部 / 关于）
 *  - 浅色/深色双主题 + 状态栏图标自动反色
 */
class MainActivity : Activity() {

    companion object {
        private const val REQ_EXPORT_BACKUP = 4101
        private const val REQ_IMPORT_BACKUP = 4102
    }

    private lateinit var prefs: android.content.SharedPreferences
    private lateinit var scroll: ScrollView
    private lateinit var pageHost: FrameLayout
    private lateinit var appBar: View
    private var selectedDestination = 0
    private val bottomNavIcons = listOf("ic_home", "ic_apps", "ic_link", "ic_bug", "ic_settings")
    private val bottomNavIconsSelected = listOf(
        "ic_home_filled", "ic_apps_filled", "ic_link_filled", "ic_bug_filled", "ic_settings_filled"
    )
    private lateinit var navigationBar: LinearLayout
    private lateinit var featureListContainer: LinearLayout
    private var featureSearchField: EditText? = null
    private var featureQuery: String = ""
    private var featureCategory: String = "all"
    private var detailModuleId: String? = null
    private var logFilter: String = "all"
    private var diagSearch: String = ""
    private var diagEventContainer: LinearLayout? = null
    private var diagnosisChecks: List<DiagCheck>? = null
    private var ruleTestUrl: String = ""
    private var ruleTestMatch: RuleEngine.Match? = null
    private var ruleTestDone: Boolean = false
    private var solitaireOpen: Boolean = false
    private var solitairePreview: TextView? = null
    private lateinit var updateStatus: TextView
    private lateinit var updateButton: TextView
    private var lastUpdateStatusText: String = "尚未检测更新"
    private var lastUpdateStatusIsWarn: Boolean = false
    private var backupStatusText: String = ""

    private var checkingUpdate = false
    private var downloadingUpdate = false
    private var latestRelease: GitHubUpdater.ReleaseInfo? = null
    private var pendingApk: File? = null
    private var pendingInstall = false
    private var toggleCount = 0

    // ---- palette（由 Monet / fallback seed 动态计算）----
    private var dark = false
    private var miuix = true
    private var primary = 0xFFC2475F.toInt()
    private var onPrimary = Color.WHITE
    private var primaryContainer = 0xFFFFD9DF.toInt()
    private var onPrimaryContainer = 0xFF6B1D2E.toInt()
    private var secondaryContainer = 0xFFE6DDFB.toInt()
    private var onSecondaryContainer = 0xFF40306B.toInt()
    private var tertiaryContainer = 0xFFCDEFE8.toInt()
    private var onTertiaryContainer = 0xFF0E4D45.toInt()
    private var background = 0xFFFFF8F8.toInt()
    private var surface = 0xFFFFFFFF.toInt()
    private var surfaceLow = 0xFFF7F1F2.toInt()
    private var textMain = 0xFF1D1B1C.toInt()
    private var textSub = 0xFF6F6A6D.toInt()
    private var outline = 0xFFE7DEE0.toInt()
    private var warn = 0xFF9A5B13.toInt()
    private var warnContainer = 0xFFFFEFD9.toInt()
    private var onWarnContainer = 0xFF6E3D08.toInt()
    private var errorColor = 0xFFBA1A1A.toInt()
    private var errorContainer = 0xFFFFDAD6.toInt()
    private var onErrorContainer = 0xFF410002.toInt()
    private var successColor = 0xFF176B4A.toInt()
    private var successContainer = 0xFFD0F3E1.toInt()
    private var onSuccessContainer = 0xFF002114.toInt()

    private data class Row(
        val key: String,
        val title: String,
        val summary: String,
        val def: Boolean = true,
        val warn: Boolean = false
    )

    private data class SectionSpec(
        val title: String,
        val icon: String,
        val tone: Int,
        val onTone: Int,
        val rows: List<Row>
    )

    private data class InputRow(
        val key: String,
        val title: String,
        val summary: String,
        val hint: String,
        val multiline: Boolean = false
    )

    private data class DiagCheck(val title: String, val detail: String, val status: String)

    /** 规则中心展示项：停用规则以 "# " 前缀保存在原 linkOpenRules 文本中（RuleEngine 忽略 # 行，旧格式完全兼容）。 */
    private data class UiCustomRule(val active: Boolean, val lineIndex: Int, val domain: String, val packageName: String, val rawLine: String)

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = Config.edit(this)
        val colorMode = prefs.getString("colorMode", "system") ?: "system"
        dark = ThemeManager.isDark(this, colorMode)
        setTheme(if (dark) android.R.style.Theme_Material_NoActionBar else android.R.style.Theme_Material_Light_NoActionBar)
        super.onCreate(savedInstanceState)
        // Stage 5：外观可配置（Miuix / Material）；旧 uiStyle 值被沿用，不再强制覆盖。
        miuix = (prefs.getString("uiStyle", "miuix") ?: "miuix") != "material"
        selectedDestination = savedInstanceState?.getInt("ui2_destination", 0)?.coerceIn(0, 4) ?: 0
        applyPalette()
        window.statusBarColor = background
        window.navigationBarColor = background
        if (Build.VERSION.SDK_INT >= 29) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = if (dark) View.SYSTEM_UI_FLAG_LAYOUT_STABLE else
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(this@MainActivity.background)
            // 显式消费系统窗口 insets（状态栏 / 刘海 / 手势导航 / 三键导航）；滚动区统一留 36dp 底部安全间距
            fitsSystemWindows = true
        }
        appBar = buildTopBar()
        root.addView(appBar)
        pageHost = FrameLayout(this).apply { setBackgroundColor(this@MainActivity.background) }
        root.addView(pageHost, LinearLayout.LayoutParams(-1, 0, 1f))
        navigationBar = buildBottomNavigation()
        root.addView(navigationBar, LinearLayout.LayoutParams(-1, -2).apply {
            setMargins(dp(12), 0, dp(12), dp(10))
        })
        setContentView(root)
        renderDestination(selectedDestination)
        makePrefsWorldReadable()
        val changelogShown = if (savedInstanceState == null) showChangelogIfNeeded() else false
        if (savedInstanceState == null && !changelogShown && prefs.getBoolean("autoUpdate", true)) checkForUpdate(false)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("ui2_destination", selectedDestination)
        super.onSaveInstanceState(outState)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (solitaireOpen) {
            closeSolitaireTool()
            return
        }
        val detail = detailModuleId
        if (detail != null) {
            closeModuleDetail()
            return
        }
        super.onBackPressed()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        when (requestCode) {
            REQ_EXPORT_BACKUP -> exportBackupTo(uri)
            REQ_IMPORT_BACKUP -> importBackupFrom(uri)
        }
    }

    private fun pageScroll(content: LinearLayout): ScrollView = ScrollView(this).apply {
        isFillViewport = true
        clipToPadding = false
        setBackgroundColor(this@MainActivity.background)
        content.setPadding(dp(18), dp(4), dp(18), dp(36))
        addView(content)
    }

    private fun pageTitle(title: String, subtitle: String? = null): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(UiTokens.Spacing.xxs), dp(UiTokens.Spacing.xs), dp(UiTokens.Spacing.xxs), dp(UiTokens.Spacing.md))
        addView(TextView(this@MainActivity).apply {
            text = title; textSize = 23f; typeface = Typeface.create("sans-serif", Typeface.BOLD)
            setTextColor(textMain)
            includeFontPadding = false
        })
        if (subtitle != null) addView(TextView(this@MainActivity).apply {
            text = subtitle; textSize = UiTokens.TypeScale.bodySmall; setTextColor(textSub); setPadding(0, dp(UiTokens.Spacing.xs), 0, 0)
        })
    }

    // ==================== UI 2.0 Stage 3：首页 / 功能中心 / 功能详情 ====================

    private data class TimInfo(val installed: Boolean, val versionName: String?, val versionCode: Long?)

    private fun readTimInfo(): TimInfo = try {
        val pi = packageManager.getPackageInfo(FeatureRegistry.TARGET_PACKAGE, 0)
        val code = if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode.toLong()
        TimInfo(true, pi.versionName, code)
    } catch (_: Throwable) {
        TimInfo(false, null, null)
    }

    private fun appVersionName(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "5.0.0-stage3"
    } catch (_: Throwable) { "5.0.0-stage3" }

    private fun addBlock(parent: LinearLayout, view: View, top: Int = 12) {
        parent.addView(view, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(top)
        })
    }

    private fun stageSectionLabel(title: String, actionText: String? = null, onAction: (() -> Unit)? = null): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(4), dp(22), dp(4), dp(8))
        addView(TextView(this@MainActivity).apply {
            text = title
            textSize = 13.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(textSub)
            letterSpacing = 0.03f
        })
        addView(View(this@MainActivity).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        if (actionText != null && onAction != null) {
            addView(TextView(this@MainActivity).apply {
                text = actionText
                textSize = 12.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(primary)
                isClickable = true
                setPadding(dp(8), dp(4), dp(4), dp(4))
                setOnClickListener { onAction() }
            })
        }
    }

    private fun stageTextButton(text: String, color: Int = primary, onClick: () -> Unit): TextView = TextView(this).apply {
        this.text = text
        textSize = 13.5f
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        setTextColor(color)
        isClickable = true
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(2), dp(9), dp(2), dp(4))
        setOnClickListener { onClick() }
    }

    private fun backButton(onClick: () -> Unit): View = FrameLayout(this).apply {
        layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
        background = rounded(surfaceLow, dp(999))
        isClickable = true
        contentDescription = "返回"
        // 必须显式用 FrameLayout.LayoutParams + Gravity.CENTER：iconImage 默认返回 LinearLayout.LayoutParams，
        // FrameLayout 转换后默认 gravity 是 TOP|START，图标会贴在圆的左上角（旧版偏移约 11dp）。
        addView(iconImage("ic_arrow_back", dp(22), textMain), FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
        setOnClickListener { onClick() }
    }

    private fun stateColor(state: FeatureRegistry.ModuleState): Int = when (state) {
        FeatureRegistry.ModuleState.ENABLED -> successColor
        FeatureRegistry.ModuleState.CONFIGURED -> primary
        FeatureRegistry.ModuleState.PARTIAL -> warn
        else -> textSub
    }

    private fun moduleRiskLevel(module: FeatureRegistry.ModuleSpec): FeatureRegistry.Risk {
        val risks = module.toggleKeys.mapNotNull { FeatureRegistry.toggle(it)?.risk } + listOf(FeatureRegistry.Risk.LOW)
        return if (risks.contains(FeatureRegistry.Risk.HIGH)) FeatureRegistry.Risk.HIGH
        else if (risks.contains(FeatureRegistry.Risk.MEDIUM)) FeatureRegistry.Risk.MEDIUM
        else FeatureRegistry.Risk.LOW
    }

    private fun renderDestination(destination: Int) {
        selectedDestination = destination.coerceIn(0, 4)
        detailModuleId = null
        solitaireOpen = false
        appBar.visibility = View.VISIBLE
        navigationBar.visibility = View.VISIBLE
        val scrollView: ScrollView = when (selectedDestination) {
            0 -> buildHomePage()
            1 -> buildFeaturesPage()
            2 -> buildRulesPage()
            3 -> buildDiagnosticsPage()
            else -> buildSettingsPage()
        }
        val restoreY = pendingScrollY
        pendingScrollY = null
        pageHost.removeAllViews()
        pageHost.addView(scrollView, FrameLayout.LayoutParams(-1, -1))
        if (restoreY != null && restoreY > 0) scrollView.post { scrollView.scrollTo(0, restoreY) }
        updateNavigationSelection()
    }

    private fun buildRulesDestination(): ScrollView {
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(this@MainActivity.background) }
        content.addView(pageTitle("规则中心", "管理链接与目标应用的映射规则"))
        content.addView(buildInputSection("链接路由", "ic_link", secondaryContainer, onSecondaryContainer,
            arrayOf(
                InputRow("linkPkgBili", "哔哩哔哩目标包名", "bilibili.com / b23.tv 链接使用指定应用打开；留空则走默认处理", "如 tv.danmaku.bili 或 com.bilibili.app.in"),
                InputRow("linkPkgXhs", "小红书目标包名", "xiaohongshu.com / xhslink.com 链接使用指定应用打开", "如 com.xingin.xhs"),
                InputRow("linkOpenRules", "自定义域名规则", "每行一条 domain=package 规则；保存后按原有机制读取", "example.com=com.example.app", multiline = true)
            )))
        addBlock(content, buildRuleHelpCard(), 12)
        return pageScroll(content)
    }

    private fun buildLogsDestination(): ScrollView {
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(this@MainActivity.background) }
        content.addView(pageTitle("运行诊断", "只展示当前版本能够提供的真实证据"))
        content.addView(buildDiagnosticsCard())
        content.addView(buildDebugLogControl())
        return pageScroll(content)
    }

    private fun buildSettingsDestination(): ScrollView {
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(this@MainActivity.background) }
        content.addView(pageTitle("设置", "外观、更新与应用信息"))
        content.addView(buildAppearanceInfoCard())
        content.addView(buildUpdateCard())
        content.addView(buildFooter())
        return pageScroll(content)
    }

    // ==================== 底部导航（五栏悬浮 Miuix Dock） ====================

    private fun buildBottomNavigation(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        setPadding(dp(5), dp(5), dp(5), dp(5))
        background = rounded(withAlpha(surface, 0.94f), dp(UiTokens.Radius.prominent), withAlpha(outline, 0.55f))
        elevation = dpf(UiTokens.Elevation.raised)
        val labels = listOf("首页", "功能", "规则", "日志", "设置")
        labels.forEachIndexed { index, label ->
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                setPadding(dp(4), dp(5), dp(4), dp(5))
                val iconName = if (index == selectedDestination) bottomNavIconsSelected[index] else bottomNavIcons[index]
                addView(iconImage(iconName, dp(UiTokens.Size.icon), if (index == selectedDestination) primary else textSub))
                addView(TextView(this@MainActivity).apply {
                    text = label
                    textSize = 11f
                    gravity = Gravity.CENTER
                    typeface = Typeface.create("sans-serif-medium", if (index == selectedDestination) Typeface.BOLD else Typeface.NORMAL)
                    setTextColor(if (index == selectedDestination) primary else textSub)
                    setPadding(0, dp(2), 0, 0)
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                })
                setOnClickListener { if (selectedDestination != index || detailModuleId != null) renderDestination(index) }
            }, LinearLayout.LayoutParams(0, dp(50), 1f))
        }
    }

    private fun updateNavigationSelection() {
        for (i in 0 until navigationBar.childCount) {
            val item = navigationBar.getChildAt(i) as? LinearLayout ?: continue
            val selected = i == selectedDestination
            val icon = item.getChildAt(0) as? ImageView
            val label = item.getChildAt(1) as? TextView
            val iconName = if (selected) bottomNavIconsSelected[i] else bottomNavIcons[i]
            val iconRes = resources.getIdentifier(iconName, "drawable", packageName)
            if (iconRes != 0) icon?.setImageResource(iconRes)
            icon?.setColorFilter(if (selected) primary else textSub)
            label?.setTextColor(if (selected) primary else textSub)
            label?.typeface = Typeface.create("sans-serif-medium", if (selected) Typeface.BOLD else Typeface.NORMAL)
            item.background = if (selected) rounded(withAlpha(primaryContainer, 0.92f), dp(16)) else null
        }
    }

    // ==================== 首页 · Control Center ====================

    private fun buildHomePage(): ScrollView {
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(this@MainActivity.background) }
        content.addView(pageTitle("控制中心", "TIM 识别 · Hook 运行状态 · 常用功能"))
        addBlock(content, buildHomeTargetCard(), 0)
        addBlock(content, buildHomeMetrics(), 12)
        val pending = pendingToggleDiffs()
        if (pending.isNotEmpty()) addBlock(content, buildPendingBanner(pending), 12)
        content.addView(stageSectionLabel("运行概览", "查看全部", { renderDestination(1) }))
        addBlock(content, buildHomeOverview(), 0)
        content.addView(stageSectionLabel("快捷操作"))
        addBlock(content, buildHomeQuickActions(), 0)
        content.addView(stageSectionLabel("最近动态", "查看日志", { renderDestination(3) }))
        addBlock(content, buildHomeRecentCard(), 0)
        addBlock(content, buildHomeUpdateRow(), 16)
        return pageScroll(content)
    }

    private fun buildHomeTargetCard(): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = rounded(surface, dp(20))
        elevation = dpf(0.3f)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        val env = TimEnvironmentDetector.detect(this@MainActivity)
        val compat = TimCompatibilityEngine.evaluate(env)
        val installed = env.packageName == TimCompatibilityEngine.TARGET_PACKAGE
        val pillBg: Int
        val pillFg: Int
        val pillText: String
        if (!installed) {
            pillText = "● TIM 未安装"; pillBg = errorContainer; pillFg = onErrorContainer
        } else {
            when (compat.status) {
                TimSupportStatus.SUPPORTED -> {
                    pillText = "● 目标已验证"; pillBg = successContainer; pillFg = onSuccessContainer
                }
                TimSupportStatus.PARTIAL -> {
                    pillText = "● 版本匹配 · 签名未验证"; pillBg = warnContainer; pillFg = onWarnContainer
                }
                TimSupportStatus.UNSUPPORTED -> {
                    pillText = when (compat.reason) {
                        "tim_version_unsupported" -> "● TIM 版本未验证"
                        "android_sdk_unsupported" -> "● Android 版本不支持"
                        "package_mismatch" -> "● 包身份异常"
                        else -> "● 环境不支持"
                    }
                    pillBg = warnContainer; pillFg = onWarnContainer
                }
            }
        }
        val col = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        col.addView(TextView(this@MainActivity).apply {
            text = "TIM"
            textSize = 22f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            setTextColor(textMain)
            includeFontPadding = false
        })
        col.addView(TextView(this@MainActivity).apply {
            text = if (installed) "${env.versionName.ifEmpty { "未知版本" }} (${env.versionCode}) · ${FeatureRegistry.TARGET_PACKAGE}" else "预期 ${FeatureRegistry.EXPECTED_TIM_VERSION} · ${FeatureRegistry.TARGET_PACKAGE}"
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            setTextColor(if (!installed) errorColor else textSub)
            setPadding(0, dp(4), 0, 0)
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
        })
        if (installed && compat.status != TimSupportStatus.SUPPORTED) {
            val warning = when (compat.reason) {
                "tim_signer_unverified" -> "版本 4.1.0/4050 匹配但签名未核验：不宣称已验证，更新器会校验发布签名"
                "tim_version_unsupported" -> "当前仅 TIM 4.1.0/4050 已验证；其它版本按未支持/未验证处理"
                "android_sdk_unsupported" -> "最低支持 Android 8.0（API 26）"
                else -> "环境未通过已验证指纹检查（${compat.reason}）"
            }
            col.addView(TextView(this@MainActivity).apply {
                text = warning
                textSize = 11.5f
                setTextColor(warn)
                setLineSpacing(dpf(1.5f), 1f)
                setPadding(0, dp(5), 0, 0)
            })
        }
        addView(col)
        addView(pillTag(pillText, pillBg, pillFg).apply {
            setPadding(dp(10), dp(5), dp(10), dp(5))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(8) }
        })
    }

    private fun buildHomeMetrics(): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        val enabled = FeatureRegistry.enabledPreferenceCount(prefs)
        val snapshot = DiagnosticsStore.snapshot(this@MainActivity)
        val hookEvents = snapshot.events.filter { it.kind == "hook" }
        val installedModules = hookEvents.filter { it.status == "INSTALLED" }.map { it.moduleId }.filter { it.isNotEmpty() }.distinct()
        val badModules = hookEvents.filter { it.status == "MISS" || it.status == "ERROR" }.map { it.moduleId }.filter { it.isNotEmpty() }.distinct()
        val hb = snapshot.heartbeat
        val stateValue: String
        val stateColor: Int
        val stateDetail: String
        if (hb == null || !heartbeatFresh(hb)) {
            stateValue = "待检查"; stateColor = warn
            stateDetail = if (hb == null) "未收到 TIM 进程心跳；请在 LSPosed 确认作用域并重启 TIM"
            else "TIM 心跳已超时（最近 ${formatTime(hb.ts)} · ${hb.proc}）；请确认 TIM 仍在运行或重启 TIM"
        } else if (badModules.isNotEmpty()) {
            stateValue = "有异常"; stateColor = errorColor
            stateDetail = "心跳 ${hb.proc} · 已上报 $installedModules.size 个模块 · ${badModules.size} 个模块 MISS/ERROR"
        } else if (installedModules.isNotEmpty()) {
            stateValue = "已上报"; stateColor = successColor
            stateDetail = "心跳 ${hb.proc} · 已上报 ${installedModules.size} 个模块 INSTALLED"
        } else {
            stateValue = "已连接"; stateColor = primary
            stateDetail = "心跳 ${hb.proc} · 尚无 Hook 安装报告"
        }
        val row = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(metricCard(FeatureRegistry.modules.size.toString(), "Hook 模块"), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(View(this@MainActivity).apply { layoutParams = LinearLayout.LayoutParams(dp(8), 1) })
        row.addView(metricCard(FeatureRegistry.toggles.size.toString(), "配置项目"), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(View(this@MainActivity).apply { layoutParams = LinearLayout.LayoutParams(dp(8), 1) })
        row.addView(metricCard(stateValue, "Hook 运行状态", stateColor, 21f), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        addView(row)
        fun statusLine(label: String, body: String, bodyColor: Int): View = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(8), dp(4), 0)
            addView(TextView(this@MainActivity).apply {
                text = label
                textSize = 11f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(primary)
                setPadding(0, 0, dp(8), 0)
            })
            addView(TextView(this@MainActivity).apply {
                text = body
                textSize = 11.5f
                setTextColor(bodyColor)
                setLineSpacing(dpf(1.5f), 1f)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
        }
        addView(statusLine("配置", "已启用 $enabled / ${FeatureRegistry.toggles.size} 项 · 仅本地偏好，不代表 Hook 已加载", textSub))
        addView(statusLine("运行", stateDetail, if (stateValue == "有异常") errorColor else if (stateValue == "待检查") warn else textSub))
        val env = TimEnvironmentDetector.detect(this@MainActivity)
        val compat = TimCompatibilityEngine.evaluate(env)
        val timInstalled = env.packageName == TimCompatibilityEngine.TARGET_PACKAGE
        val timText = if (timInstalled) "${env.versionName.ifEmpty { "未知版本" }} (${env.versionCode})" else "未安装"
        val envText = "BT7274 v${appVersionName()} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · TIM $timText"
        addView(statusLine("环境", envText, if (timInstalled) textSub else warn))
        val compatText = when {
            !timInstalled -> "TIM 未安装，无法验证兼容性"
            compat.status == TimSupportStatus.SUPPORTED -> "TIM 4.1.0/4050 + 官方签名已核验"
            compat.status == TimSupportStatus.PARTIAL -> "版本匹配但签名未核验；不按已验证环境处理"
            compat.reason == "android_sdk_unsupported" -> "Android 版本低于最低 API 26"
            compat.reason == "tim_version_unsupported" -> "当前 TIM 版本未验证；仅 4.1.0/4050 已确认"
            else -> "环境未通过兼容判定（${compat.reason}）"
        }
        addView(statusLine("兼容", compatText, if (compat.status == TimSupportStatus.SUPPORTED) textSub else warn))
    }

    private fun buildHomeOverview(): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(surface, dp(20))
        elevation = dpf(0.5f)
        setPadding(dp(16), dp(2), dp(16), dp(2))
        val ids = listOf("anti_recall", "link_jump", "feature_unlock", "troop_titles")
        ids.forEachIndexed { index, id ->
            val m = FeatureRegistry.module(id) ?: return@forEachIndexed
            addView(buildOverviewRow(m))
            if (index != ids.lastIndex) addView(View(this@MainActivity).apply {
                layoutParams = LinearLayout.LayoutParams(-1, dp(1))
                setBackgroundColor(withAlpha(outline, 0.75f))
            })
        }
    }

    private fun metricCard(value: String, label: String, valueColor: Int = textMain, valueSize: Float = 24f): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(surface, dp(18))
        elevation = dpf(0.3f)
        setPadding(dp(13), dp(11), dp(12), dp(11))
        addView(TextView(this@MainActivity).apply {
            text = value
            textSize = valueSize
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            setTextColor(valueColor)
            includeFontPadding = false
        })
        addView(TextView(this@MainActivity).apply {
            text = label
            textSize = 11f
            setTextColor(textSub)
            setPadding(0, dp(4), 0, 0)
            maxLines = 1
        })
    }

    private fun buildOverviewRow(module: FeatureRegistry.ModuleSpec): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(13), 0, dp(13))
        isClickable = true
        val state = FeatureRegistry.moduleState(prefs, module)
        val texts = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(0, 0, dp(8), 0)
        }
        texts.addView(TextView(this@MainActivity).apply {
            text = module.title
            textSize = 15f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(textMain)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        texts.addView(TextView(this@MainActivity).apply {
            text = module.summary
            textSize = 12f
            setTextColor(textSub)
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            setLineSpacing(dpf(1.35f), 1f)
            setPadding(0, dp(3), 0, 0)
        })
        addView(texts)
        addView(TextView(this@MainActivity).apply {
            text = state.label
            textSize = 12.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(stateColor(state))
            setPadding(dp(4), 0, dp(2), 0)
            maxLines = 1
        })
        addView(iconImage("ic_chevron_right", dp(18), textSub))
        setOnClickListener { showModuleDetail(module.id) }
    }

    private fun buildHomeQuickActions(): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        val labels = listOf("管理功能" to 1, "链接规则" to 2, "群接龙" to -1, "运行诊断" to 3)
        labels.forEachIndexed { index, pair ->
            addView(TextView(this@MainActivity).apply {
                text = pair.first
                textSize = 12.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(textMain)
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(12), dp(4), dp(12))
                background = rounded(surface, dp(16), outline)
                isClickable = true
                setOnClickListener { if (pair.second == -1) showSolitaireTool() else renderDestination(pair.second) }
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (index > 0) marginStart = dp(8)
            })
        }
    }

    private fun buildHomeRecentCard(): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(surface, dp(20))
        elevation = dpf(0.5f)
        val snapshot = DiagnosticsStore.snapshot(this@MainActivity)
        val recent = snapshot.events.sortedByDescending { it.ts }.take(3)
        if (recent.isEmpty()) {
            setPadding(dp(16), dp(15), dp(16), dp(15))
            addView(TextView(this@MainActivity).apply {
                text = "暂无运行事件"
                textSize = 14.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(textMain)
            })
            addView(TextView(this@MainActivity).apply {
                text = "启动或重启 TIM 后会收到进程心跳与 Hook 初始化上报；若一直为空，请检查 LSPosed 作用域。"
                textSize = 12f
                setTextColor(textSub)
                setLineSpacing(dpf(1.5f), 1f)
                setPadding(0, dp(4), 0, 0)
            })
        } else {
            setPadding(dp(16), dp(2), dp(16), dp(2))
            isClickable = true
            setOnClickListener { renderDestination(3) }
            recent.forEachIndexed { index, ev ->
                addView(LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(11), 0, dp(11))
                    addView(TextView(this@MainActivity).apply {
                        text = formatTime(ev.ts)
                        textSize = 11f
                        typeface = Typeface.MONOSPACE
                        setTextColor(textSub)
                        width = dp(70)
                    })
                    addView(TextView(this@MainActivity).apply {
                        text = eventLabel(ev)
                        textSize = 11.5f
                        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                        setTextColor(eventColor(ev))
                        setPadding(dp(6), 0, dp(8), 0)
                    })
                    addView(TextView(this@MainActivity).apply {
                        text = ev.message
                        textSize = 12f
                        setTextColor(textMain)
                        maxLines = 1
                        ellipsize = android.text.TextUtils.TruncateAt.END
                    })
                })
                if (index != recent.lastIndex) addView(View(this@MainActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(-1, dp(1))
                    setBackgroundColor(withAlpha(outline, 0.7f))
                })
            }
        }
    }

    private fun buildHomeUpdateRow(): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = rounded(surface, dp(20))
        elevation = dpf(0.5f)
        setPadding(dp(16), dp(14), dp(14), dp(14))
        isClickable = true
        val col = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        col.addView(TextView(this@MainActivity).apply {
            text = "软件更新"
            textSize = 15f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(textMain)
        })
        col.addView(TextView(this@MainActivity).apply {
            text = lastUpdateStatusText
            textSize = 12f
            setTextColor(if (lastUpdateStatusIsWarn) warn else textSub)
            setPadding(0, dp(3), dp(8), 0)
        })
        addView(col)
        addView(TextView(this@MainActivity).apply {
            text = "v${appVersionName()}"
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            setTextColor(textSub)
            setPadding(0, 0, dp(2), 0)
        })
        addView(iconImage("ic_chevron_right", dp(18), textSub))
        setOnClickListener { renderDestination(4) }
    }

    // ==================== 功能中心 ====================

    private fun buildFeaturesPage(): ScrollView {
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(this@MainActivity.background) }
        content.addView(pageTitle("功能中心", "${FeatureRegistry.modules.size} 个 Hook 模块 · ${FeatureRegistry.toggles.size} 个配置项"))
        content.addView(buildFeatureSearch())
        content.addView(buildCategoryChips())
        featureListContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(featureListContainer)
        populateFeatureList(featureQuery)
        return pageScroll(content)
    }

    private fun buildFeatureSearch(): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = rounded(surface, dp(16), outline)
        setPadding(dp(12), 0, dp(6), 0)
        layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(10) }
        addView(iconImage("ic_search", dp(19), textSub))
        val clear = ImageView(this@MainActivity).apply {
            setImageResource(resources.getIdentifier("ic_close", "drawable", packageName))
            setColorFilter(textSub)
            scaleType = ImageView.ScaleType.FIT_CENTER
            visibility = if (featureQuery.isEmpty()) View.GONE else View.VISIBLE
            isClickable = true
            setPadding(dp(8), dp(12), dp(8), dp(12))
        }
        val edit = EditText(this@MainActivity).apply {
            hint = "搜索功能、机制或 key…"
            textSize = 14f
            isSingleLine = true
            setTextColor(textMain)
            setHintTextColor(textSub)
            background = null
            setPadding(dp(8), 0, dp(4), 0)
            layoutParams = LinearLayout.LayoutParams(0, -1, 1f)
            setText(featureQuery)
            if (featureQuery.isNotEmpty()) setSelection(featureQuery.length)
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: android.text.Editable?) {
                    featureQuery = s?.toString().orEmpty()
                    clear.visibility = if (featureQuery.isEmpty()) View.GONE else View.VISIBLE
                    populateFeatureList(featureQuery)
                }
            })
        }
        addView(edit)
        clear.setOnClickListener {
            edit.setText("")
        }
        addView(clear, LinearLayout.LayoutParams(dp(38), dp(42)))
        featureSearchField = edit
    }

    private fun buildCategoryChips(): View = HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        clipToPadding = false
        val row = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(2), dp(4), dp(10))
        }
        val items = listOf("all" to "全部") + FeatureRegistry.categories.map { it.id to it.title }
        items.forEach { (id, title) ->
            val selected = featureCategory == id
            row.addView(TextView(this@MainActivity).apply {
                text = title
                textSize = 13f
                typeface = Typeface.create("sans-serif-medium", if (selected) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (selected) onPrimaryContainer else textSub)
                setPadding(dp(14), dp(8), dp(14), dp(8))
                background = rounded(if (selected) primaryContainer else surface, dp(999), if (selected) 0 else outline)
                isClickable = true
                setOnClickListener {
                    if (featureCategory != id) {
                        featureCategory = id
                        renderDestination(1)
                    }
                }
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                if (id != "all") marginStart = dp(8)
            })
        }
        addView(row)
    }

    private fun featureCategoryHeader(category: FeatureRegistry.Category, count: Int, enabledCount: Int): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(4), dp(18), dp(4), dp(8))
        addView(iconTile(category.icon, dp(25), dp(8), primaryContainer, onPrimaryContainer, dp(5)))
        addView(TextView(this@MainActivity).apply {
            text = "${category.title} · $count 个模块（$enabledCount 个已启用）"
            textSize = 13.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(textSub)
            setPadding(dp(8), 0, 0, 0)
        })
    }

    private fun populateFeatureList(query: String) {
        if (!::featureListContainer.isInitialized) return
        featureListContainer.removeAllViews()
        val q = query.trim()
        val results = FeatureRegistry.searchModules(q, featureCategory)
        if (results.isEmpty()) {
            featureListContainer.addView(buildFeatureEmptyState(q))
            return
        }
        if (q.isNotEmpty()) {
            featureListContainer.addView(TextView(this).apply {
                text = "找到 ${results.size} 个匹配模块"
                textSize = 12f
                setTextColor(textSub)
                setPadding(dp(4), dp(2), dp(4), dp(2))
            })
        }
        for (cat in FeatureRegistry.categories) {
            val mods = results.filter { it.categoryId == cat.id }
            if (mods.isEmpty()) continue
            val enabledCount = mods.count { FeatureRegistry.moduleState(prefs, it) != FeatureRegistry.ModuleState.DISABLED }
            featureListContainer.addView(featureCategoryHeader(cat, mods.size, enabledCount))
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = rounded(surface, dp(20))
                elevation = dpf(0.5f)
                setPadding(dp(16), dp(2), dp(14), dp(2))
            }
            mods.forEachIndexed { index, module ->
                card.addView(buildModuleRow(module))
                if (index != mods.lastIndex) card.addView(View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(-1, dp(1))
                    setBackgroundColor(withAlpha(outline, 0.75f))
                })
            }
            featureListContainer.addView(card)
        }
    }

    private fun buildFeatureEmptyState(query: String): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(16), dp(44), dp(16), dp(24))
        addView(iconImage("ic_search", dp(30), textSub))
        addView(TextView(this@MainActivity).apply {
            text = if (query.isEmpty()) "这个分类暂无功能" else "没有找到相关功能"
            textSize = 16f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(textMain)
            setPadding(0, dp(10), 0, 0)
        })
        addView(TextView(this@MainActivity).apply {
            text = "试试其他关键词，或切换到「全部」分类。"
            textSize = 12.5f
            setTextColor(textSub)
            setPadding(0, dp(4), 0, dp(8))
            gravity = Gravity.CENTER
        })
        if (query.isNotEmpty() || featureCategory != "all") {
            addView(stageTextButton("清除筛选") {
                featureQuery = ""
                featureCategory = "all"
                renderDestination(1)
            })
        }
    }

    private fun buildModuleRow(module: FeatureRegistry.ModuleSpec): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(UiTokens.Size.touchTarget)
        setPadding(0, dp(12), 0, dp(12))
        val state = FeatureRegistry.moduleState(prefs, module)
        val risk = moduleRiskLevel(module)
        val texts = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(dp(2), 0, dp(8), 0)
            isClickable = true
            setOnClickListener { showModuleDetail(module.id) }
        }
        val titleRow = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(TextView(this@MainActivity).apply {
            text = module.title
            textSize = 15f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(textMain)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        if (risk != FeatureRegistry.Risk.LOW) {
            titleRow.addView(TextView(this@MainActivity).apply {
                text = if (risk == FeatureRegistry.Risk.HIGH) "高风险" else "中风险"
                textSize = 10.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(if (risk == FeatureRegistry.Risk.HIGH) onErrorContainer else onWarnContainer)
                setPadding(dp(6), dp(1), dp(6), dp(1))
                background = rounded(if (risk == FeatureRegistry.Risk.HIGH) errorContainer else warnContainer, dp(999))
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(6) }
            })
        }
        texts.addView(titleRow)
        texts.addView(TextView(this@MainActivity).apply {
            text = module.summary
            textSize = 12f
            setTextColor(textSub)
            setLineSpacing(dpf(1.35f), 1f)
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, dp(3), 0, 0)
        })
        addView(texts)
        val toggleSpec = if (module.toggleKeys.size == 1) FeatureRegistry.toggle(module.toggleKeys[0]) else null
        val directSwitch = module.toggleKeys.size == 1 && !module.ruleDriven && toggleSpec != null && !toggleSpec.warning
        if (directSwitch && toggleSpec != null) {
            val key = toggleSpec.key
            val sw = stageSwitch(prefs.getBoolean(key, toggleSpec.defaultOn), true, toggleSpec.title) { checked ->
                setTogglePreference(key, checked, "ui")
            }
            addView(sw)
        } else if (module.toggleKeys.isEmpty() && !module.ruleDriven) {
            addView(TextView(this@MainActivity).apply {
                text = state.label
                textSize = 12.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(stateColor(state))
            })
        } else {
            addView(TextView(this@MainActivity).apply {
                text = state.label
                textSize = 12.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(stateColor(state))
                setPadding(dp(4), 0, dp(2), 0)
            })
            addView(iconImage("ic_chevron_right", dp(18), textSub))
            isClickable = true
            setOnClickListener { showModuleDetail(module.id) }
        }
    }

    private fun stageSwitch(checked: Boolean, enabled: Boolean, label: String = "", onChanged: (Boolean) -> Unit): Switch = Switch(this).apply {
        isChecked = checked
        isEnabled = enabled
        contentDescription = label.ifEmpty { null }
        alpha = if (enabled) 1f else 0.45f
        trackTintList = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(primary, mix(surface, textSub, 0.38f))
        )
        thumbTintList = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(if (dark) surfaceLow else Color.WHITE, if (dark) surfaceLow else Color.WHITE)
        )
        scaleX = 1.04f
        scaleY = 1.04f
        setOnCheckedChangeListener { _, value -> onChanged(value) }
    }

    // ==================== 功能详情 ====================

    private fun showModuleDetail(moduleId: String) {
        val module = FeatureRegistry.module(moduleId) ?: return
        detailModuleId = module.id
        appBar.visibility = View.GONE
        navigationBar.visibility = View.GONE
        renderModuleDetail(module.id)
    }

    private fun closeModuleDetail() {
        detailModuleId = null
        appBar.visibility = View.VISIBLE
        navigationBar.visibility = View.VISIBLE
        renderDestination(selectedDestination)
    }

    private fun renderModuleDetail(moduleId: String) {
        val module = FeatureRegistry.module(moduleId) ?: return
        pageHost.removeAllViews()
        pageHost.addView(buildModuleDetailPage(module), FrameLayout.LayoutParams(-1, -1))
    }

    private fun buildModuleDetailPage(module: FeatureRegistry.ModuleSpec): ScrollView {
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(this@MainActivity.background) }
        val category = FeatureRegistry.categoryById[module.categoryId]
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(14), 0, dp(14))
        }
        header.addView(backButton { closeModuleDetail() })
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(dp(12), 0, 0, 0)
        }
        titleCol.addView(TextView(this@MainActivity).apply {
            text = module.title
            textSize = 22f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            setTextColor(textMain)
            setLineSpacing(dpf(1.2f), 1f)
        })
        titleCol.addView(TextView(this@MainActivity).apply {
            text = "${category?.title ?: "功能"} · ${module.hookClass.ifEmpty { "独立配置项" }}"
            textSize = 12f
            setTextColor(textSub)
            setPadding(0, dp(4), 0, 0)
        })
        header.addView(titleCol)
        content.addView(header)

        val state = FeatureRegistry.moduleState(prefs, module)
        val summaryCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(surface, dp(20))
            elevation = dpf(0.5f)
            setPadding(dp(16), dp(15), dp(16), dp(16))
        }
        summaryCard.addView(TextView(this@MainActivity).apply {
            text = "配置状态：${state.label}"
            textSize = 12.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(stateColor(state))
        })
        summaryCard.addView(TextView(this@MainActivity).apply {
            text = module.summary
            textSize = 14.5f
            setTextColor(textMain)
            setLineSpacing(dpf(2f), 1f)
            setPadding(0, dp(7), 0, 0)
        })
        summaryCard.addView(TextView(this@MainActivity).apply {
            text = "配置状态只代表本地保存的开关；Hook 是否加载、是否 MISS/异常，以下方「运行状态」中 TIM 进程的真实上报为准。"
            textSize = 11.5f
            setTextColor(textSub)
            setLineSpacing(dpf(1.5f), 1f)
            setPadding(0, dp(8), 0, 0)
        })
        addBlock(content, summaryCard, 0)

        if (module.toggleKeys.isNotEmpty()) {
            content.addView(stageSectionLabel(if (module.toggleKeys.size > 1) "开关与子功能" else "功能开关"))
            val switches = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = rounded(surface, dp(20))
                elevation = dpf(0.5f)
                setPadding(dp(16), dp(2), dp(14), dp(2))
            }
            module.toggleKeys.forEachIndexed { index, key ->
                val t = FeatureRegistry.toggle(key) ?: return@forEachIndexed
                switches.addView(buildDetailToggleRow(module, t))
                if (index != module.toggleKeys.lastIndex) switches.addView(View(this@MainActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(-1, dp(1))
                    setBackgroundColor(withAlpha(outline, 0.75f))
                })
            }
            addBlock(content, switches, 0)
        }

        val risky = module.toggleKeys.mapNotNull { FeatureRegistry.toggle(it) }.filter { it.warning || it.risk != FeatureRegistry.Risk.LOW }
        if (risky.isNotEmpty()) {
            content.addView(stageSectionLabel("风险与兼容性"))
            addBlock(content, buildRiskCard(risky), 0)
        }

        content.addView(stageSectionLabel("工作机制"))
        addBlock(content, buildMechanismCard(module), 0)

        content.addView(stageSectionLabel("生效方式"))
        addBlock(content, buildApplyModeCard(module), 0)

        content.addView(stageSectionLabel("运行状态"))
        addBlock(content, buildRuntimeStatusCard(module), 0)
        return pageScroll(content)
    }

    private fun buildDetailToggleRow(module: FeatureRegistry.ModuleSpec, t: FeatureRegistry.ToggleSpec): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(12), 0, dp(12))
        val parentBlock = FeatureRegistry.blockingParent(prefs, t.key)
        val texts = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(0, 0, dp(8), 0)
        }
        val titleRow = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleColor = when {
            t.risk == FeatureRegistry.Risk.HIGH -> errorColor
            t.risk == FeatureRegistry.Risk.MEDIUM -> warn
            else -> textMain
        }
        titleRow.addView(TextView(this@MainActivity).apply {
            text = t.title
            textSize = 15f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(titleColor)
            setLineSpacing(dpf(1.2f), 1f)
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        if (t.risk != FeatureRegistry.Risk.LOW) {
            titleRow.addView(TextView(this@MainActivity).apply {
                text = if (t.risk == FeatureRegistry.Risk.HIGH) "高风险" else "中风险"
                textSize = 10.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(if (t.risk == FeatureRegistry.Risk.HIGH) onErrorContainer else onWarnContainer)
                setPadding(dp(6), dp(1), dp(6), dp(1))
                background = rounded(if (t.risk == FeatureRegistry.Risk.HIGH) errorContainer else warnContainer, dp(999))
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(6) }
            })
        }
        texts.addView(titleRow)
        texts.addView(TextView(this@MainActivity).apply {
            text = t.summary
            textSize = 12f
            setTextColor(textSub)
            setLineSpacing(dpf(1.4f), 1f)
            setPadding(0, dp(3), 0, 0)
        })
        val currentValue = prefs.getBoolean(t.key, t.defaultOn)
        texts.addView(TextView(this@MainActivity).apply {
            text = "${t.key} · 当前 ${if (currentValue) "开" else "关"} · 默认 ${if (t.defaultOn) "开" else "关"}"
            textSize = 10.5f
            typeface = Typeface.MONOSPACE
            setTextColor(textSub)
            setPadding(0, dp(4), 0, 0)
        })
        if (t.warning || t.risk != FeatureRegistry.Risk.LOW) {
            texts.addView(TextView(this@MainActivity).apply {
                text = if (t.risk == FeatureRegistry.Risk.HIGH) "高风险 · 开启前须二次确认；请先阅读上方「风险与兼容性」" else "中风险 · 有副作用，开启前需二次确认"
                textSize = 11f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(titleColor)
                setPadding(0, dp(4), 0, 0)
            })
        }
        if (parentBlock != null) {
            texts.addView(TextView(this@MainActivity).apply {
                text = "依赖「${parentBlock.title}」已关闭；开启父项后此子项才会生效（已保存的值会保留）"
                textSize = 11.5f
                setTextColor(warn)
                setLineSpacing(dpf(1.35f), 1f)
                setPadding(0, dp(4), 0, 0)
            })
        }
        addView(texts)
        val sw = stageSwitch(currentValue, parentBlock == null, t.title) { checked ->
            onToggleRequested(module, t, checked)
        }
        sw.tag = t.key
        addView(sw)
    }

    private fun onToggleRequested(module: FeatureRegistry.ModuleSpec, t: FeatureRegistry.ToggleSpec, newValue: Boolean) {
        if (newValue) {
            if (t.warning || t.risk == FeatureRegistry.Risk.HIGH) {
                showRiskConfirm(module, t) { writeToggle(module, t, true) }
                renderModuleDetail(module.id)
            } else {
                writeToggle(module, t, true)
            }
            return
        }
        val kids = FeatureRegistry.childrenByParent[t.key].orEmpty()
        if (kids.isNotEmpty()) {
            try {
                AlertDialog.Builder(this)
                    .setTitle("关闭「${t.title}」？")
                    .setMessage("将同时停用 ${kids.size} 个子项：${kids.joinToString("、") { it.title }}。\n\n子项已保存的开关值会保留，重新开启总开关后恢复。")
                    .setPositiveButton("关闭并停用子项") { _, _ -> writeToggle(module, t, false) }
                    .setNegativeButton("取消") { _, _ -> renderModuleDetail(module.id) }
                    .setOnCancelListener { renderModuleDetail(module.id) }
                    .show()
            } catch (_: Throwable) {
                renderModuleDetail(module.id)
            }
        } else {
            writeToggle(module, t, false)
        }
    }

    private fun showRiskConfirm(module: FeatureRegistry.ModuleSpec, t: FeatureRegistry.ToggleSpec, onConfirm: () -> Unit) {
        val high = t.risk == FeatureRegistry.Risk.HIGH
        val msg = buildString {
            append(t.title).append("\n\n").append(t.summary).append("\n\n")
            if (high) append("这是高风险功能：可能影响登录/票据或触发账号风控，请确认你了解风险。")
            else append("请确认你接受上述副作用。")
            append("\n\n开启后需要重启 TIM 才会生效。")
        }
        try {
            AlertDialog.Builder(this)
                .setTitle(if (high) "开启高风险功能？" else "开启带副作用的功能？")
                .setMessage(msg)
                .setPositiveButton(if (high) "我了解风险，仍然开启" else "仍要开启") { _, _ -> onConfirm() }
                .setNegativeButton("保持关闭") { _, _ -> renderModuleDetail(module.id) }
                .setOnCancelListener { renderModuleDetail(module.id) }
                .show()
        } catch (_: Throwable) {
            renderModuleDetail(module.id)
        }
    }

    private fun writeToggle(module: FeatureRegistry.ModuleSpec, t: FeatureRegistry.ToggleSpec, value: Boolean) {
        setTogglePreference(t.key, value, "ui")
        renderModuleDetail(module.id)
    }

    private fun buildRiskCard(risky: List<FeatureRegistry.ToggleSpec>): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        val high = risky.any { it.risk == FeatureRegistry.Risk.HIGH }
        val bg = if (high) errorContainer else warnContainer
        val fg = if (high) onErrorContainer else onWarnContainer
        background = rounded(bg, dp(20))
        setPadding(dp(16), dp(15), dp(16), dp(15))
        val head = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(iconImage(if (high) "ic_error" else "ic_warning", dp(20), if (high) errorColor else warn))
        head.addView(TextView(this@MainActivity).apply {
            text = if (high) "风险与兼容性 · HIGH RISK" else "风险与兼容性 · 请注意副作用"
            textSize = 14f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(fg)
            setPadding(dp(8), 0, 0, 0)
        })
        addView(head)
        risky.forEach { t ->
            addView(TextView(this@MainActivity).apply {
                text = "• ${t.title}（${t.risk.label}）\n${t.summary}"
                textSize = 12.5f
                setTextColor(fg)
                setLineSpacing(dpf(1.5f), 1f)
                setPadding(0, dp(8), 0, 0)
            })
        }
    }

    private fun buildMechanismCard(module: FeatureRegistry.ModuleSpec): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(surface, dp(20))
        elevation = dpf(0.5f)
        setPadding(dp(16), dp(15), dp(16), dp(15))
        addView(TextView(this@MainActivity).apply {
            text = module.mechanism
            textSize = 13.5f
            setTextColor(textMain)
            setLineSpacing(dpf(2f), 1f)
        })
        addView(View(this@MainActivity).apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(1)).apply { topMargin = dp(13) }
            setBackgroundColor(withAlpha(outline, 0.75f))
        })
        addView(TextView(this@MainActivity).apply {
            text = if (module.hookClass.isNotEmpty()) "Hook 类 · ${module.hookClass}" else "配置项 · 不绑定 Hook"
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            setTextColor(textSub)
            setPadding(0, dp(10), 0, 0)
        })
        addView(TextView(this@MainActivity).apply {
            text = "作用进程 · ${module.scopes}"
            textSize = 11.5f
            setTextColor(textSub)
            setLineSpacing(dpf(1.4f), 1f)
            setPadding(0, dp(5), 0, 0)
        })
        addView(TextView(this@MainActivity).apply {
            text = "日志标签 · ${module.logTag}"
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            setTextColor(textSub)
            setPadding(0, dp(5), 0, 0)
        })
    }

    private fun buildApplyModeCard(module: FeatureRegistry.ModuleSpec): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(surface, dp(20))
        elevation = dpf(0.5f)
        setPadding(dp(16), dp(15), dp(16), dp(15))
        val row = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
        }
        row.addView(iconImage("ic_schedule", dp(20), primary))
        val col = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(dp(10), 0, 0, 0)
        }
        val applyText = if (module.ruleDriven) {
            "链接规则在点击时实时读取，修改后立即生效，无需重启 TIM。"
        } else {
            "重启 TIM 后生效：Hook 是否安装由 TIM 进程启动时读取的配置决定。"
        }
        col.addView(TextView(this@MainActivity).apply {
            text = applyText
            textSize = 13.5f
            setTextColor(textMain)
            setLineSpacing(dpf(1.8f), 1f)
        })
        val hasChildren = module.toggleKeys.any { FeatureRegistry.childrenByParent[it].orEmpty().isNotEmpty() }
        if (hasChildren) {
            col.addView(TextView(this@MainActivity).apply {
                text = "关闭总开关不会清除子开关已保存的值；重新开启总开关后，子项按原保存值恢复生效。"
                textSize = 12f
                setTextColor(textSub)
                setLineSpacing(dpf(1.5f), 1f)
                setPadding(0, dp(6), 0, 0)
            })
        }
        row.addView(col)
        addView(row)
        if (module.ruleDriven) {
            addView(stageTextButton("打开规则中心 →") {
                renderDestination(2)
            })
        }
    }

    private fun buildRuntimeStatusCard(module: FeatureRegistry.ModuleSpec): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(surfaceLow, dp(20))
        setPadding(dp(16), dp(15), dp(16), dp(12))
        val snapshot = DiagnosticsStore.snapshot(this@MainActivity)
        val health = moduleHealth(snapshot, module)
        val head = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(iconImage(
            when (health.label) {
                "异常", "MISS", "不支持" -> "ic_error"
                "运行中" -> "ic_check_circle"
                "部分可用" -> "ic_warning"
                else -> "ic_info"
            },
            dp(19), health.color
        ))
        head.addView(TextView(this@MainActivity).apply {
            text = "运行状态：${health.label}（来自 TIM 进程真实上报）"
            textSize = 14f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(health.color)
            setPadding(dp(8), 0, 0, 0)
        })
        addView(head)
        addView(TextView(this@MainActivity).apply {
            text = health.detail
            textSize = 12.5f
            setTextColor(if (health.label == "异常" || health.label == "MISS") errorColor else textMain)
            setLineSpacing(dpf(1.5f), 1f)
            setPadding(0, dp(5), 0, 0)
        })
        val applied = snapshot.applied
        val runtimeLine = if (module.ruleDriven) {
            "规则驱动：链接规则在点击时实时读取，不参与布尔开关快照与待重启比较。"
        } else if (applied == null) {
            "尚未收到 TIM 已加载配置快照（appliedSnapshot）；重启 TIM 后才有真实运行态。"
        } else {
            val on = module.toggleKeys.any { k ->
                val t = FeatureRegistry.toggle(k)
                val enabled = applied.toggles[k] ?: t?.defaultOn ?: false
                enabled && (t?.dependsOn ?: emptyList()).all { p -> applied.toggles[p] ?: FeatureRegistry.toggle(p)?.defaultOn ?: false }
            }
            "TIM 已加载快照：${formatDateTime(applied.ts)} · ${applied.proc.ifBlank { "未知进程" }} · 模块 ${applied.moduleVersion}；本模块配置为${if (on) "开启" else "关闭"}。"
        }
        addView(TextView(this@MainActivity).apply {
            text = runtimeLine
            textSize = 11.5f
            setTextColor(textSub)
            setLineSpacing(dpf(1.5f), 1f)
            setPadding(0, dp(5), 0, 0)
        })
        addView(stageTextButton("查看运行诊断 →") {
            renderDestination(3)
        })
    }

    // ==================== Stage 5：设置 / 主题 / 备份 / 预设 / 关于 ====================

    private fun buildSettingsPage(): ScrollView {
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(this@MainActivity.background) }
        content.addView(pageTitle("设置", "外观、主题、更新、备份与关于"))

        content.addView(stageSectionLabel("外观"))
        addBlock(content, buildStyleSettingCard(), 0)

        content.addView(stageSectionLabel("主题与动态取色"))
        addBlock(content, buildThemeSettingCard(), 0)

        content.addView(stageSectionLabel("软件更新"))
        addBlock(content, buildUpdateCard(), 0)

        content.addView(stageSectionLabel("数据与备份"))
        addBlock(content, buildBackupCard(), 0)

        content.addView(stageSectionLabel("配置预设"))
        addBlock(content, buildPresetsCard(), 0)

        content.addView(stageSectionLabel("关于"))
        addBlock(content, buildAboutCard(), 0)
        addBlock(content, buildSettingsFooter(), 16)
        return pageScroll(content)
    }

    private fun buildStyleSettingCard(): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(surface, dp(20))
        elevation = dpf(0.5f)
        setPadding(dp(16), dp(15), dp(16), dp(16))
        addView(TextView(this@MainActivity).apply {
            text = "页面风格"
            textSize = 15f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(textMain)
        })
        addView(TextView(this@MainActivity).apply {
            text = "Miuix：HyperOS 式柔和留白与中性表面（默认推荐）。Material：Expressive tonal 表面，仅外观变体，不改变功能结构与交互。"
            textSize = 12f
            setTextColor(textSub)
            setLineSpacing(dpf(1.5f), 1f)
            setPadding(0, dp(4), 0, dp(10))
        })
        val row = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(styleOption("Miuix", "默认推荐 · 柔和留白", true), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(View(this@MainActivity).apply { layoutParams = LinearLayout.LayoutParams(dp(8), 1) })
        row.addView(styleOption("Material", "Expressive 取色 · 仅外观变体", false), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        addView(row)
    }

    private fun themeChoiceChip(label: String, selected: Boolean, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 13f
        typeface = Typeface.create("sans-serif-medium", if (selected) Typeface.BOLD else Typeface.NORMAL)
        setTextColor(if (selected) onPrimaryContainer else textSub)
        gravity = Gravity.CENTER
        setPadding(dp(6), dp(9), dp(6), dp(9))
        background = rounded(if (selected) primaryContainer else surfaceLow, dp(999), if (selected) 0 else outline)
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun buildThemeSettingCard(): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(surface, dp(20))
        elevation = dpf(0.5f)
        setPadding(dp(16), dp(15), dp(16), dp(12))
        val colorMode = prefs.getString("colorMode", "system") ?: "system"
        val monet = prefs.getBoolean("monet", true)
        val seed = prefs.getInt("themeSeed", 0)

        addView(TextView(this@MainActivity).apply {
            text = "颜色模式"
            textSize = 15f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(textMain)
        })
        val modes = listOf("system" to "跟随系统", "light" to "浅色", "dark" to "深色")
        val modeRow = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(9), 0, dp(4))
        }
        modes.forEachIndexed { idx, pair ->
            modeRow.addView(themeChoiceChip(pair.second, colorMode == pair.first) {
                if (colorMode != pair.first) {
                    prefs.edit().putString("colorMode", pair.first).commit()
                    makePrefsWorldReadable()
                    recreate()
                }
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (idx > 0) marginStart = dp(8)
            })
        }
        addView(modeRow)

        addView(View(this@MainActivity).apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(1)).apply { topMargin = dp(12) }
            setBackgroundColor(withAlpha(outline, 0.75f))
        })
        val monetRow = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, dp(10))
        }
        val monetCol = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(0, 0, dp(8), 0)
        }
        monetCol.addView(TextView(this@MainActivity).apply {
            text = "Monet 动态取色"
            textSize = 15f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(textMain)
        })
        monetCol.addView(TextView(this@MainActivity).apply {
            text = if (Build.VERSION.SDK_INT >= 31) "开启时跟随壁纸主色（Android 12+ 系统动态色）；关闭后启用下方主色调。"
            else "Android 8–11 不支持系统动态色：始终使用下方主色调。"
            textSize = 12f
            setTextColor(textSub)
            setLineSpacing(dpf(1.45f), 1f)
            setPadding(0, dp(3), 0, 0)
        })
        monetRow.addView(monetCol)
        monetRow.addView(stageSwitch(monet, true, "Monet 动态取色") { checked ->
            prefs.edit().putBoolean("monet", checked).commit()
            makePrefsWorldReadable()
            recreate()
        })
        addView(monetRow)

        addView(View(this@MainActivity).apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(1)).apply { topMargin = dp(2) }
            setBackgroundColor(withAlpha(outline, 0.75f))
        })
        val dynamicAccent = monet && Build.VERSION.SDK_INT >= 31
        val effectiveColor = if (dynamicAccent) "跟随壁纸（Monet）" else ThemeManager.accentName(seed)
        val previewColor = if (dynamicAccent) primary else (if (seed == 0) ThemeManager.BRAND_SEED else seed)
        val accentRow = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, dp(4))
            isClickable = !dynamicAccent
            alpha = if (dynamicAccent) 0.62f else 1f
            addView(View(this@MainActivity).apply {
                layoutParams = LinearLayout.LayoutParams(dp(22), dp(22)).apply { marginEnd = dp(10) }
                background = rounded(previewColor, dp(999), outline)
            })
            val col = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            col.addView(TextView(this@MainActivity).apply {
                text = "主色调"
                textSize = 15f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(textMain)
            })
            col.addView(TextView(this@MainActivity).apply {
                text = if (dynamicAccent) "当前：$effectiveColor · 自定义色板暂不生效，关闭 Monet 后可选"
                else "当前：$effectiveColor · 点击选择预设色或自定义 Hex"
                textSize = 12f
                setTextColor(textSub)
                setPadding(0, dp(3), 0, 0)
            })
            addView(col)
            if (!dynamicAccent) addView(iconImage("ic_chevron_right", dp(18), textSub))
            setOnClickListener { if (!dynamicAccent) showAccentPickerDialog() }
        }
        addView(accentRow)
    }

    private fun showAccentPickerDialog() {
        val items = ArrayList<String>()
        items.add("跟随壁纸（Monet 动态取色）")
        ThemeManager.ACCENT_PRESETS.forEach { (name, color) -> items.add("$name  #${String.format("%06X", 0xFFFFFF and color)}") }
        items.add("自定义 Hex…")
        try {
            AlertDialog.Builder(this).setTitle("主色调").setItems(items.toTypedArray()) { _, which ->
                when {
                    which == 0 -> {
                        prefs.edit().putBoolean("monet", true).putInt("themeSeed", 0).commit()
                        makePrefsWorldReadable(); recreate()
                    }
                    which in 1..ThemeManager.ACCENT_PRESETS.size -> {
                        val color = ThemeManager.ACCENT_PRESETS[which - 1].second
                        prefs.edit().putBoolean("monet", false).putInt("themeSeed", color).commit()
                        makePrefsWorldReadable(); recreate()
                    }
                    else -> showCustomAccentDialog()
                }
            }.setNegativeButton("取消", null).show()
        } catch (_: Throwable) {
        }
    }

    private fun showCustomAccentDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(6), dp(22), 0)
        }
        box.addView(TextView(this).apply {
            text = "输入 #RRGGBB 形式的颜色值（例如 #0E9A8C）。应用后会关闭 Monet，使用该颜色生成协调色板。"
            textSize = 12.5f
            setTextColor(textSub)
            setLineSpacing(dpf(1.5f), 1f)
        })
        val input = EditText(this).apply {
            hint = "#0E9A8C"
            textSize = 14f
            typeface = Typeface.MONOSPACE
            isSingleLine = true
            setTextColor(textMain)
            setHintTextColor(withAlpha(textSub, 0.72f))
            background = rounded(surfaceLow, dp(14), outline)
            setPadding(dp(13), dp(11), dp(13), dp(11))
        }
        box.addView(input, LinearLayout.LayoutParams(-1, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })
        val err = TextView(this).apply {
            textSize = 12f
            setTextColor(errorColor)
            setPadding(0, dp(7), 0, 0)
            visibility = View.GONE
        }
        box.addView(err)
        val dlg = AlertDialog.Builder(this).setTitle("自定义主色调").setView(box)
            .setPositiveButton("应用", null).setNegativeButton("取消", null).create()
        dlg.setOnShowListener {
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val raw = input.text.toString().trim().removePrefix("#")
                if (!Regex("^[0-9a-fA-F]{6}$").matches(raw)) {
                    err.text = "请输入 6 位十六进制颜色，例如 #0E9A8C"
                    err.visibility = View.VISIBLE
                    return@setOnClickListener
                }
                val color = (0xFF000000.toInt() or raw.toLong(16).toInt())
                prefs.edit().putBoolean("monet", false).putInt("themeSeed", color).commit()
                makePrefsWorldReadable()
                dlg.dismiss()
                recreate()
            }
        }
        dlg.show()
    }

    private fun buildBackupCard(): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(surface, dp(20))
        elevation = dpf(0.5f)
        setPadding(dp(16), dp(15), dp(16), dp(15))
        addView(TextView(this@MainActivity).apply {
            text = "备份与恢复"
            textSize = 15f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(textMain)
        })
        addView(TextView(this@MainActivity).apply {
            text = "导出 ${FeatureRegistry.toggles.size} 个功能开关、3 项链接规则、外观设置与自动更新策略为 JSON（schema=1）。不包含账号、票据、设备标识、诊断日志/心跳、lastRunVersionCode、待安装文件或任何运行态数据。"
            textSize = 12f
            setTextColor(textSub)
            setLineSpacing(dpf(1.5f), 1f)
            setPadding(0, dp(4), 0, dp(10))
        })
        val row = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(settingsActionButton("导出备份", primary, onPrimary) { startBackupExport() }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(View(this@MainActivity).apply { layoutParams = LinearLayout.LayoutParams(dp(10), 1) })
        row.addView(settingsActionButton("导入备份", surfaceLow, textMain, outline) { startBackupImport() }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        addView(row)
        if (backupStatusText.isNotEmpty()) addView(TextView(this@MainActivity).apply {
            text = backupStatusText
            textSize = 12f
            setTextColor(primary)
            setLineSpacing(dpf(1.45f), 1f)
            setPadding(0, dp(9), 0, 0)
        })
        addView(TextView(this@MainActivity).apply {
            text = "导入前会展示差异预览；若备份包含高风险 / 带副作用项开启状态，需要再次明确确认。布尔开关导入后需重启 TIM 生效；链接规则立即生效；外观立即生效。"
            textSize = 11.5f
            setTextColor(textSub)
            setLineSpacing(dpf(1.45f), 1f)
            setPadding(0, dp(8), 0, 0)
        })
    }

    private fun settingsActionButton(label: String, bg: Int, fg: Int, stroke: Int = 0, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 13.5f
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        setTextColor(fg)
        gravity = Gravity.CENTER
        setPadding(dp(10), dp(11), dp(10), dp(11))
        background = rounded(bg, dp(999), stroke)
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun startBackupExport() {
        try {
            val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.getDefault()).format(Date())
            val name = "BT7274-backup-v${appVersionName()}-$stamp.json"
            val intent = android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(android.content.Intent.CATEGORY_OPENABLE)
                type = "application/json"
                putExtra(android.content.Intent.EXTRA_TITLE, name)
            }
            startActivityForResult(intent, REQ_EXPORT_BACKUP)
        } catch (t: Throwable) {
            showSimpleDialog("无法打开文件选择器", t.message ?: t.javaClass.simpleName)
        }
    }

    private fun startBackupImport() {
        try {
            val intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(android.content.Intent.CATEGORY_OPENABLE)
                // 与导出保持 application/json：ColorOS 上会直接进入「下载内容」，避免 */* 触发文件管理的指纹门禁
                type = "application/json"
            }
            startActivityForResult(intent, REQ_IMPORT_BACKUP)
        } catch (t: Throwable) {
            showSimpleDialog("无法打开文件选择器", t.message ?: t.javaClass.simpleName)
        }
    }

    private fun exportBackupTo(uri: android.net.Uri) {
        try {
            val json = BackupManager.build(this, prefs)
            contentResolver.openOutputStream(uri, "wt")?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                ?: throw IllegalStateException("无法写入目标文件")
            val size = json.toByteArray(Charsets.UTF_8).size
            backupStatusText = "已导出备份（${size} 字节）：${FeatureRegistry.toggles.size} 个开关、3 项链接规则、外观与更新策略。"
            showSimpleDialog("导出成功", backupStatusText + "\n\n文件为 JSON（schema=1），请妥善保管；不包含账号、设备标识或运行日志。")
            rerenderPreservingScroll()
        } catch (t: Throwable) {
            showSimpleDialog("导出失败", t.message ?: t.javaClass.simpleName)
        }
    }

    private fun importBackupFrom(uri: android.net.Uri) {
        try {
            val text = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                val sb = StringBuilder()
                val buf = CharArray(4096)
                var total = 0
                while (true) {
                    val n = reader.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > 512 * 1024) throw IllegalStateException("备份文件超过 512KB 上限")
                    sb.append(buf, 0, n)
                }
                sb.toString()
            } ?: throw IllegalStateException("无法读取所选文件")
            val res = BackupManager.parse(text)
            if (res.error != null || res.data == null) {
                showSimpleDialog("无法导入", res.error ?: "备份内容无效")
                return
            }
            showImportPreview(res.data)
        } catch (t: Throwable) {
            showSimpleDialog("导入失败", t.message ?: t.javaClass.simpleName)
        }
    }

    private data class BackupPlan(
        val toggleChanges: List<Triple<String, Boolean, Boolean>>,
        val linkChanges: List<Triple<String, String, String>>,
        val appearanceChanges: List<Triple<String, String, String>>,
        val settingsChanges: List<Triple<String, String, String>>,
        val warnings: List<FeatureRegistry.ToggleSpec>,
        val effectiveToggles: Map<String, Boolean>,
        val dependencyBlocked: List<String>
    )

    private fun planBackup(data: BackupManager.BackupData): BackupPlan {
        val currentToggles = FeatureRegistry.toggles.associate { it.key to prefs.getBoolean(it.key, it.defaultOn) }
        val proposed = LinkedHashMap(currentToggles)
        for ((k, v) in data.toggles) {
            if (FeatureRegistry.toggle(k) != null) proposed[k] = v
        }
        val enforced = ConfigCompatibility.enforceDependencies(proposed, toggleDependencies())
        val effectiveToggles = data.toggles.mapValues { (k, _) -> enforced[k] == true }
        val dependencyBlocked = data.toggles.filter { it.value && !(effectiveToggles[it.key] ?: false) }.keys.toList()
        val toggleChanges = ArrayList<Triple<String, Boolean, Boolean>>()
        for ((k, v) in effectiveToggles) {
            val cur = currentToggles[k] ?: FeatureRegistry.toggle(k)?.defaultOn ?: false
            if (cur != v) toggleChanges.add(Triple(k, cur, v))
        }
        val linkChanges = ArrayList<Triple<String, String, String>>()
        for ((k, v) in data.linkRules) {
            val cur = prefs.getString(k, "") ?: ""
            if (cur != v) linkChanges.add(Triple(k, cur, v))
        }
        val appChanges = ArrayList<Triple<String, String, String>>()
        for ((k, v) in data.appearance) {
            val cur = when (k) {
                "uiStyle" -> prefs.getString(k, "miuix") ?: "miuix"
                "colorMode" -> prefs.getString(k, "system") ?: "system"
                "monet" -> prefs.getBoolean(k, true).toString()
                else -> prefs.getInt(k, 0).toString()
            }
            val nv = v.toString()
            if (cur != nv) appChanges.add(Triple(k, cur, nv))
        }
        val setChanges = ArrayList<Triple<String, String, String>>()
        for ((k, v) in data.settings) {
            if (k == "autoUpdate") {
                val cur = prefs.getBoolean(k, true).toString()
                if (cur != v.toString()) setChanges.add(Triple(k, cur, v.toString()))
            }
        }
        return BackupPlan(
            toggleChanges, linkChanges, appChanges, setChanges,
            BackupManager.warningToggles(data.copy(toggles = effectiveToggles)),
            effectiveToggles, dependencyBlocked
        )
    }

    private fun showImportPreview(data: BackupManager.BackupData) {
        val plan = planBackup(data)
        val sb = StringBuilder()
        sb.append("文件导出版本：").append(if (data.appVersion.isBlank()) "未知" else "v${data.appVersion}").append("\n\n")
        sb.append("开关：将变更 ").append(plan.toggleChanges.size).append(" 项")
        if (plan.toggleChanges.isNotEmpty()) {
            val on = plan.toggleChanges.count { it.third }
            val off = plan.toggleChanges.count { !it.third }
            sb.append("（开启 ").append(on).append(" · 关闭 ").append(off).append("）")
        }
        sb.append("\n链接规则：").append(plan.linkChanges.size).append(" 项变更")
        sb.append("\n外观：").append(plan.appearanceChanges.size).append(" 项变更")
        sb.append("\n更新策略：").append(plan.settingsChanges.size).append(" 项变更")
        if (data.unknownKeys.isNotEmpty()) sb.append("\n忽略未知 key：").append(data.unknownKeys.size).append(" 项")
        if (data.typeErrors.isNotEmpty()) sb.append("\n类型不符跳过：").append(data.typeErrors.size).append(" 项")
        if (plan.dependencyBlocked.isNotEmpty()) {
            sb.append("\n依赖保护自动关闭：")
            sb.append(plan.dependencyBlocked.joinToString("、") { FeatureRegistry.toggle(it)?.title ?: it })
        }
        if (plan.toggleChanges.isNotEmpty()) {
            sb.append("\n\n将变更的开关：\n")
            plan.toggleChanges.take(10).forEach { (k, before, after) ->
                sb.append("• ").append(FeatureRegistry.toggle(k)?.title ?: k).append("：")
                    .append(if (before) "开" else "关").append(" → ").append(if (after) "开" else "关").append("\n")
            }
            if (plan.toggleChanges.size > 10) sb.append("… 另有 ").append(plan.toggleChanges.size - 10).append(" 项\n")
        }
        if (plan.appearanceChanges.isNotEmpty()) {
            sb.append("\n外观变更：\n")
            plan.appearanceChanges.forEach { (k, before, after) -> sb.append("• ").append(k).append("：").append(before).append(" → ").append(after).append("\n") }
        }
        if (data.typeErrors.isNotEmpty()) {
            sb.append("\n已跳过的字段：\n")
            data.typeErrors.take(6).forEach { sb.append("• ").append(it).append("\n") }
            if (data.typeErrors.size > 6) sb.append("… 另有 ").append(data.typeErrors.size - 6).append(" 项\n")
        }
        sb.append("\n说明：布尔开关导入后需重启 TIM 生效；链接规则立即生效；外观设置将在导入完成后重新加载界面。")
        if (plan.warnings.isNotEmpty()) {
            sb.append("\n\n⚠ 备份包含以下高风险 / 带副作用项为开启状态：\n")
            plan.warnings.forEach { sb.append("• ").append(it.title).append("（").append(it.risk.label).append("）\n") }
            sb.append("应用前还需要再次明确确认。")
        }
        try {
            AlertDialog.Builder(this)
                .setTitle("导入备份预览")
                .setMessage(sb.toString())
                .setPositiveButton("继续导入") { _, _ ->
                    if (plan.warnings.isNotEmpty()) showImportRiskConfirm(data, plan) else applyBackup(data, plan)
                }
                .setNegativeButton("取消", null)
                .show()
        } catch (_: Throwable) {
        }
    }

    private fun showImportRiskConfirm(data: BackupManager.BackupData, plan: BackupPlan) {
        val sb = StringBuilder()
        sb.append("该备份希望将以下高风险 / 带副作用项设为开启：\n\n")
        plan.warnings.forEach { sb.append("• ").append(it.title).append("（").append(it.risk.label).append("）\n   ").append(it.summary).append("\n\n") }
        if (plan.warnings.any { it.risk == FeatureRegistry.Risk.HIGH }) {
            sb.append("HIGH 风险项可能影响登录/票据或触发账号风控；备份不会默认导入这些项，必须由你明确确认。\n\n")
        }
        sb.append("其他开关、链接规则与外观设置将同时一并应用。确认要继续吗？")
        try {
            AlertDialog.Builder(this)
                .setTitle("备份包含高风险配置")
                .setMessage(sb.toString())
                .setPositiveButton("我了解风险，继续导入") { _, _ -> applyBackup(data, plan) }
                .setNegativeButton("取消导入", null)
                .show()
        } catch (_: Throwable) {
        }
    }

    private fun applyBackup(data: BackupManager.BackupData, plan: BackupPlan) {
        val edit = prefs.edit()
        for ((k, v) in plan.effectiveToggles) edit.putBoolean(k, v)
        for ((k, v) in data.linkRules) edit.putString(k, v)
        for ((k, v) in data.appearance) {
            when (k) {
                "uiStyle", "colorMode" -> edit.putString(k, v.toString())
                "monet" -> edit.putBoolean(k, v as? Boolean ?: true)
                "themeSeed" -> edit.putInt(k, (v as? Number)?.toInt() ?: 0)
            }
        }
        for ((k, v) in data.settings) if (k == "autoUpdate") edit.putBoolean(k, v as? Boolean ?: true)
        edit.commit()
        makePrefsWorldReadable()
        for ((k, oldValue, newValue) in plan.toggleChanges) {
            DiagnosticsStore.recordConfigChange(this, k, if (oldValue) "开" else "关", if (newValue) "开" else "关", FeatureRegistry.toggle(k)?.title ?: k, "import")
        }
        for ((k, before, after) in plan.linkChanges) {
            val label = when (k) {
                "linkPkgBili" -> "哔哩哔哩目标包名"
                "linkPkgXhs" -> "小红书目标包名"
                "linkOpenRules" -> "自定义域名规则"
                else -> k
            }
            fun short(s: String): String = if (s.isBlank()) "空" else s.replace("\n", " / ").take(80)
            DiagnosticsStore.recordConfigChange(this, k, short(before), short(after), label, "import")
        }
        val summary = "开关变更 ${plan.toggleChanges.size} 项 · 链接规则变更 ${plan.linkChanges.size} 项 · 外观变更 ${plan.appearanceChanges.size} 项 · 更新策略变更 ${plan.settingsChanges.size} 项"
        backupStatusText = "导入完成：$summary"
        val appearanceChanged = plan.appearanceChanges.isNotEmpty()
        try {
            AlertDialog.Builder(this)
                .setTitle("导入完成")
                .setMessage("$summary\n\n• 布尔开关：重启 TIM 后生效\n• 链接规则：已立即生效\n• 外观设置：${if (appearanceChanged) "即将重新加载界面生效" else "无变化"}")
                .setPositiveButton("知道了") { _, _ -> if (appearanceChanged) recreate() else rerenderPreservingScroll() }
                .setOnCancelListener { if (appearanceChanged) recreate() else rerenderPreservingScroll() }
                .show()
        } catch (_: Throwable) {
            if (appearanceChanged) recreate() else rerenderPreservingScroll()
        }
    }

    // ==================== 配置预设 ====================

    private fun toggleDependencies(): Map<String, List<String>> =
        FeatureRegistry.toggles.filter { it.dependsOn.isNotEmpty() }.associate { it.key to it.dependsOn }

    private fun presetOnKeys(id: String): Set<String> {
        val lowDaily = FeatureRegistry.toggles.filter { it.defaultOn && it.risk == FeatureRegistry.Risk.LOW }.map { it.key }.toSet()
        return when (id) {
            "minimal" -> FeatureRegistry.toggles.filter { it.categoryId in listOf("message", "ui_clean") && it.defaultOn && it.risk == FeatureRegistry.Risk.LOW }.map { it.key }.toSet()
            "full" -> lowDaily
            else -> lowDaily
        }
    }

    private fun buildPresetsCard(): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(surface, dp(20))
        elevation = dpf(0.5f)
        setPadding(dp(16), dp(15), dp(16), dp(15))
        addView(TextView(this@MainActivity).apply {
            text = "配置预设"
            textSize = 15f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(textMain)
        })
        addView(TextView(this@MainActivity).apply {
            text = "预设只修改 ${FeatureRegistry.toggles.size} 个布尔开关，不改链接规则、外观或更新设置；应用前先预览差异。HIGH 风险项（AppID → QQ、环境检测上报拦截）永不自动开启，只能到功能详情手动确认。"
            textSize = 12f
            setTextColor(textSub)
            setLineSpacing(dpf(1.5f), 1f)
            setPadding(0, dp(4), 0, dp(10))
        })
        val row = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val items = listOf("minimal" to "极简", "daily" to "日常", "full" to "完整增强")
        items.forEachIndexed { idx, pair ->
            row.addView(settingsActionButton(pair.second, surfaceLow, textMain, outline) { showPresetPreview(pair.first) },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { if (idx > 0) marginStart = dp(8) })
        }
        addView(row)
        addView(TextView(this@MainActivity).apply {
            text = "极简：只保留消息增强 + 界面净化中默认推荐项（18 项）\n日常：全部默认推荐的 LOW 风险项（38 项）\n完整增强：日常 + 带副作用的「隐藏空间 VIP 提示」需二次确认（HIGH 项仍需手动）"
            textSize = 11.5f
            setTextColor(textSub)
            setLineSpacing(dpf(1.5f), 1f)
            setPadding(0, dp(9), 0, 0)
        })
    }

    private fun showPresetPreview(id: String) {
        val name = when (id) { "minimal" -> "极简模式"; "daily" -> "日常模式（推荐）"; else -> "完整增强" }
        val onSet = presetOnKeys(id)
        val rawTarget = FeatureRegistry.toggles.associate { it.key to (it.key in onSet) }
        val target = ConfigCompatibility.enforceDependencies(rawTarget, toggleDependencies())
        val blockedByDependency = rawTarget.filter { it.value && target[it.key] == false }.keys
        val onCount = FeatureRegistry.toggles.count { target[it.key] == true && !prefs.getBoolean(it.key, it.defaultOn) }
        val offCount = FeatureRegistry.toggles.count { target[it.key] != true && prefs.getBoolean(it.key, it.defaultOn) }
        val mediumKeys = if (id == "full") listOf("hideQZoneVipTip") else emptyList()
        val sb = StringBuilder()
        sb.append(when (id) {
            "minimal" -> "只开启「消息增强 + 界面净化」中默认开启且 LOW 风险的项（${onSet.size} 项），其余关闭。"
            "daily" -> "开启全部默认开启且 LOW 风险的项（${onSet.size} 项）；三个默认关闭项（含 HIGH 风险）保持关闭。"
            else -> "开启全部默认开启且 LOW 风险的项（${onSet.size} 项），并可选开启带副作用的「隐藏空间 VIP 提示」（MEDIUM，默认关闭，需再次确认）。"
        })
        sb.append("\n\n与当前配置相比：将开启 $onCount 项 · 将关闭 $offCount 项。")
        sb.append("\n\n不修改：链接规则、外观、更新策略。")
        sb.append("\n生效方式：重启 TIM 后生效。")
        if (blockedByDependency.isNotEmpty()) {
            sb.append("\n\n依赖保护：以下项目因父依赖未启用而被自动关闭：")
            sb.append(blockedByDependency.joinToString("、") { FeatureRegistry.toggle(it)?.title ?: it })
        }
        if (mediumKeys.isNotEmpty()) {
            sb.append("\n\n完整增强包含默认关闭的 MEDIUM 项：")
            mediumKeys.forEach { k -> FeatureRegistry.toggle(k)?.let { sb.append("\n• ${it.title} — ${it.summary}") } }
            sb.append("\nHIGH 风险项不会自动开启：AppID → QQ、环境检测上报拦截。")
        }
        val dlg = AlertDialog.Builder(this).setTitle("应用预设 · $name").setMessage(sb.toString())
            .setPositiveButton("应用预设", null).setNegativeButton("取消", null).create()
        dlg.setOnShowListener {
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                dlg.dismiss()
                if (mediumKeys.isNotEmpty() && mediumKeys.any { !prefs.getBoolean(it, false) }) {
                    showPresetMediumConfirm(id, onSet, mediumKeys)
                } else {
                    applyPreset(id, onSet, emptySet())
                }
            }
        }
        dlg.show()
    }

    private fun showPresetMediumConfirm(id: String, onSet: Set<String>, mediumKeys: List<String>) {
        val sb = StringBuilder("「完整增强」额外包含带副作用项，开启后请确认你接受：\n\n")
        mediumKeys.forEach { k -> FeatureRegistry.toggle(k)?.let { sb.append("• ${it.title}（${it.risk.label}）\n  ${it.summary}\n\n") } }
        sb.append("HIGH 风险项仍保持关闭，需要到功能详情页单独确认开启。")
        try {
            AlertDialog.Builder(this).setTitle("开启带副作用项？").setMessage(sb.toString())
                .setPositiveButton("确认开启并应用") { _, _ -> applyPreset(id, onSet, mediumKeys.toSet()) }
                .setNegativeButton("仅应用 LOW 风险项") { _, _ -> applyPreset(id, onSet, emptySet()) }
                .setOnCancelListener { }
                .show()
        } catch (_: Throwable) {
        }
    }

    private fun applyPreset(id: String, onSet: Set<String>, extraOn: Set<String>) {
        val before = FeatureRegistry.toggles.associate { it.key to prefs.getBoolean(it.key, it.defaultOn) }
        val requested = FeatureRegistry.toggles.associate { it.key to ((it.key in onSet) || (it.key in extraOn)) }
        val target = ConfigCompatibility.enforceDependencies(requested, toggleDependencies())
        val edit = prefs.edit()
        for (t in FeatureRegistry.toggles) edit.putBoolean(t.key, target[t.key] == true)
        edit.commit()
        makePrefsWorldReadable()
        for (t in FeatureRegistry.toggles) {
            val newValue = target[t.key] == true
            val oldValue = before[t.key] ?: t.defaultOn
            if (oldValue != newValue) {
                DiagnosticsStore.recordConfigChange(this, t.key, if (oldValue) "开" else "关", if (newValue) "开" else "关", t.title, "preset")
            }
        }
        // 先计算差异用于反馈（与旧值比较已不可得，展示目标摘要）
        val name = when (id) { "minimal" -> "极简模式"; "daily" -> "日常模式（推荐）"; "full" -> "完整增强"; else -> "自定义" }
        val enabled = target.values.count { it }
        backupStatusText = ""
        try {
            AlertDialog.Builder(this)
                .setTitle("已应用 · $name")
                .setMessage("当前启用偏好：$enabled / ${FeatureRegistry.toggles.size} 项。\n\n链接规则、外观、更新策略未改动。\n布尔开关需重启 TIM 后生效；可在功能中心或首页查看具体状态。")
                .setPositiveButton("知道了") { _, _ -> rerenderPreservingScroll() }
                .setOnCancelListener { rerenderPreservingScroll() }
                .show()
        } catch (_: Throwable) {
            rerenderPreservingScroll()
        }
    }

    // ==================== 更新日志 / 关于 ====================

    private fun buildAboutCard(): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(surface, dp(20))
        elevation = dpf(0.5f)
        setPadding(dp(16), dp(4), dp(16), dp(4))
        addView(settingsInfoRow("版本", "v${appVersionName()} · UI 2.0 Stage 5"))
        addView(View(this@MainActivity).apply { layoutParams = LinearLayout.LayoutParams(-1, dp(1)); setBackgroundColor(withAlpha(outline, 0.75f)) })
        addView(settingsLinkRow("更新日志", "查看 UI 2.0 各阶段更新说明") { showChangelogHistoryDialog() })
        addView(View(this@MainActivity).apply { layoutParams = LinearLayout.LayoutParams(-1, dp(1)); setBackgroundColor(withAlpha(outline, 0.75f)) })
        addView(settingsLinkRow("开源许可与致谢", "SukiSU-Nova 设计参考 · QAuxiliary · Material Icons") { showSettingsAboutDialog() })
        addView(View(this@MainActivity).apply { layoutParams = LinearLayout.LayoutParams(-1, dp(1)); setBackgroundColor(withAlpha(outline, 0.75f)) })
        addView(TextView(this@MainActivity).apply {
            text = "BT7274 · Better TIM · UI 2.0 · Kotlin + 原生 Android View（零 Compose/AndroidX）"
            textSize = 11.5f
            setTextColor(textSub)
            setLineSpacing(dpf(1.45f), 1f)
            setPadding(0, dp(10), 0, dp(10))
        })
    }

    private fun settingsInfoRow(label: String, value: String): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(12), 0, dp(12))
        addView(TextView(this@MainActivity).apply {
            text = label
            textSize = 14.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(textMain)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        addView(TextView(this@MainActivity).apply {
            text = value
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextColor(textSub)
        })
    }

    private fun settingsLinkRow(label: String, summary: String, onClick: () -> Unit): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(12), 0, dp(12))
        isClickable = true
        val col = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        col.addView(TextView(this@MainActivity).apply {
            text = label
            textSize = 14.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(textMain)
        })
        col.addView(TextView(this@MainActivity).apply {
            text = summary
            textSize = 12f
            setTextColor(textSub)
            setPadding(0, dp(2), 0, 0)
        })
        addView(col)
        addView(iconImage("ic_chevron_right", dp(18), textSub))
        setOnClickListener { onClick() }
    }

    private fun showChangelogHistoryDialog() {
        val sb = StringBuilder()
        Changelog.entries.take(6).forEachIndexed { idx, e ->
            if (idx > 0) sb.append("\n\n────────────\n\n")
            sb.append("v${e.versionName} · ${e.title}\n").append(e.body)
        }
        try {
            AlertDialog.Builder(this).setTitle("更新日志").setMessage(sb.toString()).setPositiveButton("知道了", null).show()
        } catch (_: Throwable) {
        }
    }

    private fun showSettingsAboutDialog() {
        val msg = "BT7274 · Better TIM · System Enhancement\n版本 v${appVersionName()}（UI 2.0 Stage 5）\n\n" +
            "界面：Miuix / Material 3 Expressive · Monet 动态取色 · Dark First\n" +
            "设计语言参考：SukiSU-Nova（Material 3 Expressive / Miuix 壳、动态取色、Hero/Tonal 卡片思路，未复制代码或资源）\n" +
            "功能移植：QAuxiliary\n图标：Google Material Icons（Apache-2.0）\n" +
            "许可：AGPL-3.0-or-later + QAuxiliary 通用许可协议，详见 NOTICE.md\n\n" +
            "更新源：github.com/${GitHubUpdater.REPO}\n" +
            "仅用于学习、研究与个人设备上的互操作实验，与腾讯、QAuxiliary、SukiSU-Nova 均无关联。"
        try {
            AlertDialog.Builder(this).setTitle("关于 BT7274").setMessage(msg).setPositiveButton("知道了", null).show()
        } catch (_: Throwable) {
        }
    }

    private fun buildSettingsFooter(): View = TextView(this).apply {
        text = "UI 2.0 · Stage 5 · 设置 / 主题 / 备份完整页\n功能开关在「功能」，链接规则在「规则」，运行遥测在「日志」"
        textSize = 11f
        setTextColor(textSub)
        setLineSpacing(dpf(1.6f), 1f)
        gravity = Gravity.CENTER
        setPadding(dp(8), dp(8), dp(8), dp(8))
    }

    // ==================== Stage 7：群接龙工具 ====================

    private fun showSolitaireTool() {
        solitaireOpen = true
        detailModuleId = null
        appBar.visibility = View.GONE
        navigationBar.visibility = View.GONE
        renderSolitairePage()
    }

    private fun closeSolitaireTool() {
        solitaireOpen = false
        solitairePreview = null
        appBar.visibility = View.VISIBLE
        navigationBar.visibility = View.VISIBLE
        renderDestination(selectedDestination)
    }

    private fun renderSolitairePage() {
        pageHost.removeAllViews()
        pageHost.addView(buildSolitairePage(), FrameLayout.LayoutParams(-1, -1))
    }

    /** 调起 TIM 内置的 TeamUp（QQ 群接龙）JumpAction：mqqapi://group/group_teamup?page_name=publish|list&group_code=… */
    private fun openNativeTeamUp(codeRaw: String, page: String) {
        val code = codeRaw.trim()
        if (!Regex("^\\d{5,15}$").matches(code)) {
            showSimpleDialog("群号无效", "请填写 TIM 群资料里的数字群号（5–15 位，不需要加群名或前缀）。\n\n群号会拼进 QQ/TIM 的原生跳转：mqqapi://group/group_teamup?page_name=$page&group_code=<群号>")
            return
        }
        val url = "mqqapi://group/group_teamup?page_name=$page&group_code=$code"
        try {
            val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).apply {
                setPackage("com.tencent.tim")
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        } catch (t: Throwable) {
            showSimpleDialog("无法调起原生群接龙", "跳转地址：$url\n${t.javaClass.simpleName}: ${t.message}\n\n请确认 TIM 已登录且未被冻结；若 TIM 内置 TeamUp 页面空白或闪退，说明该 TIM 版本裁剪了 TeamUp 资源，可使用文本接龙备用。")
        }
    }

    private fun solitaireText(): String {
        val title = (prefs.getString("solitaireTitle", "") ?: "").trim().ifEmpty { "群接龙" }
        val items = (prefs.getString("solitaireItems", "") ?: "").lines().map { it.trim() }.filter { it.isNotEmpty() }
        return buildString {
            append("#接龙\n").append(title).append("\n\n")
            items.forEachIndexed { i, item -> append(i + 1).append(". ").append(item).append("\n") }
            if (items.isEmpty()) append("（名单为空：请先填写参与成员 / 项目）\n")
            append("\n回复本条消息，按顺序接上你的名字～")
        }
    }

    private fun solitaireInput(hint: String, key: String, multiline: Boolean): EditText = EditText(this).apply {
        setText(prefs.getString(key, "") ?: "")
        this.hint = hint
        textSize = 14f
        setTextColor(textMain)
        setHintTextColor(withAlpha(textSub, 0.72f))
        isSingleLine = !multiline
        if (multiline) { minLines = 5; gravity = Gravity.TOP or Gravity.START }
        setPadding(dp(13), dp(11), dp(13), dp(11))
        background = rounded(surfaceLow, dp(14), outline)
        addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) {
                prefs.edit().putString(key, s?.toString() ?: "").apply()
                solitairePreview?.let { pv ->
                    pv.text = solitaireText()
                    pv.visibility = View.VISIBLE
                }
            }
        })
    }

    private fun buildSolitairePage(): ScrollView {
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(this@MainActivity.background) }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(14), 0, dp(14))
        }
        header.addView(backButton { closeSolitaireTool() })
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(dp(12), 0, 0, 0)
        }
        titleCol.addView(TextView(this@MainActivity).apply {
            text = "群接龙"
            textSize = 22f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            setTextColor(textMain)
        })
        titleCol.addView(TextView(this@MainActivity).apply {
            text = "文本接龙编排 · 复制或发送到 TIM 群"
            textSize = 12f
            setTextColor(textSub)
            setPadding(0, dp(4), 0, 0)
        })
        header.addView(titleCol)
        content.addView(header)

        val notice = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(surfaceLow, dp(20))
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        notice.addView(TextView(this@MainActivity).apply {
            text = "QQ 原生群接龙 = TeamUp"
            textSize = 15f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(textMain)
        })
        notice.addView(TextView(this@MainActivity).apply {
            text = "QQ 中「群接龙」内部名为 TeamUp（com.tencent.mobileqq.troop.teamup，Kernel 接口 applyTeamUp / getTeamUpList / postTeamUp 等）。TIM 4.1.0 保留了 TeamUp 页面、Kernel 接口以及 mqqapi://group/group_teamup 的 JumpAction 解析器，但没有暴露入口。下面可直接调起 TIM 原生 TeamUp 发布页 / 本群接龙列表；若原生页在你的 TIM 版本上无法显示，再用下方文本接龙备用。"
            textSize = 12.5f
            setTextColor(textSub)
            setLineSpacing(dpf(1.55f), 1f)
            setPadding(0, dp(5), 0, 0)
        })
        addBlock(content, notice, 0)

        content.addView(stageSectionLabel("原生群接龙（TeamUp）"))
        val nativeCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(surface, dp(20))
            elevation = dpf(0.5f)
            setPadding(dp(16), dp(14), dp(16), dp(16))
        }
        nativeCard.addView(TextView(this@MainActivity).apply {
            text = "TIM 群号"
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(textMain)
            setPadding(0, 0, 0, dp(6))
        })
        val groupInput = EditText(this@MainActivity).apply {
            setText(prefs.getString("solitaireGroupCode", "") ?: "")
            hint = "例如：123456789（TIM 群资料里的群号）"
            textSize = 15f
            typeface = Typeface.MONOSPACE
            isSingleLine = true
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setTextColor(textMain)
            setHintTextColor(withAlpha(textSub, 0.72f))
            setPadding(dp(13), dp(11), dp(13), dp(11))
            background = rounded(surfaceLow, dp(14), outline)
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: android.text.Editable?) {
                    prefs.edit().putString("solitaireGroupCode", s?.toString() ?: "").apply()
                }
            })
        }
        nativeCard.addView(groupInput)
        val nativeActions = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, 0)
        }
        nativeActions.addView(settingsActionButton("发起群接龙（原生）", primary, onPrimary) {
            openNativeTeamUp(groupInput.text.toString(), "publish")
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        nativeActions.addView(View(this@MainActivity).apply { layoutParams = LinearLayout.LayoutParams(dp(10), 1) })
        nativeActions.addView(settingsActionButton("本群接龙列表", surfaceLow, textMain, outline) {
            openNativeTeamUp(groupInput.text.toString(), "list")
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        nativeCard.addView(nativeActions)
        nativeCard.addView(TextView(this@MainActivity).apply {
            text = "调用 TIM 内置 JumpActivity：mqqapi://group/group_teamup?page_name=publish|list&group_code=<群号>（QQ 同款 TeamUp 实现）。请先确保 TIM 已登录、群号正确；若原生页面空白/闪退，说明该 TIM 版本的 TeamUp 资源被裁剪，请使用下方文本接龙。"
            textSize = 11.5f
            setTextColor(textSub)
            setLineSpacing(dpf(1.5f), 1f)
            setPadding(0, dp(10), 0, 0)
        })
        addBlock(content, nativeCard, 0)

        content.addView(stageSectionLabel("文本接龙（备用）"))
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(surface, dp(20))
            elevation = dpf(0.5f)
            setPadding(dp(16), dp(14), dp(16), dp(16))
        }
        card.addView(TextView(this@MainActivity).apply {
            text = "标题"
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(textMain)
            setPadding(0, 0, 0, dp(6))
        })
        val titleInput = solitaireInput("例如：周末聚餐报名接龙", "solitaireTitle", false)
        card.addView(titleInput)
        card.addView(TextView(this@MainActivity).apply {
            text = "成员 / 项目（每行一条，可写名字或报名项目）"
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(textMain)
            setPadding(0, dp(12), 0, dp(6))
        })
        val itemsInput = solitaireInput("张三\n李四\n王五", "solitaireItems", true)
        card.addView(itemsInput)
        card.addView(View(this@MainActivity).apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(1)).apply { topMargin = dp(14); bottomMargin = dp(12) }
            setBackgroundColor(withAlpha(outline, 0.75f))
        })
        card.addView(TextView(this@MainActivity).apply {
            text = "接龙预览"
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(textMain)
            setPadding(0, 0, 0, dp(6))
        })
        val preview = TextView(this@MainActivity).apply {
            text = solitaireText()
            textSize = 13.5f
            setTextColor(textMain)
            setLineSpacing(dpf(1.65f), 1f)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = rounded(surfaceLow, dp(16), outline)
            setTextIsSelectable(true)
        }
        solitairePreview = preview
        card.addView(preview)
        addBlock(content, card, 0)

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        actions.addView(settingsActionButton("复制接龙文本", primary, onPrimary) {
            try {
                val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("群接龙", solitaireText()))
                showSimpleDialog("已复制接龙文本", "已复制到剪贴板。可到 TIM 群聊输入框长按粘贴发送；参与者按编号继续追加即可。")
            } catch (t: Throwable) {
                showSimpleDialog("复制失败", t.message ?: t.javaClass.simpleName)
            }
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        actions.addView(View(this@MainActivity).apply { layoutParams = LinearLayout.LayoutParams(dp(10), 1) })
        actions.addView(settingsActionButton("发送到 TIM", surfaceLow, textMain, outline) {
            val text = solitaireText()
            val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(android.content.Intent.EXTRA_TEXT, text)
                putExtra(android.content.Intent.EXTRA_SUBJECT, "群接龙")
                setPackage("com.tencent.tim")
            }
            try {
                startActivity(send)
            } catch (_: Throwable) {
                try {
                    val plain = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(android.content.Intent.EXTRA_TEXT, text)
                        putExtra(android.content.Intent.EXTRA_SUBJECT, "群接龙")
                    }
                    startActivity(android.content.Intent.createChooser(plain, "发送群接龙到 TIM"))
                } catch (t: Throwable) {
                    showSimpleDialog("无法调起分享", t.message ?: t.javaClass.simpleName)
                }
            }
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        addBlock(content, actions, 14)
        addBlock(content, settingsActionButton("清空草稿", surface, warn, outline) {
            prefs.edit().putString("solitaireTitle", "").putString("solitaireItems", "").apply()
            renderSolitairePage()
        }, 10)
        addBlock(content, TextView(this@MainActivity).apply {
            text = "说明：这是普通文本接龙，不依赖 QQ 群接龙卡片或服务器接口；发送后由群成员按编号回复追加。复制/发送内容只包含标题、编号名单和固定结尾语，不会读取或上传任何群成员信息。"
            textSize = 11.5f
            setTextColor(textSub)
            setLineSpacing(dpf(1.5f), 1f)
            setPadding(dp(4), dp(12), dp(4), dp(4))
        }, 0)
        return pageScroll(content)
    }

    // ==================== Stage 4：通用格式化 / 规则中心 / 运行诊断 ====================

    private var pendingScrollY: Int? = null

    private fun rerenderPreservingScroll() {
        pendingScrollY = (pageHost.getChildAt(0) as? ScrollView)?.scrollY ?: 0
        renderDestination(selectedDestination)
    }

    private fun formatTime(ts: Long): String = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(ts))
    private fun formatDateTime(ts: Long): String = SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()).format(Date(ts))
    private fun heartbeatFresh(hb: DiagnosticsStore.Heartbeat?): Boolean =
        hb != null && System.currentTimeMillis() - hb.ts <= 150_000L

    private fun eventLabel(ev: DiagnosticsStore.Event): String = when {
        ev.kind == "config" -> "配置变更"
        ev.kind == "init" && ev.hookTag == "heartbeat" -> "心跳"
        ev.kind == "init" -> "初始化"
        ev.status == "INSTALLED" -> "成功"
        ev.status == "MISS" -> "MISS"
        ev.status == "ERROR" -> "异常"
        ev.status == "SKIPPED" -> "跳过"
        ev.status == "INFO" -> "信息"
        else -> ev.status.ifEmpty { ev.kind }
    }

    private fun eventColor(ev: DiagnosticsStore.Event): Int = when {
        ev.kind == "config" -> primary
        ev.kind == "init" && ev.hookTag == "heartbeat" -> primary
        ev.kind == "init" -> textSub
        ev.status == "INSTALLED" -> successColor
        ev.status == "MISS" -> warn
        ev.status == "ERROR" -> errorColor
        ev.status == "SKIPPED" -> textSub
        else -> textSub
    }

    private fun moduleTitle(moduleId: String): String =
        FeatureRegistry.module(moduleId)?.title ?: FeatureRegistry.standaloneEntry.takeIf { it.id == moduleId }?.title ?: moduleId

    private fun isPkgInstalled(pkg: String): Boolean {
        if (!RuleEngine.isValidPackage(pkg)) return false
        return runCatching { packageManager.getApplicationInfo(pkg, 0); true }.getOrDefault(false)
    }

    private fun commitPref(key: String, value: String) {
        val before = prefs.getString(key, "") ?: ""
        prefs.edit().putString(key, value).commit()
        makePrefsWorldReadable()
        if (before != value) {
            val label = when (key) {
                "linkPkgBili" -> "哔哩哔哩目标包名"
                "linkPkgXhs" -> "小红书目标包名"
                "linkOpenRules" -> "自定义域名规则"
                else -> key
            }
            fun short(s: String): String = if (s.isBlank()) "空" else s.replace("\n", " / ").take(80)
            DiagnosticsStore.recordConfigChange(this, key, short(before), short(value), label, "ui")
        }
    }

    // ==================== Stage 6：待重启快照 / 配置变更记录 ====================

    private fun pendingToggleDiffs(snapshot: DiagnosticsStore.Snapshot = DiagnosticsStore.snapshot(this)): List<Triple<String, Boolean, Boolean>> {
        val applied = snapshot.applied ?: return emptyList()
        val out = ArrayList<Triple<String, Boolean, Boolean>>()
        for (t in FeatureRegistry.toggles) {
            val loaded = applied.toggles[t.key] ?: continue
            val current = prefs.getBoolean(t.key, t.defaultOn)
            if (current != loaded) out.add(Triple(t.key, loaded, current))
        }
        return out
    }

    private fun setTogglePreference(key: String, value: Boolean, source: String = "ui") {
        val spec = FeatureRegistry.toggle(key) ?: return
        val before = prefs.getBoolean(key, spec.defaultOn)
        if (before == value) return
        prefs.edit().putBoolean(key, value).commit()
        makePrefsWorldReadable()
        DiagnosticsStore.recordConfigChange(
            this, key, if (before) "开" else "关", if (value) "开" else "关", spec.title, source
        )
    }

    private fun buildPendingBanner(diffs: List<Triple<String, Boolean, Boolean>>): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(warnContainer, dp(20))
        setPadding(dp(16), dp(14), dp(16), dp(14))
        isClickable = true
        val head = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(iconImage("ic_schedule", dp(20), warn))
        head.addView(TextView(this@MainActivity).apply {
            text = "配置已修改，需要重启 TIM"
            textSize = 14.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(onWarnContainer)
            setPadding(dp(8), 0, 0, 0)
        })
        addView(head)
        addView(TextView(this@MainActivity).apply {
            text = "有 ${diffs.size} 项配置发生变化。强制停止并重新启动 TIM 后生效。\n" +
                diffs.take(3).joinToString("；") { (k, before, after) ->
                    "${FeatureRegistry.toggle(k)?.title ?: k}：${if (before) "开" else "关"} → ${if (after) "开" else "关"}"
                } + if (diffs.size > 3) "；…" else ""
            textSize = 12.5f
            setTextColor(onWarnContainer)
            setLineSpacing(dpf(1.5f), 1f)
            setPadding(0, dp(6), 0, 0)
        })
        addView(TextView(this@MainActivity).apply {
            text = "查看变更记录 →"
            textSize = 12.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(primary)
            setPadding(0, dp(8), 0, 0)
        })
        setOnClickListener {
            logFilter = "config"
            renderDestination(3)
        }
    }

    // ==================== 规则中心 ====================

    private fun buildRulesPage(): ScrollView {
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(this@MainActivity.background) }
        content.addView(pageTitle("规则中心", "链接路由规则 · 保存后立即生效，无需重启 TIM"))
        val bili = prefs.getString("linkPkgBili", "") ?: ""
        val xhs = prefs.getString("linkPkgXhs", "") ?: ""
        val raw = prefs.getString("linkOpenRules", "") ?: ""
        val parsed = RuleEngine.parseExtraRules(raw)

        addBlock(content, buildRulesDefaultCard(), 0)
        content.addView(stageSectionLabel("应用规则", "${listOf(bili, xhs).count { it.isNotBlank() }} 个已填写"))
        addBlock(content, buildAppRulesCard(bili, xhs), 0)
        content.addView(stageSectionLabel("自定义域名规则", "+ 添加", { showCustomRuleDialog(null, raw) }))
        addBlock(content, buildCustomRulesCard(parsed, raw), 0)
        if (parsed.errors.isNotEmpty()) addBlock(content, buildRuleErrorsCard(parsed.errors), 10)
        content.addView(stageSectionLabel("规则测试"))
        addBlock(content, buildRuleTestCard(bili, xhs, raw), 0)
        addBlock(content, buildRulesHelpCard(), 12)
        return pageScroll(content)
    }

    private fun buildRulesDefaultCard(): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(surface, dp(20))
        elevation = dpf(0.5f)
        setPadding(dp(16), dp(15), dp(16), dp(15))
        val head = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(TextView(this@MainActivity).apply {
            text = "默认处理方式"
            textSize = 15f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(textMain)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        head.addView(pillTag("系统浏览器", secondaryContainer, onSecondaryContainer))
        addView(head)
        addView(TextView(this@MainActivity).apply {
            text = "没有命中任何应用规则时，交给系统默认浏览器 / TIM 原生链接处理逻辑；不会改写未匹配的链接。"
            textSize = 12.5f
            setTextColor(textSub)
            setLineSpacing(dpf(1.5f), 1f)
            setPadding(0, dp(6), 0, 0)
        })
    }

    private fun buildAppRulesCard(bili: String, xhs: String): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(surface, dp(20))
        elevation = dpf(0.5f)
        setPadding(dp(16), dp(2), dp(16), dp(2))
        addView(buildAppRuleRow("哔哩哔哩", RuleEngine.BILI_DOMAINS, bili, "linkPkgBili"))
        addView(View(this@MainActivity).apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(1))
            setBackgroundColor(withAlpha(outline, 0.75f))
        })
        addView(buildAppRuleRow("小红书（国际版）", RuleEngine.XHS_DOMAINS, xhs, "linkPkgXhs"))
    }

    private fun buildAppRuleRow(title: String, domains: List<String>, pkg: String, prefKey: String): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, dp(14), 0, dp(14))
        isClickable = true
        val trimmed = pkg.trim()
        val valid = trimmed.isNotEmpty() && RuleEngine.isValidPackage(trimmed)
        val installed = valid && isPkgInstalled(trimmed)
        val top = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(TextView(this@MainActivity).apply {
            text = title
            textSize = 15.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(textMain)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        val pillText: String
        val pillBg: Int
        val pillFg: Int
        when {
            trimmed.isEmpty() -> { pillText = "未配置"; pillBg = surfaceLow; pillFg = textSub }
            !valid -> { pillText = "包名非法"; pillBg = errorContainer; pillFg = onErrorContainer }
            !installed -> { pillText = "未安装"; pillBg = warnContainer; pillFg = onWarnContainer }
            else -> { pillText = "已配置"; pillBg = successContainer; pillFg = onSuccessContainer }
        }
        top.addView(pillTag(pillText, pillBg, pillFg))
        top.addView(iconImage("ic_chevron_right", dp(18), textSub).apply {
            layoutParams = LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginStart = dp(4) }
        })
        addView(top)
        addView(TextView(this@MainActivity).apply {
            text = "匹配域名 · " + domains.joinToString(" · ")
            textSize = 11.5f
            setTextColor(textSub)
            setLineSpacing(dpf(1.35f), 1f)
            setPadding(0, dp(5), 0, 0)
        })
        addView(TextView(this@MainActivity).apply {
            text = if (trimmed.isEmpty()) "目标包名：未填写" else "目标包名：$trimmed"
            textSize = 12.5f
            typeface = if (trimmed.isEmpty()) Typeface.DEFAULT else Typeface.MONOSPACE
            setTextColor(when { trimmed.isEmpty() -> textSub; !valid -> errorColor; else -> textMain })
            setPadding(0, dp(4), 0, 0)
        })
        val hint = when {
            trimmed.isEmpty() -> "点击填写第三方 APP 包名；留空时此类链接走默认处理"
            !valid -> "包名格式不合法：需类似 com.example.app"
            !installed -> "当前设备未安装该包名，点击此类链接会回退默认处理"
            else -> "已安装 ✓ 命中后优先深链打开对应页面，否则打开该 APP 主界面"
        }
        addView(TextView(this@MainActivity).apply {
            text = hint
            textSize = 11.5f
            setTextColor(when { !trimmed.isEmpty() && (!valid || !installed) -> warn; else -> textSub })
            setLineSpacing(dpf(1.4f), 1f)
            setPadding(0, dp(4), 0, 0)
        })
        setOnClickListener { showAppRuleDialog(prefKey, title, domains, trimmed) }
    }

    private fun showAppRuleDialog(prefKey: String, title: String, domains: List<String>, current: String) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(6), dp(22), 0)
        }
        box.addView(TextView(this).apply {
            text = "匹配域名：" + domains.joinToString(" · ")
            textSize = 12f
            setTextColor(textSub)
            setLineSpacing(dpf(1.35f), 1f)
        })
        box.addView(TextView(this).apply {
            text = "目标 APP 包名"
            textSize = 12.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(textMain)
            setPadding(0, dp(12), 0, dp(6))
        })
        val input = EditText(this).apply {
            setText(current)
            hint = "如 tv.danmaku.bili 或 com.example.app"
            textSize = 14f
            typeface = Typeface.MONOSPACE
            isSingleLine = true
            setTextColor(textMain)
            setHintTextColor(withAlpha(textSub, 0.72f))
            background = rounded(surfaceLow, dp(14), outline)
            setPadding(dp(13), dp(11), dp(13), dp(11))
        }
        box.addView(input)
        val err = TextView(this).apply {
            textSize = 12f
            setTextColor(errorColor)
            setLineSpacing(dpf(1.4f), 1f)
            setPadding(0, dp(7), 0, 0)
            visibility = View.GONE
        }
        box.addView(err)
        box.addView(TextView(this).apply {
            text = "留空保存 = 清除此规则；保存后立即生效，无需重启 TIM。"
            textSize = 11.5f
            setTextColor(textSub)
            setPadding(0, dp(8), 0, 0)
        })
        val builder = AlertDialog.Builder(this).setTitle("编辑 · $title").setView(box)
            .setPositiveButton("保存", null).setNegativeButton("取消", null)
        if (current.isNotBlank()) {
            builder.setNeutralButton("清除规则") { _, _ ->
                commitPref(prefKey, "")
                renderDestination(2)
            }
        }
        val dlg = builder.create()
        dlg.setOnShowListener {
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val text = input.text.toString().trim()
                if (text.isNotEmpty()) {
                    val e = RuleEngine.validatePackage(text)
                    if (e != null) {
                        err.text = e; err.visibility = View.VISIBLE
                        return@setOnClickListener
                    }
                }
                commitPref(prefKey, text)
                dlg.dismiss()
                renderDestination(2)
            }
        }
        dlg.show()
    }

    private fun buildCustomRulesCard(parsed: RuleEngine.ExtraRules, raw: String): View {
        val items = ArrayList<UiCustomRule>()
        parsed.rules.forEach { items.add(UiCustomRule(true, it.lineIndex, it.domain, it.packageName, it.rawLine)) }
        raw.split("\n").forEachIndexed { idx, line ->
            val t = line.trim()
            if (t.startsWith("#")) {
                val body = t.trimStart('#').trim()
                if (body.isNotEmpty()) {
                    val sub = RuleEngine.parseExtraRules(body)
                    val r = sub.rules.firstOrNull()
                    if (r != null && sub.errors.isEmpty()) items.add(UiCustomRule(false, idx, r.domain, r.packageName, line))
                }
            }
        }
        items.sortBy { it.lineIndex }
        if (items.isEmpty()) {
            return LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = rounded(surface, dp(20))
                elevation = dpf(0.5f)
                setPadding(dp(16), dp(15), dp(16), dp(15))
                addView(TextView(this@MainActivity).apply {
                    text = "暂无自定义规则"
                    textSize = 14.5f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(textMain)
                })
                addView(TextView(this@MainActivity).apply {
                    text = "支持 domain=package，每行一条；自定义规则按行序优先于内置哔哩哔哩 / 小红书规则，可用于其它 APP 或覆盖内置域名。"
                    textSize = 12f
                    setTextColor(textSub)
                    setLineSpacing(dpf(1.5f), 1f)
                    setPadding(0, dp(4), 0, dp(2))
                })
                addView(stageTextButton("+ 添加规则") { showCustomRuleDialog(null, raw) })
            }
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(surface, dp(20))
            elevation = dpf(0.5f)
            setPadding(dp(16), dp(2), dp(16), dp(2))
            items.forEachIndexed { index, rule ->
                val installed = isPkgInstalled(rule.packageName)
                addView(LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, dp(12), 0, dp(12))
                    minimumHeight = dp(UiTokens.Size.touchTarget)
                    isClickable = true
                    val head = LinearLayout(this@MainActivity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                    }
                    head.addView(TextView(this@MainActivity).apply {
                        text = rule.domain
                        textSize = 14f
                        typeface = Typeface.MONOSPACE
                        setTextColor(if (rule.active) textMain else textSub)
                        maxLines = 1
                        ellipsize = android.text.TextUtils.TruncateAt.END
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    })
                    head.addView(TextView(this@MainActivity).apply {
                        text = if (rule.active) "已启用" else "已停用"
                        textSize = 10.5f
                        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                        setTextColor(if (rule.active) onSuccessContainer else textSub)
                        setPadding(dp(7), dp(2), dp(7), dp(2))
                        background = rounded(if (rule.active) successContainer else surfaceLow, dp(999))
                    })
                    head.addView(iconImage("ic_chevron_right", dp(18), textSub).apply {
                        layoutParams = LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginStart = dp(4) }
                    })
                    addView(head)
                    addView(TextView(this@MainActivity).apply {
                        text = "→ ${rule.packageName}  ·  第 ${rule.lineIndex + 1} 行  ·  优先级 ${index + 1}（越小越先匹配）" +
                            if (rule.active) "" else "  ·  已停用，不参与匹配"
                        textSize = 12f
                        typeface = Typeface.MONOSPACE
                        setTextColor(if (!rule.active) textSub else if (installed) textSub else warn)
                        setPadding(0, dp(4), 0, 0)
                    })
                    val foot = LinearLayout(this@MainActivity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, dp(2), 0, 0)
                    }
                    foot.addView(TextView(this@MainActivity).apply {
                        text = when {
                            !rule.active -> "停用中 · 不参与 URL 匹配"
                            installed -> "目标 APP 已安装 · 点击行可编辑"
                            else -> "目标 APP 未安装 · 命中时回退浏览器"
                        }
                        textSize = 11f
                        setTextColor(if (rule.active && !installed) warn else textSub)
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    })
                    foot.addView(TextView(this@MainActivity).apply {
                        text = if (rule.active) "停用规则" else "启用规则"
                        textSize = 11.5f
                        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                        setTextColor(primary)
                        isClickable = true
                        setPadding(dp(10), dp(6), dp(4), dp(6))
                        setOnClickListener {
                            val lines = raw.split("\n").toMutableList()
                            if (rule.lineIndex in lines.indices) {
                                lines[rule.lineIndex] = if (rule.active) "# " + lines[rule.lineIndex].trim() else lines[rule.lineIndex].trim().trimStart('#').trim()
                                commitPref("linkOpenRules", lines.joinToString("\n"))
                                renderDestination(2)
                            }
                        }
                    })
                    addView(foot)
                    setOnClickListener {
                        val existing = RuleEngine.ParsedRule(rule.lineIndex, rule.domain, rule.packageName, rule.rawLine)
                        showCustomRuleDialog(existing, raw)
                    }
                })
                if (index != items.lastIndex) addView(View(this@MainActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(-1, dp(1))
                    setBackgroundColor(withAlpha(outline, 0.75f))
                })
            }
        }
    }

    private fun showCustomRuleDialog(existing: RuleEngine.ParsedRule?, raw: String) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(6), dp(22), 0)
        }
        fun label(text: String, top: Int = 0) = TextView(this).apply {
            this.text = text
            textSize = 12.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(textMain)
            setPadding(0, dp(top), 0, dp(6))
        }
        box.addView(label("域名（不含协议 / 路径 / 端口）"))
        val domainInput = EditText(this).apply {
            setText(existing?.domain ?: "")
            hint = "example.com"
            textSize = 14f
            typeface = Typeface.MONOSPACE
            isSingleLine = true
            setTextColor(textMain)
            setHintTextColor(withAlpha(textSub, 0.72f))
            background = rounded(surfaceLow, dp(14), outline)
            setPadding(dp(13), dp(11), dp(13), dp(11))
        }
        box.addView(domainInput)
        box.addView(label("目标 APP 包名", 12))
        val pkgInput = EditText(this).apply {
            setText(existing?.packageName ?: "")
            hint = "com.example.app"
            textSize = 14f
            typeface = Typeface.MONOSPACE
            isSingleLine = true
            setTextColor(textMain)
            setHintTextColor(withAlpha(textSub, 0.72f))
            background = rounded(surfaceLow, dp(14), outline)
            setPadding(dp(13), dp(11), dp(13), dp(11))
        }
        box.addView(pkgInput)
        val err = TextView(this).apply {
            textSize = 12f
            setTextColor(errorColor)
            setLineSpacing(dpf(1.4f), 1f)
            setPadding(0, dp(7), 0, 0)
            visibility = View.GONE
        }
        box.addView(err)
        box.addView(TextView(this).apply {
            text = "保存后立即生效。命中时按行序取第一条匹配规则（host 相同或为其子域名），并优先于内置应用规则。已停用的规则保存后仍保持停用，可在列表点「启用规则」恢复。"
            textSize = 11.5f
            setTextColor(textSub)
            setLineSpacing(dpf(1.4f), 1f)
            setPadding(0, dp(8), 0, 0)
        })
        var dlg: AlertDialog? = null
        val builder = AlertDialog.Builder(this)
            .setTitle(if (existing == null) "添加自定义规则" else "编辑自定义规则")
            .setView(box).setPositiveButton("保存", null).setNegativeButton("取消", null)
        if (existing != null) {
            builder.setNeutralButton("删除") { _, _ ->
                try {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("删除自定义规则？")
                        .setMessage("将删除规则：\n${existing.domain} → ${existing.packageName}\n位于第 ${existing.lineIndex + 1} 行（含停用状态）。\n\n操作立即写入并生效，不可撤销。")
                        .setPositiveButton("删除规则") { _, _ ->
                            commitPref("linkOpenRules", RuleEngine.removeRule(raw, existing.lineIndex))
                            dlg?.dismiss()
                            renderDestination(2)
                        }
                        .setNegativeButton("取消", null)
                        .show()
                } catch (_: Throwable) {
                    dlg?.dismiss()
                }
            }
        }
        dlg = builder.create()
        dlg?.setOnShowListener {
            val d = dlg ?: return@setOnShowListener
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val domain = domainInput.text.toString()
                val pkg = pkgInput.text.toString()
                val result = if (existing == null) RuleEngine.addRule(raw, domain, pkg)
                else RuleEngine.updateRule(raw, existing.lineIndex, domain, pkg)
                if (result.second != null) {
                    err.text = result.second; err.visibility = View.VISIBLE
                    return@setOnClickListener
                }
                var newRaw = result.first
                // 编辑已停用的规则（# 前缀）时保持停用状态，避免一次编辑意外重新启用
                if (existing != null && existing.rawLine.trim().startsWith("#")) {
                    val lines = newRaw.split("\n").toMutableList()
                    if (existing.lineIndex in lines.indices) lines[existing.lineIndex] = "# " + lines[existing.lineIndex].trim()
                    newRaw = lines.joinToString("\n")
                }
                commitPref("linkOpenRules", newRaw)
                d?.dismiss()
                renderDestination(2)
            }
        }
        dlg?.show()
    }

    private fun buildRuleErrorsCard(errors: List<RuleEngine.RuleError>): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(warnContainer, dp(20))
        setPadding(dp(16), dp(15), dp(16), dp(15))
        val head = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(iconImage("ic_warning", dp(19), warn))
        head.addView(TextView(this@MainActivity).apply {
            text = "发现 ${errors.size} 行无法解析的自定义规则（不会生效）"
            textSize = 13.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(onWarnContainer)
            setPadding(dp(8), 0, 0, 0)
        })
        addView(head)
        errors.take(12).forEach { e ->
            addView(TextView(this@MainActivity).apply {
                text = "第 ${e.lineIndex + 1} 行：${e.rawLine}\n${e.reason}"
                textSize = 12f
                setTextColor(onWarnContainer)
                setLineSpacing(dpf(1.45f), 1f)
                setPadding(0, dp(8), 0, 0)
            })
        }
        if (errors.size > 12) addView(TextView(this@MainActivity).apply {
            text = "… 另有 ${errors.size - 12} 行，建议编辑或删除后重新保存"
            textSize = 12f
            setTextColor(onWarnContainer)
            setPadding(0, dp(6), 0, 0)
        })
    }

    private fun buildRuleTestCard(bili: String, xhs: String, raw: String): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(surface, dp(20))
        elevation = dpf(0.5f)
        setPadding(dp(16), dp(15), dp(16), dp(15))
        addView(TextView(this@MainActivity).apply {
            text = "输入任意 http(s) 链接，查看会命中哪条规则、目标包名、安装状态与最终动作。测试与 TIM 内实际跳转共用 RuleEngine。"
            textSize = 12.5f
            setTextColor(textSub)
            setLineSpacing(dpf(1.5f), 1f)
        })
        val row = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, 0)
        }
        val input = EditText(this@MainActivity).apply {
            hint = "https://b23.tv/…"
            textSize = 13.5f
            typeface = Typeface.MONOSPACE
            isSingleLine = true
            setTextColor(textMain)
            setHintTextColor(withAlpha(textSub, 0.72f))
            background = rounded(surfaceLow, dp(14), outline)
            setPadding(dp(13), dp(11), dp(13), dp(11))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setText(ruleTestUrl)
            if (ruleTestUrl.isNotEmpty()) setSelection(ruleTestUrl.length)
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: android.text.Editable?) {
                    ruleTestUrl = s?.toString().orEmpty()
                }
            })
        }
        row.addView(input)
        row.addView(TextView(this@MainActivity).apply {
            text = "测试"
            textSize = 14f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(onPrimary)
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(11), dp(18), dp(11))
            background = rounded(primary, dp(999))
            isClickable = true
            setOnClickListener {
                ruleTestMatch = RuleEngine.match(ruleTestUrl, bili, xhs, raw)
                ruleTestDone = true
                rerenderPreservingScroll()
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(8)
            }
        })
        addView(row)
        // 快速示例：方便验证三条路径，也避免必须手动输入长 URL
        val samples = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, 0)
        }
        addView(samples)
        listOf("b23.tv 示例" to "https://b23.tv/RVdXTiv", "小红书示例" to "https://xhslink.com/a/demo", "自定义示例" to "https://example.com/demo").forEachIndexed { idx, pair ->
            samples.addView(TextView(this@MainActivity).apply {
                text = pair.first
                textSize = 11.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(primary)
                setPadding(dp(10), dp(6), dp(10), dp(6))
                background = rounded(surfaceLow, dp(999), outline)
                isClickable = true
                setOnClickListener {
                    ruleTestUrl = pair.second
                    ruleTestMatch = RuleEngine.match(ruleTestUrl, bili, xhs, raw)
                    ruleTestDone = true
                    rerenderPreservingScroll()
                }
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                if (idx > 0) marginStart = dp(6)
            })
        }
        if (ruleTestDone) {
            addView(View(this@MainActivity).apply {
                layoutParams = LinearLayout.LayoutParams(-1, dp(1)).apply { topMargin = dp(13) }
                setBackgroundColor(withAlpha(outline, 0.75f))
            })
            val url = ruleTestUrl.trim()
            val httpOk = url.startsWith("http://", true) || url.startsWith("https://", true)
            if (!httpOk) {
                addView(TextView(this@MainActivity).apply {
                    text = "请输入以 http:// 或 https:// 开头的完整链接"
                    textSize = 13.5f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(warn)
                    setPadding(0, dp(11), 0, 0)
                })
            } else if (ruleTestMatch == null) {
                addView(TextView(this@MainActivity).apply {
                    text = "未命中任何应用规则"
                    textSize = 13.5f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(textMain)
                    setPadding(0, dp(11), 0, 0)
                })
                addView(TextView(this@MainActivity).apply {
                    text = "最终动作：默认处理 → 系统浏览器"
                    textSize = 12.5f
                    setTextColor(textSub)
                    setPadding(0, dp(4), 0, 0)
                })
            } else {
                val m = ruleTestMatch!!
                val installed = isPkgInstalled(m.packageName)
                val action = describeRuleAction(url, m.packageName)
                addView(TextView(this@MainActivity).apply {
                    text = "命中：${m.sourceLabel}"
                    textSize = 13.5f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(primary)
                    setPadding(0, dp(11), 0, 0)
                })
                val lines = listOf(
                    "匹配域名：${m.domain}（URL host：${m.host}）",
                    "目标包名：${m.packageName}（${if (installed) "已安装 ✓" else "未安装 ✗"}）",
                    "最终动作：$action"
                )
                lines.forEachIndexed { idx, line ->
                    addView(TextView(this@MainActivity).apply {
                        text = line
                        textSize = 12.5f
                        setTextColor(if (idx == 2 && !installed) warn else textMain)
                        setLineSpacing(dpf(1.45f), 1f)
                        setPadding(0, dp(4), 0, 0)
                    })
                }
            }
        }
    }

    /** 与 LinkRouter.resolveTarget 的决策顺序一致：已安装 → 深链 / 主界面；否则回退浏览器。 */
    private fun describeRuleAction(url: String, pkg: String): String {
        if (!isPkgInstalled(pkg)) return "目标 APP 未安装 → 回退默认处理（系统浏览器）"
        val uri = android.net.Uri.parse(url)
        val probe = android.content.Intent(android.content.Intent.ACTION_VIEW, uri).setPackage(pkg)
        val resolved = runCatching { packageManager.resolveActivity(probe, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY) }.getOrNull()
        if (resolved != null) return "深链打开 APP 页面"
        val launch = runCatching { packageManager.getLaunchIntentForPackage(pkg) }.getOrNull()
        if (launch != null) return "打开 APP 主界面（APP 未注册该 http 链接）"
        return "APP 无法处理 → 回退默认处理（系统浏览器）"
    }

    private fun buildRulesHelpCard(): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(surfaceLow, dp(18))
        setPadding(dp(16), dp(13), dp(16), dp(13))
        addView(TextView(this@MainActivity).apply {
            text = "匹配顺序：自定义规则（按行序，第一条命中）→ 内置哔哩哔哩 → 内置小红书 → 默认系统浏览器。host 等于域名或为其子域名即命中；包名未安装 / 格式非法时回退默认处理。"
            textSize = 11.5f
            setTextColor(textSub)
            setLineSpacing(dpf(1.5f), 1f)
        })
        addView(TextView(this@MainActivity).apply {
            text = "原 linkOpenRules 多行格式保持不变；规则中心编辑后立即写入并生效。"
            textSize = 11.5f
            setTextColor(textSub)
            setLineSpacing(dpf(1.5f), 1f)
            setPadding(0, dp(5), 0, 0)
        })
    }

    // ==================== 运行诊断 ====================

    private fun buildDiagnosticsPage(): ScrollView {
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(this@MainActivity.background) }
        content.addView(pageTitle("运行诊断", "Hook 运行遥测、进程心跳与事件日志"))
        val snapshot = DiagnosticsStore.snapshot(this)
        addBlock(content, buildDiagSummaryCard(snapshot), 0)
        val checks = diagnosisChecks
        if (checks != null) {
            content.addView(stageSectionLabel("最近一次诊断"))
            addBlock(content, buildDiagnosisResultCard(checks), 0)
        }
        content.addView(stageSectionLabel("Hook 健康度"))
        addBlock(content, buildHookHealthCard(snapshot), 0)
        content.addView(stageSectionLabel("事件日志"))
        val eventActions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), 0, dp(2), dp(2))
        }
        eventActions.addView(stageTextButton("复制诊断报告") { copyDiagnosticReport() })
        eventActions.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        eventActions.addView(stageTextButton("清空日志", errorColor) { confirmClearDiagnosticEvents() })
        content.addView(eventActions)
        addBlock(content, buildDiagSearch(), 4)
        addBlock(content, buildLogFilterChips(), 0)
        val listHost = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        diagEventContainer = listHost
        addBlock(content, listHost, 8)
        refreshDiagEventList(snapshot)
        return pageScroll(content)
    }

    private fun buildDiagSearch(): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = rounded(surface, dp(16), outline)
        setPadding(dp(12), 0, dp(6), 0)
        layoutParams = LinearLayout.LayoutParams(-1, dp(UiTokens.Size.touchTarget)).apply { bottomMargin = dp(8) }
        addView(iconImage("ic_search", dp(19), textSub))
        val edit = EditText(this@MainActivity).apply {
            hint = "搜索事件：模块、进程、等级或内容…"
            textSize = 14f
            isSingleLine = true
            setTextColor(textMain)
            setHintTextColor(textSub)
            background = null
            setPadding(dp(8), 0, dp(4), 0)
            layoutParams = LinearLayout.LayoutParams(0, -1, 1f)
            setText(diagSearch)
            if (diagSearch.isNotEmpty()) setSelection(diagSearch.length)
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: android.text.Editable?) {
                    diagSearch = s?.toString().orEmpty()
                    refreshDiagEventList()
                }
            })
        }
        addView(edit)
    }

    private fun refreshDiagEventList(snapshot: DiagnosticsStore.Snapshot? = null) {
        val host = diagEventContainer ?: return
        host.removeAllViews()
        host.addView(buildEventList(snapshot ?: DiagnosticsStore.snapshot(this)))
    }

    private fun confirmClearDiagnosticEvents() {
        val count = DiagnosticsStore.snapshot(this).events.size
        try {
            AlertDialog.Builder(this)
                .setTitle("清空事件日志？")
                .setMessage("将清空 $count 条遥测事件（心跳、初始化、Hook 上报与日志中的配置变更副本）。\n\n独立保存的配置变更历史（changes_json）与 TIM 已加载配置快照（appliedSnapshot）会保留；操作不可撤销。")
                .setPositiveButton("清空日志") { _, _ ->
                    try { DiagnosticsStore.clearEvents(this) } catch (_: Throwable) {}
                    diagnosisChecks = null
                    rerenderPreservingScroll()
                }
                .setNegativeButton("取消", null)
                .show()
        } catch (_: Throwable) {}
    }

    private fun copyDiagnosticReport() {
        val snapshot = DiagnosticsStore.snapshot(this)
        val tim = readTimInfo()
        val sb = StringBuilder()
        sb.append("BT7274 诊断报告\n")
        sb.append("模块版本：${appVersionName()}（${Telemetry.MODULE_VERSION}）\n")
        sb.append("目标 TIM：${if (tim.installed) "${tim.versionName} (${tim.versionCode})" else "未安装"}\n")
        val hb = snapshot.heartbeat
        sb.append("TIM 心跳：").append(
            if (hb == null) "未收到"
            else "${if (heartbeatFresh(hb)) "正常（150 秒内）" else "已超时"} · ${hb.proc} · 模块 ${hb.moduleVersion} · ${formatDateTime(hb.ts)}"
        ).append("\n")
        val applied = snapshot.applied
        sb.append("已加载配置快照：").append(
            if (applied == null) "未收到"
            else "${formatDateTime(applied.ts)} · ${applied.proc.ifBlank { "未知进程" }} · 模块 ${applied.moduleVersion} · ${applied.toggles.size} 项（${applied.toggles.values.count { it }} 项开）"
        ).append("\n")
        val pending = pendingToggleDiffs(snapshot)
        sb.append("待重启生效：${pending.size} 项").append(if (pending.isEmpty()) "" else "（${pending.take(6).joinToString("、") { FeatureRegistry.toggle(it.first)?.title ?: it.first }}${if (pending.size > 6) "…" else ""}）").append("\n")
        val hook = snapshot.events.filter { it.kind == "hook" }
        sb.append("事件统计：共 ${snapshot.events.size} 条（上限 ${DiagnosticsStore.MAX_EVENTS}）· 独立配置变更历史 ${snapshot.changes.size} 条\n")
        sb.append("  Hook：INSTALLED ${hook.count { it.status == "INSTALLED" }} · MISS ${hook.count { it.status == "MISS" }} · ERROR ${hook.count { it.status == "ERROR" }} · SKIPPED ${hook.count { it.status == "SKIPPED" }}\n")
        sb.append("  初始化 ${snapshot.events.count { it.kind == "init" }} 条\n")
        sb.append("  （不含群号、账号、私聊内容或原始事件消息，仅聚合统计）\n")
        val checks = diagnosisChecks
        if (checks == null) sb.append("一键诊断：尚未执行\n")
        else {
            sb.append("一键诊断：通过 ${checks.count { it.status == "PASS" }} · 警告 ${checks.count { it.status == "WARN" }} · 失败 ${checks.count { it.status == "FAIL" }} · 待检查 ${checks.count { it.status == "INCONCLUSIVE" }}\n")
            checks.forEach { sb.append("【${it.status}】${it.title}：${it.detail}\n") }
        }
        try {
            val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("BT7274 诊断报告", sb.toString()))
            android.widget.Toast.makeText(this, "诊断报告已复制", android.widget.Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            showSimpleDialog("复制失败", t.message ?: t.javaClass.simpleName)
        }
    }

    private fun telemetryBadge(text: String, bg: Int, fg: Int): TextView = TextView(this).apply {
        this.text = text
        textSize = 11.5f
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        setTextColor(fg)
        setPadding(dp(10), dp(5), dp(10), dp(5))
        background = rounded(bg, dp(999))
    }

    private fun buildDiagSummaryCard(snapshot: DiagnosticsStore.Snapshot): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(surface, dp(20))
        elevation = dpf(0.6f)
        setPadding(dp(16), dp(15), dp(16), dp(15))
        val hb = snapshot.heartbeat
        val hookEvents = snapshot.events.filter { it.kind == "hook" }
        val installed = hookEvents.filter { it.status == "INSTALLED" }.map { it.moduleId }.distinct()
        val bad = hookEvents.filter { it.status == "MISS" || it.status == "ERROR" }.map { it.moduleId }.distinct()
        val head = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(TextView(this@MainActivity).apply {
            text = "TIM 进程心跳"
            textSize = 15f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(textMain)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        val fresh = heartbeatFresh(hb)
        if (hb == null) head.addView(telemetryBadge("待检查 · 未收到", warnContainer, onWarnContainer))
        else if (!fresh) head.addView(telemetryBadge("心跳超时", warnContainer, onWarnContainer))
        else head.addView(telemetryBadge("已收到心跳", successContainer, onSuccessContainer))
        addView(head)
        if (hb == null) {
            addView(TextView(this@MainActivity).apply {
                text = "尚未收到 TIM 进程的遥测上报。请在 LSPosed 中确认已勾选 com.tencent.tim，强制停止 TIM 后重新启动；TIM 启动后这里会出现心跳与 Hook 初始化报告。"
                textSize = 12.5f
                setTextColor(textSub)
                setLineSpacing(dpf(1.5f), 1f)
                setPadding(0, dp(8), 0, 0)
            })
        } else {
            addView(TextView(this@MainActivity).apply {
                text = "最近心跳：${formatDateTime(hb.ts)} · ${hb.proc} · PID ${hb.pid}\n模块 ${hb.moduleVersion} · TIM ${hb.timVersionName} (${hb.timVersionCode})" +
                    if (fresh) " · 每 60 秒上报" else " · 已超过 150 秒未更新"
                textSize = 12f
                typeface = Typeface.MONOSPACE
                setTextColor(if (fresh) textSub else warn)
                setLineSpacing(dpf(1.45f), 1f)
                setPadding(0, dp(8), 0, 0)
            })
        }
        addView(TextView(this@MainActivity).apply {
            text = "Hook 上报：INSTALLED ${installed.size} 个模块 · MISS/ERROR ${bad.size} 个模块 · 事件 ${snapshot.events.size} 条"
            textSize = 12.5f
            setTextColor(if (bad.isNotEmpty()) errorColor else textMain)
            setLineSpacing(dpf(1.45f), 1f)
            setPadding(0, dp(8), 0, 0)
        })
        val pending = pendingToggleDiffs(snapshot)
        addView(TextView(this@MainActivity).apply {
            text = if (snapshot.applied == null) {
                "配置生效：尚未收到 TIM 已加载配置快照；修改布尔开关后请重启 TIM。"
            } else if (pending.isEmpty()) {
                "配置生效：当前 ${FeatureRegistry.toggles.size} 项开关与 TIM 已加载快照一致（快照 ${formatDateTime(snapshot.applied!!.ts)} · ${snapshot.applied!!.proc}）。"
            } else {
                "待重启生效：${pending.size} 项配置已保存但尚未被 TIM 加载：" +
                    pending.take(3).joinToString("、") { FeatureRegistry.toggle(it.first)?.title ?: it.first } + if (pending.size > 3) "…" else ""
            }
            textSize = 12.5f
            setTextColor(if (pending.isNotEmpty()) warn else if (snapshot.applied == null) textSub else successColor)
            setLineSpacing(dpf(1.45f), 1f)
            setPadding(0, dp(4), 0, 0)
        })
        addView(TextView(this@MainActivity).apply {
            text = "遥测来自 TIM 进程内 HookEntry 的真实安装流程与 Application 心跳；不是由开关状态推断。"
            textSize = 11.5f
            setTextColor(textSub)
            setLineSpacing(dpf(1.45f), 1f)
            setPadding(0, dp(5), 0, 0)
        })
        val actions = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, 0)
        }
        actions.addView(TextView(this@MainActivity).apply {
            text = "一键诊断"
            textSize = 13.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(onPrimary)
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(9), dp(16), dp(9))
            background = rounded(primary, dp(999))
            isClickable = true
            setOnClickListener { runDiagnosis(); rerenderPreservingScroll() }
        })
        actions.addView(TextView(this@MainActivity).apply {
            text = "刷新"
            textSize = 13.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(textMain)
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(9), dp(16), dp(9))
            background = rounded(surfaceLow, dp(999))
            isClickable = true
            setOnClickListener { rerenderPreservingScroll() }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(8)
            }
        })
        addView(actions)
    }

    private fun runDiagnosis() {
        val snapshot = DiagnosticsStore.snapshot(this)
        val checks = ArrayList<DiagCheck>()
        val env = TimEnvironmentDetector.detect(this@MainActivity, "app")
        val compat = TimCompatibilityEngine.evaluate(env)
        val timInstalled = env.packageName == TimCompatibilityEngine.TARGET_PACKAGE
        when {
            !timInstalled -> checks.add(DiagCheck("TIM 安装与版本", "未安装 ${FeatureRegistry.TARGET_PACKAGE}；BT7274 的目标应用是官方 TIM。", "FAIL"))
            compat.status == TimSupportStatus.SUPPORTED ->
                checks.add(DiagCheck("TIM 安装与版本", "已安装 ${env.versionName} (${env.versionCode})，包名、版本与官方签名指纹均已核验（${compat.reason}）。", "PASS"))
            compat.status == TimSupportStatus.PARTIAL ->
                checks.add(DiagCheck("TIM 安装与版本", "已安装 ${env.versionName} (${env.versionCode})，版本匹配但签名未核验（${compat.reason}）；不会按“已验证环境”处理。", "WARN"))
            else -> checks.add(DiagCheck("TIM 安装与版本", "已安装 ${env.versionName.ifEmpty { "未知版本" }} (${env.versionCode})，环境未通过兼容判定（${compat.reason}）；预期 ${FeatureRegistry.EXPECTED_TIM_VERSION} + 官方签名，部分 Hook 可能 MISS。", "WARN"))
        }
        val modVer = appVersionName()
        checks.add(DiagCheck("模块版本与注册表", "BT7274 $modVer · 注册 ${FeatureRegistry.modules.size} 个 Hook 模块 / ${FeatureRegistry.toggles.size} 个配置项；TIM 进程上报的模块版本为 ${Telemetry.MODULE_VERSION}。", "PASS"))
        val hb = snapshot.heartbeat
        if (hb == null) {
            checks.add(DiagCheck("TIM 进程心跳", "未收到心跳。请在 LSPosed 中确认 BT7274 已勾选 com.tencent.tim 作用域，并强制停止 TIM 后重新启动。", "INCONCLUSIVE"))
        } else if (!heartbeatFresh(hb)) {
            checks.add(DiagCheck("TIM 进程心跳", "最近心跳为 ${formatDateTime(hb.ts)}（${hb.proc} · PID ${hb.pid}），已超过 150 秒未更新。TIM 进程内应每 60 秒上报一次；请确认 TIM 仍在运行，必要时强制停止并重启 TIM。", "WARN"))
        } else if (hb.moduleVersion != Telemetry.MODULE_VERSION) {
            checks.add(DiagCheck("TIM 进程心跳", "已收到 ${hb.proc} 心跳（${formatDateTime(hb.ts)}），但 TIM 进程加载的模块版本是 ${hb.moduleVersion}，当前安装的是 ${Telemetry.MODULE_VERSION}；请强制停止并重启 TIM。", "WARN"))
        } else {
            checks.add(DiagCheck("TIM 进程心跳", "已收到 ${hb.proc} 周期心跳（${formatDateTime(hb.ts)}，PID ${hb.pid}）；模块版本 ${hb.moduleVersion} · TIM ${hb.timVersionName} (${hb.timVersionCode})。进程内每 60 秒上报一次，最近一次在 150 秒内视为在线。", "PASS"))
        }
        val hooks = snapshot.events.filter { it.kind == "hook" }
        val installed = hooks.filter { it.status == "INSTALLED" }.map { it.moduleId }.filter { it.isNotEmpty() }.distinct()
        val bad = hooks.filter { it.status == "MISS" || it.status == "ERROR" }.map { it.moduleId }.filter { it.isNotEmpty() }.distinct()
        if (hooks.isEmpty()) {
            checks.add(DiagCheck("Hook 健康度", "尚未收到任何 Hook 安装报告。", if (hb == null) "INCONCLUSIVE" else "WARN"))
        } else if (bad.isNotEmpty()) {
            checks.add(DiagCheck("Hook 健康度", "已上报安装 ${installed.size} 个模块；${bad.size} 个模块出现 MISS/ERROR：${bad.joinToString("、") { moduleTitle(it) }}。展开下方 Hook 健康度可查看详情。", "WARN"))
        } else {
            checks.add(DiagCheck("Hook 健康度", "已收到 ${installed.size} 个模块的 INSTALLED 报告，未收到 MISS/ERROR。仅代表已上报的安装流程结果。", "PASS"))
        }
        val bili = prefs.getString("linkPkgBili", "") ?: ""
        val xhs = prefs.getString("linkPkgXhs", "") ?: ""
        val raw = prefs.getString("linkOpenRules", "") ?: ""
        val parsed = RuleEngine.parseExtraRules(raw)
        val badPkgCount = listOf(bili to "linkPkgBili", xhs to "linkPkgXhs").count { (p, _) -> p.isNotBlank() && RuleEngine.validatePackage(p) != null }
        val ruleProblems = parsed.errors.size + badPkgCount
        checks.add(DiagCheck("规则校验",
            if (ruleProblems == 0) "应用规则包名格式正确；自定义规则 ${parsed.rules.size} 条，无非法行。"
            else "发现 $ruleProblems 个规则问题：非法自定义规则 ${parsed.errors.size} 行、应用规则包名格式错误 $badPkgCount 个。请到规则中心修正。",
            if (ruleProblems == 0) "PASS" else "WARN"))
        val pending = pendingToggleDiffs(snapshot)
        when {
            snapshot.applied == null -> checks.add(DiagCheck("配置生效", "尚未收到 TIM 已加载的配置快照（appliedSnapshot）。请确认 TIM 已重启并加载 ${Telemetry.MODULE_VERSION}；当前无法判断已保存值是否生效。", "INCONCLUSIVE"))
            pending.isEmpty() -> checks.add(DiagCheck("配置生效", "当前 ${FeatureRegistry.toggles.size} 项布尔开关与 TIM 已加载快照一致（快照时间 ${formatDateTime(snapshot.applied!!.ts)} · ${snapshot.applied!!.proc} · 模块 ${snapshot.applied!!.moduleVersion}）。", "PASS"))
            else -> checks.add(DiagCheck("配置生效", "有 ${pending.size} 项配置已保存但尚未生效，需要重启 TIM：${pending.joinToString("、") { (k, before, after) -> "${FeatureRegistry.toggle(k)?.title ?: k}（${if (before) "开" else "关"}→${if (after) "开" else "关"}）" }}。", "WARN"))
        }
        val enabledMap = FeatureRegistry.toggles.associate { it.key to FeatureRegistry.isEnabled(prefs, it.key) }
        val dependencies = toggleDependencies()
        val configFindings = ConfigCompatibility.detectDependencyViolations(enabledMap, dependencies)
        checks.add(
            DiagCheck(
                "配置依赖",
                if (configFindings.isEmpty()) "所有已启用开关均满足显式依赖（已检查 ${dependencies.size} 组依赖）。"
                else configFindings.joinToString("；") { it.message },
                if (configFindings.isEmpty()) "PASS" else "WARN"
            )
        )
        diagnosisChecks = checks
    }

    private fun diagStatusColor(status: String): Int = when (status) {
        "PASS" -> successColor
        "WARN" -> warn
        "FAIL" -> errorColor
        else -> textSub
    }

    private fun diagStatusIcon(status: String): String = when (status) {
        "PASS" -> "ic_check_circle"
        "WARN" -> "ic_warning"
        "FAIL" -> "ic_error"
        else -> "ic_info"
    }

    private fun diagStatusLabel(status: String): String = when (status) {
        "PASS" -> "通过"
        "WARN" -> "警告"
        "FAIL" -> "失败"
        else -> "待检查"
    }

    private fun buildDiagnosisResultCard(checks: List<DiagCheck>): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(surface, dp(20))
        elevation = dpf(0.5f)
        setPadding(dp(16), dp(15), dp(16), dp(15))
        val overall = when {
            checks.any { it.status == "FAIL" } -> "FAIL"
            checks.any { it.status == "WARN" } -> "WARN"
            checks.any { it.status == "INCONCLUSIVE" } -> "INCONCLUSIVE"
            else -> "PASS"
        }
        val counts = checks.groupingBy { it.status }.eachCount()
        val head = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(iconImage(diagStatusIcon(overall), dp(22), diagStatusColor(overall)))
        head.addView(TextView(this@MainActivity).apply {
            text = "诊断结果 · ${diagStatusLabel(overall)}"
            textSize = 15f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(diagStatusColor(overall))
            setPadding(dp(8), 0, 0, 0)
        })
        addView(head)
        addView(TextView(this@MainActivity).apply {
            text = "通过 ${counts["PASS"] ?: 0} · 警告 ${counts["WARN"] ?: 0} · 失败 ${counts["FAIL"] ?: 0} · 待检查 ${counts["INCONCLUSIVE"] ?: 0}"
            textSize = 12f
            setTextColor(textSub)
            setPadding(0, dp(6), 0, 0)
        })
        checks.forEach { check ->
            addView(View(this@MainActivity).apply {
                layoutParams = LinearLayout.LayoutParams(-1, dp(1)).apply { topMargin = dp(11) }
                setBackgroundColor(withAlpha(outline, 0.75f))
            })
            val row = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.TOP
                setPadding(0, dp(11), 0, 0)
            }
            row.addView(iconImage(diagStatusIcon(check.status), dp(18), diagStatusColor(check.status)))
            val col = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setPadding(dp(9), 0, 0, 0)
            }
            col.addView(TextView(this@MainActivity).apply {
                text = "${check.title} · ${diagStatusLabel(check.status)}"
                textSize = 13.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(textMain)
            })
            col.addView(TextView(this@MainActivity).apply {
                text = check.detail
                textSize = 12f
                setTextColor(textSub)
                setLineSpacing(dpf(1.5f), 1f)
                setPadding(0, dp(3), 0, 0)
            })
            row.addView(col)
            addView(row)
        }
    }

    private data class ModuleHealth(val label: String, val color: Int, val detail: String, val events: List<DiagnosticsStore.Event>)

    private fun moduleHealth(snapshot: DiagnosticsStore.Snapshot, module: FeatureRegistry.ModuleSpec): ModuleHealth {
        val state = FeatureRegistry.moduleState(prefs, module)
        val evs = snapshot.events.filter { it.kind == "hook" && it.moduleId == module.id }
        val applied = snapshot.applied
        // 有 appliedSnapshot 时，健康度以 TIM 实际已加载的配置为准；当前保存但待重启的修改不影响本次进程状态
        val runtimeEnabled: Boolean? = if (applied != null) {
            if (module.ruleDriven) true
            else module.toggleKeys.any { k ->
                val t = FeatureRegistry.toggle(k)
                val on = applied.toggles[k] ?: t?.defaultOn ?: false
                on && (t?.dependsOn ?: emptyList()).all { p -> applied.toggles[p] ?: FeatureRegistry.toggle(p)?.defaultOn ?: false }
            }
        } else null
        if (!module.ruleDriven && (runtimeEnabled == false || (runtimeEnabled == null && state == FeatureRegistry.ModuleState.DISABLED))) {
            val detail = if (applied != null) "TIM 已加载配置为关闭（当前保存的修改待重启后生效）" else "当前配置关闭（不算异常；重启 TIM 后不再安装）"
            return ModuleHealth("已关闭", textSub, detail, evs)
        }
        if (evs.isEmpty()) {
            val detail = if (snapshot.heartbeat == null) "未收到 TIM 心跳与该模块上报" else "已收到心跳，但未收到该模块安装报告（可能未达作用进程）"
            return ModuleHealth("待检查", warn, detail, evs)
        }
        // 以最新时间戳的事件作为当前态；历史 ERROR/MISS 仍保留在事件详情与计数中，不永久压制新状态。
        val latest = evs.maxByOrNull { it.ts }
            ?: return ModuleHealth("待检查", warn, "仅有非安装类事件，暂无结论", evs)
        return when (latest.status) {
            "ERROR" -> ModuleHealth("异常", errorColor, "ERROR: ${latest.message.take(120)} · ${latest.hookTag} @ ${latest.proc}", evs)
            "MISS" -> ModuleHealth("MISS", warn, "MISS: ${latest.message.take(120)} · ${latest.hookTag} @ ${latest.proc}", evs)
            "UNSUPPORTED" -> ModuleHealth("不支持", errorColor, "UNSUPPORTED: ${latest.message.take(120)} · ${latest.hookTag} @ ${latest.proc}", evs)
            "DEGRADED" -> ModuleHealth("部分可用", warn, "DEGRADED: ${latest.message.take(120)} · ${latest.hookTag} @ ${latest.proc}", evs)
            "ACTIVE" -> ModuleHealth(
                "运行中", successColor,
                "ACTIVE · 已收到实际运行命中证据（${formatTime(latest.ts)} @ ${latest.proc}）；仅表示已有命中报告，不代表所有输入均通过",
                evs
            )
            "INSTALLED" -> ModuleHealth(
                "已安装（未确认命中）", primary,
                "INSTALLED 仅证明安装流程完成（${evs.count { it.status == "INSTALLED" }} 次上报，最近 ${formatTime(latest.ts)} @ ${latest.proc}）；尚无实际命中证据 ACTIVE，不视为功能已生效",
                evs
            )
            "SKIPPED" -> ModuleHealth("已跳过", textSub, "SKIPPED · 功能关闭或宿主版本不满足时跳过，不统计为异常 · ${formatTime(latest.ts)} @ ${latest.proc}", evs)
            else -> ModuleHealth("待检查", warn, "仅有非安装类事件，暂无结论", evs)
        }
    }

    private fun buildHookHealthCard(snapshot: DiagnosticsStore.Snapshot): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(surface, dp(20))
        elevation = dpf(0.5f)
        val healths = FeatureRegistry.modules.associateWith { moduleHealth(snapshot, it) }
        val counts = healths.values.groupingBy { it.label }.eachCount()
        setPadding(dp(16), dp(12), dp(16), dp(2))
        addView(TextView(this@MainActivity).apply {
            text = "运行中 ${counts["运行中"] ?: 0} · 已安装（未确认命中） ${counts["已安装（未确认命中）"] ?: 0} · 部分可用 ${counts["部分可用"] ?: 0} · 不支持 ${counts["不支持"] ?: 0} · MISS ${counts["MISS"] ?: 0} · 异常 ${counts["异常"] ?: 0} · 待检查 ${counts["待检查"] ?: 0} · 已关闭 ${counts["已关闭"] ?: 0} · 已跳过 ${counts["已跳过"] ?: 0}"
            textSize = 12f
            setTextColor(textSub)
            setLineSpacing(dpf(1.45f), 1f)
            setPadding(0, 0, 0, dp(6))
        })
        FeatureRegistry.modules.forEachIndexed { index, module ->
            val h = healths[module] ?: return@forEachIndexed
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(10), 0, dp(10))
                isClickable = true
                val col = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    setPadding(0, 0, dp(8), 0)
                }
                col.addView(TextView(this@MainActivity).apply {
                    text = module.title
                    textSize = 14f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(textMain)
                })
                col.addView(TextView(this@MainActivity).apply {
                    text = h.detail
                    textSize = 11.5f
                    setTextColor(textSub)
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setPadding(0, dp(2), 0, 0)
                })
                addView(col)
                addView(TextView(this@MainActivity).apply {
                    text = h.label
                    textSize = 12f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(h.color)
                    setPadding(dp(4), 0, dp(2), 0)
                })
                addView(iconImage("ic_chevron_right", dp(18), textSub))
                setOnClickListener { showModuleHealthDialog(module, h, snapshot) }
            })
            if (index != FeatureRegistry.modules.lastIndex) addView(View(this@MainActivity).apply {
                layoutParams = LinearLayout.LayoutParams(-1, dp(1))
                setBackgroundColor(withAlpha(outline, 0.75f))
            })
        }
    }

    private fun showModuleHealthDialog(module: FeatureRegistry.ModuleSpec, h: ModuleHealth, snapshot: DiagnosticsStore.Snapshot) {
        val state = FeatureRegistry.moduleState(prefs, module)
        val sb = StringBuilder()
        sb.append("配置状态：").append(state.label).append("\n")
        sb.append("运行健康：").append(h.label).append(" — ").append(h.detail).append("\n")
        val hb = snapshot.heartbeat
        sb.append("TIM 心跳：").append(if (hb == null) "未收到" else "${hb.proc} · PID ${hb.pid} · ${formatDateTime(hb.ts)}").append("\n\n")
        if (h.events.isEmpty()) {
            sb.append("暂无该模块的安装报告。\n")
            if (!module.ruleDriven && state == FeatureRegistry.ModuleState.DISABLED) sb.append("当前配置关闭；启用并重启 TIM 后才会安装该 Hook。\n")
            else sb.append("请确认 TIM 已重启、LSPosed 作用域包含 com.tencent.tim；若模块只在特定进程安装，该进程未启动时可能没有报告。\n")
        } else {
            sb.append("最近上报（最多 10 条）：\n")
            h.events.sortedByDescending { it.ts }.take(10).forEach { e ->
                sb.append(formatTime(e.ts)).append(" [").append(e.proc).append("] ")
                    .append(e.status).append(" ").append(e.hookTag)
                if (e.message.isNotEmpty()) sb.append(" — ").append(e.message.take(160))
                sb.append("\n")
            }
        }
        sb.append("\nHook 类：").append(module.hookClass.ifEmpty { "—" }).append("\n作用进程：").append(module.scopes)
        try {
            AlertDialog.Builder(this).setTitle("${module.title} · 运行上报").setMessage(sb.toString())
                .setPositiveButton("知道了", null).show()
        } catch (_: Throwable) {
        }
    }

    private fun buildLogFilterChips(): View = HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        clipToPadding = false
        val row = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(2), dp(4), dp(8))
        }
        val filters = listOf("all" to "全部", "init" to "初始化", "INSTALLED" to "成功", "SKIPPED" to "跳过", "MISS" to "MISS", "ERROR" to "异常", "config" to "配置变更")
        filters.forEach { (id, label) ->
            val selected = logFilter == id
            row.addView(TextView(this@MainActivity).apply {
                text = label
                textSize = 13f
                typeface = Typeface.create("sans-serif-medium", if (selected) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (selected) onPrimaryContainer else textSub)
                setPadding(dp(14), dp(8), dp(14), dp(8))
                background = rounded(if (selected) primaryContainer else surface, dp(999), if (selected) 0 else outline)
                isClickable = true
                setOnClickListener {
                    if (logFilter != id) {
                        logFilter = id
                        rerenderPreservingScroll()
                    }
                }
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                if (id != "all") marginStart = dp(8)
            })
        }
        addView(row)
    }

    private fun buildEventList(snapshot: DiagnosticsStore.Snapshot): View {
        val all = snapshot.events.sortedByDescending { it.ts }
        // 配置变更使用独立持久化的 changes_json（最近 100 条），不会被遥测事件挤出
        val changeEvents = snapshot.changes.map {
            DiagnosticsStore.Event(it.ts, "config", "", it.key, it.source, "CHANGE", it.message)
        }.sortedByDescending { it.ts }
        val combined = (all.filter { it.kind != "config" } + changeEvents).sortedByDescending { it.ts }
        val byFilter = when (logFilter) {
            "all" -> combined
            "init" -> all.filter { it.kind == "init" }
            "config" -> changeEvents
            else -> all.filter { it.kind == "hook" && it.status == logFilter }
        }
        val q = diagSearch.trim().lowercase()
        val filtered = if (q.isEmpty()) byFilter else byFilter.filter { ev ->
            val hay = listOf(ev.message, ev.hookTag, ev.proc, ev.status, ev.kind, ev.moduleId, moduleTitle(ev.moduleId), eventLabel(ev)).joinToString(" ").lowercase()
            hay.contains(q)
        }
        if (filtered.isEmpty()) {
            return LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = rounded(surface, dp(20))
                elevation = dpf(0.5f)
                setPadding(dp(16), dp(16), dp(16), dp(16))
                addView(TextView(this@MainActivity).apply {
                    text = if (all.isEmpty()) "暂无运行事件" else if (q.isNotEmpty()) "没有匹配「${diagSearch.trim()}」的事件" else "当前筛选条件下没有事件"
                    textSize = 14.5f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(textMain)
                })
                addView(TextView(this@MainActivity).apply {
                    text = if (all.isEmpty()) "启动或重启 TIM 后，这里会出现进程心跳、模块加载与 Hook 安装上报；若始终为空，请检查 LSPosed 作用域。" else if (q.isNotEmpty()) "尝试更换关键词，或清空搜索后切换到「全部」查看其他事件。" else "切换到「全部」查看其他事件。"
                    textSize = 12f
                    setTextColor(textSub)
                    setLineSpacing(dpf(1.5f), 1f)
                    setPadding(0, dp(4), 0, 0)
                })
            }
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(surface, dp(20))
            elevation = dpf(0.5f)
            setPadding(dp(16), dp(10), dp(16), dp(2))
            addView(TextView(this@MainActivity).apply {
                text = "显示 ${minOf(filtered.size, 100)} 条 / 当前筛选共 ${filtered.size} 条" + (if (q.isNotEmpty()) " · 搜索「${diagSearch.trim()}」" else "") + "（最多保留 ${DiagnosticsStore.MAX_EVENTS} 条历史事件）"
                textSize = 11.5f
                setTextColor(textSub)
                setPadding(0, 0, 0, dp(4))
            })
            filtered.take(100).forEachIndexed { index, ev ->
                addView(LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, dp(10), 0, dp(10))
                    isClickable = true
                    val head = LinearLayout(this@MainActivity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                    }
                    head.addView(TextView(this@MainActivity).apply {
                        text = formatTime(ev.ts)
                        textSize = 11f
                        typeface = Typeface.MONOSPACE
                        setTextColor(textSub)
                    })
                    head.addView(TextView(this@MainActivity).apply {
                        text = eventLabel(ev)
                        textSize = 11.5f
                        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                        setTextColor(eventColor(ev))
                        setPadding(dp(8), 0, dp(8), 0)
                    })
                    head.addView(TextView(this@MainActivity).apply {
                        text = (if (ev.moduleId.isNotEmpty()) moduleTitle(ev.moduleId) else ev.hookTag) + " · " + ev.proc.ifBlank { "未知进程" }
                        textSize = 11.5f
                        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                        setTextColor(textMain)
                        maxLines = 1
                        ellipsize = android.text.TextUtils.TruncateAt.END
                    })
                    addView(head)
                    if (ev.message.isNotEmpty()) addView(TextView(this@MainActivity).apply {
                        text = ev.message
                        textSize = 12f
                        setTextColor(textMain)
                        setLineSpacing(dpf(1.4f), 1f)
                        maxLines = 3
                        ellipsize = android.text.TextUtils.TruncateAt.END
                        setPadding(0, dp(3), 0, 0)
                    })
                    addView(TextView(this@MainActivity).apply {
                        text = "${ev.hookTag} · ${ev.proc}"
                        textSize = 10.5f
                        typeface = Typeface.MONOSPACE
                        setTextColor(textSub)
                        setPadding(0, dp(3), 0, 0)
                    })
                    setOnClickListener { showEventDialog(ev) }
                })
                if (index != filtered.take(100).lastIndex) addView(View(this@MainActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(-1, dp(1))
                    setBackgroundColor(withAlpha(outline, 0.7f))
                })
            }
        }
    }

    private fun showEventDialog(ev: DiagnosticsStore.Event) {
        val title = "${ev.status.ifEmpty { ev.kind }} · ${if (ev.moduleId.isNotEmpty()) moduleTitle(ev.moduleId) else ev.hookTag}"
        val msg = buildString {
            append("时间：").append(formatDateTime(ev.ts)).append("\n")
            append("类型：").append(ev.kind).append(" · 状态：").append(ev.status).append("\n")
            append("模块：").append(ev.moduleId.ifEmpty { "—" }).append("\n")
            append("标签：").append(ev.hookTag).append("\n")
            append("进程：").append(ev.proc).append("\n\n")
            append(ev.message.ifEmpty { "（无附加消息）" })
        }
        try {
            AlertDialog.Builder(this).setTitle(title).setMessage(msg).setPositiveButton("知道了", null).show()
        } catch (_: Throwable) {
        }
    }

    private fun buildRuleHelpCard(): View = TextView(this).apply {
        text = "规则格式：每行填写 domain=package。\n例如：example.com=com.example.app\n当前版本沿用原有配置存储格式，不会自动安装或验证目标应用。"
        textSize = 12f; setTextColor(textSub); setLineSpacing(dp(3).toFloat(), 1f)
        background = rounded(surfaceLow, dp(16)); setPadding(dp(16), dp(14), dp(16), dp(14))
    }

    private fun buildDiagnosticsCard(): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(surface, dp(20), outline); setPadding(dp(16), dp(8), dp(16), dp(8))
        listOf("模块安装状态" to "请在 LSPosed 中确认", "目标进程 Hook 状态" to "当前版本未提供结构化状态回传", "Hook 成功 / MISS 统计" to "未知 · 不以开关状态推断", "异常记录" to "请查看 LSPosed 日志").forEachIndexed { index, pair ->
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL; setPadding(0, dp(12), 0, dp(12))
                addView(TextView(this@MainActivity).apply { text = pair.first; textSize = 14f; setTextColor(textMain) })
                addView(TextView(this@MainActivity).apply { text = pair.second; textSize = 12f; setTextColor(textSub); setPadding(0, dp(4), 0, 0) })
            })
            if (index != 3) addView(View(this@MainActivity).apply { setBackgroundColor(outline); layoutParams = LinearLayout.LayoutParams(-1, dp(1)) })
        }
    }

    private fun buildDebugLogControl(): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(0, dp(18), 0, 0)
        addSection(this, SectionSpec("诊断设置", "ic_bug", warnContainer, onWarnContainer,
            listOf(Row("debugLog", "输出调试日志", "在 LSPosed 日志中输出 BT7274 调试信息"))))
    }

    private fun buildAppearanceInfoCard(): View = TextView(this).apply {
        text = "界面风格：Miuix / HyperOS\n强调色：Monet 动态取色\nAndroid 12 及以上跟随系统壁纸色彩；Android 8–11 使用协调的青绿色回退色板。\n深浅色模式跟随系统。"
        textSize = 13f; setTextColor(textSub); setLineSpacing(dp(4).toFloat(), 1f)
        background = rounded(surface, dp(20), outline); setPadding(dp(16), dp(16), dp(16), dp(16))
    }

    /** 更新后首次打开面板：弹当前版本更新日志，确认后记录 lastRunVersionCode，同一版本不再弹。 */
    private fun showChangelogIfNeeded(): Boolean {
        return try {
            val code = GitHubUpdater.currentVersionCode(this)
            val last = prefs.getLong("lastRunVersionCode", 0L)
            if (code <= 0L || last == code) return false
            val entry = Changelog.forVersionCode(code)
            val title = if (entry != null) "更新日志 · v${entry.versionName}" else "更新日志"
            val message = entry?.body ?: "当前版本 v${GitHubUpdater.currentVersionName(this)} 已安装。\n感谢使用 BT7274！"
            val markSeen = {
                prefs.edit().putLong("lastRunVersionCode", code).apply()
                makePrefsWorldReadable()
            }
            val dlg = AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("开始使用") { _, _ -> markSeen() }
                .setOnCancelListener { markSeen() }
                .create()
            dlg.show()
            true
        } catch (_: Throwable) {
            false
        }
    }

    override fun onResume() {
        super.onResume()
        val apk = pendingApk
        if (pendingInstall && apk != null && apk.exists()) {
            val allowed = try {
                Build.VERSION.SDK_INT < 26 || packageManager.canRequestPackageInstalls()
            } catch (_: Throwable) {
                false
            }
            if (allowed) {
                pendingInstall = false
                launchInstaller(apk)
            }
        }
    }

    // ==================== palette：Monet + SukiSU-Nova fallback seed ====================

    private fun sysColor(resName: String, fallback: Int): Int {
        if (Build.VERSION.SDK_INT < 31) return fallback
        return try {
            val id = resources.getIdentifier(resName, "color", "android")
            if (id != 0) getColor(id) else fallback
        } catch (_: Throwable) {
            fallback
        }
    }

    private fun mix(a: Int, b: Int, ratio: Float): Int {
        val r = ratio.coerceIn(0f, 1f)
        val ar = (a ushr 16) and 0xFF
        val ag = (a ushr 8) and 0xFF
        val ab = a and 0xFF
        val br = (b ushr 16) and 0xFF
        val bg = (b ushr 8) and 0xFF
        val bb = b and 0xFF
        val r0 = (ar * (1 - r) + br * r).toInt()
        val g0 = (ag * (1 - r) + bg * r).toInt()
        val b0 = (ab * (1 - r) + bb * r).toInt()
        return Color.rgb(r0, g0, b0)
    }

    private fun withAlpha(c: Int, a: Float): Int = Color.argb((a.coerceIn(0f, 1f) * 255).toInt(), (c ushr 16) and 0xFF, (c ushr 8) and 0xFF, c and 0xFF)

    private fun luminance(c: Int): Float = (0.2126f * Color.red(c) + 0.7152f * Color.green(c) + 0.0722f * Color.blue(c)) / 255f

    private fun contentColor(bg: Int): Int = if (luminance(bg) > 0.55f) 0xFF1A1013.toInt() else Color.WHITE

    private fun applyPalette() {
        val monetEnabled = prefs.getBoolean("monet", true)
        val seed = prefs.getInt("themeSeed", 0)
        val p = ThemeManager.resolve(this, dark, monetEnabled, seed).palette
        primary = p.primary; onPrimary = p.onPrimary
        primaryContainer = p.primaryContainer; onPrimaryContainer = p.onPrimaryContainer
        secondaryContainer = p.secondaryContainer; onSecondaryContainer = p.onSecondaryContainer
        tertiaryContainer = p.tertiaryContainer; onTertiaryContainer = p.onTertiaryContainer
        background = p.background; surface = p.surface; surfaceLow = p.surfaceVariant
        textMain = p.onSurface; textSub = p.onSurfaceVariant; outline = p.outline
        warn = p.warning; warnContainer = p.warningContainer; onWarnContainer = p.onWarningContainer
        errorColor = p.error; errorContainer = p.errorContainer; onErrorContainer = p.onErrorContainer
        successColor = p.success; successContainer = p.successContainer; onSuccessContainer = p.onSuccessContainer
        if (!miuix) {
            // Material 3 Expressive：更明显的 tonal 表面；Miuix 保持中性留白
            background = mix(background, primary, if (dark) 0.12f else 0.06f)
            surface = mix(surface, primary, if (dark) 0.06f else 0.02f)
            surfaceLow = mix(surfaceLow, primary, if (dark) 0.14f else 0.08f)
        }
    }

    // ==================== top bar / hero ====================

    // ==================== style picker（Miuix / Material 自选） ====================

    private fun plainSectionHeader(title: String): View = TextView(this).apply {
        text = title
        textSize = 13.5f
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        setTextColor(textSub)
        letterSpacing = 0.04f
        setPadding(dp(16), dp(22), 0, dp(8))
    }

    private fun buildStylePicker(): View {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (miuix) wrap.addView(plainSectionHeader("页面风格"))
        else wrap.addView(sectionHeader("页面风格", "ic_palette", tertiaryContainer, onTertiaryContainer))
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(surface, if (miuix) dp(20) else dp(24), if (miuix) 0 else outline)
            if (!miuix) elevation = dp(1).toFloat()
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        val lp = { LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) }
        card.addView(styleOption("Miuix", "清爽留白 · 软色卡片\nHyperOS 观感", true), lp())
        card.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(8), 1) })
        card.addView(styleOption("Material", "Expressive 取色 · Hero/Tonal\n悬浮玻璃 Dock", false), lp())
        wrap.addView(card)
        return wrap
    }

    private fun styleOption(title: String, sub: String, useMiuix: Boolean): View {
        val selected = miuix == useMiuix
        val bg = if (selected) primaryContainer else if (miuix) surfaceLow else surfaceLow
        val fg = if (selected) onPrimaryContainer else textMain
        val subFg = if (selected) withAlpha(onPrimaryContainer, 0.78f) else textSub
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = rounded(bg, dp(16), if (selected) primary else outline)
            isClickable = true
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(iconImage(if (useMiuix) "ic_palette" else "ic_auto_awesome", dp(20), fg))
                addView(TextView(this@MainActivity).apply {
                    text = title
                    textSize = 16f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(fg)
                    setPadding(dp(7), 0, 0, 0)
                })
                if (selected) {
                    addView(View(this@MainActivity).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
                    addView(iconImage("ic_check_circle", dp(18), primary))
                }
            })
            addView(TextView(this@MainActivity).apply {
                text = sub
                textSize = 11.5f
                setTextColor(subFg)
                setLineSpacing(dpf(1f), 1f)
                setPadding(0, dp(3), 0, 0)
            })
            setOnClickListener {
                if (useMiuix != miuix) {
                    // 必须同步 commit：随后立刻 recreate()，apply 异步落盘会读到旧值导致切换无效
                    prefs.edit().putString("uiStyle", if (useMiuix) "miuix" else "material").commit()
                    makePrefsWorldReadable()
                    recreate()
                }
            }
        }
    }

    private fun buildTopBar(): View {
        val ver = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (_: Throwable) { "4.1" }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(this@MainActivity.background)
        }
        if (miuix) {
            bar.setPadding(dp(UiTokens.Spacing.lg), dp(6), dp(UiTokens.Spacing.lg), dp(UiTokens.Spacing.xxs))
            bar.addView(ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(26), dp(26))
                val id = resources.getIdentifier("ic_launcher", "mipmap", packageName)
                if (id != 0) setImageResource(id)
                scaleType = ImageView.ScaleType.FIT_CENTER
            })
            bar.addView(TextView(this).apply {
                text = "BT7274"
                textSize = 21f
                typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
                setTextColor(textMain)
                setPadding(dp(UiTokens.Spacing.sm), 0, 0, 0)
                includeFontPadding = false
            })
            bar.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
            bar.addView(TextView(this).apply {
                text = "v$ver"
                textSize = 11.5f
                typeface = Typeface.MONOSPACE
                setTextColor(textSub)
            })
        } else {
            bar.setPadding(dp(UiTokens.Spacing.lg), dp(6), dp(UiTokens.Spacing.lg), dp(UiTokens.Spacing.xxs))
            val icon = ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
                val id = resources.getIdentifier("ic_launcher", "mipmap", packageName)
                if (id != 0) setImageResource(id)
                background = rounded(withAlpha(surfaceLow, 0.95f), dp(11), outline)
                clipToOutline = true
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            bar.addView(icon)
            bar.addView(TextView(this).apply {
                text = "BT7274"
                textSize = 20f
                typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
                setTextColor(textMain)
                letterSpacing = 0.01f
                setPadding(dp(UiTokens.Spacing.sm), 0, 0, 0)
                includeFontPadding = false
            })
            bar.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
            bar.addView(TextView(this).apply {
                text = "v$ver"
                textSize = 11f
                typeface = Typeface.MONOSPACE
                setTextColor(onPrimaryContainer)
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(3), dp(10), dp(3))
                background = rounded(primaryContainer, dp(999))
            })
        }
        return bar
    }

    private fun buildHeroCard(): View = if (miuix) buildMiuixHero() else buildMaterialHero()

    private fun buildMaterialHero(): View {
        val hero = FrameLayout(this).apply {
            minimumHeight = dp(188)
            background = rounded(primary, dp(28))
            clipToOutline = true
            elevation = dp(2).toFloat()
            setPadding(dp(22), dp(20), dp(22), dp(20))
        }
        hero.addView(HeroRingsView(this, withAlpha(onPrimary, 0.18f)), FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))

        val tags = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        tags.addView(pillTag("● 模块运行中", onPrimary, primary))
        tags.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(8), 1) })
        tags.addView(pillTag("TIM 4.1.0.4050", withAlpha(onPrimary, 0.18f), onPrimary))
        hero.addView(tags, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START
        ))

        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(TextView(this).apply {
            text = "Better TIM"
            textSize = 34f
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            setTextColor(onPrimary)
            letterSpacing = -0.01f
            includeFontPadding = false
        })
        texts.addView(TextView(this).apply {
            text = "BT7274  ·  LSPosed 模块  ·  ${countRows()} 项开关"
            textSize = 12.5f
            typeface = Typeface.MONOSPACE
            setTextColor(withAlpha(onPrimary, 0.88f))
            setPadding(0, dp(8), 0, 0)
        })
        hero.addView(texts, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.START
        ))
        return hero
    }

    /** Miuix 壳 Hero：软色调 secondaryContainerVariant 卡片 + 右下大对勾圆环 + 状态胶囊 + 36sp 黑体标题。 */
    private fun buildMiuixHero(): View {
        val heroBg = if (dark) mix(secondaryContainer, surface, 0.30f) else mix(secondaryContainer, surface, 0.08f)
        val fg = if (dark) textMain else onSecondaryContainer
        val subFg = withAlpha(fg, 0.72f)
        val hero = FrameLayout(this).apply {
            minimumHeight = dp(188)
            background = rounded(heroBg, dp(24))
            clipToOutline = true
            elevation = dp(1).toFloat()
            setPadding(dp(22), dp(20), dp(22), dp(20))
        }
        hero.addView(iconImage("ic_check_circle", dp(150), withAlpha(primary, if (dark) 0.62f else 0.72f)), FrameLayout.LayoutParams(
            dp(150), dp(150), Gravity.BOTTOM or Gravity.END
        ).apply {
            marginEnd = dp(-22)
            bottomMargin = dp(-30)
        })
        val tags = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        tags.addView(pillTag("● 运行中", primary, onPrimary))
        tags.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(6), 1) })
        tags.addView(pillTag("LSPosed", tertiaryContainer, onTertiaryContainer))
        tags.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(6), 1) })
        tags.addView(pillTag("${countRows()} 项开关", secondaryContainer, onSecondaryContainer))
        hero.addView(tags, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START
        ))
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(TextView(this).apply {
            text = "Better TIM"
            textSize = 36f
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            setTextColor(fg)
            letterSpacing = -0.01f
            includeFontPadding = false
        })
        texts.addView(TextView(this).apply {
            text = "BT7274 · TIM 4.1.0.4050"
            textSize = 13f
            typeface = Typeface.MONOSPACE
            setTextColor(subFg)
            setPadding(0, dp(5), 0, 0)
        })
        hero.addView(texts, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.START
        ))
        return hero
    }

    /** Miuix Hero 右下角的大号圆环对勾装饰（对应 SukiSU-Nova HomeMiuix 的 CheckCircleOutline）。 */
    private inner class MiuixCheckView(context: android.content.Context, private val color: Int) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dpf(2.2f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            this.color = color
        }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val r = width * 0.42f
            val cx = width * 0.5f
            val cy = height * 0.5f
            canvas.drawCircle(cx, cy, r, paint)
            val p = android.graphics.Path().apply {
                moveTo(cx - r * 0.42f, cy + r * 0.02f)
                lineTo(cx - r * 0.10f, cy + r * 0.32f)
                lineTo(cx + r * 0.46f, cy - r * 0.30f)
            }
            canvas.drawPath(p, paint)
        }
    }

    private fun pillTag(text: String, bg: Int, fg: Int): TextView = TextView(this).apply {
        this.text = text
        textSize = 11.5f
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        setTextColor(fg)
        setPadding(dp(11), dp(5), dp(11), dp(5))
        background = rounded(bg, dp(999))
    }

    private inner class HeroRingsView(context: android.content.Context, private val color: Int) : View(context) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dpf(1.4f)
            this.color = color
        }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width * 0.88f
            val cy = height * 0.12f
            val base = width * 0.20f
            for (i in 0 until 4) {
                canvas.drawCircle(cx, cy, base + i * width * 0.135f, p)
            }
        }
    }

    // ==================== update card (Tonal) ====================

    private fun buildUpdateCard(): View = if (miuix) buildMiuixUpdateCard() else buildMaterialUpdateCard()

    private fun buildMaterialUpdateCard(): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(primaryContainer, dp(24))
            setPadding(dp(18), dp(18), dp(18), dp(10))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(12)
            }
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(iconTile("ic_refresh", dp(42), dp(14), primary, onPrimary, dp(9)))
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        col.addView(TextView(this).apply {
            text = "更新 · GitHub Releases"
            textSize = 15.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(onPrimaryContainer)
        })
        col.addView(TextView(this).apply {
            text = "github.com/${GitHubUpdater.REPO}"
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            setTextColor(withAlpha(onPrimaryContainer, 0.78f))
            setPadding(0, dp(2), 0, 0)
        })
        header.addView(col)
        card.addView(header)

        updateStatus = TextView(this).apply {
            text = "尚未检测更新"
            textSize = 12.5f
            setTextColor(withAlpha(onPrimaryContainer, 0.86f))
            setLineSpacing(dp(2).toFloat(), 1f)
            setPadding(0, dp(10), 0, dp(12))
        }
        card.addView(updateStatus)

        updateButton = TextView(this).apply {
            text = "检测更新"
            textSize = 14.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(onPrimary)
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(11), dp(18), dp(11))
            background = rounded(primary, dp(999))
            isClickable = true
            setOnClickListener { checkForUpdate(true) }
        }
        card.addView(updateButton, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val divider = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)).apply { topMargin = dp(8) }
            setBackgroundColor(withAlpha(onPrimaryContainer, 0.16f))
        }
        card.addView(divider)
        val autoRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(2))
        }
        val autoCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        autoCol.addView(TextView(this).apply {
            text = "自动更新"
            textSize = 14.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(onPrimaryContainer)
        })
        autoCol.addView(TextView(this).apply {
            text = "启动时检查新版本；发现后自动下载并拉起系统安装器（首次需允许安装未知应用）"
            textSize = 11.5f
            setTextColor(withAlpha(onPrimaryContainer, 0.78f))
            setLineSpacing(dp(1).toFloat(), 1f)
            setPadding(0, dp(2), dp(6), 0)
        })
        autoRow.addView(autoCol)
        autoRow.addView(makeSwitch("autoUpdate", true, primary, withAlpha(onPrimaryContainer, 0.28f), onPrimaryContainer))
        card.addView(autoRow)
        return card
    }

    /** Miuix 壳更新卡：标准 AppCard surface（无彩色底），圆形图标 + 大标题 + 主色胶囊按钮。 */
    private fun buildMiuixUpdateCard(): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(surface, dp(20))
            elevation = dpf(0.6f)
            setPadding(dp(18), dp(18), dp(18), dp(10))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(12)
            }
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(iconTile("ic_refresh", dp(40), dp(20), primaryContainer, onPrimaryContainer, dp(9)))
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        col.addView(TextView(this).apply {
            text = "软件更新"
            textSize = 16f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(textMain)
        })
        col.addView(TextView(this).apply {
            text = "GitHub Releases · github.com/${GitHubUpdater.REPO}"
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(textSub)
            setPadding(0, dp(2), 0, 0)
        })
        header.addView(col)
        card.addView(header)

        updateStatus = TextView(this).apply {
            text = lastUpdateStatusText
            textSize = 12.5f
            setTextColor(if (lastUpdateStatusIsWarn) warn else textSub)
            setLineSpacing(dpf(2f), 1f)
            setPadding(0, dp(10), 0, dp(12))
        }
        card.addView(updateStatus)

        updateButton = TextView(this).apply {
            text = "检测更新"
            textSize = 14.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(onPrimary)
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(11), dp(18), dp(11))
            background = rounded(primary, dp(999))
            isClickable = true
            setOnClickListener { checkForUpdate(true) }
        }
        card.addView(updateButton, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        card.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)).apply { topMargin = dp(8) }
            setBackgroundColor(outline)
        })
        val autoRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(2))
        }
        val autoCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        autoCol.addView(TextView(this).apply {
            text = "自动更新"
            textSize = 15f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(textMain)
        })
        autoCol.addView(TextView(this).apply {
            text = "启动时检查新版本，发现后自动下载并拉起系统安装器"
            textSize = 12f
            setTextColor(textSub)
            setLineSpacing(dpf(1.5f), 1f)
            setPadding(0, dp(2), dp(6), 0)
        })
        autoRow.addView(autoCol)
        autoRow.addView(makeSwitch("autoUpdate", true, primary, mix(surface, textSub, 0.38f), if (dark) surfaceLow else Color.WHITE))
        card.addView(autoRow)
        return card
    }

    // ==================== settings sections ====================

    private fun sectionSpecs(): List<SectionSpec> = listOf(
        SectionSpec("身份与伪装", "ic_shield", primaryContainer, onPrimaryContainer, listOf(
            Row("identity", "身份伪装总开关", "控制下面三项 QUA / AppID 伪装是否生效"),
            Row("spoofQua", "QUA 版本串 → QQ 9.5.0", "对外上报 V1_AND_SQ_9.5.0_17430_YYB_D，解除版本墙；不参与登录票据"),
            Row("spoofAppId", "AppID → QQ", "涉及 wtlogin 票据派生，风险较高，默认关闭", def = false, warn = true),
            Row("spoofOnlyOutsideAuth", "AppID 仅在非登录链路生效", "登录/鉴权调用栈保留 TIM 原生 AppID（局部伪装）"),
            Row("featureUnlock", "小程序解锁总开关", "控制下面 isTimApp 判定是否生效"),
            Row("unlockMiniApp", "解除 SDK 的 TIM 降级分支", "QUAUtil.isTimApp() 返回 false，让小程序容器不再走残缺分支")
        )),
        SectionSpec("卡片与链接", "ic_link", tertiaryContainer, onTertiaryContainer, listOf(
            Row("arkClickBypass", "Ark 卡片点击白名单绕过", "ark.d.a(appName, bizSrc) 恒为 true，放行 TIM 已内置的 Ark 渲染器"),
            Row("fixWebViewUa", "WebView UA 去 TIM / MIT 标记", "去掉 UA 里的 MIT/4.1.0、MIT/AND_4.1.0，年度报告与 H5 解禁"),
            Row("cardFallback", "Ark 未处理触摸时打开卡片外链", "从 ArkMsgModel 的 meta / sourceUrl 提取 http(s) 链接交给系统浏览器"),
            Row("miniAppToLink", "小程序分享卡转为文本链接", "接收到的 QQ / 微信小程序卡片显示为「标题 + https 链接」，不再是 Ark 小程序卡片；游戏小程序保留原样"),
            Row("miniAppBrowser", "点击小程序卡片直接用系统浏览器打开", "拦截小程序卡片点击，取 meta 里的 http(s) 链接交给系统浏览器；游戏小程序与只有 mqqapi:// 的卡片不处理"),
            Row("noApplet", "小程序分享转链接（发送侧）", "JumpActivity 收到分享跳转时把 mqqapi://share/to_fri 的 Base64 标题/描述/链接改写成 text/plain 文本分享")
        )),
        SectionSpec("消息与防撤回", "ic_chat", secondaryContainer, onSecondaryContainer, listOf(
            Row("antiRecall", "防撤回总开关", "控制下面四项是否生效"),
            Row("keepRecallContent", "保留原消息内容", "按元素类型序列比较并回填被撤回消息的原始 elements"),
            Row("blockLegacyRevoke", "经典层直接阻断撤回", "QAuxiliary 方案：跳过 QQMessageFacade 的经典层撤回处理器"),
            Row("recallTipRewrite", "灰条文案改为“对方尝试撤回此消息”", "收窄到短的撤回类字符串资源"),
            Row("unlockLeftSlip", "允许各种消息左滑回复", "ArkHelperImpl.isSupportReply 返回 true"),
            Row("autoSendOriginalPhoto", "聊天自动发送原图", "半屏相册自动勾选原图，全屏相册 Config.z() 返回 true"),
            Row("galleryTransparentBg", "聊天看图透明背景", "RFWLayerAnimPart.updateBackgroundAlpha 参数置 0"),
            Row("chatInputHint", "输入框提示文字", "TimAIOInputSimpleUIVBDelegate.B 后把 EditText hint 设为“输入消息…”"),
            Row("hideTabUnread", "隐藏底栏未读消息数", "隐藏消息列表底栏的未读数字角标"),
            Row("flashPicAsImage", "以图片方式打开闪照", "清除 MsgRecord.subMsgType 的 8192 闪照位"),
            Row("accurateGagTime", "被禁言剩余时间精确到秒", "TroopGagUtils.remainingTimeToStringCountDown 自定义输出"),
            Row("disableLeftSwipeVibrate", "禁用左滑回复震动", "AIOConfigImpl / AIOConfigNtImpl.canSwipeReplyVibrate → false")
        )),
        SectionSpec("界面与清爽", "ic_tune", primaryContainer, onPrimaryContainer, listOf(
            Row("timMineEntry", "TIM「我」页显示 BT7274 入口", "在二维码图标旁注入 BT7274 胶囊入口，点击打开本面板"),
            Row("profileSelectable", "资料卡文字可选中 / 复制", "ProfileCellView 的 mTvProfileContent 设为可选中"),
            Row("suppressUpdateDialog", "屏蔽 TIM 升级弹窗", "跳过 ConfigHandler 的 void(UpgradeDetailWrapper) 弹窗处理"),
            Row("hideQZoneAd", "隐藏 QQ 空间 / 好友动态广告", "QZoneAdFeedDataExtKt.isShowingRecommendAd 返回 true"),
            Row("hideQZoneVipTip", "隐藏空间 VIP 提示", "副作用：右侧小眼睛动画会消失，默认关闭", def = false, warn = true),
            Row("removeQbossAd", "移除消息列表顶栏横幅广告", "VasADBannerManager + RenewalsBannerProcessor 双拦截"),
            Row("hideQZoneBanner", "隐藏空间动态顶部横幅", "QZoneGuidePublishMoodBanner.h 置空"),
            Row("removeDotOne", "自动移除 apk 文件后的 .1", "FileElement.getFileName 读到 .1 后缀时剥掉"),
            Row("offRelationship", "精简陌生人资料卡关系标识", "ProfileInStepComponent.onDataUpdate 后隐藏 RFWCardListView 及其容器"),
            Row("disableCrashReport", "禁用崩溃日志上报", "拦截 QQCrashReportManager 的崩溃上报入口，避免日志携带模块信息"),
            Row("removeSelectedMediaLimit", "移除选择媒体 20 张限制", "SelectedMediaViewModel.V() 恒为 true，可选更多图片/视频"),
            Row("removeShareLimit", "去除转发 9 名联系人限制", "绕过 ForwardRecentActivity.add2ForwardTargetList 的 9 人上限")
        )),
        SectionSpec("群组与头衔", "ic_groups", tertiaryContainer, onTertiaryContainer, listOf(
            Row("fullTroopJoinTime", "显示完整群成员入群时间", "群成员资料卡的入群时间从“xxxx年加入该群”补全为“yyyy年MM月dd日加入该群”"),
            Row("sortAtList", "@ 列表群主 / 管理员优先排序", "群主排最前，其次是管理员，再是机器人、普通成员"),
            Row("unlockTroopTitles", "显示群成员等级 / 群头衔标识", "放行 TIM 服务层/工具层/配置层的灰度过滤和 isAllowDisplayInAIO 过滤器，空头衔补全并强制 AIOTroopMemberLevelBlock 绑定")
        )),
        SectionSpec("实验与调试", "ic_science", warnContainer, onWarnContainer, listOf(
            Row("channelProxyBlock", "拦截 trpc.o3.* 环境检测上报", "实验性：上游警告新版启用可能导致账号异常下线或冻结，默认关闭", def = false, warn = true),
            Row("debugLog", "输出调试日志", "在 LSPosed 日志里输出 [BT7274][D] 详细日志")
        ))
    )

    private fun countRows(): Int = sectionSpecs().sumOf { it.rows.size }

    private fun addSection(parent: LinearLayout, spec: SectionSpec) {
        if (miuix) addMiuixSection(parent, spec) else addMaterialSection(parent, spec)
    }

    /** Miuix 壳分组：纯文字分组标题 + 无描边 AppCard 列表（无彩色 IconTile，靠留白与细分隔线）。 */
    private fun addMiuixSection(parent: LinearLayout, spec: SectionSpec) {
        parent.addView(plainSectionHeader(spec.title))
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(surface, dp(20))
            elevation = dpf(0.5f)
            setPadding(0, dp(2), 0, dp(2))
        }
        spec.rows.forEachIndexed { index, row ->
            card.addView(buildMiuixRow(row))
            if (index != spec.rows.lastIndex) {
                card.addView(View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)).apply { leftMargin = dp(16) }
                    setBackgroundColor(withAlpha(outline, 0.85f))
                })
            }
        }
        parent.addView(card)
        toggleCount += spec.rows.size
    }

    private fun buildMiuixRow(row: Row): View {
        val line = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(13), dp(12), dp(13))
        }
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(0, 0, dp(8), 0)
        }
        texts.addView(TextView(this).apply {
            text = row.title
            textSize = 15.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(if (row.warn) warn else textMain)
            setLineSpacing(dpf(1f), 1f)
        })
        texts.addView(TextView(this).apply {
            text = row.summary
            textSize = 12f
            setTextColor(textSub)
            setLineSpacing(dpf(1.5f), 1f)
            setPadding(0, dp(2), 0, 0)
        })
        line.addView(texts)
        line.addView(makeSwitch(row.key, row.def, primary, mix(surface, textSub, 0.42f), if (dark) surfaceLow else Color.WHITE))
        return line
    }

    private fun addMaterialSection(parent: LinearLayout, spec: SectionSpec) {
        parent.addView(sectionHeader(spec.title, spec.icon, spec.tone, spec.onTone))
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(surface, dp(24), outline)
            elevation = dp(1).toFloat()
            setPadding(dp(12), dp(4), dp(12), dp(4))
        }
        spec.rows.forEachIndexed { index, row ->
            card.addView(buildRow(row, spec.tone))
            if (index != spec.rows.lastIndex) {
                card.addView(View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)).apply { leftMargin = dp(28) }
                    setBackgroundColor(withAlpha(outline, 0.7f))
                })
            }
        }
        parent.addView(card)
        toggleCount += spec.rows.size
    }

    private fun sectionHeader(title: String, iconName: String, tone: Int, onTone: Int): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(6), dp(24), dp(6), dp(10))
        addView(iconTile(iconName, dp(28), dp(9), tone, onTone, dp(6)))
        addView(TextView(context).apply {
            text = title
            textSize = 15f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(textMain)
            setPadding(dp(9), 0, 0, 0)
        })
    }

    private fun iconImage(name: String, size: Int, tint: Int): ImageView = ImageView(this).apply {
        layoutParams = LinearLayout.LayoutParams(size, size)
        // 图标仅作装饰/视觉提示；可点击容器或相邻文本提供可读标签，避免 TalkBack 读出无意义的图标名。
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        contentDescription = null
        val id = resources.getIdentifier(name, "drawable", packageName)
        if (id != 0) setImageResource(id)
        setColorFilter(tint)
        scaleType = ImageView.ScaleType.FIT_CENTER
    }

    /** 圆角 icon tile：真正的 Material 图标矢量 + 色调容器（替代 4.1 的汉字字形方块）。 */
    private fun iconTile(iconName: String, size: Int, radius: Int, bg: Int, tint: Int, pad: Int): FrameLayout = FrameLayout(this).apply {
        layoutParams = LinearLayout.LayoutParams(size, size)
        background = rounded(bg, radius)
        setPadding(pad, pad, pad, pad)
        // 与 backButton 同理：显式居中，避免依赖 FrameLayout 对 LinearLayout.LayoutParams 的隐式转换
        addView(iconImage(iconName, size - pad * 2, tint), FrameLayout.LayoutParams(size - pad * 2, size - pad * 2, Gravity.CENTER))
    }

    private fun buildRow(row: Row, tone: Int): View {
        val line = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(11), 0, dp(11))
        }
        // 只保留一个小色点作为节奏与状态提示，不再每行重复同一个字形方块
        line.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(8), dp(8)).apply {
                leftMargin = dp(6)
                rightMargin = dp(2)
            }
            background = rounded(if (row.warn) warn else primary, dp(999))
        })

        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(dp(12), 0, dp(6), 0)
        }
        texts.addView(TextView(this).apply {
            text = row.title
            textSize = 15f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(if (row.warn) warn else textMain)
            setLineSpacing(dp(1).toFloat(), 1f)
        })
        texts.addView(TextView(this).apply {
            text = row.summary
            textSize = 12f
            setTextColor(textSub)
            setLineSpacing(dpf(1.5f), 1f)
            setPadding(0, dp(2), 0, 0)
        })
        line.addView(texts)
        line.addView(makeSwitch(row.key, row.def, primary, mix(surface, textSub, 0.38f), if (dark) surfaceLow else Color.WHITE))
        return line
    }

    private fun makeSwitch(key: String, def: Boolean, checkedColor: Int, uncheckedColor: Int, thumbColor: Int): Switch =
        Switch(this).apply {
            isChecked = prefs.getBoolean(key, def)
            contentDescription = FeatureRegistry.toggle(key)?.title ?: key
            trackTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(checkedColor, uncheckedColor)
            )
            thumbTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(thumbColor, thumbColor)
            )
            scaleX = 1.04f
            scaleY = 1.04f
            setOnCheckedChangeListener { _, v ->
                prefs.edit().putBoolean(key, v).apply()
                makePrefsWorldReadable()
            }
        }

    // ==================== link jump inputs ====================

    private fun buildInputSection(title: String, glyph: String, tone: Int, onTone: Int, rows: Array<InputRow>): View {
        if (miuix) return buildMiuixInputSection(title, rows)
        return buildMaterialInputSection(title, glyph, tone, onTone, rows)
    }

    /** Miuix 壳输入区：无描边 AppCard + 圆角浅灰输入框 + 等宽字体提示。 */
    private fun buildMiuixInputSection(title: String, rows: Array<InputRow>): View {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        wrap.addView(plainSectionHeader(title))
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(surface, dp(20))
            elevation = dpf(0.5f)
            setPadding(dp(16), dp(6), dp(16), dp(16))
        }
        rows.forEachIndexed { index, row ->
            if (index > 0) card.addView(View(this).apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)).apply { topMargin = dp(12) }
                setBackgroundColor(withAlpha(outline, 0.85f))
            })
            card.addView(TextView(this).apply {
                text = row.title
                textSize = 15f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(textMain)
                setPadding(0, dp(10), 0, 0)
            })
            card.addView(TextView(this).apply {
                text = row.summary
                textSize = 12f
                setTextColor(textSub)
                setLineSpacing(dpf(1.5f), 1f)
                setPadding(0, dp(2), 0, dp(8))
            })
            card.addView(EditText(this).apply {
                setText(prefs.getString(row.key, "") ?: "")
                hint = row.hint
                textSize = 13f
                setTextColor(textMain)
                setHintTextColor(withAlpha(textSub, 0.72f))
                isSingleLine = !row.multiline
                if (row.multiline) { minLines = 2; gravity = Gravity.TOP or Gravity.START }
                setPadding(dp(13), dp(11), dp(13), dp(11))
                background = rounded(surfaceLow, dp(14))
                typeface = Typeface.MONOSPACE
                addTextChangedListener(object : android.text.TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                    override fun afterTextChanged(s: android.text.Editable?) {
                        prefs.edit().putString(row.key, s?.toString() ?: "").commit()
                        makePrefsWorldReadable()
                    }
                })
            })
        }
        wrap.addView(card)
        return wrap
    }

    private fun buildMaterialInputSection(title: String, glyph: String, tone: Int, onTone: Int, rows: Array<InputRow>): View {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        wrap.addView(sectionHeader(title, glyph, tone, onTone))
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(surface, dp(24), outline)
            elevation = dp(1).toFloat()
            setPadding(dp(16), dp(8), dp(16), dp(16))
        }
        rows.forEachIndexed { index, row ->
            if (index > 0) card.addView(View(this).apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)).apply { topMargin = dp(12) }
                setBackgroundColor(withAlpha(outline, 0.7f))
            })
            card.addView(TextView(this).apply {
                text = row.title
                textSize = 14.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(textMain)
                setPadding(0, dp(10), 0, 0)
            })
            card.addView(TextView(this).apply {
                text = row.summary
                textSize = 12f
                setTextColor(textSub)
            setLineSpacing(dpf(1.5f), 1f)
                setPadding(0, dp(2), 0, dp(7))
            })
            val edit = EditText(this).apply {
                setText(prefs.getString(row.key, "") ?: "")
                hint = row.hint
                textSize = 13f
                setTextColor(textMain)
                setHintTextColor(withAlpha(textSub, 0.72f))
                isSingleLine = !row.multiline
                if (row.multiline) { minLines = 2; gravity = Gravity.TOP or Gravity.START }
                setPadding(dp(13), dp(10), dp(13), dp(10))
                background = rounded(surfaceLow, dp(16), outline)
                typeface = Typeface.MONOSPACE
                addTextChangedListener(object : android.text.TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                    override fun afterTextChanged(s: android.text.Editable?) {
                        prefs.edit().putString(row.key, s?.toString() ?: "").commit()
                        makePrefsWorldReadable()
                    }
                })
            }
            card.addView(edit)
        }
        wrap.addView(card)
        return wrap
    }

    // ==================== footer / dock ====================

    private fun buildFooter(): View {
        if (miuix) {
            return TextView(this).apply {
                text = "UI 设计语言参考 SukiSU-Nova · 当前 Miuix 风格 · Monet 取色\n功能移植自 QAuxiliary，按 AGPL-3.0 + QAuxiliary 通用许可协议发布"
                textSize = 11f
                setTextColor(textSub)
                setLineSpacing(dpf(2f), 1f)
                gravity = Gravity.CENTER
                setPadding(dp(18), dp(24), dp(18), dp(10))
            }
        }
        return buildMaterialFooter()
    }

    private fun buildMaterialFooter(): View = TextView(this).apply {
        text = "UI 参考 SukiSU-Nova 的 Material 3 Expressive / Miuix 设计语言（Monet 动态取色 · 大圆角 Hero 卡 · Tonal 卡片 · Segmented 列表 · 悬浮 Dock）。\n" +
                "功能移植自 QAuxiliary，按 AGPL-3.0 + QAuxiliary 通用许可协议发布，详见 NOTICE.md。"
        textSize = 11f
        setTextColor(textSub)
        setLineSpacing(dp(2).toFloat(), 1f)
        gravity = Gravity.CENTER
        setPadding(dp(18), dp(18), dp(18), dp(18))
        background = rounded(surfaceLow, dp(22))
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(22)
        layoutParams = lp
    }

    private fun buildDock(): View = if (miuix) buildMiuixDock() else buildMaterialDock()

    private fun buildMiuixDock(): View {
        val dock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(6), dp(6), dp(6))
            background = rounded(withAlpha(surface, 0.97f), dp(999), withAlpha(outline, 0.9f))
            elevation = dpf(8f)
        }
        dock.addView(dockItemMiuix("ic_refresh", "更新") { checkForUpdate(true) })
        dock.addView(dockItemMiuix("ic_arrow_up", "顶部") { scroll.smoothScrollTo(0, 0) })
        dock.addView(dockItemMiuix("ic_info", "关于") { showAboutDialog() })
        return dock
    }

    private fun dockItemMiuix(iconRes: String, label: String, onClick: () -> Unit): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(16), dp(9), dp(16), dp(9))
        isClickable = true
        background = rounded(surfaceLow, dp(999))
        addView(iconImage(iconRes, dp(19), primary))
        addView(TextView(this@MainActivity).apply {
            text = label
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(textMain)
            setPadding(dp(6), 0, 0, 0)
        })
        setOnClickListener { onClick() }
    }

    private fun buildMaterialDock(): View {
        val dock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(6), dp(6), dp(6))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(
                withAlpha(surface, 0.96f), withAlpha(surfaceLow, 0.92f)
            )).apply {
                cornerRadius = dp(999).toFloat()
                setStroke(dp(1), withAlpha(if (dark) Color.WHITE else primary, if (dark) 0.18f else 0.22f))
            }
            elevation = dp(10).toFloat()
            clipToOutline = false
        }
        dock.addView(dockItem("ic_refresh", "更新") { checkForUpdate(true) })
        dock.addView(dockItem("ic_arrow_up", "顶部") { scroll.smoothScrollTo(0, 0) })
        dock.addView(dockItem("ic_info", "关于") { showAboutDialog() })
        return dock
    }

    private fun dockItem(iconRes: String, label: String, onClick: () -> Unit): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(15), dp(8), dp(15), dp(8))
        isClickable = true
        background = rounded(withAlpha(primary, 0.09f), dp(999))
        addView(iconImage(iconRes, dp(18), primary))
        addView(TextView(this@MainActivity).apply {
            text = label
            textSize = 12.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(primary)
            setPadding(dp(5), 0, 0, 0)
        })
        setOnClickListener { onClick() }
    }

    private fun showAboutDialog() {
        val ver = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (_: Throwable) { "4.0" }
        try {
            AlertDialog.Builder(this)
                .setTitle("BT7274 v$ver")
                .setMessage("Better TIM · TIM 4.1.0.4050\n\n" +
                        "UI/UX 设计语言参考 SukiSU-Nova（Material 3 Expressive / Miuix）：Monet 动态取色、28dp Hero 状态卡、Tonal 更新卡、Segmented 列表、悬浮 Dock。\n\n" +
                        "功能移植自 QAuxiliary，按 AGPL-3.0 + QAuxiliary 通用许可协议发布。\n" +
                        "更新源：github.com/${GitHubUpdater.REPO}")
                .setPositiveButton("知道了", null)
                .show()
        } catch (_: Throwable) {
        }
    }

    // ==================== update flow ====================

    private fun setUpdateButtonEnabled(enabled: Boolean) {
        if (::updateButton.isInitialized) {
            updateButton.isEnabled = enabled
            updateButton.alpha = if (enabled) 1f else 0.55f
        }
    }

    private fun setUpdateStatus(text: String, color: Int) {
        lastUpdateStatusText = text
        lastUpdateStatusIsWarn = color == warn
        if (::updateStatus.isInitialized) {
            updateStatus.text = text
            updateStatus.setTextColor(if (lastUpdateStatusIsWarn) warn else if (miuix) textSub else onPrimaryContainer)
        }
    }

    private fun showSimpleDialog(title: String, message: String) {
        try {
            AlertDialog.Builder(this).setTitle(title).setMessage(message).setPositiveButton("知道了", null).show()
        } catch (_: Throwable) {
        }
    }

    private fun showUpdateDialog(rel: GitHubUpdater.ReleaseInfo) {
        val notes = rel.notes.trim().let { if (it.isEmpty()) "作者没有填写更新说明。" else it.take(900) }
        val sha = rel.apkSha256?.let { "${it.take(16)}…" } ?: "缺失（已禁止更新）"
        val msg = "$notes\n\n版本：v${rel.version}\n安装包：${GitHubUpdater.formatSize(rel.apkSize)}\nSHA-256：$sha"
        try {
            AlertDialog.Builder(this)
                .setTitle("发现新版本 v${rel.version}")
                .setMessage(msg)
                .setPositiveButton("立即更新") { _, _ -> startDownload(rel) }
                .setNegativeButton("稍后", null)
                .show()
        } catch (_: Throwable) {
        }
    }

    private fun checkForUpdate(manual: Boolean) {
        if (checkingUpdate) return
        if (downloadingUpdate) {
            if (manual) showSimpleDialog("正在更新", "安装包正在下载，请稍候…")
            return
        }
        checkingUpdate = true
        setUpdateButtonEnabled(false)
        setUpdateStatus("正在从 GitHub 检查更新…", onPrimaryContainer)
        Thread {
            val res = GitHubUpdater.checkLatest()
            runOnUiThread {
                checkingUpdate = false
                setUpdateButtonEnabled(true)
                val rel = res.release
                if (rel == null) {
                    val err = res.error ?: "未知错误"
                    setUpdateStatus("检测失败：$err", warn)
                    if (manual) showSimpleDialog("检测更新", "检测失败：$err")
                    return@runOnUiThread
                }
                val current = GitHubUpdater.currentVersionName(this)
                if (!GitHubUpdater.isNewer(rel.version, current)) {
                    latestRelease = null
                    setUpdateStatus("已是最新版本 v$current", onPrimaryContainer)
                    if (manual) showSimpleDialog("已是最新版本", "当前 v$current 已是最新版本。")
                    return@runOnUiThread
                }
                latestRelease = rel
                if (rel.apkUrl == null) {
                    setUpdateStatus("发现 v${rel.version}，但该 Release 没有附带 APK 附件", warn)
                    if (manual) showSimpleDialog("发现新版本 v${rel.version}", "该 Release 没有上传 APK 附件。\n发布页：${rel.htmlUrl}")
                    return@runOnUiThread
                }
                if (rel.apkSha256 == null) {
                    latestRelease = null
                    setUpdateStatus("发现 v${rel.version}，但 Release 缺少 SHA-256 摘要，已拒绝更新", warn)
                    if (manual) showSimpleDialog(
                        "已阻止更新",
                        "该 Release 未提供可用的 SHA-256 摘要。\n为保证安装包完整性，BT7274 不会下载或安装该更新。\n发布页：${rel.htmlUrl}"
                    )
                    return@runOnUiThread
                }
                setUpdateStatus("发现新版本 v${rel.version}（${GitHubUpdater.formatSize(rel.apkSize)}）", onPrimaryContainer)
                if (prefs.getBoolean("autoUpdate", true)) {
                    startDownload(rel)
                } else if (manual) {
                    showUpdateDialog(rel)
                }
            }
        }.start()
    }

    private fun startDownload(rel: GitHubUpdater.ReleaseInfo) {
        val url = rel.apkUrl ?: return
        val expectedSha = rel.apkSha256
        if (expectedSha == null) {
            setUpdateStatus("更新失败：Release 缺少 SHA-256 摘要，已拒绝下载", warn)
            return
        }
        if (downloadingUpdate) return
        downloadingUpdate = true
        setUpdateButtonEnabled(false)
        setUpdateStatus("正在下载 v${rel.version}… 0%", onPrimaryContainer)
        val safeName = rel.apkName?.takeIf { it.matches(Regex("[A-Za-z0-9._-]+\\.apk")) } ?: "BT7274-v${rel.version}.apk"
        val dest = File(File(filesDir, "updates"), safeName)
        Thread {
            try {
                var lastUi = 0L
                GitHubUpdater.downloadApk(url, dest, expectedSha) { pct ->
                    val now = System.currentTimeMillis()
                    if (pct == 100 || now - lastUi >= 120) {
                        lastUi = now
                        runOnUiThread {
                            if (downloadingUpdate) setUpdateStatus("正在下载 v${rel.version}… $pct%", onPrimaryContainer)
                        }
                    }
                }
                val err = GitHubUpdater.validateDownloadedApk(this, dest, rel.version, expectedSha)
                runOnUiThread {
                    downloadingUpdate = false
                    setUpdateButtonEnabled(true)
                    if (err != null) {
                        dest.delete()
                        setUpdateStatus("更新失败：$err", warn)
                        return@runOnUiThread
                    }
                    pendingApk = dest
                    pendingInstall = true
                    setUpdateStatus("下载完成，正在打开系统安装器…", onPrimaryContainer)
                    launchInstaller(dest)
                }
            } catch (t: Throwable) {
                runOnUiThread {
                    downloadingUpdate = false
                    setUpdateButtonEnabled(true)
                    setUpdateStatus("下载失败：${t.message ?: t.javaClass.simpleName}", warn)
                }
            }
        }.start()
    }

    private fun launchInstaller(file: File) {
        try {
            val started = GitHubUpdater.installApk(this, file)
            if (started) {
                pendingInstall = false
                setUpdateStatus("已打开系统安装器，请确认安装 v${latestRelease?.version ?: ""}", onPrimaryContainer)
            } else {
                pendingInstall = true
                setUpdateStatus("请允许「BT7274」安装未知应用，授权后返回本页继续安装", warn)
            }
        } catch (t: Throwable) {
            pendingInstall = false
            setUpdateStatus("无法打开安装器：${t.message ?: t.javaClass.simpleName}", warn)
        }
    }

    // ==================== helpers ====================

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
    private fun dpf(v: Float): Float = v * resources.displayMetrics.density

    private fun rounded(color: Int, radius: Int, stroke: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius.toFloat()
            setColor(color)
            if (stroke != 0) setStroke(dp(1), stroke)
        }

    private fun makePrefsWorldReadable() {
        try {
            XSharedPreferences("com.bt7274", Config.PREFS_NAME).makeWorldReadable()
        } catch (_: Throwable) {
        }
        try {
            val app = applicationContext
            val base = (app as? android.content.ContextWrapper)?.baseContext ?: app
            val m = base.javaClass.getDeclaredMethod("getSharedPreferencesPath", String::class.java)
            m.isAccessible = true
            val f = m.invoke(base, Config.PREFS_NAME) as? File ?: return
            if (f.exists()) {
                f.setReadable(true, false)
                f.parentFile?.setExecutable(true, false)
            }
        } catch (_: Throwable) {
        }
    }
}
