package com.bt7274.ui

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import com.bt7274.Config
import de.robv.android.xposed.XSharedPreferences

/**
 * BT7274 设置面板 —— Material 3 Expressive 风格（纯平台 View 实现，无 AndroidX/Compose 依赖）。
 * 设计语言参考 Material3TIM / KernelSU Manager：大圆角、色调卡片、单一强调色、清晰层级、Expressive 开关。
 */
class MainActivity : Activity() {

    private lateinit var prefs: android.content.SharedPreferences

    // palette（取图标里的墨绿/青绿 + 暖白）
    private val bg = 0xFFF7FAF9.toInt()
    private val surface = 0xFFFFFFFF.toInt()
    private val surfaceTint = 0xFFEDF5F2.toInt()
    private val primary = 0xFF1F6E66.toInt()
    private val primaryContainer = 0xFFD3EEE8.toInt()
    private val onPrimaryContainer = 0xFF0B3A35.toInt()
    private val textMain = 0xFF14211F.toInt()
    private val textSub = 0xFF5F726E.toInt()
    private val outline = 0xFFD9E6E2.toInt()
    private val warn = 0xFF9A5B13.toInt()
    private val warnBg = 0xFFFFF3E0.toInt()

    private var toggleCount = 0

    private data class Row(
        val key: String,
        val title: String,
        val summary: String,
        val def: Boolean = true,
        val warn: Boolean = false
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Config.edit(this)

        window.statusBarColor = bg
        window.navigationBarColor = bg
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
                View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(32))
        }

        content.addView(buildHeader())
        content.addView(buildHint())

        section(content, "① 身份伪装",
            Row("identity", "身份伪装总开关", "控制下面三项 QUA / AppID 伪装是否生效"),
            Row("spoofQua", "QUA 版本串 → QQ 9.5.0", "对外上报 V1_AND_SQ_9.5.0_17430_YYB_D，解除版本墙；不参与登录票据"),
            Row("spoofAppId", "AppID → QQ", "涉及 wtlogin 票据派生，风险较高，默认关闭", def = false, warn = true),
            Row("spoofOnlyOutsideAuth", "AppID 仅在非登录链路生效", "登录/鉴权调用栈保留 TIM 原生 AppID（局部伪装）"))

        section(content, "② 小程序 SDK",
            Row("featureUnlock", "小程序解锁总开关", "控制下面 isTimApp 判定是否生效"),
            Row("unlockMiniApp", "解除 SDK 的 TIM 降级分支", "QUAUtil.isTimApp() 返回 false，让小程序容器不再走残缺分支"))

        section(content, "③ Ark 卡片 / 年度报告",
            Row("arkClickBypass", "Ark 卡片点击白名单绕过", "ark.d.a(appName, bizSrc) 恒为 true，放行 TIM 已内置的 Ark 渲染器"),
            Row("fixWebViewUa", "WebView UA 去 TIM / MIT 标记", "去掉 UA 里的 MIT/4.1.0、MIT/AND_4.1.0，年度报告与 H5 解禁"))

        section(content, "④ 卡片外链兜底",
            Row("cardFallback", "Ark 未处理触摸时打开卡片外链", "从 ArkMsgModel 的 meta / sourceUrl 提取 http(s) 链接交给系统浏览器"))

        section(content, "⑤ 消息防撤回",
            Row("antiRecall", "防撤回总开关", "控制下面四项是否生效"),
            Row("keepRecallContent", "保留原消息内容", "按元素类型序列比较并回填被撤回消息的原始 elements"),
            Row("blockLegacyRevoke", "经典层直接阻断撤回", "QAuxiliary 方案：跳过 QQMessageFacade 的经典层撤回处理器"),
            Row("recallTipRewrite", "灰条文案改为“对方尝试撤回此消息”", "收窄到短的撤回类字符串资源"),
            Row("debugLog", "输出调试日志", "在 LSPosed 日志里输出 [BT7274][D] 详细日志"))

        section(content, "⑥ TIM 内部增强",
            Row("timMineEntry", "TIM「我」页显示 BT7274 入口", "在二维码图标旁注入 BT7274 胶囊入口，点击打开本面板"),
            Row("profileSelectable", "资料卡文字可选中 / 复制", "ProfileCellView 的 mTvProfileContent 设为可选中"),
            Row("suppressUpdateDialog", "屏蔽 TIM 升级弹窗", "跳过 ConfigHandler 的 void(UpgradeDetailWrapper) 弹窗处理"))

        section(content, "⑦ 更多增强（QAuxiliary 移植）",
            Row("unlockLeftSlip", "允许各种消息左滑回复", "ArkHelperImpl.isSupportReply 返回 true"),
            Row("hideQZoneAd", "隐藏 QQ 空间 / 好友动态广告", "QZoneAdFeedDataExtKt.isShowingRecommendAd 返回 true"),
            Row("autoSendOriginalPhoto", "聊天自动发送原图", "半屏相册自动勾选原图，全屏相册 Config.z() 返回 true"),
            Row("hideQZoneVipTip", "隐藏空间 VIP 提示", "副作用：右侧小眼睛动画会消失，默认关闭", def = false, warn = true),
            Row("channelProxyBlock", "拦截 trpc.o3.* 环境检测上报", "实验性：上游警告新版启用可能导致账号异常下线或冻结，默认关闭", def = false, warn = true),
            Row("accurateGagTime", "被禁言剩余时间精确到秒", "TroopGagUtils.remainingTimeToStringCountDown 自定义输出"),
            Row("galleryTransparentBg", "聊天看图透明背景", "RFWLayerAnimPart.updateBackgroundAlpha 参数置 0"),
            Row("chatInputHint", "输入框提示文字", "TimAIOInputSimpleUIVBDelegate.B 后把 EditText hint 设为“输入消息…”"),
            Row("hideTabUnread", "隐藏底栏未读消息数", "隐藏消息列表底栏的未读数字角标"),
            Row("flashPicAsImage", "以图片方式打开闪照", "清除 MsgRecord.subMsgType 的 8192 闪照位"))

        section(content, "⑧ 小程序 → 浏览器 / 链接",
            Row("miniAppToLink", "小程序分享卡转为文本链接", "接收到的 QQ / 微信小程序卡片显示为「标题 + https 链接」，不再是 Ark 小程序卡片；游戏小程序保留原样"),
            Row("miniAppBrowser", "点击小程序卡片直接用系统浏览器打开", "拦截小程序卡片点击，取 meta 里的 http(s) 链接交给系统浏览器；游戏小程序与只有 mqqapi:// 的卡片不处理"))

        section(content, "⑨ 更多 QAuxiliary 移植（v2.1）",
            Row("noApplet", "小程序分享转链接（发送侧）", "JumpActivity 收到分享跳转时把 mqqapi://share/to_fri 的 Base64 标题/描述/链接改写成 text/plain 文本分享"),
            Row("removeSelectedMediaLimit", "移除选择媒体 20 张限制", "SelectedMediaViewModel.V() 恒为 true，可选更多图片/视频"),
            Row("removeShareLimit", "去除转发 9 名联系人限制", "绕过 ForwardRecentActivity.add2ForwardTargetList 的 9 人上限"),
            Row("removeQbossAd", "移除消息列表顶栏横幅广告", "VasADBannerManager + RenewalsBannerProcessor 双拦截"),
            Row("disableLeftSwipeVibrate", "禁用左滑回复震动", "AIOConfigImpl / AIOConfigNtImpl.canSwipeReplyVibrate → false"),
            Row("hideQZoneBanner", "隐藏空间动态顶部横幅", "QZoneGuidePublishMoodBanner.h 置空"),
            Row("removeDotOne", "自动移除 apk 文件后的 .1", "FileElement.getFileName 读到 .1 后缀时剥掉"),
            Row("offRelationship", "精简陌生人资料卡关系标识", "ProfileInStepComponent.onDataUpdate 后隐藏 RFWCardListView 及其容器"),
            Row("disableCrashReport", "禁用崩溃日志上报", "拦截 QQCrashReportManager 的崩溃上报入口，避免日志携带模块信息"))

        section(content, "⑩ 群组增强（v2.2）",
            Row("fullTroopJoinTime", "显示完整群成员入群时间", "群成员资料卡的入群时间从“xxxx年加入该群”补全为“yyyy年MM月dd日加入该群”"),
            Row("sortAtList", "@ 列表群主 / 管理员优先排序", "群主排最前，其次是管理员，再是机器人、普通成员"))

        section(content, "⑪ 群头衔与成员等级（v2.3）",
            Row("unlockTroopTitles", "显示群成员等级 / 群头衔标识", "对照 QQ：TIM 的 isNewRealLevelGrayTroop 受灰名单限制、QQ 工具方法恒 true；本项放行 TIM 服务层/工具层/配置层的灰度过滤，让群成员等级、头衔等标识按 QQ 逻辑显示"))

        content.addView(buildFooter())

        val scroll = ScrollView(this).apply {
            setBackgroundColor(bg)
            isFillViewport = true
            addView(content)
        }
        setContentView(scroll)
        makePrefsWorldReadable()
    }

    // ---------------- header ----------------

    private fun buildHeader(): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFFCFEAE3.toInt(), 0xFFF4FBF8.toInt())).apply {
                cornerRadius = dp(28).toFloat()
            }
            elevation = dp(2).toFloat()
        }

        val icon = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(60), dp(60))
            val id = resources.getIdentifier("ic_launcher", "mipmap", packageName)
            if (id != 0) setImageResource(id)
            background = rounded(Color.WHITE, dp(17), 0x33FFFFFF)
            clipToOutline = true
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        card.addView(icon)

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, 0, 0)
        }
        col.addView(TextView(this).apply {
            text = "BT7274"
            textSize = 27f
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            setTextColor(0xFF0E2A27.toInt())
            letterSpacing = 0.02f
        })
        col.addView(TextView(this).apply {
            text = "Better TIM  ·  TIM 4.1.0.4050"
            textSize = 12.5f
            setTextColor(onPrimaryContainer)
            setPadding(0, dp(3), 0, dp(8))
        })
        col.addView(TextView(this).apply {
            val count = countRows()
            text = "LSPosed 模块   ·   $count 项开关"
            textSize = 11f
            setTextColor(onPrimaryContainer)
            setPadding(dp(10), dp(4), dp(10), dp(4))
            background = rounded(0x661F6E66, dp(999))
        })
        card.addView(col)
        return card
    }

    private fun countRows(): Int {
        // 各 section 的 Row 数量固定为 4+2+2+1+5+3+10+2+9+2+1
        return 41
    }

    private fun buildHint(): View = TextView(this).apply {
        text = "改动开关后请强制停止 TIM 再启动。身份、Ark、年度报告相关 Hook 只在 TIM 启动时装配。"
        textSize = 12f
        setTextColor(textSub)
        setLineSpacing(dp(2).toFloat(), 1f)
        setPadding(dp(6), dp(12), dp(6), dp(2))
    }

    // ---------------- sections & rows ----------------

    private fun section(parent: LinearLayout, title: String, vararg rows: Row) {
        parent.addView(TextView(this).apply {
            text = title
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(primary)
            letterSpacing = 0.06f
            setPadding(dp(6), dp(24), 0, dp(8))
        })
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(surface, dp(24), outline)
            elevation = dp(1).toFloat()
            clipToOutline = false
            setPadding(dp(16), dp(4), dp(12), dp(4))
        }
        rows.forEachIndexed { index, row ->
            card.addView(buildRow(row))
            if (index != rows.lastIndex) {
                card.addView(View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
                    setBackgroundColor(0xFFE6EFEC.toInt())
                })
            }
        }
        parent.addView(card)
        toggleCount += rows.size
    }

    private fun buildRow(row: Row): View {
        val line = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(11), 0, dp(11))
        }
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        texts.addView(TextView(this).apply {
            text = row.title
            textSize = 15f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(if (row.warn) warn else textMain)
        })
        texts.addView(TextView(this).apply {
            text = row.summary
            textSize = 12f
            setTextColor(textSub)
            setLineSpacing(dp(1).toFloat(), 1f)
            setPadding(0, dp(2), dp(4), 0)
        })
        line.addView(texts)

        val sw = Switch(this).apply {
            isChecked = prefs.getBoolean(row.key, row.def)
            trackTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(primary, 0xFFC5D6D2.toInt())
            )
            thumbTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(Color.WHITE, Color.WHITE)
            )
            setOnCheckedChangeListener { _, v ->
                prefs.edit().putBoolean(row.key, v).apply()
                makePrefsWorldReadable()
            }
        }
        line.addView(sw)
        return line
    }

    private fun buildFooter(): View = TextView(this).apply {
        text = "界面风格参考 Material 3 Expressive（灵感来自 Material3TIM / KernelSU Manager）。\n" +
                "功能移植自 QAuxiliary，按 AGPL-3.0 + QAuxiliary 通用许可协议发布，详见 NOTICE.md。"
        textSize = 11.5f
        setTextColor(textSub)
        setLineSpacing(dp(2).toFloat(), 1f)
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = rounded(surfaceTint, dp(20))
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(24)
        layoutParams = lp
        gravity = Gravity.CENTER
    }

    // ---------------- helpers ----------------

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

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
    }
}
